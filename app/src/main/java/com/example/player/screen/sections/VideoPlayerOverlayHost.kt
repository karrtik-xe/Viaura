package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DontMemoize
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.TranslateLanguages
import com.example.ui.state.ControlsAnimationStyle
import com.example.ui.state.PlayerSettings
import com.example.util.OnlineVideoService

/**
 * Mounts VideoPlayerOverlay with live playback/track/EQ/subtitle/gesture parameters and
 * delegates heavy action lambdas to VideoPlayerOverlayTrackCallbacks.
 * Feature: Video Player Overlay Host. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */
@Composable
internal fun VideoPlayerOverlayHost(state: VideoPlayerScreenState) {
    if (state.entryFakeLandscape) return

    val uiState = state.uiState
    val controller = state.controller
    val currentVideo = state.currentVideo
    val pluginSession = state.pluginSession
    val onlinePlayback = state.onlinePlayback
    val selectedOnlineQuality = state.selectedOnlineQuality
    val castMediaPath = currentVideo?.let { v -> v.path.ifBlank { v.uri.toString() } }

    val persistActiveSubtitleSettings: (PlayerSettings) -> Unit = { updated ->
        val primaryTrack = (state.realSubtitleTracks.ifEmpty { controller.subtitleTracks.value })
            .firstOrNull { it.id == state.selectedSubtitleTrackId }
        val isNormal = primaryTrack == null || com.example.player.isNormalSubtitleTrack(primaryTrack, controller)
        if (isNormal) {
            state.saveSubtitleSettingsDebounced(updated)
            state.onPlayerSettingsChange(updated)
        }
        if (primaryTrack != null) {
            com.example.player.TrackSubtitleStyleMemory.save(
                state.context,
                state.currentVideo?.path,
                state.currentVideo?.id ?: 0L,
                primaryTrack,
                updated
            )
        }
    }

    val secondarySubPosState = remember { androidx.compose.runtime.mutableFloatStateOf(12f) }
    val subtitleAiOverlayState = SubtitleAiOverlayState(
        translationStatusByTrackId = state.translationStatusByTrackId,
        generationStatusByTrackId = state.generationStatusByTrackId,
        onStartGenerate = { state.generateSubtitleTrackAction() },
        onCancelGenerate = { state.cancelGenerateSubtitleAction() },
        onStartTranslate = { state.translateSubtitleTrackAction(it) },
        onTranslateSubtitleTrack = @DontMemoize { trackId, progress ->
            val settings = AiFeaturesSettingsStore.load(state.context)
            if (!settings.hasUsableModel) {
                Result.failure(IllegalStateException("Configure a usable API model or installed offline model first"))
            } else {
                controller.translateSubtitleTrack(
                    context = state.context,
                    trackId = trackId,
                    settings = settings,
                    targetLanguageLabel = TranslateLanguages.ALL.firstOrNull { it.code == settings.translateLanguageCode }?.label ?: settings.translateLanguageCode,
                    onProgress = { p -> progress(if (p.total == 0) 0 else (p.completed * 100) / p.total) }
                )
            }
        },
        onImportSubtitle = @DontMemoize { state.showSubtitleFileTree = true },
        onPasteSubtitle = @DontMemoize { state.handlePasteSubtitleFromClipboard() },
        onImportAudio = @DontMemoize { state.showAudioFileTree = true },
        onSelectSubtitleFile = @DontMemoize { state.handleImportSubtitleFile(it) },
        hasSecondarySubtitle = state.realSubtitleTracks.any { it.id == controller.secondarySubtitleTrackId.value } ||
            controller.secondarySubtitleTrackId.value > 0,
        secondarySubtitlePosition = secondarySubPosState.floatValue,
        onSecondarySubtitlePositionChange = { pos ->
            val clamped = pos.coerceIn(0f, 50f)
            secondarySubPosState.floatValue = clamped
            controller.setSecondarySubtitlePosition(clamped.toDouble())
        },
        onStepFrameExact = @DontMemoize { deltaMs ->
            controller.stepFrameExact(deltaMs)
        }
    )

    CompositionLocalProvider(LocalSubtitleAiOverlayState provides subtitleAiOverlayState) {
    VideoPlayerOverlay(
        glassSource = state.videoGlassSource,
        glassCapture = @DontMemoize { bmp, done ->
            if (state.isExitingPlayer) done(false) else controller.captureGlassSample(bmp, done)
        },
        videoTitle = state.videoTitle,
        currentEpisodeIndex = state.currentEpisodeIndex,
        totalEpisodes = state.totalEpisodes,
        chapterTitle = state.currentChapterTitle,
        isPlaying = state.isPlaying,
        onPlayPauseToggle = @DontMemoize {
            if (state.queuedResolving) return@VideoPlayerOverlay
            if (state.isInitialStreamLoading && state.isOnlineStreamOrMedia) return@VideoPlayerOverlay
            state.isPlaying = !state.isPlaying
            if (state.isPlaying) {
                controller.play()
            } else {
                controller.pause()
                state.persistPlaybackPosition()
            }
        },
        currentPositionMs = state.currentPositionMs,
        durationMs = state.durationMs,
        onSeekTo = @DontMemoize { targetMs ->
            state.currentPositionMs = targetMs
            controller.seekTo(targetMs)
            state.persistPlaybackPosition(targetMs)
        },
        onPreviousVideo = @DontMemoize {
            if (state.currentVideoIndex > 0) {
                state.playEpisodeAtIndex(state.currentVideoIndex - 1)
            } else if (state.currentPlaylist.size > 1 && state.repeatMode == PlayerRepeatMode.ALL) {
                state.playEpisodeAtIndex(state.currentPlaylist.size - 1)
            }
        },
        onNextVideo = @DontMemoize {
            if (state.isShuffle && state.currentPlaylist.size > 1) {
                val availableIndices = state.currentPlaylist.indices.filter { it != state.currentVideoIndex }
                val randomIdx = availableIndices.randomOrNull() ?: ((state.currentVideoIndex + 1) % state.currentPlaylist.size)
                state.playEpisodeAtIndex(randomIdx)
            } else if (state.currentVideoIndex + 1 < state.currentPlaylist.size) {
                state.playEpisodeAtIndex(state.currentVideoIndex + 1)
            } else if (state.currentPlaylist.size > 1 && state.repeatMode == PlayerRepeatMode.ALL) {
                state.playEpisodeAtIndex(0)
            }
        },
        hidePlayPauseButton = state.queuedResolving ||
            (state.isOnlineStreamOrMedia && state.isInitialStreamLoading && !state.controllerEof &&
                state.streamError.isNullOrBlank() && !state.allServersFailed && state.queuedResolveError.isNullOrBlank()) || (
            state.isBuffering &&
                (state.isPlaying || state.controllerPlayWhenReady) &&
                (state.isOnlineStreamOrMedia || (uiState.playerSettings.showLoadingCircle && state.isInitialStreamLoading))
            ),
        hideTrackButtons = state.queuedResolving || state.isInitialStreamLoading ||
            (state.isOnlineStreamOrMedia && !state.controllerIsLive && state.controllerPos <= 100L && state.durationMs <= 0L && state.isBuffering),
        bufferingMinimalUi = state.isOnlineStreamOrMedia && (state.queuedResolving || state.isInitialStreamLoading),
        hasPrevious = uiState.playerSettings.enableNextPrevious && (state.currentVideoIndex > 0 || (state.currentPlaylist.size > 1 && state.repeatMode == PlayerRepeatMode.ALL)),
        hasNext = uiState.playerSettings.enableNextPrevious && ((state.currentVideoIndex + 1 < state.currentPlaylist.size) || (state.isShuffle && state.currentPlaylist.size > 1) || (state.currentPlaylist.size > 1 && state.repeatMode == PlayerRepeatMode.ALL)),
        onBack = @DontMemoize { state.exitPlayerNow(toMini = true) },
        playbackSpeed = state.playbackSpeed,
        onSpeedChange = @DontMemoize { spd ->
            state.playbackSpeed = spd
            controller.setPlaybackSpeed(spd)
            state.showNotification("Speed: ${spd}x")
        },
        decoderMode = state.decoderMode,
        onDecoderModeChange = @DontMemoize { dec ->
            state.decoderMode = dec
            state.smartPrefs.edit().putString("decoder_mode", dec.name).apply()
            state.showNotification(if (dec == DecoderMode.AUTO) "Decoder: Smart Auto" else "Decoder: ${dec.label}")
        },
        repeatMode = state.repeatMode,
        onRepeatModeChange = @DontMemoize { rpt ->
            state.repeatMode = rpt
            val msg = when (rpt) {
                PlayerRepeatMode.OFF -> "Repeat: Off"
                PlayerRepeatMode.ONE -> "Repeat: Single Episode"
                PlayerRepeatMode.ALL -> "Repeat: Entire Playlist"
            }
            state.showNotification(msg)
        },
        isShuffle = state.isShuffle,
        onShuffleChange = @DontMemoize { shf ->
            state.isShuffle = shf
            state.showNotification(if (shf) "Shuffle: ON" else "Shuffle: OFF")
        },
        isAudioOnly = state.isAudioOnly,
        onAudioOnlyChange = @DontMemoize { ao ->
            state.isAudioOnly = ao
            state.showNotification(if (ao) "Audio-only playback active" else "Video playback active")
        },
        aspectRatioMode = state.aspectRatioMode,
        onAspectRatioChange = @DontMemoize { asp ->
            state.aspectRatioMode = asp
            state.showNotification("Display: ${asp.label}")
        },
        videoZoomScale = state.videoZoomScale,
        onVideoZoomChange = @DontMemoize { z ->
            state.videoZoomScale = z.coerceIn(0.75f, 4.0f)
            if (state.videoZoomScale <= 1.0f && state.videoPanOffset != Offset.Zero) {
                state.videoPanOffset = Offset.Zero
            }
        },
        onPinchZoomActiveChange = @DontMemoize { active -> state.isPinchZooming = active },
        isVideoFlippedVertically = state.isVideoFlippedVertically,
        isVideoMirrored = state.isVideoMirrored,
        onToggleVideoFlipVertical = @DontMemoize {
            state.isVideoFlippedVertically = !state.isVideoFlippedVertically
            state.showNotification(if (state.isVideoFlippedVertically) "Flip Vertical: ON" else "Flip Vertical: OFF")
        },
        onMirrorVideoRight = @DontMemoize {
            state.isVideoMirrored = true
            state.showNotification("Mirror: RIGHT")
        },
        onMirrorVideoLeft = @DontMemoize {
            state.isVideoMirrored = false
            state.showNotification("Mirror: LEFT")
        },
        isPanAndZoomEnabled = state.isPanAndZoomEnabled,
        onTogglePanAndZoom = @DontMemoize {
            state.isPanAndZoomEnabled = it
            state.showNotification(if (it) "Pan & Zoom: Enabled" else "Pan & Zoom: Disabled")
        },
        onResetZoomAndPan = @DontMemoize {
            state.videoZoomScale = 1.0f
            state.videoPanOffset = Offset.Zero
            state.isPanAndZoomEnabled = false
            state.showNotification("Zoom Reset: 100%")
        },
        isPitchCorrectionEnabled = state.isPitchCorrectionEnabled,
        onTogglePitchCorrection = @DontMemoize { enabled ->
            state.isPitchCorrectionEnabled = enabled
            controller.setAudioPitchCorrection(enabled)
            state.showNotification(if (enabled) "Pitch Correction: ON (Natural Voice Pitch)" else "Pitch Correction: OFF (Dynamic Pitch)")
        },
        isAmbienceEnabled = state.isAmbienceEnabled,
        onToggleAmbience = @DontMemoize { enabled ->
            state.isAmbienceEnabled = enabled
            state.ambiencePrefs.edit().putBoolean("ambience_mode", enabled).apply()
            state.showNotification(if (enabled) "Ambience Mode: ON" else "Ambience Mode: OFF")
        },
        loopPointA = state.loopPointA,
        loopPointB = state.loopPointB,
        onSetLoopPointA = @DontMemoize { pt ->
            state.loopPointA = pt
            state.showNotification("Loop Point A set: ${formatPlaybackTime(pt)}")
        },
        onSetLoopPointB = @DontMemoize { pt ->
            state.loopPointB = pt
            state.showNotification("Loop Point B set: ${formatPlaybackTime(pt)}")
        },
        onClearLoop = @DontMemoize {
            state.loopPointA = null
            state.loopPointB = null
            state.showNotification("A-B Loop Cleared")
        },
        brightness = state.brightness,
        onBrightnessChange = @DontMemoize { state.brightness = it },
        volumeBoostCap = uiState.volumeBoostCap,
        onVolumeBoostChange = @DontMemoize { boost -> controller.setVolume(boost) },
        contrast = state.contrast,
        onContrastChange = @DontMemoize { state.contrast = it },
        saturation = state.saturation,
        onSaturationChange = @DontMemoize { state.saturation = it },
        videoFilterPreset = state.videoFilterPreset,
        onSelectVideoFilterPreset = @DontMemoize { state.handleSelectVideoFilterPreset(it) },
        manualVideoAdjustments = state.manualVideoAdjustments,
        onManualVideoAdjustmentsChange = @DontMemoize { state.handleManualVideoAdjustmentsChange(it) },
        selectedAudioTrackId = state.selectedAudioTrackId,
        onSelectAudioTrack = @DontMemoize { id ->
            state.hasManualAudioTrackSelection = true
            state.selectedAudioTrackId = id
            controller.setAudioTrack(id)
            state.saveAudioSelection(id)
            val trackName = state.realAudioTracks.firstOrNull { it.id == id }?.title ?: "Track $id"
            state.showNotification("Audio Track: $trackName")
        },
        trackAudioConfigs = state.trackAudioConfigs,
        onTrackChannelModeChange = @DontMemoize { trackId, mode ->
            state.persistTrackAudioConfig(trackId, { it.copy(channelMode = mode) }, { controller.setAudioChannelMode(mode) }, "Audio Channel: ${mode.getDisplayName()}")
        },
        onTrackVolumeNormalizationChange = @DontMemoize { trackId, enabled ->
            state.persistTrackAudioConfig(trackId, { it.copy(volumeNormalization = enabled) }, { controller.setVolumeNormalization(enabled) }, "Volume Normalization: ${if (enabled) "On" else "Off"}")
        },
        onTrackDynamicRangeCompressionChange = @DontMemoize { trackId, enabled ->
            state.persistTrackAudioConfig(trackId, { it.copy(dynamicRangeCompression = enabled) }, { controller.setDynamicRangeCompression(enabled) }, "Dynamic Range Compression: ${if (enabled) "On" else "Off"}")
        },
        onTrackNightModeChange = @DontMemoize { trackId, enabled ->
            state.persistTrackAudioConfig(trackId, { it.copy(nightMode = enabled) }, { controller.setNightMode(enabled) }, "Night Mode (Dialogue Boost): ${if (enabled) "On" else "Off"}")
        },
        onRemoveSubtitleTrack = @DontMemoize { state.handleRemoveSubtitleTrack(it) },
        onRemoveAudioTrack = @DontMemoize { trackId ->
            controller.removeAudioTrack(trackId)
            state.showNotification("Removed Audio Track")
        },
        selectedSubtitleTrackId = state.selectedSubtitleTrackId,
        secondarySubtitleTrackId = state.realSecondarySubtitleTrackId,
        lastTouchedSubtitleTrackId = state.lastTouchedSubtitleTrackId,
        onLastTouchedSubtitleTrackIdChange = @DontMemoize { state.lastTouchedSubtitleTrackId = it },
        onSelectSubtitleTrack = @DontMemoize { id -> state.selectSubtitleTracks(id, controller.secondarySubtitleTrackId.value) },
        onSelectSecondarySubtitleTrack = @DontMemoize { id -> state.selectSubtitleTracks(state.selectedSubtitleTrackId, id) },
        onSelectSubtitleTracksCascade = @DontMemoize { primId, secId -> state.selectSubtitleTracks(primId, secId) },
        isSubtitleVisible = state.isSubtitleVisible,
        onToggleSubtitleVisibility = @DontMemoize { state.handleToggleSubtitleVisibility() },
        subtitleOffsetMs = state.subtitleOffsetMs,
        onSubtitleOffsetChange = @DontMemoize { offset ->
            state.subtitleOffsetMs = offset
            controller.setSubtitleDelay(offset)
            val activeSub = state.realSubtitleTracks.firstOrNull { it.id == state.selectedSubtitleTrackId }
            com.example.player.TrackDelayMemory.saveSubtitleDelay(
                context = state.context,
                videoPath = state.currentVideo?.path,
                videoId = state.currentVideo?.id ?: 0L,
                track = activeSub,
                delayMs = offset
            )
            state.showNotification("Subtitle Sync: ${if (offset >= 0) "+$offset" else "$offset"} ms")
        },
        audioDelayMs = state.audioDelayMs,
        onAudioDelayChange = @DontMemoize { delay ->
            state.audioDelayMs = delay
            controller.setAudioDelay(delay)
            val activeAud = state.realAudioTracks.firstOrNull { it.id == state.selectedAudioTrackId }
            com.example.player.TrackDelayMemory.saveAudioDelay(
                context = state.context,
                videoPath = state.currentVideo?.path,
                videoId = state.currentVideo?.id ?: 0L,
                track = activeAud,
                delayMs = delay
            )
        },
        equalizerEnabled = state.equalizerEnabled,
        onToggleEqualizer = @DontMemoize { enabled ->
            state.equalizerEnabled = enabled
            controller.setEqualizer(enabled, state.eq60Hz, state.eq230Hz, state.eq910Hz, state.eq3600Hz, state.eq14000Hz, state.volumeBoostDb, immediate = true)
            state.saveEqualizerSettingsDebounced { it.copy(equalizerEnabled = enabled) }
        },
        eq60Hz = state.eq60Hz,
        onEq60HzChange = @DontMemoize { v ->
            state.eq60Hz = v
            controller.setEqualizer(state.equalizerEnabled, v, state.eq230Hz, state.eq910Hz, state.eq3600Hz, state.eq14000Hz, state.volumeBoostDb, immediate = false)
            state.saveEqualizerSettingsDebounced { it.copy(equalizer60Hz = v) }
        },
        eq230Hz = state.eq230Hz,
        onEq230HzChange = @DontMemoize { v ->
            state.eq230Hz = v
            controller.setEqualizer(state.equalizerEnabled, state.eq60Hz, v, state.eq910Hz, state.eq3600Hz, state.eq14000Hz, state.volumeBoostDb, immediate = false)
            state.saveEqualizerSettingsDebounced { it.copy(equalizer230Hz = v) }
        },
        eq910Hz = state.eq910Hz,
        onEq910HzChange = @DontMemoize { v ->
            state.eq910Hz = v
            controller.setEqualizer(state.equalizerEnabled, state.eq60Hz, state.eq230Hz, v, state.eq3600Hz, state.eq14000Hz, state.volumeBoostDb, immediate = false)
            state.saveEqualizerSettingsDebounced { it.copy(equalizer910Hz = v) }
        },
        eq3600Hz = state.eq3600Hz,
        onEq3600HzChange = @DontMemoize { v ->
            state.eq3600Hz = v
            controller.setEqualizer(state.equalizerEnabled, state.eq60Hz, state.eq230Hz, state.eq910Hz, v, state.eq14000Hz, state.volumeBoostDb, immediate = false)
            state.saveEqualizerSettingsDebounced { it.copy(equalizer3600Hz = v) }
        },
        eq14000Hz = state.eq14000Hz,
        onEq14000HzChange = @DontMemoize { v ->
            state.eq14000Hz = v
            controller.setEqualizer(state.equalizerEnabled, state.eq60Hz, state.eq230Hz, state.eq910Hz, state.eq3600Hz, v, state.volumeBoostDb, immediate = false)
            state.saveEqualizerSettingsDebounced { it.copy(equalizer14000Hz = v) }
        },
        volumeBoostDb = state.volumeBoostDb,
        onVolumeBoostDbChange = @DontMemoize { v ->
            state.volumeBoostDb = v
            controller.setEqualizer(state.equalizerEnabled, state.eq60Hz, state.eq230Hz, state.eq910Hz, state.eq3600Hz, state.eq14000Hz, v, immediate = false)
            state.saveEqualizerSettingsDebounced { it.copy(equalizerVolumeBoostDb = v) }
        },
        equalizerPreset = state.equalizerPreset,
        onSelectEqualizerPreset = @DontMemoize { state.handleSelectEqualizerPreset(it) },
        onResetEqualizer = @DontMemoize { state.handleResetEqualizer() },
        chapters = state.realChapters,
        bufferedPositionMs = state.bufferedPositionMs,
        isLiveStream = state.controllerIsLive,
        liveSeekStartMs = state.controllerLiveRange?.startMs ?: 0L,
        liveSeekEndMs = state.controllerLiveRange?.endMs ?: 0L,
        pluginStreamPanel = state.buildPluginStreamPanelData(),
        onSelectStreamServer = @DontMemoize { key -> key.toIntOrNull()?.let { state.switchPluginServer(it) } },
        availableVideoQualities = state.buildAvailableVideoQualities(),
        selectedVideoQuality = state.buildSelectedVideoQuality(),
        onSelectVideoQuality = @DontMemoize { state.handleSelectVideoQuality(it) },
        showBufferedRange = uiState.playerSettings.showBufferedRange || currentVideo?.isOnline == true,
        thumbFastPreview = uiState.playerSettings.thumbFastPreview,
        previewVideoUri = currentVideo?.uri,
        previewVideoPath = currentVideo?.path,
        onSeekToChapter = @DontMemoize { chap ->
            state.currentPositionMs = chap.timeMs
            controller.seekToChapter(chap)
            state.persistPlaybackPosition(chap.timeMs)
            state.showNotification("Chapter: ${chap.title}")
        },
        skipMarkers = state.skipMarkers,
        onSkipToPosition = @DontMemoize { state.handleSkipToPosition(it) },
        audioTracks = state.realAudioTracks,
        subtitleTracks = state.realSubtitleTracks,
        playlistVideos = state.playlistNames,
        playlistItems = state.currentPlaylist,
        onSelectPlaylistItem = @DontMemoize { idx -> state.playEpisodeAtIndex(idx - 1) },
        onReorderPlaylist = @DontMemoize { from, to -> state.handleReorderPlaylist(from, to) },
        onTakeScreenshot = @DontMemoize { state.handleTakeScreenshot() },
        onTogglePiP = @DontMemoize { state.handleTogglePip() },
        onToggleOrientation = @DontMemoize { state.handleToggleOrientation() },
        channelCardMode = state.channelMode,
        isLandscape = state.isLandscape || state.shouldRotateForExit,
        glassBlurTransparency = uiState.glassBlurTransparency,
        thumbnailStrategy = uiState.thumbnailStrategy,
        thumbnailQuality = uiState.thumbnailQuality,
        thumbnailFallbackSecond = uiState.thumbnailFallbackSecond,
        controlsAnimationStyle = if (uiState.playerSettings.reduceAnimation) ControlsAnimationStyle.MINIMAL_FADE else uiState.controlsAnimationStyle,
        animationSpeed = uiState.animationSpeed,
        showPlayerNotifications = uiState.showPlayerNotifications,
        enableDoubleTap = uiState.playerSettings.enableDoubleTap,
        doubleTapSeekSeconds = uiState.playerSettings.doubleTapSeekDuration.coerceIn(1, 120),
        doubleTapSeekAreaWidthPercent = uiState.playerSettings.doubleTapSeekAreaWidth,
        doubleTapLeftAction = uiState.playerSettings.doubleTapLeftAction,
        doubleTapCenterAction = uiState.playerSettings.doubleTapCenterAction,
        doubleTapRightAction = uiState.playerSettings.doubleTapRightAction,
        enableSingleTap = uiState.playerSettings.enableSingleTap,
        singleTapSeekSeconds = uiState.playerSettings.singleTapSeekDuration,
        singleTapSeekAreaWidthPercent = uiState.playerSettings.singleTapSeekAreaWidth,
        singleTapLeftAction = uiState.playerSettings.singleTapLeftAction,
        singleTapCenterAction = uiState.playerSettings.singleTapCenterAction,
        singleTapRightAction = uiState.playerSettings.singleTapRightAction,
        singleTapCenterGesture = uiState.playerSettings.singleTapCenterGesture,
        brightnessGesturesEnabled = uiState.playerSettings.brightnessGestures,
        volumeGesturesEnabled = uiState.playerSettings.volumeGestures,
        swapVolumeBrightnessGestures = uiState.playerSettings.swapVolumeBrightness,
        gestureHudOppositeSide = uiState.playerSettings.gestureHudOppositeSide,
        pinchToZoomEnabled = uiState.playerSettings.pinchToZoom,
        pinchToZoomSubtitlesEnabled = uiState.playerSettings.pinchToZoomSubtitles,
        swipeSubtitlesToSeekDialogEnabled = uiState.playerSettings.swipeSubtitlesToSeekDialog,
        horizontalSwipeToSeekEnabled = uiState.playerSettings.horizontalSwipeToSeek,
        swipeUpCenterForPlaylistEnabled = uiState.playerSettings.swipeUpCenterForPlaylist,
        horizontalSwipeSensitivity = uiState.playerSettings.horizontalSwipeSensitivity,
        holdMultiSpeedEnabled = uiState.playerSettings.holdMultiSpeed,
        holdSpeedMultiplier = uiState.playerSettings.holdSpeedMultiplier,
        dynamicSpeedOverlayEnabled = uiState.playerSettings.dynamicSpeedOverlay,
        holdDragMovesSubtitlesEnabled = uiState.playerSettings.holdDragMovesSubtitles,
        swipeOnSubtitleSeeksCuesEnabled = uiState.playerSettings.swipeOnSubtitleSeeksCues,
        onSubtitleSeek = @DontMemoize { forward -> controller.seekToAdjacentSubtitle(forward) },
        mediaPreviousControlEnabled = uiState.playerSettings.mediaPreviousControl,
        mediaPlayPauseControlEnabled = uiState.playerSettings.mediaPlayPauseControl,
        mediaNextControlEnabled = uiState.playerSettings.mediaNextControl,
        onSubtitleScaleChange = @DontMemoize { scale ->
            state.subtitleScale = scale.coerceIn(0.5f, 3.0f)
            val updated = state.liveSubtitleSettings.copy(subtitleScale = state.subtitleScale)
            state.liveSubtitleSettings = updated
            controller.setSubtitleScale(state.subtitleScale.toDouble())
            state.applySubtitleAppearanceDirect(updated)
            persistActiveSubtitleSettings(updated)
        },
        onSubtitlePositionChange = @DontMemoize { position ->
            state.subtitlePosition = position.coerceIn(0f, 150f)
            controller.setSubtitlePosition(state.subtitlePosition.toDouble())
        },
        onSubtitlePositionCommit = @DontMemoize { position ->
            state.subtitlePosition = position.coerceIn(0f, 150f)
            val updated = state.liveSubtitleSettings.copy(subtitlePosition = state.subtitlePosition)
            state.liveSubtitleSettings = updated
            controller.setSubtitlePosition(state.subtitlePosition.toDouble())
            state.applySubtitleAppearanceDirect(updated)
            persistActiveSubtitleSettings(updated)
        },
        subtitleScale = state.subtitleScale,
        subtitlePosition = state.subtitlePosition,
        subtitleSettings = state.liveSubtitleSettings,
        castMediaPath = castMediaPath,
        onCastStarted = { controller.setCastMirrorMuted(true) },
        toneMappingControlAvailable = state.toneMappingControl == true,
        smoothMotionActive = state.smoothMotionOn,
        onVideoOutputSettingsChange = @DontMemoize { updated ->
            val merged = uiState.playerSettings.copy(
                hdrToneMapping = updated.hdrToneMapping,
                autoFrameRate = updated.autoFrameRate,
                deinterlaceMode = updated.deinterlaceMode,
                smoothMotion = updated.smoothMotion,
                audioPassthrough = updated.audioPassthrough
            )
            state.liveSubtitleSettings = state.liveSubtitleSettings.copy(
                hdrToneMapping = merged.hdrToneMapping, autoFrameRate = merged.autoFrameRate,
                deinterlaceMode = merged.deinterlaceMode, smoothMotion = merged.smoothMotion,
                audioPassthrough = merged.audioPassthrough
            )
            PlayerSettings.save(state.context, merged)
            state.onPlayerSettingsChange(merged)
        },
        onSubtitleSettingsChange = @DontMemoize { updated ->
            state.liveSubtitleSettings = updated
            state.subtitleScale = updated.subtitleScale
            state.subtitlePosition = updated.subtitlePosition
            state.applySubtitleAppearanceDirect(updated)
            persistActiveSubtitleSettings(updated)
        },
        onLoadAdvancedAssSource = @DontMemoize { trackId -> controller.readAdvancedAssSource(state.context, trackId) },
        onLoadRawSubtitleSource = @DontMemoize { trackId -> controller.readRawSubtitleSource(state.context, trackId) },
        onRawSubtitlePreview = @DontMemoize { key, text -> controller.setRawSubtitlePreview(key, text) },
        showDoubleTapSeekFeedback = uiState.playerSettings.rippleOnDoubleTap && uiState.playerSettings.showSeekTime,
        showVolumeSliderOverlay = uiState.playerSettings.volumeSliderOverlay,
        showBrightnessSliderOverlay = uiState.playerSettings.brightnessSliderOverlay,
        showHoldSpeedOverlay = uiState.playerSettings.holdSpeedOverlay,
        showAspectRatioFeedback = uiState.playerSettings.aspectRatioFeedback,
        showZoomLevelFeedback = uiState.playerSettings.zoomLevelFeedback,
        showRepeatShuffleFeedback = uiState.playerSettings.repeatShuffleFeedback,
        showActionFeedbackPills = uiState.playerSettings.actionFeedbackPills,
        externalNotification = state.playerNotificationMessage,
        externalNotificationKey = state.playerNotificationKey,
        gestureSensitivityMode = uiState.gestureSensitivityMode,
        onGestureSensitivityModeChange = state.onGestureSensitivityModeChange,
        seekbarStyle = uiState.seekbarStyle,
        onSeekbarStyleChange = state.onSeekbarStyleChange,
        playerLayoutConfig = uiState.playerLayoutConfig,
        onPlayerLayoutConfigChange = state.onPlayerLayoutConfigChange,
        onResetPlayerLayoutConfig = state.onResetPlayerLayoutConfig,
        playerSettings = uiState.playerSettings,
        videoWidth = state.realVideoWidth,
        videoHeight = state.realVideoHeight,
        mediaInfoVideo = currentVideo,
        onlineDirectStreamUrl = remember(currentVideo, onlinePlayback, selectedOnlineQuality, pluginSession) {
            when {
                currentVideo?.isOnline == true -> {
                    onlinePlayback?.qualities?.firstOrNull { it.label == selectedOnlineQuality }?.url
                        ?: onlinePlayback?.qualities?.firstOrNull()?.url
                        ?: OnlineVideoService.toWatchUrl(currentVideo.path)
                }
                currentVideo?.isDirectStream == true -> {
                    pluginSession?.let { s -> s.servers.getOrNull(s.selectedServer)?.link }
                        ?: currentVideo.path
                }
                currentVideo?.isNetworkStream == true -> currentVideo.path
                else -> null
            }
        },
        onlinePlaybackInfo = onlinePlayback
    )
    }
}
