package com.example.ui.screens

/**
 * VideoFolderCard and TreeFolderCard list components for the Home library.
 * Feature: Home Library Folder Cards. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentMid
import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.cardSurface
import com.example.ui.components.selectionFrame
import com.example.ui.components.StyledIcon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.SegmentPosition
import com.example.ui.components.rememberSegmentShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ModernFolderIcon
import com.example.ui.components.InlineRenameField
import com.example.ui.components.VisibleFields
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

/**
 * Folder Card Styled according to reference:
 * - Rounded folder icon (light blue background, purple/blue folder glyph) on the left
 * - Folder name in bold
 * - Full folder path in smaller gray text below the name
 * - Two small pill/chip badges showing "X Videos" and total size (e.g. "1.4 GB")
 * - A small red circular badge on the top-right corner of the folder icon showing count of new/unwatched videos (if any)
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun VideoFolderCard(
    folder: VideoFolder,
    isDark: Boolean,
    visibleFields: VisibleFields = VisibleFields(),
    isSelected: Boolean = false,
    isRenaming: Boolean = false,
    onConfirmRename: ((String) -> Unit)? = null,
    onCancelRename: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    segmentPosition: SegmentPosition? = null,
    onClick: () -> Unit
) {
    val surfaceColor = if (isDark) {
        if (isSelected) Color(0xFF1E1B4B).copy(alpha = 0.90f) else DarkGlassSurface
    } else {
        if (isSelected) Color(0xFFEEF2FF).copy(alpha = 0.95f) else LightGlassSurface
    }
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardShape = if (segmentPosition != null) {
        rememberSegmentShape(segmentPosition, outer = 24.dp, inner = 6.dp, originalCorner = 20.dp)
    } else {
        RoundedCornerShape(20.dp)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Remove Card UI (Settings > Appearance > Display & Feel): no card, a selected folder keeps its highlight
            .cardSurface(shape = cardShape) {
                this
                    .liquidGlassOr(
                        enabled = LocalLiquidGlass.current,
                        shape = cardShape,
                        fallbackBg = com.example.ui.components.cardTone(surfaceColor),
                        fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                        borderColor = borderColor,
                        isDark = isDark
                    )
            }
            .selectionFrame(isSelected = isSelected, shape = cardShape, isDark = isDark)
            .clip(cardShape)
            .then(
                if (!isRenaming) {
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(14.dp)
    ) {
        com.example.ui.components.SelectionCheckBadge(
            visible = isSelected,
            size = 20.dp,
            modifier = Modifier.align(Alignment.TopEnd)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Folder Icon using custom ModernFolderIcon with glowing gradient & new count badge
            ModernFolderIcon(
                isCustom = folder.isCustom,
                newCount = folder.newVideosCount,
                showNewBadge = folder.newVideosCount > 0 && visibleFields.showNewBadge,
                isDark = isDark,
                isSelected = isSelected,
                size = com.example.ui.components.folderRowIconSize()
            )

            Spacer(modifier = Modifier.width(14.dp))

            // Folder details
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                // Folder Name (Bold)
                if (isRenaming) {
                    InlineRenameField(
                        initialText = folder.name,
                        onConfirm = { newName -> onConfirmRename?.invoke(newName) },
                        onCancel = { onCancelRename?.invoke() },
                        isDark = isDark,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    )
                } else {
                    Text(
                        text = folder.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = if (visibleFields.showFullName) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (visibleFields.showPath && folder.path.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    // Full Path in smaller gray text
                    Text(
                        text = folder.path,
                        fontSize = 11.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (visibleFields.showVideoCount || visibleFields.showSize || visibleFields.showResolution || visibleFields.showDuration || folder.isCustom) {
                    Spacer(modifier = Modifier.height(8.dp))

                    // Pill/chip badges
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Video count chip
                        if (visibleFields.showVideoCount) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Neutral.D334155 else Neutral.E2E8F0),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = painterResource(R.drawable.viaura_video),
                                        contentDescription = null,
                                        tint = AccentSkyBlue,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${folder.videoCount} Videos",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText
                                    )
                                }
                            }
                        }

                        // Subfolders count chip if folder has nested folders
                        if (folder.subFolders.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Neutral.D334155 else Neutral.E2E8F0),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyledIcon(
                                imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = AccentMid,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${folder.subFolders.size} Folders",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText
                                    )
                                }
                            }
                        }

                        // Total Size Chip
                        if (visibleFields.showSize) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Neutral.D334155 else Neutral.E2E8F0),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = folder.formattedSize,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = secondaryText
                                )
                            }
                        }

                        // Resolution Chip (e.g. 1080p, 4K)
                        if (visibleFields.showResolution) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Color(0xFF312E81).copy(alpha = 0.7f) else Color(0xFFEEF2FF)))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Color(0xFF4338CA).copy(alpha = 0.5f) else Color(0xFFC7D2FE)),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = folder.maxResolution,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color(0xFF818CF8) else Color(0xFF4338CA)
                                )
                            }
                        }

                        // Duration Chip
                        if (visibleFields.showDuration && folder.totalDurationFormatted != "00:00") {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Neutral.D334155 else Neutral.E2E8F0),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = folder.totalDurationFormatted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = secondaryText
                                )
                            }
                        }

                        // Date Chip
                        if (visibleFields.showDate && folder.formattedDate.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Neutral.D334155 else Neutral.E2E8F0),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = folder.formattedDate,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = secondaryText
                                )
                            }
                        }

                        // Custom folder tag if created by user
                        if (folder.isCustom) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AccentMid.copy(alpha = 0.20f))
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Custom",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentMid
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tree View Folder Card (System-like hierarchical directory tree)
 * Displays main parent folders with expandable branches for nested subfolders and video files.
 */
@Composable
fun TreeFolderCard(
    folder: VideoFolder,
    isDark: Boolean,
    visibleFields: VisibleFields = VisibleFields(),
    onOpenFolder: (VideoFolder) -> Unit,
    onOpenSubFolder: (VideoFolder) -> Unit,
    onPlayVideo: (VideoItem) -> Unit
) {
    var isExpanded by remember { mutableStateOf(true) }
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .cardSurface {
                this
                    .clip(RoundedCornerShape(16.dp))
                    .background(com.example.ui.components.cardTone(surfaceColor))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            }
            .padding(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Root Parent Folder Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Expand / Collapse Chevron Toggle
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.6f) else Neutral.E2E8F0.copy(alpha = 0.8f))
                        .clickable { isExpanded = !isExpanded },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                                imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse Tree" else "Expand Tree",
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Modern Folder Icon
                ModernFolderIcon(
                    isCustom = folder.isCustom,
                    newCount = folder.newVideosCount,
                    showNewBadge = folder.newVideosCount > 0,
                    isDark = isDark,
                    size = 46.dp
                )

                Spacer(modifier = Modifier.width(12.dp))

                // Folder Name & Subtitle
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { isExpanded = !isExpanded }
                ) {
                    Text(
                        text = folder.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val stats = buildList {
                        if (folder.subFolders.isNotEmpty()) add("${folder.subFolders.size} Subfolders")
                        add("${folder.allVideosCount} Videos")
                        if (visibleFields.showSize) add(folder.formattedSize)
                    }
                    Text(
                        text = stats.joinToString(" • "),
                        fontSize = 11.5.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Direct Open Action Chip
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isDark) AccentSkyBlueStrong.copy(alpha = 0.22f) else AccentContainerLight)
                        .border(1.dp, AccentSkyBlue.copy(alpha = 0.40f), RoundedCornerShape(10.dp))
                        .clickable { onOpenFolder(folder) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Open",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentSkyBlue
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        StyledIcon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
                            contentDescription = null,
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
            }

            // 2. Expandable Tree Branches (Subfolders & Leaf Videos)
            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    // Tree Subfolders
                    folder.subFolders.forEach { subFolder ->
                        TreeSubFolderRow(
                            subFolder = subFolder,
                            isDark = isDark,
                            visibleFields = visibleFields,
                            onOpenSubFolder = { onOpenSubFolder(subFolder) },
                            onPlayVideo = onPlayVideo
                        )
                    }

                    // Direct Videos inside this root folder (if any)
                    folder.videos.forEach { video ->
                        TreeVideoRow(
                            video = video,
                            isDark = isDark,
                            onPlay = { onPlayVideo(video) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Subfolder node row in the Directory Tree
 */
