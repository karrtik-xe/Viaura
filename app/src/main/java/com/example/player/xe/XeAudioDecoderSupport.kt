package com.example.player

import android.content.Context
import android.os.Handler
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import io.github.xe.AssHandler
import io.github.xe.AssRenderersFactory
import java.nio.ByteBuffer
import kotlin.math.roundToInt

private const val AUDIO_DEC_TAG = "ViauraAudioDecoder"

/**
 * Software audio decoding (FFmpeg: E-AC-3, E-AC-3 JOC/Atmos, AC-3, DTS, DTS-HD, TrueHD, MLP,
 * ALAC, FLAC, Opus, Vorbis, AAC, MP3/MP2/MP1, AMR, G.711) and multichannel-to-stereo downmix
 * fallback for devices whose system decoders or AudioTrack HAL reject surround PCM.
 * Feature: Media3 Xe Engine. Entry point: ensureExoPlayerCreated (player/xe/XePlayerMediaAndStreaming.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

@OptIn(UnstableApi::class)
internal fun isFfmpegAudioAvailable(): Boolean = try {
    FfmpegLibrary.isAvailable()
} catch (t: Throwable) {
    Log.w(AUDIO_DEC_TAG, "FFmpeg audio library unavailable: ${t.message}")
    false
}

@OptIn(UnstableApi::class)
internal fun isFfmpegAudioFormatSupported(mimeType: String?): Boolean {
    if (mimeType.isNullOrBlank()) return false
    return try {
        FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mimeType)
    } catch (_: Throwable) {
        false
    }
}

@OptIn(UnstableApi::class)
internal fun isAudioFormatDecoderSupported(format: Format): Boolean {
    val mime = format.sampleMimeType ?: return false
    if (mime.equals(MimeTypes.AUDIO_RAW, ignoreCase = true)) return true
    if (isFfmpegAudioFormatSupported(mime)) return true
    return try {
        MediaCodecSelector.DEFAULT.getDecoderInfos(mime, false, false).isNotEmpty()
    } catch (_: Throwable) {
        false
    }
}

/**
 * Appends or prepends [FfmpegAudioRenderer] directly (no reflection, safe under R8 full shrinking).
 * Normally system MediaCodec / HDMI passthrough runs first and FFmpeg handles every unsupported format
 * (E-AC-3, AC-3, DTS, TrueHD, etc.). When [preferFfmpeg] is true (after a broken system decoder fails
 * or in SW decoder mode), FFmpeg runs first.
 */
@OptIn(UnstableApi::class)
internal fun arrangeViauraAudioRenderers(
    systemRenderers: List<Renderer>,
    preferFfmpeg: Boolean,
    audioSink: AudioSink,
    eventHandler: Handler,
    eventListener: AudioRendererEventListener,
    out: ArrayList<Renderer>
) {
    val ffmpegRenderer = if (isFfmpegAudioAvailable()) {
        try {
            FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
        } catch (t: Throwable) {
            Log.w(AUDIO_DEC_TAG, "Could not create FfmpegAudioRenderer: ${t.message}")
            null
        }
    } else {
        null
    }
    if (ffmpegRenderer != null && preferFfmpeg) {
        out.add(ffmpegRenderer)
        out.addAll(systemRenderers)
    } else {
        out.addAll(systemRenderers)
        if (ffmpegRenderer != null) out.add(ffmpegRenderer)
    }
}

/**
 * Builds a stable key identifying an audio track across player rebuilds so failed tracks are skipped
 * during automatic selection without blocking manual user retries.
 */
internal fun audioFormatIdentityKey(format: Format?): String? {
    if (format == null) return null
    val mime = format.sampleMimeType.orEmpty().lowercase()
    val id = format.id.orEmpty()
    val lang = format.language.orEmpty().lowercase()
    val label = format.label.orEmpty()
    if (mime.isBlank() && id.isBlank() && label.isBlank()) return null
    return "$id|$mime|$lang|$label"
}

/**
 * Looks for another audio track in [player] that has not failed yet and can be decoded by either
 * system MediaCodec or FFmpeg. Returns the track's label and override, or null if none exist.
 */
@OptIn(UnstableApi::class)
internal fun findAlternativePlayableAudioTrack(
    player: ExoPlayer,
    policy: DecoderPolicy,
    failedFormat: Format?
): Pair<TrackSelectionOverride, String>? {
    val failedKey = audioFormatIdentityKey(failedFormat)
    val groups = player.currentTracks.groups
    for (gIdx in 0 until groups.size) {
        val group = groups[gIdx]
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (tIdx in 0 until group.length) {
            if (group.isTrackSelected(tIdx)) continue
            val fmt = group.getTrackFormat(tIdx)
            val key = audioFormatIdentityKey(fmt)
            if (key != null && (key == failedKey || policy.failedAudioFormatKeys.contains(key))) continue
            if (!group.isTrackSupported(tIdx) && !isAudioFormatDecoderSupported(fmt)) continue
            val label = fmt.label?.takeIf { it.isNotBlank() }
                ?: fmt.language?.takeIf { it.isNotBlank() }
                ?: "Audio ${tIdx + 1}"
            return TrackSelectionOverride(group.mediaTrackGroup, listOf(tIdx)) to label
        }
    }
    return null
}

/**
 * ITU-R BS.775 multichannel-to-stereo downmix processor. Disabled (NOT_SET passthrough) unless
 * [enabled] is toggled on after an AudioTrack init/write failure on >2 channel PCM.
 */
@OptIn(UnstableApi::class)
internal class ViauraStereoDownmixProcessor(
    @Volatile private var enabled: Boolean = false
) : BaseAudioProcessor() {

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!enabled || inputAudioFormat.channelCount <= 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, enc)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return
        val enc = inputAudioFormat.encoding
        val ch = inputAudioFormat.channelCount.coerceAtLeast(1)
        val bps = if (enc == C.ENCODING_PCM_FLOAT) 4 else 2
        val inFrameBytes = ch * bps
        val frames = remaining / inFrameBytes
        if (frames <= 0) return

        val outBytes = frames * 2 * bps
        val out = replaceOutputBuffer(outBytes)
        val norm = if (ch >= 6) 0.55f else 0.707f
        val samples = FloatArray(ch)

        for (f in 0 until frames) {
            for (c in 0 until ch) {
                samples[c] = if (enc == C.ENCODING_PCM_FLOAT) {
                    inputBuffer.float
                } else {
                    inputBuffer.short / 32768f
                }
            }
            var left: Float
            var right: Float
            when (ch) {
                3 -> {
                    left = (samples[0] + 0.707f * samples[2]) * 0.707f
                    right = (samples[1] + 0.707f * samples[2]) * 0.707f
                }
                4 -> {
                    left = (samples[0] + 0.707f * samples[2]) * 0.707f
                    right = (samples[1] + 0.707f * samples[3]) * 0.707f
                }
                5 -> {
                    left = (samples[0] + 0.707f * samples[2] + 0.707f * samples[3]) * norm
                    right = (samples[1] + 0.707f * samples[2] + 0.707f * samples[4]) * norm
                }
                6 -> {
                    // 5.1 layout: L, R, C, LFE, Ls, Rs
                    left = (samples[0] + 0.707f * samples[2] + 0.707f * samples[4]) * norm
                    right = (samples[1] + 0.707f * samples[2] + 0.707f * samples[5]) * norm
                }
                7 -> {
                    // 6.1 layout: L, R, C, LFE, Bc, Ls, Rs
                    left = (samples[0] + 0.707f * samples[2] + 0.5f * samples[4] + 0.707f * samples[5]) * norm
                    right = (samples[1] + 0.707f * samples[2] + 0.5f * samples[4] + 0.707f * samples[6]) * norm
                }
                8 -> {
                    // 7.1 layout: L, R, C, LFE, Ls, Rs, Lrs, Rrs
                    left = (samples[0] + 0.707f * samples[2] + 0.5f * samples[4] + 0.5f * samples[6]) * norm
                    right = (samples[1] + 0.707f * samples[2] + 0.5f * samples[5] + 0.5f * samples[7]) * norm
                }
                else -> {
                    var sumL = 0f
                    var sumR = 0f
                    var countL = 0
                    var countR = 0
                    for (c in 0 until ch) {
                        if (c % 2 == 0) {
                            sumL += samples[c]
                            countL++
                        } else {
                            sumR += samples[c]
                            countR++
                        }
                    }
                    left = if (countL > 0) sumL / countL else 0f
                    right = if (countR > 0) sumR / countR else 0f
                }
            }
            left = left.coerceIn(-1f, 1f)
            right = right.coerceIn(-1f, 1f)
            if (enc == C.ENCODING_PCM_FLOAT) {
                out.putFloat(left)
                out.putFloat(right)
            } else {
                out.putShort((left * 32767f).roundToInt().coerceIn(-32767, 32767).toShort())
                out.putShort((right * 32767f).roundToInt().coerceIn(-32767, 32767).toShort())
            }
        }
        out.flip()
    }
}

@OptIn(UnstableApi::class)
internal class PassthroughGuardedAudioSink(
    private val delegate: AudioSink,
    private val passthroughEnabled: Boolean,
    private val allowedFormats: Set<String>
) : ForwardingAudioSink(delegate) {
    private fun isFormatAllowed(format: Format): Boolean {
        val mime = format.sampleMimeType.orEmpty().lowercase()
        if (mime.isBlank() || mime == MimeTypes.AUDIO_RAW.lowercase()) return true
        if (!passthroughEnabled) return false
        val key = when (mime) {
            MimeTypes.AUDIO_AC3.lowercase() -> "ac3"
            MimeTypes.AUDIO_E_AC3.lowercase(), MimeTypes.AUDIO_E_AC3_JOC.lowercase() -> "eac3"
            MimeTypes.AUDIO_DTS.lowercase() -> "dts"
            MimeTypes.AUDIO_DTS_HD.lowercase(), MimeTypes.AUDIO_DTS_X.lowercase() -> "dts-hd"
            MimeTypes.AUDIO_TRUEHD.lowercase() -> "truehd"
            else -> return false
        }
        return allowedFormats.contains(key) || (key == "dts-hd" && allowedFormats.contains("dts"))
    }

    override fun supportsFormat(format: Format): Boolean =
        isFormatAllowed(format) && delegate.supportsFormat(format)

    override fun getFormatSupport(format: Format): Int =
        if (!isFormatAllowed(format)) AudioSink.SINK_FORMAT_UNSUPPORTED else delegate.getFormatSupport(format)
}

@OptIn(UnstableApi::class)
internal class ViauraRenderersFactory(
    context: Context,
    handler: AssHandler,
    private val policy: DecoderPolicy,
    private val audioProcessor: SmartAudioBoosterProcessor,
    private val passthroughEnabled: Boolean,
    passthroughFormats: String
) : AssRenderersFactory(context, handler) {
    private val allowedFormats: Set<String> = passthroughFormats
        .split(',')
        .map { it.trim().lowercase() }
        .filter { it.isNotBlank() }
        .toSet()

    init {
        setEnableDecoderFallback(true)
        // all device decoders (HW first, SW first if the user chose so); decoders that already failed are skipped
        setMediaCodecSelector(buildViauraCodecSelector(policy))
        if (policy.syncCodecQueueing) forceDisableMediaCodecAsynchronousQueueing()
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val builder = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        if (!passthroughEnabled) {
            val processors = if (policy.forceStereoDownmix) {
                arrayOf<AudioProcessor>(
                    ViauraStereoDownmixProcessor(enabled = true),
                    audioProcessor
                )
            } else {
                arrayOf(audioProcessor)
            }
            builder.setAudioProcessors(processors)
        }
        return PassthroughGuardedAudioSink(builder.build(), passthroughEnabled, allowedFormats)
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>
    ) {
        val systemOut = ArrayList<Renderer>()
        super.buildAudioRenderers(
            context,
            EXTENSION_RENDERER_MODE_OFF,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            systemOut
        )
        arrangeViauraAudioRenderers(
            systemRenderers = systemOut,
            preferFfmpeg = policy.preferFfmpegAudio || policy.preferSoftware,
            audioSink = audioSink,
            eventHandler = eventHandler,
            eventListener = eventListener,
            out = out
        )
    }
}
