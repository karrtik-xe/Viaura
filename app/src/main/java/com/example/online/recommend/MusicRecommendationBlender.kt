package com.example.util

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.random.Random

/**
 * Generic list-mixing helpers (used by the Online Video feed). The Online Music recommendation engine is further down this file.
 *
 * Old description - Builds Online Music recommendations as a deliberate mix:
 *  - at least [SIMILAR_SHARE] (65%) "similar" tracks, i.e. what the listener is playing / usually plays, and
 *  - the remaining ~35% "discovery" tracks from unrelated genres/moods, so the listener keeps meeting
 *    music outside their usual category.
 *
 * Used by the auto-queue that follows a played online track and by the endless "Recommended for you" feed.
 * All network access goes through [OnlineMusicService.search]; [mix] itself is pure and unit-testable.
 */
object OnlineRecommendationMixer {

    const val SIMILAR_SHARE = 0.65

    /** Suffixes so repeated batches for the same base query return different results. */
    private val QUERY_MODIFIERS = listOf(
        "songs", "best songs", "hits", "new songs", "top tracks", "unplugged", "live", "audio"
    )

    /**
     * Combines two pools into one list of [total] items where ~[similarShare] come from [similar] and the
     * rest from [discovery]. Discovery items are spread evenly through the list (not bunched at the end).
     * If one pool is too small the other one fills the gap so the list stays as full as possible.
     */
    fun <T> mix(
        similar: List<T>,
        discovery: List<T>,
        total: Int,
        similarShare: Double = SIMILAR_SHARE
    ): List<T> {
        if (total <= 0) return emptyList()
        val wantSimilar = kotlin.math.ceil(total * similarShare - 1e-9).toInt().coerceIn(0, total)
        val wantDiscovery = total - wantSimilar

        var takeSimilar = minOf(wantSimilar, similar.size)
        var takeDiscovery = minOf(wantDiscovery, discovery.size)

        var missing = total - takeSimilar - takeDiscovery
        if (missing > 0) {
            val extra = minOf(missing, similar.size - takeSimilar)
            takeSimilar += extra
            missing -= extra
        }
        if (missing > 0) {
            takeDiscovery += minOf(missing, discovery.size - takeDiscovery)
        }

        val s = similar.take(takeSimilar)
        val d = discovery.take(takeDiscovery)
        val n = s.size + d.size
        val out = ArrayList<T>(n)
        var si = 0
        var di = 0
        for (pos in 0 until n) {
            val useDiscovery = when {
                di >= d.size -> false
                si >= s.size -> true
                // Bresenham-style spread: a discovery item is "due" once its proportional share is reached.
                else -> ((pos + 1) * d.size) / n > di
            }
            if (useDiscovery) out.add(d[di++]) else out.add(s[si++])
        }
        return out
    }

    /**
     * Spreads several pools "here and there" through one list instead of in blocks: pool i gets [quotas] [i] places,
     * and those places are spread evenly over the list with a little random jitter, so a batch reads as a mixed feed
     * (same creator, trending of the same topic, other games, tech / AI / podcast, popular channels ...).
     * A pool that runs dry is topped up from the others, an item that is in several pools is used once.
     */
    fun <T> scatterMix(
        pools: List<List<T>>,
        quotas: List<Int>,
        total: Int,
        random: Random = Random.Default
    ): List<T> {
        if (total <= 0) return emptyList()
        val iters = pools.map { it.iterator() }
        val used = HashSet<T>()
        fun next(i: Int): T? {
            val iter = iters[i]
            while (iter.hasNext()) {
                val v = iter.next()
                if (used.add(v)) return v
            }
            return null
        }
        val slots = ArrayList<Pair<Double, Int>>()
        for ((i, q) in quotas.withIndex()) {
            if (i >= pools.size || q <= 0) continue
            for (k in 0 until q) {
                val jitter = (random.nextDouble() - 0.5) * 0.6 / q
                slots.add(((k + 0.5) / q + jitter) to i)
            }
        }
        slots.sortWith(compareBy({ it.first }, { it.second }))
        val out = ArrayList<T>(total)
        for ((_, i) in slots) {
            if (out.size >= total) break
            val v = next(i)
            if (v != null) out.add(v)
        }
        // short pools / more places wanted than the quotas add up to: fill from whichever pool still has something
        var i = 0
        while (out.size < total && i < pools.size) {
            val v = next(i)
            if (v == null) i++ else out.add(v)
        }
        return out
    }

    /** Interleaves several lists (one item from each in turn) so no single query/artist dominates. */
    fun <T> roundRobin(lists: List<List<T>>): List<T> {
        val out = ArrayList<T>()
        var index = 0
        while (true) {
            var added = false
            for (list in lists) {
                if (index < list.size) {
                    out.add(list[index])
                    added = true
                }
            }
            if (!added) break
            index++
        }
        return out
    }

    /**
     * Picks a base+modifier query that was not used yet in [used] (and records it). When every
     * combination has been used, [used] is cleared so the feed can keep going forever.
     */
    fun freshQuery(
        bases: List<String>,
        used: MutableSet<String>,
        random: Random = Random.Default,
        modifiers: List<String> = QUERY_MODIFIERS
    ): String? {
        if (bases.isEmpty()) return null
        repeat(2) {
            for (base in bases.shuffled(random)) {
                for (modifier in modifiers.shuffled(random)) {
                    val q = "$base $modifier".trim()
                    if (used.add(q)) return q
                }
            }
            used.clear()
        }
        return null
    }
}

// =====================================================================================================================
// ONLINE MUSIC RECOMMENDATION ENGINE
//
//  * Only songs that were REALLY PLAYED are seeds. Searching (typing a query, looking at results) never changes anything.
//  * Every played song is described by metadata (genre, sub-genre, language, era, mood when a tag says so) taken from free
//    sources (iTunes Search, MusicBrainz tags). The title is only a low-confidence fallback when no source knows the artist.
//  * Listening behaviour (time listened, finished / skipped, replays, favourites, playlist adds) is stored on the phone and
//    fades with time (half-life 30 days). One skip never rejects a genre.
//  * Candidates come from free sources (Deezer: related artists, top tracks, charts; iTunes charts; YouTube Music search),
//    are ranked on genre / sub-genre / artist / era / popularity / freshness / trend, filtered (duplicates, skipped, recently
//    heard) and made artist-diverse. Everything is cached on the phone; offline the last feed is shown.
//  * All work runs on background dispatchers and never touches the audio player.
// =====================================================================================================================

data class MusicMeta(
    val genre: String,
    val subgenre: String,
    val language: String,
    val year: Int,
    val mood: String,
    val confidence: Float,
    val source: String
) {
    val era: String get() = if (year in 1950..2100) "${year / 10 * 10}s" else ""
    companion object { val UNKNOWN = MusicMeta("", "", "", 0, "", 0f, "none") }
}

data class MusicArtist(val name: String, val pictureUrl: String?, val fans: Long)

data class MusicFeedSection(
    val id: String,
    val title: String,
    val tracks: List<OnlineTrackResult>,
    val artists: List<MusicArtist> = emptyList()
)

internal data class MusicCandidate(
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val popularity: Float,        // 0..1
    val releaseMs: Long,          // 0 = unknown
    val genre: String,            // genre hint from the source (chart category / seed)
    val subgenre: String,
    val trend: Boolean,
    val relatedTo: String?,       // seed artist this candidate is "similar to"
    val source: String,
    val ready: OnlineTrackResult? = null   // already playable (YouTube Music result)
)

internal object MusicText {
    fun norm(s: String): String = s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** "Song (Slowed) - Artist" / "[Official Video]" ... -> the plain song name, so versions of one song count once. */
    fun baseTitle(t: String): String = norm(
        t.replace(Regex("\\(.*?\\)|\\[.*?\\]|\\{.*?\\}"), " ")
            .substringBefore(" - ").substringBefore(" | ").substringBefore(" ft.").substringBefore(" feat")
    ).replace(Regex("\\b(official|video|audio|lyrics?|lyrical|slowed|reverb|sped up|speed up|remix|extended|ultra|version|hd|4k|mv)\\b"), " ")
        .replace(Regex("\\s+"), " ").trim()

    /** Versions / uploads of one song share a key. A one-word title also needs the artist (many songs are called "Love"). */
    fun songKey(artist: String, title: String): String {
        val bt = baseTitle(title)
        return if (bt.split(' ').count { it.isNotBlank() } >= 2) bt else norm(artist).take(24) + "|" + bt
    }
    fun artistKey(a: String): String = norm(a).replace(Regex("\\b(official|music|vevo|topic|records?|tv|channel)\\b"), "").replace(Regex("\\s+"), " ").trim()
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

/** Free metadata -> genre / sub-genre / language / era / mood. Results are cached on the phone per artist + song. */
object MusicMetadataResolver {
    private class Rule(val re: Regex, val genre: String, val sub: String)
    private fun r(alts: String, genre: String, sub: String) = Rule(Regex("\\b(?:$alts)\\b"), genre, sub)

    private val RULES = listOf(
        r("brazilian phonk|phonk brasileiro|funk phonk|brazilian funk|funk carioca|baile funk|funk brasileiro|funk br", "Phonk", "Brazilian Phonk"),
        r("drift phonk", "Phonk", "Drift Phonk"), r("memphis phonk|memphis rap|memphis", "Phonk", "Memphis Phonk"),
        r("house phonk", "Phonk", "House Phonk"), r("aggressive phonk|hard phonk", "Phonk", "Aggressive Phonk"), r("phonk", "Phonk", "Phonk"),
        r("drill", "Hip-Hop", "Drill"), r("trap", "Hip-Hop", "Trap"), r("old school hip hop|old school hip-hop|boom bap|golden age hip hop", "Hip-Hop", "Old School Hip-Hop"),
        r("underground hip hop|underground rap|cloud rap", "Hip-Hop", "Underground Hip-Hop"), r("hip hop|hip-hop|hiphop|rap", "Hip-Hop", "Rap"),
        r("dubstep|brostep", "Electronic", "Dubstep"), r("synthwave|retrowave|outrun", "Electronic", "Synthwave"), r("trance", "Electronic", "Trance"),
        r("techno", "Electronic", "Techno"), r("house", "Electronic", "House"), r("edm|electro|electronic|dance|drum and bass|dnb", "Electronic", "EDM"),
        r("lo-fi|lofi|chillhop", "Lo-Fi", "Lo-Fi"), r("ambient", "Ambient", "Ambient"), r("instrumental|soundtrack|score", "Instrumental", "Instrumental"),
        r("k-pop|kpop", "Pop", "K-Pop"), r("bollywood|filmi|hindi film|hindi pop|indian pop|indian|desi", "Bollywood", "Bollywood"),
        r("bhojpuri", "Bhojpuri", "Bhojpuri"), r("haryanvi", "Haryanvi", "Haryanvi"), r("punjabi|bhangra", "Punjabi", "Punjabi"),
        r("tamil|kollywood", "Tamil", "Tamil"), r("telugu|tollywood", "Telugu", "Telugu"),
        r("ghazal|qawwali|sufi", "Devotional", "Sufi / Ghazal"), r("devotional|bhajan|aarti|spiritual", "Devotional", "Devotional"),
        r("heavy metal|thrash metal|death metal|metalcore|metal", "Metal", "Metal"), r("punk|hard rock|alternative rock|indie rock|rock", "Rock", "Rock"),
        r("jazz", "Jazz", "Jazz"), r("blues", "Blues", "Blues"), r("r&b|rnb|r and b|rhythm and blues", "R&B", "R&B"), r("soul|funk", "Soul", "Soul"),
        r("classical|orchestra|opera", "Classical", "Classical"), r("reggaeton|latin|salsa|bachata|reggae", "Latin", "Latin"),
        r("country|folk", "Folk", "Folk"), r("pop", "Pop", "Pop")
    )
    private val MOODS = listOf(
        "sad|melancholy|melancholic|heartbreak" to "Sad", "romantic|romance|love" to "Romantic", "happy|feel good|feel-good|uplifting" to "Happy",
        "energetic|upbeat|energy" to "Energetic", "aggressive|angry|hard|intense" to "Aggressive", "calm|chill|relax|mellow|soothing" to "Calm",
        "emotional" to "Emotional", "motivational|inspirational|motivation" to "Motivational", "dark|gloomy|eerie" to "Dark",
        "workout|gym" to "Workout", "driving|drive" to "Driving", "gaming|gamer" to "Gaming", "study|focus|concentration" to "Studying",
        "sleep|sleeping" to "Sleeping", "party|club" to "Party"
    ).map { Regex("\\b(?:${it.first})\\b") to it.second }

    private fun classify(tags: List<String>): Pair<String, String>? {
        for (t in tags) {
            val low = t.lowercase(Locale.ROOT)
            for (rule in RULES) if (rule.re.containsMatchIn(low)) return rule.genre to rule.sub
        }
        return null
    }

    private fun languageOf(tags: List<String>, country: String, text: String): String {
        val joined = tags.joinToString(" ").lowercase(Locale.ROOT)
        val byTag = listOf("hindi" to "Hindi", "punjabi" to "Punjabi", "tamil" to "Tamil", "telugu" to "Telugu", "bhojpuri" to "Bhojpuri", "haryanvi" to "Haryanvi",
            "portuguese" to "Portuguese", "brazil" to "Portuguese", "spanish" to "Spanish", "korean" to "Korean", "japanese" to "Japanese", "english" to "English")
        byTag.firstOrNull { joined.contains(it.first) }?.let { return it.second }
        for (ch in text) {
            when (Character.UnicodeScript.of(ch.code)) {
                Character.UnicodeScript.DEVANAGARI -> return "Hindi"
                Character.UnicodeScript.GURMUKHI -> return "Punjabi"
                Character.UnicodeScript.TAMIL -> return "Tamil"
                Character.UnicodeScript.TELUGU -> return "Telugu"
                Character.UnicodeScript.HANGUL -> return "Korean"
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> return "Japanese"
                Character.UnicodeScript.ARABIC -> return "Arabic"
                else -> {}
            }
        }
        return when (country.uppercase(Locale.ROOT)) {
            "IN" -> "Hindi"; "BR", "PT" -> "Portuguese"; "US", "GB", "CA", "AU", "IE" -> "English"; "KR" -> "Korean"; "JP" -> "Japanese"
            "ES", "MX", "CO", "AR", "CL" -> "Spanish"; else -> ""
        }
    }

    private val mbMutex = Mutex()
    private var lastMbAt = 0L

    /** Genre, sub-genre, language, era (release year) and mood of a song. Cached; never blocks the caller for long. */
    suspend fun resolve(c: Context, artist: String, title: String): MusicMeta = withContext(Dispatchers.IO) {
        val akey = MusicText.artistKey(artist)
        val skey = MusicText.songKey(artist, title)
        MusicCache.getMeta(c, skey)?.let { return@withContext it }
        var year = 0
        var country = ""
        val tags = ArrayList<String>()
        // 1) iTunes Search: primary genre, release date, store country of the song
        try {
            val q = MusicText.enc("$artist ${MusicText.baseTitle(title)}")
            MusicHttp.get(c, "https://itunes.apple.com/search?term=$q&media=music&entity=song&limit=5", 7 * 24 * 3600_000L)?.let { body ->
                val arr = JSONObject(body).optJSONArray("results")
                if (arr != null) for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val a = MusicText.artistKey(o.optString("artistName"))
                    if (a.isNotBlank() && akey.isNotBlank() && (a.contains(akey) || akey.contains(a))) {
                        o.optString("primaryGenreName").takeIf { it.isNotBlank() }?.let { tags.add(it) }
                        year = o.optString("releaseDate").take(4).toIntOrNull() ?: 0
                        country = o.optString("country")
                        break
                    }
                }
            }
        } catch (_: Throwable) {}
        // 2) MusicBrainz artist tags (community genre tags, most voted first); max 1 request per second as the service asks
        var mbCountry = ""
        try {
            val cached = MusicCache.getArtistTags(c, akey)
            if (cached != null) {
                tags.addAll(cached.first); mbCountry = cached.second
            } else if (akey.isNotBlank()) {
                val body = mbMutex.withLock {
                    val wait = 1100L - (System.currentTimeMillis() - lastMbAt)
                    if (wait > 0) delay(wait)
                    lastMbAt = System.currentTimeMillis()
                    val q = MusicText.enc("\"" + artist + "\"")
                    MusicHttp.getRaw("https://musicbrainz.org/ws/2/artist/?query=artist:" + q + "&limit=1&fmt=json")
                }
                val a0 = body?.let { JSONObject(it).optJSONArray("artists")?.optJSONObject(0) }
                val list = ArrayList<String>()
                a0?.optJSONArray("tags")?.let { ta ->
                    val rows = (0 until ta.length()).mapNotNull { ta.optJSONObject(it) }.sortedByDescending { it.optInt("count") }
                    rows.take(8).forEach { list.add(it.optString("name")) }
                }
                mbCountry = a0?.optString("country").orEmpty()
                if (body != null) MusicCache.putArtistTags(c, akey, list, mbCountry)
                tags.addAll(list)
            }
        } catch (_: Throwable) {}

        var conf = 1f
        var source = "iTunes+MusicBrainz"
        var g = classify(tags)
        if (g == null) {
            // last resort, LOW confidence: artist / title words (a song title alone is never trusted as much as real metadata)
            g = classify(listOf(artist, title))
            conf = if (g != null) 0.35f else 0f
            source = if (g != null) "title-hint" else "none"
        } else if (tags.isEmpty()) {
            conf = 0.5f
        }
        val moodTag = MOODS.firstOrNull { (re, _) -> tags.any { re.containsMatchIn(it.lowercase(Locale.ROOT)) } }?.second.orEmpty()
        val meta = MusicMeta(
            genre = g?.first.orEmpty(), subgenre = g?.second.orEmpty(),
            language = languageOf(tags, mbCountry.ifBlank { country }, title + artist),
            year = year, mood = moodTag, confidence = conf, source = source
        )
        MusicCache.putMeta(c, skey, meta)
        meta
    }
}

// ------------------------------------------------------------------------------------------------ storage + network

internal class JsonStore(private val name: String, private val cap: Int) {
    private var map: LinkedHashMap<String, JSONObject>? = null
    private var saveQueued = false
    private val saver = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "viaura-music-store").apply { isDaemon = true } }

    @Synchronized
    private fun load(c: Context): LinkedHashMap<String, JSONObject> {
        map?.let { return it }
        val m = LinkedHashMap<String, JSONObject>()
        try {
            val f = java.io.File(c.applicationContext.filesDir, "music_$name.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                val keys = o.keys()
                while (keys.hasNext()) { val k = keys.next(); o.optJSONObject(k)?.let { m[k] = it } }
            }
        } catch (_: Throwable) {}
        map = m
        return m
    }

    @Synchronized fun get(c: Context, k: String): JSONObject? = load(c)[k]

    @Synchronized fun put(c: Context, k: String, v: JSONObject) {
        val m = load(c)
        m.remove(k)
        m[k] = v
        while (m.size > cap) m.remove(m.keys.first())
        queueSave(c)
    }

    @Synchronized fun remove(c: Context, k: String) { load(c).remove(k); queueSave(c) }

    /** A copy of all entries (safe to iterate while other threads write). */
    @Synchronized fun entries(c: Context): List<Pair<String, JSONObject>> = load(c).entries.map { it.key to it.value }

    @Synchronized private fun queueSave(c: Context) {
        if (saveQueued) return
        saveQueued = true
        val app = c.applicationContext
        saver.schedule(Runnable {
            try {
                val snapshot: String = synchronized(this) {
                    saveQueued = false
                    val o = JSONObject()
                    map?.forEach { (k, v) -> o.put(k, v) }
                    o.toString()
                }
                java.io.File(app.filesDir, "music_$name.json").writeText(snapshot)
            } catch (_: Throwable) {}
        }, 4, TimeUnit.SECONDS)
    }
}

internal object MusicHttp {
    private val client = OkHttpClient.Builder()
        .dispatcher(okhttp3.Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 16
        })
        .connectionPool(okhttp3.ConnectionPool(24, 5, TimeUnit.MINUTES))
        .dns(com.example.util.network.ViauraDns)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun getRaw(url: String): String? = try {
        val req = Request.Builder().url(url).header("User-Agent", "Viaura/1.0 (Android music player; free metadata lookups)").header("Accept", "application/json").build()
        client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    } catch (_: Throwable) {
        null
    }

    /** Cached GET: a fresh copy is used for [ttlMs]; when the network fails (offline, rate limit) the old copy is used. */
    fun get(c: Context, url: String, ttlMs: Long): String? {
        val dir = java.io.File(c.applicationContext.cacheDir, "music_http").apply { mkdirs() }
        val f = java.io.File(dir, Integer.toHexString(url.hashCode()) + "_" + url.length + ".json")
        val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < ttlMs
        if (fresh) try { return f.readText() } catch (_: Throwable) {}
        val body = getRaw(url)
        if (body != null) {
            try {
                f.writeText(body)
                val files = dir.listFiles()
                if (files != null && files.size > 260) files.sortedBy { it.lastModified() }.take(files.size - 200).forEach { it.delete() }
            } catch (_: Throwable) {}
            return body
        }
        return try { if (f.exists()) f.readText() else null } catch (_: Throwable) { null }
    }
}

internal object MusicCache {
    private val metaStore = JsonStore("meta", 2500)
    private val artistStore = JsonStore("artist_tags", 1500)
    private val resolvedStore = JsonStore("resolved", 3500)
    private val feedStore = JsonStore("feed", 8)

    fun getMeta(c: Context, key: String): MusicMeta? = metaStore.get(c, key)?.let {
        MusicMeta(it.optString("g"), it.optString("s"), it.optString("l"), it.optInt("y"), it.optString("m"), it.optDouble("c", 0.0).toFloat(), it.optString("src"))
    }
    fun putMeta(c: Context, key: String, m: MusicMeta) = metaStore.put(c, key, JSONObject().put("g", m.genre).put("s", m.subgenre).put("l", m.language).put("y", m.year).put("m", m.mood).put("c", m.confidence.toDouble()).put("src", m.source))

    fun getArtistTags(c: Context, key: String): Pair<List<String>, String>? = artistStore.get(c, key)?.let { o ->
        val a = o.optJSONArray("tags")
        (if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }) to o.optString("country")
    }
    fun putArtistTags(c: Context, key: String, tags: List<String>, country: String) =
        artistStore.put(c, key, JSONObject().put("tags", JSONArray(tags)).put("country", country))

    fun trackToJson(t: OnlineTrackResult): JSONObject = JSONObject().put("u", t.videoUrl).put("t", t.title).put("a", t.artist)
        .put("d", t.durationSec).put("th", t.thumbnailUrl ?: "").put("v", t.viewCount)
    fun trackFromJson(o: JSONObject): OnlineTrackResult = OnlineTrackResult(
        videoUrl = o.optString("u"), title = o.optString("t"), artist = o.optString("a"), durationSec = o.optLong("d"),
        thumbnailUrl = o.optString("th").ifBlank { null }, viewCount = o.optLong("v")
    )

    fun getResolved(c: Context, key: String): OnlineTrackResult? = resolvedStore.get(c, key)?.let { trackFromJson(it) }?.takeIf { it.videoUrl.isNotBlank() }
    fun putResolved(c: Context, key: String, t: OnlineTrackResult) = resolvedStore.put(c, key, trackToJson(t))

    fun saveFeed(c: Context, sections: List<MusicFeedSection>) {
        val arr = JSONArray()
        sections.forEach { s ->
            arr.put(
                JSONObject().put("id", s.id).put("title", s.title)
                    .put("tracks", JSONArray().also { ja -> s.tracks.forEach { ja.put(trackToJson(it)) } })
                    .put("artists", JSONArray().also { ja -> s.artists.forEach { ja.put(JSONObject().put("n", it.name).put("p", it.pictureUrl ?: "").put("f", it.fans)) } })
            )
        }
        feedStore.put(c, "feed", JSONObject().put("ts", System.currentTimeMillis()).put("sections", arr))
    }
    fun loadFeed(c: Context): Pair<Long, List<MusicFeedSection>>? {
        val o = feedStore.get(c, "feed") ?: return null
        val arr = o.optJSONArray("sections") ?: return null
        val list = (0 until arr.length()).mapNotNull { i ->
            val s = arr.optJSONObject(i) ?: return@mapNotNull null
            val ts = s.optJSONArray("tracks")
            val tracks = if (ts == null) emptyList() else (0 until ts.length()).mapNotNull { j -> ts.optJSONObject(j)?.let { trackFromJson(it) } }
            val ars = s.optJSONArray("artists")
            val artists = if (ars == null) emptyList() else (0 until ars.length()).mapNotNull { j ->
                ars.optJSONObject(j)?.let { MusicArtist(it.optString("n"), it.optString("p").ifBlank { null }, it.optLong("f")) }
            }
            MusicFeedSection(s.optString("id"), s.optString("title"), tracks, artists)
        }
        return o.optLong("ts") to list
    }
}

// ------------------------------------------------------------------------------------------------ listening behaviour

/** What the listener really plays, and how: listening time, finished / skipped, replays, favourites, playlist adds. */
object MusicTaste {
    private const val HALF_LIFE_MS = 30L * 24 * 3600 * 1000
    private val store = JsonStore("taste", 3000)
    /** Counts every real change of the taste (a song played, listened, favourited ...): the UI refreshes its feed from it. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    private fun decayed(v: Double, t: Long): Double = v * Math.pow(0.5, (System.currentTimeMillis() - t).toDouble() / HALF_LIFE_MS)

    private fun bump(c: Context, key: String, delta: Double) {
        if (key.endsWith(":") || delta == 0.0) return
        val old = store.get(c, key)
        val cur = if (old == null) 0.0 else decayed(old.optDouble("v"), old.optLong("t"))
        store.put(c, key, JSONObject().put("v", (cur + delta).coerceAtLeast(0.0)).put("t", System.currentTimeMillis()))
    }

    fun score(c: Context, key: String): Double = store.get(c, key)?.let { decayed(it.optDouble("v"), it.optLong("t")) } ?: 0.0

    /** Highest scores of one group ("g:" genre, "s:" sub-genre, "a:" artist, "l:" language, "e:" era, "m:" mood). */
    fun top(c: Context, prefix: String, n: Int): List<Pair<String, Double>> =
        store.entries(c).filter { it.first.startsWith(prefix) }
            .map { it.first.removePrefix(prefix) to decayed(it.second.optDouble("v"), it.second.optLong("t")) }
            .filter { it.second > 0.15 }.sortedByDescending { it.second }.take(n)

    fun track(c: Context, url: String): JSONObject? = store.get(c, "t:$url")

    fun hasData(c: Context): Boolean = store.entries(c).any { it.first.startsWith("t:") }

    /** A song counts as the listener's taste only when he chose it, or really listened (30 s+ / finished). Auto-played queue songs he skipped do not. */
    internal fun qualified(e: JSONObject): Boolean = e.optBoolean("picked") || e.optLong("ms") >= 30_000L || e.optInt("comp") > 0 || e.optInt("fav") > 0

    /** The player started a song (any reason). Only noted; it becomes taste once it is qualified (see [qualified]). */
    fun onPlayStart(c: Context, t: OnlineTrackResult) {
        val old = track(c, t.videoUrl)
        val now = System.currentTimeMillis()
        val e = old ?: JSONObject()
        // played again within 6 hours of the last time = a replay
        val replay = old != null && now - old.optLong("last") < 6 * 3600_000L
        e.put("title", t.title).put("artist", t.artist).put("thumb", t.thumbnailUrl ?: "").put("dur", t.durationSec)
            .put("plays", e.optInt("plays") + 1).put("replays", e.optInt("replays") + if (replay) 1 else 0).put("last", now)
        store.put(c, "t:${t.videoUrl}", e)
        if (replay && qualified(e)) bump(c, "a:" + MusicText.artistKey(t.artist), 0.6)
    }

    /** The listener TAPPED this song himself (search result, speed dial, a row): a clear seed at once. */
    fun onUserPicked(c: Context, t: OnlineTrackResult) {
        val e = track(c, t.videoUrl) ?: JSONObject().put("title", t.title).put("artist", t.artist).put("thumb", t.thumbnailUrl ?: "").put("dur", t.durationSec).put("last", System.currentTimeMillis())
        if (e.optBoolean("picked")) return
        e.put("picked", true)
        store.put(c, "t:${t.videoUrl}", e)
        applyTaste(c, e, 1.2)
        changes.value = changes.value + 1
    }

    /** Adds a qualified song's artist / genre / sub-genre / language / era / mood to the taste ([weight] 1.0 = one normal listen). */
    private fun applyTaste(c: Context, e: JSONObject, weight: Double) {
        bump(c, "a:" + MusicText.artistKey(e.optString("artist")), weight)
        if (e.has("g")) {
            val conf = if (e.optString("metaSrc") == "title-hint") 0.35 else 1.0
            bump(c, "g:" + e.optString("g"), weight * conf)
            bump(c, "s:" + e.optString("s"), weight * conf)
            bump(c, "l:" + e.optString("l"), 0.6 * weight * conf)
            bump(c, "e:" + e.optString("e"), 0.6 * weight * conf)
            bump(c, "m:" + e.optString("m"), 0.4 * weight * conf)
        }
    }

    fun applyMeta(c: Context, url: String, meta: MusicMeta) {
        val e = track(c, url) ?: return
        val firstTime = !e.has("g")
        e.put("g", meta.genre).put("s", meta.subgenre).put("l", meta.language).put("e", meta.era).put("m", meta.mood).put("metaSrc", meta.source)
        store.put(c, "t:$url", e)
        // the genre part of the taste is added now only if the song already qualified (its artist was added when it qualified)
        if (firstTime && qualified(e)) {
            val conf = if (meta.source == "title-hint") 0.35 else 1.0
            bump(c, "g:" + meta.genre, conf); bump(c, "s:" + meta.subgenre, conf)
            bump(c, "l:" + meta.language, 0.6 * conf); bump(c, "e:" + meta.era, 0.6 * conf); bump(c, "m:" + meta.mood, 0.4 * conf)
            changes.value = changes.value + 1
        }
    }

    /**
     * One-time clean start: the taste scores are rebuilt from the songs that really qualified, so songs that only auto-played (and were
     * skipped) in older versions no longer pull the recommendations to other categories.
     */
    fun rebuildIfNeeded(c: Context) {
        if (store.get(c, "meta:rebuilt3") != null) return
        val now = System.currentTimeMillis()
        store.entries(c).filter { it.first.length > 2 && it.first[1] == ':' && it.first[0] in "gsalem" }.forEach { store.remove(c, it.first) }
        val sums = HashMap<String, Double>()
        for ((k, e) in store.entries(c)) {
            if (!k.startsWith("t:") || !qualified(e)) continue
            val ageDays = (now - e.optLong("last")) / 86_400_000.0
            val base = (1.0 + (e.optInt("plays") - 1).coerceIn(0, 4) * 0.4 + e.optInt("comp") * 0.8 + e.optInt("fav") * 1.5 + (if (e.optBoolean("picked")) 0.5 else 0.0)) * Math.pow(0.5, ageDays / 30.0)
            val conf = if (e.optString("metaSrc") == "title-hint") 0.35 else 1.0
            fun add(key: String, w: Double) { if (!key.endsWith(":")) sums[key] = (sums[key] ?: 0.0) + w }
            add("a:" + MusicText.artistKey(e.optString("artist")), base)
            if (e.has("g")) {
                add("g:" + e.optString("g"), base * conf); add("s:" + e.optString("s"), base * conf)
                add("l:" + e.optString("l"), 0.6 * base * conf); add("e:" + e.optString("e"), 0.6 * base * conf); add("m:" + e.optString("m"), 0.4 * base * conf)
            }
        }
        sums.forEach { (k, v) -> store.put(c, k, JSONObject().put("v", v).put("t", now)) }
        store.put(c, "meta:rebuilt3", JSONObject().put("t", now))
    }

    /** A song that was heard for [listenedMs] of [durationMs]: finished = strong interest, a long listen = interest, a quick skip = weak negative. */
    fun onListened(c: Context, url: String, listenedMs: Long, durationMs: Long) {
        val e = track(c, url) ?: return
        if (durationMs <= 0L) return
        val frac = (listenedMs.toDouble() / durationMs).coerceIn(0.0, 1.0)
        val wasQualified = qualified(e)
        e.put("ms", e.optLong("ms") + listenedMs)
        if (!wasQualified && qualified(e)) applyTaste(c, e, 1.0)
        val artistKey = "a:" + MusicText.artistKey(e.optString("artist"))
        when {
            frac >= 0.8 -> {
                e.put("comp", e.optInt("comp") + 1)
                listOf("g:" + e.optString("g"), "s:" + e.optString("s")).forEach { bump(c, it, 0.8) }
                listOf("l:" + e.optString("l"), "e:" + e.optString("e"), "m:" + e.optString("m")).forEach { bump(c, it, 0.5) }
                bump(c, artistKey, 0.9)
            }
            frac >= 0.3 -> {
                listOf("g:" + e.optString("g"), "s:" + e.optString("s")).forEach { bump(c, it, frac * 0.6) }
                bump(c, artistKey, frac * 0.6)
            }
            listenedMs < 25_000L -> {
                // a skip: noted for THIS song; its artist / sub-genre only lose a little after the same song was skipped twice.
                // The genre itself is never reduced by skips.
                e.put("skips", e.optInt("skips") + 1)
                if (e.optInt("skips") >= 2 && e.optInt("comp") == 0) {
                    bump(c, artistKey, -0.5)
                    bump(c, "s:" + e.optString("s"), -0.3)
                }
            }
        }
        store.put(c, "t:$url", e)
        if (qualified(e)) changes.value = changes.value + 1
    }

    /** "Not interested": the song is never recommended again and its artist is blocked for Audio ONLY. */
    fun markRejected(c: Context, url: String, artist: String = "") {
        val e = track(c, url) ?: JSONObject().put("artist", artist).put("last", System.currentTimeMillis())
        e.put("skips", maxOf(3, e.optInt("skips") + 1)).put("comp", 0)
        store.put(c, "t:$url", e)
        val a = e.optString("artist").ifBlank { artist }
        if (a.isNotBlank()) {
            bump(c, "a:" + MusicText.artistKey(a), -1.0)
            OnlineMediaLibrary.blockChannel(c, OnlineMediaLibrary.KIND_AUDIO, a)
        }
        changes.value = changes.value + 1
    }

    fun onFavorite(c: Context, url: String) = strong(c, url, 2.0)
    fun onPlaylistAdd(c: Context, url: String) = strong(c, url, 1.5)

    private fun strong(c: Context, url: String, w: Double) {
        val e = track(c, url) ?: return
        e.put("fav", e.optInt("fav") + 1)
        store.put(c, "t:$url", e)
        bump(c, "a:" + MusicText.artistKey(e.optString("artist")), w)
        bump(c, "g:" + e.optString("g"), w)
        bump(c, "s:" + e.optString("s"), w)
        changes.value = changes.value + 1
    }

    /** A song that was skipped again and again and never finished: it is never recommended. */
    fun isRejected(c: Context, url: String): Boolean = track(c, url)?.let { it.optInt("skips") >= 2 && it.optInt("comp") == 0 } ?: false

    data class Played(val url: String, val title: String, val artist: String, val thumb: String?, val durSec: Long, val last: Long, val plays: Int, val completes: Int)

    fun played(c: Context): List<Played> = store.entries(c).filter { it.first.startsWith("t:") }.map { (k, o) ->
        Played(k.removePrefix("t:"), o.optString("title"), o.optString("artist"), o.optString("thumb").ifBlank { null }, o.optLong("dur"), o.optLong("last"), o.optInt("plays"), o.optInt("comp"))
    }

    /** The songs the listener really listened to / picked, newest first (these are the seeds of every recommendation). */
    fun recent(c: Context, n: Int): List<Played> =
        store.entries(c).filter { it.first.startsWith("t:") && qualified(it.second) }.map { (k, o) ->
            Played(k.removePrefix("t:"), o.optString("title"), o.optString("artist"), o.optString("thumb").ifBlank { null }, o.optLong("dur"), o.optLong("last"), o.optInt("plays"), o.optInt("comp"))
        }.sortedByDescending { it.last }.take(n)

    /** Minimum plays to enter the speed dial (1 so picked/played tracks stay available in Your orbit). */
    const val SPEED_DIAL_MIN_PLAYS = 1
    /** Days before an inactive song ages out of the speed dial. */
    const val SPEED_DIAL_MAX_IDLE_DAYS = 30

    /**
     * The speed dial songs: replayed & recently chosen tracks (at least [SPEED_DIAL_MIN_PLAYS] listen), best first.
     */
    fun speedDialSongs(c: Context, limit: Int): List<Played> {
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000.0
        return store.entries(c).filter { it.first.startsWith("t:") && qualified(it.second) }
            .map { (k, o) ->
                Played(k.removePrefix("t:"), o.optString("title"), o.optString("artist"), o.optString("thumb").ifBlank { null }, o.optLong("dur"), o.optLong("last"), o.optInt("plays"), o.optInt("comp"))
            }
            .filter { it.title.isNotBlank() && it.plays >= SPEED_DIAL_MIN_PLAYS && (now - it.last) < SPEED_DIAL_MAX_IDLE_DAYS * dayMs }
            .sortedByDescending { (it.plays.coerceAtLeast(1) + it.completes) * Math.pow(0.5, (now - it.last) / dayMs / 5.0) }
            .take(limit)
    }

    /** Artists with at least [minSongs] DIFFERENT songs played (the "I keep replaying this creator" signal), strongest first. */
    fun repeatedArtists(c: Context, minSongs: Int): List<Pair<String, Int>> =
        store.entries(c).filter { it.first.startsWith("t:") && qualified(it.second) && it.second.optString("artist").isNotBlank() }
            .groupBy { it.second.optString("artist") }.map { it.key to it.value.size }
            .filter { it.second >= minSongs }.sortedByDescending { it.second }
}

