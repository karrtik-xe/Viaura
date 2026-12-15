package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Material 3 Expressive segmented, grid, tab-bar and cookie/lobe shape builders for Liquid Glass components.
 * Feature: Liquid Glass UI system.
 * Entry point: `glass/GroupedGlassList.kt`.
 * Documented in: `brain/categories/glass-theme-ui.md`.
 */
/**
 * Position of an item inside a Material 3 Expressive segmented/grouped container.
 */
enum class SegmentPosition {
    Single,
    First,
    Middle,
    Last
}

/** Provides the resolved [SegmentPosition] for the current child inside [GroupedGlassColumn]. */
val LocalSegmentPosition = compositionLocalOf { SegmentPosition.Single }

/** True when Settings > Appearance > UI Style is set to Material 3; false when set to Original. */
val LocalMaterial3Expressive = compositionLocalOf { true }

/** True inside a classic Original unified container card ([GroupedGlassColumn] with `unifiedInOriginal = true`). */
val LocalInsideOriginalUnifiedGroup = compositionLocalOf { false }

/** Optional card fill / border colors for [GroupedGlassColumn] when rendering Original unified containers. */
val LocalOriginalCardBg = compositionLocalOf<Color?> { null }
val LocalOriginalCardBorder = compositionLocalOf<Color?> { null }

/** Monotonic counter bumped on screen / sheet / tab opens so M3 icon badge shapes rotate per visit. */
object ExpressiveShapeClock {
    @Volatile
    private var seq = 1
    fun next(): Int = synchronized(this) { ++seq }
}

/** Visit epoch for Material 3 Expressive icon badge shape rotation. */
val LocalExpressiveShapeEpoch = compositionLocalOf { 0 }

/** Encodes the sequential slot inside a [GroupedGlassColumn] so sibling rows never share a shape. */
val LocalExpressiveGroupSlot = compositionLocalOf { -1 }

internal fun polarLobeShape(lobes: Float, amplitude: Float, phase: Float = 0f): Shape = GenericShape { size, _ ->
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val maxR = min(cx, cy)
    if (maxR <= 0f) return@GenericShape
    val steps = 108
    for (i in 0..steps) {
        val theta = (2.0 * PI * i / steps).toFloat()
        val r = maxR * ((1f - amplitude) + amplitude * cos(lobes * theta))
        val angle = theta + phase
        val x = cx + r * cos(angle)
        val y = cy + r * sin(angle)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

internal fun superellipseShape(power: Float, rotate45: Boolean): Shape = GenericShape { size, _ ->
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val maxR = min(cx, cy)
    if (maxR <= 0f) return@GenericShape
    val steps = 96
    val cornerDiag = 2f.pow(0.5f - 1f / power)
    val scale = if (rotate45) maxR * 0.94f / cornerDiag else maxR * 0.92f
    val phase = if (rotate45) (PI / 4.0).toFloat() else 0f
    for (i in 0..steps) {
        val theta = (2.0 * PI * i / steps).toFloat()
        val c = abs(cos(theta))
        val s = abs(sin(theta))
        val r = scale * (c.pow(power) + s.pow(power)).coerceAtLeast(1e-5f).pow(-1f / power)
        val angle = theta + phase
        val x = cx + r * cos(angle)
        val y = cy + r * sin(angle)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * Material 3 Expressive 9-lobed scalloped/cookie badge shape (retained for compatibility).
 */
val ExpressiveCookieShape: Shape = polarLobeShape(9f, 0.085f, (-PI / 2.0).toFloat())

/** Expressive icon badge shape token. */
val ExpressiveIconBadgeShape: Shape = ExpressiveCookieShape

private val ExpressiveIconShapes: List<Shape> = listOf(
    superellipseShape(3.2f, rotate45 = false), // Squircle
    CircleShape, // Circle
    RoundedCornerShape(percent = 30), // Rounded square
    polarLobeShape(4f, 0.085f, (PI / 4.0).toFloat()), // Soft 4-leaf clover
    polarLobeShape(6f, 0.075f, 0f), // 6-sided cookie
    polarLobeShape(7f, 0.070f, (-PI / 2.0).toFloat()), // 7-sided scallop
    polarLobeShape(8f, 0.080f, (PI / 8.0).toFloat()), // 8-petal flower
    ExpressiveCookieShape, // 9-lobed cookie
    polarLobeShape(10f, 0.065f, 0f), // 10-lobe cookie
    polarLobeShape(12f, 0.055f, 0f), // 12-lobe sunny
    superellipseShape(2.9f, rotate45 = false) // Soft cushion squircle
)

@Composable
internal fun rememberPermutedExpressiveShape(seed: Any?): Shape {
    val epoch = LocalExpressiveShapeEpoch.current
    val groupSlot = LocalExpressiveGroupSlot.current
    val fallbackHash = currentCompositeKeyHash
    val slot = remember(epoch, groupSlot, seed, fallbackHash) {
        val count = ExpressiveIconShapes.size
        val perm = IntArray(count) { it }
        val rng = Random(epoch.toLong() * 0x9E3779B97F4A7C15UL.toLong() xor 0x517CC1B727220A95L)
        for (i in count - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = perm[i]
            perm[i] = perm[j]
            perm[j] = tmp
        }
        val idx = if (groupSlot >= 0) {
            groupSlot
        } else {
            val h = seed?.hashCode() ?: fallbackHash
            (h xor (h ushr 16)) and 0x7FFFFFFF
        }
        perm[(idx and 0x7FFFFFFF) % count]
    }
    return ExpressiveIconShapes[slot]
}

/**
 * Returns a varied Material 3 Expressive shape (rotated per screen/dashboard open epoch and row slot)
 * when Material 3 mode is active, or [original] in Original mode.
 */
@Composable
fun expressiveIconShape(original: Shape = RoundedCornerShape(12.dp), seed: Any? = null): Shape =
    if (LocalMaterial3Expressive.current) rememberPermutedExpressiveShape(seed) else original

/** Returns tight [m3] list spacing (2dp) in Material 3 mode, or classic [original] spacing (10dp) in Original mode. */
@Composable
fun expressiveListSpacing(m3: Dp = 2.dp, original: Dp = 10.dp): Dp =
    if (LocalMaterial3Expressive.current) m3 else original

/** Large top-rounded section/stream header shape that visually connects to a segmented group below. */
val ExpressiveSectionHeaderShape: Shape = RoundedCornerShape(
    topStart = 28.dp,
    topEnd = 28.dp,
    bottomStart = 6.dp,
    bottomEnd = 6.dp
)

internal val GroupTitleAcronyms = setOf(
    "AI", "API", "ASS", "DNS", "EQ", "HDR", "HLS", "HTTP", "IPTV", "M3U", "MKV", "MPV", "PIP", "SDR", "SSA", "UI", "UPI", "URL", "XML"
)

/** Computes [SegmentPosition] from a visible item's index and total visible count. */
fun segmentPositionFor(index: Int, count: Int): SegmentPosition = when {
    count <= 1 -> SegmentPosition.Single
    index <= 0 -> SegmentPosition.First
    index >= count - 1 -> SegmentPosition.Last
    else -> SegmentPosition.Middle
}

/**
 * Returns the segmented container shape for [position] using RTL-safe start/end corners.
 */
fun segmentShape(
    position: SegmentPosition,
    outer: Dp = 24.dp,
    inner: Dp = 6.dp
): Shape = when (position) {
    SegmentPosition.Single -> RoundedCornerShape(outer)
    SegmentPosition.First -> RoundedCornerShape(
        topStart = outer,
        topEnd = outer,
        bottomStart = inner,
        bottomEnd = inner
    )
    SegmentPosition.Middle -> RoundedCornerShape(inner)
    SegmentPosition.Last -> RoundedCornerShape(
        topStart = inner,
        topEnd = inner,
        bottomStart = outer,
        bottomEnd = outer
    )
}

/**
 * Remembered static [segmentShape] for long scrolling lists (e.g. `LazyColumn`) to avoid allocations.
 */
@Composable
fun rememberSegmentShape(
    position: SegmentPosition,
    outer: Dp = 24.dp,
    inner: Dp = 6.dp,
    originalCorner: Dp = outer.coerceAtMost(18.dp)
): Shape {
    val expressive = LocalMaterial3Expressive.current
    return remember(position, outer, inner, originalCorner, expressive) {
        if (expressive) segmentShape(position, outer, inner)
        else RoundedCornerShape(originalCorner)
    }
}

/**
 * Material 3 Expressive 2-column (or N-column) grid tile shape:
 * outer edges of the grid stay softly rounded ([outer]) while inner meeting corners stay tight ([inner]).
 */
fun gridSegmentShape(
    index: Int,
    count: Int,
    columns: Int = 2,
    outer: Dp = 18.dp,
    inner: Dp = 5.dp
): Shape {
    if (count <= 1 || columns <= 1) return segmentShape(segmentPositionFor(index, count), outer, inner)
    val rows = (count + columns - 1) / columns
    val row = index / columns
    val col = index % columns
    val isTopRow = row == 0
    val isBottomRow = row == rows - 1
    val isFirstCol = col == 0
    val isLastCol = col == columns - 1 || index == count - 1
    return RoundedCornerShape(
        topStart = if (isTopRow && isFirstCol) outer else inner,
        topEnd = if (isTopRow && isLastCol) outer else inner,
        bottomStart = if (isBottomRow && isFirstCol) outer else inner,
        bottomEnd = if (isBottomRow && isLastCol) outer else inner
    )
}

@Composable
fun rememberGridSegmentShape(
    index: Int,
    count: Int,
    columns: Int = 2,
    outer: Dp = 18.dp,
    inner: Dp = 5.dp
): Shape {
    val expressive = LocalMaterial3Expressive.current
    return remember(index, count, columns, outer, inner, expressive) {
        if (expressive) gridSegmentShape(index, count, columns, outer, inner)
        else RoundedCornerShape(outer.coerceAtMost(16.dp))
    }
}

/**
 * Material 3 Expressive connected button/tab group shape (matches Screenshot 5):
 * - First tab start edge & last tab end edge: full pill ([outer])
 * - Unselected inner corners: tight rectangle ([unselectedInner])
 * - Selected inner corners: softer medium radius ([selectedInner])
 */
fun connectedTabShape(
    index: Int,
    count: Int,
    isSelected: Boolean,
    outer: Dp = 24.dp,
    unselectedInner: Dp = 5.dp,
    selectedInner: Dp = 12.dp
): Shape {
    if (count <= 1) return RoundedCornerShape(outer)
    val startRadius = when {
        index == 0 -> outer
        isSelected -> selectedInner
        else -> unselectedInner
    }
    val endRadius = when {
        index >= count - 1 -> outer
        isSelected -> selectedInner
        else -> unselectedInner
    }
    return RoundedCornerShape(
        topStart = startRadius,
        bottomStart = startRadius,
        topEnd = endRadius,
        bottomEnd = endRadius
    )
}

@Composable
fun rememberAnimatedConnectedTabShape(
    index: Int,
    count: Int,
    isSelected: Boolean,
    outer: Dp = 24.dp,
    unselectedInner: Dp = 5.dp,
    selectedInner: Dp = 12.dp
): Shape {
    val expressive = LocalMaterial3Expressive.current
    val targetStart = when {
        !expressive -> outer
        count <= 1 || index == 0 -> outer
        isSelected -> selectedInner
        else -> unselectedInner
    }
    val targetEnd = when {
        !expressive -> outer
        count <= 1 || index >= count - 1 -> outer
        isSelected -> selectedInner
        else -> unselectedInner
    }
    val startCorner by animateDpAsState(
        targetValue = targetStart,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "connectedTabStartCorner"
    )
    val endCorner by animateDpAsState(
        targetValue = targetEnd,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "connectedTabEndCorner"
    )
    return remember(startCorner, endCorner) {
        RoundedCornerShape(
            topStart = startCorner,
            bottomStart = startCorner,
            topEnd = endCorner,
            bottomEnd = endCorner
        )
    }
}

/**
 * Spring-animated segmented corner shape:
 * - Smoothly morphs when sibling visibility changes (e.g. Middle <-> Last)
 * - Softly rounds inner corners (6dp -> 14dp) while pressed
 */
@Composable
fun rememberAnimatedSegmentShape(
    position: SegmentPosition,
    pressed: Boolean = false,
    outer: Dp = 24.dp,
    inner: Dp = 6.dp,
    pressedCorner: Dp = 14.dp,
    originalCorner: Dp = outer.coerceAtMost(18.dp)
): Shape {
    val expressive = LocalMaterial3Expressive.current
    if (!expressive) {
        return remember(originalCorner) { RoundedCornerShape(originalCorner) }
    }
    val targetTop = when (position) {
        SegmentPosition.Single, SegmentPosition.First -> outer
        SegmentPosition.Middle, SegmentPosition.Last -> if (pressed) pressedCorner else inner
    }
    val targetBottom = when (position) {
        SegmentPosition.Single, SegmentPosition.Last -> outer
        SegmentPosition.First, SegmentPosition.Middle -> if (pressed) pressedCorner else inner
    }
    val topCorner by animateDpAsState(
        targetValue = targetTop,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "segmentTopCorner"
    )
    val bottomCorner by animateDpAsState(
        targetValue = targetBottom,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "segmentBottomCorner"
    )
    return remember(topCorner, bottomCorner) {
        RoundedCornerShape(
            topStart = topCorner,
            topEnd = topCorner,
            bottomStart = bottomCorner,
            bottomEnd = bottomCorner
        )
    }
}

/**
 * Corner shape for one section of a side-panel stack (delay / sleep timer panels).
 * Material 3: the FIRST section has big top corners, the LAST big bottom corners, middle ones stay tight;
 * Original UI style keeps [originalCorner] on every corner.
 */
@Composable
fun rememberPanelSectionShape(
    isFirst: Boolean,
    isLast: Boolean,
    startPart: Boolean = true,
    endPart: Boolean = true,
    big: Dp = 24.dp,
    small: Dp = 6.dp,
    originalCorner: Dp = 22.dp
): Shape {
    val expressive = LocalMaterial3Expressive.current
    return remember(isFirst, isLast, startPart, endPart, big, small, originalCorner, expressive) {
        if (!expressive) {
            RoundedCornerShape(originalCorner)
        } else {
            val top = if (isFirst) big else small
            val bottom = if (isLast) big else small
            RoundedCornerShape(
                topStart = if (startPart) top else small,
                topEnd = if (endPart) top else small,
                bottomStart = if (startPart) bottom else small,
                bottomEnd = if (endPart) bottom else small
            )
        }
    }
}
