package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.SegmentPosition
import com.example.ui.components.VideoItemCard
import com.example.ui.components.VisibleFields
import com.example.ui.components.loadMangaChapterProgress
import com.example.ui.components.swipeLeftForActions
import com.example.util.PlaybackHistoryManager
import com.example.util.VideoPlaybackRecord
import com.example.util.media.MediaPluginInfo

/**
 * Progress + M3 Expressive grouped episode/chapter row for MediaDetailPage.
 * Keeps MediaDetailPage well under the 1,000-line cap while matching offline folder corners, progress fill,
 * watched minutes/pages label, and grouped-corner swipe selection.
 * Feature: Media providers detail. Entry point: MediaDetailPage.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */
internal data class ProviderEpisodeProgress(
    val fraction: Float = 0f,
    val label: String? = null,
    val lastTimestamp: Long = 0L
)

private fun formatMinutesLabel(posMs: Long, durMs: Long): String {
    fun fmt(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return if (m >= 60L) "%d:%02d:%02d".format(m / 60L, m % 60L, s) else "%d:%02d".format(m, s)
    }
    return when {
        durMs > 0L && posMs >= (durMs * 0.95f).toLong() -> "Watched"
        durMs > 0L && posMs > 0L -> "${fmt(posMs)} / ${fmt(durMs)}"
        posMs > 0L -> "${fmt(posMs)} watched"
        else -> ""
    }
}

internal fun resolveProviderEpisodeProgress(
    context: Context,
    v: DetailVideo,
    episodeTitle: String,
    playerTitle: String,
    isManga: Boolean,
    videoRecords: List<VideoPlaybackRecord>
): ProviderEpisodeProgress {
    if (isManga) {
        val mp = loadMangaChapterProgress(context, playerTitle)
            ?: loadMangaChapterProgress(context, v.title)
            ?: return ProviderEpisodeProgress()
        val frac = (mp.page.toFloat() / mp.total.coerceAtLeast(1)).coerceIn(0f, 1f)
        val label = if (mp.page >= mp.total) "Read (${mp.total}/${mp.total})" else "Page ${mp.page} / ${mp.total}"
        return ProviderEpisodeProgress(frac, label, mp.lastReadAt)
    }
    val link = v.link.trim()
    val normEp = episodeTitle.trim().lowercase()
    val normPlayer = playerTitle.trim().lowercase()
    val match = videoRecords.firstOrNull { r ->
        (link.isNotBlank() && (r.uriString == link || r.path == link)) ||
            (normPlayer.isNotBlank() && r.title.trim().lowercase() == normPlayer) ||
            (normEp.isNotBlank() && r.title.trim().lowercase() == normEp)
    } ?: return ProviderEpisodeProgress()
    val done = PlaybackHistoryManager.getProgressFraction(
        context, match.videoId, match.path, match.durationMs, match.uriString, match.title
    )
    val label = formatMinutesLabel(match.positionMs, match.durationMs).takeIf { it.isNotBlank() }
    return ProviderEpisodeProgress(done.coerceIn(0f, 1f), label, match.lastWatchedTimestamp)
}

@Composable
internal fun MediaDetailEpisodeRow(
    v: DetailVideo,
    plugin: MediaPluginInfo,
    isMangaEntry: Boolean,
    isSelected: Boolean,
    isLastPlayed: Boolean,
    progress: ProviderEpisodeProgress,
    segmentPosition: SegmentPosition,
    isDark: Boolean,
    onSwipeToggle: () -> Unit,
    onClick: () -> Unit
) {
    val card = remember(v, progress.label, plugin.name) {
        val baseMeta = listOf(v.meta, v.qualityLabel, plugin.name).filter { it.isNotBlank() }.joinToString(" · ")
        val channelLine = listOfNotNull(progress.label, baseMeta.takeIf { it.isNotBlank() }).joinToString(" · ")
        VideoItem(
            id = -(kotlin.math.abs(v.link.hashCode().toLong())) - 1L,
            uri = Uri.parse(v.link),
            displayName = v.title,
            path = v.link,
            sizeBytes = 0L,
            durationMs = 0L,
            dateModified = 0L,
            isOnline = true,
            thumbnailUrl = v.poster.takeIf { it.isNotBlank() },
            channelName = channelLine,
            viewCountText = v.description.takeIf { it.isNotBlank() }?.take(90)
        )
    }
    // Keep swipe overlay border disabled here so VideoItemCard's own grouped-corner selectionFrame renders cleanly.
    Box(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .swipeLeftForActions(selected = false, onTriggered = onSwipeToggle)
    ) {
        VideoItemCard(
            video = card,
            isDark = isDark,
            isSelected = isSelected,
            isLastPlayed = isLastPlayed,
            visibleFields = VisibleFields(
                showExtension = false,
                showSize = false,
                showSubtitleIndicator = false,
                showResolution = false,
                showProgressBar = progress.fraction > 0f
            ),
            largeThumbnail = true,
            placeholderIconRes = if (isMangaEntry) R.drawable.viaura_manga_chapter else null,
            segmentPosition = segmentPosition,
            progressOverride = progress.fraction,
            onClick = onClick
        )
    }
}
