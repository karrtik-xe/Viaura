package com.example.ui.screens


import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import com.example.ui.components.expressiveListSpacing
import com.example.ui.components.segmentPositionFor
import androidx.compose.ui.text.style.TextAlign
import com.example.ui.components.PlaylistFilterTabs
import com.example.ui.components.smoothRevealLastPlayed
import com.example.ui.components.PlaylistRevealSwipe
import com.example.ui.components.StyledIcon
import com.example.ui.components.VideoItemCard
import com.example.util.AudioFileManager
import com.example.util.AudioLibraryCache
import com.example.util.PlaylistManager
import com.example.util.VideoFileManager
import com.example.player.AudioPlaybackManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File


/**
 * Inside-playlist detail view (filter tabs, drag reorder & card list) extracted from [CustomPlaylistsTabContent].
 * Feature: Custom Playlists tab (`CustomPlaylistsTabContent`).
 * Entry point: `library/playlists/CustomPlaylistsTab.kt`.
 * Documented in: `brain/categories/library-playlists-history-vault.md`.
 */
@Composable
internal fun CustomPlaylistsTabState.CustomPlaylistDetailView() {
val pl = effectiveSelectedPlaylist ?: return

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
                        onQuickActions = if (com.example.util.isOnlineMediaPath(track.path)) {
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
                        onQuickActions = if (com.example.util.isOnlineMediaPath(video.path) || video.isArchiveEntry) {
                            { revealedPath = null; quickTarget = quickTargetForVideo(video) }
                        } else null,
                        allowRightSwipe = video.isArchiveEntry || pl.isOnlineFolder,
                        quickSelected = quickState.items.any { it.path == video.path }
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
                            } else if (quickState.size > 0 && (com.example.util.isOnlineMediaPath(video.path) || video.isArchiveEntry)) {
                                quickTarget = quickTargetForVideo(video)
                            } else onPlayVideo(video, if (isFilteredView) shownVideos else plVideos)
                        },
                        onLongClick = {
                            // online & archive items are selected by swiping, not by touch and hold
                            if (!com.example.util.isOnlineMediaPath(video.path) && !video.isArchiveEntry) {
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
}
