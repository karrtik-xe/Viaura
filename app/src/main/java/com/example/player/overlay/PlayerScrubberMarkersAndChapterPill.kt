package com.example.ui.screens

import com.example.ui.components.StyledIcon
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import com.example.player.ChapterSkipMarker
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.util.AppHaptics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.abs

/**
 * Seekbar A-B loop & chapter marker canvas renderers, scrubber wave geometry, and tappable chapter pill widget.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal fun drawPlayerScrubberLoopMarkers(
    drawScope: DrawScope,
    w: Float,
    centerY: Float,
    trackH: Float,
    durationMs: Long,
    loopPointA: Long?,
    loopPointB: Long?
) {
    if (durationMs <= 0) return
    val ptA = loopPointA
    val ptB = loopPointB
    if (ptA != null) {
        val fracA = (ptA.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val xA = w * fracA

        if (ptB != null && ptB > ptA) {
            val fracB = (ptB.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            val xB = w * fracB
            // Golden yellow loop interval highlight
            drawScope.drawRoundRect(
                color = Color(0xCCFBBF24),
                topLeft = Offset(xA, centerY - trackH / 2f),
                size = Size((xB - xA).coerceAtLeast(2f), trackH),
                cornerRadius = CornerRadius(1.5f, 1.5f)
            )
            // Bright Yellow Marker Line B
            drawScope.drawRoundRect(
                color = Color(0xFFFFD54F),
                topLeft = Offset(xB - 1.5f, centerY - 8f),
                size = Size(3f, 16f),
                cornerRadius = CornerRadius(1.5f, 1.5f)
            )
        }

        // Bright Yellow Marker Line A
        drawScope.drawRoundRect(
            color = Color(0xFFFFD54F),
            topLeft = Offset(xA - 1.5f, centerY - 8f),
            size = Size(3f, 16f),
            cornerRadius = CornerRadius(1.5f, 1.5f)
        )
    }
}

/**
 * Shape of the wavy seek bar, so chapter segments and dividers can follow the wave: [activeW] is the played part (the wave),
 * in front of it the bar is a straight groove.
 */
internal class ScrubberWaveSpec(val amplitude: Float, val waveLength: Float, val strokeW: Float, val activeW: Float) {
    fun yAt(x: Float, centerY: Float): Float =
        centerY + (kotlin.math.sin((x / waveLength) * 2.0 * Math.PI) * amplitude).toFloat()

    fun slopeAt(x: Float): Float =
        (kotlin.math.cos((x / waveLength) * 2.0 * Math.PI) * amplitude * 2.0 * Math.PI / waveLength).toFloat()
}

/**
 * White divider of a chapter / skip range. It is exactly as tall as the bar (never taller); on the wave it sits on the wave
 * and is tilted with it, so it fits the wavy style.
 */
internal fun drawScrubberDivider(
    drawScope: DrawScope,
    x: Float,
    w: Float,
    centerY: Float,
    trackH: Float,
    wave: ScrubberWaveSpec?
) {
    with(drawScope) {
        val lineW = 1.5.dp.toPx()
        val color = Color(0xE6FFFFFF)
        if (wave != null && x < wave.activeW) {
            val cx = x.coerceIn(0f, w)
            val cy = wave.yAt(cx, centerY)
            val slope = wave.slopeAt(cx)
            val len = kotlin.math.sqrt(1f + slope * slope)
            // normal of the wave: the divider crosses the wave line at a right angle
            val nx = -slope / len
            val ny = 1f / len
            val half = wave.strokeW / 2f
            drawLine(
                color = color,
                start = Offset(cx - nx * half, cy - ny * half),
                end = Offset(cx + nx * half, cy + ny * half),
                strokeWidth = lineW,
                cap = StrokeCap.Butt
            )
        } else {
            drawRoundRect(
                color = color,
                topLeft = Offset((x - lineW / 2f).coerceIn(0f, (w - lineW).coerceAtLeast(0f)), centerY - trackH / 2f),
                size = Size(lineW, trackH),
                cornerRadius = CornerRadius(lineW / 2f, lineW / 2f)
            )
        }
    }
}

internal fun drawPlayerScrubberChapterMarkers(
    drawScope: DrawScope,
    w: Float,
    centerY: Float,
    trackH: Float,
    durationMs: Long,
    skipMarkers: List<com.example.player.ChapterSkipMarker>,
    wave: ScrubberWaveSpec? = null
) {
    if (durationMs <= 0 || skipMarkers.isEmpty()) return
    for (marker in skipMarkers) {
        val fracStart = (marker.startTimeMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val fracEnd = (marker.endTimeMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val startX = w * fracStart
        val endX = w * fracEnd
        val segmentW = (endX - startX).coerceAtLeast(3f)

        // Opening / Intro / Recap: orange, Ending / Outro / Preview: blue. Translucent, so the seek bar colour under the
        // segment (played gradient / groove) stays visible.
        val segColor = when (marker.type) {
            com.example.player.SkipMarkerType.OPENING,
            com.example.player.SkipMarkerType.RECAP,
            com.example.player.SkipMarkerType.PROLOGUE -> Color(0x99F59E0B)
            else -> Color(0x9938BDF8)
        }

        // The segment is exactly as tall as the bar. A segment touching the very start / end of the bar gets a fully round
        // outer corner like the bar itself; inner edges keep the small radius.
        val segH = trackH
        val segTop = centerY - segH / 2f
        val edgeSlop = 1.5f
        val roundStart = startX <= edgeSlop
        val roundEnd = endX >= w - edgeSlop
        val pill = segH / 2f
        val inner = 2f

        // wavy bar: the part over the played wave is drawn along the wave, the rest as a straight block
        val waveEnd = if (wave != null) minOf(endX, wave.activeW) else startX
        val hasWave = wave != null && waveEnd > startX + 0.5f
        if (hasWave && wave != null) {
            with(drawScope) {
                val path = androidx.compose.ui.graphics.Path()
                path.moveTo(startX, wave.yAt(startX, centerY))
                var x = startX
                val step = 2.dp.toPx()
                while (x < waveEnd) {
                    x = minOf(x + step, waveEnd)
                    path.lineTo(x, wave.yAt(x, centerY))
                }
                drawPath(path = path, color = segColor, style = Stroke(width = wave.strokeW, cap = StrokeCap.Butt, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        }
        val rectStart = if (hasWave) waveEnd else startX
        val rectEnd = if (hasWave) endX else startX + segmentW
        if (rectEnd - rectStart > 0.5f) {
            val startCr = CornerRadius(if (roundStart && !hasWave) pill else inner, if (roundStart && !hasWave) pill else inner)
            val endCr = CornerRadius(if (roundEnd) pill else inner, if (roundEnd) pill else inner)
            val segPath = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = rectStart,
                        top = segTop,
                        right = rectEnd,
                        bottom = segTop + segH,
                        topLeftCornerRadius = startCr,
                        bottomLeftCornerRadius = startCr,
                        topRightCornerRadius = endCr,
                        bottomRightCornerRadius = endCr
                    )
                )
            }
            drawScope.drawPath(path = segPath, color = segColor)
        }

        // White dividers at start and end of the range (not on a rounded outer end of the bar)
        if (!roundStart) drawScrubberDivider(drawScope, startX, w, centerY, trackH, wave)
        if (!roundEnd) drawScrubberDivider(drawScope, endX, w, centerY, trackH, wave)
    }
}

internal fun drawPlayerScrubberChapterBoundaries(
    drawScope: DrawScope,
    w: Float,
    centerY: Float,
    trackH: Float,
    durationMs: Long,
    chapters: List<com.example.player.PlayerVideoChapter>,
    wave: ScrubberWaveSpec? = null
) {
    if (durationMs <= 0 || chapters.isEmpty()) return
    for (chapter in chapters) {
        val startMs = chapter.timeMs
        if (startMs > 500L && startMs < durationMs - 500L) {
            val frac = (startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            drawScrubberDivider(drawScope, w * frac, w, centerY, trackH, wave)
        }
    }
}

/**
 * Chapter Pill Button with touch event consumption, single-tap to open chapter sheet,
 * and horizontal swipe gestures:
 * - Swipe Left -> Right: Jump to NEXT chapter (1 chapter forward)
 * - Swipe Right -> Left: Jump to PREVIOUS chapter (1 chapter backward)
 * - Single Tap / Click: Open Chapter Selection Dialog immediately
 * Fully consumes touch events to prevent pass-through to the background video gesture surface.
 */
@Composable
fun ChapterPillButton(
    chapterLabel: String,
    chapters: List<com.example.player.PlayerVideoChapter>,
    currentPositionMs: Long,
    onSeekToChapter: (com.example.player.PlayerVideoChapter) -> Unit,
    onOpenDialog: () -> Unit,
    notifyInteraction: () -> Unit,
    notifyAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveBg = getEffectiveGlassBg()
    val effectiveBorder = getEffectiveGlassBorder()
    val iconTint = GlassIconTint

    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    // Keep updated state references so pointerInput(Unit) is never cancelled during playback
    val currentChaptersState by rememberUpdatedState(chapters)
    val currentPositionState by rememberUpdatedState(currentPositionMs)
    val onSeekToChapterState by rememberUpdatedState(onSeekToChapter)
    val onOpenDialogState by rememberUpdatedState(onOpenDialog)
    val notifyInteractionState by rememberUpdatedState(notifyInteraction)
    val notifyActionState by rememberUpdatedState(notifyAction)

    // Tactile press state for spring bounce micro-interaction
    var isPressed by remember { mutableStateOf(false) }
    val animatedScale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "ChapterButtonScale"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
            }
            .height(44.dp)
            .playerGlassSurface(effectiveBg, effectiveBorder, RoundedCornerShape(22.dp))
            .pointerInput(Unit) {
                val swipeThresholdPx = 18.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isPressed = true
                    notifyInteractionState()

                    val pointerId = down.id
                    var totalDragX = 0f
                    var isSwipeTriggered = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break

                            if (!change.pressed) {
                                // Touch released (UP event)
                                change.consume()
                                isPressed = false
                                if (!isSwipeTriggered) {
                                    // Single click / tap -> open Chapter Sheet immediately
                                    AppHaptics.performTick(view, haptic)
                                    notifyInteractionState()
                                    onOpenDialogState()
                                }
                                break
                            }

                            val dragAmount = change.position.x - change.previousPosition.x
                            totalDragX += dragAmount

                            if (!isSwipeTriggered && kotlin.math.abs(totalDragX) >= swipeThresholdPx) {
                                isSwipeTriggered = true
                                change.consume()
                                notifyInteractionState()
                                AppHaptics.performGestureThreshold(view, haptic)

                                val chList = currentChaptersState
                                val pos = currentPositionState

                                if (chList.isEmpty()) {
                                    notifyActionState("No chapters available in this video")
                                } else {
                                    val sorted = chList.sortedBy { it.timeMs }
                                    val currentIdx = sorted.indexOfLast { pos >= (it.timeMs - 500L) }.coerceAtLeast(0)

                                    if (totalDragX > 0f) {
                                        // User swiped LEFT -> RIGHT: Jump to NEXT chapter (Aage badhna)
                                        if (currentIdx < sorted.size - 1) {
                                            val next = sorted[currentIdx + 1]
                                            onSeekToChapterState(next)
                                            val title = if (next.title.isNotBlank()) next.title else "Chapter ${next.index + 1}"
                                            notifyActionState("Next Chapter: $title")
                                        } else {
                                            val last = sorted.last()
                                            val title = if (last.title.isNotBlank()) last.title else "Chapter ${last.index + 1}"
                                            notifyActionState("Already at last chapter: $title")
                                        }
                                    } else {
                                        // User swiped RIGHT -> LEFT: Jump to PREVIOUS chapter (Piche jana)
                                        if (currentIdx > 0) {
                                            val prev = sorted[currentIdx - 1]
                                            onSeekToChapterState(prev)
                                            val title = if (prev.title.isNotBlank()) prev.title else "Chapter ${prev.index + 1}"
                                            notifyActionState("Previous Chapter: $title")
                                        } else {
                                            val first = sorted[0]
                                            val title = if (first.title.isNotBlank()) first.title else "Chapter 1"
                                            if (pos > first.timeMs + 1500L) {
                                                onSeekToChapterState(first)
                                                notifyActionState("Chapter 1: $title")
                                            } else {
                                                notifyActionState("Already at first chapter: $title")
                                            }
                                        }
                                    }
                                }
                            } else if (isSwipeTriggered) {
                                change.consume()
                            }
                        }
                    } finally {
                        isPressed = false
                    }
                }
            }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StyledIcon(
                imageVector = Icons.Outlined.BookmarkBorder,
                contentDescription = "Chapters",
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = chapterLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = GlassIconTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
            )
        }
    }
}
