package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.VolumeShaper
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.ui.screens.AudioTrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.util.AudioPlaybackHistoryManager


/**
 * Hardware audio effects (EQ/Bass/Virtualizer/Loudness), audio focus, VolumeShaper fading, speed & progress polling for [AudioPlaybackManager].
 * Feature: Audio playback queue engine (`AudioPlaybackManager`).
 * Entry point: `audio/AudioQueuePlaybackCore.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
internal fun AudioPlaybackManager.hasActiveEqualizerBands(): Boolean =
    isEqEnabled && (
        if (eqUse10Band) eqGains10.any { it != 0f }
        else (eqGain60 != 0f || eqGain230 != 0f || eqGain910 != 0f || eqGain3600 != 0f || eqGain14000 != 0f)
    )

internal fun AudioPlaybackManager.hasActiveBassBoost(): Boolean =
    isEqEnabled && (eqVolumeBoostDb > 0.05f)

internal fun AudioPlaybackManager.setupAudioEffects(sessionId: Int) {
    // Detach any lingering effect refs (old retiring effects are released cleanly after audio settles).
    try { smartAudioSessionDsp.release() } catch (_: Exception) {}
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
internal fun AudioPlaybackManager.ensureAudioEffectsCreated(sessionId: Int) {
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
internal fun AudioPlaybackManager.releaseAudioEffects() {
    fxAppliedEqKey = null
    fxAppliedBassKey = null
    fxAppliedLoudnessKey = null
    fxAppliedVirtKey = null
    activeAudioSessionId = 0
    runCatching { activeVolumeShaper?.close() }
    activeVolumeShaper = null
    try { smartAudioSessionDsp.release() } catch (_: Exception) {}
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

internal fun AudioPlaybackManager.applyAudioFxImmediately() {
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
            if (fxAppliedBassKey != "off") {
                fxAppliedBassKey = "off"
                bb.enabled = false
            }
        }
    } catch (_: Exception) {}

    try {
        loudnessEnhancer?.let { le ->
            if (fxAppliedLoudnessKey != "off") {
                fxAppliedLoudnessKey = "off"
                le.enabled = false
            }
        }
    } catch (_: Exception) {}

    val boostActiveDb = if (isEqEnabled) eqVolumeBoostDb.coerceIn(0f, 10f) else 0f
    val maxEqPosDb = if (isEqEnabled) {
        val gains = if (eqUse10Band) eqGains10 else floatArrayOf(eqGain60, eqGain230, eqGain910, eqGain3600, eqGain14000)
        gains.maxOrNull()?.coerceAtLeast(0f) ?: 0f
    } else 0f
    smartAudioSessionDsp.attachAndApply(
        sessionId = activeAudioSessionId,
        boostDb = boostActiveDb,
        drc = boostActiveDb > 1.5f,
        normalization = boostActiveDb > 0.05f,
        nightMode = false,
        maxPositiveEqDb = maxEqPosDb,
        limiterOnly = false
    )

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

internal fun AudioPlaybackManager.handleOnlineStreamStall(context: Context?, track: AudioTrackItem, pos: Long) {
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

internal fun AudioPlaybackManager.startProgressTracker() {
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

internal fun AudioPlaybackManager.stopProgressTracker() {
    progressJob?.cancel()
    progressJob = null
}

internal fun AudioPlaybackManager.handleAudioFocusChange(focusChange: Int) {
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

internal fun AudioPlaybackManager.fadeInPlayer(player: MediaPlayer, durationMs: Long = 140L, preWaitMs: Long = 48L) {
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
internal fun AudioPlaybackManager.retireCurrentPlayer(fadeDurationMs: Long = 0L) {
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

    try { smartAudioSessionDsp.release() } catch (_: Exception) {}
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
internal fun AudioPlaybackManager.fadeOutAndRelease(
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

internal fun AudioPlaybackManager.targetOutputVolume(): Float {
    // Always clamp MediaPlayer.setVolume to [0f, 1f] so HAL/offload mixers never clip on > 1f volume;
    // gain boost is handled cleanly by LoudnessEnhancer + BassBoost on the session.
    val limitScale = (_audioVolumeLimit.value / 100f).coerceIn(0.05f, 1.0f)
    val scaled = if (duckedForFocus) limitScale * 0.2f else limitScale
    return scaled.coerceIn(0f, 1f)
}

/** Moves the volume to the wanted level in small steps (no jump = no click) when another app starts / stops its sound. */
internal fun AudioPlaybackManager.rampOutputVolume(durationMs: Long) {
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
internal fun AudioPlaybackManager.applyOutputVolume() {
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

internal fun AudioPlaybackManager.applySpeedTo(player: MediaPlayer, speed: Float) {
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

internal fun AudioPlaybackManager.requestAudioFocus() {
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

internal fun AudioPlaybackManager.abandonAudioFocus() {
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
