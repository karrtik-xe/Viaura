package com.example.ui.components

/**
 * Manual video image adjustments panel (brightness, contrast, saturation, vibrance, shadows, denoise).
 * Feature: Manual Video Adjustments. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentPink
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import com.example.player.ManualVideoAdjustments
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 6B. MANUAL VIDEO ADJUSTMENT RIGHT-SIDE SLIDING PANEL
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManualVideoAdjustmentPanel(
    manualAdjustments: ManualVideoAdjustments,
    onManualAdjustmentsChange: (ManualVideoAdjustments) -> Unit,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onDismissRequest: () -> Unit
) {
    PlayerGlassModalSheet(
        panelKey = "manual_video_adjustment",
        isLandscape = isLandscape,
        openOnRightSide = true,
        heightFraction = 0.72f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "Manual Video Adjustment",
                fontSize = 16.5.sp,
                fontWeight = FontWeight.Bold,
                color = NormalItemColor
            )
        },
        headerEndContent = {
            Text(
                text = "Reset",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = ActiveHighlightColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .cardBounceClick(scaleDown = 0.90f) {
                        onManualAdjustmentsChange(ManualVideoAdjustments())
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Brightness (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Brightness",
                value = manualAdjustments.brightness,
                valueRange = -100f..100f,
                valueFormat = { if (it > 0) "+$it" else "$it" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(brightness = it.roundToInt())) }
            )

            // 2. Contrast (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Contrast",
                value = manualAdjustments.contrast,
                valueRange = -100f..100f,
                valueFormat = { if (it > 0) "+$it" else "$it" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(contrast = it.roundToInt())) }
            )

            // 3. Saturation (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Saturation",
                value = manualAdjustments.saturation,
                valueRange = -100f..100f,
                valueFormat = { if (it > 0) "+$it" else "$it" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(saturation = it.roundToInt())) }
            )

            // 3.5. Vibrance (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Vibrance",
                value = manualAdjustments.vibrance,
                valueRange = -100f..100f,
                valueFormat = { if (it > 0) "+$it" else "$it" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(vibrance = it.roundToInt())) }
            )

            // 4. Gamma (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Gamma",
                value = manualAdjustments.gamma,
                valueRange = -100f..100f,
                valueFormat = { if (it > 0) "+$it" else "$it" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(gamma = it.roundToInt())) }
            )

            // 4.5. Shadows (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Shadows",
                value = manualAdjustments.shadows,
                valueRange = -100f..100f,
                valueFormat = { if (it > 0) "+$it" else "$it" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(shadows = it.roundToInt())) }
            )

            // 5. Sharpness (0 to 100)
            ManualAdjustmentSliderItem(
                title = "Sharpness",
                value = manualAdjustments.sharpness,
                valueRange = 0f..100f,
                valueFormat = { "$it" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(sharpness = it.roundToInt())) }
            )

            // 5.5. Denoise (0 to 100)
            ManualAdjustmentSliderItem(
                title = "Denoise",
                value = manualAdjustments.denoise,
                valueRange = 0f..100f,
                valueFormat = { "$it" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(denoise = it.roundToInt())) }
            )

            // 6. Hue (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Hue",
                value = manualAdjustments.hue,
                valueRange = -100f..100f,
                valueFormat = { if (it > 0) "+$it°" else "$it°" },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(hue = it.roundToInt())) }
            )

            // 7. Temperature (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Temperature",
                value = manualAdjustments.temperature,
                valueRange = -100f..100f,
                valueFormat = {
                    if (it > 0) "+$it (Warm)" else if (it < 0) "$it (Cool)" else "0"
                },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(temperature = it.roundToInt())) }
            )

            // 8. Tint (-100 to 100)
            ManualAdjustmentSliderItem(
                title = "Tint",
                value = manualAdjustments.tint,
                valueRange = -100f..100f,
                valueFormat = {
                    if (it > 0) "+$it (Magenta)" else if (it < 0) "$it (Green)" else "0"
                },
                onValueChange = { onManualAdjustmentsChange(manualAdjustments.copy(tint = it.roundToInt())) }
            )

            // 9. Deband (Banding Reduction)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SheetButtonBgColor)
                    .border(1.dp, SheetButtonBorderColor, RoundedCornerShape(12.dp))
                    .clickable {
                        onManualAdjustmentsChange(manualAdjustments.copy(deband = !manualAdjustments.deband))
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Deband Filter",
                        color = SheetButtonTextColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Reduces color banding artifacts",
                        color = Neutral.S475569,
                        fontSize = 12.sp
                    )
                }
                ViauraSwitch(
                    checked = manualAdjustments.deband,
                    onCheckedChange = {
                        onManualAdjustmentsChange(manualAdjustments.copy(deband = it))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ActiveHighlightColor
                    )
                )
            }
        }
    }
}

@Composable
private fun ManualAdjustmentSliderItem(
    title: String,
    value: Int,
    valueRange: ClosedFloatingPointRange<Float>,
    valueFormat: (Int) -> String,
    onValueChange: (Float) -> Unit
) {
    val minVal = valueRange.start.roundToInt()
    val maxVal = valueRange.endInclusive.roundToInt()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = NormalItemColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentGradient)
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = valueFormat(value),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(SheetButtonBgColor)
                    .border(1.dp, SheetButtonBorderColor, CircleShape)
                    .clickable(enabled = value > minVal) {
                        onValueChange((value - 1).coerceAtLeast(minVal).toFloat())
                    },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Remove,
                    contentDescription = "Decrease $title",
                    tint = if (value > minVal) SheetButtonTextColor else Neutral.S94A3B8,
                    modifier = Modifier.size(16.dp)
                )
            }

            ViauraSlider(
                value = value.toFloat(),
                onValueChange = onValueChange,
                valueRange = valueRange,
                colors = SliderDefaults.colors(
                    thumbColor = AccentPink,
                    activeTrackColor = AccentSkyBlue,
                    inactiveTrackColor = if (LocalSheetIsLowGlassOpacity.current) Color(0x33FFFFFF) else AccentSkyBlue.copy(alpha = 0.20f)
                ),
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(SheetButtonBgColor)
                    .border(1.dp, SheetButtonBorderColor, CircleShape)
                    .clickable(enabled = value < maxVal) {
                        onValueChange((value + 1).coerceAtMost(maxVal).toFloat())
                    },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Increase $title",
                    tint = if (value < maxVal) SheetButtonTextColor else Neutral.S94A3B8,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
