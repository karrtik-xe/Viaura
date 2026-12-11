package com.example.ui.screens

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.example.ui.state.PlayerSettings
import kotlinx.coroutines.delay

/**
 * Geometry, timing, and easing constants for the 3-stage landscape video player enter animation.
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

    // Stage 3: fade in player controls after expand finishes (~250 ms)
    const val STAGE_3_CONTROLS_FADE_MS: Int = 250
    val STAGE_3_CONTROLS_EASING: CubicBezierEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

    // Dimming backdrop alpha behind the rising card (reveals margins & top corners cleanly)
    const val BACKDROP_SCRIM_START_ALPHA: Float = 0.55f
    const val BACKDROP_SCRIM_END_ALPHA: Float = 1.0f

    // Maximum wait for the window to complete portrait -> landscape switch before running Stage 1
    const val LANDSCAPE_WAIT_TIMEOUT_MS: Long = 500L

    // Total container enter duration (Stage 1 + delay + Stage 2 = 850 ms)
    val TOTAL_CONTAINER_DURATION_MS: Int
        get() = STAGE_1_DURATION_MS + STAGE_2_DELAY_MS.toInt() + STAGE_2_DURATION_MS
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
        return videoIsWide || currentOrientation == Configuration.ORIENTATION_LANDSCAPE
    }
    // FULL_SENSOR / AUTO: enters landscape if the window is already landscape
    return currentOrientation == Configuration.ORIENTATION_LANDSCAPE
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

        // Wait until the window settles into landscape so Stage 1 runs cleanly in landscape coordinates.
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

        // Stage 3: fade in player controls once expand completes
        state.stage3ControlsAlpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = LandscapePlayerEnterDefaults.STAGE_3_CONTROLS_FADE_MS,
                easing = LandscapePlayerEnterDefaults.STAGE_3_CONTROLS_EASING
            )
        )
    }

    return state
}
