package com.example.ui.screens


import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import com.example.util.NaturalOrderComparator
import com.example.util.MediaMetadataExtractor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.ui.components.LayoutMode
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.VisibleFields
import com.example.ui.state.UiState
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.AudioFileManager
import com.example.util.AudioLibraryCache
import com.example.util.CustomPlaylist
import com.example.util.PlaylistImportResult
import com.example.util.PlaylistImporter
import com.example.util.PlaylistManager
import com.example.util.VideoFileManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshots.SnapshotStateList

/**
 * Remembered Compose state holder, playlist import launchers, derived sort/filter lists & selection sync for [CustomPlaylistsTabContent].
 * Feature: Custom Playlists tab (`CustomPlaylistsTabContent`).
 * Entry point: `library/playlists/CustomPlaylistsTab.kt`.
 * Documented in: `brain/categories/library-playlists-history-vault.md`.
 */
@Stable
internal class CustomPlaylistsTabState(
    contextInitial: android.content.Context,
    scopeInitial: kotlinx.coroutines.CoroutineScope,
) {
    var context: android.content.Context = contextInitial
    var coroutineScope: kotlinx.coroutines.CoroutineScope = scopeInitial

    lateinit var uiState: UiState
    var isDark: Boolean by mutableStateOf(false)
    var allLibraryVideos: List<VideoItem> by mutableStateOf(emptyList())
    var searchQuery: String by mutableStateOf("")
    var layoutMode: LayoutMode by mutableStateOf(LayoutMode.LIST)
    var folderSortField: SortField by mutableStateOf(SortField.TITLE)
    var folderSortDirection: SortDirection by mutableStateOf(SortDirection.ASCENDING)
    var folderLayoutMode: LayoutMode by mutableStateOf(LayoutMode.LIST)
    lateinit var folderVisibleFields: VisibleFields
    var contentSortField: SortField by mutableStateOf(SortField.TITLE)
    var contentSortDirection: SortDirection by mutableStateOf(SortDirection.ASCENDING)
    lateinit var contentVisibleFields: VisibleFields
    var onSelectPlaylist: (CustomPlaylist?) -> Unit = {}
    var onPlayVideo: (VideoItem, List<VideoItem>) -> Unit = { _, _ -> }

    val playlists: SnapshotStateList<CustomPlaylist> = mutableStateListOf()
    var playlistsLoaded: Boolean by mutableStateOf(false)
    val allAudioTracks: SnapshotStateList<AudioTrackItem> = mutableStateListOf()

    var effectiveSelectedPlaylist: CustomPlaylist? by mutableStateOf(null)
    val selectedPlaylistIds: SnapshotStateList<String> = mutableStateListOf()
    val selectedVideoPaths: SnapshotStateList<String> = mutableStateListOf()
    var isReorderMode: Boolean by mutableStateOf(false)

    var filterTabState: MutableState<String> by mutableStateOf(mutableStateOf("All"))
    var filterTab: String
        get() = filterTabState.value
        set(value) { filterTabState.value = value }

    var marksVersion: Int by mutableStateOf(0)

    var revealedPathState: MutableState<String?> by mutableStateOf(mutableStateOf(null))
    var revealedPath: String?
        get() = revealedPathState.value
        set(value) { revealedPathState.value = value }

    var quickState: com.example.ui.components.SwipeActionState<PlaylistQuickTarget> by mutableStateOf(
        com.example.ui.components.SwipeActionState { it.path }
    )
    var quickTarget: PlaylistQuickTarget?
        get() = quickState.items.lastOrNull()
        set(value) { quickState.setValue(null, ::quickTarget, value) }

    var lastQuickTarget: PlaylistQuickTarget? by mutableStateOf(null)
    var quickDownload: com.example.ui.components.DownloadRequest? by mutableStateOf(null)
    var quickBatchDownload: List<com.example.ui.components.DownloadRequest>? by mutableStateOf(null)
    var quickPlaylistTargets: List<PlaylistQuickTarget> by mutableStateOf(emptyList())
    var quickLaterVersion: Int by mutableStateOf(0)

    var isPlaylistSelection: Boolean by mutableStateOf(false)
    var isVideoSelection: Boolean by mutableStateOf(false)
    var isDeleteInProgress: Boolean by mutableStateOf(false)
    var deleteProgressFraction: Float by mutableFloatStateOf(0f)
    var deleteItemName: String by mutableStateOf("")
    var deleteCompletedCount: Int by mutableStateOf(0)
    var deleteTotalCount: Int by mutableStateOf(0)
    var isSelectionMode: Boolean by mutableStateOf(false)

    var showRenameDialog: Boolean by mutableStateOf(false)
    var renamePlaylistName: String by mutableStateOf("")
    var renamePlaylistTargetId: String? by mutableStateOf(null)
    var showDeleteConfirmDialog: Boolean by mutableStateOf(false)
    var showMoveToPlaylistDialog: Boolean by mutableStateOf(false)
    var onlineSelectionBar: Boolean by mutableStateOf(false)

    var renamingPlaylistId: String? by mutableStateOf(null)
    var renamingVideoPath: String? by mutableStateOf(null)

    var showRenameVideoDialog: Boolean by mutableStateOf(false)
    var videoToRename: VideoItem? by mutableStateOf(null)
    var renameVideoNameText: String by mutableStateOf("")

    var selectedMediaTab: String by mutableStateOf("VIDEO")
    var playlistSheetStage: Int by mutableStateOf(0)
    var handledCreateRequest: Int by mutableStateOf(0)
    var isImportingPlaylist: Boolean by mutableStateOf(false)
    var importErrorMessage: String? by mutableStateOf(null)
    var importJob: Job? = null

    lateinit var m3uPickerLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>
    lateinit var archivePickerLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>

    var enrichedPlVideosMapState: MutableState<Map<String, VideoItem>> by mutableStateOf(mutableStateOf(emptyMap()))
    var enrichedPlVideosMap: Map<String, VideoItem>
        get() = enrichedPlVideosMapState.value
        set(value) { enrichedPlVideosMapState.value = value }

    var reorderedPathsState: MutableState<List<String>> by mutableStateOf(mutableStateOf(emptyList()))
    var reorderedPaths: List<String>
        get() = reorderedPathsState.value
        set(value) { reorderedPathsState.value = value }

    var sortedPlaylists: List<CustomPlaylist> by mutableStateOf(emptyList())
    var filteredPlaylists: List<CustomPlaylist> by mutableStateOf(emptyList())
    var plVideos: List<VideoItem> by mutableStateOf(emptyList())
    var plAudioTracks: List<AudioTrackItem> by mutableStateOf(emptyList())
    var displayPlVideos: List<VideoItem> by mutableStateOf(emptyList())
    var displayPlAudioTracks: List<AudioTrackItem> by mutableStateOf(emptyList())
    var isM3uFolder: Boolean by mutableStateOf(false)
    var isFavFolder: Boolean by mutableStateOf(false)
    var favSet: Set<String> by mutableStateOf(emptySet())
    var savedSet: Set<String> by mutableStateOf(emptySet())
    var tabKinds: List<String> by mutableStateOf(listOf("All"))
    var activeTabName: String by mutableStateOf("All")
    var activeTab: Int by mutableStateOf(0)
    var innerQuery: String by mutableStateOf("")
    var isFilteredView: Boolean by mutableStateOf(false)
    var shownVideos: List<VideoItem> by mutableStateOf(emptyList())
    var shownAudioTracks: List<AudioTrackItem> by mutableStateOf(emptyList())

    var primaryText: Color by mutableStateOf(Color.White)
    var secondaryText: Color by mutableStateOf(Color.Gray)
    var borderColor: Color by mutableStateOf(Color.Gray)

    fun setSelectedPl(pl: CustomPlaylist?) {
        onSelectPlaylist(pl)
    }

    fun toggleFavourite(pl: CustomPlaylist, path: String): Boolean {
        if (com.example.util.FavouritesFolder.isFavouritesId(pl.id)) {
            com.example.util.FavouritesFolder.removeEverywhere(context, playlists.toList(), pl.isAudio, path)
            marksVersion++
            setSelectedPl(com.example.util.FavouritesFolder.build(context, playlists.toList(), pl.isAudio))
            return false
        }
        return com.example.util.PlaylistMarkStore.toggle(context, com.example.util.PlaylistMarkStore.KIND_FAVOURITE, pl.id, path)
    }

    fun refreshPlaylists() {
        coroutineScope.launch(Dispatchers.IO) {
            val list = PlaylistManager.getPlaylists(context)
            withContext(Dispatchers.Main) {
                playlists.clear()
                playlists.addAll(list)
                playlistsLoaded = true
                marksVersion++
                val sel = effectiveSelectedPlaylist
                if (sel != null) {
                    val updated = if (com.example.util.FavouritesFolder.isFavouritesId(sel.id)) {
                        com.example.util.FavouritesFolder.build(context, list, sel.isAudio)
                    } else {
                        list.find { it.id == sel.id }
                    }
                    setSelectedPl(updated)
                }
            }
        }
    }

    fun runPlaylistImport(block: suspend () -> PlaylistImportResult) {
        if (isImportingPlaylist) return
        isImportingPlaylist = true
        importErrorMessage = null
        importJob = coroutineScope.launch {
            try {
                val result = try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    PlaylistImportResult.Failure(e.message ?: "Import failed")
                }
                when (result) {
                    is PlaylistImportResult.Success -> {
                        playlistSheetStage = 0
                        selectedMediaTab = if (result.playlist.isAudio) "AUDIO" else "VIDEO"
                        refreshPlaylists()
                        val count = result.itemCount
                        val msg = "Playlist \"${result.playlist.name}\" created with $count item${if (count != 1) "s" else ""}" +
                            (result.note?.let { " ($it)" } ?: "")
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                    is PlaylistImportResult.Failure -> importErrorMessage = result.message
                }
            } finally {
                isImportingPlaylist = false
                importJob = null
            }
        }
    }
}

@Composable
internal fun rememberCustomPlaylistsTabState(
    uiState: UiState,
    isDark: Boolean,
    allLibraryVideos: List<VideoItem>,
    searchQuery: String,
    layoutMode: LayoutMode,
    folderSortField: SortField,
    folderSortDirection: SortDirection,
    folderLayoutMode: LayoutMode,
    folderVisibleFields: VisibleFields,
    contentSortField: SortField,
    contentSortDirection: SortDirection,
    contentVisibleFields: VisibleFields,
    selectedPlaylist: CustomPlaylist?,
    onSelectPlaylist: (CustomPlaylist?) -> Unit,
    onPlaylistSelected: (Boolean) -> Unit,
    onSelectionModeChange: (Boolean) -> Unit,
    onSelectionDetailsChange: (
        count: Int,
        isFolder: Boolean,
        onClear: () -> Unit,
        onSelectAll: () -> Unit,
        onShare: () -> Unit
    ) -> Unit,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    createPlaylistRequest: Int,
): CustomPlaylistsTabState {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val state = remember {
        CustomPlaylistsTabState(context, coroutineScope).apply {
            selectedMediaTab = com.example.util.MediaSideMemory.get(context, com.example.util.MediaSideMemory.PLAYLISTS)
            handledCreateRequest = createPlaylistRequest
            val initial = runCatching { PlaylistManager.getPlaylists(context) }.getOrDefault(emptyList())
            playlists.addAll(initial)
            playlistsLoaded = true
        }
    }
    state.context = context
    state.coroutineScope = coroutineScope
    state.uiState = uiState
    state.isDark = isDark
    state.allLibraryVideos = allLibraryVideos
    state.searchQuery = searchQuery
    state.layoutMode = layoutMode
    state.folderSortField = folderSortField
    state.folderSortDirection = folderSortDirection
    state.folderLayoutMode = folderLayoutMode
    state.folderVisibleFields = folderVisibleFields
    state.contentSortField = contentSortField
    state.contentSortDirection = contentSortDirection
    state.contentVisibleFields = contentVisibleFields
    state.onSelectPlaylist = onSelectPlaylist
    state.onPlayVideo = onPlayVideo
    state.effectiveSelectedPlaylist = selectedPlaylist

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val tracks = AudioLibraryCache.getOrScanAudio(context, force = false)
            withContext(Dispatchers.Main) {
                state.allAudioTracks.clear()
                state.allAudioTracks.addAll(tracks)
            }
        }
    }

    state.filterTabState = remember(selectedPlaylist?.id) { mutableStateOf("All") }
    state.revealedPathState = remember(selectedPlaylist?.id) { mutableStateOf<String?>(null) }
    state.quickState = remember(selectedPlaylist?.id) { com.example.ui.components.SwipeActionState<PlaylistQuickTarget> { it.path } }
    if (state.quickTarget != null) state.lastQuickTarget = state.quickTarget

    val isPlaylistSelection = state.effectiveSelectedPlaylist == null && state.selectedPlaylistIds.isNotEmpty()
    val isVideoSelection = state.effectiveSelectedPlaylist != null && state.selectedVideoPaths.isNotEmpty()
    val isSelectionMode = isPlaylistSelection || isVideoSelection || state.isDeleteInProgress
    state.isPlaylistSelection = isPlaylistSelection
    state.isVideoSelection = isVideoSelection
    state.isSelectionMode = isSelectionMode
    state.onlineSelectionBar = isVideoSelection && !state.showDeleteConfirmDialog && !state.isDeleteInProgress &&
        state.selectedVideoPaths.all { com.example.util.isOnlineMediaPath(it) }

    LaunchedEffect(isSelectionMode) {
        onSelectionModeChange(isSelectionMode)
    }

    LaunchedEffect(state.selectedMediaTab) {
        com.example.util.MediaSideMemory.set(context, com.example.util.MediaSideMemory.PLAYLISTS, state.selectedMediaTab)
    }

    LaunchedEffect(createPlaylistRequest) {
        if (createPlaylistRequest != state.handledCreateRequest) {
            state.handledCreateRequest = createPlaylistRequest
            state.playlistSheetStage = 1
        }
    }

    LaunchedEffect(state.effectiveSelectedPlaylist) {
        onPlaylistSelected(state.effectiveSelectedPlaylist != null)
        state.selectedVideoPaths.clear()
        state.isReorderMode = false
    }

    LaunchedEffect(Unit) {
        state.refreshPlaylists()
    }

    state.m3uPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pickedUri ->
        if (pickedUri != null) {
            state.runPlaylistImport {
                PlaylistImporter.importFromLocalFile(context, pickedUri, mediaType = state.selectedMediaTab)
            }
        }
    }
    state.archivePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pickedUri ->
        if (pickedUri != null) {
            state.runPlaylistImport {
                PlaylistImporter.importFromArchiveFile(context, pickedUri)
            }
        }
    }

    val playlists = state.playlists
    val allAudioTracks = state.allAudioTracks
    val effectiveSelectedPlaylist = state.effectiveSelectedPlaylist
    val selectedPlaylistIds = state.selectedPlaylistIds
    val selectedVideoPaths = state.selectedVideoPaths
    val marksVersion = state.marksVersion
    val filterTab = state.filterTab
    val selectedMediaTab = state.selectedMediaTab

    val mediaFilteredPlaylists = remember(playlists.toList(), selectedMediaTab) {
        playlists.filter {
            if (selectedMediaTab == "AUDIO") it.isAudio else !it.isAudio
        }
    }

    val filteredPlaylists = remember(mediaFilteredPlaylists, searchQuery) {
        if (searchQuery.isBlank()) mediaFilteredPlaylists else {
            mediaFilteredPlaylists.filter { it.name.contains(searchQuery, ignoreCase = true) }
        }
    }

    val userSortedPlaylists = remember(filteredPlaylists, allLibraryVideos, allAudioTracks.toList(), folderSortField, folderSortDirection) {
        when (folderSortField) {
            SortField.TITLE -> if (folderSortDirection == SortDirection.ASCENDING) {
                filteredPlaylists.sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
            } else {
                filteredPlaylists.sortedWith { a, b -> NaturalOrderComparator.compare(b.name, a.name) }
            }
            SortField.DATE -> if (folderSortDirection == SortDirection.ASCENDING) {
                filteredPlaylists.sortedBy { it.createdAt }
            } else {
                filteredPlaylists.sortedByDescending { it.createdAt }
            }
            SortField.SIZE -> {
                val sizes = filteredPlaylists.associateWith { pl ->
                    if (pl.isAudio) pl.videoPaths.sumOf { path -> allAudioTracks.firstOrNull { it.path == path }?.sizeBytes ?: File(path).takeIf { it.exists() }?.length() ?: 0L }
                    else pl.videoPaths.sumOf { path -> allLibraryVideos.firstOrNull { it.path == path }?.sizeBytes ?: File(path).takeIf { it.exists() }?.length() ?: 0L }
                }
                if (folderSortDirection == SortDirection.ASCENDING) filteredPlaylists.sortedBy { sizes[it] ?: 0L }
                else filteredPlaylists.sortedByDescending { sizes[it] ?: 0L }
            }
            SortField.DURATION -> {
                val durations = filteredPlaylists.associateWith { pl ->
                    if (pl.isAudio) pl.videoPaths.sumOf { path -> allAudioTracks.firstOrNull { it.path == path }?.durationMs ?: 0L }
                    else pl.videoPaths.sumOf { path -> allLibraryVideos.firstOrNull { it.path == path }?.durationMs ?: 0L }
                }
                if (folderSortDirection == SortDirection.DESCENDING) filteredPlaylists.sortedByDescending { durations[it] ?: 0L }
                else filteredPlaylists.sortedBy { durations[it] ?: 0L }
            }
            SortField.COUNT -> filteredPlaylists
        }
    }

    // The Favourites folder (every item marked with a heart on this side) is always the first folder, whatever the sort order.
    val favouritesFolder = remember(playlists.toList(), marksVersion, selectedMediaTab) {
        com.example.util.FavouritesFolder.build(context, playlists, selectedMediaTab == "AUDIO")
    }
    val sortedPlaylists = remember(userSortedPlaylists, favouritesFolder, searchQuery) {
        val fav = favouritesFolder?.takeIf { searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true) }
        if (fav != null) listOf(fav) + userSortedPlaylists else userSortedPlaylists
    }

    val rawPlVideos = remember(effectiveSelectedPlaylist, allLibraryVideos) {
        if (effectiveSelectedPlaylist != null && !effectiveSelectedPlaylist.isAudio) {
            PlaylistManager.getVideosForPlaylist(effectiveSelectedPlaylist, allLibraryVideos)
        } else emptyList()
    }

    state.enrichedPlVideosMapState = remember(effectiveSelectedPlaylist?.id) { mutableStateOf<Map<String, VideoItem>>(emptyMap()) }

    val plVideos = remember(rawPlVideos, state.enrichedPlVideosMap) {
        if (state.enrichedPlVideosMap.isEmpty()) rawPlVideos
        else rawPlVideos.map { state.enrichedPlVideosMap[it.path] ?: it }
    }

    LaunchedEffect(effectiveSelectedPlaylist?.id, rawPlVideos.size) {
        // videos inside a ZIP / TAR are handled by the archive effect below (they are read from the archive, not from a file)
        val needsEnrichment = rawPlVideos.any { !it.isArchiveEntry && (it.framerate <= 0.0 || it.durationMs <= 0L) }
        if (needsEnrichment) {
            withContext(Dispatchers.IO) {
                rawPlVideos.forEach { video ->
                    if (!video.isArchiveEntry && (video.framerate <= 0.0 || video.durationMs <= 0L)) {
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
                        if (meta != null && (meta.framerate > 0.0 || meta.durationMs > 0L || meta.effectiveSubtitleFormats.isNotEmpty() || meta.resolution.isNotBlank())) {
                            val updated = video.copy(
                                framerate = if (meta.framerate > 0.0) meta.framerate else video.framerate,
                                resolution = if (meta.resolution.isNotBlank()) meta.resolution else video.resolution,
                                durationMs = if (meta.durationMs > 0L) meta.durationMs else video.durationMs,
                                embeddedSubtitleFormats = meta.embeddedSubtitleFormats,
                                externalSubtitleFormats = meta.externalSubtitleFormats,
                                subtitleFormats = meta.effectiveSubtitleFormats,
                                hasSubtitles = meta.effectiveSubtitleFormats.isNotEmpty()
                            )
                            withContext(Dispatchers.Main) {
                                state.enrichedPlVideosMap = state.enrichedPlVideosMap + (video.path to updated)
                            }
                        }
                    }
                }
            }
        }
    }

    // Videos inside a ZIP / TAR (a file on the phone or a link): read duration, resolution, fps and subtitle tracks of every
    // video from its media information (header) in the background. NO thumbnail picture is made for them (that would play /
    // decode the video and use a lot of internet). The work waits while a video is open / playing, so the video being watched
    // is the only one that uses the connection.
    LaunchedEffect(effectiveSelectedPlaylist?.id, rawPlVideos.size) {
        val archiveVideos = rawPlVideos.filter { it.isArchiveEntry }
        if (archiveVideos.isEmpty()) return@LaunchedEffect
        val queue = java.util.concurrent.ConcurrentLinkedQueue(archiveVideos)
        val workers = if (com.example.util.archive.ArchiveProbe.isRemote(context, archiveVideos.first().path)) 2 else 3
        kotlinx.coroutines.coroutineScope {
            repeat(workers) {
                launch(Dispatchers.IO) {
                    while (true) {
                        val video = queue.poll() ?: break
                        while (com.example.ui.components.ThumbnailPrefetcher.isPaused) kotlinx.coroutines.delay(500L)

                        // 1. duration / resolution / fps / subtitle formats (only for videos not looked at yet)
                        val entry = com.example.util.archive.ArchiveStore.entryFor(context, video.path)
                        if (entry != null && !entry.metaProbed && com.example.util.archive.ArchiveProbe.shouldTry("meta|${video.path}")) {
                            val meta = try {
                                com.example.util.archive.ArchiveProbe.probe(context, video.path, video.displayName)
                            } catch (_: Throwable) { null }
                            if (meta != null && (meta.durationMs > 0L || meta.width > 0)) {
                                val updated = video.copy(
                                    durationMs = if (meta.durationMs > 0L) meta.durationMs else video.durationMs,
                                    resolution = if (meta.resolution.isNotBlank()) meta.resolution else video.resolution,
                                    framerate = if (meta.framerate > 0.0) meta.framerate else video.framerate,
                                    embeddedSubtitleFormats = meta.embeddedSubtitleFormats,
                                    subtitleFormats = meta.effectiveSubtitleFormats,
                                    hasSubtitles = meta.effectiveSubtitleFormats.isNotEmpty()
                                )
                                withContext(Dispatchers.Main) {
                                    state.enrichedPlVideosMap = state.enrichedPlVideosMap + (video.path to updated)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val plAudioTracks = remember(effectiveSelectedPlaylist, allAudioTracks.toList()) {
        if (effectiveSelectedPlaylist != null && effectiveSelectedPlaylist.isAudio) {
            val trackMap = allAudioTracks.associateBy { it.path }
            val cachedMap = com.example.util.AudioLibraryCache.getCachedTracks()?.associateBy { it.path } ?: emptyMap()
            effectiveSelectedPlaylist.videoPaths.mapNotNull { path ->
                trackMap[path] ?: cachedMap[path] ?: com.example.util.OnlineTrackMetadataCache.getTrack(context, path) ?: run {
                    if (path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)) {
                        val videoUrl = path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                        val cachedOnline = com.example.util.OnlineTrackMetadataCache.getTrack(context, videoUrl)
                        if (cachedOnline != null) cachedOnline else {
                            val meta = com.example.util.OnlineMusicService.getCachedAudioMeta(videoUrl)
                            AudioTrackItem(
                                id = -(kotlin.math.abs(videoUrl.hashCode().toLong())),
                                uri = android.net.Uri.EMPTY,
                                title = meta?.first ?: "Online Track",
                                artist = meta?.second ?: "Online Music",
                                album = "Online Playlist",
                                durationMs = 0L,
                                path = path,
                                sizeBytes = 0L,
                                format = "STREAM",
                                audioType = "Stereo",
                                dateModified = System.currentTimeMillis()
                            )
                        }
                    } else {
                        val f = File(path)
                        if (!f.exists()) null else AudioTrackItem(
                            id = f.absolutePath.hashCode().toLong(),
                            uri = android.net.Uri.fromFile(f),
                            title = f.nameWithoutExtension,
                            artist = "Unknown Artist",
                            album = "Unknown Album",
                            durationMs = 0L,
                            path = f.absolutePath,
                            sizeBytes = f.length(),
                            format = f.extension.uppercase(),
                            dateModified = f.lastModified() / 1000L
                        )
                    }
                }
            }
        } else emptyList()
    }

    val sortedPlVideos = remember(plVideos, contentSortField, contentSortDirection) {
        when (contentSortField) {
            SortField.TITLE -> if (contentSortDirection == SortDirection.ASCENDING) {
                plVideos.sortedWith { a, b -> NaturalOrderComparator.compare(a.displayName, b.displayName) }
            } else {
                plVideos.sortedWith { a, b -> NaturalOrderComparator.compare(b.displayName, a.displayName) }
            }
            SortField.DATE -> if (contentSortDirection == SortDirection.ASCENDING) {
                plVideos.sortedBy { it.dateModified }
            } else {
                plVideos.sortedByDescending { it.dateModified }
            }
            SortField.SIZE -> if (contentSortDirection == SortDirection.ASCENDING) plVideos.sortedBy { it.sizeBytes } else plVideos.sortedByDescending { it.sizeBytes }
            SortField.DURATION -> if (contentSortDirection == SortDirection.DESCENDING) plVideos.sortedByDescending { it.durationMs } else plVideos.sortedBy { it.durationMs }
            SortField.COUNT -> plVideos
        }
    }

    val sortedPlAudioTracks = remember(plAudioTracks, contentSortField, contentSortDirection) {
        when (contentSortField) {
            SortField.TITLE -> if (contentSortDirection == SortDirection.ASCENDING) {
                plAudioTracks.sortedWith { a, b -> NaturalOrderComparator.compare(a.title, b.title) }
            } else {
                plAudioTracks.sortedWith { a, b -> NaturalOrderComparator.compare(b.title, a.title) }
            }
            SortField.DATE -> if (contentSortDirection == SortDirection.ASCENDING) {
                plAudioTracks.sortedBy { it.dateModified }
            } else {
                plAudioTracks.sortedByDescending { it.dateModified }
            }
            SortField.SIZE -> if (contentSortDirection == SortDirection.ASCENDING) plAudioTracks.sortedBy { it.sizeBytes } else plAudioTracks.sortedByDescending { it.sizeBytes }
            SortField.DURATION -> if (contentSortDirection == SortDirection.DESCENDING) plAudioTracks.sortedByDescending { it.durationMs } else plAudioTracks.sortedBy { it.durationMs }
            SortField.COUNT -> plAudioTracks
        }
    }

    state.reorderedPathsState = remember(effectiveSelectedPlaylist?.id, effectiveSelectedPlaylist?.videoPaths, contentSortField, contentSortDirection) {
        val basePaths = if (effectiveSelectedPlaylist?.isAudio == true) {
            sortedPlAudioTracks.map { it.path }
        } else {
            sortedPlVideos.map { it.path }
        }
        mutableStateOf(basePaths.ifEmpty { effectiveSelectedPlaylist?.videoPaths ?: emptyList() })
    }
    val displayPlVideos = remember(state.reorderedPaths, plVideos) {
        val map = plVideos.associateBy { it.path }
        state.reorderedPaths.mapNotNull { map[it] }
    }
    val displayPlAudioTracks = remember(state.reorderedPaths, plAudioTracks) {
        val map = plAudioTracks.associateBy { it.path }
        state.reorderedPaths.mapNotNull { map[it] }
    }

    // M3U / IPTV folder = Saved + Favourite marks; every other folder = Favourite only.
    val isM3uFolder = remember(effectiveSelectedPlaylist?.id, effectiveSelectedPlaylist?.videoPaths) {
        com.example.util.StreamEntryStore.attach(context)
        effectiveSelectedPlaylist?.let { pl0 ->
            !pl0.isAudio && pl0.videoPaths.any { com.example.util.StreamEntryStore.get(it) != null }
        } == true
    }
    val isFavFolder = com.example.util.FavouritesFolder.isFavouritesId(effectiveSelectedPlaylist?.id)
    val favSet = remember(effectiveSelectedPlaylist?.id, effectiveSelectedPlaylist?.videoPaths, marksVersion) {
        effectiveSelectedPlaylist?.let {
            // inside the Favourites folder every item is a favourite
            if (isFavFolder) it.videoPaths.toSet()
            else com.example.util.PlaylistMarkStore.paths(context, com.example.util.PlaylistMarkStore.KIND_FAVOURITE, it.id)
        } ?: emptySet()
    }
    val savedSet = remember(effectiveSelectedPlaylist?.id, marksVersion) {
        effectiveSelectedPlaylist?.let { com.example.util.PlaylistMarkStore.paths(context, com.example.util.PlaylistMarkStore.KIND_SAVED, it.id) } ?: emptySet()
    }
    // Only "All" is shown until something is marked; "Saved" / "Favourite" appear as soon as they have items.
    val tabKinds = buildList {
        add("All")
        if (isM3uFolder && savedSet.isNotEmpty()) add("Saved")
        if (favSet.isNotEmpty() && !isFavFolder) add("Favourite")
    }
    val activeTabName = if (filterTab in tabKinds) filterTab else "All"
    val activeTab = tabKinds.indexOf(activeTabName).coerceAtLeast(0)
    val innerQuery = searchQuery.trim()
    val isFilteredView = activeTabName != "All" || innerQuery.isNotEmpty()
    val shownVideos = remember(displayPlVideos, activeTabName, favSet, savedSet, innerQuery) {
        displayPlVideos.filter { v ->
            val tabOk = when (activeTabName) {
                "Saved" -> v.path in savedSet
                "Favourite" -> v.path in favSet
                else -> true
            }
            tabOk && (innerQuery.isEmpty() ||
                v.displayName.contains(innerQuery, ignoreCase = true) ||
                (v.channelName?.contains(innerQuery, ignoreCase = true) == true))
        }
    }
    val shownAudioTracks = remember(displayPlAudioTracks, activeTabName, favSet, innerQuery) {
        displayPlAudioTracks.filter { t ->
            val tabOk = if (activeTabName == "Favourite") t.path in favSet else true
            tabOk && (innerQuery.isEmpty() ||
                t.title.contains(innerQuery, ignoreCase = true) ||
                t.artist.contains(innerQuery, ignoreCase = true) ||
                t.album.contains(innerQuery, ignoreCase = true))
        }
    }

    // Sync selection details to top SelectionTopBar in HomeScreen
    LaunchedEffect(
        isPlaylistSelection,
        isVideoSelection,
        selectedPlaylistIds.size,
        selectedVideoPaths.size,
        sortedPlaylists,
        plVideos
    ) {
        if (isPlaylistSelection) {
            val count = selectedPlaylistIds.size
            val allIds = sortedPlaylists.map { it.id }.filterNot { com.example.util.FavouritesFolder.isFavouritesId(it) }
            val allSelected = count == allIds.size && allIds.isNotEmpty()
            onSelectionDetailsChange(
                count,
                true, // isFolder
                { selectedPlaylistIds.clear() },
                {
                    if (allSelected) {
                        selectedPlaylistIds.clear()
                    } else {
                        selectedPlaylistIds.clear()
                        selectedPlaylistIds.addAll(allIds)
                    }
                },
                {
                    val selectedPls = playlists.filter { selectedPlaylistIds.contains(it.id) }
                    val selectedAudio = selectedPls.filter { it.isAudio }
                        .flatMap { pl ->
                            pl.videoPaths.mapNotNull { path ->
                                allAudioTracks.find { it.path == path } ?: if (path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)) {
                                    val videoUrl = path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                                    AudioTrackItem(
                                        id = -(kotlin.math.abs(videoUrl.hashCode().toLong())),
                                        uri = android.net.Uri.EMPTY,
                                        title = "Online Track",
                                        artist = "Online Music",
                                        album = pl.name,
                                        durationMs = 0L,
                                        path = path,
                                        sizeBytes = 0L,
                                        format = "STREAM"
                                    )
                                } else null
                            }
                        }
                        .distinctBy { it.path }
                    val selectedVideos = selectedPls.filter { !it.isAudio }
                        .flatMap { PlaylistManager.getVideosForPlaylist(it, allLibraryVideos) }
                        .distinctBy { it.path }
                    if (selectedAudio.isNotEmpty()) {
                        AudioFileManager.shareAudio(context, selectedAudio)
                        selectedPlaylistIds.clear()
                    } else if (selectedVideos.isNotEmpty()) {
                        VideoFileManager.shareVideos(context, selectedVideos)
                        selectedPlaylistIds.clear()
                    } else {
                        Toast.makeText(context, "Selected playlists have no available media", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        } else if (isVideoSelection) {
            val count = selectedVideoPaths.size
            val allPaths = if (effectiveSelectedPlaylist?.isAudio == true) plAudioTracks.map { it.path } else plVideos.map { it.path }
            val allSelected = count == allPaths.size && allPaths.isNotEmpty()
            onSelectionDetailsChange(
                count,
                false,
                {
                    selectedVideoPaths.clear()
                    state.isReorderMode = false
                },
                {
                    if (allSelected) {
                        selectedVideoPaths.clear()
                        state.isReorderMode = false
                    } else {
                        selectedVideoPaths.clear()
                        selectedVideoPaths.addAll(allPaths)
                    }
                },
                {
                    if (selectedVideoPaths.isNotEmpty() && selectedVideoPaths.all { com.example.util.isOnlineMediaPath(it) }) {
                        val picks = if (effectiveSelectedPlaylist?.isAudio == true)
                            plAudioTracks.filter { selectedVideoPaths.contains(it.path) }.map { quickTargetForAudio(it).result }
                        else plVideos.filter { selectedVideoPaths.contains(it.path) }.map { quickTargetForVideo(it).result }
                        com.example.ui.components.shareOnlineLinks(context, picks.map { it.title to it.videoUrl })
                        selectedVideoPaths.clear()
                        state.isReorderMode = false
                    } else if (effectiveSelectedPlaylist?.isAudio == true) {
                        val selectedAudio = plAudioTracks.filter { selectedVideoPaths.contains(it.path) }
                        if (selectedAudio.isNotEmpty()) {
                            AudioFileManager.shareAudio(context, selectedAudio)
                            selectedVideoPaths.clear()
                            state.isReorderMode = false
                        } else Toast.makeText(context, "No audio to share", Toast.LENGTH_SHORT).show()
                    } else {
                        val selectedVideosList = plVideos.filter { selectedVideoPaths.contains(it.path) }
                        if (selectedVideosList.isNotEmpty()) {
                            VideoFileManager.shareVideos(context, selectedVideosList)
                            selectedVideoPaths.clear()
                            state.isReorderMode = false
                        } else Toast.makeText(context, "No videos to share", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        } else {
            onSelectionDetailsChange(0, false, {}, {}, {})
        }
    }

    // Android back button handling
    BackHandler(enabled = state.showDeleteConfirmDialog || isSelectionMode || state.isReorderMode || state.quickState.size > 0 || effectiveSelectedPlaylist != null) {
        when {
            state.showDeleteConfirmDialog -> state.showDeleteConfirmDialog = false
            state.quickState.size > 0 && !isSelectionMode -> state.quickState.clear()
            isVideoSelection -> { selectedVideoPaths.clear(); state.isReorderMode = false }
            isPlaylistSelection -> selectedPlaylistIds.clear()
            state.isReorderMode -> state.isReorderMode = false
            effectiveSelectedPlaylist != null -> state.setSelectedPl(null)
        }
    }


    state.sortedPlaylists = sortedPlaylists
    state.filteredPlaylists = filteredPlaylists
    state.plVideos = plVideos
    state.plAudioTracks = plAudioTracks
    state.displayPlVideos = displayPlVideos
    state.displayPlAudioTracks = displayPlAudioTracks
    state.isM3uFolder = isM3uFolder
    state.isFavFolder = isFavFolder
    state.favSet = favSet
    state.savedSet = savedSet
    state.tabKinds = tabKinds
    state.activeTabName = activeTabName
    state.activeTab = activeTab
    state.innerQuery = innerQuery
    state.isFilteredView = isFilteredView
    state.shownVideos = shownVideos
    state.shownAudioTracks = shownAudioTracks
    state.primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    state.secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    state.borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    return state
}
