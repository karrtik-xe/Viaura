package com.example.ui.screens

import com.example.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.runtime.getValue
import com.example.ui.components.StyledIcon
import com.example.ui.components.cardBounceClick
import com.example.player.VideoFilterPreset
import com.example.ui.state.PlayerControlId
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.isActive

/**
 * Composable switch mapping each PlayerControlId to its dynamic top/bottom/center control button or pill widget.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

@Composable
internal fun PlayerOverlayDynamicControlItem(controlId: PlayerControlId, props: VideoPlayerOverlayProps, state: VideoPlayerOverlayState) {
        when (controlId) {
            PlayerControlId.CAST -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_screencast,
                    contentDescription = "Cast",
                    onClick = {
                        state.notifyInteraction()
                        // No Wi-Fi: the old system screen mirroring opens straight away; otherwise TVs are searched first
                        if (DlnaCast.hasWifi(state.context)) state.showCastSheet = true
                        else openSystemCastPicker(state.context) { msg -> state.notifyAction(msg) }
                    }
                )
            }
            PlayerControlId.PLAYBACK_SHARE -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_playback_share,
                    contentDescription = "Playback Share",
                    onClick = {
                        state.notifyInteraction()
                        state.notifyAction("Playback Share")
                    }
                )
            }
            PlayerControlId.CHAPTER -> {
                AnimatedVisibility(
                    visible = !props.hideTrackButtons && props.chapters.isNotEmpty(),
                    enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.88f, animationSpec = tween(240, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(140, easing = FastOutSlowInEasing))
                ) {
                    ChapterPillButton(
                        chapterLabel = state.chapterDisplayLabel,
                        chapters = props.chapters,
                        currentPositionMs = props.currentPositionMs,
                        onSeekToChapter = props.onSeekToChapter,
                        onOpenDialog = {
                            state.notifyInteraction()
                            state.openRootPanel(PlayerPanelType.CHAPTERS)
                        },
                        notifyInteraction = { state.notifyInteraction() },
                        notifyAction = { msg -> state.notifyAction(msg) }
                    )
                }
            }
            PlayerControlId.DECODER -> {
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .playerGlassSurface(getEffectiveGlassBg(), getEffectiveGlassBorder(), RoundedCornerShape(22.dp))
                        .cardBounceClick(scaleDown = 0.94f) {
                            state.notifyInteraction()
                            val nextDec = when (props.decoderMode) {
                                DecoderMode.AUTO -> DecoderMode.HW_PLUS
                                DecoderMode.HW_PLUS -> DecoderMode.HW
                                DecoderMode.HW -> DecoderMode.SW
                                DecoderMode.SW -> DecoderMode.AUTO
                            }
                            props.onDecoderModeChange(nextDec)
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StyledIcon(
                            drawableRes = R.drawable.viaura_cpu,
                            contentDescription = "Decoder",
                            tint = GlassIconTint,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = props.decoderMode.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = GlassIconTint
                        )
                    }
                }
            }
            PlayerControlId.AUDIO_TRACK -> {
                val trackReady = !props.hideTrackButtons
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_song,
                    contentDescription = "Audio Track",
                    isActive = props.audioTracks.any { it.isSelected || it.id == props.selectedAudioTrackId },
                    enabled = trackReady,
                    modifier = trackButtonRevealModifier(trackReady),
                    onClick = {
                        state.notifyInteraction()
                        state.openRootPanel(PlayerPanelType.AUDIO_TRACK)
                    }
                )
            }
            PlayerControlId.SUBTITLES -> {
                val trackReady = !props.hideTrackButtons
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_subtitles,
                    contentDescription = "Subtitles",
                    isActive = props.selectedSubtitleTrackId != 0 && props.isSubtitleVisible,
                    enabled = trackReady,
                    modifier = trackButtonRevealModifier(trackReady),
                    onClick = {
                        state.notifyInteraction()
                        state.openRootPanel(PlayerPanelType.SUBTITLE_TRACK)
                    }
                )
            }
            PlayerControlId.PLAYER_LAYOUT -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_widget_5,
                    contentDescription = "Player Layout",
                    onClick = {
                        state.notifyInteraction()
                        state.openRootPanel(PlayerPanelType.PLAYER_LAYOUT)
                    }
                )
            }
            PlayerControlId.MORE_OPTIONS -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_menu_dots,
                    contentDescription = "More Options",
                    onClick = {
                        state.notifyInteraction()
                        state.openRootPanel(PlayerPanelType.MORE_MENU)
                    }
                )
            }
            PlayerControlId.AUDIO_ONLY -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_headphones_round,
                    contentDescription = "Audio-Only Mode",
                    isActive = props.isAudioOnly,
                    onClick = {
                        state.notifyInteraction()
                        props.onAudioOnlyChange(!props.isAudioOnly)
                    }
                )
            }
            PlayerControlId.LOCK_SCREEN -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_lock_unlocked,
                    contentDescription = "Lock Screen",
                    onClick = {
                        state.dismissCurrentPanel()
                        state.isScreenLocked = true
                        state.areControlsVisible = true
                        state.lastInteractionTime = System.currentTimeMillis()
                        state.notifyAction("Screen locked")
                    }
                )
            }
            PlayerControlId.SCREEN_ROTATION -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_smartphone_rotate_orientation,
                    contentDescription = "Rotate Screen",
                    onClick = {
                        state.notifyInteraction()
                        props.onToggleOrientation()
                    }
                )
            }
            PlayerControlId.PLAYBACK_SPEED -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_speed,
                    contentDescription = "Playback Speed",
                    isActive = props.playbackSpeed != 1.0,
                    onClick = {
                        state.notifyInteraction()
                        state.openRootPanel(PlayerPanelType.SPEED)
                    }
                )
            }
            PlayerControlId.REPEAT_MODE -> {
                FloatingCircleButton(
                    drawableRes = if (props.repeatMode == PlayerRepeatMode.ONE) R.drawable.viaura_repeat_one else R.drawable.viaura_repeat,
                    contentDescription = "Repeat Mode",
                    isActive = props.repeatMode != PlayerRepeatMode.OFF,
                    onClick = {
                        state.notifyInteraction()
                        val nextRpt = when (props.repeatMode) {
                            PlayerRepeatMode.OFF -> PlayerRepeatMode.ONE
                            PlayerRepeatMode.ONE -> PlayerRepeatMode.ALL
                            PlayerRepeatMode.ALL -> PlayerRepeatMode.OFF
                        }
                        props.onRepeatModeChange(nextRpt)
                    }
                )
            }
            PlayerControlId.SHUFFLE -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_shuffle,
                    contentDescription = "Shuffle",
                    isActive = props.isShuffle,
                    onClick = {
                        state.notifyInteraction()
                        props.onShuffleChange(!props.isShuffle)
                    }
                )
            }
            PlayerControlId.AB_LOOP -> {
                AbLoopInlineMorphButton(
                    isExpanded = state.isAbInlineExpanded,
                    onToggleExpand = {
                        state.isAbInlineExpanded = !state.isAbInlineExpanded
                        if (state.isAbInlineExpanded) state.isCameraMorphExpanded = false
                    },
                    loopPointA = props.loopPointA,
                    loopPointB = props.loopPointB,
                    currentPositionMs = props.currentPositionMs,
                    onSetPointA = { ptA ->
                        props.onSetLoopPointA(ptA)
                    },
                    onSetPointB = { ptB ->
                        props.onSetLoopPointB(ptB)
                    },
                    onClearLoop = {
                        props.onClearLoop()
                    },
                    notifyInteraction = {
                        state.notifyInteraction()
                    }
                )
            }
            PlayerControlId.FRAME_NAVIGATION -> {
                CameraFrameCaptureInlineMorphButton(
                    isExpanded = state.isCameraMorphExpanded,
                    onToggleExpand = {
                        state.isCameraMorphExpanded = !state.isCameraMorphExpanded
                        if (state.isCameraMorphExpanded) state.isAbInlineExpanded = false
                    },
                    currentPositionMs = props.currentPositionMs,
                    durationMs = props.durationMs,
                    isPlaying = props.isPlaying,
                    onPlayPauseToggle = props.onPlayPauseToggle,
                    onSeekTo = props.onSeekTo,
                    onTakeScreenshot = props.onTakeScreenshot,
                    notifyInteraction = {
                        state.notifyInteraction()
                    }
                )
            }
            PlayerControlId.VIDEO_ZOOM -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_magnifer_zoom_in,
                    contentDescription = "Video Zoom",
                    isActive = props.videoZoomScale != 1.0f || props.isPanAndZoomEnabled,
                    onClick = {
                        state.notifyInteraction()
                        state.openRootPanel(PlayerPanelType.VIDEO_ZOOM)
                    }
                )
            }
            PlayerControlId.PIP -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_pip,
                    contentDescription = "Picture in Picture",
                    onClick = {
                        state.notifyInteraction()
                        props.onTogglePiP()
                    }
                )
            }
            PlayerControlId.ASPECT_RATIO -> {
                val nextMode = props.aspectRatioMode.next()
                FloatingCircleButton(
                    drawableRes = nextMode.iconRes,
                    contentDescription = "Display Mode: Switch to ${nextMode.label}",
                    isActive = props.aspectRatioMode != AspectRatioMode.FIT,
                    onClick = {
                        state.notifyInteraction()
                        props.onAspectRatioChange(nextMode)
                    }
                )
            }
            PlayerControlId.FLIP_VERTICAL -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_flip_vertical,
                    contentDescription = if (props.isVideoFlippedVertically) "Flip Vertical: Restore" else "Flip Vertical",
                    isActive = props.isVideoFlippedVertically,
                    onClick = {
                        state.notifyInteraction()
                        props.onToggleVideoFlipVertical()
                    }
                )
            }
            PlayerControlId.MIRROR_RIGHT -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_mirror_right,
                    contentDescription = if (props.isVideoMirrored) "Mirror Right: Active" else "Mirror Right",
                    isActive = props.isVideoMirrored,
                    onClick = {
                        state.notifyInteraction()
                        props.onMirrorVideoRight()
                    }
                )
            }
            PlayerControlId.MIRROR_LEFT -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_mirror_left,
                    contentDescription = "Mirror Left",
                    onClick = {
                        state.notifyInteraction()
                        props.onMirrorVideoLeft()
                    }
                )
            }
            PlayerControlId.VIDEO_EQ -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_video_setting,
                    contentDescription = "Video Equalizer",
                    isActive = props.videoFilterPreset != VideoFilterPreset.NONE || !props.manualVideoAdjustments.isNeutral(),
                    onClick = {
                        state.notifyInteraction()
                        state.openRootPanel(PlayerPanelType.VIDEO_SETTING_FILTER)
                    }
                )
            }
            PlayerControlId.PITCH_CORRECTION -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_translation,
                    contentDescription = "Pitch Correction",
                    isActive = props.isPitchCorrectionEnabled,
                    onClick = {
                        state.notifyInteraction()
                        props.onTogglePitchCorrection(!props.isPitchCorrectionEnabled)
                    }
                )
            }
            PlayerControlId.AMBIENCE -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_ambience,
                    contentDescription = if (props.isAmbienceEnabled) "Ambience Mode: On" else "Ambience Mode: Off",
                    isActive = props.isAmbienceEnabled,
                    onClick = {
                        state.notifyInteraction()
                        props.onToggleAmbience(!props.isAmbienceEnabled)
                    }
                )
            }
            PlayerControlId.PLAYLIST -> {
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_library,
                    contentDescription = "Playlist",
                    onClick = {
                        state.notifyInteraction()
                        state.openRootPanel(PlayerPanelType.PLAYLIST)
                    }
                )
            }
            PlayerControlId.SKIP_BACKWARD -> {
                val jumpSec = props.playerSettings.customSkipDuration.coerceIn(1, 600)
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_rewind_back,
                    contentDescription = "Skip Back ${jumpSec}s",
                    onClick = {
                        state.notifyInteraction()
                        val target = (props.currentPositionMs - jumpSec * 1000L).coerceAtLeast(0L)
                        props.onSeekTo(target)
                        state.notifyAction("-${jumpSec}s")
                    }
                )
            }
            PlayerControlId.SKIP_FORWARD -> {
                val jumpSec = props.playerSettings.customSkipDuration.coerceIn(1, 600)
                FloatingCircleButton(
                    drawableRes = R.drawable.viaura_rewind_forward,
                    contentDescription = "Skip Forward ${jumpSec}s",
                    onClick = {
                        state.notifyInteraction()
                        val end = if (props.durationMs > 0L) props.durationMs else Long.MAX_VALUE
                        val target = (props.currentPositionMs + jumpSec * 1000L).coerceAtMost(end)
                        props.onSeekTo(target)
                        state.notifyAction("+${jumpSec}s")
                    }
                )
            }
        }
    }

@Composable
private fun trackButtonRevealModifier(visible: Boolean): Modifier {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "TrackButtonAlpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.88f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "TrackButtonScale"
    )
    return Modifier.graphicsLayer {
        this.alpha = alpha
        scaleX = scale
        scaleY = scale
    }
}
