package com.example.ui.screens

import com.example.ui.theme.Neutral

import com.example.ui.components.LiquidDialogBlur
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.liquidGlassEdge
import com.example.ui.components.liquidGlassSheenBrush
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.player.AudioPlaybackManager
import com.example.domain.lyrics.Lyrics
import com.example.domain.lyrics.LyricsSourceType
import com.example.data.lyrics.LyricsTranslationService
import com.example.ui.components.AudioLyricsContent
import com.example.ui.components.LyricsProviderPickerDialog
import com.example.ui.components.LyricsPlaceholderLines
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.StyledIcon
import com.example.ui.components.SubtitleFileTreeDialog
import com.example.ui.components.ViauraGlassBottomSheet
import com.example.ui.components.viauraSheetSpringBounce
import com.example.ui.theme.AccentSkyBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/**
 * Lyrics translation language picker, track info inspector, and lyrics import/provider modal sheets for [AudioPlayerScreen].
 * Feature: Full-screen audio player UI (`AudioPlayerScreen`).
 * Entry point: `audio/ui/AudioPlayerFullScreen.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
@Composable
internal fun AudioPlayerScreenState.AudioPlayerLyricsLanguagePickerOverlay() {
if (showLyricsLanguagePicker) {
    com.example.ui.components.LyricsFloatingSheet(
        title = "Translate lyrics",
        subtitle = "No API key required • Internet connection needed",
        isDark = isDark,
        onDismiss = { showLyricsLanguagePicker = false }
    ) {
            val expressiveLyrics = com.example.ui.components.LocalMaterial3Expressive.current
            if (!expressiveLyrics) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(false to "Dual line", true to "Replace original").forEach { (replaceMode, label) ->
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .background(if (lyricsTranslationReplaceMode == replaceMode) AccentSkyBlue.copy(alpha = 0.18f) else Color.Transparent)
                                .border(1.dp, if (lyricsTranslationReplaceMode == replaceMode) AccentSkyBlue else borderColor, RoundedCornerShape(12.dp))
                                .clickable {
                                    lyricsTranslationReplaceMode = replaceMode
                                    lyricsTranslatePrefs.edit().putBoolean("replace_translation", replaceMode).apply()
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, color = if (lyricsTranslationReplaceMode == replaceMode) AccentSkyBlue else primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                com.example.ui.components.ExpressiveConnectedTabBar(
                    items = listOf(false, true),
                    selectedItem = lyricsTranslationReplaceMode,
                    label = { if (!it) "Dual line" else "Replace original" },
                    isDark = isDark,
                    borderColor = borderColor,
                    onSelect = { replaceMode ->
                        lyricsTranslationReplaceMode = replaceMode
                        lyricsTranslatePrefs.edit().putBoolean("replace_translation", replaceMode).apply()
                    }
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            BasicTextField(
                value = lyricsLanguageSearch,
                onValueChange = { lyricsLanguageSearch = it },
                singleLine = true,
                textStyle = TextStyle(fontFamily = com.example.ui.theme.LocalAppFontFamily.current, color = primaryText, fontSize = 14.sp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (isDark) Color(0xFF202B38) else Color(0xFFE8EDF1))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                decorationBox = { innerTextField ->
                    Box {
                        if (lyricsLanguageSearch.isBlank()) Text("Search language…", color = secondaryText, fontSize = 14.sp)
                        innerTextField()
                    }
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (showTranslatedLyrics) {
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .clickable { translateLyricsTo("__original") }.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Show original lyrics", color = primaryText, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    StyledIcon(imageVector = Icons.Outlined.Check, contentDescription = null, tint = AccentSkyBlue, modifier = Modifier.size(18.dp))
                }
            }
            val filteredLyricsLanguages = remember(lyricsLanguageSearch) {
                LyricsTranslationService.languages.filter { (code, label) ->
                    code.contains(lyricsLanguageSearch, ignoreCase = true) || label.contains(lyricsLanguageSearch, ignoreCase = true)
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 0.dp))
            ) {
                itemsIndexed(filteredLyricsLanguages, key = { _, item -> item.first }) { idx, language ->
                    val rowShape = com.example.ui.components.rememberSegmentShape(
                        com.example.ui.components.segmentPositionFor(idx, filteredLyricsLanguages.size),
                        outer = 20.dp,
                        inner = 6.dp,
                        originalCorner = 12.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(rowShape)
                            .background(
                                if (targetLyricsLanguage == language.first && showTranslatedLyrics) AccentSkyBlue.copy(alpha = if (expressiveLyrics) 0.16f else 0.13f)
                                else if (expressiveLyrics) {
                                    if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.03f)
                                } else Color.Transparent
                            )
                            .clickable { translateLyricsTo(language.first) }
                            .padding(horizontal = if (expressiveLyrics) 14.dp else 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(language.second, color = primaryText, fontWeight = if (targetLyricsLanguage == language.first) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
                        if (targetLyricsLanguage == language.first && showTranslatedLyrics) {
                            StyledIcon(imageVector = Icons.Outlined.Check, contentDescription = "Selected", tint = AccentSkyBlue, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
    }
}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioPlayerScreenState.AudioPlayerInfoModalSheets() {
if (showInfoSheet) {
    val isOnlineAudio = track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX) ||
        track.uri.toString().startsWith("http")
    val trackAsVideoItem = remember(track.id, track.path, track.uri, durationMs) {
        val rawName = track.path.substringAfterLast('/').ifBlank {
            val ext = track.format.trim().lowercase()
            if (ext.isNotBlank()) "${track.title}.$ext" else track.title
        }
        VideoItem(
            id = track.id,
            uri = track.uri,
            displayName = rawName,
            path = track.path,
            sizeBytes = track.sizeBytes,
            durationMs = track.durationMs.takeIf { it > 0L } ?: durationMs,
            dateModified = 0L
        )
    }
    val infoUiState = remember(isDark) {
        com.example.ui.state.SettingsPreferencesManager.loadSettings(context)
    }
    ViauraGlassBottomSheet(
        isDark = isDark,
        onDismissRequest = { showInfoSheet = false },
        bottomPadding = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
        ) {
            MediaInformationScreen(
                video = trackAsVideoItem,
                uiState = infoUiState,
                onBack = { showInfoSheet = false },
                isAudio = true,
                embeddedInSheet = true,
                onEditClick = if (!isOnlineAudio) {
                    {
                        showInfoSheet = false
                        showTagEditorSheet = true
                    }
                } else null,
                onOnlineDownload = if (isOnlineAudio) {
                    {
                        showInfoDownloadSheet = true
                    }
                } else null,
                liveLyricsContent = if (isOnlineAudio) {
                    {
                        ExpandedLyricsContainer(
                            track = track,
                            positionMs = positionMs,
                            isPlaying = isPlaying,
                            playbackSpeed = playbackSpeed,
                            replaceWithTranslation = lyricsTranslationReplaceMode,
                            isDark = isDark,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            borderColor = borderColor,
                            onClose = { showInfoSheet = false },
                            onAddLyrics = { showLyricsFilePicker = true },
                            onSeekTo = { AudioPlaybackManager.seekTo(it) },
                            isSearching = isFetchingLyrics,
                            onSearchOnline = { AudioPlaybackManager.searchLyricsOnline(context) },
                            lyricsModel = displayedLyricsModel,
                            activeProvider = activeLyricsProvider,
                            sourceType = lyricsSourceType,
                            onPickProvider = { showLyricsProviderPicker = true },
                            onTranslate = { showLyricsLanguagePicker = true },
                            isTranslating = isTranslatingLyrics,
                            isTranslated = showTranslatedLyrics,
                            immersive = lyricsImmersive,
                            shiftMs = lyricsShiftMs,
                            onShiftChange = { updateLyricsShift(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else null
            )
        }
    }
}
if (showInfoDownloadSheet && track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)) {
    val watchUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
    com.example.ui.components.DownloadOptionsSheet(
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        url = watchUrl,
        initialTitle = track.title,
        initialAuthor = track.artist,
        initialThumbnail = track.thumbnailUrl,
        startWithAudio = true,
        audioOnly = true,
        sourceType = com.example.util.DownloadSourceType.ONLINE_AUDIO,
        onDismiss = { showInfoDownloadSheet = false }
    )
}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioPlayerScreenState.AudioPlayerLyricsModalSheets() {
if (showLyricsSheet) {
    ModalBottomSheet(
        onDismissRequest = { showLyricsSheet = false },
        containerColor = floatingSheetBg,
        scrimColor = Color.Black.copy(alpha = 0.35f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) }
    ) {
com.example.ui.components.EdgeToEdgeSheetWindowEffect()
        // Liquid Glass: blurred app behind the sheet (no-op when the style is OFF)
        LiquidDialogBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
                .liquidGlassEdge(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), isDark)
                .viauraSheetSpringBounce()
                .fillMaxHeight(0.7f)
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Lyrics",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
                            .clickable { showLyricsProviderPicker = true }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = activeLyricsProvider?.label ?: "Auto",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentSkyBlue
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AccentSkyBlue.copy(alpha = 0.16f))
                        .clickable {
                            showLyricsSheet = false
                            showLyricsSyncEditorSheet = true
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Edit / Sync",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentSkyBlue
                    )
                }

            }
            Spacer(modifier = Modifier.height(16.dp))

            if (lyricsModel?.isValid() == true || (track.hasLyrics && track.lyricsText.isNotBlank())) {
                AudioLyricsContent(
                    lyrics = displayedLyricsModel,
                    fallbackText = track.lyricsText,
                    positionMs = positionMs,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    compact = false,
                    onSeekTo = { AudioPlaybackManager.seekTo(it) },
                    durationMs = durationMs,
                    isPlaying = isPlaying,
                    playbackSpeed = playbackSpeed,
                    replaceWithTranslation = lyricsTranslationReplaceMode,
                    timeOffsetMs = lyricsShiftMs,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        StyledIcon(
                            drawableRes = R.drawable.viaura_lyrice,
                            contentDescription = "No Lyrics",
                            tint = secondaryText,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isFetchingLyrics) "Searching lyrics online…" else "No lyrics found for this track",
                            fontSize = 14.sp,
                            color = secondaryText,
                        )
                        if (isFetchingLyrics) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LyricsPlaceholderLines(compact = false, modifier = Modifier.fillMaxWidth())
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        if (!isFetchingLyrics) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AccentSkyBlue)
                                    .clickable { AudioPlaybackManager.searchLyricsOnline(context) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Text("Search online", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
                                .clickable {
                                    showLyricsSheet = false
                                    showLyricsFilePicker = true
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text("Import Lyrics (.lrc, .txt)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

LyricsProviderPickerDialog(
    visible = showLyricsProviderPicker,
    isDark = isDark,
    activeProvider = activeLyricsProvider,
    sourceType = lyricsSourceType,
    hasLocalLyrics = currentTrack?.let { it.hasLyrics && it.lyricsText.isNotBlank() } == true,
    providers = AudioPlaybackManager.lyricsProviders(),
    onDismiss = { showLyricsProviderPicker = false },
    onChooseLocal = {
        AudioPlaybackManager.selectLyricsSource(LyricsSourceType.LOCAL)
        showLyricsProviderPicker = false
    },
    onChooseProvider = { provider ->
        AudioPlaybackManager.searchLyricsWithProvider(context, provider)
        showLyricsProviderPicker = false
    },
)

// 4b. LYRICS FILE EXPLORER PICKER
if (showLyricsFilePicker) {
    SubtitleFileTreeDialog(
        initialVideoPath = track.path,
        isLandscape = false,
        glassBlurTransparency = glassBlurTransparency,
        appPanelGlass = true,
        onSubtitleSelected = { selectedFile ->
            showLyricsFilePicker = false
            scope.launch(Dispatchers.IO) {
                try {
                    val text = selectedFile.readText(Charsets.UTF_8)
                    if (text.isNotBlank()) {
                        withContext(Dispatchers.Main) {
                            AudioPlaybackManager.setLyricsForCurrentTrack(text)
                            statusToastMessage = "Lyrics imported from ${selectedFile.name}"
                        }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        statusToastMessage = "Error reading lyrics: ${e.message}"
                    }
                }
            }
        },
        onOpenSystemPicker = {
            showLyricsFilePicker = false
            try {
                lyricsDocLauncher.launch(arrayOf("*/*", "text/*", "application/octet-stream"))
            } catch (_: Exception) {}
        },
        onDismiss = { showLyricsFilePicker = false }
    )
}
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    primaryText: Color,
    secondaryText: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Text(
            text = label.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = secondaryText,
            letterSpacing = 0.5.sp
        )
        Text(
            text = value.ifBlank { "Unknown" },
            fontSize = 14.sp,
            color = primaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
