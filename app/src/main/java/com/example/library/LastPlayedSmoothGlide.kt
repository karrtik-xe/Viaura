package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Smooth "reveal the last played item" scrolling used by every video / audio folder, library and playlist list.
 *
 * The target card ends up just below the header (tabs for playlists) with only a hairline gap
 * ([LAST_PLAYED_REST_GAP]) and is never clipped: the list viewport itself starts under the header, so the card is
 * only moved inside the viewport. Far targets are first teleported to a few screens above the item and then glided
 * in, short distances are glided directly, and the last pixels are corrected with one short tween.
 */
internal val LAST_PLAYED_REST_GAP = 4.dp

private const val GLIDE_MIN_MS = 520
private const val GLIDE_MAX_MS = 1100
private const val GLIDE_FINISH_MS = 220
private const val GLIDE_MAX_PASSES = 6
private const val GLIDE_TELEPORT_VIEWPORTS = 4f

/** Pixel value of [LAST_PLAYED_REST_GAP] for the current density. */
@Composable
internal fun rememberLastPlayedGapPx(): Float = with(LocalDensity.current) { LAST_PLAYED_REST_GAP.toPx() }

/** Lazy list / grid abstraction so one algorithm serves both. Distances are in pixels along the scroll axis. */
private interface GlideSurface {
    val viewportPx: Float
    val firstVisibleIndex: Int
    val firstVisibleOffsetPx: Int
    val itemsPerRow: Int
    /** Average extent (size + spacing) of one row / item, or 0 when nothing is laid out yet. */
    val rowExtentPx: Float
    val canScrollForward: Boolean
    val canScrollBackward: Boolean
    /** Distance of the item's top edge from the viewport's top edge, null when the item is not laid out. */
    fun itemTopPx(index: Int): Float?
    suspend fun teleportTo(index: Int)
    suspend fun glideBy(deltaPx: Float, durationMs: Int)
}

private class ListGlideSurface(private val state: LazyListState) : GlideSurface {
    private val info get() = state.layoutInfo
    override val viewportPx: Float get() = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    override val firstVisibleIndex: Int get() = state.firstVisibleItemIndex
    override val firstVisibleOffsetPx: Int get() = state.firstVisibleItemScrollOffset
    override val itemsPerRow: Int get() = 1
    override val canScrollForward: Boolean get() = state.canScrollForward
    override val canScrollBackward: Boolean get() = state.canScrollBackward
    override val rowExtentPx: Float
        get() {
            val items = info.visibleItemsInfo
            if (items.isEmpty()) return 0f
            val span = (items.last().offset + items.last().size) - items.first().offset
            return span.toFloat() / items.size
        }

    override fun itemTopPx(index: Int): Float? {
        val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
        return (item.offset - info.viewportStartOffset).toFloat()
    }

    override suspend fun teleportTo(index: Int) = state.scrollToItem(index)

    override suspend fun glideBy(deltaPx: Float, durationMs: Int) {
        state.animateScrollBy(deltaPx, tween(durationMs, easing = FastOutSlowInEasing))
    }
}

private class GridGlideSurface(private val state: LazyGridState) : GlideSurface {
    private val info get() = state.layoutInfo
    override val viewportPx: Float get() = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    override val firstVisibleIndex: Int get() = state.firstVisibleItemIndex
    override val firstVisibleOffsetPx: Int get() = state.firstVisibleItemScrollOffset
    override val canScrollForward: Boolean get() = state.canScrollForward
    override val canScrollBackward: Boolean get() = state.canScrollBackward
    override val itemsPerRow: Int
        get() = info.visibleItemsInfo.groupBy { it.offset.y }.values.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    override val rowExtentPx: Float
        get() {
            val items = info.visibleItemsInfo
            if (items.isEmpty()) return 0f
            val rows = items.groupBy { it.offset.y }
            val top = items.minOf { it.offset.y }
            val bottom = items.maxOf { it.offset.y + it.size.height }
            return (bottom - top).toFloat() / rows.size
        }

    override fun itemTopPx(index: Int): Float? {
        val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
        return (item.offset.y - info.viewportStartOffset).toFloat()
    }

    override suspend fun teleportTo(index: Int) = state.scrollToItem(index)

    override suspend fun glideBy(deltaPx: Float, durationMs: Int) {
        state.animateScrollBy(deltaPx, tween(durationMs, easing = FastOutSlowInEasing))
    }
}

private fun glideDurationFor(distancePx: Float, viewportPx: Float): Int {
    if (viewportPx <= 0f) return GLIDE_MIN_MS
    val screens = (distancePx / viewportPx).coerceIn(0f, 8f)
    return (GLIDE_MIN_MS + screens * 90f).toInt().coerceIn(GLIDE_MIN_MS, GLIDE_MAX_MS)
}

private suspend fun GlideSurface.runLastPlayedGlide(index: Int, restGapPx: Float) {
    if (index < 0) return
    var pass = 0
    while (pass < GLIDE_MAX_PASSES) {
        pass++
        val viewport = viewportPx
        if (viewport <= 0f) {
            withFrameNanos { }
            continue
        }
        val top = itemTopPx(index)
        if (top != null) {
            val delta = top - restGapPx
            if (abs(delta) < 1.5f) return
            // End of the list reached: the item cannot go any higher, it is already as high as it can be.
            if (delta > 0f && !canScrollForward) return
            if (delta < 0f && !canScrollBackward) return
            val duration = if (pass == 1) glideDurationFor(abs(delta), viewport) else GLIDE_FINISH_MS
            glideBy(delta, duration)
            continue
        }
        val extent = rowExtentPx
        if (extent <= 0f) {
            withFrameNanos { }
            continue
        }
        val rowsAway = (index - firstVisibleIndex).toFloat() / itemsPerRow
        val estimate = rowsAway * extent - firstVisibleOffsetPx
        if (estimate > viewport * (GLIDE_TELEPORT_VIEWPORTS + 1.5f)) {
            // Very far: jump to a few screens above the item, then glide the rest so it still looks like a scroll.
            val leadRows = ceil(viewport * GLIDE_TELEPORT_VIEWPORTS / extent).toInt()
            val leadIndex = (index - leadRows * itemsPerRow).coerceAtLeast(0)
            teleportTo(leadIndex)
            withFrameNanos { }
            continue
        }
        glideBy(estimate, glideDurationFor(abs(estimate), viewport))
    }
}

/** Glides a [LazyListState] list so that [index] sits just under the header. Safe to cancel at any time (user touch). */
internal suspend fun LazyListState.smoothRevealLastPlayed(index: Int, restGapPx: Float) =
    ListGlideSurface(this).runLastPlayedGlide(index, restGapPx)

/** Grid version of [smoothRevealLastPlayed]. */
internal suspend fun LazyGridState.smoothRevealLastPlayed(index: Int, restGapPx: Float) =
    GridGlideSurface(this).runLastPlayedGlide(index, restGapPx)
