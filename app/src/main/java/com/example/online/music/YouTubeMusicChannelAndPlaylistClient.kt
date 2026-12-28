package com.example.util

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.json.JSONObject
import org.json.JSONArray
import java.util.Locale

/**
 * YouTube channel/posts browsing, playlist & Spotify track resolution & thumbnail/URL helpers for [OnlineMusicService].
 * Feature: Online Music & Video NewPipe search/streaming (`OnlineMusicService`).
 * Entry point: `online/music/YouTubeMusicSearchService.kt`.
 * Documented in: `brain/categories/online-music-and-video.md`.
 */
internal suspend fun OnlineMusicService.fetchChannelDetailImpl(channelUrl: String): OnlineChannelDetail? = withContext(Dispatchers.IO) {
    try {
        ensureInit()
        val service = ServiceList.YouTube
        val info = service.getChannelExtractor(channelUrl)
        info.fetchPage()

        val tabs = try { info.tabs ?: emptyList() } catch (_: Throwable) { emptyList() }
        val sections = mutableListOf<OnlineChannelSection>()
        var videosTab: ListLinkHandler? = null
        var playlistsTab: ListLinkHandler? = null

        tabs.forEach { tab ->
            val filters = try { tab.contentFilters } catch (_: Throwable) { emptyList<String>() }
            when {
                filters.contains(ChannelTabs.VIDEOS) -> {
                    videosTab = tab
                    sections.add(OnlineChannelSection("videos", "Tracks", tab))
                }
                filters.contains(ChannelTabs.PLAYLISTS) -> {
                    playlistsTab = tab
                    sections.add(OnlineChannelSection("playlists", "Playlists", tab))
                }
                filters.contains("shorts") -> {
                    sections.add(OnlineChannelSection("shorts", "Shorts", tab))
                }
            }
        }

        val initialTracks = videosTab?.let { handler ->
            try {
                val tabExtractor = service.getChannelTabExtractor(handler)
                tabExtractor.fetchPage()
                val page = tabExtractor.initialPage
                val items = page.items.filterIsInstance<StreamInfoItem>()
                    .filter { it.duration > 0L }
                    .map { it.toOnlineTrackResult() }
                OnlineChannelTrackPage(
                    items = items,
                    nextPage = if (page.hasNextPage()) page.nextPage else null,
                    hasNextPage = page.hasNextPage()
                )
            } catch (e: Exception) {
                Log.e(TAG, "Channel tracks tab failed: ${e.message}", e)
                null
            }
        } ?: OnlineChannelTrackPage(emptyList(), null, false)

        val playlists = playlistsTab?.let { handler ->
            try {
                val tabExtractor = service.getChannelTabExtractor(handler)
                tabExtractor.fetchPage()
                tabExtractor.initialPage.items.filterIsInstance<PlaylistInfoItem>().map { pl ->
                    val streamCount = try { pl.streamCount } catch (_: Throwable) { -1L }
                    OnlineChannelPlaylist(
                        playlistUrl = pl.url,
                        name = pl.name?.takeIf { it.isNotBlank() } ?: "Playlist",
                        thumbnailUrl = try { extractBestThumbnailUrl(pl.thumbnails, null) } catch (_: Throwable) { null },
                        trackCountText = if (streamCount >= 0) "$streamCount tracks" else null
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Channel playlists tab failed: ${e.message}", e)
                emptyList()
            }
        } ?: emptyList()

        val subCount = try { info.subscriberCount } catch (_: Throwable) { -1L }
        val avatar = try { extractBestThumbnailUrl(info.avatars, null) } catch (_: Throwable) { null }
        val desc = try { info.description?.takeIf { it.isNotBlank() } } catch (_: Throwable) { null }
        val banner = try { extractBestThumbnailUrl(info.banners, null) } catch (_: Throwable) { null }
        val verified = try { info.isVerified } catch (_: Throwable) { false }

        OnlineChannelDetail(
            channelUrl = channelUrl,
            name = info.name?.takeIf { it.isNotBlank() } ?: "Channel",
            handle = null,
            avatarUrl = avatar,
            subscriberCountText = if (subCount >= 0) "${formatCount(subCount)} subscribers" else null,
            description = desc,
            availableSections = sections,
            initialTracks = initialTracks,
            playlists = playlists,
            bannerUrl = banner,
            isVerified = verified
        )
    } catch (e: Exception) {
        Log.e(TAG, "fetchChannelDetail failed for $channelUrl: ${e.message}", e)
        null
    }
}

/** First page of any channel tab (used by the Shorts tab). Shorts may report no duration, so none are dropped. */
internal suspend fun OnlineMusicService.fetchChannelSectionTracksImpl(section: OnlineChannelSection): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
    try {
        ensureInit()
        val tabExtractor = ServiceList.YouTube.getChannelTabExtractor(section.linkHandler)
        tabExtractor.fetchPage()
        tabExtractor.initialPage.items.filterIsInstance<StreamInfoItem>().map { it.toOnlineTrackResult() }
    } catch (e: Exception) {
        Log.e(TAG, "fetchChannelSectionTracks failed: ${e.message}", e)
        emptyList()
    }
}

internal suspend fun OnlineMusicService.fetchNextChannelTrackPageImpl(section: OnlineChannelSection, nextPage: Page): OnlineChannelTrackPage = withContext(Dispatchers.IO) {
    try {
        ensureInit()
        val service = ServiceList.YouTube
        val tabExtractor = service.getChannelTabExtractor(section.linkHandler)
        val page = tabExtractor.getPage(nextPage)
        val items = page.items.filterIsInstance<StreamInfoItem>()
            .filter { it.duration > 0L }
            .map { it.toOnlineTrackResult() }
        OnlineChannelTrackPage(
            items = items,
            nextPage = if (page.hasNextPage()) page.nextPage else null,
            hasNextPage = page.hasNextPage()
        )
    } catch (e: Exception) {
        Log.e(TAG, "fetchNextChannelTrackPage failed: ${e.message}", e)
        OnlineChannelTrackPage(emptyList(), null, false)
    }
}

// ---------- Channel helpers used by Subscribe / recommendations / video count ----------
private val latestVideosCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<OnlineTrackResult>>>()
private val videoCountCache = java.util.concurrent.ConcurrentHashMap<String, String>()
private const val LATEST_VIDEOS_TTL_MS = 10 * 60 * 1000L

internal fun OnlineMusicService.findVideosTab(info: org.schabi.newpipe.extractor.channel.ChannelExtractor): ListLinkHandler? {
    val tabs = try { info.tabs ?: emptyList() } catch (_: Throwable) { emptyList() }
    return tabs.firstOrNull { tab ->
        try { tab.contentFilters.contains(ChannelTabs.VIDEOS) } catch (_: Throwable) { false }
    }
}

/** Newest uploads of a channel (first page of its Videos tab). Cached for a few minutes. */
internal suspend fun OnlineMusicService.fetchChannelLatestVideosImpl(channelUrl: String, limit: Int = 4): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
    latestVideosCache[channelUrl]?.let { (t, v) ->
        if (System.currentTimeMillis() - t < LATEST_VIDEOS_TTL_MS) return@withContext v.take(limit)
    }
    try {
        ensureInit()
        val service = ServiceList.YouTube
        val info = service.getChannelExtractor(channelUrl)
        info.fetchPage()
        val handler = findVideosTab(info) ?: return@withContext emptyList<OnlineTrackResult>()
        val tabExtractor = service.getChannelTabExtractor(handler)
        tabExtractor.fetchPage()
        val items = tabExtractor.initialPage.items.filterIsInstance<StreamInfoItem>()
            .filter { it.duration > 0L }
            .take(8)
            .map { it.toOnlineTrackResult() }
        latestVideosCache[channelUrl] = System.currentTimeMillis() to items
        items.take(limit)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Log.e(TAG, "fetchChannelLatestVideos failed for $channelUrl: ${e.message}", e)
        emptyList()
    }
}

/**
 * Total number of videos a channel has uploaded, as display text ("128 videos", "1.2K videos").
 * NewPipeExtractor has no "video count" field for a channel, so the Videos tab is paged through in the
 * background. At most [maxPages] pages are read; a longer channel is shown as "1.8K+ videos".
 */
internal suspend fun OnlineMusicService.fetchChannelVideoCountTextImpl(channelUrl: String, maxPages: Int = 60): String? = withContext(Dispatchers.IO) {
    videoCountCache[channelUrl]?.let { return@withContext it }
    try {
        ensureInit()
        val service = ServiceList.YouTube
        val info = service.getChannelExtractor(channelUrl)
        info.fetchPage()
        val handler = findVideosTab(info) ?: return@withContext null
        val tabExtractor = service.getChannelTabExtractor(handler)
        tabExtractor.fetchPage()
        var page = tabExtractor.initialPage
        var total = page.items.count { it is StreamInfoItem && it.duration > 0L }
        var pages = 1
        var complete = true
        while (page.hasNextPage()) {
            if (pages >= maxPages) { complete = false; break }
            ensureActive()
            page = tabExtractor.getPage(page.nextPage)
            total += page.items.count { it is StreamInfoItem && it.duration > 0L }
            pages++
        }
        val text = "${formatCount(total.toLong())}${if (complete) "" else "+"} ${if (total == 1 && complete) "video" else "videos"}"
        videoCountCache[channelUrl] = text
        text
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Log.e(TAG, "fetchChannelVideoCountText failed for $channelUrl: ${e.message}", e)
        null
    }
}

/**
 * YouTube Music playlists ([albums] = false) or albums / EPs ([albums] = true) for a text, for the online music home.
 * Returns an empty list when nothing is found or the network fails.
 */
/**
 * The channel of an artist by name: YouTube Music artists first, normal channels second. Unlike the strict channel filter of the
 * normal search, the first real match is taken, so an artist page always has something to open.
 */
internal suspend fun OnlineMusicService.searchArtistChannelImpl(name: String): OnlineChannelResult? = withContext(Dispatchers.IO) {
    try {
        ensureInit()
        val service = ServiceList.YouTube
        fun clean(x: String) = x.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
        val wanted = clean(name)
        val found = ArrayList<ChannelInfoItem>()
        for (filter in listOf("channels", "music_artists")) {
            try {
                val handler = service.searchQHFactory.fromQuery(name, listOf(filter), "")
                val extractor = service.getSearchExtractor(handler)
                extractor.fetchPage()
                found += extractor.initialPage.items.filterIsInstance<ChannelInfoItem>().take(6)
            } catch (t: CancellationException) {
                throw t
            } catch (_: Throwable) {
            }
        }
        // the artist's own channel: same name, verified, most subscribers ("- Topic" channels have no real subscriber count)
        val best = found.distinctBy { it.url }.maxWithOrNull(
            compareBy<ChannelInfoItem>(
                { val n = clean(it.name ?: ""); if (n == wanted) 3 else if (n.contains(wanted) && !n.endsWith("topic")) 2 else if (n.contains(wanted)) 1 else 0 },
                { if (it.isVerified) 1 else 0 },
                { it.subscriberCount }
            )
        )
        best?.toOnlineChannelResult()
    } catch (t: CancellationException) {
        throw t
    } catch (_: Throwable) {
        null
    }
}

internal suspend fun OnlineMusicService.searchHomePlaylistsImpl(query: String, albums: Boolean, limit: Int = 10): List<OnlineHomePlaylist> = withContext(Dispatchers.IO) {
    try {
        ensureInit()
        val service = ServiceList.YouTube
        val filtersToTry = if (albums) listOf("music_albums", "playlists") else listOf("music_playlists", "playlists")
        val collected = ArrayList<OnlineHomePlaylist>()
        for (filter in filtersToTry) {
            if (collected.size >= limit) break
            try {
                val handler = service.searchQHFactory.fromQuery(query, listOf(filter), "")
                val extractor = service.getSearchExtractor(handler)
                extractor.fetchPage()
                extractor.initialPage.items.filterIsInstance<PlaylistInfoItem>().forEach { p ->
                    val raw = p.url?.takeIf { it.isNotBlank() } ?: return@forEach
                    val name = p.name?.takeIf { it.isNotBlank() } ?: return@forEach
                    val normUrl = if (raw.contains("/browse/VL")) {
                        val id = raw.substringAfter("/browse/VL").substringBefore("?").substringBefore("/")
                        "https://www.youtube.com/playlist?list=$id"
                    } else raw
                    if (collected.none { it.url == normUrl }) {
                        collected.add(
                            OnlineHomePlaylist(
                                url = normUrl,
                                name = name,
                                thumbnailUrl = extractBestThumbnailUrl(p.thumbnails, null),
                                owner = (p.uploaderName ?: "").cleanUploaderName(),
                                songCount = p.streamCount.coerceAtLeast(0L),
                                isAlbum = albums
                            )
                        )
                    }
                }
            } catch (t: CancellationException) {
                throw t
            } catch (_: Throwable) {}
        }
        collected.take(limit)
    } catch (t: CancellationException) {
        throw t
    } catch (_: Throwable) {
        emptyList()
    }
}

// ------------------------------------------------------------------------------------------------------------
// Channel "Posts" (community posts). The extractor library has no posts tab, so they are read from YouTube's own
// browse request. Any failure just means "no posts" - it never affects the rest of the channel page.
// ------------------------------------------------------------------------------------------------------------
private val channelIdCache = java.util.concurrent.ConcurrentHashMap<String, String>()

internal fun OnlineMusicService.resolveChannelId(channelUrl: String): String? {
    Regex("/channel/(UC[\\w-]{20,})").find(channelUrl)?.let { return it.groupValues[1] }
    channelIdCache[channelUrl]?.let { return it }
    return try {
        ensureInit()
        val ex = ServiceList.YouTube.getChannelExtractor(channelUrl)
        ex.fetchPage()
        ex.id?.also { channelIdCache[channelUrl] = it }
    } catch (_: Throwable) {
        null
    }
}

internal fun OnlineMusicService.innertubeBrowse(body: JSONObject): JSONObject? {
    return try {
        val client = JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.01.00").put("hl", "en").put("gl", "US")
        body.put("context", JSONObject().put("client", client))
        val req = OkRequest.Builder()
            .url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .header("Origin", "https://www.youtube.com")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", "2.20250101.01.00")
            .header("Cookie", "SOCS=CAI")
            .post(body.toString().toRequestBody("application/json".toMediaTypeOrNull()))
            .build()
        httpClient.newCall(req).execute().use { r ->
            if (!r.isSuccessful) null else JSONObject(r.body?.string() ?: return@use null)
        }
    } catch (t: CancellationException) {
        throw t
    } catch (_: Throwable) {
        null
    }
}

internal fun OnlineMusicService.collectKey(node: Any?, key: String, out: MutableList<JSONObject>) {
    when (node) {
        is JSONObject -> {
            val keys = node.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = node.opt(k)
                if (k == key && v is JSONObject) out.add(v) else collectKey(v, key, out)
            }
        }
        is JSONArray -> for (i in 0 until node.length()) collectKey(node.opt(i), key, out)
    }
}

internal fun OnlineMusicService.runsText(o: JSONObject?): String {
    if (o == null) return ""
    o.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
    val runs = o.optJSONArray("runs") ?: return ""
    return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
}

internal fun OnlineMusicService.lastThumbUrl(o: JSONObject?): String? {
    val arr = o?.optJSONArray("thumbnails") ?: return null
    return if (arr.length() == 0) null else arr.optJSONObject(arr.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
}

internal fun OnlineMusicService.parsePost(r: JSONObject): OnlineChannelPost? {
    val id = r.optString("postId").ifBlank { return null }
    var text = runsText(r.optJSONObject("contentText"))
    var image: String? = null
    var videoId: String? = null
    var videoTitle: String? = null
    var videoThumb: String? = null
    val att = r.optJSONObject("backstageAttachment")
    if (att != null) {
        image = lastThumbUrl(att.optJSONObject("backstageImageRenderer")?.optJSONObject("image"))
        att.optJSONObject("postMultiImageRenderer")?.optJSONArray("images")?.optJSONObject(0)
            ?.optJSONObject("backstageImageRenderer")?.optJSONObject("image")?.let { image = image ?: lastThumbUrl(it) }
        att.optJSONObject("videoRenderer")?.let { v ->
            videoId = v.optString("videoId").takeIf { it.isNotBlank() }
            videoTitle = runsText(v.optJSONObject("title"))
            videoThumb = lastThumbUrl(v.optJSONObject("thumbnail"))
        }
        att.optJSONObject("pollRenderer")?.optJSONArray("choices")?.let { ch ->
            val lines = (0 until ch.length()).map { runsText(ch.optJSONObject(it)?.optJSONObject("text")) }.filter { it.isNotBlank() }
            if (lines.isNotEmpty()) text = text + "\n" + lines.joinToString("\n") { "\u2022 $it" }
        }
    }
    if (text.isBlank() && image == null && videoId == null) return null
    return OnlineChannelPost(
        id = id,
        text = text.trim(),
        dateText = runsText(r.optJSONObject("publishedTimeText")),
        likesText = r.optJSONObject("voteCount")?.let { runsText(it) }.orEmpty().ifBlank { r.optString("voteCount") },
        imageUrl = image,
        videoUrl = videoId?.let { canonicalWatchUrl(it) },
        videoTitle = videoTitle,
        videoThumbnailUrl = videoThumb
    )
}

internal fun OnlineMusicService.parsePostPage(root: JSONObject): OnlineChannelPostPage {
    val renderers = mutableListOf<JSONObject>()
    collectKey(root, "backstagePostRenderer", renderers)
    val posts = renderers.mapNotNull { try { parsePost(it) } catch (_: Throwable) { null } }
    val cmds = mutableListOf<JSONObject>()
    collectKey(root, "continuationCommand", cmds)
    val token = cmds.lastOrNull()?.optString("token")?.takeIf { it.isNotBlank() }
    return OnlineChannelPostPage(posts.distinctBy { it.id }, token)
}

/** One page of a channel's posts. Pass the page's [continuation] to get the next one (null = first page). */
internal suspend fun OnlineMusicService.fetchChannelPostsImpl(channelUrl: String, continuation: String? = null): OnlineChannelPostPage = withContext(Dispatchers.IO) {
    try {
        if (continuation != null) {
            val root = innertubeBrowse(JSONObject().put("continuation", continuation)) ?: return@withContext OnlineChannelPostPage(emptyList(), null)
            return@withContext parsePostPage(root)
        }
        val id = resolveChannelId(channelUrl) ?: return@withContext OnlineChannelPostPage(emptyList(), null)
        for (params in listOf("EgVwb3N0c_IGBAoCSgA=", "Egpjb21tdW5pdHnyBgQKAkoA")) {
            val root = innertubeBrowse(JSONObject().put("browseId", id).put("params", params)) ?: continue
            val page = parsePostPage(root)
            if (page.posts.isNotEmpty()) return@withContext page
        }
        OnlineChannelPostPage(emptyList(), null)
    } catch (t: CancellationException) {
        throw t
    } catch (_: Throwable) {
        OnlineChannelPostPage(emptyList(), null)
    }
}

internal suspend fun OnlineMusicService.fetchPlaylistTracksImpl(playlistUrl: String): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
    try {
        ensureInit()
        val targetUrl = playlistUrl.replace("music.youtube.com", "www.youtube.com")
        val extractor = ServiceList.YouTube.getPlaylistExtractor(targetUrl)
        extractor.fetchPage()
        extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
            .filter { it.duration > 0L }
            .map { it.toOnlineTrackResult() }
    } catch (e: Exception) {
        Log.e(TAG, "fetchPlaylistTracks failed for $playlistUrl: ${e.message}", e)
        emptyList()
    }
}

/**
 * Resolves an ultra high-quality thumbnail URL for YouTube or Spotify tracks.
 */
internal fun OnlineMusicService.getHighQualityThumbnailUrlImpl(originalThumb: String?, videoUrl: String?): String {
    val videoIdFromUrl = if (!videoUrl.isNullOrBlank()) {
        when {
            videoUrl.contains("v=") -> videoUrl.substringAfter("v=").substringBefore("&").substringBefore("?")
            videoUrl.contains("youtu.be/") -> videoUrl.substringAfter("youtu.be/").substringBefore("?").substringBefore("&")
            videoUrl.contains("/shorts/") -> videoUrl.substringAfter("/shorts/").substringBefore("?").substringBefore("&")
            videoUrl.contains("/live/") -> videoUrl.substringAfter("/live/").substringBefore("?").substringBefore("&")
            else -> null
        }
    } else null

    val videoIdFromThumb = if (!originalThumb.isNullOrBlank()) {
        when {
            originalThumb.contains("/vi/") -> originalThumb.substringAfter("/vi/").substringBefore("/")
            originalThumb.contains("/vi_webp/") -> originalThumb.substringAfter("/vi_webp/").substringBefore("/")
            originalThumb.contains("img.youtube.com/vi/") -> originalThumb.substringAfter("img.youtube.com/vi/").substringBefore("/")
            else -> null
        }
    } else null

    val finalVideoId = videoIdFromUrl?.takeIf { it.isNotBlank() && it.length in 8..16 }
        ?: videoIdFromThumb?.takeIf { it.isNotBlank() && it.length in 8..16 }

    if (!finalVideoId.isNullOrBlank()) {
        return "https://i.ytimg.com/vi/$finalVideoId/maxresdefault.jpg"
    }

    if (!originalThumb.isNullOrBlank()) {
        if (originalThumb.contains("scdn.co/image/") || originalThumb.contains("spotifycdn.com/image/")) {
            return originalThumb
                .replace("00001e02", "0000b273")
                .replace("00004851", "0000b273")
                .replace("00000002", "0000b273")
        }
        if (originalThumb.contains("googleusercontent.com") || originalThumb.contains("yt3.ggpht.com")) {
            return originalThumb
                .replace(Regex("=s\\d+.*"), "=s800")
                .replace(Regex("=w\\d+-h\\d+.*"), "=w800-h800")
        }
        if (originalThumb.contains("/hqdefault.jpg")) {
            return originalThumb.replace("/hqdefault.jpg", "/maxresdefault.jpg")
        }
        if (originalThumb.contains("/mqdefault.jpg")) {
            return originalThumb.replace("/mqdefault.jpg", "/maxresdefault.jpg")
        }
        if (originalThumb.contains("/default.jpg")) {
            return originalThumb.replace("/default.jpg", "/maxresdefault.jpg")
        }
        return originalThumb
    }
    return ""
}

internal fun OnlineMusicService.extractBestThumbnailUrlImpl(images: List<org.schabi.newpipe.extractor.Image>?, videoUrl: String? = null): String? {
    if (images.isNullOrEmpty()) {
        return videoUrl?.let { getHighQualityThumbnailUrl(null, it).takeIf { u -> u.isNotBlank() } }
    }
    val best = images.maxByOrNull { (it.width.takeIf { w -> w > 0 } ?: 0) * (it.height.takeIf { h -> h > 0 } ?: 0) }
        ?: images.lastOrNull()
        ?: images.firstOrNull()
    val rawUrl = best?.url ?: return null
    return getHighQualityThumbnailUrl(rawUrl, videoUrl).takeIf { it.isNotBlank() } ?: rawUrl
}

/**
 * Checks if a URL or text contains a YouTube Music or Spotify link.
 */
internal fun OnlineMusicService.isMusicPlaylistOrTrackUrlImpl(url: String): Boolean {
    val lower = url.lowercase(Locale.ROOT)
    return lower.contains("music.youtube.com") ||
            lower.contains("youtube.com/playlist") ||
            lower.contains("youtube.com/watch") ||
            lower.contains("youtube.com/shorts/") ||
            lower.contains("youtu.be/") ||
            lower.contains("open.spotify.com") ||
            lower.contains("spotify.link") ||
            lower.startsWith("spotify:")
}

/**
 * Video id of a SINGLE YouTube / YouTube Music video link (watch?v=, youtu.be/, shorts/, embed/, live/),
 * or null when the link is not a single video (e.g. a pure playlist link, Spotify, ...).
 */
internal fun OnlineMusicService.extractVideoIdImpl(url: String): String? {
    val u = url.trim()
    val lower = u.lowercase(Locale.ROOT)
    if (!lower.contains("youtube.com") && !lower.contains("youtu.be")) return null
    val patterns = listOf(
        "youtu\\.be/([A-Za-z0-9_-]{11})",
        "/(?:shorts|embed|live)/([A-Za-z0-9_-]{11})",
        "[?&]v=([A-Za-z0-9_-]{11})"
    )
    for (p in patterns) {
        val m = Regex(p, RegexOption.IGNORE_CASE).find(u)
        if (m != null) return m.groupValues[1]
    }
    return null
}

internal fun OnlineMusicService.isYouTubeMusicUrlImpl(url: String): Boolean = url.lowercase(Locale.ROOT).contains("music.youtube.com")

internal fun OnlineMusicService.canonicalWatchUrlImpl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

/** Title / channel / duration / thumbnail of one shared video, used to build the player item. Null when it cannot be read. */
internal suspend fun OnlineMusicService.fetchSingleVideoInfoImpl(watchUrl: String): OnlineTrackResult? = withContext(Dispatchers.IO) {
    try {
        ensureInit()
        val info = StreamInfo.getInfo(ServiceList.YouTube, watchUrl)
        OnlineTrackResult(
            videoUrl = watchUrl,
            title = info.name?.takeIf { it.isNotBlank() } ?: watchUrl,
            artist = (info.uploaderName ?: "").cleanUploaderName(),
            durationSec = info.duration.coerceAtLeast(0L),
            thumbnailUrl = extractBestThumbnailUrl(info.thumbnails, watchUrl),
            viewCount = info.viewCount.coerceAtLeast(0L)
        )
    } catch (e: Exception) {
        Log.e(TAG, "fetchSingleVideoInfo('$watchUrl') failed: ${e.message}", e)
        null
    }
}

/**
 * Extracts an HTTP/HTTPS URL from raw shared text if present.
 */
internal fun OnlineMusicService.extractUrlFromTextImpl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val regex = "(https?://[^\\s]+)".toRegex()
    return regex.find(text)?.value?.trim() ?: if (text.startsWith("http://") || text.startsWith("https://")) text.trim() else null
}

/**
 * Fetches complete playlist metadata, track list, and 4 high-res preview thumbnails
 * for YouTube Music, YouTube, and Spotify shared links.
 */
internal suspend fun OnlineMusicService.fetchPlaylistDetailsImpl(rawUrl: String): OnlinePlaylistDetail? = withContext(Dispatchers.IO) {
    try {
        ensureInit()
        val url = rawUrl.trim()
        val isSpotify = url.contains("spotify.com") || url.startsWith("spotify:") || url.contains("spotify.link")
        if (isSpotify) {
            return@withContext fetchSpotifyPlaylistDetails(url)
        }

        // YouTube / YouTube Music playlist or album browse link
        var listId = when {
            url.contains("list=") -> url.substringAfter("list=").substringBefore("&").substringBefore("#")
            url.contains("/browse/VL") -> url.substringAfter("/browse/VL").substringBefore("?").substringBefore("/")
            else -> null
        }

        // YouTube Music Album links (/browse/MPREb...): resolve underlying playlistId (OLAK5uy_... / PL...) via InnerTube browse
        if (listId == null && url.contains("/browse/")) {
            val browseId = url.substringAfter("/browse/").substringBefore("?").substringBefore("/").trim()
            if (browseId.isNotBlank()) {
                val browseJson = innertubeBrowse(JSONObject().put("browseId", browseId))
                val match = browseJson?.toString()?.let { body ->
                    Regex("\"(?:playlistId|audioPlaylistId)\"\\s*:\\s*\"((?:OLAK|PL|RDCLAK)[^\"]+)\"").find(body)?.groupValues?.get(1)
                }
                if (!match.isNullOrBlank()) {
                    listId = match
                }
            }
        }

        // Connected account: its own (also private) playlists / liked songs / albums come with the account session
        if (listId != null && YtmSession.isConnected()) {
            val mine = try { YtmAccountClient.playlistTracks(listId) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
            if (mine != null && mine.second.isNotEmpty()) {
                return@withContext OnlinePlaylistDetail(
                    playlistUrl = url, title = mine.first, author = "YouTube Music",
                    trackCountText = "${mine.second.size} songs",
                    coverUrl = mine.second.firstOrNull()?.thumbnailUrl, tracks = mine.second,
                    previewThumbnails = mine.second.mapNotNull { it.thumbnailUrl }.distinct().take(4)
                )
            }
        }

        val targetUrl = if (listId != null) {
            "https://www.youtube.com/playlist?list=$listId"
        } else {
            url.replace("music.youtube.com", "www.youtube.com")
        }

        val extractor = ServiceList.YouTube.getPlaylistExtractor(targetUrl)
        extractor.fetchPage()

        val plTitle = extractor.name?.takeIf { it.isNotBlank() } ?: "Shared Playlist"
        val plAuthor = extractor.uploaderName?.takeIf { it.isNotBlank() } ?: "YouTube Music"

        val allItems = mutableListOf<StreamInfoItem>()
        val firstPageItems = extractor.initialPage.items.filterIsInstance<StreamInfoItem>().filter { it.duration > 0L }
        allItems.addAll(firstPageItems)

        var currentPage = extractor.initialPage
        var pageCount = 1
        while (currentPage.hasNextPage() && pageCount < 3) {
            try {
                currentPage = extractor.getPage(currentPage.nextPage)
                val more = currentPage.items.filterIsInstance<StreamInfoItem>().filter { it.duration > 0L }
                if (more.isEmpty()) break
                allItems.addAll(more)
                pageCount++
            } catch (_: Throwable) {
                break
            }
        }

        val trackResults = allItems.map { it.toOnlineTrackResult() }

        // High quality thumbnails: pick 4 random distinct tracks that have thumbnails
        val shuffled = trackResults.shuffled()
        val randomFour = shuffled.take(4).map { track ->
            getHighQualityThumbnailUrl(track.thumbnailUrl, track.videoUrl)
        }.filter { it.isNotBlank() }

        val cover = extractBestThumbnailUrl(extractor.thumbnails, null)

        OnlinePlaylistDetail(
            playlistUrl = url,
            title = plTitle,
            author = plAuthor,
            trackCountText = "${trackResults.size} tracks",
            coverUrl = cover,
            tracks = trackResults,
            previewThumbnails = randomFour,
            sourcePlatform = if (url.contains("music.youtube.com")) "YouTube Music" else "YouTube"
        )
    } catch (e: Exception) {
        Log.e(TAG, "fetchPlaylistDetails failed for $rawUrl: ${e.message}", e)
        null
    }
}

internal suspend fun OnlineMusicService.fetchSpotifyPlaylistDetails(url: String): OnlinePlaylistDetail? = withContext(Dispatchers.IO) {
    try {
        val cleanUrl = url.substringBefore("?").trim()
        val id = when {
            cleanUrl.contains("/playlist/") -> cleanUrl.substringAfter("/playlist/").substringBefore("/")
            cleanUrl.contains("/album/") -> cleanUrl.substringAfter("/album/").substringBefore("/")
            cleanUrl.contains("/track/") -> cleanUrl.substringAfter("/track/").substringBefore("/")
            else -> cleanUrl.substringAfterLast("/")
        }
        val type = when {
            cleanUrl.contains("/album/") -> "album"
            cleanUrl.contains("/track/") -> "track"
            else -> "playlist"
        }
        val embedUrl = "https://open.spotify.com/embed/$type/$id"

        val okReq = OkRequest.Builder()
            .url(embedUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
            .build()

        val html = httpClient.newCall(okReq).execute().use { resp ->
            resp.body?.string() ?: ""
        }

        val scriptMatch = Regex("<script id=\"__NEXT_DATA__\" type=\"application/json\">(.*?)</script>").find(html)
        if (scriptMatch != null) {
            val jsonStr = scriptMatch.groupValues[1]
            val root = JSONObject(jsonStr)
            val entity = root.getJSONObject("props")
                .getJSONObject("pageProps")
                .getJSONObject("state")
                .getJSONObject("data")
                .getJSONObject("entity")

            val title = entity.optString("name").ifBlank { entity.optString("title", "Spotify Playlist") }
            val author = entity.optString("subtitle", "Spotify")
            val coverSources = entity.optJSONObject("coverArt")?.optJSONArray("sources")
            val baseCover = coverSources?.optJSONObject(0)?.optString("url")
            val highResCover = baseCover?.replace("00001e02", "0000b273")?.replace("00004851", "0000b273")

            val rawTrackList = entity.optJSONArray("trackList") ?: JSONArray()
            val trackResults = mutableListOf<OnlineTrackResult>()

            for (i in 0 until rawTrackList.length()) {
                val t = rawTrackList.getJSONObject(i)
                val tTitle = t.optString("title", "Track $i")
                val tArtist = t.optString("subtitle", author)
                val durMs = t.optLong("duration", 0L)
                val uriStr = t.optString("uri", "")

                trackResults.add(
                    OnlineTrackResult(
                        videoUrl = if (uriStr.isNotBlank()) uriStr else "spotify:track:$i",
                        title = tTitle,
                        artist = tArtist,
                        durationSec = (durMs / 1000L).coerceAtLeast(0L),
                        thumbnailUrl = highResCover ?: baseCover
                    )
                )
            }
            // The Spotify track embed can expose a single entity instead of trackList.
            if (trackResults.isEmpty() && cleanUrl.contains("/track/")) {
                val durationMs = entity.optLong("duration", entity.optLong("durationMs", 0L))
                trackResults.add(
                    OnlineTrackResult(
                        videoUrl = entity.optString("uri").ifBlank { "spotify:track:$id" },
                        title = entity.optString("name").ifBlank { entity.optString("title", "Spotify Track") },
                        artist = entity.optString("subtitle").ifBlank { author },
                        durationSec = (durationMs / 1000L).coerceAtLeast(0L),
                        thumbnailUrl = highResCover ?: baseCover
                    )
                )
            }

            // Random 4 track thumbnails:
            // Fetch up to 4 track oembed thumbnails asynchronously for maximum album fidelity
            val randomTracks = if (trackResults.size >= 4) trackResults.shuffled().take(4) else trackResults
            val randomFourThumbs = mutableListOf<String>()
            for (track in randomTracks) {
                val trackId = track.videoUrl.removePrefix("spotify:track:").substringAfterLast(":")
                if (trackId.isNotBlank() && !trackId.startsWith("http")) {
                    try {
                        val oembedReq = OkRequest.Builder()
                            .url("https://open.spotify.com/oembed?url=https://open.spotify.com/track/$trackId")
                            .header("User-Agent", "Mozilla/5.0")
                            .build()
                        val oembedResp = httpClient.newCall(oembedReq).execute().use { it.body?.string() ?: "" }
                        val oembedJson = JSONObject(oembedResp)
                        val thumb = oembedJson.optString("thumbnail_url")
                        if (thumb.isNotBlank()) {
                            randomFourThumbs.add(thumb.replace("00001e02", "0000b273").replace("00004851", "0000b273"))
                        }
                    } catch (_: Throwable) {}
                }
            }
            while (randomFourThumbs.size < 4 && highResCover != null) {
                randomFourThumbs.add(highResCover)
            }

            return@withContext OnlinePlaylistDetail(
                playlistUrl = url,
                title = title,
                author = author,
                trackCountText = "${trackResults.size} tracks",
                coverUrl = highResCover ?: baseCover,
                tracks = trackResults,
                previewThumbnails = randomFourThumbs.take(4),
                sourcePlatform = "Spotify"
            )
        }
        null
    } catch (e: Exception) {
        Log.e(TAG, "fetchSpotifyPlaylistDetails failed: ${e.message}", e)
        null
    }
}
