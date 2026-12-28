package com.example.ui.components


import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import com.example.util.OnlineMediaLibrary
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.player.AudioPlaybackManager
import com.example.ui.screens.AudioTrackGridCard
import com.example.ui.screens.AudioTrackItem
import com.example.ui.screens.AudioTrackListCard
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextSecondary
import com.example.util.OnlineChannelResult
import com.example.util.OnlineMusicService
import com.example.util.MusicRecoEngine
import com.example.util.MusicTaste
import com.example.util.MusicListeningTracker
import com.example.util.OnlineTrackResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import java.util.Locale

/**
 * Online Music browsing and search panel.
 * Tapping a result resolves the stream URL and auto-queues recommendations via NewPipeExtractor.
 * Visual cards use AudioTrackListCard / AudioTrackGridCard to match offline media 100%.
 */
@Composable
fun OnlineMusicPanel(
    isDark: Boolean,
    modifier: Modifier = Modifier,
    searchQuery: String = "",
    layoutMode: LayoutMode = LayoutMode.LIST,
    visibleFields: VisibleFields = VisibleFields(),
    sortField: SortField = SortField.TITLE,
    sortDirection: SortDirection = SortDirection.ASCENDING,
    onOpenChannel: ((OnlineChannelResult) -> Unit)? = null,
    onOpenSharedPlaylist: ((com.example.util.OnlinePlaylistDetail) -> Unit)? = null,
    glassBlurTransparency: Float = 85f
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Online audio has no List / Grid choice any more: search results are always a list
    @Suppress("NAME_SHADOWING")
    val layoutMode = LayoutMode.LIST

    val currentPlayingTrack by AudioPlaybackManager.currentTrack.collectAsState()
    val isPlaying by AudioPlaybackManager.isPlaying.collectAsState()
    val currentPositionMs by AudioPlaybackManager.currentPositionMs.collectAsState()

    var metaUpdateTrigger by remember { mutableStateOf(0) }

    val st = OnlineAudioFeedState
    var results by st::results
    var channelResults by st::channelResults
    var playlistResults by st::playlistResults
    var isSearching by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadingVideoUrl by remember { mutableStateOf<String?>(null) }
    var hasSearchedOnce by st::hasSearchedOnce

    var activeExtractor by st::extractor
    var nextPage by st::nextPage
    var hasNextPage by st::hasNextPage
    var searchSuggestion by st::searchSuggestion
    var isCorrectedSearch by st::isCorrectedSearch

    val listState = rememberLazyListState(st.listIndex, st.listOffset)
    val gridState = rememberLazyGridState(st.gridIndex, st.gridOffset)
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (i, o) -> st.listIndex = i; st.listOffset = o }
    }
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (i, o) -> st.gridIndex = i; st.gridOffset = o }
    }
    DisposableEffect(Unit) {
        onDispose {
            // a load cut short by leaving the screen must not leave a spinner stuck
            st.isRefreshing = false
        }
    }

    // ---- swipe (right -> left) quick actions: nothing is selected, the bar just appears at the bottom ----
    // Swipe toolbar selection: every card swiped while the toolbar is open is added (swiping a selected card again removes it);
    // the toolbar's Download then downloads all of them in one go with one quality.
    val actionState = com.example.ui.components.rememberSwipeActionState<OnlineTrackResult> { it.videoUrl }
    var actionTarget by actionState
    var batchRequests by remember { mutableStateOf<List<com.example.ui.components.DownloadRequest>?>(null) }
    var lastActionTarget by remember { mutableStateOf<OnlineTrackResult?>(null) }
    var downloadRequest by remember { mutableStateOf<com.example.ui.components.DownloadRequest?>(null) }
    com.example.ui.components.DownloadRequestHost(downloadRequest, isDark, glassBlurTransparency) { downloadRequest = null }
    com.example.ui.components.OnlineBatchDownloadHost(batchRequests, isDark, glassBlurTransparency) { batchRequests = null }
    if (actionTarget != null) lastActionTarget = actionTarget
    var playlistTargets by remember { mutableStateOf<List<OnlineTrackResult>>(emptyList()) }
    var watchLaterTracks by remember { mutableStateOf<List<OnlineTrackResult>>(emptyList()) }
    var hiddenVersion by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        OnlineMediaLibrary.attach(context)
        watchLaterTracks = withContext(Dispatchers.IO) { OnlineMediaLibrary.watchLater(context, OnlineMediaLibrary.KIND_AUDIO) }
    }
    val hiddenUrls = remember(hiddenVersion) { OnlineMediaLibrary.notInterestedSet(context, OnlineMediaLibrary.KIND_AUDIO) }
    BackHandler(enabled = actionTarget != null) { actionTarget = null }

    // Search query tracking with cancellation
    var searchJob by remember { mutableStateOf<Job?>(null) }

    // Blank search box = the "Recommended for you" feed (NOT a search). It is an endless feed: every time the
    // user nears the bottom another mixed batch (65% like their taste / 35% other genres) is appended.
    val isFeedMode = searchQuery.isBlank()
    val feedUsedQueries = st.usedQueries
    // Bumped whenever the feed is reset or a real search starts, so a slow feed batch that finishes late is
    // discarded instead of being appended to unrelated results.
    val feedToken = remember { intArrayOf(0) }

    fun loadFeed() {
        searchJob?.cancel()
        feedToken[0]++
        val token = feedToken[0]
        isSearching = true
        isLoadingMore = false
        hasSearchedOnce = true
        // No search happened, so no "Did you mean" / "Showing results for" pill and no channel cards.
        searchSuggestion = null
        isCorrectedSearch = false
        channelResults = emptyList()
        playlistResults = emptyList()
        activeExtractor = null
        nextPage = null
        hasNextPage = false
        st.lastQuery = ""
        feedUsedQueries.clear()
        searchJob = scope.launch(Dispatchers.IO) {
            try {
                // the feed itself is built by MusicRecoEngine (see loadHome); this keeps the saved songs for offline / fast start
                val batch = try {
                    MusicRecoEngine.cachedFeed(context).flatMap { it.tracks }.distinctBy { it.videoUrl }.take(60)
                } catch (t: kotlinx.coroutines.CancellationException) {
                    throw t
                } catch (_: Throwable) {
                    emptyList<OnlineTrackResult>()
                }
                withContext(Dispatchers.Main) {
                    if (token == feedToken[0]) {
                        if (batch.isNotEmpty() || results.isEmpty()) {
                            results = batch
                            st.generation++
                            st.savedFeed = null
                        }
                        st.initialized = true
                        isSearching = false
                    }
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                    if (token == feedToken[0]) isSearching = false
                }
            }
        }
    }

    // ---- Online music home (blank search box): built by MusicRecoEngine, endless ----
    val home = OnlineMusicHomeState
    // YouTube Music account: the connect card, the "More" tab and the signed-in home
    remember { com.example.util.YtmSession.attach(context) }
    val ytmVersion = com.example.util.YtmSession.version
    val ytmConnected = remember(ytmVersion) { com.example.util.YtmSession.isConnected() }
    val ytmIgnored = remember(ytmVersion) { com.example.util.YtmSession.isIgnored() }
    // The home on screen is NEVER cleared: the new one is built in the background and swapped in when it is ready
    // (no full-screen loading animation, no jump to the top). The pull-to-refresh animation ends when the swap is done.
    fun loadHome(reset: Boolean) {
        if (home.loading && !reset) return
        home.loading = true
        scope.launch {
            try {
                val used = if (reset) mutableSetOf<String>() else home.usedKeys
                val hadInitial = home.sections.isNotEmpty()
                val usedFresh = mutableSetOf<String>()
                val first = withContext(Dispatchers.IO) {
                    OmHomeBuilder.firstBatch(context, usedFresh) { partial ->
                        if (!hadInitial && !reset && partial.isNotEmpty()) {
                            withContext(Dispatchers.Main) {
                                home.sections.clear()
                                home.sections.addAll(partial)
                                home.hasLoadedInProcess = true
                            }
                        }
                    }
                }
                if (first.size >= 2) {
                    home.sections.clear()
                    home.sections.addAll(first)
                    home.usedKeys.clear()
                    home.usedKeys.addAll(usedFresh)
                    home.batch = 1
                    home.hasLoadedInProcess = true
                    // the other tabs are built again from the new taste the next time they are opened
                    home.albums.clear(); home.artists.clear(); home.playlists.clear(); home.tabLoaded.clear()
                } else if (home.sections.isEmpty()) {
                    val cached = withContext(Dispatchers.IO) { OmHomeBuilder.cachedHome(context, used) }
                    if (cached.isNotEmpty()) {
                        home.sections.addAll(cached)
                        home.usedKeys.addAll(used)
                    } else if (first.isNotEmpty()) {
                        home.sections.addAll(first)
                        home.usedKeys.addAll(usedFresh)
                    }
                    home.hasLoadedInProcess = true
                } else if (first.isNotEmpty()) {
                    home.sections.clear()
                    home.sections.addAll(first)
                    home.usedKeys.clear()
                    home.usedKeys.addAll(usedFresh)
                    home.hasLoadedInProcess = true
                }
                home.lastBuild = System.currentTimeMillis()
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (_: Throwable) {
            } finally {
                home.loading = false
                st.isRefreshing = false
            }
        }
    }
    fun loadMoreHome() {
        // a chip feed has no endless scroll; a connected account's home is the account's own shelves only
        if (home.tab != "home" || home.selectedChip != null || com.example.util.YtmSession.isConnected() || home.loading || home.sections.isEmpty()) return
        home.loading = true
        home.loadingMore = true
        scope.launch {
            try {
                val more = withContext(Dispatchers.IO) { OmHomeBuilder.moreBatch(context, home.batch, home.usedKeys) }
                home.sections.addAll(more)
                home.batch++
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (_: Throwable) {
            } finally {
                home.loading = false
                home.loadingMore = false
            }
        }
    }
    fun loadTab(tab: String) {
        if (tab == "home" || tab == "more" || tab in home.tabLoaded) return
        home.tabLoading = true
        scope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    when (tab) {
                        "albums" -> OmHomeBuilder.albumsTab(context)
                        "artists" -> OmHomeBuilder.artistsTab(context)
                        else -> OmHomeBuilder.playlistsTab(context)
                    }
                }
                val target = when (tab) { "albums" -> home.albums; "artists" -> home.artists; else -> home.playlists }
                target.clear()
                target.addAll(list)
                if (list.isNotEmpty()) {
                    home.tabLoaded.add(tab)
                }
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (_: Throwable) {
                home.tabLoaded.remove(tab)
            } finally {
                home.tabLoading = false
                OnlineAudioFeedState.isRefreshing = false
            }
        }
    }
    LaunchedEffect(isFeedMode) {
        if (isFeedMode && home.sections.isEmpty()) loadHome(false)
    }
    // connected / disconnected: the home is rebuilt from the account (or from the listener's own taste again)
    var lastYtmVersion by remember { mutableStateOf(ytmVersion) }
    LaunchedEffect(ytmVersion) {
        if (ytmVersion != lastYtmVersion) {
            lastYtmVersion = ytmVersion
            home.albums.clear(); home.artists.clear(); home.playlists.clear(); home.tabLoaded.clear()
            home.selectedChip = null; home.chipSections.clear()
            if (home.tab != "more") home.tab = "home"
            if (isFeedMode) loadHome(true)
        }
    }
    LaunchedEffect(home.tab, isFeedMode) { if (isFeedMode) loadTab(home.tab) }
    // listening is tracked from the real playback (search never counts); a changed taste rebuilds the home quietly, at most every 90 s
    LaunchedEffect(Unit) {
        MusicListeningTracker.start(context)
        val initial = MusicTaste.changes.value
        MusicTaste.changes.collect { if (it != initial) home.stale = true }
    }
    // Coming back into the music home (leaving and entering again): it is rebuilt from the listening at once and quietly
    // (no pull-to-refresh animation), so the orbit and the rows already match the songs just heard.
    LaunchedEffect(Unit) {
        if (isFeedMode && home.sections.isNotEmpty() && !home.loading && (home.stale || System.currentTimeMillis() - home.lastBuild > 15_000L)) {
            home.stale = false
            loadHome(true)
        }
    }
    LaunchedEffect(isFeedMode, home.stale) {
        if (isFeedMode && home.stale && home.sections.isNotEmpty()) {
            delay(((home.lastBuild + 90_000L) - System.currentTimeMillis()).coerceAtLeast(4000L))
            home.stale = false
            loadHome(true)
        }
    }

    fun executeSearch(q: String) {
        val trimmed = q.trim()
        if (trimmed.isBlank()) {
            // search cleared: the feed that was there before the search comes back as it was (no new load)
            val saved = st.savedFeed
            if (saved != null && saved.isNotEmpty()) {
                searchJob?.cancel()
                feedToken[0]++
                results = saved
                st.savedFeed = null
                channelResults = emptyList()
                playlistResults = emptyList()
                activeExtractor = null
                nextPage = null
                hasNextPage = false
                searchSuggestion = null
                isCorrectedSearch = false
                st.lastQuery = ""
                st.initialized = true
                isSearching = false
                st.generation++
                st.listIndex = 0; st.listOffset = 0; st.gridIndex = 0; st.gridOffset = 0
                st.scrollTopTick++
            } else if (st.initialized && st.lastQuery.isBlank() && results.isNotEmpty()) {
                // the feed is already on screen (a search was typed and cleared again before it finished)
                searchJob?.cancel()
                feedToken[0]++
                isSearching = false
            } else loadFeed()
            return
        }
        if (st.lastQuery.isBlank() && results.isNotEmpty()) st.savedFeed = results
        feedToken[0]++
        searchJob?.cancel()
        isSearching = true
        hasSearchedOnce = true

        // If user entered or pasted a YouTube Music / Spotify playlist or song link
        if (onOpenSharedPlaylist != null && com.example.util.OnlineMusicService.isMusicPlaylistOrTrackUrl(trimmed)) {
            searchJob = scope.launch(Dispatchers.IO) {
                val pl = com.example.util.OnlineMusicService.fetchPlaylistDetails(trimmed)
                withContext(Dispatchers.Main) {
                    isSearching = false
                    if (pl != null && pl.tracks.isNotEmpty()) {
                        OnlineMusicHomeStats.recordPlaylist(context, pl)
                        onOpenSharedPlaylist(pl)
                    } else {
                        android.widget.Toast.makeText(context, "Could not load playlist from link", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            return
        }

        val searchToken = feedToken[0]
        searchJob = scope.launch(Dispatchers.IO) {
            val (extractor, page) = try {
                OnlineMusicService.searchMusicPage(trimmed)
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    if (searchToken == feedToken[0]) { results = emptyList(); channelResults = emptyList(); playlistResults = emptyList(); isSearching = false }
                    st.isRefreshing = false
                }
                return@launch
            }
            // the original / most played upload of what was typed is already first (see OnlineSearchRanker);
            // what is only searched is NOT used for recommendations - only played songs are
            val ranked = page.items

            withContext(Dispatchers.Main) {
                if (searchToken != feedToken[0]) return@withContext
                activeExtractor = extractor
                nextPage = page.nextPage
                hasNextPage = page.hasNextPage
                searchSuggestion = page.searchSuggestion
                isCorrectedSearch = page.isCorrectedSearch
                results = ranked
                channelResults = page.channelResults
                playlistResults = page.playlistResults
                st.lastQuery = trimmed
                st.initialized = true
                isSearching = false
                st.isRefreshing = false
                // a search always shows its top result first: new keys + a scroll to the top once the new items are laid out
                st.generation++
                st.listIndex = 0; st.listOffset = 0; st.gridIndex = 0; st.gridOffset = 0
                st.scrollTopTick++
            }
        }
    }

    fun loadMore() {
        val extractor = activeExtractor ?: return
        val next = nextPage ?: return
        if (!hasNextPage || isLoadingMore || isSearching) return

        isLoadingMore = true
        scope.launch(Dispatchers.IO) {
            try {
                val nextPageResult = OnlineMusicService.fetchNextMusicPage(extractor, next)
                withContext(Dispatchers.Main) {
                    if (nextPageResult.items.isNotEmpty()) {
                        val existingUrls = results.map { it.videoUrl }.toSet()
                        val newItems = nextPageResult.items.filter { it.videoUrl !in existingUrls }
                        results = results + newItems
                    }
                    nextPage = nextPageResult.nextPage
                    hasNextPage = nextPageResult.hasNextPage
                    isLoadingMore = false
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    isLoadingMore = false
                }
            }
        }
    }

    // Debounced search reaction to searchQuery
    var firstRun by remember { mutableStateOf(true) }
    LaunchedEffect(searchQuery) {
        if (firstRun) {
            firstRun = false
            // coming back to the folder: keep what is already loaded (no new load, no loading animation)
            if (st.initialized && searchQuery.isBlank()) {
                if (st.lastQuery.isNotBlank()) executeSearch("") // left during a search: the feed comes back
                return@LaunchedEffect
            }
            // back from a song with the same search still in the box: its list (and place in it) is kept, nothing is searched again
            if (st.initialized && searchQuery.isNotBlank() && searchQuery.trim().equals(st.lastQuery.trim(), ignoreCase = true)) {
                return@LaunchedEffect
            }
        }
        if (searchQuery.isNotBlank()) {
            if (!searchQuery.trim().equals(OnlineSearchBridge.lastPicked.trim(), ignoreCase = true)) delay(350)
            executeSearch(searchQuery)
        } else {
            executeSearch("")
        }
    }

    // A new search / feed starts at its first item: scrolled only AFTER the new items are laid out
    var handledScrollTick by remember { mutableIntStateOf(st.scrollTopTick) }
    LaunchedEffect(st.scrollTopTick) {
        if (st.scrollTopTick != handledScrollTick) {
            handledScrollTick = st.scrollTopTick
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            listState.scrollToItem(0)
            gridState.scrollToItem(0)
        }
    }

    // Pull down from the top (Home screen gesture) = brand-new recommendations / the search again
    var handledRefresh by remember { mutableIntStateOf(st.refreshRequest) }
    LaunchedEffect(st.refreshRequest) {
        if (st.refreshRequest != handledRefresh) {
            handledRefresh = st.refreshRequest
            if (isFeedMode) {
                if (home.tab == "albums" || home.tab == "artists" || home.tab == "playlists") {
                    home.tabLoaded.remove(home.tab)
                    loadTab(home.tab)
                } else {
                    home.stale = false
                    loadHome(true)
                }
            } else {
                executeSearch(searchQuery)
            }
        }
    }
    // Safety net: the pull-to-refresh indicator can never stay on screen for more than a few seconds.
    LaunchedEffect(st.isRefreshing) {
        if (st.isRefreshing) {
            delay(10000L)
            st.isRefreshing = false
        }
    }

    // Unlimited pagination scroll trigger
    val shouldLoadMore by remember(layoutMode) {
        derivedStateOf {
            if (layoutMode == LayoutMode.GRID) {
                val totalItems = gridState.layoutInfo.totalItemsCount
                val lastVisibleIndex = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                totalItems > 0 && lastVisibleIndex >= totalItems - 4
            } else {
                val totalItems = listState.layoutInfo.totalItemsCount
                val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                totalItems > 0 && lastVisibleIndex >= totalItems - 4
            }
        }
    }

    // re-checked after every load (home.loading / the section count change), so the endless scroll never stalls at the end
    LaunchedEffect(shouldLoadMore, home.sections.size, home.loading, home.tab) {
        if (shouldLoadMore && !isLoadingMore && !isSearching) {
            if (isFeedMode) loadMoreHome() else if (hasNextPage) loadMore()
        }
    }

    fun playOnlineTrack(result: OnlineTrackResult) {
        val stableId = -(kotlin.math.abs(result.videoUrl.hashCode().toLong()))
        val selectedTrack = AudioTrackItem(
            id = stableId,
            uri = Uri.EMPTY,
            title = result.title,
            artist = result.artist,
            album = "Online Music",
            durationMs = result.durationSec * 1000L,
            path = "$ONLINE_TRACK_PATH_PREFIX${result.videoUrl}",
            sizeBytes = 0L,
            format = "STREAM",
            audioType = "Stereo",
            hasLyrics = false,
            lyricsText = "",
            thumbnailUrl = result.thumbnailUrl
        )

        // 1. Immediately open full Audio Player Screen
        AudioPlaybackManager.openFullScreen()

        // 2. Immediately stop previous audio and play new track (buffering animation starts immediately)
        AudioPlaybackManager.playTrack(
            context = context,
            track = selectedTrack,
            newQueue = listOf(selectedTrack)
        )

        scope.launch(Dispatchers.IO) {
            // Give the active track's stream resolution a tiny head start before queueing background radio searches
            delay(250L)
            // repeat count for the speed dial + a clear seed for the recommendations (he tapped this song himself)
            OnlineMusicHomeStats.bump(context, result)
            MusicTaste.onUserPicked(context, result)
            // Lyrics are fetched centrally by AudioPlaybackManager.loadLyricsFor().
            // The next songs: same kind of music as the song that is really playing (genre / sub-genre / era / language), other
            // artists, some fresh - built by MusicRecoEngine. The listening itself is tracked by MusicListeningTracker.
            val uniqueCandidates = try {
                if (com.example.util.YtmSession.isConnected()) {
                    val vid = OnlineMusicService.extractVideoId(result.videoUrl).orEmpty()
                    val ytmQueue = try { com.example.util.YtmAccountClient.watchNext(vid) } catch (_: Throwable) { emptyList() }
                    val hiddenAudio = OnlineMediaLibrary.notInterestedSet(context, OnlineMediaLibrary.KIND_AUDIO)
                    val blockedAudio = OnlineMediaLibrary.blockedChannels(context, OnlineMediaLibrary.KIND_AUDIO)
                    ytmQueue.filter {
                        it.videoUrl !in hiddenAudio && it.artist.lowercase(Locale.ROOT) !in blockedAudio
                    }.ifEmpty { MusicRecoEngine.queueAfterPlay(context, result, 30) }
                } else {
                    MusicRecoEngine.queueAfterPlay(context, result, 30)
                }
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (_: Throwable) {
                emptyList<OnlineTrackResult>()
            }

            if (uniqueCandidates.isEmpty()) return@launch

            // Pre-resolve direct stream URLs for the first 5 tracks in parallel with timeout
            val preResolveCount = uniqueCandidates.size.coerceAtMost(5)
            val preResolvedMap = uniqueCandidates.take(preResolveCount).map { item ->
                async {
                    val resolved = withTimeoutOrNull(3500L) {
                        OnlineMusicService.resolveStreamUrl(item.videoUrl)
                    }
                    item.videoUrl to resolved
                }
            }.awaitAll().toMap()

            val recommendedTrackItems = uniqueCandidates.map { item ->
                val recStableId = -(kotlin.math.abs(item.videoUrl.hashCode().toLong()))
                val resolvedUrl = preResolvedMap[item.videoUrl]
                val uri = if (resolvedUrl != null) Uri.parse(resolvedUrl) else Uri.EMPTY
                AudioTrackItem(
                    id = recStableId,
                    uri = uri,
                    title = item.title,
                    artist = item.artist,
                    album = "Online Music",
                    durationMs = item.durationSec * 1000L,
                    path = "$ONLINE_TRACK_PATH_PREFIX${item.videoUrl}",
                    sizeBytes = 0L,
                    format = "STREAM",
                    audioType = "Stereo",
                    thumbnailUrl = item.thumbnailUrl
                )
            }

            withContext(Dispatchers.Main) {
                val currentQ = AudioPlaybackManager.queue.value
                val existingIds = currentQ.map { it.id }.toSet()
                val itemsToAdd = recommendedTrackItems.filter { it.id !in existingIds }
                if (itemsToAdd.isNotEmpty()) {
                    AudioPlaybackManager.updateQueue(currentQ + itemsToAdd)
                }
            }
        }
    }

    fun playQueueFrom(list: List<OnlineTrackResult>) {
        if (list.isEmpty()) return
        val items = list.map { it.toAudioTrackItem() }
        AudioPlaybackManager.openFullScreen()
        AudioPlaybackManager.playTrack(context = context, track = items.first(), newQueue = items)
        scope.launch(Dispatchers.IO) {
            OnlineMusicHomeStats.bump(context, list.first())
            MusicTaste.onUserPicked(context, list.first())
        }
    }
    fun openHomePlaylist(url: String) {
        val open = onOpenSharedPlaylist ?: return
        Toast.makeText(context, "Loading playlist...", Toast.LENGTH_SHORT).show()
        scope.launch {
            val pl = withContext(Dispatchers.IO) { com.example.util.OnlineMusicService.fetchPlaylistDetails(url) }
            if (pl != null && pl.tracks.isNotEmpty()) {
                OnlineMusicHomeStats.recordPlaylist(context, pl)
                open(pl)
            } else {
                Toast.makeText(context, "Could not load playlist", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openArtistByName(name: String) {
        val open = onOpenChannel ?: return
        Toast.makeText(context, "Opening $name...", Toast.LENGTH_SHORT).show()
        scope.launch {
            val ch = withContext(Dispatchers.IO) {
                try { com.example.util.OnlineMusicService.searchArtistChannel(name) } catch (t: kotlinx.coroutines.CancellationException) { throw t } catch (_: Throwable) { null }
            }
            // no channel found: the artist page still opens (songs and playlists of the name come from search)
            open(ch ?: OnlineChannelResult(channelUrl = "artist:$name", name = name, avatarUrl = null, subscriberCountText = null, videoCountText = null, description = null))
        }
    }

    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    // Sort tracks according to global sort parameters
    val sortedTracks = remember(results, sortField, sortDirection, isFeedMode, st.sortTouched) {
        // The recommendation feed keeps its mixed order (and must not reshuffle while new batches append).
        // search results keep their relevance order (original + most popular first) until the user picks a sort order himself
        if (isFeedMode || !st.sortTouched) results else when (sortField) {
            SortField.TITLE -> {
                if (sortDirection == SortDirection.ASCENDING) {
                    results.sortedBy { it.title.lowercase(Locale.ROOT) }
                } else {
                    results.sortedByDescending { it.title.lowercase(Locale.ROOT) }
                }
            }
            SortField.DATE -> {
                if (sortDirection == SortDirection.ASCENDING) {
                    results.sortedBy { it.uploadDateEpochMs ?: 0L }
                } else {
                    results.sortedByDescending { it.uploadDateEpochMs ?: 0L }
                }
            }
            SortField.DURATION -> {
                if (sortDirection == SortDirection.DESCENDING) results.sortedByDescending { it.durationSec }
                else results.sortedBy { it.durationSec }
            }
            SortField.SIZE -> results
            SortField.COUNT -> results
        }
    }

    // Watch-later songs are pinned above everything else in the feed; "Not interested" ones never show.
    val shownTracks = remember(sortedTracks, isFeedMode, watchLaterTracks, hiddenUrls) {
        val pinned = if (isFeedMode) watchLaterTracks.filter { it.videoUrl !in hiddenUrls } else emptyList()
        val pinnedUrls = pinned.map { it.videoUrl }.toSet()
        pinned + sortedTracks.filter { it.videoUrl !in pinnedUrls && it.videoUrl !in hiddenUrls }
    }

    LaunchedEffect(sortedTracks) {
        withContext(Dispatchers.IO) {
            sortedTracks.take(15).forEach { trackResult ->
                if (OnlineMusicService.getCachedAudioMeta(trackResult.videoUrl) == null) {
                    try {
                        OnlineMusicService.probeAudioMetadata(trackResult.videoUrl, trackResult.title)
                        withContext(Dispatchers.Main) {
                            metaUpdateTrigger++
                        }
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    OnlineMusicBrowseAndSearchContent(
        modifier = modifier,
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        searchQuery = searchQuery,
        searchSuggestion = searchSuggestion,
        isCorrectedSearch = isCorrectedSearch,
        isFeedMode = isFeedMode,
        ytmConnected = ytmConnected,
        ytmIgnored = ytmIgnored,
        home = home,
        st = st,
        listState = listState,
        gridState = gridState,
        layoutMode = layoutMode,
        visibleFields = visibleFields,
        isSearching = isSearching,
        results = results,
        hasSearchedOnce = hasSearchedOnce,
        channelResults = channelResults,
        playlistResults = playlistResults,
        shownTracks = shownTracks,
        currentPlayingTrack = currentPlayingTrack,
        isPlaying = isPlaying,
        currentPositionMs = currentPositionMs,
        isLoadingMore = isLoadingMore,
        metaUpdateTrigger = metaUpdateTrigger,
        hiddenUrls = hiddenUrls,
        watchLaterTracks = watchLaterTracks,
        playlistTargets = playlistTargets,
        actionTarget = actionTarget,
        lastActionTarget = lastActionTarget,
        actionState = actionState,
        onClearTarget = { actionTarget = null },
        onSelectTarget = { actionTarget = it },
        onSetDownload = { downloadRequest = it },
        onSetBatchDownload = { batchRequests = it },
        onSetPlaylistTargets = { playlistTargets = it },
        onSetWatchLaterTracks = { watchLaterTracks = it },
        onIncrementHiddenVersion = { hiddenVersion++ },
        onPlayTrack = { playOnlineTrack(it) },
        onPlayQueue = { playQueueFrom(it) },
        onOpenHomePlaylist = { openHomePlaylist(it) },
        onOpenChannel = onOpenChannel,
        onOpenArtist = { openArtistByName(it) },
    )
}
