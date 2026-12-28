package com.example.ui.screens

import android.widget.Toast
import com.example.player.OnlineAudioSource
import com.example.player.PlayerMediaTrack
import com.example.player.PlayerVideoChapter
import com.example.util.OnlineVideoPlayback
import com.example.util.OnlineVideoQuality
import com.example.util.OnlineVideoService
import com.example.util.media.ServerReputationStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Online (YouTube), Network-link, HLS, and Media-Plugin stream resolution, quality switching,
 * subtitle fetching, and server failover helpers for VideoPlayerScreenState.
 * Feature: Video Player Streams. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal fun onlineChaptersOf(pb: OnlineVideoPlayback): List<PlayerVideoChapter> =
    pb.chapters.mapIndexed { i, c ->
        PlayerVideoChapter(
            index = i,
            title = c.title.ifBlank { "Chapter ${i + 1}" },
            timeMs = c.startMs,
            formattedTime = formatPlaybackTime(c.startMs)
        )
    }

/** Picks the quality (saved choice or Auto) of an already resolved video and starts it; shared by Online Video and pasted links. */
internal fun VideoPlayerScreenState.beginResolvedPlayback(
    pb: OnlineVideoPlayback,
    startMs: Long,
    headers: Map<String, String>,
    webLink: Boolean = false
) {
    onlinePlayback = pb
    networkRequestHeaders = headers
    webLinkPlayback = webLink
    val savedQuality = onlinePrefs.getString("quality", null)
    val auto = savedQuality == null || savedQuality == OnlineVideoService.AUTO_QUALITY
    val q = (if (auto) OnlineVideoService.pickAutoQuality(context, pb.qualities) else null)
        ?: OnlineVideoService.pickDefaultQuality(pb.qualities, if (auto) null else savedQuality) ?: return
    onlineAutoMode = auto
    selectedOnlineQuality = q.label
    val audios = if (q.isVideoOnly) pb.audios.map { OnlineAudioSource(it.url, it.title, it.language) } else emptyList()
    controller.setOnlineStream(true, audios, 0, onlineChaptersOf(pb))
    if (webLink) controller.setWebLinkStream(true)
    if (headers.isNotEmpty()) controller.setNetworkRequestHeaders(headers)
    controller.loadVideo(q.url, startMs)
    controller.play()
}

/** Media plugin: every subtitle the website offers for this stream is added to the player's subtitle list (none is forced on). */
internal fun VideoPlayerScreenState.attachPluginSubtitles(
    subtitles: List<com.example.util.media.MediaSubtitle>,
    loadKey: String?
) {
    if (subtitles.isEmpty()) return
    coroutineScope.launch {
        // the subtitle files are fetched while the video is still opening (in parallel), and added as local files:
        // xe then never waits on a subtitle website while the video plays, so choosing a subtitle does not buffer
        val headers = LinkedHashMap<String, String>()
        com.example.util.StreamEntryStore.get(pluginSession?.let { it.servers.getOrNull(it.selectedServer)?.link } ?: currentVideo?.path.orEmpty())?.let { meta ->
            meta.userAgent?.takeIf { it.isNotBlank() }?.let { headers["User-Agent"] = it }
            meta.referrer?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }
            headers.putAll(meta.extraHeaders)
        }
        val downloads = subtitles.map { sub ->
            async(Dispatchers.IO) {
                sub to try { com.example.util.media.SubtitleDownloader.download(context, sub.uri, headers) } catch (_: Throwable) { null }
            }
        }
        val opened = withContext(Dispatchers.IO) { controller.awaitFileLoaded(30000L) }
        if (!opened || lastLoadedVideoKey != loadKey) return@launch
        val fetched = downloads.awaitAll()
        val used = HashSet<String>()
        withContext(Dispatchers.IO) {
            for ((sub, local) in fetched) {
                val base = sub.title.ifBlank { sub.language }.ifBlank { "Subtitle" }
                var name = base
                var n = 2
                while (!used.add(name.lowercase())) name = "$base ${n++}"
                try {
                    // the stream's own subtitles are listed under Built-in (not as removable uploads)
                    controller.markBuiltInSubtitle(name)
                    // a file that could not be fetched here is still given to xe as the link
                    controller.addExternalSubtitle(local?.absolutePath ?: sub.uri, context, originalName = name, select = false)
                } catch (_: Throwable) {}
            }
        }
    }
}

internal fun hlsKey(v: com.example.util.media.HlsVariant) = "hls:${v.bandwidth}:${v.height}"

/** The headers (User-Agent / Referer / ...) the provider gave for [link]. */
internal fun providerHeaders(link: String): Map<String, String> {
    val meta = com.example.util.StreamEntryStore.get(link) ?: return emptyMap()
    val m = LinkedHashMap<String, String>()
    meta.userAgent?.takeIf { it.isNotBlank() }?.let { m["User-Agent"] = it }
    meta.referrer?.takeIf { it.isNotBlank() }?.let { m["Referer"] = it }
    m.putAll(meta.extraHeaders)
    return m
}

/**
 * Auto: like ExoPlayer's AdaptiveTrackSelection in CloudStream, the best rendition that fits into 70% of the REAL download
 * speed ([measuredBytesPerSec], see HlsVariants.measureThroughput). Without a measurement the nominal link speed is used,
 * capped at 4 Mbit/s, because that number only describes the Wi-Fi / mobile link and not the internet behind it.
 * The lowest rendition is used when nothing fits.
 */
internal fun VideoPlayerScreenState.pickAutoHlsVariant(
    variants: List<com.example.util.media.HlsVariant>,
    measuredBytesPerSec: Long? = null
): com.example.util.media.HlsVariant? {
    if (variants.isEmpty()) return null
    if (measuredBytesPerSec != null && measuredBytesPerSec > 0L) {
        val measuredUsableBps = measuredBytesPerSec * 8.0 * 0.7
        return variants.firstOrNull { it.height <= 1080 && it.bandwidth <= measuredUsableBps } ?: variants.last()
    }
    val kbps = try {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.linkDownstreamBandwidthKbps ?: 0
    } catch (_: Throwable) { 0 }
    if (kbps <= 0) return variants.firstOrNull { it.height in 1..480 } ?: variants.last()
    val usableBps = minOf(kbps * 1000.0 * 0.6, 4_000_000.0)
    return variants.firstOrNull { it.height <= 1080 && it.bandwidth * 1.3 <= usableBps } ?: variants.last()
}

/** The real download speed of [stream]'s server (bytes/s), measured on one segment; null when it could not be measured. */
internal suspend fun VideoPlayerScreenState.measureHlsSpeed(
    variants: List<com.example.util.media.HlsVariant>,
    stream: com.example.util.media.MediaStream
): Long? =
    withContext(Dispatchers.IO) {
        val headers = resolveStreamHeaders(stream)
        com.example.util.media.HlsVariants.measureThroughput(variants, headers, null)
            ?: com.example.util.NetworkBypass.okHttpProxy(context)?.let { px ->
                com.example.util.media.HlsVariants.measureThroughput(variants, headers, px)
            }
    }

/** Resolves and canonicalizes all request headers (saved StreamEntryStore + stream + PluginCookieJar + User-Agent). */
internal fun VideoPlayerScreenState.resolveStreamHeaders(stream: com.example.util.media.MediaStream): Map<String, String> {
    com.example.util.StreamEntryStore.attach(context)
    com.example.util.media.PluginCookieJar.attach(context)
    val merged = LinkedHashMap<String, String>()
    fun putCanon(rawKey: String, rawVal: String?) {
        val kTrim = rawKey.trim()
        val vTrim = rawVal?.trim().orEmpty()
        if (kTrim.isEmpty() || vTrim.isEmpty()) return
        val low = kTrim.lowercase()
        if (low == "host" || low == "connection" || low == "content-length" || low == "content-type" ||
            low == "accept-encoding" || low == "range" || low == "if-range" || low == "transfer-encoding" ||
            low == "te" || low == "upgrade-insecure-requests"
        ) return
        val canon = when (low) {
            "user-agent" -> "User-Agent"
            "referer", "referrer" -> "Referer"
            "cookie" -> "Cookie"
            "origin" -> "Origin"
            else -> kTrim
        }
        merged.keys.filter { it.equals(canon, ignoreCase = true) && it != canon }.forEach { merged.remove(it) }
        merged[canon] = vTrim
    }
    providerHeaders(stream.link).forEach { (k, v) -> putCanon(k, v) }
    stream.headers.forEach { (k, v) -> putCanon(k, v) }
    if (merged.keys.none { it.equals("User-Agent", true) }) {
        putCanon("User-Agent", com.example.util.media.MediaPlayback.STREAM_UA)
    }
    val jarCookie = com.example.util.media.PluginCookieJar.header(stream.link, merged["Cookie"])
    if (jarCookie.isNotBlank()) putCanon("Cookie", jarCookie)
    return merged
}

/** Loads [link] with the HLS rendition [v] (null = xe's own choice) at [posMs]. */
internal fun VideoPlayerScreenState.applyHlsVariant(v: com.example.util.media.HlsVariant?, posMs: Long) {
    hlsCurrentBandwidth = v?.bandwidth
    controller.setHlsBitrate(v?.bandwidth)
    pluginSession?.let { it.servers.getOrNull(it.selectedServer) }?.let { srv ->
        val hdrs = resolveStreamHeaders(srv)
        networkRequestHeaders = hdrs
        controller.setNetworkRequestHeaders(hdrs)
    }
    controller.reloadCurrentStream(posMs)
    controller.play()
    pluginSession?.let { attachPluginSubtitles(it.subtitles, lastLoadedVideoKey) }
}

/**
 * An HLS master playlist can list several audio languages and subtitle tracks as separate renditions. When the player
 * shows fewer of them than the playlist lists, the missing ones are added from the playlist itself, so every audio /
 * subtitle track the provider offers can be chosen (nothing is switched on by itself).
 */
internal fun VideoPlayerScreenState.addMissingHlsRenditions(stream: com.example.util.media.MediaStream, loadKey: String?) {
    if (!com.example.util.media.HlsVariants.looksLikeHls(stream.link, stream.type)) return
    if (!com.example.util.NetworkSettings.hlsHandlingEnabled(context)) return
    coroutineScope.launch {
        val headers = resolveStreamHeaders(stream)
        val renditions = withContext(Dispatchers.IO) {
            val text = com.example.util.media.HlsVariants.fetchText(stream.link, headers, null, 4000)
                ?: com.example.util.NetworkBypass.okHttpProxy(context)?.let { px ->
                    com.example.util.media.HlsVariants.fetchText(stream.link, headers, px, 5000)
                }
            if (text == null) emptyList() else com.example.util.media.HlsVariants.parseRenditions(text, stream.link)
        }
        val audioR = renditions.filter { it.type == "AUDIO" && it.uri.isNotBlank() }.distinctBy { it.uri }
        val subR = renditions.filter { it.type == "SUBTITLES" && it.uri.isNotBlank() }.distinctBy { it.uri }
        if (audioR.isEmpty() && subR.isEmpty()) return@launch
        val opened = withContext(Dispatchers.IO) { controller.awaitFileLoaded(30000L) }
        if (!opened || lastLoadedVideoKey != loadKey) return@launch
        // xe needs a few seconds to list every track of the stream: wait until its track list stops growing (2 - 8 s),
        // only what is still missing after that is added
        var waited = 0L
        var stableFor = 0L
        var lastCount = -1
        while (waited < 8000L) {
            delay(250L)
            waited += 250L
            val count = controller.audioTracks.value.size + controller.subtitleTracks.value.size
            if (count == lastCount) stableFor += 250L else { stableFor = 0L; lastCount = count }
            if (waited >= 2000L && stableFor >= 1500L) break
        }
        if (lastLoadedVideoKey != loadKey) return@launch
        // a rendition is already there when a track has its name, or when the language has at least as many tracks as
        // the playlist has renditions of it (two renditions of one language, e.g. 2.0 and 5.1, are different tracks)
        fun known(tracks: List<PlayerMediaTrack>, all: List<com.example.util.media.HlsRendition>, r: com.example.util.media.HlsRendition): Boolean {
            if (tracks.any { t -> t.title.isNotBlank() && t.title.equals(r.name, ignoreCase = true) }) return true
            if (r.language.isBlank()) return false
            val sameLangTracks = tracks.count { it.language.equals(r.language, ignoreCase = true) }
            val sameLangRenditions = all.count { it.language.equals(r.language, ignoreCase = true) }
            return sameLangTracks >= sameLangRenditions
        }
        val haveAudio = controller.audioTracks.value
        val haveSubs = controller.subtitleTracks.value
        val missingAudio = audioR.filter { !known(haveAudio, audioR, it) }
        val missingSubs = subR.filter { !known(haveSubs, subR, it) }
        if (missingAudio.isEmpty() && missingSubs.isEmpty()) return@launch
        withContext(Dispatchers.IO) {
            for (r in missingAudio) {
                if (lastLoadedVideoKey != loadKey) return@withContext
                val name = r.name.ifBlank { r.language }.ifBlank { "Audio" }
                try { controller.addExternalAudio(r.uri, name, r.language.ifBlank { null }, false) } catch (_: Throwable) {}
            }
            for (r in missingSubs) {
                if (lastLoadedVideoKey != loadKey) return@withContext
                val name = r.name.ifBlank { r.language }.ifBlank { "Subtitle" }
                try { controller.addExternalSubtitle(r.uri, context, originalName = name, select = false) } catch (_: Throwable) {}
            }
        }
    }
}

/**
 * Opens a provider stream. An HLS stream first has its quality list read, so Auto (or the quality chosen earlier)
 * starts at a rate the connection can hold instead of xe's default of the highest one.
 */
internal suspend fun VideoPlayerScreenState.openPluginStream(
    stream: com.example.util.media.MediaStream,
    startMs: Long,
    key: String?,
    followPosition: Boolean = false
) {
    controller.resetStreamRoute(stream.link)
    val resolvedHeaders = resolveStreamHeaders(stream)
    var variants: List<com.example.util.media.HlsVariant> = emptyList()
    if (com.example.util.media.HlsVariants.looksLikeHls(stream.link, stream.type)) {
        variants = withContext(Dispatchers.IO) {
            // only the quality list: a short wait, direct first, the proxy only when the request itself failed
            com.example.util.media.HlsVariants.fetchResult(stream.link, resolvedHeaders, null, 2500)
                ?: com.example.util.NetworkBypass.okHttpProxy(context)?.let { px ->
                    com.example.util.media.HlsVariants.fetchResult(stream.link, resolvedHeaders, px, 2500)
                }
                ?: emptyList()
        }
    }
    if (key != null && lastLoadedVideoKey != key) return
    hlsVariants = variants
    com.example.util.media.PluginPlaybackSessions.get(stream.link)?.let { pluginServerIndex = it.selectedServer }
    // The quality list could not be read in the short first try (slow site / request failed): it is read again in the
    // background with longer waits and shown as soon as it arrives (the video keeps playing, nothing is reloaded).
    if (variants.isEmpty() && com.example.util.media.HlsVariants.looksLikeHls(stream.link, stream.type)) {
        coroutineScope.launch {
            for (attempt in 1..3) {
                delay(if (attempt == 1) 1200L else 3500L)
                if (key != null && lastLoadedVideoKey != key) return@launch
                if (hlsVariants.isNotEmpty()) return@launch
                val found = withContext(Dispatchers.IO) {
                    com.example.util.media.HlsVariants.fetchResult(stream.link, resolvedHeaders, null, 7000)
                        ?: com.example.util.NetworkBypass.okHttpProxy(context)?.let { px ->
                            com.example.util.media.HlsVariants.fetchResult(stream.link, resolvedHeaders, px, 8000)
                        }
                }
                if (key != null && lastLoadedVideoKey != key) return@launch
                val stillThisServer = com.example.util.media.PluginPlaybackSessions.get(stream.link)
                    ?.let { it.servers.getOrNull(it.selectedServer)?.link } == stream.link
                if (!stillThisServer) return@launch
                if (!found.isNullOrEmpty()) {
                    hlsVariants = found
                    return@launch
                }
                // answered, but it is not a master playlist: there is no quality list to find
                if (found != null) return@launch
            }
        }
    }
    // quality chosen in the player earlier, else the one of Settings > Network > Media settings
    val pref = pluginVideoPrefs.getString("hls_pref", null)
        ?: com.example.util.NetworkSettings.mediaPlayQuality(context).let { if (it > 0) it.toString() else "auto" }
    val measuredSpeed: Long? = if (pref == "auto" && variants.size > 1) measureHlsSpeed(variants, stream) else null
    if (key != null && lastLoadedVideoKey != key) return
    val chosen: com.example.util.media.HlsVariant? = when {
        variants.isEmpty() -> null
        pref == "auto" -> pickAutoHlsVariant(variants, measuredSpeed)
        else -> {
            val h = pref.toIntOrNull() ?: 0
            variants.firstOrNull { it.height in 1..h } ?: variants.last()
        }
    }
    hlsSelectedKey = if (variants.isEmpty() || pref == "auto") "auto" else chosen?.let { hlsKey(it) } ?: "auto"
    hlsCurrentBandwidth = chosen?.bandwidth
    controller.setOnlineStream(true)
    controller.setDirectStream(true)
    // CloudStream providers get ExoPlayer's 2.5 s / 5 s, Vega providers react-native-video's 1.5 s / 3 s
    val vegaStream = (com.example.util.media.PluginPlaybackSessions.get(stream.link) ?: pluginSession)?.plugin?.isCloudStream == false
    if (vegaStream) controller.setProviderVod(true, 1.5, 3.0) else controller.setProviderVod(true)
    // quality list not readable (request failed / not a master playlist): xe would pick the HIGHEST rendition, which a
    // server that only just connects cannot deliver fast enough -> start at a rate the connection can hold
    val blindCap: Long? = if (variants.isEmpty() && com.example.util.media.HlsVariants.looksLikeHls(stream.link, stream.type)) {
        val kbps = try {
            val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            cm.getNetworkCapabilities(cm.activeNetwork)?.linkDownstreamBandwidthKbps ?: 0
        } catch (_: Throwable) { 0 }
        if (kbps > 0) (kbps * 600L).coerceIn(800_000L, 4_000_000L) else 2_500_000L
    } else null
    controller.setHlsBitrate(chosen?.bandwidth ?: blindCap)
    val finalHeaders = resolveStreamHeaders(stream)
    networkRequestHeaders = finalHeaders
    controller.setNetworkRequestHeaders(finalHeaders)
    // the old video kept playing while the quality list was read: continue from where it is NOW, not from where it was
    val resumeMs = if (followPosition) maxOf(startMs, controller.currentPositionMs.value) else startMs
    controller.loadVideo(stream.link, resumeMs)
    controller.play()
    addMissingHlsRenditions(stream, key ?: lastLoadedVideoKey)
}

/** Opens a direct stream: a provider (media plugin) stream with its quality list, or an imported IPTV channel as before. */
internal suspend fun VideoPlayerScreenState.openDirectStream(path: String, startMs: Long, key: String) {
    val session = com.example.util.media.PluginPlaybackSessions.get(path)
    val stream = session?.servers?.firstOrNull { it.link == path }
    if (session == null || stream == null) {
        com.example.util.StreamEntryStore.attach(context)
        val savedHeaders = providerHeaders(path)
        networkRequestHeaders = savedHeaders
        controller.setNetworkRequestHeaders(savedHeaders)
        controller.setOnlineStream(true)
        controller.setDirectStream(true)
        controller.loadVideo(path, startPositionMs = startMs)
        controller.play()
        // a torrent that is streamed while it downloads: its own subtitle files (embedded tracks come with the container)
        com.example.torrent.TorrentStreamer.subtitlesFor(path).takeIf { it.isNotEmpty() }?.let { attachPluginSubtitles(it, key) }
    } else {
        openPluginStream(stream, startMs, key)
        attachPluginSubtitles(session.subtitles, key)
    }
}

/**
 * Online Video: the same chapters and subtitle tracks the download panel lists (yt-dlp) are added once they are known,
 * next to what the player already got from the video page. Nothing is switched on by itself.
 */
internal suspend fun VideoPlayerScreenState.addOnlineExtras(watchUrl: String, key: String) {
    if (!com.example.BuildConfig.ENABLE_YTDLP || !com.example.ytdlp.YtdlpManager.isInstalled(context)) return
    val info = com.example.download.MediaProbe.probe(context, watchUrl.replace("music.youtube.com", "www.youtube.com"), forPlayback = true).getOrNull() ?: return
    if (lastLoadedVideoKey != key) return
    val pb = onlinePlayback ?: return
    if (pb.pageUrl != watchUrl) return
    if (info.chapters.size > pb.chapters.size) {
        val updated = pb.copy(chapters = info.chapters.map { com.example.util.OnlineChapterInfo(it.title, it.startMs) })
        onlinePlayback = updated
        controller.updateExternalChapters(onlineChaptersOf(updated))
    }
    val have = pb.subtitles.map { it.language.lowercase().removeSuffix("-orig") }.toSet()
    val extra = info.subtitles
        .filter { it.language.lowercase().removeSuffix("-orig") !in have }
        .map { com.example.util.media.MediaSubtitle(it.name, it.language, it.url) }
    if (extra.isNotEmpty()) attachPluginSubtitles(extra, key)
}

/** Resolves the stream URLs and starts playback. The existing buffering spinner runs until the first frame. */
internal suspend fun VideoPlayerScreenState.startOnlinePlayback(watchUrl: String, startMs: Long, key: String) {
    controller.setOnlineStream(true)
    // Keep trying (the buffering spinner stays on) instead of giving up on the first failure: a slow / blocked request often
    // works on the next try. Only after about a minute of failures the message is shown.
    var pb = OnlineVideoService.resolvePlayback(watchUrl)
    var attempt = 1
    while (pb == null && attempt < 12) {
        if (lastLoadedVideoKey != key) return
        delay(minOf(600L * attempt, 4000L))
        if (lastLoadedVideoKey != key) return
        attempt++
        pb = OnlineVideoService.resolvePlayback(watchUrl, forceRefresh = true)
    }
    if (lastLoadedVideoKey != key) return
    if (pb == null) {
        controller.restoreReadyAfterFailedSwitch()
        Toast.makeText(context, "Could not load this video. Check your internet connection.", Toast.LENGTH_LONG).show()
        return
    }
    beginResolvedPlayback(pb, startMs, emptyMap())
    attachPluginSubtitles(pb.subtitles, key)
    coroutineScope.launch {
        try {
            withContext(Dispatchers.IO) { controller.awaitFileLoaded(8000L) }
            delay(800L)
            if (lastLoadedVideoKey == key) addOnlineExtras(watchUrl, key)
        } catch (_: kotlinx.coroutines.CancellationException) {
        } catch (_: Throwable) {}
    }
}

/**
 * A link pasted in the Network tab: resolved (the Network tab already resolved it, so this is normally an
 * instant cache hit) and then played by the SAME xe player and controls as every other video.
 */
internal suspend fun VideoPlayerScreenState.startNetworkPlayback(pageUrl: String, startMs: Long, key: String) {
    controller.setOnlineStream(true)
    val stream = com.example.util.NetworkStreamResolver.resolve(context, pageUrl)
    if (lastLoadedVideoKey != key) return
    if (stream == null || stream.isAudio) {
        Toast.makeText(
            context,
            if (stream == null) (com.example.util.NetworkStreamResolver.lastError ?: "This video can't play") else "Open this audio link from the audio player.",
            Toast.LENGTH_LONG
        ).show()
        return
    }
    val web = stream.web
    if (web != null) {
        // website link: the streams were checked already, quality / audio tracks / chapters / subtitles come with them
        controller.setDirectStream(false)
        beginResolvedPlayback(web.playback, startMs, web.headers, webLink = true)
        attachPluginSubtitles(web.subtitles, key)
        return
    }
    controller.setOnlineStream(true)
    controller.setDirectStream(true)
    controller.setWebLinkStream(true) // direct file links are also opened through the app's own connection (WebStreamProxy)
    controller.setYtdlpStream(false)
    controller.setNetworkRequestHeaders(stream.headers)
    controller.loadVideo(stream.videoUrl, startMs)
    controller.play()
}

/** Media plugin quality menu: opens the same movie / episode in another quality of that website, from the same second. */
internal fun VideoPlayerScreenState.switchPluginQuality(label: String) {
    val session = pluginSession ?: return
    val video = currentVideo ?: return
    if (label == pluginQuality) return
    val choice = session.choices.firstOrNull { it.quality == label } ?: return
    val pos = controller.currentPositionMs.value
    val loadKey = lastLoadedVideoKey
    session.manualChoice = true
    controller.markInitialStreamLoading()
    coroutineScope.launch {
        Toast.makeText(context, "Loading $label…", Toast.LENGTH_SHORT).show()
        val result = com.example.util.media.MediaPlayback.resolveChoice(
            context, session.plugin, choice, session.episodeIndex, session.episodeTitle, session.isSeries
        )
        val stream = result.getOrNull()
        if (stream == null) {
            controller.restoreReadyAfterFailedSwitch()
            Toast.makeText(context, "Could not load $label: " + (result.exceptionOrNull()?.message ?: "unknown error"), Toast.LENGTH_LONG).show()
            return@launch
        }
        if (lastLoadedVideoKey != loadKey) return@launch
        // registers the new URL's headers (User-Agent / Referer) exactly like the first load
        com.example.util.media.MediaPlayback.toVideoItem(context, session.plugin, video.displayName, video.thumbnailUrl.orEmpty(), stream, session)
        session.selectedQuality = label
        pluginQuality = label
        pluginServerIndex = session.selectedServer
        ServerReputationStore.rememberChoice(context, session.plugin.value, "", stream.server, stream.quality ?: label)
        openPluginStream(stream, pos, loadKey, followPosition = true)
        attachPluginSubtitles(stream.subtitles, loadKey)
    }
}

/**
 * Providers list ONE link per quality of the same server (like CloudStream's own link list). When the playing stream
 * has no quality list of its own, those links are the qualities of the server that plays: (server index, link).
 */
internal fun VideoPlayerScreenState.sameServerQualities(): List<Pair<Int, com.example.util.media.MediaStream>> {
    val session = pluginSession ?: return emptyList()
    val cur = session.servers.getOrNull(pluginServerIndex) ?: return emptyList()
    val name = cur.server.trim()
    val list = session.servers.withIndex()
        .filter { (_, st) -> st.server.trim().equals(name, ignoreCase = true) && !st.quality.isNullOrBlank() }
        .map { it.index to it.value }
    return if (list.size > 1) list else emptyList()
}

/** Server list: plays the same movie / episode from another source of the website, from the same second. */
internal fun VideoPlayerScreenState.switchPluginServer(index: Int, automatic: Boolean = false) {
    val session = pluginSession ?: return
    val video = currentVideo ?: return
    val st = session.servers.getOrNull(index) ?: return
    if (index == session.selectedServer && !automatic) return

    if (!automatic) {
        session.manualChoice = true
        // the next episodes start with this server (and its quality) too, so it never has to be chosen again
        ServerReputationStore.rememberChoice(context, session.plugin.value, "", st.server, st.quality)
    } else {
        session.servers.getOrNull(session.selectedServer)?.let { prev ->
            ServerReputationStore.recordFailure(context, session.plugin.value, prev.server)
        }
    }

    allServersFailed = false
    session.selectedServer = index
    controller.markInitialStreamLoading()
    val pos = controller.currentPositionMs.value
    val loadKey = lastLoadedVideoKey
    coroutineScope.launch {
        Toast.makeText(context, if (automatic) "Switching server…" else "Switching to ${st.server}…", Toast.LENGTH_SHORT).show()
        com.example.util.media.MediaPlayback.toVideoItem(context, session.plugin, video.displayName, video.thumbnailUrl.orEmpty(), st, session)
        pluginServerIndex = session.selectedServer
        controller.clearError()
        openPluginStream(st, pos, loadKey, followPosition = true)
        attachPluginSubtitles(session.subtitles, loadKey)
    }
}

/**
 * Automatic failover: the server that plays is bad (error / buffering / stall). All the OTHER servers are checked at
 * the same time (parallel race) and the first one that works takes over from the same second, instead of trying
 * them one after another. When none proves to work, the next untried server is opened anyway; Retry shows only when
 * every server has failed.
 */
internal fun VideoPlayerScreenState.failoverToWorkingServer() {
    val session = pluginSession ?: return
    if (failoverRunning) return
    failoverRunning = true
    val current = session.servers.getOrNull(session.selectedServer)
    current?.let { failedServerLinks.add(it.link) }
    coroutineScope.launch {
        try {
            val remaining = session.servers.filter { it.link !in failedServerLinks }
            if (remaining.isEmpty()) {
                allServersFailed = true
                return@launch
            }
            val outcome = try {
                withContext(Dispatchers.IO) {
                    com.example.util.media.StreamProbe.verify(context, session.plugin.value, remaining)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            outcome?.failures?.forEach { (linkUrl, reason) ->
                session.serverFailureReasons[linkUrl] = reason
            }
            val pick = if (outcome != null && outcome.anyWorks) outcome.ordered.firstOrNull() else remaining.firstOrNull()
            val index = pick?.let { p -> session.servers.indexOfFirst { it.link == p.link } } ?: -1
            if (index < 0) {
                val details = session.servers.map { s ->
                    com.example.util.media.ServerFailureDetail(
                        server = s.server,
                        quality = s.quality,
                        reason = session.serverFailureReasons[s.link] ?: "Did not play"
                    )
                }
                val diag = com.example.util.media.MediaPlayback.diagnoseFailure(null, details)
                playerNotificationMessage = "${diag.title}: ${diag.summary}"
                playerNotificationKey++
                allServersFailed = true
            } else {
                val prevReason = current?.let { session.serverFailureReasons[it.link] }
                val nextServerName = session.servers[index].server
                playerNotificationMessage = if (!prevReason.isNullOrBlank()) {
                    "${current.server} failed ($prevReason) · switching to $nextServerName"
                } else {
                    "Switching to $nextServerName…"
                }
                playerNotificationKey++
                switchPluginServer(index, automatic = true)
            }
        } finally {
            failoverRunning = false
        }
    }
}

/** Quality list of an HLS provider stream: "auto" (adaptive bitrate) or one rendition; remembered for the next episodes. */
internal fun VideoPlayerScreenState.switchHlsQuality(key: String) {
    val variants = hlsVariants
    if (variants.isEmpty() || key == hlsSelectedKey) return
    val pos = controller.currentPositionMs.value
    if (key == "auto") {
        controller.markInitialStreamLoading()
        hlsSelectedKey = "auto"
        pluginVideoPrefs.edit().putString("hls_pref", "auto").apply()
        val current = pluginSession?.let { it.servers.getOrNull(it.selectedServer) }
        coroutineScope.launch {
            val speed = if (current != null) measureHlsSpeed(variants, current) else null
            applyHlsVariant(pickAutoHlsVariant(variants, speed), controller.currentPositionMs.value.coerceAtLeast(pos))
        }
        return
    }
    val v = variants.firstOrNull { hlsKey(it) == key } ?: return
    controller.markInitialStreamLoading()
    hlsSelectedKey = key
    pluginVideoPrefs.edit().putString("hls_pref", v.height.toString()).apply()
    applyHlsVariant(v, pos)
}

/** Loads [q] at the current position (same moment, same audio track) without touching the saved preference. */
internal fun VideoPlayerScreenState.applyOnlineQuality(q: OnlineVideoQuality) {
    val pb = onlinePlayback ?: return
    controller.markInitialStreamLoading()
    val pos = controller.currentPositionMs.value
    val audioIdx = controller.currentOnlineAudioIndex()
    selectedOnlineQuality = q.label
    val audios = if (q.isVideoOnly) pb.audios.map { OnlineAudioSource(it.url, it.title, it.language) } else emptyList()
    controller.setOnlineStream(true, audios, audioIdx, onlineChaptersOf(pb))
    if (webLinkPlayback) controller.setWebLinkStream(true)
    if (networkRequestHeaders.isNotEmpty()) controller.setNetworkRequestHeaders(networkRequestHeaders)
    controller.loadVideo(q.url, pos)
    controller.play()
}

/** Quality menu: "Auto" or a fixed quality. Either way the stream is reloaded at the same second. */
internal fun VideoPlayerScreenState.switchOnlineQuality(label: String) {
    val pb = onlinePlayback ?: return
    if (label == OnlineVideoService.AUTO_QUALITY) {
        onlineAutoMode = true
        onlinePrefs.edit().putString("quality", OnlineVideoService.AUTO_QUALITY).apply()
        val target = OnlineVideoService.pickAutoQuality(context, pb.qualities) ?: return
        if (target.label != selectedOnlineQuality) applyOnlineQuality(target)
        return
    }
    val q = pb.qualities.firstOrNull { it.label == label } ?: return
    onlineAutoMode = false
    onlinePrefs.edit().putString("quality", label).apply()
    if (q.label == selectedOnlineQuality) return
    applyOnlineQuality(q)
}
