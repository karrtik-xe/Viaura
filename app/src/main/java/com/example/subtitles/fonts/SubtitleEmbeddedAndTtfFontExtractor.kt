package com.example.player

import android.content.Context
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.FileOutputStream


/**
 * Embedded ASS/MKV font extraction & TTF/OTF `name` table family parsing extensions for [SubtitleFontManager].
 * Feature: Subtitle font resolution & fallback matching (`SubtitleFontManager`).
 * Entry point: `subtitles/fonts/SubtitleFontResolver.kt`.
 * Documented in: `brain/categories/subtitles.md`.
 */
/**
 * Extracts [Fonts] embedded attachments from ASS script and decodes them into destDir.
 */
internal fun SubtitleFontManager.extractEmbeddedAssFontsImpl(assContent: String, destDir: File, context: Context? = null) {
    if (!assContent.contains("[Fonts]", ignoreCase = true)) return

    val lines = assContent.lines()
    var inFontsSection = false
    var currentFontName: String? = null
    val encodedDataBuilder = StringBuilder()

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("[Fonts]", ignoreCase = true)) {
            inFontsSection = true
            continue
        }

        if (inFontsSection && trimmed.startsWith("[")) {
            if (currentFontName != null && encodedDataBuilder.isNotEmpty()) {
                saveEncodedFontFile(currentFontName, encodedDataBuilder.toString(), destDir, context)
            }
            break
        }

        if (inFontsSection) {
            if (trimmed.startsWith("fontname:", ignoreCase = true)) {
                if (currentFontName != null && encodedDataBuilder.isNotEmpty()) {
                    saveEncodedFontFile(currentFontName, encodedDataBuilder.toString(), destDir, context)
                    encodedDataBuilder.clear()
                }
                currentFontName = trimmed.substringAfter("fontname:").trim()
            } else if (currentFontName != null && trimmed.isNotEmpty()) {
                encodedDataBuilder.append(trimmed)
            }
        }
    }

    if (inFontsSection && currentFontName != null && encodedDataBuilder.isNotEmpty()) {
        saveEncodedFontFile(currentFontName, encodedDataBuilder.toString(), destDir, context)
    }
}

internal fun SubtitleFontManager.saveEncodedFontFile(fontName: String, encodedData: String, destDir: File, context: Context? = null) {
    try {
        val fontFile = File(destDir, fontName)
        if (fontFile.exists() && fontFile.length() > 0) return

        val decodedBytes = decodeAssFontData(encodedData)
        if (decodedBytes != null && decodedBytes.isNotEmpty()) {
            fontFile.writeBytes(decodedBytes)
            context?.let { markVideoExtractedFont(it, fontName) }
            Log.d(TAG, "Extracted embedded ASS font: $fontName (${decodedBytes.size} bytes)")
        }
    } catch (e: Exception) {
        Log.w(TAG, "Failed to save embedded font: $fontName", e)
    }
}

/**
 * Decodes ASS UUencoded font attachments.
 */
internal fun SubtitleFontManager.decodeAssFontData(data: String): ByteArray? {
    val cleanData = data.replace("\r", "").replace("\n", "").replace(" ", "")
    if (cleanData.isEmpty()) return null

    return try {
        val bytes = ArrayList<Byte>(cleanData.length * 3 / 4)
        var i = 0
        val len = cleanData.length
        while (i < len) {
            val chunkLen = minOf(4, len - i)
            val c1 = (cleanData[i].code - 33) and 0x3F
            val c2 = if (chunkLen > 1) (cleanData[i + 1].code - 33) and 0x3F else 0
            val c3 = if (chunkLen > 2) (cleanData[i + 2].code - 33) and 0x3F else 0
            val c4 = if (chunkLen > 3) (cleanData[i + 3].code - 33) and 0x3F else 0

            val val24 = (c1 shl 18) or (c2 shl 12) or (c3 shl 6) or c4

            bytes.add(((val24 shr 16) and 0xFF).toByte())
            if (chunkLen > 2) bytes.add(((val24 shr 8) and 0xFF).toByte())
            if (chunkLen > 3) bytes.add((val24 and 0xFF).toByte())

            i += 4
        }
        bytes.toByteArray()
    } catch (e: Exception) {
        try {
            Base64.decode(cleanData, Base64.DEFAULT)
        } catch (_: Exception) {
            null
        }
    }
}

internal fun SubtitleFontManager.cleanupLegacyGeneratedFonts(destDir: File) {
    try {
        val generatedAliases = setOf(
            "default.ttf", "sans-serif.ttf", "sans.ttf", "arial.ttf",
            "arial-regular.ttf", "roboto.ttf", "roboto-regular.ttf"
        )
        val systemFontNames = mutableSetOf<String>()
        val systemDirs = listOf(
            File("/system/fonts"),
            File("/system/font"),
            File("/product/fonts"),
            File("/apex/com.android.runtime/fonts")
        )
        systemDirs.forEach { dir ->
            try {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile) systemFontNames.add(file.name.lowercase(java.util.Locale.ROOT))
                }
            } catch (_: Throwable) {}
        }

        destDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val lower = file.name.lowercase(java.util.Locale.ROOT)
            if (lower in generatedAliases || lower in systemFontNames) {
                try { file.delete() } catch (_: Throwable) {}
            }
        }
    } catch (_: Throwable) {}
}

/**
 * Checks if a specified font name is available in video-embedded/sub_fonts/system locations.
 * Follows strict matching priority:
 * 1. Video's own embedded/attached fonts (MKV attachments, track-list attachments)
 * 2. sub_fonts cache directory
 * 3. System font directories (/system/fonts, /product/fonts, /apex/...)
 * 4. Returns false if not found in 1-3 (triggering fallback to bundled Go Noto Current-Regular in sanitizeAssForFallback).
 */

/**
 * Extracts every font attached to an MKV/WebM file. The Matroska structure is walked properly (SeekHead -> Attachments), so
 * fonts are found wherever the muxer put them and however large the attachment block is; the old byte scan only looked at the
 * first 4 MB and therefore missed fonts of files with many/large font attachments.
 */
internal fun SubtitleFontManager.extractEmbeddedMkvFontsImpl(videoPath: String, destDir: File, context: Context? = null) {
    val walked = try {
        extractMkvAttachmentsStructured(videoPath, destDir, context)
    } catch (t: Throwable) {
        Log.w(TAG, "Structured MKV attachment scan failed for $videoPath", t)
        false
    }
    if (!walked) extractEmbeddedMkvFontsLegacyScan(videoPath, destDir, context)
}

private const val MKV_ID_SEGMENT = 0x18538067
private const val MKV_ID_SEEK_HEAD = 0x114D9B74
private const val MKV_ID_SEEK = 0x4DBB
private const val MKV_ID_SEEK_ID = 0x53AB
private const val MKV_ID_SEEK_POSITION = 0x53AC
private const val MKV_ID_ATTACHMENTS = 0x1941A469
private const val MKV_ID_ATTACHED_FILE = 0x61A7
private const val MKV_ID_CLUSTER = 0x1F43B675

/** Element size as a vint; -2 = unknown size, -1 = unreadable. */
private fun readMkvElementSize(raf: java.io.RandomAccessFile): Long {
    val b0 = raf.read()
    if (b0 == -1) return -1L
    var mask = 0x80
    var length = 1
    while (length <= 8 && (b0 and mask) == 0) {
        mask = mask shr 1
        length++
    }
    if (length > 8) return -1L
    var value = (b0 and (mask - 1)).toLong()
    var allOnes = value == (mask - 1).toLong()
    for (i in 1 until length) {
        val b = raf.read()
        if (b == -1) return -1L
        if (b != 0xFF) allOnes = false
        value = (value shl 8) or (b.toLong() and 0xFFL)
    }
    return if (allOnes) -2L else value
}

private fun readMkvElementId(raf: java.io.RandomAccessFile): Int? {
    val b0 = raf.read()
    if (b0 == -1) return null
    val length = when {
        (b0 and 0x80) != 0 -> 1
        (b0 and 0x40) != 0 -> 2
        (b0 and 0x20) != 0 -> 3
        (b0 and 0x10) != 0 -> 4
        else -> return null
    }
    var id = b0
    for (k in 1 until length) {
        val b = raf.read()
        if (b == -1) return null
        id = (id shl 8) or (b and 0xFF)
    }
    return id
}

/** Reads the SeekHead and returns the absolute file position of the Attachments element, or -1. */
private fun findAttachmentsInSeekHead(raf: java.io.RandomAccessFile, dataStart: Long, size: Long, segmentDataStart: Long): Long {
    if (size <= 0L || size > 1024L * 1024L) return -1L
    val end = dataStart + size
    var found = -1L
    raf.seek(dataStart)
    while (raf.filePointer < end) {
        val id = readMkvElementId(raf) ?: break
        val elSize = readMkvElementSize(raf)
        if (elSize < 0L) break
        val elEnd = raf.filePointer + elSize
        if (id == MKV_ID_SEEK) {
            var seekId = 0L
            var seekPos = -1L
            while (raf.filePointer < elEnd) {
                val cid = readMkvElementId(raf) ?: break
                val csz = readMkvElementSize(raf)
                if (csz < 0L || csz > 8L) break
                var v = 0L
                for (i in 0 until csz.toInt()) v = (v shl 8) or (raf.read().toLong() and 0xFFL)
                if (cid == MKV_ID_SEEK_ID) seekId = v
                if (cid == MKV_ID_SEEK_POSITION) seekPos = v
            }
            if (seekId == MKV_ID_ATTACHMENTS.toLong() && seekPos >= 0L) found = segmentDataStart + seekPos
        }
        raf.seek(elEnd)
    }
    return found
}

/**
 * Walks the top-level Matroska elements (seeking over Info/Tracks/Clusters, never reading them) and saves all font
 * attachments. Returns false when the file is not a readable Matroska file so the caller can use the legacy scan.
 */
private fun SubtitleFontManager.extractMkvAttachmentsStructured(videoPath: String, destDir: File, context: Context?): Boolean {
    val videoFile = File(videoPath)
    if (!videoFile.exists() || !videoFile.canRead() || videoFile.length() < 100) return true
    java.io.RandomAccessFile(videoFile, "r").use { raf ->
        val fileLen = raf.length()
        val magic = ByteArray(4)
        raf.readFully(magic)
        if (magic[0] != 0x1A.toByte() || magic[1] != 0x45.toByte() || magic[2] != 0xDF.toByte() || magic[3] != 0xA3.toByte()) {
            return true // not Matroska/WebM: nothing to extract
        }
        raf.seek(4)
        val headerSize = readMkvElementSize(raf)
        if (headerSize < 0L) return false
        raf.seek(raf.filePointer + headerSize)
        val segmentId = readMkvElementId(raf) ?: return false
        if (segmentId != MKV_ID_SEGMENT) return false
        readMkvElementSize(raf).let { if (it == -1L) return false }
        val segmentDataStart = raf.filePointer

        var pos = segmentDataStart
        var attachmentsPos = -1L
        var attachmentsDone = false
        var hops = 0
        while (pos in 0 until fileLen && hops++ < 20000) {
            raf.seek(pos)
            val elementStart = pos
            val id = readMkvElementId(raf) ?: break
            val size = readMkvElementSize(raf)
            if (size == -1L) break
            val dataStart = raf.filePointer
            when (id) {
                MKV_ID_SEEK_HEAD -> if (attachmentsPos < 0L && size > 0L) {
                    attachmentsPos = findAttachmentsInSeekHead(raf, dataStart, size, segmentDataStart)
                }
                MKV_ID_ATTACHMENTS -> {
                    if (size > 0L) saveAttachmentsElement(raf, dataStart, size, destDir, context)
                    attachmentsDone = true
                }
                MKV_ID_CLUSTER -> {
                    // Attachments normally sit before the first Cluster; some muxers put them after the media, in which case the SeekHead knows where.
                    if (attachmentsDone) return true
                    if (attachmentsPos > elementStart) {
                        pos = attachmentsPos
                        attachmentsPos = -1L
                        continue
                    }
                    return true
                }
            }
            if (size < 0L) break // unknown-size element: cannot step over it
            pos = dataStart + size
        }
    }
    return true
}

private fun SubtitleFontManager.saveAttachmentsElement(
    raf: java.io.RandomAccessFile,
    dataStart: Long,
    size: Long,
    destDir: File,
    context: Context?
) {
    val end = dataStart + size
    var pos = dataStart
    var guard = 0
    while (pos < end && guard++ < 4096) {
        raf.seek(pos)
        val elementStart = pos
        val id = readMkvElementId(raf) ?: break
        val elSize = readMkvElementSize(raf)
        if (elSize < 0L) break
        val next = raf.filePointer + elSize
        if (id == MKV_ID_ATTACHED_FILE) {
            // parseAndSaveMkvAttachedFile expects the position of the 2-byte AttachedFile id
            try { parseAndSaveMkvAttachedFile(raf, elementStart, destDir, context) } catch (_: Throwable) {}
        }
        pos = next
    }
}

/** Previous byte-pattern scan of the first 4 MB; only used when the file's top-level structure cannot be read. */
private fun SubtitleFontManager.extractEmbeddedMkvFontsLegacyScan(videoPath: String, destDir: File, context: Context?) {
    try {
        val videoFile = File(videoPath)
        if (!videoFile.exists() || !videoFile.canRead() || videoFile.length() < 100) return

        java.io.RandomAccessFile(videoFile, "r").use { raf ->
            val magic = ByteArray(4)
            raf.readFully(magic)
            // EBML Header 0x1A 0x45 0xDF 0xA3
            if (magic[0] != 0x1A.toByte() || magic[1] != 0x45.toByte() || magic[2] != 0xDF.toByte() || magic[3] != 0xA3.toByte()) {
                return
            }

            val fileLen = raf.length()
            val scanLimit = minOf(fileLen, 4L * 1024L * 1024L) // Matroska headers and font attachments reside in initial header segment
            val bufferSize = 64 * 1024
            val buffer = ByteArray(bufferSize)
            var filePos = 0L

            while (filePos < scanLimit) {
                raf.seek(filePos)
                val bytesRead = raf.read(buffer)
                if (bytesRead <= 8) break

                var i = 0
                while (i < bytesRead - 4) {
                    // AttachedFile element ID in Matroska: 0x61 0xA7
                    if (buffer[i] == 0x61.toByte() && buffer[i + 1] == 0xA7.toByte()) {
                        val elementAbsPos = filePos + i
                        try {
                            parseAndSaveMkvAttachedFile(raf, elementAbsPos, destDir, context)
                        } catch (_: Throwable) {}
                        i += 2
                    } else {
                        i++
                    }
                }
                filePos += (bytesRead - 8)
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Error extracting MKV embedded fonts from $videoPath", t)
    }
}

internal fun SubtitleFontManager.parseAndSaveMkvAttachedFile(raf: java.io.RandomAccessFile, elementPos: Long, destDir: File, context: Context? = null) {
    raf.seek(elementPos + 2) // Skip 0x61 0xA7
    val size = readEbmlVint(raf)
    if (size <= 0 || size > 80L * 1024L * 1024L) return // Guard against corrupt sizes (max 80MB per attachment)

    val endPos = raf.filePointer + size
    var fileName: String? = null
    var fileMimeType: String? = null
    var fontData: ByteArray? = null

    while (raf.filePointer < endPos) {
        val childId = readEbmlId(raf) ?: break
        val childSize = readEbmlVint(raf)
        if (childSize < 0 || raf.filePointer + childSize > endPos + 16) break

        when (childId) {
            0x466E -> { // FileName (UTF-8 string)
                val nameBytes = ByteArray(childSize.toInt())
                raf.readFully(nameBytes)
                fileName = String(nameBytes, java.nio.charset.StandardCharsets.UTF_8).trim()
            }
            0x4660 -> { // FileMimeType (ASCII string)
                val mimeBytes = ByteArray(childSize.toInt())
                raf.readFully(mimeBytes)
                fileMimeType = String(mimeBytes, java.nio.charset.StandardCharsets.US_ASCII).trim()
            }
            0x465C -> { // FileData (Binary font data)
                val nameIsFont = fileName?.let { n -> listOf(".ttf", ".otf", ".ttc", ".woff", ".woff2").any { n.endsWith(it, ignoreCase = true) } } ?: true
                val mimeIsFont = fileMimeType?.let { m ->
                    m.contains("font", ignoreCase = true) || m.contains("truetype", ignoreCase = true) || m.contains("opentype", ignoreCase = true)
                } ?: false
                if ((nameIsFont || mimeIsFont) && childSize in 100..(64L * 1024L * 1024L)) {
                    fontData = ByteArray(childSize.toInt())
                    raf.readFully(fontData)
                } else {
                    raf.skipBytes(childSize.toInt())
                }
            }
            else -> {
                raf.skipBytes(childSize.toInt())
            }
        }
    }

    if (fontData != null && (!fileName.isNullOrBlank() || !fileMimeType.isNullOrBlank())) {
        val validFontExts = listOf(".ttf", ".otf", ".ttc", ".woff", ".woff2")
        val isFont = (fileName != null && validFontExts.any { fileName.endsWith(it, ignoreCase = true) }) ||
                (fileMimeType != null && (fileMimeType.contains("font", ignoreCase = true) ||
                        fileMimeType.contains("truetype", ignoreCase = true) ||
                        fileMimeType.contains("opentype", ignoreCase = true)))

        if (isFont) {
            val targetFileName = fileName?.takeIf { it.isNotBlank() }
                ?: "embedded_font_${System.currentTimeMillis() % 10000}.ttf"
            val outFile = File(destDir, targetFileName)
            if (!outFile.exists() || outFile.length() != fontData.size.toLong()) {
                try {
                    FileOutputStream(outFile).use { it.write(fontData) }
                } catch (_: Throwable) {}
            }

            // Register file name and without extension
            context?.let { markVideoExtractedFont(it, targetFileName) }
            registerVideoEmbeddedFont(targetFileName)
            val withoutExt = targetFileName.substringBeforeLast('.')
            registerVideoEmbeddedFont(withoutExt)

            // Extract TTF/OTF internal font family & full names from binary bytes
            val familyNames = extractFontNamesFromTtfBytes(fontData)
            for (name in familyNames) {
                registerVideoEmbeddedFont(name)
            }
        }
    }
}

internal fun SubtitleFontManager.readEbmlId(raf: java.io.RandomAccessFile): Int? {
    val b0 = raf.read()
    if (b0 == -1) return null
    var id = b0
    val numBytes = when {
        (b0 and 0x80) != 0 -> 1
        (b0 and 0x40) != 0 -> 2
        (b0 and 0x20) != 0 -> 3
        (b0 and 0x10) != 0 -> 4
        else -> 1
    }
    for (k in 1 until numBytes) {
        val b = raf.read()
        if (b == -1) return null
        id = (id shl 8) or (b and 0xFF)
    }
    return id
}

internal fun SubtitleFontManager.readEbmlVint(raf: java.io.RandomAccessFile): Long {
    val b0 = raf.read()
    if (b0 == -1) return -1L
    var mask = 0x80
    var length = 1
    while (length <= 8 && (b0 and mask) == 0) {
        mask = mask shr 1
        length++
    }
    if (length > 8) return -1L
    var value = (b0 and (mask xor 0xFF)).toLong()
    for (i in 1 until length) {
        val b = raf.read()
        if (b == -1) return -1L
        value = (value shl 8) or (b.toLong() and 0xFFL)
    }
    return value
}

/**
 * Parses TrueType / OpenType font table records to extract declared Font Family (Name ID 1)
 * and Full Font Name (Name ID 4).
 */
internal fun SubtitleFontManager.extractFontNamesFromTtfBytesImpl(bytes: ByteArray): List<String> {
    val names = mutableListOf<String>()
    try {
        if (bytes.size < 12) return names
        val buffer = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.BIG_ENDIAN)
        val numTables = buffer.getShort(4).toInt() and 0xFFFF
        if (numTables <= 0 || numTables > 200) return names

        var nameTableOffset = -1
        var nameTableLength = -1
        for (i in 0 until numTables) {
            val recordPos = 12 + i * 16
            if (recordPos + 16 > bytes.size) break
            val tag = buffer.getInt(recordPos)
            // Tag 'name' == 0x6E616D65
            if (tag == 0x6E616D65) {
                nameTableOffset = buffer.getInt(recordPos + 8)
                nameTableLength = buffer.getInt(recordPos + 12)
                break
            }
        }

        if (nameTableOffset in 0 until bytes.size && nameTableLength > 6 && nameTableOffset + nameTableLength <= bytes.size) {
            val count = buffer.getShort(nameTableOffset + 2).toInt() and 0xFFFF
            val stringOffset = buffer.getShort(nameTableOffset + 4).toInt() and 0xFFFF
            val storageOffset = nameTableOffset + stringOffset

            for (i in 0 until count) {
                val nrPos = nameTableOffset + 6 + i * 12
                if (nrPos + 12 > bytes.size) break
                val platformId = buffer.getShort(nrPos).toInt() and 0xFFFF
                val encodingId = buffer.getShort(nrPos + 2).toInt() and 0xFFFF
                val nameId = buffer.getShort(nrPos + 6).toInt() and 0xFFFF
                val length = buffer.getShort(nrPos + 8).toInt() and 0xFFFF
                val strOffset = buffer.getShort(nrPos + 10).toInt() and 0xFFFF

                // nameId 1 = Font Family Name, nameId 4 = Full Font Name, nameId 6 = PostScript Name
                if (nameId == 1 || nameId == 4 || nameId == 6) {
                    val actualPos = storageOffset + strOffset
                    if (actualPos + length <= bytes.size && length > 0) {
                        val str = if (platformId == 0 || platformId == 3 || (platformId == 2 && encodingId == 1)) {
                            String(bytes, actualPos, length, java.nio.charset.StandardCharsets.UTF_16BE)
                        } else {
                            String(bytes, actualPos, length, java.nio.charset.StandardCharsets.UTF_8)
                        }.trim()
                        if (str.isNotBlank() && !names.contains(str)) {
                            names.add(str)
                        }
                    }
                }
            }
        }
    } catch (_: Throwable) {}
    return names
}

/**
 * Reads a TTF/OTF font file and returns its declared font family/full names.
 */
internal fun SubtitleFontManager.extractFontNamesFromTtfFileImpl(file: File): List<String> {
    return try {
        if (file.exists() && file.isFile && file.length() in 100..(30 * 1024 * 1024)) {
            extractFontNamesFromTtfBytes(file.readBytes())
        } else {
            emptyList()
        }
    } catch (_: Throwable) {
        emptyList()
    }
}
