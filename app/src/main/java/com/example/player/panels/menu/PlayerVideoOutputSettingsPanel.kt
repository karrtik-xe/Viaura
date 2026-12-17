package com.example.ui.components

/**
 * Video settings panel (filter presets, Anime4K, tone mapping, smooth motion, deinterlace, HDR).
 * Feature: Video Output & Filters. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.theme.AccentGradient
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import com.example.player.Anime4kMode
import com.example.player.VideoFilterPreset
import com.example.player.ManualVideoAdjustments
import com.example.player.XeQualityProfile
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 6. VIDEO SETTING (FILTER PRESETS & MANUAL VIDEO ADJUSTMENT) PANEL
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoSettingSelectionPanel(
    selectedPreset: VideoFilterPreset,
    onSelectPreset: (VideoFilterPreset) -> Unit,
    manualAdjustments: ManualVideoAdjustments,
    onManualAdjustmentsChange: (ManualVideoAdjustments) -> Unit,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onOpenManualAdjustments: () -> Unit,
    playerSettings: com.example.ui.state.PlayerSettings = com.example.ui.state.PlayerSettings(),
    onPlayerSettingsChange: (com.example.ui.state.PlayerSettings) -> Unit = {},
    toneMappingControlAvailable: Boolean = false,
    smoothMotionActive: Boolean = false,
    onDismissRequest: () -> Unit
) {
    PlayerGlassModalSheet(
        panelKey = "video_setting_filter",
        isLandscape = isLandscape,
        heightFraction = 0.7f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "Video Setting",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = NormalItemColor
            )
        },
        headerEndContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Reset to None & 0 adjustments
                if (selectedPreset != VideoFilterPreset.NONE || !manualAdjustments.isNeutral()) {
                    Text(
                        text = "Reset",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = ActiveHighlightColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .cardBounceClick(scaleDown = 0.90f) {
                                onSelectPreset(VideoFilterPreset.NONE)
                                onManualAdjustmentsChange(ManualVideoAdjustments())
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Palette Icon Button -> Opens Manual Video Adjustments (closes Filter UI)
                IconButton(
                    onClick = {
                        onOpenManualAdjustments()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Palette,
                        contentDescription = "Manual Video Adjustments",
                        tint = if (!manualAdjustments.isNeutral()) ActiveHighlightColor else NormalItemColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            val presets = remember { VideoFilterPreset.entries }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                presets.forEach { preset ->
                    val isSelected = preset == selectedPreset
                    val isLowGlass = LocalSheetIsLowGlassOpacity.current
                    Box(
                        modifier = Modifier
                            .wrapContentWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) {
                                    AccentGradient
                                } else if (isLowGlass) {
                                    SolidColor(Color(0x22FFFFFF))
                                } else {
                                    SolidColor(sheetWhite(Neutral.F1F5F9))
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) {
                                    Color(0x40FFFFFF)
                                } else if (isLowGlass) {
                                    Color(0x30FFFFFF)
                                } else {
                                    Neutral.CBD5E1
                                },
                                shape = RoundedCornerShape(14.dp)
                            )
                            .cardBounceClick(scaleDown = 0.93f) {
                                onSelectPreset(preset)
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = preset.displayName,
                            fontSize = 13.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) Color.White else (if (isLowGlass) NormalItemColor else SheetChipTextColor),
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }
            Anime4kQualitySection(
                selectedModeId = manualAdjustments.anime4k,
                onSelectMode = { mode ->
                    onManualAdjustmentsChange(manualAdjustments.copy(anime4k = mode.id))
                }
            )
            XeQualityProfilesSection(
                manualAdjustments = manualAdjustments,
                playerSettings = playerSettings,
                onApplyProfile = { profile ->
                    onPlayerSettingsChange(
                        playerSettings.copy(
                            hdrToneMapping = profile.hdrToneMapping,
                            smoothMotion = profile.smoothMotion
                        )
                    )
                    onManualAdjustmentsChange(
                        manualAdjustments.copy(
                            anime4k = profile.anime4k,
                            deband = profile.deband,
                            sharpness = profile.sharpness,
                            denoise = profile.denoise
                        )
                    )
                }
            )
            VideoOutputOptionsSection(
                settings = playerSettings,
                onChange = onPlayerSettingsChange,
                toneMappingControlAvailable = toneMappingControlAvailable,
                smoothMotionActive = smoothMotionActive
            )
        }
    }
}

/** One row of option chips (same chip look as the filter presets). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OutputOptionChips(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val expressive = com.example.ui.components.LocalMaterial3Expressive.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (expressive) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (expressive) 6.dp else 8.dp)
    ) {
        options.forEachIndexed { idx, (value, label) ->
            val isSelected = value == selected
            val chipShape = if (expressive) {
                rememberAnimatedConnectedTabShape(
                    index = idx,
                    count = options.size,
                    isSelected = isSelected,
                    outer = 20.dp,
                    unselectedInner = 6.dp,
                    selectedInner = 12.dp
                )
            } else {
                RoundedCornerShape(12.dp)
            }
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(chipShape)
                    .background(if (isSelected) AccentGradient else SolidColor(SheetButtonBgColor))
                    .border(1.dp, if (isSelected) Color(if (expressive) 0x45FFFFFF else 0x40FFFFFF) else SheetButtonBorderColor, chipShape)
                    .cardBounceClick(scaleDown = 0.93f) { onSelect(value) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isSelected) Color.White else SheetButtonTextColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun OutputSwitchRow(title: String, note: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val rowShape = RoundedCornerShape(if (com.example.ui.components.LocalMaterial3Expressive.current) 20.dp else 12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(SheetButtonBgColor)
            .border(1.dp, SheetButtonBorderColor, rowShape)
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).graphicsLayer { alpha = if (enabled) 1f else 0.5f }) {
            Text(text = title, color = SheetButtonTextColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(text = note, color = Neutral.S475569, fontSize = 12.sp)
        }
        ViauraSwitch(
            checked = checked && enabled,
            onCheckedChange = { if (enabled) onChange(it) },
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ActiveHighlightColor)
        )
    }
}

@Composable
private fun Anime4kQualitySection(
    selectedModeId: String,
    onSelectMode: (Anime4kMode) -> Unit
) {
    val activeMode = remember(selectedModeId) { Anime4kMode.fromId(selectedModeId) }
    val options = remember {
        Anime4kMode.entries.map { it.id to it.label }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Anime4K Quality",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = NormalItemColor
            )
            Text(
                text = activeMode.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (activeMode != Anime4kMode.OFF) ActiveHighlightColor else Neutral.S475569
            )
        }
        Text(
            text = activeMode.description,
            fontSize = 12.sp,
            color = Neutral.S475569
        )
        OutputOptionChips(
            options = options,
            selected = activeMode.id,
            onSelect = { id -> onSelectMode(Anime4kMode.fromId(id)) }
        )
    }
}

/**
 * One-tap Quality Profiles combining Anime4K, Deband, Sharpen, Denoise, HDR tone-mapping, and Smooth Motion.
 */
@Composable
private fun XeQualityProfilesSection(
    manualAdjustments: ManualVideoAdjustments,
    playerSettings: com.example.ui.state.PlayerSettings,
    onApplyProfile: (XeQualityProfile) -> Unit
) {
    val activeProfile = remember(
        manualAdjustments.anime4k,
        manualAdjustments.deband,
        manualAdjustments.sharpness,
        manualAdjustments.denoise,
        playerSettings.hdrToneMapping,
        playerSettings.smoothMotion
    ) {
        XeQualityProfile.detectActive(
            anime4k = manualAdjustments.anime4k,
            deband = manualAdjustments.deband,
            sharpness = manualAdjustments.sharpness,
            denoise = manualAdjustments.denoise,
            hdrToneMapping = playerSettings.hdrToneMapping,
            smoothMotion = playerSettings.smoothMotion
        )
    }
    val options = remember { XeQualityProfile.entries.map { it.id to it.label } }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Xe Quality Profile",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = NormalItemColor
            )
            Text(
                text = activeProfile?.label ?: "Custom",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (activeProfile != null) ActiveHighlightColor else Neutral.S475569
            )
        }
        Text(
            text = activeProfile?.description ?: "Custom GPU shader and output tuning",
            fontSize = 12.sp,
            color = Neutral.S475569
        )
        OutputOptionChips(
            options = options,
            selected = activeProfile?.id ?: "",
            onSelect = { id ->
                XeQualityProfile.entries.firstOrNull { it.id == id }?.let(onApplyProfile)
            }
        )
    }
}

/**
 * Player > Video setting: HDR tone-mapping, deinterlace, smooth motion, and auto frame rate.
 */
@Composable
private fun VideoOutputOptionsSection(
    settings: com.example.ui.state.PlayerSettings,
    onChange: (com.example.ui.state.PlayerSettings) -> Unit,
    toneMappingControlAvailable: Boolean,
    smoothMotionActive: Boolean
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val caps = remember { detectVideoOutputCapabilities(context) }
    val weakPhone = remember { isWeakDeviceForSmoothMotion(context) }
    val toneOptions = remember {
        listOf(
            "AUTO" to "Auto",
            "BT2390" to "BT.2390",
            "MOBIUS" to "Mobius",
            "HABLE" to "Hable",
            "OFF" to "Off"
        )
    }
    val deinterlaceOptions = remember {
        listOf(
            "AUTO" to "Auto",
            "ON" to "On",
            "OFF" to "Off"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (toneMappingControlAvailable) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "HDR / Dolby Vision tone-mapping",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = NormalItemColor
                )
                Text(
                    text = if (caps.displayHdr) {
                        "Auto plays HDR as it is on this HDR screen."
                    } else {
                        "Auto tone-maps HDR so it is not dull or dark on this screen."
                    },
                    fontSize = 12.sp,
                    color = Neutral.S475569
                )
                OutputOptionChips(
                    options = toneOptions,
                    selected = settings.hdrToneMapping.uppercase(),
                    onSelect = { onChange(settings.copy(hdrToneMapping = it)) }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Deinterlace",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = NormalItemColor
            )
            OutputOptionChips(
                options = deinterlaceOptions,
                selected = settings.deinterlaceMode.uppercase(),
                onSelect = { onChange(settings.copy(deinterlaceMode = it)) }
            )
        }

        val smoothNote = when {
            weakPhone -> "Not available on this phone"
            settings.smoothMotion && smoothMotionActive -> "Active — GPU frame blending smooths motion to display refresh rate"
            settings.smoothMotion -> "Uses more battery and GPU. Off for this video (4K / heavy / dropping frames)"
            else -> "Uses more battery and GPU. Turns itself off for 4K and heavy videos"
        }
        OutputSwitchRow(
            title = "Smooth motion",
            note = smoothNote,
            checked = settings.smoothMotion && !weakPhone,
            enabled = !weakPhone,
            onChange = { onChange(settings.copy(smoothMotion = it)) }
        )

        if (caps.multipleRefreshRates) {
            OutputSwitchRow(
                title = "Auto frame rate",
                note = "Matches the screen refresh rate to the video (24 / 25 / 30 / 60 fps) to reduce judder",
                checked = settings.autoFrameRate,
                enabled = true,
                onChange = { onChange(settings.copy(autoFrameRate = it)) }
            )
        }
    }
}
