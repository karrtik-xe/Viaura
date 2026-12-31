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
 * Native XE SurfaceView rendering container (with zoom/pan/poster/exit freeze-frame)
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
        val orientationEase = remember { androidx.compose.animation.core.Animatable(1f) }
        var lastOrientation by remember { androidx.compose.runtime.mutableIntStateOf(state.configuration.orientation) }
        androidx.compose.runtime.LaunchedEffect(state.configuration.orientation) {
            if (state.configuration.orientation != lastOrientation) {
                lastOrientation = state.configuration.orientation
                orientationEase.snapTo(0.96f)
                orientationEase.animateTo(
                    1f,
                    androidx.compose.animation.core.tween(durationMillis = 220, easing = FastOutSlowInEasing)
                )
            }
        }
        val orientScale = orientationEase.value
        val effectiveDisplayScale = (if (state.isPinchZooming) targetDisplayScale else animatedDisplayScale) * (0.985f + 0.015f * orientScale)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = effectiveDisplayScale,
                    scaleY = effectiveDisplayScale,
                    // NOTE: Flip / Mirror are intentionally NOT applied here. The xe video is a native
                    // SurfaceView that ignores Compose rotationX/rotationY; the transform is applied
                    // inside xe's filter chain via controller.setVideoTransform(...) instead.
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
                                val manualMode = when (state.decoderMode) {
                                    DecoderMode.HW -> com.example.ui.state.HwAccelMode.PREFER
                                    DecoderMode.SW -> com.example.ui.state.HwAccelMode.DISABLE
                                    else -> com.example.ui.state.HwAccelMode.FORCE
                                }
                                controller.setDecoderChoice(state.decoderMode == DecoderMode.AUTO, manualMode)
                                controller.setVideoOutputOptions(
                                    state.uiState.playerSettings.hdrToneMapping,
                                    state.uiState.playerSettings.smoothMotion,
                                    state.uiState.playerSettings.deinterlaceMode,
                                    state.outputCaps.displayHdr,
                                    state.weakPhone
                                )
                                controller.setVideoFilterAndAdjustments(state.videoFilterPreset, state.manualVideoAdjustments)
                                controller.setVideoTransform(state.isVideoFlippedVertically, state.isVideoMirrored)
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
    effectiveDisplayScale: Float
) {
    val realVideoWidth = state.realVideoWidth
    val realVideoHeight = state.realVideoHeight
    val isPlaying = state.isPlaying

    val showGlow = state.isAmbienceEnabled &&
        !state.isExitingPlayer &&
        !state.isInitialStreamLoading &&
        // NOT tied to isBuffering: every seek buffers for a moment, and hiding the glow then flashed black bars
        state.controllerHasRenderedFirstFrame &&
        realVideoWidth > 0 && realVideoHeight > 0
    val glowAlpha by animateFloatAsState(
        targetValue = if (showGlow) 1f else 0f,
        animationSpec = tween(250),
        label = "AmbienceGlowAlpha"
    )
    val dar = if (realVideoHeight > 0) realVideoWidth.toFloat() / realVideoHeight.toFloat() else 1f
    AmbienceGlassSync(state.videoGlassSource, if (showGlow) dar else 0f)
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var glowSize by remember { mutableStateOf(IntSize.Zero) }

    val cw = glowSize.width.toFloat()
    val ch = glowSize.height.toFloat()
    val baseFitW: Float
    val baseFitH: Float
    if (cw <= 0f || ch <= 0f) {
        baseFitW = 0f; baseFitH = 0f
    } else if (cw / ch > dar) {
        baseFitH = ch; baseFitW = ch * dar
    } else {
        baseFitW = cw; baseFitH = cw / dar
    }
    val dispW = baseFitW * effectiveDisplayScale
    val dispH = baseFitH * effectiveDisplayScale
    val picLeft = (cw - dispW) / 2f + state.videoPanOffset.x
    val picTop = (ch - dispH) / 2f + state.videoPanOffset.y
    val picRight = picLeft + dispW
    val picBottom = picTop + dispH

    val visLeft = picLeft.coerceIn(0f, cw)
    val visTop = picTop.coerceIn(0f, ch)
    val visRight = picRight.coerceIn(visLeft, cw)
    val visBottom = picBottom.coerceIn(visTop, ch)
    val anyMarginVisible = cw > 4f && ch > 4f && (
        visLeft > 1.5f || (cw - visRight) > 1.5f || visTop > 1.5f || (ch - visBottom) > 1.5f
        )

    // the last glow picture stays during a seek; it is dropped only when another video is loading
    LaunchedEffect(state.isInitialStreamLoading, state.controllerHasRenderedFirstFrame) {
        if (state.isInitialStreamLoading || !state.controllerHasRenderedFirstFrame) {
            frame = null
        }
    }

    val glowPausedKey = if (!isPlaying) state.currentPositionMs / 250L else 0L
    // also keyed on buffering: a paused seek takes a fresh picture once the new position is ready
    val glowBuffering = state.isBuffering
    LaunchedEffect(showGlow, anyMarginVisible, realVideoWidth, realVideoHeight, isPlaying, glowPausedKey, glowBuffering) {
        if (!showGlow || !anyMarginVisible || baseFitW < 4f || baseFitH < 4f) return@LaunchedEffect
        val longSide = 160
        val bw: Int
        val bh: Int
        if (baseFitW >= baseFitH) {
            bw = longSide; bh = (longSide * baseFitH / baseFitW).roundToInt().coerceAtLeast(8)
        } else {
            bh = longSide; bw = (longSide * baseFitW / baseFitH).roundToInt().coerceAtLeast(8)
        }
        val bitmaps = arrayOfNulls<android.graphics.Bitmap>(2)
        var index = 0
        var pausedCaptures = 0
        while (true) {
            // mid-seek the surface may have no picture yet: keep showing the last good one
            if (glowBuffering && frame != null) break
            var bmp = bitmaps[index]
            if (bmp == null || bmp.width != bw || bmp.height != bh) {
                bmp = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888)
                bitmaps[index] = bmp
            }
            val target = bmp!!
            val ok = suspendCancellableCoroutine<Boolean> { cont ->
                state.controller.captureGlassSample(target) { r ->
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
        if (img != null && dispW >= 4f && dispH >= 4f && img.width >= 4 && img.height >= 4) {
            val bw = img.width
            val bh = img.height
            val uTop = ((visTop - picTop) / dispH).coerceIn(0f, 0.98f)
            val uBottom = ((visBottom - picTop) / dispH).coerceIn(uTop + 0.02f, 1f)
            val syVis = (uTop * bh).roundToInt().coerceIn(0, bh - 2)
            val shVis = ((uBottom - uTop) * bh).roundToInt().coerceIn(2, bh - syVis)

            val uLeft = ((visLeft - picLeft) / dispW).coerceIn(0f, 0.98f)
            val uRight = ((visRight - picLeft) / dispW).coerceIn(uLeft + 0.02f, 1f)
            val sxVis = (uLeft * bw).roundToInt().coerceIn(0, bw - 2)
            val swVis = ((uRight - uLeft) * bw).roundToInt().coerceIn(2, bw - sxVis)

            val leftW = visLeft
            val rightW = cw - visRight
            val midW = visRight - visLeft
            val topH = visTop
            val bottomH = ch - visBottom

            for (bar in 0..3) {
                val isSide = bar < 2
                val first = (bar == 0 || bar == 2)
                val x: Float
                val y: Float
                val w: Float
                val h: Float
                when (bar) {
                    0 -> { x = 0f; y = 0f; w = leftW; h = ch }
                    1 -> { x = visRight; y = 0f; w = rightW; h = ch }
                    2 -> { x = visLeft; y = 0f; w = midW; h = topH }
                    else -> { x = visLeft; y = visBottom; w = midW; h = bottomH }
                }
                if (w < 1.5f || h < 1.5f) continue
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
                    if (isSide) {
                        val sw = (w / dispW * bw).roundToInt().coerceIn(2, bw / 2)
                        val sx = if (first) 0 else bw - sw
                        withTransform({ scale(-1f, 1f, pivot = Offset(size.width / 2f, size.height / 2f)) }) {
                            drawImage(
                                image = img,
                                srcOffset = IntOffset(sx, syVis),
                                srcSize = IntSize(sw, shVis),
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
                        val sh = (h / dispH * bh).roundToInt().coerceIn(2, bh / 2)
                        val sy = if (first) 0 else bh - sh
                        withTransform({ scale(1f, -1f, pivot = Offset(size.width / 2f, size.height / 2f)) }) {
                            drawImage(
                                image = img,
                                srcOffset = IntOffset(sxVis, sy),
                                srcSize = IntSize(swVis, sh),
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
