package com.example.ui.components

import com.example.ui.theme.*
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.SubtitleFontManager
import com.example.ui.state.AppLanguage
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.PlayerSettings
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.state.AppStrings

/**
 * Category page content dispatcher, Player tab container, Subtitles font wrapper, and Audio Player Engine sub-tab controls.
 * Feature: Settings Dashboard. Entry point: SettingsSheet (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun ColumnScope.SettingsPlayerTabSection(host: SettingsSheetHostState) {
                        SettingsChunk {

                        Spacer(modifier = Modifier.height(16.dp))

                        // TITLE NAME PLAYER — extended native player settings.
                        PlayerSettingsPanel(
                            settings = host.uiState.playerSettings,
                            onSettingsChange = host.onPlayerSettingsChange,
                            isDark = host.isDark,
                            cardBg = host.cardBg,
                            borderColor = host.borderColor,
                            alphaFactor = host.alphaFactor
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        GroupedGlassColumn(title = AppStrings.getSectionPlayback(host.lang), isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = AppStrings.getCopyTimestamp(host.lang),
                                        description = AppStrings.getCopyTimestampDesc(host.lang),
                                        checked = host.uiState.copyTimestampOnDoubleTap,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onCopyTimestampChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = AppStrings.getForceSideBySide(host.lang),
                                        description = AppStrings.getForceSideBySideDesc(host.lang),
                                        checked = host.uiState.forceSideBySide,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onSideBySideChange
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        ExpressiveSectionHeader(title = AppStrings.getSectionFastSeek(host.lang), isDark = host.isDark)

                        ExpressiveConnectedTabBar(
                            items = listOf(1, 5, 10, 15),
                            selectedItem = host.uiState.frameStepAmount,
                            label = { "${it}s" },
                            isDark = host.isDark,
                            borderColor = host.borderColor,
                            idleBg = host.segmentedBg,
                            onSelect = host.onFrameStepChange
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        GroupedGlassColumn(title = AppStrings.getSectionGestureSensitivity(host.lang), isDark = host.isDark, unifiedInOriginal = false) {
                            GestureSensitivityMode.entries.forEach { mode ->
                                val isSelected = host.uiState.gestureSensitivityMode == mode
                                val icon = when (mode) {
                                    GestureSensitivityMode.EXPONENTIAL -> Icons.Outlined.Speed
                                    GestureSensitivityMode.LINEAR -> Icons.Outlined.Tune
                                }
                                segment { pos ->
                                    GlassSegment(
                                        position = pos,
                                        isDark = host.isDark,
                                        isSelected = isSelected,
                                        selectedFill = if (host.isDark) AccentContainerDark.copy(alpha = 0.50f) else AccentContainerLight,
                                        selectedBorderColor = AccentSkyBlue,
                                        offFill = host.cardBg,
                                        offBorderColor = host.borderColor,
                                        onClick = { host.onGestureSensitivityModeChange(mode) }
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            ExpressiveIconBadge(
                                                icon = icon,
                                                isDark = host.isDark,
                                                selected = isSelected,
                                                size = 40.dp,
                                                iconSize = 21.dp
                                            )

                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = mode.getDisplayName(host.lang),
                                                        fontSize = 14.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = host.primaryText
                                                    )
                                                    if (mode == GestureSensitivityMode.EXPONENTIAL) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = AccentSkyBlue.copy(alpha = 0.15f)
                                                        ) {
                                                            Text(
                                                                text = AppStrings.getRecommended(host.lang),
                                                                fontSize = 9.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                color = AccentSkyBlue,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = mode.getDescription(host.lang),
                                                    fontSize = 12.sp,
                                                    color = host.secondaryText,
                                                    lineHeight = 16.sp
                                                )
                                            }

                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { host.onGestureSensitivityModeChange(mode) },
                                                colors = RadioButtonDefaults.colors(
                                                    selectedColor = AccentSkyBlue,
                                                    unselectedColor = host.secondaryText.copy(alpha = 0.6f)
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION: PLAYER NOTIFICATIONS
                        GroupedGlassColumn(title = AppStrings.getSectionPlayerNotification(host.lang), isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = AppStrings.getPlayerNotificationTitle(host.lang),
                                        description = AppStrings.getPlayerNotificationDesc(host.lang),
                                        checked = host.uiState.showPlayerNotifications,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowPlayerNotificationsChange
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                        } // end SettingsChunk
}

@Composable
internal fun ColumnScope.SettingsSubtitlesCallerTabSection(
    host: SettingsSheetHostState,
    fontListVersion: Int,
    onBumpFontListVersion: () -> Unit,
    onChooseFontDirectory: () -> Unit,
    onPickFontFiles: () -> Unit,
    onOpenSubtitleFolderSelector: () -> Unit
) {
                        SubtitlesTab(
                            settings = host.uiState.playerSettings,
                            isDark = host.isDark,
                            context = host.context,
                            fontListVersion = fontListVersion,
                            cardBg = host.cardBg,
                            borderColor = host.borderColor,
                            alphaFactor = host.alphaFactor,
                            onSettingsChange = host.onPlayerSettingsChange,
                            onChooseFontDirectory = { onChooseFontDirectory() },
                            onPickFontFiles = {
                                onPickFontFiles()
                            },
                            onReloadFonts = {
                                val uriString = host.uiState.playerSettings.subtitleFontDirectoryUri
                                if (uriString.isNotBlank()) {
                                    try {
                                        val count = SubtitleFontManager.importFontsFromTree(host.context, Uri.parse(uriString))
                                        onBumpFontListVersion()
                                        host.onPlayerSettingsChange(host.uiState.playerSettings.copy(subtitleFontsReloadNonce = System.currentTimeMillis()))
                                        Toast.makeText(host.context, "Reloaded $count subtitle font(s)", Toast.LENGTH_SHORT).show()
                                    } catch (_: Throwable) {
                                        Toast.makeText(host.context, "Unable to reload fonts", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    onBumpFontListVersion()
                                    SubtitleFontManager.syncFonts(host.context)
                                    host.onPlayerSettingsChange(host.uiState.playerSettings.copy(subtitleFontsReloadNonce = System.currentTimeMillis()))
                                    Toast.makeText(host.context, "Fonts refreshed", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onDeleteFont = { fontName ->
                                val deleted = SubtitleFontManager.deleteCustomFont(host.context, fontName)
                                if (deleted) {
                                    onBumpFontListVersion()
                                    val newSelected = if (host.uiState.playerSettings.selectedSubtitleFont.equals(fontName, ignoreCase = true) ||
                                        host.uiState.playerSettings.selectedSubtitleFont.equals(fontName.substringBeforeLast('.'), ignoreCase = true)) {
                                        ""
                                    } else host.uiState.playerSettings.selectedSubtitleFont
                                    host.onPlayerSettingsChange(
                                        host.uiState.playerSettings.copy(
                                            selectedSubtitleFont = newSelected,
                                            subtitleFontsReloadNonce = System.currentTimeMillis()
                                        )
                                    )
                                    Toast.makeText(host.context, "Removed font: $fontName", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onDeleteAllFonts = {
                                val count = SubtitleFontManager.deleteAllCustomFonts(host.context)
                                onBumpFontListVersion()
                                host.onPlayerSettingsChange(
                                    host.uiState.playerSettings.copy(
                                        selectedSubtitleFont = "",
                                        subtitleFontsReloadNonce = System.currentTimeMillis()
                                    )
                                )
                                Toast.makeText(host.context, "Removed all $count custom font(s)", Toast.LENGTH_SHORT).show()
                            },
                            lang = host.lang,
                            onOpenFolderVideoSelector = { onOpenSubtitleFolderSelector() }
                        )

                        Spacer(modifier = Modifier.height(24.dp))
}

@Composable
internal fun ColumnScope.AudioPlayerSettingsTabContent(
    settings: PlayerSettings,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    alphaFactor: Float,
    lang: AppLanguage,
    onSettingsChange: (PlayerSettings) -> Unit
) {
    Spacer(modifier = Modifier.height(16.dp))

    GroupedGlassColumn(
        title = if (lang == AppLanguage.HINDI) "कंट्रोल और शॉर्टकट" else "CONTROLS & SHORTCUTS",
        isDark = isDark
    ) {
        segment { pos ->
            GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                PlayerSwitchRow(
                    title = if (lang == AppLanguage.HINDI) "10s स्किप शॉर्टकट (-10s / +10s)" else "10s Skip Shortcuts (-10s / +10s)",
                    description = if (lang == AppLanguage.HINDI) "ऑडियो प्लेयर में प्ले/पॉज़ के पास आगे-पीछे स्किप करने के बटन दिखाएं या छुपाएं" else "Show rewind and forward skip buttons next to Play/Pause in the full-screen audio player",
                    checked = settings.audioPlayerShowSkipButtons,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onChange = { onSettingsChange(settings.copy(audioPlayerShowSkipButtons = it)) }
                )
            }
        }
        if (settings.audioPlayerShowSkipButtons) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = if (lang == AppLanguage.HINDI) "स्किप शॉर्टकट समय" else "Skip Shortcut Duration",
                        description = if (lang == AppLanguage.HINDI) "स्किप बटन दबाने पर ट्रैक कितने सेकंड आगे या पीछे जाए" else "Seconds to jump backward or forward when tapping the skip buttons",
                        value = settings.audioPlayerSkipSeconds.toString(),
                        options = listOf(
                            "5" to "5 sec",
                            "10" to "10 sec",
                            "15" to "15 sec",
                            "30" to "30 sec"
                        ),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) { v ->
                        val sec = v.toIntOrNull()?.coerceIn(5, 60) ?: 10
                        onSettingsChange(settings.copy(audioPlayerSkipSeconds = sec))
                    }
                }
            }
        }
        segment { pos ->
            GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                PlayerSwitchRow(
                    title = if (lang == AppLanguage.HINDI) "तुरंत पिछला ट्रैक (Instant Previous)" else "Instant Previous Track",
                    description = if (lang == AppLanguage.HINDI) "बंद होने पर 3 सेकंड बाद पिछला बटन गाना शुरू से चलाता है; चालू होने पर हमेशा पिछले गाने पर जाए" else "Always jump straight to the previous song instead of restarting the current track after 3 seconds",
                    checked = settings.audioPlayerInstantPreviousTrack,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onChange = { onSettingsChange(settings.copy(audioPlayerInstantPreviousTrack = it)) }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(20.dp))

    GroupedGlassColumn(
        title = if (lang == AppLanguage.HINDI) "थंबनेल जेस्चर" else "ARTWORK GESTURES",
        isDark = isDark
    ) {
        segment { pos ->
            GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                PlayerSwitchRow(
                    title = if (lang == AppLanguage.HINDI) "थंबनेल स्वाइप से ट्रैक बदलें" else "Swipe Artwork to Switch Track",
                    description = if (lang == AppLanguage.HINDI) "एल्बम थंबनेल को बाएँ या दाएँ स्लाइड करके अगला या पिछला गाना चलाएं" else "Slide left or right on the album thumbnail to play the next or previous track",
                    checked = settings.audioPlayerSwipeArtworkToSkip,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onChange = { onSettingsChange(settings.copy(audioPlayerSwipeArtworkToSkip = it)) }
                )
            }
        }
        segment { pos ->
            GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                PlayerSwitchRow(
                    title = if (lang == AppLanguage.HINDI) "थंबनेल डबल-टैप प्ले/पॉज़" else "Double-Tap Artwork to Play / Pause",
                    description = if (lang == AppLanguage.HINDI) "थंबनेल पर दो बार टैप करके तुरंत प्ले या पॉज़ करें" else "Double tap the album artwork to quickly toggle playback",
                    checked = settings.audioPlayerDoubleTapArtworkPlayPause,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onChange = { onSettingsChange(settings.copy(audioPlayerDoubleTapArtworkPlayPause = it)) }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(20.dp))

    GroupedGlassColumn(
        title = if (lang == AppLanguage.HINDI) "विज़ुअल और लिरिक्स" else "VISUALS & LYRICS",
        isDark = isDark
    ) {
        segment { pos ->
            GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                PlayerSwitchRow(
                    title = if (lang == AppLanguage.HINDI) "प्लेइंग आर्टवर्क ग्लो और ज़ूम" else "Artwork Playing Pulse & Glow",
                    description = if (lang == AppLanguage.HINDI) "गाना चलते समय थंबनेल में हल्का स्केल और कलर-मैच्ड ग्लो दिखाएं" else "Subtly animate artwork scale and color-matched glow while music is playing",
                    checked = settings.audioPlayerArtworkPulseGlow,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onChange = { onSettingsChange(settings.copy(audioPlayerArtworkPulseGlow = it)) }
                )
            }
        }
        segment { pos ->
            GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                PlayerSwitchRow(
                    title = if (lang == AppLanguage.HINDI) "लिरिक्स स्वाइप-अप पिल दिखाएं" else "Show Lyrics Swipe-Up Pill",
                    description = if (lang == AppLanguage.HINDI) "थंबनेल के ऊपर 'Lyrics • Swipe Up' बैज दिखाएं" else "Display the 'Lyrics • Swipe Up' shortcut pill at the top of the album artwork",
                    checked = settings.audioPlayerShowLyricsHint,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onChange = { onSettingsChange(settings.copy(audioPlayerShowLyricsHint = it)) }
                )
            }
        }
        segment { pos ->
            GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                PlayerSwitchRow(
                    title = if (lang == AppLanguage.HINDI) "प्ले करते ही लिरिक्स खोलें" else "Auto-Open Lyrics on Play",
                    description = if (lang == AppLanguage.HINDI) "जिस गाने में लिरिक्स उपलब्ध हों उसमें अपने आप लिरिक्स व्यू खोलें" else "Automatically expand the lyrics view when playing a track with available lyrics",
                    checked = settings.audioPlayerAutoOpenLyrics,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onChange = { onSettingsChange(settings.copy(audioPlayerAutoOpenLyrics = it)) }
                )
            }
        }
        segment { pos ->
            GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                PlayerSwitchRow(
                    title = if (lang == AppLanguage.HINDI) "ऑडियो प्लेयर में स्क्रीन ऑन रखें" else "Keep Screen On (Audio Player)",
                    description = if (lang == AppLanguage.HINDI) "फुल-स्क्रीन ऑडियो प्लेयर खुला रहने पर स्क्रीन को बंद न होने दें" else "Prevent display from sleeping while the full-screen audio player is open",
                    checked = settings.audioPlayerKeepScreenOn,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onChange = { onSettingsChange(settings.copy(audioPlayerKeepScreenOn = it)) }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(24.dp))
}


@Composable
internal fun ColumnScope.SettingsCategoryPageBody(
    host: SettingsSheetHostState,
    currentCategory: SettingsCategoryTab,
    appearanceSub: Int,
    onAppearanceSubChange: (Int) -> Unit,
    audioSub: Int,
    onAudioSubChange: (Int) -> Unit,
    isPreferredLanguagesExpanded: Boolean,
    onTogglePreferredLanguages: () -> Unit,
    fontListVersion: Int,
    onBumpFontListVersion: () -> Unit,
    onChooseFontDirectory: () -> Unit,
    onPickFontFiles: () -> Unit,
    onOpenAudioFolderSelector: () -> Unit,
    onOpenSubtitleFolderSelector: () -> Unit,
    pageScrollState: androidx.compose.foundation.ScrollState,
    pageViewportHeight: Float
) {
                    Spacer(modifier = Modifier.height(14.dp))
                    SettingsPageTitlePanel(tab = currentCategory, lang = host.lang, isDark = host.isDark)
                    if (currentCategory == SettingsCategoryTab.APPEARANCE) {
                        LaunchedEffect(appearanceSub) { pageScrollState.scrollTo(0) }
                        PlaylistFilterTabs(
                            tabs = listOf(
                                SettingsCategoryTab.APPEARANCE.getTitle(host.lang),
                                SettingsCategoryTab.LIQUID_GLASS.getTitle(host.lang),
                                "Background"
                            ),
                            selectedIndex = appearanceSub,
                            isDark = host.isDark,
                            onSelect = onAppearanceSubChange,
                            animationScale = 0.5f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .padding(top = 12.dp, bottom = 4.dp)
                        )
                    }
                    if (currentCategory == SettingsCategoryTab.AUDIO) {
                        LaunchedEffect(audioSub) { pageScrollState.scrollTo(0) }
                        PlaylistFilterTabs(
                            tabs = listOf(
                                if (host.lang == AppLanguage.HINDI) "वीडियो प्लेयर" else "Video Player",
                                if (host.lang == AppLanguage.HINDI) "ऑडियो प्लेयर" else "Audio Player"
                            ),
                            selectedIndex = audioSub,
                            isDark = host.isDark,
                            onSelect = onAudioSubChange,
                            animationScale = 0.5f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .padding(top = 12.dp, bottom = 4.dp)
                        )
                    }
                    if (currentCategory == SettingsCategoryTab.APPEARANCE && appearanceSub >= 2) {
                        // Appearance section 3: Background animation
                        SettingsChunk {
                            BackgroundAnimationSettingsSection(host.isDark, host.cardBg, host.borderColor, host.primaryText, host.secondaryText)
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    } else
                    when (if (currentCategory == SettingsCategoryTab.APPEARANCE && appearanceSub == 1) SettingsCategoryTab.LIQUID_GLASS else currentCategory) {
                    SettingsCategoryTab.APPEARANCE -> {
                        SettingsAppearanceThemeSection(host)
                        SettingsAppearanceEffectsSection(host)
                    }

                    SettingsCategoryTab.LIQUID_GLASS -> {
                        SettingsLiquidGlassTabSection(host, pageViewportHeight)
                    }

                    SettingsCategoryTab.FOLDERS -> {

                        Spacer(modifier = Modifier.height(16.dp))

                        FoldersSettingsTabContent(
                            isDark = host.isDark,
                            cardBg = host.cardBg,
                            borderColor = host.borderColor,
                            primaryText = host.primaryText,
                            secondaryText = host.secondaryText,
                            glassBlurTransparency = host.uiState.glassBlurTransparency
                        )
                    }

                    SettingsCategoryTab.PLAYER -> {
                        SettingsPlayerTabSection(host)
                    }

                    SettingsCategoryTab.AUDIO -> {
                        SettingsAudioTabSection(
                            host = host,
                            audioSub = audioSub,
                            isPreferredLanguagesExpanded = isPreferredLanguagesExpanded,
                            onTogglePreferredLanguages = onTogglePreferredLanguages,
                            onOpenAudioFolderSelector = { onOpenAudioFolderSelector() }
                        )
                    }

                    SettingsCategoryTab.SUBTITLES -> {
                        SettingsSubtitlesCallerTabSection(
                            host = host,
                            fontListVersion = fontListVersion,
                            onBumpFontListVersion = { onBumpFontListVersion() },
                            onChooseFontDirectory = { onChooseFontDirectory() },
                            onPickFontFiles = {
                                onPickFontFiles()
                            },
                            onOpenSubtitleFolderSelector = { onOpenSubtitleFolderSelector() }
                        )
                    }

                    SettingsCategoryTab.DECODER -> {
                        SettingsDecoderTabSection(host)
                    }

                    SettingsCategoryTab.GESTURES -> {

                        Spacer(modifier = Modifier.height(16.dp))

                        GestureSettingsPanel(
                            settings = host.uiState.playerSettings,
                            isDark = host.isDark,
                            cardBg = host.cardBg,
                            borderColor = host.borderColor,
                            alphaFactor = host.alphaFactor,
                            onSettingsChange = host.onPlayerSettingsChange
                        )

                        Spacer(modifier = Modifier.height(24.dp))
                    }

                    SettingsCategoryTab.PLAYER_LAYOUT -> {
                        SettingsPlayerLayoutTabSection(host)
                    }

                    SettingsCategoryTab.NETWORK -> {

                        Spacer(modifier = Modifier.height(16.dp))

                        NetworkSettingsPanel(
                            isDark = host.isDark,
                            cardBg = host.cardBg,
                            borderColor = host.borderColor,
                            primaryText = host.primaryText,
                            secondaryText = host.secondaryText,
                            alphaFactor = host.alphaFactor
                        )

                        Spacer(modifier = Modifier.height(24.dp))
                    }

                    SettingsCategoryTab.ADVANCED -> {

                        Spacer(modifier = Modifier.height(16.dp))

                        AdvancedSettingsPanel(
                            uiState = host.uiState,
                            viewModel = host.viewModel,
                            isDark = host.isDark,
                            cardBg = host.cardBg,
                            borderColor = host.borderColor,
                            alphaFactor = host.alphaFactor,
                            lang = host.lang
                        )

                        Spacer(modifier = Modifier.height(24.dp))
                    }

                    SettingsCategoryTab.ABOUT -> {

                        Spacer(modifier = Modifier.height(16.dp))

                        AboutSettingsPanel(
                            uiState = host.uiState,
                            isDark = host.isDark,
                            cardBg = host.cardBg,
                            borderColor = host.borderColor,
                            alphaFactor = host.alphaFactor,
                            lang = host.lang
                        )

                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }

}
