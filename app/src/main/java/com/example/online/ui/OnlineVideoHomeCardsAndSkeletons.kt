package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextSecondary
import com.example.util.OnlineMusicService
import com.example.util.OnlineTrackResult
import kotlinx.coroutines.Dispatchers
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.Neutral
import com.example.util.SubscribedChannelsManager

/**
 * YouTube video/subscription cards, logo avatars, channel group loader & feed skeleton shimmer for [OnlineVideoPanel].
 * Feature: Online Video browsing and search panel (`OnlineVideoPanel`).
 * Entry point: `online/ui/OnlineVideoHomePanel.kt`.
 * Documented in: `brain/categories/online-music-and-video.md`.
 */
internal suspend fun loadSubsGroups(context: android.content.Context): List<SubsChannelGroup> = kotlinx.coroutines.coroutineScope {
    val gate = kotlinx.coroutines.sync.Semaphore(6)
    SubscribedChannelsManager.getAll(context).take(60).map { ch ->
        async(Dispatchers.IO) {
            gate.acquire()
            try {
                val videos = try {
                    OnlineMusicService.fetchChannelLatestVideos(ch.channelUrl, 4)
                } catch (t: kotlinx.coroutines.CancellationException) {
                    throw t
                } catch (_: Throwable) {
                    emptyList()
                }
                SubsChannelGroup(
                    ch,
                    videos.filter { it.videoUrl.isNotBlank() && it.title.isNotBlank() }.map {
                        it.copy(
                            artist = it.artist.ifBlank { ch.name },
                            channelUrl = ch.channelUrl,
                            channelAvatarUrl = it.channelAvatarUrl ?: ch.avatarUrl
                        )
                    }
                )
            } finally {
                gate.release()
            }
        }
    }.awaitAll()
        .sortedByDescending { g -> g.videos.maxOfOrNull { it.uploadDateEpochMs ?: 0L } ?: 0L }
}

/** "3 days ago": the website's own text when there is one, otherwise worked out from the upload time. */
internal fun youtubeAgeText(r: OnlineTrackResult): String {
    // Worked out from the upload time first: the website's relative text ("3 days ago") goes stale once a result is cached.
    val at = r.uploadDateEpochMs ?: 0L
    if (at <= 0L) return r.uploadDateText?.takeIf { it.isNotBlank() }.orEmpty()
    val mins = ((System.currentTimeMillis() - at) / 60_000L).coerceAtLeast(0L)
    return when {
        mins < 1L -> "just now"
        mins < 60L -> "$mins minute${if (mins == 1L) "" else "s"} ago"
        mins < 60L * 24L -> "${mins / 60L} hour${if (mins / 60L == 1L) "" else "s"} ago"
        mins < 60L * 24L * 30L -> "${mins / (60L * 24L)} day${if (mins / (60L * 24L) == 1L) "" else "s"} ago"
        mins < 60L * 24L * 365L -> "${mins / (60L * 24L * 30L)} month${if (mins / (60L * 24L * 30L) == 1L) "" else "s"} ago"
        else -> "${mins / (60L * 24L * 365L)} year${if (mins / (60L * 24L * 365L) == 1L) "" else "s"} ago"
    }
}

internal fun youtubeDurationText(sec: Long): String {
    val h = sec / 3600L
    val m = (sec % 3600L) / 60L
    val s = sec % 60L
    return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
}

/** Round channel logo; the first letter on the app gradient while the logo is missing / loading. */
@Composable
internal fun YouTubeChannelLogo(name: String, avatarUrl: String?, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    var bmp by remember(avatarUrl) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(avatarUrl) {
        if (!avatarUrl.isNullOrBlank()) bmp = loadRemoteAudioThumbnail(avatarUrl, targetSizePx = 160)
    }
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(AccentGradient),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) {
            Image(bitmap = b.asImageBitmap(), contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
        } else {
            Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
        }
    }
}

/**
 * One video in the YouTube-style layout: the same glass card look as the offline video card (thin plain border, rounded top corners),
 * the whole thumbnail on top, and below it the channel logo, the video title (up to 2 lines) and "channel - views - age" on one line.
 * No Subscribe button here: tap the video = play; tap the channel logo = open the channel (subscribe from there).
 */
@Composable
internal fun OnlineYouTubeVideoCard(
    video: OnlineTrackResult,
    isDark: Boolean,
    onClick: () -> Unit,
    onChannelClick: () -> Unit,
    /** Position already watched (unfinished video): a red progress line and "Watched m:ss / m:ss" appear. */
    watchedMs: Long = 0L,
    subscribersText: String? = null
) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) com.example.ui.theme.DarkGlassBorder else com.example.ui.theme.LightGlassBorder
    val shape = RoundedCornerShape(16.dp)

    var thumb by remember(video.thumbnailUrl) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(video.thumbnailUrl) {
        if (!video.thumbnailUrl.isNullOrBlank()) thumb = loadRemoteAudioThumbnail(video.thumbnailUrl, targetSizePx = 900)
    }
    val channelUrl = video.channelUrl
    // one line beside each other: "channel \u2022 views \u2022 age"
    val meta = listOf(video.artist, formatViews(video.viewCount), youtubeAgeText(video)).filter { it.isNotBlank() }.joinToString(" \u2022 ")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .cardSurface(shape = shape) {
                this.liquidGlassOr(shape, isDark, LocalPanelTransparency.current, elevation = 4.dp, backdropBlur = false) {
                    this
                        .clip(shape)
                        .background(cardTone(surfaceColor))
                        // Liquid Glass OFF: the thin plain border of the offline video card (no gradient)
                        .border(1.dp, borderColor, shape)
                }
            }
            .padding(1.dp)
    ) {
        // Whole thumbnail, top corners rounded like the channel banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp))
                .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
                .clickable { onClick() }
        ) {
            val t = thumb
            if (t != null) {
                Image(bitmap = t.asImageBitmap(), contentDescription = video.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (video.isNew) {
                Text(
                    "NEW", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(AccentGradient).padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            if (video.isLive) {
                Text(
                    "LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFE02424)).padding(horizontal = 7.dp, vertical = 2.dp)
                )
            } else if (video.durationSec > 0L) {
                Text(
                    youtubeDurationText(video.durationSec), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (watchedMs > 0L && video.durationSec > 0L) {
                val frac = (watchedMs / 1000f / video.durationSec).coerceIn(0.02f, 1f)
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.35f))) {
                    Box(modifier = Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color(0xFFE02424)))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            YouTubeChannelLogo(
                name = video.artist.ifBlank { "?" }, avatarUrl = video.channelAvatarUrl, size = 40.dp,
                modifier = Modifier.clip(CircleShape).clickable(enabled = !channelUrl.isNullOrBlank()) { onChannelClick() }
            )
            Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onClick() }) {
                Text(
                    video.title, color = primaryText, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (meta.isNotBlank()) {
                    Text(meta, color = secondaryText, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                }
                if (!subscribersText.isNullOrBlank()) {
                    Text(subscribersText, color = secondaryText, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, modifier = Modifier.padding(top = 1.dp))
                }
                if (watchedMs > 0L) {
                    val total = if (video.durationSec > 0L) " / ${youtubeDurationText(video.durationSec)}" else ""
                    Text(
                        "Watched ${youtubeDurationText(watchedMs / 1000L)}$total", color = Color(0xFFE02424), fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

/** Channel line of the Subs tab (logo + name); the newest videos of that channel follow below it. Tap = open the channel. */
@Composable
internal fun SubsChannelHeader(name: String, avatarUrl: String?, isDark: Boolean, subscribersText: String? = null, onClick: () -> Unit) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .cardSurface {
                this.liquidGlassOr(shape, isDark, LocalPanelTransparency.current, elevation = 4.dp, backdropBlur = false) {
                    this.clip(shape).background(cardTone(surfaceColor)).border(1.5.dp, AccentGradient, shape)
                }
            }
            .clip(shape)
            .clickable { onClick() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        YouTubeChannelLogo(name = name.ifBlank { "?" }, avatarUrl = avatarUrl, size = 48.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(name, color = primaryText, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(subscribersText?.takeIf { it.isNotBlank() }, "latest videos").joinToString(" \u2022 "),
                color = secondaryText, fontSize = 12.sp, maxLines = 1
            )
        }
    }
}

/** Shared sweeping shine/shimmer brush for Vitube and Otube feed loading skeletons. */
@Composable
fun rememberSkeletonShimmerBrush(isDark: Boolean): Brush {
    val transition = rememberInfiniteTransition(label = "feed-skeleton-shimmer")
    val shift by transition.animateFloat(
        initialValue = -600f,
        targetValue = 1600f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "feed-skeleton-shift"
    )
    val base = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
    val highlight = if (isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.16f)
    return Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(shift, shift * 0.35f),
        end = Offset(shift + 520f, shift * 0.35f + 260f)
    )
}

/** Shining Feed-style skeleton placeholders for Vitube (matches [OnlineYouTubeVideoCard] layout). */
@Composable
internal fun VitubeFeedSkeleton(isDark: Boolean) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) com.example.ui.theme.DarkGlassBorder else com.example.ui.theme.LightGlassBorder
    val shape = RoundedCornerShape(16.dp)
    val shimmer = rememberSkeletonShimmerBrush(isDark)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false
    ) {
        items(4) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .cardSurface {
                        this.liquidGlassOr(shape, isDark, LocalPanelTransparency.current, elevation = 4.dp, backdropBlur = false) {
                            this
                                .clip(shape)
                                .background(cardTone(surfaceColor))
                                .border(1.dp, borderColor, shape)
                        }
                    }
                    .padding(1.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp))
                        .background(shimmer)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(shimmer)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(shimmer)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.68f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(shimmer)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.52f)
                                .height(11.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(shimmer)
                        )
                    }
                }
            }
        }
    }
}
