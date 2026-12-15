package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.StyledIcon
import com.example.util.MkvTrackInfo
import com.example.util.MkvTrackType
import java.util.Locale

// ---------------------------------------------------------------------------------------------------------------
// Quality badges (resolution / codec / bit depth / HDR / audio / subtitle formats).
// Every badge is derived from what the file's own tracks report. Nothing is guessed: an unknown value gets no badge.
// ---------------------------------------------------------------------------------------------------------------

internal enum class QualityBadgeKind { SOURCE, RESOLUTION, VIDEO_CODEC, BIT_DEPTH, HDR, AUDIO, SUBTITLE, PLAIN }

/** Small icon that stands in front of a badge. */
internal enum class BadgeGlyph { NONE, GLOBE, DISC, TV, DOLBY, DTS, NOTE, SPEED, HEARING }

internal data class QualityBadge(
    val kind: QualityBadgeKind,
    val primary: String,
    val secondary: String = "",
    val accent: Color = Color.Unspecified,
    val glyph: BadgeGlyph = BadgeGlyph.NONE
)

private val BadgeGold = Color(0xFFFFC857)
private val BadgeGoldDeep = Color(0xFFC9A227)
private val BadgeCyan = Color(0xFF4DD0E1)
private val BadgeSource = Color(0xFF4FC3F7)
private val BadgeHdr = Color(0xFFFF8A65)
private val BadgePanel = Color(0xFF2A1A1D)
private val BadgeText = Color(0xFFF2F2F2)
private val SubtitleAccents = listOf(
    Color(0xFFFF8FB8), Color(0xFF7CC4FF), Color(0xFF8DE0B5), Color(0xFFC3A6FF), Color(0xFFFFB27C)
)

/**
 * "1080p" / "4K" ... from the real pixel size. A file keeps its class when it is letterboxed (1920x800 is still a
 * 1080-class picture), but a size that matches no standard class is reported as it is ("540p", "562p").
 */
internal fun resolutionClassLabel(width: Int, height: Int): String {
    if (width <= 0 || height <= 0) return ""
    val short = minOf(width, height)
    val long = maxOf(width, height)
    return when {
        short == 4320 -> "8K"
        short == 2160 -> "4K"
        short == 1440 -> "1440p"
        short == 1080 -> "1080p"
        short == 720 -> "720p"
        short == 576 -> "576p"
        short == 480 -> "480p"
        short == 360 -> "360p"
        short == 240 -> "240p"
        short == 144 -> "144p"
        long >= 7600 -> "8K"
        long >= 3600 -> "4K"
        long >= 2500 -> "1440p"
        long >= 1850 -> "1080p"
        long >= 1250 -> "720p"
        else -> "${short}p"
    }
}

internal fun channelLayoutLabel(channels: Int): String = when (channels) {
    1 -> "1.0"
    2 -> "2.0"
    3 -> "3.0"
    4 -> "4.0"
    5 -> "5.0"
    6 -> "5.1"
    7 -> "6.1"
    8 -> "7.1"
    else -> if (channels > 0) "$channels.0" else ""
}

/** "Mono" / "Stereo" / "5.1" ... as shown in the audio badges. */
internal fun channelBadgeLabel(channels: Int): String = when (channels) {
    1 -> "Mono"
    2 -> "Stereo"
    else -> channelLayoutLabel(channels)
}

private fun trackMentions(track: MkvTrackInfo, word: String): Boolean =
    track.codecName.contains(word, ignoreCase = true) ||
        track.name.contains(word, ignoreCase = true) ||
        track.codecId.contains(word, ignoreCase = true)

/** Dolby Atmos is carried inside E-AC-3 (JOC) or TrueHD; it is only reported when the track itself says so. */
internal fun isAtmosTrack(track: MkvTrackInfo): Boolean = trackMentions(track, "atmos") ||
    (track.codecId.uppercase(Locale.ROOT).contains("EAC3") && track.codecName.contains("JOC", ignoreCase = true))

/** One audio track as a badge: Dolby / DTS logo or note icon + format, then the speaker icon + channel layout. */
internal fun audioBadgeForTrack(track: MkvTrackInfo): QualityBadge? {
    val id = track.codecId.uppercase(Locale.ROOT)
    val short = audioCodecShortName(track)
    if (short.isBlank()) return null
    val layout = channelBadgeLabel(track.channels)
    return when {
        isAtmosTrack(track) -> QualityBadge(QualityBadgeKind.AUDIO, "Atmos", layout, glyph = BadgeGlyph.DOLBY)
        id.contains("EAC3") -> QualityBadge(QualityBadgeKind.AUDIO, "Digital+", layout, glyph = BadgeGlyph.DOLBY)
        id.contains("AC3") -> QualityBadge(QualityBadgeKind.AUDIO, "Digital", layout, glyph = BadgeGlyph.DOLBY)
        id.contains("TRUEHD") -> QualityBadge(QualityBadgeKind.AUDIO, "TrueHD", layout, glyph = BadgeGlyph.DOLBY)
        id.contains("DTS") -> QualityBadge(QualityBadgeKind.AUDIO, if (trackMentions(track, "dts:x") || trackMentions(track, "dts-x")) "DTS:X" else short, layout, glyph = BadgeGlyph.DTS)
        else -> QualityBadge(QualityBadgeKind.AUDIO, short, layout, glyph = BadgeGlyph.NOTE)
    }
}

/** "Dolby Atmos", "Dolby Digital Plus", "DTS-HD" ... for the audio details (empty when the format has no special name). */
internal fun audioMarketingName(track: MkvTrackInfo): String {
    val id = track.codecId.uppercase(Locale.ROOT)
    return when {
        isAtmosTrack(track) -> if (id.contains("TRUEHD")) "Dolby TrueHD with Dolby Atmos" else "Dolby Digital Plus with Dolby Atmos"
        id.contains("EAC3") -> "Dolby Digital Plus"
        id.contains("AC3") -> "Dolby Digital"
        id.contains("TRUEHD") -> "Dolby TrueHD"
        id.contains("DTS") -> audioCodecShortName(track).let { if (it == "DTS") "DTS" else "DTS-HD Master Audio" }
        else -> ""
    }
}

/**
 * Where the file comes from (WEB-DL, WEBRip, BluRay, REMUX, HDTV, DVD ...). This is not stored in the stream, so it is read from
 * the file name; a name without such a tag gives no badge.
 */
internal fun releaseSourceBadge(fileName: String): QualityBadge? {
    if (fileName.isBlank()) return null
    val n = fileName.lowercase(Locale.ROOT)
    fun has(pattern: String) = Regex("(^|[^a-z0-9])($pattern)([^a-z0-9]|$)").containsMatchIn(n)
    return when {
        has("web[-. _]?dl") -> QualityBadge(QualityBadgeKind.SOURCE, "WEB-DL", glyph = BadgeGlyph.GLOBE)
        has("web[-. _]?rip") -> QualityBadge(QualityBadgeKind.SOURCE, "WEBRip", glyph = BadgeGlyph.GLOBE)
        has("remux") -> QualityBadge(QualityBadgeKind.SOURCE, "REMUX", glyph = BadgeGlyph.DISC)
        has("blu[-. _]?ray|bd[-. _]?rip|br[-. _]?rip|bdrip") -> QualityBadge(QualityBadgeKind.SOURCE, "BluRay", glyph = BadgeGlyph.DISC)
        has("hd[-. _]?tv|pdtv|tvrip") -> QualityBadge(QualityBadgeKind.SOURCE, "HDTV", glyph = BadgeGlyph.TV)
        has("dvd[-. _]?rip|dvd") -> QualityBadge(QualityBadgeKind.SOURCE, "DVD", glyph = BadgeGlyph.DISC)
        has("hd[-. _]?rip") -> QualityBadge(QualityBadgeKind.SOURCE, "HDRip", glyph = BadgeGlyph.DISC)
        else -> null
    }
}

private fun videoCodecBadgeText(track: MkvTrackInfo): Pair<String, String> {
    val id = track.codecId.uppercase(Locale.ROOT)
    val name = track.codecName
    return when {
        id.contains("HEVC") || id.contains("H265") -> "H.265" to "HEVC"
        id.contains("AVC") || id.contains("H264") -> "H.264" to "AVC"
        id.contains("AV1") -> "AV1" to ""
        id.contains("VP9") -> "VP9" to ""
        id.contains("VP8") -> "VP8" to ""
        id.contains("MPEG4/ISO/ASP") -> "MPEG-4" to ""
        id.contains("MPEG2") -> "MPEG-2" to ""
        id.contains("DOVI") -> "Dolby Vision" to ""
        name.isNotBlank() -> name to ""
        else -> track.displayCodec to ""
    }
}

internal fun audioCodecShortName(track: MkvTrackInfo): String {
    val id = track.codecId.uppercase(Locale.ROOT)
    val name = track.codecName
    return when {
        id.contains("OPUS") -> "Opus"
        id.contains("AAC") -> "AAC"
        id.contains("EAC3") -> if (name.contains("Atmos", true)) "E-AC-3 Atmos" else "E-AC-3"
        id.contains("AC3") -> "AC-3"
        id.contains("TRUEHD") -> "TrueHD"
        id.contains("DTS") -> if (name.contains("HD", true) || name.contains("MA", true)) "DTS-HD" else "DTS"
        id.contains("FLAC") -> "FLAC"
        id.contains("VORBIS") -> "Vorbis"
        id.contains("MPEG/L3") -> "MP3"
        id.contains("MPEG/L2") -> "MP2"
        id.contains("ALAC") -> "ALAC"
        id.contains("PCM") -> "PCM"
        id.contains("AMR") -> "AMR"
        name.isNotBlank() -> name
        else -> track.displayCodec
    }
}

internal fun subtitleBadgeName(track: MkvTrackInfo): String {
    val id = track.codecId.uppercase(Locale.ROOT)
    return when {
        id.contains("ASS") -> "ASS"
        id.contains("SSA") -> "SSA"
        id.contains("UTF8") || id.contains("SRT") -> "SRT"
        id.contains("WEBVTT") || id.contains("VTT") -> "VTT"
        id.contains("PGS") || id.contains("HDMV") -> "SUP"
        id.contains("VOBSUB") -> "VOBSUB"
        id.contains("DVBSUB") -> "DVB"
        id.contains("TX3G") -> "TX3G"
        id.contains("TTML") -> "TTML"
        id.contains("CEA") -> "CC"
        else -> subtitleFormatLabel(track).uppercase(Locale.ROOT)
    }
}

/**
 * Badges for a video file, in the order: source (from the file name), resolution, video codec, bit depth, HDR, frame rate, audio tracks,
 * subtitle formats (+ hearing impaired / forced / multi audio / multi subtitle shortcuts). Everything but the source comes from the
 * file's own tracks.
 */
internal fun buildVideoQualityBadges(tracks: List<MkvTrackInfo>, fileName: String = ""): List<QualityBadge> {
    val out = ArrayList<QualityBadge>()
    releaseSourceBadge(fileName)?.let { out += it }
    val video = tracks.firstOrNull { it.trackType == MkvTrackType.VIDEO }
    if (video != null) {
        val res = resolutionClassLabel(video.pixelWidth, video.pixelHeight)
        if (res.isNotBlank()) out += QualityBadge(QualityBadgeKind.RESOLUTION, res)
        val (codec, tag) = videoCodecBadgeText(video)
        if (codec.isNotBlank()) out += QualityBadge(QualityBadgeKind.VIDEO_CODEC, codec, tag)
        if (video.bitDepth > 0) out += QualityBadge(QualityBadgeKind.BIT_DEPTH, video.bitDepth.toString(), "BIT")
        val hdr = video.hdrFormat.trim()
        if (hdr.isNotBlank() && !hdr.equals("SDR", true)) out += QualityBadge(QualityBadgeKind.HDR, hdr)
        if (video.frameRate > 0f) {
            val fps = String.format(Locale.US, "%.3f", video.frameRate).trimEnd('0').trimEnd('.')
            out += QualityBadge(QualityBadgeKind.PLAIN, "$fps FPS", glyph = BadgeGlyph.SPEED)
        }
    }
    val audioTracks = tracks.filter { it.trackType == MkvTrackType.AUDIO }
    val audioBadges = audioTracks.mapNotNull { audioBadgeForTrack(it) }.distinctBy { it.primary to it.secondary }
    audioBadges.take(6).forEach { out += it }
    if (audioBadges.size > 6) out += QualityBadge(QualityBadgeKind.PLAIN, "+${audioBadges.size - 6}")
    if (audioTracks.size >= 3) out += QualityBadge(QualityBadgeKind.PLAIN, "MULTI AUDIO")
    else if (audioTracks.size == 2) out += QualityBadge(QualityBadgeKind.PLAIN, "DUAL AUDIO")
    val subTracks = tracks.filter { it.trackType == MkvTrackType.SUBTITLE }
    val subs = subTracks.map { subtitleBadgeName(it) }.filter { it.isNotBlank() }.distinct()
    subs.take(6).forEachIndexed { i, name ->
        out += QualityBadge(QualityBadgeKind.SUBTITLE, name, accent = SubtitleAccents[i % SubtitleAccents.size])
    }
    if (subTracks.any { it.isHearingImpaired }) {
        out += QualityBadge(QualityBadgeKind.PLAIN, "", accent = BadgeText, glyph = BadgeGlyph.HEARING)
    }
    if (subTracks.any { it.isForced }) out += QualityBadge(QualityBadgeKind.PLAIN, "FORCED")
    if (subTracks.size >= 3) out += QualityBadge(QualityBadgeKind.PLAIN, "${subTracks.size} SUBS")
    return out
}

/** One real line of detail under the badges: exact size, aspect ratio, frame rate, profile / level, chroma. */
internal fun buildVideoDetailLine(tracks: List<MkvTrackInfo>): String {
    val v = tracks.firstOrNull { it.trackType == MkvTrackType.VIDEO } ?: return ""
    val parts = ArrayList<String>()
    if (v.pixelWidth > 0 && v.pixelHeight > 0) parts += "${v.pixelWidth}×${v.pixelHeight}"
    if (v.aspectRatio.isNotBlank()) parts += v.aspectRatio
    if (v.frameRate > 0f) {
        parts += String.format(Locale.US, "%.3f", v.frameRate).trimEnd('0').trimEnd('.') + " FPS"
    }
    val profile = buildString {
        append(v.formatProfile)
        if (v.formatLevel.isNotBlank()) {
            if (isNotEmpty()) append("@")
            append("L").append(v.formatLevel)
        }
        if (v.formatTier.isNotBlank() && isNotEmpty()) append(" (").append(v.formatTier).append(" tier)")
    }
    if (profile.isNotBlank()) parts += profile
    if (v.chromaSubsampling.isNotBlank()) parts += v.chromaSubsampling
    if (v.colorSpace.isNotBlank()) parts += v.colorSpace
    return parts.joinToString(" • ")
}

/**
 * All badges in ONE line. The line slides sideways on its own (to the end and back, again and again) and can also be dragged by
 * hand; the slide pauses while a finger is on it and starts again a moment after it lifts.
 */
@Composable
internal fun MediaQualityBadgesPanel(
    badges: List<QualityBadge>,
    detailLine: String,
    modifier: Modifier = Modifier
) {
    if (badges.isEmpty()) return
    val shape = RoundedCornerShape(22.dp)
    val scrollState = rememberScrollState()
    var touching by remember { mutableStateOf(false) }
    LaunchedEffect(scrollState.maxValue, touching, badges.size) {
        if (touching || scrollState.maxValue <= 0) return@LaunchedEffect
        delay(1200L)
        while (true) {
            val distance = scrollState.maxValue - scrollState.value
            if (distance > 0) {
                scrollState.animateScrollTo(scrollState.maxValue, tween((distance * 14).coerceIn(600, 9000), easing = LinearEasing))
            }
            delay(1000L)
            val back = scrollState.value
            if (back > 0) {
                scrollState.animateScrollTo(0, tween((back * 14).coerceIn(600, 9000), easing = LinearEasing))
            }
            delay(1000L)
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(BadgePanel)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            touching = event.changes.any { it.pressed }
                        }
                    }
                }
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            badges.forEach { badge ->
                Box(Modifier.height(44.dp), contentAlignment = Alignment.CenterStart) {
                    QualityBadgeView(badge)
                }
            }
        }
        if (detailLine.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = detailLine,
                color = BadgeText.copy(alpha = 0.62f),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            )
        }
    }
}

private fun glyphVector(glyph: BadgeGlyph): ImageVector? = when (glyph) {
    BadgeGlyph.GLOBE -> Icons.Outlined.Language
    BadgeGlyph.DISC -> Icons.Outlined.Album
    BadgeGlyph.TV -> Icons.Outlined.Tv
    BadgeGlyph.NOTE -> Icons.Outlined.MusicNote
    BadgeGlyph.SPEED -> Icons.Outlined.Speed
    BadgeGlyph.HEARING -> Icons.Outlined.Hearing
    else -> null
}

/** The double-D Dolby mark, drawn (a flipped D beside a D). */
@Composable
private fun DolbyMark(color: Color, width: Dp = 32.dp, height: Dp = 22.dp) {
    Canvas(Modifier.size(width, height)) {
        val h = size.height
        val dw = size.width * 0.47f
        fun dShape(x0: Float): Path = Path().apply {
            moveTo(x0, 0f)
            lineTo(x0 + dw - h / 2f, 0f)
            arcTo(Rect(x0 + dw - h, 0f, x0 + dw, h), -90f, 180f, false)
            lineTo(x0, h)
            close()
        }
        withTransform({ scale(-1f, 1f, pivot = Offset(dw / 2f, 0f)) }) { drawPath(dShape(0f), color) }
        drawPath(dShape(size.width - dw), color)
    }
}

@Composable
private fun QualityBadgeView(badge: QualityBadge) {
    when (badge.kind) {
        QualityBadgeKind.SOURCE -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                glyphVector(badge.glyph)?.let {
                    StyledIcon(imageVector = it, contentDescription = null, tint = BadgeSource, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(7.dp))
                }
                Text(badge.primary, color = BadgeSource, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
        QualityBadgeKind.RESOLUTION -> {
            val shape = RoundedCornerShape(10.dp)
            Box(
                Modifier
                    .border(2.dp, BadgeGold, shape)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(badge.primary, color = BadgeGold, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
        QualityBadgeKind.VIDEO_CODEC -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(badge.primary, color = BadgeText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                if (badge.secondary.isNotBlank()) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(BadgeGoldDeep)
                            .padding(horizontal = 6.dp, vertical = 0.5.dp)
                    ) {
                        Text(badge.secondary, color = Color(0xFF1E1A10), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
            }
        }
        QualityBadgeKind.BIT_DEPTH -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(badge.primary, color = BadgeGold, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .width(2.dp)
                        .height(28.dp)
                        .background(BadgeGoldDeep)
                )
                Spacer(Modifier.width(8.dp))
                Text(badge.secondary, color = BadgeGold, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
        QualityBadgeKind.HDR -> {
            val shape = RoundedCornerShape(8.dp)
            Box(
                Modifier
                    .border(1.5.dp, BadgeHdr, shape)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(badge.primary, color = BadgeHdr, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
        QualityBadgeKind.AUDIO -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (badge.glyph) {
                    BadgeGlyph.DOLBY -> { DolbyMark(BadgeText); Spacer(Modifier.width(7.dp)) }
                    else -> glyphVector(badge.glyph)?.let {
                        StyledIcon(imageVector = it, contentDescription = null, tint = BadgeText, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(5.dp))
                    }
                }
                Text(
                    badge.primary,
                    color = BadgeText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic,
                    maxLines = 1
                )
                if (badge.secondary.isNotBlank()) {
                    Spacer(Modifier.width(9.dp))
                    StyledIcon(imageVector = Icons.Outlined.VolumeUp, contentDescription = null, tint = BadgeCyan, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(badge.secondary, color = BadgeCyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        QualityBadgeKind.SUBTITLE -> {
            val tint = if (badge.accent == Color.Unspecified) SubtitleAccents[0] else badge.accent
            // only the subtitle icon (no ring / frame around it)
            Row(verticalAlignment = Alignment.CenterVertically) {
                StyledIcon(
                    imageVector = Icons.Outlined.Subtitles,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(badge.primary, color = tint, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
        QualityBadgeKind.PLAIN -> {
            val tint = if (badge.accent == Color.Unspecified) BadgeText.copy(alpha = 0.78f) else badge.accent
            Row(verticalAlignment = Alignment.CenterVertically) {
                glyphVector(badge.glyph)?.let {
                    StyledIcon(imageVector = it, contentDescription = null, tint = tint, modifier = Modifier.size(if (badge.primary.isBlank()) 28.dp else 20.dp))
                    if (badge.primary.isNotBlank()) Spacer(Modifier.width(5.dp))
                }
                if (badge.primary.isNotBlank()) {
                    Text(badge.primary, color = tint, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}
