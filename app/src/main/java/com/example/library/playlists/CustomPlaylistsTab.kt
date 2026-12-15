package com.example.ui.screens


import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.ui.components.shadow
import com.example.ui.components.LayoutMode
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.ViewMode
import com.example.ui.components.VisibleFields
import com.example.ui.state.UiState
import com.example.util.CustomPlaylist


@Composable
fun CustomPlaylistsTabContent(
    uiState: UiState,
    isDark: Boolean,
    allLibraryVideos: List<VideoItem>,
    searchQuery: String = "",
    sortField: SortField = SortField.TITLE,
    sortDirection: SortDirection = SortDirection.ASCENDING,
    viewMode: ViewMode = ViewMode.LIBRARY,
    layoutMode: LayoutMode = LayoutMode.LIST,
    visibleFields: VisibleFields,
    folderSortField: SortField = sortField,
    folderSortDirection: SortDirection = sortDirection,
    folderLayoutMode: LayoutMode = layoutMode,
    folderVisibleFields: VisibleFields = visibleFields,
    contentSortField: SortField = sortField,
    contentSortDirection: SortDirection = sortDirection,
    contentLayoutMode: LayoutMode = layoutMode,
    contentVisibleFields: VisibleFields = visibleFields,
    selectedPlaylist: CustomPlaylist? = null,
    onSelectPlaylist: (CustomPlaylist?) -> Unit = {},
    onPlaylistSelected: (Boolean) -> Unit = {},
    onSelectionModeChange: (Boolean) -> Unit = {},
    onSelectionDetailsChange: (
        count: Int,
        isFolder: Boolean,
        onClear: () -> Unit,
        onSelectAll: () -> Unit,
        onShare: () -> Unit
    ) -> Unit = { _, _, _, _, _ -> },
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    /** Incremented by the floating "+ Create Playlist" button of the Home screen to open the options sheet. */
    createPlaylistRequest: Int = 0,
    modifier: Modifier = Modifier
) {
    val state = rememberCustomPlaylistsTabState(
        uiState = uiState,
        isDark = isDark,
        allLibraryVideos = allLibraryVideos,
        searchQuery = searchQuery,
        layoutMode = layoutMode,
        folderSortField = folderSortField,
        folderSortDirection = folderSortDirection,
        folderLayoutMode = folderLayoutMode,
        folderVisibleFields = folderVisibleFields,
        contentSortField = contentSortField,
        contentSortDirection = contentSortDirection,
        contentVisibleFields = contentVisibleFields,
        selectedPlaylist = selectedPlaylist,
        onSelectPlaylist = onSelectPlaylist,
        onPlaylistSelected = onPlaylistSelected,
        onSelectionModeChange = onSelectionModeChange,
        onSelectionDetailsChange = onSelectionDetailsChange,
        onPlayVideo = onPlayVideo,
        createPlaylistRequest = createPlaylistRequest,
    )

    Box(modifier = modifier.fillMaxSize()) {
        if (state.effectiveSelectedPlaylist != null) {
            state.CustomPlaylistDetailView()
        } else {
            state.CustomPlaylistGridRootView()
        }

        state.CustomPlaylistActionBarsAndDialogs(
            bottomCenterAlign = Modifier.align(Alignment.BottomCenter),
            bottomEndAlign = Modifier.align(Alignment.BottomEnd),
        )
    }
}
