package com.example.ui.screens

import com.example.ui.components.cardSurface
import com.example.ui.components.selectionFrame
import com.example.ui.theme.Neutral

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.SegmentPosition
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.rememberSegmentShape
import com.example.ui.components.FolderGlyphType
import com.example.ui.components.InlineRenameField
import com.example.ui.components.ModernFolderIcon
import com.example.ui.components.StyledIcon
import com.example.ui.components.VisibleFields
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
import com.example.util.CustomPlaylist
import java.io.File


/**
 * Playlist folder list/grid card and metadata pill composables extracted from [CustomPlaylistsTabContent].
 * Feature: Custom Playlists tab (`CustomPlaylistsTabContent`).
 * Entry point: `library/playlists/CustomPlaylistsTab.kt`.
 * Documented in: `brain/categories/library-playlists-history-vault.md`.
 */
/**
 * Clean Playlist Card matching Home Screen folder cards:
 * - ModernFolderIcon on the left
 * - Name and badges in the middle
 * - Selected state with gradient border and elevated shadow
 * - Clean layout without any play button at the end
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistCard(
    playlist: CustomPlaylist,
    isDark: Boolean,
    visibleFields: VisibleFields = VisibleFields(),
    videoItems: List<VideoItem> = emptyList(),
    audioItems: List<AudioTrackItem> = emptyList(),
    isSelected: Boolean = false,
    isRenaming: Boolean = false,
    onConfirmRename: ((String) -> Unit)? = null,
    onCancelRename: (() -> Unit)? = null,
    segmentPosition: SegmentPosition? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) {
        if (isSelected) Color(0xFF1E1B4B).copy(alpha = 0.90f) else DarkGlassSurface
    } else {
        if (isSelected) Color(0xFFEEF2FF).copy(alpha = 0.95f) else LightGlassSurface
    }
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val expressive = LocalMaterial3Expressive.current
    val cardShape = if (segmentPosition != null) {
        rememberSegmentShape(segmentPosition, outer = 24.dp, inner = 6.dp, originalCorner = 16.dp)
    } else {
        RoundedCornerShape(if (expressive) 20.dp else 16.dp)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .cardSurface(shape = cardShape) {
                if (!expressive) {
                    this
                        .shadow(
                            elevation = if (isSelected) 8.dp else 0.dp,
                            shape = cardShape,
                            ambientColor = AccentSkyBlue.copy(alpha = 0.35f),
                            spotColor = AccentPink.copy(alpha = 0.45f)
                        )
                        .clip(cardShape)
                        .background(com.example.ui.components.cardTone(cardBg))
                        .border(1.dp, borderColor, cardShape)
                } else {
                    this
                        .liquidGlassOr(
                            enabled = LocalLiquidGlass.current,
                            shape = cardShape,
                            fallbackBg = com.example.ui.components.cardTone(cardBg),
                            fallbackBorder = BorderStroke(1.dp, borderColor),
                            borderColor = borderColor,
                            isDark = isDark
                        )
                }
            }
            .selectionFrame(isSelected = isSelected, shape = cardShape, isDark = isDark)
            .clip(cardShape)
            .then(if (!isRenaming) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier)
            .padding(14.dp)
            .testTag("playlist_card_${playlist.id}")
    ) {
        com.example.ui.components.SelectionCheckBadge(
            visible = isSelected,
            size = 20.dp,
            modifier = Modifier.align(Alignment.TopEnd)
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ModernFolderIcon(
                isCustom = true,
                newCount = playlist.videoPaths.size,
                showBadge = false,
                showNewBadge = false,
                isDark = isDark,
                isSelected = isSelected,
                size = com.example.ui.components.folderRowIconSize(),
                glyphType = if (playlist.isAudio) FolderGlyphType.AUDIO else FolderGlyphType.PLAYLIST,
                iconKind = when {
                    com.example.util.FavouritesFolder.isFavouritesId(playlist.id) -> com.example.ui.components.FolderIconKind.HEART
                    playlist.isAudio -> com.example.ui.components.FolderIconKind.PLAYLIST_AUDIO
                    else -> com.example.ui.components.FolderIconKind.PLAYLIST_VIDEO
                }
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                if (isRenaming) {
                    InlineRenameField(
                        initialText = playlist.name,
                        onConfirm = { onConfirmRename?.invoke(it) },
                        onCancel = { onCancelRename?.invoke() },
                        isDark = isDark,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = playlist.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = if (visibleFields.showFullName) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                if (visibleFields.showPath) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = playlist.videoPaths.firstOrNull()?.let { File(it).parent ?: it } ?: "",
                        fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isRenaming) {
                    val playlistVideos = videoItems.filter { playlist.videoPaths.contains(it.path) }
                    val playlistAudio = audioItems.filter { playlist.videoPaths.contains(it.path) }
                    val totalDurationMs = if (playlist.isAudio) playlistAudio.sumOf { it.durationMs } else playlistVideos.sumOf { it.durationMs }
                    val totalSizeBytes = if (playlist.isAudio) playlistAudio.sumOf { it.sizeBytes } else playlistVideos.sumOf { it.sizeBytes }
                    val resolution = playlistVideos.map { it.resolution }.firstOrNull { it.isNotBlank() } ?: ""
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Permanent Online Field for Online Playlist folders:
                        if (playlist.isOnlineFolder) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(if (isDark) Color(0xFF064E3B).copy(alpha = 0.70f) else Color(0xFFD1FAE5))
                                    .border(1.dp, if (isDark) Color(0xFF10B981) else Color(0xFF059669), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyledIcon(
                                        imageVector = Icons.Filled.Cloud,
                                        contentDescription = "Online",
                                        tint = if (isDark) Color(0xFF34D399) else Color(0xFF065F46),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Online",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color(0xFF34D399) else Color(0xFF065F46)
                                    )
                                }
                            }
                        }
                        if (visibleFields.showVideoCount) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(1.dp, if (isDark) Neutral.D334155 else Neutral.E2E8F0, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyledIcon(
                                        imageVector = if (playlist.isAudio) Icons.Filled.MusicNote else Icons.Outlined.Movie,
                                        contentDescription = null,
                                        tint = AccentSkyBlue,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (playlist.isAudio) "${playlist.videoPaths.size} Audio" else "${playlist.videoPaths.size} Videos",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText
                                    )
                                }
                            }
                        }
                        if (visibleFields.showDuration && totalDurationMs > 0L) {
                            MetaPill(text = formatDuration(totalDurationMs), primaryText = primaryText, secondaryText = secondaryText, isDark = isDark)
                        }
                        if (visibleFields.showResolution && resolution.isNotBlank()) {
                            MetaPill(text = resolution, primaryText = primaryText, secondaryText = secondaryText, isDark = isDark)
                        }
                        if (visibleFields.showDate) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(1.dp, if (isDark) Neutral.D334155 else Neutral.E2E8F0, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(text = playlist.formattedDate, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun MetaPill(text: String, primaryText: Color, secondaryText: Color, isDark: Boolean) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(8.dp))
            .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
            .border(1.dp, if (isDark) Neutral.D334155 else Neutral.E2E8F0, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
    }
}
