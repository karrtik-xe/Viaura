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
    internal const val TAG = "AudioPlaybackManager"
    /** How many upcoming online tracks are cached in the background while the current one plays. */
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    internal var mediaPlayer: MediaPlayer? = null
    internal var progressJob: Job? = null
    internal var audioManager: AudioManager? = null
    internal var focusRequest: AudioFocusRequest? = null

    // ONE listener object for the whole life of the player. A new listener per request makes the system treat every
    // request as a different client: the previous one then receives AUDIOFOCUS_LOSS and pauses the track that has just
    // started (a random cut right after tapping next / a new song).
    internal val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change -> handleAudioFocusChange(change) }
    @Volatile internal var audioFocusHeld: Boolean = false
    // Short sounds (notification, navigation prompt) only lower the music instead of pausing it.
    @Volatile internal var duckedForFocus: Boolean = false
    internal var volumeAppliedTo: MediaPlayer? = null
    internal var volumeApplied: Float = -1f
    internal var applicationContext: Context? = null

    // Real-Time Hardware-Accelerated Audio Effects (Zero-glitch live equalizer)
    internal var equalizer: Equalizer? = null
    internal var bassBoost: BassBoost? = null
    internal var loudnessEnhancer: LoudnessEnhancer? = null
    internal var virtualizer: Virtualizer? = null
    internal val smartAudioSessionDsp = SmartAudioSessionDsp()
    internal var activeAudioSessionId: Int = 0
    internal var activeVolumeShaper: VolumeShaper? = null
    internal var retiringFadeJob: Job? = null
    internal var retiringPlayerRef: MediaPlayer? = null
    internal var retiringEffectsRef: List<android.media.audiofx.AudioEffect>? = null

    internal var isEqEnabled: Boolean = true
    internal var eqGain60: Float = 0f
    internal var eqGain230: Float = 0f
    internal var eqGain910: Float = 0f
    internal var eqGain3600: Float = 0f
    internal var eqGain14000: Float = 0f
    internal var eqUse10Band: Boolean = false
    internal var eqGains10: FloatArray = FloatArray(10)
    internal var eqVolumeBoostDb: Float = 0f
    internal var isHeadphoneSurroundEnabled: Boolean = false

    internal var gaplessAttachedTrackId: Long? = null
    internal var crossfadeTriggeredGeneration: Long = -1L
    internal var eqLoadedOnce: Boolean = false

    // State Flows
    internal val _currentTrack = MutableStateFlow<AudioTrackItem?>(null)
    val currentTrack = _currentTrack.asStateFlow()

    internal val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    internal val _isBuffering = MutableStateFlow(false)
    val isBuffering = _isBuffering.asStateFlow()

    // True while lyrics for the current track are being searched (embedded / .lrc / online).
    internal val _isFetchingLyrics = MutableStateFlow(false)
    val isFetchingLyrics = _isFetchingLyrics.asStateFlow()

    internal val _lyricsModel = MutableStateFlow<Lyrics?>(null)
    val lyricsModel = _lyricsModel.asStateFlow()

    internal val _activeLyricsProvider = MutableStateFlow<LyricsProvider?>(null)
    val activeLyricsProvider = _activeLyricsProvider.asStateFlow()

    internal val _lyricsSourceType = MutableStateFlow(LyricsSourceType.LOCAL)
    val lyricsSourceType = _lyricsSourceType.asStateFlow()

    internal val _audioVolumeLimit = MutableStateFlow(100)
    val audioVolumeLimit = _audioVolumeLimit.asStateFlow()
    @Volatile internal var volumeLimitLoaded = false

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
    internal val embeddedLyricsByPath = ConcurrentHashMap<String, Lyrics>()
    internal val onlineLyricsByPath = ConcurrentHashMap<String, Lyrics>()
    internal val onlineProviderByPath = ConcurrentHashMap<String, LyricsProvider>()
    @Volatile internal var preferredLyricsProvider: LyricsProvider? = null
    internal var lyricsJob: Job? = null

    internal var streamResolutionJob: Job? = null
    internal var streamPreloadJob: Job? = null
    internal var prepareTimeoutJob: Job? = null
    @Volatile internal var networkObserverRegistered: Boolean = false

    internal fun ensureNetworkObserver(context: Context) {
        if (networkObserverRegistered) return
        val appCtx = context.applicationContext
        if (applicationContext == null) applicationContext = appCtx
        synchronized(this) {
            if (networkObserverRegistered) return
            networkObserverRegistered = true
        }
        com.example.util.network.NetworkMonitor.register(appCtx)
        com.example.util.network.NetworkMonitor.addListener(
            com.example.util.network.NetworkMonitor.NetworkChangeListener { isAvailable ->
                if (!isAvailable) return@NetworkChangeListener
                com.example.util.OnlineMusicService.resetNetworkState()
                preloadedOnlineStreams.clear()
                scope.launch(Dispatchers.Main) {
                    val track = _currentTrack.value ?: return@launch
                    val isOnline = track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                    if (!isOnline) return@launch
                    val videoUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                    if ((_isBuffering.value || !mediaPlayerPrepared) && !userExplicitlyPaused) {
                        Log.i(TAG, "Network restored while buffering '${track.title}'; resetting & retrying stream")
                        OnlineAudioCache.invalidateStreamUrl(appCtx, videoUrl)
                        trackRetryCount = 0
                        val resumeAt = _currentPositionMs.value
                        startMediaPlayer(appCtx, track.copy(uri = Uri.EMPTY), startPositionMs = resumeAt)
                    } else {
                        preloadUpcomingOnlineStreams()
                    }
                }
            }
        )
    }

    // Standby player for the NEXT online track, prepared for stream playback.
    internal var standbyPlayer: MediaPlayer? = null
    internal var standbyTrackId: Long? = null
    internal var standbyPrepared: Boolean = false

    // Incremented for every (non-seamless) player start; lets a seamless hand-off detect that it
    // has been superseded by a newer start.
    @Volatile
    internal var startToken: Long = 0L
    internal val preloadedOnlineStreams = ConcurrentHashMap<String, String>()

    // Guards MediaPlayer callbacks from an older, rapidly-replaced player instance.
    // This prevents late onCompletion/onError events from restarting the wrong track.
    internal var playbackGeneration: Long = 0L
    @Volatile
    internal var mediaPlayerPrepared: Boolean = false

    // Exponential-backoff network retry and stall tracking
    @Volatile
    internal var trackRetryCount: Int = 0
    @Volatile
    internal var lastRetriedTrackId: Long? = null

    // Audio focus & user pause tracking (prevents microphone / keyboard voice typing from auto-starting music)
    @Volatile
    internal var userExplicitlyPaused: Boolean = false

    @Volatile
    internal var resumeOnFocusGain: Boolean = false

    internal val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs = _currentPositionMs.asStateFlow()

    internal val _durationMs = MutableStateFlow(0L)
    val durationMs = _durationMs.asStateFlow()

    internal val _queue = MutableStateFlow<List<AudioTrackItem>>(emptyList())
    val queue = _queue.asStateFlow()

    internal val _currentIndex = MutableStateFlow(0)
    val currentIndex = _currentIndex.asStateFlow()

    internal val _isShuffle = MutableStateFlow(false)
    val isShuffle = _isShuffle.asStateFlow()

    internal var originalQueue: List<AudioTrackItem> = emptyList()

    internal val _repeatMode = MutableStateFlow(AudioRepeatMode.ALL)
    val repeatMode = _repeatMode.asStateFlow()

    internal val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed = _playbackSpeed.asStateFlow()

    internal val _isFullScreenOpen = MutableStateFlow(false)
    val isFullScreenOpen = _isFullScreenOpen.asStateFlow()

    internal val _isMiniPlayerVisible = MutableStateFlow(false)
    val isMiniPlayerVisible = _isMiniPlayerVisible.asStateFlow()

    // A-B Loop State Flows
    internal val _loopPointA = MutableStateFlow<Long?>(null)
    val loopPointA = _loopPointA.asStateFlow()

    internal val _loopPointB = MutableStateFlow<Long?>(null)
    val loopPointB = _loopPointB.asStateFlow()

    internal val _isABLoopActive = MutableStateFlow(false)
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


    internal val lyricsPrefetched = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    internal val lyricsPrefetchTried = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    internal var lyricsPrefetchJob: Job? = null
    internal var fxAppliedEqKey: String? = null
    internal var fxAppliedBassKey: String? = null
    internal var fxAppliedLoudnessKey: String? = null
    internal var fxAppliedVirtKey: String? = null
    internal var focusPauseJob: Job? = null
    internal var volumeRampJob: Job? = null
    internal var startFadePlayer: MediaPlayer? = null
    internal var speedAppliedTo: MediaPlayer? = null
    internal var speedApplied: Float = 1.0f

    fun playRecentTrack(
        context: Context,
        resume: com.example.util.AudioPlaybackResume,
        startFromBeginning: Boolean = false,
        sessionQueue: List<AudioTrackItem> = emptyList()
    ): Boolean = playRecentTrackImpl(context, resume, startFromBeginning, sessionQueue)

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

    fun removeFromQueue(index: Int) = removeFromQueueImpl(index)

    fun reorderQueue(fromIndex: Int, toIndex: Int) = reorderQueueImpl(fromIndex, toIndex)

    fun setLyricsForCurrentTrack(lyrics: String) = setLyricsForCurrentTrackImpl(lyrics)

    /**
     * Applies lyrics/metadata to the track [id] wherever it lives (current track and queue) without
     * touching anything else, so a late result can never overwrite newer state with a stale copy.
     */
    internal fun applyTrackUpdate(id: Long, transform: (AudioTrackItem) -> AudioTrackItem) {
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
    ) = applyEditedTrackMetadataImpl(context, trackId, title, artist, album, lyricsText)

    fun applyEditedLyrics(track: AudioTrackItem, lrcText: String) =
        applyEditedLyricsImpl(track, lrcText)

    /**
     * Lyrics pipeline for local and online tracks. Delegated to `AudioLyricsAndMetadataCoordinator.kt`.
     */
    fun loadLyricsFor(
        context: Context,
        track: AudioTrackItem,
        forceOnline: Boolean = false,
        provider: LyricsProvider? = preferredLyricsProvider,
    ) = loadLyricsForImpl(context, track, forceOnline, provider)

    /** Re-run online lookup for the current track (the Search Online action). */
    fun searchLyricsOnline(context: Context) {
        val cur = _currentTrack.value ?: return
        loadLyricsFor(context, cur, forceOnline = true, provider = preferredLyricsProvider)
    }

    /** Provider selection is session-scoped, matching Xe; null restores automatic best-match mode. */
    fun searchLyricsWithProvider(context: Context, provider: LyricsProvider?) {
        preferredLyricsProvider = provider
        val cur = _currentTrack.value ?: return
        loadLyricsFor(context, cur, forceOnline = true, provider = provider)
    }

    /** Switch the displayed model without overwriting the underlying library lyrics string. */
    fun selectLyricsSource(sourceType: LyricsSourceType) = selectLyricsSourceImpl(sourceType)

    /** Current provider list used by the lyrics picker. */
    fun lyricsProviders(): List<LyricsProvider> = OnlineLyricsService.providers()

    fun updateQueue(newQueue: List<AudioTrackItem>) = updateQueueImpl(newQueue)

    /** Ids of tracks the user explicitly queued with "Play next", most recent first. */
    internal val pendingNextIds = mutableListOf<Long>()

    internal fun consumePending(trackId: Long) {
        pendingNextIds.remove(trackId)
    }

    fun playNext(track: AudioTrackItem) = playNextImpl(track)

    fun playNextAll(tracks: List<AudioTrackItem>) = playNextAllImpl(tracks)

    fun playLast(track: AudioTrackItem) = playLastImpl(track)

    fun playTrack(
        context: Context,
        track: AudioTrackItem,
        newQueue: List<AudioTrackItem> = emptyList(),
        startPositionMs: Long = 0L,
        continueIfCurrent: Boolean = true
    ) = playTrackImpl(context, track, newQueue, startPositionMs, continueIfCurrent)

    internal var queueSnapshotJob: Job? = null

    /** Saves the queue a moment after it last changed (so the Recent button can restore it after a restart). */
    internal fun saveQueueSnapshotSoon() {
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
    internal fun onQueueOrderChanged() {
        saveQueueSnapshotSoon()
        val ctx = applicationContext ?: return
        if (_currentTrack.value == null) return
        prepareStandbyForUpcoming(ctx)
        prefetchUpcomingLyrics()
    }

    internal fun prefetchUpcomingLyrics(count: Int = 3) = prefetchUpcomingLyricsImpl(count)

    internal suspend fun prefetchLyricsFor(context: Context, track: AudioTrackItem) = prefetchLyricsForImpl(context, track)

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

    internal fun applyPlaybackSpeed(speed: Float) {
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
        prepareTimeoutJob?.cancel()
        prepareTimeoutJob = null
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

}
