package com.example.ui.screens


import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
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
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.GlassSegment
import com.example.ui.components.GroupedGlassColumn
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.expressiveIconShape
import com.example.ui.components.StyledIcon
import com.example.ui.components.bounceClick
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.liquidGlassSheenBrush
import com.example.ui.components.rememberGridSegmentShape
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.LightTextPrimary
import com.example.util.MkvAttachmentInfo
import com.example.util.MkvChapterInfo
import com.example.util.MkvTrackInfo
import com.example.util.MkvTrackType
import java.io.File
import java.util.Locale


/**
 * Track, subtitle, chapter, attachment, info card & action pill widgets for Media Information UI.
 * Feature: Media Information UI (`MediaInformationScreen`).
 * Entry point: `library/info/MediaOverviewCard.kt`.
 * Documented in: `brain/categories/library-home-and-scan.md`.
 */
@Composable
internal fun TrackCard(
    track: MkvTrackInfo,
    type: MkvTrackType,
    thumbnail: android.graphics.Bitmap? = null,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color,
    fileSizeBytes: Long = 0L,
    onCopy: (() -> Unit)? = null,
    extractLabel: String? = null,
    onExtract: () -> Unit
) {
    val isVideo = type == MkvTrackType.VIDEO
    val icon = if (isVideo) Icons.Outlined.VideoFile else Icons.Outlined.Audiotrack
    val expressive = LocalMaterial3Expressive.current
    val langLabel = trackLanguageLabel(track.language)
    val badgeLabel = if (!expressive) {
        if (isVideo) track.displayCodec.ifBlank { "VIDEO" } else track.language.ifBlank { track.displayCodec }
    } else if (isVideo) {
        listOfNotNull(
            track.displayResolution.takeIf { it.isNotBlank() },
            track.displayCodec.takeIf { it.isNotBlank() }
        ).joinToString(" • ").ifBlank { "VIDEO" }
    } else {
        if (langLabel.isNotBlank() && track.displayCodec.isNotBlank()) {
            "${track.displayCodec} ($langLabel)"
        } else {
            track.displayCodec.ifBlank { langLabel.ifBlank { "AUDIO" } }
        }
    }
    val badgeColor = if (isVideo) AccentSkyBlue else AccentPink

    InfoCard(
        title = if (expressive) "${type.displayName} Stream #${track.trackNumber}" else "${type.displayName} Track #${track.trackNumber}",
        icon = icon,
        badgeText = badgeLabel,
        badgeColor = badgeColor,
        trailingContent = if (expressive) onCopy?.let { copyAction ->
            {
                HeaderIconAction(
                    icon = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy",
                    onClick = copyAction
                )
            }
        } else null,
        isDark = isDark, border = border, surface = surface
    ) {
        if (isVideo && thumbnail != null) {
            Image(
                bitmap = thumbnail.asImageBitmap(),
                contentDescription = "Video preview",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (expressive) 136.dp else 130.dp)
                    .clip(RoundedCornerShape(if (expressive) 16.dp else 10.dp)),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High
            )
            Spacer(Modifier.height(10.dp))
        }

        val showDisplayRes = isVideo && track.displayWidth > 0 && track.displayHeight > 0 &&
            (track.displayWidth != track.pixelWidth || track.displayHeight != track.pixelHeight)
        InfoTileGrid(
            listOf(
                "ID" to if (expressive) track.trackNumber.toString() else "",
                "Format" to if (expressive) track.displayCodec else "",
                "Title" to realTrackTitle(track),
                "Language" to langLabel,
                "Codec" to if (!expressive) track.displayCodec else "",
                "Codec ID" to track.codecId,
                "Audio Format" to if (!isVideo) audioMarketingName(track) else "",
                "Spatial Audio" to if (!isVideo && isAtmosTrack(track)) "Dolby Atmos" else "",
                "Format/Info" to track.formatInfo,
                "Format Profile" to track.formatProfile,
                "Format Tier" to track.formatTier,
                "Format Level" to track.formatLevel,
                "Resolution" to if (isVideo) track.displayResolution else "",
                "Width" to if (isVideo && track.pixelWidth > 0) "${track.pixelWidth} pixels" else "",
                "Height" to if (isVideo && track.pixelHeight > 0) "${track.pixelHeight} pixels" else "",
                "Display Resolution" to if (showDisplayRes) "${track.displayWidth}x${track.displayHeight}" else "",
                "Aspect Ratio" to if (isVideo) track.aspectRatio else "",
                "Frame Rate" to if (isVideo && track.frameRate > 0) "%.3f FPS".format(Locale.US, track.frameRate) else "",
                "Frame Rate Mode" to if (isVideo) track.frameRateMode else "",
                "Chroma Subsampling" to if (isVideo) track.chromaSubsampling else "",
                "Scan Type" to if (isVideo) track.scanType else "",
                "Color Space" to if (isVideo) track.colorSpace else "",
                "HDR Format" to if (isVideo) track.hdrFormat else "",
                "Bits/(Pixel*Frame)" to if (isVideo) track.bitsPerPixelFrame else "",
                "Channels" to if (!isVideo) channelLabel(track.channels) else "",
                "Channel Layout" to if (!isVideo) track.channelLayout else "",
                "Sample Rate" to if (!isVideo && track.sampleRate > 0) "${track.sampleRate} Hz" else "",
                "Frame Rate" to if (!isVideo) track.displayAudioFrameRate else "",
                "Bit Depth" to if (track.bitDepth > 0) "${track.bitDepth}-bit" else "",
                "Bitrate" to formatBitrate(track.bitrateBps),
                "Delay vs Video" to if (!isVideo && track.delayRelativeToVideoMs != 0L) "${track.delayRelativeToVideoMs} ms" else "",
                "Duration" to if (track.durationMs > 0) formatMs(track.durationMs) else "",
                "Compression Mode" to track.compressionMode,
                "Stream Size" to track.formattedStreamSize(fileSizeBytes),
                "Writing Library" to track.writingLibrary,
                "Default" to if (track.isDefault) "Yes" else "No",
                "Forced" to if (track.isForced) "Yes" else "No",
                "Flags" to trackFlags(track)
            ),
            isDark = isDark, primary = primary, secondary = secondary, border = border
        )
        if (isVideo && track.encodingSettings.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            EncodingSettingsBlock(track.encodingSettings, isDark, primary, secondary, border)
        }
        Spacer(Modifier.height(12.dp))
        ExtractButton(
            text = extractLabel ?: if (isVideo) "Extract Video Stream" else "Extract Audio Stream",
            onClick = onExtract
        )
    }
}

@Composable
internal fun SubtitleTrackCard(
    track: MkvTrackInfo,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color,
    fileSizeBytes: Long = 0L,
    onCopy: () -> Unit,
    onExtract: () -> Unit
) {
    val expressive = LocalMaterial3Expressive.current
    val langLabel = trackLanguageLabel(track.language)
    val badge = if (expressive && langLabel.isNotBlank()) langLabel else (track.language.takeIf { it.isNotBlank() && !it.equals("und", true) } ?: "SUB")
    InfoCard(
        title = if (expressive) "Subtitle Stream #${track.trackNumber}" else "Subtitle Track #${track.trackNumber}",
        icon = Icons.Outlined.Subtitles,
        badgeText = badge,
        badgeColor = AccentSkyBlue,
        trailingContent = {
            if (expressive) {
                HeaderIconAction(
                    icon = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy",
                    onClick = onCopy
                )
            } else {
                SmallAction("Copy", Icons.Outlined.ContentCopy, AccentSkyBlue, onCopy)
            }
        },
        isDark = isDark, border = border, surface = surface
    ) {
        InfoTileGrid(
            listOf(
                "ID" to if (expressive) track.trackNumber.toString() else "",
                "Title" to realTrackTitle(track),
                "Language" to langLabel,
                "Format / Codec" to subtitleFormatLabel(track),
                "Codec ID" to track.codecId,
                // Matroska text subtitles (SRT / ASS / SSA / WebVTT) are always stored as UTF-8.
                "Character Encoding" to if (track.codecId.startsWith("S_TEXT", true)) "UTF-8" else "",
                "Duration" to if (track.durationMs > 0) formatMs(track.durationMs) else "",
                "Bit Rate" to formatBitrate(track.bitrateBps),
                "Frame Rate" to track.subtitleElementRate,
                "Muxing Mode" to track.muxingMode,
                "Compression Mode" to track.compressionMode,
                "Count of Elements" to if (track.countOfElements > 0) track.countOfElements.toString() else "",
                "Stream Size" to track.formattedStreamSize(fileSizeBytes),
                "Default" to if (track.isDefault) "Yes" else "No",
                "Forced" to if (track.isForced) "Yes" else "No",
                "Flags" to trackFlags(track)
            ),
            isDark = isDark, primary = primary, secondary = secondary, border = border
        )
        Spacer(Modifier.height(12.dp))
        ExtractButton(
            text = "Extract Subtitle File",
            onClick = onExtract
        )
    }
}

@Composable
internal fun ChapterInfoCard(
    chapters: List<MkvChapterInfo>,
    totalChapterCount: Int,
    searchQuery: String,
    format: String,
    onFormatChange: (String) -> Unit,
    onCopy: () -> Unit,
    onExtract: () -> Unit,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color
) {
    val expressive = LocalMaterial3Expressive.current
    val countLabel = if (searchQuery.isBlank()) "$totalChapterCount Chapters" else "${chapters.size} / $totalChapterCount Chapters"
    InfoCard(
        title = "Chapters",
        icon = Icons.Outlined.Bookmarks,
        badgeText = countLabel,
        badgeColor = AccentPink,
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (expressive) {
                    HeaderPillAction("XML", format == "xml") { onFormatChange("xml") }
                    HeaderPillAction("OGM", format == "ogm") { onFormatChange("ogm") }
                    HeaderIconAction(Icons.Outlined.ContentCopy, "Copy", onCopy)
                } else {
                    SmallAction("XML", Icons.Outlined.Bookmarks, if (format == "xml") AccentPink else secondary) { onFormatChange("xml") }
                    SmallAction("OGM", Icons.Outlined.Bookmarks, if (format == "ogm") AccentPink else secondary) { onFormatChange("ogm") }
                    SmallAction("Copy", Icons.Outlined.ContentCopy, AccentSkyBlue, onCopy)
                }
            }
        },
        isDark = isDark, border = border, surface = surface
    ) {
        if (chapters.isEmpty()) {
            Text(
                if (searchQuery.isBlank()) "No chapters detected in container." else "No chapters matching \"$searchQuery\".",
                color = secondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp)
            )
        } else if (!expressive) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chapters.forEachIndexed { index, ch ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.03f))
                            .border(1.dp, border.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(AccentPink.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%02d", index + 1),
                                    color = AccentPink,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = ch.title.ifBlank { "Chapter ${index + 1}" },
                                    color = primary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${ch.formattedStartTime}${if (ch.endTimeMs > 0) " → ${ch.formattedEndTime}" else ""} • ${ch.language.ifBlank { "eng" }}",
                                    color = secondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        } else {
            GroupedGlassColumn(isDark = isDark) {
                chapters.forEachIndexed { index, ch ->
                    segment { pos ->
                        GlassSegment(
                            position = pos,
                            isDark = isDark,
                            offFill = if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.035f),
                            offBorderColor = border.copy(alpha = 0.55f),
                            outerCorner = 18.dp,
                            innerCorner = 5.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(expressiveIconShape(RoundedCornerShape(8.dp)))
                                        .background(AccentPink.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%02d", index + 1),
                                        color = AccentPink,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = ch.title.ifBlank { "Chapter ${index + 1}" },
                                        color = primary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${ch.formattedStartTime}${if (ch.endTimeMs > 0) " → ${ch.formattedEndTime}" else ""} • ${ch.language.ifBlank { "eng" }}",
                                        color = secondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ExtractButton(
            text = "Extract Chapters (.${if (format == "xml") "xml" else "txt"})",
            onClick = onExtract
        )
    }
}

@Composable
internal fun AttachmentCard(
    attachment: MkvAttachmentInfo,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    surface: Color,
    border: Color,
    onExtract: () -> Unit
) {
    InfoCard(
        title = attachment.fileName.ifBlank { "Attachment #${attachment.id}" },
        icon = Icons.Outlined.AttachFile,
        badgeText = if (attachment.isFont) "Font (.${attachment.fileName.substringAfterLast('.', "ttf")})" else "File",
        badgeColor = if (attachment.isFont) AccentSkyBlue else secondary,
        isDark = isDark, border = border, surface = surface
    ) {
        InfoTileGrid(
            listOf(
                "File Name" to attachment.fileName,
                "MIME Type" to attachment.mimeType,
                "Size" to attachment.formattedSize,
                "Description" to attachment.description,
                "Type" to if (attachment.isFont) "Embedded Font" else "Attachment"
            ),
            isDark = isDark, primary = primary, secondary = secondary, border = border
        )
        Spacer(Modifier.height(12.dp))
        ExtractButton(
            text = "Extract ${if (attachment.isFont) "Font File" else "Attachment"}",
            onClick = onExtract
        )
    }
}

/** The encoder's full settings line (x264 / x265 options): long text, so it gets its own full-width block. */
@Composable
internal fun EncodingSettingsBlock(
    settings: String,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    border: Color
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.035f))
            .border(0.75.dp, border.copy(alpha = 0.45f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text("Encoding Settings", color = secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(3.dp))
        Text(settings, color = primary, fontSize = 11.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun ExtractButton(
    text: String = "Extract",
    onClick: () -> Unit
) {
    val expressive = LocalMaterial3Expressive.current
    val shape = RoundedCornerShape(if (expressive) 16.dp else 10.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (expressive) 44.dp else 42.dp)
            .clip(shape)
            .background(AccentGradient)
            .then(if (expressive && LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(true), shape) else Modifier)
            .bounceClick { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StyledIcon(
                imageVector = Icons.Outlined.Download,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(if (expressive) 18.dp else 17.dp)
            )
            Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
        }
    }
}

@Composable
internal fun HeaderIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.20f))
            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        StyledIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun HeaderPillAction(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.18f))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) AccentSkyBlueStrong else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun ActionRow(onCopy: () -> Unit, onShare: (() -> Unit)?, isDark: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallAction("Copy", Icons.Outlined.ContentCopy, AccentSkyBlue, onCopy)
        if (onShare != null) SmallAction("Share", Icons.Outlined.Share, AccentPink, onShare)
    }
}

@Composable
internal fun SmallAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, tint.copy(alpha = .35f), RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        StyledIcon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun InfoBadge(
    text: String,
    color: Color = AccentSkyBlue,
    modifier: Modifier = Modifier
) {
    val expressive = LocalMaterial3Expressive.current
    val shape = RoundedCornerShape(if (expressive) 8.dp else 6.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), shape)
            .padding(horizontal = if (expressive) 8.dp else 7.dp, vertical = if (expressive) 3.dp else 2.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
internal fun InfoCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    badgeText: String? = null,
    badgeColor: Color = AccentSkyBlue,
    trailingContent: (@Composable () -> Unit)? = null,
    isDark: Boolean,
    border: Color,
    surface: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    if (!LocalMaterial3Expressive.current) {
        val classicShape = RoundedCornerShape(14.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(2.dp, classicShape)
                .clip(classicShape)
                .background(surface)
                .border(1.dp, border, classicShape)
                .padding(13.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = title,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (badgeText != null) {
                    Spacer(Modifier.width(8.dp))
                    InfoBadge(text = badgeText, color = badgeColor)
                }
                if (trailingContent != null) {
                    Spacer(Modifier.weight(1f))
                    trailingContent()
                }
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
        return
    }
    val cardShape = RoundedCornerShape(28.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .liquidGlassOr(cardShape, isDark, elevation = 4.dp, backdropBlur = false) {
                shadow(2.dp, cardShape)
                    .clip(cardShape)
                    .background(surface)
                    .border(1.dp, border, cardShape)
            }
    ) {
        // Material 3 Expressive Gradient Banner Header (Screenshot 4)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AccentGradient)
                .then(if (LocalLiquidGlass.current) Modifier.background(liquidGlassSheenBrush(isDark)) else Modifier)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(expressiveIconShape(RoundedCornerShape(12.dp)))
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!badgeText.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.22f))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = badgeText,
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (trailingContent != null) {
                Spacer(Modifier.width(8.dp))
                trailingContent()
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun InfoTileGrid(
    items: List<Pair<String, String>>,
    isDark: Boolean,
    primary: Color,
    secondary: Color,
    border: Color
) {
    val shown = items.filter { it.second.isNotBlank() && it.second.trim() != "—" }
    if (shown.isEmpty()) return
    if (!LocalMaterial3Expressive.current) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(k, color = secondary, fontSize = 12.sp, modifier = Modifier.width(140.dp))
                    Text(v, color = primary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
            }
        }
        return
    }
    val tileBg = if (isDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.035f)
    val tileBorder = border.copy(alpha = 0.45f)
    val totalCount = shown.size
    val rows = shown.chunked(2)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { rowIdx, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                pair.forEachIndexed { colIdx, (label, value) ->
                    val globalIndex = rowIdx * 2 + colIdx
                    val tileShape = rememberGridSegmentShape(
                        index = globalIndex,
                        count = totalCount,
                        columns = 2,
                        outer = 18.dp,
                        inner = 5.dp
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(tileShape)
                            .background(tileBg)
                            .border(0.75.dp, tileBorder, tileShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = label,
                            color = secondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = value,
                            color = primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 17.sp
                        )
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun EmptyInfo(message: String, primary: Color, secondary: Color, surface: Color, border: Color) {
    if (!LocalMaterial3Expressive.current) {
        InfoCard("No Data", isDark = true, border = border, surface = surface) {
            Text(message, color = secondary, fontSize = 13.sp)
        }
        return
    }
    GlassSectionCard(
        isDark = com.example.ui.theme.isAppInDarkTheme(),
        offFill = surface,
        offBorderColor = border
    ) {
        Text("No Data", color = primary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(message, color = secondary, fontSize = 13.sp)
    }
}
