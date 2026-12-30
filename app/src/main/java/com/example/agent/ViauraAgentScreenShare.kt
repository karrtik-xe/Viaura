package com.example.agent

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.example.ai.AntigravityHubClient
import com.example.player.VideoPlayerEngineView
import java.io.ByteArrayOutputStream

/**
 * Viaura-app-ONLY Screen Share for Viaura AI Agent.
 * - Captures the video surface when the full video player is visible, OR Viaura's own app window
 *   (Online Videos / Online Music / Home / Settings) so the agent can read cards & download accurately.
 * - NEVER captures other apps or system UI: returns null whenever Viaura is not resumed on screen.
 * Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentScreenShare {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile var playerVisible: Boolean = false

    fun captureVideoFrame(onResult: (ByteArray?) -> Unit) {
        mainHandler.post {
            val activity = AntigravityHubClient.currentActivity()
            val resumed = (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: false
            if (activity == null || !resumed) {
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

    /** Captures strictly Viaura's own Activity Window (never system/other apps). */
    private fun captureViauraWindow(window: android.view.Window?, onResult: (ByteArray?) -> Unit) {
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
        val maxEdge = 960
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(src.width, src.height).coerceAtLeast(1))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true)
                .also { src.recycle() }
        } else src
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
        scaled.recycle()
        return out.toByteArray()
    }
}
