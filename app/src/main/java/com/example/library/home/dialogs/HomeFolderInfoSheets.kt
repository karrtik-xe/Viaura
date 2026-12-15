package com.example.ui.screens

/**
 * Liquid glass folder information bottom sheets for video and audio folders.
 * Feature: Home Folder Information Sheets. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */

import com.example.ui.theme.Neutral
import androidx.compose.foundation.Image
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.LocalPanelTransparency
import com.example.ui.components.glassPanelColor
import com.example.ui.components.glassCardBorder
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.ui.components.StyledIcon
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.SegmentPosition
import com.example.ui.components.expressiveIconShape
import com.example.ui.components.expressiveListSpacing
import com.example.ui.components.rememberGridSegmentShape
import com.example.ui.components.rememberSegmentShape
import com.example.ui.components.segmentPositionFor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.loadVideoThumbnail
import com.example.ui.state.ThumbnailQuality
import com.example.ui.state.ThumbnailStrategy
import java.io.File
import java.util.Locale
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun FolderInformationSheet(
    folder: VideoFolder,
    isDark: Boolean,
    glassBlurTransparency: Float,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val surface = if (isDark) DarkGlassSurface else LightGlassSurface
    val border = if (isDark) DarkGlassBorder else LightGlassBorder
    var actualSize by remember(folder.path) { mutableStateOf(folder.totalSizeBytes) }
    var createdText by remember(folder.path) { mutableStateOf(folder.formattedDate) }
    var formatSummary by remember(folder.path) { mutableStateOf("") }
    var expanded by remember(folder.path) { mutableStateOf(true) }
    val allVideos = remember(folder.path) { folder.getAllVideos() }

    LaunchedEffect(folder.path) {
        val result = withContext(Dispatchers.IO) {
            var size = folder.totalSizeBytes
            var created = folder.formattedDate
            try {
                val root = File(folder.path)
                if (root.exists()) {
                    size = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                    val attrs = java.nio.file.Files.readAttributes(
                        root.toPath(),
                        java.nio.file.attribute.BasicFileAttributes::class.java
                    )
                    val createdMs = attrs.creationTime().toMillis()
                    if (createdMs > 0) {
                        created = java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(java.util.Date(createdMs))
                    }
                }
            } catch (_: Throwable) {}
            val grouped = allVideos.groupingBy {
                it.displayName.substringAfterLast('.', "unknown").uppercase(Locale.ROOT)
            }.eachCount()
            Triple(size, created, if (grouped.isEmpty()) "No videos" else grouped.entries.sortedBy { it.key }.joinToString(" • ") { "${it.value} ${it.key}" })
        }
        actualSize = result.first
        createdText = result.second
        formatSummary = result.third
    }

    val alpha = (glassBlurTransparency / 100f).coerceIn(.15f, 1f)
    BackHandler(onBack = onDismiss)
    // Own dialog window (like the Delete / Download / Playlist sheets): Liquid Glass can blur the screen behind it and the
    // sheet reaches the real bottom edge of the display.
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false
        )
    ) {
    com.example.ui.components.EdgeToEdgeSheetWindowEffect()
    androidx.compose.animation.AnimatedVisibility(
        visible = true,
        enter = slideInVertically(animationSpec = tween(340)) { it } + fadeIn(tween(220)),
        exit = shrinkVertically(tween(220)) + fadeOut(tween(160)),
        modifier = Modifier.fillMaxSize()
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            val sheetBg = glassPanelColor(isDark, LocalPanelTransparency.current)
            val sheetInteractionSource = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = sheetInteractionSource,
                        indication = null
                    ) { /* Consume touch events so backdrop doesn't trigger */ }
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(sheetBg)
                    .glassCardBorder(1.dp, border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), isDark)
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .navigationBarsPadding()
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(expressiveIconShape(CircleShape)).background(AccentGradient), contentAlignment = Alignment.Center) {
                        StyledIcon(imageVector = Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(21.dp), tint = Color.White)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(folder.name, color = primary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(folder.path, color = secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(14.dp))
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(expressiveListSpacing())
                ) {
                    item {
                        InfoStatGrid(
                            listOf(
                                "Folder Size" to formatFolderSize(actualSize),
                                "Video Count" to allVideos.size.toString(),
                                "Video Formats" to formatSummary,
                                "Total Duration" to formatFolderDuration(allVideos.sumOf { it.durationMs }),
                                "Created" to createdText
                            ),
                            primary, secondary, surface, border, isDark
                        )
                    }
                    if (allVideos.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { expanded = !expanded }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!LocalMaterial3Expressive.current) {
                                    Text("Media inside", color = primary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                } else {
                                    ExpressiveSectionHeader(title = "Media inside", isDark = isDark, titleColor = primary, modifier = Modifier.weight(1f))
                                }
                                Box(
                                    Modifier.size(32.dp).clip(expressiveIconShape(CircleShape))
                                        .background(if (isDark) Color.White.copy(alpha = .08f) else Color.Black.copy(alpha = .06f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    StyledIcon(
                                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = if (expanded) "Collapse" else "Expand",
                                        modifier = Modifier.size(20.dp),
                                        tint = secondary
                                    )
                                }
                            }
                        }
                        if (expanded) {
                            val previewVideos = allVideos.take(60)
                            itemsIndexed(previewVideos, key = { _, it -> it.path }) { idx, item ->
                                FolderMediaPreviewRow(item, isDark, segmentPositionFor(idx, previewVideos.size))
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun FolderMediaPreviewRow(video: VideoItem, isDark: Boolean, segmentPosition: SegmentPosition = SegmentPosition.Single) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var bitmap by remember(video.path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(video.path) {
        bitmap = loadVideoThumbnail(
            context, video.id, video.uri, video.path,
            ThumbnailStrategy.SMART, ThumbnailQuality.MEDIUM, false
        )
    }
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val expressive = LocalMaterial3Expressive.current
    val rowShape = rememberSegmentShape(segmentPosition, outer = 20.dp, inner = 6.dp, originalCorner = 14.dp)
    Row(
        Modifier.fillMaxWidth().clip(rowShape)
            .background(
                if (!expressive) {
                    if (isDark) Color.White.copy(alpha = .045f) else Color.Black.copy(alpha = .035f)
                } else {
                    if (isDark) Color.White.copy(alpha = .065f) else Color.Black.copy(alpha = .045f)
                }
            )
            .padding(if (expressive) 8.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(62.dp, 38.dp).clip(RoundedCornerShape(9.dp)).background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0), contentAlignment = Alignment.Center) {
            if (bitmap != null) Image(bitmap!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else StyledIcon(imageVector = Icons.Outlined.Movie, contentDescription = null, modifier = Modifier.size(19.dp), tint = secondary)
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(video.displayName, color = primary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${video.extensionTag} • ${video.durationFormatted} • ${video.formattedSize}", color = secondary, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun AudioFolderInformationSheet(
    folder: AudioFolderItem,
    isDark: Boolean,
    glassBlurTransparency: Float,
    onDismiss: () -> Unit
) {
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val surface = if (isDark) DarkGlassSurface else LightGlassSurface
    val border = if (isDark) DarkGlassBorder else LightGlassBorder
    val alpha = (glassBlurTransparency / 100f).coerceIn(.15f, 1f)
    BackHandler(onBack = onDismiss)
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false
        )
    ) {
    com.example.ui.components.EdgeToEdgeSheetWindowEffect()
    AnimatedVisibility(
        visible = true,
        enter = slideInVertically(tween(340)) { it } + fadeIn(tween(220)),
        exit = shrinkVertically(tween(220)) + fadeOut(tween(160)),
        modifier = Modifier.fillMaxSize()
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            val sheetInteractionSource = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = sheetInteractionSource,
                        indication = null
                    ) { /* Consume touch events */ }
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(glassPanelColor(isDark, LocalPanelTransparency.current))
                    .glassCardBorder(1.dp, border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), isDark)
                    .padding(16.dp)
                    .navigationBarsPadding()
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(expressiveIconShape(CircleShape)).background(AccentGradient), contentAlignment = Alignment.Center) {
                        StyledIcon(imageVector = Icons.Outlined.MusicNote, contentDescription = null, modifier = Modifier.size(21.dp), tint = Color.White)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(folder.name, color = primary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(folder.path, color = secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(14.dp))
                InfoStatGrid(
                    listOf(
                        "Audio Files" to folder.trackCount.toString(),
                        "Folder Size" to folder.formattedSize,
                        "Total Duration" to folder.formattedDuration,
                        "Modified" to folder.formattedDate.ifBlank { "—" }
                    ),
                    primary, secondary, surface, border, isDark
                )
            }
        }
    }
    }
}

@Composable
private fun InfoStatGrid(
    items: List<Pair<String, String>>,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color,
    isDark: Boolean = com.example.ui.theme.isAppInDarkTheme()
) {
    if (!LocalMaterial3Expressive.current) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(surface)
                .border(1.dp, border, RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items.forEach { (key, value) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(key, color = secondary, fontSize = 11.5.sp, modifier = Modifier.width(115.dp))
                    Text(value.ifBlank { "—" }, color = primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        var i = 0
        while (i < items.size) {
            val leftIdx = i
            val rightIdx = i + 1
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                val (k1, v1) = items[leftIdx]
                val s1 = rememberGridSegmentShape(leftIdx, items.size, columns = 2, outer = 20.dp, inner = 5.dp)
                Column(
                    Modifier
                        .weight(1f)
                        .liquidGlassOr(
                            enabled = LocalLiquidGlass.current,
                            shape = s1,
                            fallbackBg = surface,
                            fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, border),
                            borderColor = border,
                            isDark = isDark
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(k1, color = secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(3.dp))
                    Text(v1.ifBlank { "—" }, color = primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                if (rightIdx < items.size) {
                    val (k2, v2) = items[rightIdx]
                    val s2 = rememberGridSegmentShape(rightIdx, items.size, columns = 2, outer = 20.dp, inner = 5.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .liquidGlassOr(
                                enabled = LocalLiquidGlass.current,
                                shape = s2,
                                fallbackBg = surface,
                                fallbackBorder = androidx.compose.foundation.BorderStroke(1.dp, border),
                                borderColor = border,
                                isDark = isDark
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(k2, color = secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        Text(v2.ifBlank { "—" }, color = primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            i += 2
        }
    }
}

private fun formatFolderSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) { value /= 1024.0; index++ }
    return "%.1f %s".format(Locale.US, value, units[index])
}

private fun formatFolderDuration(ms: Long): String {
    if (ms <= 0) return "00:00"
    val total = ms / 1000
    return if (total >= 3600) "%02d:%02d:%02d".format(Locale.US, total / 3600, (total % 3600) / 60, total % 60)
    else "%02d:%02d".format(Locale.US, total / 60, total % 60)
}
