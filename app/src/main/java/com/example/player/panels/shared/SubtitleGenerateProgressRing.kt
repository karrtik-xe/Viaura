package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AccentSkyBlue

/**
 * Generate-subtitle waveform icon wrapped in a circular spinning progress ring,
 * shown both on the active generated subtitle row and around the top-bar Generate icon.
 * Owned by SubtitleSelectionPanel.kt & PlayerTrackAndChapterItems.kt. See brain/categories/subtitles.md.
 */
@Composable
internal fun SubtitleGenerateProgressRing(percent: Int, onCancel: (() -> Unit)? = null) {
    val progress by animateFloatAsState(
        targetValue = percent.coerceIn(0, 100) / 100f,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "generateRing"
    )
    val transition = rememberInfiniteTransition(label = "generateRingSpin")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "genSpin"
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(text = "$percent%", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlue)
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .then(if (onCancel != null) Modifier.clickable { onCancel() } else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(32.dp)) {
                val w = 2.4.dp.toPx()
                val arc = Size(size.width - w, size.height - w)
                val at = Offset(w / 2, w / 2)
                val round = Stroke(w, cap = StrokeCap.Round)
                drawArc(AccentSkyBlue.copy(alpha = 0.18f), 0f, 360f, false, at, arc, style = round)
                if (progress > 0f) {
                    drawArc(AccentSkyBlue, -90f, 360f * progress, false, at, arc, style = round)
                }
                drawArc(AccentSkyBlue.copy(alpha = 0.65f), spin - 90f, 44f, false, at, arc, style = round)
            }
            StyledIcon(
                drawableRes = R.drawable.viaura_generate_subtitle,
                contentDescription = "Generating $percent percent",
                tint = AccentSkyBlue,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
internal fun SubtitleGenerateTopIconWithRing(
    isGenerating: Boolean,
    percent: Int,
    enabled: Boolean,
    size: Dp = 32.dp,
    iconSize: Dp = 20.dp
) {
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        if (isGenerating) {
            val progress by animateFloatAsState(
                targetValue = percent.coerceIn(0, 100) / 100f,
                animationSpec = tween(550, easing = FastOutSlowInEasing),
                label = "generateTopRing"
            )
            val transition = rememberInfiniteTransition(label = "generateTopRingSpin")
            val spin by transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
                label = "genTopSpin"
            )
            Canvas(modifier = Modifier.size(size)) {
                val w = 2.2.dp.toPx()
                val arc = Size(this.size.width - w, this.size.height - w)
                val at = Offset(w / 2, w / 2)
                val round = Stroke(w, cap = StrokeCap.Round)
                drawArc(AccentSkyBlue.copy(alpha = 0.22f), 0f, 360f, false, at, arc, style = round)
                if (progress > 0f) {
                    drawArc(AccentSkyBlue, -90f, 360f * progress, false, at, arc, style = round)
                }
                drawArc(AccentSkyBlue.copy(alpha = 0.85f), spin - 90f, 48f, false, at, arc, style = round)
            }
        }
        StyledIcon(
            drawableRes = R.drawable.viaura_generate_subtitle,
            contentDescription = if (isGenerating) "Generating subtitles $percent%" else "Generate subtitles",
            tint = when {
                isGenerating -> AccentSkyBlue
                enabled -> NormalItemColor
                else -> NormalItemColor.copy(alpha = 0.45f)
            },
            modifier = Modifier.size(iconSize)
        )
    }
}
