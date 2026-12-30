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
 * Video-player-ONLY Screen Share for Viaura AI Agent.
 * - Copies just the video surface of the player (never the app UI, other apps or the system).
 * - Returns null whenever the full video player is not on screen.
 * Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentScreenShare {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile var playerVisible: Boolean = false

    fun captureVideoFrame(onResult: (ByteArray?) -> Unit) {
        mainHandler.post {
            val activity = AntigravityHubClient.currentActivity()
            val resumed = (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true
            val engine = activity?.window?.decorView?.let { find(it) { v -> v is VideoPlayerEngineView } }
            if (!playerVisible || !resumed || engine == null) { onResult(null); return@post }

            val texture = find(engine) { it is TextureView && it.isShown && it.isAvailable } as? TextureView
            if (texture != null) {
                onResult(runCatching { texture.getBitmap(texture.width, texture.height)?.let { compress(it) } }.getOrNull())
                return@post
            }
            val surface = find(engine) { it is SurfaceView && it.isShown && it.holder.surface.isValid } as? SurfaceView
            if (surface == null || surface.width <= 0 || surface.height <= 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                onResult(null)
                return@post
            }
            runCatching {
                val bmp = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
                PixelCopy.request(surface, bmp, { status ->
                    if (status == PixelCopy.SUCCESS) onResult(compress(bmp))
                    else { bmp.recycle(); onResult(null) }
                }, mainHandler)
            }.onFailure { onResult(null) }
        }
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
