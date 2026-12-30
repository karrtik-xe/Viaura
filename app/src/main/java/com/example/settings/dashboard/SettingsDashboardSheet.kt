package com.example.ui.components

import androidx.compose.foundation.layout.statusBars
import com.example.ui.theme.Neutral
import com.example.ui.theme.*
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.key
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.gestures.animateScrollBy
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.player.AudioChannelMode
import com.example.player.SubtitleFontManager
import com.example.ui.state.AppLanguage
import com.example.ui.state.AppThemeVariant
import com.example.ui.state.ControlsAnimationStyle
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.HwAccelMode
import com.example.ui.state.PlayerSettings
import com.example.ui.state.ScreenNavigationStyle
import com.example.ui.state.SeekbarStyle
import com.example.ui.state.TabNavigationStyle
import com.example.ui.state.ThemeMode
import com.example.ui.state.ThumbnailQuality
import com.example.ui.state.ThumbnailStrategy
import com.example.ui.state.UiState
import com.example.ui.state.VideoOpeningAnimation
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.screens.LocalGlassBlurTransparency
import kotlinx.coroutines.launch
import com.example.ui.state.AppStrings

/**
 * Main Settings dashboard bottom sheet hosting horizontal category pager, quick search, and folder/video selector sheets.
 * Feature: Settings Dashboard. Entry point: SettingsSheet.
 * Documented in: brain/categories/settings.md.
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    uiState: UiState,
    onDismiss: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onScaleChange: (Float) -> Unit = {},
    onGlassBlurTransparencyChange: (Float) -> Unit = {},
    onSideBySideChange: (Boolean) -> Unit = {},
    onLanguageChange: (AppLanguage) -> Unit = {},
    onFrameStepChange: (Int) -> Unit = {},
    onCopyTimestampChange: (Boolean) -> Unit = {},
    onHwAccelModeChange: (HwAccelMode) -> Unit = {},
    onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit = {},
    onShowPlayerNotificationsChange: (Boolean) -> Unit = {},
    onSeekbarStyleChange: (SeekbarStyle) -> Unit = {},
    onPlayerLayoutConfigChange: (com.example.ui.state.PlayerLayoutConfig) -> Unit = {},
    onResetPlayerLayoutConfig: () -> Unit = {},
    onPreferredAudioLanguagesChange: (String) -> Unit = {},
    onApplyAudioLanguageToSelectedContentOnlyChange: (Boolean) -> Unit = {},
    onSelectedAudioFoldersChange: (Set<String>) -> Unit = {},
    onSelectedAudioVideosChange: (Set<String>) -> Unit = {},
    onEnableAudioPitchCorrectionChange: (Boolean) -> Unit = {},
    onVolumeNormalizationChange: (Boolean) -> Unit = {},
    onBackgroundPlaybackChange: (Boolean) -> Unit = {},
    onAudioChannelModeChange: (AudioChannelMode) -> Unit = {},
    onVolumeBoostCapChange: (Int) -> Unit = {},
    onRememberSelectedAudioTrackChange: (Boolean) -> Unit = {},
    onPlayerSettingsChange: (PlayerSettings) -> Unit = {},
    onAppThemeChange: (AppThemeVariant) -> Unit = {},
    onCustomThemeGradientChange: (String, List<Long>?) -> Unit = { _, _ -> },
    onAmoledBlackModeChange: (Boolean) -> Unit = {},
    onLiquidGlassModeChange: (Boolean) -> Unit = {},
    onLiquidGlassParamsChange: (LiquidGlassParams) -> Unit = {},
    onLiquidGlassControlsChange: (Boolean) -> Unit = {},
    onUseSystemFontChange: (Boolean) -> Unit = {},
    onHapticFeedbackChange: (Boolean) -> Unit = {},
    onShowFullNameChange: (Boolean) -> Unit = {},
    onShowNewVideoLabelChange: (Boolean) -> Unit = {},
    onNewVideoDaysThresholdChange: (Int) -> Unit = {},
    onShowFolderUnplayedBadgeChange: (Boolean) -> Unit = {},
    onAutoScrollToLastPlayedChange: (Boolean) -> Unit = {},
    onTreePathCompressionChange: (Boolean) -> Unit = {},
    onDualPaneViewChange: (Boolean) -> Unit = {},
    onWatchedThresholdPercentChange: (Int) -> Unit = {},
    onShowVideoThumbnailsChange: (Boolean) -> Unit = {},
    onThumbnailStrategyChange: (ThumbnailStrategy) -> Unit = {},
    onThumbnailQualityChange: (ThumbnailQuality) -> Unit = {},
    onTapThumbnailToSelectChange: (Boolean) -> Unit = {},
    onShowNetworkThumbnailsChange: (Boolean) -> Unit = {},
    onShowHomeTabChange: (Boolean) -> Unit = {},
    onShowMusicTabChange: (Boolean) -> Unit = {},
    onShowRecentsTabChange: (Boolean) -> Unit = {},
    onShowPlaylistsTabChange: (Boolean) -> Unit = {},
    onShowNetworkTabChange: (Boolean) -> Unit = {},
    onShowDownloadsTabChange: (Boolean) -> Unit = {},
    onControlsAnimationStyleChange: (ControlsAnimationStyle) -> Unit = {},
    onVideoOpeningAnimationChange: (VideoOpeningAnimation) -> Unit = {},
    onScreenNavigationStyleChange: (ScreenNavigationStyle) -> Unit = {},
    onTabNavigationStyleChange: (TabNavigationStyle) -> Unit = {},
    onAnimationSpeedChange: (Float) -> Unit = {},
    viewModel: com.example.ui.state.AppViewModel? = null
) {
    val configuration = LocalConfiguration.current
    val currentDensity = LocalDensity.current
    val screenHeightPx = with(currentDensity) { (configuration.screenHeightDp + 100).dp.toPx() }

    val coroutineScope = rememberCoroutineScope()
    val sheetDragOffsetY = remember { Animatable(screenHeightPx) }
    val scrimAlpha = remember { Animatable(0f) }
    var isDismissing by remember { mutableStateOf(false) }

    // The sheet + initial page compose offscreen for 2 frames before the slide-in starts,
    // so the entire dashboard glides up as one smooth GPU layer with zero mid-flight relayouts.
    var preloadNeighbourPages by remember { mutableStateOf(false) }
    var pagesReady by remember { mutableStateOf(true) }
    val seenPages = remember { mutableSetOf<Int>() }
    // The heavy dialog blur (Android 12+) is switched on only AFTER the slide-in, so it can't make the opening animation stutter.
    var windowBlurReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Let the first composition + layout finish BEFORE the animation clock starts, otherwise the
        // slide-in jumps / drops frames on the very first frames.
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        launch {
            scrimAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
            )
        }
        sheetDragOffsetY.animateTo(
            targetValue = 0f,
            animationSpec = tween(
                durationMillis = 260,
                easing = androidx.compose.animation.core.CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
            )
        )
        windowBlurReady = true
        preloadNeighbourPages = true
    }

    val dismissWithAnimation: () -> Unit = {
        if (!isDismissing) {
            isDismissing = true
            coroutineScope.launch {
                try {
                    launch {
                        scrimAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        )
                    }
                    sheetDragOffsetY.animateTo(
                        targetValue = screenHeightPx,
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                    )
                } catch (_: Throwable) {
                } finally {
                    onDismiss()
                }
            }
        }
    }

    BackHandler {
        dismissWithAnimation()
    }

    val context = LocalContext.current
    val isDark = uiState.themeMode == ThemeMode.DARK || (uiState.themeMode == ThemeMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())
    val lang = uiState.language
    val alphaFactor = (uiState.glassBlurTransparency / 100f).coerceIn(0.10f, 1.0f)

    // Consume all residual vertical scrolling & fling from content so it NEVER bubbles up to dismiss the sheet
    val consumeContentScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = Offset.Zero
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = available
            override suspend fun onPreFling(available: Velocity): Velocity = Velocity.Zero
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
        }
    }

    // The dashboard follows the Application Scale / Zoom exactly like the app behind it.
    // LocalDensity here is ALREADY the app's scaled density (VideoPlayerTheme + the screen apply the appScale
    // factor) and this Dialog inherits it. The factor used to be multiplied in AGAIN on top, so the dashboard
    // did not match the app's size. Now it uses the inherited density as-is: same size, live with the slider.
    // The dashboard looked too big next to the app at the same percentage: it now renders the way the 46% look did at 75%
    // (the slider still zooms it live - same offset at every value).
    val scaledDensity = remember(currentDensity.density, currentDensity.fontScale, uiState.appScale) {
        fun factorFor(scale: Float) = (0.85f + 0.15f * ((scale.coerceIn(1f, 100f) - 1f) / 99f)).coerceIn(0.85f, 1.00f)
        val ratio = factorFor(uiState.appScale - 29f) / factorFor(uiState.appScale)
        Density(
            density = currentDensity.density * ratio,
            fontScale = currentDensity.fontScale * ratio
        )
    }

    // Dashboard navigation: null = the sectioned list, otherwise the opened settings page
    // Bottom-sheet settings: a tab row at the top, the selected tab's page below it
    var openCategory by remember { mutableStateOf(SettingsCategoryTab.APPEARANCE) }
    // Appearance tab has three sections (Appearance / Liquid Glass / Background); Audio tab has two (Video Player / Audio Player)
    var appearanceSub by remember { mutableIntStateOf(0) }
    var audioSub by remember { mutableIntStateOf(0) }
    var searchOpen by remember { mutableStateOf(false) }
    val sectionHapticView = LocalView.current
    // slide direction of the tab-content animation (set by tab taps and by the swipe, which wraps around)
    var tabSlideForward by remember { mutableStateOf(true) }
    val openSettingsPage: (SettingsCategoryTab) -> Unit = { tab ->
        if (tab != openCategory) {
            com.example.util.AppHaptics.performClick(sectionHapticView)
            tabSlideForward = tab.ordinal > openCategory.ordinal
        }
        openCategory = tab
    }
    // A search result: opens the right category tab AND sub-tab (Liquid Glass / Background / Audio Player)
    val searchFocus = remember { SettingsSearchFocus() }
    val openSearchResult: (SettingsCategoryTab, Int?, String?) -> Unit = { tab, subTab, settingTitle ->
        searchOpen = false
        // the page scrolls to this setting and blinks it once (see settingsAnchor)
        if (settingTitle != null) searchFocus.request(settingTitle, tab) else searchFocus.clear()
        if (tab == SettingsCategoryTab.LIQUID_GLASS) {
            appearanceSub = 1
            openCategory = SettingsCategoryTab.APPEARANCE
        } else {
            if (tab == SettingsCategoryTab.APPEARANCE) appearanceSub = subTab ?: 0
            if (tab == SettingsCategoryTab.AUDIO && subTab != null) audioSub = subTab
            openCategory = tab
        }
    }

    // Tab pages: a real HorizontalPager (the page follows the finger, snaps, fling) instead of a gesture + AnimatedContent.
    // The page count is "virtual" so the swipe stays endless (last tab -> first tab and back) like before.
    val swipeTabs = remember { SettingsCategoryTab.entries.filter { it != SettingsCategoryTab.LIQUID_GLASS } }
    val swipeTabCount = swipeTabs.size
    val pagerState = rememberPagerState(
        initialPage = swipeTabCount * 500 + swipeTabs.indexOf(SettingsCategoryTab.APPEARANCE).coerceAtLeast(0),
        pageCount = { swipeTabCount * 1000 }
    )
    val pagerAnimToken = remember { intArrayOf(0) }
    var pagerAnimating by remember { mutableStateOf(false) }
    // tab tap / search result -> scroll the pager to that tab (shortest way round)
    LaunchedEffect(openCategory) {
        val index = swipeTabs.indexOf(openCategory)
        val current = pagerState.currentPage
        if (index >= 0 && current % swipeTabCount != index) {
            var delta = index - current % swipeTabCount
            if (delta > swipeTabCount / 2) delta -= swipeTabCount else if (delta < -swipeTabCount / 2) delta += swipeTabCount
            val token = ++pagerAnimToken[0]
            pagerAnimating = true
            try {
                pagerState.animateScrollToPage(
                    page = current + delta,
                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                )
            } finally {
                if (token == pagerAnimToken[0]) pagerAnimating = false
            }
        }
    }
    // swipe -> the tab row follows the page as soon as it is more than half way over
    LaunchedEffect(pagerState) {
        // also re-checked when a tab-tap animation ends / is interrupted by a finger, so the tab row never stays out of sync
        snapshotFlow { pagerState.currentPage to pagerAnimating }.collect { (page, animating) ->
            if (!animating) {
                val tab = swipeTabs[page % swipeTabCount]
                if (tab != openCategory) {
                    com.example.util.AppHaptics.performClick(sectionHapticView)
                    openCategory = tab
                }
            }
        }
    }

    var showAudioFolderSelectorSheet by remember { mutableStateOf(false) }
    var showSubtitleFolderSelectorSheet by remember { mutableStateOf(false) }
    var isPreferredLanguagesExpanded by remember { mutableStateOf(false) }

    // Subtitle font directory picker & individual font files picker.
    var fontListVersion by remember { mutableIntStateOf(0) }
    val savedFontDirUri = uiState.playerSettings.subtitleFontDirectoryUri
    var fontAutoReimportDone by remember { mutableStateOf(false) }
    LaunchedEffect(savedFontDirUri) {
        if (savedFontDirUri.isNotBlank() && !fontAutoReimportDone) {
            fontAutoReimportDone = true
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val count = SubtitleFontManager.importFontsFromTree(context, Uri.parse(savedFontDirUri))
                    if (count > 0) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            fontListVersion++
                            onPlayerSettingsChange(uiState.playerSettings.copy(subtitleFontsReloadNonce = System.currentTimeMillis()))
                        }
                    }
                } catch (_: Throwable) {}
            }
        }
    }
    val fontDirectoryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {}
            val count = SubtitleFontManager.importFontsFromTree(context, uri)
            fontListVersion++
            onPlayerSettingsChange(
                uiState.playerSettings.copy(
                    subtitleFontDirectoryUri = uri.toString(),
                    subtitleFontsReloadNonce = System.currentTimeMillis()
                )
            )
            Toast.makeText(
                context,
                if (count > 0) "Loaded $count subtitle font(s)" else "No supported font files found",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val fontFilesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            var importedCount = 0
            uris.forEach { uri ->
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Throwable) {}
                val result = SubtitleFontManager.importFontFromUri(context, uri)
                if (result != null) importedCount++
            }
            fontListVersion++
            onPlayerSettingsChange(
                uiState.playerSettings.copy(
                    subtitleFontsReloadNonce = System.currentTimeMillis()
                )
            )
            Toast.makeText(
                context,
                if (importedCount > 0) "Imported $importedCount font file(s)" else "Could not load font files",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val sheetBg = glassPanelColor(isDark, uiState.glassBlurTransparency)

    val cardBg = if (isDark) {
        if (alphaFactor >= 0.99f) Neutral.D1E293B
        else Neutral.D1E293B.copy(alpha = (0.08f + 0.50f * alphaFactor).coerceIn(0.08f, 0.90f))
    } else {
        if (alphaFactor >= 0.99f) Neutral.FFFFFF
        else Neutral.FFFFFF.copy(alpha = (0.08f + 0.50f * alphaFactor).coerceIn(0.08f, 0.90f))
    }
    val segmentedBg = if (isDark) Color(0x33FFFFFF) else Color(0x1A000000)
    val borderColor = if (isDark) AccentSkyBlue.copy(alpha = 0.20f) else AccentSkyBlueStrong.copy(alpha = 0.18f)
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    val host = SettingsSheetHostState(
        uiState = uiState,
        onDismiss = onDismiss,
        onThemeChange = onThemeChange,
        onScaleChange = onScaleChange,
        onGlassBlurTransparencyChange = onGlassBlurTransparencyChange,
        onSideBySideChange = onSideBySideChange,
        onLanguageChange = onLanguageChange,
        onFrameStepChange = onFrameStepChange,
        onCopyTimestampChange = onCopyTimestampChange,
        onHwAccelModeChange = onHwAccelModeChange,
        onGestureSensitivityModeChange = onGestureSensitivityModeChange,
        onShowPlayerNotificationsChange = onShowPlayerNotificationsChange,
        onSeekbarStyleChange = onSeekbarStyleChange,
        onPlayerLayoutConfigChange = onPlayerLayoutConfigChange,
        onResetPlayerLayoutConfig = onResetPlayerLayoutConfig,
        onPreferredAudioLanguagesChange = onPreferredAudioLanguagesChange,
        onApplyAudioLanguageToSelectedContentOnlyChange = onApplyAudioLanguageToSelectedContentOnlyChange,
        onSelectedAudioFoldersChange = onSelectedAudioFoldersChange,
        onSelectedAudioVideosChange = onSelectedAudioVideosChange,
        onEnableAudioPitchCorrectionChange = onEnableAudioPitchCorrectionChange,
        onVolumeNormalizationChange = onVolumeNormalizationChange,
        onBackgroundPlaybackChange = onBackgroundPlaybackChange,
        onAudioChannelModeChange = onAudioChannelModeChange,
        onVolumeBoostCapChange = onVolumeBoostCapChange,
        onRememberSelectedAudioTrackChange = onRememberSelectedAudioTrackChange,
        onPlayerSettingsChange = onPlayerSettingsChange,
        onAppThemeChange = onAppThemeChange,
        onCustomThemeGradientChange = onCustomThemeGradientChange,
        onAmoledBlackModeChange = onAmoledBlackModeChange,
        onLiquidGlassModeChange = onLiquidGlassModeChange,
        onLiquidGlassParamsChange = onLiquidGlassParamsChange,
        onLiquidGlassControlsChange = onLiquidGlassControlsChange,
        onUseSystemFontChange = onUseSystemFontChange,
        onHapticFeedbackChange = onHapticFeedbackChange,
        onShowFullNameChange = onShowFullNameChange,
        onShowNewVideoLabelChange = onShowNewVideoLabelChange,
        onNewVideoDaysThresholdChange = onNewVideoDaysThresholdChange,
        onShowFolderUnplayedBadgeChange = onShowFolderUnplayedBadgeChange,
        onAutoScrollToLastPlayedChange = onAutoScrollToLastPlayedChange,
        onTreePathCompressionChange = onTreePathCompressionChange,
        onDualPaneViewChange = onDualPaneViewChange,
        onWatchedThresholdPercentChange = onWatchedThresholdPercentChange,
        onShowVideoThumbnailsChange = onShowVideoThumbnailsChange,
        onThumbnailStrategyChange = onThumbnailStrategyChange,
        onThumbnailQualityChange = onThumbnailQualityChange,
        onTapThumbnailToSelectChange = onTapThumbnailToSelectChange,
        onShowNetworkThumbnailsChange = onShowNetworkThumbnailsChange,
        onShowHomeTabChange = onShowHomeTabChange,
        onShowMusicTabChange = onShowMusicTabChange,
        onShowRecentsTabChange = onShowRecentsTabChange,
        onShowPlaylistsTabChange = onShowPlaylistsTabChange,
        onShowNetworkTabChange = onShowNetworkTabChange,
        onShowDownloadsTabChange = onShowDownloadsTabChange,
        onControlsAnimationStyleChange = onControlsAnimationStyleChange,
        onVideoOpeningAnimationChange = onVideoOpeningAnimationChange,
        onScreenNavigationStyleChange = onScreenNavigationStyleChange,
        onTabNavigationStyleChange = onTabNavigationStyleChange,
        onAnimationSpeedChange = onAnimationSpeedChange,
        viewModel = viewModel,
        context = context,
        coroutineScope = coroutineScope,
        isDark = isDark,
        lang = lang,
        alphaFactor = alphaFactor,
        cardBg = cardBg,
        segmentedBg = segmentedBg,
        borderColor = borderColor,
        primaryText = primaryText,
        secondaryText = secondaryText
    )
    val handleDragModifier = Modifier
        .pointerInput(Unit) {
            // Tap-to-dismiss and drag-to-dismiss are combined inside a SINGLE
            // pointerInput block (instead of two separate stacked pointerInput
            // modifiers) so both gesture detectors observe the exact same
            // pointer event stream. Two independent pointerInput nodes on the
            // same handle used to race for the first touch (the drag detector
            // could "steal" the initial down before the tap detector resolved
            // it), which is what made the handle sometimes need a second tap
            // to register.
            kotlinx.coroutines.coroutineScope {
                launch {
                    detectTapGestures {
                        dismissWithAnimation()
                    }
                }
                launch {
                    detectVerticalDragGestures(
                        onDragStart = { /* Drag started on handle/divider */ },
                        onVerticalDrag = { change, dragAmount ->
                            if (dragAmount > 0f || sheetDragOffsetY.value > 0f) {
                                change.consume()
                                coroutineScope.launch {
                                    sheetDragOffsetY.snapTo(
                                        (sheetDragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                    )
                                }
                            }
                        },
                        onDragEnd = {
                            if (sheetDragOffsetY.value > 50f) {
                                dismissWithAnimation()
                            } else {
                                coroutineScope.launch {
                                    sheetDragOffsetY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            coroutineScope.launch {
                                sheetDragOffsetY.animateTo(0f)
                            }
                        }
                    )
                }
            }
        }

    // Read synchronously from the host Activity window in unscaled density so the sheet opens
    // right below the camera cutout with zero jump, zero double-padding, and zero shadow gap.
    val hostView = LocalView.current
    val initialStatusTopDp = remember(hostView, currentDensity) {
        val px = resolveDialogStatusTopPx(hostView)
        with(currentDensity) { px.toDp() }
    }

    Dialog(
        onDismissRequest = {
            dismissWithAnimation()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            // Outside touches never close the sheet: only Done, the top handle or Back do
            dismissOnClickOutside = false
        )
    ) {
        val view = LocalView.current
        // Keyed: window flags / attributes are IPC calls - applied once, again only when the light/dark look changes
        DisposableEffect(view, isDark) {
            configureEdgeToEdgeDialogWindow(
                view = view,
                isLightStatusBars = !isDark,
                isLightNavBars = !isDark
            )
            onDispose { }
        }
        var sheetTopDp by remember { mutableStateOf(initialStatusTopDp) }
        androidx.compose.runtime.LaunchedEffect(view) {
            view.post {
                val adjusted = resolveDialogStatusTopPx(view)
                val nextDp = with(currentDensity) { adjusted.toDp() }
                if (kotlin.math.abs((nextDp - sheetTopDp).value) > 1f) {
                    sheetTopDp = nextDp
                }
            }
        }
        // Liquid Glass: the app behind the dashboard is blurred (Android 12+), no-op when the style is OFF
        if (windowBlurReady) LiquidDialogBlur()

        // Back: close the search first, then the sheet
        BackHandler(enabled = searchOpen) { searchOpen = false }

        val dashboardShapeEpoch = remember { com.example.ui.components.ExpressiveShapeClock.next() }
        CompositionLocalProvider(
            LocalDensity provides scaledDensity,
            LocalGlassBlurTransparency provides uiState.glassBlurTransparency,
            LocalOriginalCardBg provides cardBg,
            LocalOriginalCardBorder provides borderColor,
            com.example.ui.components.LocalExpressiveShapeEpoch provides dashboardShapeEpoch
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        // read in the DRAW phase: the scrim fade no longer recomposes the whole dashboard every frame
                        drawRect(Color.Black.copy(alpha = (0.35f * alphaFactor * scrimAlpha.value).coerceIn(0.0f, 0.40f)))
                    }
                    .pointerInput(Unit) {
                        // swallow touches on the backdrop: it must NOT dismiss the sheet
                        detectTapGestures { }
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        // draw-phase translation (no re-layout of the whole dashboard on every animation frame)
                        .graphicsLayer { translationY = sheetDragOffsetY.value }
                        .padding(top = (sheetTopDp + 4.dp).coerceAtLeast(0.dp))
                        // same fill as before (glassPanelColor); Liquid Glass adds the sheen + specular border
                        .glassPanelSurface(
                            RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                            isDark,
                            uiState.glassBlurTransparency
                        )
                        .pointerInput(Unit) {
                            detectTapGestures { /* consume taps inside the sheet */ }
                        }
                ) {
                // HANDLE: tap it or drag it down = close (the ONLY drag-to-close area)
                SettingsSheetHandle(modifier = handleDragModifier, isDark = isDark)
                SettingsSheetHeader(
                    title = AppStrings.getSettingsDashboard(lang),
                    doneLabel = AppStrings.getDone(lang),
                    textColor = primaryText,
                    isDark = isDark,
                    borderColor = borderColor,
                    onSearch = { searchOpen = !searchOpen },
                    onDone = dismissWithAnimation
                )
                // everything below the header (tabs + page) - the search opens OVER all of it
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                // while the search is open the tabs + page fade out, so the sheet's OWN glass background shows behind the search
                val underSearchAlpha by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (searchOpen) 0f else 1f,
                    animationSpec = androidx.compose.animation.core.tween(150),
                    label = "settingsUnderSearchAlpha"
                )
                Column(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = underSearchAlpha }) {
                SettingsTabRow(
                    selected = openCategory,
                    lang = lang,
                    isDark = isDark,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    borderColor = borderColor,
                    onSelect = openSettingsPage
                )
                // CONTENT ZONE: Isolated from sheet dismissal, scrolls independently
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .nestedScroll(consumeContentScrollConnection)
                        .pointerInput(Unit) {
                            detectTapGestures { /* consumes tap events on empty areas so they never dismiss */ }
                        }
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondViewportPageCount = 0,
                        key = { it }
                    ) { page ->
                        if (!pagesReady) {
                            // slide-in still running: keep the page empty so the animation has the whole frame budget
                            Box(modifier = Modifier.fillMaxSize())
                            return@HorizontalPager
                        }
                        val currentCategory = swipeTabs[page % swipeTabCount]
                        val pageSubKey = when (currentCategory) {
                            SettingsCategoryTab.APPEARANCE -> appearanceSub
                            SettingsCategoryTab.AUDIO -> audioSub
                            else -> 0
                        }
                        val pageShapeEpoch = remember(page, pageSubKey) { com.example.ui.components.ExpressiveShapeClock.next() }
                        val wasSeen = remember(page) { seenPages.contains(page % swipeTabCount) }
                        val pageChunkReveal = remember(page) {
                            SettingsChunkReveal(instant = true, totalMs = 0)
                        }
                        LaunchedEffect(page) {
                            seenPages.add(page % swipeTabCount)
                        }
                        CompositionLocalProvider(
                            com.example.ui.components.LocalExpressiveShapeEpoch provides pageShapeEpoch,
                            LocalSettingsChunkReveal provides pageChunkReveal,
                            LocalSettingsSearchFocus provides searchFocus
                        ) {
                        // Single GPU-layer fade when swiping onto an unseen tab; the opening tab is already at alpha=1 so it slides up cleanly with the sheet.
                        val pageIntro = remember(page) {
                            Animatable(if (wasSeen || seenPages.isEmpty()) 1f else 0f)
                        }
                        LaunchedEffect(pageIntro) {
                            if (pageIntro.value < 1f) pageIntro.animateTo(1f, tween(durationMillis = 140, easing = FastOutSlowInEasing))
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = pageIntro.value }
                        ) {
                        val pageScrollState = rememberScrollState()
                        var pageViewportHeight by remember { mutableFloatStateOf(0f) }
                        // search result -> scroll to the setting (the blink starts when it is in view)
                        LaunchedEffect(searchFocus.token, currentCategory) {
                            if (searchFocus.target == null || searchFocus.targetTab != currentCategory) return@LaunchedEffect
                            val found = kotlinx.coroutines.withTimeoutOrNull(1800L) {
                                snapshotFlow { searchFocus.matchedTopPx }.first { !it.isNaN() }
                            }
                            if (found == null) { searchFocus.clear(); return@LaunchedEffect }
                            snapshotFlow { pagerAnimating }.first { !it }
                            delay(140)
                            repeat(2) {
                                val delta = searchFocus.matchedTopPx - searchFocus.viewportTopPx - searchFocus.viewportHeightPx * 0.22f
                                if (kotlin.math.abs(delta) > 4f) {
                                    pageScrollState.animateScrollBy(delta, tween(520, easing = FastOutSlowInEasing))
                                }
                                delay(80)
                            }
                            searchFocus.scrolled = true
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                // size only (a position callback would fire on every frame of a swipe)
                                .onSizeChanged { pageViewportHeight = it.height.toFloat() }
                                .then(
                                    if (searchFocus.target != null) Modifier.onGloballyPositioned {
                                        searchFocus.viewportTopPx = it.positionInRoot().y
                                        searchFocus.viewportHeightPx = it.size.height.toFloat()
                                    } else Modifier
                                )
                                .verticalScroll(pageScrollState)
                        ) {
                    SettingsCategoryPageBody(
                        host = host,
                        currentCategory = currentCategory,
                        appearanceSub = appearanceSub,
                        onAppearanceSubChange = { appearanceSub = it },
                        audioSub = audioSub,
                        onAudioSubChange = { audioSub = it },
                        isPreferredLanguagesExpanded = isPreferredLanguagesExpanded,
                        onTogglePreferredLanguages = { isPreferredLanguagesExpanded = !isPreferredLanguagesExpanded },
                        fontListVersion = fontListVersion,
                        onBumpFontListVersion = { fontListVersion++ },
                        onChooseFontDirectory = { fontDirectoryPicker.launch(null) },
                        onPickFontFiles = {
                            fontFilesPicker.launch(arrayOf("font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf", "*/*"))
                        },
                        onOpenAudioFolderSelector = { showAudioFolderSelectorSheet = true },
                        onOpenSubtitleFolderSelector = { showSubtitleFolderSelectorSheet = true },
                        pageScrollState = pageScrollState,
                        pageViewportHeight = pageViewportHeight
                    )
                // Seamless bottom navigation bar spacing:
                // Ensures sheet background bleeds completely under the gesture/3-button bar without visual cut-off
                val navDensity = androidx.compose.ui.platform.LocalDensity.current
                val navView = LocalView.current
                val reportedBottomPx = WindowInsets.navigationBars.getBottom(navDensity)
                val fallbackBottomPx = remember(navView) { com.example.ui.components.resolveDialogBottomInsetPx(navView) }
                val effectiveNavDp = with(navDensity) { maxOf(reportedBottomPx, fallbackBottomPx).toDp() }
                Spacer(modifier = Modifier.height(effectiveNavDp))
                // Extra bottom scroll buffer so the last settings item can fully scroll
                // into view above the nav bar on smaller-height screens instead of
                // getting clipped at the bottom edge of the sheet.
                Spacer(modifier = Modifier.height(48.dp))
            }
                        }  // end settings page column
                        }  // end pageShapeEpoch provider
            }
                }  // end CONTENT ZONE Box
                }  // end tab row + content column (alpha = underSearchAlpha)
                SettingsSearchOverlay(
                    visible = searchOpen,
                    lang = lang,
                    isDark = isDark,
                    background = Color.Transparent,
                    cardBg = cardBg,
                    borderColor = borderColor,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onClose = { searchOpen = false },
                    onOpenResult = openSearchResult
                )
        }
    }
}

    // Modal popup for folder and video selection
    if (showAudioFolderSelectorSheet) {
        AudioFolderVideoSelectorSheet(
            initialSelectedFolders = uiState.selectedAudioFolders,
            initialSelectedVideos = uiState.selectedAudioVideos,
            onSaveSelection = { folders, videos ->
                onSelectedAudioFoldersChange(folders)
                onSelectedAudioVideosChange(videos)
            },
            onDismiss = { showAudioFolderSelectorSheet = false },
            isDark = isDark,
            appScale = uiState.appScale,
            glassBlurTransparency = uiState.glassBlurTransparency,
            lang = lang
        )
    }

    if (showSubtitleFolderSelectorSheet) {
        AudioFolderVideoSelectorSheet(
            initialSelectedFolders = uiState.playerSettings.selectedSubtitleFolders,
            initialSelectedVideos = uiState.playerSettings.selectedSubtitleVideos,
            onSaveSelection = { folders, videos ->
                onPlayerSettingsChange(
                    uiState.playerSettings.copy(
                        selectedSubtitleFolders = folders,
                        selectedSubtitleVideos = videos
                    )
                )
            },
            onDismiss = { showSubtitleFolderSelectorSheet = false },
            isDark = isDark,
            appScale = uiState.appScale,
            glassBlurTransparency = uiState.glassBlurTransparency,
            lang = lang,
            sheetTitle = "Subtitle Filter Folders & Videos"
        )
    }
}
}
}
