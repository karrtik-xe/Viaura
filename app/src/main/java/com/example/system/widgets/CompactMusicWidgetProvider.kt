package com.example.system.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import com.example.R
import com.example.player.AudioNotificationReceiver
import com.example.player.AudioPlaybackManager

/**
 * Compact circular Liquid Glass mini music widget without lyrics.
 */
class CompactMusicWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        @Volatile private var lastBucket = -1

        private fun progress(): Float {
            val dur = AudioPlaybackManager.durationMs.value
            return if (dur > 0L) (AudioPlaybackManager.currentPositionMs.value.toFloat() / dur).coerceIn(0f, 1f) else 0f
        }

        /** Moves the progress ring during playback (90 steps per song). */
        fun updateTick(context: Context) {
            val track = AudioPlaybackManager.currentTrack.value ?: return
            val bucket = (progress() * 90f).toInt()
            if (bucket == lastBucket) return
            lastBucket = bucket
            val art = MusicPlayerAppWidgetProvider.getCachedSourceArt(track.id) ?: return
            applyArt(context, art)
        }

        private fun applyArt(context: Context, art: Bitmap) {
            val mgr = AppWidgetManager.getInstance(context) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(context, CompactMusicWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val partial = RemoteViews(context.packageName, R.layout.widget_music_compact)
            partial.setImageViewBitmap(R.id.widget_compact_art, WidgetGlassRenderer.disc(art, progress(), 360))
            ids.forEach { mgr.partiallyUpdateAppWidget(it, partial) }
        }

        fun updateAll(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, CompactMusicWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
        }

        internal fun applyCachedCircleBitmap(context: Context, trackId: Long, circleBmp: Bitmap) {
            if (AudioPlaybackManager.currentTrack.value?.id != trackId) return
            applyArt(context.applicationContext, MusicPlayerAppWidgetProvider.getCachedSourceArt(trackId) ?: circleBmp)
        }

        private fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val track = AudioPlaybackManager.currentTrack.value
            val isPlaying = AudioPlaybackManager.isPlaying.value
            val views = RemoteViews(context.packageName, R.layout.widget_music_compact)

            views.setTextViewText(R.id.widget_compact_title, track?.title?.ifBlank { "Viaura" } ?: "Viaura")
            views.setTextViewText(R.id.widget_compact_artist, track?.artist?.ifBlank { "Music" } ?: "Tap to play")

            views.setImageViewResource(R.id.widget_compact_prev, R.drawable.viaura_arrow_left_solid)
            views.setImageViewResource(
                R.id.widget_compact_play_pause,
                if (isPlaying) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid
            )
            views.setImageViewResource(R.id.widget_compact_next, R.drawable.viaura_arrow_right_solid)

            views.setInt(R.id.widget_compact_prev, "setColorFilter", 0xFFFFFFFF.toInt())
            views.setInt(R.id.widget_compact_play_pause, "setColorFilter", 0xFFFFFFFF.toInt())
            views.setInt(R.id.widget_compact_next, "setColorFilter", 0xFFFFFFFF.toInt())

            views.setOnClickPendingIntent(
                R.id.widget_compact_root,
                MusicPlayerAppWidgetProvider.openPlayerPi(context, track != null, 1101)
            )
            views.setOnClickPendingIntent(
                R.id.widget_compact_prev,
                MusicPlayerAppWidgetProvider.receiverPi(context, AudioNotificationReceiver.ACTION_PREV, 1102)
            )
            views.setOnClickPendingIntent(
                R.id.widget_compact_play_pause,
                MusicPlayerAppWidgetProvider.receiverPi(context, AudioNotificationReceiver.ACTION_PLAY_PAUSE, 1103)
            )
            views.setOnClickPendingIntent(
                R.id.widget_compact_next,
                MusicPlayerAppWidgetProvider.receiverPi(context, AudioNotificationReceiver.ACTION_NEXT, 1104)
            )

            if (track == null) {
                val fallback = runCatching { BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher) }.getOrNull()
                if (fallback != null) {
                    views.setImageViewBitmap(R.id.widget_compact_art, WidgetGlassRenderer.disc(fallback, 0f, 360))
                }
                ids.forEach { mgr.updateAppWidget(it, views) }
                return
            }

            val cached = MusicPlayerAppWidgetProvider.getCachedSourceArt(track.id)
            if (cached != null) {
                views.setImageViewBitmap(R.id.widget_compact_art, WidgetGlassRenderer.disc(cached, progress(), 360))
                ids.forEach { mgr.updateAppWidget(it, views) }
                return
            }

            ids.forEach { mgr.updateAppWidget(it, views) }
            MusicPlayerAppWidgetProvider.loadOrCacheTrackCircleArtAsync(context, track) { bmp ->
                applyCachedCircleBitmap(context, track.id, bmp)
            }
        }
    }
}
