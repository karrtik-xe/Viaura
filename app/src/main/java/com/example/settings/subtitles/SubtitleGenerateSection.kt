package com.example.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.subtitles.generate.TinyAsrCatalogEntry
import com.example.subtitles.generate.TinyAsrLanguageOption
import com.example.subtitles.generate.TinyAsrModelCatalog
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.LocalAppFontFamily
import com.example.ui.theme.Neutral
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Settings dashboard card at the bottom of the Subtitles tab for searching, downloading,
 * and managing on-device tinyasr speech models (auto-uses the video's selected audio language).
 * Feature: Settings. Entry point: SubtitlesTab (settings/subtitles/SubtitleSettingsTab.kt).
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun SubtitleGenerateSection(
    isDark: Boolean,
    context: Context,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color
) {
    val expressive = LocalMaterial3Expressive.current
    val scope = rememberCoroutineScope()
    var isExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<TinyAsrCatalogEntry>>(emptyList()) }
    var options by remember { mutableStateOf<List<TinyAsrLanguageOption>>(emptyList()) }
    var isLoadingCatalog by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableStateOf(0) }
    var pendingDeletePack by remember { mutableStateOf<Pair<String, String>?>(null) }

    val progressMap = remember { mutableStateMapOf<String, Int>() }
    val activeJobs = remember { mutableStateMapOf<String, Job>() }

    LaunchedEffect(isExpanded) {
        if (entries.isEmpty()) {
            isLoadingCatalog = true
            val loaded = TinyAsrModelCatalog.loadEntries(context, forceRefresh = isExpanded)
            entries = loaded
            options = TinyAsrModelCatalog.buildLanguageOptions(loaded)
            isLoadingCatalog = false
        }
    }

    val downloadedPackCount = remember(options, refreshNonce) {
        options.map { it.packFileName }.distinct()
            .count { TinyAsrModelCatalog.isPackDownloaded(context, it) }
    }

    pendingDeletePack?.let { (fileName, label) ->
        DeleteConfirmSheet(
            title = "Delete speech model?",
            message = "This removes \"$label\" ($fileName) from device storage.",
            itemNames = listOf(label),
            isDark = isDark,
            onDismiss = { pendingDeletePack = null },
            onConfirm = {
                pendingDeletePack = null
                TinyAsrModelCatalog.deletePack(context, fileName)
                refreshNonce++
                Toast.makeText(context, "Deleted $label model", Toast.LENGTH_SHORT).show()
            }
        )
    }

    fun startPackDownload(entry: TinyAsrCatalogEntry, label: String, ensureVad: Boolean) {
        val packKey = entry.unpackedFileName
        if (activeJobs.containsKey(packKey)) return
        progressMap[packKey] = 0
        val job = scope.launch {
            try {
                if (ensureVad) {
                    val vadEntry = TinyAsrModelCatalog.findEntryForCode(entries, TinyAsrModelCatalog.CODE_VAD)
                    if (vadEntry != null && !TinyAsrModelCatalog.isPackDownloaded(context, vadEntry.unpackedFileName)) {
                        val vadRes = TinyAsrModelCatalog.downloadAndUnpack(context, vadEntry) {}
                        if (vadRes.isFailure) {
                            Toast.makeText(
                                context,
                                "Silero VAD download failed: ${vadRes.exceptionOrNull()?.message}",
                                Toast.LENGTH_LONG
                            ).show()
                            return@launch
                        }
                    }
                }
                val res = TinyAsrModelCatalog.downloadAndUnpack(context, entry) { pct ->
                    progressMap[packKey] = pct
                }
                res.fold(
                    onSuccess = {
                        refreshNonce++
                        Toast.makeText(context, "$label model ready", Toast.LENGTH_SHORT).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(context, "Download failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                )
            } catch (_: CancellationException) {
                Toast.makeText(context, "Download cancelled", Toast.LENGTH_SHORT).show()
            } finally {
                progressMap.remove(packKey)
                activeJobs.remove(packKey)
                refreshNonce++
            }
        }
        activeJobs[packKey] = job
    }

    GroupedGlassColumn(
        title = "GENERATE SUBTITLES",
        isDark = isDark,
        originalCorner = 20.dp,
        originalContentPadding = PaddingValues(16.dp),
        originalCardBg = cardBg,
        originalBorderColor = borderColor
    ) {
        segment { pos ->
            GlassSegment(
                position = pos,
                isDark = isDark,
                offFill = cardBg,
                offBorderColor = borderColor,
                contentPadding = PaddingValues(0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isExpanded = !isExpanded }
                            .padding(if (expressive) 16.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (expressive) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(AccentSkyBlue.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    StyledIcon(
                                        drawableRes = R.drawable.viaura_generate_subtitle,
                                        contentDescription = null,
                                        tint = AccentSkyBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(AccentSkyBlue.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    StyledIcon(
                                        drawableRes = R.drawable.viaura_generate_subtitle,
                                        contentDescription = null,
                                        tint = AccentSkyBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Generate Subtitles",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryText
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (downloadedPackCount > 0) {
                                        "$downloadedPackCount model${if (downloadedPackCount == 1) "" else "s"} ready • Offline ASR"
                                    } else {
                                        "Download offline speech models (~30–38 MB)"
                                    },
                                    fontSize = 11.5.sp,
                                    color = if (downloadedPackCount > 0) AccentSkyBlue else secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isExpanded) AccentSkyBlue.copy(alpha = 0.18f)
                                    else if (isDark) Color.White.copy(alpha = 0.08f)
                                    else Color.Black.copy(alpha = 0.05f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                imageVector = if (isExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                contentDescription = if (isExpanded) "Collapse" else "Expand",
                                tint = if (isExpanded) AccentSkyBlue else secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            expandVertically(tween(240, easing = FastOutSlowInEasing)),
                        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            shrinkVertically(tween(220, easing = FastOutSlowInEasing))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = if (expressive) 16.dp else 0.dp,
                                    end = if (expressive) 16.dp else 0.dp,
                                    bottom = if (expressive) 16.dp else 0.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(color = borderColor)

                            Text(
                                text = "Automatically uses the selected video audio track's language. Silero VAD skips silence & noise for accurate timing.",
                                fontSize = 12.sp,
                                color = secondaryText,
                                lineHeight = 16.sp
                            )

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = {
                                    Text(
                                        text = "Search language",
                                        fontFamily = LocalAppFontFamily.current
                                    )
                                },
                                placeholder = {
                                    Text(
                                        text = "Japanese, Hindi, English...",
                                        fontSize = 13.sp,
                                        fontFamily = LocalAppFontFamily.current,
                                        color = secondaryText.copy(alpha = 0.6f)
                                    )
                                },
                                leadingIcon = {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = secondaryText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotBlank()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            StyledIcon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Clear",
                                                tint = secondaryText,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    fontFamily = LocalAppFontFamily.current,
                                    fontSize = 14.sp,
                                    color = primaryText
                                ),
                                shape = RoundedCornerShape(22.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AccentSkyBlue,
                                    unfocusedBorderColor = borderColor,
                                    focusedLabelColor = AccentSkyBlue,
                                    unfocusedLabelColor = secondaryText,
                                    focusedTextColor = primaryText,
                                    unfocusedTextColor = primaryText,
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    cursorColor = AccentSkyBlue
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Optional helper row: tinylid auto-detect for videos with unknown ("und") audio language
                            val lidEntry = remember(entries) {
                                TinyAsrModelCatalog.findEntryForCode(entries, TinyAsrModelCatalog.CODE_LID)
                            }
                            if (lidEntry != null) {
                                val lidDownloaded = remember(refreshNonce, lidEntry) {
                                    TinyAsrModelCatalog.isPackDownloaded(context, lidEntry.unpackedFileName)
                                }
                                val lidProg = progressMap[lidEntry.unpackedFileName]
                                ModelDownloadRow(
                                    title = "Auto-detect Language (tinylid)",
                                    subtitle = "Used only when video audio language is unknown (~3.9 MB)",
                                    isDownloaded = lidDownloaded,
                                    progressPercent = lidProg,
                                    isDark = isDark,
                                    borderColor = borderColor,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    onDownload = { startPackDownload(lidEntry, "Auto-detect (tinylid)", ensureVad = true) },
                                    onCancel = { activeJobs[lidEntry.unpackedFileName]?.cancel() },
                                    onDelete = { pendingDeletePack = lidEntry.unpackedFileName to "Auto-detect (tinylid)" }
                                )
                            }

                            if (isLoadingCatalog && options.isEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = AccentSkyBlue,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Loading models...", fontSize = 12.sp, color = secondaryText)
                                }
                            } else {
                                val filtered = remember(options, searchQuery) {
                                    val q = searchQuery.trim().lowercase(Locale.ROOT)
                                    if (q.isEmpty()) options
                                    else options.filter { opt ->
                                        opt.displayName.lowercase(Locale.ROOT).contains(q) ||
                                            opt.code.lowercase(Locale.ROOT).contains(q) ||
                                            opt.sharedLanguageNames.any { it.lowercase(Locale.ROOT).contains(q) }
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 310.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    filtered.forEach { opt ->
                                        val downloaded = remember(refreshNonce, opt.packFileName) {
                                            TinyAsrModelCatalog.isPackDownloaded(context, opt.packFileName)
                                        }
                                        val prog = progressMap[opt.packFileName]
                                        val sizeText = String.format(Locale.US, "~%.1f MB", opt.estimatedMb)
                                        val subText = if (opt.sharedLanguageNames.size > 1) {
                                            "$sizeText • Includes ${opt.sharedLanguageNames.take(3).joinToString(", ")}"
                                        } else {
                                            "$sizeText • ${opt.code}"
                                        }
                                        val matchingEntry = entries.firstOrNull {
                                            it.unpackedFileName == opt.packFileName && it.version == opt.version
                                        } ?: TinyAsrCatalogEntry(listOf(opt.code), opt.modelUrl, opt.version)

                                        ModelDownloadRow(
                                            title = opt.displayName,
                                            subtitle = subText,
                                            isDownloaded = downloaded,
                                            progressPercent = prog,
                                            isDark = isDark,
                                            borderColor = borderColor,
                                            primaryText = primaryText,
                                            secondaryText = secondaryText,
                                            onDownload = { startPackDownload(matchingEntry, opt.displayName, ensureVad = true) },
                                            onCancel = { activeJobs[opt.packFileName]?.cancel() },
                                            onDelete = { pendingDeletePack = opt.packFileName to opt.displayName }
                                        )
                                    }
                                    if (filtered.isEmpty()) {
                                        Text(
                                            text = "No matching language models found.",
                                            fontSize = 12.sp,
                                            color = secondaryText,
                                            modifier = Modifier.padding(vertical = 8.dp)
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

@Composable
private fun ModelDownloadRow(
    title: String,
    subtitle: String,
    isDownloaded: Boolean,
    progressPercent: Int?,
    isDark: Boolean,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val bg = if (isDark) Neutral.D0F172A.copy(alpha = 0.55f) else Neutral.F1F5F9.copy(alpha = 0.85f)
    val stroke = if (isDownloaded) AccentSkyBlue.copy(alpha = 0.45f) else borderColor

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, stroke, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (progressPercent != null) "Downloading... $progressPercent%" else subtitle,
                fontSize = 11.sp,
                color = if (progressPercent != null || isDownloaded) AccentSkyBlue else secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        when {
            progressPercent != null -> {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { onCancel() },
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        progress = { (progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.size(28.dp),
                        color = AccentSkyBlue,
                        trackColor = AccentSkyBlue.copy(alpha = 0.2f),
                        strokeWidth = 2.4.dp
                    )
                    StyledIcon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Cancel download",
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            isDownloaded -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AccentSkyBlue.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Ready",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentSkyBlue
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { onDelete() },
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Delete model",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(AccentSkyBlue.copy(alpha = 0.16f))
                        .clickable { onDownload() },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Download model",
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
