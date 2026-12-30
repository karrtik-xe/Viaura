package com.example.ui.screens

import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.liquidGlassBorderBrush
import com.example.ui.components.liquidGlassSheenBrush
import com.example.ui.components.ViauraExpressiveLoadingIndicator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.player.AudioPlaybackManager
import com.example.player.AudioRepeatMode
import com.example.domain.lyrics.Lyrics
import com.example.ui.components.rememberExpressiveToggleShape
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.InteractiveAudioScrubber
import com.example.ui.components.StyledIcon
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue


/**
 * Seekbar scrubber, transport playback buttons, shuffle/repeat & speed/EQ/queue row for [AudioPlayerScreen].
 * Feature: Full-screen audio player UI (`AudioPlayerScreen`).
 * Entry point: `audio/ui/AudioPlayerFullScreen.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
@Composable
internal fun AudioPlayerScreenState.AudioPlayerControlsSection() {
    Spacer(modifier = Modifier.height(6.dp))

    // PROGRESS BAR & TIME LABELS WITH TOUCH-AND-HOLD EXPANSION
    InteractiveAudioScrubber(
        currentPositionMs = positionMs,
        durationMs = durationMs,
        onSeekTo = { targetMs ->
            AudioPlaybackManager.seekTo(targetMs)
        },
        isDark = isDark,
        activeTrackColor = AccentSkyBlue,
        inactiveTrackColor = if (isDark) Neutral.D334155 else Neutral.E2E8F0,
        textColor = secondaryText,
        loopPointA = loopPointA,
        loopPointB = loopPointB,
        isABLoopActive = isABLoopActive,
        isPlaying = isPlaying,
        playbackSpeed = playbackSpeed,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { artScrubTopPx = it.positionInWindow().y }
            // slide down on the seek bar while the lyrics are open -> full-screen lyrics
            .then(if (isLyricsViewExpanded && !isLandscapeLayout) Modifier.slideDownForFullScreenLyrics(zoneFromBottom = null) {
                lyricsManualControl = true
                lyricsImmersive = true
                lyricsFullScreen = true
            } else Modifier)
    )

    Spacer(modifier = Modifier.height(10.dp))

    // -------------------------------------------------------------
    // 1. MAIN PLAYBACK CONTROLS: Prev, [-Xs], Big Play/Pause, [+Xs], Next
    // -------------------------------------------------------------
    val expressiveControls = LocalMaterial3Expressive.current
    val showSkipButtons = playerSettings.audioPlayerShowSkipButtons
    val skipStepSec = playerSettings.audioPlayerSkipSeconds.coerceIn(5, 60)
    val skipStepMs = skipStepSec * 1000L
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = if (expressiveControls) {
            Arrangement.spacedBy(if (showSkipButtons) 8.dp else 16.dp)
        } else {
            if (showSkipButtons) Arrangement.SpaceBetween else Arrangement.SpaceEvenly
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Previous Track
        Box(
            modifier = Modifier
                .testTag("audio_player_prev_button")
                .size(48.dp)
                .liquidGlassOr(CircleShape, isDark, elevation = 6.dp) { clip(CircleShape) }
                .clickable { AudioPlaybackManager.skipPrevious(context) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.viaura_arrow_left_solid),
                contentDescription = "Previous Track",
                tint = primaryText,
                modifier = Modifier.size(26.dp)
            )
        }

        // Rewind Skip Shortcut (configurable in Settings > Audio > Audio Player)
        if (showSkipButtons) {
            Box(
                modifier = Modifier
                    .testTag("audio_player_replay_10_button")
                    .size(48.dp)
                    .liquidGlassOr(CircleShape, isDark, elevation = 6.dp) { clip(CircleShape) }
                    .clickable { AudioPlaybackManager.seekRelative(-skipStepMs) },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Default.FastRewind,
                    contentDescription = "Rewind $skipStepSec Seconds",
                    tint = primaryText,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        // Primary Play / Pause Button (Large Prominent Accent Circle).
        // Material 3 UI style: wide pill while paused, rounded square while playing. Original: circle.
        val playShape = rememberExpressiveToggleShape(isPlaying, 68.dp, 26.dp)
        Box(
            modifier = Modifier
                .testTag("audio_player_play_pause_button")
                .then(if (expressiveControls) Modifier.weight(1f).height(68.dp) else Modifier.size(68.dp))
                .shadow(
                    elevation = 14.dp,
                    shape = playShape,
                    ambientColor = AccentSkyBlue.copy(alpha = 0.55f),
                    spotColor = AccentSkyBlue.copy(alpha = 0.7f)
                )
                .clip(playShape)
                .background(AccentGradient)
                .then(
                    if (LocalLiquidGlass.current) {
                        Modifier
                            .background(liquidGlassSheenBrush(true))
                            .border(1.2.dp, liquidGlassBorderBrush(true), playShape)
                    } else Modifier
                )
                .clickable(enabled = !isBuffering) { AudioPlaybackManager.togglePlayPause(context) },
            contentAlignment = Alignment.Center
        ) {
            if (isBuffering) {
                ViauraExpressiveLoadingIndicator(
                    size = 38.dp,
                    isDark = true,
                    transparentBg = true
                )
            } else {
                Icon(
                    painter = painterResource(
                        id = if (isPlaying) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid
                    ),
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        // Forward Skip Shortcut (configurable in Settings > Audio > Audio Player)
        if (showSkipButtons) {
            Box(
                modifier = Modifier
                    .testTag("audio_player_forward_10_button")
                    .size(48.dp)
                    .liquidGlassOr(CircleShape, isDark, elevation = 6.dp) { clip(CircleShape) }
                    .clickable { AudioPlaybackManager.seekRelative(skipStepMs) },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Default.FastForward,
                    contentDescription = "Forward $skipStepSec Seconds",
                    tint = primaryText,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        // Next Track
        Box(
            modifier = Modifier
                .testTag("audio_player_next_button")
                .size(48.dp)
                .liquidGlassOr(CircleShape, isDark, elevation = 6.dp) { clip(CircleShape) }
                .clickable { AudioPlaybackManager.skipNext(context) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.viaura_arrow_right_solid),
                contentDescription = "Next Track",
                tint = primaryText,
                modifier = Modifier.size(26.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // -------------------------------------------------------------
    // 2. BOTTOM ISLANDS ROW:
    //    - Left Island: Equalizer circular container (52dp)
    //    - Center Island: Capsule container with 5 buttons
    //    - Right Island: Queue / Playlist circular container (52dp)
    // -------------------------------------------------------------
    val islandBg = if (isDark) {
        Neutral.D1E293B.copy(alpha = (0.70f + 0.25f * alphaFactor).coerceIn(0.60f, 0.95f))
    } else {
        Neutral.E2E8F0.copy(alpha = (0.80f + 0.18f * alphaFactor).coerceIn(0.70f, 0.98f))
    }
    val islandBorder = if (isDark) AccentSkyBlue.copy(alpha = 0.20f) else AccentSkyBlueStrong.copy(alpha = 0.18f)

    val abExpanded = showABControlsBar && !(isABLoopActive && loopPointA != null && loopPointB != null)
    val abPillWidth by animateDpAsState(
        targetValue = if (abExpanded) 132.dp else 36.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
        label = "AudioAbInlinePillWidth"
    )
    val capsuleItemGap by animateDpAsState(
        targetValue = if (abExpanded) 6.dp else 10.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "AudioCapsuleGap"
    )
    val capsuleHPad by animateDpAsState(
        targetValue = if (abExpanded) 8.dp else 12.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "AudioCapsulePad"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)),
        horizontalArrangement = if (abExpanded) Arrangement.Center else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Island 1 (Left): Equalizer Button — smoothly hides while inline A-B pill is expanded
        AnimatedVisibility(
            visible = !abExpanded,
            enter = fadeIn(tween(200)) + expandHorizontally(animationSpec = tween(240), expandFrom = Alignment.Start),
            exit = fadeOut(tween(150)) + shrinkHorizontally(animationSpec = tween(200), shrinkTowards = Alignment.Start)
        ) {
            val eqShape = rememberExpressiveToggleShape(equalizerEnabled, 52.dp, 18.dp)
            Box(
                modifier = Modifier
                    .testTag("audio_player_eq_button")
                    .size(52.dp)
                    .liquidGlassOr(eqShape, isDark, elevation = 8.dp) {
                        this
                            .clip(eqShape)
                            .background(islandBg)
                            .border(1.dp, islandBorder, eqShape)
                    }
                    .clickable { showEqualizerSheet = true },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    drawableRes = R.drawable.viaura_equalizer,
                    contentDescription = "Equalizer",
                    tint = if (equalizerEnabled) Color.White else primaryText,
                    modifier = Modifier.size(25.dp).activeGradientIcon(equalizerEnabled)
                )
            }
        }

        // Island 2 (Center): ONE single capsule for both UI styles (Original + Material 3)
        Box(
            modifier = Modifier
                .liquidGlassOr(RoundedCornerShape(26.dp), isDark, elevation = 8.dp) {
                    this
                        .clip(RoundedCornerShape(26.dp))
                        .background(islandBg)
                        .border(1.dp, islandBorder, RoundedCornerShape(26.dp))
                }
                .padding(horizontal = capsuleHPad, vertical = 7.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(capsuleItemGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Shuffle Button
                val shuffleShape = rememberExpressiveToggleShape(isShuffle, 36.dp, 12.dp)
                Box(
                    modifier = Modifier
                        .testTag("audio_player_shuffle_button")
                        .size(if (abExpanded) 32.dp else 36.dp)
                        .clip(shuffleShape)
                        .clickable { AudioPlaybackManager.toggleShuffle() },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (isShuffle) Color.White else secondaryText,
                        modifier = Modifier.size(if (abExpanded) 20.dp else 23.dp).activeGradientIcon(isShuffle)
                    )
                }

                // Repeat Mode Button
                val repeatShape = rememberExpressiveToggleShape(repeatMode != AudioRepeatMode.OFF, 36.dp, 12.dp)
                Box(
                    modifier = Modifier
                        .testTag("audio_player_repeat_button")
                        .size(if (abExpanded) 32.dp else 36.dp)
                        .clip(repeatShape)
                        .clickable { AudioPlaybackManager.toggleRepeat() },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = if (repeatMode == AudioRepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        contentDescription = repeatMode.label,
                        tint = if (repeatMode != AudioRepeatMode.OFF) Color.White else secondaryText,
                        modifier = Modifier.size(if (abExpanded) 20.dp else 23.dp).activeGradientIcon(repeatMode != AudioRepeatMode.OFF)
                    )
                }

                // Inline A-B Loop Pill (Video Player style [ A | × | B ] when expanded)
                val abLoopHighlighted = isABLoopActive || loopPointA != null
                val abLoopShape = rememberExpressiveToggleShape(abLoopHighlighted && !abExpanded, 36.dp, 12.dp)
                val pillShape = if (abExpanded) RoundedCornerShape(18.dp) else abLoopShape
                Box(
                    modifier = Modifier
                        .testTag("audio_player_ab_loop_button")
                        .height(36.dp)
                        .width(abPillWidth)
                        .then(
                            if (abExpanded) {
                                Modifier
                                    .clip(pillShape)
                                    .background(if (isDark) Color(0x33FFFFFF) else Color(0x18000000))
                                    .border(
                                        1.dp,
                                        if (isDark) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.14f),
                                        pillShape
                                    )
                            } else {
                                Modifier.clip(pillShape)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (!abExpanded) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight()
                                .clickable {
                                    if (isABLoopActive && loopPointA != null && loopPointB != null) {
                                        AudioPlaybackManager.clearABLoop()
                                        showABControlsBar = false
                                    } else {
                                        AudioPlaybackManager.setLoopPointA(effectivePosition)
                                        showABControlsBar = true
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.viaura_ab_loop),
                                contentDescription = "A-B Loop",
                                tint = if (abLoopHighlighted) Color.White else secondaryText,
                                modifier = Modifier.size(23.dp).activeGradientIcon(abLoopHighlighted)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight()
                                .padding(horizontal = 3.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val isASet = loopPointA != null
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isASet) AccentGradient
                                        else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                    )
                                    .clickable { AudioPlaybackManager.setLoopPointA(effectivePosition) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "A",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isASet) Color.White else primaryText
                                )
                            }

                            Spacer(modifier = Modifier.width(3.dp))

                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color(0xFF1E293B) else Color(0xFFE5E7EB))
                                    .border(
                                        1.dp,
                                        if (isDark) Color.White.copy(alpha = 0.25f) else Color(0x33000000),
                                        CircleShape
                                    )
                                    .clickable {
                                        AudioPlaybackManager.clearABLoop()
                                        showABControlsBar = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "✕",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color.White else Color(0xFF1E293B)
                                )
                            }

                            Spacer(modifier = Modifier.width(3.dp))

                            val isBSet = loopPointB != null
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isBSet) AccentGradient
                                        else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                    )
                                    .clickable {
                                        AudioPlaybackManager.setLoopPointB(effectivePosition)
                                        showABControlsBar = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "B",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isBSet) Color.White else primaryText
                                )
                            }
                        }
                    }
                }

                // Lyrics Viewer Button
                val lyricsShape = rememberExpressiveToggleShape(isLyricsViewExpanded || track.hasLyrics, 36.dp, 12.dp)
                Box(
                    modifier = Modifier
                        .testTag("audio_player_lyrics_button")
                        .size(if (abExpanded) 32.dp else 36.dp)
                        .clip(lyricsShape)
                        .clickable {
                            isLyricsViewExpanded = !isLyricsViewExpanded
                        },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_lyrice,
                        contentDescription = "Lyrics",
                        tint = if (isLyricsViewExpanded || track.hasLyrics) Color.White else secondaryText,
                        modifier = Modifier.size(if (abExpanded) 20.dp else 23.dp).activeGradientIcon(isLyricsViewExpanded || track.hasLyrics)
                    )
                }

                // Headphone Spatial Button
                val headphoneShape = rememberExpressiveToggleShape(isHeadphoneSurroundActive, 36.dp, 12.dp)
                Box(
                    modifier = Modifier
                        .testTag("audio_player_headphone_button")
                        .size(if (abExpanded) 32.dp else 36.dp)
                        .clip(headphoneShape)
                        .clickable {
                            isHeadphoneSurroundActive = !isHeadphoneSurroundActive
                            statusToastMessage = if (isHeadphoneSurroundActive) "Headphone Spatial Mode Enabled" else "Headphone Spatial Mode Disabled"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Headphones,
                        contentDescription = "Headphone Surround",
                        tint = if (isHeadphoneSurroundActive) Color.White else secondaryText,
                        modifier = Modifier.size(if (abExpanded) 20.dp else 23.dp).activeGradientIcon(isHeadphoneSurroundActive)
                    )
                }
            }
        }

        // Island 3 (Right): Queue / Playlist Button — smoothly hides while inline A-B pill is expanded
        AnimatedVisibility(
            visible = !abExpanded,
            enter = fadeIn(tween(200)) + expandHorizontally(animationSpec = tween(240), expandFrom = Alignment.End),
            exit = fadeOut(tween(150)) + shrinkHorizontally(animationSpec = tween(200), shrinkTowards = Alignment.End)
        ) {
            Box(
                modifier = Modifier
                    .testTag("audio_player_queue_button")
                    .size(52.dp)
                    .liquidGlassOr(CircleShape, isDark, elevation = 8.dp) {
                        this
                            .clip(CircleShape)
                            .background(islandBg)
                            .border(1.dp, islandBorder, CircleShape)
                    }
                    .clickable { showQueueSheet = true },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    drawableRes = R.drawable.viaura_audio_track,
                    contentDescription = "Queue",
                    tint = primaryText,
                    modifier = Modifier.size(25.dp)
                )
            }
        }
    }
}
