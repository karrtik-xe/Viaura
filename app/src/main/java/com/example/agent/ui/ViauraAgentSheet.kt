package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.agent.AgentHostHooks
import com.example.agent.AgentMessage
import com.example.agent.AgentRole
import com.example.agent.ViauraAgentController
import com.example.ai.AntigravityHubClient
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlin.math.roundToInt

/**
 * Full-height Liquid Glass AI Agent sheet reusing SettingsDashboardSheet's exact FullScreenGlassDialog
 * and glassPanelSurface background, inspired by the user's screenshot layout (Antigravity-only, no + upload icon).
 * Entry point: HomeFloatingActionButtonsAndMiniPlayers. Documented in: brain/categories/settings.md.
 */
@Composable
internal fun ViauraAgentSheet(
    isDark: Boolean,
    glassTransparency: Float,
    hostHooks: AgentHostHooks,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val agentState by ViauraAgentController.state.collectAsState()
    val agyUi by AntigravityHubClient.ui.collectAsState()
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    val cardFill = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.04f)

    var inputText by remember { mutableStateOf("") }
    var showModels by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var pendingVoiceAction by remember { mutableStateOf("") } // "mic" | "call"

    LaunchedEffect(Unit) {
        ViauraAgentController.attach(context, hostHooks)
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            when (pendingVoiceAction) {
                "mic" -> ViauraAgentController.toggleDictation(context) { spoken ->
                    inputText = if (inputText.isBlank()) spoken else "$inputText $spoken"
                }
                "call" -> ViauraAgentController.startCall(context)
            }
        }
        pendingVoiceAction = ""
    }

    fun requestAudioThen(action: String, block: () -> Unit) {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) block() else {
            pendingVoiceAction = action
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val activeSession = agentState.activeSession
    val messages = activeSession?.messages.orEmpty()
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val chosenModel = agyUi.models.firstOrNull { it.id == agentState.selectedModelId }
    val fastestModel = remember(agyUi.models) { AntigravityHubClient.pickFastestModel(agyUi.models) }
    val modelLabel = chosenModel?.label ?: fastestModel?.label ?: "Auto (Fastest)"
    val quotaModel = chosenModel ?: fastestModel ?: agyUi.models.firstOrNull { it.used != null }
    val remainPct = quotaModel?.used?.let { ((1f - it) * 100f).roundToInt().coerceIn(0, 100) }

    val hostView = LocalView.current
    val density = LocalDensity.current
    val sheetTopDp = remember(hostView, density) {
        with(density) { resolveDialogStatusTopPx(hostView).toDp() }
    }

    FullScreenGlassDialog(
        onDismissRequest = {
            if (agentState.isCallActive) ViauraAgentController.endCall()
            else if (showModels) showModels = false
            else if (showHistory) showHistory = false
            else onDismiss()
        },
        isLightStatusBars = !isDark,
        isLightNavBars = !isDark
    ) {
        BackHandler {
            when {
                agentState.isCallActive -> ViauraAgentController.endCall()
                showModels -> showModels = false
                showHistory -> showHistory = false
                else -> onDismiss()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (isDark) 0.35f else 0.25f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(top = sheetTopDp.coerceAtLeast(0.dp))
                    .glassPanelSurface(
                        RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                        isDark,
                        glassTransparency
                    )
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                SettingsSheetHandle(modifier = Modifier.clickable { onDismiss() }, isDark = isDark)

                // Top header: 3-line chats menu + chat title + New Chat + Close
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { showHistory = true; showModels = false }) {
                        Icon(Icons.Rounded.Menu, "Chats", tint = primaryText, modifier = Modifier.size(23.dp))
                    }
                    Text(
                        text = activeSession?.title ?: "New Chat",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    )
                    IconButton(onClick = { ViauraAgentController.newChat(context) }) {
                        Icon(Icons.Rounded.EditNote, "New Chat", tint = primaryText, modifier = Modifier.size(24.dp))
                    }
                    IconButton(onClick = onDismiss) {
                        StyledIcon(R.drawable.viaura_close_circle, "Close", tint = secondaryText, modifier = Modifier.size(22.dp))
                    }
                }

                // Error banner
                if (agentState.error.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFEF4444).copy(alpha = 0.16f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(agentState.error, fontSize = 12.sp, color = Color(0xFFFCA5A5), modifier = Modifier.weight(1f))
                        StyledIcon(
                            R.drawable.viaura_close_circle, "Dismiss",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(18.dp).clickable { ViauraAgentController.clearError() }
                        )
                    }
                }

                // Messages area / empty hero state
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (messages.isEmpty()) {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.viaura_ai_icon),
                                contentDescription = "Viaura AI",
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                "How can I help you today?",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Control Viaura, play recent videos, toggle settings, rename or translate files.",
                                fontSize = 12.5.sp,
                                color = secondaryText,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(18.dp))
                            val suggestions = listOf(
                                "Last video play karo",
                                "AMOLED mode ON karo",
                                "Settings open karo"
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                suggestions.forEach { hint ->
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(cardFill)
                                            .border(1.dp, borderColor, CircleShape)
                                            .clickable { ViauraAgentController.sendMessage(context, hint) }
                                            .padding(horizontal = 13.dp, vertical = 8.dp)
                                    ) {
                                        Text(hint, fontSize = 12.sp, color = primaryText)
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                AgentMessageBubble(
                                    msg = msg,
                                    isDark = isDark,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    borderColor = borderColor,
                                    onRenameDecision = { renameId, approve ->
                                        activeSession?.id?.let { sid ->
                                            ViauraAgentController.confirmRename(context, sid, renameId, approve)
                                        }
                                    }
                                )
                            }
                            if (agentState.isSending) {
                                item(key = "agent_thinking") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = AccentSkyBlue, strokeWidth = 2.dp)
                                        Text(agentState.statusText.ifBlank { "Thinking..." }, fontSize = 12.sp, color = secondaryText)
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom composer (NO + file upload icon, Antigravity-only)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(if (isDark) Color(0xCC111827) else Color(0xEEFFFFFF))
                        .border(1.dp, borderColor, RoundedCornerShape(26.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    val hintText = if (agentState.isDictating) {
                        agentState.partialSpeechText.ifBlank { "Listening..." }
                    } else "Ask Viaura AI..."
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
                        if (inputText.isBlank()) {
                            Text(hintText, fontSize = 14.5.sp, color = secondaryText)
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            textStyle = TextStyle(color = primaryText, fontSize = 14.5.sp),
                            cursorBrush = SolidColor(AccentSkyBlue),
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Model pill + single remaining % quota badge
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(cardFill)
                                .border(1.dp, borderColor, CircleShape)
                                .clickable { showModels = true; showHistory = false }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StyledIcon(R.drawable.viaura_cpu, null, tint = AccentSkyBlue, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                modelLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp)
                            )
                            if (remainPct != null) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "$remainPct%",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (remainPct < 15) Color(0xFFEF4444) else Color(0xFF34D399)
                                )
                            }
                            Spacer(Modifier.width(3.dp))
                            StyledIcon(R.drawable.viaura_list_arrow_down, null, tint = secondaryText, modifier = Modifier.size(13.dp))
                        }

                        Spacer(Modifier.weight(1f))

                        // Live Call Mode button (headset)
                        IconButton(
                            onClick = { requestAudioThen("call") { ViauraAgentController.startCall(context) } },
                            modifier = Modifier.size(38.dp)
                        ) {
                            StyledIcon(R.drawable.viaura_headphones_round, "Voice Call", tint = primaryText, modifier = Modifier.size(20.dp))
                        }

                        // Voice Type button (microphone)
                        IconButton(
                            onClick = {
                                requestAudioThen("mic") {
                                    ViauraAgentController.toggleDictation(context) { spoken ->
                                        inputText = if (inputText.isBlank()) spoken else "$inputText $spoken"
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (agentState.isDictating) AccentSkyBlue.copy(alpha = 0.25f) else Color.Transparent)
                        ) {
                            StyledIcon(
                                R.drawable.viaura_microphone,
                                "Voice type",
                                tint = if (agentState.isDictating) AccentSkyBlue else primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(Modifier.width(4.dp))

                        // Send / Stop circular button
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(AccentGradient)
                                .clickable {
                                    if (agentState.isSending) {
                                        ViauraAgentController.stopGenerating()
                                    } else if (inputText.isNotBlank()) {
                                        val msg = inputText
                                        inputText = ""
                                        ViauraAgentController.sendMessage(context, msg)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (agentState.isSending) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                                if (agentState.isSending) "Stop" else "Send",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Sub-sheets
            AnimatedVisibility(
                visible = showModels,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            ) {
                AgentModelPickerPanel(
                    models = agyUi.models,
                    loading = agyUi.loadingModels,
                    selectedModelId = agentState.selectedModelId,
                    fastestLabel = "Auto (Fastest)" + (fastestModel?.let { " - ${it.label}" } ?: ""),
                    isDark = isDark,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    borderColor = borderColor,
                    onSelect = { ViauraAgentController.selectModel(context, it) },
                    onRefresh = { AntigravityHubClient.ensureModelsLoaded(context, force = true) },
                    onClose = { showModels = false }
                )
            }

            AnimatedVisibility(
                visible = showHistory,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            ) {
                AgentChatHistoryPanel(
                    sessions = agentState.sessions,
                    activeSessionId = agentState.activeSessionId,
                    isDark = isDark,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    borderColor = borderColor,
                    onSelect = { ViauraAgentController.selectChat(context, it) },
                    onNewChat = { ViauraAgentController.newChat(context) },
                    onDelete = { ViauraAgentController.deleteChat(context, it) },
                    onClose = { showHistory = false }
                )
            }

            AnimatedVisibility(
                visible = agentState.isCallActive,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            ) {
                AgentLiveCallPanel(
                    agentState = agentState,
                    isDark = isDark,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    borderColor = borderColor,
                    onSelectVoice = { ViauraAgentController.selectVoice(context, it) },
                    onSelectStyle = { ViauraAgentController.selectVoiceStyle(context, it) },
                    onPreviewVoice = { ViauraAgentController.previewVoice(context) },
                    onToggleMute = { ViauraAgentController.toggleCallMute(context) },
                    onEndCall = { ViauraAgentController.endCall() }
                )
            }
        }
    }
}

@Composable
private fun AgentMessageBubble(
    msg: AgentMessage,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onRenameDecision: (renameId: String, approve: Boolean) -> Unit
) {
    val isUser = msg.role == AgentRole.USER
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 20.dp, topEnd = 20.dp,
                        bottomStart = if (isUser) 20.dp else 6.dp,
                        bottomEnd = if (isUser) 6.dp else 20.dp
                    )
                )
                .then(
                    if (isUser) Modifier.background(AccentGradient)
                    else Modifier
                        .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f))
                        .border(
                            1.dp, borderColor.copy(alpha = 0.5f),
                            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
                        )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(msg.text, fontSize = 13.5.sp, color = if (isUser) Color.White else primaryText, lineHeight = 19.sp)
        }
        if (msg.actions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                msg.actions.forEach { chip ->
                    val tint = if (chip.ok) Color(0xFF34D399) else Color(0xFFEF4444)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(tint.copy(alpha = 0.14f))
                            .border(1.dp, tint.copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(chip.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tint)
                    }
                }
            }
        }
        msg.pendingRename?.let { pr ->
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.04f))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Rename Preview (${pr.items.size})", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
                pr.items.take(8).forEach { itObj ->
                    Text("${itObj.currentName} → ${itObj.newName}", fontSize = 11.5.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (pr.status == "pending") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AccentGradient)
                                .clickable { onRenameDecision(pr.id, true) }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) { Text("Confirm", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .border(1.dp, borderColor, CircleShape)
                                .clickable { onRenameDecision(pr.id, false) }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) { Text("Cancel", fontSize = 12.sp, color = primaryText) }
                    }
                } else {
                    Text("Status: ${pr.status}", fontSize = 11.sp, color = AccentSkyBlue)
                }
            }
        }
    }
}
