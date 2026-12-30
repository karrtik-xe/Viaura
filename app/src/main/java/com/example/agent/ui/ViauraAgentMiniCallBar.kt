package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.ViauraAgentUiState
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

/**
 * Floating Liquid Glass AI Call mini player matching MinimizedAudioPlayer style.
 * Left thumbnail slot renders the fluid ViauraGradientOrb vibrating to real mic/Fola levels.
 * Exact 3 buttons requested: Mute, Screen Share (Viaura-only, OFF by default), End Call.
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun ViauraAgentMiniCallBar(
    agentState: ViauraAgentUiState,
    isDark: Boolean,
    glassBlurTransparency: Float,
    onExpand: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = agentState.isCallActive && !agentState.showAgentSheet
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it / 3 }, animationSpec = tween(260, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.94f, animationSpec = tween(240, easing = FastOutSlowInEasing)) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(190)) +
            scaleOut(targetScale = 0.94f, animationSpec = tween(190)) + fadeOut(),
        modifier = modifier
    ) {
        val barShape = RoundedCornerShape(26.dp)
        val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
        val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
        val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
        val phaseText = when {
            agentState.isCallMuted -> "Muted"
            agentState.callPhase == "connecting" -> "Connecting · Fola"
            agentState.callPhase == "listening" -> "Listening..."
            agentState.callPhase == "thinking" -> "Thinking..."
            agentState.callPhase == "speaking" -> "Speaking · Fola"
            else -> "Viaura AI Call"
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(64.dp)
                .glassPanelSurface(barShape, isDark, glassBlurTransparency)
                .border(0.9.dp, borderColor.copy(alpha = if (isDark) 0.55f else 0.7f), barShape)
                .clickable(onClick = onExpand)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Exact fluid Viaura gradient orb in the thumbnail slot
            ViauraGradientOrb(
                micLevel = if (agentState.isCallMuted) 0f else agentState.micLevel,
                voiceLevel = agentState.voiceLevel,
                connecting = agentState.callPhase == "connecting",
                dimmed = agentState.isCallMuted,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(phaseText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    agentState.lastSpokenOrReply.ifBlank { "Tap to open chat" },
                    fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            // Exact 3 buttons: Mute, Screen Share, End Call
            IconButton(onClick = onToggleMute, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (agentState.isCallMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    if (agentState.isCallMuted) "Unmute" else "Mute",
                    tint = if (agentState.isCallMuted) Color(0xFFF59E0B) else primaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onToggleScreenShare, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (agentState.isScreenShareOn) Icons.Rounded.ScreenShare else Icons.Rounded.StopScreenShare,
                    "Screen share",
                    tint = if (agentState.isScreenShareOn) AccentSkyBlue else secondaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
            IconButton(
                onClick = onEndCall,
                modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFFEF4444))
            ) {
                Icon(Icons.Rounded.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}
