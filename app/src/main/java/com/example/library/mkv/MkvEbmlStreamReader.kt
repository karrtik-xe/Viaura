package com.example.util

import android.util.Log
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.*

// MARK: - Core MKV Engine (EBML Parser & Demuxer / Remuxer)

/**
 * Streaming EBML Matroska reader core (header, segment, cluster streaming, chapters, attachments & byte primitives).
 * Feature: MKV EBML container & track extraction engine (`MkvManagerEngine`).
 * Entry point: `library/mkv/MkvEbmlStreamReader.kt`.
 * Documented in: `brain/categories/library-home-and-scan.md`.
 */
class EbmlStreamReader(internal val stream: InputStream, internal val totalLength: Long) {

    internal var currentPosition: Long = 0L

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

    internal fun parseEbmlHeaderInfo(size: Long, metadata: MkvContainerMetadata) {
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

    internal fun parseSegmentChildren(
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
                    // Clusters are media payload. If size is unknown on a large MKV and tracks are
                    // already parsed, do not scan gigabytes byte-by-byte looking for trailing blocks.
                    if (isUnknownSize(size)) {
                        if (tracks.isNotEmpty()) break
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

    internal fun streamSegmentClusters(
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

    internal fun isTopLevelSegmentElement(id: Int): Boolean {
        return id == 0x1F43B675 || // Cluster
                id == 0x1C53BB6B || // Cues
                id == 0x1254C367 || // Tags
                id == 0x1043A770 || // Chapters
                id == 0x1941A469 || // Attachments
                id == 0x114D9B74 || // SeekHead
                id == 0x1549A966 || // Info
                id == 0x1654AE6B    // Tracks
    }

    internal fun isUnknownSize(size: Long): Boolean {
        return size == 0x7FL || size == 0x3FFFL || size == 0x1FFFFFL || size == 0x0FFFFFFFL ||
               size == 0x07FFFFFFFFL || size == 0x03FFFFFFFFFFL || size == 0x01FFFFFFFFFFFFL || size == 0x00FFFFFFFFFFFFFFL || size < 0
    }

    /**
     * Matroska's DateUTC element stores nanoseconds relative to 2001-01-01T00:00:00 UTC.
     * Renders the same "yyyy-MM-dd HH:mm:ss 'UTC'" shape MediaInfo uses for "Encoded date".
     */
    internal fun formatMkvDateUtc(nanosSince2001: Long): String {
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

    internal fun parseInfo(size: Long, metadata: MkvContainerMetadata) {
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

    internal fun parseTracks(size: Long, tracks: MutableList<MkvTrackInfo>) {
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


    /** ENCODER tag per track UID (ffmpeg writes e.g. "Lavc58.91.100 libopus"), read from the segment's Tags element. */
    val trackEncoderTags = HashMap<Long, String>()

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

    internal fun probeSegment(wanted: Set<Long>, maxPayload: Int, found: MutableMap<Long, ByteArray>) {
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

    internal fun probeBlock(size: Long, wanted: Set<Long>, maxPayload: Int, found: MutableMap<Long, ByteArray>) {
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

    internal fun parseChapters(size: Long, chapters: MutableList<MkvChapterInfo>) {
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

    internal fun parseChapterAtom(size: Long, index: Int): MkvChapterInfo {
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

    internal fun parseAttachments(size: Long, attachments: MutableList<MkvAttachmentInfo>) {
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

    internal fun parseAttachedFile(size: Long, index: Int): MkvAttachmentInfo {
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


    fun extractBlocksForTrack(
        targetTrackNum: Long,
        outCues: MutableList<MkvManagerEngine.ExtractedCue>,
        isAssTrack: Boolean = false,
        contentCompAlgo: Int = -1,
        contentCompSettings: ByteArray = ByteArray(0),
        trackTimecodeScale: Double = 1.0,
        codecDelayMs: Long = 0L
    ) = extractBlocksForTrackImpl(
        targetTrackNum = targetTrackNum,
        outCues = outCues,
        isAssTrack = isAssTrack,
        contentCompAlgo = contentCompAlgo,
        contentCompSettings = contentCompSettings,
        trackTimecodeScale = trackTimecodeScale,
        codecDelayMs = codecDelayMs
    )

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


    internal var unreadId: Int? = null
    internal var unreadSize: Long? = null

    fun unreadElement(id: Int, size: Long) {
        unreadId = id
        unreadSize = size
    }

    internal fun readByte(): Int {
        val b = stream.read()
        if (b != -1) currentPosition++
        return b
    }

    internal fun readElementId(): Int? {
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

    internal fun readElementSize(): Long? {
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

    internal fun readUnsignedInt(size: Long): Long {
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

    internal fun readFloat(size: Long): Double {
        val bytes = readBinary(size)
        if (bytes.size == 4) {
            return ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).float.toDouble()
        } else if (bytes.size == 8) {
            return ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).double
        }
        return 0.0
    }

    internal fun readString(size: Long): String {
        val bytes = readBinary(size)
        return String(bytes, Charsets.UTF_8).trimEnd('\u0000')
    }

    internal fun readBinary(size: Long): ByteArray {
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

    internal val skipBuffer = ByteArray(65536)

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

