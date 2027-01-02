package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.MangaPageTranslator
import com.example.ai.SubtitleTranslationMemory
import com.example.ai.TranslateLanguages
import com.example.subtitles.generate.TranslatedSubtitleStore
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.Neutral
import java.io.File

/**
 * Separate expandable Liquid Glass cache managers for AI Subtitle Translate and AI Manga Translate
 * inside Settings > Advanced > AI Features. Lists saved translated subtitle tracks, translation
 * memory entries, and cached manga chapter names with per-item complete deletion.
 * Feature: AI Translation Cache Management. Entry point: AiFeaturesSettingsTab.kt.
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun AiSubtitleTranslateCacheSection(
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val savedTracks = remember(revision) { TranslatedSubtitleStore.listAll(context) }
    val memoryEntries = remember(revision) { SubtitleTranslationMemory.listEntries(context) }
    val totalBytes = remember(savedTracks, memoryEntries) {
        savedTracks.sumOf { runCatching { File(it.filePath).length() }.getOrDefault(0L) } +
            memoryEntries.sumOf { it.sizeBytes }
    }
    val totalItems = savedTracks.size + memoryEntries.size

    Column(modifier = Modifier.fillMaxWidth()) {
        CacheSectionHeader(
            title = "AI Subtitle Translate Cache",
            subtitle = if (totalItems == 0) "No cached subtitle translations"
            else "$totalItems saved • ${formatCacheSize(totalBytes)}",
            isExpanded = expanded,
            icon = {
                StyledIcon(
                    imageVector = Icons.Outlined.Subtitles,
                    contentDescription = null,
                    tint = AccentSkyBlue,
                    modifier = Modifier.size(20.dp)
                )
            },
            primaryText = primaryText,
            secondaryText = secondaryText,
            onToggle = { expanded = !expanded }
        )
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)) + expandVertically(tween(240, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(200, easing = FastOutSlowInEasing))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (totalItems == 0) {
                    Text("No cached subtitle translations yet", fontSize = 12.sp, color = secondaryText)
                } else {
                    savedTracks.forEach { rec ->
                        val bytes = runCatching { File(rec.filePath).length() }.getOrDefault(0L)
                        CacheEntryRow(
                            title = rec.title.ifBlank { File(rec.filePath).nameWithoutExtension },
                            meta = "${rec.languageLabel} • ${formatCacheSize(bytes)}",
                            isDark = isDark,
                            borderColor = borderColor,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            onDelete = {
                                TranslatedSubtitleStore.removeByFilePath(context, rec.filePath)
                                revision++
                                Toast.makeText(context, "Subtitle translation removed", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    memoryEntries.forEach { entry ->
                        val srcLabel = TranslateLanguages.ALL.firstOrNull { it.code == entry.sourceLang }?.label ?: entry.sourceLang
                        val dstLabel = TranslateLanguages.ALL.firstOrNull { it.code == entry.targetLang }?.label ?: entry.targetLang
                        CacheEntryRow(
                            title = "$srcLabel → $dstLabel",
                            meta = "${entry.entryCount} lines • ${formatCacheSize(entry.sizeBytes)}",
                            isDark = isDark,
                            borderColor = borderColor,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            onDelete = {
                                SubtitleTranslationMemory.deleteEntry(context, entry.key)
                                revision++
                                Toast.makeText(context, "Translation memory removed", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    Text(
                        "Clear all subtitle translation cache",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentSkyBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                TranslatedSubtitleStore.clearAll(context)
                                SubtitleTranslationMemory.clear(context)
                                revision++
                                Toast.makeText(context, "Subtitle translation cache cleared", Toast.LENGTH_SHORT).show()
                            }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun AiMangaTranslateCacheSection(
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val chapters = remember(revision) { MangaPageTranslator.listCachedChapters(context) }
    val totalPages = remember(chapters) { chapters.sumOf { it.pageKeys.size } }
    val totalBytes = remember(chapters) { chapters.sumOf { it.sizeBytes } }

    Column(modifier = Modifier.fillMaxWidth()) {
        CacheSectionHeader(
            title = "AI Manga Translate Cache",
            subtitle = if (chapters.isEmpty()) "No cached manga chapters"
            else "${chapters.size} chapters • $totalPages pages • ${formatCacheSize(totalBytes)}",
            isExpanded = expanded,
            icon = {
                StyledIcon(
                    drawableRes = R.drawable.viaura_aitranslate,
                    contentDescription = null,
                    tint = AccentSkyBlue,
                    modifier = Modifier.size(20.dp)
                )
            },
            primaryText = primaryText,
            secondaryText = secondaryText,
            onToggle = { expanded = !expanded }
        )
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)) + expandVertically(tween(240, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(200, easing = FastOutSlowInEasing))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (chapters.isEmpty()) {
                    Text("No cached manga chapters yet", fontSize = 12.sp, color = secondaryText)
                } else {
                    chapters.forEach { ch ->
                        val langLabel = TranslateLanguages.ALL.firstOrNull { it.code == ch.languageCode }?.label
                            ?: ch.languageCode.takeIf(String::isNotBlank)
                        val meta = buildString {
                            append("${ch.pageKeys.size} pages")
                            if (!langLabel.isNullOrBlank()) append(" • $langLabel")
                            append(" • ${formatCacheSize(ch.sizeBytes)}")
                        }
                        CacheEntryRow(
                            title = ch.title,
                            meta = meta,
                            isDark = isDark,
                            borderColor = borderColor,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            onDelete = {
                                MangaPageTranslator.deleteCachedChapter(context, ch.key)
                                revision++
                                Toast.makeText(context, "Chapter cache removed", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    Text(
                        "Clear all manga translation cache",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentSkyBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                MangaPageTranslator.clearCache(context)
                                revision++
                                Toast.makeText(context, "Manga translation cache cleared", Toast.LENGTH_SHORT).show()
                            }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CacheSectionHeader(
    title: String,
    subtitle: String,
    isExpanded: Boolean,
    icon: @Composable () -> Unit,
    primaryText: Color,
    secondaryText: Color,
    onToggle: () -> Unit
) {
    val arrowRot by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "cacheArrowRot"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AccentSkyBlue.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) { icon() }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = primaryText)
            Text(subtitle, fontSize = 11.5.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        StyledIcon(
            drawableRes = R.drawable.viaura_list_arrow_down,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = secondaryText,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = arrowRot }
        )
    }
}

@Composable
private fun CacheEntryRow(
    title: String,
    meta: String,
    isDark: Boolean,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    onDelete: () -> Unit
) {
    val rowBg = if (isDark) Color.White.copy(alpha = 0.05f) else Neutral.D0F172A.copy(alpha = 0.04f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg)
            .border(0.8.dp, borderColor.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = primaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = meta,
                fontSize = 11.sp,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable { onDelete() },
            contentAlignment = Alignment.Center
        ) {
            StyledIcon(
                drawableRes = R.drawable.viaura_trash_bin_2,
                contentDescription = "Delete cached item",
                tint = Color(0xFFEF4444),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun formatCacheSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "${"%.1f".format(bytes / (1024f * 1024f))} MB"
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
