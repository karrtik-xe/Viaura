package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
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
import com.example.R
import com.example.agent.AgentChatSession
import com.example.agent.ViauraAgentUiState
import com.example.ai.AntigravityModel
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import kotlin.math.roundToInt

/**
 * Slim Liquid Glass overlays for Viaura AI Agent:
 * - Edge-to-edge bottom Model Picker (zero gap behind nav gesture bar)
 * - Left half-screen Chat History Drawer (rounded top only, extends cleanly to bottom edge)
 * - Minimal in-chat Call Bar (EXACT 4 buttons: Mute, Speaker, Screen Share, End Call)
 * Documented in: brain/categories/settings.md.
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
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // side and bottom edges are pushed off screen, so no outline makes the panel look like it floats
            .layout { measurable, constraints ->
                val bleed = 2.dp.roundToPx()
                val p = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + bleed * 2, maxWidth = constraints.maxWidth + bleed * 2))
                layout(constraints.maxWidth, p.height - bleed) { p.place(-bleed, 0) }
            }
            .clip(shape)
            // solid base: the chat behind must not show through the model names
            .background(if (isDark) Color(0xF20F172A) else Color(0xF2E8EEF3))
            .glassPanelSurface(shape, isDark, glassTransparency)
            .border(0.8.dp, borderColor.copy(alpha = 0.65f), shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .padding(start = 16.dp, end = 16.dp, top = 10.dp)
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
            modifier = Modifier.fillMaxWidth().heightIn(max = listMaxHeight),
            contentPadding = PaddingValues(bottom = navBottom + 12.dp),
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
                        .border(0.7.dp, if (selected) AccentSkyBlue.copy(alpha = 0.55f) else borderColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .clickable { onSelect(m.id); onClose() }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StyledIcon(R.drawable.viaura_cpu, null, tint = if (selected) AccentSkyBlue else secondaryText, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        m.label, fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) AccentSkyBlue else primaryText,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    if (remainPct != null) {
                        Spacer(Modifier.width(6.dp))
                        Text("$remainPct%", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (remainPct < 15) Color(0xFFEF4444) else Color(0xFF10B981))
                    }
                    if (selected) {
                        Spacer(Modifier.width(6.dp))
                        StyledIcon(R.drawable.viaura_check_circle, null, tint = AccentSkyBlue, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

/**
 * Half-screen left-side Liquid Glass drawer matching the top rounded corner of the sheet,
 * extending straight to the very bottom edge (NO bottom corner curve, NO white bar gap).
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
    onDeleteAll: () -> Unit,
    onClose: () -> Unit
) {
    // Rounded TOP corners only so the drawer emerges seamlessly from the bottom edge of the screen
    val drawerShape = RoundedCornerShape(topStart = 32.dp, topEnd = 28.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
    val rowBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.42f)
    val nowMs = System.currentTimeMillis()
    val dayMs = 24L * 60L * 60L * 1000L
    val today = sessions.filter { nowMs - it.updatedAtMs < dayMs }
    val earlier = sessions.filter { nowMs - it.updatedAtMs >= dayMs }
    var confirmClearAll by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth(0.68f)
            .fillMaxHeight()
            .glassPanelSurface(drawerShape, isDark, glassTransparency)
            .border(0.8.dp, borderColor.copy(alpha = 0.65f), drawerShape)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Chats", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                        .clickable { confirmClearAll = !confirmClearAll },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(R.drawable.viaura_trash_bin_2, "Delete all chats", tint = Color(0xFFEF4444), modifier = Modifier.size(14.dp))
                }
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
        }
        if (confirmClearAll) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFEF4444).copy(alpha = 0.12f))
                    .border(0.7.dp, Color(0xFFEF4444).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Delete all permanently?", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFEF4444))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "No", fontSize = 11.sp, color = secondaryText,
                        modifier = Modifier.clickable { confirmClearAll = false }
                    )
                    Text(
                        "Yes", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444),
                        modifier = Modifier.clickable { confirmClearAll = false; onDeleteAll(); onClose() }
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
 * Minimal in-chat live Fola call bar sitting right ABOVE the chat composer.
 * EXACT 4 buttons: Mute, Speaker, Screen Share (Viaura-only, OFF by default), End Call.
 */
@Composable
internal fun AgentInChatCallBar(
    agentState: ViauraAgentUiState,
    isDark: Boolean,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onEndCall: () -> Unit
) {
    val phaseText = when {
        agentState.isCallMuted -> "Muted"
        agentState.callPhase == "connecting" -> "Connecting · Fola"
        agentState.callPhase == "listening" -> "Listening · Fola"
        agentState.callPhase == "thinking" -> "Thinking..."
        agentState.callPhase == "speaking" -> "Speaking · Fola"
        else -> "Fola"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.45f))
            .border(0.8.dp, AccentSkyBlue.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ViauraGradientOrb(
            micLevel = if (agentState.isCallMuted) 0f else agentState.micLevel,
            voiceLevel = agentState.voiceLevel,
            connecting = agentState.callPhase == "connecting",
            dimmed = agentState.isCallMuted,
            modifier = Modifier.size(40.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            phaseText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        ViauraAgentCallButtons(
            agentState, primaryText, secondaryText, onToggleMute, onToggleSpeaker, onToggleScreenShare, onEndCall
        )
    }
}
