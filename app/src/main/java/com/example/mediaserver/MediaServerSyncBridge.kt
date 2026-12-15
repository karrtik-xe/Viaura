package com.example.mediaserver

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks active media-server stream URLs and syncs playback progress back to Jellyfin/Emby/Plex.
 * Feature: Jellyfin / Emby / Plex Media Server integration.
 * Entry point: `mediaserver/MediaServerApiClient.kt`.
 * Documented in: `brain/categories/network-and-media-server.md`.
 */
object MediaServerSyncBridge {
    private data class ActiveMapping(
        val account: MediaServerAccount,
        val itemId: String,
        val durationMs: Long
    )

    private val mappings = ConcurrentHashMap<String, ActiveMapping>()
    private val lastSyncMs = ConcurrentHashMap<String, Long>()
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun registerActiveStream(streamUrl: String, account: MediaServerAccount, itemId: String, durationMs: Long) {
        mappings[streamUrl] = ActiveMapping(account, itemId, durationMs)
    }

    fun onPlaybackPosition(context: Context, path: String, positionMs: Long, durationMs: Long, isStopped: Boolean) {
        val m = mappings[path] ?: return
        val now = System.currentTimeMillis()
        val prev = lastSyncMs[path] ?: 0L
        if (!isStopped && now - prev < 10_000L) return
        lastSyncMs[path] = now
        val appCtx = context.applicationContext
        syncScope.launch {
            MediaServerApiClient.reportProgress(
                context = appCtx,
                account = m.account,
                itemId = m.itemId,
                positionMs = positionMs,
                durationMs = if (durationMs > 0L) durationMs else m.durationMs,
                isStopped = isStopped
            )
        }
    }
}
