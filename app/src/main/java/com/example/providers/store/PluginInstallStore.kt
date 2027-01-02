package com.example.util.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.example.download.HttpFetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Providers of the Network > Media section. Supports multiple saved repositories (Vega manifest.json, short names
 * author / author@cb / author@gl / author@bb, CloudStream repo.json / plugins.json / cloudstreamrepo:// / short code,
 * GitHub / Codeberg / GitLab / Bitbucket / custom URLs). Installed providers stay locally ready and keep their author
 * & repository metadata.
 */
object MediaPluginStore {
    private const val PREFS = "media_plugin_prefs"
    private const val KEY_REPO = "repo_url"
    private const val KEY_BASE = "repo_base"
    private const val KEY_MANIFEST = "manifest_json"
    private const val KEY_REPOS = "saved_repos_json"
    private const val KEY_ACTIVE_REPO_ID = "active_repo_id"
    private const val KEY_REPO_MANIFEST_PREFIX = "repo_manifest_"

    /** Bumped whenever the retained locally installed plugin list or repository list changes. */
    val changes = MutableStateFlow(0)

    /** Plugins that are being downloaded / installed right now (by [MediaPluginInfo.value]). */
    val busy = MutableStateFlow<Set<String>>(emptySet())

    private val installScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val installGate = Semaphore(3)
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun root(context: Context): File = File(context.applicationContext.filesDir, "media_plugins").apply { mkdirs() }

    private fun safeName(value: String) = value.replace(Regex("[^A-Za-z0-9_.-]"), "_")

    private fun dirFor(context: Context, value: String) = File(root(context), safeName(value))

    fun getRepoUrl(context: Context): String = prefs(context).getString(KEY_REPO, "").orEmpty()

    /** Base URL (raw GitHub / jsDelivr / Codeberg / GitLab / Bitbucket / custom) of the active repository, or null. */
    fun repoBase(context: Context): String? = prefs(context).getString(KEY_BASE, null)

    fun getActiveRepoId(context: Context): String = prefs(context).getString(KEY_ACTIVE_REPO_ID, "").orEmpty()

    fun getSavedRepos(context: Context): List<SavedPluginRepo> {
        val raw = prefs(context).getString(KEY_REPOS, null)
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                val out = ArrayList<SavedPluginRepo>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    val input = o.optString("input", "").trim()
                    if (id.isEmpty() || input.isEmpty()) continue
                    out.add(
                        SavedPluginRepo(
                            id = id,
                            input = input,
                            name = o.optString("name", input).ifBlank { input },
                            author = o.optString("author", ""),
                            url = o.optString("url", ""),
                            baseUrl = o.optString("baseUrl", ""),
                            engine = o.optString("engine", MediaPluginInfo.ENGINE_VEGA),
                            pluginCount = o.optInt("pluginCount", 0),
                            addedAt = o.optLong("addedAt", 0L)
                        )
                    )
                }
                if (out.isNotEmpty()) return out.sortedByDescending { it.addedAt }
            } catch (_: Throwable) {
            }
        }
        // Migrate legacy single-repo entry seamlessly
        val legacyInput = getRepoUrl(context).trim()
        if (legacyInput.isNotEmpty()) {
            val legacyManifest = getManifest(context)
            val legacyBase = repoBase(context).orEmpty()
            val id = repoIdFor(legacyInput, legacyBase)
            val migrated = SavedPluginRepo(
                id = id,
                input = legacyInput,
                name = inferRepoName(legacyInput, legacyBase, null),
                author = inferRepoAuthor(legacyInput, legacyBase),
                url = legacyInput,
                baseUrl = legacyBase,
                engine = legacyManifest.firstOrNull()?.engine ?: MediaPluginInfo.ENGINE_VEGA,
                pluginCount = legacyManifest.size,
                addedAt = System.currentTimeMillis()
            )
            saveReposList(context, listOf(migrated), id, legacyManifest)
            return listOf(migrated)
        }
        return emptyList()
    }

    private fun saveReposList(
        context: Context,
        repos: List<SavedPluginRepo>,
        activeId: String,
        activePlugins: List<MediaPluginInfo>? = null
    ) {
        val arr = JSONArray()
        for (r in repos) {
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("input", r.input)
                    .put("name", r.name)
                    .put("author", r.author)
                    .put("url", r.url)
                    .put("baseUrl", r.baseUrl)
                    .put("engine", r.engine)
                    .put("pluginCount", r.pluginCount)
                    .put("addedAt", r.addedAt)
            )
        }
        val ed = prefs(context).edit()
            .putString(KEY_REPOS, arr.toString())
            .putString(KEY_ACTIVE_REPO_ID, activeId)
        val activeRepo = repos.firstOrNull { it.id == activeId }
        if (activeRepo != null) {
            ed.putString(KEY_REPO, activeRepo.input)
            if (activeRepo.baseUrl.isNotBlank()) ed.putString(KEY_BASE, activeRepo.baseUrl) else ed.remove(KEY_BASE)
        }
        if (activePlugins != null) {
            val json = manifestJson(activePlugins)
            ed.putString(KEY_MANIFEST, json)
            if (activeId.isNotBlank()) ed.putString(KEY_REPO_MANIFEST_PREFIX + activeId, json)
        }
        ed.apply()
    }

    fun selectRepository(context: Context, repoId: String) {
        val repos = getSavedRepos(context)
        val target = repos.firstOrNull { it.id == repoId } ?: return
        val cached = prefs(context).getString(KEY_REPO_MANIFEST_PREFIX + repoId, null)
        val ed = prefs(context).edit()
            .putString(KEY_ACTIVE_REPO_ID, target.id)
            .putString(KEY_REPO, target.input)
        if (target.baseUrl.isNotBlank()) ed.putString(KEY_BASE, target.baseUrl) else ed.remove(KEY_BASE)
        if (cached != null) ed.putString(KEY_MANIFEST, cached)
        ed.apply()
        changes.value++
    }

    fun removeRepository(context: Context, repoId: String) {
        val repos = getSavedRepos(context).filterNot { it.id == repoId }
        val ed = prefs(context).edit().remove(KEY_REPO_MANIFEST_PREFIX + repoId)
        if (repos.isEmpty()) {
            ed.remove(KEY_REPOS).remove(KEY_ACTIVE_REPO_ID).remove(KEY_REPO).remove(KEY_BASE).remove(KEY_MANIFEST).apply()
        } else {
            ed.apply()
            val curActive = getActiveRepoId(context)
            val next = repos.firstOrNull { it.id == curActive } ?: repos.first()
            val cached = prefs(context).getString(KEY_REPO_MANIFEST_PREFIX + next.id, null)
            val plugins = cached?.let { runCatching { parseManifest(it) }.getOrNull() }
            saveReposList(context, repos, next.id, plugins)
        }
        changes.value++
    }

    fun getManifest(context: Context): List<MediaPluginInfo> {
        val text = prefs(context).getString(KEY_MANIFEST, null) ?: return emptyList()
        return try { parseManifest(text) } catch (_: Throwable) { emptyList() }
    }

    fun getInstalled(context: Context): List<MediaPluginInfo> {
        val dirs = root(context).listFiles { f -> f.isDirectory && !f.name.startsWith(".") } ?: return emptyList()
        val out = ArrayList<MediaPluginInfo>()
        for (dir in dirs) {
            val meta = File(dir, "meta.json")
            if (!meta.isFile) continue
            if (!File(dir, "catalog.js").isFile || !File(dir, "posts.js").isFile) continue
            try {
                val o = JSONObject(meta.readText())
                out.add(
                    MediaPluginInfo(
                        value = o.getString("value"),
                        name = o.optString("name", dir.name),
                        version = o.optString("version", ""),
                        icon = cleanIconUrl(o.optString("icon", "")),
                        type = o.optString("type", ""),
                        installedAt = o.optLong("installedAt", 0L),
                        engine = MediaPluginInfo.ENGINE_JS,
                        url = o.optString("url", ""),
                        fileHash = o.optString("hash", ""),
                        language = o.optString("language", ""),
                        description = o.optString("description", ""),
                        size = o.optLong("size", 0L),
                        authors = jsonStringList(o.optJSONArray("authors")),
                        repoUrl = o.optString("repoUrl", ""),
                        repoName = o.optString("repoName", ""),
                        pluginPath = o.optString("pluginPath", ""),
                        repoBase = o.optString("repoBase", ""),
                        hasSettings = o.optBoolean("hasSettings", false),
                        adult = o.optBoolean("adult", false)
                    )
                )
            } catch (_: Throwable) {
            }
        }
        return out.sortedBy { it.installedAt }
    }

    fun readModule(context: Context, value: String, module: String): String? {
        val f = File(dirFor(context, value), "$module.js")
        return if (f.isFile) f.readText() else null
    }

    fun remove(context: Context, value: String) {
        dirFor(context, value).deleteRecursively()
        PluginJsEngine.invalidate(value)
        MediaProviderRepository.clear(value)
        changes.value++
    }

    // ------------------------------------------------------------------------------------------------------------
    // Repository loading (Vega + CloudStream URLs, short names author / author@cb / author@gl / author@bb, short codes)
    // ------------------------------------------------------------------------------------------------------------

    private class Fetched(val body: String, val finalUrl: String)

    private class Loaded(
        val plugins: List<MediaPluginInfo>,
        val base: String?,
        val repoName: String = "",
        val repoAuthor: String = "",
        val sourceUrl: String = "",
        val engine: String = MediaPluginInfo.ENGINE_VEGA
    )

    private fun freshRawUrl(url: String): String {
        val isRaw = url.contains("://raw.githubusercontent.com/", ignoreCase = true) ||
            url.contains("://cdn.jsdelivr.net/", ignoreCase = true)
        if (!isRaw) return url
        val sep = if (url.contains('?')) "&" else "?"
        return "$url${sep}_v=${System.currentTimeMillis()}"
    }

    private fun stripCacheBuster(url: String): String {
        if (!url.contains("_v=")) return url
        return url.replace(Regex("""([?&])_v=\d+&?""")) { m ->
            if (m.groupValues[1] == "?" && m.value.endsWith("&")) "?" else ""
        }.trimEnd('?', '&')
    }

    private val noCacheHeaders = mapOf(
        "Cache-Control" to "no-cache, no-store, must-revalidate",
        "Pragma" to "no-cache"
    )

    private fun resolveGithubLatestSha(context: Context, user: String, repo: String, branch: String): String? = try {
        val apiUrl = "https://api.github.com/repos/$user/$repo/commits/$branch"
        val headers = noCacheHeaders + mapOf("Accept" to "application/vnd.github.sha")
        HttpFetch.call(context, HttpFetch.request(apiUrl, headers), null) { r ->
            if (r.code !in 200..299) null else r.body?.string()?.trim()?.takeIf { Regex("^[0-9a-f]{40}$", RegexOption.IGNORE_CASE).matches(it) }
        }
    } catch (_: Throwable) {
        null
    }

    /** Replaces a GitHub raw branch URL with the latest commit SHA URL when available so CDN caches never return stale files. */
    private fun rewriteRawToLatestSha(context: Context, url: String): String {
        val m = Regex("^https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/(.*)$", RegexOption.IGNORE_CASE).find(url)
            ?: return url
        val user = m.groupValues[1]
        val repo = m.groupValues[2]
        val branch = m.groupValues[3]
        val rest = m.groupValues[4]
        if (Regex("^[0-9a-f]{7,40}$", RegexOption.IGNORE_CASE).matches(branch)) return url
        val sha = resolveGithubLatestSha(context, user, repo, branch) ?: return url
        return "https://raw.githubusercontent.com/$user/$repo/$sha/$rest"
    }

    private fun fetchText(context: Context, url: String): Fetched? = try {
        val resolved = if (url.substringBefore('?').lowercase().endsWith("/manifest.json")) rewriteRawToLatestSha(context, url) else url
        val reqUrl = freshRawUrl(resolved)
        HttpFetch.call(context, HttpFetch.request(reqUrl, noCacheHeaders), null) { r ->
            if (r.code !in 200..299) null else Fetched(r.body?.string().orEmpty(), stripCacheBuster(r.request.url.toString()))
        }
    } catch (_: Throwable) {
        null
    }

    private fun fetchBytes(context: Context, url: String): ByteArray {
        val reqUrl = freshRawUrl(url)
        val bytes = HttpFetch.call(context, HttpFetch.request(reqUrl, noCacheHeaders), null) { r ->
            if (r.code !in 200..299) throw IOException("HTTP ${r.code}")
            r.body?.bytes()
        }
        if (bytes == null || bytes.isEmpty()) throw IOException("Empty file")
        return bytes
    }

    /** CloudStream's convertRawGitUrl + blob -> raw normalization. */
    internal fun convertRawGitUrl(url: String): String {
        val u = url.trim()
        val ghBlob = Regex("^https?://github\\.com/([^/]+)/([^/]+)/blob/([^/]+)/(.*)$", RegexOption.IGNORE_CASE).find(u)
        if (ghBlob != null) {
            return "https://raw.githubusercontent.com/${ghBlob.groupValues[1]}/${ghBlob.groupValues[2]}/${ghBlob.groupValues[3]}/${ghBlob.groupValues[4]}"
        }
        val ghTree = Regex("^https?://github\\.com/([^/]+)/([^/]+)/tree/([^/]+)(?:/(.*))?$", RegexOption.IGNORE_CASE).find(u)
        if (ghTree != null) {
            val rest = ghTree.groupValues[4].trim('/')
            val suffix = if (rest.isEmpty()) "" else "/$rest"
            return "https://raw.githubusercontent.com/${ghTree.groupValues[1]}/${ghTree.groupValues[2]}/${ghTree.groupValues[3]}$suffix"
        }
        return u
    }

    /** Every address the text typed into the repository field can stand for, best guess first. */
    internal fun candidateUrls(raw: String): List<String> {
        var u = raw.trim()
        if (u.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        if (u.startsWith("http://", true) || u.startsWith("https://", true)) {
            u = convertRawGitUrl(u)
            val gh = Regex("^https?://github\\.com/([^/\\s]+)/([^/\\s#?]+?)(?:\\.git)?/?$", RegexOption.IGNORE_CASE).find(u)
            val cb = Regex("^https?://codeberg\\.org/([^/\\s]+)/([^/\\s#?]+?)(?:\\.git)?/?$", RegexOption.IGNORE_CASE).find(u)
            val bb = Regex("^https?://bitbucket\\.org/([^/\\s]+)/([^/\\s#?]+?)(?:\\.git)?/?$", RegexOption.IGNORE_CASE).find(u)
            val gl = Regex("^https?://gitlab\\.com/([^/\\s]+(?:/[^/\\s]+)*)/([^/\\s#?]+?)(?:\\.git)?(?:/-/tree/([^/\\s#?]+))?/?$", RegexOption.IGNORE_CASE).find(u)
            when {
                gh != null -> {
                    val user = gh.groupValues[1]
                    val repo = gh.groupValues[2]
                    for (branch in listOf("master", "main", "builds")) out.add("https://raw.githubusercontent.com/$user/$repo/$branch/repo.json")
                    for (branch in listOf("main", "master")) {
                        out.add("https://raw.githubusercontent.com/$user/$repo/refs/heads/$branch/manifest.json")
                        out.add("https://raw.githubusercontent.com/$user/$repo/$branch/manifest.json")
                        out.add("https://cdn.jsdelivr.net/gh/$user/$repo@$branch/manifest.json")
                    }
                }
                cb != null -> {
                    val user = cb.groupValues[1]
                    val repo = cb.groupValues[2]
                    for (branch in listOf("main", "master")) {
                        out.add("https://codeberg.org/$user/$repo/raw/branch/$branch/manifest.json")
                        out.add("https://codeberg.org/$user/$repo/raw/branch/$branch/repo.json")
                    }
                }
                bb != null -> {
                    val user = bb.groupValues[1]
                    val repo = bb.groupValues[2]
                    for (branch in listOf("main", "master")) {
                        out.add("https://bitbucket.org/$user/$repo/raw/$branch/manifest.json")
                        out.add("https://bitbucket.org/$user/$repo/raw/$branch/repo.json")
                    }
                }
                gl != null -> {
                    val ns = gl.groupValues[1]
                    val repo = gl.groupValues[2]
                    val branches = listOfNotNull(gl.groupValues[3].takeIf { it.isNotBlank() }, "main", "master").distinct()
                    for (branch in branches) {
                        out.add("https://gitlab.com/$ns/$repo/-/raw/$branch/manifest.json")
                        out.add("https://gitlab.com/$ns/$repo/-/raw/$branch/repo.json")
                    }
                }
                else -> {
                    out.add(u)
                    if (!u.substringBefore('?').lowercase().endsWith(".json")) {
                        val trimmed = u.trimEnd('/')
                        out.add("$trimmed/repo.json")
                        out.add("$trimmed/manifest.json")
                    }
                }
            }
        } else {
            // Vega short names: "author", "author@cb" (Codeberg), "author@bb" (Bitbucket), "author@gl" (GitLab)
            val shortVega = Regex("^@?([^\\s@/]+)(?:@(gh|cb|bb|gl))?$", RegexOption.IGNORE_CASE).find(u)
            val onlyDigits = u.all { it.isDigit() }
            if (shortVega != null && !onlyDigits) {
                val author = shortVega.groupValues[1]
                val hostTag = shortVega.groupValues[2].lowercase().ifBlank { "gh" }
                when (hostTag) {
                    "cb" -> {
                        out.add("https://codeberg.org/$author/vega-providers/raw/branch/main/manifest.json")
                        out.add("https://codeberg.org/$author/vega-providers/raw/branch/master/manifest.json")
                    }
                    "bb" -> {
                        out.add("https://bitbucket.org/$author/vega-providers/raw/main/manifest.json")
                        out.add("https://bitbucket.org/$author/vega-providers/raw/master/manifest.json")
                    }
                    "gl" -> {
                        out.add("https://gitlab.com/$author/vega-providers/-/raw/main/manifest.json")
                        out.add("https://gitlab.com/$author/vega-providers/-/raw/master/manifest.json")
                    }
                    else -> {
                        out.add("https://raw.githubusercontent.com/$author/vega-providers/refs/heads/main/manifest.json")
                        out.add("https://raw.githubusercontent.com/$author/vega-providers/main/manifest.json")
                        out.add("https://raw.githubusercontent.com/$author/vega-providers/master/manifest.json")
                        out.add("https://cdn.jsdelivr.net/gh/$author/vega-providers@main/manifest.json")
                    }
                }
            }
        }
        return out.toList()
    }

    /** Matches Vega's isValidProviderPath: relative segments only, no ".", "..", query, backslash, or scheme. */
    internal fun isValidProviderPath(path: String): Boolean {
        if (path.isBlank() || Regex("""[\\?#]|%2e""", RegexOption.IGNORE_CASE).containsMatchIn(path)) return false
        if (Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE).containsMatchIn(path)) return false
        val segs = path.split('/').filter { it.isNotEmpty() }
        return segs.isNotEmpty() && segs.none { it == "." || it == ".." }
    }

    private fun resolveAgainst(base: String, value: String): String {
        val v = value.trim()
        return when {
            v.isEmpty() -> ""
            v.startsWith("http://", true) || v.startsWith("https://", true) || v.startsWith("//") -> convertRawGitUrl(v)
            v.startsWith("/") -> base.trimEnd('/') + v
            else -> base.trimEnd('/') + "/" + v
        }
    }

    private fun inferRepoAuthor(input: String, base: String): String {
        val u = (base.ifBlank { input }).trim()
        Regex("raw\\.githubusercontent\\.com/([^/]+)/", RegexOption.IGNORE_CASE).find(u)?.let { return it.groupValues[1] }
        Regex("cdn\\.jsdelivr\\.net/gh/([^/]+)/", RegexOption.IGNORE_CASE).find(u)?.let { return it.groupValues[1] }
        Regex("github\\.com/([^/]+)/", RegexOption.IGNORE_CASE).find(u)?.let { return it.groupValues[1] }
        Regex("codeberg\\.org/([^/]+)/", RegexOption.IGNORE_CASE).find(u)?.let { return it.groupValues[1] }
        Regex("gitlab\\.com/([^/]+)/", RegexOption.IGNORE_CASE).find(u)?.let { return it.groupValues[1] }
        Regex("bitbucket\\.org/([^/]+)/", RegexOption.IGNORE_CASE).find(u)?.let { return it.groupValues[1] }
        Regex("^@?([^\\s@/]+)(?:@[a-z]+)?$", RegexOption.IGNORE_CASE).find(input)?.let { return it.groupValues[1] }
        return ""
    }

    private fun inferRepoName(input: String, base: String, explicitName: String?): String {
        explicitName?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }?.let { return it }
        if (input.trim().equals(VIAURAX_KEYWORD, true)) return "ViauraX Curated"
        val author = inferRepoAuthor(input, base)
        return if (author.isNotBlank()) author else input.trim().take(36)
    }

    private fun repoIdFor(input: String, base: String): String {
        val key = input.trim().lowercase().ifBlank { base.trim().lowercase() }
        val md = MessageDigest.getInstance("MD5").digest(key.toByteArray(Charsets.UTF_8))
        return md.joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optString(i, "").trim().takeIf { it.isNotEmpty() && !it.equals("null", true) }?.let { out.add(it) }
        }
        return out
    }

    /** A JS repository manifest.json entry -> [MediaPluginInfo]; null for entries that cannot be used. */
    private fun parsePluginEntry(
        o: JSONObject,
        base: String,
        repoUrl: String,
        repoName: String,
        repoAuthor: String
    ): MediaPluginInfo? {
        if (o.optBoolean("disabled", false)) return null
        val pluginValue = o.optString("value", "")
        if (pluginValue.isBlank()) return null
        val rawPath = o.optString("path", "").trim()
        if (rawPath.isNotEmpty() && !isValidProviderPath(rawPath)) return null
        val authors = jsonStringList(o.optJSONArray("authors")).ifEmpty {
            listOfNotNull(o.optString("author", "").trim().takeIf { it.isNotEmpty() } ?: repoAuthor.takeIf { it.isNotBlank() })
        }
        return MediaPluginInfo(
            value = pluginValue,
            name = o.optString("display_name", "").ifBlank { pluginValue },
            version = o.versionText(),
            icon = cleanIconUrl(resolveAgainst(base, o.optString("icon", ""))),
            type = o.optString("type", ""),
            engine = MediaPluginInfo.ENGINE_JS,
            description = o.optString("description", "").takeIf { !it.equals("null", true) }.orEmpty(),
            authors = authors,
            repoUrl = repoUrl,
            repoName = repoName,
            pluginPath = rawPath,
            repoBase = base,
            hasSettings = o.optBoolean("hasSettings", false),
            adult = o.optBoolean("adult", false)
        )
    }

    private fun JSONObject.versionText(): String = opt("version")?.toString()?.takeIf { it != "null" }.orEmpty()

    private fun parsePluginArray(
        arr: JSONArray,
        base: String,
        repoUrl: String,
        repoName: String,
        repoAuthor: String
    ): List<MediaPluginInfo> {
        val out = ArrayList<MediaPluginInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            parsePluginEntry(o, base, repoUrl, repoName, repoAuthor)?.let { out.add(it) }
        }
        return out
    }

    private fun parseRepository(context: Context, text: String, finalUrl: String, input: String): Loaded? {
        val t = text.trim().trimStart('\uFEFF')
        val base = finalUrl.substringBefore('?').substringBeforeLast('/')
        val author = inferRepoAuthor(input, base)
        if (t.startsWith("[")) {
            val name = inferRepoName(input, base, null)
            val plugins = parsePluginArray(JSONArray(t), base, finalUrl, name, author)
            val engine = plugins.firstOrNull()?.engine ?: MediaPluginInfo.ENGINE_VEGA
            return Loaded(plugins, if (engine == MediaPluginInfo.ENGINE_VEGA) base else null, name, author, finalUrl, engine)
        }
        if (!t.startsWith("{")) return null
        val o = JSONObject(t)
        val explicitName = o.optString("name", "").takeIf { it.isNotBlank() && !it.equals("null", true) }
        val repoName = inferRepoName(input, base, explicitName)
        val plugins = o.optJSONArray("plugins")
        if (plugins != null) {
            val list = parsePluginArray(plugins, base, finalUrl, repoName, author)
            return Loaded(list, base, repoName, author, finalUrl, MediaPluginInfo.ENGINE_JS)
        }
        return null
    }

    private fun manifestJson(list: List<MediaPluginInfo>): String {
        val arr = JSONArray()
        for (p in list) {
            arr.put(
                JSONObject()
                    .put("value", p.value).put("display_name", p.name).put("version", p.version).put("icon", p.icon)
                    .put("type", p.type).put("engine", p.engine).put("url", p.url).put("hash", p.fileHash)
                    .put("language", p.language).put("description", p.description).put("size", p.size)
                    .put("authors", JSONArray(p.authors))
                    .put("repoUrl", p.repoUrl).put("repoName", p.repoName)
                    .put("pluginPath", p.pluginPath).put("repoBase", p.repoBase)
                    .put("hasSettings", p.hasSettings).put("adult", p.adult)
            )
        }
        return arr.toString()
    }

    // ------------------------------------------------------------------------------------------------------------
    // "viaurax": typing this word (any capitalisation) instead of a link lists only the hand-picked providers below
    // ------------------------------------------------------------------------------------------------------------

    private const val VIAURAX_KEYWORD = "viaurax"
    private const val VIAURAX_VEGA_REPO = "https://github.com/Zenda-Cross/vega-providers.git"
    private val viauraxVegaNames = listOf("HdHub4u", "Kartoons", "MX Player", "VMovies", "MultiStream", "4khdHub", "UHDMovies", "MovieBox Web")

    private fun normalizeName(v: String): String = v.lowercase().filter { it.isLetterOrDigit() }

    /** Fetches the plugins of one repository [input] (link or short name); null when it cannot be reached or has none. */
    private fun fetchRepositoryPlugins(app: Context, input: String): Loaded? {
        for (candidate in candidateUrls(input)) {
            val got = fetchText(app, candidate) ?: continue
            val loaded = try {
                parseRepository(app, got.body, got.finalUrl, input)
            } catch (_: Throwable) {
                null
            }
            if (loaded != null && loaded.plugins.isNotEmpty()) return loaded
        }
        return null
    }

    private fun pickByName(plugins: List<MediaPluginInfo>, wanted: List<String>): List<MediaPluginInfo> {
        val targets = wanted.map { normalizeName(it) }
        val out = ArrayList<MediaPluginInfo>()
        for (t in targets) {
            val hit = plugins.firstOrNull { normalizeName(it.name) == t || normalizeName(it.value) == t }
                ?: plugins.firstOrNull { normalizeName(it.name).contains(t) && normalizeName(it.name).length <= t.length + 4 }
            if (hit != null && out.none { it.value == hit.value }) out.add(hit)
        }
        return out
    }

    private fun loadViauraxSet(app: Context, input: String): Int {
        val repoLoaded = fetchRepositoryPlugins(app, VIAURAX_VEGA_REPO)
            ?: throw IOException("Could not reach the providers. Check your connection")
        val picked = ArrayList<MediaPluginInfo>()
        picked.addAll(pickByName(repoLoaded.plugins, viauraxVegaNames))
        if (picked.isEmpty()) throw IOException("No providers found")
        val repoId = repoIdFor(VIAURAX_KEYWORD, repoLoaded.base.orEmpty())
        val repo = SavedPluginRepo(
            id = repoId,
            input = input.trim(),
            name = "ViauraX Curated",
            author = "Zenda-Cross",
            url = VIAURAX_VEGA_REPO,
            baseUrl = repoLoaded.base.orEmpty(),
            engine = MediaPluginInfo.ENGINE_JS,
            pluginCount = picked.size,
            addedAt = System.currentTimeMillis()
        )
        val existing = getSavedRepos(app).filterNot { it.id == repoId }
        saveReposList(app, listOf(repo) + existing, repoId, picked)
        changes.value++
        return picked.size
    }

    /**
     * Loads the repository [input] (link, Vega short name, or short code) and saves it to the multi-repo list.
     * Returns how many plugins it offers. Throws an [IOException] with a readable message when nothing usable is found.
     */
    suspend fun loadRepository(context: Context, input: String): Int = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val trimmed = input.trim()
        if (trimmed.equals(VIAURAX_KEYWORD, ignoreCase = true)) return@withContext loadViauraxSet(app, trimmed)
        val candidates = candidateUrls(trimmed)
        if (candidates.isEmpty()) throw IOException("Enter a repository link, author name, or code")
        var reached = false
        for (candidate in candidates) {
            val got = fetchText(app, candidate) ?: continue
            reached = true
            val loaded = try {
                parseRepository(app, got.body, got.finalUrl, trimmed)
            } catch (_: Throwable) {
                null
            }
            if (loaded == null || loaded.plugins.isEmpty()) continue
            val unique = LinkedHashMap<String, MediaPluginInfo>()
            for (p in loaded.plugins) unique[p.value] = p
            val list = unique.values.toList()
            val base = loaded.base.orEmpty()
            val repoId = repoIdFor(trimmed, loaded.sourceUrl)
            val repo = SavedPluginRepo(
                id = repoId,
                input = trimmed,
                name = loaded.repoName.ifBlank { inferRepoName(trimmed, base, null) },
                author = loaded.repoAuthor.ifBlank { inferRepoAuthor(trimmed, base) },
                url = loaded.sourceUrl.ifBlank { candidate },
                baseUrl = base,
                engine = loaded.engine,
                pluginCount = list.size,
                addedAt = System.currentTimeMillis()
            )
            val existing = getSavedRepos(app).filterNot { it.id == repoId }
            saveReposList(app, listOf(repo) + existing, repoId, list)
            changes.value++
            return@withContext list.size
        }
        throw IOException(if (reached) "No plugins found at this link" else "Could not reach this link. Check the link or your connection")
    }

    suspend fun refreshRepository(context: Context, repoId: String): Int {
        val repo = getSavedRepos(context).firstOrNull { it.id == repoId } ?: return 0
        return loadRepository(context, repo.input)
    }

    // ------------------------------------------------------------------------------------------------------------
    // Install / update
    // ------------------------------------------------------------------------------------------------------------

    private val vegaModules = listOf("catalog", "posts", "meta", "stream", "episodes", "settings")
    private val vegaRequired = setOf("catalog", "posts")

    private fun installBlocking(context: Context, plugin: MediaPluginInfo) {
        val files = LinkedHashMap<String, ByteArray>()
        val base = plugin.repoBase.ifBlank { repoBase(context).orEmpty() }.ifBlank { throw IOException("Load the repository again") }
        val folderUrl = if (plugin.pluginPath.isNotBlank() && isValidProviderPath(plugin.pluginPath)) {
            "${base.trimEnd('/')}/${plugin.pluginPath.split('/').filter { it.isNotEmpty() }.joinToString("/")}"
        } else {
            "${base.trimEnd('/')}/dist/${plugin.value}"
        }
        for (m in vegaModules) {
            val file = "$m.js"
            try {
                val bytes = fetchBytes(context, "$folderUrl/$file")
                if (bytes[0] == '<'.code.toByte()) throw IOException("Not a script")
                files[file] = bytes
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (m in vegaRequired) throw IOException("Could not download ${plugin.name}: $file")
            }
        }
        val meta = JSONObject()
            .put("value", plugin.value).put("name", plugin.name).put("version", plugin.version).put("icon", plugin.icon)
            .put("type", plugin.type).put("installedAt", System.currentTimeMillis()).put("url", plugin.url).put("hash", plugin.fileHash)
            .put("language", plugin.language).put("description", plugin.description).put("size", plugin.size)
            .put("authors", JSONArray(plugin.authors))
            .put("repoUrl", plugin.repoUrl).put("repoName", plugin.repoName)
            .put("pluginPath", plugin.pluginPath).put("repoBase", plugin.repoBase)
            .put("hasSettings", plugin.hasSettings).put("adult", plugin.adult)

        // everything is downloaded: only now the old copy is replaced (a failed update leaves the working one in place)
        val tmp = File(root(context), ".tmp_" + safeName(plugin.value))
        tmp.deleteRecursively()
        tmp.mkdirs()
        for ((name, bytes) in files) File(tmp, name).writeBytes(bytes)
        File(tmp, "meta.json").writeText(meta.toString())

        PluginJsEngine.invalidate(plugin.value)
        val dest = dirFor(context, plugin.value)
        dest.deleteRecursively()
        if (!tmp.renameTo(dest)) {
            tmp.copyRecursively(dest, true)
            tmp.deleteRecursively()
        }
        MediaProviderRepository.clear(plugin.value)
        changes.value++
    }

    /** Downloads and installs (or updates) [plugin] in the background; [onDone] runs on the main thread (null = success). */
    fun installAsync(context: Context, plugin: MediaPluginInfo, onDone: (Throwable?) -> Unit = {}) {
        val app = context.applicationContext
        if (plugin.value in busy.value) return
        busy.update { it + plugin.value }
        installScope.launch {
            val err: Throwable? = try {
                installGate.withPermit { installBlocking(app, plugin) }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                t
            } finally {
                busy.update { it - plugin.value }
            }
            mainHandler.post { onDone(err) }
        }
    }

    /** Installs / updates every plugin of [plugins] (three at a time). [onDone] gets the number of successes and failures. */
    fun installAllAsync(context: Context, plugins: List<MediaPluginInfo>, onDone: (ok: Int, failed: Int) -> Unit = { _, _ -> }) {
        val app = context.applicationContext
        val todo = plugins.filter { it.value !in busy.value }
        if (todo.isEmpty()) {
            onDone(0, 0)
            return
        }
        busy.update { it + todo.map { p -> p.value } }
        installScope.launch {
            val results = todo.map { p ->
                async {
                    try {
                        installGate.withPermit { installBlocking(app, p) }
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        false
                    } finally {
                        busy.update { it - p.value }
                    }
                }
            }.awaitAll()
            mainHandler.post { onDone(results.count { it }, results.count { !it }) }
        }
    }

    /**
     * A repository's icon link made loadable: CloudStream's "%size%" placeholder is filled in, "//host/..." gets a scheme and
     * http links are upgraded to https (the image loader does not follow an http -> https redirect, so those logos stayed empty).
     */
    internal fun cleanIconUrl(raw: String?): String {
        var u = raw?.trim().orEmpty()
        if (u.isEmpty() || u.equals("null", true)) return ""
        u = u.replace("%size%", "128").replace("{size}", "128").replace("\$size", "128")
        if (u.startsWith("//")) u = "https:$u"
        if (u.startsWith("http://", true)) u = "https://" + u.substring(7)
        return u
    }

    /** The name a repository lists, unchanged. Only when it lists none, the internal class name is shown without its "Provider" suffix. */
    internal fun cleanName(name: String?, internal: String): String {
        val n = name?.trim().orEmpty()
        if (n.isNotEmpty() && !n.equals("null", true)) return n
        val stripped = internal.removeSuffix("Provider").removeSuffix("provider").trim()
        return stripped.ifBlank { internal }
    }

    private fun parseManifest(text: String): List<MediaPluginInfo> {
        val arr = JSONArray(text)
        val out = ArrayList<MediaPluginInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("disabled", false)) continue
            val value = o.optString("value", "")
            if (value.isBlank()) continue
            val engine = MediaPluginInfo.ENGINE_JS
            out.add(
                MediaPluginInfo(
                    value = value,
                    name = o.optString("display_name", value),
                    version = o.optString("version", ""),
                    icon = cleanIconUrl(o.optString("icon", "")),
                    type = o.optString("type", ""),
                    engine = engine,
                    url = o.optString("url", ""),
                    fileHash = o.optString("hash", ""),
                    language = o.optString("language", ""),
                    description = o.optString("description", ""),
                    size = o.optLong("size", 0L),
                    authors = jsonStringList(o.optJSONArray("authors")),
                    repoUrl = o.optString("repoUrl", ""),
                    repoName = o.optString("repoName", ""),
                    pluginPath = o.optString("pluginPath", ""),
                    repoBase = o.optString("repoBase", ""),
                    hasSettings = o.optBoolean("hasSettings", false),
                    adult = o.optBoolean("adult", false)
                )
            )
        }
        return out
    }
}
