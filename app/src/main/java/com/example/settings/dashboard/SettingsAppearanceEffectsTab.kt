package com.example.ui.components

import com.example.R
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.state.AppLanguage
import com.example.ui.state.ControlsAnimationStyle
import com.example.ui.state.ScreenNavigationStyle
import com.example.ui.state.TabNavigationStyle
import com.example.ui.state.ThumbnailQuality
import com.example.ui.state.ThumbnailStrategy
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.state.VideoOpeningAnimation
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentPink
import com.example.ui.state.AppStrings

/**
 * Appearance tab part 2: thumbnail extraction strategy/quality, motion speed/navigation styles, haptics, and bottom navigation tab visibility.
 * Feature: Settings Dashboard. Entry point: SettingsSheet (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun ColumnScope.SettingsAppearanceEffectsSection(host: SettingsSheetHostState) {
                        SettingsChunk {

                        // SECTION 3: THUMBNAILS
                        GroupedGlassColumn(title = "THUMBNAIL EXTRACTION", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Show Video Thumbnails",
                                        description = "Generate visual frame previews for videos in lists and grids",
                                        checked = host.uiState.showVideoThumbnails,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowVideoThumbnailsChange
                                    )
                                }
                            }
                            segment(visible = host.uiState.showVideoThumbnails) { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Extraction Strategy",
                                        description = "Choose how thumbnail artwork is selected from the video",
                                        value = host.uiState.thumbnailStrategy.name,
                                        options = ThumbnailStrategy.entries.map { it.name to it.displayName },
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { sel ->
                                            host.onThumbnailStrategyChange(ThumbnailStrategy.entries.firstOrNull { it.name == sel } ?: ThumbnailStrategy.SMART)
                                        }
                                    )
                                }
                            }
                            segment(visible = host.uiState.showVideoThumbnails) { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Thumbnail Quality",
                                        description = "Resolution and cache density for image generation",
                                        value = host.uiState.thumbnailQuality.name,
                                        options = ThumbnailQuality.entries.map { it.name to it.displayName },
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { sel ->
                                            host.onThumbnailQualityChange(ThumbnailQuality.entries.firstOrNull { it.name == sel } ?: ThumbnailQuality.HIGH)
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        GroupedGlassColumn(title = "THUMBNAIL INTERACTION", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Tap Thumbnail to Multi-Select",
                                        description = "Tapping the thumbnail preview directly engages selection mode",
                                        checked = host.uiState.tapThumbnailToSelect,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onTapThumbnailToSelectChange
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // SECTION 4: NAVIGATION
                        GroupedGlassColumn(title = "BOTTOM BAR TAB VISIBILITY", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Videos / Home Tab",
                                        description = "Display primary video library and folders screen",
                                        checked = host.uiState.showHomeTab,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowHomeTabChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Audio / Music Tab",
                                        description = "Display dedicated music player and audio files tab",
                                        checked = host.uiState.showMusicTab,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowMusicTabChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Recently Played Tab",
                                        description = "Display playback history and quick resume section",
                                        checked = host.uiState.showRecentsTab,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowRecentsTabChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Custom Playlists Tab",
                                        description = "Display custom playlists and categorized series collections",
                                        checked = host.uiState.showPlaylistsTab,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowPlaylistsTabChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Network Tab",
                                        description = "Paste a link (YouTube and other supported sites, or a direct video URL) and play it in the player",
                                        checked = host.uiState.showNetworkTab,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowNetworkTabChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Downloads Tab",
                                        description = "Open your downloads directly from the bottom bar",
                                        checked = host.uiState.showDownloadsTab,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onShowDownloadsTabChange
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Media Servers (Jellyfin / Plex / Emby)",
                                        description = "Show personal media server tabs on the home bottom bar",
                                        checked = host.uiState.showMediaServersTab,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = { host.viewModel?.setShowMediaServersTab(it) }
                                    )
                                }
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = host.uiState.showMediaServersTab,
                            enter = fadeIn(animationSpec = tween(240, easing = FastOutSlowInEasing)) +
                                expandVertically(animationSpec = tween(280, easing = FastOutSlowInEasing), expandFrom = Alignment.Top),
                            exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                                shrinkVertically(animationSpec = tween(240, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top)
                        ) {
                            Column {
                                Spacer(modifier = Modifier.height(10.dp))
                                val serverOptions = listOf(
                                    Triple("Jellyfin", R.drawable.ic_server_jellyfin, host.uiState.showJellyfinTab to { host.viewModel?.setShowJellyfinTab(!host.uiState.showJellyfinTab) }),
                                    Triple("Plex", R.drawable.ic_server_plex, host.uiState.showPlexTab to { host.viewModel?.setShowPlexTab(!host.uiState.showPlexTab) }),
                                    Triple("Emby", R.drawable.ic_server_emby, host.uiState.showEmbyTab to { host.viewModel?.setShowEmbyTab(!host.uiState.showEmbyTab) })
                                )
                                if (!LocalMaterial3Expressive.current) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(host.segmentedBg)
                                            .border(1.dp, host.borderColor, RoundedCornerShape(22.dp))
                                            .padding(4.dp)
                                    ) {
                                        serverOptions.forEach { (label, iconRes, stateAndToggle) ->
                                            val isSelected = stateAndToggle.first
                                            val onToggle = stateAndToggle.second
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(
                                                        if (isSelected) AccentGradient
                                                        else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                                    )
                                                    .clickable { onToggle() }
                                                    .padding(vertical = 11.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    StyledIcon(
                                                        drawableRes = iconRes,
                                                        contentDescription = null,
                                                        tint = if (isSelected) Color.White else host.secondaryText,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = label,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSelected) Color.White else host.secondaryText,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        serverOptions.forEachIndexed { index, (label, iconRes, stateAndToggle) ->
                                            val isSelected = stateAndToggle.first
                                            val onToggle = stateAndToggle.second
                                            val segShape = rememberAnimatedConnectedTabShape(
                                                index = index,
                                                count = serverOptions.size,
                                                isSelected = isSelected
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .then(
                                                        if (isSelected) {
                                                            Modifier
                                                                .clip(segShape)
                                                                .background(AccentGradient)
                                                                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(host.isDark), segShape) else Modifier)
                                                                .liquidGlassEdge(segShape, host.isDark)
                                                        } else {
                                                            Modifier.liquidGlassOr(segShape, host.isDark, elevation = 0.dp, backdropBlur = false) {
                                                                clip(segShape).background(host.segmentedBg).border(1.dp, host.borderColor, segShape)
                                                            }
                                                        }
                                                    )
                                                    .clip(segShape)
                                                    .clickable { onToggle() }
                                                    .padding(vertical = 12.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    StyledIcon(
                                                        drawableRes = iconRes,
                                                        contentDescription = null,
                                                        tint = if (isSelected) Color.White else host.secondaryText,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = label,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSelected) Color.White else host.secondaryText,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                        } // end SettingsChunk
                        SettingsChunk {

                        // SECTION 5: ANIMATIONS
                        GroupedGlassColumn(title = "TRANSITION STYLES", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Player Controls Animation",
                                        description = "Style of on-screen controls overlay entrance and exit",
                                        value = host.uiState.controlsAnimationStyle.name,
                                        options = ControlsAnimationStyle.entries.map { it.name to it.displayName },
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { sel ->
                                            host.onControlsAnimationStyleChange(ControlsAnimationStyle.entries.firstOrNull { it.name == sel } ?: ControlsAnimationStyle.DEFAULT)
                                        }
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Video Player Enter Transition",
                                        description = "Visual motion when launching video playback from library",
                                        value = host.uiState.videoOpeningAnimation.name,
                                        options = VideoOpeningAnimation.entries.map { it.name to it.displayName },
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { sel ->
                                            host.onVideoOpeningAnimationChange(VideoOpeningAnimation.entries.firstOrNull { it.name == sel } ?: VideoOpeningAnimation.DEFAULT)
                                        }
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Screen Transition Style",
                                        description = "Visual page transition when navigating between application views",
                                        value = host.uiState.screenNavigationStyle.name,
                                        options = ScreenNavigationStyle.entries.map { it.name to it.displayName },
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { sel ->
                                            host.onScreenNavigationStyleChange(ScreenNavigationStyle.entries.firstOrNull { it.name == sel } ?: ScreenNavigationStyle.DEFAULT)
                                        }
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Tab Switch Animation",
                                        description = "Motion when switching between bottom or category tabs",
                                        value = host.uiState.tabNavigationStyle.name,
                                        options = TabNavigationStyle.entries.map { it.name to it.displayName },
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { sel ->
                                            host.onTabNavigationStyleChange(TabNavigationStyle.entries.firstOrNull { it.name == sel } ?: TabNavigationStyle.DEFAULT)
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        ExpressiveSectionHeader(title = "ANIMATION SPEED MULTIPLIER", isDark = host.isDark)

                        GlassSectionCard(isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(
                                            text = "Global Motion Scale",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = host.primaryText
                                        )
                                        Text(
                                            text = "Scale duration of all UI animations across the app",
                                            fontSize = 11.5.sp,
                                            color = host.secondaryText
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(AccentGradient)
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = String.format(java.util.Locale.US, "%.2fx", host.uiState.animationSpeed),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                ViauraSlider(
                                    value = host.uiState.animationSpeed.coerceIn(0.25f, 2.0f),
                                    onValueChange = { newSpeed ->
                                        host.onAnimationSpeedChange(newSpeed)
                                    },
                                    valueRange = 0.25f..2.0f,
                                    steps = 6,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AccentPink,
                                        activeTrackColor = AccentSkyBlue,
                                        inactiveTrackColor = if (host.isDark) AccentSkyBlue.copy(alpha = 0.22f) else AccentSkyBlue.copy(alpha = 0.15f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "0.25x (Slower)",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = host.secondaryText
                                    )
                                    Text(
                                        text = "1.00x (Normal)",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = host.secondaryText
                                    )
                                    Text(
                                        text = "2.00x (Faster)",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = host.secondaryText
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // SECTION 6: INTERFACE LANGUAGE
                        ExpressiveSectionHeader(title = AppStrings.getSectionLanguage(host.lang), isDark = host.isDark)

                        ExpressiveConnectedTabBar(
                            items = AppLanguage.entries,
                            selectedItem = host.uiState.language,
                            label = { appLang ->
                                when (appLang) {
                                    AppLanguage.ENGLISH -> "English"
                                    AppLanguage.HINGLISH -> "Hinglish"
                                    AppLanguage.HINDI -> "हिन्दी"
                                }
                            },
                            isDark = host.isDark,
                            borderColor = host.borderColor,
                            idleBg = host.segmentedBg,
                            onSelect = host.onLanguageChange
                        )

                        Spacer(modifier = Modifier.height(24.dp))
                        } // end SettingsChunk
}
