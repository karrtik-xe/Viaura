package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.example.background.PageBackdrop
import com.example.ui.components.ViauraExpressiveLoadingIndicator
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.PlayerLayoutConfig
import com.example.ui.state.PlayerSettings
import com.example.ui.state.SeekbarStyle
import com.example.ui.state.UiState
import com.example.ui.theme.AccentGradient

/**
 * Top-level video player screen entry point and layout container orchestrating surface rendering,
 * ambience glow, buffering/error overlays, controls overlay, file trees, and pinned portrait layer.
 * Feature: Video Player Host. Entry point: VideoPlayerScreen.
 * Documented in: brain/categories/player-video.md.
 */
@Composable
fun VideoPlayerScreen(
    video: VideoItem?,
    playlist: List<VideoItem> = emptyList(),
    uiState: UiState,
    onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit = {},
    onSeekbarStyleChange: (SeekbarStyle) -> Unit = {},
    onPlayerLayoutConfigChange: (PlayerLayoutConfig) -> Unit = {},
    onResetPlayerLayoutConfig: () -> Unit = {},
    onLandscapeChanged: (Boolean) -> Unit = {},
    onPlayerSettingsChange: (PlayerSettings) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Thin entry point that only resolves the default values. The real player below has NO default parameters: R8 produced
    // invalid bytecode for the default-value prologue of this very large function (VerifyError when a video was opened).
    VideoPlayerScreenImpl(
        video, playlist, uiState, onGestureSensitivityModeChange, onSeekbarStyleChange, onPlayerLayoutConfigChange,
        onResetPlayerLayoutConfig, onLandscapeChanged, onPlayerSettingsChange, onBack, modifier
    )
}

/**
 * Ultra-Fast, Zero-Lag Video Player Screen with Native XE & ASS Subtitle Engine
 */
@Composable
private fun VideoPlayerScreenImpl(
    video: VideoItem?,
    playlist: List<VideoItem>,
    uiState: UiState,
    onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit,
    onSeekbarStyleChange: (SeekbarStyle) -> Unit,
    onPlayerLayoutConfigChange: (PlayerLayoutConfig) -> Unit,
    onResetPlayerLayoutConfig: () -> Unit,
    onLandscapeChanged: (Boolean) -> Unit,
    onPlayerSettingsChange: (PlayerSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier
) {
    val state = rememberVideoPlayerScreenState(
        video = video,
        playlist = playlist,
        uiState = uiState,
        onGestureSensitivityModeChange = onGestureSensitivityModeChange,
        onSeekbarStyleChange = onSeekbarStyleChange,
        onPlayerLayoutConfigChange = onPlayerLayoutConfigChange,
        onResetPlayerLayoutConfig = onResetPlayerLayoutConfig,
        onLandscapeChanged = onLandscapeChanged,
        onPlayerSettingsChange = onPlayerSettingsChange,
        onBack = onBack,
        modifier = modifier
    )

    VideoPlayerLifecycleEffects(state)
    VideoPlayerPlaybackEffects(state)

    val currentConfig = state.configuration
    val shouldRotateForExit = state.shouldRotateForExit
    val channelMode = state.channelMode
    val chScale = (0.85f + 0.15f * ((uiState.appScale.coerceIn(1f, 100f) - 1f) / 99f)).coerceIn(0.85f, 1.00f)
    val chHPad = (14f * chScale).dp
    val chStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val chHeaderBottom = chStatusTop + (58f * chScale).dp + (6f * chScale).dp
    val chCardShape = RoundedCornerShape(16.dp)

    val exitCornerRadius by animateDpAsState(
        targetValue = if (state.isExitingPlayer) 30.dp else 0.dp,
        animationSpec = tween(180),
        label = "PlayerExitCornerRadius"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(exitCornerRadius))
            .background(if (channelMode) state.chPageBg else Color.Black)
            .graphicsLayer {
                translationY = state.dismissDragAnim.value
            },
        contentAlignment = Alignment.Center
    ) {
        if (channelMode) PageBackdrop(uiState.themeMode)
        BoxWithConstraints(
            modifier = if (state.entryFakeLandscape || shouldRotateForExit) {
                val screenW = currentConfig.screenWidthDp.dp
                val screenH = currentConfig.screenHeightDp.dp
                val fakeRotation = if (shouldRotateForExit) state.exitRotationSign else state.entryFakeRotation
                (if (shouldRotateForExit && state.exitUpsideDown) Modifier.fillMaxSize() else Modifier.requiredSize(screenH, screenW))
                    .graphicsLayer {
                        rotationZ = fakeRotation
                    }
            } else if (channelMode) {
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = chHPad, end = chHPad, top = chHeaderBottom + PinnedHeaderUi.searchExtra)
                    .fillMaxWidth()
                    .height(state.chCardH)
                    .consumeWindowInsets(WindowInsets.statusBars)
                    .consumeWindowInsets(WindowInsets.navigationBars)
                    .clip(chCardShape)
                    .border(1.5.dp, AccentGradient, chCardShape)
            } else {
                Modifier.fillMaxSize()
            }.background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val containerW = maxWidth.value
            val containerH = maxHeight.value
            val vw = if (state.realVideoWidth > 0) state.realVideoWidth.toFloat() else 16f
            val vh = if (state.realVideoHeight > 0) state.realVideoHeight.toFloat() else 9f

            val fillScale = remember(containerW, containerH, vw, vh) {
                val scaleX = if (vw > 0f) containerW / vw else 1f
                val scaleY = if (vh > 0f) containerH / vh else 1f
                val minScale = minOf(scaleX, scaleY)
                val maxScale = maxOf(scaleX, scaleY)
                if (minScale > 0.0001f) (maxScale / minScale).coerceAtLeast(1.0f) else 1.0f
            }

            val baseDisplayScale = when (state.aspectRatioMode) {
                AspectRatioMode.FIT -> 1.0f
                AspectRatioMode.FILL -> fillScale
                AspectRatioMode.CROP -> fillScale * 1.25f
                AspectRatioMode.ORIGINAL -> 1.0f
            }

            val targetDisplayScale = baseDisplayScale * state.videoZoomScale
            val animatedDisplayScale by animateFloatAsState(
                targetValue = targetDisplayScale,
                animationSpec = if (state.isPinchZooming) {
                    snap()
                } else {
                    tween(
                        durationMillis = 200,
                        easing = FastOutSlowInEasing
                    )
                },
                label = "VideoDisplayScale"
            )

            val effectiveDisplayScale = if (state.isPinchZooming) targetDisplayScale else animatedDisplayScale
            VideoScalableSurfaceLayer(state, targetDisplayScale, animatedDisplayScale)
            VideoAmbienceGlowLayer(state, effectiveDisplayScale)

            val initialOnlineLoad = state.isOnlineStreamOrMedia &&
                state.isInitialStreamLoading &&
                !state.controllerEof &&
                state.streamError.isNullOrBlank() &&
                !state.allServersFailed &&
                state.queuedResolveError.isNullOrBlank()
            val showBufferingSpinner = state.queuedResolving || initialOnlineLoad || (
                state.isBuffering &&
                    (state.isPlaying || state.controllerPlayWhenReady) &&
                    (state.isOnlineStreamOrMedia || (uiState.playerSettings.showLoadingCircle && state.isInitialStreamLoading))
                )
            if (showBufferingSpinner) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    ViauraExpressiveLoadingIndicator(
                        size = 56.dp,
                        isDark = true
                    )
                }
            }

            VideoResolveErrorOverlay(state)
            VideoAllServersFailedOverlay(state)
            VideoPlayerOverlayHost(state)
            VideoSubtitleAndAudioFileTrees(state)
        }
        if (channelMode) {
            ChannelModeLayer(
                currentVideo = state.currentVideo,
                currentPlaylist = state.currentPlaylist,
                uiState = uiState,
                chCardH = state.chCardH,
                onHeaderBack = { state.exitPlayerNow(toMini = true) },
                onPlayItem = { item ->
                    val at = state.currentPlaylist.indexOfFirst { it.path == item.path }
                    if (at >= 0) {
                        state.playEpisodeAtIndex(at)
                    } else {
                        state.currentPlaylist = state.currentPlaylist + item
                        state.playEpisodeAtIndex(state.currentPlaylist.lastIndex)
                    }
                }
            )
        }
    }
}
