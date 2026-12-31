package com.example.ui.screens

import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.util.Rational
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.player.ActivePlayerSession
import com.example.player.AudioLanguageMatcher
import com.example.player.SubtitleFontManager
import com.example.player.TrackAudioConfig
import com.example.player.VideoMiniPlayerManager
import com.example.player.VideoMiniSession
import com.example.ui.state.PlayerSettings
import com.example.util.AppHaptics
import com.example.util.AttachedSubtitleRecord
import com.example.util.CustomSubtitlePersistenceManager
import com.example.util.MediaSeenManager
import com.example.util.PipModeState
import com.example.util.SubtitleSessionMemory
import com.example.util.VideoAudioSelectionMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Window orientation, lifecycle, PiP, Cast, thumbnail, audio/EQ/filter/flip sync,
 * preferred track selection, and Back/Dispose exit effects for VideoPlayerScreenState.
 * Feature: Video Player Lifecycle Effects. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */
@Composable
internal fun VideoPlayerLifecycleEffects(state: VideoPlayerScreenState) {
    val context = state.context
    val activity = state.activity
    val uiState = state.uiState
    val controller = state.controller
    val coroutineScope = state.coroutineScope
    val myPlayerSessionId = state.myPlayerSessionId

    // Haptic feedback is for the app UI only: keep every player control / gesture silent while this screen is open.
    DisposableEffect(Unit) {
        AppHaptics.inVideoPlayer = true
        onDispose {
            if (ActivePlayerSession.currentId == myPlayerSessionId) {
                AppHaptics.inVideoPlayer = false
            }
        }
    }

    // Expose live video player controls to Viaura AI Agent while this video screen is open.
    DisposableEffect(controller) {
        com.example.agent.ViauraAgentController.registerVideoPlayer(
            sessionId = myPlayerSessionId,
            controller = controller,
            currentTitle = { state.currentVideo?.displayName.orEmpty() },
            hasNext = { state.currentVideoIndex in 0 until (state.currentPlaylist.size - 1) },
            hasPrevious = { state.currentVideoIndex > 0 },
            playNext = {
                if (state.currentPlaylist.isNotEmpty() && state.currentVideoIndex + 1 < state.currentPlaylist.size) {
                    state.playEpisodeAtIndex(state.currentVideoIndex + 1)
                    true
                } else false
            },
            playPrevious = {
                if (state.currentPlaylist.isNotEmpty() && state.currentVideoIndex > 0) {
                    state.playEpisodeAtIndex(state.currentVideoIndex - 1)
                    true
                } else false
            },
            toggleSubtitles = { state.handleToggleSubtitleVisibility() },
            exitPlayer = { state.exitPlayerNow() }
        )
        onDispose {
            com.example.agent.ViauraAgentController.unregisterVideoPlayer(myPlayerSessionId)
        }
    }

    LaunchedEffect(state.isLandscape) {
        if (state.isLandscape) {
            state.wasInLandscape = true
        }
        state.onLandscapeChanged(state.isLandscape)
    }

    // Physical orientation follows the selected Player Settings mode.
    DisposableEffect(uiState.playerSettings.orientation, uiState.playerSettings.portraitChannelPlayer) {
        applySeamlessRotationAnimation(activity?.window)
        val requested = when (uiState.playerSettings.orientation) {
            "VIDEO" -> if (state.entryVideoIsWide || state.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "PORTRAIT" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "REVERSE_PORTRAIT" -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            "SENSOR_PORTRAIT" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "LANDSCAPE" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            "REVERSE_LANDSCAPE" -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            "SENSOR_LANDSCAPE" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
        val requestedFinal = requested
        if (!state.entryFakeLandscape) {
            activity?.requestedOrientation = requestedFinal
        }
        onDispose {
            if (ActivePlayerSession.currentId == myPlayerSessionId) {
                activity?.window?.let { window ->
                    val params = window.attributes
                    params.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_ROTATE
                    window.attributes = params
                }
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    // Hand-off: after the slide-in finishes, switch the window to real landscape without the
    // system rotation animation, then drop the Compose rotation on the very next frame.
    LaunchedEffect(Unit) {
        if (!state.entryFakeLandscape) return@LaunchedEffect
        val speed = uiState.animationSpeed.coerceIn(0.25f, 2f)
        delay((420 / speed).toLong())
        activity?.window?.let { window ->
            val params = window.attributes
            params.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT
            window.attributes = params
        }
        activity?.requestedOrientation = if (state.entryRequestedMode == "REVERSE_LANDSCAPE") {
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        // Safety net: never stay in the fake-landscape state if the rotation never arrives.
        delay(1800)
        state.entryFakeLandscape = false
    }
    LaunchedEffect(state.entryFakeLandscape, state.isLandscape) {
        if (state.entryFakeLandscape && state.isLandscape) {
            androidx.compose.runtime.withFrameNanos { }
            state.entryFakeLandscape = false
            applySeamlessRotationAnimation(activity?.window)
            if (state.entryRequestedMode == "SENSOR_LANDSCAPE" || state.entryRequestedMode == "VIDEO") {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    LaunchedEffect(state.currentVideo) {
        val currentVideo = state.currentVideo
        if (currentVideo != null) {
            MediaSeenManager.markSeen(context, currentVideo.path, currentVideo.id)
        }
    }

    // A controller taken over from the mini player already has the user's delays: the panels start from those values
    LaunchedEffect(controller, state.currentVideo) {
        val initialSubDelay = if (controller.userSubtitleDelayMs == 0L && uiState.playerSettings.defaultSubtitleDelayMs != 0L) {
            uiState.playerSettings.defaultSubtitleDelayMs.also { controller.setSubtitleDelay(it) }
        } else {
            controller.userSubtitleDelayMs
        }
        val initialAudioDelay = if (controller.userAudioDelayMs == 0L && uiState.playerSettings.defaultAudioDelayMs != 0L) {
            uiState.playerSettings.defaultAudioDelayMs.also { controller.setAudioDelay(it) }
        } else {
            controller.userAudioDelayMs
        }
        state.subtitleOffsetMs = initialSubDelay
        state.audioDelayMs = initialAudioDelay
    }

    LaunchedEffect(state.configuration.orientation) {
        if (state.lastKnownOrientation != state.configuration.orientation) {
            state.lastKnownOrientation = state.configuration.orientation
        }
    }

    LaunchedEffect(state.selectedAudioTrackId, state.realAudioTracks, state.currentVideo) {
        val video = state.currentVideo ?: return@LaunchedEffect
        val activeAudio = state.realAudioTracks.firstOrNull { it.id == state.selectedAudioTrackId }
        val savedAudioDelay = com.example.player.TrackDelayMemory.getAudioDelay(
            context = context,
            videoPath = video.path,
            videoId = video.id,
            track = activeAudio
        )
        val resolvedDelay = savedAudioDelay ?: uiState.playerSettings.defaultAudioDelayMs
        if (state.audioDelayMs != resolvedDelay || controller.userAudioDelayMs != resolvedDelay) {
            state.audioDelayMs = resolvedDelay
            controller.setAudioDelay(resolvedDelay)
        }
    }

    LaunchedEffect(state.selectedAudioTrackId, state.trackAudioConfigs, state.resolvedPlayablePath) {
        val config = state.trackAudioConfigs[state.selectedAudioTrackId] ?: TrackAudioConfig()
        controller.setAudioProcessing(config.channelMode, config.volumeNormalization, config.dynamicRangeCompression, config.nightMode)
    }

    // Audio Equalizer & Dynamic Filter Sync
    LaunchedEffect(state.resolvedPlayablePath, state.equalizerEnabled, state.eq60Hz, state.eq230Hz, state.eq910Hz, state.eq3600Hz, state.eq14000Hz, state.volumeBoostDb) {
        controller.setEqualizer(
            enabled = state.equalizerEnabled,
            eq60Hz = state.eq60Hz,
            eq230Hz = state.eq230Hz,
            eq910Hz = state.eq910Hz,
            eq3600Hz = state.eq3600Hz,
            eq14000Hz = state.eq14000Hz,
            volumeBoostDb = state.volumeBoostDb
        )
    }

    // Video Filter Presets & Manual Video Adjustments Live Sync
    LaunchedEffect(state.resolvedPlayablePath, state.videoFilterPreset, state.manualVideoAdjustments) {
        controller.setVideoFilterAndAdjustments(state.videoFilterPreset, state.manualVideoAdjustments)
    }

    // Flip Vertical / Mirror -> actual xe video frames. Keyed on resolvedPlayablePath so the state
    // (which is reset per video via remember(currentVideo)) is pushed again whenever the video changes.
    LaunchedEffect(state.resolvedPlayablePath, state.isVideoFlippedVertically, state.isVideoMirrored) {
        controller.setVideoTransform(
            flipVertical = state.isVideoFlippedVertically,
            mirrorHorizontal = state.isVideoMirrored
        )
    }

    // Apply Audio Pitch Correction setting
    LaunchedEffect(uiState.enableAudioPitchCorrection) {
        state.isPitchCorrectionEnabled = uiState.enableAudioPitchCorrection
        controller.setAudioPitchCorrection(uiState.enableAudioPitchCorrection)
    }

    // Apply Audio Volume Normalization setting
    LaunchedEffect(uiState.volumeNormalization) {
        controller.setVolumeNormalization(uiState.volumeNormalization)
    }

    // Apply Audio Channel Mode setting
    LaunchedEffect(uiState.audioChannelMode) {
        controller.setAudioChannelMode(uiState.audioChannelMode)
    }

    // Apply subtitle settings live and before each subsequent media load.
    LaunchedEffect(state.liveSubtitleSettings) {
        state.applySubtitleAppearanceDirect(state.liveSubtitleSettings)
    }

    LaunchedEffect(state.overrideAssSsaAutoResetEvent) {
        if (state.overrideAssSsaAutoResetEvent == 0L) return@LaunchedEffect
        if (state.liveSubtitleSettings.overrideAssSsaSubtitles) {
            val updated = state.liveSubtitleSettings.copy(overrideAssSsaSubtitles = false)
            state.liveSubtitleSettings = updated
            state.saveSubtitleSettingsDebounced(updated)
            state.onPlayerSettingsChange(updated)
        }
    }

    LaunchedEffect(
        uiState.playerSettings.autoLoadExternalSubtitles,
        uiState.playerSettings.overrideAssSsaSubtitles,
        uiState.playerSettings.scaleSubtitlesByWindow,
        uiState.playerSettings.subtitleFontDirectoryUri,
        uiState.playerSettings.selectedSubtitleFont,
        uiState.playerSettings.subtitleFontsReloadNonce,
        uiState.playerSettings.showVideoEmbeddedSubtitleFonts
    ) {
        val selectedFamily = uiState.playerSettings.selectedSubtitleFont
            .takeIf { it.isNotBlank() }
            ?.let { name ->
                val installed = SubtitleFontManager.getInstalledFonts(
                    context,
                    includeVideoExtracted = uiState.playerSettings.showVideoEmbeddedSubtitleFonts
                )
                val matchedFile = installed.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?: installed.firstOrNull { it.nameWithoutExtension.equals(name, ignoreCase = true) }
                    ?: installed.firstOrNull { SubtitleFontManager.getOriginalFontName(it).equals(name, ignoreCase = true) }
                matchedFile?.let { file -> SubtitleFontManager.getRenderFontName(file) } ?: name
            }
        controller.applySubtitleSettings(
            autoLoadExternal = uiState.playerSettings.autoLoadExternalSubtitles,
            overrideAssSsa = uiState.playerSettings.overrideAssSsaSubtitles,
            scaleWithWindow = uiState.playerSettings.scaleSubtitlesByWindow,
            fontDirectory = SubtitleFontManager.getSubFontsDir(context).absolutePath,
            fontFamily = selectedFamily
        )
    }

    LaunchedEffect(uiState.playerSettings.preciseSeeking) {
        controller.setPreciseSeekingEnabled(uiState.playerSettings.preciseSeeking)
    }

    // Sync PipModeState for picture-in-picture actions and Auto-PiP background triggers
    DisposableEffect(Unit) {
        PipModeState.isPlayerActive = true
        PipModeState.onPlayPauseToggle = {
            controller.togglePlayPause()
        }
        onDispose {
            if (ActivePlayerSession.currentId == myPlayerSessionId) {
                PipModeState.isPlayerActive = false
                PipModeState.isCurrentlyPlaying = false
                PipModeState.autoPipEnabled = false
                PipModeState.onPlayPauseToggle = null
                PipModeState.requestPipUpdate?.invoke(false, false)
            }
        }
    }

    LaunchedEffect(state.isPlaying, uiState.playerSettings.autoPictureInPicture) {
        PipModeState.isCurrentlyPlaying = state.isPlaying
        PipModeState.autoPipEnabled = uiState.playerSettings.autoPictureInPicture
        PipModeState.requestPipUpdate?.invoke(state.isPlaying, uiState.playerSettings.autoPictureInPicture)
    }

    LaunchedEffect(state.realSubtitleTracks, state.realSecondarySubtitleTrackId) {
        val tracks = state.realSubtitleTracks
        if (tracks.isEmpty()) return@LaunchedEffect
        val pendingRestore = state.pendingSavedSubtitleRestore
        if (pendingRestore != null && state.pendingSavedSubtitleRestoreKey == state.lastLoadedVideoKey) {
            state.applySavedSubtitleSelection(pendingRestore, state.lastLoadedVideoKey)
        }
        val baseDefaults = PlayerSettings.load(context)
        val active = tracks.firstOrNull { it.isSelected }
        if (active != null && active.id > 0) {
            val changed = state.selectedSubtitleTrackId != active.id
            state.selectedSubtitleTrackId = active.id
            state.lastTouchedSubtitleTrackId = active.id
            state.isSubtitleVisible = true
            if (changed) {
                val loaded = if (com.example.player.isNormalSubtitleTrack(active, controller)) {
                    baseDefaults
                } else {
                    val trackStyle = com.example.player.TrackSubtitleStyleMemory.load(
                        context = context,
                        videoPath = state.currentVideo?.path,
                        videoId = state.currentVideo?.id ?: 0L,
                        track = active,
                        baseDefaults = baseDefaults
                    )
                    if (com.example.player.isNativeAssSubtitleTrack(active) && trackStyle.overrideAssSsaSubtitles) {
                        com.example.player.mergeNormalSubtitleStyleFields(trackStyle, baseDefaults)
                    } else {
                        trackStyle
                    }
                }
                state.liveSubtitleSettings = loaded
                state.subtitleScale = loaded.subtitleScale
                state.subtitlePosition = loaded.subtitlePosition
            }
            val savedSubDelay = com.example.player.TrackDelayMemory.getSubtitleDelay(
                context = context,
                videoPath = state.currentVideo?.path,
                videoId = state.currentVideo?.id ?: 0L,
                track = active
            )
            val resolvedSubDelay = savedSubDelay ?: baseDefaults.defaultSubtitleDelayMs
            if (state.subtitleOffsetMs != resolvedSubDelay || controller.userSubtitleDelayMs != resolvedSubDelay) {
                state.subtitleOffsetMs = resolvedSubDelay
                controller.setSubtitleDelay(resolvedSubDelay)
            }
        } else if (state.selectedSubtitleTrackId > 0 &&
            state.pendingSavedSubtitleRestore == null &&
            tracks.none { it.id == state.selectedSubtitleTrackId }
        ) {
            state.selectedSubtitleTrackId = 0
        }
        val secId = state.realSecondarySubtitleTrackId
        if (secId > 0) {
            val secTrack = tracks.firstOrNull { it.id == secId }
            if (secTrack != null) {
                controller.applySecondarySubtitleAppearance(
                    context = context,
                    videoPath = state.currentVideo?.path,
                    videoId = state.currentVideo?.id ?: 0L,
                    secondaryTrack = secTrack,
                    baseDefaults = baseDefaults
                )
            }
        }
    }

    LaunchedEffect(
        state.realSubtitleTracks,
        uiState.playerSettings.preferredSubtitleLanguages,
        uiState.playerSettings.applySubtitleLanguageToSelectedContentOnly,
        uiState.playerSettings.selectedSubtitleFolders,
        uiState.playerSettings.selectedSubtitleVideos,
        uiState.playerSettings.subtitleSignsAndSongs,
        state.currentVideo
    ) {
        if (state.pendingSavedSubtitleRestore != null || controller.holdSubtitleAutoSelect) return@LaunchedEffect
        if (SubtitleSessionMemory.preferredTrackNumber != null) return@LaunchedEffect
        val videoForSelection = state.currentVideo
        if (videoForSelection != null && CustomSubtitlePersistenceManager.getSubtitleSelection(
                context = context,
                path = videoForSelection.path,
                videoId = videoForSelection.id,
                uriString = videoForSelection.uri.toString(),
                title = videoForSelection.displayName
            ) != null
        ) return@LaunchedEffect
        val currentPath = state.currentVideo?.path.orEmpty()
        val appliesToCurrent = !uiState.playerSettings.applySubtitleLanguageToSelectedContentOnly ||
            uiState.playerSettings.selectedSubtitleVideos.any { it.equals(currentPath, ignoreCase = true) } ||
            uiState.playerSettings.selectedSubtitleFolders.any { folder -> currentPath.equals(folder, ignoreCase = true) || currentPath.startsWith(folder.trimEnd(File.separatorChar) + File.separator) }
        val preferred = uiState.playerSettings.preferredSubtitleLanguages
            .split(',', ';')
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
        val realSubtitleTracks = state.realSubtitleTracks
        if (realSubtitleTracks.isEmpty()) return@LaunchedEffect

        val mediaSubtitleLanguage = if (state.pluginSession != null && com.example.util.NetworkSettings.mediaAutoSubtitle(context)) {
            com.example.util.NetworkSettings.mediaLanguage(context)
        } else ""
        val mediaSubtitle = if (mediaSubtitleLanguage.isNotBlank()) {
            realSubtitleTracks
                .filter { AudioLanguageMatcher.doesTrackMatchLanguage(it, mediaSubtitleLanguage) }
                .maxByOrNull { (if (it.isDefault) 20 else 0) + (if (it.isForced) -15 else 0) + (if (it.isHearingImpaired) -10 else 0) }
        } else null

        val best = mediaSubtitle ?: if (preferred.isNotEmpty() && appliesToCurrent) {
            realSubtitleTracks.maxByOrNull { track ->
                var score = 0
                if (track.isDefault) score += 20
                if (track.isForced) score += if (uiState.playerSettings.subtitleSignsAndSongs) 35 else 10
                if (uiState.playerSettings.subtitleSignsAndSongs && Regex("(?i)signs|songs|forced|narrative").containsMatchIn(track.title)) score += 40
                val lang = track.language.lowercase()
                if (preferred.any { pref -> lang == pref }) score += 30
                else if (preferred.any { pref -> lang.startsWith("$pref-") || lang.startsWith(pref) }) score += 20
                score
            }?.takeIf { track ->
                preferred.any { pref ->
                    val lang = track.language.lowercase()
                    lang == pref || lang.startsWith("$pref-") || lang.startsWith(pref)
                }
            }
        } else {
            resolveContainerSubtitleFallback(realSubtitleTracks)
        }

        if (best != null && best.id != state.selectedSubtitleTrackId) {
            state.selectSubtitleTracks(
                best.id,
                controller.secondarySubtitleTrackId.value,
                notify = false,
                persist = false
            )
        }
    }

    LaunchedEffect(
        state.realAudioTracks,
        uiState.preferredAudioLanguages,
        uiState.applyAudioLanguageToSelectedContentOnly,
        uiState.selectedAudioFolders,
        uiState.selectedAudioVideos,
        uiState.rememberSelectedAudioTrack,
        state.currentVideo
    ) {
        val realAudioTracks = state.realAudioTracks
        if (realAudioTracks.isNotEmpty() && !state.hasManualAudioTrackSelection) {
            val rememberedVideo = state.currentVideo
            val rememberedTrack = if (uiState.rememberSelectedAudioTrack && rememberedVideo != null) {
                VideoAudioSelectionMemory.get(
                    context = context,
                    path = rememberedVideo.path,
                    videoId = rememberedVideo.id,
                    uriString = rememberedVideo.uri.toString(),
                    title = rememberedVideo.displayName
                )?.let { VideoAudioSelectionMemory.resolve(it, realAudioTracks) }
            } else null
            if (rememberedTrack != null) {
                if (!rememberedTrack.isSelected || rememberedTrack.id != state.selectedAudioTrackId) {
                    state.selectedAudioTrackId = rememberedTrack.id
                    controller.setAudioTrack(rememberedTrack.id, userInitiated = false)
                }
                return@LaunchedEffect
            }
            val sessionTrack = VideoAudioSelectionMemory.findForFolder(context, rememberedVideo?.path, realAudioTracks)
            if (sessionTrack != null) {
                if (!sessionTrack.isSelected || sessionTrack.id != state.selectedAudioTrackId) {
                    state.selectedAudioTrackId = sessionTrack.id
                    controller.setAudioTrack(sessionTrack.id, userInitiated = false)
                }
                return@LaunchedEffect
            }
            val audioPath = state.currentVideo?.path.orEmpty()
            val audioPreferenceApplies = !uiState.applyAudioLanguageToSelectedContentOnly ||
                uiState.selectedAudioVideos.any { it.equals(audioPath, ignoreCase = true) } ||
                uiState.selectedAudioFolders.any { folder ->
                    audioPath.equals(folder, ignoreCase = true) ||
                        audioPath.startsWith(folder.trimEnd(File.separatorChar) + File.separator)
                }
            val mediaLanguage = if (state.pluginSession != null) com.example.util.NetworkSettings.mediaLanguage(context) else ""
            val mediaAudioTrack = if (mediaLanguage.isNotBlank()) {
                realAudioTracks.firstOrNull { AudioLanguageMatcher.doesTrackMatchLanguage(it, mediaLanguage) }
            } else null
            val bestTrack = if (mediaAudioTrack != null) {
                mediaAudioTrack
            } else if (uiState.preferredAudioLanguages.isNotBlank() && audioPreferenceApplies) {
                AudioLanguageMatcher.findBestAudioTrack(
                    tracks = realAudioTracks,
                    videoPath = audioPath,
                    preferredLanguages = uiState.preferredAudioLanguages,
                    applyToSelectedContentOnly = false,
                    selectedFolders = emptySet(),
                    selectedVideos = emptySet(),
                    rememberSelectedTrack = uiState.rememberSelectedAudioTrack
                )
            } else {
                resolveContainerAudioFallback(realAudioTracks)
            }
            if (bestTrack != null && (bestTrack.id != state.selectedAudioTrackId || !bestTrack.isSelected)) {
                state.selectedAudioTrackId = bestTrack.id
                controller.setAudioTrack(bestTrack.id, userInitiated = false)
            }
        }
    }

    LaunchedEffect(state.waitForPortraitBeforeBack, state.configuration.orientation) {
        if (state.waitForPortraitBeforeBack && state.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            if (state.exitUpsideDown) {
                var frames = 0
                while (frames < 30 && state.readDisplayRotationForExit() != Surface.ROTATION_0) {
                    androidx.compose.runtime.withFrameNanos { }
                    frames++
                }
                state.exitWindowReady = true
            }
            if (state.exitFromLandscape) androidx.compose.runtime.withFrameNanos { }
            state.waitForPortraitBeforeBack = false
            if (state.exitFromLandscape) activity?.window?.let { window ->
                val params = window.attributes
                params.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_ROTATE
                window.attributes = params
            }
            val parkVideo = state.currentVideo
            val parkView = state.miniViewHolder[0]
            var parkSession: VideoMiniSession? = null
            if (state.miniParkRequested && parkVideo != null && parkView != null && controller.isAlive) {
                state.miniParked = true
                parkSession = VideoMiniSession(controller, parkView, parkVideo, state.currentPlaylist, state.lastLoadedVideoKey)
            }
            state.onBack()
            if (parkSession != null) {
                val slideMs = (420f / uiState.animationSpeed.coerceAtLeast(0.25f)).toLong().coerceIn(0L, 1400L)
                VideoMiniPlayerManager.parkAfterExit(context, parkSession, slideMs + 40L)
            }
        }
    }

    BackHandler {
        state.exitPlayerNow(toMini = true)
    }

    val lifecycleOwner = state.lifecycleOwner
    LaunchedEffect(Unit) {
        com.example.util.SleepTimerManager.expired.collect {
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                state.showNotification("Sleep timer ended")
                state.exitPlayerNow()
            } else {
                controller.pause()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    controller.onStart()
                }
                Lifecycle.Event.ON_RESUME -> {
                    controller.onResume()
                    val resumedVideo = state.latestCurrentVideo
                    if (resumedVideo != null) {
                        coroutineScope.launch(Dispatchers.IO) {
                            try {
                                val attached = CustomSubtitlePersistenceManager.getAttachedSubtitles(
                                    context = context,
                                    path = resumedVideo.path,
                                    videoId = resumedVideo.id,
                                    uriString = resumedVideo.uri.toString(),
                                    title = resumedVideo.displayName
                                )
                                val changedRecords = mutableListOf<AttachedSubtitleRecord>()
                                for (record in attached) {
                                    if (CustomSubtitlePersistenceManager.syncAttachedFromSource(context, record)) {
                                        changedRecords += record
                                    }
                                }
                                if (changedRecords.isNotEmpty() && state.latestCurrentVideo?.id == resumedVideo.id) {
                                    for (record in changedRecords) {
                                        try {
                                            controller.reloadExternalSubtitleSource(
                                                filePath = record.filePath,
                                                originalName = record.originalName,
                                                context = context
                                            )
                                        } catch (_: Throwable) {}
                                    }
                                }
                            } catch (_: Throwable) {}
                        }
                    }
                    if (uiState.playerSettings.autoplayAfterUnlock && !state.latestIsPlaying) {
                        controller.play()
                        state.isPlaying = true
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    state.persistPlaybackPosition()
                    val pausedAct = activity
                    val stillVisible = pausedAct != null && (pausedAct.isInPictureInPictureMode || pausedAct.isInMultiWindowMode)
                    if (!stillVisible) controller.onPause()
                }
                Lifecycle.Event.ON_STOP -> {
                    state.persistPlaybackPosition()
                    val act = activity
                    if (act != null && uiState.playerSettings.autoPictureInPicture && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !act.isFinishing) {
                        try {
                            act.enterPictureInPictureMode(
                                PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                            )
                        } catch (_: Throwable) {}
                    }
                    controller.onStop()
                }
                Lifecycle.Event.ON_DESTROY -> {
                    state.persistPlaybackPosition()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Background thumbnail warming must not compete with the video that is opening / playing.
    DisposableEffect(Unit) {
        com.example.ui.components.ThumbnailPrefetcher.setPaused(true)
        onDispose { com.example.ui.components.ThumbnailPrefetcher.setPaused(false) }
    }

    DisposableEffect(activity, state.isPlaying) {
        val win = activity?.window
        if (state.isPlaying) {
            win?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(state.brightness, uiState.playerSettings.rememberBrightness) {
        if (uiState.playerSettings.rememberBrightness) {
            try {
                context.getSharedPreferences("viaura_display", Context.MODE_PRIVATE)
                    .edit()
                    .putFloat("remembered_brightness", state.brightness)
                    .apply()
            } catch (_: Throwable) {}
        }
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        lp.screenBrightness = state.brightness.coerceIn(0.01f, 1.0f)
        window.attributes = lp
    }

    val channelBarsOn = state.channelEligible && !state.isLandscape

    DisposableEffect(activity) {
        val window = activity?.window
        val oldBackground = window?.decorView?.background
        val oldCutoutMode = if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) window.attributes.layoutInDisplayCutoutMode else 0
        window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
        onDispose {
            if (window != null && ActivePlayerSession.currentId == myPlayerSessionId) {
                if (oldBackground != null) window.setBackgroundDrawable(oldBackground)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val lp = window.attributes
                    lp.layoutInDisplayCutoutMode = oldCutoutMode
                    window.attributes = lp
                }
            }
        }
    }

    DisposableEffect(
        activity,
        uiState.playerSettings.showStatusBar,
        uiState.playerSettings.showNavigationBar,
        uiState.playerSettings.safeAreaWindow,
        channelBarsOn,
        state.isLandscape
    ) {
        val window = activity?.window
        val applyBars = {
            if (window != null && ActivePlayerSession.currentId == myPlayerSessionId) {
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                val allTypes = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
                var showTypes = 0
                if (uiState.playerSettings.showStatusBar) showTypes = showTypes or WindowInsetsCompat.Type.statusBars()
                if (uiState.playerSettings.showNavigationBar) showTypes = showTypes or WindowInsetsCompat.Type.navigationBars()
                if (channelBarsOn) showTypes = allTypes
                if (showTypes != 0) insetsController.show(showTypes) else insetsController.hide(allTypes)
                val landscapeBarsHidden = state.isLandscape && !uiState.playerSettings.showStatusBar && !uiState.playerSettings.showNavigationBar
                // Android 15+ always drew edge-to-edge while targetSdk was 36; targetSdk 28 lost that, so keep it here.
                val edgeToEdge = channelBarsOn || landscapeBarsHidden || Build.VERSION.SDK_INT >= 35
                WindowCompat.setDecorFitsSystemWindows(window, if (edgeToEdge) false else uiState.playerSettings.safeAreaWindow)
            }
        }
        applyBars()
        // A launch from a widget / shortcut hides the bars before the window has focus and the system
        // shows them again afterwards, so apply once more whenever focus arrives.
        val focusListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus -> if (hasFocus) applyBars() }
        val decor = window?.decorView
        decor?.viewTreeObserver?.addOnWindowFocusChangeListener(focusListener)
        decor?.post { applyBars() }
        onDispose { decor?.viewTreeObserver?.removeOnWindowFocusChangeListener(focusListener) }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (uiState.playerSettings.rememberBrightness) {
                try {
                    context.getSharedPreferences("viaura_display", Context.MODE_PRIVATE)
                        .edit()
                        .putFloat("remembered_brightness", state.brightness)
                        .apply()
                } catch (_: Throwable) {}
            }
            if (ActivePlayerSession.currentId == myPlayerSessionId) {
                val win = activity?.window
                if (win != null) {
                    val insetsController = WindowCompat.getInsetsController(win, win.decorView)
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                    // the rest of the app always draws behind the status / navigation bars
                    WindowCompat.setDecorFitsSystemWindows(win, false)
                    val lp = win.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    win.attributes = lp
                }
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            state.persistPlaybackPosition()
            controller.resetFrameRateHint()
            if (!state.miniParked) controller.release()
        }
    }

    // ---- Cast (DLNA & Chromecast): the TV follows play / pause / seek of this player; the phone keeps a muted copy as the clock ----
    DisposableEffect(controller) {
        DlnaCast.onEnded = { controller.setCastMirrorMuted(false) }
        GoogleCastClient.onEnded = { controller.setCastMirrorMuted(false) }
        DlnaCast.onRemotePlayState = { playing ->
            if (playing != controller.isPlaying.value) {
                DlnaCast.suppressEcho = true
                try { if (playing) controller.play() else controller.pause() } finally { DlnaCast.suppressEcho = false }
            }
        }
        GoogleCastClient.onRemotePlayState = { playing ->
            if (playing != controller.isPlaying.value) {
                GoogleCastClient.suppressEcho = true
                try { if (playing) controller.play() else controller.pause() } finally { GoogleCastClient.suppressEcho = false }
            }
        }
        onDispose {
            DlnaCast.onRemotePlayState = null
            DlnaCast.onEnded = null
            GoogleCastClient.onRemotePlayState = null
            GoogleCastClient.onEnded = null
            if (DlnaCast.active != null) DlnaCast.stop()
            if (GoogleCastClient.active != null) GoogleCastClient.stop()
        }
    }
    val castMediaPath = state.currentVideo?.let { v -> v.path.ifBlank { v.uri.toString() } }
    LaunchedEffect(castMediaPath) {
        if (DlnaCast.active != null) DlnaCast.stop()
        if (GoogleCastClient.active != null) GoogleCastClient.stop()
    }
}
