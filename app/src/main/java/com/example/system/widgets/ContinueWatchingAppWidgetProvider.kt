package com.example.system.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.util.PlaybackHistoryManager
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
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, ContinueWatchingAppWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
        }

        private fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val latest = PlaybackHistoryManager.getLastWatchedRecord(context)
            val views = RemoteViews(context.packageName, R.layout.widget_continue_watching)

            views.setImageViewResource(R.id.widget_cw_play_btn, R.drawable.viaura_play_solid)
            views.setInt(R.id.widget_cw_play_btn, "setColorFilter", 0xFFFFFFFF.toInt())

            if (latest == null) {
                views.setTextViewText(R.id.widget_cw_title, "No recent video")
                views.setTextViewText(R.id.widget_cw_subtitle, "Tap to open Viaura")
                views.setProgressBar(R.id.widget_cw_progress, 100, 0, false)
            } else {
                views.setTextViewText(R.id.widget_cw_title, latest.title.ifBlank { latest.path.substringAfterLast('/') })
                val pct = if (latest.durationMs > 0L) ((latest.positionMs * 100L) / latest.durationMs).toInt().coerceIn(0, 100) else 0
                val remMs = (latest.durationMs - latest.positionMs).coerceAtLeast(0L)
                val remMin = (remMs / 60_000L).toInt()
                val subtitle = if (latest.durationMs > 0L) "$pct% watched · ${remMin}m left" else "Resume playback"
                views.setTextViewText(R.id.widget_cw_subtitle, subtitle)
                views.setProgressBar(R.id.widget_cw_progress, 100, pct, false)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (latest != null) {
                    action = "com.example.viaura.ACTION_RESUME_VIDEO"
                    putExtra("EXTRA_RESUME_VIDEO_PATH", latest.path)
                    putExtra("EXTRA_RESUME_VIDEO_URI", latest.uriString)
                    putExtra("EXTRA_RESUME_VIDEO_TITLE", latest.title)
                    putExtra("EXTRA_RESUME_VIDEO_ID", latest.videoId)
                }
            }
            val openPi = PendingIntent.getActivity(
                context, 2001, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_continue_root, openPi)
            views.setOnClickPendingIntent(R.id.widget_cw_play_btn, openPi)

            ids.forEach { mgr.updateAppWidget(it, views) }

            if (latest != null && !latest.path.startsWith("http") && !latest.path.startsWith("online")) {
                CoroutineScope(Dispatchers.IO).launch {
                    val bmp = runCatching {
                        val mmr = MediaMetadataRetriever()
                        if (latest.path.startsWith("/")) mmr.setDataSource(latest.path)
                        else if (latest.uriString.isNotBlank()) mmr.setDataSource(context, Uri.parse(latest.uriString))
                        val frame = mmr.getFrameAtTime(latest.positionMs.coerceAtLeast(1000L) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        mmr.release()
                        frame
                    }.getOrNull()
                    if (bmp != null) {
                        val rounded = roundLandscapeThumbnail(bmp, 480, 270, 32f)
                        val partial = RemoteViews(context.packageName, R.layout.widget_continue_watching)
                        partial.setImageViewBitmap(R.id.widget_cw_thumb, rounded)
                        ids.forEach { mgr.partiallyUpdateAppWidget(it, partial) }
                    }
                }
            }
        }

        private fun roundLandscapeThumbnail(src: Bitmap, targetW: Int, targetH: Int, cornerRadiusPx: Float): Bitmap {
            val sw = src.width.coerceAtLeast(1)
            val sh = src.height.coerceAtLeast(1)
            val scale = maxOf(targetW.toFloat() / sw, targetH.toFloat() / sh)
            val scaledW = (sw * scale).toInt().coerceAtLeast(targetW)
            val scaledH = (sh * scale).toInt().coerceAtLeast(targetH)
            val scaled = Bitmap.createScaledBitmap(src, scaledW, scaledH, true)
            val cropped = Bitmap.createBitmap(scaled, (scaledW - targetW) / 2, (scaledH - targetH) / 2, targetW, targetH)
            val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(cropped, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()), cornerRadiusPx, cornerRadiusPx, paint)
            return out
        }
    }
}
