package com.example.util.media

/** A saved repository source in Network > Media (Vega or CloudStream). */
data class SavedPluginRepo(
    val id: String,
    val input: String,
    val name: String,
    val author: String = "",
    val url: String = "",
    val baseUrl: String = "",
    val engine: String = MediaPluginInfo.ENGINE_VEGA,
    val pluginCount: Int = 0,
    val addedAt: Long = 0L
)

/** One provider plugin listed in a repository: a Vega manifest.json entry, or a CloudStream plugins.json entry. */
data class MediaPluginInfo(
    val value: String,
    val name: String,
    val version: String,
    val icon: String,
    val type: String,
    val installedAt: Long = 0L,
    /** [MediaPluginInfo.ENGINE_VEGA] (JavaScript provider) or [MediaPluginInfo.ENGINE_CLOUDSTREAM] (a CloudStream .cs3 extension). */
    val engine: String = ENGINE_VEGA,
    /** CloudStream only: where the .cs3 file is downloaded from. */
    val url: String = "",
    /** CloudStream only: the "sha256-..." the repository lists for the .cs3 file (empty = not checked). */
    val fileHash: String = "",
    /** Language code the repository lists ("en", "hi", "multi" ...), empty when unknown. */
    val language: String = "",
    /** One-line description of the provider, empty when the repository has none. */
    val description: String = "",
    /** Size of the downloadable file in bytes, 0 when unknown. */
    val size: Long = 0L,
    /** Authors listed by the CloudStream plugin or Vega repository owner. */
    val authors: List<String> = emptyList(),
    /** Source repository link (or code) this plugin came from. */
    val repoUrl: String = "",
    /** Display name of the repository this plugin came from. */
    val repoName: String = "",
    /** Vega custom folder path inside the repository (empty = dist/<value>). */
    val pluginPath: String = "",
    /** Base URL of the Vega repository where this plugin's JS files live. */
    val repoBase: String = "",
    val hasSettings: Boolean = false,
    val adult: Boolean = false
) {
    val isCloudStream: Boolean get() = engine == ENGINE_CLOUDSTREAM

    companion object {
        const val ENGINE_VEGA = "vega"
        const val ENGINE_CLOUDSTREAM = "cloudstream"
    }
}

/** A category row of a plugin (e.g. "New", "Netflix") or one of its genres. [filter] is passed back to the plugin. */
data class MediaCatalogEntry(val title: String, val filter: String)

/** One thumbnail card returned by a plugin's getPosts. */
data class MediaPost(val title: String, val link: String, val image: String, val tag: String?)

class PluginException(message: String) : Exception(message)

/** Intro/outro/recap skip window provided by a provider or episode (in seconds). */
data class SkipInterval(val title: String, val fromSec: Double, val toSec: Double)

/** One playable entry of a quality option: the movie itself, or one episode (a link the plugin's getStream understands). */
data class MediaDirectLink(
    val title: String,
    val link: String,
    val type: String?,
    val image: String?,
    val description: String?,
    /** What the provider knows about this episode besides its name, e.g. "45m · 12 Mar 2024 · ★ 8.2" (CloudStream providers). */
    val meta: String? = null,
    val skipIntervals: List<SkipInterval> = emptyList()
)

/**
 * One option of a title's "quality" list. [directLinks] are the movie / episodes themselves, or [episodesLink] has to be
 * opened with the plugin's getEpisodes first (series).
 */
data class MediaLink(
    val title: String,
    val quality: String?,
    val episodesLink: String?,
    val directLinks: List<MediaDirectLink>
)

/** Details of one title (movie / series), from the plugin's getMeta. */
data class MediaInfo(
    val title: String,
    val image: String,
    val poster: String,
    val logo: String,
    val synopsis: String,
    val type: String,
    val tags: List<String>,
    val rating: String,
    val webUrl: String,
    val linkList: List<MediaLink>,
    /** Running time in minutes, 0 when unknown. */
    val durationMin: Int = 0,
    /** "Ongoing" / "Completed" (series), empty when unknown. */
    val status: String = "",
    val contentRating: String = "",
    val actors: List<MediaActor> = emptyList(),
    /** "More like this" of the provider: opening one opens that title. */
    val recommendations: List<MediaPost> = emptyList(),
    val year: Int = 0,
    val creator: String = "",
    val imdbId: String = "",
    val tmdbId: String = "",
    val malId: String = "",
    val anilistId: String = "",
    val trailerUrl: String = "",
    val populateMeta: Boolean = false,
    val apiName: String = ""
)

/** One cast member of a title. */
data class MediaActor(val name: String, val image: String, val role: String)

/** One subtitle track a plugin's getStream offers next to a stream. */
data class MediaSubtitle(val title: String, val language: String, val uri: String)

/** One playable source returned by a plugin's getStream. */
data class MediaStream(
    val server: String,
    val link: String,
    val type: String,
    val quality: String?,
    val headers: Map<String, String>,
    val subtitles: List<MediaSubtitle> = emptyList(),
    /** The other playable servers returned for the same movie / episode. */
    val alternatives: List<MediaStream> = emptyList(),
    val skipIntervals: List<SkipInterval> = emptyList()
)

enum class PlaybackFailureCategory {
    NETWORK_BLOCK,
    HTTP_AUTH,
    CLOUDFLARE,
    EXPIRED,
    TIMEOUT,
    CODEC_FORMAT,
    NO_LINKS,
    UNKNOWN
}

data class ServerFailureDetail(
    val server: String,
    val quality: String?,
    val reason: String
)

data class PlaybackFailureInfo(
    val category: PlaybackFailureCategory,
    val title: String,
    val summary: String,
    val suggestion: String,
    val serverDetails: List<ServerFailureDetail> = emptyList()
)

class PluginDetailedException(val failure: PlaybackFailureInfo) : Exception(failure.summary)
