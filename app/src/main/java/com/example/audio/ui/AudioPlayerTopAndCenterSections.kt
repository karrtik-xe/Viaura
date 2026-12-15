package com.example.ui.screens

import com.example.ui.theme.Neutral

import android.Manifest
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.ViauraExpressiveLoadingIndicator
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.player.AudioPlaybackManager
import com.example.domain.lyrics.Lyrics
import com.example.ui.components.StyledIcon
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import kotlinx.coroutines.launch


/**
 * Top bar and center artwork / expandable lyrics container sections for [AudioPlayerScreen].
 * Feature: Full-screen audio player UI (`AudioPlayerScreen`).
 * Entry point: `audio/ui/AudioPlayerFullScreen.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
@Composable
internal fun AudioPlayerScreenState.AudioPlayerTopBarSection() {
    // TOP BAR: Down Arrow + "Now Playing" + Notification Icon + Info
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Collapse Button (Down Arrow)
            Box(
                modifier = Modifier
                    .testTag("audio_player_collapse_button")
                    .size(42.dp)
                    .liquidGlassOr(CircleShape, isDark, elevation = 6.dp) {
                        this
                            .clip(CircleShape)
                            .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.7f) else Neutral.E2E8F0.copy(alpha = 0.85f))
                            .border(1.dp, borderColor, CircleShape)
                    }
                    .clickable(onClick = collapseToPortrait),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Collapse Player",
                    tint = primaryText,
                    modifier = Modifier.size(30.dp)
                )
            }

            // Title Header
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isABLoopActive) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(AccentSkyBlue)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "A-B LOOP",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                    }
                }
                if (sleepTimerActive) {
                    Text(
                        text = "Sleep in ${com.example.util.SleepTimerManager.formatCountdown(sleepTimerRemainingMs)}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentSkyBlue
                    )
                }
            }

            // Right Side Actions: Notification Permission toggle + Info Button
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
                    Box(
                        modifier = Modifier
                            .testTag("audio_player_notif_perm_button")
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(AccentSkyBlue.copy(alpha = 0.15f))
                            .border(1.dp, AccentSkyBlue.copy(alpha = 0.4f), CircleShape)
                            .clickable {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = "Enable Notification",
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Info Button (includes Edit ID3 Tags inside Media Info sheet for offline tracks)
                Box(
                    modifier = Modifier
                        .testTag("audio_player_info_button")
                        .size(42.dp)
                        .liquidGlassOr(CircleShape, isDark, elevation = 6.dp) {
                            this
                                .clip(CircleShape)
                                .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.7f) else Neutral.E2E8F0.copy(alpha = 0.85f))
                                .border(1.dp, borderColor, CircleShape)
                        }
                        .clickable { showInfoSheet = true },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Track Info",
                        tint = primaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Notification Permission Request Prompt Banner (if not granted on Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm && showNotifPromptBanner) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentSkyBlue.copy(alpha = 0.12f))
                    .border(1.dp, AccentSkyBlue.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Show player in notification panel",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = primaryText
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AccentSkyBlue)
                            .clickable {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Enable",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { showNotifPromptBanner = false },
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss",
                            tint = secondaryText,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AudioPlayerScreenState.AudioPlayerCenterArtworkSection(
    columnWeightModifier: Modifier = Modifier,
) {
    Spacer(modifier = Modifier.height(4.dp))

    // CENTER CONTAINER: Switch between Artwork and Expanded Lyrics View
    // Supports swipe-up on artwork to show lyrics, swipe-down on lyrics to show artwork
    AnimatedContent(
        targetState = isLyricsViewExpanded,
        modifier = Modifier
            .then(columnWeightModifier)
            .fillMaxWidth(),
        transitionSpec = {
            if (targetState) {
                (fadeIn(animationSpec = tween(280)) + slideInVertically(animationSpec = tween(280)) { it / 4 })
                    .togetherWith(fadeOut(animationSpec = tween(200)) + slideOutVertically(animationSpec = tween(200)) { -it / 4 })
            } else {
                (fadeIn(animationSpec = tween(280)) + slideInVertically(animationSpec = tween(280)) { -it / 4 })
                    .togetherWith(fadeOut(animationSpec = tween(200)) + slideOutVertically(animationSpec = tween(200)) { it / 4 })
            }
        },
        label = "CenterPlayerContent"
    ) { showLyrics ->
        if (!showLyrics) {
            // ARTWORK VIEW: swipe up for lyrics, swipe left/right for next/previous track, double-tap to play/pause
            val artworkSwipeX = remember { Animatable(0f) }
            val swipeArtworkEnabled by rememberUpdatedState(playerSettings.audioPlayerSwipeArtworkToSkip)
            val doubleTapPlayEnabled by rememberUpdatedState(playerSettings.audioPlayerDoubleTapArtworkPlayPause)
            val artPlayScale by animateFloatAsState(
                targetValue = if (!playerSettings.audioPlayerArtworkPulseGlow || isPlaying) 1.0f else 0.94f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                ),
                label = "art_play_scale"
            )
            val artGlowElevation = if (playerSettings.audioPlayerArtworkPulseGlow && isPlaying) {
                (20f + 8f * ((pulseAlpha - 0.5f) * 2f)).dp
            } else 20.dp
            val artGlowColor = if (playerSettings.audioPlayerArtworkPulseGlow && isPlaying) {
                artTop.copy(alpha = if (isDark) 0.50f else 0.30f)
            } else if (isDark) {
                AccentSkyBlue.copy(alpha = 0.35f)
            } else {
                Color.Black.copy(alpha = 0.15f)
            }

            Box(
                modifier = Modifier
                    .then(
                        if (isLandscapeLayout) Modifier.fillMaxSize().padding(vertical = 8.dp)
                        else Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 300.dp)
                    )
                    .padding(horizontal = 16.dp)
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        val swipeThresholdPx = 60.dp.toPx()
                        val fastFlingVx = 700f
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val tracker = VelocityTracker()
                            tracker.addPosition(down.uptimeMillis, down.position)
                            var dx = 0f
                            var dy = 0f
                            var mode = 0 // 0 = undecided, 1 = horizontal track swipe, 2 = vertical lyrics swipe
                            while (true) {
                                val ev = awaitPointerEvent()
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                tracker.addPosition(c.uptimeMillis, c.position)
                                val d = c.positionChange()
                                dx += d.x
                                dy += d.y
                                if (mode == 0 && (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop)) {
                                    mode = if (kotlin.math.abs(dx) > kotlin.math.abs(dy) && swipeArtworkEnabled) 1 else 2
                                }
                                if (mode == 1) {
                                    c.consume()
                                    scope.launch { artworkSwipeX.snapTo(dx.coerceIn(-220.dp.toPx(), 220.dp.toPx())) }
                                } else if (mode == 2 && dy < -25.dp.toPx()) {
                                    c.consume()
                                    isLyricsViewExpanded = true
                                    break
                                }
                                if (!c.pressed) break
                            }
                            if (mode == 1) {
                                val vx = tracker.calculateVelocity().x
                                val goNext = dx < -swipeThresholdPx || vx < -fastFlingVx
                                val goPrev = dx > swipeThresholdPx || vx > fastFlingVx
                                scope.launch {
                                    if (goNext) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        AudioPlaybackManager.skipNext(context)
                                        artworkSwipeX.snapTo(44.dp.toPx())
                                    } else if (goPrev) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        AudioPlaybackManager.skipPrevious(context)
                                        artworkSwipeX.snapTo(-44.dp.toPx())
                                    }
                                    artworkSwipeX.animateTo(
                                        0f,
                                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                                    )
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .sizeIn(
                            maxWidth = if (isLandscapeLayout) 420.dp else 290.dp,
                            maxHeight = if (isLandscapeLayout) 420.dp else 290.dp
                        )
                        .aspectRatio(1f)
                        .graphicsLayer {
                            val drag = artworkSwipeX.value
                            translationX = drag * 0.65f
                            rotationZ = (drag / 42f).coerceIn(-8f, 8f)
                            scaleX = artPlayScale
                            scaleY = artPlayScale
                            alpha = (1f - (kotlin.math.abs(drag) / 600f).coerceIn(0f, 0.45f))
                        }
                        .shadow(
                            elevation = artGlowElevation,
                            shape = RoundedCornerShape(32.dp),
                            ambientColor = artGlowColor,
                            spotColor = artGlowColor
                        )
                        .clip(RoundedCornerShape(32.dp))
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (doubleTapPlayEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        AudioPlaybackManager.togglePlayPause(context)
                                    }
                                }
                            )
                        }
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    if (isDark) Neutral.D1E293B else Neutral.E2E8F0,
                                    if (isDark) Neutral.D0F172A else Neutral.CBD5E1
                                )
                            )
                        )
                        .border(
                            1.5.dp,
                            Brush.linearGradient(
                                listOf(
                                    if (isABLoopActive) AccentSkyBlue else AccentSkyBlue.copy(alpha = 0.6f),
                                    borderColor
                                )
                            ),
                            RoundedCornerShape(32.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = artworkBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.45f)
                                        )
                                    )
                                )
                        )
                    } else {
                        // Disc Glow Effect Fallback
                        Box(
                            modifier = Modifier
                                .size(150.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            AccentSkyBlue.copy(alpha = 0.35f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(AccentGradient),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Filled.Headphones,
                                    contentDescription = "Music Artwork",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = track.format,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentSkyBlue,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    // Swipe up hint pill
                    if (playerSettings.audioPlayerShowLyricsHint) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.50f))
                            .clickable { isLyricsViewExpanded = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyledIcon(
                                drawableRes = R.drawable.viaura_lyrice,
                                contentDescription = null,
                                tint = if (track.hasLyrics) Color(0xFF10B981) else Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Lyrics • Swipe Up",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }
                    }

                    // Swipe left/right track switch pill indicator
                    if (kotlin.math.abs(artworkSwipeX.value) > 28f) {
                        val swipingNext = artworkSwipeX.value < 0f
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.68f))
                                .border(1.dp, AccentSkyBlue.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (swipingNext) "Next Track" else "Previous Track",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    // Rotating refresh/loading animation right in the center of the thumbnail (over album art)
                    if (isBuffering) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            ViauraExpressiveLoadingIndicator(
                                size = 72.dp,
                                isDark = true
                            )
                        }
                    }
                }
            }
        } else {
            // EXPANDED LYRICS VIEW (Above Seek Bar)
            ExpandedLyricsContainer(
                track = track,
                positionMs = positionMs,
                isPlaying = isPlaying,
                playbackSpeed = playbackSpeed,
                replaceWithTranslation = lyricsTranslationReplaceMode,
                isDark = isDark,
                primaryText = primaryText,
                secondaryText = secondaryText,
                borderColor = borderColor,
                onClose = { isLyricsViewExpanded = false },
                onAddLyrics = { showLyricsFilePicker = true },
                onSeekTo = { AudioPlaybackManager.seekTo(it) },
                isSearching = isFetchingLyrics,
                onSearchOnline = { AudioPlaybackManager.searchLyricsOnline(context) },
                lyricsModel = displayedLyricsModel,
                activeProvider = activeLyricsProvider,
                sourceType = lyricsSourceType,
                onPickProvider = { showLyricsProviderPicker = true },
                onTranslate = { showLyricsLanguagePicker = true },
                isTranslating = isTranslatingLyrics,
                isTranslated = showTranslatedLyrics,
                immersive = lyricsImmersive,
                shiftMs = lyricsShiftMs,
                onShiftChange = { updateLyricsShift(it) },
                onBackgroundTap = {
                    lyricsManualControl = true
                    if (lyricsFullScreen) {
                        // leave full screen: the controls come back
                        lyricsFullScreen = false
                        lyricsImmersive = false
                    } else {
                        lyricsImmersive = !lyricsImmersive
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp)
                    // slide down on the strip just above the seek bar -> full-screen lyrics
                    .then(if (isLandscapeLayout) Modifier else Modifier.slideDownForFullScreenLyrics(zoneFromBottom = 64.dp) {
                        lyricsManualControl = true
                        lyricsImmersive = true
                        lyricsFullScreen = true
                    })
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (dragAmount > 25) {
                                if (lyricsFullScreen) {
                                    lyricsFullScreen = false
                                    lyricsManualControl = true
                                    lyricsImmersive = false
                                } else {
                                    isLyricsViewExpanded = false
                                }
                            }
                        }
                    }
            )
        }
    }

}
