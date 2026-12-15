package com.example.ui.screens

import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.TrackTranslationStatus
import com.example.ai.TranslateLanguages
import com.example.ui.components.StyledIcon
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.Neutral
import com.example.ui.state.ThemeMode
import com.example.ui.components.HeaderBar
import com.example.ui.components.VideoItemCard
import com.example.ui.components.VisibleFields
import com.example.ui.components.DownloadGlassSheet
import com.example.ui.components.glassPanelSurface
import com.example.ui.components.bounceClick
import com.example.util.OnlineWatchDetails
import com.example.util.OnlineCommentPage
import com.example.util.OnlineTrackResult
import com.example.ui.components.toOnlineVideoItem
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.roundToInt
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.ui.components.AudioFileTreeDialog
import com.example.ui.components.SubtitleFileTreeDialog
import androidx.core.view.WindowInsetsControllerCompat
import com.example.player.AudioLanguageMatcher
import com.example.player.OnlineAudioSource
import com.example.player.PlayerVideoChapter
import com.example.util.OnlineVideoPlayback
import com.example.util.OnlineVideoService
import com.example.util.OnlineVideoQuality
import com.example.player.OnlineSkipMarkerService
import com.example.player.EqualizerPreset
import com.example.player.TrackAudioConfig
import com.example.player.AudioChannelMode
import com.example.player.VideoFilterPreset
import com.example.player.ManualVideoAdjustments
import com.example.player.ViauraPlayerController
import com.example.player.SubtitleFontManager
import com.example.player.VideoPlayerEngineView
import com.example.player.ChapterSkipDetector
import com.example.player.ChapterSkipMarker
import com.example.player.SkipMarkerType
import com.example.ui.components.ThumbnailCache
import com.example.ui.components.loadVideoThumbnail
import com.example.ui.state.ControlsAnimationStyle
import com.example.ui.state.GestureSensitivityMode
import com.example.ui.state.HwAccelMode
import com.example.ui.state.PlayerSettings
import com.example.ui.components.detectVideoOutputCapabilities
import com.example.ui.components.detectPassthroughCapabilities
import com.example.ui.components.isWeakDeviceForSmoothMotion
import com.example.ui.state.UiState
import com.example.MainActivity
import com.example.util.network.NetworkMonitor
import com.example.util.media.ServerReputationStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.example.ui.components.ViauraExpressiveLoadingIndicator
import com.example.ui.components.loadRemoteAudioThumbnail
import kotlinx.coroutines.withContext
import com.example.util.PipModeState
import com.example.util.PlaybackHistoryManager
import com.example.util.CustomSubtitlePersistenceManager
import com.example.util.AttachedSubtitleRecord
import com.example.util.SavedSubtitleRef
import com.example.util.VideoSubtitleSelection
import com.example.player.PlayerMediaTrack
import com.example.util.SubtitleSessionMemory
import com.example.util.VideoAudioSelectionMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File


/**
 * Portrait pinned-video section for YouTube and local/network videos: video metadata card,
 * channel subscribe row, comments sheet, and recommended playlist feed.
 * Feature: Pinned Channel Section. Entry point: ChannelModeLayer (player/screen/pinned/ChannelModeLayer.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal fun chFormatCount(n: Long): String = when {
    n >= 1_000_000_000L -> String.format(java.util.Locale.US, "%.1fB", n / 1_000_000_000.0)
    n >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000L -> String.format(java.util.Locale.US, "%.1fK", n / 1_000.0)
    else -> n.toString()
}

@Composable
internal fun ChannelActionChip(
    iconRes: Int,
    label: String,
    isDark: Boolean,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val bg = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .bounceClick(scaleDown = 0.92f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (iconRes != 0) {
            Icon(
                painter = androidx.compose.ui.res.painterResource(id = iconRes),
                contentDescription = label,
                tint = if (active) com.example.ui.theme.AccentSkyBlue else primary,
                modifier = Modifier.size(20.dp)
            )
        }
        if (label.isNotBlank()) {
            Text(text = label, color = primary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
internal fun ChannelPlayerSection(
    video: VideoItem?,
    playlist: List<VideoItem>,
    uiState: UiState,
    isDark: Boolean,
    cardsHidden: Boolean = false,
    onOpenChannel: (com.example.util.OnlineChannelResult) -> Unit = {},
    onPlayItem: (VideoItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val glass = uiState.glassBlurTransparency
    val cardShape = RoundedCornerShape(16.dp)
    val watchUrl: String? = video?.takeIf { it.isOnline }?.let { OnlineVideoService.toWatchUrl(it.path) }
    val prefs = remember { context.getSharedPreferences("viaura_channel_player", Context.MODE_PRIVATE) }
    // viaura_like / viaura_dislike come from viaura-icons.zip (unpacked into res/drawable before the build). Direct references,
    // so the resources are always packed into the APK and the Like / Dislike chips can never end up without their icon.
    val likeIconRes = com.example.R.drawable.viaura_like
    val dislikeIconRes = com.example.R.drawable.viaura_dislike

    var details by remember(watchUrl) { mutableStateOf<OnlineWatchDetails?>(null) }
    var commentPage by remember(watchUrl) { mutableStateOf<OnlineCommentPage?>(null) }
    var commentsLoading by remember(watchUrl) { mutableStateOf(false) }
    var showComments by remember(watchUrl) { mutableStateOf(false) }
    var descExpanded by remember(watchUrl) { mutableStateOf(false) }
    var liked by remember(watchUrl) { mutableStateOf(watchUrl != null && prefs.getBoolean("like_$watchUrl", false)) }
    var disliked by remember(watchUrl) { mutableStateOf(watchUrl != null && prefs.getBoolean("dislike_$watchUrl", false)) }
    var saved by remember(watchUrl) {
        mutableStateOf(watchUrl != null && com.example.util.OnlineMediaLibrary.isWatchLater(context, com.example.util.OnlineMediaLibrary.KIND_VIDEO, watchUrl))
    }
    var downloadRequest by remember { mutableStateOf<com.example.ui.components.DownloadRequest?>(null) }
    var playlistTarget by remember { mutableStateOf<OnlineTrackResult?>(null) }
    var localPlaylistTarget by remember { mutableStateOf<VideoItem?>(null) }
    com.example.ui.components.DownloadRequestHost(downloadRequest, isDark, glass) { downloadRequest = null }

    LaunchedEffect(watchUrl) {
        if (watchUrl != null) {
            try {
                details = OnlineVideoService.fetchWatchDetails(watchUrl)
                commentsLoading = true
                commentPage = OnlineVideoService.fetchComments(watchUrl)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                android.util.Log.w("VideoPlayerScreen", "Pinned layout: details / comments failed", t)
            } finally {
                commentsLoading = false
            }
        }
    }

    // YouTube no longer exposes the dislike count: the public Return YouTube Dislike estimate fills it in (silently skipped when offline).
    var dislikeEstimate by remember(watchUrl) { mutableStateOf(-1L) }
    LaunchedEffect(watchUrl) {
        val u = watchUrl
        if (u != null) {
            dislikeEstimate = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val id = Regex("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})").find(u)?.groupValues?.get(1) ?: return@withContext -1L
                    val conn = java.net.URL("https://returnyoutubedislikeapi.com/votes?videoId=$id").openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 6000
                    conn.readTimeout = 6000
                    try {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        org.json.JSONObject(body).optLong("dislikes", -1L)
                    } finally {
                        conn.disconnect()
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Throwable) { -1L }
            }
        }
    }

    var subscribed by remember(details?.uploaderUrl) {
        mutableStateOf(details?.uploaderUrl?.let { com.example.util.SubscribedChannelsManager.isSubscribed(context, it) } ?: false)
    }

    var avatarBitmap by remember(details?.avatarUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(details?.avatarUrl) {
        val u = details?.avatarUrl
        if (!u.isNullOrBlank()) {
            try {
                avatarBitmap = loadRemoteAudioThumbnail(u, targetSizePx = 160)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {}
        }
    }

    val currentTrack: OnlineTrackResult? = remember(video, details) {
        if (video != null && watchUrl != null) OnlineTrackResult(
            videoUrl = watchUrl,
            title = video.displayName,
            artist = details?.uploader?.takeIf { it.isNotBlank() } ?: video.channelName.orEmpty(),
            durationSec = (video.durationMs / 1000L).coerceAtLeast(0L),
            thumbnailUrl = video.thumbnailUrl
        ) else null
    }

    // Recommended videos: YouTube's own related list of THIS video (same topic), re-ordered so one channel never repeats back to back.
    val hidden = remember(watchUrl) {
        com.example.util.OnlineMediaLibrary.notInterestedSet(context, com.example.util.OnlineMediaLibrary.KIND_VIDEO)
    }
    // The recommended list follows the layout chosen for Online videos (Sort & View > Layout): List, Grid or Feed
    val recLayout = remember { com.example.ui.state.SettingsPreferencesManager.loadLayoutMode(context, "online_video") }
    // Up Next: YouTube's related list of this video, re-ranked by the local video recommendation engine
    val upNextTracks: List<OnlineTrackResult> = remember(details, hidden, watchUrl) {
        val w = watchUrl
        if (w == null) emptyList() else com.example.util.OnlineVideoRecommender.rankUpNext(
            context, w, details?.title ?: video?.displayName.orEmpty(), details?.uploader ?: video?.channelName.orEmpty(),
            details?.description.orEmpty(), details?.related.orEmpty().filter { it.videoUrl !in hidden }
        )
    }
    val relTrackByUrl: Map<String, OnlineTrackResult> = remember(details, hidden, watchUrl) {
        if (watchUrl != null) {
            upNextTracks.associateBy { it.videoUrl }
        } else emptyMap()
    }
    val onRecClick: (VideoItem) -> Unit = { item ->
        if (item.isOnline) {
            com.example.util.OnlineVideoRecommender.recordOpened(
                context, OnlineVideoService.toWatchUrl(item.path), item.channelName.orEmpty(), item.displayName
            )
        }
        onPlayItem(item)
    }
    val recommended: List<VideoItem> = remember(details, playlist, video) {
        val list: List<VideoItem> = if (watchUrl != null) {
            upNextTracks.map { it.toOnlineVideoItem() }
        } else {
            // Not YouTube (local file, Network tab link, stream, provider media):
            //  - a single movie gets NO recommendations,
            //  - an episode of a series gets the other episodes of that series (the ones after it first, then the earlier ones).
            val isProviderLike = video != null && (video.isNetworkStream || video.isDirectStream ||
                com.example.util.media.PluginQueuedEpisodes.isQueued(video.path))
            val series: List<VideoItem> = if (isProviderLike) {
                playlist
            } else {
                val curFolder = video?.path?.let { File(it).parent }
                val sameFolder = if (curFolder != null) playlist.filter { File(it.path).parent == curFolder } else emptyList()
                if (sameFolder.size > 1) sameFolder else emptyList()
            }
            val at = series.indexOfFirst { it.path == video?.path }
            when {
                series.size <= 1 -> emptyList()
                at >= 0 -> series.drop(at + 1) + series.take(at)
                else -> series
            }
        }
        // LazyColumn keys are the paths: one repeated path would crash the list
        list.distinctBy { it.path }
    }

    var extraRecommendedTracks by remember(watchUrl) { mutableStateOf<List<OnlineTrackResult>>(emptyList()) }
    var recLoadingMore by remember(watchUrl) { mutableStateOf(false) }
    var recLoadMoreFailed by remember(watchUrl) { mutableStateOf(false) }
    val blockedVideoChannels = remember(watchUrl, disliked) {
        com.example.util.OnlineMediaLibrary.blockedChannels(context, com.example.util.OnlineMediaLibrary.KIND_VIDEO)
    }
    val effectiveRelTrackByUrl = remember(relTrackByUrl, extraRecommendedTracks) {
        if (extraRecommendedTracks.isEmpty()) relTrackByUrl
        else relTrackByUrl + extraRecommendedTracks.associateBy { it.videoUrl }
    }
    val effectiveRecommended = remember(recommended, extraRecommendedTracks, blockedVideoChannels) {
        (recommended + extraRecommendedTracks.map { it.toOnlineVideoItem() })
            .distinctBy { it.path }
            .filter { item ->
                val t = effectiveRelTrackByUrl[OnlineVideoService.toWatchUrl(item.path)]
                val ch = t?.artist ?: item.channelName.orEmpty()
                ch.isBlank() || ch.trim().lowercase(java.util.Locale.ROOT) !in blockedVideoChannels
            }
    }
    val recListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val loadMoreRecs: () -> Unit = {
        val u = watchUrl
        if (u != null && !recLoadingMore) {
            recLoadingMore = true
            recLoadMoreFailed = false
            scope.launch {
                try {
                    val more = com.example.util.OnlineVideoRecommender.fetchMorePlayerRecommendations(
                        context = context,
                        seedUrl = u,
                        seedTitle = details?.title ?: video?.displayName.orEmpty(),
                        seedChannel = details?.uploader ?: video?.channelName.orEmpty(),
                        seedChannelUrl = details?.uploaderUrl,
                        excludeUrls = effectiveRecommended.map { OnlineVideoService.toWatchUrl(it.path) }.toSet()
                    )
                    if (more.isNotEmpty()) {
                        extraRecommendedTracks = (extraRecommendedTracks + more).distinctBy { it.videoUrl }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    recLoadMoreFailed = true
                } finally {
                    recLoadingMore = false
                }
            }
        }
    }
    LaunchedEffect(recListState, effectiveRecommended.size, watchUrl) {
        if (watchUrl == null) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            recListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to recListState.layoutInfo.totalItemsCount
        }.collect { (last, total) ->
            if (total > 0 && last != null && last >= total - 4 && !recLoadingMore && !recLoadMoreFailed && effectiveRecommended.isNotEmpty()) {
                loadMoreRecs()
            }
        }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = recListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = navBottom + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ------------------------------------------------------------------ details card
        item(key = "channel_info") {
            androidx.compose.animation.AnimatedVisibility(
                visible = !cardsHidden,
                enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(240)) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
                exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(240)) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160))
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanelSurface(cardShape, isDark, glass)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = video?.displayName ?: details?.title.orEmpty(),
                    color = primary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = if (watchUrl != null) {
                    listOfNotNull(
                        details?.viewCount?.takeIf { it >= 0 }?.let { "${chFormatCount(it)} views" } ?: video?.viewCountText,
                        details?.uploadDateText?.takeIf { it.isNotBlank() }
                    ).joinToString(" \u2022 ")
                } else {
                    listOf(video?.formattedSize.orEmpty(), video?.durationFormatted.orEmpty(), video?.resolution.orEmpty())
                        .filter { it.isNotBlank() && it != "0 B" }.joinToString(" \u2022 ")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = meta, color = secondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (watchUrl != null && !details?.description.isNullOrBlank()) {
                        Text(
                            text = if (descExpanded) "  less" else "  ...more",
                            color = primary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { descExpanded = !descExpanded }
                        )
                    }
                }
                if (descExpanded && !details?.description.isNullOrBlank()) {
                    Text(text = details?.description.orEmpty(), color = secondary, fontSize = 12.5.sp, maxLines = 14, overflow = TextOverflow.Ellipsis)
                }

                if (watchUrl != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Avatar + channel name + subscribers: tap = open this channel (Back returns to this very video).
                        val channelUrlForOpen = details?.uploaderUrl
                        val channelNameForOpen = details?.uploader?.takeIf { it.isNotBlank() } ?: video?.channelName.orEmpty()
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    enabled = !channelUrlForOpen.isNullOrBlank(),
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    val u = channelUrlForOpen
                                    if (!u.isNullOrBlank()) {
                                        val subsN = details?.subscriberCount ?: -1L
                                        onOpenChannel(
                                            com.example.util.OnlineChannelResult(
                                                channelUrl = u,
                                                name = channelNameForOpen,
                                                avatarUrl = details?.avatarUrl,
                                                subscriberCountText = if (subsN >= 0) "${chFormatCount(subsN)} subscribers" else null,
                                                videoCountText = null
                                            )
                                        )
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(AccentGradient),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = avatarBitmap
                            if (bmp != null) {
                                Image(bitmap = bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.size(44.dp).clip(CircleShape))
                            } else {
                                Text(
                                    text = (details?.uploader ?: video?.channelName.orEmpty()).take(1).uppercase(),
                                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = details?.uploader?.takeIf { it.isNotBlank() } ?: video?.channelName.orEmpty(),
                                color = primary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            val subs = details?.subscriberCount ?: -1L
                            if (subs >= 0) Text(text = "${chFormatCount(subs)} subscribers", color = secondary, fontSize = 12.sp, maxLines = 1)
                        }
                        }
                        val subUrl = details?.uploaderUrl
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (subscribed) SolidColorBrushFor(isDark) else AccentGradient)
                                .bounceClick(scaleDown = 0.94f) {
                                    if (!subUrl.isNullOrBlank()) {
                                        subscribed = !subscribed
                                        com.example.util.SubscribedChannelsManager.setSubscribed(
                                            context, subUrl, details?.uploader.orEmpty(), details?.avatarUrl, subscribed
                                        )
                                    }
                                }
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (subscribed) "Subscribed" else "Subscribe",
                                color = if (subscribed) primary else Color.White,
                                fontSize = 13.5.sp, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Like / Dislike / Save / Download / Playlist / Share / Link copy - slides left and right
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val t = currentTrack
                    if (t != null) {
                        val likeCount = details?.likeCount ?: -1L
                        ChannelActionChip(
                            iconRes = likeIconRes,
                            label = if (likeCount >= 0) chFormatCount(likeCount + if (liked) 1 else 0) else "Like",
                            isDark = isDark, active = liked
                        ) {
                            liked = !liked
                            if (liked) disliked = false
                            prefs.edit().putBoolean("like_${t.videoUrl}", liked).putBoolean("dislike_${t.videoUrl}", disliked).apply()
                            if (liked) {
                                com.example.util.OnlineVideoRecommender.recordWatchedHalf(context, t.videoUrl)
                                com.example.util.OnlineVideoRecommender.recordLiked(context, t.videoUrl)
                            }
                        }
                        ChannelActionChip(
                            iconRes = dislikeIconRes,
                            label = (details?.dislikeCount?.takeIf { it > 0 } ?: dislikeEstimate).let { if (it > 0) chFormatCount(it + if (disliked) 1 else 0) else "Dislike" },
                            isDark = isDark, active = disliked
                        ) {
                            disliked = !disliked
                            if (disliked) {
                                liked = false
                                com.example.util.OnlineVideoRecommender.recordDisliked(context, t.videoUrl)
                                com.example.util.OnlineMediaLibrary.markNotInterested(
                                    context,
                                    com.example.util.OnlineMediaLibrary.KIND_VIDEO,
                                    t.videoUrl,
                                    blockChannelName = t.artist
                                )
                            }
                            prefs.edit().putBoolean("like_${t.videoUrl}", liked).putBoolean("dislike_${t.videoUrl}", disliked).apply()
                        }
                        ChannelActionChip(
                            iconRes = if (saved) com.example.R.drawable.viaura_saved_bookmark else com.example.R.drawable.viaura_bookmark,
                            label = "Save", isDark = isDark, active = saved
                        ) {
                            com.example.util.OnlineMediaLibrary.rememberMeta(context, com.example.util.OnlineMediaLibrary.KIND_VIDEO, t)
                            saved = com.example.util.OnlineMediaLibrary.toggleWatchLater(context, com.example.util.OnlineMediaLibrary.KIND_VIDEO, t)
                            Toast.makeText(context, if (saved) "Added to Watch later" else "Removed from Watch later", Toast.LENGTH_SHORT).show()
                        }
                        ChannelActionChip(com.example.R.drawable.viaura_download_minimalistic, "Download", isDark) {
                            downloadRequest = com.example.ui.components.DownloadRequest(t.videoUrl, t.title, t.artist, t.thumbnailUrl, false)
                        }
                        ChannelActionChip(com.example.R.drawable.viaura_playlist_video, "Playlist", isDark) {
                            com.example.util.OnlineMediaLibrary.rememberMeta(context, com.example.util.OnlineMediaLibrary.KIND_VIDEO, t)
                            playlistTarget = t
                        }
                        ChannelActionChip(com.example.R.drawable.viaura_share, "Share", isDark) {
                            com.example.ui.components.shareOnlineLink(context, t.title, t.videoUrl)
                        }
                        ChannelActionChip(com.example.R.drawable.viaura_copy, "Link copy", isDark) {
                            try {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("link", t.videoUrl))
                                Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                            } catch (_: Throwable) {}
                        }
                    } else if (video != null && !video.isNetworkStream && !video.isDirectStream &&
                        !com.example.util.media.PluginQueuedEpisodes.isQueued(video.path)) {
                        ChannelActionChip(com.example.R.drawable.viaura_playlist_video, "Playlist", isDark) { localPlaylistTarget = video }
                    }
                }
            }
            }
        }

        // ------------------------------------------------------------------ comments card (read only)
        if (watchUrl != null) {
            item(key = "channel_comments") {
                val page = commentPage
                androidx.compose.animation.AnimatedVisibility(
                    visible = !cardsHidden,
                    enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(240)) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
                    exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(240)) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160))
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanelSurface(cardShape, isDark, glass)
                        .clickable(enabled = page != null && page.items.isNotEmpty()) { showComments = true }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val totalText = page?.total?.takeIf { it > 0 }?.let { " \u00B7 ${chFormatCount(it)}" }.orEmpty()
                    Text(text = "Comments$totalText", color = primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    when {
                        commentsLoading -> ViauraExpressiveLoadingIndicator(size = 22.dp, isDark = isDark)
                        page == null || page.items.isEmpty() -> Text(text = "Comments are off or not available", color = secondary, fontSize = 12.5.sp)
                        else -> Text(text = page.items.first().text, color = secondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                }
            }
        }

        // ------------------------------------------------------------------ recommended videos
        if (effectiveRecommended.isNotEmpty()) {
            item(key = "channel_rec_title") {
                Text(
                    text = if (watchUrl != null) "Recommended" else "Up next",
                    color = primary, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )
            }
            if (watchUrl != null && recLayout == com.example.ui.components.LayoutMode.YOUTUBE) {
                // Feed: full-width YouTube-style cards, same as Online videos
                items(effectiveRecommended, key = { "channel_rec_${it.path}" }) { item ->
                    val t = effectiveRelTrackByUrl[OnlineVideoService.toWatchUrl(item.path)]
                    if (t != null) {
                        com.example.ui.components.OnlineYouTubeVideoCard(
                            video = t,
                            isDark = isDark,
                            onClick = { onRecClick(item) },
                            onChannelClick = {
                                val cu = t.channelUrl
                                if (!cu.isNullOrBlank()) {
                                    onOpenChannel(
                                        com.example.util.OnlineChannelResult(
                                            channelUrl = cu, name = t.artist, avatarUrl = t.channelAvatarUrl,
                                            subscriberCountText = null, videoCountText = null
                                        )
                                    )
                                }
                            }
                        )
                    } else {
                        VideoItemCard(
                            video = item, isDark = isDark,
                            visibleFields = VisibleFields(showExtension = false, showSize = false, showSubtitleIndicator = false),
                            onClick = { onRecClick(item) }
                        )
                    }
                }
            } else if (watchUrl != null && recLayout == com.example.ui.components.LayoutMode.GRID) {
                // Grid: two cards per row
                items(effectiveRecommended.chunked(2), key = { "channel_rec_g_${it.first().path}" }) { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { item ->
                            Box(modifier = Modifier.weight(1f)) {
                                com.example.ui.components.VideoItemGridCard(
                                    video = item, isDark = isDark,
                                    visibleFields = VisibleFields(showExtension = false, showSize = false, showSubtitleIndicator = false),
                                    onClick = { onRecClick(item) }
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            } else {
                items(effectiveRecommended, key = { "channel_rec_${it.path}" }) { item ->
                    VideoItemCard(
                        video = item,
                        isDark = isDark,
                        visibleFields = VisibleFields(showExtension = false, showSize = false, showSubtitleIndicator = false),
                        onClick = { onRecClick(item) }
                    )
                }
            }
            if (watchUrl != null && recLoadingMore) {
                item(key = "channel_rec_loading_more") {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        ViauraExpressiveLoadingIndicator(size = 24.dp, isDark = isDark)
                    }
                }
            } else if (watchUrl != null && recLoadMoreFailed) {
                item(key = "channel_rec_retry") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .glassPanelSurface(RoundedCornerShape(14.dp), isDark, glass)
                            .clickable { loadMoreRecs() }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "Could not load more videos • Retry", color = com.example.ui.theme.AccentSkyBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else if (watchUrl != null && details == null) {
            item(key = "channel_rec_loading") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                    ViauraExpressiveLoadingIndicator(size = 32.dp, isDark = isDark)
                }
            }
        }
    }

    // ---------------------------------------------------------------------- comments sheet (opens ~65 %, handle pulls it taller)
    if (showComments) {
        DownloadGlassSheet(isDark = isDark, glassBlurTransparency = glass, onDismiss = { showComments = false }) {
            val page = commentPage
            Text(
                text = "Comments",
                color = primary, fontSize = 22.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
            page?.items?.forEach { c ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(AccentGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = c.author.removePrefix("@").take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = listOf(c.author, c.dateText).filter { it.isNotBlank() }.joinToString(" \u2022 ") + if (c.isPinned) " \u2022 Pinned" else "",
                            color = secondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(text = c.text, color = primary, fontSize = 13.5.sp)
                        if (c.likesText.isNotBlank() && c.likesText != "0") {
                            Text(text = "\uD83D\uDC4D ${c.likesText}", color = secondary, fontSize = 11.5.sp)
                        }
                    }
                }
            }
            if (page?.nextPage != null) {
                var loadingMore by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AccentGradient)
                        .clickable(enabled = !loadingMore) {
                            loadingMore = true
                            scope.launch {
                                try {
                                    val more = OnlineVideoService.fetchMoreComments(page)
                                    if (more != null) commentPage = OnlineCommentPage(page.items + more.items, more.total, more.nextPage, more.info)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                } finally {
                                    loadingMore = false
                                }
                            }
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = if (loadingMore) "Loading..." else "Load more comments", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
    }

    playlistTarget?.let { t ->
        com.example.ui.components.AddToPlaylistDialog(
            selectedVideos = listOf(t.toOnlineVideoItem()),
            isDark = isDark,
            glassBlurTransparency = glass,
            onDismiss = { playlistTarget = null },
            onPlaylistUpdated = { playlistTarget = null }
        )
    }
    localPlaylistTarget?.let { v ->
        com.example.ui.components.AddToPlaylistDialog(
            selectedVideos = listOf(v),
            isDark = isDark,
            glassBlurTransparency = glass,
            onDismiss = { localPlaylistTarget = null },
            onPlaylistUpdated = { localPlaylistTarget = null }
        )
    }
}

@Composable
internal fun SolidColorBrushFor(isDark: Boolean): androidx.compose.ui.graphics.Brush =
    androidx.compose.ui.graphics.SolidColor(if (isDark) Neutral.D334155 else Neutral.E2E8F0)
