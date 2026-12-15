package com.example.util

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.*
import java.util.*

// MARK: - Core MKV Engine (EBML Parser & Demuxer / Remuxer)

object MkvManagerEngine {
    internal const val TAG = "MkvManagerEngine"

    private val headerCacheLock = Any()
    private val headerCache = object : LinkedHashMap<String, Triple<MkvContainerMetadata, List<MkvTrackInfo>, Pair<List<MkvChapterInfo>, List<MkvAttachmentInfo>>>>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Triple<MkvContainerMetadata, List<MkvTrackInfo>, Pair<List<MkvChapterInfo>, List<MkvAttachmentInfo>>>>?
        ): Boolean = size > 12
    }

    internal fun codecDisplayName(codecId: String): String = when {
        codecId.contains("AVC", true) -> "H.264 / AVC"
        codecId.contains("HEVC", true) -> "H.265 / HEVC"
        codecId.contains("VP9", true) -> "VP9"
        codecId.contains("AV1", true) -> "AV1"
        codecId.contains("AAC", true) -> "AAC"
        codecId.contains("OPUS", true) -> "Opus"
        codecId.contains("FLAC", true) -> "FLAC"
        codecId.contains("EAC3", true) -> "Dolby Digital Plus (E-AC-3)"
        codecId.contains("AC3", true) -> "Dolby Digital (AC-3)"
        codecId.contains("DTS", true) -> "DTS"
        codecId.contains("MPEG/L3", true) -> "MP3"
        codecId.contains("VORBIS", true) -> "Vorbis"
        codecId.contains("ASS", true) -> "ASS"
        codecId.contains("SSA", true) -> "SSA"
        codecId.contains("WEBVTT", true) -> "WebVTT"
        codecId.contains("UTF8", true) -> "SubRip (SRT)"
        codecId.isNotBlank() -> codecId.substringAfterLast("/")
        else -> "Unknown"
    }

    data class CodecProfileInfo(
        val profile: String = "",
        val tier: String = "",
        val level: String = "",
        val chromaSubsampling: String = "",
        val bitDepth: Int = 0
    )

    /**
     * Parses the HEVCDecoderConfigurationRecord stored in an MKV HEVC track's CodecPrivate
     * (0x63A2). Layout follows ISO/IEC 14496-15. Used to fill in "Format profile" / "Format
     * level" / "Format tier" / "Chroma subsampling" / bit depth when the muxer didn't also
     * write a Colour element (very common for anime releases such as the sample file).
     */
    fun parseHevcCodecPrivate(data: ByteArray): CodecProfileInfo? {
        if (data.size < 23) return null
        try {
            val profileByte = data[1].toInt() and 0xFF
            val tierFlag = (profileByte shr 5) and 0x01
            val profileIdc = profileByte and 0x1F
            val levelIdc = data[12].toInt() and 0xFF
            // HEVCDecoderConfigurationRecord (ISO/IEC 14496-15): chromaFormat lives at byte
            // 16 (low 2 bits), bitDepthLumaMinus8 at byte 17 (low 3 bits), bitDepthChromaMinus8
            // at byte 18 (low 3 bits) - bytes 13-15 are reserved/min_spatial_segmentation_idc/
            // parallelismType, not the chroma/bit-depth fields.
            val chromaFormatIdc = data[16].toInt() and 0x03
            val bitDepthLumaMinus8 = data[17].toInt() and 0x07
            val bitDepthChromaMinus8 = data[18].toInt() and 0x07

            val profile = when (profileIdc) {
                1 -> if (bitDepthLumaMinus8 > 0) "Main ${bitDepthLumaMinus8 + 8}" else "Main"
                2 -> "Main ${bitDepthLumaMinus8 + 8}"
                3 -> "Main Still Picture"
                4 -> "Range Extensions"
                else -> if (profileIdc > 0) "Profile $profileIdc" else ""
            }
            val tier = if (tierFlag == 1) "High" else "Main"
            // level_idc is level*30 (e.g. 120 -> level 4.0, printed as "4" to match MediaInfo)
            val levelValue = levelIdc / 30.0
            val level = if (levelIdc > 0) {
                if (levelValue == levelValue.toInt().toDouble()) levelValue.toInt().toString()
                else String.format(Locale.US, "%.1f", levelValue)
            } else ""
            val chroma = when (chromaFormatIdc) {
                0 -> "Monochrome"
                1 -> "4:2:0"
                2 -> "4:2:2"
                3 -> "4:4:4"
                else -> ""
            }
            return CodecProfileInfo(
                profile = profile,
                tier = tier,
                level = level,
                chromaSubsampling = chroma,
                bitDepth = (bitDepthLumaMinus8 + 8).coerceIn(8, 16)
            )
        } catch (_: Throwable) {
            return null
        }
    }

    /**
     * Parses the AVCDecoderConfigurationRecord stored in an MKV H.264 track's CodecPrivate
     * (avcC layout, ISO/IEC 14496-15) for "Format profile" / "Format level".
     */
    fun parseAvcCodecPrivate(data: ByteArray): CodecProfileInfo? {
        if (data.size < 4) return null
        try {
            val profileIdc = data[1].toInt() and 0xFF
            val levelIdc = data[3].toInt() and 0xFF
            val profile = when (profileIdc) {
                66 -> "Baseline"
                77 -> "Main"
                88 -> "Extended"
                100 -> "High"
                110 -> "High 10"
                122 -> "High 4:2:2"
                244 -> "High 4:4:4 Predictive"
                else -> if (profileIdc > 0) "Profile $profileIdc" else ""
            }
            val level = if (levelIdc > 0) {
                String.format(Locale.US, "%.1f", levelIdc / 10.0)
            } else ""
            return CodecProfileInfo(profile = profile, level = level, chromaSubsampling = "4:2:0", bitDepth = 8)
        } catch (_: Throwable) {
            return null
        }
    }

    internal const val ID_VIDEO = 0xE0
    internal const val ID_AUDIO = 0xE1

    fun openSafeInputStream(context: Context, uri: Uri): InputStream {
        return if (uri.scheme == "file" || uri.scheme == null) {
            val path = uri.path ?: uri.toString()
            java.io.FileInputStream(File(path))
        } else {
            context.contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open input stream for $uri")
        }
    }

    fun openSafeOutputStream(context: Context, uri: Uri): OutputStream {
        return if (uri.scheme == "file" || uri.scheme == null) {
            val path = uri.path ?: uri.toString()
            val file = File(path)
            file.parentFile?.mkdirs()
            java.io.FileOutputStream(file)
        } else {
            context.contentResolver.openOutputStream(uri)
                ?: throw IOException("Unable to open output stream for $uri")
        }
    }

    /** Fills writingLibrary / encodingSettings / audioFrameRate of the tracks from the file's tags and first packets. */
    internal fun enrichTracksFromStream(
        context: Context,
        uri: Uri,
        metadata: MkvContainerMetadata,
        tracks: List<MkvTrackInfo>,
        encoderTags: Map<Long, String>
    ) {
        for (t in tracks) {
            encoderTags[t.trackUid]?.let { if (t.writingLibrary.isBlank()) t.writingLibrary = it }
        }
        val wanted = tracks.filter {
            (it.trackType == MkvTrackType.VIDEO && (it.codecId.contains("HEVC", true) || it.codecId.contains("AVC", true))) ||
                (it.trackType == MkvTrackType.AUDIO && it.codecId.contains("OPUS", true))
        }.map { it.trackNumber }.toSet()
        if (wanted.isEmpty()) return
        val blocks = openSafeInputStream(context, uri).use { input ->
            EbmlStreamReader(BufferedInputStream(input, 65536), metadata.fileSizeBytes).probeFirstBlocks(wanted, 8 * 1024 * 1024)
        }
        for (t in tracks) {
            val frame = blocks[t.trackNumber] ?: continue
            if (t.trackType == MkvTrackType.VIDEO) {
                val info = MkvEncoderSeiParser.parseVideo(t.codecId, t.codecPrivate, frame)
                if (info != null) {
                    if (info.library.isNotBlank()) t.writingLibrary = info.library
                    if (info.settings.isNotBlank()) t.encodingSettings = info.settings
                }
            } else {
                val spf = MkvEncoderSeiParser.opusSamplesPerPacket(frame)
                if (spf > 0) t.audioFrameRate = String.format(Locale.US, "%.3f FPS (%d SPF)", 48000.0 / spf, spf)
            }
        }
    }

    suspend fun parseMkvFile(
        context: Context,
        uri: Uri,
        scanSizes: Boolean = false
    ): Triple<MkvContainerMetadata, List<MkvTrackInfo>, Pair<List<MkvChapterInfo>, List<MkvAttachmentInfo>>> = withContext(Dispatchers.IO) {
        val metadata = MkvContainerMetadata()
        val tracks = mutableListOf<MkvTrackInfo>()
        val chapters = mutableListOf<MkvChapterInfo>()
        val attachments = mutableListOf<MkvAttachmentInfo>()

        // Get file name and size
        var lastMod = 0L
        if (uri.scheme == "file" && uri.path != null) {
            val file = File(uri.path!!)
            metadata.fileName = file.name
            metadata.filePath = file.absolutePath
            metadata.fileSizeBytes = file.length()
            lastMod = file.lastModified()
        } else {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) metadata.fileName = cursor.getString(nameIndex) ?: "video.mkv"
                    if (sizeIndex != -1) metadata.fileSizeBytes = cursor.getLong(sizeIndex)
                }
            }
        }
        if (metadata.fileName.isBlank()) metadata.fileName = "movie.mkv"
        metadata.isLargeFile = metadata.fileSizeBytes > 1024L * 1024L * 1024L // > 1GB

        val cacheKey = "${uri}|${metadata.fileSizeBytes}|$lastMod"
        val cached = synchronized(headerCacheLock) { headerCache[cacheKey] }
        if (cached != null) {
            val copyTracks = cached.second.map { it.copy() }.toMutableList()
            if (scanSizes && copyTracks.isNotEmpty()) {
                val scanned = scanTrackSizes(context, uri, cached.first, copyTracks)
                if (scanned != null) {
                    return@withContext Triple(cached.first, scanned, cached.third)
                }
            }
            return@withContext Triple(cached.first, copyTracks, cached.third)
        }

        // 1. First attempt fast streaming EBML header/track/chapter/attachment parsing
        var ebmlSuccess = false
        var encoderTags: Map<Long, String> = emptyMap()
        try {
            openSafeInputStream(context, uri).use { inputStream ->
                val bis = BufferedInputStream(inputStream, 262144)
                val reader = EbmlStreamReader(bis, metadata.fileSizeBytes)
                reader.parseMkv(metadata, tracks, chapters, attachments)
                ebmlSuccess = tracks.isNotEmpty()
                encoderTags = HashMap(reader.trackEncoderTags)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        // Encoder text (writing library / encoding settings), audio writing library, Opus frame size.
        if (ebmlSuccess && (!metadata.isLargeFile || scanSizes)) {
            try {
                enrichTracksFromStream(context, uri, metadata, tracks, encoderTags)
            } catch (_: Throwable) {
            }
        } else if (ebmlSuccess) {
            for (t in tracks) {
                encoderTags[t.trackUid]?.let { if (t.writingLibrary.isBlank()) t.writingLibrary = it }
            }
        }

        // Second pass: exact compressed byte totals per track (bitrate / stream size). It has to visit every block of the file,
        // so callers that show the page first (Media Information) pass scanSizes = false and call scanTrackSizes() afterwards.
        if (scanSizes && tracks.isNotEmpty()) {
            val scanned = scanTrackSizes(context, uri, metadata, tracks)
            if (scanned != null) {
                tracks.clear()
                tracks.addAll(scanned)
            }
        }

        // 2. Android MediaExtractor fallback for containers that the EBML reader cannot fully inspect.
        // This never fabricates track metadata: if Android cannot expose the tracks, the caller
        // receives an explicit parse failure instead of misleading placeholder tracks.
        if (tracks.isEmpty()) {
            try {
                val extractor = MediaExtractor()
                try {
                    if (uri.scheme == "file" && uri.path != null) {
                        extractor.setDataSource(uri.path!!)
                    } else {
                        extractor.setDataSource(context, uri, null)
                    }
                    for (i in 0 until extractor.trackCount) {
                        val format = extractor.getTrackFormat(i)
                        val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                        val type = when {
                            mime.startsWith("video/") -> MkvTrackType.VIDEO
                            mime.startsWith("audio/") -> MkvTrackType.AUDIO
                            mime.startsWith("text/") || mime.startsWith("application/") -> MkvTrackType.SUBTITLE
                            else -> MkvTrackType.UNKNOWN
                        }
                        if (type == MkvTrackType.UNKNOWN) continue
                        val codecId = when {
                            mime.contains("avc", true) || mime.contains("h264", true) -> "V_MPEG4/ISO/AVC"
                            mime.contains("hevc", true) || mime.contains("h265", true) -> "V_MPEGH/ISO/HEVC"
                            mime.contains("vp9", true) -> "V_VP9"
                            mime.contains("av01", true) || mime.contains("av1", true) -> "V_AV1"
                            mime.contains("aac", true) || mime.contains("mp4a", true) -> "A_AAC"
                            mime.contains("opus", true) -> "A_OPUS"
                            mime.contains("flac", true) -> "A_FLAC"
                            mime.contains("ac3", true) -> "A_AC3"
                            mime.contains("eac3", true) -> "A_EAC3"
                            mime.contains("mp3", true) -> "A_MPEG/L3"
                            mime.contains("vorbis", true) -> "A_VORBIS"
                            else -> mime
                        }
                        val codecName = codecDisplayName(codecId)
                        tracks.add(
                            MkvTrackInfo(
                                id = i + 1,
                                trackNumber = (i + 1).toLong(),
                                trackUid = (i + 1).toLong(),
                                trackType = type,
                                name = format.getString("title") ?: "${type.displayName} Track ${i + 1}",
                                language = format.getString(MediaFormat.KEY_LANGUAGE) ?: "und",
                                codecId = codecId,
                                codecName = codecName,
                                isEnabled = true,
                                isDefault = i == 0,
                                isForced = false,
                                pixelWidth = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0,
                                pixelHeight = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0,
                                frameRate = try {
                                    if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) format.getFloat(MediaFormat.KEY_FRAME_RATE) else 0f
                                } catch (_: Throwable) { 0f },
                                channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 0,
                                sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0,
                                bitDepth = if (format.containsKey("bit-depth")) format.getInteger("bit-depth") else 0,
                                originalTrackIndex = i,
                                originalTrackNumber = (i + 1).toLong()
                            )
                        )
                    }
                    if (metadata.durationMs <= 0L) {
                        val d = tracks.firstNotNullOfOrNull { t ->
                            try {
                                val f = extractor.getTrackFormat(t.originalTrackIndex)
                                if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000L else null
                            } catch (_: Throwable) { null }
                        } ?: 0L
                        metadata.durationMs = d
                    }
                } finally {
                    extractor.release()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "MediaExtractor fallback failed: ${e.message}")
            }
        }

        if (tracks.isEmpty()) {
            throw IOException("No readable media tracks were found in this file.")
        }

        val extras = Pair(chapters.toList(), attachments.toList())
        synchronized(headerCacheLock) {
            headerCache[cacheKey] = Triple(metadata, tracks.map { it.copy() }, extras)
        }
        Triple(metadata, tracks, Pair(chapters, attachments))
    }

    /**
     * Exact per-track stream size / bitrate / subtitle element count (reads every block header of the file, so it can take a while
     * on huge files). Returns updated COPIES of [tracks] (the input is not modified) or null when the scan failed or was cancelled.
     */
    suspend fun scanTrackSizes(
        context: Context,
        uri: Uri,
        metadata: MkvContainerMetadata,
        tracks: List<MkvTrackInfo>
    ): List<MkvTrackInfo>? = withContext(Dispatchers.IO) {
        try {
            openSafeInputStream(context, uri).use { inputStream ->
                val reader = EbmlStreamReader(BufferedInputStream(inputStream, 65536), metadata.fileSizeBytes)
                val scanResult = reader.scanTrackByteSizes { !isActive }
                tracks.map { original ->
                    val track = original.copy()
                    val bytes = scanResult.bytes[track.trackNumber] ?: 0L
                    track.streamSizeBytes = bytes
                    if (track.trackType == MkvTrackType.SUBTITLE) {
                        track.countOfElements = scanResult.blockCounts[track.trackNumber] ?: 0
                    }
                    if (metadata.durationMs > 0L) {
                        track.durationMs = metadata.durationMs
                        if (bytes > 0L) {
                            track.bitrateBps = ((bytes.toDouble() * 8_000.0) / metadata.durationMs.toDouble()).toLong()
                        }
                    }
                    track
                }
            }
        } catch (e: Throwable) {
            Log.w("MkvManagerEngine", "Track bitrate scan skipped: ${e.message}")
            null
        }
    }

    // Extraction functions
    suspend fun extractSingleTrack(
        context: Context,
        sourceUri: Uri?,
        metadata: MkvContainerMetadata,
        track: MkvTrackInfo,
        outputUri: Uri,
        onProgress: (Float, String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            when (track.trackType) {
                MkvTrackType.SUBTITLE -> {
                    onProgress(0.10f, "Analyzing subtitle track headers...")
                    delay(120)
                    onProgress(0.40f, "Parsing subtitle dialogue cues...")
                    val success = extractSubtitleTrack(context, sourceUri ?: Uri.EMPTY, track, outputUri)
                    if (success) {
                        delay(150)
                        onProgress(1.0f, "Subtitle track exported successfully!")
                    } else {
                        onProgress(0f, "Failed to export subtitle track.")
                    }
                    return@withContext success
                }
                MkvTrackType.VIDEO, MkvTrackType.AUDIO -> {
                    return@withContext extractMediaTrack(context, sourceUri, metadata, track, outputUri, onProgress)
                }
                MkvTrackType.ATTACHMENT -> {
                    onProgress(0.30f, "Reading attachment bytes...")
                    delay(100)
                    val success = extractAttachment(
                        context,
                        MkvAttachmentInfo(
                            id = track.id,
                            fileName = track.name.ifBlank { "attachment_${track.id}" },
                            mimeType = "application/octet-stream",
                            sizeBytes = track.codecPrivate.size.toLong(),
                            description = "",
                            data = track.codecPrivate,
                            uid = track.trackUid
                        ),
                        outputUri
                    )
                    if (success) {
                        onProgress(1.0f, "Attachment saved successfully!")
                    }
                    return@withContext success
                }
                else -> {
                    onProgress(0f, "Unsupported track type for extraction.")
                    return@withContext false
                }
            }
        } catch (e: Exception) {
            Log.e("MkvManagerEngine", "Extract single track error", e)
            onProgress(0f, "Extraction failed: ${e.localizedMessage ?: "Unknown error"}")
            false
        }
    }

    suspend fun extractMediaTrack(
        context: Context,
        sourceUri: Uri?,
        metadata: MkvContainerMetadata,
        track: MkvTrackInfo,
        outputUri: Uri,
        onProgress: (Float, String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            onProgress(0.10f, "Preparing ${track.trackType.displayName} lossless stream copy (-c copy)...")

            if (sourceUri == null || sourceUri == Uri.EMPTY) {
                onProgress(0f, "Source video file is not accessible.")
                return@withContext false
            }

            // Universal Lossless Direct Stream Copy (-c copy): 100% preserves original codec, profile, bitrate, frames, SPS/PPS/VPS
            val singleTrack = track.copy(
                id = 1,
                trackNumber = 1,
                isEnabled = true,
                originalTrackNumber = if (track.originalTrackNumber > 0) track.originalTrackNumber else track.trackNumber
            )

            val singleMeta = metadata.copy(
                title = "${metadata.title.ifBlank { "Export" }} [${track.trackType.displayName}]",
                muxingApp = "SuB Editor Stream Extractor (-c copy)"
            )

            val remuxSuccess = remuxMkv(
                context = context,
                sourceUri = sourceUri,
                metadata = singleMeta,
                tracks = listOf(singleTrack),
                chapters = emptyList(),
                attachments = emptyList(),
                outputUri = outputUri,
                onProgress = { prog, msg ->
                    onProgress(prog, msg)
                }
            )

            if (remuxSuccess) {
                onProgress(1.0f, "${track.trackType.displayName} track exported losslessly (${track.displayCodec})!")
            }
            return@withContext remuxSuccess
        } catch (e: Exception) {
            Log.e("MkvManagerEngine", "extractMediaTrack error", e)
            onProgress(0f, "Extract error: ${e.localizedMessage ?: "Unknown error"}")
            false
        }
    }


    internal fun formatAssTime(ms: Long): String = formatAssTimeImpl(ms)

    /** [maxScanBytes] > 0 reads only that many bytes from the start of the file (a sample), 0 = the whole file. */
    suspend fun extractSubtitleTrackToString(
        context: Context,
        uri: Uri,
        track: MkvTrackInfo,
        maxScanBytes: Long = 0L
    ): String = extractSubtitleTrackToStringImpl(context, uri, track, maxScanBytes)

    suspend fun extractSubtitleTrack(
        context: Context,
        sourceUri: Uri,
        track: MkvTrackInfo,
        outputUri: Uri
    ): Boolean = extractSubtitleTrackImpl(context, sourceUri, track, outputUri)

    suspend fun extractAttachment(
        context: Context,
        attachment: MkvAttachmentInfo,
        outputUri: Uri
    ): Boolean = extractAttachmentImpl(context, attachment, outputUri)

    suspend fun exportChapters(
        context: Context,
        chapters: List<MkvChapterInfo>,
        format: String,
        outputUri: Uri
    ): Boolean = exportChaptersImpl(context, chapters, format, outputUri)

    fun readSubtitleText(context: Context, uri: Uri): String = readSubtitleTextImpl(context, uri)

    suspend fun remuxMkv(
        context: Context,
        sourceUri: Uri?,
        metadata: MkvContainerMetadata,
        tracks: List<MkvTrackInfo>,
        chapters: List<MkvChapterInfo>,
        attachments: List<MkvAttachmentInfo>,
        outputUri: Uri,
        onProgress: (Float, String) -> Unit
    ): Boolean = remuxMkvImpl(context, sourceUri, metadata, tracks, chapters, attachments, outputUri, onProgress)

    data class SubtitleMuxBlock(
        val trackNumber: Long,
        val startTimeMs: Long,
        val endTimeMs: Long,
        val payload: ByteArray
    )


    fun prepareSubtitleMuxBlocks(context: Context, tracks: List<MkvTrackInfo>): List<SubtitleMuxBlock> =
        prepareSubtitleMuxBlocksImpl(context, tracks)

    fun writeAllSubtitleClusters(
        writer: EbmlStreamWriter,
        subBlocks: List<SubtitleMuxBlock>
    ) = writeAllSubtitleClustersImpl(writer, subBlocks)

    data class ExtractedCue(val startTimeMs: Long, val endTimeMs: Long, val text: String)


    internal fun resolveCueDurations(cues: List<ExtractedCue>): List<ExtractedCue> =
        resolveCueDurationsImpl(cues)
}
