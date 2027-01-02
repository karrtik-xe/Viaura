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
    const val RMS_FRAME_SAMPLES = 640 // 40ms frames @ 16 kHz (matches tinyasr frame grid)
    const val WINDOW_PAD_SAMPLES = TARGET_SAMPLE_RATE / 2
    private const val CHUNK_SAMPLES = TARGET_SAMPLE_RATE * 2
    private const val TIMEOUT_US = 10_000L
    private const val MAX_EMPTY_EOS_POLLS = 180
    private const val PTS_GAP_INSERT_THRESHOLD_US = 80_000L
    private const val MAX_SINGLE_GAP_SAMPLES = TARGET_SAMPLE_RATE * 5

    private const val AGC_NOISE_FLOOR = 0.0020f
    private const val AGC_TARGET_RMS = 0.17f
    private const val AGC_MAX_GAIN = 5.5f  // ~ +14.8 dB boost for soft/background speech
    private const val AGC_MIN_GAIN = 0.65f

    data class AudioTrackInfo(
        val extractorIndex: Int,
        val audioOrdinal: Int,
        val language: String,
        val mime: String,
        val durationUs: Long
    )

    private class SpeechBandPassFilter(sampleRate: Int) {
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
            var pcmEncoding = try { format.getInteger(MediaFormat.KEY_PCM_ENCODING) } catch (_: Throwable) { AudioFormat.ENCODING_PCM_16BIT }

            val outBuf = FloatArray(CHUNK_SAMPLES)
            var outCount = 0
            var totalEmittedSamples = 0L
            var timelineAnchored = false
            var currentPtsUs = 0L

            var rmsSumSq = 0.0
            var speechSumSq = 0.0
            var rmsSamples = 0
            var currentGain = 1.0f
            val agcFrameBuf = FloatArray(RMS_FRAME_SAMPLES)
            var agcFrameCount = 0
            val bandFilter = SpeechBandPassFilter(TARGET_SAMPLE_RATE)

            var downAcc = 0.0
            var downWeight = 0.0
            var upsamplePos = 0.0
            var prevSample = 0f
            var hasPrevSample = false

            suspend fun pushNormalizedSample(rawSample: Float) {
                val speechSample = bandFilter.process(rawSample)
                rmsSumSq += (rawSample * rawSample).toDouble()
                speechSumSq += (speechSample * speechSample).toDouble()
                rmsSamples++
                agcFrameBuf[agcFrameCount++] = rawSample
                if (agcFrameCount >= RMS_FRAME_SAMPLES) {
                    val rawRms = sqrt(rmsSumSq / rmsSamples.coerceAtLeast(1)).toFloat()
                    val speechRms = sqrt(speechSumSq / rmsSamples.coerceAtLeast(1)).toFloat()
                    onRawRmsFrame(rawRms, speechRms)

                    val refRms = maxOf(rawRms, speechRms * 1.15f)
                    val targetGain = if (refRms < AGC_NOISE_FLOOR) {
                        1.0f
                    } else {
                        (AGC_TARGET_RMS / refRms).coerceIn(AGC_MIN_GAIN, AGC_MAX_GAIN)
                    }
                    val alpha = if (targetGain < currentGain) 0.45f else 0.22f
                    currentGain += (targetGain - currentGain) * alpha

                    for (k in 0 until agcFrameCount) {
                        val boosted = agcFrameBuf[k] * currentGain
                        val limited = if (boosted > 0.85f || boosted < -0.85f) {
                            tanh(boosted.toDouble()).toFloat()
                        } else {
                            boosted
                        }
                        outBuf[outCount++] = limited.coerceIn(-1f, 1f)
                        totalEmittedSamples++
                        if (outCount >= CHUNK_SAMPLES) {
                            val ptsMs = maxOf(
                                currentPtsUs / 1000L,
                                totalEmittedSamples * 1000L / TARGET_SAMPLE_RATE.toLong()
                            )
                            onChunk(outBuf, outCount, ptsMs, totalDurationMs)
                            outCount = 0
                        }
                    }
                    rmsSumSq = 0.0
                    speechSumSq = 0.0
                    rmsSamples = 0
                    agcFrameCount = 0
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
                    val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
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
                        pcmEncoding = try { outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING) } catch (_: Throwable) { AudioFormat.ENCODING_PCM_16BIT }
                    }
                    outIdx >= 0 -> {
                        emptyEosPolls = 0
                        val outByteBuf = codec.getOutputBuffer(outIdx)
                        if (info.size > 0 && outByteBuf != null) {
                            outByteBuf.position(info.offset)
                            outByteBuf.limit(info.offset + info.size)
                            val ch = channelCount.coerceAtLeast(1)
                            if (ch >= 2) {
                                val side = decodeToMonoFloat(outByteBuf.duplicate(), pcmEncoding, ch, sideMix = true)
                                val mid = decodeToMonoFloat(outByteBuf.duplicate(), pcmEncoding, ch)
                                onSideEnergy(info.presentationTimeUs.coerceAtLeast(0L) / 1000L, rmsOf(side), rmsOf(mid))
                            }
                            var mono = decodeToMonoFloat(outByteBuf, pcmEncoding, ch)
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
                                    if (currentPtsUs > 40_000L) {
                                        emitSilence(currentPtsUs * TARGET_SAMPLE_RATE.toLong() / 1_000_000L)
                                    }
                                } else {
                                    val expectedUs = (totalEmittedSamples + agcFrameCount) * 1_000_000L / TARGET_SAMPLE_RATE.toLong()
                                    val gapUs = currentPtsUs - expectedUs
                                    if (gapUs > PTS_GAP_INSERT_THRESHOLD_US) {
                                        emitSilence(gapUs * TARGET_SAMPLE_RATE.toLong() / 1_000_000L)
                                    }
                                }

                                if (sampleRate == TARGET_SAMPLE_RATE) {
                                    for (s in mono) pushNormalizedSample(s)
                                } else if (sampleRate > TARGET_SAMPLE_RATE) {
                                    val ratio = sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                                    for (s in mono) {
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
            if (agcFrameCount > 0) {
                val rawRms = sqrt(rmsSumSq / rmsSamples.coerceAtLeast(1)).toFloat()
                val speechRms = sqrt(speechSumSq / rmsSamples.coerceAtLeast(1)).toFloat()
                onRawRmsFrame(rawRms, speechRms)
                for (k in 0 until agcFrameCount) {
                    val boosted = (agcFrameBuf[k] * currentGain).coerceIn(-1f, 1f)
                    if (outCount >= CHUNK_SAMPLES) {
                        val ptsMs = maxOf(totalDurationMs, totalEmittedSamples * 1000L / TARGET_SAMPLE_RATE.toLong())
                        onChunk(outBuf, outCount, ptsMs, totalDurationMs)
                        outCount = 0
                    }
                    outBuf[outCount++] = boosted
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

    /**
     * Extracts a short window [windowStartMs, windowEndMs] with strong speech band-pass emphasis
     * and aggressive soft-voice boost (up to +20 dB) for Pass 2 missing-dialogue recovery.
     */
    suspend fun extractBoostedSpeechWindow(
        context: Context,
        path: String?,
        uri: Uri?,
        headers: Map<String, String> = emptyMap(),
        preferredAudioOrdinal: Int = 0,
        preferredLanguage: String = "",
        windowStartMs: Long,
        windowEndMs: Long,
        sideOnly: Boolean = false
    ): FloatArray {
        val startUs = (windowStartMs * 1000L).coerceAtLeast(0L)
        val endUs = (windowEndMs * 1000L).coerceAtLeast(startUs + 500_000L)
        val expectedSamples = (((endUs - startUs) * TARGET_SAMPLE_RATE) / 1_000_000L).toInt().coerceIn(1, TARGET_SAMPLE_RATE * 30)
        val out = ArrayList<Float>(expectedSamples)

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            setDataSource(extractor, context, path, uri, headers)
            val chosen = pickAudioTrack(extractor, preferredAudioOrdinal, preferredLanguage)
            extractor.selectTrack(chosen.extractorIndex)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val format = extractor.getTrackFormat(chosen.extractorIndex)

            codec = MediaCodec.createDecoderByType(chosen.mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = try { format.getInteger(MediaFormat.KEY_SAMPLE_RATE) } catch (_: Throwable) { TARGET_SAMPLE_RATE }
            var channelCount = try { format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) } catch (_: Throwable) { 1 }
            var pcmEncoding = try { format.getInteger(MediaFormat.KEY_PCM_ENCODING) } catch (_: Throwable) { AudioFormat.ENCODING_PCM_16BIT }
            val bandFilter = SpeechBandPassFilter(TARGET_SAMPLE_RATE)
            var downAcc = 0.0
            var downWeight = 0.0

            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            var emptyEosPolls = 0

            while (!sawOutputEos && out.size < expectedSamples) {
                currentCoroutineContext().ensureActive()
                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val read = extractor.readSampleData(buf, 0)
                            val pts = extractor.sampleTime
                            if (read < 0 || pts > endUs + 300_000L) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, read, pts.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        sampleRate = try { outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) } catch (_: Throwable) { sampleRate }
                        channelCount = try { outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) } catch (_: Throwable) { channelCount }
                        pcmEncoding = try { outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING) } catch (_: Throwable) { AudioFormat.ENCODING_PCM_16BIT }
                    }
                    outIdx >= 0 -> {
                        emptyEosPolls = 0
                        val outByteBuf = codec.getOutputBuffer(outIdx)
                        if (info.size > 0 && outByteBuf != null && info.presentationTimeUs + 150_000L >= startUs) {
                            outByteBuf.position(info.offset)
                            outByteBuf.limit(info.offset + info.size)
                            val mono = decodeToMonoFloat(outByteBuf, pcmEncoding, channelCount.coerceAtLeast(1), sideMix = sideOnly)
                            val bufStartUs = info.presentationTimeUs
                            val skipSrc = if (bufStartUs < startUs) {
                                ((startUs - bufStartUs) * sampleRate / 1_000_000L).toInt().coerceIn(0, mono.size)
                            } else 0
                            val ratio = sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                            for (idx in skipSrc until mono.size) {
                                val s = mono[idx]
                                if (sampleRate == TARGET_SAMPLE_RATE) {
                                    out.add(bandFilter.process(s))
                                } else {
                                    var rem = 1.0
                                    while (rem > 0.0) {
                                        val need = ratio - downWeight
                                        val take = if (rem < need) rem else need
                                        downAcc += s * take
                                        downWeight += take
                                        rem -= take
                                        if (downWeight >= ratio - 1e-9) {
                                            val raw16k = (downAcc / downWeight).toFloat()
                                            // Blend 70% voice band-pass + 30% original to preserve natural harmonics
                                            out.add(bandFilter.process(raw16k) * 0.70f + raw16k * 0.30f)
                                            downAcc = 0.0
                                            downWeight = 0.0
                                        }
                                    }
                                }
                                if (out.size >= expectedSamples) break
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) sawOutputEos = true
                    }
                    else -> {
                        if (sawInputEos && ++emptyEosPolls >= MAX_EMPTY_EOS_POLLS) sawOutputEos = true
                    }
                }
            }
        } catch (_: Throwable) {
            // Skip unreadable gap windows gracefully
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }

        if (out.size < TARGET_SAMPLE_RATE / 2) return FloatArray(0)
        // Normalize window RMS aggressively (up to +20 dB) so quiet/crowd speech hits VAD cleanly
        var sumSq = 0.0
        for (s in out) sumSq += (s * s).toDouble()
        val rms = sqrt(sumSq / out.size).toFloat()
        if (rms < 0.0012f) return FloatArray(0)
        val gain = (0.20f / rms).coerceIn(0.6f, 10.0f)
        // Half a second of silence on both sides lets the VAD catch a very short shout or reply.
        val pad = WINDOW_PAD_SAMPLES
        return FloatArray(out.size + pad * 2) { i ->
            val v = if (i < pad || i >= pad + out.size) 0f else out[i - pad] * gain
            if (v > 0.85f || v < -0.85f) tanh(v.toDouble()).toFloat() else v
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

    private fun mixChannelsForDialogue(samples: FloatArray, ch: Int): Float {
        if (ch == 1) return samples[0]
        if (ch == 2) return (samples[0] + samples[1]) * 0.5f
        if (ch == 6) {
            val mixed = samples[2] * 0.72f + (samples[0] + samples[1]) * 0.34f + (samples[4] + samples[5]) * 0.24f
            return if (mixed > 0.9f || mixed < -0.9f) tanh(mixed.toDouble()).toFloat() else mixed
        }
        if (ch == 8) {
            val mixed = samples[2] * 0.70f + (samples[0] + samples[1]) * 0.30f +
                (samples[4] + samples[5] + samples[6] + samples[7]) * 0.18f
            return if (mixed > 0.9f || mixed < -0.9f) tanh(mixed.toDouble()).toFloat() else mixed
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
        var mixed = (samples[0] - samples[1]) * 0.5f
        if (ch >= 6) mixed += (samples[4] + samples[5]) * 0.35f
        return mixed.coerceIn(-1f, 1f)
    }

    private fun decodeToMonoFloat(
        buffer: java.nio.ByteBuffer,
        pcmEncoding: Int,
        channels: Int,
        sideMix: Boolean = false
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
                    out[f] = (if (sideMix) mixChannelsForBackground(scratch, channels) else mixChannelsForDialogue(scratch, channels)).coerceIn(-1f, 1f)
                }
                out
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                val frames = buffer.remaining() / channels
                if (frames <= 0) return FloatArray(0)
                val out = FloatArray(frames)
                for (f in 0 until frames) {
                    for (c in 0 until channels) scratch[c] = ((buffer.get().toInt() and 0xFF) - 128) / 128f
                    out[f] = (if (sideMix) mixChannelsForBackground(scratch, channels) else mixChannelsForDialogue(scratch, channels)).coerceIn(-1f, 1f)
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
                    out[f] = (if (sideMix) mixChannelsForBackground(scratch, channels) else mixChannelsForDialogue(scratch, channels)).coerceIn(-1f, 1f)
                }
                out
            }
        }
    }
}
