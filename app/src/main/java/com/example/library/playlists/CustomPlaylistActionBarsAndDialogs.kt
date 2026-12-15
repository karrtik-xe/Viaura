package com.example.ui.screens

import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentMid
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AddArchivePlaylistSheet
import com.example.ui.components.AddPlaylistFromUrlSheet
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.liquidGlassToolbarOr
import com.example.ui.components.toOnlineVideoItem
import com.example.ui.components.BottomMoveCopyProgressBar
import com.example.ui.components.CreateEmptyPlaylistSheet
import com.example.ui.components.PlaylistOptionsSheet
import com.example.ui.components.StyledIcon
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.util.PlaylistImporter
import com.example.util.PlaylistManager
import com.example.util.VideoFileManager
import com.example.player.AudioPlaybackManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File


/**
 * Floating selection/online/reorder bars, Play-All FAB, import sheets & rename/move dialogs for [CustomPlaylistsTabContent].
 * Feature: Custom Playlists tab (`CustomPlaylistsTabContent`).
 * Entry point: `library/playlists/CustomPlaylistsTab.kt`.
 * Documented in: `brain/categories/library-playlists-history-vault.md`.
 */
@Composable
internal fun CustomPlaylistsTabState.CustomPlaylistActionBarsAndDialogs(
    bottomCenterAlign: Modifier,
    bottomEndAlign: Modifier,
) {
// ==========================================
// ONLINE FOLDER TOOLBAR (swipe selection or long-press selection of online items)
// play next / play last / playlist / favourite / watch later / download / share (+ Remove / Move / Arrange)
// Same full width + height as the Online Video / Online Music toolbar; every action works on ALL selected cards.
// ==========================================
AnimatedVisibility(
    visible = effectiveSelectedPlaylist != null && !isReorderMode && (
        onlineSelectionBar || (quickTarget != null && !isSelectionMode)
    ),
    enter = slideInVertically { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
    modifier = bottomCenterAlign
        .padding(vertical = 18.dp)
) {
    val plNow = effectiveSelectedPlaylist
    val swipeLast = quickTarget ?: lastQuickTarget
    val selectionPicks: List<PlaylistQuickTarget> = if (onlineSelectionBar && plNow != null) {
        if (plNow.isAudio) plAudioTracks.filter { selectedVideoPaths.contains(it.path) }.map { quickTargetForAudio(it) }
        else plVideos.filter { selectedVideoPaths.contains(it.path) }.map { quickTargetForVideo(it) }
    } else emptyList()
    val picks: List<PlaylistQuickTarget> =
        if (onlineSelectionBar) selectionPicks
        else quickState.items.toList().ifEmpty { listOfNotNull(swipeLast) }
    val t = picks.lastOrNull()
    if (t != null && plNow != null) {
        val r = t.result
        val kind = if (t.isAudio) com.example.util.OnlineMediaLibrary.KIND_AUDIO else com.example.util.OnlineMediaLibrary.KIND_VIDEO
        val allLaterSaved = remember(quickLaterVersion, picks.map { it.path }, kind) {
            picks.all { p -> com.example.util.OnlineMediaLibrary.isWatchLater(context, kind, p.result.videoUrl) }
        }
        val allFav = picks.all { it.path in favSet }
        val finish = {
            quickState.clear()
            selectedVideoPaths.clear()
        }
        // Remove / Move / Arrange work on the swiped cards too (they become the selection for that action)
        val useAsSelection = {
            if (!onlineSelectionBar) {
                selectedVideoPaths.clear()
                selectedVideoPaths.addAll(picks.map { it.path })
                quickState.clear()
            }
        }
        val extras = listOf(
            com.example.ui.components.QuickBarExtra(Icons.Outlined.DeleteOutline, "Remove", Color(0xFFEF4444)) {
                useAsSelection(); showDeleteConfirmDialog = true
            },
            com.example.ui.components.QuickBarExtra(Icons.Outlined.DriveFileMove, "Move", AccentMid) {
                useAsSelection(); showMoveToPlaylistDialog = true
            },
            com.example.ui.components.QuickBarExtra(Icons.Outlined.SwapVert, "Arrange", AccentSkyBlue) {
                selectedVideoPaths.clear()
                quickState.clear()
                isReorderMode = true
                Toast.makeText(context, "Arrange mode on — touch and hold, then drag to reorder", Toast.LENGTH_SHORT).show()
            }
        )
        com.example.ui.components.OnlineQuickActionBar(
            isDark = isDark,
            alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
            isSavedForLater = allLaterSaved,
            isFavourite = allFav,
            selectedCount = picks.size,
            onClearSelection = { finish() },
            extras = extras,
            onFavourite = {
                // all already favourite -> remove them all, otherwise favourite the ones that are not yet
                var now = false
                picks.forEach { p ->
                    val has = p.path in favSet
                    if (allFav || !has) now = toggleFavourite(plNow, p.path)
                }
                marksVersion++
                Toast.makeText(context, if (now) "Added to Favourite" else "Removed from Favourite", Toast.LENGTH_SHORT).show()
                finish()
            },
            onDownload = {
                if (picks.size > 1) {
                    quickBatchDownload = picks.map { p ->
                        com.example.ui.components.DownloadRequest(p.result.videoUrl, p.result.title, p.result.artist, p.result.thumbnailUrl, p.isAudio)
                    }
                } else {
                    quickDownload = com.example.ui.components.DownloadRequest(r.videoUrl, r.title, r.artist, r.thumbnailUrl, t.isAudio)
                }
                finish()
            },
            onPlayNext = {
                // reversed: the selected items keep their order at the front of the queue
                picks.asReversed().forEach { p ->
                    if (p.isAudio && p.audio != null) {
                        AudioPlaybackManager.playNext(p.audio)
                    } else {
                        com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, p.result)
                        com.example.util.OnlineVideoQueue.addNext(p.result)
                    }
                }
                Toast.makeText(context, if (picks.size > 1) "${picks.size} items will play next" else "Will play next: ${r.title}", Toast.LENGTH_SHORT).show()
                finish()
            },
            onPlayLast = {
                picks.forEach { p ->
                    if (p.isAudio && p.audio != null) {
                        AudioPlaybackManager.playLast(p.audio)
                    } else {
                        com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, p.result)
                        com.example.util.OnlineVideoQueue.addLast(p.result)
                    }
                }
                Toast.makeText(context, if (picks.size > 1) "${picks.size} items added to the end of the queue" else "Added to queue: ${r.title}", Toast.LENGTH_SHORT).show()
                finish()
            },
            onSaveToPlaylist = {
                picks.forEach { p -> com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, p.result) }
                quickPlaylistTargets = picks
                finish()
            },
            onWatchLater = {
                // all already saved -> remove them all, otherwise save the ones that are not saved yet
                var saved = false
                picks.forEach { p ->
                    val isSaved = com.example.util.OnlineMediaLibrary.isWatchLater(context, kind, p.result.videoUrl)
                    if (allLaterSaved || !isSaved) saved = com.example.util.OnlineMediaLibrary.toggleWatchLater(context, kind, p.result)
                }
                quickLaterVersion++
                Toast.makeText(context, if (saved) "Added to Watch later" else "Removed from Watch later", Toast.LENGTH_SHORT).show()
                finish()
            },
            onShare = {
                com.example.ui.components.shareOnlineLinks(context, picks.map { it.result.title to it.result.videoUrl })
                finish()
            }
        )
    }
}

// "Play queue" button while online videos wait in the queue (video folders only; audio uses the player's own queue)
val queuePl = effectiveSelectedPlaylist
if (queuePl != null && !queuePl.isAudio &&
    com.example.util.OnlineVideoQueue.items.isNotEmpty() && quickTarget == null && !isSelectionMode
) {
    Row(
        modifier = bottomEndAlign
            .padding(end = 16.dp, bottom = 18.dp)
            .shadow(14.dp, RoundedCornerShape(22.dp), ambientColor = AccentSkyBlue.copy(alpha = 0.4f), spotColor = AccentPink.copy(alpha = 0.5f))
            .clip(RoundedCornerShape(22.dp))
            .background(AccentGradient)
            .clickable {
                val q = com.example.util.OnlineVideoQueue.items.toList()
                com.example.util.OnlineVideoQueue.clear()
                val list = q.map { it.toOnlineVideoItem() }
                if (list.isNotEmpty()) onPlayVideo(list.first(), list)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Play queue (${com.example.util.OnlineVideoQueue.items.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

com.example.ui.components.DownloadRequestHost(quickDownload, isDark, uiState.glassBlurTransparency) { quickDownload = null }
com.example.ui.components.OnlineBatchDownloadHost(quickBatchDownload, isDark, uiState.glassBlurTransparency) { quickBatchDownload = null }

if (quickPlaylistTargets.isNotEmpty()) {
    AddToPlaylistDialog(
        selectedVideos = quickPlaylistTargets.mapNotNull { it.video },
        selectedAudioTracks = quickPlaylistTargets.mapNotNull { it.audio },
        isDark = isDark,
        glassBlurTransparency = uiState.glassBlurTransparency,
        onDismiss = { quickPlaylistTargets = emptyList() },
        onPlaylistUpdated = { quickPlaylistTargets = emptyList() }
    )
}

// ==========================================
// FLOATING BOTTOM TOOL ACTION BAR
// ==========================================
AnimatedVisibility(
    visible = isSelectionMode && !onlineSelectionBar,
    enter = slideInVertically { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
    modifier = bottomCenterAlign
        .padding(horizontal = 16.dp, vertical = 18.dp)
) {
    val alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f)
    val barBg = if (isDark) {
        if (alphaRatio >= 0.99f) Neutral.D0F172A
        else Neutral.D0F172A.copy(alpha = (0.70f + 0.30f * alphaRatio).coerceIn(0.40f, 1.0f))
    } else {
        if (alphaRatio >= 0.99f) Neutral.FFFFFF
        else Neutral.FFFFFF.copy(alpha = (0.75f + 0.25f * alphaRatio).coerceIn(0.45f, 1.0f))
    }
    val barShape = RoundedCornerShape(20.dp)

    AnimatedContent(
        targetState = showDeleteConfirmDialog,
        transitionSpec = {
            if (targetState) {
                (slideInVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)) { it } + fadeIn(animationSpec = androidx.compose.animation.core.tween(220)))
                    .togetherWith(slideOutVertically(animationSpec = androidx.compose.animation.core.tween(160)) { it / 2 } + fadeOut(animationSpec = androidx.compose.animation.core.tween(140)))
            } else {
                (slideInVertically(animationSpec = androidx.compose.animation.core.tween(200)) { it / 2 } + fadeIn(animationSpec = androidx.compose.animation.core.tween(200)))
                    .togetherWith(slideOutVertically(animationSpec = androidx.compose.animation.core.tween(160)) { it } + fadeOut(animationSpec = androidx.compose.animation.core.tween(140)))
            }
        },
        label = "PlaylistSelectionBarTransition"
    ) { isDeleting ->
        if (isDeleteInProgress) {
            BottomMoveCopyProgressBar(
                isDark = isDark,
                alphaRatio = alphaRatio,
                isMove = false,
                isDelete = true,
                customActionText = if (isVideoSelection || effectiveSelectedPlaylist != null) "Removing..." else "Deleting...",
                progressFraction = deleteProgressFraction,
                currentItemName = deleteItemName,
                completedCount = deleteCompletedCount,
                totalCount = deleteTotalCount
            )
        } else if (isDeleting && isPlaylistSelection && selectedPlaylistIds.isNotEmpty()) {
            val count = selectedPlaylistIds.size
            val firstName = playlists.find { it.id == selectedPlaylistIds.first() }?.name ?: "Playlist"
            val title = if (count == 1) "Delete \"$firstName\"?" else "Delete $count playlists?"
            BottomDeleteConfirmationBar(
                title = title,
                message = "Media files on disk will not be deleted.",
                count = count,
                isDark = isDark,
                alphaRatio = alphaRatio,
                itemNames = selectedPlaylistIds.map { id -> playlists.find { it.id == id }?.name ?: "Playlist" },
                onCancel = { showDeleteConfirmDialog = false },
                onConfirm = {
                    showDeleteConfirmDialog = false
                    val idsToDelete = selectedPlaylistIds.toList()
                    selectedPlaylistIds.clear()

                    isDeleteInProgress = true
                    deleteProgressFraction = 0f
                    deleteTotalCount = idsToDelete.size
                    deleteCompletedCount = 0
                    deleteItemName = ""

                    coroutineScope.launch(Dispatchers.IO) {
                        idsToDelete.forEachIndexed { index, id ->
                            val plName = playlists.find { it.id == id }?.name ?: "Playlist"
                            deleteItemName = plName
                            PlaylistManager.deletePlaylist(context, id)
                            deleteCompletedCount = index + 1
                            deleteProgressFraction = (index + 1).toFloat() / idsToDelete.size.coerceAtLeast(1)
                        }
                        withContext(Dispatchers.Main) {
                            deleteProgressFraction = 1f
                            kotlinx.coroutines.delay(200L)
                            isDeleteInProgress = false
                            val selPl = effectiveSelectedPlaylist
                            if (selPl != null && idsToDelete.contains(selPl.id)) {
                                setSelectedPl(null)
                            }
                            refreshPlaylists()
                            Toast.makeText(context, "Deleted $count playlist(s)", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        } else if (isDeleting && isVideoSelection && selectedVideoPaths.isNotEmpty()) {
            val count = selectedVideoPaths.size
            val isAudioPl = effectiveSelectedPlaylist?.isAudio == true
            val title = if (count == 1) "Remove from playlist?" else "Remove $count ${if (isAudioPl) "audio tracks" else "videos"}?"
            BottomDeleteConfirmationBar(
                title = title,
                message = "Media files on disk will not be deleted.",
                count = count,
                isDark = isDark,
                alphaRatio = alphaRatio,
                itemNames = selectedVideoPaths.map { it.trimEnd('/').substringAfterLast('/') },
                onCancel = { showDeleteConfirmDialog = false },
                onConfirm = {
                    showDeleteConfirmDialog = false
                    val currentPl = effectiveSelectedPlaylist
                    val pathsToRemove = selectedVideoPaths.toList()
                    selectedVideoPaths.clear()
                    if (currentPl != null) {
                        isDeleteInProgress = true
                        deleteProgressFraction = 0f
                        deleteTotalCount = pathsToRemove.size
                        deleteCompletedCount = 0
                        deleteItemName = ""

                        coroutineScope.launch(Dispatchers.IO) {
                            pathsToRemove.forEachIndexed { index, vPath ->
                                val itemName = vPath.substringAfterLast('/')
                                deleteItemName = itemName
                                if (com.example.util.FavouritesFolder.isFavouritesId(currentPl.id)) {
                                    com.example.util.FavouritesFolder.removeEverywhere(context, playlists.toList(), currentPl.isAudio, vPath)
                                } else {
                                    PlaylistManager.removeVideoFromPlaylist(context, currentPl.id, vPath)
                                }
                                deleteCompletedCount = index + 1
                                deleteProgressFraction = (index + 1).toFloat() / pathsToRemove.size.coerceAtLeast(1)
                            }
                            withContext(Dispatchers.Main) {
                                deleteProgressFraction = 1f
                                kotlinx.coroutines.delay(200L)
                                isDeleteInProgress = false
                                refreshPlaylists()
                                Toast.makeText(context, "Removed $count ${if (isAudioPl) "audio track(s)" else "video(s)"} from playlist", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .liquidGlassToolbarOr(barShape, isDark) {
                        shadow(
                            elevation = 18.dp,
                            shape = barShape,
                            ambientColor = AccentSkyBlue.copy(alpha = 0.35f),
                            spotColor = AccentPink.copy(alpha = 0.40f)
                        )
                            .clip(barShape)
                            .background(barBg)
                            .border(
                                width = 1.5.dp,
                                brush = AccentGradient,
                                shape = barShape
                            )
                    }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isPlaylistSelection) {
                    // Actions for Selected Playlist(s) in Root List:
                    // Rename (Inline), Delete (Bottom Confirmation), Copy, Play (NO Redundant Share)
                    val canRename = selectedPlaylistIds.size == 1
                    val canDelete = selectedPlaylistIds.isNotEmpty()
                    val canDuplicate = selectedPlaylistIds.isNotEmpty()
                    val canPlay = selectedPlaylistIds.isNotEmpty()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BottomSelectionBarItem(
                            icon = Icons.Outlined.DriveFileRenameOutline,
                            label = "Rename",
                            tint = if (canRename) primaryText else primaryText.copy(alpha = 0.35f),
                            enabled = canRename,
                            onClick = {
                                val singleId = selectedPlaylistIds.firstOrNull()
                                if (singleId != null) {
                                    renamingPlaylistId = singleId
                                }
                            }
                        )
                        BottomSelectionBarItem(
                            icon = Icons.Outlined.DeleteOutline,
                            label = "Delete",
                            tint = if (canDelete) Color(0xFFEF4444) else Color(0xFFEF4444).copy(alpha = 0.35f),
                            enabled = canDelete,
                            onClick = {
                                showDeleteConfirmDialog = true
                            }
                        )
                        BottomSelectionBarItem(
                            icon = Icons.Outlined.ContentCopy,
                            label = "Copy",
                            tint = if (canDuplicate) AccentMid else AccentMid.copy(alpha = 0.35f),
                            enabled = canDuplicate,
                            onClick = {
                                selectedPlaylistIds.forEach { id ->
                                    PlaylistManager.duplicatePlaylist(context, id)
                                }
                                selectedPlaylistIds.clear()
                                refreshPlaylists()
                                Toast.makeText(context, "Playlist(s) duplicated", Toast.LENGTH_SHORT).show()
                            }
                        )
                        BottomSelectionBarItem(
                            icon = Icons.Filled.PlayArrow,
                            label = "Play",
                            tint = if (canPlay) AccentSkyBlue else AccentSkyBlue.copy(alpha = 0.35f),
                            enabled = canPlay,
                            onClick = {
                                val selectedPls = playlists.filter { selectedPlaylistIds.contains(it.id) }
                                val firstAudioPl = selectedPls.firstOrNull { it.isAudio }
                                if (firstAudioPl != null) {
                                    val tracks = firstAudioPl.videoPaths.mapNotNull { path -> allAudioTracks.find { it.path == path } }
                                    if (tracks.isNotEmpty()) {
                                        selectedPlaylistIds.clear()
                                        AudioPlaybackManager.playTrack(context, tracks.first(), tracks)
                                        AudioPlaybackManager.openFullScreen()
                                    } else Toast.makeText(context, "Selected audio playlist has no available tracks", Toast.LENGTH_SHORT).show()
                                } else {
                                    val allPlVideos = selectedPls.flatMap { PlaylistManager.getVideosForPlaylist(it, allLibraryVideos) }.distinctBy { it.path }
                                    if (allPlVideos.isNotEmpty()) {
                                        selectedPlaylistIds.clear()
                                        onPlayVideo(allPlVideos.first(), allPlVideos)
                                    } else Toast.makeText(context, "Selected playlists have no videos", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                } else if (isVideoSelection && effectiveSelectedPlaylist != null) {
                    val currentPl = effectiveSelectedPlaylist
                    val canRenameItem = selectedVideoPaths.size == 1
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BottomSelectionBarItem(
                            icon = Icons.Outlined.DriveFileRenameOutline,
                            label = "Rename",
                            tint = if (canRenameItem) primaryText else primaryText.copy(alpha = 0.35f),
                            enabled = canRenameItem,
                            onClick = { renamingVideoPath = selectedVideoPaths.firstOrNull() }
                        )
                        BottomSelectionBarItem(
                            icon = Icons.Outlined.DeleteOutline,
                            label = "Remove",
                            tint = Color(0xFFEF4444),
                            enabled = selectedVideoPaths.isNotEmpty(),
                            onClick = { showDeleteConfirmDialog = true }
                        )
                        BottomSelectionBarItem(
                            icon = Icons.Outlined.DriveFileMove,
                            label = "Move",
                            tint = AccentMid,
                            enabled = selectedVideoPaths.isNotEmpty(),
                            onClick = { showMoveToPlaylistDialog = true }
                        )
                        BottomSelectionBarItem(
                            icon = Icons.Outlined.SwapVert,
                            label = "Arrange",
                            tint = AccentSkyBlue,
                            enabled = selectedVideoPaths.isNotEmpty(),
                            onClick = {
                                selectedVideoPaths.clear()
                                isReorderMode = true
                                Toast.makeText(
                                    context,
                                    "Arrange mode on — touch and hold, then drag to reorder",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// FLOATING ARRANGE MODE DONE BAR
// ==========================================
AnimatedVisibility(
    visible = isReorderMode,
    enter = slideInVertically { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
    modifier = bottomCenterAlign
        .padding(horizontal = 24.dp, vertical = 20.dp)
) {
    Box(
        modifier = Modifier
            .shadow(16.dp, CircleShape, spotColor = AccentSkyBlue.copy(alpha = 0.5f))
            .clip(CircleShape)
            .background(AccentGradient)
            .clickable {
                isReorderMode = false
                Toast.makeText(context, "Playlist order saved", Toast.LENGTH_SHORT).show()
            }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StyledIcon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Done",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Done Arranging",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// ==========================================
// DIALOGS
// ==========================================

// Move selected items to another playlist (same picker as Home's "add to playlist")
val movePl = effectiveSelectedPlaylist
if (showMoveToPlaylistDialog && movePl != null && selectedVideoPaths.isNotEmpty()) {
    val movePaths = selectedVideoPaths.toList()
    val moveVideos = if (movePl.isAudio) emptyList() else
        PlaylistManager.getVideosForPlaylist(movePl, allLibraryVideos).filter { movePaths.contains(it.path) }
    val moveTracks = if (movePl.isAudio) movePaths.mapNotNull { pth -> allAudioTracks.firstOrNull { it.path == pth } } else emptyList()
    if (moveVideos.isEmpty() && moveTracks.isEmpty()) {
        showMoveToPlaylistDialog = false
        Toast.makeText(context, "Selected items are not available to move", Toast.LENGTH_SHORT).show()
    } else {
        AddToPlaylistDialog(
            selectedVideos = moveVideos,
            selectedAudioTracks = moveTracks,
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            moveFromPlaylistId = movePl.id,
            onDismiss = { showMoveToPlaylistDialog = false },
            onPlaylistUpdated = {
                showMoveToPlaylistDialog = false
                selectedVideoPaths.clear()
                refreshPlaylists()
            }
        )
    }
}

// ---- Floating "+ Create Playlist": translucent bottom sheets ----
if (playlistSheetStage == 1) {
    PlaylistOptionsSheet(
        isDark = isDark,
        glassBlurTransparency = uiState.glassBlurTransparency,
        onDismiss = { playlistSheetStage = 0 },
        onCreateEmpty = { playlistSheetStage = 2 },
        onAddFromUrl = {
            importErrorMessage = null
            playlistSheetStage = 3
        },
        onAddArchive = {
            importErrorMessage = null
            playlistSheetStage = 4
        }
    )
}
if (playlistSheetStage == 2) {
    CreateEmptyPlaylistSheet(
        isDark = isDark,
        glassBlurTransparency = uiState.glassBlurTransparency,
        title = if (selectedMediaTab == "AUDIO") "Create Audio Playlist" else "Create Video Playlist",
        onDismiss = { playlistSheetStage = 0 },
        onCreate = { name ->
            val targetType = selectedMediaTab
            playlistSheetStage = 0
            coroutineScope.launch {
                withContext(Dispatchers.IO) {
                    PlaylistManager.createPlaylist(context, name, mediaType = targetType)
                }
                refreshPlaylists()
                Toast.makeText(context, "Playlist created: $name", Toast.LENGTH_SHORT).show()
            }
        }
    )
}
if (playlistSheetStage == 3) {
    AddPlaylistFromUrlSheet(
        isDark = isDark,
        glassBlurTransparency = uiState.glassBlurTransparency,
        isImporting = isImportingPlaylist,
        errorMessage = importErrorMessage,
        onDismiss = {
            importJob?.cancel()
            isImportingPlaylist = false
            importErrorMessage = null
            playlistSheetStage = 0
        },
        onAddFromUrl = { url, userAgent ->
            val validationError = PlaylistImporter.validateUrl(url)
            if (validationError != null) {
                importErrorMessage = validationError
            } else {
                runPlaylistImport {
                    PlaylistImporter.importFromUrl(context, url, userAgent, mediaType = selectedMediaTab)
                }
            }
        },
        onChooseLocalFile = {
            importErrorMessage = null
            m3uPickerLauncher.launch(arrayOf("*/*"))
        },
        onInputChanged = { if (importErrorMessage != null) importErrorMessage = null }
    )
}

if (playlistSheetStage == 4) {
    AddArchivePlaylistSheet(
        isDark = isDark,
        glassBlurTransparency = uiState.glassBlurTransparency,
        isImporting = isImportingPlaylist,
        errorMessage = importErrorMessage,
        onDismiss = {
            importJob?.cancel()
            isImportingPlaylist = false
            importErrorMessage = null
            playlistSheetStage = 0
        },
        onAddFromLink = { url, playlistName, userAgent ->
            val validationError = PlaylistImporter.validateUrl(url)
            if (validationError != null) {
                importErrorMessage = validationError
            } else {
                runPlaylistImport {
                    PlaylistImporter.importFromArchiveUrl(context, url, playlistName, userAgent)
                }
            }
        },
        onChooseFile = {
            importErrorMessage = null
            archivePickerLauncher.launch(arrayOf("*/*"))
        },
        onInputChanged = { if (importErrorMessage != null) importErrorMessage = null }
    )
}

// Rename Playlist Dialog
if (showRenameDialog && renamePlaylistTargetId != null) {
    RenameDialog(
        title = "Rename Playlist",
        initialText = renamePlaylistName,
        isDark = isDark,
        alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.2f, 1f),
        onDismiss = {
            showRenameDialog = false
            renamePlaylistTargetId = null
        },
        onConfirm = { newName ->
            val targetId = renamePlaylistTargetId
            showRenameDialog = false
            renamePlaylistTargetId = null
            if (targetId != null && newName.isNotBlank()) {
                PlaylistManager.renamePlaylist(context, targetId, newName)
                selectedPlaylistIds.clear()
                refreshPlaylists()
                Toast.makeText(context, "Playlist renamed to $newName", Toast.LENGTH_SHORT).show()
            }
        }
    )
}

// Rename Video in Playlist Dialog
if (showRenameVideoDialog && videoToRename != null) {
    val currentTargetVideo = videoToRename!!
    RenameDialog(
        title = "Rename Video",
        initialText = renameVideoNameText,
        isDark = isDark,
        alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.2f, 1f),
        onDismiss = {
            showRenameVideoDialog = false
            videoToRename = null
        },
        onConfirm = { newBaseName ->
            showRenameVideoDialog = false
            val srcFile = File(currentTargetVideo.path)
            val ext = srcFile.extension
            val finalFileName = if (ext.isNotBlank()) "$newBaseName.$ext" else newBaseName
            videoToRename = null

            coroutineScope.launch(Dispatchers.IO) {
                val success = VideoFileManager.renameVideo(context, currentTargetVideo, finalFileName)
                withContext(Dispatchers.Main) {
                    if (success) {
                        Toast.makeText(context, "Video renamed to $finalFileName", Toast.LENGTH_SHORT).show()
                        selectedVideoPaths.clear()
                        refreshPlaylists()
                    } else {
                        Toast.makeText(context, "Failed to rename video file", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    )
}
}
