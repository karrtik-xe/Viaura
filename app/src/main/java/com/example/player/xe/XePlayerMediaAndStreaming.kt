package com.example.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import com.example.ui.state.HwAccelMode
import com.example.util.NetworkBypass
import com.example.util.StreamRequestOptions
import io.github.xe.AssExtractorsFactory
import io.github.xe.AssHandler
import io.github.xe.AssRenderersFactory
import io.github.xe.AssSubtitleParserFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val XE_TAG = "ViauraXeEngine"

/**
 * ExoPlayer creation, DataSource (OkHttp + DoH/AntiDPI proxy + fd://), media loading,
 * separate online audio merging, HLS bitrate control, proxy retry, and polling loop.
 * Feature: Media3 Xe Engine. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

@OptIn(UnstableApi::class)
private class PassthroughGuardedAudioSink(
    private val delegate: AudioSink,
    private val passthroughEnabled: Boolean,
    private val allowedFormats: Set<String>
) : ForwardingAudioSink(delegate) {
    private fun isFormatAllowed(format: Format): Boolean {
        val mime = format.sampleMimeType.orEmpty().lowercase()
        if (mime.isBlank() || mime == MimeTypes.AUDIO_RAW.lowercase()) return true
        if (!passthroughEnabled) return false
        val key = when (mime) {
            MimeTypes.AUDIO_AC3.lowercase() -> "ac3"
            MimeTypes.AUDIO_E_AC3.lowercase(), MimeTypes.AUDIO_E_AC3_JOC.lowercase() -> "eac3"
            MimeTypes.AUDIO_DTS.lowercase() -> "dts"
            MimeTypes.AUDIO_DTS_HD.lowercase(), MimeTypes.AUDIO_DTS_X.lowercase() -> "dts-hd"
            MimeTypes.AUDIO_TRUEHD.lowercase() -> "truehd"
            else -> return false
        }
        return allowedFormats.contains(key) || (key == "dts-hd" && allowedFormats.contains("dts"))
    }

    override fun supportsFormat(format: Format): Boolean =
        isFormatAllowed(format) && delegate.supportsFormat(format)

    override fun getFormatSupport(format: Format): Int =
        if (!isFormatAllowed(format)) AudioSink.SINK_FORMAT_UNSUPPORTED else delegate.getFormatSupport(format)
}

@OptIn(UnstableApi::class)
private class ViauraRenderersFactory(
    context: Context,
    handler: AssHandler,
    policy: DecoderPolicy,
    private val audioProcessor: SmartAudioBoosterProcessor,
    private val passthroughEnabled: Boolean,
    passthroughFormats: String
) : AssRenderersFactory(context, handler) {
    private val allowedFormats: Set<String> = passthroughFormats
        .split(',')
        .map { it.trim().lowercase() }
        .filter { it.isNotBlank() }
        .toSet()

    init {
        setEnableDecoderFallback(true)
        // all device decoders (HW first, SW first if the user chose so); decoders that already failed are skipped
        setMediaCodecSelector(buildViauraCodecSelector(policy))
        if (policy.syncCodecQueueing) forceDisableMediaCodecAsynchronousQueueing()
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val builder = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        if (!passthroughEnabled) {
            builder.setAudioProcessors(arrayOf(audioProcessor))
        }
        return PassthroughGuardedAudioSink(builder.build(), passthroughEnabled, allowedFormats)
    }
}

@OptIn(UnstableApi::class)
private class FdDataSource : BaseDataSource(false) {
    private var pfd: ParcelFileDescriptor? = null
    private var fis: FileInputStream? = null
    private var uri: Uri? = null
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val fdNum = dataSpec.uri.toString().removePrefix("fd://").substringBefore('/').toIntOrNull()
            ?: throw IOException("Invalid fd URI: ${dataSpec.uri}")
        try {
            val dup = ParcelFileDescriptor.fromFd(fdNum)
            pfd = dup
            val stream = FileInputStream(dup.fileDescriptor)
            fis = stream
            val channel = stream.channel
            val totalSize = try { channel.size() } catch (_: Throwable) { -1L }
            if (dataSpec.position > 0L) {
                channel.position(dataSpec.position)
            }
            bytesRemaining = when {
                dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
                totalSize > 0L -> (totalSize - dataSpec.position).coerceAtLeast(0L)
                else -> C.LENGTH_UNSET.toLong()
            }
            opened = true
            transferStarted(dataSpec)
            return bytesRemaining
        } catch (t: Throwable) {
            close()
            throw IOException("Failed to open fd://$fdNum", t)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val stream = fis ?: return C.RESULT_END_OF_INPUT
        val toRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), bytesRemaining).toInt()
        val readCount = stream.read(buffer, offset, toRead)
        if (readCount <= 0) return C.RESULT_END_OF_INPUT
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= readCount
        }
        bytesTransferred(readCount)
        return readCount
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try { fis?.close() } catch (_: Throwable) {}
        try { pfd?.close() } catch (_: Throwable) {}
        fis = null
        pfd = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.ensureExoPlayerCreated(view: VideoPlayerEngineView) {
    if (exoPlayer != null) return
    val appCtx = view.context.applicationContext
    val policy = decoderPolicy
    policy.preferSoftware = !smartAutoDecoder && currentHwMode == HwAccelMode.DISABLE
    val renderersFactory = ViauraRenderersFactory(
        appCtx,
        view.primaryAssHandler,
        policy,
        smartAudioProcessor,
        audioPassthroughEnabled && !audioPassthroughFailedForMedia,
        audioPassthroughFormats
    )

    val loadControlBuilder = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            if (onlineStreamMode || directStreamMode) 25_000 else 15_000,
            if (onlineStreamMode || directStreamMode) 90_000 else 45_000,
            if (providerVodMode) 2_500 else if (onlineStreamMode || directStreamMode) 600 else 150,
            if (providerVodMode) 5_000 else if (onlineStreamMode || directStreamMode) 1_200 else 300
        )
    if (!onlineStreamMode && !directStreamMode) {
        loadControlBuilder.setTargetBufferBytes(64 * 1024 * 1024)
    }
    val loadControl = loadControlBuilder.build()

    installDamagedRangeListener(view.primaryAssHandler)
    val extractorsFactory = if (localFallbackStage >= 2) {
        DefaultExtractorsFactory()
            .setSubtitleParserFactory(AssSubtitleParserFactory())
            .setMatroskaExtractorFlags(androidx.media3.extractor.mkv.MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES)
    } else {
        AssExtractorsFactory(view.primaryAssHandler, disableSeekForCues = localFallbackStage >= 1)
    }

    val mediaSourceFactory = DefaultMediaSourceFactory(
        buildDataSourceFactory(appCtx, currentFilePath),
        extractorsFactory
    )

    val player = ExoPlayer.Builder(appCtx, renderersFactory)
        .setMediaSourceFactory(mediaSourceFactory)
        .setLoadControl(loadControl)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    if (policy.disabledTrackTypes.isNotEmpty()) {
        val tsp = player.trackSelectionParameters.buildUpon()
        policy.disabledTrackTypes.forEach { tsp.setTrackTypeDisabled(it, true) }
        player.trackSelectionParameters = tsp.build()
    }

    view.primaryAssHandler.player = player
    view.secondaryAssHandler.player = player
    view.primaryAssHandler.onAssTrackDetected = {
        mainHandler.post {
            if (!isReleased) syncSubtitleRenderersVisibility()
        }
    }

    player.addListener(object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isReleased) return
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    val path = currentFilePath.orEmpty()
                    val isRemote = path.startsWith("http://", true) || path.startsWith("https://", true)
                    val isLocalMedia = !onlineStreamMode && !directStreamMode && !archiveStreamMode && !isRemote
                    val suppressLocalSpinner = isLocalMedia && mediaReady && !recovery.isInUserSeekWindow()
                    if (!suppressLocalSpinner) {
                        _isBuffering.value = true
                    }
                    if (lastBufferingStartedAt == 0L) lastBufferingStartedAt = System.currentTimeMillis()
                    rebufferTimes.add(System.currentTimeMillis())
                }
                Player.STATE_READY -> {
                    _isBuffering.value = false
                    lastBufferingStartedAt = 0L
                    mediaReady = true
                    directStreamStarted = true
                    isResumeSeekVerified = true
                    val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                    if (dur > 0L) _durationMs.value = dur
                    _isLiveStream.value = player.isCurrentMediaItemLive
                    applyFrameRateHintForCurrentVideo()
                    refreshTracksAndChaptersImpl()
                    attachAudioEffectsSession(player.audioSessionId)
                    if (player.currentTracks.groups.none { it.type == C.TRACK_TYPE_VIDEO }) {
                        _hasRenderedFirstFrame.value = true
                        _isInitialStreamLoading.value = false
                    } else if (_hasRenderedFirstFrame.value) {
                        _isInitialStreamLoading.value = false
                    }
                }
                Player.STATE_ENDED -> {
                    val path = currentFilePath.orEmpty()
                    val isRemote = isRemoteHttpUrl(path)
                    val zeroFrames = (recovery.frameCounter.get() - recovery.framesAtLoad) <= 0L
                    if (!isRemote && !onlineStreamMode && !directStreamMode && !archiveStreamMode &&
                        (!mediaReady || (player.currentPosition < 1_000L && zeroFrames)) &&
                        localFallbackStage < 2 && path.isNotBlank()
                    ) {
                        localFallbackStage++
                        Log.w(XE_TAG, "Premature STATE_ENDED at 0ms (corrupt tail/cues); retrying with stage=$localFallbackStage")
                        reloadPlayerAt(lastLoadStartMs.coerceAtLeast(0L), rebuildPlayer = true, play = _playWhenReady.value)
                    } else {
                        _isBuffering.value = false
                        _isInitialStreamLoading.value = false
                        _isPlaying.value = false
                        _eofReached.value = true
                    }
                }
                Player.STATE_IDLE -> {
                    if (!_isInitialStreamLoading.value) _isBuffering.value = false
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (isReleased) return
            _playWhenReady.value = playWhenReady
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isReleased) return
            _isPlaying.value = isPlaying
            view.setGlPlaybackActive(isPlaying)
            if (isPlaying) {
                directStreamStarted = true
                _eofReached.value = false
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (isReleased) return
            if (videoSize.width > 0 && videoSize.height > 0) {
                _videoWidth.value = videoSize.width
                _videoHeight.value = videoSize.height
                view.setVideoAspectRatio(videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio)
                updateSmartPlaybackReport(player.videoFormat, videoSize)
            }
        }

        override fun onRenderedFirstFrame() {
            if (!isReleased) {
                _hasRenderedFirstFrame.value = true
                _isInitialStreamLoading.value = false
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            if (isReleased) return
            if (holdSubtitleAutoSelect) return
            // Cues of ExoPlayer's text slot are ignored only when nothing real is playing through it: the primary is an
            // external .sup file or already runs in libass, and no secondary image track holds the slot.
            val primaryIsExternalSup = externalSupTrackId > 0 && externalSupTrackId == selectedPrimarySubId
            if (!secondaryEmbeddedImageOwnsTextSlot() &&
                (primaryIsExternalSup || preloadedAssTrackIds.contains(selectedPrimarySubId))
            ) return
            latestEmbeddedCues = cueGroup.cues
            pushSubtitleViewCues(cueGroup.cues)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (isReleased) return
            val posMs = newPosition.positionMs.coerceAtLeast(0L)
            view.resetGlTemporalHistory()
            view.primaryAssHandler.onSeekDiscontinuity(posMs)
            view.secondaryAssHandler.onSeekDiscontinuity(posMs)
            if (externalSupTrackId > 0 && (externalSupTrackId == selectedPrimarySubId || externalSupTrackId == selectedSecondarySubId)) {
                lastSupWindowIdx = -2
                tickExternalSupOverlay(posMs)
            }
            tickImageHub(posMs)
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (isReleased) return
            refreshTracksAndChaptersImpl()
            val selectedVideoFmt = tracks.groups
                .firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
                ?: player.videoFormat
            if (selectedVideoFmt != null) {
                updateVideoStreamSignalImpl(selectedVideoFmt, null)
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (isReleased) return
            attachAudioEffectsSession(audioSessionId)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (isReleased) return
            Log.e(XE_TAG, "Playback error (stage=$localFallbackStage): ${error.errorCodeName}", error)
            if (audioPassthroughEnabled &&
                (error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED)
            ) {
                Log.w(XE_TAG, "Audio passthrough failed (${error.errorCodeName}); falling back to normal PCM")
                handleAudioPassthroughFailureImpl()
                return
            }
            val path = currentFilePath.orEmpty()
            val isRemote = path.startsWith("http://", true) || path.startsWith("https://", true)
            if (isRemote && !forceProxyForCurrentStream && streamRetryCount < directStreamMaxRetries) {
                val proxy = NetworkBypass.okHttpProxy(appCtx)
                if (proxy != null) {
                    streamRetryCount++
                    forceProxyForCurrentStream = true
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    Log.w(XE_TAG, "Retrying remote stream through AntiDPI/DoH proxy at $pos ms")
                    loadVideoInternal(path, pos, keepFallbackStage = true)
                    return
                }
            }
            if (smartRecoverFromPlayerError(error, player, path)) return
            if (!isRemote && !archiveStreamMode && tryLocalPlaybackFallback(error, player, path)) return
            _isBuffering.value = false
            _isInitialStreamLoading.value = false
            _isPlaying.value = false
            val msg = error.cause?.localizedMessage ?: error.localizedMessage ?: error.errorCodeName
            _errorMessage.value = if (!isRemote && !archiveStreamMode) decoderFailureSummary(msg) else msg
            if (!isRemote && !archiveStreamMode) {
                _playbackFailed.value = true
            }
        }
    })

    player.volume = if (castMirrorMuted) 0f else (currentVolumeLevel.coerceIn(0, 100) / 100f)
    applyPlaybackParametersNow(player)
    applyHlsTrackSelectionParams(player)
    applyAudioEffectsNow()
    installSmartPlaybackHooks(player, appCtx)
    exoPlayer = player
}

private fun isRemoteHttpUrl(url: String?): Boolean =
    !url.isNullOrBlank() && (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))

private fun putCanonicalStreamHeader(target: MutableMap<String, String>, rawKey: String, rawValue: String?) {
    val keyTrim = rawKey.trim()
    val valTrim = rawValue?.trim().orEmpty()
    if (keyTrim.isEmpty() || valTrim.isEmpty()) return
    val low = keyTrim.lowercase()
    if (low == "host" || low == "connection" || low == "content-length" ||
        low == "transfer-encoding" || low == "te"
    ) return
    val canon = when (low) {
        "user-agent" -> "User-Agent"
        "referer", "referrer" -> "Referer"
        "cookie" -> "Cookie"
        "origin" -> "Origin"
        else -> keyTrim
    }
    target.keys.filter { it.equals(canon, ignoreCase = true) && it != canon }.forEach { target.remove(it) }
    target[canon] = valTrim
}

internal fun ViauraPlayerController.syncStreamRequestOptions(context: Context, url: String?) {
    if (isRemoteHttpUrl(url)) {
        com.example.util.StreamEntryStore.attach(context)
        networkRequestOptions = StreamRequestOptions.forUrl(url!!)
    } else {
        networkRequestOptions = null
    }
    val trimmed = url?.trim()
    if (networkHeaderPending) {
        networkHeaderPending = false
        networkHeaderTargetUrl = trimmed
    } else if (trimmed != null && networkHeaderTargetUrl != null && networkHeaderTargetUrl != trimmed) {
        networkHeaderMap = emptyMap()
        networkHeaderTargetUrl = null
    }
}

private fun ViauraPlayerController.resolveHttpRequestHeaders(context: Context, streamUrl: String?): Pair<String?, Map<String, String>> {
    val url = streamUrl ?: currentFilePath
    if (isRemoteHttpUrl(url)) {
        com.example.util.StreamEntryStore.attach(context)
        com.example.util.media.PluginCookieJar.attach(context)
    }
    val savedOptions = networkRequestOptions ?: url?.takeIf { isRemoteHttpUrl(it) }?.let { StreamRequestOptions.forUrl(it) }
    val resolved = LinkedHashMap<String, String>()
    savedOptions?.userAgent?.let { putCanonicalStreamHeader(resolved, "User-Agent", it) }
    savedOptions?.referrer?.let { putCanonicalStreamHeader(resolved, "Referer", it) }
    savedOptions?.extraHeaders?.forEach { (k, v) -> putCanonicalStreamHeader(resolved, k, v) }
    networkHeaderMap.forEach { (k, v) -> putCanonicalStreamHeader(resolved, k, v) }

    if (isRemoteHttpUrl(url)) {
        val existingCookie = resolved.entries.firstOrNull { it.key.equals("Cookie", ignoreCase = true) }?.value
        val jarCookie = try {
            com.example.util.media.PluginCookieJar.header(url!!, existingCookie)
        } catch (_: Throwable) {
            ""
        }
        if (jarCookie.isNotBlank()) {
            putCanonicalStreamHeader(resolved, "Cookie", jarCookie)
        }
    }

    val ua = resolved.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value?.takeIf { it.isNotBlank() }
        ?: if (isRemoteHttpUrl(url) || onlineStreamMode || directStreamMode) {
            com.example.util.network.ViauraHttpClient.DEFAULT_USER_AGENT
        } else {
            null
        }
    val defaultProps = LinkedHashMap<String, String>()
    for ((k, v) in resolved) {
        if (!k.equals("User-Agent", ignoreCase = true)) defaultProps[k] = v
    }
    return ua to defaultProps
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.buildDataSourceFactory(context: Context, streamUrl: String? = currentFilePath): DataSource.Factory {
    val (ua, defaultProps) = resolveHttpRequestHeaders(context, streamUrl)

    com.example.util.network.ViauraDns.init(context)
    val okBuilder = com.example.util.network.ViauraHttpClient.get().newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(com.example.util.network.ViauraDns)
        .addInterceptor { chain ->
            val orig = chain.request()
            val reqUrl = orig.url.toString()
            val b = orig.newBuilder()
            var changed = false
            val curUa = orig.header("User-Agent")
            if (ua != null && (curUa.isNullOrBlank() || curUa.startsWith("okhttp/", ignoreCase = true))) {
                b.header("User-Agent", ua)
                changed = true
            }
            for ((k, v) in defaultProps) {
                if (orig.header(k).isNullOrBlank()) {
                    b.header(k, v)
                    changed = true
                }
            }
            val jarCookie = try {
                com.example.util.media.PluginCookieJar.header(reqUrl, orig.header("Cookie"))
            } catch (_: Throwable) {
                ""
            }
            if (jarCookie.isNotBlank() && jarCookie != orig.header("Cookie")) {
                b.header("Cookie", jarCookie)
                changed = true
            }
            chain.proceed(if (changed) b.build() else orig)
        }

    val host = (streamUrl ?: currentFilePath)?.let { runCatching { Uri.parse(it).host }.getOrNull() }
    val useProxy = forceProxyForCurrentStream || (host != null && streamHostUsesProxy[host] == true)
    if (useProxy) {
        NetworkBypass.okHttpProxy(context)?.let { okBuilder.proxy(it) }
    }

    val okClient = okBuilder.build()
    val httpFactory = OkHttpDataSource.Factory(okClient)
    if (defaultProps.isNotEmpty()) {
        httpFactory.setDefaultRequestProperties(defaultProps)
    }
    if (ua != null) {
        httpFactory.setUserAgent(ua)
    }

    val defaultFactory = DefaultDataSource.Factory(context, httpFactory)
    return DataSource.Factory {
        val delegate = defaultFactory.createDataSource()
        val fdSource = FdDataSource()
        object : DataSource {
            private var active: DataSource = delegate
            override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                delegate.addTransferListener(transferListener)
                fdSource.addTransferListener(transferListener)
            }
            override fun open(dataSpec: DataSpec): Long {
                active = if (dataSpec.uri.scheme == "fd") fdSource else delegate
                return active.open(dataSpec)
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = active.read(buffer, offset, length)
            override fun getUri(): Uri? = active.uri
            override fun getResponseHeaders(): MutableMap<String, MutableList<String>> = active.responseHeaders
            override fun close() = active.close()
        }
    }
}

internal fun ViauraPlayerController.loadVideoImpl(filePath: String, startPositionMs: Long) {
    currentFilePath = filePath
    _isInitialStreamLoading.value = true
    _isBuffering.value = true
    _hasRenderedFirstFrame.value = false
    val v = engineView
    if (v == null) {
        pendingFilePath = filePath
        pendingStartPositionMs = startPositionMs
        return
    }
    mainHandler.post {
        if (!isReleased) loadVideoInternal(filePath, startPositionMs)
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.loadVideoInternal(
    filePath: String,
    startPositionMs: Long,
    keepFallbackStage: Boolean = false,
    preserveExternalTracks: Boolean = false
) {
    if (!keepFallbackStage) localFallbackStage = 0
    val view = engineView ?: return
    val appCtx = view.context.applicationContext
    currentFilePath = filePath
    syncStreamRequestOptions(appCtx, filePath)
    lastLoadStartMs = startPositionMs
    if (!keepFallbackStage && decoderPolicy.isDirty()) {
        // new media: forget the previous file's decoder blacklist / disabled tracks and rebuild the player clean
        decoderPolicy.reset()
        discardPlayerForFallback()
        ensureExoPlayerCreated(view)
        view.bindVideoSurface(exoPlayer, force = true)
    }
    ensureExoPlayerCreated(view)
    val player = exoPlayer ?: return
    smartOnNewMedia(player, keepFallbackStage)

    currentFilePath = filePath
    mediaReady = false
    directStreamStarted = false
    _eofReached.value = false
    _playbackFailed.value = false
    _errorMessage.value = null
    _hasRenderedFirstFrame.value = false
    val isLocalFallbackReload = keepFallbackStage && !onlineStreamMode && !directStreamMode && !archiveStreamMode &&
        !filePath.startsWith("http://", true) && !filePath.startsWith("https://", true)
    _isInitialStreamLoading.value = !isLocalFallbackReload
    _isBuffering.value = !isLocalFallbackReload
    _currentPositionMs.value = startPositionMs.coerceAtLeast(0L)
    if (externalChapters.isNullOrEmpty()) {
        _chapters.value = emptyList()
    } else {
        _chapters.value = externalChapters.orEmpty()
    }

    if (!keepFallbackStage && !preserveExternalTracks) {
        audioPassthroughFailedForMedia = false
        streamHdrKind = HdrTransferKind.SDR
        streamIsBt2020 = false
        streamHdrPeakNits = 1000f
        streamInterlacedHint = false
        streamVideoFps = 0f
        _toneMappingControl.value = false
        view.setVideoStreamSignal(HdrTransferKind.SDR, false, 1000f, false, 0f)
        selectedPrimarySubId = 0
        selectedSecondarySubId = 0
        _secondarySubtitleTrackId.value = 0
        externalSubtitles.clear()
        externalAudios.clear()
        externalAudioGroupIds.clear()
        pendingSelectExternalAudioId = 0
        rawOverrides.clear()
        extractedEmbeddedSubCache.clear()
        externalSupCues = emptyList()
        externalSupTrackId = 0
        lastSupWindowIdx = -1
    } else if (preserveExternalTracks) {
        externalAudioGroupIds.clear()
    }
    exoTrackMapping.clear()
    audioOverrideMap.clear()
    subOverrideMap.clear()
    preloadedAssTrackIds.clear()
    preloadingTrackIds.clear()
    latestEmbeddedCues = emptyList()
    hubSecondaryCues = emptyList()
    hubPrimaryCues = emptyList()
    lastSyncedPrimarySubKey = ""
    view.subtitleView.setCues(emptyList())
    view.primaryAssHandler.resetForNewMedia()
    view.secondaryAssHandler.resetForNewMedia()

    playerScope.launch(Dispatchers.IO) {
        try {
            SubtitleFontManager.syncFonts(appCtx, filePath)
            val fontDir = SubtitleFontManager.getSubFontsDir(appCtx).absolutePath
            view.primaryAssHandler.setFontDirs(listOfNotNull(subtitleFontDirectory, fontDir).distinct())
            view.secondaryAssHandler.setFontDirs(listOfNotNull(subtitleFontDirectory, fontDir).distinct())
            view.primaryAssHandler.reloadFonts()
            view.secondaryAssHandler.reloadFonts()
        } catch (_: Throwable) {}
    }
    val dsFactory = buildDataSourceFactory(appCtx, filePath)
    installDamagedRangeListener(view.primaryAssHandler)
    val msFactory = DefaultMediaSourceFactory(
        dsFactory,
        if (localFallbackStage >= 2) {
            DefaultExtractorsFactory()
                .setSubtitleParserFactory(AssSubtitleParserFactory())
                .setMatroskaExtractorFlags(androidx.media3.extractor.mkv.MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES)
        } else {
            AssExtractorsFactory(view.primaryAssHandler, disableSeekForCues = localFallbackStage >= 1)
        }
    )
    val mediaItem = buildMediaItem(filePath)
    val baseSource: MediaSource = msFactory.createMediaSource(mediaItem)

    val sourcesToMerge = mutableListOf(baseSource)
    if (onlineStreamMode && onlineAudioSources.isNotEmpty()) {
        val chosenAudio = onlineAudioSources.getOrNull(onlineAudioSelectedIndex) ?: onlineAudioSources.first()
        sourcesToMerge.add(msFactory.createMediaSource(buildMediaItem(chosenAudio.url)))
    }
    if (externalAudios.isNotEmpty()) {
        val extAudioMsFactory = DefaultMediaSourceFactory(
            dsFactory,
            DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        )
        for (extA in externalAudios) {
            val rawExtSource = extAudioMsFactory.createMediaSource(buildMediaItem(extA.path))
            sourcesToMerge.add(TaggedExternalAudioMediaSource(rawExtSource, extA.id, externalAudioGroupIds))
        }
    }

    val finalSource = if (sourcesToMerge.size == 1) {
        baseSource
    } else {
        MergingMediaSource(true, false, *sourcesToMerge.toTypedArray())
    }

    probeLocalChaptersAsync(appCtx, filePath)
    if (holdSubtitleAutoSelect && !preserveExternalTracks) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }
    player.setMediaSource(finalSource, startPositionMs.coerceAtLeast(0L))
    player.prepare()
}

internal fun buildMediaItem(pathOrUri: String): MediaItem {
    val uri = when {
        pathOrUri.startsWith("/") -> Uri.fromFile(java.io.File(pathOrUri))
        else -> Uri.parse(pathOrUri)
    }
    return MediaItem.fromUri(uri)
}

private fun ViauraPlayerController.probeLocalChaptersAsync(context: Context, filePath: String) {
    if (onlineStreamMode || directStreamMode || !externalChapters.isNullOrEmpty()) return
    if (filePath.startsWith("http://", true) || filePath.startsWith("https://", true)) return
    playerScope.launch(Dispatchers.IO) {
        try {
            val f = java.io.File(filePath)
            if (!f.isFile || f.extension.lowercase() !in setOf("mkv", "mk3d", "mka", "webm")) return@launch
            val (_, _, extras) = com.example.util.MkvManagerEngine.parseMkvFile(context, Uri.fromFile(f), scanSizes = false)
            val chapters = extras.first
            if (chapters.isNotEmpty() && currentFilePath == filePath) {
                val mapped = chapters.mapIndexed { idx, ch ->
                    val ms = ch.startTimeMs.coerceAtLeast(0L)
                    PlayerVideoChapter(
                        index = idx,
                        title = ch.title.ifBlank { "Chapter ${idx + 1}" },
                        timeMs = ms,
                        formattedTime = formatChapterMs(ms)
                    )
                }
                _chapters.value = mapped
            }
        } catch (_: Throwable) {}
    }
}

private fun formatChapterMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val s = totalSec % 60L
    val m = (totalSec / 60L) % 60L
    val h = totalSec / 3600L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

internal fun ViauraPlayerController.startPollingLoop(scope: CoroutineScope) {
    pollingJob?.cancel()
    pollingJob = scope.launch(Dispatchers.Main.immediate) {
        while (isActive && !isReleased) {
            val p = exoPlayer
            if (p != null) {
                val pos = p.currentPosition.coerceAtLeast(0L)
                val dur = p.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _durationMs.value
                _currentPositionMs.value = pos
                if (dur > 0L) _durationMs.value = dur
                _bufferedPositionMs.value = p.bufferedPosition.coerceAtLeast(0L)
                // While a damaged part is being skipped (local file) the player re-buffers for a moment: keep showing
                // "playing" so the play / pause button does not flip on and off.
                _isPlaying.value = p.isPlaying ||
                    (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING && isSilentRecoveryActive())
                if (p.playbackState != Player.STATE_IDLE || !_isInitialStreamLoading.value) {
                    _playWhenReady.value = p.playWhenReady
                }
                if (p.playbackState == Player.STATE_READY &&
                    (_hasRenderedFirstFrame.value || p.currentTracks.groups.none { it.type == C.TRACK_TYPE_VIDEO })
                ) {
                    _isInitialStreamLoading.value = false
                }
                val live = p.isCurrentMediaItemLive
                _isLiveStream.value = live
                if (live && dur > 0L) {
                    _liveSeekRange.value = LiveSeekRange(0L, dur)
                } else {
                    _liveSeekRange.value = null
                }
                if (externalSupTrackId > 0 && (externalSupTrackId == selectedPrimarySubId || externalSupTrackId == selectedSecondarySubId)) {
                    tickExternalSupOverlay(pos)
                }
                if (subtitlesVisibleFlag && (selectedSecondarySubId > 0 || selectedPrimarySubId > 0)) tickImageHub(pos)
                try { smartRecoveryTick(p, pos) } catch (_: Throwable) {}
            }
            val interval = when {
                externalSupTrackId > 0 && (externalSupTrackId == selectedPrimarySubId || externalSupTrackId == selectedSecondarySubId) && p?.isPlaying == true -> 60L
                p?.isPlaying == true && imageHubWanted() -> 60L
                (recovery.badRanges.isNotEmpty() || p?.playbackState == Player.STATE_BUFFERING) && p?.playWhenReady == true -> 50L
                else -> 200L
            }
            delay(interval)
        }
    }
}

internal suspend fun ViauraPlayerController.awaitFileLoadedImpl(timeoutMs: Long): Boolean {
    val start = System.currentTimeMillis()
    while (!isReleased && !mediaReady && (System.currentTimeMillis() - start) < timeoutMs) {
        delay(50L)
    }
    return mediaReady && !isReleased
}

internal fun ViauraPlayerController.seekToImpl(timeMs: Long) {
    var target = timeMs.coerceAtLeast(0L)
    val pStr = currentFilePath.orEmpty()
    val isNet = pStr.startsWith("http://", true) || pStr.startsWith("https://", true)
    if (!archiveStreamMode && !isNet) {
        for (r in recovery.badRanges) {
            if (target >= r[0] && target < r[1] - 30L) {
                target = r[1]
                break
            }
        }
    }
    recovery.onUserSeek(isLocalMedia = !isNet)
    _currentPositionMs.value = target
    _eofReached.value = false
    val now = System.currentTimeMillis()
    val rapidScrub = (now - lastSeekRequestAtMs) < 220L
    lastSeekRequestAtMs = now
    mainHandler.post {
        val p = exoPlayer ?: return@post
        p.setSeekParameters(
            if (preciseSeekingEnabled && !rapidScrub) androidx.media3.exoplayer.SeekParameters.EXACT
            else androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC
        )
        p.seekTo(target)
        engineView?.let { v ->
            v.resetGlTemporalHistory()
            v.primaryAssHandler.onSeekDiscontinuity(target)
            v.secondaryAssHandler.onSeekDiscontinuity(target)
        }
        if (externalSupTrackId > 0 && (externalSupTrackId == selectedPrimarySubId || externalSupTrackId == selectedSecondarySubId)) {
            lastSupWindowIdx = -2
            tickExternalSupOverlay(target)
        }
        tickImageHub(target)
    }
}

internal fun ViauraPlayerController.setVolumeImpl(volume: Int) {
    currentVolumeLevel = volume.coerceIn(0, 100)
    mainHandler.post {
        exoPlayer?.volume = if (castMirrorMuted) 0f else (currentVolumeLevel / 100f)
    }
}

internal fun ViauraPlayerController.setCastMirrorMutedImpl(muted: Boolean) {
    castMirrorMuted = muted
    mainHandler.post {
        exoPlayer?.volume = if (muted) 0f else (currentVolumeLevel / 100f)
    }
}

internal fun ViauraPlayerController.setPlaybackSpeedImpl(speed: Double) {
    val clamped = speed.coerceIn(0.25, 4.0)
    _playbackSpeed.value = clamped
    mainHandler.post {
        exoPlayer?.let { applyPlaybackParametersNow(it) }
    }
}

internal fun ViauraPlayerController.applyPlaybackParametersNow(player: ExoPlayer) {
    val spd = _playbackSpeed.value.toFloat().coerceIn(0.25f, 4.0f)
    val pitch = if (currentAudioPitchCorrection) 1.0f else spd
    player.playbackParameters = PlaybackParameters(spd, pitch)
}

internal fun ViauraPlayerController.setOnlineStreamImpl(
    enabled: Boolean,
    audios: List<OnlineAudioSource>,
    selectedAudioIndex: Int,
    chapters: List<PlayerVideoChapter>?
) {
    onlineStreamMode = enabled
    onlineAudioSources = audios
    onlineAudioSelectedIndex = selectedAudioIndex.coerceAtLeast(0)
    externalChapters = chapters
    if (!chapters.isNullOrEmpty()) _chapters.value = chapters
    if (!enabled) {
        webLinkMode = false
        ytdlpMode = false
        archiveStreamMode = false
        directStreamMode = false
        providerVodMode = false
        networkRequestOptions = null
        networkHeaderMap = emptyMap()
        networkHeaderTargetUrl = null
        networkHeaderPending = false
    }
}

internal fun ViauraPlayerController.setArchiveStreamImpl(enabled: Boolean) { archiveStreamMode = enabled }
internal fun ViauraPlayerController.setWebLinkStreamImpl(enabled: Boolean) { webLinkMode = enabled }
internal fun ViauraPlayerController.updateExternalChaptersImpl(chapters: List<PlayerVideoChapter>) {
    externalChapters = chapters
    _chapters.value = chapters
}
internal fun ViauraPlayerController.setYtdlpStreamImpl(enabled: Boolean) { ytdlpMode = enabled }
internal fun ViauraPlayerController.setDirectStreamImpl(enabled: Boolean) { directStreamMode = enabled }
internal fun ViauraPlayerController.setProviderVodImpl(enabled: Boolean, startWaitSec: Double, rebufferWaitSec: Double) {
    providerVodMode = enabled
}

internal fun ViauraPlayerController.reloadCurrentStreamImpl(positionMs: Long) {
    val path = currentFilePath ?: return
    loadVideoImpl(path, positionMs)
}

internal fun ViauraPlayerController.setHlsBitrateImpl(bandwidth: Long?) {
    hlsMaxBitrate = bandwidth?.toInt()?.coerceAtLeast(100_000) ?: Int.MAX_VALUE
    mainHandler.post {
        exoPlayer?.let { applyHlsTrackSelectionParams(it) }
    }
}

internal fun ViauraPlayerController.applyHlsTrackSelectionParams(player: ExoPlayer) {
    player.trackSelectionParameters = player.trackSelectionParameters
        .buildUpon()
        .setMaxVideoBitrate(hlsMaxBitrate)
        .build()
}

internal fun ViauraPlayerController.setNetworkRequestHeadersImpl(headers: Map<String, String>) {
    networkHeaderMap = headers
    networkHeaderPending = true
}

internal fun ViauraPlayerController.resetStreamRouteImpl(url: String) {
    streamRetryCount = 0
    forceProxyForCurrentStream = false
}

internal fun ViauraPlayerController.rebuffersWithinImpl(windowMs: Long): Int {
    val cutoff = System.currentTimeMillis() - windowMs
    rebufferTimes.removeAll { it < cutoff }
    return rebufferTimes.size
}

private fun ViauraPlayerController.updateSmartPlaybackReport(format: Format?, size: VideoSize) {
    val codec = format?.sampleMimeType?.substringAfter('/')?.uppercase() ?: "H264"
    val modeLabel = if (!smartAutoDecoder && currentHwMode == HwAccelMode.DISABLE) "SW" else "HW (MediaCodec)"
    _smartPlaybackReport.value = SmartPlaybackReport(
        summary = "${size.height}p $codec · $modeLabel",
        tier = SmartTier.COMFORTABLE,
        note = null
    )
}
