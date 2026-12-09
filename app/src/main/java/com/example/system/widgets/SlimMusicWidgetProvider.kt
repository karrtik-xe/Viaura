package com.example.system.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.widget.RemoteViews
import com.example.R
import com.example.player.AudioNotificationReceiver
import com.example.player.AudioPlaybackManager

/**
 * Slim, long rounded-rectangle Liquid Glass music widget:
 * circular thumbnail wrapped in a circular playback progress ring on the left,
 * song title / artist / animated live lyrics in the middle, and play/pause on the right.
 */
class SlimMusicWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        @Volatile private var lastLyricLine: String = ""
        @Volatile private var activeFlipperChild: Int = 0
        @Volatile private var lastProgressBucket: Int = -1

        fun updateAll(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, SlimMusicWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
        }

        /**
         * Updates the slim widget's lyric ViewFlipper and circular progress ring during playback.
         */
        fun updateTick(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, SlimMusicWidgetProvider::class.java))
            if (ids.isEmpty()) return

            val track = AudioPlaybackManager.currentTrack.value
            val line = MusicPlayerAppWidgetProvider.resolveCurrentLyricLine(track)
            val progress = currentProgressFraction()
            val bucket = (progress * 120f).toInt()
            val lyricChanged = line != lastLyricLine
            val progressChanged = bucket != lastProgressBucket
            if (!lyricChanged && !progressChanged) return

            val partial = RemoteViews(appCtx.packageName, R.layout.widget_music_slim)
            if (lyricChanged) {
                val nextChild = if (activeFlipperChild == 0) 1 else 0
                activeFlipperChild = nextChild
                lastLyricLine = line
                val targetId = if (nextChild == 0) R.id.widget_slim_lyric_a else R.id.widget_slim_lyric_b
                partial.setTextViewText(targetId, line)
                partial.setDisplayedChild(R.id.widget_slim_lyric_flipper, nextChild)
            }
            if (progressChanged) {
                lastProgressBucket = bucket
                val raw = track?.let { MusicPlayerAppWidgetProvider.getCachedSourceArt(it.id) }
                    ?: runCatching { BitmapFactory.decodeResource(appCtx.resources, R.mipmap.ic_launcher) }.getOrNull()
                if (raw != null) {
                    partial.setImageViewBitmap(R.id.widget_slim_art_ring, renderCircularArtWithProgress(raw, progress, 180))
                }
            }
            ids.forEach { mgr.partiallyUpdateAppWidget(it, partial) }
        }

        internal fun applySourceArt(context: Context, trackId: Long, sourceBmp: Bitmap) {
            if (AudioPlaybackManager.currentTrack.value?.id != trackId) return
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, SlimMusicWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val progress = currentProgressFraction()
            val partial = RemoteViews(appCtx.packageName, R.layout.widget_music_slim)
            partial.setImageViewBitmap(R.id.widget_slim_art_ring, renderCircularArtWithProgress(sourceBmp, progress, 180))
            ids.forEach { mgr.partiallyUpdateAppWidget(it, partial) }
        }

        private fun currentProgressFraction(): Float {
            val dur = AudioPlaybackManager.durationMs.value
            val pos = AudioPlaybackManager.currentPositionMs.value
            return if (dur > 0L) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
        }

        private fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val track = AudioPlaybackManager.currentTrack.value
            val isPlaying = AudioPlaybackManager.isPlaying.value
            val lyricLine = MusicPlayerAppWidgetProvider.resolveCurrentLyricLine(track)
            val progress = currentProgressFraction()
            lastProgressBucket = (progress * 120f).toInt()

            val views = RemoteViews(context.packageName, R.layout.widget_music_slim)
            views.setTextViewText(R.id.widget_slim_title, track?.title?.ifBlank { "Viaura Music" } ?: "Viaura Music")
            views.setTextViewText(
                R.id.widget_slim_artist,
                track?.artist?.ifBlank { "Unknown Artist" } ?: "Tap to open audio library"
            )

            if (lyricLine != lastLyricLine) {
                activeFlipperChild = if (activeFlipperChild == 0) 1 else 0
                lastLyricLine = lyricLine
            }
            views.setTextViewText(R.id.widget_slim_lyric_a, lyricLine)
            views.setTextViewText(R.id.widget_slim_lyric_b, lyricLine)
            views.setDisplayedChild(R.id.widget_slim_lyric_flipper, activeFlipperChild)

            views.setImageViewResource(
                R.id.widget_slim_play_pause,
                if (isPlaying) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid
            )
            views.setInt(R.id.widget_slim_play_pause, "setColorFilter", 0xFFFFFFFF.toInt())

            views.setOnClickPendingIntent(
                R.id.widget_slim_root,
                MusicPlayerAppWidgetProvider.openPlayerPi(context, track != null, 1201)
            )
            views.setOnClickPendingIntent(
                R.id.widget_slim_play_pause,
                MusicPlayerAppWidgetProvider.receiverPi(context, AudioNotificationReceiver.ACTION_PLAY_PAUSE, 1202)
            )

            if (track == null) {
                val fallback = runCatching { BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher) }.getOrNull()
                if (fallback != null) {
                    views.setImageViewBitmap(R.id.widget_slim_art_ring, renderCircularArtWithProgress(fallback, 0f, 180))
                }
                ids.forEach { mgr.updateAppWidget(it, views) }
                return
            }

            val cached = MusicPlayerAppWidgetProvider.getCachedSourceArt(track.id)
            if (cached != null) {
                views.setImageViewBitmap(R.id.widget_slim_art_ring, renderCircularArtWithProgress(cached, progress, 180))
                ids.forEach { mgr.updateAppWidget(it, views) }
                return
            }

            ids.forEach { mgr.updateAppWidget(it, views) }
            MusicPlayerAppWidgetProvider.loadOrCacheTrackCircleArtAsync(context, track) { _ ->
                MusicPlayerAppWidgetProvider.getCachedSourceArt(track.id)?.let { src ->
                    applySourceArt(context, track.id, src)
                }
            }
        }

        private fun renderCircularArtWithProgress(src: Bitmap, progress: Float, sizePx: Int): Bitmap {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val stroke = sizePx * 0.065f
            val inset = stroke * 0.7f
            val ringRect = RectF(inset, inset, sizePx - inset, sizePx - inset)

            // Subtle glass track ring
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                color = 0x3DFFFFFF
            }
            canvas.drawArc(ringRect, 0f, 360f, false, trackPaint)

            // Liquid Glass gradient sweep progress arc around the circular thumbnail
            if (progress > 0.002f) {
                val progPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    strokeCap = Paint.Cap.ROUND
                    shader = SweepGradient(
                        sizePx / 2f,
                        sizePx / 2f,
                        intArrayOf(0xFF38BDF8.toInt(), 0xFF818CF8.toInt(), 0xFFF472B6.toInt(), 0xFF38BDF8.toInt()),
                        floatArrayOf(0f, 0.35f, 0.7f, 1f)
                    )
                }
                canvas.save()
                canvas.rotate(-90f, sizePx / 2f, sizePx / 2f)
                canvas.drawArc(ringRect, 0f, (progress.coerceIn(0f, 1f) * 360f), false, progPaint)
                canvas.restore()
            }

            // Inner circular album artwork with clean breathing margin inside the ring
            val artMargin = stroke * 1.65f
            val artSize = (sizePx - artMargin * 2f).toInt().coerceAtLeast(16)
            val w = src.width.coerceAtLeast(1)
            val h = src.height.coerceAtLeast(1)
            val minSide = minOf(w, h)
            val cropped = Bitmap.createBitmap(src, (w - minSide) / 2, (h - minSide) / 2, minSide, minSide)
            val scaled = Bitmap.createScaledBitmap(cropped, artSize, artSize, true)

            val artPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            canvas.save()
            canvas.translate(artMargin, artMargin)
            val r = artSize / 2f
            canvas.drawCircle(r, r, r, artPaint)
            canvas.restore()

            return out
        }
    }
}
