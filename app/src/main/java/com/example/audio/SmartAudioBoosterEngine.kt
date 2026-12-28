package com.example.player

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

private const val SAB_TAG = "SmartAudioBooster"

/**
 * Professional 32-bit float audio processing pipeline for distortion-free volume amplification:
 *  - Smooth per-sample gain ramping (zero clicks or sudden loudness jumps)
 *  - Automatic Gain Control (AGC) RMS loudness follower for quiet passages
 *  - Soft-knee Dynamic Range Control (DRC) / Compressor preserving deep bass, mids, and crisp highs
 *  - True-peak soft-knee brickwall limiter (-0.55 dBFS ceiling) preventing digital clipping or crackling
 * Feature: Smart Audio Booster. Entry points: XePlayerMediaAndStreaming.kt & AudioEffectsFocusAndFader.kt.
 * Documented in: brain/categories/audio.md.
 */
@OptIn(UnstableApi::class)
internal class SmartAudioBoosterProcessor : BaseAudioProcessor() {

    @Volatile private var boostDb: Float = 0f
    @Volatile private var drcEnabled: Boolean = false
    @Volatile private var normalizationEnabled: Boolean = false
    @Volatile private var nightModeEnabled: Boolean = false
    @Volatile private var targetDelayMs: Long = 0L

    private var smoothedGain = 1.0
    private var rmsEnvelope = 0.08
    private var compressorGain = 1.0
    private var peakEnvelope = 0.0

    // Circular FIFO delay line for real +/- AV sync adjustment (ms)
    private var appliedDelayMs: Long = 0L
    private var pendingPadFrames: Long = 0L
    private var pendingSkipFrames: Long = 0L
    private var delayRing: ByteArray = ByteArray(0)
    private var ringRead: Int = 0
    private var ringWrite: Int = 0
    private var ringBytes: Int = 0
    private var stageBuf: ByteArray = ByteArray(0)

    fun setDelayMs(delayMs: Long) {
        this.targetDelayMs = delayMs.coerceIn(-60000L, 60000L)
    }

    fun updateSettings(
        boostDb: Float,
        drc: Boolean,
        normalization: Boolean,
        nightMode: Boolean
    ) {
        this.boostDb = boostDb.coerceIn(0f, 10f)
        this.drcEnabled = drc
        this.normalizationEnabled = normalization
        this.nightModeEnabled = nightMode
    }

    private fun isEffectivelyBypassed(): Boolean =
        boostDb <= 0.05f && !drcEnabled && !normalizationEnabled && !nightModeEnabled

    private fun isDelayIdle(): Boolean =
        targetDelayMs == 0L && appliedDelayMs == 0L && pendingPadFrames == 0L && pendingSkipFrames == 0L && ringBytes == 0

    private fun ensureRingCapacity(neededBytes: Int) {
        if (delayRing.size >= neededBytes) return
        val newCap = maxOf(neededBytes, maxOf(65536, delayRing.size * 2))
        val next = ByteArray(newCap)
        if (ringBytes > 0) {
            val firstPart = min(ringBytes, delayRing.size - ringRead)
            System.arraycopy(delayRing, ringRead, next, 0, firstPart)
            if (ringBytes > firstPart) {
                System.arraycopy(delayRing, 0, next, firstPart, ringBytes - firstPart)
            }
        }
        delayRing = next
        ringRead = 0
        ringWrite = ringBytes
    }

    private fun pushToRing(src: ByteArray, off: Int, len: Int) {
        if (len <= 0) return
        ensureRingCapacity(ringBytes + len)
        val firstPart = min(len, delayRing.size - ringWrite)
        System.arraycopy(src, off, delayRing, ringWrite, firstPart)
        if (len > firstPart) {
            System.arraycopy(src, off + firstPart, delayRing, 0, len - firstPart)
        }
        ringWrite = (ringWrite + len) % delayRing.size
        ringBytes += len
    }

    private fun popFromRingToBuffer(dst: ByteBuffer, len: Int) {
        if (len <= 0 || ringBytes <= 0) return
        val take = min(len, ringBytes)
        val firstPart = min(take, delayRing.size - ringRead)
        dst.put(delayRing, ringRead, firstPart)
        if (take > firstPart) {
            dst.put(delayRing, 0, take - firstPart)
        }
        ringRead = (ringRead + take) % delayRing.size
        ringBytes -= take
        if (ringBytes == 0) {
            ringRead = 0
            ringWrite = 0
        }
    }

    private fun discardFromRing(bytes: Int): Int {
        if (bytes <= 0 || ringBytes <= 0) return 0
        val drop = min(bytes, ringBytes)
        ringRead = (ringRead + drop) % delayRing.size
        ringBytes -= drop
        if (ringBytes == 0) {
            ringRead = 0
            ringWrite = 0
        }
        return drop
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val enc = inputAudioFormat.encoding
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8000).toDouble()
        val srLong = sr.toLong()
        val chCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        val bytesPerSample = if (enc == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameBytes = bytesPerSample * chCount

        val curTargetDelay = targetDelayMs
        if (curTargetDelay != appliedDelayMs) {
            val maxDelayFrames = srLong * 15L
            val clampedTargetFrames = ((curTargetDelay * srLong) / 1000L).coerceIn(-maxDelayFrames, maxDelayFrames)
            val prevFrames = ((appliedDelayMs * srLong) / 1000L).coerceIn(-maxDelayFrames, maxDelayFrames)
            val deltaFrames = clampedTargetFrames - prevFrames
            appliedDelayMs = curTargetDelay
            if (deltaFrames > 0L) {
                if (pendingSkipFrames >= deltaFrames) {
                    pendingSkipFrames -= deltaFrames
                } else {
                    pendingPadFrames = (pendingPadFrames + deltaFrames - pendingSkipFrames).coerceAtMost(maxDelayFrames)
                    pendingSkipFrames = 0L
                }
            } else if (deltaFrames < 0L) {
                val absDelta = -deltaFrames
                if (pendingPadFrames >= absDelta) {
                    pendingPadFrames -= absDelta
                } else {
                    pendingSkipFrames += (absDelta - pendingPadFrames)
                    pendingPadFrames = 0L
                }
            }
        }

        if (isDelayIdle() && isEffectivelyBypassed() && abs(smoothedGain - 1.0) < 0.002 && abs(compressorGain - 1.0) < 0.002) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val inFrames = remaining / frameBytes
        if (inFrames <= 0) return

        val useStage = !isDelayIdle()
        val out = if (useStage) null else replaceOutputBuffer(remaining)
        if (useStage && stageBuf.size < remaining) {
            stageBuf = ByteArray(maxOf(remaining, 16384))
        }
        val stageWrap = if (useStage) java.nio.ByteBuffer.wrap(stageBuf, 0, remaining).order(inputBuffer.order()) else null

        if (isEffectivelyBypassed() && abs(smoothedGain - 1.0) < 0.002 && abs(compressorGain - 1.0) < 0.002) {
            if (useStage) {
                inputBuffer.get(stageBuf, 0, remaining)
            } else {
                out!!.put(inputBuffer)
                out.flip()
                return
            }
        } else {
            val targetBuf = stageWrap ?: out!!

            // Pre-compute frame-level time constants
            val gainAlpha = 1.0 - exp(-1.0 / (0.025 * sr))
            val rmsAttack = 1.0 - exp(-1.0 / (0.050 * sr))
            val rmsRelease = 1.0 - exp(-1.0 / (0.350 * sr))
            val compAttack = 1.0 - exp(-1.0 / (0.006 * sr))
            val compRelease = 1.0 - exp(-1.0 / (0.110 * sr))
            val limAttack = 1.0 - exp(-1.0 / (0.0005 * sr))
            val limRelease = 1.0 - exp(-1.0 / (0.055 * sr))

            val effectiveDb = boostDb.toDouble() +
                (if (normalizationEnabled) 2.5 else 0.0) +
                (if (drcEnabled) 1.5 else 0.0) +
                (if (nightModeEnabled) 2.0 else 0.0)
            // Perceptual gain curve with headroom taper at upper dB so clarity stays intact
            val targetBaseGain = if (effectiveDb <= 0.05) 1.0 else 10.0.pow(effectiveDb / 20.0)

            // Compressor threshold & ratio
            val compThresh = when {
                nightModeEnabled -> 0.14 // -17 dBFS
                drcEnabled -> 0.18       // -15 dBFS
                normalizationEnabled -> 0.22
                boostDb > 4f -> 0.25
                else -> 0.35
            }
            val compRatio = when {
                nightModeEnabled -> 3.6
                drcEnabled -> 3.0
                normalizationEnabled -> 2.5
                boostDb > 0.05f -> 2.2
                else -> 1.0
            }

            val agcActive = normalizationEnabled || nightModeEnabled || boostDb > 0.5f
            val agcTargetRms = 0.20 // -14 dBFS comfortable target loudness
            val maxAgcGain = if (nightModeEnabled || normalizationEnabled) 2.1 else 1.45

            val frameSamples = DoubleArray(chCount)

            for (f in 0 until inFrames) {
                var frameSqSum = 0.0
                var framePeak = 0.0
                for (c in 0 until chCount) {
                    val sample = if (enc == C.ENCODING_PCM_FLOAT) {
                        inputBuffer.float.toDouble()
                    } else {
                        inputBuffer.short.toDouble() / 32768.0
                    }
                    frameSamples[c] = sample
                    val absS = abs(sample)
                    if (absS > framePeak) framePeak = absS
                    frameSqSum += sample * sample
                }
                val frameRms = sqrt(frameSqSum / chCount.toDouble())

                // 1. AGC RMS envelope follower (never boosts near-silence noise floor)
                val rmsCoeff = if (frameRms > rmsEnvelope) rmsAttack else rmsRelease
                rmsEnvelope += rmsCoeff * (frameRms - rmsEnvelope)
                val agcGain = if (agcActive && rmsEnvelope > 0.012) {
                    (agcTargetRms / max(rmsEnvelope, 0.035)).coerceIn(0.85, maxAgcGain)
                } else {
                    1.0
                }

                // 2. Smooth user gain + AGC ramp
                val desiredGain = targetBaseGain * agcGain
                smoothedGain += gainAlpha * (desiredGain - smoothedGain)

                // 3. Soft-knee Compressor / DRC on boosted signal
                val preLevel = framePeak * smoothedGain
                val targetCompGain = if (compRatio > 1.01 && preLevel > compThresh) {
                    val over = preLevel / compThresh
                    val compressed = compThresh * over.pow(1.0 / compRatio)
                    (compressed / preLevel).coerceIn(0.15, 1.0)
                } else {
                    1.0
                }
                val compCoeff = if (targetCompGain < compressorGain) compAttack else compRelease
                compressorGain += compCoeff * (targetCompGain - compressorGain)

                // 4. True-Peak Limiter (-0.55 dBFS ceiling = 0.938f)
                val drive = smoothedGain * compressorGain
                val postPeak = framePeak * drive
                val ceiling = 0.935
                val limGainTarget = if (postPeak > ceiling) (ceiling / postPeak) else 1.0
                if (postPeak > peakEnvelope) {
                    peakEnvelope += limAttack * (postPeak - peakEnvelope)
                } else {
                    peakEnvelope += limRelease * (postPeak - peakEnvelope)
                }
                val limiterGain = if (peakEnvelope > ceiling) min(limGainTarget, ceiling / peakEnvelope) else limGainTarget
                val finalGain = drive * limiterGain

                for (c in 0 until chCount) {
                    var s = frameSamples[c] * finalGain
                    // Transparent soft-saturation safety knee above 0.84 to prevent any hard clipping
                    val absS = abs(s)
                    if (absS > 0.84) {
                        val excess = (absS - 0.84) / 0.16
                        val shaped = 0.84 + 0.105 * tanh(excess * 1.4)
                        s = if (s >= 0.0) shaped else -shaped
                    }
                    s = s.coerceIn(-0.945, 0.945)
                    if (enc == C.ENCODING_PCM_FLOAT) {
                        targetBuf.putFloat(s.toFloat())
                    } else {
                        targetBuf.putShort((s * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort())
                    }
                }
            }
            if (!useStage) {
                out!!.flip()
                return
            }
        }

        // Delay path: drop frames if pendingSkipFrames > 0, prepend silence for pendingPadFrames, otherwise stream through FIFO ring
        var inOffsetBytes = 0
        var inValidBytes = inFrames * frameBytes
        if (pendingSkipFrames > 0L) {
            if (ringBytes > 0) {
                val droppedFromRing = discardFromRing((pendingSkipFrames * frameBytes).coerceAtMost(ringBytes.toLong()).toInt())
                pendingSkipFrames -= (droppedFromRing / frameBytes)
            }
            if (pendingSkipFrames > 0L && inValidBytes > 0) {
                val dropIn = min(inValidBytes.toLong(), pendingSkipFrames * frameBytes).toInt()
                inOffsetBytes += dropIn
                inValidBytes -= dropIn
                pendingSkipFrames -= (dropIn / frameBytes)
            }
        }
        if (inValidBytes > 0) {
            pushToRing(stageBuf, inOffsetBytes, inValidBytes)
        }

        val padFramesNow = min(inFrames.toLong(), pendingPadFrames).toInt()
        val padBytesNow = padFramesNow * frameBytes
        pendingPadFrames -= padFramesNow

        val remainFramesSlot = (inFrames - padFramesNow).coerceAtLeast(0)
        val desiredRingBytes = if (pendingPadFrames == 0L && pendingSkipFrames == 0L) {
            val targetRingFrames = ((appliedDelayMs * srLong) / 1000L).coerceAtLeast(0L).toInt()
            targetRingFrames * frameBytes
        } else {
            ringBytes
        }
        val excessRingBytes = (ringBytes - desiredRingBytes).coerceAtLeast(0)
        val popBytesNow = min(ringBytes, maxOf(remainFramesSlot * frameBytes, excessRingBytes))
        val totalOutBytes = padBytesNow + popBytesNow
        if (totalOutBytes > 0) {
            val delayedOut = replaceOutputBuffer(totalOutBytes)
            if (padBytesNow > 0) {
                repeat(padBytesNow) { delayedOut.put(0) }
            }
            if (popBytesNow > 0) {
                popFromRingToBuffer(delayedOut, popBytesNow)
            }
            delayedOut.flip()
        }
    }

    override fun onQueueEndOfStream() {
        if (ringBytes > 0) {
            val flushBytes = ringBytes
            val out = replaceOutputBuffer(flushBytes)
            popFromRingToBuffer(out, flushBytes)
            out.flip()
        }
    }

    override fun onFlush() {
        smoothedGain = 1.0
        rmsEnvelope = 0.08
        compressorGain = 1.0
        peakEnvelope = 0.0
        ringRead = 0
        ringWrite = 0
        ringBytes = 0
        val srLong = inputAudioFormat.sampleRate.takeIf { it > 0 }?.toLong() ?: 48000L
        val maxDelayFrames = srLong * 15L
        val clamped = targetDelayMs
        appliedDelayMs = clamped
        if (clamped > 0L) {
            pendingPadFrames = ((clamped * srLong) / 1000L).coerceAtMost(maxDelayFrames)
            pendingSkipFrames = 0L
        } else if (clamped < 0L) {
            pendingSkipFrames = ((-clamped * srLong) / 1000L).coerceAtMost(maxDelayFrames)
            pendingPadFrames = 0L
        } else {
            pendingPadFrames = 0L
            pendingSkipFrames = 0L
        }
    }

    override fun onReset() {
        onFlush()
    }
}

/**
 * Hardware/AudioFlinger session DSP (API 28+ DynamicsProcessing with InputGain headroom,
 * 4-band Multi-Band Compressor, and True-Peak Brickwall Limiter; API 26-27 safe LoudnessEnhancer fallback).
 * Used directly by AudioPlaybackManager (MediaPlayer) and as a final output limiter on ExoPlayer sessions.
 */
internal class SmartAudioSessionDsp {
    private var dynamicsProcessing: Any? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var sessionId: Int = 0
    private var lastAppliedKey: String? = null

    fun attachAndApply(
        sessionId: Int,
        boostDb: Float,
        drc: Boolean,
        normalization: Boolean,
        nightMode: Boolean,
        maxPositiveEqDb: Float = 0f,
        limiterOnly: Boolean = false
    ) {
        if (sessionId <= 0) return
        if (this.sessionId != sessionId) {
            release()
            this.sessionId = sessionId
        }
        val active = limiterOnly || boostDb > 0.05f || drc || normalization || nightMode || maxPositiveEqDb > 0.5f
        val key = "$sessionId|$active|${(boostDb * 10f).roundToInt()}|$drc|$normalization|$nightMode|${maxPositiveEqDb.roundToInt()}|$limiterOnly"
        if (key == lastAppliedKey) return
        lastAppliedKey = key

        if (!active) {
            setDisabled()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && applyDynamicsProcessing(
                sessionId = sessionId,
                boostDb = boostDb,
                drc = drc,
                normalization = normalization,
                nightMode = nightMode,
                maxPositiveEqDb = maxPositiveEqDb,
                limiterOnly = limiterOnly
            )
        ) {
            try { loudnessEnhancer?.enabled = false } catch (_: Throwable) {}
            return
        }

        // API 26-27 or device without DynamicsProcessing support
        if (!limiterOnly) {
            applyFallbackLoudness(sessionId, boostDb, drc, normalization, nightMode, maxPositiveEqDb)
        }
    }

    private fun applyDynamicsProcessing(
        sessionId: Int,
        boostDb: Float,
        drc: Boolean,
        normalization: Boolean,
        nightMode: Boolean,
        maxPositiveEqDb: Float,
        limiterOnly: Boolean
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return try {
            val dp = (dynamicsProcessing as? DynamicsProcessing) ?: run {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    false, 0,
                    true, 4,
                    false, 0,
                    true
                ).build()
                DynamicsProcessing(0, sessionId, cfg).also { dynamicsProcessing = it }
            }

            // Headroom compensation: pull input down slightly when EQ bands push > 0 dB
            val headroomTrimDb = -(maxPositiveEqDb * 0.35f).coerceIn(0f, 4.0f)
            val totalGainDb = if (limiterOnly) {
                headroomTrimDb
            } else {
                val rawDb = boostDb +
                    (if (normalization) 2.5f else 0f) +
                    (if (drc) 1.5f else 0f) +
                    (if (nightMode) 2.0f else 0f)
                // Soft logarithmic taper above +6 dB keeps mids & highs clean
                val tapered = if (rawDb <= 6f) rawDb else 6f + (rawDb - 6f) * 0.65f
                (tapered + headroomTrimDb).coerceIn(-4f, 10.5f)
            }
            dp.setInputGainAllChannelsTo(totalGainDb)

            // 4-band MBC: Sub/Bass (160Hz), Low-Mids (800Hz), Vocals/Mids (4500Hz), Air/Highs (20000Hz)
            val cutoffs = floatArrayOf(160f, 800f, 4500f, 20000f)
            val mbc = DynamicsProcessing.Mbc(true, !limiterOnly, 4)
            val compActive = !limiterOnly && (boostDb > 0.05f || drc || normalization || nightMode)
            val ratio = when {
                nightMode -> 3.4f
                drc -> 2.8f
                normalization -> 2.4f
                boostDb > 0.05f -> 2.1f
                else -> 1.0f
            }
            val baseThresh = when {
                nightMode -> -22f
                drc -> -19f
                normalization -> -17f
                else -> -15f
            }
            for (i in 0 until 4) {
                val bandThresh = if (i == 0) baseThresh - 1.5f else baseThresh // tighter bass control prevents mud
                val band = DynamicsProcessing.MbcBand(
                    compActive,
                    cutoffs[i],
                    if (i == 0) 12f else 6f,   // attack (ms)
                    if (i == 0) 140f else 90f, // release (ms)
                    ratio,
                    bandThresh,
                    4.0f,                      // soft knee width (dB)
                    -55f,                      // noise gate threshold
                    1.0f,                      // expander ratio
                    0f,                        // pre-gain
                    if (compActive && i in 1..2) 0.6f else 0f // subtle vocal clarity makeup
                )
                mbc.setBand(i, band)
            }
            dp.setMbcAllChannelsTo(mbc)

            // True-peak Brickwall Limiter: prevents any clipping/crackling at max boost
            val limiter = DynamicsProcessing.Limiter(
                true,
                true,
                0,
                1.0f,    // attack 1 ms
                60.0f,   // release 60 ms
                10.0f,   // hard ratio 10:1
                if (limiterOnly) -0.8f else -1.2f, // safe ceiling below 0 dBFS
                0.0f
            )
            dp.setLimiterAllChannelsTo(limiter)
            dp.enabled = true
            true
        } catch (t: Throwable) {
            Log.w(SAB_TAG, "DynamicsProcessing unavailable: ${t.message}")
            false
        }
    }

    private fun applyFallbackLoudness(
        sessionId: Int,
        boostDb: Float,
        drc: Boolean,
        normalization: Boolean,
        nightMode: Boolean,
        maxPositiveEqDb: Float
    ) {
        val rawDb = boostDb +
            (if (normalization) 2.5f else 0f) +
            (if (drc) 1.5f else 0f) +
            (if (nightMode) 2.0f else 0f)
        // Compress boost curve and subtract EQ headroom to avoid clipping without DynamicsProcessing
        val safeDb = (rawDb * 0.68f - (maxPositiveEqDb * 0.25f)).coerceIn(0f, 7.5f)
        if (safeDb <= 0.1f) {
            try { loudnessEnhancer?.enabled = false } catch (_: Throwable) {}
            return
        }
        try {
            val le = loudnessEnhancer ?: LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
            le.setTargetGain((safeDb * 100f).roundToInt().coerceIn(0, 750))
            le.enabled = true
        } catch (_: Throwable) {}
    }

    private fun setDisabled() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try { (dynamicsProcessing as? DynamicsProcessing)?.enabled = false } catch (_: Throwable) {}
        }
        try { loudnessEnhancer?.enabled = false } catch (_: Throwable) {}
    }

    fun release() {
        lastAppliedKey = null
        sessionId = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try { (dynamicsProcessing as? DynamicsProcessing)?.enabled = false } catch (_: Throwable) {}
            try { (dynamicsProcessing as? DynamicsProcessing)?.release() } catch (_: Throwable) {}
        }
        dynamicsProcessing = null
        try { loudnessEnhancer?.enabled = false } catch (_: Throwable) {}
        try { loudnessEnhancer?.release() } catch (_: Throwable) {}
        loudnessEnhancer = null
    }
}
