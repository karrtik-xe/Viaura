package com.example.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import java.util.concurrent.atomic.AtomicInteger

/**
 * Foreground service keeping network/DNS and CPU awake for Antigravity Chrome OAuth
 * and headless background subtitle translation (prevents Android 12-17 background network freeze).
 * Feature: Settings > Advanced > AI Features > Antigravity.
 * Entry point: `ai/AntigravityHubClient.kt`.
 * Documented in: `brain/categories/settings.md`.
 */
class AntigravityForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }
        val reason = intent?.getStringExtra(EXTRA_REASON)?.takeIf { it.isNotBlank() }
            ?: "Antigravity is running…"
        currentReason = reason
        val notification = buildNotification(this, reason)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "viaura:antigravity_sync")
            wl.setReferenceCounted(false)
            wl.acquire(WAKE_LOCK_TIMEOUT_MS)
            wakeLock = wl
        } catch (_: Throwable) {}
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {}
        wakeLock = null
    }

    private fun stopSelfCleanly() {
        releaseWakeLock()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Throwable) {}
        stopSelf()
    }

    companion object {
        const val CHANNEL_ID = "viaura_antigravity_sync"
        const val NOTIFICATION_ID = 15610
        private const val ACTION_START = "com.example.ai.ANTIGRAVITY_START"
        private const val ACTION_STOP = "com.example.ai.ANTIGRAVITY_STOP"
        private const val EXTRA_REASON = "reason"
        private const val WAKE_LOCK_TIMEOUT_MS = 15L * 60L * 1000L

        private val refCount = AtomicInteger(0)
        @Volatile private var currentReason: String = "Antigravity is running…"

        fun acquire(context: Context, reason: String) {
            val app = context.applicationContext
            refCount.incrementAndGet()
            currentReason = reason
            val intent = Intent(app, AntigravityForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_REASON, reason)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    app.startForegroundService(intent)
                } else {
                    app.startService(intent)
                }
            } catch (_: Throwable) {
                runCatching { app.startService(intent) }
            }
        }

        fun updateReason(context: Context, reason: String) {
            if (refCount.get() <= 0) return
            val app = context.applicationContext
            currentReason = reason
            ensureChannel(app)
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            runCatching { nm.notify(NOTIFICATION_ID, buildNotification(app, reason)) }
        }

        fun release(context: Context) {
            val remaining = refCount.decrementAndGet()
            if (remaining <= 0) {
                refCount.set(0)
                stopService(context.applicationContext)
            }
        }

        fun forceStop(context: Context) {
            refCount.set(0)
            stopService(context.applicationContext)
        }

        private fun stopService(app: Context) {
            val intent = Intent(app, AntigravityForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { app.stopService(intent) }
        }

        internal fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) != null) return
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Antigravity AI",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps sign-in and subtitle translation active in the background"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }

        private fun buildNotification(context: Context, reason: String): Notification {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            }
            val pending = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle("Viaura • Antigravity")
                .setContentText(reason)
                .setSmallIcon(R.drawable.viaura_aitranslate)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(pending)
                .build()
        }
    }
}
