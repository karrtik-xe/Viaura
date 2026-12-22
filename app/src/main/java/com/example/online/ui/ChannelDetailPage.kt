package com.example.ui.screens

import com.example.ui.components.liquidSearchSurface
import com.example.ui.components.cardSurface
import com.example.ui.components.liquidGlassOr
import com.example.ui.theme.Neutral

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import com.example.ui.components.swipeLeftForActions
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioPlaybackManager
import com.example.ui.components.HeaderBar
import com.example.ui.components.LayoutMode
import com.example.ui.components.ViewMode
import com.example.ui.components.ViauraExpressiveLoadingIndicator
import com.example.ui.components.ONLINE_TRACK_PATH_PREFIX
import com.example.ui.components.toOnlineVideoItem
import com.example.ui.components.SettingsSheet
import com.example.ui.components.SortAndViewOptionsPopup
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.StyledIcon
import com.example.ui.components.VisibleFields
import com.example.ui.components.loadRemoteAudioThumbnail
import com.example.ui.components.toAudioTrackItem
import com.example.ui.state.ThemeMode
import com.example.ui.state.UiState
import com.example.ui.state.AppViewModel
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.OnlineChannelDetail
import com.example.util.OnlineChannelPlaylist
import com.example.util.OnlineChannelResult
import com.example.util.OnlineMusicService
import com.example.util.OnlineTrackResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page

/**
 * Viaura-native Channel Detail screen shown after tapping an artist / channel result in online
 * music search. Supports Back, Channel Name, Search filtering, and List/Grid
 * layout switching. Plays media as audio through AudioPlaybackManager.
 */
@Composable
fun ChannelDetailScreen(
    channel: OnlineChannelResult?,
    uiState: UiState? = null,
    viewModel: AppViewModel? = null,
    isDark: Boolean = (uiState?.themeMode == ThemeMode.DARK) ||
        (uiState?.themeMode == ThemeMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme()),
    isAudioMode: Boolean = true,
    onBack: () -> Unit,
    onPlayVideo: ((VideoItem, List<VideoItem>) -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val sessionKey = "${channel?.channelUrl.orEmpty()}|$isAudioMode|${viewModel?.channelSessionNonce ?: 0}"
    val session = remember(sessionKey) { com.example.ui.components.ChannelDetailSessionStore.obtain(sessionKey) }

    // Top Bar UI states
    var showSortAndViewDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    // The channel's videos use the layout chosen for Online videos (List / Grid / Feed); audio channels are always a list
    var layoutMode by remember {
        mutableStateOf(if (isAudioMode) LayoutMode.LIST else com.example.ui.state.SettingsPreferencesManager.loadLayoutMode(context, "online_video"))
    }
    var sortField by remember { mutableStateOf(SortField.DATE) }
    var sortDirection by remember { mutableStateOf(SortDirection.DESCENDING) }
    var visibleFields by remember { mutableStateOf(com.example.ui.state.SettingsPreferencesManager.sanitizeOnlineVideoFields(VisibleFields(showThumbnails = true, showDuration = true, showDate = true, showProgressBar = true))) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(session.isSearchOpen) {
        if (session.isSearchOpen) {
            try { focusRequester.requestFocus() } catch (_: Throwable) {}
        }
    }

    var isChannelSubscribed by remember(channel?.channelUrl) {
        mutableStateOf(channel?.channelUrl?.let { com.example.util.SubscribedChannelsManager.isSubscribed(context, it) } == true)
    }
    // Total uploaded videos ("128 videos"), counted in the background once the channel is on screen.
    LaunchedEffect(sessionKey) {
        if (session.videoCountLoaded) return@LaunchedEffect
        val url = channel?.channelUrl
        if (!url.isNullOrBlank()) {
            session.videoCountText = OnlineMusicService.fetchChannelVideoCountText(url)
            session.videoCountLoaded = true
        }
    }

    val currentPlayingTrack by AudioPlaybackManager.currentTrack.collectAsState()
    val isPlaying by AudioPlaybackManager.isPlaying.collectAsState()
    val currentPositionMs by AudioPlaybackManager.currentPositionMs.collectAsState()

    val isFullScreenAudioOpen by AudioPlaybackManager.isFullScreenOpen.collectAsState()

    val isSearchOpen = session.isSearchOpen

    // Back navigation: full screen audio -> collapse; search open -> close search; playlist open -> close playlist; else exit channel
    BackHandler {
        when {
            isFullScreenAudioOpen -> {
                AudioPlaybackManager.collapseToMiniPlayer()
            }
            isSearchOpen -> {
                session.isSearchOpen = false
                session.searchQuery = ""
            }
            session.expandedPlaylist != null -> {
                session.expandedPlaylist = null
            }
            else -> {
                onBack()
            }
        }
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = session.listIndex,
        initialFirstVisibleItemScrollOffset = session.listOffset
    )
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = session.gridIndex,
        initialFirstVisibleItemScrollOffset = session.gridOffset
    )
    LaunchedEffect(listState, session) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (idx, off) ->
                session.listIndex = idx
                session.listOffset = off
            }
    }
    LaunchedEffect(gridState, session) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (idx, off) ->
                session.gridIndex = idx
                session.gridOffset = off
            }
    }

    // ---- swipe (right -> left) quick actions on video cards: same toolbar as the Online Videos page ----
    // Swipe toolbar selection: every card swiped while the toolbar is open is added (swiping a selected card again removes it);
    // the toolbar's Download then downloads all of them in one go with one quality.
    val actionState = com.example.ui.components.rememberSwipeActionState<OnlineTrackResult> { it.videoUrl }
    var actionTarget by actionState
    var batchRequests by remember { mutableStateOf<List<com.example.ui.components.DownloadRequest>?>(null) }
    var lastActionTarget by remember { mutableStateOf<OnlineTrackResult?>(null) }
    var downloadRequest by remember { mutableStateOf<com.example.ui.components.DownloadRequest?>(null) }
    com.example.ui.components.DownloadRequestHost(downloadRequest, isDark, (uiState?.glassBlurTransparency ?: 75f)) { downloadRequest = null }
    com.example.ui.components.OnlineBatchDownloadHost(batchRequests, isDark, (uiState?.glassBlurTransparency ?: 75f)) { batchRequests = null }
    if (actionTarget != null) lastActionTarget = actionTarget
    var playlistTargets by remember { mutableStateOf<List<OnlineTrackResult>>(emptyList()) }
    var hiddenVersion by remember { mutableIntStateOf(0) }
    var watchLaterList by remember { mutableStateOf<List<OnlineTrackResult>>(emptyList()) }
    LaunchedEffect(Unit) {
        com.example.util.OnlineMediaLibrary.attach(context)
        watchLaterList = withContext(Dispatchers.IO) {
            com.example.util.OnlineMediaLibrary.watchLater(context, com.example.util.OnlineMediaLibrary.KIND_VIDEO)
        }
    }
    val hiddenUrls = remember(hiddenVersion) {
        com.example.util.OnlineMediaLibrary.notInterestedSet(context, com.example.util.OnlineMediaLibrary.KIND_VIDEO)
    }
    BackHandler(enabled = actionTarget != null) { actionTarget = null }

    LaunchedEffect(sessionKey) {
        if (session.initialized) return@LaunchedEffect
        session.initialized = true
        // an artist opened by name only ("artist:<name>") has no channel yet: the songs / playlists come from search below
        val url = channel?.channelUrl?.takeIf { it.isNotBlank() && !it.startsWith("artist:") }
        if (url == null && !(isAudioMode && channel != null)) {
            session.isLoading = false
            session.loadError = "Channel unavailable"
            return@LaunchedEffect
        }
        session.isLoading = true
        session.loadError = null
        val result = if (url == null) null else OnlineMusicService.fetchChannelDetail(url)
        if (result != null) {
            session.detail = result
            session.tracks = result.initialTracks.items.distinctBy { com.example.util.MusicRecoEngine.songKeyOf(it.artist, it.title) }
            session.nextPage = result.initialTracks.nextPage
            session.hasNextPage = result.initialTracks.hasNextPage
        } else if (!isAudioMode) {
            session.loadError = "Unable to load this channel"
        }
        if (isAudioMode) {
            // An artist page always shows something: his songs and playlists, also when the channel page itself gave none
            val name = (result?.name ?: channel?.name).orEmpty()
            if (name.isNotBlank()) {
                if (session.tracks.isEmpty()) {
                    val found = OnlineMusicService.search("$name songs")
                        .filter { OnlineMusicService.isAudioOrMusicContent(it.title, it.artist, it.durationSec) }
                    val key = name.lowercase()
                    val own = found.filter { val a = it.artist.lowercase(); a.contains(key) || (a.length > 2 && key.contains(a)) }
                    session.tracks = own.ifEmpty { found.take(20) }.distinctBy { com.example.util.MusicRecoEngine.songKeyOf(it.artist, it.title) }
                }
                if (result?.playlists.isNullOrEmpty()) {
                    val pls = OnlineMusicService.searchHomePlaylists(name, albums = false, limit = 8) +
                        OnlineMusicService.searchHomePlaylists(name, albums = true, limit = 8)
                    session.fallbackPlaylists = pls.distinctBy { it.url }.map {
                        OnlineChannelPlaylist(it.url, it.name, it.thumbnailUrl, if (it.songCount > 0) "${it.songCount} songs" else null)
                    }
                }
            }
        }
        session.isLoading = false
    }

    // Shorts tab: loaded lazily the first time it is opened.
    LaunchedEffect(session.selectedSectionId, session.detail) {
        val info = session.detail
        if (session.selectedSectionId == "shorts" && info != null && !session.shortsLoaded) {
            val section = info.availableSections.firstOrNull { it.id == "shorts" }
            if (section == null) {
                session.shortsLoaded = true
            } else {
                session.isLoadingShorts = true
                session.shortsTracks = OnlineMusicService.fetchChannelSectionTracks(section)
                session.isLoadingShorts = false
                session.shortsLoaded = true
            }
        }
    }

    fun loadMoreTracks() {
        val section = session.detail?.availableSections?.firstOrNull { it.id == "videos" } ?: return
        val next = session.nextPage ?: return
        if (!session.hasNextPage || session.isLoadingMore) return
        session.isLoadingMore = true
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val page = OnlineMusicService.fetchNextChannelTrackPage(section, next)
                withContext(Dispatchers.Main) {
                    if (page.items.isNotEmpty()) {
                        val existingUrls = session.tracks.map { it.videoUrl }.toSet()
                        session.tracks = session.tracks + page.items.filter { it.videoUrl !in existingUrls }
                    }
                    session.nextPage = page.nextPage
                    session.hasNextPage = page.hasNextPage
                    session.isLoadingMore = false
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) { session.isLoadingMore = false }
            }
        }
    }

    val shouldLoadMoreList by remember {
        derivedStateOf {
            val totalItems = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= totalItems - 4
        }
    }

    val shouldLoadMoreGrid by remember {
        derivedStateOf {
            val totalItems = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= totalItems - 4
        }
    }

    LaunchedEffect(shouldLoadMoreList, shouldLoadMoreGrid, session.selectedSectionId) {
        val shouldLoad = if (layoutMode == LayoutMode.GRID) shouldLoadMoreGrid else shouldLoadMoreList
        if (shouldLoad && (session.selectedSectionId == "videos" || session.selectedSectionId == "home") && session.hasNextPage && !session.isLoadingMore) {
            loadMoreTracks()
        }
    }

    fun openPlaylist(playlist: OnlineChannelPlaylist) {
        session.expandedPlaylist = playlist
        session.isLoadingPlaylist = true
        session.playlistTracks = emptyList()
        coroutineScope.launch(Dispatchers.IO) {
            val items = OnlineMusicService.fetchPlaylistTracks(playlist.playlistUrl)
            withContext(Dispatchers.Main) {
                session.playlistTracks = items
                session.isLoadingPlaylist = false
            }
        }
    }

    fun playChannelAudio(trackResult: OnlineTrackResult, allTracks: List<OnlineTrackResult>) {
        val selectedTrack = AudioTrackItem(
            id = -(kotlin.math.abs(trackResult.videoUrl.hashCode().toLong())),
            uri = Uri.EMPTY,
            title = trackResult.title,
            artist = channel?.name ?: trackResult.artist.ifBlank { "YouTube Music" },
            album = channel?.name ?: "Online Channel",
            durationMs = trackResult.durationSec * 1000L,
            path = "$ONLINE_TRACK_PATH_PREFIX${trackResult.videoUrl}",
            sizeBytes = 0L,
            format = trackResult.detectedFormat ?: "STREAM",
            audioType = trackResult.detectedAudioType ?: "Stereo",
            hasLyrics = false,
            lyricsText = "",
            thumbnailUrl = trackResult.thumbnailUrl
        )
        val audioQueue = allTracks.map { v ->
            AudioTrackItem(
                id = -(kotlin.math.abs(v.videoUrl.hashCode().toLong())),
                uri = Uri.EMPTY,
                title = v.title,
                artist = channel?.name ?: v.artist.ifBlank { "YouTube Music" },
                album = channel?.name ?: "Online Channel",
                durationMs = v.durationSec * 1000L,
                path = "$ONLINE_TRACK_PATH_PREFIX${v.videoUrl}",
                sizeBytes = 0L,
                format = v.detectedFormat ?: "STREAM",
                audioType = v.detectedAudioType ?: "Stereo",
                thumbnailUrl = v.thumbnailUrl
            )
        }
        // 1. Immediately open Audio Player Screen
        AudioPlaybackManager.openFullScreen()
        // 2. Immediately stop previous audio and play new track
        AudioPlaybackManager.playTrack(context, selectedTrack, if (audioQueue.isNotEmpty()) audioQueue else listOf(selectedTrack))
        // Lyrics are fetched centrally by AudioPlaybackManager.loadLyricsFor()
    }

    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    // same background as the Home screen: ice colour in light mode, the home dark tone (or AMOLED black) in dark mode
    val backgroundColor = when {
        isDark && uiState?.amoledBlackMode == true -> com.example.ui.theme.DarkBackgroundStart
        isDark -> Neutral.D1B2630
        uiState?.themeMode == ThemeMode.SYSTEM -> Neutral.FFFFFF
        else -> Neutral.DAE3E9
    }

    val currentDensity = LocalDensity.current
    val currentAppScale = (uiState?.appScale ?: 75f).coerceIn(1f, 100f)
    val scaleFactor = (0.85f + 0.15f * ((currentAppScale - 1f) / 99f)).coerceIn(0.85f, 1.00f)
    val scaledDensity = remember(currentDensity.density, currentDensity.fontScale, scaleFactor) {
        Density(
            density = currentDensity.density * scaleFactor,
            fontScale = currentDensity.fontScale * scaleFactor
        )
    }

    val searchQuery = session.searchQuery
    val activeTracks = if (session.selectedSectionId == "shorts") session.shortsTracks else session.tracks
    val filteredTracks = remember(activeTracks, searchQuery) {
        if (searchQuery.isBlank()) activeTracks
        else activeTracks.filter { it.title.contains(searchQuery, ignoreCase = true) }
    }

    val sortedTracksAll = remember(filteredTracks, sortField, sortDirection) {
        when (sortField) {
            SortField.TITLE -> {
                if (sortDirection == SortDirection.ASCENDING) filteredTracks.sortedBy { it.title.lowercase() }
                else filteredTracks.sortedByDescending { it.title.lowercase() }
            }
            SortField.DATE -> {
                // A video whose date the website did not give (live, premiere, "Streamed ...") keeps its place in the
                // channel's own newest-first order instead of sinking to the bottom as "date 0".
                val eff = effectiveUploadTimes(filteredTracks)
                val idx = filteredTracks.indices
                val order =
                    if (sortDirection == SortDirection.ASCENDING) idx.sortedWith(compareBy<Int> { eff[it] }.thenByDescending { it })
                    else idx.sortedWith(compareByDescending<Int> { eff[it] }.thenBy { it })
                order.map { filteredTracks[it] }
            }
            SortField.DURATION -> {
                if (sortDirection == SortDirection.ASCENDING) filteredTracks.sortedBy { it.durationSec }
                else filteredTracks.sortedByDescending { it.durationSec }
            }
            SortField.COUNT -> {
                if (sortDirection == SortDirection.ASCENDING) filteredTracks.sortedBy { it.viewCount }
                else filteredTracks.sortedByDescending { it.viewCount }
            }
            SortField.SIZE -> filteredTracks
        }
    }
    // videos marked "Not interested" disappear from the channel too
    val sortedTracks = remember(sortedTracksAll, hiddenVersion) {
        if (isAudioMode) sortedTracksAll else sortedTracksAll.filter { it.videoUrl !in hiddenUrls }
    }

    val playlists = session.detail?.playlists.orEmpty().ifEmpty { session.fallbackPlaylists }
    val filteredPlaylists = remember(playlists, searchQuery) {
        if (searchQuery.isBlank()) playlists
        else playlists.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
        ) {
            // Settings > Appearance > Background: same animation as Home plays behind this page too
            com.example.background.PageBackdrop(uiState?.themeMode)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp)
            ) {
            Column(modifier = Modifier.fillMaxSize()) {
                HeaderBar(
                    title = channel?.name ?: "Channel",
                    themeMode = uiState?.themeMode ?: ThemeMode.DARK,
                    onBackClick = onBack,
                    onSearchClick = {
                        session.isSearchOpen = !session.isSearchOpen
                        if (!session.isSearchOpen) {
                            session.searchQuery = ""
                        }
                    },
                    onSortClick = { showSortAndViewDialog = true },
                    onSettingsClick = { showSettingsSheet = true }
                )

                // CHANNEL-SPECIFIC SEARCH BAR
                AnimatedVisibility(
                    visible = isSearchOpen,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp)
                            .liquidSearchSurface(RoundedCornerShape(18.dp), isDark, surfaceColor, borderColor)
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
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search in ${channel?.name ?: "channel"}...",
                                        fontSize = 13.sp,
                                        color = secondaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                com.example.ui.components.CaretEndTextField(
                                    value = searchQuery,
                                    onValueChange = { session.searchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                                        color = primaryText,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Normal
                                    ),
                                    cursorBrush = SolidColor(AccentSkyBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(primaryText.copy(alpha = 0.08f))
                                        .clickable { session.searchQuery = "" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Clear",
                                        tint = primaryText.copy(alpha = 0.7f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            com.example.ui.components.VoiceSearchButton(onText = { session.searchQuery = it })
                        }
                    }
                }

                when {
                    session.isLoading -> {
                        ChannelDetailSkeleton(isDark = isDark, isAudioMode = isAudioMode, layoutMode = layoutMode)
                    }
                    session.loadError != null -> {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = session.loadError ?: "Unable to load this channel",
                                color = primaryText,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    else -> {
                        val info = session.detail
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Channel card (same gradient card as the search result) + Subscribe
                            ChannelProfileCard(
                                name = info?.name ?: channel?.name ?: "Channel",
                                avatarUrl = info?.avatarUrl ?: channel?.avatarUrl,
                                subscriberCountText = info?.subscriberCountText ?: channel?.subscriberCountText,
                                videoCountText = session.videoCountText,
                                bannerUrl = info?.bannerUrl,
                                description = info?.description ?: channel?.description,
                                isVerified = info?.isVerified == true,
                                isSubscribed = isChannelSubscribed,
                                onSubscribeToggle = {
                                    isChannelSubscribed = !isChannelSubscribed
                                    channel?.channelUrl?.let { url ->
                                        com.example.util.SubscribedChannelsManager.setSubscribed(
                                            context,
                                            url,
                                            info?.name ?: channel?.name ?: "Channel",
                                            info?.avatarUrl ?: channel?.avatarUrl,
                                            isChannelSubscribed
                                        )
                                    }
                                },
                                isDark = isDark
                            )

                            // Tabs: Home | Videos | Shorts | Playlists | Posts (sliding selected indicator)
                            ChannelTabsRow(
                                // artist pages (audio): Home (all songs) | Playlists | Posts. Video channels keep Videos and Shorts.
                                tabs = if (isAudioMode) listOf("home" to "Home", "playlists" to "Playlists", "posts" to "Posts")
                                else listOf(
                                    "home" to "Home",
                                    "videos" to "Videos",
                                    "shorts" to "Shorts",
                                    "playlists" to "Playlists",
                                    "posts" to "Posts"
                                ),
                                selectedId = session.selectedSectionId,
                                onSelect = { session.selectedSectionId = it },
                                isDark = isDark
                            )

                            when (session.selectedSectionId) {
                                "posts" -> {
                                    ChannelPostsTab(
                                        channelUrl = channel?.channelUrl,
                                        isDark = isDark,
                                        session = session,
                                        onPlayVideo = onPlayVideo
                                    )
                                }
                                "playlists" -> {
                                    val playlist = session.expandedPlaylist
                                    if (playlist != null) {
                                        PlaylistExpandedList(
                                            playlist = playlist,
                                            tracks = session.playlistTracks,
                                            isLoading = session.isLoadingPlaylist,
                                            isDark = isDark,
                                            visibleFields = visibleFields,
                                            currentPlayingTrack = currentPlayingTrack,
                                            isPlaying = isPlaying,
                                            currentPositionMs = currentPositionMs,
                                            onBackToPlaylists = { session.expandedPlaylist = null },
                                            onPlayAudio = { track, all -> playChannelAudio(track, all) }
                                        )
                                    } else {
                                        if (filteredPlaylists.isEmpty()) {
                                            EmptySectionMessage(
                                                if (searchQuery.isNotBlank()) "No playlists matching \"$searchQuery\""
                                                else "No playlists available for this channel",
                                                primaryText
                                            )
                                        } else {
                                            LazyVerticalGrid(
                                                columns = GridCells.Fixed(2),
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(top = 10.dp, bottom = 84.dp),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                items(items = filteredPlaylists, key = { it.playlistUrl }) { pl ->
                                                    PlaylistCard(pl, isDark) { openPlaylist(pl) }
                                                }
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    // "home" / "videos" / "shorts" tabs
                                    if (session.selectedSectionId == "shorts" && session.isLoadingShorts) {
                                        ChannelTracksSkeleton(isDark = isDark, isAudioMode = isAudioMode, layoutMode = layoutMode)
                                    } else if (sortedTracks.isEmpty()) {
                                        EmptySectionMessage(
                                            if (searchQuery.isNotBlank()) "No tracks matching \"$searchQuery\" in ${channel?.name ?: "channel"}"
                                            else if (session.selectedSectionId == "shorts") "No shorts found for this channel"
                                            else "No tracks found for this channel",
                                            primaryText
                                        )
                                    } else if (layoutMode == LayoutMode.YOUTUBE && !isAudioMode && onPlayVideo != null) {
                                        // Feed: full-width YouTube-style cards, same as Online videos
                                        LazyColumn(
                                            state = listState,
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(items = sortedTracks, key = { "channel_track_feed_${it.videoUrl}" }) { track ->
                                                val vItem = remember(track) { track.toOnlineVideoItem() }
                                                Box(Modifier.swipeLeftForActions(selected = actionState.contains(track), verticalInset = 4.dp, cornerRadius = 16.dp) { actionTarget = track }) {
                                                    com.example.ui.components.OnlineYouTubeVideoCard(
                                                        video = track,
                                                        isDark = isDark,
                                                        onClick = {
                                                            actionTarget = null
                                                            com.example.util.OnlineVideoRecommender.recordOpened(context, track.videoUrl, track.artist, track.title)
                                                            onPlayVideo.invoke(vItem, sortedTracks.map { it.toOnlineVideoItem() })
                                                        },
                                                        onChannelClick = {}
                                                    )
                                                }
                                            }
                                            if (session.isLoadingMore) {
                                                item {
                                                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                                                        ViauraExpressiveLoadingIndicator(size = 32.dp, isDark = isDark)
                                                    }
                                                }
                                            }
                                        }
                                    } else if (layoutMode == LayoutMode.GRID) {
                                        LazyVerticalGrid(
                                            columns = GridCells.Fixed(2),
                                            state = gridState,
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(
                                                items = sortedTracks,
                                                key = { "channel_track_grid_${it.videoUrl}" }
                                            ) { track ->
                                                if (!isAudioMode && onPlayVideo != null) {
                                                    val vItem = remember(track) { track.toOnlineVideoItem() }
                                                    Box(Modifier.swipeLeftForActions(selected = false) { actionTarget = track }) {
                                                    com.example.ui.components.VideoItemGridCard(
                                                        video = vItem,
                                                        isDark = isDark,
                                                        isSelected = actionState.contains(track),
                                                        visibleFields = visibleFields.copy(showExtension = false, showSize = false, showSubtitleIndicator = false),
                                                        onClick = {
                                                            actionTarget = null
                                                            com.example.util.OnlineVideoRecommender.recordOpened(context, track.videoUrl, track.artist, track.title)
                                                            onPlayVideo.invoke(vItem, sortedTracks.map { it.toOnlineVideoItem() })
                                                        }
                                                    )
                                                    }
                                                    return@items
                                                }
                                                val trackItem = remember(track) { track.toAudioTrackItem() }
                                                val isCurrent = currentPlayingTrack?.path == "$ONLINE_TRACK_PATH_PREFIX${track.videoUrl}"
                                                val progress = if (isCurrent && trackItem.durationMs > 0) {
                                                    (currentPositionMs.toFloat() / trackItem.durationMs).coerceIn(0f, 1f)
                                                } else 0f
                                                val displayItem = if (progress != trackItem.playbackProgress) trackItem.copy(playbackProgress = progress) else trackItem

                                                AudioTrackGridCard(
                                                    track = displayItem,
                                                    isCurrent = isCurrent,
                                                    isPlaying = isCurrent && isPlaying,
                                                    isDark = isDark,
                                                    visibleFields = visibleFields,
                                                    onClick = { playChannelAudio(track, sortedTracks) }
                                                )
                                            }
                                            if (session.isLoadingMore) {
                                                item(span = { GridItemSpan(maxLineSpan) }) {
                                                    Box(
                                                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        ViauraExpressiveLoadingIndicator(size = 32.dp, isDark = isDark)
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        LazyColumn(
                                            state = listState,
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(
                                                items = sortedTracks,
                                                key = { "channel_track_${it.videoUrl}" }
                                            ) { track ->
                                                if (!isAudioMode && onPlayVideo != null) {
                                                    val vItem = remember(track) { track.toOnlineVideoItem() }
                                                    Box(Modifier.swipeLeftForActions(selected = false) { actionTarget = track }) {
                                                    com.example.ui.components.VideoItemCard(
                                                        video = vItem,
                                                        isDark = isDark,
                                                        isSelected = actionState.contains(track),
                                                        visibleFields = visibleFields.copy(showExtension = false, showSize = false, showSubtitleIndicator = false),
                                                        onClick = {
                                                            actionTarget = null
                                                            com.example.util.OnlineVideoRecommender.recordOpened(context, track.videoUrl, track.artist, track.title)
                                                            onPlayVideo.invoke(vItem, sortedTracks.map { it.toOnlineVideoItem() })
                                                        }
                                                    )
                                                    }
                                                    return@items
                                                }
                                                val trackItem = remember(track) { track.toAudioTrackItem() }
                                                val isCurrent = currentPlayingTrack?.path == "$ONLINE_TRACK_PATH_PREFIX${track.videoUrl}"
                                                val progress = if (isCurrent && trackItem.durationMs > 0) {
                                                    (currentPositionMs.toFloat() / trackItem.durationMs).coerceIn(0f, 1f)
                                                } else 0f
                                                val displayItem = if (progress != trackItem.playbackProgress) trackItem.copy(playbackProgress = progress) else trackItem

                                                AudioTrackListCard(
                                                    track = displayItem,
                                                    isCurrent = isCurrent,
                                                    isPlaying = isCurrent && isPlaying,
                                                    isDark = isDark,
                                                    visibleFields = visibleFields,
                                                    onClick = { playChannelAudio(track, sortedTracks) }
                                                )
                                            }
                                            if (session.isLoadingMore) {
                                                item {
                                                    Box(
                                                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        ViauraExpressiveLoadingIndicator(size = 32.dp, isDark = isDark)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Sort & View dialog
                if (showSortAndViewDialog) {
                    SortAndViewOptionsPopup(
                        isDark = isDark,
                        sortField = sortField,
                        sortDirection = sortDirection,
                        viewMode = ViewMode.FOLDER,
                        layoutMode = layoutMode,
                        visibleFields = visibleFields,
                        isMusicMode = true,
                        isRecentsMode = false,
                        isPlaylistMode = false,
                        isOnlineMode = true,
                        isOnlinePlaylist = false,
                        isOnlineAudioFolder = isAudioMode,
                        isOnlineVideoFolder = !isAudioMode,
                        appScale = currentAppScale,
                        glassBlurTransparency = uiState?.glassBlurTransparency ?: 75f,
                        onSortFieldChange = { sortField = it },
                        onSortDirectionChange = { sortDirection = it },
                        onLayoutModeChange = {
                            layoutMode = it
                            if (!isAudioMode) com.example.ui.state.SettingsPreferencesManager.saveLayoutMode(context, it, "online_video")
                        },
                        onVisibleFieldsChange = { visibleFields = com.example.ui.state.SettingsPreferencesManager.sanitizeOnlineVideoFields(it) },
                        onViewModeChange = {},
                        onDismiss = { showSortAndViewDialog = false }
                    )
                }

                // Settings Sheet
                if (showSettingsSheet && uiState != null) {
                    SettingsSheet(
                        uiState = uiState,
                        onDismiss = { showSettingsSheet = false },
                        onThemeChange = { viewModel?.setThemeMode(it) },
                        viewModel = viewModel
                    )
                }

                // Full Screen Audio Player Sheet with video-player-style rounded corners & blur-fade swipe-up transition
                com.example.ui.components.AudioPlayerExpandHost(
                    isOpen = isFullScreenAudioOpen,
                    isDark = isDark,
                    glassBlurTransparency = uiState?.glassBlurTransparency ?: 75f,
                    onCollapse = { AudioPlaybackManager.collapseToMiniPlayer() }
                )
            }

            ChannelQuickActionOverlay(
                bottomCenterAlign = Modifier.align(Alignment.BottomCenter),
                isDark = isDark,
                glassBlurTransparency = uiState?.glassBlurTransparency ?: 75f,
                actionTarget = actionTarget,
                lastActionTarget = lastActionTarget,
                actionState = actionState,
                watchLaterList = watchLaterList,
                playlistTargets = playlistTargets,
                onClearTarget = { actionTarget = null },
                onSetDownload = { downloadRequest = it },
                onSetBatchDownload = { batchRequests = it },
                onSetPlaylistTargets = { playlistTargets = it },
                onSetWatchLaterList = { watchLaterList = it },
                onIncrementHiddenVersion = { hiddenVersion++ },
                isAudioMode = isAudioMode,
            )
            }
        }
    }
}


@Composable
private fun PlaylistCard(playlist: OnlineChannelPlaylist, isDark: Boolean, onClick: () -> Unit) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    var thumb by remember(playlist.playlistUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(playlist.playlistUrl, playlist.thumbnailUrl) {
        val url = playlist.thumbnailUrl
        if (!url.isNullOrBlank()) {
            thumb = loadRemoteAudioThumbnail(url, targetSizePx = 400)
        }
    }

    Column(
        modifier = Modifier
            .cardSurface(shape = RoundedCornerShape(14.dp)) {
                this
                    .liquidGlassOr(RoundedCornerShape(14.dp), isDark, com.example.ui.components.LocalPanelTransparency.current, elevation = 4.dp, backdropBlur = false) {
                        this
                            .clip(RoundedCornerShape(14.dp))
                            .background(com.example.ui.components.cardTone(surfaceColor))
                    }
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(90.dp)
                .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = playlist.name,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                StyledIcon(
                    imageVector = Icons.Filled.PlaylistPlay,
                    contentDescription = null,
                    tint = secondaryText
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = playlist.name,
                color = primaryText,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!playlist.trackCountText.isNullOrBlank()) {
                Text(text = playlist.trackCountText, color = secondaryText, fontSize = 11.sp)
            }
        }
    }
}
