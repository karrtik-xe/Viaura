package com.example.background

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/* Nine calm scenes: Misty mountains, Moonlit night, Koi pond, Drifting planets, Coral reef, Pine night aurora,
 * Sea of clouds, Shoreline and Lotus pond. They never react to touch, only to tilt (parallax) and follow the theme
 * colours. Like the click effects in ClickGlassBackdrops.kt they are written in "design pixels" of a 180 px wide card
 * and scaled by `unit = width / 180`, and they only draw translucent artwork so the page colour shows through. */

private val WarmLight = Color(0xFFFFBE78)
private val SunWarm = Color(0xFFFFE1B4)
private val SandTone = Color(0xFFD9B88F)
private val KoiTones = arrayOf(Color(0xFFFF9664), Color(0xFFFFF0E6), Color(0xFFF472B6))
private const val DEG_PER_RAD = (180.0 / PI).toFloat()

private fun DrawScope.sceneGlow(c: Offset, r: Float, color: Color, alpha: Float) {
  if (alpha <= 0.002f || r <= 0f) return
  drawCircle(
    Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)), center = c, radius = r),
    radius = r,
    center = c,
  )
}

/** Twinkling stars in the top [heightFrac] of the canvas. */
private fun DrawScope.sceneStars(t: Float, p: BackdropPalette, base: Int, alpha: Float, heightFrac: Float = 1f) {
  val w = size.width
  val h = size.height * heightFrac
  val unit = w / 180f
  for (i in 0 until backdropCount(base, minimum = 24, maximum = base * 2)) {
    val tw = 0.3f + 0.7f * wave01(t * (0.7f + hash01(i, 3)) + i * 1.7f)
    drawCircle(
      p.ink.copy(alpha = (alpha * tw * (0.3f + 0.7f * hash01(i, 5))).coerceIn(0f, 1f)),
      radius = (0.5f + 1.1f * hash01(i, 4)) * unit.coerceAtMost(1.6f),
      center = Offset(w * hash01(i, 1), h * hash01(i, 2)),
    )
  }
}

/* ---------------------------------------------------------------------------- Misty mountains */

/** Five layers of ridges fading into mist, drifting at different speeds. */
internal fun DrawScope.drawMistyMountains(t: Float, tilt: Offset, p: BackdropPalette, path: Path) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  sceneGlow(Offset(w * 0.5f, h * 0.45f), w * 0.8f, p.secondary, 0.14f)
  for (layer in 0 until 5) {
    val k = layer / 4f
    val by = h * (0.42f + 0.1f * layer)
    val amp = h * (0.07f + 0.01f * layer)
    val f = (2.16f - 0.18f * layer) / w
    val shift = tilt.x * (3f + 3f * layer) * unit
    path.rewind()
    path.moveTo(0f, h)
    var x = 0f
    while (x <= w) {
      val y = by - amp * (sin(x * f + layer * 2f + t * 0.03f * (layer + 1)) + 0.5f * sin(x * f * 2.3f + layer + t * 0.02f)) - amp
      path.lineTo(x + shift, y)
      x += 6f * unit
    }
    path.lineTo(w, h)
    path.close()
    drawPath(path, lerp(p.tertiary, p.primary, k).copy(alpha = 0.12f + 0.16f * k))
    drawRect(
      Brush.verticalGradient(
        0f to Color.Transparent,
        0.6f to p.secondary.copy(alpha = 0.2f - 0.03f * layer),
        1f to Color.Transparent,
        startY = by - amp * 2f,
        endY = by + amp,
      ),
      topLeft = Offset(0f, by - amp * 2f),
      size = Size(w, amp * 3f),
    )
  }
}

/* ----------------------------------------------------------------------------- Moonlit night */

/** Stars, a pale moon with a soft halo, drifting cloud streaks and a shooting star every few seconds. */
internal fun DrawScope.drawMoonlitNight(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  sceneStars(t, p, 80, 0.8f)
  val m = Offset(w * 0.7f + tilt.x * 6f * unit, h * 0.2f + tilt.y * 6f * unit)
  val r = 24f * unit
  sceneGlow(m, r * 3.7f, Color(0xFFC8DCFF), 0.25f)
  drawCircle(
    Brush.radialGradient(listOf(Color(0xFFFFFDF2), Color(0xFFCFD8F0)), center = Offset(m.x - r * 0.25f, m.y - r * 0.25f), radius = r * 1.5f),
    radius = r,
    center = m,
  )
  drawCircle(p.ink.copy(alpha = 0.25f), radius = r, center = m, style = Stroke(width = 1f * unit.coerceAtMost(2f)))
  val craters = arrayOf(floatArrayOf(-8f, -4f, 5f), floatArrayOf(7f, 8f, 4f), floatArrayOf(3f, -11f, 3f))
  for (c in craters) drawCircle(Color(0x4D96A0BE), radius = c[2] * unit, center = Offset(m.x + c[0] * unit, m.y + c[1] * unit))
  for (i in 0 until 5) {
    val x = (fract(hash01(i, 1) + t * 0.008f * (0.5f + hash01(i, 2))) * 1.4f - 0.2f) * w
    val y = h * (0.15f + 0.5f * hash01(i, 3))
    val rx = (70f + 40f * hash01(i, 4)) * unit
    val ry = (9f + 6f * hash01(i, 5)) * unit
    drawOval(p.ink.copy(alpha = 0.05f), topLeft = Offset(x - rx, y - ry), size = Size(rx * 2f, ry * 2f))
  }
  val u = fract(t / 7f)
  if (u < 0.1f) {
    val k = u / 0.1f
    val x = w * 0.1f + k * w * 0.5f
    val y = h * 0.08f + k * h * 0.2f
    drawLine(p.ink.copy(alpha = 0.8f * (1f - k)), Offset(x, y), Offset(x - 34f * unit, y - 14f * unit), strokeWidth = 1.4f * unit.coerceAtMost(2f), cap = StrokeCap.Round)
  }
}

/* -------------------------------------------------------------------------------- Koi pond */

private fun koiAt(w: Float, h: Float, i: Int, u: Float): Offset =
  Offset(
    w * (0.5f + 0.3f * sin(u * 0.2f * (0.6f + 0.2f * hash01(i, 1)) + i * 2f)),
    h * (0.5f + 0.34f * sin(u * 0.17f * (0.6f + 0.3f * hash01(i, 2)) + i * 3.1f)),
  )

private val koiRadius = floatArrayOf(6f, 7.5f, 7f, 5.5f, 4f, 3f, 2f)

private fun DrawScope.drawKoiFish(path: Path, t: Float, i: Int, unit: Float) {
  val w = size.width
  val h = size.height
  val tone = KoiTones[i % 3]
  val scale = (0.8f + 0.4f * hash01(i, 6)) * unit
  var last = Offset.Zero
  for (k in 6 downTo 0) {
    last = koiAt(w, h, i, t - k * 0.28f)
    drawCircle(tone.copy(alpha = 0.85f), radius = koiRadius[k] * scale, center = last)
  }
  val head = koiAt(w, h, i, t)
  val tail = koiAt(w, h, i, t - 6f * 0.28f)
  val an = atan2(tail.y - head.y, tail.x - head.x) + sin(t * 5f + i) * 0.35f
  path.rewind()
  path.moveTo(last.x, last.y)
  path.lineTo(last.x + cos(an - 0.45f) * 13f * unit, last.y + sin(an - 0.45f) * 13f * unit)
  path.lineTo(last.x + cos(an + 0.45f) * 13f * unit, last.y + sin(an + 0.45f) * 13f * unit)
  path.close()
  drawPath(path, tone.copy(alpha = 0.5f))
  sceneGlow(head, 22f * unit, tone, 0.1f)
}

/** Koi swimming slow loops between lily pads, with an occasional ripple. */
internal fun DrawScope.drawKoiPond(t: Float, tilt: Offset, p: BackdropPalette, path: Path) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  sceneGlow(Offset(w * 0.3f, h * 0.3f), w * 0.9f, p.primary, 0.12f)
  sceneGlow(Offset(w * 0.8f, h * 0.75f), w * 0.8f, p.tertiary, 0.1f)
  for (i in 0 until 5) drawKoiFish(path, t, i, unit)
  for (i in 0 until 7) {
    val x = w * hash01(i, 11) + tilt.x * 6f * unit
    val y = h * hash01(i, 12) + tilt.y * 6f * unit
    val r = (14f + 10f * hash01(i, 13)) * unit
    drawArc(
      Color(0.16f, 0.58f + 0.16f * hash01(i, 14), 0.43f, 0.75f),
      startAngle = (0.5f + i) * DEG_PER_RAD,
      sweepAngle = (TAU - 0.4f) * DEG_PER_RAD,
      useCenter = true,
      topLeft = Offset(x - r, y - r),
      size = Size(r * 2f, r * 2f),
    )
    if (i % 3 == 0) drawCircle(p.secondary.copy(alpha = 0.9f), radius = 4f * unit, center = Offset(x + 3f * unit, y - 2f * unit))
  }
  val u = fract(t * 0.15f)
  drawCircle(p.ink.copy(alpha = 0.25f * (1f - u)), radius = u * 40f * unit, center = Offset(w * 0.3f, h * 0.8f), style = Stroke(width = 1f * unit.coerceAtMost(2f)))
}

/* ------------------------------------------------------------------------- Drifting planets */

/** A ringed planet and two smaller worlds drifting slowly through stardust. */
internal fun DrawScope.drawDriftingPlanets(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  sceneStars(t, p, 60, 0.6f)
  sceneGlow(Offset(w * 0.2f, h * 0.2f), w * 0.9f, p.tertiary, 0.1f)
  val xs = floatArrayOf(0.3f, 0.72f, 0.35f)
  val ys = floatArrayOf(0.28f, 0.55f, 0.8f)
  val rs = floatArrayOf(44f, 30f, 22f)
  for (i in 0 until 3) {
    val c = Offset(
      w * xs[i] + sin(t * 0.15f + i * 2f) * 10f * unit + tilt.x * (6f + 4f * i) * unit,
      h * ys[i] + cos(t * 0.12f + i) * 8f * unit + tilt.y * (6f + 4f * i) * unit,
    )
    val r = rs[i] * unit
    val ring = Stroke(width = 5f * unit.coerceAtMost(2f))
    if (i == 0) {
      rotate(-20f, pivot = c) {
        drawArc(p.ink.copy(alpha = 0.3f), 180f, 180f, false, Offset(c.x - r * 1.7f, c.y - r * 0.45f), Size(r * 3.4f, r * 0.9f), style = ring)
      }
    }
    val tone = p.accent(i)
    sceneGlow(c, r * 2f, tone, 0.15f)
    drawCircle(
      Brush.radialGradient(
        listOf(lerp(tone, Color.White, 0.25f), lerp(tone, Color.Black, 0.75f)),
        center = Offset(c.x - r * 0.4f, c.y - r * 0.4f),
        radius = r * 1.6f,
      ),
      radius = r,
      center = c,
    )
    if (i == 0) {
      rotate(-20f, pivot = c) {
        drawArc(p.ink.copy(alpha = 0.35f), 0f, 180f, false, Offset(c.x - r * 1.7f, c.y - r * 0.45f), Size(r * 3.4f, r * 0.9f), style = ring)
      }
    }
  }
}

/* ------------------------------------------------------------------------------ Coral reef */

/** Sunbeams through the water, swaying sea grass, coral mounds at the bottom and rising bubbles. */
internal fun DrawScope.drawCoralReef(t: Float, tilt: Offset, p: BackdropPalette, path: Path) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  sceneGlow(Offset(w * 0.5f, 0f), h * 0.8f, p.primary, 0.15f)
  for (i in 0 until 4) {
    withTransform({
      translate(w * (0.1f + 0.25f * i) + tilt.x * 6f * unit, 0f)
      rotate(8.6f, pivot = Offset.Zero)
    }) {
      drawRect(
        Brush.verticalGradient(listOf(Color(0x26C8FAFF), Color(0x00C8FAFF)), startY = 0f, endY = h),
        topLeft = Offset(-14f * unit, 0f),
        size = Size(28f * unit, h * 1.2f),
      )
    }
  }
  for (i in 0 until 12) {
    val x = w * (0.04f + 0.92f * hash01(i, 1))
    val len = h * (0.18f + 0.3f * hash01(i, 2))
    path.rewind()
    for (s in 0..14) {
      val f = s / 14f
      val xx = x + sin(t * 1.3f + i + f * 3f) * 10f * unit * f
      val yy = h - f * len
      if (s == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
    }
    drawPath(path, lerp(p.accent(i + 1), Color.White, 0.2f).copy(alpha = 0.85f), style = Stroke(width = 4.5f * unit, cap = StrokeCap.Round))
  }
  for (i in 0 until 5) {
    val x = w * (0.1f + 0.2f * i)
    val r = (14f + 10f * hash01(i, 6)) * unit
    drawArc(p.accent(i).copy(alpha = 0.55f), 180f, 180f, true, Offset(x - r, h + 4f * unit - r), Size(r * 2f, r * 2f))
  }
  for (i in 0 until 16) {
    val x = w * hash01(i, 51) + sin(t + i) * 5f * unit
    val y = h * (1.05f - fract(hash01(i, 52) + t * 0.03f * (0.5f + hash01(i, 53))) * 1.1f)
    drawCircle(p.ink.copy(alpha = 0.5f), radius = (1.5f + 3f * hash01(i, 54)) * unit, center = Offset(x, y), style = Stroke(width = 1f * unit.coerceAtMost(2f)))
  }
}

/* ------------------------------------------------------------------------ Pine night aurora */

/** Snowy pine silhouettes under three slow aurora ribbons and a field of stars. */
internal fun DrawScope.drawPineAurora(t: Float, tilt: Offset, p: BackdropPalette, path: Path) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  sceneStars(t, p, 60, 0.7f, heightFrac = 0.6f)
  for (r in 0 until 3) {
    val y0 = h * (0.18f + 0.08f * r) + tilt.y * 4f * unit
    val tone = when (r) { 0 -> p.primary; 1 -> p.tertiary; else -> p.secondary }
    path.rewind()
    path.moveTo(0f, y0 + h * 0.28f)
    var x = 0f
    while (x <= w) {
      path.lineTo(x, y0 + sin(x / unit * 0.012f + t * 0.25f + r * 2f) * h * 0.05f + sin(x / unit * 0.03f - t * 0.4f + r) * h * 0.02f)
      x += 8f * unit
    }
    x = w
    while (x >= 0f) {
      path.lineTo(x, y0 + h * 0.3f + sin(x / unit * 0.01f + t * 0.2f + r) * h * 0.04f)
      x -= 8f * unit
    }
    path.close()
    drawPath(
      path,
      Brush.verticalGradient(
        0f to Color.Transparent,
        0.3f to tone.copy(alpha = 0.28f),
        1f to Color.Transparent,
        startY = y0 - h * 0.06f,
        endY = y0 + h * 0.3f,
      ),
    )
  }
  val pine = if (p.isDark) Color(0xF2030B14) else Color(0xB31B2A3C)
  for (i in 0 until 16) {
    val x = w * (i / 15f) + (hash01(i, 1) - 0.5f) * 20f * unit + tilt.x * 5f * unit
    val s = (22f + 30f * hash01(i, 2)) * unit
    val by = h * (0.9f + 0.08f * hash01(i, 3))
    for (q in 0 until 4) {
      val y = by - q * s * 0.45f
      val ww = s * (0.7f - q * 0.14f)
      path.rewind()
      path.moveTo(x, y - s * 0.7f)
      path.lineTo(x - ww, y)
      path.lineTo(x + ww, y)
      path.close()
      drawPath(path, pine)
    }
  }
  drawRect(pine, topLeft = Offset(0f, h * 0.95f), size = Size(w, h * 0.06f))
  for (i in 0 until 26) {
    drawCircle(
      p.ink.copy(alpha = 0.5f),
      radius = (1f + hash01(i, 4)) * unit * 0.6f,
      center = Offset(w * fract(hash01(i, 7) + sin(t * 0.3f + i) * 0.03f), h * fract(hash01(i, 8) + t * 0.02f * (0.6f + hash01(i, 9)))),
    )
  }
}

/* -------------------------------------------------------------------------- Sea of clouds */

/** Layers of soft clouds drifting under a low rising sun. */
internal fun DrawScope.drawSeaOfClouds(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  val sun = Offset(w * 0.5f + tilt.x * 5f * unit, h * 0.62f)
  sceneGlow(sun, w * 0.8f, SunWarm, 0.5f)
  drawCircle(Color(0xFFFFF1D0), radius = 18f * unit, center = sun)
  for (layer in 0 until 5) {
    val by = h * (0.6f + 0.09f * layer)
    val sp = 0.004f + 0.004f * layer
    val k = layer / 4f
    val tone = lerp(p.secondary, Color.White, 0.35f + 0.55f * k).copy(alpha = 0.35f + 0.4f * k)
    for (i in 0 until 14) {
      val x = (fract(hash01(i, layer + 1) + t * sp) * 1.4f - 0.2f) * w + tilt.x * (2f + 3f * layer) * unit
      val rx = (40f + 30f * hash01(i, layer + 3) + layer * 10f) * unit
      val ry = rx * 0.38f
      val y = by + sin(i.toFloat()) * 6f * unit
      drawOval(tone, topLeft = Offset(x - rx, y - ry), size = Size(rx * 2f, ry * 2f))
    }
  }
}

/* ------------------------------------------------------------------------------- Shoreline */

/** Foamy waves running up a sandy shore and sliding back. */
internal fun DrawScope.drawShoreline(t: Float, tilt: Offset, p: BackdropPalette, path: Path) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  val base = h * 0.5f
  drawRect(
    Brush.verticalGradient(listOf(SandTone.copy(alpha = 0.22f), SandTone.copy(alpha = 0.10f)), startY = 0f, endY = base),
    size = Size(w, base),
  )
  for (q in 0..1) {
    val adv = sin(t * 0.35f + q * PI.toFloat())
    val front = { x: Float ->
      base + adv * h * 0.1f + q * h * 0.12f + sin(x / unit * 0.035f + t * 0.6f + q) * 8f * unit +
        sin(x / unit * 0.012f - t * 0.3f) * 10f * unit + tilt.y * 4f * unit
    }
    path.rewind()
    path.moveTo(0f, h)
    var x = 0f
    while (x <= w) { path.lineTo(x, front(x)); x += 6f * unit }
    path.lineTo(w, h)
    path.close()
    drawPath(path, lerp(p.primary, Color(0xFF1E8CA0), 0.5f).copy(alpha = if (q == 0) 0.30f else 0.26f))
    path.rewind()
    x = 0f
    while (x <= w) { if (x == 0f) path.moveTo(x, front(x)) else path.lineTo(x, front(x)); x += 6f * unit }
    drawPath(path, Color.White.copy(alpha = 0.3f), style = Stroke(width = 7f * unit))
    drawPath(path, Color.White.copy(alpha = 0.75f), style = Stroke(width = 3.2f * unit))
    path.rewind()
    x = 0f
    while (x <= w) { val yy = front(x) - (14f + adv * 6f) * unit; if (x == 0f) path.moveTo(x, yy) else path.lineTo(x, yy); x += 6f * unit }
    drawPath(path, Color(0x2E5A3C1E), style = Stroke(width = 14f * unit))
  }
  drawRect(
    Brush.verticalGradient(listOf(Color.Transparent, p.primary.copy(alpha = 0.35f)), startY = h * 0.6f, endY = h),
    topLeft = Offset(0f, h * 0.6f),
    size = Size(w, h * 0.4f),
  )
  for (i in 0 until 20) {
    drawCircle(
      p.ink.copy(alpha = 0.5f * wave01(t * 2f + i * 4f)),
      radius = 1.2f * unit.coerceAtMost(1.6f),
      center = Offset(w * hash01(i, 1), h * (0.7f + 0.28f * hash01(i, 2))),
    )
  }
}

/* ------------------------------------------------------------------------------ Lotus pond */

/** Lily pads, three pink lotus flowers, slow ripples and a few fireflies. */
internal fun DrawScope.drawLotusPond(t: Float, tilt: Offset, p: BackdropPalette) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  sceneGlow(Offset(w * 0.5f, h * 0.4f), w * 0.9f, p.primary, 0.1f)
  for (i in 0 until 3) {
    val u = fract(t * 0.1f + i / 3f)
    val c = Offset(w * (0.2f + 0.3f * i), h * (0.3f + 0.2f * ((i * 2) % 3)))
    drawOval(
      p.ink.copy(alpha = 0.18f * (1f - u)),
      topLeft = Offset(c.x - u * 60f * unit, c.y - u * 24f * unit),
      size = Size(u * 120f * unit, u * 48f * unit),
      style = Stroke(width = 1f * unit.coerceAtMost(2f)),
    )
  }
  for (i in 0 until 8) {
    val x = w * hash01(i, 11) + tilt.x * 5f * unit
    val y = h * (0.12f + 0.8f * hash01(i, 12)) + tilt.y * 5f * unit
    val r = (16f + 14f * hash01(i, 13)) * unit
    val sw = sin(t * 0.4f + i) * 0.08f
    drawArc(
      Color(0.12f, 0.47f + 0.2f * hash01(i, 14), 0.39f, 0.7f),
      startAngle = (0.5f + i + sw) * DEG_PER_RAD,
      sweepAngle = (TAU - 0.4f) * DEG_PER_RAD,
      useCenter = true,
      topLeft = Offset(x - r, y - r),
      size = Size(r * 2f, r * 2f),
    )
  }
  for (i in 0 until 3) {
    val c = Offset(w * (0.25f + 0.25f * i) + tilt.x * 6f * unit, h * (0.28f + 0.22f * ((i * 2) % 3)) + tilt.y * 6f * unit)
    sceneGlow(c, 40f * unit, p.secondary, 0.15f)
    for (k in 0 until 8) {
      val a = k * TAU / 8f + sin(t * 0.3f + i) * 0.1f
      withTransform({
        translate(c.x, c.y)
        rotate(a * DEG_PER_RAD, pivot = Offset.Zero)
      }) {
        drawOval(
          if (k % 2 == 1) p.secondary.copy(alpha = 0.9f) else Color(0xF2FFC8E1),
          topLeft = Offset(-4.5f * unit, -22f * unit),
          size = Size(9f * unit, 22f * unit),
        )
      }
    }
    drawCircle(Color(0xFFFFE178), radius = 3.6f * unit, center = c)
  }
  for (i in 0 until 10) {
    val a = 0.3f + 0.4f * sin(t * 2f + i)
    drawCircle(
      WarmLight.copy(alpha = a.coerceIn(0f, 1f) * 0.8f),
      radius = 1.2f * unit.coerceAtMost(1.6f),
      center = Offset(w * fract(hash01(i, 31) + sin(t * 0.3f + i) * 0.04f), h * fract(hash01(i, 32) - t * 0.01f)),
    )
  }
}
