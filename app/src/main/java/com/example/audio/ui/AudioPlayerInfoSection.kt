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
    }
    }
}
