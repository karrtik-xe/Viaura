package com.example.ui.screens

import android.widget.Toast
import com.example.ui.state.SettingsPreferencesManager
import com.example.util.VideoFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Folder scan refresh and inline rename action extensions on [HomeScreenState].
 * Feature: Home Library. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */
internal fun HomeScreenState.reloadFolders(showIndicator: Boolean = false) {
    if (showIndicator) {
        isManualRefreshing = true
    } else {
        if (reloadGate[0]) {
            reloadGate[1] = true
            return
        }
        reloadGate[0] = true
    }
    coroutineScope.launch(Dispatchers.IO) {
        try {
            val startTime = System.currentTimeMillis()
            val scanned = VideoFolderScanner.scanVideoFolders(context, customFolders.toList())
            if (showIndicator) {
                val elapsed = System.currentTimeMillis() - startTime
                val minDisplayTime = 700L
                if (elapsed < minDisplayTime) {
                    kotlinx.coroutines.delay(minDisplayTime - elapsed)
                }
            }
            withContext(Dispatchers.Main) {
                if (videoFolders.toList() != scanned) {
                    val newIds = scanned.map { it.id }.toSet()
                    videoFolders.removeAll { it.id !in newIds }
                    for (i in scanned.indices) {
                        val item = scanned[i]
                        val existingIndex = videoFolders.indexOfFirst { it.id == item.id }
                        if (existingIndex == -1) {
                            videoFolders.add(i.coerceAtMost(videoFolders.size), item)
                        } else if (videoFolders[existingIndex] != item) {
                            videoFolders[existingIndex] = item
                        }
                    }
                    for (i in scanned.indices) {
                        if (i < videoFolders.size && videoFolders[i].id != scanned[i].id) {
                            val targetIdx = videoFolders.indexOfFirst { it.id == scanned[i].id }
                            if (targetIdx != -1) {
                                val el = videoFolders.removeAt(targetIdx)
                                videoFolders.add(i, el)
                            }
                        }
                    }

                    if (folderStack.isNotEmpty()) {
                        val newStack = mutableListOf<VideoFolder>()
                        var valid = true
                        for (stacked in folderStack) {
                            val matched = findFolderInTree(scanned, stacked.id, stacked.path)
                            if (matched != null) newStack.add(matched)
                            else {
                                valid = false
                                break
                            }
                        }
                        if (valid && newStack.isNotEmpty()) {
                            folderStack.clear()
                            folderStack.addAll(newStack)
                            syncFolderStackToViewModel()
                        } else if (!valid) {
                            folderStack.clear()
                            syncFolderStackToViewModel()
                        }
                    }
                }
            }
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                if (showIndicator) {
                    isManualRefreshing = false
                } else {
                    reloadGate[0] = false
                    if (reloadGate[1]) {
                        reloadGate[1] = false
                        reloadFolders(false)
                    }
                }
            }
        }
    }
}

internal suspend fun HomeScreenState.reloadFoldersAndWaitAfterMutation() {
    val scanned = withContext(Dispatchers.IO) {
        VideoFolderScanner.scanVideoFolders(context, customFolders.toList())
    }
    withContext(Dispatchers.Main) {
        val newIds = scanned.map { it.id }.toSet()
        videoFolders.removeAll { it.id !in newIds }
        for (i in scanned.indices) {
            val item = scanned[i]
            val existingIndex = videoFolders.indexOfFirst { it.id == item.id }
            if (existingIndex == -1) videoFolders.add(i.coerceAtMost(videoFolders.size), item)
            else if (videoFolders[existingIndex] != item) videoFolders[existingIndex] = item
        }
        for (i in scanned.indices) {
            if (i < videoFolders.size && videoFolders[i].id != scanned[i].id) {
                val targetIdx = videoFolders.indexOfFirst { it.id == scanned[i].id }
                if (targetIdx != -1) {
                    val item = videoFolders.removeAt(targetIdx)
                    videoFolders.add(i, item)
                }
            }
        }
        if (folderStack.isNotEmpty()) {
            val newStack = folderStack.mapNotNull { stacked ->
                findFolderInTree(scanned, stacked.id, stacked.path)
            }
            if (newStack.size == folderStack.size) {
                folderStack.clear()
                folderStack.addAll(newStack)
                syncFolderStackToViewModel()
            } else {
                folderStack.clear()
                syncFolderStackToViewModel()
            }
        }
    }
}

internal fun HomeScreenState.handleFolderRename(folder: VideoFolder, newName: String) {
    val trimmed = newName.trim()
    if (trimmed.isBlank() || trimmed == folder.name) {
        renamingFolderId = null
        return
    }
    coroutineScope.launch(Dispatchers.IO) {
        val success = VideoFileManager.renameFolder(context, folder, trimmed)
        withContext(Dispatchers.Main) {
            if (success) {
                Toast.makeText(context, "Folder renamed to \"$trimmed\"", Toast.LENGTH_SHORT).show()
                if (customFolders.contains(folder.name)) {
                    customFolders.remove(folder.name)
                    customFolders.add(trimmed)
                    SettingsPreferencesManager.saveCustomFolders(context, customFolders.toSet())
                }
                reloadFolders()
                clearSelection()
            } else {
                Toast.makeText(context, "Failed to rename folder", Toast.LENGTH_SHORT).show()
            }
            renamingFolderId = null
        }
    }
}

internal fun HomeScreenState.handleVideoRename(video: VideoItem, newName: String) {
    val trimmed = newName.trim()
    if (trimmed.isBlank()) {
        renamingVideoPath = null
        return
    }
    val srcFile = java.io.File(video.path)
    val ext = srcFile.extension
    val finalName = if (ext.isNotBlank() && !trimmed.endsWith(".$ext", ignoreCase = true)) {
        "$trimmed.$ext"
    } else {
        trimmed
    }
    coroutineScope.launch(Dispatchers.IO) {
        val success = VideoFileManager.renameVideo(context, video, finalName)
        withContext(Dispatchers.Main) {
            if (success) {
                Toast.makeText(context, "Video renamed to \"$finalName\"", Toast.LENGTH_SHORT).show()
                reloadFolders()
                clearSelection()
            } else {
                Toast.makeText(context, "Failed to rename video", Toast.LENGTH_SHORT).show()
            }
            renamingVideoPath = null
        }
    }
}
