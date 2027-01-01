package com.example.subtitles.generate

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Downloadable tinyasr speech model catalog, version resolver, local storage manager,
 * and audio-track language code mapper.
 * Feature: Generate Subtitles (On-Device ASR). Entry point: SubtitleGenerateSection & TinyAsrSubtitleGenerator.
 * Documented in: brain/categories/subtitles.md.
 */
data class TinyAsrCatalogEntry(
    val languages: List<String>,
    val modelUrl: String,
    val version: Int
) {
    val fileNameGz: String
        get() = modelUrl.substringAfterLast('/').ifBlank { "model.tzf.gz" }

    val unpackedFileName: String
        get() = fileNameGz.removeSuffix(".gz")

    val isHelper: Boolean
        get() = languages.size == 1 && languages[0].lowercase(Locale.ROOT) in TinyAsrModelCatalog.HELPER_CODES
}

data class TinyAsrLanguageOption(
    val code: String,
    val displayName: String,
    val packFileName: String,
    val modelUrl: String,
    val version: Int,
    val estimatedMb: Double,
    val sharedLanguageNames: List<String>
)

object TinyAsrModelCatalog {
    const val MODELS_JSON_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json"
    const val CODE_VAD = "silero-vad"
    const val CODE_LID = "tinylid"
    const val CODE_PAR = "tinypar"
    internal val HELPER_CODES = setOf(CODE_VAD, CODE_LID, CODE_PAR)

    private const val PREFS_NAME = "viaura_tinyasr_models"
    private const val KEY_CATALOG_JSON = "cached_models_json"
    private const val KEY_SAVED_META = "saved_pack_meta_json"

    private fun modelsDir(context: Context): File =
        File(context.filesDir, "tinyasr/models").apply { mkdirs() }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun unpackedFile(context: Context, unpackedFileName: String): File =
        File(modelsDir(context), unpackedFileName)

    fun isPackDownloaded(context: Context, unpackedFileName: String): Boolean {
        val f = unpackedFile(context, unpackedFileName)
        return f.isFile && f.length() > 1024L
    }

    fun getPackSizeBytes(context: Context, unpackedFileName: String): Long =
        unpackedFile(context, unpackedFileName).takeIf { it.isFile }?.length() ?: 0L

    fun deletePack(context: Context, unpackedFileName: String): Boolean {
        val f = unpackedFile(context, unpackedFileName)
        val ok = if (f.exists()) f.delete() else true
        val meta = loadSavedMeta(context)
        meta.remove(unpackedFileName)
        prefs(context).edit().putString(KEY_SAVED_META, meta.toString()).apply()
        return ok
    }

    private fun loadSavedMeta(context: Context): JSONObject {
        val raw = prefs(context).getString(KEY_SAVED_META, null) ?: return JSONObject()
        return try { JSONObject(raw) } catch (_: Throwable) { JSONObject() }
    }

    private fun savePackMeta(context: Context, unpackedFileName: String, url: String, version: Int) {
        val meta = loadSavedMeta(context)
        meta.put(unpackedFileName, JSONObject().apply {
            put("url", url)
            put("version", version)
        })
        prefs(context).edit().putString(KEY_SAVED_META, meta.toString()).apply()
    }

    suspend fun loadEntries(context: Context, forceRefresh: Boolean = false): List<TinyAsrCatalogEntry> =
        withContext(Dispatchers.IO) {
            val cached = prefs(context).getString(KEY_CATALOG_JSON, null)
            val jsonStr = if (!forceRefresh && !cached.isNullOrBlank()) {
                cached
            } else {
                fetchUrlText(MODELS_JSON_URL)?.also {
                    prefs(context).edit().putString(KEY_CATALOG_JSON, it).apply()
                } ?: cached
            }
            val parsed = jsonStr?.let(::parseCatalogJson).orEmpty()
            if (parsed.isNotEmpty()) parsed else fallbackEntries()
        }

    fun resolveByCode(entries: List<TinyAsrCatalogEntry>, libVersion: Int): Map<String, TinyAsrCatalogEntry> {
        val best = LinkedHashMap<String, TinyAsrCatalogEntry>()
        val bestVer = HashMap<String, Int>()
        for (e in entries) {
            if (e.version > libVersion) continue
            for (rawCode in e.languages) {
                val key = normalizeCode(rawCode)
                val prevVer = bestVer[key]
                if (prevVer == null || e.version > prevVer) {
                    best[key] = e
                    bestVer[key] = e.version
                }
            }
        }
        return best
    }

    fun buildLanguageOptions(
        entries: List<TinyAsrCatalogEntry>,
        libVersion: Int = TinyAsrNative.safeVersion()
    ): List<TinyAsrLanguageOption> {
        val resolved = resolveByCode(entries, libVersion)
        val seenBases = LinkedHashSet<String>()
        val result = ArrayList<TinyAsrLanguageOption>()
        for ((normCode, entry) in resolved) {
            if (entry.isHelper || normCode in HELPER_CODES) continue
            // Offer the primary code for each language, keeping script variants like hi-Deva visible when distinct
            val canonicalCode = entry.languages.firstOrNull { normalizeCode(it) == normCode } ?: normCode
            val dedupeKey = if (canonicalCode.equals("hi-Deva", true) || canonicalCode.equals("mr-Deva", true) ||
                canonicalCode.equals("zh-Hant", true) || canonicalCode.equals("ja-Hira", true) ||
                canonicalCode.equals("ja-Kana", true)
            ) {
                canonicalCode.lowercase(Locale.ROOT)
            } else {
                canonicalCode.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
            }
            if (!seenBases.add(dedupeKey)) continue

            val shared = entry.languages
                .map { formatCodeDisplayName(it) }
                .distinct()
            result.add(
                TinyAsrLanguageOption(
                    code = canonicalCode,
                    displayName = formatCodeDisplayName(canonicalCode),
                    packFileName = entry.unpackedFileName,
                    modelUrl = entry.modelUrl,
                    version = entry.version,
                    estimatedMb = estimateSizeMb(entry.unpackedFileName),
                    sharedLanguageNames = shared
                )
            )
        }
        return result.sortedWith(
            compareBy(
                { priorityIndex(it.code) },
                { it.displayName.lowercase(Locale.ROOT) }
            )
        )
    }

    private fun priorityIndex(code: String): Int = when (code.lowercase(Locale.ROOT)) {
        "ja" -> 0
        "hi" -> 1
        "hi-deva" -> 2
        "en" -> 3
        "ko" -> 4
        "zh-hans" -> 5
        "es" -> 6
        "fr" -> 7
        "de" -> 8
        "mr" -> 9
        "ur" -> 10
        "bn" -> 11
        "ta" -> 12
        "te" -> 13
        else -> 50
    }

    fun getDownloadedLanguageCodes(
        context: Context,
        entries: List<TinyAsrCatalogEntry>,
        libVersion: Int = TinyAsrNative.safeVersion()
    ): List<String> {
        val resolved = resolveByCode(entries, libVersion)
        val out = LinkedHashSet<String>()
        for ((_, entry) in resolved) {
            if (entry.isHelper) continue
            if (!isPackDownloaded(context, entry.unpackedFileName)) continue
            for (c in entry.languages) {
                if (normalizeCode(c) !in HELPER_CODES) out.add(c)
            }
        }
        return out.toList()
    }

    fun findEntryForCode(
        entries: List<TinyAsrCatalogEntry>,
        code: String,
        libVersion: Int = TinyAsrNative.safeVersion()
    ): TinyAsrCatalogEntry? {
        val resolved = resolveByCode(entries, libVersion)
        val norm = normalizeCode(code)
        resolved[norm]?.let { return it }
        val base = norm.substringBefore('-')
        resolved[base]?.let { return it }
        return resolved.entries.firstOrNull { it.key.substringBefore('-') == base }?.value
    }

    fun resolveVideoAudioLanguageToTinyAsrCode(
        rawAudioLang: String,
        entries: List<TinyAsrCatalogEntry>,
        libVersion: Int = TinyAsrNative.safeVersion()
    ): String? {
        val cleaned = rawAudioLang.trim().lowercase(Locale.ROOT)
        if (cleaned.isBlank() || cleaned == "und" || cleaned == "unknown" || cleaned == "mul" || cleaned == "zxx") {
            return null
        }
        val primary = cleaned.substringBefore('-').substringBefore('_')
        val mapped = ISO_TO_TINYASR[cleaned] ?: ISO_TO_TINYASR[primary] ?: cleaned
        val entry = findEntryForCode(entries, mapped, libVersion) ?: return null
        return entry.languages.firstOrNull { normalizeCode(it) == normalizeCode(mapped) }
            ?: entry.languages.firstOrNull { normalizeCode(it).substringBefore('-') == normalizeCode(mapped).substringBefore('-') }
            ?: entry.languages.firstOrNull()
    }

    suspend fun downloadAndUnpack(
        context: Context,
        entry: TinyAsrCatalogEntry,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val destFile = unpackedFile(context, entry.unpackedFileName)
        val tmpFile = File(destFile.parentFile, "${entry.unpackedFileName}.tmp")
        var conn: HttpURLConnection? = null
        try {
            if (tmpFile.exists()) tmpFile.delete()
            conn = (URL(entry.modelUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Viaura-TinyASR/1.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Download failed (HTTP $code)"))
            }
            val totalBytes = conn.contentLengthLong
            var readBytes = 0L
            var lastPercent = -1

            BufferedInputStream(conn.inputStream, 64 * 1024).use { rawIn ->
                val countingIn = object : java.io.FilterInputStream(rawIn) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        val n = super.read(b, off, len)
                        if (n > 0) {
                            readBytes += n
                            if (totalBytes > 0L) {
                                val pct = ((readBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                if (pct != lastPercent) {
                                    lastPercent = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        return n
                    }
                }
                val isGzip = entry.modelUrl.lowercase(Locale.ROOT).endsWith(".gz")
                val srcStream = if (isGzip) GZIPInputStream(countingIn, 64 * 1024) else countingIn
                srcStream.use { stream ->
                    FileOutputStream(tmpFile).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = stream.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        out.fd.sync()
                    }
                }
            }
            if (!tmpFile.isFile || tmpFile.length() < 1024L) {
                tmpFile.delete()
                return@withContext Result.failure(IllegalStateException("Downloaded model file is empty or corrupt"))
            }
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            savePackMeta(context, entry.unpackedFileName, entry.modelUrl, entry.version)
            onProgress(100)
            Result.success(destFile)
        } catch (e: CancellationException) {
            tmpFile.delete()
            throw e
        } catch (t: Throwable) {
            tmpFile.delete()
            Result.failure(t)
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchUrlText(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Viaura-TinyASR/1.0")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseCatalogJson(raw: String): List<TinyAsrCatalogEntry> = try {
        val arr = JSONArray(raw)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val langsArr = obj.optJSONArray("languages") ?: continue
                val url = obj.optString("model").trim()
                val version = obj.optInt("version", 10)
                if (url.isBlank()) continue
                val langs = buildList {
                    for (j in 0 until langsArr.length()) {
                        val c = langsArr.optString(j).trim()
                        if (c.isNotBlank()) add(c)
                    }
                }
                if (langs.isNotEmpty()) {
                    add(TinyAsrCatalogEntry(langs, url, version))
                }
            }
        }
    } catch (_: Throwable) {
        emptyList()
    }

    fun normalizeCode(code: String): String =
        code.trim().replace('_', '-').lowercase(Locale.ROOT)

    fun formatCodeDisplayName(code: String): String = when (normalizeCode(code)) {
        "ja" -> "Japanese (Kanji + Kana)"
        "ja-hira" -> "Japanese (Hiragana)"
        "ja-kana" -> "Japanese (Katakana)"
        "hi" -> "Hindi (Hinglish / Mixed)"
        "hi-deva" -> "Hindi (Devanagari)"
        "mr" -> "Marathi (Mixed)"
        "mr-deva" -> "Marathi (Devanagari)"
        "ur" -> "Urdu"
        "en" -> "English"
        "ru" -> "Russian"
        "uk" -> "Ukrainian"
        "es" -> "Spanish"
        "it" -> "Italian"
        "pt" -> "Portuguese"
        "fr" -> "French"
        "de" -> "German"
        "ko" -> "Korean"
        "zh-hans" -> "Chinese (Simplified)"
        "zh-hant" -> "Chinese (Traditional)"
        "yue" -> "Cantonese"
        "ar" -> "Arabic"
        "bn" -> "Bengali"
        "gu" -> "Gujarati"
        "pa" -> "Punjabi"
        "si" -> "Sinhala"
        "or" -> "Odia"
        "as" -> "Assamese"
        "ta" -> "Tamil"
        "te" -> "Telugu"
        "kn" -> "Kannada"
        "ml" -> "Malayalam"
        "id" -> "Indonesian"
        "ms" -> "Malay"
        "vi" -> "Vietnamese"
        "th" -> "Thai"
        "lo" -> "Lao"
        "my" -> "Burmese"
        "km" -> "Khmer"
        "tr" -> "Turkish"
        "az" -> "Azerbaijani"
        "fa" -> "Persian"
        "he" -> "Hebrew"
        "pl" -> "Polish"
        "cs" -> "Czech"
        "sk" -> "Slovak"
        "nl" -> "Dutch"
        "sv" -> "Swedish"
        "da" -> "Danish"
        "no-bokmål", "no-bokmal" -> "Norwegian (Bokmål)"
        "no-nynorsk" -> "Norwegian (Nynorsk)"
        "is" -> "Icelandic"
        "af" -> "Afrikaans"
        "ro" -> "Romanian"
        "sq" -> "Albanian"
        "el" -> "Greek"
        "hu" -> "Hungarian"
        "fi" -> "Finnish"
        "et" -> "Estonian"
        "bg" -> "Bulgarian"
        "sr" -> "Serbian (Cyrillic)"
        "sr-latn" -> "Serbian (Latin)"
        "hr" -> "Croatian"
        "bs" -> "Bosnian"
        "sl" -> "Slovenian"
        "mk" -> "Macedonian"
        "be" -> "Belarusian"
        "lt" -> "Lithuanian"
        "lv" -> "Latvian"
        "uz-latn" -> "Uzbek (Latin)"
        "uz-cyrl" -> "Uzbek (Cyrillic)"
        "kk" -> "Kazakh"
        "ky" -> "Kyrgyz"
        "tg" -> "Tajik"
        "tk" -> "Turkmen"
        "mn" -> "Mongolian"
        "ka" -> "Georgian"
        "hy" -> "Armenian"
        "am" -> "Amharic"
        "tt" -> "Tatar"
        "ba" -> "Bashkir"
        "ku-kurmanji" -> "Kurdish (Kurmanji)"
        "ku-sorani" -> "Kurdish (Sorani)"
        else -> {
            val base = code.substringBefore('-').substringBefore('_')
            val name = Locale.forLanguageTag(base).getDisplayLanguage(Locale.ENGLISH)
            if (name.isNotBlank() && !name.equals(base, true)) name else code
        }
    }

    private fun estimateSizeMb(fileName: String): Double = when (fileName) {
        "tinylid.bin" -> 3.9
        "silero_vad.onnx" -> 1.9
        "tinypar.tpar" -> 0.7
        "en-ru-uk.tzf" -> 31.9
        "hi-mr-ur.tzf" -> 30.4
        "ja.tzf" -> 37.0
        "ko.tzf" -> 36.0
        "zh.tzf" -> 35.5
        "yue.tzf" -> 37.9
        "en-es-it-pt.tzf" -> 30.7
        "fr-de.tzf" -> 30.8
        "ar.tzf" -> 29.8
        "bn.tzf" -> 34.2
        "gu-bn-pa-si-or-as.tzf" -> 36.5
        "ta-te-kn-ml.tzf" -> 37.0
        "id-ms.tzf" -> 29.9
        "vi.tzf" -> 35.1
        "th-lo.tzf" -> 35.1
        "tr-az.tzf" -> 29.9
        "pl-cs-sk.tzf" -> 30.3
        "nl-sv-no-da-is-af.tzf" -> 36.5
        "ro-sq.tzf" -> 35.1
        "hu-fi-et.tzf" -> 36.0
        "bg-sr-hr-bs-sl-mk.tzf" -> 35.1
        else -> 35.0
    }

    private val ISO_TO_TINYASR = mapOf(
        "eng" to "en", "en" to "en",
        "jpn" to "ja", "ja" to "ja", "jap" to "ja",
        "hin" to "hi", "hi" to "hi",
        "mar" to "mr", "mr" to "mr",
        "urd" to "ur", "ur" to "ur",
        "ben" to "bn", "bn" to "bn",
        "tam" to "ta", "ta" to "ta",
        "tel" to "te", "te" to "te",
        "kan" to "kn", "kn" to "kn",
        "mal" to "ml", "ml" to "ml",
        "guj" to "gu", "gu" to "gu",
        "pan" to "pa", "pa" to "pa",
        "ori" to "or", "or" to "or",
        "asm" to "as", "as" to "as",
        "sin" to "si", "si" to "si",
        "kor" to "ko", "ko" to "ko",
        "zho" to "zh-Hans", "chi" to "zh-Hans", "cmn" to "zh-Hans", "zh" to "zh-Hans",
        "yue" to "yue",
        "rus" to "ru", "ru" to "ru",
        "ukr" to "uk", "uk" to "uk",
        "spa" to "es", "es" to "es",
        "por" to "pt", "pt" to "pt",
        "ita" to "it", "it" to "it",
        "fra" to "fr", "fre" to "fr", "fr" to "fr",
        "deu" to "de", "ger" to "de", "de" to "de",
        "ara" to "ar", "ar" to "ar",
        "ind" to "id", "id" to "id",
        "msa" to "ms", "may" to "ms", "ms" to "ms",
        "vie" to "vi", "vi" to "vi",
        "tha" to "th", "th" to "th",
        "tur" to "tr", "tr" to "tr",
        "aze" to "az", "az" to "az",
        "fas" to "fa", "per" to "fa", "fa" to "fa",
        "heb" to "he", "he" to "he",
        "pol" to "pl", "pl" to "pl",
        "ces" to "cs", "cze" to "cs", "cs" to "cs",
        "slk" to "sk", "slo" to "sk", "sk" to "sk",
        "nld" to "nl", "dut" to "nl", "nl" to "nl",
        "swe" to "sv", "sv" to "sv",
        "dan" to "da", "da" to "da",
        "nor" to "no-Bokmål", "nob" to "no-Bokmål", "nno" to "no-Nynorsk",
        "ron" to "ro", "rum" to "ro", "ro" to "ro",
        "ell" to "el", "gre" to "el", "el" to "el",
        "hun" to "hu", "hu" to "hu",
        "fin" to "fi", "fi" to "fi",
        "est" to "et", "et" to "et",
        "bul" to "bg", "bg" to "bg",
        "srp" to "sr", "sr" to "sr",
        "hrv" to "hr", "hr" to "hr",
        "bos" to "bs", "bs" to "bs",
        "slv" to "sl", "sl" to "sl",
        "mkd" to "mk", "mac" to "mk", "mk" to "mk"
    )

    private const val HF_BASE = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models"

    private fun fallbackEntries(): List<TinyAsrCatalogEntry> = listOf(
        TinyAsrCatalogEntry(listOf(CODE_LID), "$HF_BASE/tinylid.bin.gz", 10),
        TinyAsrCatalogEntry(listOf(CODE_PAR), "$HF_BASE/tinypar.tpar.gz", 10),
        TinyAsrCatalogEntry(listOf(CODE_VAD), "$HF_BASE/silero_vad.onnx.gz", 10),
        TinyAsrCatalogEntry(listOf("en", "ru", "uk"), "$HF_BASE/en-ru-uk.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("hi", "hi-Deva", "mr", "mr-Deva", "ur"), "$HF_BASE/hi-mr-ur.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("ja", "ja-Hira", "ja-Kana"), "$HF_BASE/ja.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("ko"), "$HF_BASE/ko.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("zh-Hans", "zh-Hant"), "$HF_BASE/zh.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("es", "it", "pt"), "$HF_BASE/en-es-it-pt.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("fr", "de"), "$HF_BASE/fr-de.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("ar"), "$HF_BASE/ar.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("bn"), "$HF_BASE/bn.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("gu", "pa", "si", "or", "as"), "$HF_BASE/gu-bn-pa-si-or-as.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("ta", "te", "kn", "ml"), "$HF_BASE/ta-te-kn-ml.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("id", "ms"), "$HF_BASE/id-ms.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("vi"), "$HF_BASE/vi.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("th", "lo"), "$HF_BASE/th-lo.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("tr", "az"), "$HF_BASE/tr-az.tzf.gz", 10),
        TinyAsrCatalogEntry(listOf("pl", "cs", "sk"), "$HF_BASE/pl-cs-sk.tzf.gz", 10)
    )
}
