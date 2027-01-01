package com.example.util

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.player.SubtitleFontManager
import java.io.File
import java.util.Locale

/**
 * Centralized, authoritative media metadata extractor for video dimensions, exact FPS,
 * embedded subtitles, external subtitles, and embedded font attachments.
 */
object MediaMetadataExtractor {

    internal const val TAG = "MediaMetaExtractor"
    const val METADATA_VERSION = 3

    /**
     * Extracts full media metadata using authoritative container demuxing,
     * MediaExtractor, and MediaMetadataRetriever.
     */
    fun extractMetadata(
        filePath: String,
        context: Context? = null,
        uri: Uri? = null,
        displayName: String = "",
        sizeBytes: Long = 0L,
        dateModified: Long = 0L
    ): ExtractedMediaMetadata {
        val startTime = System.currentTimeMillis()
        val normPath = VideoLibraryCache.normalizeCanonicalPath(filePath)
        val file = if (normPath.isNotBlank()) File(normPath) else null
        val actualSize = if (sizeBytes > 0) sizeBytes else file?.length() ?: 0L
        val actualDate = if (dateModified > 0) dateModified else file?.lastModified() ?: 0L

        var durMs = 0L
        var width = 0
        var height = 0
        var fps = 0.0
        var fpsSource = "NONE"
        val embeddedSubsRaw = mutableListOf<String>()
        val embeddedFonts = mutableListOf<String>()
        var primarySource = "NONE"

        // 1. Authoritative Container Parsing (MKV/WebM EBML & MP4/MOV ISOBMFF)
        if (file != null && file.exists() && file.canRead() && file.length() > 64) {
            val ext = file.extension.lowercase(Locale.ROOT)
            if (ext in setOf("mkv", "webm", "mk3d", "mka")) {
                try {
                    val mkvMeta = parseMkvContainer(file)
                    if (mkvMeta != null) {
                        primarySource = "MKV_CONTAINER"
                        if (mkvMeta.width > 0 && mkvMeta.height > 0) {
                            width = mkvMeta.width
                            height = mkvMeta.height
                        }
                        if (mkvMeta.framerate > 0.0) {
                            fps = mkvMeta.framerate
                            fpsSource = "MKV_DEFAULT_DURATION"
                        }
                        if (mkvMeta.durationMs > 0) {
                            durMs = mkvMeta.durationMs
                        }
                        embeddedSubsRaw.addAll(mkvMeta.subtitleCodecs)
                        embeddedFonts.addAll(mkvMeta.fontNames)
                    }
                } catch (t: Throwable) {
                    Log.d(TAG, "MKV container parse error on $normPath: ${t.message}")
                }
            } else if (ext in setOf("mp4", "m4v", "mov", "qt", "3gp", "3g2")) {
                try {
                    val mp4Meta = parseMp4Container(file)
                    if (mp4Meta != null) {
                        primarySource = "MP4_CONTAINER"
                        if (mp4Meta.width > 0 && mp4Meta.height > 0) {
                            width = mp4Meta.width
                            height = mp4Meta.height
                        }
                        if (mp4Meta.framerate > 0.0) {
                            fps = mp4Meta.framerate
                            fpsSource = "MP4_STTS_TIMESCALE"
                        }
                        if (mp4Meta.durationMs > 0) {
                            durMs = mp4Meta.durationMs
                        }
                        embeddedSubsRaw.addAll(mp4Meta.subtitleCodecs)
                    }
                } catch (t: Throwable) {
                    Log.d(TAG, "MP4 container parse error on $normPath: ${t.message}")
                }
            }
        }

        // 2. Android MediaExtractor pass (for additional containers or missing tracks)
        if (width <= 0 || height <= 0 || fps <= 0.0 || embeddedSubsRaw.isEmpty()) {
            try {
                val extractor = MediaExtractor()
                var loaded = false
                if (file != null && file.exists() && file.canRead()) {
                    extractor.setDataSource(file.absolutePath)
                    loaded = true
                } else if (context != null && uri != null && uri.scheme != "archive") {
                    extractor.setDataSource(context, uri, null)
                    loaded = true
                }

                if (loaded) {
                    val count = extractor.trackCount
                    for (i in 0 until count) {
                        try {
                            val format = extractor.getTrackFormat(i)
                            val mime = format.getString(MediaFormat.KEY_MIME)?.lowercase(Locale.ROOT) ?: ""

                            if (mime.startsWith("video/")) {
                                if (width <= 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                                    width = format.getInteger(MediaFormat.KEY_WIDTH)
                                }
                                if (height <= 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                                    height = format.getInteger(MediaFormat.KEY_HEIGHT)
                                }
                                if (durMs <= 0 && format.containsKey(MediaFormat.KEY_DURATION)) {
                                    durMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                                }

                                if (fps <= 0.0) {
                                    val fRate = extractFramerateFromFormat(format)
                                    if (fRate in 1.0..240.0) {
                                        fps = fRate
                                        fpsSource = "MEDIA_EXTRACTOR"
                                    }
                                }
                            } else if (isSubtitleMime(mime)) {
                                val normCodec = normalizeSubtitleCodec(mime, mime)
                                embeddedSubsRaw.add(normCodec)
                            }
                        } catch (_: Throwable) {}
                    }
                    extractor.release()
                }
            } catch (_: Throwable) {}
        }

        // 3. MediaMetadataRetriever pass (dimensions, duration, capture-rate, frame-count)
        if (durMs <= 0 || width <= 0 || height <= 0 || fps <= 0.0) {
            try {
                val retriever = MediaMetadataRetriever()
                var loaded = false
                if (file != null && file.exists() && file.canRead()) {
                    retriever.setDataSource(file.absolutePath)
                    loaded = true
                } else if (com.example.util.archive.ArchiveStore.isArchivePath(filePath) && context != null) {
                    val loopback = com.example.util.archive.ArchiveStreamServer.urlFor(context, filePath)
                    if (loopback != null) {
                        retriever.setDataSource(loopback, HashMap<String, String>())
                        loaded = true
                    }
                } else if (context != null && uri != null && uri.scheme != "archive") {
                    retriever.setDataSource(context, uri)
                    loaded = true
                }

                if (loaded) {
                    if (durMs <= 0) {
                        durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        if (durMs > 0L && com.example.util.archive.ArchiveStore.isArchivePath(filePath) && context != null) {
                            com.example.util.archive.ArchiveStore.parsePath(filePath)?.let { (id, idx) ->
                                com.example.util.archive.ArchiveStore.updateDuration(context, id, idx, durMs)
                            }
                        }
                    }
                    if (width <= 0) {
                        width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    }
                    if (height <= 0) {
                        height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    }

                    if (fps <= 0.0) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            val capRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toDoubleOrNull()
                            if (capRate != null && capRate in 1.0..240.0) {
                                fps = capRate
                                fpsSource = "RETRIEVER_CAPTURE_FRAMERATE"
                            }
                        }
                        if (fps <= 0.0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && durMs > 0) {
                            val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
                            if (frameCount != null && frameCount > 0) {
                                val calcFps = (frameCount.toDouble() * 1000.0) / durMs.toDouble()
                                if (calcFps in 1.0..240.0) {
                                    fps = refineCalculatedFps(calcFps)
                                    fpsSource = "RETRIEVER_FRAME_COUNT"
                                }
                            }
                        }
                    }
                    retriever.release()
                }
            } catch (_: Throwable) {}
        }

        // 4. Filename FPS fallback (only as lowest priority fallback)
        if (fps <= 0.0) {
            val nameToMatch = if (displayName.isNotBlank()) displayName else file?.name ?: ""
            if (nameToMatch.isNotBlank()) {
                val regex = Regex("(?i)\\b(\\d{2,3}(?:\\.\\d{1,4})?)\\s*(?:fps|hz)\\b")
                val match = regex.find(nameToMatch)
                if (match != null) {
                    val parsed = match.groupValues[1].toDoubleOrNull()
                    if (parsed != null && parsed in 1.0..240.0) {
                        fps = parsed
                        fpsSource = "FILENAME_FALLBACK"
                    }
                }
            }
        }

        // 5. Derive clean resolution label
        val resolution = formatResolution(width, height, displayName)

        // 6. Embedded subtitles formatting & counting
        val embeddedFormatted = formatSubtitleCounts(embeddedSubsRaw)

        // 7. External companion subtitle files scan
        val externalSubsRaw = if (file != null) scanExternalSubtitleFiles(file) else emptyList()
        val externalFormatted = formatSubtitleCounts(externalSubsRaw)

        // 8. Register embedded font attachments with SubtitleFontManager if any
        if (embeddedFonts.isNotEmpty()) {
            try {
                embeddedFonts.forEach { SubtitleFontManager.registerVideoEmbeddedFont(it) }
            } catch (_: Throwable) {}
        }

        val elapsed = System.currentTimeMillis() - startTime
        Log.d(
            TAG,
            "MEDIA_META path=${file?.name ?: normPath} fps=$fps src=$fpsSource res=$resolution embeddedSubs=$embeddedFormatted externalSubs=$externalFormatted fonts=${embeddedFonts.size} took=${elapsed}ms"
        )

        val result = ExtractedMediaMetadata(
            durationMs = durMs,
            width = width,
            height = height,
            resolution = resolution,
            framerate = fps,
            embeddedSubtitleFormats = embeddedFormatted,
            externalSubtitleFormats = externalFormatted,
            embeddedFontCount = embeddedFonts.size,
            embeddedFontNames = embeddedFonts,
            isCompleteScan = fps > 0.0 || resolution.isNotBlank() || embeddedFormatted.isNotEmpty(),
            metadataSource = primarySource
        )

        try {
            val cachedMeta = CachedVideoMeta(
                durationMs = durMs,
                resolution = resolution,
                framerate = fps,
                subtitleFormats = result.effectiveSubtitleFormats,
                hasSubtitles = result.effectiveSubtitleFormats.isNotEmpty(),
                embeddedSubtitleFormats = embeddedFormatted,
                externalSubtitleFormats = externalFormatted,
                embeddedFontCount = embeddedFonts.size
            )
            if (normPath.isNotBlank()) {
                VideoLibraryCache.putCachedVideoMeta(normPath, actualSize, actualDate, cachedMeta)
            }
            if (uri != null) {
                VideoLibraryCache.putCachedVideoMeta(uri.toString(), actualSize, actualDate, cachedMeta)
            }
        } catch (_: Throwable) {}

        return result
    }

    /**
     * Metadata of a video INSIDE a ZIP / TAR archive (a file on the phone or a link). Only a few blocks of the video are read:
     * the container header (MKV / MP4) first, Android's own extractor / retriever only for what is still missing.
     */
    fun extractFromArchiveEntry(
        data: android.media.MediaDataSource,
        reader: SeekableReader,
        displayName: String,
        mkvMaxScanBytes: Long,
        quick: Boolean
    ): ExtractedMediaMetadata {
        var durMs = 0L
        var width = 0
        var height = 0
        var fps = 0.0
        var primarySource = "NONE"
        val embeddedSubsRaw = mutableListOf<String>()
        val embeddedFonts = mutableListOf<String>()
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)

        if (ext in setOf("mkv", "webm", "mk3d", "mka")) {
            try {
                val mkv = parseMkvContainer(reader, mkvMaxScanBytes, quick)
                if (mkv != null) {
                    primarySource = "MKV_CONTAINER"
                    if (mkv.width > 0 && mkv.height > 0) {
                        width = mkv.width
                        height = mkv.height
                    }
                    if (mkv.framerate > 0.0) fps = mkv.framerate
                    if (mkv.durationMs > 0L) durMs = mkv.durationMs
                    embeddedSubsRaw.addAll(mkv.subtitleCodecs)
                    embeddedFonts.addAll(mkv.fontNames)
                }
            } catch (t: Throwable) {
                Log.d(TAG, "MKV archive parse error on $displayName: ${t.message}")
            }
        } else if (ext in setOf("mp4", "m4v", "mov", "qt", "3gp", "3g2")) {
            try {
                val mp4 = parseMp4Container(reader)
                if (mp4 != null) {
                    primarySource = "MP4_CONTAINER"
                    if (mp4.width > 0 && mp4.height > 0) {
                        width = mp4.width
                        height = mp4.height
                    }
                    if (mp4.framerate > 0.0) fps = mp4.framerate
                    if (mp4.durationMs > 0L) durMs = mp4.durationMs
                    embeddedSubsRaw.addAll(mp4.subtitleCodecs)
                }
            } catch (t: Throwable) {
                Log.d(TAG, "MP4 archive parse error on $displayName: ${t.message}")
            }
        }

        // other containers (avi, ts, ...) or a header that could not be read: Android's own extractor.
        // A link / compressed video (quick) whose MKV / MP4 header was already read is NOT given to Android's extractors:
        // they jump around inside the file and would pull a lot of data through the internet for nothing.
        val headerParsed = ext in setOf("mkv", "webm", "mk3d", "mka", "mp4", "m4v", "mov", "qt", "3gp", "3g2")
        if ((width <= 0 || height <= 0 || durMs <= 0L) && !(quick && headerParsed)) {
            var extractor: MediaExtractor? = null
            try {
                extractor = MediaExtractor()
                extractor.setDataSource(data)
                for (i in 0 until extractor.trackCount) {
                    try {
                        val format = extractor.getTrackFormat(i)
                        val mime = format.getString(MediaFormat.KEY_MIME)?.lowercase(Locale.ROOT) ?: ""
                        if (mime.startsWith("video/")) {
                            if (width <= 0 && format.containsKey(MediaFormat.KEY_WIDTH)) width = format.getInteger(MediaFormat.KEY_WIDTH)
                            if (height <= 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) height = format.getInteger(MediaFormat.KEY_HEIGHT)
                            if (durMs <= 0L && format.containsKey(MediaFormat.KEY_DURATION)) durMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                            if (fps <= 0.0) {
                                val rate = extractFramerateFromFormat(format)
                                if (rate in 1.0..240.0) fps = rate
                            }
                        } else if (isSubtitleMime(mime) && embeddedSubsRaw.isEmpty()) {
                            embeddedSubsRaw.add(normalizeSubtitleCodec(mime, mime))
                        }
                    } catch (_: Throwable) {}
                }
            } catch (_: Throwable) {
            } finally {
                try { extractor?.release() } catch (_: Throwable) {}
            }
        }

        if (!quick && (durMs <= 0L || width <= 0 || height <= 0)) {
            var retriever: MediaMetadataRetriever? = null
            try {
                retriever = MediaMetadataRetriever()
                retriever.setDataSource(data)
                if (durMs <= 0L) durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (width <= 0) width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                if (height <= 0) height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            } catch (_: Throwable) {
            } finally {
                try { retriever?.release() } catch (_: Throwable) {}
            }
        }

        if (fps <= 0.0 && displayName.isNotBlank()) {
            val match = Regex("(?i)\\b(\\d{2,3}(?:\\.\\d{1,4})?)\\s*(?:fps|hz)\\b").find(displayName)
            val parsed = match?.groupValues?.get(1)?.toDoubleOrNull()
            if (parsed != null && parsed in 1.0..240.0) fps = parsed
        }

        val resolution = formatResolution(width, height, displayName)
        val embeddedFormatted = formatSubtitleCounts(embeddedSubsRaw)
        return ExtractedMediaMetadata(
            durationMs = durMs,
            width = width,
            height = height,
            resolution = resolution,
            framerate = fps,
            embeddedSubtitleFormats = embeddedFormatted,
            externalSubtitleFormats = emptyList(),
            embeddedFontCount = embeddedFonts.size,
            embeddedFontNames = embeddedFonts,
            isCompleteScan = fps > 0.0 || resolution.isNotBlank() || embeddedFormatted.isNotEmpty(),
            metadataSource = primarySource
        )
    }

    /**
     * Resolves and refines near-standard broadcast framerates while preserving exact decimals like 29.789.
     */
    fun refineCalculatedFps(rawFps: Double): Double {
        if (rawFps <= 0.0) return 0.0
        // Near standard NTSC framerate tolerances
        return when {
            Math.abs(rawFps - 23.976023924) < 0.015 -> 23.976
            Math.abs(rawFps - 29.970029970) < 0.015 -> 29.970
            Math.abs(rawFps - 59.940059940) < 0.020 -> 59.940
            Math.abs(rawFps - Math.round(rawFps)) < 0.0001 -> Math.round(rawFps).toDouble()
            else -> {
                // Round to 3 decimal places to trim double calculation jitter
                Math.round(rawFps * 1000.0) / 1000.0
            }
        }
    }

    private fun extractFramerateFromFormat(format: MediaFormat): Double {
        if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
            val v = try {
                format.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble()
            } catch (_: Throwable) {
                try {
                    format.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble()
                } catch (_: Throwable) {
                    0.0
                }
            }
            if (v in 1.0..240.0) return refineCalculatedFps(v)
        }
        if (format.containsKey("frame-rate")) {
            val v = try {
                format.getFloat("frame-rate").toDouble()
            } catch (_: Throwable) {
                try {
                    format.getInteger("frame-rate").toDouble()
                } catch (_: Throwable) {
                    0.0
                }
            }
            if (v in 1.0..240.0) return refineCalculatedFps(v)
        }
        if (format.containsKey("capture-rate")) {
            val v = try { format.getFloat("capture-rate").toDouble() } catch (_: Throwable) { 0.0 }
            if (v in 1.0..240.0) return refineCalculatedFps(v)
        }
        return 0.0
    }

    private fun isSubtitleMime(mime: String): Boolean {
        val m = mime.lowercase(Locale.ROOT)
        return m.startsWith("subtitle/") ||
            m.startsWith("text/") ||
            m.contains("subrip") ||
            m.contains("vtt") ||
            m.contains("ass") ||
            m.contains("ssa") ||
            m.contains("pgs") ||
            m.contains("ttml") ||
            m.contains("cea-608") ||
            m.contains("cea-708") ||
            m.contains("dvb") ||
            m.contains("tx3g") ||
            m.contains("sami")
    }

    /**
     * Normalizes any subtitle codec string into canonical standard badge name (SRT, ASS, SSA, VTT, PGS, etc.)
     */
    fun normalizeSubtitleCodec(rawCodec: String, mime: String = ""): String {
        val text = (rawCodec + " " + mime).lowercase(Locale.ROOT).trim()
        return when {
            text.contains("subrip") || text.contains("x-subrip") || text.contains("s_text/utf8") || text.contains("utf-8") || text.contains("utf8") || text.contains("srt") -> "SRT"
            text.contains("x-ass") || text.contains("s_text/ass") || text.contains("ass") || text.contains("aegisub") -> "ASS"
            text.contains("x-ssa") || text.contains("s_text/ssa") || text.contains("ssa") -> "SSA"
            text.contains("webvtt") || text.contains("s_text/webvtt") || text.contains("vtt") || text.contains("wvtt") -> "VTT"
            text.contains("hdmv_pgs") || text.contains("s_hdmv/pgs") || text.contains("pgs") || text.contains("sup") || text.contains("hdmv") -> "PGS"
            text.contains("vobsub") || text.contains("s_vobsub") || text.contains("dvd_sub") || text.contains("subp") || text.contains("idx") -> "SUB"
            text.contains("dvb_subtitle") || text.contains("s_dvbsub") || text.contains("dvbsub") || text.contains("dvb") -> "DVB"
            text.contains("ttml") || text.contains("stpp") || text.contains("xml") -> "TTML"
            text.contains("tx3g") || text.contains("3gpp-tt") || text.contains("mp4s") -> "TX3G"
            text.contains("cea-608") || text.contains("cea-708") || text.contains("c608") || text.contains("c708") || text.contains("closedcaption") || text.contains("clcp") -> "CC"
            text.contains("sami") || text.contains("smi") || text.contains("x-sami") -> "SAMI"
            text.contains("lrc") -> "LRC"
            text.contains("txt") -> "TXT"
            rawCodec.isNotBlank() -> rawCodec.uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9]"), "").take(6).ifBlank { "SUB" }
            else -> "SUB"
        }
    }

    /**
     * Counts and formats subtitle items, preserving container track order: e.g. ["7ASS", "2SRT"] or ["1ASS"]
     */
    fun formatSubtitleCounts(rawCodecs: List<String>): List<String> {
        if (rawCodecs.isEmpty()) return emptyList()
        val counts = LinkedHashMap<String, Int>()
        for (raw in rawCodecs) {
            val norm = normalizeSubtitleCodec(raw)
            if (norm.isNotBlank()) {
                counts[norm] = (counts[norm] ?: 0) + 1
            }
        }
        return counts.map { (format, count) ->
            "$count$format"
        }
    }

    fun formatResolution(width: Int, height: Int, displayName: String = ""): String {
        if (width > 0 && height > 0) {
            val minDim = minOf(width, height)
            val maxDim = maxOf(width, height)
            return when {
                maxDim >= 3800 || minDim >= 2100 -> "4K"
                minDim >= 1000 || maxDim >= 1900 -> "1080p"
                minDim >= 700 || maxDim >= 1200 -> "720p"
                minDim >= 450 || maxDim >= 800 -> "480p"
                else -> "${width}x${height}"
            }
        }
        if (displayName.isNotBlank()) {
            val res4k = Regex("""(?:^|[\s._\-\[\(])(4k|2160p|uhd)(?:$|[\s._\-\]\)])""", RegexOption.IGNORE_CASE)
            val res1080 = Regex("""(?:^|[\s._\-\[\(])(1080p|fhd)(?:$|[\s._\-\]\)])""", RegexOption.IGNORE_CASE)
            val res720 = Regex("""(?:^|[\s._\-\[\(])(720p|hd)(?:$|[\s._\-\]\)])""", RegexOption.IGNORE_CASE)
            val res480 = Regex("""(?:^|[\s._\-\[\(])(480p|sd)(?:$|[\s._\-\]\)])""", RegexOption.IGNORE_CASE)
            return when {
                res4k.containsMatchIn(displayName) -> "4K"
                res1080.containsMatchIn(displayName) -> "1080p"
                res720.containsMatchIn(displayName) -> "720p"
                res480.containsMatchIn(displayName) -> "480p"
                else -> ""
            }
        }
        return ""
    }

    /**
     * Scans for external companion subtitle files in the video's directory and companion Subs folders.
     */
    fun scanExternalSubtitleFiles(videoFile: File): List<String> {
        val results = mutableListOf<String>()
        val parent = videoFile.parentFile ?: return results
        if (!parent.exists() || !parent.isDirectory) return results

        val baseName = videoFile.nameWithoutExtension.lowercase(Locale.ROOT)
        val searchDirs = mutableListOf<File>()
        searchDirs.add(parent)

        val subsFolders = listOf("Subs", "Subtitles", "subs", "subtitles")
        for (subDirName in subsFolders) {
            val sub = File(parent, subDirName)
            if (sub.exists() && sub.isDirectory && !searchDirs.contains(sub)) {
                searchDirs.add(sub)
            }
        }

        val supportedSubExts = setOf(
            "srt", "ass", "ssa", "vtt", "sub", "pgs", "idx", "smi", "sami", "sup", "txt", "ttml", "lrc"
        )

        for (dir in searchDirs) {
            val candidateFiles = dir.listFiles { f ->
                f.isFile && f.extension.lowercase(Locale.ROOT) in supportedSubExts
            } ?: continue

            for (sf in candidateFiles) {
                val sfName = sf.name.lowercase(Locale.ROOT)
                val sfExt = sf.extension.lowercase(Locale.ROOT)
                val matchesThisVideo = sfName.startsWith(baseName) ||
                    (baseName.length >= 4 && sfName.contains(baseName)) ||
                    (candidateFiles.size <= 3 && (parent.listFiles { f -> f.isFile && f.extension.lowercase() in setOf("mp4", "mkv", "webm", "avi", "mov") }?.size ?: 0) == 1)

                if (matchesThisVideo) {
                    val normalized = normalizeSubtitleCodec(sfExt)
                    results.add(normalized)
                }
            }
        }
        return results
    }


}
