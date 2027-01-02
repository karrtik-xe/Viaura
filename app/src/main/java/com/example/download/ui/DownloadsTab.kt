package com.example.ui.screens


import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.DeleteConfirmSheet
import com.example.ui.components.DirectoryPickerAction
import com.example.ui.components.FloatingDirectoryPickerSheet
import com.example.ui.components.LayoutMode
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.StyledIcon
import com.example.ui.components.VideoItemCard
import com.example.ui.components.VideoItemGridCard
import com.example.player.AudioPlaybackManager
import com.example.ui.components.VisibleFields
import com.example.ui.state.ThumbnailQuality
import com.example.ui.state.ThumbnailStrategy
import com.example.ui.state.UiState
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.DownloadItem
import com.example.util.DownloadManager
import com.example.util.DownloadStatus
import com.example.util.DownloadStore
import com.example.util.MediaMetadataExtractor
import com.example.util.VideoFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Downloads Screen: Completely redesigned to match folder UI 1:1.
 * - Supports List and Grid views identical to folder VideoItemCard / VideoItemGridCard.
 * - Multi-select mode uses the common Info action in the top bar and four bottom actions (Rename, Delete, Move, Copy).
 * - Full Search, Sort (Name, Date, Size, Duration), and View options.
 * - In-progress downloads render matching cards with real-time speed, progress, pause/resume/stop.
 * - MediaInformationScreen support for both video and audio items.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsTabContent(
    isDark: Boolean,
    searchQuery: String,
    sortField: SortField,
    sortDirection: SortDirection,
    layoutMode: LayoutMode,
    visibleFields: VisibleFields,
    thumbnailStrategy: ThumbnailStrategy,
    thumbnailQuality: ThumbnailQuality,
    thumbnailFallbackSecond: Int,
    showNetworkThumbnails: Boolean,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    uiState: UiState = UiState(),
    onSelectionModeChange: ((
        inSelection: Boolean,
        count: Int,
        onClear: () -> Unit,
        onSelectAll: () -> Unit,
        onShare: () -> Unit,
        onInfo: () -> Unit
    ) -> Unit)? = null,
    // When set, the full-page "Media Information & Extractor" screen is shown by the parent (HomeScreen), exactly like a
    // video opened from a folder (full screen, same header, same Settings button) instead of inside this tab's content area.
    onShowMediaInfo: ((VideoItem) -> Unit)? = null,
    // The opened series folder lives in the parent (HomeScreen) so its name + count show in the top bar.
    openFolder: String? = null,
    onOpenFolderChange: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        DownloadStore.init(context)
    }

    val allDownloads by DownloadStore.items.collectAsState()

    // Duration and resolution cache for completed download items to ensure 60fps scrolling
    val durationCache = remember { mutableStateMapOf<String, Long>() }
    val resolutionCache = remember { mutableStateMapOf<String, String>() }
    // Subtitle formats of downloaded videos / lyrics flag of downloaded songs (for the indicator chips)
    val subtitleCache = remember { mutableStateMapOf<String, List<String>>() }
    val lyricsCache = remember { mutableStateMapOf<String, Boolean>() }

    // Multi-selection state
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    val isSelectionMode = selectedIds.isNotEmpty()
    // opened series folder (null = the main list): state is owned by the parent, see openFolder / onOpenFolderChange
    LaunchedEffect(openFolder, allDownloads) {
        val open = openFolder
        if (open != null && allDownloads.none { it.group == open }) onOpenFolderChange(null)
    }

    // Dialog & overlay states
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var itemToRename by remember { mutableStateOf<DownloadItem?>(null) }
    var showDirectoryPicker by remember { mutableStateOf(false) }
    var directoryPickerAction by remember { mutableStateOf(DirectoryPickerAction.MOVE) }
    var selectedMediaForInfo by remember { mutableStateOf<VideoItem?>(null) }

    // Move/Copy progress state
    var isMoveCopyInProgress by remember { mutableStateOf(false) }
    var moveCopyProgressFraction by remember { mutableFloatStateOf(0f) }
    var moveCopyItemName by remember { mutableStateOf("") }
    var moveCopyCompletedCount by remember { mutableIntStateOf(0) }
    var moveCopyTotalCount by remember { mutableIntStateOf(0) }

    val completedKey = remember(allDownloads) {
        allDownloads.filter { it.status == DownloadStatus.COMPLETED }.map { "${it.id}:${it.filePath}:${it.fileUri}" }
    }

    // Remove deleted items from selection and prune completed items whose files were deleted from their folder
    LaunchedEffect(completedKey) {
        val existingIds = allDownloads.map { it.id }.toSet()
        if (selectedIds.any { it !in existingIds }) {
            selectedIds = selectedIds.filter { it in existingIds }.toSet()
        }
        val completedToCheck = allDownloads.filter { it.status == DownloadStatus.COMPLETED }
        if (completedToCheck.isNotEmpty()) {
            val missingIds = withContext(Dispatchers.IO) {
                completedToCheck.filter { !com.example.util.DownloadFileSaver.exists(context, it) }.map { it.id }
            }
            if (missingIds.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    missingIds.forEach { DownloadStore.remove(context, it) }
                }
            }
        }
    }

    // Probe subtitles (videos) and lyrics (songs) of completed downloads in the background
    LaunchedEffect(completedKey) {
        withContext(Dispatchers.IO) {
            allDownloads.forEach { item ->
                if (item.status != DownloadStatus.COMPLETED) return@forEach
                val file = item.filePath?.let { File(it) }
                if (file == null || !file.exists()) return@forEach
                if (item.isAudio) {
                    if (!lyricsCache.containsKey(item.id)) lyricsCache[item.id] = downloadHasLyrics(file)
                } else if (!subtitleCache.containsKey(item.id)) {
                    subtitleCache[item.id] = try {
                        MediaMetadataExtractor.extractMetadata(
                            filePath = file.absolutePath,
                            context = context,
                            uri = item.fileUri?.let { Uri.parse(it) },
                            displayName = file.name,
                            sizeBytes = file.length(),
                            dateModified = file.lastModified() / 1000L
                        ).effectiveSubtitleFormats
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
            }
        }
    }

    // Probe duration and resolution asynchronously in background for completed files
    LaunchedEffect(completedKey) {
        withContext(Dispatchers.IO) {
            allDownloads.forEach { item ->
                if (item.status == DownloadStatus.COMPLETED && !durationCache.containsKey(item.id)) {
                    val file = item.filePath?.let { File(it) }
                    if (file != null && file.exists()) {
                        var retriever: MediaMetadataRetriever? = null
                        try {
                            retriever = MediaMetadataRetriever()
                            retriever.setDataSource(file.absolutePath)
                            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            val dur = durStr?.toLongOrNull() ?: 0L
                            durationCache[item.id] = dur

                            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                            val res = if (height >= 2160 || width >= 3840) "4K"
                            else if (height >= 1440 || width >= 2560) "2K"
                            else if (height >= 1080 || width >= 1920) "1080p"
                            else if (height >= 720 || width >= 1280) "720p"
                            else if (height >= 480 || width >= 640) "480p"
                            else if (height > 0) "${height}p"
                            else (Regex("""\b(\d{3,4}p|4K|8K)\b""", RegexOption.IGNORE_CASE).find(item.detail ?: "")?.value ?: "")
                            resolutionCache[item.id] = res
                        } catch (_: Throwable) {
                            durationCache[item.id] = 0L
                        } finally {
                            try { retriever?.release() } catch (_: Throwable) {}
                        }
                    } else {
                        durationCache[item.id] = 0L
                    }
                }
            }
        }
    }

    // Helper: Map DownloadItem to VideoItem
    fun downloadToVideoItem(item: DownloadItem): VideoItem {
        val file = item.filePath?.let { File(it) }
        val uri = item.fileUri?.let { Uri.parse(it) }
            ?: (if (file != null && file.exists()) Uri.fromFile(file) else Uri.parse(item.source))
        val sizeBytes = if (file != null && file.exists()) file.length() else item.totalBytes
        val dateModified = (if (file != null && file.exists()) file.lastModified() else item.createdAt) / 1000L
        val name = file?.name ?: item.title
        val dur = durationCache[item.id] ?: 0L
        val res = resolutionCache[item.id] ?: (Regex("""\b(\d{3,4}p|4K|8K)\b""", RegexOption.IGNORE_CASE).find(item.detail ?: "")?.value ?: "")
        val indicatorFormats = if (item.isAudio) {
            if (lyricsCache[item.id] == true) listOf("Lyrics") else emptyList()
        } else {
            subtitleCache[item.id] ?: emptyList()
        }

        return VideoItem(
            id = -(kotlin.math.abs(("download:" + item.id).hashCode().toLong())) - 1L,
            uri = uri,
            displayName = name,
            path = item.filePath ?: uri.toString(),
            sizeBytes = sizeBytes,
            durationMs = dur,
            dateModified = dateModified,
            resolution = res,
            isOnline = false,
            thumbnailUrl = item.thumbnailUrl,
            subtitleFormats = indicatorFormats,
            hasSubtitles = indicatorFormats.isNotEmpty()
        )
    }

    // Filter by search query
    val query = searchQuery.trim()
    val filteredItems = remember(allDownloads, query, openFolder) {
        val inScope = when {
            openFolder != null -> allDownloads.filter { it.group == openFolder }
            // main list: a series' episodes live inside its folder (a search still finds them one by one)
            query.isEmpty() -> allDownloads.filter { it.group.isNullOrBlank() }
            else -> allDownloads
        }
        if (query.isEmpty()) {
            inScope
        } else {
            inScope.filter {
                it.group.orEmpty().contains(query, ignoreCase = true) ||
                        it.title.contains(query, ignoreCase = true) ||
                        it.subtitle.orEmpty().contains(query, ignoreCase = true) ||
                        it.filePath.orEmpty().contains(query, ignoreCase = true) ||
                        it.detail.orEmpty().contains(query, ignoreCase = true)
            }
        }
    }

    // Sort by sortField and sortDirection
    val sortedItems = remember(filteredItems, sortField, sortDirection, durationCache.toMap()) {
        val comparator = when (sortField) {
            SortField.TITLE -> compareBy<DownloadItem> { it.title.lowercase(Locale.ROOT) }
            SortField.DATE -> compareBy { it.createdAt }
            SortField.SIZE -> compareBy { it.totalBytes }
            SortField.DURATION -> compareBy { durationCache[it.id] ?: 0L }
            else -> compareBy { it.createdAt }
        }
        if (sortDirection == SortDirection.DESCENDING) {
            filteredItems.sortedWith(comparator.reversed())
        } else {
            filteredItems.sortedWith(comparator)
        }
    }

    // Keep audio and video queues separate so a downloaded song can never be sent to the video player.
    val completedVideoItems = remember(sortedItems, durationCache.toMap(), resolutionCache.toMap(), subtitleCache.toMap(), lyricsCache.toMap()) {
        sortedItems.filter { it.status == DownloadStatus.COMPLETED && !it.isAudio }.map { downloadToVideoItem(it) }
    }
    val completedAudioItems = remember(sortedItems) {
        sortedItems.filter { it.status == DownloadStatus.COMPLETED && it.isAudio }
    }
    val completedAudioTracks = remember(completedAudioItems, durationCache.toMap()) {
        completedAudioItems.map { item -> downloadToAudioTrack(item, durationCache[item.id] ?: 0L) }
    }

    fun playDownloadedItem(item: DownloadItem) {
        // Written to the crash report: if the app dies right after this tap, the next report shows which file it was.
        val tapFile = item.filePath?.let { File(it) }
        com.example.util.CrashReporter.breadcrumb(
            "Downloads tap: \"${item.title}\" audio=${item.isAudio} status=${item.status} type=${item.sourceType} " +
                "path=${item.filePath} exists=${tapFile?.isFile} size=${tapFile?.length()} uri=${item.fileUri}"
        )
        // A finished download whose file is gone / empty must never be handed to the player (it would open the web source or an empty path).
        if ((tapFile == null || !tapFile.isFile || tapFile.length() <= 0L) && item.fileUri.isNullOrBlank()) {
            android.widget.Toast.makeText(context, "This file is missing or empty", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (item.isAudio) {
            val track = completedAudioTracks.firstOrNull { it.id == downloadAudioId(item.id) }
                ?: downloadToAudioTrack(item, durationCache[item.id] ?: 0L)
            val queue = completedAudioTracks.ifEmpty { listOf(track) }
            AudioPlaybackManager.openFullScreen()
            AudioPlaybackManager.playTrack(context, track, queue)
        } else {
            val videoItem = downloadToVideoItem(item)
            onPlayVideo(videoItem, completedVideoItems.ifEmpty { listOf(videoItem) })
        }
    }

    val processingItems = sortedItems.filter { it.isActive }
    val otherDownloadItems = sortedItems.filter { it.status != DownloadStatus.COMPLETED && !it.isActive }
    val downloadedItems = sortedItems.filter { it.status == DownloadStatus.COMPLETED }
    val folderEntries: List<DownloadsContentEntry.Folder> = remember(allDownloads, openFolder, query) {
        if (openFolder != null || query.isNotEmpty()) emptyList()
        else allDownloads.filter { !it.group.isNullOrBlank() }.groupBy { it.group.orEmpty() }.map { (name, list) ->
            DownloadsContentEntry.Folder(
                name = name,
                total = list.size,
                active = list.count { it.isActive },
                thumbnailUrl = list.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
            ) to (list.maxOfOrNull { it.createdAt } ?: 0L)
        }.sortedByDescending { it.second }.map { it.first }
    }
    val sectionedItems: List<DownloadsContentEntry> = remember(processingItems, otherDownloadItems, downloadedItems, folderEntries, openFolder) {
        buildList<DownloadsContentEntry> {
            // (the folder name no longer gets its own row: it is shown in the top bar)
            if (folderEntries.isNotEmpty()) {
                add(DownloadsContentEntry.Section("Folders (${folderEntries.size})", "section_folders"))
                folderEntries.forEach { add(it) }
            }
            if (processingItems.isNotEmpty()) {
                add(DownloadsContentEntry.Section("Processing (${processingItems.size})", "section_processing"))
                processingItems.forEach { add(DownloadsContentEntry.Media(it)) }
            }
            if (otherDownloadItems.isNotEmpty()) {
                add(DownloadsContentEntry.Section("Other downloads (${otherDownloadItems.size})", "section_other"))
                otherDownloadItems.forEach { add(DownloadsContentEntry.Media(it)) }
            }
            if (downloadedItems.isNotEmpty()) {
                add(DownloadsContentEntry.Section("Downloaded (${downloadedItems.size})", "section_downloaded"))
                downloadedItems.forEach { add(DownloadsContentEntry.Media(it)) }
            }
        }
    }

    // Share action
    fun shareSelectedItems() {
        val completedSelected = sortedItems
            .filter { it.id in selectedIds && it.status == DownloadStatus.COMPLETED && !it.isAudio }
            .map { downloadToVideoItem(it) }
        if (completedSelected.isNotEmpty()) {
            VideoFileManager.shareVideos(context, completedSelected)
        } else {
            Toast.makeText(context, "No completed videos to share", Toast.LENGTH_SHORT).show()
        }
    }

    // Toggle single item selection
    fun toggleSelection(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    // Select all / clear
    fun toggleSelectAll() {
        selectedIds = if (selectedIds.size == sortedItems.size) {
            emptySet()
        } else {
            sortedItems.map { it.id }.toSet()
        }
    }

    // Info action for selected item
    fun openInfoForSelected() {
        if (selectedIds.size == 1) {
            val item = sortedItems.firstOrNull { it.id in selectedIds }
            if (item != null) {
                val infoItem = downloadToVideoItem(item)
                if (onShowMediaInfo != null) onShowMediaInfo(infoItem) else selectedMediaForInfo = infoItem
                // Match folder behavior: the full-page information screen replaces the selection toolbar.
                selectedIds = emptySet()
            }
        }
    }

    // Notify parent HomeScreen of selection mode changes (so top bar switches to SelectionTopBar)
    LaunchedEffect(isSelectionMode, selectedIds.size, sortedItems.size) {
        onSelectionModeChange?.invoke(
            isSelectionMode,
            selectedIds.size,
            { selectedIds = emptySet() },
            { toggleSelectAll() },
            { shareSelectedItems() },
            { openInfoForSelected() }
        )
    }

    // Handle back button when in selection mode or when info screen is open
    BackHandler(enabled = isSelectionMode && selectedMediaForInfo == null) {
        selectedIds = emptySet()
    }

    BackHandler(enabled = openFolder != null && !isSelectionMode && selectedMediaForInfo == null) {
        onOpenFolderChange(null)
    }

    val primaryColor = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryColor = if (isDark) DarkTextSecondary else LightTextSecondary
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    Box(modifier = modifier.fillMaxSize()) {
        if (sortedItems.isEmpty() && folderEntries.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 48.dp, start = 32.dp, end = 32.dp)
                ) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_download_minimalistic,
                        contentDescription = null,
                        tint = secondaryColor.copy(alpha = 0.6f),
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = if (query.isNotEmpty()) "No matching downloads" else "No downloads yet",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryColor
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (query.isNotEmpty()) "Try a different search term" else "Downloaded videos and audio will appear here.",
                        fontSize = 13.sp,
                        color = secondaryColor
                    )
                }
            }
        } else {
            // Match the spacing used by regular folders, with processing items above downloaded media.
            val contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 96.dp)

            if (layoutMode == LayoutMode.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = sectionedItems,
                        key = { it.stableKey },
                        span = { entry -> if (entry !is DownloadsContentEntry.Media) GridItemSpan(maxLineSpan) else GridItemSpan(1) }
                    ) { entry ->
                        when (entry) {
                            is DownloadsContentEntry.Section -> DownloadsSectionHeader(entry.title, isDark)
                            is DownloadsContentEntry.Folder -> DownloadsFolderCard(entry, isDark) { onOpenFolderChange(entry.name) }
                            is DownloadsContentEntry.FolderHeader -> DownloadsFolderHeaderRow(entry.name, isDark) { onOpenFolderChange(null) }
                            is DownloadsContentEntry.Media -> {
                                val item = entry.item
                                val isSelected = item.id in selectedIds
                                if (item.status == DownloadStatus.COMPLETED) {
                                    val videoItem = downloadToVideoItem(item)
                                    VideoItemGridCard(
                                        video = videoItem,
                                        isDark = isDark,
                                        visibleFields = if (item.isAudio) visibleFields.copy(showSubtitleIndicator = visibleFields.showLyrics) else visibleFields,
                                        isSelected = isSelected,
                                        onClick = {
                                            if (isSelectionMode) toggleSelection(item.id) else playDownloadedItem(item)
                                        },
                                        onLongClick = { toggleSelection(item.id) },
                                        thumbnailStrategy = thumbnailStrategy,
                                        thumbnailQuality = thumbnailQuality,
                                        thumbnailFallbackSecond = thumbnailFallbackSecond,
                                        showNetworkThumbnails = showNetworkThumbnails,
                                        onThumbnailClick = if (uiState.tapThumbnailToSelect) ({ toggleSelection(item.id) }) else null
                                    )
                                } else {
                                    DownloadingGridCard(
                                        item = item,
                                        isDark = isDark,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        onToggleSelect = { toggleSelection(item.id) },
                                        onLongClick = { toggleSelection(item.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(
                        if (isSelectionMode && com.example.ui.components.LocalMaterial3Expressive.current) 4.dp
                        else com.example.ui.components.expressiveListSpacing()
                    )
                ) {
                    itemsIndexed(
                        items = sectionedItems,
                        key = { _, it -> it.stableKey }
                    ) { idx, entry ->
                        val prevSame = idx > 0 && sectionedItems[idx - 1].javaClass == entry.javaClass
                        val nextSame = idx < sectionedItems.lastIndex && sectionedItems[idx + 1].javaClass == entry.javaClass
                        val segPos = when {
                            !prevSame && !nextSame -> com.example.ui.components.SegmentPosition.Single
                            !prevSame -> com.example.ui.components.SegmentPosition.First
                            !nextSame -> com.example.ui.components.SegmentPosition.Last
                            else -> com.example.ui.components.SegmentPosition.Middle
                        }
                        when (entry) {
                            is DownloadsContentEntry.Section -> DownloadsSectionHeader(entry.title, isDark)
                            is DownloadsContentEntry.Folder -> DownloadsFolderCard(entry, isDark, segPos) { onOpenFolderChange(entry.name) }
                            is DownloadsContentEntry.FolderHeader -> DownloadsFolderHeaderRow(entry.name, isDark) { onOpenFolderChange(null) }
                            is DownloadsContentEntry.Media -> {
                                val item = entry.item
                                val isSelected = item.id in selectedIds
                                if (item.status == DownloadStatus.COMPLETED) {
                                    val videoItem = downloadToVideoItem(item)
                                    VideoItemCard(
                                        video = videoItem,
                                        isDark = isDark,
                                        visibleFields = if (item.isAudio) visibleFields.copy(showSubtitleIndicator = visibleFields.showLyrics) else visibleFields,
                                        isSelected = isSelected,
                                        segmentPosition = segPos,
                                        onClick = {
                                            if (isSelectionMode) toggleSelection(item.id) else playDownloadedItem(item)
                                        },
                                        onLongClick = { toggleSelection(item.id) },
                                        thumbnailStrategy = thumbnailStrategy,
                                        thumbnailQuality = thumbnailQuality,
                                        thumbnailFallbackSecond = thumbnailFallbackSecond,
                                        showNetworkThumbnails = showNetworkThumbnails,
                                        onThumbnailClick = if (uiState.tapThumbnailToSelect) ({ toggleSelection(item.id) }) else null
                                    )
                                } else {
                                    DownloadingListCard(
                                        item = item,
                                        isDark = isDark,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        segmentPosition = segPos,
                                        onToggleSelect = { toggleSelection(item.id) },
                                        onLongClick = { toggleSelection(item.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Bottom Action Bar in Selection Mode
        AnimatedVisibility(
            visible = isSelectionMode && selectedMediaForInfo == null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        ) {
            val canRename = selectedIds.size == 1
            val canDelete = selectedIds.isNotEmpty()
            val hasCompletedSelected = selectedIds.any { id ->
                sortedItems.any { it.id == id && it.status == DownloadStatus.COMPLETED }
            }

            BottomSelectionBar(
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                canRename = canRename,
                canDelete = canDelete,
                canMove = hasCompletedSelected,
                canCopy = hasCompletedSelected,
                canPlaylist = selectedIds.size == 1,
                playlistIcon = Icons.Outlined.Info,
                onRename = {
                    if (selectedIds.size == 1) {
                        itemToRename = sortedItems.firstOrNull { it.id in selectedIds }
                        showRenameDialog = true
                    }
                },
                onDelete = {
                    if (selectedIds.isNotEmpty()) {
                        showDeleteConfirm = true
                    }
                },
                onMove = {
                    directoryPickerAction = DirectoryPickerAction.MOVE
                    showDirectoryPicker = true
                },
                onCopy = {
                    directoryPickerAction = DirectoryPickerAction.COPY
                    showDirectoryPicker = true
                },
                onPlaylist = {
                    openInfoForSelected()
                },
                showPlaylist = false
            )
        }
    }

    // Rename Dialog
    if (showRenameDialog && itemToRename != null) {
        val currentItem = itemToRename!!
        RenameDialog(
            title = "Rename Download",
            initialText = currentItem.title,
            isDark = isDark,
            alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
            onDismiss = {
                showRenameDialog = false
                itemToRename = null
            },
            onConfirm = { newName ->
                showRenameDialog = false
                val trimmed = newName.trim()
                if (trimmed.isNotBlank() && trimmed != currentItem.title) {
                    coroutineScope.launch(Dispatchers.IO) {
                        val file = currentItem.filePath?.let { File(it) }
                        var newPath = currentItem.filePath
                        var newUri = currentItem.fileUri

                        if (file != null && file.exists()) {
                            val ext = file.extension
                            val targetFileName = if (trimmed.endsWith(".$ext", ignoreCase = true)) trimmed else "$trimmed.$ext"
                            val dest = File(file.parentFile, targetFileName)
                            if (!dest.exists() || dest.absolutePath == file.absolutePath) {
                                val success = try {
                                    java.nio.file.Files.move(file.toPath(), dest.toPath())
                                    true
                                } catch (_: Exception) {
                                    file.renameTo(dest)
                                }
                                if (success) {
                                    newPath = dest.absolutePath
                                    newUri = Uri.fromFile(dest).toString()
                                }
                            }
                        }

                        DownloadStore.update(context, currentItem.id, persist = true) {
                            it.copy(
                                title = trimmed,
                                filePath = newPath,
                                fileUri = newUri
                            )
                        }

                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Renamed to $trimmed", Toast.LENGTH_SHORT).show()
                            selectedIds = emptySet()
                            itemToRename = null
                        }
                    }
                }
            }
        )
    }

    // Delete Confirmation Sheet
    if (showDeleteConfirm) {
        val namesToDelete = sortedItems.filter { it.id in selectedIds }.map { it.title }
        DeleteConfirmSheet(
            title = "Remove ${selectedIds.size} ${if (selectedIds.size == 1) "download" else "downloads"}?",
            message = "Finished files will stay in your folder — only the download list entry will be removed. Unfinished downloads will be cancelled.",
            itemNames = namesToDelete,
            isDark = isDark,
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                val idsToRemove = selectedIds
                selectedIds = emptySet()
                coroutineScope.launch(Dispatchers.IO) {
                    idsToRemove.forEach { id ->
                        DownloadManager.remove(context, id)
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "${idsToRemove.size} ${if (idsToRemove.size == 1) "download" else "downloads"} removed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    // Directory Picker for Move & Copy
    if (showDirectoryPicker) {
        val completedSelected = sortedItems
            .filter { it.id in selectedIds && it.status == DownloadStatus.COMPLETED }
            .map { downloadToVideoItem(it) }

        FloatingDirectoryPickerSheet(
            action = directoryPickerAction,
            itemCount = completedSelected.size,
            itemDescription = "downloads",
            isDark = isDark,
            onConfirmTargetDir = { targetDir ->
                showDirectoryPicker = false
                val isMove = directoryPickerAction == DirectoryPickerAction.MOVE
                isMoveCopyInProgress = true

                coroutineScope.launch(Dispatchers.IO) {
                    if (isMove) {
                        VideoFileManager.moveVideos(
                            context = context,
                            videos = completedSelected,
                            destDir = targetDir
                        ) { frac, done, tot, currentName ->
                            moveCopyProgressFraction = frac
                            moveCopyCompletedCount = (done / (1024 * 1024)).toInt()
                            moveCopyTotalCount = (tot / (1024 * 1024)).toInt()
                            moveCopyItemName = currentName
                        }

                        // Update paths in DownloadStore
                        completedSelected.forEach { vid ->
                            val originalItem = sortedItems.firstOrNull { it.filePath == vid.path }
                            if (originalItem != null) {
                                val destFile = File(targetDir, File(vid.path).name)
                                DownloadStore.update(context, originalItem.id, persist = true) {
                                    it.copy(
                                        filePath = destFile.absolutePath,
                                        fileUri = Uri.fromFile(destFile).toString()
                                    )
                                }
                            }
                        }
                    } else {
                        VideoFileManager.copyVideos(
                            context = context,
                            videos = completedSelected,
                            destDir = targetDir
                        ) { frac, done, tot, currentName ->
                            moveCopyProgressFraction = frac
                            moveCopyCompletedCount = (done / (1024 * 1024)).toInt()
                            moveCopyTotalCount = (tot / (1024 * 1024)).toInt()
                            moveCopyItemName = currentName
                        }
                    }

                    withContext(Dispatchers.Main) {
                        isMoveCopyInProgress = false
                        selectedIds = emptySet()
                        val actStr = if (isMove) "Moved" else "Copied"
                        Toast.makeText(context, "$actStr ${completedSelected.size} files to ${targetDir.name}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { showDirectoryPicker = false }
        )
    }

    // Media Details Full Screen Overlay (for both Video and Audio)
    if (selectedMediaForInfo != null) {
        MediaInformationScreen(
            video = selectedMediaForInfo!!,
            uiState = uiState,
            onBack = { selectedMediaForInfo = null }
        )
    }
}
