package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import com.example.ui.i18n.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.util.PrivateVaultManager

/**
 * Folders, Block List, Private Vault & Storage Cleaner settings tab orchestrating selection banner, folder lists, vault cards, and bottom sheets.
 * Feature: Folders & Vault Settings. Entry point: FoldersSettingsTabContent.
 * Documented in: brain/categories/settings.md.
 */

enum class FolderSettingsSelectionMode {
    NONE,
    BLOCK_LIST,
    PRIVATE_VAULT
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersSettingsTabContent(
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    glassBlurTransparency: Float = 85f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state = rememberFoldersSettingsTabState()

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = tween(220, easing = FastOutSlowInEasing))
        ) {
            // ================= IN-PLACE SELECTION HEADER BANNER ================= //
            AnimatedVisibility(
                visible = state.selectionMode != FolderSettingsSelectionMode.NONE,
                enter = slideInVertically(animationSpec = tween(200)) { -it } + fadeIn(animationSpec = tween(200)),
                exit = slideOutVertically(animationSpec = tween(200)) { -it } + fadeOut(animationSpec = tween(200))
            ) {
                val isBlockMode = (state.selectionMode == FolderSettingsSelectionMode.BLOCK_LIST)
                val totalSelected = if (isBlockMode) state.totalBlockSelected else state.totalVaultSelected

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (isBlockMode) Color(0xFFEF4444).copy(alpha = 0.12f)
                            else AccentSkyBlue.copy(alpha = 0.15f)
                        )
                        .border(
                            1.5.dp,
                            if (isBlockMode) Color(0xFFEF4444).copy(alpha = 0.45f)
                            else AccentSkyBlue.copy(alpha = 0.55f),
                            RoundedCornerShape(20.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (isBlockMode) Color(0xFFEF4444) else AccentSkyBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(imageVector = if (isBlockMode) Icons.Outlined.Block else Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (isBlockMode) "Block List Selection" else "Private Vault Selection",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText
                                )
                                Text(
                                    text = "$totalSelected folder(s) selected",
                                    fontSize = 12.sp,
                                    color = secondaryText
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Quick Select All / Deselect All (Large Touch Target 44dp)
                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(cardBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                                    .clickable {
                                        if (isBlockMode) {
                                            val allVidIds = state.videoFolders.map { it.id }.toSet()
                                            val allAudPaths = state.audioFolders.map { it.path }.toSet()
                                            if (state.selectedBlockVideos.size == allVidIds.size && state.selectedBlockAudios.size == allAudPaths.size) {
                                                state.selectedBlockVideos.clear()
                                                state.selectedBlockAudios.clear()
                                            } else {
                                                state.selectedBlockVideos.clear()
                                                state.selectedBlockVideos.addAll(allVidIds)
                                                state.selectedBlockAudios.clear()
                                                state.selectedBlockAudios.addAll(allAudPaths)
                                            }
                                        } else {
                                            val availableVids = state.videoFolders.filter { !PrivateVaultManager.isFolderPrivate(it.id) }.map { it.id }
                                            val availableAuds = state.audioFolders.filter { !PrivateVaultManager.isFolderPrivate(it.path) }.map { it.path }
                                            if (state.selectedVaultVideos.size == availableVids.size && state.selectedVaultAudios.size == availableAuds.size) {
                                                state.selectedVaultVideos.clear()
                                                state.selectedVaultAudios.clear()
                                            } else {
                                                state.selectedVaultVideos.clear()
                                                state.selectedVaultVideos.addAll(availableVids)
                                                state.selectedVaultAudios.clear()
                                                state.selectedVaultAudios.addAll(availableAuds)
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Toggle All",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryText
                                )
                            }

                            // Close / Cancel Selection (40dp touch target)
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(cardBg)
                                    .border(1.dp, borderColor, CircleShape)
                                    .clickable { state.exitSelectionMode() },
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(imageVector = Icons.Outlined.Close,
                                    contentDescription = "Cancel",
                                    tint = secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
            FoldersSettingsVideoAndAudioSections(state, isDark, cardBg, borderColor, primaryText, secondaryText)

            Spacer(modifier = Modifier.height(20.dp))

            FoldersSettingsBlockAndVaultSections(state, isDark, cardBg, borderColor, primaryText, secondaryText, glassBlurTransparency)
            Spacer(modifier = Modifier.height(60.dp))
        }

        // ================= BOTTOM PROGRESS BAR UI (EXACTLY IDENTICAL TO HOME SCREEN!) ================= //
        AnimatedVisibility(
            visible = state.isOperating,
            enter = slideInVertically(animationSpec = tween(220)) { it } + fadeIn(animationSpec = tween(220)),
            exit = slideOutVertically(animationSpec = tween(220)) { it } + fadeOut(animationSpec = tween(220)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            BottomMoveCopyProgressBar(
                isDark = isDark,
                alphaRatio = (glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f),
                isMove = state.operationIsMove,
                isDelete = state.operationIsDelete,
                customActionText = state.operationActionText,
                customIcon = if (state.operationActionText.contains("Vault", ignoreCase = true)) Icons.Outlined.Lock else null,
                progressFraction = state.operationProgressFraction,
                currentItemName = state.operationCurrentItemName,
                completedCount = state.operationCompletedCount,
                totalCount = state.operationTotalCount
            )
        }
    }

    // ================= BOTTOM SHEET 1: PRIVATE VAULT SETUP (WITH TRANSPARENCY SUPPORT) ================= //
    if (state.showVaultSetupSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var newPassword by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var securityAnswer by remember { mutableStateOf("") }
        var isPasswordVisible by remember { mutableStateOf(false) }
        var errorMessage by remember { mutableStateOf<String?>(null) }

        ViauraGlassBottomSheet(
            isDark = isDark,
            onDismissRequest = { state.showVaultSetupSheet = false },
            sheetState = sheetState,
            showDragHandle = true,
            bottomPadding = 24.dp
        ) {
            PanelScaled {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(AccentGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Set Up Private Vault",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText
                        )
                        Text(
                            text = "Hashed with PBKDF2. Required to unlock private files.",
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                ViauraOutlinedTextField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        errorMessage = null
                    },
                    label = "Password",
                    isDark = isDark,
                    cornerRadius = 18.dp,
                    visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                            StyledIcon(
                                drawableRes = if (isPasswordVisible) com.example.R.drawable.viaura_eye else com.example.R.drawable.viaura_eye_closed,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                ViauraOutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        errorMessage = null
                    },
                    label = "Confirm Password",
                    isDark = isDark,
                    cornerRadius = 18.dp,
                    visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBg)
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = "Security Question (for recovery):",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentSkyBlue
                        )
                        Text(
                            text = PrivateVaultManager.DEFAULT_SECURITY_QUESTION,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = primaryText,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                ViauraOutlinedTextField(
                    value = securityAnswer,
                    onValueChange = {
                        securityAnswer = it
                        errorMessage = null
                    },
                    label = "Your Answer",
                    isDark = isDark,
                    cornerRadius = 18.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        fontSize = 12.sp,
                        color = Color(0xFFEF4444),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Sleek & Rounded action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { state.showVaultSetupSheet = false },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
                    ) {
                        Text("Cancel", fontSize = 13.sp, color = secondaryText, fontWeight = FontWeight.Medium)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1.5f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(AccentGradient)
                            .clickable {
                                if (newPassword.isBlank()) {
                                    errorMessage = "Please enter a password"
                                    return@clickable
                                }
                                if (newPassword != confirmPassword) {
                                    errorMessage = "Passwords do not match"
                                    return@clickable
                                }
                                if (securityAnswer.isBlank()) {
                                    errorMessage = "Please answer the security question"
                                    return@clickable
                                }
                                val ok = PrivateVaultManager.setupVault(state.context, newPassword, securityAnswer)
                                if (ok) {
                                    state.showVaultSetupSheet = false
                                    state.isPrivateVaultExpanded = true
                                    Toast.makeText(state.context, "Private Vault initialized successfully", Toast.LENGTH_SHORT).show()
                                } else {
                                    errorMessage = "Failed to initialize vault"
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Create Vault",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
        }
    }

    // ================= BOTTOM SHEET 2: VAULT UNLOCK (WITH TRANSPARENCY SUPPORT) ================= //
    if (state.showVaultUnlockSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var passwordInput by remember { mutableStateOf("") }
        var answerInput by remember { mutableStateOf("") }
        var isPwdVisible by remember { mutableStateOf(false) }
        var unlockError by remember { mutableStateOf<String?>(null) }

        ViauraGlassBottomSheet(
            isDark = isDark,
            onDismissRequest = { state.showVaultUnlockSheet = false },
            sheetState = sheetState,
            showDragHandle = true,
            bottomPadding = 24.dp
        ) {
            PanelScaled {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(AccentGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(imageVector = Icons.Default.LockOpen,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Unlock Private Vault",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText
                        )
                        Text(
                            text = "Enter password or answer security question.",
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                ViauraOutlinedTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it
                        unlockError = null
                    },
                    label = "Password",
                    isDark = isDark,
                    cornerRadius = 18.dp,
                    visualTransformation = if (isPwdVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isPwdVisible = !isPwdVisible }) {
                            StyledIcon(
                                drawableRes = if (isPwdVisible) com.example.R.drawable.viaura_eye else com.example.R.drawable.viaura_eye_closed,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Or verify via question: ${PrivateVaultManager.DEFAULT_SECURITY_QUESTION}",
                    fontSize = 11.5.sp,
                    color = secondaryText,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                )

                ViauraOutlinedTextField(
                    value = answerInput,
                    onValueChange = {
                        answerInput = it
                        unlockError = null
                    },
                    label = "Security Answer",
                    isDark = isDark,
                    cornerRadius = 18.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                if (unlockError != null) {
                    Text(
                        text = unlockError ?: "",
                        fontSize = 12.sp,
                        color = Color(0xFFEF4444),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Sleek & Rounded action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { state.showVaultUnlockSheet = false },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
                    ) {
                        Text("Cancel", fontSize = 13.sp, color = secondaryText, fontWeight = FontWeight.Medium)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1.5f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(AccentGradient)
                            .clickable {
                                val ok = PrivateVaultManager.authenticateSession(state.context, passwordInput, answerInput)
                                if (ok) {
                                    state.showVaultUnlockSheet = false
                                    state.isPrivateVaultExpanded = true
                                    Toast.makeText(state.context, "Vault Unlocked", Toast.LENGTH_SHORT).show()
                                } else {
                                    unlockError = "Incorrect password or security answer"
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Unlock Vault",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
        }
        if (state.showStorageCleanerSheet) {
            com.example.library.cleaner.StorageCleanerSheet(
                isDark = isDark,
                onFilesDeleted = { state.refreshFolderLists() },
                onDismiss = { state.showStorageCleanerSheet = false }
            )
        }
    }
}
