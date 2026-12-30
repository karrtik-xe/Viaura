package com.example.system.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.util.VideoPlaybackRecord

/**
 * Bitmap drawing for the Liquid Glass home-screen widgets (RemoteViews cannot draw these itself).
 * Used by the providers in system/widgets. See brain/categories.
 */
internal object WidgetGlassRenderer {
    private val accent = intArrayOf(0xFF38BDF8.toInt(), 0xFF818CF8.toInt(), 0xFFF472B6.toInt())

    /** A frame at the watched position of a local video, or null for online / unreadable files. */
    fun loadFrame(context: Context, record: VideoPlaybackRecord): Bitmap? {
        if (record.path.startsWith("http") || record.path.startsWith("online")) return null
        val mmr = MediaMetadataRetriever()
        return try {
            if (record.path.startsWith("/")) mmr.setDataSource(record.path)
            else mmr.setDataSource(context, Uri.parse(record.uriString))
            mmr.getFrameAtTime(record.positionMs.coerceAtLeast(1000L) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    /**
     * Video thumbnail in the video's own aspect ratio (or [forcedRatio]) with softly rounded corners, a glass edge
     * and the gradient "watched" line right under the picture.
     */
    fun videoCard(frame: Bitmap?, progress: Float, longSide: Int, forcedRatio: Float? = null): Bitmap {
        val ratio = forcedRatio ?: frame?.let { it.width.toFloat() / it.height.coerceAtLeast(1) }?.coerceIn(0.5625f, 2.4f) ?: (16f / 9f)
        val w = if (ratio >= 1f) longSide else (longSide * ratio).toInt()
        val h = if (ratio >= 1f) (longSide / ratio).toInt() else longSide
        val gap = longSide * 0.018f
        val line = longSide * 0.018f
        val out = Bitmap.createBitmap(w, (h + gap + line).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val picture = RectF(0f, 0f, w.toFloat(), h.toFloat())
        val radius = minOf(w, h) * 0.07f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (frame != null) paint.shader = cropShader(frame, picture)
        else paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF1E293B.toInt(), 0xFF312E81.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(picture, radius, radius, paint)
        glassEdge(canvas, picture, radius, longSide * 0.004f)

        val track = RectF(radius * 0.5f, h + gap, w - radius * 0.5f, h + gap + line)
        canvas.drawRoundRect(track, line, line, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40FFFFFF })
        if (progress > 0f) {
            val done = RectF(track.left, track.top, track.left + maxOf(line, track.width() * progress.coerceAtMost(1f)), track.bottom)
            canvas.drawRoundRect(done, line, line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(track.left, 0f, track.right, 0f, accent, null, Shader.TileMode.CLAMP)
            })
        }
        return out
    }

    /** Circular glass disc: artwork, readability shade, top specular sheen and a gradient progress ring. */
    fun disc(art: Bitmap, progress: Float, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val c = size / 2f
        val stroke = size * 0.035f
        val artRect = RectF(stroke * 1.6f, stroke * 1.6f, size - stroke * 1.6f, size - stroke * 1.6f)
        val r = artRect.width() / 2f
        canvas.drawCircle(c, c, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = cropShader(art, artRect) })
        canvas.drawCircle(c, c, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, size.toFloat(), intArrayOf(0x40080C18, 0x70080C18, 0xB0080C18.toInt()), null, Shader.TileMode.CLAMP)
        })
        canvas.drawOval(RectF(c - r * 0.78f, artRect.top + r * 0.04f, c + r * 0.78f, artRect.top + r * 0.62f), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, artRect.top, 0f, artRect.top + r * 0.62f, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        })
        val ring = RectF(stroke / 2f, stroke / 2f, size - stroke / 2f, size - stroke / 2f)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = 0x59FFFFFF
        }
        canvas.drawOval(ring, ringPaint)
        if (progress > 0.002f) {
            ringPaint.color = -1
            ringPaint.strokeCap = Paint.Cap.ROUND
            ringPaint.shader = SweepGradient(c, c, accent + accent[0], null)
            canvas.save()
            canvas.rotate(-90f, c, c)
            canvas.drawArc(ring, 0f, 360f * progress.coerceAtMost(1f), false, ringPaint)
            canvas.restore()
        }
        return out
    }

    /** Square artwork with rounded corners and a glass edge (poster widget). */
    fun poster(art: Bitmap, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
        val radius = size * 0.08f
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = cropShader(art, rect) })
        glassEdge(canvas, rect, radius, size * 0.006f)
        return out
    }

    private fun glassEdge(canvas: Canvas, rect: RectF, radius: Float, width: Float) {
        val inner = RectF(rect).apply { inset(width / 2f, width / 2f) }
        canvas.drawRoundRect(inner, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = width
            shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(0xA6FFFFFF.toInt(), 0x1FFFFFFF, 0x66FFFFFF), null, Shader.TileMode.CLAMP)
        })
    }

    private fun cropShader(src: Bitmap, dst: RectF): BitmapShader {
        val scale = maxOf(dst.width() / src.width, dst.height() / src.height)
        return BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate(dst.centerX() - src.width * scale / 2f, dst.centerY() - src.height * scale / 2f)
            })
        }
    }
}
