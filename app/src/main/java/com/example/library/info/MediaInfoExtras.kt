package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import com.example.player.AudioMetadataExtractor
import com.example.util.LrcParser
import com.example.util.MkvAttachmentInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// ---------------------------------------------------------------------------------------------------------------
// Extra data for the Media Information page:
//  - a sharp, near full-resolution video frame (the card thumbnails are small cache sizes and look soft when they
//    are stretched across the whole page)
//  - for audio files: cover art, tag rows, real stream values and the lyrics found for the file
// ---------------------------------------------------------------------------------------------------------------

private object InfoBitmapCache {
    val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
}

private val INFO_AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "wma", "amr", "aiff", "aif",
    "alac", "ape", "wv", "mka", "mp2", "ac3", "dts"
)

/** True when the item is an audio file (the audio list opens this same page with a [VideoItem] wrapper). */
internal fun looksLikeAudioFile(video: VideoItem): Boolean {
    val fromPath = video.path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val ext = fromPath.ifBlank { video.displayName.substringAfterLast('.', "").lowercase(Locale.ROOT) }
    return ext in INFO_AUDIO_EXTENSIONS
}

private fun isOnDiskPath(path: String): Boolean =
    path.isNotBlank() && !path.startsWith("content:") && File(path).exists()

private fun meanLuma(bitmap: Bitmap): Double {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return 0.0
    var sum = 0.0
    var n = 0
    val stepX = maxOf(1, bitmap.width / 16)
    val stepY = maxOf(1, bitmap.height / 9)
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val c = bitmap.getPixel(x, y)
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            sum += 0.2126 * r + 0.7152 * g + 0.0722 * b
            n++
            x += stepX
        }
        y += stepY
    }
    return if (n == 0) 0.0 else sum / n
}

private fun limitLongSide(source: Bitmap, maxSide: Int): Bitmap {
    val longSide = maxOf(source.width, source.height)
    if (longSide <= maxSide) return source
    val scale = maxSide.toFloat() / longSide
    val w = (source.width * scale).toInt().coerceAtLeast(1)
    val h = (source.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, w, h, true).also {
        if (it !== source && !source.isRecycled) source.recycle()
    }
}

private fun decodeSampled(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    return limitLongSide(decoded, maxSide)
}

/**
 * A sharp frame of the video (long side up to 1600 px, un-cropped, un-blurred). Frames are tried at several points of
 * the timeline and a black / title-card frame is skipped. Returns null when the device cannot decode the video; the
 * caller then keeps the normal thumbnail.
 */
/** The picture stored INSIDE the MKV (cover / poster / thumbnail attachment): the first choice for the info-page thumbnail. */
internal fun pickAttachedCover(attachments: List<MkvAttachmentInfo>): MkvAttachmentInfo? {
    val images = attachments.filter { it.isImage && !it.isFont && it.data.isNotEmpty() }
    if (images.isEmpty()) return null
    val preferred = listOf("cover", "poster", "thumb", "folder", "front", "banner")
    return images.firstOrNull { image -> preferred.any { image.fileName.contains(it, ignoreCase = true) } } ?: images.first()
}

/** Decodes an attached picture (down-sampled for huge images); null when the bytes are not a readable image. */
internal fun decodeAttachedCover(attachment: MkvAttachmentInfo, maxSide: Int = 1600): Bitmap? {
    return try {
        val bytes = attachment.data
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    } catch (_: Throwable) {
        null
    }
}

/** Writes a picture as a JPEG to the chosen output (used by the "Extract Thumbnail" buttons). */
internal fun saveBitmapAsJpeg(context: Context, bitmap: Bitmap, uri: android.net.Uri): Boolean {
    return try {
        val stream = context.contentResolver.openOutputStream(uri) ?: return false
        stream.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    } catch (_: Throwable) {
        false
    }
}

internal suspend fun loadSharpInfoFrame(context: Context, video: VideoItem): Bitmap? = withContext(Dispatchers.IO) {
    val path = video.path
    if (path.isNotBlank() && com.example.util.archive.ArchiveStore.isArchivePath(path)) return@withContext null
    val key = "frame|" + path.ifBlank { video.uri.toString() } + "|" + video.sizeBytes
    InfoBitmapCache.cache.get(key)?.let { return@withContext it }

    val retriever = MediaMetadataRetriever()
    try {
        if (isOnDiskPath(path)) retriever.setDataSource(path) else retriever.setDataSource(context, video.uri)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val durationUs = durationMs * 1000L
        val fractions = if (durationUs > 4_000_000L) listOf(0.10, 0.25, 0.40, 0.55) else listOf(0.0, 0.5)
        var best: Bitmap? = null
        var bestLuma = -1.0
        for (fraction in fractions) {
            val timeUs = (durationUs * fraction).toLong().coerceAtLeast(0L)
            val frame = try {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Throwable) { null } ?: continue
            val luma = meanLuma(frame)
            if (luma > bestLuma) {
                if (best != null && best !== frame && !best.isRecycled) best.recycle()
                best = frame
                bestLuma = luma
            } else if (!frame.isRecycled) {
                frame.recycle()
            }
            if (bestLuma >= 18.0) break
        }
        val result = best?.let { limitLongSide(it, 1600) } ?: return@withContext null
        InfoBitmapCache.cache.put(key, result)
        result
    } catch (_: Throwable) {
        null
    } finally {
        try { retriever.release() } catch (_: Throwable) {}
    }
}

/** Everything the audio version of the page shows besides the track list. */
internal data class AudioInfoExtras(
    val cover: Bitmap? = null,
    val tagRows: List<Pair<String, String>> = emptyList(),
    val bitrateBps: Long = 0L,
    val sampleRate: Int = 0,
    val bitsPerSample: Int = 0,
    val mimeType: String = "",
    val lyricsRaw: String = "",
    val lyricsLines: List<LrcParser.Line> = emptyList(),
    val lyricsSynced: Boolean = false,
    val lyricsSource: String = ""
)

private val COVER_BASE_NAMES = listOf("cover", "folder", "front", "album", "albumart", "artwork")
private val COVER_EXTENSIONS = listOf("jpg", "jpeg", "png", "webp")

private fun loadSidecarCover(file: File): Bitmap? {
    val dir = file.parentFile ?: return null
    val candidates = ArrayList<File>()
    COVER_EXTENSIONS.forEach { candidates += File(dir, file.nameWithoutExtension + "." + it) }
    COVER_BASE_NAMES.forEach { base -> COVER_EXTENSIONS.forEach { ext -> candidates += File(dir, "$base.$ext") } }
    for (candidate in candidates) {
        if (candidate.isFile && candidate.length() in 1..20_000_000L) {
            try {
                decodeSampled(candidate.readBytes(), 1200)?.let { return it }
            } catch (_: Throwable) {}
        }
    }
    return null
}

internal suspend fun loadAudioInfoExtras(context: Context, video: VideoItem): AudioInfoExtras = withContext(Dispatchers.IO) {
    val key = "cover|" + video.path.ifBlank { video.uri.toString() } + "|" + video.sizeBytes
    var cover: Bitmap? = InfoBitmapCache.cache.get(key)
    val rows = ArrayList<Pair<String, String>>()
    var bitrate = 0L
    var sampleRate = 0
    var bits = 0
    var mime = ""
    val path = video.path

    val retriever = MediaMetadataRetriever()
    try {
        if (isOnDiskPath(path)) retriever.setDataSource(path) else retriever.setDataSource(context, video.uri)
        fun tag(k: Int): String = try { retriever.extractMetadata(k).orEmpty().trim() } catch (_: Throwable) { "" }
        rows += "Title" to tag(MediaMetadataRetriever.METADATA_KEY_TITLE)
        rows += "Artist" to tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        rows += "Album" to tag(MediaMetadataRetriever.METADATA_KEY_ALBUM)
        rows += "Album Artist" to tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
        rows += "Composer" to tag(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
        rows += "Genre" to tag(MediaMetadataRetriever.METADATA_KEY_GENRE)
        rows += "Year" to tag(MediaMetadataRetriever.METADATA_KEY_YEAR)
        rows += "Track" to tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
        rows += "Disc" to tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
        bitrate = tag(MediaMetadataRetriever.METADATA_KEY_BITRATE).toLongOrNull() ?: 0L
        mime = tag(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            sampleRate = tag(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE).toIntOrNull() ?: 0
            bits = tag(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE).toIntOrNull() ?: 0
        }
        if (cover == null) {
            val bytes = try { retriever.embeddedPicture } catch (_: Throwable) { null }
            if (bytes != null && bytes.isNotEmpty()) cover = decodeSampled(bytes, 1200)
        }
    } catch (_: Throwable) {
    } finally {
        try { retriever.release() } catch (_: Throwable) {}
    }

    val file = if (isOnDiskPath(path)) File(path) else null
    if (cover == null && file != null) cover = loadSidecarCover(file)
    cover?.let { InfoBitmapCache.cache.put(key, it) }

    var raw = ""
    var source = ""
    if (file != null) {
        try {
            val item = AudioTrackItem(
                id = video.id,
                uri = video.uri,
                title = video.displayName,
                artist = "",
                album = "",
                durationMs = video.durationMs,
                path = path,
                sizeBytes = video.sizeBytes,
                format = file.extension.lowercase(Locale.ROOT)
            )
            raw = AudioMetadataExtractor.extractFullMetadata(context, item).lyrics.orEmpty().trim()
            if (raw.isNotBlank()) {
                val lrc = File(file.parentFile ?: file, file.nameWithoutExtension + ".lrc")
                val txt = File(file.parentFile ?: file, file.nameWithoutExtension + ".txt")
                source = when {
                    lrc.isFile && lrc.length() > 0 -> "Companion .lrc file (${lrc.name})"
                    txt.isFile && runCatching { txt.readText(Charsets.UTF_8).trim() == raw }.getOrDefault(false) ->
                        "Companion .txt file (${txt.name})"
                    else -> "Embedded in the file's tags"
                }
            }
        } catch (_: Throwable) {}
    }
    val lines = if (raw.isBlank()) emptyList() else LrcParser.parse(raw)
    val synced = lines.any { it.timeMs != null }

    AudioInfoExtras(
        cover = cover,
        tagRows = rows.filter { it.second.isNotBlank() },
        bitrateBps = bitrate,
        sampleRate = sampleRate,
        bitsPerSample = bits,
        mimeType = mime,
        lyricsRaw = raw,
        lyricsLines = lines,
        lyricsSynced = synced,
        lyricsSource = source
    )
}
