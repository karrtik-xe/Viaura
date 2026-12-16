package io.github.xe

/** One decoded DVD / VobSub sub-picture. [argb] holds [width] * [height] pixels, placed at ([x], [y]) of the DVD screen. */
internal class VobSubFrame(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val argb: IntArray,
    /** Delay (ms) after the packet time at which the picture appears. */
    val startDelayMs: Long,
    /** Delay (ms) after the packet time at which the picture disappears, or -1 when the packet has no stop command. */
    val stopDelayMs: Long
)

/**
 * Plain-Kotlin decoder for the sub-picture packets stored in Matroska `S_VOBSUB` tracks (no Android / Media3 classes,
 * so it can be reused and tested on its own). ExoPlayer has no VobSub decoder: before this class a VobSub track could
 * never be drawn, neither as primary nor as secondary subtitle.
 *
 * Packet layout: u16 size, u16 offset of the control sequence, 2-bit RLE pixel data (top field + bottom field), then the
 * control sequences (display start / stop, palette, alpha, screen area, RLE field offsets).
 * Feature: Media3 Xe Engine. Used by: [ImageSubtitleStore]. Documented in: brain/categories/player-xe-engine.md.
 */
internal object VobSubDecoder {

    /** Palette (16 RGB entries) and screen size taken from the track's CodecPrivate (the text of the .idx file). */
    class Idx(val palette: IntArray, val screenWidth: Int, val screenHeight: Int)

    private val SIZE_REGEX = Regex("(\\d+)\\s*x\\s*(\\d+)", RegexOption.IGNORE_CASE)

    fun parseIdx(text: String?): Idx {
        var w = 720
        var h = 480
        val pal = IntArray(16) { i ->
            val g = i * 17
            (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        if (!text.isNullOrBlank()) {
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.startsWith("size:", ignoreCase = true)) {
                    val m = SIZE_REGEX.find(line)
                    if (m != null) {
                        val pw = m.groupValues[1].toIntOrNull() ?: 0
                        val ph = m.groupValues[2].toIntOrNull() ?: 0
                        if (pw in 16..4096 && ph in 16..4096) {
                            w = pw
                            h = ph
                        }
                    }
                } else if (line.startsWith("palette:", ignoreCase = true)) {
                    val parts = line.substring(8).split(',')
                    var i = 0
                    for (part in parts) {
                        if (i >= 16) break
                        val v = part.trim().toLongOrNull(16)
                        if (v != null) {
                            pal[i] = (0xFF shl 24) or (v.toInt() and 0xFFFFFF)
                            i++
                        }
                    }
                }
            }
        }
        return Idx(pal, w, h)
    }

    private fun u16(d: ByteArray, at: Int): Int = ((d[at].toInt() and 0xFF) shl 8) or (d[at + 1].toInt() and 0xFF)

    private fun delayMs(date: Int): Long = (date.toLong() shl 10) / 90L

    private class Nibbles(private val d: ByteArray, startByte: Int) {
        private var pos = startByte * 2
        private val limit = d.size * 2

        fun next(): Int {
            if (pos >= limit) return -1
            val b = d[pos shr 1].toInt() and 0xFF
            val v = if ((pos and 1) == 0) (b shr 4) else (b and 0x0F)
            pos++
            return v
        }

        fun align() {
            if ((pos and 1) == 1) pos++
        }
    }

    /** Decodes one packet; returns null when it is damaged or carries no picture. */
    fun decode(d: ByteArray, idx: Idx): VobSubFrame? {
        if (d.size < 8) return null
        val dataSize = u16(d, 2)
        if (dataSize < 4 || dataSize >= d.size) return null

        val colorIdx = intArrayOf(0, 1, 2, 3)
        val alpha = intArrayOf(0, 15, 15, 15)
        var x1 = 0
        var x2 = -1
        var y1 = 0
        var y2 = -1
        var off0 = -1
        var off1 = -1
        var startDelay = -1L
        var stopDelay = -1L

        var ctrl = dataSize
        var guard = 0
        while (ctrl + 4 <= d.size && guard++ < 64) {
            val date = u16(d, ctrl)
            val next = u16(d, ctrl + 2)
            var p = ctrl + 4
            var ended = false
            while (p < d.size && !ended) {
                when (d[p].toInt() and 0xFF) {
                    0x00 -> {
                        if (startDelay < 0L) startDelay = delayMs(date)
                        p++
                    }
                    0x01 -> {
                        startDelay = delayMs(date)
                        p++
                    }
                    0x02 -> {
                        stopDelay = delayMs(date)
                        p++
                    }
                    0x03 -> {
                        if (p + 2 >= d.size) return null
                        val b0 = d[p + 1].toInt() and 0xFF
                        val b1 = d[p + 2].toInt() and 0xFF
                        colorIdx[3] = b0 shr 4
                        colorIdx[2] = b0 and 0x0F
                        colorIdx[1] = b1 shr 4
                        colorIdx[0] = b1 and 0x0F
                        p += 3
                    }
                    0x04 -> {
                        if (p + 2 >= d.size) return null
                        val b0 = d[p + 1].toInt() and 0xFF
                        val b1 = d[p + 2].toInt() and 0xFF
                        alpha[3] = b0 shr 4
                        alpha[2] = b0 and 0x0F
                        alpha[1] = b1 shr 4
                        alpha[0] = b1 and 0x0F
                        p += 3
                    }
                    0x05 -> {
                        if (p + 6 >= d.size) return null
                        val b = IntArray(6) { d[p + 1 + it].toInt() and 0xFF }
                        x1 = (b[0] shl 4) or (b[1] shr 4)
                        x2 = ((b[1] and 0x0F) shl 8) or b[2]
                        y1 = (b[3] shl 4) or (b[4] shr 4)
                        y2 = ((b[4] and 0x0F) shl 8) or b[5]
                        p += 7
                    }
                    0x06 -> {
                        if (p + 4 >= d.size) return null
                        off0 = u16(d, p + 1)
                        off1 = u16(d, p + 3)
                        p += 5
                    }
                    else -> ended = true // 0xFF = end of this control sequence (unknown commands end it as well)
                }
            }
            if (next <= ctrl || next >= d.size) break
            ctrl = next
        }

        val w = x2 - x1 + 1
        val h = y2 - y1 + 1
        if (w <= 0 || h <= 0 || w > 2048 || h > 1200 || off0 < 0 || off1 < 0 || off0 >= d.size || off1 >= d.size) return null

        // Some discs fade a picture in with alpha 0 on every colour; show it instead of an invisible picture.
        if (alpha[1] == 0 && alpha[2] == 0 && alpha[3] == 0) {
            alpha[1] = 15
            alpha[2] = 15
            alpha[3] = 15
        }
        val lut = IntArray(4) { c ->
            val rgb = idx.palette[colorIdx[c] and 0x0F] and 0xFFFFFF
            ((alpha[c] * 17) shl 24) or rgb
        }

        val pix = IntArray(w * h)
        decodeField(d, off0, 0, w, h, lut, pix)
        decodeField(d, off1, 1, w, h, lut, pix)
        return VobSubFrame(
            x = x1,
            y = y1,
            width = w,
            height = h,
            argb = pix,
            startDelayMs = if (startDelay < 0L) 0L else startDelay,
            stopDelayMs = stopDelay
        )
    }

    /** One interlaced field: lines [firstLine], [firstLine] + 2, ... run-length coded with 4 / 8 / 12 / 16 bit codes. */
    private fun decodeField(d: ByteArray, startByte: Int, firstLine: Int, w: Int, h: Int, lut: IntArray, out: IntArray) {
        val rd = Nibbles(d, startByte)
        var y = firstLine
        var x = 0
        while (y < h) {
            var v = rd.next()
            if (v < 0) return
            if (v < 4) {
                var n = rd.next()
                if (n < 0) return
                v = (v shl 4) or n
                if (v < 0x10) {
                    n = rd.next()
                    if (n < 0) return
                    v = (v shl 4) or n
                    if (v < 0x40) {
                        n = rd.next()
                        if (n < 0) return
                        v = (v shl 4) or n
                        if (v < 4) v = v or ((w - x) shl 2) // run to the end of the line
                    }
                }
            }
            var len = v shr 2
            if (len > w - x) len = w - x
            val argb = lut[v and 3]
            if ((argb ushr 24) != 0) {
                val base = y * w + x
                for (i in 0 until len) out[base + i] = argb
            }
            x += len
            if (x >= w) {
                x = 0
                y += 2
                rd.align()
            }
        }
    }
}
