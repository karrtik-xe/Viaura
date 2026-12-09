package com.example.system.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.player.AudioNotificationReceiver
import com.example.player.AudioPlaybackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MusicPlayerAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        fun updateAll(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, MusicPlayerAppWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
        }

        private fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val track = AudioPlaybackManager.currentTrack.value
            val isPlaying = AudioPlaybackManager.isPlaying.value
            val views = RemoteViews(context.packageName, R.layout.widget_music_player)

            views.setTextViewText(R.id.widget_music_title, track?.title?.ifBlank { "Viaura Music" } ?: "Viaura Music")
            views.setTextViewText(
                R.id.widget_music_artist,
                track?.artist?.ifBlank { "Unknown Artist" } ?: "Tap to open audio library"
            )
            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (track != null) putExtra("EXTRA_OPEN_AUDIO_PLAYER", true)
                else action = "com.example.viaura.ACTION_SHORTCUT_MUSIC"
            }
            val openPi = PendingIntent.getActivity(
                context, 1001, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_music_root, openPi)

            views.setOnClickPendingIntent(R.id.widget_btn_prev, receiverPi(context, AudioNotificationReceiver.ACTION_PREV, 1002))
            views.setOnClickPendingIntent(R.id.widget_btn_play_pause, receiverPi(context, AudioNotificationReceiver.ACTION_PLAY_PAUSE, 1003))
            views.setOnClickPendingIntent(R.id.widget_btn_next, receiverPi(context, AudioNotificationReceiver.ACTION_NEXT, 1004))

            ids.forEach { mgr.updateAppWidget(it, views) }

            if (track != null && !track.path.startsWith("online")) {
                CoroutineScope(Dispatchers.IO).launch {
                    val art: Bitmap? = runCatching {
                        val mmr = MediaMetadataRetriever()
                        mmr.setDataSource(track.path)
                        val bytes = mmr.embeddedPicture
                        mmr.release()
                        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    }.getOrNull()
                    if (art != null) {
                        val scaled = Bitmap.createScaledBitmap(art, 160, 160, true)
                        views.setImageViewBitmap(R.id.widget_music_art, scaled)
                        ids.forEach { mgr.updateAppWidget(it, views) }
                    }
                }
            }
        }

        private fun receiverPi(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, AudioNotificationReceiver::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
