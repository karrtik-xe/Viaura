package com.example.util

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Locale

/**
 * Singleton — Online Music search + stream-URL resolution, backed by NewPipeExtractor against
 * YouTube. Follows this project's existing singleton-object-owns-its-concern pattern
 * (see brain.md Section 13) rather than introducing a Repository-interface layer.
 *
 * RISK NOTE FOR FUTURE MAINTAINERS / AI AGENTS:
 * NewPipeExtractor's exact method/class names have shifted slightly across versions in the
 * past (YouTube periodically changes its internal API, forcing NewPipeExtractor releases).
 * If this file fails to compile after a version bump in gradle/libs.versions.toml, the fix is
 * almost always a renamed method on StreamInfo / SearchExtractor / AudioStream — the overall
 * approach below (init one Downloader, search, resolve a StreamInfo, pick an AudioStream with
 * a direct URL) remains correct even if a method name moved. Do not reintroduce Media3/ExoPlayer
 * to "fix" this — playback of the resolved URL goes through the existing MediaPlayer-based
 * AudioPlaybackManager, unchanged.
 */
object OnlineMusicService {
    internal const val TAG = "OnlineMusicService"
    internal val httpClient = OkHttpClient.Builder()
        .dispatcher(okhttp3.Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        })
        .connectionPool(okhttp3.ConnectionPool(32, 5, java.util.concurrent.TimeUnit.MINUTES))
        .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
        .dns(com.example.util.network.ViauraDns)
        .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(18, java.util.concurrent.TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile
    private var initialized = false

    internal fun resetNetworkState() {
        runCatching { httpClient.connectionPool.evictAll() }
        runCatching { com.example.util.network.ViauraDns.clearCache() }
    }

    internal fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            NewPipe.init(OkHttpNewPipeDownloader(httpClient))
            initialized = true
        }
    }

    /** The OkHttp calls of the [cancellableIo] block that runs on this thread (NewPipe calls the downloader on the caller's thread). */
    private val pendingCalls = ThreadLocal<MutableSet<okhttp3.Call>?>()

    /**
     * Runs a blocking NewPipe job on the IO threads like withContext(Dispatchers.IO) does, but when the caller is cancelled
     * (the user pressed back before the video / song was ready) the job's running network requests are cancelled at once,
     * so nothing keeps downloading in the background.
     */
    internal suspend fun <T> cancellableIo(block: () -> T): T = coroutineScope {
        val calls = java.util.concurrent.ConcurrentHashMap.newKeySet<okhttp3.Call>()
        val work = async(Dispatchers.IO) {
            pendingCalls.set(calls)
            try { block() } finally { pendingCalls.remove() }
        }
        try {
            work.await()
        } catch (e: CancellationException) {
            for (c in calls) try { c.cancel() } catch (_: Throwable) {}
            throw e
        }
    }

    /** Minimal NewPipeExtractor Downloader implementation backed by OkHttp. */
    private class OkHttpNewPipeDownloader(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val builder = OkRequest.Builder().url(request.url())
            request.headers().forEach { (name, values) ->
                values.forEach { value -> builder.addHeader(name, value) }
            }
            val bodyBytes = request.dataToSend()
            when (request.httpMethod()) {
                "GET" -> builder.get()
                "HEAD" -> builder.head()
                else -> builder.method(
                    request.httpMethod(),
                    (bodyBytes ?: ByteArray(0)).toRequestBody(null)
                )
            }
            val call = client.newCall(builder.build())
            val mine = pendingCalls.get()
            mine?.add(call)
            try {
                call.execute().use { resp ->
                    val responseBody = resp.body?.string() ?: ""
                    val headers: Map<String, List<String>> = resp.headers.toMultimap()
                    return Response(resp.code, resp.message, headers, responseBody, resp.request.url.toString())
                }
            } finally {
                mine?.remove(call)
            }
        }
    }

    data class ResolvedAudioStreamMeta(
        val watchUrl: String,
        val streamUrl: String,
        val title: String,
        val uploader: String,
        val format: String,
        val codec: String,
        val bitrateBps: Long,
        val channels: Int,
        val channelsLabel: String,
        val durationSec: Long,
        val sizeBytes: Long
    )

    data class OnlineMusicPage(
        val items: List<OnlineTrackResult>,
        val nextPage: Page?,
        val hasNextPage: Boolean,
        val searchSuggestion: String? = null,
        val isCorrectedSearch: Boolean = false,
        val channelResults: List<OnlineChannelResult> = emptyList(),
        val playlistResults: List<OnlineHomePlaylist> = emptyList()
    )

    /** Search suggestion keywords for query autocompletion dropdown. */
    suspend fun getSearchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        try {
            ensureInit()
            val extractor = ServiceList.YouTube.getSuggestionExtractor()
            extractor.suggestionList(query.trim()).take(8)
        } catch (e: Throwable) {
            Log.w(TAG, "getSearchSuggestions failed for '$query': ${e.message}")
            emptyList()
        }
    }

    internal fun parseUploadDate(dateWrapper: DateWrapper?, textualDate: String?): Long {
        if (dateWrapper != null) {
            val instant = try {
                dateWrapper.instant ?: dateWrapper.offsetDateTime()?.toInstant()
            } catch (_: Throwable) { null }
            if (instant != null) {
                return instant.toEpochMilli()
            }
        }
        if (!textualDate.isNullOrBlank()) {
            val text = textualDate.trim().lowercase(Locale.US)
            val now = System.currentTimeMillis()
            val num = Regex("\\d+").find(text)?.value?.toLongOrNull() ?: 1L
            return when {
                text.contains("second") || text.contains("just now") -> now - num * 1000L
                text.contains("minute") -> now - num * 60 * 1000L
                text.contains("hour") -> now - num * 3600 * 1000L
                text.contains("day") -> now - num * 86400 * 1000L
                text.contains("week") -> now - num * 7 * 86400 * 1000L
                text.contains("month") -> now - num * 30 * 86400 * 1000L
                text.contains("year") -> now - num * 365 * 86400 * 1000L
                else -> 0L
            }
        }
        return 0L
    }

    internal fun StreamInfoItem.toOnlineTrackResult(fallbackTitle: String = "Audio Track", fromMusicSongs: Boolean = false): OnlineTrackResult {
        val uploadEpoch = parseUploadDate(
            try { this.uploadDate } catch (_: Throwable) { null },
            try { this.textualUploadDate } catch (_: Throwable) { null }
        )
        val textual = try { this.textualUploadDate } catch (_: Throwable) { null }
        return OnlineTrackResult(
            videoUrl = this.url,
            title = this.name?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            artist = (this.uploaderName ?: "").cleanUploaderName(),
            durationSec = this.duration.coerceAtLeast(0L),
            thumbnailUrl = extractBestThumbnailUrl(this.thumbnails, this.url),
            uploadDateText = textual,
            uploadDateEpochMs = uploadEpoch.takeIf { it > 0L },
            viewCount = this.viewCount.coerceAtLeast(0L),
            channelUrl = this.channelUrlOrNull(),
            channelAvatarUrl = this.channelAvatarOrNull(),
            isLive = try {
                this.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM ||
                    this.streamType == org.schabi.newpipe.extractor.stream.StreamType.AUDIO_LIVE_STREAM
            } catch (_: Throwable) { false },
            isOfficialSource = this.isOfficialSourceOrFalse(),
            isTopicChannel = this.isTopicChannelOrFalse(),
            thumbnailIsSquare = this.hasSquareThumbnail(),
            fromMusicSongsFilter = fromMusicSongs
        )
    }

    /** Safe YouTube Music `music_songs` search with fallback to empty list if filter unavailable. */
    suspend fun searchMusicSongs(query: String, limit: Int = 20): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        ensureInit()
        val service = ServiceList.YouTube
        val songsItems = try {
            val handler = service.searchQHFactory.fromQuery(query, listOf("music_songs"), "")
            val ex = service.getSearchExtractor(handler)
            ex.fetchPage()
            ex.initialPage.items.filterIsInstance<StreamInfoItem>().take(limit).map {
                it.toOnlineTrackResult(query, fromMusicSongs = true)
            }
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            Log.w(TAG, "MUSIC_SONGS filter unavailable, falling back: ${t.message}")
            emptyList()
        }
        if (songsItems.isNotEmpty()) return@withContext songsItems
        return@withContext search(query).take(limit)
    }

    /** Search YouTube for Online Music (Otube): runs MUSIC_SONGS first, merges normal search, ranks originals on top. */
    suspend fun searchMusicPage(query: String): Pair<SearchExtractor, OnlineMusicPage> = withContext(Dispatchers.IO) {
        if (query.isBlank()) {
            val dummyExtractor = ServiceList.YouTube.getSearchExtractor(ServiceList.YouTube.searchQHFactory.fromQuery(""))
            return@withContext Pair(dummyExtractor, OnlineMusicPage(emptyList(), null, false))
        }
        ensureInit()
        val service = ServiceList.YouTube
        coroutineScope {
            val songsJob = async {
                try {
                    val handler = service.searchQHFactory.fromQuery(query, listOf("music_songs"), "")
                    val ex = service.getSearchExtractor(handler)
                    ex.fetchPage()
                    ex.initialPage.items.filterIsInstance<StreamInfoItem>().map {
                        it.toOnlineTrackResult(query, fromMusicSongs = true)
                    }
                } catch (t: CancellationException) {
                    throw t
                } catch (t: Throwable) {
                    Log.w(TAG, "MUSIC_SONGS fallback in searchMusicPage: ${t.message}")
                    emptyList()
                }
            }
            val normalJob = async {
                val queryHandler = service.searchQHFactory.fromQuery(query)
                val extractor: SearchExtractor = service.getSearchExtractor(queryHandler)
                extractor.fetchPage()
                extractor to extractor.initialPage
            }
            val playlistsJob = async {
                try {
                    searchHomePlaylists(query, albums = false, limit = 8)
                } catch (t: CancellationException) {
                    throw t
                } catch (_: Throwable) {
                    emptyList()
                }
            }

            val songsResults = songsJob.await()
            val (extractor, initialPage) = normalJob.await()
            val musicPlaylists = playlistsJob.await()
            val pagePlaylists = initialPage.items
                .filterIsInstance<org.schabi.newpipe.extractor.playlist.PlaylistInfoItem>()
                .mapNotNull { p ->
                    val name = p.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    OnlineHomePlaylist(
                        url = p.url,
                        name = name,
                        thumbnailUrl = extractBestThumbnailUrl(p.thumbnails, null),
                        owner = (p.uploaderName ?: "").cleanUploaderName(),
                        songCount = p.streamCount.coerceAtLeast(0L),
                        isAlbum = false
                    )
                }
            val combinedPlaylists = (musicPlaylists + pagePlaylists).distinctBy { it.url }.take(10)
            val normalResults = initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .map { it.toOnlineTrackResult(query, fromMusicSongs = false) }

            // Merge Songs-filter first, then normal search (keeping fromMusicSongsFilter = true when in Songs results)
            val byUrl = LinkedHashMap<String, OnlineTrackResult>()
            for (r in songsResults) byUrl.putIfAbsent(r.videoUrl, r)
            for (r in normalResults) {
                val prev = byUrl[r.videoUrl]
                if (prev == null) byUrl[r.videoUrl] = r
                else if (prev.viewCount == 0L && r.viewCount > 0L) {
                    byUrl[r.videoUrl] = r.copy(fromMusicSongsFilter = true, isTopicChannel = r.isTopicChannel || prev.isTopicChannel)
                }
            }

            val channelResults = OnlineSearchRanker.relevantChannels(
                query,
                initialPage.items.filterIsInstance<ChannelInfoItem>().map { it.toOnlineChannelResult() }
            )
            val searchSuggestion = try { extractor.searchSuggestion } catch (_: Throwable) { null }
            val isCorrected = try { extractor.isCorrectedSearch } catch (_: Throwable) { false }
            var ranked = OnlineSearchRanker.rankAudio(query, byUrl.values.toList())
            if (ranked.take(6).none { it.isOfficialSource || it.isTopicChannel } && ranked.size < 12 && query.trim().length >= 3) {
                val extra = try {
                    kotlinx.coroutines.withTimeoutOrNull(2200L) {
                        val ex = service.getSearchExtractor(service.searchQHFactory.fromQuery(query.trim() + " official audio"))
                        ex.fetchPage()
                        ex.initialPage.items.filterIsInstance<StreamInfoItem>()
                            .map { it.toOnlineTrackResult(query, fromMusicSongs = false) }
                            .filter { it.isOfficialSource || it.isTopicChannel }
                    }
                } catch (t: CancellationException) { throw t } catch (_: Throwable) { null }
                if (!extra.isNullOrEmpty()) {
                    val have = ranked.map { it.videoUrl }.toSet()
                    ranked = OnlineSearchRanker.rankAudio(query, ranked + extra.filter { it.videoUrl !in have })
                }
            }
            val page = OnlineMusicPage(
                items = ranked,
                nextPage = if (initialPage.hasNextPage()) initialPage.nextPage else null,
                hasNextPage = initialPage.hasNextPage(),
                searchSuggestion = searchSuggestion,
                isCorrectedSearch = isCorrected,
                channelResults = channelResults,
                playlistResults = combinedPlaylists
            )
            Pair(extractor, page)
        }
    }

    /** Search YouTube for Online Video (Vitube): puts original/verified creator & popular originals first, with channel fallback. */
    suspend fun searchVideoPage(query: String): Pair<SearchExtractor, OnlineMusicPage> = withContext(Dispatchers.IO) {
        if (query.isBlank()) {
            val dummyExtractor = ServiceList.YouTube.getSearchExtractor(ServiceList.YouTube.searchQHFactory.fromQuery(""))
            return@withContext Pair(dummyExtractor, OnlineMusicPage(emptyList(), null, false))
        }
        ensureInit()
        val service = ServiceList.YouTube
        val queryHandler = service.searchQHFactory.fromQuery(query)
        val extractor: SearchExtractor = service.getSearchExtractor(queryHandler)
        extractor.fetchPage()
        val initialPage = extractor.initialPage
        val results = initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .map { it.toOnlineTrackResult(query, fromMusicSongs = false) }
        val channelResults = OnlineSearchRanker.relevantChannels(
            query,
            initialPage.items.filterIsInstance<ChannelInfoItem>().map { it.toOnlineChannelResult() }
        )
        val searchSuggestion = try { extractor.searchSuggestion } catch (_: Throwable) { null }
        val isCorrected = try { extractor.isCorrectedSearch } catch (_: Throwable) { false }

        var ranked = try {
            OnlineSearchRanker.rankVideos(query, results)
        } catch (_: Throwable) {
            results
        }

        // If no matching official/creator channel upload appeared in the first batch, merge top/popular videos from matching channel
        if (query.trim().length >= 3 && ranked.take(5).none { it.isOfficialSource }) {
            val mergedExtra = try {
                kotlinx.coroutines.withTimeoutOrNull(2200L) {
                    val ch = channelResults.firstOrNull() ?: searchArtistChannel(query.trim())
                    if (ch != null) {
                        fetchChannelLatestVideos(ch.channelUrl, 6)
                    } else emptyList()
                }
            } catch (t: CancellationException) {
                throw t
            } catch (_: Throwable) {
                null
            }
            if (!mergedExtra.isNullOrEmpty()) {
                val have = ranked.map { it.videoUrl }.toSet()
                ranked = try {
                    OnlineSearchRanker.rankVideos(query, ranked + mergedExtra.filter { it.videoUrl !in have })
                } catch (_: Throwable) {
                    ranked
                }
            }
        }
        val page = OnlineMusicPage(
            items = ranked,
            nextPage = if (initialPage.hasNextPage()) initialPage.nextPage else null,
            hasNextPage = initialPage.hasNextPage(),
            searchSuggestion = searchSuggestion,
            isCorrectedSearch = isCorrected,
            channelResults = channelResults
        )
        Pair(extractor, page)
    }

    internal fun ChannelInfoItem.toOnlineChannelResult(): OnlineChannelResult {
        val subCount = try { this.subscriberCount } catch (_: Throwable) { -1L }
        val streamCount = try { this.streamCount } catch (_: Throwable) { -1L }
        return OnlineChannelResult(
            channelUrl = this.url,
            name = this.name?.takeIf { it.isNotBlank() } ?: "Channel",
            avatarUrl = try { extractBestThumbnailUrl(this.thumbnails, null) } catch (_: Throwable) { null },
            subscriberCountText = if (subCount >= 0) "${formatCount(subCount)} subscribers" else null,
            videoCountText = if (streamCount >= 0) "${formatCount(streamCount)} tracks" else null,
            description = try { this.description } catch (_: Throwable) { null }
        )
    }

    internal fun formatCount(count: Long): String {
        return when {
            count >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
            count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
            count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0)
            else -> count.toString()
        }
    }

    /** Fetch the next page of online music using an active SearchExtractor and Page token. */
    suspend fun fetchNextMusicPage(extractor: SearchExtractor, nextPage: Page): OnlineMusicPage = withContext(Dispatchers.IO) {
        try {
            val page = extractor.getPage(nextPage)
            val results = page.items
                .filterIsInstance<StreamInfoItem>()
                .map { item ->
                    val uploadEpoch = parseUploadDate(item.uploadDate, item.textualUploadDate)
                    OnlineTrackResult(
                        videoUrl = item.url,
                        title = item.name?.takeIf { it.isNotBlank() } ?: "",
                        artist = (item.uploaderName ?: "").cleanUploaderName(),
                        durationSec = item.duration.coerceAtLeast(0L),
                        thumbnailUrl = extractBestThumbnailUrl(item.thumbnails, item.url),
                        uploadDateText = item.textualUploadDate,
                        uploadDateEpochMs = uploadEpoch,
                        viewCount = item.viewCount.coerceAtLeast(0L),
                        channelUrl = item.channelUrlOrNull(),
                        channelAvatarUrl = item.channelAvatarOrNull(),
                    isOfficialSource = item.isOfficialSourceOrFalse()
                    )
                }
            OnlineMusicPage(
                items = results,
                nextPage = if (page.hasNextPage()) page.nextPage else null,
                hasNextPage = page.hasNextPage()
            )
        } catch (e: Exception) {
            Log.e(TAG, "fetchNextMusicPage failed: ${e.message}", e)
            OnlineMusicPage(
                items = emptyList(),
                nextPage = null,
                hasNextPage = false
            )
        }
    }

    /** Search YouTube for a query and return lightweight track results. Never throws. */
    suspend fun search(query: String): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        try {
            ensureInit()
            val service = ServiceList.YouTube
            val queryHandler = service.searchQHFactory.fromQuery(query)
            val extractor: SearchExtractor = service.getSearchExtractor(queryHandler)
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .map { item ->
                    val uploadEpoch = parseUploadDate(item.uploadDate, item.textualUploadDate)
                    OnlineTrackResult(
                        videoUrl = item.url,
                        title = item.name?.takeIf { it.isNotBlank() } ?: query,
                        artist = (item.uploaderName ?: "").cleanUploaderName(),
                        durationSec = item.duration.coerceAtLeast(0L),
                        thumbnailUrl = extractBestThumbnailUrl(item.thumbnails, item.url),
                        uploadDateText = item.textualUploadDate,
                        uploadDateEpochMs = uploadEpoch,
                        viewCount = item.viewCount.coerceAtLeast(0L),
                        channelUrl = item.channelUrlOrNull(),
                        channelAvatarUrl = item.channelAvatarOrNull(),
                    isOfficialSource = item.isOfficialSourceOrFalse()
                    )
                }
        } catch (e: Exception) {
            Log.e(TAG, "search('$query') failed: ${e.message}", e)
            emptyList()
        }
    }

    /**
     * Resolve a direct, playable audio stream URL for a video page URL returned by [search].
     * Picks the highest-bitrate audio stream that exposes a direct URL (so it works with plain
     * android.media.MediaPlayer, matching how AudioPlaybackManager already plays every track).
     * If [videoUrl] is a Spotify or title-based track, resolves via music search match.
     */
    suspend fun resolveStreamUrl(
        videoUrl: String,
        title: String? = null,
        artist: String? = null
    ): String? = withContext(Dispatchers.IO) {
        try {
            ensureInit()
            // If it's a Spotify track or title-based query
            if (videoUrl.startsWith("spotify:") ||
                videoUrl.contains("spotify.com") ||
                (!videoUrl.contains("youtube.com") && !videoUrl.contains("youtu.be"))
            ) {
                val query = if (!title.isNullOrBlank()) {
                    "${title.trim()} ${(artist ?: "").trim()}".trim()
                } else {
                    videoUrl
                }
                val searchRes = search(query).firstOrNull()
                if (searchRes != null) {
                    return@withContext resolveStreamUrl(searchRes.videoUrl)
                }
            }

            val targetUrl = videoUrl.replace("music.youtube.com", "www.youtube.com")
            val info = StreamInfo.getInfo(ServiceList.YouTube, targetUrl)
            val audioStreams: List<AudioStream> = info.audioStreams ?: emptyList()
            val bestAudio = audioStreams
                .filter { it.isUrl }
                .maxByOrNull { it.averageBitrate }
            if (bestAudio != null) {
                recordResolvedAudioStream(targetUrl, info, bestAudio)
            }
            bestAudio?.content
        } catch (e: Exception) {
            Log.e(TAG, "resolveStreamUrl('$videoUrl') failed: ${e.message}", e)
            null
        }
    }

    /**
     * Last resort for a track whose own page cannot be played (blocked in the user's country, removed, age gate...):
     * the same song is searched and the first OTHER upload that gives a playable stream is used, so playback still starts
     * instead of the track being skipped.
     */
    suspend fun resolveAlternativeStreamUrl(
        blockedVideoUrl: String,
        title: String,
        artist: String?
    ): String? = withContext(Dispatchers.IO) {
        try {
            val query = "${title.trim()} ${(artist ?: "").trim()}".trim()
            if (query.isBlank()) return@withContext null
            val blockedId = blockedVideoUrl.substringAfter("v=", blockedVideoUrl.substringAfterLast('/'))
            val candidates = search(query)
                .filter { it.videoUrl != blockedVideoUrl && (blockedId.isBlank() || !it.videoUrl.contains(blockedId)) }
                .take(4)
            for (candidate in candidates) {
                val url = resolveStreamUrl(candidate.videoUrl)
                if (url != null) return@withContext url
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "resolveAlternativeStreamUrl('$title') failed: ${e.message}", e)
            null
        }
    }

    /**
     * Helper to verify that a track is genuine audio/music content and strictly not
     * general video content like gameplays, vlogs, reactions, trailers, or movies.
     */
    fun isAudioOrMusicContent(title: String, uploaderName: String, durationSec: Long): Boolean {
        val lowerTitle = title.lowercase(Locale.ROOT)
        val lowerUploader = uploaderName.lowercase(Locale.ROOT)

        // Strict blacklist of non-audio / non-music indicators
        val nonMusicKeywords = listOf(
            "gameplay", "walkthrough", "playthrough", "trailer", "teaser", "full movie",
            "full episode", "season 1", "season 2", "season 3", "part 1", "part 2",
            "reaction", "reacting to", "unboxing", "vlog", "prank", "news", "review", "meme",
            "speedrun", "roast", "pubg", "free fire", "bgmi", "gta 5", "gta v", "minecraft",
            "roblox", "highlights", "stream replay", "stream highlights", "funny moments",
            "live stream replay", "behind the scenes", "tutorial", "how to", "interview",
            "podcast episode", "documentary", "short film", "anime episode", "web series"
        )
        if (nonMusicKeywords.any { lowerTitle.contains(it) || lowerUploader.contains(it) }) {
            return false
        }

        // Standard music tracks are between 30s and 12 minutes (720s)
        if (durationSec > 720) {
            return false
        }

        return true
    }

    /**
     * Resolve a direct audio stream URL and extract related/recommended music tracks
     * from the single NewPipeExtractor StreamInfo call.
     */
    suspend fun resolveStreamWithRelated(videoUrl: String): StreamInfoWithRelated = withContext(Dispatchers.IO) {
        try {
            ensureInit()
            val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
            val audioStreams: List<AudioStream> = info.audioStreams ?: emptyList()
            val streamUrl = audioStreams
                .filter { it.isUrl }
                .maxByOrNull { it.averageBitrate }
                ?.content

            val rawRelated = (info.relatedItems ?: emptyList())
            val relatedItems = rawRelated
                .filterIsInstance<StreamInfoItem>()
                .filter { item ->
                    item.url.isNotBlank() &&
                    item.url != videoUrl &&
                    item.streamType != org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM &&
                    item.streamType != org.schabi.newpipe.extractor.stream.StreamType.AUDIO_LIVE_STREAM &&
                    (item.duration <= 0L || item.duration in 30..720) &&
                    isAudioOrMusicContent(item.name ?: "", item.uploaderName ?: info.uploaderName ?: "", item.duration)
                }
                .distinctBy { it.url }
                .map { item -> item.toOnlineTrackResult("Recommended Track") }

            val bestAudioForMeta = audioStreams.filter { it.isUrl }.maxByOrNull { it.averageBitrate } ?: audioStreams.firstOrNull()
            if (bestAudioForMeta != null) {
                recordResolvedAudioStream(videoUrl, info, bestAudioForMeta)
            }

            StreamInfoWithRelated(streamUrl = streamUrl, relatedTracks = relatedItems)
        } catch (e: Exception) {
            Log.e(TAG, "resolveStreamWithRelated('$videoUrl') failed: ${e.message}", e)
            StreamInfoWithRelated(streamUrl = null, relatedTracks = emptyList())
        }
    }

    private val detectedAudioMetaCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()
    private val resolvedStreamMetaCache = java.util.concurrent.ConcurrentHashMap<String, ResolvedAudioStreamMeta>()

    private fun recordResolvedAudioStream(watchUrl: String, info: StreamInfo, stream: AudioStream) {
        try {
            val suffix = try { stream.format?.suffix?.uppercase(Locale.ROOT) } catch (_: Throwable) { null }
            val name = try { stream.format?.name?.uppercase(Locale.ROOT) } catch (_: Throwable) { null }
            val codecRaw = try { stream.codec } catch (_: Throwable) { null }.orEmpty()
            val codecUpper = codecRaw.uppercase(Locale.ROOT)
            val fmt = when {
                suffix?.isNotBlank() == true -> if (suffix == "WEBMA") "OPUS" else suffix
                name?.isNotBlank() == true -> if (name.contains("OPUS")) "OPUS" else name
                codecUpper.contains("MP4A") -> "M4A"
                codecUpper.contains("OPUS") -> "OPUS"
                else -> "M4A"
            }
            val itag = try { stream.itagItem } catch (_: Throwable) { null }
            val channels = itag?.audioChannels ?: 2
            val aType = when (channels) {
                1 -> "Mono"
                2 -> "Stereo"
                6 -> "5.1 Surround"
                8 -> "7.1 Surround"
                else -> if (channels > 0) "Stereo" else "Stereo"
            }
            val bitrateKbps = try { stream.averageBitrate } catch (_: Throwable) { 0 }.coerceAtLeast(0)
            val bitrateBps = bitrateKbps * 1000L
            val durSec = try { info.duration } catch (_: Throwable) { 0L }.coerceAtLeast(0L)
            val estSize = try {
                val cl = itag?.contentLength ?: -1L
                if (cl > 0L) cl else if (bitrateBps > 0L && durSec > 0L) (bitrateBps / 8L) * durSec else 0L
            } catch (_: Throwable) { 0L }
            val meta = ResolvedAudioStreamMeta(
                watchUrl = watchUrl,
                streamUrl = stream.content.orEmpty(),
                title = try { info.name } catch (_: Throwable) { null }.orEmpty(),
                uploader = try { info.uploaderName } catch (_: Throwable) { null }.orEmpty().cleanUploaderName(),
                format = fmt,
                codec = codecRaw.ifBlank { fmt },
                bitrateBps = bitrateBps,
                channels = channels,
                channelsLabel = aType,
                durationSec = durSec,
                sizeBytes = estSize
            )
            val clean = watchUrl.removePrefix("online://")
            resolvedStreamMetaCache[watchUrl] = meta
            resolvedStreamMetaCache[clean] = meta
            setCachedAudioMeta(watchUrl, fmt, aType)
        } catch (_: Throwable) {}
    }

    fun getResolvedAudioStreamMeta(url: String): ResolvedAudioStreamMeta? {
        val clean = url.removePrefix("online://")
        return resolvedStreamMetaCache[url] ?: resolvedStreamMetaCache[clean]
    }

    fun getCachedAudioMeta(url: String): Pair<String, String>? {
        val clean = url.removePrefix("online://")
        return detectedAudioMetaCache[url] ?: detectedAudioMetaCache[clean]
    }

    fun setCachedAudioMeta(url: String, format: String, audioType: String) {
        val clean = url.removePrefix("online://")
        val pair = Pair(format, audioType)
        detectedAudioMetaCache[url] = pair
        detectedAudioMetaCache[clean] = pair
    }

    fun detectFormatFromTitle(title: String): String? {
        val upper = title.uppercase(Locale.ROOT)
        val regex = Regex("\\b(FLAC|WAV|MP3|M4A|AAC|OGG|OPUS|ALAC|AIFF|DSD|LOSSLESS)\\b")
        val match = regex.find(upper)?.value
        return when (match) {
            "LOSSLESS" -> "FLAC"
            else -> match
        }
    }

    fun detectAudioTypeFromTitle(title: String): String? {
        val upper = title.uppercase(Locale.ROOT)
        return when {
            upper.contains("8D") || upper.contains("8-D") -> "8D"
            upper.contains("16D") || upper.contains("16-D") -> "16D"
            upper.contains("9D") || upper.contains("9-D") -> "9D"
            upper.contains("4D") || upper.contains("4-D") -> "4D"
            upper.contains("3D") || upper.contains("3-D") -> "3D"
            upper.contains("BINAURAL") -> "Binaural"
            upper.contains("DOLBY") || upper.contains("ATMOS") -> "Dolby Atmos"
            upper.contains("SPATIAL") -> "Spatial"
            upper.contains("5.1") -> "5.1 Surround"
            upper.contains("7.1") -> "7.1 Surround"
            upper.contains("MONO") -> "Mono"
            upper.contains("STEREO") -> "Stereo"
            else -> null
        }
    }

    suspend fun probeAudioMetadata(videoUrl: String, title: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val cached = getCachedAudioMeta(videoUrl)
        if (cached != null) return@withContext cached

        val titleFormat = detectFormatFromTitle(title)
        val titleAudioType = detectAudioTypeFromTitle(title)

        var streamFormat: String? = null
        var streamAudioType: String? = null

        try {
            ensureInit()
            val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
            val audioStreams: List<AudioStream> = info.audioStreams ?: emptyList()
            val bestAudio = audioStreams.filter { it.isUrl }.maxByOrNull { it.averageBitrate } ?: audioStreams.firstOrNull()

            if (bestAudio != null) {
                val suffix = try { bestAudio.format?.suffix?.uppercase(Locale.ROOT) } catch (_: Throwable) { null }
                val name = try { bestAudio.format?.name?.uppercase(Locale.ROOT) } catch (_: Throwable) { null }
                val codec = try { bestAudio.codec?.uppercase(Locale.ROOT) } catch (_: Throwable) { null }

                streamFormat = when {
                    suffix?.isNotBlank() == true -> if (suffix == "WEBMA") "OPUS" else suffix
                    name?.isNotBlank() == true -> if (name.contains("OPUS")) "OPUS" else name
                    codec?.contains("MP4A") == true -> "M4A"
                    codec?.contains("OPUS") == true -> "OPUS"
                    else -> "M4A"
                }

                val itag = try { bestAudio.itagItem } catch (_: Throwable) { null }
                val channels = itag?.audioChannels ?: 2
                streamAudioType = when (channels) {
                    1 -> "Mono"
                    2 -> "Stereo"
                    6 -> "5.1 Surround"
                    8 -> "7.1 Surround"
                    else -> if (channels > 0) "Stereo" else null
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "probeAudioMetadata failed for '$videoUrl': ${e.message}")
        }

        val finalFormat = titleFormat ?: streamFormat ?: "M4A"
        val finalAudioType = titleAudioType ?: streamAudioType ?: "Stereo"

        setCachedAudioMeta(videoUrl, finalFormat, finalAudioType)
        Pair(finalFormat, finalAudioType)
    }

    internal fun StreamInfoItem.toOnlineTrackResult(): OnlineTrackResult {
        val uploadEpoch = try {
            val d = this.uploadDate
            if (d != null) {
                try { d.offsetDateTime().toInstant().toEpochMilli() } catch (_: Throwable) { 0L }
            } else 0L
        } catch (_: Throwable) { 0L }

        val textual = try { this.textualUploadDate } catch (_: Throwable) { null }
        return OnlineTrackResult(
            videoUrl = this.url,
            title = this.name?.takeIf { it.isNotBlank() } ?: "Audio Track",
            artist = (this.uploaderName ?: "").cleanUploaderName(),
            durationSec = this.duration.coerceAtLeast(0L),
            thumbnailUrl = extractBestThumbnailUrl(this.thumbnails, this.url),
            uploadDateText = textual,
            uploadDateEpochMs = if (uploadEpoch > 0L) uploadEpoch else parseUploadDate(null, textual).takeIf { it > 0L },
            viewCount = this.viewCount.coerceAtLeast(0L),
            channelUrl = this.channelUrlOrNull(),
            channelAvatarUrl = this.channelAvatarOrNull(),
            isLive = this.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM,
            isOfficialSource = this.isOfficialSourceOrFalse(),
            isTopicChannel = this.isTopicChannelOrFalse(),
            thumbnailIsSquare = this.hasSquareThumbnail()
        )
    }

    internal fun StreamInfoItem.isTopicChannelOrFalse(): Boolean = try {
        (this.uploaderName ?: "").trim().lowercase(Locale.ROOT).endsWith("- topic")
    } catch (_: Throwable) { false }

    internal fun StreamInfoItem.hasSquareThumbnail(): Boolean? = try {
        val thumbs = this.thumbnails ?: emptyList()
        val sized = thumbs.filter { it.width > 0 && it.height > 0 }
        when {
            sized.isEmpty() -> null // width/height is -1/unknown -> ignore in scoring
            sized.any { it.width == it.height } -> true
            else -> false
        }
    } catch (_: Throwable) { null }

    internal fun StreamInfoItem.channelUrlOrNull(): String? =
        try { this.uploaderUrl?.takeIf { it.isNotBlank() } } catch (_: Throwable) { null }

    /**
     * The upload of the song itself: a "- Topic" art track, a VEVO / "Official" channel or a verified channel. This has to be read
     * from the RAW uploader name (cleanUploaderName() removes " - Topic" / "VEVO" / "Official" from the name that is shown).
     */
    internal fun StreamInfoItem.isOfficialSourceOrFalse(): Boolean = try {
        val raw = (this.uploaderName ?: "").lowercase(Locale.ROOT)
        raw.endsWith("- topic") || raw.endsWith("vevo") || raw.contains("official") || this.isUploaderVerified
    } catch (_: Throwable) { false }

    internal fun StreamInfoItem.channelAvatarOrNull(): String? =
        try { extractBestThumbnailUrl(this.uploaderAvatars, null) } catch (_: Throwable) { null }

    /**
     * Streams that are live right now (the "Live" tab of the Online Video home). The website has no "live" list of its own,
     * so a few "live" searches are read and only the items that are really live streams are kept.
     */
    /** The YouTube trending page (default kiosk) as videos. Empty when it cannot be read. */
    suspend fun fetchTrendingVideos(limit: Int = 30): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
        try {
            ensureInit()
            val extractor = ServiceList.YouTube.kioskList.defaultKioskExtractor
            extractor.fetchPage()
            extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
                .filter { it.streamType == org.schabi.newpipe.extractor.stream.StreamType.VIDEO_STREAM && it.duration > 0L }
                .take(limit).map { it.toOnlineTrackResult() }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            emptyList()
        }
    }

    suspend fun fetchLiveStreams(limit: Int = 24): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
        try {
            ensureInit()
            val service = ServiceList.YouTube
            val out = LinkedHashMap<String, OnlineTrackResult>()
            for (q in listOf("live now", "live stream", "live")) {
                if (out.size >= limit) break
                try {
                    val extractor = service.getSearchExtractor(service.searchQHFactory.fromQuery(q))
                    extractor.fetchPage()
                    extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
                        .filter { it.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM }
                        .forEach { out.putIfAbsent(it.url, it.toOnlineTrackResult()) }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }
            out.values.take(limit)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "fetchLiveStreams failed: ${e.message}", e)
            emptyList()
        }
    }


    suspend fun fetchChannelDetail(channelUrl: String): OnlineChannelDetail? =
        fetchChannelDetailImpl(channelUrl)

    suspend fun fetchChannelSectionTracks(section: OnlineChannelSection): List<OnlineTrackResult> =
        fetchChannelSectionTracksImpl(section)

    suspend fun fetchNextChannelTrackPage(section: OnlineChannelSection, nextPage: Page): OnlineChannelTrackPage =
        fetchNextChannelTrackPageImpl(section, nextPage)

    suspend fun fetchChannelLatestVideos(channelUrl: String, limit: Int = 4): List<OnlineTrackResult> =
        fetchChannelLatestVideosImpl(channelUrl, limit)

    suspend fun fetchChannelVideoCountText(channelUrl: String, maxPages: Int = 60): String? =
        fetchChannelVideoCountTextImpl(channelUrl, maxPages)

    suspend fun searchArtistChannel(name: String): OnlineChannelResult? =
        searchArtistChannelImpl(name)

    suspend fun searchHomePlaylists(query: String, albums: Boolean, limit: Int = 10): List<OnlineHomePlaylist> =
        searchHomePlaylistsImpl(query, albums, limit)

    suspend fun fetchChannelPosts(channelUrl: String, continuation: String? = null): OnlineChannelPostPage =
        fetchChannelPostsImpl(channelUrl, continuation)

    suspend fun fetchPlaylistTracks(playlistUrl: String): List<OnlineTrackResult> =
        fetchPlaylistTracksImpl(playlistUrl)

    fun getHighQualityThumbnailUrl(originalThumb: String?, videoUrl: String?): String =
        getHighQualityThumbnailUrlImpl(originalThumb, videoUrl)

    fun extractBestThumbnailUrl(images: List<org.schabi.newpipe.extractor.Image>?, videoUrl: String?): String? =
        extractBestThumbnailUrlImpl(images, videoUrl)

    fun isMusicPlaylistOrTrackUrl(url: String): Boolean =
        isMusicPlaylistOrTrackUrlImpl(url)

    fun extractVideoId(url: String): String? =
        extractVideoIdImpl(url)

    fun isYouTubeMusicUrl(url: String): Boolean =
        isYouTubeMusicUrlImpl(url)

    fun canonicalWatchUrl(videoId: String): String =
        canonicalWatchUrlImpl(videoId)

    suspend fun fetchSingleVideoInfo(watchUrl: String): OnlineTrackResult? =
        fetchSingleVideoInfoImpl(watchUrl)

    fun extractUrlFromText(text: String?): String? =
        extractUrlFromTextImpl(text)

    suspend fun fetchPlaylistDetails(rawUrl: String): OnlinePlaylistDetail? =
        fetchPlaylistDetailsImpl(rawUrl)
}

data class OnlineChannelPost(
    val id: String,
    val text: String,
    val dateText: String,
    val likesText: String,
    val imageUrl: String?,
    val videoUrl: String?,
    val videoTitle: String?,
    val videoThumbnailUrl: String?
)

data class OnlineChannelPostPage(val posts: List<OnlineChannelPost>, val continuation: String?)

data class OnlineHomePlaylist(
    val url: String,
    val name: String,
    val thumbnailUrl: String?,
    val owner: String,
    val songCount: Long,
    val isAlbum: Boolean
)

data class OnlinePlaylistDetail(
    val playlistUrl: String,
    val title: String,
    val author: String = "",
    val trackCountText: String? = null,
    val coverUrl: String? = null,
    val tracks: List<OnlineTrackResult> = emptyList(),
    val previewThumbnails: List<String> = emptyList(),
    val sourcePlatform: String = "YouTube Music"
)


private val UPLOADER_TOPIC = Regex("""\s*[-–—]\s*topic\s*$""", RegexOption.IGNORE_CASE)
private val UPLOADER_VEVO = Regex("""\s*vevo\s*$""", RegexOption.IGNORE_CASE)
private val UPLOADER_OFFICIAL_PREFIX = Regex("""^\s*(?:the\s+)?official\s+""", RegexOption.IGNORE_CASE)
private val UPLOADER_OFFICIAL_SUFFIX = Regex("""\s+official(?:\s+(?:channel|artist\s+channel))?\s*$""", RegexOption.IGNORE_CASE)

/** "Official Arctic Monkeys" / "Arctic Monkeys - Topic" / "ArcticMonkeysVEVO" -> the artist name people actually mean. */
internal fun String.cleanUploaderName(): String {
    val cleaned = this
        .replace(UPLOADER_TOPIC, "")
        .replace(UPLOADER_VEVO, "")
        .replace(UPLOADER_OFFICIAL_PREFIX, "")
        .replace(UPLOADER_OFFICIAL_SUFFIX, "")
        .trim()
    return cleaned.ifBlank { this.trim() }
}
