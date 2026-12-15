package com.example.ui.components

import com.example.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.key
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.state.AppLanguage
import com.example.ui.theme.AccentGradient
import com.example.ui.components.ExpressiveConnectedScrollableTabRow
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.expressiveIconShape
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.liquidGlassEdge
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.liquidGlassSheenBrush

/**
 * Settings sheet drag handle, search/action header bar, scrollable category tab strip, and animated page title panel.
 * Feature: Settings. Entry point: SettingsSheet (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun SettingsSheetHandle(modifier: Modifier, isDark: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .then(modifier),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(if (isDark) Color(0x80FFFFFF) else Color(0x99475569))
        )
    }
}

/** Sheet header: settings icon + title on the left, gradient "Done" button on the right. */
@Composable
internal fun SettingsSheetHeader(
    title: String,
    doneLabel: String,
    textColor: Color,
    isDark: Boolean,
    borderColor: Color,
    onSearch: () -> Unit,
    onDone: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // same sliding gradient + shine as the app icon; turns once when the dashboard opens and on every tap
        var iconSpinKey by remember { mutableIntStateOf(0) }
        SettingsShineSpinIcon(
            spinKey = iconSpinKey,
            iconSize = 30.dp,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { iconSpinKey++ }
            )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            letterSpacing = (-0.3).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(8.dp))
        // search button (in front of Done): opens the settings search over all tabs
        val searchShape = CircleShape
        Box(
            modifier = Modifier
                .size(30.dp)
                .testTag("settings_search_button")
                .liquidGlassOr(searchShape, isDark, elevation = 0.dp, backdropBlur = false) {
                    clip(searchShape)
                        .background(if (isDark) Color(0x26FFFFFF) else Color(0x14000000))
                        .border(1.dp, borderColor, searchShape)
                }
                .bounceClick(onClick = onSearch),
            contentAlignment = Alignment.Center
        ) {
            StyledIcon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search settings",
                tint = textColor,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .testTag("settings_done_button")
                .clip(RoundedCornerShape(50))
                .background(AccentGradient)
                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
                .bounceClick(onClick = onDone)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = doneLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

/** Horizontally scrollable settings section tabs: classic pill strip in Original, connected strip in Material 3. */
@Composable
internal fun SettingsTabRow(
    selected: SettingsCategoryTab,
    lang: AppLanguage,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onSelect: (SettingsCategoryTab) -> Unit
) {
    val tabs = SettingsCategoryTab.entries.filter { it != SettingsCategoryTab.LIQUID_GLASS }
    if (LocalMaterial3Expressive.current) {
        ExpressiveConnectedScrollableTabRow(
            items = tabs,
            selectedItem = selected,
            itemKey = { it.name },
            label = { it.getTitle(lang) },
            isDark = isDark,
            borderColor = borderColor,
            contentPadding = PaddingValues(horizontal = 20.dp),
            itemSpacing = 4.dp,
            icon = { tab, isSelected ->
                StyledIcon(
                    drawableRes = tab.viauraIconRes,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else secondaryText,
                    modifier = Modifier.size(18.dp)
                )
            },
            itemTestTag = { "settings_tab_${it.name}" },
            onSelect = onSelect
        )
    } else {
        val listState = rememberLazyListState()
        LaunchedEffect(selected) {
            val index = tabs.indexOf(selected)
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == index }
            val fullyVisible = item != null &&
                item.offset >= info.viewportStartOffset &&
                item.offset + item.size <= info.viewportEndOffset
            if (!fullyVisible) listState.animateScrollToItem((index - 1).coerceAtLeast(0))
        }
        val idleBg = if (isDark) Color(0x26FFFFFF) else Color(0x14000000)
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(tabs, key = { it.name }) { tab ->
                val isSelected = tab == selected
                val shape = RoundedCornerShape(50)
                Row(
                    modifier = Modifier
                        .testTag("settings_tab_${tab.name}")
                        .then(
                            if (isSelected) {
                                Modifier
                                    .clip(shape)
                                    .background(AccentGradient)
                                    .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
                                    .liquidGlassEdge(shape, isDark)
                            } else {
                                Modifier.liquidGlassOr(shape, isDark, elevation = 0.dp, backdropBlur = false) {
                                    clip(shape).background(idleBg).border(1.dp, borderColor, shape)
                                }
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(tab) }
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StyledIcon(
                        drawableRes = tab.viauraIconRes,
                        contentDescription = null,
                        tint = if (isSelected) Color.White else secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tab.getTitle(lang),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) Color.White else primaryText,
                        maxLines = 1
                    )
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(1.5.dp)
            .background(borderColor)
    )
}


/** Gradient title panel at the top of every settings tab (rounded corners, tab icon in a glass badge). */
@Composable
internal fun SettingsPageTitlePanel(tab: SettingsCategoryTab, lang: AppLanguage, isDark: Boolean) {
    val expressive = LocalMaterial3Expressive.current
    val shape = RoundedCornerShape(if (expressive) 24.dp else 18.dp)
    val title = if (tab == SettingsCategoryTab.APPEARANCE) {
        if (lang == AppLanguage.HINDI) "दिखावट और थीम" else "Appearance & Themes"
    } else {
        tab.getTitle(lang)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AccentGradient)
            .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
            .liquidGlassEdge(shape, isDark)
            .padding(horizontal = 14.dp, vertical = if (expressive) 11.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = if (expressive) {
                Modifier
                    .size(34.dp)
                    .clip(expressiveIconShape(CircleShape))
                    .background(Color.White.copy(alpha = 0.24f))
            } else {
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f))
                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
            },
            contentAlignment = Alignment.Center
        ) {
            StyledIcon(
                drawableRes = tab.viauraIconRes,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
