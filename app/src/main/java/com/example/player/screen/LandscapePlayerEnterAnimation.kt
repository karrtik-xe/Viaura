package com.example.ui.screens

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.view.OrientationEventListener
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.ui.state.PlayerSettings
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Tracks the phone's physical landscape grip side in real time (even while HomeScreen is locked
 * to portrait) so the video player opens directly on the held side and flips between opposite
 * landscape sides smoothly without an OS rotation flick.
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
        } catch (_: Throwable) {
        }
    }

    fun release() {
        refCount = (refCount - 1).coerceAtLeast(0)
        if (refCount == 0) {
            try {
                listener?.disable()
            } catch (_: Throwable) {
            }
        }
    }

    fun activityOrientationForSign(sign: Float): Int =
        if (sign < 0f) ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
}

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

    // Stage 1 vertical emergence: starts fully below the bottom edge (+105% of card height)
    const val INITIAL_TRANSLATE_Y_CARD_FRACTION: Float = 1.05f
    const val TOP_CORNER_RADIUS_DP: Float = 12f
    const val CARD_EDGE_BORDER_ALPHA: Float = 0.10f

    // Stage 1: slide up from the bottom (~350 ms, decelerate / ease-out)
    const val STAGE_1_DURATION_MS: Int = 350
    val STAGE_1_EASING: CubicBezierEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

    // Stage 2: expand to full screen (~80 ms delay after Stage 1, ~420 ms, ease-in-out)
    const val STAGE_2_DELAY_MS: Long = 80L
    const val STAGE_2_DURATION_MS: Int = 420
    val STAGE_2_EASING: CubicBezierEasing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)

    // Stage 3: fade in player controls after expand finishes (~250 ms)
    const val STAGE_3_CONTROLS_FADE_MS: Int = 250
    val STAGE_3_EASING: CubicBezierEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

    // Maximum wait while Android switches the window to the held landscape orientation via JUMPCUT
    const val LANDSCAPE_WAIT_TIMEOUT_MS: Long = 650L
}

/**
 * Resolves which landscape side (+90f normal vs -90f reverse) the player should enter on,
 * matching the side the user is physically holding unless locked to a specific side.
 */
internal fun resolveEntryLandscapeRotationSign(requestedMode: String): Float =
    when (requestedMode.uppercase()) {
        "REVERSE_LANDSCAPE" -> -90f
        "LANDSCAPE" -> 90f
        else -> DeviceGripTracker.lastLandscapeRotationSign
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
    isLandscape: Boolean,
    animationSpeed: Float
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
        if (latestIsLandscape) {
            // One extra frame so the real landscape window bounds are committed before Stage 1 starts.
            withFrameNanos { }
        }
        state.isWaitingForLandscape = false

        if (!latestIsLandscape) {
            state.snapFinished()
            return@LaunchedEffect
        }

        val speed = animationSpeed.coerceIn(0.25f, 2.0f)
        val scaleMs = { base: Int -> (base / speed).roundToInt().coerceIn(0, 1400) }
        val scaleDelay = { base: Long -> (base / speed).toLong().coerceIn(0L, 400L) }

        // Stage 1: slide card up from +105% below the bottom edge to 0 (~350 ms, ease-out)
        state.stage1Progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = scaleMs(LandscapePlayerEnterDefaults.STAGE_1_DURATION_MS),
                easing = LandscapePlayerEnterDefaults.STAGE_1_EASING
            )
        )

        // Short pause before Stage 2 expand (~80 ms)
        delay(scaleDelay(LandscapePlayerEnterDefaults.STAGE_2_DELAY_MS))

        // Stage 2: expand margins (5%/5%/20% -> 0) and top corner radius (12dp -> 0) to full screen (~420 ms)
        state.stage2Progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = scaleMs(LandscapePlayerEnterDefaults.STAGE_2_DURATION_MS),
                easing = LandscapePlayerEnterDefaults.STAGE_2_EASING
            )
        )
        state.isEnterContainerFinished = true

        // Stage 3: fade in player controls (~250 ms) after the expand finishes
        state.stage3ControlsAlpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = scaleMs(LandscapePlayerEnterDefaults.STAGE_3_CONTROLS_FADE_MS),
                easing = LandscapePlayerEnterDefaults.STAGE_3_EASING
            )
        )
    }

    return state
}

/**
 * Computes the uniform scale factor applied to the full-screen video container so the video
 * keeps playing with zero stretch and zero SurfaceView re-creation while the card expands.
 */
internal fun computeLandscapeEnterUniformScale(
    state: LandscapePlayerEnterState,
    isExitingPlayer: Boolean
): Float {
    if (!state.isContainerAnimating || isExitingPlayer) return 1f
    val inv2 = (1f - state.stage2Progress.value).coerceIn(0f, 1f)
    val wFrac = 1f - (LandscapePlayerEnterDefaults.LEFT_MARGIN_FRACTION + LandscapePlayerEnterDefaults.RIGHT_MARGIN_FRACTION) * inv2
    val hFrac = 1f - (LandscapePlayerEnterDefaults.TOP_MARGIN_FRACTION + LandscapePlayerEnterDefaults.BOTTOM_MARGIN_FRACTION) * inv2
    return minOf(wFrac, hFrac).coerceIn(0.1f, 1f)
}

/**
 * Hardware-friendly Modifier for the emerging landscape player card (Stage 1 slide-up + Stage 2 expand).
 * Uses fixed card layout bounds + GPU `graphicsLayer` translation/clip so the bottom edge remains flush
 * with the screen bottom and no layout jank occurs.
 */
internal fun androidx.compose.foundation.layout.BoxScope.landscapeEnterCardModifier(
    state: LandscapePlayerEnterState,
    isExitingPlayer: Boolean,
    screenWidthPx: Float,
    screenHeightPx: Float
): Modifier {
    val active = (state.isWaitingForLandscape || state.isContainerAnimating) && !isExitingPlayer
    if (!active) return Modifier.fillMaxSize()

    val s1 = if (state.isWaitingForLandscape) 0f else state.stage1Progress.value.coerceIn(0f, 1f)
    val s2 = if (state.isWaitingForLandscape) 0f else state.stage2Progress.value.coerceIn(0f, 1f)
    val inv2 = (1f - s2).coerceIn(0f, 1f)

    val leftPx = screenWidthPx * LandscapePlayerEnterDefaults.LEFT_MARGIN_FRACTION * inv2
    val rightPx = screenWidthPx * LandscapePlayerEnterDefaults.RIGHT_MARGIN_FRACTION * inv2
    val topPx = screenHeightPx * LandscapePlayerEnterDefaults.TOP_MARGIN_FRACTION * inv2
    val bottomPx = screenHeightPx * LandscapePlayerEnterDefaults.BOTTOM_MARGIN_FRACTION * inv2

    val cardW = (screenWidthPx - leftPx - rightPx).roundToInt().coerceAtLeast(1)
    val cardH = (screenHeightPx - topPx - bottomPx).roundToInt().coerceAtLeast(1)
    val translateYPx = (1f - s1) * LandscapePlayerEnterDefaults.INITIAL_TRANSLATE_Y_CARD_FRACTION * cardH
    val topCornerDp = (LandscapePlayerEnterDefaults.TOP_CORNER_RADIUS_DP * inv2).dp
    val cardShape = RoundedCornerShape(
        topStart = topCornerDp,
        topEnd = topCornerDp,
        bottomStart = 0.dp,
        bottomEnd = 0.dp
    )
    val borderAlpha = (LandscapePlayerEnterDefaults.CARD_EDGE_BORDER_ALPHA * inv2).coerceIn(0f, 1f)

    return Modifier
        .align(Alignment.TopStart)
        .layout { measurable, _ ->
            val placeable = measurable.measure(Constraints.fixed(cardW, cardH))
            layout(cardW, cardH) {
                placeable.place(0, 0)
            }
        }
        .graphicsLayer {
            translationX = leftPx
            translationY = topPx + translateYPx
            alpha = if (state.isWaitingForLandscape) 0f else 1f
            clip = true
            shape = cardShape
        }
        .background(Color.Black)
        .then(
            if (borderAlpha > 0.005f) {
                Modifier.border(1.dp, Color.White.copy(alpha = borderAlpha), cardShape)
            } else {
                Modifier
            }
        )
}
