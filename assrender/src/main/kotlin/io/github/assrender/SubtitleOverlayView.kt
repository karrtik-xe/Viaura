package io.github.assrender

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Transparent overlay view that draws rendered subtitle bitmaps
 * on top of the video surface. Uses double-buffering to avoid flicker.
 */
class SubtitleOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var displayBitmap: Bitmap? = null
    private val lock = Any()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val srcRect = Rect()
    private val dstRect = Rect()
    private var hasContent = false
    private val fadeInterpolator = DecelerateInterpolator()
    @Volatile private var pendingFadeIn: Boolean = false
    @Volatile private var fadingOut: Boolean = false

    fun fadeInOverlay(durationMs: Long = 170L) {
        fadingOut = false
        pendingFadeIn = false
        animate().cancel()
        if (visibility != VISIBLE) visibility = VISIBLE
        if (alpha >= 0.99f) {
            alpha = 0f
        }
        animate()
            .alpha(1f)
            .setDuration(durationMs)
            .setInterpolator(fadeInterpolator)
            .withEndAction { alpha = 1f }
            .start()
    }

    fun prepareFadeInOnContent() {
        fadingOut = false
        animate().cancel()
        alpha = 0f
        pendingFadeIn = true
        if (visibility != VISIBLE) visibility = VISIBLE
    }

    fun fadeOutAndClear(durationMs: Long = 150L, hideAfter: Boolean = true) {
        pendingFadeIn = false
        fadingOut = true
        animate().cancel()
        if (visibility != VISIBLE || alpha <= 0.01f) {
            alpha = 0f
            fadingOut = false
            clear()
            if (hideAfter) visibility = GONE
            return
        }
        animate()
            .alpha(0f)
            .setDuration(durationMs)
            .setInterpolator(fadeInterpolator)
            .withEndAction {
                fadingOut = false
                clear()
                if (hideAfter) visibility = GONE
            }
            .start()
    }

    fun setBitmapDirect(source: Bitmap) {
        if (source.isRecycled) return
        synchronized(lock) {
            displayBitmap = source
            hasContent = true
        }
        if (visibility != VISIBLE) visibility = VISIBLE
        if (pendingFadeIn || (!fadingOut && alpha < 0.99f)) {
            fadeInOverlay()
        }
        invalidate()
    }

    fun updateBitmap(source: Bitmap) {
        if (source.isRecycled) return
        synchronized(lock) {
            val cur = displayBitmap
            if (cur == null || cur.isRecycled ||
                cur.width != source.width ||
                cur.height != source.height) {
                displayBitmap = source.copy(Bitmap.Config.ARGB_8888, true)
            } else {
                val canvas = Canvas(cur)
                canvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                canvas.drawBitmap(source, 0f, 0f, null)
            }
            hasContent = true
        }
        if (visibility != VISIBLE) visibility = VISIBLE
        invalidate()
    }

    fun clear() {
        synchronized(lock) {
            if (!hasContent) return
            hasContent = false
        }
        invalidate()
    }

    fun detachBitmap() {
        synchronized(lock) {
            displayBitmap = null
            hasContent = false
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        synchronized(lock) {
            if (!hasContent) return
            val bmp = displayBitmap ?: return
            if (bmp.isRecycled) return
            srcRect.set(0, 0, bmp.width, bmp.height)
            dstRect.set(0, 0, width, height)
            canvas.drawBitmap(bmp, srcRect, dstRect, paint)
        }
    }
}
