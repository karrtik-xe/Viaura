package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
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
import com.example.ui.components.InlineSteppedPermissionsCard
import com.example.ui.components.LayoutMode
import com.example.ui.components.NavigationTab
import com.example.ui.components.OnlineVideoFeedState
import com.example.ui.components.OnlineVideoPanel
import com.example.ui.components.StyledIcon
import com.example.ui.components.VideoItemCard
import com.example.ui.components.VideoItemGridCard
import com.example.ui.components.ViewMode
import com.example.ui.components.expressiveListSpacing
import com.example.ui.components.hasVideoPermission
import com.example.ui.components.segmentPositionFor
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.Neutral
import com.example.util.PlaylistManager
import com.example.util.PrivateMediaType
import com.example.util.PrivateVaultManager

/**
 * Root Home tab view modes (Vitube online panel, slash search, Tree, Library, and Folder list/grid)
 * including inline stepped permission onboarding when storage permission is not yet granted.
 * Feature: Home Root Library. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun HomeRootFolderView(
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists,
    palette: HomeVisualPalette,
    showInlinePermissions: Boolean,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit
) {
    val context = state.context
    val uiState = state.uiState
    val isDark = palette.isDark

    if (state.isOnlineVideoOpen && state.effectiveSelectedTab == NavigationTab.HOME) {
        OnlineVideoPanel(
            isDark = isDark,
            searchQuery = state.searchQuery,
            layoutMode = LayoutMode.YOUTUBE,
            visibleFields = state.onlineVideoVisibleFields,
            sortField = state.onlineVideoSortField,
            sortDirection = state.onlineVideoSortDirection,
            onPlayVideo = { video, list -> onPlayVideo(video, list) },
            onOpenChannel = { ch -> state.viewModel?.openChannel(ch, isAudioMode = false) },
            glassBlurTransparency = uiState.glassBlurTransparency
        )
        return
    }

    if (state.isSlashSearchMode) {
        SlashPlaylistFinderContent(
            searchQuery = state.searchQuery,
            rawSlashTerm = state.rawSlashTerm,
            matchedPlaylists = lists.matchedPlaylists,
            matchedFolders = lists.matchedSlashFolders,
            matchedPrivateFolders = lists.matchedPrivateFolders,
            allVideos = lists.allLibraryVideos,
            isDark = isDark,
            onOpenPlaylist = { playlist ->
                val plVideos = PlaylistManager.getVideosForPlaylist(playlist, lists.allLibraryVideos)
                val plFolder = VideoFolder(
                    id = "playlist_${playlist.id}",
                    name = playlist.name,
                    path = "/Playlists/${playlist.name}",
                    videoCount = plVideos.size,
                    totalSizeBytes = plVideos.sumOf { it.sizeBytes },
                    newVideosCount = 0,
                    isCustom = true,
                    videos = plVideos
                )
                state.pushFolder(plFolder)
                state.searchQuery = ""
                state.isSearchActive = false
            },
            onPlaylistLongClick = { playlist ->
                state.currentBottomTab = NavigationTab.PLAYLISTS
                state.selectedPlaylist = playlist
                state.isInsidePlaylistDetail = true
                state.searchQuery = ""
                state.isSearchActive = false
            },
            onOpenFolder = { folder ->
                state.pushFolder(folder)
                state.searchQuery = ""
                state.isSearchActive = false
            },
            onOpenPrivateFolder = { privFolder ->
                if (privFolder.mediaType == PrivateMediaType.VIDEO) {
                    val privVideos = PrivateVaultManager.getPrivateFolderVideos(context, privFolder)
                    val privVFolder = VideoFolder(
                        id = "private_${privFolder.id}",
                        name = privFolder.name,
                        path = "/Private/${privFolder.name}",
                        videoCount = privVideos.size,
                        totalSizeBytes = privFolder.totalSizeBytes,
                        newVideosCount = 0,
                        isCustom = true,
                        videos = privVideos
                    )
                    state.pushFolder(privVFolder)
                    state.searchQuery = ""
                    state.isSearchActive = false
                } else {
                    Toast.makeText(context, "Audio vault folder: ${privFolder.name} (${privFolder.itemCount} tracks)", Toast.LENGTH_SHORT).show()
                }
            },
            onCreatePlaylist = { plName ->
                val newPl = PlaylistManager.createPlaylist(context, plName)
                val plFolder = VideoFolder(
                    id = "playlist_${newPl.id}",
                    name = newPl.name,
                    path = "/Playlists/${newPl.name}",
                    videoCount = 0,
                    totalSizeBytes = 0L,
                    newVideosCount = 0,
                    isCustom = true,
                    videos = emptyList()
                )
                state.pushFolder(plFolder)
                state.searchQuery = ""
                state.isSearchActive = false
            }
        )
        return
    }

    when (state.viewMode) {
        ViewMode.TREE -> {
            if (lists.displayedTreeFolders.isEmpty()) {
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
                                imageVector = Icons.Outlined.AccountTree,
                                contentDescription = null,
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (state.searchQuery.isNotBlank()) "No matching tree folders found" else "No multi-folder structures found",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.primaryText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tree view displays main folders with subfolders (like Movies).",
                            fontSize = 12.sp,
                            color = palette.secondaryText,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = lists.displayedTreeFolders,
                        key = { "tree_${it.id}" },
                        contentType = { "tree_card" }
                    ) { treeFolder ->
                        DeleteAnimatedBox(
                            key = treeFolder.id,
                            modifier = Modifier.animateItem()
                        ) {
                            TreeFolderCard(
                                folder = treeFolder,
                                isDark = isDark,
                                visibleFields = state.effectiveHomeFolderVisibleFields,
                                onOpenFolder = { state.pushFolder(it) },
                                onOpenSubFolder = { state.pushFolder(it) },
                                onPlayVideo = { video -> onPlayVideo(video, treeFolder.getAllVideos()) }
                            )
                        }
                    }
                }
            }
        }

        ViewMode.LIBRARY -> {
            if (showInlinePermissions && state.searchQuery.isBlank()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(contentType = "online_video_folder") {
                        OnlineFolderCard(
                            isDark = isDark,
                            title = "Vitube",
                            subtitle = "Search & stream any video online",
                            onClick = { OnlineVideoFeedState.isOpen = true }
                        )
                    }
                    item(contentType = "inline_permissions_card") {
                        InlineSteppedPermissionsCard(
                            isDark = isDark,
                            glassBlurTransparency = uiState.glassBlurTransparency,
                            skipLabelWhenRequired = "Skip to Vitube",
                            onSkipRequired = { OnlineVideoFeedState.isOpen = true },
                            onCompleted = {
                                state.hasPermission = hasVideoPermission(context)
                                state.viewModel?.setHasMediaPermission(state.hasPermission)
                                state.viewModel?.triggerLibraryRefresh()
                                state.reloadFolders(true)
                            }
                        )
                    }
                }
            } else if (lists.allLibraryVideos.isEmpty()) {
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
                                imageVector = Icons.Outlined.Movie,
                                contentDescription = null,
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (state.searchQuery.isNotBlank()) "No matching videos found" else "No videos found in library",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.primaryText,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else if (state.homeContentLayoutMode == LayoutMode.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 84.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = lists.allLibraryVideos,
                        key = { "lib_grid_${it.id}_${it.path}" },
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
                                isRenaming = state.renamingVideoPath == video.path,
                                onConfirmRename = { newName -> state.handleVideoRename(video, newName) },
                                onCancelRename = { state.renamingVideoPath = null },
                                onClick = {
                                    if (state.isSelectionMode) state.toggleVideoSelection(video)
                                    else onPlayVideo(video, lists.allLibraryVideos)
                                },
                                onLongClick = { state.toggleVideoSelection(video) }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = state.libraryListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(expressiveListSpacing())
                ) {
                    itemsIndexed(
                        items = lists.allLibraryVideos,
                        key = { _, it -> "lib_list_${it.id}_${it.path}" },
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
                                    else onPlayVideo(video, lists.allLibraryVideos)
                                },
                                onLongClick = { state.toggleVideoSelection(video) },
                                thumbnailStrategy = uiState.thumbnailStrategy,
                                thumbnailQuality = uiState.thumbnailQuality,
                                thumbnailFallbackSecond = uiState.thumbnailFallbackSecond,
                                showNetworkThumbnails = uiState.showNetworkThumbnails,
                                onThumbnailClick = if (uiState.tapThumbnailToSelect) { { state.toggleVideoSelection(video) } } else null,
                                segmentPosition = segmentPositionFor(idx, lists.allLibraryVideos.size)
                            )
                        }
                    }
                }
            }
        }

        ViewMode.FOLDER -> {
            if (showInlinePermissions || lists.displayedFolders.isEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.searchQuery.isBlank()) {
                        item(contentType = "online_video_folder") {
                            OnlineFolderCard(
                                isDark = isDark,
                                title = "Vitube",
                                subtitle = "Search & stream any video online",
                                onClick = { OnlineVideoFeedState.isOpen = true }
                            )
                        }
                    }
                    if (showInlinePermissions) {
                        item(contentType = "inline_permissions_card") {
                            InlineSteppedPermissionsCard(
                                isDark = isDark,
                                glassBlurTransparency = uiState.glassBlurTransparency,
                                skipLabelWhenRequired = "Skip to Vitube",
                                onSkipRequired = { OnlineVideoFeedState.isOpen = true },
                                onCompleted = {
                                    state.hasPermission = hasVideoPermission(context)
                                    state.viewModel?.setHasMediaPermission(state.hasPermission)
                                    state.viewModel?.triggerLibraryRefresh()
                                    state.reloadFolders(true)
                                }
                            )
                        }
                    } else {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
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
                                        text = if (state.searchQuery.isNotBlank()) "No matching folders found" else "No video folders found",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.primaryText,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (state.searchQuery.isNotBlank()) "Try searching for a different folder name" else "Swipe down to refresh your video library",
                                        fontSize = 12.sp,
                                        color = palette.secondaryText,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (state.homeFolderLayoutMode == LayoutMode.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 84.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.searchQuery.isBlank()) {
                        item(span = { GridItemSpan(2) }, contentType = "online_video_folder") {
                            OnlineFolderCard(
                                isDark = isDark,
                                title = "Vitube",
                                subtitle = "Search & stream any video online",
                                onClick = { OnlineVideoFeedState.isOpen = true }
                            )
                        }
                    }
                    items(
                        items = lists.displayedFolders,
                        key = { "f_grid_${it.id}" },
                        contentType = { "folder_grid_card" }
                    ) { folder ->
                        DeleteAnimatedBox(
                            key = folder.id,
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                fadeOutSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                placementSpec = spring(
                                    stiffness = Spring.StiffnessMediumLow,
                                    dampingRatio = Spring.DampingRatioNoBouncy
                                )
                            )
                        ) {
                            VideoFolderGridCard(
                                folder = folder,
                                isDark = isDark,
                                visibleFields = state.effectiveHomeFolderVisibleFields,
                                isSelected = state.selectedFolderIds.contains(folder.id),
                                isRenaming = state.renamingFolderId == folder.id,
                                onConfirmRename = { newName -> state.handleFolderRename(folder, newName) },
                                onCancelRename = { state.renamingFolderId = null },
                                onClick = {
                                    if (state.isSelectionMode) state.toggleFolderSelection(folder)
                                    else state.pushFolder(folder)
                                },
                                onLongClick = { state.toggleFolderSelection(folder) }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(expressiveListSpacing())
                ) {
                    if (state.searchQuery.isBlank()) {
                        item(contentType = "online_video_folder") {
                            OnlineFolderCard(
                                isDark = isDark,
                                title = "Vitube",
                                subtitle = "Search & stream any video online",
                                onClick = { OnlineVideoFeedState.isOpen = true }
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                    itemsIndexed(
                        items = lists.displayedFolders,
                        key = { _, it -> "f_list_${it.id}" },
                        contentType = { _, _ -> "folder_card" }
                    ) { idx, folder ->
                        DeleteAnimatedBox(
                            key = folder.id,
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                fadeOutSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                placementSpec = spring(
                                    stiffness = Spring.StiffnessMediumLow,
                                    dampingRatio = Spring.DampingRatioNoBouncy
                                )
                            )
                        ) {
                            VideoFolderCard(
                                folder = folder,
                                isDark = isDark,
                                visibleFields = state.effectiveHomeFolderVisibleFields,
                                isSelected = state.selectedFolderIds.contains(folder.id),
                                isRenaming = state.renamingFolderId == folder.id,
                                onConfirmRename = { newName -> state.handleFolderRename(folder, newName) },
                                onCancelRename = { state.renamingFolderId = null },
                                segmentPosition = segmentPositionFor(idx, lists.displayedFolders.size),
                                onClick = {
                                    if (state.isSelectionMode) state.toggleFolderSelection(folder)
                                    else state.pushFolder(folder)
                                },
                                onLongClick = { state.toggleFolderSelection(folder) }
                            )
                        }
                    }
                }
            }
        }
    }
}
