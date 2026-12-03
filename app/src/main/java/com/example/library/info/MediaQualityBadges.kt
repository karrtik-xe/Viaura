package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Subtitles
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

internal enum class QualityBadgeKind { RESOLUTION, VIDEO_CODEC, BIT_DEPTH, HDR, AUDIO, SUBTITLE, PLAIN }

internal data class QualityBadge(
    val kind: QualityBadgeKind,
    val primary: String,
    val secondary: String = "",
    val accent: Color = Color.Unspecified
)

private val BadgeGold = Color(0xFFFFC857)
private val BadgeGoldDeep = Color(0xFFC9A227)
private val BadgeCyan = Color(0xFF4DD0E1)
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

/** Badges for a video file, in the order: resolution, video codec, bit depth, HDR, audio tracks, subtitle formats. */
internal fun buildVideoQualityBadges(tracks: List<MkvTrackInfo>): List<QualityBadge> {
    val out = ArrayList<QualityBadge>()
    val video = tracks.firstOrNull { it.trackType == MkvTrackType.VIDEO }
    if (video != null) {
        val res = resolutionClassLabel(video.pixelWidth, video.pixelHeight)
        if (res.isNotBlank()) out += QualityBadge(QualityBadgeKind.RESOLUTION, res)
        val (codec, tag) = videoCodecBadgeText(video)
        if (codec.isNotBlank()) out += QualityBadge(QualityBadgeKind.VIDEO_CODEC, codec, tag)
        if (video.bitDepth > 0) out += QualityBadge(QualityBadgeKind.BIT_DEPTH, video.bitDepth.toString(), "BIT")
        val hdr = video.hdrFormat.trim()
        if (hdr.isNotBlank() && !hdr.equals("SDR", true)) out += QualityBadge(QualityBadgeKind.HDR, hdr)
    }
    val audioPairs = tracks.filter { it.trackType == MkvTrackType.AUDIO }
        .map { audioCodecShortName(it) to channelLayoutLabel(it.channels) }
        .filter { it.first.isNotBlank() }
        .distinct()
    audioPairs.take(4).forEach { (codec, layout) -> out += QualityBadge(QualityBadgeKind.AUDIO, codec, layout) }
    if (audioPairs.size > 4) out += QualityBadge(QualityBadgeKind.PLAIN, "+${audioPairs.size - 4}")
    val subs = tracks.filter { it.trackType == MkvTrackType.SUBTITLE }
        .map { subtitleBadgeName(it) }
        .filter { it.isNotBlank() }
        .distinct()
    subs.take(6).forEachIndexed { i, name ->
        out += QualityBadge(QualityBadgeKind.SUBTITLE, name, accent = SubtitleAccents[i % SubtitleAccents.size])
    }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MediaQualityBadgesPanel(
    badges: List<QualityBadge>,
    detailLine: String,
    modifier: Modifier = Modifier
) {
    if (badges.isEmpty()) return
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(BadgePanel)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun QualityBadgeView(badge: QualityBadge) {
    when (badge.kind) {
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
                Text(
                    badge.primary,
                    color = BadgeText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic,
                    maxLines = 1
                )
                if (badge.secondary.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(badge.secondary, color = BadgeCyan, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
        QualityBadgeKind.SUBTITLE -> {
            val tint = if (badge.accent == Color.Unspecified) SubtitleAccents[0] else badge.accent
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(30.dp)
                        .border(2.dp, tint, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Subtitles,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(7.dp))
                Text(badge.primary, color = tint, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
        QualityBadgeKind.PLAIN -> {
            Text(badge.primary, color = BadgeText.copy(alpha = 0.75f), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}
