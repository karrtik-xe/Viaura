package com.example.ui.screens

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.agent.AgentHostHooks
import com.example.agent.ViauraAgentController
import com.example.ui.components.ViauraAgentFabButton
import com.example.ui.components.ViauraCallDock
import com.example.ui.components.ViauraAgentSheet
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioPlaybackManager
import com.example.player.VideoMiniPlayerManager
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.MinimizedAudioPlayer
import com.example.ui.components.MinimizedVideoPlayer
import com.example.ui.components.NavigationTab
import com.example.ui.components.PlayGradientLogoIcon
import com.example.ui.components.StyledIcon
import com.example.ui.components.bounceClick
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.shadow
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.Neutral
import com.example.util.AudioLibraryCache
import com.example.util.AudioPlaybackHistoryManager
import com.example.util.AudioPlaybackResume
import com.example.util.NaturalOrderComparator
import com.example.util.PlaybackHistoryManager
import com.example.util.PlaylistManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Floating Recent/Resume action buttons (Home, Music, Playlist) plus Create Playlist FAB,
 * minimized audio/video player bars, and the full-screen audio player expand host.
 * Feature: Home Floating Controls & Mini Players. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
internal fun BoxScope.HomeFloatingActionButtonsAndMiniPlayers(
    state: HomeScreenState,
    lists: HomeLibraryDerivedLists,
    isDark: Boolean,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit
) {
    val context = state.context
    val uiState = state.uiState
    val currentAudioPlaying by AudioPlaybackManager.currentTrack.collectAsState()
    val miniVideoSession by VideoMiniPlayerManager.session.collectAsState()
    val miniActive = currentAudioPlaying != null || miniVideoSession != null
    val agentState by ViauraAgentController.state.collectAsState()
    val showAgentSheet = agentState.showAgentSheet
    val callBarVisible = agentState.isCallActive && !showAgentSheet && !ViauraCallDock.collapsed
    // height of the audio / video mini player as it is really laid out, so the call bar sits exactly above it
    var miniPlayerHeightPx by remember { mutableIntStateOf(0) }
    val miniPlayerHeight = with(LocalDensity.current) { miniPlayerHeightPx.toDp() }.coerceAtLeast(74.dp)

    val baseFabBottomPadding = when {
        state.isSelectionMode -> 112.dp
        state.activeTabs.isNotEmpty() -> if (miniActive) 144.dp else 84.dp
        else -> if (miniActive) 86.dp else 22.dp
    }

    // the floating buttons move up while the call bar is shown
    val fabBottomPadding = baseFabBottomPadding + if (callBarVisible) 80.dp else 0.dp

    AnimatedVisibility(
        visible = !state.isSelectionMode && state.effectiveSelectedTab == NavigationTab.HOME,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(end = 20.dp, bottom = fabBottomPadding)
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        if (com.example.ai.AiFeaturesSettingsStore.masterState
                ?: remember { com.example.ai.AiFeaturesSettingsStore.load(context).aiFeaturesEnabled }
        ) ViauraAgentFabButton(
            isDark = isDark,
            onClick = { ViauraAgentController.setSheetVisible(true) }
        )
        val fabShape = RoundedCornerShape(20.dp)
        Box(
            modifier = Modifier
                .size(60.dp)
                .liquidGlassOr(fabShape, isDark, elevation = 8.dp, backdropBlur = true) {
                    this
                        .shadow(
                            elevation = 18.dp,
                            shape = fabShape,
                            ambientColor = AccentSkyBlue.copy(alpha = 0.50f),
                            spotColor = AccentPink.copy(alpha = 0.60f)
                        )
                        .clip(fabShape)
                        .background(
                            if (isDark) {
                                Brush.linearGradient(listOf(Neutral.D1E293B.copy(alpha = 0.95f), Neutral.D0F172A.copy(alpha = 0.95f)))
                            } else {
                                Brush.linearGradient(listOf(LightGlassSurface, LightGlassSurface))
                            }
                        )
                        .then(if (isDark) Modifier.border(1.5.dp, AccentGradient, fabShape) else Modifier.border(1.5.dp, LightGlassBorder, fabShape))
                }
                .bounceClick(scaleDown = 0.88f) {
                    val curFolder = state.currentFolder
                    val source = curFolder?.getAllVideos() ?: lists.allLibraryVideos
                    var targetVideo: VideoItem? = null
                    val inFolderRecords = PlaybackHistoryManager.getAllPlaybackRecords(context)
                    for (rec in inFolderRecords) {
                        val found = (if (rec.path.isNotBlank()) source.firstOrNull { it.path == rec.path } else null)
                            ?: (if (rec.uriString.isNotBlank()) source.firstOrNull { it.uri.toString() == rec.uriString } else null)
                            ?: (if (rec.path.isBlank() && rec.uriString.isBlank() && rec.videoId > 0) source.firstOrNull { it.id == rec.videoId } else null)
                        if (found != null) { targetVideo = found; break }
                    }
                    if (targetVideo == null && curFolder == null) {
                        targetVideo = PlaybackHistoryManager.getLastWatchedRecord(context)?.let { record ->
                            if (record.path.isNotBlank()) VideoItem(
                                id = if (record.videoId > 0) record.videoId else 1L,
                                uri = if (record.uriString.isNotBlank()) runCatching { Uri.parse(record.uriString) }.getOrDefault(Uri.EMPTY) else Uri.EMPTY,
                                displayName = record.title.ifBlank { record.path.substringAfterLast('/').ifBlank { "Recent Video" } },
                                path = record.path,
                                sizeBytes = 0L,
                                durationMs = record.durationMs,
                                dateModified = record.lastWatchedTimestamp / 1000L,
                                isNew = false
                            ) else null
                        }
                    }
                    if (targetVideo != null) {
                        val chosen: VideoItem = targetVideo!!
                        val shown = if (curFolder != null && lists.displayedVideos.isNotEmpty()) lists.displayedVideos else source
                        val queue = if (shown.any { it.path == chosen.path }) shown else source
                        onPlayVideo(chosen, if (queue.isNotEmpty()) queue else listOf(chosen))
                    } else if (source.isNotEmpty()) {
                        val ordered = source.sortedWith { a, b -> NaturalOrderComparator.compare(a.displayName, b.displayName) }
                        onPlayVideo(ordered.first(), ordered)
                    }
                }
                .testTag("resume_fab"),
            contentAlignment = Alignment.Center
        ) {
            PlayGradientLogoIcon(size = 32.dp)
        }
        }
    }

    val agentHooks = remember(state, lists, onPlayVideo) {
        fun visibleFolders(): List<com.example.ui.screens.VideoFolder> {
            fun walk(list: List<com.example.ui.screens.VideoFolder>): List<com.example.ui.screens.VideoFolder> =
                list.filterNot { com.example.util.PrivateVaultManager.isFolderPrivate(it.id) }
                    .flatMap { listOf(it) + walk(it.subFolders) }
            return walk(lists.displayedFolders)
        }
        AgentHostHooks(
            viewModel = state.viewModel,
            getLibraryVideos = { lists.allLibraryVideos },
            playVideo = onPlayVideo,
            openSettingsSheet = {
                ViauraAgentController.setSheetVisible(false)
                state.showSettingsSheetState.value = true
            },
            switchTab = { tab ->
                state.switchBottomTab(tab)
                ViauraAgentController.setSheetVisible(false)
            },
            closeSettingsSheet = {
                val open = state.showSettingsSheetState.value
                state.showSettingsSheetState.value = false
                open
            },
            openFolder = { name ->
                val all = visibleFolders()
                val found = all.firstOrNull { it.name.equals(name, true) } ?: all.firstOrNull { it.name.contains(name, true) }
                if (found != null) {
                    state.switchBottomTab(NavigationTab.HOME)
                    state.folderStack.clear()
                    state.pushFolder(found)
                }
                found != null
            },
            openPlaylist = { name ->
                val all = PlaylistManager.getPlaylists(context)
                val found = all.firstOrNull { it.name.equals(name, true) } ?: all.firstOrNull { it.name.contains(name, true) }
                if (found != null) {
                    state.switchBottomTab(NavigationTab.PLAYLISTS)
                    // the tab change effect clears the selection first
                    state.coroutineScope.launch {
                        kotlinx.coroutines.delay(300L)
                        state.selectedPlaylist = found
                    }
                }
                found != null
            },
            openOtube = {
                state.switchBottomTab(NavigationTab.MUSIC)
                state.coroutineScope.launch {
                    kotlinx.coroutines.delay(300L)
                    state.selectedMusicFolder = com.example.ui.screens.ONLINE_FOLDER_ITEM
                }
            },
            openVitube = {
                state.switchBottomTab(NavigationTab.HOME)
                state.folderStack.clear()
                com.example.ui.components.OnlineVideoFeedState.isOpen = true
            },
            getTopOtubeTracks = {
                val fromHome = com.example.ui.components.OnlineMusicHomeState.sections.flatMap { sec ->
                    when (sec) {
                        is com.example.ui.components.OmHomeSection.SongMixes -> sec.tracks
                        is com.example.ui.components.OmHomeSection.SongColumns -> sec.tracks
                        is com.example.ui.components.OmHomeSection.SongCards -> sec.cards.flatMap { it.tracks }
                        is com.example.ui.components.OmHomeSection.Squares -> sec.playAll.ifEmpty { sec.items.mapNotNull { it.track } }
                        is com.example.ui.components.OmHomeSection.SpeedDial -> sec.tiles.mapNotNull { it.track }
                        is com.example.ui.components.OmHomeSection.ArtistRow -> sec.items.mapNotNull { it.track }
                        is com.example.ui.components.OmHomeSection.Community -> sec.items.mapNotNull { it.track }
                        else -> emptyList()
                    }
                }
                fromHome.ifEmpty { com.example.ui.components.OnlineAudioFeedState.results }
                    .ifEmpty { com.example.ui.components.OnlineAudioFeedState.savedFeed.orEmpty() }
            },
            appPlaces = {
                "Folders: " + visibleFolders().take(40).joinToString(" | ") { it.name } +
                    "\nPlaylists: " + PlaylistManager.getPlaylists(context).take(30).joinToString(" | ") { it.name }
            }
        )
    }
    SideEffect { ViauraAgentController.updateHost(agentHooks) }

    if (showAgentSheet) {
        ViauraAgentSheet(
            isDark = isDark,
            glassTransparency = uiState.glassBlurTransparency,
            hostHooks = agentHooks,
            onDismiss = { ViauraAgentController.setSheetVisible(false) }
        )
    }

    AnimatedVisibility(
        visible = !state.isSelectionMode && state.effectiveSelectedTab == NavigationTab.MUSIC,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(end = 20.dp, bottom = fabBottomPadding)
    ) {
        val fabShape = RoundedCornerShape(20.dp)
        Box(
            modifier = Modifier
                .size(60.dp)
                .liquidGlassOr(fabShape, isDark, elevation = 8.dp, backdropBlur = true) {
                    this
                        .shadow(18.dp, fabShape, ambientColor = AccentSkyBlue.copy(alpha = 0.50f), spotColor = AccentPink.copy(alpha = 0.60f))
                        .clip(fabShape)
                        .background(if (isDark) Brush.linearGradient(listOf(Neutral.D1E293B.copy(alpha = 0.95f), Neutral.D0F172A.copy(alpha = 0.95f))) else Brush.linearGradient(listOf(LightGlassSurface, LightGlassSurface)))
                        .then(if (isDark) Modifier.border(1.5.dp, AccentGradient, fabShape) else Modifier.border(1.5.dp, LightGlassBorder, fabShape))
                }
                .bounceClick(scaleDown = 0.88f) {
                    state.coroutineScope.launch(Dispatchers.IO) {
                        val folderPath = state.selectedMusicFolder?.path
                        val inOnlineFolder = folderPath == ONLINE_FOLDER_SENTINEL_PATH
                        val resume = if (inOnlineFolder) AudioPlaybackHistoryManager.getLastOnlineTrack(context)
                        else AudioPlaybackHistoryManager.getLastTrack(context, folderPath)
                        val sessionQueue = if (resume != null) AudioPlaybackManager.queueOfLastSession(context, resume) else emptyList()
                        val firstRun: List<AudioTrackItem> = if (resume == null && !inOnlineFolder) {
                            val all = AudioLibraryCache.getCachedTracks().orEmpty()
                            val inFolder = if (folderPath.isNullOrBlank()) all else all.filter { it.path.startsWith(folderPath) }
                            inFolder.sortedWith { a, b -> NaturalOrderComparator.compare(a.title, b.title) }
                        } else emptyList()
                        withContext(Dispatchers.Main) {
                            if (resume != null) {
                                AudioPlaybackManager.playRecentTrack(context, resume, sessionQueue = sessionQueue)
                            } else if (firstRun.isNotEmpty()) {
                                AudioPlaybackManager.playTrack(context, firstRun.first(), firstRun)
                                AudioPlaybackManager.openFullScreen()
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            PlayGradientLogoIcon(size = 32.dp)
        }
    }

    AnimatedVisibility(
        visible = !state.isSelectionMode && state.effectiveSelectedTab == NavigationTab.PLAYLISTS && state.selectedPlaylist != null,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(end = 20.dp, bottom = fabBottomPadding)
    ) {
        val fabShape = RoundedCornerShape(20.dp)
        Box(
            modifier = Modifier
                .size(60.dp)
                .liquidGlassOr(fabShape, isDark, elevation = 8.dp, backdropBlur = true) {
                    this
                        .shadow(18.dp, fabShape, ambientColor = AccentSkyBlue.copy(alpha = 0.50f), spotColor = AccentPink.copy(alpha = 0.60f))
                        .clip(fabShape)
                        .background(if (isDark) Brush.linearGradient(listOf(Neutral.D1E293B.copy(alpha = 0.95f), Neutral.D0F172A.copy(alpha = 0.95f))) else Brush.linearGradient(listOf(LightGlassSurface, LightGlassSurface)))
                        .then(if (isDark) Modifier.border(1.5.dp, AccentGradient, fabShape) else Modifier.border(1.5.dp, LightGlassBorder, fabShape))
                }
                .bounceClick(scaleDown = 0.88f) {
                    val pl = state.selectedPlaylist ?: return@bounceClick
                    if (pl.isAudio) {
                        state.coroutineScope.launch(Dispatchers.IO) {
                            val tracks = PlaylistManager.getAudioTracksForPlaylist(context, pl)
                            var target: AudioTrackItem? = null
                            var resumeRec: AudioPlaybackResume? = null
                            for (rec in AudioPlaybackHistoryManager.getAllHistory(context)) {
                                val found = if (rec.path.isNotBlank()) tracks.firstOrNull { it.path == rec.path } else null
                                if (found != null) { target = found; resumeRec = rec; break }
                            }
                            val chosen = target ?: tracks.firstOrNull()
                            val startAt = resumeRec?.takeIf { !it.isFinished }?.positionMs ?: 0L
                            withContext(Dispatchers.Main) {
                                if (chosen != null) {
                                    AudioPlaybackManager.playTrack(context, chosen, tracks, startAt)
                                    AudioPlaybackManager.openFullScreen()
                                }
                            }
                        }
                        return@bounceClick
                    }
                    state.coroutineScope.launch(Dispatchers.IO) {
                        val source = PlaylistManager.getVideosForPlaylist(pl, lists.allLibraryVideos)
                        var target: VideoItem? = null
                        for (rec in PlaybackHistoryManager.getAllPlaybackRecords(context)) {
                            val found = (if (rec.path.isNotBlank()) source.firstOrNull { it.path == rec.path } else null)
                                ?: (if (rec.uriString.isNotBlank()) source.firstOrNull { it.uri.toString() == rec.uriString } else null)
                            if (found != null) { target = found; break }
                        }
                        val chosen = target ?: source.firstOrNull()
                        withContext(Dispatchers.Main) {
                            if (chosen != null) onPlayVideo(chosen, source)
                        }
                    }
                }
                .testTag("playlist_resume_fab"),
            contentAlignment = Alignment.Center
        ) {
            PlayGradientLogoIcon(size = 32.dp)
        }
    }

    AnimatedVisibility(
        visible = !state.isSelectionMode && state.effectiveSelectedTab == NavigationTab.PLAYLISTS && state.selectedPlaylist == null,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(end = 20.dp, bottom = fabBottomPadding)
    ) {
        val fabShape = if (LocalMaterial3Expressive.current) CircleShape else RoundedCornerShape(20.dp)
        Row(
            modifier = Modifier
                .height(60.dp)
                .liquidGlassOr(fabShape, isDark, elevation = 8.dp, backdropBlur = true) {
                    this
                        .shadow(18.dp, fabShape, ambientColor = AccentSkyBlue.copy(alpha = 0.50f), spotColor = AccentPink.copy(alpha = 0.60f))
                        .clip(fabShape)
                        .background(if (isDark) Brush.linearGradient(listOf(Neutral.D1E293B.copy(alpha = 0.95f), Neutral.D0F172A.copy(alpha = 0.95f))) else Brush.linearGradient(listOf(LightGlassSurface, LightGlassSurface)))
                        .then(if (isDark) Modifier.border(1.5.dp, AccentGradient, fabShape) else Modifier.border(1.5.dp, LightGlassBorder, fabShape))
                }
                .bounceClick(scaleDown = 0.92f) { state.playlistCreateRequest++ }
                .padding(horizontal = 20.dp)
                .testTag("playlist_create_fab"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StyledIcon(
                imageVector = Icons.Outlined.Add,
                contentDescription = "Create Playlist",
                tint = AccentSkyBlue,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Create Playlist",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color.White else Neutral.D0F172A
            )
        }
    }

    val miniPlayerBottomPadding by androidx.compose.animation.core.animateDpAsState(
        targetValue = when {
            state.isSelectionMode -> 112.dp
            state.activeTabs.isNotEmpty() -> 70.dp
            else -> 12.dp
        },
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
        ),
        label = "mini_player_bottom_padding"
    )

    val callMiniBottomPadding = if (miniActive) miniPlayerBottomPadding + miniPlayerHeight else miniPlayerBottomPadding

    // the call UI itself is drawn at app root; Home only tells it how high the bar must sit
    SideEffect { ViauraCallDock.homeBottom = callMiniBottomPadding }
    DisposableEffect(Unit) { onDispose { ViauraCallDock.homeBottom = null } }

    MinimizedAudioPlayer(
        isDark = isDark,
        glassBlurTransparency = uiState.glassBlurTransparency,
        onExpand = { AudioPlaybackManager.openFullScreen() },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = miniPlayerBottomPadding)
            .onSizeChanged { if (it.height > 0) miniPlayerHeightPx = it.height }
    )

    MinimizedVideoPlayer(
        isDark = isDark,
        glassBlurTransparency = uiState.glassBlurTransparency,
        onExpand = {
            VideoMiniPlayerManager.session.value?.let { s ->
                state.viewModel?.startPlaying(s.video, s.playlist)
            }
        },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = miniPlayerBottomPadding)
            .onSizeChanged { if (it.height > 0) miniPlayerHeightPx = it.height }
    )
}
