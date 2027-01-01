package com.example.agent

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import com.example.MainActivity
import com.example.ai.AntigravityForegroundService
import com.example.ai.AntigravityHubClient
import com.example.player.VideoPlayerEngineView
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Real MediaProjection Screen Share for Viaura AI Agent (shows Android's official permission prompt!).
 * - Android 14+ uses MediaProjectionConfig.createConfigForUserChoice() so the user can choose
 *   "A single app" (Viaura) or "Entire screen".
 * - Keeps frames strictly private when singleAppOnly is true (only captures while Viaura is in front).
 * - Falls back to in-app VideoPlayerEngineView / Window PixelCopy if a projection frame isn't ready yet.
 * Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentScreenShare {
    private const val MAX_EDGE_PX = 1600
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile var playerVisible: Boolean = false
    @Volatile var appInForeground: Boolean = true
    @Volatile private var appContext: Context? = null
    @Volatile private var projection: MediaProjection? = null
    @Volatile private var virtualDisplay: VirtualDisplay? = null
    @Volatile private var imageReader: ImageReader? = null
    @Volatile private var active: Boolean = false
    @Volatile private var pendingResultCallback: ((Boolean, String) -> Unit)? = null

    @Volatile private var lastFrame: ByteArray? = null
    private val frameLock = Any()
    private var heldImage: Image? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stop(notifyController = true, reason = "Screen share system की तरफ से बंद हो गया।")
        }
    }

    fun isActive(): Boolean = active && projection != null

    /**
     * Triggers Android's native MediaProjection permission dialog from MainActivity.
     * Calls [onResult] once the user approves and capture starts, or cancels/fails.
     */
    fun requestStart(context: Context, onResult: (started: Boolean, message: String) -> Unit) {
        val app = context.applicationContext
        appContext = app
        if (isActive()) {
            onResult(true, "Screen share पहले से on है।")
            return
        }
        val act = AntigravityHubClient.currentActivity() as? MainActivity
        if (act == null || act.isFinishing) {
            onResult(false, "Viaura screen open होने पर दोबारा try कीजिए।")
            return
        }
        pendingResultCallback = onResult
        val launched = act.requestScreenSharePermission()
        if (!launched) {
            pendingResultCallback = null
            onResult(false, "Screen share permission dialog नहीं खुल पाया।")
        }
    }

    /** Called by MainActivity's ActivityResultLauncher after Android's screen-capture prompt closes. */
    fun onPermissionResult(context: Context, resultCode: Int, data: Intent?) {
        val app = context.applicationContext
        appContext = app
        val cb = pendingResultCallback
        pendingResultCallback = null
        if (resultCode != Activity.RESULT_OK || data == null) {
            ViauraAgentController.markScreenShare(false)
            cb?.invoke(false, "Screen share permission cancel कर दी गई।")
            return
        }
        // Android 14+ requires FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION before getMediaProjection().
        AntigravityForegroundService.upgradeForMediaProjection(app) { ready ->
            if (!ready) {
                ViauraAgentController.markScreenShare(false)
                cb?.invoke(false, "Screen share service शुरू नहीं हो पाई। Viaura खुला रखकर दोबारा try कीजिए।")
                return@upgradeForMediaProjection
            }
            mainHandler.postDelayed({
                beginProjection(app, resultCode, data, cb)
            }, 120L)
        }
    }

    private fun beginProjection(
        app: Context,
        resultCode: Int,
        data: Intent,
        cb: ((Boolean, String) -> Unit)?
    ) {
        stopInternal(downgradeService = false)
        runCatching {
            val mpm = app.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("MediaProjection unavailable")

            val metrics = app.resources.displayMetrics
            var w = metrics.widthPixels
            var h = metrics.heightPixels
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    val bounds = (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                        .currentWindowMetrics.bounds
                    if (bounds.width() > 0 && bounds.height() > 0) {
                        w = bounds.width()
                        h = bounds.height()
                    }
                }
            }
            val maxSide = maxOf(w, h).coerceAtLeast(1)
            val scale = if (maxSide > MAX_EDGE_PX) MAX_EDGE_PX.toFloat() / maxSide else 1f
            val capW = (w * scale).toInt().coerceAtLeast(360) and 0xFFFFFFFE.toInt()
            val capH = (h * scale).toInt().coerceAtLeast(640) and 0xFFFFFFFE.toInt()
            val dpi = metrics.densityDpi.coerceAtLeast(160)

            val reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 3)
            // Without this the buffers fill up once and every later capture shows an old screen
            reader.setOnImageAvailableListener({ source ->
                synchronized(frameLock) {
                    runCatching { source.acquireLatestImage() }.getOrNull()?.let {
                        heldImage?.close()
                        heldImage = it
                    }
                }
            }, mainHandler)
            // Must register callback before createVirtualDisplay on Android 14+
            mp.registerCallback(projectionCallback, mainHandler)
            val vd = mp.createVirtualDisplay(
                "ViauraAgentScreenShare",
                capW,
                capH,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )
            projection = mp
            imageReader = reader
            virtualDisplay = vd
            active = true
            ViauraAgentController.markScreenShare(true)
            cb?.invoke(true, "Screen share on हो गया! अब आप screen के बारे में पूछ सकते हैं या video/audio download करवा सकते हैं।")
        }.onFailure { e ->
            stopInternal(downgradeService = true)
            ViauraAgentController.markScreenShare(false)
            cb?.invoke(false, "Screen share शुरू नहीं हो पाया: ${e.message ?: "unknown error"}")
        }
    }

    fun stop(notifyController: Boolean = false, reason: String? = null) {
        val wasActive = active || projection != null
        stopInternal(downgradeService = true)
        if (wasActive && notifyController) {
            ViauraAgentController.markScreenShare(false)
            if (!reason.isNullOrBlank()) {
                appContext?.let { ViauraAgentController.addAgentNote(it, reason) }
            }
        }
    }

    private fun stopInternal(downgradeService: Boolean) {
        active = false
        lastFrame = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        synchronized(frameLock) {
            runCatching { heldImage?.close() }
            heldImage = null
        }
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.unregisterCallback(projectionCallback) }
        runCatching { projection?.stop() }
        projection = null
        if (downgradeService) {
            appContext?.let { AntigravityForegroundService.downgradeFromMediaProjection(it) }
        }
    }

    /**
     * Captures the current screen frame.
     * - If MediaProjection is active, grabs its latest virtual display frame (with a brief retry).
     * - Captures only while Viaura itself is in front (never other apps).
     * - Falls back cleanly to in-app VideoPlayerEngineView / Window PixelCopy if a projection frame isn't ready.
     */
    fun captureVideoFrame(onResult: (ByteArray?) -> Unit) {
        // Viaura only: never look at other apps, the home screen or a split-screen neighbour
        val host = AntigravityHubClient.currentActivity()
        if (!appInForeground || host == null || host.isInMultiWindowMode) {
            onResult(null)
            return
        }
        if (isActive()) {
            val bytes = grabProjectionJpeg()
            if (bytes != null) {
                onResult(bytes)
                return
            }
            // Give VirtualDisplay one quick frame settle, then fallback to PixelCopy if still blank.
            mainHandler.postDelayed({
                val retry = grabProjectionJpeg()
                if (retry != null) onResult(retry)
                else captureViauraFallback(onResult)
            }, 180L)
            return
        }
        captureViauraFallback(onResult)
    }

    private fun grabProjectionJpeg(): ByteArray? = synchronized(frameLock) {
        val img = heldImage ?: return@synchronized lastFrame
        runCatching {
            val plane = img.planes[0]
            val paddedWidth = plane.rowStride / plane.pixelStride
            // the last row may come without padding, so copy into a full sized buffer first
            val pixels = ByteBuffer.allocate(plane.rowStride * img.height)
            pixels.put(plane.buffer.duplicate().apply { rewind() })
            pixels.rewind()
            val raw = Bitmap.createBitmap(paddedWidth, img.height, Bitmap.Config.ARGB_8888)
            raw.copyPixelsFromBuffer(pixels)
            val cropped = if (paddedWidth != img.width) {
                Bitmap.createBitmap(raw, 0, 0, img.width, img.height).also { raw.recycle() }
            } else raw
            compress(cropped).also { lastFrame = it }
        }.getOrNull()
    }

    private fun captureViauraFallback(onResult: (ByteArray?) -> Unit) {
        mainHandler.post {
            val activity = AntigravityHubClient.currentActivity()
            if (activity == null || !appInForeground) {
                onResult(null)
                return@post
            }
            val window = activity.window
            val engine = window?.decorView?.let { find(it) { v -> v is VideoPlayerEngineView } }
            if (playerVisible && engine != null) {
                val texture = find(engine) { it is TextureView && it.isShown && it.isAvailable } as? TextureView
                if (texture != null) {
                    val bytes = runCatching { texture.getBitmap(texture.width, texture.height)?.let { compress(it) } }.getOrNull()
                    if (bytes != null) {
                        onResult(bytes)
                        return@post
                    }
                }
                val surface = find(engine) { it is SurfaceView && it.isShown && it.holder.surface.isValid } as? SurfaceView
                if (surface != null && surface.width > 0 && surface.height > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    runCatching {
                        val bmp = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
                        PixelCopy.request(surface, bmp, { status ->
                            if (status == PixelCopy.SUCCESS) onResult(compress(bmp))
                            else { bmp.recycle(); captureViauraWindow(window, onResult) }
                        }, mainHandler)
                    }.onFailure { captureViauraWindow(window, onResult) }
                    return@post
                }
            }
            captureViauraWindow(window, onResult)
        }
    }

    private fun captureViauraWindow(window: Window?, onResult: (ByteArray?) -> Unit) {
        val decor = window?.decorView
        if (window == null || decor == null || decor.width <= 0 || decor.height <= 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            onResult(null)
            return
        }
        runCatching {
            val bmp = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, bmp, { status ->
                if (status == PixelCopy.SUCCESS) onResult(compress(bmp))
                else { bmp.recycle(); onResult(null) }
            }, mainHandler)
        }.onFailure { onResult(null) }
    }

    private fun find(view: View, match: (View) -> Boolean): View? {
        if (match(view)) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), match)?.let { return it }
        return null
    }

    private fun compress(src: Bitmap): ByteArray {
        val maxEdge = 1600
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(src.width, src.height).coerceAtLeast(1))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                src,
                (src.width * scale).toInt().coerceAtLeast(1),
                (src.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { src.recycle() }
        } else src
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
        scaled.recycle()
        return out.toByteArray()
    }
}
