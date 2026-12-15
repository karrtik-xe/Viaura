package com.example.ui.screens

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.BulkRenameSheet
import com.example.ui.components.DirectoryPickerAction
import com.example.ui.components.FloatingDirectoryPickerSheet
import com.example.ui.components.SettingsSheet
import com.example.ui.components.SettingsSheetGate
import com.example.ui.state.AppLanguage
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.HwAccelMode
import com.example.ui.state.ThemeMode
import com.example.util.AppHaptics
import com.example.util.PlaylistManager
import com.example.util.VideoFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings dashboard gate and file/playlist mutation sheets (rename, bulk rename,
 * move/copy directory picker, add-to-playlist, clear/delete playlist).
 * Feature: Home Settings & File Mutation Dialogs. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun HomeFileMutationDialogsHost(
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists,
    isDark: Boolean,
    onThemeChange: (ThemeMode) -> Unit,
    onScaleChange: (Float) -> Unit,
    onGlassBlurTransparencyChange: (Float) -> Unit,
    onSideBySideChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onFrameStepChange: (Int) -> Unit,
    onCopyTimestampChange: (Boolean) -> Unit,
    onHwAccelModeChange: (HwAccelMode) -> Unit,
    onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit
) {
    val context = state.context
    val uiState = state.uiState
    val viewModel = state.viewModel
    val currentFolder = state.currentFolder

    SettingsSheetGate(visible = state.showSettingsSheetState) {
        val settingsHapticView = LocalView.current
        LaunchedEffect(Unit) { AppHaptics.performClick(settingsHapticView) }
        SettingsSheet(
            uiState = uiState,
            onDismiss = { state.showSettingsSheetState.value = false },
            onThemeChange = onThemeChange,
            onScaleChange = onScaleChange,
            onGlassBlurTransparencyChange = onGlassBlurTransparencyChange,
            onSideBySideChange = onSideBySideChange,
            onLanguageChange = onLanguageChange,
            onFrameStepChange = onFrameStepChange,
            onCopyTimestampChange = onCopyTimestampChange,
            onHwAccelModeChange = onHwAccelModeChange,
            onGestureSensitivityModeChange = { mode ->
                if (viewModel != null) viewModel.setGestureSensitivityMode(mode)
                else onGestureSensitivityModeChange(mode)
            },
            onShowPlayerNotificationsChange = { viewModel?.setShowPlayerNotifications(it) },
            onSeekbarStyleChange = { viewModel?.setSeekbarStyle(it) },
            onPlayerLayoutConfigChange = { viewModel?.setPlayerLayoutConfig(it) },
            onResetPlayerLayoutConfig = { viewModel?.resetPlayerLayoutConfig() },
            onPreferredAudioLanguagesChange = { viewModel?.setPreferredAudioLanguages(it) },
            onApplyAudioLanguageToSelectedContentOnlyChange = { viewModel?.setApplyAudioLanguageToSelectedContentOnly(it) },
            onSelectedAudioFoldersChange = { viewModel?.setSelectedAudioFolders(it) },
            onSelectedAudioVideosChange = { viewModel?.setSelectedAudioVideos(it) },
            onEnableAudioPitchCorrectionChange = { viewModel?.setEnableAudioPitchCorrection(it) },
            onVolumeNormalizationChange = { viewModel?.setVolumeNormalization(it) },
            onBackgroundPlaybackChange = { viewModel?.setBackgroundPlayback(it) },
            onAudioChannelModeChange = { viewModel?.setAudioChannelMode(it) },
            onVolumeBoostCapChange = { viewModel?.setVolumeBoostCap(it) },
            onRememberSelectedAudioTrackChange = { viewModel?.setRememberSelectedAudioTrack(it) },
            onPlayerSettingsChange = { viewModel?.setPlayerSettings(it) },
            onAppThemeChange = { viewModel?.setAppTheme(it) },
            onCustomThemeGradientChange = { id, cols -> viewModel?.setCustomThemeGradient(id, cols) },
            onAmoledBlackModeChange = { viewModel?.setAmoledBlackMode(it) },
            onLiquidGlassModeChange = { viewModel?.setLiquidGlassMode(it) },
            onLiquidGlassParamsChange = { viewModel?.setLiquidGlassParams(it) },
            onLiquidGlassControlsChange = { viewModel?.setLiquidGlassControls(it) },
            onUseSystemFontChange = { viewModel?.setUseSystemFont(it) },
            onHapticFeedbackChange = { viewModel?.setHapticFeedback(it) },
            onShowFullNameChange = { viewModel?.setShowFullName(it) },
            onShowNewVideoLabelChange = { viewModel?.setShowNewVideoLabel(it) },
            onNewVideoDaysThresholdChange = { viewModel?.setNewVideoDaysThreshold(it) },
            onShowFolderUnplayedBadgeChange = { viewModel?.setShowFolderUnplayedBadge(it) },
            onAutoScrollToLastPlayedChange = { viewModel?.setAutoScrollToLastPlayed(it) },
            onTreePathCompressionChange = { viewModel?.setTreePathCompression(it) },
            onDualPaneViewChange = { viewModel?.setDualPaneView(it) },
            onWatchedThresholdPercentChange = { viewModel?.setWatchedThresholdPercent(it) },
            onShowVideoThumbnailsChange = { viewModel?.setShowVideoThumbnails(it) },
            onThumbnailStrategyChange = { viewModel?.setThumbnailStrategy(it) },
            onThumbnailQualityChange = { viewModel?.setThumbnailQuality(it) },
            onTapThumbnailToSelectChange = { viewModel?.setTapThumbnailToSelect(it) },
            onShowNetworkThumbnailsChange = { viewModel?.setShowNetworkThumbnails(it) },
            onShowHomeTabChange = { viewModel?.setShowHomeTab(it) },
            onShowMusicTabChange = { viewModel?.setShowMusicTab(it) },
            onShowRecentsTabChange = { viewModel?.setShowRecentsTab(it) },
            onShowPlaylistsTabChange = { viewModel?.setShowPlaylistsTab(it) },
            onShowNetworkTabChange = { viewModel?.setShowNetworkTab(it) },
            onShowDownloadsTabChange = { viewModel?.setShowDownloadsTab(it) },
            onControlsAnimationStyleChange = { viewModel?.setControlsAnimationStyle(it) },
            onVideoOpeningAnimationChange = { viewModel?.setVideoOpeningAnimation(it) },
            onScreenNavigationStyleChange = { viewModel?.setScreenNavigationStyle(it) },
            onTabNavigationStyleChange = { viewModel?.setTabNavigationStyle(it) },
            onAnimationSpeedChange = { viewModel?.setAnimationSpeed(it) },
            viewModel = viewModel
        )
    }

    if (state.showRenameFolderDialog && state.folderToRename != null) {
        RenameDialog(
            title = "Rename Folder",
            initialText = state.renameFolderNameText,
            isDark = isDark,
            alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
            onDismiss = {
                state.showRenameFolderDialog = false
                state.folderToRename = null
            },
            onConfirm = { newName ->
                state.showRenameFolderDialog = false
                state.folderToRename?.let { f ->
                    state.coroutineScope.launch(Dispatchers.IO) {
                        val success = VideoFileManager.renameFolder(context, f, newName)
                        withContext(Dispatchers.Main) {
                            if (success) {
                                Toast.makeText(context, "Folder renamed to \"$newName\"", Toast.LENGTH_SHORT).show()
                                state.reloadFolders()
                                state.clearSelection()
                            } else {
                                Toast.makeText(context, "Failed to rename folder", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                state.folderToRename = null
            }
        )
    }

    if (state.showRenameVideoDialog && state.videoToRename != null) {
        RenameDialog(
            title = "Rename Video",
            initialText = state.renameVideoNameText,
            isDark = isDark,
            alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
            onDismiss = {
                state.showRenameVideoDialog = false
                state.videoToRename = null
            },
            onConfirm = { newName ->
                state.showRenameVideoDialog = false
                state.videoToRename?.let { v ->
                    state.coroutineScope.launch(Dispatchers.IO) {
                        val success = VideoFileManager.renameVideo(context, v, newName)
                        withContext(Dispatchers.Main) {
                            if (success) {
                                Toast.makeText(context, "Video renamed to \"$newName\"", Toast.LENGTH_SHORT).show()
                                state.reloadFolders()
                                state.clearSelection()
                            } else {
                                Toast.makeText(context, "Failed to rename video", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                state.videoToRename = null
            }
        )
    }

    if (state.bulkRenameVideos.size > 1) {
        BulkRenameSheet(
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            videos = state.bulkRenameVideos,
            onDismiss = { state.bulkRenameVideos = emptyList() },
            onConfirm = { renames ->
                state.bulkRenameVideos = emptyList()
                if (renames.isNotEmpty()) {
                    state.coroutineScope.launch {
                        val result = VideoFileManager.bulkRenameVideos(context, renames)
                        val msg = if (result.failed.isEmpty()) {
                            "Renamed ${result.renamed} video(s)"
                        } else {
                            "Renamed ${result.renamed}, failed ${result.failed.size}"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        state.reloadFolders()
                        state.clearSelection()
                    }
                }
            }
        )
    }

    if (state.showDirectoryPickerSheet) {
        val count = state.totalSelectedCount
        val itemDesc = if (state.isFolderSelection) {
            if (count > 1) "$count folders" else "1 folder"
        } else {
            if (count > 1) "$count videos" else "1 video"
        }
        val initialPath = if (state.isFolderSelection) {
            val allFolders = if (currentFolder != null) lists.displayedSubFolders else lists.displayedFolders
            allFolders.find { state.selectedFolderIds.contains(it.id) }?.path
        } else {
            val allVideos = if (currentFolder != null) lists.displayedVideos else lists.allLibraryVideos
            allVideos.find { state.selectedVideoPaths.contains(it.path) }?.path
        }

        FloatingDirectoryPickerSheet(
            action = state.dirPickerAction,
            itemCount = count,
            itemDescription = itemDesc,
            initialPath = initialPath,
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onConfirmTargetDir = { targetDir ->
                state.showDirectoryPickerSheet = false
                val isMove = state.dirPickerAction == DirectoryPickerAction.MOVE
                state.isMoveCopyInProgress = true
                state.moveCopyProgressFraction = 0f
                state.moveCopyIsMove = isMove
                state.moveCopyTotalCount = state.totalSelectedCount
                state.moveCopyCompletedCount = 0
                state.moveCopyItemName = ""

                state.coroutineScope.launch(Dispatchers.IO) {
                    var opCount = 0
                    if (state.isFolderSelection) {
                        val allFolders = if (currentFolder != null) lists.displayedSubFolders else lists.displayedFolders
                        val foldersToOperate = allFolders.filter { state.selectedFolderIds.contains(it.id) }
                        for (f in foldersToOperate) {
                            state.moveCopyItemName = f.name
                            val res = if (isMove) {
                                VideoFileManager.moveFolder(context, f, targetDir) { fraction, _, _, itemName ->
                                    state.moveCopyProgressFraction = fraction
                                    state.moveCopyItemName = itemName
                                }
                            } else {
                                VideoFileManager.copyFolder(context, f, targetDir) { fraction, _, _, itemName ->
                                    state.moveCopyProgressFraction = fraction
                                    state.moveCopyItemName = itemName
                                }
                            }
                            if (res) {
                                opCount++
                                state.moveCopyCompletedCount = opCount
                            }
                        }
                    } else {
                        val allVideos = if (currentFolder != null) lists.displayedVideos else lists.allLibraryVideos
                        val videosToOperate = allVideos.filter { state.selectedVideoPaths.contains(it.path) }
                        opCount = if (isMove) {
                            VideoFileManager.moveVideos(context, videosToOperate, targetDir) { fraction, _, _, itemName ->
                                state.moveCopyProgressFraction = fraction
                                state.moveCopyItemName = itemName
                            }
                        } else {
                            VideoFileManager.copyVideos(context, videosToOperate, targetDir) { fraction, _, _, itemName ->
                                state.moveCopyProgressFraction = fraction
                                state.moveCopyItemName = itemName
                            }
                        }
                        state.moveCopyCompletedCount = opCount
                    }
                    withContext(Dispatchers.Main) {
                        state.moveCopyProgressFraction = 1f
                        kotlinx.coroutines.delay(200L)
                        state.isMoveCopyInProgress = false
                        val actionName = if (isMove) "Moved" else "Copied"
                        Toast.makeText(context, "$actionName $opCount item(s) to ${targetDir.name}", Toast.LENGTH_SHORT).show()
                        state.reloadFolders()
                        state.clearSelection()
                    }
                }
            },
            onDismiss = { state.showDirectoryPickerSheet = false }
        )
    }

    if (state.showAddToPlaylistDialog) {
        val videosToAdd = if (state.isFolderSelection) {
            val allFolders = if (currentFolder != null) lists.displayedSubFolders else lists.displayedFolders
            allFolders.filter { state.selectedFolderIds.contains(it.id) }.flatMap { it.getAllVideos() }
        } else {
            val allVideos = if (currentFolder != null) lists.displayedVideos else lists.allLibraryVideos
            allVideos.filter { state.selectedVideoPaths.contains(it.path) }
        }
        AddToPlaylistDialog(
            selectedVideos = videosToAdd,
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onDismiss = { state.showAddToPlaylistDialog = false },
            onPlaylistUpdated = {
                state.showAddToPlaylistDialog = false
                state.clearSelection()
                state.playlistTriggerRefresh++
                Toast.makeText(context, "Added to playlist", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (state.showRenamePlaylistDialog && state.selectedPlaylistForAction != null) {
        val currentTargetPl = state.selectedPlaylistForAction!!
        RenameDialog(
            title = "Rename Playlist",
            initialText = state.renamePlaylistText,
            isDark = isDark,
            alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
            onDismiss = { state.showRenamePlaylistDialog = false },
            onConfirm = { newName ->
                state.showRenamePlaylistDialog = false
                if (newName.isNotBlank()) {
                    PlaylistManager.renamePlaylist(context, currentTargetPl.id, newName)
                    state.playlistTriggerRefresh++
                    Toast.makeText(context, "Renamed to \"$newName\"", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (state.showClearPlaylistConfirmDialog && state.selectedPlaylistForAction != null) {
        val currentTargetPl = state.selectedPlaylistForAction!!
        DeleteConfirmDialog(
            title = "Clear Playlist Videos?",
            message = "Remove all videos from \"${currentTargetPl.name}\"?\n\nOnly the playlist list will be emptied; your actual video files on disk will NOT be deleted or moved.",
            isDark = isDark,
            alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
            onDismiss = { state.showClearPlaylistConfirmDialog = false },
            onConfirm = {
                state.showClearPlaylistConfirmDialog = false
                PlaylistManager.clearPlaylistVideos(context, currentTargetPl.id)
                state.playlistTriggerRefresh++
                Toast.makeText(context, "Playlist emptied (files kept safely on disk)", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (state.showDeletePlaylistConfirmDialog && state.selectedPlaylistForAction != null) {
        val currentTargetPl = state.selectedPlaylistForAction!!
        DeleteConfirmDialog(
            title = "Delete Playlist?",
            message = "Delete playlist \"${currentTargetPl.name}\"?\n\nOnly this playlist entry will be removed; none of your video files in storage folders will be deleted.",
            isDark = isDark,
            alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
            onDismiss = { state.showDeletePlaylistConfirmDialog = false },
            onConfirm = {
                state.showDeletePlaylistConfirmDialog = false
                PlaylistManager.deletePlaylist(context, currentTargetPl.id)
                state.playlistTriggerRefresh++
                Toast.makeText(context, "Playlist \"${currentTargetPl.name}\" removed", Toast.LENGTH_SHORT).show()
            }
        )
    }
}
