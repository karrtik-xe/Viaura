package com.example.ui.screens

import androidx.compose.foundation.layout.BoxScope
import com.example.R
import androidx.compose.material3.ripple
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.ui.components.AutoScrollingText
import com.example.ui.components.cardBounceClick
import com.example.ui.state.ControlsAnimationStyle
import com.example.ui.components.PlayerChapterSkipButton
import com.example.ui.state.PlayerControlId
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Pause
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Main animated playback controls overlay (top bar, center play/skip clusters, bottom controls, seekbar, and chapter skip button).
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

@Composable
internal fun BoxScope.PlayerOverlayControlsHud(
    props: VideoPlayerOverlayProps,
    state: VideoPlayerOverlayState
) {
        // -------------------------------------------------------------
        // MAIN PLAYER CONTROLS (EXACT REPLICA OF REFERENCE SCREENSHOT)
        // -------------------------------------------------------------
        // controls animations are short and light whatever the speed setting: long, scaled animations of ~40 glass controls while a
        // video plays were the main source of stutter
        val motionDuration = { base: Int ->
            (base / props.animationSpeed.coerceIn(0.25f, 2f)).toInt().coerceIn(0, 240)
        }
        val controlsEnter = when (props.controlsAnimationStyle) {
            ControlsAnimationStyle.NONE -> fadeIn(tween(0))
            ControlsAnimationStyle.MINIMAL_FADE -> fadeIn(tween(motionDuration(180)))
            ControlsAnimationStyle.CINEMATIC_SCALE -> androidx.compose.animation.scaleIn(initialScale = 0.97f, animationSpec = tween(motionDuration(200), easing = FastOutSlowInEasing)) + fadeIn(tween(motionDuration(150)))
            ControlsAnimationStyle.FLUID_EXPAND -> androidx.compose.animation.scaleIn(initialScale = 0.96f, animationSpec = tween(motionDuration(210), easing = FastOutSlowInEasing)) + fadeIn(tween(motionDuration(150)))
            ControlsAnimationStyle.GENTLE_BOUNCE -> androidx.compose.animation.scaleIn(initialScale = 0.97f, animationSpec = tween(motionDuration(200), easing = FastOutSlowInEasing)) + fadeIn(tween(motionDuration(150)))
            ControlsAnimationStyle.DEFAULT -> fadeIn(tween(motionDuration(180))) + slideInVertically(initialOffsetY = { 24 }, animationSpec = tween(motionDuration(180)))
        }
        val controlsExit = when (props.controlsAnimationStyle) {
            ControlsAnimationStyle.NONE -> fadeOut(tween(0))
            ControlsAnimationStyle.MINIMAL_FADE -> fadeOut(tween(motionDuration(160)))
            ControlsAnimationStyle.CINEMATIC_SCALE -> androidx.compose.animation.scaleOut(targetScale = 0.98f, animationSpec = tween(motionDuration(180), easing = FastOutSlowInEasing)) + fadeOut(tween(motionDuration(140)))
            ControlsAnimationStyle.FLUID_EXPAND -> androidx.compose.animation.scaleOut(targetScale = 0.97f, animationSpec = tween(motionDuration(190), easing = FastOutSlowInEasing)) + fadeOut(tween(motionDuration(130)))
            ControlsAnimationStyle.GENTLE_BOUNCE -> androidx.compose.animation.scaleOut(targetScale = 0.98f, animationSpec = tween(motionDuration(180), easing = FastOutSlowInEasing)) + fadeOut(tween(motionDuration(140)))
            ControlsAnimationStyle.DEFAULT -> fadeOut(tween(motionDuration(220))) + slideOutVertically(targetOffsetY = { 24 }, animationSpec = tween(motionDuration(180)))
        }
        AnimatedVisibility(
            visible = state.effectiveControlsVisible,
            enter = controlsEnter,
            exit = controlsExit
        ) {
            val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
            val layoutDir = LocalLayoutDirection.current
            val startCutout = cutoutPadding.calculateStartPadding(layoutDir)
            val endCutout = cutoutPadding.calculateEndPadding(layoutDir)
            val safeHorizPad = if (state.inChannelCard) 10.dp else maxOf(16.dp, maxOf(startCutout, endCutout))

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = safeHorizPad, end = safeHorizPad, top = if (state.inChannelCard) 8.dp else 12.dp, bottom = if (state.inChannelCard) 6.dp else 12.dp)
            ) {
                // =========================================================
                // 1. TOP CONTROL BAR (Portrait: Unified Single Row, Landscape: Two-Section Balanced Row)
                // =========================================================
                if (state.inChannelCard) {
                    // Channel card: the controls are ALWAYS visible (nothing to open). The video is the phone turned sideways:
                    // the layout editor's TOP controls run top -> bottom along the video's LEFT edge, the BOTTOM controls run
                    // top -> bottom along the video's RIGHT edge (three-dot first, landscape button last). A column that is
                    // longer than the small video scrolls and fades out at its ends.
                    val chLeftControls = remember(props.playerLayoutConfig) {
                        if (props.playerLayoutConfig.isPortraitTopEnabled)
                            props.playerLayoutConfig.portraitTopControls.filter { it != PlayerControlId.MORE_OPTIONS }.distinct()
                        else emptyList()
                    }
                    val chRightControls = remember(props.playerLayoutConfig, chLeftControls) {
                        if (props.playerLayoutConfig.isPortraitBottomEnabled)
                            props.playerLayoutConfig.portraitBottomControls
                                .filter { it != PlayerControlId.MORE_OPTIONS && it !in chLeftControls }.distinct()
                        else emptyList()
                    }
                    val chBtn = 30.dp
                    val chGap = 5.dp
                    val chDensity = LocalDensity.current
                    val chLeftScroll = rememberScrollState()
                    val chRightScroll = rememberScrollState()
                    // The 44 dp control set is scaled down to the small button size.
                    val chControlDensity = androidx.compose.ui.unit.Density(
                        chDensity.density * (chBtn.value / 44f),
                        chDensity.fontScale * (chBtn.value / 44f)
                    )
                    fun Modifier.channelScrollFade(
                        fadeTop: Boolean,
                        fadeBottom: Boolean,
                        anchorTopPx: Float = 0f,
                        anchorBottomPx: Float = 0f,
                        fadeLenPx: Float
                    ): Modifier = if (!fadeTop && !fadeBottom) this else this
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val h = size.height
                            if (h > 4f) {
                                val tEnd = if (fadeTop) (anchorTopPx + fadeLenPx).coerceIn(1f, h * 0.45f) else 0f
                                val tStart = if (fadeTop) (anchorTopPx * 0.65f).coerceIn(0f, tEnd) else 0f
                                val bStart = if (fadeBottom) (h - anchorBottomPx - fadeLenPx).coerceIn(tEnd, h - 1f) else h
                                val bEnd = if (fadeBottom) (h - anchorBottomPx * 0.65f).coerceIn(bStart, h) else h
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0f to if (fadeTop) Color.Transparent else Color.Black,
                                            (tStart / h).coerceIn(0f, 1f) to if (fadeTop) Color.Transparent else Color.Black,
                                            (tEnd / h).coerceIn(0f, 1f) to Color.Black,
                                            (bStart / h).coerceIn(0f, 1f) to Color.Black,
                                            (bEnd / h).coerceIn(0f, 1f) to if (fadeBottom) Color.Transparent else Color.Black,
                                            1f to if (fadeBottom) Color.Transparent else Color.Black
                                        )
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                        }
                    // keep the columns clear of the time row at the bottom of the video
                    val chColumnsBottom = 34.dp
                    val chBtnPx = with(chDensity) { chBtn.toPx() }
                    val chFadeLenPx = with(chDensity) { 12.dp.toPx() }

                    if (chLeftControls.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(bottom = chColumnsBottom)
                                .fillMaxHeight()
                                .wrapContentWidth()
                                .graphicsLayer {
                                    alpha = state.controlsAlpha.value
                                    translationX = -state.controlsSlideY.value
                                }
                                .channelScrollFade(
                                    fadeTop = chLeftScroll.value > 0,
                                    fadeBottom = chLeftScroll.value < chLeftScroll.maxValue,
                                    fadeLenPx = chFadeLenPx
                                )
                        ) {
                            CompositionLocalProvider(LocalDensity provides chControlDensity) {
                                Column(
                                    modifier = Modifier.verticalScroll(chLeftScroll),
                                    verticalArrangement = Arrangement.spacedBy(chGap),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    chLeftControls.forEach { controlId -> PlayerOverlayDynamicControlItem(controlId, props, state) }
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(bottom = chColumnsBottom)
                            .fillMaxHeight()
                            .wrapContentWidth()
                            .graphicsLayer {
                                alpha = state.controlsAlpha.value
                                translationX = state.controlsSlideY.value
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .wrapContentWidth()
                                .align(Alignment.TopEnd)
                                .zIndex(1f)
                                .channelScrollFade(
                                    fadeTop = chRightScroll.value > 0,
                                    fadeBottom = chRightScroll.value < chRightScroll.maxValue,
                                    anchorTopPx = chBtnPx,
                                    anchorBottomPx = chBtnPx,
                                    fadeLenPx = chFadeLenPx
                                )
                        ) {
                            CompositionLocalProvider(LocalDensity provides chControlDensity) {
                                Column(
                                    modifier = Modifier
                                        .verticalScroll(chRightScroll)
                                        .padding(top = chBtn + chGap, bottom = chBtn + chGap),
                                    verticalArrangement = Arrangement.spacedBy(chGap),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    chRightControls.forEach { controlId -> PlayerOverlayDynamicControlItem(controlId, props, state) }
                                }
                            }
                        }
                        FloatingCircleButton(
                            drawableRes = R.drawable.viaura_menu_dots,
                            contentDescription = "More Options",
                            size = chBtn,
                            iconSize = 16.dp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .zIndex(3f),
                            onClick = {
                                state.notifyInteraction()
                                state.openRootPanel(PlayerPanelType.MORE_MENU)
                            }
                        )
                        // landscape / full screen button: last in the right column, right above the time row
                        FloatingCircleButton(
                            drawableRes = R.drawable.viaura_full_screen_square,
                            contentDescription = "Landscape",
                            size = chBtn,
                            iconSize = 16.dp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .zIndex(3f),
                            onClick = {
                                state.notifyInteraction()
                                props.onToggleOrientation()
                            }
                        )
                    }
                } else if (!props.isLandscape) {
                    // =========================================================
                    // 1A. PORTRAIT TOP CONTROL BAR
                    // One unified horizontal track: the episode title and all configurable
                    // controls live in the same scrollable row. The back and three-dot buttons
                    // stay fixed above it, so dragging the episode title left naturally reveals
                    // the controls and lets the title disappear underneath the back button.
                    // =========================================================
                    val scrollState = state.portraitTopScrollState
                    val activeTopControls = if (props.playerLayoutConfig.isPortraitTopEnabled) {
                        props.playerLayoutConfig.portraitTopControls.filter { it != PlayerControlId.MORE_OPTIONS }
                    } else emptyList()

                    // Always begin at the left edge so the episode name is visible. The user can
                    // then drag the whole top row left/right to reach every control.
                    LaunchedEffect(activeTopControls, state.episodeDisplayText, state.portraitEpisodePillWidth) {
                        scrollState.scrollTo(0)
                    }

                    var isPortraitEpisodePressed by remember { mutableStateOf(false) }
                    val portraitEpisodeBounceScale by animateFloatAsState(
                        targetValue = if (isPortraitEpisodePressed) 0.94f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "PortraitEpisodeBounce"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                alpha = state.controlsAlpha.value
                                translationY = -state.controlsSlideY.value
                            }
                            .height(44.dp)
                            .clipToBounds(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        // The whole portrait top bar scrolls as one unit. Keeping the viewport
                        // between the fixed buttons makes the title/control row independently
                        // scrollable without moving Back or More Options.
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clipToBounds()
                                .zIndex(1f)
                                // In portrait the episode pill is part of the scrolling track,
                                // so the fade boundary must be the fixed Back button—not the
                                // episode pill itself. Using the pill width here would mask the
                                // title before it is ever visible.
                                .topBarControlsFadingEdges(
                                    episodePillWidth = 52.dp,
                                    fadeWidth = 36.dp,
                                    endFadeWidth = 52.dp
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(44.dp)
                                    // Native horizontalScroll owns the drag (with fling), so the row
                                    // slides from ANY point on it - episode pill, clock or a button.
                                    // The observer below only watches (Initial pass, never consumes),
                                    // so it can neither block scrolling nor the pill's click.
                                    .horizontalScroll(scrollState)
                                    .pointerInput(Unit) {
                                        awaitEachGesture {
                                            awaitFirstDown(
                                                requireUnconsumed = false,
                                                pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial
                                            )
                                            isPortraitEpisodePressed = true
                                            state.notifyInteraction()
                                            do {
                                                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                                if (ev.changes.any { it.pressed }) state.notifyInteraction()
                                            } while (ev.changes.any { it.pressed })
                                            isPortraitEpisodePressed = false
                                        }
                                    }
                                    .padding(start = 52.dp, end = 52.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(state.portraitEpisodePillWidth)
                                        .height(44.dp)
                                        .playerGlassSurface(getEffectiveGlassBg(), getEffectiveGlassBorder(), RoundedCornerShape(22.dp))
                                        .graphicsLayer {
                                            scaleX = portraitEpisodeBounceScale
                                            scaleY = portraitEpisodeBounceScale
                                        }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = ripple(bounded = true),
                                            onClick = {
                                                state.notifyInteraction()
                                                state.openRootPanel(PlayerPanelType.PLAYLIST)
                                            }
                                        )
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    AutoScrollingText(
                                        text = state.episodeDisplayText,
                                        modifier = Modifier.fillMaxWidth(),
                                        style = state.episodeTextStyle,
                                        color = GlassIconTint,
                                        maxLines = 1,
                                        startDelayMillis = 1000,
                                        pauseMillis = 1000,
                                        speedMillis = 3200
                                    )
                                }

                                AnimatedVisibility(
                                    visible = !props.bufferingMinimalUi,
                                    enter = fadeIn(tween(240, easing = FastOutSlowInEasing)),
                                    exit = fadeOut(tween(150, easing = FastOutSlowInEasing))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        TimeNetworkClockBadge(format = props.playerSettings.timeNetworkClockFormat)
                                        activeTopControls.forEach { controlId -> PlayerOverlayDynamicControlItem(controlId, props, state) }
                                    }
                                }
                            }
                        }

                        // Fixed Back button. The scrollable row is underneath this button, so
                        // the title visually disappears behind it when dragged to the left.
                        FloatingCircleButton(
                            drawableRes = R.drawable.viaura_leave,
                            contentDescription = "Back",
                            size = 44.dp,
                            iconSize = 22.dp,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(44.dp)
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .zIndex(3f),
                            onClick = props.onBack
                        )

                        // Fixed More Options button at the far right.
                        FloatingCircleButton(
                            drawableRes = R.drawable.viaura_menu_dots,
                            contentDescription = "More Options",
                            size = 44.dp,
                            iconSize = 22.dp,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(44.dp)
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .zIndex(3f),
                            onClick = {
                                state.notifyInteraction()
                                state.openRootPanel(PlayerPanelType.MORE_MENU)
                            }
                        )
                    }
                } else {
                    // =========================================================
                    // 1B. LANDSCAPE TOP CONTROL BAR
                    // Left: Back + dynamically sized episode name
                    // Right: active top controls anchored beside the three-dot button
                    // =========================================================
                    val scrollState = state.landscapeTopScrollState
                    val activeTopControls = if (props.playerLayoutConfig.isLandscapeTopRightEnabled) {
                        props.playerLayoutConfig.topRightControls.filter { it != PlayerControlId.MORE_OPTIONS }
                    } else emptyList()
                    LaunchedEffect(activeTopControls, state.landscapeEpisodePillWidth, props.bufferingMinimalUi) {
                        delay(16L)
                        scrollState.scrollTo(scrollState.maxValue)
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                alpha = state.controlsAlpha.value
                                translationY = -state.controlsSlideY.value
                            }
                            .height(44.dp)
                            .clipToBounds(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        // Right-side controls use a scroll viewport starting under the episode pill (at 52.dp).
                        // Controls slide beneath the dynamic episode pill on the left and beneath the 3-dot button on the right.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .padding(start = 52.dp, end = 0.dp)
                                .clipToBounds()
                                .zIndex(1f)
                                .topBarControlsFadingEdges(
                                    episodePillWidth = state.landscapeEpisodePillWidth,
                                    fadeWidth = 36.dp,
                                    endFadeWidth = 52.dp
                                )
                        ) {
                            BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
                                Row(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .widthIn(min = maxWidth)
                                        .horizontalScroll(scrollState)
                                        .padding(start = state.landscapeEpisodePillWidth + 8.dp, end = 52.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                                ) {
                                    AnimatedVisibility(
                                        visible = !props.bufferingMinimalUi,
                                        enter = fadeIn(tween(240, easing = FastOutSlowInEasing)),
                                        exit = fadeOut(tween(150, easing = FastOutSlowInEasing))
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            TimeNetworkClockBadge(format = props.playerSettings.timeNetworkClockFormat)
                                            activeTopControls.forEach { controlId -> PlayerOverlayDynamicControlItem(controlId, props, state) }
                                        }
                                    }
                                }
                            }
                        }

                        // Fixed left section: Back + dynamic episode-name pill.
                        Row(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .height(44.dp)
                                .zIndex(3f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FloatingCircleButton(
                                drawableRes = R.drawable.viaura_leave,
                                contentDescription = "Back",
                                size = 44.dp,
                                iconSize = 22.dp,
                                modifier = Modifier
                                    .size(44.dp)
                                    .aspectRatio(1f, matchHeightConstraintsFirst = true),
                                onClick = props.onBack
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier
                                    .width(state.landscapeEpisodePillWidth)
                                    .height(44.dp)
                                    .playerGlassSurface(getEffectiveGlassBg(), getEffectiveGlassBorder(), RoundedCornerShape(22.dp))
                                    .cardBounceClick(scaleDown = 0.94f) {
                                        state.notifyInteraction()
                                        state.openRootPanel(PlayerPanelType.PLAYLIST)
                                    }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                AutoScrollingText(
                                    text = state.episodeDisplayText,
                                    modifier = Modifier.fillMaxWidth(),
                                    style = state.episodeTextStyle,
                                    color = GlassIconTint,
                                    maxLines = 1,
                                    startDelayMillis = 1000,
                                    pauseMillis = 1000,
                                    speedMillis = 3200
                                )
                            }
                        }

                        // Fixed Three-Dot More Options button. It stays at the far right
                        // regardless of how many configurable top controls are enabled.
                        FloatingCircleButton(
                            drawableRes = R.drawable.viaura_menu_dots,
                            contentDescription = "More Options",
                            size = 44.dp,
                            iconSize = 22.dp,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(44.dp)
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .zIndex(3f),
                            onClick = {
                                state.notifyInteraction()
                                state.openRootPanel(PlayerPanelType.MORE_MENU)
                            }
                        )
                    }
                }

                // =========================================================
                // 2. PLAYBACK BUTTONS POSITION RESOLUTION
                // =========================================================
                val currentPlaybackButtonsPosition = if (state.inChannelCard) "CENTER" else if (props.isLandscape) {
                    props.playerSettings.landscapePlaybackButtonsPosition
                } else {
                    props.playerSettings.portraitPlaybackButtonsPosition
                }

                AnimatedVisibility(
                    visible = !props.bufferingMinimalUi && currentPlaybackButtonsPosition == "CENTER",
                    enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                        androidx.compose.animation.scaleIn(initialScale = 0.92f, animationSpec = tween(240, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Row(
                        modifier = Modifier
                            .graphicsLayer {
                                val a = state.controlsAlpha.value
                                alpha = a
                                scaleX = 0.85f + (0.15f * a)
                                scaleY = 0.85f + (0.15f * a)
                            },
                        horizontalArrangement = Arrangement.spacedBy(if (state.inChannelCard) 12.dp else 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (props.mediaPreviousControlEnabled) {
                            FloatingCircleButton(
                                drawableRes = R.drawable.viaura_arrow_left_solid,
                                contentDescription = "Previous",
                                size = if (state.inChannelCard) 36.dp else 52.dp,
                                iconSize = if (state.inChannelCard) 20.dp else 28.dp,
                                enabled = props.hasPrevious,
                                modifier = Modifier.graphicsLayer { alpha = if (props.hasPrevious) 1f else 0.35f },
                                onClick = { if (props.hasPrevious) { state.notifyInteraction(); props.onPreviousVideo() } }
                            )
                        } else {
                            Spacer(Modifier.size(if (state.inChannelCard) 36.dp else 52.dp))
                        }

                        if (props.mediaPlayPauseControlEnabled) {
                            val playPauseAlpha by animateFloatAsState(
                                targetValue = if (props.hidePlayPauseButton) 0f else 1f,
                                animationSpec = tween(180, easing = FastOutSlowInEasing),
                                label = "CenterPlayPauseAlpha"
                            )
                            FloatingCircleButton(
                                drawableRes = if (props.isPlaying) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid,
                                contentDescription = if (props.isPlaying) "Pause" else "Play",
                                size = if (state.inChannelCard) 44.dp else 64.dp,
                                iconSize = if (state.inChannelCard) 24.dp else 36.dp,
                                enabled = !props.hidePlayPauseButton,
                                modifier = Modifier.graphicsLayer { alpha = playPauseAlpha },
                                onClick = { state.handlePlayPauseToggle() }
                            )
                        } else {
                            Spacer(Modifier.size(if (state.inChannelCard) 44.dp else 64.dp))
                        }

                        if (props.mediaNextControlEnabled) {
                            FloatingCircleButton(
                                drawableRes = R.drawable.viaura_arrow_right_solid,
                                contentDescription = "Next",
                                size = if (state.inChannelCard) 36.dp else 52.dp,
                                iconSize = if (state.inChannelCard) 20.dp else 28.dp,
                                enabled = props.hasNext,
                                modifier = Modifier.graphicsLayer { alpha = if (props.hasNext) 1f else 0.35f },
                                onClick = { if (props.hasNext) { state.notifyInteraction(); props.onNextVideo() } }
                            )
                        } else {
                            Spacer(Modifier.size(if (state.inChannelCard) 36.dp else 52.dp))
                        }
                    }
                }

                // =========================================================
                // 3. BOTTOM SECTION: ACTION CIRCLES + SLEEK PROGRESS BAR
                // =========================================================
                AnimatedVisibility(
                    visible = !props.bufferingMinimalUi,
                    enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                        slideInVertically(initialOffsetY = { it / 6 }, animationSpec = tween(240, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = state.controlsAlpha.value
                            translationY = state.controlsSlideY.value
                        },
                    verticalArrangement = Arrangement.spacedBy(if (state.inChannelCard) 4.dp else 14.dp)
                ) {
                    // Action Circles Row (Left Group + Right Group)
                    // NO BACKGROUND BAR BEHIND THE GROUPS!
                    if (state.inChannelCard) {
                        // Channel card: the landscape button lives in the right control column; only the seekbar / time row stays down here.
                    } else if (!props.isLandscape) {
                        // Portrait Mode: Horizontally scrollable row containing all action tools
                        if (props.playerLayoutConfig.isPortraitBottomEnabled && props.playerLayoutConfig.portraitBottomControls.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(state.portraitBottomScrollState),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                props.playerLayoutConfig.portraitBottomControls.forEach { controlId ->
                                    PlayerOverlayDynamicControlItem(controlId, props, state)
                                }
                            }
                        }
                    } else {
                        // Landscape Mode: Left and Right floating circle groups
                        val showBL = props.playerLayoutConfig.isLandscapeBottomLeftEnabled && props.playerLayoutConfig.bottomLeftControls.isNotEmpty()
                        val showBR = props.playerLayoutConfig.isLandscapeBottomRightEnabled && props.playerLayoutConfig.bottomRightControls.isNotEmpty()

                        if (showBL || showBR) {
                            Box(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                // Bottom Left Floating Circles (scrollable if many icons)
                                if (showBL) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .fillMaxWidth(if (showBR) 0.58f else 1f)
                                            .horizontalScroll(state.landscapeBottomScrollState),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        props.playerLayoutConfig.bottomLeftControls.forEach { controlId ->
                                            PlayerOverlayDynamicControlItem(controlId, props, state)
                                        }
                                    }
                                }

                                // Bottom Right Floating Circles
                                if (showBR) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        props.playerLayoutConfig.bottomRightControls.forEach { controlId ->
                                            PlayerOverlayDynamicControlItem(controlId, props, state)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Playback Buttons: Between seekbar and controls when selected
                    if (currentPlaybackButtonsPosition == "BOTTOM") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (props.mediaPreviousControlEnabled) {
                                FloatingCircleButton(
                                    drawableRes = R.drawable.viaura_arrow_left_solid,
                                    contentDescription = "Previous",
                                    size = 46.dp,
                                    iconSize = 24.dp,
                                    enabled = props.hasPrevious,
                                    modifier = Modifier.graphicsLayer { alpha = if (props.hasPrevious) 1f else 0.35f },
                                    onClick = { if (props.hasPrevious) { state.notifyInteraction(); props.onPreviousVideo() } }
                                )
                            } else {
                                Spacer(Modifier.size(46.dp))
                            }

                            Spacer(Modifier.width(18.dp))

                            if (props.mediaPlayPauseControlEnabled) {
                                val bottomPlayPauseAlpha by animateFloatAsState(
                                    targetValue = if (props.hidePlayPauseButton) 0f else 1f,
                                    animationSpec = tween(180, easing = FastOutSlowInEasing),
                                    label = "BottomPlayPauseAlpha"
                                )
                                FloatingCircleButton(
                                    drawableRes = if (props.isPlaying) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid,
                                    contentDescription = if (props.isPlaying) "Pause" else "Play",
                                    size = 56.dp,
                                    iconSize = 32.dp,
                                    enabled = !props.hidePlayPauseButton,
                                    modifier = Modifier.graphicsLayer { alpha = bottomPlayPauseAlpha },
                                    onClick = { state.handlePlayPauseToggle() }
                                )
                            } else {
                                Spacer(Modifier.size(56.dp))
                            }

                            Spacer(Modifier.width(18.dp))

                            if (props.mediaNextControlEnabled) {
                                FloatingCircleButton(
                                    drawableRes = R.drawable.viaura_arrow_right_solid,
                                    contentDescription = "Next",
                                    size = 46.dp,
                                    iconSize = 24.dp,
                                    enabled = props.hasNext,
                                    modifier = Modifier.graphicsLayer { alpha = if (props.hasNext) 1f else 0.35f },
                                    onClick = { if (props.hasNext) { state.notifyInteraction(); props.onNextVideo() } }
                                )
                            } else {
                                Spacer(Modifier.size(46.dp))
                            }
                        }
                    }

                    // Bottom Scrubber Bar: 00:05 [=========|===] 23:59 (Recomposition isolated)
                    Box(
                        modifier = Modifier.onGloballyPositioned { coords ->
                            state.scrubberBottomPx = coords.positionInRoot().y + coords.size.height
                        }
                    ) {
                        PlayerScrubberBar(
                            currentPositionMs = props.currentPositionMs,
                            durationMs = props.durationMs,
                            seekbarStyle = props.seekbarStyle,
                            loopPointA = props.loopPointA,
                            loopPointB = props.loopPointB,
                            chapters = props.chapters,
                            skipMarkers = props.skipMarkers,
                            bufferedPositionMs = props.bufferedPositionMs,
                            isLiveStream = props.isLiveStream,
                            liveSeekStartMs = props.liveSeekStartMs,
                            liveSeekEndMs = props.liveSeekEndMs,
                            showBufferedRange = props.showBufferedRange,
                            thumbFastPreview = props.thumbFastPreview,
                            previewVideoUri = props.previewVideoUri,
                            previewVideoPath = props.previewVideoPath,
                            onSeekTo = props.onSeekTo,
                            notifyInteraction = state::notifyInteraction
                        )
                    }
                }
                }
            }
        }

        // Chapter-based Skip Button (Visible when playback position enters a detected skippable chapter)
        val playbackPos = if (props.isLandscape) {
            props.playerSettings.landscapePlaybackButtonsPosition
        } else {
            props.playerSettings.portraitPlaybackButtonsPosition
        }
        val skipButtonBottomPadding by animateDpAsState(
            targetValue = if (state.areControlsVisible) {
                if (playbackPos == "BOTTOM") {
                    if (props.isLandscape) 210.dp else 218.dp
                } else {
                    if (props.isLandscape) 148.dp else 156.dp
                }
            } else {
                if (props.isLandscape) 36.dp else 44.dp
            },
            animationSpec = tween(240, easing = FastOutSlowInEasing),
            label = "skipButtonBottomPadding"
        )

        val skipBaseDensity = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides if (state.inChannelCard) androidx.compose.ui.unit.Density(skipBaseDensity.density * 0.66f, skipBaseDensity.fontScale * 0.66f) else skipBaseDensity
        ) {
            PlayerChapterSkipButton(
                activeMarker = state.activeSkipMarker,
                currentPositionMs = props.currentPositionMs,
                onSkip = { targetMs ->
                    props.onSkipToPosition(targetMs)
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(if (state.inChannelCard) Modifier else Modifier.navigationBarsPadding())
                    .padding(
                        end = if (state.inChannelCard) 44.dp else if (props.isLandscape) 24.dp else 16.dp,
                        bottom = if (state.inChannelCard) (if (state.areControlsVisible) 44.dp else 22.dp) else skipButtonBottomPadding
                    )
            )
        }

}
