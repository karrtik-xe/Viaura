package com.example.ui.screens

import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentContainerDark
import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.components.LiquidDialogBlur
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.liquidGlassEdge
import com.example.ui.components.liquidGlassSheenBrush
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.asPaddingValues
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import com.example.util.AppHaptics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.player.AudioPlaybackManager
import com.example.ui.components.AudioTrackThumbnail
import com.example.ui.components.StyledIcon
import com.example.ui.components.viauraSheetSpringBounce
import com.example.ui.theme.AccentSkyBlue
import kotlinx.coroutines.launch


/**
 * Up-Next queue reorder/remove modal bottom sheet for [AudioPlayerScreen].
 * Feature: Full-screen audio player UI (`AudioPlayerScreen`).
 * Entry point: `audio/ui/AudioPlayerFullScreen.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioPlayerScreenState.AudioPlayerQueueSheetSection() {
if (showQueueSheet) {
    ModalBottomSheet(
        onDismissRequest = {
            showQueueSheet = false
        },
        containerColor = floatingSheetBg,
        scrimColor = Color.Black.copy(alpha = 0.35f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        // no system-bar inset: the sheet itself reaches the screen's bottom edge, nothing is cut off there
        contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) }
    ) {
com.example.ui.components.EdgeToEdgeSheetWindowEffect()
        // Liquid Glass: blurred app behind the sheet (no-op when the style is OFF)
        LiquidDialogBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
                .liquidGlassEdge(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), isDark)
                .viauraSheetSpringBounce()
                .fillMaxHeight(0.75f)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Up Next • ${queue.size} ${if (queue.size == 1) "track" else "tracks"}",
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryText,
                    modifier = Modifier.weight(1f)
                )
                // Sleep Timer (works for offline + online audio) - sits at the right end of "Up Next"
                Box(
                    modifier = Modifier
                        .testTag("audio_player_sleep_timer_button")
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable {
                            // Close the "Up Next" track list first so only the sleep timer panel is visible
                            showQueueSheet = false
                            showSleepTimerSheet = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_sleep,
                        contentDescription = "Sleep timer",
                        tint = if (sleepTimerActive) AccentSkyBlue else primaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val queueListState = rememberLazyListState()
            var queueListCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var queueListHeightPx by remember { mutableFloatStateOf(0f) }
            var dragPointerYInList by remember { mutableFloatStateOf(-1f) }
            var dragGrabOffsetY by remember { mutableFloatStateOf(0f) }
            var dragPointerId by remember { mutableStateOf<PointerId?>(null) }

            var draggingIndex by remember { mutableStateOf<Int?>(null) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }
            var measuredItemHeightPx by remember { mutableFloatStateOf(0f) }
            val density = LocalDensity.current

            LaunchedEffect(draggingIndex) {
                if (draggingIndex == null) return@LaunchedEffect
                val edgeZone = with(density) { 86.dp.toPx() }
                val maxScrollPerTick = with(density) { 7.dp.toPx() }
                while (draggingIndex != null) {
                    val pointerY = dragPointerYInList
                    val listH = queueListHeightPx
                    if (pointerY >= 0f && listH > 0f) {
                        val scrollDelta = when {
                            pointerY < edgeZone -> -maxScrollPerTick * ((edgeZone - pointerY) / edgeZone).coerceIn(0f, 1f)
                            pointerY > (listH - edgeZone) -> maxScrollPerTick * ((pointerY - (listH - edgeZone)) / edgeZone).coerceIn(0f, 1f)
                            else -> 0f
                        }
                        if (scrollDelta != 0f) {
                            val consumed = queueListState.scrollBy(scrollDelta)
                            if (consumed != 0f) dragOffsetY += consumed
                        }
                    }
                    kotlinx.coroutines.delay(24L)
                }
            }

            val effectiveHeight = if (measuredItemHeightPx > 0f) measuredItemHeightPx else with(density) { 76.dp.toPx() }
            val fromIndex = draggingIndex ?: -1
            val hoverIndex = if (fromIndex != -1) {
                val pointerY = dragPointerYInList
                queueListState.layoutInfo.visibleItemsInfo
                    .filter { it.index in queue.indices }
                    .minByOrNull { item -> kotlin.math.abs(pointerY - (item.offset + item.size / 2f)) }
                    ?.index ?: fromIndex
            } else -1

            val currentDragPointerId by rememberUpdatedState(dragPointerId)
            val currentDraggingIndex by rememberUpdatedState(draggingIndex)
            val currentQueueSize by rememberUpdatedState(queue.size)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .onGloballyPositioned { coordinates ->
                        queueListCoordinates = coordinates
                        queueListHeightPx = coordinates.size.height.toFloat()
                    }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val activeId = currentDragPointerId
                                if (activeId != null) {
                                    val change = event.changes.firstOrNull { it.id == activeId }
                                    if (change != null && change.pressed) {
                                        dragPointerYInList = change.position.y
                                    } else {
                                        // Finger lifted, gesture cancelled or pointer lost: the drag always ends here and the
                                        // track is committed where it was dropped (target from the CURRENT list layout).
                                        if (change != null) dragPointerYInList = change.position.y
                                        val f = currentDraggingIndex ?: -1
                                        val pointerY = dragPointerYInList
                                        val t = queueListState.layoutInfo.visibleItemsInfo
                                            .filter { it.index in 0 until currentQueueSize }
                                            .minByOrNull { item -> kotlin.math.abs(pointerY - (item.offset + item.size / 2f)) }
                                            ?.index ?: f
                                        if (f != -1 && t != -1 && f != t) AudioPlaybackManager.reorderQueue(f, t)
                                        dragPointerId = null
                                        draggingIndex = null
                                        dragOffsetY = 0f
                                        dragPointerYInList = -1f
                                        dragGrabOffsetY = 0f
                                    }
                                }
                            }
                        }
                    }
            ) {
                LazyColumn(
                    state = queueListState,
                    modifier = Modifier.fillMaxSize(),
                    // the last song ends above the navigation bar, but while scrolling the rows leave through the screen's bottom edge
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        bottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 8.dp))
                ) {
                itemsIndexed(queue, key = { _, item -> item.id }) { idx, item ->
                    val isCurrent = (idx == currentIndex)
                    val isBeingDragged = (draggingIndex == idx)
                    val isHighlighted = isBeingDragged || isCurrent
                    var itemCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    var handleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    // The gestures below live as long as the row; after a reorder the row sits at a NEW index,
                    // so they must read the newest index / state instead of the one from the first composition.
                    val currentIdx by rememberUpdatedState(idx)
                    val currentIsCurrent by rememberUpdatedState(isCurrent)
                    val swipeScope = rememberCoroutineScope()
                    val swipeOffsetX = remember(item.id) { Animatable(0f) }
                    val swipeThresholdPx = with(density) { 85.dp.toPx() }

                    val targetTranslationY = when {
                        isBeingDragged -> 0f
                        draggingIndex != null && fromIndex != -1 && hoverIndex != -1 -> {
                            when {
                                fromIndex < hoverIndex && idx in (fromIndex + 1)..hoverIndex -> -effectiveHeight
                                fromIndex > hoverIndex && idx in hoverIndex until fromIndex -> effectiveHeight
                                else -> 0f
                            }
                        }
                        else -> 0f
                    }

                    val animatedTranslationY by animateFloatAsState(
                        targetValue = targetTranslationY,
                        // no drag running = the order is already final: jump to 0 (animating from the old shift made rows slide wrongly)
                        animationSpec = if (draggingIndex == null) androidx.compose.animation.core.snap() else spring(
                            dampingRatio = 0.90f,
                            stiffness = 800f
                        ),
                        label = "AudioQueueTranslationY_${item.id}"
                    )

                    val visualTranslationY = if (isBeingDragged) dragOffsetY else animatedTranslationY

                    val activeCardBg = if (isDark) AccentContainerDark.copy(alpha = 0.4f) else com.example.ui.components.sheetWhite(AccentContainerLight)
                    val activeBorderColor = AccentSkyBlueStrong
                    val normalCardBg = if (isDark) Color(0x10FFFFFF) else Color(0x0A000000)
                    val normalBorderColor = if (isDark) Color(0x1AFFFFFF) else Color(0x14000000)
                    val draggedBorderGradient = Brush.linearGradient(listOf(AccentSkyBlue, com.example.ui.theme.AccentMid))
                    val shape = com.example.ui.components.rememberSegmentShape(
                        com.example.ui.components.segmentPositionFor(idx, queue.size),
                        outer = 22.dp,
                        inner = 6.dp,
                        originalCorner = 16.dp
                    )

                    val dragBorderModifier = if (isBeingDragged) {
                        Modifier.border(2.dp, draggedBorderGradient, shape)
                    } else {
                        Modifier.border(
                            width = if (isCurrent) 1.5.dp else 1.dp,
                            color = if (isCurrent) activeBorderColor else normalBorderColor,
                            shape = shape
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { androidx.compose.ui.unit.IntOffset(swipeOffsetX.value.roundToInt(), 0) }
                            .zIndex(if (isBeingDragged) 99f else 1f)
                            .pointerInput(item.id) {
                                var totalSwipe = 0f
                                // Horizontal-only detector: vertical movement is never consumed here, so the
                                // LazyColumn scrolls smoothly even when the finger starts on a track row.
                                detectHorizontalDragGestures(
                                    onDragStart = { totalSwipe = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        if (draggingIndex == null) {
                                            totalSwipe += dragAmount
                                            if (totalSwipe < 0f) {
                                                change.consume()
                                                swipeScope.launch {
                                                    swipeOffsetX.snapTo((swipeOffsetX.value + dragAmount).coerceAtMost(0f))
                                                }
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        swipeScope.launch {
                                            if (!currentIsCurrent && swipeOffsetX.value <= -swipeThresholdPx) {
                                                swipeOffsetX.animateTo(-900f, tween(220, easing = FastOutSlowInEasing))
                                                AudioPlaybackManager.removeFromQueue(currentIdx)
                                            } else {
                                                swipeOffsetX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        swipeScope.launch { swipeOffsetX.animateTo(0f, tween(150)) }
                                    }
                                )
                            }
                            .alpha(if (isBeingDragged) 0f else 1f)
                            .graphicsLayer {
                                translationY = visualTranslationY
                                if (isBeingDragged) {
                                    scaleX = 1.028f
                                    scaleY = 1.028f
                                    shadowElevation = 18.dp.toPx()
                                    this.shape = shape
                                    clip = false
                                }
                            }
                            .onGloballyPositioned { coordinates ->
                                itemCoordinates = coordinates
                                if (draggingIndex == null && coordinates.size.height > 0) {
                                    measuredItemHeightPx = coordinates.size.height.toFloat() + with(density) { 8.dp.toPx() }
                                }
                            }
                            .clip(shape)
                            .background(if (isHighlighted) activeCardBg else normalCardBg)
                            .then(dragBorderModifier)
                            .clickable {
                                if (draggingIndex == null) {
                                    AudioPlaybackManager.playTrack(context, item, queue)
                                    showQueueSheet = false
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Compact Thumbnail (60x60dp) with Track Number & Duration overlays
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
                        ) {
                            AudioTrackThumbnail(
                                track = item,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 10.dp,
                                fallbackIcon = Icons.Filled.MusicNote,
                                fallbackIconSize = 22.dp
                            )

                            // Top-Left Track Number Overlay
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(3.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.75f))
                                    .height(11.dp)
                                    .padding(horizontal = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    color = Color.White,
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true)
                                )
                            }

                            // Bottom-Right Duration Overlay
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.75f))
                                    .height(11.dp)
                                    .padding(horizontal = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = formatAudioTime(item.durationMs),
                                    color = Color.White,
                                    fontSize = 7.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // 2. Middle Content: Song Title (with smooth marquee) & Artist Pill
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isHighlighted) (if (isDark) Color.White else Neutral.D0F172A) else primaryText,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .basicMarquee(
                                        iterations = Int.MAX_VALUE,
                                        repeatDelayMillis = 1200,
                                        initialDelayMillis = 1000
                                    )
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            // Artist Pill (replacing video resolution like "1080p")
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (isHighlighted) AccentSkyBlueStrong.copy(alpha = 0.13f)
                                            else if (isDark) Color(0x22FFFFFF)
                                            else Color(0x14000000)
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = item.artist.ifBlank { "Unknown Artist" },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isHighlighted) AccentSkyBlueStrong else secondaryText,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Clip,
                                        modifier = Modifier.basicMarquee(
                                            iterations = Int.MAX_VALUE,
                                            repeatDelayMillis = 1500,
                                            initialDelayMillis = 1200
                                        )
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // 3. Playing Badge (if active)
                        if (isCurrent) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isDark) AccentContainerDark.copy(alpha = 0.6f) else com.example.ui.components.sheetWhite(AccentContainerLight))
                                    .border(1.dp, AccentSkyBlueStrong, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 9.dp, vertical = 3.5.dp)
                            ) {
                                Text(
                                    text = "Playing",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentSkyBlueStrong
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }

                        // 4. Subtle Two-Line Drag Handle (=) matching Video Player style
                        Box(
                            modifier = Modifier
                                .size(width = 38.dp, height = 44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isBeingDragged) AccentSkyBlue.copy(alpha = 0.15f) else Color.Transparent)
                                .onGloballyPositioned { handleCoordinates = it }
                                .pointerInput(item.id) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val longPress = awaitLongPressOrCancellation(down.id)
                                        if (longPress != null) {
                                            AppHaptics.perform(haptic)
                                            draggingIndex = currentIdx
                                            dragOffsetY = 0f
                                            dragPointerId = down.id
                                            handleCoordinates?.let { handle ->
                                                queueListCoordinates?.let { lst -> dragPointerYInList = lst.localPositionOf(handle, longPress.position).y }
                                                itemCoordinates?.let { itm -> dragGrabOffsetY = itm.localPositionOf(handle, longPress.position).y }
                                            }
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break
                                                val delta = change.positionChange().y
                                                if (delta != 0f) {
                                                    change.consume()
                                                    if (draggingIndex == currentIdx) {
                                                        dragOffsetY += delta
                                                        handleCoordinates?.let { handle -> queueListCoordinates?.let { lst -> dragPointerYInList = lst.localPositionOf(handle, change.position).y } }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 19.dp, height = 2.5.dp)
                                        .clip(RoundedCornerShape(1.2.dp))
                                        .background(if (isBeingDragged) AccentSkyBlue else if (isDark) Neutral.S64748B else Neutral.S94A3B8)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(width = 19.dp, height = 2.5.dp)
                                        .clip(RoundedCornerShape(1.2.dp))
                                        .background(if (isBeingDragged) AccentSkyBlue else if (isDark) Neutral.S64748B else Neutral.S94A3B8)
                                )
                            }
                        }
                    }
                }
            }

        draggingIndex?.let { draggedIndex ->
                    queue.getOrNull(draggedIndex)?.let { dragged ->
                        val topPx = dragPointerYInList - dragGrabOffsetY
                        val ghostShape = RoundedCornerShape(16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { androidx.compose.ui.unit.IntOffset(0, topPx.roundToInt()) }
                                .zIndex(100f)
                                .shadow(18.dp, ghostShape)
                                .clip(ghostShape)
                                .background(if (isDark) AccentContainerDark.copy(alpha = 0.92f) else AccentContainerLight)
                                .border(2.dp, Brush.linearGradient(listOf(AccentSkyBlue, com.example.ui.theme.AccentMid)), ghostShape)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.size(60.dp).clip(RoundedCornerShape(10.dp))) {
                                AudioTrackThumbnail(track = dragged, modifier = Modifier.fillMaxSize(), cornerRadius = 10.dp, fallbackIcon = Icons.Filled.MusicNote, fallbackIconSize = 22.dp)
                                Box(modifier = Modifier.align(Alignment.TopStart).padding(3.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 2.5.dp, vertical = 0.5.dp)) { Text("${draggedIndex + 1}", color = Color.White, fontSize = 7.5.sp, fontWeight = FontWeight.Bold) }
                                Box(modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 2.5.dp, vertical = 0.5.dp)) { Text(formatAudioTime(dragged.durationMs), color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.SemiBold) }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dragged.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (isDark) Color.White else Neutral.D0F172A, maxLines = 1, overflow = TextOverflow.Clip)
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(AccentSkyBlueStrong.copy(alpha = 0.13f)).padding(horizontal = 7.dp, vertical = 2.dp)) { Text(dragged.artist.ifBlank { "Unknown Artist" }, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AccentSkyBlueStrong, maxLines = 1, overflow = TextOverflow.Clip) }
                            }
                            if (draggedIndex == currentIndex) {
                                Box(modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (isDark) AccentContainerDark else AccentContainerLight).border(1.dp, AccentSkyBlueStrong, RoundedCornerShape(12.dp)).padding(horizontal = 9.dp, vertical = 3.5.dp)) { Text("Playing", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlueStrong) }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Column(modifier = Modifier.size(width = 38.dp, height = 44.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(width = 19.dp, height = 2.5.dp).clip(RoundedCornerShape(1.2.dp)).background(AccentSkyBlue))
                                Box(Modifier.size(width = 19.dp, height = 2.5.dp).clip(RoundedCornerShape(1.2.dp)).background(AccentSkyBlue))
                            }
                        }
                    }

            }
        }
    }
}
}
}
