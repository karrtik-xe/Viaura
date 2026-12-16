package com.example.player

import android.media.MediaCodec
import android.util.Log
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import java.util.concurrent.ConcurrentHashMap

private const val FB_TAG = "ViauraDecoderFallback"

/** Hard cap on automatic recovery attempts for one media item (prevents any retry loop). */
internal const val MAX_DECODER_RETRIES = 24

/**
 * Per-media decoder state shared by the renderers factory and the error handler.
 *
 * Old behaviour: after a decoder failure the retry stages only allowed Google's software decoders
 * (`c2.android.*`), which is the weakest decoder for HEVC (no 10-bit / 4K+ / high level), so playback
 * failed with "Decoder failed: c2.android.hevc.decoder" and the player closed. Now every decoder the
 * device offers is tried (hardware first), a decoder that failed is blacklisted, then MediaCodec
 * synchronous mode is tried, and finally the failing track type is dropped so audio/subtitles still play.
 * Feature: Media3 Xe Engine. Documented in: brain/categories/player-xe-engine.md.
 */
internal class DecoderPolicy {
    val blacklist: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val triedNames: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val disabledTrackTypes: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    @Volatile var preferSoftware: Boolean = false
    @Volatile var syncCodecQueueing: Boolean = false
    @Volatile var retries: Int = 0
    /** Chunk jumps (ms) past a damaged spot of a local file when a chunk/container can't be read there; exponential steps so even multi-minute holes jump quickly. */
    val skipAheadSteps: LongArray = longArrayOf(450L, 1_000L, 2_200L, 5_000L, 11_000L, 22_000L, 45_000L, 60_000L)
    /** How many times playback jumped over a damaged part of the file. */
    @Volatile var skipAheadCount: Int = 0

    fun isDirty(): Boolean =
        retries > 0 || skipAheadCount > 0 || syncCodecQueueing || blacklist.isNotEmpty() || disabledTrackTypes.isNotEmpty()

    fun reset() {
        blacklist.clear()
        triedNames.clear()
        disabledTrackTypes.clear()
        syncCodecQueueing = false
        retries = 0
        skipAheadCount = 0
    }
}

@OptIn(UnstableApi::class)
internal fun isSoftwareDecoder(info: MediaCodecInfo): Boolean =
    info.softwareOnly ||
        info.name.startsWith("OMX.google.", true) ||
        info.name.startsWith("c2.android.", true) ||
        info.name.startsWith("c2.google.", true)

/** Every device decoder for the mime type, minus blacklisted ones; hardware first (software first if the user asked for it). */
@OptIn(UnstableApi::class)
internal fun buildViauraCodecSelector(policy: DecoderPolicy): MediaCodecSelector =
    MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        val usable = if (policy.blacklist.isEmpty()) all else all.filterNot { policy.blacklist.contains(it.name) }
        if (policy.preferSoftware) {
            usable.sortedBy { if (isSoftwareDecoder(it)) 0 else 1 }
        } else {
            usable.sortedBy { if (isSoftwareDecoder(it)) 1 else 0 }
        }
    }

internal class DecoderFailure(
    val codecNames: List<String>,
    val trackType: Int,
    val mimeType: String?,
    val isDecoderError: Boolean
)

@OptIn(UnstableApi::class)
internal fun analyzeDecoderFailure(error: PlaybackException): DecoderFailure {
    val names = LinkedHashSet<String>()
    var mime: String? = null
    var isDecoder = when (error.errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true
        else -> false
    }
    var t: Throwable? = error
    var depth = 0
    while (t != null && depth < 10) {
        val cur: Throwable = t
        when (cur) {
            is MediaCodecDecoderException -> {
                cur.codecInfo?.name?.let { names.add(it) }
                isDecoder = true
            }
            is MediaCodecRenderer.DecoderInitializationException -> {
                cur.codecInfo?.name?.let { names.add(it) }
                if (mime == null) mime = cur.mimeType
                isDecoder = true
            }
            is MediaCodec.CodecException -> isDecoder = true
        }
        val next = cur.cause
        t = if (next === cur) null else next
        depth++
    }
    val rendererMime = (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType
    val finalMime = rendererMime ?: mime
    val type = if (finalMime != null) MimeTypes.getTrackType(finalMime) else C.TRACK_TYPE_UNKNOWN
    return DecoderFailure(names.toList(), type, finalMime, isDecoder)
}

/** True for container/parser/chunk errors including IllegalStateException ("No valid ..."), EOF, or out-of-range reads. */
@OptIn(UnstableApi::class)
internal fun isChunkOrContainerError(error: PlaybackException): Boolean {
    when (error.errorCode) {
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_UNSPECIFIED -> return true
    }
    var t: Throwable? = error
    var depth = 0
    while (t != null && depth < 10) {
        when (t) {
            is IllegalStateException,
            is IllegalArgumentException,
            is IndexOutOfBoundsException,
            is java.io.EOFException -> return true
        }
        val next = t.cause
        t = if (next === t) null else next
        depth++
    }
    return false
}

/** Number of non-blacklisted decoders still available for [mimeType]; null when it can't be determined. */
@OptIn(UnstableApi::class)
private fun remainingDecoders(mimeType: String?, policy: DecoderPolicy): Int? {
    if (mimeType.isNullOrBlank()) return null
    return try {
        MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, false, false)
            .count { !policy.blacklist.contains(it.name) }
    } catch (_: Throwable) {
        null
    }
}

internal fun ViauraPlayerController.decoderFailureSummary(base: String): String {
    val tried = decoderPolicy.triedNames
    return if (tried.isEmpty()) base else "$base (tried: ${tried.joinToString(", ")})"
}

/** Drops the current ExoPlayer so the next [ensureExoPlayerCreated] builds one with the current [DecoderPolicy]. */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.discardPlayerForFallback() {
    releaseAudioFx()
    val old = exoPlayer
    exoPlayer = null
    try { old?.release() } catch (_: Throwable) {}
}

/**
 * Local-file recovery ladder. Returns true when a retry was started.
 *  1. blacklist the decoder that failed and retry with the next one the device offers (hardware, then software)
 *  2. all decoders failed -> retry them once in MediaCodec synchronous mode (+ plain extractors)
 *  3. still failing -> disable only the failing track type (video or audio) so the rest keeps playing
 * Container/parser errors first restart the player at the same position once, then jump over the unreadable spot (small steps, 0.4 s up to 12 s), then use the plain-extractor stage once;
 * other non-decoder errors go straight to the plain-extractor stage once.
 */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.tryLocalPlaybackFallback(
    error: PlaybackException,
    player: ExoPlayer,
    path: String
): Boolean {
    val policy = decoderPolicy
    val view = engineView ?: return false
    if (policy.retries >= MAX_DECODER_RETRIES || path.isBlank()) return false
    val f = analyzeDecoderFailure(error)
    var resumeAt = if (mediaReady) player.currentPosition.coerceAtLeast(0L) else lastLoadStartMs.coerceAtLeast(0L)

    if (f.isDecoderError) {
        // Mid-playback decoding failure after healthy frames already rendered = corrupted frames in the video,
        // NOT an unsupported codec. Skip past the damaged segment immediately instead of blacklisting the working decoder!
        val midStreamCorruption = recovery.hasRenderedHealthyFrames() && recovery.midStreamDecodeSkips < 8
        if (midStreamCorruption) {
            val skipIdx = recovery.midStreamDecodeSkips++
            val jump = policy.skipAheadSteps[skipIdx.coerceAtMost(policy.skipAheadSteps.lastIndex)]
            val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET }
            val startAt = resumeAt
            var target = startAt + jump
            if (dur != null) target = target.coerceAtMost((dur - 50L).coerceAtLeast(startAt))
            if (target > startAt) {
                Log.w(FB_TAG, "Mid-stream codec error (${f.codecNames}) at $startAt ms; skipping corrupted segment to $target ms")
                recovery.addBadRange((startAt - 200L).coerceAtLeast(0L), target)
                recovery.stallSpotMs = startAt
                recovery.stallStage = (skipIdx + 2).coerceAtLeast(1)
                _isBuffering.value = false
                _isInitialStreamLoading.value = false
                policy.retries++
                // Try fast in-place NEXT_SYNC recovery on the existing player first (keeps audio & surface smooth)
                return try {
                    seekNextSync(player, target)
                    player.prepare()
                    if (_playWhenReady.value) player.play()
                    true
                } catch (_: Throwable) {
                    discardPlayerForFallback()
                    ensureExoPlayerCreated(view)
                    view.bindVideoSurface(exoPlayer, force = true)
                    loadVideoInternal(path, target, keepFallbackStage = true)
                    try { exoPlayer?.play() } catch (_: Throwable) {}
                    true
                }
            }
        }
        var progress = false
        for (n in f.codecNames) {
            policy.triedNames.add(n)
            if (policy.blacklist.add(n)) progress = true
        }
        val remaining = remainingDecoders(f.mimeType, policy)
        val canTryAnother = progress && (remaining == null || remaining > 0)
        if (canTryAnother) {
            localFallbackStage = maxOf(localFallbackStage, 1)
            Log.w(FB_TAG, "Decoder ${f.codecNames} failed for ${f.mimeType}; trying next decoder ($remaining left)")
        } else if (!policy.syncCodecQueueing) {
            policy.syncCodecQueueing = true
            policy.blacklist.clear()
            localFallbackStage = 2
            Log.w(FB_TAG, "All decoders failed for ${f.mimeType}; retrying in MediaCodec synchronous mode")
        } else if ((f.trackType == C.TRACK_TYPE_VIDEO || f.trackType == C.TRACK_TYPE_AUDIO) &&
            policy.disabledTrackTypes.add(f.trackType)
        ) {
            localFallbackStage = 3
            val what = if (f.trackType == C.TRACK_TYPE_VIDEO) "Video" else "Audio"
            val rest = if (f.trackType == C.TRACK_TYPE_VIDEO) "playing audio only" else "playing without sound"
            Log.w(FB_TAG, "$what decoder unusable on this device; $rest")
            val ctx = view.context.applicationContext
            mainHandler.post {
                try {
                    Toast.makeText(ctx, "$what format not supported by this device's decoders - $rest", Toast.LENGTH_LONG).show()
                } catch (_: Throwable) {}
            }
        } else {
            return false
        }
    } else {
        val chunkError = isChunkOrContainerError(error)
        if (chunkError && policy.skipAheadCount < policy.skipAheadSteps.size) {
            // Damaged chunk (including "IllegalStateException: No valid ..."): jump directly to the next clean keyframe
            // without showing buffering or restarting at the same broken offset.
            val jump = policy.skipAheadSteps[policy.skipAheadCount++]
            val startAt = resumeAt
            val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET }
            resumeAt = startAt + jump
            if (dur != null) resumeAt = resumeAt.coerceAtMost((dur - 50L).coerceAtLeast(startAt))
            if (policy.skipAheadCount == 2 && localFallbackStage < 2) {
                localFallbackStage = 2
            } else {
                localFallbackStage = maxOf(localFallbackStage, 1)
            }
            Log.w(FB_TAG, "Chunk/container error (${error.errorCodeName}) at $startAt ms; skipping directly to $resumeAt ms")
            recovery.addBadRange((startAt - 250L).coerceAtLeast(0L), resumeAt)
            _isBuffering.value = false
            _isInitialStreamLoading.value = false
            // Fast in-place NEXT_SYNC recovery first when no player rebuild is needed
            if (policy.skipAheadCount != 2) {
                try {
                    policy.retries++
                    seekNextSync(player, resumeAt)
                    player.prepare()
                    if (_playWhenReady.value) player.play()
                    return true
                } catch (_: Throwable) {}
            }
        } else if (localFallbackStage < 2) {
            localFallbackStage = 2
            Log.w(FB_TAG, "Non-decoder error ${error.errorCodeName}; retrying with plain extractors")
        } else {
            return false
        }
    }

    policy.retries++
    discardPlayerForFallback()
    ensureExoPlayerCreated(view)
    // the replacement player must be bound to the video surface again, otherwise it renders into nothing
    view.bindVideoSurface(exoPlayer, force = true)
    loadVideoInternal(path, resumeAt, keepFallbackStage = true)
    _isBuffering.value = false
    _isInitialStreamLoading.value = false
    try { exoPlayer?.play() } catch (_: Throwable) {}
    return true
}
