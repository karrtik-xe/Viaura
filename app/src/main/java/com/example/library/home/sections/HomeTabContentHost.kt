package com.example.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.mediaserver.MediaServerBrowserTab
import com.example.mediaserver.MediaServerType
import com.example.ui.components.LiquidPullToRefresh
import com.example.ui.components.NavigationTab
import com.example.ui.components.OnlineAudioFeedState
import com.example.ui.components.OnlineVideoFeedState
import com.example.ui.components.PermissionOnboardingState

/**
 * Switches between top-level Home bottom tabs (Audio, Recents, Network/Downloads,
 * Jellyfin/Plex/Emby, Playlists, and Home Videos with LiquidPullToRefresh).
 * Feature: Home Tab Host. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun HomeTabContentHost(
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists,
    palette: HomeVisualPalette,
    headerHeightDp: Dp,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit
) {
    val context = state.context
    val uiState = state.uiState
    val isDark = palette.isDark
    val effectiveSelectedTab = state.effectiveSelectedTab

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = headerHeightDp)
    ) {
        when (effectiveSelectedTab) {
            NavigationTab.MUSIC -> {
                val isInsideOnlineAudio = state.selectedMusicFolder?.path == ONLINE_FOLDER_SENTINEL_PATH
                AudioMusicTabContent(
                    isDark = isDark,
                    searchQuery = state.searchQuery,
                    autoScrollToLastPlayed = uiState.autoScrollToLastPlayed,
                    sortField = if (isInsideOnlineAudio) state.onlineAudioSortField else state.activeSortField,
                    sortDirection = if (isInsideOnlineAudio) state.onlineAudioSortDirection else state.activeSortDirection,
                    viewMode = state.activeViewMode,
                    layoutMode = if (isInsideOnlineAudio) state.onlineAudioLayoutMode else state.activeLayoutMode,
                    visibleFields = if (isInsideOnlineAudio) state.onlineAudioVisibleFields else state.effectiveVisibleFields,
                    folderSortField = state.musicFolderSortField,
                    folderSortDirection = state.musicFolderSortDirection,
                    folderLayoutMode = state.musicFolderLayoutMode,
                    folderVisibleFields = state.musicFolderVisibleFields.copy(
                        showThumbnails = uiState.showVideoThumbnails,
                        showFullName = uiState.showFullName,
                        showNewBadge = uiState.showNewVideoLabel
                    ),
                    contentSortField = if (isInsideOnlineAudio) state.onlineAudioSortField else state.musicContentSortField,
                    contentSortDirection = if (isInsideOnlineAudio) state.onlineAudioSortDirection else state.musicContentSortDirection,
                    contentLayoutMode = if (isInsideOnlineAudio) state.onlineAudioLayoutMode else state.musicContentLayoutMode,
                    contentVisibleFields = if (isInsideOnlineAudio) state.onlineAudioVisibleFields else state.musicContentVisibleFields.copy(
                        showThumbnails = uiState.showVideoThumbnails,
                        showFullName = uiState.showFullName,
                        showNewBadge = uiState.showNewVideoLabel
                    ),
                    selectedFolder = state.selectedMusicFolder,
                    onSelectFolder = { folder ->
                        state.selectedMusicFolder = folder
                        state.isInsideMusicFolder = folder != null
                    },
                    onFolderStateChange = { isInside -> state.isInsideMusicFolder = isInside },
                    onSelectionModeChange = { inSelection, count, isFolder, onClear, onSelectAll, onShare ->
                        state.isAudioTabSelectionMode = inSelection
                        state.audioSelectionCount = count
                        state.audioSelectionIsFolder = isFolder
                        state.onAudioClearSelectionCallback = onClear
                        state.onAudioSelectAllCallback = onSelectAll
                        state.onAudioShareCallback = onShare
                    },
                    onInfoAction = { action -> state.onAudioInfoCallback = action },
                    onInfo = { folder, track ->
                        state.selectedAudioFolderForInfo = folder
                        state.selectedAudioForInfo = track
                        state.showAudioFolderInfoSheet = folder != null
                    },
                    onOpenChannel = { channel -> state.viewModel?.openChannel(channel, isAudioMode = true) },
                    onOpenSharedPlaylist = { playlist -> state.viewModel?.openSharedPlaylist(playlist) },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }

            NavigationTab.RECENTS -> {
                RecentlyPlayedTabContent(
                    uiState = uiState,
                    isDark = isDark,
                    allLibraryVideos = lists.allLibraryVideos,
                    searchQuery = state.searchQuery,
                    sortField = state.activeSortField,
                    sortDirection = state.activeSortDirection,
                    viewMode = state.activeViewMode,
                    layoutMode = state.activeLayoutMode,
                    visibleFields = state.effectiveVisibleFields,
                    folderSortField = state.recentsFolderSortField,
                    folderSortDirection = state.recentsFolderSortDirection,
                    folderLayoutMode = state.recentsFolderLayoutMode,
                    folderVisibleFields = state.recentsFolderVisibleFields.copy(
                        showThumbnails = uiState.showVideoThumbnails,
                        showFullName = uiState.showFullName,
                        showNewBadge = uiState.showNewVideoLabel
                    ),
                    contentSortField = state.recentsContentSortField,
                    contentSortDirection = state.recentsContentSortDirection,
                    contentLayoutMode = state.recentsContentLayoutMode,
                    contentVisibleFields = state.recentsContentVisibleFields.copy(
                        showThumbnails = uiState.showVideoThumbnails,
                        showFullName = uiState.showFullName,
                        showNewBadge = uiState.showNewVideoLabel
                    ),
                    selectedFolder = state.selectedRecentsFolder,
                    onSelectFolder = { folder ->
                        state.selectedRecentsFolder = folder
                        state.isInsideRecentsFolder = folder != null
                    },
                    onFolderStateChange = { isInside -> state.isInsideRecentsFolder = isInside },
                    onPlayVideo = onPlayVideo,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }

            NavigationTab.NETWORK, NavigationTab.DOWNLOADS -> {
                if (state.showDownloads) {
                    DownloadsTabContent(
                        isDark = isDark,
                        searchQuery = state.searchQuery,
                        sortField = state.downloadsSortField,
                        sortDirection = state.downloadsSortDirection,
                        layoutMode = state.downloadsLayoutMode,
                        visibleFields = state.downloadsVisibleFields,
                        thumbnailStrategy = uiState.thumbnailStrategy,
                        thumbnailQuality = uiState.thumbnailQuality,
                        thumbnailFallbackSecond = uiState.thumbnailFallbackSecond,
                        showNetworkThumbnails = uiState.showNetworkThumbnails,
                        onPlayVideo = onPlayVideo,
                        uiState = uiState,
                        onShowMediaInfo = { state.selectedVideoForInfo = it },
                        openFolder = state.downloadsOpenFolder,
                        onOpenFolderChange = { state.downloadsOpenFolder = it },
                        onSelectionModeChange = { inSelection, count, onClear, onSelectAll, onShare, onInfo ->
                            state.isDownloadsSelectionMode = inSelection
                            state.downloadsSelectionCount = count
                            state.onDownloadsClearSelectionCallback = onClear
                            state.onDownloadsSelectAllCallback = onSelectAll
                            state.onDownloadsShareCallback = onShare
                            state.onDownloadsInfoCallback = onInfo
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                } else {
                    NetworkTabContent(
                        isDark = isDark,
                        onPlayVideo = onPlayVideo,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        glassBlurTransparency = uiState.glassBlurTransparency,
                        searchQuery = if (MediaDetailState.plugin != null || MediaDetailState.provider != null) state.searchQuery else "",
                        onOpenDownloads = {
                            state.searchQuery = ""
                            state.isSearchActive = false
                            state.showDownloads = true
                        }
                    )
                }
            }

            NavigationTab.JELLYFIN -> {
                MediaServerBrowserTab(
                    serverType = MediaServerType.JELLYFIN,
                    isDark = isDark,
                    searchQuery = state.searchQuery,
                    onPlayVideo = onPlayVideo,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }

            NavigationTab.PLEX -> {
                MediaServerBrowserTab(
                    serverType = MediaServerType.PLEX,
                    isDark = isDark,
                    searchQuery = state.searchQuery,
                    onPlayVideo = onPlayVideo,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }

            NavigationTab.EMBY -> {
                MediaServerBrowserTab(
                    serverType = MediaServerType.EMBY,
                    isDark = isDark,
                    searchQuery = state.searchQuery,
                    onPlayVideo = onPlayVideo,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }

            NavigationTab.PLAYLISTS -> {
                val plOnlineInside = state.isInsidePlaylistDetail && state.selectedPlaylist?.isOnlineFolder == true
                val plOnlineAudio = plOnlineInside && state.selectedPlaylist?.isAudio == true
                val plOnlineVideo = plOnlineInside && state.selectedPlaylist?.isAudio != true
                CustomPlaylistsTabContent(
                    uiState = uiState,
                    isDark = isDark,
                    allLibraryVideos = lists.allLibraryVideos,
                    searchQuery = state.searchQuery,
                    sortField = state.activeSortField,
                    sortDirection = state.activeSortDirection,
                    viewMode = state.activeViewMode,
                    layoutMode = state.activeLayoutMode,
                    visibleFields = state.effectiveVisibleFields,
                    folderSortField = state.playlistsFolderSortField,
                    folderSortDirection = state.playlistsFolderSortDirection,
                    folderLayoutMode = state.playlistsFolderLayoutMode,
                    folderVisibleFields = state.playlistsFolderVisibleFields.copy(
                        showThumbnails = uiState.showVideoThumbnails,
                        showFullName = uiState.showFullName,
                        showNewBadge = uiState.showNewVideoLabel
                    ),
                    contentSortField = if (plOnlineVideo) state.onlinePlVideoSortField else if (plOnlineAudio) state.onlinePlAudioSortField else state.playlistsContentSortField,
                    contentSortDirection = if (plOnlineVideo) state.onlinePlVideoSortDirection else if (plOnlineAudio) state.onlinePlAudioSortDirection else state.playlistsContentSortDirection,
                    contentLayoutMode = if (plOnlineVideo) state.onlinePlVideoLayoutMode else if (plOnlineAudio) state.onlinePlAudioLayoutMode else state.playlistsContentLayoutMode,
                    contentVisibleFields = if (plOnlineVideo) state.onlinePlVideoVisibleFields.copy(showThumbnails = uiState.showVideoThumbnails)
                    else if (plOnlineAudio) state.onlinePlAudioVisibleFields.copy(showThumbnails = uiState.showVideoThumbnails)
                    else state.playlistsContentVisibleFields.copy(
                        showThumbnails = uiState.showVideoThumbnails,
                        showFullName = uiState.showFullName,
                        showNewBadge = uiState.showNewVideoLabel
                    ),
                    selectedPlaylist = state.selectedPlaylist,
                    onSelectPlaylist = { pl ->
                        state.selectedPlaylist = pl
                        state.isInsidePlaylistDetail = pl != null
                    },
                    onPlaylistSelected = { isSelected -> state.isInsidePlaylistDetail = isSelected },
                    onSelectionModeChange = { inSelection -> state.isPlaylistTabSelectionMode = inSelection },
                    onSelectionDetailsChange = { count, isFolder, onClear, onSelectAll, onShare ->
                        state.playlistSelectionCount = count
                        state.playlistSelectionIsFolder = isFolder
                        state.onPlaylistClearSelectionCallback = onClear
                        state.onPlaylistSelectAllCallback = onSelectAll
                        state.onPlaylistShareCallback = onShare
                    },
                    onPlayVideo = onPlayVideo,
                    createPlaylistRequest = state.playlistCreateRequest,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }

            NavigationTab.HOME -> {
                val showInlinePermissions = PermissionOnboardingState.shouldShowInline(context)
                if (state.isOnlineVideoOpen) Spacer(modifier = Modifier.height(4.dp))

                val providerPageOpen = effectiveSelectedTab == NavigationTab.NETWORK && !state.showDownloads &&
                    MediaDetailState.provider != null && MediaDetailState.plugin == null
                val titlePageOpen = effectiveSelectedTab == NavigationTab.NETWORK && !state.showDownloads &&
                    MediaDetailState.plugin != null
                val isOnlineAudioOpen = effectiveSelectedTab == NavigationTab.MUSIC &&
                    state.selectedMusicFolder?.path == ONLINE_FOLDER_SENTINEL_PATH

                LiquidPullToRefresh(
                    isRefreshing = if (state.isOnlineVideoOpen) OnlineVideoFeedState.isRefreshing
                    else if (isOnlineAudioOpen) OnlineAudioFeedState.isRefreshing
                    else if (providerPageOpen || titlePageOpen) MediaDetailState.providerRefreshing
                    else state.isManualRefreshing,
                    onRefresh = {
                        if (state.isOnlineVideoOpen) {
                            OnlineVideoFeedState.isRefreshing = true
                            OnlineVideoFeedState.refreshRequest++
                        } else if (isOnlineAudioOpen) {
                            OnlineAudioFeedState.isRefreshing = true
                            OnlineAudioFeedState.refreshRequest++
                        } else if (providerPageOpen || titlePageOpen) {
                            MediaDetailState.providerRefreshing = true
                            MediaDetailState.refreshRequest++
                        } else {
                            state.reloadFolders(true)
                        }
                    },
                    resetKey = listOf(state.isOnlineVideoOpen, isOnlineAudioOpen, providerPageOpen, titlePageOpen, effectiveSelectedTab),
                    isDark = isDark,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                ) {
                    val currentFolder = state.currentFolder
                    if (currentFolder == null || state.isOnlineVideoOpen || state.isSlashSearchMode) {
                        HomeRootFolderView(
                            state = state,
                            lists = lists,
                            palette = palette,
                            showInlinePermissions = showInlinePermissions,
                            onPlayVideo = onPlayVideo
                        )
                    } else {
                        HomeFolderDetailView(
                            currentFolder = currentFolder,
                            state = state,
                            lists = lists,
                            palette = palette,
                            onPlayVideo = onPlayVideo
                        )
                    }
                }
            }
        }
    }
}
