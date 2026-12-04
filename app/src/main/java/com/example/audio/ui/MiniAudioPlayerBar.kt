package com.example.ui.components

import com.example.ui.theme.Neutral

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import com.example.ui.screens.AudioPlayerScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioPlaybackManager
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlin.math.roundToInt

/**
 * Progress (0..1) of the "swipe the mini player up" gesture: the full-screen player follows the finger from the bottom.
 * Read by [AudioFullScreenDragPreview] in every screen that hosts the full-screen audio player.
 */
object MiniPlayerExpandDrag {
    val progress = mutableFloatStateOf(0f)
    val openedByDrag = mutableStateOf(false)
}

/**
 * Shows the full-screen audio player sliding up from the bottom while the mini player is being swiped up (it tracks the
 * finger 1:1, with rounded top corners, smooth fade-in, and progressive blur transition like the portrait video player).
 */
@Composable
fun AudioFullScreenDragPreview(content: @Composable () -> Unit) {
    val p = MiniPlayerExpandDrag.progress.floatValue.coerceIn(0f, 1f)
    if (p > 0.001f) {
        val topCornerDp = (32f * (1f - ((p - 0.85f) / 0.15f).coerceIn(0f, 1f))).dp
        val topShape = RoundedCornerShape(topStart = topCornerDp, topEnd = topCornerDp)
        val emergeAlpha = (p / 0.30f).coerceIn(0f, 1f)
        val emergeScale = 0.94f + 0.06f * p
        val emergeBlurDp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ((1f - (p / 0.42f).coerceIn(0f, 1f)) * 16f).dp
        } else 0.dp

        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle dim scrim behind the rising audio player sheet
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.34f * (p * 1.4f).coerceIn(0f, 1f)))
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (1f - p) * size.height
                        scaleX = emergeScale
                        scaleY = emergeScale
                        alpha = emergeAlpha
                    }
                    .clip(topShape)
                    .then(if (emergeBlurDp > 0.2.dp) Modifier.blur(emergeBlurDp) else Modifier)
            ) {
                content()
                if (topCornerDp > 1.dp) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .border(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.28f * (topCornerDp.value / 32f)),
                                        Color.Transparent
                                    )
                                ),
                                shape = topShape
                            )
                    )
                }
            }
        }
    }
}

/**
 * Shared full-screen audio player host used across Home, SharedPlaylist, and Channel screens.
 * Handles both tap-to-open (video-player-style rounded-corner bottom-up slide) and swipe-up drag handoff.
 */
@Composable
fun AudioPlayerExpandHost(
    isOpen: Boolean,
    isDark: Boolean,
    glassBlurTransparency: Float,
    onCollapse: () -> Unit,
    clearLiquidBackdrop: Boolean = false
) {
    val openedFromDrag = MiniPlayerExpandDrag.openedByDrag.value
    AnimatedVisibility(
        visible = isOpen,
        enter = if (openedFromDrag) {
            fadeIn(animationSpec = tween(durationMillis = 1))
        } else {
            slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(
                    durationMillis = 380,
                    easing = CubicBezierEasing(0.12f, 0.95f, 0.22f, 1.0f)
                )
            ) + scaleIn(
                initialScale = 0.94f,
                animationSpec = tween(
                    durationMillis = 360,
                    easing = FastOutSlowInEasing
                )
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = 260,
                    easing = FastOutSlowInEasing
                )
            )
        },
        exit = slideOutVertically(
            targetOffsetY = { it },
            animationSpec = tween(
                durationMillis = 360,
                easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f)
            )
        ) + scaleOut(
            targetScale = 0.95f,
            animationSpec = tween(
                durationMillis = 320,
                easing = FastOutSlowInEasing
            )
        ) + fadeOut(
            animationSpec = tween(
                durationMillis = 260,
                delayMillis = 50,
                easing = FastOutSlowInEasing
            )
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        val settled = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
        val cornerDp by animateDpAsState(
            targetValue = if (settled || openedFromDrag) 0.dp else 32.dp,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "AudioPlayerSheetCorner"
        )
        val sheetShape = RoundedCornerShape(topStart = cornerDp, topEnd = cornerDp)
        val handleCollapse = {
            MiniPlayerExpandDrag.openedByDrag.value = false
            onCollapse()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (cornerDp > 0.dp) Modifier.clip(sheetShape) else Modifier)
        ) {
            AudioPlayerHostContent(
                isDark = isDark,
                glassBlurTransparency = glassBlurTransparency,
                onCollapse = handleCollapse,
                clearLiquidBackdrop = clearLiquidBackdrop
            )
        }
    }

    AudioFullScreenDragPreview {
        AudioPlayerHostContent(
            isDark = isDark,
            glassBlurTransparency = glassBlurTransparency,
            onCollapse = {
                MiniPlayerExpandDrag.openedByDrag.value = false
                onCollapse()
            },
            clearLiquidBackdrop = clearLiquidBackdrop
        )
    }
}

@Composable
private fun AudioPlayerHostContent(
    isDark: Boolean,
    glassBlurTransparency: Float,
    onCollapse: () -> Unit,
    clearLiquidBackdrop: Boolean
) {
    val realConfig = com.example.ui.theme.LocalRealConfiguration.current ?: LocalConfiguration.current
    if (clearLiquidBackdrop) {
        CompositionLocalProvider(
            LocalConfiguration provides realConfig,
            LocalLiquidBackdrop provides null,
            LocalInsideLiquidBackdropSource provides true
        ) {
            AudioPlayerScreen(
                isDark = isDark,
                glassBlurTransparency = glassBlurTransparency,
                onCollapse = onCollapse
            )
        }
    } else {
        CompositionLocalProvider(LocalConfiguration provides realConfig) {
            AudioPlayerScreen(
                isDark = isDark,
                glassBlurTransparency = glassBlurTransparency,
                onCollapse = onCollapse
            )
        }
    }
}

/**
 * Minimized Floating Audio Player.
 * Renders cleanly above the bottom navigation bar / selection bar across all tabs.
 * Features:
 * - Real-time smooth playback progress fill background (0% -> 100%)
 * - Album artwork / track icon
 * - Track Title and Playing status
 * - Play/Pause button, Next Track button
 * - Seamless tap to expand into Full-Screen Audio Player
 * - Swipe UP on the bar: it follows the finger and opens the Full-Screen Audio Player
 * - Swipe LEFT on the bar: it slides away and playback stops (replaces the old X button)
 * - Touch & hold anywhere on the bar, then drag up / down to position it vertically
 */
@Composable
fun MinimizedAudioPlayer(
    isDark: Boolean,
    glassBlurTransparency: Float = 85f,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentTrack by AudioPlaybackManager.currentTrack.collectAsState()
    val isPlaying by AudioPlaybackManager.isPlaying.collectAsState()
    val isBuffering by AudioPlaybackManager.isBuffering.collectAsState()
    val positionMs by AudioPlaybackManager.currentPositionMs.collectAsState()
    val durationMs by AudioPlaybackManager.durationMs.collectAsState()
    val isMiniPlayerVisible by AudioPlaybackManager.isMiniPlayerVisible.collectAsState()
    val isFullScreenOpen by AudioPlaybackManager.isFullScreenOpen.collectAsState()
    val isABLoopActive by AudioPlaybackManager.isABLoopActive.collectAsState()

    val track = currentTrack
    val isVisible = isMiniPlayerVisible && !isFullScreenOpen && track != null

    // Touch & hold drag offset (allows user to drag up or down after holding for 1 sec)
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val animatedDragOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        // while the finger holds the bar it follows 1:1; only after release it settles with the soft tween
        animationSpec = if (isDragging) androidx.compose.animation.core.snap()
            else androidx.compose.animation.core.tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "mini_player_drag"
    )

    // Swipe gestures: UP = open full screen, LEFT = dismiss. The bar follows the finger (translation of the inner card; the
    // gesture itself is read on a stationary wrapper so the moving card never disturbs the finger deltas).
    val swipeScope = rememberCoroutineScope()
    val screenHeightPx = context.resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
    val swipeLeftX = remember { Animatable(0f) }
    val latestOnExpand by rememberUpdatedState(onExpand)
    LaunchedEffect(isVisible) {
        // after the bar left (opened full screen / stopped) put it back at rest, once its exit animation is over
        if (!isVisible) delay(450)
        swipeLeftX.snapTo(0f)
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = slideInVertically(
            initialOffsetY = { it / 3 },
            animationSpec = androidx.compose.animation.core.tween(
                durationMillis = 340,
                delayMillis = 80,
                easing = androidx.compose.animation.core.FastOutSlowInEasing
            )
        ) + androidx.compose.animation.scaleIn(
            initialScale = 0.94f,
            animationSpec = androidx.compose.animation.core.tween(
                durationMillis = 320,
                delayMillis = 60,
                easing = androidx.compose.animation.core.FastOutSlowInEasing
            )
        ) + fadeIn(
            animationSpec = androidx.compose.animation.core.tween(
                durationMillis = 280,
                delayMillis = 80,
                easing = androidx.compose.animation.core.LinearEasing
            )
        ),
        exit = if (MiniPlayerExpandDrag.openedByDrag.value) {
            fadeOut(animationSpec = tween(durationMillis = 1))
        } else {
            slideOutVertically(
                targetOffsetY = { -it / 2 },
                animationSpec = tween(
                    durationMillis = 220,
                    easing = FastOutSlowInEasing
                )
            ) + scaleOut(
                targetScale = 0.94f,
                animationSpec = tween(
                    durationMillis = 220,
                    easing = FastOutSlowInEasing
                )
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = 180,
                    easing = FastOutSlowInEasing
                )
            )
        },
        modifier = modifier
    ) {
        if (track == null) return@AnimatedVisibility

        val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
        val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
        val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

        val effectiveDuration = durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(1L)
        val progressRatio = (positionMs.toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)

        val alphaFactor = (glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f)
        val containerBg = if (isDark) {
            if (alphaFactor >= 0.99f) Neutral.D0F172A
            else Neutral.D0F172A.copy(alpha = (0.75f + 0.25f * alphaFactor).coerceIn(0.60f, 0.98f))
        } else {
            // ice tone when Light is chosen by hand (like Home), white when Theme = System
            val lightBase = if (ViauraSurfaceStyle.systemMode) Neutral.FFFFFF else Neutral.DAE3E9
            if (alphaFactor >= 0.99f) lightBase
            else lightBase.copy(alpha = (0.80f + 0.20f * alphaFactor).coerceIn(0.65f, 0.98f))
        }

        val progressFillColor = if (isDark) {
            AccentSkyBlue.copy(alpha = 0.22f)
        } else {
            Color(0xFFBAE6FD).copy(alpha = 0.50f)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    val barWidth = size.width.toFloat()
                    val expandDistancePx = 44.dp.toPx()
                    val fastFlingPx = 900f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var dx = 0f
                        var dy = 0f
                        var released = false
                        var longPressed = true
                        // Phase 1: wait for either a long press (finger still), a release (tap) or the first real movement
                        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val c = ev.changes.firstOrNull { it.id == down.id }
                                if (c == null || c.isConsumed) { released = true; longPressed = false; break }
                                tracker.addPosition(c.uptimeMillis, c.position)
                                if (!c.pressed) { released = true; longPressed = false; break }
                                val d = c.positionChange()
                                dx += d.x
                                dy += d.y
                                if (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop) { longPressed = false; break }
                            }
                        }
                        if (released) return@awaitEachGesture // plain tap: the click handler below opens the player

                        if (longPressed) {
                            // Touch & hold: reposition the bar up / down
                            isDragging = true
                            while (true) {
                                val ev = awaitPointerEvent()
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!c.pressed) break
                                c.consume()
                                dragOffsetY = (dragOffsetY + c.positionChange().y).coerceIn(-700f, 200f)
                            }
                            isDragging = false
                            return@awaitEachGesture
                        }

                        // Phase 2: a swipe. Up = expand, left = dismiss; down / right are ignored.
                        val swipeUp = kotlin.math.abs(dy) > kotlin.math.abs(dx) && dy < 0f
                        val swipeLeft = kotlin.math.abs(dx) > kotlin.math.abs(dy) && dx < 0f
                        if (!swipeUp && !swipeLeft) return@awaitEachGesture
                        var totalX = dx
                        var totalY = dy
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            tracker.addPosition(c.uptimeMillis, c.position)
                            val d = c.positionChange()
                            totalX += d.x
                            totalY += d.y
                            c.consume()
                            if (swipeUp) {
                                // the full-screen player's top edge follows the finger
                                MiniPlayerExpandDrag.progress.floatValue = (-totalY / screenHeightPx).coerceIn(0f, 1f)
                            } else {
                                val x = kotlin.math.min(0f, totalX)
                                swipeScope.launch { swipeLeftX.snapTo(x) }
                            }
                            if (!c.pressed) break
                        }
                        val velocity = tracker.calculateVelocity()
                        if (swipeUp) {
                            val open = totalY < -expandDistancePx || velocity.y < -fastFlingPx
                            swipeScope.launch {
                                val anim = Animatable(MiniPlayerExpandDrag.progress.floatValue)
                                if (open) {
                                    // Finish the pull with the same smooth deceleration curve as the portrait video player,
                                    // then hand off seamlessly to the live full-screen player without double-sliding.
                                    anim.animateTo(
                                        1f,
                                        tween(320, easing = CubicBezierEasing(0.12f, 0.95f, 0.22f, 1.0f))
                                    ) { MiniPlayerExpandDrag.progress.floatValue = value }
                                    MiniPlayerExpandDrag.progress.floatValue = 1f
                                    MiniPlayerExpandDrag.openedByDrag.value = true
                                    latestOnExpand()
                                    delay(180)
                                    MiniPlayerExpandDrag.progress.floatValue = 0f
                                    delay(120)
                                    MiniPlayerExpandDrag.openedByDrag.value = false
                                } else {
                                    anim.animateTo(
                                        0f,
                                        tween(240, easing = FastOutSlowInEasing)
                                    ) { MiniPlayerExpandDrag.progress.floatValue = value }
                                    MiniPlayerExpandDrag.progress.floatValue = 0f
                                    MiniPlayerExpandDrag.openedByDrag.value = false
                                }
                            }
                        } else {
                            val dismiss = totalX < -barWidth * 0.30f || velocity.x < -fastFlingPx
                            swipeScope.launch {
                                if (dismiss) {
                                    swipeLeftX.animateTo(
                                        -barWidth,
                                        androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                                    )
                                    AudioPlaybackManager.closeAndStop()
                                } else {
                                    swipeLeftX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                        }
                    }
                }
        ) {
        val expandProgress = MiniPlayerExpandDrag.progress.floatValue.coerceIn(0f, 1f)
        val expandFade = (expandProgress / 0.35f).coerceIn(0f, 1f)
        val miniBlurDp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) (expandFade * 12f).dp else 0.dp
        Box(
            modifier = Modifier
                .graphicsLayer {
                    translationX = swipeLeftX.value
                    // Moves upward smoothly and dissolves as the full-screen audio player rises from the bottom
                    translationY = -expandProgress * 160.dp.toPx()
                    val miniScale = 1f - 0.06f * expandFade
                    scaleX = miniScale
                    scaleY = miniScale
                    val leftDismissFade = (-swipeLeftX.value / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    alpha = (1f - expandFade) * (1f - 0.65f * leftDismissFade)
                }
                .then(if (miniBlurDp > 0.2.dp) Modifier.blur(miniBlurDp) else Modifier)
                .offset { IntOffset(0, animatedDragOffsetY.roundToInt()) }
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                // Liquid Glass: frosted pill with specular border; OFF = the original card exactly as before
                .liquidGlassOr(RoundedCornerShape(20.dp), isDark, glassBlurTransparency, elevation = if (isDragging) 22.dp else 14.dp) {
                    this
                        .shadow(
                            elevation = if (isDragging) 22.dp else 14.dp,
                            shape = RoundedCornerShape(20.dp),
                            ambientColor = if (isDark) AccentSkyBlue.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.12f),
                            spotColor = if (isDark) AccentSkyBlue.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.18f)
                        )
                        .clip(RoundedCornerShape(20.dp))
                        .background(containerBg)
                        .border(
                            width = if (isDragging) 1.5.dp else 1.dp,
                            color = if (isDragging) AccentSkyBlue else borderColor,
                            shape = RoundedCornerShape(20.dp)
                        )
                }
                .then(
                    if (LocalLiquidGlass.current && isDragging) Modifier.border(1.5.dp, AccentSkyBlue, RoundedCornerShape(20.dp)) else Modifier
                )
                .clickable(onClick = onExpand)
        ) {
            // PROGRESS EFFECT BACKGROUND FILL
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .align(Alignment.CenterStart)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction = progressRatio)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    progressFillColor,
                                    progressFillColor.copy(alpha = progressFillColor.alpha * 1.25f)
                                )
                            )
                        )
                )
            }

            // PLAYER CONTENT ROW
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Artwork / Icon Thumbnail
                AudioTrackThumbnail(
                    track = track,
                    modifier = Modifier.size(44.dp),
                    cornerRadius = 12.dp,
                    fallbackIcon = Icons.Filled.Headphones,
                    fallbackIconSize = 22.dp
                )

                Spacer(modifier = Modifier.width(12.dp))

                // Track Title + Playing Status
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = track.title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isABLoopActive) {
                            Text(
                                text = "A-B",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier
                                    .padding(end = 5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(AccentSkyBlue)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = "${if (isPlaying) "Playing" else "Paused"} • ${track.artist}",
                            fontSize = 11.sp,
                            color = if (isPlaying) AccentSkyBlue else secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // CONTROLS: Play/Pause + Next (swipe the bar left to close it)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Play / Pause Button
                    Box(
                        modifier = Modifier
                            .testTag("mini_player_play_pause_button")
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(AccentGradient)
                            .then(
                                if (LocalLiquidGlass.current) Modifier.border(1.dp, liquidGlassBorderBrush(true), CircleShape) else Modifier
                            )
                            .clickable(enabled = !isBuffering) { AudioPlaybackManager.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBuffering) {
                            ViauraExpressiveLoadingIndicator(
                                size = 22.dp,
                                isDark = true,
                                transparentBg = true
                            )
                        } else {
                            Icon(
                                painter = painterResource(
                                    id = if (isPlaying) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid
                                ),
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Next Track Button (Matches Video Player Next Icon)
                    Box(
                        modifier = Modifier
                            .testTag("mini_player_next_button")
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable { AudioPlaybackManager.skipNext(context) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.viaura_arrow_right_solid),
                            contentDescription = "Next Track",
                            tint = primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        }
    }
}
