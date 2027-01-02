package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.player.PlayerMediaTrack
import com.example.subtitles.generate.TrackGenerationStatus
import com.example.ui.theme.AccentSkyBlue

/**
 * Collapsible "Generated Subtitles (N)" header and swipeable track list for on-device
 * tinyasr-generated subtitles inside SubtitleSelectionPanel.
 * Feature: Subtitle Selection Panel. Entry point: SubtitleSelectionPanel.
 * Documented in: brain/categories/subtitles.md.
 */
@Composable
internal fun SubtitleGeneratedSectionHeader(
    count: Int,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onToggleExpanded() }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StyledIcon(
                drawableRes = R.drawable.viaura_generate_subtitle,
                contentDescription = null,
                tint = AccentSkyBlue,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Generated Subtitles ($count)",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = NormalItemColor
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Generated",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = SecondaryTextColor
            )
            val arrowRotation by animateFloatAsState(
                targetValue = if (isExpanded) 180f else 0f,
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                label = "generatedArrowRotation"
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onToggleExpanded() },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    drawableRes = R.drawable.viaura_list_arrow_down,
                    contentDescription = if (isExpanded) "Collapse generated subtitles" else "Expand generated subtitles",
                    tint = SecondaryTextColor,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = arrowRotation }
                )
            }
        }
    }
}

@Composable
internal fun SubtitleGeneratedSectionList(
    tracks: List<PlayerMediaTrack>,
    isExpanded: Boolean,
    showMediaInfo: Boolean,
    lastTouchedTrackId: Int,
    generationStatusByTrackId: Map<Int, TrackGenerationStatus>,
    isPrimaryTrack: (Int) -> Boolean,
    isSecondaryTrack: (Int) -> Boolean,
    onCancelGenerate: (() -> Unit)? = null,
    onRemoveTrack: ((Int) -> Unit)?,
    onTrackClick: (PlayerMediaTrack, String) -> Unit
) {
    AnimatedVisibility(
        visible = isExpanded,
        enter = fadeIn(animationSpec = tween(220)) +
            expandVertically(
                expandFrom = Alignment.Top,
                animationSpec = tween(260, easing = FastOutSlowInEasing)
            ),
        exit = fadeOut(animationSpec = tween(160)) +
            shrinkVertically(
                shrinkTowards = Alignment.Top,
                animationSpec = tween(220, easing = FastOutSlowInEasing)
            )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(expressiveListSpacing(original = 4.dp))
        ) {
            tracks.forEachIndexed { idx, track ->
                val isPrimary = isPrimaryTrack(track.id)
                val isSecondary = isSecondaryTrack(track.id)
                val isSelected = isPrimary || isSecondary
                val isLastTouched = isSelected && (lastTouchedTrackId == track.id)
                val selectedColor = if (isSecondary) AccentSkyBlue else ActiveHighlightColor
                val selectedBg = if (isSecondary) AccentSkyBlue.copy(alpha = 0.12f) else ActiveItemBg
                val originalName = track.originalFilename.ifBlank { track.title }
                val cleanName = if (originalName.contains('.')) originalName.substringBeforeLast('.') else originalName

                key(track.id) {
                    SwipeableTrackItem(
                        primaryTitle = cleanName,
                        badgeTag = null,
                        metadataTags = trackMetadataTags(
                            track = track,
                            showMediaInfo = showMediaInfo,
                            selectionLabel = if (isSecondary) "Secondary" else if (isPrimary) "Primary" else null
                        ),
                        isSelected = isSelected,
                        isSecondary = isSecondary,
                        isLastTouched = isLastTouched,
                        selectedColor = selectedColor,
                        selectedBgColor = selectedBg,
                        selectionTag = null,
                        generationStatus = generationStatusByTrackId[track.id] ?: TrackGenerationStatus.Idle,
                        onCancelGenerate = onCancelGenerate,
                        segmentPosition = segmentPositionFor(idx, tracks.size),
                        onRemove = if (onRemoveTrack != null) { { onRemoveTrack(track.id) } } else null,
                        swipeLeftToRightToRemove = true,
                        onClick = { onTrackClick(track, cleanName) }
                    )
                }
            }
        }
    }
}
