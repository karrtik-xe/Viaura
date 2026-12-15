package com.example.background

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/* The newer backdrops. Every one of them is built to use the WHOLE screen (top to bottom, edge to edge),
 * never just one corner or band. Same rules as the older ones: pure functions of time, theme colours. */

/** Seven layers of swell stacked from the top of the screen to the bottom, each with a soft fill and a bright crest. */
internal fun DrawScope.drawWaves(t: Float, tilt: Offset, p: BackdropPalette, path: Path) {
  val w = size.width
  val h = size.height
  val layers = 7
  for (layer in 0 until layers) {
    val f = layer / (layers - 1f)
    val baseY = h * (0.08f + 0.86f * f) + tilt.y * 12.dp.toPx() * (0.4f + f)
    val amp = h * (0.016f + 0.022f * f)
    val speed = (0.30f + 0.10f * layer) * (if (layer % 2 == 0) 1f else -1f)
    val shift = tilt.x * 16.dp.toPx() * (0.4f + f)
    path.rewind()
    val steps = 30
    for (s in 0..steps) {
      val u = s.toFloat() / steps
      val x = w * (-0.1f + 1.2f * u) + shift
      val y = baseY + sin(u * TAU * (1.0f + 0.3f * layer) + t * speed + layer * 1.9f) * amp +
        sin(u * TAU * 2.4f - t * speed * 0.6f + layer) * amp * 0.38f
      if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    val color = p.accent(layer)
    drawPath(path, color.copy(alpha = 0.40f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
    val bandBottom = baseY + h * 0.17f
    path.lineTo(w * 1.2f, bandBottom)
    path.lineTo(-w * 0.2f, bandBottom)
    path.close()
    drawPath(
      path,
      Brush.verticalGradient(
        listOf(color.copy(alpha = 0.20f), Color.Transparent),
        startY = baseY - amp,
        endY = bandBottom,
      ),
    )
  }
}

/** A starry sky over the whole screen with shooting stars crossing it from every side, each with a glowing head and a long tail. */
internal fun DrawScope.drawMeteors(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val starColor = lerp(p.ink, p.primary, 0.25f)
  val g1 = Offset(w * 0.2f, h * 0.25f)
  val g2 = Offset(w * 0.85f, h * 0.75f)
  drawCircle(Brush.radialGradient(listOf(p.primary.copy(alpha = 0.14f), Color.Transparent), center = g1, radius = w * 0.9f), radius = w * 0.9f, center = g1)
  drawCircle(Brush.radialGradient(listOf(p.secondary.copy(alpha = 0.12f), Color.Transparent), center = g2, radius = w * 0.9f), radius = w * 0.9f, center = g2)
  for (i in 0 until backdropCount(80, minimum = 44, maximum = 110)) {
    val depth = (i % 3 + 1) / 3f
    val tw = 0.35f + 0.65f * wave01(t * (0.5f + 0.9f * hash01(i, 3)) + i * 2.3f)
    val c = Offset(
      w * hash01(i, 1) + tilt.x * 14.dp.toPx() * depth,
      h * hash01(i, 2) + tilt.y * 14.dp.toPx() * depth,
    )
    drawCircle(starColor.copy(alpha = (0.16f + 0.44f * depth) * tw), radius = (0.5f + 0.9f * depth).dp.toPx(), center = c)
  }
  val dx = -0.55f
  val dy = 0.835f
  val reach = hypot(w, h) * 0.55f
  for (i in 0 until 9) {
    val period = 3.5f + 4f * hash01(i, 11)
    val cyc = t / period + hash01(i, 12)
    val slot = floor(cyc).toInt()
    val u = fract(cyc) / 0.34f
    if (u < 0f || u > 1f) continue
    val seed = i + slot * 7
    val sx = w * (0.15f + 1.00f * hash01(seed, 13))
    val sy = h * (-0.06f + 0.70f * hash01(seed, 14))
    val head = Offset(sx + dx * reach * u, sy + dy * reach * u)
    val tailLen = (110f + 110f * hash01(seed, 15)).dp.toPx()
    val tail = Offset(head.x - dx * tailLen, head.y - dy * tailLen)
    val a = smoothstep(0f, 0.15f, u) * smoothstep(1f, 0.7f, u)
    val color = p.accent(i)
    drawLine(
      brush = Brush.linearGradient(listOf(Color.Transparent, color.copy(alpha = 0.60f * a)), start = tail, end = head),
      start = tail,
      end = head,
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round,
    )
    drawCircle(p.ink.copy(alpha = 0.80f * a), radius = 1.8.dp.toPx(), center = head)
    drawCircle(color.copy(alpha = 0.20f * a), radius = 7.dp.toPx(), center = head)
  }
}

/** Warm sparks rising through the whole screen over a soft ember glow that washes up from the bottom edge. */
internal fun DrawScope.drawEmbers(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val hot = lerp(Color(0xFFFFB04A), p.secondary, 0.15f)
  val cool = lerp(Color(0xFFFF6A3D), p.secondary, 0.25f)
  drawRect(Brush.verticalGradient(listOf(Color.Transparent, cool.copy(alpha = 0.10f), cool.copy(alpha = 0.22f)), startY = 0f, endY = h))
  val floorCenter = Offset(w * 0.5f + tilt.x * 20.dp.toPx(), h * 1.02f)
  drawCircle(
    Brush.radialGradient(listOf(hot.copy(alpha = 0.20f), Color.Transparent), center = floorCenter, radius = w * 1.0f),
    radius = w * 1.0f,
    center = floorCenter,
  )
  for (i in 0 until backdropCount(70, minimum = 38, maximum = 96)) {
    val depth = 0.4f + 0.6f * hash01(i, 1)
    val u = fract(hash01(i, 2) + t * (0.030f + 0.05f * depth))
    val x = w * hash01(i, 3) + sin(u * TAU * 2f + i) * 20.dp.toPx() * depth + tilt.x * 18.dp.toPx() * depth
    val y = h * (1.05f - 1.13f * u) + tilt.y * 10.dp.toPx() * depth
    val flicker = 0.7f + 0.3f * sin(t * (3f + 4f * hash01(i, 4)) + i)
    val a = smoothstep(0f, 0.06f, u) * smoothstep(1f, 0.55f, u) * flicker
    val r = (1.0f + 1.9f * depth * (1f - 0.6f * u)).dp.toPx()
    val c = Offset(x, y)
    drawCircle(lerp(hot, cool, u).copy(alpha = 0.90f * a), radius = r, center = c)
    drawCircle(cool.copy(alpha = 0.17f * a), radius = r * 4.4f, center = c)
  }
  for (i in 0 until 26) {
    val c = Offset(w * hash01(i, 41) + tilt.x * 8.dp.toPx(), h * hash01(i, 42) + tilt.y * 8.dp.toPx())
    val tw = wave01(t * (0.6f + hash01(i, 43)) + i * 1.7f)
    drawCircle(hot.copy(alpha = 0.08f + 0.22f * tw), radius = 0.9.dp.toPx(), center = c)
  }
}

private fun Path.hex(cx: Float, cy: Float, r: Float) {
  rewind()
  for (k in 0 until 6) {
    val a = k * TAU / 6f
    val x = cx + r * cos(a)
    val y = cy + r * sin(a)
    if (k == 0) moveTo(x, y) else lineTo(x, y)
  }
  close()
}

/** A honeycomb covering the screen; three ripples travelling from different spots light up the cells as they pass. */
internal fun DrawScope.drawHexagons(t: Float, tilt: Offset, p: BackdropPalette, path: Path) {
  val w = size.width
  val h = size.height
  val r = 26.dp.toPx()
  val dx = 1.5f * r
  val dy = 1.7320508f * r
  val cols = (w / dx).toInt() + 3
  val rows = (h / dy).toInt() + 3
  val norm = min(w, h)
  val sx = floatArrayOf(w * 0.15f, w * 0.85f, w * 0.30f)
  val sy = floatArrayOf(h * 0.15f, h * 0.50f, h * 0.88f)
  for (c in -1 until cols) {
    for (row in -1 until rows) {
      val cx = c * dx + tilt.x * 10.dp.toPx()
      val cy = row * dy + (if ((c and 1) == 1) dy / 2f else 0f) + tilt.y * 10.dp.toPx()
      var glow = 0f
      for (s in 0 until 3) {
        val d = hypot(cx - sx[s], cy - sy[s]) / norm
        glow = max(glow, smoothstep(0.62f, 1f, wave01(d * 6f - t * 1.0f + s * 2.1f)))
      }
      val color = lerp(p.primary, p.secondary, (cy / h).coerceIn(0f, 1f))
      path.hex(cx, cy, r * 0.92f)
      if (glow > 0.02f) drawPath(path, color.copy(alpha = 0.10f * glow))
      drawPath(path, color.copy(alpha = 0.06f + 0.26f * glow), style = Stroke(width = 1.dp.toPx()))
    }
  }
}

/**
 * A daytime sky: a tinted wash over the whole screen, a warm sun glow and three bands of solid, flat clouds drifting at
 * different speeds from the top of the screen to the bottom. Clouds are white over the wash on light themes (so they stand
 * out on a white page) and soft light shapes on dark themes.
 */
internal fun DrawScope.drawClouds(t: Float, tilt: Offset, p: BackdropPalette, path: Path) {
  val w = size.width
  val h = size.height
  val dark = p.isDark
  drawRect(
    Brush.verticalGradient(
      listOf(
        p.primary.copy(alpha = if (dark) 0.18f else 0.34f),
        p.secondary.copy(alpha = if (dark) 0.06f else 0.14f),
      ),
    ),
  )
  val sun = Offset(w * 0.82f + tilt.x * 10.dp.toPx(), h * 0.10f + tilt.y * 8.dp.toPx())
  drawCircle(
    Brush.radialGradient(listOf(Color(0xFFFFE08A).copy(alpha = if (dark) 0.12f else 0.50f), Color.Transparent), center = sun, radius = w * 0.75f),
    radius = w * 0.75f,
    center = sun,
  )
  val count = 10
  for (i in 0 until count) {
    val band = i % 3
    val depth = (band + 1) / 3f
    val cy = h * ((i + 0.5f + (hash01(i, 3) - 0.5f) * 0.5f) / count) + tilt.y * 14.dp.toPx() * depth
    val f = fract(hash01(i, 2) + t * (0.004f + 0.009f * depth))
    val cx = w * (f * 1.8f - 0.4f) + tilt.x * 24.dp.toPx() * depth
    val s = (20f + 26f * depth).dp.toPx()
    val edge = smoothstep(0f, 0.10f, f) * smoothstep(1f, 0.90f, f)
    path.rewind()
    path.addRoundRect(RoundRect(Rect(cx - 2.2f * s, cy, cx + 2.2f * s, cy + 0.9f * s), CornerRadius(0.45f * s, 0.45f * s)))
    path.addOval(Rect(Offset(cx - 1.35f * s, cy - 0.75f * s), Size(1.5f * s, 1.5f * s)))
    path.addOval(Rect(Offset(cx - 0.25f * s, cy - 1.20f * s), Size(1.9f * s, 1.9f * s)))
    path.addOval(Rect(Offset(cx + 0.75f * s, cy - 0.55f * s), Size(1.35f * s, 1.35f * s)))
    val color = if (dark) p.ink.copy(alpha = (0.07f + 0.08f * depth) * edge) else Color.White.copy(alpha = (0.42f + 0.32f * depth) * edge)
    drawPath(path, color)
  }
}

private val LeafShape: Path by lazy {
  Path().apply {
    moveTo(0f, -1f)
    cubicTo(0.95f, -0.45f, 0.70f, 0.60f, 0f, 1f)
    cubicTo(-0.70f, 0.60f, -0.95f, -0.45f, 0f, -1f)
    close()
  }
}

private val LeafColors = arrayOf(Color(0xFFE07B39), Color(0xFFC8553D), Color(0xFFE9B44C), Color(0xFFA9692B))

/** Autumn leaves swaying down the whole screen over a faint warm haze. */
internal fun DrawScope.drawLeaves(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(Color(0xFFE9B44C).copy(alpha = 0.07f), Color(0xFFC8553D).copy(alpha = 0.10f))))
  for (i in 0 until backdropCount(30, minimum = 18, maximum = 42)) {
    val depth = 0.45f + 0.55f * hash01(i, 6)
    val u = fract(hash01(i, 1) + t * (0.018f + 0.024f * hash01(i, 2)))
    val x = w * (hash01(i, 3) * 1.1f - 0.05f) + sin(u * TAU * 2.2f + i) * 34.dp.toPx() * depth + tilt.x * 24.dp.toPx() * depth
    val y = h * (u * 1.14f - 0.07f) + tilt.y * 14.dp.toPx() * depth
    val spin = sin(t * 0.7f + i) * 50f + t * 18f * (if (i % 2 == 0) 1f else -1f) + hash01(i, 5) * 360f
    val flip = cos(t * (0.7f + 0.5f * hash01(i, 7)) + i)
    val s = (7f + 7f * depth).dp.toPx()
    val a = 0.78f * smoothstep(0f, 0.06f, u) * smoothstep(1f, 0.94f, u)
    val color = lerp(LeafColors[i % LeafColors.size], p.secondary, 0.08f)
    translate(left = x, top = y) {
      rotate(spin, pivot = Offset.Zero) {
        scale(scaleX = (0.35f + 0.65f * abs(flip)) * s, scaleY = s, pivot = Offset.Zero) {
          drawPath(LeafShape, color.copy(alpha = a))
          drawLine(p.ink.copy(alpha = a * 0.22f), Offset(0f, -0.9f), Offset(0f, 1f), strokeWidth = 0.7.dp.toPx() / s)
        }
      }
    }
  }
}

/** A face-on spiral galaxy whose three arms sweep across the whole screen, turning faster near the bright core. */
internal fun DrawScope.drawGalaxy(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val center = Offset(w * 0.5f + tilt.x * 18.dp.toPx(), h * 0.5f + tilt.y * 12.dp.toPx())
  val rx = w * 0.66f
  val ry = h * 0.62f
  val glowR = hypot(w, h) * 0.5f
  drawCircle(
    Brush.radialGradient(listOf(p.tertiary.copy(alpha = 0.30f), p.primary.copy(alpha = 0.10f), Color.Transparent), center = center, radius = glowR),
    radius = glowR,
    center = center,
  )
  for (i in 0 until backdropCount(210, minimum = 110, maximum = 280)) {
    val arm = i % 3
    val rn = sqrt(hash01(i, 1)) * 0.97f + 0.03f
    val spin = t * 0.10f / (0.35f + rn)
    val ang = arm * TAU / 3f + rn * 5.0f + spin + (hash01(i, 2) - 0.5f) * 0.6f * (0.4f + rn)
    val x = center.x + cos(ang) * rn * rx
    val y = center.y + sin(ang) * rn * ry
    val tw = 0.6f + 0.4f * sin(t * (0.5f + 0.9f * hash01(i, 3)) + i)
    val color = lerp(p.tertiary, p.primary, rn)
    val a = (0.22f + 0.50f * (1f - rn)) * tw
    drawCircle(lerp(color, p.ink, 0.35f * (1f - rn)).copy(alpha = a), radius = (0.6f + 1.1f * (1f - rn) + 0.6f * hash01(i, 4)).dp.toPx(), center = Offset(x, y))
  }
  for (i in 0 until 40) {
    val c = Offset(w * hash01(i, 31), h * hash01(i, 32))
    drawCircle(p.ink.copy(alpha = 0.10f + 0.28f * wave01(t * 0.6f + i * 1.9f)), radius = 0.8.dp.toPx(), center = c)
  }
  drawCircle(p.ink.copy(alpha = 0.60f), radius = 2.4.dp.toPx(), center = center)
}


/** Twenty silky wind lines running across the full height of the screen, each with a bright pulse gliding along it. */
internal fun DrawScope.drawFlow(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val lines = 20
  val steps = 26
  for (i in 0 until lines) {
    val y0 = h * (i + 0.5f) / lines + tilt.y * 10.dp.toPx()
    val color = p.accent(i)
    val speed = 0.05f + 0.07f * hash01(i, 1)
    val head = fract(t * speed + hash01(i, 2))
    val dir = if (i % 2 == 0) 1f else -1f
    var px = 0f
    var py = 0f
    for (s in 0..steps) {
      val u = s.toFloat() / steps
      val x = w * (-0.05f + 1.1f * u) + tilt.x * 10.dp.toPx()
      val y = y0 + sin(u * TAU * 1.2f + t * 0.5f * dir + i * 0.7f) * h * 0.030f +
        sin(u * TAU * 2.7f - t * 0.7f + i) * h * 0.011f
      if (s > 0) {
        val d = abs(fract(u - head + 0.5f) - 0.5f)
        val g = smoothstep(0.20f, 0f, d)
        drawLine(color.copy(alpha = 0.08f + 0.40f * g), Offset(px, py), Offset(x, y), strokeWidth = (1f + 1.4f * g).dp.toPx(), cap = StrokeCap.Round)
      }
      px = x
      py = y
    }
  }
}


/** Glowing sky lanterns drifting up through the whole screen, swaying and flickering as they climb. */
internal fun DrawScope.drawLanterns(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val warm = Color(0xFFFF9A3C)
  val flame = Color(0xFFFFE08A)
  drawRect(Brush.verticalGradient(listOf(Color.Transparent, warm.copy(alpha = 0.07f))))
  for (i in 0 until backdropCount(16, minimum = 10, maximum = 22)) {
    val depth = 0.5f + 0.5f * hash01(i, 6)
    val u = fract(hash01(i, 2) + t * (0.016f + 0.020f * depth))
    val y = h * (1.12f - 1.30f * u) + tilt.y * 10.dp.toPx() * depth
    val x = w * (0.05f + 0.90f * hash01(i, 1)) + sin(u * TAU * 1.5f + i) * 18.dp.toPx() * depth + tilt.x * 20.dp.toPx() * depth
    val s = (9f + 10f * depth).dp.toPx()
    val a = smoothstep(0f, 0.08f, u) * smoothstep(1f, 0.90f, u)
    val flick = 0.85f + 0.15f * sin(t * (4f + 3f * hash01(i, 4)) + i)
    val c = Offset(x, y)
    drawCircle(
      Brush.radialGradient(listOf(warm.copy(alpha = 0.32f * a * flick), Color.Transparent), center = c, radius = s * 3.2f),
      radius = s * 3.2f,
      center = c,
    )
    drawRoundRect(
      color = warm.copy(alpha = 0.85f * a),
      topLeft = Offset(x - s * 0.55f, y - s * 0.70f),
      size = Size(s * 1.10f, s * 1.40f),
      cornerRadius = CornerRadius(s * 0.35f, s * 0.35f),
    )
    drawRoundRect(
      color = p.ink.copy(alpha = 0.20f * a),
      topLeft = Offset(x - s * 0.40f, y - s * 0.78f),
      size = Size(s * 0.80f, s * 0.14f),
      cornerRadius = CornerRadius(s * 0.07f, s * 0.07f),
    )
    drawCircle(flame.copy(alpha = 0.90f * a * flick), radius = s * 0.26f, center = Offset(x, y + s * 0.15f))
  }
}

private val ConfettiExtra = arrayOf(Color(0xFFFFC857), Color(0xFF4ADE80), Color(0xFFF472B6))

