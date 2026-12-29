package com.example.ui.screens

import com.example.ui.components.cardSurface
import com.example.ui.components.liquidGlassOr
import com.example.ui.theme.Neutral

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ChannelDetailSessionState
import com.example.ui.components.LayoutMode
import com.example.ui.components.LocalPanelTransparency
import com.example.ui.components.SortDirection
import com.example.ui.components.SortField
import com.example.ui.components.swipeLeftForActions
import com.example.ui.components.ViauraExpressiveLoadingIndicator
import com.example.ui.components.VitubeFeedSkeleton
import com.example.ui.components.cardTone
import com.example.ui.components.rememberSkeletonShimmerBrush
import com.example.ui.components.ONLINE_TRACK_PATH_PREFIX
import com.example.ui.components.toOnlineVideoItem
import com.example.ui.components.StyledIcon
import com.example.ui.components.VisibleFields
import com.example.ui.components.loadRemoteAudioThumbnail
import com.example.ui.components.toAudioTrackItem
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.OnlineChannelPlaylist
import com.example.util.OnlineMusicService
import com.example.util.OnlineTrackResult

/**
 * Channel profile header card, category tab bar, community posts tab & playlist track list widgets for [ChannelScreen].
 * Feature: Online Channel / Artist Detail page (`ChannelScreen`).
 * Entry point: `online/ui/ChannelDetailPage.kt`.
 * Documented in: `brain/categories/online-music-and-video.md`.
 */
/**
 * Channel card used inside the channel screen. Same look as the card in the search results
 * (glass surface + gradient border + avatar + name/subscribers), with the gradient Subscribe button.
 * Subscribe is UI-only, exactly like in the search result card.
 */
@Composable
internal fun ChannelProfileCard(
    name: String,
    avatarUrl: String?,
    subscriberCountText: String?,
    videoCountText: String?,
    bannerUrl: String?,
    description: String?,
    isVerified: Boolean,
    isSubscribed: Boolean,
    onSubscribeToggle: () -> Unit,
    isDark: Boolean
) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    var avatarBitmap by remember(avatarUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(avatarUrl) {
        if (!avatarUrl.isNullOrBlank()) {
            avatarBitmap = loadRemoteAudioThumbnail(avatarUrl, targetSizePx = 240)
        }
    }
    var descriptionExpanded by remember(name) { mutableStateOf(false) }

    var bannerBitmap by remember(bannerUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(bannerUrl) {
        if (!bannerUrl.isNullOrBlank()) {
            bannerBitmap = loadRemoteAudioThumbnail(bannerUrl, targetSizePx = 1200)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .cardSurface {
                this
                    .liquidGlassOr(RoundedCornerShape(16.dp), isDark, com.example.ui.components.LocalPanelTransparency.current, elevation = 4.dp, backdropBlur = false) {
                        this
                            .clip(RoundedCornerShape(16.dp))
                            .background(com.example.ui.components.cardTone(surfaceColor))
                            .border(1.5.dp, AccentGradient, RoundedCornerShape(16.dp))
                    }
            }
            .padding(1.5.dp)
    ) {
        // Channel banner: first thing inside the card (above avatar / name). Nothing is drawn if the channel has none.
        val banner = bannerBitmap
        if (banner != null) {
            Image(
                bitmap = banner.asImageBitmap(),
                contentDescription = "Channel banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 4.2f)
                    .clip(RoundedCornerShape(topStart = 14.5.dp, topEnd = 14.5.dp))
                    .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(60.dp).clip(CircleShape).background(AccentGradient),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = avatarBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = name,
                            modifier = Modifier.size(60.dp).clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = name.take(1).uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = name,
                            color = primaryText,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isVerified) {
                            Spacer(modifier = Modifier.width(5.dp))
                            StyledIcon(
                                drawableRes = com.example.R.drawable.viaura_check_circle,
                                contentDescription = "Verified",
                                tint = primaryText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    val meta = listOfNotNull(subscriberCountText, videoCountText).joinToString(" \u2022 ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            color = secondaryText,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    color = secondaryText,
                    fontSize = 12.5.sp,
                    maxLines = if (descriptionExpanded) 12 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { descriptionExpanded = !descriptionExpanded }
                )
            }

            // Subscribe button (system gradient, UI only)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isSubscribed) SolidColor(if (isDark) Neutral.D334155 else Neutral.E2E8F0)
                        else AccentGradient
                    )
                    .clickable { onSubscribeToggle() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isSubscribed) "Subscribed" else "Subscribe",
                    color = if (isSubscribed) primaryText else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private val TAB_STRIP_SIDE_PADDING = 8.dp
private val TAB_LABEL_SIDE_PADDING = 16.dp
/** How far the gradient underline sticks out past the label on each side (keeps it only a little wider than the text). */
private val TAB_UNDERLINE_OVERHANG = 5.dp

/**
 * Home | Videos | Shorts | Playlists | Posts tab row. The gradient underline slides
 * left/right (animated) to the selected tab.
 */
@Composable
fun ChannelTabsRow(
    tabs: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
    isDark: Boolean,
    /** true: the strip slides so the chosen tab (and its neighbours) are fully visible, never cut off at the screen edge. */
    centerSelected: Boolean = false
) {
    if (tabs.isEmpty()) return
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val density = LocalDensity.current

    val tabBounds = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val selectedBounds = tabBounds[selectedId]
    val stripScroll = rememberScrollState()
    var stripWidthPx by remember { mutableStateOf(0) }
    val stripInsetPx = with(density) { TAB_STRIP_SIDE_PADDING.toPx() }
    if (centerSelected) {
        LaunchedEffect(selectedId, selectedBounds, stripWidthPx) {
            val b = selectedBounds ?: return@LaunchedEffect
            if (stripWidthPx <= 0) return@LaunchedEffect
            val target = (stripInsetPx + b.first + b.second / 2f - stripWidthPx / 2f).roundToInt().coerceAtLeast(0)
            stripScroll.animateScrollTo(target, tween(320, easing = FastOutSlowInEasing))
        }
    }
    // The tab strip Row is inset by TAB_STRIP_SIDE_PADDING and every tab pads its label by TAB_LABEL_SIDE_PADDING.
    // The underline must sit exactly under the label (slightly wider than the text only), so it starts at the Row's
    // inset + the tab's own x + (label padding - TAB_UNDERLINE_OVERHANG) instead of the tab's raw left edge.
    val underlineInsetPx = with(density) { (TAB_LABEL_SIDE_PADDING - TAB_UNDERLINE_OVERHANG).toPx() }
    val indicatorX by animateFloatAsState(
        targetValue = if (selectedBounds != null) stripInsetPx + selectedBounds.first + underlineInsetPx else 0f,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "ChannelTabIndicatorX"
    )
    val indicatorWidth by animateFloatAsState(
        targetValue = if (selectedBounds != null) (selectedBounds.second - 2f * underlineInsetPx).coerceAtLeast(0f) else 0f,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "ChannelTabIndicatorWidth"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { stripWidthPx = it.width }
                .horizontalScroll(stripScroll)
        ) {
            Row(modifier = Modifier.padding(horizontal = TAB_STRIP_SIDE_PADDING)) {
                tabs.forEach { (id, label) ->
                    val isSelected = id == selectedId
                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                tabBounds[id] = coords.positionInParent().x to coords.size.width.toFloat()
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(id) }
                            .padding(horizontal = TAB_LABEL_SIDE_PADDING, vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) primaryText else secondaryText,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
            if (selectedBounds != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset { IntOffset(indicatorX.roundToInt(), 0) }
                        .width(with(density) { indicatorWidth.toDp() })
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AccentGradient)
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(borderColor))
        Spacer(modifier = Modifier.height(6.dp))
    }
}

/** The channel's "Posts" tab: every community post (text, picture, attached video, poll), loaded page after page. */
@Composable
internal fun ChannelPostsTab(
    channelUrl: String?,
    isDark: Boolean,
    session: ChannelDetailSessionState? = null,
    onPlayVideo: ((VideoItem, List<VideoItem>) -> Unit)?
) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    var localPosts by remember(channelUrl) { mutableStateOf<List<com.example.util.OnlineChannelPost>>(emptyList()) }
    var localToken by remember(channelUrl) { mutableStateOf<String?>(null) }
    var localLoading by remember(channelUrl) { mutableStateOf(true) }
    var localLoadedOnce by remember(channelUrl) { mutableStateOf(false) }

    val posts = session?.posts ?: localPosts
    val token = session?.postsToken ?: localToken
    val loading = session?.postsLoading ?: localLoading
    val loadedOnce = session?.postsLoadedOnce ?: localLoadedOnce

    fun setPosts(v: List<com.example.util.OnlineChannelPost>) { if (session != null) session.posts = v else localPosts = v }
    fun setToken(v: String?) { if (session != null) session.postsToken = v else localToken = v }
    fun setLoading(v: Boolean) { if (session != null) session.postsLoading = v else localLoading = v }
    fun setLoadedOnce(v: Boolean) { if (session != null) session.postsLoadedOnce = v else localLoadedOnce = v }

    LaunchedEffect(channelUrl, session?.sessionKey) {
        if (session?.postsLoadedOnce == true) return@LaunchedEffect
        setLoading(true)
        val page = if (channelUrl.isNullOrBlank()) null else OnlineMusicService.fetchChannelPosts(channelUrl, null)
        setPosts(page?.posts.orEmpty())
        setToken(page?.continuation)
        setLoading(false)
        setLoadedOnce(true)
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = session?.postsListIndex ?: 0,
        initialFirstVisibleItemScrollOffset = session?.postsListOffset ?: 0
    )
    LaunchedEffect(listState, session) {
        if (session == null) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (idx, off) ->
                session.postsListIndex = idx
                session.postsListOffset = off
            }
    }
    val nearEnd by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 3
        }
    }
    // keeps loading the next page while the end of the list is on screen: all posts of the channel end up loaded
    LaunchedEffect(nearEnd, token, loading) {
        val t = token
        val url = channelUrl
        if (nearEnd && t != null && !loading && !url.isNullOrBlank()) {
            setLoading(true)
            val page = OnlineMusicService.fetchChannelPosts(url, t)
            val known = posts.map { it.id }.toSet()
            val fresh = page.posts.filter { it.id !in known }
            setPosts(posts + fresh)
            setToken(if (fresh.isEmpty()) null else page.continuation)
            setLoading(false)
        }
    }
    if (loading && posts.isEmpty()) {
        ChannelPostsSkeleton(isDark = isDark)
        return
    }
    if (loadedOnce && posts.isEmpty()) {
        EmptySectionMessage("Posts are not available for this channel", primaryText)
        return
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items = posts, key = { "channel_post_${it.id}" }) { post ->
            val shape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier.fillMaxWidth().clip(shape).background(surfaceColor)
                    .border(1.dp, borderColor, shape).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val meta = listOf(post.dateText, post.likesText.takeIf { it.isNotBlank() }?.let { "\uD83D\uDC4D $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString("  \u2022  ")
                if (meta.isNotBlank()) Text(meta, color = secondaryText, fontSize = 12.sp)
                if (post.text.isNotBlank()) Text(post.text, color = primaryText, fontSize = 15.sp, lineHeight = 21.sp)
                val img = post.imageUrl
                if (!img.isNullOrBlank()) {
                    var bmp by remember(img) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(img) { bmp = loadRemoteAudioThumbnail(img, targetSizePx = 900) }
                    val b = bmp
                    if (b != null) {
                        Image(
                            bitmap = b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio((b.width.toFloat() / b.height.coerceAtLeast(1)).coerceIn(0.6f, 2.2f)).clip(RoundedCornerShape(12.dp))
                        )
                    }
                }
                val vUrl = post.videoUrl
                if (vUrl != null && onPlayVideo != null) {
                    val track = remember(post.id) {
                        OnlineTrackResult(videoUrl = vUrl, title = post.videoTitle.orEmpty(), artist = "", durationSec = 0L, thumbnailUrl = post.videoThumbnailUrl)
                    }
                    var vthumb by remember(post.id) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(post.videoThumbnailUrl) {
                        val u = post.videoThumbnailUrl
                        if (!u.isNullOrBlank()) vthumb = loadRemoteAudioThumbnail(u, targetSizePx = 500)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Color(0x22FFFFFF) else Color(0x11000000))
                            .clickable {
                                val item = track.toOnlineVideoItem()
                                onPlayVideo.invoke(item, listOf(item))
                            }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)) {
                            vthumb?.let { Image(bitmap = it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(post.videoTitle.orEmpty(), color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        if (loading) {
            item(key = "channel_posts_loading") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    ViauraExpressiveLoadingIndicator(size = 32.dp, isDark = isDark)
                }
            }
        }
    }
}

@Composable
internal fun EmptySectionMessage(text: String, color: Color) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text = text, color = color, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun PlaylistExpandedList(
    playlist: OnlineChannelPlaylist, tracks: List<OnlineTrackResult>, isLoading: Boolean, isDark: Boolean,
    visibleFields: VisibleFields, currentPlayingTrack: AudioTrackItem?, isPlaying: Boolean, currentPositionMs: Long,
    onBackToPlaylists: () -> Unit, onPlayAudio: (OnlineTrackResult, List<OnlineTrackResult>) -> Unit,
    isAudioMode: Boolean = true, layoutMode: LayoutMode = LayoutMode.LIST,
    sortField: SortField = SortField.DATE, sortDirection: SortDirection = SortDirection.DESCENDING,
    searchQuery: String = "", hiddenUrls: Set<String> = emptySet(),
    actionState: com.example.ui.components.SwipeActionState<OnlineTrackResult>? = null,
    onActionTarget: ((OnlineTrackResult?) -> Unit)? = null,
    onPlayVideo: ((VideoItem, List<VideoItem>) -> Unit)? = null
) {
    val context = LocalContext.current
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val playAsVideo = !isAudioMode && onPlayVideo != null
    val videoVisibleFields = remember(visibleFields) { visibleFields.copy(showExtension = false, showSize = false, showSubtitleIndicator = false) }
    val displayTracks = remember(tracks, searchQuery, hiddenUrls, sortField, sortDirection, isAudioMode) {
        val filtered = tracks.filter { (searchQuery.isBlank() || it.title.contains(searchQuery, ignoreCase = true)) && (isAudioMode || it.videoUrl !in hiddenUrls) }
        when (sortField) {
            SortField.TITLE -> if (sortDirection == SortDirection.ASCENDING) filtered.sortedBy { it.title.lowercase() } else filtered.sortedByDescending { it.title.lowercase() }
            SortField.DATE -> {
                val eff = effectiveUploadTimes(filtered)
                val order = if (sortDirection == SortDirection.ASCENDING) filtered.indices.sortedWith(compareBy<Int> { eff[it] }.thenByDescending { it })
                else filtered.indices.sortedWith(compareByDescending<Int> { eff[it] }.thenBy { it })
                order.map { filtered[it] }
            }
            SortField.DURATION -> if (sortDirection == SortDirection.ASCENDING) filtered.sortedBy { it.durationSec } else filtered.sortedByDescending { it.durationSec }
            SortField.COUNT -> if (sortDirection == SortDirection.ASCENDING) filtered.sortedBy { it.viewCount } else filtered.sortedByDescending { it.viewCount }
            SortField.SIZE -> filtered
        }
    }
    val openVideoItem: (OnlineTrackResult) -> Unit = { item ->
        onActionTarget?.invoke(null)
        com.example.util.OnlineVideoRecommender.recordOpened(context, item.videoUrl, item.artist, item.title)
        onPlayVideo?.invoke(item.toOnlineVideoItem(), displayTracks.map { it.toOnlineVideoItem() })
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBackToPlaylists) { StyledIcon(imageVector = Icons.Filled.ArrowBack, contentDescription = "Back to playlists", tint = primaryText) }
            Text(playlist.name, color = primaryText, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            isLoading -> ChannelTracksSkeleton(isDark = isDark, isAudioMode = !playAsVideo, layoutMode = layoutMode)
            displayTracks.isEmpty() -> EmptySectionMessage(if (playAsVideo) "This playlist has no playable videos" else "This playlist has no playable tracks", primaryText)
            playAsVideo && layoutMode == LayoutMode.GRID -> LazyVerticalGrid(
                columns = GridCells.Fixed(2), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = displayTracks, key = { "pl_vid_grid_${it.videoUrl}" }) { item ->
                    val vItem = remember(item) { item.toOnlineVideoItem() }
                    Box(Modifier.swipeLeftForActions(selected = false) { onActionTarget?.invoke(item) }) {
                        com.example.ui.components.VideoItemGridCard(video = vItem, isDark = isDark, isSelected = actionState?.contains(item) == true, visibleFields = videoVisibleFields, onClick = { openVideoItem(item) })
                    }
                }
            }
            playAsVideo && layoutMode == LayoutMode.YOUTUBE -> LazyColumn(
                modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = displayTracks, key = { "pl_vid_feed_${it.videoUrl}" }) { item ->
                    Box(Modifier.swipeLeftForActions(selected = actionState?.contains(item) == true, verticalInset = 4.dp, cornerRadius = 16.dp) { onActionTarget?.invoke(item) }) {
                        com.example.ui.components.OnlineYouTubeVideoCard(video = item, isDark = isDark, onClick = { openVideoItem(item) }, onChannelClick = {})
                    }
                }
            }
            playAsVideo -> LazyColumn(
                modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = displayTracks, key = { "pl_vid_list_${it.videoUrl}" }) { item ->
                    val vItem = remember(item) { item.toOnlineVideoItem() }
                    Box(Modifier.swipeLeftForActions(selected = false) { onActionTarget?.invoke(item) }) {
                        com.example.ui.components.VideoItemCard(video = vItem, isDark = isDark, isSelected = actionState?.contains(item) == true, visibleFields = videoVisibleFields, onClick = { openVideoItem(item) })
                    }
                }
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = displayTracks, key = { "playlist_track_${it.videoUrl}" }) { item ->
                    val trackItem = remember(item) { item.toAudioTrackItem() }
                    val isCurrent = currentPlayingTrack?.path == "$ONLINE_TRACK_PATH_PREFIX${item.videoUrl}"
                    val progress = if (isCurrent && trackItem.durationMs > 0) (currentPositionMs.toFloat() / trackItem.durationMs).coerceIn(0f, 1f) else 0f
                    val displayItem = if (progress != trackItem.playbackProgress) trackItem.copy(playbackProgress = progress) else trackItem
                    Box(Modifier.swipeLeftForActions(selected = false) { onActionTarget?.invoke(item) }) {
                        AudioTrackListCard(track = displayItem, isCurrent = isCurrent, isPlaying = isCurrent && isPlaying, isDark = isDark, isSelected = actionState?.contains(item) == true, visibleFields = visibleFields, onClick = { onActionTarget?.invoke(null); onPlayAudio(item, displayTracks) })
                    }
                }
            }
        }
    }
}


/** Upload time of every item; a missing one takes the time of the item before it (or after it, at the very start). */
internal fun effectiveUploadTimes(list: List<OnlineTrackResult>): LongArray {
    val out = LongArray(list.size) { list[it].uploadDateEpochMs ?: 0L }
    var carry = 0L
    for (i in out.indices) { if (out[i] > 0L) carry = out[i] else if (carry > 0L) out[i] = carry }
    var next = 0L
    for (i in out.indices.reversed()) { if (out[i] > 0L) next = out[i] else if (next > 0L) out[i] = next }
    return out
}

@Composable
internal fun ChannelQuickActionOverlay(
    bottomCenterAlign: Modifier,
    isDark: Boolean,
    glassBlurTransparency: Float,
    actionTarget: OnlineTrackResult?,
    lastActionTarget: OnlineTrackResult?,
    actionState: com.example.ui.components.SwipeActionState<OnlineTrackResult>,
    watchLaterList: List<OnlineTrackResult>,
    playlistTargets: List<OnlineTrackResult>,
    onClearTarget: () -> Unit,
    onSetDownload: (com.example.ui.components.DownloadRequest) -> Unit,
    onSetBatchDownload: (List<com.example.ui.components.DownloadRequest>) -> Unit,
    onSetPlaylistTargets: (List<OnlineTrackResult>) -> Unit,
    onSetWatchLaterList: (List<OnlineTrackResult>) -> Unit,
    onIncrementHiddenVersion: () -> Unit,
    isAudioMode: Boolean = false,
) {
    val context = LocalContext.current
// Swipe toolbar (download / playlist / watch later / not interested / share), same as Online Videos
AnimatedVisibility(
    visible = actionTarget != null,
    enter = slideInVertically { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
    modifier = bottomCenterAlign.navigationBarsPadding().padding(vertical = 18.dp)
) {
    val t = actionTarget ?: lastActionTarget
    if (t != null) {
        val kind = if (isAudioMode) com.example.util.OnlineMediaLibrary.KIND_AUDIO else com.example.util.OnlineMediaLibrary.KIND_VIDEO
        // every action works on ALL selected cards (one card = the same as before)
        val picks = actionState.items.toList().ifEmpty { listOf(t) }
        com.example.ui.components.OnlineQuickActionBar(
            isDark = isDark,
            alphaRatio = ((glassBlurTransparency) / 100f).coerceIn(0.15f, 1.0f),
            isSavedForLater = picks.all { p -> watchLaterList.any { it.videoUrl == p.videoUrl } },
            selectedCount = actionState.size,
        onClearSelection = { onClearTarget() },
        onDownload = {
            if (actionState.size > 1) {
                onSetBatchDownload(actionState.items.map { x -> com.example.ui.components.DownloadRequest(x.videoUrl, x.title, x.artist, x.thumbnailUrl, isAudioMode) })
            } else {
                onSetDownload(com.example.ui.components.DownloadRequest(t.videoUrl, t.title, t.artist, t.thumbnailUrl, isAudioMode))
            }
            onClearTarget()
        },
            onPlayNext = {
                // reversed: the selected videos keep their order at the front of the queue
                picks.asReversed().forEach { v ->
                    com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, v)
                    com.example.util.OnlineVideoQueue.addNext(v)
                }
                Toast.makeText(context, if (picks.size > 1) "${picks.size} videos will play next" else "Will play next: ${t.title}", Toast.LENGTH_SHORT).show()
                onClearTarget()
            },
            onPlayLast = {
                picks.forEach { v ->
                    com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, v)
                    com.example.util.OnlineVideoQueue.addLast(v)
                }
                Toast.makeText(context, if (picks.size > 1) "${picks.size} videos added to the end of the queue" else "Added to the end of the queue", Toast.LENGTH_SHORT).show()
                onClearTarget()
            },
            onSaveToPlaylist = {
                picks.forEach { v -> com.example.util.OnlineMediaLibrary.rememberMeta(context, kind, v) }
                onSetPlaylistTargets(picks)
                onClearTarget()
            },
            onWatchLater = {
                // all already saved -> remove them all, otherwise save the ones that are not saved yet
                val allSaved = picks.all { p -> watchLaterList.any { it.videoUrl == p.videoUrl } }
                var saved = false
                picks.forEach { v ->
                    val isSaved = watchLaterList.any { it.videoUrl == v.videoUrl }
                    if (allSaved || !isSaved) saved = com.example.util.OnlineMediaLibrary.toggleWatchLater(context, kind, v)
                }
                onSetWatchLaterList(com.example.util.OnlineMediaLibrary.watchLater(context, kind))
                Toast.makeText(context, if (saved) "Added to Watch later" else "Removed from Watch later", Toast.LENGTH_SHORT).show()
                onClearTarget()
            },
            onNotInterested = {
                picks.forEach { v ->
                    com.example.util.OnlineMediaLibrary.markNotInterested(context, kind, v.videoUrl)
                    com.example.util.OnlineVideoQueue.remove(v.videoUrl)
                }
                onSetWatchLaterList(com.example.util.OnlineMediaLibrary.watchLater(context, kind))
                onIncrementHiddenVersion()
                Toast.makeText(context, "Okay, you will see fewer videos like this", Toast.LENGTH_SHORT).show()
                onClearTarget()
            },
            onShare = {
                com.example.ui.components.shareOnlineLinks(context, picks.map { it.title to it.videoUrl })
                onClearTarget()
            },
        )
    }
}

if (playlistTargets.isNotEmpty()) {
    com.example.ui.components.AddToPlaylistDialog(
        selectedVideos = if (isAudioMode) emptyList() else playlistTargets.map { it.toOnlineVideoItem() },
        selectedAudioTracks = if (isAudioMode) playlistTargets.map { it.toAudioTrackItem() } else emptyList(),
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onDismiss = { onSetPlaylistTargets(emptyList()) },
        onPlaylistUpdated = { onSetPlaylistTargets(emptyList()) }
    )
}
}

/**
 * Shimmer skeleton shown while a Channel Detail page loads initially (profile card + tab strip + video cards).
 */
@Composable
internal fun ChannelDetailSkeleton(
    isDark: Boolean,
    isAudioMode: Boolean,
    layoutMode: LayoutMode
) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val shimmer = rememberSkeletonShimmerBrush(isDark)
    val cardShape = RoundedCornerShape(16.dp)

    Column(modifier = Modifier.fillMaxSize()) {
        // Channel profile card skeleton
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .cardSurface {
                    this.liquidGlassOr(cardShape, isDark, LocalPanelTransparency.current, elevation = 4.dp, backdropBlur = false) {
                        this.clip(cardShape).background(cardTone(surfaceColor)).border(1.5.dp, borderColor, cardShape)
                    }
                }
                .padding(1.5.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 4.2f)
                    .clip(RoundedCornerShape(topStart = 14.5.dp, topEnd = 14.5.dp))
                    .background(shimmer)
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.size(60.dp).clip(CircleShape).background(shimmer))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(modifier = Modifier.fillMaxWidth(0.55f).height(16.dp).clip(RoundedCornerShape(6.dp)).background(shimmer))
                        Box(modifier = Modifier.fillMaxWidth(0.38f).height(12.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                    }
                }
                Box(modifier = Modifier.fillMaxWidth(0.82f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                Box(modifier = Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50)).background(shimmer))
            }
        }

        // Tab strip skeleton
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            repeat(if (isAudioMode) 3 else 5) { idx ->
                Box(
                    modifier = Modifier
                        .width(if (idx == 0) 44.dp else 56.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmer)
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(borderColor))
        Spacer(modifier = Modifier.height(6.dp))

        ChannelTracksSkeleton(isDark = isDark, isAudioMode = isAudioMode, layoutMode = layoutMode)
    }
}

/** Shimmer skeleton for channel tracks/shorts/playlists in Feed, Grid, or List mode. */
@Composable
internal fun ChannelTracksSkeleton(
    isDark: Boolean,
    isAudioMode: Boolean,
    layoutMode: LayoutMode
) {
    if (!isAudioMode && layoutMode == LayoutMode.YOUTUBE) {
        VitubeFeedSkeleton(isDark = isDark)
        return
    }
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val shimmer = rememberSkeletonShimmerBrush(isDark)
    val shape = RoundedCornerShape(16.dp)

    if (layoutMode == LayoutMode.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            userScrollEnabled = false
        ) {
            items(6) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .cardSurface(shape = shape) {
                            this.liquidGlassOr(shape, isDark, LocalPanelTransparency.current, elevation = 4.dp, backdropBlur = false) {
                                this.clip(shape).background(cardTone(surfaceColor)).border(1.dp, borderColor, shape)
                            }
                        }
                        .padding(1.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .clip(RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp))
                            .background(shimmer)
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth(0.9f).height(13.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                        Box(modifier = Modifier.fillMaxWidth(0.6f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            userScrollEnabled = false
        ) {
            items(6) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .cardSurface(shape = shape) {
                            this.liquidGlassOr(shape, isDark, LocalPanelTransparency.current, elevation = 4.dp, backdropBlur = false) {
                                this.clip(shape).background(cardTone(surfaceColor)).border(1.dp, borderColor, shape)
                            }
                        }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (isAudioMode) 56.dp else 118.dp)
                            .height(if (isAudioMode) 56.dp else 68.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(shimmer)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                        Box(modifier = Modifier.fillMaxWidth(0.62f).height(12.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                        Box(modifier = Modifier.fillMaxWidth(0.42f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
                    }
                }
            }
        }
    }
}

/** Shimmer skeleton for the channel's Posts tab while loading initially. */
@Composable
private fun ChannelPostsSkeleton(isDark: Boolean) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val shimmer = rememberSkeletonShimmerBrush(isDark)
    val shape = RoundedCornerShape(16.dp)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false
    ) {
        items(3) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(surfaceColor)
                    .border(1.dp, borderColor, shape)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth(0.35f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                Box(modifier = Modifier.fillMaxWidth(0.95f).height(14.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                Box(modifier = Modifier.fillMaxWidth(0.75f).height(14.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(shimmer))
            }
        }
    }
}
