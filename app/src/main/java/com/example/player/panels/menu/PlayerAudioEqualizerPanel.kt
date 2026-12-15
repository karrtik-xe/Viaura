package com.example.ui.components

/**
 * 5-band audio equalizer, presets, channel mode, normalization, DRC, night mode, and volume boost panel.
 * Feature: Audio Equalizer. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.isAppInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.example.ui.theme.AccentGradient
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.Icons
import com.example.player.EqualizerPreset
import kotlin.math.roundToInt
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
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
 * 6D. AUDIO EQUALIZER PANEL
 * Real-time 5-band audio equalizer (-12 dB to +12 dB) and Volume Boost (0 to +10 dB).
 * Anchors on the right side in landscape and bottom in portrait (matching Audio Delay / Subtitle Delay panel style).
 */
@Composable
fun AudioEqualizerPanel(
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    equalizerEnabled: Boolean,
    onToggleEqualizer: (Boolean) -> Unit,
    eq60Hz: Float,
    onEq60HzChange: (Float) -> Unit,
    eq230Hz: Float,
    onEq230HzChange: (Float) -> Unit,
    eq910Hz: Float,
    onEq910HzChange: (Float) -> Unit,
    eq3600Hz: Float,
    onEq3600HzChange: (Float) -> Unit,
    eq14000Hz: Float,
    onEq14000HzChange: (Float) -> Unit,
    volumeBoostDb: Float,
    onVolumeBoostDbChange: (Float) -> Unit,
    audioVolumeLimitPercent: Int? = null,
    onAudioVolumeLimitChange: ((Int) -> Unit)? = null,
    currentPreset: String,
    onSelectPreset: (EqualizerPreset) -> Unit,
    onReset: () -> Unit,
    onShowNotification: (String) -> Unit = {},
    /** Audio player: full-width bottom sheet in every orientation (landscape opens like portrait). */
    fullScreenPortrait: Boolean = false,
    /** Audio player: same side panel as the video player (portrait + landscape), hosted in its own dialog window. */
    audioPlayerSide: Boolean = false,
    /** Audio passthrough is on: the equalizer and volume boost cannot work, a short note says so. */
    passthroughNote: Boolean = false,
    onDismissRequest: () -> Unit
) {
    val actualLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val appGlass = fullScreenPortrait || audioPlayerSide
    val context = androidx.compose.ui.platform.LocalContext.current
    val eqStoreVersion by com.example.player.CustomEqStore.version.collectAsState()
    val customPresets = remember(eqStoreVersion) { com.example.player.CustomEqStore.getCustomPresets(context) }
    val savedEq = remember { com.example.player.CustomEqStore.loadState(context) }
    var use10Band by remember { mutableStateOf(savedEq.use10Band) }
    val bands10 = remember {
        androidx.compose.runtime.mutableStateListOf<Float>().apply {
            val init = if (savedEq.gains10.size == 10) savedEq.gains10 else com.example.player.CustomEqStore.upsample5To10(listOf(eq60Hz, eq230Hz, eq910Hz, eq3600Hz, eq14000Hz))
            addAll(init)
        }
    }
    var showSavePresetRow by remember { mutableStateOf(false) }
    var newPresetName by remember { mutableStateOf("") }
    var activeCustomId by remember { mutableStateOf<String?>(savedEq.presetId.takeIf { it.startsWith("custom_") }) }
    // Audio player: portrait = full-width bottom sheet (no empty strip on the left); landscape keeps the side panel.
    val fullWidthSheet = fullScreenPortrait || (audioPlayerSide && !actualLandscape)
    // Dark sheet (dark app theme OR very transparent glass): the sheet text is light, so fields,
    // +/- buttons and separators must use the dark-glass surfaces, not the light ones. This is
    // read from the app theme directly because this code runs OUTSIDE the sheet's own
    // CompositionLocalProvider, where LocalSheetNormalTextColor is still its light-mode default.
    val isLowGlassOpacity = (glassBlurTransparency < 25f && !appGlass) || isAppInDarkTheme()

    PlayerGlassModalSheet(
        panelKey = if (fullScreenPortrait && actualLandscape) "audio_equalizer_full_land"
            else if (fullWidthSheet) "audio_equalizer_full_portrait" else "audio_equalizer",
        isLandscape = if (fullWidthSheet) false else isLandscape,
        openOnRightSide = !fullWidthSheet,
        fullWidth = fullWidthSheet,
        heightFraction = if (fullScreenPortrait && actualLandscape) 0.95f else if (fullWidthSheet) 0.72f else if (isLandscape) 0.92f else 0.72f,
        glassBlurTransparency = glassBlurTransparency,
        appPanelGlass = appGlass,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "EQUALIZER",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = if (isLowGlassOpacity) Neutral.F8FAFC else Neutral.D1E293B
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (use10Band) AccentGradient else if (isLowGlassOpacity) SolidColor(Color(0x1FFFFFFF)) else SolidColor(sheetWhite(Neutral.F1F5F9)))
                        .border(1.dp, if (use10Band) Color.Transparent else if (isLowGlassOpacity) Color(0x33FFFFFF) else Neutral.CBD5E1, RoundedCornerShape(50))
                        .clickable {
                            use10Band = !use10Band
                            if (use10Band) {
                                val up = com.example.player.CustomEqStore.upsample5To10(listOf(eq60Hz, eq230Hz, eq910Hz, eq3600Hz, eq14000Hz))
                                for (i in 0 until 10) bands10[i] = up[i]
                                if (audioPlayerSide) {
                                    com.example.player.AudioPlaybackManager.updateEqualizer10(equalizerEnabled, bands10.toList(), volumeBoostDb)
                                }
                            } else {
                                val d5 = com.example.player.CustomEqStore.downsample10To5(bands10.toList())
                                onEq60HzChange(d5[0]); onEq230HzChange(d5[1]); onEq910HzChange(d5[2]); onEq3600HzChange(d5[3]); onEq14000HzChange(d5[4])
                            }
                            if (audioPlayerSide) {
                                com.example.player.CustomEqStore.saveState(
                                    context,
                                    com.example.player.SavedEqState(
                                        enabled = equalizerEnabled,
                                        presetId = activeCustomId ?: currentPreset,
                                        use10Band = use10Band,
                                        gains5 = listOf(eq60Hz, eq230Hz, eq910Hz, eq3600Hz, eq14000Hz),
                                        gains10 = bands10.toList(),
                                        volumeBoostDb = volumeBoostDb
                                    )
                                )
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (use10Band) "10-Band" else "5-Band",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (use10Band) Color.White else if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B
                    )
                }
            }
        },
        headerEndContent = {
            ViauraSwitch(
                checked = equalizerEnabled,
                onCheckedChange = { isChecked ->
                    onToggleEqualizer(isChecked)
                    onShowNotification(if (isChecked) "Equalizer Enabled" else "Equalizer Disabled")
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = if (isLowGlassOpacity) Color(0xFF818CF8) else Neutral.S475569,
                    uncheckedThumbColor = Neutral.S94A3B8,
                    uncheckedTrackColor = if (isLowGlassOpacity) Neutral.D1E293B else Neutral.E2E8F0
                )
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (passthroughNote) {
                Text(
                    text = "Audio passthrough is on: equalizer and volume boost do not work.",
                    color = Neutral.S475569,
                    fontSize = 12.sp
                )
            }
            // 1. Presets Chip Row (Horizontally Scrollable Pill Chips: + Save, Custom Presets, Built-in Presets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (equalizerEnabled) 1f else 0.45f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(if (LocalMaterial3Expressive.current) 3.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isLowGlassOpacity) Color(0x22FFFFFF) else sheetWhite(Neutral.F1F5F9))
                        .border(1.dp, ActiveHighlightColor.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .clickable(enabled = equalizerEnabled) { showSavePresetRow = !showSavePresetRow }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ Save", color = ActiveHighlightColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                customPresets.forEach { cp ->
                    val isSel = activeCustomId == cp.id
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isSel) AccentGradient
                                else if (isLowGlassOpacity) SolidColor(Color(0x1AFFFFFF)) else SolidColor(sheetWhite(Neutral.F1F5F9))
                            )
                            .border(1.dp, if (isSel) Color(0x40FFFFFF) else if (isLowGlassOpacity) Color(0x33FFFFFF) else Neutral.CBD5E1, RoundedCornerShape(50))
                            .clickable(enabled = equalizerEnabled) {
                                activeCustomId = cp.id
                                use10Band = cp.use10Band
                                onEq60HzChange(cp.gains5.getOrElse(0) { 0f })
                                onEq230HzChange(cp.gains5.getOrElse(1) { 0f })
                                onEq910HzChange(cp.gains5.getOrElse(2) { 0f })
                                onEq3600HzChange(cp.gains5.getOrElse(3) { 0f })
                                onEq14000HzChange(cp.gains5.getOrElse(4) { 0f })
                                for (i in 0 until 10) bands10[i] = cp.gains10.getOrElse(i) { 0f }
                                if (audioPlayerSide) {
                                    if (cp.use10Band) {
                                        com.example.player.AudioPlaybackManager.updateEqualizer10(equalizerEnabled, bands10.toList(), volumeBoostDb)
                                    }
                                    com.example.player.CustomEqStore.saveState(
                                        context,
                                        com.example.player.SavedEqState(equalizerEnabled, cp.id, cp.use10Band, cp.gains5, cp.gains10, volumeBoostDb)
                                    )
                                }
                                onShowNotification("Custom Preset: ${cp.name}")
                            }
                            .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = cp.name,
                            color = if (isSel) Color.White else if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B,
                            fontSize = 13.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Delete preset",
                            tint = if (isSel) Color.White else if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B,
                            modifier = Modifier
                                .size(15.dp)
                                .clickable {
                                    com.example.player.CustomEqStore.deleteCustomPreset(context, cp.id)
                                    if (activeCustomId == cp.id) activeCustomId = null
                                }
                        )
                    }
                }

                EqualizerPreset.entries.forEachIndexed { presetIndex, preset ->
                    val presetShape = presetChipShape(presetIndex, EqualizerPreset.entries.size)
                    val isSelected = activeCustomId == null && currentPreset.equals(preset.id, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(presetShape)
                            .background(
                                if (isSelected) {
                                    AccentGradient
                                } else {
                                    if (isLowGlassOpacity) SolidColor(Color(0x1AFFFFFF)) else SolidColor(sheetWhite(Neutral.F1F5F9))
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) {
                                    Color(0x40FFFFFF)
                                } else {
                                    if (isLowGlassOpacity) Color(0x33FFFFFF) else Neutral.CBD5E1
                                },
                                shape = presetShape
                            )
                            .clickable(enabled = equalizerEnabled) {
                                activeCustomId = null
                                onSelectPreset(preset)
                                val up = com.example.player.CustomEqStore.upsample5To10(preset.gains)
                                for (i in 0 until 10) bands10[i] = up[i]
                                if (audioPlayerSide) {
                                    if (use10Band) {
                                        com.example.player.AudioPlaybackManager.updateEqualizer10(equalizerEnabled, bands10.toList(), volumeBoostDb)
                                    }
                                    com.example.player.CustomEqStore.saveState(
                                        context,
                                        com.example.player.SavedEqState(equalizerEnabled, preset.id, use10Band, preset.gains, bands10.toList(), volumeBoostDb)
                                    )
                                }
                                onShowNotification("Preset: ${preset.displayName}")
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = preset.displayName,
                            color = if (isSelected) Color.White else (if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B),
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            if (showSavePresetRow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ViauraOutlinedTextField(
                        value = newPresetName,
                        onValueChange = { newPresetName = it },
                        label = "Preset name",
                        isDark = com.example.ui.theme.isAppInDarkTheme(),
                        singleLine = true,
                        cornerRadius = 22.dp,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentGradient)
                            .clickable {
                                val g5 = listOf(eq60Hz, eq230Hz, eq910Hz, eq3600Hz, eq14000Hz)
                                val saved = com.example.player.CustomEqStore.saveCustomPreset(
                                    context,
                                    newPresetName,
                                    g5,
                                    bands10.toList(),
                                    use10Band
                                )
                                activeCustomId = saved.id
                                newPresetName = ""
                                showSavePresetRow = false
                                onShowNotification("Saved preset: ${saved.name}")
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Text("Save", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            // 2. Vertical Equalizer Sliders (5-Band or 10-Band)
            if (use10Band) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.example.player.CustomEqStore.TEN_BAND_LABELS.forEachIndexed { idx, label ->
                        ChunkyEqBandColumn(
                            freqLabel = label,
                            gain = bands10.getOrElse(idx) { 0f },
                            onGainChange = { v ->
                                activeCustomId = null
                                bands10[idx] = v
                                val d5 = com.example.player.CustomEqStore.downsample10To5(bands10.toList())
                                onEq60HzChange(d5[0]); onEq230HzChange(d5[1]); onEq910HzChange(d5[2]); onEq3600HzChange(d5[3]); onEq14000HzChange(d5[4])
                                if (audioPlayerSide) {
                                    com.example.player.AudioPlaybackManager.updateEqualizer10(equalizerEnabled, bands10.toList(), volumeBoostDb)
                                    com.example.player.CustomEqStore.saveState(
                                        context,
                                        com.example.player.SavedEqState(equalizerEnabled, "custom", true, d5, bands10.toList(), volumeBoostDb)
                                    )
                                }
                            },
                            enabled = equalizerEnabled,
                            isLowGlassOpacity = isLowGlassOpacity,
                            sliderHeight = if (isLandscape) 105.dp else 135.dp
                        )
                    }
                }
            } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Band 1: 60 Hz
                ChunkyEqBandColumn(
                    freqLabel = "60Hz",
                    gain = eq60Hz,
                    onGainChange = onEq60HzChange,
                    enabled = equalizerEnabled,
                    isLowGlassOpacity = isLowGlassOpacity,
                    sliderHeight = if (isLandscape) 105.dp else 135.dp
                )

                // Band 2: 230 Hz
                ChunkyEqBandColumn(
                    freqLabel = "230Hz",
                    gain = eq230Hz,
                    onGainChange = onEq230HzChange,
                    enabled = equalizerEnabled,
                    isLowGlassOpacity = isLowGlassOpacity,
                    sliderHeight = if (isLandscape) 105.dp else 135.dp
                )

                // Band 3: 910 Hz
                ChunkyEqBandColumn(
                    freqLabel = "910Hz",
                    gain = eq910Hz,
                    onGainChange = onEq910HzChange,
                    enabled = equalizerEnabled,
                    isLowGlassOpacity = isLowGlassOpacity,
                    sliderHeight = if (isLandscape) 105.dp else 135.dp
                )

                // Band 4: 3.6 kHz
                ChunkyEqBandColumn(
                    freqLabel = "3.6kHz",
                    gain = eq3600Hz,
                    onGainChange = onEq3600HzChange,
                    enabled = equalizerEnabled,
                    isLowGlassOpacity = isLowGlassOpacity,
                    sliderHeight = if (isLandscape) 105.dp else 135.dp
                )

                // Band 5: 14 kHz
                ChunkyEqBandColumn(
                    freqLabel = "14kHz",
                    gain = eq14000Hz,
                    onGainChange = onEq14000HzChange,
                    enabled = equalizerEnabled,
                    isLowGlassOpacity = isLowGlassOpacity,
                    sliderHeight = if (isLandscape) 105.dp else 135.dp
                )
            }
            }

            // Subtle Divider
            HorizontalDivider(
                color = if (isLowGlassOpacity) Color(0x26FFFFFF) else Neutral.E2E8F0,
                thickness = 1.dp,
                modifier = Modifier.padding(vertical = 2.dp)
            )

            // 2b. Audio Sound Limit (Audio Player only — caps audio output even at full phone volume)
            if (audioVolumeLimitPercent != null && onAudioVolumeLimitChange != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AUDIO SOUND LIMIT",
                            color = if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = "${audioVolumeLimitPercent}%",
                            color = if (audioVolumeLimitPercent < 100) {
                                if (isLowGlassOpacity) Color(0xFF818CF8) else Color(0xFF2D1F3D)
                            } else {
                                if (isLowGlassOpacity) Neutral.S64748B else Neutral.S94A3B8
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    HorizontalBoostChunkySlider(
                        value = audioVolumeLimitPercent.toFloat(),
                        onValueChange = { onAudioVolumeLimitChange(it.roundToInt().coerceIn(10, 100)) },
                        valueRange = 10f..100f,
                        enabled = true,
                        isLowGlassOpacity = isLowGlassOpacity
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("10%", color = if (isLowGlassOpacity) Neutral.S64748B else Neutral.S94A3B8, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                        Text("100% (Max)", color = if (isLowGlassOpacity) Neutral.S64748B else Neutral.S94A3B8, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                HorizontalDivider(
                    color = if (isLowGlassOpacity) Color(0x26FFFFFF) else Neutral.E2E8F0,
                    thickness = 1.dp,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }

            // 3. Volume Boost Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (equalizerEnabled) 1f else 0.45f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "VOLUME BOOST",
                            color = if (isLowGlassOpacity) Neutral.S94A3B8 else Neutral.S64748B,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        if (volumeBoostDb > 0.05f) {
                            Text(
                                text = "Smart Anti-Clip DSP",
                                color = com.example.ui.theme.AccentSkyBlue,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Text(
                        text = if (volumeBoostDb <= 0.05f) "Off" else "+${volumeBoostDb.roundToInt()} dB",
                        color = if (volumeBoostDb > 0.05f) {
                            if (isLowGlassOpacity) Color(0xFF818CF8) else Color(0xFF2D1F3D)
                        } else {
                            if (isLowGlassOpacity) Neutral.S64748B else Neutral.S94A3B8
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Chunky Horizontal Slider
                HorizontalBoostChunkySlider(
                    value = volumeBoostDb,
                    onValueChange = onVolumeBoostDbChange,
                    valueRange = 0f..10f,
                    enabled = equalizerEnabled,
                    isLowGlassOpacity = isLowGlassOpacity
                )

                // Range Labels (0 dB and +10 dB)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "0 dB",
                        color = if (isLowGlassOpacity) Neutral.S64748B else Neutral.S94A3B8,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "+10 dB",
                        color = if (isLowGlassOpacity) Neutral.S64748B else Neutral.S94A3B8,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
