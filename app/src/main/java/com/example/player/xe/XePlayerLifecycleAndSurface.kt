package com.example.player

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.Surface
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Surface attachment, mini/PiP handover, lifecycle pause/resume, frame capture,
 * and Auto Frame Rate (API 30+) management for ViauraPlayerController.
 * Feature: Media3 ExoPlayer Engine. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

internal fun ViauraPlayerController.attachImpl(view: VideoPlayerEngineView, scope: CoroutineScope) {
    if (isReleased) return
    engineView = view
    controllerScope = scope
    view.boundController = this
    VideoPlayerEngineView.current = WeakReference(view)

    val appCtx = view.context.applicationContext
    val fontDirs = listOfNotNull(
        subtitleFontDirectory,
        SubtitleFontManager.getSubFontsDir(appCtx).absolutePath
    ).distinct()
    view.primaryAssHandler.setFontDirs(fontDirs)
    view.secondaryAssHandler.setFontDirs(fontDirs)

    view.onSurfaceAvailableCallback = {
        if (!isReleased) {
            mainHandler.post {
                view.bindVideoSurface(exoPlayer, force = true)
                // surface came back (screen ON / app foreground / re-parenting): verify frames really reach it
                onVideoSurfaceRestoredImpl()
            }
        }
    }
    view.onSurfaceDestroyedCallback = {
        // Keep audio/player alive; detach the dying surface cleanly before Android abandons its BufferQueue
        onVideoSurfaceLostImpl()
    }
    view.onSmoothMotionActiveChanged = { active ->
        if (_smoothMotionActive.value != active) _smoothMotionActive.value = active
    }

    mainHandler.post {
        if (isReleased) return@post
        ensureExoPlayerCreated(view)
        view.bindVideoSurface(exoPlayer, force = true)
        view.setVideoTransform(videoFlipVertical, videoMirrorHorizontal)
        applyColorMatrixToView()
        view.setVideoOutputOptions(
            toneMapCurve = optHdrToneMapping,
            smoothMotion = optSmoothMotion,
            deinterlaceMode = optDeinterlaceMode,
            displayHdr = optDisplayHdr,
            weakDevice = optWeakDevice
        )
        view.setVideoStreamSignal(
            hdrKind = streamHdrKind,
            isBt2020 = streamIsBt2020,
            hdrPeakNits = streamHdrPeakNits,
            interlacedHint = streamInterlacedHint,
            videoFps = streamVideoFps
        )
        applySubtitleViewStyle()
        val pending = pendingFilePath
        if (!pending.isNullOrBlank()) {
            val startPos = pendingStartPositionMs
            pendingFilePath = null
            pendingStartPositionMs = 0L
            loadVideoInternal(pending, startPos)
        }
    }

    resumePollingImpl(scope)
}

internal fun ViauraPlayerController.resumePollingImpl(scope: CoroutineScope) {
    controllerScope = scope
    startPollingLoop(scope)
}

internal fun ViauraPlayerController.markSeamlessHandOverImpl(noDuck: Boolean, windowMs: Long) {
    val now = System.currentTimeMillis()
    handOverGuardUntil = now + windowMs
    if (noDuck) seamlessHandOverUntil = now + windowMs
    engineView?.let { v ->
        mainHandler.post {
            if (!isReleased) {
                v.bindVideoSurface(exoPlayer, force = true)
            }
        }
    }
}

internal fun ViauraPlayerController.onStartImpl() {
    stoppedSinceLifecyclePause = false
}

internal fun ViauraPlayerController.onPauseImpl() {
    if (isReleased) return
    if (System.currentTimeMillis() < handOverGuardUntil) return
    val wasPlaying = _playWhenReady.value || _isPlaying.value
    lifecyclePauseRecorded = wasPlaying
    if (wasPlaying) {
        pauseImpl()
    }
}

internal fun ViauraPlayerController.onStopImpl() {
    if (System.currentTimeMillis() < handOverGuardUntil) return
    stoppedSinceLifecyclePause = true
}

internal fun ViauraPlayerController.onResumeImpl() {
    if (isReleased) return
    engineView?.let { v ->
        mainHandler.post {
            if (!isReleased && v.hasLiveSurface()) {
                v.bindVideoSurface(exoPlayer, force = true)
            }
        }
    }
    if (lifecyclePauseRecorded && stoppedSinceLifecyclePause) {
        lifecyclePauseRecorded = false
        stoppedSinceLifecyclePause = false
        playImpl()
    } else {
        lifecyclePauseRecorded = false
        stoppedSinceLifecyclePause = false
    }
    scheduleVideoOutputCheck(250L)
}

internal fun ViauraPlayerController.refreshSurfaceImpl() {
    val v = engineView ?: return
    mainHandler.post {
        if (!isReleased) {
            v.bindVideoSurface(exoPlayer, force = true)
        }
    }
}

internal fun ViauraPlayerController.captureCurrentFrameImpl(onComplete: ((Bitmap?) -> Unit)?) {
    val v = engineView
    if (v == null || !v.hasLiveSurface()) {
        onComplete?.invoke(null)
        return
    }
    val w = (_videoWidth.value.takeIf { it > 0 } ?: v.activeVideoWidth()).coerceIn(64, 1920)
    val h = (_videoHeight.value.takeIf { it > 0 } ?: v.activeVideoHeight()).coerceIn(64, 1080)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    v.captureFrame(bmp, null) { ok ->
        if (ok) {
            _lastCapturedFrame.value = bmp
            onComplete?.invoke(bmp)
        } else {
            bmp.recycle()
            onComplete?.invoke(null)
        }
    }
}

internal fun ViauraPlayerController.captureGlassSampleImpl(dest: Bitmap, onResult: (Boolean) -> Unit) {
    val v = engineView
    if (isReleased || v == null || !v.hasLiveSurface()) {
        onResult(false)
        return
    }
    v.captureFrame(dest, null, onResult)
}

internal fun ViauraPlayerController.captureVideoRegionImpl(dest: Bitmap, srcRect: Rect, onResult: (Boolean) -> Unit) {
    val v = engineView
    if (isReleased || v == null || !v.hasLiveSurface()) {
        onResult(false)
        return
    }
    v.captureFrame(dest, srcRect, onResult)
}

internal fun ViauraPlayerController.setAutoFrameRateImpl(enabled: Boolean, suspended: Boolean, activity: Activity?) {
    optAutoFrameRate = enabled
    optFrameRateSuspended = suspended
    frameRateActivity = activity?.let(::WeakReference)
    if (!enabled || suspended) {
        resetFrameRateHintImpl()
    } else {
        applyFrameRateHintForCurrentVideo()
    }
}

internal fun ViauraPlayerController.applyFrameRateHintForCurrentVideo() {
    if (!optAutoFrameRate || optFrameRateSuspended) return
    val p = exoPlayer ?: return
    val fps = p.videoFormat?.frameRate?.takeIf { it > 1f && it.isFinite() } ?: return
    if (kotlin.math.abs(fps - frameRateApplied) < 0.05f) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        if (engineView?.applyDisplayFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE) == true) {
            frameRateApplied = fps
        }
    }
}

internal fun ViauraPlayerController.resetFrameRateHintImpl() {
    if (frameRateApplied <= 0f) return
    frameRateApplied = 0f
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        engineView?.applyDisplayFrameRate(0f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
    }
}

internal fun ViauraPlayerController.releaseImpl() {
    synchronized(releaseGuard) {
        if (isReleased) return
        isReleased = true
    }
    try {
        GoogleFontsManager.removeListener(googleFontsListener)
    } catch (_: Throwable) {}
    pollingJob?.cancel()
    pollingJob = null
    advancedAssJob?.cancel()
    advancedAssJob = null
    playerScope.launch(Dispatchers.IO) {}
    mainHandler.post {
        try { resetFrameRateHintImpl() } catch (_: Throwable) {}
        releaseAudioFx()
        try {
            exoPlayer?.release()
        } catch (_: Throwable) {}
        exoPlayer = null
        try {
            engineView?.releaseView()
        } catch (_: Throwable) {}
        engineView = null
    }
}

internal fun ViauraPlayerController.playImpl() {
    _playWhenReady.value = true
    _eofReached.value = false
    mainHandler.post {
        if (!isReleased) {
            val p = exoPlayer
            if (p == null || _playbackFailed.value) {
                currentFilePath?.let { path ->
                    _playbackFailed.value = false
                    _errorMessage.value = null
                    loadVideoInternal(path, lastLoadStartMs.coerceAtLeast(0L), keepFallbackStage = true)
                }
            } else if (p.playbackState == Player.STATE_ENDED) {
                val target = if (mediaReady && p.duration > 2_000L) 0L else lastLoadStartMs.coerceAtLeast(0L)
                p.seekTo(target)
                p.prepare()
                p.play()
            } else if (p.playbackState == Player.STATE_IDLE) {
                p.prepare()
                p.play()
            } else {
                p.play()
            }
            if (recovery.surfaceLost) onVideoSurfaceRestoredImpl()
        }
    }
}

internal fun ViauraPlayerController.pauseImpl() {
    _playWhenReady.value = false
    mainHandler.post {
        if (!isReleased) exoPlayer?.pause()
    }
}

internal fun ViauraPlayerController.togglePlayPauseImpl() {
    mainHandler.post {
        val p = exoPlayer ?: return@post
        if (p.playbackState == Player.STATE_ENDED || _eofReached.value) {
            _playWhenReady.value = true
            _eofReached.value = false
            val target = if (mediaReady && p.duration > 2_000L) 0L else lastLoadStartMs.coerceAtLeast(0L)
            p.seekTo(target)
            p.prepare()
            p.play()
            return@post
        }
        val next = !p.playWhenReady
        _playWhenReady.value = next
        if (next) p.play() else p.pause()
    }
}
