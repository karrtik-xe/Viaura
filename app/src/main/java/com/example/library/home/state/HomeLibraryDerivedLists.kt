package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.ViewMode
import com.example.util.CustomPlaylist
import com.example.util.FolderBlockListManager
import com.example.util.MediaSeenManager
import com.example.util.NaturalOrderComparator
import com.example.util.PlaybackHistoryManager
import com.example.util.PlaylistManager
import com.example.util.PrivateFolder
import com.example.util.PrivateVaultManager
import com.example.util.VideoLibraryCache
import com.example.util.VideoPlaybackRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Remembered derived lists (sorted/filtered folders, subfolders, videos, prefetch targets,
 * last-watched record, and slash-search matches) for the Home library screen.
 * Feature: Home Library. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
internal class HomeLibraryDerivedLists(
    val displayedFolders: List<VideoFolder>,
    val displayedSubFolders: List<VideoFolder>,
    val displayedVideos: List<VideoItem>,
    val thumbnailPrefetchVideos: List<VideoItem>,
    val displayedTreeFolders: List<VideoFolder>,
    val allLibraryVideos: List<VideoItem>,
    val matchedPrivateFolders: List<PrivateFolder>,
    val matchedPlaylists: List<CustomPlaylist>,
    val matchedSlashFolders: List<VideoFolder>,
    val isLastWatched: (VideoItem) -> Boolean
)

@Composable
internal fun rememberHomeLibraryDerivedLists(state: HomeScreenState): HomeLibraryDerivedLists {
    val context = state.context
    val uiState = state.uiState

    val lastWatchedHistoryVersion by PlaybackHistoryManager.version.collectAsState()
    val lastWatchedRecord by produceState<VideoPlaybackRecord?>(
        initialValue = null,
        lastWatchedHistoryVersion, state.homeViewMode, state.currentFolder?.path
    ) {
        value = withContext(Dispatchers.Default) {
            val cur = state.currentFolder
            if (state.homeViewMode == ViewMode.FOLDER && cur != null) {
                PlaybackHistoryManager.getLastWatchedRecordInFolder(context, cur.path)
            } else {
                PlaybackHistoryManager.getLastWatchedRecord(context)
            }
        }
    }
    val isLastWatched: (VideoItem) -> Boolean = { v ->
        val last = lastWatchedRecord
        last != null && (
            (last.path.isNotBlank() && v.path == last.path) ||
                (last.uriString.isNotBlank() && v.uri.toString() == last.uriString) ||
                (last.path.isBlank() && last.uriString.isBlank() && last.videoId > 0 && v.id == last.videoId)
            )
    }

    val blockedVideoFolderIds by FolderBlockListManager.blockedVideoFolderIds
    val privateFolderList by PrivateVaultManager.privateFolders
    val isVaultSessionAuthenticated by PrivateVaultManager.isSessionAuthenticated
    val seenVersion by MediaSeenManager.seenVersion.collectAsState()

    val displayedFolders = remember(
        state.videoFolders.toList(), state.searchQuery, state.homeFolderSortField, state.homeFolderSortDirection,
        blockedVideoFolderIds, privateFolderList,
        uiState.showFolderUnplayedBadge, uiState.showNewVideoLabel, uiState.newVideoDaysThreshold,
        seenVersion
    ) {
        val deduplicated = VideoLibraryCache.deduplicateFoldersList(state.videoFolders.toList())
        val unblocked = deduplicated.filter { folder ->
            !blockedVideoFolderIds.contains(folder.id) &&
                !blockedVideoFolderIds.contains(folder.path) &&
                !PrivateVaultManager.isFolderPrivate(folder.id) &&
                !PrivateVaultManager.isFolderPrivate(folder.path)
        }
        val filtered = if (state.searchQuery.isBlank()) {
            unblocked
        } else {
            unblocked.filter {
                it.name.contains(state.searchQuery, ignoreCase = true) ||
                    it.path.contains(state.searchQuery, ignoreCase = true)
            }
        }
        val sorted = sortVideoFolders(filtered, state.homeFolderSortField, state.homeFolderSortDirection, isSubFolder = false)
        sorted.map { folder ->
            val unplayedCount = folder.getAllVideos().count { video ->
                MediaSeenManager.isVideoNew(context, video, uiState.newVideoDaysThreshold, uiState.showNewVideoLabel)
            }
            folder.copy(newVideosCount = if (uiState.showFolderUnplayedBadge) unplayedCount else 0)
        }
    }

    val displayedSubFolders = remember(
        state.currentFolder, state.searchQuery, state.homeFolderSortField, state.homeFolderSortDirection,
        blockedVideoFolderIds, privateFolderList,
        uiState.showFolderUnplayedBadge, uiState.showNewVideoLabel, uiState.newVideoDaysThreshold,
        seenVersion
    ) {
        val cur = state.currentFolder ?: return@remember emptyList<VideoFolder>()
        val unblockedSubs = cur.subFolders.filter { folder ->
            !blockedVideoFolderIds.contains(folder.id) &&
                !blockedVideoFolderIds.contains(folder.path) &&
                !PrivateVaultManager.isFolderPrivate(folder.id) &&
                !PrivateVaultManager.isFolderPrivate(folder.path)
        }
        val filtered = if (state.searchQuery.isBlank()) {
            unblockedSubs
        } else {
            unblockedSubs.filter {
                it.name.contains(state.searchQuery, ignoreCase = true) ||
                    it.path.contains(state.searchQuery, ignoreCase = true)
            }
        }
        val sorted = sortVideoFolders(filtered, state.homeFolderSortField, state.homeFolderSortDirection, isSubFolder = true)
        sorted.map { folder ->
            val unplayedCount = folder.getAllVideos().count { video ->
                MediaSeenManager.isVideoNew(context, video, uiState.newVideoDaysThreshold, uiState.showNewVideoLabel)
            }
            folder.copy(newVideosCount = if (uiState.showFolderUnplayedBadge) unplayedCount else 0)
        }
    }

    val displayedVideos = remember(
        state.currentFolder, state.searchQuery, state.homeContentSortField, state.homeContentSortDirection,
        uiState.showNewVideoLabel, uiState.newVideoDaysThreshold,
        seenVersion
    ) {
        val cur = state.currentFolder ?: return@remember emptyList<VideoItem>()
        val filtered = if (state.searchQuery.isBlank()) {
            cur.videos
        } else {
            cur.videos.filter {
                it.displayName.contains(state.searchQuery, ignoreCase = true) ||
                    it.path.contains(state.searchQuery, ignoreCase = true)
            }
        }
        val sorted = sortVideoItems(filtered, state.homeContentSortField, state.homeContentSortDirection)
        sorted.map { video ->
            video.copy(isNew = MediaSeenManager.isVideoNew(context, video, uiState.newVideoDaysThreshold, uiState.showNewVideoLabel))
        }
    }

    val thumbnailPrefetchVideos = remember(
        state.videoFolders.toList(),
        state.currentFolder,
        blockedVideoFolderIds,
        privateFolderList
    ) {
        val eligibleFolders = state.videoFolders.filter { folder ->
            !blockedVideoFolderIds.contains(folder.id) &&
                !blockedVideoFolderIds.contains(folder.path) &&
                !PrivateVaultManager.isFolderPrivate(folder.id) &&
                !PrivateVaultManager.isFolderPrivate(folder.path)
        }
        val currentFolderVideos = state.currentFolder?.videos.orEmpty()
        val otherVideos = eligibleFolders.flatMap { it.getAllVideos() }
        (currentFolderVideos + otherVideos).distinctBy { "${it.id}|${it.path}|${it.uri}" }
    }

    val displayedTreeFolders = remember(displayedFolders) { displayedFolders }

    val allLibraryVideos = remember(
        state.videoFolders.toList(), state.searchQuery, state.homeContentSortField, state.homeContentSortDirection,
        uiState.showNewVideoLabel, uiState.newVideoDaysThreshold,
        blockedVideoFolderIds, privateFolderList,
        seenVersion
    ) {
        val unblockedFolders = state.videoFolders.filter { folder ->
            !blockedVideoFolderIds.contains(folder.id) &&
                !blockedVideoFolderIds.contains(folder.path) &&
                !PrivateVaultManager.isFolderPrivate(folder.id) &&
                !PrivateVaultManager.isFolderPrivate(folder.path)
        }
        val allVids = mutableListOf<VideoItem>()
        for (f in unblockedFolders) {
            allVids.addAll(f.getAllVideos())
        }
        val distinctList = allVids.distinctBy { it.id }
        val filtered = if (state.searchQuery.isBlank()) {
            distinctList
        } else {
            distinctList.filter {
                it.displayName.contains(state.searchQuery, ignoreCase = true) ||
                    it.path.contains(state.searchQuery, ignoreCase = true)
            }
        }
        val sorted = sortVideoItems(filtered, state.homeContentSortField, state.homeContentSortDirection)
        sorted.map { video ->
            video.copy(isNew = MediaSeenManager.isVideoNew(context, video, uiState.newVideoDaysThreshold, uiState.showNewVideoLabel))
        }
    }

    val isPrivateSearchMatch = remember(state.rawSlashTerm, state.isSlashSearchMode) {
        if (!state.isSlashSearchMode || state.rawSlashTerm.isBlank()) false
        else {
            if (PrivateVaultManager.isSetup(context) && state.rawSlashTerm.contains(' ')) {
                val parts = state.rawSlashTerm.split(" ", limit = 2)
                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    PrivateVaultManager.authenticateSession(context, parts[0], parts[1])
                } else false
            } else false
        }
    }

    val matchedPrivateFolders = remember(isPrivateSearchMatch, isVaultSessionAuthenticated, privateFolderList) {
        if (isPrivateSearchMatch || isVaultSessionAuthenticated) privateFolderList else emptyList()
    }

    val savedPlaylists = remember(state.searchQuery, state.isSearchActive, state.playlistTriggerRefresh) {
        PlaylistManager.getPlaylists(context)
    }

    val matchedPlaylists = remember(savedPlaylists, state.rawSlashTerm, state.isSlashSearchMode) {
        if (!state.isSlashSearchMode) emptyList()
        else if (state.rawSlashTerm.isBlank()) savedPlaylists
        else savedPlaylists.filter { it.name.contains(state.rawSlashTerm, ignoreCase = true) }
    }

    val matchedSlashFolders = remember(
        state.videoFolders.toList(), state.rawSlashTerm, state.isSlashSearchMode, blockedVideoFolderIds, privateFolderList
    ) {
        if (!state.isSlashSearchMode) emptyList()
        else {
            val allFolders = mutableListOf<VideoFolder>()
            fun collect(folders: List<VideoFolder>) {
                for (f in folders) {
                    if (!blockedVideoFolderIds.contains(f.id) &&
                        !blockedVideoFolderIds.contains(f.path) &&
                        !PrivateVaultManager.isFolderPrivate(f.id) &&
                        !PrivateVaultManager.isFolderPrivate(f.path)
                    ) {
                        allFolders.add(f)
                        collect(f.subFolders)
                    }
                }
            }
            collect(state.videoFolders.toList())
            val deduplicated = allFolders.distinctBy { it.path }
            if (state.rawSlashTerm.isBlank()) deduplicated
            else deduplicated.filter {
                it.name.contains(state.rawSlashTerm, ignoreCase = true) ||
                    it.path.contains(state.rawSlashTerm, ignoreCase = true)
            }
        }
    }

    return HomeLibraryDerivedLists(
        displayedFolders = displayedFolders,
        displayedSubFolders = displayedSubFolders,
        displayedVideos = displayedVideos,
        thumbnailPrefetchVideos = thumbnailPrefetchVideos,
        displayedTreeFolders = displayedTreeFolders,
        allLibraryVideos = allLibraryVideos,
        matchedPrivateFolders = matchedPrivateFolders,
        matchedPlaylists = matchedPlaylists,
        matchedSlashFolders = matchedSlashFolders,
        isLastWatched = isLastWatched
    )
}

private fun sortVideoFolders(
    folders: List<VideoFolder>,
    sortField: SortField,
    sortDirection: SortDirection,
    isSubFolder: Boolean
): List<VideoFolder> = when (sortField) {
    SortField.TITLE -> if (sortDirection == SortDirection.ASCENDING) {
        folders.sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
    } else {
        folders.sortedWith { a, b -> NaturalOrderComparator.compare(b.name, a.name) }
    }
    SortField.DATE -> if (sortDirection == SortDirection.DESCENDING) {
        folders.sortedByDescending { it.lastModifiedDate }
    } else {
        folders.sortedBy { it.lastModifiedDate }
    }
    SortField.SIZE -> if (sortDirection == SortDirection.ASCENDING) {
        folders.sortedBy { it.totalSizeBytes }
    } else {
        folders.sortedByDescending { it.totalSizeBytes }
    }
    SortField.COUNT -> if (isSubFolder) {
        if (sortDirection == SortDirection.ASCENDING) {
            folders.sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
        } else {
            folders.sortedWith { a, b -> NaturalOrderComparator.compare(b.name, a.name) }
        }
    } else {
        if (sortDirection == SortDirection.ASCENDING) folders.sortedBy { it.allVideosCount }
        else folders.sortedByDescending { it.allVideosCount }
    }
    SortField.DURATION -> folders
}

private fun sortVideoItems(
    videos: List<VideoItem>,
    sortField: SortField,
    sortDirection: SortDirection
): List<VideoItem> = when (sortField) {
    SortField.TITLE -> if (sortDirection == SortDirection.ASCENDING) {
        videos.sortedWith { a, b -> NaturalOrderComparator.compare(a.displayName, b.displayName) }
    } else {
        videos.sortedWith { a, b -> NaturalOrderComparator.compare(b.displayName, a.displayName) }
    }
    SortField.DATE -> if (sortDirection == SortDirection.DESCENDING) {
        videos.sortedByDescending { it.dateModified }
    } else {
        videos.sortedBy { it.dateModified }
    }
    SortField.SIZE -> if (sortDirection == SortDirection.ASCENDING) {
        videos.sortedBy { it.sizeBytes }
    } else {
        videos.sortedByDescending { it.sizeBytes }
    }
    SortField.DURATION -> if (sortDirection == SortDirection.DESCENDING) {
        videos.sortedByDescending { it.durationMs }
    } else {
        videos.sortedBy { it.durationMs }
    }
    SortField.COUNT -> videos
}
