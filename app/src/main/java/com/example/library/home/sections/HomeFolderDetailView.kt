package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.DeleteAnimatedBox
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.LayoutMode
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.StyledIcon
import com.example.ui.components.VideoItemCard
import com.example.ui.components.VideoItemGridCard
import com.example.ui.components.expressiveListSpacing
import com.example.ui.components.segmentPositionFor
import com.example.ui.theme.AccentMid
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.Neutral

/**
 * Inside-folder view showing subfolders and videos in either grid or list layout.
 * Feature: Home Folder Detail. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun HomeFolderDetailView(
    currentFolder: VideoFolder,
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists,
    palette: HomeVisualPalette,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit
) {
    val uiState = state.uiState
    val isDark = palette.isDark
    val displayedSubFolders = lists.displayedSubFolders
    val displayedVideos = lists.displayedVideos
    val isFolderEmpty = displayedSubFolders.isEmpty() && displayedVideos.isEmpty()

    if (isFolderEmpty) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0),
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(38.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = if (state.searchQuery.isNotBlank()) "No matching items in this folder" else "This folder is empty",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryText,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (state.searchQuery.isNotBlank()) "Try changing your search query" else "No video files or subfolders were found in ${currentFolder.name}",
                    fontSize = 12.sp,
                    color = palette.secondaryText,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else if (state.homeContentLayoutMode == LayoutMode.GRID) {
        val hasLeadingSection = displayedSubFolders.isNotEmpty() || displayedVideos.isNotEmpty()
        LazyVerticalGrid(
            state = state.folderContentGridState,
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = if (hasLeadingSection) 10.dp else LIST_TOP_GAP, bottom = 84.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (displayedSubFolders.isNotEmpty()) {
                item(span = { GridItemSpan(2) }, contentType = "section_header") {
                    if (!LocalMaterial3Expressive.current) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = AccentMid,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "FOLDERS (${displayedSubFolders.size})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.primaryText,
                                letterSpacing = 0.8.sp
                            )
                        }
                    } else {
                        ExpressiveSectionHeader(
                            title = "FOLDERS (${displayedSubFolders.size})",
                            isDark = isDark,
                            titleColor = palette.primaryText,
                            bottomPadding = 0.dp
                        )
                    }
                }
                items(
                    items = displayedSubFolders,
                    key = { "f_grid_sub_${it.id}" },
                    contentType = { "folder_grid_card" }
                ) { subFolder ->
                    DeleteAnimatedBox(
                        key = subFolder.id,
                        modifier = Modifier.animateItem()
                    ) {
                        VideoFolderGridCard(
                            folder = subFolder,
                            isDark = isDark,
                            visibleFields = state.effectiveHomeFolderVisibleFields,
                            isSelected = state.selectedFolderIds.contains(subFolder.id),
                            onClick = {
                                if (state.isSelectionMode) state.toggleFolderSelection(subFolder)
                                else state.pushFolder(subFolder)
                            },
                            onLongClick = { state.toggleFolderSelection(subFolder) }
                        )
                    }
                }
            }

            if (displayedVideos.isNotEmpty()) {
                item(span = { GridItemSpan(2) }, contentType = "section_header") {
                    val vidHeaderTop = if (displayedSubFolders.isEmpty()) 0.dp else 6.dp
                    if (!LocalMaterial3Expressive.current) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = vidHeaderTop)
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Movie,
                                contentDescription = null,
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "VIDEOS (${displayedVideos.size})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.primaryText,
                                letterSpacing = 0.8.sp
                            )
                        }
                    } else {
                        ExpressiveSectionHeader(
                            title = "VIDEOS (${displayedVideos.size})",
                            isDark = isDark,
                            titleColor = palette.primaryText,
                            bottomPadding = 0.dp,
                            modifier = Modifier.padding(top = vidHeaderTop)
                        )
                    }
                }
                items(
                    items = displayedVideos,
                    key = { "f_grid_vid_${it.id}_${it.path}" },
                    contentType = { "video_grid_card" }
                ) { video ->
                    DeleteAnimatedBox(
                        key = video.path,
                        modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                    ) {
                        VideoItemGridCard(
                            video = video,
                            isDark = isDark,
                            visibleFields = state.effectiveHomeContentVisibleFields,
                            isSelected = state.selectedVideoPaths.contains(video.path),
                            isLastPlayed = lists.isLastWatched(video),
                            onClick = {
                                if (state.isSelectionMode) state.toggleVideoSelection(video)
                                else onPlayVideo(video, displayedVideos)
                            },
                            onLongClick = { state.toggleVideoSelection(video) },
                            thumbnailStrategy = uiState.thumbnailStrategy,
                            thumbnailQuality = uiState.thumbnailQuality,
                            showNetworkThumbnails = uiState.showNetworkThumbnails,
                            onThumbnailClick = if (uiState.tapThumbnailToSelect) { { state.toggleVideoSelection(video) } } else null
                        )
                    }
                }
            }
        }
    } else {
        val hasLeadingSection = displayedSubFolders.isNotEmpty() || displayedVideos.isNotEmpty()
        LazyColumn(
            state = state.folderContentListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = if (hasLeadingSection) 10.dp else LIST_TOP_GAP, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(expressiveListSpacing())
        ) {
            if (displayedSubFolders.isNotEmpty()) {
                item(contentType = "section_header") {
                    if (!LocalMaterial3Expressive.current) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = AccentMid,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "FOLDERS (${displayedSubFolders.size})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.primaryText,
                                letterSpacing = 0.8.sp
                            )
                        }
                    } else {
                        ExpressiveSectionHeader(
                            title = "FOLDERS (${displayedSubFolders.size})",
                            isDark = isDark,
                            titleColor = palette.primaryText,
                            bottomPadding = 8.dp
                        )
                    }
                }
                itemsIndexed(
                    items = displayedSubFolders,
                    key = { _, it -> "f_sub_${it.id}" },
                    contentType = { _, _ -> "folder_card" }
                ) { idx, subFolder ->
                    DeleteAnimatedBox(
                        key = subFolder.id,
                        modifier = Modifier.animateItem()
                    ) {
                        VideoFolderCard(
                            folder = subFolder,
                            isDark = isDark,
                            visibleFields = state.effectiveHomeFolderVisibleFields,
                            isSelected = state.selectedFolderIds.contains(subFolder.id),
                            isRenaming = state.renamingFolderId == subFolder.id,
                            onConfirmRename = { newName -> state.handleFolderRename(subFolder, newName) },
                            onCancelRename = { state.renamingFolderId = null },
                            segmentPosition = segmentPositionFor(idx, displayedSubFolders.size),
                            onClick = {
                                if (state.isSelectionMode) state.toggleFolderSelection(subFolder)
                                else state.pushFolder(subFolder)
                            },
                            onLongClick = { state.toggleFolderSelection(subFolder) }
                        )
                    }
                }
            }

            if (displayedVideos.isNotEmpty()) {
                item(contentType = "section_header") {
                    val vidHeaderTop = if (displayedSubFolders.isEmpty()) 0.dp else 10.dp
                    if (!LocalMaterial3Expressive.current) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = vidHeaderTop)
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Movie,
                                contentDescription = null,
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "VIDEOS (${displayedVideos.size})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.primaryText,
                                letterSpacing = 0.8.sp
                            )
                        }
                    } else {
                        ExpressiveSectionHeader(
                            title = "VIDEOS (${displayedVideos.size})",
                            isDark = isDark,
                            titleColor = palette.primaryText,
                            bottomPadding = 8.dp,
                            modifier = Modifier.padding(top = vidHeaderTop)
                        )
                    }
                }
                itemsIndexed(
                    items = displayedVideos,
                    key = { _, it -> "f_vid_${it.id}_${it.path}" },
                    contentType = { _, _ -> "video_card" }
                ) { idx, video ->
                    DeleteAnimatedBox(
                        key = video.path,
                        modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                    ) {
                        VideoItemCard(
                            video = video,
                            isDark = isDark,
                            visibleFields = state.effectiveHomeContentVisibleFields,
                            isHighlighted = false,
                            isSelected = state.selectedVideoPaths.contains(video.path),
                            isLastPlayed = lists.isLastWatched(video),
                            isRenaming = state.renamingVideoPath == video.path,
                            onConfirmRename = { newName -> state.handleVideoRename(video, newName) },
                            onCancelRename = { state.renamingVideoPath = null },
                            onClick = {
                                if (state.isSelectionMode) state.toggleVideoSelection(video)
                                else onPlayVideo(video, displayedVideos)
                            },
                            onLongClick = { state.toggleVideoSelection(video) },
                            thumbnailStrategy = uiState.thumbnailStrategy,
                            thumbnailQuality = uiState.thumbnailQuality,
                            thumbnailFallbackSecond = uiState.thumbnailFallbackSecond,
                            showNetworkThumbnails = uiState.showNetworkThumbnails,
                            onThumbnailClick = if (uiState.tapThumbnailToSelect) { { state.toggleVideoSelection(video) } } else null,
                            segmentPosition = segmentPositionFor(idx, displayedVideos.size)
                        )
                    }
                }
            }
        }
    }
}
