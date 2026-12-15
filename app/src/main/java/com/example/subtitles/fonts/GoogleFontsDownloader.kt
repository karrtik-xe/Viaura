package com.example.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import com.example.util.MkvManagerEngine
import com.example.util.MkvTrackType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Automatic Google Fonts support for ASS/SSA subtitles.
 *
 * 1. The fonts a subtitle script really uses (styles that are used by dialogue lines + inline
 *    `\fn` overrides, including bold / italic flags) are identified.
 * 2. Fonts that nobody provides (not the video / subtitle, not the sub_fonts folder, not the
 *    device) are looked up on Google Fonts and downloaded when the device is online.
 * 3. Downloaded fonts are kept in a persistent store (filesDir/google_fonts) and copied into the
 *    libass fonts folder (sub_fonts, which lives in the cache and can be wiped by Android).
 *    Fonts that were downloaded earlier are therefore used even when the device is offline.
 * 4. If a font is neither downloaded nor reachable, nothing changes: the existing fallback to
 *    the user's selected font / bundled default font keeps working.
 *
 * Nothing here blocks playback: downloads run on a background scope and listeners are told when
 * new fonts arrived so the player can reload the subtitle.
 */
object GoogleFontsManager {

    private const val TAG = "GoogleFontsManager"
    private const val STORE_DIR_NAME = "google_fonts"
    private const val PREFS_NAME = "viaura_google_fonts"
    private const val FILE_PREFIX = "gf_"
    private const val CSS_ENDPOINT = "https://fonts.googleapis.com/css2"
    private const val CATALOG_URL = "https://fonts.google.com/metadata/fonts"
    private const val CATALOG_FILE = "catalog.json"
    private const val CATALOG_TTL_MS = 7L * 24 * 60 * 60 * 1000L
    private const val ALIAS_PREFS_NAME = "viaura_google_fonts_aliases"

    // An old Android WebKit user agent makes the Google Fonts CSS API answer with plain .ttf files
    // (newer agents get woff2, which libass/FreeType in Xe cannot always load).
    private const val TTF_USER_AGENT =
        "Mozilla/5.0 (Linux; U; Android 4.0.3; ko-kr; LG-L160L Build/IML74K) " +
            "AppleWebkit/534.30 (KHTML, like Gecko) Version/4.0 Mobile Safari/534.30"

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val MAX_FONT_BYTES = 40L * 1024 * 1024
    private const val MISSING_TTL_MS = 14L * 24 * 60 * 60 * 1000 // "not a Google font" is remembered
    private const val RETRY_COOLDOWN_MS = 90_000L // network trouble: do not hammer the server
    private const val MAX_FAMILIES_PER_RUN = 12

    private val GENERIC_FAMILIES = setOf(
        "sans-serif", "serif", "monospace", "cursive", "fantasy", "system-ui", "default", "sans", "system"
    )

    data class FontRequest(val family: String, val bold: Boolean, val italic: Boolean) {
        val variant: String
            get() = when {
                bold && italic -> "bolditalic"
                bold -> "bold"
                italic -> "italic"
                else -> "regular"
            }
        val key: String get() = family.lowercase(Locale.ROOT) + "|" + variant
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val retryAfter = ConcurrentHashMap<String, Long>()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    /** Called (on a background thread) after new Google fonts were placed into the fonts folder. */
    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    /** A font became available outside the Google-font cache (e.g. Noto downloaded for a script): reload subtitles. */
    fun notifyFontsChanged() = notifyListeners()

    private fun notifyListeners() {
        for (l in listeners) {
            try { l() } catch (_: Throwable) {}
        }
    }

    // ---------------------------------------------------------------------------------------
    // 1. Which fonts does the subtitle use?
    // ---------------------------------------------------------------------------------------

    /**
     * Reads the font families of an ASS/SSA script. Only styles that dialogue lines really use are
     * considered (all styles when the script has no dialogue yet), plus every inline `\fn`.
     */
    fun collectFontRequests(assContent: String): LinkedHashSet<FontRequest> {
        val result = LinkedHashSet<FontRequest>()
        if (assContent.isBlank()) return result

        class StyleFont(val name: String, val family: String, val bold: Boolean, val italic: Boolean)

        val styles = ArrayList<StyleFont>()
        val usedStyles = HashSet<String>()
        var section = ""
        var styleFormat = emptyList<String>()
        var eventFormat = emptyList<String>()

        fun flag(value: String?): Boolean {
            val v = value?.trim() ?: return false
            return v == "-1" || v == "1"
        }

        for (rawLine in assContent.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("[")) {
                section = line.lowercase(Locale.ROOT)
                continue
            }
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1)

            when {
                section.startsWith("[v4") && section.contains("styles") -> {
                    if (key == "format") {
                        styleFormat = value.split(",").map { it.trim().lowercase(Locale.ROOT) }
                    } else if (key == "style") {
                        val parts = value.split(",")
                        val nameIdx = styleFormat.indexOf("name").takeIf { it >= 0 } ?: 0
                        val fontIdx = styleFormat.indexOf("fontname").takeIf { it >= 0 } ?: 1
                        val boldIdx = styleFormat.indexOf("bold")
                        val italicIdx = styleFormat.indexOf("italic")
                        if (fontIdx in parts.indices && nameIdx in parts.indices) {
                            val family = cleanFamily(parts[fontIdx])
                            if (family != null) {
                                styles.add(
                                    StyleFont(
                                        name = parts[nameIdx].trim().removePrefix("*").lowercase(Locale.ROOT),
                                        family = family,
                                        bold = boldIdx in parts.indices && flag(parts[boldIdx]),
                                        italic = italicIdx in parts.indices && flag(parts[italicIdx])
                                    )
                                )
                            }
                        }
                    }
                }
                section == "[events]" -> {
                    if (key == "format") {
                        eventFormat = value.split(",").map { it.trim().lowercase(Locale.ROOT) }
                    } else if (key == "dialogue") {
                        val styleIdx = eventFormat.indexOf("style").takeIf { it >= 0 } ?: 3
                        val fields = (eventFormat.size.takeIf { it > 0 } ?: 10)
                        val parts = value.split(",", limit = fields)
                        if (styleIdx in parts.indices) {
                            usedStyles.add(parts[styleIdx].trim().removePrefix("*").lowercase(Locale.ROOT))
                        }
                    }
                }
            }
        }

        val relevant = if (usedStyles.isEmpty()) styles else styles.filter { it.name in usedStyles }
        for (s in relevant) result.add(FontRequest(s.family, s.bold, s.italic))

        // Inline \fn overrides (regular weight; the base style decides bold / italic for libass).
        if (assContent.contains("\\fn")) {
            val fnPattern = Regex("\\\\fn([^\\\\}]+)")
            for (m in fnPattern.findAll(assContent)) {
                val family = cleanFamily(m.groupValues[1]) ?: continue
                result.add(FontRequest(family, bold = false, italic = false))
            }
        }
        return result
    }

    private fun cleanFamily(raw: String): String? {
        val name = raw.trim().removePrefix("@").trim()
        if (name.isEmpty() || name.length > 80) return null
        val lower = name.lowercase(Locale.ROOT)
        if (lower in GENERIC_FAMILIES) return null
        if (lower == SubtitleFontManager.BUNDLED_FALLBACK_FONT_FAMILY.lowercase(Locale.ROOT)) return null
        // Font names are plain text; anything else is a broken tag, not a font.
        if (name.any { it.isISOControl() || it == '{' || it == '}' || it == '/' }) return null
        return name
    }

    // ---------------------------------------------------------------------------------------
    // 2. Install from cache / download
    // ---------------------------------------------------------------------------------------

    private fun storeDir(context: Context): File =
        File(context.applicationContext.filesDir, STORE_DIR_NAME).apply { mkdirs() }

    internal fun googleFontsDir(context: Context): File = storeDir(context)

    private fun safeName(family: String): String =
        family.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifEmpty { "font" }

    private fun fileName(req: FontRequest): String = FILE_PREFIX + safeName(req.family) + "_" + req.variant + ".ttf"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun isKnownMissing(context: Context, req: FontRequest): Boolean {
        val at = prefs(context).getLong("missing|" + req.key, 0L)
        return at > 0L && System.currentTimeMillis() - at < MISSING_TTL_MS
    }

    private fun markMissing(context: Context, req: FontRequest) {
        prefs(context).edit().putLong("missing|" + req.key, System.currentTimeMillis()).apply()
    }

    @Volatile private var catalogCache: Map<String, String>? = null

    private fun normalizeCatalogKey(name: String): String =
        name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")

    internal fun recordFontAlias(context: Context, requested: String, resolved: String) {
        val reqClean = requested.trim()
        val resClean = resolved.trim()
        if (reqClean.isBlank() || resClean.isBlank() || reqClean.equals(resClean, ignoreCase = true)) return
        context.applicationContext.getSharedPreferences(ALIAS_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(reqClean, resClean).apply()
    }

    internal fun getFontAliases(context: Context): Map<String, String> {
        return try {
            val all = context.applicationContext.getSharedPreferences(ALIAS_PREFS_NAME, Context.MODE_PRIVATE).all
            all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        } catch (_: Throwable) { emptyMap() }
    }

    private fun loadOrFetchCatalog(context: Context): Map<String, String> {
        catalogCache?.let { if (it.isNotEmpty()) return it }
        val file = File(storeDir(context), CATALOG_FILE)
        val fresh = file.isFile && (System.currentTimeMillis() - file.lastModified()) < CATALOG_TTL_MS && file.length() > 128L
        val rawText = if (fresh) {
            try { file.readText(Charsets.UTF_8) } catch (_: Throwable) { "" }
        } else if (isOnline(context)) {
            try {
                val conn = openConnection(CATALOG_URL)
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    conn.disconnect()
                    val cleanBody = body.removePrefix(")]}'").trimStart()
                    if (cleanBody.startsWith("{")) {
                        val tmp = File(file.parentFile, "$CATALOG_FILE.tmp")
                        tmp.writeText(cleanBody, Charsets.UTF_8)
                        tmp.renameTo(file)
                    }
                    cleanBody
                } else {
                    conn.disconnect()
                    if (file.isFile) file.readText(Charsets.UTF_8) else ""
                }
            } catch (_: Throwable) {
                if (file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("") else ""
            }
        } else if (file.isFile) {
            runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        } else ""

        if (rawText.isBlank()) return emptyMap()
        return try {
            val clean = rawText.removePrefix(")]}'").trimStart()
            val arr = JSONObject(clean).optJSONArray("familyMetadataList") ?: return emptyMap()
            val map = LinkedHashMap<String, String>(arr.length())
            for (i in 0 until arr.length()) {
                val fam = arr.optJSONObject(i)?.optString("family").orEmpty().trim()
                if (fam.isNotBlank()) map.putIfAbsent(normalizeCatalogKey(fam), fam)
            }
            catalogCache = map
            map
        } catch (_: Throwable) { emptyMap() }
    }

    private fun splitCamelCase(name: String): String = name
        .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        .replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1 $2")
        .replace(Regex("[_\\-]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun resolveGoogleFontCandidates(context: Context, requestedFamily: String): List<String> {
        val raw = requestedFamily.trim()
        if (raw.isBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        out.add(raw)

        val styleSuffix = Regex(
            "(?i)[-\\s_]*(thin|extralight|extra[-\\s]?light|light|regular|normal|book|medium|semibold|semi[-\\s]?bold|demibold|bold|extrabold|extra[-\\s]?bold|black|heavy|italic|oblique|narrow|condensed|expanded|mt|ps|std|pro|lt)$"
        )
        var stripped = raw
        repeat(4) {
            val next = stripped.replace(styleSuffix, "").trim(' ', '-', '_')
            if (next.isNotBlank() && next != stripped) {
                out.add(next)
                stripped = next
            }
        }
        listOf(raw, stripped).forEach { item ->
            val split = splitCamelCase(item)
            if (split.isNotBlank()) out.add(split)
        }

        val catalog = loadOrFetchCatalog(context)
        if (catalog.isNotEmpty()) {
            for (cand in out.toList()) {
                val norm = normalizeCatalogKey(cand)
                catalog[norm]?.let { out.add(it) }
            }
            if (out.none { normalizeCatalogKey(it) in catalog }) {
                val baseNorm = normalizeCatalogKey(stripped.ifBlank { raw })
                if (baseNorm.length >= 4) {
                    catalog.entries
                        .filter { it.key.startsWith(baseNorm) || baseNorm.startsWith(it.key) }
                        .minByOrNull { kotlin.math.abs(it.key.length - baseNorm.length) }
                        ?.let { out.add(it.value) }
                }
            }
        }
        return out.toList()
    }

    fun isOnline(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            false
        }
    }

    private fun isProvidedElsewhere(context: Context, family: String): Boolean {
        return try {
            SubtitleFontManager.isSuppliedByCurrentVideo(context, family) ||
                SubtitleFontManager.isFontAvailable(context, family)
        } catch (_: Throwable) {
            false
        }
    }

    /** 0 = not in the store, 1 = already in the fonts folder, 2 = copied into it just now. */
    private fun installFromStore(context: Context, req: FontRequest, fontsDir: File): Int {
        val name = fileName(req)
        val dest = File(fontsDir, name)
        if (dest.isFile && dest.length() > 0L) return 1
        val src = File(storeDir(context), name)
        if (!src.isFile || src.length() <= 0L) return 0
        return try {
            fontsDir.mkdirs()
            src.copyTo(dest, overwrite = true)
            2
        } catch (e: Exception) {
            Log.w(TAG, "Could not install cached font ${req.family}", e)
            0
        }
    }

    /**
     * Makes the Google fonts of [assContent] available to libass.
     *
     * Fonts that were downloaded before are copied into [fontsDir] right away (synchronously, so
     * the caller can judge availability afterwards). Missing fonts are downloaded in the
     * background when the device is online; listeners are notified once they are in place.
     */
    fun ensureForScript(context: Context, assContent: String, fontsDir: File) {
        if (assContent.isBlank()) return
        val requests = try { collectFontRequests(assContent) } catch (_: Throwable) { return }
        ensureRequests(context, requests, fontsDir, notifyForCached = false)
    }

    /**
     * Embedded MKV/MKA/WebM subtitle tracks are rendered by libass directly, so their scripts are read
     * here (in the background) and the fonts they use are prepared the same way.
     */
    fun ensureForMkv(context: Context, videoPath: String, fontsDir: File) {
        val isContentUri = videoPath.startsWith("content://", ignoreCase = true)
        val mkvExts = setOf("mkv", "mka", "webm")
        val uri: Uri = if (isContentUri) {
            val parsed = Uri.parse(videoPath)
            val pathExt = parsed.lastPathSegment?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)
            val displayExt = if (pathExt in mkvExts) pathExt else {
                try {
                    context.contentResolver.query(parsed, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0)?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) else null
                    }
                } catch (_: Throwable) { null }
            }
            if (displayExt !in mkvExts) return
            parsed
        } else {
            val file = File(videoPath)
            if (!file.isFile || file.extension.lowercase(Locale.ROOT) !in mkvExts) return
            Uri.fromFile(file)
        }
        val app = context.applicationContext
        scope.launch {
            try {
                // Let the first frames start cleanly before parsing embedded subtitle tracks in background.
                kotlinx.coroutines.delay(400L)
                val (_, tracks, _) = MkvManagerEngine.parseMkvFile(app, uri)
                // Only the start of the file is sampled: reading every block of a multi-GB video here (once per subtitle track)
                // competed with playback for the storage and stalled high-bitrate videos.
                val sampleBytes = 256L * 1024L * 1024L
                val requests = LinkedHashSet<FontRequest>()
                var linkedScriptFont = false
                tracks.filter {
                    it.trackType == MkvTrackType.SUBTITLE &&
                        (it.codecId.startsWith("S_TEXT", ignoreCase = true) ||
                            it.codecId.contains("ASS", ignoreCase = true) || it.codecId.contains("SSA", ignoreCase = true))
                }.take(6).forEach { track ->
                    val text = MkvManagerEngine.extractSubtitleTrackToString(app, uri, track, sampleBytes)
                    if (text.isNotBlank()) {
                        if (track.codecId.contains("ASS", ignoreCase = true) || track.codecId.contains("SSA", ignoreCase = true)) {
                            requests.addAll(collectFontRequests(text))
                        }
                        // Any text format (ASS, SSA, SRT, WebVTT ...): a font for every script in it.
                        if (SubtitleFontManager.linkFontsForEmbeddedText(app, text)) linkedScriptFont = true
                    }
                }
                if (requests.isNotEmpty()) ensureRequests(app, requests, fontsDir, notifyForCached = true)
                if (linkedScriptFont) {
                    SubtitleFontManager.writeFontconfigConfig(app)
                    notifyListeners()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Could not read fonts of embedded subtitles", t)
            }
        }
    }

    /**
     * Installs or downloads a Google Noto fallback font for a missing script/range.
     * Cached files are reused immediately offline; network downloads happen once on [Dispatchers.IO].
     */
    internal fun ensureNotoFallback(
        context: Context,
        compactFamily: String,
        googleDisplayName: String,
        subFontsFile: File,
        cp: Int,
        onInstalled: () -> Unit
    ) {
        if (subFontsFile.isFile && subFontsFile.length() > 1024L) return
        val app = context.applicationContext
        val storeFile = File(storeDir(app), "${FILE_PREFIX}${safeName(compactFamily)}_fallback.ttf")
        if (looksLikeFont(storeFile)) {
            try {
                subFontsFile.parentFile?.mkdirs()
                storeFile.copyTo(subFontsFile, overwrite = true)
                SubtitleFontManager.writeFontconfigConfig(app)
                onInstalled()
                return
            } catch (_: Throwable) {}
        }
        if (!isOnline(app)) return
        val lockKey = "fb|$compactFamily"
        val now = System.currentTimeMillis()
        retryAfter[lockKey]?.let { if (now < it) return }
        if (!inFlight.add(lockKey)) return
        scope.launch {
            try {
                val cssReq = FontRequest(googleDisplayName, bold = false, italic = false)
                val urls = ArrayList<String>(3)
                try {
                    val cssConn = openConnection(cssUrl(cssReq))
                    if (cssConn.responseCode in 200..299) {
                        val css = cssConn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                        parseFontUrlFromCss(css)?.let { urls.add(it) }
                    }
                    cssConn.disconnect()
                } catch (_: Throwable) {}
                urls.add("https://raw.githubusercontent.com/notofonts/notofonts.github.io/main/fonts/$compactFamily/hinted/ttf/$compactFamily-Regular.ttf")
                if (compactFamily == "NotoColorEmoji") {
                    urls.add("https://raw.githubusercontent.com/googlefonts/noto-emoji/main/fonts/NotoColorEmoji.ttf")
                }

                var saved = false
                for (fontUrl in urls) {
                    val tmp = File(app.cacheDir, "${safeName(compactFamily)}.fb.part")
                    try {
                        val conn = openConnection(fontUrl)
                        if (conn.responseCode !in 200..299) {
                            conn.disconnect()
                            continue
                        }
                        var total = 0L
                        conn.inputStream.use { input ->
                            tmp.outputStream().use { out ->
                                val buf = ByteArray(32 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > MAX_FONT_BYTES) throw java.io.IOException("font too large")
                                    out.write(buf, 0, n)
                                }
                            }
                        }
                        conn.disconnect()
                        val validFace = looksLikeFont(tmp) &&
                            SubtitleFontManager.readFaceNames(tmp, 0) != null &&
                            (compactFamily == "NotoColorEmoji" ||
                                SubtitleFontManager.coverageOfFace(tmp, 0)?.covers(cp) == true)
                        if (!validFace) {
                            tmp.delete()
                            continue
                        }
                        storeFile.parentFile?.mkdirs()
                        tmp.copyTo(storeFile, overwrite = true)
                        subFontsFile.parentFile?.mkdirs()
                        if (subFontsFile.exists()) subFontsFile.delete()
                        if (!tmp.renameTo(subFontsFile)) {
                            tmp.copyTo(subFontsFile, overwrite = true)
                            tmp.delete()
                        }
                        saved = true
                        break
                    } catch (_: Throwable) {
                        tmp.delete()
                    }
                }
                if (saved) {
                    SubtitleFontManager.writeFontconfigConfig(app)
                    Log.i(TAG, "Installed Noto fallback $googleDisplayName ($compactFamily) for U+${Integer.toHexString(cp)}")
                    onInstalled()
                } else {
                    retryAfter[lockKey] = System.currentTimeMillis() + RETRY_COOLDOWN_MS
                }
            } catch (t: Throwable) {
                retryAfter[lockKey] = System.currentTimeMillis() + RETRY_COOLDOWN_MS
                Log.w(TAG, "Noto fallback download failed: $compactFamily", t)
            } finally {
                inFlight.remove(lockKey)
            }
        }
    }

    private fun ensureRequests(
        context: Context,
        requests: Collection<FontRequest>,
        fontsDir: File,
        notifyForCached: Boolean
    ) {
        if (requests.isEmpty()) return
        val app = context.applicationContext
        val families = requests.map { it.family }.distinct().take(MAX_FAMILIES_PER_RUN)

        var installedNow = 0
        val work = ArrayList<FontRequest>()
        for (family in families) {
            val regular = FontRequest(family, bold = false, italic = false)
            val wanted = LinkedHashSet<FontRequest>()
            wanted.add(regular)
            requests.filter { it.family == family }.forEach { wanted.add(it) }

            val regularState = installFromStore(app, regular, fontsDir)
            if (regularState == 2) installedNow++
            // A family that is already provided by the video / device is left alone.
            if (regularState == 0 && isProvidedElsewhere(app, family)) continue

            for (req in wanted) {
                if (req == regular) {
                    if (regularState == 0 && !isKnownMissing(app, req)) work.add(req)
                    continue
                }
                if (regularState == 0 && isKnownMissing(app, regular)) continue
                when (installFromStore(app, req, fontsDir)) {
                    2 -> installedNow++
                    1 -> {}
                    else -> if (!isKnownMissing(app, req)) work.add(req)
                }
            }
        }

        if (work.isEmpty() || !isOnline(app)) {
            if (notifyForCached && installedNow > 0) {
                SubtitleFontManager.writeFontconfigConfig(app)
                notifyListeners()
            }
            return
        }

        scope.launch {
            var changed = if (notifyForCached) installedNow else 0
            for (req in work) {
                val key = req.key
                if (!inFlight.add(key)) continue
                try {
                    if (req.variant != "regular") {
                        // Bold / italic faces only make sense next to a downloaded regular face.
                        val regularFile = File(storeDir(app), fileName(FontRequest(req.family, false, false)))
                        if (!regularFile.isFile) continue
                    }
                    if (download(app, req, fontsDir)) changed++
                } finally {
                    inFlight.remove(key)
                }
            }
            if (changed > 0) {
                SubtitleFontManager.writeFontconfigConfig(app)
                notifyListeners()
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // 3. Google Fonts CSS API + file download
    // ---------------------------------------------------------------------------------------

    private fun cssUrl(req: FontRequest): String {
        val family = URLEncoder.encode(req.family, "UTF-8") // spaces become '+'
        val axis = when (req.variant) {
            "bold" -> ":wght@700"
            "italic" -> ":ital@1"
            "bolditalic" -> ":ital,wght@1,700"
            else -> ""
        }
        return "$CSS_ENDPOINT?family=$family$axis&display=swap"
    }

    /** `src: url(https://fonts.gstatic.com/....ttf) format('truetype')` -> the file URL. */
    fun parseFontUrlFromCss(css: String): String? {
        val m = Regex("url\\(([^)]+)\\)\\s*format\\(\\s*['\"]?(?:truetype|opentype)['\"]?\\s*\\)")
            .find(css) ?: return null
        val url = m.groupValues[1].trim().trim('\'', '"')
        return url.takeIf { it.startsWith("https://") }
    }

    private fun download(context: Context, req: FontRequest, fontsDir: File): Boolean {
        val key = req.key
        val now = System.currentTimeMillis()
        retryAfter[key]?.let { if (now < it) return false }
        try {
            val candidates = resolveGoogleFontCandidates(context, req.family)
            var allMissing = true
            var resolvedFamily: String? = null
            var fontUrl: String? = null

            for (candidate in candidates) {
                val probes = if (req.variant != "regular") {
                    listOf(req.copy(family = candidate), FontRequest(candidate, bold = false, italic = false))
                } else {
                    listOf(req.copy(family = candidate))
                }
                for (probe in probes) {
                    val cssConn = openConnection(cssUrl(probe))
                    val code = cssConn.responseCode
                    if (code == 400 || code == 404) {
                        cssConn.disconnect()
                        continue
                    }
                    allMissing = false
                    if (code !in 200..299) {
                        cssConn.disconnect()
                        continue
                    }
                    val css = cssConn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    cssConn.disconnect()
                    val parsed = parseFontUrlFromCss(css)
                    if (parsed != null) {
                        fontUrl = parsed
                        resolvedFamily = candidate
                        break
                    }
                }
                if (fontUrl != null) break
            }

            if (fontUrl == null) {
                if (allMissing) markMissing(context, req) else retryAfter[key] = now + RETRY_COOLDOWN_MS
                return false
            }

            val store = storeDir(context)
            val target = File(store, fileName(req))
            val tmp = File(store, target.name + ".part")
            val fontConn = openConnection(fontUrl)
            if (fontConn.responseCode !in 200..299) {
                fontConn.disconnect()
                retryAfter[key] = now + RETRY_COOLDOWN_MS
                return false
            }
            var total = 0L
            fontConn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_FONT_BYTES) throw java.io.IOException("font too large")
                        out.write(buf, 0, n)
                    }
                }
            }
            fontConn.disconnect()
            if (!looksLikeFont(tmp)) {
                tmp.delete()
                retryAfter[key] = now + RETRY_COOLDOWN_MS
                return false
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            resolvedFamily?.let { matched ->
                if (!matched.equals(req.family, ignoreCase = true)) {
                    recordFontAlias(context, req.family, matched)
                }
                SubtitleFontManager.readFaceNames(target, 0)?.let { names ->
                    val actualFam = (names.first ?: names.second).orEmpty()
                    if (actualFam.isNotBlank() && !actualFam.equals(req.family, ignoreCase = true)) {
                        recordFontAlias(context, req.family, actualFam)
                    }
                }
            }
            val installed = installFromStore(context, req, fontsDir) != 0
            if (installed) Log.i(TAG, "Downloaded Google font ${req.family} (${resolvedFamily ?: req.family}, ${req.variant})")
            return installed
        } catch (e: Exception) {
            Log.w(TAG, "Google font download failed for ${req.family}: ${e.message}")
            retryAfter[key] = now + RETRY_COOLDOWN_MS
            return false
        }
    }

    private fun openConnection(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", TTF_USER_AGENT)
        return conn
    }

    private fun looksLikeFont(file: File): Boolean {
        if (!file.isFile || file.length() < 1024L) return false
        val head = ByteArray(4)
        file.inputStream().use { if (it.read(head) < 4) return false }
        val tag = String(head, Charsets.ISO_8859_1)
        return (head[0] == 0.toByte() && head[1] == 1.toByte() && head[2] == 0.toByte() && head[3] == 0.toByte()) ||
            tag == "OTTO" || tag == "true" || tag == "ttcf"
    }
}
