package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.GlassSegment
import com.example.ui.components.GroupedGlassColumn
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.StyledIcon
import com.example.ui.components.bounceClick
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.util.MkvTrackInfo
import com.example.util.MkvTrackType
import java.io.File
import java.util.Locale

// ---------------------------------------------------------------------------------------------------------------
// Audio version of the Media Information page: cover art + quality badges + tag rows (Overview tab) and the
// Lyrics tab (found lyrics, exact line times, copy / extract).
// ---------------------------------------------------------------------------------------------------------------

private val LosslessCodecs = setOf("FLAC", "ALAC", "PCM", "WAV")
private val LosslessExtensions = setOf("flac", "wav", "alac", "aiff", "aif", "ape", "wv")

private fun audioBytesLabel(bytes: Long): String {
    if (bytes <= 0) return ""
    val mb = bytes / (1024.0 * 1024.0)
    val kb = bytes / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$bytes B"
    }
}

private fun audioDurationLabel(ms: Long): String {
    if (ms <= 0) return ""
    val total = ms / 1000
    val s = total % 60
    val m = (total / 60) % 60
    val h = total / 3600
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
}

private fun audioBitrateLabel(bps: Long): String =
    if (bps <= 0) "" else String.format(Locale.US, "%.0f kbps", bps / 1000.0)

private fun audioSampleRateLabel(hz: Int): String {
    if (hz <= 0) return ""
    val khz = hz / 1000.0
    return String.format(Locale.US, "%s kHz", String.format(Locale.US, "%.1f", khz).removeSuffix(".0"))
}

/** "mm:ss.xx", the same form an .lrc file uses. */
internal fun lyricsTimeLabel(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val min = safe / 60_000
    val sec = (safe / 1000) % 60
    val cs = (safe % 1000) / 10
    return String.format(Locale.US, "%02d:%02d.%02d", min, sec, cs)
}

private fun isLosslessAudio(track: MkvTrackInfo?, ext: String): Boolean {
    val codec = track?.let { audioCodecShortName(it).uppercase(Locale.ROOT) }.orEmpty()
    return codec in LosslessCodecs || ext in LosslessExtensions
}

private fun audioFileExtension(video: VideoItem): String =
    if (isOnlineAudioPath(video.path)) "" else video.path.substringAfterLast('.', "").lowercase(Locale.ROOT)

/** Real stream values of the audio file, taken from the file's own track and tags. */
private data class AudioStreamFacts(
    val codec: String,
    val lossless: Boolean,
    val bitrateBps: Long,
    val sampleRate: Int,
    val bits: Int,
    val channels: Int
)

private fun audioStreamFacts(data: MediaInfoData, video: VideoItem, extras: AudioInfoExtras?): AudioStreamFacts {
    val track = data.tracks.firstOrNull { it.trackType == MkvTrackType.AUDIO }
    val ext = audioFileExtension(video)
    val codec = track?.let { audioCodecShortName(it) }.orEmpty().ifBlank { ext.uppercase(Locale.ROOT) }
    val bitrate = when {
        (track?.bitrateBps ?: 0L) > 0L -> track!!.bitrateBps
        (extras?.bitrateBps ?: 0L) > 0L -> extras!!.bitrateBps
        data.metadata.durationMs > 0L && data.metadata.fileSizeBytes > 0L ->
            data.metadata.fileSizeBytes * 8_000L / data.metadata.durationMs
        else -> 0L
    }
    val sampleRate = (track?.sampleRate ?: 0).takeIf { it > 0 } ?: (extras?.sampleRate ?: 0)
    val bits = (track?.bitDepth ?: 0).takeIf { it > 0 } ?: (extras?.bitsPerSample ?: 0)
    return AudioStreamFacts(
        codec = codec,
        lossless = isLosslessAudio(track, ext),
        bitrateBps = bitrate,
        sampleRate = sampleRate,
        bits = bits,
        channels = track?.channels ?: 0
    )
}

internal fun buildAudioQualityBadges(data: MediaInfoData, video: VideoItem, extras: AudioInfoExtras?): List<QualityBadge> {
    val f = audioStreamFacts(data, video, extras)
    val out = ArrayList<QualityBadge>()
    val trackBadge = data.tracks.firstOrNull { it.trackType == MkvTrackType.AUDIO }?.let { audioBadgeForTrack(it) }
    if (trackBadge != null) out += trackBadge
    else if (f.codec.isNotBlank()) out += QualityBadge(QualityBadgeKind.AUDIO, f.codec, channelBadgeLabel(f.channels), glyph = BadgeGlyph.NOTE)
    // Lossless files with more than CD quality are Hi-Res; the class is only given when the values are really known.
    val quality = when {
        f.lossless && (f.bits > 16 || f.sampleRate > 48_000) -> "HI-RES"
        f.lossless -> "LOSSLESS"
        f.codec.isNotBlank() -> "LOSSY"
        else -> ""
    }
    if (quality.isNotBlank()) out += QualityBadge(QualityBadgeKind.HDR, quality)
    if (f.bits > 0) out += QualityBadge(QualityBadgeKind.BIT_DEPTH, f.bits.toString(), "BIT")
    if (f.sampleRate > 0) out += QualityBadge(QualityBadgeKind.PLAIN, audioSampleRateLabel(f.sampleRate))
    if (f.bitrateBps > 0) out += QualityBadge(QualityBadgeKind.PLAIN, audioBitrateLabel(f.bitrateBps))
    return out
}

private fun audioGeneralRows(data: MediaInfoData, video: VideoItem, extras: AudioInfoExtras?): List<Pair<String, String>> {
    val meta = data.metadata
    val f = audioStreamFacts(data, video, extras)
    val ext = audioFileExtension(video).ifBlank { meta.containerFormat }
    val online = isOnlineAudioPath(video.path)
    val fileName = if (online) meta.title.ifBlank { video.displayName } else if (video.path.isNotBlank()) File(video.path).name else meta.fileName
    val channelsText = if (f.channels > 0) channelLabel(f.channels) else ""
    val rows = ArrayList<Pair<String, String>>()
    rows += (if (online) "Song Name" else "File Name") to fileName
    rows += (extras?.tagRows ?: emptyList())
    rows += "Audio Type" to listOf(f.codec, if (f.codec.isBlank()) "" else if (f.lossless) "Lossless" else "Lossy")
        .filter { it.isNotBlank() }.joinToString(" • ")
    val audioTrack = data.tracks.firstOrNull { it.trackType == MkvTrackType.AUDIO }
    rows += "Audio Format" to (audioTrack?.let { audioMarketingName(it) }.orEmpty())
    rows += "Spatial Audio" to if (audioTrack != null && isAtmosTrack(audioTrack)) "Dolby Atmos" else ""
    rows += "Container" to ext.uppercase(Locale.ROOT)
    rows += "File Size" to audioBytesLabel(meta.fileSizeBytes)
    rows += "Duration" to audioDurationLabel(meta.durationMs)
    rows += "Bitrate" to audioBitrateLabel(f.bitrateBps)
    rows += "Sample Rate" to audioSampleRateLabel(f.sampleRate)
    rows += "Bit Depth" to if (f.bits > 0) "${f.bits} bit" else ""
    rows += "Channels" to channelsText
    return rows.filter { it.second.isNotBlank() }
}

@Composable
private fun AudioInfoRows(
    rows: List<Pair<String, String>>,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color
) {
    if (rows.isEmpty()) return
    if (!LocalMaterial3Expressive.current) {
        val cardShape = RoundedCornerShape(14.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(surface)
                .border(1.dp, border, cardShape)
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(label, color = secondary, fontSize = 12.sp, modifier = Modifier.width(140.dp))
                    Text(value, color = primary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
            }
        }
        return
    }
    GroupedGlassColumn(isDark = isDark) {
        rows.forEach { (label, value) ->
            segment { pos ->
                GlassSegment(
                    position = pos,
                    isDark = isDark,
                    offFill = surface,
                    offBorderColor = border,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(label, color = secondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(126.dp))
                        Text(value, color = primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Overview tab of an audio file: cover art, quality badges, then the tag / stream rows. */
@Composable
internal fun AudioOverviewCard(
    data: MediaInfoData,
    video: VideoItem,
    extras: AudioInfoExtras?,
    searchQuery: String,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color,
    onCopy: (String) -> Unit,
    onExtractCover: (() -> Unit)? = null,
    onlineStreamUrl: String? = null
) {
    val q = searchQuery.trim().lowercase(Locale.ROOT)
    val rows = audioGeneralRows(data, video, extras).let { all ->
        if (q.isBlank()) all else all.filter {
            it.first.lowercase(Locale.ROOT).contains(q) || it.second.lowercase(Locale.ROOT).contains(q)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val cover = extras?.cover
        if (cover != null && q.isBlank()) {
            GlassSectionCard(
                isDark = isDark,
                offFill = surface,
                offBorderColor = border,
                contentPadding = PaddingValues(10.dp)
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap = cover.asImageBitmap(),
                        contentDescription = "Cover art",
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(18.dp)),
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High
                    )
                }
                if (onExtractCover != null) {
                    Spacer(Modifier.height(10.dp))
                    ExtractButton(text = "Extract Thumbnail", onClick = onExtractCover)
                }
            }
        }
        if (q.isBlank()) {
            val badges = buildAudioQualityBadges(data, video, extras)
            MediaQualityBadgesPanel(badges = badges, detailLine = "")
        }
        if (rows.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("General Information", color = primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                InfoPillAction("Copy", AccentSkyBlue) {
                    onCopy(rows.joinToString("\n") { "${it.first}: ${it.second}" })
                }
            }
            AudioInfoRows(rows, isDark, primary, secondary, surface, border)
            if (!onlineStreamUrl.isNullOrBlank()) {
                OnlineStreamLinkRow(
                    streamUrl = onlineStreamUrl,
                    isDark = isDark,
                    primary = primary,
                    secondary = secondary,
                    border = border,
                    onCopy = onCopy
                )
            }
        } else if (q.isNotBlank()) {
            EmptyInfo("No overview properties matching \"$searchQuery\".", primary, secondary, surface, border)
        }
    }
}

@Composable
internal fun InfoPillAction(label: String, tint: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .clip(shape)
            .border(1.dp, tint.copy(alpha = .35f), shape)
            .background(tint.copy(alpha = 0.10f))
            .bounceClick { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        StyledIcon(imageVector = Icons.Outlined.ContentCopy, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        Text(label, color = tint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun InfoGradientButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .height(42.dp)
            .clip(shape)
            .background(AccentGradient)
            .bounceClick { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StyledIcon(imageVector = Icons.Outlined.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
            Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
        }
    }
}

/** Plain text of the lyrics as they should be copied / saved. */
internal fun lyricsExportText(extras: AudioInfoExtras?): String = extras?.lyricsRaw.orEmpty()

internal fun lyricsExportExtension(extras: AudioInfoExtras?): String =
    if (extras?.lyricsSynced == true) "lrc" else "txt"

/** Lyrics tab: whether lyrics exist, where they came from, every line with its exact time, copy and extract. */
@Composable
internal fun AudioLyricsPanel(
    extras: AudioInfoExtras?,
    loading: Boolean,
    searchQuery: String,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color,
    onCopy: (String) -> Unit,
    onExtract: () -> Unit
) {
    val q = searchQuery.trim().lowercase(Locale.ROOT)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (extras == null || loading) {
            EmptyInfo("Looking for lyrics...", primary, secondary, surface, border)
            return@Column
        }
        val lines = extras.lyricsLines
        if (lines.isEmpty()) {
            InfoCard(title = "Lyrics", badgeText = "Not found", badgeColor = AccentPink, isDark = isDark, border = border, surface = surface) {
                Text(
                    "No lyrics are saved in this file's tags and no matching .lrc / .txt file sits next to it.",
                    color = secondary,
                    fontSize = 13.sp
                )
            }
            return@Column
        }
        val timed = lines.mapNotNull { it.timeMs }
        InfoCard(
            title = "Lyrics",
            badgeText = if (extras.lyricsSynced) "Synced" else "Plain text",
            badgeColor = if (extras.lyricsSynced) AccentSkyBlue else AccentPink,
            isDark = isDark, border = border, surface = surface
        ) {
            val facts = ArrayList<Pair<String, String>>()
            if (extras.lyricsSource.isNotBlank()) facts += "Source" to extras.lyricsSource
            facts += "Lines" to lines.size.toString()
            if (timed.isNotEmpty()) {
                facts += "Timing" to "${lyricsTimeLabel(timed.first())}  →  ${lyricsTimeLabel(timed.last())}"
            } else {
                facts += "Timing" to "No time stamps in these lyrics"
            }
            facts.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                    Text(label, color = secondary, fontSize = 12.sp, modifier = Modifier.width(76.dp))
                    Text(value, color = primary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(10.dp))
            InfoGradientButton(
                text = if (extras.lyricsSynced) "Extract as .lrc" else "Extract as .txt",
                modifier = Modifier.fillMaxWidth(),
                onClick = onExtract
            )
        }
        // ONE box with the whole lyrics (every line with its time in front, like an .lrc file) and one Copy button for all of it.
        val shown = if (q.isBlank()) lines else lines.filter { it.text.lowercase(Locale.ROOT).contains(q) }
        if (shown.isEmpty()) {
            EmptyInfo("No lyrics lines matching \"$searchQuery\".", primary, secondary, surface, border)
            return@Column
        }
        val boxText = shown.joinToString("\n") { line ->
            if (line.timeMs != null) "[${lyricsTimeLabel(line.timeMs!!)}]  ${line.text}" else line.text
        }
        InfoCard(
            title = "Lyrics text",
            trailingContent = {
                InfoPillAction("Copy all", AccentSkyBlue) { onCopy(boxText) }
            },
            isDark = isDark, border = border, surface = surface
        ) {
            SelectionContainer {
                Text(boxText, color = primary, fontSize = 13.5.sp, lineHeight = 21.sp)
            }
        }
    }
}
