package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private fun <T> toggleSpring() = spring<T>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)

/**
 * Shape of a round player control button.
 * - Original UI style: always a [CircleShape] (unchanged).
 * - Material 3 UI style: a circle (or pill when the box is wider than [size]) while OFF, smoothly morphs into a
 *   rounded square (squircle) while [active]. [size] is the button's height so the OFF state is exactly round.
 */
@Composable
fun rememberExpressiveToggleShape(active: Boolean, size: Dp, activeCorner: Dp = 14.dp): Shape {
    val expressive = LocalMaterial3Expressive.current
    val corner by animateDpAsState(
        targetValue = if (expressive && active) activeCorner else size / 2,
        animationSpec = toggleSpring(),
        label = "expressiveToggleCorner"
    )
    return if (expressive) RoundedCornerShape(corner) else CircleShape
}

/**
 * Shape of one segment of a connected button group (Material 3 UI style only).
 * OFF: big rounded outer ends, small inner corners. ON: the segment morphs into a rounded square.
 */
@Composable
fun rememberExpressiveSegmentShape(
    active: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    outer: Dp = 26.dp,
    inner: Dp = 6.dp,
    activeCorner: Dp = 16.dp
): Shape {
    val start by animateDpAsState(
        targetValue = if (active) activeCorner else if (isFirst) outer else inner,
        animationSpec = toggleSpring(),
        label = "segmentStartCorner"
    )
    val end by animateDpAsState(
        targetValue = if (active) activeCorner else if (isLast) outer else inner,
        animationSpec = toggleSpring(),
        label = "segmentEndCorner"
    )
    return RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
}
