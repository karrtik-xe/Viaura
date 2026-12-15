package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.ui.components.StoragePermissionDialog
import com.example.ui.state.SettingsPreferencesManager
import com.example.util.PlaybackHistoryManager

/**
 * Media Information overlays, folder information sheets, storage permission dialog,
 * create-folder dialog, and last-watched resume dialog for the Home screen.
 * Feature: Home Info & Utility Overlays. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun HomeInfoAndSettingsOverlays(
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists,
    isDark: Boolean,
    onRequestPermissions: (() -> Unit)?,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit
) {
    val context = state.context
    val uiState = state.uiState

    if (state.selectedVideoForInfo != null) {
        MediaInformationScreen(
            video = state.selectedVideoForInfo!!,
            uiState = uiState,
            onBack = { state.selectedVideoForInfo = null },
            onSettingsClick = { state.showSettingsSheetState.value = true }
        )
    }

    if (state.showFolderInfoSheet && state.selectedFolderForInfo != null) {
        FolderInformationSheet(
            folder = state.selectedFolderForInfo!!,
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onDismiss = {
                state.showFolderInfoSheet = false
                state.selectedFolderForInfo = null
            }
        )
    }

    if (state.selectedAudioForInfo != null) {
        val audio = state.selectedAudioForInfo!!
        val videoItem = VideoItem(
            id = audio.id,
            uri = audio.uri,
            displayName = audio.title,
            path = audio.path,
            sizeBytes = audio.sizeBytes,
            durationMs = audio.durationMs,
            dateModified = audio.dateModified
        )
        MediaInformationScreen(
            video = videoItem,
            uiState = uiState,
            onBack = { state.selectedAudioForInfo = null },
            isAudio = true
        )
    }

    if (state.showAudioFolderInfoSheet && state.selectedAudioFolderForInfo != null) {
        AudioFolderInformationSheet(
            folder = state.selectedAudioFolderForInfo!!,
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onDismiss = {
                state.showAudioFolderInfoSheet = false
                state.selectedAudioFolderForInfo = null
            }
        )
    }

    if (state.showPermissionDialog) {
        StoragePermissionDialog(
            isDark = isDark,
            appScale = uiState.appScale,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onRequestPermissions = onRequestPermissions,
            onDismiss = { state.showPermissionDialog = false },
            onPermissionGranted = {
                state.showPermissionDialog = false
                state.hasPermission = true
                state.viewModel?.setHasMediaPermission(true)
                state.viewModel?.triggerLibraryRefresh()
                state.reloadFolders(true)
            }
        )
    }

    if (state.showCreateFolderDialog) {
        CreateFolderDialog(
            isDark = isDark,
            transparencyPercent = uiState.glassBlurTransparency,
            onDismiss = { state.showCreateFolderDialog = false },
            onCreate = { newFolderName ->
                if (newFolderName.isNotBlank()) {
                    if (!state.customFolders.contains(newFolderName)) {
                        state.customFolders.add(0, newFolderName)
                        SettingsPreferencesManager.saveCustomFolders(context, state.customFolders.toSet())
                        state.reloadFolders()
                        Toast.makeText(context, "Folder created: $newFolderName", Toast.LENGTH_SHORT).show()
                    }
                }
                state.showCreateFolderDialog = false
            }
        )
    }

    if (state.showLastWatchedDialog) {
        val lastRecord = remember(state.showLastWatchedDialog) {
            PlaybackHistoryManager.getLastWatchedRecord(context)
        }
        LastWatchedResumeDialog(
            isDark = isDark,
            lastRecord = lastRecord,
            onDismiss = { state.showLastWatchedDialog = false },
            onResumePlay = {
                state.showLastWatchedDialog = false
                val targetVideo = if (lastRecord != null) {
                    lists.allLibraryVideos.find {
                        (lastRecord.videoId > 0 && it.id == lastRecord.videoId) ||
                            (lastRecord.path.isNotBlank() && it.path == lastRecord.path) ||
                            (lastRecord.title.isNotBlank() && it.displayName == lastRecord.title)
                    } ?: VideoItem(
                        id = if (lastRecord.videoId > 0) lastRecord.videoId else 1L,
                        uri = if (lastRecord.uriString.isNotBlank()) Uri.parse(lastRecord.uriString) else Uri.EMPTY,
                        displayName = lastRecord.title.ifBlank { "Sample Video" },
                        path = lastRecord.path,
                        sizeBytes = 1420000000L,
                        durationMs = if (lastRecord.durationMs > 0) lastRecord.durationMs else 1440000L,
                        dateModified = lastRecord.lastWatchedTimestamp / 1000L,
                        isNew = false
                    )
                } else {
                    lists.allLibraryVideos.firstOrNull() ?: lists.displayedVideos.firstOrNull()
                }

                if (targetVideo != null) {
                    onPlayVideo(targetVideo, if (lists.allLibraryVideos.isNotEmpty()) lists.allLibraryVideos else lists.displayedVideos)
                }
            }
        )
    }
}
