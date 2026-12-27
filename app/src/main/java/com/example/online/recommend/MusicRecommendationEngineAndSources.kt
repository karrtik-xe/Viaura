package com.example.util

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.ln
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Playback taste listener (`MusicListeningTracker`), Deezer/iTunes/YouTube catalog sources & recommendation ranker (`MusicRecoEngine`).
 * Feature: Online music recommendation blender.
 * Entry point: `online/recommend/MusicRecommendationBlender.kt`.
 * Documented in: `brain/categories/online-music-and-video.md`.
 */
/** Watches the real playback (never the search box): a song counts only once the player is playing it. Runs off the main thread. */
object MusicListeningTracker {
    private var started = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var curPath: String? = null
    private var cur: OnlineTrackResult? = null
    private var maxPos = 0L
    private var lastPos = 0L

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        scope.launch { try { MusicTaste.rebuildIfNeeded(app) } catch (_: Throwable) {} }
        scope.launch {
            com.example.player.AudioPlaybackManager.currentTrack.collect { t -> onTrack(app, t) }
        }
        scope.launch {
            com.example.player.AudioPlaybackManager.currentPositionMs.collect { p -> onPosition(app, p) }
        }
    }

    @Synchronized
    private fun onTrack(app: Context, t: com.example.ui.screens.AudioTrackItem?) {
        val path = t?.path
        if (path == curPath) return
        finishCurrent(app)
        curPath = path
        cur = null
        maxPos = 0L
        lastPos = 0L
        if (t != null && path != null && path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)) {
            val track = OnlineTrackResult(
                videoUrl = path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX), title = t.title, artist = t.artist,
                durationSec = t.durationMs / 1000L, thumbnailUrl = t.thumbnailUrl
            )
            cur = track
            startPlay(app, track)
        }
    }

    @Synchronized
    private fun onPosition(app: Context, p: Long) {
        val track = cur ?: return
        val durMs = track.durationSec * 1000L
        // the song reached its end and started again: one finished listen + a replay
        if (lastPos > 0 && p + 5000 < lastPos && durMs > 0 && maxPos >= durMs * 0.8) {
            finishCurrent(app)
            maxPos = p
            startPlay(app, track)
        }
        lastPos = p
        if (p > maxPos) maxPos = p
    }

    private fun finishCurrent(app: Context) {
        val t = cur ?: return
        val listened = maxPos
        val dur = t.durationSec * 1000L
        scope.launch { try { MusicTaste.onListened(app, t.videoUrl, listened, dur) } catch (_: Throwable) {} }
    }

    private fun startPlay(app: Context, t: OnlineTrackResult) {
        scope.launch {
            try {
                MusicTaste.onPlayStart(app, t)
                // metadata (genre, sub-genre, language, era, mood) of the song that is really playing now
                MusicTaste.applyMeta(app, t.videoUrl, MusicMetadataResolver.resolve(app, t.artist, t.title))
            } catch (_: Throwable) {}
        }
    }
}

// ------------------------------------------------------------------------------------------------ free sources

internal data class DzArtist(val id: Long, val name: String, val pic: String?, val fans: Long)

internal object MusicSources {
    private const val DAY = 24L * 3600 * 1000
    private val DEEZER_GENRE = mapOf(
        "Pop" to 132, "Hip-Hop" to 116, "Phonk" to 116, "Rock" to 152, "Electronic" to 106, "R&B" to 165, "Metal" to 464,
        "Jazz" to 129, "Classical" to 98, "Latin" to 197, "Soul" to 169, "Folk" to 466, "Lo-Fi" to 106
    )
    fun deezerGenreId(genre: String): Int? = DEEZER_GENRE[genre]

    /** iTunes store used for the country charts (language of the listener decides which one). */
    fun chartCountry(language: String): String = when (language) {
        "Hindi", "Punjabi", "Bhojpuri", "Haryanvi", "Tamil", "Telugu", "Bollywood", "Indian Pop" -> "in"
        "Portuguese" -> "br"
        "Spanish" -> "mx"
        "Korean" -> "kr"
        "Japanese" -> "jp"
        else -> if (language.isBlank()) "in" else if (Locale.getDefault().country.equals("IN", true)) "in" else "us"
    }

    private fun pop(rank: Long): Float = (ln(rank + 1.0) / ln(1_000_001.0)).toFloat().coerceIn(0f, 1f)
    private fun parseDay(s: String): Long = try {
        java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(s.take(10))?.time ?: 0L
    } catch (_: Throwable) { 0L }
    private fun big(url: String?): String? = url?.replace(Regex("\\d+x\\d+bb"), "400x400bb")?.takeIf { it.isNotBlank() }

    suspend fun deezerArtist(c: Context, name: String): DzArtist? = withContext(Dispatchers.IO) {
        try {
            val body = MusicHttp.get(c, "https://api.deezer.com/search/artist?q=${MusicText.enc(name)}&limit=3", 14 * DAY) ?: return@withContext null
            val arr = JSONObject(body).optJSONArray("data") ?: return@withContext null
            val key = MusicText.artistKey(name)
            val o = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.firstOrNull {
                val k = MusicText.artistKey(it.optString("name")); k.contains(key) || key.contains(k)
            } ?: return@withContext null
            DzArtist(o.optLong("id"), o.optString("name"), o.optString("picture_medium").ifBlank { null }, o.optLong("nb_fan"))
        } catch (_: Throwable) { null }
    }

    suspend fun deezerRelated(c: Context, id: Long, limit: Int): List<DzArtist> = withContext(Dispatchers.IO) {
        try {
            val body = MusicHttp.get(c, "https://api.deezer.com/artist/$id/related?limit=$limit", 7 * DAY) ?: return@withContext emptyList()
            val arr = JSONObject(body).optJSONArray("data") ?: return@withContext emptyList()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { DzArtist(it.optLong("id"), it.optString("name"), it.optString("picture_medium").ifBlank { null }, it.optLong("nb_fan")) }
        } catch (_: Throwable) { emptyList() }
    }

    private fun tracksOf(body: String, genre: String, sub: String, trend: Boolean, relatedTo: String?, source: String): List<MusicCandidate> {
        val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
            val title = o.optString("title").ifBlank { return@mapNotNull null }
            val artist = o.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { return@mapNotNull null }
            MusicCandidate(
                title = title, artist = artist, coverUrl = o.optJSONObject("album")?.optString("cover_medium")?.ifBlank { null },
                popularity = pop(o.optLong("rank")), releaseMs = parseDay(o.optString("release_date")),
                genre = genre, subgenre = sub, trend = trend, relatedTo = relatedTo, source = source
            )
        }
    }

    suspend fun deezerTop(c: Context, id: Long, limit: Int, genre: String, sub: String, relatedTo: String?): List<MusicCandidate> = withContext(Dispatchers.IO) {
        try {
            val body = MusicHttp.get(c, "https://api.deezer.com/artist/$id/top?limit=$limit", 3 * DAY) ?: return@withContext emptyList()
            tracksOf(body, genre, sub, false, relatedTo, "deezer-top")
        } catch (_: Throwable) { emptyList() }
    }

    suspend fun deezerChart(c: Context, genreId: Int, limit: Int, genre: String): List<MusicCandidate> = withContext(Dispatchers.IO) {
        try {
            val body = MusicHttp.get(c, "https://api.deezer.com/chart/$genreId/tracks?limit=$limit", 6 * 3600_000L) ?: return@withContext emptyList()
            tracksOf(body, genre, "", true, null, "deezer-chart")
        } catch (_: Throwable) { emptyList() }
    }

    suspend fun deezerChartArtists(c: Context, genreId: Int, limit: Int): List<MusicArtist> = withContext(Dispatchers.IO) {
        try {
            val body = MusicHttp.get(c, "https://api.deezer.com/chart/$genreId/artists?limit=$limit", 12 * 3600_000L) ?: return@withContext emptyList()
            val arr = JSONObject(body).optJSONArray("data") ?: return@withContext emptyList()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { MusicArtist(it.optString("name"), it.optString("picture_medium").ifBlank { null }, it.optLong("nb_fan")) }
        } catch (_: Throwable) { emptyList() }
    }

    /** Country top songs of the iTunes store: what is trending now, with release date and genre. */
    suspend fun itunesChart(c: Context, country: String): List<MusicCandidate> = withContext(Dispatchers.IO) {
        try {
            val body = MusicHttp.get(c, "https://itunes.apple.com/$country/rss/topsongs/limit=50/json", 6 * 3600_000L) ?: return@withContext emptyList()
            val entries = JSONObject(body).optJSONObject("feed")?.optJSONArray("entry") ?: return@withContext emptyList()
            (0 until entries.length()).mapNotNull { i ->
                val o = entries.optJSONObject(i) ?: return@mapNotNull null
                val title = o.optJSONObject("im:name")?.optString("label").orEmpty().ifBlank { return@mapNotNull null }
                val artist = o.optJSONObject("im:artist")?.optString("label").orEmpty().ifBlank { return@mapNotNull null }
                val imgs = o.optJSONArray("im:image")
                val cover = if (imgs != null && imgs.length() > 0) big(imgs.optJSONObject(imgs.length() - 1)?.optString("label")) else null
                val rel = parseDay(o.optJSONObject("im:releaseDate")?.optString("label").orEmpty())
                val cat = o.optJSONObject("category")?.optJSONObject("attributes")?.optString("term").orEmpty()
                MusicCandidate(title, artist, cover, 1f - i / 50f, rel, genreOfTag(cat), cat, true, null, "itunes-chart-$country")
            }
        } catch (_: Throwable) { emptyList() }
    }

    /** Newest songs of an artist the listener likes (iTunes search, newest first). */
    suspend fun itunesNewest(c: Context, artist: String, genre: String, sub: String): List<MusicCandidate> = withContext(Dispatchers.IO) {
        try {
            val body = MusicHttp.get(c, "https://itunes.apple.com/search?term=${MusicText.enc(artist)}&media=music&entity=song&limit=25", 12 * 3600_000L) ?: return@withContext emptyList()
            val arr = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
            val key = MusicText.artistKey(artist)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .filter { val a = MusicText.artistKey(it.optString("artistName")); a.contains(key) || key.contains(a) }
                .map { o ->
                    MusicCandidate(
                        o.optString("trackName"), o.optString("artistName"), big(o.optString("artworkUrl100")), 0.5f,
                        parseDay(o.optString("releaseDate")), genre, sub, false, artist, "itunes-new"
                    )
                }.filter { it.title.isNotBlank() }.sortedByDescending { it.releaseMs }.take(4)
        } catch (_: Throwable) { emptyList() }
    }

    private fun genreOfTag(tag: String): String {
        val low = tag.lowercase(Locale.ROOT)
        return listOf("hip" to "Hip-Hop", "rap" to "Hip-Hop", "dance" to "Electronic", "electronic" to "Electronic", "rock" to "Rock", "alternative" to "Rock",
            "r&b" to "R&B", "soul" to "Soul", "latin" to "Latin", "bollywood" to "Bollywood", "indian" to "Bollywood", "pop" to "Pop", "metal" to "Metal",
            "jazz" to "Jazz", "classical" to "Classical", "country" to "Folk", "folk" to "Folk").firstOrNull { low.contains(it.first) }?.second ?: "Pop"
    }

    /** YouTube Music Songs-filtered search (`music_songs` with safe fallback): already playable, scored by `audioTrackScore`. */
    suspend fun youtube(c: Context, query: String, genre: String, sub: String, relatedTo: String?, n: Int): List<MusicCandidate> = withContext(Dispatchers.IO) {
        try {
            OnlineMusicService.searchMusicSongs(query, limit = (n * 2).coerceAtLeast(16))
                .filter {
                    OnlineMusicService.isAudioOrMusicContent(it.title, it.artist, it.durationSec) &&
                        it.durationSec in 60L..720L &&
                        OnlineSearchRanker.isQualifiedAudioTrack(it)
                }
                .take(n).map { t ->
                    MusicCandidate(t.title, t.artist, t.thumbnailUrl, (ln(t.viewCount + 1.0) / ln(1e9)).toFloat().coerceIn(0f, 1f),
                        t.uploadDateEpochMs ?: 0L, genre, sub, false, relatedTo, "youtube", ready = t)
                }
        } catch (t: CancellationException) { throw t } catch (_: Throwable) { emptyList() }
    }

    private val radioCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<OnlineTrackResult>>>()

    /**
     * What YouTube Music itself plays after a song: the YouTube Mix (`RD<videoId>`) playlist filtered strictly
     * by `audioTrackScore >= 30` ("asli gaana" quality score), falling back cleanly on network errors.
     */
    suspend fun radio(c: Context, seedUrl: String, genre: String, sub: String, seedArtist: String?): List<MusicCandidate> = withContext(Dispatchers.IO) {
        val id = OnlineMusicService.extractVideoId(seedUrl) ?: return@withContext emptyList()
        val hit = radioCache[id]
        val tracks = if (hit != null && System.currentTimeMillis() - hit.first < 30 * 60_000L) hit.second else {
            val mix = try {
                OnlineMusicService.fetchPlaylistTracks("https://www.youtube.com/watch?v=$id&list=RD$id")
            } catch (t: CancellationException) { throw t } catch (_: Throwable) { emptyList() }
            val filtered = mix
                .filter {
                    it.videoUrl != seedUrl &&
                        it.durationSec in 60L..720L &&
                        OnlineMusicService.isAudioOrMusicContent(it.title, it.artist, it.durationSec) &&
                        OnlineSearchRanker.isQualifiedAudioTrack(it)
                }
                .distinctBy { MusicText.songKey(it.artist, it.title) }
            if (filtered.isNotEmpty()) radioCache[id] = System.currentTimeMillis() to filtered
            filtered
        }
        tracks.mapIndexed { i, t ->
            MusicCandidate(t.title, t.artist, t.thumbnailUrl, 1f - i.toFloat() / tracks.size.coerceAtLeast(1), t.uploadDateEpochMs ?: 0L,
                genre, sub, false, seedArtist, "radio", ready = t)
        }
    }

    private val sem = Semaphore(12)
    private val BAD = Regex("\\b(live|cover|karaoke|reaction|8d|nightcore|sped up|speed up|slowed|reverb|instrumental|tutorial|lesson)\\b")

    /** A candidate from a chart / related artist -> the playable YouTube Music track (cached forever once found). */
    suspend fun playable(c: Context, cand: MusicCandidate): OnlineTrackResult? {
        cand.ready?.let { return it }
        val key = MusicText.songKey(cand.artist, cand.title)
        MusicCache.getResolved(c, key)?.let { return it.copy(thumbnailUrl = cand.coverUrl ?: it.thumbnailUrl) }
        return sem.withPermit {
            try {
                val bt = MusicText.baseTitle(cand.title)
                if (bt.isBlank()) return@withPermit null
                val candBad = BAD.findAll(MusicText.norm(cand.title)).map { it.value }.toSet()
                val best = OnlineMusicService.search("${cand.artist} ${cand.title}")
                    .filter { OnlineMusicService.isAudioOrMusicContent(it.title, it.artist, it.durationSec) && it.durationSec in 60L..720L }
                    .firstOrNull { r ->
                        val t = MusicText.baseTitle(r.title)
                        val bad = BAD.findAll(MusicText.norm(r.title)).map { it.value }.toSet()
                        (t.contains(bt) || (t.length > 3 && bt.contains(t))) && bad.all { it in candBad }
                    } ?: return@withPermit null
                MusicCache.putResolved(c, key, best)
                best.copy(thumbnailUrl = cand.coverUrl ?: best.thumbnailUrl)
            } catch (t: CancellationException) { throw t } catch (_: Throwable) { null }
        }
    }
}

// ------------------------------------------------------------------------------------------------ ranking + feed

internal class MusicProfile(
    val genres: Map<String, Double>, val subs: Map<String, Double>, val artists: Map<String, Double>,
    val eras: Map<String, Double>, val langs: Map<String, Double>,
    val artistNames: List<String>, val recent: List<MusicTaste.Played>, val heardKeys: Set<String>, val rejected: Set<String>,
    val coldStart: Boolean
) {
    val topGenres: List<String> get() = genres.entries.sortedByDescending { it.value }.map { it.key }
    val topSubs: List<String> get() = subs.entries.sortedByDescending { it.value }.map { it.key }
    val topLanguage: String get() = langs.entries.maxByOrNull { it.value }?.key.orEmpty()
}

internal class RankWeights(val g: Double, val s: Double, val a: Double, val era: Double, val pop: Double, val fresh: Double, val trend: Double, val rel: Double, val emerging: Double = 0.0) {
    companion object {
        val BALANCED = RankWeights(0.28, 0.14, 0.12, 0.06, 0.12, 0.08, 0.08, 0.12)
        val TRENDING = RankWeights(0.20, 0.05, 0.0, 0.0, 0.25, 0.20, 0.50, 0.0)
        val NEW = RankWeights(0.20, 0.10, 0.10, 0.0, 0.10, 0.60, 0.10, 0.10)
        val POPULAR = RankWeights(0.35, 0.10, 0.05, 0.05, 0.50, 0.05, 0.15, 0.05)
        val DISCOVER = RankWeights(0.35, 0.20, 0.0, 0.05, 0.0, 0.10, 0.0, 0.10, emerging = 0.25)
        val SIMILAR = RankWeights(0.30, 0.25, 0.10, 0.10, 0.10, 0.05, 0.0, 0.10)
        /** YouTube's own radio order dominates (popularity = position in the radio); taste only breaks ties. */
        val RADIO = RankWeights(0.05, 0.03, 0.08, 0.0, 0.85, 0.0, 0.0, 0.1)
    }
}

object MusicRecoEngine {
    private const val FEED_TTL_MS = 3L * 3600_000L
    private val COLD_GENRES = mapOf("Bollywood" to 0.75, "Hindi" to 0.65, "Indian Pop" to 0.55, "Punjabi" to 0.45, "Pop" to 0.40)
    private val DISCOVERY_GENRES = listOf("Bollywood", "Indian Pop", "Punjabi", "Pop", "Lo-Fi", "Retro Hindi", "Hip-Hop", "Rock", "R&B", "Indie", "Jazz", "Classical")

    private fun norm(m: List<Pair<String, Double>>): Map<String, Double> {
        val mx = m.maxOfOrNull { it.second } ?: return emptyMap()
        return m.associate { it.first to (it.second / mx) }
    }

    private fun profile(c: Context): MusicProfile {
        val g = MusicTaste.top(c, "g:", 8)
        val artists = MusicTaste.top(c, "a:", 10)
        val played = MusicTaste.played(c)
        val now = System.currentTimeMillis()
        val heard = played.filter { now - it.last < 14L * 24 * 3600_000L }.map { MusicText.songKey(it.artist, it.title) }.toSet()
        val rejected = played.filter { MusicTaste.isRejected(c, it.url) }.map { MusicText.songKey(it.artist, it.title) }.toSet()
        val cold = g.isEmpty()
        return MusicProfile(
            genres = if (cold) COLD_GENRES else norm(g), subs = norm(MusicTaste.top(c, "s:", 8)), artists = norm(artists),
            eras = norm(MusicTaste.top(c, "e:", 6)), langs = norm(MusicTaste.top(c, "l:", 4)),
            artistNames = MusicTaste.played(c).groupBy { MusicText.artistKey(it.artist) }.mapNotNull { (k, v) ->
                val s = MusicTaste.score(c, "a:$k"); if (s > 0.15) Triple(v.first().artist, s, k) else null
            }.sortedByDescending { it.second }.map { it.first }.take(8),
            recent = MusicTaste.recent(c, 8), heardKeys = heard, rejected = rejected, coldStart = cold
        )
    }

    private fun eraOf(ms: Long): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return "${cal.get(java.util.Calendar.YEAR) / 10 * 10}s"
    }

    private fun score(p: MusicProfile, c: MusicCandidate, w: RankWeights, now: Long): Double {
        val g = p.genres[c.genre] ?: 0.0
        val s = p.subs[c.subgenre] ?: 0.0
        val a = p.artists[MusicText.artistKey(c.artist)] ?: 0.0
        val era = if (c.releaseMs > 0) p.eras[eraOf(c.releaseMs)] ?: 0.0 else 0.0
        val ageDays = if (c.releaseMs > 0) (now - c.releaseMs) / 86_400_000.0 else 400.0
        val fresh = if (c.releaseMs > 0) exp(-ageDays.coerceAtLeast(0.0) / 90.0) else 0.2
        var v = w.g * g + w.s * s + w.a * a + w.era * era + w.pop * c.popularity + w.fresh * fresh +
            w.trend * (if (c.trend) 1.0 else 0.0) + w.rel * (if (c.relatedTo != null) 1.0 else 0.0) + w.emerging * (1.0 - c.popularity) * (if (a == 0.0) 1.0 else 0.0)
        if (MusicText.songKey(c.artist, c.title) in p.heardKeys) v *= 0.35
        return v
    }

    /**
     * Sorted + filtered + artist-diverse picks: no duplicate song (any version), no rejected / skipped song, [perArtist] songs of one artist
     * at most, and no more than 70% of one sub-genre. [taken] is shared between sections so one song never shows twice.
     */
    private fun pick(p: MusicProfile, cands: List<MusicCandidate>, w: RankWeights, limit: Int, perArtist: Int, taken: MutableSet<String>, now: Long, allowHeard: Boolean = false): List<MusicCandidate> {
        val scored = cands.map { it to score(p, it, w, now) }.sortedByDescending { it.second }
        val out = ArrayList<MusicCandidate>()
        val artistCount = HashMap<String, Int>()
        val subCount = HashMap<String, Int>()
        val pickedWords = ArrayList<Set<String>>()
        for ((cand, _) in scored) {
            if (out.size >= limit) break
            val key = MusicText.songKey(cand.artist, cand.title)
            if (key in taken || key in p.rejected) continue
            // versions of one song with a slightly different title ("Unique Dance", "Unique Dance Deewana") are the same song
            val words = MusicText.baseTitle(cand.title).split(' ').filter { it.length > 2 }.toSet()
            if (words.size >= 2 && pickedWords.any { o -> o.size >= 2 && o.intersect(words).size.toDouble() / o.union(words).size >= 0.6 }) continue
            if (!allowHeard && key in p.heardKeys) continue
            val ak = MusicText.artistKey(cand.artist)
            if ((artistCount[ak] ?: 0) >= perArtist) continue
            if (cand.subgenre.isNotBlank() && out.size >= 6 && (subCount[cand.subgenre] ?: 0) >= (limit * 0.7).toInt().coerceAtLeast(4)) continue
            taken.add(key)
            pickedWords.add(words)
            artistCount[ak] = (artistCount[ak] ?: 0) + 1
            subCount[cand.subgenre] = (subCount[cand.subgenre] ?: 0) + 1
            out.add(cand)
        }
        return out
    }

    private suspend fun resolveAll(c: Context, picked: List<MusicCandidate>, limit: Int): List<OnlineTrackResult> = coroutineScope {
        val hidden = OnlineMediaLibrary.notInterestedSet(c, OnlineMediaLibrary.KIND_AUDIO)
        val blockedArtists = OnlineMediaLibrary.blockedChannels(c, OnlineMediaLibrary.KIND_AUDIO)
        picked.map { cand -> async { cand to MusicSources.playable(c, cand) } }.awaitAll()
            .mapNotNull { (_, t) -> t }
            .filter {
                it.videoUrl !in hidden &&
                    it.artist.lowercase(Locale.ROOT) !in blockedArtists &&
                    OnlineSearchRanker.isQualifiedAudioTrack(it)
            }
            .distinctBy { it.videoUrl }.take(limit)
    }

    // ----------------------------------------------------------------------------------- candidate pools

    private class Pool(val all: List<MusicCandidate>, val relatedArtists: List<MusicArtist>)

    private suspend fun gather(c: Context, p: MusicProfile): Pool = coroutineScope {
        val genres = p.topGenres.take(3)
        val subs = p.topSubs.take(3)
        val artists = p.artistNames.take(4)
        fun genreOfArtist(a: String): Pair<String, String> {
            val e = MusicTaste.played(c).firstOrNull { MusicText.artistKey(it.artist) == MusicText.artistKey(a) }?.let { MusicTaste.track(c, it.url) }
            return (e?.optString("g").orEmpty().ifBlank { genres.firstOrNull().orEmpty() }) to e?.optString("s").orEmpty()
        }
        val relatedArtists = java.util.Collections.synchronizedList(ArrayList<MusicArtist>())

        val tops = artists.map { a -> async {
            val dz = MusicSources.deezerArtist(c, a) ?: return@async emptyList<MusicCandidate>()
            val (g, s) = genreOfArtist(a)
            MusicSources.deezerTop(c, dz.id, 8, g, s, a)
        } }
        val related = artists.take(3).map { a -> async {
            val dz = MusicSources.deezerArtist(c, a) ?: return@async emptyList<MusicCandidate>()
            val (g, s) = genreOfArtist(a)
            val rel = MusicSources.deezerRelated(c, dz.id, 6).filter { r -> artists.none { MusicText.artistKey(it) == MusicText.artistKey(r.name) } }
            rel.forEach { relatedArtists.add(MusicArtist(it.name, it.pic, it.fans)) }
            rel.take(4).map { r -> async { MusicSources.deezerTop(c, r.id, 3, g, s, a) } }.awaitAll().flatten()
        } }
        val charts = async {
            kotlinx.coroutines.withTimeoutOrNull(6500L) {
                val c0 = async { MusicSources.deezerChart(c, 0, 35, "") }
                val cg = genres.mapNotNull { g -> MusicSources.deezerGenreId(g)?.let { id -> async { MusicSources.deezerChart(c, id, 22, g) } } }
                val ci = async { MusicSources.itunesChart(c, MusicSources.chartCountry(p.topLanguage)) }
                (listOf(c0) + cg + listOf(ci)).awaitAll().flatten()
            } ?: emptyList()
        }
        val yt = (subs.ifEmpty { genres }).take(3).flatMap { sg ->
            val g = genres.firstOrNull().orEmpty()
            val gOfSub = MusicTaste.top(c, "s:", 8).firstOrNull { it.first == sg }?.let { g } ?: g
            listOf(
                async { MusicSources.youtube(c, "$sg new songs 2026", gOfSub, sg, null, 8) },
                async { MusicSources.youtube(c, "best $sg songs popular", gOfSub, sg, null, 8) }
            )
        }
        val indiaWarmup = if (p.coldStart || genres.any { it in setOf("Bollywood", "Hindi", "Indian Pop", "Punjabi", "Bhojpuri", "Haryanvi", "Tamil", "Telugu") }) {
            listOf(
                async { MusicSources.youtube(c, "latest hindi songs 2026", "Bollywood", "Hindi", null, 10) },
                async { MusicSources.youtube(c, "top popular indian songs", "Bollywood", "Hindi", null, 8) },
                async { MusicSources.youtube(c, "evergreen 90s hindi bollywood hits", "Bollywood", "Retro Hindi", null, 8) }
            )
        } else emptyList()
        val newest = artists.take(3).map { a -> async { val (g, s) = genreOfArtist(a); MusicSources.itunesNewest(c, a, g, s) } }

        val radios = p.recent.distinctBy { MusicText.artistKey(it.artist) }.take(3).map { r -> async {
            val e = MusicTaste.track(c, r.url)
            kotlinx.coroutines.withTimeoutOrNull(5500L) {
                MusicSources.radio(c, r.url, e?.optString("g").orEmpty(), e?.optString("s").orEmpty(), r.artist)
            } ?: emptyList()
        } }
        val all = (tops + related + listOf(charts) + yt + indiaWarmup + newest + radios).awaitAll().flatten()
        Pool(all, relatedArtists.distinctBy { it.name })
    }

    private fun shortTitle(t: String) = MusicText.baseTitle(t).split(' ').filter { it.isNotBlank() }.take(4).joinToString(" ").replaceFirstChar { it.uppercase() }

    // ----------------------------------------------------------------------------------- public API

    fun cachedFeed(c: Context): List<MusicFeedSection> = MusicCache.loadFeed(c)?.second.orEmpty()

    /** The key that makes versions of one song the same song (used to show every song once). */
    fun songKeyOf(artist: String, title: String): String = MusicText.songKey(artist, title)

    /** True when the saved feed is older than 3 hours, missing, or the listener played something new since. */
    fun feedNeedsRefresh(c: Context): Boolean {
        val saved = MusicCache.loadFeed(c) ?: return true
        return System.currentTimeMillis() - saved.first > FEED_TTL_MS
    }

    /**
     * The Music Feed: Recommended for you, Based on recently played, Similar songs, Trending music, Popular in your genres, New releases,
     * Similar artists, Discover new music and Genre based picks. Each finished section is passed to [onSection] at once, so the screen
     * fills while the rest is still loading. Without network the last saved feed is returned.
     */
    suspend fun feed(c: Context, taken: MutableSet<String>, onSection: (suspend (MusicFeedSection) -> Unit)? = null): List<MusicFeedSection> = withContext(Dispatchers.Default) {
        val p = profile(c)
        val pool = try { gather(c, p) } catch (t: CancellationException) { throw t } catch (_: Throwable) { Pool(emptyList(), emptyList()) }
        if (pool.all.isEmpty()) return@withContext cachedFeed(c)
        val now = System.currentTimeMillis()
        val out = java.util.Collections.synchronizedList(ArrayList<MusicFeedSection>())
        suspend fun add(id: String, title: String, picked: List<MusicCandidate>, limit: Int) {
            val tracks = resolveAll(c, picked, limit)
            if (tracks.size >= 3) {
                val s = MusicFeedSection(id, title, tracks)
                out.add(s)
                onSection?.invoke(s)
            }
        }
        val last = p.recent.firstOrNull()
        val lastArtistKey = last?.let { MusicText.artistKey(it.artist) }.orEmpty()

        // Pre-pick deterministically before resolving in parallel so `taken` deduplication stays strict
        val recPicked = pick(p, pool.all, RankWeights.BALANCED, 28, 2, taken, now)
        val recentPicked = if (last != null) {
            val basedOn = pool.all.filter { it.source == "radio" && it.relatedTo != null && MusicText.artistKey(it.relatedTo) == lastArtistKey }
            pick(p, basedOn, RankWeights.RADIO, 14, 2, taken, now, allowHeard = true)
        } else emptyList()
        val second = if (last != null) p.recent.firstOrNull { MusicText.artistKey(it.artist) != lastArtistKey } else null
        val similarPicked = if (second != null) {
            val secKey = MusicText.artistKey(second.artist)
            val more = pool.all.filter { it.source == "radio" && it.relatedTo != null && MusicText.artistKey(it.relatedTo) == secKey }
            pick(p, more, RankWeights.RADIO, 14, 2, taken, now, allowHeard = true)
        } else emptyList()

        // Stream primary shelves first, then resolve remaining shelves concurrently
        coroutineScope {
            val jRec = async { add("recommended", "Recommended for you", recPicked, 24) }
            val jRecent = async {
                if (last != null && recentPicked.isNotEmpty()) {
                    add("recent", "Based on ${shortTitle(last.title).ifBlank { "your last song" }}", recentPicked, 12)
                }
            }
            val jSimilar = async {
                if (second != null && similarPicked.isNotEmpty()) {
                    add("similar", "More like ${shortTitle(second.title).ifBlank { second.artist }}", similarPicked, 12)
                }
            }
            jRecent.await(); jSimilar.await(); jRec.await()
        }

        val myGenres = p.topGenres.take(3).toSet()
        val trendPicked = pick(p, pool.all.filter { it.trend }, RankWeights.TRENDING, 12, 2, taken, now)
        val popPicked = pick(p, pool.all.filter { it.genre in myGenres }, RankWeights.POPULAR, 12, 2, taken, now)
        val newPicked = pick(p, pool.all.filter { it.releaseMs > 0 && now - it.releaseMs < 90L * 86_400_000L }, RankWeights.NEW, 12, 2, taken, now)
        val discPicked = pick(p, pool.all.filter { (p.artists[MusicText.artistKey(it.artist)] ?: 0.0) == 0.0 }, RankWeights.DISCOVER, 12, 1, taken, now)
        val genrePicked = p.topGenres.take(2).map { g -> g to pick(p, pool.all.filter { it.genre == g }, RankWeights.BALANCED, 10, 2, taken, now) }

        if (pool.relatedArtists.isNotEmpty()) {
            val s = MusicFeedSection("artists", "Similar artists", emptyList(), pool.relatedArtists.sortedByDescending { it.fans }.take(14))
            out.add(s); onSection?.invoke(s)
        }
        coroutineScope {
            val jobs = listOf(
                async { add("trending", "Trending music", trendPicked, 10) },
                async { add("popular", "Popular in your genres", popPicked, 10) },
                async { add("new", "New releases", newPicked, 10) },
                async { add("discover", "Discover new music", discPicked, 10) }
            ) + genrePicked.map { (g, gp) -> async { add("genre_$g", "$g picks", gp, 8) } }
            jobs.awaitAll()
        }
        if (out.isNotEmpty()) MusicCache.saveFeed(c, out.toList())
        out.toList()
    }

    /** More sections for the endless scroll: the listener's genres first (newest taste first), new categories later. */
    suspend fun moreSections(c: Context, batch: Int, taken: MutableSet<String>): List<MusicFeedSection> = withContext(Dispatchers.Default) {
        val p = profile(c)
        val mine = p.topGenres
        val rotation = if (batch <= 6 && mine.isNotEmpty()) mine else (mine + DISCOVERY_GENRES.filter { it !in mine }.shuffled())
        val g = rotation[batch % rotation.size]
        val now = System.currentTimeMillis()
        val out = ArrayList<MusicFeedSection>()
        val cands = coroutineScope {
            val a = async { MusicSources.deezerGenreId(g)?.let { MusicSources.deezerChart(c, it, 30, g) }.orEmpty() }
            val b = async { MusicSources.youtube(c, "$g popular songs", g, "", null, 10) + MusicSources.youtube(c, "$g new songs 2026", g, "", null, 10) }
            val d = async {
                val seed = p.artistNames.getOrNull(batch % (p.artistNames.size.coerceAtLeast(1)))
                if (seed == null) emptyList() else MusicSources.deezerArtist(c, seed)?.let { dz ->
                    MusicSources.deezerRelated(c, dz.id, 5).take(4).map { r -> async { MusicSources.deezerTop(c, r.id, 3, g, "", seed) } }.awaitAll().flatten()
                }.orEmpty()
            }
            a.await() + b.await() + d.await()
        }
        val popular = resolveAll(c, pick(p, cands, RankWeights.POPULAR, 14, 2, taken, now), 12)
        if (popular.size >= 3) out.add(MusicFeedSection("more_pop_${g}_$batch", "$g popular", popular))
        val fresh = resolveAll(c, pick(p, cands.filter { it.releaseMs > 0 }, RankWeights.NEW, 12, 2, taken, now), 10)
        if (fresh.size >= 3) out.add(MusicFeedSection("more_new_${g}_$batch", "New in $g", fresh))
        val rel = resolveAll(c, pick(p, cands.filter { it.relatedTo != null }, RankWeights.SIMILAR, 12, 2, taken, now), 10)
        if (rel.size >= 3) out.add(MusicFeedSection("more_rel_${g}_$batch", "Because you like ${p.artistNames.getOrNull(batch % p.artistNames.size.coerceAtLeast(1)) ?: g}", rel))
        out
    }

    private const val MAX_CONSECUTIVE_SAME_ARTIST = 2
    private const val MAX_ARTIST_QUEUE_CAP = 3

    /**
     * Category-aware (language/genre/mood/era) Up Next queue built from `RD<videoId>` + Songs-filter category searches.
     * Enforces audioTrackScore >= 30, removes active song remix/cover/duplicate versions, filters Audio-blocked channels,
     * and caps consecutive same-artist tracks to <= 2 and total share to <= 3.
     */
    suspend fun queueAfterPlay(c: Context, seed: OnlineTrackResult, count: Int = 30): List<OnlineTrackResult> = withContext(Dispatchers.Default) {
        val hidden = OnlineMediaLibrary.notInterestedSet(c, OnlineMediaLibrary.KIND_AUDIO)
        val blockedArtists = OnlineMediaLibrary.blockedChannels(c, OnlineMediaLibrary.KIND_AUDIO)
        val p = profile(c)
        val meta = withTimeoutOrNull(3000L) { MusicMetadataResolver.resolve(c, seed.artist, seed.title) } ?: MusicMeta.UNKNOWN
        val radioCands = MusicSources.radio(c, seed.videoUrl, meta.genre, meta.subgenre, seed.artist)
        val categoryLabel = listOf(meta.language, meta.mood, meta.subgenre.ifBlank { meta.genre }, meta.era)
            .filter { it.isNotBlank() }.joinToString(" ")
        val extraJobs = coroutineScope {
            val artistSongs = async {
                if (seed.artist.isNotBlank()) MusicSources.youtube(c, "${seed.artist} songs", meta.genre, meta.subgenre, seed.artist, 8)
                else emptyList()
            }
            val catSongs = async {
                if (categoryLabel.isNotBlank()) MusicSources.youtube(c, "$categoryLabel songs", meta.genre, meta.subgenre, null, 14)
                else emptyList()
            }
            val diffArtistCat = async {
                val g = meta.genre.ifBlank { p.topGenres.firstOrNull().orEmpty() }
                if (g.isNotBlank()) MusicSources.youtube(c, "best $g hits", g, meta.subgenre, null, 12)
                else emptyList()
            }
            artistSongs.await() + catSongs.await() + diffArtistCat.await()
        }
        val cands = radioCands + extraJobs
        val seedKey = MusicText.songKey(seed.artist, seed.title)
        val seedBase = OnlineSearchRanker.normalizedBaseTitle(seed.title)
        val seedArtist = MusicText.artistKey(seed.artist)
        val scored = cands.mapNotNull { cand ->
            val t = cand.ready ?: return@mapNotNull null
            if (!OnlineSearchRanker.isQualifiedAudioTrack(t)) return@mapNotNull null
            if (t.artist.lowercase(Locale.ROOT) in blockedArtists) return@mapNotNull null
            val key = MusicText.songKey(t.artist, t.title)
            val candBase = OnlineSearchRanker.normalizedBaseTitle(t.title)
            val sameSongVariant = (key == seedKey) ||
                (seedBase.length >= 4 && candBase.isNotBlank() && (candBase == seedBase || candBase.contains(seedBase) || seedBase.contains(candBase)))
            if (t.videoUrl in hidden || sameSongVariant || key in p.rejected) return@mapNotNull null
            val order = if (cand.source == "radio") cand.popularity.toDouble() else cand.popularity * 0.55
            val affinity = p.artists[MusicText.artistKey(t.artist)] ?: 0.0
            val heardPenalty = if (key in p.heardKeys) 0.25 else 0.0
            Triple(t, key, order * 0.72 + affinity * 0.22 - heardPenalty)
        }.sortedByDescending { it.third }
        val taken = HashSet<String>()
        val perArtist = HashMap<String, Int>()
        val chosen = ArrayList<OnlineTrackResult>()
        val queueShareCap = minOf(MAX_ARTIST_QUEUE_CAP, (count / 5).coerceAtLeast(2))
        for ((t, key, _) in scored) {
            if (chosen.size >= count) break
            val ak = MusicText.artistKey(t.artist)
            if (!taken.add(key) || (perArtist[ak] ?: 0) >= queueShareCap) continue
            perArtist[ak] = (perArtist[ak] ?: 0) + 1
            chosen.add(t)
        }
        // Max 2 consecutive songs from the same artist, preferring diverse artists in between
        val spaced = ArrayList<OnlineTrackResult>()
        val rest = chosen.toMutableList()
        var prevArtist = seedArtist
        var runCount = 1
        while (rest.isNotEmpty()) {
            val pickIdx = rest.indexOfFirst {
                val ak = MusicText.artistKey(it.artist)
                ak != prevArtist || runCount < MAX_CONSECUTIVE_SAME_ARTIST
            }.let { idx ->
                // Prefer switching artist whenever possible; fallback only if forced
                val diffIdx = rest.indexOfFirst { MusicText.artistKey(it.artist) != prevArtist }
                if (diffIdx >= 0) diffIdx else if (idx >= 0) idx else 0
            }
            val t = rest.removeAt(pickIdx)
            val ak = MusicText.artistKey(t.artist)
            if (ak == prevArtist) runCount++ else { prevArtist = ak; runCount = 1 }
            spaced.add(t)
        }
        spaced
    }

    /** Exactly the extra songs for the speed dial: different artists / genres, nothing the listener heard lately. */
    suspend fun speedDialExtras(c: Context, count: Int = 2): List<OnlineTrackResult> = withContext(Dispatchers.Default) {
        val p = profile(c)
        val hidden = OnlineMediaLibrary.notInterestedSet(c, OnlineMediaLibrary.KIND_AUDIO)
        val blockedArtists = OnlineMediaLibrary.blockedChannels(c, OnlineMediaLibrary.KIND_AUDIO)
        val out = ArrayList<OnlineTrackResult>()
        val taken = HashSet<String>()
        for (r in p.recent.distinctBy { MusicText.artistKey(it.artist) }.take(count + 1)) {
            if (out.size >= count) break
            val first = MusicSources.radio(c, r.url, "", "", r.artist).mapNotNull { it.ready }.firstOrNull {
                it.videoUrl !in hidden &&
                    it.artist.lowercase(Locale.ROOT) !in blockedArtists &&
                    OnlineSearchRanker.isQualifiedAudioTrack(it) &&
                    MusicText.songKey(it.artist, it.title) !in p.heardKeys && MusicText.songKey(it.artist, it.title) !in p.rejected &&
                    MusicText.artistKey(it.artist) != MusicText.artistKey(r.artist)
            } ?: continue
            if (taken.add(MusicText.songKey(first.artist, first.title))) out.add(first)
        }
        out
    }

    /** Artists for the Artists tab: replayed ones (with picture), similar ones and the popular ones of the listener's genres. */
    suspend fun artistSections(c: Context): List<Pair<String, List<MusicArtist>>> = withContext(Dispatchers.Default) {
        val p = profile(c)
        val out = ArrayList<Pair<String, List<MusicArtist>>>()
        val mine = coroutineScope {
            MusicTaste.repeatedArtists(c, 2).map { it.first }.take(12).map { a -> async { MusicSources.deezerArtist(c, a)?.let { MusicArtist(it.name, it.pic, it.fans) } ?: MusicArtist(a, null, 0) } }.awaitAll()
        }
        val seen = HashSet<String>()
        fun fresh(l: List<MusicArtist>) = l.filter { seen.add(MusicText.artistKey(it.name)) }
        fresh(mine).takeIf { it.isNotEmpty() }?.let { out.add("Artists you replay" to it) }
        val pool = try { gather(c, p) } catch (t: CancellationException) { throw t } catch (_: Throwable) { Pool(emptyList(), emptyList()) }
        fresh(pool.relatedArtists.sortedByDescending { it.fans }.take(15)).takeIf { it.isNotEmpty() }?.let { out.add("Similar to your artists" to it) }
        for (g in p.topGenres.take(3)) {
            val id = MusicSources.deezerGenreId(g) ?: continue
            fresh(MusicSources.deezerChartArtists(c, id, 15)).takeIf { it.isNotEmpty() }?.let { out.add("Popular in $g" to it) }
        }
        out
    }

    /** Artists the listener replays with at least [minSongs] different songs, and his top genres: the seeds for the Albums tab. */
    fun albumSeeds(c: Context): Pair<List<String>, List<String>> {
        val p = profile(c)
        val rep = MusicTaste.repeatedArtists(c, 4).map { it.first }.ifEmpty { p.artistNames.take(2) }.take(3)
        return rep to p.topGenres.take(3)
    }

    private val ADJACENT = mapOf(
        "Phonk" to listOf("Brazilian Phonk", "Drift Phonk", "Hip-Hop", "Trap", "Electronic"),
        "Hip-Hop" to listOf("Rap", "Trap", "Drill", "R&B"), "Bollywood" to listOf("Hindi pop", "Punjabi", "Sufi", "Romantic Hindi"),
        "Bhojpuri" to listOf("Haryanvi", "Punjabi", "Hindi folk"), "Punjabi" to listOf("Haryanvi", "Bollywood", "Hip-Hop"),
        "Haryanvi" to listOf("Punjabi", "Bhojpuri", "Hindi pop"), "Pop" to listOf("Dance pop", "Indie pop", "R&B"),
        "Electronic" to listOf("House", "EDM", "Synthwave", "Phonk"), "Rock" to listOf("Alternative rock", "Metal", "Punk"),
        "Lo-Fi" to listOf("Ambient", "Chill", "Instrumental"), "Tamil" to listOf("Telugu", "Malayalam", "Kannada"),
        "Telugu" to listOf("Tamil", "Kannada", "Malayalam"), "Latin" to listOf("Reggaeton", "Brazilian funk", "Salsa"),
        "R&B" to listOf("Soul", "Hip-Hop", "Pop"), "Metal" to listOf("Rock", "Hard rock", "Punk"), "Devotional" to listOf("Bhajan", "Sufi", "Classical")
    )

    /** The listener's own categories: sub-genres, genres and languages he really plays (newest taste first). */
    fun favoriteCategories(c: Context): List<String> {
        val p = profile(c)
        return (p.topSubs.take(3) + p.topGenres.take(3) + p.topLanguage.takeIf { it.isNotBlank() && it != "English" }.let { listOfNotNull(it) }).distinct()
    }

    /** Categories next to his own (Phonk -> Brazilian phonk, Trap, Hip-Hop ...). */
    fun adjacentCategories(c: Context): List<String> {
        val mine = favoriteCategories(c)
        return mine.flatMap { ADJACENT[it].orEmpty() }.distinct().filter { it !in mine }
    }

    /** Everything else: new categories to discover. */
    fun diverseCategories(c: Context): List<String> {
        val own = (favoriteCategories(c) + adjacentCategories(c)).toSet()
        return (DISCOVERY_GENRES + listOf("Indie", "K-Pop", "Afrobeats", "Reggaeton", "Country", "Gospel", "Blues", "Lo-Fi", "Retro Hindi", "90s Hindi", "Tamil", "Telugu")).filter { it !in own }.distinct()
    }

    /** Popular + new songs of one category (for the endless scroll). */
    suspend fun categorySongs(c: Context, category: String, taken: MutableSet<String>, limit: Int = 12): List<OnlineTrackResult> = withContext(Dispatchers.Default) {
        val p = profile(c)
        val cands = MusicSources.youtube(c, "$category popular songs", category, "", null, 12) + MusicSources.youtube(c, "$category new songs 2026", category, "", null, 10)
        resolveAll(c, pick(p, cands, RankWeights.POPULAR, limit + 4, 2, taken, System.currentTimeMillis()), limit)
    }

    fun topGenres(c: Context): List<String> = profile(c).topGenres.take(4)
    fun topSubgenres(c: Context): List<String> = profile(c).topSubs.take(4)
    fun recentArtists(c: Context, n: Int): List<String> = MusicTaste.recent(c, n * 2).map { it.artist }.filter { it.isNotBlank() }.distinct().take(n)
}
