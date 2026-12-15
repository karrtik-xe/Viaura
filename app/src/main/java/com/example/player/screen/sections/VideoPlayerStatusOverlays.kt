package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AudioFileTreeDialog
import com.example.ui.components.SubtitleFileTreeDialog
import com.example.util.media.PlaybackFailureCategory
import com.example.util.media.PlaybackFailureInfo
import com.example.util.media.ServerFailureDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Error/retry overlays (all-servers-failed, episode resolve error) and in-app subtitle/audio
 * file tree dialogs rendered above the video player surface.
 * Feature: Video Player Status & Picker Overlays. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */
@Composable
internal fun VideoFailureExplanationCard(
    failure: PlaybackFailureInfo,
    canSwitchServer: Boolean,
    onSwitchServer: () -> Unit,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF111827).copy(alpha = 0.9f))
                .padding(20.dp)
        ) {
            Text(
                text = failure.title,
                color = Color(0xFFF87171),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = failure.summary,
                color = Color.White,
                fontSize = 13.5.sp
            )
            if (failure.suggestion.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = failure.suggestion,
                    color = Color(0xFF7DD3FC),
                    fontSize = 12.5.sp
                )
            }
            if (failure.serverDetails.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    failure.serverDetails.take(4).forEach { d ->
                        val label = listOfNotNull(d.server.takeIf { it.isNotBlank() }, d.quality?.takeIf { it.isNotBlank() }).joinToString(" · ")
                        Text(
                            text = "• $label: ${d.reason}",
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 11.5.sp,
                            maxLines = 2
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (canSwitchServer) {
                    OutlinedButton(
                        onClick = onSwitchServer,
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Text("Refresh Links", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2979FF),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text("Retry", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
internal fun VideoAllServersFailedOverlay(state: VideoPlayerScreenState) {
    val session = state.pluginSession
    if (state.allServersFailed && session != null) {
        val context = state.context
        val controller = state.controller
        val details = session.servers.map { s ->
            ServerFailureDetail(
                server = s.server,
                quality = s.quality,
                reason = session.serverFailureReasons[s.link] ?: "Did not play"
            )
        }
        val failure = com.example.util.media.MediaPlayback.diagnoseFailure(null, details)
        VideoFailureExplanationCard(
            failure = failure,
            canSwitchServer = session.episodeLink.isNotBlank(),
            onSwitchServer = {
                state.allServersFailed = false
                state.failedServerLinks.clear()
                session.serverFailureReasons.clear()
                val loadKey = state.lastLoadedVideoKey
                val pos = controller.currentPositionMs.value
                val video = state.currentVideo
                state.coroutineScope.launch {
                    Toast.makeText(context, "Refreshing links…", Toast.LENGTH_SHORT).show()
                    com.example.util.media.MediaProviderRepository.forgetStreams(session.plugin.value, session.episodeLink)
                    val fresh = withContext(Dispatchers.IO) {
                        com.example.util.media.MediaPlayback.resolve(
                            context, session.plugin, session.episodeLink, session.episodeType,
                            session.episodeTitle, session.episodeIndex, verify = true, requireWorking = true
                        )
                    }
                    if (state.lastLoadedVideoKey != loadKey) return@launch
                    val stream = fresh.getOrNull()
                    if (stream == null) {
                        val diag = com.example.util.media.MediaPlayback.diagnoseFailure(fresh.exceptionOrNull())
                        state.playerNotificationMessage = "${diag.title}: ${diag.summary}"
                        state.playerNotificationKey++
                        state.allServersFailed = true
                    } else if (video != null) {
                        com.example.util.media.MediaPlayback.toVideoItem(
                            context, session.plugin, video.displayName, video.thumbnailUrl.orEmpty(), stream, session
                        )
                        state.pluginServerIndex = session.selectedServer
                        controller.clearError()
                        state.openPluginStream(stream, pos, loadKey, followPosition = true)
                        state.attachPluginSubtitles(stream.subtitles.ifEmpty { session.subtitles }, loadKey)
                    }
                }
            },
            onRetry = {
                state.allServersFailed = false
                state.failedServerLinks.clear()
                state.switchPluginServer(0, automatic = true)
            }
        )
    }
}

@Composable
internal fun VideoResolveErrorOverlay(state: VideoPlayerScreenState) {
    val resolveError = state.queuedResolveError
    if (resolveError != null && !state.queuedResolving) {
        val failure = state.queuedResolveFailure ?: PlaybackFailureInfo(
            category = PlaybackFailureCategory.UNKNOWN,
            title = "Could Not Get Video",
            summary = resolveError,
            suggestion = "Pull down to refresh the title, check Network > Media bypass settings, or retry."
        )
        VideoFailureExplanationCard(
            failure = failure,
            canSwitchServer = false,
            onSwitchServer = {},
            onRetry = {
                state.queuedResolveError = null
                state.queuedResolveFailure = null
                state.playEpisodeAtIndex(state.currentVideoIndex)
            }
        )
    }
}

@Composable
internal fun VideoSubtitleAndAudioFileTrees(state: VideoPlayerScreenState) {
    val context = state.context
    val controller = state.controller
    val currentVideo = state.currentVideo
    val uiState = state.uiState
    val isLandscape = state.isLandscape
    val coroutineScope = state.coroutineScope

    if (state.showSubtitleFileTree) {
        SubtitleFileTreeDialog(
            initialVideoPath = currentVideo?.path,
            isLandscape = isLandscape,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onSubtitleSelected = { selectedFile ->
                coroutineScope.launch {
                    try {
                        if (state.importSubtitleFileSafely(selectedFile)) {
                            Toast.makeText(context, "Loaded Subtitle: ${selectedFile.name}", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "Failed to load subtitle file", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        t.printStackTrace()
                        Toast.makeText(context, "Error: ${t.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onOpenSystemPicker = {
                state.subtitleFilePicker.launch(arrayOf("*/*"))
            },
            onDismiss = {
                state.showSubtitleFileTree = false
            }
        )
    }

    if (state.showAudioFileTree) {
        AudioFileTreeDialog(
            initialVideoPath = currentVideo?.path,
            isLandscape = isLandscape,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onAudioSelected = { selectedFile ->
                coroutineScope.launch {
                    try {
                        if (selectedFile.exists() && selectedFile.length() > 0) {
                            state.hasManualAudioTrackSelection = true
                            val addedAudioId = controller.addExternalAudio(selectedFile.absolutePath, originalName = selectedFile.name)
                            if (addedAudioId != null && addedAudioId > 0) {
                                state.selectedAudioTrackId = addedAudioId
                                controller.setAudioTrack(addedAudioId)
                            } else {
                                val lastTrack = controller.audioTracks.value.lastOrNull()?.id
                                if (lastTrack != null && lastTrack > 0) {
                                    state.selectedAudioTrackId = lastTrack
                                    controller.setAudioTrack(lastTrack)
                                }
                            }
                            Toast.makeText(context, "Loaded Audio Track: ${selectedFile.name}", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "Failed to load audio file", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        Toast.makeText(context, "Error loading audio: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onOpenSystemPicker = {
                state.audioFilePicker.launch(arrayOf("audio/*", "*/*"))
            },
            onDismiss = {
                state.showAudioFileTree = false
            }
        )
    }
}
