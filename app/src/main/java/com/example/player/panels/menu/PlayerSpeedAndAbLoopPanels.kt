package com.example.ui.components

/**
 * Playback speed selector and A-B repeat loop modal panels.
 * Feature: Playback Speed & A-B Loop. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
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
import java.util.Locale
import kotlin.math.abs

/**
 * 5. SPEED SELECTION PANEL (Liquid Glass System UI)
 */
@Composable
fun SpeedSelectionPanel(
    currentSpeed: Double,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    isPitchCorrectionEnabled: Boolean = true,
    onTogglePitchCorrection: (Boolean) -> Unit = {},
    onSpeedChange: (Double) -> Unit,
    onDismissRequest: () -> Unit
) {
    val speeds = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0, 4.0)
    val context = LocalContext.current
    val formattedSpeed = String.format(Locale.US, "%.2f", currentSpeed).trimEnd('0').trimEnd('.')

    PlayerGlassModalSheet(
        panelKey = "speed",
        isLandscape = isLandscape,
        glassBlurTransparency = glassBlurTransparency,
        heightFraction = 0.62f,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "Speed • ${formattedSpeed}x",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NormalItemColor
            )
        },
        headerEndContent = {
            Text(
                text = "Reset",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = ActiveHighlightColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSpeedChange(1.0) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. Large Centered Current Speed
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${formattedSpeed}x",
                    color = ActiveHighlightColor,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            // 2. Stepper & Progress Slider Row: (-) [======|=======] (+)
            GlassStepperSliderRow(
                value = currentSpeed.toFloat(),
                onValueChange = { spd -> onSpeedChange(spd.toDouble()) },
                valueRange = 0.25f..4.0f,
                step = 0.05f
            )

            // 3. Preset Speed Chips (Horizontal Scrollable)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                speeds.forEach { spd ->
                    val isSelected = abs(currentSpeed - spd) < 0.01
                    val label = when (spd) {
                        1.0 -> "1.0x"
                        2.0 -> "2.0x"
                        3.0 -> "3.0x"
                        4.0 -> "4.0x"
                        else -> "${spd}x"
                    }
                    GlassPresetChip(
                        label = label,
                        isSelected = isSelected,
                        onClick = {
                            onSpeedChange(spd)
                        }
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                color = Color.White.copy(alpha = 0.12f),
                thickness = 1.dp
            )

            // 4. Pitch Correction Option Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        onTogglePitchCorrection(!isPitchCorrectionEnabled)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Enable audio pitch correction",
                        color = NormalItemColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Prevents the audio from becoming high-pitched at faster speeds and low-pitched at slower speeds",
                        color = SecondaryTextColor,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
                ViauraSwitch(
                    checked = isPitchCorrectionEnabled,
                    onCheckedChange = onTogglePitchCorrection,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ActiveHighlightColor,
                        uncheckedThumbColor = Neutral.S94A3B8,
                        uncheckedTrackColor = Neutral.E2E8F0
                    )
                )
            }

            // 5. Action Buttons (Make default speed & Reset)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Make Default Speed Button
                Box(
                    modifier = Modifier
                        .weight(1.5f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AccentGradient)
                        .cardBounceClick(scaleDown = 0.95f) {
                            Toast.makeText(context, "Default speed set to ${formattedSpeed}x", Toast.LENGTH_SHORT).show()
                            onDismissRequest()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Make default speed",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Reset Button
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SheetButtonBgColor)
                        .border(1.dp, SheetButtonBorderColor, RoundedCornerShape(14.dp))
                        .cardBounceClick(scaleDown = 0.95f) {
                            onSpeedChange(1.0)
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Reset",
                        color = SheetButtonTextColor,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * 7. A-B REPEAT LOOP PANEL
 */
@Composable
fun AbLoopSelectionPanel(
    currentPositionMs: Long,
    loopPointA: Long?,
    loopPointB: Long?,
    onSetPointA: (Long) -> Unit,
    onSetPointB: (Long) -> Unit,
    onClearLoop: () -> Unit,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onDismissRequest: () -> Unit
) {
    PlayerGlassModalSheet(
        panelKey = "ab_loop",
        isLandscape = isLandscape,
        heightFraction = 0.52f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "A-B Repeat Loop",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NormalItemColor
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isLowGlass = LocalSheetIsLowGlassOpacity.current
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (loopPointA != null) (if (isLowGlass) AccentSkyBlue.copy(alpha = 0.21f) else Color(0xFFF3E8FF)) else SheetButtonBgColor)
                        .border(1.dp, if (loopPointA != null) ActiveHighlightColor else SheetButtonBorderColor, RoundedCornerShape(14.dp))
                        .cardBounceClick(scaleDown = 0.95f) { onSetPointA(currentPositionMs) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (loopPointA != null) "Point A: ${formatPlaybackMs(loopPointA)}" else "Set Point A",
                            color = if (loopPointA != null) ActiveHighlightColor else SheetButtonTextColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Start marker",
                            color = if (loopPointA != null) ActiveHighlightColor.copy(alpha = 0.8f) else Neutral.S475569,
                            fontSize = 11.5.sp
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (loopPointB != null) (if (isLowGlass) AccentSkyBlue.copy(alpha = 0.21f) else Color(0xFFF3E8FF)) else SheetButtonBgColor)
                        .border(1.dp, if (loopPointB != null) ActiveHighlightColor else SheetButtonBorderColor, RoundedCornerShape(14.dp))
                        .cardBounceClick(scaleDown = 0.95f) { onSetPointB(currentPositionMs) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (loopPointB != null) "Point B: ${formatPlaybackMs(loopPointB)}" else "Set Point B",
                            color = if (loopPointB != null) ActiveHighlightColor else SheetButtonTextColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "End marker",
                            color = if (loopPointB != null) ActiveHighlightColor.copy(alpha = 0.8f) else Neutral.S475569,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }

            if (loopPointA != null || loopPointB != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFFEE2E2))
                        .border(1.dp, Color(0xFFFCA5A5), RoundedCornerShape(14.dp))
                        .cardBounceClick(scaleDown = 0.96f) {
                            onClearLoop()
                            onDismissRequest()
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear A-B Repeat Loop",
                        color = Color(0xFFDC2626),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                }
            }
        }
    }
}

private fun formatPlaybackMs(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
