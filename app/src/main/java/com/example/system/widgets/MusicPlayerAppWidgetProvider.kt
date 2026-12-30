package com.example.system.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.player.AudioNotificationReceiver
import com.example.player.AudioPlaybackManager
import com.example.player.AudioRepeatMode
import com.example.ui.screens.AudioTrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.URL

class MusicPlayerAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
        CompactMusicWidgetProvider.updateAll(context)
        SlimMusicWidgetProvider.updateAll(context)
        MusicPosterAppWidgetProvider.updateAll(context)
    }

    companion object {
        @Volatile private var cachedArtTrackId: Long = Long.MIN_VALUE
        @Volatile private var cachedSourceArt: Bitmap? = null
        @Volatile private var cachedLeftArt: Bitmap? = null
        @Volatile private var cachedCircleArt: Bitmap? = null
        @Volatile private var lastLyricLine: String = ""
        @Volatile private var activeFlipperChild: Int = 0

        fun updateAll(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, MusicPlayerAppWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
            CompactMusicWidgetProvider.updateAll(appCtx)
            SlimMusicWidgetProvider.updateAll(appCtx)
            MusicPosterAppWidgetProvider.updateAll(appCtx)
        }

        /**
         * Lightweight partial update invoked during playback so the lyric ViewFlipper
         * smoothly slides upward line-by-line without disturbing album art or controls.
         */
        fun updateLyricTick(context: Context) {
            val appCtx = context.applicationContext
            SlimMusicWidgetProvider.updateTick(appCtx)
            CompactMusicWidgetProvider.updateTick(appCtx)
            MusicPosterAppWidgetProvider.updateTick(appCtx)
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, MusicPlayerAppWidgetProvider::class.java))
            if (ids.isEmpty()) return

            val track = AudioPlaybackManager.currentTrack.value
            val line = resolveCurrentLyricLine(track)
            if (line == lastLyricLine) return

            val nextChild = if (activeFlipperChild == 0) 1 else 0
            activeFlipperChild = nextChild
            lastLyricLine = line

            val targetViewId = if (nextChild == 0) R.id.widget_lyric_a else R.id.widget_lyric_b
            val partial = RemoteViews(appCtx.packageName, R.layout.widget_music_player)
            partial.setTextViewText(targetViewId, line)
            partial.setDisplayedChild(R.id.widget_lyric_flipper, nextChild)
            ids.forEach { mgr.partiallyUpdateAppWidget(it, partial) }
        }

        private fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val track = AudioPlaybackManager.currentTrack.value
            val isPlaying = AudioPlaybackManager.isPlaying.value
            val repeatMode = AudioPlaybackManager.repeatMode.value
            val lyricLine = resolveCurrentLyricLine(track)

            val views = RemoteViews(context.packageName, R.layout.widget_music_player)

            views.setTextViewText(R.id.widget_music_title, track?.title?.ifBlank { "Viaura Music" } ?: "Viaura Music")
            views.setTextViewText(
                R.id.widget_music_artist,
                track?.artist?.ifBlank { "Unknown Artist" } ?: "Tap to open audio library"
            )

            // Sync lyric text into active flipper child
            val lyricChanged = lyricLine != lastLyricLine
            if (lyricChanged) {
                activeFlipperChild = if (activeFlipperChild == 0) 1 else 0
                lastLyricLine = lyricLine
            }
            views.setTextViewText(R.id.widget_lyric_a, lyricLine)
            views.setTextViewText(R.id.widget_lyric_b, lyricLine)
            views.setDisplayedChild(R.id.widget_lyric_flipper, activeFlipperChild)

            // Use Viaura's own app icons
            views.setImageViewResource(R.id.widget_btn_prev, R.drawable.viaura_arrow_left_solid)
            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (isPlaying) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid
            )
            views.setImageViewResource(R.id.widget_btn_next, R.drawable.viaura_arrow_right_solid)
            views.setImageViewResource(
                R.id.widget_btn_loop,
                if (repeatMode == AudioRepeatMode.ONE) R.drawable.viaura_repeat_one else R.drawable.viaura_repeat
            )

            views.setInt(R.id.widget_btn_prev, "setColorFilter", 0xFFFFFFFF.toInt())
            views.setInt(R.id.widget_btn_play_pause, "setColorFilter", 0xFFFFFFFF.toInt())
            views.setInt(R.id.widget_btn_next, "setColorFilter", 0xFFFFFFFF.toInt())
            val loopTint = if (repeatMode != AudioRepeatMode.OFF) 0xFF38BDF8.toInt() else 0xAAFFFFFF.toInt()
            views.setInt(R.id.widget_btn_loop, "setColorFilter", loopTint)

            views.setOnClickPendingIntent(R.id.widget_music_root, openPlayerPi(context, track != null, 1001))
            views.setOnClickPendingIntent(R.id.widget_btn_prev, receiverPi(context, AudioNotificationReceiver.ACTION_PREV, 1002))
            views.setOnClickPendingIntent(R.id.widget_btn_play_pause, receiverPi(context, AudioNotificationReceiver.ACTION_PLAY_PAUSE, 1003))
            views.setOnClickPendingIntent(R.id.widget_btn_next, receiverPi(context, AudioNotificationReceiver.ACTION_NEXT, 1004))
            views.setOnClickPendingIntent(R.id.widget_btn_loop, receiverPi(context, AudioNotificationReceiver.ACTION_REPEAT, 1005))

            if (track != null && cachedArtTrackId == track.id && cachedLeftArt != null) {
                views.setImageViewBitmap(R.id.widget_music_art, cachedLeftArt)
                ids.forEach { mgr.updateAppWidget(it, views) }
                return
            }

            if (track == null) {
                val fallback = runCatching { BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher) }.getOrNull()
                if (fallback != null) {
                    views.setImageViewBitmap(R.id.widget_music_art, centerCropRounded(fallback, 260, 44f))
                }
                ids.forEach { mgr.updateAppWidget(it, views) }
                return
            }

            ids.forEach { mgr.updateAppWidget(it, views) }

            val targetTrackId = track.id
            CoroutineScope(Dispatchers.IO).launch {
                val decoded = loadTrackArtwork(track) ?: runCatching {
                    BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
                }.getOrNull()
                if (decoded != null && AudioPlaybackManager.currentTrack.value?.id == targetTrackId) {
                    val leftBmp = centerCropRounded(decoded, 260, 44f)
                    val circleBmp = centerCropCircle(decoded, 240)
                    cachedArtTrackId = targetTrackId
                    cachedSourceArt = decoded
                    cachedLeftArt = leftBmp
                    cachedCircleArt = circleBmp

                    val partial = RemoteViews(context.packageName, R.layout.widget_music_player)
                    partial.setImageViewBitmap(R.id.widget_music_art, leftBmp)
                    ids.forEach { mgr.partiallyUpdateAppWidget(it, partial) }
                    CompactMusicWidgetProvider.applyCachedCircleBitmap(context, targetTrackId, circleBmp)
                    SlimMusicWidgetProvider.applySourceArt(context, targetTrackId, decoded)
                }
            }
        }

        internal fun resolveCurrentLyricLine(track: AudioTrackItem?): String {
            if (track == null) return "♪ Tap to play your music"
            val model = AudioPlaybackManager.lyricsModel.value
            val posMs = AudioPlaybackManager.currentPositionMs.value
            val synced = model?.synced
            if (!synced.isNullOrEmpty()) {
                var active = ""
                for (entry in synced) {
                    if (entry.time.toLong() <= posMs + 180L) {
                        val t = entry.line.trim()
                        if (t.isNotEmpty()) active = t
                    } else break
                }
                if (active.isNotEmpty()) return "♪ $active"
                val first = synced.firstOrNull { it.line.isNotBlank() }?.line?.trim().orEmpty()
                if (first.isNotEmpty()) return "♪ $first"
            }
            val plain = model?.plain?.firstOrNull { it.isNotBlank() }?.trim()
                ?: track.lyricsText.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("[") }
            if (!plain.isNullOrBlank()) return "♪ $plain"
            val fmt = track.format.ifBlank { "AUDIO" }.uppercase()
            return "♪ • $fmt"
        }

        internal fun getCachedCircleArt(trackId: Long): Bitmap? =
            if (cachedArtTrackId == trackId) cachedCircleArt else null

        internal fun getCachedSourceArt(trackId: Long): Bitmap? =
            if (cachedArtTrackId == trackId) cachedSourceArt else null

        internal fun loadOrCacheTrackCircleArtAsync(
            context: Context,
            track: AudioTrackItem,
            onReady: (Bitmap) -> Unit
        ) {
            val cached = getCachedCircleArt(track.id)
            if (cached != null) {
                onReady(cached)
                return
            }
            val targetId = track.id
            CoroutineScope(Dispatchers.IO).launch {
                val decoded = loadTrackArtwork(track) ?: runCatching {
                    BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
                }.getOrNull()
                if (decoded != null && AudioPlaybackManager.currentTrack.value?.id == targetId) {
                    val leftBmp = centerCropRounded(decoded, 260, 44f)
                    val circleBmp = centerCropCircle(decoded, 240)
                    cachedArtTrackId = targetId
                    cachedSourceArt = decoded
                    cachedLeftArt = leftBmp
                    cachedCircleArt = circleBmp
                    onReady(circleBmp)
                }
            }
        }

        private fun loadTrackArtwork(track: AudioTrackItem): Bitmap? {
            if (!track.path.startsWith("online")) {
                val embedded = runCatching {
                    val mmr = MediaMetadataRetriever()
                    mmr.setDataSource(track.path)
                    val bytes = mmr.embeddedPicture
                    mmr.release()
                    bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                }.getOrNull()
                if (embedded != null) return embedded
            }
            val thumb = track.thumbnailUrl?.takeIf { it.startsWith("http") }
            if (thumb != null) {
                val remote = runCatching {
                    URL(thumb).openConnection().apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }.getInputStream().use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
                if (remote != null) return remote
            }
            return null
        }

        internal fun centerCropRounded(src: Bitmap, sizePx: Int, cornerRadiusPx: Float): Bitmap {
            val square = centerCropSquare(src, sizePx)
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val path = Path()
            path.addRoundRect(
                RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()),
                cornerRadiusPx,
                cornerRadiusPx,
                Path.Direction.CW
            )
            canvas.drawPath(path, paint)
            return out
        }

        internal fun centerCropCircle(src: Bitmap, sizePx: Int): Bitmap {
            val square = centerCropSquare(src, sizePx)
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val r = sizePx / 2f
            canvas.drawCircle(r, r, r, paint)
            return out
        }

        private fun centerCropSquare(src: Bitmap, sizePx: Int): Bitmap {
            val w = src.width.coerceAtLeast(1)
            val h = src.height.coerceAtLeast(1)
            val minSide = minOf(w, h)
            val x = (w - minSide) / 2
            val y = (h - minSide) / 2
            val cropped = Bitmap.createBitmap(src, x, y, minSide, minSide)
            return Bitmap.createScaledBitmap(cropped, sizePx, sizePx, true)
        }

        internal fun openPlayerPi(context: Context, hasTrack: Boolean, reqCode: Int): PendingIntent {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (hasTrack) putExtra("EXTRA_OPEN_AUDIO_PLAYER", true)
                else action = "com.example.viaura.ACTION_SHORTCUT_MUSIC"
            }
            return PendingIntent.getActivity(
                context, reqCode, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        internal fun receiverPi(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, AudioNotificationReceiver::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
