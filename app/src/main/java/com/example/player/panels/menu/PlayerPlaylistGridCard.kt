package com.example.ui.components

/**
 * Grid view episode card for the in-player playlist panel.
 * Feature: Player Playlist Cards. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlueStrong
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.VideoItem
import kotlinx.coroutines.delay

/**
 * Grid View Card matching modern 4-boxes grid layout
 */
@Composable
internal fun PlaylistEpisodeGridCard(
    index: Int,
    title: String,
    durationText: String,
    qualityText: String,
    isCurrent: Boolean,
    videoItem: VideoItem?,
    thumbnailStrategy: com.example.ui.state.ThumbnailStrategy,
    thumbnailQuality: com.example.ui.state.ThumbnailQuality,
    thumbnailFallbackSecond: Int,
    gridIndex: Int = 0,
    gridCount: Int = 1,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var thumbnailBitmap by remember(videoItem) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(
        videoItem?.id,
        videoItem?.uri,
        videoItem?.path,
        videoItem?.thumbnailUrl,
        thumbnailStrategy,
        thumbnailQuality,
        thumbnailFallbackSecond
    ) {
        thumbnailBitmap = null
        if (videoItem != null) {
            repeat(3) { attempt ->
                if (thumbnailBitmap == null) {
                    // Online / media-plugin episodes (also the ones still queued, not resolved yet): their picture is a
                    // web link, so it is downloaded instead of reading a frame from a local file.
                    val remoteThumb = videoItem.thumbnailUrl?.takeIf { videoItem.isOnline && it.isNotBlank() }
                    thumbnailBitmap = if (remoteThumb != null) {
                        loadRemoteAudioThumbnail(remoteThumb, 480, context)
                    } else loadVideoThumbnail(
                        context, videoItem.id, videoItem.uri, videoItem.path,
                        strategy = thumbnailStrategy,
                        quality = thumbnailQuality,
                        fallbackSecond = thumbnailFallbackSecond
                    )
                    if (thumbnailBitmap == null && attempt < 2) {
                        kotlinx.coroutines.delay(90L * (attempt + 1))
                    }
                }
            }
        }
    }

    // Slightly see-through so the video/background still shows behind the playing item.
    val activeCardBg = sheetWhite(AccentContainerLight)
    val activeBorderColor = AccentSkyBlueStrong
    val normalCardBg = Color(0x0A000000)
    val normalBorderColor = Color(0x14000000)

    val shape = com.example.ui.components.rememberGridSegmentShape(gridIndex, gridCount, columns = 2, outer = 20.dp, inner = 6.dp).let {
        if (com.example.ui.components.LocalMaterial3Expressive.current) it else RoundedCornerShape(16.dp)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isCurrent) activeCardBg else normalCardBg)
            .border(
                width = if (isCurrent) 1.5.dp else 1.dp,
                color = if (isCurrent) activeBorderColor else normalBorderColor,
                shape = shape
            )
            .cardBounceClick(scaleDown = 0.96f, onClick = onClick)
            .padding(8.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Thumbnail Box with Episode Badge & Duration Overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Neutral.D1E293B)
            ) {
                if (thumbnailBitmap != null) {
                    Image(
                        bitmap = thumbnailBitmap!!.asImageBitmap(),
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(Neutral.D334155, Neutral.D1E293B)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                                imageVector = Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Top-Left Episode Number Badge
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$index",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Bottom-Right Duration Badge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = durationText,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Playing badge overlay if current
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(AccentSkyBlueStrong)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Playing",
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 2. Title
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isCurrent) Neutral.D0F172A else NormalItemColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            // 3. Quality & Episode Info
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isCurrent) AccentSkyBlueStrong.copy(alpha = 0.13f) else Color(0x18000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = qualityText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isCurrent) AccentSkyBlueStrong else NormalItemColor.copy(alpha = 0.85f)
                    )
                }

                Text(
                    text = "Ep $index",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isCurrent) Neutral.D0F172A else SecondaryTextColor
                )
            }
        }
    }
}
