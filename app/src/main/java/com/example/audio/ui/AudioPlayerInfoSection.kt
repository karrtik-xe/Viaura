package com.example.ui.screens

import com.example.ui.theme.Neutral

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.player.AudioPlaybackManager
import com.example.ui.components.StyledIcon
import com.example.ui.theme.AccentSkyBlue
import java.util.Locale


/**
 * Track title, artist marquee, bookmark/share/playlist actions & A-B loop control strip for [AudioPlayerScreen].
 * Feature: Full-screen audio player UI (`AudioPlayerScreen`).
 * Entry point: `audio/ui/AudioPlayerFullScreen.kt`.
 * Documented in: `brain/categories/audio.md`.
 */
@Composable
internal fun AudioPlayerScreenState.AudioPlayerInfoSection() {
    // Title / artist / share / playlist / A-B controls: hidden while the lyrics are full-screen.
    AnimatedVisibility(
        visible = !(isLyricsViewExpanded && lyricsImmersive && !isLandscapeLayout),
        enter = fadeIn(tween(240)) + expandVertically(tween(280)),
        exit = fadeOut(tween(200)) + shrinkVertically(tween(260)),
    ) {
    Column(modifier = Modifier.fillMaxWidth()) {
    // TRACK METADATA (Title, Artist, and Badges + AddToPlaylist row)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = track.title.uppercase(Locale.getDefault()),
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            color = primaryText,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .basicMarquee(iterations = Int.MAX_VALUE)
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = if (track.artist.isNotBlank()) track.artist else "Unknown Artist",
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            color = secondaryText,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .basicMarquee(iterations = Int.MAX_VALUE)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // METADATA ROW: Track X/Y | Speed | A-B Loop Badge ... [Right] Add to Playlist Icon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Badges Row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (queue.isNotEmpty()) {
                    Text(
                        text = "Track ${currentIndex + 1}/${queue.size}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryText
                    )

                    Text(
                        text = "|",
                        fontSize = 12.sp,
                        color = secondaryText.copy(alpha = 0.4f)
                    )
                }

                // Playback Speed pill button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showSpeedSheet = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_speed,
                        contentDescription = "Playback Speed",
                        tint = secondaryText,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "${String.format(Locale.US, "%.2f", playbackSpeed)}x",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryText
                    )
                }

                Text(
                    text = "|",
                    fontSize = 12.sp,
                    color = secondaryText.copy(alpha = 0.4f)
                )

                // A-B Loop Badge button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showABControlsBar = !showABControlsBar }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.viaura_ab_loop),
                        contentDescription = "A-B Loop",
                        tint = if (isABLoopActive) AccentSkyBlue else secondaryText,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isABLoopActive) "A-B (ON)" else if (loopPointA != null) "A-B (SET)" else "(A B)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isABLoopActive) AccentSkyBlue else secondaryText
                    )
                }
            }

            // Right Action Buttons: Share + Add To Playlist
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Favourite (heart): puts the track in / takes it out of the Favourites folder of the playlist section
                var favVersion by remember { mutableStateOf(0) }
                val isFavourite = remember(track.path, favVersion) {
                    com.example.util.FavouritesFolder.isFavourite(
                        context, com.example.util.PlaylistManager.getPlaylists(context), true, track.path
                    )
                }
                Box(
                    modifier = Modifier
                        .testTag("audio_player_favourite_button")
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable {
                            // keep the title / artwork of an online track so the Favourites folder lists it properly
                            if (track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)) {
                                try { com.example.util.OnlineTrackMetadataCache.saveTracks(context, listOf(track)) } catch (_: Throwable) {}
                            }
                            val now = com.example.util.FavouritesFolder.toggleFromPlayer(
                                context, com.example.util.PlaylistManager.getPlaylists(context), true, track.path
                            )
                            favVersion++
                            statusToastMessage = if (now) "Added to Favourites" else "Removed from Favourites"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_favourite_heart,
                        contentDescription = if (isFavourite) "Remove from Favourites" else "Add to Favourites",
                        tint = if (isFavourite) Color(0xFFFF3366) else secondaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Share Action Button
                Box(
                    modifier = Modifier
                        .testTag("audio_player_share_button")
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (track.path.startsWith(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)) {
                                val onlineUrl = track.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                                val shareText = "Listen to \"${track.title}\" by ${track.artist}: $onlineUrl"
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                    putExtra(Intent.EXTRA_SUBJECT, track.title)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Track"))
                            } else {
                                com.example.util.AudioFileManager.shareAudio(context, listOf(track))
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = "Share",
                        tint = secondaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Add To Playlist Action Button
                Box(
                    modifier = Modifier
                        .testTag("audio_player_add_to_playlist_button")
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { showAddToPlaylistDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_playlist_audio,
                        contentDescription = "Add to Playlist",
                        tint = secondaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // A-B LOOP QUICK CONTROL BAR (Expandable / Active)
    AnimatedVisibility(
        visible = showABControlsBar || loopPointA != null || isABLoopActive,
        enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
            slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = tween(260, easing = FastOutSlowInEasing)
            ),
        exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
            slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = tween(220, easing = FastOutSlowInEasing)
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.90f) else Neutral.F1F5F9.copy(alpha = 0.95f))
                .border(
                    1.dp,
                    if (isABLoopActive) AccentSkyBlue.copy(alpha = 0.6f) else borderColor,
                    RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Point A Control
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (loopPointA != null) AccentSkyBlue.copy(alpha = 0.25f)
                                else if (isDark) Neutral.D0F172A
                                else Neutral.E2E8F0
                            )
                            .border(
                                1.dp,
                                if (loopPointA != null) AccentSkyBlue else borderColor,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                AudioPlaybackManager.setLoopPointA(effectivePosition)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (loopPointA != null) "A: ${formatAudioTime(loopPointA!!)}" else "Set A",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (loopPointA != null) AccentSkyBlue else primaryText
                        )
                    }

                    if (loopPointA != null) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { AudioPlaybackManager.adjustLoopPointA(-1000L) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("-1s", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = secondaryText)
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { AudioPlaybackManager.adjustLoopPointA(1000L) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+1s", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = secondaryText)
                        }
                    }
                }

                // Loop Center Status / Quick Jump
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            if (isABLoopActive) {
                                AudioPlaybackManager.jumpToPointA()
                            } else {
                                showABLoopSheet = true
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    if (isABLoopActive) {
                        val loopDur = ((loopPointB ?: 0L) - (loopPointA ?: 0L)).coerceAtLeast(0L)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyledIcon(
                                imageVector = Icons.Default.Loop,
                                contentDescription = null,
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "${loopDur / 1000}s Loop",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentSkyBlue
                            )
                        }
                    } else {
                        Text(
                            text = if (loopPointA != null) "Tap [Set B]" else "Set Loop Points",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryText
                        )
                    }
                }

                // Point B Control
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (loopPointB != null) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { AudioPlaybackManager.adjustLoopPointB(-1000L) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("-1s", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = secondaryText)
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { AudioPlaybackManager.adjustLoopPointB(1000L) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+1s", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = secondaryText)
                        }
                        Spacer(modifier = Modifier.width(3.dp))
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (loopPointB != null) AccentSkyBlue.copy(alpha = 0.25f)
                                else if (isDark) Neutral.D0F172A
                                else Neutral.E2E8F0
                            )
                            .border(
                                1.dp,
                                if (loopPointB != null) AccentSkyBlue else borderColor,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                AudioPlaybackManager.setLoopPointB(effectivePosition)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (loopPointB != null) "B: ${formatAudioTime(loopPointB!!)}" else "Set B",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (loopPointB != null) AccentSkyBlue else primaryText
                        )
                    }

                    // Clear Loop button
                    if (loopPointA != null || loopPointB != null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Neutral.D0F172A else Neutral.CBD5E1)
                                .clickable {
                                    AudioPlaybackManager.clearABLoop()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear AB Loop",
                                tint = secondaryText,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    }
    }
}
