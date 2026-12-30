package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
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
 * Slim Liquid Glass overlays for Viaura AI Agent: compact Antigravity model picker,
 * left-side half-screen sectioned chat history drawer, and compact in-chat live call strip.
 * Entry point: ViauraAgentSheet. Documented in: brain/categories/settings.md.
 */
@Composable
internal fun AgentModelPickerPanel(
    models: List<AntigravityModel>,
    loading: Boolean,
    selectedModelId: String,
    fastestLabel: String,
    isDark: Boolean,
    glassTransparency: Float,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit
) {
    val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    val rowBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.42f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanelSurface(shape, isDark, glassTransparency)
            .border(0.8.dp, borderColor.copy(alpha = 0.7f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Models", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = primaryText, modifier = Modifier.padding(start = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                    if (loading) CircularProgressIndicator(Modifier.size(15.dp), color = AccentSkyBlue, strokeWidth = 1.8.dp)
                    else StyledIcon(R.drawable.viaura_refresh, "Refresh", tint = secondaryText, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = secondaryText, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        val itemsList = listOf(AntigravityModel("", fastestLabel)) + models
        if (models.isEmpty() && !loading) {
            Text(
                "Sign in to Antigravity in Settings > Advanced > AI Features to load models.",
                fontSize = 11.5.sp, color = secondaryText, modifier = Modifier.padding(6.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(itemsList, key = { it.id }) { m ->
                val selected = m.id == selectedModelId || (selectedModelId.isBlank() && m.id.isBlank())
                val remainPct = m.used?.let { ((1f - it) * 100f).roundToInt().coerceIn(0, 100) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) AccentSkyBlue.copy(alpha = 0.16f) else rowBg)
                        .border(
                            0.7.dp,
                            if (selected) AccentSkyBlue.copy(alpha = 0.55f) else borderColor.copy(alpha = 0.45f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelect(m.id); onClose() }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StyledIcon(R.drawable.viaura_cpu, null, tint = if (selected) AccentSkyBlue else secondaryText, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        m.label,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) AccentSkyBlue else primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (remainPct != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "$remainPct%",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (remainPct < 15) Color(0xFFEF4444) else Color(0xFF10B981)
                        )
                    }
                    if (selected) {
                        Spacer(Modifier.width(6.dp))
                        StyledIcon(R.drawable.viaura_check_circle, null, tint = AccentSkyBlue, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/**
 * Half-screen left-side Liquid Glass drawer matching the exact top edge and rounded corner of the AI Chat sheet.
 */
@Composable
internal fun AgentChatHistoryDrawer(
    sessions: List<AgentChatSession>,
    activeSessionId: String,
    isDark: Boolean,
    glassTransparency: Float,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onSelect: (String) -> Unit,
    onNewChat: () -> Unit,
    onDelete: (String) -> Unit,
    onClose: () -> Unit
) {
    val drawerShape = RoundedCornerShape(topStart = 32.dp, topEnd = 28.dp, bottomEnd = 28.dp)
    val rowBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.42f)
    val nowMs = System.currentTimeMillis()
    val dayMs = 24L * 60L * 60L * 1000L
    val today = sessions.filter { nowMs - it.updatedAtMs < dayMs }
    val earlier = sessions.filter { nowMs - it.updatedAtMs >= dayMs }

    Column(
        modifier = Modifier
            .fillMaxWidth(0.68f)
            .fillMaxHeight()
            .glassPanelSurface(drawerShape, isDark, glassTransparency)
            .border(0.8.dp, borderColor.copy(alpha = 0.7f), drawerShape)
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Chats", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(AccentGradient)
                    .clickable { onNewChat(); onClose() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(R.drawable.viaura_new_chat, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("New", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (today.isNotEmpty()) {
                item(key = "hdr_today") {
                    Text("Today", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = secondaryText, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
                items(today, key = { it.id }) { s ->
                    HistoryChatRow(s, s.id == activeSessionId, rowBg, borderColor, primaryText, secondaryText, { onSelect(s.id); onClose() }, { onDelete(s.id) })
                }
            }
            if (earlier.isNotEmpty()) {
                item(key = "hdr_earlier") {
                    Text("Earlier", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = secondaryText, modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp))
                }
                items(earlier, key = { it.id }) { s ->
                    HistoryChatRow(s, s.id == activeSessionId, rowBg, borderColor, primaryText, secondaryText, { onSelect(s.id); onClose() }, { onDelete(s.id) })
                }
            }
        }
    }
}

@Composable
private fun HistoryChatRow(
    s: AgentChatSession,
    active: Boolean,
    rowBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(if (active) AccentSkyBlue.copy(alpha = 0.16f) else rowBg)
            .border(0.7.dp, if (active) AccentSkyBlue.copy(alpha = 0.5f) else borderColor.copy(alpha = 0.4f), RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                s.title, fontSize = 12.5.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) AccentSkyBlue else primaryText,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text("${s.messages.size} msg", fontSize = 10.sp, color = secondaryText)
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
            StyledIcon(R.drawable.viaura_trash_bin_2, "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(15.dp))
        }
    }
}

/**
 * Compact in-chat live voice call strip (keeps live chat messages readable while talking).
 */
@Composable
internal fun AgentInChatCallStrip(
    agentState: ViauraAgentUiState,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onSelectVoice: (String) -> Unit,
    onSelectStyle: (AgentVoiceStyle) -> Unit,
    onPreviewVoice: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit
) {
    val idlePulse by rememberInfiniteTransition(label = "callStripPulse").animateFloat(
        initialValue = 0.96f, targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "p"
    )
    val orbScale by animateFloatAsState(
        targetValue = if (agentState.callPhase == "listening") 1f + agentState.voiceLevel * 0.24f
        else if (agentState.callPhase == "speaking") idlePulse else 1f,
        animationSpec = tween(90),
        label = "orbS"
    )
    val phaseText = when {
        agentState.isCallMuted -> "Muted"
        agentState.callPhase == "listening" -> "Listening..."
        agentState.callPhase == "thinking" -> "Thinking..."
        agentState.callPhase == "speaking" -> "Speaking..."
        else -> "Call active"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.45f))
            .border(0.8.dp, AccentSkyBlue.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .graphicsLayer { scaleX = orbScale; scaleY = orbScale }
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(AccentSkyBlue.copy(alpha = 0.3f), Color(0xFFA855F7).copy(alpha = 0.3f), AccentPink.copy(alpha = 0.3f))))
                    .border(1.dp, AccentGradient, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(painterResource(R.drawable.viaura_ai_icon), null, Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(phaseText, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlue)
                if (agentState.partialSpeechText.isNotBlank()) {
                    Text(agentState.partialSpeechText, fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = onPreviewVoice, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.VolumeUp, "Test voice", tint = primaryText, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onMinimize, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = secondaryText, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onToggleMute, modifier = Modifier.size(30.dp)) {
                Icon(
                    if (agentState.isCallMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    if (agentState.isCallMuted) "Unmute" else "Mute",
                    tint = if (agentState.isCallMuted) Color(0xFFF59E0B) else primaryText,
                    modifier = Modifier.size(17.dp)
                )
            }
            IconButton(
                onClick = onEndCall,
                modifier = Modifier.size(30.dp).clip(CircleShape).background(Color(0xFFEF4444))
            ) {
                Icon(Icons.Rounded.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(15.dp))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AgentVoiceStyle.entries.forEach { st ->
                val sel = st == agentState.voiceStyle
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (sel) AccentSkyBlue.copy(alpha = 0.2f) else Color.Transparent)
                        .border(0.7.dp, if (sel) AccentSkyBlue else borderColor.copy(alpha = 0.55f), CircleShape)
                        .clickable { onSelectStyle(st) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) { Text(st.label, fontSize = 10.5.sp, color = if (sel) AccentSkyBlue else secondaryText) }
            }
            agentState.availableVoices.take(8).forEach { v ->
                val sel = v.id == agentState.voiceId
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (sel) Color(0xFFA855F7).copy(alpha = 0.2f) else Color.Transparent)
                        .border(0.7.dp, if (sel) Color(0xFFA855F7) else borderColor.copy(alpha = 0.55f), CircleShape)
                        .clickable { onSelectVoice(v.id) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) { Text(v.label, fontSize = 10.5.sp, color = if (sel) Color(0xFFA855F7) else secondaryText, maxLines = 1) }
            }
        }
    }
}
