package com.example.ui.screens

import com.example.ui.theme.Neutral

import com.example.ui.components.LiquidDialogBlur
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.liquidGlassEdge
import com.example.ui.components.liquidGlassSheenBrush
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioPlaybackManager
import com.example.domain.lyrics.Lyrics
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.AudioEqualizerPanel
import com.example.ui.components.SleepTimerPanel
import com.example.ui.components.viauraSheetSpringBounce
import com.example.ui.theme.AccentSkyBlue


/**
 * Playlist add dialog, playback speed picker, A-B loop editor, equalizer, tag/LRC editors & sleep timer sheets for [AudioPlayerScreen].
 * Feature: Full-screen audio player UI (`AudioPlayerScreen`).
 * Entry point: `audio/ui/AudioPlayerFullScreen.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioPlayerScreenState.AudioPlayerControlsAndToolSheets() {
if (showAddToPlaylistDialog) {
    val audioVideoItem = remember(track) {
        VideoItem(
            id = track.id,
            displayName = track.title,
            path = track.path,
            uri = track.uri,
            durationMs = track.durationMs,
            sizeBytes = track.sizeBytes,
            dateModified = track.dateModified
        )
    }
    AddToPlaylistDialog(
        selectedVideos = listOf(audioVideoItem),
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onDismiss = { showAddToPlaylistDialog = false }
    )
}

if (showSpeedSheet) {
    ModalBottomSheet(
        onDismissRequest = { showSpeedSheet = false },
        containerColor = floatingSheetBg,
        scrimColor = Color.Black.copy(alpha = 0.35f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) }
    ) {
com.example.ui.components.EdgeToEdgeSheetWindowEffect()
        // Liquid Glass: blurred app behind the sheet (no-op when the style is OFF)
        LiquidDialogBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
                .liquidGlassEdge(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), isDark)
                .viauraSheetSpringBounce()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 16.dp)
        ) {
            Text(
                text = "Playback Speed",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = primaryText
            )
            Spacer(modifier = Modifier.height(16.dp))

            val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
            speeds.forEach { spd ->
                val isSelected = (playbackSpeed == spd)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) AccentSkyBlue.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable {
                            AudioPlaybackManager.setPlaybackSpeed(spd)
                            showSpeedSheet = false
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${spd}x ${if (spd == 1.0f) "(Normal)" else ""}",
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) AccentSkyBlue else primaryText
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(AccentSkyBlue)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

if (showABLoopSheet) {
    ModalBottomSheet(
        onDismissRequest = { showABLoopSheet = false },
        containerColor = floatingSheetBg,
        scrimColor = Color.Black.copy(alpha = 0.35f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
        contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) }
    ) {
com.example.ui.components.EdgeToEdgeSheetWindowEffect()
        // Liquid Glass: blurred app behind the sheet (no-op when the style is OFF)
        LiquidDialogBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
                .liquidGlassEdge(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), isDark)
                .viauraSheetSpringBounce()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "A-B Segment Loop",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText
                )
                if (isABLoopActive || loopPointA != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                            .clickable {
                                AudioPlaybackManager.clearABLoop()
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Clear Loop",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF4444)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // POINT A ROW
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isDark) Neutral.D1E293B else Neutral.F1F5F9)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(text = "POINT A (START)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = secondaryText)
                    Text(
                        text = if (loopPointA != null) formatAudioTime(loopPointA!!) else "Not Set",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (loopPointA != null) AccentSkyBlue else primaryText
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (loopPointA != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDark) Neutral.D0F172A else Neutral.E2E8F0)
                                .clickable { AudioPlaybackManager.adjustLoopPointA(-1000L) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text("-1s", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDark) Neutral.D0F172A else Neutral.E2E8F0)
                                .clickable { AudioPlaybackManager.adjustLoopPointA(1000L) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text("+1s", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AccentSkyBlue)
                            .clickable {
                                AudioPlaybackManager.setLoopPointA(effectivePosition)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (loopPointA != null) "Update to Now" else "Set Here",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // POINT B ROW
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isDark) Neutral.D1E293B else Neutral.F1F5F9)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(text = "POINT B (END)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = secondaryText)
                    Text(
                        text = if (loopPointB != null) formatAudioTime(loopPointB!!) else "Not Set",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (loopPointB != null) AccentSkyBlue else primaryText
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (loopPointB != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDark) Neutral.D0F172A else Neutral.E2E8F0)
                                .clickable { AudioPlaybackManager.adjustLoopPointB(-1000L) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text("-1s", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDark) Neutral.D0F172A else Neutral.E2E8F0)
                                .clickable { AudioPlaybackManager.adjustLoopPointB(1000L) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text("+1s", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AccentSkyBlue)
                            .clickable {
                                AudioPlaybackManager.setLoopPointB(effectivePosition)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (loopPointB != null) "Update to Now" else "Set Here",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isABLoopActive) {
                val loopDurationMs = ((loopPointB ?: 0L) - (loopPointA ?: 0L)).coerceAtLeast(0L)
                Text(
                    text = "Loop duration: ${formatAudioTime(loopDurationMs)} (${loopDurationMs / 1000}s). Audio will repeatedly play between ${formatAudioTime(loopPointA ?: 0L)} and ${formatAudioTime(loopPointB ?: 0L)}.",
                    fontSize = 12.sp,
                    color = secondaryText
                )
            } else {
                Text(
                    text = "Set Point A where repeat starts, and Point B where repeat ends. The player will continuously loop between both points.",
                    fontSize = 12.sp,
                    color = secondaryText
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

if (showEqualizerSheet) {
    val audioVolumeLimit by AudioPlaybackManager.audioVolumeLimit.collectAsState()
    LaunchedEffect(Unit) { AudioPlaybackManager.loadAudioVolumeLimit(context) }
    AudioEqualizerPanel(
        isLandscape = isLandscapeLayout,
        audioPlayerSide = true,
        glassBlurTransparency = glassBlurTransparency,
        equalizerEnabled = equalizerEnabled,
        onToggleEqualizer = { equalizerEnabled = it },
        eq60Hz = eq60Hz,
        onEq60HzChange = { eq60Hz = it },
        eq230Hz = eq230Hz,
        onEq230HzChange = { eq230Hz = it },
        eq910Hz = eq910Hz,
        onEq910HzChange = { eq910Hz = it },
        eq3600Hz = eq3600Hz,
        onEq3600HzChange = { eq3600Hz = it },
        eq14000Hz = eq14000Hz,
        onEq14000HzChange = { eq14000Hz = it },
        volumeBoostDb = volumeBoostDb,
        onVolumeBoostDbChange = { volumeBoostDb = it },
        audioVolumeLimitPercent = audioVolumeLimit,
        onAudioVolumeLimitChange = { AudioPlaybackManager.setAudioVolumeLimit(context, it) },
        currentPreset = currentEqPreset,
        onSelectPreset = { preset ->
            currentEqPreset = preset.id
            eq60Hz = preset.gains.getOrElse(0) { 0f }
            eq230Hz = preset.gains.getOrElse(1) { 0f }
            eq910Hz = preset.gains.getOrElse(2) { 0f }
            eq3600Hz = preset.gains.getOrElse(3) { 0f }
            eq14000Hz = preset.gains.getOrElse(4) { 0f }
        },
        onReset = {
            currentEqPreset = "FLAT"
            eq60Hz = 0f
            eq230Hz = 0f
            eq910Hz = 0f
            eq3600Hz = 0f
            eq14000Hz = 0f
            volumeBoostDb = 0f
            AudioPlaybackManager.setAudioVolumeLimit(context, 100)
        },
        onShowNotification = { msg ->
            statusToastMessage = msg
        },
        onDismissRequest = { showEqualizerSheet = false }
    )
}

if (showTagEditorSheet) {
    AudioTagEditorSheet(
        track = track,
        isDark = isDark,
        onSaved = { statusToastMessage = "Tags saved" },
        onDismiss = { showTagEditorSheet = false }
    )
}

if (showLyricsSyncEditorSheet) {
    LyricsSyncEditorSheet(
        track = track,
        lyricsModel = lyricsModel,
        currentPositionMs = positionMs,
        isDark = isDark,
        onSaved = { statusToastMessage = "Lyrics updated" },
        onDismiss = { showLyricsSyncEditorSheet = false }
    )
}

// 7. SLEEP TIMER PANEL (same glass panel as the video player's sleep timer)
if (showSleepTimerSheet) {
    SleepTimerPanel(
        isLandscape = isLandscapeLayout,
        audioPlayerSide = true,
        glassBlurTransparency = glassBlurTransparency,
        onShowNotification = { msg ->
            statusToastMessage = msg
        },
        onDismissRequest = { showSleepTimerSheet = false }
    )
}
}
