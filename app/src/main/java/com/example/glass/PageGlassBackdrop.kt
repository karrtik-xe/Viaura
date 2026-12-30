package com.example.ui.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import com.example.ui.theme.isAppInDarkTheme

/*
 * Video-player Liquid Glass for screens made of normal Compose content (manga reader).
 * Feature: Liquid Glass. Entry point: VideoFrameGlassBackdrop.kt (videoGlassBackdrop) delegates here.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

/** Set by a screen whose glass controls should blur its own content (recorded with liquidBackdropSource). */
val LocalPageGlassBackdrop = compositionLocalOf<LiquidBackdropState?> { null }

@Composable
internal fun Modifier.pageGlassBackdrop(state: LiquidBackdropState, shape: Shape): Modifier {
    if (!LocalLiquidGlass.current || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    val params = LocalLiquidGlassParams.current
    val isDark = isAppInDarkTheme()
    val layer = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }

    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawWithCache {
            // a quarter-size copy gives the same soft look as the player's low resolution video sample, and is cheap
            val k = 0.25f
            val small = IntSize(
                (size.width * k).toInt().coerceAtLeast(1),
                (size.height * k).toInt().coerceAtLeast(1)
            )
            val smallDensity = Density(density * k, fontScale)
            val effect = try {
                buildLiquidGlassRenderEffect(
                    w = small.width.toFloat(),
                    h = small.height.toFloat(),
                    density = smallDensity.density,
                    shape = shape,
                    layoutDirection = layoutDirection,
                    densityObj = smallDensity,
                    // manga text is high contrast: keep a minimum blur so it never competes with the icons
                    params = params.copy(blur = params.blur.coerceAtLeast(60f)),
                    blurScale = 1.4f
                )
            } catch (_: Throwable) {
                null
            }
            layer.renderEffect = effect?.asComposeRenderEffect()
            // white pages need a little extra wash so the player icon colours stay readable
            val wash = if (isDark) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.18f)

            onDrawBehind {
                if (state.isRecording || size.width < 2f || size.height < 2f) return@onDrawBehind
                try {
                    layer.record(size = small) {
                        withTransform({
                            scale(k, k, pivot = Offset.Zero)
                            translate(left = state.origin.x - origin.x, top = state.origin.y - origin.y)
                        }) {
                            drawLayer(state.layer)
                        }
                    }
                    withTransform({ scale(1f / k, 1f / k, pivot = Offset.Zero) }) {
                        drawLayer(layer)
                    }
                    drawRect(wash)
                } catch (_: Throwable) {
                }
            }
        }
}
