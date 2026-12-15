package com.example.ui.screens

import androidx.compose.runtime.Composable
import com.example.ui.components.NavigationTab
import com.example.ui.components.OnlineAudioFeedState
import com.example.ui.components.OnlineVideoFeedState
import com.example.ui.components.SortAndViewOptionsPopup
import com.example.ui.components.ViewMode
import com.example.ui.state.SettingsPreferencesManager

/**
 * Sort & View options popup host routing changes to the active tab, folder level,
 * Downloads page, or Online Video/Audio playlist context.
 * Feature: Home Sort & View Popup. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun HomeSortAndViewDialogHost(
    state: HomeScreenState,
    isDark: Boolean
) {
    if (!state.showSortAndViewDialog) return

    val context = state.context
    val uiState = state.uiState
    val effectiveSelectedTab = state.effectiveSelectedTab

    val isInsideFolder = when (effectiveSelectedTab) {
        NavigationTab.HOME -> state.currentFolder != null || state.activeViewMode == ViewMode.LIBRARY
        NavigationTab.MUSIC -> state.isInsideMusicFolder || state.activeViewMode == ViewMode.LIBRARY
        NavigationTab.RECENTS -> state.isInsideRecentsFolder || state.activeViewMode == ViewMode.LIBRARY
        NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
        NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY -> false
        NavigationTab.PLAYLISTS -> state.isInsidePlaylistDetail
    }
    val isOnlineAudioFolder = effectiveSelectedTab == NavigationTab.MUSIC && state.selectedMusicFolder?.path == ONLINE_FOLDER_SENTINEL_PATH
    val isOnlineFolder = isOnlineAudioFolder
    val isDownloadsPage = effectiveSelectedTab == NavigationTab.NETWORK && state.showDownloads
    val isOnlineVideoFolder = (effectiveSelectedTab == NavigationTab.HOME && state.isOnlineVideoOpen) || isDownloadsPage
    val isOnlinePlaylist = effectiveSelectedTab == NavigationTab.PLAYLISTS && state.selectedPlaylist?.isOnlineFolder == true
    val isMusic = when (effectiveSelectedTab) {
        NavigationTab.MUSIC -> true
        NavigationTab.PLAYLISTS -> state.selectedPlaylist?.isAudio == true
        else -> false
    }
    val isOnlinePlVideo = isOnlinePlaylist && state.isInsidePlaylistDetail && !isMusic
    val isOnlinePlAudio = isOnlinePlaylist && state.isInsidePlaylistDetail && isMusic

    SortAndViewOptionsPopup(
        isDark = isDark,
        sortField = if (isDownloadsPage) state.downloadsSortField else if (isOnlineVideoFolder) state.onlineVideoSortField else if (isOnlineAudioFolder) state.onlineAudioSortField else if (isOnlinePlVideo) state.onlinePlVideoSortField else if (isOnlinePlAudio) state.onlinePlAudioSortField else state.activeSortField,
        sortDirection = if (isDownloadsPage) state.downloadsSortDirection else if (isOnlineVideoFolder) state.onlineVideoSortDirection else if (isOnlineAudioFolder) state.onlineAudioSortDirection else if (isOnlinePlVideo) state.onlinePlVideoSortDirection else if (isOnlinePlAudio) state.onlinePlAudioSortDirection else state.activeSortDirection,
        viewMode = state.activeViewMode,
        layoutMode = if (isDownloadsPage) state.downloadsLayoutMode else if (isOnlineVideoFolder) state.onlineVideoLayoutMode else if (isOnlineAudioFolder) state.onlineAudioLayoutMode else if (isOnlinePlVideo) state.onlinePlVideoLayoutMode else if (isOnlinePlAudio) state.onlinePlAudioLayoutMode else state.activeLayoutMode,
        visibleFields = if (isDownloadsPage) state.downloadsVisibleFields else if (isOnlineVideoFolder) state.onlineVideoVisibleFields else if (isOnlineAudioFolder) state.onlineAudioVisibleFields else if (isOnlinePlVideo) state.onlinePlVideoVisibleFields else if (isOnlinePlAudio) state.onlinePlAudioVisibleFields else state.effectiveVisibleFields,
        isInsideFolder = if (isOnlineAudioFolder || isOnlineVideoFolder || isOnlinePlVideo || isOnlinePlAudio) true else isInsideFolder,
        isMusicMode = isMusic,
        isRecentsMode = effectiveSelectedTab == NavigationTab.RECENTS,
        isPlaylistMode = effectiveSelectedTab == NavigationTab.PLAYLISTS,
        isOnlineMode = isOnlineFolder || isOnlineVideoFolder,
        isOnlinePlaylist = isOnlinePlaylist,
        isOnlineAudioFolder = isOnlineAudioFolder || isOnlinePlAudio,
        isOnlineVideoFolder = isOnlineVideoFolder || isOnlinePlVideo,
        isDownloadsMode = isDownloadsPage,
        appScale = uiState.appScale,
        glassBlurTransparency = uiState.glassBlurTransparency,
        onSortFieldChange = { newField ->
            if (isDownloadsPage) {
                state.downloadsSortField = newField
                SettingsPreferencesManager.saveSortField(context, newField, "downloads")
            } else if (isOnlineVideoFolder) {
                state.onlineVideoSortField = newField
                OnlineVideoFeedState.sortTouched = true
                SettingsPreferencesManager.saveSortField(context, newField, "online_video")
            } else if (isOnlineAudioFolder) {
                state.onlineAudioSortField = newField
                OnlineAudioFeedState.sortTouched = true
                SettingsPreferencesManager.saveSortField(context, newField, "online_audio")
            } else if (isOnlinePlVideo) {
                state.onlinePlVideoSortField = newField
                SettingsPreferencesManager.saveSortField(context, newField, "online_playlist_video")
            } else if (isOnlinePlAudio) {
                state.onlinePlAudioSortField = newField
                SettingsPreferencesManager.saveSortField(context, newField, "online_playlist_audio")
            } else {
                when (effectiveSelectedTab) {
                    NavigationTab.HOME -> if (state.isCurrentInsideFolder) state.homeContentSortField = newField else state.homeFolderSortField = newField
                    NavigationTab.MUSIC -> if (state.isCurrentInsideFolder) state.musicContentSortField = newField else state.musicFolderSortField = newField
                    NavigationTab.RECENTS -> if (state.isCurrentInsideFolder) state.recentsContentSortField = newField else state.recentsFolderSortField = newField
                    NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
                    NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY -> {}
                    NavigationTab.PLAYLISTS -> if (state.isCurrentInsideFolder) state.playlistsContentSortField = newField else state.playlistsFolderSortField = newField
                }
                val suffix = if (state.isCurrentInsideFolder) "_content" else "_folders"
                SettingsPreferencesManager.saveSortField(context, newField, "${effectiveSelectedTab.id}$suffix")
                SettingsPreferencesManager.saveSortField(context, newField, effectiveSelectedTab.id)
            }
        },
        onSortDirectionChange = { newDir ->
            if (isDownloadsPage) {
                state.downloadsSortDirection = newDir
                SettingsPreferencesManager.saveSortDirection(context, newDir, "downloads")
            } else if (isOnlineVideoFolder) {
                state.onlineVideoSortDirection = newDir
                OnlineVideoFeedState.sortTouched = true
                SettingsPreferencesManager.saveSortDirection(context, newDir, "online_video")
            } else if (isOnlineAudioFolder) {
                state.onlineAudioSortDirection = newDir
                OnlineAudioFeedState.sortTouched = true
                SettingsPreferencesManager.saveSortDirection(context, newDir, "online_audio")
            } else if (isOnlinePlVideo) {
                state.onlinePlVideoSortDirection = newDir
                SettingsPreferencesManager.saveSortDirection(context, newDir, "online_playlist_video")
            } else if (isOnlinePlAudio) {
                state.onlinePlAudioSortDirection = newDir
                SettingsPreferencesManager.saveSortDirection(context, newDir, "online_playlist_audio")
            } else {
                when (effectiveSelectedTab) {
                    NavigationTab.HOME -> if (state.isCurrentInsideFolder) state.homeContentSortDirection = newDir else state.homeFolderSortDirection = newDir
                    NavigationTab.MUSIC -> if (state.isCurrentInsideFolder) state.musicContentSortDirection = newDir else state.musicFolderSortDirection = newDir
                    NavigationTab.RECENTS -> if (state.isCurrentInsideFolder) state.recentsContentSortDirection = newDir else state.recentsFolderSortDirection = newDir
                    NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
                    NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY -> {}
                    NavigationTab.PLAYLISTS -> if (state.isCurrentInsideFolder) state.playlistsContentSortDirection = newDir else state.playlistsFolderSortDirection = newDir
                }
                val suffix = if (state.isCurrentInsideFolder) "_content" else "_folders"
                SettingsPreferencesManager.saveSortDirection(context, newDir, "${effectiveSelectedTab.id}$suffix")
                SettingsPreferencesManager.saveSortDirection(context, newDir, effectiveSelectedTab.id)
            }
        },
        onViewModeChange = { newMode ->
            if (!isOnlineAudioFolder && !isOnlineVideoFolder && !isOnlinePlVideo && !isOnlinePlAudio) {
                when (effectiveSelectedTab) {
                    NavigationTab.HOME -> state.homeViewMode = newMode
                    NavigationTab.MUSIC -> state.musicViewMode = newMode
                    NavigationTab.RECENTS -> {}
                    NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
                    NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY -> {}
                    NavigationTab.PLAYLISTS -> state.playlistsViewMode = newMode
                }
                SettingsPreferencesManager.saveViewMode(context, newMode, effectiveSelectedTab.id)
            }
        },
        onLayoutModeChange = { newLayout ->
            if (isDownloadsPage) {
                state.downloadsLayoutMode = newLayout
                SettingsPreferencesManager.saveLayoutMode(context, newLayout, "downloads")
            } else if (isOnlineVideoFolder) {
                state.onlineVideoLayoutMode = newLayout
                SettingsPreferencesManager.saveLayoutMode(context, newLayout, "online_video")
            } else if (isOnlineAudioFolder) {
                state.onlineAudioLayoutMode = newLayout
                SettingsPreferencesManager.saveLayoutMode(context, newLayout, "online_audio")
            } else if (isOnlinePlVideo) {
                state.onlinePlVideoLayoutMode = newLayout
                SettingsPreferencesManager.saveLayoutMode(context, newLayout, "online_playlist_video")
            } else if (isOnlinePlAudio) {
                state.onlinePlAudioLayoutMode = newLayout
                SettingsPreferencesManager.saveLayoutMode(context, newLayout, "online_playlist_audio")
            } else {
                when (effectiveSelectedTab) {
                    NavigationTab.HOME -> if (state.isCurrentInsideFolder) state.homeContentLayoutMode = newLayout else state.homeFolderLayoutMode = newLayout
                    NavigationTab.MUSIC -> if (state.isCurrentInsideFolder) state.musicContentLayoutMode = newLayout else state.musicFolderLayoutMode = newLayout
                    NavigationTab.RECENTS -> if (state.isCurrentInsideFolder) state.recentsContentLayoutMode = newLayout else state.recentsFolderLayoutMode = newLayout
                    NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
                    NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY -> {}
                    NavigationTab.PLAYLISTS -> if (state.isCurrentInsideFolder) state.playlistsContentLayoutMode = newLayout else state.playlistsFolderLayoutMode = newLayout
                }
                val suffix = if (state.isCurrentInsideFolder) "_content" else "_folders"
                SettingsPreferencesManager.saveLayoutMode(context, newLayout, "${effectiveSelectedTab.id}$suffix")
                SettingsPreferencesManager.saveLayoutMode(context, newLayout, effectiveSelectedTab.id)
            }
        },
        onVisibleFieldsChange = { newFields ->
            if (isDownloadsPage) {
                val sanitizedDl = newFields.copy(showPath = false, showFramerate = false, showVideoCount = false, showNewBadge = false, showFullName = false)
                state.downloadsVisibleFields = sanitizedDl
                SettingsPreferencesManager.saveVisibleFields(context, sanitizedDl, "downloads")
            } else if (isOnlineVideoFolder) {
                val sanitizedVideo = SettingsPreferencesManager.sanitizeOnlineVideoFields(newFields)
                state.onlineVideoVisibleFields = sanitizedVideo
                SettingsPreferencesManager.saveVisibleFields(context, sanitizedVideo, "online_video")
            } else if (isOnlineAudioFolder) {
                val sanitized = SettingsPreferencesManager.sanitizeOnlineAudioFields(newFields)
                state.onlineAudioVisibleFields = sanitized
                SettingsPreferencesManager.saveVisibleFields(context, sanitized, "online_audio")
            } else if (isOnlinePlVideo) {
                val sanitized = SettingsPreferencesManager.sanitizeOnlineVideoFields(newFields)
                state.onlinePlVideoVisibleFields = sanitized
                SettingsPreferencesManager.saveVisibleFields(context, sanitized, "online_playlist_video")
            } else if (isOnlinePlAudio) {
                val sanitized = SettingsPreferencesManager.sanitizeOnlineAudioFields(newFields)
                state.onlinePlAudioVisibleFields = sanitized
                SettingsPreferencesManager.saveVisibleFields(context, sanitized, "online_playlist_audio")
            } else if (effectiveSelectedTab == NavigationTab.RECENTS) {
                val sanitized = SettingsPreferencesManager.sanitizeRecentsFields(newFields)
                state.recentsContentVisibleFields = sanitized
                state.recentsFolderVisibleFields = sanitized
                SettingsPreferencesManager.saveVisibleFields(context, sanitized, "recents_content")
                SettingsPreferencesManager.saveVisibleFields(context, sanitized, "recents_folders")
                SettingsPreferencesManager.saveVisibleFields(context, sanitized, "recents")
            } else {
                when (effectiveSelectedTab) {
                    NavigationTab.HOME -> if (state.isCurrentInsideFolder) state.homeContentVisibleFields = newFields else state.homeFolderVisibleFields = newFields
                    NavigationTab.MUSIC -> if (state.isCurrentInsideFolder) state.musicContentVisibleFields = newFields else state.musicFolderVisibleFields = newFields
                    NavigationTab.RECENTS -> if (state.isCurrentInsideFolder) state.recentsContentVisibleFields = newFields else state.recentsFolderVisibleFields = newFields
                    NavigationTab.NETWORK, NavigationTab.DOWNLOADS,
                    NavigationTab.JELLYFIN, NavigationTab.PLEX, NavigationTab.EMBY -> {}
                    NavigationTab.PLAYLISTS -> if (state.isCurrentInsideFolder) state.playlistsContentVisibleFields = newFields else state.playlistsFolderVisibleFields = newFields
                }
                val suffix = if (state.isCurrentInsideFolder) "_content" else "_folders"
                SettingsPreferencesManager.saveVisibleFields(context, newFields, "${effectiveSelectedTab.id}$suffix")
                SettingsPreferencesManager.saveVisibleFields(context, newFields, effectiveSelectedTab.id)
            }
        },
        onDismiss = {
            if (isOnlineAudioFolder) {
                SettingsPreferencesManager.saveSortField(context, state.onlineAudioSortField, "online_audio")
                SettingsPreferencesManager.saveSortDirection(context, state.onlineAudioSortDirection, "online_audio")
                SettingsPreferencesManager.saveLayoutMode(context, state.onlineAudioLayoutMode, "online_audio")
                SettingsPreferencesManager.saveVisibleFields(context, state.onlineAudioVisibleFields, "online_audio")
            }
            state.showSortAndViewDialog = false
        }
    )
}
