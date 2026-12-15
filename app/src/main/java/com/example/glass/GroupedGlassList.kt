package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
