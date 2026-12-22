package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.example.player.ChapterSkipDetector
import com.example.player.ChapterSkipMarker
import com.example.player.OnlineSkipMarkerService
import com.example.player.SkipMarkerType
import com.example.ui.components.detectPassthroughCapabilities
import com.example.ui.state.HwAccelMode
import com.example.ui.state.PlayerSettings
import com.example.util.OnlineVideoService
import com.example.util.PlaybackHistoryManager
import com.example.util.network.NetworkMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Playback progression, episode loading, A-B repeat/end handling, skip markers,
 * stream error failover, HLS stepdown, network monitoring, decoder & video output effects
 * for VideoPlayerScreenState.
 * Feature: Video Player Playback Effects. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */
@Composable
internal fun VideoPlayerPlaybackEffects(state: VideoPlayerScreenState) {
    val context = state.context
    val uiState = state.uiState
    val controller = state.controller
    val coroutineScope = state.coroutineScope

    LaunchedEffect(state.controllerIsPlaying, state.controllerPlayWhenReady, state.isBuffering, state.controllerEof) {
        state.isPlaying = if (state.controllerEof) false
        else state.controllerIsPlaying || (state.isBuffering && state.controllerPlayWhenReady)
    }

    LaunchedEffect(state.controllerPos) {
        state.currentPositionMs = state.controllerPos
    }

    LaunchedEffect(state.controllerDur) {
        if (state.controllerDur > 0L) {
            state.durationMs = state.controllerDur
        }
    }

    // Real watched-threshold behavior: once playback crosses the configured percentage, persist
    // the video at its full duration so the library sees it as completed/watched.
    LaunchedEffect(state.currentPositionMs, state.durationMs, state.currentVideo, uiState.watchedThresholdPercent) {
        val vid = state.currentVideo ?: return@LaunchedEffect
        val dur = state.durationMs
        if (state.watchedThresholdReached || dur <= 0L) return@LaunchedEffect
        val threshold = (dur * uiState.watchedThresholdPercent.coerceIn(50, 100)) / 100L
        if (state.currentPositionMs >= threshold) {
            state.watchedThresholdReached = true
            PlaybackHistoryManager.savePosition(
                context = context,
                videoId = vid.id,
                path = vid.path,
                positionMs = dur,
                durationMs = dur,
                uriString = vid.uri.toString(),
                title = vid.displayName,
                forceDiskWrite = true
            )
        }
    }

    // Unrecoverable OFFLINE playback failure, only after the whole decoder ladder (hardware -> other decoders -> software ->
    // plain extractors) and the audio/subtitle in-place recovery were tried. The player is NOT closed any more: the reason
    // (decoder, codec, resolution) is shown and the user stays in control (Back leaves, Play tries the whole ladder again).
    LaunchedEffect(state.localPlaybackFailed) {
        if (state.localPlaybackFailed && !controller.onlineStreamMode) {
            val err = controller.errorMessage.value
            if (!err.isNullOrBlank()) {
                Toast.makeText(context, "Unable to play video: $err", Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(state.currentVideoIndex, state.currentPlaylist) {
        val targetVideo = state.currentPlaylist.getOrNull(state.currentVideoIndex) ?: state.video ?: return@LaunchedEffect
        if (state.reorderKeepKey == "${targetVideo.id}|${targetVideo.path}") {
            state.reorderKeepKey = null
            state.lastLoadedVideoKey = "${targetVideo.id}_${getPlayableFilePath(context, targetVideo.uri, targetVideo.path)}_${state.currentVideoIndex}"
            return@LaunchedEffect
        }
        // A provider video opens the player first: its servers are fetched and raced in here (first working one plays).
        if (com.example.util.media.PluginQueuedEpisodes.isQueued(targetVideo.path)) {
            if (state.queuedResolveError == null) state.playEpisodeAtIndex(state.currentVideoIndex)
            return@LaunchedEffect
        }
        val path = getPlayableFilePath(context, targetVideo.uri, targetVideo.path)
        if (path.isNotBlank() && (File(path).exists() || path.startsWith("fd://") || path.startsWith("content://") || (targetVideo.isOnline && path.startsWith("http")) || com.example.util.archive.ArchiveStreamServer.isLoopbackUrl(path))) {
            val key = "${targetVideo.id}_${path}_${state.currentVideoIndex}"
            if (state.lastLoadedVideoKey != key) {
                val adopted = state.miniAdopted
                if (state.miniAdoptPending && adopted != null && adopted.controller.isAlive &&
                    ((adopted.video.path.isNotBlank() && adopted.video.path == targetVideo.path) ||
                        (adopted.video.id == targetVideo.id && adopted.video.uri == targetVideo.uri))
                ) {
                    state.miniAdoptPending = false
                    state.lastLoadedVideoKey = key
                    controller.restoreReadyAfterFailedSwitch()
                    if (targetVideo.isOnline) {
                        coroutineScope.launch {
                            val pb = OnlineVideoService.resolvePlayback(OnlineVideoService.toWatchUrl(targetVideo.path)) ?: return@launch
                            state.onlinePlayback = pb
                            val saved = state.onlinePrefs.getString("quality", null)
                            state.onlineAutoMode = saved == null || saved == OnlineVideoService.AUTO_QUALITY
                            state.selectedOnlineQuality = (pb.qualities.firstOrNull { it.label == saved }
                                ?: pb.qualities.firstOrNull { it.height <= 480 } ?: pb.qualities.lastOrNull())?.label
                        }
                    }
                } else {
                    state.playEpisodeAtIndex(state.currentVideoIndex)
                }
            }
            state.miniAdoptPending = false
        }
    }

    // Hardware-synchronized A-B loop boundaries, repeat mode auto-advance, and periodic playback persistence
    LaunchedEffect(
        state.controllerPos,
        state.isPlaying,
        state.loopPointA,
        state.loopPointB,
        state.repeatMode,
        state.durationMs,
        state.controllerEof
    ) {
        val ptA = state.loopPointA
        val ptB = state.loopPointB
        val controllerPos = state.controllerPos
        val durationMs = state.durationMs
        val isAtEnd = (durationMs > 1000L && controllerPos >= (durationMs - 450L)) || (state.controllerEof && durationMs > 0L)
        if (!isAtEnd) {
            state.endActionHandled = false
        }
        if (ptA != null && ptB != null && ptB > ptA && state.isPlaying) {
            if (controllerPos >= ptB) {
                controller.seekTo(ptA)
            }
        } else if (isAtEnd && (state.isPlaying || state.controllerEof) && !state.endActionHandled) {
            state.endActionHandled = true
            when (state.repeatMode) {
                PlayerRepeatMode.ONE -> {
                    controller.seekTo(0L)
                    controller.play()
                }
                PlayerRepeatMode.ALL -> {
                    val nextIdx = if (state.currentVideoIndex + 1 < state.currentPlaylist.size) state.currentVideoIndex + 1 else 0
                    state.playEpisodeAtIndex(nextIdx)
                }
                PlayerRepeatMode.OFF -> {
                    if (state.currentVideoIndex + 1 < state.currentPlaylist.size) {
                        if (uiState.playerSettings.autoplayNext) {
                            state.playEpisodeAtIndex(state.currentVideoIndex + 1)
                        } else if (uiState.playerSettings.closeAfterEnd) {
                            state.exitPlayerNow()
                        } else {
                            state.persistPlaybackPosition(durationMs)
                            controller.pause()
                        }
                    } else {
                        if (uiState.playerSettings.repeatPlaylistAfterLast && state.currentPlaylist.size > 1) {
                            state.showNotification("Restarting playlist")
                            state.playEpisodeAtIndex(0)
                        } else if (uiState.playerSettings.closeAfterEnd) {
                            state.exitPlayerNow()
                        } else {
                            state.persistPlaybackPosition(durationMs)
                            controller.pause()
                        }
                    }
                }
            }
        }

        // Periodic state save every 3 seconds of active playback (debounced memory update)
        if (controllerPos > 0L && state.currentVideo != null && (controllerPos / 1000) % 3 == 0L) {
            state.persistPlaybackPosition(controllerPos, forceDisk = false)
        }
    }

    LaunchedEffect(
        state.currentVideo,
        state.pluginSession,
        uiState.playerSettings.onlineSkipMarkers,
        uiState.playerSettings.markerProvider,
        state.durationMs
    ) {
        val currentVideo = state.currentVideo
        val pluginSession = state.pluginSession
        val durationMs = state.durationMs
        val providerSkips = pluginSession?.episodeSkipIntervals.orEmpty().mapIndexed { index, s ->
            val lower = s.title.lowercase()
            val markerType = when {
                lower.contains("end") || lower.contains("outro") || lower.contains("credit") -> SkipMarkerType.ENDING
                lower.contains("recap") -> SkipMarkerType.RECAP
                lower.contains("preview") -> SkipMarkerType.PREVIEW
                else -> SkipMarkerType.OPENING
            }
            val startMs = (s.fromSec * 1000.0).toLong().coerceAtLeast(0L)
            val endMs = (s.toSec * 1000.0).toLong().coerceAtLeast(startMs + 1000L)
            ChapterSkipMarker(
                chapterIndex = -20000 - index,
                originalTitle = s.title,
                displayButtonTitle = s.title.ifBlank { markerType.defaultPrimaryLabel },
                secondaryTitle = "Provider",
                type = markerType,
                startTimeMs = startMs,
                endTimeMs = if (durationMs > 0L) endMs.coerceAtMost(durationMs) else endMs
            )
        }
        if (!uiState.playerSettings.onlineSkipMarkers || currentVideo == null || durationMs <= 0L) {
            state.onlineSkipMarkers = providerSkips
            return@LaunchedEffect
        }
        val remote = OnlineSkipMarkerService.fetch(
            provider = uiState.playerSettings.markerProvider,
            title = currentVideo.displayName,
            durationMs = durationMs,
            explicitImdbId = pluginSession?.imdbId.orEmpty(),
            explicitMalId = pluginSession?.malId.orEmpty(),
            explicitSeason = pluginSession?.seasonNumber,
            explicitEpisode = pluginSession?.episodeNumber
        )
        state.onlineSkipMarkers = (providerSkips + remote.mapIndexed { index, marker ->
            ChapterSkipMarker(
                chapterIndex = -10000 - index,
                originalTitle = "Online ${marker.type.defaultPrimaryLabel}",
                displayButtonTitle = marker.type.defaultPrimaryLabel,
                secondaryTitle = "Online",
                type = marker.type,
                startTimeMs = marker.startMs,
                endTimeMs = marker.endMs
            )
        })
    }

    // Auto-skip opening/ending chapters when playback enters detected ranges
    LaunchedEffect(
        state.currentPositionMs,
        state.skipMarkers,
        uiState.playerSettings.autoSkipIntro,
        uiState.playerSettings.autoSkipOutro
    ) {
        if (state.skipMarkers.isEmpty()) return@LaunchedEffect
        val activeMarker = ChapterSkipDetector.getActiveMarker(state.skipMarkers, state.currentPositionMs) ?: return@LaunchedEffect
        if (state.lastAutoSkippedMarkerIndex == activeMarker.chapterIndex) return@LaunchedEffect

        if (activeMarker.type.isOpening && uiState.playerSettings.autoSkipIntro) {
            if (state.currentPositionMs < activeMarker.endTimeMs - 800L) {
                state.lastAutoSkippedMarkerIndex = activeMarker.chapterIndex
                controller.seekTo(activeMarker.endTimeMs)
                state.currentPositionMs = activeMarker.endTimeMs
                state.persistPlaybackPosition(activeMarker.endTimeMs)
                state.showNotification("Auto-skipped ${activeMarker.type.defaultPrimaryLabel.removePrefix("Skip ")}")
            }
        } else if (activeMarker.type.isEnding && uiState.playerSettings.autoSkipOutro) {
            if (state.currentPositionMs < activeMarker.endTimeMs - 800L) {
                state.lastAutoSkippedMarkerIndex = activeMarker.chapterIndex
                val isAtEnd = state.durationMs > 0 && activeMarker.endTimeMs >= (state.durationMs - 1000L)
                if (isAtEnd) {
                    if (state.currentVideoIndex + 1 < state.currentPlaylist.size) {
                        state.showNotification("Auto-skipped to next episode")
                        state.playEpisodeAtIndex(state.currentVideoIndex + 1)
                    } else if (uiState.playerSettings.repeatPlaylistAfterLast && state.currentPlaylist.size > 1) {
                        state.showNotification("Restarting playlist")
                        state.playEpisodeAtIndex(0)
                    } else {
                        state.persistPlaybackPosition(state.durationMs)
                        state.exitPlayerNow()
                    }
                } else {
                    controller.seekTo(activeMarker.endTimeMs)
                    state.currentPositionMs = activeMarker.endTimeMs
                    state.persistPlaybackPosition(activeMarker.endTimeMs)
                    state.showNotification("Auto-skipped ${activeMarker.type.defaultPrimaryLabel.removePrefix("Skip ")}")
                }
            }
        }
    }

    // 1. Automatic Failover on Playback Error
    LaunchedEffect(state.streamError, state.pluginSession) {
        val session = state.pluginSession ?: return@LaunchedEffect
        val streamError = state.streamError
        if (streamError == null || state.errorHandling) return@LaunchedEffect
        state.errorHandling = true
        coroutineScope.launch {
            try {
                val video = state.currentVideo
                val current = session.servers.getOrNull(session.selectedServer)
                if (current != null) {
                    session.serverFailureReasons[current.link] = streamError
                }
                val loadKey = state.lastLoadedVideoKey
                if (current != null && video != null && !state.failoverRunning) {
                    val now = System.currentTimeMillis()
                    val last = state.retriedAt[current.link]
                    if (controller.hasStartedPlayback() && (last == null || now - last >= 60_000L)) {
                        state.retriedAt[current.link] = now
                        Toast.makeText(context, "Connection lost, retrying", Toast.LENGTH_SHORT).show()
                        val pos = controller.currentPositionMs.value
                        controller.clearError()
                        state.openPluginStream(current, pos, loadKey, followPosition = true)
                        state.attachPluginSubtitles(session.subtitles, loadKey)
                        return@launch
                    }
                    if (last != null && session.episodeLink.isNotBlank() && state.refreshedLinks.add(current.link)) {
                        Toast.makeText(context, "Getting a new link", Toast.LENGTH_SHORT).show()
                        val pos = controller.currentPositionMs.value
                        com.example.util.media.MediaProviderRepository.forgetStreams(session.plugin.value, session.episodeLink)
                        val fresh = withContext(Dispatchers.IO) {
                            com.example.util.media.MediaPlayback.resolve(
                                context, session.plugin, session.episodeLink, session.episodeType,
                                session.episodeTitle, session.episodeIndex, verify = false
                            ).getOrNull()
                        }
                        if (state.lastLoadedVideoKey != loadKey) return@launch
                        if (fresh != null) {
                            val all = listOf(fresh.copy(alternatives = emptyList())) + fresh.alternatives
                            val same = all.filter { it.server == current.server }
                                .maxByOrNull { (if (it.quality == current.quality) 2 else 0) + (if (it.link == current.link) 0 else 1) }
                            if (same != null) {
                                val withOthers = same.copy(alternatives = all.filter { it.link != same.link })
                                com.example.util.media.MediaPlayback.toVideoItem(
                                    context, session.plugin, video.displayName, video.thumbnailUrl.orEmpty(), withOthers, session
                                )
                                state.pluginServerIndex = session.selectedServer
                                controller.clearError()
                                state.openPluginStream(withOthers, pos, loadKey, followPosition = true)
                                state.attachPluginSubtitles(withOthers.subtitles.ifEmpty { session.subtitles }, loadKey)
                                return@launch
                            }
                        }
                    }
                }
                state.failoverToWorkingServer()
            } finally {
                state.errorHandling = false
            }
        }
    }

    // 2. Slow connection: step HLS quality down when rebuffering repeatedly in Auto mode
    LaunchedEffect(state.pluginSession, state.lastLoadedVideoKey, state.hlsSelectedKey) {
        if (state.pluginSession == null) return@LaunchedEffect
        var lastStepAt = System.currentTimeMillis()
        while (true) {
            delay(2000L)
            if (state.hlsSelectedKey != "auto" || state.hlsVariants.size < 2) continue
            val now = System.currentTimeMillis()
            if (now - lastStepAt < 25_000L) continue
            if (controller.rebuffersWithin(60_000L) < 2) continue
            val currentBandwidth = state.hlsCurrentBandwidth ?: continue
            val lower = state.hlsVariants.filter { it.bandwidth < currentBandwidth }.maxByOrNull { it.bandwidth } ?: continue
            lastStepAt = now
            controller.clearRebufferHistory()
            Toast.makeText(context, "Slow connection: lowering quality to ${lower.label}", Toast.LENGTH_SHORT).show()
            state.applyHlsVariant(lower, controller.currentPositionMs.value)
        }
    }

    // 3. Preload the NEXT episode in the background during playback (cached for 15 minutes)
    LaunchedEffect(state.currentVideoIndex, state.currentPlaylist, state.pluginSession) {
        if (state.pluginSession == null) return@LaunchedEffect
        val next = state.currentPlaylist.getOrNull(state.currentVideoIndex + 1) ?: return@LaunchedEffect
        if (!com.example.util.media.PluginQueuedEpisodes.isQueued(next.path)) return@LaunchedEffect
        while (controller.currentPositionMs.value < 1000L) {
            delay(1000L)
        }
        com.example.util.media.PluginQueuedEpisodes.preloadNext(context, next.path)
    }

    // 4. Network Change Handler (Wi-Fi <-> Mobile data)
    DisposableEffect(Unit) {
        NetworkMonitor.register(context)
        val listener = NetworkMonitor.NetworkChangeListener { isAvailable ->
            if (isAvailable && state.pluginSession != null && state.currentVideo?.isDirectStream == true) {
                val currentServer = state.pluginSession?.servers?.getOrNull(state.pluginSession?.selectedServer ?: 0)
                if (currentServer != null) {
                    coroutineScope.launch {
                        delay(3000L)
                        if (!controller.isBuffering.value) return@launch
                        val pos = controller.currentPositionMs.value
                        Toast.makeText(context, "Network changed, reconnecting…", Toast.LENGTH_SHORT).show()
                        val hdrs = state.resolveStreamHeaders(currentServer)
                        state.networkRequestHeaders = hdrs
                        controller.setNetworkRequestHeaders(hdrs)
                        controller.loadVideo(currentServer.link, pos)
                        controller.play()
                    }
                }
            }
        }
        NetworkMonitor.addListener(listener)
        onDispose {
            NetworkMonitor.removeListener(listener)
            com.example.util.media.PluginQueuedEpisodes.cancelBackgroundWork()
            com.example.util.media.PluginQueuedEpisodes.clearPreloadCache()
        }
    }

    // Smart Auto Playback: apply the decoder choice (AUTO or a manual mode) to the player.
    LaunchedEffect(state.decoderMode) {
        val manual = when (state.decoderMode) {
            DecoderMode.HW -> HwAccelMode.PREFER
            DecoderMode.SW -> HwAccelMode.DISABLE
            else -> HwAccelMode.FORCE
        }
        controller.setDecoderChoice(state.decoderMode == DecoderMode.AUTO, manual)
    }

    val outPs = uiState.playerSettings
    LaunchedEffect(outPs.hdrToneMapping, outPs.smoothMotion, outPs.deinterlaceMode) {
        controller.setVideoOutputOptions(outPs.hdrToneMapping, outPs.smoothMotion, outPs.deinterlaceMode, state.outputCaps.displayHdr, state.weakPhone)
    }
    val inPipNow = com.example.util.PipModeState.isInPictureInPicture.value
    LaunchedEffect(outPs.autoFrameRate, inPipNow, state.miniParked) {
        controller.setAutoFrameRate(outPs.autoFrameRate && state.outputCaps.multipleRefreshRates, inPipNow || state.miniParked, state.activity)
    }
    DisposableEffect(Unit) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        val cb = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
                state.passthroughCaps = detectPassthroughCapabilities(context)
            }
            override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                state.passthroughCaps = detectPassthroughCapabilities(context)
            }
        }
        try { am?.registerAudioDeviceCallback(cb, null) } catch (_: Throwable) {}
        onDispose { try { am?.unregisterAudioDeviceCallback(cb) } catch (_: Throwable) {} }
    }
    LaunchedEffect(outPs.audioPassthrough, state.passthroughCaps) {
        controller.setAudioPassthrough(outPs.audioPassthrough && state.passthroughCaps.supported, state.passthroughCaps.xeValue)
    }
    LaunchedEffect(state.passthroughFailures) {
        if (state.passthroughFailures > 0 && uiState.playerSettings.audioPassthrough) {
            val off = uiState.playerSettings.copy(audioPassthrough = false)
            state.liveSubtitleSettings = state.liveSubtitleSettings.copy(audioPassthrough = false)
            PlayerSettings.save(context, off)
            state.onPlayerSettingsChange(off)
            Toast.makeText(context, "Audio passthrough failed - using normal sound", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(state.smartReport) {
        val r = state.smartReport ?: return@LaunchedEffect
        val note = r.note ?: return@LaunchedEffect
        val compactSummary = r.summary
            .replace("HW (MediaCodec)", "HW")
            .replace("HW+ (Copyback)", "HW+")
            .replace("SW (FFmpeg)", "SW")
        state.showNotification("Smart Auto: $compactSummary · $note")
    }

    LaunchedEffect(state.smartAdvice?.id) {
        val adv = state.smartAdvice ?: return@LaunchedEffect
        val target = adv.suggestedHeight
        val pos = controller.currentPositionMs.value
        var switchedTo: String? = null
        if (state.pluginSession != null) {
            val variants = state.hlsVariants
            if (variants.size >= 2) {
                val curH = variants.firstOrNull { it.bandwidth == state.hlsCurrentBandwidth }?.height?.takeIf { it > 0 } ?: adv.currentHeight
                val pick = variants.filter { it.height in 1..target && it.height < curH }
                    .maxWithOrNull(compareBy<com.example.util.media.HlsVariant>({ it.height }, { it.bandwidth }))
                if (pick != null) {
                    state.hlsSelectedKey = hlsKey(pick)
                    state.applyHlsVariant(pick, pos)
                    switchedTo = pick.label
                }
            }
        } else {
            val pb = state.onlinePlayback
            if (pb != null) {
                val curH = pb.qualities.firstOrNull { it.label == state.selectedOnlineQuality }?.height?.takeIf { it > 0 } ?: adv.currentHeight
                val pick = pb.qualities.filter { it.height in 1..target && it.height < curH }.maxByOrNull { it.height }
                if (pick != null) {
                    state.applyOnlineQuality(pick)
                    switchedTo = pick.label
                }
            }
        }
        if (switchedTo != null) {
            state.showNotification("Smart Auto: ${adv.currentHeight}p high load · Switching to $switchedTo")
        } else {
            state.showNotification("Smart Auto: ${adv.currentHeight}p high load · Drops possible")
        }
    }
}
