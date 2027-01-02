package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * Manga page translator with persistent disk + RAM caching. Text is found on the device ([MangaPageOcr]) and only
 * the text is sent to the AI, several pages at a time. Pages where OCR finds nothing are sent as an image.
 * Supports Antigravity and OpenAI-compatible / Anthropic APIs.
 * Feature: Manga reader & AI Features. Entry point: MangaChapterReader.kt / AiMangaTranslateSettingsSection.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */
data class MangaRect(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

data class MangaBubble(
    /** Normalized 0..1 coordinates relative to the full original manga page image. */
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val original: String,
    val translated: String,
    /** Exact boxes of the original text lines (normalized). Empty when only the AI's box is known. */
    val lines: List<MangaRect> = emptyList()
)

data class CachedMangaChapter(
    val key: String,
    val title: String,
    val languageCode: String,
    val pageKeys: List<String>,
    val sizeBytes: Long,
    val updatedAtMs: Long
)

object MangaPageTranslator {
    private const val CACHE_DIR = "manga_translations"
    private const val INDEX_FILE = "manga_translations_index.json"
    private const val LEGACY_GROUP_KEY = "__legacy_unindexed__"
    private const val MAX_IMAGE_DIM = 1600
    private const val JPEG_QUALITY = 82
    private const val CHUNK_MAX_HEIGHT_RATIO = 2.4f
    private const val CHUNK_OVERLAP_PX = 140
    private const val CHUNK_HEIGHT_PX = 1500
    private const val MAX_CHUNKS_PER_PAGE = 8
    private const val PAGES_PER_REQUEST = 3
    private const val PARALLEL_REQUESTS = 2
    private const val CACHE_VERSION = "v4"
    private const val MAX_CACHE_BYTES = 24L * 1024L * 1024L

    private val ramCache = ConcurrentHashMap<String, List<MangaBubble>>()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun cacheKey(pageUrl: String, targetLangCode: String, customPrompt: String): String {
        val raw = "$CACHE_VERSION|${pageUrl.trim()}|${targetLangCode.trim()}|${customPrompt.trim()}"
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }
    }

    private fun cacheFile(context: Context, key: String): File {
        val dir = File(context.filesDir, CACHE_DIR).apply { mkdirs() }
        return File(dir, "$key.json")
    }

    /** Instant RAM -> disk cache read (never hits the network). */
    fun getCached(context: Context, pageUrl: String, targetLangCode: String, customPrompt: String): List<MangaBubble>? {
        val key = cacheKey(pageUrl, targetLangCode, customPrompt)
        ramCache[key]?.let { return it }
        val file = cacheFile(context, key)
        if (!file.isFile) return null
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val parsed = parseBubbleArray(arr)
            ramCache[key] = parsed
            parsed
        }.getOrNull()
    }

    fun hasCached(context: Context, pageUrl: String, targetLangCode: String, customPrompt: String): Boolean {
        val key = cacheKey(pageUrl, targetLangCode, customPrompt)
        return ramCache.containsKey(key) || cacheFile(context, key).isFile
    }

    private fun saveCache(context: Context, key: String, bubbles: List<MangaBubble>) {
        ramCache[key] = bubbles
        runCatching {
            val arr = JSONArray()
            bubbles.forEach { b ->
                arr.put(
                    JSONObject()
                        .put("x1", b.x1.toDouble())
                        .put("y1", b.y1.toDouble())
                        .put("x2", b.x2.toDouble())
                        .put("y2", b.y2.toDouble())
                        .put("orig", b.original)
                        .put("text", b.translated)
                        .put("lines", JSONArray().also { lines ->
                            b.lines.forEach { l ->
                                lines.put(JSONArray().put(l.x1.toDouble()).put(l.y1.toDouble()).put(l.x2.toDouble()).put(l.y2.toDouble()))
                            }
                        })
                )
            }
            cacheFile(context, key).writeText(arr.toString(), Charsets.UTF_8)
            trimDiskCache(context)
        }
    }

    private fun trimDiskCache(context: Context) {
        runCatching {
            val dir = File(context.filesDir, CACHE_DIR)
            val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
            var total = files.sumOf { it.length() }
            for (f in files) {
                if (total <= MAX_CACHE_BYTES) break
                total -= f.length()
                f.delete()
            }
        }
    }

    fun cacheStats(context: Context): Pair<Int, Long> = runCatching {
        val files = File(context.filesDir, CACHE_DIR).listFiles().orEmpty()
        files.size to files.sumOf { it.length() }
    }.getOrDefault(0 to 0L)

    private fun indexFile(context: Context): File = File(context.filesDir, INDEX_FILE)

    private fun readIndexLocked(context: Context): MutableList<CachedMangaChapter> {
        val file = indexFile(context)
        if (!file.isFile) return mutableListOf()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val key = obj.optString("key")
                    if (key.isBlank()) continue
                    val pagesArr = obj.optJSONArray("pages") ?: JSONArray()
                    val pageKeys = (0 until pagesArr.length()).mapNotNull { pagesArr.optString(it).takeIf(String::isNotBlank) }
                    add(
                        CachedMangaChapter(
                            key = key,
                            title = obj.optString("title").ifBlank { "Manga Chapter" },
                            languageCode = obj.optString("lang"),
                            pageKeys = pageKeys,
                            sizeBytes = 0L,
                            updatedAtMs = obj.optLong("updatedAt", 0L)
                        )
                    )
                }
            }.toMutableList()
        }.getOrDefault(mutableListOf())
    }

    private fun writeIndexLocked(context: Context, list: List<CachedMangaChapter>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { ch ->
                arr.put(
                    JSONObject()
                        .put("key", ch.key)
                        .put("title", ch.title)
                        .put("lang", ch.languageCode)
                        .put("updatedAt", ch.updatedAtMs)
                        .put("pages", JSONArray().also { p -> ch.pageKeys.forEach { p.put(it) } })
                )
            }
            indexFile(context).writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    @Synchronized
    private fun recordChapterPage(context: Context, chapterTitle: String, langCode: String, pageKey: String) {
        val cleanTitle = chapterTitle.trim().ifBlank { return }
        val chKey = MessageDigest.getInstance("SHA-256")
            .digest("${cleanTitle.lowercase()}|$langCode".toByteArray(Charsets.UTF_8))
            .take(10)
            .joinToString("") { "%02x".format(it) }
        val list = readIndexLocked(context)
        val existingIdx = list.indexOfFirst { it.key == chKey }
        val now = System.currentTimeMillis()
        if (existingIdx >= 0) {
            val cur = list[existingIdx]
            val merged = if (pageKey in cur.pageKeys) cur.pageKeys else cur.pageKeys + pageKey
            list[existingIdx] = cur.copy(pageKeys = merged, updatedAtMs = now)
        } else {
            list.add(CachedMangaChapter(chKey, cleanTitle, langCode, listOf(pageKey), 0L, now))
        }
        writeIndexLocked(context, list)
    }

    @Synchronized
    fun listCachedChapters(context: Context): List<CachedMangaChapter> {
        val dir = File(context.filesDir, CACHE_DIR)
        val diskByKey = dir.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "json" }
            .associateBy { it.nameWithoutExtension }
        val raw = readIndexLocked(context)
        val valid = ArrayList<CachedMangaChapter>(raw.size)
        val indexedKeys = HashSet<String>()
        var dirty = false
        for (ch in raw) {
            val existingPages = ch.pageKeys.filter { it in diskByKey }
            if (existingPages.isEmpty()) {
                dirty = true
                continue
            }
            if (existingPages.size != ch.pageKeys.size) dirty = true
            indexedKeys.addAll(existingPages)
            val bytes = existingPages.sumOf { diskByKey[it]?.length() ?: 0L }
            valid.add(ch.copy(pageKeys = existingPages, sizeBytes = bytes))
        }
        if (dirty) writeIndexLocked(context, valid)

        val unindexed = diskByKey.keys.filter { it !in indexedKeys }
        val out = valid.sortedByDescending { it.updatedAtMs }.toMutableList()
        if (unindexed.isNotEmpty()) {
            val legacyBytes = unindexed.sumOf { diskByKey[it]?.length() ?: 0L }
            val newest = unindexed.maxOfOrNull { diskByKey[it]?.lastModified() ?: 0L } ?: 0L
            out.add(CachedMangaChapter(LEGACY_GROUP_KEY, "Older cached pages", "", unindexed, legacyBytes, newest))
        }
        return out
    }

    @Synchronized
    fun deleteCachedChapter(context: Context, chapterKey: String) {
        val dir = File(context.filesDir, CACHE_DIR)
        if (chapterKey == LEGACY_GROUP_KEY) {
            val indexed = readIndexLocked(context).flatMapTo(HashSet()) { it.pageKeys }
            dir.listFiles().orEmpty().forEach { f ->
                val k = f.nameWithoutExtension
                if (k !in indexed) {
                    ramCache.remove(k)
                    runCatching { f.delete() }
                }
            }
            return
        }
        val list = readIndexLocked(context)
        val target = list.firstOrNull { it.key == chapterKey } ?: return
        target.pageKeys.forEach { k ->
            ramCache.remove(k)
            runCatching { File(dir, "$k.json").delete() }
        }
        list.removeAll { it.key == chapterKey }
        writeIndexLocked(context, list)
    }

    @Synchronized
    fun clearCache(context: Context) {
        ramCache.clear()
        runCatching { File(context.filesDir, CACHE_DIR).deleteRecursively() }
        runCatching { indexFile(context).delete() }
    }

    private class ScannedPage(val url: String, val bytes: ByteArray, val ocr: OcrPage?) {
        /** On-device OCR misses much vertical Japanese / Chinese lettering, so the AI reads those pages itself. */
        val needsImage: Boolean
            get() = ocr == null || ocr.bubbles.isEmpty() ||
                ocr.script == MangaScript.JAPANESE || ocr.script == MangaScript.CHINESE
    }

    /**
     * Translates [pageUrls] in the given order. Reading and OCR run ahead of the AI requests; the first page is sent
     * alone so it appears quickly, later pages are grouped. [onPage] / [onError] run in the caller's context.
     * Errors that affect every page (login, quota...) are thrown.
     */
    suspend fun translateChapter(
        context: Context,
        pageUrls: List<String>,
        settings: AiFeaturesSettings,
        loadBytes: suspend (String) -> ByteArray?,
        onPage: (String, List<MangaBubble>) -> Unit,
        onError: (String) -> Unit,
        chapterTitle: String = ""
    ) = coroutineScope {
        val scanned = Channel<ScannedPage>(capacity = PAGES_PER_REQUEST * 2)
        launch(Dispatchers.IO) {
            var script: MangaScript? = null
            var reported = false
            for (url in pageUrls) {
                val bytes = loadBytes(url)
                if (bytes == null) {
                    launch(this@coroutineScope.coroutineContext) { onError("Could not load a page for translation") }
                    continue
                }
                val ocr = try {
                    MangaPageOcr.recognize(bytes, script)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (!reported) {
                        reported = true
                        val reason = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(120)}"
                        launch(this@coroutineScope.coroutineContext) { onError("Text detection failed, using AI image mode. $reason") }
                    }
                    null // the image request below is the fallback
                }
                // remember the script only once a page really had dialogue
                if (ocr != null && ocr.bubbles.size >= 3) script = ocr.script
                scanned.send(ScannedPage(url, bytes, ocr))
            }
            scanned.close()
        }

        val permits = Semaphore(PARALLEL_REQUESTS)
        var batch = ArrayList<ScannedPage>()
        var first = true
        suspend fun flush() {
            if (batch.isEmpty()) return
            val pages = batch
            batch = ArrayList()
            first = false
            permits.acquire()
            launch {
                try {
                    translateBatch(context, pages, settings).forEach { (url, bubbles) ->
                        // image-mode results made because detection broke are not kept, so they are redone later
                        if (pages.none { it.url == url && it.ocr == null }) {
                            val key = cacheKey(url, settings.mangaTargetLanguageCode, settings.mangaCustomPrompt)
                            saveCache(context, key, bubbles)
                            if (chapterTitle.isNotBlank()) {
                                recordChapterPage(context, chapterTitle, settings.mangaTargetLanguageCode, key)
                            }
                        }
                        onPage(url, bubbles)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val message = e.message.orEmpty().ifBlank { "Translation failed" }
                    if (isFatalAiError(message)) throw IOException(message)
                    onError(message)
                } finally {
                    permits.release()
                }
            }
        }
        for (page in scanned) {
            if (page.needsImage) {
                flush()
                batch.add(page)
                flush()
            } else {
                batch.add(page)
                if (first || batch.size >= PAGES_PER_REQUEST) flush()
            }
        }
        flush()
    }

    private suspend fun translateBatch(
        context: Context,
        pages: List<ScannedPage>,
        settings: AiFeaturesSettings
    ): List<Pair<String, List<MangaBubble>>> = withContext(Dispatchers.IO) {
        val langCode = settings.mangaTargetLanguageCode
        val language = TranslateLanguages.ALL.firstOrNull { it.code == langCode }?.label ?: langCode
        val single = pages.singleOrNull()
        if (single != null && single.needsImage) {
            return@withContext listOf(single.url to translateAsImage(context, single.bytes, language, settings))
        }
        val bubbles = pages.flatMap { it.ocr?.bubbles.orEmpty() }
        val translations = requestTexts(context, bubbles.map { it.text }, language, settings).toMutableMap()
        val missing = bubbles.indices.filter { it !in translations }
        if (missing.isNotEmpty()) {
            requestTexts(context, missing.map { bubbles[it].text }, language, settings)
                .forEach { (i, text) -> missing.getOrNull(i)?.let { translations[it] = text } }
        }
        var id = 0
        pages.map { page ->
            val ocr = page.ocr!!
            val out = ocr.bubbles.mapNotNull { bubble ->
                val translated = translations[id++].orEmpty()
                if (translated.isBlank()) return@mapNotNull null
                val w = ocr.width.toFloat()
                val h = ocr.height.toFloat()
                val lines = bubble.lines.map { MangaRect(it.left / w, it.top / h, it.right / w, it.bottom / h) }
                MangaBubble(
                    lines.minOf { it.x1 }, lines.minOf { it.y1 }, lines.maxOf { it.x2 }, lines.maxOf { it.y2 },
                    bubble.text, translated, lines
                )
            }
            page.url to out
        }
    }

    /** id (position in [texts]) to translation; "" means the model asked to leave that text untouched. */
    private suspend fun requestTexts(
        context: Context,
        texts: List<String>,
        language: String,
        settings: AiFeaturesSettings
    ): Map<Int, String> {
        val input = JSONArray()
        texts.forEachIndexed { i, t -> input.put(JSONObject().put("i", i).put("s", t)) }
        val prompt = buildString {
            append("You are an expert manga/manhwa/comic translator and letterer. ")
            append("Below are speech bubbles read by OCR, in reading order. Translate each into $language. ")
            append("Silently fix OCR mistakes. Use the surrounding bubbles for context, speaker voice and pronouns. ")
            append("Write natural spoken $language, keep it short enough to fit the bubble. ")
            append("Write every word, including names and English loan words, in the native script of $language unless the user rules say otherwise. ")
            append("Use an empty string only for watermarks, credits or meaningless OCR noise. ")
            if (settings.mangaCustomPrompt.isNotBlank()) append("User translation rules: ${settings.mangaCustomPrompt.trim()} ")
            append("Do not use any tools. Reply with ONLY JSON: {\"b\":[{\"i\":0,\"t\":\"translation\"}]} with every id exactly once.\n")
            append(input)
        }
        val reply = callModel(context, prompt, null, settings)
        val arr = runCatching {
            JSONObject(reply.substring(reply.indexOf('{'), reply.lastIndexOf('}') + 1)).getJSONArray("b")
        }.getOrElse { throw IOException("AI did not return valid bubble JSON") }
        return (0 until arr.length()).mapNotNull { n ->
            val o = arr.optJSONObject(n) ?: return@mapNotNull null
            val i = o.optInt("i", -1)
            if (i in texts.indices) i to o.optString("t").trim() else null
        }.toMap()
    }

    /** Fallback for pages OCR could not read (very stylised or vertical lettering). */
    private suspend fun translateAsImage(
        context: Context,
        imageBytes: ByteArray,
        language: String,
        settings: AiFeaturesSettings
    ): List<MangaBubble> {
        val chunks = prepareJpegChunks(imageBytes)
        if (chunks.isEmpty()) throw IOException("Could not decode manga page image")
        val prompt = buildPrompt(language, settings.mangaCustomPrompt)
        val collected = ArrayList<MangaBubble>()
        for (chunk in chunks) {
            parseModelResponse(callModel(context, prompt, chunk.jpegBytes, settings)).forEach { b ->
                val globalY1 = (chunk.yStartFrac + b.y1 * (chunk.yEndFrac - chunk.yStartFrac)).coerceIn(0f, 1f)
                val globalY2 = (chunk.yStartFrac + b.y2 * (chunk.yEndFrac - chunk.yStartFrac)).coerceIn(0f, 1f)
                if (globalY2 > globalY1 + 0.004f && b.x2 > b.x1 + 0.008f) {
                    collected.add(b.copy(y1 = globalY1, y2 = globalY2))
                }
            }
        }
        return deduplicateBubbles(collected)
    }

    private fun buildPrompt(targetLanguageLabel: String, customPrompt: String): String = buildString {
        append("You are an expert manga/manhwa/comic translator. ")
        append("Auto-detect the source language on this page (Japanese, Korean, Chinese, English, or any other language). ")
        append("Find EVERY piece of dialogue and narration and do not skip any: speech and thought bubbles, narration boxes, ")
        append("small handwritten asides, text outside bubbles, and very short lines of one or two characters. ")
        append("Japanese and Chinese are usually written vertically, read right to left. Furigana belongs to its text: ")
        append("include it inside the box and do not translate it separately. ")
        append("Skip watermarks, page numbers and drawn sound effects. ")
        append("Translate each bubble naturally into $targetLanguageLabel while preserving tone, pronouns, and character voice. ")
        if (customPrompt.isNotBlank()) {
            append("User translation rules: ${customPrompt.trim()} ")
        }
        append("No source-language text may remain in a translation. Write every word, including names, honorifics and ")
        append("loan words, in the native script of $targetLanguageLabel unless the user rules say otherwise. ")
        append("Return bounding boxes as integer coordinates normalized to 0..1000 relative to THIS image: [ymin, xmin, ymax, xmax]. ")
        append("Place each box tightly INSIDE the speech bubble text area (not covering the bubble border). ")
        append("Do not use any tools. Reply with ONLY valid JSON (no markdown, no explanation): ")
        append("{\"bubbles\":[{\"box\":[ymin,xmin,ymax,xmax],\"orig\":\"original text\",\"text\":\"translated text\"}]}. ")
        append("If the page has no readable dialogue text, reply exactly: {\"bubbles\":[]}")
    }

    private suspend fun callModel(
        context: Context,
        prompt: String,
        jpegBytes: ByteArray?,
        settings: AiFeaturesSettings
    ): String {
        if (settings.provider == AiProvider.ANTIGRAVITY) {
            if (jpegBytes == null) {
                return AntigravityTranslator.ask(context, prompt, settings.selectedModelId, "Translating manga")
            }
            return AntigravityTranslator.askWithImage(
                context = context,
                prompt = prompt,
                jpegBytes = jpegBytes,
                selectedModelId = settings.selectedModelId,
                notifTitle = "Translating manga page"
            )
        }
        val b64 = jpegBytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        val anthropic = settings.provider == AiProvider.ANTHROPIC
        val base = (if (settings.provider == AiProvider.DEFAULT) settings.customBaseUrl else settings.provider.defaultBaseUrl).trimEnd('/')
        if (base.isBlank()) throw IOException("Base URL is empty")
        val key = AiFeaturesSettingsStore.readApiKey(context)
        if (key.isBlank()) throw IOException("API key is empty")

        val payload = if (b64 == null) {
            JSONObject()
                .put("model", settings.selectedModelId)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                .apply { if (anthropic) put("max_tokens", 4096) else put("temperature", 0.3) }
        } else if (anthropic) {
            val content = JSONArray()
                .put(
                    JSONObject()
                        .put("type", "image")
                        .put(
                            "source", JSONObject()
                                .put("type", "base64")
                                .put("media_type", "image/jpeg")
                                .put("data", b64)
                        )
                )
                .put(JSONObject().put("type", "text").put("text", prompt))
            JSONObject()
                .put("model", settings.selectedModelId)
                .put("max_tokens", 4096)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        } else {
            val content = JSONArray()
                .put(JSONObject().put("type", "text").put("text", prompt))
                .put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
                )
            JSONObject()
                .put("model", settings.selectedModelId)
                .put("temperature", 0.2)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        }

        val request = Request.Builder()
            .url(if (anthropic) "$base/messages" else "$base/chat/completions")
            .apply {
                if (anthropic) addHeader("x-api-key", key).addHeader("anthropic-version", "2023-06-01")
                else addHeader("Authorization", "Bearer $key")
            }
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} ${response.message}".trim())
            }
            val json = JSONObject(body)
            val answer = if (anthropic) {
                val parts = json.optJSONArray("content") ?: JSONArray()
                (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text").orEmpty() }
            } else {
                json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
            }
            return answer.trim().ifBlank { throw IOException("Empty reply from AI model") }
        }
    }

    private data class JpegChunk(val jpegBytes: ByteArray, val yStartFrac: Float, val yEndFrac: Float)

    private fun prepareJpegChunks(rawBytes: ByteArray): List<JpegChunk> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return emptyList()

        // Downsample very wide images so upload bandwidth stays low while keeping text crisp.
        var sample = 1
        val targetMax = MAX_IMAGE_DIM
        if (bounds.outHeight <= bounds.outWidth * CHUNK_MAX_HEIGHT_RATIO) {
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetMax) sample *= 2
        } else {
            while (bounds.outWidth / (sample * 2) >= 960) sample *= 2
        }

        val bmp = BitmapFactory.decodeByteArray(
            rawBytes, 0, rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return emptyList()

        try {
            val w = bmp.width
            val h = bmp.height
            if (h <= w * CHUNK_MAX_HEIGHT_RATIO) {
                return listOf(JpegChunk(encodeScaledJpeg(bmp, MAX_IMAGE_DIM), 0f, 1f))
            }
            val step = (CHUNK_HEIGHT_PX - CHUNK_OVERLAP_PX).coerceAtLeast(600)
            val desiredChunks = (((h - CHUNK_OVERLAP_PX).coerceAtLeast(1) + step - 1) / step)
                .coerceIn(1, MAX_CHUNKS_PER_PAGE)
            val chunkHeight = if (desiredChunks >= MAX_CHUNKS_PER_PAGE) {
                ((h + CHUNK_OVERLAP_PX * (desiredChunks - 1)) / desiredChunks).coerceAtLeast(400)
            } else {
                CHUNK_HEIGHT_PX
            }
            val out = ArrayList<JpegChunk>()
            var y = 0
            while (y < h && out.size < MAX_CHUNKS_PER_PAGE) {
                val end = min(h, y + chunkHeight)
                val slice = Bitmap.createBitmap(bmp, 0, y, w, (end - y).coerceAtLeast(1))
                try {
                    out.add(JpegChunk(encodeScaledJpeg(slice, MAX_IMAGE_DIM), y.toFloat() / h, end.toFloat() / h))
                } finally {
                    if (slice !== bmp) slice.recycle()
                }
                if (end >= h) break
                y = (end - CHUNK_OVERLAP_PX).coerceAtLeast(y + 1)
            }
            return out
        } finally {
            bmp.recycle()
        }
    }

    private fun encodeScaledJpeg(bmp: Bitmap, maxDim: Int): ByteArray {
        val largest = max(bmp.width, bmp.height)
        val scaled = if (largest > maxDim) {
            val ratio = maxDim.toFloat() / largest
            Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * ratio).toInt().coerceAtLeast(1),
                (bmp.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bmp
        }
        return try {
            ByteArrayOutputStream().use { baos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)
                baos.toByteArray()
            }
        } finally {
            if (scaled !== bmp) scaled.recycle()
        }
    }

    private fun parseModelResponse(raw: String): List<MangaBubble> {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) {
            throw IOException("AI did not return valid bubble JSON")
        }
        val json = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrElse {
            throw IOException("Could not parse manga translation JSON")
        }
        val arr = json.optJSONArray("bubbles") ?: return emptyList()
        val out = ArrayList<MangaBubble>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val translated = o.optString("text").trim()
            if (translated.isBlank()) continue
            val box = o.optJSONArray("box") ?: continue
            if (box.length() < 4) continue
            val rawY1 = box.optDouble(0, 0.0).toFloat()
            val rawX1 = box.optDouble(1, 0.0).toFloat()
            val rawY2 = box.optDouble(2, 0.0).toFloat()
            val rawX2 = box.optDouble(3, 0.0).toFloat()
            val scale = if (max(max(rawX1, rawX2), max(rawY1, rawY2)) > 1.5f) 1000f else 1f
            val x1 = (min(rawX1, rawX2) / scale).coerceIn(0f, 1f)
            val y1 = (min(rawY1, rawY2) / scale).coerceIn(0f, 1f)
            val x2 = (max(rawX1, rawX2) / scale).coerceIn(0f, 1f)
            val y2 = (max(rawY1, rawY2) / scale).coerceIn(0f, 1f)
            if (x2 - x1 < 0.015f || y2 - y1 < 0.01f) continue
            out.add(MangaBubble(x1, y1, x2, y2, o.optString("orig").trim(), translated))
        }
        return out
    }

    private fun parseBubbleArray(arr: JSONArray): List<MangaBubble> {
        val out = ArrayList<MangaBubble>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val text = o.optString("text").trim()
            if (text.isBlank()) continue
            out.add(
                MangaBubble(
                    x1 = o.optDouble("x1").toFloat().coerceIn(0f, 1f),
                    y1 = o.optDouble("y1").toFloat().coerceIn(0f, 1f),
                    x2 = o.optDouble("x2").toFloat().coerceIn(0f, 1f),
                    y2 = o.optDouble("y2").toFloat().coerceIn(0f, 1f),
                    original = o.optString("orig"),
                    translated = text,
                    lines = o.optJSONArray("lines")?.let { lines ->
                        (0 until lines.length()).mapNotNull { n ->
                            lines.optJSONArray(n)?.let { l ->
                                MangaRect(l.optDouble(0).toFloat(), l.optDouble(1).toFloat(), l.optDouble(2).toFloat(), l.optDouble(3).toFloat())
                            }
                        }
                    }.orEmpty()
                )
            )
        }
        return out
    }

    private fun deduplicateBubbles(items: List<MangaBubble>): List<MangaBubble> {
        val result = ArrayList<MangaBubble>()
        for (candidate in items.sortedByDescending { (it.x2 - it.x1) * (it.y2 - it.y1) }) {
            val duplicate = result.any { existing -> iou(existing, candidate) > 0.45f }
            if (!duplicate) result.add(candidate)
        }
        return result.sortedWith(compareBy({ it.y1 }, { it.x1 }))
    }

    private fun iou(a: MangaBubble, b: MangaBubble): Float {
        val ix1 = max(a.x1, b.x1)
        val iy1 = max(a.y1, b.y1)
        val ix2 = min(a.x2, b.x2)
        val iy2 = min(a.y2, b.y2)
        val inter = (ix2 - ix1).coerceAtLeast(0f) * (iy2 - iy1).coerceAtLeast(0f)
        if (inter <= 0f) return 0f
        val areaA = (a.x2 - a.x1) * (a.y2 - a.y1)
        val areaB = (b.x2 - b.x1) * (b.y2 - b.y1)
        return inter / (areaA + areaB - inter).coerceAtLeast(1e-6f)
    }
}
