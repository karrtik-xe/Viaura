package com.example.ui.components

/**
 * List view episode row and thumbnail LRU cache for the in-player playlist panel.
 * Feature: Player Playlist Rows. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlueStrong
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import com.example.ui.theme.AccentSkyBlue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.VideoItem
import kotlinx.coroutines.delay

/** Loaded episode pictures, so the floating drag copy (and re-shown rows) never flash an empty placeholder. */
private val episodeRowThumbCache = android.util.LruCache<String, Bitmap>(48)

/**
 * Single Playlist Episode Row with smooth continuous Drag-to-Reorder matching ControlLayoutEditor
 */
@Composable
internal fun PlaylistEpisodeRow(
    index: Int,
    title: String,
    durationText: String,
    qualityText: String,
    isCurrent: Boolean,
    videoItem: VideoItem?,
    thumbnailStrategy: com.example.ui.state.ThumbnailStrategy,
    thumbnailQuality: com.example.ui.state.ThumbnailQuality,
    thumbnailFallbackSecond: Int,
    isBeingDragged: Boolean,
    visualTranslationY: Float,
    enableDrag: Boolean = true,
    segmentPosition: SegmentPosition = SegmentPosition.Single,
    modifier: Modifier = Modifier,
    onMeasureHeight: (Float) -> Unit,
    onDragStart: (PointerId, Offset, LayoutCoordinates?, LayoutCoordinates?) -> Unit,
    onDragDelta: (Float, Offset, LayoutCoordinates?) -> Unit,
    onDragFinish: () -> Unit,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    // Already-loaded picture is reused (also by the floating copy that follows the finger while dragging), so the drag
    // never shows an empty placeholder frame first (that was the blink).
    val thumbCacheKey = if (videoItem != null) {
        "${videoItem.id}|${videoItem.uri}|${videoItem.path}|${videoItem.thumbnailUrl}|$thumbnailStrategy|$thumbnailQuality|$thumbnailFallbackSecond"
    } else null
    var thumbnailBitmap by remember(videoItem, thumbCacheKey) {
        mutableStateOf<Bitmap?>(thumbCacheKey?.let { episodeRowThumbCache.get(it) })
    }
    var itemCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var handleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The drag gestures below live as long as the row; after a reorder the row sits at a NEW index, so they must always
    // call the newest callbacks (not the ones from the first composition, which still hold the old index).
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)

    LaunchedEffect(
        videoItem?.id,
        videoItem?.uri,
        videoItem?.path,
        videoItem?.thumbnailUrl,
        thumbnailStrategy,
        thumbnailQuality,
        thumbnailFallbackSecond
    ) {
        if (thumbnailBitmap != null) return@LaunchedEffect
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
            val loaded = thumbnailBitmap
            if (loaded != null && thumbCacheKey != null) episodeRowThumbCache.put(thumbCacheKey, loaded)
        }
    }

    // Slightly see-through so the video/background still shows behind the playing item.
    val activeCardBg = sheetWhite(AccentContainerLight)
    val activeBorderColor = AccentSkyBlueStrong
    val normalCardBg = Color(0x0A000000)
    val normalBorderColor = Color(0x14000000)
    val draggedBorderGradient = Brush.linearGradient(listOf(AccentSkyBlue, com.example.ui.theme.AccentMid))

    val segShape = rememberSegmentShape(segmentPosition, outer = 22.dp, inner = 6.dp, originalCorner = 16.dp)
    val shape = if (isBeingDragged) RoundedCornerShape(16.dp) else segShape
    val itemKey = videoItem?.id ?: "$title$index"

    // true only for the floating copy that follows the finger; the invisible in-list row of the same item gets no lifted styling
    val isGhost = isBeingDragged && !enableDrag

    val dragBorderModifier = if (isGhost) {
        Modifier.border(2.dp, draggedBorderGradient, shape)
    } else {
        Modifier.border(
            width = if (isCurrent) 1.5.dp else 1.dp,
            color = if (isCurrent) activeBorderColor else normalBorderColor,
            shape = shape
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (isGhost) 99f else 1f)
            .graphicsLayer {
                translationY = if (isBeingDragged && !isGhost) 0f else visualTranslationY
            }
            // Floating copy: same look as the audio queue (soft shadow under a nearly solid card). The old layer shadow under
            // a see-through card drew a long faint white bar through it.
            .then(if (isGhost) Modifier.shadow(18.dp, shape) else Modifier)
            .clip(shape)
            .background(
                if (isGhost) AccentContainerLight.copy(alpha = 0.92f)
                else if (isCurrent) activeCardBg else normalCardBg
            )
            .then(dragBorderModifier)
            .onGloballyPositioned { coordinates ->
                itemCoordinates = coordinates
                if (coordinates.size.height > 0) {
                    onMeasureHeight(coordinates.size.height.toFloat())
                }
            }
            .pointerInput(itemKey) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val longPress = awaitLongPressOrCancellation(down.id)
                    if (longPress == null) return@awaitEachGesture

                    currentOnDragStart(down.id, longPress.position, itemCoordinates, handleCoordinates)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break

                        val delta = change.positionChange().y
                        if (delta != 0f) {
                            change.consume()
                            currentOnDragDelta(delta, change.position, itemCoordinates)
                        }
                    }
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Thumbnail Box with Episode Number Badge
            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 54.dp)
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
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Top-Left Episode Number Badge (Black rounded square with bold number)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 4.5.dp, vertical = 1.5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$index",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            val isHighlighted = isBeingDragged || isCurrent
            // 2. Middle Content: Title and Metadata Pills (Time and Quality)
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isHighlighted) Neutral.D0F172A else NormalItemColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(
                            iterations = Int.MAX_VALUE,
                            repeatDelayMillis = 1200,
                            initialDelayMillis = 1000
                        )
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Time Pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isHighlighted) AccentSkyBlueStrong.copy(alpha = 0.13f) else Color(0x18000000))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = durationText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isHighlighted) AccentSkyBlueStrong else NormalItemColor.copy(alpha = 0.85f)
                        )
                    }

                    // Quality Pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isHighlighted) AccentSkyBlueStrong.copy(alpha = 0.13f) else Color(0x18000000))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = qualityText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isHighlighted) AccentSkyBlueStrong else NormalItemColor.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 3. Playing Badge (if active)
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(sheetWhite(AccentContainerLight))
                        .border(1.dp, AccentSkyBlueStrong, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Playing",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentSkyBlueStrong
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            // 4. Two-line Drag Handle (=) that also immediately accepts vertical drag
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isBeingDragged) ActiveHighlightColor.copy(alpha = 0.15f) else Color.Transparent)
                    .onGloballyPositioned { handleCoordinates = it }
                    .then(
                        if (enableDrag) {
                            Modifier.pointerInput(itemKey) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val longPress = awaitLongPressOrCancellation(down.id)
                                    if (longPress != null) {
                                        currentOnDragStart(down.id, longPress.position, itemCoordinates, handleCoordinates)
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) break
                                            val delta = change.positionChange().y
                                            if (delta != 0f) {
                                                change.consume()
                                                currentOnDragDelta(delta, change.position, itemCoordinates)
                                            }
                                        }
                                    }
                                }
                            }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 20.dp, height = 2.5.dp)
                            .clip(RoundedCornerShape(1.2.dp))
                            .background(if (isBeingDragged) ActiveHighlightColor else Neutral.S64748B)
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 20.dp, height = 2.5.dp)
                            .clip(RoundedCornerShape(1.2.dp))
                            .background(if (isBeingDragged) ActiveHighlightColor else Neutral.S64748B)
                    )
                }
            }
        }
    }
}
