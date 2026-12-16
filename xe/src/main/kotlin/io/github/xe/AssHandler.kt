package io.github.xe

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.system.Os
import android.util.Log
import androidx.media3.common.Format
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates the ASS subtitle pipeline:
 * - Receives raw ASS data from [AssTrackOutput] (header + dialogue chunks) or full external ASS scripts
 * - Feeds data to libass via [AssDirectBridge]
 * - Renders subtitle bitmaps synced to playback time (with delay, scale, position, visibility)
 * - Manages the [SubtitleOverlayView] display
 */
class AssHandler(
    private val context: Context,
    val overlayView: SubtitleOverlayView,
    private val videoWidth: Int = 1920,
    private val videoHeight: Int = 1080
) {
    /** Called when the first ASS track is detected — use to hide ExoPlayer subtitles */
    var onAssTrackDetected: (() -> Unit)? = null

    /** Raw packets of embedded image subtitles (PGS / VobSub), independent of ExoPlayer's single text-track slot. */
    val imageSubs = ImageSubtitleStore()

    /**
     * Called (on the loader thread) when the Matroska reader jumped over damaged data: [startMs]..[endMs] is the part of
     * the timeline that has no playable video. The player skips it in one jump before playback reaches it.
     */
    @Volatile var damagedRangeListener: ((startMs: Long, endMs: Long) -> Unit)? = null

    private val nativeLock = Any()
    private val extraFontDirs = CopyOnWriteArrayList<String>()

    init {
        Thread({
            setupFontconfig()
        }, "ViauraFontconfigInit").apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        private const val TAG = "xeass"
        private const val MAX_IN_MEMORY_FONT_BYTES = 24L * 1024L * 1024L
        private val fontconfigEnvLock = Any()
        @Volatile private var fontconfigReady = false
        @Volatile private var fontconfigEnvSet = false
        @Volatile private var fontconfigDirsSnapshot: List<String>? = null
    }

    @Volatile private var nativeHandle: Long = 0L
    private val renderBitmaps = arrayOfNulls<Bitmap>(2)
    private var bitmapWriteIdx = 0
    private val mainHandler = Handler(Looper.getMainLooper())
    private var renderThread: HandlerThread? = null
    @Volatile private var renderHandler: Handler? = null
    @Volatile private var released = false
    private val renderGeneration = AtomicLong(0L)
    @Volatile private var renderInFlight = false
    @Volatile private var forceRenderNextFrame = false
    @Volatile private var lastRenderedPositionMs = Long.MIN_VALUE

    // Track state
    private val trackFormats = ConcurrentHashMap<Int, Format>()
    private val trackHeaders = ConcurrentHashMap<Int, ByteArray>()
    // Triple: startMs, durationMs, chunkData — deduplicated per track so seeks don't accumulate duplicates
    private val trackEvents = ConcurrentHashMap<Int, CopyOnWriteArrayList<Triple<Long, Long, ByteArray>>>()
    private val trackEventKeys = ConcurrentHashMap<Int, MutableSet<String>>()
    @Volatile private var activeTrackId: Int = -1
    @Volatile private var externalAssActive: Boolean = false
    @Volatile private var initialized = false
    @Volatile private var assTrackSeen = false

    // Pending style override (re-applied lazily once native handle initializes or on track load)
    private data class StyleOverrideConfig(
        val overrideEnabled: Boolean,
        val fontName: String,
        val fontSize: Float,
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val alignment: Int,
        val borderStyle: Int,
        val outline: Float,
        val shadow: Float,
        val spacing: Float,
        val primaryColorAss: Int,
        val outlineColorAss: Int,
        val backColorAss: Int
    )
    @Volatile private var styleOverrideConfig: StyleOverrideConfig? = null

    // Embedded fonts are queued here and handed to libass by a low-priority background thread, so the
    // ExoPlayer loader thread (which calls onFontAttachment while parsing the MKV) never waits for libass.
    private val fontQueue = ConcurrentLinkedQueue<Pair<String, ByteArray>>()
    private val knownFontKeys: MutableSet<String> = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    // Dialogue chunks of the active embedded track, drained by the render thread (the loader never takes nativeLock for them).
    private class PendingChunk(val trackId: Int, val data: ByteArray, val startMs: Long, val durationMs: Long)
    private val pendingChunks = ConcurrentLinkedQueue<PendingChunk>()

    // Font scale / line position / style override are applied by the render thread, so UI-thread setters never block.
    @Volatile private var settingsDirty = false

    private var fontThread: HandlerThread? = null
    @Volatile private var fontHandler: Handler? = null
    private val fontDrainRunnable = Runnable { drainFontQueue() }
    private val fontReloadRunnable = Runnable { runFontReload() }

    // Playback time — updated by AssTimeRenderer or player reference
    @Volatile var currentTimeUs: Long = 0L

    // Direct player reference for accurate position
    @Volatile var player: androidx.media3.exoplayer.ExoPlayer? = null

    // Runtime subtitle controls
    @Volatile var subtitleDelayMs: Long = 0L
        set(value) {
            if (field != value) {
                field = value
                forceRenderNextFrame = true
            }
        }
    @Volatile var subtitlesVisible: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                if (!value) {
                    renderGeneration.incrementAndGet()
                    mainHandler.post { overlayView.clear() }
                } else {
                    forceRenderNextFrame = true
                }
            }
        }
    @Volatile private var currentFontScale: Float = 1.0f
    @Volatile private var currentLinePosition: Double = 0.0

    private var choreographerCallback: android.view.Choreographer.FrameCallback? = null

    private fun ensureInitializedLocked(): Boolean {
        if (released) return false
        if (initialized && nativeHandle != 0L) return true
        if (!fontconfigReady) {
            setupFontconfig()
        }
        val handle = AssDirectBridge.nativeInit(videoWidth, videoHeight, currentFontScale)
        if (handle == 0L) {
            Log.e(TAG, "Failed to init native context")
            return false
        }
        try {
            renderBitmaps[0] = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888)
            renderBitmaps[1] = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888)
        } catch (oom: OutOfMemoryError) {
            // Never let a subtitle buffer failure kill the media loader (that would stop the video itself).
            Log.e(TAG, "Not enough memory for the subtitle bitmaps", oom)
            renderBitmaps[0] = null
            renderBitmaps[1] = null
            AssDirectBridge.nativeDestroy(handle)
            return false
        }
        nativeHandle = handle
        bitmapWriteIdx = 0
        AssDirectBridge.nativeSetLinePosition(handle, currentLinePosition)
        styleOverrideConfig?.let { cfg ->
            AssDirectBridge.nativeSetStyleOverride(
                handle,
                cfg.overrideEnabled, cfg.fontName, cfg.fontSize,
                cfg.bold, cfg.italic, cfg.underline, cfg.alignment,
                cfg.borderStyle, cfg.outline, cfg.shadow, cfg.spacing,
                cfg.primaryColorAss, cfg.outlineColorAss, cfg.backColorAss
            )
        }
        initialized = true
        scheduleFontDrain(200L)
        return true
    }

    /** Applies font scale, line position and style override that were set while the native lock was not needed. */
    private fun applyPendingSettingsLocked(h: Long) {
        if (!settingsDirty || h == 0L) return
        settingsDirty = false
        AssDirectBridge.nativeSetFontScale(h, currentFontScale)
        AssDirectBridge.nativeSetLinePosition(h, currentLinePosition)
        styleOverrideConfig?.let { cfg ->
            AssDirectBridge.nativeSetStyleOverride(
                h,
                cfg.overrideEnabled, cfg.fontName, cfg.fontSize,
                cfg.bold, cfg.italic, cfg.underline, cfg.alignment,
                cfg.borderStyle, cfg.outline, cfg.shadow, cfg.spacing,
                cfg.primaryColorAss, cfg.outlineColorAss, cfg.backColorAss
            )
        }
    }

    /**
     * Configure live style overrides (font, size, colors, outline, shadow, bold/italic/underline, alignment).
     * Applies instantaneously in C memory without reloading the subtitle script.
     */
    fun setStyleOverride(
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
        primaryColorAss: Int,
        outlineColorAss: Int,
        backColorAss: Int
    ) {
        val cfg = StyleOverrideConfig(
            overrideEnabled = overrideEnabled,
            fontName = fontName,
            fontSize = fontSize,
            bold = bold,
            italic = italic,
            underline = underline,
            alignment = alignment,
            borderStyle = borderStyle,
            outline = outline,
            shadow = shadow,
            spacing = spacing,
            primaryColorAss = primaryColorAss,
            outlineColorAss = outlineColorAss,
            backColorAss = backColorAss
        )
        if (styleOverrideConfig == cfg) return
        styleOverrideConfig = cfg
        settingsDirty = true
        forceRenderNextFrame = true
        lastRenderedPositionMs = Long.MIN_VALUE
    }

    /** Reconfigure font dirs and notify libass to reload Fontconfig fonts cleanly. */
    fun reloadFonts() {
        // Several callers ask for a reload when a video opens; they are merged into one background reload.
        val handler = ensureFontHandler() ?: return
        handler.removeCallbacks(fontReloadRunnable)
        handler.postDelayed(fontReloadRunnable, 250L)
    }

    private fun runFontReload() {
        if (released) return
        setupFontconfig(force = true)
        synchronized(nativeLock) {
            val h = nativeHandle
            if (!released && initialized && h != 0L) {
                AssDirectBridge.nativeReloadFonts(h)
            }
        }
        lastRenderedPositionMs = Long.MIN_VALUE
        forceRenderNextFrame = true
    }

    private fun ensureFontHandler(): Handler? {
        if (released) return null
        fontHandler?.let { return it }
        synchronized(this) {
            if (released) return null
            fontHandler?.let { return it }
            val thread = HandlerThread("ViauraAssFonts", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
            fontThread = thread
            val handler = Handler(thread.looper)
            fontHandler = handler
            return handler
        }
    }

    private fun scheduleFontDrain(delayMs: Long) {
        val handler = ensureFontHandler() ?: return
        handler.removeCallbacks(fontDrainRunnable)
        handler.postDelayed(fontDrainRunnable, delayMs)
    }

    /** Hands every queued embedded font to libass and rebuilds the font index ONCE for the whole batch. */
    private fun drainFontQueue() {
        if (released || fontQueue.isEmpty()) return
        var added = 0
        synchronized(nativeLock) {
            val h = nativeHandle
            if (released || !initialized || h == 0L) return
            while (true) {
                val font = fontQueue.poll() ?: break
                try {
                    AssDirectBridge.nativeAddFont(h, font.first, font.second)
                    added++
                } catch (t: Throwable) {
                    Log.w(TAG, "Could not add font ${font.first}", t)
                }
            }
            if (added > 0) AssDirectBridge.nativeReloadFonts(h)
        }
        if (added > 0) {
            Log.d(TAG, "Embedded fonts ready: $added")
            lastRenderedPositionMs = Long.MIN_VALUE
            forceRenderNextFrame = true
        }
    }

    /**
     * Asked by [AssMatroskaExtractor] before it reads a font attachment. False = skip it (cheaper, no memory):
     * no ASS track is present, the same font was already added, or the font file is already in a font folder
     * (extracted from the MKV by the app) and fontconfig supplies it.
     */
    fun wantsFontAttachment(name: String?, sizeBytes: Long): Boolean {
        if (released || !(initialized || assTrackSeen)) return false
        if (sizeBytes < 64L || sizeBytes > MAX_IN_MEMORY_FONT_BYTES) return false
        val fileName = name?.takeIf { it.isNotBlank() } ?: return true
        if (knownFontKeys.contains(fontKey(fileName, sizeBytes))) return false
        for (dir in extraFontDirs) {
            try {
                val f = File(dir, fileName)
                if (f.isFile && f.length() == sizeBytes) return false
            } catch (_: Throwable) {}
        }
        return true
    }

    private fun fontKey(name: String, size: Long) = "${name.lowercase()}|$size"

    /** Call on playback seek/discontinuity so subtitles immediately re-render at the new timestamp even while paused. */
    fun onSeekDiscontinuity(targetPositionMs: Long) {
        lastRenderedPositionMs = Long.MIN_VALUE
        forceRenderNextFrame = true
        mainHandler.post {
            if (!released && (externalAssActive || activeTrackId != -1)) {
                dispatchRenderTick(targetPositionMs)
            }
        }
        mainHandler.postDelayed({
            if (!released && (externalAssActive || activeTrackId != -1)) {
                lastRenderedPositionMs = Long.MIN_VALUE
                forceRenderNextFrame = true
                dispatchRenderTick()
            }
        }, 160L)
    }

    private fun ensureRenderHandler(): Handler? {
        if (released) return null
        renderHandler?.let { return it }
        synchronized(this) {
            if (released) return null
            renderHandler?.let { return it }
            val thread = HandlerThread("ViauraAssRender").apply { start() }
            renderThread = thread
            val handler = Handler(thread.looper)
            renderHandler = handler
            return handler
        }
    }

    /** Configure extra directories (e.g. GoNoto, Google Fonts, user fonts) scanned by fontconfig. */
    fun setFontDirs(dirs: List<String>) {
        val clean = dirs.filter { it.isNotBlank() }.distinct()
        if (extraFontDirs.toList() == clean) return
        extraFontDirs.clear()
        extraFontDirs.addAll(clean)
        Thread({
            setupFontconfig()
        }, "ViauraFontconfigSync").apply {
            isDaemon = true
            start()
        }
    }

    fun setFontScale(scale: Float) {
        val clamped = scale.coerceIn(0.25f, 4.0f)
        if (currentFontScale == clamped) return
        currentFontScale = clamped
        settingsDirty = true
        forceRenderNextFrame = true
        lastRenderedPositionMs = Long.MIN_VALUE
    }

    /** Vertical line position in libass coordinates: 0.0 = bottom (default), 100.0 = top. */
    fun setLinePosition(positionPercent: Double) {
        val clamped = positionPercent.coerceIn(0.0, 100.0)
        if (currentLinePosition == clamped) return
        currentLinePosition = clamped
        settingsDirty = true
        forceRenderNextFrame = true
        lastRenderedPositionMs = Long.MIN_VALUE
    }

    /**
     * Called by [AssTrackOutput] when ASS header (codec private) is available.
     */
    fun onTrackHeader(trackId: Int, headerData: ByteArray, format: Format) {
        trackFormats[trackId] = format
        trackHeaders[trackId] = headerData
        assTrackSeen = true

        // libass is created on the render thread: this runs on the ExoPlayer loader thread, which must never wait for a
        // font rebuild that may be holding the native lock. Track selection is queued on the same thread, so it runs after this.
        val handler = ensureRenderHandler() ?: return
        handler.post {
            val newlyInitialized = synchronized(nativeLock) {
                val wasInit = initialized
                if (!ensureInitializedLocked()) return@post
                !wasInit
            }
            if (newlyInitialized) {
                Log.d(TAG, "Initialized ASS context")
                onAssTrackDetected?.invoke()
            }
        }
    }

    /**
     * Called by [AssTrackOutput] for each subtitle dialogue line.
     */
    fun onSubtitleSample(trackId: Int, timeUs: Long, data: ByteArray) {
        val line = String(data, Charsets.UTF_8)
        if (!line.startsWith("Dialogue:")) return

        val content = line.removePrefix("Dialogue:").trimStart()
        val parts = content.split(",", limit = 11)
        if (parts.size < 11) return

        val durationMs = parseAssTimeMs(parts[1].trim())
        val startMs = (timeUs + 500L) / 1000L
        val chunkData = "${parts[2].trim()},${parts[3].trim()},${parts[4].trim()},${parts[5].trim()},${parts[6].trim()},${parts[7].trim()},${parts[8].trim()},${parts[9].trim()},${parts[10]}"
        val chunkBytes = chunkData.toByteArray(Charsets.UTF_8)

        val dedupKey = "$startMs:$durationMs:${parts[2].trim()}:${chunkBytes.contentHashCode()}"
        val seen = trackEventKeys.getOrPut(trackId) { java.util.Collections.synchronizedSet(HashSet()) }
        if (seen.add(dedupKey)) {
            trackEvents.getOrPut(trackId) { CopyOnWriteArrayList() }
                .add(Triple(startMs, durationMs, chunkBytes))
        }

        // No native call and no lock here: this runs on the ExoPlayer loader thread. The render thread feeds libass.
        if (initialized && !externalAssActive && trackId == activeTrackId) {
            pendingChunks.add(PendingChunk(trackId, chunkBytes, startMs, durationMs))
            forceRenderNextFrame = true
        }
    }

    /**
     * Called by [AssMatroskaExtractor] for font attachments.
     */
    fun onFontAttachment(name: String, data: ByteArray) {
        if (released || data.isEmpty()) return
        // The same font attached to every episode of a season is added to libass only once.
        if (!knownFontKeys.add(fontKey(name, data.size.toLong()))) return
        fontQueue.add(Pair(name, data))
        // Debounced: one libass font rebuild after the whole burst of attachments, never one per font.
        scheduleFontDrain(350L)
    }

    /** Register a font file/bytes directly into libass (e.g., user-selected or extracted fonts). */
    fun addFontBytes(name: String, data: ByteArray) {
        onFontAttachment(name, data)
    }

    private fun normalizeFormatId(id: String?): String? =
        id?.substringAfterLast(':')?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Finds the captured ASS track that belongs to ExoPlayer's [format]. The Matroska track number (Format.id) is exact;
     * label + language, label, then language are only fallbacks, and a file with a single ASS track always matches it.
     */
    private fun findTrackId(format: Format): Int? {
        if (trackFormats.isEmpty()) return null
        val fid = normalizeFormatId(format.id)
        if (fid != null) {
            fid.toIntOrNull()?.let { n -> if (trackFormats.containsKey(n)) return n }
            trackFormats.entries.sortedBy { it.key }
                .firstOrNull { normalizeFormatId(it.value.id) == fid }
                ?.let { return it.key }
        }
        val lang = format.language?.lowercase().orEmpty()
        val label = format.label?.lowercase().orEmpty()
        val ordered = trackFormats.entries.sortedBy { it.key }
        fun langOf(f: Format) = f.language?.lowercase().orEmpty()
        fun labelOf(f: Format) = f.label?.lowercase().orEmpty()
        if (label.isNotEmpty() && lang.isNotEmpty()) {
            ordered.firstOrNull { labelOf(it.value) == label && langOf(it.value) == lang }?.let { return it.key }
        }
        if (label.isNotEmpty()) {
            ordered.firstOrNull { labelOf(it.value) == label }?.let { return it.key }
        }
        if (lang.isNotEmpty()) {
            ordered.firstOrNull { langOf(it.value) == lang }?.let { return it.key }
        }
        return if (ordered.size == 1) ordered[0].key else null
    }

    /** Returns true if an embedded ASS/SSA track matching [format] was intercepted. */
    fun hasMatchingTrack(format: Format): Boolean = findTrackId(format) != null

    /** Returns raw ASS header text for a captured embedded ASS track matching [format], or null. */
    fun getTrackHeaderText(format: Format): String? {
        val id = findTrackId(format) ?: return null
        return trackHeaders[id]?.toString(Charsets.UTF_8)
    }

    /** Returns full ASS script text (header + buffered dialogue events) for a captured embedded track. */
    fun exportCapturedTrackScript(format: Format): String? {
        val id = findTrackId(format) ?: return null
        val header = trackHeaders[id]?.toString(Charsets.UTF_8) ?: return null
        val events = trackEvents[id].orEmpty()
            .mapNotNull { (startMs, durationMs, chunkBytes) ->
                val chunk = String(chunkBytes, Charsets.UTF_8)
                val parts = chunk.split(",", limit = 9)
                if (parts.size < 9) null else Triple(startMs, durationMs, parts)
            }
            .sortedWith(compareBy({ it.third[0].trim().toIntOrNull() ?: Int.MAX_VALUE }, { it.first }))
        val sb = StringBuilder(header.trimEnd())
        if (!header.contains("[Events]")) {
            sb.append("\n\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")
        }
        for ((startMs, durationMs, parts) in events) {
            // chunk = ReadOrder,Layer,Style,Name,ML,MR,MV,Effect,Text
            val startStr = formatAssTime(startMs.coerceAtLeast(0L))
            val endStr = formatAssTime((startMs + durationMs).coerceAtLeast(startMs))
            sb.append("\nDialogue: ${parts[1]},$startStr,$endStr,${parts[2]},${parts[3]},${parts[4]},${parts[5]},${parts[6]},${parts[7]},${parts[8]}")
        }
        return sb.toString()
    }

    /**
     * Load a complete external or rewritten ASS/SSA script (overrides embedded track rendering).
     */
    fun loadExternalAssScript(assScript: String): Boolean {
        if (assScript.isBlank()) return false
        val bytes = assScript.toByteArray(Charsets.UTF_8)
        val ok = synchronized(nativeLock) {
            if (!ensureInitializedLocked()) return false
            val h = nativeHandle
            if (h == 0L) return false
            externalAssActive = true
            activeTrackId = -1
            pendingChunks.clear()
            applyPendingSettingsLocked(h)
            AssDirectBridge.nativeLoadScript(h, bytes) == 0
        }
        if (ok) {
            val gen = renderGeneration.incrementAndGet()
            forceRenderNextFrame = true
            lastRenderedPositionMs = Long.MIN_VALUE
            mainHandler.post {
                if (!released && gen == renderGeneration.get()) {
                    overlayView.clear()
                    startRenderLoop()
                    dispatchRenderTick()
                }
            }
        }
        return ok
    }

    /**
     * Rewrites the active embedded ASS track's header ([V4+ Styles]) in-place while keeping
     * [activeTrackId] and live [AssTrackOutput] dialogue streaming intact. Works on any file size.
     */
    fun applyLiveHeaderToEmbeddedTrack(format: Format, rewrittenHeader: String): Boolean {
        if (rewrittenHeader.isBlank()) return false
        val id = findTrackId(format) ?: return false
        if (trackHeaders[id] == null) return false
        val headerBytes = rewrittenHeader.toByteArray(Charsets.UTF_8)
        val gen = renderGeneration.incrementAndGet()
        forceRenderNextFrame = true
        lastRenderedPositionMs = Long.MIN_VALUE
        val handler = ensureRenderHandler() ?: return false
        handler.post {
            if (released || gen != renderGeneration.get()) return@post
            synchronized(nativeLock) {
                val h = nativeHandle
                if (!initialized || h == 0L) return@post
                externalAssActive = false
                activeTrackId = id
                pendingChunks.clear()
                applyPendingSettingsLocked(h)
                AssDirectBridge.nativeFlush(h)
                AssDirectBridge.nativeLoadHeader(h, headerBytes)
                val events = trackEvents[id]
                if (events != null) {
                    for ((startMs, durationMs, chunkBytes) in events) {
                        AssDirectBridge.nativeProcessChunk(h, chunkBytes, startMs, durationMs)
                    }
                }
            }
            forceRenderNextFrame = true
            lastRenderedPositionMs = Long.MIN_VALUE
            mainHandler.post {
                if (!released && gen == renderGeneration.get()) {
                    overlayView.clear()
                    startRenderLoop()
                    dispatchRenderTick()
                }
            }
        }
        return true
    }

    /**
     * Switch to a different embedded ASS subtitle track.
     */
    fun selectTrack(trackId: Int) {
        val header = trackHeaders[trackId] ?: return
        val gen = renderGeneration.incrementAndGet()
        forceRenderNextFrame = true
        lastRenderedPositionMs = Long.MIN_VALUE
        val handler = ensureRenderHandler() ?: return
        // libass work runs on the render thread: if a font rebuild holds the native lock, the UI thread must not wait for it.
        handler.post {
            if (released || gen != renderGeneration.get()) return@post
            synchronized(nativeLock) {
                val h = nativeHandle
                if (!initialized || h == 0L) return@post
                externalAssActive = false
                activeTrackId = trackId
                pendingChunks.clear()
                applyPendingSettingsLocked(h)
                AssDirectBridge.nativeFlush(h)
                AssDirectBridge.nativeLoadHeader(h, header)
                val events = trackEvents[trackId]
                if (events != null) {
                    for ((startMs, durationMs, chunkBytes) in events) {
                        AssDirectBridge.nativeProcessChunk(h, chunkBytes, startMs, durationMs)
                    }
                    Log.d(TAG, "Switched to track $trackId, replayed ${events.size} events")
                }
            }
            forceRenderNextFrame = true
            lastRenderedPositionMs = Long.MIN_VALUE
            mainHandler.post {
                if (released || gen != renderGeneration.get()) return@post
                overlayView.clear()
                startRenderLoop()
                dispatchRenderTick()
            }
        }
    }

    /**
     * Select ASS track by matching language/title from ExoPlayer's format.
     */
    fun selectTrackByFormat(format: Format): Boolean {
        if (!assTrackSeen) return false
        val id = findTrackId(format)
        if (id != null) {
            selectTrack(id)
            return true
        }
        clearOverlay()
        Log.d(TAG, "No matching ASS track for id=${format.id}, lang=${format.language}, label=${format.label}")
        return false
    }

    private fun startRenderLoop() {
        stopRenderLoop()
        if (released) return
        ensureRenderHandler()

        val callback = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                dispatchRenderTick()
                if (choreographerCallback === this && !released) {
                    android.view.Choreographer.getInstance().postFrameCallback(this)
                }
            }
        }
        choreographerCallback = callback
        android.view.Choreographer.getInstance().postFrameCallback(callback)
    }

    private fun stopRenderLoop() {
        choreographerCallback?.let {
            android.view.Choreographer.getInstance().removeFrameCallback(it)
        }
        choreographerCallback = null
    }

    private fun dispatchRenderTick(explicitPositionMs: Long = Long.MIN_VALUE) {
        if (released || !subtitlesVisible) return
        if (!initialized || (!externalAssActive && activeTrackId == -1)) return
        if (renderInFlight) return

        val p = player
        val baseMs = if (explicitPositionMs >= 0L) explicitPositionMs else (p?.currentPosition ?: (currentTimeUs / 1000L))
        val shouldRender = forceRenderNextFrame || (baseMs != lastRenderedPositionMs)
        if (!shouldRender) return

        val handler = ensureRenderHandler() ?: return
        forceRenderNextFrame = false
        lastRenderedPositionMs = baseMs
        renderInFlight = true
        val generation = renderGeneration.get()
        handler.post { renderFrameBackground(baseMs, generation) }
    }

    private fun renderFrameBackground(baseMs: Long, generation: Long) {
        var handedToMain = false
        try {
            if (released || !subtitlesVisible || generation != renderGeneration.get()) {
                return
            }
            val bitmap: Bitmap
            val status: Int
            synchronized(nativeLock) {
                val h = nativeHandle
                if (released || !initialized || h == 0L || (!externalAssActive && activeTrackId == -1)) {
                    return
                }
                bitmap = renderBitmaps[bitmapWriteIdx] ?: return
                if (bitmap.isRecycled) return
                applyPendingSettingsLocked(h)
                while (true) {
                    val c = pendingChunks.poll() ?: break
                    if (!externalAssActive && c.trackId == activeTrackId) {
                        AssDirectBridge.nativeProcessChunk(h, c.data, c.startMs, c.durationMs)
                    }
                }
                val positionMs = (baseMs - subtitleDelayMs).coerceAtLeast(0L)
                status = AssDirectBridge.nativeRenderFrame(h, positionMs, bitmap)
                if (status == 1) {
                    bitmapWriteIdx = 1 - bitmapWriteIdx
                }
            }
            when (status) {
                1 -> {
                    handedToMain = true
                    mainHandler.post {
                        try {
                            if (!released && subtitlesVisible && generation == renderGeneration.get()) {
                                overlayView.setBitmapDirect(bitmap)
                            }
                        } finally {
                            renderInFlight = false
                        }
                    }
                }
                0 -> {
                    mainHandler.post {
                        if (!released && generation == renderGeneration.get()) {
                            overlayView.clear()
                        }
                    }
                }
                // 2 = unchanged since last render -> skip bitmap copy & View invalidation completely
            }
        } finally {
            if (!handedToMain) {
                renderInFlight = false
            }
        }
    }

    private fun parseAssTimeMs(time: String): Long {
        val parts = time.split(":")
        if (parts.size != 4) return 0
        val h = parts[0].toLongOrNull() ?: 0
        val m = parts[1].toLongOrNull() ?: 0
        val s = parts[2].toLongOrNull() ?: 0
        val cs = parts[3].toLongOrNull() ?: 0
        return h * 3600000 + m * 60000 + s * 1000 + cs * 10
    }

    private fun formatAssTime(ms: Long): String {
        val totalCs = ms / 10
        val cs = totalCs % 100
        val totalS = totalCs / 100
        val s = totalS % 60
        val totalM = totalS / 60
        val m = totalM % 60
        val h = totalM / 60
        return "%d:%02d:%02d.%02d".format(h, m, s, cs)
    }

    /**
     * Clear the overlay and stop rendering ASS (e.g. when switching to non-ASS track or Off).
     */
    fun clearOverlay() {
        val gen = renderGeneration.incrementAndGet()
        lastRenderedPositionMs = Long.MIN_VALUE
        activeTrackId = -1
        externalAssActive = false
        pendingChunks.clear()
        flushNativeEventsAsync()
        mainHandler.post {
            if (!released && gen == renderGeneration.get()) {
                stopRenderLoop()
                overlayView.clear()
            }
        }
    }

    /** Flushes libass events on the render thread (queued behind any running render), never on the caller's thread. */
    private fun flushNativeEventsAsync() {
        val handler = ensureRenderHandler() ?: return
        handler.post {
            synchronized(nativeLock) {
                val h = nativeHandle
                if (!released && h != 0L && activeTrackId == -1 && !externalAssActive) {
                    AssDirectBridge.nativeFlush(h)
                }
            }
        }
    }

    /**
     * Reset track tables when loading a brand-new media item on the same player.
     */
    fun resetForNewMedia() {
        renderGeneration.incrementAndGet()
        lastRenderedPositionMs = Long.MIN_VALUE
        activeTrackId = -1
        externalAssActive = false
        pendingChunks.clear()
        assTrackSeen = false
        trackFormats.clear()
        trackHeaders.clear()
        trackEvents.clear()
        trackEventKeys.clear()
        imageSubs.clear()
        // fonts of the previous video that were never handed to libass are dropped; fonts already added are kept (and not re-added)
        fontQueue.clear()
        flushNativeEventsAsync()
        mainHandler.post {
            stopRenderLoop()
            overlayView.clear()
        }
    }

    /**
     * Set up fontconfig by writing fonts.conf to app's files dir
     * and setting FONTCONFIG_PATH environment variable.
     */
    private fun setupFontconfig(force: Boolean = false) {
        synchronized(fontconfigEnvLock) {
            val currentDirs = extraFontDirs.toList()
            if (!force && fontconfigReady && fontconfigDirsSnapshot == currentDirs) return
            try {
                val fontconfigDir = File(context.filesDir, "fontconfig")
                fontconfigDir.mkdirs()
                val cacheDir = File(context.cacheDir, "fontconfig")
                cacheDir.mkdirs()

                val extraDirTags = currentDirs.joinToString("\n") { dir ->
                    val escaped = dir.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    "    <dir>$escaped</dir>"
                }

                val confFile = File(fontconfigDir, "fonts.conf")
                val tmpConf = File(fontconfigDir, "fonts.conf.tmp")
                tmpConf.writeText("""<?xml version="1.0"?>
<!DOCTYPE fontconfig SYSTEM "urn:fontconfig:fonts.dtd">
<fontconfig>
    <dir>/system/fonts</dir>
$extraDirTags
    <cachedir>${cacheDir.absolutePath}</cachedir>
    <match target="pattern">
        <edit name="antialias" mode="assign"><bool>true</bool></edit>
        <edit name="hinting" mode="assign"><bool>true</bool></edit>
    </match>
</fontconfig>""")
                if (!tmpConf.renameTo(confFile)) {
                    tmpConf.copyTo(confFile, overwrite = true)
                    tmpConf.delete()
                }

                // Os.setenv mutates process environ and is not thread-safe vs native getenv(): set once globally.
                if (!fontconfigEnvSet) {
                    Os.setenv("FONTCONFIG_PATH", fontconfigDir.absolutePath, true)
                    fontconfigEnvSet = true
                }
                fontconfigDirsSnapshot = currentDirs
                fontconfigReady = true
                Log.d(TAG, "Fontconfig configured, cache: ${cacheDir.absolutePath}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to setup fontconfig", e)
            }
        }
    }

    /**
     * Release all resources.
     */
    fun release() {
        released = true
        renderGeneration.incrementAndGet()
        mainHandler.post {
            stopRenderLoop()
            overlayView.detachBitmap()
        }
        try {
            renderHandler?.removeCallbacksAndMessages(null)
            renderThread?.quitSafely()
        } catch (_: Throwable) {}
        renderHandler = null
        renderThread = null
        try {
            fontHandler?.removeCallbacksAndMessages(null)
            fontThread?.quitSafely()
        } catch (_: Throwable) {}
        fontHandler = null
        fontThread = null
        fontQueue.clear()
        pendingChunks.clear()
        synchronized(nativeLock) {
            val h = nativeHandle
            if (h != 0L) {
                AssDirectBridge.nativeDestroy(h)
                nativeHandle = 0L
            }
            for (i in renderBitmaps.indices) {
                renderBitmaps[i] = null
            }
            initialized = false
            activeTrackId = -1
            externalAssActive = false
            trackFormats.clear()
            trackHeaders.clear()
            trackEvents.clear()
            trackEventKeys.clear()
        }
        Log.d(TAG, "Released")
    }
}
