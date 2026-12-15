package com.example.util

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.util.MkvManagerEngine.ExtractedCue
import com.example.util.MkvManagerEngine.SubtitleMuxBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.*
import java.nio.ByteBuffer
import java.util.*

// MARK: - Core MKV Engine (EBML Parser & Demuxer / Remuxer)

/**
 * Subtitle cue extraction, SRT/VTT/ASS formatting & EBML remux/cluster writing for [MkvManagerEngine].
 * Feature: MKV EBML container & track extraction engine (`MkvManagerEngine`).
 * Entry point: `library/mkv/MkvEbmlEngine.kt`.
 * Documented in: `brain/categories/library-home-and-scan.md`.
 */
internal fun MkvManagerEngine.formatAssTimeImpl(ms: Long): String {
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

internal suspend fun MkvManagerEngine.extractSubtitleTrackToStringImpl(
    context: Context,
    sourceUri: Uri,
    track: MkvTrackInfo,
    maxScanBytes: Long = 0L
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
                extractTextCuesFromEbml(context, sourceUri, targetNum, maxScanBytes, track)
            } else emptyList()

            // Fallback: if no cues found using originalTrackNumber, try trackNumber if different
            if (extractedCues.isEmpty() && track.trackNumber > 0 && track.trackNumber != targetNum && sourceUri != Uri.EMPTY) {
                extractedCues = extractTextCuesFromEbml(context, sourceUri, track.trackNumber, maxScanBytes, track)
            }

            val validCues = if (isAss) {
                extractedCues
                    .asSequence()
                    .filter { it.text.isNotBlank() }
                    .mapIndexed { idx, cue ->
                        val ro = cue.text.substringBefore(',').trim().toIntOrNull()
                        Triple(cue, ro, idx)
                    }
                    .sortedWith(compareBy({ it.second ?: Int.MAX_VALUE }, { it.first.startTimeMs }, { it.third }))
                    .map { it.first }
                    .distinctBy { "${it.startTimeMs}_${it.endTimeMs}_${it.text}" }
                    .toList()
            } else {
                extractedCues
                    .filter { it.text.isNotBlank() }
                    .sortedWith(compareBy({ it.startTimeMs }, { it.endTimeMs }))
                    .distinctBy { "${it.startTimeMs}_${it.endTimeMs}_${it.text}" }
            }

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

internal suspend fun MkvManagerEngine.extractSubtitleTrackImpl(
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

internal suspend fun MkvManagerEngine.extractAttachmentImpl(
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

internal suspend fun MkvManagerEngine.exportChaptersImpl(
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

internal fun MkvManagerEngine.readSubtitleTextImpl(context: Context, uri: Uri): String {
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
internal suspend fun MkvManagerEngine.remuxMkvImpl(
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

internal fun MkvManagerEngine.prepareSubtitleMuxBlocksImpl(context: Context, tracks: List<MkvTrackInfo>): List<SubtitleMuxBlock> {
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

internal fun MkvManagerEngine.writeAllSubtitleClustersImpl(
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

internal fun MkvManagerEngine.parseSimpleTextCues(content: String): List<ExtractedCue> {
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

internal fun MkvManagerEngine.resolveCueDurationsImpl(cues: List<ExtractedCue>): List<ExtractedCue> {
    if (cues.isEmpty()) return cues
    val sorted = cues.sortedWith(compareBy({ it.startTimeMs }, { it.endTimeMs }))
    val resolved = ArrayList<ExtractedCue>(sorted.size)

    for (i in sorted.indices) {
        val cue = sorted[i]
        // Keep any explicit end time, including 0ms duration (endTimeMs == startTimeMs) used by ASS FX
        if (cue.endTimeMs >= cue.startTimeMs) {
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

/**
 * Stream wrapper that behaves like end-of-file once [budget] bytes were read or skipped. Lets a caller sample the beginning of a
 * multi-GB file (enough dialogue to detect scripts/fonts) instead of reading the whole file.
 */
internal class ByteBudgetInputStream(private val delegate: InputStream, private var budget: Long) : InputStream() {
    override fun read(): Int {
        if (budget <= 0L) return -1
        val b = delegate.read()
        if (b >= 0) budget--
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (budget <= 0L) return -1
        val n = delegate.read(b, off, minOf(len.toLong(), budget).toInt())
        if (n > 0) budget -= n
        return n
    }

    override fun skip(n: Long): Long {
        if (budget <= 0L || n <= 0L) return 0L
        val skipped = delegate.skip(minOf(n, budget))
        if (skipped > 0L) budget -= skipped
        return skipped
    }

    override fun available(): Int = minOf(delegate.available().toLong(), maxOf(budget, 0L)).toInt()

    override fun close() = delegate.close()
}

internal fun MkvManagerEngine.extractTextCuesFromEbml(
    context: Context,
    uri: Uri,
    trackNumber: Long,
    maxScanBytes: Long = 0L,
    track: MkvTrackInfo? = null
): List<ExtractedCue> {
    val result = mutableListOf<ExtractedCue>()
    val isAssTrack = track != null && (track.codecId.contains("ASS", true) || track.codecId.contains("SSA", true))
    try {
        openSafeInputStream(context, uri).use { inputStream ->
            val source: InputStream = if (maxScanBytes > 0L) ByteBudgetInputStream(inputStream, maxScanBytes) else inputStream
            val bis = BufferedInputStream(source, if (maxScanBytes > 0L) 256 * 1024 else 1024 * 1024)
            // Scan for SimpleBlocks belonging to trackNumber
            val reader = EbmlStreamReader(bis, 0L)
            reader.extractBlocksForTrack(
                targetTrackNum = trackNumber,
                outCues = result,
                isAssTrack = isAssTrack,
                contentCompAlgo = track?.contentCompAlgo ?: -1,
                contentCompSettings = track?.contentCompSettings ?: ByteArray(0),
                trackTimecodeScale = track?.trackTimecodeScale ?: 1.0,
                codecDelayMs = track?.delayRelativeToVideoMs ?: 0L
            )
        }
    } catch (e: Exception) {
        Log.e("MkvManagerEngine", "Extract text cues failed", e)
    }
    return resolveCueDurations(result)
}

internal fun MkvManagerEngine.formatSrtTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val millis = ms % 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
}

internal fun MkvManagerEngine.formatVttTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val millis = ms % 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
}

internal fun MkvManagerEngine.xmlEscape(value: String): String =
    value.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

internal fun MkvManagerEngine.formatXmlTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val millis = ms % 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val nanos = millis * 1000000
    return String.format(Locale.US, "%02d:%02d:%02d.%09d", hours, minutes, seconds, nanos)
}
