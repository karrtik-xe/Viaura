package com.example.mediaserver

import android.content.Context
import android.net.Uri
import com.example.util.network.ViauraHttpClient
import com.example.util.StreamEntryMeta
import com.example.util.StreamEntryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

object MediaServerApiClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private fun httpClient(context: Context) = ViauraHttpClient.forContext(context)

    fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    private fun embyAuthHeader(deviceId: String, token: String? = null): String {
        val base = "MediaBrowser Client=\"Viaura\", Device=\"Android\", DeviceId=\"$deviceId\", Version=\"1.0\""
        return if (!token.isNullOrBlank()) "$base, Token=\"$token\"" else base
    }

    private fun plexHeaders(deviceId: String, token: String? = null): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["Accept"] = "application/json"
        map["X-Plex-Client-Identifier"] = deviceId
        map["X-Plex-Product"] = "Viaura"
        map["X-Plex-Version"] = "1.0"
        map["X-Plex-Platform"] = "Android"
        map["X-Plex-Device"] = android.os.Build.MODEL ?: "Android"
        if (!token.isNullOrBlank()) map["X-Plex-Token"] = token
        return map
    }

    suspend fun authenticateByPassword(
        context: Context,
        type: MediaServerType,
        rawUrl: String,
        username: String,
        password: String,
        customName: String = ""
    ): MediaServerConnectResult = withContext(Dispatchers.IO) {
        if (type == MediaServerType.PLEX) {
            return@withContext MediaServerConnectResult(
                false,
                error = "Use Plex PIN or Direct Token to connect to Plex."
            )
        }
        val baseUrl = normalizeServerUrl(rawUrl)
        if (baseUrl.isBlank()) return@withContext MediaServerConnectResult(false, error = "Enter a valid server URL")
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        try {
            val body = JSONObject().apply {
                put("Username", username.trim())
                put("Pw", password)
            }.toString().toRequestBody(jsonMediaType)

            val req = Request.Builder()
                .url("$baseUrl/Users/AuthenticateByName")
                .header("Authorization", embyAuthHeader(deviceId))
                .header("X-Emby-Authorization", embyAuthHeader(deviceId))
                .post(body)
                .build()

            httpClient(context).newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext MediaServerConnectResult(
                        false,
                        error = "Login failed (HTTP ${resp.code}): ${text.take(160)}"
                    )
                }
                val json = JSONObject(text)
                val token = json.optString("AccessToken")
                val userObj = json.optJSONObject("User")
                val userId = userObj?.optString("Id").orEmpty()
                val userName = userObj?.optString("Name").orEmpty().ifBlank { username }
                val serverId = json.optString("ServerId")
                if (token.isBlank() || userId.isBlank()) {
                    return@withContext MediaServerConnectResult(false, error = "Server returned empty access token")
                }
                val serverName = customName.trim().ifBlank {
                    fetchPublicServerName(context, baseUrl) ?: "${type.displayName} Server"
                }
                val account = MediaServerAccount(
                    id = "${type.id}_${serverId.ifBlank { baseUrl.hashCode().toString() }}_$userId",
                    type = type,
                    name = serverName,
                    serverUrl = baseUrl,
                    accessToken = token,
                    userId = userId,
                    username = userName,
                    serverId = serverId
                )
                MediaServerStore.saveAccount(context, account, makeActive = true)
                MediaServerConnectResult(true, account = account)
            }
        } catch (t: Throwable) {
            MediaServerConnectResult(false, error = t.message ?: "Connection failed")
        }
    }

    suspend fun authenticateWithToken(
        context: Context,
        type: MediaServerType,
        rawUrl: String,
        token: String,
        customName: String = ""
    ): MediaServerConnectResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawUrl)
        val cleanToken = token.trim()
        if (baseUrl.isBlank()) return@withContext MediaServerConnectResult(false, error = "Enter a valid server URL")
        if (cleanToken.isBlank()) return@withContext MediaServerConnectResult(false, error = "Enter a valid API key or token")
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        try {
            if (type == MediaServerType.PLEX) {
                val reqBuilder = Request.Builder().url("$baseUrl/identity")
                plexHeaders(deviceId, cleanToken).forEach { (k, v) -> reqBuilder.header(k, v) }
                httpClient(context).newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext MediaServerConnectResult(false, error = "Plex connection failed (HTTP ${resp.code})")
                    }
                    val text = resp.body?.string().orEmpty()
                    val machineId = runCatching {
                        JSONObject(text).optJSONObject("MediaContainer")?.optString("machineIdentifier")
                    }.getOrNull().orEmpty()
                    val serverName = customName.trim().ifBlank {
                        fetchPlexServerName(context, baseUrl, deviceId, cleanToken) ?: "Plex Server"
                    }
                    val account = MediaServerAccount(
                        id = "plex_${machineId.ifBlank { baseUrl.hashCode().toString() }}",
                        type = MediaServerType.PLEX,
                        name = serverName,
                        serverUrl = baseUrl,
                        accessToken = cleanToken,
                        serverId = machineId
                    )
                    MediaServerStore.saveAccount(context, account, makeActive = true)
                    return@withContext MediaServerConnectResult(true, account = account)
                }
            } else {
                val req = Request.Builder()
                    .url("$baseUrl/Users")
                    .header("X-Emby-Token", cleanToken)
                    .header("Authorization", embyAuthHeader(deviceId, cleanToken))
                    .get()
                    .build()
                httpClient(context).newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext MediaServerConnectResult(false, error = "Token rejected (HTTP ${resp.code})")
                    }
                    val arr = JSONArray(text)
                    val firstUser = if (arr.length() > 0) arr.optJSONObject(0) else null
                    val userId = firstUser?.optString("Id").orEmpty()
                    val userName = firstUser?.optString("Name").orEmpty().ifBlank { "API Key" }
                    if (userId.isBlank()) {
                        return@withContext MediaServerConnectResult(false, error = "No user found for this API key")
                    }
                    val serverName = customName.trim().ifBlank {
                        fetchPublicServerName(context, baseUrl) ?: "${type.displayName} Server"
                    }
                    val account = MediaServerAccount(
                        id = "${type.id}_${baseUrl.hashCode()}_$userId",
                        type = type,
                        name = serverName,
                        serverUrl = baseUrl,
                        accessToken = cleanToken,
                        userId = userId,
                        username = userName
                    )
                    MediaServerStore.saveAccount(context, account, makeActive = true)
                    return@withContext MediaServerConnectResult(true, account = account)
                }
            }
        } catch (t: Throwable) {
            MediaServerConnectResult(false, error = t.message ?: "Connection failed")
        }
    }

    private fun fetchPublicServerName(context: Context, baseUrl: String): String? = runCatching {
        val req = Request.Builder().url("$baseUrl/System/Info/Public").get().build()
        httpClient(context).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            JSONObject(resp.body?.string().orEmpty()).optString("ServerName").takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    private fun fetchPlexServerName(context: Context, baseUrl: String, deviceId: String, token: String): String? = runCatching {
        val rb = Request.Builder().url(baseUrl)
        plexHeaders(deviceId, token).forEach { (k, v) -> rb.header(k, v) }
        httpClient(context).newCall(rb.build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            JSONObject(resp.body?.string().orEmpty())
                .optJSONObject("MediaContainer")
                ?.optString("friendlyName")
                ?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    suspend fun initiateJellyfinQuickConnect(context: Context, rawUrl: String): Result<QuickConnectChallenge> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = normalizeServerUrl(rawUrl)
                require(baseUrl.isNotBlank()) { "Enter a valid Jellyfin URL" }
                val deviceId = MediaServerStore.getOrCreateDeviceId(context)
                val req = Request.Builder()
                    .url("$baseUrl/QuickConnect/Initiate")
                    .header("Authorization", embyAuthHeader(deviceId))
                    .post("".toRequestBody(jsonMediaType))
                    .build()
                httpClient(context).newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    check(resp.isSuccessful) { "Quick Connect unavailable (HTTP ${resp.code})" }
                    val json = JSONObject(text)
                    QuickConnectChallenge(
                        secret = json.getString("Secret"),
                        code = json.getString("Code")
                    )
                }
            }
        }

    suspend fun pollJellyfinQuickConnect(
        context: Context,
        rawUrl: String,
        secret: String,
        customName: String = ""
    ): MediaServerConnectResult? = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawUrl)
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        try {
            val checkReq = Request.Builder()
                .url("$baseUrl/QuickConnect/Connect?secret=${URLEncoder.encode(secret, "UTF-8")}")
                .header("Authorization", embyAuthHeader(deviceId))
                .get()
                .build()
            val authenticated = httpClient(context).newCall(checkReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                JSONObject(resp.body?.string().orEmpty()).optBoolean("Authenticated", false)
            }
            if (!authenticated) return@withContext null

            val authBody = JSONObject().put("Secret", secret).toString().toRequestBody(jsonMediaType)
            val authReq = Request.Builder()
                .url("$baseUrl/Users/AuthenticateWithQuickConnect")
                .header("Authorization", embyAuthHeader(deviceId))
                .post(authBody)
                .build()
            httpClient(context).newCall(authReq).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext MediaServerConnectResult(false, error = "Quick Connect failed (HTTP ${resp.code})")
                val json = JSONObject(text)
                val token = json.optString("AccessToken")
                val userObj = json.optJSONObject("User")
                val userId = userObj?.optString("Id").orEmpty()
                val userName = userObj?.optString("Name").orEmpty()
                val serverId = json.optString("ServerId")
                val serverName = customName.trim().ifBlank { fetchPublicServerName(context, baseUrl) ?: "Jellyfin" }
                val account = MediaServerAccount(
                    id = "jellyfin_${serverId.ifBlank { baseUrl.hashCode().toString() }}_$userId",
                    type = MediaServerType.JELLYFIN,
                    name = serverName,
                    serverUrl = baseUrl,
                    accessToken = token,
                    userId = userId,
                    username = userName,
                    serverId = serverId
                )
                MediaServerStore.saveAccount(context, account, makeActive = true)
                MediaServerConnectResult(true, account = account)
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun requestPlexPin(context: Context): Result<PlexPinChallenge> = withContext(Dispatchers.IO) {
        runCatching {
            val deviceId = MediaServerStore.getOrCreateDeviceId(context)
            // Request standard 4-character link PIN (without strong=true) so users can enter it directly at plex.tv/link
            val rb = Request.Builder()
                .url("https://plex.tv/api/v2/pins")
                .post("".toRequestBody(null))
            plexHeaders(deviceId).forEach { (k, v) -> rb.header(k, v) }
            httpClient(context).newCall(rb.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Plex PIN request failed (HTTP ${resp.code})" }
                val json = JSONObject(text)
                val id = json.getLong("id")
                val code = json.getString("code").trim()
                val authUrl = "https://plex.tv/link"
                PlexPinChallenge(pinId = id, code = code, authUrl = authUrl)
            }
        }
    }

    suspend fun pollPlexPinAndDiscoverServers(
        context: Context,
        pinId: Long,
        code: String = ""
    ): PlexPinPollResult =
        withContext(Dispatchers.IO) {
            val deviceId = MediaServerStore.getOrCreateDeviceId(context)
            try {
                val url = if (code.isNotBlank()) {
                    "https://plex.tv/api/v2/pins/$pinId?code=${URLEncoder.encode(code.trim(), "UTF-8")}"
                } else {
                    "https://plex.tv/api/v2/pins/$pinId"
                }
                val rb = Request.Builder().url(url).get()
                plexHeaders(deviceId).forEach { (k, v) -> rb.header(k, v) }
                val authToken = httpClient(context).newCall(rb.build()).execute().use { resp ->
                    if (resp.code == 404 || resp.code == 410) {
                        return@withContext PlexPinPollResult.ExpiredOrInvalid("Plex link code expired. Please tap Get Plex Link Code again.")
                    }
                    if (!resp.isSuccessful) return@withContext PlexPinPollResult.Waiting
                    val jo = JSONObject(resp.body?.string().orEmpty())
                    if (jo.isNull("authToken")) null
                    else jo.optString("authToken").trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                } ?: return@withContext PlexPinPollResult.Waiting

                val (servers, err) = discoverPlexServersWithToken(context, authToken)
                PlexPinPollResult.Authorized(authToken = authToken, servers = servers, discoveryError = err)
            } catch (_: Throwable) {
                PlexPinPollResult.Waiting
            }
        }

    suspend fun discoverPlexServersWithToken(
        context: Context,
        authToken: String
    ): Pair<List<PlexDiscoveredServer>, String?> = withContext(Dispatchers.IO) {
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        try {
            val resReq = Request.Builder()
                .url("https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1&includeIPv6=1")
                .get()
            plexHeaders(deviceId, authToken).forEach { (k, v) -> resReq.header(k, v) }
            httpClient(context).newCall(resReq.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext emptyList<PlexDiscoveredServer>() to "Plex server discovery failed (HTTP ${resp.code})"
                }
                parsePlexResources(body, authToken) to null
            }
        } catch (t: Throwable) {
            emptyList<PlexDiscoveredServer>() to (t.message ?: "Network error while discovering Plex servers")
        }
    }

    suspend fun connectDiscoveredPlexServer(
        context: Context,
        server: PlexDiscoveredServer
    ): MediaServerConnectResult = withContext(Dispatchers.IO) {
        val urls = (server.candidateUrls + server.url)
            .map { it.trim().trimEnd('/') }
            .filter { it.isNotBlank() }
            .distinct()
        var lastError: String? = null
        for (candidate in urls) {
            val res = authenticateWithToken(
                context = context,
                type = MediaServerType.PLEX,
                rawUrl = candidate,
                token = server.accessToken,
                customName = server.name
            )
            if (res.success && res.account != null) return@withContext res
            lastError = res.error
        }
        MediaServerConnectResult(false, error = lastError ?: "Could not reach ${server.name}")
    }

    private fun parsePlexResources(raw: String, fallbackToken: String): List<PlexDiscoveredServer> {
        val out = ArrayList<PlexDiscoveredServer>()
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                if (!r.optString("provides").contains("server")) continue
                val name = r.optString("name").ifBlank { "Plex Server" }
                val token = r.optString("accessToken").ifBlank { fallbackToken }
                val owned = r.optBoolean("owned", true)
                val conns = r.optJSONArray("connections") ?: continue
                data class Conn(val uri: String, val local: Boolean, val relay: Boolean, val https: Boolean)
                val candidates = mutableListOf<Conn>()
                for (c in 0 until conns.length()) {
                    val co = conns.optJSONObject(c) ?: continue
                    val uri = co.optString("uri").trim().trimEnd('/')
                    if (uri.isNotBlank()) {
                        candidates.add(
                            Conn(
                                uri = uri,
                                local = co.optBoolean("local", false),
                                relay = co.optBoolean("relay", false),
                                https = uri.startsWith("https://", ignoreCase = true)
                            )
                        )
                    }
                }
                val sorted = candidates
                    .sortedWith(compareBy<Conn>({ it.relay }, { !it.local }, { !it.https }))
                    .map { it.uri }
                    .distinct()
                val best = sorted.firstOrNull()
                if (!best.isNullOrBlank()) {
                    out.add(
                        PlexDiscoveredServer(
                            name = name,
                            url = best,
                            accessToken = token,
                            owned = owned,
                            candidateUrls = sorted
                        )
                    )
                }
            }
            return out
        }
        // XML fallback
        runCatching {
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            parser.setInput(StringReader(trimmed))
            var curName = ""
            var curToken = fallbackToken
            var curProvides = ""
            var curOwned = true
            var localUri: String? = null
            var remoteUri: String? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "Device" || parser.name == "resource") {
                            curName = parser.getAttributeValue(null, "name").orEmpty()
                            curToken = parser.getAttributeValue(null, "accessToken")?.ifBlank { fallbackToken } ?: fallbackToken
                            curProvides = parser.getAttributeValue(null, "provides").orEmpty()
                            curOwned = parser.getAttributeValue(null, "owned") != "0"
                            localUri = null
                            remoteUri = null
                        } else if (parser.name == "Connection" || parser.name == "connection") {
                            val uri = parser.getAttributeValue(null, "uri").orEmpty().trimEnd('/')
                            val isLocal = parser.getAttributeValue(null, "local") == "1"
                            if (uri.isNotBlank()) {
                                if (isLocal && localUri == null) localUri = uri
                                else if (remoteUri == null) remoteUri = uri
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if ((parser.name == "Device" || parser.name == "resource") && curProvides.contains("server")) {
                            val best = localUri ?: remoteUri
                            if (!best.isNullOrBlank()) {
                                out.add(PlexDiscoveredServer(curName.ifBlank { "Plex Server" }, best, curToken, curOwned))
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }
        return out
    }

    suspend fun fetchLibraries(context: Context, account: MediaServerAccount): List<MediaServerLibrary> =
        withContext(Dispatchers.IO) {
            val deviceId = MediaServerStore.getOrCreateDeviceId(context)
            runCatching {
                if (account.type == MediaServerType.PLEX) {
                    val rb = Request.Builder().url("${account.serverUrl}/library/sections")
                    plexHeaders(deviceId, account.accessToken).forEach { (k, v) -> rb.header(k, v) }
                    httpClient(context).newCall(rb.build()).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching emptyList()
                        val dirs = JSONObject(resp.body?.string().orEmpty())
                            .optJSONObject("MediaContainer")
                            ?.optJSONArray("Directory") ?: JSONArray()
                        List(dirs.length()) { i ->
                            val o = dirs.getJSONObject(i)
                            MediaServerLibrary(
                                id = o.optString("key"),
                                name = o.optString("title"),
                                collectionType = o.optString("type", "mixed")
                            )
                        }
                    }
                } else {
                    val req = Request.Builder()
                        .url("${account.serverUrl}/Users/${account.userId}/Views")
                        .header("X-Emby-Token", account.accessToken)
                        .header("Authorization", embyAuthHeader(deviceId, account.accessToken))
                        .get()
                        .build()
                    httpClient(context).newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching emptyList()
                        val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("Items") ?: JSONArray()
                        List(items.length()) { i ->
                            val o = items.getJSONObject(i)
                            val id = o.optString("Id")
                            MediaServerLibrary(
                                id = id,
                                name = o.optString("Name"),
                                collectionType = o.optString("CollectionType", "mixed"),
                                imageUrl = "${account.serverUrl}/Items/$id/Images/Primary?maxWidth=600&api_key=${account.accessToken}"
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun fetchContinueWatching(context: Context, account: MediaServerAccount): List<MediaServerItem> =
        withContext(Dispatchers.IO) {
            val deviceId = MediaServerStore.getOrCreateDeviceId(context)
            runCatching {
                if (account.type == MediaServerType.PLEX) {
                    val rb = Request.Builder().url("${account.serverUrl}/library/onDeck")
                    plexHeaders(deviceId, account.accessToken).forEach { (k, v) -> rb.header(k, v) }
                    httpClient(context).newCall(rb.build()).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching emptyList()
                        parsePlexItems(account, JSONObject(resp.body?.string().orEmpty()))
                    }
                } else {
                    val url = "${account.serverUrl}/Users/${account.userId}/Items/Resume" +
                        "?Limit=20&Recursive=true&Fields=Overview,MediaSources,PrimaryImageAspectRatio&MediaTypes=Video"
                    val req = Request.Builder()
                        .url(url)
                        .header("X-Emby-Token", account.accessToken)
                        .header("Authorization", embyAuthHeader(deviceId, account.accessToken))
                        .get()
                        .build()
                    httpClient(context).newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching emptyList()
                        parseEmbyItems(account, JSONObject(resp.body?.string().orEmpty()).optJSONArray("Items") ?: JSONArray())
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun fetchItems(
        context: Context,
        account: MediaServerAccount,
        libraryId: String? = null,
        searchQuery: String = ""
    ): List<MediaServerItem> = withContext(Dispatchers.IO) {
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        runCatching {
            if (account.type == MediaServerType.PLEX) {
                val url = when {
                    searchQuery.isNotBlank() ->
                        "${account.serverUrl}/search?query=${URLEncoder.encode(searchQuery.trim(), "UTF-8")}"
                    !libraryId.isNullOrBlank() ->
                        "${account.serverUrl}/library/sections/$libraryId/all"
                    else ->
                        "${account.serverUrl}/library/recentlyAdded"
                }
                val rb = Request.Builder().url(url)
                plexHeaders(deviceId, account.accessToken).forEach { (k, v) -> rb.header(k, v) }
                httpClient(context).newCall(rb.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    parsePlexItems(account, JSONObject(resp.body?.string().orEmpty()))
                }
            } else {
                val sb = StringBuilder("${account.serverUrl}/Users/${account.userId}/Items?Recursive=true")
                if (!libraryId.isNullOrBlank()) sb.append("&ParentId=").append(URLEncoder.encode(libraryId, "UTF-8"))
                if (searchQuery.isNotBlank()) {
                    sb.append("&SearchTerm=").append(URLEncoder.encode(searchQuery.trim(), "UTF-8"))
                } else {
                    sb.append("&IncludeItemTypes=Movie,Series,Video")
                }
                sb.append("&SortBy=DateCreated,SortName&SortOrder=Descending&Limit=100&Fields=Overview,MediaSources,PrimaryImageAspectRatio")
                val req = Request.Builder()
                    .url(sb.toString())
                    .header("X-Emby-Token", account.accessToken)
                    .header("Authorization", embyAuthHeader(deviceId, account.accessToken))
                    .get()
                    .build()
                httpClient(context).newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    parseEmbyItems(account, JSONObject(resp.body?.string().orEmpty()).optJSONArray("Items") ?: JSONArray())
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchSeasons(
        context: Context,
        account: MediaServerAccount,
        seriesId: String
    ): List<MediaServerItem> = withContext(Dispatchers.IO) {
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        runCatching {
            if (account.type == MediaServerType.PLEX) {
                val rb = Request.Builder().url("${account.serverUrl}/library/metadata/$seriesId/children")
                plexHeaders(deviceId, account.accessToken).forEach { (k, v) -> rb.header(k, v) }
                httpClient(context).newCall(rb.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    parsePlexItems(account, JSONObject(resp.body?.string().orEmpty()))
                }
            } else {
                val req = Request.Builder()
                    .url("${account.serverUrl}/Shows/$seriesId/Seasons?userId=${account.userId}&Fields=Overview")
                    .header("X-Emby-Token", account.accessToken)
                    .header("Authorization", embyAuthHeader(deviceId, account.accessToken))
                    .get()
                    .build()
                httpClient(context).newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    parseEmbyItems(account, JSONObject(resp.body?.string().orEmpty()).optJSONArray("Items") ?: JSONArray())
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchEpisodes(
        context: Context,
        account: MediaServerAccount,
        seriesId: String,
        seasonId: String
    ): List<MediaServerItem> = withContext(Dispatchers.IO) {
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        runCatching {
            if (account.type == MediaServerType.PLEX) {
                val rb = Request.Builder().url("${account.serverUrl}/library/metadata/$seasonId/children")
                plexHeaders(deviceId, account.accessToken).forEach { (k, v) -> rb.header(k, v) }
                httpClient(context).newCall(rb.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    parsePlexItems(account, JSONObject(resp.body?.string().orEmpty()))
                }
            } else {
                val req = Request.Builder()
                    .url("${account.serverUrl}/Shows/$seriesId/Episodes?seasonId=$seasonId&userId=${account.userId}&Fields=Overview,MediaSources")
                    .header("X-Emby-Token", account.accessToken)
                    .header("Authorization", embyAuthHeader(deviceId, account.accessToken))
                    .get()
                    .build()
                httpClient(context).newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    parseEmbyItems(account, JSONObject(resp.body?.string().orEmpty()).optJSONArray("Items") ?: JSONArray())
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun resolvePlayableUrl(
        context: Context,
        account: MediaServerAccount,
        item: MediaServerItem
    ): Pair<String, Map<String, String>>? = withContext(Dispatchers.IO) {
        if (!item.streamUrl.isNullOrBlank()) {
            return@withContext item.streamUrl to item.streamHeaders
        }
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        if (account.type == MediaServerType.PLEX) {
            runCatching {
                val rb = Request.Builder().url("${account.serverUrl}/library/metadata/${item.id}")
                plexHeaders(deviceId, account.accessToken).forEach { (k, v) -> rb.header(k, v) }
                httpClient(context).newCall(rb.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val parsed = parsePlexItems(account, JSONObject(resp.body?.string().orEmpty())).firstOrNull()
                    parsed?.streamUrl?.let { it to parsed.streamHeaders }
                }
            }.getOrNull()
        } else {
            val url = "${account.serverUrl}/Videos/${item.id}/stream?static=true&MediaSourceId=${item.id}&api_key=${account.accessToken}"
            val headers = mapOf("X-Emby-Token" to account.accessToken)
            url to headers
        }
    }

    private fun parseEmbyItems(account: MediaServerAccount, arr: JSONArray): List<MediaServerItem> {
        val out = ArrayList<MediaServerItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("Id")
            if (id.isBlank()) continue
            val typeStr = o.optString("Type")
            val kind = when (typeStr) {
                "Movie" -> MediaServerItemKind.MOVIE
                "Series" -> MediaServerItemKind.SERIES
                "Season" -> MediaServerItemKind.SEASON
                "Episode" -> MediaServerItemKind.EPISODE
                "Audio" -> MediaServerItemKind.AUDIO
                "Video", "MusicVideo" -> MediaServerItemKind.VIDEO
                else -> MediaServerItemKind.OTHER
            }
            if (kind == MediaServerItemKind.OTHER) continue

            val userData = o.optJSONObject("UserData")
            val ticks = o.optLong("RunTimeTicks", 0L)
            val resumeTicks = userData?.optLong("PlaybackPositionTicks", 0L) ?: 0L
            val watched = userData?.optBoolean("Played", false) ?: false

            val mediaSources = o.optJSONArray("MediaSources")
            val firstSource = mediaSources?.optJSONObject(0)
            val streams = firstSource?.optJSONArray("MediaStreams")
            var resBadge = ""
            if (streams != null) {
                for (s in 0 until streams.length()) {
                    val st = streams.optJSONObject(s) ?: continue
                    if (st.optString("Type") == "Video") {
                        val h = st.optInt("Height", 0)
                        resBadge = when {
                            h >= 2000 -> "4K"
                            h >= 1000 -> "1080p"
                            h >= 700 -> "720p"
                            h > 0 -> "${h}p"
                            else -> ""
                        }
                        break
                    }
                }
            }

            val imageTags = o.optJSONObject("ImageTags")
            val hasPrimary = imageTags?.has("Primary") == true
            val seriesPrimaryTag = o.optString("SeriesPrimaryImageTag").takeIf { it.isNotBlank() }
            val seriesId = o.optString("SeriesId").takeIf { it.isNotBlank() }
            val posterUrl = when {
                hasPrimary -> "${account.serverUrl}/Items/$id/Images/Primary?maxWidth=540&api_key=${account.accessToken}"
                seriesId != null && seriesPrimaryTag != null -> "${account.serverUrl}/Items/$seriesId/Images/Primary?maxWidth=540&api_key=${account.accessToken}"
                else -> null
            }
            val backdropTags = o.optJSONArray("BackdropImageTags")
            val backdropUrl = when {
                backdropTags != null && backdropTags.length() > 0 ->
                    "${account.serverUrl}/Items/$id/Images/Backdrop?maxWidth=1200&api_key=${account.accessToken}"
                seriesId != null ->
                    "${account.serverUrl}/Items/$seriesId/Images/Backdrop?maxWidth=1200&api_key=${account.accessToken}"
                else -> posterUrl
            }

            val seasonNum = if (o.has("ParentIndexNumber")) o.optInt("ParentIndexNumber") else null
            val epNum = if (o.has("IndexNumber")) o.optInt("IndexNumber") else null
            val seriesName = o.optString("SeriesName").takeIf { it.isNotBlank() }
            val subtitle = when (kind) {
                MediaServerItemKind.EPISODE -> listOfNotNull(
                    seriesName,
                    if (seasonNum != null && epNum != null) "S%02dE%02d".format(seasonNum, epNum) else null
                ).joinToString(" · ")
                else -> o.optInt("ProductionYear", 0).takeIf { it > 0 }?.toString().orEmpty()
            }

            val streamUrl = if (kind == MediaServerItemKind.MOVIE || kind == MediaServerItemKind.EPISODE || kind == MediaServerItemKind.VIDEO) {
                "${account.serverUrl}/Videos/$id/stream?static=true&MediaSourceId=$id&api_key=${account.accessToken}"
            } else null

            out.add(
                MediaServerItem(
                    id = id,
                    title = o.optString("Name").ifBlank { "Untitled" },
                    subtitle = subtitle,
                    kind = kind,
                    overview = o.optString("Overview"),
                    year = o.optInt("ProductionYear", 0).takeIf { it > 0 },
                    rating = if (o.has("CommunityRating")) o.optDouble("CommunityRating").toFloat() else null,
                    durationMs = ticks / 10_000L,
                    resumePositionMs = resumeTicks / 10_000L,
                    watched = watched,
                    posterUrl = posterUrl,
                    backdropUrl = backdropUrl,
                    streamUrl = streamUrl,
                    streamHeaders = mapOf("X-Emby-Token" to account.accessToken),
                    resolutionBadge = resBadge,
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    seriesId = seriesId,
                    seriesName = seriesName,
                    container = firstSource?.optString("Container")
                )
            )
        }
        return out
    }

    private fun parsePlexItems(account: MediaServerAccount, root: JSONObject): List<MediaServerItem> {
        val mc = root.optJSONObject("MediaContainer") ?: return emptyList()
        val arr = mc.optJSONArray("Metadata") ?: JSONArray()
        val out = ArrayList<MediaServerItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("ratingKey")
            if (id.isBlank()) continue
            val typeStr = o.optString("type")
            val kind = when (typeStr) {
                "movie" -> MediaServerItemKind.MOVIE
                "show" -> MediaServerItemKind.SERIES
                "season" -> MediaServerItemKind.SEASON
                "episode" -> MediaServerItemKind.EPISODE
                "track" -> MediaServerItemKind.AUDIO
                "clip", "video" -> MediaServerItemKind.VIDEO
                else -> MediaServerItemKind.OTHER
            }
            if (kind == MediaServerItemKind.OTHER) continue

            val durationMs = o.optLong("duration", 0L)
            val resumeMs = o.optLong("viewOffset", 0L)
            val viewCount = o.optInt("viewCount", 0)
            val watched = viewCount > 0 && resumeMs == 0L

            val thumb = o.optString("thumb").takeIf { it.isNotBlank() }
                ?: o.optString("parentThumb").takeIf { it.isNotBlank() }
                ?: o.optString("grandparentThumb").takeIf { it.isNotBlank() }
            val art = o.optString("art").takeIf { it.isNotBlank() } ?: thumb
            val posterUrl = thumb?.let { "${account.serverUrl}$it?X-Plex-Token=${account.accessToken}" }
            val backdropUrl = art?.let { "${account.serverUrl}$it?X-Plex-Token=${account.accessToken}" }

            val mediaArr = o.optJSONArray("Media")
            val firstMedia = mediaArr?.optJSONObject(0)
            val partKey = firstMedia?.optJSONArray("Part")?.optJSONObject(0)?.optString("key")?.takeIf { it.isNotBlank() }
            val streamUrl = partKey?.let { "${account.serverUrl}$it?X-Plex-Token=${account.accessToken}" }
            val resRaw = firstMedia?.optString("videoResolution").orEmpty()
            val resBadge = when {
                resRaw.equals("4k", true) -> "4K"
                resRaw.all { it.isDigit() } && resRaw.isNotEmpty() -> "${resRaw}p"
                else -> resRaw
            }

            val seasonNum = if (o.has("parentIndex")) o.optInt("parentIndex") else if (kind == MediaServerItemKind.SEASON && o.has("index")) o.optInt("index") else null
            val epNum = if (o.has("index")) o.optInt("index") else null
            val seriesName = o.optString("grandparentTitle").takeIf { it.isNotBlank() }
            val subtitle = when (kind) {
                MediaServerItemKind.EPISODE -> listOfNotNull(
                    seriesName,
                    if (seasonNum != null && epNum != null) "S%02dE%02d".format(seasonNum, epNum) else null
                ).joinToString(" · ")
                else -> o.optInt("year", 0).takeIf { it > 0 }?.toString().orEmpty()
            }

            out.add(
                MediaServerItem(
                    id = id,
                    title = o.optString("title").ifBlank { "Untitled" },
                    subtitle = subtitle,
                    kind = kind,
                    overview = o.optString("summary"),
                    year = o.optInt("year", 0).takeIf { it > 0 },
                    rating = if (o.has("rating")) o.optDouble("rating").toFloat() else null,
                    durationMs = durationMs,
                    resumePositionMs = resumeMs,
                    watched = watched,
                    posterUrl = posterUrl,
                    backdropUrl = backdropUrl,
                    streamUrl = streamUrl,
                    streamHeaders = mapOf("X-Plex-Token" to account.accessToken),
                    resolutionBadge = resBadge,
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    seriesId = o.optString("grandparentRatingKey").takeIf { it.isNotBlank() },
                    seriesName = seriesName,
                    container = firstMedia?.optString("container")
                )
            )
        }
        return out
    }

    fun reportProgress(
        context: Context,
        account: MediaServerAccount,
        itemId: String,
        positionMs: Long,
        durationMs: Long,
        isStopped: Boolean
    ) {
        val deviceId = MediaServerStore.getOrCreateDeviceId(context)
        runCatching {
            if (account.type == MediaServerType.PLEX) {
                val state = if (isStopped) "stopped" else "playing"
                val url = "${account.serverUrl}/:/timeline?ratingKey=${URLEncoder.encode(itemId, "UTF-8")}" +
                    "&key=${URLEncoder.encode("/library/metadata/$itemId", "UTF-8")}" +
                    "&state=$state&time=$positionMs&duration=$durationMs"
                val rb = Request.Builder().url(url).get()
                plexHeaders(deviceId, account.accessToken).forEach { (k, v) -> rb.header(k, v) }
                httpClient(context).newCall(rb.build()).execute().close()
            } else {
                val endpoint = if (isStopped) "/Sessions/Playing/Stopped" else "/Sessions/Playing/Progress"
                val body = JSONObject().apply {
                    put("ItemId", itemId)
                    put("PositionTicks", positionMs.coerceAtLeast(0L) * 10_000L)
                    put("IsPaused", false)
                    put("PlayMethod", "DirectStream")
                }.toString().toRequestBody(jsonMediaType)
                val req = Request.Builder()
                    .url("${account.serverUrl}$endpoint")
                    .header("X-Emby-Token", account.accessToken)
                    .header("Authorization", embyAuthHeader(deviceId, account.accessToken))
                    .post(body)
                    .build()
                httpClient(context).newCall(req).execute().close()
            }
        }
    }

    fun prepareVideoItem(
        context: Context,
        account: MediaServerAccount,
        item: MediaServerItem,
        resolvedUrl: String,
        headers: Map<String, String>
    ): com.example.ui.screens.VideoItem {
        StreamEntryStore.attach(context)
        StreamEntryStore.putAll(
            listOf(
                StreamEntryMeta(
                    url = resolvedUrl,
                    name = item.title,
                    logo = item.posterUrl,
                    extraHeaders = headers
                )
            )
        )
        MediaServerSyncBridge.registerActiveStream(resolvedUrl, account, item.id, item.durationMs)
        val stableId = -kotlin.math.abs(("ms:${account.id}:${item.id}").hashCode().toLong()) - 10_000L
        if (item.resumePositionMs > 0L) {
            val existing = com.example.util.PlaybackHistoryManager.getSavedPosition(
                context, stableId, resolvedUrl, resolvedUrl, item.title
            )
            if (existing <= 0L) {
                com.example.util.PlaybackHistoryManager.savePosition(
                    context = context,
                    videoId = stableId,
                    path = resolvedUrl,
                    positionMs = item.resumePositionMs,
                    durationMs = item.durationMs,
                    uriString = resolvedUrl,
                    title = item.title,
                    forceDiskWrite = true
                )
            }
        }
        return com.example.ui.screens.VideoItem(
            id = stableId,
            uri = Uri.parse(resolvedUrl),
            displayName = if (item.subtitle.isNotBlank() && item.kind == MediaServerItemKind.EPISODE) {
                "${item.subtitle} · ${item.title}"
            } else {
                item.title
            },
            path = resolvedUrl,
            sizeBytes = 0L,
            durationMs = item.durationMs,
            dateModified = System.currentTimeMillis() / 1000L,
            resolution = item.resolutionBadge,
            watchedProgress = item.progressFraction,
            isOnline = true,
            thumbnailUrl = item.posterUrl ?: item.backdropUrl,
            channelName = account.name,
            isDirectStream = true
        )
    }
}

object MediaServerSyncBridge {
    private data class ActiveMapping(
        val account: MediaServerAccount,
        val itemId: String,
        val durationMs: Long
    )

    private val mappings = ConcurrentHashMap<String, ActiveMapping>()
    private val lastSyncMs = ConcurrentHashMap<String, Long>()
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun registerActiveStream(streamUrl: String, account: MediaServerAccount, itemId: String, durationMs: Long) {
        mappings[streamUrl] = ActiveMapping(account, itemId, durationMs)
    }

    fun onPlaybackPosition(context: Context, path: String, positionMs: Long, durationMs: Long, isStopped: Boolean) {
        val m = mappings[path] ?: return
        val now = System.currentTimeMillis()
        val prev = lastSyncMs[path] ?: 0L
        if (!isStopped && now - prev < 10_000L) return
        lastSyncMs[path] = now
        val appCtx = context.applicationContext
        syncScope.launch {
            MediaServerApiClient.reportProgress(
                context = appCtx,
                account = m.account,
                itemId = m.itemId,
                positionMs = positionMs,
                durationMs = if (durationMs > 0L) durationMs else m.durationMs,
                isStopped = isStopped
            )
        }
    }
}
