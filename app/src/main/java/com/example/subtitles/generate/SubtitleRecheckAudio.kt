package com.example.subtitles.generate

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 16 kHz mono 16-bit scratch audio kept on disk during the first pass, so the re-check passes
 * never open or decode the video again.
 * Feature: Generate Subtitles (On-Device ASR). Entry point: TinyAsrSubtitleGenerator.
 */
class SubtitleRecheckAudio(private val file: File) {
    private val access = RandomAccessFile(file, "rw").apply { setLength(0L) }
    private var appendSample = 0L

    /** False once a write fails (for example storage full): the re-check passes are then skipped. */
    var isUsable = true
        private set

    fun append(samples: FloatArray, count: Int) {
        writeAt(appendSample, samples, count)
        appendSample += count
    }

    fun writeAt(sampleIndex: Long, samples: FloatArray, count: Int = samples.size) {
        if (!isUsable || count <= 0) return
        try {
            val bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) bytes.putShort((samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            access.seek(sampleIndex * 2L)
            access.write(bytes.array())
        } catch (_: Throwable) {
            isUsable = false
        }
    }

    fun read(startMs: Long, endMs: Long): FloatArray {
        if (!isUsable) return FloatArray(0)
        return try {
            val from = (startMs.coerceAtLeast(0L) * 16L * 2L).coerceAtMost(access.length())
            val to = (endMs.coerceAtLeast(0L) * 16L * 2L).coerceIn(from, access.length())
            val bytes = ByteArray((to - from).toInt())
            access.seek(from)
            access.readFully(bytes)
            val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            FloatArray(shorts.remaining()) { shorts.get(it) / 32768f }
        } catch (_: Throwable) {
            FloatArray(0)
        }
    }

    fun delete() {
        try { access.close() } catch (_: Throwable) {}
        file.delete()
    }
}
