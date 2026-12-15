package com.example.ui.components

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentMid
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.util.FolderBlockListManager
import com.example.util.PrivateVaultManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.State
import androidx.compose.foundation.layout.ColumnScope

/**
 * Storage & Duplicate Cleaner launcher, expandable Block List card, and Private Vault card.
 * Feature: Folders & Vault Settings. Entry point: FoldersSettingsTabContent (settings/folders/FoldersSettingsTab.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun ColumnScope.FoldersSettingsBlockAndVaultSections(
    state: FoldersSettingsTabState,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    glassBlurTransparency: Float
) {
    val expressiveFolders = com.example.ui.components.LocalMaterial3Expressive.current
            // ================= SECTION 2b: DUPLICATE & STORAGE CLEANER ================= //
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassOr(
                        enabled = LocalLiquidGlass.current,
                        shape = RoundedCornerShape(if (expressiveFolders) 24.dp else 22.dp),
                        fallbackBg = cardBg,
                        fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                        borderColor = borderColor,
                        isDark = isDark
                    )
                    .clickable { state.showStorageCleanerSheet = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(com.example.ui.components.expressiveIconShape(CircleShape))
                                .background(AccentSkyBlue.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            com.example.ui.components.StyledIcon(
                                drawableRes = com.example.R.drawable.viaura_broom,
                                contentDescription = "Storage Cleaner",
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Duplicate & Storage Cleaner",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText
                            )
                            Text(
                                text = "Find duplicate, similar, or large watched files & free space",
                                fontSize = 11.5.sp,
                                color = secondaryText
                            )
                        }
                    }
                    Text(
                        text = "Scan",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentSkyBlue
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ================= SECTION 3: BLOCK LIST CARD (M3E GLASS) ================= //
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassOr(
                        enabled = LocalLiquidGlass.current,
                        shape = RoundedCornerShape(if (expressiveFolders) 24.dp else 22.dp),
                        fallbackBg = cardBg,
                        fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                        borderColor = borderColor,
                        isDark = isDark
                    )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header with min 56dp height and 48dp+ interactive area
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.isBlockListExpanded = !state.isBlockListExpanded }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(com.example.ui.components.expressiveIconShape(CircleShape))
                                    .background(Color(0xFFEF4444).copy(alpha = if (expressiveFolders) 0.16f else 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(imageVector = Icons.Outlined.Block,
                                    contentDescription = null,
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(if (expressiveFolders) 21.dp else 22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "BLOCK LIST",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText
                                )
                                Text(
                                    text = if (state.totalBlockedCount > 0) "${state.totalBlockedCount} folder(s) blocked" else "No folders blocked",
                                    fontSize = 12.sp,
                                    color = secondaryText
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(imageVector = if (state.isBlockListExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (state.isBlockListExpanded) "Collapse" else "Expand",
                                tint = secondaryText,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = state.isBlockListExpanded,
                        enter = fadeIn(animationSpec = tween(200)),
                        exit = fadeOut(animationSpec = tween(200))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 16.dp)
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.padding(bottom = 14.dp),
                                color = borderColor.copy(alpha = 0.6f)
                            )

                            // Action button: Sleek & rounded 22dp corners
                            val isCurrentlySelectingBlock = (state.selectionMode == FolderSettingsSelectionMode.BLOCK_LIST)
                            if (isCurrentlySelectingBlock) {
                                val totalSelected = state.totalBlockSelected
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { state.exitSelectionMode() },
                                        modifier = Modifier.height(44.dp),
                                        shape = RoundedCornerShape(22.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
                                    ) {
                                        Text("Cancel", color = secondaryText, fontSize = 13.sp)
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(AccentGradient)
                                            .clickable { state.applyBlockListChanges() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            StyledIcon(imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Confirm Block List ($totalSelected)",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(AccentSkyBlue.copy(alpha = 0.15f))
                                        .border(1.dp, AccentSkyBlue.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                                        .clickable { state.enterBlockListSelection() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StyledIcon(imageVector = Icons.Outlined.Block,
                                            contentDescription = null,
                                            tint = AccentSkyBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Select Folders to Block",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AccentSkyBlue
                                        )
                                    }
                                }
                            }

                            if (state.totalBlockedCount > 0) {
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "CURRENTLY BLOCKED",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = secondaryText,
                                    letterSpacing = 0.5.sp,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // List blocked video folders
                                    state.videoFolders.filter { state.blockedVideoIds.contains(it.id) }.forEach { folder ->
                                        key("block_v_${folder.id}") {
                                            BlockedFolderRowItem(
                                                isDark = isDark,
                                                name = folder.name,
                                                typeLabel = "Video • ${folder.allVideosCount} items",
                                                isAudio = false,
                                                primaryText = primaryText,
                                                secondaryText = secondaryText,
                                                onUnblock = {
                                                    state.coroutineScope.launch {
                                                        FolderBlockListManager.unblockVideoFolder(state.context, folder.id)
                                                        Toast.makeText(state.context, "Unblocked ${folder.name}", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    // List blocked audio folders
                                    state.audioFolders.filter { state.blockedAudioPaths.contains(it.path) }.forEach { folder ->
                                        key("block_a_${folder.path}") {
                                            BlockedFolderRowItem(
                                                isDark = isDark,
                                                name = folder.name,
                                                typeLabel = "Audio • ${folder.trackCount} items",
                                                isAudio = true,
                                                primaryText = primaryText,
                                                secondaryText = secondaryText,
                                                onUnblock = {
                                                    state.coroutineScope.launch {
                                                        FolderBlockListManager.unblockAudioFolder(state.context, folder.path)
                                                        Toast.makeText(state.context, "Unblocked ${folder.name}", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ================= SECTION 4: PRIVATE VAULT CARD (M3E GLASS) ================= //
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassOr(
                        enabled = LocalLiquidGlass.current,
                        shape = RoundedCornerShape(if (expressiveFolders) 24.dp else 22.dp),
                        fallbackBg = cardBg,
                        fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                        borderColor = borderColor,
                        isDark = isDark
                    )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header with min 56dp height and 48dp+ interactive area
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.isPrivateVaultExpanded = !state.isPrivateVaultExpanded }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(com.example.ui.components.expressiveIconShape(CircleShape))
                                    .background(
                                        if (PrivateVaultManager.isSetup(state.context)) {
                                            if (state.isVaultAuthenticated) AccentSkyBlue.copy(alpha = if (expressiveFolders) 0.16f else 0.15f)
                                            else AccentMid.copy(alpha = if (expressiveFolders) 0.16f else 0.15f)
                                        } else Neutral.S94A3B8.copy(alpha = if (expressiveFolders) 0.16f else 0.15f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(imageVector = if (!PrivateVaultManager.isSetup(state.context)) Icons.Outlined.Lock
                                    else if (state.isVaultAuthenticated) Icons.Filled.LockOpen
                                    else Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = if (!PrivateVaultManager.isSetup(state.context)) secondaryText
                                    else if (state.isVaultAuthenticated) AccentSkyBlue
                                    else AccentMid,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "PRIVATE VAULT",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText
                                )
                                Text(
                                    text = if (!PrivateVaultManager.isSetup(state.context)) "Tap to set up password"
                                    else if (state.isVaultAuthenticated) "Unlocked • ${state.privateFolders.size} folder(s) protected"
                                    else "Locked with password",
                                    fontSize = 12.sp,
                                    color = secondaryText
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(imageVector = if (state.isPrivateVaultExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (state.isPrivateVaultExpanded) "Collapse" else "Expand",
                                tint = secondaryText,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = state.isPrivateVaultExpanded,
                        enter = fadeIn(animationSpec = tween(200)),
                        exit = fadeOut(animationSpec = tween(200))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 16.dp)
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.padding(bottom = 14.dp),
                                color = borderColor.copy(alpha = 0.6f)
                            )

                            if (!PrivateVaultManager.isSetup(state.context)) {
                                // Vault Setup Prompt with sleek 22dp corners
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(AccentGradient)
                                        .clickable { state.showVaultSetupSheet = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StyledIcon(imageVector = Icons.Default.Security,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Set Up Private Vault",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            } else if (!state.isVaultAuthenticated) {
                                // Vault Unlock Button with sleek 22dp corners
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Brush.linearGradient(listOf(AccentMid, AccentSkyBlue)))
                                        .clickable { state.showVaultUnlockSheet = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StyledIcon(imageVector = Icons.Filled.LockOpen,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Unlock Vault with Password",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            } else {
                                // Vault Unlocked State: Action Buttons
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    val isCurrentlySelectingVault = (state.selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT)
                                    if (isCurrentlySelectingVault) {
                                        val totalSelected = state.totalVaultSelected
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { state.exitSelectionMode() },
                                                modifier = Modifier.height(44.dp),
                                                shape = RoundedCornerShape(22.dp),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
                                            ) {
                                                Text("Cancel", color = secondaryText, fontSize = 13.sp)
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(44.dp)
                                                    .clip(RoundedCornerShape(22.dp))
                                                    .background(AccentGradient)
                                                    .clickable { state.applyVaultChanges() },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    StyledIcon(imageVector = Icons.Outlined.Lock,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "Confirm Vault ($totalSelected)",
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(44.dp)
                                                    .clip(RoundedCornerShape(22.dp))
                                                    .background(AccentSkyBlue.copy(alpha = 0.15f))
                                                    .border(1.dp, AccentSkyBlue.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                                                    .clickable { state.enterVaultSelection() },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    StyledIcon(imageVector = Icons.Outlined.Lock,
                                                        contentDescription = null,
                                                        tint = AccentSkyBlue,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "Select Folders for Vault",
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = AccentSkyBlue
                                                    )
                                                }
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .height(44.dp)
                                                    .clip(RoundedCornerShape(22.dp))
                                                    .background(cardBg)
                                                    .border(1.dp, borderColor, RoundedCornerShape(22.dp))
                                                    .clickable {
                                                        PrivateVaultManager.clearSession()
                                                        Toast.makeText(state.context, "Vault Locked", Toast.LENGTH_SHORT).show()
                                                    }
                                                    .padding(horizontal = 14.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    StyledIcon(imageVector = Icons.Filled.Lock,
                                                        contentDescription = null,
                                                        tint = secondaryText,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(text = "Lock", fontSize = 12.5.sp, color = secondaryText, fontWeight = FontWeight.Medium)
                                                }
                                            }
                                        }
                                    }

                                    if (state.privateFolders.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Text(
                                            text = "PROTECTED VAULT FOLDERS (${state.privateFolders.size})",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = secondaryText,
                                            letterSpacing = 0.5.sp,
                                            modifier = Modifier.padding(bottom = 8.dp)
                                        )

                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            state.privateFolders.forEach { privFolder ->
                                                key("vault_${privFolder.id}") {
                                                    PrivateFolderItemCard(
                                                        isDark = isDark,
                                                        folder = privFolder,
                                                        cardBg = cardBg,
                                                        borderColor = borderColor,
                                                        primaryText = primaryText,
                                                        secondaryText = secondaryText,
                                                        onRestore = {
                                                            state.isOperating = true
                                                            state.operationActionText = "Restoring folder from Vault..."
                                                            state.operationProgressFraction = 0f
                                                            state.operationCurrentItemName = privFolder.name
                                                            state.operationCompletedCount = 0
                                                            state.operationTotalCount = 1
                                                            state.operationIsMove = true
                                                            state.operationIsDelete = false

                                                            state.coroutineScope.launch {
                                                                val ok = PrivateVaultManager.restorePrivateFolder(
                                                                    context = state.context,
                                                                    privateFolder = privFolder
                                                                ) { fraction, _, _, name ->
                                                                    state.operationProgressFraction = fraction
                                                                    state.operationCurrentItemName = name
                                                                }
                                                                state.operationProgressFraction = 1f
                                                                delay(200)
                                                                state.isOperating = false
                                                                if (ok) {
                                                                    Toast.makeText(state.context, "Restored ${privFolder.name} successfully", Toast.LENGTH_SHORT).show()
                                                                    state.refreshFolderLists()
                                                                } else {
                                                                    Toast.makeText(state.context, "Failed to restore ${privFolder.name}", Toast.LENGTH_SHORT).show()
                                                                }
                                                            }
                                                        }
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
            }
            Spacer(modifier = Modifier.height(60.dp))
}
