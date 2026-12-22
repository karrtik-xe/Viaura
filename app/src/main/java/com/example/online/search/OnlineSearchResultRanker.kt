package com.example.util

import java.util.Locale
import kotlin.math.ln
import kotlin.math.min

/**
 * Centralized thresholds, keyword lists, label channels and scoring helpers for Online Audio (Otube)
 * and Online Video (Vitube) search ranking and audio track quality filtering.
 *
 * Pure (no Android / network), so it is unit-tested.
 */
object OnlineSearchRanker {

    const val AUDIO_TRACK_SCORE_THRESHOLD = 30
    const val AUDIO_SCORE_TOPIC = 40
    const val AUDIO_SCORE_VERIFIED_OR_LABEL = 20
    const val AUDIO_SCORE_SQUARE_THUMB = 15
    const val AUDIO_SCORE_DURATION = 10
    const val AUDIO_PENALTY_NON_MUSIC = -40
    const val AUDIO_DURATION_MIN_SEC = 90L
    const val AUDIO_DURATION_MAX_SEC = 480L

    private val STOP_WORDS = setOf(
        "official", "video", "videos", "song", "songs", "full", "hd", "4k", "lyrics", "lyrical", "audio", "new",
        "latest", "the", "and", "feat", "ft", "music", "movie", "a", "of", "in", "to"
    )

    val KNOWN_LABEL_CHANNELS = listOf(
        "t-series", "tseries", "t series", "sony music india", "sony music", "zee music",
        "saregama", "yrf", "lahari", "aditya music", "think music", "speed records", "tips",
        "vevo", "universal music", "warner", "atlantic records", "def jam", "columbia",
        "eros now", "times music", "white hill", "desi melodies", "venus"
    )

    val AUDIO_NON_MUSIC_PENALTY_WORDS = listOf(
        "reaction", "shorts", "status", "jukebox", "1 hour", "full movie", "gameplay", "trailer"
    )

    /** Audio versions that are not the original; pushed down unless the user typed them. */
    val AUDIO_VARIANT_PENALTY_WORDS = listOf(
        "cover", "remix", "slowed", "reverb", "8d", "lofi", "lo-fi", "karaoke", "sped up", "speed up",
        "mashup", "nightcore", "bass boosted", "tutorial", "tribute", "whatsapp", "ringtone", "parody",
        "fan made", "fanmade", "nonstop", "non stop", "megamix", "edit", "dj", "trending reels"
    )

    /** Video versions pushed down unless explicitly typed in the query. */
    val VIDEO_VARIANT_PENALTY_WORDS = listOf(
        "cover", "remix", "reaction", "reacts", "shorts", "clip", "full movie", "edit", "fan made",
        "fanmade", "parody", "whatsapp", "status"
    )

    /** Non-song indicators for audio search. */
    private val NOT_A_SONG = listOf(
        "vlog", "vlogs", "podcast", "interview", "full movie", "episode", "trailer", "teaser", "scene", "comedy", "news",
        "review", "gameplay", "live stream", "livestream", "making of", "behind the scenes", "explained", "documentary",
        "full show", "webisode", "audio launch", "press conference", "motivational", "speech"
    )

    private val boundaryCache = HashMap<String, Regex>()

    private fun phraseRegex(phrase: String): Regex = synchronized(boundaryCache) {
        boundaryCache.getOrPut(phrase) {
            Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(phrase) + "(?![\\p{L}\\p{N}])")
        }
    }

    internal fun normalize(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun tokens(text: String): List<String> =
        normalize(text).split(' ').filter { it.isNotEmpty() }

    private fun significant(tokens: List<String>): List<String> {
        val kept = tokens.filter { it.length >= 2 && it !in STOP_WORDS }
        return kept.ifEmpty { tokens.filter { it.isNotEmpty() } }
    }

    internal fun normalizedBaseTitle(title: String): String = normalize(
        title.replace(Regex("\\(.*?\\)|\\[.*?\\]|\\{.*?\\}"), " ")
            .substringBefore(" - ")
            .substringBefore(" | ")
            .substringBefore(" ft.")
            .substringBefore(" feat")
    ).split(' ')
        .filter { it.isNotBlank() && it !in STOP_WORDS }
        .joinToString(" ")

    private fun isKnownLabel(artistOrRaw: String): Boolean {
        val low = artistOrRaw.lowercase(Locale.ROOT)
        return KNOWN_LABEL_CHANNELS.any { low.contains(it) }
    }

    /**
     * Computes "asli gaana" quality score:
     * - Channel ends with "- Topic": +40
     * - Verified or known label channel: +20
     * - Thumbnail is square 1:1 (ignores unknown/-1): +15
     * - Duration between 90 and 480 seconds: +10
     * - Title contains reaction/shorts/status/jukebox/1 hour/full movie/gameplay/trailer: -40
     */
    fun audioTrackScore(item: OnlineTrackResult, rawUploaderName: String = item.artist): Int {
        var score = 0
        val rawLower = rawUploaderName.trim().lowercase(Locale.ROOT)
        val cleanLower = item.artist.trim().lowercase(Locale.ROOT)

        val isTopic = item.isTopicChannel || rawLower.endsWith("- topic") || cleanLower.endsWith("- topic")
        if (isTopic) score += AUDIO_SCORE_TOPIC

        val isVerifiedOrLabel = item.isOfficialSource || isKnownLabel(rawLower) || isKnownLabel(cleanLower)
        if (isVerifiedOrLabel) score += AUDIO_SCORE_VERIFIED_OR_LABEL

        if (item.thumbnailIsSquare == true) {
            score += AUDIO_SCORE_SQUARE_THUMB
        }

        if (item.durationSec in AUDIO_DURATION_MIN_SEC..AUDIO_DURATION_MAX_SEC) {
            score += AUDIO_SCORE_DURATION
        }

        val normTitle = normalize(item.title)
        if (AUDIO_NON_MUSIC_PENALTY_WORDS.any { phraseRegex(it).containsMatchIn(normTitle) || normTitle.contains(it) }) {
            score += AUDIO_PENALTY_NON_MUSIC
        }

        return score
    }

    /** Only tracks scoring >= [AUDIO_TRACK_SCORE_THRESHOLD] (30) pass into audio playback/mix queues. */
    fun isQualifiedAudioTrack(item: OnlineTrackResult, rawUploaderName: String = item.artist): Boolean =
        audioTrackScore(item, rawUploaderName) >= AUDIO_TRACK_SCORE_THRESHOLD

    /** Higher = closer to what the user typed and more likely the original audio upload. */
    internal fun score(query: String, item: OnlineTrackResult, position: Int): Double {
        val q = normalize(query)
        val qTokens = significant(tokens(query))
        if (q.isEmpty() || qTokens.isEmpty()) return 0.0

        val title = normalize(item.title)
        val artist = normalize(item.artist)
        val titleTokens = tokens(item.title).toSet()
        val artistTokens = tokens(item.artist).toSet()

        val matched = qTokens.count { t ->
            t in titleTokens || t in artistTokens ||
                (t.length >= 4 && (title.contains(t) || artist.contains(t)))
        }
        val coverage = matched.toDouble() / qTokens.size
        var s = 60.0 * coverage

        if (title.contains(q)) s += 25.0
        else if ("$artist $title".contains(q) || "$title $artist".contains(q)) s += 12.0

        // Big boost for MUSIC_SONGS filtered results & square artwork so original songs sit on top of music videos
        if (item.fromMusicSongsFilter) s += 60.0

        val channelRaw = item.artist.lowercase(Locale.ROOT)
        if (item.isTopicChannel) s += 36.0
        if (isKnownLabel(channelRaw)) s += 16.0
        if (item.isOfficialSource) s += 24.0
        when (item.thumbnailIsSquare) {
            true -> s += 24.0
            false -> if (!phraseRegex("video").containsMatchIn(q)) s -= 24.0
            null -> {}
        }
        val videoUploadWords = listOf("official video", "music video", "full video", "video song", "lyrical video", "lyric video", "4k video", "hd video")
        if (!phraseRegex("video").containsMatchIn(q) && videoUploadWords.any { title.contains(it) }) {
            s -= 26.0
        }
        if (artistTokens.isNotEmpty() && artistTokens.any { it in qTokens }) s += 8.0
        if (item.isOfficialSource && artistTokens.isNotEmpty() && artistTokens.all { it in qTokens || it in title.split(' ') }) s += 10.0

        // Popularity via log10 views
        if (item.viewCount > 0L) s += min(45.0, ln(item.viewCount.toDouble() + 1.0) / ln(10.0) * 5.0)

        // Covers / remixes / slowed / reverb / 8D / lofi / karaoke / sped up / mashup penalized unless in query
        var penalty = 0
        for (word in AUDIO_VARIANT_PENALTY_WORDS) {
            if (phraseRegex(word).containsMatchIn(title) && !phraseRegex(word).containsMatchIn(q)) penalty++
        }
        s -= 35.0 * min(penalty, 2)

        if (item.durationSec in 1L..44L) s -= 30.0

        var notSong = 0
        for (word in NOT_A_SONG) {
            if (phraseRegex(word).containsMatchIn(title) && !phraseRegex(word).containsMatchIn(q)) notSong++
        }
        if (notSong > 0) s -= 45.0
        if (item.durationSec > 12 * 60L && !item.isOfficialSource) s -= 30.0
        if (item.durationSec > 25 * 60L) s -= 40.0
        if (item.isLive || item.durationSec == 0L) s -= 40.0

        // Subtle tie-break from track quality score & YouTube position
        s += audioTrackScore(item) * 0.15
        s += 6.0 / (1.0 + position)
        return s
    }

    /** Rank audio search results: deduplicates same song groups choosing official/-Topic -> oldest -> most views, losers below. */
    fun rank(query: String, items: List<OnlineTrackResult>): List<OnlineTrackResult> = rankAudio(query, items)

    fun rankAudio(query: String, items: List<OnlineTrackResult>): List<OnlineTrackResult> {
        if (items.size < 2 || query.isBlank()) return items
        val scored = items.withIndex().map { (i, item) -> item to score(query, item, i) }
        val qNorm = normalize(query)
        val queryRequestedVariant = AUDIO_VARIANT_PENALTY_WORDS.any { phraseRegex(it).containsMatchIn(qNorm) }

        val groupWinners = HashMap<String, OnlineTrackResult>()
        val groups = scored.groupBy { (item, _) ->
            val bt = normalizedBaseTitle(item.title).ifBlank { normalize(item.title) }
            val ba = normalize(item.artist).take(20)
            "$bt|$ba"
        }
        for ((key, list) in groups) {
            val winner = list.map { it.first }.maxWithOrNull(
                compareBy<OnlineTrackResult>(
                    { if (it.isTopicChannel || it.isOfficialSource || isKnownLabel(it.artist)) 1 else 0 },
                    { if (!queryRequestedVariant && AUDIO_VARIANT_PENALTY_WORDS.any { w -> phraseRegex(w).containsMatchIn(normalize(it.title)) }) 0 else 1 },
                    { val d = it.uploadDateEpochMs; if (d != null && d > 0L) -d else Long.MIN_VALUE / 2 },
                    { it.viewCount }
                )
            )
            if (winner != null) groupWinners[key] = winner
        }

        val winners = ArrayList<Pair<OnlineTrackResult, Double>>()
        val alternates = ArrayList<Pair<OnlineTrackResult, Double>>()
        for (pair in scored) {
            val (item, _) = pair
            val bt = normalizedBaseTitle(item.title).ifBlank { normalize(item.title) }
            val ba = normalize(item.artist).take(20)
            val key = "$bt|$ba"
            if (groupWinners[key]?.videoUrl == item.videoUrl) winners.add(pair)
            else alternates.add(pair)
        }
        return (winners.sortedByDescending { it.second } + alternates.sortedByDescending { it.second }).map { it.first }
    }

    /** Score for Online Video (Vitube) search results. */
    internal fun scoreVideo(query: String, item: OnlineTrackResult, position: Int): Double {
        val q = normalize(query)
        val qTokens = significant(tokens(query))
        if (q.isEmpty() || qTokens.isEmpty()) return 0.0

        val title = normalize(item.title)
        val channel = normalize(item.artist)
        val titleTokens = tokens(item.title).toSet()
        val channelTokens = tokens(item.artist).toSet()

        val matched = qTokens.count { t ->
            t in titleTokens || t in channelTokens ||
                (t.length >= 4 && (title.contains(t) || channel.contains(t)))
        }
        val coverage = matched.toDouble() / qTokens.size
        var s = 60.0 * coverage

        if (title == q) s += 35.0
        else if (title.contains(q)) s += 22.0
        if (channelTokens.isNotEmpty() && channelTokens.any { it in qTokens }) s += 16.0
        if (channelTokens.isNotEmpty() && qTokens.any { it == channel }) s += 18.0

        if (item.isOfficialSource) s += 28.0
        if (isKnownLabel(item.artist)) s += 15.0

        val uploadMs = item.uploadDateEpochMs ?: 0L
        if (uploadMs > 0L && item.isOfficialSource) {
            val ageYears = ((System.currentTimeMillis() - uploadMs).coerceAtLeast(0L) / (365.25 * 86_400_000.0))
            s += min(12.0, ageYears * 1.5)
        }

        if (item.viewCount > 0L) {
            s += min(42.0, ln(item.viewCount.toDouble() + 1.0) / ln(10.0) * 6.0)
        }

        var penalty = 0
        for (word in VIDEO_VARIANT_PENALTY_WORDS) {
            if (phraseRegex(word).containsMatchIn(title) && !phraseRegex(word).containsMatchIn(q)) penalty++
        }
        s -= 38.0 * min(penalty, 2)
        if (item.durationSec in 1L..59L && !phraseRegex("shorts").containsMatchIn(q) && !phraseRegex("short").containsMatchIn(q)) {
            s -= 32.0
        }

        s += 5.0 / (1.0 + position)
        return s
    }

    /**
     * Rank Online Video (Vitube) results:
     * - Groups duplicate titles/re-uploads per creator preferring official/verified -> oldest -> highest views.
     * - Sorts primary winners above re-uploads/reactions/edits.
     */
    fun rankVideos(query: String, items: List<OnlineTrackResult>): List<OnlineTrackResult> {
        if (items.size < 2 || query.isBlank()) return items
        val scored = items.withIndex().map { (i, item) -> item to scoreVideo(query, item, i) }
        val qNorm = normalize(query)
        val askedVariant = VIDEO_VARIANT_PENALTY_WORDS.any { phraseRegex(it).containsMatchIn(qNorm) }

        val groups = scored.groupBy { (item, _) ->
            val bt = normalizedBaseTitle(item.title).ifBlank { normalize(item.title) }
            val ch = normalize(item.artist).take(24)
            "$bt|$ch"
        }
        val groupWinners = HashMap<String, OnlineTrackResult>()
        for ((key, list) in groups) {
            val winner = list.map { it.first }.maxWithOrNull(
                compareBy<OnlineTrackResult>(
                    { if (it.isOfficialSource || isKnownLabel(it.artist)) 1 else 0 },
                    { if (!askedVariant && VIDEO_VARIANT_PENALTY_WORDS.any { w -> phraseRegex(w).containsMatchIn(normalize(it.title)) }) 0 else 1 },
                    { val d = it.uploadDateEpochMs; if (d != null && d > 0L) -d else Long.MIN_VALUE / 2 },
                    { it.viewCount }
                )
            )
            if (winner != null) groupWinners[key] = winner
        }

        val winners = ArrayList<Pair<OnlineTrackResult, Double>>()
        val alternates = ArrayList<Pair<OnlineTrackResult, Double>>()
        for (pair in scored) {
            val (item, _) = pair
            val bt = normalizedBaseTitle(item.title).ifBlank { normalize(item.title) }
            val ch = normalize(item.artist).take(24)
            val key = "$bt|$ch"
            if (groupWinners[key]?.videoUrl == item.videoUrl) winners.add(pair)
            else alternates.add(pair)
        }
        return (winners.sortedByDescending { it.second } + alternates.sortedByDescending { it.second }).map { it.first }
    }

    /**
     * Channel cards are only kept when the channel really is what was searched (its name shares a word with the query).
     */
    fun relevantChannels(query: String, channels: List<OnlineChannelResult>): List<OnlineChannelResult> {
        val qTokens = significant(tokens(query))
        if (qTokens.isEmpty()) return channels
        return channels.filter { ch ->
            val name = significant(tokens(ch.name))
            name.isNotEmpty() && name.any { n -> qTokens.any { q -> q == n || (q.length >= 4 && n.length >= 4 && (n.startsWith(q) || q.startsWith(n))) } }
        }.take(2)
    }
}
