package com.example.player

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Handler
import android.os.Looper
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.text.Cue
import androidx.media3.exoplayer.ExoPlayer
import com.example.ai.AiFeaturesSettings
import com.example.ai.SubtitleTranslationService
import com.example.ui.state.HwAccelMode
import com.example.util.StreamRequestOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Main Media3 ExoPlayer + Xe (:xe libass) controller facade for Viaura video playback.
 * Replaces the legacy xe controller while keeping the same clean StateFlow and method contract.
 * Feature: Media3 ExoPlayer Engine. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */
class ViauraPlayerController {
    @Volatile internal var isReleased = false
    @Volatile internal var engineView: VideoPlayerEngineView? = null
    @Volatile internal var exoPlayer: ExoPlayer? = null
    internal val mainHandler = Handler(Looper.getMainLooper())
    internal val releaseGuard = Any()
    internal val playerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    internal var controllerScope: CoroutineScope? = null
    internal var pollingJob: Job? = null

    @Volatile internal var currentFilePath: String? = null
    @Volatile internal var pendingFilePath: String? = null
    @Volatile internal var pendingStartPositionMs: Long = 0L
    @Volatile internal var mediaReady: Boolean = false

    val isAlive: Boolean get() = !isReleased

    // ---- External / built-in track bookkeeping ----
    internal val externalSubtitles = CopyOnWriteArrayList<ExternalSubtitleEntry>()
    internal val externalAudios = CopyOnWriteArrayList<ExternalAudioEntry>()
    internal val externalAudioGroupIds = ConcurrentHashMap<TrackGroup, Int>()
    @Volatile internal var pendingSelectExternalAudioId: Int = 0
    internal val builtInSubtitleNames: MutableSet<String> = ConcurrentHashMap.newKeySet()
    internal val subtitleTrackSourcePaths = ConcurrentHashMap<Int, String>()
    internal val subtitleTrackExtractorIndices = ConcurrentHashMap<Int, Int>()
    internal val nextExternalTrackId = AtomicInteger(10_000)

    var preferredSubtitleTrackNumber: Int? = null
    @Volatile var holdSubtitleAutoSelect: Boolean = false
    fun releaseSubtitleAutoSelectHold() = releaseSubtitleAutoSelectHoldImpl()
    fun markBuiltInSubtitle(name: String) {
        if (name.isNotBlank()) builtInSubtitleNames.add(name)
    }

    // ---- Playback flows ----
    internal val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    internal val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    internal val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    internal val _playWhenReady = MutableStateFlow(true)
    val playWhenReady: StateFlow<Boolean> = _playWhenReady.asStateFlow()

    internal val _isLiveStream = MutableStateFlow(false)
    val isLiveStream: StateFlow<Boolean> = _isLiveStream.asStateFlow()

    internal val _liveSeekRange = MutableStateFlow<LiveSeekRange?>(null)
    val liveSeekRange: StateFlow<LiveSeekRange?> = _liveSeekRange.asStateFlow()

    internal val _isBuffering = MutableStateFlow(true)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    internal val _isInitialStreamLoading = MutableStateFlow(true)
    val isInitialStreamLoading: StateFlow<Boolean> = _isInitialStreamLoading.asStateFlow()

    internal val _hasRenderedFirstFrame = MutableStateFlow(false)
    val hasRenderedFirstFrame: StateFlow<Boolean> = _hasRenderedFirstFrame.asStateFlow()

    internal val _playbackSpeed = MutableStateFlow(1.0)
    val playbackSpeed: StateFlow<Double> = _playbackSpeed.asStateFlow()

    internal val _eofReached = MutableStateFlow(false)
    val eofReached: StateFlow<Boolean> = _eofReached.asStateFlow()

    internal val _playbackFailed = MutableStateFlow(false)
    val playbackFailed: StateFlow<Boolean> = _playbackFailed.asStateFlow()

    internal val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    internal val _videoWidth = MutableStateFlow(0)
    val videoWidth: StateFlow<Int> = _videoWidth.asStateFlow()

    internal val _videoHeight = MutableStateFlow(0)
    val videoHeight: StateFlow<Int> = _videoHeight.asStateFlow()

    internal val _smartPlaybackReport = MutableStateFlow<SmartPlaybackReport?>(null)
    val smartPlaybackReport: StateFlow<SmartPlaybackReport?> = _smartPlaybackReport.asStateFlow()

    internal val _smartAdvice = MutableStateFlow<SmartLowerResolutionAdvice?>(null)
    val smartLowerResolutionAdvice: StateFlow<SmartLowerResolutionAdvice?> = _smartAdvice.asStateFlow()

    internal val _audioTracks = MutableStateFlow<List<PlayerMediaTrack>>(emptyList())
    val audioTracks: StateFlow<List<PlayerMediaTrack>> = _audioTracks.asStateFlow()

    internal val _subtitleTracks = MutableStateFlow<List<PlayerMediaTrack>>(emptyList())
    val subtitleTracks: StateFlow<List<PlayerMediaTrack>> = _subtitleTracks.asStateFlow()

    internal val _secondarySubtitleTrackId = MutableStateFlow(0)
    val secondarySubtitleTrackId: StateFlow<Int> = _secondarySubtitleTrackId.asStateFlow()

    internal val _overrideAssSsaAutoResetEvent = MutableStateFlow(0L)
    val overrideAssSsaAutoResetEvent: StateFlow<Long> = _overrideAssSsaAutoResetEvent.asStateFlow()

    internal val _chapters = MutableStateFlow<List<PlayerVideoChapter>>(emptyList())
    val chapters: StateFlow<List<PlayerVideoChapter>> = _chapters.asStateFlow()

    internal val _lastCapturedFrame = MutableStateFlow<Bitmap?>(null)
    val lastCapturedFrame: StateFlow<Bitmap?> = _lastCapturedFrame.asStateFlow()

    internal val _bufferedPositionMs = MutableStateFlow(0L)
    val bufferedPositionMs: StateFlow<Long> = _bufferedPositionMs.asStateFlow()

    // ---- Output / device capability flows ----
    internal val _toneMappingControl = MutableStateFlow<Boolean?>(false)
    val toneMappingControlAvailable: StateFlow<Boolean?> = _toneMappingControl.asStateFlow()

    internal val _smoothMotionActive = MutableStateFlow(false)
    val smoothMotionActive: StateFlow<Boolean> = _smoothMotionActive.asStateFlow()

    internal val _passthroughFailedEvents = MutableStateFlow(0)
    val passthroughFailedEvents: StateFlow<Int> = _passthroughFailedEvents.asStateFlow()

    // ---- Streaming & proxy state ----
    @Volatile var onlineStreamMode: Boolean = false
        internal set
    @Volatile internal var onlineAudioSources: List<OnlineAudioSource> = emptyList()
    @Volatile internal var onlineAudioSelectedIndex: Int = 0
    @Volatile internal var externalChapters: List<PlayerVideoChapter>? = null
    @Volatile internal var directStreamMode = false
    @Volatile internal var providerVodMode = false
    @Volatile internal var directStreamStarted = false
    @Volatile internal var webLinkMode = false
    @Volatile internal var ytdlpMode = false
    @Volatile internal var archiveStreamMode = false
    @Volatile internal var networkRequestOptions: StreamRequestOptions.Options? = null
    @Volatile internal var networkHeaderMap: Map<String, String> = emptyMap()
    @Volatile internal var networkHeaderTargetUrl: String? = null
    @Volatile internal var networkHeaderPending: Boolean = false
    @Volatile internal var hlsMaxBitrate: Int = Int.MAX_VALUE
    @Volatile var directStreamMaxRetries: Int = 3
    @Volatile internal var streamRetryCount: Int = 0
    @Volatile internal var forceProxyForCurrentStream: Boolean = false
    internal val streamHostUsesProxy = ConcurrentHashMap<String, Boolean>()
    internal val rebufferTimes = CopyOnWriteArrayList<Long>()
    @Volatile internal var lastBufferingStartedAt: Long = 0L

    // ---- Seeking & handover ----
    @Volatile var isResumeSeekVerified: Boolean = true
        internal set
    @Volatile internal var preciseSeekingEnabled: Boolean = true
    @Volatile internal var handOverGuardUntil = 0L
    @Volatile internal var seamlessHandOverUntil = 0L
    @Volatile internal var handOverPaused = false
    @Volatile internal var lifecyclePauseRecorded = false
    @Volatile internal var stoppedSinceLifecyclePause = false
    @Volatile internal var currentAudioDelayMs: Long = 0L
    @Volatile internal var currentSubtitleDelayMs: Long = 0L
    val userAudioDelayMs: Long get() = currentAudioDelayMs
    val userSubtitleDelayMs: Long get() = currentSubtitleDelayMs

    // ---- Decoder & AFR ----
    @Volatile internal var currentHwMode: HwAccelMode = HwAccelMode.FORCE
    @Volatile internal var smartAutoDecoder: Boolean = true
    @Volatile internal var localFallbackStage: Int = 0
    internal val decoderPolicy = DecoderPolicy()
    internal val recovery = SmartRecoveryState()
    @Volatile internal var lastLoadStartMs: Long = 0L
    @Volatile internal var optAutoFrameRate: Boolean = false
    @Volatile internal var optFrameRateSuspended: Boolean = false
    internal var frameRateActivity: WeakReference<Activity>? = null
    @Volatile internal var frameRateApplied: Float = 0f

    // ---- Audio FX state ----
    internal var currentVolumeLevel: Int = 100
    @Volatile internal var castMirrorMuted: Boolean = false
    internal var currentAudioPitchCorrection: Boolean = true
    internal var currentAudioChannelMode: AudioChannelMode = AudioChannelMode.AUTO_SAFE
    internal var currentVolumeNormalization: Boolean = false
    internal var currentDynamicRangeCompression: Boolean = false
    internal var currentNightMode: Boolean = false
    internal var currentEqualizerEnabled: Boolean = false
    internal var currentEq60Hz: Float = 0f
    internal var currentEq230Hz: Float = 0f
    internal var currentEq910Hz: Float = 0f
    internal var currentEq3600Hz: Float = 0f
    internal var currentEq14000Hz: Float = 0f
    internal var currentVolumeBoostDb: Float = 0f
    internal var audioEqualizer: Equalizer? = null
    internal var loudnessEnhancer: LoudnessEnhancer? = null
    internal val smartAudioProcessor = SmartAudioBoosterProcessor()
    internal val smartSessionDsp = SmartAudioSessionDsp()
    internal var attachedAudioSessionId: Int = 0
    internal var secondarySubStyleSnapshot: SecondaryAssStyleArgs? = null

    // ---- Video FX & Output state ----
    internal var currentVideoFilterPreset: VideoFilterPreset = VideoFilterPreset.NONE
    internal var currentManualVideoAdjustments: ManualVideoAdjustments = ManualVideoAdjustments()
    internal var videoFlipVertical: Boolean = false
    internal var videoMirrorHorizontal: Boolean = false
    @Volatile internal var optHdrToneMapping: HdrToneMapCurve = HdrToneMapCurve.AUTO
    @Volatile internal var optSmoothMotion: Boolean = false
    @Volatile internal var optDeinterlaceMode: DeinterlaceModeOpt = DeinterlaceModeOpt.AUTO
    @Volatile internal var optDisplayHdr: Boolean = false
    @Volatile internal var optWeakDevice: Boolean = false
    @Volatile internal var streamHdrKind: HdrTransferKind = HdrTransferKind.SDR
    @Volatile internal var streamIsBt2020: Boolean = false
    @Volatile internal var streamHdrPeakNits: Float = 1000f
    @Volatile internal var streamInterlacedHint: Boolean = false
    @Volatile internal var streamVideoFps: Float = 0f
    @Volatile internal var audioPassthroughEnabled: Boolean = false
    @Volatile internal var audioPassthroughFormats: String = ""
    @Volatile internal var audioPassthroughFailedForMedia: Boolean = false

    // ---- Subtitle pipeline state ----
    @Volatile internal var selectedPrimarySubId: Int = 0
    @Volatile internal var selectedSecondarySubId: Int = 0
    @Volatile internal var selectedAudioTrackIdInternal: Int = 0
    @Volatile internal var subtitlesVisibleFlag: Boolean = true
    @Volatile internal var primarySubtitleDeselected: Boolean = false
    internal var subtitleAutoLoadExternal: Boolean = true
    internal var subtitleOverrideAssSsa: Boolean = false
    @Volatile internal var subtitleOverrideAssSsaUserPref: Boolean = false
    internal var subtitleScaleWithWindow: Boolean = true
    internal var subtitleFontDirectory: String? = null
    internal var subtitleFontFamily: String? = null
    internal var subtitleScale: Double = 1.0
    internal var subtitlePosition: Double = 100.0
    internal var subtitleBold: Boolean = false
    internal var subtitleItalic: Boolean = false
    internal var subtitleUnderline: Boolean = false
    internal var subtitleAlignment: String = "center"
    internal var subtitleFontSize: Float = 52f
    internal var subtitleBorderStyle: String = "outline_shadow"
    internal var subtitleBorderSize: Float = 3f
    internal var subtitleShadowOffset: Float = 1.5f
    internal var subtitleTextColorArgb: Int = android.graphics.Color.WHITE
    internal var subtitleBorderColorArgb: Int = android.graphics.Color.BLACK
    internal var subtitleBackgroundColorArgb: Int = android.graphics.Color.argb(153, 0, 0, 0)
    internal var subtitleShadowColorArgb: Int = android.graphics.Color.argb(191, 0, 0, 0)
    internal var subtitleLetterSpacing: Float = 0f
    internal var subtitleShadowBlur: Float = 0f
    internal var subtitleBackgroundPadding: Float = 4f
    internal val preparedSubtitleSources = ConcurrentHashMap<String, File>()

    // Advanced ASS & Raw Subtitle Editor state
    @Volatile internal var rawEditorEnabled = false
    @Volatile internal var rawPreview: Pair<String, String>? = null
    internal val rawOverrides = ConcurrentHashMap<Int, String>()
    @Volatile internal var advancedAssEnabled = false
    @Volatile internal var advancedAssOverridesJson = ""
    internal val advancedAssMutex = Mutex()
    internal var advancedAssJob: Job? = null
    internal val subtitleSelectionGeneration = AtomicLong(0L)
    internal val googleFontsListener: () -> Unit = { onGoogleFontsInstalledImpl() }

    // Embedded track ID mapping (Viaura ID <-> ExoPlayer MediaTrackGroup index/trackIndex)
    internal val exoTrackMapping = ConcurrentHashMap<Int, XeTrackBinding>()
    internal val audioOverrideMap = ConcurrentHashMap<Int, TrackSelectionOverride>()
    internal val subOverrideMap = ConcurrentHashMap<Int, TrackSelectionOverride>()
    internal val extractedEmbeddedSubCache = ConcurrentHashMap<Int, String>()
    internal val preloadedAssTrackIds: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    internal val preloadingTrackIds: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    @Volatile internal var latestEmbeddedCues: List<Cue> = emptyList()
    /** Newest cue frame of the external .sup / .pgs track (kept apart from [latestEmbeddedCues] so both can be drawn together). */
    @Volatile internal var latestExtSupCues: List<Cue> = emptyList()
    /** Cues of the secondary image track (PGS / VobSub) decoded by the image-subtitle store; drawn at the top. */
    @Volatile internal var hubSecondaryCues: List<Cue> = emptyList()
    /** Cues of a primary VobSub track (ExoPlayer cannot decode VobSub); drawn at the bottom like every primary subtitle. */
    @Volatile internal var hubPrimaryCues: List<Cue> = emptyList()
    @Volatile internal var externalSupCues: List<XeSupCueWindow> = emptyList()
    @Volatile internal var externalSupTrackId: Int = 0
    @Volatile internal var lastSupWindowIdx: Int = -1
    @Volatile internal var lastSyncedPrimarySubKey: String = ""
    @Volatile internal var lastSyncedPrimarySubId: Int = 0
    @Volatile internal var lastSeekRequestAtMs: Long = 0L

    init {
        GoogleFontsManager.addListener(googleFontsListener)
    }

    // ---- Public API delegators ----
    fun attach(view: VideoPlayerEngineView, scope: CoroutineScope) = attachImpl(view, scope)
    fun resumePolling(scope: CoroutineScope) = resumePollingImpl(scope)
    fun markSeamlessHandOver(noDuck: Boolean, windowMs: Long = 4000L) = markSeamlessHandOverImpl(noDuck, windowMs)
    fun onStart() = onStartImpl()
    fun onStop() = onStopImpl()
    fun onPause() = onPauseImpl()
    fun onResume() = onResumeImpl()
    fun refreshSurface() = refreshSurfaceImpl()
    fun release() = releaseImpl()

    suspend fun awaitFileLoaded(timeoutMs: Long = 15000L): Boolean = awaitFileLoadedImpl(timeoutMs)
    fun markInitialStreamLoading() {
        _playWhenReady.value = true
        _isInitialStreamLoading.value = true
        _isBuffering.value = true
    }
    fun restoreReadyAfterFailedSwitch() {
        val p = exoPlayer
        if (p != null && p.playbackState == androidx.media3.common.Player.STATE_READY) {
            _isInitialStreamLoading.value = false
            _isBuffering.value = false
        }
    }
    fun loadVideo(filePath: String, startPositionMs: Long = 0L) = loadVideoImpl(filePath, startPositionMs)
    fun togglePlayPause() = togglePlayPauseImpl()
    fun play() = playImpl()
    fun pause() = pauseImpl()
    fun setPreciseSeekingEnabled(enabled: Boolean) { preciseSeekingEnabled = enabled }
    fun seekTo(timeMs: Long) = seekToImpl(timeMs)
    fun stepFrameExact(deltaMs: Long) = stepFrameExactImpl(deltaMs)
    fun seekToAdjacentSubtitle(forward: Boolean) = seekToAdjacentSubtitleImpl(forward)
    fun seekToChapter(chapter: PlayerVideoChapter) = seekToChapterImpl(chapter)
    fun setVolume(volume: Int) = setVolumeImpl(volume)
    fun setPlaybackSpeed(speed: Double) = setPlaybackSpeedImpl(speed)

    fun setOnlineStream(
        enabled: Boolean,
        audios: List<OnlineAudioSource> = emptyList(),
        selectedAudioIndex: Int = 0,
        chapters: List<PlayerVideoChapter>? = null
    ) = setOnlineStreamImpl(enabled, audios, selectedAudioIndex, chapters)

    fun setArchiveStream(enabled: Boolean) = setArchiveStreamImpl(enabled)
    fun setWebLinkStream(enabled: Boolean) = setWebLinkStreamImpl(enabled)
    fun updateExternalChapters(chapters: List<PlayerVideoChapter>) = updateExternalChaptersImpl(chapters)
    fun setYtdlpStream(enabled: Boolean) = setYtdlpStreamImpl(enabled)
    fun setDirectStream(enabled: Boolean) = setDirectStreamImpl(enabled)
    fun setProviderVod(enabled: Boolean, startWaitSec: Double = 2.5, rebufferWaitSec: Double = 5.0) = setProviderVodImpl(enabled, startWaitSec, rebufferWaitSec)
    fun hasStartedPlayback(): Boolean = directStreamStarted
    fun reloadCurrentStream(positionMs: Long) = reloadCurrentStreamImpl(positionMs)
    fun setHlsBitrate(bandwidth: Long?) = setHlsBitrateImpl(bandwidth)
    fun setNetworkRequestHeaders(headers: Map<String, String>) = setNetworkRequestHeadersImpl(headers)
    fun currentOnlineAudioIndex(): Int = onlineAudioSelectedIndex
    fun clearError() { _errorMessage.value = null; _playbackFailed.value = false }
    fun resetStreamRoute(url: String) = resetStreamRouteImpl(url)
    fun rebuffersWithin(windowMs: Long): Int = rebuffersWithinImpl(windowMs)
    fun clearRebufferHistory() = rebufferTimes.clear()

    fun setDecoderChoice(auto: Boolean, manualMode: HwAccelMode) = setDecoderChoiceImpl(auto, manualMode)
    fun setHwAccelMode(mode: HwAccelMode) = setHwAccelModeImpl(mode)
    fun setVideoOutputOptions(toneMapping: String, smoothMotion: Boolean, deinterlace: String, displayHdr: Boolean, weakDevice: Boolean) =
        setVideoOutputOptionsImpl(toneMapping, smoothMotion, deinterlace, displayHdr, weakDevice)
    fun setAutoFrameRate(enabled: Boolean, suspended: Boolean, activity: Activity?) = setAutoFrameRateImpl(enabled, suspended, activity)
    fun resetFrameRateHint() = resetFrameRateHintImpl()
    fun setAudioPassthrough(enabled: Boolean, formats: String) = setAudioPassthroughImpl(enabled, formats)
    fun setCastMirrorMuted(muted: Boolean) = setCastMirrorMutedImpl(muted)

    fun captureCurrentFrame(onComplete: ((Bitmap?) -> Unit)? = null) = captureCurrentFrameImpl(onComplete)
    fun captureGlassSample(dest: Bitmap, onResult: (Boolean) -> Unit) = captureGlassSampleImpl(dest, onResult)
    fun captureVideoRegion(dest: Bitmap, srcRect: Rect, onResult: (Boolean) -> Unit) = captureVideoRegionImpl(dest, srcRect, onResult)

    fun setAudioDelay(delayMs: Long) {
        val clamped = delayMs.coerceIn(-60000L, 60000L)
        currentAudioDelayMs = clamped
        smartAudioProcessor.setDelayMs(clamped)
    }
    fun setSubtitleDelay(delayMs: Long) = setSubtitleDelayImpl(delayMs)

    fun setEqualizer(
        enabled: Boolean,
        eq60Hz: Float,
        eq230Hz: Float,
        eq910Hz: Float,
        eq3600Hz: Float,
        eq14000Hz: Float,
        volumeBoostDb: Float,
        immediate: Boolean = false
    ) = setEqualizerImpl(enabled, eq60Hz, eq230Hz, eq910Hz, eq3600Hz, eq14000Hz, volumeBoostDb, immediate)

    fun setAudioPitchCorrection(enabled: Boolean) = setAudioPitchCorrectionImpl(enabled)
    fun setAudioProcessing(mode: AudioChannelMode, normalization: Boolean, drc: Boolean, nightMode: Boolean = false) =
        setAudioProcessingImpl(mode, normalization, drc, nightMode)
    fun setNightMode(enabled: Boolean) = setNightModeImpl(enabled)
    fun setAudioChannelMode(mode: AudioChannelMode) = setAudioChannelModeImpl(mode)
    fun setVolumeNormalization(enabled: Boolean) = setVolumeNormalizationImpl(enabled)
    fun setDynamicRangeCompression(enabled: Boolean) = setDynamicRangeCompressionImpl(enabled)
    fun setVideoTransform(flipVertical: Boolean, mirrorHorizontal: Boolean) = setVideoTransformImpl(flipVertical, mirrorHorizontal)
    fun setVideoFilterAndAdjustments(preset: VideoFilterPreset, manual: ManualVideoAdjustments, immediate: Boolean = false) =
        setVideoFilterAndAdjustmentsImpl(preset, manual, immediate)

    fun setAudioTrack(trackId: Int, userInitiated: Boolean = true) = setAudioTrackImpl(trackId, userInitiated)
    fun setSubtitleTrack(trackId: Int) = setSubtitleTrackImpl(trackId)
    fun selectSubtitleTracksAtomic(primaryTrackId: Int, secondaryTrackId: Int) =
        selectSubtitleTracksAtomicImpl(primaryTrackId, secondaryTrackId)
    fun refreshTracksAndChapters() = refreshTracksAndChaptersImpl()
    suspend fun refreshTracksAndChaptersAndAwait() = refreshTracksAndChaptersAndAwaitImpl()
    fun setSubtitleVisibility(visible: Boolean) = setSubtitleVisibilityImpl(visible)

    fun applySubtitleSettings(
        autoLoadExternal: Boolean,
        overrideAssSsa: Boolean,
        scaleWithWindow: Boolean,
        fontDirectory: String? = null,
        fontFamily: String? = null
    ) = applySubtitleSettingsImpl(autoLoadExternal, overrideAssSsa, scaleWithWindow, fontDirectory, fontFamily)

    fun setSubtitleScale(scale: Double) = setSubtitleScaleImpl(scale)
    fun setSubtitlePosition(position: Double) = setSubtitlePositionImpl(position)
    fun setSecondarySubtitlePosition(position: Double) = setSecondarySubtitlePositionImpl(position)

    fun applySubtitleAppearance(
        bold: Boolean,
        italic: Boolean,
        underline: Boolean = false,
        alignment: String,
        fontSize: Float,
        borderStyle: String,
        borderSize: Float,
        shadowOffset: Float,
        shadowBlur: Float = 0f,
        backgroundPadding: Float = 0f,
        textColorArgb: Int,
        borderColorArgb: Int,
        backgroundColorArgb: Int,
        shadowColorArgb: Int,
        overrideAssSsa: Boolean,
        scaleWithWindow: Boolean,
        scale: Float,
        position: Float,
        blendWithVideo: Boolean,
        fontDirectory: String? = null,
        fontFamily: String? = null,
        letterSpacing: Float = 0f,
        shadowOffsetX: Float = 2f,
        shadowOffsetY: Float = 2f
    ) = applySubtitleAppearanceImpl(
        bold, italic, underline, alignment, fontSize, borderStyle, borderSize,
        shadowOffset, shadowBlur, backgroundPadding, textColorArgb, borderColorArgb,
        backgroundColorArgb, shadowColorArgb, overrideAssSsa, scaleWithWindow,
        scale, position, blendWithVideo, fontDirectory, fontFamily,
        letterSpacing, shadowOffsetX, shadowOffsetY
    )

    fun applySecondarySubtitleAppearance(
        context: Context,
        videoPath: String?,
        videoId: Long,
        secondaryTrack: PlayerMediaTrack?,
        baseDefaults: com.example.ui.state.PlayerSettings
    ) = applySecondarySubtitleAppearanceImpl(context, videoPath, videoId, secondaryTrack, baseDefaults)

    fun addExternalSubtitle(filePath: String, context: Context? = null, originalName: String? = null, select: Boolean = true): Int? =
        addExternalSubtitleImpl(filePath, context, originalName, select)
    fun reloadExternalSubtitleSource(filePath: String, originalName: String? = null, context: Context? = null, trackId: Int = 0) =
        reloadExternalSubtitleSourceImpl(filePath, originalName, context, trackId)
    fun reloadExternalSubtitleSource(trackId: Int) = reloadExternalSubtitleSourceImpl(trackId)
    fun removeSubtitleTrack(trackId: Int) = removeSubtitleTrackImpl(trackId)

    fun addExternalAudio(filePath: String, originalName: String? = null, language: String? = null, select: Boolean = false): Int? =
        addExternalAudioImpl(filePath, originalName, language, select)
    fun removeAudioTrack(trackId: Int) = removeAudioTrackImpl(trackId)

    fun setRawSubtitleEditorEnabled(enabled: Boolean) = setRawSubtitleEditorEnabledImpl(enabled)
    fun setRawSubtitlePreview(key: String?, text: String?) = setRawSubtitlePreviewImpl(key, text)
    suspend fun readRawSubtitleSource(context: Context, trackId: Int): RawSubtitleSource? =
        readRawSubtitleSourceImpl(context, trackId)

    fun setAdvancedAssState(enabled: Boolean, overridesJson: String) = setAdvancedAssStateImpl(enabled, overridesJson)
    suspend fun readAdvancedAssSource(context: Context, trackId: Int): AdvancedAssSource? =
        readAdvancedAssSourceImpl(context, trackId)

    suspend fun translateSubtitleTrack(
        context: Context,
        trackId: Int,
        settings: AiFeaturesSettings,
        targetLanguageLabel: String,
        onProgress: (SubtitleTranslationService.TranslationProgress) -> Unit = {}
    ): Result<Int> = translateSubtitleTrackImpl(context, trackId, settings, targetLanguageLabel, onProgress)
}

internal data class ExternalSubtitleEntry(
    val id: Int,
    val path: String,
    val title: String,
    val language: String,
    val isAss: Boolean,
    val isBuiltIn: Boolean,
    val isPgs: Boolean = false,
    val convertedAssPath: String? = null
)

internal data class XeSupCueWindow(
    val startMs: Long,
    var endMs: Long,
    val cues: List<Cue>
)

internal data class ExternalAudioEntry(
    val id: Int,
    val path: String,
    val title: String,
    val language: String
)

internal data class XeTrackBinding(
    val id: Int,
    val trackType: Int,
    val groupIndex: Int,
    val trackIndex: Int,
    val isAss: Boolean
)

internal const val ADVANCED_ASS_CACHE_DIR = "viaura_adv_ass"
internal const val RAW_SUBTITLE_CACHE_DIR = "viaura_raw_sub_edit"
