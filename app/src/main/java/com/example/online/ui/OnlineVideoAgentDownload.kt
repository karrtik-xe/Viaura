package com.example.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.example.agent.ViauraAgentDownloadDirector
import com.example.util.OnlineTrackResult
import kotlinx.coroutines.delay

/**
 * AI agent downloads on the Online Video list: publishes the videos on screen, then scrolls to the asked one,
 * shows the selection outline and opens the download sheet, like a finger would.
 * Entry point: online/ui/OnlineVideoHomePanel.kt. Documented in: brain/categories/online-music-and-video.md.
 */
@Composable
internal fun AgentOnlineVideoDownloads(
    st: OnlineVideoFeedState,
    shown: List<OnlineTrackResult>,
    isFeedMode: Boolean,
    layoutMode: LayoutMode,
    listState: LazyListState,
    gridState: LazyGridState,
    actionState: SwipeActionState<OnlineTrackResult>,
    job: ViauraAgentDownloadDirector.Job?,
    openSheet: (DownloadRequest) -> Unit
) {
    val tab = if (isFeedMode) st.tab else "home"
    LaunchedEffect(shown, tab, st.liveResults, st.subsGroups) {
        val list = when (tab) {
            "live" -> st.liveResults
            "subs" -> st.subsGroups.flatMap { it.videos }
            "playlists" -> emptyList()
            else -> shown
        }
        ViauraAgentDownloadDirector.publishVisible(list.map { ViauraAgentDownloadDirector.VisibleVideo(it.videoUrl, it.title) })
    }
    DisposableEffect(Unit) { onDispose { ViauraAgentDownloadDirector.cancelAll() } }
    LaunchedEffect(job?.id) {
        val current = job ?: return@LaunchedEffect
        delay(500)
        val all = shown + st.liveResults + st.subsGroups.flatMap { it.videos }
        val item = all.firstOrNull { it.videoUrl == current.url }
        if (item == null) {
            ViauraAgentDownloadDirector.finish(current.id)
            return@LaunchedEffect
        }
        val index = shown.indexOfFirst { it.videoUrl == current.url }
        if (tab == "home" && index >= 0) {
            val target = st.channelResults.size + index
            if (layoutMode == LayoutMode.GRID) gridState.animateScrollToItem(target) else listState.animateScrollToItem(target)
        }
        actionState.clear()
        actionState.items.add(item) // selection outline + quick action bar
        delay(1500)
        actionState.clear()
        openSheet(DownloadRequest(item.videoUrl, item.title, item.artist, item.thumbnailUrl, current.audio))
    }
}
