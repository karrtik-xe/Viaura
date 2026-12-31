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
    /** Audio tracks that failed decoding during this media item (skipped by automatic selection). */
    val failedAudioFormatKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile var preferSoftware: Boolean = false
    /** True after a system MediaCodec audio decoder fails so FFmpeg runs before MediaCodec. */
    @Volatile var preferFfmpegAudio: Boolean = false
    /** True after AudioTrack rejects multichannel (>2ch) PCM so stereo downmix is enabled. */
    @Volatile var forceStereoDownmix: Boolean = false
    @Volatile var syncCodecQueueing: Boolean = false
    @Volatile var retries: Int = 0
    /** Chunk jumps (ms) past a damaged spot of a local file when a chunk/container can't be read there; small steps first. */
    val skipAheadSteps: LongArray = longArrayOf(350L, 700L, 1_400L, 2_500L, 4_000L, 6_500L, 10_000L, 15_000L)
    /** How many times playback jumped over a damaged part of the file. */
    @Volatile var skipAheadCount: Int = 0

    fun isDirty(): Boolean =
        retries > 0 || skipAheadCount > 0 || syncCodecQueueing || preferFfmpegAudio || forceStereoDownmix ||
            blacklist.isNotEmpty() || disabledTrackTypes.isNotEmpty() || failedAudioFormatKeys.isNotEmpty()

    fun reset() {
        blacklist.clear()
        triedNames.clear()
        disabledTrackTypes.clear()
        failedAudioFormatKeys.clear()
        preferFfmpegAudio = false
        forceStereoDownmix = false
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
    val isDecoderError: Boolean,
    val isFormatUnsupported: Boolean = false,
    val isAudioTrackError: Boolean = false,
    val rendererFormat: androidx.media3.common.Format? = null
)

@OptIn(UnstableApi::class)
internal fun analyzeDecoderFailure(error: PlaybackException): DecoderFailure {
    val names = LinkedHashSet<String>()
    var mime: String? = null
    val isAudioTrack = error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
        error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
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
    val exoErr = error as? ExoPlaybackException
    val rendererFmt = exoErr?.rendererFormat
    val rendererMime = rendererFmt?.sampleMimeType
    val finalMime = rendererMime ?: mime
    val type = when {
        isAudioTrack -> C.TRACK_TYPE_AUDIO
        finalMime != null -> MimeTypes.getTrackType(finalMime)
        else -> C.TRACK_TYPE_UNKNOWN
    }
    val fmtUnsupported = error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
        (exoErr != null && exoErr.type == ExoPlaybackException.TYPE_RENDERER &&
            exoErr.rendererFormatSupport != C.FORMAT_HANDLED &&
            exoErr.rendererFormatSupport != C.FORMAT_EXCEEDS_CAPABILITIES)
    return DecoderFailure(
        codecNames = names.toList(),
        trackType = type,
        mimeType = finalMime,
        isDecoderError = isDecoder,
        isFormatUnsupported = fmtUnsupported,
        isAudioTrackError = isAudioTrack,
        rendererFormat = rendererFmt
    )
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

    // Corrupt/oversized downloads: SeekHead -> Cues at the tail often fails before any frame is ready.
    // Retry once immediately with SeekForCues disabled before attempting blind byte/time skips.
    if (!mediaReady && localFallbackStage == 0 && !f.isDecoderError && isChunkOrContainerError(error)) {
        localFallbackStage = 1
        Log.w(FB_TAG, "Early container error (${error.errorCodeName}) before mediaReady; retrying with disableSeekForCues")
        policy.retries++
        discardPlayerForFallback()
        ensureExoPlayerCreated(view)
        view.bindVideoSurface(exoPlayer, force = true)
        loadVideoInternal(path, resumeAt, keepFallbackStage = true)
        _isBuffering.value = false
        _isInitialStreamLoading.value = false
        try { exoPlayer?.play() } catch (_: Throwable) {}
        return true
    }

    // Damaged data (corrupted frames / chunks) is jumped over in place: same player, same (hardware) decoder,
    // continue at the next clean key frame. Only when that does not apply the decoder ladder below runs.
    if (trySkipDamagedSpot(error, player, f, resumeAt)) return true

    if (f.isAudioTrackError || (f.isDecoderError && f.trackType == C.TRACK_TYPE_AUDIO)) {
        val failedFmt = f.rendererFormat ?: player.audioFormat
        val ctx = view.context.applicationContext
        if (f.isAudioTrackError && !policy.forceStereoDownmix && (failedFmt?.channelCount ?: 0) > 2) {
            policy.forceStereoDownmix = true
            Log.w(FB_TAG, "AudioTrack failed on ${failedFmt?.channelCount}ch PCM (${f.mimeType}); retrying with stereo downmix")
        } else if (f.isDecoderError) {
            var progress = false
            for (n in f.codecNames) {
                policy.triedNames.add(n)
                if (policy.blacklist.add(n)) progress = true
            }
            val remaining = remainingDecoders(f.mimeType, policy)
            val canTryAnotherSystem = progress && (remaining == null || remaining > 0)
            val canTryFfmpeg = !policy.preferFfmpegAudio && isFfmpegAudioFormatSupported(f.mimeType)
            if (canTryAnotherSystem) {
                localFallbackStage = maxOf(localFallbackStage, 1)
                Log.w(FB_TAG, "Audio decoder ${f.codecNames} failed for ${f.mimeType}; trying next system decoder ($remaining left)")
            } else if (canTryFfmpeg) {
                policy.preferFfmpegAudio = true
                policy.blacklist.clear()
                localFallbackStage = maxOf(localFallbackStage, 1)
                Log.w(FB_TAG, "System audio decoder unavailable/failed for ${f.mimeType}; switching to built-in FFmpeg audio decoder")
            } else if (!policy.syncCodecQueueing && f.codecNames.isNotEmpty()) {
                policy.syncCodecQueueing = true
                policy.blacklist.clear()
                localFallbackStage = 2
                Log.w(FB_TAG, "All audio decoders failed for ${f.mimeType}; retrying in MediaCodec synchronous mode")
            } else {
                audioFormatIdentityKey(failedFmt)?.let { policy.failedAudioFormatKeys.add(it) }
                val alt = findAlternativePlayableAudioTrack(player, policy, failedFmt)
                if (alt != null) {
                    val (override, altLabel) = alt
                    policy.retries++
                    Log.w(FB_TAG, "Audio track ${f.mimeType} unusable; switching to '$altLabel'")
                    try {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .addOverride(override)
                            .build()
                        player.seekTo(resumeAt)
                        player.prepare()
                        if (_playWhenReady.value) player.play()
                    } catch (_: Throwable) {}
                    mainHandler.post {
                        try {
                            Toast.makeText(ctx, "Audio format not supported - switched to $altLabel", Toast.LENGTH_SHORT).show()
                        } catch (_: Throwable) {}
                    }
                    return true
                } else if (policy.disabledTrackTypes.add(C.TRACK_TYPE_AUDIO)) {
                    localFallbackStage = 3
                    Log.w(FB_TAG, "Audio decoder unusable on this device (${f.mimeType}); playing without sound")
                    mainHandler.post {
                        try {
                            Toast.makeText(ctx, "Audio format not supported by this device's decoders - playing without sound", Toast.LENGTH_LONG).show()
                        } catch (_: Throwable) {}
                    }
                } else {
                    return false
                }
            }
        } else {
            audioFormatIdentityKey(failedFmt)?.let { policy.failedAudioFormatKeys.add(it) }
            if (policy.disabledTrackTypes.add(C.TRACK_TYPE_AUDIO)) {
                localFallbackStage = 3
                Log.w(FB_TAG, "AudioTrack unusable (${error.errorCodeName}); playing without sound")
                mainHandler.post {
                    try {
                        Toast.makeText(ctx, "Audio output unavailable for this format - playing without sound", Toast.LENGTH_LONG).show()
                    } catch (_: Throwable) {}
                }
            } else {
                return false
            }
        }
    } else if (f.isDecoderError) {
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
        } else if (!f.isFormatUnsupported &&
            recovery.frameCounter.get() > recovery.framesAtMedia &&
            trySkipDamagedSpot(error, player, f, resumeAt, force = true)
        ) {
            // frames of this file were already shown: it is damaged video data, never switch the video track off for it
            policy.blacklist.clear()
            return true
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
            // Damaged chunk (including "IllegalStateException: No valid ..."): jump directly to the next clean chunk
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
