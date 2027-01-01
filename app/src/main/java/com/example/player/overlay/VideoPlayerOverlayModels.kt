package com.example.ui.screens

import com.example.ai.TrackTranslationStatus
import com.example.subtitles.generate.TrackGenerationStatus
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.ui.state.ControlsAnimationStyle
import com.example.player.TrackAudioConfig
import com.example.player.AudioChannelMode
import com.example.player.VideoFilterPreset
import com.example.player.ManualVideoAdjustments
import com.example.player.ChapterSkipMarker
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.PlayerLayoutConfig
import com.example.ui.state.PlayerSettings
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Props wrapper and mutable HUD/gesture/panel state container for VideoPlayerOverlay.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal class SubtitleAiOverlayState(
    val translationStatusByTrackId: Map<Int, TrackTranslationStatus> = emptyMap(),
    val generationStatusByTrackId: Map<Int, TrackGenerationStatus> = emptyMap(),
    val onStartGenerate: () -> Unit = {},
    val onCancelGenerate: () -> Unit = {},
    val onStartTranslate: (Int) -> Unit = {},
    val onTranslateSubtitleTrack: suspend (Int, (Int) -> Unit) -> Result<Int> = { _, _ ->
        Result.failure(IllegalStateException("Subtitle translation is not connected"))
    },
    val onImportSubtitle: () -> Unit = {},
    val onPasteSubtitle: () -> Unit = {},
    val onImportAudio: () -> Unit = {},
    val onSelectSubtitleFile: ((java.io.File) -> Unit)? = null,
    val hasSecondarySubtitle: Boolean = false,
    val secondarySubtitlePosition: Float = 12f,
    val onSecondarySubtitlePositionChange: ((Float) -> Unit)? = null,
    val onStepFrameExact: ((Long) -> Unit)? = null
)

internal val LocalSubtitleAiOverlayState = androidx.compose.runtime.compositionLocalOf {
    SubtitleAiOverlayState()
}

internal class VideoPlayerOverlayProps(
    val glassSource: com.example.ui.components.VideoGlassSource?,
    val glassCapture: ((android.graphics.Bitmap, (Boolean) -> Unit) -> Unit)?,
    val videoTitle: String,
    val currentEpisodeIndex: Int,
    val totalEpisodes: Int,
    val chapterTitle: String,
    val isPlaying: Boolean,
    val onPlayPauseToggle: () -> Unit,
    val currentPositionMs: Long,
    val durationMs: Long,
    val onSeekTo: (Long) -> Unit,
    val onPreviousVideo: () -> Unit,
    val onNextVideo: () -> Unit,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    val hidePlayPauseButton: Boolean,
    val hideTrackButtons: Boolean,
    val bufferingMinimalUi: Boolean,
    val onBack: () -> Unit,
    val playbackSpeed: Double,
    val onSpeedChange: (Double) -> Unit,
    val decoderMode: DecoderMode,
    val onDecoderModeChange: (DecoderMode) -> Unit,
    val repeatMode: PlayerRepeatMode,
    val onRepeatModeChange: (PlayerRepeatMode) -> Unit,
    val isShuffle: Boolean,
    val onShuffleChange: (Boolean) -> Unit,
    val isAudioOnly: Boolean,
    val onAudioOnlyChange: (Boolean) -> Unit,
    val aspectRatioMode: AspectRatioMode,
    val onAspectRatioChange: (AspectRatioMode) -> Unit,
    val loopPointA: Long?,
    val loopPointB: Long?,
    val onSetLoopPointA: (Long) -> Unit,
    val onSetLoopPointB: (Long) -> Unit,
    val onClearLoop: () -> Unit,
    val brightness: Float,
    val onBrightnessChange: (Float) -> Unit,
    val volumeBoostCap: Int,
    val onVolumeBoostChange: (Int) -> Unit,
    val contrast: Float,
    val onContrastChange: (Float) -> Unit,
    val saturation: Float,
    val onSaturationChange: (Float) -> Unit,
    val videoFilterPreset: VideoFilterPreset,
    val onSelectVideoFilterPreset: (VideoFilterPreset) -> Unit,
    val manualVideoAdjustments: ManualVideoAdjustments,
    val onManualVideoAdjustmentsChange: (ManualVideoAdjustments) -> Unit,
    val selectedAudioTrackId: Int,
    val onSelectAudioTrack: (Int) -> Unit,
    val trackAudioConfigs: Map<Int, TrackAudioConfig>,
    val onTrackChannelModeChange: (trackId: Int, mode: AudioChannelMode) -> Unit,
    val onTrackVolumeNormalizationChange: (trackId: Int, enabled: Boolean) -> Unit,
    val onTrackDynamicRangeCompressionChange: (trackId: Int, enabled: Boolean) -> Unit,
    val onTrackNightModeChange: (trackId: Int, enabled: Boolean) -> Unit,
    val selectedSubtitleTrackId: Int,
    val secondarySubtitleTrackId: Int,
    val lastTouchedSubtitleTrackId: Int,
    val onSelectSubtitleTrack: (Int) -> Unit,
    val onSelectSecondarySubtitleTrack: (Int) -> Unit,
    val onSelectSubtitleTracksCascade: ((primaryId: Int, secondaryId: Int) -> Unit)?,
    val onLastTouchedSubtitleTrackIdChange: ((Int) -> Unit)?,
    val isSubtitleVisible: Boolean,
    val onToggleSubtitleVisibility: () -> Unit,
    val subtitleOffsetMs: Long,
    val onSubtitleOffsetChange: (Long) -> Unit,
    val audioDelayMs: Long,
    val onAudioDelayChange: (Long) -> Unit,
    val equalizerEnabled: Boolean,
    val onToggleEqualizer: (Boolean) -> Unit,
    val eq60Hz: Float,
    val onEq60HzChange: (Float) -> Unit,
    val eq230Hz: Float,
    val onEq230HzChange: (Float) -> Unit,
    val eq910Hz: Float,
    val onEq910HzChange: (Float) -> Unit,
    val eq3600Hz: Float,
    val onEq3600HzChange: (Float) -> Unit,
    val eq14000Hz: Float,
    val onEq14000HzChange: (Float) -> Unit,
    val volumeBoostDb: Float,
    val onVolumeBoostDbChange: (Float) -> Unit,
    val equalizerPreset: String,
    val onSelectEqualizerPreset: (com.example.player.EqualizerPreset) -> Unit,
    val onResetEqualizer: () -> Unit,
    val chapters: List<com.example.player.PlayerVideoChapter>,
    val bufferedPositionMs: Long,
    val isLiveStream: Boolean,
    val liveSeekStartMs: Long,
    val liveSeekEndMs: Long,
    val showBufferedRange: Boolean,
    val thumbFastPreview: Boolean,
    val previewVideoUri: android.net.Uri?,
    val previewVideoPath: String?,
    val onSeekToChapter: (com.example.player.PlayerVideoChapter) -> Unit,
    val skipMarkers: List<com.example.player.ChapterSkipMarker>,
    val onSkipToPosition: (Long) -> Unit,
    val audioTracks: List<com.example.player.PlayerMediaTrack>,
    val subtitleTracks: List<com.example.player.PlayerMediaTrack>,
    val availableVideoQualities: List<String>,
    val selectedVideoQuality: String?,
    val pluginStreamPanel: com.example.ui.components.PluginStreamPanelData?,
    val onSelectStreamServer: ((String) -> Unit)?,
    val onSelectVideoQuality: ((String) -> Unit)?,
    val onRemoveSubtitleTrack: (Int) -> Unit,
    val onRemoveAudioTrack: (Int) -> Unit,
    val playlistVideos: List<String>,
    val playlistItems: List<com.example.ui.screens.VideoItem>,
    val onSelectPlaylistItem: (Int) -> Unit,
    val onReorderPlaylist: (fromIndex: Int, toIndex: Int) -> Unit,
    val onImportSubtitle: () -> Unit,
    val onPasteSubtitle: () -> Unit,
    val onImportAudio: () -> Unit,
    val onSelectSubtitleFile: ((java.io.File) -> Unit)?,
    val translationStatusByTrackId: Map<Int, TrackTranslationStatus>,
    val generationStatusByTrackId: Map<Int, TrackGenerationStatus>,
    val onStartGenerate: () -> Unit,
    val onCancelGenerate: () -> Unit,
    val onStartTranslate: (Int) -> Unit,
    val onTranslateSubtitleTrack: suspend (Int, (Int) -> Unit) -> Result<Int>,
    val onTakeScreenshot: () -> Unit,
    val onTogglePiP: () -> Unit,
    val onToggleOrientation: () -> Unit,
    val channelCardMode: Boolean,
    val isLandscape: Boolean,
    val glassBlurTransparency: Float,
    val thumbnailStrategy: com.example.ui.state.ThumbnailStrategy,
    val thumbnailQuality: com.example.ui.state.ThumbnailQuality,
    val thumbnailFallbackSecond: Int,
    val videoWidth: Int,
    val videoHeight: Int,
    val videoZoomScale: Float,
    val onVideoZoomChange: (Float) -> Unit,
    val onPinchZoomActiveChange: (Boolean) -> Unit,
    val isVideoFlippedVertically: Boolean,
    val isVideoMirrored: Boolean,
    val onToggleVideoFlipVertical: () -> Unit,
    val onMirrorVideoRight: () -> Unit,
    val onMirrorVideoLeft: () -> Unit,
    val isPanAndZoomEnabled: Boolean,
    val onTogglePanAndZoom: (Boolean) -> Unit,
    val onResetZoomAndPan: () -> Unit,
    val isPitchCorrectionEnabled: Boolean,
    val onTogglePitchCorrection: (Boolean) -> Unit,
    val isAmbienceEnabled: Boolean,
    val onToggleAmbience: (Boolean) -> Unit,
    val gestureSensitivityMode: GestureSensitivityMode,
    val onGestureSensitivityModeChange: ((GestureSensitivityMode) -> Unit)?,
    val seekbarStyle: com.example.ui.state.SeekbarStyle,
    val onSeekbarStyleChange: ((com.example.ui.state.SeekbarStyle) -> Unit)?,
    val playerLayoutConfig: PlayerLayoutConfig,
    val onPlayerLayoutConfigChange: ((PlayerLayoutConfig) -> Unit)?,
    val onResetPlayerLayoutConfig: (() -> Unit)?,
    val showPlayerNotifications: Boolean,
    val controlsAnimationStyle: ControlsAnimationStyle,
    val animationSpeed: Float,
    val enableDoubleTap: Boolean,
    val doubleTapSeekSeconds: Int,
    val doubleTapSeekAreaWidthPercent: Int,
    val doubleTapLeftAction: String,
    val doubleTapCenterAction: String,
    val doubleTapRightAction: String,
    val enableSingleTap: Boolean,
    val singleTapSeekSeconds: Int,
    val singleTapSeekAreaWidthPercent: Int,
    val singleTapLeftAction: String,
    val singleTapCenterAction: String,
    val singleTapRightAction: String,
    val singleTapCenterGesture: Boolean,
    val brightnessGesturesEnabled: Boolean,
    val volumeGesturesEnabled: Boolean,
    val swapVolumeBrightnessGestures: Boolean,
    val gestureHudOppositeSide: Boolean,
    val pinchToZoomEnabled: Boolean,
    val pinchToZoomSubtitlesEnabled: Boolean,
    val swipeSubtitlesToSeekDialogEnabled: Boolean,
    val horizontalSwipeToSeekEnabled: Boolean,
    val swipeUpCenterForPlaylistEnabled: Boolean,
    val horizontalSwipeSensitivity: Int,
    val holdMultiSpeedEnabled: Boolean,
    val holdSpeedMultiplier: Double,
    val dynamicSpeedOverlayEnabled: Boolean,
    val holdDragMovesSubtitlesEnabled: Boolean,
    val swipeOnSubtitleSeeksCuesEnabled: Boolean,
    val mediaPreviousControlEnabled: Boolean,
    val mediaPlayPauseControlEnabled: Boolean,
    val mediaNextControlEnabled: Boolean,
    val subtitleScale: Float,
    val subtitlePosition: Float,
    val onSubtitleScaleChange: (Float) -> Unit,
    val onSubtitlePositionChange: (Float) -> Unit,
    val onSubtitlePositionCommit: (Float) -> Unit,
    val onSubtitleSeek: (Boolean) -> Unit,
    val mediaInfoVideo: VideoItem?,
    val onlineDirectStreamUrl: String?,
    val onlinePlaybackInfo: com.example.util.OnlineVideoPlayback?,
    val showDoubleTapSeekFeedback: Boolean,
    val showVolumeSliderOverlay: Boolean,
    val showBrightnessSliderOverlay: Boolean,
    val showHoldSpeedOverlay: Boolean,
    val showAspectRatioFeedback: Boolean,
    val showZoomLevelFeedback: Boolean,
    val showRepeatShuffleFeedback: Boolean,
    val showActionFeedbackPills: Boolean,
    val playerSettings: com.example.ui.state.PlayerSettings,
    val subtitleSettings: com.example.ui.state.PlayerSettings,
    val onSubtitleSettingsChange: (com.example.ui.state.PlayerSettings) -> Unit,
    val castMediaPath: String?,
    val onCastStarted: () -> Unit,
    val onVideoOutputSettingsChange: (com.example.ui.state.PlayerSettings) -> Unit,
    val toneMappingControlAvailable: Boolean,
    val smoothMotionActive: Boolean,
    val onLoadAdvancedAssSource: (suspend (Int) -> com.example.player.AdvancedAssSource?)?,
    val onLoadRawSubtitleSource: (suspend (Int) -> com.example.player.RawSubtitleSource?)?,
    val onRawSubtitlePreview: (String?, String?) -> Unit,
    val externalNotification: String?,
    val externalNotificationKey: Long,
    val modifier: Modifier
)

internal class VideoPlayerOverlayState(
    val propsState: androidx.compose.runtime.MutableState<VideoPlayerOverlayProps>,
    val context: Context,
    val view: android.view.View,
    val haptic: androidx.compose.ui.hapticfeedback.HapticFeedback,
    val coroutineScope: kotlinx.coroutines.CoroutineScope,
    val audioManager: AudioManager?,
    val maxVolume: Int,
    val portraitTopScrollState: androidx.compose.foundation.ScrollState,
    val landscapeTopScrollState: androidx.compose.foundation.ScrollState,
    val portraitBottomScrollState: androidx.compose.foundation.ScrollState,
    val landscapeBottomScrollState: androidx.compose.foundation.ScrollState,
    val episodeTextMeasurer: androidx.compose.ui.text.TextMeasurer,
    val density: androidx.compose.ui.unit.Density,
    val panelStack: androidx.compose.runtime.snapshots.SnapshotStateList<PlayerPanelType>,
    val channelReveal: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    val controlsAlpha: androidx.compose.runtime.State<Float>,
    val controlsSlideY: androidx.compose.runtime.State<Float>,
    val doubleTapLeftAlpha: androidx.compose.runtime.State<Float>,
    val doubleTapRightAlpha: androidx.compose.runtime.State<Float>,
    val brightnessHudAlpha: androidx.compose.runtime.State<Float>,
    val volumeHudAlpha: androidx.compose.runtime.State<Float>,
    val isInPictureInPictureModeState: androidx.compose.runtime.State<Boolean>,
    val syncOnVolumeBoostChangeState: androidx.compose.runtime.State<(Int) -> Unit>,
    val hasGestureHudVisibleState: androidx.compose.runtime.State<Boolean>,
    val currentChapterState: androidx.compose.runtime.State<com.example.player.PlayerVideoChapter?>,
    val chapterDisplayLabelState: androidx.compose.runtime.State<String>,
    val updatedOnBrightnessChangeState: androidx.compose.runtime.State<(Float) -> Unit>,
    val updatedOnVolumeBoostChangeState: androidx.compose.runtime.State<(Int) -> Unit>,
    val updatedOnSeekToState: androidx.compose.runtime.State<(Long) -> Unit>,
    val updatedCurrentPositionMsState: androidx.compose.runtime.State<Long>,
    val updatedDurationMsState: androidx.compose.runtime.State<Long>,
    val updatedIsScreenLockedState: androidx.compose.runtime.State<Boolean>,
    val updatedLockScreenSingleTapPlayPauseState: androidx.compose.runtime.State<Boolean>,
    val updatedAnyDialogOpenState: androidx.compose.runtime.State<Boolean>,
    val updatedVideoWidthState: androidx.compose.runtime.State<Int>,
    val updatedVideoHeightState: androidx.compose.runtime.State<Int>,
    val updatedAspectRatioModeState: androidx.compose.runtime.State<AspectRatioMode>,
    val updatedPlaybackSpeedState: androidx.compose.runtime.State<Double>,
    val updatedOnSpeedChangeState: androidx.compose.runtime.State<(Double) -> Unit>,
    val updatedVideoZoomScaleState: androidx.compose.runtime.State<Float>,
    val updatedOnVideoZoomChangeState: androidx.compose.runtime.State<(Float) -> Unit>,
    val updatedOnPinchZoomActiveChangeState: androidx.compose.runtime.State<(Boolean) -> Unit>,
    val updatedSubtitleScaleState: androidx.compose.runtime.State<Float>,
    val updatedOnSubtitleScaleChangeState: androidx.compose.runtime.State<(Float) -> Unit>,
    val updatedSubtitlePositionState: androidx.compose.runtime.State<Float>,
    val updatedOnSubtitlePositionChangeState: androidx.compose.runtime.State<(Float) -> Unit>,
    val updatedOnSubtitlePositionCommitState: androidx.compose.runtime.State<(Float) -> Unit>,
    val updatedOnSubtitleSeekState: androidx.compose.runtime.State<(Boolean) -> Unit>,
    val updatedHasActiveSubtitleState: androidx.compose.runtime.State<Boolean>,
    val updatedHandlePlayPauseToggleState: androidx.compose.runtime.State<() -> Unit>,
    val updatedNotifyActionState: androidx.compose.runtime.State<(String) -> Unit>,
    val isTvDevice: Boolean,
    val tvRootFocus: androidx.compose.ui.focus.FocusRequester,
    val currentVolumeState: androidx.compose.runtime.MutableIntState,
    val areControlsVisibleState: androidx.compose.runtime.MutableState<Boolean>,
    val showCastSheetState: androidx.compose.runtime.MutableState<Boolean>,
    val lastInteractionTimeState: androidx.compose.runtime.MutableLongState,
    val isScreenLockedState: androidx.compose.runtime.MutableState<Boolean>,
    val playerNotificationMessageState: androidx.compose.runtime.MutableState<String?>,
    val playerNotificationKeyState: androidx.compose.runtime.MutableLongState,
    val channelControlsOpenState: androidx.compose.runtime.MutableState<Boolean>,
    val isAbInlineExpandedState: androidx.compose.runtime.MutableState<Boolean>,
    val isCameraMorphExpandedState: androidx.compose.runtime.MutableState<Boolean>,
    val showBrightnessHudState: androidx.compose.runtime.MutableState<Boolean>,
    val showVolumeHudState: androidx.compose.runtime.MutableState<Boolean>,
    val isAdjustingBrightnessState: androidx.compose.runtime.MutableState<Boolean>,
    val isAdjustingVolumeState: androidx.compose.runtime.MutableState<Boolean>,
    val hudLastInteractedTimeState: androidx.compose.runtime.MutableLongState,
    val hudBrightnessValueState: androidx.compose.runtime.MutableFloatState,
    val hudVolumePercentState: androidx.compose.runtime.MutableFloatState,
    val currentSeekFeedbackSecondsState: androidx.compose.runtime.MutableIntState,
    val showDoubleTapSeekLeftState: androidx.compose.runtime.MutableState<Boolean>,
    val showDoubleTapSeekRightState: androidx.compose.runtime.MutableState<Boolean>,
    val seekLeftTriggerState: androidx.compose.runtime.MutableIntState,
    val seekRightTriggerState: androidx.compose.runtime.MutableIntState,
    val isHoldSpeedActiveState: androidx.compose.runtime.MutableState<Boolean>,
    val holdOriginalSpeedState: androidx.compose.runtime.MutableState<Double>,
    val holdSpeedValueState: androidx.compose.runtime.MutableState<Double>,
    val showSwipeSeekHudState: androidx.compose.runtime.MutableState<Boolean>,
    val isSwipeSeekingActiveState: androidx.compose.runtime.MutableState<Boolean>,
    val swipeSeekTargetMsState: androidx.compose.runtime.MutableLongState,
    val swipeSeekDeltaMsState: androidx.compose.runtime.MutableLongState,
    val swipeSeekLastInteractionTimeState: androidx.compose.runtime.MutableLongState,
    val showPinchZoomHudState: androidx.compose.runtime.MutableState<Boolean>,
    val isPinchZoomingActiveState: androidx.compose.runtime.MutableState<Boolean>,
    val controlsSettlingState: androidx.compose.runtime.MutableState<Boolean>,
    val scrubberBottomPxState: androidx.compose.runtime.MutableFloatState,
) {
    var props by propsState
    var currentVolume by currentVolumeState
    var areControlsVisible by areControlsVisibleState
    var showCastSheet by showCastSheetState
    var lastInteractionTime by lastInteractionTimeState
    var isScreenLocked by isScreenLockedState
    var playerNotificationMessage by playerNotificationMessageState
    var playerNotificationKey by playerNotificationKeyState
    var channelControlsOpen by channelControlsOpenState
    var isAbInlineExpanded by isAbInlineExpandedState
    var isCameraMorphExpanded by isCameraMorphExpandedState
    var showBrightnessHud by showBrightnessHudState
    var showVolumeHud by showVolumeHudState
    var isAdjustingBrightness by isAdjustingBrightnessState
    var isAdjustingVolume by isAdjustingVolumeState
    var hudLastInteractedTime by hudLastInteractedTimeState
    var hudBrightnessValue by hudBrightnessValueState
    var hudVolumePercent by hudVolumePercentState
    var currentSeekFeedbackSeconds by currentSeekFeedbackSecondsState
    var showDoubleTapSeekLeft by showDoubleTapSeekLeftState
    var showDoubleTapSeekRight by showDoubleTapSeekRightState
    var seekLeftTrigger by seekLeftTriggerState
    var seekRightTrigger by seekRightTriggerState
    var isHoldSpeedActive by isHoldSpeedActiveState
    var holdOriginalSpeed by holdOriginalSpeedState
    var holdSpeedValue by holdSpeedValueState
    var showSwipeSeekHud by showSwipeSeekHudState
    var isSwipeSeekingActive by isSwipeSeekingActiveState
    var swipeSeekTargetMs by swipeSeekTargetMsState
    var swipeSeekDeltaMs by swipeSeekDeltaMsState
    var swipeSeekLastInteractionTime by swipeSeekLastInteractionTimeState
    var showPinchZoomHud by showPinchZoomHudState
    var isPinchZoomingActive by isPinchZoomingActiveState
    var controlsSettling by controlsSettlingState
    var scrubberBottomPx by scrubberBottomPxState

    val isInPictureInPictureMode: Boolean by isInPictureInPictureModeState
    val syncOnVolumeBoostChange: (Int) -> Unit by syncOnVolumeBoostChangeState
    val hasGestureHudVisible: Boolean by hasGestureHudVisibleState
    val currentChapter: com.example.player.PlayerVideoChapter? by currentChapterState
    val chapterDisplayLabel: String by chapterDisplayLabelState
    val updatedOnBrightnessChange: (Float) -> Unit by updatedOnBrightnessChangeState
    val updatedOnVolumeBoostChange: (Int) -> Unit by updatedOnVolumeBoostChangeState
    val updatedOnSeekTo: (Long) -> Unit by updatedOnSeekToState
    val updatedCurrentPositionMs: Long by updatedCurrentPositionMsState
    val updatedDurationMs: Long by updatedDurationMsState
    val updatedIsScreenLocked: Boolean by updatedIsScreenLockedState
    val updatedLockScreenSingleTapPlayPause: Boolean by updatedLockScreenSingleTapPlayPauseState
    val updatedAnyDialogOpen: Boolean by updatedAnyDialogOpenState
    val updatedVideoWidth: Int by updatedVideoWidthState
    val updatedVideoHeight: Int by updatedVideoHeightState
    val updatedAspectRatioMode: AspectRatioMode by updatedAspectRatioModeState
    val updatedPlaybackSpeed: Double by updatedPlaybackSpeedState
    val updatedOnSpeedChange: (Double) -> Unit by updatedOnSpeedChangeState
    val updatedVideoZoomScale: Float by updatedVideoZoomScaleState
    val updatedOnVideoZoomChange: (Float) -> Unit by updatedOnVideoZoomChangeState
    val updatedOnPinchZoomActiveChange: (Boolean) -> Unit by updatedOnPinchZoomActiveChangeState
    val updatedSubtitleScale: Float by updatedSubtitleScaleState
    val updatedOnSubtitleScaleChange: (Float) -> Unit by updatedOnSubtitleScaleChangeState
    val updatedSubtitlePosition: Float by updatedSubtitlePositionState
    val updatedOnSubtitlePositionChange: (Float) -> Unit by updatedOnSubtitlePositionChangeState
    val updatedOnSubtitlePositionCommit: (Float) -> Unit by updatedOnSubtitlePositionCommitState
    val updatedOnSubtitleSeek: (Boolean) -> Unit by updatedOnSubtitleSeekState
    val updatedHasActiveSubtitle: Boolean by updatedHasActiveSubtitleState
    val updatedHandlePlayPauseToggle: () -> Unit by updatedHandlePlayPauseToggleState
    val updatedNotifyAction: (String) -> Unit by updatedNotifyActionState

    var episodeDisplayText: String = ""
    var episodeTextStyle: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default
    var portraitEpisodePillWidth: androidx.compose.ui.unit.Dp = 150.dp
    var landscapeEpisodePillWidth: androidx.compose.ui.unit.Dp = 160.dp
    var inChannelCard: Boolean = false
    var activeSkipMarker: ChapterSkipMarker? = null
    var tvKeyModifier: Modifier = Modifier

    val activePanel: PlayerPanelType? get() = panelStack.lastOrNull()
    val anyDialogOpen: Boolean get() = panelStack.isNotEmpty()
    val effectiveControlsVisible: Boolean get() = areControlsVisible && !anyDialogOpen
    val hasActiveTranslationBanner: Boolean
        get() = props.translationStatusByTrackId.values.any { it is TrackTranslationStatus.Translating } ||
            props.generationStatusByTrackId.values.any { it is TrackGenerationStatus.Generating }
    val hasAnyGlassOverlay: Boolean
        get() = effectiveControlsVisible || hasGestureHudVisible || playerNotificationMessage != null ||
            hasActiveTranslationBanner || anyDialogOpen || showCastSheet

    val notifyAction: (String) -> Unit = { msg ->
        if (props.showPlayerNotifications && msg.isNotBlank()) {
            playerNotificationMessage = msg
            playerNotificationKey = System.currentTimeMillis()
        }
    }

    fun notifyInteraction() {
        lastInteractionTime = System.currentTimeMillis()
    }

    val handlePlayPauseToggle: () -> Unit = {
        notifyInteraction()
        props.onPlayPauseToggle()
    }

    fun openPanel(panel: PlayerPanelType) {
        if (panelStack.lastOrNull() != panel) panelStack.add(panel)
    }

    fun openRootPanel(panel: PlayerPanelType) {
        panelStack.clear()
        panelStack.add(panel)
    }

    fun dismissCurrentPanel() {
        if (panelStack.isNotEmpty()) panelStack.removeAt(panelStack.lastIndex)
    }
}
