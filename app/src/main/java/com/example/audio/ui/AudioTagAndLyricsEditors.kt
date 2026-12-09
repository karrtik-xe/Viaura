package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.download.AudioTagger
import com.example.domain.lyrics.Lyrics
import com.example.domain.lyrics.SyncedLine
import com.example.player.AudioPlaybackManager
import com.example.ui.screens.AudioTrackItem
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.LyricsTextCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTagEditorSheet(
    track: AudioTrackItem,
    isDark: Boolean,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val containerBg = if (isDark) Color(0xFF0E1526) else Color(0xFFF6F9FF)
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var year by remember(track.id) { mutableStateOf("") }
    var genre by remember(track.id) { mutableStateOf("") }
    var lyricsText by remember(track.id) { mutableStateOf(track.lyricsText) }
    var pickedCoverBytes by remember(track.id) { mutableStateOf<ByteArray?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    withContext(Dispatchers.Main) { pickedCoverBytes = bytes }
                }
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = primaryText,
        unfocusedTextColor = primaryText,
        focusedBorderColor = AccentSkyBlueStrong,
        unfocusedBorderColor = borderColor,
        focusedLabelColor = AccentSkyBlueStrong,
        unfocusedLabelColor = secondaryText,
        cursorColor = AccentSkyBlueStrong
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = containerBg,
        contentColor = primaryText,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Edit Audio Tags (ID3)", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = primaryText)
                    Text(
                        text = track.path.substringAfterLast('/'),
                        fontSize = 11.5.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = secondaryText)
                }
            }

            // Cover Art Picker Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardBg)
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .clickable { imagePicker.launch("image/*") }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val bmp = remember(pickedCoverBytes) {
                    pickedCoverBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                }
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)),
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(54.dp))
                    } else {
                        Icon(Icons.Outlined.Image, contentDescription = null, tint = AccentSkyBlueStrong)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (pickedCoverBytes != null) "New Cover Art Selected" else "Change Cover Artwork",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText
                    )
                    Text("Tap to pick a JPEG or PNG image from gallery", fontSize = 11.5.sp, color = secondaryText)
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Track Title") },
                leadingIcon = { Icon(Icons.Outlined.MusicNote, contentDescription = null) },
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = artist,
                onValueChange = { artist = it },
                label = { Text("Artist") },
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = album,
                onValueChange = { album = it },
                label = { Text("Album") },
                leadingIcon = { Icon(Icons.Outlined.Album, contentDescription = null) },
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = year,
                    onValueChange = { year = it.take(10) },
                    label = { Text("Year") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.9f)
                )
                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text("Genre") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.4f)
                )
            }
            OutlinedTextField(
                value = lyricsText,
                onValueChange = { lyricsText = it },
                label = { Text("Embedded Lyrics (Plain or .lrc)") },
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 180.dp)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AccentGradient)
                    .clickable(enabled = !isSaving) {
                        scope.launch {
                            isSaving = true
                            val ok = withContext(Dispatchers.IO) {
                                AudioTagger.writeTagsSafely(
                                    context = context,
                                    filePath = track.path,
                                    uri = track.uri,
                                    title = title.trim(),
                                    artist = artist.trim(),
                                    album = album.trim(),
                                    year = year.trim(),
                                    genre = genre.trim(),
                                    lyrics = lyricsText,
                                    cover = pickedCoverBytes
                                )
                            }
                            isSaving = false
                            if (ok) {
                                AudioPlaybackManager.applyEditedTrackMetadata(
                                    context = context,
                                    trackId = track.id,
                                    title = title.trim(),
                                    artist = artist.trim(),
                                    album = album.trim(),
                                    lyricsText = lyricsText
                                )
                                Toast.makeText(context, "Audio tags saved", Toast.LENGTH_SHORT).show()
                                onSaved()
                                onDismiss()
                            } else {
                                Toast.makeText(
                                    context,
                                    "Could not write tags (supports MP3, M4A, FLAC with storage access)",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("Save Tags to File", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

private data class EditableLrcLine(
    val timeMs: Int,
    val text: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSyncEditorSheet(
    track: AudioTrackItem,
    lyricsModel: Lyrics?,
    currentPositionMs: Long,
    isDark: Boolean,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val containerBg = if (isDark) Color(0xFF0E1526) else Color(0xFFF6F9FF)
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    val lines = remember(track.id) {
        mutableStateListOf<EditableLrcLine>().apply {
            val synced = lyricsModel?.synced
            if (!synced.isNullOrEmpty()) {
                synced.forEach { add(EditableLrcLine(it.time.coerceAtLeast(0), it.line)) }
            } else {
                val raw = track.lyricsText.ifBlank { lyricsModel?.plain?.joinToString("\n").orEmpty() }
                raw.lines().filter { it.isNotBlank() }.forEachIndexed { idx, l ->
                    add(EditableLrcLine(idx * 4000, l.replace(Regex("^\\[\\d+:\\d+(?:\\.\\d+)?]"), "").trim()))
                }
            }
        }
    }

    fun formatTs(ms: Int): String {
        val safe = ms.coerceAtLeast(0)
        val min = safe / 60_000
        val sec = (safe / 1_000) % 60
        val hun = (safe % 1_000) / 10
        return String.format(Locale.US, "%02d:%02d.%02d", min, sec, hun)
    }

    fun shiftAll(deltaMs: Int) {
        for (i in lines.indices) {
            lines[i] = lines[i].copy(timeMs = (lines[i].timeMs + deltaMs).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = containerBg,
        contentColor = primaryText,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Lyrics Timing & LRC Editor", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = primaryText)
                    Text("Shift all lines or tap Stamp to sync to playback", fontSize = 11.5.sp, color = secondaryText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = secondaryText)
                }
            }

            // Global shift controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "-1.0s" to -1000,
                    "-0.5s" to -500,
                    "-0.1s" to -100,
                    "+0.1s" to 100,
                    "+0.5s" to 500,
                    "+1.0s" to 1000
                ).forEach { (label, delta) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(cardBg)
                            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                            .clickable { shiftAll(delta) }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlueStrong)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(lines) { idx, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cardBg)
                            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AccentSkyBlueStrong.copy(alpha = 0.16f))
                                .clickable { AudioPlaybackManager.seekTo(item.timeMs.toLong()) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = formatTs(item.timeMs),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentSkyBlueStrong
                            )
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = item.text,
                            onValueChange = { lines[idx] = item.copy(text = it) },
                            textStyle = androidx.compose.ui.text.TextStyle(color = primaryText, fontSize = 13.sp),
                            cursorBrush = SolidColor(AccentSkyBlueStrong),
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AccentGradient)
                                .clickable {
                                    lines[idx] = item.copy(timeMs = currentPositionMs.toInt().coerceAtLeast(0))
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Icon(Icons.Outlined.Timer, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                Text("Stamp", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AccentGradient)
                    .clickable {
                        val sorted = lines.sortedBy { it.timeMs }
                        val newModel = Lyrics(
                            synced = sorted.map { SyncedLine(time = it.timeMs, line = it.text) },
                            plain = sorted.map { it.text }
                        )
                        val lrcOut = LyricsTextCodec.toLrc(newModel)
                        scope.launch {
                            val savedToDisk = withContext(Dispatchers.IO) {
                                runCatching {
                                    val audioFile = File(track.path)
                                    val parent = audioFile.parentFile
                                    if (parent != null && parent.isDirectory && parent.canWrite()) {
                                        val lrcFile = File(parent, "${audioFile.nameWithoutExtension}.lrc")
                                        lrcFile.writeText(lrcOut, Charsets.UTF_8)
                                        true
                                    } else false
                                }.getOrDefault(false)
                            }
                            AudioPlaybackManager.applyEditedLyrics(track, lrcOut)
                            Toast.makeText(
                                context,
                                if (savedToDisk) "Saved .lrc file & updated lyrics" else "Updated synced lyrics",
                                Toast.LENGTH_SHORT
                            ).show()
                            onSaved()
                            onDismiss()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Save Synced Lyrics (.lrc)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
