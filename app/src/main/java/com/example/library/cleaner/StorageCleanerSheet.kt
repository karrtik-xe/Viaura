package com.example.library.cleaner

import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.formatFileSize
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageCleanerSheet(
    isDark: Boolean,
    onFilesDeleted: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val containerBg = if (isDark) Color(0xFF0E1526) else Color(0xFFF6F9FF)
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    var scanning by remember { mutableStateOf(true) }
    var scanResult by remember { mutableStateOf<StorageCleanerScanResult?>(null) }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Exact Dupes, 1 = Similar Titles, 2 = Large & Watched
    val selectedMap = remember { mutableStateMapOf<String, CleanerMediaFile>() }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    fun rescan() {
        scope.launch {
            scanning = true
            selectedMap.clear()
            scanResult = StorageCleanerEngine.scan(context)
            scanning = false
        }
    }

    LaunchedEffect(Unit) { rescan() }

    val selectedBytes = selectedMap.values.sumOf { it.sizeBytes }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = containerBg,
        contentColor = primaryText,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.CleaningServices, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Column {
                        Text("Duplicate & Storage Cleaner", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        val sub = scanResult?.let {
                            "${it.totalFilesScanned} files · ${formatFileSize(it.totalRecoverableBytes)} duplicate space"
                        } ?: "Scanning media library…"
                        Text(sub, fontSize = 11.5.sp, color = secondaryText)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = secondaryText)
                }
            }

            // Category Pills
            val res = scanResult
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tabs = listOf(
                    "Exact (${res?.exactDuplicates?.size ?: 0})",
                    "Similar (${res?.similarTitleGroups?.size ?: 0})",
                    "Large/Watched (${res?.largeOrWatchedFiles?.size ?: 0})"
                )
                tabs.forEachIndexed { idx, label ->
                    val sel = activeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (sel) AccentGradient else SolidColor(cardBg))
                            .border(1.dp, if (sel) Color.Transparent else borderColor, RoundedCornerShape(50))
                            .clickable { activeTab = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) Color.White else primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Smart Select Duplicates Button (when on Exact or Similar tab)
            if (!scanning && res != null && activeTab < 2) {
                val groups = if (activeTab == 0) res.exactDuplicates else res.similarTitleGroups
                if (groups.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentSkyBlueStrong.copy(alpha = 0.14f))
                            .border(1.dp, AccentSkyBlueStrong.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable {
                                groups.forEach { g ->
                                    // Keep the largest / newest copy; select the others for cleanup
                                    val sorted = g.items.sortedWith(
                                        compareByDescending<CleanerMediaFile> { it.sizeBytes }.thenByDescending { it.dateModified }
                                    )
                                    sorted.drop(1).forEach { selectedMap[it.path] = it }
                                }
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.AutoDelete, contentDescription = null, tint = AccentSkyBlueStrong, modifier = Modifier.size(17.dp))
                            Text("Smart Select Extra Copies (Keep Best)", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlueStrong)
                        }
                    }
                }
            }

            if (scanning) {
                Box(modifier = Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentSkyBlueStrong)
                }
            } else if (res != null) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeTab < 2) {
                        val groups = if (activeTab == 0) res.exactDuplicates else res.similarTitleGroups
                        if (groups.isEmpty()) {
                            item {
                                Text(
                                    text = if (activeTab == 0) "No exact duplicate files found!" else "No similar title variants found!",
                                    fontSize = 14.sp,
                                    color = secondaryText,
                                    modifier = Modifier.padding(vertical = 32.dp)
                                )
                            }
                        } else {
                            items(groups, key = { it.key }) { g ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(cardBg)
                                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(g.title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Text("${g.items.size} copies · ${formatFileSize(g.wastedBytes)} extra", fontSize = 11.5.sp, color = AccentSkyBlueStrong, fontWeight = FontWeight.SemiBold)
                                    }
                                    g.items.forEach { file ->
                                        CleanerFileRow(
                                            file = file,
                                            checked = selectedMap.containsKey(file.path),
                                            isDark = isDark,
                                            primaryText = primaryText,
                                            secondaryText = secondaryText,
                                            onToggle = {
                                                if (selectedMap.containsKey(file.path)) selectedMap.remove(file.path)
                                                else selectedMap[file.path] = file
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        if (res.largeOrWatchedFiles.isEmpty()) {
                            item {
                                Text("No large (>200 MB) or watched files found.", fontSize = 14.sp, color = secondaryText, modifier = Modifier.padding(vertical = 32.dp))
                            }
                        } else {
                            items(res.largeOrWatchedFiles, key = { it.path }) { file ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(cardBg)
                                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                        .padding(10.dp)
                                ) {
                                    CleanerFileRow(
                                        file = file,
                                        checked = selectedMap.containsKey(file.path),
                                        isDark = isDark,
                                        primaryText = primaryText,
                                        secondaryText = secondaryText,
                                        onToggle = {
                                            if (selectedMap.containsKey(file.path)) selectedMap.remove(file.path)
                                            else selectedMap[file.path] = file
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedMap.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFDC2626))
                        .clickable(enabled = !deleting) { confirmDelete = true },
                    contentAlignment = Alignment.Center
                ) {
                    if (deleting) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = Color.White)
                            Text(
                                "Delete ${selectedMap.size} File(s) · Free ${formatFileSize(selectedBytes)}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${selectedMap.size} files?") },
            text = { Text("This will permanently delete the selected files and free ${formatFileSize(selectedBytes)}.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    deleting = true
                    val list = selectedMap.values.toList()
                    scope.launch {
                        val (count, freed) = StorageCleanerEngine.deleteFiles(context, list)
                        deleting = false
                        Toast.makeText(context, "Deleted $count file(s), freed ${formatFileSize(freed)}", Toast.LENGTH_LONG).show()
                        if (count > 0) onFilesDeleted()
                        rescan()
                    }
                }) {
                    Text("Delete", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CleanerFileRow(
    file: CleanerMediaFile,
    checked: Boolean,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (checked) AccentSkyBlueStrong.copy(alpha = 0.12f) else Color.Transparent)
            .clickable { onToggle() }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (checked) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (checked) AccentSkyBlueStrong else secondaryText,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(file.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = buildString {
                append(formatFileSize(file.sizeBytes))
                if (file.resolution.isNotBlank()) append(" · ").append(file.resolution)
                if (file.watchedFraction >= 0.90f) append(" · Watched")
                append(" · ").append(file.path.substringBeforeLast('/').substringAfterLast('/'))
            }
            Text(meta, fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
