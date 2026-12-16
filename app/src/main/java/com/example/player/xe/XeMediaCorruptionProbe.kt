package com.example.player

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.nio.ByteBuffer

private const val PROBE_TAG = "ViauraCorruptionProbe"
private const val MIN_HEALTHY_CONSECUTIVE_FRAMES = 4
private const val PROBE_BUDGET_MS = 650L

/**
 * Probes forward in local/content video files using Android's MediaExtractor to locate the next
 * intact keyframe cluster past corrupted or unreadable frames so ExoPlayer can jump over long
 * damaged sections in one clean hop instead of stalling or buffering repeatedly.
 * Feature: Media3 Xe Engine. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */
internal fun probeNextCleanKeyframeMs(
    context: Context,
    filePath: String,
    fromMs: Long,
    durationMs: Long
): Long? {
    if (filePath.isBlank()) return null
    val lower = filePath.lowercase()
    if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("fd://")) {
        return null
    }
    val deadline = SystemClock.elapsedRealtime() + PROBE_BUDGET_MS
    val extractor = MediaExtractor()
    return try {
        when {
            lower.startsWith("content://") -> extractor.setDataSource(context, Uri.parse(filePath), null)
            lower.startsWith("file://") -> {
                val p = Uri.parse(filePath).path ?: return null
                if (!File(p).isFile) return null
                extractor.setDataSource(p)
            }
            else -> {
                if (!File(filePath).isFile) return null
                extractor.setDataSource(filePath)
            }
        }
        var videoTrack = -1
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("video/", ignoreCase = true)) {
                videoTrack = i
                break
            }
        }
        if (videoTrack < 0) return null
        extractor.selectTrack(videoTrack)

        val buf = ByteBuffer.allocate(64 * 1024)
        val maxUs = if (durationMs > 0L) (durationMs - 100L).coerceAtLeast(fromMs) * 1000L else Long.MAX_VALUE
        val probeOffsetsMs = longArrayOf(
            350L, 900L, 2_000L, 4_500L, 10_000L, 20_000L, 35_000L, 60_000L, 120_000L, 240_000L
        )
        var cursorMs = fromMs.coerceAtLeast(0L)
        for (stepMs in probeOffsetsMs) {
            if (SystemClock.elapsedRealtime() > deadline) break
            val targetMs = cursorMs + stepMs
            val targetUs = targetMs * 1000L
            if (targetUs > maxUs) break
            val candidateUs = verifyCleanSyncCluster(extractor, buf, targetUs)
            if (candidateUs != null && candidateUs > fromMs * 1000L + 150_000L) {
                val cleanMs = (candidateUs / 1000L).coerceAtLeast(fromMs + 250L)
                Log.d(PROBE_TAG, "Found clean keyframe at $cleanMs ms (from $fromMs ms)")
                return cleanMs
            }
            cursorMs = targetMs
        }
        null
    } catch (_: Throwable) {
        null
    } finally {
        try { extractor.release() } catch (_: Throwable) {}
    }
}

private fun verifyCleanSyncCluster(
    extractor: MediaExtractor,
    buf: ByteBuffer,
    targetUs: Long
): Long? {
    return try {
        extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_NEXT_SYNC)
        val firstTime = extractor.sampleTime
        if (firstTime < 0L) return null
        if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) == 0) {
            // Seek landed on non-sync; advance slightly to check if a sync frame immediately follows
            var syncTime = -1L
            for (guard in 0 until 8) {
                if (!extractor.advance()) return null
                val t = extractor.sampleTime
                if (t < 0L) return null
                if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    syncTime = t
                    break
                }
            }
            if (syncTime < 0L) return null
            return if (checkConsecutiveSamples(extractor, buf, syncTime)) syncTime else null
        }
        if (checkConsecutiveSamples(extractor, buf, firstTime)) firstTime else null
    } catch (_: Throwable) {
        null
    }
}

private fun checkConsecutiveSamples(
    extractor: MediaExtractor,
    buf: ByteBuffer,
    startTimeUs: Long
): Boolean {
    var prevTime = startTimeUs - 1L
    for (i in 0 until MIN_HEALTHY_CONSECUTIVE_FRAMES) {
        buf.clear()
        val read = try {
            extractor.readSampleData(buf, 0)
        } catch (_: Throwable) {
            return false
        }
        val t = extractor.sampleTime
        if (read <= 0 || t < 0L || t <= prevTime) return false
        prevTime = t
        if (i < MIN_HEALTHY_CONSECUTIVE_FRAMES - 1 && !extractor.advance()) {
            return false
        }
    }
    return true
}
