package com.example.ui.screens

import com.example.ui.theme.Neutral

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.lyrics.Lyrics
import com.example.domain.lyrics.LyricsProvider
import com.example.domain.lyrics.LyricsSourceType
import com.example.ui.components.AudioLyricsContent
import com.example.ui.components.LyricsPlaceholderLines
import com.example.ui.components.StyledIcon
import com.example.ui.theme.AccentSkyBlue
import java.util.Locale


/**
 * Dedicated Full-Screen Audio Player UI.
 * Coordinates playback state, responsive portrait/landscape layout, and floating Liquid Glass sheets
 * whose sections live in sibling `audio/ui/AudioPlayer*.kt` files.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerScreen(
    isDark: Boolean,
    glassBlurTransparency: Float = 85f,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state = rememberAudioPlayerScreenState(
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onCollapse = onCollapse
    )
    val track = state.currentTrack ?: return
    BindAudioPlayerTrackRuntime(
        state = state,
        track = track,
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { state.artRootTopPx = it.positionInWindow().y }
            .background(state.screenBg)
            .background(state.artBrush)
    ) {
        // The player content keeps the system-bar padding; the sheets below are NOT inside it, so they start at the real
        // screen bottom instead of floating above the navigation bar.
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Transparent input shield: taps outside the actual player controls must never reach the screen underneath it.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            )

            if (state.isLandscapeLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .displayCutoutPadding()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        state.AudioPlayerCenterArtworkSection(columnWeightModifier = Modifier.weight(1f))
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            state.AudioPlayerTopBarSection()
                            Spacer(modifier = Modifier.height(6.dp))
                            state.AudioPlayerInfoSection()
                            state.AudioPlayerControlsSection()
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    AnimatedVisibility(
                        visible = !state.lyricsFullScreen,
                        enter = fadeIn(tween(240)) + expandVertically(tween(280)),
                        exit = fadeOut(tween(200)) + shrinkVertically(tween(260)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            state.AudioPlayerTopBarSection()
                        }
                    }
                    state.AudioPlayerCenterArtworkSection(
                        columnWeightModifier = if (state.isLyricsViewExpanded || state.isLandscapeLayout) Modifier.weight(1f) else Modifier
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    state.AudioPlayerInfoSection()
                    AnimatedVisibility(
                        visible = !state.lyricsFullScreen,
                        enter = fadeIn(tween(240)) + expandVertically(tween(280)),
                        exit = fadeOut(tween(200)) + shrinkVertically(tween(260)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            state.AudioPlayerControlsSection()
                        }
                    }
                }
            }

            state.AudioPlayerLyricsLanguagePickerOverlay()
        }

        state.AudioPlayerQueueSheetSection()
        state.AudioPlayerInfoModalSheets()
        state.AudioPlayerLyricsModalSheets()
        state.AudioPlayerControlsAndToolSheets()
    }
}

/**
 * Slide-down gesture for the full-screen lyrics. It only watches the touch (it never blocks taps or seeking): once the finger has
 * clearly moved DOWN (more down than sideways) it fires [onTrigger] and takes the rest of that touch. With [zoneFromBottom] the touch
 * must start inside that bottom strip of the view (the part of the lyrics just above the seek bar).
 */
internal fun Modifier.slideDownForFullScreenLyrics(zoneFromBottom: androidx.compose.ui.unit.Dp?, onTrigger: () -> Unit): Modifier =
    this.pointerInput(zoneFromBottom) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (zoneFromBottom != null && down.position.y < size.height - zoneFromBottom.toPx()) return@awaitEachGesture
            val slop = 28.dp.toPx()
            var dx = 0f
            var dy = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val d = change.positionChange()
                dx += d.x
                dy += d.y
                if (dy > slop && dy > kotlin.math.abs(dx) * 1.5f) {
                    event.changes.forEach { it.consume() }
                    onTrigger()
                    break
                }
                if (kotlin.math.abs(dx) > slop * 1.5f || dy < -slop) break
            }
        }
    }


fun formatAudioTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatAudioFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}

@Composable
fun ExpandedLyricsContainer(
    track: AudioTrackItem,
    positionMs: Long,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onClose: () -> Unit,
    onAddLyrics: () -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isSearching: Boolean = false,
    onSearchOnline: () -> Unit = {},
    lyricsModel: Lyrics? = null,
    activeProvider: LyricsProvider? = null,
    sourceType: LyricsSourceType = LyricsSourceType.LOCAL,
    onPickProvider: () -> Unit = {},
    isPlaying: Boolean = false,
    playbackSpeed: Float = 1f,
    replaceWithTranslation: Boolean = false,
    onTranslate: () -> Unit = {},
    isTranslating: Boolean = false,
    isTranslated: Boolean = false,
    immersive: Boolean = false,
    shiftMs: Long = 0L,
    onShiftChange: (Long) -> Unit = {},
    onBackgroundTap: (() -> Unit)? = null,
) {
    // No card / white circle behind the lyrics: they sit directly on the thumbnail-tinted background.
    Box(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = !immersive,
                enter = fadeIn(tween(220)) + expandVertically(tween(260)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(220)),
            ) {
            Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_lyrice,
                        contentDescription = "Lyrics",
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("LYRICS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlue, letterSpacing = 1.sp)
                    if (lyricsModel?.isValid() == true || (track.hasLyrics && track.lyricsText.isNotBlank())) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF10B981).copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            val isSynced = lyricsModel?.synced?.isNotEmpty() ?: com.example.util.LrcParser.isSynced(track.lyricsText)
                            Text(if (isSynced) "Synced" else "Plain", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // translation lives on the right side of the lyrics header (nothing on the left)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isTranslated) AccentSkyBlue.copy(alpha = 0.23f) else if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
                            .clickable(onClick = onTranslate)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        if (isTranslating) {
                            // still translating: a spinning ring, so it is clear the work has not finished yet
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = AccentSkyBlue,
                            )
                        } else {
                            Text("文A", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isTranslated) AccentSkyBlue else Color(0xFF2A9994))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
                            .clickable(onClick = onPickProvider)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(activeProvider?.label ?: "Auto", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AccentSkyBlue)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            if (lyricsModel?.synced?.isNotEmpty() == true) {
                // Timing nudge: use if the lyrics run ahead of / behind the singer on this track.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val pillBg = if (isDark) Neutral.D1E293B.copy(alpha = 0.7f) else Neutral.E2E8F0.copy(alpha = 0.8f)
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(pillBg)
                            .clickable { onShiftChange(shiftMs - 250L) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) { StyledIcon(imageVector = Icons.Filled.FastRewind, contentDescription = "Earlier", tint = secondaryText, modifier = Modifier.size(18.dp)) }
                    Text(
                        text = (if (shiftMs > 0) "+" else "") + String.format(Locale.US, "%.2fs", shiftMs / 1000.0),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (shiftMs == 0L) secondaryText else AccentSkyBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = shiftMs != 0L) { onShiftChange(0L) }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(pillBg)
                            .clickable { onShiftChange(shiftMs + 250L) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) { StyledIcon(imageVector = Icons.Filled.FastForward, contentDescription = "Later", tint = secondaryText, modifier = Modifier.size(18.dp)) }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
            }
            }
            if (lyricsModel?.isValid() == true || (track.hasLyrics && track.lyricsText.isNotBlank())) {
                AudioLyricsContent(
                    lyrics = lyricsModel,
                    fallbackText = track.lyricsText,
                    positionMs = positionMs,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    compact = !immersive,
                    isFullscreen = immersive,
                    onSeekTo = onSeekTo,
                    durationMs = track.durationMs,
                    isPlaying = isPlaying,
                    playbackSpeed = playbackSpeed,
                    replaceWithTranslation = replaceWithTranslation,
                    timeOffsetMs = shiftMs,
                    onBackgroundTap = onBackgroundTap,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        StyledIcon(
                            drawableRes = R.drawable.viaura_lyrice,
                            contentDescription = "No Lyrics",
                            tint = secondaryText.copy(alpha = 0.7f),
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(if (isSearching) "Searching lyrics online…" else "No lyrics available for this track", fontSize = 13.sp, color = secondaryText)
                        if (isSearching) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LyricsPlaceholderLines(compact = true, modifier = Modifier.fillMaxWidth())
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        if (!isSearching) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
                                    .clickable(onClick = onSearchOnline)
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text("Search Online", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(AccentSkyBlue)
                                .clickable(onClick = onAddLyrics)
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text("Import Lyrics (.lrc, .txt)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
