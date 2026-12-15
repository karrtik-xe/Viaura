package com.example.ui.screens

import com.example.ui.components.StyledIcon
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.LocalLiquidGlassControls
import com.example.ui.components.LiquidGlassVerticalBar
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import com.example.ui.theme.AccentSkyBlue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.util.AppHaptics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

/**
 * Liquid Glass themed brightness and volume vertical HUD pill indicators.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal fun themedHudFillColors(): List<Color> {
    val colors = com.example.ui.theme.AccentGradientColors
    if (colors.size >= 3) return colors.reversed()
    val top = com.example.ui.theme.AccentPink
    val bottom = AccentSkyBlue
    val middle = if (top == Color(0xFFEC4899) && bottom == Color(0xFF38BDF8)) {
        Color(0xFFA855F7)
    } else {
        androidx.compose.ui.graphics.lerp(top, bottom, 0.5f)
    }
    return listOf(top, middle, bottom)
}

/**
 * Vertical Gesture Indicator for Brightness (Left Side of Screen).
 * Squarish rounded-corner card with responsive dynamic thick/thin animated progress bar.
 */
@Composable
fun PlayerBrightnessPillHud(
    brightnessValue: Float,
    onBrightnessDelta: (Float) -> Unit,
    onInteraction: () -> Unit,
    isAdjusting: Boolean = false,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var isDirectDragging by remember { mutableStateOf(false) }
    val isActive = isAdjusting || isDirectDragging

    // -25% .. 100%: below 0% the screen is dimmed further than the hardware minimum (see the dim layer).
    val percent = (brightnessValue * 100).roundToInt().coerceIn(-25, 100)
    // At 0% and below the bar is completely empty: no fill and no dot at all.
    val fillFraction = brightnessValue.coerceIn(0f, 1.0f)

    val sunIcon = when {
        brightnessValue < 0.25f -> Icons.Filled.BrightnessLow
        brightnessValue < 0.70f -> Icons.Filled.BrightnessMedium
        else -> Icons.Filled.WbSunny
    }

    val trans = LocalGlassBlurTransparency.current
    val transFactor = (trans / 100f).coerceIn(0.08f, 1.0f)
    // Liquid Glass ON: the same glass fill / border as every other player control (was a fixed dark #131722 card)
    val liquidHud = LocalLiquidGlass.current && !LocalPlayerSettings.current.hidePlayerButtonsBackground
    val cardBg = if (liquidHud) getEffectiveGlassBg()
        else if (transFactor >= 0.99f) Color(0xFF131722) else Color(0xFF131722).copy(alpha = transFactor)
    val cardBorder = if (liquidHud) getEffectiveGlassBorder()
        else Color.White.copy(alpha = (transFactor * 0.22f).coerceIn(0.08f, 0.35f))
    val hudTextColor = if (liquidHud) GlassIconTint else Color.White
    val hudShape = RoundedCornerShape(18.dp)

    // Responsive dynamic thickness animation for middle bar
    val trackWidth by animateDpAsState(
        targetValue = if (isActive) 22.dp else 16.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "BrightnessTrackWidth"
    )
    val trackCorner by animateDpAsState(
        targetValue = if (isActive) 11.dp else 8.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "BrightnessTrackCorner"
    )

    Box(
        modifier = modifier
            .width(52.dp)
            .height(188.dp)
            .playerGlassSurface(cardBg, cardBorder, hudShape)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = {
                        isDirectDragging = true
                        AppHaptics.performGestureStart(view, haptic)
                        onInteraction()
                    },
                    onDragEnd = {
                        isDirectDragging = false
                    },
                    onDragCancel = {
                        isDirectDragging = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount / 150f
                        onBrightnessDelta(delta)
                        AppHaptics.performTick(view, haptic)
                        onInteraction()
                    }
                )
            }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Percentage Label at top
            Text(
                text = "$percent%",
                color = hudTextColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.2.sp
            )

            // Liquid Glass sliders ON: glass bar with gradient fill and glass pill; otherwise the original bar
            if (LocalLiquidGlassControls.current) {
                LiquidGlassVerticalBar(
                    fraction = fillFraction,
                    trackWidth = trackWidth,
                    modifier = Modifier.width(34.dp).height(110.dp),
                    pressed = if (isActive) 1f else 0f
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(trackWidth)
                        .height(110.dp)
                        .clip(RoundedCornerShape(trackCorner))
                        .background(Color(0x55000000)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    // Filled Track with 3-stop gradient that follows the selected App Theme
                    if (fillFraction > 0.001f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(fillFraction)
                                .clip(RoundedCornerShape(topStart = trackCorner, topEnd = trackCorner))
                                .background(
                                    Brush.verticalGradient(
                                        colors = themedHudFillColors()
                                    )
                                )
                        )
                    }
                }
            }

            // Dynamic Brightness Icon at bottom
            StyledIcon(
                                imageVector = sunIcon,
                contentDescription = "Brightness",
                tint = AccentSkyBlue,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Vertical Gesture Indicator for Volume (Right Side of Screen).
 * Squarish rounded-corner card with responsive dynamic thick/thin animated progress bar.
 */
@Composable
fun PlayerVolumePillHud(
    volumePercent: Float,
    volumeBoostCap: Int = 200,
    onVolumeDelta: (Float) -> Unit,
    onInteraction: () -> Unit,
    isAdjusting: Boolean = false,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var isDirectDragging by remember { mutableStateOf(false) }
    val isActive = isAdjusting || isDirectDragging

    val percent = (volumePercent * 100).roundToInt().coerceAtLeast(0)
    val isBoosted = volumePercent > 1.0f
    val maxBoostRatio = (volumeBoostCap / 100f).coerceIn(1.0f, 2.0f)
    val fillFraction = (volumePercent / maxBoostRatio).coerceIn(0f, 1.0f)

    val speakerIcon = when {
        volumePercent <= 0.001f -> Icons.AutoMirrored.Filled.VolumeOff
        volumePercent <= 0.45f -> Icons.AutoMirrored.Filled.VolumeDown
        else -> Icons.AutoMirrored.Filled.VolumeUp
    }

    val trans = LocalGlassBlurTransparency.current
    val transFactor = (trans / 100f).coerceIn(0.08f, 1.0f)
    val liquidHud = LocalLiquidGlass.current && !LocalPlayerSettings.current.hidePlayerButtonsBackground
    val cardBg = if (liquidHud) getEffectiveGlassBg()
        else if (transFactor >= 0.99f) Color(0xFF131722) else Color(0xFF131722).copy(alpha = transFactor)
    val cardBorder = if (isBoosted) {
        Color(0x88F43F5E)
    } else {
        if (liquidHud) getEffectiveGlassBorder() else Color.White.copy(alpha = (transFactor * 0.22f).coerceIn(0.08f, 0.35f))
    }
    val hudShape = RoundedCornerShape(18.dp)

    val iconTint = when {
        volumePercent <= 0.001f -> Color(0xFF94A3B8)
        isBoosted -> Color(0xFFF43F5E)
        else -> AccentSkyBlue
    }

    val trackBg = if (isBoosted) Color(0x444C1D95) else Color(0x55000000)

    val fillGradient = if (isBoosted) {
        listOf(
            Color(0xFFFDA4AF), // rose boost top
            Color(0xFFF43F5E), // coral rose
            Color(0xFFBE123C)  // deep energetic rose
        )
    } else {
        themedHudFillColors()
    }

    // Responsive dynamic thickness animation for middle bar
    val trackWidth by animateDpAsState(
        targetValue = if (isActive) 22.dp else 16.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "VolumeTrackWidth"
    )
    val trackCorner by animateDpAsState(
        targetValue = if (isActive) 11.dp else 8.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "VolumeTrackCorner"
    )

    Box(
        modifier = modifier
            .width(52.dp)
            .height(188.dp)
            .playerGlassSurface(cardBg, cardBorder, hudShape)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = {
                        isDirectDragging = true
                        AppHaptics.performGestureStart(view, haptic)
                        onInteraction()
                    },
                    onDragEnd = {
                        isDirectDragging = false
                    },
                    onDragCancel = {
                        isDirectDragging = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount / 150f
                        onVolumeDelta(delta)
                        AppHaptics.performTick(view, haptic)
                        onInteraction()
                    }
                )
            }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Percentage Label at top (with rose highlight if > 100%)
            Text(
                text = "$percent%",
                color = if (isBoosted) Color(0xFFFDA4AF) else if (liquidHud) GlassIconTint else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.2.sp
            )

            // Liquid Glass sliders ON: glass bar with gradient fill and glass pill; otherwise the original bar
            if (LocalLiquidGlassControls.current) {
                LiquidGlassVerticalBar(
                    fraction = fillFraction,
                    trackWidth = trackWidth,
                    modifier = Modifier.width(34.dp).height(110.dp),
                    pressed = if (isActive) 1f else 0f
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(trackWidth)
                        .height(110.dp)
                        .clip(RoundedCornerShape(trackCorner))
                        .background(trackBg),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    // Filled Track with 3-stop System Gradient
                    if (fillFraction > 0.001f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(fillFraction)
                                .clip(RoundedCornerShape(topStart = trackCorner, topEnd = trackCorner))
                                .background(
                                    Brush.verticalGradient(
                                        colors = fillGradient
                                    )
                                )
                        )
                    }
                }
            }

            // Dynamic Volume Icon at bottom
            StyledIcon(
                                imageVector = speakerIcon,
                contentDescription = "Volume",
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

