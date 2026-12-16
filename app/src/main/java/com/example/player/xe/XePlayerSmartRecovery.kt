package com.example.player

import android.content.Context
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.min

private const val SR_TAG = "ViauraSmartRecovery"

/** Local file: buffering this long means the chunk is damaged -> auto-jump immediately without showing buffering. */
private const val LOCAL_BUFFER_STALL_MS = 120L
/** Local file: position did not move while playing. */
private const val LOCAL_FREEZE_MS = 320L
/** Online: position did not move while playing. */
private const val FREEZE_MS = 900L
/** Online: data is buffered ahead but the decoder does not start. */
private const val REMOTE_DECODE_STALL_MS = 2_500L
/** Online: nothing arrives from the network at all. */
private const val REMOTE_NET_STALL_MS = 12_000L
/** Minimum gap between two recovery actions so each one gets time to work. */
private const val ACTION_GAP_MS = 180L
/** Clock keeps running but no video frame reached the screen. */
private const val LOCAL_FRAME_FREEZE_MS = 850L
private const val REMOTE_FRAME_FREEZE_MS = 1_600L
/** Playback must produce new frames & advance cleanly for this long before resetting escalation. */
private const val HEALTHY_RECOVERY_MS = 2_000L
/** Exponential forward steps (ms) to skip brief glitches OR multi-minute corrupted segments cleanly. */
private val NUDGE_STEPS_MS = longArrayOf(350L, 850L, 2_000L, 4_500L, 10_000L, 20_000L, 40_000L, 60_000L)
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
    @Volatile var healthySinceAt = 0L
    @Volatile var healthyBaseFrames = 0L
    @Volatile var probeInFlight = false
    @Volatile var midStreamDecodeSkips = 0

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

    fun isInUserSeekWindow(): Boolean = SystemClock.elapsedRealtime() < quietUntil

    fun hasRenderedHealthyFrames(): Boolean = frameCounter.get() >= 8L

    fun onUserSeek(isLocalMedia: Boolean = true) {
        val now = SystemClock.elapsedRealtime()
        quietUntil = now + if (isLocalMedia) 700L else 2_200L
        stallStage = 0
        stallSpotMs = -1L
        bufferingSince = 0L
        lastProgressAt = now
        frameMarkAt = now
        frameMarkCount = -1L
        healthySinceAt = 0L
        healthyBaseFrames = frameCounter.get()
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
        if (!keepHistory) {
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
            healthySinceAt = 0L
            healthyBaseFrames = 0L
            probeInFlight = false
            midStreamDecodeSkips = 0
        } else {
            healthySinceAt = 0L
            probeInFlight = false
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Hooks installed on every ExoPlayer instance
// ---------------------------------------------------------------------------------------------

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.installSmartPlaybackHooks(player: ExoPlayer, appCtx: Context) {
    val s = recovery
    player.setVideoFrameMetadataListener(VideoFrameMetadataListener { _, _, _, _ ->
        s.frameCounter.incrementAndGet()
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
    s.capShortSide = DeviceQualityCap.maxDecodableHeight() ?: Int.MAX_VALUE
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
        recovery.capShortSide = DeviceQualityCap.maxDecodableHeight() ?: Int.MAX_VALUE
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
    val currentFrames = s.frameCounter.get()
    if (pos != s.lastPosMs) {
        s.lastPosMs = pos
        s.lastProgressAt = now
        if (s.stallSpotMs >= 0L) {
            if (s.healthySinceAt == 0L) {
                s.healthySinceAt = now
                s.healthyBaseFrames = currentFrames
            } else if (currentFrames > s.healthyBaseFrames + 6L &&
                now - s.healthySinceAt >= HEALTHY_RECOVERY_MS &&
                pos - s.stallSpotMs > 1_500L
            ) {
                s.stallStage = 0
                s.stallSpotMs = -1L
                s.healthySinceAt = 0L
                s.midStreamDecodeSkips = 0
            }
        }
        if (s.netReloadSpotMs >= 0L && abs(pos - s.netReloadSpotMs) > 8_000L) {
            s.netReloads = 0
            s.netReloadSpotMs = -1L
        }
    } else if (state == Player.STATE_READY && p.isPlaying && now - s.lastProgressAt >= (if (network) FREEZE_MS else LOCAL_FREEZE_MS)) {
        s.healthySinceAt = 0L
        recoverStall(p, pos, now, canSkip = true)
    }
    if (state == Player.STATE_READY) checkVideoFrames(p, pos, now)
}

/**
 * Silent corruption/stall ladder:
 *  - Remote streams: first re-sync in place (stage 0), then exponential NEXT_SYNC jumps.
 *  - Local/seekable files: skip immediately past damaged frames using NEXT_SYNC (so ExoPlayer lands on
 *    a clean keyframe without decoding corrupted frames) + background MediaExtractor sync probe to jump
 *    over multi-second or multi-minute damaged clips in a single hop, with zero visible buffering.
 */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.recoverStall(p: ExoPlayer, pos: Long, now: Long, canSkip: Boolean) {
    val s = recovery
    val network = isNetworkSource()
    if (now - s.lastActionAt < ACTION_GAP_MS) return
    if (s.stallSpotMs < 0L || (s.stallStage == 0 && abs(pos - s.stallSpotMs) > 4_000L)) {
        s.stallSpotMs = pos
        // Local/downloaded files never benefit from re-seeking to the same broken millisecond: jump ahead immediately
        s.stallStage = if (!network) 1 else 0
    }
    s.healthySinceAt = 0L
    s.lastActionAt = now
    s.lastProgressAt = now
    s.bufferingSince = if (p.playbackState == Player.STATE_BUFFERING) now else 0L
    val stage = s.stallStage++
    when {
        stage == 0 -> {
            Log.w(SR_TAG, "Stall at $pos ms; re-syncing in place")
            resyncInPlace(p, pos)
        }
        else -> {
            if (!canSkip) return
            val stepIdx = (stage - 1).coerceAtMost(NUDGE_STEPS_MS.lastIndex)
            val step = NUDGE_STEPS_MS[stepIdx]
            val dur = p.duration.takeIf { it > 0L && it != C.TIME_UNSET }
            var target = pos + step
            if (dur != null) target = target.coerceAtMost((dur - 50L).coerceAtLeast(pos))
            if (!network) _isBuffering.value = false
            if (target > pos) {
                Log.w(SR_TAG, "Stall/corruption at $pos ms (stage=$stage); silent keyframe skip to $target ms")
                s.addBadRange((pos - 200L).coerceAtLeast(0L), target)
                seekNextSync(p, target)
                if (!network) launchBackgroundCleanKeyframeProbe(pos, dur ?: 0L)
            } else if (stage >= NUDGE_STEPS_MS.size && network) {
                Log.w(SR_TAG, "Remote stall at $pos ms persists; switching decoder")
                switchDecoderAndReload(p, pos, keepHardwarePreference = false)
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun ViauraPlayerController.launchBackgroundCleanKeyframeProbe(fromMs: Long, durationMs: Long) {
    val s = recovery
    if (s.probeInFlight) return
    val path = currentFilePath ?: return
    val ctx = engineView?.context?.applicationContext ?: return
    if (isNetworkSource() || archiveStreamMode) return
    s.probeInFlight = true
    playerScope.launch(Dispatchers.IO) {
        try {
            val cleanMs = probeNextCleanKeyframeMs(ctx, path, fromMs, durationMs)
            if (cleanMs != null && !isReleased && currentFilePath == path) {
                mainHandler.post {
                    val p = exoPlayer
                    if (!isReleased && p != null && currentFilePath == path) {
                        val cur = p.currentPosition.coerceAtLeast(0L)
                        // If playback is still stuck near the damaged spot or has not moved past cleanMs - 400ms,
                        // jump straight to the clean keyframe cluster in one hop.
                        if (cur >= fromMs - 400L && cur < cleanMs - 450L &&
                            (p.playbackState == Player.STATE_BUFFERING || s.stallStage > 0 || s.frameCounter.get() == s.frameMarkCount)
                        ) {
                            s.addBadRange((fromMs - 200L).coerceAtLeast(0L), cleanMs)
                            _isBuffering.value = false
                            Log.w(SR_TAG, "Probe jumping straight to clean keyframe $cleanMs ms (from $cur ms)")
                            seekNextSync(p, cleanMs)
                        }
                    }
                }
            }
        } finally {
            s.probeInFlight = false
        }
    }
}

@OptIn(UnstableApi::class)
private fun resyncInPlace(p: ExoPlayer, pos: Long) = seekExact(p, pos)

@OptIn(UnstableApi::class)
internal fun seekNextSync(p: ExoPlayer, targetMs: Long) {
    p.setSeekParameters(SeekParameters.NEXT_SYNC)
    p.seekTo(targetMs.coerceAtLeast(0L))
}

@OptIn(UnstableApi::class)
private fun seekExact(p: ExoPlayer, targetMs: Long) {
    p.setSeekParameters(SeekParameters.EXACT)
    p.seekTo(targetMs.coerceAtLeast(0L))
}

/** When playback reaches a spot that was already jumped over (e.g. after the user slid back), skip it again silently. */
@OptIn(UnstableApi::class)
private fun ViauraPlayerController.skipKnownBadRange(p: ExoPlayer, pos: Long, now: Long): Boolean {
    val s = recovery
    val state = p.playbackState
    if (s.badRanges.isEmpty() || !p.playWhenReady || state == Player.STATE_IDLE || state == Player.STATE_ENDED || now - s.lastBadSkipAt < 250L) {
        return false
    }
    for (r in s.badRanges) {
        if (pos >= r[0] && pos < r[1] - 30L) {
            s.lastBadSkipAt = now
            s.lastProgressAt = now
            s.bufferingSince = 0L
            if (!isNetworkSource()) _isBuffering.value = false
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
    if (analyzeDecoderFailure(error).isDecoderError) {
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
    }
    return false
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
    val freezeLimit = if (isNetworkSource()) REMOTE_FRAME_FREEZE_MS else LOCAL_FRAME_FREEZE_MS
    if (pos - s.frameMarkPos >= freezeLimit && now - s.frameMarkAt >= freezeLimit) {
        s.frameMarkPos = pos
        s.frameMarkAt = now
        if (s.surfaceLost) {
            recoverVideoOutput("no frames while the clock runs (surface lost)")
        } else {
            // Live surface + clock/audio advancing with zero video frames = corrupted video frames in stream!
            // Jump directly past the broken frames to the next clean keyframe without reloading audio/player.
            Log.w(SR_TAG, "Video frames frozen at $pos ms while clock advances; auto-skipping corrupted segment")
            s.healthySinceAt = 0L
            recoverStall(p, pos, now, canSkip = true)
        }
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
