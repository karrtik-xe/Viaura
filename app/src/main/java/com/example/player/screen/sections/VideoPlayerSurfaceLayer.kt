package com.example.ui.screens

import android.graphics.Outline
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.player.VideoPlayerEngineView
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.math.roundToInt

/**
 * Native MPV SurfaceView rendering container (with zoom/pan/poster/exit freeze-frame)
 * and real-time Ambience Mode letterbox edge glow layer.
 * Feature: Video Surface & Ambience Glow. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */
@Composable
internal fun VideoScalableSurfaceLayer(
    state: VideoPlayerScreenState,
    targetDisplayScale: Float,
    animatedDisplayScale: Float
) {
    val controller = state.controller
    val coroutineScope = state.coroutineScope
    val resolvedPlayablePath = state.resolvedPlayablePath
    val channelMode = state.channelMode
    val shouldRotateForExit = state.shouldRotateForExit

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val effectiveDisplayScale = if (state.isPinchZooming) targetDisplayScale else animatedDisplayScale
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = effectiveDisplayScale,
                    scaleY = effectiveDisplayScale,
                    // NOTE: Flip / Mirror are intentionally NOT applied here. The mpv video is a native
                    // SurfaceView that ignores Compose rotationX/rotationY; the transform is applied
                    // inside mpv's filter chain via controller.setVideoTransform(...) instead.
                    translationX = state.videoPanOffset.x,
                    translationY = state.videoPanOffset.y
                )
                .then(
                    if (state.isPanAndZoomEnabled && (effectiveDisplayScale > 1.0f || state.videoZoomScale > 1.0f)) {
                        Modifier.pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                state.videoPanOffset += dragAmount
                            }
                        }
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!shouldRotateForExit &&
                !state.entryFakeLandscape &&
                resolvedPlayablePath.isNotBlank() &&
                (File(resolvedPlayablePath).exists() || resolvedPlayablePath.startsWith("fd://") || resolvedPlayablePath.startsWith("http://") || resolvedPlayablePath.startsWith("https://"))
            ) {
                AndroidView(
                    factory = { ctx ->
                        val parkedView = state.miniAdopted?.view
                        if (parkedView != null && controller.isAlive) {
                            (parkedView.parent as? ViewGroup)?.removeView(parkedView)
                            state.miniViewHolder[0] = parkedView
                            controller.resumePolling(coroutineScope)
                            parkedView
                        } else {
                            VideoPlayerEngineView(ctx).also { engineView ->
                                controller.attach(engineView, coroutineScope)
                                state.miniViewHolder[0] = engineView
                            }
                        }
                    },
                    update = { v ->
                        if (channelMode) {
                            v.outlineProvider = object : ViewOutlineProvider() {
                                override fun getOutline(view: View, outline: Outline) {
                                    outline.setRoundRect(0, 0, view.width, view.height, 14f * view.resources.displayMetrics.density)
                                }
                            }
                            v.clipToOutline = true
                        } else if (v.clipToOutline) {
                            v.clipToOutline = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .trackVideoGlassBounds(state.videoGlassSource)
                )
            }

            if ((state.controllerHasRenderedFirstFrame && controller.isResumeSeekVerified) ||
                ((state.controllerPos > 150L || (state.currentPositionMs > 150L && controller.isResumeSeekVerified)) && !state.isBuffering)
            ) {
                state.hasRenderedInitialFrame = true
            }
            val startupBlackAlpha by animateFloatAsState(
                targetValue = if (state.hasRenderedInitialFrame) 0f else 1f,
                animationSpec = tween(
                    durationMillis = 140,
                    easing = FastOutSlowInEasing
                ),
                label = "StartupBlackScreenAlpha"
            )

            if (startupBlackAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(alpha = startupBlackAlpha)
                        .background(Color.Black)
                )
            }

            val activeFreezeFrame = state.exitFreezeFrameBitmap ?: controller.lastCapturedFrame.value
            if (state.isExitingPlayer && activeFreezeFrame != null) {
                Image(
                    bitmap = activeFreezeFrame.asImageBitmap(),
                    contentDescription = "Video Exit Freeze Frame",
                    contentScale = when (state.aspectRatioMode) {
                        AspectRatioMode.FILL, AspectRatioMode.CROP -> ContentScale.Crop
                        else -> ContentScale.Fit
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
internal fun VideoAmbienceGlowLayer(
    state: VideoPlayerScreenState,
    animatedDisplayScale: Float
) {
    val realVideoWidth = state.realVideoWidth
    val realVideoHeight = state.realVideoHeight
    val isPlaying = state.isPlaying

    val showGlow = state.isAmbienceEnabled &&
        state.aspectRatioMode == AspectRatioMode.FIT &&
        animatedDisplayScale in 0.99f..1.01f &&
        !state.isExitingPlayer &&
        realVideoWidth > 0 && realVideoHeight > 0
    val glowAlpha by animateFloatAsState(
        targetValue = if (showGlow) 1f else 0f,
        animationSpec = tween(250),
        label = "AmbienceGlowAlpha"
    )
    AmbienceGlassSync(state.videoGlassSource, if (showGlow) realVideoWidth.toFloat() / realVideoHeight.toFloat() else 0f)
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var glowSize by remember { mutableStateOf(IntSize.Zero) }

    val cw = glowSize.width.toFloat()
    val ch = glowSize.height.toFloat()
    val dar = if (realVideoHeight > 0) realVideoWidth.toFloat() / realVideoHeight.toFloat() else 1f
    val fitW: Float
    val fitH: Float
    if (cw <= 0f || ch <= 0f) {
        fitW = 0f; fitH = 0f
    } else if (cw / ch > dar) {
        fitH = ch; fitW = ch * dar
    } else {
        fitW = cw; fitH = cw / dar
    }
    val picLeft = (cw - fitW) / 2f
    val picTop = (ch - fitH) / 2f

    val glowPausedKey = if (!isPlaying) state.currentPositionMs / 250L else 0L
    LaunchedEffect(showGlow, glowSize, realVideoWidth, realVideoHeight, isPlaying, glowPausedKey) {
        if (!showGlow || fitW < 4f || fitH < 4f) return@LaunchedEffect
        val src = android.graphics.Rect(
            picLeft.roundToInt() + 1,
            picTop.roundToInt() + 1,
            (picLeft + fitW).roundToInt() - 1,
            (picTop + fitH).roundToInt() - 1
        )
        val longSide = 160
        val bw: Int
        val bh: Int
        if (fitW >= fitH) {
            bw = longSide; bh = (longSide * fitH / fitW).roundToInt().coerceAtLeast(8)
        } else {
            bh = longSide; bw = (longSide * fitW / fitH).roundToInt().coerceAtLeast(8)
        }
        val bitmaps = arrayOfNulls<android.graphics.Bitmap>(2)
        var index = 0
        var pausedCaptures = 0
        while (true) {
            var bmp = bitmaps[index]
            if (bmp == null || bmp.width != bw || bmp.height != bh) {
                bmp = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888)
                bitmaps[index] = bmp
            }
            val target = bmp!!
            val ok = suspendCancellableCoroutine<Boolean> { cont ->
                state.controller.captureVideoRegion(target, src) { r ->
                    if (cont.isActive) cont.resumeWith(Result.success(r))
                }
            }
            if (ok) {
                frame = target.asImageBitmap()
                index = 1 - index
                if (!isPlaying) pausedCaptures++
            }
            if (!isPlaying) {
                if (pausedCaptures >= 2) break
                delay(160L)
            } else {
                delay(90L)
            }
        }
    }

    val img = frame
    if (!showGlow && glowAlpha <= 0.01f) return

    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { glowSize = it }
            .graphicsLayer(alpha = glowAlpha)
    ) {
        if (img != null && fitW >= 4f && fitH >= 4f) {
            val sideBars = fitW < cw - 1.5f
            val barA = if (sideBars) picLeft else picTop
            val barB = if (sideBars) (cw - picLeft - fitW) else (ch - picTop - fitH)
            for (bar in 0..1) {
                val thick = if (bar == 0) barA else barB
                if (thick < 1.5f) continue
                val x: Float
                val y: Float
                val w: Float
                val h: Float
                if (sideBars) {
                    x = if (bar == 0) 0f else picLeft + fitW; y = 0f; w = thick; h = ch
                } else {
                    x = 0f; y = if (bar == 0) 0f else picTop + fitH; w = cw; h = thick
                }
                Canvas(
                    modifier = Modifier
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                        .size(with(density) { w.toDp() }, with(density) { h.toDp() })
                        .clipToBounds()
                        .graphicsLayer {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                renderEffect = BlurEffect(
                                    28.dp.toPx(), 28.dp.toPx(), TileMode.Clamp
                                )
                            }
                        }
                ) {
                    val bw = img.width
                    val bh = img.height
                    val first = bar == 0
                    if (sideBars) {
                        val sw = (thick / fitW * bw).roundToInt().coerceIn(2, bw / 2)
                        val sx = if (first) 0 else bw - sw
                        withTransform({ scale(-1f, 1f, pivot = Offset(size.width / 2f, size.height / 2f)) }) {
                            drawImage(
                                image = img,
                                srcOffset = IntOffset(sx, 0),
                                srcSize = IntSize(sw, bh),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.High
                            )
                        }
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)),
                                startX = if (first) size.width else 0f,
                                endX = if (first) 0f else size.width
                            )
                        )
                    } else {
                        val sh = (thick / fitH * bh).roundToInt().coerceIn(2, bh / 2)
                        val sy = if (first) 0 else bh - sh
                        withTransform({ scale(1f, -1f, pivot = Offset(size.width / 2f, size.height / 2f)) }) {
                            drawImage(
                                image = img,
                                srcOffset = IntOffset(0, sy),
                                srcSize = IntSize(bw, sh),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.High
                            )
                        }
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)),
                                startY = if (first) size.height else 0f,
                                endY = if (first) 0f else size.height
                            )
                        )
                    }
                }
            }
        }
    }
}
