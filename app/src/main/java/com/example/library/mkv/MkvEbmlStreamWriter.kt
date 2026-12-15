package com.example.util

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.*

// MARK: - Core MKV Engine (EBML Parser & Demuxer / Remuxer)

/**
 * Streaming EBML Matroska writer (Segment, SeekHead, Tracks, Cues, Clusters, Attachments & Chapters).
 * Feature: MKV EBML container & track extraction engine (`MkvManagerEngine`).
 * Entry point: `library/mkv/MkvEbmlStreamWriter.kt`.
 * Documented in: `brain/categories/library-home-and-scan.md`.
 */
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
