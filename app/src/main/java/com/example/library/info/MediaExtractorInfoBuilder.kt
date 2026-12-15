package com.example.ui.screens


import android.content.Context
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.ui.components.shadow
import com.example.util.MkvContainerMetadata
import com.example.util.MkvTrackInfo
import com.example.util.MkvTrackType
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Android MediaExtractor fallback builder & bitrate/track size scanner for Media Information screen.
 * Feature: Media Information page (`MediaInformationScreen`).
 * Entry point: `library/info/MediaInformationPage.kt`.
 * Documented in: `brain/categories/library-home-and-scan.md`.
 */
internal fun infoSectionIcon(section: MediaInfoSection): androidx.compose.ui.graphics.vector.ImageVector = when (section) {
    MediaInfoSection.OVERVIEW -> Icons.Outlined.Info
    MediaInfoSection.VIDEO -> Icons.Outlined.VideoFile
    MediaInfoSection.AUDIO -> Icons.Outlined.Audiotrack
    MediaInfoSection.SUBTITLE -> Icons.Outlined.Subtitles
    MediaInfoSection.CHAPTERS -> Icons.Outlined.Bookmarks
    MediaInfoSection.ATTACHMENTS -> Icons.Outlined.AttachFile
    MediaInfoSection.LYRICS -> Icons.Outlined.Description
}

// ---------------------------------------------------------------------------------------------------------------
// Non-Matroska files (MP4, MOV, 3GP, TS, AVI ...): every track is read from the file itself, nothing is guessed.
// ---------------------------------------------------------------------------------------------------------------

private fun extractorCodec(mime: String): Pair<String, String> {
    val m = mime.lowercase(Locale.ROOT)
    return when {
        m == "video/avc" -> "V_MPEG4/ISO/AVC" to ""
        m == "video/hevc" -> "V_MPEGH/ISO/HEVC" to ""
        m == "video/x-vnd.on2.vp9" -> "V_VP9" to ""
        m == "video/x-vnd.on2.vp8" -> "V_VP8" to ""
        m == "video/av01" -> "V_AV1" to ""
        m == "video/mp4v-es" -> "V_MPEG4/ISO/ASP" to "MPEG-4 Visual"
        m == "video/mpeg2" -> "V_MPEG2" to "MPEG-2 Video"
        m == "video/3gpp" -> "V_H263" to "H.263"
        m.startsWith("video/dolby-vision") -> "V_DOVI" to "Dolby Vision"
        m == "audio/mp4a-latm" -> "A_AAC" to ""
        m == "audio/opus" -> "A_OPUS" to ""
        m == "audio/vorbis" -> "A_VORBIS" to ""
        m == "audio/flac" -> "A_FLAC" to ""
        m == "audio/ac3" -> "A_AC3" to ""
        m == "audio/eac3-joc" -> "A_EAC3" to "Dolby Digital Plus (E-AC-3 JOC / Atmos)"
        m == "audio/eac3" -> "A_EAC3" to ""
        m == "audio/mpeg" -> "A_MPEG/L3" to "MP3"
        m == "audio/mpeg-l2" -> "A_MPEG/L2" to "MP2"
        m == "audio/raw" -> "A_PCM/INT/LIT" to "PCM"
        m == "audio/alac" -> "A_ALAC" to "ALAC"
        m == "audio/amr-wb" || m == "audio/amr_wb" -> "A_AMR" to "AMR-WB"
        m == "audio/3gpp" -> "A_AMR" to "AMR-NB"
        m == "audio/vnd.dts.hd" -> "A_DTS" to "DTS-HD"
        m == "audio/vnd.dts" -> "A_DTS" to ""
        m == "audio/true-hd" -> "A_TRUEHD" to ""
        m == "application/x-subrip" -> "S_TEXT/UTF8" to ""
        m == "text/vtt" || m == "application/x-mp4-vtt" -> "S_TEXT/WEBVTT" to ""
        m == "text/x-ssa" -> "S_TEXT/ASS" to ""
        m == "application/pgs" -> "S_HDMV/PGS" to ""
        m == "application/vobsub" -> "S_VOBSUB" to ""
        m == "application/x-quicktime-tx3g" || m == "text/3gpp-tt" -> "S_TX3G" to "3GPP Timed Text (tx3g)"
        m == "application/dvbsubs" -> "S_DVBSUB" to "DVB Subtitles"
        m == "application/ttml+xml" -> "S_TEXT/TTML" to "TTML"
        m.contains("cea-608") -> "S_CEA608" to "CEA-608 Closed Captions"
        m.contains("cea-708") -> "S_CEA708" to "CEA-708 Closed Captions"
        else -> mime to mime.substringAfter('/').uppercase(Locale.ROOT)
    }
}

private fun isExtractorSubtitleMime(mime: String): Boolean {
    val m = mime.lowercase(Locale.ROOT)
    return m.startsWith("text/") || m in setOf(
        "application/x-subrip", "application/x-quicktime-tx3g", "application/vobsub", "application/pgs",
        "application/dvbsubs", "application/ttml+xml", "application/x-mp4-vtt", "application/x-media3-cues"
    ) || m.contains("cea-608") || m.contains("cea-708")
}

private fun avcProfileName(p: Int): String = when (p) {
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline -> "Baseline"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedBaseline -> "Constrained Baseline"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileMain -> "Main"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileExtended -> "Extended"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh -> "High"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedHigh -> "Constrained High"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10 -> "High 10"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh422 -> "High 4:2:2"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh444 -> "High 4:4:4 Predictive"
    else -> ""
}

private fun avcLevelName(l: Int): String = when (l) {
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel1 -> "1"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel1b -> "1b"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel11 -> "1.1"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel12 -> "1.2"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel13 -> "1.3"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel2 -> "2"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel21 -> "2.1"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel22 -> "2.2"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel3 -> "3"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel31 -> "3.1"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel32 -> "3.2"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel4 -> "4"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel41 -> "4.1"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel42 -> "4.2"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel5 -> "5"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel51 -> "5.1"
    android.media.MediaCodecInfo.CodecProfileLevel.AVCLevel52 -> "5.2"
    else -> ""
}

private fun hevcProfileName(p: Int): String = when (p) {
    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain -> "Main"
    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 -> "Main 10"
    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMainStill -> "Main Still Picture"
    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 -> "Main 10"
    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus -> "Main 10"
    else -> ""
}

/** HEVC level flags come in pairs: main tier, then high tier (shifted one bit). Returns "level" and "tier". */
private fun hevcLevelAndTier(l: Int): Pair<String, String> {
    val names = listOf("1", "2", "2.1", "3", "3.1", "4", "4.1", "5", "5.1", "5.2", "6", "6.1", "6.2")
    var bit = 1
    for (name in names) {
        if (l == bit) return name to "Main"
        if (l == (bit shl 1)) return name to "High"
        bit = bit shl 2
    }
    return "" to ""
}

private fun gcdInt(a: Int, b: Int): Int {
    var x = kotlin.math.abs(a); var y = kotlin.math.abs(b)
    while (y != 0) { val t = x % y; x = y; y = t }
    return x.coerceAtLeast(1)
}

/**
 * Reads the real track list of a non-Matroska file with MediaExtractor / MediaMetadataRetriever. Only values the file
 * (or Android's parser) really reports are filled in; everything else stays empty and is simply not shown.
 */
internal fun buildMediaInfoFromExtractor(context: Context, video: VideoItem): MediaInfoData? {
    if (isOnlineAudioPath(video.path) || isOnlineOrNetworkVideo(video)) {
        return MediaInfoData(
            metadata = MkvContainerMetadata(
                fileName = video.displayName,
                filePath = video.path,
                fileSizeBytes = video.sizeBytes,
                durationMs = video.durationMs
            ),
            tracks = emptyList(),
            chapters = emptyList(),
            attachments = emptyList()
        )
    }
    var durationMs = 0L
    var title = ""
    var date = ""
    var mimeType = ""
    var frameCount = 0L
    val onDisk = video.path.isNotBlank() && !video.path.startsWith("content:") && File(video.path).exists()
    val retriever = android.media.MediaMetadataRetriever()
    try {
        if (onDisk) retriever.setDataSource(video.path) else retriever.setDataSource(context, video.uri)
        durationMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        title = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
        date = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DATE).orEmpty().trim()
        mimeType = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
        frameCount = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull() ?: 0L
    } catch (_: Throwable) {
    } finally {
        try { retriever.release() } catch (_: Throwable) {}
    }

    val tracks = mutableListOf<MkvTrackInfo>()
    val extractor = android.media.MediaExtractor()
    try {
        if (onDisk) extractor.setDataSource(video.path) else extractor.setDataSource(context, video.uri, null)
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(android.media.MediaFormat.KEY_MIME) ?: continue
            val type = when {
                mime.startsWith("video/") -> MkvTrackType.VIDEO
                mime.startsWith("audio/") -> MkvTrackType.AUDIO
                isExtractorSubtitleMime(mime) -> MkvTrackType.SUBTITLE
                else -> continue
            }
            fun int(key: String): Int = try { if (f.containsKey(key)) f.getInteger(key) else 0 } catch (_: Throwable) { 0 }
            fun long(key: String): Long = try { if (f.containsKey(key)) f.getLong(key) else 0L } catch (_: Throwable) { 0L }
            val (codecId, codecName) = extractorCodec(mime)
            val lang = try { f.getString(android.media.MediaFormat.KEY_LANGUAGE) } catch (_: Throwable) { null }
                ?.trim()?.takeIf { it.isNotBlank() } ?: "und"
            val trackDurMs = long(android.media.MediaFormat.KEY_DURATION) / 1000L
            val width = int(android.media.MediaFormat.KEY_WIDTH)
            val height = int(android.media.MediaFormat.KEY_HEIGHT)
            val rotation = int(android.media.MediaFormat.KEY_ROTATION)
            val rotated = rotation == 90 || rotation == 270
            val dispW = if (rotated) height else width
            val dispH = if (rotated) width else height
            val fps = try {
                if (!f.containsKey(android.media.MediaFormat.KEY_FRAME_RATE)) 0f else try {
                    f.getFloat(android.media.MediaFormat.KEY_FRAME_RATE)
                } catch (_: Throwable) { f.getInteger(android.media.MediaFormat.KEY_FRAME_RATE).toFloat() }
            } catch (_: Throwable) { 0f }

            var profileName = ""
            var levelName = ""
            var tierName = ""
            var bitDepth = 0
            if (type == MkvTrackType.VIDEO) {
                val profile = int(android.media.MediaFormat.KEY_PROFILE)
                val level = int(android.media.MediaFormat.KEY_LEVEL)
                when (codecId) {
                    "V_MPEG4/ISO/AVC" -> {
                        profileName = avcProfileName(profile)
                        levelName = avcLevelName(level)
                        bitDepth = when (profile) {
                            android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10 -> 10
                            android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh422,
                            android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh444 -> 0
                            0 -> 0
                            else -> 8
                        }
                    }
                    "V_MPEGH/ISO/HEVC" -> {
                        profileName = hevcProfileName(profile)
                        hevcLevelAndTier(level).let { levelName = it.first; tierName = it.second }
                        bitDepth = when (profile) {
                            android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain,
                            android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMainStill -> 8
                            android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10,
                            android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10,
                            android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus -> 10
                            else -> 0
                        }
                    }
                }
            } else if (type == MkvTrackType.AUDIO) {
                if (codecId == "A_AAC") {
                    profileName = when (int("aac-profile")) {
                        2 -> "LC"; 5 -> "HE-AAC"; 29 -> "HE-AACv2"; 23 -> "LD"; 39 -> "ELD"; 1 -> "Main"; else -> ""
                    }
                }
                bitDepth = when (int(android.media.MediaFormat.KEY_PCM_ENCODING)) {
                    3 -> 8; 2 -> 16; 21 -> 24; 22 -> 32; 4 -> 32; else -> 0
                }
            }

            val transfer = int(android.media.MediaFormat.KEY_COLOR_TRANSFER)
            val standard = int(android.media.MediaFormat.KEY_COLOR_STANDARD)
            val range = int(android.media.MediaFormat.KEY_COLOR_RANGE)
            val hdr = when {
                type != MkvTrackType.VIDEO -> ""
                mime.startsWith("video/dolby-vision", true) -> "Dolby Vision"
                f.containsKey("hdr10-plus-info") -> "HDR10+"
                transfer == android.media.MediaFormat.COLOR_TRANSFER_ST2084 -> "HDR10 / PQ"
                transfer == android.media.MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
                transfer == android.media.MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR"
                else -> ""
            }
            val colorSpace = if (type != MkvTrackType.VIDEO) "" else listOfNotNull(
                when (standard) {
                    android.media.MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"
                    android.media.MediaFormat.COLOR_STANDARD_BT601_PAL, android.media.MediaFormat.COLOR_STANDARD_BT601_NTSC -> "BT.601"
                    android.media.MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"
                    else -> null
                },
                when (range) {
                    android.media.MediaFormat.COLOR_RANGE_FULL -> "Full range"
                    android.media.MediaFormat.COLOR_RANGE_LIMITED -> "Limited range"
                    else -> null
                }
            ).joinToString(" • ")

            val aspect = if (type == MkvTrackType.VIDEO && dispW > 0 && dispH > 0) {
                val g = gcdInt(dispW, dispH)
                "${dispW / g}:${dispH / g}"
            } else ""

            tracks.add(
                MkvTrackInfo(
                    id = i + 1,
                    trackNumber = (i + 1).toLong(),
                    trackUid = (i + 1).toLong(),
                    trackType = type,
                    name = "",
                    language = lang,
                    codecId = codecId,
                    codecName = codecName,
                    isDefault = int("is-default") == 1,
                    isForced = int("is-forced-subtitle") == 1,
                    pixelWidth = width,
                    pixelHeight = height,
                    displayWidth = if (type == MkvTrackType.VIDEO) dispW else 0,
                    displayHeight = if (type == MkvTrackType.VIDEO) dispH else 0,
                    frameRate = fps,
                    channels = int(android.media.MediaFormat.KEY_CHANNEL_COUNT),
                    sampleRate = int(android.media.MediaFormat.KEY_SAMPLE_RATE),
                    bitDepth = bitDepth,
                    bitrateBps = int(android.media.MediaFormat.KEY_BIT_RATE).toLong(),
                    durationMs = trackDurMs,
                    colorSpace = colorSpace,
                    hdrFormat = hdr,
                    aspectRatio = aspect,
                    formatProfile = profileName,
                    formatLevel = levelName,
                    formatTier = tierName,
                    originalTrackIndex = i,
                    originalTrackNumber = (i + 1).toLong()
                )
            )
        }
    } catch (_: Throwable) {
    } finally {
        try { extractor.release() } catch (_: Throwable) {}
    }
    if (tracks.isEmpty()) return null

    if (durationMs <= 0L) durationMs = tracks.maxOfOrNull { it.durationMs } ?: 0L
    // Frame rate fallbacks: frame count / duration, then the library's own scan value.
    tracks.forEach { t ->
        if (t.trackType == MkvTrackType.VIDEO && t.frameRate <= 0f) {
            if (frameCount > 0 && durationMs > 0) t.frameRate = (frameCount * 1000.0 / durationMs).toFloat()
            else if (video.framerate > 0.0) t.frameRate = video.framerate.toFloat()
        }
        if (t.durationMs <= 0L && durationMs > 0) t.durationMs = durationMs
    }

    val formattedDate = Regex("^(\\d{4})(\\d{2})(\\d{2})T(\\d{2})(\\d{2})(\\d{2})").find(date)?.let {
        val g = it.groupValues
        "${g[1]}-${g[2]}-${g[3]} ${g[4]}:${g[5]}:${g[6]} UTC"
    } ?: date
    val container = when (mimeType.lowercase(Locale.ROOT)) {
        "video/mp4" -> "MPEG-4"
        "video/quicktime" -> "QuickTime"
        "video/3gpp", "video/3gpp2" -> "3GPP"
        "video/mp2ts" -> "MPEG-TS"
        "video/avi", "video/x-msvideo" -> "AVI"
        "video/x-flv" -> "Flash Video"
        "video/ogg" -> "Ogg"
        else -> ""
    }
    return MediaInfoData(
        MkvContainerMetadata(
            fileName = video.displayName,
            filePath = video.path,
            fileSizeBytes = video.sizeBytes,
            durationMs = durationMs,
            title = title,
            dateUtc = formattedDate,
            containerFormat = container
        ),
        tracks, emptyList(), emptyList()
    )
}

/**
 * Exact compressed bytes per track (and bitrate / subtitle cue count) for non-Matroska files. Only sample sizes are read
 * (no media data is decoded), so it finishes quickly; the page is already visible while this runs.
 */
internal suspend fun scanExtractorTrackSizes(context: Context, video: VideoItem, data: MediaInfoData): List<MkvTrackInfo>? =
    withContext(Dispatchers.IO) {
        val extractor = android.media.MediaExtractor()
        try {
            val onDisk = video.path.isNotBlank() && !video.path.startsWith("content:") && File(video.path).exists()
            if (onDisk) extractor.setDataSource(video.path) else extractor.setDataSource(context, video.uri, null)
            val count = extractor.trackCount
            for (i in 0 until count) extractor.selectTrack(i)
            val bytes = LongArray(count)
            val samples = IntArray(count)
            var guard = 0L
            while (true) {
                val idx = extractor.sampleTrackIndex
                if (idx < 0 || idx >= count) break
                val size = extractor.sampleSize
                if (size > 0) bytes[idx] += size
                samples[idx]++
                if (!extractor.advance()) break
                if ((++guard and 0x3FFFL) == 0L) ensureActive()
                if (guard > 8_000_000L) break
            }
            data.tracks.map { original ->
                val t = original.copy()
                val b = bytes.getOrElse(t.originalTrackIndex) { 0L }
                if (b > 0L) {
                    t.streamSizeBytes = b
                    val dur = if (t.durationMs > 0L) t.durationMs else data.metadata.durationMs
                    if (dur > 0L) t.bitrateBps = (b.toDouble() * 8_000.0 / dur.toDouble()).toLong()
                }
                if (t.trackType == MkvTrackType.SUBTITLE) t.countOfElements = samples.getOrElse(t.originalTrackIndex) { 0 }
                t
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            try { extractor.release() } catch (_: Throwable) {}
        }
    }
