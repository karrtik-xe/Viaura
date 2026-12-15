package com.example.ui.components

/**
 * Player Layout modal sheet switching between Control Layout editor and Seekbar Style selector.
 * Feature: Player Layout. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.example.ui.theme.AccentGradient
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import com.example.ui.state.PlayerLayoutConfig
import com.example.ui.state.SeekbarStyle
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Dedicated Player Layout Selection Modal Sheet in the Video Player.
 * Matches user's exact design specifications:
 * - Header: Back arrow + "Player Layout"
 * - Sub-tabs: "Control Layout" and "Seekbar Style"
 * - Reorderable, configurable Control Layout editor
 * - 5 styled seekbar selections with crisp previews and radio buttons
 */
@Composable
fun PlayerLayoutSelectionPanel(
    currentSeekbarStyle: SeekbarStyle,
    playerLayoutConfig: PlayerLayoutConfig = PlayerLayoutConfig.default,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onSelectSeekbarStyle: (SeekbarStyle) -> Unit,
    onConfigChange: (PlayerLayoutConfig) -> Unit = {},
    onResetToDefault: () -> Unit = {},
    onDismissRequest: () -> Unit
) {
    var selectedSubTab by remember { mutableStateOf(0) } // 0: Control Layout, 1: Seekbar Style
    val isDark = glassBlurTransparency < 25f

    PlayerGlassModalSheet(
        panelKey = "player_layout",
        isLandscape = isLandscape,
        heightFraction = if (isLandscape) 0.88f else 0.78f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismissRequest,
        headerCustomRow = {
            // Header Row: Left Back Arrow + Title "Player Layout"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismissRequest,
                    modifier = Modifier.size(36.dp)
                ) {
                    StyledIcon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back to Player",
                        tint = NormalItemColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Text(
                    text = "Player Layout",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NormalItemColor
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp)
        ) {
            // Sub-tabs: "Control Layout" & "Seekbar Style" (underline bar style preserved in both Original and Material 3)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selectedSubTab = 0 }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Control Layout",
                        fontSize = 14.sp,
                        fontWeight = if (selectedSubTab == 0) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedSubTab == 0) ActiveHighlightColor else NormalItemColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .then(
                                if (selectedSubTab == 0) {
                                    if (com.example.ui.components.LocalMaterial3Expressive.current) {
                                        Modifier.background(AccentGradient)
                                    } else {
                                        Modifier.background(ActiveHighlightColor)
                                    }
                                } else {
                                    Modifier.background(Color.Transparent)
                                }
                            )
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selectedSubTab = 1 }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Seekbar Style",
                        fontSize = 14.sp,
                        fontWeight = if (selectedSubTab == 1) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedSubTab == 1) ActiveHighlightColor else NormalItemColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .then(
                                if (selectedSubTab == 1) {
                                    if (com.example.ui.components.LocalMaterial3Expressive.current) {
                                        Modifier.background(AccentGradient)
                                    } else {
                                        Modifier.background(ActiveHighlightColor)
                                    }
                                } else {
                                    Modifier.background(Color.Transparent)
                                }
                            )
                    )
                }
            }

            if (selectedSubTab == 0) {
                // Tab 0: Control Layout Editor
                ControlLayoutEditor(
                    config = playerLayoutConfig,
                    onConfigChange = onConfigChange,
                    onResetToDefault = onResetToDefault,
                    isDark = isDark,
                    transparencyPercent = glassBlurTransparency
                )
            } else {
                // Tab 1: 5 Seekbar Style Cards
                SeekbarStyleSelectionCard(
                    currentStyle = currentSeekbarStyle,
                    onSelectStyle = { style ->
                        onSelectSeekbarStyle(style)
                    },
                    isDark = isDark
                )
            }
        }
    }
}
