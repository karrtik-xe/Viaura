package com.example.library.cleaner

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.example.ui.screens.VideoFolderScanner
import com.example.util.AudioLibraryCache
import com.example.util.PlaybackHistoryManager
import com.example.util.VideoLibraryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale

data class CleanerMediaFile(
    val id: Long,
    val uri: Uri,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val dateModified: Long,
    val resolution: String,
    val watchedFraction: Float,
    val isAudio: Boolean
)

data class DuplicateGroup(
    val key: String,
    val title: String,
    val items: List<CleanerMediaFile>,
    val isExactHash: Boolean
) {
    val wastedBytes: Long
        get() = if (items.size <= 1) 0L else items.sortedByDescending { it.sizeBytes }.drop(1).sumOf { it.sizeBytes }
}

data class StorageCleanerScanResult(
    val totalFilesScanned: Int,
    val totalBytesScanned: Long,
    val exactDuplicates: List<DuplicateGroup>,
    val similarTitleGroups: List<DuplicateGroup>,
    val largeOrWatchedFiles: List<CleanerMediaFile>
) {
    val totalRecoverableBytes: Long
        get() = exactDuplicates.sumOf { it.wastedBytes }
}

object StorageCleanerEngine {
    suspend fun scan(context: Context): StorageCleanerScanResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val allFiles = ArrayList<CleanerMediaFile>()

        val folders = runCatching { VideoFolderScanner.scanVideoFolders(appCtx) }.getOrDefault(emptyList())
        val seenPaths = HashSet<String>()
        for (folder in folders) {
            for (v in folder.videos) {
                if (v.isOnline || v.path.isBlank() || !seenPaths.add(v.path)) continue
                val progress = PlaybackHistoryManager.getProgressFraction(appCtx, v.id, v.path, v.uri.toString(), v.displayName)
                allFiles.add(
                    CleanerMediaFile(
                        id = v.id,
                        uri = v.uri,
                        name = v.displayName,
                        path = v.path,
                        sizeBytes = v.sizeBytes,
                        dateModified = v.dateModified,
                        resolution = v.resolution,
                        watchedFraction = progress,
                        isAudio = false
                    )
                )
            }
        }

        val audioTracks = runCatching { AudioLibraryCache.getOrScanAudio(appCtx, force = false) }.getOrDefault(emptyList())
        for (a in audioTracks) {
            if (a.path.startsWith("online") || a.path.isBlank() || !seenPaths.add(a.path)) continue
            allFiles.add(
                CleanerMediaFile(
                    id = a.id,
                    uri = a.uri,
                    name = a.title,
                    path = a.path,
                    sizeBytes = a.sizeBytes,
                    dateModified = a.dateModified,
                    resolution = a.format,
                    watchedFraction = 0f,
                    isAudio = true
                )
            )
        }

        // 1. Exact Duplicates (same size + fast partial SHA-256 of head/mid/tail)
        val exactGroups = ArrayList<DuplicateGroup>()
        val bySize = allFiles.filter { it.sizeBytes > 4096L }.groupBy { it.sizeBytes }
        for ((size, group) in bySize) {
            if (group.size < 2) continue
            val byHash = group.groupBy { fastPartialHash(appCtx, it, size) }
            for ((hash, dupes) in byHash) {
                if (hash.isNotBlank() && dupes.size >= 2) {
                    exactGroups.add(
                        DuplicateGroup(
                            key = "exact_${size}_$hash",
                            title = dupes.first().name,
                            items = dupes.sortedByDescending { it.dateModified },
                            isExactHash = true
                        )
                    )
                }
            }
        }

        val exactPaths = exactGroups.flatMap { it.items }.mapTo(HashSet()) { it.path }

        // 2. Similar Title / Quality Variants (excluding exact duplicates already grouped)
        val similarGroups = ArrayList<DuplicateGroup>()
        val byNormName = allFiles
            .filter { !it.isAudio && it.path !in exactPaths }
            .groupBy { normalizeTitle(it.name) }
        for ((norm, group) in byNormName) {
            if (norm.length >= 4 && group.size >= 2) {
                similarGroups.add(
                    DuplicateGroup(
                        key = "sim_$norm",
                        title = norm.replaceFirstChar { it.titlecase(Locale.getDefault()) },
                        items = group.sortedByDescending { it.sizeBytes },
                        isExactHash = false
                    )
                )
            }
        }

        // 3. Large (>= 200 MB) or Watched (>= 90%) Videos
        val largeOrWatched = allFiles
            .filter { !it.isAudio && (it.sizeBytes >= 200L * 1024L * 1024L || it.watchedFraction >= 0.90f) }
            .sortedWith(compareByDescending<CleanerMediaFile> { it.watchedFraction >= 0.90f }.thenByDescending { it.sizeBytes })

        StorageCleanerScanResult(
            totalFilesScanned = allFiles.size,
            totalBytesScanned = allFiles.sumOf { it.sizeBytes },
            exactDuplicates = exactGroups.sortedByDescending { it.wastedBytes },
            similarTitleGroups = similarGroups.sortedByDescending { it.wastedBytes },
            largeOrWatchedFiles = largeOrWatched
        )
    }

    private fun fastPartialHash(context: Context, item: CleanerMediaFile, size: Long): String {
        val md = MessageDigest.getInstance("SHA-256")
        val chunk = 65536
        val f = File(item.path)
        if (f.isFile && f.canRead()) {
            return runCatching {
                RandomAccessFile(f, "r").use { raf ->
                    val buf = ByteArray(chunk)
                    val n1 = raf.read(buf)
                    if (n1 > 0) md.update(buf, 0, n1)
                    if (size > chunk * 2L) {
                        raf.seek(size / 2L)
                        val n2 = raf.read(buf)
                        if (n2 > 0) md.update(buf, 0, n2)
                    }
                    if (size > chunk.toLong()) {
                        raf.seek((size - chunk).coerceAtLeast(0L))
                        val n3 = raf.read(buf)
                        if (n3 > 0) md.update(buf, 0, n3)
                    }
                    md.digest().joinToString("") { "%02x".format(it) }.take(16)
                }
            }.getOrDefault("")
        }
        return runCatching {
            context.contentResolver.openInputStream(item.uri)?.use { input ->
                val buf = ByteArray(chunk)
                val n = input.read(buf)
                if (n > 0) md.update(buf, 0, n)
                md.digest().joinToString("") { "%02x".format(it) }.take(16)
            } ?: ""
        }.getOrDefault("")
    }

    private fun normalizeTitle(raw: String): String {
        var s = raw.substringBeforeLast('.').lowercase(Locale.ROOT)
        s = s.replace(Regex("\\[[^]]*]|\\([^)]*\\)"), " ")
        s = s.replace(Regex("\\b(2160p|1080p|720p|480p|360p|4k|uhd|hdr|hevc|x264|x265|h264|h265|10bit|webrip|web-dl|bluray|bdrip|aac|dts|flac|dubbed|subbed)\\b"), " ")
        s = s.replace(Regex("[._-]+"), " ").replace(Regex("\\s+"), " ").trim()
        return s
    }

    suspend fun deleteFiles(context: Context, files: List<CleanerMediaFile>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        var deletedCount = 0
        var freedBytes = 0L
        for (item in files) {
            var ok = false
            val f = File(item.path)
            if (f.exists() && runCatching { f.delete() }.getOrDefault(false)) {
                ok = true
                runCatching {
                    val contentUri = if (item.isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    context.contentResolver.delete(contentUri, "${MediaStore.MediaColumns.DATA}=?", arrayOf(item.path))
                }
            } else if (item.uri != Uri.EMPTY) {
                ok = runCatching { context.contentResolver.delete(item.uri, null, null) > 0 }.getOrDefault(false)
            }
            if (ok) {
                deletedCount++
                freedBytes += item.sizeBytes
            }
        }
        if (deletedCount > 0) {
            runCatching { VideoLibraryCache.invalidateCache(context) }
            runCatching { AudioLibraryCache.invalidateCache(context) }
        }
        deletedCount to freedBytes
    }
}
