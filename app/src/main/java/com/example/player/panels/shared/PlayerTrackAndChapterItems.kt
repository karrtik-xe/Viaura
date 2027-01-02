package com.example.ui.components

/**
 * Reusable swipeable/selectable track rows and chapter row items for player modal panels.
 * Feature: Player Track & Chapter Rows. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.isAppInDarkTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.Icons
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.PlayerMediaTrack
import com.example.ai.TrackTranslationStatus
import com.example.subtitles.generate.TrackGenerationStatus
import com.example.R
import java.util.Locale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

// =========================================================================
// REUSABLE SUB-COMPONENTS & ROWS (MATCHING SCREENSHOT AESTHETICS)
// =========================================================================

internal fun trackMetadataTags(
    track: PlayerMediaTrack,
    showMediaInfo: Boolean = true,
    selectionLabel: String? = null
): List<String> = buildList {
    if (!selectionLabel.isNullOrBlank()) add(selectionLabel)
    if (showMediaInfo) {
        formatLanguageName(track.language).takeIf { it.isNotBlank() }?.let(::add)
        track.language.trim().takeIf { it.isNotBlank() }?.let { add(it.uppercase(Locale.ROOT)) }
        resolveTrackFormatBadge(track)?.takeIf { it.isNotBlank() }?.let(::add)
    }
    if (track.isDefault) add("Default")
    if (track.isForced) add("Forced")
}.distinct()

@Composable
internal fun SwipeableTrackItem(
    primaryTitle: String,
    badgeTag: String?,
    metadataTags: List<String> = emptyList(),
    isSelected: Boolean,
    isSecondary: Boolean = false,
    isLastTouched: Boolean = false,
    selectedColor: Color = ActiveHighlightColor,
    selectedBgColor: Color = ActiveItemBg,
    selectionTag: String? = null,
    translationStatus: TrackTranslationStatus = TrackTranslationStatus.Idle,
    generationStatus: TrackGenerationStatus = TrackGenerationStatus.Idle,
    onCancelGenerate: (() -> Unit)? = null,
    onCancelTranslate: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    // false (default): swipe RIGHT -> LEFT removes the row (audio tracks).
    // true: swipe LEFT -> RIGHT removes the row (uploaded subtitles).
    swipeLeftToRightToRemove: Boolean = false,
    segmentPosition: SegmentPosition = SegmentPosition.Single,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (onRemove == null) {
        SelectableTrackItem(
            indexNumber = null,
            primaryTitle = primaryTitle,
            badgeTag = badgeTag,
            metadataTags = metadataTags,
            isSelected = isSelected,
            isSecondary = isSecondary,
            isLastTouched = isLastTouched,
            selectedColor = selectedColor,
            selectedBgColor = selectedBgColor,
            selectionTag = selectionTag,
            translationStatus = translationStatus,
            generationStatus = generationStatus,
            onCancelGenerate = onCancelGenerate,
            onCancelTranslate = onCancelTranslate,
            segmentPosition = segmentPosition,
            onClick = onClick
        )
        return
    }

    val coroutineScope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    var isDismissed by remember { mutableStateOf(false) }
    var rowWidthPx by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 85.dp.toPx() }
    val cornerPx = with(density) { 12.dp.toPx() }
    val rowShape = rememberSegmentShape(segmentPosition, outer = 20.dp, inner = 6.dp, originalCorner = 12.dp)
    // +1 = the row travels to the right, -1 = to the left while it is being removed.
    val dir = if (swipeLeftToRightToRemove) 1f else -1f
    val removeRed = Color(0xFFEF4444)

    AnimatedVisibility(
        visible = !isDismissed,
        exit = shrinkVertically(
            animationSpec = tween(220, easing = FastOutSlowInEasing),
            shrinkTowards = Alignment.Top
        ) + fadeOut(animationSpec = tween(160)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowWidthPx = it.width.toFloat() }
                .clip(rowShape)
                // Red "remove" surface: drawn behind the row, only in the strip the row has
                // already slid away from, so the whole card visibly slides (not just its text).
                .drawBehind {
                    val revealed = kotlin.math.abs(offsetX.value)
                    if (revealed > 1f) {
                        val progress = (revealed / dismissThresholdPx).coerceIn(0f, 1f)
                        val w = revealed.coerceAtMost(size.width)
                        val left = if (dir > 0f) 0f else size.width - w
                        drawRoundRect(
                            color = removeRed.copy(alpha = 0.18f + 0.42f * progress),
                            topLeft = Offset(left, 0f),
                            size = androidx.compose.ui.geometry.Size(w, size.height),
                            cornerRadius = CornerRadius(cornerPx, cornerPx)
                        )
                    }
                }
        ) {
            // Icon + label of the remove action, sitting on the red surface.
            Row(
                modifier = Modifier
                    .align(if (dir > 0f) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 14.dp)
                    .graphicsLayer {
                        val revealed = kotlin.math.abs(offsetX.value)
                        val p = ((revealed - dismissThresholdPx * 0.35f) /
                            (dismissThresholdPx * 0.65f)).coerceIn(0f, 1f)
                        alpha = p
                        scaleX = 0.8f + 0.2f * p
                        scaleY = 0.8f + 0.2f * p
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StyledIcon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Remove",
                    tint = removeRed,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Remove",
                    color = removeRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            // Draggable row (the complete card slides as one piece)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .graphicsLayer {
                        val progress = (kotlin.math.abs(offsetX.value) / (rowWidthPx.takeIf { it > 0f } ?: 900f))
                            .coerceIn(0f, 1f)
                        alpha = 1f - 0.5f * progress
                    }
                    .pointerInput(swipeLeftToRightToRemove) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                totalDrag = 0f
                            },
                            onDragEnd = {
                                coroutineScope.launch {
                                    if (kotlin.math.abs(offsetX.value) > dismissThresholdPx) {
                                        val exitTarget = dir * ((rowWidthPx.takeIf { it > 0f } ?: 900f) + 40f)
                                        offsetX.animateTo(
                                            targetValue = exitTarget,
                                            animationSpec = tween(200, easing = FastOutSlowInEasing)
                                        )
                                        isDismissed = true
                                        // Let the row finish collapsing before it leaves the list.
                                        delay(230)
                                        onRemove()
                                    } else {
                                        offsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                coroutineScope.launch {
                                    offsetX.animateTo(0f, animationSpec = tween(150))
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                totalDrag += dragAmount
                                // Only the removal direction moves the row; the opposite direction
                                // is ignored so the row can never be pushed the wrong way.
                                val inRemoveDirection = totalDrag * dir > 0f
                                if (inRemoveDirection) {
                                    change.consume()
                                    coroutineScope.launch {
                                        val next = offsetX.value + dragAmount
                                        offsetX.snapTo(if (dir > 0f) next.coerceAtLeast(0f) else next.coerceAtMost(0f))
                                    }
                                }
                            }
                        )
                    }
            ) {
                SelectableTrackItem(
                    indexNumber = null,
                    primaryTitle = primaryTitle,
                    badgeTag = badgeTag,
                    metadataTags = metadataTags,
                    isSelected = isSelected,
                    isSecondary = isSecondary,
                    isLastTouched = isLastTouched,
                    selectedColor = selectedColor,
                    selectedBgColor = selectedBgColor,
                    selectionTag = selectionTag,
                    translationStatus = translationStatus,
                    generationStatus = generationStatus,
                    onCancelGenerate = onCancelGenerate,
                    onCancelTranslate = onCancelTranslate,
                    segmentPosition = segmentPosition,
                    onClick = onClick
                )
            }
        }
    }
}

@Composable
internal fun SelectableTrackItem(
    indexNumber: String?,
    primaryTitle: String,
    badgeTag: String?,
    metadataTags: List<String> = emptyList(),
    isSelected: Boolean,
    isSecondary: Boolean = false,
    isLastTouched: Boolean = false,
    selectedColor: Color = ActiveHighlightColor,
    selectedBgColor: Color = ActiveItemBg,
    selectionTag: String? = null,
    translationStatus: TrackTranslationStatus = TrackTranslationStatus.Idle,
    generationStatus: TrackGenerationStatus = TrackGenerationStatus.Idle,
    onCancelGenerate: (() -> Unit)? = null,
    onCancelTranslate: (() -> Unit)? = null,
    segmentPosition: SegmentPosition = SegmentPosition.Single,
    onClick: () -> Unit
) {
    val darkGlass = LocalSheetIsLowGlassOpacity.current || isAppInDarkTheme()
    val effectiveSelectedBg = if (selectedBgColor == ActiveItemBg) {
        if (darkGlass) AccentSkyBlue.copy(alpha = 0.20f) else AccentContainerLight.copy(alpha = 0.44f)
    } else {
        selectedBgColor
    }
    val selectedTitleColor = if (darkGlass) NormalItemColor else Neutral.D0F172A
    val expressive = com.example.ui.components.LocalMaterial3Expressive.current
    val rowShape = rememberSegmentShape(segmentPosition, outer = 20.dp, inner = 6.dp, originalCorner = 12.dp)
    val unselectedBg = if (!expressive) {
        Color.Transparent
    } else if (LocalLiquidGlass.current) {
        Color.White.copy(alpha = if (isAppInDarkTheme()) 0.06f else 0.30f)
    } else {
        SheetButtonBgColor.copy(alpha = 0.50f)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(if (isSelected) effectiveSelectedBg else unselectedBg)
            .cardBounceClick(scaleDown = 0.98f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Radio circle indicator — gradient ring while selected (per AI
                    // Translate UI spec), plain ring otherwise.
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .then(
                                if (isSelected) {
                                    if (isSecondary) {
                                        Modifier.border(width = 1.8.dp, color = AccentSkyBlue, shape = CircleShape)
                                    } else {
                                        Modifier.border(width = 1.8.dp, brush = AccentGradient, shape = CircleShape)
                                    }
                                } else {
                                    Modifier.border(
                                        width = 1.8.dp,
                                        color = LocalSheetSecondaryTextColor.current.copy(alpha = 0.5f),
                                        shape = CircleShape
                                    )
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (isSecondary) {
                                            Modifier.background(AccentSkyBlue)
                                        } else {
                                            Modifier.background(AccentGradient)
                                        }
                                    )
                            )
                        }
                    }

                    val fullText = if (!indexNumber.isNullOrBlank()) "$indexNumber $primaryTitle" else primaryTitle
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(
                            text = fullText,
                            color = if (isSelected) selectedTitleColor else NormalItemColor,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val hasLeadingAiChip = translationStatus is TrackTranslationStatus.Completed ||
                            (generationStatus is TrackGenerationStatus.Completed && generationStatus.languageLabel.isNotBlank()) ||
                            generationStatus is TrackGenerationStatus.Generating
                        if (metadataTags.isNotEmpty() || hasLeadingAiChip) {
                            Row(
                                modifier = Modifier.padding(top = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Leading icon + language/status chip FIRST (same compact pill style as metadata tags)
                                if (translationStatus is TrackTranslationStatus.Completed) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(AccentSkyBlue.copy(alpha = 0.16f))
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        StyledIcon(
                                            drawableRes = R.drawable.viaura_aitranslate,
                                            contentDescription = null,
                                            tint = AccentSkyBlue,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = translationStatus.languageLabel,
                                            color = AccentSkyBlue,
                                            fontSize = 9.sp,
                                            lineHeight = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (generationStatus is TrackGenerationStatus.Completed && generationStatus.languageLabel.isNotBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(AccentSkyBlue.copy(alpha = 0.16f))
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        StyledIcon(
                                            drawableRes = R.drawable.viaura_generate_subtitle,
                                            contentDescription = null,
                                            tint = AccentSkyBlue,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = generationStatus.languageLabel,
                                            color = AccentSkyBlue,
                                            fontSize = 9.sp,
                                            lineHeight = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                } else if (generationStatus is TrackGenerationStatus.Generating) {
                                    val genChipText = when {
                                        generationStatus.isFinalizing -> "Finalizing..."
                                        generationStatus.languageLabel.isNotBlank() && generationStatus.etaSeconds != null -> {
                                            val eta = generationStatus.etaSeconds
                                            val etaTxt = if (eta >= 60) "${eta / 60}m ${eta % 60}s" else "${eta}s"
                                            "${generationStatus.languageLabel} • ~$etaTxt"
                                        }
                                        generationStatus.languageLabel.isNotBlank() -> generationStatus.languageLabel
                                        else -> "Generating..."
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(AccentSkyBlue.copy(alpha = 0.16f))
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        StyledIcon(
                                            drawableRes = R.drawable.viaura_generate_subtitle,
                                            contentDescription = null,
                                            tint = AccentSkyBlue,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = genChipText,
                                            color = AccentSkyBlue,
                                            fontSize = 9.sp,
                                            lineHeight = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }

                                metadataTags.forEach { tag ->
                                    val isSelection = tag == "Primary" || tag == "Secondary"
                                    Text(
                                        text = tag,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                if (isSelection) selectedColor.copy(alpha = 0.16f)
                                                else LocalSheetSecondaryTextColor.current.copy(alpha = 0.09f)
                                            )
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                        color = if (isSelection) selectedColor
                                        else if (isSelected) selectedTitleColor.copy(alpha = 0.82f) else SecondaryTextColor,
                                        fontSize = 9.sp,
                                        lineHeight = 10.sp,
                                        fontWeight = if (isSelection || tag == "Default" || tag == "Forced") FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!selectionTag.isNullOrBlank()) {
                        val isSecTag = isSecondary || selectionTag == "S"
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isSecTag) AccentSkyBlue.copy(alpha = 0.15f) else AccentSkyBlueStrong.copy(alpha = 0.15f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = selectionTag,
                                color = if (isSecTag) AccentSkyBlue else Color(0xFF0369A1),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }

                    if (translationStatus is TrackTranslationStatus.Translating) {
                        SubtitleTranslateProgressRing(translationStatus.progressPercent, onCancel = onCancelTranslate)
                    } else if (generationStatus is TrackGenerationStatus.Generating) {
                        SubtitleGenerateProgressRing(generationStatus.progressPercent, onCancel = onCancelGenerate)
                    }

                    if (!badgeTag.isNullOrBlank()) {
                        Text(
                            text = badgeTag,
                            color = if (isSelected) Color(0xFF0369A1) else SecondaryTextColor,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelectableChapterItem(
    indexNumber: String,
    title: String,
    timestamp: String,
    isCurrent: Boolean,
    segmentPosition: SegmentPosition = SegmentPosition.Single,
    onClick: () -> Unit
) {
    val darkGlass = LocalSheetIsLowGlassOpacity.current || isAppInDarkTheme()
    val effectiveCurrentBg = if (darkGlass) AccentSkyBlue.copy(alpha = 0.20f) else AccentContainerLight.copy(alpha = 0.44f)
    val currentTitleColor = if (darkGlass) NormalItemColor else Neutral.D0F172A
    val expressive = com.example.ui.components.LocalMaterial3Expressive.current
    val rowShape = rememberSegmentShape(segmentPosition, outer = 20.dp, inner = 6.dp, originalCorner = 12.dp)
    val unselectedBg = if (!expressive) {
        Color.Transparent
    } else if (LocalLiquidGlass.current) {
        Color.White.copy(alpha = if (isAppInDarkTheme()) 0.06f else 0.30f)
    } else {
        SheetButtonBgColor.copy(alpha = 0.50f)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(if (isCurrent) effectiveCurrentBg else unselectedBg)
            .cardBounceClick(scaleDown = 0.98f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$indexNumber $title",
                color = if (isCurrent) currentTitleColor else NormalItemColor,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(16.dp))

            Text(
                text = timestamp,
                color = if (isCurrent) (if (darkGlass) AccentSkyBlue else AccentSkyBlueStrong) else NormalItemColor.copy(alpha = 0.9f),
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                fontSize = 14.5.sp
            )
        }
    }
}
