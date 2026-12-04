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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/* Seven glass / mesh style click effects: Glass crack, Elastic mesh, Frost spread, Wave lines, Mirror shards,
 * Star net and Tile flip. Same rules as the other click effects (FreshBackdrops.kt, ClickBackdrops.kt): pure
 * functions of time, theme colours and the recent touches in [BackdropDrawingState].
 *
 * Sizes are written in "design pixels" of a 180 px wide card and scaled by `unit = width / 180`, so the picker tile
 * and the full screen show the same composition. */

private const val CRACK_LIFE = 3f
private const val MESH_LIFE = 3.5f
private const val FROST_LIFE = 4.2f
private const val WAVE_LIFE = 3.6f
private const val SHARD_LIFE = 3f
private const val NET_LIFE = 3.5f
private const val TILE_LIFE = 3f

private fun fxEaseOut(k: Float): Float {
  val q = 1f - k.coerceIn(0f, 1f)
  return 1f - q * q * q
}

private fun DrawScope.fxGlow(c: Offset, r: Float, color: Color, alpha: Float) {
  if (alpha <= 0.002f || r <= 0f) return
  drawCircle(
    Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)), center = c, radius = r),
    radius = r,
    center = c,
  )
}

/** A couple of slow breathing colour washes behind a calm base. */
private fun DrawScope.fxWashes(t: Float, p: BackdropPalette, count: Int, alpha: Float) {
  val w = size.width
  val h = size.height
  val base = min(w, h)
  for (i in 0 until count) {
    val c = Offset(
      w * (0.5f + 0.45f * sin(t * (0.05f + 0.03f * hash01(i, 1)) + i * 2.3f)),
      h * (0.5f + 0.45f * sin(t * (0.04f + 0.03f * hash01(i, 2)) + i * 1.7f)),
    )
    fxGlow(c, base * (0.5f + 0.3f * hash01(i, 3)), p.accent(i + 2), alpha)
  }
}

/* ----------------------------------------------------------------------------------- Glass crack */

private val crackMain = FloatArray(18)
private val crackSide = FloatArray(18)

private fun crackWalk(out: FloatArray, x: Float, y: Float, a0: Float, seed: Int, steps: Int, len: Float, unit: Float): Int {
  out[0] = x
  out[1] = y
  var a = a0
  var cx = x
  var cy = y
  for (q in 0 until steps) {
    a += (hash01(q, seed) - 0.5f) * 0.8f
    val l = (10f + len * hash01(q, seed + 9)) * unit
    cx += cos(a) * l
    cy += sin(a) * l
    out[2 * (q + 1)] = cx
    out[2 * (q + 1) + 1] = cy
  }
  return steps + 1
}

private fun DrawScope.crackStroke(path: Path, pts: FloatArray, n: Int, grow: Float, color: Color, width: Float) {
  path.rewind()
  path.moveTo(pts[0], pts[1])
  val m = grow * (n - 1)
  for (q in 1 until n) {
    val f = (m - (q - 1)).coerceIn(0f, 1f)
    if (f <= 0f) break
    val lx = pts[2 * (q - 1)]
    val ly = pts[2 * (q - 1) + 1]
    path.lineTo(lx + (pts[2 * q] - lx) * f, ly + (pts[2 * q + 1] - ly) * f)
  }
  drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round))
}

/** Dark glass with a slow sheen. A touch cracks it: glowing fracture lines branch out from the finger and fade. */
internal fun DrawScope.drawGlassCrack(t: Float, tilt: Offset, p: BackdropPalette, drawing: BackdropDrawingState) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  fxWashes(t, p, 2, 0.08f)
  val gx = ((t * 0.05f) % 1.6f - 0.8f) * w + tilt.x * 10f * unit
  val bandLeft = w * 0.5f + gx - 50f * unit
  rotate(-31f, pivot = Offset(w * 0.5f, h * 0.5f)) {
    drawRect(
      Brush.horizontalGradient(
        listOf(Color.Transparent, p.ink.copy(alpha = 0.06f), Color.Transparent),
        startX = bandLeft,
        endX = bandLeft + 100f * unit,
      ),
      topLeft = Offset(bandLeft, -h),
      size = Size(100f * unit, h * 3f),
    )
  }
  val path = drawing.path
  forEachBurst(drawing, t, CRACK_LIFE) { x, y, age, seed ->
    val grow = (age / 0.35f).coerceAtMost(1f)
    val fade = 1f - smoothstep(1f, 3f, age)
    for (n in 0 until 9) {
      val a0 = n * TAU / 9f + hash01(n, seed) * 0.5f
      val count = crackWalk(crackMain, x, y, a0, seed + n * 7, 7, 26f, unit)
      crackStroke(path, crackMain, count, grow, p.accent(n + seed).copy(alpha = 0.28f * fade), 4f * unit)
      crackStroke(path, crackMain, count, grow, p.ink.copy(alpha = 0.85f * fade), 1f * unit)
      for (bi in intArrayOf(2, 4)) {
        val side = crackWalk(
          crackSide, crackMain[2 * bi], crackMain[2 * bi + 1], a0 + (if (bi == 2) 0.9f else -0.9f),
          seed + n * 13 + bi, 3, 20f, unit,
        )
        crackStroke(path, crackSide, side, grow, p.ink.copy(alpha = 0.6f * fade), 0.8f * unit)
      }
    }
    fxGlow(Offset(x, y), 30f * unit, p.ink, 0.6f * (1f - smoothstep(0f, 0.4f, age)))
  }
}

/* ---------------------------------------------------------------------------------- Elastic mesh */

private val meshOut = FloatArray(3)

private fun meshDisplace(drawing: BackdropDrawingState, t: Float, x: Float, y: Float, unit: Float, out: FloatArray) {
  var dx = 0f
  var dy = 0f
  var m = 0f
  for (b in 0 until BURST_SLOTS) {
    val age = t - drawing.burstT[b]
    if (age < 0f || age > MESH_LIFE) continue
    val ddx = x - drawing.burstX[b]
    val ddy = y - drawing.burstY[b]
    val d = max(1f, sqrt(ddx * ddx + ddy * ddy))
    val amp = 16f * unit * exp(-d / (105f * unit)) * exp(-age * 1.1f) *
      sin(d / unit * 0.07f - age * 9f) * smoothstep(0f, 0.1f, age)
    dx += ddx / d * amp
    dy += ddy / d * amp
    m += abs(amp) / unit
  }
  out[0] = x + dx
  out[1] = y + dy
  out[2] = m
}

/** A taut mesh of fine lines. A touch makes it wobble like jelly: a ripple runs through the grid and settles. */
internal fun DrawScope.drawElasticMesh(t: Float, tilt: Offset, p: BackdropPalette, drawing: BackdropDrawingState) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  val step = 22f * unit
  val seg = 13f * unit
  val sw = 1f * unit.coerceAtMost(2f)
  var r = 0
  while (r * step <= h + step) {
    var px = 0f
    var py = 0f
    var x = -seg
    var first = true
    while (x <= w + seg) {
      meshDisplace(drawing, t, x + tilt.x * 5f * unit, r * step + tilt.y * 5f * unit, unit, meshOut)
      if (!first) drawLine(p.accent(r).copy(alpha = 0.22f + min(0.6f, meshOut[2] * 0.06f)), Offset(px, py), Offset(meshOut[0], meshOut[1]), strokeWidth = sw)
      px = meshOut[0]; py = meshOut[1]
      first = false
      x += seg
    }
    r++
  }
  var q = 0
  while (q * step <= w + step) {
    var px = 0f
    var py = 0f
    var y = -seg
    var first = true
    while (y <= h + seg) {
      meshDisplace(drawing, t, q * step + tilt.x * 5f * unit, y + tilt.y * 5f * unit, unit, meshOut)
      if (!first) drawLine(p.accent(q + 1).copy(alpha = 0.22f + min(0.6f, meshOut[2] * 0.06f)), Offset(px, py), Offset(meshOut[0], meshOut[1]), strokeWidth = sw)
      px = meshOut[0]; py = meshOut[1]
      first = false
      y += seg
    }
    q++
  }
  forEachBurst(drawing, t, 0.5f) { x, y, age, seed ->
    fxGlow(Offset(x, y), 36f * unit, p.accent(seed), 0.4f * (1f - age / 0.5f))
  }
}

/* ---------------------------------------------------------------------------------- Frost spread */

/** Frost creeping over a window. A touch grows nine branching ice dendrites that spread out and slowly melt. */
internal fun DrawScope.drawFrostSpread(t: Float, tilt: Offset, p: BackdropPalette, drawing: BackdropDrawingState) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  val rim = max(w, h) * 0.8f
  drawRect(
    Brush.radialGradient(
      listOf(Color.Transparent, p.ink.copy(alpha = 0.06f)),
      center = Offset(w / 2f, h / 2f),
      radius = rim,
    ),
  )
  for (i in 0 until backdropCount(30, minimum = 16, maximum = 40)) {
    val tw = 0.3f + 0.7f * wave01(t * 1.5f + i * 3f)
    drawCircle(p.ink.copy(alpha = 0.5f * tw), radius = (0.6f + 0.8f * hash01(i, 3)) * unit, center = Offset(w * hash01(i, 1), h * hash01(i, 2)))
  }
  val path = drawing.path
  val c1 = 0.5403f
  val s1 = 0.8415f
  forEachBurst(drawing, t, FROST_LIFE) { x, y, age, seed ->
    val g = fxEaseOut(age / 1.8f)
    val melt = 1f - smoothstep(3f, 4.2f, age)
    val len = max(w, h) * 0.38f * g
    fxGlow(Offset(x, y), len * 1.1f, p.primary, 0.14f * melt)
    for (a in 0 until 9) {
      val a0 = a * TAU / 9f + hash01(a, seed) * 0.5f
      withTransform({
        translate(x, y)
        rotate(a0 * 180f / PI.toFloat(), pivot = Offset.Zero)
      }) {
        path.rewind()
        path.moveTo(0f, 0f)
        path.lineTo(len, 0f)
        for (f in floatArrayOf(0.2f, 0.38f, 0.55f, 0.72f, 0.88f)) {
          val bl = len * 0.3f * (1f - f * 0.5f) * ((g - f * 0.8f) / 0.25f).coerceIn(0f, 1f)
          if (bl <= 0f) continue
          val bx = len * f
          for (sd in intArrayOf(-1, 1)) {
            path.moveTo(bx, 0f)
            path.lineTo(bx + c1 * bl, sd * s1 * bl)
            path.moveTo(bx + bl * 0.35f, sd * s1 * bl * 0.35f)
            path.lineTo(bx + bl * 0.35f + c1 * bl * 0.35f, sd * s1 * bl * 0.7f)
          }
        }
        drawPath(path, p.primary.copy(alpha = 0.22f * melt), style = Stroke(width = 4f * unit, cap = StrokeCap.Round))
        drawPath(path, p.ink.copy(alpha = 0.85f * melt), style = Stroke(width = 1.1f * unit, cap = StrokeCap.Round))
      }
    }
    fxGlow(Offset(x, y), 24f * unit, p.ink, 0.5f * (1f - smoothstep(0f, 0.4f, age)))
  }
}

/* ----------------------------------------------------------------------------------- Wave lines */

/** Rows of fine lines like a topographic plot. A touch raises a travelling ridge through the rows. */
internal fun DrawScope.drawWaveLines(t: Float, tilt: Offset, p: BackdropPalette, drawing: BackdropDrawingState) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  val rows = (h / (13f * unit)).roundToInt().coerceIn(12, 70)
  val path = drawing.path
  val seg = 8f * unit
  for (r in 0 until rows) {
    val y0 = h * 0.06f + r * (h * 0.92f / rows) + tilt.y * 4f * unit
    path.rewind()
    var x = -4f * unit
    var first = true
    while (x <= w + 4f * unit) {
      var dy = 2.2f * unit * sin(x / unit * 0.03f + t * 0.8f + r * 0.5f)
      for (b in 0 until BURST_SLOTS) {
        val age = t - drawing.burstT[b]
        if (age < 0f || age > WAVE_LIFE) continue
        val ddx = x - drawing.burstX[b]
        val ddy = y0 - drawing.burstY[b]
        val d = sqrt(ddx * ddx + ddy * ddy)
        val env = smoothstep(0f, 0.12f, age) * exp(-age * 1.1f)
        dy -= 26f * unit * exp(-d / (95f * unit)) * sin(d / unit * 0.08f - age * 8f) * env
      }
      if (first) path.moveTo(x, y0 + dy) else path.lineTo(x, y0 + dy)
      first = false
      x += seg
    }
    drawPath(path, p.accent(r).copy(alpha = 0.30f + 0.45f * r / rows), style = Stroke(width = 1.2f * unit.coerceAtMost(2f)))
  }
}

/* --------------------------------------------------------------------------------- Mirror shards */

/** A pane of broken mirror: faceted shards that slowly shimmer. A touch makes the shards near it flip and flash. */
internal fun DrawScope.drawMirrorShards(t: Float, tilt: Offset, p: BackdropPalette, drawing: BackdropDrawingState) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  val cols = 5
  val rows = 8
  val vx = FloatArray((cols + 1) * (rows + 1))
  val vy = FloatArray((cols + 1) * (rows + 1))
  for (r in 0..rows) for (q in 0..cols) {
    val edge = r == 0 || q == 0 || r == rows || q == cols
    val i = r * (cols + 1) + q
    vx[i] = w * q / cols + (if (edge) 0f else (hash01(r * 9 + q, 1) - 0.5f) * w * 0.12f) + tilt.x * 4f * unit
    vy[i] = h * r / rows + (if (edge) 0f else (hash01(r * 9 + q, 2) - 0.5f) * h * 0.07f) + tilt.y * 4f * unit
  }
  val path = drawing.path
  val tri = IntArray(3)
  var n = 0
  for (r in 0 until rows) for (q in 0 until cols) {
    val a = r * (cols + 1) + q
    val b = a + 1
    val c = a + cols + 1
    val d = c + 1
    val flip = hash01(r * 9 + q, 3) > 0.5f
    for (half in 0..1) {
      if (flip) {
        if (half == 0) { tri[0] = a; tri[1] = b; tri[2] = c } else { tri[0] = b; tri[1] = d; tri[2] = c }
      } else {
        if (half == 0) { tri[0] = a; tri[1] = b; tri[2] = d } else { tri[0] = a; tri[1] = d; tri[2] = c }
      }
      n++
      val cx = (vx[tri[0]] + vx[tri[1]] + vx[tri[2]]) / 3f
      val cy = (vy[tri[0]] + vy[tri[1]] + vy[tri[2]]) / 3f
      var fl = 0f
      for (bs in 0 until BURST_SLOTS) {
        val age = t - drawing.burstT[bs]
        if (age < 0f || age > SHARD_LIFE) continue
        val ddx = cx - drawing.burstX[bs]
        val ddy = cy - drawing.burstY[bs]
        val dist = sqrt(ddx * ddx + ddy * ddy)
        fl += exp(-dist / (120f * unit)) * sin(age * 7f - dist / unit * 0.04f) * exp(-age * 1f)
      }
      val sc = 1f - 0.35f * min(1f, abs(fl))
      path.rewind()
      for (k in 0..2) {
        val px = cx + (vx[tri[k]] - cx) * sc
        val py = cy + (vy[tri[k]] - cy) * sc
        if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
      }
      path.close()
      drawPath(path, p.accent(n).copy(alpha = (0.05f + 0.05f * sin(t * 0.5f + n) + 0.55f * max(0f, fl)).coerceIn(0f, 1f)))
      drawPath(path, p.ink.copy(alpha = (0.12f + 0.5f * abs(fl)).coerceIn(0f, 1f)), style = Stroke(width = 1f * unit.coerceAtMost(2f)))
    }
  }
}

/* ------------------------------------------------------------------------------------- Star net */

private val netX = FloatArray(40)
private val netY = FloatArray(40)

/** A loose net of stars joined by thin lines. A touch scatters the nodes and the net springs back together. */
internal fun DrawScope.drawStarNet(t: Float, tilt: Offset, p: BackdropPalette, drawing: BackdropDrawingState) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  val n = backdropCount(30, minimum = 20, maximum = 38)
  for (i in 0 until n) {
    var x = w * hash01(i, 1) + sin(t * 0.3f + i) * 10f * unit + tilt.x * 6f * unit
    var y = h * hash01(i, 2) + cos(t * 0.25f + i * 1.3f) * 10f * unit + tilt.y * 6f * unit
    for (b in 0 until BURST_SLOTS) {
      val age = t - drawing.burstT[b]
      if (age < 0f || age > NET_LIFE) continue
      val ddx = x - drawing.burstX[b]
      val ddy = y - drawing.burstY[b]
      val d = max(1f, sqrt(ddx * ddx + ddy * ddy))
      val s = 60f * unit * exp(-d / (120f * unit)) * exp(-age * 2f) * sin(age * 9f)
      x += ddx / d * s
      y += ddy / d * s
    }
    netX[i] = x
    netY[i] = y
  }
  val reach = 95f * unit
  for (i in 0 until n) for (j in i + 1 until n) {
    val dx = netX[i] - netX[j]
    val dy = netY[i] - netY[j]
    val d = sqrt(dx * dx + dy * dy)
    if (d < reach) drawLine(p.accent(i).copy(alpha = 0.5f * (1f - d / reach)), Offset(netX[i], netY[i]), Offset(netX[j], netY[j]), strokeWidth = 1f * unit.coerceAtMost(2f))
  }
  for (i in 0 until n) {
    val c = Offset(netX[i], netY[i])
    fxGlow(c, 10f * unit, p.accent(i), 0.3f)
    drawCircle(p.ink.copy(alpha = 0.9f), radius = (1.6f + 1.4f * hash01(i, 3)) * unit, center = c)
  }
  forEachBurst(drawing, t, 0.5f) { x, y, age, _ ->
    drawCircle(p.ink.copy(alpha = 0.5f * (1f - age / 0.5f)), radius = (10f + age / 0.5f * 40f) * unit, center = Offset(x, y), style = Stroke(width = 1.2f * unit.coerceAtMost(2f)))
  }
}

/* ------------------------------------------------------------------------------------- Tile flip */

/** A wall of dim glass tiles. A touch sends a wave of flips through them, each tile lighting up as it turns. */
internal fun DrawScope.drawTileFlip(t: Float, tilt: Offset, p: BackdropPalette, drawing: BackdropDrawingState) {
  val w = size.width
  val h = size.height
  val unit = w / 180f
  val st = 26f * unit
  val gap = 3f * unit
  val half = (st - gap) / 2f
  val ox = tilt.x * 4f * unit
  val oy = tilt.y * 4f * unit
  var gy = 0
  while (gy * st < h) {
    var gx = 0
    while (gx * st < w) {
      val cx = gx * st + st / 2f + ox
      val cy = gy * st + st / 2f + oy
      var sc = 1f
      var lt = 0f
      for (b in 0 until BURST_SLOTS) {
        val age = t - drawing.burstT[b]
        if (age < 0f || age > TILE_LIFE) continue
        val ddx = cx - drawing.burstX[b]
        val ddy = cy - drawing.burstY[b]
        val d = sqrt(ddx * ddx + ddy * ddy)
        val k = (age - d / (230f * unit)) / 0.9f
        if (k > 0f && k < 1f) {
          sc = min(sc, abs(cos(k * PI.toFloat())))
          lt = max(lt, sin(k * PI.toFloat()))
        }
      }
      val hw = half * max(0.05f, sc)
      val i = gx + gy
      drawRect(
        p.accent(i).copy(alpha = (0.06f + 0.04f * sin(t * 0.7f + i) + 0.6f * lt).coerceIn(0f, 1f)),
        topLeft = Offset(cx - hw, cy - half),
        size = Size(hw * 2f, half * 2f),
      )
      if (lt > 0.05f) {
        drawRect(
          p.ink.copy(alpha = 0.5f * lt),
          topLeft = Offset(cx - hw, cy - half),
          size = Size(hw * 2f, half * 2f),
          style = Stroke(width = 1f * unit.coerceAtMost(2f)),
        )
      }
      gx++
    }
    gy++
  }
}
