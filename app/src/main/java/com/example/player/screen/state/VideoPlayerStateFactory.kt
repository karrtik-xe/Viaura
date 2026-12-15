package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ai.TrackTranslationStatus
import com.example.player.ActivePlayerSession
import com.example.player.ChapterSkipDetector
import com.example.player.ChapterSkipMarker
import com.example.player.ManualVideoAdjustments
import com.example.player.ViauraPlayerController
import com.example.player.SkipMarkerType
import com.example.player.VideoFilterPreset
import com.example.player.VideoMiniPlayerManager
import com.example.player.VideoPlayerEngineView
import com.example.player.SubtitleFontManager
import com.example.ui.components.VideoGlassSource
import com.example.ui.components.detectPassthroughCapabilities
import com.example.ui.components.detectVideoOutputCapabilities
import com.example.ui.components.isWeakDeviceForSmoothMotion
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.PlayerLayoutConfig
import com.example.ui.state.PlayerSettings
import com.example.ui.state.SeekbarStyle
import com.example.ui.state.ThemeMode
import com.example.ui.state.UiState
import com.example.ui.theme.DarkBackgroundStart
import com.example.ui.theme.Neutral
import com.example.util.CustomSubtitlePersistenceManager
import com.example.util.OnlineVideoPlayback
import com.example.util.PlaybackHistoryManager
import com.example.util.media.HlsVariant
import com.example.util.media.PlaybackFailureInfo
import com.example.util.media.PluginPlaybackSessions
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Remembered state factory for VideoPlayerScreenImpl, preserving every remember key,
 * default value, flow collection, and file-picker launcher verbatim.
 * Feature: Video Player State. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */
@Composable
internal fun rememberVideoPlayerScreenState(
    video: VideoItem?,
    playlist: List<VideoItem>,
    uiState: UiState,
    onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit,
    onSeekbarStyleChange: (SeekbarStyle) -> Unit,
    onPlayerLayoutConfigChange: (PlayerLayoutConfig) -> Unit,
    onResetPlayerLayoutConfig: () -> Unit,
    onLandscapeChanged: (Boolean) -> Unit,
    onPlayerSettingsChange: (PlayerSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier
): VideoPlayerScreenState {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope {
        CoroutineExceptionHandler { _, t ->
            android.util.Log.e("VideoPlayerScreen", "Uncaught error in a player job (ignored)", t)
        }
    }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val wasInLandscapeState = remember { mutableStateOf(false) }

    val myPlayerSessionId = remember { ActivePlayerSession.currentId }
    val waitForPortraitBeforeBackState = remember { mutableStateOf(false) }
    val entryLoadDelayDoneState = remember { mutableStateOf(false) }

    val entryRequestedMode = uiState.playerSettings.orientation.uppercase()
    val entryVideoIsWide = remember(video?.path) {
        val m = Regex("(\\d+)\\s*[x\u00D7]\\s*(\\d+)").find(video?.resolution.orEmpty())
        val w = m?.groupValues?.getOrNull(1)?.toLongOrNull()
        val h = m?.groupValues?.getOrNull(2)?.toLongOrNull()
        w != null && h != null && w > h
    }
    val entryWantsLandscape = entryRequestedMode == "LANDSCAPE" ||
        entryRequestedMode == "REVERSE_LANDSCAPE" ||
        entryRequestedMode == "SENSOR_LANDSCAPE" ||
        (entryRequestedMode == "VIDEO" && entryVideoIsWide)
    val entryFakeLandscapeState = remember { mutableStateOf(false) }
    val entryFakeRotation = if (entryRequestedMode == "REVERSE_LANDSCAPE") -90f else 90f

    val playerNotificationMessageState = remember { mutableStateOf<String?>(null) }
    val playerNotificationKeyState = remember { mutableLongStateOf(0L) }

    val currentPlaylistState = remember(playlist, video) {
        mutableStateOf(
            if (playlist.isNotEmpty()) playlist
            else listOfNotNull(video)
        )
    }

    val currentVideoIndexState = remember(video, playlist) {
        val initialList = if (playlist.isNotEmpty()) playlist else listOfNotNull(video)
        val target = video
        val byPath = if (target != null && target.path.isNotBlank()) initialList.indexOfFirst { it.path == target.path } else -1
        val byUri = if (byPath < 0 && target != null && target.uri != Uri.EMPTY) initialList.indexOfFirst { it.uri == target.uri } else -1
        val idx = when {
            byPath >= 0 -> byPath
            byUri >= 0 -> byUri
            else -> initialList.indexOfFirst { it.id == video?.id }
        }
        mutableIntStateOf(if (idx >= 0) idx else 0)
    }

    val currentPlaylist by currentPlaylistState
    val currentVideoIndex by currentVideoIndexState
    val currentVideo = remember(currentVideoIndex, currentPlaylist, video) {
        currentPlaylist.getOrNull(currentVideoIndex) ?: video
    }

    val persistVideoStateHolder = rememberUpdatedState(currentVideo)
    val persistSaveOnQuitStateHolder = rememberUpdatedState(uiState.playerSettings.savePositionOnQuit)

    val initialSavedPosition = remember(currentVideo, uiState.playerSettings.savePositionOnQuit) {
        if (uiState.playerSettings.savePositionOnQuit && currentVideo != null) {
            val p = PlaybackHistoryManager.getSavedPosition(
                context = context,
                videoId = currentVideo.id,
                path = currentVideo.path,
                uriString = currentVideo.uri.toString(),
                title = currentVideo.displayName
            )
            if (p > 500L) p else 0L
        } else 0L
    }

    val isPlayingState = remember { mutableStateOf(true) }
    val currentPositionMsState = remember(currentVideo) { mutableLongStateOf(initialSavedPosition) }
    val durationMsState = remember(currentVideo) {
        mutableLongStateOf(if ((currentVideo?.durationMs ?: 0L) > 0L) currentVideo?.durationMs ?: 0L else 0L)
    }
    val watchedThresholdReachedState = remember(currentVideo) { mutableStateOf(false) }
    val playbackSpeedState = remember { mutableDoubleStateOf(1.0) }
    val smartPrefs = remember { context.getSharedPreferences("smart_playback", Context.MODE_PRIVATE) }
    val decoderModeState = remember {
        mutableStateOf(
            runCatching { DecoderMode.valueOf(smartPrefs.getString("decoder_mode", DecoderMode.AUTO.name) ?: DecoderMode.AUTO.name) }
                .getOrDefault(DecoderMode.AUTO)
        )
    }
    val repeatModeState = remember { mutableStateOf(PlayerRepeatMode.OFF) }
    val isShuffleState = remember { mutableStateOf(false) }
    val isAudioOnlyState = remember { mutableStateOf(false) }
    val aspectRatioModeState = remember { mutableStateOf(AspectRatioMode.FIT) }

    val videoZoomScaleState = remember { mutableFloatStateOf(1.0f) }
    val isPinchZoomingState = remember { mutableStateOf(false) }
    val videoPanOffsetState = remember { mutableStateOf(Offset.Zero) }
    val isPanAndZoomEnabledState = remember { mutableStateOf(false) }
    val isVideoFlippedVerticallyState = remember(currentVideo) { mutableStateOf(false) }
    val isVideoMirroredState = remember(currentVideo) { mutableStateOf(false) }
    val isPitchCorrectionEnabledState = remember { mutableStateOf(true) }
    val ambiencePrefs = remember { context.getSharedPreferences("viaura_player_extras", Context.MODE_PRIVATE) }
    val isAmbienceEnabledState = remember { mutableStateOf(ambiencePrefs.getBoolean("ambience_mode", false)) }

    val loopPointAState = remember { mutableStateOf<Long?>(null) }
    val loopPointBState = remember { mutableStateOf<Long?>(null) }

    val initialBrightness = remember(currentVideo, uiState.playerSettings.rememberBrightness) {
        val remembered = if (uiState.playerSettings.rememberBrightness) {
            context.getSharedPreferences("viaura_display", Context.MODE_PRIVATE)
                .getFloat("remembered_brightness", Float.NaN)
                .takeIf { it.isFinite() }
        } else null
        remembered ?: run {
            val wBright = activity?.window?.attributes?.screenBrightness ?: -1f
            if (wBright in 0.01f..1.0f) wBright
            else {
                try {
                    val sys = android.provider.Settings.System.getInt(
                        context.contentResolver,
                        android.provider.Settings.System.SCREEN_BRIGHTNESS
                    )
                    (sys / 255f).coerceIn(0.05f, 1.0f)
                } catch (_: Throwable) {
                    0.5f
                }
            }
        }
    }
    val brightnessState = remember { mutableFloatStateOf(initialBrightness) }
    val contrastState = remember { mutableFloatStateOf(1.0f) }
    val saturationState = remember { mutableFloatStateOf(1.0f) }

    val hasManualAudioTrackSelectionState = remember(currentVideo) { mutableStateOf(false) }
    val selectedAudioTrackIdState = remember { mutableIntStateOf(1) }
    val selectedSubtitleTrackIdState = remember(currentVideo) { mutableIntStateOf(0) }
    val lastTouchedSubtitleTrackIdState = remember(currentVideo) { mutableIntStateOf(0) }
    val translationStatusByTrackIdState = remember { mutableStateOf<Map<Int, TrackTranslationStatus>>(emptyMap()) }
    val isSubtitleVisibleState = remember(currentVideo) { mutableStateOf(false) }
    val subtitleOffsetMsState = remember { mutableLongStateOf(0L) }
    val audioDelayMsState = remember { mutableLongStateOf(0L) }
    val subtitleScaleState = remember(uiState.playerSettings.subtitleScale) { mutableFloatStateOf(uiState.playerSettings.subtitleScale) }
    val subtitlePositionState = remember(uiState.playerSettings.subtitlePosition) { mutableFloatStateOf(uiState.playerSettings.subtitlePosition) }
    val liveSubtitleSettingsState = remember { mutableStateOf(uiState.playerSettings) }
    val showSubtitleFileTreeState = remember { mutableStateOf(false) }
    val showAudioFileTreeState = remember { mutableStateOf(false) }

    val equalizerEnabledState = remember { mutableStateOf(uiState.playerSettings.equalizerEnabled) }
    val eq60HzState = remember { mutableFloatStateOf(uiState.playerSettings.equalizer60Hz) }
    val eq230HzState = remember { mutableFloatStateOf(uiState.playerSettings.equalizer230Hz) }
    val eq910HzState = remember { mutableFloatStateOf(uiState.playerSettings.equalizer910Hz) }
    val eq3600HzState = remember { mutableFloatStateOf(uiState.playerSettings.equalizer3600Hz) }
    val eq14000HzState = remember { mutableFloatStateOf(uiState.playerSettings.equalizer14000Hz) }
    val volumeBoostDbState = remember { mutableFloatStateOf(uiState.playerSettings.equalizerVolumeBoostDb) }
    val equalizerPresetState = remember { mutableStateOf(uiState.playerSettings.equalizerPreset) }
    val trackAudioConfigsState = remember {
        mutableStateOf(PlayerSettings.parseTrackAudioConfigs(uiState.playerSettings.trackAudioConfigsJson))
    }

    val videoFilterPresetState = remember {
        mutableStateOf(VideoFilterPreset.fromId(uiState.playerSettings.videoFilterPreset))
    }
    val manualVideoAdjustmentsState = remember {
        mutableStateOf(
            ManualVideoAdjustments(
                brightness = uiState.playerSettings.videoBrightness,
                contrast = uiState.playerSettings.videoContrast,
                saturation = uiState.playerSettings.videoSaturation,
                vibrance = uiState.playerSettings.videoVibrance,
                gamma = uiState.playerSettings.videoGamma,
                shadows = uiState.playerSettings.videoShadows,
                sharpness = uiState.playerSettings.videoSharpness,
                denoise = uiState.playerSettings.videoDenoise,
                hue = uiState.playerSettings.videoHue,
                temperature = uiState.playerSettings.videoTemperature,
                tint = uiState.playerSettings.videoTint,
                deband = uiState.playerSettings.videoDeband,
                anime4k = uiState.playerSettings.videoAnime4k
            )
        )
    }

    val miniAdopted = remember { VideoMiniPlayerManager.claimFor(video) }
    val miniViewHolder = remember { arrayOfNulls<VideoPlayerEngineView>(1) }
    val miniParkRequestedState = remember { mutableStateOf(false) }
    val miniParkedState = remember { mutableStateOf(false) }
    val lastLoadedVideoKeyState = remember { mutableStateOf<String?>(miniAdopted?.loadedKey) }
    val miniAdoptPendingState = remember { mutableStateOf(miniAdopted != null) }

    val onlinePlaybackState = remember(currentVideo) { mutableStateOf<OnlineVideoPlayback?>(null) }
    val selectedOnlineQualityState = remember(currentVideo) { mutableStateOf<String?>(null) }
    val onlineAutoModeState = remember(currentVideo) { mutableStateOf(false) }
    val onlinePrefs = remember { context.getSharedPreferences("viaura_online_video", Context.MODE_PRIVATE) }
    val networkRequestHeadersState = remember(currentVideo) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val webLinkPlaybackState = remember(currentVideo) { mutableStateOf(false) }

    val pluginSession = remember(currentVideo) {
        currentVideo?.takeIf { it.isDirectStream }?.let { PluginPlaybackSessions.get(it.path) }
    }
    val pluginQualityState = remember(currentVideo) { mutableStateOf(pluginSession?.selectedQuality) }
    val pluginServerIndexState = remember { mutableIntStateOf(pluginSession?.selectedServer ?: 0) }
    val hlsVariantsState = remember { mutableStateOf<List<HlsVariant>>(emptyList()) }
    val hlsSelectedKeyState = remember { mutableStateOf("auto") }
    val hlsCurrentBandwidthState = remember { mutableStateOf<Long?>(null) }
    val pluginVideoPrefs = remember { context.getSharedPreferences("viaura_plugin_video", Context.MODE_PRIVATE) }
    val resolvingQueued = remember { HashSet<String>() }
    val queuedResolvingState = remember { mutableStateOf(false) }
    val queuedResolveErrorState = remember { mutableStateOf<String?>(null) }
    val queuedResolveFailureState = remember { mutableStateOf<PlaybackFailureInfo?>(null) }

    val thumbnailCacheKey = remember(currentVideo, uiState.thumbnailStrategy, uiState.thumbnailQuality, uiState.thumbnailFallbackSecond) {
        currentVideo?.let { "${it.id}|${it.path}|${uiState.thumbnailStrategy.name}|${uiState.thumbnailQuality.name}" }
    }
    val thumbnailBitmapState = remember(thumbnailCacheKey) {
        mutableStateOf<android.graphics.Bitmap?>(null)
    }
    val hasRenderedInitialFrameState = remember(currentVideo) { mutableStateOf(miniAdopted != null) }

    val controller = remember { miniAdopted?.controller ?: ViauraPlayerController() }
    val lastKnownOrientationState = remember { mutableIntStateOf(configuration.orientation) }
    val resolvedPlayablePath = remember(currentVideo) {
        if (currentVideo != null) {
            getPlayableFilePath(context, currentVideo.uri, currentVideo.path)
        } else ""
    }

    val realAudioTracksState = controller.audioTracks.collectAsState()
    val realSubtitleTracksState = controller.subtitleTracks.collectAsState()
    val realSecondarySubtitleTrackIdState = controller.secondarySubtitleTrackId.collectAsState()
    val realChaptersState = controller.chapters.collectAsState()
    val realVideoWidthState = controller.videoWidth.collectAsState()
    val realVideoHeightState = controller.videoHeight.collectAsState()
    val overrideAssSsaAutoResetEventState = controller.overrideAssSsaAutoResetEvent.collectAsState()

    val currentPosVal by currentPositionMsState
    val currentEpisodeIdx = if (currentPlaylist.isNotEmpty()) currentVideoIndex + 1 else 1
    val realChapters by realChaptersState
    val currentChapterTitleState = remember(realChapters, currentPosVal, currentEpisodeIdx) {
        derivedStateOf {
            if (realChapters.isNotEmpty()) {
                val chap = realChapters.filter { it.timeMs <= currentPosVal }.maxByOrNull { it.timeMs }
                    ?: realChapters.firstOrNull()
                chap?.title ?: "Chapter $currentEpisodeIdx"
            } else {
                "Chapter $currentEpisodeIdx"
            }
        }
    }

    val controllerIsPlayingState = controller.isPlaying.collectAsState()
    val controllerPlayWhenReadyState = controller.playWhenReady.collectAsState()
    val controllerPosState = produceState(controller.currentPositionMs.value, controller) {
        controller.currentPositionMs.collect { v ->
            if (v < value || v - value >= 200L) value = v
        }
    }
    val controllerDurState = controller.durationMs.collectAsState()
    val controllerEofState = controller.eofReached.collectAsState()
    val controllerIsLiveState = controller.isLiveStream.collectAsState()
    val controllerLiveRangeState = controller.liveSeekRange.collectAsState()

    val subtitleDiskSaveJobState = remember { mutableStateOf<Job?>(null) }
    val saveSubtitleSettingsDebounced: (PlayerSettings) -> Unit = remember(coroutineScope, context) {
        { settings ->
            subtitleDiskSaveJobState.value?.cancel()
            subtitleDiskSaveJobState.value = coroutineScope.launch(Dispatchers.IO) {
                delay(300L)
                PlayerSettings.save(context, settings)
            }
        }
    }

    val eqDiskSaveJobState = remember { mutableStateOf<Job?>(null) }
    val saveEqualizerSettingsDebounced: ((PlayerSettings) -> PlayerSettings) -> Unit = remember(coroutineScope, context) {
        { transform ->
            eqDiskSaveJobState.value?.cancel()
            eqDiskSaveJobState.value = coroutineScope.launch(Dispatchers.IO) {
                delay(300L)
                val current = PlayerSettings.load(context)
                PlayerSettings.save(context, transform(current))
            }
        }
    }

    val lastAppliedAppearanceKey = remember(controller) { arrayOfNulls<PlayerSettings>(1) }
    val cachedFontKeyAndFamily = remember(controller) { arrayOfNulls<String>(2) }
    val applySubtitleAppearanceDirect: (PlayerSettings) -> Unit = remember(controller, context) {
        appearance@{ settings ->
            controller.setAdvancedAssState(
                enabled = settings.advancedAssEnabled,
                overridesJson = settings.assStyleOverridesJson
            )
            controller.setRawSubtitleEditorEnabled(settings.rawSubtitleEditorEnabled)
            val appearanceKey = settings.copy(assStyleOverridesJson = "", rawSubtitleEditorEnabled = false)
            if (lastAppliedAppearanceKey[0] == appearanceKey) return@appearance
            lastAppliedAppearanceKey[0] = appearanceKey
            val fontCacheKey = "${settings.selectedSubtitleFont}|${settings.showVideoEmbeddedSubtitleFonts}|${settings.subtitleFontsReloadNonce}"
            val selectedFamily = if (cachedFontKeyAndFamily[0] == fontCacheKey) {
                cachedFontKeyAndFamily[1]
            } else {
                val resolved = settings.selectedSubtitleFont
                    .takeIf { it.isNotBlank() }
                    ?.let { name ->
                        val installed = SubtitleFontManager.getInstalledFonts(
                            context,
                            includeVideoExtracted = settings.showVideoEmbeddedSubtitleFonts
                        )
                        val matchedFile = installed.firstOrNull { it.name.equals(name, ignoreCase = true) }
                            ?: installed.firstOrNull { it.nameWithoutExtension.equals(name, ignoreCase = true) }
                            ?: installed.firstOrNull { SubtitleFontManager.getOriginalFontName(it).equals(name, ignoreCase = true) }
                        matchedFile?.let { file -> SubtitleFontManager.getRenderFontName(file) } ?: name
                    }
                cachedFontKeyAndFamily[0] = fontCacheKey
                cachedFontKeyAndFamily[1] = resolved
                resolved
            }
            controller.applySubtitleAppearance(
                bold = settings.subtitleBold,
                italic = settings.subtitleItalic,
                underline = settings.subtitleUnderline,
                alignment = settings.subtitleAlignment,
                fontSize = settings.subtitleFontSize,
                borderStyle = settings.subtitleBorderStyle,
                borderSize = settings.subtitleBorderSize,
                shadowOffset = settings.subtitleShadowOffset,
                shadowBlur = settings.subtitleShadowBlur,
                backgroundPadding = settings.subtitleBackgroundPadding,
                textColorArgb = (settings.subtitleTextColor and 0xFFFFFFFFL).toInt(),
                borderColorArgb = (settings.subtitleBorderColor and 0xFFFFFFFFL).toInt(),
                backgroundColorArgb = (settings.subtitleBackgroundColor and 0xFFFFFFFFL).toInt(),
                shadowColorArgb = (settings.subtitleShadowColor and 0xFFFFFFFFL).toInt(),
                overrideAssSsa = settings.overrideAssSsaSubtitles,
                scaleWithWindow = settings.scaleSubtitlesByWindow,
                scale = settings.subtitleScale,
                position = settings.subtitlePosition,
                blendWithVideo = settings.subtitleBlendWithVideo,
                fontDirectory = SubtitleFontManager.getSubFontsDir(context).absolutePath,
                fontFamily = selectedFamily,
                letterSpacing = settings.subtitleLetterSpacing,
                shadowOffsetX = settings.subtitleShadowOffsetX,
                shadowOffsetY = settings.subtitleShadowOffsetY
            )
        }
    }

    val isExitingPlayerState = remember { mutableStateOf(false) }
    val exitFromLandscapeState = remember { mutableStateOf(false) }
    val exitRotationSignState = remember { mutableStateOf(90f) }
    val exitUpsideDownState = remember { mutableStateOf(false) }
    val exitWindowReadyState = remember { mutableStateOf(false) }
    val exitFreezeFrameBitmapState = remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val dismissDragAnim = remember { Animatable(0f) }

    val localPlaybackFailedState = controller.playbackFailed.collectAsState()
    val reorderKeepKeyState = remember { mutableStateOf<String?>(null) }
    val endActionHandledState = remember { mutableStateOf(false) }
    val onlineSkipMarkersState = remember(currentVideo) { mutableStateOf<List<ChapterSkipMarker>>(emptyList()) }

    val onlineSkipMarkers by onlineSkipMarkersState
    val durationMsVal by durationMsState
    val skipMarkers = remember(
        realChapters,
        onlineSkipMarkers,
        durationMsVal,
        uiState.playerSettings.detectChapterIntroOutro,
        uiState.playerSettings.customOpeningKeywords,
        uiState.playerSettings.customEndingKeywords
    ) {
        (ChapterSkipDetector.detectSkipMarkers(
            chapters = realChapters,
            durationMs = durationMsVal,
            settings = uiState.playerSettings
        ) + onlineSkipMarkers).distinctBy {
            Triple(it.type, it.startTimeMs, it.endTimeMs)
        }.sortedBy { it.startTimeMs }
    }
    val lastAutoSkippedMarkerIndexState = remember(currentVideo?.path) { mutableStateOf<Int?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestCurrentVideoStateHolder = rememberUpdatedState(currentVideo)
    val latestIsPlayingStateHolder = rememberUpdatedState(isPlayingState.value)

    val isBufferingState = controller.isBuffering.collectAsState()
    val isInitialStreamLoadingState = controller.isInitialStreamLoading.collectAsState()
    val controllerHasRenderedFirstFrameState = controller.hasRenderedFirstFrame.collectAsState()
    val bufferedPositionMsState = controller.bufferedPositionMs.collectAsState()
    val allServersFailedState = remember { mutableStateOf(false) }
    val failedServerLinks = remember(currentVideo) { HashSet<String>() }
    val failoverRunningState = remember { mutableStateOf(false) }
    val streamErrorState = controller.errorMessage.collectAsState()
    val retriedAt = remember(currentVideo) { HashMap<String, Long>() }
    val refreshedLinks = remember(currentVideo) { HashSet<String>() }
    val errorHandlingState = remember { mutableStateOf(false) }

    val outputCaps = remember { detectVideoOutputCapabilities(context) }
    val weakPhone = remember { isWeakDeviceForSmoothMotion(context) }
    val passthroughCapsState = remember { mutableStateOf(detectPassthroughCapabilities(context)) }
    val passthroughFailuresState = controller.passthroughFailedEvents.collectAsState()
    val toneMappingControlState = controller.toneMappingControlAvailable.collectAsState()
    val smoothMotionOnState = controller.smoothMotionActive.collectAsState()
    val smartReportState = controller.smartPlaybackReport.collectAsState()
    val smartAdviceState = controller.smartLowerResolutionAdvice.collectAsState()

    val playlistNames = remember(playlist) {
        if (playlist.isNotEmpty()) playlist.map { it.displayName }
        else listOf(currentVideo?.displayName ?: "Video")
    }
    val dismissThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }

    val chIsDark = uiState.themeMode == ThemeMode.DARK ||
        (uiState.themeMode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    val chPageBg = when {
        chIsDark && uiState.amoledBlackMode -> DarkBackgroundStart
        chIsDark -> Neutral.D1B2630
        uiState.themeMode == ThemeMode.SYSTEM -> Neutral.FFFFFF
        else -> Neutral.DAE3E9
    }
    val chScale = (0.85f + 0.15f * ((uiState.appScale.coerceIn(1f, 100f) - 1f) / 99f)).coerceIn(0.85f, 1.00f)
    val chHPad = (14f * chScale).dp
    val rw = realVideoWidthState.value
    val rh = realVideoHeightState.value
    val chRatioTarget = if (rw > 0 && rh > 0) (rw.toFloat() / rh.toFloat()).coerceIn(0.5f, 2.4f) else 16f / 9f
    var chRatioStable by remember { mutableStateOf(chRatioTarget) }
    if (kotlin.math.abs(chRatioStable - chRatioTarget) > 0.02f) chRatioStable = chRatioTarget
    val chRatio = chRatioStable
    val chCardW = configuration.screenWidthDp.dp - chHPad * 2
    val chCardMaxH = (configuration.screenHeightDp * (if (chRatio < 1f) 0.72f else 0.5f)).dp
    val chCardH = (chCardW / chRatio).coerceAtMost(chCardMaxH)

    val videoGlassSource = remember { VideoGlassSource() }

    val state = remember {
        VideoPlayerScreenState(
            context = context,
            activity = activity,
            coroutineScope = coroutineScope,
            myPlayerSessionId = myPlayerSessionId,
            smartPrefs = smartPrefs,
            ambiencePrefs = ambiencePrefs,
            onlinePrefs = onlinePrefs,
            pluginVideoPrefs = pluginVideoPrefs,
            resolvingQueued = resolvingQueued,
            miniAdopted = miniAdopted,
            miniViewHolder = miniViewHolder,
            controller = controller,
            lastAppliedAppearanceKey = lastAppliedAppearanceKey,
            dismissDragAnim = dismissDragAnim,
            failedServerLinks = failedServerLinks,
            retriedAt = retriedAt,
            refreshedLinks = refreshedLinks,
            outputCaps = outputCaps,
            weakPhone = weakPhone,
            videoGlassSource = videoGlassSource,
            wasInLandscapeState = wasInLandscapeState,
            waitForPortraitBeforeBackState = waitForPortraitBeforeBackState,
            entryLoadDelayDoneState = entryLoadDelayDoneState,
            entryFakeLandscapeState = entryFakeLandscapeState,
            playerNotificationMessageState = playerNotificationMessageState,
            playerNotificationKeyState = playerNotificationKeyState,
            currentPlaylistState = currentPlaylistState,
            currentVideoIndexState = currentVideoIndexState,
            isPlayingState = isPlayingState,
            currentPositionMsState = currentPositionMsState,
            durationMsState = durationMsState,
            watchedThresholdReachedState = watchedThresholdReachedState,
            playbackSpeedState = playbackSpeedState,
            decoderModeState = decoderModeState,
            repeatModeState = repeatModeState,
            isShuffleState = isShuffleState,
            isAudioOnlyState = isAudioOnlyState,
            aspectRatioModeState = aspectRatioModeState,
            videoZoomScaleState = videoZoomScaleState,
            isPinchZoomingState = isPinchZoomingState,
            videoPanOffsetState = videoPanOffsetState,
            isPanAndZoomEnabledState = isPanAndZoomEnabledState,
            isVideoFlippedVerticallyState = isVideoFlippedVerticallyState,
            isVideoMirroredState = isVideoMirroredState,
            isPitchCorrectionEnabledState = isPitchCorrectionEnabledState,
            isAmbienceEnabledState = isAmbienceEnabledState,
            loopPointAState = loopPointAState,
            loopPointBState = loopPointBState,
            brightnessState = brightnessState,
            contrastState = contrastState,
            saturationState = saturationState,
            hasManualAudioTrackSelectionState = hasManualAudioTrackSelectionState,
            selectedAudioTrackIdState = selectedAudioTrackIdState,
            selectedSubtitleTrackIdState = selectedSubtitleTrackIdState,
            lastTouchedSubtitleTrackIdState = lastTouchedSubtitleTrackIdState,
            translationStatusByTrackIdState = translationStatusByTrackIdState,
            isSubtitleVisibleState = isSubtitleVisibleState,
            subtitleOffsetMsState = subtitleOffsetMsState,
            audioDelayMsState = audioDelayMsState,
            subtitleScaleState = subtitleScaleState,
            subtitlePositionState = subtitlePositionState,
            liveSubtitleSettingsState = liveSubtitleSettingsState,
            showSubtitleFileTreeState = showSubtitleFileTreeState,
            showAudioFileTreeState = showAudioFileTreeState,
            equalizerEnabledState = equalizerEnabledState,
            eq60HzState = eq60HzState,
            eq230HzState = eq230HzState,
            eq910HzState = eq910HzState,
            eq3600HzState = eq3600HzState,
            eq14000HzState = eq14000HzState,
            volumeBoostDbState = volumeBoostDbState,
            equalizerPresetState = equalizerPresetState,
            trackAudioConfigsState = trackAudioConfigsState,
            videoFilterPresetState = videoFilterPresetState,
            manualVideoAdjustmentsState = manualVideoAdjustmentsState,
            miniParkRequestedState = miniParkRequestedState,
            miniParkedState = miniParkedState,
            lastLoadedVideoKeyState = lastLoadedVideoKeyState,
            miniAdoptPendingState = miniAdoptPendingState,
            onlinePlaybackState = onlinePlaybackState,
            selectedOnlineQualityState = selectedOnlineQualityState,
            onlineAutoModeState = onlineAutoModeState,
            networkRequestHeadersState = networkRequestHeadersState,
            webLinkPlaybackState = webLinkPlaybackState,
            pluginQualityState = pluginQualityState,
            pluginServerIndexState = pluginServerIndexState,
            hlsVariantsState = hlsVariantsState,
            hlsSelectedKeyState = hlsSelectedKeyState,
            hlsCurrentBandwidthState = hlsCurrentBandwidthState,
            queuedResolvingState = queuedResolvingState,
            queuedResolveErrorState = queuedResolveErrorState,
            queuedResolveFailureState = queuedResolveFailureState,
            thumbnailBitmapState = thumbnailBitmapState,
            hasRenderedInitialFrameState = hasRenderedInitialFrameState,
            lastKnownOrientationState = lastKnownOrientationState,
            subtitleDiskSaveJobState = subtitleDiskSaveJobState,
            eqDiskSaveJobState = eqDiskSaveJobState,
            isExitingPlayerState = isExitingPlayerState,
            exitFromLandscapeState = exitFromLandscapeState,
            exitRotationSignState = exitRotationSignState,
            exitUpsideDownState = exitUpsideDownState,
            exitWindowReadyState = exitWindowReadyState,
            exitFreezeFrameBitmapState = exitFreezeFrameBitmapState,
            reorderKeepKeyState = reorderKeepKeyState,
            endActionHandledState = endActionHandledState,
            onlineSkipMarkersState = onlineSkipMarkersState,
            lastAutoSkippedMarkerIndexState = lastAutoSkippedMarkerIndexState,
            allServersFailedState = allServersFailedState,
            failoverRunningState = failoverRunningState,
            errorHandlingState = errorHandlingState,
            passthroughCapsState = passthroughCapsState,
            persistVideoStateHolder = persistVideoStateHolder,
            persistSaveOnQuitStateHolder = persistSaveOnQuitStateHolder,
            latestCurrentVideoStateHolder = latestCurrentVideoStateHolder,
            latestIsPlayingStateHolder = latestIsPlayingStateHolder,
            realAudioTracksState = realAudioTracksState,
            realSubtitleTracksState = realSubtitleTracksState,
            realSecondarySubtitleTrackIdState = realSecondarySubtitleTrackIdState,
            realChaptersState = realChaptersState,
            realVideoWidthState = realVideoWidthState,
            realVideoHeightState = realVideoHeightState,
            overrideAssSsaAutoResetEventState = overrideAssSsaAutoResetEventState,
            currentChapterTitleState = currentChapterTitleState,
            controllerIsPlayingState = controllerIsPlayingState,
            controllerPlayWhenReadyState = controllerPlayWhenReadyState,
            controllerPosState = controllerPosState,
            controllerDurState = controllerDurState,
            controllerEofState = controllerEofState,
            controllerIsLiveState = controllerIsLiveState,
            controllerLiveRangeState = controllerLiveRangeState,
            localPlaybackFailedState = localPlaybackFailedState,
            isBufferingState = isBufferingState,
            isInitialStreamLoadingState = isInitialStreamLoadingState,
            controllerHasRenderedFirstFrameState = controllerHasRenderedFirstFrameState,
            bufferedPositionMsState = bufferedPositionMsState,
            streamErrorState = streamErrorState,
            passthroughFailuresState = passthroughFailuresState,
            toneMappingControlState = toneMappingControlState,
            smoothMotionOnState = smoothMotionOnState,
            smartReportState = smartReportState,
            smartAdviceState = smartAdviceState,
            initialUiState = uiState,
            initialVideo = video,
            initialPlaylist = playlist,
            initialConfiguration = configuration,
            initialIsLandscape = isLandscape,
            initialLifecycleOwner = lifecycleOwner,
            initialModifier = modifier
        )
    }

    val subtitleFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    val subFileName = try {
                        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIdx != -1 && cursor.moveToFirst()) cursor.getString(nameIdx) else null
                        }
                    } catch (_: Throwable) { null } ?: "imported_sub_${System.currentTimeMillis() % 10000}.ass"

                    val previousPrimaryId = controller.subtitleTracks.value.firstOrNull { it.isSelected }?.id ?: state.selectedSubtitleTrackId
                    val persistentSubFile = withContext(Dispatchers.IO) {
                        CustomSubtitlePersistenceManager.persistSubtitleFromUri(context, uri, subFileName)
                    }

                    if (persistentSubFile != null && persistentSubFile.exists() && persistentSubFile.length() > 0) {
                        val attachedPath = state.attachUploadedSubtitle(
                            filePath = persistentSubFile.absolutePath,
                            originalName = subFileName,
                            sourceUri = uri.toString()
                        ) ?: persistentSubFile.absolutePath
                        val addedSubId = withContext(Dispatchers.IO) {
                            controller.addExternalSubtitle(attachedPath, context, originalName = subFileName, select = true)
                        }
                        val targetId = addedSubId?.takeIf { it > 0 } ?: controller.subtitleTracks.value.lastOrNull()?.id ?: 0
                        if (targetId > 0) {
                            state.promoteNewSubtitleToPrimary(targetId, previousPrimaryId)
                        }
                        state.showNotification("Loaded Subtitle: $subFileName")
                    } else {
                        state.showNotification("Failed to load subtitle file")
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    state.showNotification("Error loading subtitle: ${e.message}")
                }
            }
        }
    }

    val audioFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    val audioFileName = try {
                        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIdx != -1 && cursor.moveToFirst()) cursor.getString(nameIdx) else null
                        }
                    } catch (_: Throwable) { null } ?: "imported_audio_${System.currentTimeMillis() % 10000}.mp3"

                    val tempAssetsDir = File(context.cacheDir, "temp_player_assets").apply { mkdirs() }
                    val tempAudioFile = File(tempAssetsDir, audioFileName)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tempAudioFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }

                    if (tempAudioFile.exists() && tempAudioFile.length() > 0) {
                        state.hasManualAudioTrackSelection = true
                        val addedAudioId = controller.addExternalAudio(tempAudioFile.absolutePath, originalName = audioFileName)
                        if (addedAudioId != null && addedAudioId > 0) {
                            state.selectedAudioTrackId = addedAudioId
                            controller.setAudioTrack(addedAudioId)
                        } else {
                            val lastTrack = controller.audioTracks.value.lastOrNull()?.id
                            if (lastTrack != null && lastTrack > 0) {
                                state.selectedAudioTrackId = lastTrack
                                controller.setAudioTrack(lastTrack)
                            }
                        }
                        state.showNotification("Loaded Audio Track: $audioFileName")
                    } else {
                        state.showNotification("Failed to load audio file")
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    state.showNotification("Error loading audio: ${e.message}")
                }
            }
        }
    }

    state.uiState = uiState
    state.video = video
    state.playlist = playlist
    state.configuration = configuration
    state.isLandscape = isLandscape
    state.lifecycleOwner = lifecycleOwner
    state.modifier = modifier
    state.onGestureSensitivityModeChange = onGestureSensitivityModeChange
    state.onSeekbarStyleChange = onSeekbarStyleChange
    state.onPlayerLayoutConfigChange = onPlayerLayoutConfigChange
    state.onResetPlayerLayoutConfig = onResetPlayerLayoutConfig
    state.onLandscapeChanged = onLandscapeChanged
    state.onPlayerSettingsChange = onPlayerSettingsChange
    state.onBack = onBack
    state.subtitleFilePicker = subtitleFilePicker
    state.audioFilePicker = audioFilePicker
    state.saveSubtitleSettingsDebounced = saveSubtitleSettingsDebounced
    state.saveEqualizerSettingsDebounced = saveEqualizerSettingsDebounced
    state.applySubtitleAppearanceDirect = applySubtitleAppearanceDirect
    state.entryRequestedMode = entryRequestedMode
    state.entryVideoIsWide = entryVideoIsWide
    state.entryWantsLandscape = entryWantsLandscape
    state.entryFakeRotation = entryFakeRotation
    state.currentVideo = currentVideo
    state.pluginSession = pluginSession
    state.resolvedPlayablePath = resolvedPlayablePath
    state.skipMarkers = skipMarkers
    state.playlistNames = playlistNames
    state.dismissThresholdPx = dismissThresholdPx
    state.chIsDark = chIsDark
    state.chPageBg = chPageBg
    state.chCardH = chCardH

    return state
}
