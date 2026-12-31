package com.example.player

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import com.example.util.media.DeviceQualityCap
import io.github.xe.AssHandler
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.min

private const val SR_TAG = "ViauraSmartRecovery"

/** Local file: buffering this long means the chunk is damaged -> auto-jump immediately without showing buffering. */
private const val LOCAL_BUFFER_STALL_MS = 180L
/** Local file: position did not move while playing. */
private const val LOCAL_FREEZE_MS = 500L
/** Online: position did not move while playing. */
private const val FREEZE_MS = 1_100L
/** Online: data is buffered ahead but the decoder does not start. */
private const val REMOTE_DECODE_STALL_MS = 4_000L
/** Online: nothing arrives from the network at all. */
private const val REMOTE_NET_STALL_MS = 12_000L
/** Minimum gap between two recovery actions so each one gets time to work. */
private const val ACTION_GAP_MS = 280L
/** Clock keeps running but no video frame reached the screen. */
private const val FRAME_FREEZE_MS = 2_000L
/** Local file: audio keeps playing on a frozen picture (damaged video data) -> skip ahead sooner. */
private const val LOCAL_FRAME_FREEZE_MS = 1_200L
/** Small forward steps (ms) used to get past an unplayable spot. Never big jumps. */
private val NUDGE_STEPS_MS = longArrayOf(
    250L, 450L, 800L, 1_500L, 2_500L, 4_000L, 7_000L, 12_000L, 20_000L, 35_000L, 60_000L, 120_000L
)
/**
 * Local file: damaged data is usually a whole chunk (seconds up to minutes). Small hops (250 ms, 450 ms ...) each needed
 * their own stall detection, which showed as slow creeping with a frozen picture and a flickering play button, so the
 * hops are big and grow fast; the player still lands on the next clean key frame (NEXT_SYNC).
 */
private val LOCAL_NUDGE_STEPS_MS = longArrayOf(1_500L, 5_000L, 15_000L, 40_000L, 100_000L, 240_000L)
/** The decoder is only switched after the first small nudges failed; a damaged file must never push playback to a weaker decoder first. */
private const val DECODER_SWITCH_STAGE = 4
/**
 * Extra distance (ms) added after a player error caused by damaged data. The first jump goes DIRECTLY to the next
 * key frame (0 extra); only when that spot is damaged too does the distance grow (up to 8 min).
 */
private val DAMAGE_SKIP_STEPS_MS = longArrayOf(0L, 3_000L, 10_000L, 30_000L, 90_000L, 240_000L, 480_000L, 900_000L)
/** Clean playback for this long = the damaged spot is behind us, the jump size starts small again. */
private const val DAMAGE_SPOT_RESET_MS = 30_000L
/** After this many jumps on one spot the decoder is tried once more with the next decoder before jumping on. */
private const val DAMAGE_DECODER_SWITCH_AFTER = 3
private const val DAMAGE_DECODER_TOTAL_LIMIT = 400
private const val DAMAGE_CONTAINER_TOTAL_LIMIT = 300
/** Resolution ladder (short side, in lines) used when frames are being dropped. */
private const val DROP_WINDOW_MS = 5_000L
private const val DROP_LIMIT = 25
private const val CAP_STEP_COOLDOWN_MS = 10_000L

/**
 * Per-controller state of the Smart Playback Recovery, the Smart Resolution Adaptation and the video-surface
 * restore logic. Everything is reset for a new media item.
 * Feature: Media3 Xe Engine. Documented in: brain/categories/player-xe-engine.md.
 */
internal class SmartRecoveryState {
    /** Frames that reached the screen (incremented by the frame metadata listener). */
    val frameCounter = AtomicLong(0L)
    @Volatile var decoderName: String? = null

    // ---- stall tracking ----
    @Volatile var lastPosMs = -1L
    @Volatile var lastProgressAt = 0L
    @Volatile var bufferingSince = 0L
    @Volatile var lastBufferedMs = -1L
    @Volatile var lastBufferedChangeAt = 0L
    @Volatile var stallStage = 0
    @Volatile var stallSpotMs = -1L
    @Volatile var lastActionAt = 0L
    @Volatile var quietUntil = 0L
    @Volatile var netReloads = 0
    @Volatile var netReloadSpotMs = -1L

    /** Parts of the media that were jumped over; when playback reaches one again it is skipped silently. */
    val badRanges = CopyOnWriteArrayList<LongArray>()
    @Volatile var lastBadSkipAt = 0L

    // ---- video output / surface ----
    @Volatile var frameMarkCount = -1L
    @Volatile var frameMarkPos = 0L
    @Volatile var frameMarkAt = 0L
    @Volatile var videoStage = 0
    @Volatile var lastVideoRecoveryAt = 0L
    @Volatile var surfaceLost = false
    @Volatile var checkToken = 0

    // ---- resolution adaptation ----
    @Volatile var capShortSide = Int.MAX_VALUE
    @Volatile var dropWindowStart = 0L
    @Volatile var dropsInWindow = 0
    @Volatile var consecutiveDropWindows = 0
    @Volatile var lastCapStepAt = 0L
    @Volatile var singleFileDecoderSwitched = false

    // ---- damaged data (in-place skip) ----
    @Volatile var framesAtLoad = 0L
    @Volatile var framesAtMedia = 0L
    @Volatile var jumpToken = 0
    @Volatile var damageSkips = 0
    @Volatile var damageSkipsTotal = 0
    @Volatile var lastDamageAt = 0L

    fun isInUserSeekWindow(): Boolean = SystemClock.elapsedRealtime() < quietUntil

    fun onUserSeek(isLocalMedia: Boolean = true) {
        val now = SystemClock.elapsedRealtime()
        jumpToken++
        quietUntil = now + if (isLocalMedia) 700L else 2_200L
        stallStage = 0
        stallSpotMs = -1L
        bufferingSince = 0L
        lastProgressAt = now
        frameMarkAt = now
        frameMarkCount = -1L
    }

    fun addBadRange(startMs: Long, endMs: Long) {
        if (endMs <= startMs) return
        for (r in badRanges) {
            if (startMs <= r[1] && endMs >= r[0]) {
                r[0] = min(r[0], startMs)
                if (endMs > r[1]) r[1] = endMs
                return
            }
        }
        if (badRanges.size >= 40) badRanges.removeAt(0)
        badRanges.add(longArrayOf(startMs, endMs))
    }

    /** Called for every new media item; [keepHistory] = the same media is being reloaded by a recovery step. */
    fun onNewMedia(keepHistory: Boolean, isLocalMedia: Boolean = true) {
        val now = SystemClock.elapsedRealtime()
        quietUntil = now + if (keepHistory) 500L else if (isLocalMedia) 1_200L else 3_500L
        lastPosMs = -1L
        lastProgressAt = now
        bufferingSince = 0L
        lastBufferedMs = -1L
        lastBufferedChangeAt = now
        frameMarkCount = -1L
        frameMarkAt = now
        checkToken++
        framesAtLoad = frameCounter.get()
        damageSkips = 0
        jumpToken++
        if (!keepHistory) {
            framesAtMedia = frameCounter.get()
            damageSkipsTotal = 0
            lastDamageAt = 0L
            badRanges.clear()
            stallStage = 0
            stallSpotMs = -1L
            netReloads = 0
            netReloadSpotMs = -1L
            videoStage = 0
            lastVideoRecoveryAt = 0L
            surfaceLost = false
            dropsInWindow = 0
            dropWindowStart = 0L
            consecutiveDropWindows = 0
            lastCapStepAt = 0L
            singleFileDecoderSwitched = false
            decoderName = null
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Hooks installed on every ExoPlayer instance
// ---------------------------------------------------------------------------------------------

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.installSmartPlaybackHooks(player: ExoPlayer, appCtx: Context) {
    val s = recovery
    player.setVideoFrameMetadataListener(VideoFrameMetadataListener { _, _, format, mediaFormat ->
        val count = s.frameCounter.incrementAndGet()
        if (count <= 2L || (count and 31L) == 0L) {
            updateVideoStreamSignalImpl(format, mediaFormat)
        }
    })
    player.addAnalyticsListener(object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            s.decoderName = decoderName
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            Log.i(SR_TAG, "Audio decoder initialized: $decoderName")
        }

        override fun onAudioSinkError(
            eventTime: AnalyticsListener.EventTime,
            audioSinkError: Exception
        ) {
            if (!isReleased && audioPassthroughEnabled) {
                mainHandler.post {
                    if (!isReleased) handleAudioPassthroughFailureImpl()
                }
            }
        }

        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long
        ) {
            if (!isReleased) onDroppedFramesAdapt(player, droppedFrames)
        }
    })
    // Resolution adaptation, step 0: never ask a multi-quality stream for more than the display shows or the
    // hardware decoder can decode in real time. Single-quality files are untouched (constraints are soft).
    // Peek cached cap first so player creation never blocks the Main thread scanning MediaCodecList; warm asynchronously.
    val cachedCap = DeviceQualityCap.peekMaxDecodableHeight()
    s.capShortSide = cachedCap ?: Int.MAX_VALUE
    if (cachedCap == null) {
        playerScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val computed = DeviceQualityCap.maxDecodableHeight() ?: return@launch
            mainHandler.post {
                if (!isReleased) {
                    s.capShortSide = computed
                    applyMaxVideoSize(player, computed)
                }
            }
        }
    }
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
        .setViewportSizeToPhysicalDisplaySize(appCtx, true)
        .build()
    applyMaxVideoSize(player, s.capShortSide)
}

/** Called from [loadVideoInternal] right after the player exists. */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.smartOnNewMedia(player: ExoPlayer, keepHistory: Boolean) {
    recovery.onNewMedia(keepHistory, isLocalMedia = !isNetworkSource())
    if (!keepHistory) {
        recovery.capShortSide = DeviceQualityCap.peekMaxDecodableHeight() ?: Int.MAX_VALUE
        applyMaxVideoSize(player, recovery.capShortSide)
    }
}

@OptIn(UnstableApi::class)
private fun applyMaxVideoSize(player: ExoPlayer, shortSide: Int) {
    val maxEdge = if (shortSide == Int.MAX_VALUE) {
        Int.MAX_VALUE
    } else {
        ((shortSide.toLong() * 16L) / 9L).toInt().coerceAtLeast(shortSide)
    }
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
        .setMaxVideoSize(maxEdge, maxEdge)
        .build()
}

// ---------------------------------------------------------------------------------------------
// Smart Resolution Adaptation
// ---------------------------------------------------------------------------------------------

/**
 * When the device keeps dropping frames, a multi-quality stream (HLS / DASH / provider) is moved one step down to
 * the next lower quality it offers. Adaptive tracks switch without a seek, so audio and video stay in sync and the
 * picture keeps its aspect ratio. The original file / stream is never touched. A single-quality file has nothing to
 * step down to; for it the decoder fallback (hardware first, then software) is the safety net.
 */
@OptIn(UnstableApi::class)
private fun ViauraPlayerController.onDroppedFramesAdapt(player: ExoPlayer, dropped: Int) {
    val s = recovery
    val now = SystemClock.elapsedRealtime()
    if (now - s.dropWindowStart > DROP_WINDOW_MS) {
        s.dropWindowStart = now
        s.dropsInWindow = 0
    }
    s.dropsInWindow += dropped
    if (s.dropsInWindow < DROP_LIMIT || now - s.lastCapStepAt < CAP_STEP_COOLDOWN_MS || !player.isPlaying) return
    val format = player.videoFormat ?: return
    val currentShort = min(format.width, format.height).takeIf { it > 0 } ?: return
    var lower = 0
    for (g in player.currentTracks.groups) {
        if (g.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            val short = min(f.width, f.height)
            if (short in 1 until currentShort && short > lower) lower = short
        }
    }
    s.dropsInWindow = 0
    s.dropWindowStart = now
    if (lower <= 0) {
        s.consecutiveDropWindows++
        if (s.consecutiveDropWindows >= 2 && !s.singleFileDecoderSwitched &&
            hasAlternativeDecoder(format.sampleMimeType, s.decoderName, decoderPolicy)
        ) {
            s.singleFileDecoderSwitched = true
            s.lastCapStepAt = now
            Log.w(SR_TAG, "Persistent frame drops at ${currentShort}p with no lower quality; trying next decoder")
            switchDecoderAndReload(player, player.currentPosition.coerceAtLeast(0L), keepHardwarePreference = false)
        } else {
            Log.w(SR_TAG, "Frames dropping at ${currentShort}p but no lower quality is offered")
        }
        return
    }
    s.consecutiveDropWindows = 0
    s.lastCapStepAt = now
    s.capShortSide = lower
    Log.w(SR_TAG, "Frames dropping at ${currentShort}p; capping video at ${lower}p")
    applyMaxVideoSize(player, lower)
}

// ---------------------------------------------------------------------------------------------
// Smart Playback Recovery: detection (called from the polling loop) and silent recovery
// ---------------------------------------------------------------------------------------------

private fun ViauraPlayerController.isNetworkSource(): Boolean {
    if (archiveStreamMode) return false
    val p = currentFilePath.orEmpty()
    return p.startsWith("http://", true) || p.startsWith("https://", true)
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.smartRecoveryTick(p: ExoPlayer, pos: Long) {
    if (isReleased) return
    val s = recovery
    val now = SystemClock.elapsedRealtime()

    if (skipKnownBadRange(p, pos, now)) return

    val state = p.playbackState
    if (!mediaReady || !p.playWhenReady || state == Player.STATE_ENDED || state == Player.STATE_IDLE || now < s.quietUntil) {
        s.lastPosMs = pos
        s.lastProgressAt = now
        s.bufferingSince = 0L
        s.frameMarkCount = -1L
        s.frameMarkAt = now
        return
    }

    val network = isNetworkSource()
    if (state == Player.STATE_BUFFERING) {
        if (s.bufferingSince == 0L) {
            s.bufferingSince = now
            s.lastBufferedChangeAt = now
            s.lastBufferedMs = p.bufferedPosition
        }
        val buffered = p.bufferedPosition
        if (buffered != s.lastBufferedMs) {
            s.lastBufferedMs = buffered
            s.lastBufferedChangeAt = now
        }
        val waited = now - s.bufferingSince
        val dataAhead = buffered - pos >= 400L
        if (!network) {
            if (waited >= LOCAL_BUFFER_STALL_MS) recoverStall(p, pos, now, canSkip = true)
        } else if (dataAhead) {
            if (waited >= REMOTE_DECODE_STALL_MS) recoverStall(p, pos, now, canSkip = true)
        } else if (waited >= REMOTE_NET_STALL_MS && now - s.lastBufferedChangeAt >= REMOTE_NET_STALL_MS) {
            if (s.netReloads < 2 && now - s.lastActionAt >= ACTION_GAP_MS) {
                s.netReloads++
                s.lastActionAt = now
                s.bufferingSince = now
                Log.w(SR_TAG, "Network stalled at $pos ms; reconnecting")
                reloadPlayerAt(pos, rebuildPlayer = false, play = true)
            }
        }
        return
    }

    s.bufferingSince = 0L
    if (pos != s.lastPosMs) {
        s.lastPosMs = pos
        s.lastProgressAt = now
        if (s.stallSpotMs >= 0L && pos - s.stallSpotMs > 2_500L) {
            s.stallStage = 0
            s.stallSpotMs = -1L
        }
        if (s.netReloadSpotMs >= 0L && abs(pos - s.netReloadSpotMs) > 8_000L) {
            s.netReloads = 0
            s.netReloadSpotMs = -1L
        }
    } else if (state == Player.STATE_READY && p.isPlaying && now - s.lastProgressAt >= (if (network) FREEZE_MS else LOCAL_FREEZE_MS)) {
        recoverStall(p, pos, now, canSkip = true)
    }
    if (state == Player.STATE_READY) checkVideoFrames(p, pos, now)
}

/**
 * Silent ladder: 1) re-sync at the same position, 2-4) forward steps (250 ms, 450 ms, 800 ms) to the next clean key
 * frame, 5) switch to another decoder (only if one exists), then 6+) growing forward steps (1.5 s ... 2 min) so even
 * minutes of damaged video are crossed. No toast, no message: the viewer only notices a fraction of a second at most.
 */
@OptIn(UnstableApi::class)
private fun ViauraPlayerController.recoverStall(p: ExoPlayer, pos: Long, now: Long, canSkip: Boolean) {
    val s = recovery
    val network = isNetworkSource()
    if (now - s.lastActionAt < ACTION_GAP_MS) return
    if (s.stallSpotMs < 0L || abs(pos - s.stallSpotMs) > 4_000L) {
        s.stallSpotMs = pos
        // Local/downloaded files never benefit from re-seeking to the same broken millisecond: jump ahead immediately
        s.stallStage = if (!network) 1 else 0
    }
    s.lastActionAt = now
    s.lastProgressAt = now
    s.bufferingSince = if (p.playbackState == Player.STATE_BUFFERING) now else 0L
    var stage = s.stallStage++
    if (stage == DECODER_SWITCH_STAGE && !hasAlternativeDecoder(p.videoFormat?.sampleMimeType, s.decoderName, decoderPolicy)) {
        // nothing to switch to: keep nudging instead of rebuilding the player for nothing
        stage = s.stallStage++
    }
    when {
        stage == 0 -> {
            Log.w(SR_TAG, "Stall at $pos ms; re-syncing in place")
            resyncInPlace(p, pos)
        }
        stage == DECODER_SWITCH_STAGE -> {
            Log.w(SR_TAG, "Stall at $pos ms persists; switching decoder")
            switchDecoderAndReload(p, pos, keepHardwarePreference = false)
        }
        else -> {
            if (!canSkip) return
            val steps = if (network) NUDGE_STEPS_MS else LOCAL_NUDGE_STEPS_MS
            val idx = (if (stage < DECODER_SWITCH_STAGE) stage - 1 else stage - 2).coerceIn(0, steps.size - 1)
            val step = steps[idx]
            val dur = p.duration.takeIf { it > 0L && it != C.TIME_UNSET }
            var target = pos + step
            if (dur != null) target = target.coerceAtMost((dur - 50L).coerceAtLeast(pos))
            if (target <= pos) return
            if (!network) _isBuffering.value = false
            Log.w(SR_TAG, "Stall at $pos ms; silent auto-skip to next clean frame after $target ms")
            s.addBadRange((pos - 200L).coerceAtLeast(0L), target)
            seekNextSync(p, target)
        }
    }
}

@OptIn(UnstableApi::class)
private fun resyncInPlace(p: ExoPlayer, pos: Long) = seekExact(p, pos)

@OptIn(UnstableApi::class)
private fun seekExact(p: ExoPlayer, targetMs: Long) {
    p.setSeekParameters(SeekParameters.EXACT)
    p.seekTo(targetMs.coerceAtLeast(0L))
}

/**
 * Jump forward to the first KEY frame at or after [targetMs]. After damage the previous key frame is part of the
 * damaged picture group, so an exact seek would decode the broken frames again; the next key frame is clean.
 */
@OptIn(UnstableApi::class)
private fun ViauraPlayerController.seekNextSync(p: ExoPlayer, targetMs: Long) {
    p.setSeekParameters(SeekParameters.NEXT_SYNC)
    p.seekTo(targetMs.coerceAtLeast(0L))
    restoreSeekParametersLater(p)
}

@OptIn(UnstableApi::class)
private fun ViauraPlayerController.restoreSeekParametersLater(p: ExoPlayer) {
    mainHandler.postDelayed({
        if (!isReleased && exoPlayer === p) {
            p.setSeekParameters(if (preciseSeekingEnabled) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        }
    }, 2_500L)
}

/** When playback reaches a spot that was already jumped over (e.g. after the user slid back), skip it again silently. */
@OptIn(UnstableApi::class)
private fun ViauraPlayerController.skipKnownBadRange(p: ExoPlayer, pos: Long, now: Long): Boolean {
    val s = recovery
    val state = p.playbackState
    if (s.badRanges.isEmpty() || !p.playWhenReady || state == Player.STATE_IDLE || state == Player.STATE_ENDED || now - s.lastBadSkipAt < 350L) {
        return false
    }
    for (r in s.badRanges) {
        if (pos >= r[0] && pos < r[1] - 30L) {
            s.lastBadSkipAt = now
            s.lastProgressAt = now
            s.bufferingSince = 0L
            // The jump is deliberate: do not let the stall detector treat the short re-buffer after it as a new problem.
            s.quietUntil = now + 1_200L
            if (!isNetworkSource()) _isBuffering.value = false
            Log.w(SR_TAG, "Reached a damaged part at $pos ms; skipping it in one jump to ${r[1]} ms")
            seekNextSync(p, r[1])
            return true
        }
    }
    return false
}

@OptIn(UnstableApi::class)
private fun hasAlternativeDecoder(mime: String?, failing: String?, policy: DecoderPolicy): Boolean {
    if (mime.isNullOrBlank() || failing.isNullOrBlank()) return false
    return try {
        MediaCodecSelector.DEFAULT.getDecoderInfos(mime, false, false)
            .any { it.name != failing && !policy.blacklist.contains(it.name) }
    } catch (_: Throwable) {
        false
    }
}

@OptIn(UnstableApi::class)
private fun ViauraPlayerController.switchDecoderAndReload(p: ExoPlayer, resumeMs: Long, keepHardwarePreference: Boolean) {
    val name = recovery.decoderName
    val mime = p.videoFormat?.sampleMimeType
    if (!keepHardwarePreference && hasAlternativeDecoder(mime, name, decoderPolicy)) {
        decoderPolicy.blacklist.add(name!!)
        decoderPolicy.triedNames.add(name)
        decoderPolicy.retries++
    }
    reloadPlayerAt(resumeMs, rebuildPlayer = true, play = _playWhenReady.value)
}

/** Rebuilds the media source (and optionally the whole player / codec) at [positionMs]. Last-resort step. */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.reloadPlayerAt(positionMs: Long, rebuildPlayer: Boolean, play: Boolean) {
    if (isReleased) return
    val view = engineView ?: return
    val path = currentFilePath ?: return
    if (rebuildPlayer) {
        discardPlayerForFallback()
        ensureExoPlayerCreated(view)
        view.bindVideoSurface(exoPlayer, force = true)
    }
    loadVideoInternal(path, positionMs.coerceAtLeast(0L), keepFallbackStage = true)
    if (play) try { exoPlayer?.play() } catch (_: Throwable) {}
}

/**
 * Online streams: decoder errors go through the same hardware -> software ladder as local files; short network
 * hiccups reconnect at the same position (twice at most) before the error is shown to the rest of the app.
 */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.smartRecoverFromPlayerError(
    error: PlaybackException,
    player: ExoPlayer,
    path: String
): Boolean {
    if (!isNetworkSource() || path.isBlank()) return false
    val f = analyzeDecoderFailure(error)
    if (f.isDecoderError || f.isAudioTrackError) {
        return tryLocalPlaybackFallback(error, player, path)
    }
    when (error.errorCode) {
        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
            player.seekToDefaultPosition()
            player.prepare()
            return true
        }
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> {
            val s = recovery
            if (s.netReloads >= 2) return false
            s.netReloads++
            val pos = if (mediaReady) player.currentPosition.coerceAtLeast(0L) else lastLoadStartMs
            s.netReloadSpotMs = pos
            val delayMs = 400L * s.netReloads
            Log.w(SR_TAG, "Network error ${error.errorCodeName}; reconnecting at $pos ms (try ${s.netReloads})")
            mainHandler.postDelayed({
                if (!isReleased && currentFilePath == path) {
                    reloadPlayerAt(pos, rebuildPlayer = false, play = _playWhenReady.value)
                }
            }, delayMs)
            return true
        }
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> {
            val resumeAt = if (mediaReady) player.currentPosition.coerceAtLeast(0L) else lastLoadStartMs
            return trySkipDamagedSpot(error, player, analyzeDecoderFailure(error), resumeAt)
        }
    }
    return false
}

/**
 * Damaged data (corrupted frames / chunks): instead of rebuilding the player or blacklisting a perfectly good
 * decoder, the same player is re-prepared at the NEXT CLEAN KEY FRAME, found directly with a MediaExtractor look-up
 * (local files), so playback continues exactly where the picture is playable again. If that spot is damaged as well
 * the distance grows (up to 8 min). No toast, no buffering spinner, the video track is never switched off for it.
 * Works the same in Smart, HW+, HW and SW decoder modes. Returns false when the error is not caused by damaged data
 * (incompatible decoder, a decoder failing on every frame of a file).
 */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.trySkipDamagedSpot(
    error: PlaybackException,
    player: ExoPlayer,
    failure: DecoderFailure,
    resumeAt: Long,
    force: Boolean = false
): Boolean {
    if (isReleased) return false
    val s = recovery
    val code = error.errorCode
    // Audio decoder / AudioTrack / unsupported format errors can never be fixed by skipping video timestamps.
    if (failure.isAudioTrackError || (failure.isDecoderError && failure.trackType == C.TRACK_TYPE_AUDIO)) return false
    val incompatible = code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
        code == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
        code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
        failure.isFormatUnsupported
    if (incompatible) return false
    val playedBefore = s.frameCounter.get() - s.framesAtLoad >= 12L ||
        (mediaReady && resumeAt - lastLoadStartMs >= 1_500L)
    val corruptDecode = failure.isDecoderError && (playedBefore || s.damageSkipsTotal < 12 || force)
    val damagedContainer = !failure.isDecoderError && isChunkOrContainerError(error)
    if (!force && !corruptDecode && !damagedContainer) return false

    val now = SystemClock.elapsedRealtime()
    if (now - s.lastDamageAt > DAMAGE_SPOT_RESET_MS) s.damageSkips = 0
    if (!force && corruptDecode && s.damageSkipsTotal >= DAMAGE_DECODER_TOTAL_LIMIT) return false
    if (!force && damagedContainer && s.damageSkipsTotal >= DAMAGE_CONTAINER_TOTAL_LIMIT) return false
    val extra = DAMAGE_SKIP_STEPS_MS[s.damageSkips.coerceAtMost(DAMAGE_SKIP_STEPS_MS.size - 1)]
    s.damageSkips++
    s.damageSkipsTotal++
    s.lastDamageAt = now

    // Several jumps on one spot: maybe the decoder (not the data) is the problem. Try the next decoder once, then go on.
    if (corruptDecode && s.damageSkips == DAMAGE_DECODER_SWITCH_AFTER + 1 &&
        hasAlternativeDecoder(player.videoFormat?.sampleMimeType, s.decoderName, decoderPolicy)
    ) {
        Log.w(SR_TAG, "Repeated decode errors near $resumeAt ms; trying the next decoder")
        switchDecoderAndReload(player, resumeAt + 1_500L, keepHardwarePreference = false)
        return true
    }

    val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET }
    if (mediaReady && dur != null && resumeAt > 2_000L && resumeAt >= dur - 400L) {
        Log.w(SR_TAG, "Damaged data until the end of the file at $resumeAt ms; finishing playback")
        _isBuffering.value = false
        _isInitialStreamLoading.value = false
        _isPlaying.value = false
        _eofReached.value = true
        try { player.pause() } catch (_: Throwable) {}
        return true
    }

    val base = resumeAt + extra + 150L
    s.addBadRange((resumeAt - 200L).coerceAtLeast(0L), base)
    s.quietUntil = now + 4_000L
    s.stallStage = 0
    s.stallSpotMs = -1L
    s.bufferingSince = 0L
    s.lastProgressAt = now
    s.frameMarkCount = -1L
    s.frameMarkAt = now
    _isBuffering.value = false
    _isInitialStreamLoading.value = false

    val token = ++s.jumpToken
    val localPath = currentFilePath?.let {
        when {
            it.startsWith("/") -> it
            it.startsWith("file://", true) -> Uri.parse(it).path
            else -> null
        }
    }
    fun jump(found: Long?) {
        if (isReleased || exoPlayer !== player || token != s.jumpToken) return
        var target = found ?: base
        if (dur != null) target = target.coerceAtMost(dur - 100L)
        val after = SystemClock.elapsedRealtime()
        s.quietUntil = after + 1_000L
        s.lastProgressAt = after
        Log.w(SR_TAG, "Damaged data at $resumeAt ms (${error.errorCodeName}); continuing at the next clean frame, $target ms")
        s.addBadRange((resumeAt - 200L).coerceAtLeast(0L), target)
        try {
            player.seekTo(target)
            player.prepare()
            if (_playWhenReady.value) player.play()
        } catch (_: Throwable) {}
    }
    if (localPath == null) {
        try { player.setSeekParameters(SeekParameters.NEXT_SYNC) } catch (_: Throwable) {}
        jump(null)
        restoreSeekParametersLater(player)
    } else {
        playerScope.launch {
            val found = nextKeyFrameMs(localPath, base)
            mainHandler.post { jump(found) }
        }
    }
    return true
}

/** Time (ms) of the first video key frame at or after [fromMs], or null when it cannot be determined. */
private fun nextKeyFrameMs(path: String, fromMs: Long): Long? {
    val ex = MediaExtractor()
    return try {
        ex.setDataSource(path)
        var video = -1
        for (i in 0 until ex.trackCount) {
            val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("video/")) { video = i; break }
        }
        if (video < 0) {
            null
        } else {
            ex.selectTrack(video)
            ex.seekTo(fromMs * 1_000L, MediaExtractor.SEEK_TO_NEXT_SYNC)
            val t = ex.sampleTime
            if (t < 0L) null else (t / 1_000L).takeIf { it >= fromMs }
        }
    } catch (_: Throwable) {
        null
    } finally {
        try { ex.release() } catch (_: Throwable) {}
    }
}

// ---------------------------------------------------------------------------------------------
// Video output: freeze with running clock, and black screen after screen OFF/ON
// ---------------------------------------------------------------------------------------------

@OptIn(UnstableApi::class)
private fun ViauraPlayerController.checkVideoFrames(p: ExoPlayer, pos: Long, now: Long) {
    val s = recovery
    val view = engineView
    val fps = p.videoFormat?.frameRate ?: -1f
    val applicable = p.isPlaying && view != null && view.hasLiveSurface() &&
        p.videoFormat != null && p.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO) &&
        (fps <= 0f || fps >= 5f)
    val frames = s.frameCounter.get()
    if (!applicable || frames != s.frameMarkCount) {
        s.frameMarkCount = frames
        s.frameMarkPos = pos
        s.frameMarkAt = now
        return
    }
    val freezeMs = if (isNetworkSource()) FRAME_FREEZE_MS else LOCAL_FRAME_FREEZE_MS
    if (pos - s.frameMarkPos >= freezeMs && now - s.frameMarkAt >= freezeMs) {
        s.frameMarkPos = pos
        s.frameMarkAt = now
        if (!isNetworkSource() && !s.surfaceLost && now - s.lastVideoRecoveryAt > 20_000L) {
            // Audio runs on a frozen picture inside a local file: the video data is damaged. Re-binding the surface or
            // re-seeking to the same place would decode the same damaged frames again, so jump past it instead.
            Log.w(SR_TAG, "Picture frozen while audio plays at $pos ms; skipping the damaged part")
            recoverStall(p, pos, now, canSkip = true)
            return
        }
        recoverVideoOutput("no frames while the clock runs")
    }
}

/**
 * Video output ladder (audio is never restarted in steps 0 and 1):
 *  0) rebind the render surface + flush codec at exact position,
 *  1) re-sync + clear/rebind surface again,
 *  2) rebuild the player at the same position with the same decoder,
 *  3) same but with the next decoder.
 */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.recoverVideoOutput(reason: String) {
    if (isReleased) return
    val p = exoPlayer ?: return
    val view = engineView ?: return
    val s = recovery
    val now = SystemClock.elapsedRealtime()
    val stage = if (now - s.lastVideoRecoveryAt > 20_000L) 0 else s.videoStage
    s.lastVideoRecoveryAt = now
    s.videoStage = stage + 1
    val pos = p.currentPosition.coerceAtLeast(0L)
    Log.w(SR_TAG, "Video output recovery stage $stage ($reason) at $pos ms")
    when (stage) {
        0 -> {
            p.clearVideoSurface()
            view.bindVideoSurface(p, force = true)
            seekExact(p, pos)
        }
        1 -> {
            view.invalidateSurfaceBinding()
            p.clearVideoSurface()
            view.bindVideoSurface(p, force = true)
            seekExact(p, pos)
        }
        2 -> reloadPlayerAt(pos, rebuildPlayer = true, play = _playWhenReady.value)
        else -> switchDecoderAndReload(p, pos, keepHardwarePreference = false)
    }
    s.frameMarkCount = -1L
    s.frameMarkAt = now
}

internal fun ViauraPlayerController.onVideoSurfaceLostImpl() {
    recovery.surfaceLost = true
    recovery.checkToken++
    try { exoPlayer?.clearVideoSurface() } catch (_: Throwable) {}
}

internal fun ViauraPlayerController.onVideoSurfaceRestoredImpl() {
    if (isReleased) return
    scheduleVideoOutputCheck(120L)
}

/**
 * After the screen turns ON / the app returns / the surface is re-created: make sure the player is bound to the live
 * surface and that frames really reach it. Paused video gets its current frame redrawn (a fresh surface is empty);
 * playing video that shows no frames goes through [recoverVideoOutput]. The playback position is never changed.
 */
internal fun ViauraPlayerController.scheduleVideoOutputCheck(delayMs: Long) {
    val token = ++recovery.checkToken
    val startedAt = SystemClock.elapsedRealtime()
    mainHandler.postDelayed({ runVideoOutputCheck(token, startedAt, 0) }, delayMs)
}

@OptIn(UnstableApi::class)
private fun ViauraPlayerController.runVideoOutputCheck(token: Int, startedAt: Long, attempt: Int) {
    val s = recovery
    if (isReleased || token != s.checkToken) return
    val p = exoPlayer ?: return
    val view = engineView ?: return
    if (p.videoFormat == null || !p.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) return
    val now = SystemClock.elapsedRealtime()
    if (!view.hasLiveSurface()) {
        if (now - startedAt < 4_000L) {
            mainHandler.postDelayed({ runVideoOutputCheck(token, startedAt, attempt) }, 250L)
        }
        return
    }
    view.bindVideoSurface(p, force = true)
    if (p.playbackState != Player.STATE_READY) {
        if (attempt < 6) mainHandler.postDelayed({ runVideoOutputCheck(token, startedAt, attempt + 1) }, 500L)
        return
    }
    if (!p.playWhenReady) {
        if (s.surfaceLost) {
            s.surfaceLost = false
            seekExact(p, p.currentPosition)
        }
        return
    }
    val base = s.frameCounter.get()
    mainHandler.postDelayed({
        if (!isReleased && token == s.checkToken) {
            val pl = exoPlayer
            if (pl != null && pl.isPlaying && s.frameCounter.get() == base) {
                recoverVideoOutput("no frames after the surface came back")
            } else {
                s.surfaceLost = false
            }
        }
    }, 280L)
}

/**
 * The Matroska reader found damaged data it had to jump over: the lost part of the timeline is registered at once, so
 * playback leaves it in a single jump right before it is reached (no creeping, no frozen picture, no pause) and a later
 * seek into it is pushed forward as well.
 */
internal fun ViauraPlayerController.installDamagedRangeListener(handler: AssHandler) {
    handler.damagedRangeListener = { startMs, endMs ->
        mainHandler.post {
            if (!isReleased && endMs > startMs) {
                Log.w(SR_TAG, "Damaged part of the file found: $startMs..$endMs ms")
                recovery.addBadRange((startMs - 150L).coerceAtLeast(0L), endMs)
            }
        }
    }
}

/** True for a few seconds after a silent skip / recovery step, so the play button does not flicker while the player re-buffers. */
internal fun ViauraPlayerController.isSilentRecoveryActive(): Boolean {
    val s = recovery
    val last = maxOf(s.lastActionAt, s.lastBadSkipAt, s.lastDamageAt)
    return last > 0L && SystemClock.elapsedRealtime() - last < 4_000L
}
