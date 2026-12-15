package com.example.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import com.example.ui.screens.AudioTrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.util.AudioPlaybackHistoryManager


/**
 * Queue mutations (update, reorder, remove, play-next/last) and track/recent launch orchestration for [AudioPlaybackManager].
 * Feature: Audio playback queue engine (`AudioPlaybackManager`).
 * Entry point: `audio/AudioQueuePlaybackCore.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
internal fun AudioPlaybackManager.playRecentTrackImpl(
    context: Context,
    resume: com.example.util.AudioPlaybackResume,
    startFromBeginning: Boolean = false,
    /** The tracks that were behind it (restored after an app restart); empty = only the song itself. */
    sessionQueue: List<AudioTrackItem> = emptyList()
): Boolean {
    val uri = try { if (resume.uriString.isNotBlank()) Uri.parse(resume.uriString) else Uri.EMPTY } catch (_: Throwable) { Uri.EMPTY }
    val track = AudioTrackItem(
        id = resume.id,
        uri = uri,
        title = resume.title.ifBlank { resume.path.substringAfterLast('/').ifBlank { "Recent Audio" } },
        artist = resume.artist,
        album = resume.album,
        durationMs = resume.durationMs,
        path = resume.path,
        sizeBytes = 0L,
        format = if (resume.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)) "STREAM" else resume.path.substringAfterLast('.', ""),
        dateModified = resume.lastWatchedTimestamp / 1000L,
        thumbnailUrl = resume.thumbnailUrl
    )
    if (track.path.isBlank() && track.uri == Uri.EMPTY) return false

    val targetPosition = if (startFromBeginning) 0L else resume.positionMs
    fun queueFor(active: AudioTrackItem): List<AudioTrackItem> =
        if (sessionQueue.isEmpty()) listOf(active) else sessionQueue.map { if (it.path == active.path) active else it }

    // The same track is already loaded (mini / full audio player): keep it playing from where it is. Reloading it from
    // the saved resume point (which lags behind) is what made the sound cut and jump back a little.
    val loadedNow = _currentTrack.value
    if (!startFromBeginning && loadedNow != null && loadedNow.path.isNotBlank() &&
        loadedNow.path == track.path && mediaPlayer != null
    ) {
        _isMiniPlayerVisible.value = true
        if (!_isPlaying.value) resume(context.applicationContext)
        openFullScreen()
        return true
    }

    // If online track, re-resolve stream URL because CDN tokens expire
    if (track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) || !resume.videoUrl.isNullOrBlank()) {
        val videoUrl = resume.videoUrl ?: track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
        // Legacy disk-cache lookup is disabled; online tracks stay stream-based.
        if (track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) &&
            OnlineAudioCache.cachedFile(
                context.applicationContext,
                track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
            ) != null
        ) {
            playTrack(context, track, queueFor(track), targetPosition, continueIfCurrent = false)
            openFullScreen()
            return true
        }
        scope.launch(Dispatchers.IO) {
            val freshStreamUrl = com.example.util.OnlineMusicService.resolveStreamUrl(videoUrl, track.title, track.artist)
            val activeTrack = if (freshStreamUrl != null) {
                track.copy(uri = Uri.parse(freshStreamUrl))
            } else {
                track
            }
            withContext(Dispatchers.Main) {
                playTrack(context, activeTrack, queueFor(activeTrack), targetPosition, continueIfCurrent = false)
                openFullScreen()
            }
        }
        return true
    }

    playTrack(context, track, queueFor(track), targetPosition, continueIfCurrent = false)
    openFullScreen()
    return true
}

internal fun AudioPlaybackManager.removeFromQueueImpl(index: Int) {
    val currentQ = _queue.value.toMutableList()
    if (index !in currentQ.indices) return
    if (index == _currentIndex.value) return

    currentQ.removeAt(index)
    _queue.value = currentQ

    val currentIndex = _currentIndex.value
    _currentIndex.value = when {
        currentQ.isEmpty() -> 0
        index < currentIndex -> (currentIndex - 1).coerceAtLeast(0)
        else -> currentIndex.coerceIn(0, currentQ.lastIndex)
    }
    onQueueOrderChanged()
}

internal fun AudioPlaybackManager.reorderQueueImpl(fromIndex: Int, toIndex: Int) {
    val currentQ = _queue.value.toMutableList()
    if (fromIndex !in currentQ.indices || toIndex !in currentQ.indices || fromIndex == toIndex) return
    val currentTrackId = _currentTrack.value?.id

    val moved = currentQ.removeAt(fromIndex)
    currentQ.add(toIndex, moved)
    _queue.value = currentQ

    if (currentTrackId != null) {
        val newIdx = currentQ.indexOfFirst { it.id == currentTrackId }
        if (newIdx >= 0) {
            _currentIndex.value = newIdx
        }
    }
    onQueueOrderChanged()
}

internal fun AudioPlaybackManager.updateQueueImpl(newQueue: List<AudioTrackItem>) {
    if (newQueue.isEmpty()) return
    if (_isShuffle.value && originalQueue.isNotEmpty()) {
        // Shuffle is on: [newQueue] is the shuffled play order. Keep the unshuffled order intact
        // (so turning shuffle off restores it) and only merge the added/removed tracks into it.
        val newById = newQueue.associateBy { it.id }
        val oldIds = originalQueue.map { it.id }.toSet()
        val kept = originalQueue.mapNotNull { newById[it.id] }
        val added = newQueue.filter { it.id !in oldIds }
        originalQueue = kept + added
    } else {
        originalQueue = newQueue
    }
    val curId = _currentTrack.value?.id
    val idx = if (curId != null) newQueue.indexOfFirst { it.id == curId }.coerceAtLeast(0) else 0
    _queue.value = newQueue
    _currentIndex.value = idx
    // Recommendations / playlist items often arrive AFTER playback started: make sure the
    // upcoming track still gets pre-buffered.
    onQueueOrderChanged()
}

/** "Play next": [track] plays right after the current track, in shuffle and non-shuffle mode alike. */
internal fun AudioPlaybackManager.playNextImpl(track: AudioTrackItem) {
    val cur = _currentTrack.value
    if (cur != null && cur.path == track.path) return
    val q = _queue.value.toMutableList()
    q.removeAll { it.path == track.path }
    val curIdx = q.indexOfFirst { it.id == cur?.id }
    q.add(if (curIdx >= 0) curIdx + 1 else 0, track)
    if (_isShuffle.value && originalQueue.isNotEmpty()) {
        val o = originalQueue.toMutableList()
        o.removeAll { it.path == track.path }
        val oi = o.indexOfFirst { it.id == cur?.id }
        o.add(if (oi >= 0) oi + 1 else 0, track)
        originalQueue = o
    } else {
        originalQueue = q
    }
    pendingNextIds.remove(track.id)
    pendingNextIds.add(0, track.id)
    _queue.value = q
    _currentIndex.value = if (curIdx >= 0) curIdx else _currentIndex.value.coerceIn(0, q.lastIndex)
    onQueueOrderChanged()
}

/**
 * "Play next" for several songs at once: they play right after the current track in exactly the order given (the song
 * that was selected first plays first), as one block, so no later change can put one of them behind the others.
 */
internal fun AudioPlaybackManager.playNextAllImpl(tracks: List<AudioTrackItem>) {
    val cur = _currentTrack.value
    val list = tracks.filter { cur == null || it.path != cur.path }.distinctBy { it.path }
    if (list.isEmpty()) return
    val paths = list.map { it.path }.toSet()
    val ids = list.map { it.id }.toSet()
    val q = _queue.value.filterNot { it.path in paths }.toMutableList()
    val curIdx = q.indexOfFirst { it.id == cur?.id }
    q.addAll(if (curIdx >= 0) curIdx + 1 else 0, list)
    if (_isShuffle.value && originalQueue.isNotEmpty()) {
        val o = originalQueue.filterNot { it.path in paths }.toMutableList()
        val oi = o.indexOfFirst { it.id == cur?.id }
        o.addAll(if (oi >= 0) oi + 1 else 0, list)
        originalQueue = o
    } else {
        originalQueue = q
    }
    pendingNextIds.removeAll(ids)
    pendingNextIds.addAll(0, list.map { it.id })
    _queue.value = q
    _currentIndex.value = if (curIdx >= 0) curIdx else _currentIndex.value.coerceIn(0, q.lastIndex)
    onQueueOrderChanged()
}

/** "Add to queue": [track] goes to the end of the queue. */
internal fun AudioPlaybackManager.playLastImpl(track: AudioTrackItem) {
    val cur = _currentTrack.value
    if (cur != null && cur.path == track.path) return
    val q = _queue.value.toMutableList()
    q.removeAll { it.path == track.path }
    q.add(track)
    if (_isShuffle.value && originalQueue.isNotEmpty()) {
        val o = originalQueue.toMutableList()
        o.removeAll { it.path == track.path }
        o.add(track)
        originalQueue = o
    } else {
        originalQueue = q
    }
    pendingNextIds.remove(track.id)
    val curIdx = q.indexOfFirst { it.id == cur?.id }
    _queue.value = q
    _currentIndex.value = if (curIdx >= 0) curIdx else _currentIndex.value.coerceIn(0, q.lastIndex)
    onQueueOrderChanged()
}

internal fun AudioPlaybackManager.playTrackImpl(
    context: Context,
    track: AudioTrackItem,
    newQueue: List<AudioTrackItem> = emptyList(),
    startPositionMs: Long = 0L,
    /** Tapping the track that is already loaded (mini or full player) keeps playing from where it is instead of restarting. */
    continueIfCurrent: Boolean = true
) {
    val appContext = context.applicationContext
    applicationContext = appContext
    loadAudioVolumeLimit(appContext)
    if (audioManager == null) {
        audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    val loaded = _currentTrack.value
    if (continueIfCurrent && startPositionMs <= 0L && loaded != null && loaded.path.isNotBlank() &&
        loaded.path == track.path && mediaPlayer != null
    ) {
        // Same track already loaded: no reload, the position stays. Only the list it was opened from is adopted.
        if (newQueue.isNotEmpty() && !_isShuffle.value) {
            originalQueue = newQueue
            _queue.value = newQueue
            _currentIndex.value = newQueue.indexOfFirst { it.path == track.path }.coerceAtLeast(0)
        }
        _isMiniPlayerVisible.value = true
        if (!_isPlaying.value) resume(appContext)
        return
    }

    // Invalidate callbacks from the previous player before replacing it.
    playbackGeneration++
    mediaPlayerPrepared = false
    trackRetryCount = 0
    lastRetriedTrackId = track.id

    // Cancel previous stream resolution job if running
    streamResolutionJob?.cancel()
    streamResolutionJob = null

    // Stop progress tracking and immediately silence/retire previous player so zero old audio leaks into the new start
    stopProgressTracker()
    releaseStandby()
    retireCurrentPlayer(fadeDurationMs = 0L)

    _isPlaying.value = false
    _isBuffering.value = true
    _currentPositionMs.value = startPositionMs.coerceAtLeast(0L)

    // Set or update queue
    val currentQ = if (newQueue.isNotEmpty()) newQueue else if (_queue.value.isNotEmpty()) _queue.value else listOf(track)
    val existingQ = _queue.value
    val sameTrackSet = existingQ.size == currentQ.size &&
        existingQ.map { it.id }.toSet() == currentQ.map { it.id }.toSet()

    if (_isShuffle.value && sameTrackSet && existingQ.any { it.id == track.id }) {
        // Tapped inside the already-shuffled queue (Up Next sheet etc.): keep the shuffled order
        // (and the user's "Play next" items) and just move the playhead.
        if (originalQueue.isEmpty()) originalQueue = existingQ
        _queue.value = existingQ
        _currentIndex.value = existingQ.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
    } else {
        originalQueue = currentQ
        if (_isShuffle.value && currentQ.size > 1) {
            val shuffled = currentQ.toMutableList()
            val playingItem = shuffled.firstOrNull { it.id == track.id } ?: track
            shuffled.remove(playingItem)
            shuffled.shuffle()
            shuffled.add(0, playingItem)
            _queue.value = shuffled
            _currentIndex.value = 0
        } else {
            _queue.value = currentQ
            val idx = currentQ.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            _currentIndex.value = idx
        }
        pendingNextIds.clear()
    }
    consumePending(track.id)

    _currentTrack.value = track
    _durationMs.value = track.durationMs
    _isMiniPlayerVisible.value = true
    saveQueueSnapshotSoon()
    com.example.util.MediaSeenManager.markSeen(appContext, track.path, track.id)
    clearABLoop()
    com.example.util.AudioPlaybackHistoryManager.savePosition(appContext, track, startPositionMs, track.durationMs, force = true)

    // Find lyrics: embedded tag / sidecar .lrc first, then online (LRCLIB, KuGou, ...)
    loadLyricsFor(appContext, track)

    userExplicitlyPaused = false
    resumeOnFocusGain = false
    requestAudioFocus()
    startMediaPlayer(appContext, track, startPositionMs.coerceAtLeast(0L))
}
