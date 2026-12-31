package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
 * Vision-based manga page translator with persistent disk + RAM caching.
 * Supports Antigravity (via [AntigravityTranslator.askWithImage]) and OpenAI-compatible / Anthropic vision APIs.
 * Feature: Manga reader & AI Features. Entry point: MangaChapterReader.kt / AiMangaTranslateSettingsSection.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */
data class MangaBubble(
    /** Normalized 0..1 coordinates relative to the full original manga page image. */
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val original: String,
    val translated: String
)

object MangaPageTranslator {
    private const val CACHE_DIR = "manga_translations"
    private const val MAX_IMAGE_DIM = 1280
    private const val JPEG_QUALITY = 82
    private const val CHUNK_MAX_HEIGHT_RATIO = 2.4f
    private const val CHUNK_OVERLAP_PX = 140
    private const val CHUNK_HEIGHT_PX = 1500
    private const val MAX_CHUNKS_PER_PAGE = 8
    private const val MAX_CACHE_BYTES = 24L * 1024L * 1024L

    private val ramCache = ConcurrentHashMap<String, List<MangaBubble>>()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun cacheKey(pageUrl: String, targetLangCode: String, customPrompt: String): String {
        val raw = "${pageUrl.trim()}|${targetLangCode.trim()}|${customPrompt.trim()}"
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

    fun clearCache(context: Context) {
        ramCache.clear()
        runCatching { File(context.filesDir, CACHE_DIR).deleteRecursively() }
    }

    /** Translates one manga page image (auto-detecting source language) and caches the result permanently. */
    suspend fun translatePage(
        context: Context,
        pageUrl: String,
        imageBytes: ByteArray,
        settings: AiFeaturesSettings
    ): Result<List<MangaBubble>> = withContext(Dispatchers.IO) {
        val langCode = settings.mangaTargetLanguageCode
        val customPrompt = settings.mangaCustomPrompt
        getCached(context, pageUrl, langCode, customPrompt)?.let {
            return@withContext Result.success(it)
        }
        if (!settings.hasUsableModel) {
            return@withContext Result.failure(
                IOException(
                    if (settings.provider == AiProvider.ANTIGRAVITY) "Install and sign in to Antigravity first"
                    else "Select and verify an AI model in Settings first"
                )
            )
        }
        val langLabel = TranslateLanguages.ALL.firstOrNull { it.code == langCode }?.label ?: langCode
        val prompt = buildPrompt(langLabel, customPrompt)
        try {
            val chunks = prepareJpegChunks(imageBytes)
            if (chunks.isEmpty()) return@withContext Result.failure(IOException("Could not decode manga page image"))

            val collected = ArrayList<MangaBubble>()
            for (chunk in chunks) {
                val reply = callVisionModel(context, prompt, chunk.jpegBytes, settings)
                val parsed = parseModelResponse(reply)
                parsed.forEach { b ->
                    val globalY1 = (chunk.yStartFrac + b.y1 * (chunk.yEndFrac - chunk.yStartFrac)).coerceIn(0f, 1f)
                    val globalY2 = (chunk.yStartFrac + b.y2 * (chunk.yEndFrac - chunk.yStartFrac)).coerceIn(0f, 1f)
                    if (globalY2 > globalY1 + 0.004f && b.x2 > b.x1 + 0.008f) {
                        collected.add(b.copy(y1 = globalY1, y2 = globalY2))
                    }
                }
            }
            val merged = deduplicateBubbles(collected)
            saveCache(context, cacheKey(pageUrl, langCode, customPrompt), merged)
            Result.success(merged)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildPrompt(targetLanguageLabel: String, customPrompt: String): String = buildString {
        append("You are an expert manga/manhwa/comic translator. ")
        append("Auto-detect the source language on this page (Japanese, Korean, Chinese, English, or any other language). ")
        append("Find EVERY readable speech bubble, thought bubble, narration box, and dialogue caption containing text. ")
        append("Skip tiny watermarks, page numbers, and pure artwork without text. ")
        append("Translate each bubble naturally into $targetLanguageLabel while preserving tone, pronouns, and character voice. ")
        if (customPrompt.isNotBlank()) {
            append("User translation rules: ${customPrompt.trim()} ")
        }
        append("Return bounding boxes as integer coordinates normalized to 0..1000 relative to THIS image: [ymin, xmin, ymax, xmax]. ")
        append("Place each box tightly INSIDE the speech bubble text area (not covering the bubble border). ")
        append("Do not use any tools. Reply with ONLY valid JSON (no markdown, no explanation): ")
        append("{\"bubbles\":[{\"box\":[ymin,xmin,ymax,xmax],\"orig\":\"original text\",\"text\":\"translated text\"}]}. ")
        append("If the page has no readable dialogue text, reply exactly: {\"bubbles\":[]}")
    }

    private suspend fun callVisionModel(
        context: Context,
        prompt: String,
        jpegBytes: ByteArray,
        settings: AiFeaturesSettings
    ): String {
        if (settings.provider == AiProvider.ANTIGRAVITY) {
            return AntigravityTranslator.askWithImage(
                context = context,
                prompt = prompt,
                jpegBytes = jpegBytes,
                selectedModelId = settings.selectedModelId,
                notifTitle = "Translating manga page"
            )
        }
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val anthropic = settings.provider == AiProvider.ANTHROPIC
        val base = (if (settings.provider == AiProvider.DEFAULT) settings.customBaseUrl else settings.provider.defaultBaseUrl).trimEnd('/')
        if (base.isBlank()) throw IOException("Base URL is empty")
        val key = AiFeaturesSettingsStore.readApiKey(context)
        if (key.isBlank()) throw IOException("API key is empty")

        val payload = if (anthropic) {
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
                    translated = text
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
