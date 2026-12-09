package com.example.mediaserver

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

enum class MediaServerType(val id: String, val displayName: String, val defaultPort: Int) {
    JELLYFIN("jellyfin", "Jellyfin", 8096),
    PLEX("plex", "Plex", 32400),
    EMBY("emby", "Emby", 8096);

    companion object {
        fun fromId(id: String?): MediaServerType =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: JELLYFIN
    }
}

data class MediaServerAccount(
    val id: String,
    val type: MediaServerType,
    val name: String,
    val serverUrl: String,
    val accessToken: String,
    val userId: String = "",
    val username: String = "",
    val serverId: String = "",
    val lastConnectedMs: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type.id)
        put("name", name)
        put("serverUrl", serverUrl)
        put("accessToken", accessToken)
        put("userId", userId)
        put("username", username)
        put("serverId", serverId)
        put("lastConnectedMs", lastConnectedMs)
    }

    companion object {
        fun fromJson(o: JSONObject): MediaServerAccount? {
            val id = o.optString("id")
            val url = o.optString("serverUrl")
            val token = o.optString("accessToken")
            if (id.isBlank() || url.isBlank() || token.isBlank()) return null
            return MediaServerAccount(
                id = id,
                type = MediaServerType.fromId(o.optString("type")),
                name = o.optString("name").ifBlank { url },
                serverUrl = url.trimEnd('/'),
                accessToken = token,
                userId = o.optString("userId"),
                username = o.optString("username"),
                serverId = o.optString("serverId"),
                lastConnectedMs = o.optLong("lastConnectedMs", 0L)
            )
        }
    }
}

data class MediaServerLibrary(
    val id: String,
    val name: String,
    val collectionType: String = "mixed",
    val itemCount: Int = 0,
    val imageUrl: String? = null
)

enum class MediaServerItemKind {
    MOVIE,
    SERIES,
    SEASON,
    EPISODE,
    VIDEO,
    AUDIO,
    OTHER
}

data class MediaServerItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val kind: MediaServerItemKind,
    val overview: String = "",
    val year: Int? = null,
    val rating: Float? = null,
    val durationMs: Long = 0L,
    val resumePositionMs: Long = 0L,
    val watched: Boolean = false,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val streamUrl: String? = null,
    val streamHeaders: Map<String, String> = emptyMap(),
    val resolutionBadge: String = "",
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val container: String? = null
) {
    val progressFraction: Float
        get() = when {
            watched -> 1f
            durationMs > 0L && resumePositionMs > 0L -> (resumePositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val isPlayable: Boolean
        get() = kind == MediaServerItemKind.MOVIE ||
            kind == MediaServerItemKind.EPISODE ||
            kind == MediaServerItemKind.VIDEO ||
            kind == MediaServerItemKind.AUDIO
}

data class MediaServerConnectResult(
    val success: Boolean,
    val account: MediaServerAccount? = null,
    val error: String? = null
)

data class QuickConnectChallenge(
    val secret: String,
    val code: String
)

data class PlexPinChallenge(
    val pinId: Long,
    val code: String,
    val authUrl: String
)

data class PlexDiscoveredServer(
    val name: String,
    val url: String,
    val accessToken: String,
    val owned: Boolean,
    val candidateUrls: List<String> = emptyList()
)

sealed class PlexPinPollResult {
    object Waiting : PlexPinPollResult()
    data class ExpiredOrInvalid(val message: String) : PlexPinPollResult()
    data class Authorized(
        val authToken: String,
        val servers: List<PlexDiscoveredServer>,
        val discoveryError: String? = null
    ) : PlexPinPollResult()
}

/**
 * Process-scoped holder for in-flight Quick Connect & Plex PIN auth challenges so leaving the app
 * for the browser (or recomposing/re-opening the sheet) never loses the generated PIN code or obtained token.
 * Also coordinates opening the server connect sheet from the top header brand icon.
 */
object MediaServerAuthSession {
    var plexPin by mutableStateOf<PlexPinChallenge?>(null)
    var plexAuthToken by mutableStateOf<String?>(null)
    var plexServers by mutableStateOf<List<PlexDiscoveredServer>>(emptyList())
    val quickConnectByUrl = mutableStateMapOf<String, QuickConnectChallenge>()
    var openConnectSheetFor by mutableStateOf<MediaServerType?>(null)
}
