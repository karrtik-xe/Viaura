package com.example


import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.ui.components.toOnlineVideoItem
import com.example.ui.screens.VideoItem

/**
 * Incoming intent routing (shortcuts, recent resume, VIEW URIs & shared YouTube/Spotify links) for [MainActivity].
 * Feature: App entry point & intent dispatch (`MainActivity`).
 * Entry point: `app/AppEntryActivity.kt`.
 * Documented in: `brain/categories/app-core.md`.
 */
internal fun MainActivity.handleIncomingIntent(intent: Intent?) {
    if (intent == null) return
    if (intent.getBooleanExtra("EXTRA_OPEN_AUDIO_PLAYER", false)) {
        com.example.player.AudioPlaybackManager.openFullScreen()
    }
    val action = intent.action ?: return
    when (action) {
        "com.example.viaura.ACTION_SHORTCUT_MUSIC" -> {
            viewModel.lastBottomTabName = "MUSIC"
            viewModel.shortcutTabRequest.value = "MUSIC"
            return
        }
        "com.example.viaura.ACTION_SHORTCUT_SEARCH" -> {
            viewModel.lastBottomTabName = "HOME"
            viewModel.homeSearchActive = true
            viewModel.shortcutTabRequest.value = "HOME"
            viewModel.shortcutSearchRequest.value = true
            return
        }
        "com.example.viaura.ACTION_SHORTCUT_NETWORK" -> {
            viewModel.lastBottomTabName = "NETWORK"
            viewModel.shortcutTabRequest.value = "NETWORK"
            return
        }
        "com.example.viaura.ACTION_RESUME_VIDEO" -> {
            val rPath = intent.getStringExtra("EXTRA_RESUME_VIDEO_PATH").orEmpty()
            val rUriStr = intent.getStringExtra("EXTRA_RESUME_VIDEO_URI").orEmpty()
            val rTitle = intent.getStringExtra("EXTRA_RESUME_VIDEO_TITLE").orEmpty()
            val rId = intent.getLongExtra("EXTRA_RESUME_VIDEO_ID", 0L)
            if (rPath.isNotBlank() || rUriStr.isNotBlank()) {
                val uri = if (rUriStr.isNotBlank()) Uri.parse(rUriStr) else Uri.fromFile(java.io.File(rPath))
                val isNet = rPath.startsWith("http")
                val video = com.example.ui.screens.VideoItem(
                    id = rId,
                    uri = uri,
                    displayName = rTitle.ifBlank { rPath.substringAfterLast('/') },
                    path = rPath,
                    sizeBytes = 0L,
                    durationMs = 0L,
                    dateModified = System.currentTimeMillis() / 1000L,
                    isOnline = isNet,
                    isDirectStream = isNet
                )
                viewModel.startPlaying(video, listOf(video))
                return
            }
        }
    }
    if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) {
        return
    }

    // magnet link / .torrent file or link: the torrent file picker (play or download; the same Intent object is handed to a re-created
    // Activity after rotation, so it is handled only once)
    com.example.torrent.torrentSourceFromIntent(intent)?.let { torrentSource ->
        if (intent.getBooleanExtra("viaura_torrent_handled", false)) return
        intent.putExtra("viaura_torrent_handled", true)
        com.example.torrent.TorrentPickerState.open(torrentSource)
        return
    }

    // Check if a shared link from YouTube Music / Spotify / YouTube was received
    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        ?: intent.clipData?.getItemAt(0)?.text?.toString()
        ?: intent.dataString

    val extractedUrl = com.example.util.OnlineMusicService.extractUrlFromText(sharedText)
    val lowerSharedUrl = extractedUrl.orEmpty().lowercase(java.util.Locale.ROOT)
    val isYouTubeShare = lowerSharedUrl.contains("youtube.com") || lowerSharedUrl.contains("youtu.be/")
    val isSpotifyCollection = (lowerSharedUrl.contains("open.spotify.com/") || lowerSharedUrl.contains("spotify.link/")) &&
        (lowerSharedUrl.contains("/playlist/") || lowerSharedUrl.contains("/album/"))
    val isSpotifyTrack = lowerSharedUrl.contains("open.spotify.com/track/")
    if (extractedUrl != null && (isYouTubeShare || isSpotifyCollection || isSpotifyTrack) &&
        com.example.util.OnlineMusicService.isMusicPlaylistOrTrackUrl(extractedUrl)) {
        // A single shared video / song: YouTube Music and Spotify tracks go to Audio; normal YouTube goes to Video.
        val sharedVideoId = com.example.util.OnlineMusicService.extractVideoId(extractedUrl)
        if (isSpotifyTrack) {
            if (intent.getBooleanExtra("viaura_share_handled", false)) return
            intent.putExtra("viaura_share_handled", true)
            handleSharedSpotifyTrack(extractedUrl)
            return
        }
        if (sharedVideoId != null) {
            // The same Intent object is handed to a re-created Activity (rotation / theme change): play a share only once.
            if (intent.getBooleanExtra("viaura_share_handled", false)) return
            intent.putExtra("viaura_share_handled", true)
            handleSharedSingleMedia(extractedUrl, sharedVideoId)
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(applicationContext, "Loading shared playlist...", android.widget.Toast.LENGTH_SHORT).show()
            }
            val pl = com.example.util.OnlineMusicService.fetchPlaylistDetails(extractedUrl)
            withContext(Dispatchers.Main) {
                if (pl != null && pl.tracks.isNotEmpty()) {
                    com.example.ui.components.OnlineMusicHomeStats.recordPlaylist(applicationContext, pl)
                    viewModel.openSharedPlaylist(pl)
                } else {
                    android.widget.Toast.makeText(applicationContext, "Could not load playlist from link", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        return
    }

    // Other shared HTTP(S) URLs (Instagram, Facebook, TikTok and supported providers) use the same
    // yt-dlp / direct-stream resolver as the Network tab. The cache lets the player reuse this probe.
    if (extractedUrl != null && (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE || action == Intent.ACTION_VIEW)) {
        val normalizedSharedUrl = com.example.util.NetworkStreamResolver.normalizeUrl(extractedUrl)
        if (normalizedSharedUrl != null && intent.type != "application/x-bittorrent" &&
            !intent.getBooleanExtra("viaura_generic_link_handled", false)) {
            intent.putExtra("viaura_generic_link_handled", true)
            handleSharedGenericLink(normalizedSharedUrl)
            return
        }
    }

    val targetUri: Uri? = when (action) {
        Intent.ACTION_SEND -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            } ?: intent.clipData?.getItemAt(0)?.uri ?: intent.data
        }
        Intent.ACTION_SEND_MULTIPLE -> {
            val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            uris?.firstOrNull() ?: intent.clipData?.getItemAt(0)?.uri ?: intent.data
        }
        else -> intent.data ?: intent.clipData?.getItemAt(0)?.uri
    }

    if (targetUri != null) {
        try {
            contentResolver.takePersistableUriPermission(
                targetUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Throwable) {}

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val videoItem = resolveMediaUri(targetUri, intent.type)
                withContext(Dispatchers.Main) {
                    viewModel.startPlaying(videoItem, listOf(videoItem))
                }
            } catch (e: Throwable) {
                android.util.Log.e("MainActivity", "Failed to resolve incoming media URI: $targetUri", e)
            }
        }
    }
}

/** Resolve a Spotify track share to the same Audio Player used by Online Music. */
internal fun MainActivity.handleSharedSpotifyTrack(url: String) {
    lifecycleScope.launch {
        android.widget.Toast.makeText(applicationContext, "Opening Spotify track…", android.widget.Toast.LENGTH_SHORT).show()
        val detail = withContext(Dispatchers.IO) {
            com.example.util.OnlineMusicService.fetchPlaylistDetails(url)
        }
        if (detail == null) {
            android.widget.Toast.makeText(applicationContext, "Could not load this Spotify track", android.widget.Toast.LENGTH_LONG).show()
            return@launch
        }
        val result = detail.tracks.firstOrNull()
        if (result == null) {
            android.widget.Toast.makeText(applicationContext, "Could not load this Spotify track", android.widget.Toast.LENGTH_LONG).show()
            return@launch
        }
        val track = com.example.ui.screens.AudioTrackItem(
            id = -(kotlin.math.abs(result.videoUrl.hashCode().toLong())) - 1L,
            uri = Uri.EMPTY,
            title = result.title,
            artist = result.artist.ifBlank { detail.author.ifBlank { "Spotify" } },
            album = detail.title,
            durationMs = result.durationSec * 1000L,
            path = "${com.example.ui.components.ONLINE_TRACK_PATH_PREFIX}${result.videoUrl}",
            sizeBytes = 0L,
            format = "STREAM",
            thumbnailUrl = result.thumbnailUrl
        )
        com.example.util.OnlineTrackMetadataCache.saveTracks(applicationContext, listOf(track))
        com.example.player.AudioPlaybackManager.openFullScreen()
        com.example.player.AudioPlaybackManager.playTrack(applicationContext, track, listOf(track))
    }
}

/** Resolve a shared website URL with the same resolver used by the Network tab. */
internal fun MainActivity.handleSharedGenericLink(url: String) {
    lifecycleScope.launch {
        android.widget.Toast.makeText(applicationContext, "Opening shared link…", android.widget.Toast.LENGTH_SHORT).show()
        val stream = withContext(Dispatchers.IO) {
            try {
                com.example.util.NetworkStreamResolver.resolve(applicationContext, url)
            } catch (error: Throwable) {
                android.util.Log.e("MainActivity", "Failed to resolve shared URL: $url", error)
                null
            }
        }
        if (stream == null) {
            android.widget.Toast.makeText(
                applicationContext,
                com.example.util.NetworkStreamResolver.lastError ?: "Could not open this shared link",
                android.widget.Toast.LENGTH_LONG
            ).show()
            return@launch
        }
        com.example.util.RecentStreamStore.record(applicationContext, url, stream.title, stream.uploader, stream.thumbnailUrl)
        if (stream.isAudio) {
            val track = com.example.ui.screens.AudioTrackItem(
                id = -(kotlin.math.abs(("shared-audio:" + url).hashCode().toLong())) - 1L,
                uri = Uri.parse(stream.videoUrl),
                title = stream.title,
                artist = stream.uploader ?: "Online Audio",
                album = "Shared Links",
                durationMs = stream.durationSec * 1000L,
                path = url,
                sizeBytes = 0L,
                format = "STREAM",
                thumbnailUrl = stream.thumbnailUrl
            )
            com.example.player.AudioPlaybackManager.openFullScreen()
            com.example.player.AudioPlaybackManager.playTrack(applicationContext, track, listOf(track))
        } else {
            val item = VideoItem(
                id = -(kotlin.math.abs(("shared-video:" + url).hashCode().toLong())) - 1L,
                uri = Uri.parse(url),
                displayName = stream.title.ifBlank { url },
                path = url,
                sizeBytes = 0L,
                durationMs = stream.durationSec * 1000L,
                dateModified = System.currentTimeMillis() / 1000L,
                isOnline = true,
                thumbnailUrl = stream.thumbnailUrl,
                channelName = stream.uploader,
                isNetworkStream = true
            )
            viewModel.startPlaying(item, listOf(item))
        }
    }
}

/**
 * One video / song shared from YouTube or YouTube Music.
 * - YouTube Music link  -> opens in the music (audio) player, with related songs queued after it.
 * - YouTube link        -> plays as an online video in the normal video player.
 */
internal fun MainActivity.handleSharedSingleMedia(url: String, videoId: String) {
    val watchUrl = com.example.util.OnlineMusicService.canonicalWatchUrl(videoId)
    val isMusic = com.example.util.OnlineMusicService.isYouTubeMusicUrl(url)
    lifecycleScope.launch {
        android.widget.Toast.makeText(
            applicationContext,
            if (isMusic) "Loading shared song..." else "Loading shared video...",
            android.widget.Toast.LENGTH_SHORT
        ).show()
        val meta = withContext(Dispatchers.IO) {
            com.example.util.OnlineMusicService.fetchSingleVideoInfo(watchUrl)
        }
        val result = meta ?: com.example.util.OnlineTrackResult(
            videoUrl = watchUrl, title = watchUrl, artist = "", durationSec = 0L, thumbnailUrl = null
        )
        if (isMusic) playSharedSong(result) else playSharedVideo(result)
    }
}

internal fun MainActivity.playSharedVideo(result: com.example.util.OnlineTrackResult) {
    try {
        com.example.util.OnlineVideoRecommender.recordOpened(applicationContext, result.videoUrl, result.artist, result.title)
    } catch (_: Throwable) {}
    val item = result.toOnlineVideoItem()
    viewModel.startPlaying(item, listOf(item))
}

internal fun MainActivity.playSharedSong(result: com.example.util.OnlineTrackResult) {
    val stableId = -(kotlin.math.abs(result.videoUrl.hashCode().toLong()))
    val track = com.example.ui.screens.AudioTrackItem(
        id = stableId,
        uri = Uri.EMPTY,
        title = result.title,
        artist = result.artist.ifBlank { "YouTube Music" },
        album = "Online Music",
        durationMs = result.durationSec * 1000L,
        path = "${com.example.ui.components.ONLINE_TRACK_PATH_PREFIX}${result.videoUrl}",
        sizeBytes = 0L,
        format = "STREAM",
        audioType = "Stereo",
        hasLyrics = false,
        lyricsText = "",
        thumbnailUrl = result.thumbnailUrl
    )
    // The audio full-screen player lives on Home / Channel screens: leave the video player first.
    if (viewModel.currentScreenState.value == Screen.PLAYER) viewModel.exitPlayer()
    com.example.player.AudioPlaybackManager.openFullScreen()
    com.example.player.AudioPlaybackManager.playTrack(applicationContext, track, listOf(track))

    lifecycleScope.launch(Dispatchers.IO) {
        // Lyrics are fetched centrally by AudioPlaybackManager.loadLyricsFor()
        try {
            val related = com.example.util.OnlineMusicService.resolveStreamWithRelated(result.videoUrl).relatedTracks
                .filter { it.videoUrl != result.videoUrl && it.title.isNotBlank() }
                .distinctBy { it.videoUrl }
                .let {
                    // other artists first, the shared song's artist only comes back every few tracks
                    com.example.util.OnlineTrackSequencer.arrange(
                        it, com.example.util.OnlineTrackSequencer.creatorKey(result.artist), result.videoUrl
                    )
                }
                .take(15)
            val relatedItems = related.map { item ->
                com.example.ui.screens.AudioTrackItem(
                    id = -(kotlin.math.abs(item.videoUrl.hashCode().toLong())),
                    uri = Uri.EMPTY,
                    title = item.title,
                    artist = item.artist,
                    album = "Online Music",
                    durationMs = item.durationSec * 1000L,
                    path = "${com.example.ui.components.ONLINE_TRACK_PATH_PREFIX}${item.videoUrl}",
                    sizeBytes = 0L,
                    format = "STREAM",
                    audioType = "Stereo",
                    thumbnailUrl = item.thumbnailUrl
                )
            }
            if (relatedItems.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    val currentQ = com.example.player.AudioPlaybackManager.queue.value
                    val existingIds = currentQ.map { it.id }.toSet()
                    val toAdd = relatedItems.filter { it.id !in existingIds }
                    if (toAdd.isNotEmpty() &&
                        com.example.player.AudioPlaybackManager.currentTrack.value?.id == stableId
                    ) {
                        com.example.player.AudioPlaybackManager.updateQueue(currentQ + toAdd)
                    }
                }
            }
        } catch (_: Throwable) {}
    }
}

internal fun MainActivity.resolveMediaUri(uri: Uri, mimeType: String?): VideoItem {
    var displayName = ""
    var sizeBytes = 0L

    if (uri.scheme == "content") {
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameCol = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (nameCol != -1) displayName = cursor.getString(nameCol) ?: ""
                    if (sizeCol != -1) sizeBytes = cursor.getLong(sizeCol)
                }
            }
        } catch (_: Throwable) {}
    }

    if (displayName.isBlank()) {
        val lastSegment = uri.lastPathSegment ?: ""
        displayName = if (lastSegment.isNotBlank()) {
            if (lastSegment.contains("/")) lastSegment.substringAfterLast("/") else lastSegment
        } else {
            "Media_${System.currentTimeMillis()}"
        }
    }

    val directPath = if (uri.scheme == "file") uri.path ?: uri.toString() else uri.toString()

    val extracted = com.example.util.MediaMetadataExtractor.extractMetadata(
        filePath = directPath,
        context = applicationContext,
        uri = uri,
        displayName = displayName,
        sizeBytes = sizeBytes,
        dateModified = System.currentTimeMillis()
    )

    return VideoItem(
        id = System.currentTimeMillis(),
        uri = uri,
        displayName = displayName,
        path = directPath,
        sizeBytes = if (sizeBytes > 0) sizeBytes else 0L,
        durationMs = extracted.durationMs,
        dateModified = System.currentTimeMillis(),
        isNew = false,
        resolution = extracted.resolution,
        framerate = extracted.framerate,
        hasSubtitles = extracted.effectiveSubtitleFormats.isNotEmpty() || extracted.embeddedSubtitleFormats.isNotEmpty() || extracted.externalSubtitleFormats.isNotEmpty(),
        subtitleFormats = extracted.effectiveSubtitleFormats,
        watchedProgress = 0.0f,
        embeddedSubtitleFormats = extracted.embeddedSubtitleFormats,
        externalSubtitleFormats = extracted.externalSubtitleFormats,
        embeddedFontCount = extracted.embeddedFontCount
    )
}
