package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.AiFeaturesSettings
import com.example.ai.AiProvider
import com.example.ai.MangaPageTranslator
import com.example.ai.TranslateLanguages
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.LocalAppFontFamily
import com.example.ui.theme.Neutral

/**
 * Settings > Advanced > AI Features > AI Manga Translate section.
 * Reuses `R.drawable.viaura_aitranslate`, target language picker presets, custom prompt rules, and disk cache reset.
 * Feature: Manga translation. Entry point: AiFeaturesSettingsTab.kt.
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun AiMangaTranslateSettingsSection(
    settings: AiFeaturesSettings,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    update: ((AiFeaturesSettings) -> AiFeaturesSettings) -> Unit
) {
    val context = LocalContext.current
    var isLanguageSearchOpen by remember { mutableStateOf(false) }
    var languageSearchQuery by remember { mutableStateOf("") }
    var customPromptText by remember(settings.mangaCustomPrompt) { mutableStateOf(settings.mangaCustomPrompt) }
    var showPromptFilePicker by remember { mutableStateOf(false) }
    var cacheRevision by remember { mutableIntStateOf(0) }
    val (cachedPages, cachedBytes) = remember(cacheRevision) { MangaPageTranslator.cacheStats(context) }

    ToggleRow(
        drawableRes = R.drawable.viaura_aitranslate,
        title = "AI Manga Translate",
        subtitle = if (settings.hasUsableModel) "Auto-detect manga language and translate speech bubbles"
        else if (settings.provider == AiProvider.ANTIGRAVITY) "Install and sign in to Antigravity first"
        else "Select and verify a provider model first",
        checked = settings.mangaTranslateEnabled,
        enabled = settings.hasUsableModel,
        isDark = isDark,
        primaryText = primaryText,
        secondaryText = secondaryText,
        onCheckedChange = { checked -> update { it.copy(mangaTranslateEnabled = checked) } }
    )

    AnimatedVisibility(
        visible = settings.mangaTranslateEnabled && settings.hasUsableModel,
        enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
            expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
            shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Source language is detected automatically",
                fontSize = 11.5.sp,
                color = secondaryText
            )
            Spacer(Modifier.height(10.dp))

            // Target Language Picker Card (same visual style as AI Subtitle Translate)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color(0x14FFFFFF) else Color(0x08000000))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(expressiveIconShape(CircleShape))
                                    .background(AccentSkyBlue.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_aitranslate,
                                    contentDescription = null,
                                    tint = AccentSkyBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Manga Target Language",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText
                                )
                                Spacer(Modifier.height(2.dp))
                                val selectedLang = TranslateLanguages.ALL.firstOrNull { it.code == settings.mangaTargetLanguageCode }
                                Text(
                                    text = selectedLang?.label ?: "English",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AccentSkyBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Surface(
                            shape = CircleShape,
                            color = if (isLanguageSearchOpen) AccentSkyBlue.copy(alpha = 0.22f)
                            else if (isDark) Color.White.copy(alpha = 0.08f)
                            else Color.Black.copy(alpha = 0.06f),
                            border = BorderStroke(
                                1.dp,
                                if (isLanguageSearchOpen) AccentSkyBlue else borderColor.copy(alpha = 0.6f)
                            ),
                            onClick = {
                                isLanguageSearchOpen = !isLanguageSearchOpen
                                if (!isLanguageSearchOpen) languageSearchQuery = ""
                            }
                        ) {
                            Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                                StyledIcon(
                                    imageVector = if (isLanguageSearchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                                    contentDescription = if (isLanguageSearchOpen) "Close search" else "Search languages",
                                    tint = if (isLanguageSearchOpen) AccentSkyBlue else secondaryText,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = isLanguageSearchOpen,
                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(180)) + shrinkVertically(tween(200))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.40f) else Neutral.F1F5F9.copy(alpha = 0.70f))
                                .border(1.dp, AccentSkyBlue.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(Icons.Outlined.Search, null, tint = AccentSkyBlue, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                FollowCursorTextField(
                                    value = languageSearchQuery,
                                    onValueChange = { languageSearchQuery = it },
                                    minHeight = 40.dp,
                                    placeholder = "Search all world languages...",
                                    placeholderColor = secondaryText.copy(alpha = 0.6f),
                                    textStyle = TextStyle(
                                        fontFamily = LocalAppFontFamily.current,
                                        color = primaryText,
                                        fontSize = 13.sp
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                if (languageSearchQuery.isNotEmpty()) {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Clear",
                                        tint = secondaryText,
                                        modifier = Modifier.size(16.dp).clickable { languageSearchQuery = "" }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    val presetCodes = listOf(
                        "hi", "en", "es", "fr", "de", "ja", "ko", "zh", "ru", "ar",
                        "pt", "it", "bn", "ur", "mr", "te", "ta", "gu", "pa", "tr", "id", "vi", "th"
                    )
                    val query = languageSearchQuery.trim()
                    val languagesToShow = remember(query, settings.mangaTargetLanguageCode) {
                        if (query.isNotBlank()) {
                            TranslateLanguages.ALL.filter {
                                it.label.contains(query, ignoreCase = true) || it.code.contains(query, ignoreCase = true)
                            }
                        } else {
                            val selected = TranslateLanguages.ALL.firstOrNull { it.code == settings.mangaTargetLanguageCode }
                            val presets = presetCodes.mapNotNull { code -> TranslateLanguages.ALL.firstOrNull { it.code == code } }
                            when {
                                selected == null -> presets
                                selected in presets -> listOf(selected) + (presets - selected)
                                else -> listOf(selected) + presets
                            }
                        }
                    }

                    Text(
                        text = if (query.isNotBlank()) "${languagesToShow.size} matching languages:" else "Quick Presets:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryText
                    )
                    Spacer(Modifier.height(6.dp))

                    if (languagesToShow.isEmpty()) {
                        Text(
                            text = "No languages match \"$query\"",
                            fontSize = 12.sp,
                            color = secondaryText,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            languagesToShow.forEach { item ->
                                val isSelected = item.code == settings.mangaTargetLanguageCode
                                val chipBg = if (isSelected) {
                                    if (isDark) AccentSkyBlueStrong.copy(alpha = 0.40f) else AccentContainerLight
                                } else {
                                    if (isDark) Color(0x1AFFFFFF) else Neutral.F1F5F9
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(chipBg)
                                        .border(1.dp, if (isSelected) AccentSkyBlue else borderColor, RoundedCornerShape(12.dp))
                                        .clickable { update { it.copy(mangaTargetLanguageCode = item.code) } }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isSelected) {
                                            StyledIcon(Icons.Outlined.Check, null, tint = AccentSkyBlue, modifier = Modifier.size(13.dp))
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = item.label,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) AccentSkyBlue else primaryText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            AiMangaLetteringCard(settings, isDark, primaryText, secondaryText, borderColor, update)

            Spacer(Modifier.height(12.dp))
            Text("Manga Custom Prompt & Rules", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
            Text("Guide tone, honorifics, character names, or dialogue style", fontSize = 11.5.sp, color = secondaryText)
            Spacer(Modifier.height(8.dp))

            ViauraOutlinedTextField(
                value = customPromptText,
                onValueChange = { customPromptText = it },
                label = "Manga Prompt Rules (Optional)",
                isDark = isDark,
                singleLine = false,
                minLines = 3,
                maxLines = 5,
                cornerRadius = 22.dp,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedActionButton(
                    label = "Upload .txt / .md",
                    icon = Icons.Outlined.UploadFile,
                    isDark = isDark,
                    borderColor = borderColor,
                    primaryText = primaryText,
                    modifier = Modifier.weight(1f),
                    onClick = { showPromptFilePicker = true }
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AccentSkyBlue)
                        .clickable {
                            update { it.copy(mangaCustomPrompt = customPromptText) }
                            Toast.makeText(context, "Manga prompt saved", Toast.LENGTH_SHORT).show()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StyledIcon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Prompt", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            val cacheMb = cachedBytes / (1024f * 1024f)
            Text(
                "Translated manga pages are cached on disk ($cachedPages pages, ${"%.1f".format(cacheMb)} MB) to save internet & AI quota",
                fontSize = 11.5.sp,
                color = secondaryText
            )
            Text(
                "Clear saved manga translations",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = AccentSkyBlue,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        MangaPageTranslator.clearCache(context)
                        cacheRevision++
                        Toast.makeText(context, "Saved manga translations cleared", Toast.LENGTH_SHORT).show()
                    }
                    .padding(vertical = 6.dp)
            )
        }
    }

    if (showPromptFilePicker) {
        FloatingDirectoryPickerSheet(
            action = DirectoryPickerAction.IMPORT_SETTINGS,
            itemCount = 1,
            itemDescription = "Prompt text / Markdown file",
            isDark = isDark,
            customTitle = "Select Prompt .txt / .md File",
            customActionLabel = "Select",
            allowedFileExtensions = setOf("txt", "md", "markdown"),
            onFileSelected = { file ->
                showPromptFilePicker = false
                try {
                    require(file.length() <= 64 * 1024) { "Prompt file must be under 64 KB" }
                    customPromptText = file.readText().removePrefix("\uFEFF")
                    update { it.copy(mangaCustomPrompt = customPromptText) }
                    Toast.makeText(context, "Prompt loaded from ${file.name}", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Could not read file: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { showPromptFilePicker = false }
        )
    }
}
