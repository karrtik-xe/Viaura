package com.example.ui.components

import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentMid
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import com.example.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.AudioFolderItem
import com.example.ui.screens.VideoFolder
import com.example.ui.screens.VideoFolderScanner
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.util.AudioLibraryCache
import com.example.util.FolderBlockListManager
import com.example.util.FolderDateUtils
import com.example.util.PrivateFolder
import com.example.util.PrivateMediaType
import com.example.util.PrivateVaultManager
import com.example.util.VideoLibraryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class FolderSettingsSelectionMode {
    NONE,
    BLOCK_LIST,
    PRIVATE_VAULT
}

/**
 * Process-scoped snapshot so opening or swiping to Settings -> Folders is instant and only
 * re-scans storage once per app launch or when MediaStore file counts/timestamps change.
 */
private object FoldersSettingsCache {
    var videoFolders by mutableStateOf<List<VideoFolder>>(emptyList())
    var audioFolders by mutableStateOf<List<AudioFolderItem>>(emptyList())
    var initialized by mutableStateOf(false)
    var lastSignature: String = ""

    fun queryMediaSignature(context: android.content.Context): String {
        return runCatching {
            val cr = context.contentResolver
            fun sigFor(uri: android.net.Uri): String {
                var count = 0
                var maxMod = 0L
                cr.query(
                    uri,
                    arrayOf(android.provider.MediaStore.MediaColumns.DATE_MODIFIED),
                    null,
                    null,
                    "${android.provider.MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { c ->
                    count = c.count
                    if (c.moveToFirst()) maxMod = c.getLong(0)
                }
                return "$count:$maxMod"
            }
            val v = sigFor(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            val a = sigFor(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
            "$v|$a"
        }.getOrDefault("")
    }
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
    val coroutineScope = rememberCoroutineScope()

    // Initialize managers
    LaunchedEffect(Unit) {
        FolderBlockListManager.init(context)
        PrivateVaultManager.init(context)
    }

    val blockedVideoIds by FolderBlockListManager.blockedVideoFolderIds
    val blockedAudioPaths by FolderBlockListManager.blockedAudioFolderPaths
    val privateFolders by PrivateVaultManager.privateFolders
    val isVaultAuthenticated by PrivateVaultManager.isSessionAuthenticated

    var videoFolders by remember { mutableStateOf(FoldersSettingsCache.videoFolders) }
    var audioFolders by remember { mutableStateOf(FoldersSettingsCache.audioFolders) }
    var isLoadingFolders by remember { mutableStateOf(!FoldersSettingsCache.initialized) }

    // Refresh folders asynchronously without UI stutter
    fun refreshFolderLists() {
        coroutineScope.launch(Dispatchers.IO) {
            val sig = FoldersSettingsCache.queryMediaSignature(context)
            val vFolders = VideoFolderScanner.scanVideoFolders(context)
            val aTracks = AudioLibraryCache.getOrScanAudio(context, force = false)
            val aFolders = aTracks.groupBy { track ->
                val p = track.path
                if (p.contains('/')) p.substringBeforeLast('/') else "Music"
            }.map { (folderPath, tracks) ->
                val folderName = if (folderPath.contains('/')) folderPath.substringAfterLast('/') else folderPath
                AudioFolderItem(
                    name = folderName,
                    path = folderPath,
                    trackCount = tracks.size,
                    totalDurationMs = tracks.sumOf { it.durationMs },
                    totalSizeBytes = tracks.sumOf { it.sizeBytes },
                    dateModified = tracks.maxOfOrNull { it.dateModified } ?: 0L,
                    isNew = false
                )
            }
            withContext(Dispatchers.Main) {
                FoldersSettingsCache.videoFolders = vFolders
                FoldersSettingsCache.audioFolders = aFolders
                FoldersSettingsCache.lastSignature = sig
                FoldersSettingsCache.initialized = true
                videoFolders = vFolders
                audioFolders = aFolders
                isLoadingFolders = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!FoldersSettingsCache.initialized) {
            refreshFolderLists()
        } else {
            val currentSig = withContext(Dispatchers.IO) { FoldersSettingsCache.queryMediaSignature(context) }
            if (currentSig.isNotEmpty() && currentSig != FoldersSettingsCache.lastSignature) {
                refreshFolderLists()
            } else {
                isLoadingFolders = false
            }
        }
    }

    // Selection Mode States
    var selectionMode by remember { mutableStateOf(FolderSettingsSelectionMode.NONE) }
    val selectedBlockVideos = remember { mutableStateListOf<String>() }
    val selectedBlockAudios = remember { mutableStateListOf<String>() }

    val selectedVaultVideos = remember { mutableStateListOf<String>() }
    val selectedVaultAudios = remember { mutableStateListOf<String>() }

    // UI Expansion States
    var isBlockListExpanded by remember { mutableStateOf(false) }
    var isPrivateVaultExpanded by remember { mutableStateOf(false) }

    // Bottom Sheet States for Vault & Storage Cleaner
    var showVaultSetupSheet by remember { mutableStateOf(false) }
    var showVaultUnlockSheet by remember { mutableStateOf(false) }
    var showStorageCleanerSheet by remember { mutableStateOf(false) }

    // Bottom Processing Progress States (Identical to Home Screen)
    var isOperating by remember { mutableStateOf(false) }
    var operationActionText by remember { mutableStateOf("") }
    var operationProgressFraction by remember { mutableStateOf(0f) }
    var operationCurrentItemName by remember { mutableStateOf("") }
    var operationCompletedCount by remember { mutableStateOf(0) }
    var operationTotalCount by remember { mutableStateOf(0) }
    var operationIsDelete by remember { mutableStateOf(false) }
    var operationIsMove by remember { mutableStateOf(true) }

    // Derived states for performance
    val totalBlockSelected by remember {
        derivedStateOf { selectedBlockVideos.size + selectedBlockAudios.size }
    }
    val totalVaultSelected by remember {
        derivedStateOf { selectedVaultVideos.size + selectedVaultAudios.size }
    }
    val totalBlockedCount by remember {
        derivedStateOf { blockedVideoIds.size + blockedAudioPaths.size }
    }

    // Helper functions to enter/exit selection modes
    fun enterBlockListSelection() {
        selectedBlockVideos.clear()
        selectedBlockVideos.addAll(blockedVideoIds)
        selectedBlockAudios.clear()
        selectedBlockAudios.addAll(blockedAudioPaths)
        selectionMode = FolderSettingsSelectionMode.BLOCK_LIST
        isBlockListExpanded = true
    }

    fun enterVaultSelection() {
        selectedVaultVideos.clear()
        selectedVaultAudios.clear()
        selectionMode = FolderSettingsSelectionMode.PRIVATE_VAULT
        isPrivateVaultExpanded = true
    }

    fun exitSelectionMode() {
        selectionMode = FolderSettingsSelectionMode.NONE
        selectedBlockVideos.clear()
        selectedBlockAudios.clear()
        selectedVaultVideos.clear()
        selectedVaultAudios.clear()
    }

    // Common action to confirm block list
    fun applyBlockListChanges() {
        isOperating = true
        operationActionText = "Updating Block List..."
        operationProgressFraction = 0.5f
        operationIsMove = false
        operationIsDelete = false
        operationCurrentItemName = "Saving blocked folders"
        coroutineScope.launch {
            FolderBlockListManager.updateBlockList(
                context = context,
                videoFolderIds = selectedBlockVideos.toSet(),
                audioFolderPaths = selectedBlockAudios.toSet()
            )
            operationProgressFraction = 1f
            delay(200)
            isOperating = false
            exitSelectionMode()
            Toast.makeText(context, "Block list updated", Toast.LENGTH_SHORT).show()
        }
    }

    // Common action to confirm moving to vault
    fun applyVaultChanges() {
        val vidsToMove = videoFolders.filter { selectedVaultVideos.contains(it.id) }
        val audsToMove = audioFolders.filter { selectedVaultAudios.contains(it.path) }
        val totalToMove = vidsToMove.size + audsToMove.size
        if (totalToMove == 0) {
            Toast.makeText(context, "No folders selected", Toast.LENGTH_SHORT).show()
            return
        }
        exitSelectionMode()
        isOperating = true
        operationActionText = "Securing into Private Vault..."
        operationProgressFraction = 0f
        operationCompletedCount = 0
        operationTotalCount = totalToMove
        operationIsMove = true
        operationIsDelete = false

        coroutineScope.launch {
            var idx = 0
            for (vf in vidsToMove) {
                operationCurrentItemName = vf.name
                PrivateVaultManager.makeVideoFolderPrivate(context, vf) { frac, _, _, name ->
                    operationProgressFraction = (idx + frac) / totalToMove.toFloat().coerceAtLeast(1f)
                    operationCurrentItemName = name
                }
                idx++
                operationCompletedCount = idx
            }
            for (af in audsToMove) {
                operationCurrentItemName = af.name
                PrivateVaultManager.makeAudioFolderPrivate(context, af) { frac, _, _, name ->
                    operationProgressFraction = (idx + frac) / totalToMove.toFloat().coerceAtLeast(1f)
                    operationCurrentItemName = name
                }
                idx++
                operationCompletedCount = idx
            }
            operationProgressFraction = 1f
            delay(200)
            isOperating = false
            refreshFolderLists()
            Toast.makeText(context, "Moved $totalToMove folder(s) to Private Vault", Toast.LENGTH_SHORT).show()
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = tween(220, easing = FastOutSlowInEasing))
        ) {
            // ================= IN-PLACE SELECTION HEADER BANNER ================= //
            AnimatedVisibility(
                visible = selectionMode != FolderSettingsSelectionMode.NONE,
                enter = slideInVertically(animationSpec = tween(200)) { -it } + fadeIn(animationSpec = tween(200)),
                exit = slideOutVertically(animationSpec = tween(200)) { -it } + fadeOut(animationSpec = tween(200))
            ) {
                val isBlockMode = (selectionMode == FolderSettingsSelectionMode.BLOCK_LIST)
                val totalSelected = if (isBlockMode) totalBlockSelected else totalVaultSelected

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
                                            val allVidIds = videoFolders.map { it.id }.toSet()
                                            val allAudPaths = audioFolders.map { it.path }.toSet()
                                            if (selectedBlockVideos.size == allVidIds.size && selectedBlockAudios.size == allAudPaths.size) {
                                                selectedBlockVideos.clear()
                                                selectedBlockAudios.clear()
                                            } else {
                                                selectedBlockVideos.clear()
                                                selectedBlockVideos.addAll(allVidIds)
                                                selectedBlockAudios.clear()
                                                selectedBlockAudios.addAll(allAudPaths)
                                            }
                                        } else {
                                            val availableVids = videoFolders.filter { !PrivateVaultManager.isFolderPrivate(it.id) }.map { it.id }
                                            val availableAuds = audioFolders.filter { !PrivateVaultManager.isFolderPrivate(it.path) }.map { it.path }
                                            if (selectedVaultVideos.size == availableVids.size && selectedVaultAudios.size == availableAuds.size) {
                                                selectedVaultVideos.clear()
                                                selectedVaultAudios.clear()
                                            } else {
                                                selectedVaultVideos.clear()
                                                selectedVaultVideos.addAll(availableVids)
                                                selectedVaultAudios.clear()
                                                selectedVaultAudios.addAll(availableAuds)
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
                                    .clickable { exitSelectionMode() },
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
                        text = "VIDEO FOLDERS (${videoFolders.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryText,
                        letterSpacing = 0.5.sp
                    )
                }
            } else {
                ExpressiveSectionHeader(
                    title = "VIDEO FOLDERS (${videoFolders.size})",
                    isDark = isDark,
                    titleColor = secondaryText,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            if (isLoadingFolders && videoFolders.isEmpty()) {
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
            } else if (videoFolders.isEmpty()) {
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
                    videoFolders.forEachIndexed { index, folder ->
                        val segShape = rememberSegmentShape(segmentPositionFor(index, videoFolders.size), originalCorner = 18.dp)
                        key(folder.id) {
                            val isBlocked = blockedVideoIds.contains(folder.id)
                            val isPrivate = PrivateVaultManager.isFolderPrivate(folder.id) || PrivateVaultManager.isFolderPrivate(folder.path)
                            val createdDateMillis = FolderDateUtils.getFolderCreatedDateMillis(folder.path, folder.lastModifiedDate)
                            val createdDateStr = FolderDateUtils.formatCreatedDate(createdDateMillis)

                            val isSelectionActive = (selectionMode != FolderSettingsSelectionMode.NONE)
                            val isChecked = when (selectionMode) {
                                FolderSettingsSelectionMode.BLOCK_LIST -> selectedBlockVideos.contains(folder.id)
                                FolderSettingsSelectionMode.PRIVATE_VAULT -> selectedVaultVideos.contains(folder.id)
                                FolderSettingsSelectionMode.NONE -> false
                            }
                            val isSelectable = if (selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT) !isPrivate else true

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
                                selectionTint = if (selectionMode == FolderSettingsSelectionMode.BLOCK_LIST) Color(0xFFEF4444) else AccentSkyBlue,
                                shape = segShape,
                                onCardClick = {
                                    if (selectionMode == FolderSettingsSelectionMode.BLOCK_LIST) {
                                        if (selectedBlockVideos.contains(folder.id)) {
                                            selectedBlockVideos.remove(folder.id)
                                        } else {
                                            selectedBlockVideos.add(folder.id)
                                        }
                                    } else if (selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT && isSelectable) {
                                        if (selectedVaultVideos.contains(folder.id)) {
                                            selectedVaultVideos.remove(folder.id)
                                        } else {
                                            selectedVaultVideos.add(folder.id)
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
                        text = "AUDIO FOLDERS (${audioFolders.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryText,
                        letterSpacing = 0.5.sp
                    )
                }
            } else {
                ExpressiveSectionHeader(
                    title = "AUDIO FOLDERS (${audioFolders.size})",
                    isDark = isDark,
                    titleColor = secondaryText,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            if (isLoadingFolders && audioFolders.isEmpty()) {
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
            } else if (audioFolders.isEmpty()) {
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
                    audioFolders.forEachIndexed { index, folder ->
                        val segShape = rememberSegmentShape(segmentPositionFor(index, audioFolders.size), originalCorner = 18.dp)
                        key(folder.path) {
                            val isBlocked = blockedAudioPaths.contains(folder.path)
                            val isPrivate = PrivateVaultManager.isFolderPrivate(folder.path)
                            val createdDateMillis = FolderDateUtils.getFolderCreatedDateMillis(folder.path, folder.dateModified * 1000L)
                            val createdDateStr = FolderDateUtils.formatCreatedDate(createdDateMillis)

                            val isSelectionActive = (selectionMode != FolderSettingsSelectionMode.NONE)
                            val isChecked = when (selectionMode) {
                                FolderSettingsSelectionMode.BLOCK_LIST -> selectedBlockAudios.contains(folder.path)
                                FolderSettingsSelectionMode.PRIVATE_VAULT -> selectedVaultAudios.contains(folder.path)
                                FolderSettingsSelectionMode.NONE -> false
                            }
                            val isSelectable = if (selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT) !isPrivate else true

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
                                selectionTint = if (selectionMode == FolderSettingsSelectionMode.BLOCK_LIST) Color(0xFFEF4444) else AccentPink,
                                shape = segShape,
                                onCardClick = {
                                    if (selectionMode == FolderSettingsSelectionMode.BLOCK_LIST) {
                                        if (selectedBlockAudios.contains(folder.path)) {
                                            selectedBlockAudios.remove(folder.path)
                                        } else {
                                            selectedBlockAudios.add(folder.path)
                                        }
                                    } else if (selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT && isSelectable) {
                                        if (selectedVaultAudios.contains(folder.path)) {
                                            selectedVaultAudios.remove(folder.path)
                                        } else {
                                            selectedVaultAudios.add(folder.path)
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

            Spacer(modifier = Modifier.height(20.dp))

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
                    .clickable { showStorageCleanerSheet = true }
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
                            .clickable { isBlockListExpanded = !isBlockListExpanded }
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
                                    text = if (totalBlockedCount > 0) "$totalBlockedCount folder(s) blocked" else "No folders blocked",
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
                            StyledIcon(imageVector = if (isBlockListExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (isBlockListExpanded) "Collapse" else "Expand",
                                tint = secondaryText,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = isBlockListExpanded,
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
                            val isCurrentlySelectingBlock = (selectionMode == FolderSettingsSelectionMode.BLOCK_LIST)
                            if (isCurrentlySelectingBlock) {
                                val totalSelected = totalBlockSelected
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { exitSelectionMode() },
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
                                            .clickable { applyBlockListChanges() },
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
                                        .clickable { enterBlockListSelection() },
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

                            if (totalBlockedCount > 0) {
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
                                    videoFolders.filter { blockedVideoIds.contains(it.id) }.forEach { folder ->
                                        key("block_v_${folder.id}") {
                                            BlockedFolderRowItem(
                                                isDark = isDark,
                                                name = folder.name,
                                                typeLabel = "Video • ${folder.allVideosCount} items",
                                                isAudio = false,
                                                primaryText = primaryText,
                                                secondaryText = secondaryText,
                                                onUnblock = {
                                                    coroutineScope.launch {
                                                        FolderBlockListManager.unblockVideoFolder(context, folder.id)
                                                        Toast.makeText(context, "Unblocked ${folder.name}", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    // List blocked audio folders
                                    audioFolders.filter { blockedAudioPaths.contains(it.path) }.forEach { folder ->
                                        key("block_a_${folder.path}") {
                                            BlockedFolderRowItem(
                                                isDark = isDark,
                                                name = folder.name,
                                                typeLabel = "Audio • ${folder.trackCount} items",
                                                isAudio = true,
                                                primaryText = primaryText,
                                                secondaryText = secondaryText,
                                                onUnblock = {
                                                    coroutineScope.launch {
                                                        FolderBlockListManager.unblockAudioFolder(context, folder.path)
                                                        Toast.makeText(context, "Unblocked ${folder.name}", Toast.LENGTH_SHORT).show()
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
                            .clickable { isPrivateVaultExpanded = !isPrivateVaultExpanded }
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
                                        if (PrivateVaultManager.isSetup(context)) {
                                            if (isVaultAuthenticated) AccentSkyBlue.copy(alpha = if (expressiveFolders) 0.16f else 0.15f)
                                            else AccentMid.copy(alpha = if (expressiveFolders) 0.16f else 0.15f)
                                        } else Neutral.S94A3B8.copy(alpha = if (expressiveFolders) 0.16f else 0.15f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(imageVector = if (!PrivateVaultManager.isSetup(context)) Icons.Outlined.Lock
                                    else if (isVaultAuthenticated) Icons.Filled.LockOpen
                                    else Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = if (!PrivateVaultManager.isSetup(context)) secondaryText
                                    else if (isVaultAuthenticated) AccentSkyBlue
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
                                    text = if (!PrivateVaultManager.isSetup(context)) "Tap to set up password"
                                    else if (isVaultAuthenticated) "Unlocked • ${privateFolders.size} folder(s) protected"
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
                            StyledIcon(imageVector = if (isPrivateVaultExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (isPrivateVaultExpanded) "Collapse" else "Expand",
                                tint = secondaryText,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = isPrivateVaultExpanded,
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

                            if (!PrivateVaultManager.isSetup(context)) {
                                // Vault Setup Prompt with sleek 22dp corners
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(AccentGradient)
                                        .clickable { showVaultSetupSheet = true },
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
                            } else if (!isVaultAuthenticated) {
                                // Vault Unlock Button with sleek 22dp corners
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Brush.linearGradient(listOf(AccentMid, AccentSkyBlue)))
                                        .clickable { showVaultUnlockSheet = true },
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
                                    val isCurrentlySelectingVault = (selectionMode == FolderSettingsSelectionMode.PRIVATE_VAULT)
                                    if (isCurrentlySelectingVault) {
                                        val totalSelected = totalVaultSelected
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { exitSelectionMode() },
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
                                                    .clickable { applyVaultChanges() },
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
                                                    .clickable { enterVaultSelection() },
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
                                                        Toast.makeText(context, "Vault Locked", Toast.LENGTH_SHORT).show()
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

                                    if (privateFolders.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Text(
                                            text = "PROTECTED VAULT FOLDERS (${privateFolders.size})",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = secondaryText,
                                            letterSpacing = 0.5.sp,
                                            modifier = Modifier.padding(bottom = 8.dp)
                                        )

                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            privateFolders.forEach { privFolder ->
                                                key("vault_${privFolder.id}") {
                                                    PrivateFolderItemCard(
                                                        isDark = isDark,
                                                        folder = privFolder,
                                                        cardBg = cardBg,
                                                        borderColor = borderColor,
                                                        primaryText = primaryText,
                                                        secondaryText = secondaryText,
                                                        onRestore = {
                                                            isOperating = true
                                                            operationActionText = "Restoring folder from Vault..."
                                                            operationProgressFraction = 0f
                                                            operationCurrentItemName = privFolder.name
                                                            operationCompletedCount = 0
                                                            operationTotalCount = 1
                                                            operationIsMove = true
                                                            operationIsDelete = false

                                                            coroutineScope.launch {
                                                                val ok = PrivateVaultManager.restorePrivateFolder(
                                                                    context = context,
                                                                    privateFolder = privFolder
                                                                ) { fraction, _, _, name ->
                                                                    operationProgressFraction = fraction
                                                                    operationCurrentItemName = name
                                                                }
                                                                operationProgressFraction = 1f
                                                                delay(200)
                                                                isOperating = false
                                                                if (ok) {
                                                                    Toast.makeText(context, "Restored ${privFolder.name} successfully", Toast.LENGTH_SHORT).show()
                                                                    refreshFolderLists()
                                                                } else {
                                                                    Toast.makeText(context, "Failed to restore ${privFolder.name}", Toast.LENGTH_SHORT).show()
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

        // ================= BOTTOM PROGRESS BAR UI (EXACTLY IDENTICAL TO HOME SCREEN!) ================= //
        AnimatedVisibility(
            visible = isOperating,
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
                isMove = operationIsMove,
                isDelete = operationIsDelete,
                customActionText = operationActionText,
                customIcon = if (operationActionText.contains("Vault", ignoreCase = true)) Icons.Outlined.Lock else null,
                progressFraction = operationProgressFraction,
                currentItemName = operationCurrentItemName,
                completedCount = operationCompletedCount,
                totalCount = operationTotalCount
            )
        }
    }

    // ================= BOTTOM SHEET 1: PRIVATE VAULT SETUP (WITH TRANSPARENCY SUPPORT) ================= //
    if (showVaultSetupSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var newPassword by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var securityAnswer by remember { mutableStateOf("") }
        var isPasswordVisible by remember { mutableStateOf(false) }
        var errorMessage by remember { mutableStateOf<String?>(null) }

        val sheetAlphaFactor = (glassBlurTransparency / 100f).coerceIn(0.20f, 1.0f)
        val sheetContainerColor = glassPanelColor(isDark, glassBlurTransparency)

ModalBottomSheet(
            onDismissRequest = { showVaultSetupSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = sheetContainerColor,
            scrimColor = Color.Black.copy(alpha = 0.35f),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(secondaryText.copy(alpha = 0.4f))
                )
            }
        ) {
        com.example.ui.components.EdgeToEdgeSheetWindowEffect()
            LiquidDialogBlur()
            PanelScaled {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassEdge(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), isDark)
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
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
                        onClick = { showVaultSetupSheet = false },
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
                                val ok = PrivateVaultManager.setupVault(context, newPassword, securityAnswer)
                                if (ok) {
                                    showVaultSetupSheet = false
                                    isPrivateVaultExpanded = true
                                    Toast.makeText(context, "Private Vault initialized successfully", Toast.LENGTH_SHORT).show()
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
    if (showVaultUnlockSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var passwordInput by remember { mutableStateOf("") }
        var answerInput by remember { mutableStateOf("") }
        var isPwdVisible by remember { mutableStateOf(false) }
        var unlockError by remember { mutableStateOf<String?>(null) }

        val sheetAlphaFactor = (glassBlurTransparency / 100f).coerceIn(0.20f, 1.0f)
        val sheetContainerColor = glassPanelColor(isDark, glassBlurTransparency)

ModalBottomSheet(
            onDismissRequest = { showVaultUnlockSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = sheetContainerColor,
            scrimColor = Color.Black.copy(alpha = 0.35f),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(secondaryText.copy(alpha = 0.4f))
                )
            }
        ) {
        com.example.ui.components.EdgeToEdgeSheetWindowEffect()
            LiquidDialogBlur()
            PanelScaled {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassEdge(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), isDark)
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 32.dp)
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
                        onClick = { showVaultUnlockSheet = false },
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
                                val ok = PrivateVaultManager.authenticateSession(context, passwordInput, answerInput)
                                if (ok) {
                                    showVaultUnlockSheet = false
                                    isPrivateVaultExpanded = true
                                    Toast.makeText(context, "Vault Unlocked", Toast.LENGTH_SHORT).show()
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
        if (showStorageCleanerSheet) {
            com.example.library.cleaner.StorageCleanerSheet(
                isDark = isDark,
                onFilesDeleted = { refreshFolderLists() },
                onDismiss = { showStorageCleanerSheet = false }
            )
        }
    }
}
