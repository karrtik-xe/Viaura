package com.example.ui.screens

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.state.VideoOpeningAnimation

/**
 * Side-card landscape entry: the phone is still portrait, the player is drawn landscape (rotated layer) and emerges from
 * the side the phone is tilted to (the edge that becomes the bottom once it is held landscape), then grows to full
 * screen. All values below are plain constants so they are easy to tweak.
 */
object LandscapeEntry {
    const val SIDE_MARGIN_FRACTION = 0.05f
    const val TOP_MARGIN_FRACTION = 0.20f
    const val START_CORNER_RADIUS_DP = 12f
    const val HIDDEN_OFFSET_FACTOR = 1.05f
    const val SLIDE_MS = 350
    const val GAP_MS = 80
    const val EXPAND_MS = 420
    const val CONTROLS_FADE_MS = 250
    /** Accelerometer x (m/s^2) below which the phone counts as "not tilted" and the setting decides the side. */
    const val TILT_DEADZONE = 1.5f
    /** Dim of the screen behind the card while it slides (0 = none, 1 = black). */
    const val SCRIM_DURING_SLIDE = 0.55f

    val SlideEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
    val ExpandEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    /** Total time of slide + gap + expand at speed 1 (controls fade comes after the hand-off). */
    const val TOTAL_MS = SLIDE_MS + GAP_MS + EXPAND_MS

    fun modeWantsLandscape(mode: String, videoIsWide: Boolean): Boolean {
        val m = mode.uppercase()
        return m == "LANDSCAPE" || m == "REVERSE_LANDSCAPE" || m == "SENSOR_LANDSCAPE" || (m == "VIDEO" && videoIsWide)
    }

    fun videoIsWide(video: VideoItem?): Boolean {
        val m = Regex("(\\d+)\\s*[x\u00D7]\\s*(\\d+)").find(video?.resolution.orEmpty())
        val w = m?.groupValues?.getOrNull(1)?.toLongOrNull()
        val h = m?.groupValues?.getOrNull(2)?.toLongOrNull()
        return w != null && h != null && w > h
    }

    /** Same decision for the screen transition (MainActivity) and the player, so they can never disagree. */
    fun willUseSideEntry(
        mode: String,
        video: VideoItem?,
        windowIsPortrait: Boolean,
        opening: VideoOpeningAnimation,
        miniPlayerActive: Boolean
    ): Boolean = video != null &&
        windowIsPortrait &&
        !miniPlayerActive &&
        opening == VideoOpeningAnimation.DEFAULT &&
        modeWantsLandscape(mode, videoIsWide(video))

    /** +90 = card comes from the phone's left edge (landscape, camera left); -90 = from the right edge. */
    fun chooseRotation(mode: String): Float {
        if (mode.uppercase() == "REVERSE_LANDSCAPE") return -90f
        return TiltSideTracker.preferredRotation() ?: 90f
    }
}

/** Clip of the entry card: margins and top corner radius shrink to 0 as [progress] goes 0 -> 1; bottom stays flush. */
class LandscapeEntryClip(private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val left = size.width * LandscapeEntry.SIDE_MARGIN_FRACTION * (1f - progress)
        val top = size.height * LandscapeEntry.TOP_MARGIN_FRACTION * (1f - progress)
        val radius = LandscapeEntry.START_CORNER_RADIUS_DP * density.density * (1f - progress)
        return Outline.Rounded(
            RoundRect(
                left = left, top = top, right = size.width - left, bottom = size.height,
                topLeftCornerRadius = CornerRadius(radius), topRightCornerRadius = CornerRadius(radius),
                bottomLeftCornerRadius = CornerRadius.Zero, bottomRightCornerRadius = CornerRadius.Zero
            )
        )
    }
}

/** Keeps the last accelerometer x so the entry knows which landscape side the phone is tilted to at tap time. */
object TiltSideTracker : SensorEventListener {
    @Volatile private var lastX = 0f
    @Volatile private var hasSample = false
    private var manager: SensorManager? = null

    fun start(context: Context) {
        if (manager != null) return
        val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        manager = sm
        try { sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL) } catch (_: Throwable) { manager = null }
    }

    fun stop() {
        try { manager?.unregisterListener(this) } catch (_: Throwable) {}
        manager = null
        hasSample = false
    }

    /** +90 when the left edge is lower (landscape with camera on the left), -90 for the right edge, null if unknown/flat. */
    fun preferredRotation(): Float? {
        if (!hasSample) return null
        return when {
            lastX > LandscapeEntry.TILT_DEADZONE -> 90f
            lastX < -LandscapeEntry.TILT_DEADZONE -> -90f
            else -> null
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        lastX = lastX * 0.5f + event.values[0] * 0.5f
        hasSample = true
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
