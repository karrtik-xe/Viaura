package com.example.ai

import android.app.Notification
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

/** Ref-counted dataSync service that keeps the process awake during sign-in and translation. */
class AntigravityForegroundService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Antigravity", NotificationManager.IMPORTANCE_LOW)
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.viaura_cpu)
            .setContentTitle(intent?.getStringExtra("title") ?: "Antigravity")
            .setContentText(intent?.getStringExtra("text") ?: "")
            .setOngoing(true)
            .build()
        // Must run even if release() already happened, otherwise Android kills the app.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else startForeground(ID, notification)
        synchronized(Companion) {
            instance = this
            if (refs <= 0) {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "viaura:antigravity")
                .apply { setReferenceCounted(false) }
        }
        wakeLock?.acquire(15 * 60 * 1000L)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        synchronized(Companion) { if (instance === this) instance = null }
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "viaura_antigravity"
        private const val ID = 4611
        private var refs = 0
        private var instance: AntigravityForegroundService? = null

        @Synchronized
        fun acquire(context: Context, title: String, text: String) {
            refs++
            runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, AntigravityForegroundService::class.java)
                        .putExtra("title", title).putExtra("text", text)
                )
            }
        }

        @Synchronized
        fun release(context: Context) {
            if (refs > 0) refs--
            if (refs == 0) instance?.stopSelf()
        }

        @Synchronized
        fun forceStop(context: Context) {
            refs = 0
            instance?.stopSelf()
        }
    }
}
