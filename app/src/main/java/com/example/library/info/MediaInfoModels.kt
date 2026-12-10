package com.example.ui.screens

import com.example.ui.theme.Neutral

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.BottomMoveCopyProgressBar
import com.example.ui.components.DirectoryPickerAction
import com.example.ui.components.FloatingDirectoryPickerSheet
import com.example.ui.components.isRestrictedDirectory
import com.example.ui.components.HeaderBar
import com.example.ui.components.StyledIcon
import com.example.ui.components.bounceClick
import com.example.ui.components.loadVideoThumbnail
import com.example.ui.state.SettingsPreferencesManager
import com.example.ui.state.ThemeMode
import com.example.ui.state.ThumbnailQuality
import com.example.ui.state.ThumbnailStrategy
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkBackgroundEnd
import com.example.ui.theme.DarkBackgroundStart
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightBackgroundEnd
import com.example.ui.theme.LightBackgroundStart
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.MkvAttachmentInfo
import com.example.util.MkvChapterInfo
import com.example.util.MkvContainerMetadata
import com.example.util.MkvManagerEngine
import com.example.util.MkvTrackInfo
import com.example.util.MkvTrackType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class MediaInfoSection(val title: String) {
    OVERVIEW("Overview"),
    VIDEO("Videos"),
    AUDIO("Audios"),
    SUBTITLE("Subtitles"),
    CHAPTERS("Chapters"),
    ATTACHMENTS("Attachments"),
    /** Audio files only: replaces the video / subtitle / chapter / attachment tabs. */
    LYRICS("Lyrics")
}

data class MediaInfoData(
    val metadata: MkvContainerMetadata,
    val tracks: List<MkvTrackInfo>,
    val chapters: List<MkvChapterInfo>,
    val attachments: List<MkvAttachmentInfo>
)

internal fun isOnlineAudioPath(path: String): Boolean =
    path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)

internal fun isOnlineOrNetworkVideo(video: VideoItem): Boolean =
    video.isOnline || video.isDirectStream || video.isNetworkStream ||
        video.path.startsWith("online-video://") || video.path.startsWith("http", ignoreCase = true)

internal data class OnlineInfoBundle(
    val data: MediaInfoData,
    val audioExtras: AudioInfoExtras?,
    val directStreamUrl: String,
    val watchPageUrl: String
)

internal suspend fun loadOnlineAudioBundle(context: Context, video: VideoItem): OnlineInfoBundle = withContext(Dispatchers.IO) {
    val watchUrl = video.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
    var meta = com.example.util.OnlineMusicService.getResolvedAudioStreamMeta(watchUrl)
    if (meta == null && watchUrl.startsWith("http", ignoreCase = true)) {
        try {
            com.example.util.OnlineMusicService.resolveStreamWithRelated(watchUrl)
            meta = com.example.util.OnlineMusicService.getResolvedAudioStreamMeta(watchUrl)
        } catch (_: Throwable) {}
    }
    val directUrl = meta?.streamUrl?.takeIf { it.isNotBlank() } ?: watchUrl
    val title = meta?.title?.takeIf { it.isNotBlank() } ?: video.displayName
    val uploader = meta?.uploader?.takeIf { it.isNotBlank() } ?: video.channelName.orEmpty()
    val fmt = meta?.format?.takeIf { it.isNotBlank() } ?: "OPUS"
    val codec = meta?.codec?.takeIf { it.isNotBlank() } ?: fmt
    val bitrateBps = meta?.bitrateBps ?: 0L
    val channels = meta?.channels?.takeIf { it > 0 } ?: 2
    val chLabel = when {
        meta?.channelsLabel?.isNotBlank() == true -> meta.channelsLabel
        channels == 2 -> "Stereo (2)"
        channels == 1 -> "Mono (1)"
        else -> "$channels ch"
    }
    val durMs = (meta?.durationSec ?: 0L).let { if (it > 0L) it * 1000L else video.durationMs }
    val sizeBytes = meta?.sizeBytes?.takeIf { it > 0L } ?: video.sizeBytes
    val coverBitmap = video.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { thumb ->
        try { com.example.ui.components.loadRemoteAudioThumbnail(thumb, targetSizePx = 1000) } catch (_: Throwable) { null }
    }
    val fmtUpper = fmt.uppercase(Locale.ROOT)
    val bitrateText = if (bitrateBps > 0L) "${bitrateBps / 1000L} kbps" else ""
    val durText = if (durMs > 0L) formatMsStatic(durMs) else ""
    val rows = buildList {
        if (title.isNotBlank()) add("Title" to title)
        if (uploader.isNotBlank()) add("Artist" to uploader)
        add("Direct Link" to directUrl)
    }
    val track = MkvTrackInfo(
        id = 1,
        trackNumber = 1L,
        trackUid = 1L,
        trackType = MkvTrackType.AUDIO,
        name = title,
        language = "und",
        codecId = if (fmtUpper == "OPUS") "A_OPUS" else "A_AAC",
        codecName = codec,
        isDefault = true,
        isForced = false,
        channels = channels,
        sampleRate = if (fmtUpper == "OPUS") 48000 else 44100,
        bitrateBps = bitrateBps,
        durationMs = durMs,
        formatInfo = chLabel
    )
    val infoData = MediaInfoData(
        metadata = MkvContainerMetadata(
            fileName = title,
            filePath = directUrl,
            fileSizeBytes = sizeBytes,
            durationMs = durMs,
            title = title,
            containerFormat = fmtUpper
        ),
        tracks = listOf(track),
        chapters = emptyList(),
        attachments = emptyList()
    )
    val extras = AudioInfoExtras(
        cover = coverBitmap,
        tagRows = rows,
        bitrateBps = bitrateBps,
        sampleRate = if (fmtUpper == "OPUS") 48000 else 44100,
        mimeType = if (fmtUpper == "OPUS") "audio/opus" else "audio/mp4"
    )
    OnlineInfoBundle(
        data = infoData,
        audioExtras = extras,
        directStreamUrl = directUrl,
        watchPageUrl = watchUrl
    )
}

internal suspend fun loadOnlineVideoBundle(
    video: VideoItem,
    directStreamUrl: String?,
    playback: com.example.util.OnlineVideoPlayback?,
    fallbackDurationMs: Long,
    fallbackWidth: Int,
    fallbackHeight: Int
): OnlineInfoBundle = withContext(Dispatchers.IO) {
    val watchUrl = if (video.path.startsWith("online-video://")) {
        com.example.util.OnlineVideoService.toWatchUrl(video.path)
    } else video.path
    val link = directStreamUrl?.takeIf { it.isNotBlank() } ?: watchUrl
    val resolvedRes = video.resolution.ifBlank {
        when {
            fallbackWidth > 0 && fallbackHeight > 0 -> "${fallbackWidth}x${fallbackHeight}"
            playback?.qualities?.isNotEmpty() == true -> "${playback.qualities.first().label}"
            else -> ""
        }
    }
    val topQuality = playback?.qualities?.firstOrNull()
    val w = if (fallbackWidth > 0) fallbackWidth else (topQuality?.height?.let { (it * 16) / 9 } ?: 0)
    val h = if (fallbackHeight > 0) fallbackHeight else (topQuality?.height ?: 0)
    val fps = when {
        video.framerate > 0.0 -> video.framerate.toFloat()
        (topQuality?.fps ?: 0) > 0 -> topQuality!!.fps.toFloat()
        else -> 0f
    }
    val durMs = when {
        fallbackDurationMs > 0L -> fallbackDurationMs
        (playback?.durationSec ?: 0L) > 0L -> playback!!.durationSec * 1000L
        else -> video.durationMs
    }
    val vTrack = MkvTrackInfo(
        id = 1,
        trackNumber = 1L,
        trackUid = 1L,
        trackType = MkvTrackType.VIDEO,
        name = playback?.title?.ifBlank { video.displayName } ?: video.displayName,
        language = "und",
        codecId = if (link.contains("mp4", true) || link.contains("avc", true)) "V_MPEG4/ISO/AVC" else "V_VP9",
        codecName = if (link.contains("mp4", true)) "H.264 / AVC" else if (link.contains("webm", true)) "VP9 / WebM" else "Online Stream",
        isDefault = true,
        isForced = false,
        pixelWidth = w,
        pixelHeight = h,
        displayWidth = w,
        displayHeight = h,
        frameRate = fps,
        durationMs = durMs
    )
    val aTracks = playback?.audios?.mapIndexed { idx, a ->
        MkvTrackInfo(
            id = idx + 2,
            trackNumber = (idx + 2).toLong(),
            trackUid = (idx + 2).toLong(),
            trackType = MkvTrackType.AUDIO,
            name = a.title,
            language = a.language.ifBlank { "und" },
            codecId = "A_OPUS",
            codecName = "OPUS / AAC",
            isDefault = a.isOriginal,
            isForced = false,
            channels = 2,
            sampleRate = 48000,
            bitrateBps = a.bitrate.toLong() * 1000L,
            durationMs = durMs
        )
    }.orEmpty().ifEmpty {
        listOf(
            MkvTrackInfo(
                id = 2,
                trackNumber = 2L,
                trackUid = 2L,
                trackType = MkvTrackType.AUDIO,
                name = "Audio",
                language = "und",
                codecId = "A_AAC",
                codecName = "AAC / OPUS",
                isDefault = true,
                isForced = false,
                channels = 2,
                sampleRate = 48000,
                durationMs = durMs
            )
        )
    }
    val sTracks = playback?.subtitles?.mapIndexed { idx, s ->
        MkvTrackInfo(
            id = 100 + idx,
            trackNumber = (100 + idx).toLong(),
            trackUid = (100 + idx).toLong(),
            trackType = MkvTrackType.SUBTITLE,
            name = s.label,
            language = s.language.ifBlank { "und" },
            codecId = "S_TEXT/WEBVTT",
            codecName = "WebVTT",
            isDefault = idx == 0,
            isForced = false
        )
    }.orEmpty()
    val chapters = playback?.chapters?.mapIndexed { idx, c ->
        MkvChapterInfo(
            uid = (idx + 1).toLong(),
            title = c.title,
            startTimeMs = c.startMs,
            endTimeMs = playback.chapters.getOrNull(idx + 1)?.startMs ?: durMs
        )
    }.orEmpty()
    val data = MediaInfoData(
        metadata = MkvContainerMetadata(
            fileName = playback?.title?.ifBlank { video.displayName } ?: video.displayName,
            filePath = link,
            fileSizeBytes = video.sizeBytes,
            durationMs = durMs,
            title = playback?.title?.ifBlank { video.displayName } ?: video.displayName,
            containerFormat = if (resolvedRes.isNotBlank()) "Stream ($resolvedRes)" else "Online Stream"
        ),
        tracks = listOf(vTrack) + aTracks + sTracks,
        chapters = chapters,
        attachments = emptyList()
    )
    OnlineInfoBundle(
        data = data,
        audioExtras = null,
        directStreamUrl = link,
        watchPageUrl = watchUrl
    )
}

private fun formatMsStatic(ms: Long): String {
    if (ms <= 0) return ""
    val total = ms / 1000
    val s = total % 60
    val m = (total / 60) % 60
    val h = total / 3600
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
}

private fun formatBytesStatic(bytes: Long): String {
    if (bytes <= 0) return ""
    val mb = bytes / (1024.0 * 1024.0)
    val kb = bytes / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$bytes B"
    }
}
