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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AccentSkyBlue

/**
 * Translate icon wrapped in a circular progress ring, shown at the end of a subtitle row
 * while AI translation runs. Owned by PlayerTrackAndChapterItems.kt. See brain/categories.
 */
@Composable
internal fun SubtitleTranslateProgressRing(percent: Int, onCancel: (() -> Unit)? = null) {
    val progress by animateFloatAsState(
        targetValue = percent.coerceIn(0, 100) / 100f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "translateRing"
    )
    val transition = rememberInfiniteTransition(label = "translateRingSpin")
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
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
                drawArc(AccentSkyBlue, -90f, 360f * progress, false, at, arc, style = round)
                // a soft travelling glint so the ring is alive even between two batches
                if (progress < 1f) drawArc(AccentSkyBlue.copy(alpha = 0.45f), spin - 90f, 28f, false, at, arc, style = round)
            }
            StyledIcon(
                drawableRes = R.drawable.viaura_aitranslate,
                contentDescription = "Translating $percent percent",
                tint = AccentSkyBlue,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
