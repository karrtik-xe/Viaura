package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.agent.ViauraAgentUiState
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue

/**
 * The call buttons shared by the Home call mini player and the in-chat call bar:
 * Mute, Speaker (loud / normal), Screen Share, and End Call last (the only one with a gradient circle).
 * All have the same touch size and icon size. Documented in: brain/categories/settings.md.
 */
@Composable
internal fun ViauraAgentCallButtons(
    agentState: ViauraAgentUiState,
    primaryText: Color,
    secondaryText: Color,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onEndCall: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        CallButton(onToggleMute) {
            StyledIcon(
                R.drawable.viaura_microphone, if (agentState.isCallMuted) "Unmute" else "Mute",
                tint = if (agentState.isCallMuted) Color(0xFFF59E0B) else primaryText,
                modifier = Modifier.size(ICON_SIZE)
            )
        }
        CallButton(onToggleSpeaker) {
            if (agentState.isSpeakerOn) {
                StyledIcon(
                    R.drawable.viaura_volume_loud,
                    "Speaker",
                    tint = Color.White,
                    modifier = Modifier
                        .size(ICON_SIZE)
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithCache {
                            onDrawWithContent {
                                drawContent()
                                drawRect(AccentGradient, blendMode = BlendMode.SrcIn)
                            }
                        }
                )
            } else {
                StyledIcon(
                    R.drawable.viaura_volume_small,
                    "Speaker",
                    tint = primaryText,
                    modifier = Modifier.size(ICON_SIZE)
                )
            }
        }
        CallButton(onToggleScreenShare) {
            StyledIcon(
                R.drawable.viaura_screen_share, "Screen share",
                tint = if (agentState.isScreenShareOn) AccentSkyBlue else secondaryText,
                modifier = Modifier.size(ICON_SIZE)
            )
        }
        CallButton(onEndCall, Modifier.background(AccentGradient)) {
            StyledIcon(R.drawable.viaura_call_end, "End call", tint = Color.White, modifier = Modifier.size(ICON_SIZE))
        }
    }
}

private val ICON_SIZE = 18.dp

@Composable
private fun CallButton(onClick: () -> Unit, background: Modifier = Modifier, icon: @Composable () -> Unit) {
    // a plain Box: IconButton would enlarge the background to the 48dp minimum touch target
    Box(
        modifier = Modifier.size(34.dp).clip(CircleShape).then(background).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { icon() }
}
