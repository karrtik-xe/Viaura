package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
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
import kotlin.math.roundToInt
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
                // ignore extreme white/black pixels so folder picks the vibrant pigment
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
 * Layered folder-style playlist card matching Viaura's folder spec:
 * - Rounded back folder tab behind top edge
 * - Slight peeking slice of the next song/video above the front pocket
 * - Front rounded pocket (pearl white + centered clock for Watch Later, or cover + dominant tint + playlist pill)
 * - Touch & Hold opens an umbrella/fan-out arc of inner tracks/videos; release smoothly folds back in; tap opens playlist.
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

    // Load cover bitmap to derive dominant pocket tint + primary cover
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
        if (isWatchLater) {
            Color(0xFFF6F7FA)
        } else {
            extractDominantFolderTint(primaryBmp, defaultPocketTint)
        }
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

    // Umbrella fan-out animation state on long-press hold
    var cardWindowPos by remember { mutableStateOf(IntOffset.Zero) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val fanProgress = remember { Animatable(0f) }
    var showFanPopup by remember { mutableStateOf(false) }
    var holdActive by remember { mutableStateOf(false) }
    var holdSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(holdActive) {
        if (holdActive) {
            showFanPopup = true
            fanProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.64f, stiffness = 320f)
            )
        } else if (showFanPopup) {
            fanProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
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
            .onGloballyPositioned { coords ->
                val pos = coords.positionInWindow()
                cardWindowPos = IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
                cardSize = coords.size
            }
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
                        if (change == null || !change.pressed) {
                            break
                        }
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
        // Folder stack: Back tab + peeking next song slice + Front liquid pocket
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.36f)
                .graphicsLayer {
                    scaleX = scaleOnHold
                    scaleY = scaleOnHold
                }
        ) {
            // 1. Folder back tab peeking at top
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.78f)
                    .height(22.dp)
                    .align(Alignment.TopCenter)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(backTabColor)
            )

            // 2. Next song / video top slice peeking above the front pocket
            val hasNextSlice = !isWatchLater && (covers.size >= 2 || dynamicPreviews.size >= 2 || peekBmp != null)
            if (hasNextSlice) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(16.dp)
                        .align(Alignment.TopCenter)
                        .padding(top = 5.dp)
                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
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
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(pocketColor)
                    .border(
                        width = if (isWatchLater) 1.dp else 0.8.dp,
                        color = if (isWatchLater) Color.White.copy(alpha = 0.65f) else borderCol.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(18.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isWatchLater) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = title,
                        tint = Color(0xFF0E0F12),
                        modifier = Modifier.size(44.dp)
                    )
                } else {
                    // Subtle glass gradient sheen over dominant folder color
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
                    // Centered artwork card inside pocket
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(4.dp))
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
                    // Bottom-right playlist pill badge (matching screenshot)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 9.dp, bottom = 9.dp)
                            .size(width = 34.dp, height = 28.dp)
                            .clip(CircleShape)
                            .background(Color(0xB818181D))
                            .border(0.6.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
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

    // Umbrella / Fan-out Popup rendered cleanly above window bounds while touch & hold is active
    if (showFanPopup && cardSize.width > 0) {
        val p = fanProgress.value.coerceIn(0f, 1f)
        val popupWidthPx = (cardSize.width * 1.95f).roundToInt().coerceAtLeast(with(density) { 260.dp.roundToPx() })
        val popupHeightPx = with(density) { 210.dp.roundToPx() }
        val offsetX = cardWindowPos.x + (cardSize.width - popupWidthPx) / 2
        val offsetY = (cardWindowPos.y - with(density) { 150.dp.roundToPx() }).coerceAtLeast(with(density) { 24.dp.roundToPx() })

        Popup(
            offset = IntOffset(offsetX, offsetY),
            properties = PopupProperties(focusable = false, clippingEnabled = false)
        ) {
            Box(
                modifier = Modifier
                    .width(with(density) { popupWidthPx.toDp() })
                    .height(with(density) { popupHeightPx.toDp() }),
                contentAlignment = Alignment.BottomCenter
            ) {
                val displayItems = fanItems.ifEmpty {
                    listOf(FolderPreviewItem(title.ifBlank { "Playlist" }, primaryCover))
                }
                val count = displayItems.size
                val spreadRadiusPx = with(density) { 86.dp.toPx() }
                val liftHeightPx = with(density) { 104.dp.toPx() }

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
                            .padding(bottom = 14.dp)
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
