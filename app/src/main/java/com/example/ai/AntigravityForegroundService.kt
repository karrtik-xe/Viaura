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

/** Ref-counted dataSync service (upgrades to mediaProjection while AI call screen share is active). */
class AntigravityForegroundService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var projectionActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_UPGRADE_PROJECTION -> projectionActive = true
            ACTION_DOWNGRADE_PROJECTION -> projectionActive = false
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Antigravity", NotificationManager.IMPORTANCE_LOW)
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.viaura_cpu)
            .setContentTitle(intent?.getStringExtra("title") ?: if (projectionActive) "Viaura Screen Share" else "Antigravity")
            .setContentText(intent?.getStringExtra("text") ?: if (projectionActive) "Sharing screen with Viaura AI" else "")
            .setOngoing(true)
            .build()
        // Must run even if release() already happened, otherwise Android kills the app.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (projectionActive) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            runCatching { startForeground(ID, notification, type) }
                .onFailure {
                    projectionActive = false
                    startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                }
        } else startForeground(ID, notification)
        synchronized(Companion) {
            instance = this
            isProjectionForeground = projectionActive
            val pending = onProjectionReady
            if (intent?.action == ACTION_UPGRADE_PROJECTION && pending != null) {
                onProjectionReady = null
                pending.invoke(projectionActive)
            }
            if (refs <= 0 && !projectionActive) {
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
        synchronized(Companion) {
            if (instance === this) instance = null
            isProjectionForeground = false
            onProjectionReady = null
        }
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "viaura_antigravity"
        private const val ID = 4611
        const val ACTION_UPGRADE_PROJECTION = "com.example.ai.ACTION_UPGRADE_PROJECTION"
        const val ACTION_DOWNGRADE_PROJECTION = "com.example.ai.ACTION_DOWNGRADE_PROJECTION"
        private var refs = 0
        private var instance: AntigravityForegroundService? = null
        @Volatile private var isProjectionForeground = false
        private var onProjectionReady: ((Boolean) -> Unit)? = null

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
        fun upgradeForMediaProjection(context: Context, onReady: (Boolean) -> Unit) {
            if (isProjectionForeground && instance != null) {
                onReady(true)
                return
            }
            onProjectionReady = onReady
            runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, AntigravityForegroundService::class.java)
                        .setAction(ACTION_UPGRADE_PROJECTION)
                        .putExtra("title", "Viaura AI Screen Share")
                        .putExtra("text", "Sharing screen with Viaura AI")
                )
            }.onFailure {
                onProjectionReady = null
                onReady(false)
            }
        }

        @Synchronized
        fun downgradeFromMediaProjection(context: Context) {
            isProjectionForeground = false
            onProjectionReady = null
            if (instance == null) return
            runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, AntigravityForegroundService::class.java)
                        .setAction(ACTION_DOWNGRADE_PROJECTION)
                )
            }
        }

        @Synchronized
        fun release(context: Context) {
            if (refs > 0) refs--
            if (refs == 0 && !isProjectionForeground) instance?.stopSelf()
        }

        @Synchronized
        fun forceStop(context: Context) {
            refs = 0
            isProjectionForeground = false
            onProjectionReady = null
            instance?.stopSelf()
        }
    }
}
