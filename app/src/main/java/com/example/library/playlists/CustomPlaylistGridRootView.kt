package com.example.ui.screens

import com.example.ui.theme.Neutral

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ExpressiveConnectedTabBar
import com.example.ui.components.ExpressiveIconBadge
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.bounceClick
import com.example.ui.components.expressiveListSpacing
import com.example.ui.components.liquidGlassEdge
import com.example.ui.components.segmentPositionFor
import com.example.ui.components.LayoutMode
import androidx.compose.ui.text.style.TextAlign
import com.example.ui.components.StyledIcon
import com.example.ui.theme.AccentGradient
import com.example.util.PlaylistManager


/**
 * Playlist root folder list/grid view & Video/Audio tab toggle extracted from [CustomPlaylistsTabContent].
 * Feature: Custom Playlists tab (`CustomPlaylistsTabContent`).
 * Entry point: `library/playlists/CustomPlaylistsTab.kt`.
 * Documented in: `brain/categories/library-playlists-history-vault.md`.
 */
@Composable
internal fun CustomPlaylistsTabState.CustomPlaylistGridRootView() {
// ==========================================
// PLAYLISTS ROOT LIST
// ==========================================
Column(
    modifier = Modifier.fillMaxSize()
) {
    Spacer(modifier = Modifier.height(12.dp))

    // Media Type Tabs: "Video" (FIRST) | "Audio" (SECOND)
    if (!LocalMaterial3Expressive.current) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.7f) else Neutral.E2E8F0.copy(alpha = 0.8f))
                .border(1.dp, borderColor, CircleShape)
                .padding(4.dp)
        ) {
            val isVideoTab = selectedMediaTab == "VIDEO"
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(if (isVideoTab) AccentGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { selectedMediaTab = "VIDEO" },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Movie,
                        contentDescription = null,
                        tint = if (isVideoTab) Color.White else secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Video",
                        fontSize = 13.5.sp,
                        fontWeight = if (isVideoTab) FontWeight.Bold else FontWeight.Medium,
                        color = if (isVideoTab) Color.White else secondaryText
                    )
                }
            }

            val isAudioTab = selectedMediaTab == "AUDIO"
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(if (isAudioTab) AccentGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { selectedMediaTab = "AUDIO" },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    StyledIcon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = if (isAudioTab) Color.White else secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Audio",
                        fontSize = 13.5.sp,
                        fontWeight = if (isAudioTab) FontWeight.Bold else FontWeight.Medium,
                        color = if (isAudioTab) Color.White else secondaryText
                    )
                }
            }
        }
    } else {
        ExpressiveConnectedTabBar(
            items = listOf("VIDEO", "AUDIO"),
            selectedItem = selectedMediaTab,
            label = { if (it == "VIDEO") "Video" else "Audio" },
            isDark = isDark,
            borderColor = borderColor,
            idleBg = if (isDark) Neutral.D1E293B.copy(alpha = 0.7f) else Neutral.E2E8F0.copy(alpha = 0.8f),
            icon = { tab, isSelected ->
                StyledIcon(
                    imageVector = if (tab == "VIDEO") Icons.Outlined.Movie else Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else secondaryText,
                    modifier = Modifier.size(18.dp)
                )
            },
            onSelect = { selectedMediaTab = it }
        )
    }

    Spacer(modifier = Modifier.height(14.dp))

    if (!isPlaylistSelection) {
        // Normal Action Bar (Count and + New Playlist)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${filteredPlaylists.size} ${if (selectedMediaTab == "AUDIO") "audio" else "video"} playlist${if (filteredPlaylists.size != 1) "s" else ""}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = secondaryText
            )

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(AccentGradient)
                    .clickable { playlistSheetStage = 1 }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Create",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "New Playlist",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }

    // Playlists List (wait until initial load finishes so empty placeholder never flashes)
    if (playlistsLoaded && sortedPlaylists.isEmpty()) {
        val expressiveEmpty = LocalMaterial3Expressive.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(bottom = 96.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (expressiveEmpty) {
                    ExpressiveIconBadge(
                        icon = Icons.Outlined.PlaylistPlay,
                        isDark = isDark,
                        size = 64.dp,
                        iconSize = 32.dp
                    )
                } else {
                    StyledIcon(
                        imageVector = Icons.Outlined.PlaylistPlay,
                        contentDescription = null,
                        tint = secondaryText.copy(alpha = 0.5f),
                        modifier = Modifier.size(54.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = if (searchQuery.isBlank()) "No playlists created yet" else "No playlists matching \"$searchQuery\"",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tap 'Create Playlist' to organize ${if (selectedMediaTab == "AUDIO") "audio tracks" else "videos"} into custom collections",
                    fontSize = 12.sp,
                    color = secondaryText,
                    textAlign = TextAlign.Center
                )
                if (searchQuery.isBlank()) {
                    Spacer(modifier = Modifier.height(18.dp))
                    val createBtnShape = if (expressiveEmpty) CircleShape else RoundedCornerShape(14.dp)
                    Box(
                        modifier = Modifier
                            .clip(createBtnShape)
                            .background(AccentGradient)
                            .then(if (LocalLiquidGlass.current) Modifier.background(com.example.ui.components.liquidGlassSheenBrush(isDark), createBtnShape) else Modifier)
                            .liquidGlassEdge(createBtnShape, isDark)
                            .bounceClick(scaleDown = 0.94f) { playlistSheetStage = 1 }
                            .padding(horizontal = 20.dp, vertical = 11.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyledIcon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "New",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Create Playlist",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    } else {
        if (folderLayoutMode == LayoutMode.GRID) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = if (isPlaylistSelection) 120.dp else 140.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = sortedPlaylists,
                    key = { "pl_grid_${it.id}" }
                ) { pl ->
                    val isSelected = selectedPlaylistIds.contains(pl.id)
                    val isRenamingThisPl = renamingPlaylistId == pl.id
                    PlaylistCard(
                        playlist = pl,
                        isDark = isDark,
                        visibleFields = folderVisibleFields,
                        videoItems = allLibraryVideos,
                        audioItems = allAudioTracks,
                        isSelected = isSelected,
                        isRenaming = isRenamingThisPl,
                        onConfirmRename = { newName ->
                            if (newName.isNotBlank()) {
                                PlaylistManager.renamePlaylist(context, pl.id, newName)
                                refreshPlaylists()
                                Toast.makeText(context, "Playlist renamed to $newName", Toast.LENGTH_SHORT).show()
                            }
                            renamingPlaylistId = null
                            selectedPlaylistIds.clear()
                        },
                        onCancelRename = { renamingPlaylistId = null },
                        onClick = {
                            if (isPlaylistSelection && com.example.util.FavouritesFolder.isFavouritesId(pl.id)) return@PlaylistCard
                            if (isPlaylistSelection) {
                                if (selectedPlaylistIds.contains(pl.id)) {
                                    selectedPlaylistIds.remove(pl.id)
                                } else {
                                    selectedPlaylistIds.add(pl.id)
                                }
                            } else {
                                setSelectedPl(pl)
                            }
                        },
                        onLongClick = {
                            if (com.example.util.FavouritesFolder.isFavouritesId(pl.id)) return@PlaylistCard
                            if (selectedPlaylistIds.contains(pl.id)) {
                                selectedPlaylistIds.remove(pl.id)
                            } else {
                                selectedPlaylistIds.add(pl.id)
                            }
                        }
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = if (isPlaylistSelection) 120.dp else 140.dp),
                verticalArrangement = Arrangement.spacedBy(expressiveListSpacing())
            ) {
                itemsIndexed(
                    items = sortedPlaylists,
                    key = { _, it -> "pl_list_${it.id}" }
                ) { idx, pl ->
                    val isSelected = selectedPlaylistIds.contains(pl.id)
                    val isRenamingThisPl = renamingPlaylistId == pl.id
                    PlaylistCard(
                        playlist = pl,
                        isDark = isDark,
                        visibleFields = folderVisibleFields,
                        videoItems = allLibraryVideos,
                        audioItems = allAudioTracks,
                        isSelected = isSelected,
                        isRenaming = isRenamingThisPl,
                        onConfirmRename = { newName ->
                            if (newName.isNotBlank()) {
                                PlaylistManager.renamePlaylist(context, pl.id, newName)
                                refreshPlaylists()
                                Toast.makeText(context, "Playlist renamed to $newName", Toast.LENGTH_SHORT).show()
                            }
                            renamingPlaylistId = null
                            selectedPlaylistIds.clear()
                        },
                        onCancelRename = { renamingPlaylistId = null },
                        segmentPosition = segmentPositionFor(idx, sortedPlaylists.size),
                        onClick = {
                            if (isPlaylistSelection && com.example.util.FavouritesFolder.isFavouritesId(pl.id)) return@PlaylistCard
                            if (isPlaylistSelection) {
                                if (selectedPlaylistIds.contains(pl.id)) {
                                    selectedPlaylistIds.remove(pl.id)
                                } else {
                                    selectedPlaylistIds.add(pl.id)
                                }
                            } else {
                                setSelectedPl(pl)
                            }
                        },
                        onLongClick = {
                            if (com.example.util.FavouritesFolder.isFavouritesId(pl.id)) return@PlaylistCard
                            if (selectedPlaylistIds.contains(pl.id)) {
                                selectedPlaylistIds.remove(pl.id)
                            } else {
                                selectedPlaylistIds.add(pl.id)
                            }
                        }
                    )
                }
            }
        }
    }
}
}
