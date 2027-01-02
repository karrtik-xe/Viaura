package com.example.subtitles.generate

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps the process and CPU awake while subtitles are generated or translated, and shows progress. */
class SubtitleTaskForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Subtitles", NotificationManager.IMPORTANCE_LOW))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID, notification(0, "Working on subtitles"), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ID, notification(0, "Working on subtitles"))
        }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "viaura:subtitles")
                .apply { setReferenceCounted(false) }
        }
        if (watcher?.isActive != true) {
            watcher = scope.launch {
                while (true) {
                    val active = SubtitleBackgroundTasks.tasks.value.values.filter { !it.done && it.error == null }
                    if (active.isEmpty()) break
                    wakeLock?.acquire(10 * 60 * 1000L)
                    val first = active.first()
                    val verb = if (first.isTranslation) "Translating" else "Generating"
                    val more = if (active.size > 1) " (+${active.size - 1})" else ""
                    manager.notify(ID, notification(first.percent, "$verb subtitles ${first.percent}%$more"))
                    delay(1_000L)
                }
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(percent: Int, text: String) =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.viaura_cpu)
            .setContentTitle("Viaura subtitles")
            .setContentText(text)
            .setProgress(100, percent, percent <= 0)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "viaura_subtitle_tasks"
        private const val ID = 7421

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, SubtitleTaskForegroundService::class.java))
            }
        }
    }
}
