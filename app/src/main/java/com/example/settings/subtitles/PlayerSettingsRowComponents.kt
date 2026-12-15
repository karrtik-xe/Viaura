package com.example.ui.components

import com.example.ui.theme.Neutral
import com.example.ui.theme.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.runtime.key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentPink
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.screens.LocalGlassBlurTransparency
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.DpOffset
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.liquidGlassEdge
import com.example.ui.components.liquidGlassSheenBrush

/**
 * Reusable settings UI building blocks: PlayerSettingsCategory, PlayerSwitchRow, PlayerChoiceRow, PlayerSliderRow, PlayerTextRow, and PlayerActionRow.
 * Feature: Settings. Entry point: SettingsDashboardSheet (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun PlayerSettingsCategory(
    title: String,
    cardBg: Color,
    borderColor: Color,
    secondaryText: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = com.example.ui.theme.isAppInDarkTheme()
    val expressive = LocalMaterial3Expressive.current
    Column(
        modifier = Modifier.fillMaxWidth().settingsAnchor(title)
    ) {
        ExpressiveSectionHeader(title = title, isDark = isDark)
        GlassSectionCard(
            isDark = isDark,
            offFill = cardBg,
            offBorderColor = borderColor,
            originalCorner = 20.dp,
            contentPadding = if (expressive) PaddingValues(horizontal = 18.dp, vertical = 16.dp) else PaddingValues(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun PlayerSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    primaryText: Color = DarkTextPrimary,
    secondaryText: Color = DarkTextSecondary,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsAnchor(title)
            .then(if (!enabled) Modifier.alpha(0.45f) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = primaryText
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 12.sp,
                color = secondaryText,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        ViauraSwitch(
            checked = checked && enabled,
            onCheckedChange = if (enabled) onChange else { _ -> },
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AccentSkyBlue
            )
        )
    }
}

@Composable
internal fun PlayerChoiceRow(
    title: String,
    description: String,
    value: String,
    options: List<Pair<String, String>>,
    isDark: Boolean,
    primaryText: Color = DarkTextPrimary,
    secondaryText: Color = DarkTextSecondary,
    borderColor: Color = DarkGlassBorder,
    alphaFactor: Float,
    searchable: Boolean = false,
    onChange: (String) -> Unit
) {
    var expanded by remember(value) { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == value }?.second ?: value

    // Searchable menus (Language): the menu opens only in the space BELOW the touched pill, with a search box on top
    var anchorBottomPx by remember { mutableFloatStateOf(0f) }
    var searchQuery by remember(expanded) { mutableStateOf("") }
    val menuDensity = LocalDensity.current
    val windowHeightPx = LocalView.current.rootView.height
    val navBottomPx = WindowInsets.navigationBars.getBottom(menuDensity)
    val menuMaxHeight = with(menuDensity) {
        // 48dp = the vertical margin Compose keeps around a dropdown; 8dp = small breathing room
        val below = windowHeightPx - anchorBottomPx - navBottomPx - 56.dp.toPx()
        below.toDp().coerceAtLeast(200.dp)
    }

    // Obtain dynamic transparency from slider (10% to 100%)
    val currentGlassTrans = LocalGlassBlurTransparency.current
    val effectiveFactor = if (alphaFactor != 1.0f) {
        alphaFactor.coerceIn(0.10f, 1.0f)
    } else {
        (currentGlassTrans / 100f).coerceIn(0.10f, 1.0f)
    }

    // Dynamic glass opacity smoothly interpolates across slider (10% to 100%)
    // Uses high baseline opacity (86% to 99%) so background controls/text do not show through unevenly,
    // while providing genuine frosted glass translucency and seamlessly reacting to the UI Glass Blur & Opacity slider.
    val dropdownBg = glassPanelColor(isDark, LocalPanelTransparency.current)

    val dropdownBorder = if (isDark) {
        AccentSkyBlue.copy(alpha = (0.35f + 0.35f * effectiveFactor).coerceIn(0.35f, 0.70f))
    } else {
        AccentSkyBlueStrong.copy(alpha = (0.30f + 0.35f * effectiveFactor).coerceIn(0.30f, 0.65f))
    }

    val unselectedTextColor = if (isDark) Neutral.F8FAFC else Neutral.D0F172A
    val accentColor = if (isDark) AccentSkyBlue else AccentSkyBlueStrong
    val selectedItemBg = if (isDark) {
        AccentSkyBlue.copy(alpha = 0.20f).copy(alpha = (0.22f + 0.20f * effectiveFactor).coerceIn(0.22f, 0.45f))
    } else {
        AccentSkyBlueStrong.copy(alpha = (0.12f + 0.14f * effectiveFactor).coerceIn(0.12f, 0.26f))
    }

    val menuShape = RoundedCornerShape(16.dp)

    // The menu opens inside the settings card: its right edge sits on the right edge of the pill and it grows to the left only,
    // never wider than the card itself; thin, and glass like the other panels while Liquid Glass is on.
    val glassOn = LocalLiquidGlass.current
    val rowDensity = LocalDensity.current
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    var pillWidthPx by remember { mutableFloatStateOf(0f) }
    val menuWidth = with(rowDensity) { minOf(if (searchable) 210.dp else 172.dp, rowWidthPx.toDp().coerceAtLeast(120.dp)) }
    val menuOffset = DpOffset(with(rowDensity) { pillWidthPx.toDp() } - menuWidth, 0.dp)

    Row(
        modifier = Modifier.fillMaxWidth().settingsAnchor(title).onSizeChanged { rowWidthPx = it.width.toFloat() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = primaryText
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 12.sp,
                color = secondaryText,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.onGloballyPositioned { anchorBottomPx = it.boundsInWindow().bottom }.onSizeChanged { pillWidthPx = it.width.toFloat() }) {
            val pillAccent = accentColor
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (expanded) {
                    if (isDark) AccentSkyBlue.copy(alpha = 0.20f) else AccentSkyBlueStrong.copy(alpha = 0.13f)
                } else if (isDark) {
                    Neutral.D1E293B.copy(alpha = (0.20f + 0.60f * effectiveFactor).coerceIn(0.15f, 0.85f))
                } else {
                    AccentSkyBlueStrong.copy(alpha = (0.07f + 0.15f * effectiveFactor).coerceIn(0.07f, 0.22f))
                },
                border = if (expanded) {
                    BorderStroke(1.2.dp, pillAccent)
                } else {
                    BorderStroke(1.dp, borderColor.copy(alpha = (0.35f + 0.55f * effectiveFactor).coerceIn(0.35f, 0.90f)))
                },
                onClick = { expanded = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = selectedLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = pillAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 130.dp)
                    )
                    StyledIcon(
                        imageVector = Icons.Outlined.ArrowDropDown,
                        contentDescription = null,
                        tint = pillAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = menuShape,
                offset = menuOffset,
                containerColor = dropdownBg,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = if (glassOn) null else BorderStroke(1.2.dp, dropdownBorder),
                modifier = Modifier
                    .width(menuWidth)
                    .clip(menuShape)
                    .then(if (glassOn) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
                    .liquidGlassEdge(menuShape, isDark)
            ) {
                val renderOption: @Composable (String, String) -> Unit = { key, label ->
                    val isSelected = key == value
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) selectedItemBg else Color.Transparent
                            )
                            .clickable {
                                expanded = false
                                onChange(key)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) accentColor else unselectedTextColor,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            StyledIcon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (!searchable) {
                    options.forEach { (key, label) -> renderOption(key, label) }
                } else {
                    val q = searchQuery.trim()
                    val filtered = if (q.isEmpty()) options else options.filter {
                        it.second.contains(q, ignoreCase = true) || it.first.equals(q, ignoreCase = true)
                    }
                    val listScroll = rememberScrollState()
                    val listMaxHeight = (menuMaxHeight - 58.dp).coerceAtLeast(120.dp)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Search box pinned above the list; the list fades out underneath it while it scrolls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accentColor.copy(alpha = if (isDark) 0.14f else 0.09f))
                                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) {
                                    Text(text = "Search", fontSize = 13.5.sp, color = unselectedTextColor.copy(alpha = 0.55f))
                                }
                                androidx.compose.foundation.text.BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        fontSize = 13.5.sp,
                                        color = unselectedTextColor,
                                        fontFamily = LocalAppFontFamily.current
                                    ),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(accentColor),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .clickable { searchQuery = "" }
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = listMaxHeight)
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    // the more the list is scrolled, the softer the part that slides under the search box
                                    val fadePx = 30.dp.toPx() * (listScroll.value / 36f).coerceIn(0f, 1f)
                                    if (fadePx > 0.5f) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startY = 0f,
                                                endY = fadePx
                                            ),
                                            size = androidx.compose.ui.geometry.Size(size.width, fadePx),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                }
                                .verticalScroll(listScroll)
                        ) {
                            if (filtered.isEmpty()) {
                                Text(
                                    text = "No results",
                                    fontSize = 13.sp,
                                    color = unselectedTextColor.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                                )
                            } else {
                                filtered.forEach { (key, label) -> renderOption(key, label) }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerSliderRow(
    title: String,
    description: String,
    value: Int,
    min: Int,
    max: Int,
    unit: String = "",
    presets: List<Int>? = null,
    isDark: Boolean,
    primaryText: Color = DarkTextPrimary,
    secondaryText: Color = DarkTextSecondary,
    onChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().settingsAnchor(title)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryText
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    fontSize = 12.sp,
                    color = secondaryText,
                    lineHeight = 16.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentGradient)
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$value$unit",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        if (!presets.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                presets.forEach { preset ->
                    val isSelected = preset == value
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) AccentSkyBlue else if (isDark) Neutral.D1E293B else AccentSkyBlueStrong.copy(alpha = 0.10f),
                        modifier = Modifier.clickable { onChange(preset) }
                    ) {
                        Text(
                            text = "$preset$unit",
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.White else primaryText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        ViauraSlider(
            value = value.toFloat().coerceIn(min.toFloat(), max.toFloat()),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = min.toFloat()..max.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = AccentPink,
                activeTrackColor = AccentSkyBlue,
                inactiveTrackColor = if (isDark) AccentSkyBlue.copy(alpha = 0.22f) else AccentSkyBlue.copy(alpha = 0.15f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun PlayerTextRow(
    title: String,
    description: String,
    value: String,
    placeholder: String = "",
    primaryText: Color = DarkTextPrimary,
    secondaryText: Color = DarkTextSecondary,
    borderColor: Color = DarkGlassBorder,
    alphaFactor: Float = 1.0f,
    onChange: (String) -> Unit
) {
    var text by remember(value) { mutableStateOf(value) }
    val isDark = primaryText == DarkTextPrimary
    val textFieldContainerColor = if (isDark) {
        Neutral.D0F172A.copy(alpha = (0.25f + 0.45f * alphaFactor).coerceIn(0.15f, 0.85f))
    } else {
        Neutral.FFFFFF.copy(alpha = (0.30f + 0.50f * alphaFactor).coerceIn(0.20f, 0.85f))
    }

    Column(
        modifier = Modifier.fillMaxWidth().settingsAnchor(title)
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = primaryText
        )
        if (description.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 12.sp,
                color = secondaryText,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                onChange(it)
            },
            label = {
                Text(
                    text = title,
                    fontFamily = com.example.ui.theme.LocalAppFontFamily.current
                )
            },
            placeholder = if (placeholder.isNotBlank()) {
                {
                    Text(
                        placeholder,
                        fontSize = 13.sp,
                        fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                        color = secondaryText.copy(alpha = 0.6f)
                    )
                }
            } else null,
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                fontSize = 14.sp,
                color = primaryText
            ),
            singleLine = true,
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentSkyBlue,
                unfocusedBorderColor = borderColor,
                focusedLabelColor = AccentSkyBlue,
                unfocusedLabelColor = secondaryText,
                focusedTextColor = primaryText,
                unfocusedTextColor = primaryText,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                cursorColor = AccentSkyBlue
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun PlayerActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    icon: ImageVector,
    enabled: Boolean = true,
    primaryText: Color = DarkTextPrimary,
    secondaryText: Color = DarkTextSecondary,
    borderColor: Color = DarkGlassBorder,
    onClick: () -> Unit
) {
    PlayerActionRow(
        title = title,
        subtitle = subtitle,
        actionLabel = actionLabel,
        iconContent = {
            StyledIcon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) AccentSkyBlue else secondaryText,
                modifier = Modifier.size(16.dp)
            )
        },
        enabled = enabled,
        primaryText = primaryText,
        secondaryText = secondaryText,
        borderColor = borderColor,
        onClick = onClick
    )
}

@Composable
internal fun PlayerActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    icon: Int,
    enabled: Boolean = true,
    primaryText: Color = DarkTextPrimary,
    secondaryText: Color = DarkTextSecondary,
    borderColor: Color = DarkGlassBorder,
    onClick: () -> Unit
) {
    PlayerActionRow(
        title = title,
        subtitle = subtitle,
        actionLabel = actionLabel,
        iconContent = {
            StyledIcon(
                drawableRes = icon,
                contentDescription = null,
                tint = if (enabled) AccentSkyBlue else secondaryText,
                modifier = Modifier.size(16.dp)
            )
        },
        enabled = enabled,
        primaryText = primaryText,
        secondaryText = secondaryText,
        borderColor = borderColor,
        onClick = onClick
    )
}

@Composable
internal fun PlayerActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    iconContent: @Composable () -> Unit,
    enabled: Boolean = true,
    primaryText: Color = DarkTextPrimary,
    secondaryText: Color = DarkTextSecondary,
    borderColor: Color = DarkGlassBorder,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsAnchor(title)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) primaryText else secondaryText
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = secondaryText,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (enabled) AccentSkyBlue.copy(alpha = 0.15f) else Color.Transparent,
            border = BorderStroke(1.dp, if (enabled) AccentSkyBlue.copy(alpha = 0.35f) else borderColor),
            onClick = onClick,
            enabled = enabled
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                iconContent()
                Text(
                    text = actionLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) AccentSkyBlue else secondaryText
                )
            }
        }
    }
}
