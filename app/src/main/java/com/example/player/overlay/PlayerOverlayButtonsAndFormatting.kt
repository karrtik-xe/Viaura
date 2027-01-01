package com.example.ui.screens

import com.example.ui.theme.AccentSkyBlueStrong
import com.example.R
import com.example.ui.components.StyledIcon
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.ui.components.bounceClick
import com.example.ui.components.cardBounceClick
import com.example.ui.components.cardBounceCombinedClick
import com.example.ui.theme.isAppInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.drawWithContent
import com.example.ui.theme.AccentGradient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.isActive
import java.util.Locale

/**
 * Top/bottom edge fade modifiers, active gradient icon modifier, FloatingCircleButton, time formatting, and inline A-B/screenshot morph buttons.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

/**
 * Smoothly fades out top control buttons as they slide beneath the dynamic episode pill
 * on the left and beneath the 3-dot options button on the right.
 * The open area between the episode pill and the 3-dot button is ALWAYS 100% solid/opaque,
 * so controls never fade prematurely before entering the episode pill boundary.
 */
fun Modifier.topBarControlsFadingEdges(
    episodePillWidth: androidx.compose.ui.unit.Dp,
    fadeWidth: androidx.compose.ui.unit.Dp = 36.dp,
    endFadeWidth: androidx.compose.ui.unit.Dp = 52.dp
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val w = size.width
        if (w > 0f) {
            val pillPx = episodePillWidth.toPx()
            val fadePx = fadeWidth.toPx().coerceAtLeast(1f)
            val endPx = endFadeWidth.toPx().coerceAtLeast(1f)

            // Crash guard: the pill can be wider than the available bar (narrow/landscape/odd layouts),
            // so every bound is clamped against [0, w] and kept monotonic. coerceIn(min, max) throws when min > max.
            // Fade symmetrically under BOTH the Back button (left) and the 3-dot More Options button (right)
            // so scrolling content cleanly disappears behind the middle of the 3-dot button too!
            val leftFadeEnd = pillPx.coerceIn(0f, w)
            val leftFadeStart = (pillPx - fadePx).coerceIn(0f, leftFadeEnd)
            val rightFadeEnd = (w - (endPx * 0.42f)).coerceIn(leftFadeEnd, w)
            val rightFadeStart = (rightFadeEnd - fadePx).coerceIn(leftFadeEnd, rightFadeEnd)

            val r1 = (leftFadeStart / w).coerceIn(0f, 1f)
            val r2 = (leftFadeEnd / w).coerceIn(0f, 1f)
            val r3 = (rightFadeStart / w).coerceIn(0f, 1f)
            val r4 = (rightFadeEnd / w).coerceIn(0f, 1f)

            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        r1 to Color.Transparent,
                        r2 to Color.Black,
                        r3 to Color.Black,
                        r4 to Color.Transparent,
                        1f to Color.Transparent
                    )
                ),
                blendMode = BlendMode.DstIn
            )
        }
    }

/** Paints an icon with the App Theme gradient when [active]; otherwise leaves it untouched. */
fun Modifier.activeGradientIcon(active: Boolean): Modifier =
    if (!active) this else this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(brush = AccentGradient, blendMode = BlendMode.SrcIn)
        }

/**
 * Clean floating circular button with frosty glass background and crisp dark icon.
 * Has NO background container behind it, so it floats cleanly on the video surface.
 */
@Composable
fun FloatingCircleButton(
    icon: ImageVector? = null,
    drawableRes: Int? = null,
    customContent: (@Composable () -> Unit)? = null,
    contentDescription: String?,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
    glassBg: Color? = null,
    glassBorder: Color? = null,
    enabled: Boolean = true,
    // ON state of a toggle: the button itself is unchanged, only its icon is painted with the
    // App Theme gradient.
    isActive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveBg = getEffectiveGlassBg(glassBg)
    val effectiveBorder = getEffectiveGlassBorder(glassBorder)
    val iconModifier = Modifier.size(iconSize).activeGradientIcon(isActive)
    // Material 3 UI style: an ON control (e.g. subtitle selected) morphs from a circle into a rounded square.
    // Original UI style keeps the plain circle.
    val buttonShape = com.example.ui.components.rememberExpressiveToggleShape(isActive, size)

    Box(
        modifier = modifier
            .size(size)
            .bounceClick(enabled = enabled, scaleDown = 0.86f, onClick = onClick)
            .playerGlassSurface(effectiveBg, effectiveBorder, buttonShape),
        contentAlignment = Alignment.Center
    ) {
        if (customContent != null) {
            customContent()
        } else if (drawableRes != null) {
            Icon(
                painter = androidx.compose.ui.res.painterResource(id = drawableRes),
                contentDescription = contentDescription,
                tint = GlassIconTint,
                modifier = iconModifier
            )
        } else if (icon != null) {
            StyledIcon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = GlassIconTint,
                modifier = iconModifier
            )

        }
    }
}

fun formatTimeShort(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/**
 * Interactive A-B Repeat Loop button that smoothly expands in-place towards the right.
 * Matches exact UI in Screenshot 1 (collapsed icon) and Screenshot 2 (expanded [ A (✕) B ] pill).
 * Features rich AccentGradient active pills for A and B upon touch.
 */
@Composable
fun AbLoopInlineMorphButton(
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    loopPointA: Long?,
    loopPointB: Long?,
    currentPositionMs: Long,
    onSetPointA: (Long) -> Unit,
    onSetPointB: (Long) -> Unit,
    onClearLoop: () -> Unit,
    notifyInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedWidth by animateDpAsState(
        targetValue = if (isExpanded) 152.dp else 44.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
        label = "AbInlineButtonWidth"
    )

    val isLoopActive = loopPointA != null && loopPointB != null
    val effectiveBg = getEffectiveGlassBg(null)
    val effectiveBorder = getEffectiveGlassBorder(null)
    // Material 3 UI style: a set A-B loop turns the collapsed circle into a rounded square (Original: unchanged)
    val abShape = com.example.ui.components.rememberExpressiveToggleShape(isLoopActive && !isExpanded, 44.dp)

    Box(
        modifier = modifier
            .height(44.dp)
            .width(animatedWidth)
            .playerGlassSurface(
                effectiveBg,
                if (isLoopActive) Color(0x66FBBF24) else effectiveBorder,
                if (com.example.ui.components.LocalMaterial3Expressive.current) abShape else RoundedCornerShape(22.dp),
                highlightBorder = isLoopActive
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!isExpanded) {
            // Collapsed: Clean Circular A-B button with standard matching tool icon
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .cardBounceClick(scaleDown = 0.88f) {
                        notifyInteraction()
                        onToggleExpand()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.viaura_ab_loop),
                    contentDescription = "A-B Repeat Loop",
                    tint = GlassIconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        } else {
            // Expanded: In-line [ A   (✕)   B ] capsule (Screenshot 2) with AccentGradient style
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 3.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // 1. Point A touch button
                val isASet = loopPointA != null
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isASet) AccentGradient
                            else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .cardBounceClick(scaleDown = 0.88f) {
                            notifyInteraction()
                            onSetPointA(currentPositionMs)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "A",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isASet) Color.White else GlassIconTint
                    )
                }

                Spacer(modifier = Modifier.width(3.dp))

                // 2. Middle Close / Reset (✕) circular button (matches light-grey circular badge in Screenshot 2)
                val isDark = isAppInDarkTheme()
                val isLowOpacity = LocalGlassBlurTransparency.current < 25f
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(
                            if (isDark) {
                                if (isLowOpacity) Color(0x33FFFFFF)
                                else {
                                    val factor = (LocalGlassBlurTransparency.current / 100f).coerceIn(0.20f, 1.0f)
                                    if (factor >= 0.99f) Color(0xFF1E293B) else Color(0xFF1E293B).copy(alpha = factor)
                                }
                            } else {
                                if (isLowOpacity) Color(0x55FFFFFF)
                                else {
                                    val factor = (LocalGlassBlurTransparency.current / 100f).coerceIn(0.20f, 1.0f)
                                    if (factor >= 0.99f) Color(0xFFE5E7EB) else Color(0xFFE5E7EB).copy(alpha = factor)
                                }
                            }
                        )
                        .border(
                            1.dp,
                            if (isDark) Color.White.copy(alpha = 0.25f)
                            else if (isLowOpacity) Color(0x66FFFFFF) else Color(0x33000000),
                            CircleShape
                        )
                        .cardBounceClick(scaleDown = 0.88f) {
                            notifyInteraction()
                            onClearLoop()
                            onToggleExpand()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✕",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark || isLowOpacity) Color.White else Color(0xFF1E293B)
                    )
                }

                Spacer(modifier = Modifier.width(3.dp))

                // 3. Point B touch button
                val isBSet = loopPointB != null
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isBSet) AccentGradient
                            else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .cardBounceClick(scaleDown = 0.88f) {
                            notifyInteraction()
                            val targetB = if (loopPointA != null && currentPositionMs <= loopPointA) {
                                loopPointA + 2000L
                            } else {
                                currentPositionMs
                            }
                            onSetPointB(targetB)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "B",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isBSet) Color.White else GlassIconTint
                    )
                }
            }
        }
    }
}

/**
 * Camera Frame Capture Inline Morphing Capsule matching screenshot.
 * Collapsed: Circular Camera Button.
 * Expanded: [ FastRewind (<< 1 Frame)  |  (📷 Capture)  |  FastForward (1 Frame >>) ]
 */
@Composable
fun CameraFrameCaptureInlineMorphButton(
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    currentPositionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    onPlayPauseToggle: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTakeScreenshot: () -> Unit,
    notifyInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedWidth by animateDpAsState(
        targetValue = if (isExpanded) 152.dp else 44.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
        label = "CameraInlineButtonWidth"
    )

    val isDark = isAppInDarkTheme()
    val effectiveBg = getEffectiveGlassBg(null)
    val effectiveBorder = getEffectiveGlassBorder(null)
    val isLowOpacity = LocalGlassBlurTransparency.current < 25f
    val buttonShape = if (isExpanded) RoundedCornerShape(22.dp) else CircleShape

    Box(
        modifier = modifier
            .height(44.dp)
            .width(animatedWidth)
            .playerGlassSurface(
                effectiveBg,
                if (isExpanded) {
                    if (isDark) Color.White.copy(alpha = 0.35f)
                    else if (isLowOpacity) Color.White.copy(alpha = 0.45f)
                    else AccentSkyBlueStrong.copy(alpha = 0.27f)
                } else effectiveBorder,
                buttonShape,
                highlightBorder = isExpanded
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!isExpanded) {
            // Collapsed: Standard Camera Icon matching other 44dp circular buttons
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .cardBounceClick(scaleDown = 0.86f) {
                        notifyInteraction()
                        onToggleExpand()
                    },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                                imageVector = Icons.Outlined.PhotoCamera,
                    contentDescription = "Camera Frame Capture",
                    tint = GlassIconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        } else {
            val frameStepExact = com.example.ui.screens.LocalSubtitleAiOverlayState.current.onStepFrameExact
            // Expanded: In-line [ <<   (📷)   >> ] capsule
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // 1. Previous Frame button (<<)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .cardBounceClick(scaleDown = 0.88f) {
                            notifyInteraction()
                            if (isPlaying) {
                                onPlayPauseToggle()
                            }
                            if (frameStepExact != null) {
                                frameStepExact(-42L)
                            } else {
                                val target = (currentPositionMs - 42L).coerceAtLeast(0L)
                                onSeekTo(target)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                                imageVector = Icons.Filled.FastRewind,
                        contentDescription = "Previous Frame (1 frame step back)",
                        tint = GlassIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(3.dp))

                // 2. Middle Circular Camera / Shutter Capture button
                // Single Tap -> Screenshot capture
                // Long Press (Hold) -> Collapse back to standard single Camera icon
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (isDark) {
                                if (isLowOpacity) Color(0x33FFFFFF) else Color(0xFF1E293B).copy(alpha = 0.85f)
                            } else {
                                if (isLowOpacity) Color(0x55FFFFFF)
                                else Color(0xFFF1F5F9).copy(alpha = 0.95f)
                            }
                        )
                        .border(
                            1.dp,
                            if (isDark) Color.White.copy(alpha = 0.25f)
                            else if (isLowOpacity) Color(0x66FFFFFF) else Color(0x33000000),
                            CircleShape
                        )
                        .cardBounceCombinedClick(
                            scaleDown = 0.86f,
                            onLongClick = {
                                notifyInteraction()
                                onToggleExpand()
                            },
                            onClick = {
                                notifyInteraction()
                                onTakeScreenshot()
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_capture,
                        contentDescription = "Frame Capture",
                        tint = if (isDark || isLowOpacity) Color.White else Color(0xFF0F172A),
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(3.dp))

                // 3. Next Frame button (>>)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .cardBounceClick(scaleDown = 0.88f) {
                            notifyInteraction()
                            if (isPlaying) {
                                onPlayPauseToggle()
                            }
                            if (frameStepExact != null) {
                                frameStepExact(42L)
                            } else {
                                val target = (currentPositionMs + 42L).coerceAtMost(durationMs)
                                onSeekTo(target)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                                imageVector = Icons.Filled.FastForward,
                        contentDescription = "Next Frame (1 frame step forward)",
                        tint = GlassIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Fill gradient shared by the volume and brightness HUD bars. It follows the selected App Theme
 * (Settings > Appearance > APP THEME): secondary colour on top, primary colour at the bottom and a
 * blended middle stop. With the default Dynamic theme it is exactly the original pink / purple /
 * sky-blue gradient.
 */
/** Lowest brightness value of the swipe / HUD: -25% (darker than the phone's minimum screen brightness). */
const val MIN_BRIGHTNESS_VALUE = -0.25f

