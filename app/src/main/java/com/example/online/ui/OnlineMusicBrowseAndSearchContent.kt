package com.example.ui.components

import com.example.ui.theme.Neutral

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import com.example.util.OnlineMediaLibrary
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioPlaybackManager
import com.example.ui.screens.ChannelTabsRow
import com.example.ui.screens.AudioTrackGridCard
import com.example.ui.screens.AudioTrackItem
import com.example.ui.screens.AudioTrackListCard
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextSecondary
import com.example.util.AudioPlaybackHistoryManager
import com.example.util.OnlineChannelResult
import com.example.util.OnlineMusicService
import com.example.util.MusicTaste
import com.example.util.OnlineTrackResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/**
 * Feed tabs, search results grid/list, inline quick-action bar & playlist picker for [OnlineMusicPanel].
 * Feature: Online Music home & browsing (`OnlineMusicPanel`).
 * Entry point: `online/ui/OnlineMusicHomePanel.kt`.
 * Documented in: `brain/categories/online-music-and-video.md`.
 */
@Composable
internal fun OnlineMusicBrowseAndSearchContent(
    modifier: Modifier,
    isDark: Boolean,
    glassBlurTransparency: Float,
    searchQuery: String,
    searchSuggestion: String?,
    isCorrectedSearch: Boolean,
    isFeedMode: Boolean,
    ytmConnected: Boolean,
    ytmIgnored: Boolean,
    home: OnlineMusicHomeState,
    st: OnlineAudioFeedState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    layoutMode: LayoutMode,
    visibleFields: VisibleFields,
    isSearching: Boolean,
    results: List<OnlineTrackResult>,
    hasSearchedOnce: Boolean,
    channelResults: List<OnlineChannelResult>,
    playlistResults: List<com.example.util.OnlineHomePlaylist> = emptyList(),
    shownTracks: List<OnlineTrackResult>,
    currentPlayingTrack: AudioTrackItem?,
    isPlaying: Boolean,
    currentPositionMs: Long,
    isLoadingMore: Boolean,
    metaUpdateTrigger: Int,
    hiddenUrls: Set<String>,
    watchLaterTracks: List<OnlineTrackResult>,
    playlistTargets: List<OnlineTrackResult>,
    actionTarget: OnlineTrackResult?,
    lastActionTarget: OnlineTrackResult?,
    actionState: com.example.ui.components.SwipeActionState<OnlineTrackResult>,
    onClearTarget: () -> Unit,
    onSelectTarget: (OnlineTrackResult) -> Unit,
    onSetDownload: (com.example.ui.components.DownloadRequest) -> Unit,
    onSetBatchDownload: (List<com.example.ui.components.DownloadRequest>) -> Unit,
    onSetPlaylistTargets: (List<OnlineTrackResult>) -> Unit,
    onSetWatchLaterTracks: (List<OnlineTrackResult>) -> Unit,
    onIncrementHiddenVersion: () -> Unit,
    onPlayTrack: (OnlineTrackResult) -> Unit,
    onPlayQueue: (List<OnlineTrackResult>) -> Unit,
    onOpenHomePlaylist: (String) -> Unit,
    onOpenChannel: ((OnlineChannelResult) -> Unit)?,
    onOpenArtist: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
Column(modifier = modifier.fillMaxSize()) {
    // Search suggestion or spell correction pill (same width / shape as the search box above it)
    AnimatedVisibility(visible = !searchSuggestion.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (isDark) Neutral.D1E293B else Color(0xFFEFF6FF),
            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 2.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable {
                    searchSuggestion?.let { OnlineSearchBridge.pick(it) }
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StyledIcon(imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (isCorrectedSearch) "Showing results for " else "Did you mean: ",
                    fontSize = 13.sp,
                    color = secondaryText
                )
                Text(
                    text = searchSuggestion ?: "",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // Suggestions (5 popular searches for the typed text); the results start below them
    OnlineSearchSuggestions(
        query = searchQuery,
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        fetch = { OnlineMusicService.getSearchSuggestions(it) }
    )

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
    when {
        isFeedMode -> {
            Column(Modifier.fillMaxSize()) {
                if (!ytmConnected && !ytmIgnored) {
                    YtmConnectCard(
                        isDark = isDark,
                        onIgnore = { com.example.util.YtmSession.ignoreForever() },
                        onConnect = { YtmLogin.start(context) {} }
                    )
                }
                // thin sliding tab row, like the categories of Online videos
                ChannelTabsRow(
                    tabs = listOf("home" to "Home", "albums" to "Albums", "artists" to "Artists", "playlists" to "Playlists", "more" to "More"),
                    selectedId = home.tab,
                    onSelect = { home.tab = it },
                    isDark = isDark
                )
                val otherListState = androidx.compose.foundation.lazy.rememberLazyListState()
                val tabSections = when (home.tab) { "albums" -> home.albums; "artists" -> home.artists; "playlists" -> home.playlists; else -> home.sections }
                if (home.tab == "more") {
                    YtmMoreTab(
                        isDark = isDark,
                        connected = ytmConnected,
                        onConnect = { YtmLogin.start(context) {} },
                        onDisconnect = { com.example.util.YtmSession.disconnect() }
                    )
                } else OmHomeFeed(
                    sections = if (home.tab == "home" && home.selectedChip != null) home.chipSections else tabSections,
                    loadingMore = if (home.tab == "home") (home.loadingMore && home.selectedChip == null) else home.tabLoading,
                    refreshing = st.isRefreshing,
                    chips = if (home.tab == "home") home.chips else emptyList(),
                    selectedChip = home.selectedChip,
                    chipLoading = home.chipLoading,
                    onChip = { chip ->
                        if (chip == null) {
                            home.selectedChip = null
                            home.chipSections.clear()
                            home.chipLoading = false
                        } else {
                            home.selectedChip = chip.label
                            home.chipSections.clear()
                            home.chipLoading = true
                            scope.launch {
                                val list = try { OmHomeBuilder.chipFeed(context, chip) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { emptyList() }
                                if (home.selectedChip == chip.label) home.chipSections.addAll(list)
                                home.chipLoading = false
                            }
                        }
                    },
                    listState = if (home.tab == "home") listState else otherListState,
                    isDark = isDark,
                    actionState = actionState,
                    onActionTarget = { onSelectTarget(it) },
                    onPlayTrack = { onPlayTrack(it) },
                    onPlayQueue = { onClearTarget(); onPlayQueue(it) },
                    onOpenPlaylist = { onOpenHomePlaylist(it) },
                    onOpenChannel = { onOpenChannel?.invoke(it) },
                    onOpenArtist = { name -> onOpenArtist(name) },
                    hidden = hiddenUrls,
                    emptyText = if (home.tab == "home" && home.selectedChip != null) {
                        if (home.chipLoading) null else "Nothing found for this one - try another"
                    } else if (!(if (home.tab == "home") home.loading else home.tabLoading)) {
                        "Nothing here yet - pull down to refresh"
                    } else null
                )
            }
        }
        (isSearching && results.isEmpty() && playlistResults.isEmpty()) || (st.isRefreshing && !isFeedMode) -> {
            OtubeSearchSkeleton(isDark = isDark)
        }
        hasSearchedOnce && results.isEmpty() && playlistResults.isEmpty() -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (searchQuery.isNotBlank())
                        "No online songs found for \"$searchQuery\". Check your internet connection or try a different search."
                    else
                        "No online songs found. Check your internet connection.",
                    color = secondaryText,
                    modifier = Modifier.padding(32.dp),
                    textAlign = TextAlign.Center
                )
            }
        }
        else -> {
            if (layoutMode == LayoutMode.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (channelResults.isNotEmpty()) {
                        items(
                            items = channelResults,
                            key = { "online_audio_channel_${it.channelUrl}" },
                            span = { GridItemSpan(2) }
                        ) { channel ->
                            OnlineChannelResultCard(
                                channel = channel,
                                isDark = isDark,
                                onClick = { onOpenChannel?.invoke(channel) }
                            )
                        }
                    }
                    items(shownTracks, key = { "oa_${st.generation}_${it.videoUrl}" }) { result ->
                        val baseTrackItem = remember(result, metaUpdateTrigger) { result.toAudioTrackItem() }
                        val isCurrent = currentPlayingTrack?.path == "$ONLINE_TRACK_PATH_PREFIX${result.videoUrl}"
                        val progress = if (isCurrent && baseTrackItem.durationMs > 0) {
                            (currentPositionMs.toFloat() / baseTrackItem.durationMs).coerceIn(0f, 1f)
                        } else {
                            val savedPos = AudioPlaybackHistoryManager.getPosition(context, baseTrackItem)
                            if (baseTrackItem.durationMs > 0) (savedPos.toFloat() / baseTrackItem.durationMs).coerceIn(0f, 1f) else 0f
                        }
                        val trackItem = if (progress != baseTrackItem.playbackProgress) baseTrackItem.copy(playbackProgress = progress) else baseTrackItem

                        Box(Modifier.swipeLeftForActions(selected = false) { onSelectTarget(result) }) {
                            AudioTrackGridCard(
                                track = trackItem,
                                isCurrent = isCurrent,
                                isPlaying = isCurrent && isPlaying,
                                isDark = isDark,
                                isSelected = actionState.contains(result),
                                visibleFields = visibleFields.copy(showExtension = false),
                                onClick = {
                                    if (actionTarget != null || actionState.size > 0) onSelectTarget(result)
                                    else onPlayTrack(result)
                                }
                            )
                        }
                    }
                    if (isLoadingMore) {
                        item(span = { GridItemSpan(2) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ViauraExpressiveLoadingIndicator(size = 36.dp, isDark = isDark)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (channelResults.isNotEmpty()) {
                        items(
                            items = channelResults,
                            key = { "online_audio_channel_${it.channelUrl}" }
                        ) { channel ->
                            OnlineChannelResultCard(
                                channel = channel,
                                isDark = isDark,
                                onClick = { onOpenChannel?.invoke(channel) }
                            )
                        }
                    }
                    if (playlistResults.isNotEmpty()) {
                        item(key = "online_audio_search_playlists") {
                            val plPrimary = if (isDark) com.example.ui.theme.DarkTextPrimary else com.example.ui.theme.LightTextPrimary
                            val tiles = remember(playlistResults) {
                                playlistResults.map { p ->
                                    OmHomeTile(
                                        id = "search_pl_${p.url}",
                                        title = p.name,
                                        subtitle = if (p.owner.isNotBlank()) "Playlist \u2022 ${p.owner}" else "Playlist",
                                        covers = listOfNotNull(p.thumbnailUrl),
                                        playlistUrl = p.url
                                    )
                                }
                            }
                            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                                OmSectionTitle(title = "Playlists", primary = plPrimary)
                                OmSquareRow(
                                    items = tiles,
                                    isDark = isDark,
                                    primary = plPrimary,
                                    secondary = secondaryText,
                                    onLongClick = {},
                                    onClick = { tile -> tile.playlistUrl?.let(onOpenHomePlaylist) }
                                )
                            }
                        }
                    }
                    items(shownTracks, key = { "oa_${st.generation}_${it.videoUrl}" }) { result ->
                        val baseTrackItem = remember(result, metaUpdateTrigger) { result.toAudioTrackItem() }
                        val isCurrent = currentPlayingTrack?.path == "$ONLINE_TRACK_PATH_PREFIX${result.videoUrl}"
                        val progress = if (isCurrent && baseTrackItem.durationMs > 0) {
                            (currentPositionMs.toFloat() / baseTrackItem.durationMs).coerceIn(0f, 1f)
                        } else {
                            val savedPos = AudioPlaybackHistoryManager.getPosition(context, baseTrackItem)
                            if (baseTrackItem.durationMs > 0) (savedPos.toFloat() / baseTrackItem.durationMs).coerceIn(0f, 1f) else 0f
                        }
                        val trackItem = if (progress != baseTrackItem.playbackProgress) baseTrackItem.copy(playbackProgress = progress) else baseTrackItem

                        Box(Modifier.swipeLeftForActions(selected = false) { onSelectTarget(result) }) {
                            AudioTrackListCard(
                                track = trackItem,
                                isCurrent = isCurrent,
                                isPlaying = isCurrent && isPlaying,
                                isDark = isDark,
                                isSelected = actionState.contains(result),
                                visibleFields = visibleFields.copy(showExtension = false),
                                onClick = {
                                    if (actionTarget != null || actionState.size > 0) onSelectTarget(result)
                                    else onPlayTrack(result)
                                }
                            )
                        }
                    }
                    if (isLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ViauraExpressiveLoadingIndicator(size = 36.dp, isDark = isDark)
                            }
                        }
                    }
                }
            }
        }
    }

    // Swipe toolbar
    androidx.compose.animation.AnimatedVisibility(
        visible = actionTarget != null,
        enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter).padding(vertical = 18.dp)
    ) {
        val t = actionTarget ?: lastActionTarget
        if (t != null) {
            val kind = OnlineMediaLibrary.KIND_AUDIO
            // every action works on ALL selected cards (one card = the same as before)
            val picks = actionState.items.toList().ifEmpty { listOf(t) }
            OnlineQuickActionBar(
                isDark = isDark,
                alphaRatio = (glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                isSavedForLater = picks.all { p -> watchLaterTracks.any { it.videoUrl == p.videoUrl } },
                selectedCount = actionState.size,
                onClearSelection = { onClearTarget() },
                onDownload = {
                    if (actionState.size > 1) {
                        onSetBatchDownload(actionState.items.map { x -> com.example.ui.components.DownloadRequest(x.videoUrl, x.title, x.artist, x.thumbnailUrl, true) })
                    } else {
                        onSetDownload(com.example.ui.components.DownloadRequest(t.videoUrl, t.title, t.artist, t.thumbnailUrl, true))
                    }
                    onClearTarget()
                },
                onPlayNext = {
                    // the selected songs play next in the order they were selected (first selected = first)
                    AudioPlaybackManager.playNextAll(picks.map { v -> v.toAudioTrackItem() })
                    Toast.makeText(context, if (picks.size > 1) "${picks.size} songs will play next" else "Will play next: ${t.title}", Toast.LENGTH_SHORT).show()
                    onClearTarget()
                },
                onPlayLast = {
                    picks.forEach { v -> AudioPlaybackManager.playLast(v.toAudioTrackItem()) }
                    Toast.makeText(context, if (picks.size > 1) "${picks.size} songs added to queue" else "Added to queue: ${t.title}", Toast.LENGTH_SHORT).show()
                    onClearTarget()
                },
                onSaveToPlaylist = {
                    picks.forEach { v -> OnlineMediaLibrary.rememberMeta(context, kind, v) }
                    onSetPlaylistTargets(picks)
                    onClearTarget()
                },
                onWatchLater = {
                    // all already saved -> remove them all, otherwise save the ones that are not saved yet
                    val allSaved = picks.all { p -> watchLaterTracks.any { it.videoUrl == p.videoUrl } }
                    var saved = false
                    picks.forEach { v ->
                        val isSaved = watchLaterTracks.any { it.videoUrl == v.videoUrl }
                        if (allSaved || !isSaved) saved = OnlineMediaLibrary.toggleWatchLater(context, kind, v)
                    }
                    onSetWatchLaterTracks(OnlineMediaLibrary.watchLater(context, kind))
                    Toast.makeText(context, if (saved) "Added to Watch later" else "Removed from Watch later", Toast.LENGTH_SHORT).show()
                    onClearTarget()
                },
                onNotInterested = {
                    picks.forEach { v ->
                        OnlineMediaLibrary.markNotInterested(context, kind, v.videoUrl, blockChannelName = v.artist)
                        if (kind == OnlineMediaLibrary.KIND_AUDIO) {
                            MusicTaste.markRejected(context, v.videoUrl, v.artist)
                            OnlineMusicHomeStats.forget(context, v.videoUrl)
                        }
                    }
                    onSetWatchLaterTracks(OnlineMediaLibrary.watchLater(context, kind))
                    onIncrementHiddenVersion()
                    Toast.makeText(context, "Okay, you will see fewer songs like this", Toast.LENGTH_SHORT).show()
                    onClearTarget()
                },
                onShare = {
                    shareOnlineLinks(context, picks.map { it.title to it.videoUrl })
                    onClearTarget()
                },
            )
        }
    }

    if (playlistTargets.isNotEmpty()) {
        AddToPlaylistDialog(
            selectedAudioTracks = playlistTargets.map { it.toAudioTrackItem() },
            isDark = isDark,
            glassBlurTransparency = glassBlurTransparency,
            onDismiss = { onSetPlaylistTargets(emptyList()) },
            onPlaylistUpdated = { onSetPlaylistTargets(emptyList()) }
        )
    }
}
}
}
