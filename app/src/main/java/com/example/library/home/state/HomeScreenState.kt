package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.components.DirectoryPickerAction
import com.example.ui.components.LayoutMode
import com.example.ui.components.NavigationTab
import com.example.ui.components.OnlineVideoFeedState
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.ViewMode
import com.example.ui.components.VisibleFields
import com.example.ui.components.hasVideoPermission
import com.example.ui.components.orderedActiveBottomTabs
import com.example.ui.state.AppLanguage
import com.example.ui.state.AppViewModel
import com.example.ui.state.SettingsPreferencesManager
import com.example.ui.state.ThemeMode
import com.example.ui.state.UiState
import com.example.ui.theme.DarkBackgroundStart
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.Neutral
import com.example.util.CustomPlaylist
import com.example.util.PlaylistManager
import com.example.util.VideoFileManager
import com.example.util.VideoLibraryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * State holder for the Home library screen, preserving all remember/rememberSaveable keys,
 * per-tab sort/view preferences, selection state, and folder navigation helpers.
 * Feature: Home Library. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
internal class HomeScreenState(
    val context: Context,
    val coroutineScope: CoroutineScope,
    val viewModel: AppViewModel?,
    initialUiState: UiState,
    val showSettingsSheetState: MutableState<Boolean>,
    showPermissionDialogState: MutableState<Boolean>,
    showCreateFolderDialogState: MutableState<Boolean>,
    showLastWatchedDialogState: MutableState<Boolean>,
    showSortAndViewDialogState: MutableState<Boolean>,
    showDownloadsState: MutableState<Boolean>,
    downloadsOpenFolderState: MutableState<String?>,
    downloadsSortFieldState: MutableState<SortField>,
    downloadsSortDirectionState: MutableState<SortDirection>,
    downloadsLayoutModeState: MutableState<LayoutMode>,
    downloadsVisibleFieldsState: MutableState<VisibleFields>,
    isDownloadsSelectionModeState: MutableState<Boolean>,
    downloadsSelectionCountState: MutableState<Int>,
    onDownloadsClearSelectionCallbackState: MutableState<(() -> Unit)?>,
    onDownloadsSelectAllCallbackState: MutableState<(() -> Unit)?>,
    onDownloadsShareCallbackState: MutableState<(() -> Unit)?>,
    onDownloadsInfoCallbackState: MutableState<(() -> Unit)?>,
    isSearchActiveState: MutableState<Boolean>,
    searchQueryState: MutableState<String>,
    val searchFocusRequester: FocusRequester,
    skipFocusOnceState: MutableState<Boolean>,
    currentBottomTabState: MutableState<NavigationTab>,
    homeFolderSortFieldState: MutableState<SortField>,
    homeFolderSortDirectionState: MutableState<SortDirection>,
    homeFolderLayoutModeState: MutableState<LayoutMode>,
    homeFolderVisibleFieldsState: MutableState<VisibleFields>,
    homeContentSortFieldState: MutableState<SortField>,
    homeContentSortDirectionState: MutableState<SortDirection>,
    homeContentLayoutModeState: MutableState<LayoutMode>,
    homeContentVisibleFieldsState: MutableState<VisibleFields>,
    homeViewModeState: MutableState<ViewMode>,
    onlineAudioSortFieldState: MutableState<SortField>,
    onlineAudioSortDirectionState: MutableState<SortDirection>,
    onlineAudioLayoutModeState: MutableState<LayoutMode>,
    onlineAudioVisibleFieldsState: MutableState<VisibleFields>,
    onlineVideoSortFieldState: MutableState<SortField>,
    onlineVideoSortDirectionState: MutableState<SortDirection>,
    onlineVideoLayoutModeState: MutableState<LayoutMode>,
    onlineVideoVisibleFieldsState: MutableState<VisibleFields>,
    onlinePlVideoSortFieldState: MutableState<SortField>,
    onlinePlVideoSortDirectionState: MutableState<SortDirection>,
    onlinePlVideoLayoutModeState: MutableState<LayoutMode>,
    onlinePlVideoVisibleFieldsState: MutableState<VisibleFields>,
    onlinePlAudioSortFieldState: MutableState<SortField>,
    onlinePlAudioSortDirectionState: MutableState<SortDirection>,
    onlinePlAudioLayoutModeState: MutableState<LayoutMode>,
    onlinePlAudioVisibleFieldsState: MutableState<VisibleFields>,
    musicFolderSortFieldState: MutableState<SortField>,
    musicFolderSortDirectionState: MutableState<SortDirection>,
    musicFolderLayoutModeState: MutableState<LayoutMode>,
    musicFolderVisibleFieldsState: MutableState<VisibleFields>,
    musicContentSortFieldState: MutableState<SortField>,
    musicContentSortDirectionState: MutableState<SortDirection>,
    musicContentLayoutModeState: MutableState<LayoutMode>,
    musicContentVisibleFieldsState: MutableState<VisibleFields>,
    musicViewModeState: MutableState<ViewMode>,
    recentsFolderSortFieldState: MutableState<SortField>,
    recentsFolderSortDirectionState: MutableState<SortDirection>,
    recentsFolderLayoutModeState: MutableState<LayoutMode>,
    recentsFolderVisibleFieldsState: MutableState<VisibleFields>,
    recentsContentSortFieldState: MutableState<SortField>,
    recentsContentSortDirectionState: MutableState<SortDirection>,
    recentsContentLayoutModeState: MutableState<LayoutMode>,
    recentsContentVisibleFieldsState: MutableState<VisibleFields>,
    playlistsFolderSortFieldState: MutableState<SortField>,
    playlistsFolderSortDirectionState: MutableState<SortDirection>,
    playlistsFolderLayoutModeState: MutableState<LayoutMode>,
    playlistsFolderVisibleFieldsState: MutableState<VisibleFields>,
    playlistsContentSortFieldState: MutableState<SortField>,
    playlistsContentSortDirectionState: MutableState<SortDirection>,
    playlistsContentLayoutModeState: MutableState<LayoutMode>,
    playlistsContentVisibleFieldsState: MutableState<VisibleFields>,
    playlistsViewModeState: MutableState<ViewMode>,
    val libraryListState: LazyListState,
    val folderContentListState: LazyListState,
    val folderContentGridState: LazyGridState,
    isInsideMusicFolderState: MutableState<Boolean>,
    selectedMusicFolderState: MutableState<AudioFolderItem?>,
    previousMusicFolderState: MutableState<AudioFolderItem?>,
    selectedRecentsFolderState: MutableState<RecentsFolder?>,
    selectedPlaylistState: MutableState<CustomPlaylist?>,
    playlistCreateRequestState: MutableState<Int>,
    isInsideRecentsFolderState: MutableState<Boolean>,
    isInsidePlaylistDetailState: MutableState<Boolean>,
    tabEffectFirstRunState: MutableState<Boolean>,
    val customFolders: SnapshotStateList<String>,
    val videoFolders: SnapshotStateList<VideoFolder>,
    isManualRefreshingState: MutableState<Boolean>,
    hasPermissionState: MutableState<Boolean>,
    val folderStack: SnapshotStateList<VideoFolder>,
    val selectedFolderIds: SnapshotStateList<String>,
    val selectedVideoPaths: SnapshotStateList<String>,
    isPlaylistTabSelectionModeState: MutableState<Boolean>,
    playlistSelectionCountState: MutableState<Int>,
    playlistSelectionIsFolderState: MutableState<Boolean>,
    onPlaylistClearSelectionCallbackState: MutableState<(() -> Unit)?>,
    onPlaylistSelectAllCallbackState: MutableState<(() -> Unit)?>,
    onPlaylistShareCallbackState: MutableState<(() -> Unit)?>,
    isAudioTabSelectionModeState: MutableState<Boolean>,
    audioSelectionCountState: MutableState<Int>,
    audioSelectionIsFolderState: MutableState<Boolean>,
    onAudioClearSelectionCallbackState: MutableState<(() -> Unit)?>,
    onAudioSelectAllCallbackState: MutableState<(() -> Unit)?>,
    onAudioShareCallbackState: MutableState<(() -> Unit)?>,
    onAudioInfoCallbackState: MutableState<(() -> Unit)?>,
    selectedVideoForInfoState: MutableState<VideoItem?>,
    selectedAudioForInfoState: MutableState<AudioTrackItem?>,
    selectedFolderForInfoState: MutableState<VideoFolder?>,
    selectedAudioFolderForInfoState: MutableState<AudioFolderItem?>,
    showFolderInfoSheetState: MutableState<Boolean>,
    showAudioFolderInfoSheetState: MutableState<Boolean>,
    isMoveCopyInProgressState: MutableState<Boolean>,
    moveCopyProgressFractionState: MutableState<Float>,
    moveCopyIsMoveState: MutableState<Boolean>,
    moveCopyIsDeleteState: MutableState<Boolean>,
    moveCopyItemNameState: MutableState<String>,
    moveCopyCompletedCountState: MutableState<Int>,
    moveCopyTotalCountState: MutableState<Int>,
    renamingFolderIdState: MutableState<String?>,
    renamingVideoPathState: MutableState<String?>,
    showRenameFolderDialogState: MutableState<Boolean>,
    renameFolderNameTextState: MutableState<String>,
    folderToRenameState: MutableState<VideoFolder?>,
    showRenameVideoDialogState: MutableState<Boolean>,
    renameVideoNameTextState: MutableState<String>,
    videoToRenameState: MutableState<VideoItem?>,
    bulkRenameVideosState: MutableState<List<VideoItem>>,
    showDeleteConfirmDialogState: MutableState<Boolean>,
    showDirectoryPickerSheetState: MutableState<Boolean>,
    dirPickerActionState: MutableState<DirectoryPickerAction>,
    showAddToPlaylistDialogState: MutableState<Boolean>,
    playlistTriggerRefreshState: MutableState<Int>,
    selectedPlaylistForActionState: MutableState<CustomPlaylist?>,
    showRenamePlaylistDialogState: MutableState<Boolean>,
    renamePlaylistTextState: MutableState<String>,
    showDeletePlaylistConfirmDialogState: MutableState<Boolean>,
    showClearPlaylistConfirmDialogState: MutableState<Boolean>,
    val reloadGate: BooleanArray,
    val stableTopInsetFloatState: MutableState<Float>
) {
    var uiState by mutableStateOf(initialUiState)
    var showPermissionDialog by showPermissionDialogState
    var showCreateFolderDialog by showCreateFolderDialogState
    var showLastWatchedDialog by showLastWatchedDialogState
    var showSortAndViewDialog by showSortAndViewDialogState
    var showDownloads by showDownloadsState
    var downloadsOpenFolder by downloadsOpenFolderState
    var downloadsSortField by downloadsSortFieldState
    var downloadsSortDirection by downloadsSortDirectionState
    var downloadsLayoutMode by downloadsLayoutModeState
    var downloadsVisibleFields by downloadsVisibleFieldsState
    var isDownloadsSelectionMode by isDownloadsSelectionModeState
    var downloadsSelectionCount by downloadsSelectionCountState
    var onDownloadsClearSelectionCallback by onDownloadsClearSelectionCallbackState
    var onDownloadsSelectAllCallback by onDownloadsSelectAllCallbackState
    var onDownloadsShareCallback by onDownloadsShareCallbackState
    var onDownloadsInfoCallback by onDownloadsInfoCallbackState
    var isSearchActive by isSearchActiveState
    var searchQuery by searchQueryState
    var skipFocusOnce by skipFocusOnceState
    var currentBottomTab by currentBottomTabState

    var homeFolderSortField by homeFolderSortFieldState
    var homeFolderSortDirection by homeFolderSortDirectionState
    var homeFolderLayoutMode by homeFolderLayoutModeState
    var homeFolderVisibleFields by homeFolderVisibleFieldsState
    var homeContentSortField by homeContentSortFieldState
    var homeContentSortDirection by homeContentSortDirectionState
    var homeContentLayoutMode by homeContentLayoutModeState
    var homeContentVisibleFields by homeContentVisibleFieldsState
    var homeViewMode by homeViewModeState

    var onlineAudioSortField by onlineAudioSortFieldState
    var onlineAudioSortDirection by onlineAudioSortDirectionState
    var onlineAudioLayoutMode by onlineAudioLayoutModeState
    var onlineAudioVisibleFields by onlineAudioVisibleFieldsState
    var onlineVideoSortField by onlineVideoSortFieldState
    var onlineVideoSortDirection by onlineVideoSortDirectionState
    var onlineVideoLayoutMode by onlineVideoLayoutModeState
    var onlineVideoVisibleFields by onlineVideoVisibleFieldsState
    var onlinePlVideoSortField by onlinePlVideoSortFieldState
    var onlinePlVideoSortDirection by onlinePlVideoSortDirectionState
    var onlinePlVideoLayoutMode by onlinePlVideoLayoutModeState
    var onlinePlVideoVisibleFields by onlinePlVideoVisibleFieldsState
    var onlinePlAudioSortField by onlinePlAudioSortFieldState
    var onlinePlAudioSortDirection by onlinePlAudioSortDirectionState
    var onlinePlAudioLayoutMode by onlinePlAudioLayoutModeState
    var onlinePlAudioVisibleFields by onlinePlAudioVisibleFieldsState

    var musicFolderSortField by musicFolderSortFieldState
    var musicFolderSortDirection by musicFolderSortDirectionState
    var musicFolderLayoutMode by musicFolderLayoutModeState
    var musicFolderVisibleFields by musicFolderVisibleFieldsState
    var musicContentSortField by musicContentSortFieldState
    var musicContentSortDirection by musicContentSortDirectionState
    var musicContentLayoutMode by musicContentLayoutModeState
    var musicContentVisibleFields by musicContentVisibleFieldsState
    var musicViewMode by musicViewModeState

    var recentsFolderSortField by recentsFolderSortFieldState
    var recentsFolderSortDirection by recentsFolderSortDirectionState
    var recentsFolderLayoutMode by recentsFolderLayoutModeState
    var recentsFolderVisibleFields by recentsFolderVisibleFieldsState
    var recentsContentSortField by recentsContentSortFieldState
    var recentsContentSortDirection by recentsContentSortDirectionState
    var recentsContentLayoutMode by recentsContentLayoutModeState
    var recentsContentVisibleFields by recentsContentVisibleFieldsState

    var playlistsFolderSortField by playlistsFolderSortFieldState
    var playlistsFolderSortDirection by playlistsFolderSortDirectionState
    var playlistsFolderLayoutMode by playlistsFolderLayoutModeState
    var playlistsFolderVisibleFields by playlistsFolderVisibleFieldsState
    var playlistsContentSortField by playlistsContentSortFieldState
    var playlistsContentSortDirection by playlistsContentSortDirectionState
    var playlistsContentLayoutMode by playlistsContentLayoutModeState
    var playlistsContentVisibleFields by playlistsContentVisibleFieldsState
    var playlistsViewMode by playlistsViewModeState

    var isInsideMusicFolder by isInsideMusicFolderState
    var selectedMusicFolder by selectedMusicFolderState
    var previousMusicFolder by previousMusicFolderState
    var selectedRecentsFolder by selectedRecentsFolderState
    var selectedPlaylist by selectedPlaylistState
    var playlistCreateRequest by playlistCreateRequestState
    var isInsideRecentsFolder by isInsideRecentsFolderState
    var isInsidePlaylistDetail by isInsidePlaylistDetailState
    var tabEffectFirstRun by tabEffectFirstRunState
    var isManualRefreshing by isManualRefreshingState
    var hasPermission by hasPermissionState

    var isPlaylistTabSelectionMode by isPlaylistTabSelectionModeState
    var playlistSelectionCount by playlistSelectionCountState
    var playlistSelectionIsFolder by playlistSelectionIsFolderState
    var onPlaylistClearSelectionCallback by onPlaylistClearSelectionCallbackState
    var onPlaylistSelectAllCallback by onPlaylistSelectAllCallbackState
    var onPlaylistShareCallback by onPlaylistShareCallbackState

    var isAudioTabSelectionMode by isAudioTabSelectionModeState
    var audioSelectionCount by audioSelectionCountState
    var audioSelectionIsFolder by audioSelectionIsFolderState
    var onAudioClearSelectionCallback by onAudioClearSelectionCallbackState
    var onAudioSelectAllCallback by onAudioSelectAllCallbackState
    var onAudioShareCallback by onAudioShareCallbackState
    var onAudioInfoCallback by onAudioInfoCallbackState

    var selectedVideoForInfo by selectedVideoForInfoState
    var selectedAudioForInfo by selectedAudioForInfoState
    var selectedFolderForInfo by selectedFolderForInfoState
    var selectedAudioFolderForInfo by selectedAudioFolderForInfoState
    var showFolderInfoSheet by showFolderInfoSheetState
    var showAudioFolderInfoSheet by showAudioFolderInfoSheetState

    var isMoveCopyInProgress by isMoveCopyInProgressState
    var moveCopyProgressFraction by moveCopyProgressFractionState
    var moveCopyIsMove by moveCopyIsMoveState
    var moveCopyIsDelete by moveCopyIsDeleteState
    var moveCopyItemName by moveCopyItemNameState
    var moveCopyCompletedCount by moveCopyCompletedCountState
    var moveCopyTotalCount by moveCopyTotalCountState

    var renamingFolderId by renamingFolderIdState
    var renamingVideoPath by renamingVideoPathState
    var showRenameFolderDialog by showRenameFolderDialogState
    var renameFolderNameText by renameFolderNameTextState
    var folderToRename by folderToRenameState
    var showRenameVideoDialog by showRenameVideoDialogState
    var renameVideoNameText by renameVideoNameTextState
    var videoToRename by videoToRenameState
    var bulkRenameVideos by bulkRenameVideosState
    var showDeleteConfirmDialog by showDeleteConfirmDialogState
    var showDirectoryPickerSheet by showDirectoryPickerSheetState
    var dirPickerAction by dirPickerActionState
    var showAddToPlaylistDialog by showAddToPlaylistDialogState
    var playlistTriggerRefresh by playlistTriggerRefreshState
    var selectedPlaylistForAction by selectedPlaylistForActionState
    var showRenamePlaylistDialog by showRenamePlaylistDialogState
    var renamePlaylistText by renamePlaylistTextState
    var showDeletePlaylistConfirmDialog by showDeletePlaylistConfirmDialogState
    var showClearPlaylistConfirmDialog by showClearPlaylistConfirmDialogState
    var stableTopInsetFloat by stableTopInsetFloatState

    var activeTabs: List<NavigationTab> by mutableStateOf(emptyList())

    val barSelectedTab: NavigationTab
        get() = if (activeTabs.contains(currentBottomTab)) currentBottomTab
        else activeTabs.firstOrNull() ?: NavigationTab.HOME

    val isDownloadsBarTab: Boolean get() = barSelectedTab == NavigationTab.DOWNLOADS

    val effectiveSelectedTab: NavigationTab
        get() = if (isDownloadsBarTab) NavigationTab.NETWORK else barSelectedTab

    val isOnlineVideoOpen: Boolean get() = OnlineVideoFeedState.isOpen
    val viewMode: ViewMode get() = homeViewMode
    val recentsViewMode: ViewMode get() = ViewMode.LIBRARY
    val currentFolder: VideoFolder? get() = folderStack.lastOrNull()
    val lang: AppLanguage get() = uiState.language
    val isSlashSearchMode: Boolean get() = searchQuery.startsWith("/")
    val rawSlashTerm: String get() = if (isSlashSearchMode) searchQuery.removePrefix("/").trim() else ""

    val isCurrentInsideFolder: Boolean
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> currentFolder != null || homeViewMode == ViewMode.LIBRARY
            NavigationTab.MUSIC -> isInsideMusicFolder || musicViewMode == ViewMode.LIBRARY
            NavigationTab.RECENTS -> isInsideRecentsFolder || recentsViewMode == ViewMode.LIBRARY
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY -> false
            NavigationTab.PLAYLISTS -> isInsidePlaylistDetail
        }

    val activeFolderSortField: SortField
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeFolderSortField
            NavigationTab.MUSIC -> musicFolderSortField
            NavigationTab.RECENTS -> recentsFolderSortField
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsFolderSortField
        }

    val activeFolderSortDirection: SortDirection
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeFolderSortDirection
            NavigationTab.MUSIC -> musicFolderSortDirection
            NavigationTab.RECENTS -> recentsFolderSortDirection
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsFolderSortDirection
        }

    val activeFolderLayoutMode: LayoutMode
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeFolderLayoutMode
            NavigationTab.MUSIC -> musicFolderLayoutMode
            NavigationTab.RECENTS -> recentsFolderLayoutMode
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsFolderLayoutMode
        }

    val activeFolderVisibleFields: VisibleFields
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeFolderVisibleFields
            NavigationTab.MUSIC -> musicFolderVisibleFields
            NavigationTab.RECENTS -> recentsFolderVisibleFields
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsFolderVisibleFields
        }

    val activeContentSortField: SortField
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeContentSortField
            NavigationTab.MUSIC -> musicContentSortField
            NavigationTab.RECENTS -> recentsContentSortField
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsContentSortField
        }

    val activeContentSortDirection: SortDirection
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeContentSortDirection
            NavigationTab.MUSIC -> musicContentSortDirection
            NavigationTab.RECENTS -> recentsContentSortDirection
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsContentSortDirection
        }

    val activeContentLayoutMode: LayoutMode
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeContentLayoutMode
            NavigationTab.MUSIC -> musicContentLayoutMode
            NavigationTab.RECENTS -> recentsContentLayoutMode
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsContentLayoutMode
        }

    val activeContentVisibleFields: VisibleFields
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeContentVisibleFields
            NavigationTab.MUSIC -> musicContentVisibleFields
            NavigationTab.RECENTS -> recentsContentVisibleFields
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsContentVisibleFields
        }

    val activeSortField: SortField get() = if (isCurrentInsideFolder) activeContentSortField else activeFolderSortField
    val activeSortDirection: SortDirection get() = if (isCurrentInsideFolder) activeContentSortDirection else activeFolderSortDirection
    val activeLayoutMode: LayoutMode get() = if (isCurrentInsideFolder) activeContentLayoutMode else activeFolderLayoutMode

    val activeViewMode: ViewMode
        get() = when (effectiveSelectedTab) {
            NavigationTab.HOME -> homeViewMode
            NavigationTab.MUSIC -> musicViewMode
            NavigationTab.RECENTS -> recentsViewMode
            NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
            NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY,
            NavigationTab.PLAYLISTS -> playlistsViewMode
        }

    val effectiveHomeFolderVisibleFields: VisibleFields
        get() = homeFolderVisibleFields.copy(
            showThumbnails = uiState.showVideoThumbnails,
            showFullName = uiState.showFullName,
            showNewBadge = uiState.showNewVideoLabel
        )

    val effectiveHomeContentVisibleFields: VisibleFields
        get() = homeContentVisibleFields.copy(
            showThumbnails = uiState.showVideoThumbnails,
            showFullName = uiState.showFullName,
            showNewBadge = uiState.showNewVideoLabel
        )

    val effectiveFolderVisibleFields: VisibleFields
        get() = activeFolderVisibleFields.copy(
            showThumbnails = uiState.showVideoThumbnails,
            showFullName = uiState.showFullName,
            showNewBadge = uiState.showNewVideoLabel
        )

    val effectiveContentVisibleFields: VisibleFields
        get() = activeContentVisibleFields.copy(
            showThumbnails = uiState.showVideoThumbnails,
            showFullName = uiState.showFullName,
            showNewBadge = uiState.showNewVideoLabel
        )

    val effectiveVisibleFields: VisibleFields
        get() = if (isCurrentInsideFolder) effectiveContentVisibleFields else effectiveFolderVisibleFields

    val isHomeSelectionMode: Boolean
        get() = selectedFolderIds.isNotEmpty() || selectedVideoPaths.isNotEmpty() || isMoveCopyInProgress

    val isSelectionMode: Boolean
        get() = isHomeSelectionMode ||
            (effectiveSelectedTab == NavigationTab.PLAYLISTS && isPlaylistTabSelectionMode) ||
            (effectiveSelectedTab == NavigationTab.MUSIC && isAudioTabSelectionMode) ||
            (effectiveSelectedTab == NavigationTab.NETWORK && showDownloads && isDownloadsSelectionMode)

    val isFolderSelection: Boolean get() = selectedFolderIds.isNotEmpty()
    val isVideoSelection: Boolean get() = selectedVideoPaths.isNotEmpty()
    val totalSelectedCount: Int get() = selectedFolderIds.size + selectedVideoPaths.size

    fun syncFolderStackToViewModel() {
        if (viewModel != null) {
            viewModel.folderNavigationStack.clear()
            viewModel.folderNavigationStack.addAll(folderStack)
        }
    }

    fun pushFolder(folder: VideoFolder) {
        var current = folder
        val visited = mutableSetOf<String>()
        folderStack.add(current)
        visited.add(current.path)
        if (uiState.treePathCompression) {
            while (current.videos.isEmpty() && current.subFolders.size == 1) {
                val next = current.subFolders.first()
                if (!visited.add(next.path)) break
                current = next
                folderStack.add(current)
            }
        }
        syncFolderStackToViewModel()
    }

    fun popFolder(): Boolean {
        if (folderStack.isNotEmpty()) {
            folderStack.removeLastOrNull()
            syncFolderStackToViewModel()
            return true
        }
        return false
    }

    fun clearSelection() {
        renamingFolderId = null
        renamingVideoPath = null
        showDeleteConfirmDialog = false
        selectedFolderIds.clear()
        selectedVideoPaths.clear()
        if (effectiveSelectedTab == NavigationTab.PLAYLISTS) {
            onPlaylistClearSelectionCallback?.invoke()
        }
    }

    fun toggleFolderSelection(folder: VideoFolder) {
        renamingFolderId = null
        renamingVideoPath = null
        showDeleteConfirmDialog = false
        selectedVideoPaths.clear()
        if (selectedFolderIds.contains(folder.id)) {
            selectedFolderIds.remove(folder.id)
        } else {
            selectedFolderIds.add(folder.id)
        }
    }

    fun toggleVideoSelection(video: VideoItem) {
        renamingFolderId = null
        renamingVideoPath = null
        showDeleteConfirmDialog = false
        selectedFolderIds.clear()
        if (selectedVideoPaths.contains(video.path)) {
            selectedVideoPaths.remove(video.path)
        } else {
            selectedVideoPaths.add(video.path)
        }
    }

    fun switchBottomTab(newTab: NavigationTab) {
        if (newTab == NavigationTab.DOWNLOADS) showDownloads = true
        else if (newTab == NavigationTab.NETWORK) showDownloads = false
        currentBottomTab = newTab
    }

}
