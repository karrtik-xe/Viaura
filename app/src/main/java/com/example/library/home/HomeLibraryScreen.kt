package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.background.AnimatedBackground
import com.example.background.BackgroundType
import com.example.background.rememberActiveBackground
import com.example.player.AudioPlaybackManager
import com.example.ui.components.AudioPlayerExpandHost
import com.example.ui.components.DynamicBottomNavigation
import com.example.ui.components.ExpressiveShapeClock
import com.example.ui.components.LiquidBackdropState
import com.example.ui.components.LocalExpressiveShapeEpoch
import com.example.ui.components.LocalInsideLiquidBackdropSource
import com.example.ui.components.LocalLiquidBackdrop
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.NavigationTab
import com.example.ui.components.liquidBackdropSource
import com.example.ui.components.swipeBetweenTabs
import com.example.ui.state.AppLanguage
import com.example.ui.state.AppViewModel
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.HwAccelMode
import com.example.ui.state.ThemeMode
import com.example.ui.state.UiState

/**
 * Primary Home screen entry point coordinating state, side effects, backdrop, header,
 * tab host, floating action buttons, bottom navigation bar, and modal overlays.
 * Feature: Home Library. Entry point: HomeScreen (called by MainActivity in app/AppEntryActivity.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
@Composable
fun HomeScreen(
    uiState: UiState,
    viewModel: AppViewModel? = null,
    onThemeChange: (ThemeMode) -> Unit,
    onScaleChange: (Float) -> Unit,
    onGlassBlurTransparencyChange: (Float) -> Unit = {},
    onSideBySideChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onFrameStepChange: (Int) -> Unit = {},
    onCopyTimestampChange: (Boolean) -> Unit = {},
    onHwAccelModeChange: (HwAccelMode) -> Unit = {},
    onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit = {},
    onRequestPermissions: (() -> Unit)? = null,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit = { _, _ -> }
) {
    val state = rememberHomeScreenState(uiState = uiState, viewModel = viewModel)
    val lists = rememberHomeLibraryDerivedLists(state = state)
    HomeScreenEffects(state = state, lists = lists)

    val palette = rememberHomeVisualPalette(uiState)
    val isDark = palette.isDark

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, uiState.appScale) {
        val factor = (0.85f + 0.15f * ((uiState.appScale.coerceIn(1f, 100f) - 1f) / 99f)).coerceIn(0.85f, 1.00f)
        Density(
            density = baseDensity.density * factor,
            fontScale = baseDensity.fontScale * factor
        )
    }

    val currentStatusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val currentCutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val currentTopInset = maxOf(currentStatusBarTop, currentCutoutTop)
    if (currentTopInset > 0.dp && currentTopInset.value != state.stableTopInsetFloat) {
        state.stableTopInsetFloat = currentTopInset.value
    }
    val safeTopPadding = when {
        currentTopInset > 0.dp -> currentTopInset
        state.stableTopInsetFloat > 0f -> state.stableTopInsetFloat.dp
        else -> 36.dp
    }

    val backdropLayer = rememberGraphicsLayer()
    val backdropState = remember(backdropLayer) { LiquidBackdropState(backdropLayer) }

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalLiquidBackdrop provides backdropState
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val tabSwipeIndex = state.activeTabs.indexOf(state.barSelectedTab)
            val tabSwipeBlocked = state.currentFolder != null ||
                state.isOnlineVideoOpen ||
                state.selectedMusicFolder != null ||
                state.selectedRecentsFolder != null ||
                state.selectedPlaylist != null ||
                MediaDetailState.plugin != null ||
                MediaDetailState.provider != null ||
                (state.effectiveSelectedTab == NavigationTab.NETWORK && state.showDownloads && !state.isDownloadsBarTab) ||
                state.isSelectionMode ||
                state.isSlashSearchMode

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.backgroundBrush)
                    .liquidBackdropSource(backdropState, LocalLiquidGlass.current)
            ) {
                val screenShapeEpoch = remember(state.effectiveSelectedTab, state.currentFolder?.id) {
                    ExpressiveShapeClock.next()
                }
                CompositionLocalProvider(
                    LocalLiquidBackdrop provides null,
                    LocalInsideLiquidBackdropSource provides true,
                    LocalExpressiveShapeEpoch provides screenShapeEpoch
                ) {
                    val activeBackdrop = rememberActiveBackground()
                    if (activeBackdrop.type != BackgroundType.NONE &&
                        (uiState.themeMode != ThemeMode.SYSTEM || activeBackdrop.overWallpaper)
                    ) {
                        AnimatedBackground(type = activeBackdrop.type, parallax = activeBackdrop.parallax)
                    }

                    val densityLocal = LocalDensity.current
                    val headerHeightPxState = remember { mutableStateOf(0) }
                    val headerHeightDp = if (headerHeightPxState.value > 0) {
                        with(densityLocal) { headerHeightPxState.value.toDp() }
                    } else 60.dp

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .swipeBetweenTabs(
                                enabled = state.activeTabs.size > 1 && !tabSwipeBlocked,
                                canGoNext = tabSwipeIndex in 0 until state.activeTabs.size - 1,
                                canGoPrevious = tabSwipeIndex > 0,
                                onNext = { state.activeTabs.getOrNull(tabSwipeIndex + 1)?.let(state::switchBottomTab) },
                                onPrevious = { state.activeTabs.getOrNull(tabSwipeIndex - 1)?.let(state::switchBottomTab) }
                            )
                            .padding(top = safeTopPadding + 8.dp)
                            .padding(horizontal = 16.dp)
                    ) {
                        HomeHeaderAndSearchBar(
                            state = state,
                            lists = lists,
                            palette = palette,
                            onHeaderHeightPx = { headerHeightPxState.value = it }
                        )

                        HomeTabContentHost(
                            state = state,
                            lists = lists,
                            palette = palette,
                            headerHeightDp = headerHeightDp,
                            onPlayVideo = onPlayVideo
                        )
                    }
                }
            }

            HomeFloatingActionButtonsAndMiniPlayers(
                state = state,
                lists = lists,
                isDark = isDark,
                onPlayVideo = onPlayVideo
            )

            val isFullScreenAudioOpen by AudioPlaybackManager.isFullScreenOpen.collectAsState()

            val isInsideAnyFolder = state.currentFolder != null ||
                state.isOnlineVideoOpen ||
                state.selectedMusicFolder != null ||
                state.selectedRecentsFolder != null ||
                state.selectedPlaylist != null ||
                MediaDetailState.plugin != null

            if (!state.isSelectionMode && !isInsideAnyFolder && !isFullScreenAudioOpen && state.activeTabs.isNotEmpty()) {
                DynamicBottomNavigation(
                    selectedTab = state.barSelectedTab,
                    onTabSelected = state::switchBottomTab,
                    showHomeTab = uiState.showHomeTab,
                    showMusicTab = uiState.showMusicTab,
                    showRecentsTab = uiState.showRecentsTab,
                    showPlaylistsTab = uiState.showPlaylistsTab,
                    showNetworkTab = uiState.showNetworkTab,
                    showDownloadsTab = uiState.showDownloadsTab,
                    showMediaServersTab = uiState.showMediaServersTab,
                    showJellyfinTab = uiState.showJellyfinTab,
                    showPlexTab = uiState.showPlexTab,
                    showEmbyTab = uiState.showEmbyTab,
                    bottomTabOrder = uiState.bottomTabOrder,
                    isDark = isDark,
                    glassBlurTransparency = uiState.glassBlurTransparency,
                    tabNavigationStyle = uiState.tabNavigationStyle,
                    lang = uiState.language,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                )
            }

            HomeSelectionActionBarHost(
                state = state,
                lists = lists,
                isDark = isDark
            )

            AudioPlayerExpandHost(
                isOpen = isFullScreenAudioOpen,
                isDark = isDark,
                glassBlurTransparency = uiState.glassBlurTransparency,
                onCollapse = { AudioPlaybackManager.collapseToMiniPlayer() },
                clearLiquidBackdrop = true
            )

            HomeInfoAndSettingsOverlays(
                state = state,
                lists = lists,
                isDark = isDark,
                onRequestPermissions = onRequestPermissions,
                onPlayVideo = onPlayVideo
            )

            HomeSortAndViewDialogHost(
                state = state,
                isDark = isDark
            )

            HomeFileMutationDialogsHost(
                state = state,
                lists = lists,
                isDark = isDark,
                onThemeChange = onThemeChange,
                onScaleChange = onScaleChange,
                onGlassBlurTransparencyChange = onGlassBlurTransparencyChange,
                onSideBySideChange = onSideBySideChange,
                onLanguageChange = onLanguageChange,
                onFrameStepChange = onFrameStepChange,
                onCopyTimestampChange = onCopyTimestampChange,
                onHwAccelModeChange = onHwAccelModeChange,
                onGestureSensitivityModeChange = onGestureSensitivityModeChange
            )
        }
    }
}
