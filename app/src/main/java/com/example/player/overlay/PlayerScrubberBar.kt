package com.example.ui.screens

import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.LocalLiquidGlassControls
import com.example.ui.components.drawLiquidGlassSeekbarTrack
import com.example.ui.components.drawLiquidGlassSeekbarThumb
import com.example.ui.components.liquidSeekTrackHeightDp
import com.example.ui.components.liquidGlassBorder
import com.example.ui.components.liquidGlassSheenBrush
import androidx.compose.runtime.rememberCoroutineScope
import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.player.ChapterSkipMarker
import androidx.compose.foundation.focusable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import com.example.ui.components.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.util.AppHaptics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Interactive seekbar with live preview thumbnails, buffered range, chapter ticks, A-B markers, and style presets.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

@Composable
fun PlayerScrubberBar(
    currentPositionMs: Long,
    durationMs: Long,
    seekbarStyle: com.example.ui.state.SeekbarStyle,
    bufferedPositionMs: Long = 0L,
    isLiveStream: Boolean = false,
    liveSeekStartMs: Long = 0L,
    liveSeekEndMs: Long = 0L,
    showBufferedRange: Boolean = true,
    thumbFastPreview: Boolean = false,
    previewVideoUri: android.net.Uri? = null,
    previewVideoPath: String? = null,
    loopPointA: Long?,
    loopPointB: Long?,
    chapters: List<com.example.player.PlayerVideoChapter> = emptyList(),
    skipMarkers: List<com.example.player.ChapterSkipMarker> = emptyList(),
    onSeekTo: (Long) -> Unit,
    notifyInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Seek-bar math: normal video = whole duration; live TV with a DVR window = that window; live TV without = no seeking.
    val liveWindowMs = liveSeekEndMs - liveSeekStartMs
    val liveSeekable = isLiveStream && liveWindowMs >= 3000L
    val barDurationMs = if (isLiveStream) (if (liveSeekable) liveWindowMs else 0L) else durationMs
    val barOffsetMs = if (liveSeekable) liveSeekStartMs else 0L
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var lastScrubberHapticSec by remember { mutableLongStateOf(-1L) }
    val liquidControls = LocalLiquidGlassControls.current
    val playbackFraction by remember(currentPositionMs, barDurationMs, barOffsetMs, isLiveStream) {
        derivedStateOf {
            if (isLiveStream && barDurationMs <= 0L) 1f
            else if (barDurationMs > 0) ((currentPositionMs - barOffsetMs).toFloat() / barDurationMs.toFloat()).coerceIn(0f, 1f)
            else 0f
        }
    }
    // "Seek Slider > Frame preview while sliding": while the finger is down only the small picture above the slider follows it; the video
    // behind is not touched and jumps to the chosen spot when the finger is lifted. Needs a local file to take the pictures from.
    val deferredSeek = thumbFastPreview && !isLiveStream && barDurationMs > 0L &&
        (previewVideoUri != null || !previewVideoPath.isNullOrBlank())
    var scrubDragging by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var holdMs by remember { mutableLongStateOf(-1L) }
    var barWidthPx by remember { mutableFloatStateOf(0f) }
    if (holdMs >= 0L && !scrubDragging) {
        LaunchedEffect(holdMs, currentPositionMs) {
            if (kotlin.math.abs(currentPositionMs - barOffsetMs - holdMs) <= 1500L) holdMs = -1L
            else {
                kotlinx.coroutines.delay(2500L)
                holdMs = -1L
            }
        }
    }
    // after the finger is lifted the thumb stays on the chosen spot until the video has arrived there (no jump back and forward)
    val scrubberProgressFraction = when {
        scrubDragging -> scrubFraction
        holdMs >= 0L && barDurationMs > 0L -> (holdMs.toFloat() / barDurationMs.toFloat()).coerceIn(0f, 1f)
        else -> playbackFraction
    }
    // liquid glass thumb: grows when touched, stretches sideways while it moves (spring = jelly feel)
    val glassThumbPress by animateFloatAsState(
        targetValue = if (scrubDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "glass_thumb_press"
    )
    val glassThumbLag by animateFloatAsState(
        targetValue = scrubberProgressFraction,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        label = "glass_thumb_lag"
    )
    val scrubTargetMs = (scrubFraction * barDurationMs).toLong()
    val baseScrubberTimeText by remember(currentPositionMs) {
        derivedStateOf { formatTimeShort(currentPositionMs) }
    }
    val currentScrubberTimeText = if (scrubDragging) formatTimeShort(scrubTargetMs + barOffsetMs) else baseScrubberTimeText
    val durationScrubberTimeText by remember(barDurationMs) {
        derivedStateOf { formatTimeShort(barDurationMs) }
    }
    val context = LocalContext.current
    val previewScope = rememberCoroutineScope()
    var previewBitmap by remember(previewVideoUri, previewVideoPath) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var previewTargetMs by remember { mutableLongStateOf(0L) }
    val previewSource = remember(previewVideoUri, previewVideoPath) { SeekPreviewFrameSource(context, previewVideoUri, previewVideoPath) }
    LaunchedEffect(thumbFastPreview, previewSource) {
        if (thumbFastPreview && !isLiveStream) previewSource.prewarm()
    }
    DisposableEffect(previewSource) { onDispose { previewSource.release() } }

    fun requestPreview(targetMs: Long) {
        if (!thumbFastPreview || barDurationMs <= 0L || isLiveStream) return
        previewTargetMs = targetMs.coerceIn(0L, barDurationMs)
        previewSource.request(previewTargetMs) { bmp -> previewBitmap = bmp }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = currentScrubberTimeText,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )

        Spacer(modifier = Modifier.width(10.dp))

        val updatedBarDurationMs by rememberUpdatedState(barDurationMs)
        val updatedBarOffsetMs by rememberUpdatedState(barOffsetMs)
        val updatedIsLiveStream by rememberUpdatedState(isLiveStream)
        val updatedDeferredSeek by rememberUpdatedState(deferredSeek)
        val updatedOnSeekTo by rememberUpdatedState(onSeekTo)
        val updatedNotifyInteraction by rememberUpdatedState(notifyInteraction)

        // Custom sleek scrubber track dynamically rendering selected SeekbarStyle
        Box(
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .onSizeChanged { barWidthPx = it.width.toFloat() },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .pointerInput(Unit) {
                        // Single unified gesture loop with immediate down.consume() so the first
                        // touch and drag on the seekbar never loses to touch-slop cancellation or
                        // restarts when duration updates.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val curDuration = updatedBarDurationMs
                            val curOffset = updatedBarOffsetMs
                            if (updatedIsLiveStream && curDuration <= 0L) return@awaitEachGesture
                            if (curDuration <= 0L) return@awaitEachGesture
                            down.consume()

                            val widthPx = size.width.toFloat().coerceAtLeast(1f)
                            val startFraction = (down.position.x / widthPx).coerceIn(0f, 1f)
                            val startTargetMs = (startFraction * curDuration).toLong()
                            scrubDragging = true
                            scrubFraction = startFraction
                            AppHaptics.performGestureStart(view, haptic)
                            updatedNotifyInteraction()
                            if (updatedDeferredSeek) {
                                previewBitmap = null
                                requestPreview(startTargetMs)
                            } else {
                                updatedOnSeekTo(startTargetMs + curOffset)
                            }

                            var lastDragSeekAt = android.os.SystemClock.uptimeMillis()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        val finalMs = (scrubFraction * curDuration).toLong()
                                        holdMs = finalMs
                                        scrubDragging = false
                                        updatedOnSeekTo(finalMs + curOffset)
                                        updatedNotifyInteraction()
                                        break
                                    }
                                    change.consume()
                                    val newFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                                    scrubFraction = newFraction
                                    val targetMs = (newFraction * curDuration).toLong()
                                    requestPreview(targetMs)
                                    val currentSec = targetMs / 1000L
                                    if (kotlin.math.abs(currentSec - lastScrubberHapticSec) >= 1L) {
                                        lastScrubberHapticSec = currentSec
                                        AppHaptics.performTick(view, haptic)
                                    }
                                    if (!updatedDeferredSeek) {
                                        val nowUptime = android.os.SystemClock.uptimeMillis()
                                        if (nowUptime - lastDragSeekAt >= 45L) {
                                            lastDragSeekAt = nowUptime
                                            updatedOnSeekTo(targetMs + curOffset)
                                        }
                                    }
                                    updatedNotifyInteraction()
                                }
                            } finally {
                                if (scrubDragging) {
                                    scrubDragging = false
                                }
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val centerY = h / 2f
                val activeW = w * scrubberProgressFraction
                val bufferedFraction = if (barDurationMs > 0L) ((bufferedPositionMs - barOffsetMs).toFloat() / barDurationMs.toFloat()).coerceIn(0f, 1f) else 0f
                val bufferedW = w * bufferedFraction

                if (showBufferedRange && bufferedW > activeW) {
                    drawRoundRect(
                        color = Color(0x55FFFFFF),
                        topLeft = Offset(activeW, centerY - 2.dp.toPx()),
                        size = Size(bufferedW - activeW, 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                }

                if (liquidControls) {
                    // Liquid Glass sliders: glass groove + gradient front part + glass thumb in the chosen Seekbar Style
                    val glassTrackH = liquidSeekTrackHeightDp(seekbarStyle).dp.toPx()
                    drawLiquidGlassSeekbarTrack(seekbarStyle, scrubberProgressFraction, true)
                    val glassWave = if (seekbarStyle == com.example.ui.state.SeekbarStyle.WAVY) {
                        // same numbers as drawLiquidGlassSeekbarTrack: amplitude 4dp, wave length 26dp, core stroke 4dp
                        ScrubberWaveSpec(4.dp.toPx(), 26.dp.toPx(), 4.dp.toPx(), activeW)
                    } else null
                    drawPlayerScrubberChapterMarkers(this, w, centerY, glassTrackH, barDurationMs, skipMarkers, glassWave)
                    drawPlayerScrubberChapterBoundaries(this, w, centerY, glassTrackH, barDurationMs, chapters, glassWave)
                    drawPlayerScrubberLoopMarkers(this, w, centerY, glassTrackH, barDurationMs, loopPointA, loopPointB)
                    drawLiquidGlassSeekbarThumb(
                        seekbarStyle, scrubberProgressFraction, true,
                        pressed = glassThumbPress,
                        stretch = kotlin.math.abs(scrubberProgressFraction - glassThumbLag) * w / 70.dp.toPx()
                    )
                } else when (if (seekbarStyle == com.example.ui.state.SeekbarStyle.MATERIAL) com.example.ui.state.SeekbarStyle.STANDARD else seekbarStyle) {
                    com.example.ui.state.SeekbarStyle.NORMAL -> {
                        // Slim line with round circle thumb
                        val trackH = 3.5.dp.toPx()
                        val corner = CornerRadius(trackH / 2f, trackH / 2f)

                        // Background track
                        drawRoundRect(
                            color = Color(0x40FFFFFF),
                            topLeft = Offset(0f, centerY - trackH / 2f),
                            size = Size(w, trackH),
                            cornerRadius = corner
                        )

                        // Chapter Skip Markers
                        drawPlayerScrubberChapterMarkers(this, w, centerY, trackH, barDurationMs, skipMarkers)

                        // Active progress
                        if (activeW > 0) {
                            drawRoundRect(
                                color = AccentSkyBlueStrong,
                                topLeft = Offset(0f, centerY - trackH / 2f),
                                size = Size(activeW, trackH),
                                cornerRadius = corner
                            )
                        }

                        // Chapter boundary markers
                        drawPlayerScrubberChapterBoundaries(this, w, centerY, trackH, barDurationMs, chapters)

                        // A-B Repeat Loop markers
                        drawPlayerScrubberLoopMarkers(this, w, centerY, trackH, barDurationMs, loopPointA, loopPointB)

                        // Circular thumb with halo
                        val thumbRadius = 6.5.dp.toPx()
                        val thumbX = activeW.coerceIn(thumbRadius.coerceAtMost(w / 2f), (w - thumbRadius).coerceAtLeast(thumbRadius.coerceAtMost(w / 2f)))
                        drawCircle(
                            color = AccentSkyBlueStrong.copy(alpha = 0.25f),
                            radius = thumbRadius + 3.dp.toPx(),
                            center = Offset(thumbX, centerY)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = thumbRadius,
                            center = Offset(thumbX, centerY)
                        )
                        drawCircle(
                            color = AccentSkyBlueStrong,
                            radius = 3.dp.toPx(),
                            center = Offset(thumbX, centerY)
                        )
                    }

                    com.example.ui.state.SeekbarStyle.STANDARD -> {
                        // Standard medium rounded track with vertical pin divider
                        val trackH = 6.dp.toPx()
                        val corner = CornerRadius(trackH / 2f, trackH / 2f)

                        // Background track
                        drawRoundRect(
                            color = Color(0x330D9488),
                            topLeft = Offset(0f, centerY - trackH / 2f),
                            size = Size(w, trackH),
                            cornerRadius = corner
                        )

                        // Chapter Skip Markers
                        drawPlayerScrubberChapterMarkers(this, w, centerY, trackH, barDurationMs, skipMarkers)

                        // Active teal progress
                        if (activeW > 0) {
                            drawRoundRect(
                                color = Color(0xFF0D9488),
                                topLeft = Offset(0f, centerY - trackH / 2f),
                                size = Size(activeW, trackH),
                                cornerRadius = corner
                            )
                        }

                        // Chapter boundary markers
                        drawPlayerScrubberChapterBoundaries(this, w, centerY, trackH, barDurationMs, chapters)

                        // A-B Repeat Loop markers
                        drawPlayerScrubberLoopMarkers(this, w, centerY, trackH, barDurationMs, loopPointA, loopPointB)

                        // Thumb indicator bar (vertical bright cyan rectangle)
                        val pinW = 4.dp.toPx()
                        val pinH = 14.dp.toPx()
                        val thumbX = (activeW - pinW / 2f).coerceIn(0f, (w - pinW).coerceAtLeast(0f))
                        drawRoundRect(
                            color = Color(0xFF2DD4BF),
                            topLeft = Offset(thumbX, centerY - pinH / 2f),
                            size = Size(pinW, pinH),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                    }

                    com.example.ui.state.SeekbarStyle.WAVY -> {
                        // Sine Wave Progress Track with vertical pin
                        val waveAmplitude = 4.dp.toPx()
                        val waveLength = 28.dp.toPx()
                        val strokeW = 3.5.dp.toPx()

                        // Inactive straight track from activeW to end
                        if (activeW < w) {
                            drawLine(
                                color = Color(0x40FFFFFF),
                                start = Offset(activeW, centerY),
                                end = Offset(w, centerY),
                                strokeWidth = strokeW,
                                cap = StrokeCap.Round
                            )
                        }

                        // Chapter Skip Markers (follow the wave)
                        val plainWave = ScrubberWaveSpec(waveAmplitude, waveLength, strokeW, activeW)
                        drawPlayerScrubberChapterMarkers(this, w, centerY, strokeW, barDurationMs, skipMarkers, plainWave)

                        // Active wavy sine wave path
                        if (activeW > 0) {
                            val wavePath = Path()
                            wavePath.moveTo(0f, centerY)
                            var currentX = 0f
                            val step = 2.dp.toPx()
                            while (currentX <= activeW) {
                                val waveY = centerY + (kotlin.math.sin((currentX / waveLength) * 2 * Math.PI) * waveAmplitude).toFloat()
                                wavePath.lineTo(currentX, waveY)
                                currentX += step
                            }
                            drawPath(
                                path = wavePath,
                                brush = Brush.horizontalGradient(
                                    colors = com.example.ui.theme.AccentGradientColors,
                                    startX = 0f,
                                    endX = w.coerceAtLeast(1f)
                                ),
                                alpha = 0.72f,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                        }

                        // Chapter boundary markers
                        drawPlayerScrubberChapterBoundaries(this, w, centerY, strokeW, barDurationMs, chapters, plainWave)

                        // A-B Repeat Loop markers
                        drawPlayerScrubberLoopMarkers(this, w, centerY, strokeW * 2f, barDurationMs, loopPointA, loopPointB)
                    }

                    com.example.ui.state.SeekbarStyle.THICK -> {
                        // Extra thick rounded pill track
                        val trackH = 12.dp.toPx()
                        val corner = CornerRadius(trackH / 2f, trackH / 2f)

                        // Background track
                        drawRoundRect(
                            color = AccentSkyBlueStrong.copy(alpha = 0.20f),
                            topLeft = Offset(0f, centerY - trackH / 2f),
                            size = Size(w, trackH),
                            cornerRadius = corner
                        )

                        // Chapter Skip Markers
                        drawPlayerScrubberChapterMarkers(this, w, centerY, trackH, barDurationMs, skipMarkers)

                        // Active progress
                        if (activeW > 0) {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = com.example.ui.theme.AccentGradientColors,
                                    startX = 0f,
                                    endX = w.coerceAtLeast(1f)
                                ),
                                topLeft = Offset(0f, centerY - trackH / 2f),
                                size = Size(activeW, trackH),
                                cornerRadius = corner,
                                alpha = 0.72f
                            )
                        }

                        // Chapter boundary markers
                        drawPlayerScrubberChapterBoundaries(this, w, centerY, trackH, barDurationMs, chapters)

                        // A-B Repeat Loop markers
                        drawPlayerScrubberLoopMarkers(this, w, centerY, trackH, barDurationMs, loopPointA, loopPointB)
                    }

                    com.example.ui.state.SeekbarStyle.SLIM -> {
                        // Minimalist continuous rounded pill
                        val trackH = 7.dp.toPx()
                        val corner = CornerRadius(trackH / 2f, trackH / 2f)

                        // Background track
                        drawRoundRect(
                            color = Color(0x30FFFFFF),
                            topLeft = Offset(0f, centerY - trackH / 2f),
                            size = Size(w, trackH),
                            cornerRadius = corner
                        )

                        // Chapter Skip Markers
                        drawPlayerScrubberChapterMarkers(this, w, centerY, trackH, barDurationMs, skipMarkers)

                        // Active progress
                        if (activeW > 0) {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = com.example.ui.theme.AccentGradientColors,
                                    startX = 0f,
                                    endX = w.coerceAtLeast(1f)
                                ),
                                topLeft = Offset(0f, centerY - trackH / 2f),
                                size = Size(activeW, trackH),
                                cornerRadius = corner,
                                alpha = 0.72f
                            )
                        }

                        // Chapter boundary markers
                        drawPlayerScrubberChapterBoundaries(this, w, centerY, trackH, barDurationMs, chapters)

                        // A-B Repeat Loop markers
                        drawPlayerScrubberLoopMarkers(this, w, centerY, trackH, barDurationMs, loopPointA, loopPointB)
                    }

                    // MATERIAL is a Liquid Glass style: without Liquid Glass it is drawn as STANDARD above
                    com.example.ui.state.SeekbarStyle.MATERIAL -> Unit
                }
            }

            // Rounded 16:9 Liquid Glass frame preview above the seekbar while sliding
            if (scrubDragging && deferredSeek) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                val boxW = 152.dp
                val boxH = 86.dp
                val boxWPx = with(density) { boxW.roundToPx() }
                val boxHPx = with(density) { boxH.roundToPx() }
                val gapPx = with(density) { 12.dp.roundToPx() }
                androidx.compose.ui.window.Popup(
                    alignment = Alignment.TopStart,
                    offset = androidx.compose.ui.unit.IntOffset(0, -(boxHPx + gapPx)),
                    properties = androidx.compose.ui.window.PopupProperties(focusable = false, clippingEnabled = false)
                ) {
                    // this popup is as wide as the slider and stays where it is; only the picture inside moves with the finger
                    Box(modifier = Modifier.width(with(density) { barWidthPx.toDp() }).height(boxH)) {
                        val x = (scrubFraction * barWidthPx - boxWPx / 2f)
                            .coerceIn(0f, (barWidthPx - boxWPx).coerceAtLeast(0f))
                            .toInt()
                        val shape = RoundedCornerShape(16.dp)
                        val isLiquid = LocalLiquidGlass.current
                        Box(
                            modifier = Modifier
                                .offset { androidx.compose.ui.unit.IntOffset(x, 0) }
                                .size(width = boxW, height = boxH)
                                .shadow(14.dp, shape)
                                .clip(shape)
                                .background(Color(0xFF0E131D).copy(alpha = if (isLiquid) 0.72f else 0.94f))
                                .then(
                                    if (isLiquid) {
                                        Modifier
                                            .background(liquidGlassSheenBrush(true), shape)
                                            .liquidGlassBorder(shape, isDark = true, base = 1.2.dp)
                                    } else {
                                        Modifier.border(1.3.dp, Color.White.copy(alpha = 0.75f), shape)
                                    }
                                )
                        ) {
                            val frame = previewBitmap
                            if (frame != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = frame.asImageBitmap(),
                                    contentDescription = "Seek preview",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isLiquid) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(liquidGlassSheenBrush(true))
                                    )
                                }
                            }
                            val pillShape = RoundedCornerShape(10.dp)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 6.dp)
                                    .clip(pillShape)
                                    .background(Color.Black.copy(alpha = if (isLiquid) 0.45f else 0.62f))
                                    .then(
                                        if (isLiquid) Modifier.border(0.8.dp, Color.White.copy(alpha = 0.35f), pillShape)
                                        else Modifier
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = formatTimeShort(scrubTargetMs + barOffsetMs),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Text(
            text = if (isLiveStream) "LIVE" else durationScrubberTimeText,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}
