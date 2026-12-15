package com.example.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.util.FolderDateUtils
import com.example.util.PrivateVaultManager
import androidx.compose.foundation.layout.ColumnScope

/**
 * Video folders and Audio folders selection cards inside FoldersSettingsTabContent.
 * Feature: Folders & Vault Settings. Entry point: FoldersSettingsTabContent (settings/folders/FoldersSettingsTab.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun ColumnScope.FoldersSettingsVideoAndAudioSections(
    state: FoldersSettingsTabState,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color
) {
            val expressiveFolders = com.example.ui.components.LocalMaterial3Expressive.current
            // ================= SECTION 1: VIDEO FOLDERS ================= //
            if (!expressiveFolders) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    StyledIcon(imageVector = Icons.Outlined.Videocam,
                        contentDescription = null,
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "VIDEO FOLDERS (${state.videoFolders.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryText,
                        letterSpacing = 0.5.sp
                    )
                }
            } else {
                ExpressiveSectionHeader(
                    title = "VIDEO FOLDERS (${state.videoFolders.size})",
                    isDark = isDark,
                    titleColor = secondaryText,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            if (state.isLoadingFolders && state.videoFolders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp)
                        .liquidGlassOr(
                            enabled = LocalLiquidGlass.current,
                            shape = RoundedCornerShape(if (expressiveFolders) 24.dp else 18.dp),
                            fallbackBg = cardBg,
                            fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                            borderColor = borderColor,
                            isDark = isDark
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        color = AccentSkyBlue,
                        strokeWidth = 2.5.dp
                    )
                }
            } else if (state.videoFolders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassOr(
                            enabled = LocalLiquidGlass.current,
                            shape = RoundedCornerShape(if (expressiveFolders) 24.dp else 18.dp),
                            fallbackBg = cardBg,
                            fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                            borderColor = borderColor,
                            isDark = isDark
                        )
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No video folders detected",
                        fontSize = 13.5.sp,
                        color = secondaryText
                    )
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing()),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    state.videoFolders.forEachIndexed { index, folder ->
                        val segShape = rememberSegmentShape(segmentPositionFor(index, state.videoFolders.size), originalCorner = 18.dp)
                        key(folder.id) {
                            val isBlocked = state.blockedVideoIds.contains(folder.id)
                            val isPrivate = PrivateVaultManager.isFolderPrivate(folder.id) || PrivateVaultManager.isFolderPrivate(folder.path)
                            val createdDateMillis = FolderDateUtils.getFolderCreatedDateMillis(folder.path, folder.lastModifiedDate)
                            val createdDateStr = FolderDateUtils.formatCreatedDate(createdDateMillis)

                            val isSelectionActive = (state.selectionMode != FolderSettingsSelectionMode.NONE)
                            val isChecked = when (state.selectionMode) {
                                FolderSettingsSelectionMode.BLOCK_LIST -> state.selectedBlockVideos.contains(folder.id)
                                FolderSettingsSelectionMode.PRIVATE_VAULT -> state.selectedVaultVideos.contains(folder.id)
                                FolderSettingsSelectionMode.NONE -> false
                            }
                            val isSelectable = if (state.selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT) !isPrivate else true

                            FolderMetadataCard(
                                isDark = isDark,
                                name = folder.name,
                                countText = "${folder.allVideosCount} Videos",
                                sizeText = folder.formattedSize,
                                createdDateText = "Created: $createdDateStr",
                                isCustom = folder.isCustom,
                                glyphType = FolderGlyphType.VIDEO,
                                statusBadge = if (isBlocked) "Blocked" else if (isPrivate) "Private" else null,
                                isSelectionMode = isSelectionActive,
                                isSelected = isChecked,
                                isSelectable = isSelectable,
                                selectionTint = if (state.selectionMode == FolderSettingsSelectionMode.BLOCK_LIST) Color(0xFFEF4444) else AccentSkyBlue,
                                shape = segShape,
                                onCardClick = {
                                    if (state.selectionMode == FolderSettingsSelectionMode.BLOCK_LIST) {
                                        if (state.selectedBlockVideos.contains(folder.id)) {
                                            state.selectedBlockVideos.remove(folder.id)
                                        } else {
                                            state.selectedBlockVideos.add(folder.id)
                                        }
                                    } else if (state.selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT && isSelectable) {
                                        if (state.selectedVaultVideos.contains(folder.id)) {
                                            state.selectedVaultVideos.remove(folder.id)
                                        } else {
                                            state.selectedVaultVideos.add(folder.id)
                                        }
                                    }
                                },
                                cardBg = cardBg,
                                borderColor = borderColor,
                                primaryText = primaryText,
                                secondaryText = secondaryText
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // ================= SECTION 2: AUDIO FOLDERS ================= //
            if (!expressiveFolders) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    StyledIcon(imageVector = Icons.Outlined.MusicNote,
                        contentDescription = null,
                        tint = AccentPink,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "AUDIO FOLDERS (${state.audioFolders.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryText,
                        letterSpacing = 0.5.sp
                    )
                }
            } else {
                ExpressiveSectionHeader(
                    title = "AUDIO FOLDERS (${state.audioFolders.size})",
                    isDark = isDark,
                    titleColor = secondaryText,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            if (state.isLoadingFolders && state.audioFolders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp)
                        .liquidGlassOr(
                            enabled = LocalLiquidGlass.current,
                            shape = RoundedCornerShape(if (expressiveFolders) 24.dp else 18.dp),
                            fallbackBg = cardBg,
                            fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                            borderColor = borderColor,
                            isDark = isDark
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        color = AccentPink,
                        strokeWidth = 2.5.dp
                    )
                }
            } else if (state.audioFolders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassOr(
                            enabled = LocalLiquidGlass.current,
                            shape = RoundedCornerShape(if (expressiveFolders) 24.dp else 18.dp),
                            fallbackBg = cardBg,
                            fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                            borderColor = borderColor,
                            isDark = isDark
                        )
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No audio folders detected",
                        fontSize = 13.5.sp,
                        color = secondaryText
                    )
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing()),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    state.audioFolders.forEachIndexed { index, folder ->
                        val segShape = rememberSegmentShape(segmentPositionFor(index, state.audioFolders.size), originalCorner = 18.dp)
                        key(folder.path) {
                            val isBlocked = state.blockedAudioPaths.contains(folder.path)
                            val isPrivate = PrivateVaultManager.isFolderPrivate(folder.path)
                            val createdDateMillis = FolderDateUtils.getFolderCreatedDateMillis(folder.path, folder.dateModified * 1000L)
                            val createdDateStr = FolderDateUtils.formatCreatedDate(createdDateMillis)

                            val isSelectionActive = (state.selectionMode != FolderSettingsSelectionMode.NONE)
                            val isChecked = when (state.selectionMode) {
                                FolderSettingsSelectionMode.BLOCK_LIST -> state.selectedBlockAudios.contains(folder.path)
                                FolderSettingsSelectionMode.PRIVATE_VAULT -> state.selectedVaultAudios.contains(folder.path)
                                FolderSettingsSelectionMode.NONE -> false
                            }
                            val isSelectable = if (state.selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT) !isPrivate else true

                            FolderMetadataCard(
                                isDark = isDark,
                                name = folder.name,
                                countText = "${folder.trackCount} Tracks",
                                sizeText = folder.formattedSize,
                                createdDateText = "Created: $createdDateStr",
                                isCustom = false,
                                glyphType = FolderGlyphType.AUDIO,
                                statusBadge = if (isBlocked) "Blocked" else if (isPrivate) "Private" else null,
                                isSelectionMode = isSelectionActive,
                                isSelected = isChecked,
                                isSelectable = isSelectable,
                                selectionTint = if (state.selectionMode == FolderSettingsSelectionMode.BLOCK_LIST) Color(0xFFEF4444) else AccentPink,
                                shape = segShape,
                                onCardClick = {
                                    if (state.selectionMode == FolderSettingsSelectionMode.BLOCK_LIST) {
                                        if (state.selectedBlockAudios.contains(folder.path)) {
                                            state.selectedBlockAudios.remove(folder.path)
                                        } else {
                                            state.selectedBlockAudios.add(folder.path)
                                        }
                                    } else if (state.selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT && isSelectable) {
                                        if (state.selectedVaultAudios.contains(folder.path)) {
                                            state.selectedVaultAudios.remove(folder.path)
                                        } else {
                                            state.selectedVaultAudios.add(folder.path)
                                        }
                                    }
                                },
                                cardBg = cardBg,
                                borderColor = borderColor,
                                primaryText = primaryText,
                                secondaryText = secondaryText
                            )
                        }
                    }
                }
            }

}
