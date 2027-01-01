package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import com.example.ui.theme.AppCustomFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.agent.AgentDownloadQualityOption
import com.example.agent.AgentHostHooks
import com.example.agent.AgentMessage
import com.example.agent.AgentOnlineResult
import com.example.agent.AgentRole
import com.example.agent.ViauraAgentController
import com.example.ai.AntigravityHubClient
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Full-height edge-to-edge Liquid Glass AI Agent sheet:
 * - Zero bottom gap behind nav gesture bar (glass extends to 0.dp; inner content uses navigationBarsPadding)
 * - Smooth Settings-style slide-in/out animation
 * - Left half-screen sectioned chat history drawer (rounded top only)
 * - Silent AGY AudioRecord voice typing (no Google mic popup/beep!)
 * - Minimal in-chat Fola call bar docked right above composer (Mute, Speaker, Screen Share, End)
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
    val borderColor = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.11f)
    val glassChipFill = if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.42f)

    var inputText by remember { mutableStateOf("") }
    var showModels by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var pendingVoiceAction by remember { mutableStateOf("") }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenHeightPx = with(density) { (configuration.screenHeightDp + 100).dp.toPx() }
    val sheetOffsetY = remember { Animatable(screenHeightPx) }
    val scrimAlpha = remember { Animatable(0f) }
    var isDismissing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        ViauraAgentController.attach(context, hostHooks)
        ViauraAgentController.setSheetVisible(true)
        withFrameNanos {}
        withFrameNanos {}
        launch { scrimAlpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
        sheetOffsetY.animateTo(0f, tween(280, easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)))
    }

    fun dismissAnimated() {
        if (isDismissing) return
        isDismissing = true
        scope.launch {
            launch { scrimAlpha.animateTo(0f, tween(200, easing = FastOutSlowInEasing)) }
            sheetOffsetY.animateTo(screenHeightPx, tween(240, easing = FastOutSlowInEasing))
            ViauraAgentController.setSheetVisible(false)
            onDismiss()
        }
    }

    fun launchSilentDictation() {
        ViauraAgentController.toggleDictation(
            onPartialText = { partial -> inputText = partial },
            onFinalText = { finalText -> if (finalText.isNotBlank()) inputText = finalText }
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            when (pendingVoiceAction) {
                "mic" -> launchSilentDictation()
                "call" -> ViauraAgentController.startCall(context)
            }
        }
        pendingVoiceAction = ""
    }

    fun requestAudioThen(action: String, block: () -> Unit) {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) block() else { pendingVoiceAction = action; micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    }

    val activeSession = agentState.activeSession
    val messages = activeSession?.messages.orEmpty()
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val chosenModel = agyUi.models.firstOrNull { it.id == agentState.selectedModelId }
    val fastestModel = remember(agyUi.models) { AntigravityHubClient.pickFastestModel(agyUi.models) }
    val modelLabel = chosenModel?.label ?: fastestModel?.label ?: "Auto"
    val quotaModel = chosenModel ?: fastestModel ?: agyUi.models.firstOrNull { it.used != null }
    val remainPct = quotaModel?.used?.let { ((1f - it) * 100f).roundToInt().coerceIn(0, 100) }

    val hostView = LocalView.current
    val sheetTopDp = remember(hostView, density) { with(density) { resolveDialogStatusTopPx(hostView).toDp() } }
    val sheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

    // Chat always uses the app font (Devanagari + English). Scripts it has no glyphs for fall back to the system font.
    val chatTextStyle = LocalTextStyle.current.copy(fontFamily = AppCustomFontFamily)
    FullScreenGlassDialog(
        onDismissRequest = {
            when {
                showModels -> showModels = false
                showHistory -> showHistory = false
                else -> dismissAnimated()
            }
        },
        isLightStatusBars = !isDark,
        isLightNavBars = !isDark
    ) {
        CompositionLocalProvider(LocalTextStyle provides chatTextStyle) {
        BackHandler {
            when {
                showModels -> showModels = false
                showHistory -> showHistory = false
                else -> dismissAnimated()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black.copy(alpha = 0.34f * scrimAlpha.value)) },
            contentAlignment = Alignment.BottomCenter
        ) {
            // Glass panel extends ALL the way to bottom 0.dp (zero white gap behind gesture pill!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .graphicsLayer { translationY = sheetOffsetY.value }
                    .padding(top = sheetTopDp.coerceAtLeast(0.dp))
                    .clip(sheetShape)
                    .glassPanelSurface(sheetShape, isDark, glassTransparency)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .navigationBarsPadding()
                ) {
                    SettingsSheetHandle(modifier = Modifier.clickable { dismissAnimated() }, isDark = isDark)

                    // Top bar: custom Hamburger Menu icon + title + custom New Chat icon (NO close X button)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { showHistory = !showHistory; showModels = false }) {
                            StyledIcon(R.drawable.viaura_hamburger_menu, "Chats", tint = primaryText, modifier = Modifier.size(22.dp))
                        }
                        Text(
                            text = activeSession?.title ?: "New Chat",
                            fontSize = 16.sp, fontWeight = FontWeight.Bold, color = primaryText,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                        )
                        IconButton(onClick = { ViauraAgentController.newChat(context) }) {
                            StyledIcon(R.drawable.viaura_new_chat, "New Chat", tint = primaryText, modifier = Modifier.size(21.dp))
                        }
                    }

                    if (agentState.error.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(agentState.error, fontSize = 11.5.sp, color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C), modifier = Modifier.weight(1f))
                            StyledIcon(
                                R.drawable.viaura_close_circle, "Dismiss",
                                tint = if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C),
                                modifier = Modifier.size(16.dp).clickable { ViauraAgentController.clearError() }
                            )
                        }
                    }

                    // Messages area / hero empty state (live call subtitles appear right here!)
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        if (messages.isEmpty()) {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                ViauraAiIcon(size = 66.dp)
                                Spacer(Modifier.height(14.dp))
                                Text("How can I help you today?", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = primaryText, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Control Viaura, play recent videos, toggle settings, rename or translate files.",
                                    fontSize = 12.sp, color = secondaryText, textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(16.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("Last video play karo", "Dark mode OFF karo", "Settings open karo").forEach { hint ->
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(glassChipFill)
                                                .border(0.75.dp, borderColor, CircleShape)
                                                .clickable { ViauraAgentController.sendMessage(context, hint) }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) { Text(hint, fontSize = 11.5.sp, color = primaryText) }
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
                                        msg = msg, primaryText = primaryText,
                                        secondaryText = secondaryText, borderColor = borderColor,
                                        glassChipFill = glassChipFill,
                                        onRenameDecision = { rid, ok ->
                                            activeSession?.id?.let { sid -> ViauraAgentController.confirmRename(context, sid, rid, ok) }
                                        },
                                        onConfirmDecision = { cid, ok ->
                                            activeSession?.id?.let { sid -> ViauraAgentController.confirmAction(context, sid, cid, ok) }
                                        },
                                        onPickDownloadQuality = { did, opt ->
                                            activeSession?.id?.let { sid -> ViauraAgentController.pickDownloadQuality(context, sid, did, opt) }
                                        },
                                        onPlayOnline = { res -> ViauraAgentController.playOnlineCard(context, res) }
                                    )
                                }
                                if (agentState.isSending) {
                                    item(key = "agent_thinking") {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(6.dp)) {
                                            CircularProgressIndicator(Modifier.size(14.dp), color = AccentSkyBlue, strokeWidth = 2.dp)
                                            Text(agentState.statusText.ifBlank { "Thinking..." }, fontSize = 11.5.sp, color = secondaryText)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Minimal in-chat Fola call bar docked JUST ABOVE the chat composer (4 buttons only!)
                    AnimatedVisibility(visible = agentState.isCallActive) {
                        AgentInChatCallBar(
                            agentState = agentState,
                            isDark = isDark,
                            borderColor = borderColor,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            onToggleMute = { ViauraAgentController.toggleCallMute() },
                            onToggleSpeaker = { ViauraAgentController.toggleSpeaker() },
                            onToggleScreenShare = { ViauraAgentController.toggleScreenShare() },
                            onEndCall = { ViauraAgentController.endCall() }
                        )
                    }

                    // Docked Liquid Glass composer (NO opaque white box, NO + upload button, stationary arrow)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .glassPanelSurface(RoundedCornerShape(24.dp), isDark, (glassTransparency - 15f).coerceAtLeast(35f))
                            .border(0.85.dp, borderColor, RoundedCornerShape(24.dp))
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        val hintText = if (agentState.isDictating) agentState.partialSpeechText.ifBlank { "Listening..." } else "Ask Viaura AI..."
                        Box(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp).padding(horizontal = 2.dp, vertical = 2.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (inputText.isBlank()) {
                                Text(hintText, fontSize = 14.sp, color = secondaryText)
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                textStyle = TextStyle(color = primaryText, fontSize = 14.sp, lineHeight = 19.sp, fontFamily = AppCustomFontFamily),
                                cursorBrush = SolidColor(AccentSkyBlue),
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(glassChipFill)
                                    .border(0.7.dp, borderColor.copy(alpha = 0.7f), CircleShape)
                                    .clickable { showModels = true; showHistory = false }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StyledIcon(R.drawable.viaura_cpu, null, tint = AccentSkyBlue, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    modelLabel, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = primaryText,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 105.dp)
                                )
                                if (remainPct != null) {
                                    Spacer(Modifier.width(5.dp))
                                    Text("$remainPct%", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (remainPct < 15) Color(0xFFEF4444) else Color(0xFF10B981))
                                }
                                Spacer(Modifier.width(2.dp))
                                StyledIcon(R.drawable.viaura_list_arrow_down, null, tint = secondaryText, modifier = Modifier.size(12.dp))
                            }

                            Spacer(Modifier.weight(1f))

                            // Call Mode icon (headset -> Fola live call)
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (agentState.isCallActive) AccentSkyBlue.copy(alpha = 0.18f) else Color.Transparent)
                                    .border(0.7.dp, if (agentState.isCallActive) AccentSkyBlue else borderColor.copy(alpha = 0.55f), CircleShape)
                                    .clickable { requestAudioThen("call") { ViauraAgentController.startCall(context) } },
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(R.drawable.viaura_headphones_round, "Voice Call", tint = if (agentState.isCallActive) AccentSkyBlue else primaryText, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(6.dp))

                            // Silent AGY AudioRecord Mic (NO Google beep/popup!)
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (agentState.isDictating) AccentSkyBlue.copy(alpha = 0.22f) else Color.Transparent)
                                    .border(0.9.dp, if (agentState.isDictating) AccentSkyBlue else borderColor.copy(alpha = 0.55f), CircleShape)
                                    .clickable { requestAudioThen("mic") { launchSilentDictation() } },
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(R.drawable.viaura_microphone, "Voice type", tint = if (agentState.isDictating) AccentSkyBlue else primaryText, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(6.dp))

                            // Send / Stop
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (agentState.isSending || inputText.isNotBlank()) AccentGradient
                                        else Brush.linearGradient(listOf(AccentSkyBlue.copy(alpha = 0.45f), AccentPink.copy(alpha = 0.45f)))
                                    )
                                    .border(0.8.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                    .clickable {
                                        if (agentState.isSending) ViauraAgentController.stopGenerating()
                                        else if (inputText.isNotBlank()) {
                                            val msg = inputText; inputText = ""
                                            ViauraAgentController.sendMessage(context, msg)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (agentState.isSending) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                                    if (agentState.isSending) "Stop" else "Send",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Scrim for left drawer
                AnimatedVisibility(visible = showHistory, enter = fadeIn(), exit = fadeOut()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.25f))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showHistory = false }
                    )
                }

                // Left half-screen drawer extending straight to bottom edge 0.dp (zero white bar!)
                AnimatedVisibility(
                    visible = showHistory,
                    enter = slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(250, easing = FastOutSlowInEasing)),
                    exit = slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(200, easing = FastOutSlowInEasing)),
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    AgentChatHistoryDrawer(
                        sessions = agentState.sessions,
                        activeSessionId = agentState.activeSessionId,
                        isDark = isDark,
                        glassTransparency = glassTransparency,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        onSelect = { ViauraAgentController.selectChat(context, it) },
                        onNewChat = { ViauraAgentController.newChat(context) },
                        onDelete = { ViauraAgentController.deleteChat(context, it) },
                        onDeleteAll = { ViauraAgentController.deleteAllChats(context) },
                        onClose = { showHistory = false }
                    )
                }

                // Scrim behind the model picker (tap outside closes it)
                AnimatedVisibility(visible = showModels, enter = fadeIn(), exit = fadeOut()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.25f))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showModels = false }
                    )
                }

                // Compact bottom model picker extending straight to bottom edge 0.dp (zero white bar!)
                AnimatedVisibility(
                    visible = showModels,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    AgentModelPickerPanel(
                        models = agyUi.models,
                        loading = agyUi.loadingModels,
                        selectedModelId = agentState.selectedModelId,
                        fastestLabel = "Auto (Fastest)" + (fastestModel?.let { " - ${it.label}" } ?: ""),
                        isDark = isDark,
                        glassTransparency = glassTransparency,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        onSelect = { ViauraAgentController.selectModel(context, it) },
                        onRefresh = { AntigravityHubClient.ensureModelsLoaded(context, force = true) },
                        onClose = { showModels = false }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun AgentMessageBubble(
    msg: AgentMessage,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    glassChipFill: Color,
    onRenameDecision: (renameId: String, approve: Boolean) -> Unit,
    onConfirmDecision: (confirmId: String, approve: Boolean) -> Unit,
    onPickDownloadQuality: (downloadId: String, opt: AgentDownloadQualityOption) -> Unit,
    onPlayOnline: (AgentOnlineResult) -> Unit
) {
    val isUser = msg.role == AgentRole.USER
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (isUser) 18.dp else 6.dp, bottomEnd = if (isUser) 6.dp else 18.dp))
                .then(
                    if (isUser) Modifier.background(AccentGradient)
                    else Modifier.background(glassChipFill).border(0.7.dp, borderColor.copy(alpha = 0.55f), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 18.dp))
                )
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            Text(msg.text, fontSize = 13.5.sp, color = if (isUser) Color.White else primaryText, lineHeight = 19.sp)
        }
        if (msg.actions.isNotEmpty()) {
            Spacer(Modifier.height(5.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                msg.actions.forEach { chip ->
                    val tint = if (chip.ok) Color(0xFF10B981) else Color(0xFFEF4444)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(tint.copy(alpha = 0.14f))
                            .border(0.7.dp, tint.copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) { Text(chip.label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = tint) }
                }
            }
        }
        if (msg.onlineResults.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Column(modifier = Modifier.widthIn(max = 310.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                msg.onlineResults.forEach { res ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(glassChipFill)
                            .border(0.7.dp, borderColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .clickable { onPlayOnline(res) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = AccentSkyBlue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(res.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(res.subtitle, fontSize = 10.5.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        msg.pendingDownload?.let { pd ->
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(glassChipFill)
                    .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Download: ${pd.title}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pd.status == "pending") {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pd.options.forEach { opt ->
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(AccentSkyBlue.copy(alpha = 0.16f))
                                    .border(0.7.dp, AccentSkyBlue.copy(alpha = 0.5f), CircleShape)
                                    .clickable { onPickDownloadQuality(pd.id, opt) }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) { Text(opt.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AccentSkyBlue) }
                        }
                    }
                } else Text("Status: ${pd.status}", fontSize = 10.5.sp, color = AccentSkyBlue)
            }
        }
        msg.pendingRename?.let { pr ->
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(glassChipFill)
                    .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("Rename Preview (${pr.items.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText)
                pr.items.take(8).forEach { itObj ->
                    Text("${itObj.currentName} → ${itObj.newName}", fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (pr.status == "pending") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier.clip(CircleShape).background(AccentGradient).clickable { onRenameDecision(pr.id, true) }.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) { Text("Confirm", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                        Box(
                            modifier = Modifier.clip(CircleShape).border(0.8.dp, borderColor, CircleShape).clickable { onRenameDecision(pr.id, false) }.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) { Text("Cancel", fontSize = 11.5.sp, color = primaryText) }
                    }
                } else Text("Status: ${pr.status}", fontSize = 10.5.sp, color = AccentSkyBlue)
            }
        }
        msg.pendingConfirm?.let { pc ->
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(glassChipFill)
                    .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(pc.summary, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText)
                pc.items.take(8).forEach { itObj ->
                    Text("• ${itObj.label}", fontSize = 11.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (pc.status == "pending") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier.clip(CircleShape).background(AccentGradient).clickable { onConfirmDecision(pc.id, true) }.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) { Text("Confirm", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                        Box(
                            modifier = Modifier.clip(CircleShape).border(0.8.dp, borderColor, CircleShape).clickable { onConfirmDecision(pc.id, false) }.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) { Text("Cancel", fontSize = 11.5.sp, color = primaryText) }
                    }
                } else Text("Status: ${pc.status}", fontSize = 10.5.sp, color = AccentSkyBlue)
            }
        }
    }
}
