package com.example.player.enter

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.background
import kotlinx.coroutines.delay
import kotlin.math.min

/**
 * Landscape "enter" animation. The phone stays PORTRAIT while it runs: the landscape player is drawn turned by
 * 90 degrees (see VideoPlayerScreenHost "Seamless landscape entry"), so its landscape bottom is the LEFT / RIGHT
 * edge of the phone, and the card comes in from that edge.
 *
 *  Stage 1: card (5% side margins, 20% top margin, rounded top corners) slides in from the edge.
 *  Stage 2: after a short delay it expands to full screen (margins and corner radius -> 0).
 *  Stage 3: the real window rotates to landscape (no system animation) and the controls fade in once.
 *
 * Only transforms and one clip are animated (GPU, no re-layout, the video is never stretched).
 * All values are constants: tweak them here.
 */
object LandscapeEnterSpec {
    const val SIDE_MARGIN_FRACTION = 0.05f      // of the landscape width, each side
    const val TOP_MARGIN_FRACTION = 0.20f       // of the landscape height
    const val START_CORNER_DP = 12f             // top corners only
    const val START_TRANSLATE_FRACTION = 1.05f  // fully outside the screen

    const val SLIDE_DURATION_MS = 350
    val SlideEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

    const val EXPAND_DELAY_MS = 80
    const val EXPAND_DURATION_MS = 420
    val ExpandEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    const val CONTROLS_FADE_MS = 250
    val ControlsEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

    /** The page behind the card is dimmed a little while the card comes in. */
    const val BACKDROP_DIM = 0.35f

    /** Stage 1 + delay + stage 2, before the speed setting is applied. */
    const val SLIDE_AND_EXPAND_MS = SLIDE_DURATION_MS + EXPAND_DELAY_MS + EXPAND_DURATION_MS

    private fun scaled(base: Int, speed: Float): Int = (base / speed.coerceIn(0.25f, 2f)).toInt().coerceIn(0, 1400)
    fun slideMs(speed: Float) = scaled(SLIDE_DURATION_MS, speed)
    fun expandMs(speed: Float) = scaled(EXPAND_DURATION_MS, speed)
    fun delayMs(speed: Float): Long = (EXPAND_DELAY_MS / speed.coerceIn(0.25f, 2f)).toLong()
    fun controlsMs(speed: Float) = scaled(CONTROLS_FADE_MS, speed)
    fun totalMs(speed: Float) = slideMs(speed) + delayMs(speed).toInt() + expandMs(speed)

    /** True when a "1920x1080"-style resolution text is wider than tall. */
    fun isWide(resolution: String?): Boolean {
        val m = Regex("(\\d+)\\s*[x\u00D7]\\s*(\\d+)").find(resolution.orEmpty())
        val w = m?.groupValues?.getOrNull(1)?.toLongOrNull()
        val h = m?.groupValues?.getOrNull(2)?.toLongOrNull()
        return w != null && h != null && w > h
    }

    /**
     * Whether a player that is about to open should use this entry. Only when the player will be landscape while
     * the window is still portrait, and the video opening animation is the default one.
     */
    fun wanted(orientationMode: String, videoIsWide: Boolean, windowIsPortrait: Boolean, defaultOpening: Boolean): Boolean {
        if (!windowIsPortrait || !defaultOpening) return false
        return when (orientationMode.uppercase()) {
            "LANDSCAPE", "REVERSE_LANDSCAPE", "SENSOR_LANDSCAPE" -> true
            "VIDEO" -> videoIsWide
            else -> false
        }
    }
}

/** Animation progress of the landscape entry. 0 -> 1 for each stage. */
@Stable
class LandscapeEnterState {
    val slide = Animatable(0f)
    val expand = Animatable(0f)
    /** Alpha of the player controls. 1 whenever this entry is not running. */
    val controls = Animatable(1f)

    /** Runs stage 1 and stage 2. */
    suspend fun playSlideAndExpand(speed: Float) {
        slide.animateTo(1f, tween(LandscapeEnterSpec.slideMs(speed), easing = LandscapeEnterSpec.SlideEasing))
        delay(LandscapeEnterSpec.delayMs(speed))
        expand.animateTo(1f, tween(LandscapeEnterSpec.expandMs(speed), easing = LandscapeEnterSpec.ExpandEasing))
    }

    /** Stage 3: the controls fade in once. */
    suspend fun fadeInControls(speed: Float) {
        controls.animateTo(1f, tween(LandscapeEnterSpec.controlsMs(speed), easing = LandscapeEnterSpec.ControlsEasing))
    }
}

private class CardClipShape(private val e: Float) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val left = size.width * LandscapeEnterSpec.SIDE_MARGIN_FRACTION * (1f - e)
        val top = size.height * LandscapeEnterSpec.TOP_MARGIN_FRACTION * (1f - e)
        val r = LandscapeEnterSpec.START_CORNER_DP * density.density * (1f - e)
        // Bottom edge sits below the layer so the square bottom corners are never visible.
        return Outline.Rounded(
            RoundRect(
                rect = Rect(left, top, size.width - left, size.height),
                topLeft = CornerRadius(r), topRight = CornerRadius(r),
                bottomRight = CornerRadius.Zero, bottomLeft = CornerRadius.Zero
            )
        )
    }
}

/**
 * Put on the (already turned) landscape scene while the entry runs. Local space = landscape, so "down" is the
 * landscape bottom. Order inside: clip + slide layer -> black card -> uniform scale of the picture.
 */
fun Modifier.landscapeEnterCard(state: LandscapeEnterState): Modifier = this
    .graphicsLayer {
        val e = state.expand.value
        val top = size.height * LandscapeEnterSpec.TOP_MARGIN_FRACTION * (1f - e)
        val cardH = size.height - top
        translationY = (1f - state.slide.value) * LandscapeEnterSpec.START_TRANSLATE_FRACTION * cardH
        shape = CardClipShape(e)
        clip = true
    }
    .background(Color.Black)
    .graphicsLayer {
        // The picture fits inside the card (never stretched): uniform scale, centred in the card.
        val e = state.expand.value
        val side = LandscapeEnterSpec.SIDE_MARGIN_FRACTION * (1f - e)
        val topF = LandscapeEnterSpec.TOP_MARGIN_FRACTION * (1f - e)
        val s = min(1f - 2f * side, 1f - topF)
        scaleX = s
        scaleY = s
        transformOrigin = TransformOrigin.Center
        translationY = size.height * topF / 2f
    }
