package com.example.ui.screens

import androidx.compose.foundation.layout.BoxScope
import com.example.ui.components.SubtitleSelectionPanel
import com.example.ui.components.AudioSelectionPanel
import com.example.ui.components.AudioDelayPanel
import com.example.ui.components.AudioEqualizerPanel
import com.example.ui.components.SubtitleDelayPanel
import com.example.ui.components.SubtitleStylePanel
import com.example.ui.components.ChapterSelectionPanel
import com.example.ui.components.MoreMenuSelectionPanel
import com.example.ui.components.SleepTimerPanel
import com.example.ui.components.SpeedSelectionPanel
import com.example.ui.components.VideoZoomSelectionPanel
import com.example.ui.components.VideoSettingSelectionPanel
import com.example.ui.components.ManualVideoAdjustmentPanel
import com.example.ui.components.AbLoopSelectionPanel
import com.example.ui.components.PlaylistSelectionPanel
import com.example.ui.state.PlayerSettings
import androidx.compose.ui.input.key.key
import com.example.ui.theme.isAppInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier

/**
 * Cast/DLNA device sheet and modal Liquid Glass panel host for tracks, styles, EQ, filters, speed, loop, zoom, layout, and playlist.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

@Composable
internal fun BoxScope.PlayerOverlayPanelsHost(
    props: VideoPlayerOverlayProps,
    state: VideoPlayerOverlayState
) {
        // =============================================================
        // GLASSMORPHIC SELECTION PANELS & SHEETS (STRICT HIERARCHY / CLEAN LAYERING)
        // =============================================================
        CompositionLocalProvider(com.example.ui.components.LocalForcePanelDialog provides state.inChannelCard) {
        if (state.showCastSheet) {
            CastDeviceSheet(
                mediaPath = props.castMediaPath,
                mediaTitle = props.videoTitle,
                positionProvider = { props.currentPositionMs },
                isLandscape = props.isLandscape,
                glassBlurTransparency = props.glassBlurTransparency,
                onCastStarted = props.onCastStarted,
                onSystemMirroring = { openSystemCastPicker(state.context) { msg -> state.notifyAction(msg) } },
                onDismiss = { state.showCastSheet = false }
            )
        }
        when (state.activePanel) {
            PlayerPanelType.SUBTITLE_TRACK -> {
                SubtitleSelectionPanel(
                    videoTitle = props.videoTitle,
                    subtitleTracks = props.subtitleTracks,
                    selectedTrackId = props.selectedSubtitleTrackId,
                    secondaryTrackId = props.secondarySubtitleTrackId,
                    lastTouchedTrackId = props.lastTouchedSubtitleTrackId,
                    isSubtitleVisible = props.isSubtitleVisible,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    showMediaInfo = props.playerSettings.showMediaInfoChooser,
                    onSelectTrack = props.onSelectSubtitleTrack,
                    onSelectSecondaryTrack = props.onSelectSecondarySubtitleTrack,
                    onSelectTrackWithCascade = if (props.onSelectSubtitleTracksCascade != null) { { newPrim -> props.onSelectSubtitleTracksCascade(newPrim, props.selectedSubtitleTrackId) } } else null,
                    onSelectSubtitleTracks = props.onSelectSubtitleTracksCascade,
                    onLastTouchedTrackIdChange = props.onLastTouchedSubtitleTrackIdChange,
                    onRemoveTrack = props.onRemoveSubtitleTrack,
                    onToggleVisibility = props.onToggleSubtitleVisibility,
                    onImportSubtitle = props.onImportSubtitle,
                    onPasteSubtitle = props.onPasteSubtitle,
                    onSelectSubtitleFile = props.onSelectSubtitleFile,
                    onShowNotification = state.notifyAction,
                    onOpenSubtitleDelay = { state.openPanel(PlayerPanelType.SUBTITLE_DELAY) },
                    onOpenSubtitleStyle = { state.openPanel(PlayerPanelType.SUBTITLE_STYLE) },
                    translationStatusByTrackId = props.translationStatusByTrackId,
                    generationStatusByTrackId = props.generationStatusByTrackId,
                    isSubtitleDelayActive = props.subtitleOffsetMs != 0L,
                    isSubtitleStyleActive = props.playerSettings.let {
                        it.subtitleFontSize != 52f || !it.subtitleBold || it.subtitleItalic ||
                            it.subtitleBorderStyle != "outline_shadow" || it.subtitleTextColor != 0xFFFFFFFFL
                    },
                    onStartGenerate = props.onStartGenerate,
                    onCancelGenerate = props.onCancelGenerate,
                    onStartTranslate = props.onStartTranslate,
                    onTranslateSubtitleTrack = props.onTranslateSubtitleTrack,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.SUBTITLE_DELAY -> {
                val primaryTrack = props.subtitleTracks.firstOrNull { it.id == props.selectedSubtitleTrackId }
                    ?: props.subtitleTracks.firstOrNull { it.isSelected }
                val primaryFileName = primaryTrack?.let { track ->
                    track.title.ifBlank { track.language.ifBlank { "Track #${track.id}" } }
                }
                SubtitleDelayPanel(
                    subtitleDelayMs = props.subtitleOffsetMs,
                    currentPositionMs = props.currentPositionMs,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    primarySubtitleFileName = primaryFileName,
                    onSubtitleDelayChange = props.onSubtitleOffsetChange,
                    onSetAsDefault = { defaultMs: Long ->
                        val currentSettings = PlayerSettings.load(state.context)
                        PlayerSettings.save(state.context, currentSettings.copy(defaultSubtitleDelayMs = defaultMs))
                    },
                    onShowNotification = state.notifyAction,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.SUBTITLE_STYLE -> {
                val targetTrack = props.subtitleTracks.firstOrNull { it.id == props.selectedSubtitleTrackId }
                    ?: props.subtitleTracks.firstOrNull { it.isSelected }

                SubtitleStylePanel(
                    settings = props.subtitleSettings,
                    context = state.context,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    activeSubtitleTrack = targetTrack,
                    onSettingsChange = props.onSubtitleSettingsChange,
                    onDismissRequest = { state.dismissCurrentPanel() },
                    onBackToSubtitleTracks = { state.dismissCurrentPanel() },
                    onLoadAdvancedAssSource = props.onLoadAdvancedAssSource,
                    onLoadRawSubtitleSource = props.onLoadRawSubtitleSource,
                    onRawSubtitlePreview = props.onRawSubtitlePreview
                )
            }
            PlayerPanelType.AUDIO_TRACK -> {
                AudioSelectionPanel(
                    audioTracks = props.audioTracks,
                    selectedTrackId = props.selectedAudioTrackId,
                    mediaReady = !props.hideTrackButtons,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    showMediaInfo = props.playerSettings.showMediaInfoChooser,
                    trackAudioConfigs = props.trackAudioConfigs,
                    isEqualizerActive = props.equalizerEnabled || props.volumeBoostDb != 0f,
                    isAudioDelayActive = props.audioDelayMs != 0L,
                    onSelectTrack = props.onSelectAudioTrack,
                    onRemoveTrack = props.onRemoveAudioTrack,
                    onTrackChannelModeChange = props.onTrackChannelModeChange,
                    onTrackVolumeNormalizationChange = props.onTrackVolumeNormalizationChange,
                    onTrackDynamicRangeCompressionChange = props.onTrackDynamicRangeCompressionChange,
                    onTrackNightModeChange = props.onTrackNightModeChange,
                    onImportAudio = props.onImportAudio,
                    onShowNotification = state.notifyAction,
                    onOpenAudioDelay = { state.openPanel(PlayerPanelType.AUDIO_DELAY) },
                    onOpenEqualizer = { state.openPanel(PlayerPanelType.EQUALIZER) },
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.AUDIO_DELAY -> {
                AudioDelayPanel(
                    audioDelayMs = props.audioDelayMs,
                    currentPositionMs = props.currentPositionMs,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onAudioDelayChange = props.onAudioDelayChange,
                    onSetAsDefault = { defaultMs: Long ->
                        val currentSettings = PlayerSettings.load(state.context)
                        PlayerSettings.save(state.context, currentSettings.copy(defaultAudioDelayMs = defaultMs))
                    },
                    onShowNotification = state.notifyAction,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.SLEEP_TIMER -> {
                SleepTimerPanel(
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onShowNotification = state.notifyAction,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.EQUALIZER -> {
                AudioEqualizerPanel(
                    isLandscape = props.isLandscape,
                    passthroughNote = props.playerSettings.audioPassthrough,
                    glassBlurTransparency = props.glassBlurTransparency,
                    equalizerEnabled = props.equalizerEnabled,
                    onToggleEqualizer = props.onToggleEqualizer,
                    eq60Hz = props.eq60Hz,
                    onEq60HzChange = props.onEq60HzChange,
                    eq230Hz = props.eq230Hz,
                    onEq230HzChange = props.onEq230HzChange,
                    eq910Hz = props.eq910Hz,
                    onEq910HzChange = props.onEq910HzChange,
                    eq3600Hz = props.eq3600Hz,
                    onEq3600HzChange = props.onEq3600HzChange,
                    eq14000Hz = props.eq14000Hz,
                    onEq14000HzChange = props.onEq14000HzChange,
                    volumeBoostDb = props.volumeBoostDb,
                    onVolumeBoostDbChange = props.onVolumeBoostDbChange,
                    currentPreset = props.equalizerPreset,
                    onSelectPreset = props.onSelectEqualizerPreset,
                    onReset = props.onResetEqualizer,
                    onShowNotification = state.notifyAction,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.CHAPTERS -> {
                ChapterSelectionPanel(
                    chapters = props.chapters,
                    currentPositionMs = props.currentPositionMs,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onSeekToChapter = props.onSeekToChapter,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.MORE_MENU -> {
                MoreMenuSelectionPanel(
                    playbackSpeed = props.playbackSpeed,
                    onOpenSpeedDialog = { state.openPanel(PlayerPanelType.SPEED) },
                    onOpenVideoZoomDialog = { state.openPanel(PlayerPanelType.VIDEO_ZOOM) },
                    onOpenVideoEqDialog = { state.openPanel(PlayerPanelType.VIDEO_SETTING_FILTER) },
                    onOpenAbLoopDialog = { state.openPanel(PlayerPanelType.AB_LOOP) },
                    onOpenAudioDelay = { state.openPanel(PlayerPanelType.AUDIO_DELAY) },
                    onOpenEqualizer = { state.openPanel(PlayerPanelType.EQUALIZER) },
                    onOpenSleepTimer = { state.openPanel(PlayerPanelType.SLEEP_TIMER) },
                    onOpenMediaInfo = if (props.mediaInfoVideo != null) { { state.openPanel(PlayerPanelType.MEDIA_INFO) } } else null,
                    aspectRatioMode = props.aspectRatioMode,
                    onAspectRatioChange = props.onAspectRatioChange,
                    decoderMode = props.decoderMode,
                    onDecoderModeChange = props.onDecoderModeChange,
                    isAudioOnly = props.isAudioOnly,
                    onAudioOnlyChange = props.onAudioOnlyChange,
                    repeatMode = props.repeatMode,
                    onRepeatModeChange = props.onRepeatModeChange,
                    isShuffle = props.isShuffle,
                    onShuffleChange = props.onShuffleChange,
                    gestureSensitivityMode = props.gestureSensitivityMode,
                    onGestureSensitivityModeChange = { mode ->
                        props.onGestureSensitivityModeChange?.invoke(mode)
                        state.notifyAction("Gesture Sensitivity: ${mode.displayName}")
                    },
                    onTakeScreenshot = props.onTakeScreenshot,
                    onTogglePiP = props.onTogglePiP,
                    onToggleOrientation = props.onToggleOrientation,
                    onOpenPlayerLayoutDialog = { state.openPanel(PlayerPanelType.PLAYER_LAYOUT) },
                    onOpenVideoQualityDialog = if (props.availableVideoQualities.isNotEmpty() || props.pluginStreamPanel != null) { { state.openPanel(PlayerPanelType.VIDEO_QUALITY) } } else null,
                    selectedOnlineQuality = props.selectedVideoQuality,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.VIDEO_QUALITY -> if (props.pluginStreamPanel != null) {
                com.example.ui.components.PluginStreamPanel(
                    data = props.pluginStreamPanel,
                    onSelectServer = { key -> props.onSelectStreamServer?.invoke(key) },
                    onSelectQuality = { key -> props.onSelectVideoQuality?.invoke(key) },
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            } else {
                com.example.ui.components.VideoQualitySelectionPanel(
                    qualities = props.availableVideoQualities,
                    selectedQuality = props.selectedVideoQuality,
                    onSelectQuality = { quality ->
                        props.onSelectVideoQuality?.invoke(quality)
                    },
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.SPEED -> {
                SpeedSelectionPanel(
                    currentSpeed = props.playbackSpeed,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    isPitchCorrectionEnabled = props.isPitchCorrectionEnabled,
                    onTogglePitchCorrection = props.onTogglePitchCorrection,
                    onSpeedChange = props.onSpeedChange,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.VIDEO_ZOOM -> {
                VideoZoomSelectionPanel(
                    zoomScale = props.videoZoomScale,
                    onZoomChange = props.onVideoZoomChange,
                    isPanAndZoomEnabled = props.isPanAndZoomEnabled,
                    onTogglePanAndZoom = props.onTogglePanAndZoom,
                    onResetZoomAndPan = props.onResetZoomAndPan,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.VIDEO_SETTING_FILTER -> {
                VideoSettingSelectionPanel(
                    selectedPreset = props.videoFilterPreset,
                    onSelectPreset = props.onSelectVideoFilterPreset,
                    manualAdjustments = props.manualVideoAdjustments,
                    onManualAdjustmentsChange = props.onManualVideoAdjustmentsChange,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onOpenManualAdjustments = {
                        state.openPanel(PlayerPanelType.MANUAL_VIDEO_ADJUSTMENT)
                    },
                    playerSettings = props.playerSettings,
                    onPlayerSettingsChange = props.onVideoOutputSettingsChange,
                    toneMappingControlAvailable = props.toneMappingControlAvailable,
                    smoothMotionActive = props.smoothMotionActive,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.MANUAL_VIDEO_ADJUSTMENT -> {
                ManualVideoAdjustmentPanel(
                    manualAdjustments = props.manualVideoAdjustments,
                    onManualAdjustmentsChange = props.onManualVideoAdjustmentsChange,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.AB_LOOP -> {
                AbLoopSelectionPanel(
                    currentPositionMs = props.currentPositionMs,
                    loopPointA = props.loopPointA,
                    loopPointB = props.loopPointB,
                    onSetPointA = props.onSetLoopPointA,
                    onSetPointB = props.onSetLoopPointB,
                    onClearLoop = props.onClearLoop,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.PLAYLIST -> {
                PlaylistSelectionPanel(
                    playlistVideos = props.playlistVideos,
                    playlistItems = props.playlistItems,
                    currentIndex = props.currentEpisodeIndex,
                    totalEpisodes = props.totalEpisodes,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    thumbnailStrategy = props.thumbnailStrategy,
                    thumbnailQuality = props.thumbnailQuality,
                    thumbnailFallbackSecond = props.thumbnailFallbackSecond,
                    onSelectPlaylistItem = props.onSelectPlaylistItem,
                    onReorderPlaylist = props.onReorderPlaylist,
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.PLAYER_LAYOUT -> {
                com.example.ui.components.PlayerLayoutSelectionPanel(
                    currentSeekbarStyle = props.seekbarStyle,
                    playerLayoutConfig = props.playerLayoutConfig,
                    isLandscape = props.isLandscape,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onSelectSeekbarStyle = { selectedStyle ->
                        props.onSeekbarStyleChange?.invoke(selectedStyle)
                        state.notifyAction("Seekbar Style: ${selectedStyle.displayName}")
                    },
                    onConfigChange = { newConfig ->
                        props.onPlayerLayoutConfigChange?.invoke(newConfig)
                    },
                    onResetToDefault = {
                        props.onResetPlayerLayoutConfig?.invoke()
                        state.notifyAction("Player Layout Reset")
                    },
                    onDismissRequest = { state.dismissCurrentPanel() }
                )
            }
            PlayerPanelType.MEDIA_INFO -> {
                com.example.ui.components.PlayerGlassModalSheet(
                    panelKey = "media_info",
                    isLandscape = props.isLandscape,
                    openOnLeftSide = true,
                    heightFraction = if (props.isLandscape) 0.88f else 0.78f,
                    glassBlurTransparency = props.glassBlurTransparency,
                    onDismissRequest = { state.dismissCurrentPanel() }
                ) {
                    val infoVideo = props.mediaInfoVideo
                    if (infoVideo != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                        ) {
                            MediaInformationScreen(
                                video = infoVideo,
                                uiState = com.example.ui.state.UiState(
                                    themeMode = if (isAppInDarkTheme()) com.example.ui.state.ThemeMode.DARK else com.example.ui.state.ThemeMode.LIGHT,
                                    glassBlurTransparency = props.glassBlurTransparency,
                                    thumbnailStrategy = props.thumbnailStrategy,
                                    thumbnailQuality = com.example.ui.state.ThumbnailQuality.HIGH,
                                    thumbnailFallbackSecond = props.playerSettings.doubleTapSeekDuration.coerceIn(1, 30)
                                ),
                                onBack = { state.dismissCurrentPanel() },
                                isAudio = false,
                                embeddedInSheet = true,
                                onlineDirectStreamUrl = props.onlineDirectStreamUrl,
                                onlinePlaybackInfo = props.onlinePlaybackInfo,
                                fallbackDurationMs = props.durationMs,
                                fallbackVideoWidth = props.videoWidth,
                                fallbackVideoHeight = props.videoHeight
                            )
                        }
                    }
                }
            }
            null -> {
                // No panel active
            }
        }
        }

}
