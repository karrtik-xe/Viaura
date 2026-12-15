package com.example.ui.components

/**
 * Shared glass preset chips, stepper slider rows, and track/chapter title & codec label formatters.
 * Feature: Player Panel Shared Chips & Formatters. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentPink
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.PlayerMediaTrack
import java.util.Locale

@Composable
fun GlassPresetChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLowGlass = LocalSheetIsLowGlassOpacity.current
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isSelected) {
                    AccentGradient
                } else if (isLowGlass) {
                    SolidColor(Color(0x22FFFFFF))
                } else {
                    SolidColor(Color(0x18FFFFFF))
                }
            )
            .border(
                1.dp,
                if (isSelected) Color(0x40FFFFFF) else if (isLowGlass) Color(0x30FFFFFF) else Color(0x25FFFFFF),
                RoundedCornerShape(12.dp)
            )
            .cardBounceClick(scaleDown = 0.90f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isSelected) Color.White else NormalItemColor,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 13.sp
        )
    }
}

@Composable
fun GlassStepperSliderRow(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float = 0.05f,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Decrement Button (-)
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(SheetButtonBgColor)
                .border(1.dp, SheetButtonBorderColor, CircleShape)
                .cardBounceClick(scaleDown = 0.88f) {
                    val next = ((value - step) * 100).roundToInt() / 100f
                    onValueChange(next.coerceIn(valueRange.start, valueRange.endInclusive))
                },
            contentAlignment = Alignment.Center
        ) {
            StyledIcon(
                imageVector = Icons.Outlined.Remove,
                contentDescription = "Decrease",
                tint = SheetButtonTextColor,
                modifier = Modifier.size(20.dp)
            )
        }

        // Slider Track with Thumb indicator
        ViauraSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = { v ->
                val rounded = ((v * 20).roundToInt() / 20f).coerceIn(valueRange.start, valueRange.endInclusive)
                onValueChange(rounded)
            },
            valueRange = valueRange,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = AccentPink,
                activeTrackColor = AccentSkyBlue,
                inactiveTrackColor = if (LocalSheetIsLowGlassOpacity.current) Color(0x33FFFFFF) else AccentSkyBlue.copy(alpha = 0.20f)
            )
        )

        // Increment Button (+)
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(SheetButtonBgColor)
                .border(1.dp, SheetButtonBorderColor, CircleShape)
                .cardBounceClick(scaleDown = 0.88f) {
                    val next = ((value + step) * 100).roundToInt() / 100f
                    onValueChange(next.coerceIn(valueRange.start, valueRange.endInclusive))
                },
            contentAlignment = Alignment.Center
        ) {
            StyledIcon(
                imageVector = Icons.Outlined.Add,
                contentDescription = "Increase",
                tint = SheetButtonTextColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// =========================================================================
// METADATA FORMATTERS & SANITIZERS
// =========================================================================

fun formatLanguageName(langCode: String): String {
    if (langCode.isBlank()) return ""
    val clean = langCode.trim().lowercase()
    return when (clean) {
        "en", "eng", "english" -> "English"
        "ja", "jpn", "jp", "japanese" -> "Japanese"
        "hi", "hin", "hindi" -> "Hindi"
        "es", "spa", "spanish" -> "Spanish"
        "fr", "fra", "fre", "french" -> "French"
        "de", "deu", "ger", "german" -> "German"
        "it", "ita", "italian" -> "Italian"
        "pt", "por", "portuguese" -> "Portuguese"
        "ru", "rus", "russian" -> "Russian"
        "zh", "zho", "chi", "chinese" -> "Chinese"
        "ko", "kor", "korean" -> "Korean"
        "ar", "ara", "arabic" -> "Arabic"
        "id", "ind", "indonesian" -> "Indonesian"
        "vi", "vie", "vietnamese" -> "Vietnamese"
        "th", "tha", "thai" -> "Thai"
        "tr", "tur", "turkish" -> "Turkish"
        "bn", "ben", "bengali" -> "Bengali"
        "ta", "tam", "tamil" -> "Tamil"
        "te", "tel", "telugu" -> "Telugu"
        "mr", "mar", "marathi" -> "Marathi"
        "ur", "urd", "urdu" -> "Urdu"
        else -> {
            try {
                val loc = Locale.forLanguageTag(clean)
                val display = loc.displayLanguage
                if (!display.isNullOrBlank() && !display.equals(clean, ignoreCase = true)) {
                    display
                } else {
                    Locale(clean).displayLanguage.ifBlank { clean.uppercase() }
                }
            } catch (_: Throwable) {
                clean.uppercase()
            }
        }
    }
}

/**
 * Resolves the real original format/codec badge for a track (audio or subtitle).
 * Never invents a value: if the actual codec cannot be determined, returns null so the
 * badge is simply hidden instead of showing a misleading default (e.g. always "AAC"/"SUB").
 * 1. Prefers the codec reported directly by the decoder/demuxer (track.codec).
 * 2. Falls back to the file extension of the original filename for external/uploaded tracks.
 */
fun resolveTrackFormatBadge(track: PlayerMediaTrack): String? {
    // External files can be transcoded for MPV playback (e.g. SRT -> temporary ASS). The
    // decoder codec then describes the playback representation, not the user's original file.
    // Prefer the original filename extension for uploaded/external subtitles.
    val originalName = track.originalFilename.trim()
    if (track.isExternal && originalName.isNotBlank()) {
        val originalExt = originalName.substringAfterLast('.', "").trim()
        if (originalExt.isNotBlank() && originalExt.length in 2..6 && originalExt.all { it.isLetterOrDigit() }) {
            return normalizeCodecLabel(originalExt)
        }
    }

    val rawCodec = track.codec.trim()
    if (rawCodec.isNotBlank()) return normalizeCodecLabel(rawCodec)

    val nameToCheck = track.originalFilename.ifBlank { track.title }
    val ext = nameToCheck.substringAfterLast('.', "").trim()
    if (ext.isNotBlank() && ext.length in 2..6 && ext.all { it.isLetterOrDigit() }) {
        return normalizeCodecLabel(ext)
    }
    return null
}

private fun normalizeCodecLabel(rawCodec: String): String {
    val c = rawCodec.trim().lowercase()
    return when (c) {
        "subrip", "srt" -> "SRT"
        "ass" -> "ASS"
        "ssa" -> "SSA"
        "webvtt", "vtt" -> "VTT"
        "dvd_subtitle", "dvdsub" -> "SUB"
        "dvb_subtitle" -> "DVB"
        "hdmv_pgs_subtitle", "pgs" -> "PGS"
        "mov_text" -> "MOV_TEXT"
        "aac", "aac_latm" -> "AAC"
        "ac3", "ac-3", "a52" -> "AC3"
        "eac3", "e-ac-3", "ec3" -> "EAC3"
        "dts", "dca" -> "DTS"
        "dts-hd", "dtshd" -> "DTS-HD"
        "truehd" -> "TRUEHD"
        "mp3", "mp3float", "mpeg" -> "MP3"
        "vorbis" -> "VORBIS"
        "opus" -> "OPUS"
        "flac" -> "FLAC"
        "wav", "wave" -> "WAV"
        "m4a" -> "M4A"
        "ogg" -> "OGG"
        "pcm_s16le", "pcm_s24le", "pcm_s32le", "pcm_u8", "pcm" -> "PCM"
        else -> c.uppercase()
    }
}

/**
 * Sanitizes track titles: Strips "#", dummy internal codes like "#1: A90Sec"
 */
fun cleanTrackTitle(rawTitle: String, fallback: String): String {
    if (rawTitle.isBlank()) return fallback

    var cleaned = rawTitle.trim()

    // Strip leading hash symbols like "#1:", "#2 -", "#"
    cleaned = cleaned.replace(Regex("^#\\s*\\d*\\s*[:\\-.]?\\s*"), "")

    // If it is just an internal debug string like A90Sec, B10Sec, Track1, etc.
    if (cleaned.matches(Regex("(?i)^[A-Z]?\\d+(sec|s)?$"))) {
        return fallback
    }

    if (cleaned.isBlank()) return fallback
    return cleaned
}

/**
 * Sanitizes chapter titles: Strips "#", dummy internal codes like "A90Sec"
 */
fun cleanChapterTitle(rawTitle: String, chapterNumber: Int): String {
    if (rawTitle.isBlank()) return "Chapter $chapterNumber"

    var cleaned = rawTitle.trim()

    // Strip leading hash symbols like "#1:", "#2 -", "#"
    cleaned = cleaned.replace(Regex("^#\\s*\\d*\\s*[:\\-.]?\\s*"), "")

    // Check if it matches raw internal token like "A90Sec", "A10Sec", "ch01"
    if (cleaned.matches(Regex("(?i)^[A-Z]?\\d+(sec|s)?$")) || cleaned.matches(Regex("(?i)^ch(apter)?_?\\d+$"))) {
        return "Chapter $chapterNumber"
    }

    if (cleaned.isBlank()) return "Chapter $chapterNumber"
    return cleaned
}
