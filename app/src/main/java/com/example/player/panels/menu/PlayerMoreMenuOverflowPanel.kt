package com.example.ui.components

/**
 * Video player 3-dot overflow menu panel and shared menu action row.
 * Feature: Player More Menu. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.isAppInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.screens.AspectRatioMode
import com.example.ui.screens.DecoderMode
import com.example.ui.screens.PlayerRepeatMode
import com.example.ui.state.GestureSensitivityMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 4. 3-DOT OVERFLOW MENU PANEL
 */
@Composable
fun MoreMenuSelectionPanel(
    playbackSpeed: Double,
    onOpenSpeedDialog: () -> Unit,
    onOpenVideoZoomDialog: () -> Unit = {},
    onOpenVideoEqDialog: () -> Unit,
    onOpenAbLoopDialog: () -> Unit,
    aspectRatioMode: AspectRatioMode,
    onAspectRatioChange: (AspectRatioMode) -> Unit,
    decoderMode: DecoderMode,
    onDecoderModeChange: (DecoderMode) -> Unit,
    isAudioOnly: Boolean,
    onAudioOnlyChange: (Boolean) -> Unit,
    repeatMode: PlayerRepeatMode,
    onRepeatModeChange: (PlayerRepeatMode) -> Unit,
    isShuffle: Boolean,
    onShuffleChange: (Boolean) -> Unit,
    gestureSensitivityMode: GestureSensitivityMode = GestureSensitivityMode.EXPONENTIAL,
    onGestureSensitivityModeChange: (GestureSensitivityMode) -> Unit = {},
    onTakeScreenshot: () -> Unit,
    onTogglePiP: () -> Unit,
    onToggleOrientation: () -> Unit,
    onOpenPlayerLayoutDialog: (() -> Unit)? = null,
    onOpenVideoQualityDialog: (() -> Unit)? = null,
    selectedOnlineQuality: String? = null,
    onOpenAudioDelay: (() -> Unit)? = null,
    onOpenEqualizer: (() -> Unit)? = null,
    onOpenSleepTimer: (() -> Unit)? = null,
    onOpenMediaInfo: (() -> Unit)? = null,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onDismissRequest: () -> Unit
) {
    val sleepTimerActive by com.example.util.SleepTimerManager.isActive.collectAsState()
    val sleepTimerRemainingMs by com.example.util.SleepTimerManager.remainingMs.collectAsState()
    PlayerGlassModalSheet(
        panelKey = "more_menu",
        isLandscape = isLandscape,
        heightFraction = 0.65f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "Playback Menu",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NormalItemColor
            )
        }
    ) {
        val menuEntries = buildList {
            data class MoreMenuEntry(
                val icon: ImageVector? = null,
                val iconRes: Int? = null,
                val title: String,
                val subtitle: String,
                val badgeValue: String?,
                val isActive: Boolean = false,
                val onClick: () -> Unit
            )
            if (onOpenPlayerLayoutDialog != null) {
                add(MoreMenuEntry(
                    icon = Icons.Outlined.DashboardCustomize,
                    title = "Player Layout",
                    subtitle = "Seekbar style & custom layout",
                    badgeValue = null,
                    onClick = { onOpenPlayerLayoutDialog() }
                ))
            }
            if (onOpenVideoQualityDialog != null) {
                add(MoreMenuEntry(
                    icon = Icons.Outlined.HighQuality,
                    title = "Video Quality",
                    subtitle = "Stream resolution: ${selectedOnlineQuality ?: "Auto"}",
                    badgeValue = (selectedOnlineQuality ?: "Auto").substringBefore(" ("),
                    onClick = { onOpenVideoQualityDialog() }
                ))
            }
            if (onOpenAudioDelay != null) {
                add(MoreMenuEntry(
                    icon = Icons.Outlined.Timelapse,
                    title = "Audio delay",
                    subtitle = "Audio synchronization & delay offset",
                    badgeValue = null,
                    onClick = { onOpenAudioDelay() }
                ))
            }
            if (onOpenEqualizer != null) {
                add(MoreMenuEntry(
                    iconRes = com.example.R.drawable.viaura_equalizer,
                    title = "Equalizer",
                    subtitle = "5-band audio equalizer & volume boost",
                    badgeValue = null,
                    onClick = { onOpenEqualizer() }
                ))
            }
            add(MoreMenuEntry(
                icon = Icons.Outlined.Speed,
                title = "Playback Speed",
                subtitle = "Current: ${playbackSpeed}x",
                badgeValue = "${playbackSpeed}x",
                onClick = { onOpenSpeedDialog() }
            ))
            add(MoreMenuEntry(
                icon = Icons.Outlined.ZoomIn,
                title = "Video Zoom",
                subtitle = "Scale and pan video frame",
                badgeValue = null,
                onClick = { onOpenVideoZoomDialog() }
            ))
            add(MoreMenuEntry(
                iconRes = com.example.R.drawable.viaura_video_setting,
                title = "Video Setting",
                subtitle = "Filters, Color Presets & Video Adjustments",
                badgeValue = null,
                onClick = { onOpenVideoEqDialog() }
            ))
            add(MoreMenuEntry(
                icon = Icons.Outlined.Repeat,
                title = "A-B Repeat Loop",
                subtitle = "Repeat selected section",
                badgeValue = null,
                onClick = { onOpenAbLoopDialog() }
            ))
            val nextRatio = aspectRatioMode.next()
            add(MoreMenuEntry(
                iconRes = nextRatio.iconRes,
                title = "Display Mode",
                subtitle = "Mode: ${aspectRatioMode.label}",
                badgeValue = aspectRatioMode.label,
                onClick = { onAspectRatioChange(nextRatio) }
            ))
            val nextDec = when (decoderMode) {
                DecoderMode.AUTO -> DecoderMode.HW_PLUS
                DecoderMode.HW_PLUS -> DecoderMode.HW
                DecoderMode.HW -> DecoderMode.SW
                DecoderMode.SW -> DecoderMode.AUTO
            }
            add(MoreMenuEntry(
                icon = Icons.Outlined.Memory,
                title = "Hardware Decoder",
                subtitle = if (decoderMode == DecoderMode.AUTO) "Smart Auto Playback: best decoder per video" else "Engine: ${decoderMode.label}",
                badgeValue = decoderMode.label,
                onClick = { onDecoderModeChange(nextDec) }
            ))
            add(MoreMenuEntry(
                icon = Icons.Outlined.Headphones,
                title = "Audio-Only Mode",
                subtitle = if (isAudioOnly) "Active (Screen savings)" else "Play audio with screen off",
                badgeValue = if (isAudioOnly) "ON" else "OFF",
                isActive = isAudioOnly,
                onClick = { onAudioOnlyChange(!isAudioOnly) }
            ))
            val (nextRepeat, repeatLabel) = when (repeatMode) {
                PlayerRepeatMode.OFF -> PlayerRepeatMode.ALL to "All"
                PlayerRepeatMode.ALL -> PlayerRepeatMode.ONE to "One"
                PlayerRepeatMode.ONE -> PlayerRepeatMode.OFF to "Off"
            }
            val repeatIcon = if (repeatMode == PlayerRepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat
            add(MoreMenuEntry(
                icon = repeatIcon,
                title = "Repeat Mode",
                subtitle = "Repeat: $repeatLabel",
                badgeValue = repeatLabel,
                isActive = repeatMode != PlayerRepeatMode.OFF,
                onClick = { onRepeatModeChange(nextRepeat) }
            ))
            add(MoreMenuEntry(
                icon = Icons.Outlined.Shuffle,
                title = "Shuffle Playback",
                subtitle = if (isShuffle) "Random order enabled" else "Sequential order",
                badgeValue = if (isShuffle) "ON" else "OFF",
                isActive = isShuffle,
                onClick = { onShuffleChange(!isShuffle) }
            ))
            val nextMode = if (gestureSensitivityMode == GestureSensitivityMode.EXPONENTIAL) GestureSensitivityMode.LINEAR else GestureSensitivityMode.EXPONENTIAL
            val gestureIcon = if (gestureSensitivityMode == GestureSensitivityMode.EXPONENTIAL) Icons.Outlined.Speed else Icons.Outlined.Tune
            add(MoreMenuEntry(
                icon = gestureIcon,
                title = "Gesture Scaling",
                subtitle = if (gestureSensitivityMode == GestureSensitivityMode.EXPONENTIAL) "Exponential (Perceptual curve)" else "Linear (1:1 Uniform steps)",
                badgeValue = gestureSensitivityMode.shortLabel,
                isActive = gestureSensitivityMode == GestureSensitivityMode.EXPONENTIAL,
                onClick = { onGestureSensitivityModeChange(nextMode) }
            ))
            add(MoreMenuEntry(
                icon = Icons.Outlined.PhotoCamera,
                title = "Take Screenshot",
                subtitle = "Save current video frame to gallery",
                badgeValue = null,
                onClick = {
                    onDismissRequest()
                    onTakeScreenshot()
                }
            ))
            add(MoreMenuEntry(
                icon = Icons.Outlined.PictureInPictureAlt,
                title = "Picture-in-Picture",
                subtitle = "Continue playing in floating mini window",
                badgeValue = null,
                onClick = {
                    onDismissRequest()
                    onTogglePiP()
                }
            ))
            add(MoreMenuEntry(
                icon = Icons.Outlined.ScreenRotation,
                title = "Rotate Screen",
                subtitle = if (isLandscape) "Switch to Portrait" else "Switch to Landscape",
                badgeValue = null,
                onClick = {
                    onDismissRequest()
                    onToggleOrientation()
                }
            ))
            if (onOpenSleepTimer != null) {
                add(MoreMenuEntry(
                    iconRes = com.example.R.drawable.viaura_sleep,
                    title = "Sleep timer",
                    subtitle = if (sleepTimerActive) "Closes in ${com.example.util.SleepTimerManager.formatCountdown(sleepTimerRemainingMs)}" else "Stop playback & close the app after a set time",
                    badgeValue = if (sleepTimerActive) com.example.util.SleepTimerManager.formatCountdown(sleepTimerRemainingMs) else null,
                    isActive = sleepTimerActive,
                    onClick = { onOpenSleepTimer() }
                ))
            }
            if (onOpenMediaInfo != null) {
                add(MoreMenuEntry(
                    icon = Icons.Outlined.Info,
                    title = "Information",
                    subtitle = "Media details, codec & stream info",
                    badgeValue = null,
                    onClick = { onOpenMediaInfo() }
                ))
            }
        }
        val expressive = com.example.ui.components.LocalMaterial3Expressive.current
        LazyColumn(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 4.dp)),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            itemsIndexed(menuEntries) { idx, entry ->
                MenuActionItem(
                    icon = entry.icon,
                    iconRes = entry.iconRes,
                    title = entry.title,
                    subtitle = if (expressive) entry.subtitle else "",
                    badgeValue = entry.badgeValue,
                    isActive = entry.isActive,
                    segmentPosition = segmentPositionFor(idx, menuEntries.size),
                    onClick = entry.onClick
                )
            }
        }
    }
}

@Composable
internal fun MenuActionItem(
    icon: ImageVector? = null,
    iconRes: Int? = null,
    title: String,
    subtitle: String,
    badgeValue: String?,
    isActive: Boolean = false,
    segmentPosition: SegmentPosition = SegmentPosition.Single,
    onClick: () -> Unit
) {
    val expressive = com.example.ui.components.LocalMaterial3Expressive.current
    val rowShape = rememberSegmentShape(segmentPosition, outer = 22.dp, inner = 6.dp, originalCorner = 12.dp)
    val isDarkSheet = LocalSheetIsLowGlassOpacity.current || isAppInDarkTheme()
    val unselectedBg = if (!expressive) {
        Color.Transparent
    } else if (LocalLiquidGlass.current) {
        Color.White.copy(alpha = if (isDarkSheet) 0.08f else 0.34f)
    } else {
        SheetButtonBgColor.copy(alpha = 0.65f)
    }
    val badgeBg = if (isActive) {
        ActiveHighlightColor.copy(alpha = 0.20f)
    } else if (isDarkSheet) {
        Color.White.copy(alpha = 0.11f)
    } else {
        Neutral.E2E8F0.copy(alpha = 0.72f)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(if (isActive) ActiveItemBg else unselectedBg)
            .cardBounceClick(scaleDown = 0.98f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (expressive) 10.dp else 11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (iconRes != null || icon != null) {
                    if (!expressive) {
                        if (iconRes != null) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(iconRes),
                                contentDescription = null,
                                tint = if (isActive) ActiveHighlightColor else Neutral.S475569,
                                modifier = Modifier.size(20.dp)
                            )
                        } else if (icon != null) {
                            StyledIcon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isActive) ActiveHighlightColor else Neutral.S475569,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(com.example.ui.components.expressiveIconShape())
                                .background(badgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            if (iconRes != null) {
                                Icon(
                                    painter = androidx.compose.ui.res.painterResource(iconRes),
                                    contentDescription = null,
                                    tint = if (isActive) ActiveHighlightColor else Neutral.S475569,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else if (icon != null) {
                                StyledIcon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (isActive) ActiveHighlightColor else Neutral.S475569,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = title,
                        color = if (isActive) ActiveHighlightColor else NormalItemColor,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = SecondaryTextColor,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!badgeValue.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = badgeValue,
                    color = if (isActive) ActiveHighlightColor else SecondaryTextColor,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }
    }
}
