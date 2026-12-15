package com.example.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Log
import com.example.ui.screens.AudioTrackItem
import com.example.domain.lyrics.Lyrics
import com.example.domain.lyrics.LyricsProvider
import com.example.domain.lyrics.LyricsSourceType
import com.example.utils.media.LyricsUtils
import com.example.util.LyricsTextCodec
import com.example.util.OnlineLyricsService
import com.example.util.OnlineTrackVideoIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/**
 * Lyrics loading, caching, provider search, live edit sync & look-ahead prefetch extensions for [AudioPlaybackManager].
 * Feature: Audio playback queue engine (`AudioPlaybackManager`).
 * Entry point: `audio/AudioQueuePlaybackCore.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
internal fun AudioPlaybackManager.setLyricsForCurrentTrackImpl(lyrics: String) {
    val cur = _currentTrack.value ?: return
    val hasL = lyrics.isNotBlank()
    val updated = cur.copy(hasLyrics = hasL, lyricsText = lyrics)
    _currentTrack.value = updated
    val parsed = LyricsUtils.parseLyrics(lyrics, LyricsSourceType.LOCAL)
    if (parsed.isValid()) embeddedLyricsByPath[cur.path] = parsed else embeddedLyricsByPath.remove(cur.path)
    _lyricsModel.value = parsed.takeIf { it.isValid() }
    _lyricsSourceType.value = LyricsSourceType.LOCAL
    _activeLyricsProvider.value = null

    // Update in queue
    val currentQ = _queue.value.map { if (it.id == cur.id) updated else it }
    _queue.value = currentQ
    if (originalQueue.isNotEmpty()) {
        originalQueue = originalQueue.map { if (it.id == cur.id) updated else it }
    }
}

internal fun AudioPlaybackManager.applyEditedTrackMetadataImpl(
    context: Context,
    trackId: Long,
    title: String,
    artist: String,
    album: String,
    lyricsText: String
) {
    applyTrackUpdate(trackId) { t ->
        t.copy(
            title = title.ifBlank { t.title },
            artist = artist.ifBlank { t.artist },
            album = album.ifBlank { t.album },
            hasLyrics = lyricsText.isNotBlank() || t.hasLyrics,
            lyricsText = lyricsText.ifBlank { t.lyricsText }
        )
    }
    val updated = _currentTrack.value
    if (updated != null && updated.id == trackId) {
        if (lyricsText.isNotBlank()) {
            applyEditedLyrics(updated, lyricsText)
        }
        updateNotification(context, updated, _isPlaying.value, _isBuffering.value)
    }
}

internal fun AudioPlaybackManager.applyEditedLyricsImpl(track: AudioTrackItem, lrcText: String) {
    val parsed = LyricsUtils.parseLyrics(lrcText, LyricsSourceType.LOCAL)
    if (parsed.isValid()) {
        embeddedLyricsByPath[track.path] = parsed
        onlineLyricsByPath.remove(track.path)
        if (_currentTrack.value?.id == track.id) {
            _lyricsModel.value = parsed
            _lyricsSourceType.value = LyricsSourceType.LOCAL
        }
    }
    applyTrackUpdate(track.id) { t ->
        t.copy(hasLyrics = lrcText.isNotBlank(), lyricsText = lrcText)
    }
}

/**
 * Lyrics pipeline for local and online tracks:
 *  1. companion .lrc, embedded tags, companion .txt via the existing Viaura extractor
 *  2. when needed (or explicitly requested), MpvRx's full provider race and matcher
 *
 * Results are applied by track id via applyTrackUpdate so a late result cannot replace a newer
 * queue/current-track copy. Embedded/imported text remains in lyricsText when online lyrics
 * are explicitly previewed; the active structured model switches independently.
 */

internal fun AudioPlaybackManager.loadLyricsForImpl(
    context: Context,
    track: AudioTrackItem,
    forceOnline: Boolean = false,
    provider: LyricsProvider? = preferredLyricsProvider,
) {
    val appContext = context.applicationContext
    lyricsJob?.cancel()
    val isOnlineTrack = track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
    _isFetchingLyrics.value = false

    val embeddedSeed = embeddedLyricsByPath[track.path] ?:
        track.lyricsText.takeIf { it.isNotBlank() }?.let {
            LyricsUtils.parseLyrics(it, LyricsSourceType.LOCAL).takeIf(Lyrics::isValid)
        }
    if (embeddedSeed != null) embeddedLyricsByPath.putIfAbsent(track.path, embeddedSeed)
    val onlineSeed = onlineLyricsByPath[track.path]
    val initialModel = when {
        embeddedSeed?.isValid() == true -> embeddedSeed
        onlineSeed?.isValid() == true -> onlineSeed
        else -> null
    }
    val usingOnlineSeed = onlineSeed != null && initialModel === onlineSeed
    if (_currentTrack.value?.id == track.id) {
        _lyricsModel.value = initialModel
        _activeLyricsProvider.value = if (usingOnlineSeed) onlineProviderByPath[track.path] else null
        _lyricsSourceType.value = if (usingOnlineSeed) LyricsSourceType.ONLINE else (initialModel?.sourceType ?: LyricsSourceType.LOCAL)
    }

    // Lyrics for this track were already looked up in the background while the previous tracks played:
    // show them instantly instead of searching again (a normal search still runs when nothing was found).
    if (!forceOnline && lyricsPrefetched.contains(track.path)) {
        val ready = onlineSeed?.takeIf { it.isValid() } ?: embeddedSeed?.takeIf { it.isValid() }
        if (ready != null) {
            if (_currentTrack.value?.id == track.id) {
                val isOnlineLyrics = ready === onlineSeed
                _lyricsModel.value = ready
                _activeLyricsProvider.value = if (isOnlineLyrics) onlineProviderByPath[track.path] else null
                _lyricsSourceType.value = if (isOnlineLyrics) LyricsSourceType.ONLINE else ready.sourceType
            }
            return
        }
    }

    lyricsJob = scope.launch(Dispatchers.IO) {
        try {
            var title = track.title
            var artist = track.artist
            var durationMs = track.durationMs
            var album = track.album
            var hasLyrics = track.hasLyrics && track.lyricsText.isNotBlank()

            if (!isOnlineTrack && !forceOnline) {
                try {
                    val extracted = AudioMetadataExtractor.extractFullMetadata(appContext, track)
                    extracted.title?.let { title = it }
                    extracted.artist?.let { artist = it }
                    if (extracted.durationMs > 0L) durationMs = extracted.durationMs
                    extracted.album?.let { album = it }
                    val found = extracted.lyrics
                    if (!found.isNullOrBlank()) {
                        val parsed = LyricsUtils.parseLyrics(found, LyricsSourceType.LOCAL)
                        if (parsed.isValid()) embeddedLyricsByPath[track.path] = parsed
                    }
                    withContext(Dispatchers.Main) {
                        applyTrackUpdate(track.id) { t ->
                            t.copy(
                                title = extracted.title ?: t.title,
                                artist = extracted.artist ?: t.artist,
                                album = extracted.album ?: t.album,
                                durationMs = if (extracted.durationMs > 0L) extracted.durationMs else t.durationMs,
                                hasLyrics = if (!found.isNullOrBlank()) true else t.hasLyrics,
                                lyricsText = if (!found.isNullOrBlank()) found else t.lyricsText
                            )
                        }
                        if (_currentTrack.value?.id == track.id && onlineLyricsByPath[track.path] == null) {
                            val parsed = found?.let { LyricsUtils.parseLyrics(it, LyricsSourceType.LOCAL) }
                            if (parsed?.isValid() == true) {
                                _lyricsModel.value = parsed
                                _lyricsSourceType.value = parsed.sourceType
                                _activeLyricsProvider.value = null
                            }
                        }
                    }
                    if (!found.isNullOrBlank()) hasLyrics = true
                } catch (e: Exception) {
                    Log.d("Lyrics", "Local metadata extraction failed quietly: ${e.message}")
                }
            }

            // Properly timestamped sidecar/embedded lyrics win immediately. Plain embedded
            // text has no word clock, though, so try the provider race for a timestamped match
            // while retaining the local copy as a graceful offline fallback.
            val localTimedLyrics = (embeddedLyricsByPath[track.path] ?: embeddedSeed)
                ?.synced?.isNotEmpty() == true
            if (hasLyrics && !forceOnline && localTimedLyrics) return@launch
            if (hasLyrics && !forceOnline) {
                Log.d("Lyrics", "Local lyrics have no timestamps; looking for a synced provider match")
            }
            if (!forceOnline && !OnlineLyricsService.isAutoFetchEnabled(appContext)) {
                Log.d("Lyrics", "Automatic online lyrics fetching is disabled")
                return@launch
            }
            if (_currentTrack.value?.id != track.id) return@launch
            withContext(Dispatchers.Main) { _isFetchingLyrics.value = true }

            val result = OnlineLyricsService.fetch(
                context = appContext,
                title = title,
                artist = artist,
                durationMs = durationMs,
                album = album.takeIf { it.isNotBlank() },
                videoId = OnlineTrackVideoIds.from(track.path),
                mediaPath = track.path,
                provider = provider,
                // Prefer the per-provider cache when switching sources; a missing cache entry
                // still triggers the network lookup inside LyricsRepository.
                forceRefresh = false,
                forceOnline = forceOnline,
            )
            val online = result.lyrics?.takeIf { it.isValid() }
            if (online != null) {
                val remote = online.copy(areFromRemote = true, sourceType = LyricsSourceType.ONLINE)
                onlineLyricsByPath[track.path] = remote
                result.provider?.let { onlineProviderByPath[track.path] = it }
                val text = LyricsTextCodec.toLrc(remote)
                withContext(Dispatchers.Main) {
                    applyTrackUpdate(track.id) { t ->
                        // Do not erase a good embedded/sidecar/imported copy just because the
                        // user also asked to preview an online source.
                        if (t.lyricsText.isBlank() || !t.hasLyrics) {
                            t.copy(hasLyrics = true, lyricsText = text)
                        } else {
                            t
                        }
                    }
                    if (_currentTrack.value?.id == track.id) {
                        _lyricsModel.value = remote
                        _activeLyricsProvider.value = result.provider
                        _lyricsSourceType.value = LyricsSourceType.ONLINE
                    }
                }
            } else {
                // The repository may discover lyrics via MediaMetadataRetriever even when the
                // library extractor did not expose them. Preserve that local result instead of
                // mistaking it for a failed online search and leaving the panel empty.
                val local = result.embeddedLyrics?.takeIf { it.isValid() }
                if (local != null) {
                    val embedded = local.copy(areFromRemote = false, sourceType = result.selectedSource)
                    embeddedLyricsByPath[track.path] = embedded
                    val text = LyricsTextCodec.toLrc(embedded)
                    withContext(Dispatchers.Main) {
                        applyTrackUpdate(track.id) { t ->
                            if (t.lyricsText.isBlank() || !t.hasLyrics) t.copy(hasLyrics = true, lyricsText = text) else t
                        }
                        if (_currentTrack.value?.id == track.id) {
                            _lyricsModel.value = embedded
                            _activeLyricsProvider.value = null
                            _lyricsSourceType.value = embedded.sourceType
                        }
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d("Lyrics", "Lyrics lookup failed quietly: ${e.message}")
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                if (_currentTrack.value?.id == track.id) _isFetchingLyrics.value = false
            }
        }
    }
}

/** Switch the displayed model without overwriting the underlying library lyrics string. */
internal fun AudioPlaybackManager.selectLyricsSourceImpl(sourceType: LyricsSourceType) {
    val cur = _currentTrack.value ?: return
    val path = cur.path
    val chosen = when (sourceType) {
        LyricsSourceType.ONLINE -> onlineLyricsByPath[path]
        LyricsSourceType.EMBEDDED, LyricsSourceType.LOCAL -> embeddedLyricsByPath[path]
            ?: cur.lyricsText.takeIf { it.isNotBlank() }?.let {
                LyricsUtils.parseLyrics(it, sourceType).takeIf(Lyrics::isValid)
            }
    }
    if (chosen != null && chosen.isValid()) {
        if (sourceType == LyricsSourceType.EMBEDDED || sourceType == LyricsSourceType.LOCAL) {
            embeddedLyricsByPath[path] = chosen
            _activeLyricsProvider.value = null
        } else {
            _activeLyricsProvider.value = onlineProviderByPath[path]
        }
        _lyricsModel.value = chosen.copy(sourceType = sourceType)
        _lyricsSourceType.value = sourceType
        applicationContext?.let { ctx -> runCatching { com.example.system.widgets.MusicPlayerAppWidgetProvider.updateLyricTick(ctx) } }
    }
}

// ---------------------------------------------------------------------------------------
// Lyrics prefetch: the lyrics of the next two tracks are searched in the background while the
// current track plays, so they are already there (no network wait) when the track starts.
// ---------------------------------------------------------------------------------------

internal fun AudioPlaybackManager.prefetchUpcomingLyricsImpl(count: Int = 3) {
    val ctx = applicationContext ?: return
    val q = _queue.value
    if (q.size < 2 || _repeatMode.value == AudioRepeatMode.ONE) return
    val cur = _currentIndex.value
    val curId = _currentTrack.value?.id
    val upcoming = (1..count).mapNotNull { off ->
        q.getOrNull(cur + off)
            ?: if (_repeatMode.value == AudioRepeatMode.ALL) q[(cur + off) % q.size] else null
    }.filter { it.id != curId }
        .distinctBy { it.path }
        .filter { it.path !in lyricsPrefetchTried }
    if (upcoming.isEmpty()) return
    if (lyricsPrefetchTried.size > 300) { lyricsPrefetchTried.clear(); lyricsPrefetched.clear() }

    lyricsPrefetchJob?.cancel()
    lyricsPrefetchJob = scope.launch(Dispatchers.IO) {
        for (track in upcoming) {
            try {
                prefetchLyricsFor(ctx, track)
                lyricsPrefetchTried.add(track.path)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d("Lyrics", "Lyrics prefetch failed quietly: ${e.message}")
            }
        }
    }
}

/** Same lookup as [loadLyricsFor] but silent: it only fills the caches / queue copy, never the current-track UI state. */
internal suspend fun AudioPlaybackManager.prefetchLyricsForImpl(context: Context, track: AudioTrackItem) {
    val isOnlineTrack = track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
    var title = track.title
    var artist = track.artist
    var durationMs = track.durationMs
    var album = track.album
    var found = false

    if (!isOnlineTrack) {
        val extracted = AudioMetadataExtractor.extractFullMetadata(context, track)
        extracted.title?.let { title = it }
        extracted.artist?.let { artist = it }
        if (extracted.durationMs > 0L) durationMs = extracted.durationMs
        extracted.album?.let { album = it }
        val text = extracted.lyrics
        if (!text.isNullOrBlank()) {
            val parsed = LyricsUtils.parseLyrics(text, LyricsSourceType.LOCAL)
            if (parsed.isValid()) {
                embeddedLyricsByPath[track.path] = parsed
                found = true
                withContext(Dispatchers.Main) {
                    applyTrackUpdate(track.id) { t ->
                        t.copy(hasLyrics = true, lyricsText = text)
                    }
                }
            }
        }
        if (embeddedLyricsByPath[track.path]?.synced?.isNotEmpty() == true) {
            lyricsPrefetched.add(track.path)
            return
        }
    }

    if (!OnlineLyricsService.isAutoFetchEnabled(context)) {
        if (found) lyricsPrefetched.add(track.path)
        return
    }
    val result = OnlineLyricsService.fetch(
        context = context,
        title = title,
        artist = artist,
        durationMs = durationMs,
        album = album.takeIf { it.isNotBlank() },
        videoId = OnlineTrackVideoIds.from(track.path),
        mediaPath = track.path,
        provider = preferredLyricsProvider,
        forceRefresh = false,
        forceOnline = false,
    )
    val online = result.lyrics?.takeIf { it.isValid() }
    if (online != null) {
        val remote = online.copy(areFromRemote = true, sourceType = LyricsSourceType.ONLINE)
        onlineLyricsByPath[track.path] = remote
        result.provider?.let { onlineProviderByPath[track.path] = it }
        val text = LyricsTextCodec.toLrc(remote)
        withContext(Dispatchers.Main) {
            applyTrackUpdate(track.id) { t ->
                if (t.lyricsText.isBlank() || !t.hasLyrics) t.copy(hasLyrics = true, lyricsText = text) else t
            }
        }
        lyricsPrefetched.add(track.path)
    } else {
        val local = result.embeddedLyrics?.takeIf { it.isValid() }
        if (local != null) {
            val embedded = local.copy(areFromRemote = false, sourceType = result.selectedSource)
            embeddedLyricsByPath[track.path] = embedded
            val text = LyricsTextCodec.toLrc(embedded)
            withContext(Dispatchers.Main) {
                applyTrackUpdate(track.id) { t ->
                    if (t.lyricsText.isBlank() || !t.hasLyrics) t.copy(hasLyrics = true, lyricsText = text) else t
                }
            }
            lyricsPrefetched.add(track.path)
        } else if (found) {
            lyricsPrefetched.add(track.path)
        }
    }
}

/**
 * Resolve the next three online queue items and prefetch their thumbnails in the background
 * so that track changes and Dynamic Island updates are instantaneous.
 */
