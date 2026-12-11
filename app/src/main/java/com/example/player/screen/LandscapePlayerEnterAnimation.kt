package com.example.ui.screens

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.view.OrientationEventListener
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.example.ui.state.PlayerSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tracks the phone's physical landscape grip side in real time (even while HomeScreen is locked
 * to portrait) so the video player enters directly on the held side without any flip/spin.
 */
object DeviceGripTracker {
    /** +90f = normal landscape (camera left, ROTATION_90); -90f = reverse landscape (camera right, ROTATION_270). */
    var lastLandscapeRotationSign by mutableFloatStateOf(90f)
        private set

    var isPhysicallyLandscapeNow by mutableStateOf(false)
        private set

    private var listener: OrientationEventListener? = null
    private var refCount: Int = 0

    fun acquire(context: Context) {
        refCount++
        if (listener == null) {
            val appCtx = context.applicationContext
            listener = object : OrientationEventListener(appCtx) {
                override fun onOrientationChanged(orientation: Int) {
                    if (orientation == ORIENTATION_UNKNOWN) return
                    when (orientation) {
                        in 60..120 -> {
                            lastLandscapeRotationSign = -90f
                            isPhysicallyLandscapeNow = true
                        }
                        in 240..300 -> {
                            lastLandscapeRotationSign = 90f
                            isPhysicallyLandscapeNow = true
                        }
                        in 0..35, in 145..215, in 325..359 -> {
                            isPhysicallyLandscapeNow = false
                        }
                    }
                }
            }
        }
        try {
            if (listener?.canDetectOrientation() == true) {
                listener?.enable()
            }
        } catch (_: Throwable) {}
    }

    fun release() {
        refCount = (refCount - 1).coerceAtLeast(0)
        if (refCount == 0) {
            try { listener?.disable() } catch (_: Throwable) {}
        }
    }

    fun activityOrientationForSign(sign: Float): Int =
        if (sign < 0f) ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
}

/**
 * Geometry, timing, and easing constants for the landscape video player enter animation.
 * Kept centralized so margins, durations, and curves can be tweaked easily.
 */
object LandscapePlayerEnterDefaults {
    // Stage 1 card bounds (relative to screen dimensions)
    const val LEFT_MARGIN_FRACTION: Float = 0.05f
    const val RIGHT_MARGIN_FRACTION: Float = 0.05f
    const val TOP_MARGIN_FRACTION: Float = 0.20f
    const val BOTTOM_MARGIN_FRACTION: Float = 0.0f

    // Stage 1 vertical emergence: starts below the bottom edge (+105% of card height)
    const val INITIAL_TRANSLATE_Y_CARD_FRACTION: Float = 1.05f
    const val TOP_CORNER_RADIUS_DP: Float = 12f

    // Stage 1: slide up from the bottom (~350 ms, decelerate / ease-out)
    const val STAGE_1_DURATION_MS: Int = 350
    val STAGE_1_EASING: CubicBezierEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

    // Stage 2: expand to full screen (~80 ms delay after Stage 1, ~420 ms, ease-in-out)
    const val STAGE_2_DELAY_MS: Long = 80L
    const val STAGE_2_DURATION_MS: Int = 420
    val STAGE_2_EASING: CubicBezierEasing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)

    // Controls fade-in right as the card emerges from the bottom (visible during Stage 1 & 2)
    const val CONTROLS_EMERGE_FADE_MS: Int = 160
    val CONTROLS_EMERGE_EASING: CubicBezierEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

    // Dimming backdrop alpha behind the rising card (reveals margins & top corners cleanly)
    const val BACKDROP_SCRIM_START_ALPHA: Float = 0.55f
    const val BACKDROP_SCRIM_END_ALPHA: Float = 1.0f

    // Maximum wait if window is finishing an orientation switch when not using fake-landscape entry
    const val LANDSCAPE_WAIT_TIMEOUT_MS: Long = 450L

    // Total container enter duration (Stage 1 + delay + Stage 2 = 850 ms)
    val TOTAL_CONTAINER_DURATION_MS: Int
        get() = STAGE_1_DURATION_MS + STAGE_2_DELAY_MS.toInt() + STAGE_2_DURATION_MS
}

/**
 * Picks the exact landscape Compose rotation (+90f normal landscape, -90f reverse landscape)
 * matching the user's Settings choice or current physical grip side.
 */
internal fun resolveEntryLandscapeRotationSign(orientationSetting: String): Float {
    return when (orientationSetting.uppercase()) {
        "REVERSE_LANDSCAPE" -> -90f
        "LANDSCAPE" -> 90f
        else -> DeviceGripTracker.lastLandscapeRotationSign
    }
}

/**
 * Returns true when opening [video] with [playerSettings] from [currentOrientation]
 * will enter the player in landscape mode.
 */
internal fun willEnterPlayerInLandscape(
    video: VideoItem?,
    playerSettings: PlayerSettings,
    currentOrientation: Int
): Boolean {
    val mode = playerSettings.orientation.uppercase()
    if (mode == "LANDSCAPE" || mode == "REVERSE_LANDSCAPE" || mode == "SENSOR_LANDSCAPE") return true
    if (mode == "PORTRAIT" || mode == "REVERSE_PORTRAIT" || mode == "SENSOR_PORTRAIT") return false
    if (mode == "VIDEO") {
        val m = Regex("(\\d+)\\s*[x\u00D7]\\s*(\\d+)").find(video?.resolution.orEmpty())
        val w = m?.groupValues?.getOrNull(1)?.toLongOrNull()
        val h = m?.groupValues?.getOrNull(2)?.toLongOrNull()
        val videoIsWide = w != null && h != null && w > h
        return videoIsWide ||
            currentOrientation == Configuration.ORIENTATION_LANDSCAPE ||
            DeviceGripTracker.isPhysicallyLandscapeNow
    }
    // FREE / FULL_SENSOR: enters landscape if window or physical grip is landscape
    return currentOrientation == Configuration.ORIENTATION_LANDSCAPE ||
        DeviceGripTracker.isPhysicallyLandscapeNow
}

@Stable
internal class LandscapePlayerEnterState(
    val enabled: Boolean
) {
    val stage1Progress = Animatable(if (enabled) 0f else 1f)
    val stage2Progress = Animatable(if (enabled) 0f else 1f)
    val stage3ControlsAlpha = Animatable(if (enabled) 0f else 1f)

    var isWaitingForLandscape by mutableStateOf(enabled)
    var isEnterContainerFinished by mutableStateOf(!enabled)

    val isContainerAnimating: Boolean
        get() = enabled && !isEnterContainerFinished

    val isAnimating: Boolean
        get() = enabled && (isWaitingForLandscape || !isEnterContainerFinished || stage3ControlsAlpha.value < 0.999f)

    val backdropScrimAlpha: Float
        get() {
            if (!isContainerAnimating) return 1f
            val t = ((stage1Progress.value * 0.35f) + (stage2Progress.value * 0.65f)).coerceIn(0f, 1f)
            return LandscapePlayerEnterDefaults.BACKDROP_SCRIM_START_ALPHA +
                (LandscapePlayerEnterDefaults.BACKDROP_SCRIM_END_ALPHA - LandscapePlayerEnterDefaults.BACKDROP_SCRIM_START_ALPHA) * t
        }

    suspend fun snapFinished() {
        isWaitingForLandscape = false
        stage1Progress.snapTo(1f)
        stage2Progress.snapTo(1f)
        isEnterContainerFinished = true
        stage3ControlsAlpha.snapTo(1f)
    }
}

@Composable
internal fun rememberLandscapePlayerEnterState(
    sessionKey: Long,
    enabled: Boolean,
    isLandscape: Boolean
): LandscapePlayerEnterState {
    val state = remember(sessionKey) { LandscapePlayerEnterState(enabled = enabled) }
    val latestIsLandscape by rememberUpdatedState(isLandscape)

    LaunchedEffect(sessionKey) {
        if (!state.enabled) return@LaunchedEffect

        val waitStart = SystemClock.uptimeMillis()
        while (!latestIsLandscape &&
            (SystemClock.uptimeMillis() - waitStart) < LandscapePlayerEnterDefaults.LANDSCAPE_WAIT_TIMEOUT_MS
        ) {
            withFrameNanos { }
        }
        state.isWaitingForLandscape = false

        if (!latestIsLandscape) {
            state.snapFinished()
            return@LaunchedEffect
        }

        // Fade controls in cleanly right as the card emerges from the bottom so the saved
        // resume position, controls, and centered refresh spinner are visible during Stage 1 & 2.
        launch {
            state.stage3ControlsAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = LandscapePlayerEnterDefaults.CONTROLS_EMERGE_FADE_MS,
                    easing = LandscapePlayerEnterDefaults.CONTROLS_EMERGE_EASING
                )
            )
        }

        // Stage 1: slide card up from +105% below the bottom edge to 0
        state.stage1Progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = LandscapePlayerEnterDefaults.STAGE_1_DURATION_MS,
                easing = LandscapePlayerEnterDefaults.STAGE_1_EASING
            )
        )

        // Short pause before Stage 2 expand
        delay(LandscapePlayerEnterDefaults.STAGE_2_DELAY_MS)

        // Stage 2: expand margins (5%/5%/20% -> 0) and top corner radius (12dp -> 0) to full screen
        state.stage2Progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = LandscapePlayerEnterDefaults.STAGE_2_DURATION_MS,
                easing = LandscapePlayerEnterDefaults.STAGE_2_EASING
            )
        )
        state.isEnterContainerFinished = true
    }

    return state
}
