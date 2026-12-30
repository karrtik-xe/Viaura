package com.example.agent

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import com.example.ai.AntigravityHubClient
import java.io.ByteArrayOutputStream

/**
 * In-app-ONLY Screen Share helper for Viaura AI Agent.
 * - OFF by default; only runs when explicitly enabled by the user.
 * - Captures ONLY Viaura's own Activity window (zero MediaProjection, zero capture outside Viaura).
 * Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentScreenShare {
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Captures a compact JPEG of Viaura's current Activity window, or null if not in foreground. */
    fun captureInAppWindow(onResult: (ByteArray?) -> Unit) {
        val activity: Activity = AntigravityHubClient.currentActivity() ?: run {
            onResult(null)
            return
        }
        if (activity.isFinishing || activity.isDestroyed || !activity.hasWindowFocus()) {
            onResult(null)
            return
        }
        val view = activity.window?.decorView ?: run { onResult(null); return }
        if (view.width <= 0 || view.height <= 0) { onResult(null); return }

        val bmp = runCatching {
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: run { onResult(null); return }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                PixelCopy.request(activity.window, bmp, { status ->
                    if (status == PixelCopy.SUCCESS) onResult(compress(bmp))
                    else {
                        bmp.recycle()
                        onResult(null)
                    }
                }, mainHandler)
            }.onFailure {
                bmp.recycle()
                onResult(null)
            }
        } else {
            mainHandler.post {
                val ok = runCatching { view.draw(Canvas(bmp)); true }.getOrDefault(false)
                if (ok) onResult(compress(bmp)) else { bmp.recycle(); onResult(null) }
            }
        }
    }

    private fun compress(src: Bitmap): ByteArray {
        val maxEdge = 960
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(src.width, src.height).coerceAtLeast(1))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true)
                .also { src.recycle() }
        } else src
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 70, out)
        scaled.recycle()
        return out.toByteArray()
    }
}
