package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import com.example.player.PlayerMediaTrack
import com.example.util.CustomSubtitlePersistenceManager
import com.example.util.OnlineVideoService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * Resolves playable file paths, formats timestamps, syncs Liquid Glass video bounds,
 * and persists uploaded subtitle choices on an IO background thread.
 * Feature: Video Player Host. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */

/** Tells the Liquid Glass sample (see VideoGlassBackdrop) whether Ambience glow is on: [dar] = picture width / height, 0 = off. */
@Composable
internal fun AmbienceGlassSync(source: com.example.ui.components.VideoGlassSource, dar: Float) {
    androidx.compose.runtime.SideEffect { source.ambienceDar = dar }
    androidx.compose.runtime.DisposableEffect(source) { onDispose { source.ambienceDar = 0f } }
}

fun getPlayableFilePath(context: Context, uri: Uri?, fallbackPath: String? = null): String {
    try {
        // A video inside a ZIP / TAR archive: mpv reads it through the app's own loopback server (no extraction, no copy).
        if (!fallbackPath.isNullOrBlank() && com.example.util.archive.ArchiveStore.isArchivePath(fallbackPath)) {
            return com.example.util.archive.ArchiveStreamServer.urlFor(context, fallbackPath) ?: fallbackPath
        }
        if (!fallbackPath.isNullOrBlank() && fallbackPath.startsWith(OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX)) {
            return OnlineVideoService.toWatchUrl(fallbackPath)
        }
        if (!fallbackPath.isNullOrBlank()) {
            if (fallbackPath.startsWith("/") || fallbackPath.startsWith("fd://") || fallbackPath.startsWith("http://") || fallbackPath.startsWith("https://")) {
                // A path this app is not allowed to read (scoped storage) is replaced by the content:// URI when there is one.
                val contentUri = uri
                if (fallbackPath.startsWith("/") && contentUri != null && contentUri.scheme == "content" && !File(fallbackPath).canRead()) return contentUri.toString()
                return fallbackPath
            }
            if (File(fallbackPath).exists() && File(fallbackPath).length() > 0) {
                return fallbackPath
            }
        }
        if (uri == null) return fallbackPath ?: ""

        val uriStr = uri.toString()
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                return path
            }
        }
        if (uri.scheme == "asset" || uriStr.startsWith("asset:///")) {
            val assetName = if (uriStr.startsWith("asset:///")) {
                uriStr.removePrefix("asset:///")
            } else {
                uri.path?.removePrefix("/") ?: ""
            }
            if (assetName.isNotBlank()) {
                val targetFile = File(context.cacheDir, assetName)
                if (!targetFile.exists() || targetFile.length() == 0L) {
                    try {
                        context.assets.open(assetName).use { input ->
                            targetFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                    } catch (_: Throwable) {}
                }
                if (targetFile.exists() && targetFile.length() > 0) {
                    return targetFile.absolutePath
                }
            }
        }
        if (uri.scheme == "content") {
            try {
                val projection = arrayOf(android.provider.MediaStore.Video.Media.DATA)
                val directPath = context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    val columnIndex = cursor.getColumnIndex(android.provider.MediaStore.Video.Media.DATA)
                    if (columnIndex != -1 && cursor.moveToFirst()) {
                        cursor.getString(columnIndex)
                    } else null
                }
                if (!directPath.isNullOrBlank() && File(directPath).exists() && File(directPath).length() > 0) {
                    return directPath
                }
            } catch (_: Throwable) {}

            // Use content:// URI directly so Media3 ContentDataSource handles seekable streaming on multi-GB files
            // without detaching a single-use FD that breaks after close()/re-seek.
            return uriStr
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return fallbackPath ?: ""
}

internal fun formatPlaybackTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/** Liquid Glass: reports where the native video view sits in the window (zoom / pan included) to the glass source. */
internal fun Modifier.trackVideoGlassBounds(source: com.example.ui.components.VideoGlassSource): Modifier =
    this.onGloballyPositioned {
        source.coordinates = it
        source.refreshBounds()
    }

internal val subtitlePersistMutex = kotlinx.coroutines.sync.Mutex()
private val subtitlePersistScope = kotlinx.coroutines.CoroutineScope(
    kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob()
)

/**
 * Marks the chosen uploaded subtitle(s) as selected (and the rest as not selected) for [video], then runs [saveSelection].
 * Runs on an application-level IO scope so exiting the player or switching tracks never cancels the disk commit.
 */
internal fun persistSubtitleChoiceInBackground(
    scope: kotlinx.coroutines.CoroutineScope,
    context: Context,
    video: VideoItem?,
    tracks: List<PlayerMediaTrack>,
    primaryId: Int,
    secondaryId: Int,
    saveSelection: () -> Unit
) {
    val appCtx = context.applicationContext
    subtitlePersistScope.launch {
        subtitlePersistMutex.lock()
        try {
            val selectedNames = tracks.filter { it.isExternal && (it.id == primaryId || it.id == secondaryId) }
                .map { it.originalFilename.ifBlank { it.title } }
                .filter { it.isNotBlank() }
                .toSet()
            CustomSubtitlePersistenceManager.updateAttachedSelectionFlags(
                context = appCtx,
                path = video?.path,
                videoId = video?.id ?: 0L,
                uriString = video?.uri?.toString(),
                title = video?.displayName,
                selectedNames = selectedNames
            )
            saveSelection()
        } catch (_: Throwable) {
        } finally {
            subtitlePersistMutex.unlock()
        }
    }
}
