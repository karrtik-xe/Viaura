package com.example.ui.screens

import com.example.ui.components.LocalLiquidGlass
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import com.example.player.ChapterSkipDetector
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import com.example.ui.theme.LocalAppFontFamily
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Remembered state factory, BackHandler, glass sampler hook, auto-hide ticker, and TV key modifier for VideoPlayerOverlay.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

@Composable
internal fun rememberVideoPlayerOverlayState(props: VideoPlayerOverlayProps): VideoPlayerOverlayState {
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val maxVolume = remember { audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15 }
    val currentVolumeState = remember {
        androidx.compose.runtime.mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8)
    }

    val areControlsVisibleState = remember { mutableStateOf(true) }
    val showCastSheetState = remember { mutableStateOf(false) }
    val lastInteractionTimeState = remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }

    val portraitTopScrollState = rememberScrollState()
    val landscapeTopScrollState = rememberScrollState()
    val portraitBottomScrollState = rememberScrollState()
    val landscapeBottomScrollState = rememberScrollState()

    val episodeDisplayText = if (props.totalEpisodes > 1) {
        "${props.videoTitle} • ${props.currentEpisodeIndex}/${props.totalEpisodes}"
    } else {
        props.videoTitle
    }
    val episodeTextStyle = androidx.compose.ui.text.TextStyle(
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Bold,
        color = GlassIconTint,
        fontFamily = LocalAppFontFamily.current
    )
    val episodeTextMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val measuredEpisodeTextWidth = remember(episodeDisplayText, density.density, density.fontScale) {
        with(density) {
            episodeTextMeasurer
                .measure(
                    text = AnnotatedString(episodeDisplayText),
                    style = episodeTextStyle,
                    maxLines = 1,
                    softWrap = false
                )
                .size
                .width
                .toDp()
        }
    }
    val portraitEpisodePillWidth = (measuredEpisodeTextWidth + 28.dp).coerceIn(150.dp, 280.dp)
    val landscapeEpisodePillWidth = (measuredEpisodeTextWidth + 28.dp).coerceIn(160.dp, 320.dp)

    val isInPictureInPictureModeState = com.example.util.PipModeState.isInPictureInPicture
    val isInPictureInPictureMode by isInPictureInPictureModeState
    LaunchedEffect(isInPictureInPictureMode) {
        if (isInPictureInPictureMode) {
            areControlsVisibleState.value = false
        }
    }

    val isScreenLockedState = remember { mutableStateOf(false) }
    val playerNotificationMessageState = remember { mutableStateOf<String?>(null) }
    val playerNotificationKeyState = remember { androidx.compose.runtime.mutableLongStateOf(0L) }

    val panelStack = remember { mutableStateListOf<PlayerPanelType>() }
    val activePanel = panelStack.lastOrNull()
    val anyDialogOpen = panelStack.isNotEmpty()
    val inChannelCard = props.channelCardMode && !props.isLandscape
    val channelControlsOpenState = remember { mutableStateOf(false) }
    val channelReveal = remember { Animatable(0f) }

    val isAbInlineExpandedState = remember { mutableStateOf(false) }
    val isCameraMorphExpandedState = remember { mutableStateOf(false) }

    val showBrightnessHudState = remember { mutableStateOf(false) }
    val showVolumeHudState = remember { mutableStateOf(false) }
    val isAdjustingBrightnessState = remember { mutableStateOf(false) }
    val isAdjustingVolumeState = remember { mutableStateOf(false) }
    val hudLastInteractedTimeState = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val hudBrightnessValueState = remember { androidx.compose.runtime.mutableFloatStateOf(props.brightness) }
    val hudVolumePercentState = remember {
        androidx.compose.runtime.mutableFloatStateOf((currentVolumeState.intValue.toFloat() / maxVolume.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f))
    }

    val syncOnVolumeBoostChangeState = rememberUpdatedState(props.onVolumeBoostChange)
    val syncOnVolumeBoostChange by syncOnVolumeBoostChangeState
    DisposableEffect(context, audioManager, maxVolume) {
        val syncSystemVolume = {
            val sysVol = (audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: currentVolumeState.intValue).coerceIn(0, maxVolume)
            if (sysVol != currentVolumeState.intValue) {
                currentVolumeState.intValue = sysVol
                if (sysVol < maxVolume && hudVolumePercentState.floatValue > 1.0f) {
                    syncOnVolumeBoostChange(100)
                    hudVolumePercentState.floatValue = (sysVol.toFloat() / maxVolume.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                } else if (hudVolumePercentState.floatValue <= 1.0f) {
                    hudVolumePercentState.floatValue = (sysVol.toFloat() / maxVolume.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                }
            }
        }
        syncSystemVolume()
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: android.content.Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") syncSystemVolume()
            }
        }
        val filter = android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
        } catch (_: Throwable) {}
        onDispose { try { context.unregisterReceiver(receiver) } catch (_: Throwable) {} }
    }

    val currentSeekFeedbackSecondsState = remember { androidx.compose.runtime.mutableIntStateOf(props.doubleTapSeekSeconds) }
    val showDoubleTapSeekLeftState = remember { mutableStateOf(false) }
    val showDoubleTapSeekRightState = remember { mutableStateOf(false) }
    val seekLeftTriggerState = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val seekRightTriggerState = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val isHoldSpeedActiveState = remember { mutableStateOf(false) }
    val holdOriginalSpeedState = remember { mutableStateOf(props.playbackSpeed) }
    val holdSpeedValueState = remember { mutableStateOf(props.holdSpeedMultiplier) }

    val effectiveControlsVisible = areControlsVisibleState.value && !anyDialogOpen
    val controlsAlpha = rememberUpdatedState(1f)
    val controlsSlideY = rememberUpdatedState(0f)
    val doubleTapLeftAlpha = animateFloatAsState(
        targetValue = if (props.showDoubleTapSeekFeedback && showDoubleTapSeekLeftState.value) 1f else 0f,
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "DoubleTapLeftAlpha"
    )
    val doubleTapRightAlpha = animateFloatAsState(
        targetValue = if (props.showDoubleTapSeekFeedback && showDoubleTapSeekRightState.value) 1f else 0f,
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "DoubleTapRightAlpha"
    )
    val brightnessHudAlpha = animateFloatAsState(
        targetValue = if (props.showBrightnessSliderOverlay && showBrightnessHudState.value) 1f else 0f,
        animationSpec = tween(120, easing = FastOutSlowInEasing),
        label = "BrightnessHudAlpha"
    )
    val volumeHudAlpha = animateFloatAsState(
        targetValue = if (props.showVolumeSliderOverlay && showVolumeHudState.value) 1f else 0f,
        animationSpec = tween(120, easing = FastOutSlowInEasing),
        label = "VolumeHudAlpha"
    )

    val showSwipeSeekHudState = remember { mutableStateOf(false) }
    val isSwipeSeekingActiveState = remember { mutableStateOf(false) }
    val swipeSeekTargetMsState = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val swipeSeekDeltaMsState = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val swipeSeekLastInteractionTimeState = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val showPinchZoomHudState = remember { mutableStateOf(false) }
    val isPinchZoomingActiveState = remember { mutableStateOf(false) }

    val hasGestureHudVisibleState = remember(
        props.showBrightnessSliderOverlay, showBrightnessHudState.value,
        props.showVolumeSliderOverlay, showVolumeHudState.value,
        showSwipeSeekHudState.value,
        props.showZoomLevelFeedback, showPinchZoomHudState.value,
        props.showDoubleTapSeekFeedback, showDoubleTapSeekLeftState.value, showDoubleTapSeekRightState.value
    ) {
        derivedStateOf {
            (props.showBrightnessSliderOverlay && (showBrightnessHudState.value || brightnessHudAlpha.value > 0.005f)) ||
                (props.showVolumeSliderOverlay && (showVolumeHudState.value || volumeHudAlpha.value > 0.005f)) ||
                showSwipeSeekHudState.value ||
                (props.showZoomLevelFeedback && showPinchZoomHudState.value) ||
                (props.showDoubleTapSeekFeedback && (showDoubleTapSeekLeftState.value || showDoubleTapSeekRightState.value || doubleTapLeftAlpha.value > 0.005f || doubleTapRightAlpha.value > 0.005f))
        }
    }
    val controlsSettlingState = remember { mutableStateOf(false) }
    val scrubberBottomPxState = remember { androidx.compose.runtime.mutableFloatStateOf(-1f) }

    val propsState = remember { mutableStateOf(props) }
    propsState.value = props

    val currentChapterState = remember {
        derivedStateOf {
            val p = propsState.value
            val ordered = p.chapters.sortedBy { it.timeMs }
            ordered.lastOrNull { it.timeMs <= p.currentPositionMs } ?: ordered.firstOrNull()
        }
    }
    val chapterDisplayLabelState = remember {
        derivedStateOf {
            val p = propsState.value
            val ch = currentChapterState.value
            if (ch != null && p.chapters.isNotEmpty()) {
                val title = ch.title.trim().takeIf { it.isNotEmpty() } ?: "Chapter ${ch.index + 1}"
                "Ch ${ch.index + 1} • $title"
            } else {
                "Chapters"
            }
        }
    }
    val activeSkipMarker = remember(props.skipMarkers, props.currentPositionMs / 500L) {
        ChapterSkipDetector.getActiveMarker(props.skipMarkers, props.currentPositionMs)
    }

    val updatedOnBrightnessChangeState = rememberUpdatedState(props.onBrightnessChange)
    val updatedOnVolumeBoostChangeState = rememberUpdatedState(props.onVolumeBoostChange)
    val updatedOnSeekToState = rememberUpdatedState(props.onSeekTo)
    val updatedCurrentPositionMsState = rememberUpdatedState(props.currentPositionMs)
    val updatedDurationMsState = rememberUpdatedState(props.durationMs)
    val updatedIsScreenLockedState = rememberUpdatedState(isScreenLockedState.value)
    val updatedLockScreenSingleTapPlayPauseState = rememberUpdatedState(props.playerSettings.lockScreenSingleTapPlayPause)
    val updatedAnyDialogOpenState = rememberUpdatedState(anyDialogOpen)
    val updatedVideoWidthState = rememberUpdatedState(props.videoWidth)
    val updatedVideoHeightState = rememberUpdatedState(props.videoHeight)
    val updatedAspectRatioModeState = rememberUpdatedState(props.aspectRatioMode)
    val updatedPlaybackSpeedState = rememberUpdatedState(props.playbackSpeed)
    val updatedOnSpeedChangeState = rememberUpdatedState(props.onSpeedChange)
    val updatedVideoZoomScaleState = rememberUpdatedState(props.videoZoomScale)
    val updatedOnVideoZoomChangeState = rememberUpdatedState(props.onVideoZoomChange)
    val updatedOnPinchZoomActiveChangeState = rememberUpdatedState(props.onPinchZoomActiveChange)
    val updatedSubtitleScaleState = rememberUpdatedState(props.subtitleScale)
    val updatedOnSubtitleScaleChangeState = rememberUpdatedState(props.onSubtitleScaleChange)
    val updatedSubtitlePositionState = rememberUpdatedState(props.subtitlePosition)
    val updatedOnSubtitlePositionChangeState = rememberUpdatedState(props.onSubtitlePositionChange)
    val updatedOnSubtitlePositionCommitState = rememberUpdatedState(props.onSubtitlePositionCommit)
    val updatedOnSubtitleSeekState = rememberUpdatedState(props.onSubtitleSeek)
    val updatedHasActiveSubtitleState = rememberUpdatedState(props.selectedSubtitleTrackId != 0 && props.isSubtitleVisible)
    val updatedHandlePlayPauseToggleState = rememberUpdatedState({
        lastInteractionTimeState.longValue = System.currentTimeMillis()
        props.onPlayPauseToggle()
    })
    val updatedNotifyActionState = rememberUpdatedState({ msg: String ->
        if (props.showPlayerNotifications && msg.isNotBlank()) {
            playerNotificationMessageState.value = msg
            playerNotificationKeyState.longValue = System.currentTimeMillis()
        }
    })
    val isTvDevice = remember { com.example.ui.components.isTelevisionDevice(context) }
    val tvRootFocus = remember { androidx.compose.ui.focus.FocusRequester() }

    val state = remember {
        VideoPlayerOverlayState(
            propsState = propsState,
            context = context,
            view = view,
            haptic = haptic,
            coroutineScope = coroutineScope,
            audioManager = audioManager,
            maxVolume = maxVolume,
            portraitTopScrollState = portraitTopScrollState,
            landscapeTopScrollState = landscapeTopScrollState,
            portraitBottomScrollState = portraitBottomScrollState,
            landscapeBottomScrollState = landscapeBottomScrollState,
            episodeTextMeasurer = episodeTextMeasurer,
            density = density,
            panelStack = panelStack,
            channelReveal = channelReveal,
            controlsAlpha = controlsAlpha,
            controlsSlideY = controlsSlideY,
            doubleTapLeftAlpha = doubleTapLeftAlpha,
            doubleTapRightAlpha = doubleTapRightAlpha,
            brightnessHudAlpha = brightnessHudAlpha,
            volumeHudAlpha = volumeHudAlpha,
            isInPictureInPictureModeState = isInPictureInPictureModeState,
            syncOnVolumeBoostChangeState = syncOnVolumeBoostChangeState,
            hasGestureHudVisibleState = hasGestureHudVisibleState,
            currentChapterState = currentChapterState,
            chapterDisplayLabelState = chapterDisplayLabelState,
            updatedOnBrightnessChangeState = updatedOnBrightnessChangeState,
            updatedOnVolumeBoostChangeState = updatedOnVolumeBoostChangeState,
            updatedOnSeekToState = updatedOnSeekToState,
            updatedCurrentPositionMsState = updatedCurrentPositionMsState,
            updatedDurationMsState = updatedDurationMsState,
            updatedIsScreenLockedState = updatedIsScreenLockedState,
            updatedLockScreenSingleTapPlayPauseState = updatedLockScreenSingleTapPlayPauseState,
            updatedAnyDialogOpenState = updatedAnyDialogOpenState,
            updatedVideoWidthState = updatedVideoWidthState,
            updatedVideoHeightState = updatedVideoHeightState,
            updatedAspectRatioModeState = updatedAspectRatioModeState,
            updatedPlaybackSpeedState = updatedPlaybackSpeedState,
            updatedOnSpeedChangeState = updatedOnSpeedChangeState,
            updatedVideoZoomScaleState = updatedVideoZoomScaleState,
            updatedOnVideoZoomChangeState = updatedOnVideoZoomChangeState,
            updatedOnPinchZoomActiveChangeState = updatedOnPinchZoomActiveChangeState,
            updatedSubtitleScaleState = updatedSubtitleScaleState,
            updatedOnSubtitleScaleChangeState = updatedOnSubtitleScaleChangeState,
            updatedSubtitlePositionState = updatedSubtitlePositionState,
            updatedOnSubtitlePositionChangeState = updatedOnSubtitlePositionChangeState,
            updatedOnSubtitlePositionCommitState = updatedOnSubtitlePositionCommitState,
            updatedOnSubtitleSeekState = updatedOnSubtitleSeekState,
            updatedHasActiveSubtitleState = updatedHasActiveSubtitleState,
            updatedHandlePlayPauseToggleState = updatedHandlePlayPauseToggleState,
            updatedNotifyActionState = updatedNotifyActionState,
            isTvDevice = isTvDevice,
            tvRootFocus = tvRootFocus,
            currentVolumeState = currentVolumeState,
            areControlsVisibleState = areControlsVisibleState,
            showCastSheetState = showCastSheetState,
            lastInteractionTimeState = lastInteractionTimeState,
            isScreenLockedState = isScreenLockedState,
            playerNotificationMessageState = playerNotificationMessageState,
            playerNotificationKeyState = playerNotificationKeyState,
            channelControlsOpenState = channelControlsOpenState,
            isAbInlineExpandedState = isAbInlineExpandedState,
            isCameraMorphExpandedState = isCameraMorphExpandedState,
            showBrightnessHudState = showBrightnessHudState,
            showVolumeHudState = showVolumeHudState,
            isAdjustingBrightnessState = isAdjustingBrightnessState,
            isAdjustingVolumeState = isAdjustingVolumeState,
            hudLastInteractedTimeState = hudLastInteractedTimeState,
            hudBrightnessValueState = hudBrightnessValueState,
            hudVolumePercentState = hudVolumePercentState,
            currentSeekFeedbackSecondsState = currentSeekFeedbackSecondsState,
            showDoubleTapSeekLeftState = showDoubleTapSeekLeftState,
            showDoubleTapSeekRightState = showDoubleTapSeekRightState,
            seekLeftTriggerState = seekLeftTriggerState,
            seekRightTriggerState = seekRightTriggerState,
            isHoldSpeedActiveState = isHoldSpeedActiveState,
            holdOriginalSpeedState = holdOriginalSpeedState,
            holdSpeedValueState = holdSpeedValueState,
            showSwipeSeekHudState = showSwipeSeekHudState,
            isSwipeSeekingActiveState = isSwipeSeekingActiveState,
            swipeSeekTargetMsState = swipeSeekTargetMsState,
            swipeSeekDeltaMsState = swipeSeekDeltaMsState,
            swipeSeekLastInteractionTimeState = swipeSeekLastInteractionTimeState,
            showPinchZoomHudState = showPinchZoomHudState,
            isPinchZoomingActiveState = isPinchZoomingActiveState,
            controlsSettlingState = controlsSettlingState,
            scrubberBottomPxState = scrubberBottomPxState
        )
    }
    state.propsState.value = props
    state.episodeDisplayText = episodeDisplayText
    state.episodeTextStyle = episodeTextStyle
    state.portraitEpisodePillWidth = portraitEpisodePillWidth
    state.landscapeEpisodePillWidth = landscapeEpisodePillWidth
    state.inChannelCard = inChannelCard
    state.activeSkipMarker = activeSkipMarker

    LaunchedEffect(props.externalNotificationKey) {
        if (props.externalNotificationKey > 0L && !props.externalNotification.isNullOrBlank() && props.showPlayerNotifications) {
            state.playerNotificationMessage = props.externalNotification
            state.playerNotificationKey = System.currentTimeMillis()
        }
    }
    LaunchedEffect(state.playerNotificationKey) {
        if (state.playerNotificationKey > 0L && state.playerNotificationMessage != null) {
            delay(1800L)
            state.playerNotificationMessage = null
        }
    }
    LaunchedEffect(state.areControlsVisible) {
        if (!state.areControlsVisible) {
            state.channelControlsOpen = false
            state.channelReveal.snapTo(0f)
        }
    }
    BackHandler(enabled = state.anyDialogOpen || state.isScreenLocked) {
        if (state.anyDialogOpen) {
            state.dismissCurrentPanel()
        } else if (state.isScreenLocked) {
            state.areControlsVisible = true
            state.lastInteractionTime = System.currentTimeMillis()
            state.notifyAction("Screen is locked")
        }
    }
    LaunchedEffect(state.effectiveControlsVisible) {
        if (state.effectiveControlsVisible && !state.hasGestureHudVisible) {
            state.controlsSettling = true
            delay(220L)
            state.controlsSettling = false
        } else {
            state.controlsSettling = false
        }
    }
    com.example.ui.components.VideoGlassSampler(
        source = props.glassSource,
        active = LocalLiquidGlass.current && !props.playerSettings.hidePlayerButtonsBackground && state.hasAnyGlassOverlay,
        playing = props.isPlaying,
        capture = props.glassCapture,
        settling = state.controlsSettling && !state.hasGestureHudVisible,
        pausedRefreshKey = if (!props.isPlaying) props.currentPositionMs / 250L else 0L
    )
    val hideTimeoutMs = props.playerSettings.hidePlayerControlsTimeoutMs.toLong()
    LaunchedEffect(
        state.areControlsVisible,
        props.isPlaying,
        state.isScreenLocked,
        state.anyDialogOpen,
        state.isCameraMorphExpanded,
        state.isAbInlineExpanded,
        hideTimeoutMs,
        props.bufferingMinimalUi
    ) {
        if (state.areControlsVisible && props.isPlaying && !props.bufferingMinimalUi && !state.isScreenLocked && !state.anyDialogOpen && !state.isCameraMorphExpanded && !state.isAbInlineExpanded) {
            while (isActive) {
                delay(250)
                if (System.currentTimeMillis() - state.lastInteractionTime > hideTimeoutMs) {
                    state.areControlsVisible = false
                }
            }
        }
    }
    LaunchedEffect(state.isScreenLocked, state.areControlsVisible) {
        if (state.isScreenLocked && state.areControlsVisible) {
            snapshotFlow { state.lastInteractionTime }.collectLatest {
                delay(2500)
                state.areControlsVisible = false
            }
        }
    }
    LaunchedEffect(isTvDevice, state.areControlsVisible, state.anyDialogOpen) {
        if (isTvDevice && !state.areControlsVisible && !state.anyDialogOpen) {
            try { tvRootFocus.requestFocus() } catch (_: Throwable) {}
        }
    }
    state.tvKeyModifier = if (!isTvDevice) Modifier else Modifier
        .focusRequester(tvRootFocus)
        .onPreviewKeyEvent { ev ->
            if (ev.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || state.areControlsVisible || state.anyDialogOpen) return@onPreviewKeyEvent false
            when (ev.key) {
                androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.Enter,
                androidx.compose.ui.input.key.Key.NumPadEnter, androidx.compose.ui.input.key.Key.MediaPlayPause -> {
                    state.handlePlayPauseToggle(); true
                }
                androidx.compose.ui.input.key.Key.DirectionLeft -> {
                    state.notifyInteraction(); props.onSeekTo((props.currentPositionMs - 10_000L).coerceAtLeast(0L)); true
                }
                androidx.compose.ui.input.key.Key.DirectionRight -> {
                    val end = if (props.durationMs > 0L) props.durationMs else Long.MAX_VALUE
                    state.notifyInteraction(); props.onSeekTo((props.currentPositionMs + 10_000L).coerceAtMost(end)); true
                }
                androidx.compose.ui.input.key.Key.DirectionUp, androidx.compose.ui.input.key.Key.DirectionDown -> {
                    state.areControlsVisible = true; state.notifyInteraction(); true
                }
                else -> false
            }
        }
        .focusable()

    return state
}
