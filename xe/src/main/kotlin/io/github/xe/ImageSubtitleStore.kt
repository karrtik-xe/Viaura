package io.github.xe

import android.graphics.Bitmap
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.pgs.PgsParser
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentSkipListMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Keeps the raw packets of every embedded image subtitle track (PGS / VobSub) of a Matroska file while the extractor
 * reads it ([AssTrackOutput] feeds it), and decodes the packet that belongs to a playback position on demand.
 *
 * ExoPlayer can run only ONE text track at a time, and it cannot decode VobSub at all. A secondary image subtitle used
 * to depend on that single slot, so it vanished whenever the primary subtitle still needed the slot (and VobSub never
 * appeared). Because this store is independent of ExoPlayer's track selection, any number of image tracks can be
 * drawn at once, each in its own place (primary bottom, secondary top).
 * Feature: Media3 Xe Engine. Created by: [AssHandler.imageSubs]. Documented in: brain/categories/player-xe-engine.md.
 */
@OptIn(UnstableApi::class)
class ImageSubtitleStore {

    private class Cached(
        val data: ByteArray,
        val endMs: Long,
        val cues: List<Cue>
    )

    private class TrackData(val isVobSub: Boolean, val idx: VobSubDecoder.Idx?) {
        val samples = ConcurrentSkipListMap<Long, ByteArray>()
        @Volatile var cached: Cached? = null
        @Volatile var cachedStartMs: Long = Long.MIN_VALUE
    }

    private val tracks = ConcurrentHashMap<Int, TrackData>()
    private val totalBytes = AtomicLong(0L)

    fun isImageMime(mime: String?): Boolean = mime == MimeTypes.APPLICATION_PGS || mime == MIME_VOBSUB

    /** Called when the extractor announces a track; [number] is the Matroska track number (the ExoPlayer Format.id). */
    fun registerTrack(number: Int, format: Format) {
        val mime = format.sampleMimeType
        if (!isImageMime(mime)) return
        val vob = mime == MIME_VOBSUB
        val idx = if (vob) {
            val text = format.initializationData.firstOrNull()?.let { String(it, Charsets.UTF_8) }
            VobSubDecoder.parseIdx(text)
        } else null
        val old = tracks.put(number, TrackData(vob, idx))
        if (old != null) {
            for (v in old.samples.values) totalBytes.addAndGet(-v.size.toLong())
        }
    }

    fun hasTrack(number: Int): Boolean = tracks.containsKey(number)

    fun isVobSub(number: Int): Boolean = tracks[number]?.isVobSub == true

    /** Called on the loader thread for every packet of a registered image track. */
    fun onSample(number: Int, timeUs: Long, data: ByteArray) {
        val t = tracks[number] ?: return
        if (data.isEmpty()) return
        val startMs = (timeUs + 500L) / 1000L
        val old = t.samples.put(startMs, data)
        if (old != null) totalBytes.addAndGet(-old.size.toLong())
        if (totalBytes.addAndGet(data.size.toLong()) > MAX_BYTES) trim(t, startMs)
    }

    /** Memory guard: drops the packets that are the farthest away from the newest one. */
    private fun trim(t: TrackData, newestMs: Long) {
        var guard = 0
        while (totalBytes.get() > MAX_BYTES * 3 / 4 && guard++ < 4096) {
            val first = t.samples.firstEntry()
            val last = t.samples.lastEntry()
            if (first == null || last == null) break
            val victim = if (kotlin.math.abs(first.key - newestMs) >= kotlin.math.abs(last.key - newestMs)) first else last
            if (t.samples.remove(victim.key, victim.value)) totalBytes.addAndGet(-victim.value.size.toLong())
        }
    }

    /** The cues that are on screen of track [number] at [positionMs] (a shared empty list when nothing is shown). */
    fun cuesAt(number: Int, positionMs: Long): List<Cue> {
        val t = tracks[number] ?: return emptyList()
        val entry = t.samples.floorEntry(positionMs) ?: return emptyList()
        val startMs = entry.key
        val data = entry.value
        var c = t.cached
        if (c == null || t.cachedStartMs != startMs || c.data !== data) {
            c = decode(t, startMs, data)
            t.cached = c
            t.cachedStartMs = startMs
        }
        if (c.cues.isEmpty() || positionMs >= c.endMs) return emptyList()
        // A newer packet (even a "clear" packet) replaces this one.
        val nextStart = t.samples.higherKey(startMs)
        if (nextStart != null && positionMs >= nextStart) return emptyList()
        return c.cues
    }

    fun clear() {
        tracks.clear()
        totalBytes.set(0L)
    }

    private fun decode(t: TrackData, startMs: Long, data: ByteArray): Cached {
        return try {
            if (t.isVobSub) decodeVobSub(t, startMs, data) else decodePgs(startMs, data)
        } catch (_: Throwable) {
            Cached(data, startMs, emptyList())
        }
    }

    private fun decodePgs(startMs: Long, data: ByteArray): Cached {
        val cues = ArrayList<Cue>()
        PgsParser().parse(data, 0, data.size, SubtitleParser.OutputOptions.allCues()) { cwt ->
            cues.addAll(cwt.cues)
        }
        return Cached(data, startMs + PGS_MAX_MS, if (cues.isEmpty()) emptyList() else cues)
    }

    private fun decodeVobSub(t: TrackData, startMs: Long, data: ByteArray): Cached {
        val idx = t.idx ?: VobSubDecoder.parseIdx(null)
        val f = VobSubDecoder.decode(data, idx) ?: return Cached(data, startMs, emptyList())
        val sw = idx.screenWidth.toFloat().coerceAtLeast(1f)
        var shInt = idx.screenHeight
        if (f.y + f.height > shInt) shInt = if (f.y + f.height <= 576) 576 else f.y + f.height
        val sh = shInt.toFloat()
        val bmp = Bitmap.createBitmap(f.argb, f.width, f.height, Bitmap.Config.ARGB_8888)
        val cue = Cue.Builder()
            .setBitmap(bmp)
            .setPosition((f.x / sw).coerceIn(0f, 1f))
            .setPositionAnchor(Cue.ANCHOR_TYPE_START)
            .setLine((f.y / sh).coerceIn(0f, 1f), Cue.LINE_TYPE_FRACTION)
            .setLineAnchor(Cue.ANCHOR_TYPE_START)
            .setSize((f.width / sw).coerceIn(0.01f, 1f))
            .setBitmapHeight((f.height / sh).coerceIn(0.01f, 1f))
            .build()
        val showFrom = startMs + f.startDelayMs
        val end = if (f.stopDelayMs >= 0L) startMs + f.stopDelayMs else startMs + VOBSUB_DEFAULT_MS
        // The picture only counts once its start delay has passed; the delay is normally 0.
        return Cached(data, end.coerceAtLeast(showFrom + 1L), listOf(cue))
    }

    private companion object {
        private const val MIME_VOBSUB = "application/vobsub"
        private const val MAX_BYTES = 96L * 1024L * 1024L
        private const val PGS_MAX_MS = 60_000L
        private const val VOBSUB_DEFAULT_MS = 5_000L
    }
}
