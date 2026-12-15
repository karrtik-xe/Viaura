package com.example.ui.components

/**
 * Online video quality selector and media provider server/quality chooser panels.
 * Feature: Stream & Quality Selection. Entry point: VideoPlayerControlsOverlay (player/overlay/VideoPlayerControlsOverlay.kt).
 * Documented in: brain/categories/player-video.md.
 */

import com.example.ui.theme.Neutral
import com.example.ui.theme.isAppInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.example.ui.theme.AccentGradient
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.isActive

/** One quality row of a provider stream: "Auto", or an HLS rendition (title "1080p", info "4.1 Mbps · 1920x1080 · avc1.640028"). */
data class PlayerQualityOption(
    val key: String,
    val title: String,
    val info: String,
    /** HD / SD / 2K / 4K tile shown in front of the row; null for "Auto". */
    val badge: String?
)

/** One server (stream source) a provider returned for the movie / episode. */
data class PlayerServerOption(val key: String, val title: String, val info: String)

/** Everything the "Server | Quality" panel of a provider video shows. */
data class PluginStreamPanelData(
    val servers: List<PlayerServerOption>,
    val selectedServerKey: String?,
    val qualities: List<PlayerQualityOption>,
    val selectedQualityKey: String?
)

@Composable
private fun StreamChoiceRow(
    iconRes: Int?,
    icon: ImageVector?,
    badge: String?,
    title: String,
    subtitle: String,
    selected: Boolean,
    segmentPosition: SegmentPosition = SegmentPosition.Single,
    onClick: () -> Unit
) {
    val expressive = com.example.ui.components.LocalMaterial3Expressive.current
    val shape = rememberSegmentShape(segmentPosition, outer = 22.dp, inner = 6.dp, originalCorner = 14.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) ActiveItemBg
                else if (expressive) Color.White.copy(alpha = if (isAppInDarkTheme()) 0.06f else 0.30f)
                else Color.Transparent
            )
            .border(
                if (selected) 1.5.dp else 1.dp,
                if (selected) ActiveHighlightColor else SecondaryTextColor.copy(alpha = if (expressive) 0.24f else 0.28f),
                shape
            )
            .cardBounceClick(scaleDown = 0.98f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!expressive) {
                if (badge != null) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Neutral.S64748B),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = badge, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                } else if (iconRes != null) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(iconRes),
                        contentDescription = null,
                        tint = if (selected) ActiveHighlightColor else Neutral.S475569,
                        modifier = Modifier.size(26.dp)
                    )
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) ActiveHighlightColor else Neutral.S475569,
                        modifier = Modifier.size(26.dp)
                    )
                }
            } else {
                if (badge != null) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(com.example.ui.components.expressiveIconShape())
                            .background(if (selected) AccentGradient else SolidColor(Neutral.S64748B)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = badge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                } else if (iconRes != null) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(com.example.ui.components.expressiveIconShape())
                            .background(if (selected) ActiveHighlightColor.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = androidx.compose.ui.res.painterResource(iconRes),
                            contentDescription = null,
                            tint = if (selected) ActiveHighlightColor else Neutral.S475569,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(com.example.ui.components.expressiveIconShape())
                            .background(if (selected) ActiveHighlightColor.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) ActiveHighlightColor else Neutral.S475569,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (selected) ActiveHighlightColor else NormalItemColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = SecondaryTextColor,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier.size(24.dp).clip(CircleShape).background(ActiveHighlightColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Three-dot menu > Video settings of a provider (media plugin) video: "Server" (the sources the website gave, the player
 * switches to the next one by itself when one cannot be played) next to "Quality" (Auto = adaptive bitrate, or one fixed
 * HLS rendition with its bitrate, resolution and codec).
 */
@Composable
fun PluginStreamPanel(
    data: PluginStreamPanelData,
    onSelectServer: (String) -> Unit,
    onSelectQuality: (String) -> Unit,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onDismissRequest: () -> Unit
) {
    PlayerGlassModalSheet(
        panelKey = "plugin_stream_panel",
        isLandscape = isLandscape,
        heightFraction = if (isLandscape) 0.80f else 0.70f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "Video Settings",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NormalItemColor
            )
        }
    ) {
        val serverList: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 6.dp))) {
                data.servers.forEachIndexed { idx, sv ->
                    StreamChoiceRow(
                        iconRes = null,
                        icon = Icons.Outlined.Dns,
                        badge = null,
                        title = sv.title,
                        subtitle = sv.info,
                        selected = sv.key == data.selectedServerKey,
                        segmentPosition = segmentPositionFor(idx, data.servers.size),
                        onClick = { onSelectServer(sv.key); onDismissRequest() }
                    )
                }
            }
        }
        val qualityList: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 6.dp))) {
                data.qualities.forEachIndexed { idx, q ->
                    StreamChoiceRow(
                        iconRes = if (q.badge == null) com.example.R.drawable.viaura_video_setting else null,
                        icon = null,
                        badge = q.badge,
                        title = q.title,
                        subtitle = q.info,
                        selected = q.key == data.selectedQualityKey,
                        segmentPosition = segmentPositionFor(idx, data.qualities.size),
                        onClick = { onSelectQuality(q.key); onDismissRequest() }
                    )
                }
            }
        }
        @Composable
        fun ColumnTitle(text: String) {
            if (!com.example.ui.components.LocalMaterial3Expressive.current) {
                Text(
                    text = text,
                    color = NormalItemColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            } else {
                ExpressiveSectionHeader(
                    title = text.uppercase(),
                    titleColor = NormalItemColor,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
        }
        if (isLandscape) {
            Row(modifier = Modifier.fillMaxWidth().weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (data.servers.isNotEmpty()) {
                    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        ColumnTitle("Server")
                        serverList()
                    }
                }
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    ColumnTitle("Quality")
                    qualityList()
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (data.servers.isNotEmpty()) {
                    ColumnTitle("Server")
                    serverList()
                }
                ColumnTitle("Quality")
                qualityList()
            }
        }
    }
}

@Composable
fun VideoQualitySelectionPanel(
    qualities: List<String>,
    selectedQuality: String?,
    onSelectQuality: (String) -> Unit,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    onDismissRequest: () -> Unit
) {
    PlayerGlassModalSheet(
        panelKey = "video_quality",
        isLandscape = isLandscape,
        heightFraction = 0.55f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismissRequest,
        headerStartContent = {
            Text(
                text = "Video Quality",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NormalItemColor
            )
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 4.dp)),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            itemsIndexed(qualities) { idx, quality ->
                val isAuto = quality == "Auto"
                val isSelected = quality == selectedQuality || (isAuto && selectedQuality?.startsWith("Auto") == true)
                MenuActionItem(
                    icon = Icons.Outlined.HighQuality,
                    title = quality,
                    subtitle = if (!com.example.ui.components.LocalMaterial3Expressive.current) "" else if (isAuto) {
                        if (isSelected) "Follows your internet speed · now ${selectedQuality?.substringAfter("(", "")?.substringBefore(")").orEmpty()}"
                        else "Follows your internet speed"
                    } else if (isSelected) "Active stream quality" else "",
                    badgeValue = if (isSelected) "✓" else null,
                    isActive = isSelected,
                    segmentPosition = segmentPositionFor(idx, qualities.size),
                    onClick = {
                        onSelectQuality(quality)
                        onDismissRequest()
                    }
                )
            }
        }
    }
}
