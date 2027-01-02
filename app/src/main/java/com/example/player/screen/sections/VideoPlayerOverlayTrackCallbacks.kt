package com.example.ui.screens

import android.app.PictureInPictureParams
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Build
import android.util.Rational
import com.example.MainActivity
import com.example.player.Anime4kMode
import com.example.player.EqualizerPreset
import com.example.player.ManualVideoAdjustments
import com.example.player.TrackAudioConfig
import com.example.player.VideoFilterPreset
import com.example.ui.components.PlayerQualityOption
import com.example.ui.components.PlayerServerOption
import com.example.ui.components.PluginStreamPanelData
import com.example.ui.state.PlayerSettings
import com.example.util.CustomSubtitlePersistenceManager
import com.example.util.OnlineVideoService
import com.example.util.SubtitleSessionMemory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Action helpers and stream-quality panel builders for VideoPlayerOverlayHost:
 * audio EQ, track audio processing, subtitle clipboard paste/toggle/removal, screenshot capture,
 * PiP/orientation toggling, and playlist reorder.
 * Feature: Video Player Overlay Callbacks. Entry point: VideoPlayerOverlayHost (player/screen/sections/VideoPlayerOverlayHost.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal fun VideoPlayerScreenState.handleSelectVideoFilterPreset(preset: VideoFilterPreset) {
    videoFilterPreset = preset
    coroutineScope.launch {
        val current = PlayerSettings.load(context)
        val updated = current.copy(videoFilterPreset = preset.id)
        PlayerSettings.save(context, updated)
        onPlayerSettingsChange(updated)
    }
    showNotification("Filter: ${preset.displayName}")
}

internal fun VideoPlayerScreenState.handleManualVideoAdjustmentsChange(manual: ManualVideoAdjustments) {
    val prevAnime4k = manualVideoAdjustments.anime4k
    manualVideoAdjustments = manual
    if (manual.anime4k != prevAnime4k) {
        val mode = Anime4kMode.fromId(manual.anime4k)
        showNotification("Anime4K: ${mode.label}")
    }
    coroutineScope.launch {
        val current = PlayerSettings.load(context)
        val updated = current.copy(
            videoBrightness = manual.brightness,
            videoContrast = manual.contrast,
            videoSaturation = manual.saturation,
            videoVibrance = manual.vibrance,
            videoGamma = manual.gamma,
            videoShadows = manual.shadows,
            videoSharpness = manual.sharpness,
            videoDenoise = manual.denoise,
            videoHue = manual.hue,
            videoTemperature = manual.temperature,
            videoTint = manual.tint,
            videoDeband = manual.deband,
            videoAnime4k = manual.anime4k
        )
        PlayerSettings.save(context, updated)
        onPlayerSettingsChange(updated)
    }
}

internal fun VideoPlayerScreenState.persistTrackAudioConfig(
    trackId: Int,
    update: (TrackAudioConfig) -> TrackAudioConfig,
    applyController: (TrackAudioConfig) -> Unit,
    notification: String
) {
    val old = trackAudioConfigs[trackId] ?: TrackAudioConfig()
    val updated = update(old)
    val newMap = trackAudioConfigs + (trackId to updated)
    trackAudioConfigs = newMap
    if (trackId == selectedAudioTrackId) {
        applyController(updated)
    }
    coroutineScope.launch {
        val current = PlayerSettings.load(context)
        PlayerSettings.save(
            context,
            current.copy(trackAudioConfigsJson = PlayerSettings.encodeTrackAudioConfigs(newMap))
        )
    }
    showNotification(notification)
}

internal fun VideoPlayerScreenState.handleRemoveSubtitleTrack(trackId: Int) {
    val trackToRemove = realSubtitleTracks.firstOrNull { it.id == trackId }
    val wasGenerated = generationStatusByTrackId.containsKey(trackId)
    if (generationStatusByTrackId[trackId] is com.example.subtitles.generate.TrackGenerationStatus.Generating) {
        currentVideo?.let {
            com.example.subtitles.generate.SubtitleBackgroundTasks.cancel(
                com.example.subtitles.generate.SubtitleBackgroundTasks.generationId(subtitleTaskVideoKey(it))
            )
        }
    }
    // A removed translation (or one still running from this track) must not come back.
    val video = currentVideo
    if (video != null && trackToRemove != null) {
        val key = subtitleTaskVideoKey(video)
        com.example.subtitles.generate.TranslatedSubtitleStore.remove(context, key, trackToRemove.title)
        com.example.subtitles.generate.SubtitleBackgroundTasks.cancel(
            com.example.subtitles.generate.SubtitleBackgroundTasks.translationId(key, trackToRemove.title)
        )
        com.example.subtitles.generate.SubtitleBackgroundTasks.cancelTranslationByResultTitle(key, trackToRemove.title)
    }
    controller.removeSubtitleTrack(trackId)
    translationStatusByTrackId = translationStatusByTrackId - trackId
    generationStatusByTrackId = generationStatusByTrackId - trackId
    if (wasGenerated) {
        com.example.subtitles.generate.GeneratedSubtitleStore.removeByPathOrName(
            context = context,
            filePath = null,
            originalName = trackToRemove?.originalFilename?.ifBlank { trackToRemove.title },
            deleteFile = true
        )
    }
    if (trackToRemove != null) {
        CustomSubtitlePersistenceManager.removeAttachedSubtitle(
            context = context,
            path = currentVideo?.path,
            videoId = currentVideo?.id ?: 0L,
            uriString = currentVideo?.uri?.toString(),
            title = currentVideo?.displayName,
            trackId = trackId,
            originalName = trackToRemove.originalFilename.ifBlank { trackToRemove.title }
        )
    }
    saveSubtitleSelection(
        primaryId = if (selectedSubtitleTrackId != trackId) selectedSubtitleTrackId else 0,
        secondaryId = if (controller.secondarySubtitleTrackId.value != trackId) controller.secondarySubtitleTrackId.value else 0
    )
    showNotification("Removed Subtitle Track")
}

internal fun VideoPlayerScreenState.handleToggleSubtitleVisibility() {
    val nextVis = !isSubtitleVisible
    isSubtitleVisible = nextVis
    controller.setSubtitleVisibility(nextVis)
    SubtitleSessionMemory.setSubtitlesEnabled(nextVis)
    if (!nextVis) {
        controller.selectSubtitleTracksAtomic(0, 0)
        selectedSubtitleTrackId = 0
        controller.preferredSubtitleTrackNumber = 0
        saveSubtitleSelection(primaryId = 0, secondaryId = 0)
        showNotification("Subtitles Off")
    } else {
        val activeTrack = (if (lastTouchedSubtitleTrackId > 0) lastTouchedSubtitleTrackId else null)
            ?: realSubtitleTracks.firstOrNull { it.isSelected }?.id
            ?: realSubtitleTracks.firstOrNull()?.id
            ?: 0
        if (activeTrack > 0) {
            selectSubtitleTracks(activeTrack, 0)
        } else {
            showNotification("No subtitle selected")
        }
    }
}

internal fun VideoPlayerScreenState.handleSelectEqualizerPreset(preset: EqualizerPreset) {
    val pEq60 = preset.gains[0]
    val pEq230 = preset.gains[1]
    val pEq910 = preset.gains[2]
    val pEq3600 = preset.gains[3]
    val pEq14000 = preset.gains[4]
    equalizerPreset = preset.id
    eq60Hz = pEq60
    eq230Hz = pEq230
    eq910Hz = pEq910
    eq3600Hz = pEq3600
    eq14000Hz = pEq14000
    controller.setEqualizer(
        enabled = equalizerEnabled,
        eq60Hz = pEq60,
        eq230Hz = pEq230,
        eq910Hz = pEq910,
        eq3600Hz = pEq3600,
        eq14000Hz = pEq14000,
        volumeBoostDb = volumeBoostDb,
        immediate = true
    )
    saveEqualizerSettingsDebounced {
        it.copy(
            equalizerPreset = preset.id,
            equalizer60Hz = pEq60,
            equalizer230Hz = pEq230,
            equalizer910Hz = pEq910,
            equalizer3600Hz = pEq3600,
            equalizer14000Hz = pEq14000
        )
    }
}

internal fun VideoPlayerScreenState.handleResetEqualizer() {
    val flat = EqualizerPreset.FLAT
    val fEq60 = flat.gains[0]
    val fEq230 = flat.gains[1]
    val fEq910 = flat.gains[2]
    val fEq3600 = flat.gains[3]
    val fEq14000 = flat.gains[4]
    equalizerPreset = flat.id
    eq60Hz = fEq60
    eq230Hz = fEq230
    eq910Hz = fEq910
    eq3600Hz = fEq3600
    eq14000Hz = fEq14000
    volumeBoostDb = 0f
    controller.setEqualizer(
        enabled = equalizerEnabled,
        eq60Hz = fEq60,
        eq230Hz = fEq230,
        eq910Hz = fEq910,
        eq3600Hz = fEq3600,
        eq14000Hz = fEq14000,
        volumeBoostDb = 0f,
        immediate = true
    )
    saveEqualizerSettingsDebounced {
        it.copy(
            equalizerPreset = flat.id,
            equalizer60Hz = fEq60,
            equalizer230Hz = fEq230,
            equalizer910Hz = fEq910,
            equalizer3600Hz = fEq3600,
            equalizer14000Hz = fEq14000,
            equalizerVolumeBoostDb = 0f
        )
    }
}

internal fun VideoPlayerScreenState.buildPluginStreamPanelData(): PluginStreamPanelData? {
    val session = pluginSession ?: return null
    val sameServerList = sameServerQualities()
    return PluginStreamPanelData(
        servers = session.servers.mapIndexed { i, st ->
            val kind = when {
                st.type == "m3u8" || st.type == "hls" || st.link.substringBefore('?').lowercase().endsWith(".m3u8") -> "HLS"
                st.type == "mpd" || st.type == "dash" -> "DASH"
                st.type.isNotBlank() -> st.type.uppercase()
                else -> ""
            }
            PlayerServerOption(
                key = i.toString(),
                title = st.server.ifBlank { "Server ${i + 1}" },
                info = listOf(kind, st.quality.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
            )
        },
        selectedServerKey = pluginServerIndex.toString(),
        qualities = if (hlsVariants.isNotEmpty()) {
            listOf(PlayerQualityOption("auto", "Auto", "Adaptive bitrate", null)) +
                hlsVariants.map { PlayerQualityOption(hlsKey(it), it.label, it.info, it.badge) }
        } else if (sameServerList.isNotEmpty()) {
            sameServerList.map { (i, st) ->
                PlayerQualityOption("srv:$i", st.quality.orEmpty(), st.type.uppercase(), null)
            }
        } else {
            session.choices.map { PlayerQualityOption(it.quality, it.quality, "", null) }
        },
        selectedQualityKey = if (hlsVariants.isNotEmpty()) hlsSelectedKey
        else if (sameServerList.isNotEmpty()) "srv:$pluginServerIndex"
        else pluginQuality
    )
}

internal fun VideoPlayerScreenState.buildAvailableVideoQualities(): List<String> {
    val session = pluginSession
    return if (session != null) {
        val sameServerList = sameServerQualities()
        if (hlsVariants.isEmpty() && sameServerList.isNotEmpty()) sameServerList.map { it.second.quality.orEmpty() }
        else session.choices.map { it.quality }
    } else {
        onlinePlayback?.qualities?.map { it.label }?.let { listOf(OnlineVideoService.AUTO_QUALITY) + it } ?: emptyList()
    }
}

internal fun VideoPlayerScreenState.buildSelectedVideoQuality(): String? {
    val session = pluginSession
    return if (session != null) {
        val sameServerList = sameServerQualities()
        if (hlsVariants.isNotEmpty()) {
            val cur = hlsVariants.firstOrNull { it.bandwidth == hlsCurrentBandwidth }?.label
            if (hlsSelectedKey == "auto") "Auto (${cur ?: "…"})" else cur ?: hlsVariants.firstOrNull { hlsKey(it) == hlsSelectedKey }?.label
        } else if (sameServerList.isNotEmpty()) session.servers.getOrNull(pluginServerIndex)?.quality
        else pluginQuality
    } else if (onlineAutoMode) "${OnlineVideoService.AUTO_QUALITY} (${selectedOnlineQuality ?: "…"})" else selectedOnlineQuality
}

internal fun VideoPlayerScreenState.handleSelectVideoQuality(label: String) {
    val session = pluginSession
    val sameServerList = sameServerQualities()
    if (session != null && label.startsWith("srv:")) label.removePrefix("srv:").toIntOrNull()?.let { switchPluginServer(it) }
    else if (session != null && hlsVariants.isEmpty() && sameServerList.any { it.second.quality == label }) {
        sameServerList.firstOrNull { it.second.quality == label }?.let { switchPluginServer(it.first) }
    } else if (session != null && (label == "auto" || label.startsWith("hls:"))) switchHlsQuality(label)
    else if (session != null) switchPluginQuality(label)
    else switchOnlineQuality(label)
}

internal fun VideoPlayerScreenState.handlePasteSubtitleFromClipboard() {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clipData = clipboard?.primaryClip
    val pastedText = if (clipData != null && clipData.itemCount > 0) {
        clipData.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
    } else null

    if (pastedText.isNullOrBlank()) {
        showNotification("Clipboard is empty or contains no subtitle text")
    } else {
        val previousPrimaryId = realSubtitleTracks.firstOrNull { it.isSelected }?.id ?: selectedSubtitleTrackId
        coroutineScope.launch {
            try {
                val detectedFormat = SubtitleEngine.detectFormat(pastedText)
                val extension = detectedFormat.extension
                val usedPasteNames = controller.subtitleTracks.value
                    .filter { it.isExternal }
                    .map { (it.originalFilename.ifBlank { it.title }).substringBeforeLast('.').lowercase() }
                    .toSet()
                var pasteIndex = 1
                var trackName = "PASTED-SUB"
                while (trackName.lowercase() in usedPasteNames) {
                    pasteIndex++
                    trackName = "PASTED-SUB-$pasteIndex"
                }
                val originalName = "$trackName.$extension"
                val targetId = withContext(Dispatchers.IO) {
                    val persistentFile = CustomSubtitlePersistenceManager.persistSubtitleFromText(
                        context = context,
                        content = pastedText,
                        trackName = trackName,
                        extension = extension
                    )
                    val attachedPath = attachUploadedSubtitle(
                        filePath = persistentFile.absolutePath,
                        originalName = originalName
                    ) ?: persistentFile.absolutePath
                    val addedSubId = controller.addExternalSubtitle(
                        filePath = attachedPath,
                        context = context,
                        originalName = originalName,
                        select = true
                    )
                    addedSubId?.takeIf { it > 0 } ?: controller.subtitleTracks.value.lastOrNull()?.id ?: 0
                }
                if (targetId > 0) {
                    promoteNewSubtitleToPrimary(targetId, previousPrimaryId)
                }
                showNotification("Added & Applied: $originalName")
            } catch (e: Exception) {
                e.printStackTrace()
                showNotification("Error pasting subtitle: ${e.message}")
            }
        }
    }
}

internal fun VideoPlayerScreenState.handleImportSubtitleFile(selectedFile: java.io.File) {
    coroutineScope.launch {
        try {
            if (importSubtitleFileSafely(selectedFile)) {
                showNotification("Loaded Subtitle: ${selectedFile.name}")
            } else {
                showNotification("Failed to load subtitle file")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            t.printStackTrace()
            showNotification("Error: ${t.message}")
        }
    }
}

internal fun VideoPlayerScreenState.handleTakeScreenshot() {
    coroutineScope.launch {
        val vid = currentVideo
        val pos = currentPositionMs
        showNotification("Capturing clean video frame...")
        val result = if (uiState.playerSettings.subtitlesInScreenshots) {
            suspendCancellableCoroutine<Result<String>> { cont ->
                controller.captureCurrentFrame { bitmap ->
                    coroutineScope.launch(Dispatchers.IO) {
                        val save = if (bitmap != null) {
                            com.example.util.VideoScreenshotSaver.saveBitmapFrame(
                                context = context,
                                frameBitmap = bitmap,
                                settings = uiState.playerSettings,
                                title = vid?.displayName ?: "Screenshot",
                                positionMs = pos
                            )
                        } else Result.failure(Exception("Unable to capture the rendered video surface"))
                        if (cont.isActive) cont.resume(save) {}
                    }
                }
            }
        } else {
            com.example.util.VideoScreenshotSaver.captureAndSaveCleanVideoFrame(
                context = context, uri = vid?.uri, path = vid?.path, positionMs = pos, settings = uiState.playerSettings
            )
        }
        result.onSuccess { msg ->
            showNotification(msg)
        }.onFailure { err ->
            showNotification("Screenshot failed: ${err.localizedMessage ?: "Unknown error"}")
        }
    }
}

internal fun VideoPlayerScreenState.handleTogglePip() {
    val act = activity
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && act != null) {
        try {
            val params = if (act is MainActivity) {
                act.buildPipParams(isPlaying, uiState.playerSettings.autoPictureInPicture)
            } else {
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
            }
            if (params != null) {
                act.enterPictureInPictureMode(params)
            }
        } catch (_: Exception) {
            showNotification("PiP not supported on this device")
        }
    } else {
        showNotification("Picture-in-Picture requires Android 8.0+")
    }
}

internal fun VideoPlayerScreenState.handleToggleOrientation() {
    applySeamlessRotationAnimation(activity?.window)
    val current = activity?.requestedOrientation
    if (current == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE ||
        current == ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE ||
        current == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE ||
        isLandscape
    ) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    } else {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
}

internal fun applySeamlessRotationAnimation(window: android.view.Window?) {
    if (window == null) return
    val params = window.attributes
    val targetAnim = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_SEAMLESS
    } else {
        android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT
    }
    if (params.rotationAnimation != targetAnim) {
        params.rotationAnimation = targetAnim
        window.attributes = params
    }
}

internal fun VideoPlayerScreenState.handleSkipToPosition(targetMs: Long) {
    val isVideoFullyFinished = durationMs > 0 && targetMs >= (durationMs - 600L)
    if (isVideoFullyFinished) {
        if (currentVideoIndex + 1 < currentPlaylist.size) {
            showNotification("Skipped to next episode")
            playEpisodeAtIndex(currentVideoIndex + 1)
        } else if (uiState.playerSettings.repeatPlaylistAfterLast && currentPlaylist.size > 1) {
            showNotification("Restarting playlist")
            playEpisodeAtIndex(0)
        } else {
            persistPlaybackPosition(durationMs)
            exitPlayerNow()
        }
    } else {
        currentPositionMs = targetMs
        controller.seekTo(targetMs)
        persistPlaybackPosition(targetMs)
    }
}

internal fun VideoPlayerScreenState.handleReorderPlaylist(from: Int, to: Int) {
    val list = currentPlaylist.toMutableList()
    if (from in list.indices && to in list.indices) {
        val playingItem = currentPlaylist.getOrNull(currentVideoIndex)
        val moved = list.removeAt(from)
        list.add(to, moved)
        currentPlaylist = list
        val newIdx = if (playingItem != null) {
            list.indexOfFirst { it === playingItem }.takeIf { it >= 0 }
                ?: list.indexOfFirst { it.path == playingItem.path && it.id == playingItem.id }
        } else -1
        if (newIdx >= 0) {
            if (playingItem != null) reorderKeepKey = "${playingItem.id}|${playingItem.path}"
            currentVideoIndex = newIdx
        }
    }
}
