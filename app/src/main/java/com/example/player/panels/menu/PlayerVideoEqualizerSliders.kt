package com.example.ui.components

/**
 * Video EQ backward-compat wrapper and chunky vertical/horizontal EQ slider widgets.
 * Feature: Video & Audio Equalizer Sliders. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.isAppInDarkTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentMid
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import com.example.player.VideoFilterPreset
import com.example.player.ManualVideoAdjustments
import kotlin.math.roundToInt
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Backward compatibility wrapper for VideoEqSelectionPanel
 */
@Composable
fun VideoEqSelectionPanel(
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    contrast: Float,
    onContrastChange: (Float) -> Unit,
    saturation: Float,
    onSaturationChange: (Float) -> Unit,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onDismissRequest: () -> Unit
) {
    VideoSettingSelectionPanel(
        selectedPreset = VideoFilterPreset.NONE,
        onSelectPreset = {},
        manualAdjustments = ManualVideoAdjustments(
            brightness = ((brightness - 0.5f) * 200f).roundToInt(),
            contrast = ((contrast - 1.0f) * 100f).roundToInt(),
            saturation = ((saturation - 1.0f) * 100f).roundToInt()
        ),
        onManualAdjustmentsChange = { manual ->
            onBrightnessChange((manual.brightness / 200f) + 0.5f)
            onContrastChange((manual.contrast / 100f) + 1.0f)
            onSaturationChange((manual.saturation / 100f) + 1.0f)
        },
        isLandscape = isLandscape,
        glassBlurTransparency = glassBlurTransparency,
        onOpenManualAdjustments = {},
        onDismissRequest = onDismissRequest
    )
}

/**
 * 6B. CHUNKY VERTICAL EQUALIZER SLIDER
 * Chunky pill-track vertical slider matching the high-contrast aesthetic with 0 dB center reference crossbar and thumb dot.
 */
@Composable
fun VerticalEqChunkySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = -12f..12f,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 140.dp,
    trackWidth: androidx.compose.ui.unit.Dp = 10.dp,
    centerNotchWidth: androidx.compose.ui.unit.Dp = 24.dp,
    centerNotchHeight: androidx.compose.ui.unit.Dp = 2.5.dp,
    isLowGlassOpacity: Boolean = false
) {
    val trackWidthPx = with(LocalDensity.current) { trackWidth.toPx() }
    val centerNotchWidthPx = with(LocalDensity.current) { centerNotchWidth.toPx() }
    val centerNotchHeightPx = with(LocalDensity.current) { centerNotchHeight.toPx() }
    val thumbW = with(LocalDensity.current) { 22.dp.toPx() }
    val thumbH = with(LocalDensity.current) { 11.dp.toPx() }
    val thumbPadPx = with(LocalDensity.current) { 8.dp.toPx() }

    val liquid = LocalLiquidGlass.current
    val glassDark = isAppInDarkTheme()
    val laneBgColor = if (liquid) (if (glassDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.24f))
        else if (isLowGlassOpacity) Color.White.copy(alpha = 0.05f) else Neutral.F1F5F9.copy(alpha = 0.65f)
    val laneBorderColor = if (liquid) (if (glassDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.55f))
        else if (isLowGlassOpacity) Color.White.copy(alpha = 0.10f) else Neutral.CBD5E1.copy(alpha = 0.6f)
    val baseTrackColor = if (liquid) (if (glassDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.48f))
        else if (isLowGlassOpacity) Neutral.D334155 else Neutral.CBD5E1
    val activeTrackColor = AccentSkyBlue
    val activeGlassBrush = Brush.verticalGradient(listOf(AccentSkyBlue.copy(alpha = 0.92f), AccentMid.copy(alpha = 0.92f)))
    val tickColor = if (glassDark || isLowGlassOpacity) Color.White.copy(alpha = 0.22f) else Neutral.S64748B.copy(alpha = 0.30f)
    val centerNotchColor = if (liquid) (if (glassDark) Color.White.copy(alpha = 0.78f) else Color(0xCC334155))
        else if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B

    val gestureModifier = if (enabled) {
        Modifier
            .pointerInput(valueRange) {
                fun updateFromY(y: Float, totalHeight: Float) {
                    val usableHeight = (totalHeight - 2 * thumbPadPx).coerceAtLeast(1f)
                    val clampedY = y.coerceIn(thumbPadPx.coerceAtMost(totalHeight / 2f), (totalHeight - thumbPadPx).coerceAtLeast(totalHeight / 2f))
                    val fraction = 1f - ((clampedY - thumbPadPx) / usableHeight)
                    val rangeSpan = valueRange.endInclusive - valueRange.start
                    val rawVal = valueRange.start + fraction * rangeSpan
                    val snappedVal = ((rawVal * 2).roundToInt() / 2f).coerceIn(valueRange)
                    onValueChange(snappedVal)
                }

                kotlinx.coroutines.coroutineScope {
                    launch {
                        detectTapGestures { offset ->
                            updateFromY(offset.y, size.height.toFloat())
                        }
                    }
                    launch {
                        detectVerticalDragGestures { change, _ ->
                            change.consume()
                            updateFromY(change.position.y, size.height.toFloat())
                        }
                    }
                }
            }
    } else {
        Modifier
    }

    BoxWithConstraints(
        modifier = modifier
            .width(46.dp)
            .height(height)
            .alpha(if (enabled) 1f else 0.4f)
            .then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        val totalHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
        val halfTrackPx = trackWidthPx / 2f
        val usableHeightPx = (totalHeightPx - 2 * thumbPadPx).coerceAtLeast(1f)
        val rangeSpan = valueRange.endInclusive - valueRange.start
        val fraction = ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
        val thumbY = totalHeightPx - thumbPadPx - (fraction * usableHeightPx)
        val zeroFraction = ((0f - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
        val zeroY = totalHeightPx - thumbPadPx - (zeroFraction * usableHeightPx)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val laneW = 34.dp.toPx()
            val laneR = 14.dp.toPx()

            // 0. Subtle frosted lane container
            drawRoundRect(
                color = laneBgColor,
                topLeft = Offset(centerX - laneW / 2f, 0f),
                size = Size(laneW, totalHeightPx),
                cornerRadius = CornerRadius(laneR, laneR)
            )
            drawRoundRect(
                color = laneBorderColor,
                topLeft = Offset(centerX - laneW / 2f, 0f),
                size = Size(laneW, totalHeightPx),
                cornerRadius = CornerRadius(laneR, laneR),
                style = Stroke(width = 0.8.dp.toPx())
            )

            // 0.5. Subtle dB scale tick marks along the sides
            val tickW = 4.dp.toPx()
            val tickH = 1.4.dp.toPx()
            for (step in listOf(0.0f, 0.25f, 0.75f, 1.0f)) {
                val ty = totalHeightPx - thumbPadPx - (step * usableHeightPx)
                drawRoundRect(
                    color = tickColor,
                    topLeft = Offset(centerX - halfTrackPx - tickW - 3.dp.toPx(), ty - tickH / 2f),
                    size = Size(tickW, tickH),
                    cornerRadius = CornerRadius(tickH / 2f, tickH / 2f)
                )
                drawRoundRect(
                    color = tickColor,
                    topLeft = Offset(centerX + halfTrackPx + 3.dp.toPx(), ty - tickH / 2f),
                    size = Size(tickW, tickH),
                    cornerRadius = CornerRadius(tickH / 2f, tickH / 2f)
                )
            }

            // 1. Inner vertical capsule rail
            val railTop = thumbPadPx - halfTrackPx
            val railHeight = (totalHeightPx - 2 * railTop).coerceAtLeast(trackWidthPx)
            drawRoundRect(
                color = baseTrackColor,
                topLeft = Offset(centerX - halfTrackPx, railTop),
                size = Size(trackWidthPx, railHeight),
                cornerRadius = CornerRadius(halfTrackPx, halfTrackPx)
            )

            // 2. Active gradient highlight between 0 dB and current thumb
            if (abs(thumbY - zeroY) > 1.5f) {
                val topActiveY = kotlin.math.min(thumbY, zeroY)
                val activeHeight = abs(thumbY - zeroY)
                drawRoundRect(
                    color = AccentSkyBlue.copy(alpha = 0.22f),
                    topLeft = Offset(centerX - halfTrackPx - 2.dp.toPx(), topActiveY),
                    size = Size(trackWidthPx + 4.dp.toPx(), activeHeight),
                    cornerRadius = CornerRadius(halfTrackPx + 2.dp.toPx(), halfTrackPx + 2.dp.toPx())
                )
                if (liquid) {
                    drawRoundRect(
                        brush = activeGlassBrush,
                        topLeft = Offset(centerX - halfTrackPx, topActiveY),
                        size = Size(trackWidthPx, activeHeight),
                        cornerRadius = CornerRadius(halfTrackPx, halfTrackPx)
                    )
                } else {
                    drawRoundRect(
                        color = activeTrackColor,
                        topLeft = Offset(centerX - halfTrackPx, topActiveY),
                        size = Size(trackWidthPx, activeHeight),
                        cornerRadius = CornerRadius(halfTrackPx, halfTrackPx)
                    )
                }
            }

            // 3. Center 0 dB reference crossbar
            drawRoundRect(
                color = centerNotchColor,
                topLeft = Offset(centerX - centerNotchWidthPx / 2f, zeroY - centerNotchHeightPx / 2f),
                size = Size(centerNotchWidthPx, centerNotchHeightPx),
                cornerRadius = CornerRadius(centerNotchHeightPx / 2f, centerNotchHeightPx / 2f)
            )

            // 4. Luminous Liquid Glass pill thumb
            val cy = thumbY.coerceIn(thumbPadPx, (totalHeightPx - thumbPadPx).coerceAtLeast(thumbPadPx))
            val thumbLeft = centerX - thumbW / 2f
            val thumbTop = cy - thumbH / 2f
            val thumbR = thumbH / 2f
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.18f),
                topLeft = Offset(thumbLeft, thumbTop + 1.5.dp.toPx()),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbR, thumbR)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.96f),
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbR, thumbR)
            )
            drawRoundRect(
                color = if (abs(value) > 0.05f) AccentSkyBlue.copy(alpha = 0.85f) else tickColor,
                topLeft = Offset(thumbLeft + 0.7.dp.toPx(), thumbTop + 0.7.dp.toPx()),
                size = Size(thumbW - 1.4.dp.toPx(), thumbH - 1.4.dp.toPx()),
                cornerRadius = CornerRadius(thumbR, thumbR),
                style = Stroke(width = 1.dp.toPx())
            )
            val gripW = 10.dp.toPx()
            val gripH = 2.2.dp.toPx()
            drawRoundRect(
                color = if (abs(value) > 0.05f) AccentSkyBlue else Neutral.S64748B,
                topLeft = Offset(centerX - gripW / 2f, cy - gripH / 2f),
                size = Size(gripW, gripH),
                cornerRadius = CornerRadius(gripH / 2f, gripH / 2f)
            )
        }
    }
}

/**
 * 6C. CHUNKY HORIZONTAL VOLUME BOOST SLIDER
 * Chunky pill slider with start indicator notch bar and thumb dot indicator.
 */
@Composable
fun HorizontalBoostChunkySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..10f,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    isLowGlassOpacity: Boolean = false
) {
    val trackHeightPx = with(LocalDensity.current) { 14.dp.toPx() }
    val startNotchWidthPx = with(LocalDensity.current) { 3.5.dp.toPx() }
    val startNotchHeightPx = with(LocalDensity.current) { 24.dp.toPx() }
    val thumbDotRadiusPx = with(LocalDensity.current) { 3.2.dp.toPx() }
    val spacingPx = with(LocalDensity.current) { 6.dp.toPx() }

    val liquid = LocalLiquidGlass.current
    val glassDark = isAppInDarkTheme()
    val baseTrackColor = if (liquid) (if (glassDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.42f))
        else if (isLowGlassOpacity) Neutral.D334155 else Neutral.CBD5E1
    val activeTrackColor = if (isLowGlassOpacity) Neutral.S64748B else Neutral.S94A3B8
    val activeGlassBrush = Brush.horizontalGradient(listOf(AccentSkyBlue.copy(alpha = 0.85f), com.example.ui.theme.AccentMid.copy(alpha = 0.85f)))
    val glassRimColor = if (glassDark) Color.White.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.95f)
    val glassEdgeColor = if (glassDark) Color.Black.copy(alpha = 0.25f) else Color(0x240F172A)
    val startNotchColor = if (liquid) (if (glassDark) Color.White.copy(alpha = 0.85f) else Color(0xCC334155))
        else if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B
    val thumbDotColor = if (isLowGlassOpacity) Neutral.F1F5F9 else Neutral.S475569

    val gestureModifier = if (enabled) {
        Modifier
            .pointerInput(valueRange) {
                fun updateFromX(x: Float, totalWidth: Float) {
                    val trackStartX = startNotchWidthPx + spacingPx
                    val trackEndX = totalWidth
                    val usableWidth = (trackEndX - trackStartX).coerceAtLeast(1f)
                    val clampedX = x.coerceIn(trackStartX, trackEndX.coerceAtLeast(trackStartX))
                    val fraction = (clampedX - trackStartX) / usableWidth
                    val rangeSpan = valueRange.endInclusive - valueRange.start
                    val rawVal = valueRange.start + fraction * rangeSpan
                    val snappedVal = rawVal.roundToInt().toFloat().coerceIn(valueRange)
                    onValueChange(snappedVal)
                }

                // Combined tap + drag detection in one pointerInput block (see
                // VerticalEqChunkySlider above for why this matters for touch
                // reliability).
                kotlinx.coroutines.coroutineScope {
                    launch {
                        detectTapGestures { offset ->
                            updateFromX(offset.x, size.width.toFloat())
                        }
                    }
                    launch {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            updateFromX(change.position.x, size.width.toFloat())
                        }
                    }
                }
            }
    } else {
        Modifier
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        val totalWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val centerY = with(LocalDensity.current) { maxHeight.toPx() / 2f }
        val trackStartX = startNotchWidthPx + spacingPx
        val trackEndX = totalWidthPx
        val usableWidthPx = (trackEndX - trackStartX).coerceAtLeast(1f)
        val rangeSpan = valueRange.endInclusive - valueRange.start
        val fraction = ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
        val thumbX = trackStartX + (fraction * usableWidthPx)

        Canvas(modifier = Modifier.fillMaxSize()) {
            // 1. Start vertical reference notch bar
            drawRoundRect(
                color = startNotchColor,
                topLeft = Offset(0f, centerY - startNotchHeightPx / 2f),
                size = androidx.compose.ui.geometry.Size(startNotchWidthPx, startNotchHeightPx),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(startNotchWidthPx / 2f, startNotchWidthPx / 2f)
            )

            // 2. Base thick horizontal capsule track
            drawRoundRect(
                color = baseTrackColor,
                topLeft = Offset(trackStartX, centerY - trackHeightPx / 2f),
                size = androidx.compose.ui.geometry.Size(usableWidthPx, trackHeightPx),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)
            )
            if (liquid) {
                val edgePx = 0.8.dp.toPx()
                drawRoundRect(
                    color = glassEdgeColor,
                    topLeft = Offset(trackStartX, centerY - trackHeightPx / 2f),
                    size = androidx.compose.ui.geometry.Size(usableWidthPx, trackHeightPx),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = edgePx)
                )
                drawRoundRect(
                    color = glassRimColor,
                    topLeft = Offset(trackStartX + edgePx, centerY - trackHeightPx / 2f + edgePx),
                    size = androidx.compose.ui.geometry.Size(usableWidthPx - 2 * edgePx, trackHeightPx - 2 * edgePx),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeightPx / 2f - edgePx, trackHeightPx / 2f - edgePx),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
                )
            }

            // 3. Active highlight
            if (fraction > 0.01f) {
                val activeWidth = (thumbX - trackStartX).coerceAtLeast(trackHeightPx)
                drawRoundRect(
                    color = AccentSkyBlue.copy(alpha = 0.22f),
                    topLeft = Offset(trackStartX, centerY - trackHeightPx / 2f - 2.dp.toPx()),
                    size = Size(activeWidth, trackHeightPx + 4.dp.toPx()),
                    cornerRadius = CornerRadius(trackHeightPx / 2f + 2.dp.toPx(), trackHeightPx / 2f + 2.dp.toPx())
                )
                if (liquid) {
                    drawRoundRect(
                        brush = activeGlassBrush,
                        topLeft = Offset(trackStartX, centerY - trackHeightPx / 2f),
                        size = Size(activeWidth, trackHeightPx),
                        cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)
                    )
                } else drawRoundRect(
                    color = activeTrackColor,
                    topLeft = Offset(trackStartX, centerY - trackHeightPx / 2f),
                    size = Size(activeWidth, trackHeightPx),
                    cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)
                )
            }

            // 4. Luminous Liquid Glass pill thumb
            val pillW = 11.dp.toPx()
            val pillH = 22.dp.toPx()
            val pillR = pillW / 2f
            val clampedX = thumbX.coerceIn(
                (trackStartX + pillW / 2f).coerceAtMost((trackStartX + trackEndX) / 2f),
                (trackEndX - pillW / 2f).coerceAtLeast((trackStartX + trackEndX) / 2f)
            )
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.18f),
                topLeft = Offset(clampedX - pillW / 2f, centerY - pillH / 2f + 1.5.dp.toPx()),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillR, pillR)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.96f),
                topLeft = Offset(clampedX - pillW / 2f, centerY - pillH / 2f),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillR, pillR)
            )
            drawRoundRect(
                color = if (fraction > 0.01f) AccentSkyBlue.copy(alpha = 0.85f) else startNotchColor.copy(alpha = 0.55f),
                topLeft = Offset(clampedX - pillW / 2f + 0.7.dp.toPx(), centerY - pillH / 2f + 0.7.dp.toPx()),
                size = Size(pillW - 1.4.dp.toPx(), pillH - 1.4.dp.toPx()),
                cornerRadius = CornerRadius(pillR, pillR),
                style = Stroke(width = 1.dp.toPx())
            )
            val gripW = 2.2.dp.toPx()
            val gripH = 10.dp.toPx()
            drawRoundRect(
                color = if (fraction > 0.01f) AccentSkyBlue else Neutral.S64748B,
                topLeft = Offset(clampedX - gripW / 2f, centerY - gripH / 2f),
                size = Size(gripW, gripH),
                cornerRadius = CornerRadius(gripW / 2f, gripW / 2f)
            )
        }
    }
}

@Composable
internal fun ChunkyEqBandColumn(
    freqLabel: String,
    gain: Float,
    onGainChange: (Float) -> Unit,
    enabled: Boolean = true,
    isLowGlassOpacity: Boolean = false,
    sliderHeight: androidx.compose.ui.unit.Dp = 140.dp
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.alpha(if (enabled) 1f else 0.45f)
    ) {
        // Gain value badge on top (e.g. 0, +4, -2)
        val gainText = if (gain > 0f) "+${if (gain % 1f == 0f) gain.toInt().toString() else "%.1f".format(java.util.Locale.US, gain)}"
        else if (gain < 0f) "${if (gain % 1f == 0f) gain.toInt().toString() else "%.1f".format(java.util.Locale.US, gain)}"
        else "0"
        val isBoostedOrCut = abs(gain) > 0.05f

        Box(
            modifier = Modifier
                .background(
                    color = if (isBoostedOrCut) AccentSkyBlue.copy(alpha = 0.18f) else Color.Transparent,
                    shape = RoundedCornerShape(50)
                )
                .border(
                    width = if (isBoostedOrCut) 0.8.dp else 0.dp,
                    color = if (isBoostedOrCut) AccentSkyBlue.copy(alpha = 0.45f) else Color.Transparent,
                    shape = RoundedCornerShape(50)
                )
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = gainText,
                color = if (isBoostedOrCut) AccentSkyBlue else if (isLowGlassOpacity) Neutral.F8FAFC else Neutral.D1E293B,
                fontSize = 11.5.sp,
                fontWeight = if (isBoostedOrCut) FontWeight.Bold else FontWeight.Medium
            )
        }

        // Chunky Vertical Slider
        VerticalEqChunkySlider(
            value = gain,
            onValueChange = onGainChange,
            valueRange = -12f..12f,
            enabled = enabled,
            height = sliderHeight,
            isLowGlassOpacity = isLowGlassOpacity
        )

        // Frequency label at bottom
        Text(
            text = freqLabel,
            color = if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Preset chip shape: Material 3 = segmented row (first chip round on the start side, last chip round on the end side,
 * the chips in between squarish, like the other grouped sections); Original UI = plain pills.
 */
@Composable
internal fun presetChipShape(index: Int, count: Int): androidx.compose.ui.graphics.Shape {
    val expressive = LocalMaterial3Expressive.current
    return remember(index, count, expressive) {
        if (!expressive || count <= 1) RoundedCornerShape(50)
        else when (index) {
            0 -> RoundedCornerShape(
                topStart = androidx.compose.foundation.shape.CornerSize(50), bottomStart = androidx.compose.foundation.shape.CornerSize(50),
                topEnd = androidx.compose.foundation.shape.CornerSize(8.dp), bottomEnd = androidx.compose.foundation.shape.CornerSize(8.dp)
            )
            count - 1 -> RoundedCornerShape(
                topStart = androidx.compose.foundation.shape.CornerSize(8.dp), bottomStart = androidx.compose.foundation.shape.CornerSize(8.dp),
                topEnd = androidx.compose.foundation.shape.CornerSize(50), bottomEnd = androidx.compose.foundation.shape.CornerSize(50)
            )
            else -> RoundedCornerShape(8.dp)
        }
    }
}
