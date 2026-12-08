package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/*
 * ------------------------------------------------------------------------------------------------
 * LIQUID GLASS FOR THE VIDEO PLAYER CONTROLS
 *
 * mpv draws the video on a native SurfaceView, and Compose cannot blur / refract what a SurfaceView shows. So while
 * Liquid Glass is ON and the controls are visible, a small copy of the video (about 1/6 size, PixelCopy, ~15 fps) is
 * kept in [VideoGlassSource]. Every glass control draws that copy behind itself - lined up exactly with the real video -
 * through a RenderEffect chain: saturation boost -> blur -> lens refraction at the edges (Android 13+).
 * The values come from Settings > Interface Appearance > Liquid Glass sliders. Without a sample (older Android,
 * Liquid Glass OFF, controls hidden) nothing is drawn here and the plain translucent fill is used.
 * ------------------------------------------------------------------------------------------------
 */

/** Latest low-resolution copy of the video + where the video sits in the window (px). */
@Stable
class VideoGlassSource {
    var frame: ImageBitmap? by mutableStateOf(null)
    var bounds: Rect by mutableStateOf(Rect.Zero)

    /**
     * Ambience Mode: width / height of the real picture while the glow bars are drawn on top of the black bars (0 = Ambience off).
     * The captured video copy still contains those black bars, so the glass would show them (black corner buttons and black
     * volume / brightness panels). With this set, the glass draws the picture itself plus the same mirrored edge colours the glow uses.
     */
    var ambienceDar: Float by mutableStateOf(0f)

    /** Layout of the native video view; lets [refreshBounds] follow zoom / pan animations (they do not re-layout). */
    var coordinates: androidx.compose.ui.layout.LayoutCoordinates? = null

    /**
     * Where the video view really sits in the window, INCLUDING the zoom / fill scale of its parents and WITHOUT being
     * clipped to the screen. boundsInWindow() clips to the screen, so with "Fill" zoom the sample (which still contains
     * the black side bars) was stretched over the visible area and the corner buttons showed those black bars.
     */
    fun refreshBounds() {
        val c = coordinates ?: return
        if (!c.isAttached) return
        val tl = c.localToWindow(Offset.Zero)
        val br = c.localToWindow(Offset(c.size.width.toFloat(), c.size.height.toFloat()))
        val r = Rect(minOf(tl.x, br.x), minOf(tl.y, br.y), maxOf(tl.x, br.x), maxOf(tl.y, br.y))
        if (r != bounds) bounds = r
    }
}

val LocalVideoGlassSource = staticCompositionLocalOf<VideoGlassSource?> { null }

/**
 * Keeps [source] fresh while [active]. [capture] copies the current video picture into the given bitmap (PixelCopy
 * scales it down to the bitmap size) and reports success.
 */
@Composable
fun VideoGlassSampler(
    source: VideoGlassSource?,
    active: Boolean,
    playing: Boolean,
    capture: ((Bitmap, (Boolean) -> Unit) -> Unit)?,
    /** true while the controls fade in / out: one picture is taken, then no more until the animation is over (no GPU work during it). */
    settling: Boolean = false,
    /** Changes when the user seeks while paused so the paused glass backdrop refreshes immediately without polling. */
    pausedRefreshKey: Any? = null
) {
    if (source == null || capture == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val settlingNow by androidx.compose.runtime.rememberUpdatedState(settling)
    DisposableEffect(source, active) {
        if (!active) {
            source.frame = null
        }
        onDispose { }
    }
    LaunchedEffect(source, active, playing, pausedRefreshKey) {
        if (!active) {
            source.frame = null
            return@LaunchedEffect
        }
        val bitmaps = arrayOfNulls<Bitmap>(2)
        var index = 0
        var tookFirst = false
        var pausedCaptures = 0
        while (isActive) {
            if (tookFirst && settlingNow) {
                delay(40L)
                continue
            }
            source.refreshBounds()
            val b = source.bounds
            if (b.width > 8f && b.height > 8f) {
                // the glass only shows a blurred copy, so a smaller sample (1/8) looks the same and costs far less
                val w = (b.width / 8f).toInt().coerceIn(48, 320)
                val h = (w * (b.height / b.width)).toInt().coerceAtLeast(27)
                var bmp = bitmaps[index]
                if (bmp == null || bmp.width != w || bmp.height != h) {
                    bmp = try {
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    } catch (_: Throwable) {
                        null
                    }
                    bitmaps[index] = bmp
                }
                if (bmp != null) {
                    val target: Bitmap = bmp
                    val ok = suspendCancellableCoroutine<Boolean> { cont ->
                        try {
                            capture(target) { result -> if (cont.isActive) cont.resume(result) }
                        } catch (_: Throwable) {
                            if (cont.isActive) cont.resume(false)
                        }
                    }
                    if (ok) {
                        source.frame = target.asImageBitmap()
                        index = 1 - index
                        tookFirst = true
                        if (!playing) pausedCaptures++
                    }
                }
            }
            if (!playing) {
                // While paused, capture up to 2 frames (immediate + 160ms settled) then stop polling to save battery.
                if (pausedCaptures >= 2) break
                delay(160L)
            } else {
                // ~18 fps while playing: silky smooth live glass with ~42% fewer PixelCopy + GPU passes than 30 fps
                delay(55L)
            }
        }
    }
}

private const val LENS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float height;
uniform float amount;
uniform float ca;
uniform float depth;
half4 main(float2 coord) {
    float2 c = size * 0.5;
    float2 pc = coord - c;
    float2 q = abs(pc) - (c - float2(radius));
    float sd = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
    float d = -sd;
    if (d >= height) {
        return content.eval(coord);
    }
    float t = clamp(1.0 - max(d, 0.0) / height, 0.0, 1.0);
    float2 s = float2(pc.x < 0.0 ? -1.0 : 1.0, pc.y < 0.0 ? -1.0 : 1.0);
    float2 g;
    if (q.x > 0.0 && q.y > 0.0) {
        g = normalize(q) * s;
    } else if (q.x > q.y) {
        g = float2(s.x, 0.0);
    } else {
        g = float2(0.0, s.y);
    }
    float shift = amount * (depth > 0.5 ? t * t * (0.6 + 0.8 * t) : t * t);
    float2 src = coord - g * shift;
    half4 cr = content.eval(src - g * shift * ca);
    half4 cg = content.eval(src);
    half4 cb = content.eval(src + g * shift * ca);
    half4 outc = half4(cr.r, cg.g, cb.b, cg.a);
    if (depth > 0.5) {
        outc.rgb *= half(1.0 - 0.16 * t);
    }
    return outc;
}
"""

private const val LENS_3D_AGSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float height;
uniform float amount;
uniform float ca;
uniform float depth;
half4 main(float2 coord) {
    float2 c = size * 0.5;
    float2 pc = coord - c;
    float2 q = abs(pc) - (c - float2(radius));
    float sd = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
    float d = -sd;
    if (d >= height) {
        // Subtle convex center-dome optical magnification so the inner glass feels curved in 3D, not flat
        float2 domeSrc = clamp(c + pc * 0.968, float2(0.5), size - float2(0.5));
        half4 dome = content.eval(domeSrc);
        // Gentle top-left dome reflection gradient
        float2 nPos = pc / max(c, float2(1.0));
        float domeSpec = clamp((-nPos.x - nPos.y) * 0.5, 0.0, 1.0);
        dome.rgb = clamp(dome.rgb + half3(domeSpec * 0.035), half3(0.0), half3(1.0));
        return dome;
    }
    float t = clamp(1.0 - max(d, 0.0) / height, 0.0, 1.0);
    float2 s = float2(pc.x < 0.0 ? -1.0 : 1.0, pc.y < 0.0 ? -1.0 : 1.0);
    float2 g;
    if (q.x > 0.0 && q.y > 0.0) {
        g = normalize(q) * s;
    } else if (q.x > q.y) {
        g = float2(s.x, 0.0);
    } else {
        g = float2(0.0, s.y);
    }
    // Smooth convex curved-glass meniscus: continuous transition from center dome into strong edge optical bending
    float curve = t * t * (2.4 - 1.4 * t);
    float shift = amount * curve * (1.0 + 0.42 * t);
    float2 baseCoord = mix(c + pc * 0.968, coord, t);
    float2 src = clamp(baseCoord - g * shift, float2(0.5), size - float2(0.5));
    half4 outc;
    if (ca > 0.001) {
        float2 caVec = g * shift * (ca * 1.65);
        half4 cr = content.eval(clamp(src - caVec, float2(0.5), size - float2(0.5)));
        half4 cg = content.eval(src);
        half4 cb = content.eval(clamp(src + caVec, float2(0.5), size - float2(0.5)));
        outc = half4(cr.r, cg.g, cb.b, cg.a);
    } else {
        outc = content.eval(src);
    }
    // 3D Fresnel specular highlight from top-left + tight grazing catchlight + opposite inner caustic bounce
    float t2 = t * t;
    float t3 = t2 * t;
    float t4 = t2 * t2;
    float t5 = t4 * t;
    float2 lightDir = float2(-0.7071, -0.7071);
    float ndl = dot(g, lightDir);
    float topLeftSpec = t3 * clamp(ndl, 0.0, 1.0) * 0.44 + t5 * clamp(ndl, 0.0, 1.0) * 0.24;
    float innerCaustic = t2 * clamp(-ndl, 0.0, 1.0) * 0.20;
    float rimGlow = t4 * 0.16;
    outc.rgb = clamp(outc.rgb + half3(topLeftSpec + innerCaustic + rimGlow), half3(0.0), half3(1.0));
    if (depth > 0.5) {
        // Total-internal-reflection dark glass edge at outer bevel + soft inner thickness bevel
        float outerEdge = smoothstep(0.82, 1.0, t);
        float innerBevel = smoothstep(0.12, 0.52, t) * (1.0 - smoothstep(0.52, 0.88, t));
        outc.rgb *= half(1.0 - 0.22 * outerEdge - 0.06 * innerBevel);
    }
    return outc;
}
"""

/**
 * Shared RenderEffect chain (colour/vibrancy -> blur -> optical lens refraction) used by both
 * [videoGlassBackdrop] (player controls & Settings preview) and [Modifier.liquidGlass] (app bars & cards).
 */
internal fun buildLiquidGlassRenderEffect(
    w: Float,
    h: Float,
    density: Float,
    shape: Shape,
    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
    densityObj: androidx.compose.ui.unit.Density,
    params: LiquidGlassParams,
    is3d: Boolean,
    blurScale: Float = 1f
): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || w <= 0f || h <= 0f) return null
    var e: RenderEffect? = null
    // 1) colour: vibrancy + saturation + contrast + brightness
    val sat = (params.saturation / 100f).coerceIn(0f, 2f) * (if (params.vibrancy) 1.35f else 1f)
    val contrast = (params.contrast / 100f).coerceIn(0f, 2f)
    val bright = (params.brightness / 100f).coerceIn(-1f, 1f) * 255f
    if (kotlin.math.abs(sat - 1f) > 0.02f || kotlin.math.abs(contrast - 1f) > 0.02f || kotlin.math.abs(bright) > 1f) {
        val cm = ColorMatrix().apply { setSaturation(sat) }
        val off = (1f - contrast) * 128f + bright
        cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, off,
                    0f, contrast, 0f, 0f, off,
                    0f, 0f, contrast, 0f, off,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        e = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
    }
    // 2) blur
    val blurPx = 19f * (params.blur / 100f) * density * blurScale
    if (blurPx >= 0.5f) {
        val blurEffect = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        e = if (e == null) blurEffect else RenderEffect.createChainEffect(blurEffect, e)
    }
    // 3) lens refraction (Android 13+)
    val lens = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        if (is3d) sharedLens3dShader else sharedLensShader
    } else null
    if (lens != null && params.refractionHeight > 0f && params.refractionAmount > 0f &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    ) {
        val outline = shape.createOutline(androidx.compose.ui.geometry.Size(w, h), layoutDirection, densityObj)
        val corner = if (outline is Outline.Rounded) outline.roundRect.topLeftCornerRadius.x else 0f
        val baseHeightDp = if (is3d) 16f else 12f
        val baseAmountDp = if (is3d) 26f else 20f
        val lensHeight = (baseHeightDp * density * params.refractionHeight / 100f).coerceAtMost(minOf(w, h) * 0.5f)
        val lensAmount = (baseAmountDp * density * params.refractionAmount / 100f).coerceAtMost(minOf(w, h) * 0.48f)
        lens.setFloatUniform("size", w, h)
        lens.setFloatUniform("radius", corner.coerceAtMost(minOf(w, h) * 0.5f))
        lens.setFloatUniform("height", lensHeight)
        lens.setFloatUniform("amount", lensAmount)
        lens.setFloatUniform("ca", if (params.chromaticAberration) 0.08f else 0f)
        lens.setFloatUniform("depth", if (params.depthEffect) 1f else 0f)
        val lensEffect = RenderEffect.createRuntimeShaderEffect(lens, "content")
        e = if (e == null) lensEffect else RenderEffect.createChainEffect(lensEffect, e)
    }
    return e
}

/**
 * Draws the blurred / saturated / refracted live video behind a player glass control. Must be applied AFTER
 * `.clip(shape)` and BEFORE the translucent fill. Does nothing when there is no video sample.
 */
@Composable
fun Modifier.videoGlassBackdrop(shape: Shape): Modifier {
    val source = LocalVideoGlassSource.current ?: return this
    if (!LocalLiquidGlass.current || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    val params = LocalLiquidGlassParams.current
    val is3d = LocalLiquidGlass3d.current
    val layer = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }

    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawWithCache {
            // Downscale the offscreen blur/shader pass (0.65x for 3D, 0.5x for standard) so GPU work & battery drain drop 58-75%
            // while keeping the blur creamy and Compose's specular borders/icons at full native resolution.
            val renderScale = if (is3d) 0.65f else 0.5f
            val invScale = 1f / renderScale
            val scaledW = (size.width * renderScale).coerceAtLeast(1f)
            val scaledH = (size.height * renderScale).coerceAtLeast(1f)
            val scaledIntSize = IntSize(scaledW.toInt().coerceAtLeast(1), scaledH.toInt().coerceAtLeast(1))
            val scaledDensity = Density(density * renderScale, fontScale)
            val effect = try {
                buildLiquidGlassRenderEffect(
                    w = scaledW,
                    h = scaledH,
                    density = scaledDensity.density,
                    shape = shape,
                    layoutDirection = layoutDirection,
                    densityObj = scaledDensity,
                    params = params,
                    is3d = is3d
                )
            } catch (_: Throwable) {
                null
            }
            // no effect at all (everything 0) = just draw the sharp video copy
            layer.renderEffect = effect?.asComposeRenderEffect()

            onDrawBehind {
                val frame = source.frame
                val b = source.bounds
                if (frame == null || b.width <= 1f || b.height <= 1f) return@onDrawBehind
                layer.alpha = (params.opacity / 100f).coerceIn(0f, 1f)
                val dar = source.ambienceDar
                layer.record(size = scaledIntSize) {
                    withTransform({
                        scale(renderScale, renderScale, pivot = Offset.Zero)
                        translate(left = b.left - origin.x, top = b.top - origin.y)
                    }) {
                        val bwPx = b.width
                        val bhPx = b.height
                        if (dar > 0.05f) {
                            // ---- Ambience: picture in the middle, mirrored edge colours in the bars (same idea as the glow behind the controls)
                            val fitW: Float
                            val fitH: Float
                            if (bwPx / bhPx > dar) { fitH = bhPx; fitW = bhPx * dar } else { fitW = bwPx; fitH = bwPx / dar }
                            val pl = (bwPx - fitW) / 2f
                            val pt = (bhPx - fitH) / 2f
                            val fw = frame.width
                            val fh = frame.height
                            // picture rectangle inside the sample (1 px inside, so no black seam pixel is picked up)
                            val sx = (pl / bwPx * fw).toInt() + 1
                            val sy = (pt / bhPx * fh).toInt() + 1
                            val sw = ((fitW / bwPx * fw).toInt() - 2).coerceAtLeast(2)
                            val sh = ((fitH / bhPx * fh).toInt() - 2).coerceAtLeast(2)
                            drawImage(
                                image = frame,
                                srcOffset = IntOffset(sx, sy),
                                srcSize = IntSize(sw, sh),
                                dstOffset = IntOffset(pl.toInt(), pt.toInt()),
                                dstSize = IntSize(fitW.toInt().coerceAtLeast(1), fitH.toInt().coerceAtLeast(1)),
                                filterQuality = FilterQuality.Medium
                            )
                            val sideBars = fitW < bwPx - 1.5f
                            for (bar in 0..1) {
                                val first = bar == 0
                                val x: Float
                                val y: Float
                                val w: Float
                                val h: Float
                                if (sideBars) {
                                    w = if (first) pl else bwPx - pl - fitW
                                    x = if (first) 0f else pl + fitW
                                    y = 0f; h = bhPx
                                } else {
                                    h = if (first) pt else bhPx - pt - fitH
                                    y = if (first) 0f else pt + fitH
                                    x = 0f; w = bwPx
                                }
                                if (w < 1.5f || h < 1.5f) continue
                                val srcOff: IntOffset
                                val srcSz: IntSize
                                if (sideBars) {
                                    val ssw = (w / fitW * sw).toInt().coerceIn(2, (sw / 2).coerceAtLeast(2))
                                    srcOff = IntOffset(if (first) sx else sx + sw - ssw, sy)
                                    srcSz = IntSize(ssw, sh)
                                } else {
                                    val ssh = (h / fitH * sh).toInt().coerceIn(2, (sh / 2).coerceAtLeast(2))
                                    srcOff = IntOffset(sx, if (first) sy else sy + sh - ssh)
                                    srcSz = IntSize(sw, ssh)
                                }
                                withTransform({
                                    if (sideBars) scale(-1f, 1f, pivot = Offset(x + w / 2f, y + h / 2f))
                                    else scale(1f, -1f, pivot = Offset(x + w / 2f, y + h / 2f))
                                }) {
                                    drawImage(
                                        image = frame,
                                        srcOffset = srcOff,
                                        srcSize = srcSz,
                                        dstOffset = IntOffset(x.toInt(), y.toInt()),
                                        dstSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)),
                                        filterQuality = FilterQuality.Medium
                                    )
                                }
                            }
                        } else {
                            drawImage(
                                image = frame,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(frame.width, frame.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(bwPx.toInt().coerceAtLeast(1), bhPx.toInt().coerceAtLeast(1)),
                                filterQuality = FilterQuality.Medium
                            )
                        }
                    }
                }
                withTransform({
                    scale(invScale, invScale, pivot = Offset.Zero)
                }) {
                    drawLayer(layer)
                }
            }
        }
}

private val sharedLensShader: RuntimeShader? by lazy(LazyThreadSafetyMode.NONE) { createLensShader(LENS_AGSL) }
private val sharedLens3dShader: RuntimeShader? by lazy(LazyThreadSafetyMode.NONE) { createLensShader(LENS_3D_AGSL) }

private fun createLensShader(code: String): RuntimeShader? {
    return try {
        RuntimeShader(code)
    } catch (_: Throwable) {
        null
    }
}
