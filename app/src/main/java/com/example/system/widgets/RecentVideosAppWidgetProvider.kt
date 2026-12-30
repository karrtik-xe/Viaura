package com.example.system.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.example.R
import com.example.util.PlaybackHistoryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Liquid Glass shelf of the three last watched videos; a tap resumes that video. */
class RecentVideosAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context)
    }

    companion object {
        private val items = intArrayOf(R.id.widget_recent_item1, R.id.widget_recent_item2, R.id.widget_recent_item3)
        private val thumbs = intArrayOf(R.id.widget_recent_thumb1, R.id.widget_recent_thumb2, R.id.widget_recent_thumb3)
        private val titles = intArrayOf(R.id.widget_recent_title1, R.id.widget_recent_title2, R.id.widget_recent_title3)

        fun updateAll(context: Context) {
            val app = context.applicationContext
            val mgr = AppWidgetManager.getInstance(app) ?: return
            val widgetIds = mgr.getAppWidgetIds(ComponentName(app, RecentVideosAppWidgetProvider::class.java))
            if (widgetIds.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                val records = PlaybackHistoryManager.getAllPlaybackRecords(app).take(items.size)
                val views = RemoteViews(app.packageName, R.layout.widget_recent_videos)
                views.setOnClickPendingIntent(R.id.widget_recent_root, ContinueWatchingAppWidgetProvider.resumePi(app, null, 2100))
                items.indices.forEach { i ->
                    val record = records.getOrNull(i)
                    views.setViewVisibility(items[i], if (record == null) View.INVISIBLE else View.VISIBLE)
                    if (record != null) {
                        val frame = WidgetGlassRenderer.loadFrame(app, record)
                        // small bitmaps: all three travel to the launcher in one transaction
                        views.setImageViewBitmap(thumbs[i], WidgetGlassRenderer.videoCard(frame, record.progressFraction, 280, 4f / 3f))
                        views.setTextViewText(titles[i], record.title)
                        views.setOnClickPendingIntent(items[i], ContinueWatchingAppWidgetProvider.resumePi(app, record, 2101 + i))
                    }
                }
                widgetIds.forEach { mgr.updateAppWidget(it, views) }
            }
        }
    }
}
