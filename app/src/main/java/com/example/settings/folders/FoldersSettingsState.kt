package com.example.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Block
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.ui.screens.AudioFolderItem
import com.example.ui.screens.VideoFolder
import com.example.ui.screens.VideoFolderScanner
import com.example.util.AudioLibraryCache
import com.example.util.FolderBlockListManager
import com.example.util.PrivateVaultManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.CoroutineScope

/**
 * Process cache and Compose state holder with folder scan, block list, and private vault actions for FoldersSettingsTabContent.
 * Feature: Folders & Vault Settings. Entry point: FoldersSettingsTabContent (settings/folders/FoldersSettingsTab.kt).
 * Documented in: brain/categories/settings.md.
 */

/**
 * Process-scoped snapshot so opening or swiping to Settings -> Folders is instant and only
 * re-scans storage once per app launch or when MediaStore file counts/timestamps change.
 */
internal object FoldersSettingsCache {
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

internal class FoldersSettingsTabState(
    val context: android.content.Context,
    val coroutineScope: kotlinx.coroutines.CoroutineScope,
    val blockedVideoIdsState: androidx.compose.runtime.State<Set<String>>,
    val blockedAudioPathsState: androidx.compose.runtime.State<Set<String>>,
    val privateFoldersState: androidx.compose.runtime.State<List<com.example.util.PrivateFolder>>,
    val isVaultAuthenticatedState: androidx.compose.runtime.State<Boolean>,
    val videoFoldersState: androidx.compose.runtime.MutableState<List<VideoFolder>>,
    val audioFoldersState: androidx.compose.runtime.MutableState<List<AudioFolderItem>>,
    val isLoadingFoldersState: androidx.compose.runtime.MutableState<Boolean>,
    val selectionModeState: androidx.compose.runtime.MutableState<FolderSettingsSelectionMode>,
    val selectedBlockVideos: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    val selectedBlockAudios: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    val selectedVaultVideos: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    val selectedVaultAudios: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    val isBlockListExpandedState: androidx.compose.runtime.MutableState<Boolean>,
    val isPrivateVaultExpandedState: androidx.compose.runtime.MutableState<Boolean>,
    val showVaultSetupSheetState: androidx.compose.runtime.MutableState<Boolean>,
    val showVaultUnlockSheetState: androidx.compose.runtime.MutableState<Boolean>,
    val showStorageCleanerSheetState: androidx.compose.runtime.MutableState<Boolean>,
    val isOperatingState: androidx.compose.runtime.MutableState<Boolean>,
    val operationActionTextState: androidx.compose.runtime.MutableState<String>,
    val operationProgressFractionState: androidx.compose.runtime.MutableState<Float>,
    val operationCurrentItemNameState: androidx.compose.runtime.MutableState<String>,
    val operationCompletedCountState: androidx.compose.runtime.MutableState<Int>,
    val operationTotalCountState: androidx.compose.runtime.MutableState<Int>,
    val operationIsDeleteState: androidx.compose.runtime.MutableState<Boolean>,
    val operationIsMoveState: androidx.compose.runtime.MutableState<Boolean>,
    val totalBlockSelectedState: androidx.compose.runtime.State<Int>,
    val totalVaultSelectedState: androidx.compose.runtime.State<Int>,
    val totalBlockedCountState: androidx.compose.runtime.State<Int>
) {
    val blockedVideoIds: Set<String> by blockedVideoIdsState
    val blockedAudioPaths: Set<String> by blockedAudioPathsState
    val privateFolders: List<com.example.util.PrivateFolder> by privateFoldersState
    val isVaultAuthenticated: Boolean by isVaultAuthenticatedState
    var videoFolders by videoFoldersState
    var audioFolders by audioFoldersState
    var isLoadingFolders by isLoadingFoldersState
    var selectionMode by selectionModeState
    var isBlockListExpanded by isBlockListExpandedState
    var isPrivateVaultExpanded by isPrivateVaultExpandedState
    var showVaultSetupSheet by showVaultSetupSheetState
    var showVaultUnlockSheet by showVaultUnlockSheetState
    var showStorageCleanerSheet by showStorageCleanerSheetState
    var isOperating by isOperatingState
    var operationActionText by operationActionTextState
    var operationProgressFraction by operationProgressFractionState
    var operationCurrentItemName by operationCurrentItemNameState
    var operationCompletedCount by operationCompletedCountState
    var operationTotalCount by operationTotalCountState
    var operationIsDelete by operationIsDeleteState
    var operationIsMove by operationIsMoveState
    val totalBlockSelected: Int by totalBlockSelectedState
    val totalVaultSelected: Int by totalVaultSelectedState
    val totalBlockedCount: Int by totalBlockedCountState

    fun refreshFolderLists() {
        coroutineScope.launch(Dispatchers.IO) {
            val sig = FoldersSettingsCache.queryMediaSignature(context)
            val vFolders = VideoFolderScanner.scanVideoFolders(context)
            val aTracks = AudioLibraryCache.getOrScanAudio(context, force = false)
            val aFolders = aTracks.groupBy { track ->
                val p = track.path
                if (p.contains('/')) p.substringBeforeLast('/') else "Music"
            }.map { (dirPath, tracks) ->
                val folderName = dirPath.substringAfterLast('/').ifEmpty { "Music" }
                AudioFolderItem(
                    name = folderName,
                    path = dirPath,
                    trackCount = tracks.size,
                    totalDurationMs = tracks.sumOf { it.durationMs },
                    totalSizeBytes = tracks.sumOf { it.sizeBytes },
                    dateModified = tracks.maxOfOrNull { it.dateModified } ?: 0L,
                    isNew = false
                )
            }.sortedBy { it.name.lowercase() }

            withContext(Dispatchers.Main) {
                videoFolders = vFolders
                audioFolders = aFolders
                isLoadingFolders = false
                FoldersSettingsCache.videoFolders = vFolders
                FoldersSettingsCache.audioFolders = aFolders
                FoldersSettingsCache.lastSignature = sig
                FoldersSettingsCache.initialized = true
            }
        }
    }

    fun enterBlockListSelection() {
        selectedBlockVideos.clear()
        selectedBlockVideos.addAll(blockedVideoIds)
        selectedBlockAudios.clear()
        selectedBlockAudios.addAll(blockedAudioPaths)
        selectionMode = FolderSettingsSelectionMode.BLOCK_LIST
        isBlockListExpanded = false
    }

    fun enterVaultSelection() {
        selectedVaultVideos.clear()
        selectedVaultAudios.clear()
        selectionMode = FolderSettingsSelectionMode.PRIVATE_VAULT
        isPrivateVaultExpanded = false
    }

    fun exitSelectionMode() {
        selectionMode = FolderSettingsSelectionMode.NONE
        selectedBlockVideos.clear()
        selectedBlockAudios.clear()
        selectedVaultVideos.clear()
        selectedVaultAudios.clear()
    }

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
}

@Composable
internal fun rememberFoldersSettingsTabState(): FoldersSettingsTabState {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        FolderBlockListManager.init(context)
        PrivateVaultManager.init(context)
    }

    val blockedVideoIdsState = FolderBlockListManager.blockedVideoFolderIds
    val blockedAudioPathsState = FolderBlockListManager.blockedAudioFolderPaths
    val privateFoldersState = PrivateVaultManager.privateFolders
    val isVaultAuthenticatedState = PrivateVaultManager.isSessionAuthenticated

    val videoFoldersState = remember { mutableStateOf(FoldersSettingsCache.videoFolders) }
    val audioFoldersState = remember { mutableStateOf(FoldersSettingsCache.audioFolders) }
    val isLoadingFoldersState = remember { mutableStateOf(!FoldersSettingsCache.initialized) }

    val selectionModeState = remember { mutableStateOf(FolderSettingsSelectionMode.NONE) }
    val selectedBlockVideos = remember { mutableStateListOf<String>() }
    val selectedBlockAudios = remember { mutableStateListOf<String>() }
    val selectedVaultVideos = remember { mutableStateListOf<String>() }
    val selectedVaultAudios = remember { mutableStateListOf<String>() }

    val isBlockListExpandedState = remember { mutableStateOf(false) }
    val isPrivateVaultExpandedState = remember { mutableStateOf(false) }

    val showVaultSetupSheetState = remember { mutableStateOf(false) }
    val showVaultUnlockSheetState = remember { mutableStateOf(false) }
    val showStorageCleanerSheetState = remember { mutableStateOf(false) }

    val isOperatingState = remember { mutableStateOf(false) }
    val operationActionTextState = remember { mutableStateOf("") }
    val operationProgressFractionState = remember { mutableStateOf(0f) }
    val operationCurrentItemNameState = remember { mutableStateOf("") }
    val operationCompletedCountState = remember { mutableStateOf(0) }
    val operationTotalCountState = remember { mutableStateOf(0) }
    val operationIsDeleteState = remember { mutableStateOf(false) }
    val operationIsMoveState = remember { mutableStateOf(true) }

    val totalBlockSelectedState = remember {
        derivedStateOf { selectedBlockVideos.size + selectedBlockAudios.size }
    }
    val totalVaultSelectedState = remember {
        derivedStateOf { selectedVaultVideos.size + selectedVaultAudios.size }
    }
    val totalBlockedCountState = remember {
        derivedStateOf { blockedVideoIdsState.value.size + blockedAudioPathsState.value.size }
    }

    val state = remember {
        FoldersSettingsTabState(
            context = context,
            coroutineScope = coroutineScope,
            blockedVideoIdsState = blockedVideoIdsState,
            blockedAudioPathsState = blockedAudioPathsState,
            privateFoldersState = privateFoldersState,
            isVaultAuthenticatedState = isVaultAuthenticatedState,
            videoFoldersState = videoFoldersState,
            audioFoldersState = audioFoldersState,
            isLoadingFoldersState = isLoadingFoldersState,
            selectionModeState = selectionModeState,
            selectedBlockVideos = selectedBlockVideos,
            selectedBlockAudios = selectedBlockAudios,
            selectedVaultVideos = selectedVaultVideos,
            selectedVaultAudios = selectedVaultAudios,
            isBlockListExpandedState = isBlockListExpandedState,
            isPrivateVaultExpandedState = isPrivateVaultExpandedState,
            showVaultSetupSheetState = showVaultSetupSheetState,
            showVaultUnlockSheetState = showVaultUnlockSheetState,
            showStorageCleanerSheetState = showStorageCleanerSheetState,
            isOperatingState = isOperatingState,
            operationActionTextState = operationActionTextState,
            operationProgressFractionState = operationProgressFractionState,
            operationCurrentItemNameState = operationCurrentItemNameState,
            operationCompletedCountState = operationCompletedCountState,
            operationTotalCountState = operationTotalCountState,
            operationIsDeleteState = operationIsDeleteState,
            operationIsMoveState = operationIsMoveState,
            totalBlockSelectedState = totalBlockSelectedState,
            totalVaultSelectedState = totalVaultSelectedState,
            totalBlockedCountState = totalBlockedCountState
        )
    }

    LaunchedEffect(Unit) {
        if (!FoldersSettingsCache.initialized) {
            state.refreshFolderLists()
        } else {
            val currentSig = withContext(Dispatchers.IO) { FoldersSettingsCache.queryMediaSignature(context) }
            if (currentSig.isNotEmpty() && currentSig != FoldersSettingsCache.lastSignature) {
                state.refreshFolderLists()
            }
        }
    }

    return state
}
