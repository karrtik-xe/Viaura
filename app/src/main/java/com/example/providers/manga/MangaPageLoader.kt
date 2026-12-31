package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.example.util.media.MediaPlayback
import com.example.util.media.MediaStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/*
 * Manga page download + decode: RAM LRU cache, 80 MB disk cache, one in-flight request per page.
 * Feature: Manga reader. Entry point: MangaChapterReader.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

private val mangaClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

private class PageCache(maxBytes: Int) : LruCache<String, List<Bitmap>>(maxBytes) {
    override fun sizeOf(key: String, value: List<Bitmap>): Int = value.sumOf { it.byteCount }.coerceAtLeast(1)
}

private val pageCache = PageCache((Runtime.getRuntime().maxMemory() / 6L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())

/** Loads run here, not in the page composable: scrolling a page away must not fail the request another caller waits for. */
private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val inflightPages = ConcurrentHashMap<String, Deferred<List<Bitmap>?>>()

/** width / height of every page seen, so a placeholder has the final size and the list does not jump. */
private val pageRatios = ConcurrentHashMap<String, Float>()

private const val SLICE_HEIGHT_PX = 2400
private const val DISK_CACHE_MAX_BYTES = 80L * 1024L * 1024L

internal fun peekMangaPage(url: String, targetWidth: Int): List<Bitmap>? = pageCache.get("$url|$targetWidth")

internal fun mangaPageRatio(url: String): Float? = pageRatios[url]

private fun diskFileFor(context: Context, url: String): File {
    val dir = File(context.cacheDir, "manga_pages").apply { mkdirs() }
    val digest = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
    return File(dir, "$digest.img")
}

private fun trimDiskCache(context: Context) {
    runCatching {
        val dir = File(context.cacheDir, "manga_pages")
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= DISK_CACHE_MAX_BYTES) break
            total -= f.length()
            f.delete()
        }
    }
}

private fun decodeSlices(bytes: ByteArray, targetWidth: Int): List<Bitmap>? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    val slices = if (bmp.height <= SLICE_HEIGHT_PX * 3 / 2) {
        listOf(bmp)
    } else {
        val out = ArrayList<Bitmap>()
        var y = 0
        while (y < bmp.height) {
            val h = minOf(SLICE_HEIGHT_PX, bmp.height - y)
            out.add(Bitmap.createBitmap(bmp, 0, y, bmp.width, h))
            y += h
        }
        bmp.recycle()
        out
    }
    // upload to the GPU ahead of the first frame, so a page sliding in does not stutter
    slices.forEach { it.prepareToDraw() }
    return slices
}

private fun fetchPageBytes(context: Context, page: MediaStream): ByteArray? {
    val cached = diskFileFor(context, page.link)
    if (cached.isFile && cached.length() > 128L) {
        cached.setLastModified(System.currentTimeMillis())
        return runCatching { cached.readBytes() }.getOrNull()
    }
    return try {
        val b = Request.Builder().url(page.link)
        if (page.headers.keys.none { it.equals("User-Agent", true) }) b.header("User-Agent", MediaPlayback.STREAM_UA)
        for ((k, v) in page.headers) try { b.header(k, v) } catch (_: Throwable) {}
        mangaClient.newCall(b.build()).execute().use { r ->
            if (r.code in 400..499) return null // don't waste data retrying dead links
            val bytes = if (r.isSuccessful) r.body?.bytes() else null
            if (bytes != null && bytes.size > 128) {
                runCatching {
                    cached.writeBytes(bytes)
                    trimDiskCache(context)
                }
            }
            bytes
        }
    } catch (_: Throwable) {
        null
    }
}

/** Deduplicated loader: RAM cache -> Disk cache -> single in-flight network request. */
internal suspend fun loadMangaPage(context: Context, page: MediaStream, targetWidth: Int): List<Bitmap>? {
    val key = "${page.link}|$targetWidth"
    pageCache.get(key)?.let { return it }
    val app = context.applicationContext
    val fresh = loaderScope.async(start = CoroutineStart.LAZY) {
        try {
            val slices = fetchPageBytes(app, page)?.let { decodeSlices(it, targetWidth) }
            if (slices != null) {
                pageRatios[page.link] = slices.first().width.toFloat() / slices.sumOf { it.height }.coerceAtLeast(1)
                pageCache.put(key, slices)
            }
            slices
        } catch (_: Throwable) {
            null
        }
    }
    val job = inflightPages.putIfAbsent(key, fresh) ?: fresh
    if (job === fresh) fresh.invokeOnCompletion { inflightPages.remove(key, fresh) } else fresh.cancel()
    return job.await()
}

/** "Preload all": only download to the disk cache (decoding a whole chapter would not fit in RAM). */
internal suspend fun downloadMangaPage(context: Context, page: MediaStream) {
    withContext(Dispatchers.IO) { fetchPageBytes(context, page) }
}

/** Reads cached original page bytes first; fetches once only when missing (used by Manga Translate). */
internal suspend fun readOrFetchMangaPageBytes(context: Context, page: MediaStream): ByteArray? =
    withContext(Dispatchers.IO) { fetchPageBytes(context.applicationContext, page) }
