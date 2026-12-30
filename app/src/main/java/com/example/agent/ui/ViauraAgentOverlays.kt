package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.agent.AgentChatSession
import com.example.agent.AgentVoiceStyle
import com.example.agent.ViauraAgentUiState
import com.example.ai.AntigravityModel
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import kotlin.math.roundToInt

/**
 * Glass sub-sheets for Viaura AI Agent: Antigravity model picker, chat history manager,
 * and live voice call mode with voice model/style controls.
 * Entry point: ViauraAgentSheet. Documented in: brain/categories/settings.md.
 */
@Composable
internal fun AgentModelPickerPanel(
    models: List<AntigravityModel>,
    loading: Boolean,
    selectedModelId: String,
    fastestLabel: String,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit
) {
    val cardFill = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.04f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(if (isDark) Color(0xF2101522) else Color(0xF7F8FAFC))
            .border(1.dp, borderColor, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Antigravity Models", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = primaryText)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onRefresh) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AccentSkyBlue, strokeWidth = 2.dp)
                    } else {
                        StyledIcon(R.drawable.viaura_refresh, "Refresh", tint = secondaryText, modifier = Modifier.size(19.dp))
                    }
                }
                IconButton(onClick = onClose) {
                    StyledIcon(R.drawable.viaura_close_circle, "Close", tint = secondaryText, modifier = Modifier.size(21.dp))
                }
            }
        }
        val itemsList = listOf(AntigravityModel("", fastestLabel)) + models
        if (models.isEmpty() && !loading) {
            Text(
                "Sign in to Antigravity in Settings > Advanced > AI Features to load models.",
                fontSize = 12.5.sp,
                color = secondaryText,
                modifier = Modifier.padding(vertical = 10.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(itemsList, key = { it.id }) { m ->
                val selected = m.id == selectedModelId || (selectedModelId.isBlank() && m.id.isBlank())
                val remainPct = m.used?.let { ((1f - it) * 100f).roundToInt().coerceIn(0, 100) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) AccentSkyBlue.copy(alpha = 0.16f) else cardFill)
                        .border(
                            1.dp,
                            if (selected) AccentSkyBlue.copy(alpha = 0.5f) else borderColor.copy(alpha = 0.5f),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelect(m.id); onClose() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StyledIcon(
                        R.drawable.viaura_cpu, null,
                        tint = if (selected) AccentSkyBlue else secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            m.label,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) AccentSkyBlue else primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (remainPct != null) {
                            Text(
                                "${remainPct}% quota remaining",
                                fontSize = 11.sp,
                                color = if (remainPct < 15) Color(0xFFEF4444) else secondaryText
                            )
                        }
                    }
                    if (selected) {
                        StyledIcon(R.drawable.viaura_check_circle, null, tint = AccentSkyBlue, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
internal fun AgentChatHistoryPanel(
    sessions: List<AgentChatSession>,
    activeSessionId: String,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onSelect: (String) -> Unit,
    onNewChat: () -> Unit,
    onDelete: (String) -> Unit,
    onClose: () -> Unit
) {
    val cardFill = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.04f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(if (isDark) Color(0xF2101522) else Color(0xF7F8FAFC))
            .border(1.dp, borderColor, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Chats", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = primaryText)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AccentGradient)
                        .clickable { onNewChat(); onClose() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Chat", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                IconButton(onClick = onClose) {
                    StyledIcon(R.drawable.viaura_close_circle, "Close", tint = secondaryText, modifier = Modifier.size(21.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sessions, key = { it.id }) { s ->
                val active = s.id == activeSessionId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (active) AccentSkyBlue.copy(alpha = 0.16f) else cardFill)
                        .border(
                            1.dp,
                            if (active) AccentSkyBlue.copy(alpha = 0.5f) else borderColor.copy(alpha = 0.4f),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelect(s.id); onClose() }
                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            s.title,
                            fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) AccentSkyBlue else primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${s.messages.size} message(s)",
                            fontSize = 11.sp,
                            color = secondaryText
                        )
                    }
                    IconButton(onClick = { onDelete(s.id) }) {
                        StyledIcon(R.drawable.viaura_trash_bin_2, "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun AgentLiveCallPanel(
    agentState: ViauraAgentUiState,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onSelectVoice: (String) -> Unit,
    onSelectStyle: (AgentVoiceStyle) -> Unit,
    onPreviewVoice: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit
) {
    val pulse by rememberInfiniteTransition(label = "callOrbPulse").animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scale"
    )
    val phaseLabel = when {
        agentState.isCallMuted -> "Muted"
        agentState.callPhase == "listening" -> "Listening..."
        agentState.callPhase == "thinking" -> "Thinking..."
        agentState.callPhase == "speaking" -> "Speaking..."
        else -> "Ready"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(if (isDark) Color(0xF50B1020) else Color(0xFAF8FAFC))
            .border(1.dp, borderColor, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Viaura AI Voice Call", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = primaryText)
        Spacer(Modifier.height(4.dp))
        Text(phaseLabel, fontSize = 12.5.sp, color = AccentSkyBlue)
        if (agentState.partialSpeechText.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(agentState.partialSpeechText, fontSize = 12.sp, color = secondaryText, maxLines = 2)
        }
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .size(96.dp)
                .scale(if (agentState.callPhase == "listening" || agentState.callPhase == "speaking") pulse else 1f)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(AccentSkyBlue, Color(0xFFA855F7), AccentPink))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(42.dp))
        }
        Spacer(Modifier.height(18.dp))

        // Voice Style / Type selector
        Text("Voice Style", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            AgentVoiceStyle.entries.forEach { style ->
                val selected = agentState.voiceStyle == style
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) AccentSkyBlue.copy(alpha = 0.22f) else if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f))
                        .border(1.dp, if (selected) AccentSkyBlue else borderColor.copy(alpha = 0.5f), CircleShape)
                        .clickable { onSelectStyle(style) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(style.label, fontSize = 12.sp, color = if (selected) AccentSkyBlue else primaryText, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // Voice Model selector (Device TTS voices: Hindi / Indian English / US / UK)
        if (agentState.availableVoices.isNotEmpty()) {
            Text("Voice Model", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                agentState.availableVoices.take(10).forEach { v ->
                    val selected = v.id == agentState.voiceId
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) AccentSkyBlue.copy(alpha = 0.22f) else if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f))
                            .border(1.dp, if (selected) AccentSkyBlue else borderColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clickable { onSelectVoice(v.id) }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(v.label, fontSize = 11.5.sp, color = if (selected) AccentSkyBlue else primaryText, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onPreviewVoice,
                modifier = Modifier.size(48.dp).clip(CircleShape).background(if (isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.06f))
            ) {
                Icon(Icons.Rounded.VolumeUp, "Test voice", tint = primaryText, modifier = Modifier.size(22.dp))
            }
            IconButton(
                onClick = onToggleMute,
                modifier = Modifier.size(52.dp).clip(CircleShape).background(
                    if (agentState.isCallMuted) Color(0xFFF59E0B).copy(alpha = 0.25f)
                    else if (isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.06f)
                )
            ) {
                Icon(
                    if (agentState.isCallMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    if (agentState.isCallMuted) "Unmute" else "Mute",
                    tint = if (agentState.isCallMuted) Color(0xFFF59E0B) else primaryText,
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(
                onClick = onEndCall,
                modifier = Modifier.size(56.dp).clip(CircleShape).background(Color(0xFFEF4444))
            ) {
                Icon(Icons.Rounded.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
