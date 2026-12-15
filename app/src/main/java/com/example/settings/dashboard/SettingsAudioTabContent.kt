package com.example.ui.components

import com.example.ui.theme.Neutral
import com.example.ui.theme.*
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.SurroundSound
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchDefaults
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioChannelMode
import com.example.player.AudioLanguageMatcher
import com.example.ui.components.expressiveIconShape
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentPink
import com.example.ui.state.AppStrings
import java.io.File

/**
 * Audio settings tab (Video Player Audio & Audio Player Engine switcher) including preferred languages, boost cap, normalization, channel mode, and playback prefs.
 * Feature: Settings Dashboard. Entry point: SettingsSheet (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun ColumnScope.SettingsAudioTabSection(
    host: SettingsSheetHostState,
    audioSub: Int,
    isPreferredLanguagesExpanded: Boolean,
    onTogglePreferredLanguages: () -> Unit,
    onOpenAudioFolderSelector: () -> Unit
) {
                        if (audioSub == 1) {
                            AudioPlayerSettingsTabContent(
                                settings = host.uiState.playerSettings,
                                isDark = host.isDark,
                                cardBg = host.cardBg,
                                borderColor = host.borderColor,
                                primaryText = host.primaryText,
                                secondaryText = host.secondaryText,
                                alphaFactor = host.alphaFactor,
                                lang = host.lang,
                                onSettingsChange = host.onPlayerSettingsChange
                            )
                        } else {
                        SettingsChunk {

                        Spacer(modifier = Modifier.height(16.dp))

                        // SECTION 1: PREFERRED AUDIO LANGUAGES
                        ExpressiveSectionHeader(title = AppStrings.getSectionPreferredLanguages(host.lang), isDark = host.isDark)

                        GlassSectionCard(isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor, contentPadding = PaddingValues(0.dp)) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                // Header Row (Always visible, tap to expand/collapse)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onTogglePreferredLanguages() }
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        ExpressiveIconBadge(
                                            icon = Icons.Outlined.Translate,
                                            isDark = host.isDark,
                                            size = 40.dp,
                                            iconSize = 20.dp
                                        )

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = AppStrings.getPreferredLanguagesTitle(host.lang),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = host.primaryText
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            val currentLangs = host.uiState.preferredAudioLanguages.trim()
                                            val summaryText = if (currentLangs.isNotBlank()) {
                                                val targetInfo = if (host.uiState.applyAudioLanguageToSelectedContentOnly) {
                                                    val total = host.uiState.selectedAudioFolders.size + host.uiState.selectedAudioVideos.size
                                                    if (total > 0) " • $total items" else " • 0 items"
                                                } else {
                                                    " • All media"
                                                }
                                                "$currentLangs$targetInfo"
                                            } else {
                                                "Tap to configure"
                                            }
                                            Text(
                                                text = summaryText,
                                                fontSize = 11.5.sp,
                                                color = if (currentLangs.isNotBlank()) AccentSkyBlue else host.secondaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    // Expand / Collapse Chevron Button
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isPreferredLanguagesExpanded) AccentSkyBlue.copy(alpha = 0.18f)
                                                else if (host.isDark) Color.White.copy(alpha = 0.08f)
                                                else Color.Black.copy(alpha = 0.05f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        StyledIcon(
                                imageVector = if (isPreferredLanguagesExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                            contentDescription = if (isPreferredLanguagesExpanded) "Collapse" else "Expand",
                                            tint = if (isPreferredLanguagesExpanded) AccentSkyBlue else host.secondaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Collapsible Content
                                AnimatedVisibility(
                                    visible = isPreferredLanguagesExpanded,
                                    enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) + expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)),
                                    exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) + shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                                    ) {
                                        HorizontalDivider(color = host.borderColor)
                                        Spacer(modifier = Modifier.height(12.dp))

                                        Text(
                                            text = AppStrings.getPreferredLanguagesDesc(host.lang),
                                            fontSize = 12.sp,
                                            color = host.secondaryText,
                                            lineHeight = 16.sp
                                        )

                                        Spacer(modifier = Modifier.height(12.dp))

                                        val audioLangContainerColor = if (host.isDark) {
                                            Neutral.D0F172A.copy(alpha = (0.25f + 0.45f * host.alphaFactor).coerceIn(0.15f, 0.85f))
                                        } else {
                                            Neutral.FFFFFF.copy(alpha = (0.30f + 0.50f * host.alphaFactor).coerceIn(0.20f, 0.85f))
                                        }
                                        OutlinedTextField(
                                            value = host.uiState.preferredAudioLanguages,
                                            onValueChange = host.onPreferredAudioLanguagesChange,
                                            label = {
                                                Text(
                                                    text = "Audio language codes",
                                                    fontFamily = com.example.ui.theme.LocalAppFontFamily.current
                                                )
                                            },
                                            placeholder = {
                                                Text(
                                                    text = "e.g. hin, eng, jpn, spa",
                                                    fontSize = 13.sp,
                                                    fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                                                    color = host.secondaryText.copy(alpha = 0.6f)
                                                )
                                            },
                                            textStyle = androidx.compose.ui.text.TextStyle(
                                                fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                                                fontSize = 14.sp,
                                                color = host.primaryText
                                            ),
                                            singleLine = true,
                                            shape = RoundedCornerShape(22.dp),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = AccentSkyBlue,
                                                unfocusedBorderColor = host.borderColor,
                                                focusedLabelColor = AccentSkyBlue,
                                                unfocusedLabelColor = host.secondaryText,
                                                focusedTextColor = host.primaryText,
                                                unfocusedTextColor = host.primaryText,
                                                focusedContainerColor = Color.Transparent,
                                                unfocusedContainerColor = Color.Transparent,
                                                cursorColor = AccentSkyBlue
                                            ),
                                            trailingIcon = {
                                                if (host.uiState.preferredAudioLanguages.isNotBlank()) {
                                                    IconButton(onClick = { host.onPreferredAudioLanguagesChange("") }) {
                                                        StyledIcon(
                                                            imageVector = Icons.Outlined.Close,
                                                            contentDescription = "Clear",
                                                            tint = host.secondaryText,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        Spacer(modifier = Modifier.height(10.dp))

                                        // Quick-Add Language Chips
                                        Text(
                                            text = "Quick Presets:",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = host.secondaryText
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))

                                        val currentTokens = remember(host.uiState.preferredAudioLanguages) {
                                            AudioLanguageMatcher.normalizePreferredLanguages(host.uiState.preferredAudioLanguages)
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            AudioLanguageMatcher.POPULAR_LANGUAGES.take(10).forEach { (code, label) ->
                                                val isPresent = currentTokens.contains(code)
                                                val chipBg = if (isPresent) {
                                                    if (host.isDark) AccentSkyBlueStrong.copy(alpha = 0.40f) else AccentContainerLight
                                                } else {
                                                    if (host.isDark) Color(0x1AFFFFFF) else Neutral.F1F5F9
                                                }
                                                val chipBorder = if (isPresent) AccentSkyBlue else host.borderColor

                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(chipBg)
                                                        .border(1.dp, chipBorder, RoundedCornerShape(12.dp))
                                                        .clickable {
                                                            val tokens = AudioLanguageMatcher.normalizePreferredLanguages(host.uiState.preferredAudioLanguages).toMutableList()
                                                            if (tokens.contains(code)) {
                                                                tokens.remove(code)
                                                            } else {
                                                                tokens.add(code)
                                                            }
                                                            host.onPreferredAudioLanguagesChange(tokens.joinToString(", "))
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        if (isPresent) {
                                                            StyledIcon(
                                imageVector = Icons.Outlined.Check,
                                                                contentDescription = null,
                                                                tint = AccentSkyBlue,
                                                                modifier = Modifier.size(13.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                        }
                                                        Text(
                                                            text = label,
                                                            fontSize = 11.5.sp,
                                                            fontWeight = if (isPresent) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (isPresent) AccentSkyBlue else host.primaryText
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(14.dp))
                                        HorizontalDivider(color = host.borderColor)
                                        Spacer(modifier = Modifier.height(14.dp))

                                        // Sub-option: Apply to selected folder/videos only
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = AppStrings.getApplyToSelectedContentTitle(host.lang),
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = host.primaryText
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = AppStrings.getApplyToSelectedContentDesc(host.lang),
                                                    fontSize = 11.5.sp,
                                                    color = host.secondaryText,
                                                    lineHeight = 15.sp
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            ViauraSwitch(
                                                checked = host.uiState.applyAudioLanguageToSelectedContentOnly,
                                                onCheckedChange = host.onApplyAudioLanguageToSelectedContentOnlyChange,
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = Color.White,
                                                    checkedTrackColor = AccentSkyBlue
                                                )
                                            )
                                        }

                                        // Rounded Rectangular Box for Selected Folders & Videos
                                        AnimatedVisibility(
                                            visible = host.uiState.applyAudioLanguageToSelectedContentOnly,
                                            enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) + expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)),
                                            exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) + shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing))
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 12.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(
                                                            if (host.isDark) Neutral.D0F172A.copy(alpha = 0.85f)
                                                            else Neutral.F1F5F9.copy(alpha = 0.95f)
                                                        )
                                                        .border(
                                                            1.5.dp,
                                                            if (host.isDark) AccentSkyBlue.copy(alpha = 0.45f) else AccentSkyBlueStrong.copy(alpha = 0.35f),
                                                            RoundedCornerShape(16.dp)
                                                        )
                                                        .padding(14.dp)
                                                ) {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        // Header Row
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.SpaceBetween
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(28.dp)
                                                                        .clip(CircleShape)
                                                                        .background(AccentSkyBlue.copy(alpha = 0.18f)),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    StyledIcon(
                                imageVector = Icons.Outlined.FolderSpecial,
                                                                        contentDescription = null,
                                                                        tint = AccentSkyBlue,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                }
                                                                Text(
                                                                    text = "Target Folders & Videos",
                                                                    fontSize = 13.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = host.primaryText
                                                                )
                                                            }

                                                            val totalCount = host.uiState.selectedAudioFolders.size + host.uiState.selectedAudioVideos.size
                                                            Box(
                                                                modifier = Modifier
                                                                    .clip(CircleShape)
                                                                    .background(
                                                                        if (totalCount > 0) AccentSkyBlue.copy(alpha = 0.20f)
                                                                        else if (host.isDark) Color.White.copy(alpha = 0.10f)
                                                                        else Color.Black.copy(alpha = 0.06f)
                                                                    )
                                                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                                            ) {
                                                                Text(
                                                                    text = "$totalCount selected",
                                                                    fontSize = 10.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = if (totalCount > 0) AccentSkyBlue else host.secondaryText
                                                                )
                                                            }
                                                        }

                                                        // List of selected tags/chips
                                                        val hasItems = host.uiState.selectedAudioFolders.isNotEmpty() || host.uiState.selectedAudioVideos.isNotEmpty()
                                                        if (hasItems) {
                                                            @OptIn(ExperimentalLayoutApi::class)
                                                            FlowRow(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                                            ) {
                                                                host.uiState.selectedAudioFolders.forEach { folderPath ->
                                                                    val folderName = File(folderPath).name.ifBlank { folderPath }
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .clip(RoundedCornerShape(10.dp))
                                                                            .background(if (host.isDark) Neutral.D1E293B else AccentSkyBlueStrong.copy(alpha = 0.10f))
                                                                            .border(
                                                                                1.dp,
                                                                                AccentSkyBlue.copy(alpha = 0.40f),
                                                                                RoundedCornerShape(10.dp)
                                                                            )
                                                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                                                    ) {
                                                                        Row(
                                                                            verticalAlignment = Alignment.CenterVertically,
                                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                                        ) {
                                                                            StyledIcon(
                                imageVector = Icons.Outlined.Folder,
                                                                                contentDescription = null,
                                                                                tint = AccentSkyBlue,
                                                                                modifier = Modifier.size(13.dp)
                                                                            )
                                                                            Text(
                                                                                text = folderName,
                                                                                fontSize = 11.5.sp,
                                                                                fontWeight = FontWeight.SemiBold,
                                                                                color = host.primaryText,
                                                                                maxLines = 1
                                                                            )
                                                                            StyledIcon(
                                imageVector = Icons.Outlined.Close,
                                                                                contentDescription = "Remove",
                                                                                tint = host.secondaryText,
                                                                                modifier = Modifier
                                                                                    .size(14.dp)
                                                                                    .clickable {
                                                                                        val newSet = host.uiState.selectedAudioFolders.toMutableSet()
                                                                                        newSet.remove(folderPath)
                                                                                        host.onSelectedAudioFoldersChange(newSet)
                                                                                    }
                                                                            )
                                                                        }
                                                                    }
                                                                }

                                                                host.uiState.selectedAudioVideos.forEach { videoPath ->
                                                                    val videoName = File(videoPath).name.ifBlank { videoPath }
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .clip(RoundedCornerShape(10.dp))
                                                                            .background(if (host.isDark) Neutral.D1E293B else Color(0x1A6366F1))
                                                                            .border(
                                                                                1.dp,
                                                                                AccentMid.copy(alpha = 0.40f),
                                                                                RoundedCornerShape(10.dp)
                                                                            )
                                                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                                                    ) {
                                                                        Row(
                                                                            verticalAlignment = Alignment.CenterVertically,
                                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                                        ) {
                                                                            StyledIcon(
                                imageVector = Icons.Outlined.Movie,
                                                                                contentDescription = null,
                                                                                tint = AccentMid,
                                                                                modifier = Modifier.size(13.dp)
                                                                            )
                                                                            Text(
                                                                                text = videoName,
                                                                                fontSize = 11.5.sp,
                                                                                fontWeight = FontWeight.Medium,
                                                                                color = host.primaryText,
                                                                                maxLines = 1
                                                                            )
                                                                            StyledIcon(
                                imageVector = Icons.Outlined.Close,
                                                                                contentDescription = "Remove",
                                                                                tint = host.secondaryText,
                                                                                modifier = Modifier
                                                                                    .size(14.dp)
                                                                                    .clickable {
                                                                                        val newSet = host.uiState.selectedAudioVideos.toMutableSet()
                                                                                        newSet.remove(videoPath)
                                                                                        host.onSelectedAudioVideosChange(newSet)
                                                                                    }
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        } else {
                                                            Text(
                                                                text = "No folders or videos selected yet. Tap '+' below to select directories or videos where auto-selection rule applies.",
                                                                fontSize = 11.5.sp,
                                                                color = host.secondaryText,
                                                                lineHeight = 15.sp
                                                            )
                                                        }

                                                        // Plus Add Button
                                                        Button(
                                                            onClick = { onOpenAudioFolderSelector() },
                                                            shape = RoundedCornerShape(12.dp),
                                                            colors = ButtonDefaults.buttonColors(
                                                                containerColor = Color.Transparent
                                                            ),
                                                            contentPadding = PaddingValues(0.dp),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(38.dp)
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .background(AccentGradient)
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                            ) {
                                                                StyledIcon(
                                imageVector = Icons.Outlined.Add,
                                                                    contentDescription = null,
                                                                    tint = Color.White,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                                Text(
                                                                    text = "+ Add Folders or Videos",
                                                                    fontSize = 12.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = Color.White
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

                        Spacer(modifier = Modifier.height(20.dp))
                        } // end SettingsChunk
                        SettingsChunk {

                        // SECTION 2: PLAYBACK & SOUND PROCESSING
                        GroupedGlassColumn(title = AppStrings.getSectionSoundProcessing(host.lang), isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = AppStrings.getAudioPitchCorrectionTitle(host.lang),
                                        description = AppStrings.getAudioPitchCorrectionDesc(host.lang),
                                        checked = host.uiState.enableAudioPitchCorrection,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onEnableAudioPitchCorrectionChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = AppStrings.getVolumeNormalizationTitle(host.lang),
                                        description = AppStrings.getVolumeNormalizationDesc(host.lang),
                                        checked = host.uiState.volumeNormalization,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onVolumeNormalizationChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = AppStrings.getRememberAudioTrackTitle(host.lang),
                                        description = AppStrings.getRememberAudioTrackDesc(host.lang),
                                        checked = host.uiState.rememberSelectedAudioTrack,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onRememberSelectedAudioTrackChange
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION 3: BACKGROUND PLAYBACK
                        GroupedGlassColumn(title = AppStrings.getSectionBackgroundPlayback(host.lang), isDark = host.isDark, unifiedInOriginal = false) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = AppStrings.getBackgroundPlaybackTitle(host.lang),
                                        description = AppStrings.getBackgroundPlaybackDesc(host.lang),
                                        checked = host.uiState.backgroundPlayback,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onBackgroundPlaybackChange
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION 3b: GAPLESS & CROSSFADE
                        GroupedGlassColumn(title = "GAPLESS & CROSSFADE", isDark = host.isDark, unifiedInOriginal = false) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Gapless Playback",
                                        description = "Transition seamlessly between adjacent audio tracks with zero pause",
                                        checked = host.uiState.gaplessPlaybackEnabled,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = { host.viewModel?.setGaplessPlaybackEnabled(it) }
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSliderRow(
                                        title = "Crossfade Duration",
                                        description = "Smoothly fade out the ending track into the next (0s = Off)",
                                        value = host.uiState.crossfadeDurationSec,
                                        min = 0,
                                        max = 12,
                                        unit = "s",
                                        presets = listOf(0, 2, 4, 6, 8, 10, 12),
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = { host.viewModel?.setCrossfadeDurationSec(it) }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION 4: AUDIO CHANNELS
                        GroupedGlassColumn(title = AppStrings.getSectionAudioChannels(host.lang), isDark = host.isDark, unifiedInOriginal = false) {
                            AudioChannelMode.entries.forEach { mode ->
                                val isSelected = host.uiState.audioChannelMode == mode
                                val icon = when (mode) {
                                    AudioChannelMode.AUTO, AudioChannelMode.AUTO_SAFE -> Icons.Outlined.GraphicEq
                                    AudioChannelMode.STEREO, AudioChannelMode.REVERSED_STEREO -> Icons.Outlined.Headphones
                                    AudioChannelMode.MONO -> Icons.Outlined.VolumeUp
                                    AudioChannelMode.LEFT, AudioChannelMode.RIGHT -> Icons.Outlined.SurroundSound
                                }
                                segment { pos ->
                                    GlassSegment(
                                        position = pos,
                                        isDark = host.isDark,
                                        isSelected = isSelected,
                                        selectedFill = if (host.isDark) AccentContainerDark.copy(alpha = 0.50f) else AccentContainerLight,
                                        selectedBorderColor = if (host.isDark) AccentSkyBlueStrong else AccentSkyBlue,
                                        offFill = host.cardBg,
                                        offBorderColor = host.borderColor,
                                        onClick = { host.onAudioChannelModeChange(mode) }
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ExpressiveIconBadge(
                                                icon = icon,
                                                isDark = host.isDark,
                                                selected = isSelected,
                                                size = 40.dp,
                                                iconSize = 21.dp
                                            )

                                            Spacer(modifier = Modifier.width(14.dp))

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = mode.getDisplayName(host.lang),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = host.primaryText
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = mode.getDescription(host.lang),
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    color = host.secondaryText
                                                )
                                            }

                                            if (isSelected) {
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(26.dp)
                                                        .clip(expressiveIconShape(CircleShape))
                                                        .background(AccentGradient),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    StyledIcon(
                                                        imageVector = Icons.Outlined.Check,
                                                        contentDescription = "Selected",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // SECTION 5: VOLUME AMPLIFICATION & BOOST
                        ExpressiveSectionHeader(title = AppStrings.getSectionVolumeBoost(host.lang), isDark = host.isDark)

                        GlassSectionCard(isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = AppStrings.getVolumeBoostTitle(host.lang),
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = host.primaryText
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(AccentGradient)
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${host.uiState.volumeBoostCap}%",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = AppStrings.getVolumeBoostDesc(host.lang),
                                    fontSize = 12.sp,
                                    color = host.secondaryText,
                                    lineHeight = 16.sp
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                ViauraSlider(
                                    value = host.uiState.volumeBoostCap.toFloat(),
                                    onValueChange = { host.onVolumeBoostCapChange(it.roundToInt()) },
                                    valueRange = 100f..200f,
                                    steps = 9,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AccentPink,
                                        activeTrackColor = AccentSkyBlue,
                                        inactiveTrackColor = if (host.isDark) AccentSkyBlue.copy(alpha = 0.22f) else AccentSkyBlue.copy(alpha = 0.15f)
                                    )
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("100% (1.0x)", fontSize = 11.sp, color = host.secondaryText)
                                    Text("150% (1.5x)", fontSize = 11.sp, color = host.secondaryText)
                                    Text("200% (2.0x)", fontSize = 11.sp, color = host.secondaryText)
                                }
                            }
                        }

                        val appCtxForAudio = androidx.compose.ui.platform.LocalContext.current
                        // SECTION 6: AUDIO PASSTHROUGH (only when the phone / connected HDMI-USB output really supports it)
                        val passthroughOut = androidx.compose.runtime.remember { com.example.ui.components.detectPassthroughCapabilities(appCtxForAudio) }
                        if (passthroughOut.supported) {
                            Spacer(modifier = Modifier.height(20.dp))
                            GroupedGlassColumn(title = "AUDIO PASSTHROUGH", isDark = host.isDark) {
                                segment { pos ->
                                    GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                        PlayerSwitchRow(
                                            title = "Audio passthrough (AC3, EAC3, DTS, TrueHD)",
                                            description = "Sends the original sound to your TV / receiver. Equalizer and volume boost do not work while this is on. If it fails, normal sound is used.",
                                            checked = host.uiState.playerSettings.audioPassthrough,
                                            primaryText = host.primaryText,
                                            secondaryText = host.secondaryText,
                                            onChange = { host.onPlayerSettingsChange(host.uiState.playerSettings.copy(audioPassthrough = it)) }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                        } // end SettingsChunk
                        } // end audioSub == 0
}
