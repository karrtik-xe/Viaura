package com.example.util

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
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
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.json.JSONObject
import org.json.JSONArray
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
    private const val TAG = "OnlineMusicService"
    private val httpClient = OkHttpClient.Builder().build()

    @Volatile
    private var initialized = false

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
        val channelResults: List<OnlineChannelResult> = emptyList()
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

    private fun parseUploadDate(dateWrapper: DateWrapper?, textualDate: String?): Long {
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

    private fun StreamInfoItem.toOnlineTrackResult(fallbackTitle: String = "Audio Track", fromMusicSongs: Boolean = false): OnlineTrackResult {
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

            val songsResults = songsJob.await()
            val (extractor, initialPage) = normalJob.await()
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
            if (ranked.take(6).none { it.isOfficialSource || it.isTopicChannel } && query.trim().length >= 3) {
                val extra = try {
                    kotlinx.coroutines.withTimeoutOrNull(4500L) {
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
                channelResults = channelResults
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
                kotlinx.coroutines.withTimeoutOrNull(4500L) {
                    val ch = channelResults.firstOrNull() ?: searchArtistChannel(query.trim())
                    if (ch != null) {
                        val det = fetchChannelDetail(ch.channelUrl)
                        det?.initialTracks?.items.orEmpty().take(6)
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

    private fun ChannelInfoItem.toOnlineChannelResult(): OnlineChannelResult {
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

    private fun formatCount(count: Long): String {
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

    private fun StreamInfoItem.toOnlineTrackResult(): OnlineTrackResult {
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

    private fun StreamInfoItem.isTopicChannelOrFalse(): Boolean = try {
        (this.uploaderName ?: "").trim().lowercase(Locale.ROOT).endsWith("- topic")
    } catch (_: Throwable) { false }

    private fun StreamInfoItem.hasSquareThumbnail(): Boolean? = try {
        val thumbs = this.thumbnails ?: emptyList()
        val sized = thumbs.filter { it.width > 0 && it.height > 0 }
        when {
            sized.isEmpty() -> null // width/height is -1/unknown -> ignore in scoring
            sized.any { it.width == it.height } -> true
            else -> false
        }
    } catch (_: Throwable) { null }

    private fun StreamInfoItem.channelUrlOrNull(): String? =
        try { this.uploaderUrl?.takeIf { it.isNotBlank() } } catch (_: Throwable) { null }

    /**
     * The upload of the song itself: a "- Topic" art track, a VEVO / "Official" channel or a verified channel. This has to be read
     * from the RAW uploader name (cleanUploaderName() removes " - Topic" / "VEVO" / "Official" from the name that is shown).
     */
    private fun StreamInfoItem.isOfficialSourceOrFalse(): Boolean = try {
        val raw = (this.uploaderName ?: "").lowercase(Locale.ROOT)
        raw.endsWith("- topic") || raw.endsWith("vevo") || raw.contains("official") || this.isUploaderVerified
    } catch (_: Throwable) { false }

    private fun StreamInfoItem.channelAvatarOrNull(): String? =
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

    suspend fun fetchChannelDetail(channelUrl: String): OnlineChannelDetail? = withContext(Dispatchers.IO) {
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
    suspend fun fetchChannelSectionTracks(section: OnlineChannelSection): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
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

    suspend fun fetchNextChannelTrackPage(section: OnlineChannelSection, nextPage: Page): OnlineChannelTrackPage = withContext(Dispatchers.IO) {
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

    private fun findVideosTab(info: org.schabi.newpipe.extractor.channel.ChannelExtractor): ListLinkHandler? {
        val tabs = try { info.tabs ?: emptyList() } catch (_: Throwable) { emptyList() }
        return tabs.firstOrNull { tab ->
            try { tab.contentFilters.contains(ChannelTabs.VIDEOS) } catch (_: Throwable) { false }
        }
    }

    /** Newest uploads of a channel (first page of its Videos tab). Cached for a few minutes. */
    suspend fun fetchChannelLatestVideos(channelUrl: String, limit: Int = 4): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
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
    suspend fun fetchChannelVideoCountText(channelUrl: String, maxPages: Int = 60): String? = withContext(Dispatchers.IO) {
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
    suspend fun searchArtistChannel(name: String): OnlineChannelResult? = withContext(Dispatchers.IO) {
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

    suspend fun searchHomePlaylists(query: String, albums: Boolean, limit: Int = 10): List<OnlineHomePlaylist> = withContext(Dispatchers.IO) {
        try {
            ensureInit()
            val service = ServiceList.YouTube
            val filter = if (albums) "music_albums" else "music_playlists"
            val handler = service.searchQHFactory.fromQuery(query, listOf(filter), "")
            val extractor = service.getSearchExtractor(handler)
            extractor.fetchPage()
            extractor.initialPage.items.filterIsInstance<PlaylistInfoItem>().take(limit).mapNotNull { p ->
                val name = p.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                OnlineHomePlaylist(
                    url = p.url,
                    name = name,
                    thumbnailUrl = extractBestThumbnailUrl(p.thumbnails, null),
                    owner = (p.uploaderName ?: "").cleanUploaderName(),
                    songCount = p.streamCount.coerceAtLeast(0L),
                    isAlbum = albums
                )
            }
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

    private fun resolveChannelId(channelUrl: String): String? {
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

    private fun innertubeBrowse(body: JSONObject): JSONObject? {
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

    private fun collectKey(node: Any?, key: String, out: MutableList<JSONObject>) {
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

    private fun runsText(o: JSONObject?): String {
        if (o == null) return ""
        o.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = o.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
    }

    private fun lastThumbUrl(o: JSONObject?): String? {
        val arr = o?.optJSONArray("thumbnails") ?: return null
        return if (arr.length() == 0) null else arr.optJSONObject(arr.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
    }

    private fun parsePost(r: JSONObject): OnlineChannelPost? {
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

    private fun parsePostPage(root: JSONObject): OnlineChannelPostPage {
        val renderers = mutableListOf<JSONObject>()
        collectKey(root, "backstagePostRenderer", renderers)
        val posts = renderers.mapNotNull { try { parsePost(it) } catch (_: Throwable) { null } }
        val cmds = mutableListOf<JSONObject>()
        collectKey(root, "continuationCommand", cmds)
        val token = cmds.lastOrNull()?.optString("token")?.takeIf { it.isNotBlank() }
        return OnlineChannelPostPage(posts.distinctBy { it.id }, token)
    }

    /** One page of a channel's posts. Pass the page's [continuation] to get the next one (null = first page). */
    suspend fun fetchChannelPosts(channelUrl: String, continuation: String? = null): OnlineChannelPostPage = withContext(Dispatchers.IO) {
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

    suspend fun fetchPlaylistTracks(playlistUrl: String): List<OnlineTrackResult> = withContext(Dispatchers.IO) {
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
    fun getHighQualityThumbnailUrl(originalThumb: String?, videoUrl: String?): String {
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

    fun extractBestThumbnailUrl(images: List<org.schabi.newpipe.extractor.Image>?, videoUrl: String? = null): String? {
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
    fun isMusicPlaylistOrTrackUrl(url: String): Boolean {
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
    fun extractVideoId(url: String): String? {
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

    fun isYouTubeMusicUrl(url: String): Boolean = url.lowercase(Locale.ROOT).contains("music.youtube.com")

    fun canonicalWatchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

    /** Title / channel / duration / thumbnail of one shared video, used to build the player item. Null when it cannot be read. */
    suspend fun fetchSingleVideoInfo(watchUrl: String): OnlineTrackResult? = withContext(Dispatchers.IO) {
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
    fun extractUrlFromText(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val regex = "(https?://[^\\s]+)".toRegex()
        return regex.find(text)?.value?.trim() ?: if (text.startsWith("http://") || text.startsWith("https://")) text.trim() else null
    }

    /**
     * Fetches complete playlist metadata, track list, and 4 high-res preview thumbnails
     * for YouTube Music, YouTube, and Spotify shared links.
     */
    suspend fun fetchPlaylistDetails(rawUrl: String): OnlinePlaylistDetail? = withContext(Dispatchers.IO) {
        try {
            ensureInit()
            val url = rawUrl.trim()
            val isSpotify = url.contains("spotify.com") || url.startsWith("spotify:") || url.contains("spotify.link")
            if (isSpotify) {
                return@withContext fetchSpotifyPlaylistDetails(url)
            }

            // YouTube / YouTube Music playlist
            val listId = if (url.contains("list=")) {
                url.substringAfter("list=").substringBefore("&").substringBefore("#")
            } else null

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

    private suspend fun fetchSpotifyPlaylistDetails(url: String): OnlinePlaylistDetail? = withContext(Dispatchers.IO) {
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
}

/**
 * Representation of an external shared playlist (YouTube Music, Spotify, YouTube).
 */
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
