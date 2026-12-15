package com.example.ui.components

import com.example.ui.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
 * Touch, tap-zone, hold-to-speed, swipe-to-seek, subtitle seek/drag, and pinch-zoom gesture sensitivity settings panel.
 * Feature: Settings. Entry point: GestureSettingsPanel (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun GestureSettingsPanel(
    settings: PlayerSettings,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    alphaFactor: Float = 1.0f,
    onSettingsChange: (PlayerSettings) -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    Column(verticalArrangement = Arrangement.spacedBy(if (LocalMaterial3Expressive.current) 20.dp else 18.dp)) {
        GroupedGlassColumn(
            title = "Swipe & Speed",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Brightness gestures",
                        description = "Swipe vertically on left side to adjust screen brightness",
                        checked = settings.brightnessGestures,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(brightnessGestures = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Volume gestures",
                        description = "Swipe vertically on right side to adjust media volume",
                        checked = settings.volumeGestures,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(volumeGestures = it)) }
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
                        title = "Pinch to zoom",
                        description = "Pinch with two fingers to zoom and scale video frame",
                        checked = settings.pinchToZoom,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(pinchToZoom = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Pinch to zoom subtitles",
                        description = "Pinch subtitle text with two fingers to resize",
                        checked = settings.pinchToZoomSubtitles,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(pinchToZoomSubtitles = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Swipe subtitles to seek dialog",
                        description = "Swipe subtitle area to open seek jump dialog",
                        checked = settings.swipeSubtitlesToSeekDialog,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(swipeSubtitlesToSeekDialog = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Horizontal swipe to seek",
                        description = "Swipe horizontally anywhere to seek forward or backward",
                        checked = settings.horizontalSwipeToSeek,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(horizontalSwipeToSeek = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Swipe up in center for playlist",
                        description = "Swipe upward from center of player to display playlist",
                        checked = settings.swipeUpCenterForPlaylist,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(swipeUpCenterForPlaylist = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSliderRow(
                        title = "Horizontal swipe sensitivity",
                        description = "Maximum seek jump percentage when swiping across the entire screen",
                        value = settings.horizontalSwipeSensitivity,
                        min = 1,
                        max = 100,
                        unit = "%",
                        presets = listOf(5, 10, 15, 20, 25, 50, 100),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(horizontalSwipeSensitivity = it)) }
                }
            }
        }

        GroupedGlassColumn(
            title = "Hold & Speed",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Hold for multi-x speed",
                        description = "Long-press and hold screen to accelerate playback speed",
                        checked = settings.holdMultiSpeed,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(holdMultiSpeed = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Hold speed multiplier",
                        description = "Playback rate applied during long-press hold",
                        value = String.format(java.util.Locale.US, "%.2f", settings.holdSpeedMultiplier),
                        options = listOf(
                            "1.25" to "1.25x",
                            "1.50" to "1.50x",
                            "2.00" to "2.00x",
                            "2.50" to "2.50x",
                            "3.00" to "3.00x",
                            "4.00" to "4.00x"
                        ),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) { onSettingsChange(settings.copy(holdSpeedMultiplier = it.toDoubleOrNull() ?: 2.0)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Dynamic Speed Overlay",
                        description = "Display animated speed indicator badge during long-press",
                        checked = settings.dynamicSpeedOverlay,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(dynamicSpeedOverlay = it)) }
                }
            }
        }

        // Mutual exclusion callbacks between Single Tap and Double Tap
        val onDoubleTapLeftChange: (String) -> Unit = { newVal ->
            var updated = settings.copy(doubleTapLeftAction = newVal)
            if (newVal != "NONE") {
                if (updated.singleTapLeftAction == newVal || updated.singleTapLeftAction != "NONE") {
                    updated = updated.copy(singleTapLeftAction = "NONE")
                }
                if (updated.singleTapCenterAction == newVal) {
                    updated = updated.copy(singleTapCenterAction = "NONE")
                }
                if (updated.singleTapRightAction == newVal) {
                    updated = updated.copy(singleTapRightAction = "NONE")
                }
            }
            onSettingsChange(updated)
        }

        val onDoubleTapCenterChange: (String) -> Unit = { newVal ->
            var updated = settings.copy(doubleTapCenterAction = newVal)
            if (newVal != "NONE") {
                if (updated.singleTapCenterAction == newVal || updated.singleTapCenterAction != "NONE") {
                    updated = updated.copy(singleTapCenterAction = "NONE")
                }
                if (updated.singleTapLeftAction == newVal) {
                    updated = updated.copy(singleTapLeftAction = "NONE")
                }
                if (updated.singleTapRightAction == newVal) {
                    updated = updated.copy(singleTapRightAction = "NONE")
                }
            }
            onSettingsChange(updated)
        }

        val onDoubleTapRightChange: (String) -> Unit = { newVal ->
            var updated = settings.copy(doubleTapRightAction = newVal)
            if (newVal != "NONE") {
                if (updated.singleTapRightAction == newVal || updated.singleTapRightAction != "NONE") {
                    updated = updated.copy(singleTapRightAction = "NONE")
                }
                if (updated.singleTapLeftAction == newVal) {
                    updated = updated.copy(singleTapLeftAction = "NONE")
                }
                if (updated.singleTapCenterAction == newVal) {
                    updated = updated.copy(singleTapCenterAction = "NONE")
                }
            }
            onSettingsChange(updated)
        }

        val onSingleTapLeftChange: (String) -> Unit = { newVal ->
            var updated = settings.copy(singleTapLeftAction = newVal)
            if (newVal != "NONE") {
                if (updated.doubleTapLeftAction == newVal || updated.doubleTapLeftAction != "NONE") {
                    updated = updated.copy(doubleTapLeftAction = "NONE")
                }
                if (updated.doubleTapCenterAction == newVal) {
                    updated = updated.copy(doubleTapCenterAction = "NONE")
                }
                if (updated.doubleTapRightAction == newVal) {
                    updated = updated.copy(doubleTapRightAction = "NONE")
                }
            }
            onSettingsChange(updated)
        }

        val onSingleTapCenterChange: (String) -> Unit = { newVal ->
            var updated = settings.copy(singleTapCenterAction = newVal)
            if (newVal != "NONE") {
                if (updated.doubleTapCenterAction == newVal || updated.doubleTapCenterAction != "NONE") {
                    updated = updated.copy(doubleTapCenterAction = "NONE")
                }
                if (updated.doubleTapLeftAction == newVal) {
                    updated = updated.copy(doubleTapLeftAction = "NONE")
                }
                if (updated.doubleTapRightAction == newVal) {
                    updated = updated.copy(doubleTapRightAction = "NONE")
                }
            }
            onSettingsChange(updated)
        }

        val onSingleTapRightChange: (String) -> Unit = { newVal ->
            var updated = settings.copy(singleTapRightAction = newVal)
            if (newVal != "NONE") {
                if (updated.doubleTapRightAction == newVal || updated.doubleTapRightAction != "NONE") {
                    updated = updated.copy(doubleTapRightAction = "NONE")
                }
                if (updated.doubleTapLeftAction == newVal) {
                    updated = updated.copy(doubleTapLeftAction = "NONE")
                }
                if (updated.doubleTapCenterAction == newVal) {
                    updated = updated.copy(doubleTapCenterAction = "NONE")
                }
            }
            onSettingsChange(updated)
        }

        GroupedGlassColumn(
            title = "Double Tap",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Enable Double Tap",
                        description = "Master toggle for all double tap gestures and shortcut actions",
                        checked = settings.enableDoubleTap,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(enableDoubleTap = it)) }
                }
            }
            segment(visible = settings.enableDoubleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSliderRow(
                        title = "Double tap seek duration",
                        description = "Seconds to seek per double-tap gesture (1s, 5s, 10s, etc.)",
                        value = settings.doubleTapSeekDuration,
                        min = 1,
                        max = 120,
                        unit = "s",
                        presets = listOf(1, 3, 5, 10, 15, 20, 30, 60),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(doubleTapSeekDuration = it)) }
                }
            }
            segment(visible = settings.enableDoubleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSliderRow(
                        title = "Double Tap Seek Area Width",
                        description = "Horizontal width percentage of double-tap trigger zones",
                        value = settings.doubleTapSeekAreaWidth,
                        min = 10,
                        max = 50,
                        unit = "%",
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(doubleTapSeekAreaWidth = it)) }
                }
            }
            segment(visible = settings.enableDoubleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Double tap (left)",
                        description = "Action triggered by double tapping left side of screen",
                        value = settings.doubleTapLeftAction,
                        options = listOf("SEEK_BACK" to "Seek / Back", "PLAY_PAUSE" to "Play / Pause", "NONE" to "None"),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor,
                        onChange = onDoubleTapLeftChange
                    )
                }
            }
            segment(visible = settings.enableDoubleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Double tap (center)",
                        description = "Action triggered by double tapping center of screen",
                        value = settings.doubleTapCenterAction,
                        options = listOf("PLAY_PAUSE" to "Play / Pause", "SEEK_BACK" to "Seek / Back", "SEEK_FORWARD" to "Seek / Forward", "NONE" to "None"),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor,
                        onChange = onDoubleTapCenterChange
                    )
                }
            }
            segment(visible = settings.enableDoubleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Double tap (right)",
                        description = "Action triggered by double tapping right side of screen",
                        value = settings.doubleTapRightAction,
                        options = listOf("SEEK_FORWARD" to "Seek / Forward", "PLAY_PAUSE" to "Play / Pause", "NONE" to "None"),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor,
                        onChange = onDoubleTapRightChange
                    )
                }
            }
        }

        GroupedGlassColumn(
            title = "Single Tap",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Enable Single Tap",
                        description = "Master toggle for single tap zone gestures and shortcut actions",
                        checked = settings.enableSingleTap,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { enabled ->
                        onSettingsChange(
                            settings.copy(
                                enableSingleTap = enabled,
                                singleTapLeftAction = "NONE",
                                singleTapCenterAction = "NONE",
                                singleTapRightAction = "NONE"
                            )
                        )
                    }
                }
            }
            segment(visible = settings.enableSingleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSliderRow(
                        title = "Single tap seek duration",
                        description = "Seconds to seek per single-tap gesture (1s, 5s, 10s, etc.)",
                        value = settings.singleTapSeekDuration,
                        min = 1,
                        max = 120,
                        unit = "s",
                        presets = listOf(1, 3, 5, 10, 15, 20, 30, 60),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(singleTapSeekDuration = it)) }
                }
            }
            segment(visible = settings.enableSingleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSliderRow(
                        title = "Single Tap Seek Area Width",
                        description = "Horizontal width percentage of single-tap trigger zones",
                        value = settings.singleTapSeekAreaWidth,
                        min = 10,
                        max = 50,
                        unit = "%",
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(singleTapSeekAreaWidth = it)) }
                }
            }
            segment(visible = settings.enableSingleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Single tap (left)",
                        description = "Action triggered by single tapping left side of screen",
                        value = settings.singleTapLeftAction,
                        options = listOf("SEEK_BACK" to "Seek / Back", "PLAY_PAUSE" to "Play / Pause", "NONE" to "None"),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor,
                        onChange = onSingleTapLeftChange
                    )
                }
            }
            segment(visible = settings.enableSingleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Single tap (center)",
                        description = "Action triggered by single tapping center of screen",
                        value = settings.singleTapCenterAction,
                        options = listOf("PLAY_PAUSE" to "Play / Pause", "SEEK_BACK" to "Seek / Back", "SEEK_FORWARD" to "Seek / Forward", "NONE" to "None"),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor,
                        onChange = onSingleTapCenterChange
                    )
                }
            }
            segment(visible = settings.enableSingleTap) { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Single tap (right)",
                        description = "Action triggered by single tapping right side of screen",
                        value = settings.singleTapRightAction,
                        options = listOf("SEEK_FORWARD" to "Seek / Forward", "PLAY_PAUSE" to "Play / Pause", "NONE" to "None"),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor,
                        onChange = onSingleTapRightChange
                    )
                }
            }
        }

        GroupedGlassColumn(
            title = "Subtitle Gestures",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Hold and drag moves subtitles",
                        description = "Long press on subtitle text and drag to reposition on screen",
                        checked = settings.holdDragMovesSubtitles,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(holdDragMovesSubtitles = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Swipe on subtitle jumps between subtitles",
                        description = "Touch the subtitle area and swipe left for the previous subtitle or right for the next one; swiping elsewhere still seeks the video",
                        checked = settings.swipeOnSubtitleSeeksCues,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(swipeOnSubtitleSeeksCues = it)) }
                }
            }
        }

        GroupedGlassColumn(
            title = "Media controls",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Previous",
                        description = "Enable gesture or media button for previous item",
                        checked = settings.mediaPreviousControl,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(mediaPreviousControl = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Play/Pause",
                        description = "Enable gesture or media button for toggle play/pause",
                        checked = settings.mediaPlayPauseControl,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(mediaPlayPauseControl = it)) }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Next",
                        description = "Enable gesture or media button for next item",
                        checked = settings.mediaNextControl,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) { onSettingsChange(settings.copy(mediaNextControl = it)) }
                }
            }
        }
    }
}
