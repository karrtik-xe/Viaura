package com.example.ui.screens

import androidx.compose.foundation.layout.BoxScope
import com.example.ai.TrackTranslationStatus
import com.example.subtitles.generate.TrackGenerationStatus
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ripple
import com.example.ui.components.SeekIcon
import com.example.ui.components.StyledIcon
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.key
import com.example.ui.theme.LocalAppFontFamily
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import com.example.ui.theme.AccentSkyBlue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating feedback HUDs for double-tap ripple, swipe seek, pinch zoom, hold speed, brightness/volume pills, translation banner, notification pill, and screen-lock overlay.
 * Feature: Video Player Controls Overlay. Entry point: VideoPlayerOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

@Composable
internal fun BoxScope.PlayerOverlayFeedbackHuds(
    props: VideoPlayerOverlayProps,
    state: VideoPlayerOverlayState
) {
        // -------------------------------------------------------------
        // DOUBLE TAP SEEK WAVE ANIMATIONS & PLAY/PAUSE SPLASH
        // -------------------------------------------------------------
        LaunchedEffect(state.showDoubleTapSeekLeft, state.seekLeftTrigger) {
            if (state.showDoubleTapSeekLeft) {
                delay(650)
                state.showDoubleTapSeekLeft = false
            }
        }
        LaunchedEffect(state.showDoubleTapSeekRight, state.seekRightTrigger) {
            if (state.showDoubleTapSeekRight) {
                delay(650)
                state.showDoubleTapSeekRight = false
            }
        }

        if (props.showDoubleTapSeekFeedback && (state.showDoubleTapSeekLeft || state.doubleTapLeftAlpha.value > 0.005f)) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = if (state.inChannelCard) 18.dp else 40.dp)
                    .graphicsLayer {
                        val a = state.doubleTapLeftAlpha.value
                        alpha = a
                        scaleX = 0.85f + (0.15f * a)
                        scaleY = 0.85f + (0.15f * a)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                SeekIcon(
                    seconds = state.currentSeekFeedbackSeconds,
                    forward = false,
                    trigger = state.seekLeftTrigger,
                    size = if (state.inChannelCard) 26.dp else if (props.isLandscape) 44.dp else 32.dp
                )
            }
        }

        if (props.showDoubleTapSeekFeedback && (state.showDoubleTapSeekRight || state.doubleTapRightAlpha.value > 0.005f)) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = if (state.inChannelCard) 18.dp else 40.dp)
                    .graphicsLayer {
                        val a = state.doubleTapRightAlpha.value
                        alpha = a
                        scaleX = 0.85f + (0.15f * a)
                        scaleY = 0.85f + (0.15f * a)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                SeekIcon(
                    seconds = state.currentSeekFeedbackSeconds,
                    forward = true,
                    trigger = state.seekRightTrigger,
                    size = if (state.inChannelCard) 26.dp else if (props.isLandscape) 44.dp else 32.dp
                )
            }
        }

        // -------------------------------------------------------------
        // GESTURE HUD (Brightness on Left / Volume on Right)
        // -------------------------------------------------------------
        // snapshotFlow instead of a key: the timestamps change on every drag frame and must not force a recomposition by themselves
        LaunchedEffect(Unit) {
            snapshotFlow { state.hudLastInteractedTime }.collectLatest { t ->
                if (t > 0L) {
                    delay(1400)
                    state.showBrightnessHud = false
                    state.showVolumeHud = false
                }
            }
        }

        LaunchedEffect(state.showSwipeSeekHud, state.isSwipeSeekingActive) {
            if (state.showSwipeSeekHud && !state.isSwipeSeekingActive) {
                delay(650)
                state.showSwipeSeekHud = false
            }
        }

        LaunchedEffect(state.showPinchZoomHud, state.isPinchZoomingActive) {
            if (state.showPinchZoomHud && !state.isPinchZoomingActive) {
                delay(650)
                state.showPinchZoomHud = false
            }
        }

        // Brightness HUD
        if (props.showBrightnessSliderOverlay && (state.showBrightnessHud || state.brightnessHudAlpha.value > 0.005f)) {
            val isBrightnessOnRight = props.swapVolumeBrightnessGestures != props.gestureHudOppositeSide
            PlayerBrightnessPillHud(
                brightnessValue = state.hudBrightnessValue,
                onBrightnessDelta = { delta ->
                    val newB = (state.hudBrightnessValue + delta).coerceIn(MIN_BRIGHTNESS_VALUE, 1.0f)
                    state.hudBrightnessValue = newB
                    state.updatedOnBrightnessChange(newB)
                    state.hudLastInteractedTime = System.currentTimeMillis()
                },
                onInteraction = {
                    state.showBrightnessHud = true
                    state.showVolumeHud = false
                    state.hudLastInteractedTime = System.currentTimeMillis()
                },
                isAdjusting = state.isAdjustingBrightness,
                modifier = Modifier
                    .align(if (isBrightnessOnRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .then(
                        if (isBrightnessOnRight) {
                            Modifier.padding(end = if (props.isLandscape) 32.dp else 16.dp)
                        } else {
                            Modifier.padding(start = if (props.isLandscape) 32.dp else 16.dp)
                        }
                    )
                    .graphicsLayer {
                        val a = state.brightnessHudAlpha.value
                        val k = if (state.inChannelCard) 0.62f else 1f
                        alpha = a
                        scaleX = (0.90f + (0.10f * a)) * k
                        scaleY = (0.90f + (0.10f * a)) * k
                    }
            )
        }

        // Volume HUD
        if (props.showVolumeSliderOverlay && (state.showVolumeHud || state.volumeHudAlpha.value > 0.005f)) {
            val isVolumeOnLeft = props.swapVolumeBrightnessGestures != props.gestureHudOppositeSide
            PlayerVolumePillHud(
                volumePercent = state.hudVolumePercent,
                volumeBoostCap = props.volumeBoostCap,
                onVolumeDelta = { delta ->
                    val maxRatio = (props.volumeBoostCap / 100f).coerceIn(1.0f, 2.0f)
                    val newVolRatio = (state.hudVolumePercent + delta).coerceIn(0f, maxRatio)
                    state.hudVolumePercent = newVolRatio
                    if (newVolRatio <= 1.0f) {
                        val newVol = (newVolRatio * state.maxVolume).roundToInt().coerceIn(0, state.maxVolume)
                        if (newVol != state.currentVolume) {
                            state.currentVolume = newVol
                            state.audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, state.currentVolume, 0)
                        }
                        state.updatedOnVolumeBoostChange(100)
                    } else {
                        if (state.currentVolume != state.maxVolume) {
                            state.currentVolume = state.maxVolume
                            state.audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, state.maxVolume, 0)
                        }
                        val boostVal = (newVolRatio * 100).roundToInt().coerceIn(100, props.volumeBoostCap)
                        state.updatedOnVolumeBoostChange(boostVal)
                    }
                    state.hudLastInteractedTime = System.currentTimeMillis()
                },
                onInteraction = {
                    state.showVolumeHud = true
                    state.showBrightnessHud = false
                    state.hudLastInteractedTime = System.currentTimeMillis()
                },
                isAdjusting = state.isAdjustingVolume,
                modifier = Modifier
                    .align(if (isVolumeOnLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .then(
                        if (isVolumeOnLeft) {
                            Modifier.padding(start = if (props.isLandscape) 32.dp else 16.dp)
                        } else {
                            Modifier.padding(end = if (props.isLandscape) 32.dp else 16.dp)
                        }
                    )
                    .graphicsLayer {
                        val a = state.volumeHudAlpha.value
                        val k = if (state.inChannelCard) 0.62f else 1f
                        alpha = a
                        scaleX = (0.90f + (0.10f * a)) * k
                        scaleY = (0.90f + (0.10f * a)) * k
                    }
            )
        }

        // Brightness below 0%: the hardware is already at its minimum, so the picture is darkened further
        // with a black layer (up to 30% at -25%). Touches pass straight through it.
        if (props.brightness < 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (-props.brightness * 1.2f).coerceIn(0f, 0.6f)))
            )
        }

        if (state.isHoldSpeedActive && props.dynamicSpeedOverlayEnabled) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            ) {
                Text(
                    text = "${String.format(Locale.US, "%.2f", state.holdSpeedValue).trimEnd('0').trimEnd('.')}X",
                    color = Color.White,
                    fontSize = if (state.inChannelCard) 20.sp else 32.sp,
                    fontWeight = FontWeight.Black,
                    style = androidx.compose.ui.text.TextStyle(
                        fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = Color.Black.copy(alpha = 0.90f),
                            offset = androidx.compose.ui.geometry.Offset(2f, 2f),
                            blurRadius = 8f
                        )
                    )
                )
            }
        }

        // -------------------------------------------------------------
        // HORIZONTAL SWIPE SEEK NOTIFICATION BANNER (TOP NOTIFICATION STYLE)
        // Replaces the center HUD with the system glass notification UI
        // -------------------------------------------------------------
        AnimatedVisibility(
            visible = state.showSwipeSeekHud,
            enter = fadeIn(animationSpec = tween(160)) + slideInVertically(animationSpec = tween(160), initialOffsetY = { -30 }),
            exit = fadeOut(animationSpec = tween(200)) + slideOutVertically(animationSpec = tween(200), targetOffsetY = { -30 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (state.inChannelCard) 8.dp else if (props.isLandscape) 52.dp else 64.dp)
        ) {
            val trans = LocalGlassBlurTransparency.current
            val factor = (trans / 100f).coerceIn(0.10f, 1.0f)
            val notifBg = Color(0xFF0F172A).copy(alpha = (0.55f + 0.40f * factor).coerceIn(0.45f, 0.95f))
            val notifBorder = Color.White.copy(alpha = (0.15f + 0.35f * factor).coerceIn(0.18f, 0.50f))

            // Text / percentages only change once per displayed value, so cache them instead of
            // rebuilding strings and brushes on every drag frame (this is what made the pill stutter).
            val deltaSecondsKey = state.swipeSeekDeltaMs / 100L
            val deltaText = remember(deltaSecondsKey) {
                val isForward = state.swipeSeekDeltaMs >= 0L
                val totalSec = kotlin.math.abs(state.swipeSeekDeltaMs) / 1000L
                val deltaMin = totalSec / 60
                val deltaSec = totalSec % 60
                if (deltaMin > 0) {
                    "${if (isForward) "+" else "-"}${deltaMin}m ${deltaSec}s"
                } else {
                    "${if (isForward) "+" else "-"}${deltaSec}s"
                }
            }
            val percentText = remember(deltaSecondsKey, props.durationMs) {
                val percentOfVideo = if (props.durationMs > 0) {
                    (kotlin.math.abs(state.swipeSeekDeltaMs).toFloat() / props.durationMs.toFloat() * 100f)
                } else 0f
                String.format(Locale.US, "%.1f%%", percentOfVideo)
            }
            val timeText = remember(state.swipeSeekTargetMs / 1000L, props.durationMs) {
                "${formatTimeShort(state.swipeSeekTargetMs)} / ${formatTimeShort(props.durationMs)}"
            }
            val seekProgress = if (props.durationMs > 0) {
                (state.swipeSeekTargetMs.toFloat() / props.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            // Follows the selected App Theme: theme colour A -> blended middle -> theme colour B.
            val seekGradient = Brush.horizontalGradient(themedHudFillColors().reversed())

            Box(
                modifier = Modifier
                    .playerNotificationGlass(RoundedCornerShape(12.dp), notifBg)
                    .padding(horizontal = 18.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = timeText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = GlassIconTint
                        )
                        Text(
                            text = "[ $deltaText · $percentText ]",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = androidx.compose.ui.text.TextStyle(fontFamily = com.example.ui.theme.LocalAppFontFamily.current, brush = seekGradient)
                        )
                    }

                    // Thin seek progress line
                    Box(
                        modifier = Modifier
                            .width(135.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(GlassIconTint.copy(alpha = 0.22f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(seekProgress)
                                .clip(CircleShape)
                                .background(seekGradient)
                        )
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // PINCH ZOOM NOTIFICATION PILL
        // -------------------------------------------------------------
        AnimatedVisibility(
            visible = props.showZoomLevelFeedback && state.showPinchZoomHud && !state.showSwipeSeekHud,
            enter = fadeIn(animationSpec = tween(120)) + slideInVertically(animationSpec = tween(120), initialOffsetY = { -24 }),
            exit = fadeOut(animationSpec = tween(180)) + slideOutVertically(animationSpec = tween(180), targetOffsetY = { -24 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (state.inChannelCard) 8.dp else if (props.isLandscape) 52.dp else 64.dp)
        ) {
            val trans = LocalGlassBlurTransparency.current
            val factor = (trans / 100f).coerceIn(0.10f, 1.0f)
            val notifBg = Color(0xFF0F172A).copy(alpha = (0.55f + 0.40f * factor).coerceIn(0.45f, 0.95f))
            val pctDelta = ((props.videoZoomScale - 1.0f) * 100f).roundToInt()
            val zoomLabel = when {
                pctDelta < 0 -> "${pctDelta}% · ${String.format(Locale.US, "%.2fx", props.videoZoomScale)}"
                pctDelta > 0 -> "+${pctDelta}% · ${String.format(Locale.US, "%.2fx", props.videoZoomScale)}"
                else -> "100% · 1.00x"
            }
            Box(
                modifier = Modifier
                    .playerNotificationGlass(RoundedCornerShape(12.dp), notifBg)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Zoom $zoomLabel",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassIconTint
                )
            }
        }

        // -------------------------------------------------------------
        // PERSISTENT AI SUBTITLE TRANSLATION BANNER
        // (Visible in player top area independent of active panel, auto-hides when completed/failed)
        // -------------------------------------------------------------
        val activeTranslation = props.translationStatusByTrackId.values
            .filterIsInstance<TrackTranslationStatus.Translating>()
            .firstOrNull()
        val activeGeneration = props.generationStatusByTrackId.values
            .filterIsInstance<TrackGenerationStatus.Generating>()
            .firstOrNull()

        AnimatedVisibility(
            visible = activeTranslation != null || activeGeneration != null,
            enter = fadeIn(animationSpec = tween(160)) + slideInVertically(animationSpec = tween(160), initialOffsetY = { -30 }),
            exit = fadeOut(animationSpec = tween(200)) + slideOutVertically(animationSpec = tween(200), targetOffsetY = { -30 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (props.isLandscape) 14.dp else 20.dp)
        ) {
            if (activeTranslation != null || activeGeneration != null) {
                val trans = LocalGlassBlurTransparency.current
                val factor = (trans / 100f).coerceIn(0.10f, 1.0f)
                val bannerBg = Color(0xFF0F172A).copy(alpha = (0.70f + 0.25f * factor).coerceIn(0.60f, 0.95f))
                val bannerBorder = AccentSkyBlue.copy(alpha = (0.25f + 0.35f * factor).coerceIn(0.25f, 0.60f))

                val bannerPercent = activeTranslation?.progressPercent ?: activeGeneration?.progressPercent ?: 0
                val bannerEta = activeTranslation?.etaSeconds ?: activeGeneration?.etaSeconds
                val bannerText = when {
                    activeTranslation != null && bannerEta != null -> {
                        val etaTxt = if (bannerEta >= 60) "${bannerEta / 60}m ${bannerEta % 60}s" else "${bannerEta}s"
                        "Translating… $bannerPercent% • ~$etaTxt left"
                    }
                    activeTranslation != null -> "Translating… $bannerPercent%"
                    activeGeneration?.isFinalizing == true -> "Finalizing subtitles…"
                    bannerEta != null -> {
                        val etaTxt = if (bannerEta >= 60) "${bannerEta / 60}m ${bannerEta % 60}s" else "${bannerEta}s"
                        "Generating subtitles… $bannerPercent% • ~$etaTxt left"
                    }
                    else -> "Generating subtitles… $bannerPercent%"
                }

                Box(
                    modifier = Modifier
                        .playerNotificationGlass(RoundedCornerShape(20.dp), bannerBg)
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            progress = { (bannerPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.size(13.dp),
                            color = AccentSkyBlue,
                            trackColor = AccentSkyBlue.copy(alpha = 0.2f),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = bannerText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassIconTint,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // CUSTOM SYSTEM GLASS ACTION NOTIFICATION BANNER
        // (Shape: Rounded Rectangle, System Gradient Text, No App Icon,
        //  Transparency controlled by glassBlurTransparency setting)
        // -------------------------------------------------------------
        AnimatedVisibility(
            visible = state.playerNotificationMessage != null && !state.showSwipeSeekHud,
            enter = fadeIn(animationSpec = tween(160)) + slideInVertically(animationSpec = tween(160), initialOffsetY = { -30 }),
            exit = fadeOut(animationSpec = tween(200)) + slideOutVertically(animationSpec = tween(200), targetOffsetY = { -30 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (state.inChannelCard) 8.dp else if (props.isLandscape) 52.dp else 64.dp)
        ) {
            state.playerNotificationMessage?.let { msg ->
                val trans = LocalGlassBlurTransparency.current
                val factor = (trans / 100f).coerceIn(0.10f, 1.0f)
                val notifBg = Color(0xFF0F172A).copy(alpha = (0.55f + 0.40f * factor).coerceIn(0.45f, 0.95f))
                val notifBorder = Color.White.copy(alpha = (0.15f + 0.35f * factor).coerceIn(0.18f, 0.50f))

                Box(
                    modifier = Modifier
                        .padding(horizontal = if (state.inChannelCard) 8.dp else 16.dp)
                        .widthIn(max = if (state.inChannelCard) 220.dp else 320.dp)
                        .playerNotificationGlass(RoundedCornerShape(if (state.inChannelCard) 9.dp else 12.dp), notifBg)
                        .padding(horizontal = if (state.inChannelCard) 10.dp else 14.dp, vertical = if (state.inChannelCard) 5.dp else 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = msg,
                        fontSize = if (state.inChannelCard) 10.5.sp else 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                            brush = Brush.horizontalGradient(
                                themedHudFillColors().reversed()
                            )
                        ),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // -------------------------------------------------------------
        // SCREEN LOCKED OVERLAY
        // -------------------------------------------------------------
        if (state.isScreenLocked) {
            AnimatedVisibility(
                visible = state.areControlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopStart)
            ) {
                Box(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(20.dp)
                        .playerNotificationGlass(CircleShape, Color(0xCC000000))
                        .clickable {
                            state.isScreenLocked = false
                            state.areControlsVisible = true
                            state.lastInteractionTime = System.currentTimeMillis()
                            state.notifyAction("Screen unlocked")
                        }
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StyledIcon(
                                imageVector = Icons.Outlined.Lock,
                            contentDescription = "Unlock",
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tap to Unlock",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            return
        }

}
