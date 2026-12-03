package com.example.ui.components

import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.R

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

/**
 * Top Card for Sort Field (Title, Date, Size)
 */
@Composable
internal fun SortTypeCard(
    label: String,
    icon: Int,
    isSelected: Boolean,
    primaryText: Color,
    secondaryText: Color,
    accentBlue: Color,
    activeBg: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(16.dp),
    onClick: () -> Unit
) {
    val inactiveBg = if (isDark) Neutral.D1E293B.copy(alpha = 0.42f) else Neutral.F1F5F9.copy(alpha = 0.72f)
    val cardBorder = if (isSelected) Color(0x45FFFFFF) else if (isDark) Neutral.D334155.copy(alpha = 0.45f) else Neutral.E2E8F0

    Box(
        modifier = modifier
            .height(76.dp)
            .clip(shape)
            .then(
                if (isSelected) Modifier.background(AccentGradient)
                else Modifier.background(inactiveBg)
            )
            .border(1.dp, cardBorder, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            StyledIcon(
                drawableRes = icon,
                contentDescription = label,
                tint = if (isSelected) Color.White else primaryText,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) Color.White else primaryText,
                maxLines = 1
            )
        }
    }
}

/**
 * 2-Option Connected Segmented Direction Bar (e.g. ^ Smallest | v Largest)
 */
@Composable
internal fun SortDirectionPillToggle(
    leftLabel: String,
    rightLabel: String,
    isLeftSelected: Boolean,
    accentBlue: Color,
    activeBg: Color,
    borderColor: Color,
    primaryText: Color,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit
) {
    if (!LocalMaterial3Expressive.current) {
        val shape = RoundedCornerShape(22.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(shape)
                .border(1.2.dp, borderColor, shape)
                .background(Color.Transparent),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (isLeftSelected) Modifier.background(AccentGradient) else Modifier.background(Color.Transparent))
                    .clickable(onClick = onLeftClick),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    StyledIcon(
                        imageVector = Icons.Outlined.KeyboardArrowUp,
                        contentDescription = null,
                        tint = if (isLeftSelected) Color.White else primaryText,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = leftLabel,
                        fontSize = 13.sp,
                        fontWeight = if (isLeftSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isLeftSelected) Color.White else primaryText
                    )
                }
            }
            VerticalDivider(modifier = Modifier.fillMaxHeight(), color = borderColor, thickness = 1.2.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (!isLeftSelected) Modifier.background(AccentGradient) else Modifier.background(Color.Transparent))
                    .clickable(onClick = onRightClick),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    StyledIcon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = if (!isLeftSelected) Color.White else primaryText,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = rightLabel,
                        fontSize = 13.sp,
                        fontWeight = if (!isLeftSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (!isLeftSelected) Color.White else primaryText
                    )
                }
            }
        }
        return
    }
    val leftShape = rememberAnimatedConnectedTabShape(index = 0, count = 2, isSelected = isLeftSelected)
    val rightShape = rememberAnimatedConnectedTabShape(index = 1, count = 2, isSelected = !isLeftSelected)
    val idleBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    val idleBorder = borderColor.copy(alpha = 0.45f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(leftShape)
                .then(
                    if (isLeftSelected) Modifier.background(AccentGradient)
                    else Modifier.background(idleBg)
                )
                .border(1.dp, if (isLeftSelected) Color(0x45FFFFFF) else idleBorder, leftShape)
                .clickable(onClick = onLeftClick),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.KeyboardArrowUp,
                    contentDescription = null,
                    tint = if (isLeftSelected) Color.White else primaryText,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = leftLabel,
                    fontSize = 13.sp,
                    fontWeight = if (isLeftSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isLeftSelected) Color.White else primaryText
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(rightShape)
                .then(
                    if (!isLeftSelected) Modifier.background(AccentGradient)
                    else Modifier.background(idleBg)
                )
                .border(1.dp, if (!isLeftSelected) Color(0x45FFFFFF) else idleBorder, rightShape)
                .clickable(onClick = onRightClick),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (!isLeftSelected) Color.White else primaryText,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = rightLabel,
                    fontSize = 13.sp,
                    fontWeight = if (!isLeftSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (!isLeftSelected) Color.White else primaryText
                )
            }
        }
    }
}

/**
 * 3-Option Connected Segmented View Mode Bar (Folder, Tree, Library)
 */
@Composable
internal fun ViewModePillToggle(
    selectedMode: ViewMode,
    accentBlue: Color,
    activeBg: Color,
    borderColor: Color,
    primaryText: Color,
    onSelectMode: (ViewMode) -> Unit
) {
    if (!LocalMaterial3Expressive.current) {
        val shape = RoundedCornerShape(22.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(shape)
                .border(1.2.dp, borderColor, shape)
                .background(Color.Transparent),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(ViewMode.FOLDER to "Folder", ViewMode.TREE to "Tree", ViewMode.LIBRARY to "Library").forEachIndexed { idx, (mode, label) ->
                if (idx > 0) {
                    VerticalDivider(modifier = Modifier.fillMaxHeight(), color = borderColor, thickness = 1.2.dp)
                }
                val isSelected = selectedMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(if (isSelected) Modifier.background(AccentGradient) else Modifier.background(Color.Transparent))
                        .clickable { onSelectMode(mode) },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isSelected) {
                            StyledIcon(imageVector = Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) Color.White else primaryText
                        )
                    }
                }
            }
        }
        return
    }
    val options = listOf(
        ViewMode.FOLDER to "Folder",
        ViewMode.TREE to "Tree",
        ViewMode.LIBRARY to "Library"
    )
    val idleBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    val idleBorder = borderColor.copy(alpha = 0.45f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { idx, (mode, label) ->
            val isSelected = selectedMode == mode
            val segShape = rememberAnimatedConnectedTabShape(index = idx, count = options.size, isSelected = isSelected)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(segShape)
                    .then(
                        if (isSelected) Modifier.background(AccentGradient)
                        else Modifier.background(idleBg)
                    )
                    .border(1.dp, if (isSelected) Color(0x45FFFFFF) else idleBorder, segShape)
                    .clickable { onSelectMode(mode) },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSelected) {
                        StyledIcon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) Color.White else primaryText
                    )
                }
            }
        }
    }
}

/**
 * Connected Segmented Layout Bar (List | Grid [| Feed])
 */
@Composable
internal fun LayoutPillToggle(
    selectedLayout: LayoutMode,
    accentBlue: Color,
    activeBg: Color,
    borderColor: Color,
    primaryText: Color,
    onSelectLayout: (LayoutMode) -> Unit,
    /** Third option (Online Video folder only): the Feed (big thumbnail card) layout. */
    showYoutube: Boolean = false
) {
    if (!LocalMaterial3Expressive.current) {
        val shape = RoundedCornerShape(22.dp)
        val origOptions = buildList {
            add(LayoutMode.LIST to "List")
            add(LayoutMode.GRID to "Grid")
            if (showYoutube) add(LayoutMode.YOUTUBE to "Feed")
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(shape)
                .border(1.2.dp, borderColor, shape)
                .background(Color.Transparent),
            verticalAlignment = Alignment.CenterVertically
        ) {
            origOptions.forEachIndexed { idx, (mode, label) ->
                if (idx > 0) {
                    VerticalDivider(modifier = Modifier.fillMaxHeight(), color = borderColor, thickness = 1.2.dp)
                }
                val isSelected = selectedLayout == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(if (isSelected) Modifier.background(AccentGradient) else Modifier.background(Color.Transparent))
                        .clickable { onSelectLayout(mode) },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        when (mode) {
                            LayoutMode.LIST -> StyledIcon(imageVector = Icons.Outlined.ViewList, contentDescription = "List", tint = if (isSelected) Color.White else primaryText, modifier = Modifier.size(18.dp))
                            LayoutMode.GRID -> StyledIcon(imageVector = Icons.Outlined.GridView, contentDescription = "Grid", tint = if (isSelected) Color.White else primaryText, modifier = Modifier.size(18.dp))
                            LayoutMode.YOUTUBE -> StyledIcon(drawableRes = R.drawable.viaura_feed_layout, contentDescription = "Feed", tint = if (isSelected) Color.White else primaryText, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = label, fontSize = 13.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold, color = if (isSelected) Color.White else primaryText)
                    }
                }
            }
        }
        return
    }
    val options = buildList {
        add(LayoutMode.LIST to "List")
        add(LayoutMode.GRID to "Grid")
        if (showYoutube) add(LayoutMode.YOUTUBE to "Feed")
    }
    val idleBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    val idleBorder = borderColor.copy(alpha = 0.45f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { idx, (mode, label) ->
            val isSelected = selectedLayout == mode
            val segShape = rememberAnimatedConnectedTabShape(index = idx, count = options.size, isSelected = isSelected)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(segShape)
                    .then(
                        if (isSelected) Modifier.background(AccentGradient)
                        else Modifier.background(idleBg)
                    )
                    .border(1.dp, if (isSelected) Color(0x45FFFFFF) else idleBorder, segShape)
                    .clickable { onSelectLayout(mode) },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    when (mode) {
                        LayoutMode.LIST -> StyledIcon(
                            imageVector = Icons.Outlined.ViewList,
                            contentDescription = "List",
                            tint = if (isSelected) Color.White else primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        LayoutMode.GRID -> StyledIcon(
                            imageVector = Icons.Outlined.GridView,
                            contentDescription = "Grid",
                            tint = if (isSelected) Color.White else primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        LayoutMode.YOUTUBE -> StyledIcon(
                            drawableRes = R.drawable.viaura_feed_layout,
                            contentDescription = "Feed",
                            tint = if (isSelected) Color.White else primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) Color.White else primaryText
                    )
                }
            }
        }
    }
}

/**
 * Metadata Field Chip with M3 Expressive pill styling & AccentGradient
 */
@Composable
internal fun FieldChip(
    label: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(18.dp),
    onClick: () -> Unit
) {
    val expressive = LocalMaterial3Expressive.current
    val resolvedShape = if (expressive) shape else RoundedCornerShape(14.dp)
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .height(42.dp)
            .clip(resolvedShape)
            .then(
                if (isActive) {
                    Modifier
                        .background(AccentGradient)
                        .border(1.dp, if (expressive) Color(0x45FFFFFF) else Color(0x40FFFFFF), resolvedShape)
                } else {
                    Modifier
                        .background(colorScheme.surfaceVariant.copy(alpha = 0.40f))
                        .border(1.dp, colorScheme.outline.copy(alpha = if (expressive) 0.45f else 0.50f), resolvedShape)
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            color = if (isActive) Color.White else colorScheme.onSurface,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}
