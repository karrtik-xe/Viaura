package com.example.ui.components

/**
 * Interactive seekbar preview track and seekbar style selection card.
 * Feature: Player Seekbar Style. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlueStrong
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.state.SeekbarStyle
import kotlin.math.sin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Renders high-fidelity interactive seekbar visual previews matching all 5 styles.
 */
@Composable
fun SeekbarPreviewTrack(
    style: SeekbarStyle,
    progressFraction: Float = 0.48f,
    activeColor: Color = AccentSkyBlueStrong,
    inactiveColor: Color = Color(0xFFBAE6FD),
    thumbColor: Color = AccentSkyBlueStrong,
    onDarkBackdrop: Boolean = false,
    modifier: Modifier = Modifier
) {
    val liquid = LocalLiquidGlassControls.current
    val gradientColors = com.example.ui.theme.AccentGradientColors
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val centerY = h / 2f
        val activeW = (w * progressFraction).coerceIn(0f, w)

        if (liquid) {
            // Liquid Glass Sliders ON: same glass seekbar the player / audio player draw for this style
            drawLiquidGlassSeekbar(style, progressFraction, onDarkBackdrop)
            return@Canvas
        }
        // Wavy / Thick / Slim: no thumb, theme gradient line that is slightly see-through
        val gradientBrush = Brush.horizontalGradient(colors = gradientColors, startX = 0f, endX = w.coerceAtLeast(1f))

        when (style) {
            SeekbarStyle.NORMAL -> {
                val trackThickness = 3.dp.toPx()
                // Inactive track line
                drawLine(
                    color = inactiveColor,
                    start = Offset(0f, centerY),
                    end = Offset(w, centerY),
                    strokeWidth = trackThickness
                )
                // Active track line
                if (activeW > 0) {
                    drawLine(
                        color = activeColor,
                        start = Offset(0f, centerY),
                        end = Offset(activeW, centerY),
                        strokeWidth = trackThickness
                    )
                }
                // Thumb circle
                val thumbRadius = 6.5.dp.toPx()
                drawCircle(
                    color = thumbColor,
                    radius = thumbRadius,
                    center = Offset(activeW.coerceIn(thumbRadius.coerceAtMost(w / 2f), (w - thumbRadius).coerceAtLeast(w / 2f)), centerY)
                )
            }
            SeekbarStyle.STANDARD -> {
                val barHeight = 6.dp.toPx()
                val corner = CornerRadius(barHeight / 2f, barHeight / 2f)
                val topY = centerY - barHeight / 2f

                // Inactive rounded track
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(0f, topY),
                    size = Size(w, barHeight),
                    cornerRadius = corner
                )
                // Active rounded track
                if (activeW > 0) {
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(0f, topY),
                        size = Size(activeW, barHeight),
                        cornerRadius = corner
                    )
                }
                // Vertical dividing pin
                val pinW = 3.dp.toPx()
                val pinH = 15.dp.toPx()
                val pinX = (activeW - pinW / 2f).coerceIn(0f, (w - pinW).coerceAtLeast(0f))
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(pinX, centerY - pinH / 2f),
                    size = Size(pinW, pinH),
                    cornerRadius = CornerRadius(pinW / 2f, pinW / 2f)
                )
            }
            SeekbarStyle.WAVY -> {
                // Inactive straight line
                val inactiveHeight = 4.dp.toPx()
                val topY = centerY - inactiveHeight / 2f
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(activeW, topY),
                    size = Size((w - activeW).coerceAtLeast(0f), inactiveHeight),
                    cornerRadius = CornerRadius(inactiveHeight / 2f, inactiveHeight / 2f)
                )

                // Active wavy sine line with dental teeth oscillating back and forth with progress
                if (activeW > 0) {
                    val wavePath = Path()
                    val waveLength = 26.dp.toPx()
                    val waveAmplitude = 4.dp.toPx()
                    // Dental wave teeth move back and forth directly in sync with progress
                    val wavePhaseShift = progressFraction * (4f * Math.PI.toFloat())
                    wavePath.moveTo(0f, centerY)
                    var x = 0f
                    val step = 1.5.dp.toPx()
                    while (x <= activeW) {
                        val angle = (x / waveLength) * (2f * Math.PI.toFloat()) - wavePhaseShift
                        val y = centerY + sin(angle) * waveAmplitude
                        wavePath.lineTo(x, y)
                        x += step
                    }
                    wavePath.lineTo(activeW, centerY)
                    drawPath(
                        path = wavePath,
                        brush = gradientBrush,
                        alpha = 0.72f,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            SeekbarStyle.THICK -> {
                val barHeight = 13.dp.toPx()
                val corner = CornerRadius(barHeight / 2f, barHeight / 2f)
                val topY = centerY - barHeight / 2f

                // Inactive thick pill
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(0f, topY),
                    size = Size(w, barHeight),
                    cornerRadius = corner
                )
                // Active thick pill
                if (activeW > 0) {
                    drawRoundRect(
                        brush = gradientBrush,
                        topLeft = Offset(0f, topY),
                        size = Size(activeW, barHeight),
                        cornerRadius = corner,
                        alpha = 0.72f
                    )
                }
            }
            SeekbarStyle.SLIM -> {
                val barHeight = 7.dp.toPx()
                val corner = CornerRadius(barHeight / 2f, barHeight / 2f)
                val topY = centerY - barHeight / 2f

                // Inactive rounded pill
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(0f, topY),
                    size = Size(w, barHeight),
                    cornerRadius = corner
                )
                // Active rounded pill
                if (activeW > 0) {
                    drawRoundRect(
                        brush = gradientBrush,
                        topLeft = Offset(0f, topY),
                        size = Size(activeW, barHeight),
                        cornerRadius = corner,
                        alpha = 0.72f
                    )
                }
            }
            SeekbarStyle.MATERIAL -> Unit // Liquid Glass only: drawn by drawLiquidGlassSeekbar above
        }
    }
}

/**
 * Reusable Card containing all 5 Seekbar Style selections with previews and radio buttons.
 */
@Composable
fun SeekbarStyleSelectionCard(
    currentStyle: SeekbarStyle,
    onSelectStyle: (SeekbarStyle) -> Unit,
    isDark: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cardBg = if (isDark) Neutral.D1E293B.copy(alpha = 0.85f) else sheetWhite(Neutral.F1F5F9)
    val cardBorder = if (isDark) AccentSkyBlue.copy(alpha = 0.20f) else Neutral.E2E8F0
    val dividerColor = if (isDark) Color(0x26FFFFFF) else Neutral.E2E8F0
    val textPrimary = if (isDark) Neutral.F8FAFC else Neutral.D0F172A
    val textSecondary = if (isDark) Neutral.S94A3B8 else Neutral.S64748B

    // Continuous smooth back-and-forth seeking animation simulating active playback
    val infiniteTransition = rememberInfiniteTransition(label = "SeekbarPreviewProgressTransition")
    val animatedProgress by infiniteTransition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "SeekbarPreviewProgress"
    )

    // The Material (liquid glass thumb) style only exists while Liquid Glass sliders are on
    val styleList = SeekbarStyle.entries.filter { it != SeekbarStyle.MATERIAL || LocalLiquidGlassControls.current }

    if (!com.example.ui.components.LocalMaterial3Expressive.current) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                styleList.forEachIndexed { index, style ->
                    val isSelected = currentStyle == style
                    val isFirst = index == 0
                    val isLast = index == styleList.size - 1

                    val itemCornerShape = when {
                        isFirst && isLast -> RoundedCornerShape(16.dp)
                        isFirst -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                        isLast -> RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
                        else -> RoundedCornerShape(0.dp)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(itemCornerShape)
                            .clickable { onSelectStyle(style) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 16.dp)
                        ) {
                            Text(
                                text = style.displayName,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isSelected) ActiveHighlightColor else textPrimary
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            SeekbarPreviewTrack(
                                style = style,
                                progressFraction = animatedProgress,
                                activeColor = if (isSelected) ActiveHighlightColor else AccentSkyBlueStrong,
                                inactiveColor = if (isDark) Neutral.D334155 else Color(0xFFBAE6FD),
                                thumbColor = if (isSelected) ActiveHighlightColor else AccentSkyBlueStrong,
                                onDarkBackdrop = isDark,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(22.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (isSelected) 2.2.dp else 1.8.dp,
                                    color = if (isSelected) ActiveHighlightColor else textSecondary.copy(alpha = 0.6f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(ActiveHighlightColor)
                                )
                            }
                        }
                    }

                    if (index < styleList.size - 1) {
                        HorizontalDivider(
                            color = dividerColor,
                            thickness = 1.dp,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing())
    ) {
        styleList.forEachIndexed { index, style ->
            val isSelected = currentStyle == style
            val itemCornerShape = rememberSegmentShape(
                position = segmentPositionFor(index, styleList.size),
                outer = 24.dp,
                inner = 6.dp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassOr(
                        enabled = LocalLiquidGlass.current,
                        shape = itemCornerShape,
                        fallbackBg = if (isSelected) {
                            if (isDark) AccentSkyBlue.copy(alpha = 0.16f) else AccentContainerLight
                        } else cardBg,
                        fallbackBorder = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) ActiveHighlightColor else cardBorder
                        ),
                        borderColor = if (isSelected) ActiveHighlightColor else cardBorder,
                        isDark = isDark
                    )
                    .clickable { onSelectStyle(style) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Style Label & Visual Seekbar Preview
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp)
                ) {
                    Text(
                        text = style.displayName,
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) ActiveHighlightColor else textPrimary
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Visual Preview Track animating back and forth
                    SeekbarPreviewTrack(
                        style = style,
                        progressFraction = animatedProgress,
                        activeColor = if (isSelected) ActiveHighlightColor else AccentSkyBlueStrong,
                        inactiveColor = if (isDark) Neutral.D334155 else Color(0xFFBAE6FD),
                        thumbColor = if (isSelected) ActiveHighlightColor else AccentSkyBlueStrong,
                        onDarkBackdrop = isDark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                    )
                }

                // Right: Custom Radio Button Indicator matching user's design
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (isSelected) 2.2.dp else 1.8.dp,
                            color = if (isSelected) ActiveHighlightColor else textSecondary.copy(alpha = 0.6f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(AccentGradient)
                        )
                    }
                }
            }
        }
    }
}
