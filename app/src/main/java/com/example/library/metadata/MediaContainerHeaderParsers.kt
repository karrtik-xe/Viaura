package com.example.util

import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale


/**
 * EBML (Matroska/WebM) and ISO-BMFF (MP4/MOV) container header parsers for [MediaMetadataExtractor].
 * Feature: Media file metadata extraction (`MediaMetadataExtractor`).
 * Entry point: `library/metadata/MediaFileMetadataExtractor.kt`.
 * Documented in: `brain/categories/library-home-and-scan.md`.
 */
// ---------------------------------------------------------------------------------------------
// MATROSKA / WEBM (EBML) DEMUXER / CONTAINER PARSER
// ---------------------------------------------------------------------------------------------

internal data class ParsedMkvData(
    val width: Int,
    val height: Int,
    val framerate: Double,
    val durationMs: Long,
    val subtitleCodecs: List<String>,
    val fontNames: List<String>
)

internal fun MediaMetadataExtractor.parseMkvContainer(file: File): ParsedMkvData? =
    FileSeekableReader(file).use { parseMkvContainer(it, 16L * 1024L * 1024L, false) }

/**
 * [maxScan] = how many bytes from the start are searched. [quick] = stop as soon as size, fps and duration are known (used for
 * videos inside an archive link, where every extra byte is downloaded).
 */
internal fun MediaMetadataExtractor.parseMkvContainer(raf: SeekableReader, maxScan: Long, quick: Boolean): ParsedMkvData? {
    run {
        raf.seek(0L)
        val magic = ByteArray(4)
        raf.readFully(magic)
        // EBML Header magic: 0x1A 0x45 0xDF 0xA3
        if (magic[0] != 0x1A.toByte() || magic[1] != 0x45.toByte() || magic[2] != 0xDF.toByte() || magic[3] != 0xA3.toByte()) {
            return null
        }

        var videoWidth = 0
        var videoHeight = 0
        var framerate = 0.0
        var durationMs = 0L
        var timecodeScale = 1_000_000L // default 1ms in ns
        val subCodecs = mutableListOf<String>()
        val fontNames = mutableListOf<String>()

        val fileLen = raf.length()
        var filePos = 0L

        // Quick scan EBML elements
        // We search for Tracks element (0x16 0x54 0xAE 0x6B) and Info element (0x15 0x49 0xA9 0x66)
        // and Attachments (0x19 0x41 0xA4 0x69)
        val bufferSize = 128 * 1024
        val buffer = ByteArray(bufferSize)

        // Read first up to 8MB or until Cluster starts to quickly extract tracks and info
        val maxScanBytes = minOf(fileLen, maxScan)

        while (filePos < maxScanBytes) {
            raf.seek(filePos)
            val bytesRead = raf.read(buffer)
            if (bytesRead <= 8) break

            var i = 0
            while (i < bytesRead - 4) {
                // Check for Tracks master element: 0x16 0x54 0xAE 0x6B
                if (buffer[i] == 0x16.toByte() && buffer[i + 1] == 0x54.toByte() && buffer[i + 2] == 0xAE.toByte() && buffer[i + 3] == 0x6B.toByte()) {
                    val elementAbsPos = filePos + i
                    try {
                        raf.seek(elementAbsPos + 4)
                        val tracksSize = readEbmlVint(raf)
                        if (tracksSize in 1..(10 * 1024 * 1024)) {
                            parseMkvTracks(raf, raf.filePointer, tracksSize) { w, h, fpsVal, subs ->
                                if (w > 0) videoWidth = w
                                if (h > 0) videoHeight = h
                                if (fpsVal > 0.0) framerate = fpsVal
                                subCodecs.addAll(subs)
                            }
                        }
                    } catch (_: Throwable) {}
                    i += 4
                }
                // Check for AttachedFile: 0x61 0xA7
                else if (buffer[i] == 0x61.toByte() && buffer[i + 1] == 0xA7.toByte()) {
                    val elementAbsPos = filePos + i
                    try {
                        raf.seek(elementAbsPos + 2)
                        val attSize = readEbmlVint(raf)
                        if (attSize in 1..(50 * 1024 * 1024)) {
                            val fontName = parseMkvAttachedFileName(raf, raf.filePointer, attSize)
                            if (fontName != null) fontNames.add(fontName)
                        }
                    } catch (_: Throwable) {}
                    i += 2
                }
                // Check for Segment Info: 0x15 0x49 0xA9 0x66
                else if (buffer[i] == 0x15.toByte() && buffer[i + 1] == 0x49.toByte() && buffer[i + 2] == 0xA9.toByte() && buffer[i + 3] == 0x66.toByte()) {
                    val elementAbsPos = filePos + i
                    try {
                        raf.seek(elementAbsPos + 4)
                        val infoSize = readEbmlVint(raf)
                        if (infoSize in 1..65536) {
                            val dur = parseMkvSegmentInfo(raf, raf.filePointer, infoSize)
                            if (dur > 0) durationMs = dur
                        }
                    } catch (_: Throwable) {}
                    i += 4
                } else {
                    i++
                }
            }
            filePos += (bytesRead - 8)
            // If we got video dimensions, fps, and at least some tracks or scanned enough, continue
            if (videoWidth > 0 && framerate > 0.0 && (filePos > 2 * 1024 * 1024 || (quick && durationMs > 0L))) {
                break
            }
        }

        return ParsedMkvData(
            width = videoWidth,
            height = videoHeight,
            framerate = framerate,
            durationMs = durationMs,
            subtitleCodecs = subCodecs,
            fontNames = fontNames
        )
    }
}

internal fun MediaMetadataExtractor.parseMkvTracks(
    raf: SeekableReader,
    startPos: Long,
    tracksSize: Long,
    onResult: (width: Int, height: Int, fps: Double, subCodecs: List<String>) -> Unit
) {
    val endPos = startPos + tracksSize
    var width = 0
    var height = 0
    var fps = 0.0
    val subs = mutableListOf<String>()

    while (raf.filePointer < endPos) {
        val elemId = readEbmlId(raf) ?: break
        val elemSize = readEbmlVint(raf)
        if (elemSize < 0 || raf.filePointer + elemSize > endPos + 1024) break

        if (elemId == 0xAE) { // TrackEntry
            val trackEnd = raf.filePointer + elemSize
            var trackType = -1
            var codecId = ""
            var defaultDurationNs = 0L
            var trackFps = 0.0
            var trackWidth = 0
            var trackHeight = 0

            while (raf.filePointer < trackEnd) {
                val childId = readEbmlId(raf) ?: break
                val childSize = readEbmlVint(raf)
                if (childSize < 0 || raf.filePointer + childSize > trackEnd + 16) break

                when (childId) {
                    0x83 -> { // TrackType: 1 = Video, 2 = Audio, 17 = Subtitle (0x11)
                        trackType = readEbmlUint(raf, childSize.toInt()).toInt()
                    }
                    0x86 -> { // CodecID (ASCII/UTF-8 string)
                        val bytes = ByteArray(childSize.toInt().coerceAtMost(256))
                        raf.readFully(bytes)
                        codecId = String(bytes, StandardCharsets.UTF_8).trim()
                        if (childSize > bytes.size) raf.skipBytes((childSize - bytes.size).toInt())
                    }
                    0x23E383 -> { // DefaultDuration (nanoseconds per frame)
                        defaultDurationNs = readEbmlUint(raf, childSize.toInt())
                    }
                    0xE0 -> { // Video Settings Master
                        val videoEnd = raf.filePointer + childSize
                        while (raf.filePointer < videoEnd) {
                            val vId = readEbmlId(raf) ?: break
                            val vSize = readEbmlVint(raf)
                            if (vSize < 0 || raf.filePointer + vSize > videoEnd + 16) break

                            when (vId) {
                                0xB0 -> trackWidth = readEbmlUint(raf, vSize.toInt()).toInt() // PixelWidth
                                0xBA -> trackHeight = readEbmlUint(raf, vSize.toInt()).toInt() // PixelHeight
                                0x2383E3 -> { // FrameRate (float/double)
                                    trackFps = if (vSize == 4L) {
                                        raf.readFloat().toDouble()
                                    } else if (vSize == 8L) {
                                        raf.readDouble()
                                    } else {
                                        raf.skipBytes(vSize.toInt()); 0.0
                                    }
                                }
                                else -> raf.skipBytes(vSize.toInt())
                            }
                        }
                    }
                    else -> {
                        raf.skipBytes(childSize.toInt())
                    }
                }
            }

            if (trackType == 1) { // Video track
                if (trackWidth > 0) width = trackWidth
                if (trackHeight > 0) height = trackHeight
                if (trackFps > 0.0) {
                    fps = refineCalculatedFps(trackFps)
                } else if (defaultDurationNs > 0) {
                    val rawFps = 1_000_000_000.0 / defaultDurationNs.toDouble()
                    if (rawFps in 1.0..240.0) {
                        fps = refineCalculatedFps(rawFps)
                    }
                }
            } else if (trackType == 17 || trackType == 0x11 || codecId.startsWith("S_")) { // Subtitle track
                if (codecId.isNotBlank()) {
                    subs.add(normalizeSubtitleCodec(codecId))
                }
            }
        } else {
            raf.skipBytes(elemSize.toInt())
        }
    }
    onResult(width, height, fps, subs)
}

internal fun MediaMetadataExtractor.parseMkvAttachedFileName(raf: SeekableReader, startPos: Long, size: Long): String? {
    val endPos = startPos + size
    var fileName: String? = null
    var fileMimeType: String? = null

    while (raf.filePointer < endPos) {
        val childId = readEbmlId(raf) ?: break
        val childSize = readEbmlVint(raf)
        if (childSize < 0 || raf.filePointer + childSize > endPos + 16) break

        when (childId) {
            0x466E -> { // FileName
                val nameBytes = ByteArray(childSize.toInt().coerceAtMost(512))
                raf.readFully(nameBytes)
                fileName = String(nameBytes, StandardCharsets.UTF_8).trim()
                if (childSize > nameBytes.size) raf.skipBytes((childSize - nameBytes.size).toInt())
            }
            0x4660 -> { // FileMimeType
                val mimeBytes = ByteArray(childSize.toInt().coerceAtMost(256))
                raf.readFully(mimeBytes)
                fileMimeType = String(mimeBytes, StandardCharsets.US_ASCII).trim()
                if (childSize > mimeBytes.size) raf.skipBytes((childSize - mimeBytes.size).toInt())
            }
            else -> raf.skipBytes(childSize.toInt())
        }
    }

    val validExts = listOf(".ttf", ".otf", ".ttc", ".woff", ".woff2")
    val isFont = (fileName != null && validExts.any { fileName.endsWith(it, ignoreCase = true) }) ||
        (fileMimeType != null && (fileMimeType.contains("font", ignoreCase = true) || fileMimeType.contains("truetype", ignoreCase = true) || fileMimeType.contains("opentype", ignoreCase = true)))

    return if (isFont && !fileName.isNullOrBlank()) fileName else null
}

internal fun MediaMetadataExtractor.parseMkvSegmentInfo(raf: SeekableReader, startPos: Long, size: Long): Long {
    val endPos = startPos + size
    var timecodeScale = 1_000_000L
    var durationFloat = 0.0

    while (raf.filePointer < endPos) {
        val childId = readEbmlId(raf) ?: break
        val childSize = readEbmlVint(raf)
        if (childSize < 0 || raf.filePointer + childSize > endPos + 16) break

        when (childId) {
            0x2AD7B1 -> { // TimestampScale / TimecodeScale (in ns, default 1,000,000)
                timecodeScale = readEbmlUint(raf, childSize.toInt())
            }
            0x4489 -> { // Duration (in TimestampScale units)
                durationFloat = if (childSize == 4L) {
                    raf.readFloat().toDouble()
                } else if (childSize == 8L) {
                    raf.readDouble()
                } else {
                    raf.skipBytes(childSize.toInt()); 0.0
                }
            }
            else -> raf.skipBytes(childSize.toInt())
        }
    }

    return if (durationFloat > 0) {
        ((durationFloat * timecodeScale) / 1_000_000.0).toLong()
    } else 0L
}

internal fun MediaMetadataExtractor.readEbmlId(raf: SeekableReader): Int? {
    val b0 = raf.read()
    if (b0 == -1) return null
    var id = b0
    val len: Int
    var mask = 0x80
    var count = 1
    while (count <= 4) {
        if ((b0 and mask) != 0) {
            break
        }
        mask = mask shr 1
        count++
    }
    len = if (count <= 4) count else 1
    for (k in 1 until len) {
        val b = raf.read()
        if (b == -1) return null
        id = (id shl 8) or (b and 0xFF)
    }
    return id
}

internal fun MediaMetadataExtractor.readEbmlVint(raf: SeekableReader): Long {
    val b0 = raf.read()
    if (b0 == -1) return -1L
    var mask = 0x80
    var len = 1
    while (len <= 8) {
        if ((b0 and mask) != 0) break
        mask = mask shr 1
        len++
    }
    if (len > 8) return -1L
    var value = (b0 and (mask - 1)).toLong()
    for (k in 1 until len) {
        val b = raf.read()
        if (b == -1) return -1L
        value = (value shl 8) or (b and 0xFF).toLong()
    }
    return value
}

internal fun MediaMetadataExtractor.readEbmlUint(raf: SeekableReader, size: Int): Long {
    var v = 0L
    for (i in 0 until size) {
        val b = raf.read()
        if (b == -1) break
        v = (v shl 8) or (b and 0xFF).toLong()
    }
    return v
}

// ---------------------------------------------------------------------------------------------
// MP4 / MOV / M4V (ISOBMFF) DEMUXER / CONTAINER PARSER
// ---------------------------------------------------------------------------------------------

internal data class ParsedMp4Data(
    val width: Int,
    val height: Int,
    val framerate: Double,
    val durationMs: Long,
    val subtitleCodecs: List<String>
)

internal fun MediaMetadataExtractor.parseMp4Container(file: File): ParsedMp4Data? =
    FileSeekableReader(file).use { parseMp4Container(it) }

internal fun MediaMetadataExtractor.parseMp4Container(raf: SeekableReader): ParsedMp4Data? {
    run {
        raf.seek(0L)
        val fileLen = raf.length()
        var width = 0
        var height = 0
        var fps = 0.0
        var durationMs = 0L
        val subCodecs = mutableListOf<String>()

        // Traverse top-level boxes (ftyp, moov, mdat, etc.)
        while (raf.filePointer < fileLen - 8) {
            val boxStart = raf.filePointer
            val boxSize = raf.readInt().toLong() and 0xFFFFFFFFL
            val boxTypeBytes = ByteArray(4)
            raf.readFully(boxTypeBytes)
            val boxType = String(boxTypeBytes, StandardCharsets.US_ASCII)

            val effectiveSize = if (boxSize == 1L) {
                raf.readLong()
            } else if (boxSize == 0L) {
                fileLen - boxStart
            } else {
                boxSize
            }

            if (boxType == "moov") {
                val moovEnd = boxStart + effectiveSize
                parseMp4Moov(raf, raf.filePointer, moovEnd) { w, h, fpsVal, dur, subs ->
                    if (w > 0) width = w
                    if (h > 0) height = h
                    if (fpsVal > 0.0) fps = fpsVal
                    if (dur > 0) durationMs = dur
                    subCodecs.addAll(subs)
                }
                break
            } else {
                // Skip box
                val nextPos = boxStart + effectiveSize
                if (nextPos <= boxStart || nextPos > fileLen) break
                raf.seek(nextPos)
            }
        }

        return ParsedMp4Data(
            width = width,
            height = height,
            framerate = fps,
            durationMs = durationMs,
            subtitleCodecs = subCodecs
        )
    }
}

internal fun MediaMetadataExtractor.parseMp4Moov(
    raf: SeekableReader,
    startPos: Long,
    moovEnd: Long,
    onResult: (width: Int, height: Int, fps: Double, dur: Long, subs: List<String>) -> Unit
) {
    var width = 0
    var height = 0
    var fps = 0.0
    var durMs = 0L
    val subs = mutableListOf<String>()

    while (raf.filePointer < moovEnd - 8) {
        val boxStart = raf.filePointer
        val boxSize = raf.readInt().toLong() and 0xFFFFFFFFL
        val typeBytes = ByteArray(4)
        raf.readFully(typeBytes)
        val boxType = String(typeBytes, StandardCharsets.US_ASCII)

        val effectiveSize = if (boxSize == 1L) raf.readLong() else boxSize
        if (effectiveSize < 8 || boxStart + effectiveSize > moovEnd + 64) break

        if (boxType == "mvhd") {
            val version = raf.read()
            raf.skipBytes(3) // flags
            if (version == 1) {
                raf.skipBytes(16) // creation & modification
                val timeScale = raf.readInt().toLong() and 0xFFFFFFFFL
                val duration = raf.readLong()
                if (timeScale > 0) durMs = (duration * 1000L) / timeScale
            } else {
                raf.skipBytes(8) // creation & modification
                val timeScale = raf.readInt().toLong() and 0xFFFFFFFFL
                val duration = raf.readInt().toLong() and 0xFFFFFFFFL
                if (timeScale > 0) durMs = (duration * 1000L) / timeScale
            }
            raf.seek(boxStart + effectiveSize)
        } else if (boxType == "trak") {
            val trakEnd = boxStart + effectiveSize
            parseMp4Trak(raf, raf.filePointer, trakEnd) { tw, th, tfps, tsubs ->
                if (tw > 0 && width <= 0) width = tw
                if (th > 0 && height <= 0) height = th
                if (tfps > 0.0 && fps <= 0.0) fps = tfps
                subs.addAll(tsubs)
            }
            raf.seek(boxStart + effectiveSize)
        } else {
            raf.seek(boxStart + effectiveSize)
        }
    }
    onResult(width, height, fps, durMs, subs)
}

internal fun MediaMetadataExtractor.parseMp4Trak(
    raf: SeekableReader,
    startPos: Long,
    trakEnd: Long,
    onTrak: (width: Int, height: Int, fps: Double, subs: List<String>) -> Unit
) {
    var trackWidth = 0
    var trackHeight = 0
    var trackFps = 0.0
    var isVideo = false
    var isSub = false
    val subFormats = mutableListOf<String>()

    while (raf.filePointer < trakEnd - 8) {
        val boxStart = raf.filePointer
        val boxSize = raf.readInt().toLong() and 0xFFFFFFFFL
        val typeBytes = ByteArray(4)
        raf.readFully(typeBytes)
        val boxType = String(typeBytes, StandardCharsets.US_ASCII)

        val effectiveSize = if (boxSize == 1L) raf.readLong() else boxSize
        if (effectiveSize < 8 || boxStart + effectiveSize > trakEnd + 64) break

        if (boxType == "tkhd") {
            val version = raf.read()
            raf.skipBytes(3) // flags
            if (version == 1) {
                raf.skipBytes(32)
            } else {
                raf.skipBytes(20)
            }
            raf.skipBytes(48) // matrix
            val w = (raf.readInt().toLong() and 0xFFFFFFFFL) shr 16
            val h = (raf.readInt().toLong() and 0xFFFFFFFFL) shr 16
            if (w > 0) trackWidth = w.toInt()
            if (h > 0) trackHeight = h.toInt()
            raf.seek(boxStart + effectiveSize)
        } else if (boxType == "mdia") {
            val mdiaEnd = boxStart + effectiveSize
            var timescale = 0L

            while (raf.filePointer < mdiaEnd - 8) {
                val mStart = raf.filePointer
                val mSize = raf.readInt().toLong() and 0xFFFFFFFFL
                val mTypeBytes = ByteArray(4)
                raf.readFully(mTypeBytes)
                val mType = String(mTypeBytes, StandardCharsets.US_ASCII)
                val mEffSize = if (mSize == 1L) raf.readLong() else mSize
                if (mEffSize < 8 || mStart + mEffSize > mdiaEnd + 64) break

                if (mType == "mdhd") {
                    val ver = raf.read()
                    raf.skipBytes(3)
                    if (ver == 1) {
                        raf.skipBytes(16)
                        timescale = raf.readInt().toLong() and 0xFFFFFFFFL
                    } else {
                        raf.skipBytes(8)
                        timescale = raf.readInt().toLong() and 0xFFFFFFFFL
                    }
                    raf.seek(mStart + mEffSize)
                } else if (mType == "hdlr") {
                    raf.skipBytes(4) // ver + flags
                    raf.skipBytes(4) // pre-defined
                    val hTypeBytes = ByteArray(4)
                    raf.readFully(hTypeBytes)
                    val hType = String(hTypeBytes, StandardCharsets.US_ASCII).lowercase(Locale.ROOT)
                    if (hType == "vide") isVideo = true
                    if (hType == "sbtl" || hType == "subt" || hType == "text" || hType == "clcp") isSub = true
                    raf.seek(mStart + mEffSize)
                } else if (mType == "minf") {
                    val minfEnd = mStart + mEffSize
                    while (raf.filePointer < minfEnd - 8) {
                        val stStart = raf.filePointer
                        val stSize = raf.readInt().toLong() and 0xFFFFFFFFL
                        val stTypeBytes = ByteArray(4)
                        raf.readFully(stTypeBytes)
                        val stType = String(stTypeBytes, StandardCharsets.US_ASCII)
                        val stEffSize = if (stSize == 1L) raf.readLong() else stSize
                        if (stEffSize < 8 || stStart + stEffSize > minfEnd + 64) break

                        if (stType == "stbl") {
                            val stblEnd = stStart + stEffSize
                            while (raf.filePointer < stblEnd - 8) {
                                val tbStart = raf.filePointer
                                val tbSize = raf.readInt().toLong() and 0xFFFFFFFFL
                                val tbTypeBytes = ByteArray(4)
                                raf.readFully(tbTypeBytes)
                                val tbType = String(tbTypeBytes, StandardCharsets.US_ASCII)
                                val tbEffSize = if (tbSize == 1L) raf.readLong() else tbSize
                                if (tbEffSize < 8 || tbStart + tbEffSize > stblEnd + 64) break

                                if (tbType == "stsd") { // Sample descriptions -> codec FourCC
                                    raf.skipBytes(4) // ver + flags
                                    val entryCount = raf.readInt()
                                    if (entryCount in 1..32) {
                                        for (k in 0 until entryCount) {
                                            if (raf.filePointer >= tbStart + tbEffSize - 8) break
                                            val entrySize = raf.readInt().toLong() and 0xFFFFFFFFL
                                            val formatBytes = ByteArray(4)
                                            raf.readFully(formatBytes)
                                            val formatCode = String(formatBytes, StandardCharsets.US_ASCII).lowercase(Locale.ROOT)
                                            if (isSub || formatCode in setOf("tx3g", "wvtt", "c608", "c708", "subp", "mp4s")) {
                                                subFormats.add(normalizeSubtitleCodec(formatCode))
                                            }
                                            if (entrySize > 8) raf.skipBytes((entrySize - 8).toInt())
                                        }
                                    }
                                    raf.seek(tbStart + tbEffSize)
                                } else if (tbType == "stts" && isVideo && timescale > 0) { // Time to sample -> FPS
                                    raf.skipBytes(4) // ver + flags
                                    val entryCount = raf.readInt()
                                    if (entryCount in 1..50) {
                                        val sampleCount = raf.readInt().toLong() and 0xFFFFFFFFL
                                        val sampleDelta = raf.readInt().toLong() and 0xFFFFFFFFL
                                        if (sampleDelta > 0) {
                                            val calculatedFps = timescale.toDouble() / sampleDelta.toDouble()
                                            if (calculatedFps in 1.0..240.0) {
                                                trackFps = refineCalculatedFps(calculatedFps)
                                            }
                                        }
                                    }
                                    raf.seek(tbStart + tbEffSize)
                                } else {
                                    raf.seek(tbStart + tbEffSize)
                                }
                            }
                            raf.seek(stStart + stEffSize)
                        } else {
                            raf.seek(stStart + stEffSize)
                        }
                    }
                    raf.seek(mStart + mEffSize)
                } else {
                    raf.seek(mStart + mEffSize)
                }
            }
            raf.seek(boxStart + effectiveSize)
        } else {
            raf.seek(boxStart + effectiveSize)
        }
    }
    onTrak(trackWidth, trackHeight, trackFps, subFormats)
}
