package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.BuildConfig
import com.example.mediaserver.MediaServerAuthSession
import com.example.mediaserver.MediaServerStore
import com.example.mediaserver.MediaServerType
import com.example.ui.components.CaretEndTextField
import com.example.ui.components.HeaderBar
import com.example.ui.components.NavigationTab
import com.example.ui.components.StyledIcon
import com.example.ui.components.VoiceSearchButton
import com.example.ui.components.liquidSearchSurface
import com.example.ui.state.AppStrings
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.LocalAppFontFamily
import com.example.util.DownloadStore
import com.example.util.VideoFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Top app bar (HeaderBar or SelectionTopBar) and animated expandable search bar with voice input.
 * Feature: Home Library Header. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun HomeHeaderAndSearchBar(
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists,
    palette: HomeVisualPalette,
    onHeaderHeightPx: (Int) -> Unit
) {
    val context = state.context
    val uiState = state.uiState
    val isDark = palette.isDark
    val effectiveSelectedTab = state.effectiveSelectedTab
    val currentFolder = state.currentFolder

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(2f)
            .onGloballyPositioned { onHeaderHeightPx(it.size.height) }
    ) {
        if (state.isHomeSelectionMode) {
            SelectionTopBar(
                selectedCount = state.totalSelectedCount,
                isFolderSelection = state.isFolderSelection,
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                onClose = { state.clearSelection() },
                onSelectAll = {
                    if (state.isFolderSelection) {
                        val visibleList = if (currentFolder != null) lists.displayedSubFolders else lists.displayedFolders
                        if (state.selectedFolderIds.size == visibleList.size) {
                            state.selectedFolderIds.clear()
                        } else {
                            state.selectedFolderIds.clear()
                            state.selectedFolderIds.addAll(visibleList.map { it.id })
                        }
                    } else {
                        val visibleList = if (currentFolder != null) lists.displayedVideos else lists.allLibraryVideos
                        if (state.selectedVideoPaths.size == visibleList.size) {
                            state.selectedVideoPaths.clear()
                        } else {
                            state.selectedVideoPaths.clear()
                            state.selectedVideoPaths.addAll(visibleList.map { it.path })
                        }
                    }
                },
                onShare = {
                    state.coroutineScope.launch(Dispatchers.IO) {
                        val videosToShare = if (state.isFolderSelection) {
                            val foldersToShare = (if (currentFolder != null) lists.displayedSubFolders else lists.displayedFolders)
                                .filter { state.selectedFolderIds.contains(it.id) }
                            foldersToShare.flatMap { it.getAllVideos() }
                        } else {
                            val all = if (currentFolder != null) lists.displayedVideos else lists.allLibraryVideos
                            all.filter { state.selectedVideoPaths.contains(it.path) }
                        }
                        withContext(Dispatchers.Main) {
                            if (videosToShare.isNotEmpty()) {
                                VideoFileManager.shareVideos(context, videosToShare)
                            } else {
                                Toast.makeText(context, "No videos to share", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onInfo = {
                    if (state.isFolderSelection) {
                        val selected = (if (currentFolder != null) lists.displayedSubFolders else lists.displayedFolders)
                            .firstOrNull { state.selectedFolderIds.contains(it.id) }
                        if (selected != null) {
                            state.selectedFolderForInfo = selected
                            state.showFolderInfoSheet = true
                        }
                    } else {
                        val selected = (if (currentFolder != null) lists.displayedVideos else lists.allLibraryVideos)
                            .firstOrNull { state.selectedVideoPaths.contains(it.path) }
                        if (selected != null) state.selectedVideoForInfo = selected
                    }
                }
            )
        } else if (effectiveSelectedTab == NavigationTab.PLAYLISTS && state.isPlaylistTabSelectionMode) {
            SelectionTopBar(
                selectedCount = state.playlistSelectionCount,
                isFolderSelection = state.playlistSelectionIsFolder,
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                onClose = { state.onPlaylistClearSelectionCallback?.invoke() },
                onSelectAll = { state.onPlaylistSelectAllCallback?.invoke() },
                onShare = { state.onPlaylistShareCallback?.invoke() }
            )
        } else if (effectiveSelectedTab == NavigationTab.MUSIC && state.isAudioTabSelectionMode) {
            SelectionTopBar(
                selectedCount = state.audioSelectionCount,
                isFolderSelection = state.audioSelectionIsFolder,
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                onClose = { state.onAudioClearSelectionCallback?.invoke() },
                onSelectAll = { state.onAudioSelectAllCallback?.invoke() },
                onShare = { state.onAudioShareCallback?.invoke() },
                onInfo = { state.onAudioInfoCallback?.invoke() }
            )
        } else if (effectiveSelectedTab == NavigationTab.NETWORK && state.showDownloads && state.isDownloadsSelectionMode) {
            SelectionTopBar(
                selectedCount = state.downloadsSelectionCount,
                isFolderSelection = false,
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                onClose = { state.onDownloadsClearSelectionCallback?.invoke() },
                onSelectAll = { state.onDownloadsSelectAllCallback?.invoke() },
                onShare = { state.onDownloadsShareCallback?.invoke() },
                onInfo = { state.onDownloadsInfoCallback?.invoke() }
            )
        } else {
            val mediaServerStoreVersion by MediaServerStore.version.collectAsState()
            val activeMediaServerType = when (effectiveSelectedTab) {
                NavigationTab.JELLYFIN -> MediaServerType.JELLYFIN
                NavigationTab.PLEX -> MediaServerType.PLEX
                NavigationTab.EMBY -> MediaServerType.EMBY
                else -> null
            }
            val activeMediaServerAccount = remember(activeMediaServerType, mediaServerStoreVersion) {
                activeMediaServerType?.let { MediaServerStore.getActiveAccount(context, it) }
            }
            val headerTitle = when (effectiveSelectedTab) {
                NavigationTab.HOME -> if (state.isOnlineVideoOpen) "Vitube" else (currentFolder?.name ?: AppStrings.getTitle(state.lang))
                NavigationTab.MUSIC -> if (state.selectedMusicFolder?.path == ONLINE_FOLDER_SENTINEL_PATH) "Otube" else (state.selectedMusicFolder?.name ?: "Audio")
                NavigationTab.RECENTS -> state.selectedRecentsFolder?.name ?: "Recently Played"
                NavigationTab.NETWORK, NavigationTab.DOWNLOADS -> if (state.showDownloads) "Downloads" else (MediaDetailState.provider?.name ?: "Network")
                NavigationTab.PLAYLISTS -> state.selectedPlaylist?.name ?: "Playlists"
                NavigationTab.JELLYFIN -> activeMediaServerAccount?.name?.takeIf { it.isNotBlank() } ?: "Jellyfin"
                NavigationTab.PLEX -> activeMediaServerAccount?.name?.takeIf { it.isNotBlank() } ?: "Plex"
                NavigationTab.EMBY -> activeMediaServerAccount?.name?.takeIf { it.isNotBlank() } ?: "Emby"
            }
            val headerSubtitle = when (effectiveSelectedTab) {
                NavigationTab.HOME -> if (state.isOnlineVideoOpen) null else currentFolder?.let { folder ->
                    val vCount = folder.videos.size
                    val fCount = folder.subFolders.size
                    listOfNotNull(
                        if (vCount > 0) "$vCount Video${if (vCount > 1) "s" else ""}" else null,
                        if (fCount > 0) "$fCount Folder${if (fCount > 1) "s" else ""}" else null
                    ).joinToString(" • ").ifEmpty { "Empty Folder" }
                }
                NavigationTab.MUSIC -> state.selectedMusicFolder?.let {
                    if (it.path == ONLINE_FOLDER_SENTINEL_PATH) null
                    else "${it.trackCount} Tracks • ${it.formattedSize}"
                }
                NavigationTab.RECENTS -> state.selectedRecentsFolder?.let {
                    "${it.records.size} video${if (it.records.size != 1) "s" else ""} in folder"
                } ?: "Resume your watch history"
                NavigationTab.NETWORK, NavigationTab.DOWNLOADS -> if (state.showDownloads) {
                    val openGroup = state.downloadsOpenFolder
                    val count = DownloadStore.items.value.size
                    if (openGroup != null) {
                        val inGroup = DownloadStore.items.value.filter { it.group == openGroup }
                        val unit = if (inGroup.isNotEmpty() && inGroup.all { !it.isAudio }) "Video" else "Item"
                        "(${inGroup.size} $unit${if (inGroup.size != 1) "s" else ""}) $openGroup"
                    } else if (count > 0) "$count ${if (count == 1) "Item" else "Items"} • Downloads" else "No downloads"
                } else if (MediaDetailState.provider != null) null else "Play links from the internet"
                NavigationTab.PLAYLISTS -> state.selectedPlaylist?.let {
                    val count = it.videoPaths.size
                    val type = if (it.isAudio) "Audio" else "Video"
                    "$count $type${if (count != 1) "s" else ""} • Created ${it.formattedDate}"
                } ?: "Your custom media collections"
                NavigationTab.JELLYFIN -> activeMediaServerAccount?.serverUrl ?: "Tap icon to connect server"
                NavigationTab.PLEX -> activeMediaServerAccount?.serverUrl ?: "Tap icon to connect server"
                NavigationTab.EMBY -> activeMediaServerAccount?.serverUrl ?: "Tap icon to connect server"
            }

            HeaderBar(
                title = headerTitle,
                subtitle = headerSubtitle,
                titleSuffix = if (effectiveSelectedTab == NavigationTab.HOME && !state.isOnlineVideoOpen && currentFolder == null &&
                    BuildConfig.VERSION_NAME.contains("beta", ignoreCase = true)
                ) "(Beta)" else null,
                onBackClick = when (effectiveSelectedTab) {
                    NavigationTab.HOME -> if (state.isOnlineVideoOpen) {
                        null
                    } else if (currentFolder != null) {
                        {
                            state.searchQuery = ""
                            state.isSearchActive = false
                            state.popFolder()
                        }
                    } else null
                    NavigationTab.MUSIC -> if (state.selectedMusicFolder != null && state.selectedMusicFolder?.path != ONLINE_FOLDER_SENTINEL_PATH) {
                        {
                            state.searchQuery = ""
                            state.isSearchActive = false
                            state.selectedMusicFolder = null
                        }
                    } else null
                    NavigationTab.RECENTS -> if (state.selectedRecentsFolder != null) { { state.selectedRecentsFolder = null } } else null
                    NavigationTab.NETWORK, NavigationTab.DOWNLOADS -> if (state.showDownloads && state.downloadsOpenFolder != null) {
                        { state.downloadsOpenFolder = null }
                    } else if (state.showDownloads && !state.isDownloadsBarTab) {
                        {
                            state.searchQuery = ""
                            state.isSearchActive = false
                            state.showDownloads = false
                        }
                    } else null
                    NavigationTab.PLAYLISTS -> if (state.selectedPlaylist != null) {
                        {
                            state.searchQuery = ""
                            state.isSearchActive = false
                            state.selectedPlaylist = null
                        }
                    } else null
                    NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY -> null
                },
                themeMode = uiState.themeMode,
                onSearchClick = {
                    state.isSearchActive = !state.isSearchActive
                    if (!state.isSearchActive) state.searchQuery = ""
                },
                onSortClick = if ((effectiveSelectedTab == NavigationTab.NETWORK && !state.showDownloads) ||
                    effectiveSelectedTab == NavigationTab.JELLYFIN ||
                    effectiveSelectedTab == NavigationTab.PLEX ||
                    effectiveSelectedTab == NavigationTab.EMBY ||
                    (effectiveSelectedTab == NavigationTab.MUSIC && state.selectedMusicFolder?.path == ONLINE_FOLDER_SENTINEL_PATH) ||
                    (effectiveSelectedTab == NavigationTab.HOME && state.isOnlineVideoOpen)
                ) null else { { state.showSortAndViewDialog = true } },
                onDownloadClick = if (effectiveSelectedTab == NavigationTab.NETWORK && !state.showDownloads) {
                    {
                        state.searchQuery = ""
                        state.isSearchActive = false
                        state.showDownloads = true
                    }
                } else null,
                leadingIconUrl = if (effectiveSelectedTab == NavigationTab.NETWORK && !state.showDownloads) MediaDetailState.provider?.icon else null,
                serverBrandId = activeMediaServerType?.id,
                onLeadingClick = activeMediaServerType?.let { srv ->
                    { MediaServerAuthSession.openConnectSheetFor = srv }
                },
                onSettingsClick = { state.showSettingsSheetState.value = true }
            )
        }

        AnimatedVisibility(
            visible = state.isSearchActive,
            enter = expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                expandFrom = Alignment.Top
            ) + slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) { -it } + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)),
            exit = shrinkVertically(
                animationSpec = tween(180, easing = FastOutLinearInEasing),
                shrinkTowards = Alignment.Top
            ) + slideOutVertically(
                animationSpec = tween(180, easing = FastOutLinearInEasing)
            ) { -it } + fadeOut(animationSpec = tween(150))
        ) {
            val searchPlaceholder = when (effectiveSelectedTab) {
                NavigationTab.HOME -> if (state.isOnlineVideoOpen) "Search videos, channels online..." else if (currentFolder != null) "Search in ${currentFolder.name}..." else "Search videos, or /playlist (e.g. /Op Anime)..."
                NavigationTab.MUSIC -> if (state.selectedMusicFolder?.path == ONLINE_FOLDER_SENTINEL_PATH) "Search songs, albums, artists online..." else "Search songs, albums, artists..."
                NavigationTab.RECENTS -> "Search watch history..."
                NavigationTab.NETWORK, NavigationTab.DOWNLOADS -> if (state.showDownloads) "Search downloads..." else if (MediaDetailState.plugin != null) "Search episodes or movies in this title..." else if (MediaDetailState.provider != null) "Search movies & series in ${MediaDetailState.provider?.name}..." else "Enter stream URL..."
                NavigationTab.PLAYLISTS -> state.selectedPlaylist?.let { "Search in ${it.name}..." } ?: "Search playlists..."
                NavigationTab.JELLYFIN -> "Search Jellyfin library..."
                NavigationTab.PLEX -> "Search Plex library..."
                NavigationTab.EMBY -> "Search Emby library..."
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp)
                    .liquidSearchSurface(RoundedCornerShape(18.dp), isDark, palette.surfaceColor, palette.borderColor)
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = searchPlaceholder,
                                fontSize = 13.sp,
                                color = palette.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        CaretEndTextField(
                            value = state.searchQuery,
                            onValueChange = { state.searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = LocalAppFontFamily.current,
                                color = palette.primaryText,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Normal
                            ),
                            cursorBrush = SolidColor(AccentSkyBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(state.searchFocusRequester)
                        )
                    }
                    if (state.searchQuery.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(palette.primaryText.copy(alpha = 0.08f))
                                .clickable { state.searchQuery = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear",
                                tint = palette.primaryText.copy(alpha = 0.7f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    VoiceSearchButton(onText = { state.searchQuery = it })
                }
            }
        }
    }
}
