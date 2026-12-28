package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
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
import kotlin.math.roundToInt

/**
 * Viaura PlaylistBottomSheet for creating a Vitube (Online Video) playlist:
 * - Underline tab switcher ("Playlist URL" | "Select videos") matching Network / app underline style
 * - ViauraOutlinedTextField rounded boxes + standard SheetButtonsRow (Cancel / Create)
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
    val density = LocalDensity.current
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    var mode by remember { mutableStateOf(0) } // 0 = Playlist URL, 1 = Select videos
    var name by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val selectedUrls = remember { mutableStateListOf<String>() }

    val tabBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val selectedBounds = tabBounds[mode]
    val targetLeft = selectedBounds?.first ?: 0f
    val targetRight = (selectedBounds?.first ?: 0f) + (selectedBounds?.second ?: 0f)
    val prevMode = remember { intArrayOf(mode) }
    val movingRight = mode >= prevMode[0]
    SideEffect { prevMode[0] = mode }
    val fastSpec = tween<Float>(durationMillis = 200, easing = FastOutSlowInEasing)
    val slowSpec = tween<Float>(durationMillis = 320, easing = FastOutSlowInEasing)
    val leftEdge by animateFloatAsState(targetLeft, if (movingRight) slowSpec else fastSpec, label = "VplTabL")
    val rightEdge by animateFloatAsState(targetRight, if (movingRight) fastSpec else slowSpec, label = "VplTabR")

    fun submitCreate() {
        if (busy) return
        if (mode == 0) {
            val trimmedUrl = urlInput.trim()
            val trimmedName = name.trim()
            if (trimmedUrl.isBlank() && trimmedName.isBlank()) {
                errorMsg = "Enter a playlist URL or a playlist name"
                return
            }
            if (trimmedUrl.isBlank()) {
                PlaylistManager.createPlaylist(context, trimmedName, "VIDEO", isOnline = true)
                Toast.makeText(context, "Playlist created", Toast.LENGTH_SHORT).show()
                onCreated()
                onDismiss()
                return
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
                return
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

    PlaylistBottomSheet(
        isDark = isDark,
        glassBlurTransparency = glassBlurTransparency,
        onDismiss = { if (!busy) onDismiss() }
    ) {
        Text(
            text = "Create playlist",
            fontSize = 22.sp,
            fontWeight = FontWeight.Medium,
            color = primary,
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
        )

        // Underline tab selector ("Playlist URL" | "Select videos")
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    listOf(0 to "Playlist URL", 1 to "Select videos").forEach { (idx, label) ->
                        val active = mode == idx
                        val textColor by animateColorAsState(
                            targetValue = if (active) primary else secondary,
                            animationSpec = tween(200),
                            label = "VplTabColor"
                        )
                        Column(
                            modifier = Modifier
                                .width(IntrinsicSize.Max)
                                .onGloballyPositioned { coords ->
                                    tabBounds[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    enabled = !busy
                                ) {
                                    errorMsg = null
                                    mode = idx
                                }
                                .padding(horizontal = 4.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = label,
                                color = textColor,
                                fontSize = 14.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                if (targetRight > targetLeft) {
                    val widthDp = with(density) { (rightEdge - leftEdge).coerceAtLeast(0f).toDp() }
                    val offsetDp = with(density) { leftEdge.toDp() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset { IntOffset(with(density) { offsetDp.toPx() }.roundToInt(), 0) }
                            .width(widthDp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(AccentGradient)
                    )
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(borderColor))
        }

        Spacer(Modifier.height(16.dp))

        if (mode == 0) {
            ViauraOutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it; errorMsg = null },
                label = "Playlist URL",
                isDark = isDark,
                singleLine = true,
                enabled = !busy,
                cornerRadius = 22.dp,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Paste a YouTube playlist URL, or leave blank to create an empty playlist",
                fontSize = 12.sp,
                color = secondary,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 14.dp)
            )
        }

        ViauraOutlinedTextField(
            value = name,
            onValueChange = { name = it; errorMsg = null },
            label = if (mode == 0) "Playlist name (optional for URL)" else "Playlist name",
            isDark = isDark,
            singleLine = true,
            enabled = !busy,
            cornerRadius = 22.dp,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth()
        )

        if (mode == 1) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Tap videos to add (${selectedUrls.size} selected)",
                color = secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(8.dp))
            if (candidateVideos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No recent or feed videos loaded yet.", color = secondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(candidateVideos, key = { "sel_${it.videoUrl}" }) { v ->
                        val picked = selectedUrls.contains(v.videoUrl)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (picked) {
                                        if (isDark) Color(0x285AB2FF) else Color(0x1E5AB2FF)
                                    } else {
                                        if (isDark) Color(0x14FFFFFF) else Color(0x0A000000)
                                    }
                                )
                                .border(
                                    width = if (picked) 1.dp else 0.7.dp,
                                    color = if (picked) Color(0xFF5AB2FF) else borderColor,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    errorMsg = null
                                    if (picked) selectedUrls.remove(v.videoUrl) else selectedUrls.add(v.videoUrl)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OmThumb(
                                v.thumbnailUrl,
                                Modifier.width(68.dp).height(40.dp).clip(RoundedCornerShape(9.dp)),
                                isDark
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(v.title, color = primary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (v.artist.isNotBlank()) {
                                    Text(v.artist, color = secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(Modifier.width(8.dp))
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
            Spacer(Modifier.height(10.dp))
            Text(errorMsg!!, color = Color(0xFFEF4444), fontSize = 12.sp)
        }

        Spacer(Modifier.height(18.dp))
        SheetButtonsRow(
            isDark = isDark,
            confirmLabel = if (mode == 0) "Create" else "Create (${selectedUrls.size})",
            confirmEnabled = !busy,
            onCancel = { if (!busy) onDismiss() },
            onConfirm = { submitCreate() },
            isLoading = busy
        )
    }
}
