package com.example.ui.screens

import android.content.pm.ActivityInfo
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.ui.geometry.Offset
import com.example.player.SubtitleFontManager
import com.example.util.CustomSubtitlePersistenceManager
import com.example.util.PlaybackHistoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Playback persistence, display rotation query, smooth exit orchestration (including mini player handoff),
 * and unified playlist episode switching for VideoPlayerScreenState.
 * Feature: Video Player Playback & Exit. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal fun VideoPlayerScreenState.persistPlaybackPosition(posMs: Long = currentPositionMs, forceDisk: Boolean = true) {
    val vid = persistVideoState ?: return
    if (!persistSaveOnQuitState) return
    // live TV has no meaningful resume position
    if (controller.isLiveStream.value) return

    val controllerVal = controller.currentPositionMs.value
    val rawPos = if (controllerVal > 0L) controllerVal else posMs

    val effectivePos = if (rawPos <= 500L && !controller.isResumeSeekVerified) {
        val saved = PlaybackHistoryManager.getSavedPosition(
            context = context,
            videoId = vid.id,
            path = vid.path,
            uriString = vid.uri.toString(),
            title = vid.displayName
        )
        if (saved > 500L) saved else rawPos
    } else {
        rawPos
    }

    val effectiveDur = if (durationMs > 0L) durationMs else controller.durationMs.value

    if (effectivePos >= 0L) {
        PlaybackHistoryManager.savePosition(
            context = context,
            videoId = vid.id,
            path = vid.path,
            positionMs = effectivePos,
            durationMs = effectiveDur,
            uriString = vid.uri.toString(),
            title = vid.displayName,
            forceDiskWrite = forceDisk
        )
    }
}

internal fun VideoPlayerScreenState.readDisplayRotationForExit(): Int = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        activity?.display?.rotation ?: Surface.ROTATION_0
    } else {
        @Suppress("DEPRECATION")
        activity?.windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
    }
} catch (_: Throwable) { Surface.ROTATION_0 }

// Context.getDisplay() only exists from API 30; below that we must use the deprecated
// windowManager.defaultDisplay instead or this throws NoSuchMethodError at runtime.
internal fun VideoPlayerScreenState.currentDisplayRotation(): Int {
    val act = activity ?: return Surface.ROTATION_0
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            act.display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            act.windowManager.defaultDisplay.rotation
        }
    } catch (_: Throwable) {
        Surface.ROTATION_0
    }
}

/**
 * Leaves the player screen smoothly and safely.
 * Persists position, captures live surface frame for seamless zero-flicker transition,
 * pauses playback, initiates the portrait orientation transition,
 * and triggers the back transition.
 */
internal fun VideoPlayerScreenState.exitPlayerNow(skipPersist: Boolean = false, toMini: Boolean = false) {
    if (isExitingPlayer) return
    val exitDisplayRot = readDisplayRotationForExit()
    exitUpsideDown = !isLandscape && !entryFakeLandscape && exitDisplayRot == Surface.ROTATION_180
    exitFromLandscape = (isLandscape && !entryFakeLandscape) || exitUpsideDown
    exitRotationSign = when {
        exitUpsideDown -> 180f
        exitDisplayRot == Surface.ROTATION_270 -> -90f
        else -> 90f
    }
    isExitingPlayer = true
    // Memory only here: the disk write (and its history version bump) used to land on the very first frame of the slide.
    // The screen's dispose safety net writes it to disk once the slide is over.
    if (!skipPersist) persistPlaybackPosition(forceDisk = false)
    // Settings > Player > General > "Video mini player": a manual Back keeps the video playing in the mini player.
    // The mini player follows ONLY the "Video mini player" setting, independent of the pinned video layout:
    // pinned layout on + mini player off => no mini player; pinned layout off + mini player on => mini player.
    miniParkRequested = toMini &&
        uiState.playerSettings.videoMiniPlayer &&
        controller.isAlive &&
        (!controller.onlineStreamMode || (channelEligible && currentVideo?.isOnline == true)) &&
        miniViewHolder[0] != null &&
        com.example.player.VideoMiniPlayerManager.isEligible(currentVideo, allowOnline = channelEligible)
    val snap = controller.lastCapturedFrame.value
    if (snap != null) {
        exitFreezeFrameBitmap = snap
    }
    controller.captureCurrentFrame { bmp ->
        if (bmp != null) {
            exitFreezeFrameBitmap = bmp
        }
    }
    if (!miniParkRequested) controller.pause()

    // The player owns the visual back animation, so Android must not add its own
    // rotate-the-whole-window animation underneath it. Without this, the already-portrait
    // folder/library surface can visibly rotate for a few frames while the landscape player
    // is sliding down. JUMPCUT removes only that system rotation animation; the existing
    // Compose player rotation/slide animation remains unchanged.
    // Only needed when the window really is landscape. From a portrait player nothing rotates, so the window is
    // left alone (touching window attributes forces an extra layout pass at the very first frame of Back).
    if (exitFromLandscape || isLandscape || exitUpsideDown) {
        activity?.window?.let { window ->
            val params = window.attributes
            params.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT
            window.attributes = params
        }
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    waitForPortraitBeforeBack = true
}

/**
 * Unified playlist navigation & episode playback function.
 * Systematically saves current state, resets video-specific parameters,
 * updates index & UI state, loads the target media source into XE engine,
 * and manages subtitle fonts & chapters consistently.
 */
internal fun VideoPlayerScreenState.playEpisodeAtIndex(targetIndex: Int) {
    if (currentPlaylist.isEmpty()) return
    val validIndex = targetIndex.coerceIn(0, currentPlaylist.size - 1)

    // A series opened from a provider queues all its episodes: this one is only a placeholder until now, so its
    // stream is requested from the website first (like tapping it), then it opens through the normal path below.
    val queuedTarget = currentPlaylist.getOrNull(validIndex)
    if (queuedTarget != null && com.example.util.media.PluginQueuedEpisodes.isQueued(queuedTarget.path)) {
        val queuedPath = queuedTarget.path
        if (!resolvingQueued.add(queuedPath)) return
        queuedResolving = true
        queuedResolveError = null
        queuedResolveFailure = null
        coroutineScope.launch {
            val result = try {
                com.example.util.media.PluginQueuedEpisodes.resolve(context, queuedPath)
            } finally {
                resolvingQueued.remove(queuedPath)
                queuedResolving = false
            }
            val real = result.getOrNull()
            if (real == null) {
                val err = result.exceptionOrNull()
                val why = err?.message ?: "unknown error"
                val diag = com.example.util.media.MediaPlayback.diagnoseFailure(err)
                if (com.example.util.media.PluginQueuedEpisodes.isQueued(currentVideo?.path)) {
                    // nothing plays yet (first open): show detailed failure card
                    queuedResolveError = why
                    queuedResolveFailure = diag
                    playerNotificationMessage = "${diag.title}: ${diag.summary}"
                    playerNotificationKey++
                } else {
                    Toast.makeText(context, "Could not get this episode: $why", Toast.LENGTH_LONG).show()
                }
                return@launch
            }
            val at = currentPlaylist.indexOfFirst { it.path == queuedPath }
            if (at < 0) return@launch
            currentPlaylist = currentPlaylist.toMutableList().also { it[at] = real }
            playEpisodeAtIndex(at)
        }
        return
    }

    // 1. Save position of current episode before navigating away
    persistPlaybackPosition()

    // 2. Reset episode-specific states & adjustments
    loopPointA = null
    loopPointB = null
    subtitleOffsetMs = 0L
    audioDelayMs = 0L
    controller.setAudioDelay(0L)
    controller.setSubtitleDelay(0L)
    videoZoomScale = 1.0f
    videoPanOffset = Offset.Zero
    isPanAndZoomEnabled = false
    selectedAudioTrackId = 1
    selectedSubtitleTrackId = 0
    lastTouchedSubtitleTrackId = 0
    isSubtitleVisible = false
    pendingSavedSubtitleRestore = null
    pendingSavedSubtitleRestoreKey = null

    // 3. Update active episode index
    currentVideoIndex = validIndex

    // 4. Retrieve target VideoItem and resolved file path
    val targetVideo = currentPlaylist.getOrNull(validIndex) ?: return
    com.example.util.MediaSeenManager.markSeen(context, targetVideo.path, targetVideo.id)
    // This episode is now the "last watched" one right away (not only after the first 3 s tick),
    // so the folder's resume button can never fall back to the episode before it.
    PlaybackHistoryManager.markOpened(
        context = context,
        videoId = targetVideo.id,
        path = targetVideo.path,
        uriString = targetVideo.uri.toString(),
        title = targetVideo.displayName,
        durationMs = targetVideo.durationMs
    )
    val path = getPlayableFilePath(context, targetVideo.uri, targetVideo.path)

    // A "stub" MP4 (placeholder clip + unreadable appended data, made for another app's own player)
    // would otherwise just look like a broken video: tell the user what it is.
    coroutineScope.launch(Dispatchers.IO) {
        if (com.example.util.PackagedStubVideoDetector.isPackagedStub(path)) {
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    "यह file किसी दूसरे app के विशेष format में है, इसलिए यहाँ सिर्फ़ placeholder दिख रहा है",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // 5. Restore saved position & duration (respecting Resume Playback setting)
    val savedPos = if (uiState.playerSettings.savePositionOnQuit) {
        PlaybackHistoryManager.getSavedPosition(
            context = context,
            videoId = targetVideo.id,
            path = targetVideo.path,
            uriString = targetVideo.uri.toString(),
            title = targetVideo.displayName
        )
    } else 0L
    val initialPos = if (savedPos > 500L) savedPos else 0L
    currentPositionMs = initialPos
    if (targetVideo.durationMs > 0) {
        durationMs = targetVideo.durationMs
    } else if (targetVideo.isDirectStream) {
        durationMs = 0L
    }

    // 6. Reset startup veil so the brief black transition holds cleanly until the first resumed frame renders
    thumbnailBitmap = null
    hasRenderedInitialFrame = false
    controller.markInitialStreamLoading()
    if (targetVideo.isOnline || targetVideo.isDirectStream || targetVideo.isNetworkStream) {
        controller.setOnlineStream(true)
    }

    // 7. Load into XE engine & initiate playback
    if (path.isNotBlank() && (File(path).exists() || path.startsWith("fd://") || path.startsWith("content://") || path.startsWith("http://") || path.startsWith("https://"))) {
        val key = "${targetVideo.id}_${path}_$validIndex"
        lastLoadedVideoKey = key
        // A subtitle choice the user made for THIS video must not be overridden (or flashed
        // over) by a default track while the video opens.
        val savedSubtitleSelection = CustomSubtitlePersistenceManager.getSubtitleSelection(
            context = context,
            path = targetVideo.path,
            videoId = targetVideo.id,
            uriString = targetVideo.uri.toString(),
            title = targetVideo.displayName
        )
        pendingSavedSubtitleRestore = savedSubtitleSelection
        pendingSavedSubtitleRestoreKey = if (savedSubtitleSelection != null) key else null
        // Hold all automatic/embedded subtitle selection & cue pushing during buffering until
        // restoreSubtitlesForVideo restores the exact remembered Primary/Secondary tracks (zero flash glitch).
        controller.holdSubtitleAutoSelect = true
        // Opening a local file (demuxer probe, hwdec init, GL surface) is heavy. Doing it while the
        // slide-in animation is still running is what made the entry stutter, so on the very
        // first load of a local file the animation finishes first; online streams resolve async on IO right away.
        val firstLoad = !entryLoadDelayDone
        entryLoadDelayDone = true
        val entryDelayMs = (150 / uiState.animationSpeed.coerceIn(0.25f, 2f)).toLong()
        isPlaying = true
        coroutineScope.launch {
            if (firstLoad && !targetVideo.isOnline && !targetVideo.isDirectStream && !targetVideo.isNetworkStream) {
                delay(entryDelayMs)
            }
            if (lastLoadedVideoKey != key) return@launch
            val isArchive = com.example.util.archive.ArchiveStore.isArchivePath(targetVideo.path) ||
                com.example.util.archive.ArchiveStreamServer.isLoopbackUrl(path)
            if (targetVideo.isDirectStream) {
                // Imported M3U / IPTV stream: the real stream URL goes straight into the existing xe player
                // (with the stream's own User-Agent / headers); no YouTube resolving.
                onlinePlayback = null
                openDirectStream(path, initialPos, key)
            } else if (targetVideo.isNetworkStream) {
                onlinePlayback = null
                startNetworkPlayback(path, initialPos, key)
            } else if (isArchive) {
                onlinePlayback = null
                controller.setArchiveStream(true)
                controller.loadVideo(path, startPositionMs = initialPos)
                controller.play()
            } else if (targetVideo.isOnline) {
                startOnlinePlayback(path, initialPos, key)
            } else {
                controller.setOnlineStream(false)
                controller.loadVideo(path, startPositionMs = initialPos)
                controller.play()
            }
            isPlaying = true

            // Re-attach the user's uploaded subtitles + remembered selection (see restoreSubtitlesForVideo)
            restoreSubtitlesForVideo(targetVideo, key, savedSubtitleSelection)
        }
    }

    // 8. Sync subtitle fonts for the new directory in background
    coroutineScope.launch {
        try {
            SubtitleFontManager.syncFonts(context, targetVideo.path)
        } catch (_: Throwable) {}
    }
}
