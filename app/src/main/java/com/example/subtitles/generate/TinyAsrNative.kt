package com.example.subtitles.generate

/**
 * JNI bindings for the native tinyasr & tinylid static library (libtinyasr_jni.so).
 * Feature: Generate Subtitles (On-Device ASR). Entry point: TinyAsrSubtitleGenerator.
 * Documented in: brain/categories/subtitles.md.
 */
object TinyAsrNative {
    @Volatile
    private var loaded: Boolean = false

    @Volatile
    var loadError: String? = null
        private set

    init {
        loaded = try {
            System.loadLibrary("tinyasr_jni")
            true
        } catch (t: Throwable) {
            loadError = t.message ?: t::class.java.simpleName
            false
        }
    }

    val isAvailable: Boolean
        get() = loaded

    @JvmStatic external fun nativeVersion(): Int
    @JvmStatic external fun nativeLoad(asrPath: String, vadPath: String, paraPath: String?): Long
    @JvmStatic external fun nativeFree(handle: Long)
    @JvmStatic external fun nativeModelLangs(handle: Long): Array<String>

    @JvmStatic external fun nativeFileNew(
        modelHandle: Long,
        lang: String,
        beam: Int,
        contextTitle: String?,
        contextNames: String? = null
    ): Long

    @JvmStatic external fun nativeFilePush(
        fileHandle: Long,
        pcm: FloatArray,
        offset: Int,
        length: Int
    ): String?

    @JvmStatic external fun nativeFileFinish(fileHandle: Long): String?
    @JvmStatic external fun nativeFileProgress(fileHandle: Long): Float
    @JvmStatic external fun nativeFileFree(fileHandle: Long)

    @JvmStatic external fun nativeLidLoad(lidPath: String, vadPath: String?): Long
    @JvmStatic external fun nativeLidDetect(
        lidHandle: Long,
        pcm: FloatArray,
        candidatesCsv: String
    ): String?
    @JvmStatic external fun nativeLidFree(lidHandle: Long)

    fun safeVersion(): Int = if (loaded) {
        try { nativeVersion() } catch (_: Throwable) { 10 }
    } else {
        10
    }
}
