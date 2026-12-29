package com.example.ui.components


import com.example.util.OnlineMediaLibrary
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.util.OnlineChannelResult
import com.example.util.OnlineMusicService
import com.example.util.MusicRecoEngine
import com.example.util.MusicTaste
import com.example.util.MusicFeedSection
import com.example.util.MusicArtist
import com.example.util.OnlineTrackResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first

/**
 * Online Music home feed models, play stats tracker & recommendation feed builder extracted from [OnlineMusicPanel].
 * Feature: Online Music home & browsing (`OnlineMusicPanel`).
 * Entry point: `online/ui/OnlineMusicHomePanel.kt`.
 * Documented in: `brain/categories/online-music-and-video.md`.
 */
// =====================================================================================================================
// ONLINE MUSIC HOME (blank search box): speed dial, song mixes, 1:1 rows, artist rows and playlist cards, endless.
// Everything is built from what the listener plays (repeat count, history, taste) plus internet playlists / albums.
// =====================================================================================================================

/** One tile: a song (track), a ready made mix (tracks), a playlist / album (playlistUrl) or an artist (channel). */
internal data class OmHomeTile(
    val id: String,
    val title: String,
    val subtitle: String,
    val covers: List<String>,
    val track: OnlineTrackResult? = null,
    val tracks: List<OnlineTrackResult> = emptyList(),
    val playlistUrl: String? = null,
    val channel: OnlineChannelResult? = null,
    /** Music video: 16:9 cover. */
    val wide: Boolean = false,
    /** Artist: round cover. */
    val circular: Boolean = false
)

/** A card with a cover, a play button and the first songs (the "Energise" / artist card). */
internal data class OmHomeSongCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val cover: String?,
    val tracks: List<OnlineTrackResult>,
    val playlistUrl: String?,
    val channel: OnlineChannelResult?
)

internal sealed class OmHomeSection(val key: String) {
    class SpeedDial(val tiles: List<OmHomeTile>) : OmHomeSection("om_speed_dial")
    class SongMixes(val tracks: List<OnlineTrackResult>) : OmHomeSection("om_song_mixes")
    class Squares(
        key: String, val title: String, val items: List<OmHomeTile>,
        val strapline: String = "", val thumb: String? = null, val playAll: List<OnlineTrackResult> = emptyList()
    ) : OmHomeSection(key)
    /** YouTube Music "Quick picks" / "Listen again": song rows in pages of four, slide sideways. */
    class SongColumns(
        key: String, val title: String, val tracks: List<OnlineTrackResult>,
        val strapline: String = "", val thumb: String? = null
    ) : OmHomeSection(key)
    class ArtistRow(key: String, val channel: OnlineChannelResult, val items: List<OmHomeTile>) : OmHomeSection(key)
    class Community(key: String, val title: String, val items: List<OmHomeTile>) : OmHomeSection(key)
    class SongCards(key: String, val title: String, val cards: List<OmHomeSongCard>) : OmHomeSection(key)
    class Artists(key: String, val title: String, val artists: List<MusicArtist>) : OmHomeSection(key)
}

/** Survives leaving and coming back to the screen, like OnlineAudioFeedState. */
internal object OnlineMusicHomeState {
    /** Survives leaving and coming back to the screen; skeleton only triggers on cold process start. */
    var hasLoadedInProcess by mutableStateOf(false)
    val sections = androidx.compose.runtime.mutableStateListOf<OmHomeSection>()
    var loading by mutableStateOf(false)
    /** True only while the endless scroll appends more (the bottom spinner). */
    var loadingMore by mutableStateOf(false)
    /** Set when a song is played / a playlist is opened: the home is rebuilt around the new taste. */
    var stale by mutableStateOf(false)
    var batch = 0
    var lastBuild = 0L
    val usedKeys = mutableSetOf<String>()
    /** Otube tabs: home | albums | artists | playlists (the home sections are [sections]). */
    var tab by mutableStateOf("home")
    val albums = androidx.compose.runtime.mutableStateListOf<OmHomeSection>()
    val artists = androidx.compose.runtime.mutableStateListOf<OmHomeSection>()
    val playlists = androidx.compose.runtime.mutableStateListOf<OmHomeSection>()
    var tabLoading by mutableStateOf(false)
    val tabLoaded = mutableSetOf<String>()
    /** Mood / genre chips above the feed (the account's own chips when YouTube Music is connected). */
    val chips = androidx.compose.runtime.mutableStateListOf<OmChip>()
    var selectedChip by mutableStateOf<String?>(null)
    val chipSections = androidx.compose.runtime.mutableStateListOf<OmHomeSection>()
    var chipLoading by mutableStateOf(false)
}

internal data class OmChip(val label: String, val ytmParams: String? = null)

/** Repeat counts of played online songs and the playlists the listener opened (feeds the speed dial). */
internal object OnlineMusicHomeStats {
    private const val PREFS = "viaura_online_music_home"

    private fun prefs(c: android.content.Context) = c.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    private fun read(c: android.content.Context, key: String): org.json.JSONObject =
        try { org.json.JSONObject(prefs(c).getString(key, "{}") ?: "{}") } catch (_: Throwable) { org.json.JSONObject() }

    @Synchronized
    fun bump(c: android.content.Context, r: OnlineTrackResult) {
        try {
            val songs = read(c, "songs")
            val o = songs.optJSONObject(r.videoUrl) ?: org.json.JSONObject()
            o.put("title", r.title).put("artist", r.artist).put("thumb", r.thumbnailUrl ?: "")
                .put("dur", r.durationSec).put("count", o.optInt("count", 0) + 1).put("last", System.currentTimeMillis())
            songs.put(r.videoUrl, o)
            if (songs.length() > 300) {
                // keep the 250 most played / recent
                val keys = songs.keys().asSequence().toList()
                val keep = keys.sortedByDescending { k -> songs.getJSONObject(k).optInt("count") * 1_000_000_000_000L + songs.getJSONObject(k).optLong("last") }.take(250).toSet()
                keys.filter { it !in keep }.forEach { songs.remove(it) }
            }
            prefs(c).edit().putString("songs", songs.toString()).apply()
        } catch (_: Throwable) {}
        OnlineMusicHomeState.stale = true
    }

    /** The songs played last (newest first): what the listener is into right now. */
    fun recent(c: android.content.Context, limit: Int): List<OnlineTrackResult> =
        sorted(c, compareByDescending<Pair<String, org.json.JSONObject>> { it.second.optLong("last") }, limit)

    /** The 3 newest songs first (so a song just played is in the speed dial at once), then the most repeated ones. */
    fun topSongs(c: android.content.Context, limit: Int): List<OnlineTrackResult> {
        val newest = recent(c, 3)
        val rest = sorted(
            c,
            compareByDescending<Pair<String, org.json.JSONObject>> { it.second.optInt("count") }.thenByDescending { it.second.optLong("last") },
            limit + 3
        ).filter { r -> newest.none { it.videoUrl == r.videoUrl } }
        return (newest + rest).take(limit)
    }

    private fun sorted(c: android.content.Context, order: Comparator<Pair<String, org.json.JSONObject>>, limit: Int): List<OnlineTrackResult> {
        return try {
            val songs = read(c, "songs")
            songs.keys().asSequence().toList().map { k -> k to songs.getJSONObject(k) }
                .sortedWith(order)
                .take(limit)
                .map { (k, o) ->
                    OnlineTrackResult(
                        videoUrl = k, title = o.optString("title"), artist = o.optString("artist"),
                        durationSec = o.optLong("dur"), thumbnailUrl = o.optString("thumb").ifBlank { null }
                    )
                }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** Total online song plays tracked across search/home/repeat plays. */
    fun totalPlayCount(c: android.content.Context): Int = readSongCountTotal(c)

    private fun readSongCountTotal(c: android.content.Context): Int {
        return try {
            val songs = read(c, "songs")
            var total = 0
            songs.keys().forEach { k -> total += songs.optJSONObject(k)?.optInt("count", 0) ?: 0 }
            total
        } catch (_: Throwable) { 0 }
    }

    @Synchronized
    fun recordPlaylist(c: android.content.Context, d: com.example.util.OnlinePlaylistDetail) {
        try {
            val pls = read(c, "playlists")
            val covers = org.json.JSONArray()
            (d.previewThumbnails.ifEmpty { d.tracks.mapNotNull { it.thumbnailUrl } }).take(4).forEach { covers.put(it) }
            val o = org.json.JSONObject().put("title", d.title).put("author", d.author).put("count", d.trackCountText ?: "")
                .put("cover", d.coverUrl ?: "").put("covers", covers).put("last", System.currentTimeMillis())
            pls.put(d.playlistUrl, o)
            prefs(c).edit().putString("playlists", pls.toString()).apply()
        } catch (_: Throwable) {}
        OnlineMusicHomeState.stale = true
    }

    /** "Not interested": the song leaves the repeat counter (and so the speed dial) for good. */
    @Synchronized
    fun forget(c: android.content.Context, url: String) {
        try {
            val songs = read(c, "songs")
            if (songs.has(url)) {
                songs.remove(url)
                prefs(c).edit().putString("songs", songs.toString()).apply()
            }
        } catch (_: Throwable) {}
    }

    fun playlists(c: android.content.Context, limit: Int): List<OmHomeTile> {
        return try {
            val pls = read(c, "playlists")
            pls.keys().asSequence().toList().map { k -> k to pls.getJSONObject(k) }
                .sortedByDescending { it.second.optLong("last") }
                .take(limit)
                .map { (k, o) ->
                    val covers = o.optJSONArray("covers")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                        .ifEmpty { listOfNotNull(o.optString("cover").ifBlank { null }) }
                    OmHomeTile(id = "pl_$k", title = o.optString("title"), subtitle = o.optString("author"), covers = covers, playlistUrl = k)
                }
        } catch (_: Throwable) {
            emptyList()
        }
    }
}

internal object OmHomeBuilder {
    /** "Not interested" songs of the moment the home is built: they are in no row, no speed dial and no mix. */
    @Volatile private var hiddenNow: Set<String> = emptySet()
    private fun refreshHidden(c: android.content.Context) { hiddenNow = OnlineMediaLibrary.notInterestedSet(c, OnlineMediaLibrary.KIND_AUDIO) }

    private fun baseKey(t: OnlineTrackResult) = "t:" + MusicRecoEngine.songKeyOf(t.artist, t.title)

    private fun playlistTile(p: com.example.util.OnlineHomePlaylist, label: String) = OmHomeTile(
        id = "pl_${p.url}", title = p.name,
        subtitle = if (p.owner.isNotBlank()) "$label \u2022 ${p.owner}" else label,
        covers = listOfNotNull(p.thumbnailUrl), playlistUrl = p.url
    )

    private fun trackTile(t: OnlineTrackResult) = OmHomeTile(
        id = "tr_${t.videoUrl}", title = t.title, subtitle = t.artist, covers = listOfNotNull(t.thumbnailUrl), track = t
    )

    /** A card of the connected YouTube Music account as a tile of the same look as every other row. */
    private fun ytmTile(i: com.example.util.YtmItem): OmHomeTile? = when (i.kind) {
        "song" -> i.track?.let { trackTile(it).copy(wide = i.wide, covers = listOfNotNull(i.thumbnailUrl ?: it.thumbnailUrl), subtitle = i.subtitle.ifBlank { it.artist }) }
        "artist" -> i.channelId?.let { id ->
            OmHomeTile(
                id = "ytm_ar_$id", title = i.title, subtitle = i.subtitle.ifBlank { "Artist" }, covers = listOfNotNull(i.thumbnailUrl),
                channel = OnlineChannelResult("https://www.youtube.com/channel/$id", i.title, i.thumbnailUrl, null, null),
                circular = true
            )
        }
        else -> i.playlistId?.let { id ->
            OmHomeTile(
                id = "ytm_pl_$id", title = i.title, subtitle = i.subtitle.ifBlank { if (i.kind == "album") "Album" else "Playlist" },
                covers = listOfNotNull(i.thumbnailUrl), playlistUrl = "https://music.youtube.com/playlist?list=$id"
            )
        }
    }

    private fun ytmSections(prefix: String, shelves: List<com.example.util.YtmShelf>): List<OmHomeSection> =
        shelves.mapIndexedNotNull { n, s ->
            val key = "${prefix}_${n}_${s.title}"
            val songs = s.items.mapNotNull { it.track }
            when {
                // song rows in pages of four: "Quick picks", "Listen again" ...
                s.style == "columns" && songs.size >= 4 ->
                    OmHomeSection.SongColumns(key, s.title, songs, s.strapline, s.thumbnailUrl)
                else -> {
                    val tiles = s.items.mapNotNull { ytmTile(it) }
                    if (tiles.isEmpty()) null
                    else OmHomeSection.Squares(key, s.title, tiles, s.strapline, s.thumbnailUrl, if (songs.size >= 3 && songs.size == s.items.size) songs else emptyList())
                }
            }
        }

    // ---- "Listen again" / "Forgotten favorites": straight from what was played in the audio player ----

    private fun playedToTrack(p: MusicTaste.Played) = OnlineTrackResult(
        videoUrl = p.url, title = p.title, artist = p.artist, durationSec = p.durSec, thumbnailUrl = p.thumb
    )

    private fun listenAgain(c: android.content.Context): OmHomeSection? {
        val recent = MusicTaste.recent(c, 24).filter { it.url !in hiddenNow && it.title.isNotBlank() }.map(::playedToTrack)
        return if (recent.size >= 4) {
            OmHomeSection.Squares("om_listen_again", "Listen again", recent.map(::trackTile), "Your recent plays", playAll = recent)
        } else null
    }

    private fun forgottenFavorites(c: android.content.Context): OmHomeSection? {
        val limit = System.currentTimeMillis() - 14L * 86_400_000L
        val songs = MusicTaste.played(c)
            .filter { it.url !in hiddenNow && it.title.isNotBlank() && (it.plays >= 2 || it.completes >= 1) && it.last < limit }
            .sortedWith(compareByDescending<MusicTaste.Played> { it.plays + it.completes * 2 }.thenByDescending { it.last })
            .take(16).map(::playedToTrack)
        return if (songs.size >= 4) OmHomeSection.SongColumns("om_forgotten", "Forgotten favorites", songs, "You used to play these") else null
    }

    /** Chips above the feed when no account is connected: the listener's own categories first, then common moods. */
    fun chipsFor(c: android.content.Context): List<OmChip> {
        val mine = try { MusicRecoEngine.favoriteCategories(c) + MusicRecoEngine.adjacentCategories(c) } catch (_: Throwable) { emptyList() }
        val defaults = listOf("Relax", "Energize", "Workout", "Romance", "Party", "Sad", "Focus", "Commute", "Devotional", "Retro")
        return (mine + defaults).map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(14).map { OmChip(it) }
    }

    /** The feed of one chip: the account's own mood feed (connected) or songs and playlists of that category. */
    suspend fun chipFeed(c: android.content.Context, chip: OmChip): List<OmHomeSection> = kotlinx.coroutines.coroutineScope {
        refreshHidden(c)
        if (chip.ytmParams != null) {
            val shelves = try { com.example.util.YtmAccountClient.homeForChip(chip.ytmParams) } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { emptyList() }
            return@coroutineScope ytmSections("om_chip_${chip.label}", shelves)
        }
        val songsJob = async { try { MusicRecoEngine.categorySongs(c, chip.label, mutableSetOf(), 24) } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { emptyList() } }
        val plJob = async { try { OnlineMusicService.searchHomePlaylists("${chip.label} playlist", albums = false, limit = 10) } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { emptyList() } }
        val out = ArrayList<OmHomeSection>()
        val songs = songsJob.await().filter { it.videoUrl !in hiddenNow }
        if (songs.size >= 4) out.add(OmHomeSection.SongColumns("om_chip_songs_${chip.label}", "${chip.label} songs", songs, "Picked for you"))
        plJob.await().takeIf { it.isNotEmpty() }?.let { out.add(OmHomeSection.Squares("om_chip_pl_${chip.label}", "${chip.label} playlists", it.map { p -> playlistTile(p, "Playlist") })) }
        out
    }

    /** One song / playlist is shown once on the whole home: different uploads / versions of the same song count as the same song. */
    private fun uniqueTile(t: OmHomeTile, used: MutableSet<String>): Boolean =
        if (t.track != null) (t.track.videoUrl !in hiddenNow && used.add(baseKey(t.track))) else used.add("i:" + t.id)

    private fun dedupe(sections: List<OmHomeSection>, used: MutableSet<String>): List<OmHomeSection> {
        val out = ArrayList<OmHomeSection>()
        for (sec in sections) {
            if (!used.add("sec:${sec.key}")) continue
            when (sec) {
                is OmHomeSection.SpeedDial -> { sec.tiles.forEach { uniqueTile(it, used) }; out.add(OmHomeSection.SpeedDial(sec.tiles.filter { it.track == null || it.track.videoUrl !in hiddenNow })) }
                is OmHomeSection.SongMixes -> {
                    val l = sec.tracks.filter { it.videoUrl !in hiddenNow && used.add(baseKey(it)) }
                    if (l.size >= 4) out.add(OmHomeSection.SongMixes(l))
                }
                is OmHomeSection.Squares -> sec.items.filter { uniqueTile(it, used) }.takeIf { it.isNotEmpty() }?.let { out.add(OmHomeSection.Squares(sec.key, sec.title, it, sec.strapline, sec.thumb, sec.playAll)) }
                is OmHomeSection.SongColumns -> {
                    // the same song is shown once on the whole home (a Listen again row repeats the speed dial on purpose: it is skipped here)
                    val l = sec.tracks.filter { it.videoUrl !in hiddenNow && used.add(baseKey(it)) }
                    if (l.size >= 4) out.add(OmHomeSection.SongColumns(sec.key, sec.title, l, sec.strapline, sec.thumb))
                }
                is OmHomeSection.ArtistRow -> sec.items.filter { uniqueTile(it, used) }.takeIf { it.isNotEmpty() }?.let { out.add(OmHomeSection.ArtistRow(sec.key, sec.channel, it)) }
                is OmHomeSection.Community -> sec.items.filter { uniqueTile(it, used) }.takeIf { it.isNotEmpty() }?.let { out.add(OmHomeSection.Community(sec.key, sec.title, it)) }
                is OmHomeSection.Artists -> out.add(sec)
                is OmHomeSection.SongCards -> {
                    val cards = sec.cards.mapNotNull { c ->
                        val t = c.tracks.filter { it.videoUrl !in hiddenNow && used.add(baseKey(it)) }
                        if (t.isEmpty()) null else c.copy(tracks = t)
                    }
                    if (cards.isNotEmpty()) out.add(OmHomeSection.SongCards(sec.key, sec.title, cards))
                }
            }
        }
        return out
    }

    /** The speed dial ("Your orbit"): shown only once the user has played > 3-4 online songs cleanly. */
    private fun speedDial(c: android.content.Context): OmHomeSection.SpeedDial? {
        val playedEntries = com.example.util.MusicTaste.played(c)
        val totalPlays = maxOf(OnlineMusicHomeStats.totalPlayCount(c), playedEntries.sumOf { it.plays })
        if (totalPlays < 4) return null
        val songs = com.example.util.MusicTaste.speedDialSongs(c, 40)
            .map(::playedToTrack)
            .ifEmpty { OnlineMusicHomeStats.topSongs(c, 18) }
            .filter { it.videoUrl !in hiddenNow && it.title.isNotBlank() }
            .distinctBy { baseKey(it) }
            .take(27)
            .map { trackTile(it) }
        return if (songs.size < 3) null else OmHomeSection.SpeedDial(songs)
    }

    private fun songCardsSection(key: String, title: String, subtitle: String, tracks: List<OnlineTrackResult>): OmHomeSection? {
        val cards = tracks.chunked(3).filter { it.size == 3 }.take(4).map { ch ->
            OmHomeSongCard("gc_${key}_${ch.first().videoUrl}", ch.first().artist.ifBlank { title }, subtitle, ch.first().thumbnailUrl, ch, null, null)
        }
        return if (cards.isEmpty()) null else OmHomeSection.SongCards(key, title, cards)
    }

    private fun convert(feed: List<MusicFeedSection>): List<OmHomeSection> = feed.mapNotNull { s ->
        when {
            s.id == "recommended" -> if (s.tracks.size >= 4) OmHomeSection.SongColumns("om_quick_picks", "Quick picks", s.tracks, "Recommended for you") else null
            s.id == "recent" && s.tracks.size >= 4 ->
                OmHomeSection.SongColumns("om_${s.id}", s.title.removePrefix("Based on "), s.tracks, "Because you played")
            s.id == "similar" && s.tracks.size >= 4 ->
                OmHomeSection.Squares("om_${s.id}", s.title.removePrefix("More like "), s.tracks.map { trackTile(it) }, "More like", playAll = s.tracks)
            s.id == "trending" && s.tracks.isNotEmpty() ->
                OmHomeSection.Squares("om_${s.id}", s.title, s.tracks.map { trackTile(it) }, "Trending now", playAll = s.tracks)
            s.id == "popular" && s.tracks.size >= 4 ->
                OmHomeSection.SongColumns("om_${s.id}", s.title, s.tracks, "Top picks in your taste")
            s.id == "new" && s.tracks.isNotEmpty() ->
                OmHomeSection.Squares("om_${s.id}", s.title, s.tracks.map { trackTile(it) }, "Fresh drops", playAll = s.tracks)
            s.id == "discover" && s.tracks.isNotEmpty() ->
                songCardsSection("om_${s.id}", s.title, "Handpicked for you", s.tracks)
                    ?: OmHomeSection.Squares("om_${s.id}", s.title, s.tracks.map { trackTile(it) }, "Handpicked for you", playAll = s.tracks)
            s.id == "artists" -> if (s.artists.isEmpty()) null else OmHomeSection.Artists("om_${s.id}", s.title, s.artists)
            s.id.startsWith("genre_") || s.id.startsWith("more_rel_") ->
                songCardsSection("om_${s.id}", s.title, "Popular songs", s.tracks)
                    ?: if (s.tracks.isEmpty()) null else OmHomeSection.Squares("om_${s.id}", s.title, s.tracks.map { trackTile(it) }, playAll = s.tracks)
            else -> if (s.tracks.isEmpty()) null else OmHomeSection.Squares("om_${s.id}", s.title, s.tracks.map { trackTile(it) }, playAll = s.tracks)
        }
    }

    /** Instant home from what is saved on the phone (works offline). */
    fun cachedHome(c: android.content.Context, used: MutableSet<String>): List<OmHomeSection> {
        refreshHidden(c)
        val feed = MusicRecoEngine.cachedFeed(c)
        if (feed.isEmpty() && OnlineMusicHomeStats.topSongs(c, 1).isEmpty()) return emptyList()
        val fill = feed.firstOrNull { it.id == "trending" }?.tracks.orEmpty() + feed.firstOrNull { it.id == "popular" }?.tracks.orEmpty()
        if (com.example.util.YtmSession.isConnected()) return emptyList()
        if (OnlineMusicHomeState.chips.isEmpty()) OnlineMusicHomeState.chips.addAll(chipsFor(c))
        return dedupe(listOfNotNull(speedDial(c), forgottenFavorites(c)) + convert(feed), used)
    }

    suspend fun firstBatch(
        c: android.content.Context,
        used: MutableSet<String>,
        onProgress: (suspend (List<OmHomeSection>) -> Unit)? = null
    ): List<OmHomeSection> = kotlinx.coroutines.coroutineScope {
        refreshHidden(c)
        // Connected YouTube Music account: its own home (listen again, quick picks, mixes, recommendations) is the home
        val ytm = if (com.example.util.YtmSession.isConnected()) {
            try { com.example.util.YtmAccountClient.home() } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { com.example.util.YtmHome(emptyList(), emptyList()) }
        } else com.example.util.YtmHome(emptyList(), emptyList())
        if (ytm.shelves.isNotEmpty()) {
            // Account connected: preserve exact YouTube Music home sections & order (no local injection)
            OnlineMusicHomeState.chips.clear()
            OnlineMusicHomeState.chips.addAll(ytm.chips.map { OmChip(it.label, it.params) })
            val sections = dedupeKeepingOrder(ytmSections("om_ytm", ytm.shelves))
            if (sections.isNotEmpty()) {
                sections.forEach { used.add(it.key) }
                return@coroutineScope sections
            }
        }
        OnlineMusicHomeState.chips.clear()
        OnlineMusicHomeState.chips.addAll(chipsFor(c))
        val recPlaylistsJob = async {
            try {
                val seedCat = MusicRecoEngine.favoriteCategories(c).firstOrNull()
                    ?: MusicRecoEngine.topGenres(c).firstOrNull()
                    ?: "Top Hits"
                val firstJob = async { OnlineMusicService.searchHomePlaylists("$seedCat playlist", albums = false, limit = 8) }
                val secondJob = async { OnlineMusicService.searchHomePlaylists("Best songs mix playlist", albums = false, limit = 6) }
                (firstJob.await() + secondJob.await()).distinctBy { it.url }.take(12)
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (_: Throwable) {
                emptyList()
            }
        }
        val streamed = java.util.Collections.synchronizedList(ArrayList<MusicFeedSection>())
        val localTop = listOfNotNull(speedDial(c), listenAgain(c))
        if (OnlineMusicHomeState.hasLoadedInProcess && localTop.isNotEmpty() && onProgress != null) {
            onProgress(dedupe(localTop, mutableSetOf()))
        }
        val feed = MusicRecoEngine.feed(c, mutableSetOf()) { sec ->
            streamed.add(sec)
            if (onProgress != null && streamed.size <= 3) {
                val snap = synchronized(streamed) { streamed.toList() }
                val partial = convert(snap)
                val lead = partial.filter { it.key == "om_quick_picks" || it.key == "om_recent" || it.key == "om_similar" }
                val rest = partial.filterNot { it in lead }
                onProgress(dedupe(localTop + lead + listOfNotNull(forgottenFavorites(c)) + rest, mutableSetOf()))
            }
        }
        // Levyra-style order: speed dial, listen again (from the audio player), quick picks + "because you played" rows,
        // forgotten favourites, then the rest of the feed (trending, genres, new releases, similar artists ...)
        val converted = convert(feed)
        val lead = converted.filter { it.key == "om_quick_picks" || it.key == "om_recent" || it.key == "om_similar" }
        val rest = converted.filterNot { it in lead }
        val recPlaylists = recPlaylistsJob.await().take(8)
        val plSection = recPlaylists.takeIf { it.isNotEmpty() }?.let { list ->
            OmHomeSection.Squares(
                "om_home_recommended_playlists",
                "Recommended playlists",
                list.map { p -> playlistTile(p, "Playlist") },
                "Picked from your taste"
            )
        }
        val orbit = listOfNotNull(speedDial(c))
        val listen = listOfNotNull(listenAgain(c))
        val quickPicks = lead.filter { it.key == "om_quick_picks" }
        val basedRows = lead.filterNot { it.key == "om_quick_picks" }
        val out = dedupe(orbit + quickPicks + listen + basedRows + listOfNotNull(forgottenFavorites(c)) + rest + listOfNotNull(plSection), used)
        out.forEach { used.add(it.key) }
        out
    }

    /** A connected home keeps the exact order and items of the account; only hidden songs/channels go. */
    private fun dedupeKeepingOrder(sections: List<OmHomeSection>): List<OmHomeSection> = sections.mapNotNull { sec ->
        when (sec) {
            is OmHomeSection.SongColumns -> sec.tracks.filter { it.videoUrl !in hiddenNow }.takeIf { it.isNotEmpty() }
                ?.let { OmHomeSection.SongColumns(sec.key, sec.title, it, sec.strapline, sec.thumb) }
            is OmHomeSection.Squares -> sec.items.filter { it.track == null || it.track.videoUrl !in hiddenNow }.takeIf { it.isNotEmpty() }
                ?.let { OmHomeSection.Squares(sec.key, sec.title, it, sec.strapline, sec.thumb, sec.playAll) }
            else -> sec
        }
    }

    /**
     * YouTube Music-style endless feed: rotates across varied song-focused layouts (4-row Quick picks,
     * spotlight SongCards, 1:1 song rows) matched to the listener's categories, showing at most one
     * curated playlist shelf every 4th batch instead of endless playlists.
     */
    suspend fun moreBatch(c: android.content.Context, batch: Int, used: MutableSet<String>): List<OmHomeSection> {
        refreshHidden(c)
        val fav = MusicRecoEngine.favoriteCategories(c).ifEmpty { listOf("Bollywood", "Hindi", "Indian Pop") }
        val adj = MusicRecoEngine.adjacentCategories(c).ifEmpty { MusicRecoEngine.diverseCategories(c) }
        val div = MusicRecoEngine.diverseCategories(c).ifEmpty { listOf("Indie", "Jazz", "Rock") }
        for (attempt in 0 until 8) {
            val n = batch + attempt
            val stage = if (n < 4) 0 else if (n < 9) 1 else 2
            val cats = when (stage) { 0 -> fav; 1 -> adj; else -> div }
            val idx = when (stage) { 0 -> n; 1 -> n - 4; else -> n - 9 }
            val cat = cats[idx % cats.size]
            val sections = ArrayList<OmHomeSection>()
            val layoutSlot = n % 4
            if (layoutSlot == 3) {
                val pls = try { OnlineMusicService.searchHomePlaylists(cat, albums = false, limit = 8) } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { emptyList() }
                if (pls.isNotEmpty()) sections.add(OmHomeSection.Squares("om_more_pl_${cat}_${batch}_$n", "$cat playlists", pls.map { playlistTile(it, "Playlist") }, "Curated mixes"))
            } else {
                val songs = try { MusicRecoEngine.categorySongs(c, cat, mutableSetOf(), 18) } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { emptyList() }
                if (songs.size >= 4) {
                    when (layoutSlot) {
                        0 -> sections.add(OmHomeSection.SongColumns("om_more_col_${cat}_${batch}_$n", "$cat mix", songs, "Based on your listening"))
                        1 -> (songCardsSection("om_more_cards_${cat}_${batch}_$n", "$cat spotlight", "$cat pick", songs)
                            ?: OmHomeSection.Squares("om_more_sq_${cat}_${batch}_$n", "$cat picks", songs.map(::trackTile), "Picked for you", playAll = songs))
                            .let { sections.add(it) }
                        else -> sections.add(OmHomeSection.Squares("om_more_songs_${cat}_${batch}_$n", "$cat picks", songs.map(::trackTile), "Fresh for you", playAll = songs))
                    }
                }
            }
            val out = dedupe(sections, used)
            if (out.isNotEmpty()) {
                out.forEach { used.add(it.key) }
                return out
            }
        }
        val extra = try { MusicRecoEngine.moreSections(c, batch, mutableSetOf()) } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { emptyList() }
        return dedupe(convert(extra), used).also { l -> l.forEach { used.add(it.key) } }
    }

    // ---- tabs ----

    private suspend fun ytmLibrarySection(key: String, title: String, load: suspend () -> List<com.example.util.YtmItem>): List<OmHomeSection> {
        if (!com.example.util.YtmSession.isConnected()) return emptyList()
        val tiles = try { load().mapNotNull { ytmTile(it) } } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { emptyList() }
        return if (tiles.isEmpty()) emptyList() else listOf(OmHomeSection.Squares(key, title, tiles))
    }

    suspend fun artistsTab(c: android.content.Context): List<OmHomeSection> =
        ytmLibrarySection("om_ytm_lib_artists", "Your YouTube Music artists") { com.example.util.YtmAccountClient.libraryArtists() } +
        MusicRecoEngine.artistSections(c).mapIndexed { i, (title, list) -> OmHomeSection.Artists("om_artists_${i}_$title", title, list) }

    suspend fun albumsTab(c: android.content.Context): List<OmHomeSection> = kotlinx.coroutines.coroutineScope {
        val mineJob = async { ytmLibrarySection("om_ytm_lib_albums", "Your YouTube Music albums") { com.example.util.YtmAccountClient.libraryAlbums() } }
        val (repeated, genres) = MusicRecoEngine.albumSeeds(c)
        val used = mutableSetOf<String>()
        val artistJobs = repeated.map { a -> async { a to OnlineMusicService.searchHomePlaylists(a, albums = true, limit = 8) } }
        val genreJobs = genres.map { g -> async { g to OnlineMusicService.searchHomePlaylists("$g albums", albums = true, limit = 8) } }
        val popular = async { OnlineMusicService.searchHomePlaylists("top albums 2026", albums = true, limit = 8) }
        val out = ArrayList<OmHomeSection>()
        artistJobs.awaitAll().forEach { (a, l) ->
            l.filter { used.add(it.url) }.takeIf { it.isNotEmpty() }?.let { out.add(OmHomeSection.Squares("om_alb_a_$a", "$a albums", it.map { p -> playlistTile(p, if (p.songCount in 1..7) "EP" else "Album") })) }
        }
        genreJobs.awaitAll().forEach { (g, l) ->
            l.filter { used.add(it.url) }.takeIf { it.isNotEmpty() }?.let { out.add(OmHomeSection.Squares("om_alb_g_$g", "$g albums", it.map { p -> playlistTile(p, if (p.songCount in 1..7) "EP" else "Album") })) }
        }
        popular.await().filter { used.add(it.url) }.takeIf { it.isNotEmpty() }?.let { out.add(OmHomeSection.Squares("om_alb_pop", "Popular albums", it.map { p -> playlistTile(p, "Album") })) }
        mineJob.await() + out
    }

    suspend fun playlistsTab(c: android.content.Context): List<OmHomeSection> = kotlinx.coroutines.coroutineScope {
        val genres = MusicRecoEngine.topGenres(c).ifEmpty { listOf("Bollywood", "Hindi", "Indian Pop") }.take(3)
        val mine = OnlineMusicHomeStats.playlists(c, 12)
        val jobs = genres.map { g -> async { g to OnlineMusicService.searchHomePlaylists(g, albums = false, limit = 10) } }
        val popularJob = async { OnlineMusicService.searchHomePlaylists("top hits", albums = false, limit = 10) }
        val out = ArrayList<OmHomeSection>()
        out.addAll(ytmLibrarySection("om_ytm_lib_playlists", "Your YouTube Music playlists") { com.example.util.YtmAccountClient.libraryPlaylists() })
        if (mine.isNotEmpty()) out.add(OmHomeSection.Squares("om_pl_mine", "Your playlists", mine))
        val used = mutableSetOf<String>()
        jobs.awaitAll().forEach { (g, l) ->
            l.filter { used.add(it.url) }.takeIf { it.isNotEmpty() }?.let { out.add(OmHomeSection.Squares("om_pl_$g", "$g playlists", it.map { p -> playlistTile(p, "Playlist") })) }
        }
        popularJob.await().filter { used.add(it.url) }.takeIf { it.isNotEmpty() }?.let {
            out.add(OmHomeSection.Squares("om_pl_popular", "Popular playlists", it.map { p -> playlistTile(p, "Playlist") }))
        }
        out
    }
}

// ----------------------------------------------------------------------------------------------------------- UI

/** Covers stay in memory (48 MB) while the app runs: scrolling up and down never blanks a thumbnail that was loaded once. */
internal val omThumbCache = object : android.util.LruCache<String, android.graphics.Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount
}
