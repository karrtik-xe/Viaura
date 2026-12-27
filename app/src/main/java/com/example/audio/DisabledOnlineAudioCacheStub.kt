package com.example.player

import android.content.Context
import android.util.Log
import com.example.download.CancelToken
import com.example.download.HttpFetch
import com.example.download.PlanPart
import com.example.util.OnlineMusicService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Persistent LRU disk cache for Online Audio:
 * - Retains both recently PLAYED tracks and the upcoming 3 tracks across app restarts.
 * - Enforces a single configurable size limit ([MAX_CACHE_BYTES] = 250 MB) with LRU eviction.
 * - Refreshes expired stream URLs on app startup and every 6 hours ([URL_REFRESH_INTERVAL_MS])
 *   WITHOUT ever deleting cached `.audio` files during URL refresh.
 */
object OnlineAudioCache {
    private const val TAG = "OnlineAudioCache"
    private const val DIR_NAME = "online_audio_cache"
    private const val INDEX_FILE = "cache_index.json"

    /** Single source of truth for disk cache limit (250 MB). */
    const val MAX_CACHE_BYTES: Long = 250L * 1024L * 1024L

    /** Refresh interval & expiry window for YouTube stream URLs (6 hours). */
    const val URL_REFRESH_INTERVAL_MS: Long = 6L * 60L * 60L * 1000L

    private const val MAX_TRACK_MS = 15L * 60_000L
    private const val META_LAST_CHECK_KEY = "_last_url_check_ms"

    private val running = ConcurrentHashMap<String, CancelToken>()
    private val indexLock = Any()
    private val refreshMutex = Mutex()
    @Volatile private var schedulerStarted = false

    private fun dir(context: Context): File =
        File(context.applicationContext.cacheDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun indexFile(context: Context): File = File(dir(context), INDEX_FILE)

    private fun key(videoUrl: String): String =
        MessageDigest.getInstance("MD5").digest(videoUrl.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun fileForKey(context: Context, k: String): File = File(dir(context), "$k.audio")

    private fun fileFor(context: Context, videoUrl: String): File = fileForKey(context, key(videoUrl))

    private fun readIndexLocked(context: Context): JSONObject {
        val f = indexFile(context)
        if (!f.exists()) return JSONObject()
        return try { JSONObject(f.readText(Charsets.UTF_8)) } catch (_: Throwable) { JSONObject() }
    }

    private fun writeIndexLocked(context: Context, obj: JSONObject) {
        try {
            val f = indexFile(context)
            val tmp = File(f.parentFile, "$INDEX_FILE.tmp")
            tmp.writeText(obj.toString(), Charsets.UTF_8)
            tmp.renameTo(f)
        } catch (_: Throwable) {}
    }

    /** Returns the fully downloaded local `.audio` copy for [videoUrl] and updates its LRU access timestamp. */
    fun cachedFile(context: Context, videoUrl: String): File? {
        val clean = videoUrl.removePrefix("online://")
        if (clean.isBlank()) return null
        val f = fileFor(context, clean)
        if (!HttpFetch.isDone(f) || f.length() <= 0L) return null
        val k = key(clean)
        synchronized(indexLock) {
            val idx = readIndexLocked(context)
            val entry = idx.optJSONObject(k) ?: JSONObject().put("url", clean)
            entry.put("lastAccessMs", System.currentTimeMillis())
            entry.put("sizeBytes", f.length())
            idx.put(k, entry)
            writeIndexLocked(context, idx)
        }
        return f
    }

    /** Returns a non-expired direct stream URL if cached within the last 6 hours, else null. */
    fun cachedStreamUrl(context: Context, videoUrl: String): String? {
        val clean = videoUrl.removePrefix("online://")
        if (clean.isBlank()) return null
        val k = key(clean)
        val now = System.currentTimeMillis()
        synchronized(indexLock) {
            val idx = readIndexLocked(context)
            val entry = idx.optJSONObject(k) ?: return null
            val streamUrl = entry.optString("streamUrl").takeIf { it.startsWith("http") } ?: return null
            val updatedAt = entry.optLong("streamUpdatedAtMs", 0L)
            if (updatedAt <= 0L || now - updatedAt >= URL_REFRESH_INTERVAL_MS) return null
            entry.put("lastAccessMs", now)
            idx.put(k, entry)
            writeIndexLocked(context, idx)
            return streamUrl
        }
    }

    /** Records a freshly resolved stream URL + metadata for [videoUrl] so it participates in 6h expiry checks. */
    fun recordStreamUrl(
        context: Context,
        videoUrl: String,
        streamUrl: String,
        title: String = "",
        artist: String = "",
        durationMs: Long = 0L
    ) {
        val clean = videoUrl.removePrefix("online://")
        if (clean.isBlank() || !streamUrl.startsWith("http")) return
        val k = key(clean)
        val now = System.currentTimeMillis()
        synchronized(indexLock) {
            val idx = readIndexLocked(context)
            val entry = idx.optJSONObject(k) ?: JSONObject()
            entry.put("url", clean)
            entry.put("streamUrl", streamUrl)
            entry.put("streamUpdatedAtMs", now)
            entry.put("lastAccessMs", now)
            if (title.isNotBlank()) entry.put("title", title)
            if (artist.isNotBlank()) entry.put("artist", artist)
            if (durationMs > 0L) entry.put("durationMs", durationMs)
            idx.put(k, entry)
            writeIndexLocked(context, idx)
        }
    }

    /** Clears only the cached direct stream URL so stale/expired CDN links are re-resolved cleanly. */
    fun invalidateStreamUrl(context: Context, videoUrl: String) {
        val clean = videoUrl.removePrefix("online://")
        if (clean.isBlank()) return
        val k = key(clean)
        synchronized(indexLock) {
            val idx = readIndexLocked(context)
            val entry = idx.optJSONObject(k) ?: return
            var dirty = false
            if (entry.has("streamUrl")) { entry.remove("streamUrl"); dirty = true }
            if (entry.has("streamUpdatedAtMs")) { entry.remove("streamUpdatedAtMs"); dirty = true }
            if (dirty) {
                idx.put(k, entry)
                writeIndexLocked(context, idx)
            }
        }
    }

    fun delete(context: Context, videoUrl: String) {
        val clean = videoUrl.removePrefix("online://")
        val k = key(clean)
        running.remove(k)?.cancel()
        removeFiles(fileForKey(context, k))
        synchronized(indexLock) {
            val idx = readIndexLocked(context)
            if (idx.has(k)) {
                idx.remove(k)
                writeIndexLocked(context, idx)
            }
        }
    }

    private fun removeFiles(f: File) {
        runCatching { f.delete() }
        runCatching { File(f.path + ".done").delete() }
        runCatching { File(f.path + ".chunks").delete() }
    }

    /**
     * Cancels unrelated in-flight preloads outside [keepUrls], while retaining previously PLAYED cached files
     * on disk up to [MAX_CACHE_BYTES] using LRU eviction.
     */
    fun retainOnly(context: Context, keepUrls: Collection<String>) {
        val keep = keepUrls.map { key(it.removePrefix("online://")) }.toSet()
        running.keys.filter { it !in keep }.forEach { k -> running.remove(k)?.cancel() }
        synchronized(indexLock) {
            enforceLruLimitLocked(context, protectedKeys = keep)
        }
    }

    private fun enforceLruLimitLocked(context: Context, protectedKeys: Set<String> = emptySet()) {
        val cacheDir = dir(context)
        val files = cacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(".audio") }.orEmpty()
        if (files.isEmpty()) return

        val idx = readIndexLocked(context)
        val items = files.map { f ->
            val k = f.nameWithoutExtension
            val entry = idx.optJSONObject(k)
            val accessMs = entry?.optLong("lastAccessMs", 0L)?.takeIf { it > 0L } ?: f.lastModified()
            Triple(k, f, accessMs)
        }.sortedBy { it.third } // oldest access first (LRU)

        var totalBytes = items.sumOf { (_, f, _) ->
            f.length() +
                (File(f.path + ".done").takeIf { it.exists() }?.length() ?: 0L) +
                (File(f.path + ".chunks").takeIf { it.exists() }?.length() ?: 0L)
        }
        var changed = false

        // First evict unprotected oldest entries until <= MAX_CACHE_BYTES
        for ((k, f, _) in items) {
            if (totalBytes <= MAX_CACHE_BYTES) break
            if (k in protectedKeys) continue
            val sz = f.length()
            removeFiles(f)
            totalBytes = (totalBytes - sz).coerceAtLeast(0L)
            if (idx.has(k)) {
                idx.remove(k)
                changed = true
            }
        }
        // If even protected entries exceed the limit, evict oldest overall
        if (totalBytes > MAX_CACHE_BYTES) {
            for ((k, f, _) in items) {
                if (totalBytes <= MAX_CACHE_BYTES) break
                if (!f.exists()) continue
                val sz = f.length()
                removeFiles(f)
                totalBytes = (totalBytes - sz).coerceAtLeast(0L)
                if (idx.has(k)) {
                    idx.remove(k)
                    changed = true
                }
            }
        }
        if (changed) writeIndexLocked(context, idx)
    }

    /**
     * Downloads the audio of [videoUrl] from [streamUrl] cleanly into the persistent LRU cache.
     * Enforces [MAX_CACHE_BYTES] (250 MB) after download.
     */
    suspend fun prefetch(
        context: Context,
        videoUrl: String,
        streamUrl: String,
        durationMs: Long,
        title: String = "",
        artist: String = ""
    ): Boolean {
        val clean = videoUrl.removePrefix("online://")
        if (streamUrl.isBlank() || !streamUrl.startsWith("http") || clean.isBlank()) return false
        if (durationMs > MAX_TRACK_MS) return false
        recordStreamUrl(context, clean, streamUrl, title, artist, durationMs)
        cachedFile(context, clean)?.let { return true }
        val k = key(clean)
        val token = CancelToken()
        if (running.putIfAbsent(k, token) != null) return false
        val dest = fileForKey(context, k)
        return try {
            val part = PlanPart(role = "audio", url = streamUrl, chunkSize = 4L * 1024 * 1024)
            HttpFetch.download(context.applicationContext, part, dest, token, AtomicLong(0L), AtomicLong(0L), connections = 3)
            val ok = HttpFetch.isDone(dest) && dest.length() > 0L
            if (ok) {
                synchronized(indexLock) {
                    val idx = readIndexLocked(context)
                    val entry = idx.optJSONObject(k) ?: JSONObject().put("url", clean)
                    entry.put("lastAccessMs", System.currentTimeMillis())
                    entry.put("sizeBytes", dest.length())
                    idx.put(k, entry)
                    writeIndexLocked(context, idx)
                    enforceLruLimitLocked(context, setOf(k))
                }
            }
            ok
        } catch (e: kotlinx.coroutines.CancellationException) {
            token.cancel()
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Prefetch failed: ${t.message}")
            removeFiles(dest)
            false
        } finally {
            running.remove(k, token)
        }
    }

    /**
     * Refreshes ONLY expired stream URLs (>= 6 hours old) in cache metadata without ever deleting cached `.audio` files.
     * Safe to invoke on app startup and every 6 hours.
     */
    suspend fun refreshExpiredUrlsIfNeeded(
        context: Context,
        forceCheck: Boolean = false,
        onRefreshed: ((watchUrl: String, newStreamUrl: String) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            val appCtx = context.applicationContext
            val now = System.currentTimeMillis()
            val expired = ArrayList<Triple<String, String, String>>() // key, watchUrl, title|artist
            synchronized(indexLock) {
                val idx = readIndexLocked(appCtx)
                val lastCheck = idx.optLong(META_LAST_CHECK_KEY, 0L)
                if (!forceCheck && lastCheck > 0L && now - lastCheck < URL_REFRESH_INTERVAL_MS) {
                    return@withContext
                }
                val keys = idx.keys().asSequence().toList()
                for (k in keys) {
                    if (k == META_LAST_CHECK_KEY) continue
                    val entry = idx.optJSONObject(k) ?: continue
                    val watchUrl = entry.optString("url").takeIf { it.isNotBlank() } ?: continue
                    val updatedAt = entry.optLong("streamUpdatedAtMs", 0L)
                    // Refresh only if streamUrl has expired (>= 6 hours); never remove cached audio files
                    if (updatedAt == 0L || now - updatedAt >= URL_REFRESH_INTERVAL_MS) {
                        val title = entry.optString("title")
                        val artist = entry.optString("artist")
                        expired.add(Triple(k, watchUrl, "$title\u0000$artist"))
                    }
                }
                idx.put(META_LAST_CHECK_KEY, now)
                writeIndexLocked(appCtx, idx)
            }
            for ((k, watchUrl, ta) in expired) {
                val parts = ta.split('\u0000')
                val title = parts.getOrNull(0).orEmpty()
                val artist = parts.getOrNull(1).orEmpty()
                val freshUrl = try {
                    OnlineMusicService.resolveStreamUrl(watchUrl, title.ifBlank { null }, artist.ifBlank { null })
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                if (!freshUrl.isNullOrBlank()) {
                    synchronized(indexLock) {
                        val idx = readIndexLocked(appCtx)
                        val entry = idx.optJSONObject(k) ?: JSONObject().put("url", watchUrl)
                        entry.put("streamUrl", freshUrl)
                        entry.put("streamUpdatedAtMs", System.currentTimeMillis())
                        idx.put(k, entry)
                        writeIndexLocked(appCtx, idx)
                    }
                    onRefreshed?.invoke(watchUrl, freshUrl)
                }
            }
        }
    }

    /** Starts an app-lifetime loop checking every 6 hours to refresh expired stream URLs (runs once immediately on start). */
    fun startPeriodicUrlRefresh(scope: kotlinx.coroutines.CoroutineScope, context: Context) {
        if (schedulerStarted) return
        synchronized(this) {
            if (schedulerStarted) return
            schedulerStarted = true
        }
        val appCtx = context.applicationContext
        scope.launch(Dispatchers.IO) {
            runCatching { refreshExpiredUrlsIfNeeded(appCtx, forceCheck = true) }
            while (isActive) {
                delay(URL_REFRESH_INTERVAL_MS)
                runCatching { refreshExpiredUrlsIfNeeded(appCtx, forceCheck = true) }
            }
        }
    }
}
