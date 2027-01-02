package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import com.example.ui.screens.AudioTrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/**
 * MediaPlayer startup, standby pre-buffering, gapless next-player wiring, online stream preload & completion handling for [AudioPlaybackManager].
 * Feature: Audio playback queue engine (`AudioPlaybackManager`).
 * Entry point: `audio/AudioQueuePlaybackCore.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
internal fun AudioPlaybackManager.startMediaPlayer(
    context: Context,
    track: AudioTrackItem,
    startPositionMs: Long = 0L,
    seamless: Boolean = false,
    crossfadeMs: Long = 0L
) {
    ensureNetworkObserver(context)
    if (!eqLoadedOnce) {
        eqLoadedOnce = true
        runCatching {
            val saved = CustomEqStore.loadState(context)
            isEqEnabled = saved.enabled
            eqUse10Band = saved.use10Band
            eqGain60 = saved.gains5.getOrElse(0) { 0f }
            eqGain230 = saved.gains5.getOrElse(1) { 0f }
            eqGain910 = saved.gains5.getOrElse(2) { 0f }
            eqGain3600 = saved.gains5.getOrElse(3) { 0f }
            eqGain14000 = saved.gains5.getOrElse(4) { 0f }
            for (i in 0 until 10) eqGains10[i] = saved.gains10.getOrElse(i) { 0f }
            eqVolumeBoostDb = saved.volumeBoostDb
        }
    }
    val generation = playbackGeneration
    val uriStr = track.uri.toString()
    val isOnlineTrack = track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
    // Seamless hand-off (used when the whole online track finished caching mid-playback):
    // the current player keeps playing until the replacement is prepared and positioned, so
    // there is no stop / buffering flash / restart from 0.
    val previousPlayer: MediaPlayer? = if (seamless) mediaPlayer else null

    if (!seamless) {
        startToken++
        stopProgressTracker()
        mediaPlayerPrepared = false
        gaplessAttachedTrackId = null

        // Cancel previous stream resolution & prepare watchdog jobs if running
        streamResolutionJob?.cancel()
        streamResolutionJob = null
        prepareTimeoutJob?.cancel()
        prepareTimeoutJob = null

        // Retire the previous player: immediate mute+stop when crossfade is off; smooth fade when crossfading.
        retireCurrentPlayer(fadeDurationMs = crossfadeMs)

        // A pre-buffered next track starts instantly, so no buffering state is shown for it.
        val standbyWaiting = isOnlineTrack && standbyMatches(track.id)
        _isPlaying.value = false
        _isBuffering.value = !standbyWaiting
        _currentPositionMs.value = startPositionMs.coerceAtLeast(0L)
        updateNotification(context, track, playing = false, isBuffering = !standbyWaiting)
    }
    val token = startToken

    // Fully cached online track: play the local file (no network, no buffering, cannot end early).
    if (isOnlineTrack && !uriStr.startsWith("file:")) {
        val cachedFile = OnlineAudioCache.cachedFile(
            context, track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
        )
        if (cachedFile != null) {
            startMediaPlayer(context, track.copy(uri = Uri.fromFile(cachedFile)), startPositionMs, seamless)
            return
        }
    }
    val isUnresolvedOnlineUri = isOnlineTrack &&
        (track.uri == Uri.EMPTY ||
         uriStr.isBlank() ||
         uriStr.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) ||
         uriStr.contains("youtube.com") ||
         uriStr.contains("youtu.be") ||
         uriStr.contains("spotify.com") ||
         uriStr.startsWith("spotify:"))
    if (isUnresolvedOnlineUri) {
        _isBuffering.value = true
        streamResolutionJob = scope.launch(Dispatchers.IO) {
            val videoUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
            // Reuse fresh (<6h) cached or preloaded URL immediately; onError already clears & re-resolves if expired.
            var resolvedUrl: String? = preloadedOnlineStreams[videoUrl] ?: OnlineAudioCache.cachedStreamUrl(context, videoUrl)
            if (resolvedUrl == null) {
                // Never skip at once: keep loading (the buffering state stays on) and keep trying - first the track itself,
                // then (blocked in this country / removed) another upload of the same song - and only give up after about a minute.
                for (attempt in 1..14) {
                    if (generation != playbackGeneration) return@launch
                    if (attempt > 1) com.example.util.OnlineMusicService.resetNetworkState()
                    resolvedUrl = com.example.util.OnlineMusicService.resolveStreamUrl(videoUrl, track.title, track.artist)
                    if (resolvedUrl == null && attempt >= 2 && attempt % 2 == 0) {
                        resolvedUrl = com.example.util.OnlineMusicService.resolveAlternativeStreamUrl(videoUrl, track.title, track.artist)
                    }
                    if (resolvedUrl != null) break
                    delay(minOf(500L * attempt, 4000L))
                }
            }
            withContext(Dispatchers.Main) {
                if (generation != playbackGeneration) return@withContext
                if (resolvedUrl != null) {
                    preloadedOnlineStreams[videoUrl] = resolvedUrl
                    OnlineAudioCache.recordStreamUrl(context, videoUrl, resolvedUrl, track.title, track.artist, track.durationMs)
                    // Also cache played track in persistent 250 MB LRU disk cache so going back loads instantaneously
                    val appCtxForCache = context.applicationContext
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            OnlineAudioCache.prefetch(appCtxForCache, videoUrl, resolvedUrl, track.durationMs, track.title, track.artist)
                        }
                    }
                    // keep lyrics that may have arrived while the stream was resolving
                    val latest = _queue.value.firstOrNull { it.id == track.id } ?: _currentTrack.value?.takeIf { it.id == track.id }
                    val updated = track.copy(
                        uri = Uri.parse(resolvedUrl),
                        hasLyrics = latest?.hasLyrics ?: track.hasLyrics,
                        lyricsText = latest?.lyricsText ?: track.lyricsText
                    )
                    val updatedQueue = _queue.value.map { if (it.id == track.id) updated else it }
                    _queue.value = updatedQueue
                    if (originalQueue.isNotEmpty()) {
                        originalQueue = originalQueue.map { if (it.id == track.id) updated else it }
                    }
                    if (_currentTrack.value?.id == track.id) {
                        _currentTrack.value = updated
                    }
                    startMediaPlayer(context, updated, startPositionMs)
                } else {
                    _isBuffering.value = false
                    Log.e(TAG, "Failed to resolve stream for ${track.title} after many retries. Skipping to next track in queue...")
                    android.widget.Toast.makeText(context, "Could not load this audio. Skipping...", android.widget.Toast.LENGTH_SHORT).show()
                    skipNext(context)
                }
            }
        }
        return
    }

    // Pre-buffered (already prepared) player for this exact track, if one is waiting.
    val standby: MediaPlayer? =
        if (!seamless && (uriStr.startsWith("file:") || uriStr.startsWith("content:") || track.path.startsWith("/"))) {
            takeStandbyPlayer(track.id)
        } else null
    val player: MediaPlayer = standby ?: MediaPlayer()
    if (!seamless) mediaPlayer = player

    var playbackBegan = false

    fun beginPlayback(mp: MediaPlayer) {
        if (playbackBegan) return
        if (generation != playbackGeneration || token != startToken) {
            runCatching { mp.release() }
            return
        }
        playbackBegan = true
        prepareTimeoutJob?.cancel()
        prepareTimeoutJob = null
        if (seamless && (userExplicitlyPaused || runCatching { previousPlayer?.isPlaying }.getOrNull() == false)) {
            // The user paused while the local copy was being prepared: keep everything as it
            // is (the stream player stays paused); the next start uses the cached file anyway.
            runCatching { mp.release() }
            return
        }
        // Pause was pressed while this song was still loading: get it ready but do not start it.
        val gaplessRunning = (mp === standby) && runCatching { mp.isPlaying }.getOrDefault(false)
        if (!seamless && userExplicitlyPaused && !gaplessRunning) {
            mediaPlayerPrepared = true
            _isBuffering.value = false
            _isPlaying.value = false
            _durationMs.value = mp.duration.toLong().takeIf { it > 0L } ?: track.durationMs
            _currentPositionMs.value = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
            setupAudioEffects(mp.audioSessionId)
            updateNotification(context, track, false, isBuffering = false)
            return
        }
        if (seamless) mediaPlayer = mp
        mediaPlayerPrepared = true
        _isBuffering.value = false
        val dur = mp.duration.toLong().coerceAtLeast(0L)
        _durationMs.value = if (dur > 0L) dur else track.durationMs
        val alreadyGaplessPlaying = (mp === standby) && runCatching { mp.isPlaying }.getOrDefault(false)
        if (!seamless && !alreadyGaplessPlaying) {
            // Mute BEFORE audio effects and mp.start() so AudioFlinger opens the sink silent (zero initial burst).
            startFadePlayer = mp
            try { mp.setVolume(0f, 0f); volumeAppliedTo = mp; volumeApplied = 0f } catch (_: Throwable) {}
        } else if (alreadyGaplessPlaying) {
            applyPlaybackSpeed(_playbackSpeed.value)
        }
        setupAudioEffects(mp.audioSessionId)
        if (!seamless && !alreadyGaplessPlaying) {
            runCatching { activeVolumeShaper?.close() }
            activeVolumeShaper = null
            try { mp.setVolume(0f, 0f); volumeAppliedTo = mp; volumeApplied = 0f } catch (_: Throwable) {}
        }
        if (!alreadyGaplessPlaying) mp.start()
        if (!seamless && !alreadyGaplessPlaying) {
            try { mp.setVolume(0f, 0f); volumeAppliedTo = mp; volumeApplied = 0f } catch (_: Throwable) {}
        }
        // A fresh MediaPlayer always starts at 1.0x; only touch PlaybackParams while still muted if non-1.0x.
        if (!alreadyGaplessPlaying) {
            applySpeedTo(mp, _playbackSpeed.value)
            if (!seamless) {
                try { mp.setVolume(0f, 0f); volumeAppliedTo = mp; volumeApplied = 0f } catch (_: Throwable) {}
            }
        }
        val fadeInDur = if (crossfadeMs > 0L) crossfadeMs else 140L
        if (!seamless && !alreadyGaplessPlaying) fadeInPlayer(mp, durationMs = fadeInDur, preWaitMs = if (crossfadeMs > 0L) 0L else 48L)
        else if (alreadyGaplessPlaying) applyOutputVolume()
        if (seamless) {
            try {
                previousPlayer?.let { old ->
                    if (old.isPlaying) old.stop()
                    old.release()
                }
            } catch (_: Throwable) {}
        }
        _currentPositionMs.value = runCatching { mp.currentPosition.toLong() }.getOrDefault(startPositionMs.coerceAtLeast(0L))
        _isPlaying.value = true
        startProgressTracker()
        updateNotification(context, track, true, isBuffering = false)
        preloadUpcomingOnlineStreams()
        prefetchUpcomingLyrics()
        prepareStandbyForUpcoming(context)
    }

    val onPrepared: (MediaPlayer) -> Unit = prepared@{ mp ->
        if (generation != playbackGeneration || token != startToken) {
            runCatching { mp.release() }
            return@prepared
        }
        val dur = mp.duration.toLong().coerceAtLeast(0L)
        val wantedStart = if (seamless) {
            (runCatching { previousPlayer?.currentPosition?.toLong() }.getOrNull() ?: startPositionMs) + 180L
        } else {
            startPositionMs
        }
        val safeStart = if (wantedStart > 500L) {
            wantedStart.coerceIn(0L, (dur.coerceAtLeast(1L) - 250L).coerceAtLeast(0L))
        } else {
            0L
        }
        if (safeStart > 0L) {
            // Seek FIRST, start on seek-complete: no audible blip from 0:00 when resuming.
            mp.setOnSeekCompleteListener { p ->
                p.setOnSeekCompleteListener(null)
                beginPlayback(p)
            }
            scope.launch {
                delay(2500L)
                if (!playbackBegan) beginPlayback(mp)
            }
            try {
                mp.seekTo(safeStart, MediaPlayer.SEEK_CLOSEST)
            } catch (_: Throwable) {
                beginPlayback(mp)
            }
        } else {
            beginPlayback(mp)
        }
    }

    player.apply {
        try {
            runCatching { setWakeMode(context.applicationContext, PowerManager.PARTIAL_WAKE_LOCK) }
            if (standby == null) {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                if (track.uri != Uri.EMPTY) {
                    setDataSource(context, track.uri)
                } else if (track.path.isNotBlank()) {
                    setDataSource(track.path)
                } else {
                    Log.e(TAG, "No valid URI or path for track: ${track.title}")
                    _isBuffering.value = false
                    if (seamless) runCatching { release() } else skipNext(context)
                    return
                }
            }

            setOnInfoListener { _, what, _ ->
                if (generation != playbackGeneration || token != startToken || !playbackBegan) return@setOnInfoListener true
                when (what) {
                    MediaPlayer.MEDIA_INFO_BUFFERING_START -> {
                        _isBuffering.value = true
                        updateNotification(context, track, playing = true, isBuffering = true)
                    }
                    MediaPlayer.MEDIA_INFO_BUFFERING_END -> {
                        _isBuffering.value = false
                        updateNotification(context, track, playing = true, isBuffering = false)
                    }
                }
                false
            }

            setOnPreparedListener { mp -> onPrepared(mp) }

            setOnCompletionListener { mp ->
                if (generation != playbackGeneration || token != startToken) return@setOnCompletionListener
                mediaPlayerPrepared = false
                _isBuffering.value = false
                val isOnline = track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) ||
                               track.uri.toString().startsWith("http")
                val dur = expectedDurationMs(track, isOnline)
                val pos = runCatching { mp.currentPosition.toLong() }.getOrNull() ?: _currentPositionMs.value

                // Strict requirement: Fix premature termination (e.g. ~70% stopping bug)
                // If an online stream closed or finished before reaching the end of the song (pos < dur - 3000L),
                // it is a network drop / CDN chunk timeout. Reconnect with backoff or advance to next track.
                if (isOnline && dur > 5000L && pos < (dur - 3000L)) {
                    if (lastRetriedTrackId != track.id) {
                        lastRetriedTrackId = track.id
                        trackRetryCount = 0
                    }
                    if (trackRetryCount < 3) {
                        trackRetryCount++
                        val videoUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                        preloadedOnlineStreams.remove(videoUrl)
                        OnlineAudioCache.invalidateStreamUrl(context, videoUrl)
                        com.example.util.OnlineMusicService.resetNetworkState()
                        Log.w(TAG, "Online audio stream ended prematurely at $pos ms / $dur ms. Re-connecting attempt $trackRetryCount of 3...")
                        _isBuffering.value = true
                        updateNotification(context, track, playing = true, isBuffering = true)
                        scope.launch {
                            delay(300L * trackRetryCount)
                            startMediaPlayer(context, track.copy(uri = Uri.EMPTY), startPositionMs = pos)
                        }
                    } else {
                        Log.w(TAG, "Premature completion retries exhausted for ${track.title}. Auto-advancing to next track.")
                        trackRetryCount = 0
                        handleTrackCompletion(context)
                    }
                } else {
                    trackRetryCount = 0
                    handleTrackCompletion(context)
                }
            }

            setOnErrorListener { failedPlayer, what, extra ->
                if (generation != playbackGeneration || token != startToken) return@setOnErrorListener true
                Log.e(TAG, "MediaPlayer error: what=$what, extra=$extra")
                if (seamless && !playbackBegan) {
                    // The local copy could not be played: drop it, keep playing the stream.
                    runCatching { failedPlayer.release() }
                    if (uriStr.startsWith("file:")) {
                        OnlineAudioCache.delete(context, track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX))
                    }
                    return@setOnErrorListener true
                }
                mediaPlayerPrepared = false
                val isOnline = track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) ||
                               track.uri.toString().startsWith("http")
                if (isOnline) {
                    val pos = _currentPositionMs.value
                    val dur = expectedDurationMs(track, true)
                    // A corrupt cached file must never be replayed: drop it so the retry streams again.
                    if (track.uri.toString().startsWith("file:")) {
                        OnlineAudioCache.delete(context, track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX))
                    }
                    // If stream errored before reaching 100% completion, reconnect and resume with backoff
                    if (dur <= 0L || pos < (dur - 3000L)) {
                        if (lastRetriedTrackId != track.id) {
                            lastRetriedTrackId = track.id
                            trackRetryCount = 0
                        }
                        if (trackRetryCount < 20) {
                            trackRetryCount++
                            val videoUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                            preloadedOnlineStreams.remove(videoUrl)
                            OnlineAudioCache.invalidateStreamUrl(context, videoUrl)
                            com.example.util.OnlineMusicService.resetNetworkState()
                            Log.w(TAG, "Online audio stream error at $pos ms / $dur ms. Re-connecting attempt $trackRetryCount/20...")
                            _isBuffering.value = true
                            updateNotification(context, track, playing = true, isBuffering = true)
                            scope.launch {
                                delay(minOf(400L * trackRetryCount, 4000L))
                                startMediaPlayer(context, track.copy(uri = Uri.EMPTY), startPositionMs = pos)
                            }
                            return@setOnErrorListener true
                        } else {
                            Log.e(TAG, "Online stream error retries exhausted. Auto-skipping to next track in playlist.")
                            trackRetryCount = 0
                            _isBuffering.value = false
                            scope.launch(Dispatchers.Main) {
                                android.widget.Toast.makeText(context, "Playback error. Skipping to next track...", android.widget.Toast.LENGTH_SHORT).show()
                                skipNext(context)
                            }
                            return@setOnErrorListener true
                        }
                    }
                }
                _isBuffering.value = false
                _isPlaying.value = false
                stopProgressTracker()
                updateNotification(context, track, false)
                // If error occurs, auto-skip to next track so player never gets permanently stuck
                scope.launch(Dispatchers.Main) {
                    skipNext(context)
                }
                true
            }

            if (standby != null) {
                try { standby.setVolume(0f, 0f) } catch (_: Throwable) {}
                onPrepared(this)
            } else {
                try { setVolume(0f, 0f) } catch (_: Throwable) {}
                prepareAsync()
                if (isOnlineTrack && !seamless) {
                    prepareTimeoutJob?.cancel()
                    prepareTimeoutJob = scope.launch {
                        delay(5_000L)
                        if (generation != playbackGeneration || token != startToken || playbackBegan) return@launch
                        Log.w(TAG, "MediaPlayer prepareAsync timed out for ${track.title}; resetting network & retrying")
                        runCatching { player.setOnErrorListener(null); player.setOnPreparedListener(null); player.reset(); player.release() }
                        if (mediaPlayer === player) mediaPlayer = null
                        val videoUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                        preloadedOnlineStreams.remove(videoUrl)
                        OnlineAudioCache.invalidateStreamUrl(context, videoUrl)
                        com.example.util.OnlineMusicService.resetNetworkState()
                        if (lastRetriedTrackId != track.id) {
                            lastRetriedTrackId = track.id
                            trackRetryCount = 0
                        }
                        if (trackRetryCount < 20) {
                            trackRetryCount++
                            startMediaPlayer(context, track.copy(uri = Uri.EMPTY), startPositionMs = _currentPositionMs.value)
                        } else {
                            trackRetryCount = 0
                            _isBuffering.value = false
                            skipNext(context)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting up MediaPlayer: ${e.message}", e)
            if (seamless) {
                // Keep the current (streaming) player untouched; just discard the failed copy.
                runCatching { release() }
            } else {
                mediaPlayerPrepared = false
                _isBuffering.value = false
                _isPlaying.value = false
                scope.launch(Dispatchers.Main) {
                    skipNext(context)
                }
            }
        }
    }
}

/**
 * Duration that decides whether a track really finished. For online tracks the catalogue
 * duration is trusted when it is longer than what the stream reports, so a truncated CDN
 * stream can never be mistaken for the end of the song (no auto-advance before the end).
 */
internal fun AudioPlaybackManager.expectedDurationMs(track: AudioTrackItem, isOnline: Boolean): Long {
    val playerDur = _durationMs.value.takeIf { it > 0L } ?: track.durationMs
    if (!isOnline || track.durationMs <= 5000L) return playerDur
    // A complete local file knows its own length; only a live stream can be truncated.
    if (track.uri.toString().startsWith("file:")) return playerDur
    return maxOf(playerDur, track.durationMs)
}

/** The online track [offset] places after the current one, exactly as skipNext() will pick it. */
internal fun AudioPlaybackManager.upcomingOnlineTrack(offset: Int): AudioTrackItem? {
    if (_repeatMode.value == AudioRepeatMode.ONE) return null
    val q = _queue.value
    if (q.size < 2) return null
    val idx = _currentIndex.value
    val i = idx + offset
    val candidate = q.getOrNull(i)
        ?: if (_repeatMode.value == AudioRepeatMode.ALL) q[i % q.size] else null
    return candidate?.takeIf {
        it.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) &&
            it.id != _currentTrack.value?.id
    }
}

// ---------------------------------------------------------------------------------------
// Standby player: the NEXT online track, pre-prepared for streaming, so the
// switch at the end of the current song only has to call start().
// ---------------------------------------------------------------------------------------
internal fun AudioPlaybackManager.standbyMatches(trackId: Long): Boolean =
    standbyPlayer != null && standbyPrepared && standbyTrackId == trackId

internal fun AudioPlaybackManager.takeStandbyPlayer(trackId: Long): MediaPlayer? {
    val p = standbyPlayer
    if (p != null && standbyPrepared && standbyTrackId == trackId) {
        standbyPlayer = null
        standbyTrackId = null
        standbyPrepared = false
        runCatching {
            if (!p.isPlaying) p.setVolume(0f, 0f)
        }
        return p
    }
    return null
}

internal fun AudioPlaybackManager.releaseStandby() {
    val p = standbyPlayer
    standbyPlayer = null
    standbyTrackId = null
    standbyPrepared = false
    if (p != null) {
        try { p.setOnPreparedListener(null) } catch (_: Throwable) {}
        try { p.setOnErrorListener(null) } catch (_: Throwable) {}
        try { p.release() } catch (_: Throwable) {}
    }
}

/** Main thread only. Prepares a standby player for the next track (cached online or local) for instant/gapless transition. */
internal fun AudioPlaybackManager.prepareStandbyForUpcoming(context: Context) {
    if (!mediaPlayerPrepared) return
    val next = upcomingTrack(1)
    if (next == null) {
        releaseStandby()
        return
    }
    if (standbyPlayer != null && standbyTrackId == next.id) {
        if (standbyPrepared) attachGaplessIfEnabled(context, next)
        return
    }
    val isOnline = next.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
    val localFile = if (isOnline) {
        val videoUrl = next.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
        OnlineAudioCache.cachedFile(context, videoUrl)
    } else null
    if (isOnline && localFile == null) {
        releaseStandby()
        return
    }
    releaseStandby()
    val mp = MediaPlayer()
    try {
        runCatching { mp.setWakeMode(context.applicationContext, PowerManager.PARTIAL_WAKE_LOCK) }
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build()
        )
        if (localFile != null) {
            mp.setDataSource(localFile.absolutePath)
        } else if (next.uri != Uri.EMPTY) {
            mp.setDataSource(context, next.uri)
        } else if (next.path.isNotBlank()) {
            mp.setDataSource(next.path)
        } else {
            runCatching { mp.release() }
            return
        }
        try { mp.setVolume(0f, 0f) } catch (_: Throwable) {}
        standbyPlayer = mp
        standbyTrackId = next.id
        standbyPrepared = false
        mp.setOnPreparedListener { p ->
            if (standbyPlayer === p) {
                standbyPrepared = true
                attachGaplessIfEnabled(context, next)
            } else {
                runCatching { p.release() }
            }
        }
        mp.setOnErrorListener { p, _, _ ->
            if (standbyPlayer === p) {
                if (isOnline) {
                    OnlineAudioCache.delete(context, next.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX))
                }
                releaseStandby()
            } else {
                runCatching { p.release() }
            }
            true
        }
        mp.prepareAsync()
    } catch (t: Throwable) {
        Log.w(TAG, "Standby prepare failed: ${t.message}")
        if (standbyPlayer === mp) releaseStandby() else runCatching { mp.release() }
    }
}

internal fun AudioPlaybackManager.upcomingTrack(offset: Int): AudioTrackItem? {
    if (_repeatMode.value == AudioRepeatMode.ONE) return null
    val q = _queue.value
    if (q.size < 2) return null
    val idx = _currentIndex.value
    val i = idx + offset
    val candidate = q.getOrNull(i)
        ?: if (_repeatMode.value == AudioRepeatMode.ALL) q[i % q.size] else null
    return candidate?.takeIf { it.id != _currentTrack.value?.id }
}

internal fun AudioPlaybackManager.attachGaplessIfEnabled(context: Context, next: AudioTrackItem) {
    val current = mediaPlayer ?: return
    val sp = standbyPlayer ?: return
    if (!mediaPlayerPrepared || !standbyPrepared || standbyTrackId != next.id) return
    if (_repeatMode.value == AudioRepeatMode.ONE || _loopPointA.value != null) return
    // When custom DSP (EQ / BassBoost / Virtualizer) is active, transitioning on a new session via
    // setNextMediaPlayer bypasses DSP for the initial buffer; keeping standby ready without chaining
    // ensures DSP attaches cleanly before the first sample while keeping switches near-instant.
    if (hasActiveEqualizerBands() || hasActiveBassBoost() || isHeadphoneSurroundEnabled) return
    val settings = runCatching { com.example.ui.state.SettingsPreferencesManager.loadSettings(context) }.getOrNull() ?: return
    if (settings.gaplessPlaybackEnabled && settings.crossfadeDurationSec == 0 && gaplessAttachedTrackId != next.id) {
        runCatching {
            val vol = targetOutputVolume()
            sp.setVolume(vol, vol)
            current.setNextMediaPlayer(sp)
            gaplessAttachedTrackId = next.id
        }
    }
}

internal fun AudioPlaybackManager.preloadUpcomingOnlineStreams() {
    streamPreloadJob?.cancel()
    val queueSnapshot = _queue.value
    val currentIndexSnapshot = _currentIndex.value
    if (queueSnapshot.isEmpty()) return

    val upcoming = (1..3).mapNotNull { offset ->
        queueSnapshot.getOrNull(currentIndexSnapshot + offset)
            ?: if (_repeatMode.value == AudioRepeatMode.ALL && queueSnapshot.isNotEmpty()) {
                queueSnapshot.getOrNull((currentIndexSnapshot + offset) % queueSnapshot.size)
            } else null
    }.filter { it.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) }
        .distinctBy { it.path }

    if (upcoming.isEmpty()) return

    val appCtx = applicationContext
    // the rolling window: the playing track + the next three stay in the cache, everything older is dropped
    if (appCtx != null) {
        val keep = upcoming.map { it.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) } +
            listOfNotNull(_currentTrack.value?.path?.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX))
        OnlineAudioCache.retainOnly(appCtx, keep)
    }

    streamPreloadJob = scope.launch(Dispatchers.IO) {
        // 1) thumbnails and stream links of all three first (cheap), 2) then the audio data one after the other
        for (track in upcoming) {
            // Prefetch high-resolution thumbnail so Next button shows image instantly
            if (!track.thumbnailUrl.isNullOrBlank()) {
                try {
                    com.example.ui.components.loadRemoteAudioThumbnail(track.thumbnailUrl, 384)
                    com.example.ui.components.loadRemoteAudioThumbnail(track.thumbnailUrl, 800)
                } catch (_: Throwable) {}
            }
            val videoUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
            if (videoUrl.isBlank() || preloadedOnlineStreams.containsKey(videoUrl)) continue
            val resolved = (appCtx?.let { OnlineAudioCache.cachedStreamUrl(it, videoUrl) })
                ?: com.example.util.OnlineMusicService.resolveStreamUrl(videoUrl, track.title, track.artist)
            if (!resolved.isNullOrBlank()) {
                preloadedOnlineStreams[videoUrl] = resolved
                if (appCtx != null) {
                    OnlineAudioCache.recordStreamUrl(appCtx, videoUrl, resolved, track.title, track.artist, track.durationMs)
                }
                withContext(Dispatchers.Main) {
                    val latestInQueue = _queue.value.firstOrNull { it.id == track.id }
                    if (latestInQueue != null) {
                        val updated = latestInQueue.copy(uri = Uri.parse(resolved))
                        _queue.value = _queue.value.map { if (it.id == track.id) updated else it }
                        if (originalQueue.isNotEmpty()) {
                            originalQueue = originalQueue.map { if (it.id == track.id) updated else it }
                        }
                    }
                }
            }
        }
        if (appCtx == null) return@launch
        for (track in upcoming) {
            val videoUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
            val link = preloadedOnlineStreams[videoUrl] ?: continue
            val ok = try {
                OnlineAudioCache.prefetch(appCtx, videoUrl, link, track.durationMs, track.title, track.artist)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) { false }
            if (ok) {
                // the next track now has its data: its standby player can be prepared (switch without buffering)
                withContext(Dispatchers.Main) { runCatching { prepareStandbyForUpcoming(appCtx) } }
            }
        }
    }
}

internal fun AudioPlaybackManager.updateNotification(
    context: Context?,
    track: AudioTrackItem? = _currentTrack.value,
    playing: Boolean = _isPlaying.value,
    isBuffering: Boolean = _isBuffering.value
) {
    val targetContext = context ?: applicationContext ?: return
    AudioNotificationManager.showOrUpdateNotification(
        context = targetContext,
        track = track,
        isPlaying = playing,
        positionMs = _currentPositionMs.value,
        durationMs = _durationMs.value,
        playbackSpeed = _playbackSpeed.value,
        isBuffering = isBuffering
    )
    runCatching { com.example.system.widgets.MusicPlayerAppWidgetProvider.updateAll(targetContext) }
}

internal fun AudioPlaybackManager.handleTrackCompletion(context: Context) {
    val current = _currentTrack.value
    if (current != null) {
        val isOnline = current.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) ||
                       current.uri.toString().startsWith("http")
        val dur = _durationMs.value.takeIf { it > 0L } ?: current.durationMs
        val pos = _currentPositionMs.value
        // Only switch tracks upon 100% completion
        if (isOnline && dur > 5000L && pos < (dur - 3000L)) {
            val videoUrl = current.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
            preloadedOnlineStreams.remove(videoUrl)
            Log.w(TAG, "handleTrackCompletion invoked prematurely at $pos ms of $dur ms (~${((pos.toFloat()/dur)*100).toInt()}%). Resuming stream...")
            _isBuffering.value = true
            scope.launch {
                delay(200L)
                startMediaPlayer(context, current.copy(uri = Uri.EMPTY), startPositionMs = pos)
            }
            return
        }
    }
    when (_repeatMode.value) {
        AudioRepeatMode.ONE -> {
            seekTo(0L)
            mediaPlayer?.start()
            _isPlaying.value = true
            updateNotification(context, _currentTrack.value, true)
        }
        AudioRepeatMode.ALL -> {
            skipNext(context)
        }
        AudioRepeatMode.OFF -> {
            val q = _queue.value
            val cur = _currentIndex.value
            if (cur < q.size - 1) {
                skipNext(context)
            } else {
                _isPlaying.value = false
                seekTo(0L)
                stopProgressTracker()
                updateNotification(context, _currentTrack.value, false)
            }
        }
    }
}
