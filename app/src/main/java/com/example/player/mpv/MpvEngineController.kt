package com.example.player

import com.example.ui.components.StyledIcon

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.view.SurfaceHolder
import android.widget.Toast
import com.example.ui.state.HwAccelMode
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowBackIos
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ui.screens.SubtitleCue
import com.example.ui.screens.AssParser
import com.example.ui.screens.getPlayableFilePath
import com.example.util.AppStorageManager
import com.example.util.CustomSubtitlePersistenceManager
import com.example.util.SubtitleSessionMemory
import com.example.util.MkvManagerEngine
import com.example.util.NetworkBypass
import com.example.util.StreamRequestOptions
import com.example.ai.AiFeaturesSettings
import com.example.ai.SubtitleTranslationService
import com.example.ai.TranslateLanguages
import android.os.ParcelFileDescriptor
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MpvPlayerController {
    // Guards against use-after-release: once the player screen is exited we tear this
    // controller down immediately (see release()). Any late/queued callback or coroutine
    // tick that still fires afterwards (surface callbacks, polling loop, pending seeks)
    // must no-op instead of touching a destroyed native mpv session, which is what caused
    // crashes when the user tapped something immediately after leaving the player.
    @Volatile
    private var isReleased = false
    @Volatile
    private var mpvView: VideoPlayerMpvView? = null
    private val releaseGuard = Any()
    private var pollingJob: Job? = null
    private var currentFilePath: String? = null
    private var subtitlesLoadedOnce = false
    private val loadedExternalSubtitles = mutableListOf<String>()
    private val externalSubtitlesMap = mutableMapOf<String, String>()
    /** Names of subtitle tracks that came with an online / provider stream: listed under Built-in (they can't be removed like uploads). */
    private val builtInSubtitleNames: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Until this time a refresh-seek caused by a subtitle change is not shown as buffering. */
    @Volatile private var subtitleOpUntilMs = 0L
    @Volatile private var lastTrackChangeAt = 0L

    /** The subtitle called [name] belongs to the stream itself (listed as Built-in, not as an upload). */
    fun markBuiltInSubtitle(name: String) {
        if (name.isNotBlank()) builtInSubtitleNames.add(name.trim().lowercase(Locale.ROOT))
    }

    private fun isBuiltInSubtitleName(name: String): Boolean =
        name.isNotBlank() && builtInSubtitleNames.contains(name.trim().lowercase(Locale.ROOT))

    private fun markSubtitleOp() {
        subtitleOpUntilMs = System.currentTimeMillis() + 3_000L
    }
    private val subtitleTrackSourcePaths = mutableMapOf<Int, String>()
    private val subtitleTrackExtractorIndices = mutableMapOf<Int, Int>()
    private val loadedExternalAudios = mutableListOf<String>()
    private val externalAudiosMap = mutableMapOf<String, String>()
    private val externalAudiosLangMap = mutableMapOf<String, String>()
    private var lastSurfaceRefreshTimestamp = 0L

    var preferredSubtitleTrackNumber: Int? = null

    /**
     * While true no subtitle is auto-selected (neither by mpv's default pick nor by the fallback in
     * refreshTracksAndChapters): a saved per-video subtitle selection is about to be restored and
     * must not be overridden or flashed over by a default track. Always released by the caller.
     */
    @Volatile
    var holdSubtitleAutoSelect: Boolean = false

    fun releaseSubtitleAutoSelectHold() {
        holdSubtitleAutoSelect = false
    }

    /**
     * `sub-reload` (used by Override ASS/SSA, font and style changes) unloads and re-adds the
     * subtitle, so for a moment mpv reports "no subtitle selected" and the re-added external
     * track may even get a new id. That transient state must never be mistaken for "the user has
     * nothing selected": the track list refresh would otherwise auto-pick another track (and
     * switch Override OFF), which looks like the subtitle un-selecting itself.
     */
    @Volatile private var subtitleReloadUntilMs = 0L

    /**
     * Storage key of an uploaded/pasted subtitle's edits. It includes the VIDEO it is used with,
     * so the same subtitle text used in another video gets its own independent edits (embedded
     * subtitles were already per video).
     */
    private fun externalSubtitleKey(text: String): String {
        val video = currentFilePath
        return AdvancedAssStyleEngine.contentKey(if (video.isNullOrBlank()) text else "$video\u0000$text")
    }

    private fun markSubtitleReload() {
        subtitleReloadUntilMs = System.currentTimeMillis() + 2500L
    }

    /** Identity of the track the user picked for THIS video, to find it again if its id changes. */
    @Volatile private var userSubtitleIdentity: String? = null

    private fun subtitleIdentity(t: PlayerMediaTrack): String =
        (if (t.isExternal) "ext|" + t.originalFilename.ifBlank { t.title } else "emb|" + t.title + "|" + t.language + "|" + t.codec)

    /**
     * The track the user explicitly chose in this video, if it is still present (by id, or - when
     * mpv re-created it with a new id - by identity). Returns null if the user never picked one.
     */
    private fun findUserSelectedSubtitle(list: List<PlayerMediaTrack>): PlayerMediaTrack? {
        val logical = lastActiveSubtitleTrackId
        if (logical <= 0 || isSubtitleExplicitlyDisabled) return null
        list.firstOrNull { it.id == logical }?.let { return it }
        val ident = userSubtitleIdentity ?: return null
        return list.firstOrNull { subtitleIdentity(it) == ident }
    }

    // Track discovery bookkeeping (see startPolling / discoverTracksPromptly)
    @Volatile private var trackDiscoveryStartedAt = 0L
    @Volatile private var lastTrackListCount = -1
    @Volatile private var lastTrackRefreshAt = 0L

    // Live subtitle preferences supplied by the Settings screen. These are applied
    // before every new media load and can also be changed while playback is active.
    private var subtitleAutoLoadExternal = true
    private var subtitleOverrideAssSsa = false
    // The raw "Override ASS/SSA Styles" toggle exactly as set in the Subtitle Style panel
    // (PlayerSettings.overrideAssSsaSubtitles). [subtitleOverrideAssSsa] above instead stores
    // the EFFECTIVE, per-track value actually applied to mpv (it is forced to true for non-
    // ASS/SSA formats, which used to silently clobber the user's real preference). Every place
    // that needs to know "did the user turn this switch on" - in particular whenever the
    // selected subtitle TRACK changes - must read this field, not [subtitleOverrideAssSsa].
    @Volatile private var subtitleOverrideAssSsaUserPref = false
    private var subtitleScaleWithWindow = true
    private var subtitleFontDirectory: String? = null
    private var subtitleFontFamily: String? = null
    private var subtitleScale = 1.0
    private var subtitlePosition = 100.0
    private var subtitleBlendWithVideo = false
    private var subtitleBold = false
    private var subtitleItalic = false
    private var subtitleUnderline = false
    private var subtitleAlignment = "center"
    private var subtitleFontSize = 52.0
    private var subtitleBorderStyle = "outline_shadow"
    private var subtitleBorderSize = 3.0
    private var subtitleShadowOffset = 1.5
    private var subtitleTextColor = "1.0/1.0/1.0/1.0"
    private var subtitleBorderColor = "0.0/0.0/0.0/1.0"
    private var subtitleBackgroundColor = "0.0/0.0/0.0/0.60"
    private var subtitleShadowColor = "0.0/0.0/0.0/0.75"
    private var subtitleUsesGeneratedAss = false
    private var lastAppliedFontDirectory: String? = null

    /** Prepared (cached) subtitle file path -> the original subtitle file it was built from. */
    private val preparedSubtitleSources = ConcurrentHashMap<String, File>()
    private var lastSelectedFontKey: String? = null

    /**
     * The user picked (or cleared) a subtitle font. Remember it for the subtitle preparation code,
     * then rebuild the already loaded external subtitle files so that font (plus the Go Noto glyph
     * fallback for characters it lacks) shows up right away, without touching playback.
     */
    private fun onSelectedSubtitleFontChanged(fontFamily: String?) {
        val forceFont = subtitleOverrideAssSsaUserPref && !advancedAssGoverning
        val key = fontFamily?.trim().orEmpty() + "|force=" + forceFont
        if (key == lastSelectedFontKey) return
        lastSelectedFontKey = key
        SubtitleFontManager.forceSelectedFontOnAss = forceFont
        SubtitleFontManager.setSelectedFont(fontFamily)
        val ctx = mpvView?.context ?: return
        // Edited / pasted (raw) copies carry the font inside their text: rebuild them too.
        if (rawEditorEnabled || rawBindings.isNotEmpty()) scheduleAdvancedAssSync()
        // Embedded ASS/SSA tracks are not rewritten by us; libass caches the font it resolved for
        // each style, so a live font change only shows up after the track is re-initialised.
        val refreshEmbeddedAss = preparedSubtitleSources.isEmpty() && isCurrentSubtitleNativeAssSsa()
        if (preparedSubtitleSources.isEmpty() && !refreshEmbeddedAss) return
        playerScope.launch {
            try {
                if (refreshEmbeddedAss) {
                    withMpvLock(Unit) { v ->
                        try {
                            val sid = v.mpv.getPropertyInt("sid") ?: 0
                            if (sid > 0) {
                                v.mpv.setPropertyString("sid", "no")
                                v.mpv.setPropertyInt("sid", sid)
                            }
                        } catch (_: Throwable) {}
                    }
                    nudgeRedrawIfPaused()
                    return@launch
                }
                var changed = false
                for ((prepared, source) in preparedSubtitleSources.entries.toList()) {
                    if (!source.exists()) continue
                    val before = try { File(prepared).takeIf { it.exists() }?.readText() } catch (_: Throwable) { null }
                    val newPath = UniversalSubtitleEngine.prepareSubtitleForPlayback(
                        context = ctx,
                        file = source,
                        videoFps = _estimatedFps.value.takeIf { it > 0.0 } ?: 24.0,
                        videoPath = currentFilePath
                    )
                    if (newPath != prepared) continue
                    val after = try { File(prepared).readText() } catch (_: Throwable) { null }
                    if (before != after) changed = true
                }
                if (changed) {
                    withMpvLock(Unit) { v ->
                        try { markSubtitleReload(); v.mpv.command("sub-reload") } catch (_: Throwable) {}
                    }
                    nudgeRedrawIfPaused()
                }
            } catch (_: Throwable) {}
        }
    }

    // Google Fonts auto-download: when fonts used by an ASS/SSA subtitle finish downloading, the
    // subtitle is rebuilt / re-initialised so libass picks up the real font instead of the fallback.
    private val googleFontsListener: () -> Unit = { onGoogleFontsInstalled() }
    init {
        GoogleFontsManager.addListener(googleFontsListener)
    }

    private fun onGoogleFontsInstalled() {
        if (isReleased) return
        val ctx = mpvView?.context ?: return
        if (rawEditorEnabled || rawBindings.isNotEmpty()) scheduleAdvancedAssSync()
        playerScope.launch {
            try {
                // External ASS/SSA files go through our own preparation (missing fonts replaced by
                // the fallback): rebuild them now that the font exists.
                var changed = false
                for ((prepared, source) in preparedSubtitleSources.entries.toList()) {
                    if (!source.exists()) continue
                    val before = try { File(prepared).takeIf { it.exists() }?.readText() } catch (_: Throwable) { null }
                    val newPath = UniversalSubtitleEngine.prepareSubtitleForPlayback(
                        context = ctx,
                        file = source,
                        videoFps = _estimatedFps.value.takeIf { it > 0.0 } ?: 24.0,
                        videoPath = currentFilePath
                    )
                    if (newPath != prepared) continue
                    val after = try { File(prepared).readText() } catch (_: Throwable) { null }
                    if (before != after) changed = true
                }
                // Embedded ASS/SSA tracks are read by libass directly; it only re-scans the fonts
                // folder when the track is re-initialised.
                val selected = _subtitleTracks.value.firstOrNull { it.isSelected }
                // Any embedded text track (ASS, SSA, SRT, WebVTT): a font may have just been handed to libass.
                val embeddedAss = selected != null && !selected.isExternal
                if (embeddedAss) {
                    withMpvLock(Unit) { v ->
                        try {
                            val sid = v.mpv.getPropertyInt("sid") ?: 0
                            if (sid > 0) {
                                v.mpv.setPropertyString("sid", "no")
                                v.mpv.setPropertyInt("sid", sid)
                            }
                        } catch (_: Throwable) {}
                    }
                } else if (changed) {
                    withMpvLock(Unit) { v ->
                        try { markSubtitleReload(); v.mpv.command("sub-reload") } catch (_: Throwable) {}
                    }
                }
                if (embeddedAss || changed) nudgeRedrawIfPaused()
            } catch (_: Throwable) {}
        }
    }

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(60000L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    // ---- imported M3U / IPTV streams (opened directly by mpv) ----
    /** True while the opened stream has no known duration (live TV). Never true for normal videos. */
    private val _isLiveStream = MutableStateFlow(false)
    val isLiveStream: StateFlow<Boolean> = _isLiveStream.asStateFlow()

    /** The window a live stream can really be seeked in (DVR). null = not seekable: the seek bar stays inactive. */
    private val _liveSeekRange = MutableStateFlow<LiveSeekRange?>(null)
    val liveSeekRange: StateFlow<LiveSeekRange?> = _liveSeekRange.asStateFlow()

    @Volatile private var directStreamMode = false
    /** A provider (plugin) movie / episode: opened like a direct stream, but tuned for a long on-demand video, not live TV. */
    @Volatile private var providerVodMode = false
    @Volatile private var directStreamStarted = false
    @Volatile private var directStreamErrorShown = false
    @Volatile private var directStreamLoadStartedAt = 0L
    @Volatile private var onlineLoadRetries = 0
    @Volatile private var liveReconnects = 0
    @Volatile private var lastLiveReconnectAt = 0L
    @Volatile private var isRetryLoad = false
    @Volatile private var streamOptionsApplied = false
    /** "http_proxy=..." of the local AntiDPI / DNS-over-HTTPS proxy for the stream being opened (null = direct connection). */
    @Volatile private var bypassProxyOption: String? = null
    /** The local proxy's option when the proxy is available for this stream (it is used on one attempt and skipped on the other). */
    @Volatile private var proxyCandidate: String? = null
    @Volatile private var streamHost: String? = null
    /** Host -> true when the stream only started through the proxy, false when it started on a direct connection. */
    private val streamHostUsesProxy = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    /** Silent retries of a direct stream that never starts, before the error is shown (the player lowers it when another server can take over). */
    @Volatile var directStreamMaxRetries: Int = 3
    /** mpv's hls-bitrate: "max" (default) or the BANDWIDTH of the HLS rendition the user / Auto picked. */
    @Volatile private var hlsBitrate: String = "max"

    // ---- adaptive quality support: CloudStream's ExoPlayer lowers the quality by itself when the connection is too slow,
    // mpv's HLS demuxer cannot, so the player screen steps the quality down when the stream keeps running dry ----
    private val rebufferTimes = java.util.concurrent.CopyOnWriteArrayList<Long>()
    @Volatile private var lastPausedForCache = false
    @Volatile private var lastSeekAt = 0L

    // ---- smooth seeking ----
    // mpv answers a seek asynchronously: until it has landed, "time-pos" still reports the OLD position. Publishing that made the
    // seek bar jump back for a moment and then forward again. While a seek is pending the polled value is therefore not published
    // until it is near where the seek is going to (or 2.5 s passed).
    @Volatile private var seekPendingTargetMs = -1L
    @Volatile private var seekPendingAt = 0L
    @Volatile private var lastScrubSeekAt = 0L
    /** 0 = a normal seek, 1 = scrubbing: a key frame was shown and the exact seek is still to come, 2 = that exact seek was sent. */
    @Volatile private var seekStage = 0
    @Volatile private var lastScrubIssueAt = 0L
    private val SCRUB_MIN_STEP_MS = 250L
    private var trailingExactSeekJob: kotlinx.coroutines.Job? = null
    private var scrubIssueJob: kotlinx.coroutines.Job? = null
    /** The spot the last key-frame seek of a scrub was sent to, and the newest spot the finger chose (the exact seek goes there). */
    @Volatile private var lastScrubIssuedTargetMs = -1L
    @Volatile private var scrubFinalTargetMs = -1L
    /** Scrub audio: every key-frame seek flushes the sound and plays a few ms of the old spot again (a stutter loop), so the sound is muted while scrubbing. */
    @Volatile private var scrubMuted = false
    @Volatile private var scrubUserMuted = false
    @Volatile private var lastScrubDir = 0
    @Volatile private var settledScrubTargetMs = -1L
    private var scrubUnmuteJob: kotlinx.coroutines.Job? = null

    private var scrubAudioJob: kotlinx.coroutines.Job? = null

    /**
     * mpv answers a property change only when its core thread is free, and during a seek that thread is busy: changing "mute" on the
     * calling (touch / UI) thread made the finger gesture wait for the seek (the lag). Both changes therefore run on a background
     * thread, one after the other, and the UI thread never waits for mpv.
     */
    private fun muteForScrub() {
        if (scrubMuted) {
            // a pending "sound back" from the previous scrub is cancelled: the finger moves again
            scrubUnmuteJob?.cancel()
            scrubUnmuteJob = null
            return
        }
        scrubMuted = true
        val previous = scrubAudioJob
        scrubAudioJob = playerScope.launch(Dispatchers.Default) {
            try { previous?.join() } catch (_: Throwable) {}
            withMpvLock(Unit) { v ->
                try {
                    scrubUserMuted = v.mpv.getPropertyBoolean("mute") == true
                    if (!scrubUserMuted) v.mpv.setPropertyBoolean("mute", true)
                } catch (_: Throwable) {}
            }
        }
    }

    /**
     * Sound returns right after the exact seek was sent: unmute while the volume is 0, then rise to the user's volume in ~250 ms
     * (no step, no burst). Never over the user's own mute. No polling of mpv.
     */
    private fun unmuteAfterScrub() {
        if (!scrubMuted) return
        scrubUnmuteJob?.cancel()
        val previous = scrubAudioJob
        val job = playerScope.launch(Dispatchers.Default) {
            try { previous?.join() } catch (_: Throwable) {}
            delay(60L)
            var ramp = false
            kotlinx.coroutines.withContext(NonCancellable) {
                if (scrubMuted) {
                    scrubMuted = false
                    if (!scrubUserMuted) {
                        withMpvLock(Unit) { v ->
                            try {
                                v.mpv.setPropertyDouble("volume", currentVolumeLevel * 0.25)
                                v.mpv.setPropertyBoolean("mute", false)
                            } catch (_: Throwable) {}
                        }
                        ramp = true
                    }
                }
            }
            if (ramp) {
                try {
                    for (i in 1..6) {
                        if (scrubMuted || isReleased) break
                        val vol = currentVolumeLevel.toDouble() * (0.25 + 0.75 * (i / 6.0))
                        withMpvLock(Unit) { v -> try { v.mpv.setPropertyDouble("volume", vol) } catch (_: Throwable) {} }
                        delay(18L)
                    }
                } finally {
                    kotlinx.coroutines.withContext(NonCancellable) {
                        if (!scrubMuted && !isReleased && !audioSwitchVolumeLowered) {
                            withMpvLock(Unit) { v -> try { v.mpv.setPropertyDouble("volume", currentVolumeLevel.toDouble()) } catch (_: Throwable) {} }
                        }
                    }
                }
            }
        }
        scrubUnmuteJob = job
        scrubAudioJob = job
    }

    private fun publishPolledPosition(realMs: Long, paused: Boolean) {
        val target = seekPendingTargetMs
        if (target >= 0L) {
            val now = System.currentTimeMillis()
            val age = now - seekPendingAt
            if (seekStage == 1) {
                // scrubbing: the picture is a key frame that can be seconds away from the chosen spot, and the exact seek follows a moment
                // later. Publishing the key frame's time made the bar jump back and then forward: the chosen spot stays shown until the
                // exact seek has landed (safety: not longer than 3 s after the last scrub move)
                if (now - lastScrubSeekAt <= 3000L) return
                seekPendingTargetMs = -1L
                seekStage = 0
            } else {
                val expected = target + if (paused) 0L else age
                val landed = if (seekStage == 2) {
                    // the exact seek has landed when the position lies between the chosen spot and where playback would be by now
                    realMs >= target - 350L && realMs <= expected + 350L
                } else {
                    kotlin.math.abs(realMs - expected) <= 1200L
                }
                if (age > 2500L || landed) {
                    seekPendingTargetMs = -1L
                    seekStage = 0
                } else return
            }
        }
        _currentPositionMs.value = realMs
    }

    /** How many times the stream ran dry (seeks do not count) in the last [windowMs] milliseconds. */
    fun rebuffersWithin(windowMs: Long): Int {
        val limit = System.currentTimeMillis() - windowMs
        return rebufferTimes.count { it >= limit }
    }

    fun clearRebufferHistory() {
        rebufferTimes.clear()
    }
    /** Headers (User-Agent / Referer / ...) a Network-tab link needs; set after [setOnlineStream], cleared by it. */
    @Volatile private var networkRequestOptions: StreamRequestOptions.Options? = null
    /** True when the previously opened file was a live/IPTV stream (its last frame must not linger on the next channel). */
    @Volatile private var lastLoadWasDirect = false

    private val _isBuffering = MutableStateFlow(true)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0)
    val playbackSpeed: StateFlow<Double> = _playbackSpeed.asStateFlow()

    private val _eofReached = MutableStateFlow(false)
    val eofReached: StateFlow<Boolean> = _eofReached.asStateFlow()

    /**
     * Local (offline) file that mpv cannot open / decode at all (corrupt, truncated, unsupported). The player screen leaves
     * silently when this turns true: no message, no retry loop, no crash.
     */
    private val _playbackFailed = MutableStateFlow(false)
    val playbackFailed: StateFlow<Boolean> = _playbackFailed.asStateFlow()
    private var failureWatchPath: String? = null
    private var failureWatchHealthyAt = 0L

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _droppedFrameCount = MutableStateFlow(0)

    private val _estimatedFps = MutableStateFlow(0.0)

    private val _isHwAccelActive = MutableStateFlow(true)

    private val _videoWidth = MutableStateFlow(0)
    val videoWidth: StateFlow<Int> = _videoWidth.asStateFlow()

    private val _videoHeight = MutableStateFlow(0)
    val videoHeight: StateFlow<Int> = _videoHeight.asStateFlow()

    private val _performanceStatus = MutableStateFlow("MediaCodec HW Accelerated")

    // Smart Auto Playback: what was detected / decided for the current video, and a one-off "lower resolution" suggestion.
    private val _smartPlaybackReport = MutableStateFlow<SmartPlaybackReport?>(null)
    val smartPlaybackReport: StateFlow<SmartPlaybackReport?> = _smartPlaybackReport.asStateFlow()
    private val _smartAdvice = MutableStateFlow<SmartLowerResolutionAdvice?>(null)
    val smartLowerResolutionAdvice: StateFlow<SmartLowerResolutionAdvice?> = _smartAdvice.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<PlayerMediaTrack>>(emptyList())
    val audioTracks: StateFlow<List<PlayerMediaTrack>> = _audioTracks.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<PlayerMediaTrack>>(emptyList())
    val subtitleTracks: StateFlow<List<PlayerMediaTrack>> = _subtitleTracks.asStateFlow()

    private val _secondarySubtitleTrackId = MutableStateFlow(0)
    val secondarySubtitleTrackId: StateFlow<Int> = _secondarySubtitleTrackId.asStateFlow()

    // Bumped whenever a subtitle track that the user never explicitly chose for THIS video (the
    // "next episode" / no-saved-selection auto-match below) silently drops "Override ASS/SSA
    // Styles" back to OFF, so the on-screen style panel/persisted setting can follow. Only ever
    // signals a reset to OFF - the video player screen must observe it and set its own
    // overrideAssSsaSubtitles to false when it fires. Turning it ON is always the user's own
    // explicit action in the style panel and never comes through this flow.
    private val _overrideAssSsaAutoResetEvent = MutableStateFlow(0L)
    val overrideAssSsaAutoResetEvent: StateFlow<Long> = _overrideAssSsaAutoResetEvent.asStateFlow()

    private val _chapters = MutableStateFlow<List<PlayerVideoChapter>>(emptyList())
    val chapters: StateFlow<List<PlayerVideoChapter>> = _chapters.asStateFlow()

    private val _lastCapturedFrame = MutableStateFlow<Bitmap?>(null)
    val lastCapturedFrame: StateFlow<Bitmap?> = _lastCapturedFrame.asStateFlow()

    private val _bufferedPositionMs = MutableStateFlow(0L)
    val bufferedPositionMs: StateFlow<Long> = _bufferedPositionMs.asStateFlow()

    // ---- Online (YouTube via NewPipeExtractor) streaming support ----
    // While true: 2-minute read-ahead cache is on, the separate audio streams are attached as external audio
    // tracks and local-file probing (MediaMetadataRetriever / MediaExtractor on a remote URL) is skipped.
    @Volatile var onlineStreamMode: Boolean = false
        private set
    @Volatile private var onlineAudioSources: List<OnlineAudioSource> = emptyList()
    @Volatile private var onlineAudioSelectedIndex: Int = 0
    @Volatile private var externalChapters: List<PlayerVideoChapter>? = null
    @Volatile private var streamingProfileApplied: Boolean = false
    /**
     * A link pasted in the Network tab (resolved by yt-dlp). It is played with the same mpv network settings as mpvRx's
     * web links: mpv's own cache, ONE bounded reconnect policy (5xx only, 5 tries, 20 s in total). The old profile
     * reconnected on every 4xx / 5xx and at EOF without any limit, so a refused or expired stream looped for minutes on
     * "Buffering" instead of starting or failing.
     */
    @Volatile private var webLinkMode: Boolean = false

    /** The request headers of the current Network-tab stream (for the "why did it not start" check). */
    @Volatile private var networkHeaderMap: Map<String, String> = emptyMap()

    @Volatile private var ytdlpMode: Boolean = false
    @Volatile private var archiveStreamMode: Boolean = false

    /** Call BEFORE [loadVideo] for every file. [enabled] = false for local files (clears leftovers of an online video). */
    fun setOnlineStream(
        enabled: Boolean,
        audios: List<OnlineAudioSource> = emptyList(),
        selectedAudioIndex: Int = 0,
        chapters: List<PlayerVideoChapter>? = null
    ) {
        directStreamMode = false
        providerVodMode = false
        webLinkMode = false
        ytdlpMode = false
        archiveStreamMode = false
        networkRequestOptions = null
        networkHeaderMap = emptyMap()
        hlsBitrate = "max"
        onlineStreamMode = enabled
        onlineAudioSources = if (enabled) audios else emptyList()
        onlineAudioSelectedIndex = selectedAudioIndex.coerceIn(0, (audios.size - 1).coerceAtLeast(0))
        externalChapters = if (enabled) chapters else null
        _chapters.value = externalChapters ?: emptyList()
        if (enabled) _isBuffering.value = true else _isBuffering.value = false
    }

    /** Call BEFORE [loadVideo] for an archive playlist video (ZIP / TAR local or link). */
    fun setArchiveStream(enabled: Boolean) {
        directStreamMode = false
        providerVodMode = false
        webLinkMode = false
        ytdlpMode = false
        networkRequestOptions = null
        networkHeaderMap = emptyMap()
        hlsBitrate = "max"
        onlineStreamMode = enabled
        archiveStreamMode = enabled
        if (enabled) _isBuffering.value = true else _isBuffering.value = false
    }

    /** Call right after [setOnlineStream] (true) and BEFORE [loadVideo] for a link of the Network tab (yt-dlp result). */
    fun setWebLinkStream(enabled: Boolean) {
        webLinkMode = enabled
    }

    /** Online video: chapters that became known after playback started (the player's chapter list updates at once). */
    fun updateExternalChapters(chapters: List<PlayerVideoChapter>) {
        externalChapters = chapters
        if (onlineStreamMode) _chapters.value = chapters
    }

    /** Call right after [setOnlineStream] (true) and BEFORE [loadVideo] for a web page that mpv's ytdl_hook (yt-dlp) plays. */
    fun setYtdlpStream(enabled: Boolean) {
        ytdlpMode = enabled
    }

    /**
     * Call right after [setOnlineStream] (true) and BEFORE [loadVideo] for an imported M3U/IPTV stream: the URL is then
     * opened directly by mpv, with the per-stream User-Agent / headers, and live-TV behaviour is detected.
     */
    fun setDirectStream(enabled: Boolean) {
        directStreamMode = enabled
        if (!enabled) {
            _isLiveStream.value = false
            _liveSeekRange.value = null
        }
    }

    /**
     * Call right after [setDirectStream] (true) for a provider movie / episode. The IPTV tuning of direct streams (30 s
     * read-ahead, 64 MiB, small probe) suits live channels; a long on-demand video buffers far less with a big read-ahead,
     * and its audio / subtitle tracks and chapters are found with a bigger probe.
     */
    fun setProviderVod(enabled: Boolean, startWaitSec: Double = 2.5, rebufferWaitSec: Double = 5.0) {
        providerVodMode = enabled
        // CloudStream's ExoPlayer: 2.5 s to start, 5 s after a stall. Vega's react-native-video: 1.5 s and 3 s (bufferConfig of its Player).
        providerStartWait = startWaitSec.toString()
        providerRebufferWait = rebufferWaitSec.toString()
    }

    /** Seconds of data mpv waits for before it starts / after it ran dry, for a provider video (see [setProviderVod]). */
    @Volatile private var providerStartWait: String = "2.5"
    @Volatile private var providerRebufferWait: String = "5.0"

    /** True once the current stream has really started playing (position moved): a failure after that is a dropped connection. */
    fun hasStartedPlayback(): Boolean = directStreamStarted

    /**
     * HLS quality: [bandwidth] = BANDWIDTH of the rendition to play (mpv picks the best one not above it), null = the best
     * one. Applies to the NEXT [loadVideo]; call [setOnlineStream] first (it resets this) and load afterwards.
     */
    /** Opens the stream that is loaded again at [positionMs] (HLS quality change). mpv drops external tracks on a reload, so they may be added again. */
    fun reloadCurrentStream(positionMs: Long) {
        val path = currentFilePath ?: return
        loadedExternalSubtitles.clear()
        loadedExternalAudios.clear()
        externalAudiosMap.clear()
        externalAudiosLangMap.clear()
        loadVideo(path, positionMs)
    }

    fun setHlsBitrate(bandwidth: Long?) {
        hlsBitrate = bandwidth?.takeIf { it > 0L }?.toString() ?: "max"
    }

    /**
     * Network-tab website streams are opened through the app's own loopback server (WebStreamProxy): the app fetches the stream
     * with the same engine that downloads these links, so mpv needs no DNS / TLS / header handling of its own for the website.
     */
    private fun proxied(path: String): String {
        if (!webLinkMode || !path.startsWith("http", true)) return path
        val ctx = mpvView?.context ?: return path
        return com.example.util.WebStreamProxy.wrap(ctx, path, networkHeaderMap)
    }

    /** Applies the stream's own User-Agent / referrer / headers (and clears them again for the next, different file). */
    /** Network tab: remember the HTTP headers the resolved link needs (call after [setOnlineStream], before [loadVideo]). */
    fun setNetworkRequestHeaders(headers: Map<String, String>) {
        if (headers.isEmpty()) { networkRequestOptions = null; networkHeaderMap = emptyMap(); return }
        networkHeaderMap = headers
        // headers that belong to the connection itself (yt-dlp may list them) are never handed to mpv: a forced Accept-Encoding
        // makes the server send compressed video bytes that ffmpeg can't read, and the player then only buffers
        val hopByHop = setOf("host", "range", "if-range", "accept-encoding", "content-length", "connection", "transfer-encoding", "te", "upgrade")
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value?.takeIf { it.isNotBlank() }
        val ref = headers.entries.firstOrNull { it.key.equals("Referer", true) || it.key.equals("Referrer", true) }?.value?.takeIf { it.isNotBlank() }
        val fields = headers.entries
            .filter { !it.key.equals("User-Agent", true) && !it.key.equals("Referer", true) && !it.key.equals("Referrer", true) && it.key.isNotBlank() && it.value.isNotBlank() && it.key.lowercase() !in hopByHop }
            .joinToString(",") { StreamRequestOptions.mpvListItem("${it.key}: ${it.value}") }
            .takeIf { it.isNotBlank() }
        networkRequestOptions = if (ua == null && ref == null && fields == null) null else StreamRequestOptions.Options(ua, ref, fields)
    }

    private fun applyStreamRequestOptions(view: VideoPlayerMpvView, filePath: String) {
        val options = networkRequestOptions ?: if (directStreamMode) StreamRequestOptions.forUrl(filePath) else null
        if (options == null && !streamOptionsApplied) return
        try {
            // a provider that names no User-Agent gets the browser one (the VLC one of the IPTV profile is refused by many sites)
            if (options?.userAgent != null) view.mpv.setPropertyString("user-agent", options.userAgent)
            else if (directStreamMode && options != null) view.mpv.setPropertyString("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            view.mpv.setPropertyString("referrer", options?.referrer ?: "")
            view.mpv.setPropertyString("http-header-fields", options?.headerFields ?: "")
            streamOptionsApplied = options != null
        } catch (_: Throwable) {}
    }

    /**
     * Start-up watchdog for Network-tab links. Before, only IPTV / direct
     * streams were watched: when mpv failed to open anything else (TLS handshake, refused request, bad option) it went idle and
     * the player stayed on "Buffering" for ever without any data flowing. Now a load that never starts is retried ONCE with
     * plain mpv network options (no custom lavf options, certificate check off for web links) and, if that fails too, an
     * error is shown.
     */
    private fun updateOpenWatchdog(view: VideoPlayerMpvView, posSec: Double?) {
        val now = System.currentTimeMillis()
        if (!directStreamStarted && posSec != null && posSec >= 0.0 && now - directStreamLoadStartedAt > 400L) {
            directStreamStarted = true
        }
        if (directStreamStarted || directStreamErrorShown) return
        val waited = now - directStreamLoadStartedAt
        val idle = try { view.mpv.getPropertyBoolean("idle-active") == true } catch (_: Throwable) { false }
        val failedFast = idle && waited > 4000L
        // A video inside a ZIP / TAR link is read through the app's own loopback server: a compressed (deflate) video has to be
        // unpacked from its start before the player gets the part it asks for, so opening it can legitimately take minutes. The
        // normal 40 s limit used to reload it again and again (and then say "did not start"), so it never played.
        val archive = archiveStreamMode
        val timedOut = waited > (if (archive) 300_000L else 40_000L)
        if (!failedFast && !timedOut) return
        val retryPath = currentFilePath
        if (onlineLoadRetries < 1 && !retryPath.isNullOrBlank()) {
            onlineLoadRetries++
            directStreamLoadStartedAt = now
            _isBuffering.value = true
            try {
                // the archive keeps its own read-ahead / reconnect options: they are what makes the loopback stream work
                if (!archive) applySafeNetworkFallback(view)
                view.mpv.command("loadfile", proxied(retryPath), "replace")
                view.mpv.setPropertyBoolean("pause", false)
            } catch (_: Throwable) {}
            return
        }
        directStreamErrorShown = true
        _isBuffering.value = false
        val url = retryPath
        val sent = HashMap<String, String>(networkHeaderMap)
        networkRequestOptions?.userAgent?.let { sent["User-Agent"] = it }
        networkRequestOptions?.referrer?.let { sent["Referer"] = it }
        if (!url.isNullOrBlank() && url.startsWith("http")) {
            playerScope.launch(Dispatchers.IO) {
                val reason = try {
                    val ctx = view.context.applicationContext
                    com.example.download.HttpFetch.checkPlay(ctx, url, sent)
                        ?: "The site sends the video, but the player could not open its format. Try another quality, or download it instead."
                } catch (t: Throwable) { "The video server could not be reached (${t.javaClass.simpleName})." }
                if (directStreamErrorShown) _errorMessage.value = "This video did not start. $reason"
            }
        } else {
            _errorMessage.value = "This video did not start."
        }
    }

    /** Plain mpv network behaviour for the one retry of [updateOpenWatchdog]: every network property back to mpv's defaults. */
    private fun applySafeNetworkFallback(view: VideoPlayerMpvView) {
        fun set(name: String, value: String) { try { view.mpv.setPropertyString(name, value) } catch (_: Throwable) {} }
        set("stream-lavf-o", "")
        set("demuxer-lavf-o", "allowed_extensions=ALL,extension_picky=0")
        set("demuxer-lavf-analyzeduration", "0")
        set("demuxer-lavf-probesize", "5000000")
        set("cache", "yes")
        set("cache-pause", "yes")
        set("cache-pause-wait", "1")
        set("cache-secs", "120")
        set("demuxer-readahead-secs", "20")
        set("demuxer-max-bytes", "64MiB")
        // Past data kept in memory: choosing another audio / subtitle track re-reads the current moment from here, not from the file or network.
        set("demuxer-max-back-bytes", "32MiB")
        set("hls-bitrate", "max")
        set("referrer", "")
        set("http-header-fields", "")
        // a certificate / CA-bundle problem looks exactly like "no data": the retry does not verify certificates
        set("tls-verify", "no")
        set("network-timeout", "30")
    }

    /** Live detection, seekable window and "stream cannot be played" detection for direct streams. Runs in the poll loop. */
    private fun updateDirectStreamState(view: VideoPlayerMpvView, posSec: Double?, durSec: Double?) {
        // A position read within the first moments of a load can still belong to the PREVIOUS channel; counting it as
        // "started" disabled the stuck-stream watchdog, so a channel that never opened just buffered forever.
        if (!directStreamStarted && posSec != null && posSec >= 0.0 && System.currentTimeMillis() - directStreamLoadStartedAt > 400L) {
            directStreamStarted = true
            // playing now: after a stall wait for 5 s of data before going on (ExoPlayer's bufferForPlaybackAfterRebufferMs)
            if (providerVodMode) try { view.mpv.setPropertyString("cache-pause-wait", providerRebufferWait) } catch (_: Throwable) {}
            // remember which route (direct / proxy) worked for this host: the next stream of it starts that way at once
            val host = streamHost
            if (host != null && proxyCandidate != null) streamHostUsesProxy[host] = bypassProxyOption != null
        }
        if (!directStreamStarted) {
            val waited = System.currentTimeMillis() - directStreamLoadStartedAt
            val idle = try { view.mpv.getPropertyBoolean("idle-active") == true } catch (_: Throwable) { false }
            // first attempt of a stream that has a proxy to fall back on: give up on this route sooner
            val limitMs = if (proxyCandidate != null && onlineLoadRetries == 0) 12000L else 30000L
            if (!directStreamErrorShown && ((idle && waited > 4000L) || waited > limitMs)) {
                // Internet can be briefly slow/unstable: silently retry the stream (up to 3 times, spinner stays on)
                // before telling the user the stream cannot be played.
                if (onlineLoadRetries < directStreamMaxRetries) {
                    onlineLoadRetries++
                    val retryPath = currentFilePath
                    if (!retryPath.isNullOrBlank()) {
                        _isBuffering.value = true
                        directStreamLoadStartedAt = System.currentTimeMillis()
                        try {
                            // the retry uses the other route: direct connection <-> local AntiDPI / DoH proxy
                            val candidate = proxyCandidate
                            if (candidate != null) {
                                bypassProxyOption = if (bypassProxyOption == null) candidate else null
                                applyStreamingProfile(view, true)
                            }
                            applyStreamRequestOptions(view, retryPath)
                            view.mpv.command("loadfile", proxied(retryPath), "replace")
                            view.mpv.setPropertyBoolean("pause", false)
                        } catch (_: Throwable) {}
                        return
                    }
                }
                directStreamErrorShown = true
                _isBuffering.value = false
                val url = currentFilePath
                val sent = HashMap<String, String>(networkHeaderMap)
                networkRequestOptions?.userAgent?.let { sent["User-Agent"] = it }
                networkRequestOptions?.referrer?.let { sent["Referer"] = it }
                if (!url.isNullOrBlank() && url.startsWith("http")) {
                    playerScope.launch(Dispatchers.IO) {
                        val reason = try {
                            val ctx = view.context.applicationContext
                            com.example.download.HttpFetch.checkPlay(ctx, url, sent)
                                ?: "The stream could not be decoded or its format is unsupported by this player."
                        } catch (t: Throwable) {
                            "Connection failed (${t.javaClass.simpleName})."
                        }
                        if (directStreamErrorShown) _errorMessage.value = reason
                    }
                } else {
                    _errorMessage.value = "This stream could not be played. It may be offline, expired, blocked or in an unsupported format."
                }
            }
            return
        }
        // an on-demand video whose duration is known never turns into "live" when mpv reports no duration for a moment
        val knownVod = providerVodMode && _durationMs.value > 0L
        val live = !(durSec != null && durSec > 0.0) && !knownVod
        if (_isLiveStream.value != live) _isLiveStream.value = live
        if (knownVod && !directStreamErrorShown) {
            // The server stopped sending the video far from its end and mpv gave up (bounded reconnects used up): report a real
            // error, so the next server takes over from this second (CloudStream: playerError -> nextMirror). Before, this
            // looked like the end of the video or like endless buffering.
            val idleNow = try { view.mpv.getPropertyBoolean("idle-active") == true } catch (_: Throwable) { false }
            if (idleNow && _durationMs.value - _currentPositionMs.value > 15_000L) {
                directStreamErrorShown = true
                _isBuffering.value = false
                _errorMessage.value = "The server stopped sending the video."
                return
            }
        }
        var range: LiveSeekRange? = null
        if (live) {
            try {
                if (view.mpv.getPropertyBoolean("seekable") == true) {
                    range = parseSeekableRange(view.mpv.getPropertyString("demuxer-cache-state"), posSec ?: 0.0)
                }
                val eof = view.mpv.getPropertyBoolean("eof-reached") == true
                if (eof && !directStreamErrorShown) {
                    // The server closed the connection: quietly reconnect a few times before giving up.
                    val now = System.currentTimeMillis()
                    if (now - lastLiveReconnectAt > 60000L) liveReconnects = 0
                    val retryPath = currentFilePath
                    if (liveReconnects < 4 && !retryPath.isNullOrBlank()) {
                        liveReconnects++
                        lastLiveReconnectAt = now
                        _isBuffering.value = true
                        try {
                            applyStreamRequestOptions(view, retryPath)
                            view.mpv.command("loadfile", proxied(retryPath), "replace")
                            view.mpv.setPropertyBoolean("pause", false)
                        } catch (_: Throwable) {}
                        return
                    }
                    directStreamErrorShown = true
                    _errorMessage.value = "The live stream ended or the connection was lost."
                }
            } catch (_: Throwable) {}
        }
        if (_liveSeekRange.value != range) _liveSeekRange.value = range
    }

    /** Reads mpv's demuxer-cache-state (JSON text) and returns the seekable range around the playhead, if any. */
    private fun parseSeekableRange(json: String?, posSec: Double): LiveSeekRange? {
        if (json.isNullOrBlank()) return null
        val array = Regex("\"seekable-ranges\"\\s*:\\s*\\[(.*?)\\]", RegexOption.DOT_MATCHES_ALL)
            .find(json)?.groupValues?.get(1) ?: return null
        val startRe = Regex("\"start\"\\s*:\\s*(-?[0-9.eE+-]+)")
        val endRe = Regex("\"end\"\\s*:\\s*(-?[0-9.eE+-]+)")
        val ranges = ArrayList<LiveSeekRange>()
        for (obj in Regex("\\{[^{}]*\\}").findAll(array)) {
            val text = obj.value
            val st = startRe.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            val en = endRe.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            if (en - st >= 3.0) ranges.add(LiveSeekRange((st * 1000.0).toLong(), (en * 1000.0).toLong()))
        }
        if (ranges.isEmpty()) return null
        val posMs = (posSec * 1000.0).toLong()
        return ranges.firstOrNull { posMs >= it.startMs - 500L && posMs <= it.endMs + 500L } ?: ranges.last()
    }

    /** Live streams only seek inside their real seekable window; without one, seeking is ignored. */
    private fun liveAdjustedSeek(timeMs: Long): Long? {
        if (!directStreamMode || !directStreamStarted || !_isLiveStream.value) return timeMs
        val range = _liveSeekRange.value ?: return null
        return timeMs.coerceIn(range.startMs, range.endMs)
    }

    /** Index (in the online audio list) of the audio track currently selected, so a quality switch keeps it. */
    fun currentOnlineAudioIndex(): Int {
        val sel = _audioTracks.value.firstOrNull { it.isSelected } ?: return onlineAudioSelectedIndex
        val idx = onlineAudioSources.indexOfFirst { it.title == sel.title || it.title == sel.originalFilename }
        return if (idx >= 0) idx else onlineAudioSelectedIndex
    }

    /**
     * Smart buffering: while the connection is good mpv reads ~2 minutes ahead of the playhead and keeps topping the
     * window up as playback advances. That read-ahead is exactly what the seek bar's buffered line shows.
     */
    private fun applyStreamingProfile(view: VideoPlayerMpvView, online: Boolean) {
        try {
            val isArchiveStream = archiveStreamMode || (online && (currentFilePath?.let { com.example.util.archive.ArchiveStore.isArchivePath(it) || com.example.util.archive.ArchiveStreamServer.isLoopbackUrl(it) } == true))
            if (isArchiveStream) {
                view.mpv.setPropertyString(
                    "user-agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                try { view.mpv.setPropertyString("network-timeout", "30") } catch (_: Throwable) {}
                // A link: after the video starts, keep loading ~3 minutes ahead (like an online video). The video starts
                // after a short buffering, and after a stall it resumes only when ~2 s are loaded (no stop-start stutter).
                // A file on the phone needs no big read-ahead.
                val archiveRemote = try {
                    com.example.util.archive.ArchiveStreamServer.isRemoteArchive(view.context, currentFilePath.orEmpty())
                } catch (_: Throwable) { true }
                view.mpv.setPropertyString("cache", "yes")
                view.mpv.setPropertyString("cache-pause", "yes")
                view.mpv.setPropertyString("cache-pause-initial", "no")
                view.mpv.setPropertyString("cache-pause-wait", if (archiveRemote) "2" else "0.5")
                view.mpv.setPropertyString("cache-secs", if (archiveRemote) "180" else "30")
                view.mpv.setPropertyString("demuxer-readahead-secs", if (archiveRemote) "180" else "30")
                view.mpv.setPropertyString("demuxer-max-bytes", if (archiveRemote) "256MiB" else "64MiB")
                view.mpv.setPropertyString("demuxer-max-back-bytes", "50MiB")
                try { view.mpv.setPropertyString("stream-buffer-size", "2MiB") } catch (_: Throwable) {}
                try { view.mpv.setPropertyString("demuxer-lavf-analyzeduration", "0") } catch (_: Throwable) {}
                try { view.mpv.setPropertyString("demuxer-lavf-probesize", "5000000") } catch (_: Throwable) {}
                view.mpv.setPropertyString(
                    "demuxer-lavf-o",
                    "allowed_extensions=ALL,extension_picky=0,http_persistent=1,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1,reconnect_delay_max=5"
                )
                view.mpv.setPropertyString(
                    "stream-lavf-o",
                    "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5,reconnect_on_network_error=1,reconnect_on_http_error=4xx,5xx,reconnect_at_eof=1,multiple_requests=1"
                )
                view.mpv.setPropertyString("scale", "spline36")
                view.mpv.setPropertyString("dscale", "mitchell")
                view.mpv.setPropertyString("cscale", "bilinear")
                view.mpv.setPropertyString("correct-downscaling", "yes")
                streamingProfileApplied = true
            } else if (online && webLinkMode && !directStreamMode) {
                // Network-tab link: mpvRx's network defaults (PlaybackSession.applyStreamingOptionsLocked). mpv's own cache decides
                // the read-ahead (demuxer-max-bytes caps it), playback starts after 2 s of data, and a dropped / failed read is
                // retried a BOUNDED number of times, so a bad stream ends in an error instead of endless buffering.
                view.mpv.setPropertyString(
                    "user-agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                )
                try { view.mpv.setPropertyString("network-timeout", "30") } catch (_: Throwable) {}
                view.mpv.setPropertyString("cache", "yes")
                view.mpv.setPropertyString("cache-pause", "yes")
                view.mpv.setPropertyString("cache-pause-initial", "no")
                view.mpv.setPropertyString("cache-pause-wait", "0.5")
                view.mpv.setPropertyString("cache-secs", "60")
                view.mpv.setPropertyString("demuxer-readahead-secs", "60")
                view.mpv.setPropertyString("demuxer-max-bytes", "128MiB")
                view.mpv.setPropertyString("demuxer-max-back-bytes", "50MiB")
                try {
                    val ca = com.example.util.TlsCaBundle.path(view.context)
                    if (ca != null) {
                        view.mpv.setPropertyString("tls-ca-file", ca)
                        view.mpv.setPropertyString("tls-verify", "yes")
                    } else {
                        view.mpv.setPropertyString("tls-verify", "no")
                    }
                } catch (_: Throwable) {}
                try { view.mpv.setPropertyString("stream-buffer-size", "2MiB") } catch (_: Throwable) {}
                try { view.mpv.setPropertyString("demuxer-lavf-analyzeduration", "0") } catch (_: Throwable) {}
                try { view.mpv.setPropertyString("demuxer-lavf-probesize", "5000000") } catch (_: Throwable) {}
                view.mpv.setPropertyString(
                    "demuxer-lavf-o",
                    "allowed_extensions=ALL,extension_picky=0,http_persistent=1,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1," +
                        "reconnect_delay_max=5,reconnect_max_retries=4,reconnect_delay_total_max=15"
                )
                view.mpv.setPropertyString(
                    "stream-lavf-o",
                    "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5,reconnect_on_network_error=1,reconnect_on_http_error=4xx,5xx"
                )
                view.mpv.setPropertyString("scale", "spline36")
                view.mpv.setPropertyString("dscale", "mitchell")
                view.mpv.setPropertyString("cscale", "bilinear")
                view.mpv.setPropertyString("correct-downscaling", "yes")
                streamingProfileApplied = true
            } else if (online) {
                view.mpv.setPropertyString(
                    "user-agent",
                    if (directStreamMode) "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                    else "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
                )
                try { view.mpv.setPropertyString("network-timeout", "20") } catch (_: Throwable) {}
                try { view.mpv.setPropertyString("cache-pause-initial", "no") } catch (_: Throwable) {}
                view.mpv.setPropertyString("cache", "yes")
                view.mpv.setPropertyString("cache-pause", "yes")
                view.mpv.setPropertyString("cache-pause-wait", "0.5")
                view.mpv.setPropertyString("cache-secs", "60")
                view.mpv.setPropertyString("demuxer-readahead-secs", "60")
                view.mpv.setPropertyString("demuxer-max-bytes", "128MiB")
                view.mpv.setPropertyString("demuxer-max-back-bytes", "50MiB")
                if (directStreamMode) {
                    val proxyOpt = bypassProxyOption?.let { "," + it }.orEmpty()
                    view.mpv.setPropertyString(
                        "stream-lavf-o",
                        "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5,reconnect_on_network_error=1,reconnect_on_http_error=4xx,5xx,icy=0" + proxyOpt
                    )
                    try { view.mpv.setPropertyString("tls-verify", "no") } catch (_: Throwable) {}
                    try { view.mpv.setPropertyString("stream-buffer-size", "2MiB") } catch (_: Throwable) {}
                    try { view.mpv.setPropertyString("demuxer-lavf-analyzeduration", "3") } catch (_: Throwable) {}
                    try { view.mpv.setPropertyString("demuxer-lavf-probesize", "5000000") } catch (_: Throwable) {}
                    try { view.mpv.setPropertyString("demuxer-lavf-o", "allowed_extensions=ALL,extension_picky=0,fflags=+discardcorrupt" + proxyOpt) } catch (_: Throwable) {}
                    if (providerVodMode) {
                        // A provider movie / episode is a long on-demand video, not live TV. It is tuned like CloudStream's
                        // ExoPlayer: segment requests are retried a BOUNDED number of times (ExoPlayer retries a failed load 3 times,
                        // then reports the error so the next server is tried), connections are kept alive between segments, and after
                        // the data ran dry playback only continues when 2.5 s are loaded (5 s once it has started, see
                        // updateDirectStreamState). The old live-TV value of 0.5 s made it play 0.5 s, stall, play 0.5 s, stall.
                        try {
                            view.mpv.setPropertyString(
                                "stream-lavf-o",
                                "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5,reconnect_on_network_error=1,reconnect_on_http_error=5xx," +
                                    "reconnect_max_retries=4,reconnect_delay_total_max=20,icy=0" + proxyOpt
                            )
                            view.mpv.setPropertyString(
                                "demuxer-lavf-o",
                                "allowed_extensions=ALL,extension_picky=0,http_persistent=1,reconnect=1,reconnect_streamed=1,reconnect_on_network_error=1," +
                                    "reconnect_on_http_error=5xx,reconnect_delay_max=5,reconnect_max_retries=4,reconnect_delay_total_max=20" + proxyOpt
                            )
                            view.mpv.setPropertyString("cache-pause-wait", providerStartWait)
                        } catch (_: Throwable) {}
                    }
                } else {
                    // Online video (YouTube): after the data ran dry, playback continues only when 15 s are loaded at once;
                    // the 60 s read-ahead then keeps topping the window up in the background.
                    view.mpv.setPropertyString("cache-pause-wait", "15")
                    view.mpv.setPropertyString("stream-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5,reconnect_on_network_error=1,reconnect_on_http_error=4xx,5xx,reconnect_at_eof=1,multiple_requests=1")
                    try { view.mpv.setPropertyString("demuxer-lavf-o", "") } catch (_: Throwable) {}
                    try { view.mpv.setPropertyString("demuxer-lavf-analyzeduration", "0") } catch (_: Throwable) {}
                    try { view.mpv.setPropertyString("demuxer-lavf-probesize", "5000000") } catch (_: Throwable) {}
                }
                view.mpv.setPropertyString("scale", "spline36")
                view.mpv.setPropertyString("dscale", "mitchell")
                view.mpv.setPropertyString("cscale", "bilinear")
                view.mpv.setPropertyString("correct-downscaling", "yes")
                streamingProfileApplied = true
            } else if (streamingProfileApplied) {
                view.mpv.setPropertyString("cache", "auto")
                // local files keep the sharper upscaler too (bilinear made downloaded 720p / 1080p videos look blurry)
                view.mpv.setPropertyString("scale", "spline36")
                view.mpv.setPropertyString("dscale", "bilinear")
                view.mpv.setPropertyString("correct-downscaling", "no")
                view.mpv.setPropertyString("demuxer-readahead-secs", "1")
                view.mpv.setPropertyString("cache-pause-wait", "1")
                // streams use bigger probes: back to mpv's normal values for local files
                try { view.mpv.setPropertyString("demuxer-lavf-analyzeduration", "0") } catch (_: Throwable) {}
                try { view.mpv.setPropertyString("demuxer-lavf-probesize", "5000000") } catch (_: Throwable) {}
                streamingProfileApplied = false
            }
        } catch (_: Throwable) {}
    }

    private suspend fun attachOnlineAudios(forPath: String) {
        val sources = onlineAudioSources
        if (sources.isEmpty()) return
        if (!awaitFileLoaded(25000L)) return
        for ((i, a) in sources.withIndex()) {
            if (isReleased || currentFilePath != forPath) return
            addExternalAudio(
                filePath = a.url,
                originalName = a.title,
                language = a.language.takeIf { it.isNotBlank() },
                select = (i == onlineAudioSelectedIndex)
            )
        }
        refreshTracksAndChapters()
    }

    @Volatile
    private var preciseSeekingEnabled: Boolean = true

    private var lastDroppedFrames = 0
    private var currentHwMode: HwAccelMode = HwAccelMode.FORCE
    private var pendingFilePath: String? = null
    private var pendingStartPositionMs: Long = 0L
    private var isSurfaceReady = false

    @Volatile
    var isResumeSeekVerified: Boolean = true
        private set
    @Volatile
    private var targetResumePositionMs: Long = 0L

    /** True while mpv's "start" option holds a resume position that must be cleared again after the file opened. */
    private var startOptionActive = false

    private fun clearStartOption() {
        if (!startOptionActive) return
        startOptionActive = false
        try { mpvView?.mpv?.setPropertyString("start", "none") } catch (_: Throwable) {}
    }

    private var currentAudioDelayMs: Long = 0L
    private var currentSubtitleDelayMs: Long = 0L
    private var controllerScope: CoroutineScope? = null

    /**
     * Captures the live hardware surface buffer into state memory.
     * Used across screen rotation transitions to eliminate black screen flashes.
     */
    fun captureCurrentFrame(onComplete: ((Bitmap?) -> Unit)? = null) {
        val view = mpvView
        if (view != null && view.hasLiveSurface()) {
            view.captureSurfaceFrame { bmp ->
                if (bmp != null) {
                    _lastCapturedFrame.value = bmp
                }
                onComplete?.invoke(bmp ?: _lastCapturedFrame.value)
            }
        } else {
            onComplete?.invoke(_lastCapturedFrame.value)
        }
    }

    /**
     * Shifts the audio track relative to the video timeline.
     * Positive [delayMs] delays the audio (plays later); negative advances it (plays earlier).
     * Safe to call at any time; if the native surface isn't ready yet, the value is
     * cached and re-applied automatically once the video (re)loads.
     */
    fun setAudioDelay(delayMs: Long) {
        currentAudioDelayMs = delayMs
        val view = mpvView ?: return
        try {
            view.mpv.setPropertyDouble("audio-delay", delayMs / 1000.0)
        } catch (_: Throwable) {}
    }

    private val trackDelayMap = mutableMapOf<Int, Long>()

    /** The delays the user set (read by the player screen so the panels and mpv always show the same values). */
    val userAudioDelayMs: Long get() = currentAudioDelayMs
    val userSubtitleDelayMs: Long get() = currentSubtitleDelayMs

    /** Writes the user's audio / subtitle delay to mpv again whenever mpv's own value differs (checked on every poll). */
    private fun enforceUserDelays(view: VideoPlayerMpvView) {
        val liveAudio = view.mpv.getPropertyDouble("audio-delay")
        if (liveAudio != null && kotlin.math.abs(liveAudio * 1000.0 - currentAudioDelayMs) > 0.5) {
            view.mpv.setPropertyDouble("audio-delay", currentAudioDelayMs / 1000.0)
        }
        val liveSub = view.mpv.getPropertyDouble("sub-delay")
        if (liveSub != null && kotlin.math.abs(liveSub * 1000.0 - currentSubtitleDelayMs) > 0.5) {
            view.mpv.setPropertyDouble("sub-delay", currentSubtitleDelayMs / 1000.0)
        }
    }

    /**
     * Shifts subtitle timing relative to the video timeline.
     * Positive [delayMs] delays subtitles; negative advances them.
     * Applies ONLY to the Primary Subtitle track; Secondary Subtitle remains completely untouched.
     */
    fun setSubtitleDelay(delayMs: Long) {
        currentSubtitleDelayMs = delayMs
        if (lastActiveSubtitleTrackId > 0) {
            trackDelayMap[lastActiveSubtitleTrackId] = delayMs
        }
        val view = mpvView ?: return
        try {
            // sub-delay shifts the Primary Subtitle (in seconds with millisecond double precision)
            view.mpv.setPropertyDouble("sub-delay", delayMs / 1000.0)
            nudgeRedrawIfPaused()
            // Note: Never reset or touch secondary-sub-delay here; secondary subtitle delay is preserved!
        } catch (_: Throwable) {}
    }

    // =================================================================================================================
    // Video output options (HDR tone-mapping, smooth motion, deinterlace, auto frame rate) and audio passthrough.
    // Every mpv property below is written from a background coroutine under withMpvLock (never from the UI / touch
    // thread), only when its value really differs, and none of it touches the decoder, hwdec or the vf chain.
    // All options default to OFF / AUTO, so a video plays exactly as before until the person turns something on.
    // =================================================================================================================
    @Volatile private var optToneMapping: String = "AUTO"
    @Volatile private var optSmoothMotion: Boolean = false
    @Volatile private var optDeinterlace: String = "AUTO"
    @Volatile private var optDisplayHdr: Boolean = false
    @Volatile private var optWeakDevice: Boolean = false
    @Volatile private var optPassthrough: Boolean = false
    @Volatile private var optPassthroughFormats: String = ""
    @Volatile private var optAutoFrameRate: Boolean = false
    @Volatile private var optFrameRateSuspended: Boolean = false
    private var origToneMapping: String? = null
    private var origVideoSync: String? = null
    private var interpolationOn: Boolean = false
    private var deinterlaceAutoOn: Boolean = false
    private var appliedDeinterlaceMode: String = "AUTO"
    @Volatile private var smoothTrippedForPath: String? = null
    private var smoothMonitorJob: Job? = null
    private var passthroughWatchJob: Job? = null
    @Volatile private var outputReadyForPath: String? = null
    @Volatile private var frameRateApplied: Float = 0f
    private var frameRateActivity: java.lang.ref.WeakReference<android.app.Activity>? = null

    private val _toneMappingControl = MutableStateFlow<Boolean?>(null)
    /** null = not checked yet, true = mpv accepts tone-mapping changes, false = it does not (the option is then hidden). */
    val toneMappingControlAvailable: StateFlow<Boolean?> = _toneMappingControl.asStateFlow()
    private val _smoothMotionActive = MutableStateFlow(false)
    /** True while smooth motion is really running (it switches itself off for 4K / heavy videos or when frames drop). */
    val smoothMotionActive: StateFlow<Boolean> = _smoothMotionActive.asStateFlow()
    private val _passthroughActive = MutableStateFlow(false)
    /** True while the sound really goes out as raw AC3 / EAC3 / DTS / TrueHD. */
    val passthroughActive: StateFlow<Boolean> = _passthroughActive.asStateFlow()
    private val _passthroughFailedEvents = MutableStateFlow(0)
    /** Counts the times passthrough failed and the player went back to normal decoding by itself. */
    val passthroughFailedEvents: StateFlow<Int> = _passthroughFailedEvents.asStateFlow()

    /** Sets a string property and reads it back; true when mpv now really has [value]. Only writes when it differs. */
    private fun mpvSetVerified(v: VideoPlayerMpvView, name: String, value: String): Boolean {
        return try {
            if (v.mpv.getPropertyString(name) == value) return true
            v.mpv.setPropertyString(name, value)
            v.mpv.getPropertyString(name) == value
        } catch (_: Throwable) {
            false
        }
    }

    fun setVideoOutputOptions(toneMapping: String, smoothMotion: Boolean, deinterlace: String, displayHdr: Boolean, weakDevice: Boolean) {
        optToneMapping = toneMapping
        optSmoothMotion = smoothMotion
        optDeinterlace = deinterlace
        optDisplayHdr = displayHdr
        optWeakDevice = weakDevice
        scheduleVideoOutputApply(0L)
    }

    private fun scheduleVideoOutputApply(delayMs: Long) {
        if (isReleased) return
        playerScope.launch(Dispatchers.Default) {
            try {
                if (delayMs > 0L) delay(delayMs)
                withMpvLock(Unit) { v -> applyVideoOutputNow(v) }
            } catch (_: Throwable) {}
        }
    }

    /** Called once per video (from the poll loop) as soon as the picture size is known. */
    private fun onVideoReadyForOutputOptions() {
        val path = currentFilePath ?: return
        if (outputReadyForPath == path) return
        outputReadyForPath = path
        scheduleVideoOutputApply(0L)
        scheduleVideoOutputApply(1500L) // the first frame's "interlaced" flag is only there a moment later
        scheduleFrameRateMatch()
        if (optPassthrough) schedulePassthroughWatchdog()
    }

    private fun applyVideoOutputNow(v: VideoPlayerMpvView) {
        if (isReleased) return
        // 1) HDR / Dolby Vision tone-mapping (a render option only: no decoder or filter change)
        try {
            if (origToneMapping == null) origToneMapping = v.mpv.getPropertyString("tone-mapping")
            val orig = origToneMapping
            if (orig == null) {
                _toneMappingControl.value = false
            } else {
                _toneMappingControl.value = true
                val wanted = when (optToneMapping) {
                    "OFF" -> "clip"
                    "BT2390" -> "bt.2390"
                    "MOBIUS" -> "mobius"
                    "HABLE" -> "hable"
                    // Auto: an HDR screen gets the picture untouched (mpv's own default); an SDR screen gets tone-mapping so it is not dull / dark
                    else -> if (optDisplayHdr) orig else "bt.2390"
                }
                if (!mpvSetVerified(v, "tone-mapping", wanted) && optToneMapping == "AUTO" && !optDisplayHdr) {
                    mpvSetVerified(v, "tone-mapping", "mobius")
                }
            }
        } catch (_: Throwable) {
            _toneMappingControl.value = false
        }

        // 2) Smooth motion (interpolation + display-resample), only for light videos on capable phones
        try {
            val path = currentFilePath
            val w = v.mpv.getPropertyInt("video-params/w") ?: 0
            val h = v.mpv.getPropertyInt("video-params/h") ?: 0
            val fps = v.mpv.getPropertyDouble("container-fps") ?: v.mpv.getPropertyDouble("estimated-vf-fps") ?: 0.0
            val videoKnown = w > 0 && h > 0
            val light = videoKnown && w <= 1920 && h <= 1088 && fps <= 35.0
            val allow = optSmoothMotion && !optWeakDevice && light && smoothTrippedForPath != path
            if (allow) {
                if (!interpolationOn) {
                    origVideoSync = v.mpv.getPropertyString("video-sync") ?: "audio"
                    mpvSetVerified(v, "video-sync", "display-resample")
                    mpvSetVerified(v, "interpolation", "yes")
                    interpolationOn = true
                    _smoothMotionActive.value = true
                    startSmoothMotionMonitor()
                }
            } else if (interpolationOn && (videoKnown || !optSmoothMotion)) {
                stopSmoothMotion(v)
            }
        } catch (_: Throwable) {}

        // 3) Deinterlace
        try {
            var cur = v.mpv.getPropertyString("deinterlace") ?: "no"
            if (optDeinterlace == "AUTO" && appliedDeinterlaceMode != "AUTO" && cur == "yes") {
                v.mpv.setPropertyString("deinterlace", "no")
                cur = "no"
            }
            appliedDeinterlaceMode = optDeinterlace
            when (optDeinterlace) {
                "ON" -> {
                    deinterlaceAutoOn = false
                    if (cur != "yes") v.mpv.setPropertyString("deinterlace", "yes")
                }
                "OFF" -> {
                    deinterlaceAutoOn = false
                    if (cur != "no") v.mpv.setPropertyString("deinterlace", "no")
                }
                else -> {
                    // Auto: only an interlaced picture (old TV recordings) gets deinterlaced; everything else is untouched
                    val interlaced = try { v.mpv.getPropertyBoolean("video-frame-info/interlaced") } catch (_: Throwable) { null }
                    if (interlaced == true && cur != "yes") {
                        v.mpv.setPropertyString("deinterlace", "yes")
                        deinterlaceAutoOn = true
                    } else if (interlaced == false && deinterlaceAutoOn && cur == "yes") {
                        v.mpv.setPropertyString("deinterlace", "no")
                        deinterlaceAutoOn = false
                    }
                }
            }
        } catch (_: Throwable) {}
    }

    private fun stopSmoothMotion(v: VideoPlayerMpvView) {
        smoothMonitorJob?.cancel()
        smoothMonitorJob = null
        mpvSetVerified(v, "interpolation", "no")
        mpvSetVerified(v, "video-sync", origVideoSync ?: "audio")
        interpolationOn = false
        _smoothMotionActive.value = false
    }

    /** Smooth motion turns itself off for this video when frames keep dropping (phone too slow for it). */
    private fun startSmoothMotionMonitor() {
        smoothMonitorJob?.cancel()
        smoothMonitorJob = playerScope.launch(Dispatchers.Default) {
            var last = -1
            var bad = 0
            while (!isReleased) {
                delay(2000L)
                var trip = false
                withMpvLock(Unit) { v ->
                    try {
                        if (v.mpv.getPropertyBoolean("pause") == true) {
                            last = -1
                        } else {
                            val drops = (v.mpv.getPropertyInt("frame-drop-count") ?: 0) + (v.mpv.getPropertyInt("decoder-frame-drop-count") ?: 0)
                            if (last >= 0 && drops - last >= 8) bad++ else if (bad > 0) bad--
                            last = drops
                            if (bad >= 3) trip = true
                        }
                    } catch (_: Throwable) {}
                }
                if (trip) {
                    smoothTrippedForPath = currentFilePath
                    withMpvLock(Unit) { v -> try { stopSmoothMotion(v) } catch (_: Throwable) {} }
                    break
                }
            }
        }
    }

    /**
     * Auto frame rate: asks the display to run at (a multiple of) the video's frame rate. [suspended] is true in Picture-in-Picture
     * and in the mini player, where the refresh rate goes back to normal. Android 11+ uses Surface.setFrameRate with "only if
     * seamless" (no blink); older Android uses a same-resolution display mode through the activity window.
     */
    fun setAutoFrameRate(enabled: Boolean, suspended: Boolean, activity: android.app.Activity?) {
        optAutoFrameRate = enabled
        optFrameRateSuspended = suspended
        if (activity != null) frameRateActivity = java.lang.ref.WeakReference(activity)
        scheduleFrameRateMatch()
    }

    private fun scheduleFrameRateMatch() {
        if (isReleased) return
        playerScope.launch(Dispatchers.Default) {
            try {
                var fps = 0.0
                withMpvLock(Unit) { v ->
                    fps = v.mpv.getPropertyDouble("container-fps") ?: v.mpv.getPropertyDouble("estimated-vf-fps") ?: 0.0
                }
                val target = if (optAutoFrameRate && !optFrameRateSuspended && fps in 10.0..120.0) fps.toFloat() else 0f
                applyFrameRateHint(target)
            } catch (_: Throwable) {}
        }
    }

    /** Puts the refresh rate back to normal right now (no mpv call, safe on the UI thread). Used when the player closes. */
    fun resetFrameRateHint() {
        optAutoFrameRate = false
        try { applyFrameRateHint(0f) } catch (_: Throwable) {}
    }

    private fun applyFrameRateHint(rate: Float) {
        if (kotlin.math.abs(rate - frameRateApplied) < 0.01f) return
        val view = mpvView ?: return
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val surface = try { view.output?.surface ?: view.holder.surface } catch (_: Throwable) { null }
            if (surface == null || !surface.isValid) return
            try {
                val compat = if (rate > 0f) android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE else android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    surface.setFrameRate(rate, compat, android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS)
                } else {
                    surface.setFrameRate(rate, compat)
                }
                frameRateApplied = rate
            } catch (_: Throwable) {}
        } else {
            val act = frameRateActivity?.get() ?: return
            val modeId = if (rate <= 0f) 0 else pickLegacyDisplayModeId(act, rate)
            if (rate > 0f && modeId == 0) return
            frameRateApplied = rate
            act.runOnUiThread {
                try {
                    val lp = act.window.attributes
                    if (lp.preferredDisplayModeId != modeId) {
                        lp.preferredDisplayModeId = modeId
                        act.window.attributes = lp
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    /** Android 8-10: the display mode (same resolution) whose refresh rate is the lowest exact multiple of [fps]; 0 = none. */
    private fun pickLegacyDisplayModeId(act: android.app.Activity, fps: Float): Int {
        return try {
            @Suppress("DEPRECATION")
            val d = act.windowManager.defaultDisplay
            val cur = d.mode
            var best = 0
            var bestScore = Float.MAX_VALUE
            for (m in d.supportedModes) {
                if (m.physicalWidth != cur.physicalWidth || m.physicalHeight != cur.physicalHeight) continue
                val mult = m.refreshRate / fps
                val n = kotlin.math.round(mult)
                if (n < 1f) continue
                val err = kotlin.math.abs(mult - n)
                val score = err * 100f + n
                if (err < 0.03f && score < bestScore) {
                    bestScore = score
                    best = m.modeId
                }
            }
            best
        } catch (_: Throwable) {
            0
        }
    }

    /**
     * Audio passthrough (AC3 / EAC3 / DTS / TrueHD). [formats] is mpv's audio-spdif list that the output really supports; empty = off.
     * The change runs as a seamless change (short volume fade), equalizer / volume boost filters are removed while it is on, and if the
     * sound output fails afterwards the player returns to normal decoding by itself (see passthroughFailedEvents).
     */
    fun setAudioPassthrough(enabled: Boolean, formats: String) {
        val want = enabled && formats.isNotBlank()
        if (want == optPassthrough && (!want || formats == optPassthroughFormats)) return
        optPassthrough = want
        optPassthroughFormats = if (want) formats else ""
        updateAudioFilters(immediate = true)
        runSeamlessChange("audio-spdif") { applyAudioPassthroughNow() }
        schedulePassthroughWatchdog()
    }

    private fun applyAudioPassthroughNow() {
        val v = mpvView ?: return
        val target = if (optPassthrough) optPassthroughFormats else ""
        try {
            if ((v.mpv.getPropertyString("audio-spdif") ?: "") != target) v.mpv.setPropertyString("audio-spdif", target)
        } catch (_: Throwable) {}
    }

    private fun schedulePassthroughWatchdog() {
        passthroughWatchJob?.cancel()
        if (!optPassthrough) {
            _passthroughActive.value = false
            return
        }
        passthroughWatchJob = playerScope.launch(Dispatchers.Default) {
            delay(3000L)
            var failed = false
            withMpvLock(Unit) { v ->
                try {
                    _passthroughActive.value = (v.mpv.getPropertyString("audio-params/format") ?: "").startsWith("spdif")
                    val paused = v.mpv.getPropertyBoolean("pause") ?: true
                    val aid = v.mpv.getPropertyString("aid") ?: "no"
                    // sound is expected (a track is selected, the video plays) but no audio output exists: passthrough failed
                    if (!paused && aid != "no" && v.mpv.getPropertyString("current-ao") == null) failed = true
                } catch (_: Throwable) {}
            }
            if (failed) {
                optPassthrough = false
                optPassthroughFormats = ""
                _passthroughActive.value = false
                updateAudioFilters(immediate = true)
                runSeamlessChange("audio-spdif") { applyAudioPassthroughNow() }
                _passthroughFailedEvents.value = _passthroughFailedEvents.value + 1
            }
        }
    }

    /** The video starts with the passthrough option already in place (no audio output restart after it has begun). */
    private fun applyPassthroughBeforeLoad(view: VideoPlayerMpvView) {
        try {
            val target = if (optPassthrough) optPassthroughFormats else ""
            if ((view.mpv.getPropertyString("audio-spdif") ?: "") != target) view.mpv.setPropertyString("audio-spdif", target)
        } catch (_: Throwable) {}
    }

    /**
     * Cast: while the TV plays the video, the phone keeps the same video running muted as the clock, so the seek bar, play / pause
     * and seeking of the normal player keep working. Turning it off gives the phone its sound back.
     */
    fun setCastMirrorMuted(muted: Boolean) {
        if (isReleased) return
        playerScope.launch(Dispatchers.Default) {
            try {
                withMpvLock(Unit) { v -> try { v.mpv.setPropertyBoolean("mute", muted) } catch (_: Throwable) {} }
            } catch (_: Throwable) {}
        }
    }

    fun setHwAccelMode(mode: HwAccelMode) {
        currentHwMode = mode
        val view = mpvView ?: return
        try {
            runSeamlessChange("hwdec") {
                val target = resolveHwdecValue()
                if (view.mpv.getPropertyString("hwdec") != target) view.mpv.setPropertyString("hwdec", target)
            }
            _isHwAccelActive.value = (mode != HwAccelMode.DISABLE)
            _performanceStatus.value = when (mode) {
                HwAccelMode.FORCE -> "MediaCodec HW Forced"
                HwAccelMode.PREFER -> "MediaCodec Auto/Copy Active"
                HwAccelMode.DISABLE -> "Hardware Dec Disabled (SW CPU)"
            }
        } catch (_: Throwable) {}
    }

    /** Liquid Glass: low-resolution copy of the current video picture (see VideoGlassBackdrop). */
    fun captureGlassSample(dest: android.graphics.Bitmap, onResult: (Boolean) -> Unit) {
        val view = mpvView
        if (view == null || isReleased) {
            onResult(false)
            return
        }
        view.captureGlassSample(dest, onResult)
    }

    /** Ambience Mode: copy of the picture area only ([srcRect] in surface pixels), scaled to [dest]. */
    fun captureVideoRegion(dest: android.graphics.Bitmap, srcRect: android.graphics.Rect, onResult: (Boolean) -> Unit) {
        val view = mpvView
        if (view == null || isReleased) {
            onResult(false)
            return
        }
        view.captureVideoRegion(dest, srcRect, onResult)
    }

    fun attach(view: VideoPlayerMpvView, scope: CoroutineScope) {
        if (isReleased) return
        mpvView = view
        controllerScope = scope
        if (advancedAssSyncPending) scheduleAdvancedAssSync(0L)
        // Use the native SurfaceView SurfaceHolder directly (BaseMPVView) rather than reparenting
        // an offscreen SurfaceControl child layer, which stays black on several Android 10–14 OEMs/GPUs.
        view.onSurfaceCreatedCallback = {
            onSurfaceCreated()
        }
        view.onSurfaceChangedCallback = {
            // Screen orientation change or resize: MPV handles viewport resize natively.
            // Only attach surface if it was not ready yet.
            if (!isSurfaceReady && mpvView?.output == null) {
                try {
                    val surface = mpvView?.holder?.surface
                    if (surface != null && surface.isValid) {
                        mpvView?.mpv?.attachSurface(surface)
                        isSurfaceReady = true
                    }
                } catch (_: Throwable) {}
            }
        }
        view.onSurfaceDestroyedCallback = {
            isSurfaceReady = false
        }
        startPolling(scope)

        if (view.holder.surface?.isValid == true) {
            onSurfaceCreated()
        }
    }

    /**
     * Video mini player hand-over: the SAME native view (already attached before) is shown by another host, so
     * only the position polling has to be re-started on the new host's scope. Unlike [attach] this never
     * (re)loads the file.
     */
    fun resumePolling(scope: CoroutineScope) {
        if (isReleased) return
        controllerScope = scope
        startPolling(scope)
    }

    val isAlive: Boolean get() = !isReleased

    /** Until this time ([System.currentTimeMillis]) a surface re-attach must NEVER reload the file (mini <-> full player). */
    @Volatile private var handOverGuardUntil = 0L
    /** Until this time a surface re-attach must not mute the audio (expanding the mini player to the full player). */
    @Volatile private var seamlessHandOverUntil = 0L
    @Volatile private var handOverPosMs = 0L
    @Volatile private var handOverStampMs = 0L

    /**
     * Mini player <-> full player: the same running mpv moves to another view, so its surface is re-created. The file
     * is never reloaded for that ([handOverGuardUntil]), and the position is remembered so a small jump back caused by
     * the video output re-init can be put right. [noDuck] = no short mute either (audio keeps playing through it).
     */
    fun markSeamlessHandOver(noDuck: Boolean, windowMs: Long = 4000L) {
        // Persistent output: the view move never reaches mpv, nothing has to be held or put right.
        if (mpvView?.output != null) return
        val now = System.currentTimeMillis()
        handOverGuardUntil = now + windowMs
        if (noDuck) seamlessHandOverUntil = now + windowMs
        handOverPosMs = _currentPositionMs.value
        handOverStampMs = now
        beginHandOverPause()
    }

    /** True while mpv is held paused ONLY because its video view is moving to another host (mini <-> full / PiP). */
    @Volatile private var handOverPaused = false
    private var handOverJob: Job? = null
    private var handOverSafetyJob: Job? = null

    /**
     * The native surface is destroyed and re-created while the view moves. Letting the audio run through that makes
     * mpv flush its audio buffer and re-seek the stream (the short cut + small jump back). So playback is held for the
     * few frames the move takes (clean silence instead of a crack), the exact position is remembered, and
     * [finishHandOver] puts it back and continues once the new surface is configured.
     */
    private fun beginHandOverPause() {
        if (isReleased) return
        try {
            withMpvLock(Unit) { v ->
                val wasPlaying = !(v.mpv.getPropertyBoolean("pause") ?: true)
                val exactSec = try { v.mpv.getPropertyDouble("time-pos") } catch (_: Throwable) { null }
                if (exactSec != null && exactSec >= 0.0) handOverPosMs = (exactSec * 1000.0).toLong()
                if (wasPlaying) {
                    handOverPaused = true
                    v.mpv.setPropertyBoolean("pause", true)
                }
            }
        } catch (_: Throwable) {}
        handOverSafetyJob?.cancel()
        if (handOverPaused) {
            // Never stay paused if the new surface does not show up (view not re-attached for any reason).
            handOverSafetyJob = playerScope.launch {
                delay(3000L)
                if (handOverPaused) resumeAfterHandOver(restoreExact = false)
            }
        }
    }

    private fun resumeAfterHandOver(restoreExact: Boolean) {
        if (!handOverPaused) return
        handOverPaused = false
        handOverSafetyJob?.cancel(); handOverSafetyJob = null
        if (isReleased) return
        try {
            withMpvLock(Unit) { v ->
                if (restoreExact && handOverPosMs > 0L) {
                    val actualSec = try { v.mpv.getPropertyDouble("time-pos") } catch (_: Throwable) { null }
                    val actualMs = if (actualSec != null && actualSec >= 0.0) (actualSec * 1000.0).toLong() else handOverPosMs
                    // Only correct a real jump; an unnecessary seek would itself be audible.
                    if (kotlin.math.abs(actualMs - handOverPosMs) > 60L) {
                        v.mpv.command("seek", (handOverPosMs / 1000.0).toString(), "absolute+exact")
                    }
                }
                v.mpv.setPropertyBoolean("mute", false)
                v.mpv.setPropertyBoolean("pause", false)
                _isPlaying.value = true
            }
        } catch (_: Throwable) {}
    }

    /** New surface of the moved view is there: wait until the video output is configured, then continue exactly. */
    private fun finishHandOver() {
        handOverJob?.cancel()
        handOverJob = playerScope.launch {
            var tries = 0
            var reattached = false
            while (!isReleased && tries < 40) {
                val configured = try {
                    withMpvLock(false) { v -> v.mpv.getPropertyBoolean("vo-configured") == true }
                } catch (_: Throwable) { false }
                if (configured) break
                // The library normally attaches the new surface itself; only if the output is still not up, do it here.
                if (!reattached && tries >= 8) {
                    reattached = true
                    try {
                        withMpvLock(Unit) { v ->
                            val surface = v.holder.surface
                            if (surface != null && surface.isValid) {
                                v.mpv.attachSurface(surface)
                                v.mpv.setOptionString("force-window", "yes")
                                if (v.mpv.getPropertyString("vo") != "gpu") v.mpv.setPropertyString("vo", "gpu")
                            }
                        }
                    } catch (_: Throwable) {}
                }
                delay(30L)
                tries++
            }
            if (isReleased) return@launch
            resumeAfterHandOver(restoreExact = true)
        }
    }

    private var lastActiveSubtitleTrackId: Int = 0
    /** Monotonic token used to invalidate delayed subtitle-selection recovery jobs. */
    private val subtitleSelectionGeneration = AtomicLong(0L)

    private var stallWatchJob: Job? = null
    @Volatile private var videoOffForStall = false

    /** A screen shows the picture again: bring the video track back if it had to be switched off (see below). */
    private fun onPersistentOutputBound() {
        if (!videoOffForStall) return
        videoOffForStall = false
        try {
            withMpvLock(Unit) { v -> v.mpv.setPropertyString("vid", "auto") }
        } catch (_: Throwable) {}
    }

    /**
     * Safety net for the persistent output: while NO screen shows the picture for a long time (app in the background),
     * the picture frames may pile up and block mpv. Only if the playback position really stops moving then, the video
     * track is switched off so the sound can go on; it comes back when a screen shows the picture again.
     */
    private fun startStallWatchdog() {
        stallWatchJob?.cancel()
        stallWatchJob = playerScope.launch {
            var lastPos = -1.0
            var same = 0
            while (isActive && !isReleased) {
                delay(1000L)
                val v = mpvView ?: continue
                val o = v.output ?: continue
                if (o.isBound || onlineStreamMode || directStreamMode || videoOffForStall) {
                    same = 0
                    lastPos = -1.0
                    continue
                }
                val st: Pair<Double?, Boolean>? = try {
                    withMpvLock<Pair<Double?, Boolean>?>(null) { x ->
                        Pair(x.mpv.getPropertyDouble("time-pos"), x.mpv.getPropertyBoolean("pause") ?: true)
                    }
                } catch (_: Throwable) { null }
                val pos = st?.first
                if (st == null || st.second || pos == null) {
                    same = 0
                    lastPos = -1.0
                    continue
                }
                if (kotlin.math.abs(pos - lastPos) < 0.01) same++ else same = 0
                lastPos = pos
                if (same >= 2) {
                    try {
                        withMpvLock(Unit) { x -> x.mpv.setPropertyString("vid", "no") }
                        videoOffForStall = true
                    } catch (_: Throwable) {}
                    same = 0
                }
            }
        }
    }

    private fun onSurfaceCreated() {
        if (isReleased) return
        isSurfaceReady = true
        val path = pendingFilePath ?: currentFilePath
        if (!path.isNullOrBlank() && mpvView != null) {
            val handOver = System.currentTimeMillis() < handOverGuardUntil && _durationMs.value > 0L
            if (handOver || (currentFilePath == path && _durationMs.value > 0L && pendingStartPositionMs == 0L)) {
                // Video is already actively loaded and playing; seamlessly attach surface without reloading file
                if (handOver) {
                    pendingFilePath = null
                    pendingStartPositionMs = 0L
                    if (handOverPaused) {
                        // Playback is held for the move: the library already attached the new surface, so just wait for the
                        // video output and continue from the exact same position (no second attach, no mute, no extra seek).
                        finishHandOver()
                        return
                    }
                }
                try {
                    val surface = mpvView?.holder?.surface
                    if (surface != null && surface.isValid && mpvView?.output == null) {
                        if (_isPlaying.value && !handOver) duckAudio()
                        val voConfigured = try { mpvView?.mpv?.getPropertyBoolean("vo-configured") == true } catch (_: Throwable) { false }
                        if (!voConfigured) {
                            mpvView?.mpv?.attachSurface(surface)
                        }
                        mpvView?.mpv?.setOptionString("force-window", "yes")
                        // Re-assigning an unchanged `vo` re-creates the whole video output; only touch it when mpv really dropped it.
                        if (mpvView?.mpv?.getPropertyString("vo") != "gpu") mpvView?.mpv?.setPropertyString("vo", "gpu")
                    }
                } catch (_: Throwable) {}
            } else {
                val targetPos = if (pendingStartPositionMs > 500L) pendingStartPositionMs else targetResumePositionMs
                pendingFilePath = null
                pendingStartPositionMs = 0L
                loadVideoInternal(path, targetPos)
            }
        }
    }

    private var wasPlayingBeforeStop: Boolean = false

    fun onStart() {
        // Initial entry is already loaded by the surface callback. Do not trigger a
        // second load here, which caused the startup black/blur flash.
        if (!wasPlayingBeforeStop) return
        try {
            playerScope.launch {
                delay(40)
                withMpvLock(Unit) { view ->
                    try {
                        view.mpv.setPropertyBoolean("pause", false)
                        _isPlaying.value = true
                    } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
    }

    /**
     * onPause records whether the video was really running (a pause by the user stays a pause); onStop adds that the
     * screen was left; onResume continues only what the lifecycle itself paused. Pulling down the notification shade or
     * a system dialog only pauses the activity (no stop): the picture is still there, so playback simply continues.
     */
    @Volatile private var lifecyclePauseRecorded = false
    @Volatile private var stoppedSinceLifecyclePause = false

    fun onStop() {
        try {
            if (!lifecyclePauseRecorded) wasPlayingBeforeStop = _isPlaying.value
            stoppedSinceLifecyclePause = true
            withMpvLock(Unit) { view ->
                try { view.mpv.setPropertyBoolean("pause", true) } catch (_: Throwable) {}
            }
            _isPlaying.value = false
        } catch (_: Throwable) {}
    }

    fun onPause() {
        try {
            withMpvLock(Unit) { view ->
                try {
                    if (!lifecyclePauseRecorded) {
                        val running = !(view.mpv.getPropertyBoolean("pause") ?: true) || handOverPaused
                        wasPlayingBeforeStop = running
                        lifecyclePauseRecorded = true
                        stoppedSinceLifecyclePause = false
                    }
                    view.mpv.setPropertyBoolean("pause", true)
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    fun onResume() {
        val pausedOnly = lifecyclePauseRecorded && !stoppedSinceLifecyclePause
        lifecyclePauseRecorded = false
        stoppedSinceLifecyclePause = false
        if (!wasPlayingBeforeStop) return
        if (pausedOnly) {
            // Never stopped: the surface and the decoder are intact, nothing to rebuild - just carry on.
            wasPlayingBeforeStop = false
            try {
                playerScope.launch {
                    delay(40)
                    withMpvLock(Unit) { view ->
                        try {
                            view.mpv.setPropertyBoolean("pause", false)
                            _isPlaying.value = true
                        } catch (_: Throwable) {}
                    }
                }
            } catch (_: Throwable) {}
            return
        }
        // Only rebuild the native surface after a genuine background/foreground cycle.
        try {
            playerScope.launch {
                delay(50)
                refreshSurface()
                wasPlayingBeforeStop = false
            }
        } catch (_: Throwable) {}
    }

    private var lastFastSurfaceRecoveryAt = 0L

    private var duckJob: Job? = null

    /**
     * mpv re-initialises part of its pipeline when the video surface is re-attached or a track is re-selected, which
     * flushes the audio buffer (a short crack / stutter). Muting for a moment around it hides that flush; the
     * playback position itself is never touched. Restores the volume after [holdMs].
     */
    private fun duckAudio(holdMs: Long = 320L) {
        if (isReleased) return
        if (System.currentTimeMillis() < seamlessHandOverUntil) return
        try {
            withMpvLock(Unit) { v -> try { v.mpv.setPropertyBoolean("mute", true) } catch (_: Throwable) {} }
        } catch (_: Throwable) {}
        duckJob?.cancel()
        duckJob = playerScope.launch {
            delay(holdMs)
            try {
                withMpvLock(Unit) { v -> try { v.mpv.setPropertyBoolean("mute", false) } catch (_: Throwable) {} }
            } catch (_: Throwable) {}
        }
    }


    /**
     * Called after the screen was locked / the app came back. The file is still open inside mpv, so
     * only the video OUTPUT has to be re-created on the new surface (this is what the stock mpv
     * Android app does). Reloading the whole file - what used to happen here - is what caused the
     * black screen for several seconds after unlocking. If the output does not come back, we still
     * fall back to the full reload below.
     */
    fun refreshSurface() {
        // Persistent output: mpv's surface never went away, there is no video output to rebuild.
        if (mpvView?.output != null) return
        val now = System.currentTimeMillis()
        if (now - lastFastSurfaceRecoveryAt < 350L) return
        lastFastSurfaceRecoveryAt = now

        val view = mpvView ?: return
        val surface = view.holder.surface
        val fileLoaded = _durationMs.value > 0L && !currentFilePath.isNullOrBlank()
        if (!fileLoaded || surface == null || !surface.isValid) {
            refreshSurfaceByReload()
            return
        }
        val wasPlaying = wasPlayingBeforeStop || _isPlaying.value
        try {
            if (wasPlaying) duckAudio()
            view.mpv.attachSurface(surface)
            view.mpv.setOptionString("force-window", "yes")
            // Screen off/on: an unchanged `vo` / `hwdec` must NOT be re-assigned - every assignment re-initialises the video
            // output / decoder, and mpv re-seeks the stream for it (audible cut + jump back in the audio).
            if (view.mpv.getPropertyString("vo") != "gpu") view.mpv.setPropertyString("vo", "gpu")
            val wantedHwdec = resolveHwdecValue()
            if (view.mpv.getPropertyString("hwdec") != wantedHwdec) view.mpv.setPropertyString("hwdec", wantedHwdec)
        } catch (_: Throwable) {
            refreshSurfaceByReload()
            return
        }
        playerScope.launch {
            var configured = false
            var tries = 0
            while (!configured && tries < 8 && !isReleased) {
                delay(120L)
                configured = try {
                    mpvView?.mpv?.getPropertyBoolean("vo-configured") == true
                } catch (_: Throwable) { false }
                tries++
            }
            if (isReleased) return@launch
            if (configured) {
                try {
                    mpvView?.mpv?.setPropertyBoolean("pause", !wasPlaying)
                    _isPlaying.value = wasPlaying
                } catch (_: Throwable) {}
                _isBuffering.value = false
                nudgeRedrawIfPaused()
            } else {
                refreshSurfaceByReload()
            }
        }
    }

    private fun refreshSurfaceByReload() {
        val now = System.currentTimeMillis()
        if (now - lastSurfaceRefreshTimestamp < 350L) {
            return
        }
        lastSurfaceRefreshTimestamp = now

        try {
            val view = mpvView ?: return
            val path = currentFilePath ?: pendingFilePath ?: return
            val isFdOrStream = path.startsWith("fd://") || path.startsWith("http://") || path.startsWith("https://") || path.startsWith("rtsp://")
            if (!isFdOrStream && !File(path).exists()) return

            val surface = view.holder.surface
            if (surface == null || !surface.isValid) {
                return
            }

            val currentPos = _currentPositionMs.value
            val wasPlaying = _isPlaying.value
            val currentSpeed = _playbackSpeed.value
            val activeAid = _audioTracks.value.firstOrNull { it.isSelected }?.id
            val activeSid = _subtitleTracks.value.firstOrNull { it.isSelected }?.id ?: lastActiveSubtitleTrackId

            // 1. Reconnect native surface and configure video output
            try {
                view.mpv.attachSurface(surface)
            } catch (_: Throwable) {}

            view.mpv.setOptionString("force-window", "yes")
            view.mpv.setPropertyString("vo", "gpu")
            view.mpv.setPropertyString("hwdec", resolveHwdecValue())
            view.mpv.setPropertyString("framedrop", "vo")
            _isBuffering.value = true

            // 2. Re-instantiate media stream decoder cleanly on the new Surface
            val startSec = (currentPos / 1000.0).coerceAtLeast(0.0)
            // a live stream has no "last position" to return to: it simply reconnects at the live edge
            if (currentPos > 500L && !(directStreamMode && _isLiveStream.value)) {
                targetResumePositionMs = currentPos
                isResumeSeekVerified = false
                try {
                    view.mpv.setOptionString("start", "$startSec")
                } catch (_: Throwable) {}
                try {
                    view.mpv.setPropertyString("start", "+$startSec")
                } catch (_: Throwable) {}
            }

            resetAdvancedAssBindings()
            applyStreamRequestOptions(view, path)
            try {
                view.mpv.command("loadfile", path, "replace")
            } catch (_: Throwable) {
                view.playFile(path)
            }
            try {
                view.mpv.setPropertyDouble("audio-delay", currentAudioDelayMs / 1000.0)
                view.mpv.setPropertyDouble("sub-delay", currentSubtitleDelayMs / 1000.0)
            } catch (_: Throwable) {}

            view.mpv.setPropertyDouble("speed", currentSpeed.coerceIn(0.25, 4.0))
            view.mpv.setPropertyString("sub-ass", "yes")
            try { view.mpv.setPropertyString("sub-font-provider", "fontconfig") } catch (_: Throwable) {}
            view.mpv.setPropertyBoolean("sub-visibility", true)
            view.mpv.setPropertyString("sub-ass-override", if (subtitleUsesGeneratedAss || subtitleOverrideAssSsa) "force" else "no")
            view.mpv.setPropertyBoolean("embeddedfonts", true)
            view.mpv.setPropertyBoolean("pause", !wasPlaying)
            _isPlaying.value = wasPlaying

            // 3. Re-inject external subtitles if any were loaded
            loadedExternalSubtitles.forEach { subPath ->
                val isSubStream = subPath.startsWith("http://") || subPath.startsWith("https://")
                if (isSubStream || File(subPath).exists()) {
                    try {
                        val subTitle = externalSubtitlesMap[subPath] ?: "Subtitle"
                        view.mpv.command("sub-add", subPath, "auto", subTitle)
                    } catch (_: Throwable) {}
                }
            }
            loadedExternalAudios.forEach { audioPath ->
                val isAudioStream = audioPath.startsWith("http://") || audioPath.startsWith("https://")
                if (isAudioStream || File(audioPath).exists()) {
                    try {
                        val audioTitle = externalAudiosMap[audioPath] ?: "Audio"
                        view.mpv.command("audio-add", audioPath, "auto", audioTitle)
                    } catch (_: Throwable) {}
                }
            }

            // 4. Fine seek & track restoration
            playerScope.launch {
                if (currentPos > 500L) {
                    var verified = false
                    val sec = currentPos / 1000.0
                    repeat(8) { attempt ->
                        if (verified || isReleased) return@repeat
                        delay(if (attempt == 0) 100L else 150L)
                        try {
                            withMpvLock(Unit) { v ->
                            val realPosSec = v.mpv.getPropertyDouble("time-pos") ?: -1.0
                            val realPosMs = if (realPosSec >= 0.0) (realPosSec * 1000.0).toLong() else -1L
                            if (realPosMs >= 0L && kotlin.math.abs(realPosMs - currentPos) <= 2500L) {
                                verified = true
                                isResumeSeekVerified = true
                                _currentPositionMs.value = realPosMs
                            } else {
                                try {
                                    v.mpv.command("seek", "$sec", "absolute+exact")
                                } catch (_: Throwable) {
                                    v.mpv.command("seek", "$sec", "absolute")
                                }
                            }
                            }
                        } catch (_: Throwable) {}
                    }
                    isResumeSeekVerified = true
                }
                try {
                    withMpvLock(Unit) { v ->
                    if (activeAid != null && activeAid > 0) {
                        try { v.mpv.setPropertyInt("aid", activeAid) } catch (_: Throwable) {}
                    }
                    if (activeSid > 0) {
                        try { v.mpv.setPropertyInt("sid", activeSid) } catch (_: Throwable) {}
                    }
                    v.mpv.setPropertyBoolean("pause", !wasPlaying)
                    _isPlaying.value = wasPlaying
                    }
                } catch (_: Throwable) {}
                if (!onlineStreamMode && !directStreamMode) _isBuffering.value = false
                scheduleAdvancedAssSync(900L)
            }
        } catch (t: Throwable) {
            if (!onlineStreamMode && !directStreamMode) _isBuffering.value = false
            t.printStackTrace()
        }
    }

    // ==========================================
    // SMART AUTO PLAYBACK
    // ==========================================
    // Detects codec / resolution / FPS / bit depth / HDR / bitrate once per video (from mpv) and the phone's hardware
    // decoder limits (MediaCodecList), then picks one of the existing decoder modes (HwAccelMode) plus render and
    // buffer tunings. While playing it watches for a decoder that never started and for sustained dropped frames, and
    // steps through compatible fallbacks. It only estimates: it never promises smooth playback.
    private val smartLock = Any()
    @Volatile private var smartEnabled: Boolean = false
    @Volatile private var smartHwMode: HwAccelMode? = null
    private var smartAnalyzedKey: String? = null
    private var smartPlan: SmartPlan? = null
    private var smartDevice: SmartDeviceProfile? = null
    private var smartAnalyzedAt = 0L
    private var smartHwCheckDone = false
    private var smartFallbackSteps = 0
    private var smartPerfModeAt = 0L
    private var smartLastDropAt = 0L
    private var smartAdviceSent = false
    private var smartAdviceId = 0
    private var smartLastDrops = 0
    private val smartDropWindow = ArrayDeque<Pair<Long, Int>>()
    private val smartSavedProps = LinkedHashMap<String, String>()

    /**
     * Auto = Smart Auto Playback chooses the decoder per video. Otherwise [manualMode] is used (HW+ = direct MediaCodec,
     * HW = MediaCodec copy, SW = CPU), exactly like the existing modes.
     */
    fun setDecoderChoice(auto: Boolean, manualMode: HwAccelMode) {
        synchronized(smartLock) {
            smartEnabled = auto
            val view = mpvView
            if (auto) {
                // analyse the video that is playing right now again
                smartAnalyzedKey = null
            } else {
                smartHwMode = null
                smartPlan = null
                _smartPlaybackReport.value = null
                _smartAdvice.value = null
                if (view != null) smartRestoreTuning(view)
            }
        }
        if (!auto) setHwAccelMode(manualMode)
    }

    private fun smartSet(view: VideoPlayerMpvView, name: String, value: String) {
        try {
            if (!smartSavedProps.containsKey(name)) {
                view.mpv.getPropertyString(name)?.let { smartSavedProps[name] = it }
            }
            view.mpv.setPropertyString(name, value)
        } catch (_: Throwable) {}
    }

    private fun smartRestoreTuning(view: VideoPlayerMpvView) {
        if (smartSavedProps.isEmpty()) return
        for ((name, value) in smartSavedProps) {
            try { view.mpv.setPropertyString(name, value) } catch (_: Throwable) {}
        }
        smartSavedProps.clear()
    }

    private fun smartOnNewFile(view: VideoPlayerMpvView) {
        synchronized(smartLock) {
            smartAnalyzedKey = null
            smartPlan = null
            smartHwMode = null
            smartHwCheckDone = false
            smartFallbackSteps = 0
            smartPerfModeAt = 0L
            smartAdviceSent = false
            smartLastDrops = 0
            smartDropWindow.clear()
            smartRestoreTuning(view)
            _smartPlaybackReport.value = null
            _smartAdvice.value = null
        }
    }

    private fun smartReadStream(view: VideoPlayerMpvView): SmartStreamInfo? {
        val codec = view.mpv.getPropertyString("video-format") ?: return null
        val w = view.mpv.getPropertyInt("video-params/w") ?: 0
        val h = view.mpv.getPropertyInt("video-params/h") ?: 0
        if (codec.isBlank() || w <= 0 || h <= 0) return null
        val fps = (view.mpv.getPropertyDouble("container-fps") ?: view.mpv.getPropertyDouble("estimated-vf-fps") ?: 0.0)
            .let { if (it > 1.0) it else 30.0 }
        val pix = view.mpv.getPropertyString("video-params/pixelformat") ?: ""
        val tenBit = pix.contains("p10") || pix.contains("p12") || pix.contains("p010") || pix.contains("p012") || pix.contains("p016")
        val gamma = view.mpv.getPropertyString("video-params/gamma") ?: ""
        val hdr = gamma == "pq" || gamma == "hlg"
        val sizeBytes = try { view.mpv.getPropertyDouble("file-size") ?: 0.0 } catch (_: Throwable) { 0.0 }
        val durSec = try { view.mpv.getPropertyDouble("duration") ?: 0.0 } catch (_: Throwable) { 0.0 }
        val bitrate = if (sizeBytes > 0.0 && durSec > 1.0) (sizeBytes * 8.0 / durSec).toLong() else 0L
        return SmartStreamInfo(codec, w, h, fps, tenBit, hdr, bitrate)
    }

    private fun smartDecoderName(mode: HwAccelMode): String = when (mode) {
        HwAccelMode.FORCE -> "HW (MediaCodec)"
        HwAccelMode.PREFER -> "HW copy (MediaCodec)"
        HwAccelMode.DISABLE -> "Software (CPU)"
    }

    private fun smartApplySoftwareTuning(view: VideoPlayerMpvView, tuning: SmartTuning) {
        smartSet(view, "vd-lavc-threads", tuning.lavcThreads.toString())
        if (tuning.lavcFast) smartSet(view, "vd-lavc-fast", "yes")
        if (tuning.skipLoopFilter != "default") smartSet(view, "vd-lavc-skiploopfilter", tuning.skipLoopFilter)
    }

    private fun smartApplyPlan(view: VideoPlayerMpvView, plan: SmartPlan) {
        val t = plan.tuning
        // Decoder first (a changed hwdec re-initialises the decoder; the tunings below are picked up by that).
        if (plan.hw == HwAccelMode.DISABLE) smartApplySoftwareTuning(view, t)
        if (t.framedrop != "vo") smartSet(view, "framedrop", t.framedrop)
        if (t.autosync != 0) smartSet(view, "autosync", t.autosync.toString())
        // Scalers and the demuxer buffer of online streams belong to the streaming profile: only local files are tuned here.
        if (!onlineStreamMode && !directStreamMode) {
            if (t.scale != "spline36") smartSet(view, "scale", t.scale)
            if (t.dscale != "spline36") smartSet(view, "dscale", t.dscale)
            t.readaheadSecs?.let { smartSet(view, "demuxer-readahead-secs", it.toString()) }
            t.demuxerMaxMiB?.let { smartSet(view, "demuxer-max-bytes", "${it}MiB") }
        }
        smartHwMode = plan.hw
        val target = resolveHwdecValue()
        if (view.mpv.getPropertyString("hwdec") != target) view.mpv.setPropertyString("hwdec", target)
    }

    private fun smartPublishReport(plan: SmartPlan, note: String?) {
        val mode = smartHwMode ?: plan.hw
        _smartPlaybackReport.value = SmartPlaybackReport(
            summary = "${plan.stream.shortLabel} - ${smartDecoderName(mode)}",
            tier = plan.tier,
            note = note ?: when (plan.tier) {
                SmartTier.COMFORTABLE -> null
                SmartTier.DEMANDING -> "Close to this device's limit - lighter rendering is on."
                SmartTier.BEYOND_DEVICE -> "More than this device reports it can decode in real time - frames may drop."
            }
        )
    }

    private fun smartEmitAdvice(currentHeight: Int, suggested: Int, reason: String) {
        if (smartAdviceSent) return
        smartAdviceSent = true
        smartAdviceId++
        _smartAdvice.value = SmartLowerResolutionAdvice(smartAdviceId, currentHeight, suggested, reason)
    }

    private fun smartPlaybackTick(view: VideoPlayerMpvView, paused: Boolean) {
        if (!smartEnabled) return
        synchronized(smartLock) {
            val path = currentFilePath ?: return
            val now = System.currentTimeMillis()
            if (smartAnalyzedKey != path) {
                val stream = smartReadStream(view) ?: return
                val device = smartDevice ?: SmartPlaybackAdvisor.deviceProfile(view.context.applicationContext).also { smartDevice = it }
                val plan = SmartPlaybackAdvisor.plan(stream, device)
                smartAnalyzedKey = path
                smartPlan = plan
                smartAnalyzedAt = now
                smartHwCheckDone = false
                smartFallbackSteps = 0
                smartPerfModeAt = 0L
                smartDropWindow.clear()
                smartLastDrops = (view.mpv.getPropertyInt("frame-drop-count") ?: 0) + (view.mpv.getPropertyInt("decoder-frame-drop-count") ?: 0)
                smartApplyPlan(view, plan)
                smartPublishReport(plan, null)
                plan.suggestedHeight?.let { smartEmitAdvice(stream.height, it, plan.reason) }
                return
            }
            val plan = smartPlan ?: return
            smartMonitor(view, plan, now, paused)
        }
    }

    private fun smartMonitor(view: VideoPlayerMpvView, plan: SmartPlan, now: Long, paused: Boolean) {
        if (paused) return

        // 1. The chosen hardware decoder never started (mpv silently fell back to software): try the next compatible mode.
        val mode = smartHwMode ?: plan.hw
        if (!smartHwCheckDone && now - smartAnalyzedAt >= 2500L) {
            smartHwCheckDone = true
            val current = view.mpv.getPropertyString("hwdec-current") ?: ""
            val usingHw = current.isNotBlank() && current != "no"
            if (mode != HwAccelMode.DISABLE && !usingHw && plan.hwDecoderFound && smartFallbackSteps < 2) {
                val next = SmartPlaybackAdvisor.nextCompatibleMode(mode)
                if (next != null) {
                    smartFallbackSteps++
                    smartHwMode = next
                    if (next == HwAccelMode.DISABLE) smartApplySoftwareTuning(view, plan.tuning)
                    view.mpv.setPropertyString("hwdec", resolveHwdecValue())
                    smartAnalyzedAt = now
                    smartHwCheckDone = false
                    smartDropWindow.clear()
                    smartLastDrops = (view.mpv.getPropertyInt("frame-drop-count") ?: 0) + (view.mpv.getPropertyInt("decoder-frame-drop-count") ?: 0)
                    smartPublishReport(plan, "The first decoder could not start for this video - using a compatible fallback.")
                    return
                }
            }
        }

        // 2. Sustained dropped frames: cheaper rendering first, then a lower-resolution suggestion.
        // A subtitle / audio track change briefly stalls playback by itself: those drops are not a sign that the device
        // is too slow, so they must never switch Smart Auto Playback into its lower-quality performance mode.
        if (_isBuffering.value || now - smartAnalyzedAt < 3000L || now - lastSeekAt < 3000L ||
            now < subtitleOpUntilMs + 4000L || now - lastTrackChangeAt < 4000L) {
            smartLastDrops = (view.mpv.getPropertyInt("frame-drop-count") ?: 0) + (view.mpv.getPropertyInt("decoder-frame-drop-count") ?: 0)
            return
        }
        val drops = (view.mpv.getPropertyInt("frame-drop-count") ?: 0) + (view.mpv.getPropertyInt("decoder-frame-drop-count") ?: 0)
        val delta = (drops - smartLastDrops).coerceAtLeast(0)
        smartLastDrops = drops
        if (delta > 0) { smartDropWindow.addLast(now to delta); smartLastDropAt = now }
        while (smartDropWindow.isNotEmpty() && now - smartDropWindow.first().first > 10_000L) smartDropWindow.removeFirst()
        val windowDrops = smartDropWindow.sumOf { it.second }
        val threshold = maxOf(20, (plan.stream.fps * 10.0 * 0.06).toInt())

        // Performance mode is temporary: once playback has been clean for a while the normal sharp rendering comes back.
        if (smartPerfModeAt != 0L && windowDrops == 0 && now - smartPerfModeAt >= 45_000L && now - smartLastDropAt >= 45_000L) {
            smartPerfModeAt = 0L
            smartLastDropAt = now
            if (!onlineStreamMode && !directStreamMode) {
                smartSet(view, "scale", plan.tuning.scale)
                smartSet(view, "dscale", plan.tuning.dscale)
            }
            smartPublishReport(plan, null)
            return
        }
        if (windowDrops < threshold) return

        if (smartPerfModeAt == 0L) {
            smartPerfModeAt = now
            smartDropWindow.clear()
            smartSet(view, "framedrop", "decoder+vo")
            smartSet(view, "autosync", "30")
            if (!onlineStreamMode && !directStreamMode) {
                smartSet(view, "scale", "bilinear")
                smartSet(view, "dscale", "bilinear")
            }
            if ((smartHwMode ?: plan.hw) == HwAccelMode.DISABLE) {
                smartSet(view, "vd-lavc-fast", "yes")
                smartSet(view, "vd-lavc-skiploopfilter", "all")
            }
            smartPublishReport(plan, "Frames were dropping - performance mode is on (lighter rendering).")
        } else if (now - smartPerfModeAt >= 15_000L) {
            val lower = SmartPlaybackAdvisor.stepDownHeight(plan.stream.height)
            smartDropWindow.clear()
            if (lower != null) {
                smartEmitAdvice(plan.stream.height, lower, "Frames are still dropping")
                smartPublishReport(plan, "Still dropping frames - this device is at its limit for this video.")
            }
        }
    }

    private var lastFrameSnapshotAt = 0L
    private var lastSnapshotWasPlaying = true
    private var pollTick = 0
    private var lastHwdecNudgeAt = 0L
    @Volatile private var videoOutputRecoveredForPath: String? = null

    private fun startPolling(scope: CoroutineScope) {
        pollingJob?.cancel()
        pollingJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                var isPausedNow = false
                try {
                    synchronized(advancedAssNativeLock) {
                        if (isReleased) return@launch
                        val view = mpvView
                        if (!isReleased && view != null && view.hasLiveSurface()) {
                        val posSec = view.mpv.getPropertyDouble("time-pos")
                        val durSec = view.mpv.getPropertyDouble("duration")
                        val paused = view.mpv.getPropertyBoolean("pause") ?: true
                        isPausedNow = paused
                        val cacheTimeSec = view.mpv.getPropertyDouble("demuxer-cache-time") ?: 0.0

                        if (posSec != null && posSec >= 0.0) {
                            val realMs = (posSec * 1000.0).toLong()
                            if (!isResumeSeekVerified && targetResumePositionMs > 500L) {
                                if (kotlin.math.abs(realMs - targetResumePositionMs) <= 2500L || realMs > 500L) {
                                    isResumeSeekVerified = true
                                    _currentPositionMs.value = realMs
                                }
                                // Keep target position displayed until first positive position is reached
                            } else {
                                publishPolledPosition(realMs, paused)
                            }
                            if (posSec >= 0.0) {
                                // Online: show the buffering animation while mpv waits for the cache (e.g. after a long
                                // seek into a region that is not loaded yet) and hide it as soon as playback resumes.
                                val pausedForCache = view.mpv.getPropertyBoolean("paused-for-cache") == true
                                if (pausedForCache && !lastPausedForCache && directStreamStarted &&
                                    System.currentTimeMillis() - lastSeekAt > 8000L
                                ) {
                                    rebufferTimes.add(System.currentTimeMillis())
                                    while (rebufferTimes.size > 12) rebufferTimes.removeAt(0)
                                }
                                lastPausedForCache = pausedForCache
                                _isBuffering.value = if (onlineStreamMode) {
                                    pausedForCache ||
                                        // mpv's refresh-seek after a subtitle change is not a real wait for data
                                        (view.mpv.getPropertyBoolean("seeking") == true && System.currentTimeMillis() >= subtitleOpUntilMs)
                                } else false
                            }
                        }
                        if (!onlineStreamMode && !directStreamMode && !archiveStreamMode && !webLinkMode) {
                            if (paused || (System.currentTimeMillis() - directStreamLoadStartedAt > 1200L)) {
                                _isBuffering.value = false
                            }
                        } else if (onlineStreamMode && (posSec == null || posSec < 0.0) && !directStreamErrorShown) {
                            // The stream has not delivered its first frame yet: keep the buffering animation visible
                            // instead of a silent black screen.
                            _isBuffering.value = true
                        }
                        if (durSec != null && durSec > 0.0) {
                            _durationMs.value = (durSec * 1000.0).toLong()
                        }
                        if (!onlineStreamMode && !directStreamMode && !_playbackFailed.value) {
                            // Offline file that never produces a position / duration (corrupt, truncated, unsupported): mpv goes idle
                            // or never reports a track. Detected here so the player can leave at once instead of hanging or crashing.
                            val nowMs = System.currentTimeMillis()
                            val watchPath = currentFilePath
                            if (watchPath != failureWatchPath || (posSec != null && posSec >= 0.0) || (durSec != null && durSec > 0.0)) {
                                failureWatchPath = watchPath
                                failureWatchHealthyAt = nowMs
                            } else if (watchPath != null && nowMs - failureWatchHealthyAt > 6000L) {
                                val idle = try { view.mpv.getPropertyBoolean("idle-active") == true } catch (_: Throwable) { false }
                                val tracks = try { view.mpv.getPropertyInt("track-list/count") ?: 0 } catch (_: Throwable) { 0 }
                                if ((idle && tracks == 0) || nowMs - failureWatchHealthyAt > 20000L && tracks == 0) {
                                    _playbackFailed.value = true
                                }
                            }
                        }
                        if (!handOverPaused) _isPlaying.value = !paused
                        if (directStreamMode) {
                            updateDirectStreamState(view, posSec, durSec)
                        } else if (onlineStreamMode) {
                            // Network-tab links: a failed open used to leave the
                            // spinner on forever; now it is retried once with plain mpv network options, then reported.
                            updateOpenWatchdog(view, posSec)
                        }
                        if (onlineStreamMode && cacheTimeSec > 0.0) {
                            // demuxer-cache-time is already the absolute end of the cached data
                            _bufferedPositionMs.value = (cacheTimeSec * 1000.0).toLong().coerceAtLeast(_currentPositionMs.value)
                        } else if (cacheTimeSec > 0.0 && posSec != null && posSec >= 0.0) {
                            _bufferedPositionMs.value = ((posSec + cacheTimeSec) * 1000.0).toLong().coerceAtLeast(_currentPositionMs.value)
                        } else {
                            _bufferedPositionMs.value = _currentPositionMs.value
                        }

                        val eof = try {
                            view.mpv.getPropertyBoolean("eof-reached") ?: false
                        } catch (_: Throwable) { false }
                        if (eof) {
                            _eofReached.value = true
                        }

                        pollTick++
                        val slowTick = pollTick % 5 == 0 || pollTick < 3
                        if (slowTick) {
                        val vw = view.mpv.getPropertyInt("dwidth")
                            ?: view.mpv.getPropertyInt("video-params/dw")
                            ?: view.mpv.getPropertyInt("video-params/w")
                            ?: 0
                        val vh = view.mpv.getPropertyInt("dheight")
                            ?: view.mpv.getPropertyInt("video-params/dh")
                            ?: view.mpv.getPropertyInt("video-params/h")
                            ?: 0
                        if (vw > 0 && vh > 0) {
                            if (_videoWidth.value != vw) _videoWidth.value = vw
                            if (_videoHeight.value != vh) _videoHeight.value = vh
                            onVideoReadyForOutputOptions()
                        }

                        // Performance Monitor (twice per second is plenty): dropped frames & hardware acceleration status
                        try {
                            val dropped = view.mpv.getPropertyInt("frame-drop-count")
                                ?: view.mpv.getPropertyInt("vo-drop-frame-count")
                                ?: view.mpv.getPropertyInt("decoder-frame-drop-count")
                                ?: 0
                            val estFps = view.mpv.getPropertyDouble("container-fps")
                                ?: view.mpv.getPropertyDouble("estimated-vf-fps")
                                ?: 0.0
                            val hwdec = view.mpv.getPropertyString("hwdec-current") ?: "mediacodec"

                            _droppedFrameCount.value = dropped
                            if (estFps > 0.0) {
                                _estimatedFps.value = estFps
                            }
                            val isHw = hwdec != "no" && hwdec.isNotBlank()
                            _isHwAccelActive.value = isHw

                            if (dropped > lastDroppedFrames && !paused && !directStreamMode) {
                                val delta = dropped - lastDroppedFrames
                                val nowMs = System.currentTimeMillis()
                                // Re-setting hwdec re-initialises the decoder (a visible hitch), so it is only done when the
                                // decoder really is not the wanted one, and at most once every 20 s - never as a reaction to
                                // every few dropped frames (that made the stutter worse).
                                if (delta >= 2 && nowMs - lastHwdecNudgeAt > 20000L && !smartEnabled) {
                                    val wanted = if (lastAppliedVfVideoFilter.isNotEmpty()) HwAccelMode.PREFER.mpvValue else "mediacodec,mediacodec-copy"
                                    val current = view.mpv.getPropertyString("hwdec") ?: ""
                                    if (current != wanted && !isHw) {
                                        lastHwdecNudgeAt = nowMs
                                        view.mpv.setPropertyString("hwdec", wanted)
                                        view.mpv.setPropertyString("framedrop", "vo")
                                        _performanceStatus.value = "Frame drops ($delta) resolved via MediaCodec HW alignment"
                                    }
                                }
                            } else {
                                _performanceStatus.value = if (isHw) "MediaCodec HW Accelerated" else "Software Decoder Active"
                            }
                            lastDroppedFrames = dropped
                        } catch (_: Throwable) {
                            // Non-critical metric error
                        }
                        // Black-screen safety net: if audio/timeline is actively advancing (> 1.5s) on a video stream
                        // but vo-configured or video-out-params failed to come up, automatically fall back to copyback/SW once.
                        try {
                            val watchFile = currentFilePath
                            if (!paused && posSec != null && posSec > 1.5 && vw > 0 && vh > 0 &&
                                watchFile != null && videoOutputRecoveredForPath != watchFile
                            ) {
                                val voOk = view.mpv.getPropertyBoolean("vo-configured") == true
                                val outW = view.mpv.getPropertyInt("video-out-params/w") ?: 0
                                if (!voOk || outW <= 0) {
                                    videoOutputRecoveredForPath = watchFile
                                    val curHw = view.mpv.getPropertyString("hwdec-current") ?: ""
                                    val fallbackHw = if (curHw == "mediacodec-copy") "no" else "mediacodec-copy"
                                    val surface = view.holder.surface
                                    if (!voOk && surface != null && surface.isValid) {
                                        view.mpv.attachSurface(surface)
                                    }
                                    view.mpv.setOptionString("force-window", "yes")
                                    if (view.mpv.getPropertyString("vo") != "gpu") view.mpv.setPropertyString("vo", "gpu")
                                    view.mpv.setPropertyString("hwdec", fallbackHw)
                                    nudgeRedrawIfPaused()
                                }
                            }
                        } catch (_: Throwable) {}
                        try { smartPlaybackTick(view, paused) } catch (_: Throwable) {}
                        }

                        // The delays dialled in by the user always win: mpv can fall back to 0 on its own (file / stream reload,
                        // retry, subtitle track swap), while the panel keeps showing the user's value.
                        try { enforceUserDelays(view) } catch (_: Throwable) {}

                        // Update tracks/chapters: immediately whenever mpv's track list changes
                        // (embedded tracks discovered, external subtitle/audio added), every 400 ms
                        // during the first seconds after a load, then every 2 s. Frame snapshot
                        // keeps its own ~2 s cadence.
                        try {
                            val now = System.currentTimeMillis()
                            val trackCount = try { view.mpv.getPropertyInt("track-list/count") } catch (_: Throwable) { null } ?: 0
                            val sinceLoad = now - trackDiscoveryStartedAt
                            val interval = if (sinceLoad in 0L..6000L) 400L else 2000L
                            if (trackCount != lastTrackListCount || now - lastTrackRefreshAt >= interval) {
                                lastTrackListCount = trackCount
                                lastTrackRefreshAt = now
                                refreshTracksAndChapters()
                            }
                            // The frame copy is only used as a freeze frame for rotation / exit. A full-screen PixelCopy every 2 s
                            // stalled the picture and churned memory, so it is kept rare (every 24 s while playing, once after a pause).
                            val captureEvery = if (paused) 4000L else 24000L
                            if (now - lastFrameSnapshotAt >= captureEvery && view.hasLiveSurface()) {
                                if (!paused || lastSnapshotWasPlaying) {
                                    lastFrameSnapshotAt = now
                                    lastSnapshotWasPlaying = !paused
                                    captureCurrentFrame()
                                }
                            }
                        } catch (_: Throwable) {}
                        }
                    }
                } catch (t: Throwable) {
                    // Ignore transient polling errors
                }
                delay(if (isPausedNow) 320L else 110L)
            }
        }
    }

    private val playerScope = CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())

    /**
     * Suspends until mpv has actually opened the CURRENT file (its `path` is set and it reports
     * tracks), i.e. the moment `sub-add`/`audio-add` and track discovery become possible.
     * Returns false on timeout. Replaces guessing with fixed sleeps, which made subtitle restore
     * and track lists appear late or only "sometimes".
     */
    suspend fun awaitFileLoaded(timeoutMs: Long = 15000L): Boolean {
        val started = System.currentTimeMillis()
        val expected = currentFilePath
        while (!isReleased) {
            val elapsed = System.currentTimeMillis() - started
            if (elapsed > timeoutMs) return false
            val ready = withMpvLock(false) { v ->
                val playing = try { v.mpv.getPropertyString("path") } catch (_: Throwable) { null }
                val count = try { v.mpv.getPropertyInt("track-list/count") } catch (_: Throwable) { null } ?: 0
                val samePath = playing != null && (
                    expected == null || playing == expected ||
                        playing.removePrefix("file://") == expected.removePrefix("file://")
                    )
                // After 1.5 s accept any opened file, in case mpv reports the path differently.
                count > 0 && playing != null && (samePath || elapsed > 1500L)
            }
            if (ready) return true
            delay(20L)
        }
        return false
    }

    private suspend fun discoverTracksPromptly() {
        awaitFileLoaded(20000L)
        if (isReleased) return
        refreshTracksAndChapters()
        delay(150L)
        refreshTracksAndChapters()
        delay(600L)
        refreshTracksAndChapters()
    }

    fun loadVideo(filePath: String, startPositionMs: Long = 0L) {
        if (filePath.isBlank()) {
            _errorMessage.value = "Invalid video file path"
            _playbackFailed.value = true
            return
        }
        com.example.util.CrashReporter.breadcrumb("mpv loadVideo: ${filePath.take(300)} start=${startPositionMs}ms")
        val isFdOrStream = filePath.startsWith("fd://") || filePath.startsWith("http://") || filePath.startsWith("https://") || filePath.startsWith("rtsp://")
        if (!isFdOrStream) {
            val file = File(filePath)
            if (!file.exists() || file.length() == 0L) {
                _errorMessage.value = "Video file does not exist or is inaccessible"
                _playbackFailed.value = true
                return
            }
        }
        // ytdl_hook (yt-dlp) is only on for pages that were routed to it; every other load keeps it off
        if (!ytdlpMode) com.example.ytdlp.YtdlpManager.disableMpvHook()
        _errorMessage.value = null
        _playbackFailed.value = false
        failureWatchPath = null
        _isBuffering.value = true
        if (currentFilePath != filePath) {
            builtInSubtitleNames.clear()
            loadedExternalSubtitles.clear()
            loadedExternalAudios.clear()
            externalAudiosMap.clear()
            externalAudiosLangMap.clear()
            SubtitleFontManager.clearVideoEmbeddedFonts()
        }
        currentFilePath = filePath
        pendingFilePath = filePath
        pendingStartPositionMs = startPositionMs
        targetResumePositionMs = startPositionMs
        isResumeSeekVerified = (startPositionMs <= 500L)
        if (startPositionMs > 500L) {
            _currentPositionMs.value = startPositionMs
        }
        AppStorageManager.setActivePlaybackPath(filePath)

        val view = mpvView
        if (view != null && view.hasLiveSurface() && isSurfaceReady) {
            if (!isFdOrStream) {
                playerScope.launch(Dispatchers.IO) {
                    try {
                        SubtitleFontManager.syncFonts(view.context, filePath)
                    } catch (_: Throwable) {}
                }
            }
            pendingFilePath = null
            pendingStartPositionMs = 0L
            loadVideoInternal(filePath, startPositionMs)
        }
        // If the native surface is not ready yet, onSurfaceReady() performs the
        // single initial load from pendingFilePath. This avoids a duplicate decoder load.
    }

    private fun loadVideoInternal(filePath: String, startPositionMs: Long = 0L) {
        if (isReleased) return
        subtitleSelectionGeneration.incrementAndGet()
        val view = mpvView ?: return
        _isBuffering.value = true
        val isArchive = archiveStreamMode || com.example.util.archive.ArchiveStore.isArchivePath(filePath) || com.example.util.archive.ArchiveStreamServer.isLoopbackUrl(filePath)
        if (isArchive) {
            archiveStreamMode = true
            onlineStreamMode = true
        }
        _eofReached.value = false
        videoOutputRecoveredForPath = null
        subtitlesLoadedOnce = false
        subtitleUsesGeneratedAss = false
        _durationMs.value = 0L
        // an imported stream is treated as live until mpv reports a real duration
        _isLiveStream.value = directStreamMode
        _liveSeekRange.value = null
        directStreamStarted = false
        directStreamErrorShown = false
        liveReconnects = 0
        rebufferTimes.clear()
        lastPausedForCache = false
        directStreamLoadStartedAt = System.currentTimeMillis()
        if (!isRetryLoad) onlineLoadRetries = 0
        isRetryLoad = false
        _subtitleTracks.value = emptyList()
        resetAdvancedAssBindings()
        lastAppliedNativeAssOverride = null
        _audioTracks.value = emptyList()
        // Selections belong to ONE video: never carry the 2nd subtitle over to the next file.
        _secondarySubtitleTrackId.value = 0
        lastActiveSubtitleTrackId = 0
        userSubtitleIdentity = null
        subtitleReloadUntilMs = 0L
        isSubtitleExplicitlyDisabled = false
        primarySubtitleDeselected = false
        trackDiscoveryStartedAt = System.currentTimeMillis()
        lastTrackListCount = -1
        lastTrackRefreshAt = 0L

        val initialPos = if (startPositionMs > 500L) startPositionMs else 0L
        targetResumePositionMs = initialPos
        isResumeSeekVerified = (initialPos <= 500L)
        _currentPositionMs.value = initialPos

        try {
            val startSec = initialPos / 1000.0
            try {
                // Do not disable native track selection while a new file is opening.
                // mpv's auto mode is responsible for honoring container/Matroska
                // default/forced/language metadata when the user has no explicit choice.
                view.mpv.setPropertyString("aid", "auto")
                view.mpv.setPropertyString("sid", "auto")
                view.mpv.setPropertyString("secondary-sid", "no")
            } catch (_: Throwable) {}
            // Provider / IPTV streams go through the app's AntiDPI + DNS-over-HTTPS proxy (Network settings) when it is on.
            // The first attempt is a plain direct connection (what the reference app does); the proxy is the second
            // route, tried when the direct one does not start. A host that is known to need the proxy starts with it.
            proxyCandidate = if (directStreamMode && !filePath.startsWith("http://127.0.0.1") && !filePath.startsWith("http://localhost")) {
                try { NetworkBypass.ffmpegProxyOption(view.context) } catch (_: Throwable) { null }
            } else null
            streamHost = if (directStreamMode) try { android.net.Uri.parse(filePath).host?.lowercase() } catch (_: Throwable) { null } else null
            bypassProxyOption = if (proxyCandidate != null && streamHost?.let { streamHostUsesProxy[it] } == true) proxyCandidate else null
            smartOnNewFile(view)
            applyPassthroughBeforeLoad(view)
            applyStreamingProfile(view, onlineStreamMode)
            applyStreamRequestOptions(view, filePath)
            try { view.mpv.setPropertyString("hls-bitrate", if (directStreamMode) hlsBitrate else if (webLinkMode) "no" else "max") } catch (_: Throwable) {}
            if (directStreamMode || lastLoadWasDirect || webLinkMode || onlineStreamMode) {
                // Fully close previous stream/channel FIRST to release active sockets and buffers
                try {
                    view.mpv.command("stop")
                } catch (_: Throwable) {}
                _bufferedPositionMs.value = 0L
            }
            lastLoadWasDirect = directStreamMode
            val mpvTarget = proxied(filePath)
            // Resume: mpv opens the file AT the saved position. Without this it opened at 0, showed the very
            // first frame and only then seeked (long on a 17-18 GB 4K MKV).
            try {
                if (initialPos > 500L && !directStreamMode) {
                    view.mpv.setPropertyString("start", "$startSec")
                    startOptionActive = true
                } else clearStartOption()
            } catch (_: Throwable) {}
            try {
                view.mpv.command("loadfile", mpvTarget, "replace")
            } catch (_: Throwable) {
                view.playFile(mpvTarget)
            }
            try {
                view.mpv.setPropertyDouble("audio-delay", currentAudioDelayMs / 1000.0)
                view.mpv.setPropertyDouble("sub-delay", currentSubtitleDelayMs / 1000.0)
            } catch (_: Throwable) {}

            try {
                // Every write re-initialises the decoder / video output (and re-seeks), so unchanged values are not re-written.
                val wantedHw = resolveHwdecValue().let { if (directStreamMode && it == "mediacodec") "mediacodec,mediacodec-copy" else it }
                if (view.mpv.getPropertyString("hwdec") != wantedHw) view.mpv.setPropertyString("hwdec", wantedHw)
                if (view.mpv.getPropertyString("framedrop") != "vo") view.mpv.setPropertyString("framedrop", "vo")
                val wantedSpeed = _playbackSpeed.value.coerceIn(0.25, 4.0)
                if (kotlin.math.abs((view.mpv.getPropertyDouble("speed") ?: 1.0) - wantedSpeed) > 0.001) view.mpv.setPropertyDouble("speed", wantedSpeed)
                view.mpv.setPropertyBoolean("pause", false)
                view.mpv.setPropertyString("sub-ass", "yes")
                view.mpv.setPropertyBoolean("sub-visibility", true)
                view.mpv.setPropertyString("sub-ass-override", if (subtitleOverrideAssSsa) "force" else "no")
                view.mpv.setPropertyString("sub-auto", if (subtitleAutoLoadExternal) "exact" else "no")
                view.mpv.setPropertyBoolean("embeddedfonts", true)
                if (subtitleOverrideAssSsa) {
                    view.mpv.setPropertyString("sub-scale-with-window", if (subtitleScaleWithWindow) "yes" else "no")
                    view.mpv.setPropertyDouble("sub-scale", subtitleScale.coerceIn(0.5, 3.0))
                    view.mpv.setPropertyDouble("sub-pos", subtitlePosition.coerceIn(0.0, 150.0))
                } else {
                    // Neutral values are required because mpv documents that sub-scale and
                    // sub-pos can affect ASS/SSA even when the main override is disabled.
                    view.mpv.setPropertyString("sub-scale-with-window", "yes")
                    view.mpv.setPropertyDouble("sub-scale", 1.0)
                    view.mpv.setPropertyDouble("sub-pos", 100.0)
                    view.mpv.setPropertyBoolean("sub-ass-scale-with-window", false)
                    view.mpv.setPropertyBoolean("sub-ass-force-margins", false)
                    view.mpv.setPropertyString("sub-ass-force-style", "")
                }
                if (!subtitleFontDirectory.isNullOrBlank()) {
                    view.mpv.setPropertyString("sub-fonts-dir", subtitleFontDirectory!!)
                }
                // The user's selected font is libass' default family; glyphs it lacks are
                // swapped to Go Noto inside the subtitle text (SubtitleFontManager.applyGlyphFallback).
                view.mpv.setPropertyString(
                    "sub-font",
                    subtitleFontFamily?.takeIf { it.isNotBlank() } ?: SubtitleFontManager.BUNDLED_FALLBACK_FONT_FAMILY
                )
                // Keep mpv's native automatic track selection enabled. Explicit saved/user
                // selections are applied later by the existing restoration/manual-selection path.
                view.mpv.setPropertyString("aid", "auto")
                view.mpv.setPropertyString("sid", "auto")
                try { view.mpv.setPropertyString("secondary-sid", "no") } catch (_: Throwable) {}
                view.mpv.setPropertyString("volume-max", "200")
                view.mpv.setPropertyInt("volume", currentVolumeLevel)
                run {
                    val wantedPitch = if (currentAudioPitchCorrection) "yes" else "no"
                    if (view.mpv.getPropertyString("audio-pitch-correction") != wantedPitch) view.mpv.setPropertyString("audio-pitch-correction", wantedPitch)
                }
                updateAudioFilters()
                applyVideoAdjustments(immediate = true)
            } catch (_: Throwable) {}
            _isPlaying.value = true

            // Discover audio/subtitle tracks the instant mpv has the file open (no fixed sleeps,
            // and not blocked by the resume-seek verification below).
            playerScope.launch { discoverTracksPromptly() }
            if (onlineStreamMode) {
                val onlinePath = filePath
                playerScope.launch { attachOnlineAudios(onlinePath) }
            }

            playerScope.launch {
                if (initialPos > 500L) {
                    val sec = initialPos / 1000.0
                    var confirmed = false
                    for (attempt in 0..20) {
                        if (confirmed || isReleased) break
                        delay(if (attempt == 0) 50L else 100L)
                        try {
                            withMpvLock(Unit) { v ->
                            val realPosSec = v.mpv.getPropertyDouble("time-pos") ?: -1.0
                            val realPosMs = if (realPosSec >= 0.0) (realPosSec * 1000.0).toLong() else -1L
                            if (realPosMs >= 0L && kotlin.math.abs(realPosMs - initialPos) <= 2500L) {
                                confirmed = true
                                isResumeSeekVerified = true
                                _currentPositionMs.value = realPosMs
                                if (!onlineStreamMode) _isBuffering.value = false
                            } else {
                                try {
                                    v.mpv.command("seek", "$sec", "absolute+exact")
                                } catch (_: Throwable) {
                                    v.mpv.command("seek", "$sec", "absolute")
                                }
                            }
                            }
                        } catch (_: Throwable) {}
                    }
                    isResumeSeekVerified = true
                    clearStartOption()
                } else {
                    delay(50L)
                }

                try {
                    withMpvLock(Unit) { v ->
                    v.mpv.setPropertyBoolean("pause", false)
                    _isPlaying.value = true
                    // Streams keep showing the buffering animation until mpv really has a picture;
                    // the poll loop clears it.
                    if (!onlineStreamMode && !directStreamMode) _isBuffering.value = false
                    }
                } catch (_: Throwable) {
                    if (!onlineStreamMode && !directStreamMode) _isBuffering.value = false
                }

            }
        } catch (t: Throwable) {
            t.printStackTrace()
            _errorMessage.value = "Error loading video: ${t.localizedMessage ?: "Unknown codec or format error"}"
            if (!onlineStreamMode && !directStreamMode) {
                _isBuffering.value = false
                _playbackFailed.value = true
            }
        }

        // Asynchronously extract real tracks, dimensions, and sibling subtitles in background IO to eliminate startup delay
        if (onlineStreamMode) return
        playerScope.launch {
            try {
                val retriever = android.media.MediaMetadataRetriever()
                if (filePath.startsWith("fd://")) {
                    val fdInt = filePath.removePrefix("fd://").toIntOrNull()
                    if (fdInt != null) {
                        val pfd = ParcelFileDescriptor.fromFd(fdInt)
                        retriever.setDataSource(pfd.fileDescriptor)
                    }
                } else {
                    retriever.setDataSource(filePath)
                }
                var w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                var h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if ((rot == 90 || rot == 270) && w > 0 && h > 0) {
                    val tmp = w
                    w = h
                    h = tmp
                }
                retriever.release()
                if (w > 0 && h > 0) {
                    _videoWidth.value = w
                    _videoHeight.value = h
                }
            } catch (_: Throwable) {}

            extractRealTracksFromFile(filePath)

        }
    }

    fun togglePlayPause() {
        // an online video that is still buffering keeps loading; pausing it only stopped the loading
        if (_isPlaying.value && _isBuffering.value && onlineStreamMode) return
        if (_isPlaying.value) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        _isPlaying.value = true
        com.example.ui.screens.DlnaCast.onLocalPlayPause(true)
        com.example.ui.screens.GoogleCastClient.onLocalPlayPause(true)
        try {
            mpvView?.mpv?.setPropertyBoolean("pause", false)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun pause() {
        _isPlaying.value = false
        com.example.ui.screens.DlnaCast.onLocalPlayPause(false)
        com.example.ui.screens.GoogleCastClient.onLocalPlayPause(false)
        try {
            mpvView?.mpv?.setPropertyBoolean("pause", true)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun setPreciseSeekingEnabled(enabled: Boolean) {
        preciseSeekingEnabled = enabled
    }

    fun seekTo(timeMs: Long) {
        val target = liveAdjustedSeek(timeMs) ?: return
        com.example.ui.screens.DlnaCast.onLocalSeek(target)
        com.example.ui.screens.GoogleCastClient.onLocalSeek(target)
        seekToInternal(target)
    }

    /** Jumps to the start of the next ([forward] = true) or previous subtitle line of the active subtitle track. */
    fun seekToAdjacentSubtitle(forward: Boolean) {
        try {
            val wasAtEof = _eofReached.value
            _eofReached.value = false
            lastSeekAt = System.currentTimeMillis()
            mpvView?.mpv?.command("sub-seek", if (forward) "1" else "-1")
            if (wasAtEof) {
                mpvView?.mpv?.setPropertyBoolean("pause", false)
                _isPlaying.value = true
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    private fun seekToInternal(timeMs: Long) {
        lastSeekAt = System.currentTimeMillis()
        try {
            // Seeking away from the very end: with keep-open mpv sits paused at EOF, so the video
            // must be un-paused again or "drag the slider back and play" appears to do nothing.
            val wasAtEof = _eofReached.value || (try { mpvView?.mpv?.getPropertyBoolean("eof-reached") } catch (_: Throwable) { null } == true)
            _eofReached.value = false
            val sec = timeMs / 1000.0
            val now = System.currentTimeMillis()
            // seeks that follow each other quickly = the finger is scrubbing: nearest-keyframe seeks show a new picture at once, the exact
            // seek to the final spot follows as soon as the finger rests (a few ms after the last move)
            val scrubbing = now - lastScrubSeekAt < 600L
            lastScrubSeekAt = now
            seekPendingTargetMs = timeMs
            seekPendingAt = now
            _currentPositionMs.value = timeMs
            // A finger that only RESTS still sends tiny moves (touch jitter) or the very same spot again and again. Every one of
            // them used to restart mpv's seek (the sound was flushed and repeated every few milliseconds, the picture flipped
            // between one or two frames) and pushed the exact seek further away, so it never came. A move that stays close to
            // the spot already sent changes nothing on the screen: it only updates where the exact seek will land.
            // A resting finger also jitters a pixel or two back and forth; on a long video one pixel is seconds. Such a small
            // move AGAINST the direction of travel is jitter: it must not send mpv back and forth between two key frames.
            // The exact seek has put the video on the chosen spot and the finger is still down: tiny moves around that spot are
            // touch jitter and must not pull the video back (then forward again) - it simply plays on from there.
            if (!scrubbing) settledScrubTargetMs = -1L
            if (scrubbing && settledScrubTargetMs >= 0L) {
                if (kotlin.math.abs(timeMs - settledScrubTargetMs) < 1000L) {
                    scrubFinalTargetMs = settledScrubTargetMs
                    if (wasAtEof) {
                        mpvView?.mpv?.setPropertyBoolean("pause", false)
                        _isPlaying.value = true
                    }
                    return
                }
                settledScrubTargetMs = -1L
            }
            val stepFromIssued = timeMs - lastScrubIssuedTargetMs
            val dir = if (stepFromIssued > 0L) 1 else if (stepFromIssued < 0L) -1 else 0
            // only while the finger rests (nothing was sent for a moment); a finger that really moves back is always followed
            val jitter = scrubbing && lastScrubIssuedTargetMs >= 0L && dir != 0 && lastScrubDir != 0 && dir != lastScrubDir &&
                kotlin.math.abs(stepFromIssued) < 1500L && now - lastScrubIssueAt > 150L
            if (!jitter && dir != 0 && kotlin.math.abs(stepFromIssued) >= SCRUB_MIN_STEP_MS) lastScrubDir = dir
            if (!scrubbing) lastScrubDir = 0
            if (scrubbing && lastScrubIssuedTargetMs >= 0L &&
                (jitter || kotlin.math.abs(timeMs - lastScrubIssuedTargetMs) < SCRUB_MIN_STEP_MS)) {
                scrubFinalTargetMs = timeMs
                if (wasAtEof) {
                    mpvView?.mpv?.setPropertyBoolean("pause", false)
                    _isPlaying.value = true
                }
                return
            }
            trailingExactSeekJob?.cancel()
            lastScrubIssuedTargetMs = timeMs
            scrubFinalTargetMs = timeMs
            if (!scrubbing) {
                seekStage = 0
                scrubIssueJob?.cancel()
                scrubIssueJob = null
                mpvView?.mpv?.command("seek", "$sec", if (preciseSeekingEnabled) "absolute+exact" else "absolute")
            } else {
                seekStage = 1
                muteForScrub()
                // a finger sends 60-120 moves a second: mpv gets at most one key-frame seek every 45 ms (always the newest spot),
                // so it is never flooded and the picture keeps following the finger smoothly
                scrubIssueJob?.cancel()
                val sinceIssue = now - lastScrubIssueAt
                if (sinceIssue >= 45L) {
                    lastScrubIssueAt = now
                    scrubIssueJob = null
                    mpvView?.mpv?.command("seek", "$sec", "absolute+keyframes")
                } else {
                    scrubIssueJob = playerScope.launch {
                        kotlinx.coroutines.delay(45L - sinceIssue)
                        lastScrubIssueAt = System.currentTimeMillis()
                        try { mpvView?.mpv?.command("seek", "$sec", "absolute+keyframes") } catch (_: Throwable) {}
                    }
                }
                // the finger rests: the exact frame of the chosen spot
                trailingExactSeekJob = playerScope.launch {
                    kotlinx.coroutines.delay(90L)
                    try {
                        // where the finger finally stopped (it may have drifted a little since this seek was scheduled)
                        val finalMs = if (scrubFinalTargetMs >= 0L) scrubFinalTargetMs else timeMs
                        seekPendingTargetMs = finalMs
                        seekPendingAt = System.currentTimeMillis()
                        seekStage = 2
                        lastScrubIssuedTargetMs = finalMs
                        settledScrubTargetMs = finalMs
                        mpvView?.mpv?.command("seek", "${finalMs / 1000.0}", "absolute+exact")
                        unmuteAfterScrub()
                    } catch (_: Throwable) {
                        seekStage = 0
                        unmuteAfterScrub()
                    }
                }
            }
            if (wasAtEof) {
                mpvView?.mpv?.setPropertyBoolean("pause", false)
                _isPlaying.value = true
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    private var currentVolumeLevel: Int = 100
    private var currentAudioChannelMode: AudioChannelMode = AudioChannelMode.AUTO_SAFE
    private var currentVolumeNormalization: Boolean = false
    private var currentDynamicRangeCompression: Boolean = false
    private var currentNightMode: Boolean = false
    private var currentVoiceEnhance: Boolean = false
    private var currentAudioSurroundMode: AudioSurroundMode = AudioSurroundMode.OFF
    private var currentEqualizerEnabled: Boolean = false
    private var currentEq60Hz: Float = 0f
    private var currentEq230Hz: Float = 0f
    private var currentEq910Hz: Float = 0f
    private var currentEq3600Hz: Float = 0f
    private var currentEq14000Hz: Float = 0f
    private var currentVolumeBoostDb: Float = 0f
    private var lastAppliedAudioFilters: String = ""
    private var limiterKeptInChain: Boolean = false
    private var audioFilterUpdateJob: kotlinx.coroutines.Job? = null

    private fun updateAudioFilters(immediate: Boolean = false) {
        try {
            val view = mpvView ?: return
            
            val filterList = mutableListOf<String>()

            // 1. Audio Channel Mode routing filter (pan - zero device teardown, zero dropout)
            when (currentAudioChannelMode) {
                AudioChannelMode.MONO -> filterList.add("pan=stereo|c0=0.5*c0+0.5*c1|c1=0.5*c0+0.5*c1")
                AudioChannelMode.LEFT -> filterList.add("pan=stereo|c0=c0|c1=c0")
                AudioChannelMode.RIGHT -> filterList.add("pan=stereo|c0=c1|c1=c1")
                AudioChannelMode.REVERSED_STEREO -> filterList.add("pan=stereo|c0=c1|c1=c0")
                else -> {}
            }

            // 2. Real-Time 5-Band Equalizer (60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz)
            if (currentEqualizerEnabled) {
                val hasNonZeroGain = kotlin.math.abs(currentEq60Hz) > 0.05f ||
                        kotlin.math.abs(currentEq230Hz) > 0.05f ||
                        kotlin.math.abs(currentEq910Hz) > 0.05f ||
                        kotlin.math.abs(currentEq3600Hz) > 0.05f ||
                        kotlin.math.abs(currentEq14000Hz) > 0.05f
                if (hasNonZeroGain) {
                    val eqFilter = "lavfi=[equalizer=f=60:t=q:w=1.0:g=%.2f,equalizer=f=230:t=q:w=1.0:g=%.2f,equalizer=f=910:t=q:w=1.0:g=%.2f,equalizer=f=3600:t=q:w=1.0:g=%.2f,equalizer=f=14000:t=q:w=1.0:g=%.2f]".format(
                        java.util.Locale.US,
                        currentEq60Hz,
                        currentEq230Hz,
                        currentEq910Hz,
                        currentEq3600Hz,
                        currentEq14000Hz
                    )
                    filterList.add(eqFilter)
                }
            }

            // 3. Real-Time Volume Boost (0 dB to +10 dB)
            if (currentVolumeBoostDb > 0.05f) {
                val boostFilter = "lavfi=[volume=volume=+%.2fdB]".format(java.util.Locale.US, currentVolumeBoostDb)
                filterList.add(boostFilter)
            }

            // 4. Voice Enhancement (dialogue clarity filter)
            if (currentVoiceEnhance) {
                filterList.add("lavfi=[equalizer=f=3000:t=q:w=1.5:g=5.0,highpass=f=100,lowpass=f=10000]")
            }

            // 5. Volume Normalization (low-latency dynaudnorm)
            if (currentVolumeNormalization) {
                // Low-latency dynamic normalizer (f=12 frames = ~50ms lookahead vs 1750ms of f=75)
                filterList.add("lavfi=[dynaudnorm=f=12:g=7:p=0.95:m=10.0]")
            }

            // 6. Dynamic Range Compression (DRC - responsive acompressor)
            if (currentDynamicRangeCompression) {
                filterList.add("lavfi=[acompressor=threshold=-20dB:ratio=4:attack=15:release=150:makeup=2dB]")
            }

            // 6b. Night Mode / Dialogue Boost (tames loud SFX & boosts vocal frequencies cleanly without crackle)
            if (currentNightMode) {
                filterList.add("lavfi=[highpass=f=85,acompressor=threshold=-22dB:ratio=4.5:attack=10:release=180:makeup=3dB,equalizer=f=220:t=q:w=1.2:g=-2.5,equalizer=f=1800:t=q:w=1.0:g=3.5,equalizer=f=3200:t=q:w=1.2:g=4.0]")
            }

            // 7. Surround / Spatial Sound Filter
            if (currentAudioSurroundMode != AudioSurroundMode.OFF && currentAudioSurroundMode.filterString.isNotBlank()) {
                filterList.add(currentAudioSurroundMode.filterString)
            }

            // 8. Peak Limiter / Soft-Clipping protection (asc=false for instant zero-latency processing)
            val hasBoostOrHighEq = currentNightMode || currentVolumeLevel > 100 || currentVolumeBoostDb > 0.05f || (currentEqualizerEnabled && (currentEq60Hz > 0.5f || currentEq230Hz > 0.5f || currentEq910Hz > 0.5f || currentEq3600Hz > 0.5f || currentEq14000Hz > 0.5f))
            // Once the limiter has been needed it stays in the chain: adding / removing a filter while a slider is dragged
            // across the +0.5 dB point would rebuild the whole chain one extra time (audible gap).
            if (hasBoostOrHighEq) limiterKeptInChain = true
            else if (filterList.isEmpty()) limiterKeptInChain = false
            if (hasBoostOrHighEq || (limiterKeptInChain && filterList.isNotEmpty())) {
                filterList.add("lavfi=[alimiter=limit=0.98:attack=5:release=50:asc=false]")
            }

            // Passthrough sends the raw stream to the receiver: any audio filter would force decoding, so none is used while it is on
            val afString = if (optPassthrough) "" else filterList.joinToString(",")
            if (afString == lastAppliedAudioFilters) {
                return
            }

            fun applyFilter() {
                try {
                    if (isReleased) return
                    lastAppliedAudioFilters = afString
                    view.mpv.setPropertyString("af", afString)
                } catch (t: Throwable) {
                    t.printStackTrace()
                }
            }

            if (immediate) {
                audioFilterUpdateJob?.cancel()
                audioFilterUpdateJob = playerScope.launch(Dispatchers.Default) {
                    applyFilter()
                }
            } else {
                audioFilterUpdateJob?.cancel()
                audioFilterUpdateJob = playerScope.launch(Dispatchers.Default) {
                    // Every `af` change re-initialises mpv's audio filter chain (a short gap + a small rewind of the audio).
                    // While a slider is dragged only the latest value is applied, at most ~7 times a second.
                    delay(140)
                    applyFilter()
                }
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    /**
     * Real-time Equalizer and Volume Boost configuration.
     * Integrates seamlessly with MPV audio filter chain.
     */
    fun setEqualizer(
        enabled: Boolean,
        eq60Hz: Float,
        eq230Hz: Float,
        eq910Hz: Float,
        eq3600Hz: Float,
        eq14000Hz: Float,
        volumeBoostDb: Float,
        immediate: Boolean = false
    ) {
        currentEqualizerEnabled = enabled
        currentEq60Hz = eq60Hz.coerceIn(-12f, 12f)
        currentEq230Hz = eq230Hz.coerceIn(-12f, 12f)
        currentEq910Hz = eq910Hz.coerceIn(-12f, 12f)
        currentEq3600Hz = eq3600Hz.coerceIn(-12f, 12f)
        currentEq14000Hz = eq14000Hz.coerceIn(-12f, 12f)
        currentVolumeBoostDb = volumeBoostDb.coerceIn(0f, 10f)
        updateAudioFilters(immediate = immediate)
    }

    // ==========================================
    // REAL-TIME VIDEO FILTERS & MANUAL ADJUSTMENTS
    // ==========================================
    private var currentVideoFilterPreset: VideoFilterPreset = VideoFilterPreset.NONE
    private var currentManualVideoAdjustments: ManualVideoAdjustments = ManualVideoAdjustments()
    private var lastAppliedVfVideoFilter: String = ""
    private var videoAdjustmentDebounceJob: kotlinx.coroutines.Job? = null

    // Geometric video transform (flip / mirror). This lives in the controller — not only in
    // Compose UI state — because the video is drawn by mpv onto a native SurfaceView, which
    // ignores Compose graphicsLayer rotations. The transform is applied inside mpv's own `vf`
    // chain, so it affects the decoded frames only (audio, subtitles, resolution, aspect ratio
    // and seek/pause state are untouched) and survives seek, pause/play and fullscreen/orientation
    // changes because the mpv filter chain is not tied to the surface.
    private var videoFlipVertical: Boolean = false
    private var videoMirrorHorizontal: Boolean = false

    /**
     * Applies vertical flip and/or horizontal mirror to the actual rendered video frames.
     * Safe to call before the view is attached: the values are stored and applied as soon as a
     * file is loaded (see loadVideoInternal -> applyVideoAdjustments).
     */
    fun setVideoTransform(flipVertical: Boolean, mirrorHorizontal: Boolean) {
        videoFlipVertical = flipVertical
        videoMirrorHorizontal = mirrorHorizontal
        applyVideoAdjustments(immediate = true)
    }

    /**
     * Direct `mediacodec` hands opaque hardware surfaces to the renderer, which mpv's software
     * `vf` filters (hflip / vflip / colorbalance) cannot process. While any `vf` filter is
     * active, a forced direct MediaCodec mode is therefore swapped for `mediacodec-copy`
     * (still hardware decoding, with frames copied back so filters can run). All other modes
     * are returned unchanged.
     */
    private fun resolveHwdecValue(): String {
        // Smart Auto Playback (when on) chooses the decoder per video; otherwise the chosen mode is used as before.
        val mode = if (smartEnabled) (smartHwMode ?: currentHwMode) else currentHwMode
        return if (mode == HwAccelMode.FORCE && lastAppliedVfVideoFilter.isNotEmpty()) {
            HwAccelMode.PREFER.mpvValue
        } else if (mode == HwAccelMode.FORCE) {
            // Try direct zero-copy MediaCodec first, and automatically fall back to MediaCodec copyback
            // so devices/codecs with buggy zero-copy surfaces never render a black screen.
            "mediacodec,mediacodec-copy"
        } else {
            mode.mpvValue
        }
    }

    /**
     * Real-time Video Filter Preset and Fine Manual Adjustments.
     * Integrates with MPV hardware/GPU rendering properties (brightness, contrast, saturation, gamma, hue, sharpen, deband)
     * and temperature/tint color balance video filters.
     */
    fun setVideoFilterAndAdjustments(
        preset: VideoFilterPreset,
        manual: ManualVideoAdjustments,
        immediate: Boolean = false
    ) {
        currentVideoFilterPreset = preset
        currentManualVideoAdjustments = manual
        applyVideoAdjustments(immediate = immediate)
    }

    /**
     * Anime4K: sets mpv's `glsl-shaders` chain (GPU shaders, so no `vf` / hwdec change is needed).
     * Does nothing unless the wanted chain differs from what mpv already has; an unavailable mode clears the chain.
     */
    @Volatile private var wantedGlslChain: String? = null

    private fun applyAnime4kShaders(view: VideoPlayerMpvView): Boolean {
        var fxByShader = false
        try {
            val ctx = view.context.applicationContext
            val anime = Anime4KShaders.resolveMpvValue(ctx, currentManualVideoAdjustments.anime4k)
            val temp = (currentVideoFilterPreset.temperature + currentManualVideoAdjustments.temperature).coerceIn(-100, 100)
            val tint = (currentVideoFilterPreset.tint + currentManualVideoAdjustments.tint).coerceIn(-100, 100)
            val vibrance = currentManualVideoAdjustments.vibrance.coerceIn(-100, 100)
            val shadows = currentManualVideoAdjustments.shadows.coerceIn(-100, 100)
            val denoise = currentManualVideoAdjustments.denoise.coerceIn(0, 100)
            // Mirror / flip and colour/enhancement adjustments as ONE small GPU shader (last in the chain): no filter chain rebuild,
            // no decoder change, no re-seek, so the sound is never touched and the picture does not stop. The subtitles are drawn
            // after it and are not mirrored.
            val wantsFx = videoMirrorHorizontal || videoFlipVertical || temp != 0 || tint != 0 || vibrance != 0 || shadows != 0 || denoise > 0
            val fx = if (wantsFx) fxShaderPath(ctx, videoMirrorHorizontal, videoFlipVertical, temp, tint, vibrance, shadows, denoise) else null
            fxByShader = !wantsFx || fx != null
            val wanted = listOf(anime, fx ?: "").filter { it.isNotEmpty() }.joinToString(":")
            val current = try { view.mpv.getPropertyString("glsl-shaders") ?: "" } catch (_: Throwable) { "" }
            if (current != wanted) {
                // A shader change only re-initialises the GPU renderer (no decoder, no seek): the sound plays on untouched, so no
                // volume fade here. Never on the calling (UI) thread: mpv answers only when its core thread is free.
                wantedGlslChain = wanted
                playerScope.launch(Dispatchers.Default) {
                    withMpvLock(Unit) { v ->
                        try {
                            if (wantedGlslChain == wanted) v.mpv.setPropertyString("glsl-shaders", wanted)
                        } catch (_: Throwable) {}
                    }
                }
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        return fxByShader
    }

    private fun fxShaderPath(
        context: android.content.Context,
        mirror: Boolean,
        flip: Boolean,
        temp: Int,
        tint: Int,
        vibrance: Int,
        shadows: Int,
        denoise: Int
    ): String? {
        return try {
            val dir = File(context.filesDir, "viaura_fx").apply { mkdirs() }
            val name = "viaura_fx_${if (mirror) "h" else ""}${if (flip) "v" else ""}_${temp}_${tint}_${vibrance}_${shadows}_${denoise}.glsl"
            val file = File(dir, name)
            if (!file.exists() || file.length() == 0L) {
                val rs = (temp * 0.003 + tint * 0.0015).coerceIn(-1.0, 1.0)
                val gs = (-tint * 0.003).coerceIn(-1.0, 1.0)
                val bs = (-temp * 0.003 + tint * 0.0015).coerceIn(-1.0, 1.0)
                val vib = (vibrance / 100.0).coerceIn(-1.0, 1.0)
                val sh = (shadows / 100.0).coerceIn(-1.0, 1.0)
                val dn = (denoise / 100.0).coerceIn(0.0, 1.0)
                val body = buildString {
                    append("//!DESC viaura mirror/flip/colour/enhance\n//!HOOK MAIN\n//!BIND HOOKED\n\nvec4 hook() {\n    vec2 p = HOOKED_pos;\n")
                    if (mirror) append("    p.x = 1.0 - p.x;\n")
                    if (flip) append("    p.y = 1.0 - p.y;\n")
                    append("    vec4 c = HOOKED_tex(p);\n")
                    if (dn > 0.0) {
                        val sigma = 0.04 + (1.0 - dn) * 0.08
                        val strength = dn * 0.85
                        append(
                            String.format(
                                java.util.Locale.US,
                                "    vec2 px = HOOKED_pt;\n" +
                                    "    vec3 s1 = HOOKED_tex(p + vec2(px.x, 0.0)).rgb;\n" +
                                    "    vec3 s2 = HOOKED_tex(p - vec2(px.x, 0.0)).rgb;\n" +
                                    "    vec3 s3 = HOOKED_tex(p + vec2(0.0, px.y)).rgb;\n" +
                                    "    vec3 s4 = HOOKED_tex(p - vec2(0.0, px.y)).rgb;\n" +
                                    "    float w1 = exp(-dot(s1 - c.rgb, s1 - c.rgb) / %.5f);\n" +
                                    "    float w2 = exp(-dot(s2 - c.rgb, s2 - c.rgb) / %.5f);\n" +
                                    "    float w3 = exp(-dot(s3 - c.rgb, s3 - c.rgb) / %.5f);\n" +
                                    "    float w4 = exp(-dot(s4 - c.rgb, s4 - c.rgb) / %.5f);\n" +
                                    "    vec3 blur = (c.rgb + s1 * w1 + s2 * w2 + s3 * w3 + s4 * w4) / (1.0 + w1 + w2 + w3 + w4);\n" +
                                    "    c.rgb = mix(c.rgb, blur, %.4f);\n",
                                sigma, sigma, sigma, sigma, strength
                            )
                        )
                    }
                    if (temp != 0 || tint != 0) {
                        append(String.format(java.util.Locale.US, "    c.rgb *= vec3(%.4f, %.4f, %.4f);\n", 1.0 + rs * 0.8, 1.0 + gs * 0.8, 1.0 + bs * 0.8))
                    }
                    if (shadows != 0) {
                        append(
                            String.format(
                                java.util.Locale.US,
                                "    float luma = dot(c.rgb, vec3(0.2126, 0.7152, 0.0722));\n" +
                                    "    float wShadow = pow(clamp(1.0 - luma, 0.0, 1.0), 2.0);\n" +
                                    "    c.rgb = clamp(c.rgb + c.rgb * (%.4f * wShadow) + vec3(%.4f * wShadow * 0.12), 0.0, 1.0);\n",
                                sh * 0.9, sh
                            )
                        )
                    }
                    if (vibrance != 0) {
                        append(
                            String.format(
                                java.util.Locale.US,
                                "    float mx = max(c.r, max(c.g, c.b));\n" +
                                    "    float mn = min(c.r, min(c.g, c.b));\n" +
                                    "    float sat = mx - mn;\n" +
                                    "    float avg = (c.r + c.g + c.b) / 3.0;\n" +
                                    "    float amt = %.4f * (1.0 - clamp(sat * 1.4, 0.0, 1.0));\n" +
                                    "    c.rgb = clamp(mix(vec3(avg), c.rgb, 1.0 + amt), 0.0, 1.0);\n",
                                vib * 0.85
                            )
                        )
                    }
                    append("    return c;\n}\n")
                }
                file.writeText(body)
                dir.listFiles()?.forEach { if (it.name != name && it.name.startsWith("viaura_fx_")) it.delete() }
            }
            file.absolutePath
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyVideoAdjustments(immediate: Boolean = false) {
        try {
            val view = mpvView ?: return
            val fxByShader = applyAnime4kShaders(view)

            val totalBrightness = (currentVideoFilterPreset.brightness + currentManualVideoAdjustments.brightness).coerceIn(-100, 100)
            val totalContrast = (currentVideoFilterPreset.contrast + currentManualVideoAdjustments.contrast).coerceIn(-100, 100)
            val totalSaturation = (currentVideoFilterPreset.saturation + currentManualVideoAdjustments.saturation).coerceIn(-100, 100)
            val totalGamma = (currentVideoFilterPreset.gamma + currentManualVideoAdjustments.gamma).coerceIn(-100, 100)
            val totalHue = (currentVideoFilterPreset.hue + currentManualVideoAdjustments.hue).coerceIn(-100, 100)
            val totalSharpen = (currentVideoFilterPreset.sharpness + currentManualVideoAdjustments.sharpness).coerceIn(0, 100)
            val totalDeband = currentVideoFilterPreset.deband || currentManualVideoAdjustments.deband

            // 1. Direct Hardware/GPU Video Properties (no reload, no seek). Set on a background thread: mpv answers only when its
            // core thread is free, so setting them from the touch / UI thread could make the screen wait.
            playerScope.launch(Dispatchers.Default) {
                withMpvLock(Unit) { v ->
                    try {
                        v.mpv.setPropertyInt("brightness", totalBrightness)
                        v.mpv.setPropertyInt("contrast", totalContrast)
                        v.mpv.setPropertyInt("saturation", totalSaturation)
                        v.mpv.setPropertyInt("gamma", totalGamma)
                        v.mpv.setPropertyInt("hue", totalHue)
                        v.mpv.setPropertyBoolean("deband", totalDeband)
                        // Sharpen scale in MPV (0.0 to 5.0)
                        v.mpv.setPropertyDouble("sharpen", totalSharpen.toDouble() / 20.0)
                    } catch (t: Throwable) {
                        t.printStackTrace()
                    }
                }
            }

            // 2. Temperature & Tint Video Filter (colorbalance vf)
            val totalTemperature = (currentVideoFilterPreset.temperature + currentManualVideoAdjustments.temperature).coerceIn(-100, 100)
            val totalTint = (currentVideoFilterPreset.tint + currentManualVideoAdjustments.tint).coerceIn(-100, 100)

            // All video filters are combined into ONE lavfi graph because `vf` is set as a whole:
            // setting it for flips alone would wipe the colour-balance filter and vice versa.
            val vfParts = mutableListOf<String>()
            if (!fxByShader) {
                if (videoMirrorHorizontal) vfParts.add("hflip")
                if (videoFlipVertical) vfParts.add("vflip")
            }
            if (!fxByShader && (totalTemperature != 0 || totalTint != 0)) {
                val rs = (totalTemperature * 0.003 + totalTint * 0.0015).coerceIn(-1.0, 1.0)
                val gs = (-totalTint * 0.003).coerceIn(-1.0, 1.0)
                val bs = (-totalTemperature * 0.003 + totalTint * 0.0015).coerceIn(-1.0, 1.0)
                val rsStr = String.format(java.util.Locale.US, "%.3f", rs)
                val gsStr = String.format(java.util.Locale.US, "%.3f", gs)
                val bsStr = String.format(java.util.Locale.US, "%.3f", bs)
                vfParts.add("colorbalance=rs=$rsStr:gs=$gsStr:bs=$bsStr:rm=$rsStr:gm=$gsStr:bm=$bsStr:rh=$rsStr:gh=$gsStr:bh=$bsStr")
            }
            val vfFilterString = if (vfParts.isEmpty()) "" else "lavfi=[${vfParts.joinToString(",")}]"

            if (vfFilterString == lastAppliedVfVideoFilter) {
                return
            }

            fun applyVf() {
                try {
                    val enablingFilters = vfFilterString.isNotEmpty()
                    lastAppliedVfVideoFilter = vfFilterString
                    // Switch to a filter-capable decoder path BEFORE installing the filter chain,
                    // and back to the user's chosen mode only AFTER the chain has been cleared.
                    if (enablingFilters) syncHwdecWithVideoFilters(view)
                    view.mpv.setPropertyString("vf", vfFilterString)
                    if (!enablingFilters) syncHwdecWithVideoFilters(view)
                } catch (t: Throwable) {
                    t.printStackTrace()
                }
            }

            // Flip / mirror / colour balance rebuild mpv's video filter chain (and maybe the decoder): done like a track
            // switch, so there is no cut in the sound and no jump of the picture. See runSeamlessChange.
            if (immediate) {
                videoAdjustmentDebounceJob?.cancel()
                videoAdjustmentDebounceJob = null
                runSeamlessChange("vf") { applyVf() }
            } else {
                videoAdjustmentDebounceJob?.cancel()
                val scope = controllerScope ?: kotlinx.coroutines.GlobalScope
                videoAdjustmentDebounceJob = scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    kotlinx.coroutines.delay(120)
                    runSeamlessChange("vf") { applyVf() }
                }
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    private fun syncHwdecWithVideoFilters(view: VideoPlayerMpvView) {
        val target = resolveHwdecValue()
        // Only touch the property when it really differs: every hwdec change re-initialises the decoder.
        if (view.mpv.getPropertyString("hwdec") != target) {
            view.mpv.setPropertyString("hwdec", target)
        }
    }

    fun setVolume(volume: Int) {
        try {
            val clamped = volume.coerceIn(0, 200)
            val wasBoosted = currentVolumeLevel > 100
            val isBoosted = clamped > 100
            currentVolumeLevel = clamped
            playerScope.launch(Dispatchers.Default) {
                try {
                    // While a track switch holds the volume down, its own ramp brings it to the new level.
                    withMpvLock(Unit) { v ->
                        if ((v.mpv.getPropertyDouble("volume-max") ?: 0.0) != 200.0) v.mpv.setPropertyString("volume-max", "200")
                        if (!audioSwitchVolumeLowered) v.mpv.setPropertyInt("volume", clamped)
                    }
                    if (wasBoosted != isBoosted) {
                        updateAudioFilters(immediate = true)
                    }
                } catch (_: Throwable) {}
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun setPlaybackSpeed(speed: Double) {
        try {
            val clamped = speed.coerceIn(0.25, 4.0)
            _playbackSpeed.value = clamped
            playerScope.launch(Dispatchers.Default) {
                try {
                    withMpvLock(Unit) { v -> v.mpv.setPropertyDouble("speed", clamped) }
                } catch (_: Throwable) {}
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    private var currentAudioPitchCorrection: Boolean = true

    fun setAudioPitchCorrection(enabled: Boolean) {
        try {
            currentAudioPitchCorrection = enabled
            playerScope.launch(Dispatchers.Default) {
                try {
                    val v = mpvView?.mpv
                    val wanted = if (enabled) "yes" else "no"
                    // One write, and only when it changes: each write re-creates the scaletempo filter (audio gap).
                    if (v != null && v.getPropertyString("audio-pitch-correction") != wanted) {
                        v.setPropertyString("audio-pitch-correction", wanted)
                    }
                } catch (_: Throwable) {}
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    /** Applies channel mode, normalization and DRC in ONE filter-chain rebuild (three separate calls could rebuild it up to three times). */
    fun setAudioProcessing(mode: AudioChannelMode, normalization: Boolean, drc: Boolean, nightMode: Boolean = false) {
        try {
            currentAudioChannelMode = mode
            currentVolumeNormalization = normalization
            currentDynamicRangeCompression = drc
            currentNightMode = nightMode
            updateAudioFilters(immediate = true)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun setNightMode(enabled: Boolean) {
        try {
            currentNightMode = enabled
            updateAudioFilters(immediate = true)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun setAudioChannelMode(mode: AudioChannelMode) {
        try {
            currentAudioChannelMode = mode
            updateAudioFilters(immediate = true)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun setVolumeNormalization(enabled: Boolean) {
        try {
            currentVolumeNormalization = enabled
            updateAudioFilters(immediate = true)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun setDynamicRangeCompression(enabled: Boolean) {
        try {
            currentDynamicRangeCompression = enabled
            updateAudioFilters(immediate = true)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun extractRealTracksFromFile(filePath: String) {
        try {
            val extractor = android.media.MediaExtractor()
            if (filePath.startsWith("fd://")) {
                val fdInt = filePath.removePrefix("fd://").toIntOrNull()
                if (fdInt != null) {
                    val pfd = ParcelFileDescriptor.fromFd(fdInt)
                    extractor.setDataSource(pfd.fileDescriptor)
                } else {
                    return
                }
            } else {
                extractor.setDataSource(filePath)
            }
            val audioList = mutableListOf<PlayerMediaTrack>()
            val subList = mutableListOf<PlayerMediaTrack>()
            var audioIndex = 1
            var subIndex = 1

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: ""
                val lang = if (format.containsKey(android.media.MediaFormat.KEY_LANGUAGE)) {
                    format.getString(android.media.MediaFormat.KEY_LANGUAGE) ?: ""
                } else ""

                if (mime.startsWith("audio/")) {
                    val channels = if (format.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT) else 2
                    val codecName = mime.removePrefix("audio/").uppercase()
                    val langStr = if (lang.isNotBlank()) Locale(lang).displayLanguage else ""
                    val title = buildString {
                        append("Audio $audioIndex")
                        if (langStr.isNotBlank()) append(" • $langStr")
                        append(" [$codecName ${channels}ch]")
                    }
                    audioList.add(
                        PlayerMediaTrack(
                            id = audioIndex,
                            type = "audio",
                            title = title,
                            language = lang,
                            codec = codecName,
                            isSelected = (audioIndex == 1)
                        )
                    )
                    audioIndex++
                } else if (mime.startsWith("text/") || mime.contains("sub") || mime.contains("ass") || mime.contains("vtt")) {
                    val codecName = mime.substringAfter("/").uppercase()
                    val langStr = if (lang.isNotBlank()) Locale(lang).displayLanguage else ""
                    val title = buildString {
                        append("Subtitle $subIndex")
                        if (langStr.isNotBlank()) append(" • $langStr")
                        append(" [$codecName]")
                    }
                    subList.add(
                        PlayerMediaTrack(
                            id = subIndex,
                            type = "sub",
                            title = title,
                            language = lang,
                            codec = codecName,
                            isSelected = false
                        )
                    )
                    subIndex++
                }
            }
            extractor.release()

            // Also check for external subtitle files in same folder
            try {
                val videoFile = File(filePath)
                val parentDir = videoFile.parentFile
                if (parentDir != null && parentDir.exists()) {
                    val baseName = videoFile.nameWithoutExtension.lowercase()
                    val subExtensions = listOf(".srt", ".ass", ".ssa", ".vtt", ".ttml", ".xml", ".dfxp", ".smi", ".mpl2", ".sub", ".idx", ".sup", ".stl")
                    parentDir.listFiles()?.forEach { file ->
                        if (file.isFile && subExtensions.any { file.name.lowercase().endsWith(it) }) {
                            val ext = file.extension.uppercase()
                            subList.add(
                                PlayerMediaTrack(
                                    id = 100 + subList.size,
                                    type = "sub",
                                    title = file.name,
                                    language = "",
                                    codec = ext,
                                    isSelected = false,
                                    isExternal = true,
                                    originalFilename = file.name
                                )
                            )
                        }
                    }
                }
            } catch (_: Throwable) {}

            if (audioList.isNotEmpty()) _audioTracks.value = audioList
            if (subList.isNotEmpty()) _subtitleTracks.value = subList
        } catch (_: Throwable) {}
    }

    private var isSubtitleExplicitlyDisabled: Boolean = false
    /** The user switched the PRIMARY subtitle off (the secondary may still be on): nothing may silently put it back. */
    @Volatile private var primarySubtitleDeselected: Boolean = false
    private val primarySubtitleOff: Boolean get() = isSubtitleExplicitlyDisabled || primarySubtitleDeselected

    fun refreshTracksAndChapters() {
        // Whole track/chapter scan runs inside the native lock: release() destroys the mpv handle under the same
        // lock, so this loop of mpv_get_property calls can never run on a freed handle (SIGSEGV in libmpv.so).
        withMpvLock(Unit) { refreshTracksAndChaptersLocked(it) }
    }

    private fun refreshTracksAndChaptersLocked(view: VideoPlayerMpvView) {
        // mpv can drop per-file delays while a file (re)loads; the user's dialled-in values win.
        try {
            val liveAudio = view.mpv.getPropertyDouble("audio-delay")
            if (liveAudio != null && kotlin.math.abs(liveAudio * 1000.0 - currentAudioDelayMs) > 1.0) {
                view.mpv.setPropertyDouble("audio-delay", currentAudioDelayMs / 1000.0)
            }
            val liveSub = view.mpv.getPropertyDouble("sub-delay")
            if (liveSub != null && kotlin.math.abs(liveSub * 1000.0 - currentSubtitleDelayMs) > 1.0) {
                view.mpv.setPropertyDouble("sub-delay", currentSubtitleDelayMs / 1000.0)
            }
        } catch (_: Throwable) {}
        try {
            // a subtitle mpv itself switched on (added with the stream) is the active one: the track list must show it as selected
            if (onlineStreamMode && builtInSubtitleNames.isNotEmpty() && !isSubtitleExplicitlyDisabled && lastActiveSubtitleTrackId <= 0 && System.currentTimeMillis() >= subtitleReloadUntilMs) {
                val liveSid = try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }
                if (liveSid != null && liveSid > 0) lastActiveSubtitleTrackId = liveSid
            }
            val count = view.mpv.getPropertyInt("track-list/count") ?: 0
            if (count > 0) {
                val audioList = mutableListOf<PlayerMediaTrack>()
                val subList = mutableListOf<PlayerMediaTrack>()
                for (i in 0 until count) {
                    val type = view.mpv.getPropertyString("track-list/$i/type") ?: ""
                    val id = view.mpv.getPropertyInt("track-list/$i/id") ?: (i + 1)
                    val rawTitle = view.mpv.getPropertyString("track-list/$i/title") ?: ""
                    val lang = view.mpv.getPropertyString("track-list/$i/lang") ?: ""
                    val codec = view.mpv.getPropertyString("track-list/$i/codec") ?: ""
                    val selected = view.mpv.getPropertyBoolean("track-list/$i/selected") ?: false
                    val isDefault = view.mpv.getPropertyBoolean("track-list/$i/default") ?: false
                    val isForced = view.mpv.getPropertyBoolean("track-list/$i/forced") ?: false
                    val isHearingImpaired = view.mpv.getPropertyBoolean("track-list/$i/hearing-impaired") ?: false
                    val isVisualImpaired = view.mpv.getPropertyBoolean("track-list/$i/visual-impaired") ?: false
                    val isAudioCommentary = (view.mpv.getPropertyBoolean("track-list/$i/audio-commentary") ?: false) ||
                        rawTitle.contains(Regex("(?i)commentary|commentator|director.?s?\\s+commentary|audio description"))
                    val isExternal = view.mpv.getPropertyBoolean("track-list/$i/external") ?: false
                    val extFilename = view.mpv.getPropertyString("track-list/$i/external-filename")
                        ?: view.mpv.getPropertyString("track-list/$i/filename") ?: ""
                    if (type == "sub") {
                        view.mpv.getPropertyInt("track-list/$i/ff-index")?.let { ffIndex ->
                            if (ffIndex >= 0) subtitleTrackExtractorIndices[id] = ffIndex
                        }
                    }

                    if (type == "sub" && extFilename.isNotBlank()) {
                        val candidate = if (extFilename.startsWith("file://")) Uri.parse(extFilename).path else extFilename
                        if (!candidate.isNullOrBlank() && File(candidate).exists()) {
                            subtitleTrackSourcePaths[id] = candidate
                        }
                    }

                    val isExternalTrack = isExternal || (extFilename.isNotBlank() && (
                        externalSubtitlesMap.containsKey(extFilename) ||
                        externalSubtitlesMap.keys.any { extFilename.contains(File(it).nameWithoutExtension) } ||
                        loadedExternalSubtitles.contains(extFilename)
                    ))

                    val isExternalAudioTrack = isExternal || (extFilename.isNotBlank() && (
                        externalAudiosMap.containsKey(extFilename) ||
                        externalAudiosMap.keys.any { extFilename.contains(File(it).nameWithoutExtension) } ||
                        loadedExternalAudios.contains(extFilename)
                    ))

                    val matchedOriginalName = if (isExternalTrack && type == "sub") {
                        externalSubtitlesMap[extFilename]
                            ?: externalSubtitlesMap.entries.firstOrNull { extFilename.contains(File(it.key).nameWithoutExtension) }?.value
                            ?: if (extFilename.isNotBlank()) File(extFilename).name else rawTitle.ifBlank { "Uploaded Subtitle" }
                    } else ""

                    val matchedOriginalAudioName = if (isExternalAudioTrack && type == "audio") {
                        externalAudiosMap[extFilename]
                            ?: externalAudiosMap.entries.firstOrNull { extFilename.contains(it.key) || it.key.contains(extFilename) }?.value
                            ?: externalAudiosMap.entries.firstOrNull { extFilename.contains(File(it.key).nameWithoutExtension) }?.value
                            ?: if (extFilename.isNotBlank() && !extFilename.startsWith("http")) File(extFilename).name else rawTitle.ifBlank { "Online Audio" }
                    } else ""

                    val matchedAudioLang = if (isExternalAudioTrack && type == "audio") {
                        externalAudiosLangMap[extFilename]
                            ?: externalAudiosLangMap.entries.firstOrNull { extFilename.contains(it.key) || it.key.contains(extFilename) }?.value
                            ?: lang
                    } else lang

                    val cleanedTitle = rawTitle.trim().replace(Regex("^#\\s*\\d*\\s*[:\\-.]?\\s*"), "")
                    val finalTitle = if (isExternalTrack && type == "sub") {
                        matchedOriginalName
                    } else if (isExternalAudioTrack && type == "audio") {
                        matchedOriginalAudioName
                    } else {
                        when {
                            cleanedTitle.isNotBlank() && !cleanedTitle.matches(Regex("(?i)^[A-Z]?\\d+(sec|s)?$")) -> cleanedTitle
                            lang.isNotBlank() -> Locale(lang).displayLanguage.ifBlank { lang.uppercase() }
                            type == "sub" -> "Subtitle $id"
                            else -> "Audio Track $id"
                        }
                    }

                    val logicalActiveSubtitleId = if (lastActiveSubtitleTrackId > 0) {
                        resolveAdvancedAssOriginalId(lastActiveSubtitleTrackId)
                    } else {
                        0
                    }
                    val isTrackSelected = if (type == "sub") {
                        !isSubtitleExplicitlyDisabled && logicalActiveSubtitleId > 0 && id == logicalActiveSubtitleId
                    } else {
                        selected
                    }

                    // For external subtitles MPV may report the codec of Viaura's playback
                    // representation (for example ASS after converting an uploaded SRT). The UI
                    // and subtitle state should expose the ORIGINAL uploaded format instead.
                    val exposedCodec = if (type == "sub" && isExternalTrack && matchedOriginalName.isNotBlank()) {
                        val originalExt = matchedOriginalName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                            .ifBlank { extFilename.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT) }
                        if (originalExt in setOf("srt", "ass", "ssa", "vtt", "ttml", "dfxp", "smi", "sub", "lrc", "txt", "sbv", "mpl2", "stl", "sup")) originalExt else codec
                    } else codec

                    val track = PlayerMediaTrack(
                        id = id,
                        type = type,
                        title = finalTitle,
                        language = if (type == "audio") matchedAudioLang else lang,
                        codec = exposedCodec,
                        isSelected = isTrackSelected,
                        isExternal = if (type == "sub") (isExternalTrack && !isBuiltInSubtitleName(matchedOriginalName)) else if (type == "audio") (isExternalAudioTrack && !onlineStreamMode) else isExternal,
                        originalFilename = if (type == "sub" && isExternalTrack) matchedOriginalName else if (type == "audio" && isExternalAudioTrack) matchedOriginalAudioName else "",
                        isSecondarySelected = (type == "sub" && _secondarySubtitleTrackId.value > 0 && id == _secondarySubtitleTrackId.value),
                        isDefault = isDefault,
                        isForced = isForced,
                        isHearingImpaired = isHearingImpaired,
                        isVisualImpaired = isVisualImpaired,
                        isAudioCommentary = isAudioCommentary
                    )
                    if (type == "audio") audioList.add(track)
                    else if (type == "sub") subList.add(track)
                    else if (type.equals("attachment", ignoreCase = true) || rawTitle.endsWith(".ttf", ignoreCase = true) || rawTitle.endsWith(".otf", ignoreCase = true)) {
                        if (rawTitle.isNotBlank()) SubtitleFontManager.registerVideoEmbeddedFont(rawTitle)
                    }
                }
                if (_audioTracks.value != audioList) _audioTracks.value = audioList
                if (subList.isNotEmpty()) {
                    // Advanced ASS/SSA uses a generated external track as the rendering
                    // implementation of the original logical subtitle. MPV necessarily exposes
                    // both tracks, but the generated one must never become a second user-visible
                    // subtitle entry. Keep the original track as the stable logical identity and
                    // map playback to the derived track internally.
                    val advancedDerivedIds = (
                        advancedAssBindings.values.mapNotNull { it.derivedTrackId.takeIf { id -> id > 0 } } +
                            rawBindings.values.mapNotNull { it.derivedTrackId.takeIf { id -> id > 0 } }
                        ).toSet()

                    // Retain all genuine tracks exposed by MPV preserving unique track ID
                    // identity, except for our private Advanced ASS/SSA rendering copies.
                    val preservedSubList = subList
                        .distinctBy { it.id }
                        .filterNot { it.id in advancedDerivedIds }

                    _subtitleTracks.value = preservedSubList
                    if ((advancedAssEnabled || rawEditorEnabled) && !advancedAssSyncing) scheduleAdvancedAssSync()
                    val currentSid = view.mpv.getPropertyString("sid")
                    val isNoneSelected = preservedSubList.none { it.isSelected } || currentSid == null || currentSid == "no" || currentSid == "0"
                    // Remember which track the user has selected in THIS video (id may change later).
                    preservedSubList.firstOrNull { it.isSelected }?.let { userSubtitleIdentity = subtitleIdentity(it) }
                    val reloading = System.currentTimeMillis() < subtitleReloadUntilMs
                    val ownSelection = if (isNoneSelected && !primarySubtitleOff) findUserSelectedSubtitle(preservedSubList) else null
                    if (isNoneSelected && reloading && lastActiveSubtitleTrackId > 0) {
                        // Mid sub-reload: do nothing, the next refresh sees the re-added track.
                    } else if (ownSelection != null && ownSelection.id > 0) {
                        // The user's own subtitle lost its selection (reload / id change): put it
                        // back instead of guessing another track, and keep Override as it is.
                        try {
                            lastActiveSubtitleTrackId = ownSelection.id
                            view.mpv.setPropertyInt("sid", resolveAdvancedAssPlaybackId(ownSelection.id))
                            view.mpv.setPropertyBoolean("sub-visibility", true)
                            val secId = _secondarySubtitleTrackId.value
                            _subtitleTracks.value = preservedSubList.map {
                                it.copy(
                                    isSelected = (it.id == ownSelection.id),
                                    isSecondarySelected = (secId > 0 && it.id == secId)
                                )
                            }
                        } catch (_: Throwable) {}
                    } else if (isNoneSelected && !primarySubtitleOff && !holdSubtitleAutoSelect && lastActiveSubtitleTrackId <= 0) {
                        val matched = SubtitleSessionMemory.findMatchingTrackForNextEpisode(preservedSubList)
                        if (matched != null && matched.id > 0) {
                            val chosenSubId = matched.id
                            try {
                                view.mpv.setPropertyInt("sid", chosenSubId)
                                view.mpv.setPropertyBoolean("sub-visibility", true)
                                view.mpv.setPropertyString("sub-ass", "yes")
                                lastActiveSubtitleTrackId = chosenSubId
                                val secId = _secondarySubtitleTrackId.value
                                // Update the selection first so Override ASS/SSA (and the saved
                                // Typography/Colors) get recomputed for THIS episode's track
                                // format, instead of carrying over whatever the previous episode
                                // last applied - this is the "next video mein bhi apply ho" case.
                                _subtitleTracks.value = preservedSubList.map {
                                    it.copy(
                                        isSelected = (it.id == chosenSubId),
                                        isSecondarySelected = (secId > 0 && it.id == secId)
                                    )
                                }
                                // This track was never explicitly picked by the user FOR THIS
                                // VIDEO - it's only a best-effort guess matched against whatever
                                // the previous episode had selected. "Override ASS/SSA Styles"
                                // must NOT silently carry over ON to a subtitle the user hasn't
                                // reviewed yet: force it back OFF (original embedded styling)
                                // here, and tell the UI so the style panel switch and the
                                // persisted setting follow. The user re-enables it explicitly, per
                                // episode, from the style panel when they actually want it.
                                if (subtitleOverrideAssSsaUserPref) {
                                    subtitleOverrideAssSsaUserPref = false
                                    _overrideAssSsaAutoResetEvent.value = _overrideAssSsaAutoResetEvent.value + 1
                                }
                                reapplyAppearanceForTrack(view, chosenSubId)
                                // Without this, mpv keeps rendering whatever it already had
                                // buffered for the subtitle stream at the time "sid" was set here
                                // (often nothing yet, since this fires the instant tracks are
                                // discovered) and never restarts decoding for [chosenSubId] on its
                                // own - the track shows as selected in the UI but no text appears
                                // until the user manually deselects and reselects it (which works
                                // only because that manual path already issues this same reload).
                                try {
                                    markSubtitleReload(); view.mpv.command("sub-reload")
                                } catch (_: Throwable) {}
                            } catch (_: Throwable) {}
                        }
                    }
                } else if (System.currentTimeMillis() >= subtitleReloadUntilMs && _subtitleTracks.value.isNotEmpty()) {
                    // MPV reports a zero/empty subtitle list briefly while opening a new source. Clear stale
                    // tracks only after the protected sub-reload window, so the UI never shows the previous file's tracks.
                    _subtitleTracks.value = emptyList()
                }
            } else {
                _audioTracks.value = emptyList()
                if (System.currentTimeMillis() >= subtitleReloadUntilMs) _subtitleTracks.value = emptyList()
            }

            val chapCount = view.mpv.getPropertyInt("chapter-list/count") ?: 0
            if (chapCount > 0) {
                val list = mutableListOf<PlayerVideoChapter>()
                for (i in 0 until chapCount) {
                    val rawTitle = view.mpv.getPropertyString("chapter-list/$i/title") ?: ""
                    var cleanTitle = rawTitle.trim().replace(Regex("^#\\s*\\d*\\s*[:\\-.]?\\s*"), "")
                    if (cleanTitle.matches(Regex("(?i)^[A-Z]?\\d+(sec|s)?$")) || cleanTitle.matches(Regex("(?i)^ch(apter)?_?\\d+$")) || cleanTitle.isBlank()) {
                        cleanTitle = "Chapter ${i + 1}"
                    }
                    val timeSec = view.mpv.getPropertyDouble("chapter-list/$i/time") ?: 0.0
                    val ms = (timeSec * 1000.0).toLong()
                    list.add(
                        PlayerVideoChapter(
                            index = i,
                            title = cleanTitle,
                            timeMs = ms,
                            formattedTime = formatPlaybackTime(ms)
                        )
                    )
                }
                _chapters.value = list
                return
            } else {
                _chapters.value = externalChapters ?: emptyList()
            }
        } catch (_: Throwable) {
            _chapters.value = externalChapters ?: emptyList()
        }
    }

    fun applySubtitleSettings(
        autoLoadExternal: Boolean,
        overrideAssSsa: Boolean,
        scaleWithWindow: Boolean,
        fontDirectory: String? = null,
        fontFamily: String? = null
    ) {
        subtitleAutoLoadExternal = autoLoadExternal
        // Always keep the raw toggle current, independent of which track/format is active right
        // now - see [subtitleOverrideAssSsaUserPref].
        subtitleOverrideAssSsaUserPref = overrideAssSsa
        try {
            mpvView?.mpv?.setPropertyString("sub-auto", if (autoLoadExternal) "exact" else "no")
        } catch (_: Throwable) {}

        // If a full appearance (colours / font / borders / bold / italic ...) has already been
        // pushed at least once this session, REPLAY it through applySubtitleAppearance() below
        // instead of poking a handful of raw mpv properties here directly.
        //
        // This function used to always stamp sub-ass-force-style="" on every call, which
        // silently erased the FontName/Bold/Colour force-style block that
        // applySubtitleAppearance() had just built for the user's current selection. Because
        // VideoPlayerScreen reacts to two independent state sources (the live style-editor
        // state, and the persisted PlayerSettings) with two separate LaunchedEffects — one
        // calling applySubtitleAppearance(), the other calling this function — whichever of the
        // two happened to run last silently decided the real on-screen font/style, which is why
        // a freshly-picked font (or colour, or border) could appear "selected" in the UI but not
        // actually show up on the video. Routing everything through the single
        // applySubtitleAppearance() entry point keeps the two in sync no matter which one fires.
        val previous = lastAppearanceParams
        if (previous != null) {
            applySubtitleAppearance(
                bold = previous.bold,
                italic = previous.italic,
                underline = previous.underline,
                alignment = previous.alignment,
                fontSize = previous.fontSize,
                borderStyle = previous.borderStyle,
                borderSize = previous.borderSize,
                shadowOffset = previous.shadowOffset,
                shadowBlur = previous.shadowBlur,
                backgroundPadding = previous.backgroundPadding,
                textColorArgb = previous.textColorArgb,
                borderColorArgb = previous.borderColorArgb,
                backgroundColorArgb = previous.backgroundColorArgb,
                shadowColorArgb = previous.shadowColorArgb,
                overrideAssSsa = overrideAssSsa,
                scaleWithWindow = scaleWithWindow,
                scale = previous.scale,
                position = previous.position,
                blendWithVideo = previous.blendWithVideo,
                fontDirectory = fontDirectory ?: previous.fontDirectory,
                fontFamily = fontFamily ?: previous.fontFamily,
                letterSpacing = previous.letterSpacing,
                shadowOffsetX = previous.shadowOffsetX,
                shadowOffsetY = previous.shadowOffsetY
            )
            return
        }

        // No full appearance has been applied yet this session (this is the very first call,
        // made at player startup before the style editor has ever run) — fall back to a minimal
        // property set so subtitles still render sensibly before the user opens any style UI.
        // Non-ASS/SSA text subtitles (SRT/VTT/SAMI/... converted to ASS purely for mpv
        // rendering) should always honour the user's saved style, so only gate on the toggle
        // when the CURRENT track is a genuinely native ASS/SSA subtitle.
        val isNativeAssSsa = isCurrentSubtitleNativeAssSsa()
        val effectiveOverrideAss = if (isNativeAssSsa) (overrideAssSsa && !advancedAssGoverning) else true
        subtitleOverrideAssSsa = effectiveOverrideAss
        subtitleScaleWithWindow = scaleWithWindow
        subtitleFontDirectory = fontDirectory?.takeIf { it.isNotBlank() }
        subtitleFontFamily = fontFamily?.takeIf { it.isNotBlank() }
        try {
            val view = mpvView ?: return
            view.mpv.setPropertyString("sub-ass-override", if (effectiveOverrideAss) "force" else "no")
            view.mpv.setPropertyBoolean("sub-ass-scale-with-window", false)
            view.mpv.setPropertyBoolean("sub-ass-force-margins", false)
            view.mpv.setPropertyString("sub-scale-with-window", "yes")
            view.mpv.setPropertyDouble("sub-scale", if (effectiveOverrideAss) subtitleScale else 1.0)
            view.mpv.setPropertyDouble("sub-pos", if (effectiveOverrideAss) subtitlePosition else 100.0)
            if (subtitleFontDirectory != null && subtitleFontDirectory != lastAppliedFontDirectory) {
                lastAppliedFontDirectory = subtitleFontDirectory
                view.mpv.setPropertyString("sub-fonts-dir", subtitleFontDirectory!!)
            }
            view.mpv.setPropertyString(
                "sub-font",
                subtitleFontFamily?.takeIf { it.isNotBlank() } ?: SubtitleFontManager.BUNDLED_FALLBACK_FONT_FAMILY
            )
        } catch (_: Throwable) {}
        onSelectedSubtitleFontChanged(subtitleFontFamily)
        nudgeRedrawIfPaused()
    }

    /**
     * Whether the CURRENTLY SELECTED subtitle track is a genuinely native ASS/SSA subtitle,
     * as opposed to another text format (SRT/VTT/SAMI/MicroDVD/...) that UniversalSubtitleEngine
     * converted to an .ass file purely so libass can render it. For external tracks the original
     * file extension (always known, even after conversion) is authoritative; for embedded tracks
     * we fall back to the container-reported codec.
     */
    private fun isCurrentSubtitleNativeAssSsa(): Boolean {
        val track = _subtitleTracks.value.firstOrNull { it.isSelected } ?: return false
        val ext = track.originalFilename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isNotBlank()) return ext == "ass" || ext == "ssa"
        val codec = track.codec.lowercase(Locale.ROOT)
        return codec == "ass" || codec == "ssa"
    }

    /** Same check as [isCurrentSubtitleNativeAssSsa], but for an arbitrary track id looked up by
     *  id rather than by its (possibly stale) `isSelected` flag. Used right when the user picks a
     *  NEW subtitle track, before [_subtitleTracks] has necessarily been re-flagged. */
    private fun isTrackNativeAssSsa(trackId: Int): Boolean {
        val track = _subtitleTracks.value.firstOrNull { it.id == trackId } ?: return false
        val ext = track.originalFilename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isNotBlank()) return ext == "ass" || ext == "ssa"
        val codec = track.codec.lowercase(Locale.ROOT)
        return codec == "ass" || codec == "ssa"
    }

    /**
     * The correct "Override ASS/SSA" value for [trackId], derived fresh from the user's raw
     * toggle ([subtitleOverrideAssSsaUserPref]) every time - never from whatever the previously
     * selected track happened to leave behind in [subtitleOverrideAssSsa]. Non-ASS/SSA formats
     * (SRT/VTT/SAMI/...) always honour the user's saved style, exactly like
     * [applySubtitleAppearance] and [applySubtitleSettings] already do for the active track.
     */
    private fun effectiveOverrideForTrack(trackId: Int): Boolean {
        return if (isTrackNativeAssSsa(trackId)) (subtitleOverrideAssSsaUserPref && !advancedAssGoverning) else true
    }

    /**
     * mpv/libass only repaints the on-screen subtitle overlay when a new frame is decoded.
     * While the video is PAUSED, changing subtitle style properties (Override ASS/SSA, colours,
     * font, etc.) therefore updates internal state correctly but never becomes visible until the
     * user presses play - or, worse, briefly disappears because the previous force-style was
     * just cleared. A zero-offset, exact relative seek is the standard mpv trick to force a
     * redraw of the CURRENT frame (position and audio are completely unaffected) so the change
     * shows up immediately, exactly like it already does while playing.
     */
    private fun nudgeRedrawIfPaused() {
        try {
            if (!_isPlaying.value) {
                mpvView?.mpv?.command("seek", "0", "relative+exact")
            }
        } catch (_: Throwable) {}
    }

    /**
     * Re-applies the last known Typography/Colors/Miscellaneous appearance so it is correct for
     * [trackId]'s format (native ASS/SSA vs. every other format), instead of reusing whatever
     * [subtitleOverrideAssSsa] was left holding by the PREVIOUSLY selected track - which is what
     * used to make "Override ASS/SSA Styles" (and the saved Typography/Colors values) look like
     * they needed a manual re-toggle after switching tracks or opening a different video. Falls
     * back to patching just the override flag/force-style when no appearance has been pushed yet
     * this session (the very first subtitle selection, before the style editor's LaunchedEffect
     * has had a chance to run). Must be called AFTER [_subtitleTracks] already reflects [trackId]
     * as selected, since [applySubtitleAppearance] itself keys off that.
     */
    private fun reapplyAppearanceForTrack(view: VideoPlayerMpvView, trackId: Int) {
        val p = lastAppearanceParams
        if (p != null) {
            applySubtitleAppearance(
                bold = p.bold, italic = p.italic, underline = p.underline, alignment = p.alignment,
                fontSize = p.fontSize, borderStyle = p.borderStyle, borderSize = p.borderSize,
                shadowOffset = p.shadowOffset, shadowBlur = p.shadowBlur, backgroundPadding = p.backgroundPadding, textColorArgb = p.textColorArgb, borderColorArgb = p.borderColorArgb,
                backgroundColorArgb = p.backgroundColorArgb, shadowColorArgb = p.shadowColorArgb,
                overrideAssSsa = p.overrideAssSsa, scaleWithWindow = p.scaleWithWindow, scale = p.scale,
                position = p.position, blendWithVideo = p.blendWithVideo, fontDirectory = p.fontDirectory,
                fontFamily = p.fontFamily, letterSpacing = p.letterSpacing, shadowOffsetX = p.shadowOffsetX,
                shadowOffsetY = p.shadowOffsetY
            )
        } else {
            subtitleOverrideAssSsa = effectiveOverrideForTrack(trackId)
            try {
                view.mpv.setPropertyString("sub-ass-override", if (subtitleOverrideAssSsa) "force" else "no")
                if (!subtitleOverrideAssSsa) {
                    view.mpv.setPropertyString("sub-ass-force-style", "")
                }
            } catch (_: Throwable) {}
        }
    }

    /** Full snapshot of the last applySubtitleAppearance() call, so other entry points
     *  (applySubtitleSettings) can replay it instead of reconstructing/erasing it themselves. */
    private data class AppearanceParams(
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val alignment: String,
        val fontSize: Float,
        val borderStyle: String,
        val borderSize: Float,
        val shadowOffset: Float,
        val shadowBlur: Float,
        val backgroundPadding: Float,
        val textColorArgb: Int,
        val borderColorArgb: Int,
        val backgroundColorArgb: Int,
        val shadowColorArgb: Int,
        val overrideAssSsa: Boolean,
        val scaleWithWindow: Boolean,
        val scale: Float,
        val position: Float,
        val blendWithVideo: Boolean,
        val fontDirectory: String?,
        val fontFamily: String?,
        val letterSpacing: Float,
        val shadowOffsetX: Float,
        val shadowOffsetY: Float
    )

    private var lastAppearanceParams: AppearanceParams? = null

    // Tracks the last effective native ASS/SSA override mode so a real toggle transition can
    // force libass to reload the script. Without this, mpv can keep the previously rendered
    // override state visible even after sub-ass-override has been changed back to "no".
    private var lastAppliedNativeAssOverride: Boolean? = null

    fun setSubtitleScale(scale: Double) {
        subtitleScale = scale.coerceIn(0.5, 3.0)
        try { mpvView?.mpv?.setPropertyDouble("sub-scale", subtitleScale) } catch (_: Throwable) {}
    }

    fun setSubtitlePosition(position: Double) {
        subtitlePosition = position.coerceIn(0.0, 150.0)
        try { mpvView?.mpv?.setPropertyDouble("sub-pos", subtitlePosition) } catch (_: Throwable) {}
    }

    private fun mpvColorFromArgb(argb: Int): String {
        val a = ((argb ushr 24) and 0xFF) / 255f
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return "${r.coerceIn(0f, 1f)}/${g.coerceIn(0f, 1f)}/${b.coerceIn(0f, 1f)}/${a.coerceIn(0f, 1f)}"
    }

    /**
     * Applies the live subtitle editor settings directly to mpv/libass with
     * instantaneous real-time updates and zero flickering or reload delays.
     */
    fun applySubtitleAppearance(
        bold: Boolean,
        italic: Boolean,
        underline: Boolean = false,
        alignment: String,
        fontSize: Float,
        borderStyle: String,
        borderSize: Float,
        shadowOffset: Float,
        shadowBlur: Float = 0f,
        backgroundPadding: Float = 0f,
        textColorArgb: Int,
        borderColorArgb: Int,
        backgroundColorArgb: Int,
        shadowColorArgb: Int,
        overrideAssSsa: Boolean,
        scaleWithWindow: Boolean,
        scale: Float,
        position: Float,
        blendWithVideo: Boolean,
        fontDirectory: String? = null,
        fontFamily: String? = null,
        letterSpacing: Float = 0f,
        shadowOffsetX: Float = 2f,
        shadowOffsetY: Float = 2f
    ) {
        // Non-ASS/SSA text subtitles (SRT/VTT/SAMI/MicroDVD/... converted to ASS purely so
        // libass can render them) must always honour the user's saved style — the override
        // toggle only makes sense for a genuinely native ASS/SSA track that already carries its
        // own embedded styling to override. Gating ALL formats on the same toggle used to mean
        // a plain SRT file wouldn't pick up colour/size/font changes until the user separately
        // switched on "Override ASS/SSA Styles", which is not what that toggle is supposed to
        // control for non-ASS subtitles.
        // Always keep the raw toggle current, independent of which track/format is active right
        // now - see [subtitleOverrideAssSsaUserPref].
        subtitleOverrideAssSsaUserPref = overrideAssSsa
        val isNativeAssSsa = isCurrentSubtitleNativeAssSsa()
        val effectiveOverrideAss = if (isNativeAssSsa) (overrideAssSsa && !advancedAssGoverning) else true
        lastAppearanceReplay = {
            applySubtitleAppearance(
                bold, italic, underline, alignment, fontSize, borderStyle, borderSize, shadowOffset, shadowBlur, backgroundPadding,
                textColorArgb, borderColorArgb, backgroundColorArgb, shadowColorArgb, overrideAssSsa,
                scaleWithWindow, scale, position, blendWithVideo, fontDirectory, fontFamily,
                letterSpacing, shadowOffsetX, shadowOffsetY
            )
        }
        lastAppearanceParams = AppearanceParams(
            bold = bold, italic = italic, underline = underline, alignment = alignment,
            fontSize = fontSize, borderStyle = borderStyle, borderSize = borderSize,
            shadowOffset = shadowOffset, shadowBlur = shadowBlur, backgroundPadding = backgroundPadding, textColorArgb = textColorArgb, borderColorArgb = borderColorArgb,
            backgroundColorArgb = backgroundColorArgb, shadowColorArgb = shadowColorArgb,
            overrideAssSsa = overrideAssSsa, scaleWithWindow = scaleWithWindow, scale = scale,
            position = position, blendWithVideo = blendWithVideo, fontDirectory = fontDirectory,
            fontFamily = fontFamily, letterSpacing = letterSpacing, shadowOffsetX = shadowOffsetX,
            shadowOffsetY = shadowOffsetY
        )

        subtitleBold = bold
        subtitleItalic = italic
        subtitleUnderline = underline
        subtitleAlignment = alignment
        subtitleFontSize = fontSize.coerceIn(8f, 120f).toDouble()
        subtitleBorderStyle = borderStyle
        subtitleBorderSize = borderSize.coerceIn(0f, 20f).toDouble()
        subtitleShadowOffset = shadowOffset.coerceIn(0f, 20f).toDouble()
        subtitleTextColor = mpvColorFromArgb(textColorArgb)
        subtitleBorderColor = mpvColorFromArgb(borderColorArgb)
        subtitleBackgroundColor = mpvColorFromArgb(backgroundColorArgb)
        subtitleShadowColor = mpvColorFromArgb(shadowColorArgb)
        subtitleOverrideAssSsa = effectiveOverrideAss
        subtitleScaleWithWindow = scaleWithWindow
        subtitleScale = scale.coerceIn(0.5f, 3f).toDouble()
        subtitlePosition = position.coerceIn(0f, 150f).toDouble()
        subtitleBlendWithVideo = blendWithVideo
        subtitleFontDirectory = fontDirectory?.takeIf { it.isNotBlank() }
        subtitleFontFamily = fontFamily?.takeIf { it.isNotBlank() }

        val view = mpvView ?: return
        // Track switch replays this whole block; libass rebuilds its fonts/layout for every property write
        // even when the value is the same, which made the screen hitch. Only changed values are written.
        val mpvGuard = SubtitlePropGuard(view)
        try {
            // Guarantee subtitle rendering pipeline is active without toggling sid
            if (!isSubtitleExplicitlyDisabled) {
                mpvGuard.setPropertyBoolean("sub-visibility", true)
            }
            mpvGuard.setPropertyString("sub-ass", "yes")
            // This is a rendering override, never a destructive mutation of embedded ASS/SSA.
            mpvGuard.setPropertyString("sub-ass-override", if (effectiveOverrideAss) "force" else "no")
            mpvGuard.setPropertyBoolean("embeddedfonts", true)

            // Direct native MPV properties for instantaneous styling
            mpvGuard.setPropertyString("sub-bold", if (effectiveOverrideAss && bold) "yes" else "no")
            mpvGuard.setPropertyString("sub-italic", if (effectiveOverrideAss && italic) "yes" else "no")
            mpvGuard.setPropertyDouble("sub-font-size", if (effectiveOverrideAss) subtitleFontSize else 52.0)
            mpvGuard.setPropertyString("sub-align-x", if (effectiveOverrideAss) alignment.lowercase() else "center")
            mpvGuard.setPropertyString("sub-scale-with-window", if (effectiveOverrideAss) if (scaleWithWindow) "yes" else "no" else "yes")
            mpvGuard.setPropertyDouble("sub-scale", if (effectiveOverrideAss) subtitleScale else 1.0)
            mpvGuard.setPropertyDouble("sub-pos", if (effectiveOverrideAss) subtitlePosition else 100.0)
            mpvGuard.setPropertyString("sub-color", if (effectiveOverrideAss) subtitleTextColor else "1.0/1.0/1.0/1.0")
            mpvGuard.setPropertyString("sub-border-color", if (effectiveOverrideAss) subtitleBorderColor else "0.0/0.0/0.0/1.0")
            mpvGuard.setPropertyDouble(
                "sub-border-size",
                if (effectiveOverrideAss && borderStyle != "none" && borderStyle != "shadow") {
                    if (borderStyle == "opaque_box" || borderStyle == "background_box") {
                        maxOf(subtitleBorderSize, backgroundPadding.coerceIn(0f, 40f).toDouble())
                    } else subtitleBorderSize
                } else 0.0
            )
            mpvGuard.setPropertyString("sub-shadow-color", if (effectiveOverrideAss) subtitleShadowColor else "0.0/0.0/0.0/0.75")
            mpvGuard.setPropertyDouble(
                "sub-shadow-offset",
                if (effectiveOverrideAss && borderStyle != "none" && borderStyle != "outline") subtitleShadowOffset else 0.0
            )
            try {
                mpvGuard.setPropertyDouble("sub-blur", if (effectiveOverrideAss) shadowBlur.coerceIn(0f, 20f).toDouble() else 0.0)
            } catch (_: Throwable) {}
            val backColor = if (effectiveOverrideAss && (borderStyle == "opaque_box" || borderStyle == "background_box")) {
                subtitleBackgroundColor
            } else {
                subtitleShadowColor
            }
            mpvGuard.setPropertyString("sub-back-color", backColor)
            val mpvBorderStyle = when {
                !effectiveOverrideAss -> "outline-and-shadow"
                borderStyle == "opaque_box" -> "opaque-box"
                borderStyle == "background_box" -> "background-box"
                else -> "outline-and-shadow"
            }
            mpvGuard.setPropertyString("sub-border-style", mpvBorderStyle)
            mpvGuard.setPropertyString("blend-subtitles", if (effectiveOverrideAss && blendWithVideo) "yes" else "no")
            try {
                mpvGuard.setPropertyDouble("sub-spacing", if (effectiveOverrideAss) letterSpacing.toDouble() else 0.0)
            } catch (_: Throwable) {}

            if (fontDirectory != null && fontDirectory.isNotBlank() && fontDirectory != lastAppliedFontDirectory) {
                lastAppliedFontDirectory = fontDirectory
                mpvGuard.setPropertyString("sub-fonts-dir", fontDirectory)
            }
            val effectiveFontFamily = if (!fontFamily.isNullOrBlank()) fontFamily else SubtitleFontManager.BUNDLED_FALLBACK_FONT_FAMILY
            mpvGuard.setPropertyString("sub-font", effectiveFontFamily)
            onSelectedSubtitleFontChanged(fontFamily)

            // Also configure sub-ass-force-style for fine-grained style override support
            val forceStyles = mutableListOf<String>()
            forceStyles.add("Bold=${if (bold) 1 else 0}")
            forceStyles.add("Italic=${if (italic) 1 else 0}")
            forceStyles.add("Underline=${if (underline) 1 else 0}")
            if (fontSize > 0f) {
                forceStyles.add("FontSize=${fontSize.toInt()}")
            }
            forceStyles.add("FontName=$effectiveFontFamily")
            if (letterSpacing != 0f) {
                forceStyles.add("Spacing=$letterSpacing")
            }
            val assAlign = when (alignment.lowercase()) {
                "left" -> 1
                "right" -> 3
                else -> 2
            }
            forceStyles.add("Alignment=$assAlign")

            // ASS color formatter: &HAABBGGRR with inverted alpha (00=opaque, FF=transparent)
            fun toAssHex(argb: Int): String {
                val aInv = 0xFF - ((argb ushr 24) and 0xFF)
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                return String.format(java.util.Locale.US, "&H%02X%02X%02X%02X", aInv, b, g, r)
            }

            forceStyles.add("PrimaryColour=${toAssHex(textColorArgb)}")
            forceStyles.add("OutlineColour=${toAssHex(borderColorArgb)}")

            when (borderStyle) {
                "none" -> {
                    forceStyles.add("BorderStyle=1")
                    forceStyles.add("Outline=0")
                    forceStyles.add("Shadow=0")
                    forceStyles.add("BackColour=${toAssHex(shadowColorArgb)}")
                }
                "outline" -> {
                    forceStyles.add("BorderStyle=1")
                    forceStyles.add("Outline=$borderSize")
                    forceStyles.add("Shadow=0")
                    forceStyles.add("BackColour=${toAssHex(shadowColorArgb)}")
                }
                "shadow" -> {
                    forceStyles.add("BorderStyle=1")
                    forceStyles.add("Outline=0")
                    forceStyles.add("Shadow=$shadowOffset")
                    forceStyles.add("BackColour=${toAssHex(shadowColorArgb)}")
                }
                "opaque_box", "background_box" -> {
                    forceStyles.add("BorderStyle=3")
                    forceStyles.add("Outline=$borderSize")
                    forceStyles.add("Shadow=0")
                    forceStyles.add("BackColour=${toAssHex(backgroundColorArgb)}")
                }
                else -> {
                    forceStyles.add("BorderStyle=1")
                    forceStyles.add("Outline=$borderSize")
                    forceStyles.add("Shadow=$shadowOffset")
                    forceStyles.add("BackColour=${toAssHex(shadowColorArgb)}")
                }
            }
            try {
                mpvGuard.setPropertyString("sub-ass-force-style", if (effectiveOverrideAss) forceStyles.joinToString(",") else "")
                mpvGuard.setPropertyBoolean("sub-ass-scale-with-window", false)
                mpvGuard.setPropertyBoolean("sub-ass-force-margins", false)

                // Changing Override ASS/SSA is a renderer-state transition, not merely a UI
                // preference change. Clear force-style first, then reload the active native
                // ASS/SSA script so libass discards any cached overridden style and rebuilds
                // from the subtitle's own Style definitions when the toggle is OFF.
                val previousNativeOverride = lastAppliedNativeAssOverride
                if (isNativeAssSsa && previousNativeOverride != null && previousNativeOverride != effectiveOverrideAss) {
                    markSubtitleReload(); view.mpv.command("sub-reload")
                }
                lastAppliedNativeAssOverride = if (isNativeAssSsa) effectiveOverrideAss else null
            } catch (_: Throwable) {}
        } catch (_: Throwable) {}
        nudgeRedrawIfPaused()
    }

    // =============================================================================================
    // Raw subtitle text editor (works for every subtitle format: ASS/SSA, SRT, VTT, ... whether
    // uploaded, pasted, attached or embedded in the video).
    //
    // The original subtitle is never modified. The edited text is written to a cache file that is
    // added as an extra mpv subtitle track (hidden from the UI, mapped to the original track id,
    // exactly like the Advanced ASS/SSA rendering copy). Text coming from the live preview is NOT
    // persisted; only text the user APPLIED is stored (AssRawTextStore + rawRevision).
    // =============================================================================================
    private class RawBinding(
        val key: String,
        val title: String,
        val originalTrackId: Int,
        val isAss: Boolean,
        val extension: String,
        val sourceText: String
    ) {
        @Volatile var derivedTrackId: Int = 0
        @Volatile var derivedPath: String? = null
        @Volatile var derivedFiles: List<File> = emptyList()
        @Volatile var appliedSignature: String = ""
    }

    private class RawPlan(val info: AdvancedAssTrackInfo, val originalId: Int)

    @Volatile private var rawEditorEnabled = false
    @Volatile private var rawPreview: Pair<String, String>? = null
    private val rawBindings = ConcurrentHashMap<Int, RawBinding>()
    private var rawFileCounter = 0

    private val rawTextCodecs = setOf(
        "ass", "ssa", "subrip", "srt", "webvtt", "vtt", "mov_text", "text", "subviewer", "subviewer1",
        "microdvd", "sami", "jacosub", "realtext", "mpl2", "ttml", "dfxp", "lrc", "sbv", "pjs",
        "vplayer", "stl", "aqtitle"
    )

    /** Turns the raw editor pipeline on/off (the "View Raw [Script Info] & Subtitle text" toggle). */
    fun setRawSubtitleEditorEnabled(enabled: Boolean) {
        if (rawEditorEnabled == enabled) return
        rawEditorEnabled = enabled
        if (!enabled) rawPreview = null
        scheduleAdvancedAssSync()
    }

    /**
     * Shows [text] (not persisted) instead of the subtitle identified by [key]. Passing null
     * removes the preview, i.e. goes back to the saved/applied state.
     */
    fun setRawSubtitlePreview(key: String?, text: String?) {
        val next = if (key != null && text != null) key to text else null
        if (rawPreview == next) return
        rawPreview = next
        scheduleAdvancedAssSync(RAW_PREVIEW_DEBOUNCE_MS)
    }

    /** Original text of the subtitle [trackId] for the raw editor. Null when it cannot be edited. */
    suspend fun readRawSubtitleSource(context: Context, trackId: Int): RawSubtitleSource? =
        withContext(Dispatchers.IO) {
            try {
                val appContext = context.applicationContext
                val originalId = resolveAdvancedAssOriginalId(trackId)
                val info = withMpvLock<AdvancedAssTrackInfo?>(null) { view ->
                    readAdvancedAssTrackInfo(view, originalId)
                } ?: return@withContext null
                val b = resolveRawBinding(appContext, info) ?: return@withContext null
                RawSubtitleSource(b.key, b.title, b.sourceText, b.extension, b.isAss)
            } catch (_: Throwable) {
                null
            }
        }

    private suspend fun resolveRawBinding(context: Context, info: AdvancedAssTrackInfo): RawBinding? {
        rawBindings[info.id]?.let { return it }
        val listed = _subtitleTracks.value.firstOrNull { it.id == info.id }
        val title = listed?.title?.takeIf { it.isNotBlank() }
            ?: info.title.ifBlank { info.language.ifBlank { "Subtitle ${info.id}" } }
        val path = info.externalPath
        val text: String
        val key: String
        var sourceExtension = ""
        if (path != null) {
            val f = File(path)
            if (!f.isFile) return null
            if (f.name == "live_preview_subs.ass") return null
            val parentName = f.parentFile?.name
            if (parentName == ADVANCED_ASS_CACHE_DIR || parentName == RAW_SUBTITLE_CACHE_DIR) return null
            val generatedDir = File(context.cacheDir, "sub_transcoded").absolutePath
            val source: File = if (f.absolutePath.startsWith(generatedDir)) {
                // SRT/VTT/... converted to ASS for playback: edit the ORIGINAL uploaded text.
                preparedSubtitleSources[f.absolutePath]?.takeIf { it.isFile } ?: return null
            } else {
                if (info.codec !in rawTextCodecs) return null
                f
            }
            sourceExtension = source.extension.lowercase(Locale.ROOT)
            text = UniversalSubtitleEngine.readTextWithCharsetDetection(source)
            key = externalSubtitleKey(text)
        } else {
            if (info.isExternal) return null
            if (info.codec !in rawTextCodecs) return null
            val video = currentFilePath ?: return null
            if (video.startsWith("fd://") || video.startsWith("http://") || video.startsWith("https://") || video.startsWith("rtsp://")) return null
            val videoFile = File(video)
            if (!videoFile.isFile) return null
            val track = PlayerMediaTrack(info.id, "sub", info.title, info.language, info.codec, true)
            val extracted = extractEmbeddedSubtitleToTemp(context, videoFile, track)
            text = try {
                extracted?.let { UniversalSubtitleEngine.readTextWithCharsetDetection(it) } ?: ""
            } catch (_: Throwable) {
                ""
            } finally {
                try { extracted?.delete() } catch (_: Throwable) {}
            }
            key = "emb_" + AdvancedAssStyleEngine
                .sha1Hex("$video|${info.ffIndex}|${info.title}|${info.language}").take(16)
        }
        if (text.isBlank() || text.indexOf('\u0000') >= 0) return null
        val isAss = AdvancedAssStyleEngine.parse(text) != null
        val extension = when {
            isAss -> "ass"
            sourceExtension.isNotBlank() && sourceExtension.length <= 5 -> sourceExtension
            text.trimStart().startsWith("WEBVTT", ignoreCase = true) -> "vtt"
            else -> "srt"
        }
        val binding = RawBinding(key, title, info.id, isAss, extension, text)
        rawBindings[info.id] = binding
        return binding
    }

    private fun removeRawDerived(view: VideoPlayerMpvView, b: RawBinding, reselectOriginal: Boolean) {
        val id = b.derivedTrackId
        if (reselectOriginal && readAdvancedAssTrackInfo(view, b.originalTrackId) != null) {
            try { view.mpv.setPropertyInt("sid", b.originalTrackId) } catch (_: Throwable) {}
            lastActiveSubtitleTrackId = b.originalTrackId
        }
        if (id > 0) {
            try { view.mpv.command("sub-remove", id.toString()) } catch (_: Throwable) {}
        }
        b.derivedFiles.forEach { try { it.delete() } catch (_: Throwable) {} }
        b.derivedTrackId = 0
        b.derivedPath = null
        b.derivedFiles = emptyList()
        b.appliedSignature = ""
    }

    private suspend fun syncRawSubtitleNow(context: Context) {
        val selGen = subtitleSelectionGeneration.get()
        val enabled = rawEditorEnabled
        val preview = rawPreview
        val json = advancedAssOverridesJson
        val styleEditsOn = advancedAssEnabled

        // Feature unused: leave every existing subtitle behaviour (and the mpv lock) untouched.
        if (!enabled && rawBindings.values.none { it.derivedTrackId > 0 }) return

        // ---- Phase A (native, locked): inspect the current subtitle track ----
        val plan = withMpvLock<RawPlan?>(null) { view ->
            val sid = (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) ?: 0
            if (!enabled || sid <= 0) {
                var removed = false
                for (b in rawBindings.values) {
                    if (b.derivedTrackId > 0 && (!enabled || b.originalTrackId != _secondarySubtitleTrackId.value)) {
                        removeRawDerived(view, b, reselectOriginal = (enabled.not() && sid == b.derivedTrackId))
                        removed = true
                    }
                }
                if (removed) {
                    if (!enabled) setAdvancedAssActive(false)
                    refreshTracksAndChapters()
                }
                return@withMpvLock null
            }
            val originalId = resolveAdvancedAssOriginalId(sid)
            val info = readAdvancedAssTrackInfo(view, originalId) ?: return@withMpvLock null
            RawPlan(info, originalId)
        } ?: return

        // ---- Phase B (no native calls): resolve text and build the file ----
        val binding = resolveRawBinding(context, plan.info) ?: return
        val overrides = AssOverridesStore.get(json, binding.key)
        val rawText: String? = when {
            preview != null && preview.first == binding.key -> preview.second
            overrides.rawRevision > 0L -> AssRawTextStore.read(context, binding.key)
            else -> null
        }
        if (rawText == null) {
            // No raw edit for this subtitle: make sure no edited copy remains.
            withMpvLock(Unit) { view ->
                if (binding.derivedTrackId > 0) {
                    val sid = (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) ?: 0
                    removeRawDerived(view, binding, reselectOriginal = (sid == binding.derivedTrackId))
                    refreshTracksAndChapters()
                }
            }
            return
        }
        // A fully emptied editor must not replace the subtitle with an unloadable empty file.
        if (rawText.isBlank()) return

        val styled = if (binding.isAss && styleEditsOn && !overrides.isEmpty) {
            AdvancedAssStyleEngine.apply(rawText, overrides.stylesOnly())
        } else {
            rawText
        }
        var renderText = styled
        if (binding.isAss) {
            // Make sure any font named in the (edited) script, including an uploaded font, is
            // registered, then swap only genuinely missing fonts for the fallback font.
            try { SubtitleFontManager.syncFonts(context, currentFilePath, styled) } catch (_: Throwable) {}
            val cleaned = SubtitleFontManager.stripGlyphFallback(context, renderText)
            val fixed = try {
                SubtitleFontManager.replaceMissingFontsKeepingLayout(context, cleaned)
            } catch (_: Throwable) {
                null
            }
            // "Override ASS/SSA Styles" ON: the selected font must drive every style and inline
            // \\fn of this edited/pasted script too (same rule as UniversalSubtitleEngine uses for
            // uploaded files). Without it the script's own font stays in the text, the glyph
            // fallback judges Hindi/other scripts against THAT font and wraps them in Go Noto.
            var forcedText = fixed ?: cleaned
            val forcedFontName = SubtitleFontManager.selectedFontRenderName
            if (SubtitleFontManager.forceSelectedFontOnAss && !forcedFontName.isNullOrBlank() && !advancedAssGoverning) {
                forcedText = SubtitleFontManager.forceSelectedFontEverywhere(forcedText, forcedFontName)
            }
            renderText = try {
                SubtitleFontManager.applyGlyphFallback(context, forcedText)
            } catch (_: Throwable) {
                forcedText
            }
        }
        val signature = "${binding.isAss}:${renderText.length}:${renderText.hashCode()}"

        val alreadyApplied = withMpvLock(false) { view ->
            binding.derivedTrackId > 0 &&
                binding.appliedSignature == signature &&
                readAdvancedAssTrackInfo(view, binding.derivedTrackId) != null
        }

        var pathToAdd: String? = null
        var writtenFiles: List<File> = emptyList()
        if (!alreadyApplied) {
            val dir = File(context.cacheDir, RAW_SUBTITLE_CACHE_DIR).apply { mkdirs() }
            val revision = synchronized(this@MpvPlayerController) {
                rawFileCounter += 1
                rawFileCounter
            }
            val rawFile = File(dir, "rawedit_${binding.key}_$revision.${binding.extension}")
            rawFile.writeText(renderText, Charsets.UTF_8)
            if (binding.isAss) {
                pathToAdd = rawFile.absolutePath
                writtenFiles = listOf(rawFile)
            } else {
                // Same conversion every uploaded SRT/VTT/... goes through, so all global subtitle
                // style settings keep working on the edited text.
                val prepared = UniversalSubtitleEngine.prepareSubtitleForPlayback(
                    context = context,
                    file = rawFile,
                    videoFps = _estimatedFps.value.takeIf { it > 0.0 } ?: 24.0,
                    videoPath = currentFilePath
                )
                pathToAdd = prepared
                preparedSubtitleSources[File(prepared).absolutePath] = rawFile
                writtenFiles = if (File(prepared).absolutePath == rawFile.absolutePath) {
                    listOf(rawFile)
                } else {
                    listOf(rawFile, File(prepared))
                }
            }
        }

        // ---- Phase C (native, locked): swap the subtitle track ----
        val addPath: String? = pathToAdd
        val addedFiles: List<File> = writtenFiles
        withMpvLock(Unit) { view ->
            // The user changed / switched off the subtitle while this edit was being prepared: never select the edited
            // copy over that decision (this is what made text reappear after "unselect"); redo it for the new state.
            if (selGen != subtitleSelectionGeneration.get() || primarySubtitleOff) {
                if (!alreadyApplied && addPath != null) addedFiles.forEach { try { it.delete() } catch (_: Throwable) {} }
                if (!primarySubtitleOff) scheduleAdvancedAssSync(0L)
                return@withMpvLock
            }
            val sid = (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) ?: 0
            if (alreadyApplied || addPath == null) {
                if (binding.derivedTrackId > 0 && sid != binding.derivedTrackId) {
                    try { view.mpv.setPropertyInt("sid", binding.derivedTrackId) } catch (_: Throwable) {}
                    lastActiveSubtitleTrackId = binding.originalTrackId
                    refreshTracksAndChapters()
                }
                return@withMpvLock
            }
            val newPath: String = addPath

            val fontsDir = SubtitleFontManager.syncFonts(context, currentFilePath)
            setMpvStringIfChanged(view, "sub-fonts-dir", fontsDir.absolutePath)
            if ((try { view.mpv.getPropertyBoolean("embeddedfonts") } catch (_: Throwable) { null }) != true) {
                view.mpv.setPropertyBoolean("embeddedfonts", true)
            }
            setMpvStringIfChanged(view, "sub-ass", "yes")
            if (binding.isAss && styleEditsOn) {
                // Advanced ASS/SSA is governing this ASS/SSA subtitle: libass must use the
                // script's own styles (the per-style edits are already inside the text).
                setMpvStringIfChanged(view, "sub-ass-override", "no")
                setMpvStringIfChanged(view, "sub-ass-force-style", "")
            }

            externalSubtitlesMap[File(newPath).absolutePath] = binding.title
            externalSubtitlesMap[File(newPath).name] = binding.title
            externalSubtitlesMap[File(newPath).nameWithoutExtension] = binding.title
            isSubtitleExplicitlyDisabled = false
            primarySubtitleDeselected = false

            val oldId = binding.derivedTrackId
            val oldFiles = binding.derivedFiles
            try {
                // Attach the new revision first and remove the old one afterwards, so the
                // subtitle never disappears for a frame while typing.
                markSubtitleOp()
                view.mpv.command("sub-add", newPath, "select", binding.title)
            } catch (_: Throwable) {
                addedFiles.forEach { try { it.delete() } catch (_: Throwable) {} }
                if (oldId > 0) {
                    try { view.mpv.setPropertyInt("sid", oldId) } catch (_: Throwable) {}
                }
                return@withMpvLock
            }
            val newId = findAdvancedAssTrackIdByPath(view, File(newPath).absolutePath)
                ?: findAdvancedAssTrackIdByPath(view, newPath)
                ?: (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null })
                ?: 0
            if (newId <= 0 || newId == binding.originalTrackId) {
                addedFiles.forEach { try { it.delete() } catch (_: Throwable) {} }
                if (oldId > 0) {
                    try { view.mpv.setPropertyInt("sid", oldId) } catch (_: Throwable) {}
                }
                return@withMpvLock
            }
            if (oldId > 0 && oldId != newId) {
                try { view.mpv.command("sub-remove", oldId.toString()) } catch (_: Throwable) {}
            }
            oldFiles.forEach { f ->
                if (addedFiles.none { it.absolutePath == f.absolutePath }) {
                    try { f.delete() } catch (_: Throwable) {}
                }
            }
            // The Advanced ASS/SSA rendering copy of the same subtitle is superseded by this one.
            advancedAssBindings[binding.originalTrackId]?.let { adv ->
                if (adv.derivedTrackId > 0) removeAdvancedAssDerived(view, adv, reselectOriginal = false)
            }

            binding.derivedTrackId = newId
            binding.derivedPath = File(newPath).absolutePath
            binding.derivedFiles = addedFiles
            binding.appliedSignature = signature
            lastActiveSubtitleTrackId = binding.originalTrackId
            try { view.mpv.setPropertyBoolean("sub-visibility", true) } catch (_: Throwable) {}
            setAdvancedAssActive(binding.isAss && styleEditsOn)
            refreshTracksAndChapters()
        }
    }

    // =============================================================================================
    // Advanced ASS/SSA per-style editor (data rules live in AssStyleRewriteEngine.kt)
    //
    // The original subtitle track is never modified. When the user customises styles, the ORIGINAL
    // script text is re-written (Style lines only) into a cache file that is added as an extra mpv
    // subtitle track carrying the same title, and selected in place of the original. Only the
    // subtitle track changes: no loadfile / seek / pause, so position and audio are untouched.
    // =============================================================================================
    private class AdvancedAssBinding(
        val key: String,
        val title: String,
        val originalTrackId: Int,
        @Volatile var sourceText: String?,
        val embeddedTrack: PlayerMediaTrack?
    ) {
        @Volatile var derivedTrackId: Int = 0
        @Volatile var derivedPath: String? = null
        @Volatile var appliedSignature: String = ""
        @Volatile var unsupported: Boolean = false
        @Volatile var fontsPrepared: Boolean = false
    }

    private class AdvancedAssTrackInfo(
        val id: Int,
        val codec: String,
        val title: String,
        val language: String,
        val isExternal: Boolean,
        val externalPath: String?,
        val ffIndex: Int
    )

    @Volatile private var advancedAssEnabled = false
    @Volatile private var advancedAssOverridesJson = ""
    @Volatile private var advancedAssActive = false
    @Volatile private var advancedAssSyncing = false
    private val advancedAssBindings = ConcurrentHashMap<Int, AdvancedAssBinding>()
    private val advancedAssMutex = Mutex()

    // Every native mpv call made by the Advanced ASS code runs inside this monitor, and release()
    // takes it before destroying the native session. A queued/in-flight sync can therefore never
    // call mpv_get_property on a destroyed handle (that was a SIGSEGV in libmpv.so).
    private val advancedAssNativeLock = Any()

    private inline fun <T> withMpvLock(fallback: T, block: (VideoPlayerMpvView) -> T): T {
        // Never wait for the native lock once released: the background teardown may hold it.
        if (isReleased) return fallback
        return synchronized(advancedAssNativeLock) {
            val v = mpvView
            if (isReleased || v == null) fallback else block(v)
        }
    }
    private var advancedAssJob: Job? = null
    private var advancedAssFileCounter = 0
    private var lastAppearanceReplay: (() -> Unit)? = null

    /** True while Advanced ASS/SSA owns the styling of the current ASS/SSA track. */
    private val advancedAssGoverning: Boolean
        get() = advancedAssEnabled && advancedAssActive

    /**
     * Called whenever the subtitle settings change. Cheap when nothing relevant changed. Global
     * "Override ASS/SSA" is suppressed for an ASS/SSA track while Advanced ASS/SSA is enabled, so
     * global settings are never blindly applied on top of per-style values.
     */
    fun setAdvancedAssState(enabled: Boolean, overridesJson: String) {
        val changed = enabled != advancedAssEnabled || overridesJson != advancedAssOverridesJson
        advancedAssEnabled = enabled
        advancedAssOverridesJson = overridesJson
        if (!enabled) advancedAssActive = false
        if (changed) scheduleAdvancedAssSync()
    }

    /**
     * Returns the ORIGINAL ASS/SSA script of [trackId] (or of the original track when [trackId] is
     * the generated edited copy). Null for non-ASS/SSA, generated (SRT/VTT converted), streamed or
     * unreadable subtitles - the caller shows an "unsupported" state instead of an editor.
     */
    suspend fun readAdvancedAssSource(context: Context, trackId: Int): AdvancedAssSource? =
        withContext(Dispatchers.IO) {
            try {
                val appContext = context.applicationContext
                val info = withMpvLock<AdvancedAssTrackInfo?>(null) { view ->
                    readAdvancedAssTrackInfo(view, resolveAdvancedAssOriginalId(trackId))
                } ?: return@withContext null
                val binding = resolveAdvancedAssBinding(appContext, info) ?: return@withContext null
                val text = ensureAdvancedAssSourceText(appContext, binding) ?: return@withContext null
                AdvancedAssSource(binding.key, binding.title, text)
            } catch (_: Throwable) {
                null
            }
        }

    @Volatile private var advancedAssSyncPending = false

    private fun scheduleAdvancedAssSync(delayMs: Long = ADVANCED_ASS_DEBOUNCE_MS) {
        if (isReleased) return
        val ctx = mpvView?.context?.applicationContext
        if (ctx == null) {
            // Restart / screen re-creation: the settings arrive before the player view exists. Remember it, so the edits are
            // applied the moment the view is attached instead of waiting for a later touch / selection.
            advancedAssSyncPending = true
            return
        }
        advancedAssSyncPending = false
        advancedAssJob?.cancel()
        advancedAssJob = playerScope.launch(Dispatchers.IO) {
            delay(delayMs)
            advancedAssMutex.withLock {
                withContext(NonCancellable) {
                    advancedAssSyncing = true
                    try {
                        syncAdvancedAssNow(ctx)
                    } catch (t: Throwable) {
                        Log.w("MpvPlayerController", "Advanced ASS sync failed", t)
                    }
                    try {
                        syncSecondaryAdvancedAssNow(ctx)
                    } catch (t: Throwable) {
                        Log.w("MpvPlayerController", "Secondary Advanced ASS sync failed", t)
                    } finally {
                        advancedAssSyncing = false
                    }
                }
            }
        }
    }

    private fun setAdvancedAssActive(active: Boolean) {
        if (advancedAssActive == active) return
        advancedAssActive = active
        // Re-apply the global appearance so the global override is (un)suppressed accordingly.
        try { lastAppearanceReplay?.invoke() } catch (_: Throwable) {}
    }

    private fun resetAdvancedAssBindings() {
        advancedAssJob?.cancel()
        val ctx = mpvView?.context
        for (b in advancedAssBindings.values) {
            b.derivedPath?.let { try { File(it).delete() } catch (_: Throwable) {} }
        }
        advancedAssBindings.clear()
        for (b in rawBindings.values) {
            b.derivedFiles.forEach { try { it.delete() } catch (_: Throwable) {} }
        }
        rawBindings.clear()
        rawPreview = null
        advancedAssActive = false
        if (ctx != null) {
            try { File(ctx.cacheDir, ADVANCED_ASS_CACHE_DIR).listFiles()?.forEach { it.delete() } } catch (_: Throwable) {}
            try { File(ctx.cacheDir, RAW_SUBTITLE_CACHE_DIR).listFiles()?.forEach { it.delete() } } catch (_: Throwable) {}
        }
    }

    private fun resolveAdvancedAssOriginalId(trackId: Int): Int {
        if (trackId <= 0) return trackId
        rawBindings.values.firstOrNull { it.derivedTrackId == trackId }?.let { return it.originalTrackId }
        return advancedAssBindings.values.firstOrNull { it.derivedTrackId == trackId }?.originalTrackId ?: trackId
    }

    /** Maps a logical subtitle ID exposed to the UI to the private Advanced ASS playback ID. */
    private fun resolveAdvancedAssPlaybackId(trackId: Int): Int {
        if (trackId <= 0) return trackId
        rawBindings.values.firstOrNull { it.originalTrackId == trackId && it.derivedTrackId > 0 }
            ?.let { return it.derivedTrackId }
        return advancedAssBindings.values.firstOrNull {
            it.originalTrackId == trackId && it.derivedTrackId > 0
        }?.derivedTrackId ?: trackId
    }

    private fun isAdvancedAssCodec(codec: String): Boolean = codec == "ass" || codec == "ssa"

    private fun readAdvancedAssTrackInfo(view: VideoPlayerMpvView, trackId: Int): AdvancedAssTrackInfo? {
        val count = view.mpv.getPropertyInt("track-list/count") ?: 0
        for (i in 0 until count) {
            if ((view.mpv.getPropertyString("track-list/$i/type") ?: "") != "sub") continue
            val id = view.mpv.getPropertyInt("track-list/$i/id") ?: continue
            if (id != trackId) continue
            val rawPath = (view.mpv.getPropertyString("track-list/$i/external-filename")
                ?: view.mpv.getPropertyString("track-list/$i/filename"))?.takeIf { it.isNotBlank() }
            val path = rawPath?.let { if (it.startsWith("file://")) Uri.parse(it).path else it }
            val isExternal = view.mpv.getPropertyBoolean("track-list/$i/external") ?: false
            return AdvancedAssTrackInfo(
                id = id,
                codec = (view.mpv.getPropertyString("track-list/$i/codec") ?: "").lowercase(Locale.ROOT),
                title = view.mpv.getPropertyString("track-list/$i/title") ?: "",
                language = view.mpv.getPropertyString("track-list/$i/lang") ?: "",
                isExternal = isExternal,
                externalPath = if (isExternal) path else null,
                ffIndex = view.mpv.getPropertyInt("track-list/$i/ff-index") ?: -1
            )
        }
        return null
    }

    private fun findAdvancedAssTrackIdByPath(view: VideoPlayerMpvView, path: String): Int? {
        val count = view.mpv.getPropertyInt("track-list/count") ?: 0
        for (i in 0 until count) {
            if ((view.mpv.getPropertyString("track-list/$i/type") ?: "") != "sub") continue
            val ext = view.mpv.getPropertyString("track-list/$i/external-filename") ?: continue
            val normalized = if (ext.startsWith("file://")) Uri.parse(ext).path else ext
            if (normalized == path) return view.mpv.getPropertyInt("track-list/$i/id")
        }
        return null
    }

    private fun isAdvancedAssEligible(context: Context, info: AdvancedAssTrackInfo): Boolean {
        if (!isAdvancedAssCodec(info.codec)) return false
        val path = info.externalPath
        if (path != null) {
            val f = File(path)
            if (!f.isFile) return false
            // SRT/VTT/... converted by Viaura, live previews and our own edited copies are not
            // real ASS/SSA subtitles.
            val generatedDir = File(context.cacheDir, "sub_transcoded").absolutePath
            if (f.absolutePath.startsWith(generatedDir)) return false
            if (f.name == "live_preview_subs.ass") return false
            if (f.parentFile?.name == ADVANCED_ASS_CACHE_DIR) return false
            return true
        }
        if (info.isExternal) return false
        val video = currentFilePath ?: return false
        if (video.startsWith("fd://") || video.startsWith("http://") || video.startsWith("https://") || video.startsWith("rtsp://")) return false
        return File(video).isFile
    }

    private fun resolveAdvancedAssBinding(context: Context, info: AdvancedAssTrackInfo): AdvancedAssBinding? {
        advancedAssBindings[info.id]?.let { return if (it.unsupported) null else it }
        if (!isAdvancedAssEligible(context, info)) return null
        val listed = _subtitleTracks.value.firstOrNull { it.id == info.id }
        val title = listed?.title?.takeIf { it.isNotBlank() }
            ?: info.title.ifBlank { info.language.ifBlank { "Subtitle ${info.id}" } }
        val path = info.externalPath
        val binding = if (path != null) {
            val text = UniversalSubtitleEngine.readTextWithCharsetDetection(File(path))
            if (AdvancedAssStyleEngine.parse(text) == null) return null
            AdvancedAssBinding(externalSubtitleKey(text), title, info.id, text, null)
        } else {
            val video = currentFilePath ?: return null
            val key = "emb_" + AdvancedAssStyleEngine
                .sha1Hex("$video|${info.ffIndex}|${info.title}|${info.language}").take(16)
            AdvancedAssBinding(
                key, title, info.id, null,
                PlayerMediaTrack(info.id, "sub", info.title, info.language, info.codec, true)
            )
        }
        advancedAssBindings[info.id] = binding
        return binding
    }

    private suspend fun ensureAdvancedAssSourceText(context: Context, binding: AdvancedAssBinding): String? {
        binding.sourceText?.let { return it }
        val track = binding.embeddedTrack ?: return null
        val video = currentFilePath?.let { File(it) }?.takeIf { it.isFile } ?: return null
        val extracted = extractEmbeddedSubtitleToTemp(context, video, track)
        val text = try {
            extracted?.let { UniversalSubtitleEngine.readTextWithCharsetDetection(it) }
        } catch (_: Throwable) {
            null
        } finally {
            try { extracted?.delete() } catch (_: Throwable) {}
        }
        if (text.isNullOrBlank() || AdvancedAssStyleEngine.parse(text) == null) {
            binding.unsupported = true
            return null
        }
        binding.sourceText = text
        return text
    }

    /** Removes stale Advanced ASS cache tracks left by an interrupted/older sync. */
    private fun removeOrphanedAdvancedAssTracks(
        view: VideoPlayerMpvView,
        bindingKey: String,
        keepPath: String? = null
    ) {
        val cacheDir = File(view.context.cacheDir, ADVANCED_ASS_CACHE_DIR).absolutePath
        val filePrefix = "adv_${bindingKey}"
        val ids = mutableListOf<Int>()
        val count = try { view.mpv.getPropertyInt("track-list/count") ?: 0 } catch (_: Throwable) { 0 }
        for (i in 0 until count) {
            if ((view.mpv.getPropertyString("track-list/$i/type") ?: "") != "sub") continue
            val id = view.mpv.getPropertyInt("track-list/$i/id") ?: continue
            val rawPath = view.mpv.getPropertyString("track-list/$i/external-filename")
                ?: view.mpv.getPropertyString("track-list/$i/filename") ?: continue
            val path = if (rawPath.startsWith("file://")) Uri.parse(rawPath).path ?: rawPath else rawPath
            if (File(path).absolutePath.startsWith(cacheDir + File.separator) &&
                File(path).name.startsWith(filePrefix) &&
                !path.equals(keepPath, ignoreCase = true)) {
                ids += id
            }
        }
        ids.forEach { id ->
            try { view.mpv.command("sub-remove", id.toString()) } catch (_: Throwable) {}
        }
    }

    private fun removeAdvancedAssDerived(view: VideoPlayerMpvView, b: AdvancedAssBinding, reselectOriginal: Boolean) {
        val id = b.derivedTrackId
        if (reselectOriginal && readAdvancedAssTrackInfo(view, b.originalTrackId) != null) {
            try { view.mpv.setPropertyInt("sid", b.originalTrackId) } catch (_: Throwable) {}
            lastActiveSubtitleTrackId = b.originalTrackId
        }
        if (id > 0) {
            try { view.mpv.command("sub-remove", id.toString()) } catch (_: Throwable) {}
        }
        b.derivedPath?.let { try { File(it).delete() } catch (_: Throwable) {} }
        b.derivedTrackId = 0
        b.derivedPath = null
        b.appliedSignature = ""
    }

    private class AdvancedAssPlan(val info: AdvancedAssTrackInfo, val originalId: Int)

    private val appliedSubProps = ConcurrentHashMap<String, String>()
    @Volatile private var appliedSubPropsOwner: Any? = null

    /**
     * Writes an mpv sub-* property only when it really changes. Properties that other code paths also write
     * are compared with the live mpv value; the rest are compared with the last value written here.
     */
    private inner class SubtitlePropGuard(private val view: VideoPlayerMpvView) {
        private val cacheTrusted = setOf(
            "sub-bold", "sub-italic", "sub-font-size", "sub-align-x", "sub-color", "sub-border-color",
            "sub-border-size", "sub-shadow-color", "sub-shadow-offset", "sub-blur", "sub-back-color",
            "sub-border-style", "blend-subtitles", "sub-spacing", "sub-font"
        )

        init {
            if (appliedSubPropsOwner !== view) {
                appliedSubProps.clear()
                appliedSubPropsOwner = view
            }
        }

        fun setPropertyString(name: String, value: String) {
            val live = try { view.mpv.getPropertyString(name) } catch (_: Throwable) { null }
            if (live == value || (value.isEmpty() && live.isNullOrEmpty())) { appliedSubProps[name] = value; return }
            if (name in cacheTrusted && appliedSubProps[name] == value) return
            view.mpv.setPropertyString(name, value)
            appliedSubProps[name] = value
        }

        fun setPropertyDouble(name: String, value: Double) {
            val live = try { view.mpv.getPropertyDouble(name) } catch (_: Throwable) { null }
            if (live != null && kotlin.math.abs(live - value) < 1e-6) return
            if (name in cacheTrusted && appliedSubProps[name] == value.toString()) return
            view.mpv.setPropertyDouble(name, value)
            appliedSubProps[name] = value.toString()
        }

        fun setPropertyBoolean(name: String, value: Boolean) {
            val live = try { view.mpv.getPropertyBoolean(name) } catch (_: Throwable) { null }
            if (live == value) return
            view.mpv.setPropertyBoolean(name, value)
        }
    }

    /** Sets a string option only when its current value differs (see syncAdvancedAssNow). */
    private fun setMpvStringIfChanged(view: VideoPlayerMpvView, name: String, value: String) {
        val current = try { view.mpv.getPropertyString(name) } catch (_: Throwable) { null }
        if (current == value || (value.isEmpty() && current.isNullOrEmpty())) return
        view.mpv.setPropertyString(name, value)
    }

    private suspend fun syncAdvancedAssNow(context: Context) {
        val selGen = subtitleSelectionGeneration.get()
        // The raw text editor runs first; when it owns the current track this pipeline skips it.
        try {
            syncRawSubtitleNow(context)
        } catch (t: Throwable) {
            Log.w("MpvPlayerController", "Raw subtitle sync failed", t)
        }
        val enabled = advancedAssEnabled
        val json = advancedAssOverridesJson

        // ---- Phase A (native, locked): inspect the current subtitle track ----
        val plan = withMpvLock<AdvancedAssPlan?>(null) { view ->
            val sid = (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) ?: 0
            if (!enabled) {
                var removed = false
                for (b in advancedAssBindings.values) {
                    if (b.derivedTrackId > 0) {
                        removeAdvancedAssDerived(view, b, reselectOriginal = (sid == b.derivedTrackId))
                        removed = true
                    }
                }
                setAdvancedAssActive(false)
                if (removed) refreshTracksAndChapters()
                return@withMpvLock null
            }
            if (sid <= 0) {
                // A real subtitle unselection must also remove the private Advanced ASS
                // rendering track. Leaving it attached while sid=no makes the next select/reload
                // path capable of seeing both the old generated track and a newly attached one.
                var removed = false
                for (b in advancedAssBindings.values) {
                    // the subtitle still shown as SECONDARY keeps its edited copy
                    if (b.derivedTrackId > 0 && b.originalTrackId != _secondarySubtitleTrackId.value) {
                        removeAdvancedAssDerived(view, b, reselectOriginal = false)
                        removed = true
                    }
                }
                setAdvancedAssActive(false)
                if (removed) refreshTracksAndChapters()
                return@withMpvLock null
            }
            // A raw-edited copy owns this track: the raw pipeline already baked any per-style
            // edits into it, so there is nothing for this pipeline to swap.
            if (rawBindings.values.any { it.derivedTrackId > 0 && it.derivedTrackId == sid }) {
                return@withMpvLock null
            }
            val originalId = resolveAdvancedAssOriginalId(sid)
            val info = readAdvancedAssTrackInfo(view, originalId)
            if (info == null || !isAdvancedAssEligible(context, info)) {
                setAdvancedAssActive(false)
                return@withMpvLock null
            }
            setAdvancedAssActive(true)
            val existing = advancedAssBindings[originalId]
            // Even with no per-style edits the script may name fonts nobody ships; Phase B then
            // decides whether a font-fallback rendering copy is needed (see below).
            if (existing?.unsupported == true) return@withMpvLock null
            AdvancedAssPlan(info, originalId)
        } ?: return

        // ---- Phase B (no native calls): read source, build the edited script ----
        val binding = advancedAssBindings[plan.originalId]?.takeIf { !it.unsupported }
            ?: resolveAdvancedAssBinding(context, plan.info)
        if (binding == null) {
            withMpvLock(Unit) { setAdvancedAssActive(false) }
            return
        }
        val text = ensureAdvancedAssSourceText(context, binding)
        if (text == null) {
            withMpvLock(Unit) { setAdvancedAssActive(false) }
            return
        }
        val overrides = AssOverridesStore.get(json, binding.key)
        var signature = ""
        var builtFile: File? = null
        val existingFile = binding.derivedPath?.let { File(it) }
            ?.takeIf { it.parentFile?.absolutePath == File(context.cacheDir, ADVANCED_ASS_CACHE_DIR).absolutePath }

        // Advanced ASS/SSA renders with sub-ass-override=no, so libass uses the script's own
        // font names. If a style names a font that neither the video/subtitle nor the device
        // provides, libass has nothing to draw with and the whole subtitle vanishes. Detect that
        // and swap ONLY the missing font names for the fallback font (user's selected font, else
        // the bundled Go Noto). Fonts that exist are never touched, and nothing but font names
        // changes, so positions, tags, colours and animations stay exactly as authored.
        if (!binding.fontsPrepared) {
            try { SubtitleFontManager.syncFonts(context, currentFilePath, text) } catch (_: Throwable) {}
            binding.fontsPrepared = true
        }
        // The loaded file is the prepared copy, which may already carry Go Noto glyph-fallback
        // tags computed for the OLD font (e.g. every Hindi character wrapped in {\fnGo Noto...}).
        // Those tags would keep overriding the font the user now picks in Advanced ASS/SSA, so
        // they are removed first and recomputed below against the NEW fonts.
        val cleanText = SubtitleFontManager.stripGlyphFallback(context, text)
        val base = if (overrides.isEmpty) cleanText else AdvancedAssStyleEngine.apply(cleanText, overrides)
        val fontFixed = try {
            SubtitleFontManager.replaceMissingFontsKeepingLayout(context, base)
        } catch (_: Throwable) { null }
        val fontsReady = fontFixed ?: base
        // Only characters the (new) style font really lacks get the Go Noto fallback.
        val withFallback = try {
            SubtitleFontManager.applyGlyphFallback(context, fontsReady)
        } catch (_: Throwable) { fontsReady }
        val renderText = withFallback
        val needsDerived = !overrides.isEmpty || fontFixed != null || withFallback != text
        if (needsDerived) {
            val built = renderText
            signature = "${built.length}:${built.hashCode()}"

            // Do not rewrite an ASS file that is already attached to mpv and then call
            // `sub-reload`: mpv documents sub-reload as an unload + re-add operation, which
            // creates the exact visible OFF -> ON flash reported when a font/style is changed.
            // Build a fresh, uniquely named revision instead. The new track is selected first
            // and only then is the old track removed, so there is never a sid=no gap.
            val dir = File(context.cacheDir, ADVANCED_ASS_CACHE_DIR).apply { mkdirs() }
            val alreadyAppliedForSignature = binding.derivedTrackId > 0 && binding.appliedSignature == signature
            if (alreadyAppliedForSignature && existingFile?.isFile == true) {
                builtFile = existingFile
            } else {
                val revision = synchronized(this@MpvPlayerController) {
                    advancedAssFileCounter += 1
                    advancedAssFileCounter
                }
                val fileName = if (existingFile == null) {
                    "adv_${binding.key}.ass"
                } else {
                    "adv_${binding.key}_$revision.ass"
                }
                val nextFile = File(dir, fileName)
                nextFile.writeText(built, Charsets.UTF_8)
                builtFile = nextFile
            }
        }

        // ---- Phase C (native, locked): swap the subtitle track ----
        withMpvLock(Unit) { view ->
            // See the raw pipeline: a newer selection / "unselect" wins over this (older) edit hand-off.
            if (selGen != subtitleSelectionGeneration.get() || primarySubtitleOff) {
                val stale = builtFile
                if (stale != null && stale.absolutePath != binding.derivedPath) { try { stale.delete() } catch (_: Throwable) {} }
                if (!primarySubtitleOff) scheduleAdvancedAssSync(0L)
                return@withMpvLock
            }
            val sid = (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) ?: 0
            if (!needsDerived) {
                if (binding.derivedTrackId > 0) {
                    removeAdvancedAssDerived(view, binding, reselectOriginal = (sid == binding.derivedTrackId))
                    refreshTracksAndChapters()
                }
                return@withMpvLock
            }
            val derivedAlive = binding.derivedTrackId > 0 &&
                readAdvancedAssTrackInfo(view, binding.derivedTrackId) != null
            val file = builtFile
            if (file == null) {
                if (derivedAlive && sid != binding.derivedTrackId) {
                    try { view.mpv.setPropertyInt("sid", binding.derivedTrackId) } catch (_: Throwable) {}
                    lastActiveSubtitleTrackId = binding.originalTrackId
                    refreshTracksAndChapters()
                }
                return@withMpvLock
            }

            // Only touch global mpv/libass options that actually differ. Re-assigning an
            // unchanged option (fonts dir, override mode...) makes libass rebuild its state and
            // re-layout EVERY subtitle line, which is what made animations/timing of untouched
            // styles hiccup while a single style was being edited.
            val fontsDir = SubtitleFontManager.syncFonts(context, currentFilePath)
            setMpvStringIfChanged(view, "sub-fonts-dir", fontsDir.absolutePath)
            if ((try { view.mpv.getPropertyBoolean("embeddedfonts") } catch (_: Throwable) { null }) != true) {
                view.mpv.setPropertyBoolean("embeddedfonts", true)
            }
            setMpvStringIfChanged(view, "sub-ass", "yes")
            setMpvStringIfChanged(view, "sub-ass-override", "no")
            setMpvStringIfChanged(view, "sub-ass-force-style", "")

            externalSubtitlesMap[file.absolutePath] = binding.title
            externalSubtitlesMap[file.name] = binding.title
            isSubtitleExplicitlyDisabled = false
            primarySubtitleDeselected = false

            if (derivedAlive && binding.appliedSignature == signature && binding.derivedPath == file.absolutePath) {
                // Nothing changed. Keep the existing rendering track untouched. In particular,
                // never call sub-reload for a no-op style sync.
                if (sid != binding.derivedTrackId) {
                    try { view.mpv.setPropertyInt("sid", binding.derivedTrackId) } catch (_: Throwable) {}
                }
                try { view.mpv.setPropertyBoolean("sub-visibility", true) } catch (_: Throwable) {}
                lastActiveSubtitleTrackId = binding.originalTrackId
                return@withMpvLock
            }

            // First activation OR a style revision. Always attach the new revision before
            // removing the old one. mpv selects the new subtitle after it has loaded it, so the
            // old subtitle remains visible during the hand-off instead of disappearing for a
            // frame or two. This is deliberately different from sub-reload (which unloads first).
            val oldId = if (derivedAlive) binding.derivedTrackId else 0
            val oldPath = binding.derivedPath
            try {
                markSubtitleOp()
                view.mpv.command("sub-add", file.absolutePath, "select", binding.title)
            } catch (_: Throwable) {
                // The existing track is still valid. Keep it active if the replacement failed.
                if (derivedAlive) {
                    try { view.mpv.setPropertyInt("sid", oldId) } catch (_: Throwable) {}
                }
                return@withMpvLock
            }

            val newId = findAdvancedAssTrackIdByPath(view, file.absolutePath)
                ?: (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null })
                ?: 0
            if (newId <= 0) {
                if (derivedAlive) {
                    try { view.mpv.setPropertyInt("sid", oldId) } catch (_: Throwable) {}
                }
                try { File(file.absolutePath).delete() } catch (_: Throwable) {}
                return@withMpvLock
            }

            // The new revision is selected now. Remove the previous revision only after the
            // successful hand-off. This prevents both the flash and stale duplicate tracks.
            if (oldId > 0 && oldId != newId) {
                try { view.mpv.command("sub-remove", oldId.toString()) } catch (_: Throwable) {}
            }
            if (oldPath != null && oldPath != file.absolutePath) {
                try { File(oldPath).delete() } catch (_: Throwable) {}
            }

            binding.derivedTrackId = newId
            binding.derivedPath = file.absolutePath
            binding.appliedSignature = signature
            lastActiveSubtitleTrackId = binding.originalTrackId
            try { view.mpv.setPropertyBoolean("sub-visibility", true) } catch (_: Throwable) {}

            // Clean up any older orphaned revisions left by an interrupted previous hand-off,
            // but explicitly preserve the revision that is now selected.
            removeOrphanedAdvancedAssTracks(view, binding.key, keepPath = file.absolutePath)
            refreshTracksAndChapters()

        }
    }

    private class SecondaryAdvancedAssPlan(val info: AdvancedAssTrackInfo, val originalId: Int)

    /**
     * The same "edited copy" hand-off as [syncAdvancedAssNow], for the subtitle shown as SECONDARY. That sync only looks at the
     * primary track (sid), so after an app start the secondary subtitle showed the untouched original until the user made it
     * primary and opened the editor. Here the edited copy is attached WITHOUT selecting it (sub-add ... auto), then put on
     * secondary-sid; the primary subtitle is never touched.
     */
    /**
     * While the edited copy of the secondary subtitle is still being prepared (video start / track change) the secondary line
     * is kept hidden, so the unedited original (e.g. in its big original size) never shows up for a moment. It is shown again
     * as soon as this sync finishes, whatever the result.
     */
    @Volatile private var secondaryHeldForEdit = false

    private suspend fun syncSecondaryAdvancedAssNow(context: Context) {
        var again = false
        try {
            again = syncSecondaryAdvancedAssCore(context)
        } finally {
            if (!again) releaseHeldSecondary()
        }
    }

    private suspend fun releaseHeldSecondary() {
        if (!secondaryHeldForEdit) return
        withMpvLock(Unit) { view ->
            secondaryHeldForEdit = false
            if (_secondarySubtitleTrackId.value > 0) {
                try { view.mpv.setPropertyBoolean("secondary-sub-visibility", true) } catch (_: Throwable) {}
            }
        }
    }

    private suspend fun syncSecondaryAdvancedAssCore(context: Context): Boolean {
        val selGen = subtitleSelectionGeneration.get()
        if (!advancedAssEnabled) return false   // the primary sync already removed every edited copy
        val json = advancedAssOverridesJson

        // ---- Phase A (locked): is there an editable secondary subtitle? ----
        val plan = withMpvLock<SecondaryAdvancedAssPlan?>(null) { view ->
            val logical = _secondarySubtitleTrackId.value
            if (logical <= 0) return@withMpvLock null
            if (rawBindings.values.any { it.originalTrackId == logical && it.derivedTrackId > 0 }) return@withMpvLock null
            val info = readAdvancedAssTrackInfo(view, logical) ?: return@withMpvLock null
            if (!isAdvancedAssEligible(context, info)) return@withMpvLock null
            if (advancedAssBindings[logical]?.unsupported == true) return@withMpvLock null
            SecondaryAdvancedAssPlan(info, logical)
        } ?: return false

        // ---- Phase B (no native calls): the edited script, exactly like the primary pipeline builds it ----
        val binding = advancedAssBindings[plan.originalId]?.takeIf { !it.unsupported }
            ?: resolveAdvancedAssBinding(context, plan.info)
            ?: return false
        val text = ensureAdvancedAssSourceText(context, binding) ?: return false
        val overrides = AssOverridesStore.get(json, binding.key)
        if (!binding.fontsPrepared) {
            try { SubtitleFontManager.syncFonts(context, currentFilePath, text) } catch (_: Throwable) {}
            binding.fontsPrepared = true
        }
        val cleanText = SubtitleFontManager.stripGlyphFallback(context, text)
        val base = if (overrides.isEmpty) cleanText else AdvancedAssStyleEngine.apply(cleanText, overrides)
        val fontFixed = try { SubtitleFontManager.replaceMissingFontsKeepingLayout(context, base) } catch (_: Throwable) { null }
        val fontsReady = fontFixed ?: base
        val withFallback = try { SubtitleFontManager.applyGlyphFallback(context, fontsReady) } catch (_: Throwable) { fontsReady }
        val needsDerived = !overrides.isEmpty || fontFixed != null || withFallback != text
        var signature = ""
        var builtFile: File? = null
        var isNewFile = false
        if (needsDerived) {
            signature = "${withFallback.length}:${withFallback.hashCode()}"
            val existingFile = binding.derivedPath?.let { File(it) }
                ?.takeIf { it.parentFile?.absolutePath == File(context.cacheDir, ADVANCED_ASS_CACHE_DIR).absolutePath }
            if (binding.derivedTrackId > 0 && binding.appliedSignature == signature && existingFile?.isFile == true) {
                builtFile = existingFile
            } else {
                val dir = File(context.cacheDir, ADVANCED_ASS_CACHE_DIR).apply { mkdirs() }
                val revision = synchronized(this@MpvPlayerController) {
                    advancedAssFileCounter += 1
                    advancedAssFileCounter
                }
                val nextFile = File(dir, if (existingFile == null) "adv_${binding.key}.ass" else "adv_${binding.key}_$revision.ass")
                nextFile.writeText(withFallback, Charsets.UTF_8)
                builtFile = nextFile
                isNewFile = true
            }
        }

        // ---- Phase C (locked): attach the copy (not selected) and show it as secondary ----
        var rescheduled = false
        withMpvLock(Unit) { view ->
            // a newer selection wins; the sync is repeated for the new state
            if (selGen != subtitleSelectionGeneration.get() || _secondarySubtitleTrackId.value != plan.originalId) {
                if (isNewFile) builtFile?.let { try { it.delete() } catch (_: Throwable) {} }
                rescheduled = true
                scheduleAdvancedAssSync(0L)
                return@withMpvLock
            }
            val currentSecondary = (try { view.mpv.getPropertyInt("secondary-sid") } catch (_: Throwable) { null }) ?: 0
            if (!needsDerived) {
                if (binding.derivedTrackId > 0) {
                    val showingCopy = currentSecondary == binding.derivedTrackId
                    removeAdvancedAssDerived(view, binding, reselectOriginal = false)
                    if (showingCopy) {
                        try { view.mpv.setPropertyInt("secondary-sid", binding.originalTrackId) } catch (_: Throwable) {}
                    }
                    refreshTracksAndChapters()
                }
                return@withMpvLock
            }
            val derivedAlive = binding.derivedTrackId > 0 &&
                readAdvancedAssTrackInfo(view, binding.derivedTrackId) != null
            val file = builtFile ?: return@withMpvLock

            setMpvStringIfChanged(view, "sub-fonts-dir", SubtitleFontManager.syncFonts(context, currentFilePath).absolutePath)
            if ((try { view.mpv.getPropertyBoolean("embeddedfonts") } catch (_: Throwable) { null }) != true) {
                view.mpv.setPropertyBoolean("embeddedfonts", true)
            }
            externalSubtitlesMap[file.absolutePath] = binding.title
            externalSubtitlesMap[file.name] = binding.title

            if (derivedAlive && binding.appliedSignature == signature && binding.derivedPath == file.absolutePath) {
                if (currentSecondary != binding.derivedTrackId) {
                    try { view.mpv.setPropertyInt("secondary-sid", binding.derivedTrackId) } catch (_: Throwable) {}
                }
                try { view.mpv.setPropertyString("secondary-sub-ass-override", "no") } catch (_: Throwable) {}
                return@withMpvLock
            }

            val oldId = if (derivedAlive) binding.derivedTrackId else 0
            val oldPath = binding.derivedPath
            val sidBefore = (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) ?: 0
            try {
                markSubtitleOp()
                // "auto" = do NOT select: the primary subtitle must stay exactly as it is
                view.mpv.command("sub-add", file.absolutePath, "auto", binding.title)
            } catch (_: Throwable) {
                if (isNewFile) try { file.delete() } catch (_: Throwable) {}
                return@withMpvLock
            }
            val newId = findAdvancedAssTrackIdByPath(view, file.absolutePath) ?: 0
            // mpv may still pick the new track as primary in odd situations: give the primary back what it had
            val sidAfter = (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) ?: 0
            if (sidAfter != sidBefore) {
                try {
                    if (sidBefore > 0) view.mpv.setPropertyInt("sid", sidBefore) else view.mpv.setPropertyString("sid", "no")
                } catch (_: Throwable) {}
            }
            if (newId <= 0) {
                try { file.delete() } catch (_: Throwable) {}
                return@withMpvLock
            }
            try { view.mpv.setPropertyInt("secondary-sid", newId) } catch (_: Throwable) {}
            try { view.mpv.setPropertyString("secondary-sub-ass-override", "no") } catch (_: Throwable) {}
            if (oldId > 0 && oldId != newId) {
                try { view.mpv.command("sub-remove", oldId.toString()) } catch (_: Throwable) {}
            }
            if (oldPath != null && oldPath != file.absolutePath) {
                try { File(oldPath).delete() } catch (_: Throwable) {}
            }
            binding.derivedTrackId = newId
            binding.derivedPath = file.absolutePath
            binding.appliedSignature = signature
            removeOrphanedAdvancedAssTracks(view, binding.key, keepPath = file.absolutePath)
            refreshTracksAndChapters()
        }
        return rescheduled
    }

    private var preciseSeekRestoreJob: Job? = null
    private var preciseSeekPrevious: String? = null

    /**
     * Switching an audio / subtitle stream makes mpv re-read the current position with a refresh seek. A relative seek is
     * keyframe-only by default, so the picture jumped back to the previous keyframe and then forward again (and the sound
     * cut). While a track switch is running every seek is made frame-exact, so the picture stays exactly where it is.
     * The previous setting is restored a moment later.
     */
    private fun holdPreciseSeekForTrackSwitch(holdMs: Long = 1_800L) {
        try {
            val view = mpvView ?: return
            if (isReleased) return
            synchronized(this) {
                if (preciseSeekPrevious == null) {
                    preciseSeekPrevious = try { view.mpv.getPropertyString("hr-seek") } catch (_: Throwable) { null } ?: "default"
                }
                try { view.mpv.setPropertyString("hr-seek", "yes") } catch (_: Throwable) {}
            }
            preciseSeekRestoreJob?.cancel()
            preciseSeekRestoreJob = playerScope.launch(Dispatchers.Default) {
                delay(holdMs)
                kotlinx.coroutines.withContext(NonCancellable) {
                    val prev = synchronized(this@MpvPlayerController) {
                        val p = preciseSeekPrevious
                        preciseSeekPrevious = null
                        p
                    }
                    if (prev != null) withMpvLock(Unit) { v -> try { v.mpv.setPropertyString("hr-seek", prev) } catch (_: Throwable) {} }
                }
            }
        } catch (_: Throwable) {}
    }

    private var audioSwitchJob: Job? = null

    /** Bumped by every audio-track tap, so a switch that was overtaken by a newer tap knows it must not touch the volume any more. */
    private val audioSwitchSeq = AtomicLong(0L)

    /** True while a track switch holds the volume down. A quick second tap must never remember that lowered level as "the" volume. */
    @Volatile private var audioSwitchVolumeLowered = false

    private var seamlessChangeJob: Job? = null
    private val seamlessChanges = LinkedHashMap<String, () -> Unit>()

    /**
     * Runs a change that makes mpv rebuild part of its pipeline (video filter chain for flip / mirror / colour, decoder,
     * GPU shaders such as Anime4K) the same way a track switch is made smooth: the sound is eased down for a moment, every
     * seek is made frame-exact (no jump back and forward of the picture) while mpv re-reads the position, and the sound
     * comes back smoothly afterwards. Changes with the same [key] replace each other (only the newest value is applied),
     * different keys run one after another inside the same fade.
     */
    private fun runSeamlessChange(key: String, change: () -> Unit) {
        if (isReleased) return
        synchronized(seamlessChanges) {
            seamlessChanges.remove(key)
            seamlessChanges[key] = change
        }
        val seq = audioSwitchSeq.incrementAndGet()
        seamlessChangeJob?.cancel()
        seamlessChangeJob = playerScope.launch(Dispatchers.Default) {
            try {
                val userVolume = currentVolumeLevel.toDouble()
                val fade = _isPlaying.value && System.currentTimeMillis() >= seamlessHandOverUntil && userVolume > 0.0
                if (fade && !audioSwitchVolumeLowered) {
                    audioSwitchVolumeLowered = true
                    for (i in 1..5) {
                        if (seq != audioSwitchSeq.get()) break
                        val vol = userVolume * (1.0 - i / 5.0)
                        withMpvLock(Unit) { v -> try { v.mpv.setPropertyDouble("volume", vol) } catch (_: Throwable) {} }
                        delay(8L)
                    }
                }
                holdPreciseSeekForTrackSwitch()
                while (true) {
                    val next = synchronized(seamlessChanges) {
                        val first = seamlessChanges.entries.firstOrNull()
                        if (first == null) null else { seamlessChanges.remove(first.key); first.value }
                    } ?: break
                    // a change that was taken from the list is always carried out, even if a newer one cancels this job
                    kotlinx.coroutines.withContext(NonCancellable) {
                        withMpvLock(Unit) { _ -> try { next() } catch (t: Throwable) { t.printStackTrace() } }
                    }
                }
                if (audioSwitchVolumeLowered) delay(320L)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
            } finally {
                if (audioSwitchVolumeLowered && seq == audioSwitchSeq.get()) {
                    kotlinx.coroutines.withContext(NonCancellable) {
                        var completed = true
                        for (i in 1..8) {
                            if (seq != audioSwitchSeq.get()) { completed = false; break }
                            val vol = currentVolumeLevel.toDouble() * (i / 8.0)
                            withMpvLock(Unit) { v -> try { v.mpv.setPropertyDouble("volume", vol) } catch (_: Throwable) {} }
                            delay(14L)
                        }
                        if (completed && seq == audioSwitchSeq.get()) audioSwitchVolumeLowered = false
                    }
                }
            }
        }
    }

    /**
     * Switches the audio track without a pop or a stall of the screen: the picker shows the new choice at once, the volume
     * is eased down for a few milliseconds, the track is switched on a background thread, and the volume comes back
     * smoothly once the new stream is running. The volume always returns to the user's real level
     * ([currentVolumeLevel]), however fast the taps follow each other.
     */
    fun setAudioTrack(trackId: Int) {
        lastTrackChangeAt = System.currentTimeMillis()
        try {
            _audioTracks.value = _audioTracks.value.map { it.copy(isSelected = (it.id == trackId)) }
        } catch (_: Throwable) {}
        val seq = audioSwitchSeq.incrementAndGet()
        audioSwitchJob?.cancel()
        audioSwitchJob = playerScope.launch(Dispatchers.Default) {
            try {
                switchAudioTrackSmoothly(trackId, seq)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {}
        }
    }

    private suspend fun switchAudioTrackSmoothly(trackId: Int, seq: Long) {
        try {
            val already = withMpvLock(false) { v ->
                val cur = try { v.mpv.getPropertyInt("aid") } catch (_: Throwable) { null }
                trackId > 0 && cur == trackId
            }
            if (already) return
            val userVolume = currentVolumeLevel.toDouble()
            val fade = _isPlaying.value && System.currentTimeMillis() >= seamlessHandOverUntil && userVolume > 0.0
            // A switch that overtakes an earlier one finds the volume already down and simply carries on from there.
            if (fade && !audioSwitchVolumeLowered) {
                audioSwitchVolumeLowered = true
                for (i in 1..5) {
                    if (seq != audioSwitchSeq.get()) break
                    val vol = userVolume * (1.0 - i / 5.0)
                    withMpvLock(Unit) { v -> try { v.mpv.setPropertyDouble("volume", vol) } catch (_: Throwable) {} }
                    delay(8L)
                }
            }
            holdPreciseSeekForTrackSwitch()
            withMpvLock(Unit) { v ->
                if (trackId <= 0) v.mpv.setPropertyString("aid", "no")
                else v.mpv.setPropertyInt("aid", trackId)
            }
            // the new stream needs a moment before it produces sound
            if (audioSwitchVolumeLowered) delay(320L)
        } finally {
            // Only the newest switch brings the volume back (a superseded one leaves it to its successor).
            if (audioSwitchVolumeLowered && seq == audioSwitchSeq.get()) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    var completed = true
                    for (i in 1..8) {
                        if (seq != audioSwitchSeq.get()) { completed = false; break }
                        val vol = currentVolumeLevel.toDouble() * (i / 8.0)
                        withMpvLock(Unit) { v -> try { v.mpv.setPropertyDouble("volume", vol) } catch (_: Throwable) {} }
                        delay(14L)
                    }
                    if (completed && seq == audioSwitchSeq.get()) audioSwitchVolumeLowered = false
                }
            }
        }
    }

    fun setSubtitleTrack(trackId: Int) {
        markSubtitleOp()
        val selectionGeneration = subtitleSelectionGeneration.incrementAndGet()
        holdPreciseSeekForTrackSwitch()
        try {
            val view = mpvView ?: return
            // Only changed values are written: a same-value subtitle option write still makes libass
            // rebuild its renderer on mpv's core thread (a short audio cut / silence).
            val subGuard = SubtitlePropGuard(view)
            if (trackId <= 0) {
                isSubtitleExplicitlyDisabled = true
                subtitleUsesGeneratedAss = false
                subGuard.setPropertyBoolean("sub-visibility", false)
                if ((try { view.mpv.getPropertyString("sid") } catch (_: Throwable) { null }) != "no") {
                    view.mpv.setPropertyString("sid", "no")
                }
                lastActiveSubtitleTrackId = 0
            } else {
                isSubtitleExplicitlyDisabled = false
                primarySubtitleDeselected = false
                lastActiveSubtitleTrackId = trackId
                val playbackTrackId = resolveAdvancedAssPlaybackId(trackId)
                // Detect whether the selected subtitle points at one of Viaura's
                // generated ASS files. Native ASS/SSA must never receive a forced
                // override unless the user explicitly enabled it.
                subtitleUsesGeneratedAss = false
                val trackCount = view.mpv.getPropertyInt("track-list/count") ?: 0
                for (i in 0 until trackCount) {
                    val id = view.mpv.getPropertyInt("track-list/$i/id") ?: -1
                    if (id == playbackTrackId) {
                        val filename = view.mpv.getPropertyString("track-list/$i/filename") ?: ""
                        subtitleUsesGeneratedAss = loadedExternalSubtitles.any { it == filename || File(it).absolutePath == File(filename).absolutePath }
                        break
                    }
                }
                if ((try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) != playbackTrackId) {
                    view.mpv.setPropertyInt("sid", playbackTrackId)
                }
                subGuard.setPropertyBoolean("sub-visibility", true)
                subGuard.setPropertyString("sub-ass", "yes")
                // Keep the delay the user dialled in: re-selecting / auto-reselecting a track must
                // never silently fall back to 0 while the UI still shows the old value.
                subGuard.setPropertyDouble("sub-delay", currentSubtitleDelayMs / 1000.0)
            }
            // Mark the new selection BEFORE recomputing/re-applying appearance below, so that
            // Override ASS/SSA (and every Typography/Colors value) is evaluated against the
            // track the user just picked, not whichever one was selected before.
            val secId = _secondarySubtitleTrackId.value
            _subtitleTracks.value = _subtitleTracks.value.map {
                it.copy(
                    isSelected = (trackId > 0 && it.id == trackId),
                    isSecondarySelected = (secId > 0 && it.id == secId)
                )
            }
            if (trackId > 0) {
                _subtitleTracks.value.firstOrNull { it.id == trackId }?.let { userSubtitleIdentity = subtitleIdentity(it) }
                reapplyAppearanceForTrack(view, trackId)
                // Native ASS/SSA can be enumerated by mpv slightly after the UI selection
                // callback.  If the selection lands in that short window, the UI can correctly
                // show the track as selected while libass has not yet rebuilt the subtitle event
                // state.  A small, cancellable recovery pass re-resolves the real MPV track id,
                // keeps the selection alive, and performs one controlled reload for ASS/SSA.
                if (isTrackNativeAssSsa(trackId)) {
                    scheduleNativeAssSelectionRecovery(trackId, selectionGeneration)
                }
            }
            if (advancedAssEnabled || rawEditorEnabled || advancedAssBindings.isNotEmpty() || rawBindings.isNotEmpty()) scheduleAdvancedAssSync(0L)
            nudgeRedrawIfPaused()
        } catch (_: Throwable) {}
    }

    /**
     * Repairs the small race between `sid` selection and mpv/libass subtitle-track
     * enumeration.  This is deliberately limited to native ASS/SSA tracks so ordinary SRT/VTT
     * selections are not reloaded unnecessarily.  The job is invalidated as soon as the user
     * selects another subtitle or turns subtitles off.
     */
    private fun scheduleNativeAssSelectionRecovery(trackId: Int, generation: Long) {
        val expectedPlaybackId = resolveAdvancedAssPlaybackId(trackId)
        playerScope.launch {
            repeat(24) { attempt ->
                if (isReleased || generation != subtitleSelectionGeneration.get()) return@launch

                val recovered = withMpvLock(false) { view ->
                    var found = false
                    val count = try { view.mpv.getPropertyInt("track-list/count") ?: 0 } catch (_: Throwable) { 0 }
                    for (i in 0 until count) {
                        val id = try { view.mpv.getPropertyInt("track-list/$i/id") ?: -1 } catch (_: Throwable) { -1 }
                        if (id == expectedPlaybackId && (try { view.mpv.getPropertyString("track-list/$i/type") } catch (_: Throwable) { "" }) == "sub") {
                            found = true
                            break
                        }
                    }
                    if (!found) return@withMpvLock false

                    val currentSid = try { view.mpv.getPropertyInt("sid") ?: 0 } catch (_: Throwable) { 0 }
                    // The track was already enumerated and selected on the very first look: nothing raced, so
                    // skip the extra libass reload (it caused a visible hitch on every ASS/SSA switch).
                    if (attempt == 0 && currentSid == expectedPlaybackId) return@withMpvLock true
                    if (currentSid != expectedPlaybackId) {
                        try { view.mpv.setPropertyInt("sid", expectedPlaybackId) } catch (_: Throwable) {}
                    }
                    try { view.mpv.setPropertyBoolean("sub-visibility", true) } catch (_: Throwable) {}
                    try { view.mpv.setPropertyString("sub-ass", "yes") } catch (_: Throwable) {}
                    try {
                        view.mpv.setPropertyString(
                            "sub-ass-override",
                            if (effectiveOverrideForTrack(trackId)) "force" else "no"
                        )
                    } catch (_: Throwable) {}

                    // One reload after the real track exists fixes the exact failure mode where
                    // mpv reports `sid` successfully but libass has not attached the external
                    // ASS event stream yet. Do not repeat it on every polling attempt.
                    try { markSubtitleReload(); view.mpv.command("sub-reload") } catch (_: Throwable) {}
                    try {
                        if (!(_isPlaying.value)) view.mpv.command("seek", "0", "relative+exact")
                    } catch (_: Throwable) {}
                    true
                }

                if (recovered) {
                    lastActiveSubtitleTrackId = trackId
                    refreshTracksAndChapters()
                    return@launch
                }

                delay(if (attempt < 4) 35L else 75L)
            }
        }
    }

    /**
     * Atomically selects/updates Primary and Secondary subtitle tracks in a single transaction.
     * Prevents intermediate recomposition flashes or race conditions between primary and secondary.
     */
    /** One background thread applies subtitle selections in order, so tapping a track never blocks the UI thread. */
    private val subtitleSelectExecutor: java.util.concurrent.ExecutorService by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "sub-select").apply { isDaemon = true } }
    }

    fun selectSubtitleTracksAtomic(primaryTrackId: Int, secondaryTrackId: Int) {
        val selectionGeneration = subtitleSelectionGeneration.incrementAndGet()
        // The visible state changes at once (the picker ticks the track in the same frame); the slow libmpv / libass /
        // font work follows on the background thread below.
        try {
            isSubtitleExplicitlyDisabled = (primaryTrackId <= 0 && secondaryTrackId <= 0)
            primarySubtitleDeselected = (primaryTrackId <= 0)
            lastActiveSubtitleTrackId = if (primaryTrackId > 0) primaryTrackId else 0
            _secondarySubtitleTrackId.value = if (secondaryTrackId > 0) secondaryTrackId else 0
            _subtitleTracks.value = _subtitleTracks.value.map {
                it.copy(
                    isSelected = (primaryTrackId > 0 && it.id == primaryTrackId),
                    isSecondarySelected = (secondaryTrackId > 0 && it.id == secondaryTrackId)
                )
            }
        } catch (_: Throwable) {}
        try {
            subtitleSelectExecutor.execute {
                // A newer tap already carries the full wanted state, so an older pending one is simply dropped.
                if (isReleased || selectionGeneration != subtitleSelectionGeneration.get()) return@execute
                // Under the native lock: the polling thread, a release and this selection never touch libmpv together.
                withMpvLock(Unit) { _ ->
                    if (selectionGeneration == subtitleSelectionGeneration.get()) {
                        applySubtitleSelectionToMpv(primaryTrackId, secondaryTrackId, selectionGeneration)
                    }
                }
            }
        } catch (_: Throwable) {}
    }

    private fun applySubtitleSelectionToMpv(primaryTrackId: Int, secondaryTrackId: Int, selectionGeneration: Long) {
        try {
            val view = mpvView
            if (view != null && !isReleased) {
                // No volume ducking here: audio must stay completely untouched when a subtitle changes.
                // Only values that really differ are written to mpv (see SubtitlePropGuard), because every
                // subtitle option write - even with the same value - makes libass rebuild its renderer and
                // fonts on mpv's core thread, which is what starved the audio for a few milliseconds.
                holdPreciseSeekForTrackSwitch()
                val subGuard = SubtitlePropGuard(view)
                val playbackPrimaryTrackId = resolveAdvancedAssPlaybackId(primaryTrackId)
                if (primaryTrackId <= 0) {
                    subtitleUsesGeneratedAss = false
                    subGuard.setPropertyBoolean("sub-visibility", false)
                    if ((try { view.mpv.getPropertyString("sid") } catch (_: Throwable) { null }) != "no") {
                        view.mpv.setPropertyString("sid", "no")
                    }
                    subGuard.setPropertyDouble("sub-delay", currentSubtitleDelayMs / 1000.0)
                } else {
                    subtitleUsesGeneratedAss = false
                    val trackCount = (try { view.mpv.getPropertyInt("track-list/count") } catch (_: Throwable) { null }) ?: 0
                    for (i in 0 until trackCount) {
                        val id = (try { view.mpv.getPropertyInt("track-list/$i/id") } catch (_: Throwable) { null }) ?: -1
                        if (id == playbackPrimaryTrackId) {
                            val filename = (try { view.mpv.getPropertyString("track-list/$i/filename") } catch (_: Throwable) { null }) ?: ""
                            subtitleUsesGeneratedAss = loadedExternalSubtitles.any { it == filename || File(it).absolutePath == File(filename).absolutePath }
                            break
                        }
                    }
                    if ((try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) != playbackPrimaryTrackId) {
                        view.mpv.setPropertyInt("sid", playbackPrimaryTrackId)
                    }
                    subGuard.setPropertyBoolean("sub-visibility", true)
                    subGuard.setPropertyString("sub-ass", "yes")
                    subGuard.setPropertyDouble("sub-delay", currentSubtitleDelayMs / 1000.0)
                }

                if (secondaryTrackId <= 0) {
                    if ((try { view.mpv.getPropertyString("secondary-sid") } catch (_: Throwable) { null }) != "no") {
                        view.mpv.setPropertyString("secondary-sid", "no")
                    }
                } else {
                    // The secondary subtitle must show the user's edited copy (style edits / raw text edit) when the
                    // subtitle has one, exactly like the primary does: the UI id is the original track, mpv plays the derived one.
                    val playbackSecondaryTrackId = resolveAdvancedAssPlaybackId(secondaryTrackId)
                    val secondaryIsEditedCopy = playbackSecondaryTrackId != secondaryTrackId
                    if ((try { view.mpv.getPropertyInt("secondary-sid") } catch (_: Throwable) { null }) != playbackSecondaryTrackId) {
                        view.mpv.setPropertyInt("secondary-sid", playbackSecondaryTrackId)
                    }
                    // An ASS subtitle that may carry user edits but has no edited copy yet stays hidden until the secondary
                    // sync (right after this) has attached the copy: no flash of the unedited look.
                    val holdSecondary = advancedAssEnabled && advancedAssOverridesJson.isNotBlank() &&
                        !secondaryIsEditedCopy && isTrackNativeAssSsa(secondaryTrackId)
                    secondaryHeldForEdit = holdSecondary
                    subGuard.setPropertyBoolean("secondary-sub-visibility", !holdSecondary)
                    // An edited ASS/SSA copy has its styles baked in: libass must use them, not the global override
                    val secondaryOverride = if (secondaryIsEditedCopy && advancedAssEnabled && isTrackNativeAssSsa(secondaryTrackId)) false
                        else effectiveOverrideForTrack(secondaryTrackId)
                    subGuard.setPropertyString("secondary-sub-ass-override", if (secondaryOverride) "force" else "no")
                    try {
                        subGuard.setPropertyDouble("secondary-sub-pos", 10.0)
                    } catch (_: Throwable) {}
                    val secDelay = trackDelayMap[secondaryTrackId] ?: 0L
                    subGuard.setPropertyDouble("secondary-sub-delay", secDelay / 1000.0)
                }

                // _subtitleTracks already reflects the new primary/secondary selection (set at
                // the top of this function), so Override ASS/SSA and every Typography/Colors
                // value can now be recomputed correctly for whatever format the NEW primary
                // track actually is, instead of reusing the previous track's applied state.
                if (primaryTrackId > 0) {
                    reapplyAppearanceForTrack(view, primaryTrackId)
                    if (isTrackNativeAssSsa(primaryTrackId)) {
                        scheduleNativeAssSelectionRecovery(primaryTrackId, selectionGeneration)
                    }
                }

            }

            if (advancedAssEnabled || rawEditorEnabled || advancedAssBindings.isNotEmpty() || rawBindings.isNotEmpty()) scheduleAdvancedAssSync(0L)

            if (selectionGeneration == subtitleSelectionGeneration.get()) {
                _subtitleTracks.value = _subtitleTracks.value.map { track ->
                    track.copy(
                        isSelected = (primaryTrackId > 0 && track.id == primaryTrackId),
                        isSecondarySelected = (secondaryTrackId > 0 && track.id == secondaryTrackId)
                    )
                }
                nudgeRedrawIfPaused()
            }
        } catch (_: Throwable) {}
    }

    /**
     * Synchronizes a changed external subtitle source without unloading the active track.
     * The caller has already synchronized the canonical file; we only refresh the existing
     * matching MPV track. This method is intentionally serialized with the native lock so a
     * lifecycle release cannot race a libmpv property call.
     */
    /**
     * Compatibility overload for callers that identify an uploaded subtitle by its source
     * path/name instead of the current MPV track id. The track id is resolved first and the
     * existing id-based implementation remains the single native reload path.
     *
     * This overload intentionally does not add/select/remove any track; it only resolves the
     * already attached track and delegates to the safe implementation below.
     */
    fun reloadExternalSubtitleSource(
        filePath: String,
        originalName: String? = null,
        context: Context? = null,
        trackId: Int = 0
    ) {
        if (isReleased) return
        val resolvedId = if (trackId > 0) {
            trackId
        } else {
            val name = originalName?.trim().orEmpty()
            _subtitleTracks.value.firstOrNull { track ->
                track.isExternal && (
                    (!name.isBlank() && (track.originalFilename.equals(name, ignoreCase = true) || track.title.equals(name, ignoreCase = true))) ||
                    (!filePath.isBlank() && track.originalFilename.equals(File(filePath).name, ignoreCase = true))
                )
            }?.id ?: 0
        }
        if (resolvedId > 0) reloadExternalSubtitleSource(resolvedId)
    }

    fun reloadExternalSubtitleSource(trackId: Int) {
        if (isReleased || trackId <= 0) return
        withMpvLock(Unit) { view ->
            try {
                val playbackId = resolveAdvancedAssPlaybackId(trackId)
                val count = view.mpv.getPropertyInt("track-list/count") ?: 0
                var exists = false
                for (i in 0 until count) {
                    val id = view.mpv.getPropertyInt("track-list/$i/id") ?: -1
                    if (id == playbackId) { exists = true; break }
                }
                if (!exists) return@withMpvLock
                val wasSelected = (view.mpv.getPropertyInt("sid") ?: 0) == playbackId
                // sub-reload is only used here because the SOURCE FILE CONTENT changed. Normal
                // select/unselect never reaches this path. Keep the same sid across the reload.
                markSubtitleReload(); view.mpv.command("sub-reload")
                if (wasSelected) {
                    try { view.mpv.setPropertyInt("sid", playbackId) } catch (_: Throwable) {}
                    try { view.mpv.setPropertyBoolean("sub-visibility", true) } catch (_: Throwable) {}
                }
            } catch (_: Throwable) {}
        }
    }

    fun removeSubtitleTrack(trackId: Int) {
        try {
            val view = mpvView ?: return
            val trackToRemove = _subtitleTracks.value.firstOrNull { it.id == trackId }
            // If primary or secondary, reset sid
            val currentSid = try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { 0 }
            if (currentSid == trackId) {
                view.mpv.setPropertyString("sid", "no")
            }
            if (_secondarySubtitleTrackId.value == trackId) {
                _secondarySubtitleTrackId.value = 0
                view.mpv.setPropertyString("secondary-sid", "no")
            }
            try {
                view.mpv.command("sub-remove", trackId.toString())
            } catch (_: Throwable) {}
            _subtitleTracks.value = _subtitleTracks.value.filter { it.id != trackId }
            if (trackToRemove != null) {
                loadedExternalSubtitles.removeAll {
                    it == trackToRemove.originalFilename ||
                    it == trackToRemove.title ||
                    File(it).name == trackToRemove.originalFilename ||
                    File(it).name == trackToRemove.title
                }
            }
        } catch (_: Throwable) {}
    }

    fun removeAudioTrack(trackId: Int) {
        try {
            val view = mpvView ?: return
            val currentAid = try { view.mpv.getPropertyInt("aid") } catch (_: Throwable) { 0 }
            if (currentAid == trackId) {
                view.mpv.setPropertyString("aid", "no")
            }
            try {
                view.mpv.command("audio-remove", trackId.toString())
            } catch (_: Throwable) {}
            _audioTracks.value = _audioTracks.value.filter { it.id != trackId }
            val remaining = _audioTracks.value
            if (currentAid == trackId && remaining.isNotEmpty()) {
                setAudioTrack(remaining.first().id)
            }
        } catch (_: Throwable) {}
    }

    /**
     * Translates the selected subtitle without touching the original mpv track.
     * External files are read directly. MKV/Matroska embedded text tracks use the existing
     * EBML parser so ASS codec-private style information can be retained; other containers
     * fall back to Android's MediaExtractor text samples.
     */
    suspend fun translateSubtitleTrack(
        context: Context,
        trackId: Int,
        settings: AiFeaturesSettings,
        targetLanguageLabel: String,
        onProgress: (SubtitleTranslationService.TranslationProgress) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        val track = _subtitleTracks.value.firstOrNull { it.id == trackId }
            ?: return@withContext Result.failure(IllegalArgumentException("Subtitle track not found"))

        val sourceFile = subtitleTrackSourcePaths[trackId]?.let(::File)
        val videoFile = currentFilePath?.let(::File)
        val source = sourceFile ?: run {
            if (videoFile == null || !videoFile.exists()) {
                return@withContext Result.failure(IllegalStateException("Embedded subtitle source video is unavailable"))
            }
            extractEmbeddedSubtitleToTemp(context, videoFile, track)
                ?: return@withContext Result.failure(IllegalStateException("Could not extract the selected embedded subtitle track"))
        }

        val target = TranslateLanguages.ALL.firstOrNull { it.code == settings.translateLanguageCode }
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported target language"))

        val safeBase = source.nameWithoutExtension.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val targetDir = File(context.filesDir, "translated_subtitles")
        targetDir.mkdirs()
        val output = File(targetDir, "${safeBase}.${target.code.replace("-", "_")}.${source.extension.ifBlank { "srt" }}")

        val result = SubtitleTranslationService.translateFile(
            context = context,
            sourceFile = source,
            destinationFile = output,
            settings = settings,
            onProgress = onProgress
        ).getOrElse { return@withContext Result.failure(it) }

        SubtitleTranslationService.validateTranslatedSubtitle(source, result.file)
            .getOrElse { return@withContext Result.failure(it) }

        val originalTitle = track.title.ifBlank { "Subtitle $trackId" }
        val translatedTitle = "$originalTitle • ${target.label}"
        val newTrackId = addExternalSubtitle(
            filePath = result.file.absolutePath,
            context = context,
            originalName = translatedTitle,
            select = false
        ) ?: return@withContext Result.failure(IllegalStateException("Translated subtitle was generated but could not be loaded into the player"))

        Result.success(newTrackId)
    }

    private suspend fun extractEmbeddedSubtitleToTemp(
        context: Context,
        video: File,
        track: PlayerMediaTrack
    ): File? {
        val extension = video.extension.lowercase(Locale.US)
        val tempDir = File(context.cacheDir, "viaura_embedded_subtitle")
        tempDir.mkdirs()
        val out = File(tempDir, "track_${track.id}_${System.currentTimeMillis()}.srt")

        // Matroska extraction already understands ASS/SSA codec-private headers and event
        // payloads. Prefer it for MKV/MKA/WebM so positioning/styles survive translation.
        if (extension in setOf("mkv", "mka", "webm")) {
            return try {
                val (_, tracks, _) = MkvManagerEngine.parseMkvFile(context, Uri.fromFile(video))
                val match = tracks.filter { it.trackType == com.example.util.MkvTrackType.SUBTITLE }.minByOrNull { candidate ->
                    val idDistance = kotlin.math.abs(candidate.trackNumber - track.id.toLong())
                    val langPenalty = if (candidate.language.equals(track.language, true)) 0 else 1000
                    val namePenalty = if (candidate.name.equals(track.title, true)) 0 else 100
                    idDistance + langPenalty + namePenalty
                } ?: return null
                val content = MkvManagerEngine.extractSubtitleTrackToString(context, Uri.fromFile(video), match)
                if (content.isBlank()) null else {
                    val ext = when {
                        content.contains("[Script Info]", true) -> "ass"
                        content.trimStart().startsWith("WEBVTT", true) -> "vtt"
                        else -> "srt"
                    }
                    val realOut = File(tempDir, "track_${track.id}_${System.currentTimeMillis()}.$ext")
                    realOut.writeText(content, Charsets.UTF_8)
                    realOut
                }
            } catch (_: Throwable) {
                null
            }
        }

        return try {
            val extractor = MediaExtractor()
            extractor.setDataSource(video.absolutePath)
            val extractorIndex = (subtitleTrackExtractorIndices[track.id] ?: (track.id - 1)).coerceAtLeast(0)
            if (extractorIndex >= extractor.trackCount) {
                extractor.release()
                return null
            }
            extractor.selectTrack(extractorIndex)
            val format = extractor.getTrackFormat(extractorIndex)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (!mime.startsWith("text/") && !mime.startsWith("application/")) {
                extractor.release()
                return null
            }
            val sb = StringBuilder()
            var cueIndex = 1
            val durationUs = format.getLong(MediaFormat.KEY_DURATION, 0L)
            val buffer = java.nio.ByteBuffer.allocate(1024 * 1024)
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val startUs = extractor.sampleTime
                val sampleDurationUs = extractor.sampleTime.takeIf { it >= 0L }?.let {
                    if (durationUs > 0) durationUs else 3_000_000L
                } ?: 3_000_000L
                val bytes = ByteArray(size)
                buffer.rewind()
                buffer.get(bytes)
                val text = String(bytes, Charsets.UTF_8).trim()
                if (text.isNotBlank()) {
                    val start = formatSrtTime(startUs / 1000L)
                    val end = formatSrtTime((startUs + sampleDurationUs) / 1000L)
                    sb.append(cueIndex++).append('\n')
                        .append(start).append(" --> ").append(end).append('\n')
                        .append(text).append("\n\n")
                }
                if (!extractor.advance()) break
            }
            extractor.release()
            if (cueIndex == 1) null else {
                out.writeText(sb.toString(), Charsets.UTF_8)
                out
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun formatSrtTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val h = safe / 3_600_000L
        val m = (safe % 3_600_000L) / 60_000L
        val s = (safe % 60_000L) / 1_000L
        val milli = safe % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, milli)
    }

    /**
     * Subtitles on / off. Same path as a subtitle selection: the visible state changes at once, the libmpv work runs
     * in order on the background thread under the native lock, only values that really differ are written, and a
     * newer tap supersedes an older pending one - so rapid toggling never blocks the UI thread, never races with a
     * pending selection and never touches the video or audio.
     */
    fun setSubtitleVisibility(visible: Boolean) {
        val generation = subtitleSelectionGeneration.incrementAndGet()
        markSubtitleOp()
        val targetSid = lastActiveSubtitleTrackId
        try {
            if (!visible) {
                isSubtitleExplicitlyDisabled = true
                _subtitleTracks.value = _subtitleTracks.value.map { it.copy(isSelected = false) }
            } else {
                isSubtitleExplicitlyDisabled = false
                primarySubtitleDeselected = false
                if (targetSid > 0) {
                    _subtitleTracks.value = _subtitleTracks.value.map { it.copy(isSelected = (it.id == targetSid)) }
                }
            }
        } catch (_: Throwable) {}
        try {
            subtitleSelectExecutor.execute {
                if (isReleased || generation != subtitleSelectionGeneration.get()) return@execute
                withMpvLock(Unit) { view ->
                    try {
                        holdPreciseSeekForTrackSwitch()
                        val subGuard = SubtitlePropGuard(view)
                        if (!visible) {
                            subGuard.setPropertyBoolean("sub-visibility", false)
                            if ((try { view.mpv.getPropertyString("sid") } catch (_: Throwable) { null }) != "no") {
                                view.mpv.setPropertyString("sid", "no")
                            }
                        } else {
                            subGuard.setPropertyBoolean("sub-visibility", true)
                            if (targetSid > 0 &&
                                (try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }) != targetSid
                            ) {
                                view.mpv.setPropertyInt("sid", targetSid)
                            }
                        }
                        Unit
                    } catch (_: Throwable) {}
                }
                nudgeRedrawIfPaused()
            }
        } catch (_: Throwable) {}
    }

    /** Track id mpv assigned to the external subtitle loaded from [path], or 0 if not listed (yet). */
    private fun findExternalTrackIdByPath(view: VideoPlayerMpvView, path: String): Int =
        withMpvLock(0) { findExternalTrackIdByPathUnlocked(view, path) }

    private fun findExternalTrackIdByPathUnlocked(view: VideoPlayerMpvView, path: String): Int {
        val target = File(path).absolutePath
        val targetName = File(path).name
        val count = try { view.mpv.getPropertyInt("track-list/count") ?: 0 } catch (_: Throwable) { 0 }
        for (i in 0 until count) {
            if ((try { view.mpv.getPropertyString("track-list/$i/type") } catch (_: Throwable) { "" }) != "sub") continue
            val ext = try {
                view.mpv.getPropertyString("track-list/$i/external-filename")
                    ?: view.mpv.getPropertyString("track-list/$i/filename") ?: ""
            } catch (_: Throwable) { "" }
            if (ext.isBlank()) continue
            val normalized = if (ext.startsWith("file://")) Uri.parse(ext).path ?: ext else ext
            if (normalized == target || File(normalized).name.equals(targetName, ignoreCase = true)) {
                return try { view.mpv.getPropertyInt("track-list/$i/id") ?: 0 } catch (_: Throwable) { 0 }
            }
        }
        return 0
    }

    /**
     * Right after `sub-add` mpv can take a few frames to list the new external track. Waiting for
     * it here (briefly, never on the main thread) means the Uploaded Subtitles list and the
     * returned track id are correct the moment the file is touched, instead of showing the old
     * list / returning the previous track's id. If it is still late, a short background watcher
     * refreshes the list as soon as the track appears.
     */
    /** Ids of every subtitle track mpv lists right now. */
    private fun currentSubtitleTrackIds(view: VideoPlayerMpvView): Set<Int> =
        withMpvLock(emptySet()) { currentSubtitleTrackIdsUnlocked(view) }

    private fun currentSubtitleTrackIdsUnlocked(view: VideoPlayerMpvView): Set<Int> {
        val out = HashSet<Int>()
        val count = try { view.mpv.getPropertyInt("track-list/count") ?: 0 } catch (_: Throwable) { 0 }
        for (i in 0 until count) {
            if ((try { view.mpv.getPropertyString("track-list/$i/type") } catch (_: Throwable) { "" }) != "sub") continue
            val id = try { view.mpv.getPropertyInt("track-list/$i/id") ?: 0 } catch (_: Throwable) { 0 }
            if (id > 0) out.add(id)
        }
        return out
    }

    /** The newest subtitle track that was not listed before `sub-add` (used when mpv reports another file name than we passed). */
    private fun findNewSubtitleTrackId(view: VideoPlayerMpvView, before: Set<Int>): Int =
        currentSubtitleTrackIds(view).filter { it !in before }.maxOrNull() ?: 0

    /** Off the main thread: waits (up to [maxMs]) until mpv has opened the media, because `sub-add` fails before that. */
    private fun waitForMediaLoaded(view: VideoPlayerMpvView, maxMs: Long) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return
        val end = System.currentTimeMillis() + maxMs
        while (System.currentTimeMillis() < end) {
            if (isReleased) return
            val loaded = withMpvLock(false) { try { !view.mpv.getPropertyString("path").isNullOrBlank() && (view.mpv.getPropertyInt("track-list/count") ?: 0) > 0 } catch (_: Throwable) { false } }
            if (loaded) return
            try { Thread.sleep(100L) } catch (_: InterruptedException) { return }
        }
    }

    /**
     * Right after `sub-add` mpv can take a while to list the new external track (a stream that is still opening, a big
     * file). Waiting for it here (up to ~4 s, never on the main thread) means the Uploaded Subtitles list and the
     * returned track id are the new track's, not the previous track's. The track is found by its file name, or - when
     * mpv reports another name - as the one new subtitle track that was not there before. If it is still late, a short
     * background watcher refreshes the list as soon as the track appears.
     */
    private fun awaitAddedExternalTrack(view: VideoPlayerMpvView, path: String, before: Set<Int> = emptySet()): Int {
        val onMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
        val attempts = if (onMain) 1 else 160
        for (attempt in 0 until attempts) {
            val id = findExternalTrackIdByPath(view, path).takeIf { it > 0 } ?: findNewSubtitleTrackId(view, before)
            if (id > 0) {
                refreshTracksAndChapters()
                return id
            }
            if (!onMain) { try { Thread.sleep(25L) } catch (_: InterruptedException) { break } }
        }
        refreshTracksAndChapters()
        playerScope.launch {
            repeat(80) {
                if (isReleased) return@launch
                delay(100L)
                val found = try {
                    findExternalTrackIdByPath(view, path).takeIf { it > 0 } ?: findNewSubtitleTrackId(view, before)
                } catch (_: Throwable) { 0 }
                if (found > 0) {
                    refreshTracksAndChapters()
                    return@launch
                }
            }
        }
        return 0
    }

    fun addExternalSubtitle(filePath: String, context: Context? = null, originalName: String? = null, select: Boolean = true): Int? {
        try {
            val view = mpvView ?: return null
            val isStream = filePath.startsWith("http://") || filePath.startsWith("https://")
            val file = if (!isStream) File(filePath) else null
            if (!isStream && (file == null || !file.exists() || file.length() == 0L)) return null

            val origTitle = originalName?.ifBlank { null } ?: file?.name ?: "Online Subtitle"
            val origBase = if (origTitle.contains('.')) origTitle.substringBeforeLast('.') else origTitle

            // Prevent duplicate subtitle tracks: if a track with matching name or path is already loaded, reuse or replace it
            val existingTrack = _subtitleTracks.value.firstOrNull { track ->
                // An embedded track that merely shares a name must never be replaced/removed by an upload.
                if (!track.isExternal && !isBuiltInSubtitleName(track.title)) return@firstOrNull false
                val tName = (if (track.originalFilename.isNotBlank()) track.originalFilename else track.title).trim()
                val tBase = if (tName.contains('.')) tName.substringBeforeLast('.') else tName
                tName.equals(origTitle, ignoreCase = true) ||
                tBase.equals(origBase, ignoreCase = true) ||
                (subtitleTrackSourcePaths[track.id]?.let { p ->
                    p == filePath || File(p).name.equals(origTitle, ignoreCase = true) ||
                    File(p).nameWithoutExtension.equals(origBase, ignoreCase = true)
                } == true) ||
                loadedExternalSubtitles.any {
                    it == filePath || File(it).name.equals(origTitle, ignoreCase = true) ||
                    File(it).nameWithoutExtension.equals(origBase, ignoreCase = true)
                }
            }

            if (existingTrack != null) {
                val existingSource = subtitleTrackSourcePaths[existingTrack.id]
                val isSameFile = existingSource == filePath || loadedExternalSubtitles.contains(filePath) ||
                    (file != null && existingSource != null && File(existingSource).name.equals(file.name, ignoreCase = true))
                if (isSameFile) {
                    if (select) {
                        setSubtitleTrack(existingTrack.id)
                        setSubtitleVisibility(true)
                    }
                    return existingTrack.id
                } else {
                    // If user is adding a new file that replaces the previous one with the same name, remove the old one first
                    removeSubtitleTrack(existingTrack.id)
                }
            }

            externalSubtitlesMap[filePath] = origTitle
            if (file != null) {
                externalSubtitlesMap[file.name] = origTitle
                externalSubtitlesMap[file.nameWithoutExtension] = origTitle
            }

            if (isStream) {
                if (!loadedExternalSubtitles.contains(filePath)) {
                    loadedExternalSubtitles.add(filePath)
                }
                isSubtitleExplicitlyDisabled = false
                primarySubtitleDeselected = false
                val streamGuard = SubtitlePropGuard(view)
                streamGuard.setPropertyBoolean("sub-visibility", true)
                streamGuard.setPropertyString("sub-ass", "yes")
                view.mpv.command("sub-add", filePath, if (select) "select" else "auto", origTitle)
                refreshTracksAndChapters()
                val activeSid = try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }
                    ?: _subtitleTracks.value.firstOrNull { it.originalFilename == origTitle || it.title == origTitle }?.id
                    ?: _subtitleTracks.value.lastOrNull()?.id
                if (select && activeSid != null && activeSid > 0) {
                    lastActiveSubtitleTrackId = activeSid
                    return activeSid
                }
                return _subtitleTracks.value.lastOrNull()?.id
            }

            val ctx = context ?: view.context

            // Sync fonts with currently playing video and any embedded attachments synchronously
            val fontsDir = SubtitleFontManager.syncFonts(ctx, currentFilePath ?: file?.parentFile?.absolutePath)
            try {
                val count = view.mpv.getPropertyInt("track-list/count") ?: 0
                for (i in 0 until count) {
                    val type = view.mpv.getPropertyString("track-list/$i/type") ?: ""
                    val title = view.mpv.getPropertyString("track-list/$i/title") ?: ""
                    val filename = view.mpv.getPropertyString("track-list/$i/filename") ?: ""
                    if (type.equals("attachment", ignoreCase = true) ||
                        title.endsWith(".ttf", ignoreCase = true) || title.endsWith(".otf", ignoreCase = true) ||
                        filename.endsWith(".ttf", ignoreCase = true) || filename.endsWith(".otf", ignoreCase = true)
                    ) {
                        if (title.isNotBlank()) SubtitleFontManager.registerVideoEmbeddedFont(title)
                        if (filename.isNotBlank()) SubtitleFontManager.registerVideoEmbeddedFont(filename)
                    }
                }
            } catch (_: Throwable) {}

            val localFile = file ?: return null
            val isNativeAss = localFile.extension.equals("ass", ignoreCase = true) || localFile.extension.equals("ssa", ignoreCase = true)
            val pathToAdd = UniversalSubtitleEngine.prepareSubtitleForPlayback(
                context = ctx,
                file = localFile,
                videoFps = _estimatedFps.value.takeIf { it > 0.0 } ?: 24.0,
                videoPath = currentFilePath
            )
            // Only our own converted text subtitles are considered generated ASS.
            // Native ASS/SSA is kept completely untouched until the user enables override.
            subtitleUsesGeneratedAss = !isNativeAss && File(pathToAdd).extension.equals("ass", ignoreCase = true)

            preparedSubtitleSources[File(pathToAdd).absolutePath] = localFile
            externalSubtitlesMap[pathToAdd] = origTitle
            externalSubtitlesMap[File(pathToAdd).name] = origTitle
            externalSubtitlesMap[File(pathToAdd).nameWithoutExtension] = origTitle

            if (!loadedExternalSubtitles.contains(pathToAdd)) {
                loadedExternalSubtitles.add(pathToAdd)
            }

            isSubtitleExplicitlyDisabled = false

            primarySubtitleDeselected = false
            // Same-value subtitle option writes make libass rebuild its renderer/fonts on mpv's core thread
            // (audio cut / silence while a subtitle is added), so only changed values are written.
            val addGuard = SubtitlePropGuard(view)
            addGuard.setPropertyString("sub-fonts-dir", fontsDir.absolutePath)
            addGuard.setPropertyBoolean("embeddedfonts", true)
            addGuard.setPropertyBoolean("sub-visibility", true)
            addGuard.setPropertyString("sub-ass", "yes")
            addGuard.setPropertyString("sub-ass-override", if (subtitleOverrideAssSsa) "force" else "no")
            addGuard.setPropertyString("sub-use-margins", "yes")
            if (!subtitleOverrideAssSsa) {
                addGuard.setPropertyString("sub-ass-force-style", "")
            }
            // Native ASS/SSA must reach libass with its own script intact.  Keep the override
            // mode neutral during the initial attach; the user's explicit override preference is
            // re-applied only after the real track id has been discovered.
            if (isNativeAss) {
                addGuard.setPropertyString("sub-ass-override", "no")
                addGuard.setPropertyString("sub-ass-force-style", "")
            }
            // a subtitle added while the video is still opening (streams) would be refused by mpv: wait for the media first
            waitForMediaLoaded(view, 6_000L)
            val tracksBefore = currentSubtitleTrackIds(view)
            view.mpv.command("sub-add", pathToAdd, if (select) "select" else "auto")
            var addedTrackId = awaitAddedExternalTrack(view, pathToAdd, tracksBefore)
            if (addedTrackId <= 0 && android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
                // mpv did not list it (e.g. it dropped the command): add it once more
                waitForMediaLoaded(view, 3_000L)
                view.mpv.command("sub-add", pathToAdd, if (select) "select" else "auto")
                addedTrackId = awaitAddedExternalTrack(view, pathToAdd, tracksBefore)
            }

            // The track mpv just created is THE answer; `sid` may still be the previous track's id
            // for a moment, which used to make the new upload look "not loaded".
            val activeSid = (if (addedTrackId > 0) addedTrackId else null)
                ?: try { view.mpv.getPropertyInt("sid") } catch (_: Throwable) { null }
                ?: _subtitleTracks.value.firstOrNull {
                    it.isExternal && (
                        it.originalFilename.equals(origTitle, ignoreCase = true) ||
                        it.title.equals(origTitle, ignoreCase = true)
                    )
                }?.id
                ?: _subtitleTracks.value.lastOrNull()?.id
            if (select && activeSid != null && activeSid > 0) {
                lastActiveSubtitleTrackId = activeSid
                setSubtitleTrack(activeSid)
                return activeSid
            }
            if (!select && addedTrackId > 0) return addedTrackId
            // MPV may expose a newly attached external track a few frames after `sub-add`.
            // The command already requests `select`; the recovery pass below catches the late
            // track-list update without making the UI wait synchronously.
            if (select && isNativeAss) {
                val generation = subtitleSelectionGeneration.incrementAndGet()
                playerScope.launch {
                    repeat(24) { attempt ->
                        if (isReleased || generation != subtitleSelectionGeneration.get()) return@launch
                        val resolvedId = withMpvLock(0) { v ->
                            val count = try { v.mpv.getPropertyInt("track-list/count") ?: 0 } catch (_: Throwable) { 0 }
                            var found = 0
                            for (i in 0 until count) {
                                if ((try { v.mpv.getPropertyString("track-list/$i/type") } catch (_: Throwable) { "" }) != "sub") continue
                                val ext = try { v.mpv.getPropertyString("track-list/$i/external-filename") ?: v.mpv.getPropertyString("track-list/$i/filename") ?: "" } catch (_: Throwable) { "" }
                                val normalized = if (ext.startsWith("file://")) Uri.parse(ext).path ?: ext else ext
                                if (normalized == File(pathToAdd).absolutePath || File(normalized).name.equals(File(pathToAdd).name, ignoreCase = true)) {
                                    found = try { v.mpv.getPropertyInt("track-list/$i/id") ?: 0 } catch (_: Throwable) { 0 }
                                    break
                                }
                            }
                            if (found > 0) {
                                try { v.mpv.setPropertyInt("sid", found) } catch (_: Throwable) {}
                                try { v.mpv.setPropertyBoolean("sub-visibility", true) } catch (_: Throwable) {}
                                try { v.mpv.setPropertyString("sub-ass", "yes") } catch (_: Throwable) {}
                                try { v.mpv.setPropertyString("sub-ass-override", "no") } catch (_: Throwable) {}
                                try { markSubtitleReload(); v.mpv.command("sub-reload") } catch (_: Throwable) {}
                            }
                            found
                        }
                        if (resolvedId > 0) {
                            lastActiveSubtitleTrackId = resolvedId
                            refreshTracksAndChapters()
                            return@launch
                        }
                        delay(if (attempt < 4) 35L else 75L)
                    }
                }
            }
            return _subtitleTracks.value.lastOrNull()?.id
        } catch (_: Throwable) {
            return null
        }
    }

    fun addExternalAudio(
        filePath: String,
        originalName: String? = null,
        language: String? = null,
        select: Boolean = false
    ): Int? {
        try {
            val view = mpvView ?: return null
            val isStream = filePath.startsWith("http://") || filePath.startsWith("https://")
            val file = if (!isStream) File(filePath) else null
            if (!isStream && (file == null || !file.exists() || file.length() == 0L)) return null
            val origTitle = originalName?.ifBlank { null } ?: file?.name ?: "Online Audio"
            externalAudiosMap[filePath] = origTitle
            if (!language.isNullOrBlank()) {
                externalAudiosLangMap[filePath] = language
            }
            if (file != null) {
                externalAudiosMap[file.name] = origTitle
                externalAudiosMap[file.nameWithoutExtension] = origTitle
                if (!language.isNullOrBlank()) {
                    externalAudiosLangMap[file.name] = language
                    externalAudiosLangMap[file.nameWithoutExtension] = language
                }
            }
            if (!loadedExternalAudios.contains(filePath)) {
                loadedExternalAudios.add(filePath)
            }
            val flag = if (select) "select" else "auto"
            val audioTarget = proxied(filePath)
            if (!language.isNullOrBlank()) {
                view.mpv.command("audio-add", audioTarget, flag, origTitle, language)
            } else {
                view.mpv.command("audio-add", audioTarget, flag, origTitle)
            }
            refreshTracksAndChapters()

            val activeAid = try { view.mpv.getPropertyInt("aid") } catch (_: Throwable) { null }
                ?: _audioTracks.value.firstOrNull { it.originalFilename == origTitle || it.title == origTitle }?.id
                ?: _audioTracks.value.lastOrNull()?.id
            if (activeAid != null && activeAid > 0) {
                return activeAid
            }
            return _audioTracks.value.lastOrNull()?.id
        } catch (_: Throwable) {
            return null
        }
    }

    fun seekToChapter(chapter: PlayerVideoChapter) {
        seekTo(chapter.timeMs)
    }

    fun clearError() {
        _errorMessage.value = null
    }

    /**
     * Switching to another server / quality of a provider stream: the new link starts with a clean slate (direct
     * connection first, full retry budget, no "could not be played" state left from the previous server).
     */
    fun resetStreamRoute(url: String) {
        try {
            android.net.Uri.parse(url).host?.lowercase()?.let { streamHostUsesProxy.remove(it) }
        } catch (_: Throwable) {}
        onlineLoadRetries = 0
        directStreamErrorShown = false
        _errorMessage.value = null
    }

    fun release() {
        // Idempotent: this can now be called eagerly on back-press AND again from the
        // Compose onDispose safety net. Without this guard the second call could destroy
        // an already-destroyed native surface.
        if (isReleased) return
        val viewToDestroy: VideoPlayerMpvView? = synchronized(releaseGuard) {
            if (isReleased) return
            isReleased = true
            val v = mpvView
            mpvView = null
            v
        }
        // Everything below is non-blocking on purpose: release() runs on the UI thread when the
        // user presses back. Destroying mpv (and waiting for the native lock) used to happen right
        // here, so leaving and re-opening a video quickly could freeze the app until restart when
        // mpv was still busy opening the file. The slow native teardown now runs on a dedicated
        // background thread, one at a time, in order.
        // Jobs that may be inside a native mpv call right now: the teardown thread waits for them (below) before it
        // destroys the handle, otherwise mpv_get_property runs on a freed mpv_handle and the app crashes natively.
        val inFlightJobs: List<Job> = listOfNotNull(
            pollingJob,
            advancedAssJob,
            playerScope.coroutineContext[Job]
        )
        pollingJob?.cancel()
        pollingJob = null
        advancedAssJob?.cancel()
        GoogleFontsManager.removeListener(googleFontsListener)
        try {
            playerScope.cancel()
        } catch (_: Throwable) {}
        AppStorageManager.setActivePlaybackPath(null)
        if (viewToDestroy == null) return
        nativeReleaseExecutor.execute {
            // Let every cancelled coroutine leave its current mpv call first (bounded wait, never blocks the UI thread).
            try {
                kotlinx.coroutines.runBlocking {
                    kotlinx.coroutines.withTimeoutOrNull(3000L) { inFlightJobs.forEach { it.join() } }
                }
            } catch (_: Throwable) {}
            // Take the native lock so no Advanced ASS sync is inside an mpv call while we destroy it.
            synchronized(advancedAssNativeLock) {
                try {
                    try {
                        viewToDestroy.mpv.setPropertyBoolean("pause", true)
                    } catch (_: Throwable) {}
                    viewToDestroy.destroy()
                    try { viewToDestroy.releaseOutput() } catch (_: Throwable) {}
                } catch (t: Throwable) {
                    t.printStackTrace()
                }
            }
        }
    }
}

// Single background thread that performs the slow native mpv teardown (see release()).
private val nativeReleaseExecutor: java.util.concurrent.ExecutorService =
    java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "viaura-mpv-release").apply { isDaemon = true }
    }

private fun formatPlaybackTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val hours = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hours > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

// Coalesces rapid edits (typing digits, dragging the colour wheel) into ONE script reload.
private const val ADVANCED_ASS_DEBOUNCE_MS = 280L
private const val ADVANCED_ASS_CACHE_DIR = "viaura_adv_ass"
private const val RAW_SUBTITLE_CACHE_DIR = "viaura_raw_sub_edit"
private const val RAW_PREVIEW_DEBOUNCE_MS = 120L
