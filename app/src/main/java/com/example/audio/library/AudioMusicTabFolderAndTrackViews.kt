package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioPlaybackManager
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.LayoutMode
import com.example.ui.components.StyledIcon
import com.example.ui.components.ViewMode
import com.example.ui.components.VisibleFields
import com.example.ui.components.segmentPositionFor
import com.example.ui.components.smoothRevealLastPlayed
import com.example.ui.theme.AccentSkyBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Folder-root list/grid and track-list/grid views extracted from [AudioMusicTabContent].
 * Feature: Audio tab library UI (`AudioMusicTabContent`).
 * Entry point: `audio/library/AudioMusicTab.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
@Composable
internal fun AudioMusicTabFolderRootView(
    isDark: Boolean,
    showAudioInlinePermissions: Boolean,
    folderLayoutMode: LayoutMode,
    folderVisibleFields: VisibleFields,
    sortedFolders: List<AudioFolderItem>,
    isScanning: Boolean,
    searchQuery: String,
    isSelectionMode: Boolean,
    selectedFolderPaths: SnapshotStateList<String>,
    renamingFolderPath: String?,
    onSelectFolder: (AudioFolderItem?) -> Unit,
    onConfirmFolderRename: (AudioFolderItem, String) -> Unit,
    onCancelRename: () -> Unit,
    onRescanAudio: () -> Unit,
) {
    if (folderLayoutMode == LayoutMode.GRID && !showAudioInlinePermissions) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 120.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "online_folder") {
                OnlineFolderCard(
                    isDark = isDark,
                    onClick = { onSelectFolder(ONLINE_FOLDER_ITEM) }
                )
            }
            if (sortedFolders.isEmpty() && !isScanning) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "empty_folders") {
                    EmptyAudioFoldersInlineView(
                        isDark = isDark,
                        message = if (searchQuery.isNotBlank()) "No audio folders matching '$searchQuery'" else "No audio folders found"
                    )
                }
            } else {
                items(sortedFolders, key = { it.path }) { folder ->
                    val isSelected = selectedFolderPaths.contains(folder.path)
                    val isRenaming = renamingFolderPath == folder.path
                    AudioFolderGridCard(
                        folder = folder,
                        isDark = isDark,
                        visibleFields = folderVisibleFields,
                        isSelected = isSelected,
                        isRenaming = isRenaming,
                        onConfirmRename = { newName -> onConfirmFolderRename(folder, newName) },
                        onCancelRename = onCancelRename,
                        onClick = {
                            if (isSelectionMode) {
                                if (isSelected) selectedFolderPaths.remove(folder.path) else selectedFolderPaths.add(folder.path)
                            } else {
                                onSelectFolder(folder)
                            }
                        },
                        onLongClick = {
                            if (isSelected) selectedFolderPaths.remove(folder.path) else selectedFolderPaths.add(folder.path)
                        }
                    )
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing())
        ) {
            item(contentType = "online_folder") {
                OnlineFolderCard(
                    isDark = isDark,
                    onClick = { onSelectFolder(ONLINE_FOLDER_ITEM) }
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            if (showAudioInlinePermissions) {
                item(contentType = "inline_audio_permissions") {
                    com.example.ui.components.InlineSteppedPermissionsCard(
                        isDark = isDark,
                        skipLabelWhenRequired = "Skip to Otube",
                        onSkipRequired = { onSelectFolder(ONLINE_FOLDER_ITEM) },
                        onCompleted = onRescanAudio
                    )
                }
            } else if (sortedFolders.isEmpty() && !isScanning) {
                item(contentType = "empty_folders") {
                    EmptyAudioFoldersInlineView(
                        isDark = isDark,
                        message = if (searchQuery.isNotBlank()) "No audio folders matching '$searchQuery'" else "No audio folders found"
                    )
                }
            } else {
                itemsIndexed(sortedFolders, key = { _, it -> it.path }) { idx, folder ->
                    val isSelected = selectedFolderPaths.contains(folder.path)
                    val isRenaming = renamingFolderPath == folder.path
                    AudioFolderListCard(
                        folder = folder,
                        isDark = isDark,
                        visibleFields = folderVisibleFields,
                        isSelected = isSelected,
                        isRenaming = isRenaming,
                        onConfirmRename = { newName -> onConfirmFolderRename(folder, newName) },
                        onCancelRename = onCancelRename,
                        segmentPosition = segmentPositionFor(idx, sortedFolders.size),
                        onClick = {
                            if (isSelectionMode) {
                                if (isSelected) selectedFolderPaths.remove(folder.path) else selectedFolderPaths.add(folder.path)
                            } else {
                                onSelectFolder(folder)
                            }
                        },
                        onLongClick = {
                            if (isSelected) selectedFolderPaths.remove(folder.path) else selectedFolderPaths.add(folder.path)
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun AudioMusicTabTrackListView(
    isDark: Boolean,
    primaryText: Color,
    viewMode: ViewMode,
    selectedFolder: AudioFolderItem?,
    autoScrollToLastPlayed: Boolean,
    contentLayoutMode: LayoutMode,
    contentVisibleFields: VisibleFields,
    activeTrackList: List<AudioTrackItem>,
    currentPlayingTrack: AudioTrackItem?,
    isPlaying: Boolean,
    isScanning: Boolean,
    searchQuery: String,
    showAudioInlinePermissions: Boolean,
    isSelectionMode: Boolean,
    selectedTrackPaths: SnapshotStateList<String>,
    renamingTrackPath: String?,
    onSelectFolder: (AudioFolderItem?) -> Unit,
    onConfirmTrackRename: (AudioTrackItem, String) -> Unit,
    onCancelRename: () -> Unit,
    onRescanAudio: () -> Unit,
) {
    val context = LocalContext.current
    val audioScrollScopeKey = if (viewMode == ViewMode.FOLDER && selectedFolder != null) {
        "audio_folder_${selectedFolder.path}"
    } else {
        "audio_library"
    }
    val folderTracksListState = rememberLazyListState()
    val folderTracksGridState = rememberLazyGridState()
    val lastPlayedGlideScope = androidx.compose.runtime.rememberCoroutineScope()
    val lastPlayedGapPx = com.example.ui.components.rememberLastPlayedGapPx()
    LaunchedEffect(
        autoScrollToLastPlayed,
        audioScrollScopeKey,
        contentLayoutMode,
        activeTrackList.size
    ) {
        if (!autoScrollToLastPlayed || activeTrackList.isEmpty()) return@LaunchedEffect
        if (com.example.util.SessionAutoScrollTracker.hasScrolled(audioScrollScopeKey)) return@LaunchedEffect
        kotlinx.coroutines.delay(260)
        val last = withContext(Dispatchers.Default) {
            com.example.util.AudioPlaybackHistoryManager.getLastTrack(context, selectedFolder?.path)
        } ?: return@LaunchedEffect
        val trackIdx = activeTrackList.indexOfFirst { track ->
            (last.path.isNotBlank() && track.path == last.path) ||
                (last.uriString.isNotBlank() && track.uri.toString() == last.uriString) ||
                (last.id > 0L && track.id == last.id)
        }
        if (trackIdx < 0) return@LaunchedEffect
        com.example.util.SessionAutoScrollTracker.markScrolled(audioScrollScopeKey)
        val itemIndex = trackIdx + 1 // +1 for the AUDIOS section header
        if (itemIndex > 1) {
            androidx.compose.runtime.withFrameNanos { }
            if (contentLayoutMode == LayoutMode.GRID) {
                lastPlayedGlideScope.launch { folderTracksGridState.smoothRevealLastPlayed(itemIndex, lastPlayedGapPx) }
            } else {
                lastPlayedGlideScope.launch { folderTracksListState.smoothRevealLastPlayed(itemIndex, lastPlayedGapPx) }
            }
        }
    }
    if (showAudioInlinePermissions && selectedFolder == null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(contentType = "online_folder") {
                OnlineFolderCard(
                    isDark = isDark,
                    onClick = { onSelectFolder(ONLINE_FOLDER_ITEM) }
                )
            }
            item(contentType = "inline_audio_permissions") {
                com.example.ui.components.InlineSteppedPermissionsCard(
                    isDark = isDark,
                    skipLabelWhenRequired = "Skip to Otube",
                    onSkipRequired = { onSelectFolder(ONLINE_FOLDER_ITEM) },
                    onCompleted = onRescanAudio
                )
            }
        }
    } else if (activeTrackList.isEmpty() && !isScanning) {
        EmptyAudioView(
            isDark = isDark,
            message = if (searchQuery.isNotBlank()) "No audio tracks matching '$searchQuery'" else "No audio tracks found"
        )
    } else {
        if (contentLayoutMode == LayoutMode.GRID) {
            LazyVerticalGrid(
                state = folderTracksGridState,
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = if (activeTrackList.isNotEmpty()) 10.dp else LIST_TOP_GAP, bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeTrackList.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, contentType = "section_header") {
                        if (!com.example.ui.components.LocalMaterial3Expressive.current) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Audiotrack,
                                    contentDescription = null,
                                    tint = AccentSkyBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "AUDIOS (${activeTrackList.size})",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryText,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        } else {
                            ExpressiveSectionHeader(
                                title = "AUDIOS (${activeTrackList.size})",
                                isDark = isDark,
                                titleColor = primaryText,
                                bottomPadding = 0.dp
                            )
                        }
                    }
                }
                items(activeTrackList, key = { it.id }) { track ->
                    val isCurrent = currentPlayingTrack?.uri?.toString() == track.uri.toString()
                    val isSelected = selectedTrackPaths.contains(track.path)
                    val isRenaming = renamingTrackPath == track.path
                    AudioTrackGridCard(
                        track = track,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && isPlaying,
                        isDark = isDark,
                        visibleFields = contentVisibleFields,
                        isSelected = isSelected,
                        isRenaming = isRenaming,
                        onConfirmRename = { newTitle -> onConfirmTrackRename(track, newTitle) },
                        onCancelRename = onCancelRename,
                        onClick = {
                            if (isSelectionMode) {
                                if (isSelected) selectedTrackPaths.remove(track.path) else selectedTrackPaths.add(track.path)
                            } else {
                                com.example.util.MediaSeenManager.markSeen(context, track.path, track.id)
                                AudioPlaybackManager.playTrack(
                                    context = context,
                                    track = track,
                                    newQueue = activeTrackList
                                )
                                AudioPlaybackManager.openFullScreen()
                            }
                        },
                        onLongClick = {
                            if (isSelected) selectedTrackPaths.remove(track.path) else selectedTrackPaths.add(track.path)
                        }
                    )
                }
            }
        } else {
            LazyColumn(
                state = folderTracksListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = if (activeTrackList.isNotEmpty()) 10.dp else LIST_TOP_GAP, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing())
            ) {
                if (activeTrackList.isNotEmpty()) {
                    item(contentType = "section_header") {
                        if (!com.example.ui.components.LocalMaterial3Expressive.current) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Audiotrack,
                                    contentDescription = null,
                                    tint = AccentSkyBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "AUDIOS (${activeTrackList.size})",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryText,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        } else {
                            ExpressiveSectionHeader(
                                title = "AUDIOS (${activeTrackList.size})",
                                isDark = isDark,
                                titleColor = primaryText,
                                bottomPadding = 8.dp
                            )
                        }
                    }
                }
                itemsIndexed(activeTrackList, key = { _, it -> it.id }) { idx, track ->
                    val isCurrent = currentPlayingTrack?.uri?.toString() == track.uri.toString()
                    val isSelected = selectedTrackPaths.contains(track.path)
                    val isRenaming = renamingTrackPath == track.path
                    AudioTrackListCard(
                        track = track,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && isPlaying,
                        isDark = isDark,
                        visibleFields = contentVisibleFields,
                        isSelected = isSelected,
                        isRenaming = isRenaming,
                        onConfirmRename = { newTitle -> onConfirmTrackRename(track, newTitle) },
                        onCancelRename = onCancelRename,
                        segmentPosition = segmentPositionFor(idx, activeTrackList.size),
                        onClick = {
                            if (isSelectionMode) {
                                if (isSelected) selectedTrackPaths.remove(track.path) else selectedTrackPaths.add(track.path)
                            } else {
                                com.example.util.MediaSeenManager.markSeen(context, track.path, track.id)
                                AudioPlaybackManager.playTrack(
                                    context = context,
                                    track = track,
                                    newQueue = activeTrackList
                                )
                                AudioPlaybackManager.openFullScreen()
                            }
                        },
                        onLongClick = {
                            if (isSelected) selectedTrackPaths.remove(track.path) else selectedTrackPaths.add(track.path)
                        }
                    )
                }
            }
        }
    }
}
