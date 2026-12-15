package com.example.ui.components


import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SortAndViewOptionsPopup(
    isDark: Boolean,
    sortField: SortField,
    sortDirection: SortDirection,
    viewMode: ViewMode,
    layoutMode: LayoutMode,
    visibleFields: VisibleFields,
    isInsideFolder: Boolean = false,
    isMusicMode: Boolean = false,
    isRecentsMode: Boolean = false,
    isPlaylistMode: Boolean = false,
    isOnlineMode: Boolean = false,
    isOnlinePlaylist: Boolean = false,
    isOnlineAudioFolder: Boolean = false,
    isOnlineVideoFolder: Boolean = false,
    isDownloadsMode: Boolean = false,
    appScale: Float = 75f,
    glassBlurTransparency: Float = 85f,
    onSortFieldChange: (SortField) -> Unit,
    onSortDirectionChange: (SortDirection) -> Unit,
    onViewModeChange: (ViewMode) -> Unit,
    onLayoutModeChange: (LayoutMode) -> Unit,
    onVisibleFieldsChange: (VisibleFields) -> Unit,
    onDismiss: () -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val accentBlue = if (isDark) AccentSkyBlue else AccentSkyBlueStrong
    val activeTintBg = if (isDark) AccentSkyBlueStrong.copy(alpha = 0.28f) else AccentContainerLight.copy(alpha = 0.85f)
    val pillBorderColor = if (isDark) AccentSkyBlue.copy(alpha = 0.70f) else AccentSkyBlueStrong.copy(alpha = 0.65f)
    val dividerColor = if (isDark) AccentSkyBlue.copy(alpha = 0.25f) else AccentSkyBlue.copy(alpha = 0.30f)
    val alphaRatio = (glassBlurTransparency / 100f).coerceIn(0.10f, 1.0f)
    val dialogSurface = glassPanelColor(isDark, glassBlurTransparency)
    val dialogBorderBrush = if (isDark) LiquidGlassDefaults.DarkGlassBorderBrush else LiquidGlassDefaults.LightGlassBorderBrush

    // Calculate dynamic scaled density so the entire Sort & View Options UI scales with appScale
    val currentDensity = LocalDensity.current
    val currentAppScale = appScale.coerceIn(1f, 100f)
    val scaleFactor = (0.85f + 0.15f * ((currentAppScale - 1f) / 99f)).coerceIn(0.85f, 1.00f)
    val scaledDensity = remember(currentDensity.density, currentDensity.fontScale, scaleFactor) {
        Density(
            density = currentDensity.density * scaleFactor,
            fontScale = currentDensity.fontScale * scaleFactor
        )
    }

    var isFieldsExpanded by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        CompositionLocalProvider(LocalDensity provides scaledDensity) {
            val view = LocalView.current
            DisposableEffect(view) {
                configureEdgeToEdgeDialogWindow(
                    view = view,
                    isLightStatusBars = !isDark,
                    isLightNavBars = !isDark
                )
                onDispose {}
            }

            // Clean transparent backdrop with touch dismissal (no dark background UI)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.Center
            ) {
            // Liquid Glass Dialog Card
            Box(
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 20.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .then(
                        if (LocalLiquidGlass.current) {
                            Modifier.glassOuterShadow(RoundedCornerShape(28.dp), 20.dp, Color.Black.copy(alpha = 0.35f), 4.dp)
                        } else {
                            Modifier.shadow(
                                elevation = 16.dp,
                                shape = RoundedCornerShape(28.dp),
                                ambientColor = Color.Black.copy(alpha = 0.30f),
                                spotColor = Color.Black.copy(alpha = 0.40f)
                            )
                        }
                    )
                    .clip(RoundedCornerShape(28.dp))
                    .background(dialogSurface)
                    .border(1.2.dp, dialogBorderBrush, RoundedCornerShape(28.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    // Title Header
                    Text(
                        text = "Sort & View Options",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                        color = dividerColor,
                        thickness = 1.dp
                    )

                    val expressive = LocalMaterial3Expressive.current
                    // 1. SECTION: SORT BY
                    if (!expressive) {
                        Text(
                            text = "Sort by",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    } else {
                        ExpressiveSectionHeader(
                            title = "Sort by",
                            isDark = isDark,
                            titleColor = primaryText,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    val isOnlineMediaFolder = isOnlineAudioFolder || isOnlineVideoFolder
                    val showCountSort = !isInsideFolder && !isPlaylistMode && !isRecentsMode && !isOnlineMediaFolder
                    val showDurationSort = (isInsideFolder || isPlaylistMode) && !isOnlineMediaFolder
                    val showSizeSort = !isOnlinePlaylist && !isOnlineMediaFolder && !isRecentsMode

                    LaunchedEffect(isOnlineMediaFolder, showDurationSort, showCountSort, showSizeSort) {
                        if (isOnlineMediaFolder) {
                            if (sortField != SortField.DATE && sortField != SortField.TITLE) {
                                onSortFieldChange(SortField.DATE)
                            }
                        } else {
                            if (!showDurationSort && sortField == SortField.DURATION) {
                                onSortFieldChange(SortField.TITLE)
                            }
                            if (!showCountSort && sortField == SortField.COUNT) {
                                onSortFieldChange(SortField.TITLE)
                            }
                            if (!showSizeSort && sortField == SortField.SIZE) {
                                onSortFieldChange(SortField.TITLE)
                            }
                        }
                    }

                    val sortCards = remember(isOnlineMediaFolder, showDurationSort, showSizeSort, showCountSort) {
                        buildList {
                            if (isOnlineMediaFolder) {
                                add(Triple(SortField.DATE, "Date", R.drawable.viaura_calendar))
                                add(Triple(SortField.TITLE, "Title", R.drawable.viaura_text))
                            } else {
                                add(Triple(SortField.TITLE, "Title", R.drawable.viaura_text))
                                if (showDurationSort) add(Triple(SortField.DURATION, "Duration", R.drawable.viaura_clock_circle))
                                add(Triple(SortField.DATE, "Date", R.drawable.viaura_calendar))
                                if (showSizeSort) add(Triple(SortField.SIZE, "Size", R.drawable.viaura_size))
                                if (showCountSort) add(Triple(SortField.COUNT, "Count", R.drawable.viaura_count))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (expressive) 4.dp else 8.dp)
                    ) {
                        sortCards.forEachIndexed { idx, (field, label, icon) ->
                            val isSelected = sortField == field
                            val cardShape = if (expressive) {
                                rememberAnimatedConnectedTabShape(
                                    index = idx,
                                    count = sortCards.size,
                                    isSelected = isSelected,
                                    outer = 20.dp,
                                    unselectedInner = 6.dp,
                                    selectedInner = 12.dp
                                )
                            } else {
                                RoundedCornerShape(16.dp)
                            }
                            SortTypeCard(
                                label = label,
                                icon = icon,
                                isSelected = isSelected,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                accentBlue = accentBlue,
                                activeBg = activeTintBg,
                                isDark = isDark,
                                shape = cardShape,
                                modifier = Modifier.weight(1f),
                                onClick = { onSortFieldChange(field) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 2-Option Direction Pill Toggle (e.g. Smallest / Largest or A-Z / Z-A)
                    val (leftLabel, rightLabel, isLeftSelected) = when (sortField) {
                        SortField.TITLE -> Triple("A-Z", "Z-A", sortDirection == SortDirection.ASCENDING)
                        SortField.DURATION -> Triple("Longest", "Shortest", sortDirection == SortDirection.DESCENDING)
                        SortField.DATE -> Triple("Newest", "Oldest", sortDirection == SortDirection.DESCENDING)
                        SortField.SIZE -> Triple("Smallest", "Largest", sortDirection == SortDirection.ASCENDING)
                        SortField.COUNT -> Triple("Fewest", "Most", sortDirection == SortDirection.ASCENDING)
                    }

                    SortDirectionPillToggle(
                        leftLabel = leftLabel,
                        rightLabel = rightLabel,
                        isLeftSelected = isLeftSelected,
                        accentBlue = accentBlue,
                        activeBg = activeTintBg,
                        borderColor = pillBorderColor,
                        primaryText = primaryText,
                        onLeftClick = {
                            when (sortField) {
                                SortField.TITLE -> onSortDirectionChange(SortDirection.ASCENDING)
                                SortField.DURATION -> onSortDirectionChange(SortDirection.DESCENDING)
                                SortField.DATE -> onSortDirectionChange(SortDirection.DESCENDING)
                                SortField.SIZE -> onSortDirectionChange(SortDirection.ASCENDING)
                                SortField.COUNT -> onSortDirectionChange(SortDirection.ASCENDING)
                            }
                        },
                        onRightClick = {
                            when (sortField) {
                                SortField.TITLE -> onSortDirectionChange(SortDirection.DESCENDING)
                                SortField.DURATION -> onSortDirectionChange(SortDirection.ASCENDING)
                                SortField.DATE -> onSortDirectionChange(SortDirection.ASCENDING)
                                SortField.SIZE -> onSortDirectionChange(SortDirection.DESCENDING)
                                SortField.COUNT -> onSortDirectionChange(SortDirection.DESCENDING)
                            }
                        }
                    )

                    if (!isOnlineAudioFolder && !isOnlineVideoFolder && !isRecentsMode) {
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                            color = dividerColor,
                            thickness = 1.dp
                        )

                        // 2. SECTION: VIEW MODE
                        if (!expressive) {
                            Text(
                                text = "View Mode",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        } else {
                            ExpressiveSectionHeader(
                                title = "View Mode",
                                isDark = isDark,
                                titleColor = primaryText,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }

                        ViewModePillToggle(
                            selectedMode = viewMode,
                            accentBlue = accentBlue,
                            activeBg = activeTintBg,
                            borderColor = pillBorderColor,
                            primaryText = primaryText,
                            onSelectMode = onViewModeChange
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                        color = dividerColor,
                        thickness = 1.dp
                    )

                    // 3. SECTION: LAYOUT (Online audio has its own home / list: no List / Grid choice there)
                    if (!isOnlineAudioFolder) {
                        if (!expressive) {
                            Text(
                                text = "Layout",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        } else {
                            ExpressiveSectionHeader(
                                title = "Layout",
                                isDark = isDark,
                                titleColor = primaryText,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }

                        LayoutPillToggle(
                            selectedLayout = layoutMode,
                            accentBlue = accentBlue,
                            activeBg = activeTintBg,
                            borderColor = pillBorderColor,
                            primaryText = primaryText,
                            onSelectLayout = onLayoutModeChange,
                            showYoutube = isOnlineVideoFolder
                        )
    
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                            color = dividerColor,
                            thickness = 1.dp
                        )
                    }

                    // 4. SECTION: FIELDS (Expandable)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { isFieldsExpanded = !isFieldsExpanded }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!expressive) {
                            Text(
                                text = "Fields",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText
                            )
                        } else {
                            ExpressiveSectionHeader(
                                title = "Fields",
                                isDark = isDark,
                                titleColor = primaryText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        StyledIcon(
                            imageVector = if (isFieldsExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            contentDescription = if (isFieldsExpanded) "Collapse Fields" else "Expand Fields",
                            tint = primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    SortAndViewFieldsChipsSection(
                        isFieldsExpanded = isFieldsExpanded,
                        isOnlineVideoFolder = isOnlineVideoFolder,
                        isDownloadsMode = isDownloadsMode,
                        isOnlineAudioFolder = isOnlineAudioFolder,
                        isRecentsMode = isRecentsMode,
                        isOnlinePlaylist = isOnlinePlaylist,
                        isInsideFolder = isInsideFolder,
                        isMusicMode = isMusicMode,
                        visibleFields = visibleFields,
                        onVisibleFieldsChange = onVisibleFieldsChange
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Done Button placed cleanly on the bottom right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .testTag("sort_done_button")
                                .clip(RoundedCornerShape(12.dp))
                                .background(AccentGradient)
                                .clickable { onDismiss() }
                                .padding(horizontal = 18.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Done",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
}
