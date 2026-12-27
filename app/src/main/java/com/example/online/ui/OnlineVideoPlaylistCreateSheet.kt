package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.OnlineMediaLibrary
import com.example.util.OnlineMusicService
import com.example.util.OnlineTrackResult
import com.example.util.OnlineVideoService
import com.example.util.PlaylistManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Liquid Glass bottom sheet for creating a Vitube (Online Video) playlist:
 * - Tab 1 ("By URL"): paste any playlist link + optional name to create from URL
 * - Tab 2 ("Select videos"): pick multiple videos from Watch History / Watch Later / Feed
 * Replaces the legacy centered AlertDialog creator.
 */
@Composable
internal fun OnlineVideoPlaylistCreateSheet(
    isDark: Boolean,
    glassBlurTransparency: Float,
    candidateVideos: List<OnlineTrackResult>,
    onDismiss: () -> Unit,
    onCreated: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    var mode by remember { mutableStateOf(0) } // 0 = By URL, 1 = Select Videos
    var name by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val selectedUrls = remember { mutableStateListOf<String>() }

    DownloadGlassSheet(
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onDismiss = { if (!busy) onDismiss() }
    ) {
        Text(
            text = "Create playlist",
            color = primary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Import from a playlist URL or choose videos to bundle into a folder",
            color = secondary,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(14.dp))

        // Mode switcher (Liquid Glass pill tabs)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isDark) Color(0x18FFFFFF) else Color(0x12000000))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                Triple(0, "Playlist URL", Icons.Outlined.Link),
                Triple(1, "Select videos", Icons.Outlined.VideoLibrary)
            ).forEach { (idx, label, icon) ->
                val active = mode == idx
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .then(
                            if (active) Modifier.background(AccentGradient)
                            else Modifier
                        )
                        .clickable {
                            errorMsg = null
                            mode = idx
                        }
                        .padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (active) Color.White else secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = label,
                        color = if (active) Color.White else primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        ViauraOutlinedTextField(
            value = name,
            onValueChange = { name = it; errorMsg = null },
            label = if (mode == 0) "Playlist name (optional for URL)" else "Playlist name",
            isDark = isDark,
            singleLine = true
        )

        if (mode == 0) {
            Spacer(Modifier.height(10.dp))
            ViauraOutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it; errorMsg = null },
                label = "Playlist URL",
                isDark = isDark,
                singleLine = true
            )
        } else {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Tap videos to include (${selectedUrls.size} selected)",
                color = secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(8.dp))
            if (candidateVideos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No recent or feed videos loaded yet.", color = secondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(candidateVideos.distinctBy { it.videoUrl }, key = { "pick_${it.videoUrl}" }) { v ->
                        val picked = v.videoUrl in selectedUrls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (picked) AccentSkyBlue.copy(alpha = 0.16f)
                                    else if (isDark) Color(0x12FFFFFF) else Color(0x0D000000)
                                )
                                .border(
                                    width = if (picked) 1.2.dp else 0.7.dp,
                                    color = if (picked) AccentSkyBlue else borderColor,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (picked) selectedUrls.remove(v.videoUrl) else selectedUrls.add(v.videoUrl)
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OmThumb(
                                url = v.thumbnailUrl,
                                modifier = Modifier
                                    .width(72.dp)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                isDark = isDark
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = v.title,
                                    color = primary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (v.artist.isNotBlank()) {
                                    Text(
                                        text = v.artist,
                                        color = secondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (picked) Modifier.background(AccentGradient)
                                        else Modifier.border(1.2.dp, secondary.copy(alpha = 0.5f), CircleShape)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (picked) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!errorMsg.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(errorMsg!!, color = Color(0xFFEF4444), fontSize = 12.sp)
        }

        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AccentGradient)
                .clickable(enabled = !busy) {
                    if (mode == 0) {
                        val trimmedUrl = urlInput.trim()
                        val trimmedName = name.trim()
                        if (trimmedUrl.isBlank() && trimmedName.isBlank()) {
                            errorMsg = "Enter a playlist URL or a playlist name"
                            return@clickable
                        }
                        if (trimmedUrl.isBlank()) {
                            PlaylistManager.createPlaylist(context, trimmedName, "VIDEO", isOnline = true)
                            Toast.makeText(context, "Playlist created", Toast.LENGTH_SHORT).show()
                            onCreated()
                            onDismiss()
                            return@clickable
                        }
                        busy = true
                        scope.launch {
                            val detail = withContext(Dispatchers.IO) {
                                runCatching { OnlineMusicService.fetchPlaylistDetails(trimmedUrl) }.getOrNull()
                            }
                            busy = false
                            if (detail != null && detail.tracks.isNotEmpty()) {
                                val finalName = trimmedName.ifBlank { detail.title.ifBlank { "Online Playlist" } }
                                val paths = detail.tracks.map { t ->
                                    OnlineMediaLibrary.rememberMeta(context, OnlineMediaLibrary.KIND_VIDEO, t)
                                    "${OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX}${t.videoUrl}"
                                }
                                PlaylistManager.createPlaylistWithPaths(context, finalName, "VIDEO", isOnline = true, paths = paths)
                                Toast.makeText(context, "Created \"$finalName\" (${paths.size} videos)", Toast.LENGTH_SHORT).show()
                                onCreated()
                                onDismiss()
                            } else {
                                errorMsg = "Could not load videos from that URL. Check the link and try again."
                            }
                        }
                    } else {
                        val finalName = name.trim().ifBlank { "My Playlist" }
                        if (selectedUrls.isEmpty()) {
                            errorMsg = "Select at least 1 video"
                            return@clickable
                        }
                        val byUrl = candidateVideos.associateBy { it.videoUrl }
                        val paths = selectedUrls.map { url ->
                            byUrl[url]?.let { OnlineMediaLibrary.rememberMeta(context, OnlineMediaLibrary.KIND_VIDEO, it) }
                            "${OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX}$url"
                        }
                        PlaylistManager.createPlaylistWithPaths(context, finalName, "VIDEO", isOnline = true, paths = paths)
                        Toast.makeText(context, "Created \"$finalName\" (${paths.size} videos)", Toast.LENGTH_SHORT).show()
                        onCreated()
                        onDismiss()
                    }
                }
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            if (busy) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
                Text(
                    text = if (mode == 0) "Create Playlist" else "Create Playlist (${selectedUrls.size})",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
