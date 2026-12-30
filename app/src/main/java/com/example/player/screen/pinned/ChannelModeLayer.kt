package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.ui.components.HeaderBar
import com.example.ui.state.ThemeMode
import com.example.ui.state.UiState
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.Neutral
import java.io.File

/**
 * Portrait pinned-video ("channel") overlay layer with header bar, draggable details collapse handle,
 * search layer, and in-player channel details sheet.
 * Feature: Pinned Video Player Layer. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */

/**
 * Portrait channel player layer (header, details / recommended list, bottom handle, channel page). Kept OUT of VideoPlayerScreen on
 * purpose: that function is huge, and adding more locals to it made R8 produce a class the Android verifier rejects (VerifyError on opening a video).
 */
@Composable
internal fun BoxScope.ChannelModeLayer(
    currentVideo: VideoItem?,
    currentPlaylist: List<VideoItem>,
    uiState: UiState,
    chCardH: androidx.compose.ui.unit.Dp,
    onHeaderBack: () -> Unit,
    onPlayItem: (VideoItem) -> Unit
) {
    // same page metrics as the player screen computes for the card (kept identical on purpose)
    val chIsDark = uiState.themeMode == ThemeMode.DARK ||
        (uiState.themeMode == ThemeMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())
    val chPageBg = when {
        chIsDark && uiState.amoledBlackMode -> com.example.ui.theme.DarkBackgroundStart
        chIsDark -> Neutral.D1B2630
        uiState.themeMode == ThemeMode.SYSTEM -> Neutral.FFFFFF
        else -> Neutral.DAE3E9
    }
    val chScale = (0.85f + 0.15f * ((uiState.appScale.coerceIn(1f, 100f) - 1f) / 99f)).coerceIn(0.85f, 1.00f)
    val chHPad = (14f * chScale).dp
    val chStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val chHeaderBottom = chStatusTop + (58f * chScale).dp + (6f * chScale).dp
    var channelCardsHidden by remember { mutableStateOf(false) }
    var openedChannel by remember { mutableStateOf<com.example.util.OnlineChannelResult?>(null) }
    val chScaledDensity = LocalDensity.current.let { d -> Density(d.density * chScale, d.fontScale * chScale) }
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(top = chStatusTop, start = chHPad, end = chHPad)
    ) {
        CompositionLocalProvider(LocalDensity provides chScaledDensity) {
            HeaderBar(
                title = when {
                    isProviderPlayback(currentVideo) -> providerNameOf(currentVideo)
                    // same name as the online video folder (Vitube)
                    currentVideo?.isOnline == true -> "Vitube"
                    currentVideo?.isNetworkStream == true -> "Network"
                    currentVideo?.isDirectStream == true -> "Stream"
                    currentVideo != null && com.example.util.media.PluginQueuedEpisodes.isQueued(currentVideo.path) ->
                        currentVideo.channelName?.takeIf { it.isNotBlank() } ?: "Media"
                    else -> currentVideo?.path?.let { File(it).parentFile?.name }?.takeIf { it.isNotBlank() } ?: "Player"
                },
                themeMode = uiState.themeMode,
                // online video: the shining app logo stays on the left like inside Vitube (the phone's back still leaves the player)
                onBackClick = if (currentVideo?.isOnline == true && !isProviderPlayback(currentVideo)) null else onHeaderBack,
                onSearchClick = { PinnedHeaderUi.onHeaderAction(com.example.util.PlayerHeaderAction.SEARCH) },
                onSortClick = null,
                onSettingsClick = { PinnedHeaderUi.onHeaderAction(com.example.util.PlayerHeaderAction.SETTINGS) }
            )
        }
    }
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxSize()
            .padding(top = chHeaderBottom + PinnedHeaderUi.searchExtra + chCardH + 8.dp, start = chHPad, end = chHPad)
    ) {
        CompositionLocalProvider(LocalDensity provides chScaledDensity) {
            if (isProviderPlayback(currentVideo)) {
                ProviderPlayerSection(
                    video = currentVideo,
                    playlist = currentPlaylist,
                    uiState = uiState,
                    isDark = chIsDark,
                    cardsHidden = channelCardsHidden,
                    onPlayItem = onPlayItem
                )
            } else {
                ChannelPlayerSection(
                    video = currentVideo,
                    playlist = currentPlaylist,
                    uiState = uiState,
                    isDark = chIsDark,
                    cardsHidden = channelCardsHidden,
                    onOpenChannel = { openedChannel = it },
                    onPlayItem = onPlayItem
                )
            }
        }
    }

    // Handle on the bottom gradient border line of the video card: drag up = title / subscribe / comments cards hide
    // (recommended list moves up), drag down (or tap) = they come back.
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = chHPad, end = chHPad, top = chHeaderBottom + PinnedHeaderUi.searchExtra + chCardH - 4.dp)
            .fillMaxWidth()
            .height(24.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .fillMaxHeight()
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        if (dragAmount < -4f) channelCardsHidden = true
                        else if (dragAmount > 4f) channelCardsHidden = false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { channelCardsHidden = !channelCardsHidden },
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(AccentGradient)
            )
        }
    }

    // Header buttons: search bar + results, Sort & View popup and Settings sheet all open here, the video keeps playing (no mini player).
    PinnedSearchLayer(
        isDark = chIsDark,
        uiState = uiState,
        chScale = chScale,
        chHeaderBottom = chHeaderBottom,
        chHPad = chHPad,
        chCardH = chCardH,
        pageBg = chPageBg,
        onPlayVideo = onPlayItem,
        onOpenChannel = { openedChannel = it }
    )

    // Channel page opened from the video's channel row. It lives INSIDE the player, so Back closes only this page
    // and the same video is still there (the player is never left).
    val chOpened = openedChannel
    if (chOpened != null) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxSize()
                .background(chPageBg)
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            com.example.ui.screens.ChannelDetailScreen(
                channel = chOpened,
                uiState = uiState,
                viewModel = null,
                isDark = chIsDark,
                isAudioMode = false,
                onBack = { openedChannel = null },
                onPlayVideo = { v, _ ->
                    openedChannel = null
                    onPlayItem(v)
                }
            )
        }
    }

    // Full-screen in-tree portal for player bottom sheets in Pinned Video Layout.
    // Renders ABOVE the pinned video, details, search layer, and channel page with zero Dialog resize/glitch.
    val portalContent = com.example.ui.components.PinnedPanelPortal.content
    if (portalContent != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            portalContent(this)
        }
    }
}
