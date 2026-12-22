package com.example.util.media

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import java.util.Locale

/**
 * Keeps provider streams that this phone's hardware decoders cannot decode in real time (for example a 4K link on a
 * 1080p-class chip) behind the ones it can, so playback starts with the best quality that plays smoothly instead of
 * freezing on the heaviest one. The heavy streams stay in the list as the last alternatives.
 * Feature: Media Providers playback. Entry point: MediaPlayback.resolve (providers/playback/PluginStreamResolver.kt).
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */
internal object DeviceQualityCap {
    private val HEIGHTS = intArrayOf(4320, 2160, 1440, 1080, 720, 480)
    private val SIZE_PAIR = Regex("(\\d{3,4})\\s*[x×]\\s*(\\d{3,4})")
    private val HEIGHT_P = Regex("(\\d{3,4})\\s*[pP]\\b")
    private val PLAIN_NUMBER = Regex("^\\d{3,4}$")

    private val lock = Any()
    private var computed = false
    private var cachedMaxHeight: Int? = null

    /** The tallest picture (in lines, 16:9, 30 fps) a hardware H.264 / HEVC decoder of this phone reports; null = unknown. */
    fun maxDecodableHeight(): Int? = synchronized(lock) {
        if (!computed) {
            cachedMaxHeight = try { queryMaxHeight() } catch (_: Throwable) { null }
            computed = true
        }
        cachedMaxHeight
    }

    /** Non-blocking fast cache read for Main thread playback startup; returns null if not yet computed. */
    fun peekMaxDecodableHeight(): Int? = synchronized(lock) {
        if (computed) cachedMaxHeight else null
    }

    private fun isHardware(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= 29) return info.isHardwareAccelerated && !info.isSoftwareOnly
        val n = info.name.lowercase(Locale.US)
        return !(n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.startsWith("c2.google.") || n.contains(".sw."))
    }

    private fun queryMaxHeight(): Int? {
        var best = 0
        for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
            if (info.isEncoder || !isHardware(info)) continue
            for (mime in arrayOf("video/avc", "video/hevc")) {
                if (info.supportedTypes.none { it.equals(mime, ignoreCase = true) }) continue
                try {
                    val vc = info.getCapabilitiesForType(mime).videoCapabilities ?: continue
                    for (h in HEIGHTS) {
                        if (h <= best) break
                        val w = (h * 16 / 9) and 1.inv()
                        if (vc.areSizeAndRateSupported(w, h, 30.0)) { best = h; break }
                    }
                } catch (_: Throwable) {}
            }
        }
        return best.takeIf { it > 0 }
    }

    /** Height in lines named by the stream's quality label (or server name), or null when none is named. */
    fun heightOf(s: MediaStream): Int? {
        fun parse(text: String?): Int? {
            val t = text?.trim()?.lowercase(Locale.US).orEmpty()
            if (t.isEmpty()) return null
            SIZE_PAIR.find(t)?.let { return minOf(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            HEIGHT_P.find(t)?.let { return it.groupValues[1].toInt() }
            if (PLAIN_NUMBER.matches(t)) return t.toInt()
            return when {
                t.contains("8k") -> 4320
                t.contains("4k") || t.contains("uhd") -> 2160
                t.contains("2k") -> 1440
                else -> null
            }
        }
        return parse(s.quality) ?: parse(s.server)
    }

    /**
     * Splits [streams] (order kept) into the ones this phone can decode and the ones beyond it. When the phone's limit is
     * unknown, no stream names a height, or every stream is beyond it, nothing is held back (first = all, second = empty).
     */
    fun split(streams: List<MediaStream>): Pair<List<MediaStream>, List<MediaStream>> {
        val cap = maxDecodableHeight() ?: return streams to emptyList()
        val fit = ArrayList<MediaStream>()
        val beyond = ArrayList<MediaStream>()
        for (s in streams) {
            val h = heightOf(s)
            if (h != null && h > cap) beyond.add(s) else fit.add(s)
        }
        return if (fit.isEmpty()) streams to emptyList() else fit to beyond
    }
}
