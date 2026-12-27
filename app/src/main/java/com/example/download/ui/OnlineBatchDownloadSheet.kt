package com.example.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import com.example.ui.theme.AccentSkyBlue
import com.example.util.DownloadFormat
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.download.AudioChoice
import com.example.download.DownloadPlan
import com.example.download.LinkInfo
import com.example.download.MediaProbe
import com.example.download.VideoChoice
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.DownloadManager
import com.example.util.DownloadSourceType
import com.example.util.NetworkSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Downloads several online videos / songs in one go with ONE quality: every item takes the chosen quality (the exact one,
 * else the nearest lower one, else the nearest higher one), so the files are about the same size. Runs on its own scope:
 * closing the panel does not stop it.
 */
/** What the person set for one item in the panel (a null key = the quality chosen automatically from the settings). */
internal class BatchEdit(val title: String, val author: String, val videoKey: String? = null, val audioKey: String? = null)

internal object OnlineBatchDownloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    private fun toast(app: Context, text: String) {
        main.post { Toast.makeText(app, text, Toast.LENGTH_LONG).show() }
    }

    private fun withCoverFallback(plan: DownloadPlan, siteThumb: String, appThumb: String?): DownloadPlan {
        val app = appThumb.orEmpty().trim()
        val primary = siteThumb.trim().ifBlank { app }
        return plan.copy(thumbnailUrl = primary, fallbackThumbnailUrl = app.takeIf { it.isNotBlank() && it != primary }.orEmpty())
    }

    /** Same rule as the single panel: the exact height; else the best one below it; else the lowest one above it. */
    internal fun pickVideo(videos: List<VideoChoice>, want: Int): VideoChoice? {
        if (want <= 0) return videos.firstOrNull()
        val withHeight = videos.filter { it.height > 0 }
        return withHeight.firstOrNull { it.height == want }
            ?: withHeight.filter { it.height < want }.maxByOrNull { it.height }
            ?: withHeight.filter { it.height > want }.minByOrNull { it.height }
            ?: videos.firstOrNull()
    }

    /** The audio qualities of a link, best first (same order as the single download panel). */
    internal fun audioQualities(info: LinkInfo): List<AudioChoice> =
        info.audioQualities.ifEmpty { info.audioTracks }.ifEmpty {
            // only muxed files exist: the audio is taken out of the smallest one
            info.videos.filter { it.muxed }.sortedBy { it.height }.take(1).map { v ->
                AudioChoice(v.key, "Original", "", true, 0, "", v.ext, v.sizeBytes, v.sizeApprox, v.format)
            }
        }.sortedWith(
            compareByDescending<AudioChoice> { it.ext.equals("flac", ignoreCase = true) }
                .thenByDescending { it.ext.equals("m4a", ignoreCase = true) }
                .thenByDescending { it.ext.equals("mp3", ignoreCase = true) }
                .thenByDescending { it.bitrateKbps }
                .thenByDescending { it.sizeBytes }
        )

    internal fun pickAudio(list: List<AudioChoice>, wantKbps: Int): AudioChoice? {
        if (wantKbps <= 0) return list.firstOrNull()
        val withRate = list.filter { it.bitrateKbps > 0 }
        return withRate.firstOrNull { it.bitrateKbps == wantKbps }
            ?: withRate.filter { it.bitrateKbps < wantKbps }.maxByOrNull { it.bitrateKbps }
            ?: withRate.filter { it.bitrateKbps > wantKbps }.minByOrNull { it.bitrateKbps }
            ?: list.firstOrNull()
    }

    /** [target]: video height (0 = best) or audio kbps (0 = best). */
    fun start(
        context: Context, requests: List<DownloadRequest>, audio: Boolean, target: Int,
        /** url -> (title, author) as the person edited them in the panel */
        edited: Map<String, BatchEdit> = emptyMap()
    ) {
        val app = context.applicationContext
        if (requests.isEmpty()) return
        toast(app, "Preparing ${requests.size} downloads…")
        scope.launch {
            val started = AtomicInteger(0)
            val failed = AtomicInteger(0)
            val gate = Semaphore(3)
            coroutineScope {
                requests.map { r ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            try {
                                val info = MediaProbe.probe(app, r.url, emptyMap(), measureSizes = false, useCache = true).getOrNull()
                                if (info == null) { failed.incrementAndGet(); return@withPermit }
                                val asAudio = audio || info.videos.isEmpty() || info.isAudioOnlySource
                                if (asAudio) {
                                    val a = edited[r.url]?.audioKey?.let { k -> audioQualities(info).firstOrNull { it.key == k } }
                                        ?: pickAudio(audioQualities(info), target)
                                    if (a == null) { failed.incrementAndGet(); return@withPermit }
                                    val plan = withCoverFallback(
                                        MediaProbe.planForAudio(info, a, true, true).copy(
                                            title = edited[r.url]?.title?.takeIf { it.isNotBlank() } ?: info.title,
                                            uploader = edited[r.url]?.author?.takeIf { it.isNotBlank() } ?: info.uploader.ifBlank { r.author.orEmpty() }
                                        ),
                                        info.thumbnailUrl, r.thumbnail
                                    )
                                    val outputExt = if (plan.parts.firstOrNull()?.role == "muxed" || a.ext.equals("webm", true) || a.ext.equals("weba", true)) "MKA" else a.ext.uppercase()
                                    val detail = listOf(plan.qualityLabel, outputExt).filter { it.isNotBlank() }.joinToString(" · ")
                                    DownloadManager.enqueuePlan(app, plan, DownloadSourceType.ONLINE_AUDIO, detail, a.sizeBytes.coerceAtLeast(0L))
                                } else {
                                    val video = edited[r.url]?.videoKey?.let { k -> info.videos.firstOrNull { it.key == k } }
                                        ?: pickVideo(info.videos, target)
                                    if (video == null) { failed.incrementAndGet(); return@withPermit }
                                    // the audio track of the preferred language when the video has one, else the original track
                                    val lang = NetworkSettings.mediaLanguage(app)
                                    val preferred = if (lang.isBlank()) null else info.audioTracks.firstOrNull {
                                        com.example.util.media.MediaPreferences.mentionsLanguage(it.label, lang) ||
                                            com.example.player.AudioLanguageMatcher.aliasesOf(lang).any { a -> a.equals(it.language.trim(), ignoreCase = true) || it.language.trim().lowercase().startsWith("$a-") }
                                    }
                                    val audioNeeded = !video.muxed && info.audioTracks.isNotEmpty()
                                    val attached = if (audioNeeded) (preferred?.let { listOf(it) } ?: info.audioTracks.take(1)) else emptyList()
                                    val subs = if (NetworkSettings.downloadSubtitles(app)) info.subtitles else emptyList()
                                    val plan = withCoverFallback(
                                        MediaProbe.planForVideo(info, video, attached, subs, info.chapters.isNotEmpty(), true)
                                            .copy(
                                                title = edited[r.url]?.title?.takeIf { it.isNotBlank() } ?: info.title,
                                                uploader = edited[r.url]?.author?.takeIf { it.isNotBlank() } ?: info.uploader.ifBlank { r.author.orEmpty() }
                                            ),
                                        info.thumbnailUrl, r.thumbnail
                                    )
                                    val total = if (video.sizeBytes > 0L) video.sizeBytes + attached.sumOf { it.sizeBytes.coerceAtLeast(0L) } else 0L
                                    DownloadManager.enqueuePlan(app, plan, DownloadSourceType.ONLINE_VIDEO, listOf(video.label, "MKV").filter { it.isNotBlank() }.joinToString(" · "), total)
                                }
                                started.incrementAndGet()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                failed.incrementAndGet()
                            }
                        }
                    }
                }.awaitAll()
            }
            val ok = started.get()
            val bad = failed.get()
            toast(app, when {
                ok == 0 -> "No download could be started"
                bad == 0 -> "$ok downloads started"
                else -> "$ok downloads started, $bad could not be read"
            })
        }
    }
}

private val VIDEO_TARGETS = listOf(0 to "Best available", 2160 to "2160p (4K)", 1440 to "1440p", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p", 240 to "240p")
private val AUDIO_TARGETS = listOf(0 to "Best available", 320 to "320 kbps", 256 to "256 kbps", 192 to "192 kbps", 160 to "160 kbps", 128 to "128 kbps", 96 to "96 kbps", 64 to "64 kbps")

/** Shows the batch panel for [requests] (several items picked with the swipe toolbar or a full playlist). */
@Composable
fun OnlineBatchDownloadHost(requests: List<DownloadRequest>?, isDark: Boolean, glassBlurTransparency: Float, onDismiss: () -> Unit) {
    val r = requests ?: return
    val archiveReqs = r.filter { com.example.util.archive.ArchiveStore.isArchivePath(it.url) }
    val normalReqs = r.filterNot { com.example.util.archive.ArchiveStore.isArchivePath(it.url) }
    if (archiveReqs.isNotEmpty()) {
        val ctx = LocalContext.current
        LaunchedEffect(archiveReqs) {
            archiveReqs.forEach { req ->
                com.example.util.DownloadManager.enqueueArchiveEpisode(ctx, req.url, req.title, req.author)
            }
            if (normalReqs.isEmpty()) {
                android.widget.Toast.makeText(ctx, "${archiveReqs.size} episode download(s) started", android.widget.Toast.LENGTH_SHORT).show()
                onDismiss()
            }
        }
        if (normalReqs.isEmpty()) return
    }
    OnlineBatchDownloadSheet(normalReqs, isDark, glassBlurTransparency, onDismiss = onDismiss)
}

/**
 * Checks whether [rawUrl] refers to a dedicated playlist/album link (or watch URL carrying a non-Mix playlist id).
 */
internal fun extractDownloadablePlaylistId(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    val lower = trimmed.lowercase(java.util.Locale.ROOT)
    if (lower.contains("open.spotify.com/playlist/") ||
        lower.contains("open.spotify.com/album/") ||
        lower.contains("spotify.link/")
    ) {
        return trimmed
    }
    if (lower.contains("list=")) {
        val listId = trimmed.substringAfter("list=").substringBefore("&").substringBefore("#").trim()
        if (listId.isNotBlank() && !listId.startsWith("RD", ignoreCase = true) && !listId.equals("WL", ignoreCase = true)) {
            return listId
        }
    }
    return null
}

/** True when [rawUrl] is directly a playlist/album container link rather than a single video/track link. */
internal fun isDedicatedPlaylistUrl(rawUrl: String): Boolean {
    val lower = rawUrl.trim().lowercase(java.util.Locale.ROOT)
    if (lower.contains("open.spotify.com/playlist/") ||
        lower.contains("open.spotify.com/album/") ||
        (lower.contains("spotify.link/") && !lower.contains("/track/"))
    ) return true
    if (extractDownloadablePlaylistId(rawUrl) == null) return false
    val hasSingleVideo = lower.contains("v=") || lower.contains("youtu.be/") || lower.contains("/shorts/")
    return !hasSingleVideo
}

internal suspend fun resolvePlaylistDownloadRequests(
    context: android.content.Context,
    url: String,
    preferAudio: Boolean
): Pair<String, List<DownloadRequest>>? = kotlinx.coroutines.withContext(Dispatchers.IO) {
    val ytmOrSpotify = com.example.util.OnlineMusicService.fetchPlaylistDetails(url)
    if (ytmOrSpotify != null && ytmOrSpotify.tracks.isNotEmpty()) {
        val items = ytmOrSpotify.tracks.map { t ->
            DownloadRequest(
                url = t.videoUrl,
                title = t.title,
                author = t.artist.ifBlank { ytmOrSpotify.author },
                thumbnail = t.thumbnailUrl ?: ytmOrSpotify.coverUrl,
                audio = preferAudio
            )
        }
        return@withContext ytmOrSpotify.title.ifBlank { "Playlist" } to items
    }
    // Generic fallback via yt-dlp flat-playlist JSON (SoundCloud, Bandcamp, generic web playlists)
    if (com.example.BuildConfig.ENABLE_YTDLP && com.example.ytdlp.YtdlpManager.isInstalled(context)) {
        try {
            val res = com.example.ytdlp.YtdlpManager.dumpSingleJson(
                context = context,
                source = url,
                preferences = com.example.ytdlp.YtdlPreferences(context),
                noPlaylist = false
            )
            val rawJson = res.getOrNull().orEmpty()
            val json = org.json.JSONObject(rawJson)
            val entries = json.optJSONArray("entries")
            if (entries != null && entries.length() > 0) {
                val plTitle = json.optString("title").ifBlank { "Playlist" }
                val plUploader = json.optString("uploader").ifBlank { json.optString("channel") }
                val items = ArrayList<DownloadRequest>(entries.length())
                for (i in 0 until entries.length()) {
                    val e = entries.optJSONObject(i) ?: continue
                    val entryUrl = e.optString("webpage_url").ifBlank { e.optString("url") }
                    if (entryUrl.isBlank()) continue
                    val fullUrl = when {
                        entryUrl.startsWith("http", true) -> entryUrl
                        url.contains("youtube.com", true) || url.contains("youtu.be", true) ->
                            "https://www.youtube.com/watch?v=$entryUrl"
                        else -> entryUrl
                    }
                    items += DownloadRequest(
                        url = fullUrl,
                        title = e.optString("title").ifBlank { "Item ${i + 1}" },
                        author = e.optString("uploader").ifBlank { plUploader }.ifBlank { null },
                        thumbnail = e.optString("thumbnail").ifBlank { null },
                        audio = preferAudio
                    )
                }
                if (items.isNotEmpty()) return@withContext plTitle to items
            }
        } catch (_: Throwable) {
        }
    }
    null
}

/** One selected item of the batch panel: what the person edits (title, author) and what was found out about the link. */
private class BatchRow(val req: DownloadRequest) {
    var selected by mutableStateOf(true)
    var title by mutableStateOf(req.title)
    var author by mutableStateOf(req.author.orEmpty())
    var info by mutableStateOf<LinkInfo?>(null)
    var failed by mutableStateOf(false)
    /** The quality picked for THIS item (null = automatic from the settings / the quality for all). */
    var videoKey by mutableStateOf<String?>(null)
    var audioKey by mutableStateOf<String?>(null)
}

@Composable
internal fun OnlineBatchDownloadSheet(
    requests: List<DownloadRequest>,
    isDark: Boolean,
    glassBlurTransparency: Float,
    playlistTitle: String? = null,
    allowModeSwitch: Boolean = false,
    forceAudioOnly: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    var audio by remember(requests, forceAudioOnly) { mutableStateOf(forceAudioOnly || requests.all { it.audio }) }
    val rows = remember(requests) { requests.map { BatchRow(it) } }

    // The quality of Settings > Network > Media is chosen from the very first frame and stays until the person picks
    // another one here: nothing is switched while the qualities are still being read.
    val want = remember { if (audio) 0 else NetworkSettings.effectiveDownloadQuality(context) }
    var picked by remember { mutableStateOf<Int?>(null) }
    val target = picked ?: want
    var audioIndex by remember { mutableIntStateOf(0) }
    var showPicker by remember { mutableStateOf(false) }
    var pickerRow by remember { mutableStateOf<BatchRow?>(null) }

    // every item is searched for the qualities it really has (all in the background, three at a time)
    LaunchedEffect(rows) {
        val gate = Semaphore(3)
        coroutineScope {
            rows.map { row ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val r = try { MediaProbe.probe(context, row.req.url, emptyMap(), measureSizes = false, useCache = true).getOrNull() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }
                        if (r == null) {
                            row.failed = true
                        } else {
                            row.info = r
                            if (row.title.isBlank()) row.title = r.title
                            if (row.author.isBlank()) row.author = r.uploader
                        }
                        Unit
                    }
                }
            }.awaitAll()
        }
        // exact sizes are measured right after and fill in by themselves
        val gate2 = Semaphore(2)
        coroutineScope {
            rows.map { row ->
                async(Dispatchers.IO) {
                    gate2.withPermit {
                        val raw = row.info ?: return@withPermit
                        val measured = try { MediaProbe.refineSizes(context, raw) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { raw }
                        if (measured != raw) {
                            row.info = measured
                            MediaProbe.remember(row.req.url, emptyMap(), false, measured)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    val probed = rows.count { it.info != null || it.failed }
    val allProbed = probed == rows.size
    val heights = rows.mapNotNull { it.info }.flatMap { i -> i.videos.map { v -> v.height } }.filter { it > 0 }.distinct().sortedDescending()
    val audioTarget = AUDIO_TARGETS[audioIndex].first

    // the quality every row downloads right now: its own pick, else the quality for all / the setting (nearest lower, else higher)
    fun videoOf(row: BatchRow, info: LinkInfo): VideoChoice? =
        row.videoKey?.let { k -> info.videos.firstOrNull { it.key == k } } ?: OnlineBatchDownloader.pickVideo(info.videos, target)
    fun audioOf(row: BatchRow, info: LinkInfo): AudioChoice? {
        val list = OnlineBatchDownloader.audioQualities(info)
        return row.audioKey?.let { k -> list.firstOrNull { it.key == k } } ?: OnlineBatchDownloader.pickAudio(list, audioTarget)
    }
    fun asAudio(info: LinkInfo) = audio || info.videos.isEmpty() || info.isAudioOnlySource
    // (label, bytes, approx)
    fun summaryOf(row: BatchRow): Triple<String, Long, Boolean>? {
        val info = row.info ?: return null
        return if (asAudio(info)) {
            val a = audioOf(row, info) ?: return null
            Triple(listOf(if (a.bitrateKbps > 0) "${a.bitrateKbps} kbps" else "", a.ext.uppercase()).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Audio" }, a.sizeBytes, a.sizeApprox || a.sizeBytes <= 0L)
        } else {
            val v = videoOf(row, info) ?: return null
            val extra = if (!v.muxed && info.audioTracks.isNotEmpty()) info.audioTracks.first().sizeBytes.coerceAtLeast(0L) else 0L
            val bytes = if (v.sizeBytes > 0L) v.sizeBytes + extra else -1L
            Triple(listOf(v.label, v.codecName).filter { it.isNotBlank() }.joinToString(" · "), bytes, v.sizeApprox)
        }
    }
    val selectedRows = rows.filter { it.selected }
    val summaries = rows.map { summaryOf(it) }
    val totalBytes = rows.indices.filter { rows[it].selected }.sumOf { (summaries[it]?.second ?: 0L).coerceAtLeast(0L) }
    val totalApprox = rows.indices.filter { rows[it].selected }.any { summaries[it] != null && (summaries[it]!!.third || summaries[it]!!.second <= 0L) }
    val allChecked = rows.isNotEmpty() && rows.all { it.selected }

    DownloadGlassSheet(isDark, glassBlurTransparency, onDismiss) {
        DownloadSheetHeader(
            title = if (playlistTitle != null) playlistTitle else if (audio) "Download audio" else "Download",
            subtitle = "${selectedRows.size} of ${requests.size} ${if (audio) "audio" else "video"}${if (requests.size == 1) "" else "s"} selected" + (if (totalBytes > 0L) " · " + (if (totalApprox) "~" else "") + DownloadFormat.bytes(totalBytes) else ""),
            primary = primary, secondary = secondary, enabled = selectedRows.isNotEmpty()
        ) {
            val activeRequests = selectedRows.map { it.req.copy(audio = audio) }
            val edited = selectedRows.associate { it.req.url to BatchEdit(it.title.trim(), it.author.trim(), it.videoKey, it.audioKey) }
            OnlineBatchDownloader.start(context, activeRequests, audio, if (audio) audioTarget else target, edited)
            onDismiss()
        }
        if (allowModeSwitch && !forceAudioOnly) {
            DownloadModeTabs(listOf("Audio", "Video"), if (audio) 0 else 1, primary, secondary, { audio = it == 0 })
        }
        if (rows.size > 1) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${selectedRows.size} / ${rows.size} selected", fontSize = 12.5.sp, color = secondary)
                SheetTextAction(if (allChecked) "Clear all" else "Select all") {
                    val targetChecked = !allChecked
                    rows.forEach { it.selected = targetChecked }
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (!allProbed) {
            Row(modifier = Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentSkyBlue)
                Spacer(Modifier.width(10.dp))
                Text("Checking the qualities of each ${if (audio) "track" else "video"}… $probed of ${rows.size}", fontSize = 13.sp, color = secondary)
            }
        }

        // ---- the selected items, one below the other: toggle + cover + title + author (editable) and what will be downloaded ----
        Spacer(Modifier.height(6.dp))
        rows.forEachIndexed { i, row ->
            if (i > 0) Spacer(Modifier.height(26.dp))
            if (rows.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { row.selected = !row.selected },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = row.selected,
                        onCheckedChange = { row.selected = it },
                        colors = CheckboxDefaults.colors(checkedColor = AccentSkyBlue, uncheckedColor = secondary, checkmarkColor = androidx.compose.ui.graphics.Color.White)
                    )
                    Text(
                        text = "#${i + 1} · ${row.title.ifBlank { row.req.url }}",
                        fontSize = 13.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        color = if (row.selected) primary else secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            // thumbnail in its own ratio, the title below it (the author is taken from the link)
            SheetThumbnailBanner(
                thumbnail = row.info?.thumbnailUrl?.takeIf { it.isNotBlank() } ?: row.req.thumbnail,
                seed = row.title, defaultRatio = if (audio) 1f else 16f / 9f
            )
            SheetTextField("Title", row.title, { row.title = it }, primary, secondary, Modifier.padding(top = 12.dp))
            val info = row.info
            if (row.failed) {
                Text("Could not read this link", fontSize = 13.sp, color = androidx.compose.ui.graphics.Color(0xFFEF4444), modifier = Modifier.padding(start = 6.dp, top = 8.dp))
            } else if (info == null) {
                Row(modifier = Modifier.padding(start = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = AccentSkyBlue)
                    Spacer(Modifier.width(8.dp))
                    Text("Searching qualities…", fontSize = 13.sp, color = secondary)
                }
            } else {
                // this item's own quality: tap to choose another one (size shown for each)
                val sm = summaries[i]
                val isAudio = asAudio(info)
                val optionCount = if (isAudio) OnlineBatchDownloader.audioQualities(info).size else info.videos.size
                val own = if (isAudio) row.audioKey != null else row.videoKey != null
                SelectorRow(
                    badge = if (isAudio) "AUDIO" else (videoOf(row, info)?.ext?.uppercase().orEmpty().ifBlank { "VIDEO" }),
                    title = sm?.first?.substringBefore(" · ").orEmpty().ifBlank { "Quality" },
                    chips = listOfNotNull(
                        sm?.first?.substringAfter(" · ", "")?.takeIf { it.isNotBlank() }?.let { SheetChip(it) },
                        SheetChip(if (sm != null && sm.second > 0L) (if (sm.third) "~" else "") + DownloadFormat.bytes(sm.second) else "size not provided", accent = true),
                        if (own) SheetChip("your choice") else SheetChip("automatic")
                    ),
                    selected = true, primary = primary, secondary = secondary,
                    modifier = Modifier.padding(top = 10.dp),
                    onClick = if (optionCount > 1) { { pickerRow = row } } else null,
                    trailing = SheetTrailing.Tick
                )
            }
        }
        SheetSaveToCard(if (audio) "Music/Viaura" else "Movies/Viaura", primary, secondary)
        // the links, one below the other (tap = that link is copied)
        requests.forEachIndexed { i, r -> SheetLinkRow(r.url, number = i + 1) }
        Spacer(Modifier.height(4.dp))
    }

    pickerRow?.let { row ->
        val info = row.info
        if (info != null) {
            val isAudio = asAudio(info)
            DownloadPickerSheet(
                (if (isAudio) "Audio quality" else "Video quality") + " · " + row.title.take(28),
                isDark, glassBlurTransparency, primary, onDismiss = { pickerRow = null }
            ) {
                if (isAudio) {
                    val current = audioOf(row, info)?.key
                    val audioQualities = OnlineBatchDownloader.audioQualities(info)
                    audioQualities.forEachIndexed { idx, a ->
                        val on = a.key == current
                        SelectorRow(
                            badge = a.ext.uppercase().ifBlank { "AUDIO" }, title = if (a.bitrateKbps > 0) "${a.bitrateKbps} kbps" else a.label.ifBlank { "Audio" },
                            chips = listOf(SheetChip(if (a.sizeBytes > 0L) (if (a.sizeApprox) "~" else "") + DownloadFormat.bytes(a.sizeBytes) else "size not provided", accent = true)),
                            selected = on, primary = primary, secondary = secondary,
                            modifier = Modifier.padding(top = if (idx == 0) 8.dp else 3.dp),
                            leadingIconRes = R.drawable.viaura_audio_track,
                            onClick = { row.audioKey = a.key; pickerRow = null },
                            trailing = if (on) SheetTrailing.Tick else SheetTrailing.None,
                            segmentPosition = segmentPositionFor(idx, audioQualities.size)
                        )
                    }
                } else {
                    val current = videoOf(row, info)?.key
                    info.videos.forEachIndexed { idx, v ->
                        val on = v.key == current
                        val extra = if (!v.muxed && info.audioTracks.isNotEmpty()) info.audioTracks.first().sizeBytes.coerceAtLeast(0L) else 0L
                        val bytes = if (v.sizeBytes > 0L) v.sizeBytes + extra else -1L
                        SelectorRow(
                            badge = v.ext.uppercase().ifBlank { "VIDEO" }, title = v.label,
                            chips = listOfNotNull(
                                v.codecName.takeIf { it.isNotBlank() }?.let { SheetChip(it) },
                                SheetChip(if (bytes > 0L) (if (v.sizeApprox) "~" else "") + DownloadFormat.bytes(bytes) else "size not provided", accent = true)
                            ),
                            selected = on, primary = primary, secondary = secondary,
                            modifier = Modifier.padding(top = if (idx == 0) 8.dp else 3.dp),
                            onClick = { row.videoKey = v.key; pickerRow = null },
                            trailing = if (on) SheetTrailing.Tick else SheetTrailing.None,
                            segmentPosition = segmentPositionFor(idx, info.videos.size)
                        )
                    }
                }
            }
        }
    }
}
