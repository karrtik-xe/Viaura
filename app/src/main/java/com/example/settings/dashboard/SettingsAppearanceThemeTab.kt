package com.example.ui.components

import com.example.R
import com.example.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.runtime.key
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.SliderDefaults
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.state.AppThemeVariant
import com.example.ui.state.ThemeMode
import com.example.ui.state.AppUiStyle
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentPink
import com.example.ui.state.AppStrings

/**
 * Appearance tab part 1: app theme palette swatches, custom theme editor, AMOLED black, UI scaling, blur transparency, language, library view, and watched threshold.
 * Feature: Settings Dashboard. Entry point: SettingsSheet (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun ColumnScope.SettingsAppearanceThemeSection(host: SettingsSheetHostState) {
                        SettingsChunk {

                        Spacer(modifier = Modifier.height(16.dp))

                        // SECTION 1: APP THEME PALETTES
                        ExpressiveSectionHeader(title = "APP THEME", isDark = host.isDark)

                        var editingThemeId by remember { mutableStateOf<String?>(null) }
                        // Editor only belongs to the selected theme; close it when another theme gets selected.
                        LaunchedEffect(host.uiState.appTheme) {
                            if (editingThemeId != null && editingThemeId != host.uiState.appTheme.id) editingThemeId = null
                        }

                        // One row of small home-screen previews: the first is the user's own Dynamic gradient (double tap = edit its
                        // colours), then 5 ready-made gradients. Tap any of them to apply it.
                        run {
                            val presetTheme = AppThemeVariant.DYNAMIC
                            val themePrefs = LocalContext.current.getSharedPreferences("viaura_theme_preview", android.content.Context.MODE_PRIVATE)
                            fun loadOwn(): List<Long> = themePrefs.getString("own_gradient", null)
                                ?.split(",")?.mapNotNull { it.trim().toLongOrNull() }?.takeIf { it.size in 2..3 }
                                ?: presetTheme.gradientHex
                            var ownGradient by remember { mutableStateOf(loadOwn()) }
                            val applied = host.uiState.customThemeGradients[presetTheme.id] ?: presetTheme.gradientHex
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ThemePresetPreview(
                                    colors = ownGradient.map { Color(it) },
                                    isDark = host.isDark,
                                    isSelected = ownGradient == applied,
                                    borderColor = host.borderColor,
                                    onClick = {
                                        host.onAppThemeChange(presetTheme)
                                        host.onCustomThemeGradientChange(presetTheme.id, ownGradient)
                                    },
                                    onDoubleTap = {
                                        host.onAppThemeChange(presetTheme)
                                        host.onCustomThemeGradientChange(presetTheme.id, ownGradient)
                                        editingThemeId = presetTheme.id
                                    },
                                    modifier = Modifier.width(104.dp)
                                )
                                ThemeGradientPresets.forEach { preset ->
                                    ThemePresetPreview(
                                        colors = preset.map { Color(it) },
                                        isDark = host.isDark,
                                        isSelected = preset == applied && preset != ownGradient,
                                        borderColor = host.borderColor,
                                        onClick = {
                                            host.onAppThemeChange(presetTheme)
                                            host.onCustomThemeGradientChange(presetTheme.id, preset)
                                        },
                                        modifier = Modifier.width(104.dp)
                                    )
                                }
                            }

                            // Gradient editor: appears right under the previews (double tap on the first one).
                            AnimatedVisibility(visible = editingThemeId != null) {
                                Column {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    ThemeGradientEditorPanel(
                                        theme = presetTheme,
                                        currentHex = ownGradient,
                                        cardBg = host.cardBg,
                                        borderColor = host.borderColor,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onCancel = { editingThemeId = null },
                                        onDone = { colors ->
                                            if (colors == null) {
                                                // reset to the default Sky Blue -> Pink
                                                ownGradient = presetTheme.gradientHex
                                                themePrefs.edit().remove("own_gradient").apply()
                                            } else {
                                                ownGradient = colors
                                                themePrefs.edit().putString("own_gradient", colors.joinToString(",")).apply()
                                            }
                                            host.onAppThemeChange(presetTheme)
                                            host.onCustomThemeGradientChange(presetTheme.id, colors)
                                            editingThemeId = null
                                        }
                                    )
                                }
                            }
                        }

                        } // end SettingsChunk
                        SettingsChunk {
                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION 1.1: THEME MODE & TYPOGRAPHY
                        ExpressiveSectionHeader(title = AppStrings.getSectionAppearance(host.lang), isDark = host.isDark)

                        var showSystemTonePicker by remember { mutableStateOf(false) }
                        val modes = listOf(
                            Triple(ThemeMode.LIGHT, AppStrings.getLightMode(host.lang), R.drawable.viaura_sun),
                            Triple(ThemeMode.DARK, AppStrings.getDarkMode(host.lang), R.drawable.viaura_moon),
                            Triple(ThemeMode.SYSTEM, "System", R.drawable.viaura_device)
                        )
                        if (!LocalMaterial3Expressive.current) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(host.segmentedBg)
                                    .border(1.dp, host.borderColor, RoundedCornerShape(22.dp))
                                    .padding(4.dp)
                            ) {
                                modes.forEach { (mode, label, icon) ->
                                    val isSelected = host.uiState.themeMode == mode
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(if (isSelected) AccentGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                                            .then(
                                                if (mode == ThemeMode.SYSTEM) {
                                                    Modifier.pointerInput(Unit) {
                                                        detectTapGestures(
                                                            onTap = { host.onThemeChange(mode) },
                                                            onDoubleTap = {
                                                                host.onThemeChange(mode)
                                                                showSystemTonePicker = true
                                                            }
                                                        )
                                                    }
                                                } else {
                                                    Modifier.clickable { host.onThemeChange(mode) }
                                                }
                                            )
                                            .padding(vertical = 11.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            StyledIcon(
                                                drawableRes = icon,
                                                contentDescription = null,
                                                tint = if (isSelected) Color.White else host.secondaryText,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = label,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) Color.White else host.secondaryText
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                modes.forEachIndexed { index, (mode, label, icon) ->
                                    val isSelected = host.uiState.themeMode == mode
                                    val segShape = rememberAnimatedConnectedTabShape(
                                        index = index,
                                        count = modes.size,
                                        isSelected = isSelected
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(
                                                if (isSelected) {
                                                    Modifier
                                                        .clip(segShape)
                                                        .background(AccentGradient)
                                                        .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(host.isDark), segShape) else Modifier)
                                                        .liquidGlassEdge(segShape, host.isDark)
                                                } else {
                                                    Modifier.liquidGlassOr(segShape, host.isDark, elevation = 0.dp, backdropBlur = false) {
                                                        clip(segShape).background(host.segmentedBg).border(1.dp, host.borderColor, segShape)
                                                    }
                                                }
                                            )
                                            .clip(segShape)
                                            .then(
                                                if (mode == ThemeMode.SYSTEM) {
                                                    Modifier.pointerInput(Unit) {
                                                        detectTapGestures(
                                                            onTap = { host.onThemeChange(mode) },
                                                            onDoubleTap = {
                                                                host.onThemeChange(mode)
                                                                showSystemTonePicker = true
                                                            }
                                                        )
                                                    }
                                                } else {
                                                    Modifier.clickable { host.onThemeChange(mode) }
                                                }
                                            )
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            StyledIcon(
                                                drawableRes = icon,
                                                contentDescription = null,
                                                tint = if (isSelected) Color.White else host.secondaryText,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = label,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) Color.White else host.primaryText
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Opens inline under the switch (slides open like the theme editor), one muted colour only.
                        AnimatedVisibility(
                            visible = showSystemTonePicker,
                            enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(150))
                        ) {
                            Column {
                                Spacer(modifier = Modifier.height(12.dp))
                                SystemTonePanel(
                                    initial = host.uiState.systemTone,
                                    cardBg = host.cardBg,
                                    borderColor = host.borderColor,
                                    primaryText = host.primaryText,
                                    secondaryText = host.secondaryText,
                                    onApply = { host.viewModel?.setSystemTone(it) },
                                    onUseWallpaper = { host.viewModel?.setSystemTone(null) },
                                    onClose = { showSystemTonePicker = false }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // SUBSECTION: UI STYLE (Original vs Material 3)
                        ExpressiveSectionHeader(title = "UI STYLE", isDark = host.isDark)
                        ExpressiveConnectedTabBar(
                            items = AppUiStyle.entries,
                            selectedItem = host.uiState.uiStyle,
                            label = { it.displayName },
                            isDark = host.isDark,
                            borderColor = host.borderColor,
                            idleBg = host.segmentedBg,
                            icon = { style, isSelected ->
                                StyledIcon(
                                    imageVector = if (style == AppUiStyle.ORIGINAL) Icons.Outlined.Tune else Icons.Outlined.Palette,
                                    contentDescription = null,
                                    tint = if (isSelected) Color.White else host.secondaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            itemTestTag = { "ui_style_${it.name.lowercase()}" },
                            onSelect = { host.viewModel?.setUiStyle(it) }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = host.uiState.uiStyle.description,
                            fontSize = 11.5.sp,
                            color = host.secondaryText,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        } // end SettingsChunk
                        SettingsChunk {
                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION: DISPLAY & FEEL (kept apart from Liquid Glass)
                        GroupedGlassColumn(title = "DISPLAY & FEEL", isDark = host.isDark) {
                            val isAmoledAvailable = host.uiState.themeMode != ThemeMode.LIGHT
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "AMOLED Black Mode",
                                        description = if (isAmoledAvailable) "Pure pitch-black (#000000) background for OLED power saving" else "Available in Dark or System mode",
                                        checked = host.uiState.amoledBlackMode,
                                        enabled = isAmoledAvailable,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onAmoledBlackModeChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Use System Font",
                                        description = "Use device native typography across the interface",
                                        checked = host.uiState.useSystemFont,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onUseSystemFontChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Haptic Feedback",
                                        description = "Use subtle vibration feedback for key actions and interactions",
                                        checked = host.uiState.hapticFeedback,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onHapticFeedbackChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Remove Card UI",
                                        description = "Remove the card behind folders and videos: only the thumbnail and text stay, so the background animation looks clearer",
                                        checked = CardStyleSettings.removeCards,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = { CardStyleSettings.setRemoveCards(it) }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION 1.2: DISPLAY ZOOM & SCALE
                        ExpressiveSectionHeader(title = AppStrings.getSectionScaling(host.lang), isDark = host.isDark)

                        GlassSectionCard(isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = AppStrings.getAppScaleZoom(host.lang),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = host.primaryText
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(AccentGradient)
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${host.uiState.appScale.roundToInt()}%",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                ViauraSlider(
                                    value = host.uiState.appScale.coerceIn(1f, 100f),
                                    onValueChange = { newScale ->
                                        host.onScaleChange(newScale)
                                    },
                                    valueRange = 1f..100f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AccentPink,
                                        activeTrackColor = AccentSkyBlue,
                                        inactiveTrackColor = if (host.isDark) AccentSkyBlue.copy(alpha = 0.22f) else AccentSkyBlue.copy(alpha = 0.15f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "1%",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = host.secondaryText
                                    )
                                    Text(
                                        text = "100%",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = host.secondaryText
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION 1.3: UI BLUR & GLASS TRANSPARENCY
                        ExpressiveSectionHeader(title = AppStrings.getSectionGlassBlur(host.lang), isDark = host.isDark)

                        GlassSectionCard(isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(
                                            text = AppStrings.getGlassBlurTitle(host.lang),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = host.primaryText
                                        )
                                        Text(
                                            text = AppStrings.getGlassBlurSubtitle(host.lang),
                                            fontSize = 11.5.sp,
                                            color = host.secondaryText
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(AccentGradient)
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${host.uiState.glassBlurTransparency.roundToInt()}%",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                ViauraSlider(
                                    value = host.uiState.glassBlurTransparency.coerceIn(10f, 100f),
                                    onValueChange = { newTrans ->
                                        host.onGlassBlurTransparencyChange(newTrans)
                                    },
                                    valueRange = 10f..100f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AccentPink,
                                        activeTrackColor = AccentSkyBlue,
                                        inactiveTrackColor = if (host.isDark) AccentSkyBlue.copy(alpha = 0.22f) else AccentSkyBlue.copy(alpha = 0.15f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = AppStrings.getGlassBlurLow(host.lang),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = host.secondaryText
                                    )
                                    Text(
                                        text = AppStrings.getGlassBlurHigh(host.lang),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = host.secondaryText
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // SECTION 2: FILE BROWSER
                        GroupedGlassColumn(title = "FILE DISPLAY & BADGES", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Show Full Filename",
                                        description = "Display full video file extension and unaltered filenames in library",
                                        checked = host.uiState.showFullName,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowFullNameChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Show 'NEW' Video Badge",
                                        description = "Highlight recently discovered videos with a vibrant NEW badge",
                                        checked = host.uiState.showNewVideoLabel,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowNewVideoLabelChange
                                    )
                                }
                            }
                            segment(visible = host.uiState.showNewVideoLabel) { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSliderRow(
                                        title = "'NEW' Badge Threshold",
                                        description = "Maximum age (in days) for a video to be marked as NEW",
                                        value = host.uiState.newVideoDaysThreshold,
                                        min = 1,
                                        max = 30,
                                        unit = " days",
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onNewVideoDaysThresholdChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Show Unplayed Badge on Folders",
                                        description = "Display number of unplayed videos on top of video folders",
                                        checked = host.uiState.showFolderUnplayedBadge,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowFolderUnplayedBadgeChange
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        GroupedGlassColumn(title = "DIRECTORY NAVIGATION & LAYOUT", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Auto-scroll to Last Played",
                                        description = "Automatically focus and center on the last played video when opening folders",
                                        checked = host.uiState.autoScrollToLastPlayed,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onAutoScrollToLastPlayedChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Path Compression in Tree",
                                        description = "Collapse single-child nested folders into compact combined nodes",
                                        checked = host.uiState.treePathCompression,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onTreePathCompressionChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Dual-Pane View on Wide Displays",
                                        description = "Show folder list and media items side-by-side on tablets and foldables",
                                        checked = host.uiState.dualPaneView,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onDualPaneViewChange
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        GroupedGlassColumn(title = "WATCHED PROGRESS THRESHOLD", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSliderRow(
                                        title = "Watched Status Completion",
                                        description = "Percentage of video length after which it is marked as completed/watched",
                                        value = host.uiState.watchedThresholdPercent,
                                        min = 50,
                                        max = 100,
                                        unit = "%",
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onWatchedThresholdPercentChange
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                        } // end SettingsChunk
}
