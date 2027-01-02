package com.example.subtitles.generate

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Streaming audio decoder, PTS-locked anti-aliased resampler, smart surround downmixer,
 * band-pass speech energy tracker (200–3600 Hz), and adaptive soft-speech AGC.
 * Also supports fast targeted window extraction with boosted voice emphasis for
 * Pass 2 missing-dialogue gap recovery.
 * Feature: Generate Subtitles (On-Device ASR). Entry point: TinyAsrSubtitleGenerator.
 * Documented in: brain/categories/subtitles.md.
 */
object TinyAsrAudioExtractor {
    const val TARGET_SAMPLE_RATE = 16_000
    const val ENERGY_FRAME_MS = 10L
    const val RMS_FRAME_SAMPLES = 160 // 10ms frames @ 16 kHz (tight cue start/end energy refinement)
    private const val CHUNK_SAMPLES = TARGET_SAMPLE_RATE * 2
    private const val TIMEOUT_US = 10_000L
    private const val MAX_EMPTY_EOS_POLLS = 180
    private const val PTS_GAP_INSERT_THRESHOLD_US = 150_000L
    private const val PTS_OVERLAP_DROP_THRESHOLD_US = -20_000L
    /** A first timestamp beyond this is a stream offset (e.g. .ts recordings), not leading silence. */
    private const val MAX_LEADING_SILENCE_US = 60_000_000L
    private const val MAX_SINGLE_GAP_SAMPLES = TARGET_SAMPLE_RATE * 600

    data class AudioTrackInfo(
        val extractorIndex: Int,
        val audioOrdinal: Int,
        val language: String,
        val mime: String,
        val durationUs: Long
    )

    internal class SpeechBandPassFilter(sampleRate: Int) {
        private val dt = 1.0 / sampleRate.toDouble()
        private val rcHp = 1.0 / (2.0 * PI * 220.0)
        private val rcLp = 1.0 / (2.0 * PI * 3400.0)
        private val aHp = (rcHp / (rcHp + dt)).toFloat()
        private val aLp = (dt / (rcLp + dt)).toFloat()
        private var hpPrevIn = 0f
        private var hpPrevOut = 0f
        private var lpPrevOut = 0f

        fun process(x: Float): Float {
            val hp = aHp * (hpPrevOut + x - hpPrevIn)
            hpPrevIn = x
            hpPrevOut = hp
            lpPrevOut += aLp * (hp - lpPrevOut)
            return lpPrevOut
        }
    }

    internal class AntiAliasLowPass(sampleRate: Int, cutoffHz: Double = 7200.0) {
        private val alpha = ((1.0 / sampleRate.toDouble()) /
            ((1.0 / (2.0 * PI * cutoffHz)) + (1.0 / sampleRate.toDouble()))).toFloat()
        private var prev = 0f

        fun process(x: Float): Float {
            prev += alpha * (x - prev)
            return prev
        }
    }

    internal class StatefulResampler(private var sourceRate: Int, private val targetRate: Int = TARGET_SAMPLE_RATE) {
        private var downAcc = 0.0
        private var downWeight = 0.0
        private var upsamplePos = 0.0
        private var prevSample = 0f
        private var hasPrevSample = false
        private var antiAlias: AntiAliasLowPass? = if (sourceRate > targetRate) AntiAliasLowPass(sourceRate) else null

        fun updateSourceRate(newRate: Int) {
            if (newRate > 0 && newRate != sourceRate) {
                sourceRate = newRate
                antiAlias = if (sourceRate > targetRate) AntiAliasLowPass(sourceRate) else null
            }
        }

        fun process(input: FloatArray): FloatArray {
            if (input.isEmpty() || sourceRate <= 0) return FloatArray(0)
            if (sourceRate == targetRate) return input
            // Primitive buffer: boxing every sample costs millions of objects on a long video.
            var out = FloatArray((input.size.toLong() * targetRate / sourceRate).toInt() + 8)
            var size = 0
            fun emit(v: Float) {
                if (size == out.size) out = out.copyOf(size * 2)
                out[size++] = v
            }
            if (sourceRate > targetRate) {
                val ratio = sourceRate.toDouble() / targetRate.toDouble()
                val aa = antiAlias
                for (raw in input) {
                    val s = aa?.process(raw) ?: raw
                    var rem = 1.0
                    while (rem > 0.0) {
                        val need = ratio - downWeight
                        val take = if (rem < need) rem else need
                        downAcc += s * take
                        downWeight += take
                        rem -= take
                        if (downWeight >= ratio - 1e-9) {
                            emit((downAcc / downWeight).toFloat().coerceIn(-1f, 1f))
                            downAcc = 0.0
                            downWeight = 0.0
                        }
                    }
                }
            } else {
                val ratio = sourceRate.toDouble() / targetRate.toDouble()
                for (cur in input) {
                    if (!hasPrevSample) {
                        prevSample = cur
                        hasPrevSample = true
                    }
                    while (upsamplePos < 1.0) {
                        emit((prevSample + ((cur - prevSample) * upsamplePos.toFloat())).coerceIn(-1f, 1f))
                        upsamplePos += ratio
                    }
                    upsamplePos -= 1.0
                    prevSample = cur
                }
            }
            return out.copyOf(size)
        }
    }

    suspend fun streamPcm16kMono(
        context: Context,
        path: String?,
        uri: Uri?,
        headers: Map<String, String> = emptyMap(),
        preferredAudioOrdinal: Int = 0,
        preferredLanguage: String = "",
        onDurationKnown: (Long) -> Unit = {},
        onRawRmsFrame: (rawRms: Float, speechBandRms: Float) -> Unit = { _, _ -> },
        onSideEnergy: (ptsMs: Long, sideRms: Float, midRms: Float) -> Unit = { _, _, _ -> },
        onRawPcm: (pcm: FloatArray, count: Int) -> Unit = { _, _ -> },
        onSidePcm: (startSample: Long, pcm: FloatArray) -> Unit = { _, _ -> },
        onChunk: suspend (pcm: FloatArray, count: Int, currentAudioPtsMs: Long, totalDurationMs: Long) -> Unit
    ) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            setDataSource(extractor, context, path, uri, headers)
            val chosen = pickAudioTrack(extractor, preferredAudioOrdinal, preferredLanguage)
            extractor.selectTrack(chosen.extractorIndex)
            val format = extractor.getTrackFormat(chosen.extractorIndex)
            val durationUs = chosen.durationUs.coerceAtLeast(0L)
            val totalDurationMs = durationUs / 1000L
            if (totalDurationMs > 0L) onDurationKnown(totalDurationMs)

            codec = MediaCodec.createDecoderByType(chosen.mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = try { format.getInteger(MediaFormat.KEY_SAMPLE_RATE) } catch (_: Throwable) { TARGET_SAMPLE_RATE }
            var channelCount = try { format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) } catch (_: Throwable) { 1 }
            var channelMask = try { format.getInteger(MediaFormat.KEY_CHANNEL_MASK) } catch (_: Throwable) { 0 }
            var pcmEncoding = try { format.getInteger(MediaFormat.KEY_PCM_ENCODING) } catch (_: Throwable) { AudioFormat.ENCODING_PCM_16BIT }

            val outBuf = FloatArray(CHUNK_SAMPLES)
            var outCount = 0
            var totalEmittedSamples = 0L
            var timelineAnchored = false
            var ptsOffsetUs = 0L
            var currentPtsUs = 0L

            var rmsSumSq = 0.0
            var speechSumSq = 0.0
            var rmsSamples = 0
            val frameBuf = FloatArray(RMS_FRAME_SAMPLES)
            var frameCount = 0
            val bandFilter = SpeechBandPassFilter(TARGET_SAMPLE_RATE)
            var mainAntiAlias: AntiAliasLowPass? = if (sampleRate > TARGET_SAMPLE_RATE) AntiAliasLowPass(sampleRate) else null
            val sideResampler = StatefulResampler(sampleRate, TARGET_SAMPLE_RATE)

            var downAcc = 0.0
            var downWeight = 0.0
            var upsamplePos = 0.0
            var prevSample = 0f
            var hasPrevSample = false

            // Feed clean mono 16 kHz float [-1, 1] to tinyasr/tinylid per INTEGRATION.md (no heavy AGC pumping
            // before Silero VAD). Only soft-limit peaks above 0.95 so surround mixes never hard-clip.
            suspend fun pushNormalizedSample(rawSample: Float) {
                val clean = if (rawSample > 0.95f || rawSample < -0.95f) {
                    tanh(rawSample.toDouble()).toFloat().coerceIn(-1f, 1f)
                } else {
                    rawSample.coerceIn(-1f, 1f)
                }
                val speechSample = bandFilter.process(clean)
                rmsSumSq += (clean * clean).toDouble()
                speechSumSq += (speechSample * speechSample).toDouble()
                rmsSamples++
                frameBuf[frameCount++] = clean
                if (frameCount >= RMS_FRAME_SAMPLES) {
                    val rawRms = sqrt(rmsSumSq / rmsSamples.coerceAtLeast(1)).toFloat()
                    val speechRms = sqrt(speechSumSq / rmsSamples.coerceAtLeast(1)).toFloat()
                    onRawRmsFrame(rawRms, speechRms)
                    onRawPcm(frameBuf, frameCount)

                    for (k in 0 until frameCount) {
                        outBuf[outCount++] = frameBuf[k]
                        totalEmittedSamples++
                        if (outCount >= CHUNK_SAMPLES) {
                            val ptsMs = maxOf(
                                (currentPtsUs - ptsOffsetUs) / 1000L,
                                totalEmittedSamples * 1000L / TARGET_SAMPLE_RATE.toLong()
                            )
                            onChunk(outBuf, outCount, ptsMs, totalDurationMs)
                            outCount = 0
                        }
                    }
                    rmsSumSq = 0.0
                    speechSumSq = 0.0
                    rmsSamples = 0
                    frameCount = 0
                }
            }

            suspend fun emitSilence(samples: Long) {
                var remain = samples.coerceAtMost(MAX_SINGLE_GAP_SAMPLES.toLong())
                while (remain > 0L) {
                    pushNormalizedSample(0f)
                    remain--
                }
            }

            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            var emptyEosPolls = 0

            while (!sawOutputEos) {
                currentCoroutineContext().ensureActive()

                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(0L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val read = extractor.readSampleData(buf, 0)
                            if (read < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIdx, 0, read, pts.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        emptyEosPolls = 0
                        val outFmt = codec.outputFormat
                        sampleRate = try { outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) } catch (_: Throwable) { sampleRate }
                        channelCount = try { outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) } catch (_: Throwable) { channelCount }
                        channelMask = try { outFmt.getInteger(MediaFormat.KEY_CHANNEL_MASK) } catch (_: Throwable) { channelMask }
                        pcmEncoding = try { outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING) } catch (_: Throwable) { AudioFormat.ENCODING_PCM_16BIT }
                        mainAntiAlias = if (sampleRate > TARGET_SAMPLE_RATE) AntiAliasLowPass(sampleRate) else null
                        sideResampler.updateSourceRate(sampleRate)
                    }
                    outIdx >= 0 -> {
                        emptyEosPolls = 0
                        val outByteBuf = codec.getOutputBuffer(outIdx)
                        if (info.size > 0 && outByteBuf != null) {
                            outByteBuf.position(info.offset)
                            outByteBuf.limit(info.offset + info.size)
                            val ch = channelCount.coerceAtLeast(1)
                            val sideSrcDup = if (ch >= 2) outByteBuf.duplicate() else null
                            var mono = decodeToMonoFloat(outByteBuf, pcmEncoding, ch, channelMask = channelMask)
                            if (mono.isNotEmpty()) {
                                val bufPtsUs = info.presentationTimeUs
                                currentPtsUs = bufPtsUs.coerceAtLeast(0L)

                                if (bufPtsUs < 0L) {
                                    val skipSrc = ((-bufPtsUs) * sampleRate.toLong() / 1_000_000L).toInt()
                                    if (skipSrc >= mono.size) {
                                        codec.releaseOutputBuffer(outIdx, false)
                                        continue
                                    } else if (skipSrc > 0) {
                                        mono = mono.copyOfRange(skipSrc, mono.size)
                                        currentPtsUs = 0L
                                    }
                                }

                                if (!timelineAnchored) {
                                    timelineAnchored = true
                                    if (currentPtsUs > MAX_LEADING_SILENCE_US) {
                                        ptsOffsetUs = currentPtsUs
                                    } else if (currentPtsUs > 40_000L) {
                                        emitSilence(currentPtsUs * TARGET_SAMPLE_RATE.toLong() / 1_000_000L)
                                    }
                                } else {
                                    val expectedUs = (totalEmittedSamples + frameCount) * 1_000_000L / TARGET_SAMPLE_RATE.toLong()
                                    val gapUs = currentPtsUs - ptsOffsetUs - expectedUs
                                    if (gapUs < PTS_OVERLAP_DROP_THRESHOLD_US) {
                                        // Drop repeated samples so subtitles never drift late cumulatively.
                                        val repeated = (-gapUs * sampleRate / 1_000_000L).toInt().coerceIn(0, mono.size)
                                        mono = mono.copyOfRange(repeated, mono.size)
                                    } else if (gapUs > PTS_GAP_INSERT_THRESHOLD_US) {
                                        emitSilence(gapUs * TARGET_SAMPLE_RATE.toLong() / 1_000_000L)
                                    }
                                }

                                // Emit side/surround energy & PCM AFTER timeline anchoring so timestamps match main.
                                if (sideSrcDup != null) {
                                    val side = decodeToMonoFloat(sideSrcDup, pcmEncoding, ch, sideMix = true, channelMask = channelMask)
                                    val anchoredPtsUs = (currentPtsUs - ptsOffsetUs).coerceAtLeast(0L)
                                    onSideEnergy(anchoredPtsUs / 1000L, rmsOf(side), rmsOf(mono))
                                    val side16k = sideResampler.process(side)
                                    if (side16k.isNotEmpty()) {
                                        onSidePcm(anchoredPtsUs * TARGET_SAMPLE_RATE / 1_000_000L, side16k)
                                    }
                                }

                                if (sampleRate == TARGET_SAMPLE_RATE) {
                                    for (s in mono) pushNormalizedSample(s)
                                } else if (sampleRate > TARGET_SAMPLE_RATE) {
                                    val ratio = sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                                    val aa = mainAntiAlias
                                    for (raw in mono) {
                                        val s = aa?.process(raw) ?: raw
                                        var rem = 1.0
                                        while (rem > 0.0) {
                                            val need = ratio - downWeight
                                            val take = if (rem < need) rem else need
                                            downAcc += s * take
                                            downWeight += take
                                            rem -= take
                                            if (downWeight >= ratio - 1e-9) {
                                                pushNormalizedSample((downAcc / downWeight).toFloat().coerceIn(-1f, 1f))
                                                downAcc = 0.0
                                                downWeight = 0.0
                                            }
                                        }
                                    }
                                } else {
                                    val ratio = sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                                    for (cur in mono) {
                                        if (!hasPrevSample) {
                                            prevSample = cur
                                            hasPrevSample = true
                                        }
                                        while (upsamplePos < 1.0) {
                                            val sample = prevSample + ((cur - prevSample) * upsamplePos.toFloat())
                                            pushNormalizedSample(sample.coerceIn(-1f, 1f))
                                            upsamplePos += ratio
                                        }
                                        upsamplePos -= 1.0
                                        prevSample = cur
                                    }
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    }
                    else -> {
                        if (sawInputEos) {
                            emptyEosPolls++
                            if (emptyEosPolls >= MAX_EMPTY_EOS_POLLS) sawOutputEos = true
                        }
                    }
                }
            }

            if (downWeight > 0.0) {
                pushNormalizedSample((downAcc / downWeight).toFloat().coerceIn(-1f, 1f))
            }
            if (frameCount > 0) {
                val rawRms = sqrt(rmsSumSq / rmsSamples.coerceAtLeast(1)).toFloat()
                val speechRms = sqrt(speechSumSq / rmsSamples.coerceAtLeast(1)).toFloat()
                onRawRmsFrame(rawRms, speechRms)
                onRawPcm(frameBuf, frameCount)
                for (k in 0 until frameCount) {
                    if (outCount >= CHUNK_SAMPLES) {
                        val ptsMs = maxOf(totalDurationMs, totalEmittedSamples * 1000L / TARGET_SAMPLE_RATE.toLong())
                        onChunk(outBuf, outCount, ptsMs, totalDurationMs)
                        outCount = 0
                    }
                    outBuf[outCount++] = frameBuf[k]
                    totalEmittedSamples++
                }
            }
            if (outCount > 0) {
                val finalPtsMs = maxOf(totalDurationMs, totalEmittedSamples * 1000L / TARGET_SAMPLE_RATE.toLong())
                onChunk(outBuf, outCount, finalPtsMs, totalDurationMs)
            }
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }
    }

    private fun setDataSource(
        extractor: MediaExtractor,
        context: Context,
        path: String?,
        uri: Uri?,
        headers: Map<String, String>
    ) {
        when {
            !path.isNullOrBlank() && File(path).isFile -> extractor.setDataSource(path)
            uri != null -> {
                val scheme = uri.scheme?.lowercase(Locale.ROOT)
                if (scheme == "http" || scheme == "https") {
                    extractor.setDataSource(uri.toString(), headers)
                } else {
                    extractor.setDataSource(context, uri, headers.takeIf { it.isNotEmpty() })
                }
            }
            !path.isNullOrBlank() -> extractor.setDataSource(path, headers)
            else -> throw IllegalStateException("No readable video or audio source found")
        }
    }

    private fun pickAudioTrack(
        extractor: MediaExtractor,
        preferredOrdinal: Int,
        preferredLang: String
    ): AudioTrackInfo {
        val tracks = ArrayList<AudioTrackInfo>()
        var ordinal = 0
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                val lang = try { fmt.getString(MediaFormat.KEY_LANGUAGE) ?: "" } catch (_: Throwable) { "" }
                val dur = try { fmt.getLong(MediaFormat.KEY_DURATION) } catch (_: Throwable) { 0L }
                tracks.add(AudioTrackInfo(i, ordinal++, lang, mime, dur))
            }
        }
        if (tracks.isEmpty()) throw IllegalStateException("No audio track found in this video")
        if (preferredOrdinal in tracks.indices) return tracks[preferredOrdinal]
        val norm = preferredLang.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        if (norm.isNotBlank() && norm != "und") {
            tracks.firstOrNull {
                val tl = it.language.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
                tl == norm || tl.startsWith(norm.take(2))
            }?.let { return it }
        }
        return tracks.first()
    }

    private fun mixChannelsForDialogue(samples: FloatArray, ch: Int, channelMask: Int = 0): Float {
        if (ch == 1) return samples[0]
        if (ch == 2) return (samples[0] + samples[1]) * 0.5f
        val isOutMask = (channelMask and AudioFormat.CHANNEL_OUT_FRONT_LEFT) != 0
        val hasCenter = !isOutMask || (channelMask and AudioFormat.CHANNEL_OUT_FRONT_CENTER) != 0
        if (ch == 6 && hasCenter) {
            // Prioritize centre channel (dialogue) while keeping subtle front context if dialogue pans.
            val mixed = samples[2] * 0.85f + (samples[0] + samples[1]) * 0.15f
            return if (mixed > 0.95f || mixed < -0.95f) tanh(mixed.toDouble()).toFloat() else mixed
        }
        if (ch == 8 && hasCenter) {
            val mixed = samples[2] * 0.85f + (samples[0] + samples[1]) * 0.15f
            return if (mixed > 0.95f || mixed < -0.95f) tanh(mixed.toDouble()).toFloat() else mixed
        }
        var sum = 0f
        for (c in 0 until ch) sum += samples[c]
        return (sum / ch).coerceIn(-1f, 1f)
    }

    private fun rmsOf(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) sum += (s * s).toDouble()
        return sqrt(sum / samples.size).toFloat()
    }

    /** Off-centre content: L−R cancels the centred main voice; surround channels are added for 5.1 / 7.1. */
    private fun mixChannelsForBackground(samples: FloatArray, ch: Int): Float {
        if (ch < 2) return 0f
        // 5.1 / 7.1 keep dialogue in the centre channel, so every other speaker channel is "background".
        val mixed = when {
            ch >= 8 -> (samples[0] + samples[1] + samples[4] + samples[5] + samples[6] + samples[7]) * 0.25f
            ch >= 6 -> (samples[0] + samples[1] + samples[4] + samples[5]) * 0.35f
            else -> (samples[0] - samples[1]) * 0.5f
        }
        return mixed.coerceIn(-1f, 1f)
    }

    private fun decodeToMonoFloat(
        buffer: java.nio.ByteBuffer,
        pcmEncoding: Int,
        channels: Int,
        sideMix: Boolean = false,
        channelMask: Int = 0
    ): FloatArray {
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        val scratch = FloatArray(channels)
        return when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val fb = buffer.asFloatBuffer()
                val frames = fb.remaining() / channels
                if (frames <= 0) return FloatArray(0)
                val out = FloatArray(frames)
                for (f in 0 until frames) {
                    for (c in 0 until channels) scratch[c] = fb.get()
                    out[f] = (if (sideMix) mixChannelsForBackground(scratch, channels) else mixChannelsForDialogue(scratch, channels, channelMask)).coerceIn(-1f, 1f)
                }
                out
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                val frames = buffer.remaining() / channels
                if (frames <= 0) return FloatArray(0)
                val out = FloatArray(frames)
                for (f in 0 until frames) {
                    for (c in 0 until channels) scratch[c] = ((buffer.get().toInt() and 0xFF) - 128) / 128f
                    out[f] = (if (sideMix) mixChannelsForBackground(scratch, channels) else mixChannelsForDialogue(scratch, channels, channelMask)).coerceIn(-1f, 1f)
                }
                out
            }
            else -> {
                val sb = buffer.asShortBuffer()
                val frames = sb.remaining() / channels
                if (frames <= 0) return FloatArray(0)
                val out = FloatArray(frames)
                for (f in 0 until frames) {
                    for (c in 0 until channels) scratch[c] = sb.get() / 32768f
                    out[f] = (if (sideMix) mixChannelsForBackground(scratch, channels) else mixChannelsForDialogue(scratch, channels, channelMask)).coerceIn(-1f, 1f)
                }
                out
            }
        }
    }
}
