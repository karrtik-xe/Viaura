package com.example.download

import android.content.Context
import android.net.Uri
import com.example.util.archive.ArchiveEngine
import com.example.util.archive.ArchiveKind
import com.example.util.archive.ArchiveSource
import com.example.util.archive.ArchiveStore
import com.example.util.archive.ArchiveStreamServer
import com.example.util.archive.HttpArchiveSource
import com.example.util.archive.UriArchiveSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

/**
 * Extracts and downloads a single video/episode entry from a local or remote `archive://` playlist item
 * using HTTP Range (when stored uncompressed in a remote ZIP) or sequential archive entry streaming.
 * Feature: Direct Archive Single-Episode Download.
 * Entry point: `download/DownloadQueueManager.kt`.
 */
internal object ArchiveEpisodeDownloader {

    /** Creates a single-part [DownloadPlan] + metadata tuple ready for [DownloadManager.enqueuePlan]. */
    fun buildPlan(context: Context, archivePath: String, titleOverride: String?, groupOverride: String?): Pair<DownloadPlan, Long>? {
        val (id, index) = ArchiveStore.parsePath(archivePath) ?: return null
        val record = ArchiveStore.get(context, id) ?: return null
        val entry = record.entries.getOrNull(index) ?: return null
        val rawName = entry.name.substringAfterLast('/')
        val ext = rawName.substringAfterLast('.', "mkv").lowercase()
        val displayTitle = titleOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: rawName.substringBeforeLast('.').ifBlank { "Episode ${index + 1}" }
        val group = groupOverride?.trim()?.takeIf { it.isNotBlank() } ?: record.displayName
        val part = PlanPart(
            role = "muxed",
            url = archivePath,
            headers = if (!record.userAgent.isNullOrBlank()) mapOf("User-Agent" to record.userAgent) else emptyMap(),
            sizeBytes = entry.size.coerceAtLeast(-1L),
            ext = ext,
            protocol = "archive",
            formatId = "$id:$index"
        )
        val plan = DownloadPlan(
            pageUrl = archivePath,
            title = displayTitle,
            uploader = record.displayName,
            isAudio = false,
            parts = listOf(part),
            attachThumbnail = false,
            qualityLabel = ext.uppercase(),
            group = group
        )
        return plan to entry.size.coerceAtLeast(0L)
    }

    /** Downloads a single `archive://` entry to [dest], reporting bytes into [counter] and [totalOut]. */
    suspend fun downloadPart(
        context: Context,
        part: PlanPart,
        dest: File,
        token: CancelToken,
        counter: AtomicLong,
        totalOut: AtomicLong?
    ) = withContext(Dispatchers.IO) {
        if (HttpFetch.isDone(dest)) {
            counter.set(dest.length())
            totalOut?.set(dest.length())
            return@withContext
        }
        val (id, index) = ArchiveStore.parsePath(part.url)
            ?: throw IllegalStateException("Invalid archive episode path")
        val record = ArchiveStore.get(context, id)
            ?: throw IllegalStateException("Archive source is no longer available")
        val entry = record.entries.getOrNull(index)
            ?: throw IllegalStateException("Episode not found inside archive")

        val source: ArchiveSource = if (record.sourceType == "url") {
            HttpArchiveSource(record.source, record.userAgent)
        } else {
            UriArchiveSource(context.applicationContext, Uri.parse(record.source))
        }
        val dataOffset = ArchiveStreamServer.dataOffsetFor(source, record, index, entry)
        val entrySize = entry.size.coerceAtLeast(0L)
        if (entrySize > 0L) totalOut?.set(entrySize)

        // Remote uncompressed ZIP entry: delegate to multi-connection resumable ChunkedHttpFetcher via HTTP Range!
        if (record.sourceType == "url" && record.kind == ArchiveKind.ZIP && entry.method == 0 && entrySize > 0L) {
            downloadStoredZipSlice(context, record.source, part.headers, dataOffset, entrySize, dest, token, counter, totalOut)
            return@withContext
        }

        // Compressed ZIP / TAR / local archive fallback: stream directly into dest.part and rename on completion
        dest.parentFile?.mkdirs()
        val temp = File(dest.parentFile, "${dest.name}.part")
        counter.set(0L)
        ArchiveEngine.openEntry(source, record.kind, entry, dataOffset, 0L).use { input ->
            FileOutputStream(temp).use { out ->
                val buf = ByteArray(128 * 1024)
                var copied = 0L
                while (!token.cancelled) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    out.write(buf, 0, n)
                    copied += n
                    counter.set(copied)
                }
                if (token.cancelled) throw FetchCancelled()
                out.flush()
            }
        }
        if (dest.exists()) dest.delete()
        if (!temp.renameTo(dest)) {
            temp.copyTo(dest, overwrite = true)
            temp.delete()
        }
        File(dest.path + ".done").writeText("1")
        counter.set(dest.length())
        totalOut?.set(dest.length())
    }

    private suspend fun downloadStoredZipSlice(
        context: Context,
        archiveUrl: String,
        headers: Map<String, String>,
        dataOffset: Long,
        entrySize: Long,
        dest: File,
        token: CancelToken,
        counter: AtomicLong,
        totalOut: AtomicLong?
    ) {
        dest.parentFile?.mkdirs()
        val partFile = File(dest.parentFile, "${dest.name}.part")
        val existing = if (partFile.exists()) partFile.length().coerceIn(0L, entrySize) else 0L
        counter.set(existing)
        totalOut?.set(entrySize)

        var pos = existing
        val source = HttpArchiveSource(archiveUrl, headers["User-Agent"])
        val buf = ByteArray(128 * 1024)
        var attempts = 0
        FileOutputStream(partFile, pos > 0L).use { out ->
            while (pos < entrySize) {
                if (token.cancelled) throw FetchCancelled()
                val sliceLen = minOf(8L * 1024L * 1024L, entrySize - pos)
                try {
                    source.open(dataOffset + pos, sliceLen).use { stream ->
                        var got = 0L
                        while (got < sliceLen) {
                            if (token.cancelled) throw FetchCancelled()
                            val n = stream.read(buf, 0, minOf(buf.size.toLong(), sliceLen - got).toInt())
                            if (n < 0) break
                            if (n == 0) continue
                            out.write(buf, 0, n)
                            got += n
                            pos += n
                            counter.set(pos)
                        }
                        if (got == 0L) throw IOException("Unexpected EOF at $pos/$entrySize")
                    }
                    attempts = 0
                } catch (e: FetchCancelled) {
                    throw e
                } catch (e: Throwable) {
                    if (token.cancelled) throw FetchCancelled()
                    attempts++
                    if (attempts > 16) throw e
                    HttpFetch.awaitInternet(context, token)
                    kotlinx.coroutines.delay(minOf(400L * attempts, 4000L))
                }
            }
            out.flush()
        }
        if (dest.exists()) dest.delete()
        if (!partFile.renameTo(dest)) {
            partFile.copyTo(dest, overwrite = true)
            partFile.delete()
        }
        File(dest.path + ".done").writeText("1")
        counter.set(dest.length())
        totalOut?.set(dest.length())
    }
}
