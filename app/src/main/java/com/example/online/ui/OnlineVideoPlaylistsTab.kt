package com.example.ui.components

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.CustomPlaylist
import com.example.util.OnlineMediaLibrary
import com.example.util.OnlineTrackResult
import com.example.util.OnlineVideoService
import com.example.util.PlaybackHistoryManager
import com.example.util.PlaylistManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val WATCH_LATER_VIRTUAL_ID = "__viaura_watch_later__"

/**
 * "Playlists" tab of Vitube (Online videos):
 * - Top section: Watch History (with red progress bar + top-right Clear button)
 * - Built-in "Watch Later" folder + user playlists rendered as layered Folder cards with umbrella touch-and-hold preview
 * - Liquid Glass bottom sheet creator (Playlist URL or Select Videos) — no centered button or AlertDialog
 */
@Composable
internal fun OnlineVideoPlaylistsTab(
    isDark: Boolean,
    glassBlurTransparency: Float = 85f,
    onPlay: (first: OnlineTrackResult, queue: List<OnlineTrackResult>) -> Unit
) {
    val context = LocalContext.current
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val surface = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderCol = if (isDark) DarkGlassBorder else LightGlassBorder
    val shape = RoundedCornerShape(16.dp)

    var version by remember { mutableIntStateOf(0) }
    var openId by remember { mutableStateOf<String?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<CustomPlaylist?>(null) }
    val historyVersion by PlaybackHistoryManager.version.collectAsState()

    var watchLaterList by remember { mutableStateOf<List<OnlineTrackResult>>(emptyList()) }
    var historyItems by remember { mutableStateOf<List<Pair<OnlineTrackResult, Pair<Long, Long>>>>(emptyList()) }

    LaunchedEffect(version, historyVersion, OnlineVideoFeedState.watchLater.size) {
        withContext(Dispatchers.IO) {
            OnlineMediaLibrary.attach(context)
            watchLaterList = OnlineMediaLibrary.watchLater(context, OnlineMediaLibrary.KIND_VIDEO)
            val prefix = OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX
            val recs = PlaybackHistoryManager.getAllPlaybackRecords(context)
                .filter { it.path.startsWith(prefix) }
                .take(25)
            historyItems = recs.map { rec ->
                val url = OnlineVideoService.toWatchUrl(rec.path)
                val meta = OnlineMediaLibrary.getMeta(OnlineMediaLibrary.KIND_VIDEO, url, context)
                    ?: OnlineVideoFeedState.results.firstOrNull { it.videoUrl == url }
                    ?: OnlineTrackResult(
                        videoUrl = url,
                        title = rec.title.ifBlank { url },
                        artist = "",
                        durationSec = (rec.durationMs / 1000L).coerceAtLeast(0L),
                        thumbnailUrl = Regex("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)
                            ?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                    )
                meta to (rec.positionMs to rec.durationMs)
            }
        }
    }

    val playlists = remember(version) {
        PlaylistManager.getPlaylists(context).filter { pl ->
            !pl.isAudio && (pl.isOnline || pl.videoPaths.any { it.startsWith(OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX) })
        }
    }
    val openWatchLater = openId == WATCH_LATER_VIRTUAL_ID
    val openCustom = if (!openWatchLater) playlists.firstOrNull { it.id == openId } else null
    if (openId != null && !openWatchLater && openCustom == null) openId = null
    BackHandler(enabled = openId != null) { openId = null }

    fun itemsOf(pl: CustomPlaylist): List<OnlineTrackResult> = pl.videoPaths
        .filter { it.startsWith(OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX) }
        .map { path ->
            val url = OnlineVideoService.toWatchUrl(path)
            OnlineMediaLibrary.getMeta(OnlineMediaLibrary.KIND_VIDEO, url, context)
                ?: OnlineTrackResult(videoUrl = url, title = url, artist = "", durationSec = 0L, thumbnailUrl = null)
        }

    Box(modifier = Modifier.fillMaxSize()) {
        if (openId == null) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Watch History Section with Clear button at top
                item(key = "vitube_history_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "History",
                            color = primary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (historyItems.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(surface.copy(alpha = 0.72f))
                                    .border(0.8.dp, borderCol, RoundedCornerShape(12.dp))
                                    .clickable {
                                        PlaybackHistoryManager.clearOnlineVideoHistory(context)
                                        version++
                                        Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_trash_bin_2,
                                    contentDescription = "Clear",
                                    tint = secondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text("Clear", color = primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                item(key = "vitube_history_row") {
                    if (historyItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(surface.copy(alpha = 0.45f))
                                .border(0.7.dp, borderCol.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .padding(vertical = 16.dp, horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Videos you watch will appear here so you can continue anytime.",
                                color = secondary,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        val queue = remember(historyItems) { historyItems.map { it.first } }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(historyItems, key = { "hist_${it.first.videoUrl}" }) { (track, timing) ->
                                val (posMs, durMs) = timing
                                val effectiveDur = if (durMs > 0L) durMs else track.durationSec * 1000L
                                val frac = if (effectiveDur > 0L && posMs > 0L) (posMs.toFloat() / effectiveDur.toFloat()).coerceIn(0.03f, 1f) else 0f
                                Column(
                                    modifier = Modifier
                                        .width(156.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(surface.copy(alpha = 0.6f))
                                        .border(0.7.dp, borderCol, RoundedCornerShape(14.dp))
                                        .clickable { onPlay(track, queue) }
                                        .padding(bottom = 8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                                    ) {
                                        OmThumb(track.thumbnailUrl, Modifier.fillMaxSize(), isDark)
                                        if (track.durationSec > 0L) {
                                            Text(
                                                text = youtubeDurationText(track.durationSec),
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(Color.Black.copy(alpha = 0.72f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                        if (frac > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .fillMaxWidth()
                                                    .height(3.dp)
                                                    .background(Color.White.copy(alpha = 0.3f))
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(frac)
                                                        .fillMaxHeight()
                                                        .background(Color(0xFFE02424))
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = track.title,
                                        color = primary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    if (track.artist.isNotBlank()) {
                                        Text(
                                            text = track.artist,
                                            color = secondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Playlists Header + sleek compact "+ Create" button (opens Liquid Glass bottom sheet)
                item(key = "vitube_playlists_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Playlists",
                            color = primary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(AccentGradient)
                                .clickable { showCreateSheet = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Create playlist", tint = Color.White, modifier = Modifier.size(16.dp))
                            Text("Create", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // 3. Built-in Watch Later Folder + User Folders (2-column layered folder grid)
                val folderEntries = buildList {
                    add(Triple<String, CustomPlaylist?, Boolean>(WATCH_LATER_VIRTUAL_ID, null, true))
                    playlists.forEach { add(Triple(it.id, it, false)) }
                }
                items(folderEntries.chunked(2), key = { row -> "fgrid_${row.first().first}" }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { (id, pl, isWl) ->
                            if (isWl) {
                                val wlPreviews = remember(watchLaterList) {
                                    watchLaterList.take(5).map { FolderPreviewItem(it.title, it.thumbnailUrl) }
                                }
                                OnlinePlaylistFolderCard(
                                    title = "Watch Later",
                                    subtitle = "${watchLaterList.size} video${if (watchLaterList.size == 1) "" else "s"}",
                                    covers = watchLaterList.mapNotNull { it.thumbnailUrl },
                                    isDark = isDark,
                                    primaryText = primary,
                                    secondaryText = secondary,
                                    isWatchLater = true,
                                    folderAspectRatio = 16f / 10f,
                                    playlistBadgeRes = R.drawable.viaura_playlist_video,
                                    previewItems = wlPreviews,
                                    modifier = Modifier.weight(1f),
                                    onClick = { openId = WATCH_LATER_VIRTUAL_ID }
                                )
                            } else if (pl != null) {
                                val plTracks = remember(pl.id, pl.videoPaths) { itemsOf(pl) }
                                val plPreviews = remember(plTracks) {
                                    plTracks.take(5).map { FolderPreviewItem(it.title, it.thumbnailUrl) }
                                }
                                val covers = plTracks.mapNotNull { it.thumbnailUrl }.distinct().take(4)
                                OnlinePlaylistFolderCard(
                                    title = pl.name,
                                    subtitle = pl.itemCountText,
                                    covers = covers,
                                    isDark = isDark,
                                    primaryText = primary,
                                    secondaryText = secondary,
                                    isWatchLater = false,
                                    folderAspectRatio = 16f / 10f,
                                    playlistBadgeRes = R.drawable.viaura_playlist_video,
                                    previewItems = plPreviews,
                                    modifier = Modifier.weight(1f),
                                    onClick = { openId = pl.id }
                                )
                            }
                        }
                        if (row.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            val detailTitle = if (openWatchLater) "Watch Later" else openCustom!!.name
            val list = if (openWatchLater) watchLaterList else itemsOf(openCustom!!)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "pl_head") {
                    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        Text(detailTitle, color = primary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { openId = null }) { Text("Back") }
                            TextButton(onClick = { if (list.isNotEmpty()) onPlay(list.first(), list) }, enabled = list.isNotEmpty()) { Text("Play all") }
                            if (!openWatchLater && openCustom != null) {
                                TextButton(onClick = { confirmDelete = openCustom }) { Text("Delete", color = Color(0xFFE02424)) }
                            }
                        }
                    }
                }
                if (list.isEmpty()) {
                    item(key = "pl_items_empty") {
                        Text(
                            if (openWatchLater) "No Watch Later videos yet. Swipe any video and tap Watch Later." else "This playlist is empty.",
                            color = secondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(24.dp)
                        )
                    }
                }
                items(list, key = { "pli_${it.videoUrl}" }) { r ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(surface.copy(alpha = surface.alpha * 0.6f))
                            .border(0.7.dp, borderCol, shape)
                            .clickable { onPlay(r, list) }
                            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OmThumb(r.thumbnailUrl, Modifier.width(84.dp).height(48.dp).clip(RoundedCornerShape(10.dp)), isDark)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, color = primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (r.artist.isNotBlank()) Text(r.artist, color = secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = {
                            if (openWatchLater) {
                                OnlineMediaLibrary.removeWatchLater(context, OnlineMediaLibrary.KIND_VIDEO, r.videoUrl)
                                OnlineVideoFeedState.watchLater = OnlineMediaLibrary.watchLater(context, OnlineMediaLibrary.KIND_VIDEO)
                            } else if (openCustom != null) {
                                PlaylistManager.removeVideoFromPlaylist(context, openCustom.id, "${OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX}${r.videoUrl}")
                            }
                            version++
                        }) { Text("Remove", color = secondary) }
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        val candidates = remember(historyItems, watchLaterList, OnlineVideoFeedState.results) {
            (watchLaterList + historyItems.map { it.first } + OnlineVideoFeedState.results)
                .distinctBy { it.videoUrl }
        }
        OnlineVideoPlaylistCreateSheet(
            isDark = isDark,
            glassBlurTransparency = glassBlurTransparency,
            candidateVideos = candidates,
            onDismiss = { showCreateSheet = false },
            onCreated = { version++ }
        )
    }

    confirmDelete?.let { pl ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete playlist?") },
            text = { Text("\"${pl.name}\" will be deleted. The videos themselves are not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    PlaylistManager.deletePlaylist(context, pl.id)
                    confirmDelete = null
                    openId = null
                    version++
                }) { Text("Delete", color = Color(0xFFE02424)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }
}
