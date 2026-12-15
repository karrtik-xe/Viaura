package com.example.ui.components

import com.example.R
import com.example.ui.theme.*
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VolumeUp
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioChannelMode
import com.example.ui.state.AppLanguage
import com.example.ui.state.AppThemeVariant
import com.example.ui.state.ControlsAnimationStyle
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.HwAccelMode
import com.example.ui.state.PlayerSettings
import com.example.ui.state.ScreenNavigationStyle
import com.example.ui.state.SeekbarStyle
import com.example.ui.state.TabNavigationStyle
import com.example.ui.state.ThemeMode
import com.example.ui.state.ThumbnailQuality
import com.example.ui.state.ThumbnailStrategy
import com.example.ui.state.UiState
import com.example.ui.state.VideoOpeningAnimation
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.state.AppStrings

/**
 * Category tab enum, host parameter/theme wrapper, and chunk-reveal/row helpers for SettingsSheet.
 * Feature: Settings Dashboard. Entry point: SettingsSheet (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

internal class SettingsSheetHostState(
    val uiState: UiState,
    val onDismiss: () -> Unit,
    val onThemeChange: (ThemeMode) -> Unit,
    val onScaleChange: (Float) -> Unit,
    val onGlassBlurTransparencyChange: (Float) -> Unit,
    val onSideBySideChange: (Boolean) -> Unit,
    val onLanguageChange: (AppLanguage) -> Unit,
    val onFrameStepChange: (Int) -> Unit,
    val onCopyTimestampChange: (Boolean) -> Unit,
    val onHwAccelModeChange: (HwAccelMode) -> Unit,
    val onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit,
    val onShowPlayerNotificationsChange: (Boolean) -> Unit,
    val onSeekbarStyleChange: (SeekbarStyle) -> Unit,
    val onPlayerLayoutConfigChange: (com.example.ui.state.PlayerLayoutConfig) -> Unit,
    val onResetPlayerLayoutConfig: () -> Unit,
    val onPreferredAudioLanguagesChange: (String) -> Unit,
    val onApplyAudioLanguageToSelectedContentOnlyChange: (Boolean) -> Unit,
    val onSelectedAudioFoldersChange: (Set<String>) -> Unit,
    val onSelectedAudioVideosChange: (Set<String>) -> Unit,
    val onEnableAudioPitchCorrectionChange: (Boolean) -> Unit,
    val onVolumeNormalizationChange: (Boolean) -> Unit,
    val onBackgroundPlaybackChange: (Boolean) -> Unit,
    val onAudioChannelModeChange: (AudioChannelMode) -> Unit,
    val onVolumeBoostCapChange: (Int) -> Unit,
    val onRememberSelectedAudioTrackChange: (Boolean) -> Unit,
    val onPlayerSettingsChange: (PlayerSettings) -> Unit,
    val onAppThemeChange: (AppThemeVariant) -> Unit,
    val onCustomThemeGradientChange: (String, List<Long>?) -> Unit,
    val onAmoledBlackModeChange: (Boolean) -> Unit,
    val onLiquidGlassModeChange: (Boolean) -> Unit,
    val onLiquidGlassParamsChange: (LiquidGlassParams) -> Unit,
    val onLiquidGlassControlsChange: (Boolean) -> Unit,
    val onUseSystemFontChange: (Boolean) -> Unit,
    val onHapticFeedbackChange: (Boolean) -> Unit,
    val onShowFullNameChange: (Boolean) -> Unit,
    val onShowNewVideoLabelChange: (Boolean) -> Unit,
    val onNewVideoDaysThresholdChange: (Int) -> Unit,
    val onShowFolderUnplayedBadgeChange: (Boolean) -> Unit,
    val onAutoScrollToLastPlayedChange: (Boolean) -> Unit,
    val onTreePathCompressionChange: (Boolean) -> Unit,
    val onDualPaneViewChange: (Boolean) -> Unit,
    val onWatchedThresholdPercentChange: (Int) -> Unit,
    val onShowVideoThumbnailsChange: (Boolean) -> Unit,
    val onThumbnailStrategyChange: (ThumbnailStrategy) -> Unit,
    val onThumbnailQualityChange: (ThumbnailQuality) -> Unit,
    val onTapThumbnailToSelectChange: (Boolean) -> Unit,
    val onShowNetworkThumbnailsChange: (Boolean) -> Unit,
    val onShowHomeTabChange: (Boolean) -> Unit,
    val onShowMusicTabChange: (Boolean) -> Unit,
    val onShowRecentsTabChange: (Boolean) -> Unit,
    val onShowPlaylistsTabChange: (Boolean) -> Unit,
    val onShowNetworkTabChange: (Boolean) -> Unit,
    val onShowDownloadsTabChange: (Boolean) -> Unit,
    val onControlsAnimationStyleChange: (ControlsAnimationStyle) -> Unit,
    val onVideoOpeningAnimationChange: (VideoOpeningAnimation) -> Unit,
    val onScreenNavigationStyleChange: (ScreenNavigationStyle) -> Unit,
    val onTabNavigationStyleChange: (TabNavigationStyle) -> Unit,
    val onAnimationSpeedChange: (Float) -> Unit,
    val viewModel: com.example.ui.state.AppViewModel?,
    val context: android.content.Context,
    val coroutineScope: kotlinx.coroutines.CoroutineScope,
    val isDark: Boolean,
    val lang: AppLanguage,
    val alphaFactor: Float,
    val cardBg: Color,
    val segmentedBg: Color,
    val borderColor: Color,
    val primaryText: Color,
    val secondaryText: Color
)


enum class SettingsCategoryTab(
    val icon: ImageVector,
    val viauraIconRes: Int
) {
    APPEARANCE(Icons.Outlined.Palette, R.drawable.viaura_pallete_2),
    LIQUID_GLASS(Icons.Outlined.BlurOn, R.drawable.viaura_liquid_glass),
    PLAYER(Icons.Outlined.PlayCircle, R.drawable.viaura_play_circle),
    AUDIO(Icons.Outlined.VolumeUp, R.drawable.viaura_audio_circle),
    SUBTITLES(Icons.Outlined.Subtitles, R.drawable.viaura_subtitles),
    DECODER(Icons.Outlined.Memory, R.drawable.viaura_cpu),
    GESTURES(Icons.Outlined.Tune, R.drawable.viaura_gesture),
    PLAYER_LAYOUT(Icons.Outlined.DashboardCustomize, R.drawable.viaura_widget_5),
    FOLDERS(Icons.Outlined.Folder, R.drawable.viaura_folder),
    NETWORK(Icons.Outlined.Language, R.drawable.viaura_network),
    ADVANCED(Icons.Outlined.Settings, R.drawable.viaura_settings_minimalistic),
    ABOUT(Icons.Outlined.Info, R.drawable.viaura_user);

    fun getTitle(lang: AppLanguage): String = when (this) {
        APPEARANCE -> when (lang) {
            AppLanguage.ENGLISH -> "Appearance"
            AppLanguage.HINGLISH -> "Appearance"
            AppLanguage.HINDI -> "दिखावट"
        }
        LIQUID_GLASS -> when (lang) {
            AppLanguage.ENGLISH -> "Liquid glass"
            AppLanguage.HINGLISH -> "Liquid glass"
            AppLanguage.HINDI -> "लिक्विड ग्लास"
        }
        FOLDERS -> when (lang) {
            AppLanguage.ENGLISH -> "Folders"
            AppLanguage.HINGLISH -> "Folders"
            AppLanguage.HINDI -> "फ़ोल्डर"
        }
        NETWORK -> when (lang) {
            AppLanguage.ENGLISH -> "Network"
            AppLanguage.HINGLISH -> "Network"
            AppLanguage.HINDI -> "नेटवर्क"
        }
        PLAYER -> AppStrings.getTabPlayer(lang)
        AUDIO -> AppStrings.getTabAudio(lang)
        DECODER -> AppStrings.getTabDecoder(lang)
        SUBTITLES -> AppStrings.getTabSubtitles(lang)
        GESTURES -> AppStrings.getTabGestures(lang)
        PLAYER_LAYOUT -> AppStrings.getTabPlayerLayout(lang)
        ADVANCED -> AppStrings.getTabAdvanced(lang)
        ABOUT -> AppStrings.getTabAbout(lang)
    }
}



/**
 * Splits a very large settings page into separate compiled lambdas so a single
 * generated method never exceeds the JVM 64 KB method-size limit ("Method too large").
 */
@Composable
internal fun ColumnScope.SettingsChunk(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { },
        content = content
    )
}

/** Chunk-by-chunk reveal of one settings page (one chunk per frame) so opening / swiping a heavy page never freezes the UI. */
@Stable
internal class SettingsChunkReveal(val instant: Boolean, val totalMs: Int = 780) {
    var registered: Int = 0
    var shown: Int by mutableIntStateOf(0)
}

internal val LocalSettingsChunkReveal = compositionLocalOf<SettingsChunkReveal?> { null }

/**
 * Reads the "visible" state in ITS OWN composable scope, so toggling the settings dashboard recomposes only this gate
 * and not the (huge) screen that hosts it.
 */
@Composable
fun SettingsSheetGate(visible: androidx.compose.runtime.State<Boolean>, content: @Composable () -> Unit) {
    if (visible.value) content()
}

@Composable
internal fun EngineFeatureRow(
    title: String,
    subtitle: String,
    activeBadgeText: String = "Active",
    active: Boolean,
    primaryText: Color = DarkTextPrimary,
    secondaryText: Color = DarkTextSecondary
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = primaryText)
            Text(text = subtitle, fontSize = 11.5.sp, color = secondaryText)
        }
        if (active) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF10B981).copy(alpha = 0.2f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(
                                imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = activeBadgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF10B981)
                    )
                }
            }
        }
    }
}

/**
 * Dedicated Audio Player settings sub-tab (Settings > Audio > Audio Player).
 * Controls skip shortcut visibility/duration, artwork swipe & double-tap gestures,
 * artwork playing pulse, lyrics visibility, and keep-screen-on behavior.
 */
