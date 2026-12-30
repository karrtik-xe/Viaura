package com.example.ui.screens

import com.example.ui.theme.Neutral

import android.Manifest
import com.example.ui.components.LocalPanelTransparency
import com.example.ui.components.glassPanelColor
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.ui.components.extractArtworkColors
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import com.example.player.AudioNotificationManager
import com.example.player.AudioPlaybackManager
import com.example.player.AudioRepeatMode
import com.example.domain.lyrics.Lyrics
import com.example.domain.lyrics.LyricsProvider
import com.example.domain.lyrics.LyricsSourceType
import com.example.data.lyrics.LyricsTranslationService
import com.example.ui.components.hasNotificationPermission
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable

/**
 * Remembered Compose state holder and lifecycle/runtime effects for [AudioPlayerScreen].
 * Feature: Full-screen audio player UI (`AudioPlayerScreen`).
 * Entry point: `audio/ui/AudioPlayerFullScreen.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
internal object AudioPlayerOrientationScope {
    var active = 0
}

@Stable
internal class AudioPlayerScreenState(
    contextInitial: android.content.Context,
    hapticInitial: androidx.compose.ui.hapticfeedback.HapticFeedback,
    scopeInitial: kotlinx.coroutines.CoroutineScope,
) {
    var context: android.content.Context = contextInitial
    var haptic: androidx.compose.ui.hapticfeedback.HapticFeedback = hapticInitial
    var scope: kotlinx.coroutines.CoroutineScope = scopeInitial

    var isDark: Boolean by mutableStateOf(false)
    var glassBlurTransparency: Float by mutableFloatStateOf(85f)
    var onCollapse: () -> Unit = {}

    var currentTrack: AudioTrackItem? by mutableStateOf(null)
    lateinit var track: AudioTrackItem
    var isPlaying: Boolean by mutableStateOf(false)
    var isBuffering: Boolean by mutableStateOf(false)
    var isFetchingLyrics: Boolean by mutableStateOf(false)
    var lyricsModel: Lyrics? by mutableStateOf(null)
    var activeLyricsProvider: LyricsProvider? by mutableStateOf(null)
    var lyricsSourceType: LyricsSourceType by mutableStateOf(LyricsSourceType.LOCAL)
    var positionMs: Long by mutableStateOf(0L)
    var durationMs: Long by mutableStateOf(0L)
    var queue: List<AudioTrackItem> by mutableStateOf(emptyList())
    var currentIndex: Int by mutableStateOf(0)
    var isShuffle: Boolean by mutableStateOf(false)
    var repeatMode: AudioRepeatMode by mutableStateOf(AudioRepeatMode.ALL)
    var playbackSpeed: Float by mutableStateOf(1.0f)
    var sleepTimerActive: Boolean by mutableStateOf(false)
    var sleepTimerRemainingMs: Long by mutableStateOf(0L)
    var loopPointA: Long? by mutableStateOf(null)
    var loopPointB: Long? by mutableStateOf(null)
    var isABLoopActive: Boolean by mutableStateOf(false)
    lateinit var playerSettings: com.example.ui.state.PlayerSettings

    var primaryText: Color by mutableStateOf(Color.White)
    var secondaryText: Color by mutableStateOf(Color.Gray)
    var borderColor: Color by mutableStateOf(Color.Gray)

    var isSeeking: Boolean by mutableStateOf(false)
    var seekFraction: Float by mutableFloatStateOf(0f)

    var showInfoSheet: Boolean by mutableStateOf(false)
    var showInfoDownloadSheet: Boolean by mutableStateOf(false)
    var showQueueSheet: Boolean by mutableStateOf(false)
    var showSpeedSheet: Boolean by mutableStateOf(false)
    var showLyricsSheet: Boolean by mutableStateOf(false)
    var showLyricsProviderPicker: Boolean by mutableStateOf(false)
    var showLyricsLanguagePicker: Boolean by mutableStateOf(false)
    var isLyricsViewExpanded: Boolean by mutableStateOf(false)
    var showLyricsFilePicker: Boolean by mutableStateOf(false)
    var showABLoopSheet: Boolean by mutableStateOf(false)
    var showABControlsBar: Boolean by mutableStateOf(false)
    var showEqualizerSheet: Boolean by mutableStateOf(false)
    var showSleepTimerSheet: Boolean by mutableStateOf(false)
    var showAddToPlaylistDialog: Boolean by mutableStateOf(false)
    var showTagEditorSheet: Boolean by mutableStateOf(false)
    var showLyricsSyncEditorSheet: Boolean by mutableStateOf(false)
    var statusToastMessage: String? by mutableStateOf(null)

    lateinit var lyricsDocLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>
    lateinit var notificationLauncher: androidx.activity.result.ActivityResultLauncher<String>

    var equalizerEnabled: Boolean by mutableStateOf(true)
    var eq60Hz: Float by mutableFloatStateOf(0f)
    var eq230Hz: Float by mutableFloatStateOf(0f)
    var eq910Hz: Float by mutableFloatStateOf(0f)
    var eq3600Hz: Float by mutableFloatStateOf(0f)
    var eq14000Hz: Float by mutableFloatStateOf(0f)
    var volumeBoostDb: Float by mutableFloatStateOf(0f)
    var currentEqPreset: String by mutableStateOf("FLAT")
    var artTop: Color by mutableStateOf(AccentSkyBlue)
    var alphaFactor: Float by mutableFloatStateOf(0.85f)
    var isHeadphoneSurroundActive: Boolean by mutableStateOf(false)

    var hasNotifPerm: Boolean by mutableStateOf(true)
    var showNotifPromptBanner: Boolean by mutableStateOf(false)

    var lyricsImmersive: Boolean by mutableStateOf(false)
    var lyricsManualControl: Boolean by mutableStateOf(false)
    var lyricsFullScreen: Boolean by mutableStateOf(false)

    var isLandscapeLayout: Boolean by mutableStateOf(false)
    var hideStatusBar: Boolean by mutableStateOf(false)

    lateinit var lyricsTimingPrefs: android.content.SharedPreferences
    var lyricsShiftMsState: MutableLongState by mutableStateOf(mutableLongStateOf(0L))
    var lyricsShiftMs: Long
        get() = lyricsShiftMsState.longValue
        set(value) { lyricsShiftMsState.longValue = value }

    lateinit var lyricsTranslatePrefs: android.content.SharedPreferences
    var targetLyricsLanguage: String by mutableStateOf("hi")
    var lyricsTranslationReplaceMode: Boolean by mutableStateOf(false)
    var lyricsLanguageSearch: String by mutableStateOf("")

    var isTranslatingLyricsState: MutableState<Boolean> by mutableStateOf(mutableStateOf(false))
    var isTranslatingLyrics: Boolean
        get() = isTranslatingLyricsState.value
        set(value) { isTranslatingLyricsState.value = value }

    var translatedLyricsModelState: MutableState<Lyrics?> by mutableStateOf(mutableStateOf(null))
    var translatedLyricsModel: Lyrics?
        get() = translatedLyricsModelState.value
        set(value) { translatedLyricsModelState.value = value }

    var showTranslatedLyricsState: MutableState<Boolean> by mutableStateOf(mutableStateOf(false))
    var showTranslatedLyrics: Boolean
        get() = showTranslatedLyricsState.value
        set(value) { showTranslatedLyricsState.value = value }

    val displayedLyricsModel: Lyrics?
        get() = if (showTranslatedLyrics) translatedLyricsModel ?: lyricsModel else lyricsModel

    var artworkBitmapState: MutableState<android.graphics.Bitmap?> by mutableStateOf(mutableStateOf(null))
    var artworkBitmap: android.graphics.Bitmap?
        get() = artworkBitmapState.value
        set(value) { artworkBitmapState.value = value }

    var effectivePosition: Long by mutableStateOf(0L)
    var artRootTopPx: Float by mutableFloatStateOf(0f)
    var artScrubTopPx: Float by mutableFloatStateOf(0f)
    var artBrush: Brush by mutableStateOf(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
    var screenBg: Color by mutableStateOf(Color.Black)
    var pulseAlpha: Float by mutableFloatStateOf(0.5f)
    var floatingSheetBg: Color by mutableStateOf(Color.Black)

    val collapseToPortrait: () -> Unit = {
        val hostActivity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        if (hostActivity != null &&
            hostActivity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        ) {
            hostActivity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        onCollapse()
    }

    fun updateLyricsShift(newValue: Long) {
        val clamped = newValue.coerceIn(-30_000L, 30_000L)
        lyricsShiftMs = clamped
        lyricsTimingPrefs.edit().apply {
            if (clamped == 0L) remove("shift:" + track.path) else putLong("shift:" + track.path, clamped)
        }.apply()
    }

    fun translateLyricsTo(language: String) {
        showLyricsLanguagePicker = false
        if (language == "__original") {
            showTranslatedLyrics = false
            return
        }
        targetLyricsLanguage = language
        lyricsTranslatePrefs.edit().putString("target_language", language).apply()
        val source = lyricsModel?.takeIf { it.isValid() }
            ?: com.example.utils.media.LyricsUtils.parseLyrics(track.lyricsText, LyricsSourceType.LOCAL).takeIf { it.isValid() }
        if (source == null) {
            statusToastMessage = "Find lyrics before translating"
            return
        }
        val translationSource = if (source.synced.isNullOrEmpty()) {
            com.example.utils.media.LyricsUtils.estimateTimingForPlainLyrics(source, durationMs) ?: source
        } else source
        scope.launch {
            isTranslatingLyrics = true
            try {
                val result = LyricsTranslationService.translate(translationSource, language, track.path)
                translatedLyricsModel = result
                showTranslatedLyrics = result != null
                statusToastMessage = if (result != null) {
                    "Lyrics translated to ${LyricsTranslationService.languages.firstOrNull { it.first == language }?.second ?: language}"
                } else {
                    "Translation unavailable. Check your internet connection."
                }
            } finally {
                isTranslatingLyrics = false
            }
        }
    }
}

@Composable
internal fun rememberAudioPlayerScreenState(
    isDark: Boolean,
    glassBlurTransparency: Float,
    onCollapse: () -> Unit,
): AudioPlayerScreenState {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val state = remember { AudioPlayerScreenState(context, haptic, scope) }
    state.context = context
    state.haptic = haptic
    state.scope = scope
    state.isDark = isDark
    state.glassBlurTransparency = glassBlurTransparency
    state.onCollapse = onCollapse

    val currentTrack by AudioPlaybackManager.currentTrack.collectAsState()
    val isPlaying by AudioPlaybackManager.isPlaying.collectAsState()
    val isBuffering by AudioPlaybackManager.isBuffering.collectAsState()
    val isFetchingLyrics by AudioPlaybackManager.isFetchingLyrics.collectAsState()
    val lyricsModel by AudioPlaybackManager.lyricsModel.collectAsState()
    val activeLyricsProvider by AudioPlaybackManager.activeLyricsProvider.collectAsState()
    val lyricsSourceType by AudioPlaybackManager.lyricsSourceType.collectAsState()
    val positionMs by AudioPlaybackManager.currentPositionMs.collectAsState()
    val durationMs by AudioPlaybackManager.durationMs.collectAsState()
    val queue by AudioPlaybackManager.queue.collectAsState()
    val currentIndex by AudioPlaybackManager.currentIndex.collectAsState()
    val isShuffle by AudioPlaybackManager.isShuffle.collectAsState()
    val repeatMode by AudioPlaybackManager.repeatMode.collectAsState()
    val playbackSpeed by AudioPlaybackManager.playbackSpeed.collectAsState()
    val sleepTimerActive by com.example.util.SleepTimerManager.isActive.collectAsState()
    val sleepTimerRemainingMs by com.example.util.SleepTimerManager.remainingMs.collectAsState()
    val loopPointA by AudioPlaybackManager.loopPointA.collectAsState()
    val loopPointB by AudioPlaybackManager.loopPointB.collectAsState()
    val isABLoopActive by AudioPlaybackManager.isABLoopActive.collectAsState()
    val playerSettings by remember(context) { com.example.ui.state.PlayerSettings.flow(context) }.collectAsState()

    state.currentTrack = currentTrack
    state.isPlaying = isPlaying
    state.isBuffering = isBuffering
    state.isFetchingLyrics = isFetchingLyrics
    state.lyricsModel = lyricsModel
    state.activeLyricsProvider = activeLyricsProvider
    state.lyricsSourceType = lyricsSourceType
    state.positionMs = positionMs
    state.durationMs = durationMs
    state.queue = queue
    state.currentIndex = currentIndex
    state.isShuffle = isShuffle
    state.repeatMode = repeatMode
    state.playbackSpeed = playbackSpeed
    state.sleepTimerActive = sleepTimerActive
    state.sleepTimerRemainingMs = sleepTimerRemainingMs
    state.loopPointA = loopPointA
    state.loopPointB = loopPointB
    state.isABLoopActive = isABLoopActive
    state.playerSettings = playerSettings
    state.primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    state.secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    state.borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    state.lyricsDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val content = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    }
                    if (!content.isNullOrBlank()) {
                        withContext(Dispatchers.Main) {
                            AudioPlaybackManager.setLyricsForCurrentTrack(content)
                            state.statusToastMessage = "Lyrics loaded successfully"
                        }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        state.statusToastMessage = "Could not load lyrics: ${e.message}"
                    }
                }
            }
        }
    }

    val initialEqState = remember {
        val loaded = com.example.player.CustomEqStore.loadState(context)
        state.equalizerEnabled = loaded.enabled
        state.eq60Hz = loaded.gains5.getOrElse(0) { 0f }
        state.eq230Hz = loaded.gains5.getOrElse(1) { 0f }
        state.eq910Hz = loaded.gains5.getOrElse(2) { 0f }
        state.eq3600Hz = loaded.gains5.getOrElse(3) { 0f }
        state.eq14000Hz = loaded.gains5.getOrElse(4) { 0f }
        state.volumeBoostDb = loaded.volumeBoostDb
        state.currentEqPreset = loaded.presetId
        loaded
    }
    LaunchedEffect(
        state.equalizerEnabled,
        state.eq60Hz,
        state.eq230Hz,
        state.eq910Hz,
        state.eq3600Hz,
        state.eq14000Hz,
        state.volumeBoostDb
    ) {
        val currentSaved = com.example.player.CustomEqStore.loadState(context)
        if (currentSaved.use10Band) {
            AudioPlaybackManager.updateEqualizer10(
                enabled = state.equalizerEnabled,
                gains10 = currentSaved.gains10,
                volumeBoostDb = state.volumeBoostDb
            )
        } else {
            AudioPlaybackManager.updateEqualizer(
                enabled = state.equalizerEnabled,
                eq60 = state.eq60Hz,
                eq230 = state.eq230Hz,
                eq910 = state.eq910Hz,
                eq3600 = state.eq3600Hz,
                eq14000 = state.eq14000Hz,
                volumeBoostDb = state.volumeBoostDb
            )
            com.example.player.CustomEqStore.saveState(
                context,
                currentSaved.copy(
                    enabled = state.equalizerEnabled,
                    presetId = state.currentEqPreset,
                    gains5 = listOf(state.eq60Hz, state.eq230Hz, state.eq910Hz, state.eq3600Hz, state.eq14000Hz),
                    volumeBoostDb = state.volumeBoostDb
                )
            )
        }
    }

    LaunchedEffect(state.isHeadphoneSurroundActive) {
        AudioPlaybackManager.setHeadphoneSurround(state.isHeadphoneSurroundActive)
    }

    val notificationPrefs = remember(context) {
        context.getSharedPreferences("viaura_audio_permissions", Context.MODE_PRIVATE)
    }
    remember {
        state.hasNotifPerm = hasNotificationPermission(context)
        state.showNotifPromptBanner = !state.hasNotifPerm
        true
    }
    state.notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        state.hasNotifPerm = granted
        if (granted) {
            state.showNotifPromptBanner = false
            state.currentTrack?.let { AudioNotificationManager.showOrUpdateNotification(context, it, state.isPlaying) }
        }
    }

    LaunchedEffect(Unit) {
        val alreadyPrompted = notificationPrefs.getBoolean("notification_prompt_shown", false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasNotificationPermission(context) && !alreadyPrompted
        ) {
            notificationPrefs.edit().putBoolean("notification_prompt_shown", true).apply()
            state.notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(loopPointA, loopPointB) {
        if ((loopPointA != null && loopPointB != null) || (loopPointA == null && loopPointB == null)) {
            state.showABControlsBar = false
        }
    }

    BackHandler(enabled = true) {
        when {
            state.showLyricsLanguagePicker -> state.showLyricsLanguagePicker = false
            state.showSleepTimerSheet -> state.showSleepTimerSheet = false
            state.showInfoSheet -> state.showInfoSheet = false
            state.showQueueSheet -> state.showQueueSheet = false
            state.showSpeedSheet -> state.showSpeedSheet = false
            state.showLyricsSheet -> state.showLyricsSheet = false
            state.showABLoopSheet -> state.showABLoopSheet = false
            state.showEqualizerSheet -> state.showEqualizerSheet = false
            state.showAddToPlaylistDialog -> state.showAddToPlaylistDialog = false
            state.lyricsFullScreen -> {
                state.lyricsFullScreen = false
                state.lyricsManualControl = true
                state.lyricsImmersive = false
            }
            state.isLyricsViewExpanded -> state.isLyricsViewExpanded = false
            else -> state.collapseToPortrait()
        }
    }

    return state
}

@Composable
internal fun BindAudioPlayerTrackRuntime(
    state: AudioPlayerScreenState,
    track: AudioTrackItem,
    isDark: Boolean,
    glassBlurTransparency: Float,
) {
    val context = state.context
    state.track = track

    val hostView = LocalView.current
    DisposableEffect(hostView, state.playerSettings.audioPlayerKeepScreenOn) {
        hostView.keepScreenOn = state.playerSettings.audioPlayerKeepScreenOn
        onDispose { hostView.keepScreenOn = false }
    }

    LaunchedEffect(track.id, state.lyricsModel, state.playerSettings.audioPlayerAutoOpenLyrics) {
        if (state.playerSettings.audioPlayerAutoOpenLyrics) {
            val hasValidLyrics = (state.lyricsModel?.isValid() == true) || track.hasLyrics || !track.lyricsText.isNullOrBlank()
            state.isLyricsViewExpanded = hasValidLyrics
        }
    }

    val isLandscapeLayout = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    state.isLandscapeLayout = isLandscapeLayout
    val hideStatusBar = if (isLandscapeLayout) (!state.isLyricsViewExpanded || state.lyricsImmersive) else (state.isLyricsViewExpanded && state.lyricsFullScreen)
    state.hideStatusBar = hideStatusBar

    DisposableEffect(hideStatusBar) {
        val statusBarActivity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        val statusBarWindow = statusBarActivity?.window
        val statusBarController = statusBarWindow?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView) }
        if (statusBarController != null) {
            statusBarController.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hideStatusBar) statusBarController.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            else statusBarController.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
        onDispose {
            statusBarController?.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
    }

    DisposableEffect(Unit) {
        val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        AudioPlayerOrientationScope.active++
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        onDispose {
            AudioPlayerOrientationScope.active = (AudioPlayerOrientationScope.active - 1).coerceAtLeast(0)
            if (AudioPlayerOrientationScope.active == 0 && activity != null &&
                activity.requestedOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            ) {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    LaunchedEffect(state.isLyricsViewExpanded) { if (!state.isLyricsViewExpanded) state.lyricsFullScreen = false }
    LaunchedEffect(state.isLyricsViewExpanded, track.id) {
        state.lyricsImmersive = false
        state.lyricsManualControl = false
        if (state.isLyricsViewExpanded) {
            delay(3000L)
            if (!state.lyricsManualControl) state.lyricsImmersive = true
        }
    }

    state.lyricsTimingPrefs = remember(context) { context.getSharedPreferences("viaura_lyrics_timing", Context.MODE_PRIVATE) }
    state.lyricsShiftMsState = remember(track.path) { mutableLongStateOf(state.lyricsTimingPrefs.getLong("shift:" + track.path, 0L)) }

    state.lyricsTranslatePrefs = remember(context) {
        context.getSharedPreferences("viaura_lyrics_translation", Context.MODE_PRIVATE)
    }
    remember(context) {
        state.targetLyricsLanguage = state.lyricsTranslatePrefs.getString("target_language", "hi") ?: "hi"
        state.lyricsTranslationReplaceMode = state.lyricsTranslatePrefs.getBoolean("replace_translation", false)
        true
    }
    state.isTranslatingLyricsState = remember(track.id) { mutableStateOf(false) }
    state.translatedLyricsModelState = remember(track.id) { mutableStateOf<Lyrics?>(null) }
    state.showTranslatedLyricsState = remember(track.id) { mutableStateOf(false) }

    LaunchedEffect(track.id, state.lyricsModel) {
        state.translatedLyricsModel = null
        state.showTranslatedLyrics = false
        state.isTranslatingLyrics = false
    }

    state.artworkBitmapState = remember(track.id, track.path, track.thumbnailUrl) {
        val cacheKey = if (!track.thumbnailUrl.isNullOrBlank()) {
            "remote_audio_${track.thumbnailUrl}_1000"
        } else {
            "audio_${track.id}_${track.path}_1000"
        }
        val cached = com.example.ui.components.ThumbnailCache.memoryCache.get(cacheKey)
        mutableStateOf<android.graphics.Bitmap?>(cached)
    }

    LaunchedEffect(track.id, track.path, track.thumbnailUrl) {
        if (state.artworkBitmap == null) {
            val loaded = if (!track.thumbnailUrl.isNullOrBlank()) {
                com.example.ui.components.loadRemoteAudioThumbnail(
                    url = track.thumbnailUrl,
                    targetSizePx = 1000
                )
            } else {
                com.example.ui.components.loadAudioThumbnail(
                    context = context,
                    audioId = track.id,
                    uri = track.uri,
                    path = track.path,
                    targetSizePx = 1000
                )
            }
            state.artworkBitmap = loaded
        }
    }

    state.effectivePosition = if (state.isSeeking) {
        (state.seekFraction * state.durationMs.coerceAtLeast(1L)).toLong()
    } else {
        state.positionMs
    }

    val artColors = remember(state.artworkBitmap) { state.artworkBitmap?.let { extractArtworkColors(it) } }
    val animatedArtTop by animateColorAsState(artColors?.top ?: AccentSkyBlue, tween(700), label = "art_top")
    val artTop = animatedArtTop
    state.artTop = animatedArtTop
    val artAlpha by animateFloatAsState(if (artColors != null) 1f else 0f, tween(700), label = "art_alpha")
    val artFadeEnd = if (!isLandscapeLayout && state.artScrubTopPx > state.artRootTopPx + 1f) state.artScrubTopPx - state.artRootTopPx else 1400f
    state.artBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0f to artTop.copy(alpha = (if (isDark) 0.62f else 0.50f) * artAlpha),
            0.45f to artTop.copy(alpha = (if (isDark) 0.30f else 0.24f) * artAlpha),
            0.80f to artTop.copy(alpha = (if (isDark) 0.09f else 0.07f) * artAlpha),
            1f to artTop.copy(alpha = 0f),
        ),
        startY = 0f,
        endY = artFadeEnd,
    )

    val alphaFactor = (glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f)
    state.alphaFactor = alphaFactor
    state.screenBg = if (isDark) {
        if (alphaFactor >= 0.99f) Neutral.D090D16
        else Neutral.D090D16.copy(alpha = (0.75f + 0.25f * alphaFactor).coerceIn(0.6f, 1.0f))
    } else {
        val lightBase = if (com.example.ui.components.ViauraSurfaceStyle.systemMode) Neutral.F8FAFC else Neutral.DAE3E9
        if (alphaFactor >= 0.99f) lightBase
        else lightBase.copy(alpha = (0.80f + 0.20f * alphaFactor).coerceIn(0.7f, 1.0f))
    }

    val infiniteTransition = rememberInfiniteTransition(label = "ab_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )
    state.pulseAlpha = pulseAlpha
    state.floatingSheetBg = glassPanelColor(isDark, LocalPanelTransparency.current)
}
