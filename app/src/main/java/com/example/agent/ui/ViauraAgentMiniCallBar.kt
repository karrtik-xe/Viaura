package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.agent.ViauraAgentUiState
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

/**
 * Floating Liquid Glass AI Call mini player matching MinimizedAudioPlayer geometry.
 * Stacks cleanly above the audio/video mini player so both can stay visible simultaneously.
 * The leading orb vibrates smoothly to live speech amplitude while listening/speaking.
 * Entry point: HomeFloatingActionButtonsAndMiniPlayers. Documented in: brain/categories/settings.md.
 */
@Composable
internal fun ViauraAgentMiniCallBar(
    agentState: ViauraAgentUiState,
    isDark: Boolean,
    glassBlurTransparency: Float,
    onExpand: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = agentState.isCallActive && !agentState.showAgentSheet
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it / 3 }, animationSpec = tween(280, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.94f, animationSpec = tween(260, easing = FastOutSlowInEasing)) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(200)) +
            scaleOut(targetScale = 0.94f, animationSpec = tween(200)) + fadeOut(),
        modifier = modifier
    ) {
        val barShape = RoundedCornerShape(26.dp)
        val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
        val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
        val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
        val idlePulse by rememberInfiniteTransition(label = "miniCallPulse").animateFloat(
            initialValue = 0.96f,
            targetValue = 1.07f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pulse"
        )
        val liveAmp by animateFloatAsState(
            targetValue = if (agentState.callPhase == "listening") 1f + agentState.voiceLevel * 0.22f
            else if (agentState.callPhase == "speaking") idlePulse else 1f,
            animationSpec = tween(90),
            label = "amp"
        )
        val phaseText = when {
            agentState.isCallMuted -> "Muted"
            agentState.callPhase == "listening" -> "Listening..."
            agentState.callPhase == "thinking" -> "Thinking..."
            agentState.callPhase == "speaking" -> "Speaking..."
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
            // Animated orb in the exact thumbnail slot (vibrates to voice)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer { scaleX = liveAmp; scaleY = liveAmp }
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                AccentSkyBlue.copy(alpha = 0.28f),
                                Color(0xFFA855F7).copy(alpha = 0.26f),
                                AccentPink.copy(alpha = 0.24f)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(AccentSkyBlue, Color(0xFFA855F7), AccentPink)),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.viaura_ai_icon),
                    contentDescription = "Viaura AI",
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(
                    phaseText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    agentState.lastSpokenOrReply.ifBlank { "Tap to open chat" },
                    fontSize = 11.5.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggleMute, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (agentState.isCallMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    if (agentState.isCallMuted) "Unmute" else "Mute",
                    tint = if (agentState.isCallMuted) Color(0xFFF59E0B) else primaryText,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = onEndCall,
                modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFFEF4444))
            ) {
                Icon(Icons.Rounded.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}
