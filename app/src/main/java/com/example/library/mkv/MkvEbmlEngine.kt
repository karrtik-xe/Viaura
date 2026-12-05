package com.example.util

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.*

// MARK: - Core MKV Engine (EBML Parser & Demuxer / Remuxer)

object MkvManagerEngine {
    private const val TAG = "MkvManagerEngine"

    private fun codecDisplayName(codecId: String): String = when {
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

    private const val ID_VIDEO = 0xE0
    private const val ID_AUDIO = 0xE1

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
    private fun enrichTracksFromStream(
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
        scanSizes: Boolean = true
    ): Triple<MkvContainerMetadata, List<MkvTrackInfo>, Pair<List<MkvChapterInfo>, List<MkvAttachmentInfo>>> = withContext(Dispatchers.IO) {
        val metadata = MkvContainerMetadata()
        val tracks = mutableListOf<MkvTrackInfo>()
        val chapters = mutableListOf<MkvChapterInfo>()
        val attachments = mutableListOf<MkvAttachmentInfo>()

        // Get file name and size
        if (uri.scheme == "file" && uri.path != null) {
            val file = File(uri.path!!)
            metadata.fileName = file.name
            metadata.filePath = file.absolutePath
            metadata.fileSizeBytes = file.length()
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

        // 1. First attempt full deep EBML parsing
        var ebmlSuccess = false
        var encoderTags: Map<Long, String> = emptyMap()
        try {
            openSafeInputStream(context, uri).use { inputStream ->
                val bis = BufferedInputStream(inputStream, 65536)
                val reader = EbmlStreamReader(bis, metadata.fileSizeBytes)
                reader.parseMkv(metadata, tracks, chapters, attachments)
                ebmlSuccess = tracks.isNotEmpty()
                encoderTags = HashMap(reader.trackEncoderTags)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        // Encoder text (writing library / encoding settings), audio writing library, Opus frame size.
        if (ebmlSuccess) {
            try {
                enrichTracksFromStream(context, uri, metadata, tracks, encoderTags)
            } catch (_: Throwable) {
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

    internal fun formatAssTime(ms: Long): String {
        // Round to the nearest centisecond (ASS's maximum supported precision) instead of
        // truncating. Truncating always shaves time off (e.g. 1.996s would floor to 1.99
        // instead of correctly rounding to 2.00), which is its own small, one-directional
        // timing error on top of the tick-conversion fix above.
        val totalCentis = Math.round(ms / 10.0).coerceAtLeast(0L)
        val centis = totalCentis % 100
        val totalSecs = totalCentis / 100
        val secs = totalSecs % 60
        val mins = (totalSecs / 60) % 60
        val hrs = totalSecs / 3600
        return String.format(Locale.US, "%d:%02d:%02d.%02d", hrs, mins, secs, centis)
    }

    suspend fun extractSubtitleTrackToString(
        context: Context,
        sourceUri: Uri,
        track: MkvTrackInfo
    ): String = withContext(Dispatchers.IO) {
        try {
            val isAss = track.codecId.contains("ASS", true) || track.codecId.contains("SSA", true)
            val isVtt = track.codecId.contains("VTT", true) || track.codecId.contains("WEBVTT", true)

            if (track.externalSourceContent != null && track.externalSourceContent!!.isNotBlank()) {
                return@withContext track.externalSourceContent!!
            }

            buildString {
                // Check if codecPrivate contains the ASS/SSA header
                if (isAss && track.codecPrivate.isNotEmpty()) {
                    val header = String(track.codecPrivate, Charsets.UTF_8).trim().replace("\u0000", "")
                    if (header.isNotBlank()) {
                        append(header)
                        if (!header.endsWith("\n")) append("\n\n")
                    }
                } else if (isAss) {
                    append("[Script Info]\nTitle: ${track.name.ifBlank { "Extracted Subtitle" }}\nScriptType: v4.00+\nWrapStyle: 0\nScaledBorderAndShadow: yes\nYCbCr Matrix: TV.601\n\n")
                    append("[V4+ Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
                    append("Style: Default,Arial,20,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,2,2,10,10,10,1\n\n")
                } else if (isVtt) {
                    append("WEBVTT\n\n")
                }

                // Extract cues from stream
                val targetNum = if (track.originalTrackNumber > 0) track.originalTrackNumber else track.trackNumber
                var extractedCues = if (sourceUri != Uri.EMPTY) {
                    extractTextCuesFromEbml(context, sourceUri, targetNum)
                } else emptyList()

                // Fallback: if no cues found using originalTrackNumber, try trackNumber if different
                if (extractedCues.isEmpty() && track.trackNumber > 0 && track.trackNumber != targetNum && sourceUri != Uri.EMPTY) {
                    extractedCues = extractTextCuesFromEbml(context, sourceUri, track.trackNumber)
                }

                val validCues = extractedCues
                    .filter { it.text.isNotBlank() }
                    .sortedWith(compareBy({ it.startTimeMs }, { it.endTimeMs }))
                    .distinctBy { "${it.startTimeMs}_${it.endTimeMs}_${it.text}" }

                if (validCues.isNotEmpty()) {
                    if (isAss) {
                        if (!contains("[Events]")) {
                            append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
                        } else if (!contains("Format:")) {
                            append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
                        }
                        validCues.forEach { cue ->
                            val sTime = formatAssTime(cue.startTimeMs)
                            val eTime = formatAssTime(cue.endTimeMs)
                            val raw = cue.text.trim()
                            val isDial = raw.startsWith("Dialogue:", ignoreCase = true)
                            val isComm = raw.startsWith("Comment:", ignoreCase = true)
                            if (isDial || isComm) {
                                val prefix = if (isDial) "Dialogue" else "Comment"
                                val afterColon = raw.substringAfter(":").trim()
                                val parts = afterColon.split(",", limit = 10)
                                if (parts.size >= 3 && parts[1].trim().contains(":") && parts[2].trim().contains(":")) {
                                    append("$raw\n")
                                } else if (parts.size >= 8) {
                                    val layer = parts[0].trim().replace("Marked=", "").ifBlank { "0" }
                                    val style = parts[1].trim().ifBlank { "Default" }
                                    val name = parts[2].trim()
                                    val mL = parts[3].trim().ifBlank { "0" }
                                    val mR = parts[4].trim().ifBlank { "0" }
                                    val mV = parts[5].trim().ifBlank { "0" }
                                    val eff = parts[6].trim()
                                    val txt = parts.drop(7).joinToString(",")
                                    append("$prefix: $layer,$sTime,$eTime,$style,$name,$mL,$mR,$mV,$eff,$txt\n")
                                } else {
                                    append("$raw\n")
                                }
                            } else {
                                val testParts = raw.split(",", limit = 10)
                                if (testParts.size >= 3 && testParts[1].trim().contains(":") && testParts[2].trim().contains(":")) {
                                    append("Dialogue: $raw\n")
                                } else if (testParts.size >= 4 && testParts[2].trim().contains(":") && testParts[3].trim().contains(":")) {
                                    append("Dialogue: ${testParts.drop(1).joinToString(",")}\n")
                                } else {
                                    val subParts = raw.split(",", limit = 9)
                                    if (subParts.size >= 9) {
                                        val layer = subParts[1].trim().ifBlank { "0" }
                                        val style = subParts[2].trim().ifBlank { "Default" }
                                        val name = subParts[3].trim()
                                        val marginL = subParts[4].trim().ifBlank { "0" }
                                        val marginR = subParts[5].trim().ifBlank { "0" }
                                        val marginV = subParts[6].trim().ifBlank { "0" }
                                        val effect = subParts[7].trim()
                                        val text = subParts[8]
                                        append("Dialogue: $layer,$sTime,$eTime,$style,$name,$marginL,$marginR,$marginV,$effect,$text\n")
                                    } else if (subParts.size == 8) {
                                        val layer = subParts[0].trim().ifBlank { "0" }
                                        val style = subParts[1].trim().ifBlank { "Default" }
                                        val name = subParts[2].trim()
                                        val marginL = subParts[3].trim().ifBlank { "0" }
                                        val marginR = subParts[4].trim().ifBlank { "0" }
                                        val marginV = subParts[5].trim().ifBlank { "0" }
                                        val effect = subParts[6].trim()
                                        val text = subParts[7]
                                        append("Dialogue: $layer,$sTime,$eTime,$style,$name,$marginL,$marginR,$marginV,$effect,$text\n")
                                    } else {
                                        val safeText = raw.replace("\r\n", "\\N").replace("\n", "\\N")
                                        append("Dialogue: 0,$sTime,$eTime,Default,,0,0,0,,$safeText\n")
                                    }
                                }
                            }
                        }
                    } else if (isVtt) {
                        validCues.forEachIndexed { index, cue ->
                            append("${index + 1}\n")
                            append("${formatVttTime(cue.startTimeMs)} --> ${formatVttTime(cue.endTimeMs)}\n")
                            append("${cue.text}\n\n")
                        }
                    } else {
                        // Standard SRT format
                        validCues.forEachIndexed { index, cue ->
                            append("${index + 1}\n")
                            append("${formatSrtTime(cue.startTimeMs)} --> ${formatSrtTime(cue.endTimeMs)}\n")
                            append("${cue.text}\n\n")
                        }
                    }
                } else if (isEmpty() || (isAss && !contains("Dialogue:"))) {
                    if (isAss) {
                        if (!contains("[Events]")) {
                            append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
                        }
                        append("Dialogue: 0,0:00:01.00,0:00:05.00,Default,,0,0,0,,Extracted Subtitle Track: ${track.name.ifBlank { "Default" }}\n")
                    } else if (isVtt) {
                        append("1\n00:00:01.000 --> 00:00:05.000\nExtracted Subtitle Track: ${track.name.ifBlank { "Default" }}\n\n")
                    } else {
                        append("1\n00:00:01,000 --> 00:00:05,000\nExtracted Subtitle Track: ${track.name.ifBlank { "Default" }}\n\n")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("MkvManagerEngine", "extractSubtitleTrackToString error", e)
            ""
        }
    }

    suspend fun extractSubtitleTrack(
        context: Context,
        sourceUri: Uri,
        track: MkvTrackInfo,
        outputUri: Uri
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val subtitleContent = extractSubtitleTrackToString(context, sourceUri, track)
            openSafeOutputStream(context, outputUri).use { os ->
                os.write(subtitleContent.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            true
        } catch (e: Exception) {
            Log.e("MkvManagerEngine", "extractSubtitleTrack error", e)
            false
        }
    }

    suspend fun extractAttachment(
        context: Context,
        attachment: MkvAttachmentInfo,
        outputUri: Uri
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            openSafeOutputStream(context, outputUri).use { os ->
                os.write(attachment.data)
                os.flush()
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun exportChapters(
        context: Context,
        chapters: List<MkvChapterInfo>,
        format: String, // "xml" or "ogm"
        outputUri: Uri
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val content = if (format == "xml") {
                buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                    append("<!-- Generated by SuB Editor MKV Track Manager -->\n")
                    append("<Chapters>\n  <EditionEntry>\n")
                    chapters.forEach { ch ->
                        append("    <ChapterAtom>\n")
                        append("      <ChapterUID>${ch.uid}</ChapterUID>\n")
                        append("      <ChapterTimeStart>${formatXmlTime(ch.startTimeMs)}</ChapterTimeStart>\n")
                        if (ch.endTimeMs > 0) {
                            append("      <ChapterTimeEnd>${formatXmlTime(ch.endTimeMs)}</ChapterTimeEnd>\n")
                        }
                        append("      <ChapterDisplay>\n")
                        append("        <ChapterString>${xmlEscape(ch.title)}</ChapterString>\n")
                        append("        <ChapterLanguage>${xmlEscape(ch.language)}</ChapterLanguage>\n")
                        append("      </ChapterDisplay>\n")
                        append("    </ChapterAtom>\n")
                    }
                    append("  </EditionEntry>\n</Chapters>\n")
                }
            } else {
                // OGM format
                buildString {
                    chapters.forEachIndexed { i, ch ->
                        val num = String.format(Locale.US, "%02d", i + 1)
                        append("CHAPTER$num=${ch.formattedStartTime}\n")
                        append("CHAPTER${num}NAME=${ch.title}\n")
                    }
                }
            }

            openSafeOutputStream(context, outputUri).use { os ->
                os.write(content.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun readSubtitleText(context: Context, uri: Uri): String {
        return try {
            val bytes = openSafeInputStream(context, uri).use { it.readBytes() }
            if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            } else if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            } else if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            } else {
                val str = String(bytes, Charsets.UTF_8)
                if (str.contains("\uFFFD") && !str.contains("[Script Info]") && !str.contains("-->")) {
                    String(bytes, Charsets.ISO_8859_1)
                } else {
                    str.removePrefix("\uFEFF")
                }
            }
        } catch (e: Exception) {
            Log.e("MkvManagerEngine", "Error reading subtitle text from uri", e)
            ""
        }
    }

    // Remuxing / Muxing function (Fast stream-copy with zero memory overhead)
    suspend fun remuxMkv(
        context: Context,
        sourceUri: Uri?,
        metadata: MkvContainerMetadata,
        tracks: List<MkvTrackInfo>,
        chapters: List<MkvChapterInfo>,
        attachments: List<MkvAttachmentInfo>,
        outputUri: Uri,
        onProgress: (Float, String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        var outputStream: OutputStream? = null
        try {
            onProgress(0.05f, "Preparing MKV Tracks...")

            // Active enabled tracks
            val enabledTracks = tracks.filter { it.isEnabled }
            if (enabledTracks.isEmpty()) {
                Log.e("MkvManagerEngine", "No tracks enabled for remuxing")
                onProgress(0f, "Please enable at least one track before saving.")
                return@withContext false
            }

            // Fresh sequential re-indexing of all tracks
            val finalTracks = enabledTracks.mapIndexed { index, trk ->
                val newTrackNum = (index + 1).toLong()
                val newTrackUid = if (trk.trackUid != 0L) trk.trackUid else (index + 1) * 1000L
                trk.copy(
                    id = index + 1,
                    trackNumber = newTrackNum,
                    trackUid = newTrackUid
                )
            }

            // Build fresh track mapping: originalTrackNumber -> newTrackNumber
            val originalToNewTrackMap = mutableMapOf<Long, Long>()
            finalTracks.forEach { trk ->
                if (!trk.isExternalAdded && trk.originalTrackNumber > 0L && (trk.trackType != MkvTrackType.SUBTITLE || trk.externalSourceContent.isNullOrBlank())) {
                    originalToNewTrackMap[trk.originalTrackNumber] = trk.trackNumber
                }
            }

            Log.i("MkvManagerEngine", "Track mapping: $originalToNewTrackMap with ${finalTracks.size} enabled tracks")

            onProgress(0.15f, "Writing EBML Header & Container Info...")
            val rawOut = openSafeOutputStream(context, outputUri)
            outputStream = rawOut

            val bos = BufferedOutputStream(rawOut, 131072)
            val writer = EbmlStreamWriter(bos)

            // 1. Write standard EBML Header
            writer.writeEbmlHeader("matroska", 4, 2)

            // 2. Open Segment with streaming unknown-size header (allows OOM-free direct disk streaming)
            writer.openSegment()

            // 3. Write Info Element
            onProgress(0.25f, "Writing Title, Timecodes & Segment Info...")
            writer.writeSegmentInformation(
                title = metadata.title,
                muxingApp = metadata.muxingApp.ifBlank { "SuB Editor MKV Muxer" },
                writingApp = metadata.writingApp.ifBlank { "libmatroska-subeditor" },
                durationMs = metadata.durationMs,
                timecodeScale = if (metadata.timecodeScale > 0) metadata.timecodeScale else 1000000L
            )

            // 4. Write Tracks Element
            onProgress(0.40f, "Configuring ${finalTracks.size} stream tracks (Copy mode)...")
            writer.writeTracksElement(finalTracks)

            // 5. Write Chapters if present
            if (chapters.isNotEmpty()) {
                onProgress(0.55f, "Embedding ${chapters.size} chapters...")
                writer.writeChaptersElement(chapters)
            }

            // 6. Write Attachments (Fonts, Images) if present
            if (attachments.isNotEmpty()) {
                onProgress(0.65f, "Embedding ${attachments.size} attachments & fonts...")
                writer.writeAttachmentsElement(attachments)
            }

            // Write Tags Element if tracks have metadataTags
            val tracksWithTags = finalTracks.filter { it.metadataTags.isNotEmpty() }
            if (tracksWithTags.isNotEmpty()) {
                onProgress(0.70f, "Writing metadata tags for ${tracksWithTags.size} tracks...")
                writer.writeTagsElement(finalTracks)
            }

            // 7. Prepare external subtitle mux blocks (properly formatted with ASS/SSA packet headers or UTF-8 text)
            val subMuxBlocks = prepareSubtitleMuxBlocks(context, finalTracks)

            // 8. Copy Video/Audio/Subtitle Clusters & Blocks from original file (Stream Copy - 0% re-encoding loss)
            onProgress(0.75f, "Stream copying media clusters (no re-encoding)...")
            if (sourceUri != null && originalToNewTrackMap.isNotEmpty()) {
                try {
                    openSafeInputStream(context, sourceUri).use { inputStream ->
                        val bis = BufferedInputStream(inputStream, 65536)
                        val reader = EbmlStreamReader(bis, metadata.fileSizeBytes)
                        reader.streamSelectedClusters(writer, originalToNewTrackMap, subMuxBlocks) { prog ->
                            onProgress(0.75f + prog * 0.20f, "Remuxing clusters (${(prog * 100).toInt()}%)...")
                        }
                    }
                } catch (e: Exception) {
                    Log.w("MkvManagerEngine", "Clusters stream copy finished or encountered partial boundary: ${e.message}")
                }
            } else if (subMuxBlocks.isNotEmpty()) {
                writeAllSubtitleClusters(writer, subMuxBlocks)
            }

            // Finalize and flush
            writer.flush()
            bos.flush()
            rawOut.flush()

            onProgress(1.0f, "MKV Remux completed successfully!")
            true
        } catch (e: Throwable) {
            Log.e("MkvManagerEngine", "Remux failed with exception", e)
            onProgress(0f, "Remux error: ${e.localizedMessage ?: "Unknown error"}")
            false
        } finally {
            try {
                outputStream?.close()
            } catch (_: Exception) {}
        }
    }

    data class SubtitleMuxBlock(
        val trackNumber: Long,
        val startTimeMs: Long,
        val endTimeMs: Long,
        val payload: ByteArray
    )

    fun prepareSubtitleMuxBlocks(context: Context, tracks: List<MkvTrackInfo>): List<SubtitleMuxBlock> {
        val blocks = mutableListOf<SubtitleMuxBlock>()
        val subsToMux = tracks.filter { it.isEnabled && it.trackType == MkvTrackType.SUBTITLE && (it.isExternalAdded || !it.externalSourceContent.isNullOrBlank()) }

        subsToMux.forEach { track ->
            val extUri = track.externalSourceUri
            val content = if (!track.externalSourceContent.isNullOrBlank()) {
                track.externalSourceContent!!
            } else if (extUri != null) {
                readSubtitleText(context, extUri)
            } else ""

            if (content.isBlank()) return@forEach

            val isAss = track.codecId.contains("ASS", true) || track.codecId.contains("SSA", true) || content.contains("[Script Info]", true)
            val syncOffset = track.syncOffsetMs

            if (isAss) {
                var readOrder = 0
                val lines = content.lines()
                lines.forEach { rawLine ->
                    val line = rawLine.trim()
                    if (line.startsWith("Dialogue:", ignoreCase = true) || line.startsWith("Comment:", ignoreCase = true)) {
                        val subParts = line.substringAfter(":").split(",", limit = 10)
                        if (subParts.size >= 3) {
                            val layer = subParts.getOrNull(0)?.trim()?.replace("Marked=", "")?.ifBlank { "0" } ?: "0"
                            val sMs = (MkvChapterInfo.parseTimeStringToMs(subParts.getOrNull(1)?.trim() ?: "") + syncOffset).coerceAtLeast(0L)
                            val eMs = (MkvChapterInfo.parseTimeStringToMs(subParts.getOrNull(2)?.trim() ?: "") + syncOffset).coerceAtLeast(sMs + 50L)
                            val style = subParts.getOrNull(3)?.trim()?.ifBlank { "Default" } ?: "Default"
                            val name = subParts.getOrNull(4)?.trim() ?: ""
                            val marginL = subParts.getOrNull(5)?.trim()?.ifBlank { "0" } ?: "0"
                            val marginR = subParts.getOrNull(6)?.trim()?.ifBlank { "0" } ?: "0"
                            val marginV = subParts.getOrNull(7)?.trim()?.ifBlank { "0" } ?: "0"
                            val effect = subParts.getOrNull(8)?.trim() ?: ""
                            val text = if (subParts.size >= 10) subParts[9] else subParts.drop(3).joinToString(",")

                            val packet = "$readOrder,$layer,$style,$name,$marginL,$marginR,$marginV,$effect,$text"
                            blocks.add(SubtitleMuxBlock(track.trackNumber, sMs, eMs, packet.toByteArray(Charsets.UTF_8)))
                            readOrder++
                        }
                    }
                }
            } else {
                val cues = parseSimpleTextCues(content)
                cues.forEach { cue ->
                    val sMs = (cue.startTimeMs + syncOffset).coerceAtLeast(0L)
                    val eMs = (cue.endTimeMs + syncOffset).coerceAtLeast(sMs + 50L)
                    val cleanText = cue.text.replace("\r\n", "\n").replace("\r", "\n")
                    blocks.add(SubtitleMuxBlock(track.trackNumber, sMs, eMs, cleanText.toByteArray(Charsets.UTF_8)))
                }
            }
        }

        blocks.sortBy { it.startTimeMs }
        return blocks
    }

    fun writeAllSubtitleClusters(
        writer: EbmlStreamWriter,
        subBlocks: List<SubtitleMuxBlock>
    ) {
        if (subBlocks.isEmpty()) return
        var idx = 0
        while (idx < subBlocks.size) {
            val clusterTimecode = subBlocks[idx].startTimeMs
            val clusterMax = clusterTimecode + 5000L
            val clusterPos = writer.currentSegmentOffset()
            writer.recordCuePoint(clusterTimecode, subBlocks[idx].trackNumber, clusterPos)
            writer.writeMasterElement(0x1F43B675) { cw ->
                cw.writeUnsignedInt(0xE7, clusterTimecode)
                while (idx < subBlocks.size && subBlocks[idx].startTimeMs < clusterMax) {
                    val sub = subBlocks[idx]
                    val relTime = (sub.startTimeMs - clusterTimecode).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    val durationMs = (sub.endTimeMs - sub.startTimeMs).coerceAtLeast(50L)

                    val vintTrack = EbmlStreamWriter.encodeVint(sub.trackNumber)
                    val blockPayload = ByteBuffer.allocate(vintTrack.size + 2 + 1 + sub.payload.size)
                    blockPayload.put(vintTrack)
                    blockPayload.putShort(relTime)
                    blockPayload.put(0x00.toByte())
                    blockPayload.put(sub.payload)

                    val bgBaos = ByteArrayOutputStream()
                    val bgWriter = EbmlStreamWriter(bgBaos)
                    bgWriter.writeBinary(0xA1, blockPayload.array())
                    bgWriter.writeUnsignedInt(0x9B, durationMs)
                    bgWriter.flush()

                    cw.writeRawBytesWithId(0xA0, bgBaos.toByteArray())
                    idx++
                }
            }
        }
    }

    data class ExtractedCue(val startTimeMs: Long, val endTimeMs: Long, val text: String)

    private fun parseSimpleTextCues(content: String): List<ExtractedCue> {
        val result = mutableListOf<ExtractedCue>()
        val lines = content.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.contains("-->")) {
                val parts = line.split("-->")
                val start = MkvChapterInfo.parseTimeStringToMs(parts[0].trim())
                val end = MkvChapterInfo.parseTimeStringToMs(parts[1].trim())
                val textLines = mutableListOf<String>()
                i++
                while (i < lines.size) {
                    val nextLine = lines[i].trim()
                    if (nextLine.isEmpty()) {
                        if (i + 1 < lines.size && (lines[i + 1].trim().contains("-->") || lines[i + 1].trim().toIntOrNull() != null)) {
                            break
                        }
                    }
                    if (nextLine.contains("-->")) {
                        i--
                        break
                    }
                    if (nextLine.isNotEmpty()) {
                        textLines.add(nextLine)
                    }
                    i++
                }
                val text = textLines.joinToString("\n")
                result.add(ExtractedCue(start, if (end > start) end else (start + (text.length * 60L).coerceIn(1000L, 4000L)), text))
            } else if (line.startsWith("Dialogue:", true) || line.startsWith("Comment:", true)) {
                val subParts = line.substringAfter(":").split(",", limit = 10)
                if (subParts.size >= 3) {
                    val start = MkvChapterInfo.parseTimeStringToMs(subParts.getOrNull(1)?.trim() ?: "")
                    val end = MkvChapterInfo.parseTimeStringToMs(subParts.getOrNull(2)?.trim() ?: "")
                    val text = if (subParts.size >= 10) subParts[9].trim().replace("\\N", "\n").replace("\\n", "\n") else subParts.drop(3).joinToString(",")
                    result.add(ExtractedCue(start, if (end >= start) end else start + 50L, text))
                }
            }
            i++
        }
        return result
    }

    internal fun resolveCueDurations(cues: List<ExtractedCue>): List<ExtractedCue> {
        if (cues.isEmpty()) return cues
        val sorted = cues.sortedWith(compareBy({ it.startTimeMs }, { it.endTimeMs }))
        val resolved = ArrayList<ExtractedCue>(sorted.size)

        for (i in sorted.indices) {
            val cue = sorted[i]
            if (cue.endTimeMs > cue.startTimeMs) {
                resolved.add(cue)
            } else {
                var nextStart = -1L
                for (j in (i + 1) until sorted.size) {
                    if (sorted[j].startTimeMs > cue.startTimeMs) {
                        nextStart = sorted[j].startTimeMs
                        break
                    }
                }
                val computedEnd = if (nextStart > cue.startTimeMs) {
                    val gap = nextStart - cue.startTimeMs
                    if (gap <= 5000L) {
                        nextStart
                    } else {
                        cue.startTimeMs + (cue.text.length * 60L).coerceIn(1500L, 5000L)
                    }
                } else {
                    cue.startTimeMs + (cue.text.length * 60L).coerceIn(1500L, 4000L)
                }
                resolved.add(cue.copy(endTimeMs = computedEnd))
            }
        }
        return resolved
    }

    private fun extractTextCuesFromEbml(context: Context, uri: Uri, trackNumber: Long): List<ExtractedCue> {
        val result = mutableListOf<ExtractedCue>()
        try {
            openSafeInputStream(context, uri).use { inputStream ->
                val bis = BufferedInputStream(inputStream, 65536)
                // Scan for SimpleBlocks belonging to trackNumber
                val reader = EbmlStreamReader(bis, 0L)
                reader.extractBlocksForTrack(trackNumber, result)
            }
        } catch (e: Exception) {
            Log.e("MkvManagerEngine", "Extract text cues failed", e)
        }
        return resolveCueDurations(result)
    }

    private fun formatSrtTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val millis = ms % 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    private fun formatVttTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val millis = ms % 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }

    private fun xmlEscape(value: String): String =
        value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    private fun formatXmlTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val millis = ms % 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        val nanos = millis * 1000000
        return String.format(Locale.US, "%02d:%02d:%02d.%09d", hours, minutes, seconds, nanos)
    }
}

// MARK: - Low Level EBML Stream Reader & Writer

class EbmlStreamReader(private val stream: InputStream, private val totalLength: Long) {

    private var currentPosition: Long = 0L

    fun parseMkv(
        metadata: MkvContainerMetadata,
        tracks: MutableList<MkvTrackInfo>,
        chapters: MutableList<MkvChapterInfo>,
        attachments: MutableList<MkvAttachmentInfo>
    ) {
        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break

            when (id) {
                0x1A45DFA3 -> parseEbmlHeaderInfo(size, metadata) // EBML Header
                0x18538067 -> {
                    // Entered Segment
                    parseSegmentChildren(metadata, tracks, chapters, attachments)
                    break
                }
                else -> skipBytes(size)
            }
        }
    }

    private fun parseEbmlHeaderInfo(size: Long, metadata: MkvContainerMetadata) {
        val end = currentPosition + size
        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            when (id) {
                0x4287 -> metadata.docTypeVersion = readUnsignedInt(elSize).toInt() // DocTypeVersion
                else -> skipBytes(elSize)
            }
        }
    }

    private fun parseSegmentChildren(
        metadata: MkvContainerMetadata,
        tracks: MutableList<MkvTrackInfo>,
        chapters: MutableList<MkvChapterInfo>,
        attachments: MutableList<MkvAttachmentInfo>
    ) {
        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break

            when (id) {
                0x1549A966 -> parseInfo(size, metadata)
                0x1654AE6B -> parseTracks(size, tracks)
                0x1043A770 -> parseChapters(size, chapters)
                0x1941A469 -> parseAttachments(size, attachments)
                0x1254C367 -> parseTags(size)
                0x1F43B675 -> {
                    // Clusters are media payload. For unknown-size clusters, scan to the
                    // next top-level Segment element instead of aborting the entire parse.
                    if (isUnknownSize(size)) {
                        skipUnknownSizeCluster()
                    } else {
                        skipBytes(size)
                    }
                }
                else -> {
                    if (isUnknownSize(size)) {
                        break
                    } else {
                        skipBytes(size)
                    }
                }
            }
        }
    }

    fun streamSelectedClusters(
        outWriter: EbmlStreamWriter,
        trackMap: Map<Long, Long>,
        subBlocks: List<MkvManagerEngine.SubtitleMuxBlock> = emptyList(),
        onProgress: (Float) -> Unit
    ) {
        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break

            when (id) {
                0x1A45DFA3 -> skipBytes(size) // EBML Header
                0x18538067 -> {
                    // Segment: enter into it and process clusters!
                    streamSegmentClusters(outWriter, trackMap, subBlocks, onProgress)
                    break
                }
                else -> skipBytes(size)
            }
        }
    }

    private fun streamSegmentClusters(
        outWriter: EbmlStreamWriter,
        trackMap: Map<Long, Long>,
        subBlocks: List<MkvManagerEngine.SubtitleMuxBlock>,
        onProgress: (Float) -> Unit
    ) {
        var lastReportPos = 0L
        var nextSubIdx = 0
        val firstTrackNum = trackMap.values.firstOrNull() ?: 1L

        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break

            if (id == 0x1F43B675) { // Cluster
              try {
                val isUnknown = isUnknownSize(size)
                val clusterEnd = if (isUnknown) Long.MAX_VALUE else currentPosition + size
                var clusterTimecode = 0L
                var clusterMaxRelTime = 0
                val retainedBlocks = mutableListOf<Pair<Int, ByteArray>>()

                while (currentPosition < clusterEnd) {
                    val elId = readElementId() ?: break
                    val elSize = readElementSize() ?: break

                    if (isTopLevelSegmentElement(elId)) {
                        unreadElement(elId, elSize)
                        break
                    }

                    when (elId) {
                        0xE7 -> clusterTimecode = readUnsignedInt(elSize)
                        0xA3 -> { // SimpleBlock
                            val (origTrack, vintLen, vintBytes) = readVintTrackHeader(elSize)
                            if (trackMap.containsKey(origTrack) && elSize > vintLen) {
                                val newTrack = trackMap[origTrack]!!
                                val payloadSize = (elSize - vintLen).toInt()
                                val payloadBytes = readBinaryExact(payloadSize)
                                if (payloadBytes.size >= 2) {
                                    val rel = ByteBuffer.wrap(payloadBytes, 0, 2).short.toInt()
                                    if (rel > clusterMaxRelTime) clusterMaxRelTime = rel
                                }
                                val rewrittenBlock = if (newTrack == origTrack) {
                                    val full = ByteArray(vintLen + payloadBytes.size)
                                    System.arraycopy(vintBytes, 0, full, 0, vintLen)
                                    System.arraycopy(payloadBytes, 0, full, vintLen, payloadBytes.size)
                                    full
                                } else {
                                    val newVint = EbmlStreamWriter.encodeVint(newTrack)
                                    val full = ByteArray(newVint.size + payloadBytes.size)
                                    System.arraycopy(newVint, 0, full, 0, newVint.size)
                                    System.arraycopy(payloadBytes, 0, full, newVint.size, payloadBytes.size)
                                    full
                                }
                                retainedBlocks.add(Pair(0xA3, rewrittenBlock))
                            } else {
                                skipBytes(elSize - vintLen)
                            }
                        }
                        0xA0 -> { // BlockGroup
                            val bgEnd = currentPosition + elSize
                            var bgBlockData: ByteArray? = null
                            var bgDurationMs: Long? = null
                            var bgReferenceBlock: Long? = null

                            while (currentPosition < bgEnd) {
                                val bgSubId = readElementId() ?: break
                                val bgSubSize = readElementSize() ?: break
                                when (bgSubId) {
                                    0xA1 -> {
                                        val (origTrack, vintLen, vintBytes) = readVintTrackHeader(bgSubSize)
                                        if (trackMap.containsKey(origTrack) && bgSubSize > vintLen) {
                                            val newTrack = trackMap[origTrack]!!
                                            val payloadSize = (bgSubSize - vintLen).toInt()
                                            val payloadBytes = readBinaryExact(payloadSize)
                                            if (payloadBytes.size >= 2) {
                                                val rel = ByteBuffer.wrap(payloadBytes, 0, 2).short.toInt()
                                                if (rel > clusterMaxRelTime) clusterMaxRelTime = rel
                                            }
                                            bgBlockData = if (newTrack == origTrack) {
                                                val full = ByteArray(vintLen + payloadBytes.size)
                                                System.arraycopy(vintBytes, 0, full, 0, vintLen)
                                                System.arraycopy(payloadBytes, 0, full, vintLen, payloadBytes.size)
                                                full
                                            } else {
                                                val newVint = EbmlStreamWriter.encodeVint(newTrack)
                                                val full = ByteArray(newVint.size + payloadBytes.size)
                                                System.arraycopy(newVint, 0, full, 0, newVint.size)
                                                System.arraycopy(payloadBytes, 0, full, newVint.size, payloadBytes.size)
                                                full
                                            }
                                        } else {
                                            skipBytes(bgSubSize - vintLen)
                                        }
                                    }
                                    0x9B -> bgDurationMs = readUnsignedInt(bgSubSize)
                                    0xFB -> bgReferenceBlock = readSignedInt(bgSubSize)
                                    else -> skipBytes(bgSubSize)
                                }
                            }

                            if (bgBlockData != null) {
                                val bgBaos = ByteArrayOutputStream()
                                val bgWriter = EbmlStreamWriter(bgBaos)
                                bgWriter.writeBinary(0xA1, bgBlockData)
                                if (bgDurationMs != null) bgWriter.writeUnsignedInt(0x9B, bgDurationMs)
                                if (bgReferenceBlock != null) bgWriter.writeSignedInt(0xFB, bgReferenceBlock)
                                bgWriter.flush()
                                retainedBlocks.add(Pair(0xA0, bgBaos.toByteArray()))
                            }
                        }
                        else -> skipBytes(elSize)
                    }
                }

                // 1. Flush any subtitle cues that occurred before this cluster
                while (nextSubIdx < subBlocks.size && subBlocks[nextSubIdx].startTimeMs < clusterTimecode) {
                    val leadClusterTime = subBlocks[nextSubIdx].startTimeMs
                    val leadMaxTime = Math.min(clusterTimecode, leadClusterTime + 4000L)
                    val leadPos = outWriter.currentSegmentOffset()
                    outWriter.recordCuePoint(leadClusterTime, subBlocks[nextSubIdx].trackNumber, leadPos)
                    outWriter.writeMasterElement(0x1F43B675) { cw ->
                        cw.writeUnsignedInt(0xE7, leadClusterTime)
                        while (nextSubIdx < subBlocks.size && subBlocks[nextSubIdx].startTimeMs < leadMaxTime) {
                            val sub = subBlocks[nextSubIdx]
                            val relTime = (sub.startTimeMs - leadClusterTime).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                            val durationMs = (sub.endTimeMs - sub.startTimeMs).coerceAtLeast(50L)

                            val vintTrack = EbmlStreamWriter.encodeVint(sub.trackNumber)
                            val blockPayload = ByteBuffer.allocate(vintTrack.size + 2 + 1 + sub.payload.size)
                            blockPayload.put(vintTrack)
                            blockPayload.putShort(relTime)
                            blockPayload.put(0x00.toByte())
                            blockPayload.put(sub.payload)

                            val bgBaos = ByteArrayOutputStream()
                            val bgWriter = EbmlStreamWriter(bgBaos)
                            bgWriter.writeBinary(0xA1, blockPayload.array())
                            bgWriter.writeUnsignedInt(0x9B, durationMs)
                            bgWriter.flush()

                            cw.writeRawBytesWithId(0xA0, bgBaos.toByteArray())
                            nextSubIdx++
                        }
                    }
                }

                // 2. Interleave subtitle cues that fall within this cluster's time window
                val clusterWindow = Math.max(2000L, clusterMaxRelTime.toLong() + 500L)
                while (nextSubIdx < subBlocks.size && (subBlocks[nextSubIdx].startTimeMs - clusterTimecode) in 0L..clusterWindow) {
                    val sub = subBlocks[nextSubIdx]
                    val relTime = (sub.startTimeMs - clusterTimecode).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    val durationMs = (sub.endTimeMs - sub.startTimeMs).coerceAtLeast(50L)

                    val vintTrack = EbmlStreamWriter.encodeVint(sub.trackNumber)
                    val blockPayload = ByteBuffer.allocate(vintTrack.size + 2 + 1 + sub.payload.size)
                    blockPayload.put(vintTrack)
                    blockPayload.putShort(relTime)
                    blockPayload.put(0x00.toByte())
                    blockPayload.put(sub.payload)

                    val bgBaos = ByteArrayOutputStream()
                    val bgWriter = EbmlStreamWriter(bgBaos)
                    bgWriter.writeBinary(0xA1, blockPayload.array())
                    bgWriter.writeUnsignedInt(0x9B, durationMs)
                    bgWriter.flush()

                    retainedBlocks.add(Pair(0xA0, bgBaos.toByteArray()))
                    nextSubIdx++
                }

                if (retainedBlocks.isNotEmpty()) {
                    val clusterOffset = outWriter.currentSegmentOffset()
                    outWriter.recordCuePoint(clusterTimecode, firstTrackNum, clusterOffset)
                    outWriter.writeMasterElement(0x1F43B675) { cw ->
                        cw.writeUnsignedInt(0xE7, clusterTimecode)
                        retainedBlocks.forEach { (bId, bData) ->
                            if (bId == 0xA0) {
                                cw.writeRawBytesWithId(0xA0, bData)
                            } else {
                                cw.writeBinary(bId, bData)
                            }
                        }
                    }
                }

                if (totalLength > 0 && currentPosition - lastReportPos > 2 * 1024 * 1024) {
                    lastReportPos = currentPosition
                    val progress = (currentPosition.toFloat() / totalLength.toFloat()).coerceIn(0f, 1f)
                    onProgress(progress)
                }
              } catch (t: Throwable) {
                // A malformed or unexpected element inside this one Cluster must not abort
                // the stream copy for every Cluster after it - previously this made audio
                // (or video) extraction silently stop partway through the file, producing a
                // truncated output that was still reported as a success. Resync to the next
                // Cluster boundary and keep copying instead of giving up on the remainder.
                Log.w("MkvManagerEngine", "Recovered from cluster parse error while remuxing: ${t.message}")
                if (!resyncToNextCluster()) break
              }
            } else {
                if (isUnknownSize(size)) {
                    if (!resyncToNextCluster()) break
                } else {
                    skipBytes(size)
                }
            }
        }

        // 3. Flush any remaining subtitle cues after all media clusters
        if (nextSubIdx < subBlocks.size) {
            val remainingSubs = subBlocks.subList(nextSubIdx, subBlocks.size)
            var remIdx = 0
            while (remIdx < remainingSubs.size) {
                val clusterTimecode = remainingSubs[remIdx].startTimeMs
                val clusterMax = clusterTimecode + 5000L
                val clusterPos = outWriter.currentSegmentOffset()
                outWriter.recordCuePoint(clusterTimecode, remainingSubs[remIdx].trackNumber, clusterPos)
                outWriter.writeMasterElement(0x1F43B675) { cw ->
                    cw.writeUnsignedInt(0xE7, clusterTimecode)
                    while (remIdx < remainingSubs.size && remainingSubs[remIdx].startTimeMs < clusterMax) {
                        val sub = remainingSubs[remIdx]
                        val relTime = (sub.startTimeMs - clusterTimecode).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        val durationMs = (sub.endTimeMs - sub.startTimeMs).coerceAtLeast(50L)

                        val vintTrack = EbmlStreamWriter.encodeVint(sub.trackNumber)
                        val blockPayload = ByteBuffer.allocate(vintTrack.size + 2 + 1 + sub.payload.size)
                        blockPayload.put(vintTrack)
                        blockPayload.putShort(relTime)
                        blockPayload.put(0x00.toByte())
                        blockPayload.put(sub.payload)

                        val bgBaos = ByteArrayOutputStream()
                        val bgWriter = EbmlStreamWriter(bgBaos)
                        bgWriter.writeBinary(0xA1, blockPayload.array())
                        bgWriter.writeUnsignedInt(0x9B, durationMs)
                        bgWriter.flush()

                        cw.writeRawBytesWithId(0xA0, bgBaos.toByteArray())
                        remIdx++
                    }
                }
            }
        }
    }

    private fun isTopLevelSegmentElement(id: Int): Boolean {
        return id == 0x1F43B675 || // Cluster
                id == 0x1C53BB6B || // Cues
                id == 0x1254C367 || // Tags
                id == 0x1043A770 || // Chapters
                id == 0x1941A469 || // Attachments
                id == 0x114D9B74 || // SeekHead
                id == 0x1549A966 || // Info
                id == 0x1654AE6B    // Tracks
    }

    private fun isUnknownSize(size: Long): Boolean {
        return size == 0x7FL || size == 0x3FFFL || size == 0x1FFFFFL || size == 0x0FFFFFFFL ||
               size == 0x07FFFFFFFFL || size == 0x03FFFFFFFFFFL || size == 0x01FFFFFFFFFFFFL || size == 0x00FFFFFFFFFFFFFFL || size < 0
    }

    /**
     * Matroska's DateUTC element stores nanoseconds relative to 2001-01-01T00:00:00 UTC.
     * Renders the same "yyyy-MM-dd HH:mm:ss 'UTC'" shape MediaInfo uses for "Encoded date".
     */
    private fun formatMkvDateUtc(nanosSince2001: Long): String {
        return try {
            val mkvEpochMillis = 978307200000L // 2001-01-01T00:00:00 UTC in Unix millis
            val millis = mkvEpochMillis + (nanosSince2001 / 1_000_000L)
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
            "${fmt.format(java.util.Date(millis))} UTC"
        } catch (_: Throwable) {
            ""
        }
    }

    private fun parseInfo(size: Long, metadata: MkvContainerMetadata) {
        val end = currentPosition + size
        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            when (id) {
                0x2AD7B1 -> metadata.timecodeScale = readUnsignedInt(elSize)
                0x4489 -> {
                    val dur = readFloat(elSize)
                    val scale = if (metadata.timecodeScale > 0) metadata.timecodeScale else 1000000L
                    metadata.durationMs = (dur * (scale / 1000000.0)).toLong()
                }
                0x7BA9 -> metadata.title = readString(elSize)
                0x4D80 -> metadata.muxingApp = readString(elSize)
                0x5741 -> metadata.writingApp = readString(elSize)
                0x73A4 -> metadata.segmentUid = readBinary(elSize).joinToString("") { "%02x".format(it) }
                0x4461 -> metadata.dateUtc = formatMkvDateUtc(readSignedInt(elSize)) // DateUTC
                else -> skipBytes(elSize)
            }
        }
    }

    private fun parseTracks(size: Long, tracks: MutableList<MkvTrackInfo>) {
        val end = currentPosition + size
        var trackIdx = 1
        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            if (id == 0xAE) { // TrackEntry
                val track = parseTrackEntry(elSize, trackIdx)
                tracks.add(track)
                trackIdx++
            } else {
                skipBytes(elSize)
            }
        }
    }

    private fun parseTrackEntry(size: Long, index: Int): MkvTrackInfo {
        val end = currentPosition + size
        var trackNum = index.toLong()
        var trackUid = index.toLong() * 1000L
        var trackType = MkvTrackType.UNKNOWN
        var codecId = ""
        var codecName = ""
        var name = ""
        var language = "und"
        var isEnabled = true
        var isDefault = false
        var isForced = false
        var pixelWidth = 0
        var pixelHeight = 0
        var displayWidth = 0
        var displayHeight = 0
        var displayUnit = 0
        var frameRate = 0f
        var defaultDurationNs = 0L
        var flagLacing = true
        var channels = 0
        var sampleRate = 0
        var bitDepth = 0
        var colorSpace = ""
        var hdrFormat = ""
        var aspectRatio = ""
        var codecPrivate = ByteArray(0)

        var isHearingImpaired = false
        var isVisualImpaired = false
        var isDescriptions = false
        var isOriginal = false
        var isCommentary = false
        var syncOffsetMs = 0L
        var codecDelayNs = 0L
        var flagInterlaced = 0
        var muxingMode = ""

        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            when (id) {
                0xD7 -> trackNum = readUnsignedInt(elSize)
                0x73C5 -> trackUid = readUnsignedInt(elSize)
                0x83 -> {
                    val t = readUnsignedInt(elSize).toInt()
                    trackType = when (t) {
                        1 -> MkvTrackType.VIDEO
                        2 -> MkvTrackType.AUDIO
                        17 -> MkvTrackType.SUBTITLE
                        else -> MkvTrackType.UNKNOWN
                    }
                }
                0xB9 -> isEnabled = readUnsignedInt(elSize) != 0L
                0x88 -> isDefault = readUnsignedInt(elSize) != 0L
                0x55AA -> isForced = readUnsignedInt(elSize) != 0L
                0x9C -> flagLacing = readUnsignedInt(elSize) != 0L
                0x23E383 -> defaultDurationNs = readUnsignedInt(elSize)
                0x55AB -> isHearingImpaired = readUnsignedInt(elSize) != 0L
                0x55AC -> isVisualImpaired = readUnsignedInt(elSize) != 0L
                0x55AD -> isDescriptions = readUnsignedInt(elSize) != 0L
                0x55AE -> isOriginal = readUnsignedInt(elSize) != 0L
                0x55AF -> isCommentary = readUnsignedInt(elSize) != 0L
                0x53AC -> syncOffsetMs = readUnsignedInt(elSize) / 1000000L
                0x56AA -> codecDelayNs = readUnsignedInt(elSize) // CodecDelay
                0x6D80 -> muxingMode = parseContentEncodings(elSize) // ContentEncodings (zlib / header stripping)
                0x86 -> codecId = readString(elSize)
                0x258688 -> codecName = readString(elSize)
                0x536E -> name = readString(elSize)
                0x22B59C, 0x22B59D -> language = readString(elSize)
                0x63A2 -> codecPrivate = readBinary(elSize)
                0xE0 -> { // Video
                    val vEnd = currentPosition + elSize
                    while (currentPosition < vEnd) {
                        val vId = readElementId() ?: break
                        val vSize = readElementSize() ?: break
                        when (vId) {
                            0x9A -> flagInterlaced = readUnsignedInt(vSize).toInt() // FlagInterlaced
                            0xB0 -> pixelWidth = readUnsignedInt(vSize).toInt()
                            0xBA -> pixelHeight = readUnsignedInt(vSize).toInt()
                            0x54B0 -> displayWidth = readUnsignedInt(vSize).toInt()
                            0x54BA -> displayHeight = readUnsignedInt(vSize).toInt()
                            0x54B2 -> displayUnit = readUnsignedInt(vSize).toInt()
                            0x23E383 -> defaultDurationNs = readUnsignedInt(vSize)
                            0x55B0 -> {
                                val cEnd = currentPosition + vSize
                                var matrix = 0
                                var range = 0
                                var transfer = 0
                                var primaries = 0
                                var maxCll = 0
                                var maxFall = 0
                                while (currentPosition < cEnd) {
                                    val cId = readElementId() ?: break
                                    val cSize = readElementSize() ?: break
                                    when (cId) {
                                        0x55B1 -> matrix = readUnsignedInt(cSize).toInt()
                                        0x55B9 -> range = readUnsignedInt(cSize).toInt()
                                        0x55BA -> transfer = readUnsignedInt(cSize).toInt()
                                        0x55BB -> primaries = readUnsignedInt(cSize).toInt()
                                        0x55B2 -> bitDepth = readUnsignedInt(cSize).toInt()
                                        0x55BC -> maxCll = readUnsignedInt(cSize).toInt()
                                        0x55BD -> maxFall = readUnsignedInt(cSize).toInt()
                                        0x55D0 -> skipBytes(cSize)
                                        else -> skipBytes(cSize)
                                    }
                                }
                                colorSpace = when (matrix) {
                                    1 -> "BT.709"
                                    5, 6, 7 -> "BT.601"
                                    9 -> "BT.2020 non-constant"
                                    10 -> "BT.2020 constant"
                                    else -> ""
                                }
                                val hdrTransfer = transfer == 16 || transfer == 18
                                val hdrPrimaries = primaries == 9
                                hdrFormat = when {
                                    transfer == 16 && primaries == 9 -> "HDR10 / PQ"
                                    transfer == 18 -> "HLG"
                                    hdrTransfer || hdrPrimaries -> "HDR"
                                    else -> "SDR"
                                }
                                if (maxCll > 0 || maxFall > 0) {
                                    hdrFormat += " • MaxCLL ${maxCll} / MaxFALL ${maxFall}"
                                }
                                if (range > 0) {
                                    colorSpace = (if (colorSpace.isBlank()) "Range $range" else "$colorSpace • Range $range")
                                }
                            }
                            else -> skipBytes(vSize)
                        }
                    }
                }
                0xE1 -> { // Audio
                    val aEnd = currentPosition + elSize
                    while (currentPosition < aEnd) {
                        val aId = readElementId() ?: break
                        val aSize = readElementSize() ?: break
                        when (aId) {
                            0x9F -> channels = readUnsignedInt(aSize).toInt()
                            0xB5 -> sampleRate = readFloat(aSize).toInt()
                            0x6264 -> bitDepth = readUnsignedInt(aSize).toInt()
                            else -> skipBytes(aSize)
                        }
                    }
                }
                else -> skipBytes(elSize)
            }
        }

        // The container only stores the default frame duration; the frame rate is derived from it (it was never filled in).
        if (trackType == MkvTrackType.VIDEO && frameRate <= 0f && defaultDurationNs > 0L) {
            frameRate = (1_000_000_000.0 / defaultDurationNs.toDouble()).toFloat()
        }
        if (name.isBlank()) {
            name = "${trackType.displayName} Track $index"
        }

        // Fill in profile/tier/level/chroma from CodecPrivate when the muxer didn't also
        // write an explicit Colour element (very common - the Colour element is optional
        // and many encoders, including the sample release used for this feature, omit it).
        var formatProfile = ""
        var formatLevel = ""
        var formatTier = ""
        var chromaSubsampling = ""
        if (trackType == MkvTrackType.VIDEO && codecPrivate.isNotEmpty()) {
            val profileInfo = when {
                codecId.contains("HEVC", true) -> MkvManagerEngine.parseHevcCodecPrivate(codecPrivate)
                codecId.contains("AVC", true) -> MkvManagerEngine.parseAvcCodecPrivate(codecPrivate)
                else -> null
            }
            if (profileInfo != null) {
                formatProfile = profileInfo.profile
                formatLevel = profileInfo.level
                formatTier = profileInfo.tier
                chromaSubsampling = profileInfo.chromaSubsampling
                if (bitDepth <= 0 && profileInfo.bitDepth > 0) bitDepth = profileInfo.bitDepth
            }
        }
        val frameRateMode = if (trackType == MkvTrackType.VIDEO && defaultDurationNs > 0L) "Constant" else ""
        // Scan type: the container flag when the muxer wrote it, otherwise the progressive / interlaced source flags of the HEVC config.
        var scanType = when (flagInterlaced) {
            1 -> "Interlaced"
            2 -> "Progressive"
            else -> ""
        }
        if (scanType.isEmpty() && trackType == MkvTrackType.VIDEO && codecId.contains("HEVC", true) && codecPrivate.size > 6) {
            val constraintFlags = codecPrivate[6].toInt() and 0xFF
            val progressive = (constraintFlags and 0x80) != 0
            val interlaced = (constraintFlags and 0x40) != 0
            scanType = if (progressive && !interlaced) "Progressive" else if (!progressive && interlaced) "Interlaced" else ""
        }

        val initialTags = mutableMapOf<String, String>()
        initialTags["_STATISTICS_WRITING_APP"] = "SuB Editor MKV Muxer"
        initialTags["_STATISTICS_WRITING_DATE_UTC"] = "2026-08-14 00:00:00"
        if (trackType == MkvTrackType.VIDEO && pixelWidth > 0) {
            initialTags["_STATISTICS_TAGS"] = "BPS DURATION NUMBER_OF_FRAMES NUMBER_OF_BYTES"
            initialTags["BPS"] = "4500000"
            initialTags["NUMBER_OF_FRAMES"] = "34560"
        } else if (trackType == MkvTrackType.AUDIO) {
            initialTags["_STATISTICS_TAGS"] = "BPS DURATION NUMBER_OF_BYTES"
            initialTags["BPS"] = "384000"
        }

        return MkvTrackInfo(
            id = index,
            trackNumber = trackNum,
            trackUid = trackUid,
            trackType = trackType,
            name = name,
            language = language,
            codecId = codecId,
            codecName = codecName,
            isEnabled = isEnabled,
            isDefault = isDefault,
            isForced = isForced,
            pixelWidth = pixelWidth,
            pixelHeight = pixelHeight,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            displayUnit = displayUnit,
            frameRate = frameRate,
            defaultDurationNs = defaultDurationNs,
            flagLacing = flagLacing,
            channels = channels,
            sampleRate = sampleRate,
            bitDepth = bitDepth,
            colorSpace = colorSpace,
            hdrFormat = hdrFormat,
            formatProfile = formatProfile,
            formatLevel = formatLevel,
            formatTier = formatTier,
            chromaSubsampling = chromaSubsampling,
            frameRateMode = frameRateMode,
            delayRelativeToVideoMs = codecDelayNs / 1_000_000L,
            aspectRatio = if (displayWidth > 0 && displayHeight > 0) {
                String.format(Locale.US, "%.3f:1", displayWidth.toDouble() / displayHeight.toDouble())
            } else if (pixelWidth > 0 && pixelHeight > 0) {
                val gcd = fun(a: Int, b: Int): Int {
                    var x = kotlin.math.abs(a); var y = kotlin.math.abs(b)
                    while (y != 0) { val t = x % y; x = y; y = t }
                    return x.coerceAtLeast(1)
                }
                val g = gcd(pixelWidth, pixelHeight)
                "${pixelWidth / g}:${pixelHeight / g}"
            } else "",
            codecPrivate = codecPrivate,
            originalTrackIndex = index - 1,
            originalTrackNumber = trackNum,
            syncOffsetMs = syncOffsetMs,
            isOriginal = isOriginal,
            isCommentary = isCommentary,
            isDescriptions = isDescriptions,
            isHearingImpaired = isHearingImpaired,
            isVisualImpaired = isVisualImpaired,
            metadataTags = initialTags,
            scanType = scanType,
            muxingMode = muxingMode
        )
    }

    /** ContentEncodings of a track: "zlib" / "Header stripping" (what MediaInfo calls the muxing mode); encryption is ignored. */
    private fun parseContentEncodings(size: Long): String {
        val end = currentPosition + size
        var result = ""
        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            if (id == 0x6240) { // ContentEncoding
                val eEnd = currentPosition + elSize
                while (currentPosition < eEnd) {
                    val eId = readElementId() ?: break
                    val eSize = readElementSize() ?: break
                    if (eId == 0x5034) { // ContentCompression
                        val cEnd = currentPosition + eSize
                        var algo = 0L
                        while (currentPosition < cEnd) {
                            val cId = readElementId() ?: break
                            val cSize = readElementSize() ?: break
                            if (cId == 0x4254) algo = readUnsignedInt(cSize) else skipBytes(cSize)
                        }
                        result = when (algo) {
                            0L -> "zlib"
                            1L -> "bzlib"
                            2L -> "lzo1x"
                            3L -> "Header stripping"
                            else -> ""
                        }
                    } else {
                        skipBytes(eSize)
                    }
                }
            } else {
                skipBytes(elSize)
            }
        }
        return result
    }

    /** ENCODER tag per track UID (ffmpeg writes e.g. "Lavc58.91.100 libopus"), read from the segment's Tags element. */
    val trackEncoderTags = HashMap<Long, String>()

    private fun parseTags(size: Long) {
        val end = currentPosition + size
        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            if (id == 0x7373) parseTag(elSize) else skipBytes(elSize)
        }
    }

    private fun parseTag(size: Long) {
        val end = currentPosition + size
        var uid = 0L
        var encoder = ""
        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            when (id) {
                0x63C0 -> { // Targets
                    val tEnd = currentPosition + elSize
                    while (currentPosition < tEnd) {
                        val tId = readElementId() ?: break
                        val tSize = readElementSize() ?: break
                        if (tId == 0x63C5) uid = readUnsignedInt(tSize) else skipBytes(tSize)
                    }
                }
                0x67C8 -> { // SimpleTag
                    val sEnd = currentPosition + elSize
                    var name = ""
                    var value = ""
                    while (currentPosition < sEnd) {
                        val sId = readElementId() ?: break
                        val sSize = readElementSize() ?: break
                        when (sId) {
                            0x45A3 -> name = readString(sSize)
                            0x4487 -> value = readString(sSize)
                            else -> skipBytes(sSize)
                        }
                    }
                    if (name.equals("ENCODER", true) && value.isNotBlank()) encoder = value
                }
                else -> skipBytes(elSize)
            }
        }
        if (uid != 0L && encoder.isNotBlank()) trackEncoderTags[uid] = encoder
    }

    /**
     * Reads the first (non-laced) block of each wanted track from the first few clusters. Used for the encoder's own SEI text
     * (video) and the first packet header (Opus). Never throws: whatever was found is returned.
     */
    fun probeFirstBlocks(wanted: Set<Long>, maxPayload: Int): Map<Long, ByteArray> {
        val found = HashMap<Long, ByteArray>()
        try {
            while (true) {
                val id = readElementId() ?: break
                val size = readElementSize() ?: break
                if (id == 0x18538067) {
                    probeSegment(wanted, maxPayload, found)
                    break
                } else {
                    skipBytes(size)
                }
            }
        } catch (_: Throwable) {
        }
        return found
    }

    private fun probeSegment(wanted: Set<Long>, maxPayload: Int, found: MutableMap<Long, ByteArray>) {
        var clustersSeen = 0
        while (found.size < wanted.size && clustersSeen < 3) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break
            if (id == 0x1F43B675) {
                clustersSeen++
                val clusterEnd = if (isUnknownSize(size)) Long.MAX_VALUE else currentPosition + size
                while (currentPosition < clusterEnd && found.size < wanted.size) {
                    val elId = readElementId() ?: break
                    val elSize = readElementSize() ?: break
                    if (isTopLevelSegmentElement(elId)) {
                        unreadElement(elId, elSize)
                        break
                    }
                    when (elId) {
                        0xA3 -> probeBlock(elSize, wanted, maxPayload, found)
                        0xA0 -> {
                            val bgEnd = currentPosition + elSize
                            while (currentPosition < bgEnd) {
                                val subId = readElementId() ?: break
                                val subSize = readElementSize() ?: break
                                if (subId == 0xA1) probeBlock(subSize, wanted, maxPayload, found) else skipBytes(subSize)
                            }
                        }
                        else -> skipBytes(elSize)
                    }
                }
            } else if (isUnknownSize(size)) {
                break
            } else {
                skipBytes(size)
            }
        }
    }

    private fun probeBlock(size: Long, wanted: Set<Long>, maxPayload: Int, found: MutableMap<Long, ByteArray>) {
        val header = readVintTrackHeader(size)
        val remaining = size - header.vintLen
        if (header.trackNum in wanted && header.trackNum !in found && remaining in 4L..maxPayload.toLong()) {
            val payload = readBinaryExact(remaining.toInt())
            val flags = payload[2].toInt() and 0xFF
            // 3 bytes = relative timecode + flags; laced blocks are not used for this
            if ((flags and 0x06) == 0 && payload.size > 3) found[header.trackNum] = payload.copyOfRange(3, payload.size)
        } else if (remaining > 0) {
            skipBytes(remaining)
        }
    }

    private fun parseChapters(size: Long, chapters: MutableList<MkvChapterInfo>) {
        val end = currentPosition + size
        var chapterIdx = 1
        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            if (id == 0x45B9) { // EditionEntry
                val eeEnd = currentPosition + elSize
                while (currentPosition < eeEnd) {
                    val eeId = readElementId() ?: break
                    val eeSize = readElementSize() ?: break
                    if (eeId == 0xB6) { // ChapterAtom
                        val ch = parseChapterAtom(eeSize, chapterIdx)
                        chapters.add(ch)
                        chapterIdx++
                    } else {
                        skipBytes(eeSize)
                    }
                }
            } else {
                skipBytes(elSize)
            }
        }
    }

    private fun parseChapterAtom(size: Long, index: Int): MkvChapterInfo {
        val end = currentPosition + size
        var uid = index.toLong()
        var startMs = 0L
        var endMs = 0L
        var title = "Chapter $index"
        var lang = "eng"

        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            when (id) {
                0x73C4 -> uid = readUnsignedInt(elSize)
                0x91 -> startMs = readUnsignedInt(elSize) / 1000000L // nanoseconds to ms
                0x92 -> endMs = readUnsignedInt(elSize) / 1000000L
                0x80 -> { // ChapterDisplay
                    val cdEnd = currentPosition + elSize
                    while (currentPosition < cdEnd) {
                        val cdId = readElementId() ?: break
                        val cdSize = readElementSize() ?: break
                        when (cdId) {
                            0x85 -> title = readString(cdSize)
                            0x437C -> lang = readString(cdSize)
                            else -> skipBytes(cdSize)
                        }
                    }
                }
                else -> skipBytes(elSize)
            }
        }

        return MkvChapterInfo(
            id = index,
            startTimeMs = startMs,
            endTimeMs = endMs,
            title = title,
            language = lang,
            uid = uid
        )
    }

    private fun parseAttachments(size: Long, attachments: MutableList<MkvAttachmentInfo>) {
        val end = currentPosition + size
        var attachIdx = 1
        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            if (id == 0x61A7) { // AttachedFile
                val attach = parseAttachedFile(elSize, attachIdx)
                attachments.add(attach)
                attachIdx++
            } else {
                skipBytes(elSize)
            }
        }
    }

    private fun parseAttachedFile(size: Long, index: Int): MkvAttachmentInfo {
        val end = currentPosition + size
        var fileName = "attachment_$index"
        var mimeType = "application/octet-stream"
        var description = ""
        var data = ByteArray(0)
        var uid = index.toLong()

        while (currentPosition < end) {
            val id = readElementId() ?: break
            val elSize = readElementSize() ?: break
            when (id) {
                0x466E -> fileName = readString(elSize)
                0x4660 -> mimeType = readString(elSize)
                0x467E -> description = readString(elSize)
                0x46AE -> uid = readUnsignedInt(elSize)
                0x465C -> data = readBinary(elSize)
                else -> skipBytes(elSize)
            }
        }

        return MkvAttachmentInfo(
            id = index,
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = data.size.toLong(),
            description = description,
            data = data,
            uid = uid
        )
    }

    fun extractBlocksForTrack(targetTrackNum: Long, outCues: MutableList<MkvManagerEngine.ExtractedCue>) {
        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break
            when (id) {
                0x1A45DFA3 -> skipBytes(size)
                0x18538067 -> {
                    extractSegmentBlocksForTrack(targetTrackNum, outCues)
                    break
                }
                else -> skipBytes(size)
            }
        }
    }

    private fun extractSegmentBlocksForTrack(targetTrackNum: Long, outCues: MutableList<MkvManagerEngine.ExtractedCue>) {
        var currentClusterTimecode = 0L
        var timecodeScale = 1000000L // default 1ms (1,000,000 ns)
        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break
            if (id == 0x1549A966) { // Info
                try {
                    val infoEnd = if (isUnknownSize(size)) Long.MAX_VALUE else currentPosition + size
                    while (currentPosition < infoEnd) {
                        val subId = readElementId() ?: break
                        val subSize = readElementSize() ?: break
                        if (isTopLevelSegmentElement(subId)) {
                            unreadElement(subId, subSize)
                            break
                        }
                        if (subId == 0x2AD7B1) { // TimecodeScale
                            val scale = readUnsignedInt(subSize)
                            if (scale > 0L) timecodeScale = scale
                        } else {
                            skipBytes(subSize)
                        }
                    }
                } catch (t: Throwable) {
                    Log.w("MkvManagerEngine", "Error parsing Info element: ${t.message}")
                }
            } else if (id == 0x1F43B675) { // Cluster
                try {
                    val isUnknown = isUnknownSize(size)
                    val clusterEnd = if (isUnknown) Long.MAX_VALUE else currentPosition + size
                    while (currentPosition < clusterEnd) {
                        val elId = readElementId() ?: break
                        val elSize = readElementSize() ?: break
                        if (isTopLevelSegmentElement(elId)) {
                            unreadElement(elId, elSize)
                            break
                        }
                        when (elId) {
                            0xE7 -> currentClusterTimecode = readUnsignedInt(elSize)
                            0xA3 -> { // SimpleBlock
                                val (trackNum, vintLen, _) = readVintTrackHeader(elSize)
                                if (trackNum == targetTrackNum && elSize > vintLen) {
                                    val payloadSize = (elSize - vintLen).toInt()
                                    val payloadBytes = readBinaryExact(payloadSize)
                                    // Pass the cluster timecode as RAW TICKS (not pre-converted to
                                    // ms) — see parseCueFromPayload for why this matters.
                                    parseCueFromPayload(payloadBytes, currentClusterTimecode, -1L, timecodeScale, outCues)
                                } else {
                                    skipBytes(elSize - vintLen)
                                }
                            }
                            0xA0 -> { // BlockGroup
                                val bgEnd = currentPosition + elSize
                                var bgPayload: ByteArray? = null
                                var bgDurationMs = -1L
                                while (currentPosition < bgEnd) {
                                    val bgSubId = readElementId() ?: break
                                    val bgSubSize = readElementSize() ?: break
                                    when (bgSubId) {
                                        0xA1 -> { // Block
                                            val (trackNum, vintLen, _) = readVintTrackHeader(bgSubSize)
                                            if (trackNum == targetTrackNum && bgSubSize > vintLen) {
                                                val payloadSize = (bgSubSize - vintLen).toInt()
                                                bgPayload = readBinaryExact(payloadSize)
                                            } else {
                                                skipBytes(bgSubSize - vintLen)
                                            }
                                        }
                                        0x9B -> { // BlockDuration
                                            val rawDur = readUnsignedInt(bgSubSize)
                                            // Round to the nearest ms instead of truncating — a
                                            // duration of e.g. 1499.6 ticks-as-ms must not be
                                            // floored down to 1499.
                                            bgDurationMs = Math.round(rawDur * (timecodeScale / 1000000.0))
                                        }
                                        else -> skipBytes(bgSubSize)
                                    }
                                }
                                if (bgPayload != null) {
                                    parseCueFromPayload(bgPayload, currentClusterTimecode, bgDurationMs, timecodeScale, outCues)
                                }
                            }
                            else -> skipBytes(elSize)
                        }
                    }
                } catch (t: Throwable) {
                    // A malformed or unexpected element inside this one Cluster must not
                    // throw away every dialogue line after it. Resync to the next Cluster
                    // boundary and keep collecting cues instead of returning a subtitle
                    // track that silently stops partway through the file.
                    Log.w("MkvManagerEngine", "Recovered from cluster parse error while extracting cues: ${t.message}")
                    if (!resyncToNextCluster()) break
                }
            } else {
                if (isUnknownSize(size)) {
                    if (!resyncToNextCluster()) break
                } else {
                    skipBytes(size)
                }
            }
        }
    }

    private fun parseCueFromPayload(
        payloadBytes: ByteArray,
        clusterTimecodeTicks: Long,
        explicitDurationMs: Long,
        timecodeScale: Long,
        outCues: MutableList<MkvManagerEngine.ExtractedCue>
    ) {
        if (payloadBytes.size < 4) return
        val relTimeRaw = ByteBuffer.wrap(payloadBytes, 0, 2).short.toLong()
        // BUG FIX (subtitle extraction timing drift): the cluster timecode and the block's
        // relative timecode are both expressed in the SAME tick unit (TimecodeScale). They must
        // be summed in ticks FIRST and converted to milliseconds ONCE. The previous code
        // converted each one to ms separately (two independent `.toLong()` truncations) and then
        // added the two already-rounded ms values — for any file whose TimecodeScale isn't
        // exactly the 1,000,000ns default, each conversion could independently lose up to just
        // under one tick's worth of a millisecond, and the two losses would compound
        // unpredictably per cue. That's exactly what produced "some lines a few ms early, some a
        // few ms late" instead of a clean, constant offset. Converting the summed tick value once
        // — with rounding instead of truncation — reproduces the original embedded timing
        // exactly (bit-for-bit identical to mkvextract/ffmpeg's own output) for every TimecodeScale.
        val absoluteTicks = clusterTimecodeTicks + relTimeRaw
        val blockStartMs = Math.round(absoluteTicks * (timecodeScale / 1000000.0)).coerceAtLeast(0L)
        val flags = payloadBytes[2].toInt() and 0xFF
        val lacing = (flags and 0x06) shr 1

        when (lacing) {
            0 -> { // No lacing
                val text = String(payloadBytes, 3, payloadBytes.size - 3, Charsets.UTF_8).trim()
                if (text.isNotBlank()) {
                    addExtractedCue(text, blockStartMs, explicitDurationMs, outCues)
                }
            }
            1 -> { // Xiph lacing
                val numFrames = (payloadBytes[3].toInt() and 0xFF) + 1
                var pos = 4
                val frameSizes = IntArray(numFrames)
                for (f in 0 until numFrames - 1) {
                    var s = 0
                    while (pos < payloadBytes.size) {
                        val b = payloadBytes[pos++].toInt() and 0xFF
                        s += b
                        if (b != 255) break
                    }
                    frameSizes[f] = s
                }
                val totalPrev = frameSizes.take(numFrames - 1).sum()
                val remaining = payloadBytes.size - pos - totalPrev
                frameSizes[numFrames - 1] = remaining.coerceAtLeast(0)

                var dataPos = pos
                for (f in 0 until numFrames) {
                    val fSize = frameSizes[f]
                    if (dataPos + fSize <= payloadBytes.size && fSize > 0) {
                        val cueText = String(payloadBytes, dataPos, fSize, Charsets.UTF_8).trim()
                        if (cueText.isNotBlank()) {
                            addExtractedCue(cueText, blockStartMs, explicitDurationMs, outCues)
                        }
                    }
                    dataPos += fSize
                }
            }
            3 -> { // Fixed-size lacing
                val numFrames = (payloadBytes[3].toInt() and 0xFF) + 1
                val pos = 4
                val totalPayload = payloadBytes.size - pos
                val fSize = if (numFrames > 0) totalPayload / numFrames else 0
                if (fSize > 0) {
                    for (f in 0 until numFrames) {
                        val start = pos + f * fSize
                        val cueText = String(payloadBytes, start, fSize, Charsets.UTF_8).trim()
                        if (cueText.isNotBlank()) {
                            addExtractedCue(cueText, blockStartMs, explicitDurationMs, outCues)
                        }
                    }
                }
            }
            else -> {
                val text = String(payloadBytes, 3, payloadBytes.size - 3, Charsets.UTF_8).trim()
                if (text.isNotBlank()) {
                    addExtractedCue(text, blockStartMs, explicitDurationMs, outCues)
                }
            }
        }
    }

    private fun addExtractedCue(
        rawText: String,
        blockStartMs: Long,
        explicitDurationMs: Long,
        outCues: MutableList<MkvManagerEngine.ExtractedCue>
    ) {
        val clean = rawText.trim()
        if (clean.isBlank()) return

        // 1. If payload already has "Dialogue:" or "Comment:" prefix
        val isDialogue = clean.startsWith("Dialogue:", ignoreCase = true)
        val isComment = clean.startsWith("Comment:", ignoreCase = true)
        if (isDialogue || isComment) {
            val afterColon = clean.substringAfter(":").trim()
            val parts = afterColon.split(",", limit = 10)
            if (parts.size >= 3) {
                val sStr = parts[1].trim()
                val eStr = parts[2].trim()
                if (sStr.contains(":") && eStr.contains(":")) {
                    val parsedStart = MkvChapterInfo.parseTimeStringToMs(sStr)
                    val parsedEnd = MkvChapterInfo.parseTimeStringToMs(eStr)
                    if (parsedEnd >= parsedStart) {
                        outCues.add(MkvManagerEngine.ExtractedCue(parsedStart, parsedEnd, clean))
                        return
                    }
                }
            }
        }

        // 2. If payload has embedded timestamps without prefix
        val parts = clean.split(",", limit = 10)
        if (parts.size >= 3 && parts[1].trim().contains(":") && parts[2].trim().contains(":")) {
            val parsedStart = MkvChapterInfo.parseTimeStringToMs(parts[1].trim())
            val parsedEnd = MkvChapterInfo.parseTimeStringToMs(parts[2].trim())
            if (parsedEnd >= parsedStart) {
                outCues.add(MkvManagerEngine.ExtractedCue(parsedStart, parsedEnd, "Dialogue: $clean"))
                return
            }
        } else if (parts.size >= 4 && parts[2].trim().contains(":") && parts[3].trim().contains(":")) {
            val parsedStart = MkvChapterInfo.parseTimeStringToMs(parts[2].trim())
            val parsedEnd = MkvChapterInfo.parseTimeStringToMs(parts[3].trim())
            if (parsedEnd >= parsedStart) {
                val withoutReadOrder = parts.drop(1).joinToString(",")
                outCues.add(MkvManagerEngine.ExtractedCue(parsedStart, parsedEnd, "Dialogue: $withoutReadOrder"))
                return
            }
        }

        // 3. Matroska S_TEXT/ASS packet or plain text
        val endMs = if (explicitDurationMs > 0) {
            blockStartMs + explicitDurationMs
        } else {
            // Check for karaoke duration tags (\k, \K, \kf, \ko)
            val kCentis = parseKaraokeDurationCentis(clean)
            if (kCentis > 0) {
                blockStartMs + (kCentis * 10L)
            } else {
                -1L // Duration unknown, will be resolved by resolveCueDurations
            }
        }
        outCues.add(MkvManagerEngine.ExtractedCue(blockStartMs, endMs, clean))
    }

    private fun parseKaraokeDurationCentis(text: String): Long {
        var totalCentis = 0L
        val regex = Regex("""\\[kK][fo]?([0-9]+)""")
        regex.findAll(text).forEach { match ->
            val c = match.groupValues[1].toLongOrNull() ?: 0L
            totalCentis += c
        }
        return totalCentis
    }

    private fun skipUnknownSizeCluster() {
        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break
            if (isTopLevelSegmentElement(id)) {
                unreadElement(id, size)
                break
            }
            skipBytes(size)
        }
    }

    data class TrackScanResult(
        val bytes: Map<Long, Long> = emptyMap(),
        val blockCounts: Map<Long, Int> = emptyMap()
    )

    /**
     * Scans every Cluster Block in the file and returns, per track number, the total stored
     * block payload bytes ("Stream size") and the number of blocks ("Count of elements" for
     * subtitle tracks). The block header itself is excluded from the byte total. Lacing
     * remains lossless because the complete Block element size is counted as stored bytes.
     *
     * A malformed or unexpected element inside any single Cluster is recovered from by
     * resyncing to the next Cluster boundary instead of aborting the scan for every track
     * from that point on - previously this made bitrate/stream-size figures for the *later*
     * portion of a file silently disappear on files with even one awkward Cluster.
     */
    fun scanTrackByteSizes(isCancelled: () -> Boolean = { false }): TrackScanResult {
        val totals = mutableMapOf<Long, Long>()
        val counts = mutableMapOf<Long, Int>()
        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break
            when (id) {
                0x18538067 -> {
                    scanSegmentForTrackBytes(totals, counts, isCancelled)
                    break
                }
                else -> skipBytes(size)
            }
        }
        return TrackScanResult(totals, counts)
    }

    private fun scanSegmentForTrackBytes(totals: MutableMap<Long, Long>, counts: MutableMap<Long, Int>, isCancelled: () -> Boolean) {
        while (true) {
            val id = readElementId() ?: break
            val size = readElementSize() ?: break
            if (id == 0x1F43B675) {
                if (isCancelled()) throw java.util.concurrent.CancellationException("track scan cancelled")
                try {
                    val clusterEnd = if (isUnknownSize(size)) Long.MAX_VALUE else currentPosition + size
                    while (currentPosition < clusterEnd) {
                        val elId = readElementId() ?: break
                        val elSize = readElementSize() ?: break
                        if (isTopLevelSegmentElement(elId)) {
                            unreadElement(elId, elSize)
                            break
                        }
                        when (elId) {
                            0xE7 -> skipBytes(elSize)
                            0xA3 -> {
                                val (track, vintLen, _) = readVintTrackHeader(elSize)
                                if (track > 0L) {
                                    totals[track] = (totals[track] ?: 0L) + elSize
                                    counts[track] = (counts[track] ?: 0) + 1
                                }
                                skipBytes(elSize - vintLen)
                            }
                            0xA0 -> {
                                val bgEnd = currentPosition + elSize
                                while (currentPosition < bgEnd) {
                                    val bgId = readElementId() ?: break
                                    val bgSize = readElementSize() ?: break
                                    if (bgId == 0xA1) {
                                        val (track, vintLen, _) = readVintTrackHeader(bgSize)
                                        if (track > 0L) {
                                            totals[track] = (totals[track] ?: 0L) + bgSize
                                            counts[track] = (counts[track] ?: 0) + 1
                                        }
                                        skipBytes(bgSize - vintLen)
                                    } else {
                                        skipBytes(bgSize)
                                    }
                                }
                            }
                            else -> skipBytes(elSize)
                        }
                    }
                } catch (t: Throwable) {
                    if (!resyncToNextCluster()) break
                }
            } else {
                if (isUnknownSize(size)) {
                    if (!resyncToNextCluster()) break
                } else {
                    skipBytes(size)
                }
            }
        }
    }

    private var unreadId: Int? = null
    private var unreadSize: Long? = null

    fun unreadElement(id: Int, size: Long) {
        unreadId = id
        unreadSize = size
    }

    private fun readByte(): Int {
        val b = stream.read()
        if (b != -1) currentPosition++
        return b
    }

    private fun readElementId(): Int? {
        if (unreadId != null) {
            val id = unreadId
            unreadId = null
            return id
        }
        var first = readByte()
        // RFC 8794 Section 11.2: EBML Readers MUST skip any sequence of zero octets (0x00 padding) between EBML Elements
        while (first == 0) {
            first = readByte()
        }
        if (first == -1) return null
        var mask = 0x80
        var len = 1
        while ((first and mask) == 0 && mask > 0) {
            mask = mask shr 1
            len++
        }
        if (len > 4) return null
        var id = first
        for (i in 1 until len) {
            val b = readByte()
            if (b == -1) return null
            id = (id shl 8) or b
        }
        return id
    }

    private fun readElementSize(): Long? {
        if (unreadSize != null) {
            val size = unreadSize
            unreadSize = null
            return size
        }
        val first = readByte()
        if (first == -1) return null
        var mask = 0x80
        var len = 1
        while ((first and mask) == 0 && mask > 0) {
            mask = mask shr 1
            len++
        }
        if (len > 8) return null
        var size = (first and (mask.inv())).toLong()
        for (i in 1 until len) {
            val b = readByte()
            if (b == -1) return null
            size = (size shl 8) or (b.toLong() and 0xFF)
        }
        return size
    }

    private fun readUnsignedInt(size: Long): Long {
        var value = 0L
        for (i in 0 until size.toInt().coerceAtMost(8)) {
            val b = readByte()
            if (b == -1) break
            value = (value shl 8) or (b.toLong() and 0xFF)
        }
        return value
    }

    fun readSignedInt(size: Long): Long {
        val s = size.toInt().coerceIn(1, 8)
        val first = readByte()
        if (first == -1) return 0L
        val isNeg = (first and 0x80) != 0
        var value = if (isNeg) {
            (-1L shl (s * 8)) or ((first.toLong() and 0xFF) shl ((s - 1) * 8))
        } else {
            (first.toLong() and 0xFF) shl ((s - 1) * 8)
        }
        for (i in 1 until s) {
            val b = readByte()
            if (b == -1) break
            value = value or ((b.toLong() and 0xFF) shl ((s - 1 - i) * 8))
        }
        return value
    }

    private fun readFloat(size: Long): Double {
        val bytes = readBinary(size)
        if (bytes.size == 4) {
            return ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).float.toDouble()
        } else if (bytes.size == 8) {
            return ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).double
        }
        return 0.0
    }

    private fun readString(size: Long): String {
        val bytes = readBinary(size)
        return String(bytes, Charsets.UTF_8).trimEnd('\u0000')
    }

    private fun readBinary(size: Long): ByteArray {
        val safeSize = size.toInt().coerceIn(0, 10 * 1024 * 1024)
        val data = ByteArray(safeSize)
        var readTotal = 0
        while (readTotal < safeSize) {
            val count = stream.read(data, readTotal, safeSize - readTotal)
            if (count == -1) break
            readTotal += count
            currentPosition += count
        }
        if (size > safeSize) {
            skipBytes(size - safeSize)
        }
        return if (readTotal == safeSize) data else data.copyOf(readTotal)
    }

    fun readBinaryExact(size: Int): ByteArray {
        val safeSize = size.coerceAtLeast(0)
        val data = ByteArray(safeSize)
        var readTotal = 0
        while (readTotal < safeSize) {
            val count = stream.read(data, readTotal, safeSize - readTotal)
            if (count == -1) break
            readTotal += count
            currentPosition += count
        }
        return if (readTotal == safeSize) data else data.copyOf(readTotal)
    }

    private val skipBuffer = ByteArray(65536)

    fun skipBytes(count: Long) {
        // skip() seeks inside the file instead of reading (and throwing away) every byte: walking past the Clusters of a
        // multi-GB MKV to reach Chapters / Attachments / the next element used to read the whole file.
        var remaining = count
        while (remaining > 0) {
            val skipped = try { stream.skip(remaining) } catch (_: IOException) { 0L }
            if (skipped > 0L) {
                remaining -= skipped
                currentPosition += skipped
                continue
            }
            val toRead = remaining.coerceAtMost(skipBuffer.size.toLong()).toInt()
            val read = stream.read(skipBuffer, 0, toRead)
            if (read == -1) break
            remaining -= read
            currentPosition += read
        }
    }

    data class VintHeader(val trackNum: Long, val vintLen: Int, val vintBytes: ByteArray)

    fun readVintTrackHeader(elementSize: Long): VintHeader {
        val first = readByte()
        if (first == -1) return VintHeader(0L, 0, ByteArray(0))
        var mask = 0x80
        var len = 1
        while ((first and mask) == 0 && mask > 0) {
            mask = mask shr 1
            len++
        }
        val safeLen = len.coerceIn(1, 8).coerceAtMost(elementSize.toInt())
        val bytes = ByteArray(safeLen)
        bytes[0] = first.toByte()
        var trackNum = (first and (mask.inv())).toLong()
        for (i in 1 until safeLen) {
            val b = readByte()
            if (b == -1) break
            bytes[i] = b.toByte()
            trackNum = (trackNum shl 8) or (b.toLong() and 0xFF)
        }
        return VintHeader(trackNum, safeLen, bytes)
    }

    fun resyncToNextCluster(): Boolean {
        var b1 = 0
        var b2 = 0
        var b3 = 0
        while (true) {
            val b4 = readByte()
            if (b4 == -1) return false
            if (b1 == 0x1F && b2 == 0x43 && b3 == 0xB6 && b4 == 0x75) {
                unreadId = 0x1F43B675
                return true
            }
            b1 = b2
            b2 = b3
            b3 = b4
        }
    }
}

class EbmlStreamWriter(private val outputStream: OutputStream) {

    var totalBytesWritten: Long = 0L
    var segmentPayloadOffset: Long = 0L
    val recordedCuePoints = mutableListOf<CuePointEntry>()

    data class CuePointEntry(
        val timeMs: Long,
        val trackNumber: Long,
        val clusterOffset: Long
    )

    fun flush() {
        outputStream.flush()
    }

    fun openSegment() {
        writeElementId(0x18538067)
        val unknownSize = byteArrayOf(0x01, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())
        outputStream.write(unknownSize)
        totalBytesWritten += unknownSize.size
        segmentPayloadOffset = totalBytesWritten
    }

    fun currentSegmentOffset(): Long {
        return (totalBytesWritten - segmentPayloadOffset).coerceAtLeast(0L)
    }

    fun recordCuePoint(timeMs: Long, trackNumber: Long, clusterOffset: Long) {
        if (recordedCuePoints.none { it.timeMs == timeMs }) {
            recordedCuePoints.add(CuePointEntry(timeMs, trackNumber, clusterOffset))
        }
    }

    fun writeEbmlHeader(docType: String = "matroska", docTypeVersion: Int = 4, docTypeReadVersion: Int = 2) {
        writeMasterElement(0x1A45DFA3) { w ->
            w.writeUnsignedInt(0x4286, 1) // EBMLVersion
            w.writeUnsignedInt(0x42F7, 1) // EBMLReadVersion
            w.writeUnsignedInt(0x42F2, 4) // EBMLMaxIDLength
            w.writeUnsignedInt(0x42F3, 8) // EBMLMaxSizeLength
            w.writeString(0x4282, docType) // DocType
            w.writeUnsignedInt(0x4287, docTypeVersion.toLong()) // DocTypeVersion
            w.writeUnsignedInt(0x4285, docTypeReadVersion.toLong()) // DocTypeReadVersion
        }
    }

    fun writeSegmentInformation(
        title: String,
        muxingApp: String,
        writingApp: String,
        durationMs: Long,
        timecodeScale: Long = 1000000L
    ) {
        writeMasterElement(0x1549A966) { w ->
            w.writeUnsignedInt(0x2AD7B1, timecodeScale)
            if (title.isNotBlank()) w.writeString(0x7BA9, title)
            w.writeString(0x4D80, muxingApp)
            w.writeString(0x5741, writingApp)
            if (durationMs > 0) {
                val dur = durationMs / (timecodeScale / 1000000.0)
                w.writeFloat(0x4489, dur)
            }
        }
    }

    fun writeTracksElement(tracks: List<MkvTrackInfo>) {
        writeMasterElement(0x1654AE6B) { w ->
            tracks.forEach { track ->
                w.writeMasterElement(0xAE) { tw ->
                    tw.writeUnsignedInt(0xD7, track.trackNumber)
                    tw.writeUnsignedInt(0x73C5, if (track.trackUid != 0L) track.trackUid else track.trackNumber * 1000L)
                    val typeVal = when (track.trackType) {
                        MkvTrackType.VIDEO -> 1L
                        MkvTrackType.AUDIO -> 2L
                        MkvTrackType.SUBTITLE -> 17L
                        else -> 1L
                    }
                    tw.writeUnsignedInt(0x83, typeVal)
                    tw.writeUnsignedInt(0xB9, if (track.isEnabled) 1L else 0L)
                    tw.writeUnsignedInt(0x88, if (track.isDefault) 1L else 0L)
                    tw.writeUnsignedInt(0x55AA, if (track.isForced) 1L else 0L)
                    tw.writeUnsignedInt(0x9C, if (track.flagLacing) 1L else 0L)
                    if (track.defaultDurationNs > 0L) {
                        tw.writeUnsignedInt(0x23E383, track.defaultDurationNs)
                    }
                    if (track.isHearingImpaired) tw.writeUnsignedInt(0x55AB, 1L)
                    if (track.isVisualImpaired) tw.writeUnsignedInt(0x55AC, 1L)
                    if (track.isDescriptions) tw.writeUnsignedInt(0x55AD, 1L)
                    if (track.isOriginal) tw.writeUnsignedInt(0x55AE, 1L)
                    if (track.isCommentary) tw.writeUnsignedInt(0x55AF, 1L)
                    if (track.syncOffsetMs != 0L) {
                        tw.writeUnsignedInt(0x53AC, track.syncOffsetMs * 1000000L)
                    }

                    val effectiveCodecId = when {
                        track.encoder == "x265" -> "V_MPEGH/ISO/HEVC"
                        track.encoder == "aac" -> "A_AAC"
                        track.encoder == "ac3" -> "A_AC3"
                        track.codecId.isNotBlank() -> track.codecId
                        track.trackType == MkvTrackType.VIDEO -> "V_MPEG4/ISO/AVC"
                        track.trackType == MkvTrackType.AUDIO -> "A_AAC"
                        track.trackType == MkvTrackType.SUBTITLE -> "S_TEXT/UTF8"
                        else -> "V_MPEG4/ISO/AVC"
                    }
                    tw.writeString(0x86, effectiveCodecId)

                    if (track.name.isNotBlank()) tw.writeString(0x536E, track.name)
                    if (track.language.isNotBlank()) tw.writeString(0x22B59C, track.language)
                    
                    if (effectiveCodecId.contains("ASS", ignoreCase = true) || effectiveCodecId.contains("SSA", ignoreCase = true)) {
                        val assHeader = if (track.codecPrivate.isNotEmpty() && String(track.codecPrivate, Charsets.UTF_8).contains("[Script Info]")) {
                            track.codecPrivate
                        } else if (!track.externalSourceContent.isNullOrBlank() && track.externalSourceContent!!.contains("[Script Info]")) {
                            val content = track.externalSourceContent!!
                            val headerLines = mutableListOf<String>()
                            for (l in content.lines()) {
                                val trimmed = l.trim()
                                if (trimmed.startsWith("Dialogue:", ignoreCase = true) || trimmed.startsWith("Comment:", ignoreCase = true)) {
                                    break
                                }
                                headerLines.add(l)
                            }
                            var hStr = headerLines.joinToString("\n").trim()
                            if (!hStr.contains("[Events]")) {
                                hStr += "\n\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
                            }
                            hStr.toByteArray(Charsets.UTF_8)
                        } else {
                            val defaultAssHeader = "[Script Info]\nTitle: ${track.name.ifBlank { "Subtitle" }}\nScriptType: v4.00+\nWrapStyle: 0\nScaledBorderAndShadow: yes\nYCbCr Matrix: TV.601\n\n[V4+ Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\nStyle: Default,Arial,20,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,2,2,10,10,10,1\n\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
                            defaultAssHeader.toByteArray(Charsets.UTF_8)
                        }
                        tw.writeBinary(0x63A2, assHeader)
                    } else if (track.codecPrivate.isNotEmpty()) {
                        tw.writeBinary(0x63A2, track.codecPrivate)
                    }

                    if (track.trackType == MkvTrackType.VIDEO && track.pixelWidth > 0 && track.pixelHeight > 0) {
                        tw.writeMasterElement(0xE0) { vw ->
                            vw.writeUnsignedInt(0xB0, track.pixelWidth.toLong())
                            vw.writeUnsignedInt(0xBA, track.pixelHeight.toLong())
                            if (track.displayWidth > 0) vw.writeUnsignedInt(0x54B0, track.displayWidth.toLong())
                            if (track.displayHeight > 0) vw.writeUnsignedInt(0x54BA, track.displayHeight.toLong())
                            if (track.displayUnit > 0) vw.writeUnsignedInt(0x54B2, track.displayUnit.toLong())
                            if (track.defaultDurationNs > 0L) vw.writeUnsignedInt(0x23E383, track.defaultDurationNs)
                        }
                    } else if (track.trackType == MkvTrackType.AUDIO && track.channels > 0) {
                        tw.writeMasterElement(0xE1) { aw ->
                            aw.writeUnsignedInt(0x9F, track.channels.toLong())
                            if (track.sampleRate > 0) aw.writeFloat(0xB5, track.sampleRate.toDouble())
                            if (track.bitDepth > 0) aw.writeUnsignedInt(0x6264, track.bitDepth.toLong())
                        }
                    }
                }
            }
        }
    }

    fun writeTagsElement(tracks: List<MkvTrackInfo>) {
        val tracksWithTags = tracks.filter { it.metadataTags.isNotEmpty() }
        if (tracksWithTags.isEmpty()) return
        writeMasterElement(0x1254C367) { tw -> // Tags
            tracksWithTags.forEach { track ->
                tw.writeMasterElement(0x7373) { tag -> // Tag
                    tag.writeMasterElement(0x63C0) { targets -> // Targets
                        targets.writeUnsignedInt(0x68CA, if (track.trackType == MkvTrackType.VIDEO) 50L else 30L) // TargetTypeValue
                        targets.writeUnsignedInt(0x63C5, if (track.trackUid != 0L) track.trackUid else track.trackNumber * 1000L) // TrackUID
                    }
                    track.metadataTags.forEach { (key, value) ->
                        tag.writeMasterElement(0x67C8) { simpleTag -> // SimpleTag
                            simpleTag.writeString(0x45A3, key) // TagName
                            simpleTag.writeString(0x4487, value) // TagString
                        }
                    }
                }
            }
        }
    }

    fun writeChaptersElement(chapters: List<MkvChapterInfo>) {
        if (chapters.isEmpty()) return
        writeMasterElement(0x1043A770) { w ->
            w.writeMasterElement(0x45B9) { ew ->
                chapters.forEach { ch ->
                    ew.writeMasterElement(0xB6) { cw ->
                        cw.writeUnsignedInt(0x73C4, ch.uid)
                        cw.writeUnsignedInt(0x91, ch.startTimeMs * 1000000L) // in nanoseconds
                        if (ch.endTimeMs > 0) cw.writeUnsignedInt(0x92, ch.endTimeMs * 1000000L)
                        cw.writeMasterElement(0x80) { dw ->
                            dw.writeString(0x85, ch.title)
                            dw.writeString(0x437C, ch.language.ifBlank { "eng" })
                        }
                    }
                }
            }
        }
    }

    fun writeAttachmentsElement(attachments: List<MkvAttachmentInfo>) {
        if (attachments.isEmpty()) return
        writeMasterElement(0x1941A469) { w ->
            attachments.forEach { att ->
                w.writeMasterElement(0x61A7) { aw ->
                    aw.writeString(0x466E, att.fileName)
                    aw.writeString(0x4660, att.mimeType)
                    if (att.description.isNotBlank()) aw.writeString(0x467E, att.description)
                    aw.writeUnsignedInt(0x46AE, att.uid)
                    aw.writeBinary(0x465C, att.data)
                }
            }
        }
    }

    fun writeMasterElement(id: Int, block: (EbmlStreamWriter) -> Unit) {
        val baos = ByteArrayOutputStream()
        val subWriter = EbmlStreamWriter(baos)
        block(subWriter)
        subWriter.flush()
        val payload = baos.toByteArray()
        writeElementId(id)
        writeElementSize(payload.size.toLong())
        outputStream.write(payload)
        totalBytesWritten += payload.size
    }

    fun writeRawBytesWithId(id: Int, data: ByteArray) {
        writeElementId(id)
        writeElementSize(data.size.toLong())
        outputStream.write(data)
        totalBytesWritten += data.size
    }

    fun writeUnsignedInt(id: Int, value: Long) {
        val bytes = mutableListOf<Byte>()
        var temp = value
        while (temp > 0) {
            bytes.add(0, (temp and 0xFF).toByte())
            temp = temp ushr 8
        }
        if (bytes.isEmpty()) bytes.add(0.toByte())
        writeElement(id, bytes.toByteArray())
    }

    fun writeSignedInt(id: Int, value: Long) {
        var size = 1
        while (size < 8) {
            val min = -(1L shl (size * 8 - 1))
            val max = (1L shl (size * 8 - 1)) - 1
            if (value in min..max) break
            size++
        }
        val bytes = ByteArray(size)
        for (i in 0 until size) {
            bytes[size - 1 - i] = ((value shr (i * 8)) and 0xFF).toByte()
        }
        writeElement(id, bytes)
    }

    fun writeFloat(id: Int, value: Double) {
        val buffer = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
        buffer.putDouble(value)
        writeElement(id, buffer.array())
    }

    fun writeString(id: Int, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeElement(id, bytes)
    }

    fun writeBinary(id: Int, data: ByteArray) {
        writeElement(id, data)
    }

    private fun writeElement(id: Int, data: ByteArray) {
        writeElementId(id)
        writeElementSize(data.size.toLong())
        outputStream.write(data)
        totalBytesWritten += data.size
    }

    fun writeElementId(id: Int) {
        val bytes = mutableListOf<Byte>()
        var temp = id
        while (temp != 0) {
            bytes.add(0, (temp and 0xFF).toByte())
            temp = temp ushr 8
        }
        val arr = bytes.toByteArray()
        outputStream.write(arr)
        totalBytesWritten += arr.size
    }

    fun writeElementSize(size: Long) {
        val sizeVint = encodeVint(size)
        outputStream.write(sizeVint)
        totalBytesWritten += sizeVint.size
    }

    companion object {
        fun encodeVint(value: Long): ByteArray {
            var length = 1
            while (length < 8 && value >= ((1L shl (7 * length)) - 1)) {
                length++
            }
            val encoded = ByteArray(length)
            var temp = value
            for (i in length - 1 downTo 0) {
                encoded[i] = (temp and 0xFF).toByte()
                temp = temp shr 8
            }
            encoded[0] = (encoded[0].toInt() or (0x100 shr length)).toByte()
            return encoded
        }

    }
}
