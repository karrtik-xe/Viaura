package com.example.network.shares

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class ShareProtocol(val id: String, val displayName: String, val defaultPort: Int) {
    SMB("smb", "SMB / LAN", 445),
    WEBDAV("webdav", "WebDAV", 443),
    FTP("ftp", "FTP", 21),
    SFTP("sftp", "SFTP", 22);

    companion object {
        fun fromId(id: String?): ShareProtocol =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SMB
    }
}

data class RemoteShareConfig(
    val id: String,
    val name: String,
    val protocol: ShareProtocol,
    val host: String,
    val port: Int = protocol.defaultPort,
    val shareName: String = "", // Required for SMB (or leave empty to list shares)
    val basePath: String = "/",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val useTls: Boolean = protocol == ShareProtocol.WEBDAV,
    val anonymous: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("protocol", protocol.id)
        put("host", host)
        put("port", port)
        put("shareName", shareName)
        put("basePath", basePath)
        put("username", username)
        put("password", password)
        put("domain", domain)
        put("useTls", useTls)
        put("anonymous", anonymous)
    }

    companion object {
        fun fromJson(o: JSONObject): RemoteShareConfig? {
            val id = o.optString("id")
            val host = o.optString("host")
            if (id.isBlank() || host.isBlank()) return null
            val proto = ShareProtocol.fromId(o.optString("protocol"))
            return RemoteShareConfig(
                id = id,
                name = o.optString("name").ifBlank { host },
                protocol = proto,
                host = host,
                port = o.optInt("port", proto.defaultPort),
                shareName = o.optString("shareName"),
                basePath = o.optString("basePath").ifBlank { "/" },
                username = o.optString("username"),
                password = o.optString("password"),
                domain = o.optString("domain"),
                useTls = o.optBoolean("useTls", proto == ShareProtocol.WEBDAV),
                anonymous = o.optBoolean("anonymous", false)
            )
        }
    }
}

data class RemoteFileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val modifiedMs: Long = 0L
) {
    private val ext: String get() = name.substringAfterLast('.', "").lowercase()
    val isVideo: Boolean
        get() = !isDirectory && ext in VIDEO_EXTS
    val isAudio: Boolean
        get() = !isDirectory && ext in AUDIO_EXTS
    val isSubtitle: Boolean
        get() = !isDirectory && ext in SUBTITLE_EXTS

    companion object {
        private val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "ts", "m2ts", "3gp", "mpg", "mpeg", "vob", "ogv")
        private val AUDIO_EXTS = setOf("mp3", "flac", "aac", "m4a", "wav", "ogg", "opus", "wma", "alac", "aiff")
        private val SUBTITLE_EXTS = setOf("srt", "ass", "ssa", "vtt", "sub", "idx", "lrc")
    }
}

data class DiscoveredLanHost(
    val name: String,
    val host: String,
    val port: Int,
    val protocol: ShareProtocol
)

object RemoteShareStore {
    private const val PREFS_NAME = "viaura_remote_shares_v1"
    private const val KEY_SHARES = "shares_json"

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun prefs(context: Context): SharedPreferences =
        cachedPrefs ?: synchronized(this) {
            cachedPrefs ?: context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also {
                cachedPrefs = it
            }
        }

    @Synchronized
    fun getAll(context: Context): List<RemoteShareConfig> {
        val p = prefs(context)
        val stored = p.getString(KEY_SHARES, "[]") ?: "[]"
        val raw = com.example.ai.ApiKeyCrypto.decryptSecret(stored)
        if (stored != "[]" && !com.example.ai.ApiKeyCrypto.isEncrypted(stored) && raw.isNotBlank()) {
            val migrated = com.example.ai.ApiKeyCrypto.encryptSecret(raw)
            if (com.example.ai.ApiKeyCrypto.isEncrypted(migrated)) {
                p.edit().putString(KEY_SHARES, migrated).apply()
            }
        }
        val out = ArrayList<RemoteShareConfig>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                RemoteShareConfig.fromJson(obj)?.let { out.add(it) }
            }
        }
        return out
    }

    fun getById(context: Context, id: String): RemoteShareConfig? =
        getAll(context).firstOrNull { it.id == id }

    @Synchronized
    fun save(context: Context, config: RemoteShareConfig) {
        val list = getAll(context).toMutableList()
        val idx = list.indexOfFirst { it.id == config.id }
        if (idx >= 0) list[idx] = config else list.add(0, config)
        write(context, list)
        _version.value++
    }

    @Synchronized
    fun delete(context: Context, id: String) {
        val list = getAll(context).filterNot { it.id == id }
        write(context, list)
        _version.value++
    }

    private fun write(context: Context, list: List<RemoteShareConfig>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_SHARES, com.example.ai.ApiKeyCrypto.encryptSecret(arr.toString())).apply()
    }
}
