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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.SubtitleFontManager
import com.example.ui.state.PlayerSettings
import com.example.ui.theme.AccentSkyBlue
import java.io.File

/**
 * Expandable Loaded Fonts library drawer for picking, previewing, and deleting custom/extracted subtitle fonts.
 * Feature: Settings. Entry point: SubtitlesTab (settings/subtitles/SubtitleSettingsTab.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun ColumnScope.SubtitleLoadedFontsSection(
    settings: PlayerSettings,
    isDark: Boolean,
    context: android.content.Context,
    installedFonts: List<java.io.File>,
    alphaFactor: Float,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    isFontsExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSettingsChange: (PlayerSettings) -> Unit,
    onChooseFontDirectory: () -> Unit,
    onPickFontFiles: () -> Unit,
    onPendingDeleteFont: (String) -> Unit
) {
                    // Expandable Loaded Fonts Box UI
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Loaded fonts library",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AccentSkyBlue.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "${installedFonts.size} loaded",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentSkyBlue,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isFontsExpanded) "Click to collapse font container" else "Click extend to inspect, apply, or remove loaded font files",
                        fontSize = 12.sp,
                        color = secondaryText,
                        lineHeight = 16.sp
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AccentSkyBlue.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, AccentSkyBlue.copy(alpha = 0.35f)),
                    onClick = { onToggleExpanded() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StyledIcon(
                            imageVector = if (isFontsExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            contentDescription = if (isFontsExpanded) "Collapse" else "Extend",
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isFontsExpanded) "Collapse" else "Extend",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentSkyBlue
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isFontsExpanded,
                enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) + expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)),
                exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) + shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing))
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) {
                        Neutral.D0F172A.copy(alpha = (0.35f + 0.45f * alphaFactor).coerceIn(0.20f, 0.85f))
                    } else {
                        Neutral.F8FAFC.copy(alpha = (0.45f + 0.45f * alphaFactor).coerceIn(0.25f, 0.90f))
                    },
                    border = BorderStroke(1.dp, borderColor.copy(alpha = (0.5f + 0.5f * alphaFactor).coerceIn(0.3f, 0.95f))),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Box Header: Title + Badge + Remove All Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.FontDownload,
                                    contentDescription = null,
                                    tint = AccentSkyBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Loaded Font Repository",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText
                                )
                            }

                            if (installedFonts.any { SubtitleFontManager.isUserUploadedFont(context, it) }) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFFEF4444).copy(alpha = 0.15f),
                                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.40f)),
                                    onClick = { onPendingDeleteFont("\u0000ALL") }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        StyledIcon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Remove All",
                                            tint = Color(0xFFEF4444),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Remove All",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFEF4444)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = borderColor.copy(alpha = 0.4f))

                        if (installedFonts.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "No custom fonts loaded yet",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText
                                    )
                                    Text(
                                        text = "Use 'Import font files' or 'Fonts directory' above to add .ttf or .otf fonts.",
                                        fontSize = 11.5.sp,
                                        color = secondaryText,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                installedFonts.forEach { fontFile ->
                                    val isVideoFont = SubtitleFontManager.isVideoExtractedFont(context, fontFile)
                                    val isSelected = settings.selectedSubtitleFont.equals(fontFile.name, ignoreCase = true) ||
                                        settings.selectedSubtitleFont.equals(fontFile.nameWithoutExtension, ignoreCase = true)
                                    val fileSizeKb = (fontFile.length() / 1024).coerceAtLeast(1)

                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) AccentSkyBlue.copy(alpha = 0.12f)
                                        else if (isDark) Neutral.D1E293B.copy(alpha = 0.45f)
                                        else Color.White.copy(alpha = 0.65f),
                                        border = BorderStroke(1.dp, if (isSelected) AccentSkyBlue.copy(alpha = 0.45f) else borderColor.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isSelected) AccentSkyBlue.copy(alpha = 0.20f)
                                                    else if (isDark) Color(0x33FFFFFF)
                                                    else Color(0x1A000000),
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        StyledIcon(
                                                            imageVector = Icons.Outlined.FontDownload,
                                                            contentDescription = null,
                                                            tint = if (isSelected) AccentSkyBlue else primaryText,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }

                                                Column(modifier = Modifier.weight(1f)) {
                                                    val originalFontName = SubtitleFontManager.getOriginalFontName(fontFile)
                                                    Text(
                                                        text = originalFontName,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSelected) AccentSkyBlue else primaryText,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Clip,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .basicMarquee(
                                                                iterations = Int.MAX_VALUE,
                                                                animationMode = MarqueeAnimationMode.Immediately,
                                                                initialDelayMillis = 1000,
                                                                repeatDelayMillis = 1200,
                                                                spacing = MarqueeSpacing(28.dp),
                                                                velocity = 36.dp
                                                            )
                                                    )
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        if (!originalFontName.equals(fontFile.name, ignoreCase = true)) {
                                                            Text(
                                                                text = fontFile.name,
                                                                fontSize = 11.sp,
                                                                color = secondaryText.copy(alpha = 0.85f),
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                overflow = TextOverflow.Clip,
                                                                modifier = Modifier
                                                                    .weight(1f, fill = false)
                                                                    .basicMarquee(
                                                                        iterations = Int.MAX_VALUE,
                                                                        animationMode = MarqueeAnimationMode.Immediately,
                                                                        initialDelayMillis = 1200,
                                                                        repeatDelayMillis = 1200,
                                                                        spacing = MarqueeSpacing(24.dp),
                                                                        velocity = 32.dp
                                                                    )
                                                            )
                                                            Text(
                                                                text = "•",
                                                                fontSize = 11.sp,
                                                                color = secondaryText.copy(alpha = 0.5f)
                                                            )
                                                        }
                                                        Text(
                                                            text = "${fileSizeKb} KB",
                                                            fontSize = 11.sp,
                                                            color = secondaryText
                                                        )
                                                        if (isSelected) {
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = AccentSkyBlue.copy(alpha = 0.20f)
                                                            ) {
                                                                Text(
                                                                    text = "Active",
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = AccentSkyBlue,
                                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                                )
                                                            }
                                                        } else {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                            ) {
                                                                Text(
                                                                    text = if (isVideoFont) "Video font" else "Tap to apply",
                                                                    fontSize = 10.5.sp,
                                                                    color = if (isVideoFont) secondaryText else AccentSkyBlue,
                                                                    modifier = if (isVideoFont) Modifier else Modifier
                                                                        .clip(RoundedCornerShape(4.dp))
                                                                        .clickable {
                                                                            onSettingsChange(settings.copy(selectedSubtitleFont = fontFile.name))
                                                                        }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            // Only manually uploaded fonts are removable. Video-extracted
                                            // fonts remain available for the current renderer/session.
                                            if (!isVideoFont) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = Color(0xFFEF4444).copy(alpha = 0.12f),
                                                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f)),
                                                    onClick = { onPendingDeleteFont(fontFile.name) }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        StyledIcon(
                                                            imageVector = Icons.Outlined.Delete,
                                                            contentDescription = "Remove font",
                                                            tint = Color(0xFFEF4444),
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                        Text(
                                                            text = "Remove",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = Color(0xFFEF4444)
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
            }
}
