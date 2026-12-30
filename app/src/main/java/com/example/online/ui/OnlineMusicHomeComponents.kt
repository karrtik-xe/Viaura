package com.example.ui.components


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.asImageBitmap
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.OnlineChannelResult
import com.example.util.OnlineTrackResult
import kotlinx.coroutines.flow.first

/**
 * Home feed rows, Speed Dial, chip bar & loading skeleton UI components for [OnlineMusicPanel].
 * Feature: Online Music home & browsing (`OnlineMusicPanel`).
 * Entry point: `online/ui/OnlineMusicHomePanel.kt`.
 * Documented in: `brain/categories/online-music-and-video.md`.
 */
@Composable
internal fun OmThumb(url: String?, modifier: Modifier, isDark: Boolean) {
    val ctx = LocalContext.current
    var bmp by remember(url) { mutableStateOf<android.graphics.Bitmap?>(if (url.isNullOrBlank()) null else omThumbCache.get(url)) }
    LaunchedEffect(url) {
        if (!url.isNullOrBlank() && bmp == null) {
            val loaded = loadRemoteAudioThumbnail(url, targetSizePx = 400, context = ctx)
            if (loaded != null) {
                omThumbCache.put(url, loaded)
                bmp = loaded
            }
        }
    }
    Box(modifier = modifier.background(if (isDark) Color(0xFF1B1B1B) else Color(0xFFE2E8F0))) {
        bmp?.let {
            androidx.compose.foundation.Image(
                bitmap = it.asImageBitmap(), contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** A square cover: one picture, or a 2x2 collage when the tile has several covers (playlists / mixes). */
@Composable
internal fun OmCover(covers: List<String>, modifier: Modifier, isDark: Boolean) {
    if (covers.size >= 4) {
        Column(modifier = modifier) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                OmThumb(covers[0], Modifier.weight(1f).fillMaxSize(), isDark)
                OmThumb(covers[1], Modifier.weight(1f).fillMaxSize(), isDark)
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                OmThumb(covers[2], Modifier.weight(1f).fillMaxSize(), isDark)
                OmThumb(covers[3], Modifier.weight(1f).fillMaxSize(), isDark)
            }
        }
    } else {
        OmThumb(covers.firstOrNull(), modifier, isDark)
    }
}

@Composable
internal fun OmSectionTitle(
    title: String, primary: Color, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null,
    strapline: String = "", thumb: String? = null, isDark: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (!thumb.isNullOrBlank()) {
            OmThumb(thumb, Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape), isDark)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            if (strapline.isNotBlank()) {
                Text(
                    text = strapline.uppercase(), color = primary.copy(alpha = 0.6f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text(text = title, color = primary, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) trailing()
    }
}

/** The thin "Play all" with a gradient line under it (same as Song mixes). */
@Composable
internal fun OmPlayAll(primary: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
            .clip(RoundedCornerShape(6.dp))
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { onClick() }
            .padding(horizontal = 2.dp, vertical = 4.dp)
    ) {
        Text("Play all", color = primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(3.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(com.example.ui.theme.AccentGradient))
    }
}

/** Mood / genre chips (YouTube Music style): one can be selected, tapping it again goes back to the feed. */
@Composable
internal fun OmChipRow(chips: List<OmChip>, selected: String?, isDark: Boolean, onSelect: (OmChip?) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 6.dp)
    ) {
        items(chips, key = { "om_chip_${it.label}" }) { chip ->
            val on = chip.label == selected
            Box(
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .background(
                        if (on) (if (isDark) Color.White else Color(0xFF0F172A))
                        else (if (isDark) Color(0x26FFFFFF) else Color(0x14000000))
                    )
                    .clickable { onSelect(if (on) null else chip) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    chip.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = if (on) (if (isDark) Color.Black else Color.White) else (if (isDark) Color.White else Color(0xFF0F172A))
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun OmSpeedDialTile(tile: OmHomeTile, isDark: Boolean, modifier: Modifier, selected: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val isPlaylist = tile.playlistUrl != null
    Box(
        modifier = modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))
            .then(if (selected) Modifier.border(3.dp, com.example.ui.theme.AccentGradient, RoundedCornerShape(14.dp)) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        OmCover(tile.covers, Modifier.fillMaxSize(), isDark)
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.78f)))
            )
        )
        Row(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 9.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tile.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            if (isPlaylist) Text(text = "\u203A", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** "Your orbit": a round badge, the title with "From your listening" under it and "Play all" (gradient line) at the far end. */
@Composable
internal fun OmSpeedDialHeader(primary: Color, secondary: Color, isDark: Boolean, onPlayAll: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Material 3: a different expressive badge shape every time this header is shown; Original keeps the circle
        val orbitShapeEpoch = remember { com.example.ui.components.ExpressiveShapeClock.next() }
        androidx.compose.runtime.CompositionLocalProvider(
            com.example.ui.components.LocalExpressiveShapeEpoch provides orbitShapeEpoch
        ) {
            val orbitShape = com.example.ui.components.expressiveIconShape(
                androidx.compose.foundation.shape.CircleShape, seed = "online_orbit_badge"
            )
            Box(
                Modifier.size(44.dp).clip(orbitShape).background(com.example.ui.theme.AccentGradient),
                contentAlignment = Alignment.Center
            ) { Text("\u266B", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Your orbit", color = primary, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("From your listening", color = secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OmPlayAll(primary, onPlayAll)
    }
}

@Composable
internal fun OmDots(count: Int, selected: Int, isDark: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
        repeat(count) { i ->
            val on = i == selected
            Box(
                Modifier.padding(horizontal = 3.dp).size(if (on) 9.dp else 7.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (on) (if (isDark) Color.White else Color(0xFF0F172A)) else (if (isDark) Color(0xFF52525B) else Color(0xFFCBD5E1)))
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun OmSongRow(
    track: OnlineTrackResult, isDark: Boolean, primary: Color, secondary: Color,
    selected: Boolean, onSwipe: () -> Unit, onClick: () -> Unit
) {
    val views = formatViews(track.viewCount)
    // Tap = play. Hold the row = the quick action bar at the bottom (play next, download, playlist ...); hold more rows to select several
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onSwipe)
            .padding(vertical = 6.dp)
            .then(if (selected) Modifier.background(Color(0x1A60A5FA), RoundedCornerShape(10.dp)) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OmThumb(track.thumbnailUrl, Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)), isDark)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = primary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(track.artist, views).filter { it.isNotBlank() }.joinToString(" \u2022 "),
                color = secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun OmHomeFeed(
    sections: List<OmHomeSection>,
    loadingMore: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    isDark: Boolean,
    actionState: com.example.ui.components.SwipeActionState<OnlineTrackResult>,
    onActionTarget: (OnlineTrackResult) -> Unit,
    onPlayTrack: (OnlineTrackResult) -> Unit,
    onPlayQueue: (List<OnlineTrackResult>) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenChannel: (OnlineChannelResult) -> Unit,
    onOpenArtist: (String) -> Unit,
    hidden: Set<String> = emptySet(),
    emptyText: String? = null,
    chips: List<OmChip> = emptyList(),
    selectedChip: String? = null,
    chipLoading: Boolean = false,
    onChip: (OmChip?) -> Unit = {},
    refreshing: Boolean = false
) {
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    // "Not interested" songs disappear at once from every row (speed dial included)
    fun OmHomeTile.visible() = track == null || track.videoUrl !in hidden

    fun tileClick(t: OmHomeTile) {
        if (actionState.size > 0) {
            t.track?.let { onActionTarget(it) }
            return
        }
        when {
            t.track != null -> onPlayTrack(t.track)
            t.tracks.isNotEmpty() -> onPlayQueue(t.tracks)
            t.playlistUrl != null -> onOpenPlaylist(t.playlistUrl)
            t.channel != null -> onOpenChannel(t.channel)
        }
    }

    androidx.compose.foundation.lazy.LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 130.dp)
    ) {
        if (chips.isNotEmpty()) {
            item(key = "om_chips") { OmChipRow(chips, selectedChip, isDark, onChip) }
        }
        if (refreshing) {
            item(key = "om_refresh_skeleton") {
                OtubeFeedSkeletonContent(isDark = isDark)
            }
        } else {
            sections.distinctBy { it.key }.forEach { section ->
            item(key = section.key) {
                when (section) {
                    is OmHomeSection.SongColumns -> {
                        val shown = section.tracks.filter { it.videoUrl !in hidden }.distinctBy { it.videoUrl }
                        if (shown.isNotEmpty()) Column {
                            OmSectionTitle(
                                section.title, primary, strapline = section.strapline, thumb = section.thumb, isDark = isDark,
                                trailing = { OmPlayAll(primary) { onPlayQueue(shown) } }
                            )
                            val colState = androidx.compose.foundation.lazy.rememberLazyListState()
                            androidx.compose.foundation.lazy.LazyRow(
                                state = colState,
                                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(colState),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(shown.chunked(4), key = { "om_col_${section.key}_${it.first().videoUrl}" }) { col ->
                                    Column(Modifier.width(screenW - 56.dp)) {
                                        col.forEach { t ->
                                            OmSongRow(t, isDark, primary, secondary, actionState.contains(t), onSwipe = { onActionTarget(t) }, onClick = {
                                                if (actionState.size > 0) onActionTarget(t) else onPlayTrack(t)
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is OmHomeSection.SpeedDial -> {
                        val dialTiles = section.tiles.filter { it.visible() }.take(27)
                        val pages = dialTiles.chunked(9)
                        val pager = androidx.compose.foundation.pager.rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
                        if (pages.isNotEmpty()) {
                            OmSpeedDialHeader(primary, secondary, isDark) { onPlayQueue(dialTiles.mapNotNull { it.track }) }
                            androidx.compose.foundation.pager.HorizontalPager(state = pager, pageSpacing = 10.dp, modifier = Modifier.fillMaxWidth()) { page ->
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pages[page].chunked(3).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            row.forEach { t ->
                                                OmSpeedDialTile(
                                                    t, isDark, Modifier.weight(1f),
                                                    selected = t.track != null && actionState.contains(t.track),
                                                    onLongClick = t.track?.let { tr -> { onActionTarget(tr) } }
                                                ) { tileClick(t) }
                                            }
                                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                            if (pages.size > 1) OmDots(pages.size, pager.currentPage, isDark)
                        }
                    }
                    is OmHomeSection.SongMixes -> {
                        Column {
                            OmSectionTitle(
                                "Song mixes", primary,
                                trailing = {
                                    // like the provider's "See all": the text and a thin gradient line under it
                                    Column(
                                        modifier = Modifier
                                            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { onPlayQueue(section.tracks.filter { it.videoUrl !in hidden }) }
                                            .padding(horizontal = 2.dp, vertical = 4.dp)
                                    ) {
                                        Text("Play all", color = primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.height(3.dp))
                                        Box(
                                            Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp))
                                                .background(com.example.ui.theme.AccentGradient)
                                        )
                                    }
                                }
                            )
                            val colState = androidx.compose.foundation.lazy.rememberLazyListState()
                            androidx.compose.foundation.lazy.LazyRow(
                                state = colState,
                                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(colState),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(section.tracks.filter { it.videoUrl !in hidden }.distinctBy { it.videoUrl }.chunked(4), key = { "om_mix_${it.first().videoUrl}" }) { col ->
                                    Column(Modifier.width(screenW - 56.dp)) {
                                        col.forEach { t ->
                                            OmSongRow(t, isDark, primary, secondary, actionState.contains(t), onSwipe = { onActionTarget(t) }, onClick = {
                                                if (actionState.size > 0) onActionTarget(t) else onPlayTrack(t)
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is OmHomeSection.Squares -> {
                        val visibleItems = section.items.filter { it.visible() }
                        val playAllList = section.playAll.ifEmpty { visibleItems.mapNotNull { it.track } }.filter { it.videoUrl !in hidden }
                        Column {
                            val playAllTrailing: (@Composable () -> Unit)? =
                                if (playAllList.size >= 3) {
                                    @Composable { OmPlayAll(primary) { onPlayQueue(playAllList) } }
                                } else null
                            OmSectionTitle(
                                section.title, primary, strapline = section.strapline, thumb = section.thumb, isDark = isDark,
                                trailing = playAllTrailing
                            )
                            OmSquareRow(visibleItems, isDark, primary, secondary, { t -> t.track?.let(onActionTarget) }, ::tileClick)
                        }
                    }
                    is OmHomeSection.ArtistRow -> {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp)
                                    .clickable { onOpenChannel(section.channel) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OmThumb(section.channel.avatarUrl, Modifier.size(50.dp).clip(androidx.compose.foundation.shape.CircleShape), isDark)
                                Spacer(Modifier.width(14.dp))
                                Text(section.channel.name, color = primary, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("\u203A", color = primary, fontSize = 28.sp)
                            }
                            OmSquareRow(section.items.filter { it.visible() }, isDark, primary, secondary, { t -> t.track?.let(onActionTarget) }, ::tileClick)
                        }
                    }
                    is OmHomeSection.Community -> {
                        Column {
                            OmSectionTitle(section.title, primary)
                            OmSquareRow(section.items.filter { it.visible() }, isDark, primary, secondary, { t -> t.track?.let(onActionTarget) }, ::tileClick)
                        }
                    }
                    is OmHomeSection.Artists -> {
                        Column {
                            OmSectionTitle(section.title, primary)
                            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(section.artists.distinctBy { it.name }, key = { "om_artist_${it.name}" }) { a ->
                                    Column(
                                        Modifier.width(96.dp).clickable { onOpenArtist(a.name) },
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        OmThumb(a.pictureUrl, Modifier.size(88.dp).clip(androidx.compose.foundation.shape.CircleShape), isDark)
                                        Text(a.name, color = primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                    }
                                }
                            }
                        }
                    }
                    is OmHomeSection.SongCards -> {
                        Column {
                            OmSectionTitle(section.title, primary, trailing = { Text("\u203A", color = primary, fontSize = 28.sp) })
                            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(section.cards.filter { c -> c.tracks.any { it.videoUrl !in hidden } }.distinctBy { it.id }, key = { it.id }) { card ->
                                    val cardShape = RoundedCornerShape(26.dp)
                                    val cardFill = if (isDark) Color(0xFF182030).copy(alpha = 0.86f) else Color(0xFFF1F5F9).copy(alpha = 0.94f)
                                    val cardBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFCBD5E1).copy(alpha = 0.72f)
                                    Column(
                                        Modifier.width(screenW - 48.dp).clip(cardShape)
                                            .background(cardFill).border(1.dp, cardBorder, cardShape).padding(18.dp)
                                    ) {
                                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            OmThumb(
                                                card.cover,
                                                Modifier.fillMaxWidth(0.62f).aspectRatio(1f).clip(RoundedCornerShape(14.dp)).clickable {
                                                    when {
                                                        card.channel != null -> onOpenChannel(card.channel)
                                                        card.playlistUrl != null -> onOpenPlaylist(card.playlistUrl)
                                                    }
                                                },
                                                isDark
                                            )
                                        }
                                        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(card.title, color = primary, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text(card.subtitle, color = secondary, fontSize = 14.sp, maxLines = 1)
                                            }
                                            Box(
                                                Modifier.size(54.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                                    .background(if (isDark) Color(0x33FFFFFF) else Color(0x22000000))
                                                    .clickable { onPlayQueue(card.tracks) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                StyledIcon(
                                                    drawableRes = com.example.R.drawable.viaura_play_solid,
                                                    contentDescription = "Play",
                                                    tint = primary,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                        card.tracks.filter { it.videoUrl !in hidden }.forEach { t ->
                                            OmSongRow(t, isDark, primary, secondary, actionState.contains(t), onSwipe = { onActionTarget(t) }, onClick = {
                                                if (actionState.size > 0) onActionTarget(t) else onPlayTrack(t)
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        if (!refreshing) {
            if (emptyText != null && sections.isEmpty() && !loadingMore && !chipLoading) {
                item(key = "om_empty") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 80.dp), contentAlignment = Alignment.Center) {
                        Text(emptyText, color = secondary, fontSize = 14.sp)
                    }
                }
            } else if (sections.isEmpty() || chipLoading) {
                item(key = "om_skeleton_loading") {
                    OtubeFeedSkeletonContent(isDark = isDark)
                }
            } else if (loadingMore) {
                item(key = "om_loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        ViauraExpressiveLoadingIndicator(size = 36.dp, isDark = isDark)
                    }
                }
            }
        }
    }
}

/** A row of 1:1 tiles (cover, title, subtitle) that slides left / right. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun OmSquareRow(items: List<OmHomeTile>, isDark: Boolean, primary: Color, secondary: Color, onLongClick: (OmHomeTile) -> Unit, onClick: (OmHomeTile) -> Unit) {
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(items.distinctBy { it.id }, key = { it.id }) { t ->
            val isPlaylistFolder = !t.circular && !t.wide && (t.playlistUrl != null || (t.tracks.isNotEmpty() && t.track == null))
            if (isPlaylistFolder) {
                val w = screenW * 0.45f
                val previews = remember(t.id, t.tracks) {
                    t.tracks.map { FolderPreviewItem(it.title, it.thumbnailUrl) }
                }
                OnlinePlaylistFolderCard(
                    title = t.title,
                    subtitle = t.subtitle,
                    covers = t.covers,
                    isDark = isDark,
                    primaryText = primary,
                    secondaryText = secondary,
                    folderAspectRatio = 1f,
                    playlistBadgeRes = com.example.R.drawable.viaura_playlist_audio,
                    isWatchLater = t.title.equals("Watch Later", ignoreCase = true) && t.covers.isEmpty(),
                    playlistUrl = t.playlistUrl,
                    previewItems = previews,
                    modifier = Modifier.width(w),
                    onClick = { onClick(t) }
                )
            } else {
                val w = if (t.wide) screenW * 0.72f else if (t.circular) screenW * 0.36f else screenW * 0.42f
                val coverShape = if (t.circular) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(10.dp)
                Column(Modifier.width(w).combinedClickable(onClick = { onClick(t) }, onLongClick = if (t.track != null) ({ onLongClick(t) }) else null)) {
                    OmCover(
                        t.covers,
                        Modifier.fillMaxWidth().aspectRatio(if (t.wide) 16f / 9f else 1f).clip(coverShape),
                        isDark
                    )
                    Text(t.title, color = primary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    if (t.subtitle.isNotBlank()) Text(t.subtitle, color = secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Shining Otube audio-feed skeleton (chips, speed dial grid, song rows, and square album row). */
@Composable
internal fun OtubeFeedSkeletonContent(isDark: Boolean) {
    val shimmer = rememberSkeletonShimmerBrush(isDark)
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Chip row placeholder
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(64.dp, 82.dp, 70.dp, 90.dp).forEach { w ->
                Box(Modifier.width(w).height(32.dp).clip(RoundedCornerShape(10.dp)).background(shimmer))
            }
        }
        // Speed Dial header + 3x3 square tiles
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(130.dp).height(20.dp).clip(RoundedCornerShape(6.dp)).background(shimmer))
            repeat(2) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    repeat(3) {
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(shimmer))
                    }
                }
            }
        }
        // Song rows section ("Quick picks" / SongColumns style)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(150.dp).height(20.dp).clip(RoundedCornerShape(6.dp)).background(shimmer))
            repeat(4) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.size(50.dp).clip(RoundedCornerShape(8.dp)).background(shimmer))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth(0.75f).height(13.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                        Box(Modifier.fillMaxWidth(0.45f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                    }
                }
            }
        }
        // Square album/playlist row
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(140.dp).height(20.dp).clip(RoundedCornerShape(6.dp)).background(shimmer))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val tileW = screenW * 0.42f
                repeat(3) {
                    Column(Modifier.width(tileW), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(shimmer))
                        Box(Modifier.fillMaxWidth(0.8f).height(13.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                        Box(Modifier.fillMaxWidth(0.5f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                    }
                }
            }
        }
    }
}

/** Shining search-results skeleton for Otube audio search. */
@Composable
internal fun OtubeSearchSkeleton(isDark: Boolean) {
    val shimmer = rememberSkeletonShimmerBrush(isDark)
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false
    ) {
        items(8) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)).background(shimmer))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.fillMaxWidth(0.78f).height(14.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                    Box(Modifier.fillMaxWidth(0.48f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                }
            }
        }
    }
}
