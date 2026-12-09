package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.i18n.I18n
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.isAppInDarkTheme
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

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

private fun polarLobeShape(lobes: Float, amplitude: Float, phase: Float = 0f): Shape = GenericShape { size, _ ->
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

private fun superellipseShape(power: Float, rotate45: Boolean): Shape = GenericShape { size, _ ->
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

/** Soft rounded regular polygon (triangle, pentagon, ...): every corner is rounded by [rounding] (0..0.5 of the side). */
private fun roundedPolygonShape(sides: Int, rounding: Float, rotationDeg: Float = 0f): Shape = GenericShape { size, _ ->
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = min(cx, cy) * 0.96f
    if (r <= 0f || sides < 3) return@GenericShape
    val rot = Math.toRadians(rotationDeg.toDouble() - 90.0)
    val px = FloatArray(sides)
    val py = FloatArray(sides)
    for (i in 0 until sides) {
        val a = rot + 2.0 * PI * i / sides
        px[i] = cx + r * cos(a).toFloat()
        py[i] = cy + r * sin(a).toFloat()
    }
    for (i in 0 until sides) {
        val prev = (i - 1 + sides) % sides
        val next = (i + 1) % sides
        val ax = px[i] + (px[prev] - px[i]) * rounding
        val ay = py[i] + (py[prev] - py[i]) * rounding
        val bx = px[i] + (px[next] - px[i]) * rounding
        val by = py[i] + (py[next] - py[i]) * rounding
        if (i == 0) moveTo(ax, ay) else lineTo(ax, ay)
        quadraticBezierTo(px[i], py[i], bx, by)
    }
    close()
}

/** Spiky "burst" badge: [points] tips, valleys at [innerRatio] of the tip radius. */
private fun burstShape(points: Int, innerRatio: Float, rotationDeg: Float = 0f): Shape = GenericShape { size, _ ->
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = min(cx, cy) * 0.98f
    if (r <= 0f) return@GenericShape
    val rot = Math.toRadians(rotationDeg.toDouble() - 90.0)
    val n = points * 2
    for (i in 0 until n) {
        val rr = if (i % 2 == 0) r else r * innerRatio
        val a = rot + 2.0 * PI * i / n
        val x = cx + rr * cos(a).toFloat()
        val y = cy + rr * sin(a).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun ovalShape(rotationDeg: Float, minorRatio: Float): Shape = GenericShape { size, _ ->
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val a = min(cx, cy) * 0.98f
    val b = a * minorRatio
    val rot = Math.toRadians(rotationDeg.toDouble())
    val cr = cos(rot).toFloat()
    val sr = sin(rot).toFloat()
    val steps = 72
    for (i in 0..steps) {
        val t = (2.0 * PI * i / steps).toFloat()
        val ex = a * cos(t)
        val ey = b * sin(t)
        val x = cx + ex * cr - ey * sr
        val y = cy + ex * sr + ey * cr
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private val HeartBadgeShape: Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(0.5f * w, 0.90f * h)
    cubicTo(0.10f * w, 0.62f * h, 0.00f * w, 0.35f * h, 0.12f * w, 0.22f * h)
    cubicTo(0.24f * w, 0.08f * h, 0.43f * w, 0.10f * h, 0.50f * w, 0.28f * h)
    cubicTo(0.57f * w, 0.10f * h, 0.76f * w, 0.08f * h, 0.88f * w, 0.22f * h)
    cubicTo(1.00f * w, 0.35f * h, 0.90f * w, 0.62f * h, 0.50f * w, 0.90f * h)
    close()
}

private val PillBadgeShape: Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    addRoundRect(
        androidx.compose.ui.geometry.RoundRect(
            left = 0f, top = h * 0.2f, right = w, bottom = h * 0.8f,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.3f, h * 0.3f)
        )
    )
}

private val ExpressiveIconShapes: List<Shape> = listOf(
    superellipseShape(3.2f, rotate45 = false), // Squircle
    polarLobeShape(4f, 0.095f, (PI / 4.0).toFloat()), // 4-leaf clover
    polarLobeShape(6f, 0.080f, 0f), // 6-sided cookie
    polarLobeShape(7f, 0.075f, (-PI / 2.0).toFloat()), // 7-sided scallop
    polarLobeShape(8f, 0.088f, (PI / 8.0).toFloat()), // 8-petal flower
    superellipseShape(2.6f, rotate45 = true), // Soft gem / cushion
    polarLobeShape(5f, 0.060f, (-PI / 2.0).toFloat()), // Soft pentagon
    ExpressiveCookieShape, // 9-lobed cookie
    RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomStartPercent = 22, bottomEndPercent = 22), // Arch
    RoundedCornerShape(topStartPercent = 50, topEndPercent = 22, bottomStartPercent = 22, bottomEndPercent = 50), // Leaf
    polarLobeShape(12f, 0.060f, 0f), // 12-lobe sunny
    CircleShape, // Circle
    burstShape(12, 0.86f, 0f), // Spiky burst
    burstShape(9, 0.80f, 10f), // Wide burst
    roundedPolygonShape(3, 0.28f, 0f), // Soft triangle
    roundedPolygonShape(5, 0.26f, 0f), // Soft pentagon (rounded)
    HeartBadgeShape, // Heart
    ovalShape(-35f, 0.72f), // Tilted oval
    PillBadgeShape, // Pill
    RoundedCornerShape(percent = 30), // Rounded square
    polarLobeShape(10f, 0.070f, 0f), // 10-lobe cookie
    polarLobeShape(5f, 0.100f, (-PI / 2.0).toFloat()) // 5-petal bloom
)

@Composable
private fun rememberPermutedExpressiveShape(seed: Any?): Shape {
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

private val GroupTitleAcronyms = setOf(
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

@DslMarker
annotation class GroupedGlassDsl

@GroupedGlassDsl
interface GroupedGlassScope {
    /**
     * Adds a segment to the group. When [visible] is false, the item is omitted from the
     * visible segment count so neighbouring corners recalculate accurately.
     */
    fun segment(
        visible: Boolean = true,
        content: @Composable (SegmentPosition) -> Unit
    )
}

private class GroupedGlassScopeImpl : GroupedGlassScope {
    val entries = ArrayList<@Composable (SegmentPosition) -> Unit>()

    override fun segment(
        visible: Boolean,
        content: @Composable (SegmentPosition) -> Unit
    ) {
        if (visible) entries.add(content)
    }
}

/**
 * Translates [rawTitle] first (preserving exact JSON lookup keys) and converts all-caps ASCII
 * section headers into sentence case while keeping technical acronyms intact.
 */
internal fun formatGroupHeaderTitle(rawTitle: String, translated: String): String {
    val trimmed = translated.trim()
    if (trimmed.isEmpty()) return rawTitle
    val hasLetters = trimmed.any { it.isLetter() }
    val isAllCapsAscii = hasLetters && trimmed.all { !it.isLetter() || it in 'A'..'Z' }
    if (!isAllCapsAscii) return trimmed
    return trimmed.split(Regex("\\s+")).mapIndexed { index, word ->
        val clean = word.trim { !it.isLetterOrDigit() }
        when {
            clean in GroupTitleAcronyms -> word
            index == 0 -> word.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
            else -> word.lowercase(Locale.ROOT)
        }
    }.joinToString(" ")
}

/**
 * Material 3 Expressive section header with a vertical Viaura gradient pill indicator on the left
 * (matches Screenshot 2) and translated sentence-case title.
 */
@Composable
fun ExpressiveSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    isDark: Boolean = isAppInDarkTheme(),
    titleColor: Color = if (isDark) DarkTextPrimary else LightTextPrimary,
    bottomPadding: Dp = 8.dp
) {
    val lang = LocalAppLanguage.current
    val translated = I18n.t(lang, title)
    if (!LocalMaterial3Expressive.current) {
        val mutedColor = if (isDark) DarkTextSecondary else LightTextSecondary
        MaterialText(
            text = translated,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = mutedColor,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
                .fillMaxWidth()
                .padding(bottom = bottomPadding)
        )
        return
    }
    val displayTitle = remember(title, translated) {
        formatGroupHeaderTitle(title, translated)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, bottom = bottomPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .height(15.dp)
                .clip(CircleShape)
                .background(AccentGradient)
        )
        Spacer(Modifier.width(8.dp))
        MaterialText(
            text = displayTitle,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = titleColor,
            letterSpacing = 0.15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Material 3 Expressive scalloped/cookie icon badge used on list rows, headers, and panels.
 */
@Composable
fun ExpressiveIconBadge(
    icon: ImageVector? = null,
    @DrawableRes drawableRes: Int? = null,
    isDark: Boolean = isAppInDarkTheme(),
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    tint: Color = if (isDark) AccentSkyBlue else AccentSkyBlueStrong,
    containerColor: Color = if (isDark) AccentSkyBlue.copy(alpha = 0.18f) else AccentSkyBlueStrong.copy(alpha = 0.10f),
    selected: Boolean = false
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(expressiveIconShape(RoundedCornerShape(12.dp)))
            .then(
                if (selected) Modifier.background(AccentGradient)
                else Modifier.background(containerColor)
            ),
        contentAlignment = Alignment.Center
    ) {
        val resolvedTint = if (selected) Color.White else tint
        if (drawableRes != null) {
            StyledIcon(
                drawableRes = drawableRes,
                contentDescription = null,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize)
            )
        } else if (icon != null) {
            StyledIcon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Material 3 Expressive segmented group container.
 * Lays out visible children in a `Column` with [itemSpacing] (default 2dp) and provides each
 * child its [SegmentPosition] both via [GroupedGlassScope.segment] parameter and [LocalSegmentPosition].
 */
@Composable
fun GroupedGlassColumn(
    modifier: Modifier = Modifier,
    title: String? = null,
    isDark: Boolean = isAppInDarkTheme(),
    titleColor: Color = if (isDark) DarkTextPrimary else LightTextPrimary,
    itemSpacing: Dp = 2.dp,
    animateSizeChanges: Boolean = false,
    unifiedInOriginal: Boolean = true,
    originalCorner: Dp = 24.dp,
    originalShowDividers: Boolean = true,
    originalContentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    originalCardBg: Color? = null,
    originalBorderColor: Color? = null,
    content: GroupedGlassScope.() -> Unit
) {
    val scope = GroupedGlassScopeImpl().apply(content)
    val entries = scope.entries
    if (entries.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        if (!title.isNullOrBlank()) {
            ExpressiveSectionHeader(
                title = title,
                isDark = isDark,
                titleColor = titleColor
            )
        }

        val expressive = LocalMaterial3Expressive.current
        if (!expressive && unifiedInOriginal) {
            val transparency = LocalPanelTransparency.current
            val alphaFactor = ((transparency - 10f) / 90f).coerceIn(0f, 1f)
            val resolvedBg = originalCardBg ?: LocalOriginalCardBg.current ?: if (isDark) {
                if (alphaFactor >= 0.99f) Color(0xFF1E293B)
                else Color(0xFF1E293B).copy(alpha = (0.08f + 0.50f * alphaFactor).coerceIn(0.08f, 0.90f))
            } else {
                if (alphaFactor >= 0.99f) Color.White
                else Color.White.copy(alpha = (0.08f + 0.50f * alphaFactor).coerceIn(0.08f, 0.90f))
            }
            val resolvedBorder = originalBorderColor ?: LocalOriginalCardBorder.current
                ?: if (isDark) AccentSkyBlue.copy(alpha = 0.20f) else AccentSkyBlueStrong.copy(alpha = 0.18f)
            val containerShape = RoundedCornerShape(originalCorner)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(containerShape)
                    .background(resolvedBg)
                    .border(1.dp, resolvedBorder, containerShape)
                    .padding(originalContentPadding)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    CompositionLocalProvider(LocalInsideOriginalUnifiedGroup provides true) {
                        entries.forEachIndexed { index, itemContent ->
                            if (index > 0) {
                                Spacer(modifier = Modifier.height(10.dp))
                                if (originalShowDividers) {
                                    HorizontalDivider(color = resolvedBorder)
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                            }
                            itemContent(SegmentPosition.Single)
                        }
                    }
                }
            }
            return
        }

        val columnModifier = if (animateSizeChanges) {
            Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f))
        } else {
            Modifier.fillMaxWidth()
        }

        Column(
            modifier = columnModifier,
            verticalArrangement = Arrangement.spacedBy(if (expressive) itemSpacing else itemSpacing.coerceAtLeast(10.dp))
        ) {
            val count = entries.size
            val groupSeed = (currentCompositeKeyHash and 0x7FFFFFFF)
            entries.forEachIndexed { index, itemContent ->
                val position = if (expressive) segmentPositionFor(index, count) else SegmentPosition.Single
                CompositionLocalProvider(
                    LocalSegmentPosition provides position,
                    LocalExpressiveGroupSlot provides (groupSeed + index)
                ) {
                    itemContent(position)
                }
            }
        }
    }
}

/**
 * Single segment inside a [GroupedGlassColumn] (or standalone with an explicit [position]).
 * Preserves Liquid Glass (and 3D Liquid Glass) via [Modifier.liquidGlassOr] while falling back
 * cleanly to [offFill] / [offBorderColor] or [LiquidGlassDefaults] when Liquid Glass is OFF.
 */
@Composable
fun GlassSegment(
    position: SegmentPosition = LocalSegmentPosition.current,
    isDark: Boolean = isAppInDarkTheme(),
    transparency: Float = LocalPanelTransparency.current,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    isSelected: Boolean = false,
    selectedFill: Color? = null,
    selectedBorderColor: Color? = null,
    offFill: Color? = null,
    offBorderColor: Color? = null,
    outerCorner: Dp = 24.dp,
    innerCorner: Dp = 6.dp,
    originalCorner: Dp = outerCorner.coerceAtMost(24.dp),
    elevation: Dp = 0.dp,
    backdropBlur: Boolean = false,
    animateCorners: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val expressive = LocalMaterial3Expressive.current
    val insideUnifiedOriginal = !expressive && LocalInsideOriginalUnifiedGroup.current
    if (insideUnifiedOriginal) {
        val interactionSource = remember { MutableInteractionSource() }
        val clickMod = if (onClick != null) {
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    onClick = onClick
                )
        } else Modifier
        Column(
            modifier = modifier
                .fillMaxWidth()
                .then(clickMod),
            content = content
        )
        return
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val effectivePressed = animateCorners && onClick != null && enabled && isPressed
    val shape = if (animateCorners && onClick != null && enabled) {
        rememberAnimatedSegmentShape(
            position = position,
            pressed = effectivePressed,
            outer = outerCorner,
            inner = innerCorner,
            originalCorner = originalCorner
        )
    } else {
        rememberSegmentShape(
            position = position,
            outer = outerCorner,
            inner = innerCorner,
            originalCorner = originalCorner
        )
    }

    val alphaRatio = (transparency / 100f).coerceIn(0.10f, 1.0f)
    val resolvedFill = when {
        isSelected && selectedFill != null -> selectedFill
        isSelected -> if (isDark) AccentSkyBlue.copy(alpha = 0.22f) else AccentSkyBlueStrong.copy(alpha = 0.13f)
        offFill != null -> offFill
        else -> LiquidGlassDefaults.getDynamicGlassFill(isDark, transparency)
    }
    val resolvedOffBorderBrush = if (isDark) LiquidGlassDefaults.DarkGlassBorderBrush else LiquidGlassDefaults.LightGlassBorderBrush
    val resolvedSelectedBorder = selectedBorderColor ?: if (isDark) AccentSkyBlue else AccentSkyBlueStrong

    val surfaceModifier = when {
        !expressive && !isSelected && offFill != null -> {
            // Classic Original card surface without extra specular rim
            val origBorder = offBorderColor ?: if (isDark) AccentSkyBlue.copy(alpha = 0.20f) else AccentSkyBlueStrong.copy(alpha = 0.18f)
            Modifier
                .clip(shape)
                .background(resolvedFill)
                .border(1.dp, origBorder, shape)
        }
        isSelected -> {
            Modifier
                .clip(shape)
                .background(resolvedFill)
                .then(if (expressive && LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark), shape) else Modifier)
                .border(1.5.dp, resolvedSelectedBorder, shape)
        }
        else -> {
            Modifier.liquidGlassOr(shape, isDark, transparency, elevation = elevation, backdropBlur = backdropBlur) {
                this
                    .then(
                        if (elevation > 0.dp && alphaRatio > 0.35f) {
                            Modifier.shadow(
                                elevation = elevation * alphaRatio,
                                shape = shape,
                                ambientColor = Color.Black.copy(alpha = 0.20f * alphaRatio),
                                spotColor = Color.Black.copy(alpha = 0.30f * alphaRatio)
                            )
                        } else Modifier
                    )
                    .clip(shape)
                    .background(resolvedFill)
                    .then(
                        if (offBorderColor != null) {
                            Modifier.border(1.dp, offBorderColor, shape)
                        } else {
                            Modifier.border(1.2.dp, resolvedOffBorderBrush, shape)
                        }
                    )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .then(surfaceModifier)
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        onClick = onClick
                    )
                } else Modifier
            )
            .padding(contentPadding)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * Convenience single-card wrapper with Material 3 Expressive 24dp corners + Liquid Glass support.
 */
@Composable
fun GlassSectionCard(
    isDark: Boolean = isAppInDarkTheme(),
    transparency: Float = LocalPanelTransparency.current,
    modifier: Modifier = Modifier,
    offFill: Color? = null,
    offBorderColor: Color? = null,
    originalCorner: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    GlassSegment(
        position = SegmentPosition.Single,
        isDark = isDark,
        transparency = transparency,
        modifier = modifier,
        offFill = offFill,
        offBorderColor = offBorderColor,
        originalCorner = originalCorner,
        animateCorners = false,
        contentPadding = contentPadding,
        content = content
    )
}

/**
 * Scrollable Material 3 Expressive connected tab strip (Screenshot 5):
 * - Outer ends are rounded pills (24dp)
 * - Unselected inner corners are tight rectangles (5dp)
 * - Selected tab expands its inner corners to 12dp and uses Viaura's [AccentGradient]
 */
@Composable
fun <T> ExpressiveConnectedScrollableTabRow(
    items: List<T>,
    selectedItem: T,
    itemKey: (T) -> Any,
    label: (T) -> String,
    isDark: Boolean,
    borderColor: Color,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
    itemSpacing: Dp = 4.dp,
    icon: (@Composable (T, Boolean) -> Unit)? = null,
    itemTestTag: ((T) -> String)? = null,
    onSelect: (T) -> Unit
) {
    val listState = rememberLazyListState()
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val idleBg = if (isDark) Color(0x24FFFFFF) else Color(0x12000000)

    LaunchedEffect(selectedItem, items.size) {
        val index = items.indexOf(selectedItem)
        if (index >= 0) {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == index }
            val fullyVisible = item != null &&
                item.offset >= info.viewportStartOffset &&
                item.offset + item.size <= info.viewportEndOffset
            if (!fullyVisible) listState.animateScrollToItem((index - 1).coerceAtLeast(0))
        }
    }

    val effectiveSpacing = if (LocalMaterial3Expressive.current) itemSpacing else itemSpacing.coerceAtLeast(8.dp)
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(effectiveSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(items, key = { _, item -> itemKey(item) }) { index, item ->
            val isSelected = item == selectedItem
            val shape = rememberAnimatedConnectedTabShape(
                index = index,
                count = items.size,
                isSelected = isSelected
            )
            val baseMod = if (itemTestTag != null) Modifier.testTag(itemTestTag(item)) else Modifier
            Row(
                modifier = baseMod
                    .defaultMinSize(minHeight = 40.dp)
                    .then(
                        if (isSelected) {
                            Modifier
                                .clip(shape)
                                .background(AccentGradient)
                                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark), shape) else Modifier)
                                .liquidGlassEdge(shape, isDark)
                        } else {
                            Modifier.liquidGlassOr(shape, isDark, elevation = 0.dp, backdropBlur = false) {
                                clip(shape).background(idleBg).border(1.dp, borderColor, shape)
                            }
                        }
                    )
                    .clip(shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = LocalIndication.current,
                        onClick = { onSelect(item) }
                    )
                    .padding(horizontal = 15.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    icon(item, isSelected)
                    Spacer(modifier = Modifier.width(7.dp))
                }
                MaterialText(
                    text = label(item),
                    fontSize = 13.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isSelected) Color.White else primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Equal-width Material 3 Expressive connected segmented tab bar (Screenshot 5):
 * ideal for 2–4 options like Theme Mode (Light/Dark/System), Appearance Sub-tabs, Update Channel, etc.
 */
@Composable
fun <T> ExpressiveConnectedTabBar(
    items: List<T>,
    selectedItem: T,
    label: (T) -> String,
    isDark: Boolean,
    borderColor: Color,
    modifier: Modifier = Modifier,
    itemSpacing: Dp = 4.dp,
    idleBg: Color = if (isDark) Color(0x24FFFFFF) else Color(0x12000000),
    icon: (@Composable (T, Boolean) -> Unit)? = null,
    itemTestTag: ((T) -> String)? = null,
    onLongOrDoubleTap: ((T) -> Unit)? = null,
    onSelect: (T) -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val expressive = LocalMaterial3Expressive.current
    if (!expressive) {
        val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
        val outerShape = RoundedCornerShape(22.dp)
        val innerShape = RoundedCornerShape(18.dp)
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(outerShape)
                .background(idleBg)
                .border(1.dp, borderColor, outerShape)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val isSelected = item == selectedItem
                val tagMod = if (itemTestTag != null) Modifier.testTag(itemTestTag(item)) else Modifier
                Box(
                    modifier = tagMod
                        .weight(1f)
                        .clip(innerShape)
                        .then(
                            if (isSelected) Modifier.background(AccentGradient)
                            else Modifier
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = LocalIndication.current,
                            onClick = { onSelect(item) }
                        )
                        .padding(horizontal = 10.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (icon != null) {
                            icon(item, isSelected)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        MaterialText(
                            text = label(item),
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.White else secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        return
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(itemSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, item ->
            val isSelected = item == selectedItem
            val shape = rememberAnimatedConnectedTabShape(
                index = index,
                count = items.size,
                isSelected = isSelected
            )
            val tagMod = if (itemTestTag != null) Modifier.testTag(itemTestTag(item)) else Modifier
            Box(
                modifier = tagMod
                    .weight(1f)
                    .defaultMinSize(minHeight = 42.dp)
                    .then(
                        if (isSelected) {
                            Modifier
                                .clip(shape)
                                .background(AccentGradient)
                                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark), shape) else Modifier)
                                .liquidGlassEdge(shape, isDark)
                        } else {
                            Modifier.liquidGlassOr(shape, isDark, elevation = 0.dp, backdropBlur = false) {
                                clip(shape).background(idleBg).border(1.dp, borderColor, shape)
                            }
                        }
                    )
                    .clip(shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = LocalIndication.current,
                        onClick = { onSelect(item) }
                    )
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (icon != null) {
                        icon(item, isSelected)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    MaterialText(
                        text = label(item),
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) Color.White else primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Convenience overload for components toggling between Viaura Liquid Glass and an M3 fallback
 * surface + border without wrapping every call site in a trailing lambda.
 */
@Composable
fun Modifier.liquidGlassOr(
    enabled: Boolean,
    shape: Shape,
    fallbackBg: Color,
    fallbackBorder: BorderStroke? = null,
    borderColor: Color? = null,
    isDark: Boolean = isAppInDarkTheme(),
    transparency: Float = LocalPanelTransparency.current,
    elevation: Dp = 6.dp,
    backdropBlur: Boolean = false,
    expressiveOnly: Boolean = true
): Modifier {
    return if (enabled && (!expressiveOnly || LocalMaterial3Expressive.current)) {
        this.liquidGlass(
            shape = shape,
            isDark = isDark,
            transparency = transparency,
            elevation = elevation,
            backdropBlur = backdropBlur
        )
    } else {
        this
            .clip(shape)
            .background(fallbackBg)
            .then(
                when {
                    fallbackBorder != null -> Modifier.border(fallbackBorder, shape)
                    borderColor != null -> Modifier.border(1.dp, borderColor, shape)
                    else -> Modifier
                }
            )
    }
}
