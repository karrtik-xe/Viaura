package com.example.ui.screens


import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.GlassSegment
import com.example.ui.components.GroupedGlassColumn
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.StyledIcon
import com.example.ui.components.liquidGlassOr
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.util.MkvAttachmentInfo
import com.example.util.MkvChapterInfo
import com.example.util.MkvContainerMetadata
import com.example.util.MkvManagerEngine
import com.example.util.MkvTrackInfo
import com.example.util.MkvTrackType
import java.io.File
import java.util.Locale

@Composable
internal fun OverviewCard(
    data: MediaInfoData,
    video: VideoItem,
    bitmap: android.graphics.Bitmap?,
    searchQuery: String,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color,
    onCopy: (String) -> Unit,
    onExtractThumbnail: (() -> Unit)? = null,
    onlineStreamUrl: String? = null
) {
    val meta = data.metadata
    val all = data.tracks
    val videos = all.filter { it.trackType == MkvTrackType.VIDEO }
    val audios = all.filter { it.trackType == MkvTrackType.AUDIO }
    val subs = all.filter { it.trackType == MkvTrackType.SUBTITLE }
    val duration = meta.durationMs
    val overallBitrate = if (duration > 0) (meta.fileSizeBytes * 8_000L / duration) else 0L
    val videoCodecs = videos.map { it.displayCodec }.distinct().joinToString(", ")
    val audioCodecs = audios.map { it.displayCodec }.distinct().joinToString(", ")
    val subFormats = subs.map { subtitleFormatLabel(it) }.distinct().joinToString(", ")
    val languages = all.map { trackLanguageLabel(it.language) }.filter { it.isNotBlank() }.distinct().joinToString(", ")
    val resolution = videos.firstOrNull()?.displayResolution.orEmpty()
    val fps = videos.firstOrNull()?.frameRate ?: 0f
    val hdr = videos.firstOrNull()?.hdrFormat.orEmpty()
    val ext = meta.fileName.substringAfterLast('.', "").uppercase(Locale.ROOT)

    // Only facts that really exist are listed: empty / unknown values are never shown.
    val generalRows = listOf(
        "File Name" to meta.fileName,
        "Title" to meta.title,
        "Format" to meta.containerFormat.ifBlank {
            when (ext) {
                "MKV", "WEBM", "MKA" -> "Matroska"
                "MP4", "M4V" -> "MPEG-4"
                "MOV" -> "QuickTime"
                "3GP", "3G2" -> "3GPP"
                "TS", "M2TS", "MTS" -> "MPEG-TS"
                "AVI" -> "AVI"
                "FLV" -> "Flash Video"
                "WMV", "ASF" -> "Windows Media"
                "OGV", "OGG" -> "Ogg"
                else -> ext
            }
        },
        "Format Version" to meta.formattedFormatVersion,
        "File Size" to if (meta.fileSizeBytes > 0) formatBytes(meta.fileSizeBytes) else "",
        "Duration" to if (meta.durationMs > 0) formatMs(meta.durationMs) else "",
        "Overall Bitrate" to formatBitrate(overallBitrate),
        "Frame Rate" to if (fps > 0) "${"%.3f".format(Locale.US, fps)} FPS" else "",
        "Encoded Date" to meta.dateUtc,
        "Writing Application" to meta.writingApp,
        "Writing Library" to meta.muxingApp
    )

    val summaryRows = listOf(
        "Video Tracks" to videos.size.toString(),
        "Audio Tracks" to audios.size.toString(),
        "Subtitle Tracks" to subs.size.toString(),
        "Chapters" to data.chapters.size.toString(),
        "Attachments" to data.attachments.size.toString()
    ).filter { it.second != "0" } + listOf("Languages" to languages)

    val streamRows = listOf(
        "Resolution" to resolution,
        "Frame Rate" to if (fps > 0) "${"%.3f".format(Locale.US, fps)} FPS" else "",
        "HDR / SDR" to hdr,
        "Video Codec(s)" to videoCodecs,
        "Audio Codec(s)" to audioCodecs,
        "Subtitle Format(s)" to subFormats
    ).filter { it.second.isNotBlank() }

    val q = searchQuery.trim().lowercase(Locale.ROOT)
    // Quality badges + one detail line: every value comes from the file's own tracks (nothing is guessed).
    val qualityBadges = buildVideoQualityBadges(all, meta.fileName)
    val qualityDetailLine = buildVideoDetailLine(all)
    val filterRows = { list: List<Pair<String, String>> ->
        if (q.isBlank()) list else list.filter {
            it.first.lowercase(Locale.ROOT).contains(q) || it.second.lowercase(Locale.ROOT).contains(q)
        }
    }

    val filteredGeneral = filterRows(generalRows.filter { it.second.isNotBlank() })
    val filteredSummary = filterRows(summaryRows.filter { it.second.isNotBlank() })
    val filteredStream = filterRows(streamRows)

    if (!LocalMaterial3Expressive.current) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (filteredGeneral.isNotEmpty() || (q.isBlank() && bitmap != null)) {
                InfoCard(
                    title = "General Information",
                    icon = Icons.Outlined.Description,
                    trailingContent = {
                        ActionRow(
                            onCopy = { onCopy(buildInformationText(data, MediaInfoSection.OVERVIEW, video)) },
                            onShare = null,
                            isDark = isDark
                        )
                    },
                    isDark = isDark, border = border, surface = surface
                ) {
                    if (bitmap != null && q.isBlank()) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Video thumbnail",
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio((bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(1.2f, 2.4f))
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High
                        )
                        if (onExtractThumbnail != null) {
                            Spacer(Modifier.height(10.dp))
                            ExtractButton(text = "Extract Thumbnail", onClick = onExtractThumbnail)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (q.isBlank() && qualityBadges.isNotEmpty()) {
                        MediaQualityBadgesPanel(qualityBadges, qualityDetailLine)
                        Spacer(Modifier.height(10.dp))
                    }
                    if (filteredGeneral.isNotEmpty()) {
                        InfoTileGrid(filteredGeneral, isDark = isDark, primary = primary, secondary = secondary, border = border)
                    }
                    if (!onlineStreamUrl.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        OnlineStreamLinkRow(
                            streamUrl = onlineStreamUrl,
                            isDark = isDark,
                            primary = primary,
                            secondary = secondary,
                            border = border,
                            onCopy = onCopy
                        )
                    }
                }
            }

            if (filteredSummary.isNotEmpty()) {
                InfoCard(
                    title = "Track Summary",
                    icon = Icons.Outlined.DashboardCustomize,
                    badgeText = "${all.size} Tracks",
                    badgeColor = AccentSkyBlue,
                    isDark = isDark, border = border, surface = surface
                ) {
                    InfoTileGrid(filteredSummary, isDark = isDark, primary = primary, secondary = secondary, border = border)
                }
            }

            if (filteredStream.isNotEmpty()) {
                InfoCard(
                    title = "Display & Codec Details",
                    icon = Icons.Outlined.VideoFile,
                    badgeText = resolution.takeIf { it.isNotBlank() },
                    badgeColor = AccentPink,
                    isDark = isDark, border = border, surface = surface
                ) {
                    InfoTileGrid(filteredStream, isDark = isDark, primary = primary, secondary = secondary, border = border)
                }
            }

            if (filteredGeneral.isEmpty() && filteredSummary.isEmpty() && filteredStream.isEmpty()) {
                EmptyInfo("No overview properties matching \"$searchQuery\".", primary, secondary, surface, border)
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (bitmap != null && q.isBlank()) {
            GlassSectionCard(
                isDark = isDark,
                offFill = surface,
                offBorderColor = border,
                contentPadding = PaddingValues(10.dp)
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Video thumbnail",
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio((bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(1.2f, 2.4f))
                        .clip(RoundedCornerShape(18.dp)),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High
                )
                if (onExtractThumbnail != null) {
                    Spacer(Modifier.height(10.dp))
                    ExtractButton(text = "Extract Thumbnail", onClick = onExtractThumbnail)
                }
            }
        }

        if (q.isBlank() && qualityBadges.isNotEmpty()) {
            MediaQualityBadgesPanel(qualityBadges, qualityDetailLine)
        }

        if (filteredGeneral.isNotEmpty()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        ExpressiveSectionHeader(title = "General Information", isDark = isDark)
                    }
                    Box(modifier = Modifier.padding(bottom = 8.dp)) {
                        SmallAction("Copy", Icons.Outlined.ContentCopy, AccentSkyBlue) {
                            onCopy(buildInformationText(data, MediaInfoSection.OVERVIEW, video))
                        }
                    }
                }
                OverviewGroupedRows(
                    rows = filteredGeneral,
                    isDark = isDark,
                    primary = primary,
                    secondary = secondary,
                    surface = surface,
                    border = border
                )
                if (!onlineStreamUrl.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    OnlineStreamLinkRow(
                        streamUrl = onlineStreamUrl,
                        isDark = isDark,
                        primary = primary,
                        secondary = secondary,
                        border = border,
                        onCopy = onCopy
                    )
                }
            }
        }

        if (filteredSummary.isNotEmpty()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        ExpressiveSectionHeader(title = "Track Summary", isDark = isDark)
                    }
                    Box(modifier = Modifier.padding(bottom = 8.dp)) {
                        InfoBadge(text = "${all.size} Tracks", color = AccentSkyBlue)
                    }
                }
                OverviewGroupedRows(
                    rows = filteredSummary,
                    isDark = isDark,
                    primary = primary,
                    secondary = secondary,
                    surface = surface,
                    border = border
                )
            }
        }

        if (filteredStream.isNotEmpty()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        ExpressiveSectionHeader(title = "Display & Codec Details", isDark = isDark)
                    }
                    if (resolution.isNotBlank()) {
                        Box(modifier = Modifier.padding(bottom = 8.dp)) {
                            InfoBadge(text = resolution, color = AccentPink)
                        }
                    }
                }
                OverviewGroupedRows(
                    rows = filteredStream,
                    isDark = isDark,
                    primary = primary,
                    secondary = secondary,
                    surface = surface,
                    border = border
                )
            }
        }

        if (filteredGeneral.isEmpty() && filteredSummary.isEmpty() && filteredStream.isEmpty()) {
            EmptyInfo("No overview properties matching \"$searchQuery\".", primary, secondary, surface, border)
        }
    }
}

@Composable
private fun OverviewGroupedRows(
    rows: List<Pair<String, String>>,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color
) {
    val shown = rows.filter { it.second.isNotBlank() && it.second.trim() != "—" }
    if (shown.isEmpty()) return
    if (!LocalMaterial3Expressive.current) {
        val cardShape = RoundedCornerShape(14.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlassOr(cardShape, isDark, elevation = 3.dp, backdropBlur = false) {
                    shadow(2.dp, cardShape).clip(cardShape).background(surface).border(1.dp, border, cardShape)
                }
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            shown.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(label, color = secondary, fontSize = 12.sp, modifier = Modifier.width(140.dp))
                    Text(value, color = primary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
            }
        }
        return
    }
    GroupedGlassColumn(isDark = isDark) {
        shown.forEach { (label, value) ->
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
                        Text(
                            text = label,
                            color = secondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.width(126.dp)
                        )
                        Text(
                            text = value,
                            color = primary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OnlineStreamLinkRow(
    streamUrl: String,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    border: Color,
    onCopy: (String) -> Unit
) {
    if (streamUrl.isBlank()) return
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AccentSkyBlue.copy(alpha = if (isDark) 0.14f else 0.10f))
            .border(1.dp, AccentSkyBlue.copy(alpha = 0.35f), shape)
            .clickable { onCopy(streamUrl) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Direct Online Stream Link (Tap to copy)",
                color = AccentSkyBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = streamUrl,
                color = primary,
                fontSize = 11.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        StyledIcon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = "Copy link",
            tint = AccentSkyBlue,
            modifier = Modifier.size(18.dp)
        )
    }
}

internal fun trackLanguageLabel(raw: String): String {
    val code = raw.trim()
    val name = mapLanguageToSimpleName(code) ?: return ""
    val pretty = name.replaceFirstChar { it.uppercase(Locale.ROOT) }
    return if (pretty.equals(code, ignoreCase = true)) pretty else "$pretty ($code)"
}

/** The title written in the file; the parser's auto-made "Audio Track 2" style names are not real titles. */
internal fun realTrackTitle(track: MkvTrackInfo): String {
    val n = track.name.trim()
    if (n.isBlank()) return ""
    val auto = Regex("^${Regex.escape(track.trackType.displayName)} Track #?\\d+$", RegexOption.IGNORE_CASE)
    return if (auto.matches(n)) "" else n
}

internal fun trackFlags(track: MkvTrackInfo): String = listOfNotNull(
    "Default".takeIf { track.isDefault },
    "Forced".takeIf { track.isForced },
    "Original".takeIf { track.isOriginal },
    "Commentary".takeIf { track.isCommentary },
    "Descriptions".takeIf { track.isDescriptions },
    "Hearing Impaired".takeIf { track.isHearingImpaired },
    "Visual Impaired".takeIf { track.isVisualImpaired },
    "Disabled".takeIf { !track.isEnabled }
).joinToString(" • ")

internal fun subtitleFormatLabel(track: MkvTrackInfo): String {
    val c = track.codecId.uppercase(Locale.ROOT)
    return when {
        c.contains("ASS") || c.contains("SSA") -> "Advanced SubStation Alpha (.ass)"
        c.contains("UTF8") || c.contains("SRT") -> "SubRip Text (.srt)"
        c.contains("WEBVTT") || c.contains("VTT") -> "WebVTT (.vtt)"
        c.contains("PGS") || c.contains("HDMV") -> "HDMV PGS Bitmap (.sup)"
        c.contains("VOBSUB") -> "VobSub Bitmap (.sub)"
        else -> track.displayCodec
    }
}

internal fun videoExtension(track: MkvTrackInfo): String {
    val c = track.codecId.uppercase(Locale.ROOT)
    val name = track.codecName.uppercase(Locale.ROOT)
    return when {
        c.contains("AVC") || c.contains("H264") || name.contains("AVC") || name.contains("H.264") -> "h264"
        c.contains("HEVC") || c.contains("H265") || name.contains("HEVC") || name.contains("H.265") -> "hevc"
        c.contains("AV1") -> "av1"
        c.contains("VP9") -> "vp9"
        c.contains("VP8") -> "vp8"
        else -> "mkv"
    }
}

internal fun audioExtension(track: MkvTrackInfo): String {
    val c = track.codecId.uppercase(Locale.ROOT)
    val name = track.codecName.uppercase(Locale.ROOT)
    val display = track.displayCodec.uppercase(Locale.ROOT)
    val combined = "$c $name $display"
    return when {
        combined.contains("OPUS") -> "opus"
        combined.contains("AAC") || combined.contains("MP4A") || combined.contains("M4A") -> "m4a"
        combined.contains("EAC3") || combined.contains("EC-3") || combined.contains("DOLBY DIGITAL PLUS") -> "ac3"
        combined.contains("AC3") || combined.contains("AC-3") || combined.contains("DOLBY DIGITAL") -> "ac3"
        combined.contains("TRUEHD") -> "thd"
        combined.contains("MPEG/L3") || combined.contains("MP3") || combined.contains("MPEGLAYER3") -> "mp3"
        combined.contains("FLAC") -> "flac"
        combined.contains("VORBIS") || combined.contains("OGG") -> "ogg"
        combined.contains("DTS-HD") || combined.contains("DTSHD") -> "dtshd"
        combined.contains("DTS") -> "dts"
        combined.contains("ALAC") -> "m4a"
        combined.contains("PCM") || combined.contains("WAV") || combined.contains("RIFF") -> "wav"
        combined.contains("WMA") -> "wma"
        else -> "m4a"
    }
}

internal fun subtitleExtension(track: MkvTrackInfo): String {
    val c = track.codecId.uppercase(Locale.ROOT)
    val name = track.codecName.uppercase(Locale.ROOT)
    val display = track.displayCodec.uppercase(Locale.ROOT)
    val combined = "$c $name $display"
    return when {
        combined.contains("ASS") || combined.contains("SSA") || combined.contains("SUBSTATION") -> "ass"
        combined.contains("WEBVTT") || combined.contains("VTT") -> "vtt"
        combined.contains("PGS") || combined.contains("HDMV") -> "sup"
        combined.contains("VOBSUB") || combined.contains("DVD_SUB") -> "sub"
        combined.contains("TTML") || combined.contains("DFXP") -> "ttml"
        combined.contains("UTF8") || combined.contains("SRT") || combined.contains("SUBRIP") -> "srt"
        else -> "srt"
    }
}

internal fun channelLabel(channels: Int): String {
    return when (channels) {
        1 -> "1.0 (Mono)"
        2 -> "2.0 (Stereo)"
        6 -> "5.1 Surround (6 ch)"
        8 -> "7.1 Surround (8 ch)"
        else -> if (channels > 0) "$channels channels" else "—"
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$bytes B"
    }
}

internal fun formatMs(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSecs = ms / 1000
    val s = totalSecs % 60
    val m = (totalSecs / 60) % 60
    val h = totalSecs / 3600
    return if (h > 0) String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

internal fun formatBitrate(bps: Long): String {
    if (bps <= 0) return "—"
    val kbps = bps / 1000.0
    val mbps = kbps / 1000.0
    return if (mbps >= 1.0) String.format(Locale.US, "%.2f Mbps", mbps)
    else String.format(Locale.US, "%.0f kbps", kbps)
}

internal fun sanitizeFileComponent(name: String): String {
    val cleaned = name.replace(Regex("""[/\\:*?"<>|\u0000]"""), "_").trim()
    return cleaned.ifBlank { "media" }
}

private fun mapLanguageToSimpleName(langRaw: String): String? {
    val clean = langRaw.trim().lowercase(Locale.ROOT)
    if (clean.isBlank() || clean == "und" || clean == "unk" || clean == "unknown" || clean == "mis" || clean == "qaa") {
        return null
    }
    return when (clean) {
        "hi", "hin", "hindi" -> "hindi"
        "en", "eng", "english" -> "english"
        "ta", "tam", "tamil" -> "tamil"
        "te", "tel", "telugu" -> "telugu"
        "ml", "mal", "malayalam" -> "malayalam"
        "kn", "kan", "kannada" -> "kannada"
        "mr", "mar", "marathi" -> "marathi"
        "bn", "ben", "bengali", "bangla" -> "bengali"
        "gu", "guj", "gujarati" -> "gujarati"
        "pa", "pan", "punjabi" -> "punjabi"
        "ur", "urd", "urdu" -> "urdu"
        "bho", "bhojpuri" -> "bhojpuri"
        "or", "ori", "odia", "oriya" -> "odia"
        "as", "asm", "assamese" -> "assamese"
        "ne", "nep", "nepali" -> "nepali"
        "sa", "san", "sanskrit" -> "sanskrit"
        "si", "sin", "sinhala" -> "sinhala"
        "es", "spa", "spanish" -> "spanish"
        "fr", "fra", "fre", "french" -> "french"
        "de", "deu", "ger", "german" -> "german"
        "it", "ita", "italian" -> "italian"
        "pt", "por", "portuguese" -> "portuguese"
        "ru", "rus", "russian" -> "russian"
        "ja", "jpn", "japanese" -> "japanese"
        "ko", "kor", "korean" -> "korean"
        "zh", "zho", "chi", "chinese", "mandarin", "cantonese" -> "chinese"
        "ar", "ara", "arabic" -> "arabic"
        "tr", "tur", "turkish" -> "turkish"
        "th", "tha", "thai" -> "thai"
        "vi", "vie", "vietnamese" -> "vietnamese"
        "id", "ind", "indonesian" -> "indonesian"
        "ms", "msa", "may", "malay" -> "malay"
        "fa", "fas", "per", "persian", "farsi" -> "persian"
        "pl", "pol", "polish" -> "polish"
        "nl", "nld", "dut", "dutch" -> "dutch"
        "sv", "swe", "swedish" -> "swedish"
        "no", "nor", "norwegian" -> "norwegian"
        "da", "dan", "danish" -> "danish"
        "fi", "fin", "finnish" -> "finnish"
        "el", "ell", "gre", "greek" -> "greek"
        "he", "heb", "hebrew" -> "hebrew"
        "hu", "hun", "hungarian" -> "hungarian"
        "cs", "ces", "cze", "czech" -> "czech"
        "ro", "ron", "rum", "romanian" -> "romanian"
        "uk", "ukr", "ukrainian" -> "ukrainian"
        "tl", "tgl", "fil", "tagalog", "filipino" -> "filipino"
        else -> {
            try {
                val loc = Locale.forLanguageTag(clean)
                val display = loc.getDisplayLanguage(Locale.ENGLISH)
                if (!display.isNullOrBlank() && !display.equals(clean, ignoreCase = true)) {
                    display.lowercase(Locale.ROOT)
                } else {
                    val l2 = Locale(clean).getDisplayLanguage(Locale.ENGLISH)
                    if (!l2.isNullOrBlank() && !l2.equals(clean, ignoreCase = true)) {
                        l2.lowercase(Locale.ROOT)
                    } else if (clean.all { it.isLetter() }) {
                        clean
                    } else null
                }
            } catch (_: Throwable) {
                if (clean.all { it.isLetter() }) clean else null
            }
        }
    }
}

private fun detectLanguageFromTitle(title: String): String? {
    val lower = title.lowercase(Locale.ROOT)
    val keywords = listOf(
        "hindi", "english", "tamil", "telugu", "malayalam", "kannada",
        "marathi", "bengali", "gujarati", "punjabi", "urdu", "bhojpuri",
        "spanish", "french", "german", "italian", "portuguese", "russian",
        "japanese", "korean", "chinese", "arabic", "turkish", "thai",
        "vietnamese", "indonesian"
    )
    for (kw in keywords) {
        if (Regex("""\b$kw\b""").containsMatchIn(lower)) {
            return kw
        }
    }
    return null
}

internal fun resolveTrackLanguageName(track: MkvTrackInfo, defaultFallback: String): String {
    mapLanguageToSimpleName(track.language)?.let { return it }
    if (track.name.isNotBlank()) {
        mapLanguageToSimpleName(track.name)?.let { return it }
        detectLanguageFromTitle(track.name)?.let { return it }
    }
    return defaultFallback
}

internal fun buildTrackOutputFileName(
    videoDisplayName: String,
    track: MkvTrackInfo,
    allTracksOfType: List<MkvTrackInfo>,
    extension: String,
    defaultFallbackLang: String
): String {
    val baseVideoName = sanitizeFileComponent(videoDisplayName.substringBeforeLast('.', videoDisplayName))
    val lang = resolveTrackLanguageName(track, defaultFallbackLang)

    val trackIndex = allTracksOfType.indexOfFirst { it.id == track.id && it.trackNumber == track.trackNumber }
        .takeIf { it >= 0 } ?: allTracksOfType.indexOf(track)

    val precedingSameLangCount = if (trackIndex >= 0) {
        allTracksOfType.take(trackIndex).count {
            resolveTrackLanguageName(it, defaultFallbackLang) == lang
        }
    } else 0

    val langWithNumber = if (precedingSameLangCount == 0) lang else "$lang${precedingSameLangCount + 1}"
    return "$baseVideoName-$langWithNumber.$extension"
}

fun getUniqueDestinationFile(targetDir: File, proposedFileName: String): File {
    val initialFile = File(targetDir, proposedFileName)
    if (!initialFile.exists()) {
        return initialFile
    }

    val ext = proposedFileName.substringAfterLast('.', "")
    val dotExt = if (ext.isNotEmpty()) ".$ext" else ""
    val nameWithoutExt = if (ext.isNotEmpty()) proposedFileName.substringBeforeLast('.') else proposedFileName

    val match = Regex("""^(.*)-([a-zA-Z]+)(\d*)$""").matchEntire(nameWithoutExt)
    if (match != null) {
        val prefix = match.groupValues[1]
        val lang = match.groupValues[2]
        val numStr = match.groupValues[3]
        val startNum = numStr.toIntOrNull() ?: 1
        var counter = if (startNum <= 1) 2 else startNum + 1
        while (true) {
            val candidateFile = File(targetDir, "$prefix-$lang$counter$dotExt")
            if (!candidateFile.exists()) {
                return candidateFile
            }
            counter++
        }
    } else {
        var counter = 2
        while (true) {
            val candidateFile = File(targetDir, "${nameWithoutExt}_$counter$dotExt")
            if (!candidateFile.exists()) {
                return candidateFile
            }
            counter++
        }
    }
}

internal fun buildInformationText(data: MediaInfoData?, active: MediaInfoSection, video: VideoItem, lyricsText: String = ""): String {
    if (data == null) return "Media: ${video.displayName}"
    val meta = data.metadata
    val builder = StringBuilder()
    when (active) {
        MediaInfoSection.OVERVIEW -> {
            builder.appendLine("=== MEDIA INFORMATION (OVERVIEW) ===")
            builder.appendLine("File Name: ${meta.fileName}")
            builder.appendLine("File Size: ${formatBytes(meta.fileSizeBytes)}")
            builder.appendLine("Duration: ${formatMs(meta.durationMs)}")
            builder.appendLine("Video Tracks: ${data.tracks.count { it.trackType == MkvTrackType.VIDEO }}")
            builder.appendLine("Audio Tracks: ${data.tracks.count { it.trackType == MkvTrackType.AUDIO }}")
            builder.appendLine("Subtitle Tracks: ${data.tracks.count { it.trackType == MkvTrackType.SUBTITLE }}")
            builder.appendLine("Chapters: ${data.chapters.size}")
            builder.appendLine("Attachments: ${data.attachments.size}")
        }
        MediaInfoSection.VIDEO -> {
            builder.appendLine("=== VIDEO TRACKS ===")
            data.tracks.filter { it.trackType == MkvTrackType.VIDEO }.forEach {
                builder.appendLine("Track #${it.trackNumber}: ${it.name} | Codec: ${it.displayCodec} | Resolution: ${it.displayResolution} | FPS: ${it.frameRate} | Lang: ${it.language}")
            }
        }
        MediaInfoSection.AUDIO -> {
            builder.appendLine("=== AUDIO TRACKS ===")
            data.tracks.filter { it.trackType == MkvTrackType.AUDIO }.forEach {
                builder.appendLine("Track #${it.trackNumber}: ${it.name} | Codec: ${it.displayCodec} | Channels: ${channelLabel(it.channels)} | Rate: ${it.sampleRate} Hz | Lang: ${it.language}")
            }
        }
        MediaInfoSection.SUBTITLE -> {
            builder.appendLine("=== SUBTITLE TRACKS ===")
            data.tracks.filter { it.trackType == MkvTrackType.SUBTITLE }.forEach {
                builder.appendLine("Track #${it.trackNumber}: ${it.name} | Format: ${subtitleFormatLabel(it)} | Lang: ${it.language} | Default: ${it.isDefault}")
            }
        }
        MediaInfoSection.CHAPTERS -> {
            builder.appendLine(buildChapterText(data.chapters, "ogm"))
        }
        MediaInfoSection.LYRICS -> {
            if (lyricsText.isNotBlank()) builder.appendLine(lyricsText) else builder.appendLine("No lyrics found.")
        }
        MediaInfoSection.ATTACHMENTS -> {
            builder.appendLine("=== ATTACHMENTS ===")
            data.attachments.forEach {
                builder.appendLine("${it.fileName} (${it.formattedSize}) - ${it.mimeType}")
            }
        }
    }
    return builder.toString()
}

internal fun buildChapterText(chapters: List<MkvChapterInfo>, format: String): String {
    val sb = StringBuilder()
    if (format == "xml") {
        sb.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        sb.appendLine("<Chapters>")
        sb.appendLine("  <EditionEntry>")
        chapters.forEachIndexed { index, ch ->
            sb.appendLine("    <ChapterAtom>")
            sb.appendLine("      <ChapterTimeStart>${ch.formattedStartTime}.000</ChapterTimeStart>")
            if (ch.endTimeMs > 0) sb.appendLine("      <ChapterTimeEnd>${ch.formattedEndTime}.000</ChapterTimeEnd>")
            sb.appendLine("      <ChapterDisplay>")
            sb.appendLine("        <ChapterString>${ch.title}</ChapterString>")
            sb.appendLine("        <ChapterLanguage>${ch.language.ifBlank { "eng" }}</ChapterLanguage>")
            sb.appendLine("      </ChapterDisplay>")
            sb.appendLine("    </ChapterAtom>")
        }
        sb.appendLine("  </EditionEntry>")
        sb.appendLine("</Chapters>")
    } else {
        chapters.forEachIndexed { index, ch ->
            val num = String.format(Locale.US, "%02d", index + 1)
            sb.appendLine("CHAPTER${num}=${ch.formattedStartTime}.000")
            sb.appendLine("CHAPTER${num}NAME=${ch.title}")
        }
    }
    return sb.toString()
}
