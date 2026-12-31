package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.screens.GlassIconTint
import com.example.ui.screens.getEffectiveGlassBg
import com.example.ui.screens.getEffectiveGlassBorder
import com.example.ui.screens.playerGlassSurface
import com.example.ui.theme.AccentSkyBlue
import kotlin.math.roundToInt

/**
 * Draggable Liquid Glass Manga Translate button using `R.drawable.viaura_aitranslate`.
 * Default anchor: right below the top-right 3-dot button in the Manga Reader.
 * Touch & hold to drag anywhere inside safe screen bounds; position persists in MangaReaderSettings.
 * Feature: Manga reader. Entry point: MangaChapterReader.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MangaFloatingTranslateButton(
    visible: Boolean,
    translating: Boolean,
    active: Boolean,
    donePages: Int,
    totalPages: Int,
    savedXFrac: Float,
    savedYFrac: Float,
    onPositionSaved: (Float, Float) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val haptic = LocalHapticFeedback.current
    val btnSize = 44.dp
    val btnSizePx = with(density) { btnSize.toPx() }
    val marginPx = with(density) { 16.dp.toPx() }
    val topBarTopOffsetPx = with(density) { 6.dp.toPx() }
    val belowThreeDotGapPx = with(density) { 10.dp.toPx() }

    val statusTopPx = WindowInsets.statusBarsIgnoringVisibility.getTop(density).toFloat()
    val navBottomPx = WindowInsets.navigationBarsIgnoringVisibility.getBottom(density).toFloat()
    val cutoutLeftPx = WindowInsets.displayCutout.only(WindowInsetsSides.Left).getLeft(density, layoutDirection).toFloat()
    val cutoutRightPx = WindowInsets.displayCutout.only(WindowInsetsSides.Right).getRight(density, layoutDirection).toFloat()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }

        val minX = (cutoutLeftPx + marginPx * 0.5f).coerceAtLeast(8f)
        val maxX = (screenW - cutoutRightPx - btnSizePx - marginPx * 0.5f).coerceAtLeast(minX)
        val minY = (statusTopPx + topBarTopOffsetPx).coerceAtLeast(8f)
        val maxY = (screenH - navBottomPx - btnSizePx - marginPx * 0.5f).coerceAtLeast(minY)

        // Default position: exact horizontal alignment below the top-right 3-dot button.
        val defaultX = (screenW - cutoutRightPx - marginPx - btnSizePx).coerceIn(minX, maxX)
        val defaultY = (statusTopPx + topBarTopOffsetPx + btnSizePx + belowThreeDotGapPx).coerceIn(minY, maxY)

        var posX by remember { mutableFloatStateOf(defaultX) }
        var posY by remember { mutableFloatStateOf(defaultY) }
        var dragging by remember { mutableStateOf(false) }

        LaunchedEffect(screenW, screenH, savedXFrac, savedYFrac, statusTopPx, navBottomPx) {
            if (!dragging) {
                posX = if (savedXFrac in 0f..1f) (minX + (maxX - minX) * savedXFrac).coerceIn(minX, maxX) else defaultX
                posY = if (savedYFrac in 0f..1f) (minY + (maxY - minY) * savedYFrac).coerceIn(minY, maxY) else defaultY
            }
        }

        val scale by animateFloatAsState(if (dragging) 1.1f else 1f, tween(140), label = "mangaTransBtnScale")
        val progress = if (totalPages > 0) (donePages.toFloat() / totalPages).coerceIn(0f, 1f) else 0f
        val smoothProgress by animateFloatAsState(progress, tween(450), label = "mangaTransProg")
        val spinTransition = rememberInfiniteTransition(label = "mangaTransSpin")
        val spin by spinTransition.animateFloat(
            initialValue = 0f, targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "spin"
        )

        AnimatedVisibility(
            visible = visible || dragging,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .offset { IntOffset(posX.roundToInt(), posY.roundToInt()) }
        ) {
            Box(contentAlignment = Alignment.BottomCenter) {
                Box(
                    modifier = Modifier
                        .size(btnSize)
                        .scale(scale)
                        .playerGlassSurface(getEffectiveGlassBg(), getEffectiveGlassBorder(), CircleShape)
                        .then(
                            if (dragging || active) Modifier.border(1.3.dp, AccentSkyBlue.copy(alpha = if (dragging) 0.95f else 0.7f), CircleShape)
                            else Modifier
                        )
                        .pointerInput(minX, maxX, minY, maxY) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    dragging = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDragEnd = {
                                    dragging = false
                                    val xFrac = if (maxX > minX) ((posX - minX) / (maxX - minX)).coerceIn(0f, 1f) else 1f
                                    val yFrac = if (maxY > minY) ((posY - minY) / (maxY - minY)).coerceIn(0f, 1f) else 0f
                                    onPositionSaved(xFrac, yFrac)
                                },
                                onDragCancel = { dragging = false },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    posX = (posX + dragAmount.x).coerceIn(minX, maxX)
                                    posY = (posY + dragAmount.y).coerceIn(minY, maxY)
                                }
                            )
                        }
                        .clickable(enabled = !dragging, onClick = onClick),
                    contentAlignment = Alignment.Center
                ) {
                    if (translating) {
                        Canvas(modifier = Modifier.size(btnSize - 4.dp)) {
                            val strokeW = 2.4.dp.toPx()
                            val arcSize = Size(size.width - strokeW, size.height - strokeW)
                            val topLeft = Offset(strokeW / 2f, strokeW / 2f)
                            val stroke = Stroke(strokeW, cap = StrokeCap.Round)
                            drawArc(AccentSkyBlue.copy(alpha = 0.2f), 0f, 360f, false, topLeft, arcSize, style = stroke)
                            drawArc(AccentSkyBlue, -90f, 360f * smoothProgress, false, topLeft, arcSize, style = stroke)
                            drawArc(AccentSkyBlue.copy(alpha = 0.55f), spin - 90f, 32f, false, topLeft, arcSize, style = stroke)
                        }
                    }
                    StyledIcon(
                        drawableRes = R.drawable.viaura_aitranslate,
                        contentDescription = if (translating) "Stop manga translation" else "Translate manga",
                        tint = if (active || translating) AccentSkyBlue else GlassIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (translating && totalPages > 0) {
                    Text(
                        text = "$donePages/$totalPages",
                        color = AccentSkyBlue,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .offset(y = 14.dp)
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}
