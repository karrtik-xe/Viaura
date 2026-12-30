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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.example.ui.theme.Neutral

/**
 * AI Call mini player with the same card as MinimizedAudioPlayer (size, 20dp corners, glass, padding).
 * The thumbnail slot shows the voice orb; the buttons sit where Play / Next are, End Call last.
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun ViauraAgentMiniCallBar(
    agentState: ViauraAgentUiState,
    isDark: Boolean,
    glassBlurTransparency: Float,
    onExpand: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = agentState.isCallActive && !agentState.showAgentSheet,
        enter = slideInVertically(initialOffsetY = { it / 3 }, animationSpec = tween(340, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.94f, animationSpec = tween(320, easing = FastOutSlowInEasing)) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(220)) +
            scaleOut(targetScale = 0.94f, animationSpec = tween(220)) + fadeOut(),
        modifier = modifier
    ) {
        val shape = RoundedCornerShape(20.dp)
        val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
        val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
        val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
        // same card colour as the audio mini player
        val alphaFactor = (glassBlurTransparency / 100f).coerceIn(0.15f, 1.0f)
        val containerBg = if (isDark) {
            if (alphaFactor >= 0.99f) Neutral.D0F172A
            else Neutral.D0F172A.copy(alpha = (0.75f + 0.25f * alphaFactor).coerceIn(0.60f, 0.98f))
        } else {
            val lightBase = if (ViauraSurfaceStyle.systemMode) Neutral.FFFFFF else Neutral.DAE3E9
            if (alphaFactor >= 0.99f) lightBase
            else lightBase.copy(alpha = (0.80f + 0.20f * alphaFactor).coerceIn(0.65f, 0.98f))
        }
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
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .liquidGlassOr(shape, isDark, glassBlurTransparency, elevation = 14.dp) {
                    this
                        .shadow(
                            elevation = 14.dp,
                            shape = shape,
                            ambientColor = if (isDark) AccentSkyBlue.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.12f),
                            spotColor = if (isDark) AccentSkyBlue.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.18f)
                        )
                        .clip(shape)
                        .background(containerBg)
                        .border(1.dp, borderColor, shape)
                }
                .clickable(onClick = onExpand)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ViauraGradientOrb(
                micLevel = if (agentState.isCallMuted) 0f else agentState.micLevel,
                voiceLevel = agentState.voiceLevel,
                connecting = agentState.callPhase == "connecting",
                dimmed = agentState.isCallMuted,
                modifier = Modifier.size(44.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f).padding(end = 6.dp), verticalArrangement = Arrangement.Center) {
                Text(phaseText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    agentState.lastSpokenOrReply.ifBlank { "Tap to open chat" },
                    fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            ViauraAgentCallButtons(
                agentState, primaryText, secondaryText, onToggleMute, onToggleSpeaker, onToggleScreenShare, onEndCall
            )
        }
    }
}
