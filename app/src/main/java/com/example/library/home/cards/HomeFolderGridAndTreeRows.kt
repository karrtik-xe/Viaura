package com.example.ui.screens

/**
 * TreeSubFolderRow, TreeVideoRow, and VideoFolderGridCard components for the Home library.
 * Feature: Home Library Grid & Tree Rows. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentMid
import com.example.ui.theme.AccentSkyBlueStrong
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.SubdirectoryArrowRight
import com.example.ui.components.LocalMaterial3Expressive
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
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ModernFolderIcon
import com.example.ui.components.InlineRenameField
import com.example.ui.components.VisibleFields
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

@Composable
fun TreeSubFolderRow(
    subFolder: VideoFolder,
    isDark: Boolean,
    visibleFields: VisibleFields = VisibleFields(),
    onOpenSubFolder: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit
) {
    var isSubExpanded by remember { mutableStateOf(false) }
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.50f) else Neutral.F8FAFC.copy(alpha = 0.70f))
                .border(1.dp, borderColor.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                .clickable { onOpenSubFolder() }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Connector branch icon
            StyledIcon(
                                imageVector = Icons.Outlined.SubdirectoryArrowRight,
                contentDescription = null,
                tint = AccentSkyBlue,
                modifier = Modifier.size(16.dp)
            )

            Spacer(modifier = Modifier.width(6.dp))

            // Subfolder icon
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(AccentMid.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                                imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = AccentMid,
                    modifier = Modifier.size(17.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Subfolder details
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = subFolder.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${subFolder.videoCount} Videos • ${subFolder.formattedSize}",
                    fontSize = 11.sp,
                    color = secondaryText
                )
            }

            // Expand Videos toggle in tree
            if (subFolder.videos.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Neutral.D334155.copy(alpha = 0.6f) else Neutral.E2E8F0)
                        .clickable { isSubExpanded = !isSubExpanded },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                                imageVector = if (isSubExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (isSubExpanded) "Collapse Subfolder" else "Expand Subfolder",
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }

            // Arrow to navigate directly inside
            StyledIcon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
                contentDescription = "Open Subfolder",
                tint = secondaryText.copy(alpha = 0.5f),
                modifier = Modifier.size(11.dp)
            )
        }

        // Subfolder Videos (if expanded)
        AnimatedVisibility(
            visible = isSubExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, top = 4.dp)
            ) {
                subFolder.videos.forEach { video ->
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

/**
 * Leaf Video file row in the Directory Tree
 */
@Composable
fun TreeVideoRow(
    video: VideoItem,
    isDark: Boolean,
    onPlay: () -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isDark) Neutral.D0F172A.copy(alpha = 0.40f) else Neutral.F1F5F9.copy(alpha = 0.50f))
            .border(0.8.dp, borderColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            .clickable { onPlay() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Video icon with dark play badge
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(AccentSkyBlueStrong.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center
        ) {
            StyledIcon(
                                imageVector = Icons.Outlined.Movie,
                contentDescription = null,
                tint = AccentSkyBlue,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.displayName,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = video.durationFormatted,
                    fontSize = 10.5.sp,
                    color = AccentSkyBlue,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = " • ${video.formattedSize}",
                    fontSize = 10.5.sp,
                    color = secondaryText
                )
                if (video.effectiveSubtitleFormats.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    video.effectiveSubtitleFormats.forEach { formatName ->
                        Box(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isDark) Color(0xFF134E4A) else Color(0xFFCCFBF1))
                                .padding(horizontal = 4.dp, vertical = 1.5.dp)
                        ) {
                            Text(
                                text = formatName,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        // Play icon button
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(AccentGradient),
            contentAlignment = Alignment.Center
        ) {
            StyledIcon(
                                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Play Video",
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/**
 * Grid View Card for Video Folders
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun VideoFolderGridCard(
    folder: VideoFolder,
    isDark: Boolean,
    visibleFields: VisibleFields = VisibleFields(),
    isSelected: Boolean = false,
    isRenaming: Boolean = false,
    onConfirmRename: ((String) -> Unit)? = null,
    onCancelRename: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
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
    val gridShape = RoundedCornerShape(if (LocalMaterial3Expressive.current) 22.dp else 16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Remove Card UI (Settings > Appearance > Display & Feel): no card, a selected folder keeps its highlight
            .cardSurface(shape = gridShape) {
                this
                    .shadow(
                        elevation = if (isSelected) 8.dp else 0.dp,
                        shape = gridShape,
                        ambientColor = AccentSkyBlue.copy(alpha = 0.35f),
                        spotColor = com.example.ui.theme.AccentPink.copy(alpha = 0.45f)
                    )
                    .clip(gridShape)
                    .background(com.example.ui.components.cardTone(surfaceColor))
                    .border(1.dp, borderColor, gridShape)
            }
            .selectionFrame(isSelected = isSelected, shape = gridShape, isDark = isDark)
            .clip(gridShape)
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
            .padding(12.dp)
    ) {
        com.example.ui.components.SelectionCheckBadge(
            visible = isSelected,
            size = 20.dp,
            modifier = Modifier.align(Alignment.TopEnd)
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Folder Icon using ModernFolderIcon with new badge
            ModernFolderIcon(
                isCustom = folder.isCustom,
                newCount = folder.newVideosCount,
                showNewBadge = folder.newVideosCount > 0 && visibleFields.showNewBadge,
                isDark = isDark,
                isSelected = isSelected,
                size = 56.dp
            )

            Spacer(modifier = Modifier.height(8.dp))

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
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = if (visibleFields.showFullName) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            if (visibleFields.showVideoCount || visibleFields.showSize || visibleFields.showResolution || visibleFields.showDuration || folder.subFolders.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                val subtitleParts = mutableListOf<String>()
                if (visibleFields.showVideoCount) subtitleParts.add("${folder.videoCount} vids")
                if (folder.subFolders.isNotEmpty()) subtitleParts.add("${folder.subFolders.size} folders")
                if (visibleFields.showResolution) subtitleParts.add(folder.maxResolution)
                if (visibleFields.showDuration && folder.totalDurationFormatted != "00:00") subtitleParts.add(folder.totalDurationFormatted)
                if (visibleFields.showSize) subtitleParts.add(folder.formattedSize)

                Text(
                    text = subtitleParts.joinToString(" • "),
                    fontSize = 11.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Liquid Glass Folder Creation Dialog
 */
