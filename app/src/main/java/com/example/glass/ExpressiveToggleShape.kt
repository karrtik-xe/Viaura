package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentSkyBlue

/**
 * Shape of a round player control button.
 * - Original UI style: always a [CircleShape] (unchanged).
 * - Material 3 UI style: a circle while OFF, smoothly morphs into a rounded square (squircle) while [active].
 * [size] is the button's outer size so the OFF state is an exact circle.
 */
@Composable
fun rememberExpressiveToggleShape(active: Boolean, size: Dp, activeCorner: Dp = 14.dp): Shape {
    val expressive = LocalMaterial3Expressive.current
    val corner by animateDpAsState(
        targetValue = if (expressive && active) activeCorner else size / 2,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "expressiveToggleCorner"
    )
    return if (expressive) RoundedCornerShape(corner) else CircleShape
}

/** Soft accent tint behind an ON control; only drawn in Material 3 UI style, no-op in Original. */
@Composable
fun Modifier.expressiveToggleFill(active: Boolean, shape: Shape): Modifier {
    if (!LocalMaterial3Expressive.current) return this
    val alpha by animateFloatAsState(
        targetValue = if (active) 0.22f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "expressiveToggleFill"
    )
    return this.background(AccentSkyBlue.copy(alpha = alpha), shape)
}
