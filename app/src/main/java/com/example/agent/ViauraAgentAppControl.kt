package com.example.agent

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ai.AntigravityHubClient
import com.example.ui.components.SettingsCategoryTab
import com.example.ui.state.AppLanguage
import com.example.ui.state.AppThemeVariant
import com.example.ui.state.AppViewModel
import com.example.ui.state.HwAccelMode
import com.example.ui.state.PlayerSettings
import com.example.ui.state.SeekbarStyle
import com.example.util.AudioFileManager
import com.example.util.AudioLibraryCache
import com.example.util.VideoFileManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * In-app control for Viaura AI: settings pages, every remaining switch, back navigation, and tap / scroll
 * on Viaura's own windows only (no Accessibility permission, other apps can never be touched).
 * Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentAppControl {
    /** Settings page the dashboard should jump to; SettingsSheet consumes it. */
    var settingsRequest by mutableStateOf<SettingsCategoryTab?>(null)

    suspend fun openSettings(host: AgentHostHooks?, tab: String): Boolean {
        val hooks = prepareNavigation(host) ?: return false
        val wanted = tab.trim().uppercase().replace(' ', '_')
        settingsRequest = SettingsCategoryTab.entries.firstOrNull { it.name == wanted }
        hooks.openSettingsSheet()
        return true
    }

    /** Opens Otube (Online Music) inside the Audio section. */
    suspend fun openOtube(host: AgentHostHooks?): Boolean {
        val hooks = prepareNavigation(host) ?: return false
        withContext(Dispatchers.Main) { hooks.openOtube() }
        return true
    }

    /** Opens Vitube (Online Videos) inside the Home section. */
    suspend fun openVitube(host: AgentHostHooks?): Boolean {
        val hooks = prepareNavigation(host) ?: return false
        withContext(Dispatchers.Main) { hooks.openVitube() }
        return true
    }

    /** Executes a user-confirmed destructive/file-move action safely. */
    suspend fun executePendingConfirm(
        context: Context,
        pending: AgentPendingConfirm,
        host: AgentHostHooks?
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val paths = pending.items.map { it.path }.toSet()
        when (pending.kind) {
            "delete_videos" -> {
                val targets = host?.getLibraryVideos().orEmpty().filter { it.path in paths }
                if (targets.isEmpty()) return@withContext false to "No matching videos found"
                val count = VideoFileManager.deleteVideos(context, targets)
                (count > 0) to "Deleted $count video(s)"
            }
            "move_videos" -> {
                val dest = File(pending.destPath)
                if (pending.destPath.isBlank()) return@withContext false to "Missing destination folder"
                val targets = host?.getLibraryVideos().orEmpty().filter { it.path in paths }
                if (targets.isEmpty()) return@withContext false to "No matching videos found"
                val count = VideoFileManager.moveVideos(context, targets, dest)
                (count > 0) to "Moved $count video(s) to ${dest.name}"
            }
            "delete_audio" -> {
                val targets = AudioLibraryCache.getCachedTracks().orEmpty().filter { it.path in paths }
                if (targets.isEmpty()) return@withContext false to "No matching audio found"
                val count = AudioFileManager.deleteAudioTracks(context, targets)
                (count > 0) to "Deleted $count song(s)"
            }
            "move_audio" -> {
                val dest = File(pending.destPath)
                if (pending.destPath.isBlank()) return@withContext false to "Missing destination folder"
                val targets = AudioLibraryCache.getCachedTracks().orEmpty().filter { it.path in paths }
                if (targets.isEmpty()) return@withContext false to "No matching audio found"
                val count = AudioFileManager.moveAudioTracks(context, targets, dest)
                (count > 0) to "Moved $count song(s) to ${dest.name}"
            }
            else -> false to "Unknown confirmation action"
        }
    }

    /** Leaves the player / settings first so the destination is really visible. Returns the fresh hooks. */
    suspend fun prepareNavigation(host: AgentHostHooks?): AgentHostHooks? = withContext(Dispatchers.Main) {
        ViauraAgentController.setSheetVisible(false)
        host?.closeSettingsSheet?.invoke()
        val player = ViauraAgentController.activeVideoPlayer()
        if (player != null) {
            player.exitPlayer()
            delay(700L)
        } else delay(150L)
        ViauraAgentController.host() ?: host
    }

    suspend fun goBack(host: AgentHostHooks?): Boolean = withContext(Dispatchers.Main) {
        ViauraAgentController.setSheetVisible(false)
        delay(150L)
        val player = ViauraAgentController.activeVideoPlayer()
        val activity = AntigravityHubClient.currentActivity() as? ComponentActivity
        when {
            host?.closeSettingsSheet?.invoke() == true -> true
            player != null -> { player.exitPlayer(); true }
            // without a registered back handler "back" would leave the app
            activity?.onBackPressedDispatcher?.hasEnabledCallbacks() == true -> {
                activity.onBackPressedDispatcher.onBackPressed(); true
            }
            else -> false
        }
    }

    /** Viaura's top window (sheet / dialog if one is open, else the screen itself). */
    private fun topAppView(): View? {
        val activity = AntigravityHubClient.currentActivity() ?: return null
        if (!ViauraAgentScreenShare.appInForeground) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            android.view.inspector.WindowInspector.getGlobalWindowViews()
                .lastOrNull { it.isShown && it.hasWindowFocus() }?.let { return it }
        }
        return activity.window?.decorView
    }

    /** x, y are fractions (0..1) of the screenshot the model was given. */
    suspend fun tap(x: Float, y: Float): Boolean = gesture(x, y, x, y, 60L)

    suspend fun scroll(direction: String): Boolean = when (direction.lowercase()) {
        "up" -> gesture(0.5f, 0.35f, 0.5f, 0.75f, 300L)
        "left" -> gesture(0.2f, 0.5f, 0.8f, 0.5f, 300L)
        "right" -> gesture(0.8f, 0.5f, 0.2f, 0.5f, 300L)
        else -> gesture(0.5f, 0.75f, 0.5f, 0.35f, 300L)
    }

    private suspend fun gesture(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean =
        withContext(Dispatchers.Main) {
            ViauraAgentController.setSheetVisible(false)
            delay(450L)
            val view = topAppView() ?: return@withContext false
            (view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
            val screen = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            AntigravityHubClient.currentActivity()?.windowManager?.defaultDisplay?.getRealMetrics(screen)
            val origin = IntArray(2).also { view.getLocationOnScreen(it) }
            fun px(f: Float) = f.coerceIn(0f, 1f) * screen.widthPixels - origin[0]
            fun py(f: Float) = f.coerceIn(0f, 1f) * screen.heightPixels - origin[1]
            val down = SystemClock.uptimeMillis()
            fun send(action: Int, x: Float, y: Float) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                view.dispatchTouchEvent(event)
                event.recycle()
            }
            send(MotionEvent.ACTION_DOWN, px(x1), py(y1))
            val steps = 12
            for (i in 1..steps) {
                delay(durationMs / steps)
                if (x1 != x2 || y1 != y2) {
                    send(MotionEvent.ACTION_MOVE, px(x1 + (x2 - x1) * i / steps), py(y1 + (y2 - y1) * i / steps))
                }
            }
            send(MotionEvent.ACTION_UP, px(x2), py(y2))
            true
        }

    private class Flag(val key: String, val get: (PlayerSettings) -> Boolean, val set: (PlayerSettings, Boolean) -> PlayerSettings)

    private val playerFlags = listOf(
        Flag("savePositionOnQuit", { it.savePositionOnQuit }, { s, v -> s.copy(savePositionOnQuit = v) }),
        Flag("closeAfterEnd", { it.closeAfterEnd }, { s, v -> s.copy(closeAfterEnd = v) }),
        Flag("autoplayNext", { it.autoplayNext }, { s, v -> s.copy(autoplayNext = v) }),
        Flag("repeatPlaylistAfterLast", { it.repeatPlaylistAfterLast }, { s, v -> s.copy(repeatPlaylistAfterLast = v) }),
        Flag("enableNextPrevious", { it.enableNextPrevious }, { s, v -> s.copy(enableNextPrevious = v) }),
        Flag("keepScreenOnPaused", { it.keepScreenOnPaused }, { s, v -> s.copy(keepScreenOnPaused = v) }),
        Flag("autoplayAfterUnlock", { it.autoplayAfterUnlock }, { s, v -> s.copy(autoplayAfterUnlock = v) }),
        Flag("showMediaInfoChooser", { it.showMediaInfoChooser }, { s, v -> s.copy(showMediaInfoChooser = v) }),
        Flag("showStatusBar", { it.showStatusBar }, { s, v -> s.copy(showStatusBar = v) }),
        Flag("showNavigationBar", { it.showNavigationBar }, { s, v -> s.copy(showNavigationBar = v) }),
        Flag("safeAreaWindow", { it.safeAreaWindow }, { s, v -> s.copy(safeAreaWindow = v) }),
        Flag("hidePlayerButtonsBackground", { it.hidePlayerButtonsBackground }, { s, v -> s.copy(hidePlayerButtonsBackground = v) }),
        Flag("alwaysDarkPlayerButtonBackground", { it.alwaysDarkPlayerButtonBackground }, { s, v -> s.copy(alwaysDarkPlayerButtonBackground = v) }),
        Flag("reduceAnimation", { it.reduceAnimation }, { s, v -> s.copy(reduceAnimation = v) }),
        Flag("showLoadingCircle", { it.showLoadingCircle }, { s, v -> s.copy(showLoadingCircle = v) }),
        Flag("allowGesturesInPanels", { it.allowGesturesInPanels }, { s, v -> s.copy(allowGesturesInPanels = v) }),
        Flag("swapVolumeBrightness", { it.swapVolumeBrightness }, { s, v -> s.copy(swapVolumeBrightness = v) }),
        Flag("gestureHudOppositeSide", { it.gestureHudOppositeSide }, { s, v -> s.copy(gestureHudOppositeSide = v) }),
        Flag("rippleOnDoubleTap", { it.rippleOnDoubleTap }, { s, v -> s.copy(rippleOnDoubleTap = v) }),
        Flag("showSeekTime", { it.showSeekTime }, { s, v -> s.copy(showSeekTime = v) }),
        Flag("showBufferedRange", { it.showBufferedRange }, { s, v -> s.copy(showBufferedRange = v) }),
        Flag("preciseSeeking", { it.preciseSeeking }, { s, v -> s.copy(preciseSeeking = v) }),
        Flag("thumbFastPreview", { it.thumbFastPreview }, { s, v -> s.copy(thumbFastPreview = v) }),
        Flag("onlineSkipMarkers", { it.onlineSkipMarkers }, { s, v -> s.copy(onlineSkipMarkers = v) }),
        Flag("detectChapterIntroOutro", { it.detectChapterIntroOutro }, { s, v -> s.copy(detectChapterIntroOutro = v) }),
        Flag("subtitlesInScreenshots", { it.subtitlesInScreenshots }, { s, v -> s.copy(subtitlesInScreenshots = v) }),
        Flag("volumeSliderOverlay", { it.volumeSliderOverlay }, { s, v -> s.copy(volumeSliderOverlay = v) }),
        Flag("brightnessSliderOverlay", { it.brightnessSliderOverlay }, { s, v -> s.copy(brightnessSliderOverlay = v) }),
        Flag("holdSpeedOverlay", { it.holdSpeedOverlay }, { s, v -> s.copy(holdSpeedOverlay = v) }),
        Flag("aspectRatioFeedback", { it.aspectRatioFeedback }, { s, v -> s.copy(aspectRatioFeedback = v) }),
        Flag("zoomLevelFeedback", { it.zoomLevelFeedback }, { s, v -> s.copy(zoomLevelFeedback = v) }),
        Flag("repeatShuffleFeedback", { it.repeatShuffleFeedback }, { s, v -> s.copy(repeatShuffleFeedback = v) }),
        Flag("actionFeedbackPills", { it.actionFeedbackPills }, { s, v -> s.copy(actionFeedbackPills = v) }),
        Flag("equalizerEnabled", { it.equalizerEnabled }, { s, v -> s.copy(equalizerEnabled = v) }),
        Flag("volumeNormalization", { it.volumeNormalization }, { s, v -> s.copy(volumeNormalization = v) }),
        Flag("dynamicRangeCompression", { it.dynamicRangeCompression }, { s, v -> s.copy(dynamicRangeCompression = v) }),
        Flag("voiceEnhancement", { it.voiceEnhancement }, { s, v -> s.copy(voiceEnhancement = v) }),
        Flag("pinchToZoomSubtitles", { it.pinchToZoomSubtitles }, { s, v -> s.copy(pinchToZoomSubtitles = v) }),
        Flag("swipeSubtitlesToSeekDialog", { it.swipeSubtitlesToSeekDialog }, { s, v -> s.copy(swipeSubtitlesToSeekDialog = v) }),
        Flag("horizontalSwipeToSeek", { it.horizontalSwipeToSeek }, { s, v -> s.copy(horizontalSwipeToSeek = v) }),
        Flag("swipeUpCenterForPlaylist", { it.swipeUpCenterForPlaylist }, { s, v -> s.copy(swipeUpCenterForPlaylist = v) }),
        Flag("dynamicSpeedOverlay", { it.dynamicSpeedOverlay }, { s, v -> s.copy(dynamicSpeedOverlay = v) }),
        Flag("enableSingleTap", { it.enableSingleTap }, { s, v -> s.copy(enableSingleTap = v) }),
        Flag("singleTapCenterGesture", { it.singleTapCenterGesture }, { s, v -> s.copy(singleTapCenterGesture = v) }),
        Flag("holdDragMovesSubtitles", { it.holdDragMovesSubtitles }, { s, v -> s.copy(holdDragMovesSubtitles = v) }),
        Flag("swipeOnSubtitleSeeksCues", { it.swipeOnSubtitleSeeksCues }, { s, v -> s.copy(swipeOnSubtitleSeeksCues = v) }),
        Flag("mediaPreviousControl", { it.mediaPreviousControl }, { s, v -> s.copy(mediaPreviousControl = v) }),
        Flag("mediaPlayPauseControl", { it.mediaPlayPauseControl }, { s, v -> s.copy(mediaPlayPauseControl = v) }),
        Flag("mediaNextControl", { it.mediaNextControl }, { s, v -> s.copy(mediaNextControl = v) }),
        Flag("applySubtitleLanguageToSelectedContentOnly", { it.applySubtitleLanguageToSelectedContentOnly }, { s, v -> s.copy(applySubtitleLanguageToSelectedContentOnly = v) }),
        Flag("subtitleSignsAndSongs", { it.subtitleSignsAndSongs }, { s, v -> s.copy(subtitleSignsAndSongs = v) }),
        Flag("dualSubtitlesEnabled", { it.dualSubtitlesEnabled }, { s, v -> s.copy(dualSubtitlesEnabled = v) }),
        Flag("detectSubtitlesByFilename", { it.detectSubtitlesByFilename }, { s, v -> s.copy(detectSubtitlesByFilename = v) }),
        Flag("autoLoadExternalSubtitles", { it.autoLoadExternalSubtitles }, { s, v -> s.copy(autoLoadExternalSubtitles = v) }),
        Flag("overrideAssSsaSubtitles", { it.overrideAssSsaSubtitles }, { s, v -> s.copy(overrideAssSsaSubtitles = v) }),
        Flag("scaleSubtitlesByWindow", { it.scaleSubtitlesByWindow }, { s, v -> s.copy(scaleSubtitlesByWindow = v) }),
        Flag("showVideoEmbeddedSubtitleFonts", { it.showVideoEmbeddedSubtitleFonts }, { s, v -> s.copy(showVideoEmbeddedSubtitleFonts = v) }),
        Flag("subtitleBold", { it.subtitleBold }, { s, v -> s.copy(subtitleBold = v) }),
        Flag("subtitleItalic", { it.subtitleItalic }, { s, v -> s.copy(subtitleItalic = v) }),
        Flag("subtitleUnderline", { it.subtitleUnderline }, { s, v -> s.copy(subtitleUnderline = v) }),
        Flag("subtitleBlendWithVideo", { it.subtitleBlendWithVideo }, { s, v -> s.copy(subtitleBlendWithVideo = v) }),
        Flag("advancedAssEnabled", { it.advancedAssEnabled }, { s, v -> s.copy(advancedAssEnabled = v) }),
        Flag("rawSubtitleEditorEnabled", { it.rawSubtitleEditorEnabled }, { s, v -> s.copy(rawSubtitleEditorEnabled = v) }),
        Flag("audioPlayerShowSkipButtons", { it.audioPlayerShowSkipButtons }, { s, v -> s.copy(audioPlayerShowSkipButtons = v) }),
        Flag("audioPlayerSwipeArtworkToSkip", { it.audioPlayerSwipeArtworkToSkip }, { s, v -> s.copy(audioPlayerSwipeArtworkToSkip = v) }),
        Flag("audioPlayerDoubleTapArtworkPlayPause", { it.audioPlayerDoubleTapArtworkPlayPause }, { s, v -> s.copy(audioPlayerDoubleTapArtworkPlayPause = v) }),
        Flag("audioPlayerArtworkPulseGlow", { it.audioPlayerArtworkPulseGlow }, { s, v -> s.copy(audioPlayerArtworkPulseGlow = v) }),
        Flag("audioPlayerShowLyricsHint", { it.audioPlayerShowLyricsHint }, { s, v -> s.copy(audioPlayerShowLyricsHint = v) }),
        Flag("audioPlayerAutoOpenLyrics", { it.audioPlayerAutoOpenLyrics }, { s, v -> s.copy(audioPlayerAutoOpenLyrics = v) }),
        Flag("audioPlayerInstantPreviousTrack", { it.audioPlayerInstantPreviousTrack }, { s, v -> s.copy(audioPlayerInstantPreviousTrack = v) }),
        Flag("audioPlayerKeepScreenOn", { it.audioPlayerKeepScreenOn }, { s, v -> s.copy(audioPlayerKeepScreenOn = v) }),
    )

    /** Names of the extra settings, told to the model. */
    val extraSettingKeys: String by lazy {
        (playerFlags.map { it.key } + listOf("useSystemFont", "showFullName", "showNewVideoLabel", "showFolderUnplayedBadge", "autoScrollToLastPlayed", "treePathCompression", "dualPaneView", "showVideoThumbnails", "tapThumbnailToSelect", "showNetworkThumbnails", "showHomeTab", "showPlaylistsTab", "showNetworkTab", "showDownloadsTab", "showJellyfinTab", "showPlexTab", "showEmbyTab", "liquidGlassControls", "showPlayerNotifications", "volumeNormalization", "enableAudioPitchCorrection", "rememberSelectedAudioTrack", "gaplessPlaybackEnabled",
            "appScale", "glassBlur", "frameStep", "volumeBoostCap", "newVideoDays", "watchedThreshold",
            "animationSpeed", "language", "appTheme", "seekbarStyle", "hwDecoding",
            "orientation", "portraitButtonsPosition", "landscapeButtonsPosition", "clockFormat",
            "screenshotFormat", "customSkipDuration", "controlsTimeoutMs", "hdrToneMapping",
            "deinterlaceMode", "audioChannelMode", "surroundSoundMode", "videoFilterPreset",
            "videoBrightness", "videoContrast", "videoSaturation", "videoVibrance", "videoGamma",
            "videoShadows", "videoSharpness", "videoDenoise", "videoHue", "videoTemperature",
            "videoTint", "equalizerPreset", "equalizerVolumeBoostDb", "doubleTapSeekDuration",
            "horizontalSwipeSensitivity", "holdSpeedMultiplier", "audioPlayerSkipSeconds",
            "subtitleFontSize", "subtitleScale", "subtitlePosition", "subtitleBorderStyle")).joinToString("|")
    }

    /** Settings not covered by ViauraAgentActionExecutor.applySetting. Null = unknown key. */
    fun applyExtraSetting(vm: AppViewModel, key: String, value: Any?): Pair<String, Boolean>? {
        val ui = vm.uiState.value
        val ps = ui.playerSettings
        playerFlags.firstOrNull { it.key.equals(key, true) }?.let { f ->
            return flag(f.key, f.get(ps), value) { vm.setPlayerSettings(f.set(ps, it)) }
        }
        val text = value?.toString()?.trim().orEmpty()
        val number = text.removeSuffix("%").removeSuffix("x").toFloatOrNull()
        fun numeric(name: String, apply: (Float) -> Unit): Pair<String, Boolean> =
            if (number == null) "$name needs a number" to false else { apply(number); "$name → $text" to true }
        fun <T : Enum<T>> choice(name: String, all: Array<T>, apply: (T) -> Unit): Pair<String, Boolean> {
            val match = all.firstOrNull { it.name.equals(text.replace(' ', '_'), true) }
                ?: return "$name options: ${all.joinToString { it.name }}" to false
            apply(match)
            return "$name → ${match.name}" to true
        }
        return when (key.lowercase()) {
            "usesystemfont" -> flag("useSystemFont", ui.useSystemFont, value) { vm.setUseSystemFont(it) }
            "showfullname" -> flag("showFullName", ui.showFullName, value) { vm.setShowFullName(it) }
            "shownewvideolabel" -> flag("showNewVideoLabel", ui.showNewVideoLabel, value) { vm.setShowNewVideoLabel(it) }
            "showfolderunplayedbadge" -> flag("showFolderUnplayedBadge", ui.showFolderUnplayedBadge, value) { vm.setShowFolderUnplayedBadge(it) }
            "autoscrolltolastplayed" -> flag("autoScrollToLastPlayed", ui.autoScrollToLastPlayed, value) { vm.setAutoScrollToLastPlayed(it) }
            "treepathcompression" -> flag("treePathCompression", ui.treePathCompression, value) { vm.setTreePathCompression(it) }
            "dualpaneview" -> flag("dualPaneView", ui.dualPaneView, value) { vm.setDualPaneView(it) }
            "showvideothumbnails" -> flag("showVideoThumbnails", ui.showVideoThumbnails, value) { vm.setShowVideoThumbnails(it) }
            "tapthumbnailtoselect" -> flag("tapThumbnailToSelect", ui.tapThumbnailToSelect, value) { vm.setTapThumbnailToSelect(it) }
            "shownetworkthumbnails" -> flag("showNetworkThumbnails", ui.showNetworkThumbnails, value) { vm.setShowNetworkThumbnails(it) }
            "showhometab" -> flag("showHomeTab", ui.showHomeTab, value) { vm.setShowHomeTab(it) }
            "showplayliststab" -> flag("showPlaylistsTab", ui.showPlaylistsTab, value) { vm.setShowPlaylistsTab(it) }
            "shownetworktab" -> flag("showNetworkTab", ui.showNetworkTab, value) { vm.setShowNetworkTab(it) }
            "showdownloadstab" -> flag("showDownloadsTab", ui.showDownloadsTab, value) { vm.setShowDownloadsTab(it) }
            "showjellyfintab" -> flag("showJellyfinTab", ui.showJellyfinTab, value) { vm.setShowJellyfinTab(it) }
            "showplextab" -> flag("showPlexTab", ui.showPlexTab, value) { vm.setShowPlexTab(it) }
            "showembytab" -> flag("showEmbyTab", ui.showEmbyTab, value) { vm.setShowEmbyTab(it) }
            "liquidglasscontrols" -> flag("liquidGlassControls", ui.liquidGlassControls, value) { vm.setLiquidGlassControls(it) }
            "showplayernotifications" -> flag("showPlayerNotifications", ui.showPlayerNotifications, value) { vm.setShowPlayerNotifications(it) }
            "volumenormalization" -> flag("volumeNormalization", ui.volumeNormalization, value) { vm.setVolumeNormalization(it) }
            "enableaudiopitchcorrection" -> flag("enableAudioPitchCorrection", ui.enableAudioPitchCorrection, value) { vm.setEnableAudioPitchCorrection(it) }
            "rememberselectedaudiotrack" -> flag("rememberSelectedAudioTrack", ui.rememberSelectedAudioTrack, value) { vm.setRememberSelectedAudioTrack(it) }
            "gaplessplaybackenabled" -> flag("gaplessPlaybackEnabled", ui.gaplessPlaybackEnabled, value) { vm.setGaplessPlaybackEnabled(it) }
            "appscale" -> numeric("App Scale") { vm.setAppScale(it.coerceIn(1f, 100f)) }
            "glassblur" -> numeric("Glass Blur") { vm.setGlassBlurTransparency(it.coerceIn(10f, 100f)) }
            "framestep" -> numeric("Frame Step") { vm.setFrameStepAmount(it.toInt().coerceIn(1, 60)) }
            "volumeboostcap" -> numeric("Volume Boost") { vm.setVolumeBoostCap(it.toInt().coerceIn(100, 200)) }
            "newvideodays" -> numeric("New Video Days") { vm.setNewVideoDaysThreshold(it.toInt().coerceIn(1, 60)) }
            "watchedthreshold" -> numeric("Watched Threshold") { vm.setWatchedThresholdPercent(it.toInt().coerceIn(50, 100)) }
            "animationspeed" -> numeric("Animation Speed") { vm.setAnimationSpeed(it) }
            "language" -> choice("Language", AppLanguage.entries.toTypedArray()) { vm.setLanguage(it) }
            "apptheme" -> choice("App Theme", AppThemeVariant.entries.toTypedArray()) { vm.setAppTheme(it) }
            "seekbarstyle" -> choice("Seekbar", SeekbarStyle.entries.toTypedArray()) { vm.setSeekbarStyle(it) }
            "hwdecoding" -> choice("Decoder", HwAccelMode.entries.toTypedArray()) { vm.setHwAccelMode(it) }
            "orientation" -> { val v = text.uppercase().ifBlank { return null }; vm.setPlayerSettings(ps.copy(orientation = v)); "Orientation → $v" to true }
            "portraitbuttonsposition", "portraitplaybackbuttonsposition" -> { val v = if (text.equals("BOTTOM", true)) "BOTTOM" else "CENTER"; vm.setPlayerSettings(ps.copy(portraitPlaybackButtonsPosition = v)); "Portrait buttons → $v" to true }
            "landscapebuttonsposition", "landscapeplaybackbuttonsposition" -> { val v = if (text.equals("BOTTOM", true)) "BOTTOM" else "CENTER"; vm.setPlayerSettings(ps.copy(landscapePlaybackButtonsPosition = v)); "Landscape buttons → $v" to true }
            "clockformat", "timenetworkclockformat" -> { val v = text.uppercase().takeIf { it in setOf("NONE", "SYSTEM", "12_HOUR", "24_HOUR") } ?: "SYSTEM"; vm.setPlayerSettings(ps.copy(timeNetworkClockFormat = v)); "Clock → $v" to true }
            "screenshotformat" -> { val v = text.uppercase().takeIf { it in setOf("PNG", "JPEG", "WEBP") } ?: "PNG"; vm.setPlayerSettings(ps.copy(screenshotFormat = v)); "Screenshot format → $v" to true }
            "customskipduration" -> numeric("Custom Skip") { vm.setPlayerSettings(ps.copy(customSkipDuration = it.toInt().coerceIn(5, 300))) }
            "controlstimeoutms", "hideplayercontrolstimeoutms" -> numeric("Controls Timeout") { vm.setPlayerSettings(ps.copy(hidePlayerControlsTimeoutMs = it.toInt().coerceIn(500, 10000))) }
            "hdrtonemapping" -> { val v = text.uppercase().takeIf { it in setOf("AUTO", "OFF", "BT2390", "MOBIUS", "HABLE") } ?: "AUTO"; vm.setPlayerSettings(ps.copy(hdrToneMapping = v)); "HDR Tone Mapping → $v" to true }
            "deinterlacemode" -> { val v = text.uppercase().takeIf { it in setOf("AUTO", "ON", "OFF") } ?: "AUTO"; vm.setPlayerSettings(ps.copy(deinterlaceMode = v)); "Deinterlace → $v" to true }
            "audiochannelmode" -> { vm.setPlayerSettings(ps.copy(audioChannelMode = text.ifBlank { "auto-safe" })); "Audio channels → $text" to true }
            "surroundsoundmode" -> { vm.setPlayerSettings(ps.copy(surroundSoundMode = text.uppercase().ifBlank { "OFF" })); "Surround → ${text.uppercase()}" to true }
            "videofilterpreset" -> { vm.setPlayerSettings(ps.copy(videoFilterPreset = text.lowercase().ifBlank { "none" })); "Video filter → $text" to true }
            "videobrightness" -> numeric("Video Brightness") { vm.setPlayerSettings(ps.copy(videoBrightness = it.toInt().coerceIn(-100, 100))) }
            "videocontrast" -> numeric("Video Contrast") { vm.setPlayerSettings(ps.copy(videoContrast = it.toInt().coerceIn(-100, 100))) }
            "videosaturation" -> numeric("Video Saturation") { vm.setPlayerSettings(ps.copy(videoSaturation = it.toInt().coerceIn(-100, 100))) }
            "videovibrance" -> numeric("Video Vibrance") { vm.setPlayerSettings(ps.copy(videoVibrance = it.toInt().coerceIn(-100, 100))) }
            "videogamma" -> numeric("Video Gamma") { vm.setPlayerSettings(ps.copy(videoGamma = it.toInt().coerceIn(-100, 100))) }
            "videoshadows" -> numeric("Video Shadows") { vm.setPlayerSettings(ps.copy(videoShadows = it.toInt().coerceIn(-100, 100))) }
            "videosharpness" -> numeric("Video Sharpness") { vm.setPlayerSettings(ps.copy(videoSharpness = it.toInt().coerceIn(-100, 100))) }
            "videodenoise" -> numeric("Video Denoise") { vm.setPlayerSettings(ps.copy(videoDenoise = it.toInt().coerceIn(0, 100))) }
            "videohue" -> numeric("Video Hue") { vm.setPlayerSettings(ps.copy(videoHue = it.toInt().coerceIn(-100, 100))) }
            "videotemperature" -> numeric("Video Temperature") { vm.setPlayerSettings(ps.copy(videoTemperature = it.toInt().coerceIn(-100, 100))) }
            "videotint" -> numeric("Video Tint") { vm.setPlayerSettings(ps.copy(videoTint = it.toInt().coerceIn(-100, 100))) }
            "equalizerpreset" -> { vm.setPlayerSettings(ps.copy(equalizerPreset = text.ifBlank { "Flat" })); "EQ Preset → $text" to true }
            "equalizervolumeboostdb" -> numeric("EQ Boost") { vm.setPlayerSettings(ps.copy(equalizerVolumeBoostDb = it.coerceIn(0f, 15f))) }
            "doubletapseekduration" -> numeric("Double Tap Seek") { vm.setPlayerSettings(ps.copy(doubleTapSeekDuration = it.toInt().coerceIn(1, 120))) }
            "horizontalswipesensitivity" -> numeric("Swipe Sensitivity") { vm.setPlayerSettings(ps.copy(horizontalSwipeSensitivity = it.toInt().coerceIn(1, 30))) }
            "holdspeedmultiplier" -> numeric("Hold Speed") { vm.setPlayerSettings(ps.copy(holdSpeedMultiplier = it.toDouble().coerceIn(1.25, 4.0))) }
            "audioplayerskipseconds" -> numeric("Audio Skip Sec") { vm.setPlayerSettings(ps.copy(audioPlayerSkipSeconds = it.toInt().coerceIn(5, 60))) }
            "subtitlefontsize" -> numeric("Subtitle Font Size") { vm.setPlayerSettings(ps.copy(subtitleFontSize = it.coerceIn(16f, 120f))) }
            "subtitlescale" -> numeric("Subtitle Scale") { vm.setPlayerSettings(ps.copy(subtitleScale = it.coerceIn(0.4f, 2.5f))) }
            "subtitleposition" -> numeric("Subtitle Position") { vm.setPlayerSettings(ps.copy(subtitlePosition = it.coerceIn(0f, 100f))) }
            "subtitleborderstyle" -> { vm.setPlayerSettings(ps.copy(subtitleBorderStyle = text.lowercase().ifBlank { "outline_shadow" })); "Subtitle border → $text" to true }
            else -> null
        }
    }

    private fun flag(name: String, current: Boolean, value: Any?, apply: (Boolean) -> Unit): Pair<String, Boolean> {
        val next = when (value?.toString()?.lowercase()) {
            "true", "on", "1", "yes" -> true
            "false", "off", "0", "no" -> false
            else -> !current
        }
        apply(next)
        return "$name → ${if (next) "ON" else "OFF"}" to true
    }
}
