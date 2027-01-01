package com.example.ui.components

import com.example.R
import com.example.ui.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.player.SubtitleFontManager
import com.example.ui.state.AppLanguage
import com.example.ui.state.PlayerSettings
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.GlassSegment
import com.example.ui.components.GroupedGlassColumn

/**
 * Subtitles & Custom Fonts settings tab orchestrating preferred languages, detection, font directory pickers, and loaded fonts.
 * Feature: Settings. Entry point: SubtitlesTab.
 * Documented in: brain/categories/settings.md.
 */

@Composable
fun SubtitlesTab(
    settings: PlayerSettings,
    isDark: Boolean,
    context: android.content.Context,
    fontListVersion: Int,
    cardBg: Color,
    borderColor: Color,
    alphaFactor: Float = 1.0f,
    lang: AppLanguage = AppLanguage.ENGLISH,
    onSettingsChange: (PlayerSettings) -> Unit,
    onChooseFontDirectory: () -> Unit,
    onPickFontFiles: () -> Unit,
    onReloadFonts: () -> Unit,
    onDeleteFont: (String) -> Unit,
    onDeleteAllFonts: () -> Unit,
    onOpenFolderVideoSelector: () -> Unit = {}
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val installedFonts = remember(fontListVersion, settings.subtitleFontsReloadNonce, settings.showVideoEmbeddedSubtitleFonts) {
        SubtitleFontManager.getInstalledFonts(context, includeVideoExtracted = settings.showVideoEmbeddedSubtitleFonts)
    }
    var isSubtitlesExpanded by remember { mutableStateOf(false) }
    var isFontsExpanded by remember { mutableStateOf(false) }
    // font deletion is confirmed in a bottom sheet first ("\u0000ALL" = every custom font)
    var pendingDeleteFont by remember { mutableStateOf<String?>(null) }
    pendingDeleteFont?.let { target ->
        val all = target == "\u0000ALL"
        DeleteConfirmSheet(
            title = if (all) "Delete all custom fonts?" else "Delete 1 font?",
            message = "This action cannot be undone. The selected ${if (all) "fonts" else "item"} will be permanently deleted.",
            itemNames = if (all) installedFonts.filter { SubtitleFontManager.isUserUploadedFont(context, it) }.map { it.name } else listOf(target),
            isDark = isDark,
            onDismiss = { pendingDeleteFont = null },
            onConfirm = {
                pendingDeleteFont = null
                if (all) onDeleteAllFonts() else onDeleteFont(target)
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        // 1. Header: "Subtitles & Custom Fonts"

        Spacer(modifier = Modifier.height(16.dp))

        val expressive = LocalMaterial3Expressive.current
        SubtitlePreferredLanguageSection(
            settings = settings,
            isDark = isDark,
            primaryText = primaryText,
            secondaryText = secondaryText,
            cardBg = cardBg,
            borderColor = borderColor,
            alphaFactor = alphaFactor,
            isSubtitlesExpanded = isSubtitlesExpanded,
            onToggleExpanded = { isSubtitlesExpanded = !isSubtitlesExpanded },
            onSettingsChange = onSettingsChange,
            onOpenFolderVideoSelector = onOpenFolderVideoSelector
        )

        Spacer(modifier = Modifier.height(20.dp))

        GroupedGlassColumn(
            title = "SUBTITLE PREFERENCES",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Detect subtitles by filename",
                        description = "Auto-detect external subtitle tracks matching video name",
                        checked = settings.detectSubtitlesByFilename,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onChange = { onSettingsChange(settings.copy(detectSubtitlesByFilename = it)) }
                    )
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Automatically load subtitles",
                        description = "Auto-detect and load external subtitle tracks matching video name",
                        checked = settings.autoLoadExternalSubtitles,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onChange = { onSettingsChange(settings.copy(autoLoadExternalSubtitles = it)) }
                    )
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Override ASS/SSA subtitles",
                        description = "Apply custom font styling and sizing to ASS/SSA subtitles",
                        checked = settings.overrideAssSsaSubtitles,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onChange = { onSettingsChange(settings.copy(overrideAssSsaSubtitles = it)) }
                    )
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Advanced ASS/SSA",
                        description = "Edit each style of the current ASS/SSA subtitle individually (Player → Subtitle Style)",
                        checked = settings.advancedAssEnabled,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onChange = { onSettingsChange(settings.copy(advancedAssEnabled = it)) }
                    )
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Scale by window",
                        description = "Scale subtitle font size proportionally with player window",
                        checked = settings.scaleSubtitlesByWindow,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onChange = { onSettingsChange(settings.copy(scaleSubtitlesByWindow = it)) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        GroupedGlassColumn(
            title = "Fonts",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show video-embedded fonts",
                        description = if (settings.showVideoEmbeddedSubtitleFonts) {
                            "Show fonts extracted from the currently played video in subtitle font pickers"
                        } else {
                            "Hide video-extracted fonts; only manually uploaded fonts remain selectable"
                        },
                        checked = settings.showVideoEmbeddedSubtitleFonts,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onChange = { enabled ->
                            val selectedIsVideoFont = if (!enabled && settings.selectedSubtitleFont.isNotBlank()) {
                                val selected = SubtitleFontManager.getInstalledFonts(context, includeVideoExtracted = true)
                                    .firstOrNull { file ->
                                        file.name.equals(settings.selectedSubtitleFont, ignoreCase = true) ||
                                            file.nameWithoutExtension.equals(settings.selectedSubtitleFont, ignoreCase = true)
                                    }
                                selected?.let { SubtitleFontManager.isVideoExtractedFont(context, it) } == true
                            } else false
                            onSettingsChange(
                                settings.copy(
                                    showVideoEmbeddedSubtitleFonts = enabled,
                                    selectedSubtitleFont = if (selectedIsVideoFont) "" else settings.selectedSubtitleFont
                                )
                            )
                        }
                    )
                }
            }

            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor, onClick = onChooseFontDirectory) {
                    PlayerActionRow(
                        title = "Fonts directory",
                        subtitle = if (settings.subtitleFontDirectoryUri.isBlank()) "Choose folder containing .ttf or .otf subtitle fonts" else "Custom font folder configured",
                        actionLabel = if (settings.subtitleFontDirectoryUri.isBlank()) "Choose" else "Change",
                        icon = R.drawable.viaura_folder_open,
                        enabled = true,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        onClick = onChooseFontDirectory
                    )
                }
            }

            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor, onClick = onPickFontFiles) {
                    PlayerActionRow(
                        title = "Import font files",
                        subtitle = "Select one or more .ttf / .otf files directly",
                        actionLabel = "Import",
                        icon = Icons.Outlined.Add,
                        enabled = true,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        onClick = onPickFontFiles
                    )
                }
            }

            segment { pos ->
                GlassSegment(
                    position = pos,
                    isDark = isDark,
                    offFill = cardBg,
                    offBorderColor = borderColor,
                    onClick = { isFontsExpanded = !isFontsExpanded }
                ) {
                    // Expandable Loaded Fonts Box UI
                    SubtitleLoadedFontsSection(
                        settings = settings,
                        isDark = isDark,
                        context = context,
                        installedFonts = installedFonts,
                        alphaFactor = alphaFactor,
                        borderColor = borderColor,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        isFontsExpanded = isFontsExpanded,
                        onToggleExpanded = { isFontsExpanded = !isFontsExpanded },
                        onSettingsChange = onSettingsChange,
                        onChooseFontDirectory = onChooseFontDirectory,
                        onPickFontFiles = onPickFontFiles,
                        onPendingDeleteFont = { pendingDeleteFont = it }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        GroupedGlassColumn(
            title = "SUBTITLE PREFERENCES",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                val reloadEnabled = settings.subtitleFontDirectoryUri.isNotBlank() || installedFonts.isNotEmpty()
                GlassSegment(
                    position = pos,
                    isDark = isDark,
                    offFill = cardBg,
                    offBorderColor = borderColor,
                    enabled = reloadEnabled,
                    onClick = if (reloadEnabled) onReloadFonts else null
                ) {
                    PlayerActionRow(
                        title = "Reload fonts",
                        subtitle = "Rescan font directory and refresh loaded font list",
                        actionLabel = "Reload",
                        icon = Icons.Outlined.Refresh,
                        enabled = reloadEnabled,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        onClick = onReloadFonts
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        SubtitleGenerateSection(
            isDark = isDark,
            context = context,
            cardBg = cardBg,
            borderColor = borderColor,
            primaryText = primaryText,
            secondaryText = secondaryText
        )
    }
}
