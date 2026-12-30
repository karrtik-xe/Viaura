package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Fluid 3-layer breathing voice orb matching durrgesh-xe/Kernex's OrbCanvas animation,
 * rendered in Viaura's signature Sky Blue -> Violet -> Pink gradient.
 * Used inside both the AI Call Mini Player thumbnail slot and the in-chat call strip.
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun ViauraGradientOrb(
    micLevel: Float,
    voiceLevel: Float,
    connecting: Boolean = false,
    dimmed: Boolean = false,
    modifier: Modifier = Modifier
) {
    val micA by animateFloatAsState(micLevel, tween(160), label = "orb_mic")
    val outA by animateFloatAsState(voiceLevel, tween(160), label = "orb_out")
    val dim by animateFloatAsState(if (dimmed) 0.50f else 1f, tween(300), label = "orb_dim")
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1_000_000_000f }
    }

    val violet = Color(0xFFA855F7)
    val deep = Color(0xFF3B2172)
    val core = violet
    val glint = AccentSkyBlue

    Canvas(modifier.graphicsLayer { alpha = dim }) {
        val c = center
        val half = size.minDimension / 2f
        val base = half * 0.62f
        val energy = max(outA, micA * 0.8f).coerceIn(0f, 1f)
        val r = base * (1f + 0.025f * sin(time * 1.4f)) * (1f + 0.14f * outA + 0.09f * micA)
        val haloRadius = (r * 1.55f).coerceAtMost(half * 0.98f)

        // Soft halo contained strictly inside canvas bounds
        drawCircle(
            Brush.radialGradient(
                0.0f to core.copy(alpha = 0.28f + 0.20f * energy),
                0.55f to AccentPink.copy(alpha = 0.14f + 0.10f * energy),
                1.0f to Color.Transparent,
                center = c,
                radius = haloRadius
            ),
            radius = haloRadius,
            center = c
        )

        // Expanding sonar ripples when talking or connecting
        val ripple = max(micA * 0.8f, if (connecting) 0.35f else outA * 0.55f)
        if (ripple > 0.04f) {
            for (i in 0 until 2) {
                val p = ((time * (if (connecting) 0.45f else 0.65f)) + i / 2f) % 1f
                val rr = (r * (1.02f + p * 0.38f)).coerceAtMost(half * 0.96f)
                val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                drawCircle(
                    glint.copy(alpha = fade * 0.36f * ripple),
                    radius = rr,
                    center = c,
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
        }

        // Three smooth fluid-breathing gradient layers
        val speed = 0.75f + 0.95f * energy
        for (layer in 0 until 3) {
            val lr = r * (1f - layer * 0.10f)
            val amp = 0.022f + 0.048f * energy + layer * 0.008f
            val path = orbBlobPath(c, lr, time * speed * (0.65f + layer * 0.22f), amp, layer * 2.1f)
            val shift = Offset(cos(time * 0.58f + layer * 2f) * lr * 0.07f, sin(time * 0.72f + layer) * lr * 0.07f)
            val colors = when (layer) {
                0 -> listOf(AccentSkyBlue, core, deep)
                1 -> listOf(AccentPink, core, AccentSkyBlue)
                else -> listOf(Color(0xFFBAE6FD), AccentSkyBlue, AccentPink)
            }
            drawPath(
                path,
                Brush.radialGradient(colors, center = c + shift - Offset(lr * 0.18f, lr * 0.22f), radius = lr * 1.45f),
                alpha = 0.52f + 0.16f * layer
            )
        }

        // Glass rim + specular highlight
        drawCircle(
            Brush.linearGradient(listOf(AccentSkyBlue, violet, AccentPink)),
            radius = r * 0.98f,
            center = c,
            alpha = 0.45f + 0.25f * energy,
            style = Stroke(width = 1.0.dp.toPx())
        )
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.36f), Color.Transparent),
                center = c - Offset(r * 0.26f, r * 0.30f),
                radius = r * 0.48f
            ),
            radius = r * 0.48f,
            center = c - Offset(r * 0.26f, r * 0.30f)
        )
        if (connecting) drawOrbSpinner(c, r * 1.15f, time, AccentSkyBlue)
    }
}

private fun orbBlobPath(c: Offset, r: Float, t: Float, amp: Float, seed: Float): Path {
    val n = 64
    val pts = Array(n) { k ->
        val a = (2 * PI * k / n).toFloat()
        val wobble = 0.55f * sin(3 * a + t * 1.3f + seed) + 0.30f * sin(5 * a - t * 1.7f + seed * 2f) + 0.35f * sin(2 * a + t * 0.7f - seed)
        val rr = r * (1f + amp * wobble)
        Offset(c.x + rr * cos(a), c.y + rr * sin(a))
    }
    val path = Path()
    val mid = { a: Offset, b: Offset -> Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f) }
    path.moveTo(mid(pts[n - 1], pts[0]).x, mid(pts[n - 1], pts[0]).y)
    for (k in 0 until n) {
        val p = pts[k]
        val m = mid(p, pts[(k + 1) % n])
        path.quadraticTo(p.x, p.y, m.x, m.y)
    }
    path.close()
    return path
}

private fun DrawScope.drawOrbSpinner(c: Offset, r: Float, t: Float, color: Color) {
    drawArc(
        color = color.copy(alpha = 0.85f),
        startAngle = (t * 260f) % 360f,
        sweepAngle = 72f,
        useCenter = false,
        topLeft = c - Offset(r, r),
        size = Size(r * 2, r * 2),
        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
    )
}
