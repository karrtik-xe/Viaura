package com.example.player

import android.graphics.ColorMatrix
import android.media.MediaFormat
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.example.ui.state.HwAccelMode
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Audio FX (Equalizer, LoudnessEnhancer volume boost/normalization, pitch correction),
 * Video ColorMatrix presets/adjustments, geometric flip/mirror, and HW/SW decoder selection.
 * Feature: Media3 ExoPlayer Engine. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

internal fun ViauraPlayerController.attachAudioEffectsSession(sessionId: Int) {
    if (sessionId <= 0) return
    if (attachedAudioSessionId != sessionId) {
        releaseAudioFx()
        attachedAudioSessionId = sessionId
    }
    applyAudioEffectsNow()
}

internal fun ViauraPlayerController.releaseAudioFx() {
    try { audioEqualizer?.release() } catch (_: Throwable) {}
    try { loudnessEnhancer?.release() } catch (_: Throwable) {}
    try { smartSessionDsp.release() } catch (_: Throwable) {}
    audioEqualizer = null
    loudnessEnhancer = null
    attachedAudioSessionId = 0
}

internal fun ViauraPlayerController.applyAudioEffectsNow() {
    val boostDb = if (currentEqualizerEnabled) currentVolumeBoostDb.coerceIn(0f, 10f) else 0f
    // Real-time 32-bit float AGC + Soft-Knee DRC/Compressor + True-Peak Limiter inside ExoPlayer AudioSink
    smartAudioProcessor.updateSettings(
        boostDb = boostDb,
        drc = currentDynamicRangeCompression,
        normalization = currentVolumeNormalization,
        nightMode = currentNightMode
    )

    val sessionId = attachedAudioSessionId
    if (sessionId <= 0) return

    // Lazy-attach Equalizer only when EQ is enabled so bypass audio stays on fast/direct path
    if (currentEqualizerEnabled) {
        if (audioEqualizer == null) {
            audioEqualizer = try { Equalizer(0, sessionId) } catch (_: Throwable) { null }
        }
    } else if (audioEqualizer != null) {
        try { audioEqualizer?.release() } catch (_: Throwable) {}
        audioEqualizer = null
    }

    var maxPositiveEqDb = 0f
    try {
        val eq = audioEqualizer
        if (eq != null) {
            eq.enabled = true
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val numBands = eq.numberOfBands.toInt()
            val bandFreqs = intArrayOf(60, 230, 910, 3600, 14000)
            val bandGains = floatArrayOf(currentEq60Hz, currentEq230Hz, currentEq910Hz, currentEq3600Hz, currentEq14000Hz)
            for (b in 0 until numBands) {
                val centerHz = (eq.getCenterFreq(b.toShort()) / 1000).coerceAtLeast(20)
                var bestIdx = 0
                var bestDist = Int.MAX_VALUE
                for (i in bandFreqs.indices) {
                    val d = kotlin.math.abs(centerHz - bandFreqs[i])
                    if (d < bestDist) {
                        bestDist = d
                        bestIdx = i
                    }
                }
                val gain = bandGains[bestIdx]
                if (gain > maxPositiveEqDb) maxPositiveEqDb = gain
                val mb = (gain * 100f).roundToInt().coerceIn(minMb, maxMb)
                eq.setBandLevel(b.toShort(), mb.toShort())
            }
        }
    } catch (_: Throwable) {}

    // Release raw uncapped LoudnessEnhancer (gain/AGC/DRC/limiting now run cleanly in SmartAudioBoosterProcessor)
    if (loudnessEnhancer != null) {
        try { loudnessEnhancer?.release() } catch (_: Throwable) {}
        loudnessEnhancer = null
    }

    // Session output true-peak safety limiter + EQ headroom compensation (API 28+ DynamicsProcessing)
    smartSessionDsp.attachAndApply(
        sessionId = sessionId,
        boostDb = 0f,
        drc = currentDynamicRangeCompression,
        normalization = currentVolumeNormalization,
        nightMode = currentNightMode,
        maxPositiveEqDb = maxPositiveEqDb,
        limiterOnly = true
    )
}

internal fun ViauraPlayerController.setEqualizerImpl(
    enabled: Boolean,
    eq60Hz: Float,
    eq230Hz: Float,
    eq910Hz: Float,
    eq3600Hz: Float,
    eq14000Hz: Float,
    volumeBoostDb: Float,
    immediate: Boolean
) {
    currentEqualizerEnabled = enabled
    currentEq60Hz = eq60Hz
    currentEq230Hz = eq230Hz
    currentEq910Hz = eq910Hz
    currentEq3600Hz = eq3600Hz
    currentEq14000Hz = eq14000Hz
    currentVolumeBoostDb = volumeBoostDb
    mainHandler.post { applyAudioEffectsNow() }
}

internal fun ViauraPlayerController.setAudioPitchCorrectionImpl(enabled: Boolean) {
    currentAudioPitchCorrection = enabled
    mainHandler.post {
        exoPlayer?.let { applyPlaybackParametersNow(it) }
    }
}

internal fun ViauraPlayerController.setAudioProcessingImpl(
    mode: AudioChannelMode,
    normalization: Boolean,
    drc: Boolean,
    nightMode: Boolean
) {
    currentAudioChannelMode = mode
    currentVolumeNormalization = normalization
    currentDynamicRangeCompression = drc
    currentNightMode = nightMode
    mainHandler.post { applyAudioEffectsNow() }
}

internal fun ViauraPlayerController.setNightModeImpl(enabled: Boolean) {
    currentNightMode = enabled
    mainHandler.post { applyAudioEffectsNow() }
}

internal fun ViauraPlayerController.setAudioChannelModeImpl(mode: AudioChannelMode) {
    currentAudioChannelMode = mode
}

internal fun ViauraPlayerController.setVolumeNormalizationImpl(enabled: Boolean) {
    currentVolumeNormalization = enabled
    mainHandler.post { applyAudioEffectsNow() }
}

internal fun ViauraPlayerController.setDynamicRangeCompressionImpl(enabled: Boolean) {
    currentDynamicRangeCompression = enabled
    mainHandler.post { applyAudioEffectsNow() }
}

internal fun ViauraPlayerController.setVideoTransformImpl(flipVertical: Boolean, mirrorHorizontal: Boolean) {
    videoFlipVertical = flipVertical
    videoMirrorHorizontal = mirrorHorizontal
    engineView?.setVideoTransform(flipVertical, mirrorHorizontal)
}

internal fun ViauraPlayerController.setVideoFilterAndAdjustmentsImpl(
    preset: VideoFilterPreset,
    manual: ManualVideoAdjustments,
    immediate: Boolean
) {
    currentVideoFilterPreset = preset
    currentManualVideoAdjustments = manual
    applyColorMatrixToView()
}

internal fun ViauraPlayerController.applyColorMatrixToView() {
    val v = engineView ?: return
    val brightness = (currentVideoFilterPreset.brightness + currentManualVideoAdjustments.brightness).coerceIn(-100, 100)
    val contrast = (currentVideoFilterPreset.contrast + currentManualVideoAdjustments.contrast).coerceIn(-100, 100)
    val saturation = (currentVideoFilterPreset.saturation + currentManualVideoAdjustments.saturation).coerceIn(-100, 100)
    val gamma = (currentVideoFilterPreset.gamma + currentManualVideoAdjustments.gamma).coerceIn(-100, 100)
    val hue = (currentVideoFilterPreset.hue + currentManualVideoAdjustments.hue).coerceIn(-100, 100)
    val temp = (currentVideoFilterPreset.temperature + currentManualVideoAdjustments.temperature).coerceIn(-100, 100)
    val tint = (currentVideoFilterPreset.tint + currentManualVideoAdjustments.tint).coerceIn(-100, 100)
    val vibrance = currentManualVideoAdjustments.vibrance.coerceIn(-100, 100)
    val shadows = currentManualVideoAdjustments.shadows.coerceIn(-100, 100)

    if (brightness == 0 && contrast == 0 && saturation == 0 && gamma == 0 &&
        hue == 0 && temp == 0 && tint == 0 && vibrance == 0 && shadows == 0
    ) {
        v.setVideoColorMatrix(null)
    } else {

    val cm = ColorMatrix()

    // Saturation + Vibrance
    val totalSat = (1f + (saturation + vibrance * 0.5f) / 100f).coerceIn(0f, 2.5f)
    if (kotlin.math.abs(totalSat - 1f) > 0.001f) {
        val satM = ColorMatrix()
        satM.setSaturation(totalSat)
        cm.postConcat(satM)
    }

    // Contrast & Brightness + Gamma/Shadows lift
    val cScale = (1f + contrast / 100f).coerceIn(0.2f, 2.5f)
    val bShift = (brightness * 1.4f + gamma * 0.45f + shadows * 0.35f)
    val translate = (1f - cScale) * 128f + bShift
    val bcM = ColorMatrix(
        floatArrayOf(
            cScale, 0f, 0f, 0f, translate,
            0f, cScale, 0f, 0f, translate,
            0f, 0f, cScale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.postConcat(bcM)

    // Temperature & Tint
    if (temp != 0 || tint != 0) {
        val rGain = (1f + temp * 0.0028f + tint * 0.0014f).coerceIn(0.4f, 1.8f)
        val gGain = (1f - tint * 0.0028f).coerceIn(0.4f, 1.8f)
        val bGain = (1f - temp * 0.0028f + tint * 0.0014f).coerceIn(0.4f, 1.8f)
        val ttM = ColorMatrix(
            floatArrayOf(
                rGain, 0f, 0f, 0f, 0f,
                0f, gGain, 0f, 0f, 0f,
                0f, 0f, bGain, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(ttM)
    }

    // Hue rotation
    if (hue != 0) {
        val rad = (hue / 100f) * Math.PI.toFloat()
        val cosA = cos(rad)
        val sinA = sin(rad)
        val lumR = 0.213f
        val lumG = 0.715f
        val lumB = 0.072f
        val hueM = ColorMatrix(
            floatArrayOf(
                lumR + cosA * (1f - lumR) + sinA * (-lumR), lumG + cosA * (-lumG) + sinA * (-lumG), lumB + cosA * (-lumB) + sinA * (1f - lumB), 0f, 0f,
                lumR + cosA * (-lumR) + sinA * 0.143f, lumG + cosA * (1f - lumG) + sinA * 0.140f, lumB + cosA * (-lumB) + sinA * (-0.283f), 0f, 0f,
                lumR + cosA * (-lumR) + sinA * (-(1f - lumR)), lumG + cosA * (-lumG) + sinA * lumG, lumB + cosA * (1f - lumB) + sinA * lumB, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(hueM)
    }

        v.setVideoColorMatrix(cm)
    }

    val anime4kMode = Anime4kMode.fromId(currentManualVideoAdjustments.anime4k)
    val totalSharpness = (currentVideoFilterPreset.sharpness + currentManualVideoAdjustments.sharpness).coerceIn(0, 100)
    val totalDenoise = currentManualVideoAdjustments.denoise.coerceIn(0, 100)
    val anyDeband = currentVideoFilterPreset.deband || currentManualVideoAdjustments.deband
    v.setVideoShaderEnhancements(
        anime4k = anime4kMode,
        sharpness = totalSharpness,
        denoise = totalDenoise,
        deband = anyDeband
    )
}

internal fun ViauraPlayerController.setDecoderChoiceImpl(auto: Boolean, manualMode: HwAccelMode) {
    val prevPreferSw = !smartAutoDecoder && currentHwMode == HwAccelMode.DISABLE
    smartAutoDecoder = auto
    currentHwMode = manualMode
    val nextPreferSw = !smartAutoDecoder && currentHwMode == HwAccelMode.DISABLE
    if (prevPreferSw != nextPreferSw) {
        decoderPolicy.reset()
        recreatePlayerPreservingPosition()
    }
}

internal fun ViauraPlayerController.setHwAccelModeImpl(mode: HwAccelMode) {
    setDecoderChoiceImpl(auto = false, manualMode = mode)
}

internal fun ViauraPlayerController.setVideoOutputOptionsImpl(
    toneMapping: String,
    smoothMotion: Boolean,
    deinterlace: String,
    displayHdr: Boolean,
    weakDevice: Boolean
) {
    val curve = HdrToneMapCurve.fromId(toneMapping)
    val deint = DeinterlaceModeOpt.fromId(deinterlace)
    optHdrToneMapping = curve
    optSmoothMotion = smoothMotion
    optDeinterlaceMode = deint
    optDisplayHdr = displayHdr
    optWeakDevice = weakDevice
    engineView?.setVideoOutputOptions(curve, smoothMotion, deint, displayHdr, weakDevice)
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.updateVideoStreamSignalImpl(format: Format?, mediaFormat: MediaFormat?) {
    val colorInfo = format?.colorInfo
    val transfer = colorInfo?.colorTransfer?.takeIf { it != Format.NO_VALUE }
        ?: if (mediaFormat != null && mediaFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
            mediaFormat.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
        } else 0
    val hdrKind = when (transfer) {
        C.COLOR_TRANSFER_ST2084, MediaFormat.COLOR_TRANSFER_ST2084 -> HdrTransferKind.PQ
        C.COLOR_TRANSFER_HLG, MediaFormat.COLOR_TRANSFER_HLG -> HdrTransferKind.HLG
        else -> HdrTransferKind.SDR
    }
    val space = colorInfo?.colorSpace?.takeIf { it != Format.NO_VALUE }
        ?: if (mediaFormat != null && mediaFormat.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
            mediaFormat.getInteger(MediaFormat.KEY_COLOR_STANDARD)
        } else 0
    val isBt2020 = space == C.COLOR_SPACE_BT2020 || space == MediaFormat.COLOR_STANDARD_BT2020

    val staticBytes = colorInfo?.hdrStaticInfo ?: run {
        if (mediaFormat != null && mediaFormat.containsKey(MediaFormat.KEY_HDR_STATIC_INFO)) {
            mediaFormat.getByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO)?.let { bb: ByteBuffer ->
                val dup = bb.duplicate()
                ByteArray(dup.remaining()).also { dup.get(it) }
            }
        } else null
    }
    val peakNits = extractHdrPeakNits(staticBytes)
    val fps = format?.frameRate?.takeIf { it > 1f && it.isFinite() }
        ?: if (mediaFormat != null && mediaFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
            runCatching { mediaFormat.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrNull()?.takeIf { it > 1f } ?: 0f
        } else 0f

    val mime = format?.sampleMimeType.orEmpty().lowercase()
    val interlacedHint = mime == MimeTypes.VIDEO_MPEG2.lowercase() ||
        (mediaFormat != null && runCatching {
            mediaFormat.containsKey("interlaced") && mediaFormat.getInteger("interlaced") != 0
        }.getOrDefault(false))

    val changed = hdrKind != streamHdrKind ||
        isBt2020 != streamIsBt2020 ||
        kotlin.math.abs(peakNits - streamHdrPeakNits) > 25f ||
        interlacedHint != streamInterlacedHint ||
        kotlin.math.abs(fps - streamVideoFps) > 0.2f

    if (!changed) return
    streamHdrKind = hdrKind
    streamIsBt2020 = isBt2020
    streamHdrPeakNits = peakNits
    streamInterlacedHint = interlacedHint
    streamVideoFps = fps
    _toneMappingControl.value = (hdrKind != HdrTransferKind.SDR)
    engineView?.setVideoStreamSignal(hdrKind, isBt2020, peakNits, interlacedHint, fps)
}

private fun extractHdrPeakNits(hdrStaticInfo: ByteArray?): Float {
    if (hdrStaticInfo != null && hdrStaticInfo.size >= 25 && (hdrStaticInfo[0].toInt() and 0xFF) == 0) {
        val maxCll = (hdrStaticInfo[21].toInt() and 0xFF) or ((hdrStaticInfo[22].toInt() and 0xFF) shl 8)
        if (maxCll in 250..10000) return maxCll.toFloat()
        val maxMaster = (hdrStaticInfo[17].toInt() and 0xFF) or ((hdrStaticInfo[18].toInt() and 0xFF) shl 8)
        if (maxMaster in 250..10000) return maxMaster.toFloat()
    }
    return 1000f
}

internal fun ViauraPlayerController.setAudioPassthroughImpl(enabled: Boolean, formats: String) {
    val cleanFormats = formats.trim().lowercase()
    val effective = enabled && cleanFormats.isNotBlank() && !audioPassthroughFailedForMedia
    val changed = (effective != audioPassthroughEnabled) || (effective && cleanFormats != audioPassthroughFormats)
    audioPassthroughEnabled = effective
    audioPassthroughFormats = cleanFormats
    if (changed && exoPlayer != null) {
        recreatePlayerPreservingPosition()
    }
}

internal fun ViauraPlayerController.handleAudioPassthroughFailureImpl() {
    if (!audioPassthroughEnabled || audioPassthroughFailedForMedia) return
    audioPassthroughFailedForMedia = true
    audioPassthroughEnabled = false
    _passthroughFailedEvents.value = _passthroughFailedEvents.value + 1
    recreatePlayerPreservingPosition()
}

private fun ViauraPlayerController.recreatePlayerPreservingPosition() {
    val view = engineView ?: return
    val path = currentFilePath
    mainHandler.post {
        if (isReleased) return@post
        val p = exoPlayer ?: return@post
        if (path.isNullOrBlank()) {
            releaseAudioFx()
            try { p.release() } catch (_: Throwable) {}
            exoPlayer = null
            ensureExoPlayerCreated(view)
            view.bindVideoSurface(exoPlayer, force = true)
            return@post
        }
        val pos = p.currentPosition.coerceAtLeast(0L)
        val wasPlaying = p.isPlaying
        releaseAudioFx()
        try { p.release() } catch (_: Throwable) {}
        exoPlayer = null
        ensureExoPlayerCreated(view)
        view.bindVideoSurface(exoPlayer, force = true)
        loadVideoInternal(path, pos)
        if (wasPlaying) exoPlayer?.play()
    }
}
