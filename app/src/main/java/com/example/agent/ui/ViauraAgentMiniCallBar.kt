package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.agent.ViauraAgentController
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
import com.example.ui.theme.Neutral
import kotlin.math.roundToInt

/** Shared state of the floating AI call UI: expanded three-button bar or side circle. */
internal object ViauraCallDock {
    var collapsed by mutableStateOf(false)
    /** Bottom space the Home screen needs under the bar (mini player + tabs). */
    var homeBottom by mutableStateOf<Dp?>(null)
    var barBounds: Rect? = null
    var touches by mutableIntStateOf(0)

    /** Called by the Activity for every new touch: a touch outside the bar tucks it away. */
    fun onTouch(x: Float, y: Float) {
        val bounds = barBounds ?: return
        if (bounds.contains(Offset(x, y))) touches++ else collapsed = true
    }
}

/**
 * Root-level AI call UI, visible on every screen: screen share, live voice pill and mic.
 * It turns into a draggable side circle on an outside touch or after a few seconds.
 * Tap the circle to expand, long-press it to end the call.
 * Documented in: brain/categories/settings.md.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ViauraAgentCallOverlay(isDark: Boolean, glassBlurTransparency: Float) {
    val state by ViauraAgentController.state.collectAsState()
    val inPip by com.example.util.PipModeState.isInPictureInPicture
    val context = androidx.compose.ui.platform.LocalContext.current
    val aiOn = com.example.ai.AiFeaturesSettingsStore.masterState
        ?: remember { com.example.ai.AiFeaturesSettingsStore.load(context).aiFeaturesEnabled }
    LaunchedEffect(aiOn, state.isCallActive) { if (!aiOn && state.isCallActive) ViauraAgentController.endCall() }
    val visible = aiOn && state.isCallActive && !state.showAgentSheet && !inPip
    LaunchedEffect(visible) {
        if (visible) ViauraCallDock.collapsed = false else ViauraCallDock.barBounds = null
    }
    if (!visible) return
    val collapsed = ViauraCallDock.collapsed
    LaunchedEffect(collapsed, ViauraCallDock.touches) {
        if (collapsed) ViauraCallDock.barBounds = null
        else {
            kotlinx.coroutines.delay(5000)
            ViauraCallDock.collapsed = true
        }
    }
    val iconTint = if (isDark) DarkTextPrimary else LightTextPrimary

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val orbSize = 50.dp
        val orbPx = with(density) { orbSize.toPx() }
        val edge = with(density) { 10.dp.toPx() }
        val maxX = (constraints.maxWidth - orbPx - edge).coerceAtLeast(edge)
        val maxY = (constraints.maxHeight - orbPx - edge).coerceAtLeast(edge)
        var onLeft by remember { mutableStateOf(false) }
        var yFraction by remember { mutableFloatStateOf(0.45f) }
        var drag by remember { mutableStateOf<Offset?>(null) }

        AnimatedVisibility(
            visible = !collapsed,
            enter = slideInVertically { it / 2 } + scaleIn(initialScale = 0.8f) + fadeIn(),
            exit = slideOutHorizontally { if (onLeft) -it / 2 else it / 2 } + scaleOut(targetScale = 0.2f) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = ViauraCallDock.homeBottom ?: 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .onGloballyPositioned { if (!ViauraCallDock.collapsed) ViauraCallDock.barBounds = it.boundsInWindow() }
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockButton(isDark, glassBlurTransparency, { ViauraAgentController.toggleScreenShare() }) {
                    StyledIcon(
                        R.drawable.viaura_screen_share, "Screen share",
                        tint = if (state.isScreenShareOn) AccentSkyBlue else iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                VoiceLiquid(
                    state.micLevel, state.voiceLevel, state.isCallMuted, state.callPhase,
                    Modifier
                        .size(width = 104.dp, height = 48.dp)
                        .shadow(12.dp, CircleShape)
                        .clip(CircleShape)
                        .clickable { ViauraAgentController.expandCallToChat() }
                )
                DockButton(isDark, glassBlurTransparency, { ViauraAgentController.toggleCallMute() }) {
                    StyledIcon(
                        R.drawable.viaura_microphone, if (state.isCallMuted) "Unmute" else "Mute",
                        tint = if (state.isCallMuted) AccentPink else iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        val rest = Offset(if (onLeft) edge else maxX, (maxY * yFraction).coerceIn(edge, maxY))
        val target = drag ?: rest
        val position by animateIntOffsetAsState(
            IntOffset(target.x.roundToInt(), target.y.roundToInt()),
            if (drag != null) snap() else spring(dampingRatio = 0.75f),
            label = "call_orb"
        )
        AnimatedVisibility(
            visible = collapsed,
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier.offset { position }
        ) {
            VoiceLiquid(
                state.micLevel, state.voiceLevel, state.isCallMuted, state.callPhase,
                Modifier
                    .size(orbSize)
                    .shadow(12.dp, CircleShape)
                    .clip(CircleShape)
                    .pointerInput(maxX, maxY) {
                        detectDragGestures(
                            onDragStart = { drag = Offset(if (onLeft) edge else maxX, maxY * yFraction) },
                            onDrag = { change, amount ->
                                change.consume()
                                drag = drag?.let { Offset((it.x + amount.x).coerceIn(edge, maxX), (it.y + amount.y).coerceIn(edge, maxY)) }
                            },
                            onDragEnd = {
                                drag?.let {
                                    onLeft = it.x < maxX / 2f
                                    yFraction = it.y / maxY
                                }
                                drag = null
                            },
                            onDragCancel = { drag = null }
                        )
                    }
                    .combinedClickable(
                        onClick = { ViauraCallDock.collapsed = false },
                        onLongClick = { ViauraAgentController.endCall() }
                    )
            )
        }
    }
}

@Composable
private fun DockButton(isDark: Boolean, blur: Float, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .liquidGlassOr(CircleShape, isDark, blur, elevation = 12.dp) {
                this
                    .shadow(12.dp, CircleShape)
                    .clip(CircleShape)
                    .background(if (isDark) Neutral.D0F172A else Neutral.FFFFFF)
                    .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
            }
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Dark top with colour waves rising from below; louder voice lifts them higher. */
@Composable
private fun VoiceLiquid(mic: Float, voice: Float, muted: Boolean, phase: String, modifier: Modifier) {
    val level by animateFloatAsState(maxOf(voice, if (muted) 0f else mic).coerceIn(0f, 1f), tween(140), label = "liquid_level")
    val busy = phase == "connecting" || phase == "thinking"
    val t by rememberInfiniteTransition(label = "liquid").animateFloat(
        0f, 6.2832f,
        infiniteRepeatable(tween(if (busy) 1400 else 3600, easing = LinearEasing)),
        label = "liquid_time"
    )
    Canvas(modifier.background(Color(0xFF0A0D14))) {
        val colors = listOf(AccentSkyBlue, Color(0xFFA855F7), AccentPink)
        colors.forEachIndexed { i, color ->
            val x = size.width * (0.2f + 0.3f * i + 0.12f * kotlin.math.sin(t + i * 2.1f))
            val y = size.height * (1.02f - 0.35f * level + 0.08f * kotlin.math.cos(t + i * 1.7f))
            val radius = size.height * (0.75f + 0.3f * level)
            drawCircle(
                Brush.radialGradient(
                    listOf(color.copy(alpha = if (muted) 0.3f else 0.95f), Color.Transparent),
                    center = Offset(x, y), radius = radius
                ),
                radius, Offset(x, y)
            )
        }
    }
}
