package com.example.ui.screens

/**
 * Slash ('/') quick finder UI for playlists, folders, and unlocked private vault folders.
 * Feature: Home Slash Search. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentMid
import com.example.ui.components.StyledIcon
import com.example.ui.components.FolderGlyphType
import androidx.compose.material.icons.outlined.LockOpen
import com.example.util.PrivateFolder
import com.example.util.PrivateMediaType
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Storage
import com.example.util.CustomPlaylist
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ModernFolderIcon
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SlashPlaylistFinderContent(
    searchQuery: String,
    rawSlashTerm: String,
    matchedPlaylists: List<CustomPlaylist>,
    matchedFolders: List<VideoFolder>,
    matchedPrivateFolders: List<PrivateFolder> = emptyList(),
    allVideos: List<VideoItem>,
    isDark: Boolean,
    onOpenPlaylist: (CustomPlaylist) -> Unit,
    onPlaylistLongClick: (CustomPlaylist) -> Unit = {},
    onOpenFolder: (VideoFolder) -> Unit,
    onOpenPrivateFolder: (PrivateFolder) -> Unit = {},
    onCreatePlaylist: (String) -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = LIST_TOP_GAP, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Mode Header Tag
        item(contentType = "search_banner") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AccentMid.copy(alpha = if (isDark) 0.15f else 0.10f))
                    .border(1.dp, AccentMid.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(AccentGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "/",
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PLAYLIST & FOLDER FINDER",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentMid
                    )
                    Text(
                        text = if (rawSlashTerm.isBlank()) "Showing all custom playlists and storage folders"
                        else "Filtering playlists and folders matching \"$rawSlashTerm\"",
                        fontSize = 11.sp,
                        color = secondaryText
                    )
                }
            }
        }

        // 0. Private Vault Folders (if authenticated or unlocked via slash password)
        if (matchedPrivateFolders.isNotEmpty()) {
            item(contentType = "section_header_private") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.LockOpen,
                        contentDescription = null,
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "PRIVATE VAULT FOLDERS (${matchedPrivateFolders.size})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryText,
                        letterSpacing = 0.8.sp
                    )
                }
            }

            items(
                items = matchedPrivateFolders,
                key = { "slash_priv_${it.id}" },
                contentType = { "private_folder_card" }
            ) { privFolder ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isDark) Color(0xFF1E1B4B).copy(alpha = 0.7f) else Color(0xFFEEF2FF))
                        .border(1.dp, AccentMid.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .clickable { onOpenPrivateFolder(privFolder) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModernFolderIcon(
                        isDark = isDark,
                        size = 44.dp,
                        isCustom = true,
                        glyphType = if (privFolder.mediaType == PrivateMediaType.AUDIO) FolderGlyphType.AUDIO else FolderGlyphType.VIDEO,
                        showBadge = false
                    )

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = privFolder.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${privFolder.itemCount} ${if (privFolder.mediaType == PrivateMediaType.VIDEO) "Videos" else "Tracks"} • ${privFolder.formattedSize} • Created: ${privFolder.formattedDate}",
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }

                    StyledIcon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
                        contentDescription = "Open Private Folder",
                        tint = secondaryText.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // 1. Playlists Section
        if (matchedPlaylists.isNotEmpty()) {
            item(contentType = "section_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.PlaylistPlay,
                        contentDescription = null,
                        tint = AccentMid,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "PLAYLISTS (${matchedPlaylists.size})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryText,
                        letterSpacing = 0.8.sp
                    )
                }
            }

            items(
                items = matchedPlaylists,
                key = { "slash_pl_${it.id}" },
                contentType = { "playlist_card" }
            ) { playlist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isDark) Color(0xFF1E1B4B).copy(alpha = 0.6f) else Color(0xFFEEF2FF))
                        .border(1.dp, AccentMid.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .combinedClickable(
                            onClick = { onOpenPlaylist(playlist) },
                            onLongClick = { onPlaylistLongClick(playlist) }
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModernFolderIcon(
                        isDark = isDark,
                        size = 44.dp,
                        isCustom = true,
                        showBadge = false,
                        showVideoGlyph = false,
                        iconKind = if (playlist.isAudio) com.example.ui.components.FolderIconKind.PLAYLIST_AUDIO else com.example.ui.components.FolderIconKind.PLAYLIST_VIDEO
                    )

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${playlist.videoPaths.size} Videos • ${playlist.formattedDate}",
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AccentGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Open Playlist",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // 2. Storage Folders Section
        if (matchedFolders.isNotEmpty()) {
            item(contentType = "section_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "STORAGE FOLDERS (${matchedFolders.size})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryText,
                        letterSpacing = 0.8.sp
                    )
                }
            }

            items(
                items = matchedFolders,
                key = { "slash_folder_${it.id}_${it.path}" },
                contentType = { "folder_card" }
            ) { folder ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.6f) else Neutral.F8FAFC)
                        .border(1.dp, borderColor.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .clickable { onOpenFolder(folder) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModernFolderIcon(
                        isDark = isDark,
                        size = 44.dp,
                        isCustom = folder.isCustom,
                        showBadge = false,
                        showVideoGlyph = false
                    )

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folder.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${folder.videoCount} Videos • ${folder.formattedSize}",
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }

                    StyledIcon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
                        contentDescription = "Open Folder",
                        tint = secondaryText.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Empty State if neither found
        if (matchedPlaylists.isEmpty() && matchedFolders.isEmpty() && matchedPrivateFolders.isEmpty()) {
            item(contentType = "empty_state") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0),
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.PlaylistAdd,
                                contentDescription = null,
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (rawSlashTerm.isNotBlank()) "No playlist or folder named \"/$rawSlashTerm\"" else "No playlists created yet",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Type any folder name after / (e.g. /Op Anime) to jump directly into it.",
                            fontSize = 12.sp,
                            color = secondaryText,
                            textAlign = TextAlign.Center
                        )

                        if (rawSlashTerm.isNotBlank()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            androidx.compose.material3.Button(
                                onClick = { onCreatePlaylist(rawSlashTerm) },
                                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AccentGradient)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                                ) {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Create \"$rawSlashTerm\" Playlist",
                                        fontSize = 13.sp,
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
}
