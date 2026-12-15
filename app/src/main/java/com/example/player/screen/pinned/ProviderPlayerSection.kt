package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.VideoItemCard
import com.example.ui.components.VisibleFields
import com.example.ui.components.glassPanelSurface
import com.example.ui.state.UiState
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

/**
 * Portrait pinned-video section for media provider (plugin) streams: displays episode info,
 * Save/Download/Playlist/Share actions, and the queued episodes list.
 * Feature: Pinned Provider Section. Entry point: ChannelModeLayer (player/screen/pinned/ChannelModeLayer.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal fun providerSessionOf(v: VideoItem?): com.example.util.media.PluginPlaybackSession? =
    v?.path?.let { com.example.util.media.PluginPlaybackSessions.get(it) }

/** True for a video that comes from a media provider (a resolved stream with a provider session, or a queued episode). */
internal fun isProviderPlayback(v: VideoItem?): Boolean =
    v != null && (providerSessionOf(v) != null || com.example.util.media.PluginQueuedEpisodes.isQueued(v.path))

internal fun providerNameOf(v: VideoItem?): String =
    providerSessionOf(v)?.plugin?.name?.takeIf { it.isNotBlank() }
        ?: v?.channelName?.takeIf { it.isNotBlank() }
        ?: "Provider"

/** Under the video: the episode's title with Save / Download / Playlist / Share / Link, then (for a series) its episodes. */
@Composable
internal fun ProviderPlayerSection(
    video: VideoItem?,
    playlist: List<VideoItem>,
    uiState: UiState,
    isDark: Boolean,
    cardsHidden: Boolean = false,
    onPlayItem: (VideoItem) -> Unit
) {
    val context = LocalContext.current
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val glass = uiState.glassBlurTransparency
    val cardShape = RoundedCornerShape(16.dp)
    val session = providerSessionOf(video)
    val plugin = session?.plugin
    val episodeLink = session?.episodeLink.orEmpty()
    val episodeType = session?.episodeType.orEmpty()
    val episodeTitle = session?.episodeTitle?.takeIf { it.isNotBlank() } ?: video?.displayName.orEmpty()
    val shareLink = episodeLink.takeIf { it.startsWith("http", true) } ?: video?.path?.takeIf { it.startsWith("http", true) }.orEmpty()

    var saved by remember(episodeLink) {
        mutableStateOf(plugin != null && episodeLink.isNotBlank() && com.example.util.media.MediaLibraryStore.isSaved(context, plugin.value, episodeLink))
    }
    var showDownload by remember(episodeLink) { mutableStateOf(false) }

    // A single movie / single episode shows nothing below; a series shows all its episodes with the playing one marked.
    val episodes = remember(playlist) {
        playlist.filter { com.example.util.media.PluginQueuedEpisodes.isQueued(it.path) }.distinctBy { it.path }
    }
    val showEpisodes = (session == null || session.isSeries) && episodes.size > 1
    val currentIdx = remember(video, episodes, session) {
        val wanted = session?.episodeIndex
        episodes.indexOfFirst { it.path == video?.path || (wanted != null && it.path.substringAfterLast('/').toIntOrNull() == wanted) }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(currentIdx, showEpisodes) {
        if (showEpisodes && currentIdx > 0) listState.scrollToItem(2 + currentIdx - 1)
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = navBottom + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "provider_info") {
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
                        text = video?.displayName.orEmpty(),
                        color = primary, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOf(video?.formattedSize.orEmpty(), video?.durationFormatted.orEmpty(), video?.resolution.orEmpty())
                        .filter { it.isNotBlank() && it != "0 B" && it != "00:00" }.joinToString(" \u2022 ")
                    if (meta.isNotBlank()) {
                        Text(text = meta, color = secondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (plugin != null && episodeLink.isNotBlank()) {
                            ChannelActionChip(
                                iconRes = if (saved) com.example.R.drawable.viaura_saved_bookmark else com.example.R.drawable.viaura_bookmark,
                                label = "Save", isDark = isDark, active = saved
                            ) {
                                saved = com.example.util.media.MediaLibraryStore.toggleWatchLater(
                                    context,
                                    com.example.util.media.MediaSavedVideo(
                                        pluginId = plugin.value,
                                        title = episodeTitle,
                                        pageTitle = video?.displayName.orEmpty(),
                                        poster = video?.thumbnailUrl.orEmpty(),
                                        link = episodeLink,
                                        type = episodeType
                                    )
                                )
                                Toast.makeText(context, if (saved) "Added to Watch later" else "Removed from Watch later", Toast.LENGTH_SHORT).show()
                            }
                            ChannelActionChip(com.example.R.drawable.viaura_download_minimalistic, "Download", isDark) {
                                showDownload = true
                            }
                        }
                        if (plugin != null && video != null) {
                            ChannelActionChip(com.example.R.drawable.viaura_playlist_video, "Playlist", isDark) {
                                com.example.util.media.MediaPlayback.addToPluginPlaylist(context, plugin, video)
                                Toast.makeText(context, "Added to the \"${plugin.name}\" playlist", Toast.LENGTH_SHORT).show()
                            }
                        }
                        if (shareLink.isNotBlank()) {
                            ChannelActionChip(com.example.R.drawable.viaura_share, "Share", isDark) {
                                com.example.ui.components.shareOnlineLink(context, video?.displayName.orEmpty(), shareLink)
                            }
                            ChannelActionChip(com.example.R.drawable.viaura_copy, "Link copy", isDark) {
                                try {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("link", shareLink))
                                    Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                                } catch (_: Throwable) {}
                            }
                        }
                    }
                }
            }
        }

        if (showEpisodes) {
            item(key = "provider_ep_title") {
                Text(
                    text = "Episodes \u2022 ${episodes.size}",
                    color = primary, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )
            }
            items(episodes, key = { "provider_ep_${it.path}" }) { ep ->
                val isCurrent = ep.path == episodes.getOrNull(currentIdx)?.path
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isCurrent) Modifier.border(1.5.dp, AccentGradient, RoundedCornerShape(16.dp)) else Modifier)
                ) {
                    VideoItemCard(
                        video = ep,
                        isDark = isDark,
                        visibleFields = VisibleFields(showExtension = false, showSize = false, showSubtitleIndicator = false),
                        onClick = { if (!isCurrent) onPlayItem(ep) }
                    )
                }
            }
        }
    }

    if (showDownload && plugin != null) {
        com.example.ui.components.MediaDownloadSheet(
            isDark = isDark,
            glassBlurTransparency = glass,
            plugin = plugin,
            title = episodeTitle,
            poster = video?.thumbnailUrl.orEmpty(),
            link = episodeLink,
            type = episodeType,
            onDismiss = { showDownload = false },
            group = if (session?.isSeries == true) video?.displayName.orEmpty().substringBefore(" \u00B7 ").trim() else ""
        )
    }
}
