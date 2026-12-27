package io.github.xe

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.TrackOutput
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException

/**
 * Wraps the Matroska/WebM extractor so damaged parts of a file never stop playback.
 *
 * When the container parser fails in the middle of a file (corrupted cluster, broken block, truncated tail, unreadable
 * disk sectors of a local file) the wrapper resets the parser, scans forward for the next valid Cluster header and
 * continues from there - the same way xe / ffmpeg resynchronise. The player never sees an error, so there is no
 * buffering spinner, no player restart and no visible hitch beyond the skipped data. Video samples are held back after
 * such a jump until the next key frame so that no half-decoded (green / smeared) picture reaches the screen.
 * Feature: Media3 Xe Engine. Created by: [AssExtractorsFactory]. Documented in: brain/categories/player-xe-engine.md.
 */
@UnstableApi
internal class ResilientMatroskaExtractor(
    private val delegate: Extractor,
    /** Receives the damaged part of the timeline (start ms, end ms) once the next clean key frame has been found. */
    private val onDamagedRange: ((Long, Long) -> Unit)? = null
) : Extractor {

    private class Gate {
        @Volatile var active = false
        @Volatile var dropped = 0
        /** Time (us) of the last video sample delivered before the damage, or C.TIME_UNSET. */
        @Volatile var lastVideoUs = C.TIME_UNSET
        /** Start (us) of the current damaged part: set when a resync begins, consumed by the next key frame. */
        @Volatile var gapFromUs = C.TIME_UNSET
    }

    private val gate = Gate()
    @Volatile private var tracksReady = false
    @Volatile private var seenSample = false
    private var needScan = false
    private var lastResyncTarget = -1L
    private var tailRewindCount = 0
    private var resyncCount = 0

    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun init(output: ExtractorOutput) {
        delegate.init(GuardedOutput(output))
    }

    override fun seek(position: Long, timeUs: Long) {
        // A normal (player) seek always lands on a cluster boundary taken from the cues.
        needScan = false
        gate.active = false
        gate.gapFromUs = C.TIME_UNSET
        gate.lastVideoUs = timeUs
        if (position == 0L && timeUs == 0L) {
            lastResyncTarget = -1L
        }
        delegate.seek(position, timeUs)
    }

    override fun release() {
        delegate.release()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (needScan) {
            val found = try {
                scanToNextCluster(input)
            } catch (_: EOFException) {
                false
            }
            needScan = false
            if (!found) return Extractor.RESULT_END_OF_INPUT
            gate.dropped = 0
            gate.gapFromUs = gate.lastVideoUs
            gate.active = true
        }
        try {
            return delegate.read(input, seekPosition)
        } catch (e: ParserException) {
            return recover(input, seekPosition, e)
        } catch (e: EOFException) {
            return recover(input, seekPosition, e)
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: IOException) {
            if (tracksReady && isLocalDiskReadFailure(e)) return skipUnreadableBytes(input, seekPosition, e)
            throw e
        } catch (e: RuntimeException) {
            return recover(input, seekPosition, e)
        }
    }

    private fun recover(input: ExtractorInput, seekPosition: PositionHolder, e: Exception): Int {
        // SeekHead -> Cues near a corrupted/oversized file tail can throw before any Cluster is read, leaving
        // input.position at the tail of the file. Rewind once near the start so Cluster 0 is scanned linearly
        // instead of scanning forward from the tail straight into RESULT_END_OF_INPUT at 0:00.
        if (!seenSample && input.position > 4L * 1024L * 1024L && tailRewindCount == 0 && tracksReady) {
            tailRewindCount++
            lastResyncTarget = -1L
            resyncCount++
            Log.w(TAG, "Container damage near tail (${input.position}) before first sample; rewinding to scan Cluster 0")
            try { delegate.seek(TAIL_REWIND_BYTE, C.TIME_UNSET) } catch (_: Throwable) {}
            needScan = true
            seekPosition.position = TAIL_REWIND_BYTE
            return Extractor.RESULT_SEEK
        }
        if (!tracksReady) throw e
        resyncCount++
        Log.w(TAG, "Damaged container data near byte ${input.position} (${e.javaClass.simpleName}); resync #$resyncCount")
        try { delegate.seek(input.position, C.TIME_UNSET) } catch (_: Throwable) {}
        needScan = true
        return Extractor.RESULT_CONTINUE
    }

    /** Unreadable sectors: reopen the file a little further on; the next read() then scans for a cluster. */
    private fun skipUnreadableBytes(input: ExtractorInput, seekPosition: PositionHolder, e: IOException): Int {
        val target = input.position + IO_SKIP_BYTES
        val length = input.length
        if (length != C.LENGTH_UNSET.toLong() && target >= length) return Extractor.RESULT_END_OF_INPUT
        resyncCount++
        Log.w(TAG, "Unreadable data at byte ${input.position} (${e.message}); skipping to $target")
        try { delegate.seek(target, C.TIME_UNSET) } catch (_: Throwable) {}
        needScan = true
        seekPosition.position = target
        return Extractor.RESULT_SEEK
    }

    private fun isLocalDiskReadFailure(e: IOException): Boolean {
        var t: Throwable? = e
        var depth = 0
        while (t != null && depth < 6) {
            if (t is android.system.ErrnoException && t.errno == android.system.OsConstants.EIO) return true
            val next = t.cause
            t = if (next === t) null else next
            depth++
        }
        return false
    }

    /**
     * Moves the read position of [input] to the start of the next plausible Cluster (ID 1F 43 B6 75 + valid size +
     * a typical first child). Returns false when the end of the data is reached without finding one.
     */
    private fun scanToNextCluster(input: ExtractorInput): Boolean {
        val want = SCAN_CHUNK + 16
        val buf = ByteArray(want)
        while (true) {
            input.resetPeekPosition()
            var got = 0
            while (got < want) {
                val n = input.peek(buf, got, want - got)
                if (n == C.RESULT_END_OF_INPUT) break
                got += n
            }
            val atEnd = got < want
            if (got < 12) return false
            val windowStart = input.position
            val lastStart = if (atEnd) got - 12 else got - 24
            var i = 0
            while (i <= lastStart) {
                if (buf[i] == B0 && buf[i + 1] == B1 && buf[i + 2] == B2 && buf[i + 3] == B3 &&
                    windowStart + i > lastResyncTarget && looksLikeCluster(buf, i, got)
                ) {
                    input.skipFully(i)
                    lastResyncTarget = windowStart + i
                    Log.w(TAG, "Resynced to cluster at byte $lastResyncTarget")
                    return true
                }
                i++
            }
            if (atEnd) return false
            input.skipFully(lastStart + 1)
        }
    }

    private fun looksLikeCluster(b: ByteArray, at: Int, limit: Int): Boolean {
        val first = b[at + 4].toInt() and 0xFF
        if (first == 0) return false
        val len = Integer.numberOfLeadingZeros(first) - 24 + 1
        if (len < 1 || len > 8) return false
        if (at + 4 + len + 1 >= limit) return false
        var value = (first and (0xFF shr len)).toLong()
        var allOnes = value == (0xFF shr len).toLong()
        for (k in 1 until len) {
            val v = b[at + 4 + k].toInt() and 0xFF
            value = (value shl 8) or v.toLong()
            if (v != 0xFF) allOnes = false
        }
        if (!allOnes && (value <= 0L || value > MAX_CLUSTER_BYTES)) return false
        val child = b[at + 4 + len].toInt() and 0xFF
        return child == 0xE7 || child == 0xEC || child == 0xBF || child == 0xA7
    }

    private inner class GuardedOutput(private val out: ExtractorOutput) : ExtractorOutput by out {
        override fun track(id: Int, type: Int): TrackOutput {
            val t = out.track(id, type)
            return when (type) {
                C.TRACK_TYPE_VIDEO -> KeyframeGateTrackOutput(t, gate, onDamagedRange) { seenSample = true }
                C.TRACK_TYPE_AUDIO -> SampleSeenTrackOutput(t) { seenSample = true }
                else -> t
            }
        }

        override fun endTracks() {
            tracksReady = true
            out.endTracks()
        }
    }

    private class SampleSeenTrackOutput(
        private val d: TrackOutput,
        private val onSample: () -> Unit
    ) : TrackOutput by d {
        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?
        ) {
            onSample()
            d.sampleMetadata(timeUs, flags, size, offset, cryptoData)
        }
    }

    /** After a resync, video samples are dropped until a key frame arrives (bounded, so a bad flag can never mute video). */
    private class KeyframeGateTrackOutput(
        private val d: TrackOutput,
        private val gate: Gate,
        private val onDamagedRange: ((Long, Long) -> Unit)?,
        private val onSample: () -> Unit = {}
    ) : TrackOutput {
        private val d: TrackOutput,
        private val gate: Gate,
        private val onDamagedRange: ((Long, Long) -> Unit)?
    ) : TrackOutput {
        private var buf = ByteArray(64 * 1024)
        private var len = 0

        private fun ensure(extra: Int) {
            if (len + extra > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + extra))
        }

        private fun flushAndOpen() {
            gate.active = false
            if (len > 0) d.sampleData(ParsableByteArray(buf, len), len, TrackOutput.SAMPLE_DATA_PART_MAIN)
            len = 0
        }

        /** The picture between [fromUs] and [toUs] is lost: tell the player so it can jump over it in one step. */
        private fun reportGap(fromUs: Long, toUs: Long) {
            val listener = onDamagedRange ?: return
            if (fromUs == C.TIME_UNSET || toUs == C.TIME_UNSET || toUs - fromUs < MIN_GAP_US) return
            try {
                listener(fromUs / 1000L, toUs / 1000L)
            } catch (_: Throwable) {
            }
        }

        override fun format(format: Format) = d.format(format)

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            if (!gate.active) return d.sampleData(input, length, allowEndOfInput, sampleDataPart)
            if (sampleDataPart != TrackOutput.SAMPLE_DATA_PART_MAIN) {
                flushAndOpen()
                return d.sampleData(input, length, allowEndOfInput, sampleDataPart)
            }
            ensure(length)
            val n = input.read(buf, len, length)
            if (n == C.RESULT_END_OF_INPUT) {
                if (allowEndOfInput) return n
                throw EOFException()
            }
            len += n
            return n
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            if (!gate.active) {
                d.sampleData(data, length, sampleDataPart)
                return
            }
            if (sampleDataPart != TrackOutput.SAMPLE_DATA_PART_MAIN) {
                flushAndOpen()
                d.sampleData(data, length, sampleDataPart)
                return
            }
            ensure(length)
            data.readBytes(buf, len, length)
            len += length
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?
        ) {
            if (!gate.active) {
                onSample()
                gate.lastVideoUs = timeUs
                d.sampleMetadata(timeUs, flags, size, offset, cryptoData)
                return
            }
            val key = (flags and C.BUFFER_FLAG_KEY_FRAME) != 0
            gate.dropped++
            if (key || gate.dropped > MAX_GATED_SAMPLES) {
                val from = gate.gapFromUs
                gate.gapFromUs = C.TIME_UNSET
                flushAndOpen()
                d.sampleMetadata(timeUs, flags, size, offset, cryptoData)
                gate.lastVideoUs = timeUs
                reportGap(from, timeUs)
            } else {
                len = 0
            }
        }
    }

    private companion object {
        private const val TAG = "xeresync"
        private const val SCAN_CHUNK = 64 * 1024
        private const val IO_SKIP_BYTES = 256L * 1024L
        private const val TAIL_REWIND_BYTE = 4096L
        private const val MAX_CLUSTER_BYTES = 512L * 1024L * 1024L
        private const val MAX_GATED_SAMPLES = 400
        /** Shorter holes are normal frame spacing / a single dropped frame and are left to the player. */
        private const val MIN_GAP_US = 700_000L
        private const val B0: Byte = 0x1F
        private const val B1: Byte = 0x43
        private const val B2: Byte = 0xB6.toByte()
        private const val B3: Byte = 0x75
    }
}
