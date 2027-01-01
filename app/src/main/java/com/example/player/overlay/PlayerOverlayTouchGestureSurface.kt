package com.example.ui.screens

import androidx.compose.foundation.layout.BoxScope
import com.example.ui.components.SeekIcon
import android.media.AudioManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Pause
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputChange
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import com.example.util.AppHaptics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full-screen touch gesture box handling single/double tap, hold-to-speed, brightness/volume drags, pinch zoom, swipe seek, and subtitle drag.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

private enum class GestureLockMode {
    NONE,
    BRIGHTNESS,
    VOLUME,
    SEEK,
    PINCH_ZOOM,
    HOLD_SPEED,
    SUBTITLE_DRAG,
    SUBTITLE_SEEK
}

@Composable
internal fun BoxScope.PlayerOverlayTouchGestureSurface(
    props: VideoPlayerOverlayProps,
    state: VideoPlayerOverlayState
) {
        val subtitleAiBridge by androidx.compose.runtime.rememberUpdatedState(LocalSubtitleAiOverlayState.current)
        // -------------------------------------------------------------
        // DEDICATED BACKGROUND GESTURE SURFACE
        // Sits behind controls; unconsumed touches on the video surface
        // trigger swipe/brightness/volume/seek gestures, double-tap, and single-tap.
        // -------------------------------------------------------------
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(
                    props.enableDoubleTap, props.doubleTapSeekSeconds, props.doubleTapSeekAreaWidthPercent, props.doubleTapLeftAction,
                    props.doubleTapCenterAction, props.doubleTapRightAction, props.enableSingleTap, props.singleTapSeekSeconds,
                    props.singleTapSeekAreaWidthPercent, props.singleTapLeftAction, props.singleTapCenterAction, props.singleTapRightAction,
                    props.singleTapCenterGesture, props.brightnessGesturesEnabled, props.volumeGesturesEnabled, props.swapVolumeBrightnessGestures,
                    props.pinchToZoomEnabled, props.pinchToZoomSubtitlesEnabled, props.horizontalSwipeToSeekEnabled,
                    props.swipeUpCenterForPlaylistEnabled, props.horizontalSwipeSensitivity, props.holdMultiSpeedEnabled,
                    props.holdSpeedMultiplier, props.holdDragMovesSubtitlesEnabled, props.swipeOnSubtitleSeeksCuesEnabled
                ) {
                    var lastTapTimestamp = 0L
                    var lastTapX = 0f
                    var lastTapY = 0f
                    var pendingSingleTapJob: Job? = null

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        if (state.updatedAnyDialogOpen) return@awaitEachGesture

                        if (state.updatedIsScreenLocked) {
                            val startPos = down.position
                            var isLongPressTriggered = false
                            var movedFar = false
                            var upChange: PointerInputChange? = null

                            try {
                                withTimeout(700L) {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        val dx = kotlin.math.abs(change.position.x - startPos.x)
                                        val dy = kotlin.math.abs(change.position.y - startPos.y)
                                        if (dx > 30f || dy > 30f) {
                                            movedFar = true
                                        }
                                        if (!change.pressed) {
                                            upChange = change
                                            break
                                        }
                                    }
                                }
                            } catch (_: TimeoutCancellationException) {
                                if (!movedFar) {
                                    isLongPressTriggered = true
                                    state.isScreenLocked = false
                                    state.areControlsVisible = true
                                    state.lastInteractionTime = System.currentTimeMillis()
                                    state.updatedNotifyAction("Screen unlocked")
                                }
                            }

                            val released = upChange
                            if (isLongPressTriggered) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    change.consume()
                                    if (!change.pressed) break
                                }
                            } else if (released != null && !movedFar && !released.isConsumed) {
                                released.consume()
                                if (state.updatedLockScreenSingleTapPlayPause) {
                                    // Single tap anywhere toggles between Pause and Play
                                    state.updatedHandlePlayPauseToggle()
                                    // Make the unlock icon appear briefly (auto-hides after 2.5s)
                                    state.areControlsVisible = true
                                    state.lastInteractionTime = System.currentTimeMillis()
                                } else {
                                    // Pure lock mode: do not touch playback; only show/hide the unlock pill
                                    state.areControlsVisible = !state.areControlsVisible
                                    if (state.areControlsVisible) {
                                        state.lastInteractionTime = System.currentTimeMillis()
                                    }
                                }
                            }

                            return@awaitEachGesture
                        }

                        val startPos = down.position
                        val startTime = System.currentTimeMillis()
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val curVW = state.updatedVideoWidth
                        val curVH = state.updatedVideoHeight
                        val videoAspect = if (curVW > 0 && curVH > 0) curVW.toFloat() / curVH.toFloat() else 16f / 9f
                        val curAsp = state.updatedAspectRatioMode
                        val videoRect: Rect = when (curAsp) {
                            AspectRatioMode.FIT -> {
                                val containerAspect = w / h
                                if (videoAspect > containerAspect) {
                                    val renderedH = w / videoAspect
                                    val top = (h - renderedH) / 2f
                                    Rect(0f, top, w, top + renderedH)
                                } else {
                                    val renderedW = h * videoAspect
                                    val left = (w - renderedW) / 2f
                                    Rect(left, 0f, left + renderedW, h)
                                }
                            }
                            AspectRatioMode.ORIGINAL -> {
                                val renderedW = if (curVW > 0) curVW.toFloat().coerceAtMost(w) else w
                                val renderedH = if (curVH > 0) curVH.toFloat().coerceAtMost(h) else h
                                val left = (w - renderedW) / 2f
                                val top = (h - renderedH) / 2f
                                Rect(left, top, left + renderedW, top + renderedH)
                            }
                            else -> Rect(0f, 0f, w, h)
                        }

                        val isStartInsideVideo = startPos.x in videoRect.left..videoRect.right && startPos.y in videoRect.top..videoRect.bottom
                        // Approximate on-screen band of the primary (bottom) and secondary (top) subtitle text.
                        // xe sub-pos: 0 = top, 50 = middle, 99.5 = bottom of the video.
                        val subBottomY = videoRect.top + videoRect.height * (state.updatedSubtitlePosition.coerceIn(0f, 150f) / 100f) - videoRect.height * 0.02f
                        val subBandTop = subBottomY - videoRect.height * 0.20f * state.updatedSubtitleScale.coerceIn(0.5f, 1.6f)
                        val subBandBottom = subBottomY + videoRect.height * 0.07f
                        val startedOnPrimarySubtitle = state.updatedHasActiveSubtitle && isStartInsideVideo && startPos.y in subBandTop..subBandBottom

                        val secPos = subtitleAiBridge.secondarySubtitlePosition.coerceIn(0f, 50f)
                        val secCenterY = videoRect.top + videoRect.height * (secPos / 100f)
                        val secBandTop = (secCenterY - videoRect.height * 0.08f).coerceAtLeast(videoRect.top)
                        val secBandBottom = (secCenterY + videoRect.height * 0.14f).coerceAtMost(videoRect.top + videoRect.height * 0.56f)
                        val startedOnSecondarySubtitle = subtitleAiBridge.hasSecondarySubtitle &&
                            isStartInsideVideo &&
                            !startedOnPrimarySubtitle &&
                            startPos.y in secBandTop..secBandBottom

                        val startedOnSubtitle = startedOnPrimarySubtitle || startedOnSecondarySubtitle
                        val draggingSecondary = startedOnSecondarySubtitle
                        val subtitleDragEnabled = props.holdDragMovesSubtitlesEnabled && startedOnSubtitle
                        val subtitleSeekEnabled = props.swipeOnSubtitleSeeksCuesEnabled && startedOnPrimarySubtitle
                        val subtitleSeekStepPx = 72.dp.toPx()
                        val subtitleVideoH = videoRect.height.coerceAtLeast(1f)
                        var subtitleDragStartPos = if (draggingSecondary) secPos else state.updatedSubtitlePosition
                        var subtitleDragLastPos = subtitleDragStartPos
                        var subtitleDragMoved = false
                        var subtitleSeekSteps = 0
                        // Everything under the progress slider counts as "below the seek bar". Falls back to the
                        // bottom ~14% of the screen while the slider's position is not known yet.
                        val seekBarBottomY = state.scrubberBottomPx
                        val startedBelowSeekBar = if (seekBarBottomY > 0f) startPos.y >= seekBarBottomY - 4f else startPos.y >= h * 0.86f
                        val leftBoundary = videoRect.left + videoRect.width * 0.35f
                        val rightBoundary = videoRect.right - videoRect.width * 0.35f
                        val isStartInLeft = startPos.x < leftBoundary
                        val isStartInRight = startPos.x > rightBoundary
                        val isStartInCenter = startPos.x in leftBoundary..rightBoundary

                        val initialBrightness = state.hudBrightnessValue
                        val initialVolumePercent = state.hudVolumePercent
                        val initialSeekPosition = state.updatedCurrentPositionMs
                        var totalDragY = 0f
                        var totalDragX = 0f
                        var lockMode = GestureLockMode.NONE
                        var lastHapticSeekSec = -1L
                        var lastHapticVolumeStep = -1
                        var lastHapticBrightnessStep = -1
                        var isPinching = false
                        var pinchInitialDistance = 0f
                        var pinchInitialVideoZoom = state.updatedVideoZoomScale
                        var pinchInitialSubtitleScale = state.updatedSubtitleScale
                        var holdJob: Job? = null

                        if (props.holdMultiSpeedEnabled && isStartInsideVideo && !subtitleDragEnabled) {
                            holdJob = state.coroutineScope.launch {
                                delay(450L)
                                if (lockMode == GestureLockMode.NONE && !state.updatedIsScreenLocked) {
                                    lockMode = GestureLockMode.HOLD_SPEED
                                    state.holdOriginalSpeed = state.updatedPlaybackSpeed
                                    state.holdSpeedValue = props.holdSpeedMultiplier.coerceIn(1.1, 4.0)
                                    state.isHoldSpeedActive = true
                                    state.updatedOnSpeedChange(state.holdSpeedValue)
                                    if (props.dynamicSpeedOverlayEnabled) state.notifyAction("${String.format(java.util.Locale.US, "%.2f", state.holdSpeedValue)}x")
                                }
                            }
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val changes = event.changes
                                val change = changes.firstOrNull { it.id == down.id } ?: break

                                val pressedCount = changes.count { it.pressed }
                                if (pressedCount >= 2 && props.pinchToZoomEnabled) {
                                    holdJob?.cancel()
                                    state.isSwipeSeekingActive = false
                                    lockMode = GestureLockMode.PINCH_ZOOM
                                    val active = changes.filter { it.pressed }.take(2)
                                    val p1 = active[0].position
                                    val p2 = active[1].position
                                    val distance = kotlin.math.hypot((p1.x - p2.x).toDouble(), (p1.y - p2.y).toDouble()).toFloat().coerceAtLeast(1f)
                                    if (!isPinching) {
                                        isPinching = true
                                        pinchInitialDistance = distance
                                        pinchInitialVideoZoom = state.updatedVideoZoomScale
                                        pinchInitialSubtitleScale = state.updatedSubtitleScale
                                        state.isPinchZoomingActive = true
                                        state.updatedOnPinchZoomActiveChange(true)
                                    }
                                    val ratio = (distance / pinchInitialDistance).coerceIn(0.20f, 5.5f)
                                    if (props.pinchToZoomSubtitlesEnabled && state.updatedHasActiveSubtitle && (startedOnSubtitle || startPos.y > h * 0.62f)) {
                                        state.updatedOnSubtitleScaleChange((pinchInitialSubtitleScale * ratio).coerceIn(0.5f, 3.0f))
                                    } else {
                                        state.updatedOnVideoZoomChange((pinchInitialVideoZoom * ratio).coerceIn(0.75f, 4.0f))
                                        if (props.showZoomLevelFeedback) state.showPinchZoomHud = true
                                    }
                                    changes.forEach { it.consume() }
                                    continue
                                } else if (isPinching) {
                                    isPinching = false
                                    state.isPinchZoomingActive = false
                                    state.updatedOnPinchZoomActiveChange(false)
                                }

                                if (!change.pressed) {
                                    holdJob?.cancel()
                                    if (state.isHoldSpeedActive) {
                                        state.updatedOnSpeedChange(state.holdOriginalSpeed)
                                        state.isHoldSpeedActive = false
                                    }
                                    state.isAdjustingBrightness = false
                                    state.isAdjustingVolume = false
                                    if (lockMode != GestureLockMode.NONE) {
                                        state.hudLastInteractedTime = System.currentTimeMillis()
                                    } else if (!change.isConsumed) {
                                        // Tap or Double-Tap processing
                                        val elapsed = System.currentTimeMillis() - startTime
                                        val dx = kotlin.math.abs(change.position.x - startPos.x)
                                        val dy = kotlin.math.abs(change.position.y - startPos.y)

                                        if (elapsed < 350 && dx < 24f && dy < 24f) {
                                            val now = System.currentTimeMillis()
                                            val timeDiff = now - lastTapTimestamp
                                            val distX = kotlin.math.abs(change.position.x - lastTapX)
                                            val distY = kotlin.math.abs(change.position.y - lastTapY)
                                            val tapX = change.position.x
                                            val tapY = change.position.y

                                            // Horizontal split of the whole screen: left | center | right (default 30% | 40% | 30%).
                                            // Returns -1 for left, 0 for center, 1 for right.
                                            fun zoneOf(areaPercent: Int): Int {
                                                val edge = w * (areaPercent.coerceIn(10, 50) / 100f)
                                                return if (tapX < edge) -1 else if (tapX > w - edge) 1 else 0
                                            }

                                            // Runs a configured tap action. Seek actions play the SeekIcon animation on their own side,
                                            // PLAY_PAUSE / NONE never seek, so the center zone can no longer skip 10 seconds by accident.
                                            fun runTapAction(action: String, seekSecRaw: Int, atTime: Long) {
                                                val seekSec = if (seekSecRaw > 0) seekSecRaw else 10
                                                when (action) {
                                                    "SEEK_BACK" -> {
                                                        AppHaptics.performGestureThreshold(state.view, state.haptic)
                                                        state.currentSeekFeedbackSeconds = seekSec
                                                        state.updatedOnSeekTo((state.updatedCurrentPositionMs - seekSec * 1000L).coerceAtLeast(0L))
                                                        state.seekLeftTrigger++
                                                        state.showDoubleTapSeekLeft = true
                                                    }
                                                    "SEEK_FORWARD" -> {
                                                        AppHaptics.performGestureThreshold(state.view, state.haptic)
                                                        state.currentSeekFeedbackSeconds = seekSec
                                                        state.updatedOnSeekTo((state.updatedCurrentPositionMs + seekSec * 1000L).coerceAtMost(state.updatedDurationMs))
                                                        state.seekRightTrigger++
                                                        state.showDoubleTapSeekRight = true
                                                    }
                                                    "PLAY_PAUSE" -> {
                                                        AppHaptics.performGestureThreshold(state.view, state.haptic)
                                                        props.onPlayPauseToggle()
                                                    }
                                                    else -> return
                                                }
                                                if (state.areControlsVisible) {
                                                    state.lastInteractionTime = atTime
                                                }
                                            }

                                            val doubleAction = if (!props.enableDoubleTap) "NONE" else when (zoneOf(props.doubleTapSeekAreaWidthPercent)) {
                                                -1 -> props.doubleTapLeftAction
                                                1 -> props.doubleTapRightAction
                                                else -> props.doubleTapCenterAction
                                            }
                                            val isDoubleTap = doubleAction != "NONE" && (timeDiff in 30..280) && distX < 80f && distY < 80f

                                            if (isDoubleTap) {
                                                lastTapTimestamp = 0L
                                                pendingSingleTapJob?.cancel()
                                                pendingSingleTapJob = null
                                                runTapAction(doubleAction, props.doubleTapSeekSeconds, now)
                                            } else {
                                                lastTapTimestamp = now
                                                lastTapX = tapX
                                                lastTapY = tapY

                                                // Single tap action configured for this horizontal zone (only when Single Tap is enabled)
                                                val singleAction = if (!props.enableSingleTap) "NONE" else when (zoneOf(props.singleTapSeekAreaWidthPercent)) {
                                                    -1 -> props.singleTapLeftAction
                                                    1 -> props.singleTapRightAction
                                                    else -> props.singleTapCenterAction
                                                }

                                                // Coordinate bounds for designated control zones vs center 40% (vertical)
                                                val isOutsideVideo = tapX < videoRect.left || tapX > videoRect.right || tapY < videoRect.top || tapY > videoRect.bottom
                                                val isInTopZone = tapY < (h * 0.30f)
                                                val isInBottomZone = tapY > (h * 0.70f)
                                                val isLeftRightBlackBar = tapX < videoRect.left || tapX > videoRect.right

                                                val isDesignatedControlZone = isInTopZone || isInBottomZone || isLeftRightBlackBar || isOutsideVideo
                                                val isInCenterArea = !isDesignatedControlZone // Middle 40% area inside video

                                                val performSingleTap: () -> Unit = {
                                                    if (singleAction != "NONE") {
                                                        runTapAction(singleAction, props.singleTapSeekSeconds, System.currentTimeMillis())
                                                    } else if (isInCenterArea) {
                                                        // Single tap in center with no single-tap action configured: the centre is where the
                                                        // previous / play-pause / next buttons live, so a touch there brings the hidden controls back
                                                        // (like the top and bottom areas). It never starts/pauses playback by itself.
                                                        if (!state.areControlsVisible) {
                                                            state.areControlsVisible = true
                                                        }
                                                        state.lastInteractionTime = System.currentTimeMillis()
                                                    } else {
                                                        // Controls toggle (show/hide) ONLY on designated areas (Top 30%, Bottom 30%, or Left/Right black bars)
                                                        state.areControlsVisible = !state.areControlsVisible
                                                        if (state.areControlsVisible) {
                                                            state.lastInteractionTime = System.currentTimeMillis()
                                                        }
                                                    }
                                                }

                                                pendingSingleTapJob?.cancel()
                                                pendingSingleTapJob = null
                                                if (doubleAction != "NONE") {
                                                    // Wait for a possible second tap, otherwise the first tap of a double tap
                                                    // would already pause the video / toggle the controls.
                                                    pendingSingleTapJob = state.coroutineScope.launch {
                                                        delay(280L)
                                                        performSingleTap()
                                                    }
                                                } else {
                                                    performSingleTap()
                                                }
                                            }
                                        }
                                    }
                                    break
                                }

                                val dragDeltaX = change.position.x - change.previousPosition.x
                                val dragDeltaY = change.position.y - change.previousPosition.y
                                totalDragX += dragDeltaX
                                totalDragY += dragDeltaY
                                val absX = kotlin.math.abs(totalDragX)
                                val absY = kotlin.math.abs(totalDragY)

                                // Swipe up that STARTS BELOW the seek bar opens the episode list. A swipe that
                                // starts anywhere else (video centre, sides) never does.
                                val isSwipeUpFromBelowSeekBar = startedBelowSeekBar && props.swipeUpCenterForPlaylistEnabled &&
                                    totalDragY < 0f && absY > absX * 1.2f
                                if (lockMode == GestureLockMode.NONE && isSwipeUpFromBelowSeekBar && totalDragY < -80f) {
                                    AppHaptics.performGestureThreshold(state.view, state.haptic)
                                    state.openRootPanel(PlayerPanelType.PLAYLIST)
                                    state.notifyInteraction()
                                    change.consume()
                                    break
                                }

                                // Directional and zone locking on initial move
                                if (lockMode == GestureLockMode.NONE && isStartInsideVideo && !isSwipeUpFromBelowSeekBar && (absX > 12f || absY > 12f)) {
                                    holdJob?.cancel()
                                    if (subtitleSeekEnabled && absX > absY * 1.2f) {
                                        // Horizontal swipe that started ON the subtitle: previous / next subtitle instead of video seek
                                        lockMode = GestureLockMode.SUBTITLE_SEEK
                                        AppHaptics.performGestureThreshold(state.view, state.haptic)
                                    } else if (subtitleDragEnabled && absY >= absX && System.currentTimeMillis() - startTime >= 250L) {
                                        // Long press on primary (bottom) or secondary (top) subtitle + vertical drag
                                        lockMode = GestureLockMode.SUBTITLE_DRAG
                                        subtitleDragStartPos = if (draggingSecondary) {
                                            subtitleAiBridge.secondarySubtitlePosition.coerceIn(0f, 50f)
                                        } else {
                                            state.updatedSubtitlePosition.coerceAtMost(com.example.ui.components.SUBTITLE_BOTTOM_POSITION)
                                        }
                                        subtitleDragLastPos = subtitleDragStartPos
                                        AppHaptics.performGestureThreshold(state.view, state.haptic)
                                    } else if (isStartInLeft) {
                                        if (absY >= absX) {
                                            lockMode = if (props.swapVolumeBrightnessGestures) GestureLockMode.VOLUME else GestureLockMode.BRIGHTNESS
                                            AppHaptics.performGestureThreshold(state.view, state.haptic)
                                        } else if (props.horizontalSwipeToSeekEnabled && absX > absY * 1.3f) {
                                            lockMode = GestureLockMode.SEEK
                                            lastHapticSeekSec = initialSeekPosition / 1000L
                                            AppHaptics.performGestureThreshold(state.view, state.haptic)
                                        }
                                    } else if (isStartInRight) {
                                        if (absY >= absX) {
                                            lockMode = if (props.swapVolumeBrightnessGestures) GestureLockMode.BRIGHTNESS else GestureLockMode.VOLUME
                                            AppHaptics.performGestureThreshold(state.view, state.haptic)
                                        } else if (props.horizontalSwipeToSeekEnabled && absX > absY * 1.3f) {
                                            lockMode = GestureLockMode.SEEK
                                            lastHapticSeekSec = initialSeekPosition / 1000L
                                            AppHaptics.performGestureThreshold(state.view, state.haptic)
                                        }
                                    } else {
                                        // Center zone
                                        if (props.horizontalSwipeToSeekEnabled && absX > absY * 1.15f) {
                                            lockMode = GestureLockMode.SEEK
                                            lastHapticSeekSec = initialSeekPosition / 1000L
                                            AppHaptics.performGestureThreshold(state.view, state.haptic)
                                        }
                                    }
                                }

                                // Execute strictly by locked mode to prevent any gesture interference or cross-switching
                                when (lockMode) {
                                    GestureLockMode.BRIGHTNESS -> {
                                        if (props.brightnessGesturesEnabled) {
                                            state.isAdjustingBrightness = true
                                            state.isAdjustingVolume = false
                                            val compHeight = h.coerceAtLeast(200f)
                                            val delta = -totalDragY / (compHeight * 0.70f)
                                            val newB = (initialBrightness + delta).coerceIn(MIN_BRIGHTNESS_VALUE, 1.0f)
                                            state.hudBrightnessValue = newB
                                            val bStep = Math.floor((newB * 20f).toDouble()).toInt()
                                            if (bStep != lastHapticBrightnessStep) {
                                                lastHapticBrightnessStep = bStep
                                                AppHaptics.performTick(state.view, state.haptic)
                                            }
                                            state.updatedOnBrightnessChange(newB)
                                            state.showBrightnessHud = true
                                            state.showVolumeHud = false
                                            state.hudLastInteractedTime = System.currentTimeMillis()
                                            change.consume()
                                        }
                                    }
                                    GestureLockMode.VOLUME -> {
                                        if (props.volumeGesturesEnabled) {
                                            state.isAdjustingVolume = true
                                            state.isAdjustingBrightness = false
                                            val compHeight = h.coerceAtLeast(200f)
                                            val delta = -totalDragY / (compHeight * 0.70f)
                                            val maxRatio = (props.volumeBoostCap / 100f).coerceIn(1.0f, 2.0f)
                                            val newVolRatio = (initialVolumePercent + delta).coerceIn(0f, maxRatio)
                                            state.hudVolumePercent = newVolRatio
                                            var volChanged = false
                                            if (newVolRatio <= 1.0f) {
                                                val newVol = (newVolRatio * state.maxVolume).roundToInt().coerceIn(0, state.maxVolume)
                                                if (newVol != state.currentVolume) {
                                                    state.currentVolume = newVol
                                                    state.audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, state.currentVolume, 0)
                                                    volChanged = true
                                                }
                                                state.updatedOnVolumeBoostChange(100)
                                            } else {
                                                if (state.currentVolume != state.maxVolume) {
                                                    state.currentVolume = state.maxVolume
                                                    state.audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, state.maxVolume, 0)
                                                    volChanged = true
                                                }
                                                state.updatedOnVolumeBoostChange((newVolRatio * 100).roundToInt().coerceIn(100, props.volumeBoostCap))
                                            }
                                            val volStep = ((newVolRatio * 100f) / 5f).toInt()
                                            if (volChanged || volStep != lastHapticVolumeStep) {
                                                lastHapticVolumeStep = volStep
                                                AppHaptics.performTick(state.view, state.haptic)
                                            }
                                            state.showVolumeHud = true
                                            state.showBrightnessHud = false
                                            state.hudLastInteractedTime = System.currentTimeMillis()
                                            change.consume()
                                        }
                                    }
                                    GestureLockMode.SEEK -> {
                                        if (props.horizontalSwipeToSeekEnabled) {
                                            val maxSeekFraction = props.horizontalSwipeSensitivity.coerceIn(1, 100) / 100f
                                            val dragFraction = (totalDragX / w.coerceAtLeast(1f)).coerceIn(-1f, 1f)
                                            val seekDelta = dragFraction * (state.updatedDurationMs.coerceAtLeast(1000L) * maxSeekFraction)
                                            val targetPos = (initialSeekPosition + seekDelta.toLong()).coerceIn(0L, state.updatedDurationMs)
                                            val currentSec = targetPos / 1000L
                                            if (kotlin.math.abs(currentSec - lastHapticSeekSec) >= 1L) {
                                                lastHapticSeekSec = currentSec
                                                AppHaptics.performTick(state.view, state.haptic)
                                            }
                                            state.isSwipeSeekingActive = true
                                            state.showSwipeSeekHud = true
                                            state.swipeSeekTargetMs = targetPos
                                            state.swipeSeekDeltaMs = seekDelta.toLong()
                                            state.swipeSeekLastInteractionTime = System.currentTimeMillis()
                                            state.updatedOnSeekTo(targetPos)
                                            if (state.areControlsVisible) state.lastInteractionTime = System.currentTimeMillis()
                                            change.consume()
                                        }
                                    }
                                    GestureLockMode.HOLD_SPEED -> {
                                        if (props.dynamicSpeedOverlayEnabled) {
                                            val speedDelta = -totalDragY / h.coerceAtLeast(200f) * 2.5
                                            val newSpeed = (props.holdSpeedMultiplier + speedDelta).coerceIn(0.5, 4.0)
                                            state.holdSpeedValue = newSpeed
                                            state.updatedOnSpeedChange(newSpeed)
                                            if (state.areControlsVisible) state.lastInteractionTime = System.currentTimeMillis()
                                            change.consume()
                                        }
                                    }
                                    GestureLockMode.SUBTITLE_DRAG -> {
                                        if (draggingSecondary) {
                                            val newSecPos = (subtitleDragStartPos + totalDragY / subtitleVideoH * 100f)
                                                .coerceIn(0f, 50f)
                                            if (kotlin.math.abs(newSecPos - subtitleDragLastPos) >= 0.05f) {
                                                subtitleDragLastPos = newSecPos
                                                subtitleDragMoved = true
                                                subtitleAiBridge.onSecondarySubtitlePositionChange?.invoke(newSecPos)
                                            }
                                        } else {
                                            val newPos = (subtitleDragStartPos + totalDragY / subtitleVideoH * 100f)
                                                .coerceIn(0f, com.example.ui.components.SUBTITLE_BOTTOM_POSITION)
                                            if (kotlin.math.abs(newPos - subtitleDragLastPos) >= 0.05f) {
                                                subtitleDragLastPos = newPos
                                                subtitleDragMoved = true
                                                state.updatedOnSubtitlePositionChange(newPos)
                                            }
                                        }
                                        if (state.areControlsVisible) state.lastInteractionTime = System.currentTimeMillis()
                                        change.consume()
                                    }
                                    GestureLockMode.SUBTITLE_SEEK -> {
                                        // Every step of horizontal travel jumps one subtitle: right = next, left = previous
                                        val targetSteps = (totalDragX / subtitleSeekStepPx).toInt()
                                        if (targetSteps != subtitleSeekSteps) {
                                            val forward = targetSteps > subtitleSeekSteps
                                            subtitleSeekSteps += if (forward) 1 else -1
                                            AppHaptics.performTick(state.view, state.haptic)
                                            state.updatedOnSubtitleSeek(forward)
                                            state.notifyAction(if (forward) "Next subtitle" else "Previous subtitle")
                                        }
                                        if (state.areControlsVisible) state.lastInteractionTime = System.currentTimeMillis()
                                        change.consume()
                                    }
                                    else -> {
                                        // Not locked yet
                                    }
                                }
                            }
                        } finally {
                            holdJob?.cancel()
                            if (isPinching || state.isPinchZoomingActive) {
                                isPinching = false
                                state.isPinchZoomingActive = false
                                state.updatedOnPinchZoomActiveChange(false)
                            }
                            state.isAdjustingBrightness = false
                            state.isAdjustingVolume = false
                            state.isSwipeSeekingActive = false
                            if (state.isHoldSpeedActive) {
                                state.updatedOnSpeedChange(state.holdOriginalSpeed)
                                state.isHoldSpeedActive = false
                            }
                            if (lockMode == GestureLockMode.SEEK || state.showSwipeSeekHud) {
                                state.swipeSeekLastInteractionTime = System.currentTimeMillis()
                            }
                            if (state.showBrightnessHud || state.showVolumeHud) {
                                state.hudLastInteractedTime = System.currentTimeMillis()
                            }
                            if (lockMode == GestureLockMode.SUBTITLE_DRAG && subtitleDragMoved) {
                                state.updatedOnSubtitlePositionCommit(subtitleDragLastPos)
                            }
                        }
                    }
                }
        )
}
