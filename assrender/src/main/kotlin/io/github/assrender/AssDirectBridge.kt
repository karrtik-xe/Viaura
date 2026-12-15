package io.github.assrender

import android.graphics.Bitmap
import androidx.annotation.Keep

/**
 * JNI bridge for the direct libass pipeline (no FFmpeg).
 * Subtitle data is fed directly from ExoPlayer's extraction.
 */
@Keep
object AssDirectBridge {

    init {
        System.loadLibrary("assrender")
    }

    /** Initialize libass context. Returns handle or 0 on failure. */
    external fun nativeInit(width: Int, height: Int, fontScale: Float): Long

    /** Load ASS header (codec private data from Format.initializationData). */
    external fun nativeLoadHeader(handle: Long, headerData: ByteArray): Int

    /** Add a font attachment. */
    external fun nativeAddFont(handle: Long, name: String?, fontData: ByteArray)

    /** Process a subtitle chunk (dialogue line with timing). */
    external fun nativeProcessChunk(handle: Long, data: ByteArray, startMs: Long, durationMs: Long)

    /** Process raw ASS data (full dialogue lines with embedded timing). */
    external fun nativeProcessData(handle: Long, data: ByteArray)

    /**
     * Render subtitle frame at given time.
     * Returns 2 if unchanged, 1 if updated with content, 0 if cleared to blank.
     */
    external fun nativeRenderFrame(handle: Long, timeMs: Long, bitmap: Bitmap): Int

    /** Render subtitle frame at given time. Returns true if content rendered. */
    external fun nativeRender(handle: Long, timeMs: Long, bitmap: Bitmap): Boolean

    /** Flush all events (on seek or track change). */
    external fun nativeFlush(handle: Long)

    /** Load a complete ASS/SSA script from memory. Returns 0 on success. */
    external fun nativeLoadScript(handle: Long, scriptData: ByteArray): Int

    /** Update font scale multiplier at runtime. */
    external fun nativeSetFontScale(handle: Long, fontScale: Float)

    /** Update vertical line position (0 = bottom, 100 = top). */
    external fun nativeSetLinePosition(handle: Long, linePosition: Double)

    /** Update output frame dimensions at runtime. */
    external fun nativeSetFrameSize(handle: Long, width: Int, height: Int)

    /** Apply live style override to libass in memory without reloading script. */
    external fun nativeSetStyleOverride(
        handle: Long,
        overrideEnabled: Boolean,
        fontName: String,
        fontSize: Float,
        bold: Boolean,
        italic: Boolean,
        underline: Boolean,
        alignment: Int,
        borderStyle: Int,
        outline: Float,
        shadow: Float,
        spacing: Float,
        primaryColor: Int,
        outlineColor: Int,
        backColor: Int
    )

    /** Reload libass / fontconfig fonts after installing downloaded or locale fonts. */
    external fun nativeReloadFonts(handle: Long)

    /** Destroy context and free resources. */
    external fun nativeDestroy(handle: Long)
}
