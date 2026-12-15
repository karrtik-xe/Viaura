package com.example.ui.components

/**
 * In-player playlist / episode selection modal sheet with search, grid/list toggle, and drag reorder.
 * Feature: Player Playlist. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.VideoItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 8. PLAYLIST / EPISODE SELECTION PANEL
 * Matches the requested screenshot layout:
 * - Header: "Now Playing • X items" with Grid view toggle icon
 * - Episode Cards with:
 *   - 16:9 Thumbnail preview with dark episode index badge ("1", "2", "3", ...)
 *   - Episode Name in bold
 *   - Metadata row with clean pills for Duration ("23:59") and Quality ("1920x1080")
 *   - Active "Playing" badge for currently playing episode
 *   - Two-line drag handle with touch-and-hold vertical drag to reorder episodes up/down
 */
@Composable
fun PlaylistSelectionPanel(
    playlistVideos: List<String> = emptyList(),
    playlistItems: List<VideoItem> = emptyList(),
    currentIndex: Int,
    totalEpisodes: Int = playlistVideos.size.coerceAtLeast(playlistItems.size),
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    thumbnailStrategy: com.example.ui.state.ThumbnailStrategy = com.example.ui.state.ThumbnailStrategy.SMART,
    thumbnailQuality: com.example.ui.state.ThumbnailQuality = com.example.ui.state.ThumbnailQuality.HIGH,
    thumbnailFallbackSecond: Int = 1,
    onSelectPlaylistItem: (Int) -> Unit,
    onReorderPlaylist: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onDismissRequest: () -> Unit
) {
    val effectiveCount = if (playlistItems.isNotEmpty()) playlistItems.size else playlistVideos.size
    var isGridView by remember { mutableStateOf(false) }

    PlayerGlassModalSheet(
        panelKey = "playlist",
        isLandscape = isLandscape,
        glassBlurTransparency = glassBlurTransparency,
        heightFraction = 0.58f,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "Now Playing • $effectiveCount ${if (effectiveCount == 1) "item" else "items"}",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NormalItemColor
            )
        },
        headerEndContent = {
            // 4-box Grid View / List View Toggle Button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isGridView) ActiveHighlightColor.copy(alpha = 0.15f) else Color.Transparent)
                    .clickable { isGridView = !isGridView }
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                                imageVector = if (isGridView) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                    contentDescription = if (isGridView) "Switch to List View" else "Switch to Grid View",
                    tint = if (isGridView) ActiveHighlightColor else NormalItemColor.copy(alpha = 0.8f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        if (isGridView) {
            // GRID VIEW MODE: scrolls normally; touch and hold a card to lift it, then drag it up / down / left / right
            // to reorder (same idea as the list view). The cards ease in when the grid opens.
            val gridColumns = if (isLandscape) 3 else 2
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(
                initialFirstVisibleItemIndex = (currentIndex - 1).coerceIn(0, (effectiveCount - 1).coerceAtLeast(0))
            )
            var gridHeightPx by remember { mutableFloatStateOf(0f) }
            val gridDensity = LocalDensity.current
            val gridHaptic = LocalHapticFeedback.current
            val gridScope = rememberCoroutineScope()
            val gridCardEstimatePx = with(gridDensity) { 150.dp.toPx() }
            val gridRows = (effectiveCount + gridColumns - 1) / gridColumns
            val gridNeedsRoom = gridHeightPx > 0f && gridRows * gridCardEstimatePx > gridHeightPx
            val gridBottomPadding = if (gridNeedsRoom) {
                with(gridDensity) { (gridHeightPx - gridCardEstimatePx).coerceAtLeast(0f).toDp() }
            } else 0.dp

            var gridDragIndex by remember { mutableStateOf<Int?>(null) }
            var gridDragPointer by remember { mutableStateOf(Offset.Zero) }
            var gridDragTopLeft by remember { mutableStateOf(Offset.Zero) }
            var gridGrab by remember { mutableStateOf(Offset.Zero) }
            var gridDragWidthPx by remember { mutableFloatStateOf(0f) }
            var gridDropping by remember { mutableStateOf(false) }
            var gridIntro by remember { mutableStateOf(true) }
            val gridCount = effectiveCount
            val currentGridCount by rememberUpdatedState(gridCount)
            val onReorderLatest by rememberUpdatedState(onReorderPlaylist)

            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(800L)
                gridIntro = false
            }

            // Keep the playing item at the top of the grid (see the list view for the reasoning).
            LaunchedEffect(gridNeedsRoom) {
                if (effectiveCount > 0 && gridDragIndex == null) {
                    gridState.scrollToItem((currentIndex - 1).coerceIn(0, effectiveCount - 1))
                }
            }

            // The card under the finger (or the nearest one) is where the lifted card will land.
            fun gridHoverAt(point: Offset, fallback: Int): Int {
                val infos = gridState.layoutInfo.visibleItemsInfo.filter { it.index in 0 until currentGridCount }
                infos.firstOrNull {
                    point.x >= it.offset.x && point.x < it.offset.x + it.size.width &&
                        point.y >= it.offset.y && point.y < it.offset.y + it.size.height
                }?.let { return it.index }
                return infos.minByOrNull {
                    val cx = it.offset.x + it.size.width / 2f
                    val cy = it.offset.y + it.size.height / 2f
                    (point.x - cx) * (point.x - cx) + (point.y - cy) * (point.y - cy)
                }?.index ?: fallback
            }
            val gridHoverIndex by remember {
                derivedStateOf {
                    val from = gridDragIndex
                    if (from == null) -1 else gridHoverAt(gridDragPointer, from)
                }
            }

            // Scroll the grid while a card is held near its top or bottom edge.
            LaunchedEffect(gridDragIndex) {
                if (gridDragIndex == null) return@LaunchedEffect
                val edge = with(gridDensity) { 72.dp.toPx() }
                val maxStep = with(gridDensity) { 9.dp.toPx() }
                while (gridDragIndex != null) {
                    val y = gridDragPointer.y
                    val step = when {
                        gridHeightPx <= 0f -> 0f
                        y < edge -> -maxStep * ((edge - y) / edge).coerceIn(0f, 1f)
                        y > gridHeightPx - edge -> maxStep * ((y - (gridHeightPx - edge)) / edge).coerceIn(0f, 1f)
                        else -> 0f
                    }
                    if (step != 0f) gridState.scrollBy(step)
                    kotlinx.coroutines.delay(16L)
                }
            }

            @Composable
            fun GridCardFor(idx: Int, cardModifier: Modifier, clickable: Boolean) {
                val onCardClick = {
                    if (clickable && gridDragIndex == null) {
                        onSelectPlaylistItem(idx + 1)
                        onDismissRequest()
                    }
                }
                if (playlistItems.isNotEmpty()) {
                    val item = playlistItems[idx]
                    PlaylistEpisodeGridCard(
                        index = idx + 1,
                        title = item.displayName.substringBeforeLast("."),
                        durationText = formatDuration(item.durationMs),
                        qualityText = if (item.resolution.isNotBlank()) item.resolution else "1920x1080",
                        isCurrent = (idx + 1) == currentIndex,
                        videoItem = item,
                        thumbnailStrategy = thumbnailStrategy,
                        thumbnailQuality = thumbnailQuality,
                        thumbnailFallbackSecond = thumbnailFallbackSecond,
                        gridIndex = idx,
                        gridCount = effectiveCount,
                        modifier = cardModifier,
                        onClick = onCardClick
                    )
                } else {
                    PlaylistEpisodeGridCard(
                        index = idx + 1,
                        title = playlistVideos[idx].substringBeforeLast("."),
                        durationText = "23:59",
                        qualityText = "1920x1080",
                        isCurrent = (idx + 1) == currentIndex,
                        videoItem = null,
                        thumbnailStrategy = thumbnailStrategy,
                        thumbnailQuality = thumbnailQuality,
                        thumbnailFallbackSecond = thumbnailFallbackSecond,
                        gridIndex = idx,
                        gridCount = effectiveCount,
                        modifier = cardModifier,
                        onClick = onCardClick
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        // Watches the finger without taking it: taps and scrolling keep working. After a long press the
                        // finger belongs to the drag until it lifts (so a card scrolling out of view cannot cancel it).
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (gridDropping || gridDragIndex != null) return@awaitEachGesture
                            val pointerId = down.id
                            val slop = viewConfiguration.touchSlop
                            val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val c = ev.changes.firstOrNull { it.id == pointerId } ?: return@withTimeoutOrNull true
                                    if (!c.pressed) return@withTimeoutOrNull true
                                    if ((c.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
                                }
                                @Suppress("UNREACHABLE_CODE")
                                false
                            }
                            // null = the timeout ran out while the finger stayed put = long press
                            if (cancelled != null) return@awaitEachGesture
                            val grabbed = gridState.layoutInfo.visibleItemsInfo.firstOrNull {
                                it.index in 0 until currentGridCount &&
                                    down.position.x >= it.offset.x && down.position.x < it.offset.x + it.size.width &&
                                    down.position.y >= it.offset.y && down.position.y < it.offset.y + it.size.height
                            } ?: return@awaitEachGesture

                            try { com.example.util.AppHaptics.perform(gridHaptic) } catch (_: Throwable) {}
                            gridGrab = Offset(down.position.x - grabbed.offset.x, down.position.y - grabbed.offset.y)
                            gridDragWidthPx = grabbed.size.width.toFloat()
                            gridDragPointer = down.position
                            gridDragTopLeft = down.position - gridGrab
                            gridDragIndex = grabbed.index

                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val c = ev.changes.firstOrNull { it.id == pointerId } ?: break
                                c.consume()
                                gridDragPointer = c.position
                                gridDragTopLeft = c.position - gridGrab
                                if (!c.pressed) break
                            }

                            // Dropped: the card glides into the slot it was hovering, then the new order is stored.
                            val from = gridDragIndex ?: return@awaitEachGesture
                            val to = gridHoverAt(gridDragPointer, from)
                            val startTopLeft = gridDragTopLeft
                            val slot = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == to }
                            gridDropping = true
                            gridScope.launch {
                                if (slot != null) {
                                    val end = Offset(slot.offset.x.toFloat(), slot.offset.y.toFloat())
                                    val progress = Animatable(0f)
                                    progress.animateTo(1f, tween(durationMillis = 170, easing = FastOutSlowInEasing)) {
                                        gridDragTopLeft = androidx.compose.ui.geometry.lerp(startTopLeft, end, value)
                                    }
                                }
                                if (to != from) onReorderLatest(from, to)
                                gridDragIndex = null
                                gridDropping = false
                            }
                        }
                    }
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridColumns),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { gridHeightPx = it.size.height.toFloat() },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp + gridBottomPadding)
                ) {
                    items(
                        count = gridCount,
                        key = { idx ->
                            if (playlistItems.isNotEmpty()) "${playlistItems[idx].id}_${playlistItems[idx].path}_$idx"
                            else "${playlistVideos[idx]}_$idx"
                        }
                    ) { idx ->
                        val from = gridDragIndex ?: -1
                        val hover = gridHoverIndex
                        val isDragged = from == idx
                        // Cards between the lifted one and its landing slot step aside into the neighbouring slot.
                        val shiftTo = when {
                            from == -1 || hover == -1 || isDragged -> idx
                            from < hover && idx in (from + 1)..hover -> idx - 1
                            from > hover && idx in hover until from -> idx + 1
                            else -> idx
                        }
                        var shiftX = 0f
                        var shiftY = 0f
                        if (shiftTo != idx) {
                            val infos = gridState.layoutInfo.visibleItemsInfo
                            val me = infos.firstOrNull { it.index == idx }
                            val other = infos.firstOrNull { it.index == shiftTo }
                            if (me != null && other != null) {
                                shiftX = (other.offset.x - me.offset.x).toFloat()
                                shiftY = (other.offset.y - me.offset.y).toFloat()
                            }
                        }
                        val shiftSpec: androidx.compose.animation.core.AnimationSpec<Float> =
                            if (gridDragIndex == null) androidx.compose.animation.core.snap()
                            else spring(dampingRatio = 0.78f, stiffness = 520f)
                        val animX = animateFloatAsState(shiftX, shiftSpec, label = "GridShiftX")
                        val animY = animateFloatAsState(shiftY, shiftSpec, label = "GridShiftY")

                        // Entrance: only the cards of the first screenful ease in, staggered; later ones appear plainly.
                        val appear = remember { Animatable(if (gridIntro) 0f else 1f) }
                        LaunchedEffect(Unit) {
                            if (appear.value < 1f) {
                                val rank = (idx - gridState.firstVisibleItemIndex).coerceIn(0, 9)
                                kotlinx.coroutines.delay(rank * 40L)
                                appear.animateTo(1f, tween(durationMillis = 340, easing = FastOutSlowInEasing))
                            }
                        }

                        GridCardFor(
                            idx = idx,
                            cardModifier = Modifier.graphicsLayer {
                                val a = appear.value
                                alpha = if (isDragged) 0f else a
                                scaleX = 0.92f + 0.08f * a
                                scaleY = 0.92f + 0.08f * a
                                translationX = animX.value
                                translationY = animY.value + (1f - a) * 26f
                            },
                            clickable = true
                        )
                    }
                }

                // The lifted card floats above the grid, a little bigger and with a shadow, and follows the finger.
                gridDragIndex?.let { draggedIdx ->
                    if (draggedIdx in 0 until gridCount && gridDragWidthPx > 0f) {
                        GridCardFor(
                            idx = draggedIdx,
                            cardModifier = Modifier
                                .offset { IntOffset(gridDragTopLeft.x.roundToInt(), gridDragTopLeft.y.roundToInt()) }
                                .width(with(gridDensity) { gridDragWidthPx.toDp() })
                                .graphicsLayer {
                                    scaleX = 1.06f
                                    scaleY = 1.06f
                                    shadowElevation = 26f
                                    shape = RoundedCornerShape(16.dp)
                                    clip = false
                                    alpha = 0.97f
                                },
                            clickable = false
                        )
                    }
                }
            }
        } else {
            // LIST VIEW MODE with Smooth Multi-Item Continuous Drag-to-Reorder Support matching ControlLayoutEditor
            val playlistListState = rememberLazyListState(
                initialFirstVisibleItemIndex = (currentIndex - 1).coerceIn(
                    0,
                    (if (playlistItems.isNotEmpty()) playlistItems.size else playlistVideos.size).let { (it - 1).coerceAtLeast(0) }
                )
            )
            var playlistCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var playlistHeightPx by remember { mutableFloatStateOf(0f) }
            var dragPointerYInList by remember { mutableFloatStateOf(-1f) }
            var dragGrabOffsetY by remember { mutableFloatStateOf(0f) }
            var dragPointerId by remember { mutableStateOf<PointerId?>(null) }

            val itemsCount = if (playlistItems.isNotEmpty()) playlistItems.size else playlistVideos.size
            var draggingIndex by remember { mutableStateOf<Int?>(null) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }
            var measuredItemHeightPx by remember { mutableFloatStateOf(0f) }
            val density = LocalDensity.current
            val haptic = LocalHapticFeedback.current

            LaunchedEffect(draggingIndex) {
                if (draggingIndex == null) return@LaunchedEffect
                val edgeZone = with(density) { 86.dp.toPx() }
                val maxScrollPerTick = with(density) { 7.dp.toPx() }

                while (draggingIndex != null) {
                    val pointerY = dragPointerYInList
                    val listH = playlistHeightPx
                    if (pointerY >= 0f && listH > 0f) {
                        val scrollDelta = when {
                            pointerY < edgeZone -> {
                                val ratio = ((edgeZone - pointerY) / edgeZone).coerceIn(0f, 1f)
                                -maxScrollPerTick * ratio
                            }
                            pointerY > (listH - edgeZone) -> {
                                val ratio = ((pointerY - (listH - edgeZone)) / edgeZone).coerceIn(0f, 1f)
                                maxScrollPerTick * ratio
                            }
                            else -> 0f
                        }

                        if (scrollDelta != 0f) {
                            val consumed = playlistListState.scrollBy(scrollDelta)
                            if (consumed != 0f) dragOffsetY += consumed
                        }
                    }
                    kotlinx.coroutines.delay(24L)
                }
            }

            val effectiveHeight = if (measuredItemHeightPx > 0f) measuredItemHeightPx else with(density) { 70.dp.toPx() }

            // Open the list with the item that is playing NOW at the top (the items before it stay above, out of view).
            // The list gets extra room under its last item only when it is longer than the panel, so even the very
            // last item can really scroll up to the top; short lists are left as they are.
            val needsTopAlignRoom = playlistHeightPx > 0f && itemsCount * effectiveHeight > playlistHeightPx
            val topAlignBottomPadding = if (needsTopAlignRoom) {
                with(density) { (playlistHeightPx - effectiveHeight).coerceAtLeast(0f).toDp() }
            } else 0.dp
            LaunchedEffect(needsTopAlignRoom, measuredItemHeightPx > 0f) {
                // Not keyed on currentIndex on purpose: a drag-reorder must never make the list jump.
                if (itemsCount > 0 && draggingIndex == null) {
                    playlistListState.scrollToItem((currentIndex - 1).coerceIn(0, itemsCount - 1))
                }
            }
            val fromIndex = draggingIndex ?: -1
            val hoverIndex = if (fromIndex != -1) {
                val pointerY = dragPointerYInList
                playlistListState.layoutInfo.visibleItemsInfo
                    .filter { it.index in 0 until itemsCount }
                    .minByOrNull { item -> kotlin.math.abs(pointerY - (item.offset + item.size / 2f)) }
                    ?.index ?: fromIndex
            } else -1

            val currentDragPointerId by rememberUpdatedState(dragPointerId)
            val currentDraggingIndex by rememberUpdatedState(draggingIndex)
            val currentItemsCount by rememberUpdatedState(itemsCount)

            // The outer Box owns the active pointer lifecycle. This prevents a LazyColumn item
            // disappearing during auto-scroll from cancelling the drag.
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        playlistCoordinates = coordinates
                        playlistHeightPx = coordinates.size.height.toFloat()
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
                                        // Finger lifted, gesture cancelled or pointer lost: the drag always ends here and the card is
                                        // committed where it was dropped (target worked out from the list's CURRENT layout, not from
                                        // a value that may be one frame old), so what is shown is exactly what is stored.
                                        if (change != null) dragPointerYInList = change.position.y
                                        val f = currentDraggingIndex ?: -1
                                        val pointerY = dragPointerYInList
                                        val t = playlistListState.layoutInfo.visibleItemsInfo
                                            .filter { it.index in 0 until currentItemsCount }
                                            .minByOrNull { item -> kotlin.math.abs(pointerY - (item.offset + item.size / 2f)) }
                                            ?.index ?: f
                                        if (f != -1 && t != -1 && f != t) onReorderPlaylist(f, t)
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
                    state = playlistListState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp + topAlignBottomPadding)
                ) {
                if (playlistItems.isNotEmpty()) {
                    itemsIndexed(playlistItems, key = { _, item -> item.id }) { idx, item ->
                        val isCurrent = (idx + 1) == currentIndex
                        val title = item.displayName.substringBeforeLast(".")
                        val durationText = formatDuration(item.durationMs)
                        val qualityText = if (item.resolution.isNotBlank()) item.resolution else "1920x1080"
                        val isBeingDragged = (draggingIndex == idx)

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
                            label = "EpisodeTranslationY_${item.id}"
                        )

                        val visualTranslationY = if (isBeingDragged) dragOffsetY else animatedTranslationY

                        PlaylistEpisodeRow(
                            index = idx + 1,
                            title = title,
                            durationText = durationText,
                            qualityText = qualityText,
                            isCurrent = isCurrent,
                            videoItem = item,
                            thumbnailStrategy = thumbnailStrategy,
                            thumbnailQuality = thumbnailQuality,
                            thumbnailFallbackSecond = thumbnailFallbackSecond,
                            isBeingDragged = isBeingDragged,
                            visualTranslationY = visualTranslationY,
                            segmentPosition = segmentPositionFor(idx, itemsCount),
                            modifier = if (isBeingDragged) Modifier.alpha(0f) else Modifier,
                            onMeasureHeight = { h ->
                                if (draggingIndex == null && h > 0f) {
                                    measuredItemHeightPx = h + with(density) { 8.dp.toPx() }
                                }
                            },
                            onDragStart = { pointerId, offset, itemCoords, handleCoords ->
                                try { com.example.util.AppHaptics.perform(haptic) } catch (_: Throwable) {}
                                draggingIndex = idx
                                dragOffsetY = 0f
                                dragPointerId = pointerId
                                handleCoords?.let { handle ->
                                    playlistCoordinates?.let { lst -> dragPointerYInList = lst.localPositionOf(handle, offset).y }
                                    itemCoords?.let { itm -> dragGrabOffsetY = itm.localPositionOf(handle, offset).y }
                                }
                            },
                            onDragDelta = { deltaY, pos, itemCoords ->
                                if (draggingIndex == idx) {
                                    dragOffsetY += deltaY
                                    itemCoords?.let { itm -> playlistCoordinates?.let { lst -> dragPointerYInList = lst.localPositionOf(itm, pos).y } }
                                }
                            },
                            onDragFinish = {},
                            onClick = {
                                if (draggingIndex == null) {
                                    onSelectPlaylistItem(idx + 1)
                                    onDismissRequest()
                                }
                            }
                        )
                    }
                } else {
                    itemsIndexed(playlistVideos, key = { idx, name -> "${name}_$idx" }) { idx, name ->
                        val isCurrent = (idx + 1) == currentIndex
                        val title = name.substringBeforeLast(".")
                        val isBeingDragged = (draggingIndex == idx)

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
                            label = "EpisodeTranslationY_${name}_$idx"
                        )

                        val visualTranslationY = if (isBeingDragged) dragOffsetY else animatedTranslationY

                        PlaylistEpisodeRow(
                            index = idx + 1,
                            title = title,
                            durationText = "23:59",
                            qualityText = "1920x1080",
                            isCurrent = isCurrent,
                            videoItem = null,
                            thumbnailStrategy = thumbnailStrategy,
                            thumbnailQuality = thumbnailQuality,
                            thumbnailFallbackSecond = thumbnailFallbackSecond,
                            isBeingDragged = isBeingDragged,
                            visualTranslationY = visualTranslationY,
                            segmentPosition = segmentPositionFor(idx, itemsCount),
                            modifier = if (isBeingDragged) Modifier.alpha(0f) else Modifier,
                            onMeasureHeight = { h ->
                                if (draggingIndex == null && h > 0f) {
                                    measuredItemHeightPx = h + with(density) { 8.dp.toPx() }
                                }
                            },
                            onDragStart = { pointerId, offset, itemCoords, handleCoords ->
                                try { com.example.util.AppHaptics.perform(haptic) } catch (_: Throwable) {}
                                draggingIndex = idx
                                dragOffsetY = 0f
                                dragPointerId = pointerId
                                handleCoords?.let { handle ->
                                    playlistCoordinates?.let { lst -> dragPointerYInList = lst.localPositionOf(handle, offset).y }
                                    itemCoords?.let { itm -> dragGrabOffsetY = itm.localPositionOf(handle, offset).y }
                                }
                            },
                            onDragDelta = { deltaY, pos, itemCoords ->
                                if (draggingIndex == idx) {
                                    dragOffsetY += deltaY
                                    itemCoords?.let { itm -> playlistCoordinates?.let { lst -> dragPointerYInList = lst.localPositionOf(itm, pos).y } }
                                }
                            },
                            onDragFinish = {},
                            onClick = {
                                if (draggingIndex == null) {
                                    onSelectPlaylistItem(idx + 1)
                                    onDismissRequest()
                                }
                            }
                        )
                    }
                }
            }
                draggingIndex?.let { draggedIndex ->
                    if (draggedIndex in 0 until itemsCount) {
                        val topPx = dragPointerYInList - dragGrabOffsetY
                        if (playlistItems.isNotEmpty()) {
                            val dragged = playlistItems[draggedIndex]
                            PlaylistEpisodeRow(
                                index = draggedIndex + 1,
                                title = dragged.displayName.substringBeforeLast("."),
                                durationText = formatDuration(dragged.durationMs),
                                qualityText = dragged.resolution.ifBlank { "1920x1080" },
                                isCurrent = (draggedIndex + 1) == currentIndex,
                                videoItem = dragged,
                                thumbnailStrategy = thumbnailStrategy,
                                thumbnailQuality = thumbnailQuality,
                                thumbnailFallbackSecond = thumbnailFallbackSecond,
                                isBeingDragged = true,
                                visualTranslationY = 0f,
                                enableDrag = false,
                                modifier = Modifier.offset { IntOffset(0, topPx.roundToInt()) },
                                onMeasureHeight = {},
                                onDragStart = { _, _, _, _ -> },
                                onDragDelta = { _, _, _ -> },
                                onDragFinish = {},
                                onClick = {}
                            )
                        } else {
                            val name = playlistVideos[draggedIndex]
                            PlaylistEpisodeRow(
                                index = draggedIndex + 1,
                                title = name.substringBeforeLast("."),
                                durationText = "23:59",
                                qualityText = "1920x1080",
                                isCurrent = (draggedIndex + 1) == currentIndex,
                                videoItem = null,
                                thumbnailStrategy = thumbnailStrategy,
                                thumbnailQuality = thumbnailQuality,
                                thumbnailFallbackSecond = thumbnailFallbackSecond,
                                isBeingDragged = true,
                                visualTranslationY = 0f,
                                enableDrag = false,
                                modifier = Modifier.offset { IntOffset(0, topPx.roundToInt()) },
                                onMeasureHeight = {},
                                onDragStart = { _, _, _, _ -> },
                                onDragDelta = { _, _, _ -> },
                                onDragFinish = {},
                                onClick = {}
                            )
                        }
                    }
                }
            }
        }
    }
}
