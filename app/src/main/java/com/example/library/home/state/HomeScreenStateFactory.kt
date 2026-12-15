package com.example.ui.screens

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.ui.components.DirectoryPickerAction
import com.example.ui.components.NavigationTab
import com.example.ui.components.SortField
import com.example.ui.components.hasVideoPermission
import com.example.ui.components.orderedActiveBottomTabs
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
import com.example.util.VideoLibraryCache

/**
 * Composable factory [rememberHomeScreenState] and [HomeVisualPalette] helpers for HomeScreen.
 * Feature: Home Library. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun rememberHomeScreenState(
    uiState: UiState,
    viewModel: AppViewModel?
): HomeScreenState {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val showSettingsSheetState = remember { mutableStateOf(false) }
    val showPermissionDialogState = remember { mutableStateOf(false) }
    val showCreateFolderDialogState = remember { mutableStateOf(false) }
    val showLastWatchedDialogState = remember { mutableStateOf(false) }
    val showSortAndViewDialogState = remember { mutableStateOf(false) }
    val showDownloadsState = rememberSaveable { mutableStateOf(viewModel?.isDownloadsPageOpen ?: false) }
    val downloadsOpenFolderState = rememberSaveable { mutableStateOf<String?>(null) }

    val downloadsSortFieldState = remember {
        val loaded = SettingsPreferencesManager.loadSortField(context, "downloads")
        mutableStateOf(if (loaded == SortField.DATE || loaded == SortField.TITLE) loaded else SortField.DATE)
    }
    val downloadsSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "downloads")) }
    val downloadsLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "downloads")) }
    val downloadsVisibleFieldsState = remember {
        val loaded = SettingsPreferencesManager.loadVisibleFields(context, "downloads")
        mutableStateOf(loaded.copy(showPath = false, showFramerate = false, showVideoCount = false, showNewBadge = false, showFullName = false))
    }
    val isDownloadsSelectionModeState = remember { mutableStateOf(false) }
    val downloadsSelectionCountState = remember { mutableStateOf(0) }
    val onDownloadsClearSelectionCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onDownloadsSelectAllCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onDownloadsShareCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onDownloadsInfoCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }

    val isSearchActiveState = remember { mutableStateOf(viewModel?.homeSearchActive ?: false) }
    val searchQueryState = remember { mutableStateOf(viewModel?.homeSearchQuery ?: "") }
    val searchFocusRequester = remember { FocusRequester() }
    val skipFocusOnceState = remember { mutableStateOf(isSearchActiveState.value) }

    val currentBottomTabState = rememberSaveable {
        mutableStateOf(
            viewModel?.lastBottomTabName?.let { n -> NavigationTab.values().firstOrNull { it.name == n } }
                ?: NavigationTab.HOME
        )
    }

    val activeTabs = remember(
        uiState.showHomeTab,
        uiState.showMusicTab,
        uiState.showRecentsTab,
        uiState.showPlaylistsTab,
        uiState.showNetworkTab,
        uiState.showDownloadsTab,
        uiState.showMediaServersTab,
        uiState.showJellyfinTab,
        uiState.showPlexTab,
        uiState.showEmbyTab,
        uiState.bottomTabOrder
    ) {
        orderedActiveBottomTabs(
            showHomeTab = uiState.showHomeTab,
            showMusicTab = uiState.showMusicTab,
            showRecentsTab = uiState.showRecentsTab,
            showPlaylistsTab = uiState.showPlaylistsTab,
            showNetworkTab = uiState.showNetworkTab,
            showDownloadsTab = uiState.showDownloadsTab,
            showMediaServersTab = uiState.showMediaServersTab,
            showJellyfinTab = uiState.showJellyfinTab,
            showPlexTab = uiState.showPlexTab,
            showEmbyTab = uiState.showEmbyTab,
            bottomTabOrder = uiState.bottomTabOrder
        )
    }

    val homeFolderSortFieldState = remember { mutableStateOf(SettingsPreferencesManager.loadSortField(context, "home_folders")) }
    val homeFolderSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "home_folders")) }
    val homeFolderLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "home_folders")) }
    val homeFolderVisibleFieldsState = remember { mutableStateOf(SettingsPreferencesManager.loadVisibleFields(context, "home_folders")) }
    val homeContentSortFieldState = remember { mutableStateOf(SettingsPreferencesManager.loadSortField(context, "home_content")) }
    val homeContentSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "home_content")) }
    val homeContentLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "home_content")) }
    val homeContentVisibleFieldsState = remember { mutableStateOf(SettingsPreferencesManager.loadVisibleFields(context, "home_content")) }
    val homeViewModeState = remember { mutableStateOf(SettingsPreferencesManager.loadViewMode(context, "home")) }

    val initialOnlineAudioSortField = remember {
        val loaded = SettingsPreferencesManager.loadSortField(context, "online_audio")
        if (loaded == SortField.DATE || loaded == SortField.TITLE) loaded else SortField.TITLE
    }
    val onlineAudioSortFieldState = remember { mutableStateOf(initialOnlineAudioSortField) }
    val onlineAudioSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "online_audio")) }
    val onlineAudioLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "online_audio")) }
    val onlineAudioVisibleFieldsState = remember {
        val loaded = SettingsPreferencesManager.loadVisibleFields(context, "online_audio")
        mutableStateOf(SettingsPreferencesManager.sanitizeOnlineAudioFields(loaded))
    }

    val onlineVideoSortFieldState = remember {
        val loaded = SettingsPreferencesManager.loadSortField(context, "online_video")
        mutableStateOf(if (loaded == SortField.DATE || loaded == SortField.TITLE) loaded else SortField.DATE)
    }
    val onlineVideoSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "online_video")) }
    val onlineVideoLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "online_video")) }
    val onlineVideoVisibleFieldsState = remember {
        val loaded = SettingsPreferencesManager.loadVisibleFields(context, "online_video")
        mutableStateOf(SettingsPreferencesManager.sanitizeOnlineVideoFields(loaded))
    }

    val onlinePlVideoSortFieldState = remember {
        val loaded = SettingsPreferencesManager.loadSortField(context, "online_playlist_video")
        mutableStateOf(if (loaded == SortField.DATE || loaded == SortField.TITLE) loaded else SortField.DATE)
    }
    val onlinePlVideoSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "online_playlist_video")) }
    val onlinePlVideoLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "online_playlist_video")) }
    val onlinePlVideoVisibleFieldsState = remember {
        mutableStateOf(SettingsPreferencesManager.sanitizeOnlineVideoFields(SettingsPreferencesManager.loadVisibleFields(context, "online_playlist_video")))
    }
    val onlinePlAudioSortFieldState = remember {
        val loaded = SettingsPreferencesManager.loadSortField(context, "online_playlist_audio")
        mutableStateOf(if (loaded == SortField.DATE || loaded == SortField.TITLE) loaded else SortField.TITLE)
    }
    val onlinePlAudioSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "online_playlist_audio")) }
    val onlinePlAudioLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "online_playlist_audio")) }
    val onlinePlAudioVisibleFieldsState = remember {
        mutableStateOf(SettingsPreferencesManager.sanitizeOnlineAudioFields(SettingsPreferencesManager.loadVisibleFields(context, "online_playlist_audio")))
    }

    val musicFolderSortFieldState = remember { mutableStateOf(SettingsPreferencesManager.loadSortField(context, "music_folders")) }
    val musicFolderSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "music_folders")) }
    val musicFolderLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "music_folders")) }
    val musicFolderVisibleFieldsState = remember { mutableStateOf(SettingsPreferencesManager.loadVisibleFields(context, "music_folders")) }
    val musicContentSortFieldState = remember { mutableStateOf(SettingsPreferencesManager.loadSortField(context, "music_content")) }
    val musicContentSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "music_content")) }
    val musicContentLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "music_content")) }
    val musicContentVisibleFieldsState = remember { mutableStateOf(SettingsPreferencesManager.loadVisibleFields(context, "music_content")) }
    val musicViewModeState = remember { mutableStateOf(SettingsPreferencesManager.loadViewMode(context, "music")) }

    val recentsFolderSortFieldState = remember { mutableStateOf(SettingsPreferencesManager.loadSortField(context, "recents_folders")) }
    val recentsFolderSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "recents_folders")) }
    val recentsFolderLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "recents_folders")) }
    val recentsFolderVisibleFieldsState = remember { mutableStateOf(SettingsPreferencesManager.sanitizeRecentsFields(SettingsPreferencesManager.loadVisibleFields(context, "recents_folders"))) }
    val recentsContentSortFieldState = remember { mutableStateOf(SettingsPreferencesManager.loadSortField(context, "recents_content")) }
    val recentsContentSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "recents_content")) }
    val recentsContentLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "recents_content")) }
    val recentsContentVisibleFieldsState = remember { mutableStateOf(SettingsPreferencesManager.sanitizeRecentsFields(SettingsPreferencesManager.loadVisibleFields(context, "recents_content"))) }

    val playlistsFolderSortFieldState = remember { mutableStateOf(SettingsPreferencesManager.loadSortField(context, "playlists_folders")) }
    val playlistsFolderSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "playlists_folders")) }
    val playlistsFolderLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "playlists_folders")) }
    val playlistsFolderVisibleFieldsState = remember { mutableStateOf(SettingsPreferencesManager.loadVisibleFields(context, "playlists_folders")) }
    val playlistsContentSortFieldState = remember { mutableStateOf(SettingsPreferencesManager.loadSortField(context, "playlists_content")) }
    val playlistsContentSortDirectionState = remember { mutableStateOf(SettingsPreferencesManager.loadSortDirection(context, "playlists_content")) }
    val playlistsContentLayoutModeState = remember { mutableStateOf(SettingsPreferencesManager.loadLayoutMode(context, "playlists_content")) }
    val playlistsContentVisibleFieldsState = remember { mutableStateOf(SettingsPreferencesManager.loadVisibleFields(context, "playlists_content")) }
    val playlistsViewModeState = remember { mutableStateOf(SettingsPreferencesManager.loadViewMode(context, "playlists")) }

    val restoreFolderScrollId = viewModel?.folderNavigationStack?.lastOrNull()?.id
    val restoreFolderScroll = restoreFolderScrollId != null && restoreFolderScrollId == viewModel?.homeFolderScrollFolderId
    val libraryListState = rememberLazyListState(
        viewModel?.homeLibraryScrollIndex ?: 0,
        viewModel?.homeLibraryScrollOffset ?: 0
    )
    val folderContentListState = rememberLazyListState(
        if (restoreFolderScroll) viewModel?.homeFolderListScrollIndex ?: 0 else 0,
        if (restoreFolderScroll) viewModel?.homeFolderListScrollOffset ?: 0 else 0
    )
    val folderContentGridState = rememberLazyGridState(
        if (restoreFolderScroll) viewModel?.homeFolderGridScrollIndex ?: 0 else 0,
        if (restoreFolderScroll) viewModel?.homeFolderGridScrollOffset ?: 0 else 0
    )

    val isInsideMusicFolderState = remember { mutableStateOf(viewModel?.restoreOnlineMusicFolder == true) }
    val selectedMusicFolderState = remember {
        mutableStateOf<AudioFolderItem?>(if (viewModel?.restoreOnlineMusicFolder == true) ONLINE_FOLDER_ITEM else null)
    }
    val previousMusicFolderState = remember { mutableStateOf(selectedMusicFolderState.value) }
    val selectedRecentsFolderState = remember { mutableStateOf<RecentsFolder?>(null) }
    val selectedPlaylistState = remember {
        mutableStateOf<CustomPlaylist?>(
            viewModel?.lastPlaylistId?.let { id ->
                PlaylistManager.getPlaylists(context).firstOrNull { it.id == id }
            }
        )
    }
    val playlistCreateRequestState = remember { mutableStateOf(0) }
    val isInsideRecentsFolderState = remember { mutableStateOf(false) }
    val isInsidePlaylistDetailState = remember { mutableStateOf(selectedPlaylistState.value != null) }
    val tabEffectFirstRunState = remember { mutableStateOf(true) }

    val customFolders = remember {
        mutableStateListOf<String>().apply { addAll(SettingsPreferencesManager.loadCustomFolders(context)) }
    }
    val videoFolders = remember {
        mutableStateListOf<VideoFolder>().apply {
            val cached = VideoLibraryCache.loadCachedFolders(context)
            if (!cached.isNullOrEmpty()) addAll(cached)
        }
    }
    val isManualRefreshingState = remember { mutableStateOf(false) }
    val hasPermissionState = remember { mutableStateOf(hasVideoPermission(context)) }
    val folderStack = remember {
        mutableStateListOf<VideoFolder>().apply {
            if (viewModel != null && viewModel.folderNavigationStack.isNotEmpty()) {
                addAll(viewModel.folderNavigationStack)
            }
        }
    }
    val selectedFolderIds = remember { mutableStateListOf<String>() }
    val selectedVideoPaths = remember { mutableStateListOf<String>() }

    val isPlaylistTabSelectionModeState = remember { mutableStateOf(false) }
    val playlistSelectionCountState = remember { mutableStateOf(0) }
    val playlistSelectionIsFolderState = remember { mutableStateOf(true) }
    val onPlaylistClearSelectionCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onPlaylistSelectAllCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onPlaylistShareCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }

    val isAudioTabSelectionModeState = remember { mutableStateOf(false) }
    val audioSelectionCountState = remember { mutableStateOf(0) }
    val audioSelectionIsFolderState = remember { mutableStateOf(true) }
    val onAudioClearSelectionCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onAudioSelectAllCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onAudioShareCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onAudioInfoCallbackState = remember { mutableStateOf<(() -> Unit)?>(null) }

    val selectedVideoForInfoState = remember { mutableStateOf<VideoItem?>(null) }
    val selectedAudioForInfoState = remember { mutableStateOf<AudioTrackItem?>(null) }
    val selectedFolderForInfoState = remember { mutableStateOf<VideoFolder?>(null) }
    val selectedAudioFolderForInfoState = remember { mutableStateOf<AudioFolderItem?>(null) }
    val showFolderInfoSheetState = remember { mutableStateOf(false) }
    val showAudioFolderInfoSheetState = remember { mutableStateOf(false) }

    val isMoveCopyInProgressState = remember { mutableStateOf(false) }
    val moveCopyProgressFractionState = remember { mutableStateOf(0f) }
    val moveCopyIsMoveState = remember { mutableStateOf(true) }
    val moveCopyIsDeleteState = remember { mutableStateOf(false) }
    val moveCopyItemNameState = remember { mutableStateOf("") }
    val moveCopyCompletedCountState = remember { mutableStateOf(0) }
    val moveCopyTotalCountState = remember { mutableStateOf(0) }

    val renamingFolderIdState = remember { mutableStateOf<String?>(null) }
    val renamingVideoPathState = remember { mutableStateOf<String?>(null) }
    val showRenameFolderDialogState = remember { mutableStateOf(false) }
    val renameFolderNameTextState = remember { mutableStateOf("") }
    val folderToRenameState = remember { mutableStateOf<VideoFolder?>(null) }
    val showRenameVideoDialogState = remember { mutableStateOf(false) }
    val renameVideoNameTextState = remember { mutableStateOf("") }
    val videoToRenameState = remember { mutableStateOf<VideoItem?>(null) }
    val bulkRenameVideosState = remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    val showDeleteConfirmDialogState = remember { mutableStateOf(false) }
    val showDirectoryPickerSheetState = remember { mutableStateOf(false) }
    val dirPickerActionState = remember { mutableStateOf(DirectoryPickerAction.MOVE) }
    val showAddToPlaylistDialogState = remember { mutableStateOf(false) }
    val playlistTriggerRefreshState = remember { mutableStateOf(0) }
    val selectedPlaylistForActionState = remember { mutableStateOf<CustomPlaylist?>(null) }
    val showRenamePlaylistDialogState = remember { mutableStateOf(false) }
    val renamePlaylistTextState = remember { mutableStateOf("") }
    val showDeletePlaylistConfirmDialogState = remember { mutableStateOf(false) }
    val showClearPlaylistConfirmDialogState = remember { mutableStateOf(false) }
    val reloadGate = remember { booleanArrayOf(false, false) }
    val stableTopInsetFloatState = rememberSaveable { mutableStateOf(0f) }

    val state = remember {
        HomeScreenState(
            context = context,
            coroutineScope = coroutineScope,
            viewModel = viewModel,
            initialUiState = uiState,
            showSettingsSheetState = showSettingsSheetState,
            showPermissionDialogState = showPermissionDialogState,
            showCreateFolderDialogState = showCreateFolderDialogState,
            showLastWatchedDialogState = showLastWatchedDialogState,
            showSortAndViewDialogState = showSortAndViewDialogState,
            showDownloadsState = showDownloadsState,
            downloadsOpenFolderState = downloadsOpenFolderState,
            downloadsSortFieldState = downloadsSortFieldState,
            downloadsSortDirectionState = downloadsSortDirectionState,
            downloadsLayoutModeState = downloadsLayoutModeState,
            downloadsVisibleFieldsState = downloadsVisibleFieldsState,
            isDownloadsSelectionModeState = isDownloadsSelectionModeState,
            downloadsSelectionCountState = downloadsSelectionCountState,
            onDownloadsClearSelectionCallbackState = onDownloadsClearSelectionCallbackState,
            onDownloadsSelectAllCallbackState = onDownloadsSelectAllCallbackState,
            onDownloadsShareCallbackState = onDownloadsShareCallbackState,
            onDownloadsInfoCallbackState = onDownloadsInfoCallbackState,
            isSearchActiveState = isSearchActiveState,
            searchQueryState = searchQueryState,
            searchFocusRequester = searchFocusRequester,
            skipFocusOnceState = skipFocusOnceState,
            currentBottomTabState = currentBottomTabState,
            homeFolderSortFieldState = homeFolderSortFieldState,
            homeFolderSortDirectionState = homeFolderSortDirectionState,
            homeFolderLayoutModeState = homeFolderLayoutModeState,
            homeFolderVisibleFieldsState = homeFolderVisibleFieldsState,
            homeContentSortFieldState = homeContentSortFieldState,
            homeContentSortDirectionState = homeContentSortDirectionState,
            homeContentLayoutModeState = homeContentLayoutModeState,
            homeContentVisibleFieldsState = homeContentVisibleFieldsState,
            homeViewModeState = homeViewModeState,
            onlineAudioSortFieldState = onlineAudioSortFieldState,
            onlineAudioSortDirectionState = onlineAudioSortDirectionState,
            onlineAudioLayoutModeState = onlineAudioLayoutModeState,
            onlineAudioVisibleFieldsState = onlineAudioVisibleFieldsState,
            onlineVideoSortFieldState = onlineVideoSortFieldState,
            onlineVideoSortDirectionState = onlineVideoSortDirectionState,
            onlineVideoLayoutModeState = onlineVideoLayoutModeState,
            onlineVideoVisibleFieldsState = onlineVideoVisibleFieldsState,
            onlinePlVideoSortFieldState = onlinePlVideoSortFieldState,
            onlinePlVideoSortDirectionState = onlinePlVideoSortDirectionState,
            onlinePlVideoLayoutModeState = onlinePlVideoLayoutModeState,
            onlinePlVideoVisibleFieldsState = onlinePlVideoVisibleFieldsState,
            onlinePlAudioSortFieldState = onlinePlAudioSortFieldState,
            onlinePlAudioSortDirectionState = onlinePlAudioSortDirectionState,
            onlinePlAudioLayoutModeState = onlinePlAudioLayoutModeState,
            onlinePlAudioVisibleFieldsState = onlinePlAudioVisibleFieldsState,
            musicFolderSortFieldState = musicFolderSortFieldState,
            musicFolderSortDirectionState = musicFolderSortDirectionState,
            musicFolderLayoutModeState = musicFolderLayoutModeState,
            musicFolderVisibleFieldsState = musicFolderVisibleFieldsState,
            musicContentSortFieldState = musicContentSortFieldState,
            musicContentSortDirectionState = musicContentSortDirectionState,
            musicContentLayoutModeState = musicContentLayoutModeState,
            musicContentVisibleFieldsState = musicContentVisibleFieldsState,
            musicViewModeState = musicViewModeState,
            recentsFolderSortFieldState = recentsFolderSortFieldState,
            recentsFolderSortDirectionState = recentsFolderSortDirectionState,
            recentsFolderLayoutModeState = recentsFolderLayoutModeState,
            recentsFolderVisibleFieldsState = recentsFolderVisibleFieldsState,
            recentsContentSortFieldState = recentsContentSortFieldState,
            recentsContentSortDirectionState = recentsContentSortDirectionState,
            recentsContentLayoutModeState = recentsContentLayoutModeState,
            recentsContentVisibleFieldsState = recentsContentVisibleFieldsState,
            playlistsFolderSortFieldState = playlistsFolderSortFieldState,
            playlistsFolderSortDirectionState = playlistsFolderSortDirectionState,
            playlistsFolderLayoutModeState = playlistsFolderLayoutModeState,
            playlistsFolderVisibleFieldsState = playlistsFolderVisibleFieldsState,
            playlistsContentSortFieldState = playlistsContentSortFieldState,
            playlistsContentSortDirectionState = playlistsContentSortDirectionState,
            playlistsContentLayoutModeState = playlistsContentLayoutModeState,
            playlistsContentVisibleFieldsState = playlistsContentVisibleFieldsState,
            playlistsViewModeState = playlistsViewModeState,
            libraryListState = libraryListState,
            folderContentListState = folderContentListState,
            folderContentGridState = folderContentGridState,
            isInsideMusicFolderState = isInsideMusicFolderState,
            selectedMusicFolderState = selectedMusicFolderState,
            previousMusicFolderState = previousMusicFolderState,
            selectedRecentsFolderState = selectedRecentsFolderState,
            selectedPlaylistState = selectedPlaylistState,
            playlistCreateRequestState = playlistCreateRequestState,
            isInsideRecentsFolderState = isInsideRecentsFolderState,
            isInsidePlaylistDetailState = isInsidePlaylistDetailState,
            tabEffectFirstRunState = tabEffectFirstRunState,
            customFolders = customFolders,
            videoFolders = videoFolders,
            isManualRefreshingState = isManualRefreshingState,
            hasPermissionState = hasPermissionState,
            folderStack = folderStack,
            selectedFolderIds = selectedFolderIds,
            selectedVideoPaths = selectedVideoPaths,
            isPlaylistTabSelectionModeState = isPlaylistTabSelectionModeState,
            playlistSelectionCountState = playlistSelectionCountState,
            playlistSelectionIsFolderState = playlistSelectionIsFolderState,
            onPlaylistClearSelectionCallbackState = onPlaylistClearSelectionCallbackState,
            onPlaylistSelectAllCallbackState = onPlaylistSelectAllCallbackState,
            onPlaylistShareCallbackState = onPlaylistShareCallbackState,
            isAudioTabSelectionModeState = isAudioTabSelectionModeState,
            audioSelectionCountState = audioSelectionCountState,
            audioSelectionIsFolderState = audioSelectionIsFolderState,
            onAudioClearSelectionCallbackState = onAudioClearSelectionCallbackState,
            onAudioSelectAllCallbackState = onAudioSelectAllCallbackState,
            onAudioShareCallbackState = onAudioShareCallbackState,
            onAudioInfoCallbackState = onAudioInfoCallbackState,
            selectedVideoForInfoState = selectedVideoForInfoState,
            selectedAudioForInfoState = selectedAudioForInfoState,
            selectedFolderForInfoState = selectedFolderForInfoState,
            selectedAudioFolderForInfoState = selectedAudioFolderForInfoState,
            showFolderInfoSheetState = showFolderInfoSheetState,
            showAudioFolderInfoSheetState = showAudioFolderInfoSheetState,
            isMoveCopyInProgressState = isMoveCopyInProgressState,
            moveCopyProgressFractionState = moveCopyProgressFractionState,
            moveCopyIsMoveState = moveCopyIsMoveState,
            moveCopyIsDeleteState = moveCopyIsDeleteState,
            moveCopyItemNameState = moveCopyItemNameState,
            moveCopyCompletedCountState = moveCopyCompletedCountState,
            moveCopyTotalCountState = moveCopyTotalCountState,
            renamingFolderIdState = renamingFolderIdState,
            renamingVideoPathState = renamingVideoPathState,
            showRenameFolderDialogState = showRenameFolderDialogState,
            renameFolderNameTextState = renameFolderNameTextState,
            folderToRenameState = folderToRenameState,
            showRenameVideoDialogState = showRenameVideoDialogState,
            renameVideoNameTextState = renameVideoNameTextState,
            videoToRenameState = videoToRenameState,
            bulkRenameVideosState = bulkRenameVideosState,
            showDeleteConfirmDialogState = showDeleteConfirmDialogState,
            showDirectoryPickerSheetState = showDirectoryPickerSheetState,
            dirPickerActionState = dirPickerActionState,
            showAddToPlaylistDialogState = showAddToPlaylistDialogState,
            playlistTriggerRefreshState = playlistTriggerRefreshState,
            selectedPlaylistForActionState = selectedPlaylistForActionState,
            showRenamePlaylistDialogState = showRenamePlaylistDialogState,
            renamePlaylistTextState = renamePlaylistTextState,
            showDeletePlaylistConfirmDialogState = showDeletePlaylistConfirmDialogState,
            showClearPlaylistConfirmDialogState = showClearPlaylistConfirmDialogState,
            reloadGate = reloadGate,
            stableTopInsetFloatState = stableTopInsetFloatState
        )
    }
    state.uiState = uiState
    state.activeTabs = activeTabs
    return state
}

internal data class HomeVisualPalette(
    val isDark: Boolean,
    val backgroundBrush: Brush,
    val surfaceColor: androidx.compose.ui.graphics.Color,
    val borderColor: androidx.compose.ui.graphics.Color,
    val primaryText: androidx.compose.ui.graphics.Color,
    val secondaryText: androidx.compose.ui.graphics.Color
)

@Composable
internal fun rememberHomeVisualPalette(uiState: UiState): HomeVisualPalette {
    val isDark = uiState.themeMode == ThemeMode.DARK ||
        (uiState.themeMode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    val mainScreenColor = if (isDark && uiState.amoledBlackMode) {
        DarkBackgroundStart
    } else if (isDark) {
        Neutral.D1B2630
    } else if (uiState.themeMode == ThemeMode.SYSTEM) {
        Neutral.FFFFFF
    } else {
        Neutral.DAE3E9
    }
    return HomeVisualPalette(
        isDark = isDark,
        backgroundBrush = Brush.verticalGradient(colors = listOf(mainScreenColor, mainScreenColor)),
        surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface,
        borderColor = if (isDark) DarkGlassBorder else LightGlassBorder,
        primaryText = if (isDark) DarkTextPrimary else LightTextPrimary,
        secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    )
}
