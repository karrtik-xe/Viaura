package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import com.example.ai.TrackTranslationStatus
import com.example.subtitles.generate.TrackGenerationStatus
import com.example.player.ChapterSkipMarker
import com.example.player.LiveSeekRange
import com.example.player.ManualVideoAdjustments
import com.example.player.ViauraPlayerController
import com.example.player.PlayerMediaTrack
import com.example.player.PlayerVideoChapter
import com.example.player.SmartLowerResolutionAdvice
import com.example.player.SmartPlaybackReport
import com.example.player.TrackAudioConfig
import com.example.player.VideoFilterPreset
import com.example.player.VideoMiniSession
import com.example.player.VideoPlayerEngineView
import com.example.ui.components.PassthroughCapabilities
import com.example.ui.components.VideoGlassSource
import com.example.ui.components.VideoOutputCapabilities
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.PlayerLayoutConfig
import com.example.ui.state.PlayerSettings
import com.example.ui.state.SeekbarStyle
import com.example.ui.state.UiState
import com.example.util.OnlineVideoPlayback
import com.example.util.media.HlsVariant
import com.example.util.media.PlaybackFailureInfo
import com.example.util.media.PluginPlaybackSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/**
 * Mutable state container for VideoPlayerScreenImpl, holding playback, track, zoom, stream failover,
 * orientation-exit, and Live Glass surface state across extracted effects and overlay sections.
 * Feature: Video Player State. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */
internal class VideoPlayerScreenState(
    val context: Context,
    val activity: Activity?,
    val coroutineScope: CoroutineScope,
    val myPlayerSessionId: Long,
    val smartPrefs: SharedPreferences,
    val ambiencePrefs: SharedPreferences,
    val onlinePrefs: SharedPreferences,
    val pluginVideoPrefs: SharedPreferences,
    val resolvingQueued: HashSet<String>,
    val miniAdopted: VideoMiniSession?,
    val miniViewHolder: Array<VideoPlayerEngineView?>,
    val controller: ViauraPlayerController,
    val lastAppliedAppearanceKey: Array<PlayerSettings?>,
    val dismissDragAnim: Animatable<Float, AnimationVector1D>,
    val failedServerLinks: HashSet<String>,
    val retriedAt: HashMap<String, Long>,
    val refreshedLinks: HashSet<String>,
    val outputCaps: VideoOutputCapabilities,
    val weakPhone: Boolean,
    val videoGlassSource: VideoGlassSource,
    // Reactive Compose state delegates (keyed identically to the original composable locals)
    wasInLandscapeState: MutableState<Boolean>,
    waitForPortraitBeforeBackState: MutableState<Boolean>,
    entryLoadDelayDoneState: MutableState<Boolean>,
    entryFakeLandscapeState: MutableState<Boolean>,
    playerNotificationMessageState: MutableState<String?>,
    playerNotificationKeyState: MutableLongState,
    currentPlaylistState: MutableState<List<VideoItem>>,
    currentVideoIndexState: MutableIntState,
    isPlayingState: MutableState<Boolean>,
    currentPositionMsState: MutableLongState,
    durationMsState: MutableLongState,
    watchedThresholdReachedState: MutableState<Boolean>,
    playbackSpeedState: MutableDoubleState,
    decoderModeState: MutableState<DecoderMode>,
    repeatModeState: MutableState<PlayerRepeatMode>,
    isShuffleState: MutableState<Boolean>,
    isAudioOnlyState: MutableState<Boolean>,
    aspectRatioModeState: MutableState<AspectRatioMode>,
    videoZoomScaleState: MutableFloatState,
    isPinchZoomingState: MutableState<Boolean>,
    videoPanOffsetState: MutableState<Offset>,
    isPanAndZoomEnabledState: MutableState<Boolean>,
    isVideoFlippedVerticallyState: MutableState<Boolean>,
    isVideoMirroredState: MutableState<Boolean>,
    isPitchCorrectionEnabledState: MutableState<Boolean>,
    isAmbienceEnabledState: MutableState<Boolean>,
    loopPointAState: MutableState<Long?>,
    loopPointBState: MutableState<Long?>,
    brightnessState: MutableFloatState,
    contrastState: MutableFloatState,
    saturationState: MutableFloatState,
    hasManualAudioTrackSelectionState: MutableState<Boolean>,
    selectedAudioTrackIdState: MutableIntState,
    selectedSubtitleTrackIdState: MutableIntState,
    lastTouchedSubtitleTrackIdState: MutableIntState,
    translationStatusByTrackIdState: MutableState<Map<Int, TrackTranslationStatus>>,
    generationStatusByTrackIdState: MutableState<Map<Int, TrackGenerationStatus>>,
    isSubtitleVisibleState: MutableState<Boolean>,
    subtitleOffsetMsState: MutableLongState,
    audioDelayMsState: MutableLongState,
    subtitleScaleState: MutableFloatState,
    subtitlePositionState: MutableFloatState,
    liveSubtitleSettingsState: MutableState<PlayerSettings>,
    showSubtitleFileTreeState: MutableState<Boolean>,
    showAudioFileTreeState: MutableState<Boolean>,
    equalizerEnabledState: MutableState<Boolean>,
    eq60HzState: MutableFloatState,
    eq230HzState: MutableFloatState,
    eq910HzState: MutableFloatState,
    eq3600HzState: MutableFloatState,
    eq14000HzState: MutableFloatState,
    volumeBoostDbState: MutableFloatState,
    equalizerPresetState: MutableState<String>,
    trackAudioConfigsState: MutableState<Map<Int, TrackAudioConfig>>,
    videoFilterPresetState: MutableState<VideoFilterPreset>,
    manualVideoAdjustmentsState: MutableState<ManualVideoAdjustments>,
    miniParkRequestedState: MutableState<Boolean>,
    miniParkedState: MutableState<Boolean>,
    lastLoadedVideoKeyState: MutableState<String?>,
    miniAdoptPendingState: MutableState<Boolean>,
    onlinePlaybackState: MutableState<OnlineVideoPlayback?>,
    selectedOnlineQualityState: MutableState<String?>,
    onlineAutoModeState: MutableState<Boolean>,
    networkRequestHeadersState: MutableState<Map<String, String>>,
    webLinkPlaybackState: MutableState<Boolean>,
    pluginQualityState: MutableState<String?>,
    pluginServerIndexState: MutableIntState,
    hlsVariantsState: MutableState<List<HlsVariant>>,
    hlsSelectedKeyState: MutableState<String>,
    hlsCurrentBandwidthState: MutableState<Long?>,
    queuedResolvingState: MutableState<Boolean>,
    queuedResolveErrorState: MutableState<String?>,
    queuedResolveFailureState: MutableState<PlaybackFailureInfo?>,
    thumbnailBitmapState: MutableState<Bitmap?>,
    hasRenderedInitialFrameState: MutableState<Boolean>,
    lastKnownOrientationState: MutableIntState,
    subtitleDiskSaveJobState: MutableState<Job?>,
    eqDiskSaveJobState: MutableState<Job?>,
    isExitingPlayerState: MutableState<Boolean>,
    exitFromLandscapeState: MutableState<Boolean>,
    exitRotationSignState: MutableState<Float>,
    exitUpsideDownState: MutableState<Boolean>,
    exitWindowReadyState: MutableState<Boolean>,
    exitFreezeFrameBitmapState: MutableState<Bitmap?>,
    reorderKeepKeyState: MutableState<String?>,
    endActionHandledState: MutableState<Boolean>,
    onlineSkipMarkersState: MutableState<List<ChapterSkipMarker>>,
    lastAutoSkippedMarkerIndexState: MutableState<Int?>,
    allServersFailedState: MutableState<Boolean>,
    failoverRunningState: MutableState<Boolean>,
    errorHandlingState: MutableState<Boolean>,
    passthroughCapsState: MutableState<PassthroughCapabilities>,
    val persistVideoStateHolder: State<VideoItem?>,
    val persistSaveOnQuitStateHolder: State<Boolean>,
    val latestCurrentVideoStateHolder: State<VideoItem?>,
    val latestIsPlayingStateHolder: State<Boolean>,
    val realAudioTracksState: State<List<PlayerMediaTrack>>,
    val realSubtitleTracksState: State<List<PlayerMediaTrack>>,
    val realSecondarySubtitleTrackIdState: State<Int>,
    val realChaptersState: State<List<PlayerVideoChapter>>,
    val realVideoWidthState: State<Int>,
    val realVideoHeightState: State<Int>,
    val overrideAssSsaAutoResetEventState: State<Long>,
    val currentChapterTitleState: State<String>,
    val controllerIsPlayingState: State<Boolean>,
    val controllerPlayWhenReadyState: State<Boolean>,
    val controllerPosState: State<Long>,
    val controllerDurState: State<Long>,
    val controllerEofState: State<Boolean>,
    val controllerIsLiveState: State<Boolean>,
    val controllerLiveRangeState: State<LiveSeekRange?>,
    val localPlaybackFailedState: State<Boolean>,
    val isBufferingState: State<Boolean>,
    val isInitialStreamLoadingState: State<Boolean>,
    val controllerHasRenderedFirstFrameState: State<Boolean>,
    val bufferedPositionMsState: State<Long>,
    val streamErrorState: State<String?>,
    val passthroughFailuresState: State<Int>,
    val toneMappingControlState: State<Boolean?>,
    val smoothMotionOnState: State<Boolean>,
    val smartReportState: State<SmartPlaybackReport?>,
    val smartAdviceState: State<SmartLowerResolutionAdvice?>,
    initialUiState: UiState,
    initialVideo: VideoItem?,
    initialPlaylist: List<VideoItem>,
    initialConfiguration: Configuration,
    initialIsLandscape: Boolean,
    initialLifecycleOwner: LifecycleOwner,
    initialModifier: Modifier
) {
    var uiState: UiState = initialUiState
    var video: VideoItem? = initialVideo
    var playlist: List<VideoItem> = initialPlaylist
    var configuration: Configuration = initialConfiguration
    var isLandscape: Boolean = initialIsLandscape
    var lifecycleOwner: LifecycleOwner = initialLifecycleOwner
    var modifier: Modifier = initialModifier

    var onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit = {}
    var onSeekbarStyleChange: (SeekbarStyle) -> Unit = {}
    var onPlayerLayoutConfigChange: (PlayerLayoutConfig) -> Unit = {}
    var onResetPlayerLayoutConfig: () -> Unit = {}
    var onLandscapeChanged: (Boolean) -> Unit = {}
    var onPlayerSettingsChange: (PlayerSettings) -> Unit = {}
    var onBack: () -> Unit = {}

    lateinit var subtitleFilePicker: ActivityResultLauncher<Array<String>>
    lateinit var audioFilePicker: ActivityResultLauncher<Array<String>>
    lateinit var saveSubtitleSettingsDebounced: (PlayerSettings) -> Unit
    lateinit var saveEqualizerSettingsDebounced: ((PlayerSettings) -> PlayerSettings) -> Unit
    lateinit var applySubtitleAppearanceDirect: (PlayerSettings) -> Unit

    var wasInLandscape by wasInLandscapeState
    var waitForPortraitBeforeBack by waitForPortraitBeforeBackState
    var entryLoadDelayDone by entryLoadDelayDoneState
    var entryFakeLandscape by entryFakeLandscapeState
    var playerNotificationMessage by playerNotificationMessageState
    var playerNotificationKey by playerNotificationKeyState
    var currentPlaylist by currentPlaylistState
    var currentVideoIndex by currentVideoIndexState
    var isPlaying by isPlayingState
    var currentPositionMs by currentPositionMsState
    var durationMs by durationMsState
    var watchedThresholdReached by watchedThresholdReachedState
    var playbackSpeed by playbackSpeedState
    var decoderMode by decoderModeState
    var repeatMode by repeatModeState
    var isShuffle by isShuffleState
    var isAudioOnly by isAudioOnlyState
    var aspectRatioMode by aspectRatioModeState
    var videoZoomScale by videoZoomScaleState
    var isPinchZooming by isPinchZoomingState
    var videoPanOffset by videoPanOffsetState
    var isPanAndZoomEnabled by isPanAndZoomEnabledState
    var isVideoFlippedVertically by isVideoFlippedVerticallyState
    var isVideoMirrored by isVideoMirroredState
    var isPitchCorrectionEnabled by isPitchCorrectionEnabledState
    var isAmbienceEnabled by isAmbienceEnabledState
    var loopPointA by loopPointAState
    var loopPointB by loopPointBState
    var brightness by brightnessState
    var contrast by contrastState
    var saturation by saturationState
    var hasManualAudioTrackSelection by hasManualAudioTrackSelectionState
    var selectedAudioTrackId by selectedAudioTrackIdState
    var selectedSubtitleTrackId by selectedSubtitleTrackIdState
    var lastTouchedSubtitleTrackId by lastTouchedSubtitleTrackIdState
    var translationStatusByTrackId by translationStatusByTrackIdState
    var generationStatusByTrackId by generationStatusByTrackIdState
    var subtitleTaskObserverJob: kotlinx.coroutines.Job? = null
    /** Last file revision loaded into the player for each generated track. */
    val subtitleTaskRevisions = HashMap<Int, Int>()
    var isSubtitleVisible by isSubtitleVisibleState
    var subtitleOffsetMs by subtitleOffsetMsState
    var audioDelayMs by audioDelayMsState
    var subtitleScale by subtitleScaleState
    var subtitlePosition by subtitlePositionState
    var liveSubtitleSettings by liveSubtitleSettingsState
    var showSubtitleFileTree by showSubtitleFileTreeState
    var showAudioFileTree by showAudioFileTreeState
    var equalizerEnabled by equalizerEnabledState
    var eq60Hz by eq60HzState
    var eq230Hz by eq230HzState
    var eq910Hz by eq910HzState
    var eq3600Hz by eq3600HzState
    var eq14000Hz by eq14000HzState
    var volumeBoostDb by volumeBoostDbState
    var equalizerPreset by equalizerPresetState
    var trackAudioConfigs by trackAudioConfigsState
    var videoFilterPreset by videoFilterPresetState
    var manualVideoAdjustments by manualVideoAdjustmentsState
    var miniParkRequested by miniParkRequestedState
    var miniParked by miniParkedState
    var lastLoadedVideoKey by lastLoadedVideoKeyState
    var miniAdoptPending by miniAdoptPendingState
    var onlinePlayback by onlinePlaybackState
    var selectedOnlineQuality by selectedOnlineQualityState
    var onlineAutoMode by onlineAutoModeState
    var networkRequestHeaders by networkRequestHeadersState
    var webLinkPlayback by webLinkPlaybackState
    var pluginQuality by pluginQualityState
    var pluginServerIndex by pluginServerIndexState
    var hlsVariants by hlsVariantsState
    var hlsSelectedKey by hlsSelectedKeyState
    var hlsCurrentBandwidth by hlsCurrentBandwidthState
    var queuedResolving by queuedResolvingState
    var queuedResolveError by queuedResolveErrorState
    var queuedResolveFailure by queuedResolveFailureState
    var thumbnailBitmap by thumbnailBitmapState
    var hasRenderedInitialFrame by hasRenderedInitialFrameState
    var lastKnownOrientation by lastKnownOrientationState
    var subtitleDiskSaveJob by subtitleDiskSaveJobState
    var eqDiskSaveJob by eqDiskSaveJobState
    var isExitingPlayer by isExitingPlayerState
    var exitFromLandscape by exitFromLandscapeState
    var exitRotationSign by exitRotationSignState
    var exitUpsideDown by exitUpsideDownState
    var exitWindowReady by exitWindowReadyState
    var exitFreezeFrameBitmap by exitFreezeFrameBitmapState
    var reorderKeepKey by reorderKeepKeyState
    var endActionHandled by endActionHandledState
    var onlineSkipMarkers by onlineSkipMarkersState
    var lastAutoSkippedMarkerIndex by lastAutoSkippedMarkerIndexState
    var allServersFailed by allServersFailedState
    var failoverRunning by failoverRunningState
    var errorHandling by errorHandlingState
    var passthroughCaps by passthroughCapsState

    val persistVideoState: VideoItem? get() = persistVideoStateHolder.value
    val persistSaveOnQuitState: Boolean get() = persistSaveOnQuitStateHolder.value
    val latestCurrentVideo: VideoItem? get() = latestCurrentVideoStateHolder.value
    val latestIsPlaying: Boolean get() = latestIsPlayingStateHolder.value
    val realAudioTracks: List<PlayerMediaTrack> get() = realAudioTracksState.value
    val realSubtitleTracks: List<PlayerMediaTrack> get() = realSubtitleTracksState.value
    val realSecondarySubtitleTrackId: Int get() = realSecondarySubtitleTrackIdState.value
    val realChapters: List<PlayerVideoChapter> get() = realChaptersState.value
    val realVideoWidth: Int get() = realVideoWidthState.value
    val realVideoHeight: Int get() = realVideoHeightState.value
    val overrideAssSsaAutoResetEvent: Long get() = overrideAssSsaAutoResetEventState.value
    val currentChapterTitle: String get() = currentChapterTitleState.value
    val controllerIsPlaying: Boolean get() = controllerIsPlayingState.value
    val controllerPlayWhenReady: Boolean get() = controllerPlayWhenReadyState.value
    val controllerPos: Long get() = controllerPosState.value
    val controllerDur: Long get() = controllerDurState.value
    val controllerEof: Boolean get() = controllerEofState.value
    val controllerIsLive: Boolean get() = controllerIsLiveState.value
    val controllerLiveRange: LiveSeekRange? get() = controllerLiveRangeState.value
    val localPlaybackFailed: Boolean get() = localPlaybackFailedState.value
    val isBuffering: Boolean get() = isBufferingState.value
    val isInitialStreamLoading: Boolean get() = isInitialStreamLoadingState.value
    val controllerHasRenderedFirstFrame: Boolean get() = controllerHasRenderedFirstFrameState.value
    val bufferedPositionMs: Long get() = bufferedPositionMsState.value
    val streamError: String? get() = streamErrorState.value
    val passthroughFailures: Int get() = passthroughFailuresState.value
    val toneMappingControl: Boolean? get() = toneMappingControlState.value
    val smoothMotionOn: Boolean get() = smoothMotionOnState.value
    val smartReport: SmartPlaybackReport? get() = smartReportState.value
    val smartAdvice: SmartLowerResolutionAdvice? get() = smartAdviceState.value

    // Recomputed per-pass snapshots updated by rememberVideoPlayerScreenState
    var entryRequestedMode: String = ""
    var entryVideoIsWide: Boolean = false
    var entryWantsLandscape: Boolean = false
    var entryFakeRotation: Float = 90f
    var currentVideo: VideoItem? = null
    var pluginSession: PluginPlaybackSession? = null
    var resolvedPlayablePath: String = ""
    var skipMarkers: List<ChapterSkipMarker> = emptyList()
    var playlistNames: List<String> = emptyList()
    var dismissThresholdPx: Float = 0f
    var chIsDark: Boolean = false
    var chPageBg: Color = Color.Black
    var chCardH: Dp = 0.dp
    var animatedDisplayScale: Float = 1f
    var targetDisplayScale: Float = 1f
    var pendingSavedSubtitleRestore: com.example.util.VideoSubtitleSelection? = null
    var pendingSavedSubtitleRestoreKey: String? = null

    val channelEligible: Boolean
        get() = uiState.playerSettings.portraitChannelPlayer && currentVideo != null

    val videoTitle: String
        get() = currentVideo?.displayName ?: "Video"

    val totalEpisodes: Int
        get() = if (currentPlaylist.isNotEmpty()) currentPlaylist.size else 1

    val currentEpisodeIndex: Int
        get() = if (currentPlaylist.isNotEmpty()) currentVideoIndex + 1 else 1

    val isWindowPortrait: Boolean
        get() = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    val shouldRotateForExit: Boolean
        get() = isExitingPlayer && isWindowPortrait && exitFromLandscape && (!exitUpsideDown || exitWindowReady)

    val channelMode: Boolean
        get() = channelEligible && !isLandscape && !entryFakeLandscape && !shouldRotateForExit

    val isOnlineStreamOrMedia: Boolean
        get() = controller.onlineStreamMode ||
            controller.directStreamMode ||
            (currentVideo?.let { it.isOnline || it.isDirectStream || it.isNetworkStream } == true)

    fun showNotification(msg: String) {
        if (uiState.showPlayerNotifications && msg.isNotBlank()) {
            playerNotificationMessage = msg
            playerNotificationKey = System.currentTimeMillis()
        }
    }
}
