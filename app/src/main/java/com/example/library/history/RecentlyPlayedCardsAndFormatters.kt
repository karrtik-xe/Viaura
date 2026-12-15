package com.example.ui.screens

import com.example.ui.components.ThumbnailPlayedProgress
import com.example.ui.components.cardSurface
import com.example.ui.components.playedProgressFill
import com.example.ui.theme.Neutral

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.AudioTrackThumbnail
import com.example.ui.screens.AudioTrackItem
import com.example.ui.components.FolderGlyphType
import com.example.ui.components.ModernFolderIcon
import com.example.ui.components.StyledIcon
import com.example.ui.components.VideoThumbnailLoader
import com.example.ui.components.VisibleFields
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.AudioPlaybackResume
import com.example.util.VideoPlaybackRecord
import java.io.File


/**
 * Folder, video and audio recents list cards and time/size formatting helpers for [RecentlyPlayedTabContent].
 * Feature: Recently Played history tab (`RecentlyPlayedTabContent`).
 * Entry point: `library/history/RecentlyPlayedTab.kt`.
 * Documented in: `brain/categories/library-playlists-history-vault.md`.
 */
@Composable
fun RecentsFolderCard(
    folder: RecentsFolder,
    isDark: Boolean,
    visibleFields: VisibleFields,
    onClick: () -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    val relativeTime = formatRecentsRelativeTime(folder.latestWatchedTimestamp)
    val watchedDurFormatted = formatRecentsDuration(folder.totalWatchedMs)
    val totalDurFormatted = formatRecentsDuration(folder.totalDurationMs)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .cardSurface {
                this
                    .clip(RoundedCornerShape(16.dp))
                    .background(com.example.ui.components.cardTone(cardBg))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            }
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("recents_folder_${folder.path.hashCode()}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Modern Folder Icon with Video glyph
            ModernFolderIcon(
                isCustom = false,
                newCount = folder.records.size,
                showNewBadge = false,
                isDark = isDark,
                size = com.example.ui.components.folderRowIconSize(),
                glyphType = FolderGlyphType.VIDEO
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = folder.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = if (visibleFields.showFullName) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (visibleFields.showPath && folder.path.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = folder.path,
                        fontSize = 11.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (visibleFields.showVideoCount || visibleFields.showDuration || visibleFields.showDate) {
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (visibleFields.showVideoCount) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Neutral.D334155 else Neutral.E2E8F0),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = painterResource(R.drawable.viaura_video),
                                        contentDescription = null,
                                        tint = AccentSkyBlue,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${folder.records.size} Videos",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText
                                    )
                                }
                            }
                        }

                        if (visibleFields.showDuration) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Neutral.D334155 else Neutral.E2E8F0),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "$watchedDurFormatted / $totalDurFormatted",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = secondaryText
                                )
                            }
                        }

                        if (visibleFields.showDate) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.example.ui.components.chipTone(if (isDark) Neutral.D1E293B else Neutral.F1F5F9))
                                    .border(
                                        1.dp,
                                        com.example.ui.components.chipTone(if (isDark) Neutral.D334155 else Neutral.E2E8F0),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = relativeTime,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = secondaryText
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecentVideoCard(
    record: VideoPlaybackRecord,
    isDark: Boolean,
    visibleFields: VisibleFields,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onDelete: () -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    val percent = ((record.progressFraction) * 100).toInt().coerceIn(0, 100)
    val relativeTime = formatRecentsRelativeTime(record.lastWatchedTimestamp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cardSurface {
                this
                    .clip(RoundedCornerShape(16.dp))
                    .background(com.example.ui.components.cardTone(cardBg))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .playedProgressFill(if (visibleFields.showProgressBar) record.progressFraction else 0f, isDark, RoundedCornerShape(16.dp))
            }
            .padding(14.dp)
            .testTag("recent_card_${record.title.hashCode()}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail
            if (visibleFields.showThumbnails) {
                Box(
                    modifier = Modifier
                        .size(width = 110.dp, height = 70.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isDark) Neutral.D0F172A else Neutral.E2E8F0)
                        .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (record.path.isNotBlank()) {
                        VideoThumbnailLoader(
                            videoPath = record.path,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        StyledIcon(
                            imageVector = Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    ThumbnailPlayedProgress(record.progressFraction, visibleFields.showProgressBar)

                    // Playback progress badge on top of thumbnail
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "$percent%",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                val displayName = if (visibleFields.showFullName) {
                    record.title.ifBlank { File(record.path).name }
                } else {
                    record.title.ifBlank { File(record.path).nameWithoutExtension }
                }

                Text(
                    text = displayName,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))

                val subtitleDetails = mutableListOf<String>()
                if (visibleFields.showDuration) {
                    subtitleDetails.add("${record.formattedPosition} / ${record.formattedDuration}")
                }
                if (visibleFields.showDate) {
                    subtitleDetails.add(relativeTime)
                }
                if (visibleFields.showExtension && record.path.isNotBlank()) {
                    val ext = File(record.path).extension
                    if (ext.isNotBlank()) subtitleDetails.add(".$ext".uppercase())
                }
                if (visibleFields.showSize && record.path.isNotBlank()) {
                    val file = File(record.path)
                    if (file.exists()) {
                        subtitleDetails.add(formatRecentsFileSize(file.length()))
                    }
                }

                Text(
                    text = subtitleDetails.joinToString(" • ").ifEmpty { "${record.formattedPosition} • $relativeTime" },
                    fontSize = 11.5.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (visibleFields.showPath && record.path.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = File(record.path).parent ?: record.path,
                        fontSize = 10.sp,
                        color = secondaryText.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Remove button
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Remove from history",
                    tint = secondaryText.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Action Buttons: Resume & Restart
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Resume Button
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentGradient)
                    .clickable(onClick = onResume)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Resume (${record.formattedPosition})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Restart Button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDark) Neutral.D334155 else Neutral.E2E8F0)
                    .clickable(onClick = onRestart)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = null,
                        tint = primaryText,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Restart",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText
                    )
                }
            }
        }
    }
}

@Composable
fun RecentAudioCard(
    record: AudioPlaybackResume,
    isDark: Boolean,
    visibleFields: VisibleFields,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onDelete: () -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    val percent = ((record.progressFraction) * 100).toInt().coerceIn(0, 100)
    val relativeTime = formatRecentsRelativeTime(record.lastWatchedTimestamp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cardSurface {
                this
                    .clip(RoundedCornerShape(16.dp))
                    .background(com.example.ui.components.cardTone(cardBg))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .playedProgressFill(if (visibleFields.showProgressBar) record.progressFraction else 0f, isDark, RoundedCornerShape(16.dp))
            }
            .clickable(onClick = onResume)
            .padding(14.dp)
            .testTag("recent_audio_card_${record.title.hashCode()}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Artwork / Thumbnail
            if (visibleFields.showThumbnails) {
                Box(
                    modifier = Modifier
                        .size(width = 100.dp, height = 62.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isDark) Neutral.D0F172A else Neutral.E2E8F0)
                        .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val trackItem = remember(record) { record.toAudioTrackItem() }
                    AudioTrackThumbnail(
                        track = trackItem,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 10.dp,
                        fallbackIcon = Icons.Filled.MusicNote,
                        fallbackIconSize = 24.dp
                    )

                    ThumbnailPlayedProgress(record.progressFraction, visibleFields.showProgressBar)

                    // Playback progress badge on top of artwork
                    if (percent > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.78f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "$percent%",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                // Title and Online badge row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = record.title.ifBlank { "Recent Audio" },
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (record.isOnline) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF10B981).copy(alpha = 0.18f))
                                .border(1.dp, Color(0xFF10B981).copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 1.5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                                Text(
                                    text = "ONLINE",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF10B981),
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                // Artist
                Text(
                    text = record.artist.ifBlank { if (record.isOnline) "Online Audio" else "Audio Track" },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = primaryText.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                val subtitleDetails = mutableListOf<String>()
                if (visibleFields.showDuration && record.durationMs > 0L) {
                    subtitleDetails.add("${record.formattedPosition} / ${record.formattedDuration}")
                }
                if (visibleFields.showDate) {
                    subtitleDetails.add(relativeTime)
                }
                if (visibleFields.showExtension && !record.isOnline && record.path.isNotBlank()) {
                    val ext = File(record.path).extension
                    if (ext.isNotBlank()) subtitleDetails.add(".$ext".uppercase())
                }

                Text(
                    text = subtitleDetails.joinToString(" • ").ifEmpty { "${record.formattedPosition} • $relativeTime" },
                    fontSize = 11.5.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (visibleFields.showPath && record.path.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (record.isOnline) "Online Stream" else (File(record.path).parent ?: record.path),
                        fontSize = 10.sp,
                        color = secondaryText.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Remove button
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Remove from history",
                    tint = secondaryText.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Action Buttons: Resume & Restart
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Resume Button
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentGradient)
                    .clickable(onClick = onResume)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (record.positionMs > 1000L) "Resume (${record.formattedPosition})" else "Play",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Restart Button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDark) Neutral.D334155 else Neutral.E2E8F0)
                    .clickable(onClick = onRestart)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyledIcon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = null,
                        tint = primaryText,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Restart",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText
                    )
                }
            }
        }
    }
}

fun AudioPlaybackResume.toAudioTrackItem(): AudioTrackItem {
    val uri = try { if (uriString.isNotBlank()) Uri.parse(uriString) else Uri.EMPTY } catch (_: Throwable) { Uri.EMPTY }
    return AudioTrackItem(
        id = id,
        uri = uri,
        title = title.ifBlank { path.substringAfterLast('/').ifBlank { "Recent Audio" } },
        artist = artist,
        album = album,
        durationMs = durationMs,
        path = path,
        sizeBytes = 0L,
        format = if (isOnline) "STREAM" else path.substringAfterLast('.', ""),
        dateModified = lastWatchedTimestamp / 1000L,
        thumbnailUrl = thumbnailUrl
    )
}

internal fun formatRecentsRelativeTime(timestamp: Long): String {
    if (timestamp <= 0L) return "Recently"
    val diff = System.currentTimeMillis() - timestamp
    val seconds = diff / 1000
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24
    return when {
        days > 30 -> "${days / 30}mo ago"
        days > 0 -> "${days}d ago"
        hours > 0 -> "${hours}h ago"
        minutes > 0 -> "${minutes}m ago"
        else -> "Just now"
    }
}

internal fun formatRecentsDuration(durationMs: Long): String {
    if (durationMs <= 0) return "00:00"
    val totalSec = durationMs / 1000
    val sec = totalSec % 60
    val min = (totalSec / 60) % 60
    val hr = totalSec / 3600
    return if (hr > 0) {
        String.format("%d:%02d:%02d", hr, min, sec)
    } else {
        String.format("%02d:%02d", min, sec)
    }
}

internal fun formatRecentsFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format("%.1f GB", gb)
        mb >= 1.0 -> String.format("%.1f MB", mb)
        kb >= 1.0 -> String.format("%.0f KB", kb)
        else -> "$bytes B"
    }
}
