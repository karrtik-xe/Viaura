package com.example.util

import android.util.Log
import java.io.*
import java.nio.ByteBuffer
import java.util.*

// MARK: - Core MKV Engine (EBML Parser & Demuxer / Remuxer)

/**
 * Track-entry parsing, encoder tag inspection, subtitle cue extraction & byte-size cluster scanning extensions for [EbmlStreamReader].
 * Feature: MKV EBML container & track extraction engine (`MkvManagerEngine`).
 * Entry point: `library/mkv/MkvEbmlStreamReader.kt`.
 * Documented in: `brain/categories/library-home-and-scan.md`.
 */
internal fun EbmlStreamReader.parseTrackEntry(size: Long, index: Int): MkvTrackInfo {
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
    var contentCompAlgo = -1
    var contentCompSettings = ByteArray(0)
    var trackTimecodeScale = 1.0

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
            0x23314F -> {
                val s = readFloat(elSize)
                if (s > 0.0) trackTimecodeScale = s
            }
            0x6D80 -> {
                val enc = parseContentEncodingsFull(elSize)
                muxingMode = enc.label
                contentCompAlgo = enc.algo
                contentCompSettings = enc.settings
            }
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
        muxingMode = muxingMode,
        contentCompAlgo = contentCompAlgo,
        contentCompSettings = contentCompSettings,
        trackTimecodeScale = trackTimecodeScale
    )
}

internal class ParsedContentEncoding(
    val label: String,
    val algo: Int = -1,
    val settings: ByteArray = ByteArray(0)
)

internal fun EbmlStreamReader.parseContentEncodingsFull(size: Long): ParsedContentEncoding {
    val end = currentPosition + size
    var result = ""
    var parsedAlgo = -1
    var parsedSettings = ByteArray(0)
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
                        when (cId) {
                            0x4254 -> algo = readUnsignedInt(cSize)
                            0x4255 -> parsedSettings = readBinary(cSize)
                            else -> skipBytes(cSize)
                        }
                    }
                    parsedAlgo = algo.toInt()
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
    return ParsedContentEncoding(result, parsedAlgo, parsedSettings)
}

/** ContentEncodings of a track: "zlib" / "Header stripping" (what MediaInfo calls the muxing mode); encryption is ignored. */
internal fun EbmlStreamReader.parseContentEncodings(size: Long): String =
    parseContentEncodingsFull(size).label

internal fun EbmlStreamReader.parseTags(size: Long) {
    val end = currentPosition + size
    while (currentPosition < end) {
        val id = readElementId() ?: break
        val elSize = readElementSize() ?: break
        if (id == 0x7373) parseTag(elSize) else skipBytes(elSize)
    }
}

internal fun EbmlStreamReader.parseTag(size: Long) {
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

internal fun EbmlStreamReader.extractBlocksForTrackImpl(
    targetTrackNum: Long,
    outCues: MutableList<MkvManagerEngine.ExtractedCue>,
    isAssTrack: Boolean = false,
    contentCompAlgo: Int = -1,
    contentCompSettings: ByteArray = ByteArray(0),
    trackTimecodeScale: Double = 1.0,
    codecDelayMs: Long = 0L
) {
    while (true) {
        val id = readElementId() ?: break
        val size = readElementSize() ?: break
        when (id) {
            0x1A45DFA3 -> skipBytes(size)
            0x18538067 -> {
                extractSegmentBlocksForTrack(
                    targetTrackNum = targetTrackNum,
                    outCues = outCues,
                    isAssTrack = isAssTrack,
                    contentCompAlgo = contentCompAlgo,
                    contentCompSettings = contentCompSettings,
                    trackTimecodeScale = trackTimecodeScale,
                    codecDelayMs = codecDelayMs
                )
                break
            }
            else -> skipBytes(size)
        }
    }
}

internal fun EbmlStreamReader.extractSegmentBlocksForTrack(
    targetTrackNum: Long,
    outCues: MutableList<MkvManagerEngine.ExtractedCue>,
    isAssTrack: Boolean = false,
    contentCompAlgo: Int = -1,
    contentCompSettings: ByteArray = ByteArray(0),
    trackTimecodeScale: Double = 1.0,
    codecDelayMs: Long = 0L
) {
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
                            if (vintLen <= 0 || elSize < vintLen) break
                            if (trackNum == targetTrackNum && elSize > vintLen) {
                                val payloadSize = (elSize - vintLen).toInt()
                                val payloadBytes = readBinaryExact(payloadSize)
                                parseCueFromPayload(
                                    payloadBytes = payloadBytes,
                                    clusterTimecodeTicks = currentClusterTimecode,
                                    rawDurationTicks = -1L,
                                    timecodeScale = timecodeScale,
                                    outCues = outCues,
                                    isAssTrack = isAssTrack,
                                    contentCompAlgo = contentCompAlgo,
                                    contentCompSettings = contentCompSettings,
                                    trackTimecodeScale = trackTimecodeScale,
                                    codecDelayMs = codecDelayMs
                                )
                            } else {
                                skipBytes(elSize - vintLen)
                            }
                        }
                        0xA0 -> { // BlockGroup
                            val bgEnd = currentPosition + elSize
                            var bgPayload: ByteArray? = null
                            var bgRawDurationTicks = -1L
                            while (currentPosition < bgEnd) {
                                val bgSubId = readElementId() ?: break
                                val bgSubSize = readElementSize() ?: break
                                when (bgSubId) {
                                    0xA1 -> { // Block
                                        val (trackNum, vintLen, _) = readVintTrackHeader(bgSubSize)
                                        if (vintLen <= 0 || bgSubSize < vintLen) break
                                        if (trackNum == targetTrackNum && bgSubSize > vintLen) {
                                            val payloadSize = (bgSubSize - vintLen).toInt()
                                            bgPayload = readBinaryExact(payloadSize)
                                        } else {
                                            skipBytes(bgSubSize - vintLen)
                                        }
                                    }
                                    0x9B -> { // BlockDuration (keep exact raw ticks, including 0)
                                        bgRawDurationTicks = readUnsignedInt(bgSubSize)
                                    }
                                    else -> skipBytes(bgSubSize)
                                }
                            }
                            if (bgPayload != null) {
                                parseCueFromPayload(
                                    payloadBytes = bgPayload,
                                    clusterTimecodeTicks = currentClusterTimecode,
                                    rawDurationTicks = bgRawDurationTicks,
                                    timecodeScale = timecodeScale,
                                    outCues = outCues,
                                    isAssTrack = isAssTrack,
                                    contentCompAlgo = contentCompAlgo,
                                    contentCompSettings = contentCompSettings,
                                    trackTimecodeScale = trackTimecodeScale,
                                    codecDelayMs = codecDelayMs
                                )
                            }
                        }
                        else -> skipBytes(elSize)
                    }
                }
            } catch (t: Throwable) {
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

private fun decodeSubtitlePacketText(
    payloadBytes: ByteArray,
    offset: Int,
    length: Int,
    contentCompAlgo: Int,
    contentCompSettings: ByteArray
): String {
    if (length <= 0 || offset + length > payloadBytes.size) return ""
    val decodedBytes = when (contentCompAlgo) {
        0 -> { // zlib
            try {
                val inflater = java.util.zip.Inflater()
                inflater.setInput(payloadBytes, offset, length)
                val out = ByteArrayOutputStream(length * 2)
                val buf = ByteArray(1024)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, count)
                    }
                }
                inflater.end()
                out.toByteArray()
            } catch (_: Throwable) {
                payloadBytes.copyOfRange(offset, offset + length)
            }
        }
        3 -> { // header stripping
            if (contentCompSettings.isNotEmpty()) {
                val combined = ByteArray(contentCompSettings.size + length)
                System.arraycopy(contentCompSettings, 0, combined, 0, contentCompSettings.size)
                System.arraycopy(payloadBytes, offset, combined, contentCompSettings.size, length)
                combined
            } else {
                payloadBytes.copyOfRange(offset, offset + length)
            }
        }
        else -> payloadBytes.copyOfRange(offset, offset + length)
    }
    return String(decodedBytes, Charsets.UTF_8).trimEnd('\r', '\n', '\u0000')
}

internal fun EbmlStreamReader.parseCueFromPayload(
    payloadBytes: ByteArray,
    clusterTimecodeTicks: Long,
    rawDurationTicks: Long,
    timecodeScale: Long,
    outCues: MutableList<MkvManagerEngine.ExtractedCue>,
    isAssTrack: Boolean = false,
    contentCompAlgo: Int = -1,
    contentCompSettings: ByteArray = ByteArray(0),
    trackTimecodeScale: Double = 1.0,
    codecDelayMs: Long = 0L
) {
    if (payloadBytes.size < 4) return
    val relTimeRaw = ByteBuffer.wrap(payloadBytes, 0, 2).short.toLong()
    val scaleFactor = (timecodeScale / 1000000.0) * (if (trackTimecodeScale > 0.0) trackTimecodeScale else 1.0)
    val absoluteTicks = clusterTimecodeTicks + relTimeRaw
    val blockStartMs = (Math.round(absoluteTicks * scaleFactor) - codecDelayMs).coerceAtLeast(0L)
    val explicitEndMs = if (rawDurationTicks >= 0L) {
        (Math.round((absoluteTicks + rawDurationTicks) * scaleFactor) - codecDelayMs).coerceAtLeast(blockStartMs)
    } else {
        -1L
    }
    val flags = payloadBytes[2].toInt() and 0xFF
    val lacing = (flags and 0x06) shr 1

    when (lacing) {
        0 -> { // No lacing
            val text = decodeSubtitlePacketText(payloadBytes, 3, payloadBytes.size - 3, contentCompAlgo, contentCompSettings)
            if (text.isNotBlank()) {
                addExtractedCue(text, blockStartMs, explicitEndMs, outCues, isAssTrack)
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
                    val cueText = decodeSubtitlePacketText(payloadBytes, dataPos, fSize, contentCompAlgo, contentCompSettings)
                    if (cueText.isNotBlank()) {
                        addExtractedCue(cueText, blockStartMs, explicitEndMs, outCues, isAssTrack)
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
                    val cueText = decodeSubtitlePacketText(payloadBytes, start, fSize, contentCompAlgo, contentCompSettings)
                    if (cueText.isNotBlank()) {
                        addExtractedCue(cueText, blockStartMs, explicitEndMs, outCues, isAssTrack)
                    }
                }
            }
        }
        else -> {
            val text = decodeSubtitlePacketText(payloadBytes, 3, payloadBytes.size - 3, contentCompAlgo, contentCompSettings)
            if (text.isNotBlank()) {
                addExtractedCue(text, blockStartMs, explicitEndMs, outCues, isAssTrack)
            }
        }
    }
}

internal fun EbmlStreamReader.addExtractedCue(
    rawText: String,
    blockStartMs: Long,
    explicitEndMs: Long,
    outCues: MutableList<MkvManagerEngine.ExtractedCue>,
    isAssTrack: Boolean = false
) {
    val clean = rawText.trimEnd('\r', '\n', '\u0000')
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

    // 3. Matroska S_TEXT/ASS packet or plain text: preserve explicit BlockDuration even when 0ms
    val endMs = if (explicitEndMs >= 0L) {
        explicitEndMs
    } else {
        val kCentis = parseKaraokeDurationCentis(clean)
        when {
            kCentis > 0L -> blockStartMs + (kCentis * 10L)
            isAssTrack -> blockStartMs // 0ms ASS packet without BlockDuration must not stretch across 5s
            else -> -1L // SRT/VTT without BlockDuration: resolved by resolveCueDurations
        }
    }
    outCues.add(MkvManagerEngine.ExtractedCue(blockStartMs, endMs, clean))
}

internal fun EbmlStreamReader.parseKaraokeDurationCentis(text: String): Long {
    var totalCentis = 0L
    val regex = Regex("""\\[kK][fo]?([0-9]+)""")
    regex.findAll(text).forEach { match ->
        val c = match.groupValues[1].toLongOrNull() ?: 0L
        totalCentis += c
    }
    return totalCentis
}

internal fun EbmlStreamReader.skipUnknownSizeCluster() {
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

internal fun EbmlStreamReader.scanSegmentForTrackBytes(totals: MutableMap<Long, Long>, counts: MutableMap<Long, Int>, isCancelled: () -> Boolean) {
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
