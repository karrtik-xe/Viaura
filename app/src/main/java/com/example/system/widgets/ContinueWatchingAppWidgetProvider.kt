package com.example.system.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.util.PlaybackHistoryManager
import com.example.util.VideoPlaybackRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ContinueWatchingAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        fun updateAll(context: Context) {
            val appCtx = context.applicationContext
            RecentVideosAppWidgetProvider.updateAll(appCtx)
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, ContinueWatchingAppWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
        }

        @Volatile private var cachedKey = ""
        @Volatile private var cachedCard: Bitmap? = null

        /** Opens the player directly on this video. */
        internal fun resumePi(context: Context, record: VideoPlaybackRecord?, reqCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (record != null) {
                    action = "com.example.viaura.ACTION_RESUME_VIDEO"
                    putExtra("EXTRA_RESUME_VIDEO_PATH", record.path)
                    putExtra("EXTRA_RESUME_VIDEO_URI", record.uriString)
                    putExtra("EXTRA_RESUME_VIDEO_TITLE", record.title)
                    putExtra("EXTRA_RESUME_VIDEO_ID", record.videoId)
                }
            }
            return PendingIntent.getActivity(context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val latest = PlaybackHistoryManager.getLastWatchedRecord(context)
            val views = RemoteViews(context.packageName, R.layout.widget_continue_watching)
            val progress = latest?.progressFraction ?: 0f
            val key = latest?.let { "${it.path}|${it.uriString}|${it.positionMs / 5000L}" }.orEmpty()

            views.setImageViewResource(R.id.widget_cw_play_btn, R.drawable.viaura_play_solid)
            views.setInt(R.id.widget_cw_play_btn, "setColorFilter", 0xFFFFFFFF.toInt())

            if (latest == null) {
                views.setTextViewText(R.id.widget_cw_title, "No recent video")
                views.setTextViewText(R.id.widget_cw_subtitle, "Tap to open Viaura")
            } else {
                views.setTextViewText(R.id.widget_cw_title, latest.title.ifBlank { latest.path.substringAfterLast('/') })
                val remMin = ((latest.durationMs - latest.positionMs).coerceAtLeast(0L) / 60_000L).toInt()
                val subtitle = if (latest.durationMs > 0L) "${(progress * 100).toInt()}% watched · ${remMin}m left" else "Resume playback"
                views.setTextViewText(R.id.widget_cw_subtitle, subtitle)
            }
            val ready = cachedCard?.takeIf { key == cachedKey && latest != null }
            views.setImageViewBitmap(R.id.widget_cw_thumb, ready ?: WidgetGlassRenderer.videoCard(null, progress, 560))

            val openPi = resumePi(context, latest, 2001)
            views.setOnClickPendingIntent(R.id.widget_continue_root, openPi)
            views.setOnClickPendingIntent(R.id.widget_cw_play_btn, openPi)
            ids.forEach { mgr.updateAppWidget(it, views) }

            if (latest != null && ready == null) {
                CoroutineScope(Dispatchers.IO).launch {
                    val frame = WidgetGlassRenderer.loadFrame(context, latest) ?: return@launch
                    val card = WidgetGlassRenderer.videoCard(frame, progress, 560)
                    cachedCard = card
                    cachedKey = key
                    val partial = RemoteViews(context.packageName, R.layout.widget_continue_watching)
                    partial.setImageViewBitmap(R.id.widget_cw_thumb, card)
                    ids.forEach { mgr.partiallyUpdateAppWidget(it, partial) }
                }
            }
        }
    }
}
