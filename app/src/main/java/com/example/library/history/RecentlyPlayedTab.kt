package com.example.ui.screens

import com.example.ui.theme.Neutral

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioPlaybackManager
import com.example.ui.components.LayoutMode
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.StyledIcon
import com.example.ui.components.ViewMode
import com.example.ui.components.VisibleFields
import com.example.ui.state.UiState
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.AudioPlaybackHistoryManager
import com.example.util.AudioPlaybackResume
import com.example.util.PlaybackHistoryManager
import com.example.util.VideoPlaybackRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class RecentsFolder(
    val name: String,
    val path: String,
    val records: List<VideoPlaybackRecord>,
    val totalDurationMs: Long,
    val totalWatchedMs: Long,
    val latestWatchedTimestamp: Long
)

@Composable
fun RecentlyPlayedTabContent(
    uiState: UiState,
    isDark: Boolean,
    allLibraryVideos: List<VideoItem>,
    searchQuery: String = "",
    sortField: SortField = SortField.DATE,
    sortDirection: SortDirection = SortDirection.DESCENDING,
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
    selectedFolder: RecentsFolder? = null,
    onSelectFolder: (RecentsFolder?) -> Unit = {},
    onFolderStateChange: (Boolean) -> Unit = {},
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val historyRecords = remember { mutableStateListOf<VideoPlaybackRecord>() }
    val audioHistoryRecords = remember { mutableStateListOf<AudioPlaybackResume>() }
    var selectedMediaTab by rememberSaveable { mutableStateOf(com.example.util.MediaSideMemory.get(context, com.example.util.MediaSideMemory.RECENTS)) }
    LaunchedEffect(selectedMediaTab) {
        com.example.util.MediaSideMemory.set(context, com.example.util.MediaSideMemory.RECENTS, selectedMediaTab)
    }
    var localSelectedFolder by remember { mutableStateOf<RecentsFolder?>(null) }
    val effectiveSelectedFolder = selectedFolder ?: localSelectedFolder

    fun setSelectedF(f: RecentsFolder?) {
        localSelectedFolder = f
        onSelectFolder(f)
    }

    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var showClearAudioConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(effectiveSelectedFolder) {
        onFolderStateChange(effectiveSelectedFolder != null)
    }

    BackHandler(enabled = effectiveSelectedFolder != null) {
        setSelectedF(null)
    }

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    fun refreshAudioHistory() {
        coroutineScope.launch(Dispatchers.IO) {
            val records = AudioPlaybackHistoryManager.getAllHistory(context)
            withContext(Dispatchers.Main) {
                audioHistoryRecords.clear()
                audioHistoryRecords.addAll(records)
            }
        }
    }

    fun refreshHistory() {
        coroutineScope.launch(Dispatchers.IO) {
            val records = PlaybackHistoryManager.getAllPlaybackRecords(context)
            withContext(Dispatchers.Main) {
                historyRecords.clear()
                historyRecords.addAll(records)
                if (effectiveSelectedFolder != null) {
                    val matching = historyRecords.filter {
                        val folderPath = File(it.path).parent ?: "Unknown"
                        folderPath == effectiveSelectedFolder.path
                    }
                    if (matching.isEmpty()) {
                        setSelectedF(null)
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshHistory()
        refreshAudioHistory()
    }

    LaunchedEffect(selectedMediaTab) {
        if (selectedMediaTab == "AUDIO") {
            refreshAudioHistory()
        } else {
            refreshHistory()
        }
    }

    val filteredRecords = remember(historyRecords.toList(), searchQuery) {
        if (searchQuery.isBlank()) {
            historyRecords.toList()
        } else {
            historyRecords.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                        it.path.contains(searchQuery, ignoreCase = true) ||
                        (File(it.path).parent ?: "").contains(searchQuery, ignoreCase = true)
            }
        }
    }

    val sortedRecords: List<VideoPlaybackRecord> = remember(filteredRecords, contentSortField, contentSortDirection) {
        when (contentSortField) {
            SortField.TITLE -> if (contentSortDirection == SortDirection.ASCENDING) {
                filteredRecords.sortedBy { it.title.lowercase() }
            } else {
                filteredRecords.sortedByDescending { it.title.lowercase() }
            }
            SortField.DATE -> if (contentSortDirection == SortDirection.ASCENDING) {
                filteredRecords.sortedBy { it.lastWatchedTimestamp }
            } else {
                filteredRecords.sortedByDescending { it.lastWatchedTimestamp }
            }
            SortField.DURATION -> if (contentSortDirection == SortDirection.DESCENDING) filteredRecords.sortedByDescending { it.durationMs } else filteredRecords.sortedBy { it.durationMs }
            SortField.SIZE -> filteredRecords
            SortField.COUNT -> filteredRecords
        }
    }

    val filteredAudioRecords = remember(audioHistoryRecords.toList(), searchQuery) {
        if (searchQuery.isBlank()) {
            audioHistoryRecords.toList()
        } else {
            audioHistoryRecords.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                        it.artist.contains(searchQuery, ignoreCase = true) ||
                        it.album.contains(searchQuery, ignoreCase = true) ||
                        it.path.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    val sortedAudioRecords: List<AudioPlaybackResume> = remember(filteredAudioRecords, contentSortField, contentSortDirection) {
        when (contentSortField) {
            SortField.TITLE -> if (contentSortDirection == SortDirection.ASCENDING) {
                filteredAudioRecords.sortedBy { it.title.lowercase() }
            } else {
                filteredAudioRecords.sortedByDescending { it.title.lowercase() }
            }
            SortField.DATE -> if (contentSortDirection == SortDirection.ASCENDING) {
                filteredAudioRecords.sortedBy { it.lastWatchedTimestamp }
            } else {
                filteredAudioRecords.sortedByDescending { it.lastWatchedTimestamp }
            }
            SortField.DURATION -> if (contentSortDirection == SortDirection.DESCENDING) {
                filteredAudioRecords.sortedByDescending { it.durationMs }
            } else {
                filteredAudioRecords.sortedBy { it.durationMs }
            }
            else -> filteredAudioRecords
        }
    }

    // Grouping by folder for FOLDER mode (contains ONLY folders represented in recent playback history)
    val recentsFolders: List<RecentsFolder> = remember(sortedRecords) {
        sortedRecords.groupBy { record ->
            val f = File(record.path)
            f.parent ?: "Internal Storage"
        }.map { (folderPath, recordsInFolder) ->
            val folderName = File(folderPath).name.ifBlank { "Internal Storage" }
            val totalDur = recordsInFolder.sumOf { it.durationMs }
            val totalWatched = recordsInFolder.sumOf { it.positionMs }
            val latestTs = recordsInFolder.maxOfOrNull { it.lastWatchedTimestamp } ?: 0L
            RecentsFolder(
                name = folderName,
                path = folderPath,
                records = recordsInFolder,
                totalDurationMs = totalDur,
                totalWatchedMs = totalWatched,
                latestWatchedTimestamp = latestTs
            )
        }
    }

    val sortedFolders: List<RecentsFolder> = remember(recentsFolders, folderSortField, folderSortDirection) {
        when (folderSortField) {
            SortField.TITLE -> if (folderSortDirection == SortDirection.ASCENDING) {
                recentsFolders.sortedBy { it.name.lowercase() }
            } else {
                recentsFolders.sortedByDescending { it.name.lowercase() }
            }
            SortField.DATE -> if (folderSortDirection == SortDirection.ASCENDING) {
                recentsFolders.sortedBy { it.latestWatchedTimestamp }
            } else {
                recentsFolders.sortedByDescending { it.latestWatchedTimestamp }
            }
            SortField.DURATION -> if (folderSortDirection == SortDirection.DESCENDING) recentsFolders.sortedByDescending { it.totalDurationMs } else recentsFolders.sortedBy { it.totalDurationMs }
            SortField.COUNT -> if (folderSortDirection == SortDirection.ASCENDING) {
                recentsFolders.sortedBy { it.records.size }
            } else {
                recentsFolders.sortedByDescending { it.records.size }
            }
            SortField.SIZE -> recentsFolders
        }
    }

    fun playRecord(record: VideoPlaybackRecord, startFromBeginning: Boolean = false) {
        if (startFromBeginning) {
            PlaybackHistoryManager.clearPosition(
                context = context,
                videoId = record.videoId,
                path = record.path,
                uriString = record.uriString,
                title = record.title
            )
        }
        val targetVideo = allLibraryVideos.find {
            (record.videoId > 0L && it.id == record.videoId) ||
                    (record.path.isNotBlank() && it.path == record.path) ||
                    (record.title.isNotBlank() && it.displayName == record.title)
        } ?: VideoItem(
            id = if (record.videoId > 0L) record.videoId else record.path.hashCode().toLong(),
            uri = if (record.uriString.isNotBlank()) Uri.parse(record.uriString) else Uri.fromFile(File(record.path)),
            displayName = record.title.ifBlank { "Video" },
            path = record.path,
            sizeBytes = if (record.path.isNotBlank()) File(record.path).length() else 0L,
            durationMs = record.durationMs,
            dateModified = System.currentTimeMillis() / 1000L,
            isNew = false
        )
        onPlayVideo(targetVideo, allLibraryVideos.ifEmpty { listOf(targetVideo) })
    }

    fun removeRecord(record: VideoPlaybackRecord) {
        PlaybackHistoryManager.clearPosition(
            context = context,
            videoId = record.videoId,
            path = record.path,
            uriString = record.uriString,
            title = record.title
        )
        historyRecords.remove(record)
        Toast.makeText(context, "Removed from history", Toast.LENGTH_SHORT).show()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
        ) {
            if (effectiveSelectedFolder != null) {
                // INSIDE RECENTLY PLAYED FOLDER
                val folder = effectiveSelectedFolder
                val folderRecords = remember(folder, sortedRecords) {
                    sortedRecords.filter {
                        val p = File(it.path).parent ?: "Unknown"
                        p == folder.path
                    }
                }

                if (folderRecords.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No items remaining in this folder",
                            fontSize = 14.sp,
                            color = secondaryText
                        )
                    }
                } else {
                    if (contentLayoutMode == LayoutMode.GRID) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 140.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = folderRecords,
                                key = { "history_f_${it.path}_${it.lastWatchedTimestamp}" }
                            ) { record ->
                                RecentVideoCard(
                                    record = record,
                                    isDark = isDark,
                                    visibleFields = contentVisibleFields,
                                    onResume = { playRecord(record, false) },
                                    onRestart = { playRecord(record, true) },
                                    onDelete = { removeRecord(record) }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 140.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = folderRecords,
                                key = { "history_f_${it.path}_${it.lastWatchedTimestamp}" }
                            ) { record ->
                                RecentVideoCard(
                                    record = record,
                                    isDark = isDark,
                                    visibleFields = contentVisibleFields,
                                    onResume = { playRecord(record, false) },
                                    onRestart = { playRecord(record, true) },
                                    onDelete = { removeRecord(record) }
                                )
                            }
                        }
                    }
                }
            } else {
                // MAIN RECENTLY PLAYED VIEW (LIBRARY OR FOLDER)
                Spacer(modifier = Modifier.height(12.dp))

                if (!com.example.ui.components.LocalMaterial3Expressive.current) {
                    // Media Type Tabs: "Video" (FIRST) | "Audio" (SECOND) (Pill style matching Playlists & Settings)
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
                    // Connected M3 Expressive Media Type Tabs: "Video" | "Audio"
                    com.example.ui.components.ExpressiveConnectedTabBar(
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

                Spacer(modifier = Modifier.height(10.dp))

                if (selectedMediaTab == "AUDIO") {
                    // AUDIO RECENTLY PLAYED VIEW
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val countLabel = "${sortedAudioRecords.size} audio track${if (sortedAudioRecords.size != 1) "s" else ""}"
                        Text(
                            text = countLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryText
                        )

                        if (audioHistoryRecords.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                    .clickable { showClearAudioConfirmDialog = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Clear Audio History",
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Clear All",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFEF4444)
                                    )
                                }
                            }
                        }
                    }

                    if (sortedAudioRecords.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                StyledIcon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = secondaryText.copy(alpha = 0.5f),
                                    modifier = Modifier.size(54.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = if (searchQuery.isBlank()) "No recently played audio" else "No audio matching \"$searchQuery\"",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Songs and online audio you play will appear here",
                                    fontSize = 12.sp,
                                    color = secondaryText
                                )
                            }
                        }
                    } else {
                        if (contentLayoutMode == LayoutMode.GRID) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(bottom = 140.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(
                                    items = sortedAudioRecords,
                                    key = { "audio_history_${it.path}_${it.id}_${it.lastWatchedTimestamp}" }
                                ) { record ->
                                    RecentAudioCard(
                                        record = record,
                                        isDark = isDark,
                                        visibleFields = contentVisibleFields,
                                        onResume = {
                                            AudioPlaybackManager.playRecentTrack(context, record, startFromBeginning = false)
                                        },
                                        onRestart = {
                                            AudioPlaybackManager.playRecentTrack(context, record, startFromBeginning = true)
                                        },
                                        onDelete = {
                                            AudioPlaybackHistoryManager.deleteRecord(context, record)
                                            audioHistoryRecords.remove(record)
                                            Toast.makeText(context, "Removed from history", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(bottom = 140.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(
                                    items = sortedAudioRecords,
                                    key = { "audio_history_${it.path}_${it.id}_${it.lastWatchedTimestamp}" }
                                ) { record ->
                                    RecentAudioCard(
                                        record = record,
                                        isDark = isDark,
                                        visibleFields = contentVisibleFields,
                                        onResume = {
                                            AudioPlaybackManager.playRecentTrack(context, record, startFromBeginning = false)
                                        },
                                        onRestart = {
                                            AudioPlaybackManager.playRecentTrack(context, record, startFromBeginning = true)
                                        },
                                        onDelete = {
                                            AudioPlaybackHistoryManager.deleteRecord(context, record)
                                            audioHistoryRecords.remove(record)
                                            Toast.makeText(context, "Removed from history", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // VIDEO RECENTLY PLAYED VIEW
                    // Clean Action Bar (Replaces duplicate secondary header)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val countLabel = if (viewMode == ViewMode.FOLDER) {
                            "${sortedFolders.size} folder${if (sortedFolders.size != 1) "s" else ""} with recent history"
                        } else {
                            "${sortedRecords.size} video${if (sortedRecords.size != 1) "s" else ""}"
                        }
                        Text(
                            text = countLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryText
                        )

                        if (historyRecords.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                    .clickable { showClearConfirmDialog = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Clear History",
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Clear All",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFEF4444)
                                    )
                                }
                            }
                        }
                    }

                    // Content (Library or Folder Mode)
                    if (viewMode == ViewMode.FOLDER) {
                        // FOLDER VIEW MODE
                        if (sortedFolders.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = secondaryText.copy(alpha = 0.5f),
                                        modifier = Modifier.size(54.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = if (searchQuery.isBlank()) "No recently played folders" else "No folders matching \"$searchQuery\"",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = primaryText
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Folders will appear here as you watch videos",
                                        fontSize = 12.sp,
                                        color = secondaryText
                                    )
                                }
                            }
                        } else {
                            if (folderLayoutMode == LayoutMode.GRID) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentPadding = PaddingValues(bottom = 140.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(
                                        items = sortedFolders,
                                        key = { "recents_folder_${it.path}" }
                                    ) { folder ->
                                        RecentsFolderCard(
                                            folder = folder,
                                            isDark = isDark,
                                            visibleFields = folderVisibleFields,
                                            onClick = { setSelectedF(folder) }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentPadding = PaddingValues(bottom = 140.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(
                                        items = sortedFolders,
                                        key = { "recents_folder_${it.path}" }
                                    ) { folder ->
                                        RecentsFolderCard(
                                            folder = folder,
                                            isDark = isDark,
                                            visibleFields = folderVisibleFields,
                                            onClick = { setSelectedF(folder) }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // LIBRARY VIEW MODE (DEFAULT)
                        if (sortedRecords.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.Movie,
                                        contentDescription = null,
                                        tint = secondaryText.copy(alpha = 0.5f),
                                        modifier = Modifier.size(54.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = if (searchQuery.isBlank()) "No recently played videos" else "No results for \"$searchQuery\"",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = primaryText
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Videos you watch will appear here with instant resume timestamps",
                                        fontSize = 12.sp,
                                        color = secondaryText
                                    )
                                }
                            }
                        } else {
                            if (contentLayoutMode == LayoutMode.GRID) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentPadding = PaddingValues(bottom = 140.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(
                                        items = sortedRecords,
                                        key = { "history_${it.path}_${it.lastWatchedTimestamp}" }
                                    ) { record ->
                                        RecentVideoCard(
                                            record = record,
                                            isDark = isDark,
                                            visibleFields = contentVisibleFields,
                                            onResume = { playRecord(record, false) },
                                            onRestart = { playRecord(record, true) },
                                            onDelete = { removeRecord(record) }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentPadding = PaddingValues(bottom = 140.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(
                                        items = sortedRecords,
                                        key = { "history_${it.path}_${it.lastWatchedTimestamp}" }
                                    ) { record ->
                                        RecentVideoCard(
                                            record = record,
                                            isDark = isDark,
                                            visibleFields = contentVisibleFields,
                                            onResume = { playRecord(record, false) },
                                            onRestart = { playRecord(record, true) },
                                            onDelete = { removeRecord(record) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Clear All Confirmation Dialog
        if (showClearConfirmDialog) {
            DeleteConfirmDialog(
                title = "Clear Video Playback History",
                message = "Are you sure you want to clear all video playback history and saved resume timestamps? (Your video files on disk will not be deleted)",
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.2f, 1f),
                onDismiss = { showClearConfirmDialog = false },
                onConfirm = {
                    showClearConfirmDialog = false
                    PlaybackHistoryManager.clearAllHistory(context)
                    historyRecords.clear()
                    setSelectedF(null)
                    Toast.makeText(context, "Video history cleared", Toast.LENGTH_SHORT).show()
                }
            )
        }

        // Clear Audio Confirmation Dialog
        if (showClearAudioConfirmDialog) {
            DeleteConfirmDialog(
                title = "Clear Audio History",
                message = "Are you sure you want to clear all audio playback history and saved resume timestamps? (Your audio files on disk will not be deleted)",
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(0.2f, 1f),
                onDismiss = { showClearAudioConfirmDialog = false },
                onConfirm = {
                    showClearAudioConfirmDialog = false
                    AudioPlaybackHistoryManager.clearAllHistory(context)
                    audioHistoryRecords.clear()
                    Toast.makeText(context, "Audio history cleared", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}
