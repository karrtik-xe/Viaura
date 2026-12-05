package com.example.util

/**
 * Reads what the encoder wrote about itself into the first video frame (the x264 / x265 "user data unregistered" SEI message):
 * the writing library ("x265 3.3+2-gbe2d82093:[Windows][GCC 9.2.0][64 bit] 10bit") and the encoding settings. Same source
 * MediaInfo uses for its "Writing library" and "Encoding settings" rows. Nothing is invented: files without that SEI give null.
 */
internal object MkvEncoderSeiParser {

    data class EncoderInfo(val library: String, val settings: String)

    fun parseVideo(codecId: String, codecPrivate: ByteArray, frame: ByteArray): EncoderInfo? {
        val hevc = codecId.contains("HEVC", ignoreCase = true)
        val lengthSize = nalLengthSize(hevc, codecPrivate)
        var pos = 0
        while (pos + lengthSize < frame.size) {
            var nalSize = 0L
            for (i in 0 until lengthSize) nalSize = (nalSize shl 8) or (frame[pos + i].toLong() and 0xFF)
            pos += lengthSize
            if (nalSize <= 1L || pos + nalSize > frame.size) break
            val header = frame[pos].toInt() and 0xFF
            val isSei = if (hevc) ((header shr 1) and 0x3F) == 39 else (header and 0x1F) == 6
            if (isSei) {
                val bodyStart = pos + (if (hevc) 2 else 1)
                val bodyEnd = pos + nalSize.toInt()
                if (bodyStart < bodyEnd) {
                    val text = userDataText(removeEmulationPrevention(frame, bodyStart, bodyEnd))
                    if (text != null) {
                        val info = describe(text)
                        if (info != null) return info
                    }
                }
            }
            pos += nalSize.toInt()
        }
        return null
    }

    /** Samples per Opus packet (48 kHz) from the TOC byte of the packet; 0 when it cannot be read. */
    fun opusSamplesPerPacket(packet: ByteArray): Int {
        if (packet.isEmpty()) return 0
        val toc = packet[0].toInt() and 0xFF
        val config = toc shr 3
        val frameSamples = when {
            config < 12 -> intArrayOf(480, 960, 1920, 2880)[config % 4]
            config < 16 -> intArrayOf(480, 960)[config % 2]
            else -> intArrayOf(120, 240, 480, 960)[config % 4]
        }
        val frames = when (toc and 0x03) {
            0 -> 1
            1, 2 -> 2
            else -> if (packet.size > 1) (packet[1].toInt() and 0x3F) else 0
        }
        return frameSamples * frames
    }

    private fun nalLengthSize(hevc: Boolean, codecPrivate: ByteArray): Int {
        val index = if (hevc) 21 else 4
        if (codecPrivate.size <= index) return 4
        return ((codecPrivate[index].toInt() and 0x03) + 1).coerceIn(1, 4)
    }

    private fun removeEmulationPrevention(data: ByteArray, start: Int, end: Int): ByteArray {
        val out = ByteArray(end - start)
        var n = 0
        var zeros = 0
        for (i in start until end) {
            val b = data[i].toInt() and 0xFF
            if (zeros >= 2 && b == 3) {
                zeros = 0
                continue
            }
            out[n++] = data[i]
            zeros = if (b == 0) zeros + 1 else 0
        }
        return out.copyOf(n)
    }

    /** First "user data unregistered" (type 5) message of the SEI NAL as text, without its 16-byte UUID. */
    private fun userDataText(sei: ByteArray): String? {
        var p = 0
        while (p + 2 < sei.size) {
            var type = 0
            while (p < sei.size && (sei[p].toInt() and 0xFF) == 0xFF) { type += 255; p++ }
            if (p >= sei.size) return null
            type += sei[p++].toInt() and 0xFF
            var size = 0
            while (p < sei.size && (sei[p].toInt() and 0xFF) == 0xFF) { size += 255; p++ }
            if (p >= sei.size) return null
            size += sei[p++].toInt() and 0xFF
            if (size < 0 || p + size > sei.size) return null
            if (type == 5 && size > 16) {
                val raw = String(sei, p + 16, size - 16, Charsets.ISO_8859_1)
                return raw.trimEnd('\u0000', ' ', '\n', '\r')
            }
            p += size
        }
        return null
    }

    private fun describe(text: String): EncoderInfo? {
        val library = when {
            text.startsWith("x265") -> Regex("^x265 \\(build \\d+\\) - (.*?) - H\\.265").find(text)?.groupValues?.get(1)?.let { "x265 $it" }
            text.startsWith("x264") -> Regex("^x264 - (core .*?) - H\\.264").find(text)?.groupValues?.get(1)?.let { "x264 $it" }
            else -> null
        }
        val optionsAt = text.indexOf("options: ")
        val settings = if (optionsAt >= 0) {
            text.substring(optionsAt + "options: ".length).trim().split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" / ")
        } else ""
        if (library.isNullOrBlank() && settings.isBlank()) return null
        return EncoderInfo(library.orEmpty(), settings)
    }
}
