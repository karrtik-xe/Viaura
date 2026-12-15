package com.example.ui.components

import com.example.ui.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.state.PlayerSettings
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.GlassSegment
import com.example.ui.components.GroupedGlassColumn

/**
 * Video player playback, mini player, pinned layout, orientation, hardware/system bar, and chapter/skip settings panel.
 * Feature: Settings. Entry point: PlayerSettingsPanel (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun PlayerSettingsPanel(
    settings: PlayerSettings,
    onSettingsChange: (PlayerSettings) -> Unit,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    alphaFactor: Float = 1.0f
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    Column(verticalArrangement = Arrangement.spacedBy(if (LocalMaterial3Expressive.current) 20.dp else 18.dp)) {
        GroupedGlassColumn(
            title = "General",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Orientation",
                        description = "Video playback orientation and screen lock behavior",
                        value = settings.orientation,
                        options = listOf(
                            "FREE" to "Free",
                            "VIDEO" to "Video",
                            "PORTRAIT" to "Portrait",
                            "REVERSE_PORTRAIT" to "Reverse portrait",
                            "SENSOR_PORTRAIT" to "Sensor portrait",
                            "LANDSCAPE" to "Landscape",
                            "REVERSE_LANDSCAPE" to "Reverse landscape",
                            "SENSOR_LANDSCAPE" to "Sensor landscape"
                        ),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) { v -> onSettingsChange(settings.copy(orientation = v)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Save position on quit",
                        description = "Resume video playback from last known position",
                        checked = settings.savePositionOnQuit,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(savePositionOnQuit = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Close after the end of playback",
                        description = "Automatically exit player when playback finishes",
                        checked = settings.closeAfterEnd,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(closeAfterEnd = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Autoplay next video",
                        description = "Play next video in folder or queue automatically",
                        checked = settings.autoplayNext,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(autoplayNext = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Repeat playlist after last episode",
                        description = "Restart the playlist from the first episode after the last episode finishes",
                        checked = settings.repeatPlaylistAfterLast,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(repeatPlaylistAfterLast = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Enable next/previous navigation",
                        description = "Show previous and next track controls on overlay",
                        checked = settings.enableNextPrevious,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(enableNextPrevious = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Remember display brightness",
                        description = "Restore individual screen brightness level for each session",
                        checked = settings.rememberBrightness,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(rememberBrightness = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Auto Picture-in-Picture",
                        description = "Switch to PiP mode automatically when minimizing player",
                        checked = settings.autoPictureInPicture,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(autoPictureInPicture = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Video mini player",
                        description = "Keep the video playing in a floating mini player (like audio) when you leave the player",
                        checked = settings.videoMiniPlayer,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(videoMiniPlayer = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Autoplay after screen unlock",
                        description = "Resume playback automatically when device is unlocked",
                        checked = settings.autoplayAfterUnlock,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(autoplayAfterUnlock = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show Media Info in chooser",
                        description = "Display audio and video technical codecs in track chooser",
                        checked = settings.showMediaInfoChooser,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(showMediaInfoChooser = it)) }
                }
            }
        }

        GroupedGlassColumn(
            title = "Display & Controls",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Pinned video layout",
                        description = "In portrait the video stays pinned at the top while details, related videos and comments scroll below it",
                        checked = settings.portraitChannelPlayer,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(if (it) settings.copy(portraitChannelPlayer = true, videoMiniPlayer = true) else settings.copy(portraitChannelPlayer = false)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show system status bar with controls",
                        description = "Display battery and time status bar when controls are visible",
                        checked = settings.showStatusBar,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(showStatusBar = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show navigation bar with controls",
                        description = "Display Android navigation buttons when controls are visible",
                        checked = settings.showNavigationBar,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(showNavigationBar = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Safe Area Window",
                        description = "Pad player margins around notches and curved screen edges",
                        checked = settings.safeAreaWindow,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(safeAreaWindow = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Reduce player animation",
                        description = "Minimize motion effects for faster UI performance",
                        checked = settings.reduceAnimation,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(reduceAnimation = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show loading circle",
                        description = "Display circular progress spinner during video loading",
                        checked = settings.showLoadingCircle,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(showLoadingCircle = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Seekbar live thumbnail preview",
                        description = "Show a rounded Liquid Glass live frame preview above the seekbar while sliding",
                        checked = settings.thumbFastPreview,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(thumbFastPreview = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Swap volume and brightness slider",
                        description = "Swipe left for volume and right for brightness",
                        checked = settings.swapVolumeBrightness,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(swapVolumeBrightness = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show slider on opposite side",
                        description = "Swipe on one side and the volume or brightness slider appears on the other side",
                        checked = settings.gestureHudOppositeSide,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(gestureHudOppositeSide = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Single tap to play/pause when locked",
                        description = "Tap anywhere on the locked screen to pause or resume playback; turn off for pure lock",
                        checked = settings.lockScreenSingleTapPlayPause,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(lockScreenSingleTapPlayPause = it)) }
                }
            }
        }

        GroupedGlassColumn(
            title = "Seeking",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show ripple when double tap seeking",
                        description = "Display animated ripple indicator when double tapping",
                        checked = settings.rippleOnDoubleTap,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(rippleOnDoubleTap = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show seek time",
                        description = "Display relative seek target timestamp during swipe gestures",
                        checked = settings.showSeekTime,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(showSeekTime = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Show buffered range on seek bar",
                        description = "Display cached playback buffer range on progress bar",
                        checked = settings.showBufferedRange,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(showBufferedRange = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Use precise seeking",
                        description = "Seek to exact requested frame rather than nearest keyframe",
                        checked = settings.preciseSeeking,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(preciseSeeking = it)) }
                }
            }
        }

        GroupedGlassColumn(
            title = "Skip",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSliderRow(
                        title = "Custom skip duration",
                        description = "Duration in seconds to jump when pressing skip buttons",
                        value = settings.customSkipDuration,
                        min = 1,
                        max = 600,
                        unit = "s",
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(customSkipDuration = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Use online skip markers",
                        description = "Query online chapter and intro databases automatically",
                        checked = settings.onlineSkipMarkers,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(onlineSkipMarkers = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Online marker provider",
                        description = "Preferred service for fetching intro and outro timestamps",
                        value = settings.markerProvider,
                        options = listOf("INTRODB" to "IntroDB", "TIDB" to "TIDB", "ANISKIP" to "AniSkip"),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) { v -> onSettingsChange(settings.copy(markerProvider = v)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Detect intro/outro from chapter titles",
                        description = "Auto-identify openings and endings from embedded chapter titles",
                        checked = settings.detectChapterIntroOutro,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(detectChapterIntroOutro = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerTextRow(
                        title = "Custom keywords for skipping openings",
                        description = "Comma-separated keywords used to detect intro markers",
                        value = settings.customOpeningKeywords,
                        placeholder = "e.g. OP, Opening, Intro",
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) { onSettingsChange(settings.copy(customOpeningKeywords = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerTextRow(
                        title = "Custom keywords for skipping endings",
                        description = "Comma-separated keywords used to detect ending markers",
                        value = settings.customEndingKeywords,
                        placeholder = "e.g. ED, Ending, Outro",
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) { onSettingsChange(settings.copy(customEndingKeywords = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Auto-skip intro",
                        description = "Automatically jump past detected opening chapter segment",
                        checked = settings.autoSkipIntro,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(autoSkipIntro = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Auto-skip outro",
                        description = "Automatically jump to next episode when ending segment starts",
                        checked = settings.autoSkipOutro,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(autoSkipOutro = it)) }
                }
            }
        }

        GroupedGlassColumn(
            title = "Screenshots",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Image format",
                        description = "Image file encoding format for captured frames",
                        value = settings.screenshotFormat,
                        options = listOf("PNG" to "PNG", "JPG" to "JPG", "WEBP" to "WebP"),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) { v -> onSettingsChange(settings.copy(screenshotFormat = v)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Include subtitles in screenshots",
                        description = "Burn visible subtitle text directly into captured images",
                        checked = settings.subtitlesInScreenshots,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(subtitlesInScreenshots = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerTextRow(
                        title = "Filename template",
                        description = "Naming template pattern for saved screenshots",
                        value = settings.screenshotFilenameTemplate,
                        placeholder = "e.g. %F_%wH.%wM.%wS",
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) { onSettingsChange(settings.copy(screenshotFilenameTemplate = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSliderRow(
                        title = "JPEG/WebP quality",
                        description = "Compression quality level for lossy captures",
                        value = settings.jpegWebpQuality,
                        min = 1,
                        max = 100,
                        unit = "%",
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(jpegWebpQuality = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSliderRow(
                        title = "PNG compression",
                        description = "Compression level from 0 (fastest) to 9 (smallest file)",
                        value = settings.pngCompression,
                        min = 0,
                        max = 9,
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(pngCompression = it)) }
                }
            }
        }
    }
}
