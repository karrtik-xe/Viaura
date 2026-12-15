package com.example.ui.components

/**
 * Video zoom scale/pan panel and extended -25%..400% zoom slider row.
 * Feature: Video Zoom. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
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
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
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
import java.util.Locale
import kotlin.math.abs

/**
 * 5.5 VIDEO ZOOM PANEL (Interactive scaling & panning controls)
 */
@Composable
fun VideoZoomSelectionPanel(
    zoomScale: Float,
    onZoomChange: (Float) -> Unit,
    isPanAndZoomEnabled: Boolean,
    onTogglePanAndZoom: (Boolean) -> Unit,
    onResetZoomAndPan: () -> Unit,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onDismissRequest: () -> Unit
) {
    val zoomPresets = listOf(0.75f, 0.85f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 4.0f)
    val context = LocalContext.current
    val pctDelta = ((zoomScale - 1.0f) * 100f).roundToInt()
    val displayZoom = when {
        pctDelta < 0 -> "${pctDelta}% (${String.format(Locale.US, "%.2fx", zoomScale)})"
        pctDelta > 0 -> "${String.format(Locale.US, "%.2fx", zoomScale)} (+${pctDelta}%)"
        else -> "1.00x"
    }

    PlayerGlassModalSheet(
        panelKey = "video_zoom",
        isLandscape = isLandscape,
        glassBlurTransparency = glassBlurTransparency,
        heightFraction = 0.62f,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "Video Zoom",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NormalItemColor
            )
        },
        headerEndContent = {
            Text(
                text = displayZoom,
                color = ActiveHighlightColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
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
            // 1. Extended Stepper & Live Zoom Slider (-25% / 0.75x to 4.00x)
            VideoZoomExtendedSliderRow(
                zoomScale = zoomScale,
                onZoomChange = onZoomChange
            )

            // 2. Preset Zoom Chips (Horizontal Scrollable)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                zoomPresets.forEach { preset ->
                    val isSelected = abs(zoomScale - preset) < 0.02f
                    val label = when (preset) {
                        0.75f -> "-25%"
                        0.85f -> "-15%"
                        1.0f -> "1.0x"
                        2.0f -> "2.0x"
                        3.0f -> "3.0x"
                        4.0f -> "4.0x"
                        else -> "${String.format(Locale.US, "%.2f", preset).trimEnd('0').trimEnd('.')}x"
                    }
                    GlassPresetChip(
                        label = label,
                        isSelected = isSelected,
                        onClick = {
                            onZoomChange(preset)
                        }
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                color = Neutral.E2E8F0,
                thickness = 1.dp
            )

            // 3. Pan & Zoom Option Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        onTogglePanAndZoom(!isPanAndZoomEnabled)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Pan & Zoom",
                        color = NormalItemColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Drag with touch to pan across zoomed video frames",
                        color = SecondaryTextColor,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
                ViauraSwitch(
                    checked = isPanAndZoomEnabled,
                    onCheckedChange = onTogglePanAndZoom,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ActiveHighlightColor,
                        uncheckedThumbColor = Neutral.S94A3B8,
                        uncheckedTrackColor = Neutral.E2E8F0
                    )
                )
            }

            // 4. Action Buttons (Set as default & Reset)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Set as Default
                Box(
                    modifier = Modifier
                        .weight(1.5f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AccentGradient)
                        .cardBounceClick(scaleDown = 0.95f) {
                            Toast.makeText(context, "Default zoom set to ${String.format(Locale.US, "%.2fx", zoomScale)}", Toast.LENGTH_SHORT).show()
                            onDismissRequest()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Set as default",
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
                            onResetZoomAndPan()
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

@Composable
private fun VideoZoomExtendedSliderRow(
    zoomScale: Float,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    // Give the -25%..0% (0.75x..1.00x) negative zoom zone a generous 24% of the slider track
    // so shrinking the video feels just as accurate and elongated as zooming in.
    val negFraction = 0.24f
    val clamped = zoomScale.coerceIn(0.75f, 4.0f)
    val sliderPos = if (clamped <= 1.0f) {
        ((clamped - 0.75f) / 0.25f) * negFraction
    } else {
        negFraction + ((clamped - 1.0f) / 3.0f) * (1f - negFraction)
    }.coerceIn(0f, 1f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(SheetButtonBgColor)
                    .border(1.dp, SheetButtonBorderColor, CircleShape)
                    .cardBounceClick(scaleDown = 0.88f) {
                        val next = (((clamped - 0.05f) * 100f).roundToInt() / 100f).coerceIn(0.75f, 4.0f)
                        onZoomChange(next)
                    },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Remove,
                    contentDescription = "Zoom out",
                    tint = if (clamped > 0.75f) SheetButtonTextColor else Neutral.S94A3B8,
                    modifier = Modifier.size(17.dp)
                )
            }

            ViauraSlider(
                value = sliderPos,
                onValueChange = { pos ->
                    val raw = if (pos <= negFraction) {
                        0.75f + (pos / negFraction) * 0.25f
                    } else {
                        1.0f + ((pos - negFraction) / (1f - negFraction)) * 3.0f
                    }
                    val snapped = if (abs(raw - 1.0f) < 0.015f) 1.0f else ((raw * 100f).roundToInt() / 100f)
                    onZoomChange(snapped.coerceIn(0.75f, 4.0f))
                },
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = AccentPink,
                    activeTrackColor = AccentSkyBlue,
                    inactiveTrackColor = if (LocalSheetIsLowGlassOpacity.current) Color(0x33FFFFFF) else AccentSkyBlue.copy(alpha = 0.20f)
                )
            )

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(SheetButtonBgColor)
                    .border(1.dp, SheetButtonBorderColor, CircleShape)
                    .cardBounceClick(scaleDown = 0.88f) {
                        val next = (((clamped + 0.05f) * 100f).roundToInt() / 100f).coerceIn(0.75f, 4.0f)
                        onZoomChange(next)
                    },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Zoom in",
                    tint = if (clamped < 4.0f) SheetButtonTextColor else Neutral.S94A3B8,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 38.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "-25%", fontSize = 10.5.sp, color = SecondaryTextColor, fontWeight = FontWeight.Medium)
            Text(text = "100%", fontSize = 10.5.sp, color = SecondaryTextColor, fontWeight = FontWeight.Medium)
            Text(text = "4.0x", fontSize = 10.5.sp, color = SecondaryTextColor, fontWeight = FontWeight.Medium)
        }
    }
}
