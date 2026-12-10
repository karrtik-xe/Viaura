package com.example.ui.screens

import com.example.ui.components.cardSurface
import com.example.ui.components.selectionFrame
import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentMid
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.example.util.NaturalOrderComparator
import com.example.util.MediaMetadataExtractor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import com.example.R
import com.example.ui.components.AddArchivePlaylistSheet
import com.example.ui.components.AddPlaylistFromUrlSheet
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.liquidGlassToolbarOr
import com.example.ui.components.toOnlineVideoItem
import com.example.ui.components.BottomMoveCopyProgressBar
import com.example.ui.components.CreateEmptyPlaylistSheet
import com.example.ui.components.ExpressiveConnectedTabBar
import com.example.ui.components.ExpressiveIconBadge
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.PlaylistOptionsSheet
import com.example.ui.components.SegmentPosition
import com.example.ui.components.bounceClick
import com.example.ui.components.expressiveListSpacing
import com.example.ui.components.liquidGlassEdge
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.rememberSegmentShape
import com.example.ui.components.segmentPositionFor
import com.example.ui.components.FolderGlyphType
import com.example.ui.components.InlineRenameField
import com.example.ui.components.LayoutMode
import com.example.ui.components.ModernFolderIcon
import androidx.compose.ui.text.style.TextAlign
import com.example.ui.components.PlaylistFilterTabs
import com.example.ui.components.glideToItem
import com.example.ui.components.smoothRevealLastPlayed
import com.example.ui.components.PlaylistRevealSwipe
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.StyledIcon
import com.example.ui.components.VideoItemCard
import com.example.ui.components.ViewMode
import com.example.ui.components.VisibleFields
import com.example.ui.state.UiState
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.AudioFileManager
import com.example.util.AudioLibraryCache
import com.example.util.CustomPlaylist
import com.example.util.PlaylistImportResult
import com.example.util.PlaylistImporter
import com.example.util.PlaylistManager
import com.example.util.VideoFileManager
import com.example.player.AudioPlaybackManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val playlists = remember { mutableStateListOf<CustomPlaylist>() }
    val allAudioTracks = remember { mutableStateListOf<AudioTrackItem>() }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val tracks = AudioLibraryCache.getOrScanAudio(context, force = false)
            withContext(Dispatchers.Main) {
                allAudioTracks.clear()
                allAudioTracks.addAll(tracks)
            }
        }
    }

    // Direct sync with hoisted state
    val effectiveSelectedPlaylist = selectedPlaylist

    fun setSelectedPl(pl: CustomPlaylist?) {
        onSelectPlaylist(pl)
    }

    // Selection States for Playlists (Root) and Videos (Inside Playlist)
    val selectedPlaylistIds = remember { mutableStateListOf<String>() }
    val selectedVideoPaths = remember { mutableStateListOf<String>() }
    var isReorderMode by remember { mutableStateOf(false) }
    // Folder tabs (All / Saved / Favourite) + heart/bookmark marks of the open playlist
    var filterTab by remember(selectedPlaylist?.id) { mutableStateOf("All") }
    var marksVersion by remember { mutableStateOf(0) }
    var revealedPath by remember(selectedPlaylist?.id) { mutableStateOf<String?>(null) }

    /** Heart of one item. Inside the Favourites folder it takes the item out of Favourites (every playlist that has it marked). */
    fun toggleFavourite(pl: CustomPlaylist, path: String): Boolean {
        if (com.example.util.FavouritesFolder.isFavouritesId(pl.id)) {
            com.example.util.FavouritesFolder.removeEverywhere(context, playlists.toList(), pl.isAudio, path)
            marksVersion++
            setSelectedPl(com.example.util.FavouritesFolder.build(context, playlists.toList(), pl.isAudio))
            return false
        }
        return com.example.util.PlaylistMarkStore.toggle(context, com.example.util.PlaylistMarkStore.KIND_FAVOURITE, pl.id, path)
    }

    // Online folders: right-to-left swipe shows the online quick-action bar (same as Online Video / Online Music lists)
    // Swipe selection: every card swiped while the toolbar is open is added (swiping it again removes it), exactly like
    // the Online Video / Online Music lists, so play next / playlist / download / share work on all of them at once.
    val quickState = remember(selectedPlaylist?.id) { com.example.ui.components.SwipeActionState<PlaylistQuickTarget> { it.path } }
    var quickTarget by quickState
    var lastQuickTarget by remember { mutableStateOf<PlaylistQuickTarget?>(null) }
    if (quickTarget != null) lastQuickTarget = quickTarget
    var quickDownload by remember { mutableStateOf<com.example.ui.components.DownloadRequest?>(null) }
    var quickBatchDownload by remember { mutableStateOf<List<com.example.ui.components.DownloadRequest>?>(null) }
    var quickPlaylistTargets by remember { mutableStateOf<List<PlaylistQuickTarget>>(emptyList()) }
    var quickLaterVersion by remember { mutableStateOf(0) }

    val isPlaylistSelection = effectiveSelectedPlaylist == null && selectedPlaylistIds.isNotEmpty()
    val isVideoSelection = effectiveSelectedPlaylist != null && selectedVideoPaths.isNotEmpty()
    var isDeleteInProgress by remember { mutableStateOf(false) }
    var deleteProgressFraction by remember { mutableStateOf(0f) }
    var deleteItemName by remember { mutableStateOf("") }
    var deleteCompletedCount by remember { mutableStateOf(0) }
    var deleteTotalCount by remember { mutableStateOf(0) }

    val isSelectionMode = isPlaylistSelection || isVideoSelection || isDeleteInProgress

    // Reorder Mode for playlist videos

    LaunchedEffect(isSelectionMode) {
        onSelectionModeChange(isSelectionMode)
    }

    var showRenameDialog by remember { mutableStateOf(false) }
    var renamePlaylistName by remember { mutableStateOf("") }
    var renamePlaylistTargetId by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    // "Move" inside a playlist folder: opens the same playlist picker the Home screen uses (never a file tree)
    var showMoveToPlaylistDialog by remember { mutableStateOf(false) }
    // Online items selected (long press) in a playlist: the same long online toolbar as the Online lists is shown
    val onlineSelectionBar = isVideoSelection && !showDeleteConfirmDialog && !isDeleteInProgress &&
        selectedVideoPaths.all { com.example.util.isOnlineMediaPath(it) }

    // Inline Rename States
    var renamingPlaylistId by remember { mutableStateOf<String?>(null) }
    var renamingVideoPath by remember { mutableStateOf<String?>(null) }

    // Video Rename Dialog State
    var showRenameVideoDialog by remember { mutableStateOf(false) }
    var videoToRename by remember { mutableStateOf<VideoItem?>(null) }
    var renameVideoNameText by remember { mutableStateOf("") }

    // Media Playlist Filter Tab: "VIDEO" | "AUDIO" (Video is primary/default)
    var selectedMediaTab by remember { mutableStateOf(com.example.util.MediaSideMemory.get(context, com.example.util.MediaSideMemory.PLAYLISTS)) }
    LaunchedEffect(selectedMediaTab) {
        com.example.util.MediaSideMemory.set(context, com.example.util.MediaSideMemory.PLAYLISTS, selectedMediaTab)
    }

    // ---- floating "+ Create Playlist" flow: options sheet -> empty-name sheet / URL-or-file import sheet ----
    // 0 = closed, 1 = options, 2 = create empty, 3 = add from URL / local file, 4 = add ZIP archive (link / file)
    var playlistSheetStage by remember { mutableStateOf(0) }
    var handledCreateRequest by remember { mutableStateOf(createPlaylistRequest) }
    LaunchedEffect(createPlaylistRequest) {
        // only a NEW tap opens the sheet (re-entering the tab must not re-open it)
        if (createPlaylistRequest != handledCreateRequest) {
            handledCreateRequest = createPlaylistRequest
            playlistSheetStage = 1
        }
    }
    var isImportingPlaylist by remember { mutableStateOf(false) }
    var importErrorMessage by remember { mutableStateOf<String?>(null) }
    var importJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(effectiveSelectedPlaylist) {
        onPlaylistSelected(effectiveSelectedPlaylist != null)
        selectedVideoPaths.clear()
        isReorderMode = false
    }

    fun refreshPlaylists() {
        coroutineScope.launch(Dispatchers.IO) {
            val list = PlaylistManager.getPlaylists(context)
            withContext(Dispatchers.Main) {
                playlists.clear()
                playlists.addAll(list)
                marksVersion++
                if (effectiveSelectedPlaylist != null) {
                    val updated = if (com.example.util.FavouritesFolder.isFavouritesId(effectiveSelectedPlaylist.id)) {
                        com.example.util.FavouritesFolder.build(context, list, effectiveSelectedPlaylist.isAudio)
                    } else {
                        list.find { it.id == effectiveSelectedPlaylist.id }
                    }
                    setSelectedPl(updated)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshPlaylists()
    }

    /**
     * Runs one import (URL / YouTube / local file) off the main thread. Only one import can run at a time, so
     * double taps or closing and re-opening the sheet can never create the same playlist twice.
     */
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
                        // Imported playlists stay in the media tab the user was working in.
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

    // Android's system file picker (Storage Access Framework). The file is read right away from the returned URI.
    val m3uPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pickedUri ->
        if (pickedUri != null) {
            runPlaylistImport {
                PlaylistImporter.importFromLocalFile(context, pickedUri, mediaType = selectedMediaTab)
            }
        }
    }

    // ZIP / TAR file from the phone: only its file list is read, the file is neither copied nor extracted
    val archivePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pickedUri ->
        if (pickedUri != null) {
            runPlaylistImport {
                PlaylistImporter.importFromArchiveFile(context, pickedUri)
            }
        }
    }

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

    var enrichedPlVideosMap by remember(effectiveSelectedPlaylist?.id) { mutableStateOf<Map<String, VideoItem>>(emptyMap()) }

    val plVideos = remember(rawPlVideos, enrichedPlVideosMap) {
        if (enrichedPlVideosMap.isEmpty()) rawPlVideos
        else rawPlVideos.map { enrichedPlVideosMap[it.path] ?: it }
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
                                enrichedPlVideosMap = enrichedPlVideosMap + (video.path to updated)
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
                                    enrichedPlVideosMap = enrichedPlVideosMap + (video.path to updated)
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

    var reorderedPaths by remember(effectiveSelectedPlaylist?.id, effectiveSelectedPlaylist?.videoPaths, contentSortField, contentSortDirection) {
        val basePaths = if (effectiveSelectedPlaylist?.isAudio == true) {
            sortedPlAudioTracks.map { it.path }
        } else {
            sortedPlVideos.map { it.path }
        }
        mutableStateOf(basePaths.ifEmpty { effectiveSelectedPlaylist?.videoPaths ?: emptyList() })
    }
    val displayPlVideos = remember(reorderedPaths, plVideos) {
        val map = plVideos.associateBy { it.path }
        reorderedPaths.mapNotNull { map[it] }
    }
    val displayPlAudioTracks = remember(reorderedPaths, plAudioTracks) {
        val map = plAudioTracks.associateBy { it.path }
        reorderedPaths.mapNotNull { map[it] }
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
                    isReorderMode = false
                },
                {
                    if (allSelected) {
                        selectedVideoPaths.clear()
                        isReorderMode = false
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
                        isReorderMode = false
                    } else if (effectiveSelectedPlaylist?.isAudio == true) {
                        val selectedAudio = plAudioTracks.filter { selectedVideoPaths.contains(it.path) }
                        if (selectedAudio.isNotEmpty()) {
                            AudioFileManager.shareAudio(context, selectedAudio)
                            selectedVideoPaths.clear()
                            isReorderMode = false
                        } else Toast.makeText(context, "No audio to share", Toast.LENGTH_SHORT).show()
                    } else {
                        val selectedVideosList = plVideos.filter { selectedVideoPaths.contains(it.path) }
                        if (selectedVideosList.isNotEmpty()) {
                            VideoFileManager.shareVideos(context, selectedVideosList)
                            selectedVideoPaths.clear()
                            isReorderMode = false
                        } else Toast.makeText(context, "No videos to share", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        } else {
            onSelectionDetailsChange(0, false, {}, {}, {})
        }
    }

    // Android back button handling
    BackHandler(enabled = showDeleteConfirmDialog || isSelectionMode || isReorderMode || quickState.size > 0 || effectiveSelectedPlaylist != null) {
        when {
            showDeleteConfirmDialog -> showDeleteConfirmDialog = false
            quickState.size > 0 && !isSelectionMode -> quickState.clear()
            isVideoSelection -> { selectedVideoPaths.clear(); isReorderMode = false }
            isPlaylistSelection -> selectedPlaylistIds.clear()
            isReorderMode -> isReorderMode = false
            effectiveSelectedPlaylist != null -> setSelectedPl(null)
        }
    }

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    Box(modifier = modifier.fillMaxSize()) {
        if (effectiveSelectedPlaylist != null) {
            // ==========================================
            // PLAYLIST DETAIL VIEW (Inside Playlist)
            // ==========================================
            val pl = effectiveSelectedPlaylist

            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                // Media Items in Playlist — reuse the exact Home/Audio list cards so every
                // configured field (thumbnail, extension/format, size, resolution, fps,
                // subtitles, audio type, date, path, duration and progress) stays consistent.
                val isAudioPlaylist = pl.isAudio
                val playlistItems = if (isAudioPlaylist) displayPlAudioTracks else displayPlVideos
                if (playlistItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            StyledIcon(
                                imageVector = if (isAudioPlaylist) Icons.Filled.MusicNote else Icons.Outlined.PlaylistAdd,
                                contentDescription = null,
                                tint = secondaryText.copy(alpha = 0.5f),
                                modifier = Modifier.size(54.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "This playlist is empty",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isAudioPlaylist) "Add audio tracks from Music & Audio" else "Add videos from your library",
                                fontSize = 12.sp,
                                color = secondaryText
                            )
                        }
                    }
                } else {
                    PlaylistFilterTabs(
                        tabs = tabKinds,
                        selectedIndex = activeTab,
                        isDark = isDark,
                        onSelect = { i -> filterTab = tabKinds.getOrElse(i) { "All" }; revealedPath = null },
                        modifier = Modifier.padding(horizontal = 4.dp).padding(bottom = 8.dp)
                    )
                    val detailListState = rememberLazyListState()
                    val lastPlayedGlideScope = androidx.compose.runtime.rememberCoroutineScope()
                    val lastPlayedGapPx = com.example.ui.components.rememberLastPlayedGapPx()

                        // Coming back from the player or re-opening a playlist: glides once per app session to the last played item.
                        LaunchedEffect(pl.id, shownVideos.size, shownAudioTracks.size, isAudioPlaylist, isFilteredView) {
                            if (isFilteredView || !uiState.autoScrollToLastPlayed) return@LaunchedEffect
                            val scrollKey = "playlist_${pl.id}"
                            if (com.example.util.SessionAutoScrollTracker.hasScrolled(scrollKey)) return@LaunchedEffect
                            kotlinx.coroutines.delay(260)
                            if (isAudioPlaylist) {
                                if (shownAudioTracks.isEmpty()) return@LaunchedEffect
                                val idx = withContext(Dispatchers.Default) {
                                    var found = -1
                                    for (rec in com.example.util.AudioPlaybackHistoryManager.getAllHistory(context)) {
                                        val i = shownAudioTracks.indexOfFirst {
                                            (rec.path.isNotBlank() && it.path == rec.path) ||
                                                (rec.uriString.isNotBlank() && it.uri.toString() == rec.uriString) ||
                                                (rec.id > 0L && it.id == rec.id)
                                        }
                                        if (i >= 0) { found = i; break }
                                    }
                                    found
                                }
                                if (idx < 0) return@LaunchedEffect
                                com.example.util.SessionAutoScrollTracker.markScrolled(scrollKey)
                                if (idx > 0) {
                                    androidx.compose.runtime.withFrameNanos { }
                                    lastPlayedGlideScope.launch { detailListState.smoothRevealLastPlayed(idx, lastPlayedGapPx) }
                                }
                            } else {
                                if (shownVideos.isEmpty()) return@LaunchedEffect
                                val idx = withContext(Dispatchers.Default) {
                                    var found = -1
                                    for (rec in com.example.util.PlaybackHistoryManager.getAllPlaybackRecords(context)) {
                                        val i = shownVideos.indexOfFirst {
                                            (rec.path.isNotBlank() && it.path == rec.path) ||
                                                (rec.uriString.isNotBlank() && it.uri.toString() == rec.uriString)
                                        }
                                        if (i >= 0) { found = i; break }
                                    }
                                    found
                                }
                                if (idx < 0) return@LaunchedEffect
                                com.example.util.SessionAutoScrollTracker.markScrolled(scrollKey)
                                if (idx > 0) {
                                    androidx.compose.runtime.withFrameNanos { }
                                    lastPlayedGlideScope.launch { detailListState.smoothRevealLastPlayed(idx, lastPlayedGapPx) }
                                }
                            }
                        }
                    var draggingPath by remember { mutableStateOf<String?>(null) }
                    var dragOffsetY by remember { mutableFloatStateOf(0f) }
                    var measuredItemHeightPx by remember { mutableFloatStateOf(0f) }
                    var isDraggingActive by remember { mutableStateOf(false) }
                    var dragPointerViewportY by remember { mutableFloatStateOf(0f) }
                    var listViewportHeightPx by remember { mutableFloatStateOf(0f) }
                    val density = LocalDensity.current
                    val haptic = LocalHapticFeedback.current

                    LaunchedEffect(isDraggingActive, dragPointerViewportY, listViewportHeightPx) {
                        if (!isDraggingActive || listViewportHeightPx <= 0f) return@LaunchedEffect
                        val edgeZone = 140f
                        while (isDraggingActive) {
                            val scrollDelta = if (dragPointerViewportY < edgeZone && dragPointerViewportY >= 0f) {
                                val factor = ((edgeZone - dragPointerViewportY) / edgeZone).coerceIn(0.2f, 1.5f)
                                -18f * factor
                            } else if (dragPointerViewportY > (listViewportHeightPx - edgeZone) && dragPointerViewportY <= listViewportHeightPx + 40f) {
                                val factor = ((dragPointerViewportY - (listViewportHeightPx - edgeZone)) / edgeZone).coerceIn(0.2f, 1.5f)
                                18f * factor
                            } else {
                                0f
                            }
                            if (scrollDelta != 0f) {
                                val consumed = detailListState.scrollBy(scrollDelta)
                                if (consumed != 0f) {
                                    dragOffsetY += consumed
                                }
                            }
                            kotlinx.coroutines.delay(16L)
                        }
                    }

                    val effectiveItemHeight = if (measuredItemHeightPx > 0f) {
                        measuredItemHeightPx
                    } else {
                        with(density) { 88.dp.toPx() }
                    }
                    val fromIndex = draggingPath?.let { p -> reorderedPaths.indexOf(p) } ?: -1
                    val hoverIndex = if (fromIndex != -1 && effectiveItemHeight > 0f) {
                        val steps = (dragOffsetY / effectiveItemHeight).roundToInt()
                        (fromIndex + steps).coerceIn(0, (reorderedPaths.size - 1).coerceAtLeast(0))
                    } else {
                        -1
                    }

                    LazyColumn(
                        state = detailListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .onGloballyPositioned { coordinates ->
                                listViewportHeightPx = coordinates.size.height.toFloat()
                            },
                        contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = if (isVideoSelection) 120.dp else 140.dp),
                        verticalArrangement = Arrangement.spacedBy(expressiveListSpacing())
                    ) {
                        if ((if (isAudioPlaylist) shownAudioTracks.isEmpty() else shownVideos.isEmpty())) {
                            item(key = "pl_filter_empty") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(top = 56.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = when {
                                            innerQuery.isNotEmpty() -> "No results for \"$innerQuery\""
                                            activeTabName == "Saved" -> "Nothing saved yet. Swipe a channel left and tap the bookmark."
                                            else -> "No favourites yet. Swipe left and tap the heart."
                                        },
                                        fontSize = 13.sp,
                                        color = secondaryText,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 24.dp)
                                    )
                                }
                            }
                        }
                        if (isAudioPlaylist) {
                            itemsIndexed(
                                items = shownAudioTracks,
                                key = { _, track -> "pl_audio_${track.path}" }
                            ) { listIndex, track ->
                                val index = reorderedPaths.indexOf(track.path)
                                val isSelected = selectedVideoPaths.contains(track.path)
                                val isRenaming = renamingVideoPath == track.path
                                val isBeingDragged = (draggingPath == track.path)

                                val targetTranslationY = when {
                                    isBeingDragged -> 0f
                                    draggingPath != null && fromIndex != -1 && hoverIndex != -1 -> {
                                        when {
                                            fromIndex < hoverIndex && index in (fromIndex + 1)..hoverIndex -> -effectiveItemHeight
                                            fromIndex > hoverIndex && index in hoverIndex until fromIndex -> effectiveItemHeight
                                            else -> 0f
                                        }
                                    }
                                    else -> 0f
                                }

                                val animatedTranslationY by animateFloatAsState(
                                    targetValue = targetTranslationY,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    label = "PlaylistAudioTranslationY_${track.path}"
                                )

                                val visualTranslationY = if (isBeingDragged) dragOffsetY else animatedTranslationY

                                PlaylistRevealSwipe(
                                    enabled = !isReorderMode && !isVideoSelection && draggingPath == null && !isRenaming,
                                    showBookmark = false,
                                    isFavourite = track.path in favSet,
                                    isSaved = false,
                                    isDark = isDark,
                                    revealed = revealedPath == track.path,
                                    onRevealedChange = { open -> revealedPath = if (open) track.path else if (revealedPath == track.path) null else revealedPath },
                                    onToggleFavourite = {
                                        val now = toggleFavourite(pl, track.path)
                                        marksVersion++
                                        Toast.makeText(context, if (now) "Added to Favourite" else "Removed from Favourite", Toast.LENGTH_SHORT).show()
                                    },
                                    onToggleSaved = {},
                                    onQuickActions = if (track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)) {
                                        { revealedPath = null; quickTarget = quickTargetForAudio(track) }
                                    } else null
                                ) {
                                AudioTrackListCard(
                                    track = track,
                                    isCurrent = AudioPlaybackManager.currentTrack.value?.path == track.path,
                                    isPlaying = AudioPlaybackManager.isPlaying.value && AudioPlaybackManager.currentTrack.value?.path == track.path,
                                    isDark = isDark,
                                    visibleFields = contentVisibleFields,
                                    isSelected = isSelected || quickState.items.any { it.path == track.path },
                                    isRenaming = isRenaming,
                                    onConfirmRename = { newTitle ->
                                        val src = File(track.path)
                                        val ext = src.extension
                                        val finalName = if (ext.isNotBlank()) "$newTitle.$ext" else newTitle
                                        coroutineScope.launch(Dispatchers.IO) {
                                            val success = AudioFileManager.renameAudio(context, track, finalName)
                                            if (success) {
                                                val currentPaths = pl.videoPaths.toMutableList()
                                                val idx = currentPaths.indexOf(track.path)
                                                if (idx >= 0) currentPaths[idx] = File(src.parentFile, finalName).absolutePath
                                                PlaylistManager.updatePlaylistVideosOrder(context, pl.id, currentPaths)
                                            }
                                            withContext(Dispatchers.Main) {
                                                renamingVideoPath = null
                                                if (success) {
                                                    Toast.makeText(context, "Audio renamed to $finalName", Toast.LENGTH_SHORT).show()
                                                    val tracks = AudioLibraryCache.getOrScanAudio(context, force = true)
                                                    allAudioTracks.clear(); allAudioTracks.addAll(tracks)
                                                    refreshPlaylists()
                                                } else Toast.makeText(context, "Failed to rename audio file", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onCancelRename = { renamingVideoPath = null },
                                    onClick = {
                                        if (isVideoSelection) {
                                            if (isSelected) selectedVideoPaths.remove(track.path) else selectedVideoPaths.add(track.path)
                                        } else {
                                            AudioPlaybackManager.playTrack(context, track, if (isFilteredView) shownAudioTracks else plAudioTracks)
                                            AudioPlaybackManager.openFullScreen()
                                        }
                                    },
                                    onLongClick = {
                                        // online items are selected by swiping left, not by touch and hold
                                        if (!com.example.util.isOnlineMediaPath(track.path)) {
                                            if (isSelected) selectedVideoPaths.remove(track.path) else selectedVideoPaths.add(track.path)
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .zIndex(if (isBeingDragged) 99f else 1f)
                                        .graphicsLayer {
                                            translationY = visualTranslationY
                                            if (isBeingDragged) {
                                                scaleX = 1.028f
                                                scaleY = 1.028f
                                                shadowElevation = 18.dp.toPx()
                                                shape = RoundedCornerShape(16.dp)
                                                clip = false
                                            }
                                        }
                                        .then(if (isBeingDragged) Modifier.shadow(18.dp, RoundedCornerShape(16.dp)) else Modifier)
                                        .onGloballyPositioned { coordinates ->
                                            if (draggingPath == null && coordinates.size.height > 0) {
                                                measuredItemHeightPx = coordinates.size.height.toFloat() + with(density) { 10.dp.toPx() }
                                            }
                                        }
                                        .pointerInput(track.path, isReorderMode) {
                                            if (isReorderMode) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = { offset ->
                                                        try {
                                                            com.example.util.AppHaptics.perform(haptic)
                                                        } catch (_: Throwable) {}
                                                        draggingPath = track.path
                                                        dragOffsetY = 0f
                                                        isDraggingActive = true
                                                        val fIdx = reorderedPaths.indexOf(track.path)
                                                        val effH = if (measuredItemHeightPx > 0f) measuredItemHeightPx else with(density) { 88.dp.toPx() }
                                                        dragPointerViewportY = (fIdx * effH) + offset.y
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        if (draggingPath == track.path) {
                                                            dragOffsetY += dragAmount.y
                                                            dragPointerViewportY += dragAmount.y
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        isDraggingActive = false
                                                        val currentPaths = reorderedPaths
                                                        val fIdx = currentPaths.indexOf(track.path)
                                                        val effH = if (measuredItemHeightPx > 0f) measuredItemHeightPx else with(density) { 88.dp.toPx() }
                                                        if (fIdx != -1 && effH > 0f) {
                                                            val steps = (dragOffsetY / effH).roundToInt()
                                                            val tIdx = (fIdx + steps).coerceIn(0, currentPaths.size - 1)
                                                            if (tIdx != fIdx) {
                                                                val mutable = currentPaths.toMutableList()
                                                                val item = mutable.removeAt(fIdx)
                                                                mutable.add(tIdx, item)
                                                                reorderedPaths = mutable
                                                                PlaylistManager.updatePlaylistVideosOrder(context, pl.id, mutable)
                                                            }
                                                        }
                                                        draggingPath = null
                                                        dragOffsetY = 0f
                                                    },
                                                    onDragCancel = {
                                                        isDraggingActive = false
                                                        draggingPath = null
                                                        dragOffsetY = 0f
                                                    }
                                                )
                                            }
                                        },
                                    reorderMode = isReorderMode,
                                    segmentPosition = segmentPositionFor(listIndex, shownAudioTracks.size)
                                )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = shownVideos,
                                key = { _, video -> "pl_video_${video.path}" }
                            ) { listIndex, video ->
                                val index = reorderedPaths.indexOf(video.path)
                                val isSelected = selectedVideoPaths.contains(video.path)
                                val isRenaming = renamingVideoPath == video.path
                                val isBeingDragged = (draggingPath == video.path)

                                val targetTranslationY = when {
                                    isBeingDragged -> 0f
                                    draggingPath != null && fromIndex != -1 && hoverIndex != -1 -> {
                                        when {
                                            fromIndex < hoverIndex && index in (fromIndex + 1)..hoverIndex -> -effectiveItemHeight
                                            fromIndex > hoverIndex && index in hoverIndex until fromIndex -> effectiveItemHeight
                                            else -> 0f
                                        }
                                    }
                                    else -> 0f
                                }

                                val animatedTranslationY by animateFloatAsState(
                                    targetValue = targetTranslationY,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    label = "PlaylistVideoTranslationY_${video.path}"
                                )

                                val visualTranslationY = if (isBeingDragged) dragOffsetY else animatedTranslationY

                                PlaylistRevealSwipe(
                                    enabled = !isReorderMode && !isVideoSelection && draggingPath == null && !isRenaming,
                                    showBookmark = isM3uFolder,
                                    isFavourite = video.path in favSet,
                                    isSaved = video.path in savedSet,
                                    isDark = isDark,
                                    revealed = revealedPath == video.path,
                                    onRevealedChange = { open -> revealedPath = if (open) video.path else if (revealedPath == video.path) null else revealedPath },
                                    onToggleFavourite = {
                                        val now = toggleFavourite(pl, video.path)
                                        marksVersion++
                                        Toast.makeText(context, if (now) "Added to Favourite" else "Removed from Favourite", Toast.LENGTH_SHORT).show()
                                    },
                                    onToggleSaved = {
                                        val now = com.example.util.PlaylistMarkStore.toggle(context, com.example.util.PlaylistMarkStore.KIND_SAVED, pl.id, video.path)
                                        marksVersion++
                                        Toast.makeText(context, if (now) "Saved" else "Removed from Saved", Toast.LENGTH_SHORT).show()
                                    },
                                    onQuickActions = if (video.path.startsWith(com.example.util.OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX)) {
                                        { revealedPath = null; quickTarget = quickTargetForVideo(video) }
                                    } else null
                                ) {
                                VideoItemCard(
                                    video = video,
                                    isDark = isDark,
                                    visibleFields = contentVisibleFields,
                                    isSelected = isSelected || quickState.items.any { it.path == video.path },
                                    isRenaming = isRenaming,
                                    onConfirmRename = { newName ->
                                        val src = File(video.path)
                                        val ext = src.extension
                                        val finalName = if (ext.isNotBlank() && !newName.endsWith(".$ext", ignoreCase = true)) "$newName.$ext" else newName
                                        coroutineScope.launch(Dispatchers.IO) {
                                            val success = VideoFileManager.renameVideo(context, video, finalName)
                                            if (success) {
                                                val currentPaths = pl.videoPaths.toMutableList()
                                                val idx = currentPaths.indexOf(video.path)
                                                if (idx >= 0) currentPaths[idx] = File(src.parentFile, finalName).absolutePath
                                                PlaylistManager.updatePlaylistVideosOrder(context, pl.id, currentPaths)
                                            }
                                            withContext(Dispatchers.Main) {
                                                renamingVideoPath = null
                                                if (success) {
                                                    Toast.makeText(context, "Video renamed to $finalName", Toast.LENGTH_SHORT).show()
                                                    refreshPlaylists()
                                                } else Toast.makeText(context, "Failed to rename video file", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onCancelRename = { renamingVideoPath = null },
                                    onClick = {
                                        if (isVideoSelection) {
                                            if (isSelected) selectedVideoPaths.remove(video.path) else selectedVideoPaths.add(video.path)
                                        } else onPlayVideo(video, if (isFilteredView) shownVideos else plVideos)
                                    },
                                    onLongClick = {
                                        // online items are selected by swiping left, not by touch and hold
                                        if (!com.example.util.isOnlineMediaPath(video.path)) {
                                            if (isSelected) selectedVideoPaths.remove(video.path) else selectedVideoPaths.add(video.path)
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .zIndex(if (isBeingDragged) 99f else 1f)
                                        .graphicsLayer {
                                            translationY = visualTranslationY
                                            if (isBeingDragged) {
                                                scaleX = 1.028f
                                                scaleY = 1.028f
                                                shadowElevation = 18.dp.toPx()
                                                shape = RoundedCornerShape(16.dp)
                                                clip = false
                                            }
                                        }
                                        .then(if (isBeingDragged) Modifier.shadow(18.dp, RoundedCornerShape(16.dp)) else Modifier)
                                        .onGloballyPositioned { coordinates ->
                                            if (draggingPath == null && coordinates.size.height > 0) {
                                                measuredItemHeightPx = coordinates.size.height.toFloat() + with(density) { 10.dp.toPx() }
                                            }
                                        }
                                        .pointerInput(video.path, isReorderMode) {
                                            if (isReorderMode) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = { offset ->
                                                        try {
                                                            com.example.util.AppHaptics.perform(haptic)
                                                        } catch (_: Throwable) {}
                                                        draggingPath = video.path
                                                        dragOffsetY = 0f
                                                        isDraggingActive = true
                                                        val fIdx = reorderedPaths.indexOf(video.path)
                                                        val effH = if (measuredItemHeightPx > 0f) measuredItemHeightPx else with(density) { 88.dp.toPx() }
                                                        dragPointerViewportY = (fIdx * effH) + offset.y
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        if (draggingPath == video.path) {
                                                            dragOffsetY += dragAmount.y
                                                            dragPointerViewportY += dragAmount.y
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        isDraggingActive = false
                                                        val currentPaths = reorderedPaths
                                                        val fIdx = currentPaths.indexOf(video.path)
                                                        val effH = if (measuredItemHeightPx > 0f) measuredItemHeightPx else with(density) { 88.dp.toPx() }
                                                        if (fIdx != -1 && effH > 0f) {
                                                            val steps = (dragOffsetY / effH).roundToInt()
                                                            val tIdx = (fIdx + steps).coerceIn(0, currentPaths.size - 1)
                                                            if (tIdx != fIdx) {
                                                                val mutable = currentPaths.toMutableList()
                                                                val item = mutable.removeAt(fIdx)
                                                                mutable.add(tIdx, item)
                                                                reorderedPaths = mutable
                                                                PlaylistManager.updatePlaylistVideosOrder(context, pl.id, mutable)
                                                            }
                                                        }
                                                        draggingPath = null
                                                        dragOffsetY = 0f
                                                    },
                                                    onDragCancel = {
                                                        isDraggingActive = false
                                                        draggingPath = null
                                                        dragOffsetY = 0f
                                                    }
                                                )
                                            }
                                        },
                                    reorderMode = isReorderMode,
                                    thumbnailStrategy = uiState.thumbnailStrategy,
                                    thumbnailQuality = uiState.thumbnailQuality,
                                    thumbnailFallbackSecond = uiState.thumbnailFallbackSecond,
                                    showNetworkThumbnails = uiState.showNetworkThumbnails,
                                    onThumbnailClick = null,
                                    segmentPosition = segmentPositionFor(listIndex, shownVideos.size)
                                )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // ==========================================
            // PLAYLISTS ROOT LIST
            // ==========================================
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                Spacer(modifier = Modifier.height(12.dp))

                // Media Type Tabs: "Video" (FIRST) | "Audio" (SECOND)
                if (!LocalMaterial3Expressive.current) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.7f) else Neutral.E2E8F0.copy(alpha = 0.8f))
                            .border(1.dp, borderColor, CircleShape)
                            .padding(4.dp)
                    ) {
                        val isVideoTab = selectedMediaTab == "VIDEO"
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(if (isVideoTab) AccentGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                                .clickable { selectedMediaTab = "VIDEO" },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Movie,
                                    contentDescription = null,
                                    tint = if (isVideoTab) Color.White else secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Video",
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isVideoTab) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isVideoTab) Color.White else secondaryText
                                )
                            }
                        }

                        val isAudioTab = selectedMediaTab == "AUDIO"
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(if (isAudioTab) AccentGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                                .clickable { selectedMediaTab = "AUDIO" },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = if (isAudioTab) Color.White else secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Audio",
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isAudioTab) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isAudioTab) Color.White else secondaryText
                                )
                            }
                        }
                    }
                } else {
                    ExpressiveConnectedTabBar(
                        items = listOf("VIDEO", "AUDIO"),
                        selectedItem = selectedMediaTab,
                        label = { if (it == "VIDEO") "Video" else "Audio" },
                        isDark = isDark,
                        borderColor = borderColor,
                        idleBg = if (isDark) Neutral.D1E293B.copy(alpha = 0.7f) else Neutral.E2E8F0.copy(alpha = 0.8f),
                        icon = { tab, isSelected ->
                            StyledIcon(
                                imageVector = if (tab == "VIDEO") Icons.Outlined.Movie else Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = if (isSelected) Color.White else secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onSelect = { selectedMediaTab = it }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (!isPlaylistSelection) {
                    // Normal Action Bar (Count and + New Playlist)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${filteredPlaylists.size} ${if (selectedMediaTab == "AUDIO") "audio" else "video"} playlist${if (filteredPlaylists.size != 1) "s" else ""}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryText
                        )

                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AccentGradient)
                                .clickable { playlistSheetStage = 1 }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Create",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "New Playlist",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // Playlists List
                if (sortedPlaylists.isEmpty()) {
                    val expressiveEmpty = LocalMaterial3Expressive.current
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 96.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (expressiveEmpty) {
                                ExpressiveIconBadge(
                                    icon = Icons.Outlined.PlaylistPlay,
                                    isDark = isDark,
                                    size = 64.dp,
                                    iconSize = 32.dp
                                )
                            } else {
                                StyledIcon(
                                    imageVector = Icons.Outlined.PlaylistPlay,
                                    contentDescription = null,
                                    tint = secondaryText.copy(alpha = 0.5f),
                                    modifier = Modifier.size(54.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = if (searchQuery.isBlank()) "No playlists created yet" else "No playlists matching \"$searchQuery\"",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tap 'Create Playlist' to organize ${if (selectedMediaTab == "AUDIO") "audio tracks" else "videos"} into custom collections",
                                fontSize = 12.sp,
                                color = secondaryText,
                                textAlign = TextAlign.Center
                            )
                            if (searchQuery.isBlank()) {
                                Spacer(modifier = Modifier.height(18.dp))
                                val createBtnShape = if (expressiveEmpty) CircleShape else RoundedCornerShape(14.dp)
                                Box(
                                    modifier = Modifier
                                        .clip(createBtnShape)
                                        .background(AccentGradient)
                                        .then(if (LocalLiquidGlass.current) Modifier.background(com.example.ui.components.liquidGlassSheenBrush(isDark), createBtnShape) else Modifier)
                                        .liquidGlassEdge(createBtnShape, isDark)
                                        .bounceClick(scaleDown = 0.94f) { playlistSheetStage = 1 }
                                        .padding(horizontal = 20.dp, vertical = 11.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StyledIcon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = "New",
                                            tint = Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Create Playlist",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (folderLayoutMode == LayoutMode.GRID) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(bottom = if (isPlaylistSelection) 120.dp else 140.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = sortedPlaylists,
                                key = { "pl_grid_${it.id}" }
                            ) { pl ->
                                val isSelected = selectedPlaylistIds.contains(pl.id)
                                val isRenamingThisPl = renamingPlaylistId == pl.id
                                PlaylistCard(
                                    playlist = pl,
                                    isDark = isDark,
                                    visibleFields = folderVisibleFields,
                                    videoItems = allLibraryVideos,
                                    audioItems = allAudioTracks,
                                    isSelected = isSelected,
                                    isRenaming = isRenamingThisPl,
                                    onConfirmRename = { newName ->
                                        if (newName.isNotBlank()) {
                                            PlaylistManager.renamePlaylist(context, pl.id, newName)
                                            refreshPlaylists()
                                            Toast.makeText(context, "Playlist renamed to $newName", Toast.LENGTH_SHORT).show()
                                        }
                                        renamingPlaylistId = null
                                        selectedPlaylistIds.clear()
                                    },
                                    onCancelRename = { renamingPlaylistId = null },
                                    onClick = {
                                        if (isPlaylistSelection && com.example.util.FavouritesFolder.isFavouritesId(pl.id)) return@PlaylistCard
                                        if (isPlaylistSelection) {
                                            if (selectedPlaylistIds.contains(pl.id)) {
                                                selectedPlaylistIds.remove(pl.id)
                                            } else {
                                                selectedPlaylistIds.add(pl.id)
                                            }
                                        } else {
                                            setSelectedPl(pl)
                                        }
                                    },
                                    onLongClick = {
                                        if (com.example.util.FavouritesFolder.isFavouritesId(pl.id)) return@PlaylistCard
                                        if (selectedPlaylistIds.contains(pl.id)) {
                                            selectedPlaylistIds.remove(pl.id)
                                        } else {
                                            selectedPlaylistIds.add(pl.id)
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(bottom = if (isPlaylistSelection) 120.dp else 140.dp),
                            verticalArrangement = Arrangement.spacedBy(expressiveListSpacing())
                        ) {
                            itemsIndexed(
                                items = sortedPlaylists,
                                key = { _, it -> "pl_list_${it.id}" }
                            ) { idx, pl ->
                                val isSelected = selectedPlaylistIds.contains(pl.id)
                                val isRenamingThisPl = renamingPlaylistId == pl.id
                                PlaylistCard(
                                    playlist = pl,
                                    isDark = isDark,
                                    visibleFields = folderVisibleFields,
                                    videoItems = allLibraryVideos,
                                    audioItems = allAudioTracks,
                                    isSelected = isSelected,
                                    isRenaming = isRenamingThisPl,
                                    onConfirmRename = { newName ->
                                        if (newName.isNotBlank()) {
                                            PlaylistManager.renamePlaylist(context, pl.id, newName)
                                            refreshPlaylists()
                                            Toast.makeText(context, "Playlist renamed to $newName", Toast.LENGTH_SHORT).show()
                                        }
                                        renamingPlaylistId = null
                                        selectedPlaylistIds.clear()
                                    },
                                    onCancelRename = { renamingPlaylistId = null },
                                    segmentPosition = segmentPositionFor(idx, sortedPlaylists.size),
                                    onClick = {
                                        if (isPlaylistSelection && com.example.util.FavouritesFolder.isFavouritesId(pl.id)) return@PlaylistCard
                                        if (isPlaylistSelection) {
                                            if (selectedPlaylistIds.contains(pl.id)) {
                                                selectedPlaylistIds.remove(pl.id)
                                            } else {
                                                selectedPlaylistIds.add(pl.id)
                                            }
                                        } else {
                                            setSelectedPl(pl)
                                        }
                                    },
                                    onLongClick = {
                                        if (com.example.util.FavouritesFolder.isFavouritesId(pl.id)) return@PlaylistCard
                                        if (selectedPlaylistIds.contains(pl.id)) {
                                            selectedPlaylistIds.remove(pl.id)
                                        } else {
                                            selectedPlaylistIds.add(pl.id)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ==========================================
        // ONLINE FOLDER TOOLBAR (swipe selection or long-press selection of online items)
        // play next / play last / playlist / favourite / watch later / download / share (+ Remove / Move / Arrange)
        // Same full width + height as the Online Video / Online Music toolbar; every action works on ALL selected cards.
        // ==========================================
        AnimatedVisibility(
            visible = effectiveSelectedPlaylist != null && !isReorderMode && (
                onlineSelectionBar || (quickTarget != null && !isSelectionMode)
            ),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(vertical = 18.dp)
        ) {
            val plNow = effectiveSelectedPlaylist
            val swipeLast = quickTarget ?: lastQuickTarget
            val selectionPicks: List<PlaylistQuickTarget> = if (onlineSelectionBar && plNow != null) {
                if (plNow.isAudio) plAudioTracks.filter { selectedVideoPaths.contains(it.path) }.map { quickTargetForAudio(it) }
                else plVideos.filter { selectedVideoPaths.contains(it.path) }.map { quickTargetForVideo(it) }
            } else emptyList()
            val picks: List<PlaylistQuickTarget> =
                if (onlineSelectionBar) selectionPicks
                else quickState.items.toList().ifEmpty { listOfNotNull(swipeLast) }
            val t = picks.lastOrNull()
            if (t != null && plNow != null) {
                val r = t.result
                val kind = if (t.isAudio) com.example.util.OnlineMediaLibrary.KIND_AUDIO else com.example.util.OnlineMediaLibrary.KIND_VIDEO
                val allLaterSaved = remember(quickLaterVersion, picks.map { it.path }, kind) {
                    picks.all { p -> com.example.util.OnlineMediaLibrary.isWatchLater(context, kind, p.result.videoUrl) }
                }
                val allFav = picks.all { it.path in favSet }
                val finish = {
                    quickState.clear()
                    selectedVideoPaths.clear()
                }
                // Remove / Move / Arrange work on the swiped cards too (they become the selection for that action)
                val useAsSelection = {
                    if (!onlineSelectionBar) {
                        selectedVideoPaths.clear()
                        selectedVideoPaths.addAll(picks.map { it.path })
                        quickState.clear()
                    }
                }
                val extras = listOf(
                    com.example.ui.components.QuickBarExtra(Icons.Outlined.DeleteOutline, "Remove", Color(0xFFEF4444)) {
                        useAsSelection(); showDeleteConfirmDialog = true
                    },
                    com.example.ui.components.QuickBarExtra(Icons.Outlined.DriveFileMove, "Move", AccentMid) {
                        useAsSelection(); showMoveToPlaylistDialog = true
                    },
                    com.example.ui.components.QuickBarExtra(Icons.Outlined.SwapVert, "Arrange", AccentSkyBlue) {
                        selectedVideoPaths.clear()
                        quickState.clear()
                        isReorderMode = true
                        Toast.makeText(context, "Arrange mode on — touch and hold, then drag to reorder", Toast.LENGTH_SHORT).show()
                    }
                )
                com.example.ui.components.OnlineQuickActionBar(
                    isDark = isDark,
                    alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                    isSavedForLater = allLaterSaved,
                    isFavourite = allFav,
                    selectedCount = picks.size,
                    onClearSelection = { finish() },
                    extras = extras,
                    onFavourite = {
                        // all already favourite -> remove them all, otherwise favourite the ones that are not yet
                        var now = false
                        picks.forEach { p ->
                            val has = p.path in favSet
                            if (allFav || !has) now = toggleFavourite(plNow, p.path)
                        }
                        marksVersion++
                        Toast.makeText(context, if (now) "Added to Favourite" else "Removed from Favourite", Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onDownload = {
                        if (picks.size > 1) {
                            quickBatchDownload = picks.map { p ->
                                com.example.ui.components.DownloadRequest(p.result.videoUrl, p.result.title, p.result.artist, p.result.thumbnailUrl, p.isAudio)
                            }
                        } else {
                            quickDownload = com.example.ui.components.DownloadRequest(r.videoUrl, r.title, r.artist, r.thumbnailUrl, t.isAudio)
                        }
                        finish()
                    },
                    onPlayNext = {
                        // reversed: the selected items keep their order at the front of the queue
                        picks.asReversed().forEach { p ->
                            if (p.isAudio && p.audio != null) {
                                AudioPlaybackManager.playNext(p.audio)
                            } else {
                                com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, p.result)
                                com.example.util.OnlineVideoQueue.addNext(p.result)
                            }
                        }
                        Toast.makeText(context, if (picks.size > 1) "${picks.size} items will play next" else "Will play next: ${r.title}", Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onPlayLast = {
                        picks.forEach { p ->
                            if (p.isAudio && p.audio != null) {
                                AudioPlaybackManager.playLast(p.audio)
                            } else {
                                com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, p.result)
                                com.example.util.OnlineVideoQueue.addLast(p.result)
                            }
                        }
                        Toast.makeText(context, if (picks.size > 1) "${picks.size} items added to the end of the queue" else "Added to queue: ${r.title}", Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onSaveToPlaylist = {
                        picks.forEach { p -> com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, p.result) }
                        quickPlaylistTargets = picks
                        finish()
                    },
                    onWatchLater = {
                        // all already saved -> remove them all, otherwise save the ones that are not saved yet
                        var saved = false
                        picks.forEach { p ->
                            val isSaved = com.example.util.OnlineMediaLibrary.isWatchLater(context, kind, p.result.videoUrl)
                            if (allLaterSaved || !isSaved) saved = com.example.util.OnlineMediaLibrary.toggleWatchLater(context, kind, p.result)
                        }
                        quickLaterVersion++
                        Toast.makeText(context, if (saved) "Added to Watch later" else "Removed from Watch later", Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onShare = {
                        com.example.ui.components.shareOnlineLinks(context, picks.map { it.result.title to it.result.videoUrl })
                        finish()
                    }
                )
            }
        }

        // "Play queue" button while online videos wait in the queue (video folders only; audio uses the player's own queue)
        if (effectiveSelectedPlaylist != null && !effectiveSelectedPlaylist.isAudio &&
            com.example.util.OnlineVideoQueue.items.isNotEmpty() && quickTarget == null && !isSelectionMode
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 18.dp)
                    .shadow(14.dp, RoundedCornerShape(22.dp), ambientColor = AccentSkyBlue.copy(alpha = 0.4f), spotColor = AccentPink.copy(alpha = 0.5f))
                    .clip(RoundedCornerShape(22.dp))
                    .background(AccentGradient)
                    .clickable {
                        val q = com.example.util.OnlineVideoQueue.items.toList()
                        com.example.util.OnlineVideoQueue.clear()
                        val list = q.map { it.toOnlineVideoItem() }
                        if (list.isNotEmpty()) onPlayVideo(list.first(), list)
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Play queue (${com.example.util.OnlineVideoQueue.items.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        com.example.ui.components.DownloadRequestHost(quickDownload, isDark, uiState.glassBlurTransparency) { quickDownload = null }
        com.example.ui.components.OnlineBatchDownloadHost(quickBatchDownload, isDark, uiState.glassBlurTransparency) { quickBatchDownload = null }

        if (quickPlaylistTargets.isNotEmpty()) {
            AddToPlaylistDialog(
                selectedVideos = quickPlaylistTargets.mapNotNull { it.video },
                selectedAudioTracks = quickPlaylistTargets.mapNotNull { it.audio },
                isDark = isDark,
                glassBlurTransparency = uiState.glassBlurTransparency,
                onDismiss = { quickPlaylistTargets = emptyList() },
                onPlaylistUpdated = { quickPlaylistTargets = emptyList() }
            )
        }

        // ==========================================
        // FLOATING BOTTOM TOOL ACTION BAR
        // ==========================================
        AnimatedVisibility(
            visible = isSelectionMode && !onlineSelectionBar,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            val alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f)
            val barBg = if (isDark) {
                if (alphaRatio >= 0.99f) Neutral.D0F172A
                else Neutral.D0F172A.copy(alpha = (0.70f + 0.30f * alphaRatio).coerceIn(0.40f, 1.0f))
            } else {
                if (alphaRatio >= 0.99f) Neutral.FFFFFF
                else Neutral.FFFFFF.copy(alpha = (0.75f + 0.25f * alphaRatio).coerceIn(0.45f, 1.0f))
            }
            val barShape = RoundedCornerShape(20.dp)

            AnimatedContent(
                targetState = showDeleteConfirmDialog,
                transitionSpec = {
                    if (targetState) {
                        (slideInVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)) { it } + fadeIn(animationSpec = androidx.compose.animation.core.tween(220)))
                            .togetherWith(slideOutVertically(animationSpec = androidx.compose.animation.core.tween(160)) { it / 2 } + fadeOut(animationSpec = androidx.compose.animation.core.tween(140)))
                    } else {
                        (slideInVertically(animationSpec = androidx.compose.animation.core.tween(200)) { it / 2 } + fadeIn(animationSpec = androidx.compose.animation.core.tween(200)))
                            .togetherWith(slideOutVertically(animationSpec = androidx.compose.animation.core.tween(160)) { it } + fadeOut(animationSpec = androidx.compose.animation.core.tween(140)))
                    }
                },
                label = "PlaylistSelectionBarTransition"
            ) { isDeleting ->
                if (isDeleteInProgress) {
                    BottomMoveCopyProgressBar(
                        isDark = isDark,
                        alphaRatio = alphaRatio,
                        isMove = false,
                        isDelete = true,
                        customActionText = if (isVideoSelection || effectiveSelectedPlaylist != null) "Removing..." else "Deleting...",
                        progressFraction = deleteProgressFraction,
                        currentItemName = deleteItemName,
                        completedCount = deleteCompletedCount,
                        totalCount = deleteTotalCount
                    )
                } else if (isDeleting && isPlaylistSelection && selectedPlaylistIds.isNotEmpty()) {
                    val count = selectedPlaylistIds.size
                    val firstName = playlists.find { it.id == selectedPlaylistIds.first() }?.name ?: "Playlist"
                    val title = if (count == 1) "Delete \"$firstName\"?" else "Delete $count playlists?"
                    BottomDeleteConfirmationBar(
                        title = title,
                        message = "Media files on disk will not be deleted.",
                        count = count,
                        isDark = isDark,
                        alphaRatio = alphaRatio,
                        itemNames = selectedPlaylistIds.map { id -> playlists.find { it.id == id }?.name ?: "Playlist" },
                        onCancel = { showDeleteConfirmDialog = false },
                        onConfirm = {
                            showDeleteConfirmDialog = false
                            val idsToDelete = selectedPlaylistIds.toList()
                            selectedPlaylistIds.clear()

                            isDeleteInProgress = true
                            deleteProgressFraction = 0f
                            deleteTotalCount = idsToDelete.size
                            deleteCompletedCount = 0
                            deleteItemName = ""

                            coroutineScope.launch(Dispatchers.IO) {
                                idsToDelete.forEachIndexed { index, id ->
                                    val plName = playlists.find { it.id == id }?.name ?: "Playlist"
                                    deleteItemName = plName
                                    PlaylistManager.deletePlaylist(context, id)
                                    deleteCompletedCount = index + 1
                                    deleteProgressFraction = (index + 1).toFloat() / idsToDelete.size.coerceAtLeast(1)
                                }
                                withContext(Dispatchers.Main) {
                                    deleteProgressFraction = 1f
                                    kotlinx.coroutines.delay(200L)
                                    isDeleteInProgress = false
                                    if (effectiveSelectedPlaylist != null && idsToDelete.contains(effectiveSelectedPlaylist.id)) {
                                        setSelectedPl(null)
                                    }
                                    refreshPlaylists()
                                    Toast.makeText(context, "Deleted $count playlist(s)", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    )
                } else if (isDeleting && isVideoSelection && selectedVideoPaths.isNotEmpty()) {
                    val count = selectedVideoPaths.size
                    val isAudioPl = effectiveSelectedPlaylist?.isAudio == true
                    val title = if (count == 1) "Remove from playlist?" else "Remove $count ${if (isAudioPl) "audio tracks" else "videos"}?"
                    BottomDeleteConfirmationBar(
                        title = title,
                        message = "Media files on disk will not be deleted.",
                        count = count,
                        isDark = isDark,
                        alphaRatio = alphaRatio,
                        itemNames = selectedVideoPaths.map { it.trimEnd('/').substringAfterLast('/') },
                        onCancel = { showDeleteConfirmDialog = false },
                        onConfirm = {
                            showDeleteConfirmDialog = false
                            val currentPl = effectiveSelectedPlaylist
                            val pathsToRemove = selectedVideoPaths.toList()
                            selectedVideoPaths.clear()
                            if (currentPl != null) {
                                isDeleteInProgress = true
                                deleteProgressFraction = 0f
                                deleteTotalCount = pathsToRemove.size
                                deleteCompletedCount = 0
                                deleteItemName = ""

                                coroutineScope.launch(Dispatchers.IO) {
                                    pathsToRemove.forEachIndexed { index, vPath ->
                                        val itemName = vPath.substringAfterLast('/')
                                        deleteItemName = itemName
                                        if (com.example.util.FavouritesFolder.isFavouritesId(currentPl.id)) {
                                            com.example.util.FavouritesFolder.removeEverywhere(context, playlists.toList(), currentPl.isAudio, vPath)
                                        } else {
                                            PlaylistManager.removeVideoFromPlaylist(context, currentPl.id, vPath)
                                        }
                                        deleteCompletedCount = index + 1
                                        deleteProgressFraction = (index + 1).toFloat() / pathsToRemove.size.coerceAtLeast(1)
                                    }
                                    withContext(Dispatchers.Main) {
                                        deleteProgressFraction = 1f
                                        kotlinx.coroutines.delay(200L)
                                        isDeleteInProgress = false
                                        refreshPlaylists()
                                        Toast.makeText(context, "Removed $count ${if (isAudioPl) "audio track(s)" else "video(s)"} from playlist", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .liquidGlassToolbarOr(barShape, isDark) {
                                shadow(
                                    elevation = 18.dp,
                                    shape = barShape,
                                    ambientColor = AccentSkyBlue.copy(alpha = 0.35f),
                                    spotColor = AccentPink.copy(alpha = 0.40f)
                                )
                                    .clip(barShape)
                                    .background(barBg)
                                    .border(
                                        width = 1.5.dp,
                                        brush = AccentGradient,
                                        shape = barShape
                                    )
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isPlaylistSelection) {
                            // Actions for Selected Playlist(s) in Root List:
                            // Rename (Inline), Delete (Bottom Confirmation), Copy, Play (NO Redundant Share)
                            val canRename = selectedPlaylistIds.size == 1
                            val canDelete = selectedPlaylistIds.isNotEmpty()
                            val canDuplicate = selectedPlaylistIds.isNotEmpty()
                            val canPlay = selectedPlaylistIds.isNotEmpty()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BottomSelectionBarItem(
                                    icon = Icons.Outlined.DriveFileRenameOutline,
                                    label = "Rename",
                                    tint = if (canRename) primaryText else primaryText.copy(alpha = 0.35f),
                                    enabled = canRename,
                                    onClick = {
                                        val singleId = selectedPlaylistIds.firstOrNull()
                                        if (singleId != null) {
                                            renamingPlaylistId = singleId
                                        }
                                    }
                                )
                                BottomSelectionBarItem(
                                    icon = Icons.Outlined.DeleteOutline,
                                    label = "Delete",
                                    tint = if (canDelete) Color(0xFFEF4444) else Color(0xFFEF4444).copy(alpha = 0.35f),
                                    enabled = canDelete,
                                    onClick = {
                                        showDeleteConfirmDialog = true
                                    }
                                )
                                BottomSelectionBarItem(
                                    icon = Icons.Outlined.ContentCopy,
                                    label = "Copy",
                                    tint = if (canDuplicate) AccentMid else AccentMid.copy(alpha = 0.35f),
                                    enabled = canDuplicate,
                                    onClick = {
                                        selectedPlaylistIds.forEach { id ->
                                            PlaylistManager.duplicatePlaylist(context, id)
                                        }
                                        selectedPlaylistIds.clear()
                                        refreshPlaylists()
                                        Toast.makeText(context, "Playlist(s) duplicated", Toast.LENGTH_SHORT).show()
                                    }
                                )
                                BottomSelectionBarItem(
                                    icon = Icons.Filled.PlayArrow,
                                    label = "Play",
                                    tint = if (canPlay) AccentSkyBlue else AccentSkyBlue.copy(alpha = 0.35f),
                                    enabled = canPlay,
                                    onClick = {
                                        val selectedPls = playlists.filter { selectedPlaylistIds.contains(it.id) }
                                        val firstAudioPl = selectedPls.firstOrNull { it.isAudio }
                                        if (firstAudioPl != null) {
                                            val tracks = firstAudioPl.videoPaths.mapNotNull { path -> allAudioTracks.find { it.path == path } }
                                            if (tracks.isNotEmpty()) {
                                                selectedPlaylistIds.clear()
                                                AudioPlaybackManager.playTrack(context, tracks.first(), tracks)
                                                AudioPlaybackManager.openFullScreen()
                                            } else Toast.makeText(context, "Selected audio playlist has no available tracks", Toast.LENGTH_SHORT).show()
                                        } else {
                                            val allPlVideos = selectedPls.flatMap { PlaylistManager.getVideosForPlaylist(it, allLibraryVideos) }.distinctBy { it.path }
                                            if (allPlVideos.isNotEmpty()) {
                                                selectedPlaylistIds.clear()
                                                onPlayVideo(allPlVideos.first(), allPlVideos)
                                            } else Toast.makeText(context, "Selected playlists have no videos", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        } else if (isVideoSelection && effectiveSelectedPlaylist != null) {
                            val currentPl = effectiveSelectedPlaylist
                            val canRenameItem = selectedVideoPaths.size == 1
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BottomSelectionBarItem(
                                    icon = Icons.Outlined.DriveFileRenameOutline,
                                    label = "Rename",
                                    tint = if (canRenameItem) primaryText else primaryText.copy(alpha = 0.35f),
                                    enabled = canRenameItem,
                                    onClick = { renamingVideoPath = selectedVideoPaths.firstOrNull() }
                                )
                                BottomSelectionBarItem(
                                    icon = Icons.Outlined.DeleteOutline,
                                    label = "Remove",
                                    tint = Color(0xFFEF4444),
                                    enabled = selectedVideoPaths.isNotEmpty(),
                                    onClick = { showDeleteConfirmDialog = true }
                                )
                                BottomSelectionBarItem(
                                    icon = Icons.Outlined.DriveFileMove,
                                    label = "Move",
                                    tint = AccentMid,
                                    enabled = selectedVideoPaths.isNotEmpty(),
                                    onClick = { showMoveToPlaylistDialog = true }
                                )
                                BottomSelectionBarItem(
                                    icon = Icons.Outlined.SwapVert,
                                    label = "Arrange",
                                    tint = AccentSkyBlue,
                                    enabled = selectedVideoPaths.isNotEmpty(),
                                    onClick = {
                                        selectedVideoPaths.clear()
                                        isReorderMode = true
                                        Toast.makeText(
                                            context,
                                            "Arrange mode on — touch and hold, then drag to reorder",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ==========================================
        // FLOATING ARRANGE MODE DONE BAR
        // ==========================================
        AnimatedVisibility(
            visible = isReorderMode,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .shadow(16.dp, CircleShape, spotColor = AccentSkyBlue.copy(alpha = 0.5f))
                    .clip(CircleShape)
                    .background(AccentGradient)
                    .clickable {
                        isReorderMode = false
                        Toast.makeText(context, "Playlist order saved", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Done",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Done Arranging",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ==========================================
        // DIALOGS
        // ==========================================

        // Move selected items to another playlist (same picker as Home's "add to playlist")
        if (showMoveToPlaylistDialog && effectiveSelectedPlaylist != null && selectedVideoPaths.isNotEmpty()) {
            val movePl = effectiveSelectedPlaylist
            val movePaths = selectedVideoPaths.toList()
            val moveVideos = if (movePl.isAudio) emptyList() else
                PlaylistManager.getVideosForPlaylist(movePl, allLibraryVideos).filter { movePaths.contains(it.path) }
            val moveTracks = if (movePl.isAudio) movePaths.mapNotNull { pth -> allAudioTracks.firstOrNull { it.path == pth } } else emptyList()
            if (moveVideos.isEmpty() && moveTracks.isEmpty()) {
                showMoveToPlaylistDialog = false
                Toast.makeText(context, "Selected items are not available to move", Toast.LENGTH_SHORT).show()
            } else {
                AddToPlaylistDialog(
                    selectedVideos = moveVideos,
                    selectedAudioTracks = moveTracks,
                    isDark = isDark,
                    glassBlurTransparency = uiState.glassBlurTransparency,
                    moveFromPlaylistId = movePl.id,
                    onDismiss = { showMoveToPlaylistDialog = false },
                    onPlaylistUpdated = {
                        showMoveToPlaylistDialog = false
                        selectedVideoPaths.clear()
                        refreshPlaylists()
                    }
                )
            }
        }

        // ---- Floating "+ Create Playlist": translucent bottom sheets ----
        if (playlistSheetStage == 1) {
            PlaylistOptionsSheet(
                isDark = isDark,
                glassBlurTransparency = uiState.glassBlurTransparency,
                onDismiss = { playlistSheetStage = 0 },
                onCreateEmpty = { playlistSheetStage = 2 },
                onAddFromUrl = {
                    importErrorMessage = null
                    playlistSheetStage = 3
                },
                onAddArchive = {
                    importErrorMessage = null
                    playlistSheetStage = 4
                }
            )
        }
        if (playlistSheetStage == 2) {
            CreateEmptyPlaylistSheet(
                isDark = isDark,
                glassBlurTransparency = uiState.glassBlurTransparency,
                title = if (selectedMediaTab == "AUDIO") "Create Audio Playlist" else "Create Video Playlist",
                onDismiss = { playlistSheetStage = 0 },
                onCreate = { name ->
                    val targetType = selectedMediaTab
                    playlistSheetStage = 0
                    coroutineScope.launch {
                        withContext(Dispatchers.IO) {
                            PlaylistManager.createPlaylist(context, name, mediaType = targetType)
                        }
                        refreshPlaylists()
                        Toast.makeText(context, "Playlist created: $name", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
        if (playlistSheetStage == 3) {
            AddPlaylistFromUrlSheet(
                isDark = isDark,
                glassBlurTransparency = uiState.glassBlurTransparency,
                isImporting = isImportingPlaylist,
                errorMessage = importErrorMessage,
                onDismiss = {
                    importJob?.cancel()
                    isImportingPlaylist = false
                    importErrorMessage = null
                    playlistSheetStage = 0
                },
                onAddFromUrl = { url, userAgent ->
                    val validationError = PlaylistImporter.validateUrl(url)
                    if (validationError != null) {
                        importErrorMessage = validationError
                    } else {
                        runPlaylistImport {
                            PlaylistImporter.importFromUrl(context, url, userAgent, mediaType = selectedMediaTab)
                        }
                    }
                },
                onChooseLocalFile = {
                    importErrorMessage = null
                    m3uPickerLauncher.launch(arrayOf("*/*"))
                },
                onInputChanged = { if (importErrorMessage != null) importErrorMessage = null }
            )
        }

        if (playlistSheetStage == 4) {
            AddArchivePlaylistSheet(
                isDark = isDark,
                glassBlurTransparency = uiState.glassBlurTransparency,
                isImporting = isImportingPlaylist,
                errorMessage = importErrorMessage,
                onDismiss = {
                    importJob?.cancel()
                    isImportingPlaylist = false
                    importErrorMessage = null
                    playlistSheetStage = 0
                },
                onAddFromLink = { url, playlistName, userAgent ->
                    val validationError = PlaylistImporter.validateUrl(url)
                    if (validationError != null) {
                        importErrorMessage = validationError
                    } else {
                        runPlaylistImport {
                            PlaylistImporter.importFromArchiveUrl(context, url, playlistName, userAgent)
                        }
                    }
                },
                onChooseFile = {
                    importErrorMessage = null
                    archivePickerLauncher.launch(arrayOf("*/*"))
                },
                onInputChanged = { if (importErrorMessage != null) importErrorMessage = null }
            )
        }

        // Rename Playlist Dialog
        if (showRenameDialog && renamePlaylistTargetId != null) {
            RenameDialog(
                title = "Rename Playlist",
                initialText = renamePlaylistName,
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.2f, 1f),
                onDismiss = {
                    showRenameDialog = false
                    renamePlaylistTargetId = null
                },
                onConfirm = { newName ->
                    val targetId = renamePlaylistTargetId
                    showRenameDialog = false
                    renamePlaylistTargetId = null
                    if (targetId != null && newName.isNotBlank()) {
                        PlaylistManager.renamePlaylist(context, targetId, newName)
                        selectedPlaylistIds.clear()
                        refreshPlaylists()
                        Toast.makeText(context, "Playlist renamed to $newName", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        // Rename Video in Playlist Dialog
        if (showRenameVideoDialog && videoToRename != null) {
            val currentTargetVideo = videoToRename!!
            RenameDialog(
                title = "Rename Video",
                initialText = renameVideoNameText,
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.2f, 1f),
                onDismiss = {
                    showRenameVideoDialog = false
                    videoToRename = null
                },
                onConfirm = { newBaseName ->
                    showRenameVideoDialog = false
                    val srcFile = File(currentTargetVideo.path)
                    val ext = srcFile.extension
                    val finalFileName = if (ext.isNotBlank()) "$newBaseName.$ext" else newBaseName
                    videoToRename = null

                    coroutineScope.launch(Dispatchers.IO) {
                        val success = VideoFileManager.renameVideo(context, currentTargetVideo, finalFileName)
                        withContext(Dispatchers.Main) {
                            if (success) {
                                Toast.makeText(context, "Video renamed to $finalFileName", Toast.LENGTH_SHORT).show()
                                selectedVideoPaths.clear()
                                refreshPlaylists()
                            } else {
                                Toast.makeText(context, "Failed to rename video file", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            )
        }
    }
}

/**
 * Clean Playlist Card matching Home Screen folder cards:
 * - ModernFolderIcon on the left
 * - Name and badges in the middle
 * - Selected state with gradient border and elevated shadow
 * - Clean layout without any play button at the end
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistCard(
    playlist: CustomPlaylist,
    isDark: Boolean,
    visibleFields: VisibleFields = VisibleFields(),
    videoItems: List<VideoItem> = emptyList(),
    audioItems: List<AudioTrackItem> = emptyList(),
    isSelected: Boolean = false,
    isRenaming: Boolean = false,
    onConfirmRename: ((String) -> Unit)? = null,
    onCancelRename: (() -> Unit)? = null,
    segmentPosition: SegmentPosition? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) {
        if (isSelected) Color(0xFF1E1B4B).copy(alpha = 0.90f) else DarkGlassSurface
    } else {
        if (isSelected) Color(0xFFEEF2FF).copy(alpha = 0.95f) else LightGlassSurface
    }
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val expressive = LocalMaterial3Expressive.current
    val cardShape = if (segmentPosition != null) {
        rememberSegmentShape(segmentPosition, outer = 24.dp, inner = 6.dp, originalCorner = 16.dp)
    } else {
        RoundedCornerShape(if (expressive) 20.dp else 16.dp)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .cardSurface(shape = cardShape) {
                if (!expressive) {
                    this
                        .shadow(
                            elevation = if (isSelected) 8.dp else 0.dp,
                            shape = cardShape,
                            ambientColor = AccentSkyBlue.copy(alpha = 0.35f),
                            spotColor = AccentPink.copy(alpha = 0.45f)
                        )
                        .clip(cardShape)
                        .background(com.example.ui.components.cardTone(cardBg))
                        .border(1.dp, borderColor, cardShape)
                } else {
                    this
                        .liquidGlassOr(
                            enabled = LocalLiquidGlass.current,
                            shape = cardShape,
                            fallbackBg = com.example.ui.components.cardTone(cardBg),
                            fallbackBorder = BorderStroke(1.dp, borderColor),
                            borderColor = borderColor,
                            isDark = isDark
                        )
                }
            }
            .selectionFrame(isSelected = isSelected, shape = cardShape, isDark = isDark)
            .clip(cardShape)
            .then(if (!isRenaming) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier)
            .padding(14.dp)
            .testTag("playlist_card_${playlist.id}")
    ) {
        com.example.ui.components.SelectionCheckBadge(
            visible = isSelected,
            size = 20.dp,
            modifier = Modifier.align(Alignment.TopEnd)
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ModernFolderIcon(
                isCustom = true,
                newCount = playlist.videoPaths.size,
                showBadge = false,
                showNewBadge = false,
                isDark = isDark,
                isSelected = isSelected,
                size = com.example.ui.components.folderRowIconSize(),
                glyphType = if (playlist.isAudio) FolderGlyphType.AUDIO else FolderGlyphType.PLAYLIST,
                iconKind = when {
                    com.example.util.FavouritesFolder.isFavouritesId(playlist.id) -> com.example.ui.components.FolderIconKind.HEART
                    playlist.isAudio -> com.example.ui.components.FolderIconKind.PLAYLIST_AUDIO
                    else -> com.example.ui.components.FolderIconKind.PLAYLIST_VIDEO
                }
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                if (isRenaming) {
                    InlineRenameField(
                        initialText = playlist.name,
                        onConfirm = { onConfirmRename?.invoke(it) },
                        onCancel = { onCancelRename?.invoke() },
                        isDark = isDark,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = playlist.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = if (visibleFields.showFullName) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                if (visibleFields.showPath) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = playlist.videoPaths.firstOrNull()?.let { File(it).parent ?: it } ?: "",
                        fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isRenaming) {
                    val playlistVideos = videoItems.filter { playlist.videoPaths.contains(it.path) }
                    val playlistAudio = audioItems.filter { playlist.videoPaths.contains(it.path) }
                    val totalDurationMs = if (playlist.isAudio) playlistAudio.sumOf { it.durationMs } else playlistVideos.sumOf { it.durationMs }
                    val totalSizeBytes = if (playlist.isAudio) playlistAudio.sumOf { it.sizeBytes } else playlistVideos.sumOf { it.sizeBytes }
                    val resolution = playlistVideos.map { it.resolution }.firstOrNull { it.isNotBlank() } ?: ""
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Permanent Online Field for Online Playlist folders:
                        if (playlist.isOnlineFolder) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(if (isDark) Color(0xFF064E3B).copy(alpha = 0.70f) else Color(0xFFD1FAE5))
                                    .border(1.dp, if (isDark) Color(0xFF10B981) else Color(0xFF059669), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyledIcon(
                                        imageVector = Icons.Filled.Cloud,
                                        contentDescription = "Online",
                                        tint = if (isDark) Color(0xFF34D399) else Color(0xFF065F46),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Online",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color(0xFF34D399) else Color(0xFF065F46)
                                    )
                                }
                            }
                        }
                        if (visibleFields.showVideoCount) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(1.dp, if (isDark) Neutral.D334155 else Neutral.E2E8F0, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyledIcon(
                                        imageVector = if (playlist.isAudio) Icons.Filled.MusicNote else Icons.Outlined.Movie,
                                        contentDescription = null,
                                        tint = AccentSkyBlue,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (playlist.isAudio) "${playlist.videoPaths.size} Audio" else "${playlist.videoPaths.size} Videos",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText
                                    )
                                }
                            }
                        }
                        if (visibleFields.showDuration && totalDurationMs > 0L) {
                            MetaPill(text = formatDuration(totalDurationMs), primaryText = primaryText, secondaryText = secondaryText, isDark = isDark)
                        }
                        if (visibleFields.showResolution && resolution.isNotBlank()) {
                            MetaPill(text = resolution, primaryText = primaryText, secondaryText = secondaryText, isDark = isDark)
                        }
                        if (visibleFields.showDate) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(1.dp, if (isDark) Neutral.D334155 else Neutral.E2E8F0, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(text = playlist.formattedDate, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun MetaPill(text: String, primaryText: Color, secondaryText: Color, isDark: Boolean) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(8.dp))
            .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
            .border(1.dp, if (isDark) Neutral.D334155 else Neutral.E2E8F0, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
    }
}
