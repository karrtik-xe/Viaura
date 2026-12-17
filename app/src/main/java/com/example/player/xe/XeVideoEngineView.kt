package com.example.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RenderEffect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Gravity
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.SubtitleView
import io.github.xe.AssHandler
import io.github.xe.SubtitleOverlayView
import java.lang.ref.WeakReference

/**
 * Native Android view hosting ExoPlayer's video surface ([SurfaceView] by default for smooth
 * zero-copy hardware composition, falling back to [TextureView] when geometric transforms or
 * color filters are active), [AspectRatioFrameLayout], [AssHandler] / [SubtitleOverlayView] layers
 * for libass ASS/SSA rendering, and Media3 [SubtitleView] for non-ASS subtitle formats.
 * Feature: Media3 ExoPlayer Video Surface. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */
@OptIn(UnstableApi::class)
class VideoPlayerEngineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    companion object {
        @Volatile
        var current: WeakReference<VideoPlayerEngineView>? = null

        fun forwardKey(event: KeyEvent): Boolean {
            if (event.action != KeyEvent.ACTION_DOWN) return false
            val view = current?.get() ?: return false
            val controller = view.boundController ?: return false
            return when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                    controller.togglePlayPause()
                    true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    controller.play()
                    true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    controller.pause()
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    controller.seekTo((controller.currentPositionMs.value + 10_000L).coerceAtMost(controller.durationMs.value.coerceAtLeast(0L)))
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    controller.seekTo((controller.currentPositionMs.value - 10_000L).coerceAtLeast(0L))
                    true
                }
                else -> false
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    internal var boundController: ViauraPlayerController? = null

    val aspectLayout: AspectRatioFrameLayout = AspectRatioFrameLayout(context).apply {
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER)
    }

    val surfaceView: SurfaceView = SurfaceView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    val textureView: TextureView = TextureView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        visibility = View.GONE
    }

    @Volatile private var usingTextureView: Boolean = false
    @Volatile private var usingGlView: Boolean = false
    @Volatile private var surfaceViewAvailable: Boolean = false
    @Volatile private var glSurfaceAvailable: Boolean = false
    @Volatile private var pendingSurfaceViewBind: Boolean = false
    private var pendingPrevModeCode: Int = -1
    private var anime4kGlView: XeAnime4kGlView? = null
    private var anime4kMode: Anime4kMode = Anime4kMode.OFF
    private var currentColorMatrix: ColorMatrix? = null
    private var currentSharpness: Int = 0
    private var currentDenoise: Int = 0
    private var currentDeband: Boolean = false
    private var optToneMapCurve: HdrToneMapCurve = HdrToneMapCurve.AUTO
    private var optDeinterlaceMode: DeinterlaceModeOpt = DeinterlaceModeOpt.AUTO
    private var optSmoothMotion: Boolean = false
    private var optDisplayHdr: Boolean = false
    private var optWeakDevice: Boolean = false
    private var streamHdrKind: HdrTransferKind = HdrTransferKind.SDR
    private var streamIsBt2020: Boolean = false
    private var streamHdrPeakNits: Float = 1000f
    private var streamInterlacedHint: Boolean = false
    private var streamVideoFps: Float = 0f
    private var glPlaybackActive: Boolean = false
    private var lastVideoWidth: Int = 0
    private var lastVideoHeight: Int = 0
    private var flipV: Boolean = false
    private var mirrorH: Boolean = false
    private var hasColorFilter: Boolean = false
    private var boundPlayerRef: WeakReference<ExoPlayer>? = null
    private var boundModeCode: Int = -1
    var onSmoothMotionActiveChanged: ((Boolean) -> Unit)? = null

    val primaryAssOverlay: SubtitleOverlayView = SubtitleOverlayView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    val secondaryAssOverlay: SubtitleOverlayView = SubtitleOverlayView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    val subtitleView: SubtitleView = SubtitleView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setUserDefaultStyle()
        setUserDefaultTextSize()
    }

    val primaryAssHandler: AssHandler = AssHandler(context.applicationContext, primaryAssOverlay)
    val secondaryAssHandler: AssHandler = AssHandler(context.applicationContext, secondaryAssOverlay)

    var onSurfaceAvailableCallback: (() -> Unit)? = null
    var onSurfaceDestroyedCallback: (() -> Unit)? = null

    init {
        aspectLayout.addView(surfaceView)
        aspectLayout.addView(textureView)
        aspectLayout.addView(subtitleView)
        aspectLayout.addView(secondaryAssOverlay)
        aspectLayout.addView(primaryAssOverlay)
        addView(aspectLayout)

        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                surfaceViewAvailable = true
                try { holder.setSizeFromLayout() } catch (_: Throwable) {}
                if (!usingTextureView && !usingGlView) {
                    if (pendingSurfaceViewBind && surfaceView.width > 0 && surfaceView.height > 0) {
                        pendingSurfaceViewBind = false
                        bindVideoSurface(boundController?.exoPlayer, force = true)
                    }
                    onSurfaceAvailableCallback?.invoke()
                }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                if (width > 0 && height > 0 && !usingTextureView && !usingGlView) {
                    if (pendingSurfaceViewBind || boundModeCode != 0) {
                        pendingSurfaceViewBind = false
                        bindVideoSurface(boundController?.exoPlayer, force = true)
                    }
                }
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                surfaceViewAvailable = false
                invalidateSurfaceBinding()
                if (!usingTextureView && !usingGlView) onSurfaceDestroyedCallback?.invoke()
            }
        })

        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                if (usingTextureView && !usingGlView) onSurfaceAvailableCallback?.invoke()
            }

            override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {}

            override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                invalidateSurfaceBinding()
                if (usingTextureView && !usingGlView) onSurfaceDestroyedCallback?.invoke()
                return true
            }

            override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {}
        }
    }

    private fun ensureGlView(): XeAnime4kGlView {
        anime4kGlView?.let { return it }
        val gl = XeAnime4kGlView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            visibility = View.GONE
            if (lastVideoWidth > 0 && lastVideoHeight > 0) {
                setVideoDimensions(lastVideoWidth, lastVideoHeight)
            }
            onDecoderSurfaceReady = {
                glSurfaceAvailable = true
                if (usingGlView) {
                    invalidateSurfaceBinding()
                    bindVideoSurface(boundController?.exoPlayer, force = true)
                    onSurfaceAvailableCallback?.invoke()
                }
            }
            onDecoderSurfaceDestroyed = {
                glSurfaceAvailable = false
                invalidateSurfaceBinding()
                if (usingGlView) onSurfaceDestroyedCallback?.invoke()
            }
            onSmoothMotionActiveChanged = { active ->
                this@VideoPlayerEngineView.onSmoothMotionActiveChanged?.invoke(active)
            }
            setPlaybackActive(glPlaybackActive)
        }
        aspectLayout.addView(gl, 0)
        anime4kGlView = gl
        return gl
    }

    fun isUsingTextureView(): Boolean = usingTextureView

    fun activeVideoWidth(): Int = when {
        usingGlView -> anime4kGlView?.width ?: surfaceView.width
        usingTextureView -> textureView.width
        else -> surfaceView.width
    }

    fun activeVideoHeight(): Int = when {
        usingGlView -> anime4kGlView?.height ?: surfaceView.height
        usingTextureView -> textureView.height
        else -> surfaceView.height
    }

    fun invalidateSurfaceBinding() {
        boundPlayerRef = null
        boundModeCode = -1
    }

    fun bindVideoSurface(player: ExoPlayer?, force: Boolean = false) {
        if (player == null) return
        val runnable = Runnable {
            val targetMode = when {
                usingGlView -> 2
                usingTextureView -> 1
                else -> 0
            }
            val sameBinding = !force && boundPlayerRef?.get() === player && boundModeCode == targetMode
            if (!sameBinding) {
                if (targetMode == 0) {
                    val surfaceReady = surfaceViewAvailable &&
                        surfaceView.holder.surface?.isValid == true &&
                        surfaceView.width > 0 &&
                        surfaceView.height > 0
                    if (!surfaceReady) {
                        if (pendingPrevModeCode == -1 && boundModeCode != -1 && boundModeCode != 0) {
                            pendingPrevModeCode = boundModeCode
                        }
                        pendingSurfaceViewBind = true
                        try { player.clearVideoSurface() } catch (_: Throwable) {}
                        try { surfaceView.holder.setSizeFromLayout() } catch (_: Throwable) {}
                        aspectLayout.requestLayout()
                        surfaceView.requestLayout()
                        // Also post a fallback re-check in case surfaceChanged already fired at the same layout size
                        surfaceView.post {
                            if (pendingSurfaceViewBind && !usingGlView && !usingTextureView &&
                                surfaceViewAvailable && surfaceView.holder.surface?.isValid == true &&
                                surfaceView.width > 0 && surfaceView.height > 0
                            ) {
                                pendingSurfaceViewBind = false
                                bindVideoSurface(boundController?.exoPlayer, force = true)
                            }
                        }
                        return@Runnable
                    }
                }
                val effectivePrev = if (pendingPrevModeCode != -1) pendingPrevModeCode else boundModeCode
                val modeSwitched = effectivePrev != -1 && effectivePrev != targetMode
                pendingPrevModeCode = -1
                pendingSurfaceViewBind = false
                boundPlayerRef = WeakReference(player)
                boundModeCode = targetMode
                when (targetMode) {
                    2 -> {
                        val gl = ensureGlView()
                        val glSurf = gl.getDecoderSurface()
                        if (glSurf != null && glSurf.isValid) {
                            player.setVideoSurface(glSurf)
                            if (modeSwitched && !player.isPlaying && player.playbackState == androidx.media3.common.Player.STATE_READY) {
                                player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
                                player.seekTo(player.currentPosition.coerceAtLeast(0L))
                            }
                        }
                    }
                    1 -> {
                        player.setVideoTextureView(textureView)
                        if (modeSwitched && !player.isPlaying && player.playbackState == androidx.media3.common.Player.STATE_READY) {
                            player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
                            player.seekTo(player.currentPosition.coerceAtLeast(0L))
                        }
                    }
                    else -> {
                        if (modeSwitched) {
                            try { player.clearVideoSurface() } catch (_: Throwable) {}
                        }
                        try { surfaceView.holder.setSizeFromLayout() } catch (_: Throwable) {}
                        aspectLayout.requestLayout()
                        surfaceView.requestLayout()
                        player.setVideoSurfaceView(surfaceView)
                        if (modeSwitched) {
                            try {
                                player.videoScalingMode = androidx.media3.common.C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                                player.videoScalingMode = androidx.media3.common.C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                            } catch (_: Throwable) {}
                            if (player.playbackState == androidx.media3.common.Player.STATE_READY) {
                                player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
                                player.seekTo(player.currentPosition.coerceAtLeast(0L))
                            }
                        }
                    }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) runnable.run() else mainHandler.post(runnable)
    }

    private fun glShaderWantedWithoutToneMap(): Boolean =
        anime4kMode != Anime4kMode.OFF ||
            currentDeband ||
            currentDenoise > 0 ||
            currentSharpness > 0 ||
            effectiveDeinterlace() ||
            effectiveSmoothMotion()

    private fun effectiveToneMapCurve(): HdrToneMapCurve {
        if (streamHdrKind == HdrTransferKind.SDR) return HdrToneMapCurve.OFF
        if (optToneMapCurve == HdrToneMapCurve.OFF) return HdrToneMapCurve.OFF
        if (optToneMapCurve == HdrToneMapCurve.AUTO) {
            return if (!optDisplayHdr || glShaderWantedWithoutToneMap()) HdrToneMapCurve.BT2390 else HdrToneMapCurve.OFF
        }
        return optToneMapCurve
    }

    private fun effectiveDeinterlace(): Boolean = when (optDeinterlaceMode) {
        DeinterlaceModeOpt.ON -> true
        DeinterlaceModeOpt.OFF -> false
        DeinterlaceModeOpt.AUTO -> streamInterlacedHint
    }

    private fun effectiveSmoothMotion(): Boolean {
        if (!optSmoothMotion || optWeakDevice) return false
        val hz = currentDisplayRefreshHz()
        return streamVideoFps <= 0f || streamVideoFps < hz - 2f
    }

    private fun currentDisplayRefreshHz(): Float = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.refreshRate ?: 60f
        } else {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager)?.defaultDisplay?.refreshRate ?: 60f
        }
    } catch (_: Throwable) {
        60f
    }

    /** The GPU shader surface is needed whenever Anime4K, Deband, Sharpen, Denoise, Deinterlace, Smooth Motion, or HDR Tone Mapping runs. */
    private fun glShaderWanted(): Boolean = glShaderWantedWithoutToneMap() || effectiveToneMapCurve() != HdrToneMapCurve.OFF

    private fun buildGlOutputConfig(): XeGlOutputConfig = XeGlOutputConfig(
        mode = anime4kMode,
        flipVertical = flipV,
        mirrorHorizontal = mirrorH,
        colorMatrix = currentColorMatrix,
        sharpness = currentSharpness,
        denoise = currentDenoise,
        deband = currentDeband,
        hdrKind = streamHdrKind,
        toneMapCurve = effectiveToneMapCurve(),
        isBt2020 = streamIsBt2020,
        hdrPeakNits = streamHdrPeakNits,
        deinterlace = effectiveDeinterlace(),
        smoothMotion = effectiveSmoothMotion(),
        weakDevice = optWeakDevice
    )

    private fun pushGlConfigAndRefresh() {
        val wantGl = glShaderWanted()
        if (wantGl) {
            val gl = ensureGlView()
            gl.setPlaybackActive(glPlaybackActive)
            gl.setRenderConfig(buildGlOutputConfig())
        } else {
            onSmoothMotionActiveChanged?.invoke(false)
        }
        refreshSurfaceModeLocked()
    }

    private fun refreshSurfaceModeLocked() {
        val needGl = glShaderWanted()
        val needTexture = !needGl && (flipV || mirrorH || hasColorFilter)
        if (needGl != usingGlView || needTexture != usingTextureView) {
            if (boundModeCode != -1) pendingPrevModeCode = boundModeCode
            usingGlView = needGl
            usingTextureView = needTexture
            if (needGl) {
                val gl = ensureGlView()
                gl.visibility = View.VISIBLE
                textureView.visibility = View.GONE
                surfaceView.visibility = View.GONE
                gl.onResume()
            } else {
                try { boundController?.exoPlayer?.clearVideoSurface() } catch (_: Throwable) {}
                anime4kGlView?.let {
                    it.visibility = View.GONE
                    it.onPause()
                }
                textureView.visibility = if (needTexture) View.VISIBLE else View.GONE
                surfaceView.visibility = if (needTexture) View.GONE else View.VISIBLE
                if (!needTexture) {
                    try { surfaceView.holder.setSizeFromLayout() } catch (_: Throwable) {}
                    aspectLayout.requestLayout()
                    surfaceView.requestLayout()
                }
            }
            bindVideoSurface(boundController?.exoPlayer, force = true)
        }
    }

    fun hasLiveSurface(): Boolean = when {
        usingGlView -> glSurfaceAvailable && anime4kGlView?.hasValidDecoderSurface() == true
        usingTextureView -> textureView.isAvailable
        else -> surfaceViewAvailable && surfaceView.holder.surface?.isValid == true
    }

    fun applyDisplayFrameRate(fps: Float, compatibility: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return when {
            usingGlView -> {
                val s = anime4kGlView?.holder?.surface
                if (s == null || !s.isValid) return false
                try { s.setFrameRate(fps, compatibility); true } catch (_: Throwable) { false }
            }
            !usingTextureView -> {
                val s = surfaceView.holder.surface
                if (s == null || !s.isValid) return false
                try { s.setFrameRate(fps, compatibility); true } catch (_: Throwable) { false }
            }
            else -> {
                val st = textureView.surfaceTexture ?: return false
                val s = Surface(st)
                try {
                    s.setFrameRate(fps, compatibility)
                    true
                } catch (_: Throwable) {
                    false
                } finally {
                    s.release()
                }
            }
        }
    }

    fun setVideoAspectRatio(width: Int, height: Int, pixelAspectRatio: Float = 1f) {
        if (width <= 0 || height <= 0) return
        lastVideoWidth = width
        lastVideoHeight = height
        anime4kGlView?.setVideoDimensions(width, height)
        val dar = (width.toFloat() * pixelAspectRatio.coerceAtLeast(0.1f)) / height.toFloat()
        post {
            aspectLayout.setAspectRatio(dar)
        }
    }

    fun setVideoTransform(flipVertical: Boolean, mirrorHorizontal: Boolean) {
        post {
            flipV = flipVertical
            mirrorH = mirrorHorizontal
            textureView.scaleX = if (mirrorHorizontal) -1f else 1f
            textureView.scaleY = if (flipVertical) -1f else 1f
            pushGlConfigAndRefresh()
        }
    }

    fun setVideoColorMatrix(matrix: ColorMatrix?) {
        post {
            currentColorMatrix = matrix
            hasColorFilter = matrix != null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                textureView.setRenderEffect(
                    matrix?.let { RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(it)) }
                )
            } else {
                val paint = matrix?.let {
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(it) }
                }
                textureView.setLayerPaint(paint)
            }
            pushGlConfigAndRefresh()
        }
    }

    fun setVideoShaderEnhancements(
        anime4k: Anime4kMode,
        sharpness: Int,
        denoise: Int,
        deband: Boolean
    ) {
        post {
            anime4kMode = anime4k
            currentSharpness = sharpness
            currentDenoise = denoise
            currentDeband = deband
            pushGlConfigAndRefresh()
        }
    }

    internal fun setVideoOutputOptions(
        toneMapCurve: HdrToneMapCurve,
        smoothMotion: Boolean,
        deinterlaceMode: DeinterlaceModeOpt,
        displayHdr: Boolean,
        weakDevice: Boolean
    ) {
        post {
            optToneMapCurve = toneMapCurve
            optSmoothMotion = smoothMotion
            optDeinterlaceMode = deinterlaceMode
            optDisplayHdr = displayHdr
            optWeakDevice = weakDevice
            pushGlConfigAndRefresh()
        }
    }

    internal fun setVideoStreamSignal(
        hdrKind: HdrTransferKind,
        isBt2020: Boolean,
        hdrPeakNits: Float,
        interlacedHint: Boolean,
        videoFps: Float
    ) {
        post {
            streamHdrKind = hdrKind
            streamIsBt2020 = isBt2020
            streamHdrPeakNits = hdrPeakNits
            streamInterlacedHint = interlacedHint
            streamVideoFps = videoFps
            pushGlConfigAndRefresh()
        }
    }

    fun setGlPlaybackActive(playing: Boolean) {
        post {
            glPlaybackActive = playing
            anime4kGlView?.setPlaybackActive(playing)
        }
    }

    fun resetGlTemporalHistory() {
        post {
            anime4kGlView?.resetTemporalHistory()
        }
    }

    fun captureFrame(dest: Bitmap, srcRect: Rect? = null, onResult: (Boolean) -> Unit) {
        val runCapture = {
            try {
                if (usingGlView) {
                    val gl = anime4kGlView
                    if (gl == null || !glSurfaceAvailable || gl.holder.surface?.isValid != true ||
                        gl.width <= 0 || gl.height <= 0
                    ) {
                        onResult(false)
                    } else {
                        val clamped = srcRect?.let {
                            Rect(
                                it.left.coerceIn(0, gl.width - 1),
                                it.top.coerceIn(0, gl.height - 1),
                                it.right.coerceIn(1, gl.width),
                                it.bottom.coerceIn(1, gl.height)
                            )
                        }
                        if (clamped != null && (clamped.width() <= 0 || clamped.height() <= 0)) {
                            onResult(false)
                        } else {
                            PixelCopy.request(
                                gl,
                                clamped,
                                dest,
                                { code -> onResult(code == PixelCopy.SUCCESS) },
                                mainHandler
                            )
                        }
                    }
                } else if (!usingTextureView) {
                    if (!surfaceViewAvailable || surfaceView.holder.surface?.isValid != true ||
                        surfaceView.width <= 0 || surfaceView.height <= 0
                    ) {
                        onResult(false)
                    } else {
                        val clamped = srcRect?.let {
                            Rect(
                                it.left.coerceIn(0, surfaceView.width - 1),
                                it.top.coerceIn(0, surfaceView.height - 1),
                                it.right.coerceIn(1, surfaceView.width),
                                it.bottom.coerceIn(1, surfaceView.height)
                            )
                        }
                        if (clamped != null && (clamped.width() <= 0 || clamped.height() <= 0)) {
                            onResult(false)
                        } else {
                            PixelCopy.request(
                                surfaceView,
                                clamped,
                                dest,
                                { code -> onResult(code == PixelCopy.SUCCESS) },
                                mainHandler
                            )
                        }
                    }
                } else if (!textureView.isAvailable || textureView.width <= 0 || textureView.height <= 0) {
                    onResult(false)
                } else if (srcRect == null) {
                    val bmp = textureView.getBitmap(dest)
                    onResult(bmp != null)
                } else {
                    val full = textureView.bitmap
                    if (full == null) {
                        onResult(false)
                    } else {
                        val clamped = Rect(
                            srcRect.left.coerceIn(0, full.width - 1),
                            srcRect.top.coerceIn(0, full.height - 1),
                            srcRect.right.coerceIn(1, full.width),
                            srcRect.bottom.coerceIn(1, full.height)
                        )
                        if (clamped.width() <= 0 || clamped.height() <= 0) {
                            full.recycle()
                            onResult(false)
                        } else {
                            val canvas = Canvas(dest)
                            canvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                            canvas.drawBitmap(full, clamped, Rect(0, 0, dest.width, dest.height), Paint(Paint.FILTER_BITMAP_FLAG))
                            full.recycle()
                            onResult(true)
                        }
                    }
                }
            } catch (_: Throwable) {
                onResult(false)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) runCapture() else mainHandler.post(runCapture)
    }

    fun releaseView() {
        anime4kGlView?.releaseGlResources()
        anime4kGlView = null
        primaryAssHandler.release()
        secondaryAssHandler.release()
        if (current?.get() === this) current = null
        boundController = null
    }
}
