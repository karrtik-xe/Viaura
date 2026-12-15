package com.example.ui.screens

import com.example.ui.theme.Neutral

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ViauraExpressiveLoadingIndicator
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.util.media.MediaPluginInfo
import com.example.util.media.PlaybackFailureInfo
import com.example.util.media.MediaProviderRepository
import com.example.ui.components.ViauraGlassBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.verticalScroll

/**
 * Download/batch-download glass sheets, season/audio/quality pickers, busy overlay & resolve failure sheet for [MediaDetailScreen].
 * Feature: Media provider title detail page (`MediaDetailScreen`).
 * Entry point: `providers/detail/MediaDetailPage.kt`.
 * Documented in: `brain/categories/providers-and-cloudstream.md`.
 */
@Composable
internal fun MediaDetailModalSheets(
    plugin: MediaPluginInfo,
    title: String,
    poster: String,
    isSeries: Boolean,
    isDark: Boolean,
    glassBlurTransparency: Float,
    primaryText: Color,
    secondaryText: Color,
    surfaceColor: Color,
    borderColor: Color,
    groups: List<SeasonGroup>,
    seasonIdx: Int,
    audioList: List<AudioGroup>,
    audioIdx: Int,
    optionList: List<QualityOption>,
    qualityIdx: Int,
    epSeasonNumbers: List<Int>,
    epSeasonShown: Int,
    allVideos: List<DetailVideo>,
    downloadTarget: DetailVideo?,
    batchTargets: List<DetailVideo>?,
    pickerSheet: Int,
    busyLabel: String?,
    failureDialog: Pair<DetailVideo?, PlaybackFailureInfo>?,
    episodeName: (DetailVideo) -> String,
    onDismissDownload: () -> Unit,
    onDismissBatch: () -> Unit,
    onClosePicker: () -> Unit,
    onSelectSeasonIdx: (Int) -> Unit,
    onSelectAudioIdx: (Int) -> Unit,
    onSelectQualityIdx: (Int) -> Unit,
    onSelectEpSeason: (Int) -> Unit,
    onSaveSelection: () -> Unit,
    onDismissFailure: () -> Unit,
    onRetryTarget: (DetailVideo) -> Unit,
) {
    val context = LocalContext.current
downloadTarget?.let { dt ->
    com.example.ui.components.MediaDownloadSheet(
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        plugin = plugin,
        title = episodeName(dt),
        poster = dt.poster,
        link = dt.link,
        type = dt.type,
        onDismiss = onDismissDownload,
        // a series: its own folder (Downloads + Movies/Viaura/<series>), never mixed with movies
        group = if (isSeries) title else ""
    )
}

// ---- several episodes selected with the swipe toolbar: one panel, one quality, same-size files ----
batchTargets?.let { picked ->
    val currentOption = qualityIdx.coerceIn(0, (optionList.size - 1).coerceAtLeast(0))
    val batchEpisodes = picked.map { v ->
        com.example.ui.components.BatchEpisode(
            name = episodeName(v), matchTitle = v.title, index = allVideos.indexOfFirst { it.link == v.link && it.title == v.title },
            link = v.link, type = v.type, poster = v.poster
        )
    }
    val batchVariants = optionList.mapIndexed { i, o ->
        com.example.ui.components.BatchVariant(label = o.label, isCurrent = i == currentOption) {
            val l = o.link
            val eps = if (l.episodesLink != null) MediaProviderRepository.loadEpisodes(context, plugin.value, l.episodesLink) else l.directLinks
            eps.mapIndexed { n, d ->
                com.example.ui.components.BatchEpisode(
                    name = d.title, matchTitle = d.title, index = n, link = d.link,
                    type = d.type ?: if (isSeries) "series" else "movie", poster = d.image ?: poster
                )
            }
        }
    }
    com.example.ui.components.MediaBatchDownloadSheet(
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        plugin = plugin,
        group = if (isSeries) title else "",
        episodes = batchEpisodes,
        variants = batchVariants,
        onDismiss = onDismissBatch
    )
}

// ---- season / audio / quality pickers (bottom sheets, same glass as the download sheet) ----
when (pickerSheet) {
    1 -> OptionSheet(
        title = "Season",
        options = groups.map { it.label },
        selected = seasonIdx.coerceIn(0, (groups.size - 1).coerceAtLeast(0)),
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onDismiss = { onClosePicker() },
        onSelect = {
            onSelectSeasonIdx(it)
            onSelectAudioIdx(preferredAudioIndex(context, groups.getOrNull(it)))
            onSelectQualityIdx(preferredQualityIndex(context, groups.getOrNull(it)?.audios?.getOrNull(audioIdx)))
            onSaveSelection()
            onClosePicker()
        }
    )
    4 -> OptionSheet(
        title = "Season",
        options = epSeasonNumbers.map { "Season $it" },
        selected = epSeasonNumbers.indexOf(epSeasonShown).coerceAtLeast(0),
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onDismiss = { onClosePicker() },
        onSelect = {
            onSelectEpSeason(epSeasonNumbers[it])
            onSaveSelection()
            onClosePicker()
        }
    )
    2 -> OptionSheet(
        title = "Audio",
        options = audioList.map { it.label },
        selected = audioIdx.coerceIn(0, (audioList.size - 1).coerceAtLeast(0)),
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onDismiss = { onClosePicker() },
        onSelect = {
            onSelectAudioIdx(it)
            onSelectQualityIdx(preferredQualityIndex(context, audioList.getOrNull(it)))
            onSaveSelection()
            onClosePicker()
        }
    )
    3 -> OptionSheet(
        title = "Quality",
        options = optionList.map { it.label },
        selected = qualityIdx.coerceIn(0, (optionList.size - 1).coerceAtLeast(0)),
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onDismiss = { onClosePicker() },
        onSelect = {
            onSelectQualityIdx(it)
            onSaveSelection()
            onClosePicker()
        }
    )
}

// ---- "getting the link" indicator: transparent glass, no dark scrim (back cancels) ----
if (busyLabel != null) {
    val factor = (glassBlurTransparency / 100f).coerceIn(0.20f, 1.0f)
    val cardBg = (if (isDark) Neutral.D0F172A else Color.White).copy(alpha = 0.22f + 0.28f * factor)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(cardBg)
                .border(1.dp, borderColor, RoundedCornerShape(24.dp))
                .padding(horizontal = 28.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ViauraExpressiveLoadingIndicator(size = 44.dp, isDark = isDark)
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = busyLabel.orEmpty(), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = primaryText)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = "Press back to cancel", fontSize = 11.5.sp, color = secondaryText)
        }
    }
}

failureDialog?.let { (failedTarget, failure) ->
    MediaResolveFailureSheet(
        failure = failure,
        isDark = isDark,
        primaryText = primaryText,
        secondaryText = secondaryText,
        surfaceColor = surfaceColor,
        borderColor = borderColor,
        onDismiss = onDismissFailure,
        onRetry = failedTarget?.let { target -> { onDismissFailure(); onRetryTarget(target) } }
    )
}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaResolveFailureSheet(
    failure: PlaybackFailureInfo,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    surfaceColor: Color,
    borderColor: Color,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)?
) {
    ViauraGlassBottomSheet(isDark = isDark, onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(text = failure.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444))
            Spacer(Modifier.height(6.dp))
            Text(text = failure.summary, fontSize = 14.sp, lineHeight = 20.sp, color = primaryText)
            if (failure.suggestion.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(text = failure.suggestion, fontSize = 13.sp, lineHeight = 18.sp, color = AccentSkyBlue)
            }
            if (failure.serverDetails.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(text = "Server details", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = primaryText)
                Spacer(Modifier.height(6.dp))
                failure.serverDetails.forEach { d ->
                    val label = listOfNotNull(d.server.takeIf { it.isNotBlank() }, d.quality?.takeIf { it.isNotBlank() }).joinToString(" · ")
                    Text(
                        text = "• $label — ${d.reason}",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = secondaryText,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onRetry != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AccentGradient)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onRetry)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "Retry", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(surfaceColor)
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Close", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = primaryText)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
