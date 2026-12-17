package com.example.ui.components

import com.example.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchDefaults
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.state.HwAccelMode
import com.example.ui.components.expressiveIconShape
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentPink
import com.example.ui.state.AppStrings
import androidx.compose.ui.unit.Dp

/**
 * Settings dashboard Liquid Glass parameters, Hardware Decoder/Smart Auto selector, and Player Layout / Seekbar Style tabs.
 * Feature: Settings Dashboard. Entry point: SettingsSheet (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun ColumnScope.SettingsLiquidGlassTabSection(host: SettingsSheetHostState, pageViewportHeight: Float) {
                        SettingsChunk {
                        Spacer(modifier = Modifier.height(4.dp))
                        // SECTION: LIQUID GLASS (own section; tap the row to slide the settings open)
                        ExpressiveSectionHeader(title = "LIQUID GLASS", isDark = host.isDark)

                        val liquidDensity = LocalDensity.current
                        val gp = host.uiState.liquidGlassParams

                        GroupedGlassColumn(isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ExpressiveIconBadge(
                                            icon = Icons.Outlined.Tune,
                                            isDark = host.isDark,
                                            size = 40.dp,
                                            iconSize = 20.dp
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(text = "Liquid Glass", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = host.primaryText)
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "Frosted glassy effect: translucent blur, chamakdaar safed border, round shapes",
                                                fontSize = 12.sp,
                                                color = host.secondaryText,
                                                lineHeight = 16.sp
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        ViauraSwitch(
                                            checked = host.uiState.liquidGlassMode,
                                            onCheckedChange = host.onLiquidGlassModeChange,
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = AccentSkyBlue
                                            )
                                        )
                                    }
                                }
                            }
                            segment(visible = host.uiState.liquidGlassMode) { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Liquid Glass Sliders & Switches",
                                        description = "Sliders (video seek bar, audio seek bar, settings) and ON / OFF buttons become liquid glass. The filled part and the ON knob use your selected gradient colour",
                                        checked = host.uiState.liquidGlassControls,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = host.onLiquidGlassControlsChange
                                    )
                                }
                            }
                        }

                        if (host.uiState.liquidGlassMode) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Box {
                                LiquidGlassPreview()
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            val optionsHeight = with(liquidDensity) {
                                (pageViewportHeight.toDp() - 170.dp - 24.dp).coerceAtLeast(260.dp)
                            }
                            @Composable
                            fun GlassSliderContent(
                                title: String,
                                description: String,
                                value: Float,
                                range: ClosedFloatingPointRange<Float>,
                                signed: Boolean = false,
                                onChange: (Float) -> Unit
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(text = title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = host.primaryText)
                                        Text(text = description, fontSize = 11.5.sp, color = host.secondaryText)
                                    }
                                    val shown = value.roundToInt()
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(AccentGradient)
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = (if (signed && shown > 0) "+" else "") + "$shown%",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                ViauraSlider(
                                    value = value.coerceIn(range.start, range.endInclusive),
                                    onValueChange = onChange,
                                    valueRange = range,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AccentPink,
                                        activeTrackColor = AccentSkyBlue,
                                        inactiveTrackColor = if (host.isDark) AccentSkyBlue.copy(alpha = 0.22f) else AccentSkyBlue.copy(alpha = 0.15f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = "${range.start.roundToInt()}%", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = host.secondaryText)
                                    Text(text = "${range.endInclusive.roundToInt()}%", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = host.secondaryText)
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(optionsHeight)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                GroupedGlassColumn(title = "OPTICS & REFRACTION", isDark = host.isDark) {
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Opacity", "Strength of the blurred picture behind the glass", gp.opacity, 0f..100f) { host.onLiquidGlassParamsChange(gp.copy(opacity = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Blur", "How frosted the glass looks", gp.blur, 0f..200f) { host.onLiquidGlassParamsChange(gp.copy(blur = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Tint Opacity", "Colour wash on top of the glass", gp.tint, 0f..100f) { host.onLiquidGlassParamsChange(gp.copy(tint = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Refraction Height", "How far from the edge the glass bends the picture", gp.refractionHeight, 0f..200f) { host.onLiquidGlassParamsChange(gp.copy(refractionHeight = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Refraction Amount", "How strongly the edge bends the picture", gp.refractionAmount, 0f..200f) { host.onLiquidGlassParamsChange(gp.copy(refractionAmount = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { PlayerSwitchRow("Depth Effect", "Adds depth shading to the bent edge", gp.depthEffect, primaryText = host.primaryText, secondaryText = host.secondaryText) { host.onLiquidGlassParamsChange(gp.copy(depthEffect = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { PlayerSwitchRow("Chromatic Aberration", "Slight colour fringe at the glass edge", gp.chromaticAberration, primaryText = host.primaryText, secondaryText = host.secondaryText) { host.onLiquidGlassParamsChange(gp.copy(chromaticAberration = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { PlayerSwitchRow("Vibrancy", "Boosts the colours seen through the glass", gp.vibrancy, primaryText = host.primaryText, secondaryText = host.secondaryText) { host.onLiquidGlassParamsChange(gp.copy(vibrancy = it)) } } }
                                }

                                GroupedGlassColumn(title = "COLOR & TONE", isDark = host.isDark) {
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Saturation", "Colour intensity behind the glass", gp.saturation, 0f..200f) { host.onLiquidGlassParamsChange(gp.copy(saturation = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Brightness", "Lighter or darker glass", gp.brightness, -100f..100f, signed = true) { host.onLiquidGlassParamsChange(gp.copy(brightness = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Contrast", "Difference between light and dark behind the glass", gp.contrast, 0f..200f) { host.onLiquidGlassParamsChange(gp.copy(contrast = it)) } } }
                                }

                                GroupedGlassColumn(title = "HIGHLIGHTS & RESET", isDark = host.isDark) {
                                    segment { pos ->
                                        GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                            Text(text = "Highlight Style", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = host.primaryText)
                                            Text(text = "Look of the shiny glass border", fontSize = 11.5.sp, color = host.secondaryText)
                                            Spacer(modifier = Modifier.height(10.dp))
                                            val styles = listOf(0 to "Component", 1 to "Default", 2 to "Ambient", 3 to "Plain")
                                            ExpressiveConnectedTabBar(
                                                items = styles,
                                                selectedItem = styles.firstOrNull { it.first == gp.highlightStyle } ?: styles.first(),
                                                label = { it.second },
                                                isDark = host.isDark,
                                                borderColor = host.borderColor,
                                                onSelect = { host.onLiquidGlassParamsChange(gp.copy(highlightStyle = it.first)) }
                                            )
                                        }
                                    }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Highlight Strength", "Brightness of the border light", gp.highlightStrength, 0f..200f) { host.onLiquidGlassParamsChange(gp.copy(highlightStrength = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Highlight Width", "Thickness of the border", gp.highlightWidth, 0f..200f) { host.onLiquidGlassParamsChange(gp.copy(highlightWidth = it)) } } }
                                    segment { pos -> GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) { GlassSliderContent("Highlight Blur", "Softness / glow of the border", gp.highlightBlur, 0f..200f) { host.onLiquidGlassParamsChange(gp.copy(highlightBlur = it)) } } }
                                    segment { pos ->
                                        GlassSegment(
                                            position = pos,
                                            isDark = host.isDark,
                                            offFill = host.cardBg,
                                            offBorderColor = host.borderColor,
                                            onClick = {
                                                host.onLiquidGlassParamsChange(com.example.ui.components.LiquidGlassParams())
                                            }
                                        ) {
                                            Text(
                                                "Reset Liquid Glass options",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = AccentSkyBlue,
                                                modifier = Modifier.align(Alignment.CenterHorizontally)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }

                        } // end SettingsChunk
}

@Composable
internal fun ColumnScope.SettingsDecoderTabSection(host: SettingsSheetHostState) {
                        SettingsChunk {

                        Spacer(modifier = Modifier.height(16.dp))

                        // The decoder is shared with the player (same stored choice as the player's decoder button):
                        // "Smart Auto Playback" + the three manual modes. A null entry below is the Smart option.
                        val decoderChoicePrefs = remember { host.context.getSharedPreferences("smart_playback", android.content.Context.MODE_PRIVATE) }
                        var storedDecoderMode by remember {
                            mutableStateOf(
                                runCatching {
                                    com.example.ui.screens.DecoderMode.valueOf(
                                        decoderChoicePrefs.getString("decoder_mode", com.example.ui.screens.DecoderMode.AUTO.name)
                                            ?: com.example.ui.screens.DecoderMode.AUTO.name
                                    )
                                }.getOrDefault(com.example.ui.screens.DecoderMode.AUTO)
                            )
                        }

                        GroupedGlassColumn(title = AppStrings.getSectionHwAccel(host.lang), isDark = host.isDark, unifiedInOriginal = false) {
                            (listOf<HwAccelMode?>(null) + HwAccelMode.entries).forEach { mode ->
                                val rowDecoder = when (mode) {
                                    null -> com.example.ui.screens.DecoderMode.AUTO
                                    HwAccelMode.FORCE -> com.example.ui.screens.DecoderMode.HW_PLUS
                                    HwAccelMode.PREFER -> com.example.ui.screens.DecoderMode.HW
                                    HwAccelMode.DISABLE -> com.example.ui.screens.DecoderMode.SW
                                }
                                val isSelected = storedDecoderMode == rowDecoder
                                val rowTitle = mode?.getDisplayName(host.lang) ?: "Smart Auto Playback"
                                val rowDescription = mode?.getDescription(host.lang)
                                    ?: "Picks the best decoder for every video and keeps playback smooth without needlessly lowering quality"
                                val icon = when (mode) {
                                    null -> Icons.Outlined.AutoAwesome
                                    HwAccelMode.FORCE -> Icons.Outlined.Speed
                                    HwAccelMode.PREFER -> Icons.Outlined.Memory
                                    HwAccelMode.DISABLE -> Icons.Outlined.Tune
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
                                        onClick = {
                                            storedDecoderMode = rowDecoder
                                            decoderChoicePrefs.edit().putString("decoder_mode", rowDecoder.name).apply()
                                            if (mode != null) host.onHwAccelModeChange(mode)
                                        }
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
                                                    text = rowTitle,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = host.primaryText
                                                )
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = rowDescription,
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    color = host.secondaryText
                                                )
                                            }

                                            if (isSelected) {
                                                Spacer(modifier = Modifier.width(12.dp))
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

                        // Video enhancement: only options the xe engine really applies (GPU shader path of the player).
                        val decoderPlayerSettings = host.uiState.playerSettings
                        val activeAnime4kMode = com.example.player.Anime4kMode.fromId(decoderPlayerSettings.videoAnime4k)
                        val activeQualityProfile = com.example.player.XeQualityProfile.detectActive(
                            anime4k = decoderPlayerSettings.videoAnime4k,
                            deband = decoderPlayerSettings.videoDeband,
                            sharpness = decoderPlayerSettings.videoSharpness,
                            denoise = decoderPlayerSettings.videoDenoise,
                            hdrToneMapping = decoderPlayerSettings.hdrToneMapping,
                            smoothMotion = decoderPlayerSettings.smoothMotion
                        )
                        GroupedGlassColumn(title = "VIDEO ENHANCEMENT", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Xe Quality Profile",
                                        description = activeQualityProfile?.description ?: "Custom GPU shader and output tuning",
                                        value = activeQualityProfile?.id ?: "custom",
                                        options = com.example.player.XeQualityProfile.entries.map { it.id to it.label } +
                                            if (activeQualityProfile == null) listOf("custom" to "Custom") else emptyList(),
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { chosenId ->
                                            val p = com.example.player.XeQualityProfile.entries.firstOrNull { it.id == chosenId }
                                            if (p != null) {
                                                host.onPlayerSettingsChange(
                                                    decoderPlayerSettings.copy(
                                                        videoAnime4k = p.anime4k,
                                                        videoDeband = p.deband,
                                                        videoSharpness = p.sharpness,
                                                        videoDenoise = p.denoise,
                                                        hdrToneMapping = p.hdrToneMapping,
                                                        smoothMotion = p.smoothMotion
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Anime4K upscaling",
                                        description = "GPU shader that restores sharp lines and upscales anime / cartoons. Uses more battery.",
                                        checked = activeAnime4kMode != com.example.player.Anime4kMode.OFF,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = { on ->
                                            val target = if (on) com.example.player.Anime4kMode.FAST else com.example.player.Anime4kMode.OFF
                                            host.onPlayerSettingsChange(decoderPlayerSettings.copy(videoAnime4k = target.id))
                                        }
                                    )
                                }
                            }
                            if (activeAnime4kMode != com.example.player.Anime4kMode.OFF) {
                                com.example.player.Anime4kMode.entries.filter { it != com.example.player.Anime4kMode.OFF }.forEach { animeMode ->
                                    val modeSelected = animeMode == activeAnime4kMode
                                    segment { pos ->
                                        GlassSegment(
                                            position = pos,
                                            isDark = host.isDark,
                                            isSelected = modeSelected,
                                            selectedFill = if (host.isDark) AccentContainerDark.copy(alpha = 0.50f) else AccentContainerLight,
                                            selectedBorderColor = if (host.isDark) AccentSkyBlueStrong else AccentSkyBlue,
                                            offFill = host.cardBg,
                                            offBorderColor = host.borderColor,
                                            onClick = {
                                                host.onPlayerSettingsChange(decoderPlayerSettings.copy(videoAnime4k = animeMode.id))
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = animeMode.label,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = host.primaryText
                                                    )
                                                    Spacer(modifier = Modifier.height(3.dp))
                                                    Text(
                                                        text = animeMode.description,
                                                        fontSize = 12.sp,
                                                        lineHeight = 16.sp,
                                                        color = host.secondaryText
                                                    )
                                                }
                                                if (modeSelected) {
                                                    Spacer(modifier = Modifier.width(12.dp))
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
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Deband",
                                        description = "Smooths colour banding in skies, gradients and dark scenes. Works on its own or together with Anime4K.",
                                        checked = decoderPlayerSettings.videoDeband,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = { host.onPlayerSettingsChange(decoderPlayerSettings.copy(videoDeband = it)) }
                                    )
                                }
                            }
                        }

                        val decoderOutputCaps = remember { detectVideoOutputCapabilities(host.context) }
                        val weakSmoothPhone = remember { isWeakDeviceForSmoothMotion(host.context) }
                        Spacer(modifier = Modifier.height(20.dp))
                        GroupedGlassColumn(title = "DISPLAY OUTPUT", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "HDR / Dolby Vision tone-mapping",
                                        description = if (decoderOutputCaps.displayHdr) {
                                            "Auto plays HDR as it is on this HDR screen."
                                        } else {
                                            "Auto tone-maps HDR so it is not dull or dark on this screen."
                                        },
                                        value = decoderPlayerSettings.hdrToneMapping.uppercase(),
                                        options = listOf(
                                            "AUTO" to "Auto",
                                            "BT2390" to "BT.2390",
                                            "MOBIUS" to "Mobius",
                                            "HABLE" to "Hable",
                                            "OFF" to "Off"
                                        ),
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { host.onPlayerSettingsChange(decoderPlayerSettings.copy(hdrToneMapping = it)) }
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Deinterlace",
                                        description = "GPU edge-adaptive de-combing for interlaced MPEG-2 / TS / DVD video",
                                        value = decoderPlayerSettings.deinterlaceMode.uppercase(),
                                        options = listOf(
                                            "AUTO" to "Auto",
                                            "ON" to "On",
                                            "OFF" to "Off"
                                        ),
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor,
                                        onChange = { host.onPlayerSettingsChange(decoderPlayerSettings.copy(deinterlaceMode = it)) }
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Smooth motion",
                                        description = if (weakSmoothPhone) {
                                            "Not available on this phone"
                                        } else {
                                            "Uses more battery and GPU. Turns itself off for 4K and heavy videos"
                                        },
                                        checked = decoderPlayerSettings.smoothMotion && !weakSmoothPhone,
                                        enabled = !weakSmoothPhone,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        onChange = { host.onPlayerSettingsChange(decoderPlayerSettings.copy(smoothMotion = it)) }
                                    )
                                }
                            }
                            if (decoderOutputCaps.multipleRefreshRates) {
                                segment { pos ->
                                    GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                        PlayerSwitchRow(
                                            title = "Auto frame rate",
                                            description = "Matches the screen refresh rate to the video (24 / 25 / 30 / 60 fps) to reduce judder",
                                            checked = decoderPlayerSettings.autoFrameRate,
                                            primaryText = host.primaryText,
                                            secondaryText = host.secondaryText,
                                            onChange = { host.onPlayerSettingsChange(decoderPlayerSettings.copy(autoFrameRate = it)) }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        GroupedGlassColumn(title = AppStrings.getSectionRenderEngine(host.lang), isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    EngineFeatureRow(
                                        title = AppStrings.getRenderLibassTitle(host.lang),
                                        subtitle = AppStrings.getRenderLibassDesc(host.lang),
                                        activeBadgeText = AppStrings.getActiveBadge(host.lang),
                                        active = true,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    EngineFeatureRow(
                                        title = AppStrings.getRenderEmbeddedFontsTitle(host.lang),
                                        subtitle = AppStrings.getRenderEmbeddedFontsDesc(host.lang),
                                        activeBadgeText = AppStrings.getActiveBadge(host.lang),
                                        active = true,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText
                                    )
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    EngineFeatureRow(
                                        title = AppStrings.getRenderHwEqTitle(host.lang),
                                        subtitle = AppStrings.getRenderHwEqDesc(host.lang),
                                        activeBadgeText = AppStrings.getActiveBadge(host.lang),
                                        active = true,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                        } // end SettingsChunk
}

@Composable
internal fun ColumnScope.SettingsPlayerLayoutTabSection(host: SettingsSheetHostState) {
                        SettingsChunk {

                        Spacer(modifier = Modifier.height(16.dp))

                        // SECTION 1: CONTROL LAYOUT CUSTOMIZER
                        ExpressiveSectionHeader(title = "CONTROL LAYOUT CUSTOMIZER", isDark = host.isDark)

                        ControlLayoutEditor(
                            config = host.uiState.playerLayoutConfig,
                            onConfigChange = host.onPlayerLayoutConfigChange,
                            onResetToDefault = host.onResetPlayerLayoutConfig,
                            isDark = host.isDark,
                            transparencyPercent = host.uiState.glassBlurTransparency
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        // SECTION 2: SEEKBAR STYLE
                        ExpressiveSectionHeader(title = AppStrings.getSeekbarStyleTitle(host.lang).uppercase(), isDark = host.isDark)

                        SeekbarStyleSelectionCard(
                            currentStyle = host.uiState.seekbarStyle,
                            onSelectStyle = { host.onSeekbarStyleChange(it) },
                            isDark = host.isDark
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        GroupedGlassColumn(title = "Playback Buttons", isDark = host.isDark) {
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Portrait playback buttons",
                                        description = "Position of play/pause and skip buttons in portrait orientation",
                                        value = host.uiState.playerSettings.portraitPlaybackButtonsPosition,
                                        options = listOf(
                                            "CENTER" to "Center of screen",
                                            "BOTTOM" to "Between seekbar and controls"
                                        ),
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor
                                    ) { v ->
                                        host.onPlayerSettingsChange(host.uiState.playerSettings.copy(portraitPlaybackButtonsPosition = v))
                                    }
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Landscape playback buttons",
                                        description = "Position of play/pause and skip buttons in landscape orientation",
                                        value = host.uiState.playerSettings.landscapePlaybackButtonsPosition,
                                        options = listOf(
                                            "CENTER" to "Center of screen",
                                            "BOTTOM" to "Between seekbar and controls"
                                        ),
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor
                                    ) { v ->
                                        host.onPlayerSettingsChange(host.uiState.playerSettings.copy(landscapePlaybackButtonsPosition = v))
                                    }
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Hide player buttons background",
                                        description = "Hide the background of all player control buttons",
                                        checked = host.uiState.playerSettings.hidePlayerButtonsBackground,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText
                                    ) { checked ->
                                        host.onPlayerSettingsChange(host.uiState.playerSettings.copy(hidePlayerButtonsBackground = checked))
                                    }
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSwitchRow(
                                        title = "Always use dark player button backgrounds",
                                        description = "Keep player control button backgrounds dark in light, dark, and automatic themes",
                                        checked = host.uiState.playerSettings.alwaysDarkPlayerButtonBackground,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText
                                    ) { checked ->
                                        host.onPlayerSettingsChange(host.uiState.playerSettings.copy(alwaysDarkPlayerButtonBackground = checked))
                                    }
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerSliderRow(
                                        title = "Hide player control time",
                                        description = "Inactivity timeout before video controls automatically hide",
                                        value = host.uiState.playerSettings.hidePlayerControlsTimeoutMs,
                                        min = 500,
                                        max = 10000,
                                        unit = " ms",
                                        presets = listOf(1000, 2000, 3000, 4000, 5000, 7500, 10000),
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText
                                    ) { v ->
                                        host.onPlayerSettingsChange(host.uiState.playerSettings.copy(hidePlayerControlsTimeoutMs = v))
                                    }
                                }
                            }
                            segment { pos ->
                                GlassSegment(position = pos, isDark = host.isDark, offFill = host.cardBg, offBorderColor = host.borderColor) {
                                    PlayerChoiceRow(
                                        title = "Time + Network clock",
                                        description = "Format of top header clock and status indicators",
                                        value = host.uiState.playerSettings.timeNetworkClockFormat,
                                        options = listOf(
                                            "NONE" to "None",
                                            "SYSTEM" to "System",
                                            "12_HOUR" to "12 hour",
                                            "24_HOUR" to "24 hour"
                                        ),
                                        isDark = host.isDark,
                                        primaryText = host.primaryText,
                                        secondaryText = host.secondaryText,
                                        borderColor = host.borderColor,
                                        alphaFactor = host.alphaFactor
                                    ) { v ->
                                        host.onPlayerSettingsChange(host.uiState.playerSettings.copy(timeNetworkClockFormat = v))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                        } // end SettingsChunk
}
