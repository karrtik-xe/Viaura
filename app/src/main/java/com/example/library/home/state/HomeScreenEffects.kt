package com.example.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ui.components.NavigationTab
import com.example.ui.components.OnlineSearchBridge
import com.example.ui.components.OnlineVideoFeedState
import com.example.ui.components.ViewMode
import com.example.ui.components.LayoutMode
import com.example.ui.components.hasVideoPermission
import com.example.ui.components.rememberLastPlayedGapPx
import com.example.ui.components.smoothRevealLastPlayed
import com.example.util.AppHaptics
import com.example.util.FolderBlockListManager
import com.example.util.MediaMetadataExtractor
import com.example.util.PlaybackHistoryManager
import com.example.util.PlayerHeaderAction
import com.example.util.PlayerHeaderRequest
import com.example.util.PrivateVaultManager
import com.example.util.SessionAutoScrollTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Side effects, back handlers, MediaStore/USB observers, metadata enrichment, and auto-scroll
 * triggers for the Home library screen.
 * Feature: Home Library. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun HomeScreenEffects(
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists
) {
    val context = state.context
    val viewModel = state.viewModel
    val uiState = state.uiState
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(state.showDownloads) { viewModel?.isDownloadsPageOpen = state.showDownloads }
    LaunchedEffect(state.showDownloads) { if (!state.showDownloads) state.downloadsOpenFolder = null }

    val playerHeaderRequest by PlayerHeaderRequest.pending
    LaunchedEffect(playerHeaderRequest) {
        val req = playerHeaderRequest ?: return@LaunchedEffect
        PlayerHeaderRequest.pending.value = null
        when (req) {
            PlayerHeaderAction.SEARCH -> state.isSearchActive = true
            PlayerHeaderAction.SORT -> state.showSortAndViewDialog = true
            PlayerHeaderAction.SETTINGS -> state.showSettingsSheetState.value = true
        }
    }

    SideEffect {
        viewModel?.homeSearchActive = state.isSearchActive
        viewModel?.homeSearchQuery = state.searchQuery
    }

    LaunchedEffect(MediaDetailState.plugin, MediaDetailState.provider) {
        val key = (MediaDetailState.provider?.value ?: "") + "|" + (MediaDetailState.plugin?.value ?: "")
        val vm = viewModel
        if (vm != null && vm.lastTitlePageKey == key) return@LaunchedEffect
        val before = vm?.lastTitlePageKey.orEmpty()
        val sameProvider = (MediaDetailState.provider?.value ?: "") == before.substringBefore('|')
        val titleOpened = MediaDetailState.plugin != null
        if (vm != null) vm.lastTitlePageKey = key
        if (titleOpened) {
            if (vm != null && sameProvider && vm.searchBeforeTitle == null && state.searchQuery.isNotBlank()) {
                vm.searchBeforeTitle = state.searchQuery
            }
            state.searchQuery = ""
            state.isSearchActive = false
        } else {
            val stash = vm?.searchBeforeTitle
            vm?.searchBeforeTitle = null
            if (stash != null && sameProvider && MediaDetailState.provider != null) {
                state.searchQuery = stash
                state.isSearchActive = true
            } else {
                state.searchQuery = ""
                state.isSearchActive = false
            }
        }
    }

    val pickedSuggestion = OnlineSearchBridge.picked
    LaunchedEffect(pickedSuggestion) {
        if (pickedSuggestion != null) {
            state.searchQuery = pickedSuggestion
            OnlineSearchBridge.picked = null
        }
    }
    LaunchedEffect(state.searchQuery) {
        if (state.searchQuery.isBlank()) OnlineSearchBridge.lastPicked = ""
    }

    LaunchedEffect(state.isSearchActive) {
        if (state.isSearchActive) {
            if (state.skipFocusOnce) {
                state.skipFocusOnce = false
            } else {
                var attempts = 0
                while (attempts < 8) {
                    withFrameNanos { }
                    val ok = try { state.searchFocusRequester.requestFocus(); true } catch (_: IllegalStateException) { false }
                    if (ok) break
                    attempts++
                    kotlinx.coroutines.delay(60L)
                }
            }
        }
    }

    LaunchedEffect(state.currentBottomTab) { viewModel?.lastBottomTabName = state.currentBottomTab.name }

    val shortcutTabReq by (viewModel?.shortcutTabRequest?.collectAsState() ?: remember { mutableStateOf(null) })
    LaunchedEffect(shortcutTabReq) {
        val req = shortcutTabReq ?: return@LaunchedEffect
        NavigationTab.values().firstOrNull { it.name == req }?.let { state.currentBottomTab = it }
        viewModel?.shortcutTabRequest?.value = null
    }
    val shortcutSearchReq by (viewModel?.shortcutSearchRequest?.collectAsState() ?: remember { mutableStateOf(false) })
    LaunchedEffect(shortcutSearchReq) {
        if (shortcutSearchReq) {
            state.isSearchActive = true
            viewModel?.shortcutSearchRequest?.value = false
        }
    }

    LaunchedEffect(state.isDownloadsBarTab) { if (state.isDownloadsBarTab) state.showDownloads = true }

    BackHandler(enabled = state.effectiveSelectedTab != NavigationTab.HOME && state.activeTabs.contains(NavigationTab.HOME)) {
        state.currentBottomTab = NavigationTab.HOME
    }

    LaunchedEffect(state.selectedMusicFolder) {
        viewModel?.restoreOnlineMusicFolder = state.selectedMusicFolder?.path == ONLINE_FOLDER_SENTINEL_PATH
        if (state.previousMusicFolder != null && state.selectedMusicFolder == null) {
            state.searchQuery = ""
            state.isSearchActive = false
        }
        state.previousMusicFolder = state.selectedMusicFolder
    }
    LaunchedEffect(state.selectedPlaylist?.id) { viewModel?.lastPlaylistId = state.selectedPlaylist?.id }

    LaunchedEffect(state.effectiveSelectedTab) {
        if (state.effectiveSelectedTab != NavigationTab.NETWORK) {
            state.showDownloads = false
            viewModel?.isDownloadsPageOpen = false
        }
    }
    BackHandler(
        enabled = state.effectiveSelectedTab == NavigationTab.NETWORK &&
            state.showDownloads &&
            (state.isDownloadsSelectionMode || !state.isDownloadsBarTab)
    ) {
        if (state.isDownloadsSelectionMode) {
            state.onDownloadsClearSelectionCallback?.invoke()
        } else {
            state.showDownloads = false
            state.searchQuery = ""
            state.isSearchActive = false
        }
    }
    BackHandler(enabled = state.effectiveSelectedTab == NavigationTab.MUSIC && state.selectedMusicFolder != null) {
        state.searchQuery = ""
        state.isSearchActive = false
        state.selectedMusicFolder = null
    }
    BackHandler(enabled = state.effectiveSelectedTab == NavigationTab.RECENTS && state.selectedRecentsFolder != null) {
        state.selectedRecentsFolder = null
    }
    BackHandler(enabled = state.effectiveSelectedTab == NavigationTab.PLAYLISTS && state.selectedPlaylist != null) {
        state.searchQuery = ""
        state.isSearchActive = false
        state.selectedPlaylist = null
    }

    LaunchedEffect(state.effectiveSelectedTab) {
        if (state.tabEffectFirstRun) { state.tabEffectFirstRun = false; return@LaunchedEffect }
        state.searchQuery = ""
        state.isSearchActive = false
        state.selectedMusicFolder = null
        state.selectedRecentsFolder = null
        state.selectedPlaylist = null
    }

    BackHandler(enabled = state.effectiveSelectedTab == NavigationTab.HOME && state.currentFolder != null) {
        state.searchQuery = ""
        state.isSearchActive = false
        state.popFolder()
    }
    BackHandler(enabled = state.effectiveSelectedTab == NavigationTab.HOME && state.isOnlineVideoOpen) {
        state.searchQuery = ""
        state.isSearchActive = false
        OnlineVideoFeedState.isOpen = false
    }
    BackHandler(
        enabled = state.renamingFolderId != null ||
            state.renamingVideoPath != null ||
            state.showDeleteConfirmDialog ||
            state.isHomeSelectionMode ||
            state.folderStack.isNotEmpty()
    ) {
        if (state.renamingFolderId != null || state.renamingVideoPath != null) {
            state.renamingFolderId = null
            state.renamingVideoPath = null
        } else if (state.showDeleteConfirmDialog) {
            state.showDeleteConfirmDialog = false
        } else if (state.isHomeSelectionMode) {
            state.clearSelection()
        } else {
            state.popFolder()
        }
    }

    val folderBackHapticView = LocalView.current
    val folderDepth = state.folderStack.size +
        (if (state.selectedMusicFolder != null) 1 else 0) +
        (if (state.selectedRecentsFolder != null) 1 else 0) +
        (if (state.selectedPlaylist != null) 1 else 0) +
        (if (state.isOnlineVideoOpen) 1 else 0)
    val previousFolderDepthState = remember { mutableStateOf(folderDepth) }
    LaunchedEffect(folderDepth) {
        if (folderDepth < previousFolderDepthState.value) AppHaptics.performClick(folderBackHapticView)
        previousFolderDepthState.value = folderDepth
    }

    DisposableEffect(context) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var debounceJob: kotlinx.coroutines.Job? = null
        var isObserverRegistered = false
        val contentObserver = object : android.database.ContentObserver(handler) {
            override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                super.onChange(selfChange, uri)
                debounceJob?.cancel()
                debounceJob = state.coroutineScope.launch {
                    kotlinx.coroutines.delay(600)
                    state.reloadFolders(false)
                }
            }
        }
        try {
            val videoExtUri = android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            context.contentResolver.registerContentObserver(videoExtUri, true, contentObserver)
            isObserverRegistered = true
        } catch (_: Throwable) {}

        onDispose {
            debounceJob?.cancel()
            if (isObserverRegistered) {
                try { context.contentResolver.unregisterContentObserver(contentObserver) } catch (_: Throwable) {}
            }
        }
    }

    DisposableEffect(context) {
        var mountDebounce: kotlinx.coroutines.Job? = null
        val mountReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: android.content.Intent?) {
                mountDebounce?.cancel()
                mountDebounce = state.coroutineScope.launch {
                    kotlinx.coroutines.delay(1500)
                    state.reloadFolders(false)
                }
            }
        }
        var mountReceiverRegistered = false
        try {
            val filter = android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_MEDIA_MOUNTED)
                addAction(android.content.Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(android.content.Intent.ACTION_MEDIA_EJECT)
                addAction(android.content.Intent.ACTION_MEDIA_REMOVED)
                addAction(android.content.Intent.ACTION_MEDIA_BAD_REMOVAL)
                addDataScheme("file")
            }
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                mountReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
            mountReceiverRegistered = true
        } catch (_: Throwable) {}

        onDispose {
            mountDebounce?.cancel()
            if (mountReceiverRegistered) {
                try { context.unregisterReceiver(mountReceiver) } catch (_: Throwable) {}
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val currentPerm = hasVideoPermission(context)
                state.hasPermission = currentPerm
                if (currentPerm) state.reloadFolders(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val refreshTrigger by viewModel?.mediaRefreshTrigger?.collectAsState() ?: remember { mutableStateOf(0L) }
    LaunchedEffect(refreshTrigger) {
        val currentPerm = hasVideoPermission(context)
        state.hasPermission = currentPerm
        if (currentPerm) state.reloadFolders(false)
    }

    LaunchedEffect(Unit) { state.reloadFolders(false) }

    LaunchedEffect(state.hasPermission) {
        if (state.hasPermission) state.reloadFolders(false)
    }

    LaunchedEffect(Unit) {
        FolderBlockListManager.init(context)
        PrivateVaultManager.init(context)
    }

    LaunchedEffect(
        lists.thumbnailPrefetchVideos,
        uiState.showVideoThumbnails,
        uiState.thumbnailStrategy,
        uiState.thumbnailQuality,
        uiState.thumbnailFallbackSecond,
        uiState.showNetworkThumbnails
    ) {
        if (uiState.showVideoThumbnails) {
            kotlinx.coroutines.yield()
            com.example.ui.components.ThumbnailPrefetcher.startPriority(
                context = context,
                videos = state.currentFolder?.videos.orEmpty(),
                strategy = uiState.thumbnailStrategy,
                quality = uiState.thumbnailQuality,
                allowNetwork = uiState.showNetworkThumbnails,
                fallbackSecond = uiState.thumbnailFallbackSecond
            )
            com.example.ui.components.ThumbnailPrefetcher.startLibrary(
                context = context,
                videos = lists.thumbnailPrefetchVideos,
                strategy = uiState.thumbnailStrategy,
                quality = uiState.thumbnailQuality,
                allowNetwork = uiState.showNetworkThumbnails,
                fallbackSecond = uiState.thumbnailFallbackSecond
            )
        }
    }

    LaunchedEffect(state.currentFolder?.id, lists.displayedVideos.size) {
        val folder = state.currentFolder ?: return@LaunchedEffect
        val needsEnrichment = folder.videos.any { it.framerate <= 0.0 }
        if (needsEnrichment) {
            withContext(Dispatchers.IO) {
                var modified = false
                val enrichedVideos = folder.videos.map { video ->
                    if (video.framerate <= 0.0) {
                        val meta = try {
                            MediaMetadataExtractor.extractMetadata(
                                filePath = video.path,
                                context = context,
                                uri = video.uri,
                                displayName = video.displayName,
                                sizeBytes = video.sizeBytes,
                                dateModified = video.dateModified
                            )
                        } catch (_: Throwable) { null }
                        if (meta != null && (meta.framerate > 0.0 || meta.effectiveSubtitleFormats.isNotEmpty())) {
                            modified = true
                            video.copy(
                                framerate = if (meta.framerate > 0.0) meta.framerate else video.framerate,
                                resolution = if (meta.resolution.isNotBlank()) meta.resolution else video.resolution,
                                durationMs = if (meta.durationMs > 0L) meta.durationMs else video.durationMs,
                                embeddedSubtitleFormats = meta.embeddedSubtitleFormats,
                                externalSubtitleFormats = meta.externalSubtitleFormats,
                                subtitleFormats = meta.effectiveSubtitleFormats,
                                hasSubtitles = meta.effectiveSubtitleFormats.isNotEmpty()
                            )
                        } else video
                    } else video
                }
                if (modified) {
                    withContext(Dispatchers.Main) {
                        val cur = state.currentFolder ?: return@withContext
                        val updated = cur.copy(videos = enrichedVideos)
                        val sIdx = state.folderStack.indexOfFirst { it.id == cur.id }
                        if (sIdx >= 0) state.folderStack[sIdx] = updated
                        val fIdx = state.videoFolders.indexOfFirst { it.id == cur.id }
                        if (fIdx >= 0) state.videoFolders[fIdx] = updated
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (viewModel != null) {
                viewModel.homeLibraryScrollIndex = state.libraryListState.firstVisibleItemIndex
                viewModel.homeLibraryScrollOffset = state.libraryListState.firstVisibleItemScrollOffset
                viewModel.homeFolderScrollFolderId = state.folderStack.lastOrNull()?.id
                viewModel.homeFolderListScrollIndex = state.folderContentListState.firstVisibleItemIndex
                viewModel.homeFolderListScrollOffset = state.folderContentListState.firstVisibleItemScrollOffset
                viewModel.homeFolderGridScrollIndex = state.folderContentGridState.firstVisibleItemIndex
                viewModel.homeFolderGridScrollOffset = state.folderContentGridState.firstVisibleItemScrollOffset
            }
        }
    }

    val lastPlayedGlideScope = rememberCoroutineScope()
    val lastPlayedGapPx = rememberLastPlayedGapPx()
    LaunchedEffect(
        uiState.autoScrollToLastPlayed,
        state.viewMode,
        state.currentFolder?.id,
        state.homeContentLayoutMode,
        lists.displayedVideos.size,
        lists.displayedSubFolders.size
    ) {
        if (!uiState.autoScrollToLastPlayed) return@LaunchedEffect
        val scrollKey = if (state.viewMode == ViewMode.FOLDER && state.currentFolder != null) {
            "video_folder_${state.currentFolder?.id}"
        } else {
            "video_library"
        }
        if (SessionAutoScrollTracker.hasScrolled(scrollKey)) return@LaunchedEffect
        kotlinx.coroutines.delay(260)

        val last = withContext(Dispatchers.Default) {
            val cur = state.currentFolder
            if (state.viewMode == ViewMode.FOLDER && cur != null) {
                PlaybackHistoryManager.getLastWatchedRecordInFolder(context, cur.path)
            } else {
                PlaybackHistoryManager.getLastWatchedRecord(context)
            }
        } ?: return@LaunchedEffect

        val matches = { it: VideoItem ->
            (last.path.isNotBlank() && it.path == last.path) ||
                (last.uriString.isNotBlank() && it.uri.toString() == last.uriString) ||
                (last.path.isBlank() && last.uriString.isBlank() && last.videoId > 0 && it.id == last.videoId)
        }

        if (state.viewMode == ViewMode.LIBRARY) {
            val index = lists.allLibraryVideos.indexOfFirst(matches)
            if (index < 0) return@LaunchedEffect
            SessionAutoScrollTracker.markScrolled(scrollKey)
            viewModel?.homeAutoScrolledKey = scrollKey
            withFrameNanos { }
            lastPlayedGlideScope.launch { state.libraryListState.smoothRevealLastPlayed(index, lastPlayedGapPx) }
        } else if (state.viewMode == ViewMode.FOLDER && state.currentFolder != null) {
            val videoIndex = lists.displayedVideos.indexOfFirst(matches)
            if (videoIndex < 0) return@LaunchedEffect
            val foldersBlock = if (lists.displayedSubFolders.isNotEmpty()) 1 + lists.displayedSubFolders.size else 0
            val itemIndex = foldersBlock + 1 + videoIndex
            SessionAutoScrollTracker.markScrolled(scrollKey)
            viewModel?.homeAutoScrolledKey = scrollKey
            withFrameNanos { }
            if (state.homeContentLayoutMode == LayoutMode.GRID) {
                lastPlayedGlideScope.launch { state.folderContentGridState.smoothRevealLastPlayed(itemIndex, lastPlayedGapPx) }
            } else {
                lastPlayedGlideScope.launch { state.folderContentListState.smoothRevealLastPlayed(itemIndex, lastPlayedGapPx) }
            }
        }
    }
}
