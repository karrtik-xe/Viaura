package com.example.ui.screens

import com.example.ui.components.cardSurface
import com.example.ui.components.rememberSegmentShape
import com.example.ui.components.SegmentPosition
import com.example.ui.components.selectionFrame
import com.example.ui.theme.Neutral

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.LinkThumbnail
import com.example.ui.components.StyledIcon
import com.example.ui.components.VideoItemCard
import com.example.ui.components.VideoItemGridCard
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.DownloadFormat
import com.example.util.DownloadItem
import com.example.util.DownloadManager
import com.example.util.DownloadStatus

/**
 * Active in-progress download list and grid card widgets extracted from [DownloadsTabContent].
 * Feature: Downloads tab UI (`DownloadsTabContent`).
 * Entry point: `download/ui/DownloadsTab.kt`.
 * Documented in: `brain/categories/download-and-torrent.md`.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DownloadingListCard(
    item: DownloadItem,
    isDark: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    segmentPosition: SegmentPosition = SegmentPosition.Single,
    onToggleSelect: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val surfaceColor = if (isDark) {
        if (isSelected) Color(0xFF1E1B4B).copy(alpha = 0.90f) else DarkGlassSurface
    } else {
        if (isSelected) Color(0xFFEEF2FF).copy(alpha = 0.95f) else LightGlassSurface
    }
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val primaryColor = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryColor = if (isDark) DarkTextSecondary else LightTextSecondary
    val shape = rememberSegmentShape(segmentPosition, outer = 24.dp, inner = 6.dp, originalCorner = 16.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cardSurface(shape = shape) {
                this
                    .clip(shape)
                    .background(com.example.ui.components.cardTone(surfaceColor))
                    .border(1.dp, borderColor, shape)
            }
            .selectionFrame(isSelected = isSelected, shape = shape, isDark = isDark)
            .clip(shape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (isSelectionMode) onToggleSelect()
                    else {
                        if (item.status == DownloadStatus.DOWNLOADING) {
                            DownloadManager.pause(context, item.id)
                        } else if (item.status == DownloadStatus.PAUSED || item.status == DownloadStatus.STOPPED || item.status == DownloadStatus.FAILED) {
                            DownloadManager.resume(context, item.id)
                        }
                    }
                },
                onLongClick = onLongClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Thumbnail Card (exactly matching VideoItemCard 136dp x 80dp)
        Box(
            modifier = Modifier
                .width(136.dp)
                .height(80.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
        ) {
            LinkThumbnail(
                thumbnail = item.thumbnailUrl,
                modifier = Modifier.fillMaxSize(),
                fallback = {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StyledIcon(
                            drawableRes = if (item.isAudio) R.drawable.viaura_audio_track else R.drawable.viaura_download_minimalistic,
                            contentDescription = null,
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            )

            // Percentage badge in bottom right
            val percentText = if (item.totalBytes > 0) "${(item.fraction * 100).toInt()}%" else "..."
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = percentText,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            // Selection indicator badge in top left
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) AccentSkyBlue else Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        StyledIcon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        // Info & Controls Column
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = item.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = primaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(3.dp))

            // Subtitle & Status
            val statusLabel = when (item.status) {
                DownloadStatus.DOWNLOADING -> when {
                    !item.note.isNullOrBlank() && item.speedBps <= 0L -> item.note
                    item.speedBps > 0 -> "Downloading · ${DownloadFormat.speed(item.speedBps)}" + if (item.etaSec > 0L) " · ${DownloadFormat.eta(item.etaSec)} left" else ""
                    else -> "Starting…"
                }
                DownloadStatus.QUEUED -> "Queued…"
                DownloadStatus.PROCESSING -> "Finishing up…"
                DownloadStatus.PAUSED -> "Paused"
                DownloadStatus.STOPPED -> "Stopped"
                DownloadStatus.FAILED -> "Failed · Tap to retry"
                else -> "Downloading"
            }
            Text(
                text = statusLabel,
                fontSize = 11.5.sp,
                color = if (item.status == DownloadStatus.FAILED) Color(0xFFEF4444) else AccentSkyBlue,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(6.dp))

            // Progress Indicator
            if (item.status == DownloadStatus.PROCESSING || item.totalBytes <= 0L) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = AccentSkyBlue,
                    trackColor = secondaryColor.copy(alpha = 0.2f)
                )
            } else {
                LinearProgressIndicator(
                    progress = { item.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = AccentSkyBlue,
                    trackColor = secondaryColor.copy(alpha = 0.2f)
                )
            }

            Spacer(Modifier.height(5.dp))

            // Bottom details and action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val sizeText = if (item.totalBytes > 0) {
                    "${DownloadFormat.bytes(item.downloadedBytes)} / ${DownloadFormat.bytes(item.totalBytes)}"
                } else {
                    DownloadFormat.bytes(item.downloadedBytes)
                }

                Text(
                    text = sizeText,
                    fontSize = 11.sp,
                    color = secondaryColor,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )

                if (!isSelectionMode) {
                    when (item.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(secondaryColor.copy(alpha = 0.12f))
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { DownloadManager.pause(context, item.id) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Pause,
                                    contentDescription = "Pause",
                                    tint = primaryColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        DownloadStatus.PAUSED, DownloadStatus.STOPPED, DownloadStatus.FAILED -> {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(AccentSkyBlue.copy(alpha = 0.15f))
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { DownloadManager.resume(context, item.id) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = "Resume",
                                    tint = AccentSkyBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

/**
 * Downloading Card for Grid View:
 * Matches VideoItemGridCard layout 1:1 with 16:9 thumbnail, rounded corners,
 * glass surface, progress indicator, and controls.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DownloadingGridCard(
    item: DownloadItem,
    isDark: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onToggleSelect: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val surfaceColor = if (isDark) {
        if (isSelected) Color(0xFF1E1B4B).copy(alpha = 0.90f) else DarkGlassSurface
    } else {
        if (isSelected) Color(0xFFEEF2FF).copy(alpha = 0.95f) else LightGlassSurface
    }
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val primaryColor = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryColor = if (isDark) DarkTextSecondary else LightTextSecondary
    val shape = RoundedCornerShape(18.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cardSurface(shape = shape) {
                this
                    .clip(shape)
                    .background(com.example.ui.components.cardTone(surfaceColor))
                    .border(1.dp, borderColor, shape)
            }
            .selectionFrame(isSelected = isSelected, shape = shape, isDark = isDark)
            .clip(shape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (isSelectionMode) onToggleSelect()
                    else {
                        if (item.status == DownloadStatus.DOWNLOADING) {
                            DownloadManager.pause(context, item.id)
                        } else if (item.status == DownloadStatus.PAUSED || item.status == DownloadStatus.STOPPED || item.status == DownloadStatus.FAILED) {
                            DownloadManager.resume(context, item.id)
                        }
                    }
                },
                onLongClick = onLongClick
            )
            .padding(10.dp)
    ) {
        // Thumbnail matching VideoItemGridCard (16:9 aspect ratio)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
        ) {
            LinkThumbnail(
                thumbnail = item.thumbnailUrl,
                modifier = Modifier.fillMaxSize(),
                fallback = {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StyledIcon(
                            drawableRes = if (item.isAudio) R.drawable.viaura_audio_track else R.drawable.viaura_download_minimalistic,
                            contentDescription = null,
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            )

            // Progress bar overlaid at bottom of thumbnail
            LinearProgressIndicator(
                progress = { item.fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter),
                color = AccentSkyBlue,
                trackColor = Color.Black.copy(alpha = 0.35f)
            )

            // Percentage badge in bottom right
            val percentText = if (item.totalBytes > 0) "${(item.fraction * 100).toInt()}%" else "..."
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = percentText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            // Selection indicator badge
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) AccentSkyBlue else Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        StyledIcon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = item.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = primaryColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val statusLabel = when (item.status) {
                DownloadStatus.DOWNLOADING -> when {
                    !item.note.isNullOrBlank() && item.speedBps <= 0L -> item.note
                    item.speedBps > 0 -> DownloadFormat.speed(item.speedBps) + if (item.etaSec > 0L) " · ${DownloadFormat.eta(item.etaSec)} left" else ""
                    else -> "Starting…"
                }
                DownloadStatus.QUEUED -> "Queued"
                DownloadStatus.PROCESSING -> "Finishing"
                DownloadStatus.PAUSED -> "Paused"
                DownloadStatus.STOPPED -> "Stopped"
                DownloadStatus.FAILED -> "Failed"
                else -> "Downloading"
            }
            Text(
                text = statusLabel,
                fontSize = 11.sp,
                color = if (item.status == DownloadStatus.FAILED) Color(0xFFEF4444) else AccentSkyBlue,
                maxLines = 1
            )

            if (!isSelectionMode) {
                when (item.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(secondaryColor.copy(alpha = 0.12f))
                                .combinedClickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { DownloadManager.pause(context, item.id) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Pause,
                                contentDescription = "Pause",
                                tint = primaryColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.STOPPED, DownloadStatus.FAILED -> {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(AccentSkyBlue.copy(alpha = 0.15f))
                                .combinedClickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { DownloadManager.resume(context, item.id) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = "Resume",
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}
