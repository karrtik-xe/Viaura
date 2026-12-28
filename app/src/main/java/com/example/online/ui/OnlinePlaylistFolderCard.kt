package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.R
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.LightGlassBorder
import com.example.util.OnlineMusicService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Mini song/video preview shown when holding a folder playlist (umbrella fan-out). */
internal data class FolderPreviewItem(
    val title: String,
    val thumbnailUrl: String?
)

private val folderPreviewMemoryCache = ConcurrentHashMap<String, List<FolderPreviewItem>>()

/** Extracts a rich dark/warm folder pocket background color from a cover bitmap (matches screenshot styling). */
private fun extractDominantFolderTint(bmp: Bitmap?, fallback: Color): Color {
    if (bmp == null || bmp.width <= 0 || bmp.height <= 0) return fallback
    return try {
        val sx = (bmp.width / 8).coerceAtLeast(1)
        val sy = (bmp.height / 8).coerceAtLeast(1)
        var rSum = 0L; var gSum = 0L; var bSum = 0L; var n = 0L
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (r + g + b in 45..700) {
                    rSum += r; gSum += g; bSum += b; n++
                }
                x += sx
            }
            y += sy
        }
        if (n == 0L) return fallback
        val r = ((rSum / n) * 0.42f).toInt().coerceIn(24, 145)
        val g = ((gSum / n) * 0.36f).toInt().coerceIn(18, 125)
        val b = ((bSum / n) * 0.36f).toInt().coerceIn(20, 130)
        Color(red = r, green = g, blue = b, alpha = 255)
    } catch (_: Throwable) {
        fallback
    }
}

/**
 * Layered folder-style playlist card:
 * - Audio playlists use 1:1 square proportion (`folderAspectRatio = 1f`); Video playlists use landscape 16:10.
 * - Compact back folder tab + subtle peeking slice of the next song/video above the front pocket.
 * - Bottom-right badge uses Viaura's native playlist icon (`R.drawable.viaura_playlist_audio` / `viaura_playlist_video`).
 * - Touch & Hold fans out inner items upward directly out of THIS folder via anchored [PopupPositionProvider],
 *   and cleanly folds/vanishes as soon as the finger lifts.
 */
@Composable
internal fun OnlinePlaylistFolderCard(
    title: String,
    subtitle: String,
    covers: List<String>,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier,
    folderAspectRatio: Float = 1f,
    playlistBadgeRes: Int = R.drawable.viaura_playlist_audio,
    isWatchLater: Boolean = false,
    playlistUrl: String? = null,
    previewItems: List<FolderPreviewItem> = emptyList(),
    onClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentOnClick by rememberUpdatedState(onClick)
    val currentPlaylistUrl by rememberUpdatedState(playlistUrl)

    var dynamicPreviews by remember(playlistUrl, previewItems) {
        mutableStateOf(
            if (previewItems.isNotEmpty()) previewItems
            else playlistUrl?.let { folderPreviewMemoryCache[it] }.orEmpty()
        )
    }

    val primaryCover = covers.firstOrNull() ?: dynamicPreviews.firstOrNull()?.thumbnailUrl
    val peekCover = covers.getOrNull(1) ?: dynamicPreviews.getOrNull(1)?.thumbnailUrl ?: primaryCover
    var primaryBmp by remember(primaryCover) { mutableStateOf<Bitmap?>(primaryCover?.let { omThumbCache.get(it) }) }
    LaunchedEffect(primaryCover) {
        if (!primaryCover.isNullOrBlank() && primaryBmp == null) {
            val loaded = loadRemoteAudioThumbnail(primaryCover, targetSizePx = 420)
            if (loaded != null) {
                omThumbCache.put(primaryCover, loaded)
                primaryBmp = loaded
            }
        }
    }

    var peekBmp by remember(peekCover) { mutableStateOf<Bitmap?>(peekCover?.let { omThumbCache.get(it) }) }
    LaunchedEffect(peekCover) {
        if (!peekCover.isNullOrBlank() && peekBmp == null) {
            val loaded = loadRemoteAudioThumbnail(peekCover, targetSizePx = 320)
            if (loaded != null) {
                omThumbCache.put(peekCover, loaded)
                peekBmp = loaded
            }
        }
    }

    val defaultPocketTint = if (isDark) Color(0xFF33262A) else Color(0xFF4B373D)
    val pocketColor = remember(primaryBmp, isWatchLater, isDark) {
        if (isWatchLater) Color(0xFFF6F7FA) else extractDominantFolderTint(primaryBmp, defaultPocketTint)
    }
    val backTabColor = remember(pocketColor, isWatchLater) {
        if (isWatchLater) Color(0xFF696B70)
        else Color(
            red = (pocketColor.red * 0.65f + 0.14f).coerceIn(0f, 1f),
            green = (pocketColor.green * 0.65f + 0.12f).coerceIn(0f, 1f),
            blue = (pocketColor.blue * 0.65f + 0.12f).coerceIn(0f, 1f),
            alpha = 0.92f
        )
    }

    val fanProgress = remember { Animatable(0f) }
    var showFanPopup by remember { mutableStateOf(false) }
    var holdActive by remember { mutableStateOf(false) }
    var holdSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(holdActive) {
        if (holdActive) {
            showFanPopup = true
            fanProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.66f, stiffness = 340f)
            )
        } else if (showFanPopup) {
            fanProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 620f)
            )
            showFanPopup = false
        }
    }

    val fanItems = remember(dynamicPreviews, covers, title) {
        when {
            dynamicPreviews.isNotEmpty() -> dynamicPreviews.take(5)
            covers.isNotEmpty() -> covers.take(5).mapIndexed { i, url -> FolderPreviewItem("Track ${i + 1}", url) }
            else -> emptyList()
        }
    }

    val borderCol = if (isDark) DarkGlassBorder else LightGlassBorder
    val scaleOnHold = 1f - 0.04f * fanProgress.value

    Column(
        modifier = modifier
            .pointerInput(currentPlaylistUrl, fanItems.size) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downId = down.id
                    var cancelled = false
                    var longPressed = false
                    val mySeq = ++holdSeq
                    val holdJob = scope.launch {
                        delay(220L)
                        if (!cancelled && mySeq == holdSeq) {
                            longPressed = true
                            holdActive = true
                            try {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            } catch (_: Throwable) {}
                            val plUrl = currentPlaylistUrl
                            if (!plUrl.isNullOrBlank() && dynamicPreviews.isEmpty()) {
                                val fetched = withContext(Dispatchers.IO) {
                                    runCatching { OnlineMusicService.fetchPlaylistDetails(plUrl) }.getOrNull()
                                }
                                if (fetched != null && fetched.tracks.isNotEmpty()) {
                                    val mapped = fetched.tracks.take(6).map { FolderPreviewItem(it.title, it.thumbnailUrl) }
                                    folderPreviewMemoryCache[plUrl] = mapped
                                    dynamicPreviews = mapped
                                }
                            }
                        }
                    }

                    var movedDist = 0f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == downId } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) break
                        val delta = change.positionChange()
                        movedDist += kotlin.math.hypot(delta.x, delta.y)
                        if (!longPressed && movedDist > slop) {
                            cancelled = true
                            holdJob.cancel()
                            break
                        }
                        if (longPressed) {
                            change.consume()
                        }
                    }
                    holdJob.cancel()
                    if (longPressed) {
                        holdActive = false
                    } else if (!cancelled) {
                        currentOnClick()
                    }
                }
            }
    ) {
        // Folder stack anchored inside Box so umbrella Popup attaches directly above this folder!
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(folderAspectRatio)
                .graphicsLayer {
                    scaleX = scaleOnHold
                    scaleY = scaleOnHold
                }
        ) {
            // 1. Compact folder back tab peeking subtly above pocket
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(14.dp)
                    .align(Alignment.TopCenter)
                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                    .background(backTabColor)
            )

            // 2. Subtle top peek of the next song / video right behind pocket lip
            val hasNextSlice = !isWatchLater && (covers.size >= 2 || dynamicPreviews.size >= 2 || peekBmp != null)
            if (hasNextSlice) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(11.dp)
                        .align(Alignment.TopCenter)
                        .padding(top = 3.dp)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(if (isDark) Color(0xFF28282E) else Color(0xFFE5E7EB))
                ) {
                    peekBmp?.let { b ->
                        Image(
                            bitmap = b.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().alpha(0.92f)
                        )
                    }
                }
            }

            // 3. Front rounded folder pocket
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 7.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(pocketColor)
                    .border(
                        width = if (isWatchLater) 1.dp else 0.8.dp,
                        color = if (isWatchLater) Color.White.copy(alpha = 0.65f) else borderCol.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isWatchLater) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = title,
                        tint = Color(0xFF0E0F12),
                        modifier = Modifier.size(40.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.08f),
                                        Color.Black.copy(alpha = 0.14f)
                                    )
                                )
                            )
                    )
                    // Cover fills center nicely for both 1:1 Audio & 16:10 Video folders
                    Box(
                        modifier = Modifier
                            .then(
                                if (folderAspectRatio > 1.2f) Modifier.fillMaxSize()
                                else Modifier.fillMaxHeight().aspectRatio(1f)
                            )
                            .clip(RoundedCornerShape(if (folderAspectRatio > 1.2f) 16.dp else 6.dp))
                            .background(Color.Black.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center
                    ) {
                        primaryBmp?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    // Bottom-right badge using Viaura's own player playlist icon
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 8.dp, bottom = 8.dp)
                            .size(width = 34.dp, height = 28.dp)
                            .clip(CircleShape)
                            .background(Color(0xC2141418))
                            .border(0.6.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                            drawableRes = playlistBadgeRes,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Anchored Umbrella / Fan-out Popup positioned directly out of THIS folder's top edge
            if (showFanPopup) {
                val overlapPx = with(density) { 26.dp.roundToPx() }
                val marginPx = with(density) { 12.dp.roundToPx() }
                val provider = remember(overlapPx, marginPx) {
                    object : PopupPositionProvider {
                        override fun calculatePosition(
                            anchorBounds: IntRect,
                            windowSize: IntSize,
                            layoutDirection: LayoutDirection,
                            popupContentSize: IntSize
                        ): IntOffset {
                            val x = (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
                                .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                            val y = (anchorBounds.top - popupContentSize.height + overlapPx)
                                .coerceAtLeast(marginPx)
                            return IntOffset(x, y)
                        }
                    }
                }
                val p = fanProgress.value.coerceIn(0f, 1f)
                Popup(
                    popupPositionProvider = provider,
                    properties = PopupProperties(focusable = false, clippingEnabled = false)
                ) {
                    Box(
                        modifier = Modifier
                            .width(260.dp)
                            .height(175.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val displayItems = fanItems.ifEmpty {
                            listOf(FolderPreviewItem(title.ifBlank { "Playlist" }, primaryCover))
                        }
                        val count = displayItems.size
                        val spreadRadiusPx = with(density) { 82.dp.toPx() }
                        val liftHeightPx = with(density) { 84.dp.toPx() }

                        displayItems.forEachIndexed { idx, item ->
                            val fraction = if (count <= 1) 0f else (idx.toFloat() / (count - 1).toFloat()) * 2f - 1f
                            val angleDeg = fraction * 26f
                            val angleRad = (angleDeg * PI / 180.0).toFloat()
                            val tx = sin(angleRad) * spreadRadiusPx * p
                            val ty = -(liftHeightPx * (0.72f + 0.28f * cos(angleRad))) * p

                            UmbrellaFanPreviewTile(
                                item = item,
                                isDark = isDark,
                                modifier = Modifier
                                    .padding(bottom = 6.dp)
                                    .graphicsLayer {
                                        translationX = tx
                                        translationY = ty
                                        rotationZ = angleDeg * p
                                        val s = 0.42f + 0.58f * p
                                        scaleX = s
                                        scaleY = s
                                        alpha = p
                                    }
                            )
                        }
                    }
                }
            }
        }

        if (title.isNotBlank()) {
            Text(
                text = title,
                color = primaryText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 7.dp)
            )
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = secondaryText,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UmbrellaFanPreviewTile(
    item: FolderPreviewItem,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    var bmp by remember(item.thumbnailUrl) { mutableStateOf<Bitmap?>(item.thumbnailUrl?.let { omThumbCache.get(it) }) }
    LaunchedEffect(item.thumbnailUrl) {
        val url = item.thumbnailUrl
        if (!url.isNullOrBlank() && bmp == null) {
            val loaded = loadRemoteAudioThumbnail(url, targetSizePx = 220)
            if (loaded != null) {
                omThumbCache.put(url, loaded)
                bmp = loaded
            }
        }
    }
    Column(
        modifier = modifier
            .width(74.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isDark) Color(0xEE181A22) else Color(0xF5FFFFFF))
            .border(1.dp, Color.White.copy(alpha = if (isDark) 0.24f else 0.7f), RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (isDark) Color(0xFF27272F) else Color(0xFFE2E8F0)),
            contentAlignment = Alignment.Center
        ) {
            bmp?.let { b ->
                Image(
                    bitmap = b.asImageBitmap(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = item.title,
            color = if (isDark) Color.White else Color(0xFF0F172A),
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}
