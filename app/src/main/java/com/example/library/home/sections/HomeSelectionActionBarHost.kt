package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.BottomMoveCopyProgressBar
import com.example.ui.components.DeleteAnimState
import com.example.ui.components.DirectoryPickerAction
import com.example.util.VideoFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bottom selection action bar, move/copy/delete progress bar, and inline delete confirmation bar.
 * Feature: Home Selection Bar. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun BoxScope.HomeSelectionActionBarHost(
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists,
    isDark: Boolean
) {
    val context = state.context
    val uiState = state.uiState
    val currentFolder = state.currentFolder

    AnimatedVisibility(
        visible = state.isHomeSelectionMode,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 16.dp, vertical = 18.dp)
    ) {
        AnimatedContent(
            targetState = state.showDeleteConfirmDialog,
            transitionSpec = {
                if (targetState) {
                    (slideInVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)) { it } + fadeIn(animationSpec = tween(220)))
                        .togetherWith(slideOutVertically(animationSpec = tween(160)) { it / 2 } + fadeOut(animationSpec = tween(140)))
                } else {
                    (slideInVertically(animationSpec = tween(200)) { it / 2 } + fadeIn(animationSpec = tween(200)))
                        .togetherWith(slideOutVertically(animationSpec = tween(160)) { it } + fadeOut(animationSpec = tween(140)))
                }
            },
            label = "SelectionBottomBarTransition"
        ) { isDeleting ->
            if (isDeleting) {
                val count = state.totalSelectedCount
                val itemTypeStr = if (state.isFolderSelection) {
                    if (count > 1) "$count folders" else "folder"
                } else {
                    if (count > 1) "$count videos" else "video"
                }
                BottomDeleteConfirmationBar(
                    title = "Delete $itemTypeStr?",
                    message = "Permanently delete? Action cannot be undone.",
                    count = count,
                    isDark = isDark,
                    alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                    itemNames = if (state.isFolderSelection) {
                        (if (currentFolder != null) lists.displayedSubFolders else lists.displayedFolders)
                            .filter { state.selectedFolderIds.contains(it.id) }.map { it.name }
                    } else {
                        (if (currentFolder != null) lists.displayedVideos else lists.allLibraryVideos)
                            .filter { state.selectedVideoPaths.contains(it.path) }.map { it.displayName }
                    },
                    onCancel = { state.showDeleteConfirmDialog = false },
                    onConfirm = {
                        state.showDeleteConfirmDialog = false
                        val deletingFolderIds = state.selectedFolderIds.toSet()
                        val deletingVideoPaths = state.selectedVideoPaths.toSet()
                        val isFolderDel = state.isFolderSelection

                        val allFoldersSnapshot = if (currentFolder != null) lists.displayedSubFolders.toList() else lists.displayedFolders.toList()
                        val allVideosSnapshot = if (currentFolder != null) lists.displayedVideos.toList() else lists.allLibraryVideos.toList()
                        val foldersToDelete = allFoldersSnapshot.filter { deletingFolderIds.contains(it.id) }
                        val videosToDelete = allVideosSnapshot.filter { deletingVideoPaths.contains(it.path) }

                        state.isMoveCopyInProgress = true
                        state.moveCopyIsDelete = true
                        DeleteAnimState.start(
                            (if (isFolderDel) foldersToDelete.map { it.id } else videosToDelete.map { it.path }).toSet()
                        )
                        state.moveCopyProgressFraction = 0f
                        state.moveCopyTotalCount = if (isFolderDel) foldersToDelete.size else videosToDelete.size
                        state.moveCopyCompletedCount = 0
                        state.moveCopyItemName = ""

                        state.coroutineScope.launch(Dispatchers.IO) {
                            var deletedCount = 0
                            if (isFolderDel) {
                                for ((index, folder) in foldersToDelete.withIndex()) {
                                    state.moveCopyItemName = folder.name
                                    val c = VideoFileManager.deleteFolderVideos(context, folder) { fraction, _, _, itemName ->
                                        val overallFraction = (index + fraction) / foldersToDelete.size.coerceAtLeast(1)
                                        state.moveCopyProgressFraction = overallFraction
                                        state.moveCopyItemName = itemName
                                    }
                                    deletedCount += c
                                    state.moveCopyCompletedCount = index + 1
                                    state.moveCopyProgressFraction = (index + 1).toFloat() / foldersToDelete.size.coerceAtLeast(1)
                                }
                            } else {
                                deletedCount = VideoFileManager.deleteVideos(context, videosToDelete) { fraction, completed, _, itemName ->
                                    state.moveCopyProgressFraction = fraction
                                    state.moveCopyCompletedCount = completed
                                    state.moveCopyItemName = itemName
                                }
                            }
                            if (deletedCount > 0) {
                                withContext(Dispatchers.Main) { DeleteAnimState.exiting = true }
                                kotlinx.coroutines.delay(420L)
                            }
                            withContext(Dispatchers.Main) {
                                for (existing in state.videoFolders.toList()) {
                                    val pruned = pruneDeletedFromFolder(existing, deletingVideoPaths, deletingFolderIds)
                                    val idx = state.videoFolders.indexOfFirst { it.id == existing.id }
                                    if (idx == -1) continue
                                    if (pruned == null) {
                                        state.videoFolders.removeAt(idx)
                                    } else if (state.videoFolders[idx] != pruned) {
                                        state.videoFolders[idx] = pruned
                                    }
                                }

                                if (state.folderStack.isNotEmpty()) {
                                    val prunedStack = mutableListOf<VideoFolder>()
                                    for (stacked in state.folderStack) {
                                        val pruned = pruneDeletedFromFolder(stacked, deletingVideoPaths, deletingFolderIds)
                                        if (pruned == null) break
                                        prunedStack.add(pruned)
                                    }
                                    state.folderStack.clear()
                                    state.folderStack.addAll(prunedStack)
                                    state.syncFolderStackToViewModel()
                                }
                            }
                            state.reloadFoldersAndWaitAfterMutation()
                            withContext(Dispatchers.Main) {
                                state.moveCopyProgressFraction = 1f
                                kotlinx.coroutines.delay(120L)
                                state.isMoveCopyInProgress = false
                                state.moveCopyIsDelete = false
                                DeleteAnimState.clear()
                                state.clearSelection()
                                Toast.makeText(
                                    context,
                                    if (deletedCount > 0) "Deleted $deletedCount item(s)" else "Nothing was deleted",
                                    Toast.LENGTH_SHORT
                                ).show()
                                state.reloadFolders()
                            }
                        }
                    }
                )
            } else if (state.isMoveCopyInProgress) {
                BottomMoveCopyProgressBar(
                    isDark = isDark,
                    alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                    isMove = state.moveCopyIsMove,
                    isDelete = state.moveCopyIsDelete,
                    progressFraction = state.moveCopyProgressFraction,
                    currentItemName = state.moveCopyItemName,
                    completedCount = state.moveCopyCompletedCount,
                    totalCount = state.moveCopyTotalCount
                )
            } else {
                BottomSelectionBar(
                    isDark = isDark,
                    alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                    canRename = (state.selectedFolderIds.size == 1 && state.selectedVideoPaths.isEmpty()) ||
                        (state.selectedVideoPaths.isNotEmpty() && state.selectedFolderIds.isEmpty()),
                    canDelete = state.totalSelectedCount > 0,
                    canMove = state.totalSelectedCount > 0,
                    canCopy = state.totalSelectedCount > 0,
                    canPlaylist = state.totalSelectedCount > 0,
                    playlistIconRes = R.drawable.viaura_playlist_video,
                    onRename = {
                        if (state.selectedFolderIds.size == 1 && state.selectedVideoPaths.isEmpty()) {
                            state.renamingFolderId = state.selectedFolderIds.first()
                            state.renamingVideoPath = null
                        } else if (state.selectedVideoPaths.size == 1 && state.selectedFolderIds.isEmpty()) {
                            state.renamingVideoPath = state.selectedVideoPaths.first()
                            state.renamingFolderId = null
                        } else if (state.selectedVideoPaths.size > 1 && state.selectedFolderIds.isEmpty()) {
                            state.renamingVideoPath = null
                            state.renamingFolderId = null
                            state.bulkRenameVideos = (if (currentFolder != null) lists.displayedVideos else lists.allLibraryVideos)
                                .filter { state.selectedVideoPaths.contains(it.path) }
                        }
                    },
                    onDelete = {
                        if (state.totalSelectedCount > 0) state.showDeleteConfirmDialog = true
                    },
                    onMove = {
                        if (state.totalSelectedCount > 0) {
                            state.dirPickerAction = DirectoryPickerAction.MOVE
                            state.showDirectoryPickerSheet = true
                        }
                    },
                    onCopy = {
                        if (state.totalSelectedCount > 0) {
                            state.dirPickerAction = DirectoryPickerAction.COPY
                            state.showDirectoryPickerSheet = true
                        }
                    },
                    onPlaylist = {
                        if (state.totalSelectedCount > 0) state.showAddToPlaylistDialog = true
                    }
                )
            }
        }
    }
}
