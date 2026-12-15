package com.example.system.shortcuts

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.util.VideoPlaybackRecord

object ViauraShortcuts {
    private const val ID_RESUME_LAST = "dynamic_resume_last"

    fun updateResumeShortcut(context: Context, record: VideoPlaybackRecord?) {
        val appCtx = context.applicationContext
        if (record == null || record.title.isBlank()) return
        runCatching {
            val intent = Intent(appCtx, MainActivity::class.java).apply {
                action = "com.example.viaura.ACTION_RESUME_VIDEO"
                putExtra("EXTRA_RESUME_VIDEO_PATH", record.path)
                putExtra("EXTRA_RESUME_VIDEO_URI", record.uriString)
                putExtra("EXTRA_RESUME_VIDEO_TITLE", record.title)
                putExtra("EXTRA_RESUME_VIDEO_ID", record.videoId)
            }
            val shortcut = ShortcutInfoCompat.Builder(appCtx, ID_RESUME_LAST)
                .setShortLabel("Resume")
                .setLongLabel("Resume: ${record.title.take(28)}")
                .setIcon(IconCompat.createWithResource(appCtx, R.drawable.viaura_video_library))
                .setIntent(intent)
                .build()
            ShortcutManagerCompat.setDynamicShortcuts(appCtx, listOf(shortcut))
        }
    }
}
