package com.example.ui.screens

/**
 * SelectionTopBar, BottomSelectionBar, BottomSelectionBarItem, and BottomDeleteConfirmationBar.
 * Feature: Home & Library Multi-Selection Bars. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentMid
import com.example.ui.components.liquidGlassToolbarOr
import com.example.ui.components.StyledIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import com.example.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary

@Composable
fun SelectionTopBar(
    selectedCount: Int,
    isFolderSelection: Boolean,
    isDark: Boolean,
    alphaRatio: Float,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onShare: () -> Unit,
    onInfo: (() -> Unit)? = null,
    showSelectAll: Boolean = true
) {
    val barBg = if (isDark) {
        if (alphaRatio >= 0.99f) Neutral.D0F172A
        else Neutral.D0F172A.copy(alpha = (0.70f + 0.30f * alphaRatio).coerceIn(0.40f, 1.0f))
    } else {
        if (alphaRatio >= 0.99f) Neutral.FFFFFF
        else Neutral.FFFFFF.copy(alpha = (0.75f + 0.25f * alphaRatio).coerceIn(0.45f, 1.0f))
    }
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassToolbarOr(RoundedCornerShape(20.dp), isDark) {
                clip(RoundedCornerShape(20.dp))
                    .background(barBg)
                    .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(38.dp)
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Close Selection",
                    modifier = Modifier.size(22.dp),
                    tint = primaryText
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = "$selectedCount selected",
                fontSize = 16.5.sp,
                fontWeight = FontWeight.Bold,
                color = primaryText,
                modifier = Modifier.weight(1f)
            )

            if (onInfo != null && selectedCount == 1) {
                IconButton(
                    onClick = onInfo,
                    modifier = Modifier.size(38.dp)
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Media Information",
                        modifier = Modifier.size(22.dp),
                        tint = AccentSkyBlue
                    )
                }
                Spacer(modifier = Modifier.width(2.dp))
            }

            if (showSelectAll) {
                IconButton(
                    onClick = onSelectAll,
                    modifier = Modifier.size(38.dp)
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.SelectAll,
                        contentDescription = "Select All",
                        modifier = Modifier.size(22.dp),
                        tint = AccentSkyBlue
                    )
                }

                Spacer(modifier = Modifier.width(2.dp))
            }

            IconButton(
                onClick = onShare,
                modifier = Modifier.size(38.dp)
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = "Share",
                    modifier = Modifier.size(22.dp),
                    tint = AccentPink
                )
            }
        }
    }
}

@Composable
fun BottomSelectionBar(
    isDark: Boolean,
    alphaRatio: Float,
    canRename: Boolean,
    canDelete: Boolean,
    canMove: Boolean,
    canCopy: Boolean,
    canPlaylist: Boolean,
    playlistIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    playlistIconRes: Int? = R.drawable.viaura_playlist_video,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onPlaylist: () -> Unit,
    showPlaylist: Boolean = true
) {
    val barBg = if (isDark) {
        if (alphaRatio >= 0.99f) Neutral.D0F172A
        else Neutral.D0F172A.copy(alpha = (0.70f + 0.30f * alphaRatio).coerceIn(0.40f, 1.0f))
    } else {
        if (alphaRatio >= 0.99f) Neutral.FFFFFF
        else Neutral.FFFFFF.copy(alpha = (0.75f + 0.25f * alphaRatio).coerceIn(0.45f, 1.0f))
    }
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    // Same size + corner radius as SelectionTopBar (38dp icon + 8dp*2 padding = 54dp, 20dp corners)
    val barShape = RoundedCornerShape(20.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .liquidGlassToolbarOr(barShape, isDark) {
                shadow(
                    elevation = 18.dp,
                    shape = barShape,
                    ambientColor = AccentSkyBlue.copy(alpha = 0.35f),
                    spotColor = AccentPink.copy(alpha = 0.40f)
                )
                    .clip(barShape)
                    .background(barBg)
                    .border(
                        width = 1.5.dp,
                        brush = AccentGradient,
                        shape = barShape
                    )
            }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomSelectionBarItem(
                icon = Icons.Outlined.DriveFileRenameOutline,
                label = "Rename",
                tint = if (canRename) primaryText else primaryText.copy(alpha = 0.35f),
                enabled = canRename,
                onClick = onRename
            )
            BottomSelectionBarItem(
                icon = Icons.Outlined.DeleteOutline,
                label = "Delete",
                tint = if (canDelete) Color(0xFFEF4444) else Color(0xFFEF4444).copy(alpha = 0.35f),
                enabled = canDelete,
                onClick = onDelete
            )
            BottomSelectionBarItem(
                icon = Icons.Outlined.DriveFileMove,
                label = "Move",
                tint = if (canMove) AccentSkyBlue else AccentSkyBlue.copy(alpha = 0.35f),
                enabled = canMove,
                onClick = onMove
            )
            BottomSelectionBarItem(
                icon = Icons.Outlined.ContentCopy,
                label = "Copy",
                tint = if (canCopy) AccentMid else AccentMid.copy(alpha = 0.35f),
                enabled = canCopy,
                onClick = onCopy
            )
            if (showPlaylist) {
                BottomSelectionBarItem(
                    icon = playlistIcon,
                    drawableRes = if (playlistIcon == null) (playlistIconRes ?: R.drawable.viaura_playlist_video) else null,
                    label = "Playlist",
                    tint = if (canPlaylist) AccentPink else AccentPink.copy(alpha = 0.35f),
                    enabled = canPlaylist,
                    onClick = onPlaylist
                )
            }
        }
    }
}

@Composable
fun BottomSelectionBarItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    drawableRes: Int? = null,
    label: String,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 2.dp)
    ) {
        if (drawableRes != null && drawableRes != 0) {
            StyledIcon(
                drawableRes = drawableRes,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        } else if (icon != null) {
            StyledIcon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
            color = tint
        )
    }
}

@Composable
fun BottomDeleteConfirmationBar(
    title: String,
    message: String,
    count: Int,
    isDark: Boolean,
    alphaRatio: Float,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    itemNames: List<String> = emptyList()
) {
    // Bottom sheet (system style) instead of an inline bar: confirm before anything is deleted.
    val text = if (message.startsWith("Permanently delete")) {
        "This action cannot be undone. The selected ${if (count > 1) "items" else "item"} will be permanently deleted."
    } else message
    com.example.ui.components.DeleteConfirmSheet(
        title = title,
        message = text,
        itemNames = itemNames,
        isDark = isDark,
        onDismiss = onCancel,
        onConfirm = onConfirm
    )
}
