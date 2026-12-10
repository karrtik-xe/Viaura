package com.example.player

import android.content.ContentUris
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.VolumeShaper
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log
import com.example.ui.screens.AudioTrackItem
import com.example.domain.lyrics.Lyrics
import com.example.domain.lyrics.LyricsProvider
import com.example.domain.lyrics.LyricsSourceType
import com.example.utils.media.LyricsUtils
import com.example.util.LyricsTextCodec
import com.example.util.OnlineLyricsService
import com.example.util.OnlineTrackVideoIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import com.example.util.AudioPlaybackHistoryManager

enum class AudioRepeatMode(val label: String) {
    OFF("Off"),
    ALL("Repeat All"),
    ONE("Repeat One")
}

/**
 * Global Singleton Audio Playback Engine for the entire application.
 * Manages background playback, queue management, seeking, shuffle, repeat,
 * playback speed, and synchronized state between Full-Screen and Minimized Player.
 */
object AudioPlaybackManager {
    private const val TAG = "AudioPlaybackManager"
    /** How many upcoming online tracks are cached in the background while the current one plays. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null

    // ONE listener object for the whole life of the player. A new listener per request makes the system treat every
    // request as a different client: the previous one then receives AUDIOFOCUS_LOSS and pauses the track that has just
    // started (a random cut right after tapping next / a new song).
    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change -> handleAudioFocusChange(change) }
    @Volatile private var audioFocusHeld: Boolean = false
    // Short sounds (notification, navigation prompt) only lower the music instead of pausing it.
    @Volatile private var duckedForFocus: Boolean = false
    private var volumeAppliedTo: MediaPlayer? = null
    private var volumeApplied: Float = -1f
    private var applicationContext: Context? = null

    // Real-Time Hardware-Accelerated Audio Effects (Zero-glitch live equalizer)
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var virtualizer: Virtualizer? = null
    private var activeAudioSessionId: Int = 0
    private var activeVolumeShaper: VolumeShaper? = null
    private var retiringFadeJob: Job? = null
    private var retiringPlayerRef: MediaPlayer? = null
    private var retiringEffectsRef: List<android.media.audiofx.AudioEffect>? = null

    private var isEqEnabled: Boolean = true
    private var eqGain60: Float = 0f
    private var eqGain230: Float = 0f
    private var eqGain910: Float = 0f
    private var eqGain3600: Float = 0f
    private var eqGain14000: Float = 0f
    private var eqUse10Band: Boolean = false
    private var eqGains10: FloatArray = FloatArray(10)
    private var eqVolumeBoostDb: Float = 0f
    private var isHeadphoneSurroundEnabled: Boolean = false

    private var gaplessAttachedTrackId: Long? = null
    private var crossfadeTriggeredGeneration: Long = -1L
    private var eqLoadedOnce: Boolean = false

    // State Flows
    private val _currentTrack = MutableStateFlow<AudioTrackItem?>(null)
    val currentTrack = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering = _isBuffering.asStateFlow()

    // True while lyrics for the current track are being searched (embedded / .lrc / online).
    private val _isFetchingLyrics = MutableStateFlow(false)
    val isFetchingLyrics = _isFetchingLyrics.asStateFlow()

    private val _lyricsModel = MutableStateFlow<Lyrics?>(null)
    val lyricsModel = _lyricsModel.asStateFlow()

    private val _activeLyricsProvider = MutableStateFlow<LyricsProvider?>(null)
    val activeLyricsProvider = _activeLyricsProvider.asStateFlow()

    private val _lyricsSourceType = MutableStateFlow(LyricsSourceType.LOCAL)
    val lyricsSourceType = _lyricsSourceType.asStateFlow()

    private val _audioVolumeLimit = MutableStateFlow(100)
    val audioVolumeLimit = _audioVolumeLimit.asStateFlow()
    @Volatile private var volumeLimitLoaded = false

    fun loadAudioVolumeLimit(context: Context) {
        if (volumeLimitLoaded) return
        volumeLimitLoaded = true
        try {
            val saved = context.applicationContext
                .getSharedPreferences("viaura_audio_prefs", Context.MODE_PRIVATE)
                .getInt("audio_volume_limit", 100)
                .coerceIn(10, 100)
            _audioVolumeLimit.value = saved
        } catch (_: Throwable) {}
    }

    fun setAudioVolumeLimit(context: Context, percent: Int) {
        val clamped = percent.coerceIn(10, 100)
        _audioVolumeLimit.value = clamped
        volumeLimitLoaded = true
        try {
            context.applicationContext
                .getSharedPreferences("viaura_audio_prefs", Context.MODE_PRIVATE)
                .edit().putInt("audio_volume_limit", clamped).apply()
        } catch (_: Throwable) {}
        applyOutputVolume()
    }

    // Keep embedded/imported and online models separate; AudioTrackItem.lyricsText remains the
    // backwards-compatible LRC/TXT representation used by the audio-library cache.
    private val embeddedLyricsByPath = ConcurrentHashMap<String, Lyrics>()
    private val onlineLyricsByPath = ConcurrentHashMap<String, Lyrics>()
    private val onlineProviderByPath = ConcurrentHashMap<String, LyricsProvider>()
    @Volatile private var preferredLyricsProvider: LyricsProvider? = null
    private var lyricsJob: Job? = null

    private var streamResolutionJob: Job? = null
    private var streamPreloadJob: Job? = null

    // Standby player for the NEXT online track, prepared for stream playback.
    private var standbyPlayer: MediaPlayer? = null
    private var standbyTrackId: Long? = null
    private var standbyPrepared: Boolean = false

    // Incremented for every (non-seamless) player start; lets a seamless hand-off detect that it
    // has been superseded by a newer start.
    @Volatile
    private var startToken: Long = 0L
    private val preloadedOnlineStreams = ConcurrentHashMap<String, String>()

    // Guards MediaPlayer callbacks from an older, rapidly-replaced player instance.
    // This prevents late onCompletion/onError events from restarting the wrong track.
    private var playbackGeneration: Long = 0L
    @Volatile
    private var mediaPlayerPrepared: Boolean = false

    // Exponential-backoff network retry and stall tracking
    @Volatile
    private var trackRetryCount: Int = 0
    @Volatile
    private var lastRetriedTrackId: Long? = null

    // Audio focus & user pause tracking (prevents microphone / keyboard voice typing from auto-starting music)
    @Volatile
    private var userExplicitlyPaused: Boolean = false

    @Volatile
    private var resumeOnFocusGain: Boolean = false

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs = _durationMs.asStateFlow()

    private val _queue = MutableStateFlow<List<AudioTrackItem>>(emptyList())
    val queue = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex = _currentIndex.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle = _isShuffle.asStateFlow()

    private var originalQueue: List<AudioTrackItem> = emptyList()

    private val _repeatMode = MutableStateFlow(AudioRepeatMode.ALL)
    val repeatMode = _repeatMode.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed = _playbackSpeed.asStateFlow()

    private val _isFullScreenOpen = MutableStateFlow(false)
    val isFullScreenOpen = _isFullScreenOpen.asStateFlow()

    private val _isMiniPlayerVisible = MutableStateFlow(false)
    val isMiniPlayerVisible = _isMiniPlayerVisible.asStateFlow()

    // A-B Loop State Flows
    private val _loopPointA = MutableStateFlow<Long?>(null)
    val loopPointA = _loopPointA.asStateFlow()

    private val _loopPointB = MutableStateFlow<Long?>(null)
    val loopPointB = _loopPointB.asStateFlow()

    private val _isABLoopActive = MutableStateFlow(false)
    val isABLoopActive = _isABLoopActive.asStateFlow()

    fun setLoopPointA(timeMs: Long) {
        val dur = _durationMs.value.coerceAtLeast(1L)
        val clampedA = timeMs.coerceIn(0L, dur)
        _loopPointA.value = clampedA
        val currentB = _loopPointB.value
        if (currentB != null && currentB <= clampedA) {
            _loopPointB.value = (clampedA + 2000L).coerceAtMost(dur)
        }
        _isABLoopActive.value = (_loopPointA.value != null && _loopPointB.value != null)
    }

    fun setLoopPointB(timeMs: Long) {
        val dur = _durationMs.value.coerceAtLeast(1L)
        val clampedB = timeMs.coerceIn(0L, dur)
        val currentA = _loopPointA.value
        if (currentA == null) {
            _loopPointA.value = (clampedB - 2000L).coerceAtLeast(0L)
        } else if (clampedB <= currentA) {
            _loopPointB.value = (currentA + 2000L).coerceAtMost(dur)
        } else {
            _loopPointB.value = clampedB
        }
        _isABLoopActive.value = true
        val finalA = _loopPointA.value ?: 0L
        val finalB = _loopPointB.value ?: dur
        if (_currentPositionMs.value < finalA || _currentPositionMs.value >= finalB) {
            seekTo(finalA)
        }
    }

    fun toggleABLoop(currentPos: Long? = null) {
        val pos = currentPos ?: _currentPositionMs.value
        if (_loopPointA.value == null) {
            setLoopPointA(pos)
        } else if (_loopPointB.value == null) {
            setLoopPointB(pos)
        } else {
            clearABLoop()
        }
    }

    fun clearABLoop() {
        _loopPointA.value = null
        _loopPointB.value = null
        _isABLoopActive.value = false
    }

    fun adjustLoopPointA(deltaMs: Long) {
        val curA = _loopPointA.value ?: _currentPositionMs.value
        val maxLimit = (_loopPointB.value ?: _durationMs.value) - 500L
        val newA = (curA + deltaMs).coerceIn(0L, maxLimit.coerceAtLeast(0L))
        _loopPointA.value = newA
        _isABLoopActive.value = (_loopPointA.value != null && _loopPointB.value != null)
        seekTo(newA)
    }

    fun adjustLoopPointB(deltaMs: Long) {
        val curB = _loopPointB.value ?: _durationMs.value
        val minLimit = (_loopPointA.value ?: 0L) + 500L
        val newB = (curB + deltaMs).coerceIn(minLimit, _durationMs.value.coerceAtLeast(minLimit))
        _loopPointB.value = newB
        _isABLoopActive.value = (_loopPointA.value != null && _loopPointB.value != null)
    }

    fun jumpToPointA() {
        _loopPointA.value?.let { seekTo(it) }
    }

    fun openFullScreen() {
        _isFullScreenOpen.value = true
    }

    /** The queue of the last session (saved by [saveQueueSnapshotSoon]) that belongs to the recent song [resume], else just that song. */
    fun queueOfLastSession(context: Context, resume: com.example.util.AudioPlaybackResume): List<AudioTrackItem> {
        val saved = com.example.util.AudioQueueSnapshotStore.load(context)
        return if (saved.any { it.path == resume.path }) saved else emptyList()
    }

    fun playRecentTrack(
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

    fun collapseToMiniPlayer() {
        _isFullScreenOpen.value = false
        if (_currentTrack.value != null) {
            _isMiniPlayerVisible.value = true
        }
    }

    fun closeAndStop(context: Context? = null) {
        applicationContext?.let { ctx ->
            AudioPlaybackHistoryManager.savePosition(ctx, _currentTrack.value, _currentPositionMs.value, _durationMs.value, force = true)
        }
        stop(context)
        _isFullScreenOpen.value = false
        _isMiniPlayerVisible.value = false
        _currentTrack.value = null
        clearABLoop()
    }

    /**
     * Removes an upcoming queue item without interrupting the currently playing track.
     * The active track is intentionally protected so a swipe cannot unexpectedly stop playback.
     */
    fun removeFromQueue(index: Int) {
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

    fun reorderQueue(fromIndex: Int, toIndex: Int) {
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

    fun setLyricsForCurrentTrack(lyrics: String) {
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

    /**
     * Applies lyrics/metadata to the track [id] wherever it lives (current track and queue) without
     * touching anything else, so a late result can never overwrite newer state with a stale copy.
     */
    private fun applyTrackUpdate(id: Long, transform: (AudioTrackItem) -> AudioTrackItem) {
        val cur = _currentTrack.value
        if (cur != null && cur.id == id) _currentTrack.value = transform(cur)
        _queue.value = _queue.value.map { if (it.id == id) transform(it) else it }
        if (originalQueue.isNotEmpty()) {
            originalQueue = originalQueue.map { if (it.id == id) transform(it) else it }
        }
    }

    fun applyEditedTrackMetadata(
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

    fun applyEditedLyrics(track: AudioTrackItem, lrcText: String) {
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
    fun loadLyricsFor(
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

    /** Re-run online lookup for the current track (the Search Online action). */
    fun searchLyricsOnline(context: Context) {
        val cur = _currentTrack.value ?: return
        loadLyricsFor(context, cur, forceOnline = true, provider = preferredLyricsProvider)
    }

    /** Provider selection is session-scoped, matching MpvRx; null restores automatic best-match mode. */
    fun searchLyricsWithProvider(context: Context, provider: LyricsProvider?) {
        preferredLyricsProvider = provider
        val cur = _currentTrack.value ?: return
        loadLyricsFor(context, cur, forceOnline = true, provider = provider)
    }

    /** Switch the displayed model without overwriting the underlying library lyrics string. */
    fun selectLyricsSource(sourceType: LyricsSourceType) {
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

    /** Current provider list used by the lyrics picker. */
    fun lyricsProviders(): List<LyricsProvider> = OnlineLyricsService.providers()

    fun updateQueue(newQueue: List<AudioTrackItem>) {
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

    /** Ids of tracks the user explicitly queued with "Play next", most recent first. */
    private val pendingNextIds = mutableListOf<Long>()

    private fun consumePending(trackId: Long) {
        pendingNextIds.remove(trackId)
    }

    /** "Play next": [track] plays right after the current track, in shuffle and non-shuffle mode alike. */
    fun playNext(track: AudioTrackItem) {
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
    fun playNextAll(tracks: List<AudioTrackItem>) {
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
    fun playLast(track: AudioTrackItem) {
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

    fun playTrack(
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

    private fun startMediaPlayer(
        context: Context,
        track: AudioTrackItem,
        startPositionMs: Long = 0L,
        seamless: Boolean = false,
        crossfadeMs: Long = 0L
    ) {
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

            // Cancel previous stream resolution job if running
            streamResolutionJob?.cancel()
            streamResolutionJob = null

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
                // For a fresh start or stream resume, prefer fresh resolution if not in cache
                var resolvedUrl: String? = if (startPositionMs > 5000L) null
                else preloadedOnlineStreams[videoUrl] ?: OnlineAudioCache.cachedStreamUrl(context, videoUrl)
                if (resolvedUrl == null) {
                    // Never skip at once: keep loading (the buffering state stays on) and keep trying - first the track itself,
                    // then (blocked in this country / removed) another upload of the same song - and only give up after about a minute.
                    for (attempt in 1..14) {
                        if (generation != playbackGeneration) return@launch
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
            if (seamless && (userExplicitlyPaused || runCatching { previousPlayer?.isPlaying }.getOrNull() == false)) {
                // The user paused while the local copy was being prepared: keep everything as it
                // is (the stream player stays paused); the next start uses the cached file anyway.
                runCatching { mp.release() }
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
    private fun expectedDurationMs(track: AudioTrackItem, isOnline: Boolean): Long {
        val playerDur = _durationMs.value.takeIf { it > 0L } ?: track.durationMs
        if (!isOnline || track.durationMs <= 5000L) return playerDur
        // A complete local file knows its own length; only a live stream can be truncated.
        if (track.uri.toString().startsWith("file:")) return playerDur
        return maxOf(playerDur, track.durationMs)
    }

    /** The online track [offset] places after the current one, exactly as skipNext() will pick it. */
    private fun upcomingOnlineTrack(offset: Int): AudioTrackItem? {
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
    private fun standbyMatches(trackId: Long): Boolean =
        standbyPlayer != null && standbyPrepared && standbyTrackId == trackId

    private fun takeStandbyPlayer(trackId: Long): MediaPlayer? {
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

    private fun releaseStandby() {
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
    private fun prepareStandbyForUpcoming(context: Context) {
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

    private fun upcomingTrack(offset: Int): AudioTrackItem? {
        if (_repeatMode.value == AudioRepeatMode.ONE) return null
        val q = _queue.value
        if (q.size < 2) return null
        val idx = _currentIndex.value
        val i = idx + offset
        val candidate = q.getOrNull(i)
            ?: if (_repeatMode.value == AudioRepeatMode.ALL) q[i % q.size] else null
        return candidate?.takeIf { it.id != _currentTrack.value?.id }
    }

    private fun attachGaplessIfEnabled(context: Context, next: AudioTrackItem) {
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

    private var queueSnapshotJob: Job? = null

    /** Saves the queue a moment after it last changed (so the Recent button can restore it after a restart). */
    private fun saveQueueSnapshotSoon() {
        val ctx = applicationContext ?: return
        queueSnapshotJob?.cancel()
        queueSnapshotJob = scope.launch {
            delay(1200L)
            val q = _queue.value
            val curId = _currentTrack.value?.id
            withContext(Dispatchers.IO) { com.example.util.AudioQueueSnapshotStore.save(ctx, q, curId) }
        }
    }

    /** Queue order / repeat mode changed: the pre-buffered "next" track may no longer be right. */
    private fun onQueueOrderChanged() {
        saveQueueSnapshotSoon()
        val ctx = applicationContext ?: return
        if (_currentTrack.value == null) return
        prepareStandbyForUpcoming(ctx)
        prefetchUpcomingLyrics()
    }

    // ---------------------------------------------------------------------------------------
    // Lyrics prefetch: the lyrics of the next two tracks are searched in the background while the
    // current track plays, so they are already there (no network wait) when the track starts.
    // ---------------------------------------------------------------------------------------
    private val lyricsPrefetched = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val lyricsPrefetchTried = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var lyricsPrefetchJob: Job? = null

    private fun prefetchUpcomingLyrics(count: Int = 3) {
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
    private suspend fun prefetchLyricsFor(context: Context, track: AudioTrackItem) {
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
    private fun preloadUpcomingOnlineStreams() {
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

    private fun updateNotification(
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

    private fun handleTrackCompletion(context: Context) {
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

    fun togglePlayPause(context: Context? = null) {
        val targetContext = context ?: applicationContext
        val player = mediaPlayer ?: return
        if (!mediaPlayerPrepared) return
        try {
            if (player.isPlaying) {
                userExplicitlyPaused = true
                resumeOnFocusGain = false
                abandonAudioFocus()
                val exactPos = runCatching { player.currentPosition.toLong() }.getOrNull() ?: _currentPositionMs.value
                _currentPositionMs.value = exactPos
                targetContext?.let { ctx -> AudioPlaybackHistoryManager.savePosition(ctx, _currentTrack.value, exactPos, _durationMs.value, force = true) }
                player.pause()
                _isPlaying.value = false
                _isBuffering.value = false
                stopProgressTracker()
                targetContext?.let { updateNotification(it, _currentTrack.value, playing = false, isBuffering = false) }
            } else {
                userExplicitlyPaused = false
                resumeOnFocusGain = false
                requestAudioFocus()
                startFadePlayer = player
                try { player.setVolume(0f, 0f); volumeAppliedTo = player; volumeApplied = 0f } catch (_: Throwable) {}
                player.start()
                try { player.setVolume(0f, 0f); volumeAppliedTo = player; volumeApplied = 0f } catch (_: Throwable) {}
                applySpeedTo(player, _playbackSpeed.value)
                fadeInPlayer(player, durationMs = 110L, preWaitMs = 28L)
                _isPlaying.value = true
                _isBuffering.value = false
                startProgressTracker()
                targetContext?.let { updateNotification(it, _currentTrack.value, playing = true, isBuffering = false) }
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Ignoring rapid play/pause while MediaPlayer is not ready: ${e.message}")
        }
    }

    fun pause(context: Context? = null) {
        val targetContext = context ?: applicationContext
        userExplicitlyPaused = true
        resumeOnFocusGain = false
        abandonAudioFocus()
        mediaPlayer?.let { player ->
            if (!mediaPlayerPrepared) return
            if (player.isPlaying) {
                val exactPos = runCatching { player.currentPosition.toLong() }.getOrNull() ?: _currentPositionMs.value
                _currentPositionMs.value = exactPos
                targetContext?.let { ctx -> AudioPlaybackHistoryManager.savePosition(ctx, _currentTrack.value, exactPos, _durationMs.value, force = true) }
                player.pause()
                _isPlaying.value = false
                _isBuffering.value = false
                stopProgressTracker()
                targetContext?.let { updateNotification(it, _currentTrack.value, playing = false, isBuffering = false) }
            }
        }
    }

    fun resume(context: Context? = null) {
        val targetContext = context ?: applicationContext
        userExplicitlyPaused = false
        resumeOnFocusGain = false
        mediaPlayer?.let { player ->
            if (!mediaPlayerPrepared) return
            if (!player.isPlaying) {
                requestAudioFocus()
                startFadePlayer = player
                try { player.setVolume(0f, 0f); volumeAppliedTo = player; volumeApplied = 0f } catch (_: Throwable) {}
                player.start()
                try { player.setVolume(0f, 0f); volumeAppliedTo = player; volumeApplied = 0f } catch (_: Throwable) {}
                applySpeedTo(player, _playbackSpeed.value)
                fadeInPlayer(player, durationMs = 110L, preWaitMs = 28L)
                _isPlaying.value = true
                startProgressTracker()
                targetContext?.let { updateNotification(it, _currentTrack.value, true) }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _durationMs.value.coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, dur)
        _currentPositionMs.value = clamped
        applicationContext?.let { ctx -> AudioPlaybackHistoryManager.savePosition(ctx, _currentTrack.value, clamped, _durationMs.value, force = true) }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mediaPlayer?.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
            } else {
                mediaPlayer?.seekTo(clamped.toInt())
            }
            applicationContext?.let { ctx ->
                AudioNotificationManager.updateMediaSessionState(
                    context = ctx,
                    track = _currentTrack.value,
                    isPlaying = _isPlaying.value,
                    positionMs = clamped,
                    durationMs = _durationMs.value,
                    playbackSpeed = _playbackSpeed.value
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Seek error: ${e.message}")
        }
    }

    fun seekRelative(deltaMs: Long) {
        val newPos = _currentPositionMs.value + deltaMs
        seekTo(newPos)
    }

    fun skipNext(context: Context? = null, crossfadeMs: Long = 0L) {
        val targetContext = context ?: applicationContext
        playbackGeneration++
        mediaPlayerPrepared = false
        val q = _queue.value
        if (q.isEmpty()) return

        streamResolutionJob?.cancel()
        streamResolutionJob = null
        retireCurrentPlayer(fadeDurationMs = crossfadeMs)
        _isPlaying.value = false
        _isBuffering.value = true
        _currentPositionMs.value = 0L

        // a song the listener set with "Play next" always comes first, wherever the queue was changed in between
        val pendingIdx = pendingNextIds.asSequence()
            .map { pid -> q.indexOfFirst { it.id == pid } }
            .firstOrNull { it >= 0 && it != _currentIndex.value }
        val nextIndex = pendingIdx ?: ((_currentIndex.value + 1) % q.size)
        val nextTrack = q.getOrNull(nextIndex) ?: return
        _currentIndex.value = nextIndex
        _currentTrack.value = nextTrack
        consumePending(nextTrack.id)
        saveQueueSnapshotSoon()
        _durationMs.value = nextTrack.durationMs
        trackRetryCount = 0
        lastRetriedTrackId = nextTrack.id
        clearABLoop()
        // Next track already cached + prepared: it starts instantly, so don't flash "buffering".
        val nextIsPrebuffered = nextTrack.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) &&
            standbyMatches(nextTrack.id)
        if (nextIsPrebuffered) _isBuffering.value = false
        targetContext?.let { loadLyricsFor(it, nextTrack) }

        if (targetContext != null) {
            updateNotification(targetContext, nextTrack, playing = false, isBuffering = !nextIsPrebuffered)
            startMediaPlayer(targetContext, nextTrack, startPositionMs = 0L, crossfadeMs = crossfadeMs)
        }
    }

    fun skipPrevious(context: Context? = null) {
        val targetContext = context ?: applicationContext
        val instantPrev = targetContext?.let {
            runCatching { com.example.ui.state.PlayerSettings.load(it).audioPlayerInstantPreviousTrack }.getOrDefault(false)
        } == true
        // If current position > 3 seconds, restart current track without replacing the player (unless Instant Previous Track is ON).
        if (!instantPrev && _currentPositionMs.value > 3000L) {
            seekTo(0L)
            return
        }

        playbackGeneration++
        mediaPlayerPrepared = false
        val q = _queue.value
        if (q.isEmpty()) return

        streamResolutionJob?.cancel()
        streamResolutionJob = null
        retireCurrentPlayer(fadeDurationMs = 0L)
        _isPlaying.value = false
        _isBuffering.value = true
        _currentPositionMs.value = 0L

        val prevIndex = if (_currentIndex.value - 1 < 0) q.size - 1 else _currentIndex.value - 1
        val prevTrack = q.getOrNull(prevIndex) ?: return
        _currentIndex.value = prevIndex
        _currentTrack.value = prevTrack
        consumePending(prevTrack.id)
        saveQueueSnapshotSoon()
        _durationMs.value = prevTrack.durationMs
        trackRetryCount = 0
        lastRetriedTrackId = prevTrack.id
        clearABLoop()
        targetContext?.let { loadLyricsFor(it, prevTrack) }

        if (targetContext != null) {
            updateNotification(targetContext, prevTrack, playing = false, isBuffering = true)
            startMediaPlayer(targetContext, prevTrack, startPositionMs = 0L)
        }
    }

    fun toggleShuffle() {
        val enablingShuffle = !_isShuffle.value
        _isShuffle.value = enablingShuffle

        val curTrack = _currentTrack.value
        val curTrackId = curTrack?.id

        if (enablingShuffle) {
            if (originalQueue.isEmpty() || originalQueue.size != _queue.value.size) {
                originalQueue = _queue.value
            }
            if (_queue.value.size > 1) {
                val currentQ = _queue.value.toMutableList()
                val currentPlaying = currentQ.firstOrNull { it.id == curTrackId }
                if (currentPlaying != null) {
                    currentQ.remove(currentPlaying)
                    // Tracks queued with "Play next" stay right after the current track.
                    val pending = pendingNextIds.mapNotNull { pid -> currentQ.firstOrNull { it.id == pid } }
                    currentQ.removeAll(pending.toSet())
                    currentQ.shuffle()
                    currentQ.addAll(0, pending)
                    currentQ.add(0, currentPlaying)
                } else {
                    currentQ.shuffle()
                }
                _queue.value = currentQ
                _currentIndex.value = 0
            }
        } else {
            if (originalQueue.isNotEmpty()) {
                val restored = originalQueue
                _queue.value = restored
                if (curTrackId != null) {
                    val idx = restored.indexOfFirst { it.id == curTrackId }.coerceAtLeast(0)
                    _currentIndex.value = idx
                }
            }
        }
        onQueueOrderChanged()
    }

    fun toggleRepeat() {
        _repeatMode.value = when (_repeatMode.value) {
            AudioRepeatMode.ALL -> AudioRepeatMode.ONE
            AudioRepeatMode.ONE -> AudioRepeatMode.OFF
            AudioRepeatMode.OFF -> AudioRepeatMode.ALL
        }
        onQueueOrderChanged()
        applicationContext?.let { ctx ->
            runCatching { com.example.system.widgets.MusicPlayerAppWidgetProvider.updateAll(ctx) }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        applyPlaybackSpeed(speed)
    }

    private fun applyPlaybackSpeed(speed: Float) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                mediaPlayer?.let { player ->
                    if (player.isPlaying || _isPlaying.value) {
                        applySpeedTo(player, speed)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply playback speed: ${e.message}")
        }
    }

    fun stop(context: Context? = null) {
        val targetContext = context ?: applicationContext
        playbackGeneration++
        mediaPlayerPrepared = false
        streamResolutionJob?.cancel()
        streamResolutionJob = null
        streamPreloadJob?.cancel()
        streamPreloadJob = null
        lyricsPrefetchJob?.cancel()
        lyricsPrefetchJob = null
        releaseStandby()
        preloadedOnlineStreams.clear()
        targetContext?.let { ctx -> AudioPlaybackHistoryManager.savePosition(ctx, _currentTrack.value, _currentPositionMs.value, _durationMs.value, force = true) }
        stopProgressTracker()
        retiringFadeJob?.cancel()
        retiringFadeJob = null
        retiringPlayerRef?.let { prev ->
            val prevFx = retiringEffectsRef
            retiringPlayerRef = null
            retiringEffectsRef = null
            scope.launch(Dispatchers.IO) {
                runCatching { prev.stop() }
                runCatching { prev.release() }
                prevFx?.forEach { fx ->
                    runCatching { fx.enabled = false }
                    runCatching { fx.release() }
                }
            }
        }
        releaseAudioEffects()
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
        } catch (_: Exception) {}
        _isPlaying.value = false
        _isBuffering.value = false
        _currentPositionMs.value = 0L
        abandonAudioFocus()
        targetContext?.let { AudioNotificationManager.cancelNotification(it) }
    }

    private fun hasActiveEqualizerBands(): Boolean =
        isEqEnabled && (
            if (eqUse10Band) eqGains10.any { it != 0f }
            else (eqGain60 != 0f || eqGain230 != 0f || eqGain910 != 0f || eqGain3600 != 0f || eqGain14000 != 0f)
        )

    private fun hasActiveBassBoost(): Boolean =
        isEqEnabled && (eqVolumeBoostDb > 0.05f)

    private fun setupAudioEffects(sessionId: Int) {
        // Detach any lingering effect refs (old retiring effects are released cleanly after audio settles).
        val oldFx = listOfNotNull<android.media.audiofx.AudioEffect>(equalizer, bassBoost, loudnessEnhancer, virtualizer)
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        virtualizer = null
        fxAppliedEqKey = null
        fxAppliedBassKey = null
        fxAppliedLoudnessKey = null
        fxAppliedVirtKey = null
        activeAudioSessionId = sessionId
        if (oldFx.isNotEmpty()) {
            oldFx.forEach { fx ->
                try { fx.enabled = false } catch (_: Exception) {}
            }
            scope.launch(Dispatchers.IO) {
                oldFx.forEach { fx ->
                    try { fx.release() } catch (_: Exception) {}
                }
            }
        }
        if (sessionId <= 0) return
        ensureAudioEffectsCreated(sessionId)
        applyAudioFxImmediately()
    }

    /**
     * Only creates native AudioEffect objects when non-neutral DSP settings are active, and leaves them
     * disabled until [applyAudioFxImmediately] configures all bands/gains first (prevents initial DSP pop).
     */
    private fun ensureAudioEffectsCreated(sessionId: Int) {
        if (sessionId <= 0) return
        if (equalizer == null && hasActiveEqualizerBands()) {
            try {
                equalizer = Equalizer(0, sessionId).apply { enabled = false }
                fxAppliedEqKey = null
            } catch (e: Exception) {
                Log.w(TAG, "Equalizer init error: ${e.message}")
            }
        }
        if (bassBoost == null && hasActiveBassBoost()) {
            try {
                bassBoost = BassBoost(0, sessionId).apply { enabled = false }
                fxAppliedBassKey = null
            } catch (e: Exception) {
                Log.w(TAG, "BassBoost init error: ${e.message}")
            }
        }
        if (loudnessEnhancer == null && hasActiveBassBoost()) {
            try {
                loudnessEnhancer = LoudnessEnhancer(sessionId).apply { enabled = false }
                fxAppliedLoudnessKey = null
            } catch (e: Exception) {
                Log.w(TAG, "LoudnessEnhancer init error: ${e.message}")
            }
        }
        if (virtualizer == null && isHeadphoneSurroundEnabled) {
            try {
                virtualizer = Virtualizer(0, sessionId).apply { enabled = false }
                fxAppliedVirtKey = null
            } catch (e: Exception) {
                Log.w(TAG, "Virtualizer init error: ${e.message}")
            }
        }
    }

    // Last values written to the effect objects. Re-writing an unchanged value still makes the effect engine
    // re-configure (an audible tick / crack), so only real changes are sent.
    private var fxAppliedEqKey: String? = null
    private var fxAppliedBassKey: String? = null
    private var fxAppliedLoudnessKey: String? = null
    private var fxAppliedVirtKey: String? = null

    private fun releaseAudioEffects() {
        fxAppliedEqKey = null
        fxAppliedBassKey = null
        fxAppliedLoudnessKey = null
        fxAppliedVirtKey = null
        activeAudioSessionId = 0
        runCatching { activeVolumeShaper?.close() }
        activeVolumeShaper = null
        val oldFx = listOfNotNull<android.media.audiofx.AudioEffect>(equalizer, bassBoost, loudnessEnhancer, virtualizer)
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        virtualizer = null
        if (oldFx.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                oldFx.forEach { fx ->
                    try { fx.enabled = false } catch (_: Exception) {}
                    try { fx.release() } catch (_: Exception) {}
                }
            }
        }
    }

    /**
     * Applies real-time hardware Equalizer, BassBoost, and Volume Boost directly
     * to the running audio stream with zero delay, zero audio dropout, and zero glitches.
     */
    fun updateEqualizer(
        enabled: Boolean,
        eq60: Float,
        eq230: Float,
        eq910: Float,
        eq3600: Float,
        eq14000: Float,
        volumeBoostDb: Float
    ) {
        isEqEnabled = enabled
        eqUse10Band = false
        eqGain60 = eq60.coerceIn(-12f, 12f)
        eqGain230 = eq230.coerceIn(-12f, 12f)
        eqGain910 = eq910.coerceIn(-12f, 12f)
        eqGain3600 = eq3600.coerceIn(-12f, 12f)
        eqGain14000 = eq14000.coerceIn(-12f, 12f)
        eqVolumeBoostDb = volumeBoostDb.coerceIn(0f, 10f)

        applyAudioFxImmediately()
    }

    fun updateEqualizer10(
        enabled: Boolean,
        gains10: List<Float>,
        volumeBoostDb: Float
    ) {
        isEqEnabled = enabled
        eqUse10Band = true
        for (i in 0 until 10) {
            eqGains10[i] = gains10.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
        }
        val d5 = CustomEqStore.downsample10To5(gains10)
        eqGain60 = d5.getOrElse(0) { 0f }
        eqGain230 = d5.getOrElse(1) { 0f }
        eqGain910 = d5.getOrElse(2) { 0f }
        eqGain3600 = d5.getOrElse(3) { 0f }
        eqGain14000 = d5.getOrElse(4) { 0f }
        eqVolumeBoostDb = volumeBoostDb.coerceIn(0f, 10f)

        applyAudioFxImmediately()
    }

    /**
     * Toggles 3D Spatial Virtualizer for immersive headphone surround sound.
     */
    fun setHeadphoneSurround(enabled: Boolean) {
        isHeadphoneSurroundEnabled = enabled
        // Goes through the changed-value guard: re-writing an unchanged effect setting is an audible tick.
        applyAudioFxImmediately()
    }

    private fun applyAudioFxImmediately() {
        if (activeAudioSessionId > 0) {
            ensureAudioEffectsCreated(activeAudioSessionId)
        }
        try {
            equalizer?.let { eq ->
                val eqKey = if (eqUse10Band) {
                    "$isEqEnabled|10|" + eqGains10.joinToString(",") { "%.1f".format(it) }
                } else {
                    "$isEqEnabled|5|$eqGain60|$eqGain230|$eqGain910|$eqGain3600|$eqGain14000"
                }
                if (eqKey == fxAppliedEqKey) return@let
                fxAppliedEqKey = eqKey
                if (isEqEnabled) {
                    val minLevel = eq.bandLevelRange?.getOrNull(0) ?: -1500
                    val maxLevel = eq.bandLevelRange?.getOrNull(1) ?: 1500
                    val numBands = eq.numberOfBands.toInt()
                    val uiGains = if (eqUse10Band) eqGains10 else floatArrayOf(eqGain60, eqGain230, eqGain910, eqGain3600, eqGain14000)
                    val uiFreqs = if (eqUse10Band) {
                        intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
                    } else {
                        intArrayOf(60, 230, 910, 3600, 14000)
                    }

                    for (band in 0 until numBands) {
                        val centerFreqHz = try { eq.getCenterFreq(band.toShort()) / 1000 } catch (_: Exception) { 0 }
                        val gainDb = if (!eqUse10Band && numBands == 5 && band < 5) {
                            uiGains[band]
                        } else {
                            // Interpolate / pick nearest weighted gain across the active curve
                            var bestIdx = 0
                            var minDiff = Int.MAX_VALUE
                            for (i in uiFreqs.indices) {
                                val diff = kotlin.math.abs(uiFreqs[i] - centerFreqHz)
                                if (diff < minDiff) {
                                    minDiff = diff
                                    bestIdx = i
                                }
                            }
                            uiGains[bestIdx]
                        }
                        val millibels = (gainDb * 100f).toInt().coerceIn(minLevel.toInt(), maxLevel.toInt())
                        eq.setBandLevel(band.toShort(), millibels.toShort())
                    }
                }
                eq.enabled = isEqEnabled
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error applying equalizer bands: ${e.message}")
        }

        try {
            bassBoost?.let { bb ->
                val active = isEqEnabled && (eqVolumeBoostDb > 0.05f)
                val bbKey = if (active) "on|${(eqVolumeBoostDb * 100f).toInt()}" else "off"
                if (bbKey == fxAppliedBassKey) return@let
                fxAppliedBassKey = bbKey
                if (active) {
                    val strength = (eqVolumeBoostDb * 100f).toInt().coerceIn(0, 1000)
                    bb.setStrength(strength.toShort())
                }
                bb.enabled = active
            }
        } catch (_: Exception) {}

        try {
            loudnessEnhancer?.let { le ->
                val active = isEqEnabled && (eqVolumeBoostDb > 0.05f)
                val targetMb = if (active) (eqVolumeBoostDb * 70f).toInt().coerceIn(0, 700) else 0
                val leKey = if (active) "on|$targetMb" else "off"
                if (leKey == fxAppliedLoudnessKey) return@let
                fxAppliedLoudnessKey = leKey
                if (active) {
                    le.setTargetGain(targetMb)
                }
                le.enabled = active
            }
        } catch (_: Exception) {}

        try {
            virtualizer?.let { v ->
                val vKey = isHeadphoneSurroundEnabled.toString()
                if (vKey == fxAppliedVirtKey) return@let
                fxAppliedVirtKey = vKey
                if (isHeadphoneSurroundEnabled) {
                    v.setStrength(1000.toShort())
                }
                v.enabled = isHeadphoneSurroundEnabled
            }
        } catch (_: Exception) {}

        applyOutputVolume()
    }

    private fun handleOnlineStreamStall(context: Context?, track: AudioTrackItem, pos: Long) {
        val targetContext = context ?: applicationContext ?: return
        if (lastRetriedTrackId != track.id) {
            lastRetriedTrackId = track.id
            trackRetryCount = 0
        }
        if (trackRetryCount < 40) {
            trackRetryCount++
            val videoUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
            preloadedOnlineStreams.remove(videoUrl)
            Log.w(TAG, "Online stream stalled at $pos ms. Watchdog triggering reconnect retry $trackRetryCount of 40...")
            _isBuffering.value = true
            updateNotification(targetContext, track, playing = true, isBuffering = true)
            scope.launch {
                delay(minOf(500L * trackRetryCount, 5000L))
                startMediaPlayer(targetContext, track.copy(uri = Uri.EMPTY), startPositionMs = pos)
            }
        } else {
            // Never abandon a song mid-way because of a slow network: keep waiting and retrying.
            Log.w(TAG, "Online stream still stalled at $pos ms; continuing to wait instead of skipping.")
            trackRetryCount = 20
            _isBuffering.value = true
        }
    }

    private fun startProgressTracker() {
        stopProgressTracker()
        progressJob = scope.launch {
            var lastPos = -1L
            var stalledTicks = 0
            while (isActive) {
                try {
                    mediaPlayer?.let { player ->
                        if (player.isPlaying) {
                            val pos = player.currentPosition.toLong()
                            _currentPositionMs.value = pos
                            val dur = player.duration.toLong()
                            if (dur > 0L) {
                                _durationMs.value = dur
                            }
                            applicationContext?.let { ctx ->
                                AudioPlaybackHistoryManager.savePosition(ctx, _currentTrack.value, pos, _durationMs.value)
                                com.example.system.widgets.MusicPlayerAppWidgetProvider.updateLyricTick(ctx)
                            }

                            // Buffer & network stall watchdog for online tracks
                            val current = _currentTrack.value
                            val isOnline = current != null && (
                                current.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) ||
                                current.uri.toString().startsWith("http")
                            )
                            if (isOnline && dur > 5000L && pos < (dur - 2000L)) {
                                if (pos == lastPos) {
                                    stalledTicks++
                                    // Stalled for > 3 seconds (12 ticks of 250ms)
                                    if (stalledTicks == 12) {
                                        _isBuffering.value = true
                                        updateNotification(applicationContext, current, playing = true, isBuffering = true)
                                    }
                                    // Stalled for > 6 seconds (24 ticks of 250ms) -> trigger auto-recovery
                                    if (stalledTicks >= 24) {
                                        stalledTicks = 0
                                        handleOnlineStreamStall(applicationContext, current, pos)
                                    }
                                } else {
                                    if (stalledTicks >= 12) {
                                        _isBuffering.value = false
                                        updateNotification(applicationContext, current, playing = true, isBuffering = false)
                                    }
                                    stalledTicks = 0
                                    lastPos = pos
                                }
                            } else {
                                stalledTicks = 0
                                lastPos = pos
                            }

                            // AB Loop checking
                            val ptA = _loopPointA.value
                            val ptB = _loopPointB.value
                            if (ptA != null && ptB != null && ptB > ptA) {
                                if (pos >= ptB) {
                                    seekTo(ptA)
                                }
                            } else if (_repeatMode.value != AudioRepeatMode.ONE && dur > 3500L) {
                                val ctx = applicationContext
                                if (ctx != null && crossfadeTriggeredGeneration != playbackGeneration) {
                                    val cfSec = runCatching {
                                        com.example.ui.state.SettingsPreferencesManager.loadSettings(ctx).crossfadeDurationSec
                                    }.getOrDefault(0)
                                    val cfMs = cfSec.coerceIn(0, 12) * 1000L
                                    if (cfMs > 0L && dur > (cfMs + 2500L) && (dur - pos) <= cfMs) {
                                        val canAdvance = _repeatMode.value == AudioRepeatMode.ALL || _currentIndex.value < _queue.value.size - 1
                                        if (canAdvance && _queue.value.size > 1) {
                                            crossfadeTriggeredGeneration = playbackGeneration
                                            skipNext(ctx, crossfadeMs = cfMs)
                                            return@launch
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}
                delay(250L)
            }
        }
    }

    private fun stopProgressTracker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun handleAudioFocusChange(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                audioFocusHeld = false
                duckedForFocus = false
                resumeOnFocusGain = false
                mediaPlayer?.let { player ->
                    if (player.isPlaying) {
                        player.pause()
                        _isPlaying.value = false
                        stopProgressTracker()
                        applicationContext?.let { updateNotification(it, _currentTrack.value, false) }
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // A short sound over the music: keep playing, only lower the volume (no pause / resume gap).
                duckedForFocus = true
                rampOutputVolume(120L)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                audioFocusHeld = false
                // If music was actively playing when mic or external app requested audio focus,
                // pause immediately so microphone (e.g. keyboard voice typing) does not record music.
                // However, if the user had ALREADY explicitly paused playback, keep resumeOnFocusGain = false
                // so that when mic closes, music does NOT automatically start playing!
                val wasPlaying = _isPlaying.value && (mediaPlayer?.isPlaying == true)
                if (wasPlaying && !userExplicitlyPaused) {
                    resumeOnFocusGain = true
                    mediaPlayer?.let { player ->
                        // The sound is faded out for a moment before it stops: a cut in the middle of a wave is the click / glitch
                        // heard when a call or another app takes over.
                        focusPauseJob?.cancel()
                        volumeRampJob?.cancel()
                        focusPauseJob = scope.launch {
                            val from = if (player === volumeAppliedTo && volumeApplied >= 0f) volumeApplied else 1f
                            for (i in 1..6) {
                                try { val v = from * (1f - i / 6f); player.setVolume(v, v); volumeAppliedTo = player; volumeApplied = v } catch (_: Exception) {}
                                delay(16L)
                            }
                            try { player.pause() } catch (_: Exception) {}
                            _isPlaying.value = false
                            stopProgressTracker()
                            applicationContext?.let { updateNotification(it, _currentTrack.value, false) }
                        }
                    }
                } else {
                    resumeOnFocusGain = false
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                audioFocusHeld = true
                focusPauseJob?.cancel()
                if (duckedForFocus) {
                    duckedForFocus = false
                    rampOutputVolume(400L)
                }
                // NEVER resume if user explicitly paused the music!
                if (resumeOnFocusGain && !userExplicitlyPaused) {
                    resumeOnFocusGain = false
                    mediaPlayer?.let { player ->
                        if (!player.isPlaying) {
                            // starts silent and eases in, so there is no pop when the sound comes back
                            try { player.setVolume(0f, 0f); volumeAppliedTo = player; volumeApplied = 0f } catch (_: Exception) {}
                            applyPlaybackSpeed(_playbackSpeed.value)
                            player.start()
                            applySpeedTo(player, _playbackSpeed.value)
                            _isPlaying.value = true
                            startProgressTracker()
                            applicationContext?.let { updateNotification(it, _currentTrack.value, true) }
                            rampOutputVolume(300L)
                        } else {
                            // the fade-out was still running when the focus came back
                            rampOutputVolume(200L)
                        }
                    }
                } else {
                    resumeOnFocusGain = false
                }
            }
        }
    }

    private var focusPauseJob: Job? = null
    private var volumeRampJob: Job? = null

    /**
     * Smooth start of a track without seeking back after start: keeps the player muted for [preWaitMs]
     * while the audio sink settles (and VolumeShaper holds sample-0 at 0), then smoothly ramps to
     * targetOutputVolume() using a smoothstep curve so there is zero loud burst, click, or stutter.
     */
    private fun fadeInPlayer(player: MediaPlayer, durationMs: Long = 140L, preWaitMs: Long = 48L) {
        volumeRampJob?.cancel()
        startFadePlayer = player
        volumeRampJob = scope.launch {
            try {
                try { player.setVolume(0f, 0f); volumeAppliedTo = player; volumeApplied = 0f } catch (_: Throwable) { return@launch }
                if (preWaitMs > 0L) delay(preWaitMs)
                if (mediaPlayer !== player) return@launch
                val stepMs = 8L
                val steps = (durationMs / stepMs).toInt().coerceAtLeast(4)
                for (i in 1..steps) {
                    if (mediaPlayer !== player) return@launch
                    val t = i / steps.toFloat()
                    val eased = t * t * (3f - 2f * t)
                    val v = targetOutputVolume() * eased
                    try { player.setVolume(v, v); volumeAppliedTo = player; volumeApplied = v } catch (_: Throwable) { return@launch }
                    delay(stepMs)
                }
            } finally {
                if (startFadePlayer === player) startFadePlayer = null
            }
            applyOutputVolume()
        }
    }

    // The player whose start fade-in is running (null otherwise): applyOutputVolume / rampOutputVolume leave it alone, so a
    // volume-limit / EQ / focus update during the first fraction of a second can no longer jump it to full volume.
    private var startFadePlayer: MediaPlayer? = null

    /**
     * Detaches the active MediaPlayer and its AudioEffects. When [fadeDurationMs] <= 0, mutes and pauses
     * immediately before releasing off the main thread so zero old audio bleeds into the next track's start.
     */
    private fun retireCurrentPlayer(fadeDurationMs: Long = 0L) {
        volumeRampJob?.cancel()
        volumeRampJob = null
        startFadePlayer = null
        runCatching { activeVolumeShaper?.close() }
        activeVolumeShaper = null

        val old = mediaPlayer
        val prevVol = if (old != null && old === volumeAppliedTo && volumeApplied >= 0f) volumeApplied else 1f
        mediaPlayer = null
        volumeAppliedTo = null
        volumeApplied = -1f
        speedAppliedTo = null
        speedApplied = 1.0f

        val oldFx = listOfNotNull<android.media.audiofx.AudioEffect>(equalizer, bassBoost, loudnessEnhancer, virtualizer)
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        virtualizer = null
        fxAppliedEqKey = null
        fxAppliedBassKey = null
        fxAppliedLoudnessKey = null
        fxAppliedVirtKey = null
        activeAudioSessionId = 0

        if (old == null) {
            if (oldFx.isNotEmpty()) {
                scope.launch(Dispatchers.IO) {
                    oldFx.forEach { fx ->
                        try { fx.enabled = false } catch (_: Throwable) {}
                        try { fx.release() } catch (_: Throwable) {}
                    }
                }
            }
            return
        }

        val wasPlaying = runCatching { old.isPlaying }.getOrDefault(false)
        fadeOutAndRelease(old, wasPlaying, prevVol, oldFx, fadeDurationMs = fadeDurationMs)
    }

    /** Takes a replaced player away: a playing one is faded to silence first (~48 ms or crossfadeMs), then stopped and released on IO. */
    private fun fadeOutAndRelease(
        old: MediaPlayer,
        wasPlaying: Boolean,
        fromVolume: Float = 1f,
        oldFx: List<android.media.audiofx.AudioEffect> = emptyList(),
        fadeDurationMs: Long = 48L
    ) {
        // If an earlier retiring player is still fading out from a rapid tap, release it immediately first.
        retiringFadeJob?.cancel()
        retiringFadeJob = null
        retiringPlayerRef?.let { prev ->
            val prevFx = retiringEffectsRef
            retiringPlayerRef = null
            retiringEffectsRef = null
            scope.launch(Dispatchers.IO) {
                runCatching { prev.stop() }
                runCatching { prev.release() }
                prevFx?.forEach { fx ->
                    runCatching { fx.enabled = false }
                    runCatching { fx.release() }
                }
            }
        }

        if (!wasPlaying || fadeDurationMs <= 0L) {
            runCatching { old.setNextMediaPlayer(null) }
            runCatching { old.setVolume(0f, 0f) }
            if (wasPlaying) runCatching { old.pause() }
            oldFx.forEach { fx -> runCatching { fx.enabled = false } }
            scope.launch(Dispatchers.IO) {
                if (wasPlaying) runCatching { old.stop() }
                runCatching { old.release() }
                oldFx.forEach { fx ->
                    runCatching { fx.release() }
                }
            }
            return
        }

        val from = fromVolume.coerceIn(0f, 1f)
        retiringPlayerRef = old
        retiringEffectsRef = oldFx
        retiringFadeJob = scope.launch {
            try {
                val totalMs = fadeDurationMs.coerceAtLeast(48L)
                val stepMs = if (totalMs > 200L) 30L else 12L
                val steps = (totalMs / stepMs).toInt().coerceAtLeast(4)
                for (i in 1..steps) {
                    val t = i / steps.toFloat()
                    val v = from * (1f - t)
                    try { old.setVolume(v, v) } catch (_: Throwable) { break }
                    delay(stepMs)
                }
            } finally {
                if (retiringPlayerRef === old) {
                    retiringPlayerRef = null
                    retiringEffectsRef = null
                }
                withContext(Dispatchers.IO) {
                    runCatching { old.stop() }
                    runCatching { old.release() }
                    oldFx.forEach { fx ->
                        runCatching { fx.enabled = false }
                        runCatching { fx.release() }
                    }
                }
            }
        }
    }

    private fun targetOutputVolume(): Float {
        // Always clamp MediaPlayer.setVolume to [0f, 1f] so HAL/offload mixers never clip on > 1f volume;
        // gain boost is handled cleanly by LoudnessEnhancer + BassBoost on the session.
        val limitScale = (_audioVolumeLimit.value / 100f).coerceIn(0.05f, 1.0f)
        val scaled = if (duckedForFocus) limitScale * 0.2f else limitScale
        return scaled.coerceIn(0f, 1f)
    }

    /** Moves the volume to the wanted level in small steps (no jump = no click) when another app starts / stops its sound. */
    private fun rampOutputVolume(durationMs: Long) {
        val player = mediaPlayer ?: return
        if (player === startFadePlayer) return
        val wanted = targetOutputVolume()
        val from = if (player === volumeAppliedTo && volumeApplied >= 0f) volumeApplied else 1f
        volumeRampJob?.cancel()
        if (kotlin.math.abs(from - wanted) < 0.01f) {
            applyOutputVolume()
            return
        }
        volumeRampJob = scope.launch {
            val steps = (durationMs / 16L).toInt().coerceAtLeast(2)
            for (i in 1..steps) {
                if (mediaPlayer !== player) return@launch
                val v = from + (wanted - from) * (i / steps.toFloat())
                try { player.setVolume(v, v); volumeAppliedTo = player; volumeApplied = v } catch (_: Exception) {}
                delay(16L)
            }
            applyOutputVolume()
        }
    }

    /** The volume the player really needs: volume boost and the short duck while another app makes a sound. */
    private fun applyOutputVolume() {
        try {
            val player = mediaPlayer ?: return
            if (player === startFadePlayer) return
            val wanted = targetOutputVolume()
            // An unchanged value is not written again (every write is one more tick in the output).
            if (player === volumeAppliedTo && wanted == volumeApplied) return
            player.setVolume(wanted, wanted)
            volumeAppliedTo = player
            volumeApplied = wanted
        } catch (_: Exception) {}
    }

    private var speedAppliedTo: MediaPlayer? = null
    private var speedApplied: Float = 1.0f

    private fun applySpeedTo(player: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        // A fresh MediaPlayer runs at 1.0x; an unchanged speed is not written again (re-configures the output = a tick).
        val current = if (player === speedAppliedTo) speedApplied else 1.0f
        if (speed == current) return
        try {
            val params = player.playbackParams ?: PlaybackParams()
            params.speed = speed.coerceIn(0.25f, 3.0f)
            player.playbackParams = params
            speedAppliedTo = player
            speedApplied = speed
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply playback speed: ${e.message}")
        }
    }

    private fun requestAudioFocus() {
        try {
            val am = audioManager ?: return
            // Already ours: asking again would only create one more entry in the system's focus stack.
            if (audioFocusHeld) return
            val result: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                    .also { focusRequest = it }
                result = am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                result = am.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
            audioFocusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (_: Exception) {}
    }

    private fun abandonAudioFocus() {
        try {
            resumeOnFocusGain = false
            audioFocusHeld = false
            if (duckedForFocus) {
                duckedForFocus = false
                applyOutputVolume()
            }
            val am = audioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusChangeListener)
            }
        } catch (_: Exception) {}
    }
}
