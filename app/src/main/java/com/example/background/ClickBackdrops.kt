package com.example.background

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/* Five more click-effect backdrops ("NEW" section of the picker). Same rules as the older click effects
 * (FreshBackdrops.kt): pure functions of time, theme colours and the recent touches in [BackdropDrawingState]. */

private const val SHOCK_LIFE = 1.9f
private const val PETAL_LIFE = 2.2f
private const val PIXEL_LIFE = 1.4f
private const val CRYSTAL_LIFE = 1.8f
private const val VORTEX_LIFE = 2.4f

private fun easeOut(k: Float): Float = 1f - (1f - k) * (1f - k) * (1f - k)

/** Soft breathing glow orbs shared by the calm bases below. */
private fun DrawScope.glowOrbs(t: Float, tilt: Offset, p: BackdropPalette, count: Int, alpha: Float) {
  val w = size.width
  val h = size.height
  val base = min(w, h)
  for (i in 0 until count) {
    val c = Offset(
      w * (0.5f + 0.36f * sin(t * (0.06f + 0.03f * hash01(i, 11)) + i * 2.3f)) + tilt.x * 12.dp.toPx(),
      h * (0.5f + 0.36f * sin(t * (0.05f + 0.03f * hash01(i, 12)) + i * 1.7f)) + tilt.y * 12.dp.toPx(),
    )
    val r = base * (0.5f + 0.25f * hash01(i, 13))
    drawCircle(Brush.radialGradient(listOf(p.accent(i).copy(alpha = alpha), Color.Transparent), center = c, radius = r), radius = r, center = c)
  }
}


private fun DrawScope.drawPetal(path: Path, c: Offset, len: Float, angle: Float, color: Color) {
  val ca = cos(angle)
  val sa = sin(angle)
  val tip = Offset(c.x + ca * len, c.y + sa * len)
  val mid = len * 0.5f
  val side = len * 0.32f
  val c1 = Offset(c.x + ca * mid - sa * side, c.y + sa * mid + ca * side)
  val c2 = Offset(c.x + ca * mid + sa * side, c.y + sa * mid - ca * side)
  path.rewind()
  path.moveTo(c.x, c.y)
  path.quadraticBezierTo(c1.x, c1.y, tip.x, tip.y)
  path.quadraticBezierTo(c2.x, c2.y, c.x, c.y)
  path.close()
  drawPath(path, color)
}


/** Slowly turning translucent facets. A touch shatters into glinting shards that fly out and spin. */
internal fun DrawScope.drawCrystalShatter(t: Float, tilt: Offset, p: BackdropPalette, drawing: BackdropDrawingState) {
  val w = size.width
  val h = size.height
  val base = min(w, h)
  val path = drawing.path
  glowOrbs(t, tilt, p, 3, 0.12f)
  for (i in 0 until 6) {
    val c = Offset(w * hash01(i, 31) + tilt.x * (6 + 3 * i).dp.toPx(), h * hash01(i, 32) + tilt.y * (6 + 3 * i).dp.toPx())
    val r = base * (0.10f + 0.10f * hash01(i, 33))
    val rot = t * (0.05f + 0.04f * hash01(i, 34)) * (if (i % 2 == 0) 1f else -1f) + i
    path.rewind()
    for (v in 0 until 5) {
      val a = rot + v * TAU / 5f
      val rr = r * (0.7f + 0.3f * hash01(v + i * 5, 35))
      val px = c.x + cos(a) * rr
      val py = c.y + sin(a) * rr
      if (v == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    drawPath(path, p.accent(i).copy(alpha = 0.07f + 0.05f * wave01(t * 0.6f + i)))
    drawPath(path, p.accent(i).copy(alpha = 0.22f), style = Stroke(width = 1.dp.toPx()))
  }
  forEachBurst(drawing, t, CRYSTAL_LIFE) { x, y, age, seed ->
    val k = age / CRYSTAL_LIFE
    val e = easeOut(k)
    val fade = (1f - k) * (1f - k)
    for (j in 0 until 14) {
      val a = j * TAU / 14f + hash01(j, seed) * 0.35f
      val d = base * (0.08f + 0.36f * hash01(j, seed + 1)) * e
      val c = Offset(x + cos(a) * d, y + sin(a) * d)
      val len = (9f + 15f * hash01(j, seed + 2)).dp.toPx() * (1f - 0.5f * k)
      val spin = a + k * 4f * (if (j % 2 == 0) 1f else -1f)
      path.rewind()
      path.moveTo(c.x + cos(spin) * len, c.y + sin(spin) * len)
      path.lineTo(c.x + cos(spin + 2.4f) * len * 0.45f, c.y + sin(spin + 2.4f) * len * 0.45f)
      path.lineTo(c.x + cos(spin + 3.9f) * len * 0.55f, c.y + sin(spin + 3.9f) * len * 0.55f)
      path.close()
      drawPath(path, p.accent(j + seed).copy(alpha = 0.80f * fade))
      drawPath(path, p.ink.copy(alpha = 0.55f * fade), style = Stroke(width = 0.8.dp.toPx()))
    }
    val flash = 1f - smoothstep(0f, 0.2f, k)
    if (flash > 0f) drawCircle(Brush.radialGradient(listOf(p.ink.copy(alpha = 0.5f * flash), Color.Transparent), center = Offset(x, y), radius = 50.dp.toPx()), radius = 50.dp.toPx(), center = Offset(x, y))
  }
}

