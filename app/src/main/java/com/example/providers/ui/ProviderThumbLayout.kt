package com.example.ui.screens

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.util.media.PluginCookieJar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Adaptive thumbnail geometry (rectangle 16:9 vs portrait 2:3), high-resolution URL-upgraded loader,
 * and anti-crop backdrop compositor for Media Provider cards, grids, and detail recommendations.
 * Owned by `ProviderHomePage` / `ProviderPostCards` and documented in `brain/categories/providers-and-cloudstream.md`.
 */
internal enum class ProviderThumbShape {
    RECTANGLE,
    PORTRAIT;

    val aspectRatio: Float get() = if (this == RECTANGLE) 16f / 9f else 2f / 3f
    val rowCardWidthDp: Float get() = if (this == RECTANGLE) 196f else 126f
    val watchLaterWidthDp: Float get() = if (this == RECTANGLE) 182f else 118f
    val recCardWidthDp: Float get() = if (this == RECTANGLE) 172f else 112f
    val gridColumns: Int get() = if (this == RECTANGLE) 2 else 3
    val rowCornerDp: Float get() = if (this == RECTANGLE) 18f else 22f
    val gridCornerDp: Float get() = if (this == RECTANGLE) 16f else 18f
}

/**
 * Remembers and votes whether each Media Provider (and individual row/grid) uses rectangle (`16:9`)
 * or portrait (`2:3`) thumbnails. Unknown providers default to [ProviderThumbShape.RECTANGLE] so
 * skeletons render as rectangles until a website's posters vote otherwise.
 */
internal object ProviderThumbShapeStore {
    private const val PREFS = "viaura_provider_thumb_shapes"
    private const val MAX_SCOPE_VOTES = 250

    private class Votes(var rect: Int = 0, var port: Int = 0)

    private var prefs: SharedPreferences? = null
    private var loaded = false
    private val providerShapes = mutableStateMapOf<String, ProviderThumbShape>()
    private val scopeShapes = mutableStateMapOf<String, ProviderThumbShape>()
    private val scopeVotes = object : LinkedHashMap<String, Votes>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Votes>?): Boolean = size > MAX_SCOPE_VOTES
    }
    private val providerVotes = HashMap<String, Votes>()

    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!loaded) {
            loaded = true
            prefs?.all?.forEach { (k, v) ->
                val shape = when (v as? String) {
                    ProviderThumbShape.PORTRAIT.name -> ProviderThumbShape.PORTRAIT
                    ProviderThumbShape.RECTANGLE.name -> ProviderThumbShape.RECTANGLE
                    else -> null
                }
                if (shape != null) providerShapes[k] = shape
            }
        }
    }

    fun shapeFor(context: Context, pluginId: String?, scopeKey: String? = null): ProviderThumbShape {
        ensureLoaded(context)
        if (!scopeKey.isNullOrBlank()) {
            scopeShapes[scopeKey]?.let { return it }
        }
        if (!pluginId.isNullOrBlank()) {
            providerShapes[pluginId]?.let { return it }
        }
        return ProviderThumbShape.RECTANGLE
    }

    fun recordDimensions(
        context: Context,
        pluginId: String?,
        scopeKey: String?,
        width: Int,
        height: Int
    ) {
        if (width < 24 || height < 24) return
        val ratio = width.toFloat() / height.toFloat()
        val isRectVote = ratio >= 1.12f
        val isPortVote = ratio <= 0.90f
        if (!isRectVote && !isPortVote) return

        ensureLoaded(context)
        var newScopeShape: ProviderThumbShape? = null
        var newProviderShape: ProviderThumbShape? = null
        var persistShape: ProviderThumbShape? = null

        synchronized(this) {
            if (!scopeKey.isNullOrBlank()) {
                val sb = scopeVotes.getOrPut(scopeKey) { Votes() }
                if (isRectVote) sb.rect++ else sb.port++
                if (sb.rect != sb.port) {
                    newScopeShape = if (sb.port > sb.rect) ProviderThumbShape.PORTRAIT else ProviderThumbShape.RECTANGLE
                }
            }
            if (!pluginId.isNullOrBlank()) {
                val pb = providerVotes.getOrPut(pluginId) { Votes() }
                if (isRectVote) pb.rect++ else pb.port++
                val currentSaved = providerShapes[pluginId]
                if (currentSaved == null && pb.rect != pb.port) {
                    newProviderShape = if (pb.port > pb.rect) ProviderThumbShape.PORTRAIT else ProviderThumbShape.RECTANGLE
                } else if (abs(pb.rect - pb.port) >= 2) {
                    val winner = if (pb.port > pb.rect) ProviderThumbShape.PORTRAIT else ProviderThumbShape.RECTANGLE
                    newProviderShape = winner
                    persistShape = winner
                }
            }
        }

        if (!scopeKey.isNullOrBlank() && newScopeShape != null && scopeShapes[scopeKey] != newScopeShape) {
            scopeShapes[scopeKey] = newScopeShape!!
        }
        if (!pluginId.isNullOrBlank() && newProviderShape != null && providerShapes[pluginId] != newProviderShape) {
            providerShapes[pluginId] = newProviderShape!!
        }
        if (!pluginId.isNullOrBlank() && persistShape != null) {
            prefs?.edit()?.putString(pluginId, persistShape!!.name)?.apply()
        }
    }
}

/**
 * High-resolution provider thumbnail downloader & disk cache.
 * Upgrades small CDN thumbnail variants (TMDB, IMDb/Amazon, WordPress, YouTube, AniList, GoogleUserContent),
 * passes site Referer + [PluginCookieJar] cookies, and decodes clean ARGB_8888 bitmaps up to [maxSidePx].
 */
internal object ProviderThumbnailLoader {
    private const val DIR = "provider_hq_thumbs"
    private const val MAX_DISK_BYTES = 72L * 1024L * 1024L
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    private val memory = object : LruCache<String, Bitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L) / 10L).toInt().coerceIn(16 * 1024, 64 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun trimMemory(level: Int) {
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE -> memory.evictAll()
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> memory.trimToSize(memory.maxSize() / 4)
        }
    }

    private val aspectMemory = ConcurrentHashMap<String, Float>()

    private val TMDB_RE = Regex("(image\\.tmdb\\.org/t/p/)(w\\d+|h\\d+|original)(/)", RegexOption.IGNORE_CASE)
    private val AMAZON_RE = Regex("\\._V1_[^/]*?(\\.(?:jpg|jpeg|png|webp))$", RegexOption.IGNORE_CASE)
    private val WP_SIZE_RE = Regex("-\\d{2,4}x\\d{2,4}(\\.(?:jpg|jpeg|png|webp))(?=$|\\?)", RegexOption.IGNORE_CASE)
    private val ANILIST_RE = Regex("(anilistcdn/media/[^/]+/cover/)(small|medium)(/)", RegexOption.IGNORE_CASE)
    private val GGC_EQ_RE = Regex("=(?:s|w)\\d+[^&/?#]*$", RegexOption.IGNORE_CASE)
    private val BLOGGER_SEG_RE = Regex("/s\\d+(?:-c)?(?=/[^/]+$)", RegexOption.IGNORE_CASE)

    fun candidates(url: String, maxSidePx: Int): List<String> {
        val out = LinkedHashSet<String>()
        val ytId = when {
            url.contains("i.ytimg.com/vi/") || url.contains("img.youtube.com/vi/") ->
                url.substringAfter("/vi/").substringBefore("/")
            url.contains("/vi_webp/") -> url.substringAfter("/vi_webp/").substringBefore("/")
            else -> null
        }?.takeIf { it.length in 8..16 }
        if (ytId != null) {
            out.add("https://i.ytimg.com/vi/$ytId/maxresdefault.jpg")
            out.add("https://i.ytimg.com/vi/$ytId/hq720.jpg")
            out.add("https://i.ytimg.com/vi/$ytId/sddefault.jpg")
        }
        if (TMDB_RE.containsMatchIn(url)) {
            val size = if (maxSidePx > 960) "w1280" else "w780"
            out.add(TMDB_RE.replace(url, "$1$size$3"))
        }
        if (AMAZON_RE.containsMatchIn(url)) {
            out.add(AMAZON_RE.replace(url, "._V1_FMjpg_UX1000_$1"))
            out.add(AMAZON_RE.replace(url, "._V1_$1"))
        }
        if (WP_SIZE_RE.containsMatchIn(url)) {
            out.add(WP_SIZE_RE.replace(url, "$1"))
        }
        if (ANILIST_RE.containsMatchIn(url)) {
            out.add(ANILIST_RE.replace(url, "$1large$3"))
        }
        if ((url.contains("googleusercontent.com") || url.contains("ggpht.com")) && GGC_EQ_RE.containsMatchIn(url)) {
            out.add(GGC_EQ_RE.replace(url, "=w1000"))
        }
        if (BLOGGER_SEG_RE.containsMatchIn(url)) {
            out.add(BLOGGER_SEG_RE.replace(url, "/s1000"))
        }
        out.add(url)
        return out.toList()
    }

    private fun key(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun dir(context: Context): File = File(context.cacheDir, DIR).apply { mkdirs() }

    private fun originOf(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return try {
            val u = URL(raw)
            "${u.protocol}://${u.host}/"
        } catch (_: Throwable) {
            null
        }
    }

    private fun decode(bytes: ByteArray, maxSidePx: Int, candidateUrl: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (bounds.outWidth <= 120 && bounds.outHeight <= 90 &&
            (candidateUrl.contains("maxresdefault") || candidateUrl.contains("hq720") || candidateUrl.contains("sddefault"))
        ) {
            return null
        }
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / (sample * 2) >= maxSidePx) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun download(context: Context, candidate: String, referer: String?): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            PluginCookieJar.attach(context)
            conn = (URL(candidate).openConnection() as? HttpURLConnection) ?: return null
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", "image/webp,image/apng,image/jpeg,image/*,*/*;q=0.8")
            val ref = originOf(referer) ?: originOf(candidate)
            if (ref != null) conn.setRequestProperty("Referer", ref)
            val cookie = PluginCookieJar.header(candidate, null)
            if (cookie.isNotBlank()) conn.setRequestProperty("Cookie", cookie)
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size < 512) null else bytes
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun trimDisk(context: Context) {
        val files = dir(context).listFiles { f -> f.isFile }.orEmpty()
        var total = files.sumOf { it.length() }
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_DISK_BYTES) break
            total -= f.length()
            f.delete()
        }
    }

    fun peekCached(url: String, maxSidePx: Int): Bitmap? {
        if (url.isBlank()) return null
        return memory.get("$maxSidePx|$url")?.takeUnless { it.isRecycled }
    }

    suspend fun load(
        context: Context,
        url: String,
        refererUrl: String? = null,
        maxSidePx: Int = 900
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val cacheKey = "$maxSidePx|$url"
        memory.get(cacheKey)?.let { if (!it.isRecycled) return@withContext it }
        if (!url.startsWith("http", ignoreCase = true)) {
            val localFile = File(url)
            val bmp = if (localFile.isFile) runCatching { decode(localFile.readBytes(), maxSidePx, url) }.getOrNull() else null
            if (bmp != null) {
                memory.put(cacheKey, bmp)
                aspectMemory[url] = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
            }
            return@withContext bmp
        }
        val app = context.applicationContext
        for (candidate in candidates(url, maxSidePx)) {
            val file = File(dir(app), key(candidate))
            var bytes: ByteArray? = if (file.isFile && file.length() > 0L) runCatching { file.readBytes() }.getOrNull() else null
            if (bytes == null) {
                bytes = download(app, candidate, refererUrl)
                if (bytes != null) {
                    runCatching {
                        val tmp = File(dir(app), key(candidate) + ".tmp")
                        tmp.writeBytes(bytes)
                        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
                        trimDisk(app)
                    }
                }
            }
            val bmp = bytes?.let { runCatching { decode(it, maxSidePx, candidate) }.getOrNull() }
            if (bmp != null) {
                memory.put(cacheKey, bmp)
                aspectMemory[url] = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                return@withContext bmp
            }
        }
        null
    }
}

/**
 * Sharp provider thumbnail with auto aspect-ratio voting and anti-crop backdrop fitting.
 * When a thumbnail's ratio differs strongly from its container (`> 1.42x`, e.g. a portrait poster
 * inside a landscape slot or vice versa), it uses a blurred edge-fill background + crisp `ContentScale.Fit`
 * instead of chopping off artwork/text.
 */
@Composable
internal fun ProviderThumbImage(
    url: String?,
    pluginId: String?,
    modifier: Modifier = Modifier,
    scopeKey: String? = null,
    refererUrl: String? = null,
    alignment: Alignment = Alignment.Center,
    maxSidePx: Int = 900,
    placeholder: @Composable () -> Unit = {}
) {
    val context = LocalContext.current.applicationContext
    val cleanUrl = url?.trim().takeIf { !it.isNullOrBlank() }
    var bitmap by remember(cleanUrl, maxSidePx) {
        mutableStateOf(cleanUrl?.let { ProviderThumbnailLoader.peekCached(it, maxSidePx) })
    }
    LaunchedEffect(cleanUrl, pluginId, scopeKey, refererUrl, maxSidePx) {
        val loaded = if (cleanUrl == null) null else {
            bitmap ?: ProviderThumbnailLoader.load(context, cleanUrl, refererUrl, maxSidePx)
        }
        bitmap = loaded
        if (loaded != null && !loaded.isRecycled) {
            ProviderThumbShapeStore.recordDimensions(context, pluginId, scopeKey, loaded.width, loaded.height)
        }
    }
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val shown = bitmap
        if (shown != null && !shown.isRecycled) {
            val boxRatio = (maxWidth.value / maxHeight.value.coerceAtLeast(1f)).coerceAtLeast(0.1f)
            val imgRatio = (shown.width.toFloat() / shown.height.toFloat().coerceAtLeast(1f)).coerceAtLeast(0.1f)
            val mismatch = maxOf(imgRatio / boxRatio, boxRatio / imgRatio)
            val imgBitmap = remember(shown) { shown.asImageBitmap() }
            if (mismatch > 1.42f) {
                Image(
                    bitmap = imgBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.44f,
                    modifier = Modifier.matchParentSize().blur(18.dp)
                )
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.30f))
                )
                Image(
                    bitmap = imgBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                Image(
                    bitmap = imgBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = alignment,
                    modifier = Modifier.matchParentSize()
                )
            }
        } else {
            placeholder()
        }
    }
}
