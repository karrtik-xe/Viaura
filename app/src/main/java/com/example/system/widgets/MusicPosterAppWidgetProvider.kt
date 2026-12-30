package com.example.system.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import com.example.R
import com.example.player.AudioNotificationReceiver
import com.example.player.AudioPlaybackManager

/** Large album-art Liquid Glass music widget with progress line and playback controls. */
class MusicPosterAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context)
    }

    companion object {
        @Volatile private var lastProgress = -1

        private fun ids(context: Context, mgr: AppWidgetManager) =
            mgr.getAppWidgetIds(ComponentName(context, MusicPosterAppWidgetProvider::class.java))

        private fun progress(): Int {
            val dur = AudioPlaybackManager.durationMs.value
            return if (dur > 0L) (AudioPlaybackManager.currentPositionMs.value * 200L / dur).toInt().coerceIn(0, 200) * 5 else 0
        }

        fun updateTick(context: Context) {
            val value = progress()
            if (value == lastProgress) return
            val mgr = AppWidgetManager.getInstance(context) ?: return
            val widgetIds = ids(context, mgr)
            if (widgetIds.isEmpty()) return
            lastProgress = value
            val partial = RemoteViews(context.packageName, R.layout.widget_music_poster)
            partial.setProgressBar(R.id.widget_poster_progress, 1000, value, false)
            widgetIds.forEach { mgr.partiallyUpdateAppWidget(it, partial) }
        }

        fun updateAll(context: Context) {
            val app = context.applicationContext
            val mgr = AppWidgetManager.getInstance(app) ?: return
            val widgetIds = ids(app, mgr)
            if (widgetIds.isEmpty()) return
            val track = AudioPlaybackManager.currentTrack.value
            val views = RemoteViews(app.packageName, R.layout.widget_music_poster)
            views.setTextViewText(R.id.widget_poster_title, track?.title?.ifBlank { "Viaura Music" } ?: "Viaura Music")
            views.setTextViewText(R.id.widget_poster_artist, track?.artist?.ifBlank { "Unknown Artist" } ?: "Tap to open audio library")
            views.setProgressBar(R.id.widget_poster_progress, 1000, progress(), false)
            views.setImageViewResource(
                R.id.widget_poster_play,
                if (AudioPlaybackManager.isPlaying.value) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid
            )
            views.setOnClickPendingIntent(R.id.widget_poster_root, MusicPlayerAppWidgetProvider.openPlayerPi(app, track != null, 1301))
            views.setOnClickPendingIntent(R.id.widget_poster_prev, MusicPlayerAppWidgetProvider.receiverPi(app, AudioNotificationReceiver.ACTION_PREV, 1302))
            views.setOnClickPendingIntent(R.id.widget_poster_play, MusicPlayerAppWidgetProvider.receiverPi(app, AudioNotificationReceiver.ACTION_PLAY_PAUSE, 1303))
            views.setOnClickPendingIntent(R.id.widget_poster_next, MusicPlayerAppWidgetProvider.receiverPi(app, AudioNotificationReceiver.ACTION_NEXT, 1304))

            val art = track?.let { MusicPlayerAppWidgetProvider.getCachedSourceArt(it.id) }
                ?: BitmapFactory.decodeResource(app.resources, R.mipmap.ic_launcher)
            art?.let { views.setImageViewBitmap(R.id.widget_poster_art, WidgetGlassRenderer.poster(it, 480)) }
            widgetIds.forEach { mgr.updateAppWidget(it, views) }

            if (track != null && MusicPlayerAppWidgetProvider.getCachedSourceArt(track.id) == null) {
                MusicPlayerAppWidgetProvider.loadOrCacheTrackCircleArtAsync(app, track) {
                    val source = MusicPlayerAppWidgetProvider.getCachedSourceArt(track.id) ?: return@loadOrCacheTrackCircleArtAsync
                    val partial = RemoteViews(app.packageName, R.layout.widget_music_poster)
                    partial.setImageViewBitmap(R.id.widget_poster_art, WidgetGlassRenderer.poster(source, 480))
                    widgetIds.forEach { id -> mgr.partiallyUpdateAppWidget(id, partial) }
                }
            }
        }
    }
}
