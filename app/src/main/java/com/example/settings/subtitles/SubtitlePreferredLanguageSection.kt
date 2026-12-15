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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwitchDefaults
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioLanguageMatcher
import com.example.ui.state.PlayerSettings
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import java.io.File
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.ExpressiveIconBadge
import com.example.ui.components.GlassSegment
import com.example.ui.components.GroupedGlassColumn

/**
 * Preferred subtitle language chips/presets, dual subtitles toggle, and Signs & Songs subtitle filter card.
 * Feature: Settings. Entry point: SubtitlesTab (settings/subtitles/SubtitleSettingsTab.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun SubtitlePreferredLanguageSection(
    settings: PlayerSettings,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    cardBg: Color,
    borderColor: Color,
    alphaFactor: Float,
    isSubtitlesExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSettingsChange: (PlayerSettings) -> Unit,
    onOpenFolderVideoSelector: () -> Unit
) {
    val expressive = LocalMaterial3Expressive.current
        GroupedGlassColumn(
            title = "PREFERRED SUBTITLE LANGUAGES",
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
                        // Header Row (Always visible, tap to expand/collapse)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleExpanded() }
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
                                    ExpressiveIconBadge(
                                        icon = Icons.Outlined.Subtitles,
                                        isDark = isDark,
                                        size = 40.dp,
                                        iconSize = 20.dp
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(AccentSkyBlue.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        StyledIcon(
                                            imageVector = Icons.Outlined.Subtitles,
                                            contentDescription = null,
                                            tint = AccentSkyBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Preferred Subtitle Languages",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val currentSubtitleLangs = settings.preferredSubtitleLanguages.trim()
                                    val subtitleSummaryText = if (currentSubtitleLangs.isNotBlank()) {
                                        val targetInfo = if (settings.applySubtitleLanguageToSelectedContentOnly) {
                                            val total = settings.selectedSubtitleFolders.size + settings.selectedSubtitleVideos.size
                                            if (total > 0) " • $total items" else " • 0 items"
                                        } else {
                                            " • All media"
                                        }
                                        "$currentSubtitleLangs$targetInfo"
                                    } else {
                                        "Tap to configure"
                                    }
                                    Text(
                                        text = subtitleSummaryText,
                                        fontSize = 11.5.sp,
                                        color = if (currentSubtitleLangs.isNotBlank()) AccentSkyBlue else secondaryText,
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
                                        if (isSubtitlesExpanded) AccentSkyBlue.copy(alpha = 0.18f)
                                        else if (isDark) Color.White.copy(alpha = 0.08f)
                                        else Color.Black.copy(alpha = 0.05f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(
                                    imageVector = if (isSubtitlesExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = if (isSubtitlesExpanded) "Collapse" else "Expand",
                                    tint = if (isSubtitlesExpanded) AccentSkyBlue else secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Collapsible Content
                        AnimatedVisibility(
                            visible = isSubtitlesExpanded,
                            enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) + expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)),
                            exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) + shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (expressive) 16.dp else 0.dp,
                                        end = if (expressive) 16.dp else 0.dp,
                                        bottom = if (expressive) 16.dp else 0.dp
                                    )
                            ) {
                        HorizontalDivider(color = borderColor)
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "Subtitle languages ordered by priority (comma-separated)",
                            fontSize = 12.sp,
                            color = secondaryText,
                            lineHeight = 16.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        val subLangContainerColor = if (isDark) {
                            Neutral.D0F172A.copy(alpha = (0.25f + 0.45f * alphaFactor).coerceIn(0.15f, 0.85f))
                        } else {
                            Neutral.FFFFFF.copy(alpha = (0.30f + 0.50f * alphaFactor).coerceIn(0.20f, 0.85f))
                        }
                        OutlinedTextField(
                            value = settings.preferredSubtitleLanguages,
                            onValueChange = { onSettingsChange(settings.copy(preferredSubtitleLanguages = it)) },
                            label = {
                                Text(
                                    text = "Subtitle language codes",
                                    fontFamily = com.example.ui.theme.LocalAppFontFamily.current
                                )
                            },
                            placeholder = {
                                Text(
                                    text = "e.g. eng, hin, jpn, spa",
                                    fontSize = 13.sp,
                                    fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                                    color = secondaryText.copy(alpha = 0.6f)
                                )
                            },
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                                fontSize = 14.sp,
                                color = primaryText
                            ),
                            singleLine = true,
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
                            trailingIcon = {
                                if (settings.preferredSubtitleLanguages.isNotBlank()) {
                                    IconButton(onClick = { onSettingsChange(settings.copy(preferredSubtitleLanguages = "")) }) {
                                        StyledIcon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Clear",
                                            tint = secondaryText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Quick Presets
                        Text(
                            text = "Quick Presets:",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryText
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        val currentSubtitleTokens = remember(settings.preferredSubtitleLanguages) {
                            AudioLanguageMatcher.normalizePreferredLanguages(settings.preferredSubtitleLanguages)
                        }

                        val subtitlePresets = listOf(
                            "hin" to "Hindi (हिन्दी)",
                            "eng" to "English",
                            "jpn" to "Japanese (日本語)",
                            "kor" to "Korean (한국어)",
                            "spa" to "Spanish (Español)",
                            "fra" to "French (Français)"
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            subtitlePresets.forEach { (code, label) ->
                                val isPresent = currentSubtitleTokens.contains(code)
                                val chipBg = if (isPresent) {
                                    if (isDark) AccentSkyBlueStrong.copy(alpha = 0.40f) else AccentContainerLight
                                } else {
                                    if (isDark) Color(0x1AFFFFFF) else Neutral.F1F5F9
                                }
                                val chipBorder = if (isPresent) AccentSkyBlue else borderColor

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(chipBg)
                                        .border(1.dp, chipBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            val tokens = AudioLanguageMatcher.normalizePreferredLanguages(settings.preferredSubtitleLanguages).toMutableList()
                                            if (tokens.contains(code)) {
                                                tokens.remove(code)
                                            } else {
                                                tokens.add(code)
                                            }
                                            onSettingsChange(settings.copy(preferredSubtitleLanguages = tokens.joinToString(", ")))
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
                                            color = if (isPresent) AccentSkyBlue else primaryText
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = borderColor)
                        Spacer(modifier = Modifier.height(14.dp))

                        // 1. Apply to selected folder/videos only
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Apply to selected folder/videos only",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryText
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Restrict auto-selection rule to chosen directories instead of applying globally to all videos",
                                    fontSize = 12.sp,
                                    color = secondaryText,
                                    lineHeight = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            ViauraSwitch(
                                checked = settings.applySubtitleLanguageToSelectedContentOnly,
                                onCheckedChange = { onSettingsChange(settings.copy(applySubtitleLanguageToSelectedContentOnly = it)) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = AccentSkyBlue
                                )
                            )
                        }

                        AnimatedVisibility(
                            visible = settings.applySubtitleLanguageToSelectedContentOnly,
                            enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) + expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)),
                            exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) + shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (isDark) Neutral.D0F172A.copy(alpha = 0.85f)
                                            else Neutral.F1F5F9.copy(alpha = 0.95f)
                                        )
                                        .border(
                                            1.5.dp,
                                            if (isDark) AccentSkyBlue.copy(alpha = 0.45f) else AccentSkyBlueStrong.copy(alpha = 0.35f),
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
                                                    color = primaryText
                                                )
                                            }

                                            val totalCount = settings.selectedSubtitleFolders.size + settings.selectedSubtitleVideos.size
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (totalCount > 0) AccentSkyBlue.copy(alpha = 0.20f)
                                                        else if (isDark) Color.White.copy(alpha = 0.10f)
                                                        else Color.Black.copy(alpha = 0.06f)
                                                    )
                                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "$totalCount selected",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (totalCount > 0) AccentSkyBlue else secondaryText
                                                )
                                            }
                                        }

                                        // List of selected tags/chips
                                        val hasItems = settings.selectedSubtitleFolders.isNotEmpty() || settings.selectedSubtitleVideos.isNotEmpty()
                                        if (hasItems) {
                                            @OptIn(ExperimentalLayoutApi::class)
                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                settings.selectedSubtitleFolders.forEach { folderPath ->
                                                    val folderName = File(folderPath).name.ifBlank { folderPath }
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(if (isDark) Neutral.D1E293B else AccentSkyBlueStrong.copy(alpha = 0.10f))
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
                                                                color = primaryText,
                                                                maxLines = 1
                                                            )
                                                            StyledIcon(
                                                                imageVector = Icons.Outlined.Close,
                                                                contentDescription = "Remove",
                                                                tint = secondaryText,
                                                                modifier = Modifier
                                                                    .size(14.dp)
                                                                    .clickable {
                                                                        val newSet = settings.selectedSubtitleFolders.toMutableSet()
                                                                        newSet.remove(folderPath)
                                                                        onSettingsChange(settings.copy(selectedSubtitleFolders = newSet))
                                                                    }
                                                            )
                                                        }
                                                    }
                                                }

                                                settings.selectedSubtitleVideos.forEach { videoPath ->
                                                    val videoName = File(videoPath).name.ifBlank { videoPath }
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(if (isDark) Neutral.D1E293B else Color(0x1A6366F1))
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
                                                                color = primaryText,
                                                                maxLines = 1
                                                            )
                                                            StyledIcon(
                                                                imageVector = Icons.Outlined.Close,
                                                                contentDescription = "Remove",
                                                                tint = secondaryText,
                                                                modifier = Modifier
                                                                    .size(14.dp)
                                                                    .clickable {
                                                                        val newSet = settings.selectedSubtitleVideos.toMutableSet()
                                                                        newSet.remove(videoPath)
                                                                        onSettingsChange(settings.copy(selectedSubtitleVideos = newSet))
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
                                                color = secondaryText,
                                                lineHeight = 15.sp
                                            )
                                        }

                                        // Plus Add Button
                                        Button(
                                            onClick = { onOpenFolderVideoSelector() },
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

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = borderColor)
                        Spacer(modifier = Modifier.height(14.dp))

                        // 2. Dual subtitles
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Dual subtitles",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryText
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Enable displaying primary and secondary subtitles simultaneously",
                                    fontSize = 12.sp,
                                    color = secondaryText,
                                    lineHeight = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            ViauraSwitch(
                                checked = settings.dualSubtitlesEnabled,
                                onCheckedChange = { onSettingsChange(settings.copy(dualSubtitlesEnabled = it)) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = AccentSkyBlue
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = borderColor)
                        Spacer(modifier = Modifier.height(14.dp))

                        // 3. Signs & Songs subtitles
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Signs & Songs subtitles",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryText
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Prioritize signs, songs, and forced narrative subtitle tracks",
                                    fontSize = 12.sp,
                                    color = secondaryText,
                                    lineHeight = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            ViauraSwitch(
                                checked = settings.subtitleSignsAndSongs,
                                onCheckedChange = { onSettingsChange(settings.copy(subtitleSignsAndSongs = it)) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = AccentSkyBlue
                                )
                            )
                        }
                    }
                }
            }
                }
            }
        }
}
