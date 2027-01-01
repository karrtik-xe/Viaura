package com.example.agent

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.WindowManager
import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.AntigravityHubClient
import com.example.ai.SubtitleTranslationService
import com.example.download.MediaProbe
import com.example.player.AudioPlaybackManager
import com.example.player.VideoMiniPlayerManager
import com.example.ui.components.NavigationTab
import com.example.ui.components.toAudioTrackItem
import com.example.ui.screens.AudioTrackItem
import com.example.ui.screens.VideoItem
import com.example.ui.state.AppViewModel
import com.example.ui.state.ThemeMode
import com.example.util.AudioFileManager
import com.example.util.AudioLibraryCache
import com.example.util.DownloadManager
import com.example.util.DownloadSourceType
import com.example.util.DownloadStatus
import com.example.util.DownloadStore
import com.example.util.OnlineMusicService
import com.example.util.OnlineTrackResult
import com.example.util.PlaybackHistoryManager
import com.example.util.SleepTimerManager
import com.example.util.VideoFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.UUID

/**
 * Safe bridge executing real Viaura actions: playback (offline/online video & audio),
 * settings search/toggle (fixed Light/Dark/System switching), online search & channel lookup,
 * quality-aware online downloads, preview-gated video & audio rename, and subtitle translation.
 * Entry point: ViauraAgentController. Documented in: brain/categories/settings.md.
 */
data class AgentHostHooks(
    val viewModel: AppViewModel?,
    val getLibraryVideos: () -> List<VideoItem>,
    val playVideo: (VideoItem, List<VideoItem>) -> Unit,
    val openSettingsSheet: () -> Unit,
    val switchTab: (NavigationTab) -> Unit,
    val closeSettingsSheet: () -> Boolean = { false },
    val openFolder: (String) -> Boolean = { false },
    val openPlaylist: (String) -> Boolean = { false },
    val openOtube: () -> Unit = {},
    val openVitube: () -> Unit = {},
    val getTopOtubeTracks: () -> List<OnlineTrackResult> = { emptyList() },
    val appPlaces: () -> String = { "" }
)

internal object ViauraAgentActionExecutor {

    data class ExecutionSummary(
        val chips: List<AgentActionChip>,
        val pendingRename: AgentPendingRename? = null,
        val pendingDownload: AgentPendingDownload? = null,
        val pendingConfirm: AgentPendingConfirm? = null,
        val onlineResults: List<AgentOnlineResult> = emptyList(),
        val notes: List<String> = emptyList()
    )

    fun buildContextSnippet(context: Context, host: AgentHostHooks?): String {
        val last = PlaybackHistoryManager.getLastWatchedRecord(context)
        val ui = host?.viewModel?.uiState?.value
        val ps = ui?.playerSettings
        val videos = host?.getLibraryVideos().orEmpty()
        val songs = AudioLibraryCache.getCachedTracks().orEmpty()
        return buildString {
            append("Last watched video: ")
            if (last != null) append("${last.title} (${(last.progressFraction * 100).toInt()}%, path=${last.path})")
            else append("none")
            append("\nLibrary videos count: ${videos.size}")
            if (videos.isNotEmpty()) {
                append("\nSample videos: ")
                append(videos.take(12).joinToString(" | ") { "${it.displayName} [path=${it.path}]" })
            }
            append("\nOffline audio count: ${songs.size}")
            if (songs.isNotEmpty()) {
                append("\nSample audio: ")
                append(songs.take(10).joinToString(" | ") { "${it.title} [path=${it.path}]" })
            }
            val onScreen = ViauraAgentDownloadDirector.visible
            if (onScreen.isNotEmpty()) {
                append("\nOnline videos on screen: ")
                append(onScreen.take(20).joinToString(" | ") { "${it.title} [url=${it.url}]" })
            }
            val videoBridge = ViauraAgentController.activeVideoPlayer()
            val miniVideo = VideoMiniPlayerManager.session.value
            if (videoBridge != null) {
                val vc = videoBridge.controllerRef.get()
                append("\nActive video player (fullscreen): title=${videoBridge.currentTitle()}, playing=${vc?.isPlaying?.value}, speed=${vc?.playbackSpeed?.value}x, pos=${(vc?.currentPositionMs?.value ?: 0L) / 1000}s/${(vc?.durationMs?.value ?: 0L) / 1000}s, hasNext=${videoBridge.hasNext()}, hasPrev=${videoBridge.hasPrevious()}")
            } else if (miniVideo != null) {
                val vc = miniVideo.controller
                append("\nActive video player (mini): title=${miniVideo.video.displayName}, playing=${vc.isPlaying.value}, speed=${vc.playbackSpeed.value}x, pos=${vc.currentPositionMs.value / 1000}s/${vc.durationMs.value / 1000}s")
            }
            val audioTrack = AudioPlaybackManager.currentTrack.value
            if (audioTrack != null) {
                append("\nActive audio player: title=${audioTrack.title}, artist=${audioTrack.artist}, playing=${AudioPlaybackManager.isPlaying.value}, speed=${AudioPlaybackManager.playbackSpeed.value}x, shuffle=${AudioPlaybackManager.isShuffle.value}, repeat=${AudioPlaybackManager.repeatMode.value}, pos=${AudioPlaybackManager.currentPositionMs.value / 1000}s/${AudioPlaybackManager.durationMs.value / 1000}s")
            }
            if (SleepTimerManager.isActive.value) {
                append("\nSleep timer: active (${SleepTimerManager.formatCountdown(SleepTimerManager.remainingMs.value)} remaining)")
            }
            runCatching {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val pct = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / max
                append("\nMusic volume: $pct%")
            }
            append("\nScreen share active: ${ViauraAgentScreenShare.isActive()}")
            append("\n").append(host?.appPlaces?.invoke().orEmpty())
            if (ui != null && ps != null) {
                append("\nCurrent settings: themeMode=${ui.themeMode}, amoled=${ui.amoledBlackMode}, ")
                append("liquidGlass=${ui.liquidGlassMode}, haptics=${ui.hapticFeedback}, ")
                append("backgroundPlayback=${ui.backgroundPlayback}, showRecentsTab=${ui.showRecentsTab}, ")
                append("showMediaServersTab=${ui.showMediaServersTab}, showMusicTab=${ui.showMusicTab}, ")
                append("autoSkipIntro=${ps.autoSkipIntro}, autoSkipOutro=${ps.autoSkipOutro}, ")
                append("rememberBrightness=${ps.rememberBrightness}, autoPip=${ps.autoPictureInPicture}, ")
                append("videoMiniPlayer=${ps.videoMiniPlayer}, pinnedLayout=${ps.portraitChannelPlayer}, ")
                append("deband=${ps.videoDeband}, anime4k=${ps.videoAnime4k}, smoothMotion=${ps.smoothMotion}, ")
                append("autoFrameRate=${ps.autoFrameRate}, audioPassthrough=${ps.audioPassthrough}, ")
                append("brightnessGestures=${ps.brightnessGestures}, volumeGestures=${ps.volumeGestures}, ")
                append("pinchToZoom=${ps.pinchToZoom}, holdMultiSpeed=${ps.holdMultiSpeed}, ")
                append("lockScreenSingleTapPlayPause=${ps.lockScreenSingleTapPlayPause}, enableDoubleTap=${ps.enableDoubleTap}")
            }
        }
    }

    suspend fun executeAll(
        context: Context,
        actions: JSONArray?,
        host: AgentHostHooks?,
        onBackgroundUpdate: (String) -> Unit,
        onDownloadEnqueued: (title: String, url: String) -> Unit
    ): ExecutionSummary {
        if (actions == null || actions.length() == 0) return ExecutionSummary(emptyList())
        val chips = mutableListOf<AgentActionChip>()
        val notes = mutableListOf<String>()
        val onlineResults = mutableListOf<AgentOnlineResult>()
        var pendingRename: AgentPendingRename? = null
        var pendingDownload: AgentPendingDownload? = null
        var pendingConfirm: AgentPendingConfirm? = null

        for (i in 0 until actions.length()) {
            val a = actions.optJSONObject(i) ?: continue
            val type = a.optString("type").lowercase()
            when (type) {
                "media_control" -> {
                    val action = a.optString("action").lowercase()
                    val target = a.optString("target", "auto").lowercase()
                    val (label, ok) = withContext(Dispatchers.Main) { applyMediaControl(context, action, target) }
                    chips += AgentActionChip(label, ok)
                }
                "seek_relative" -> {
                    val sec = a.optInt("seconds", 10)
                    val target = a.optString("target", "auto").lowercase()
                    val (label, ok) = withContext(Dispatchers.Main) { applySeek(sec, null, target) }
                    chips += AgentActionChip(label, ok)
                }
                "seek_to" -> {
                    val sec = a.optInt("seconds", 0)
                    val target = a.optString("target", "auto").lowercase()
                    val (label, ok) = withContext(Dispatchers.Main) { applySeek(0, sec, target) }
                    chips += AgentActionChip(label, ok)
                }
                "set_speed" -> {
                    val spd = if (a.has("speed")) a.optDouble("speed").toFloat() else null
                    val delta = if (a.has("delta")) a.optDouble("delta").toFloat() else null
                    val target = a.optString("target", "auto").lowercase()
                    val (label, ok) = withContext(Dispatchers.Main) { applySpeed(spd, delta, target) }
                    chips += AgentActionChip(label, ok)
                }
                "sleep_timer" -> {
                    val action = a.optString("action", "set").lowercase()
                    val mins = a.optInt("minutes", 0)
                    val (label, ok) = withContext(Dispatchers.Main) { applySleepTimer(action, mins) }
                    chips += AgentActionChip(label, ok)
                }
                "audio_mode" -> {
                    val action = a.optString("action").lowercase()
                    val (label, ok) = withContext(Dispatchers.Main) { applyAudioMode(context, action) }
                    chips += AgentActionChip(label, ok)
                }
                "video_control" -> {
                    val action = a.optString("action").lowercase()
                    val valueMs = a.optLong("valueMs", 0L)
                    val enabled = if (a.has("enabled")) a.optBoolean("enabled", true) else null
                    val (label, ok) = withContext(Dispatchers.Main) { applyVideoControl(action, valueMs, enabled) }
                    chips += AgentActionChip(label, ok)
                }
                "set_volume" -> {
                    val pct = if (a.has("percent")) a.optInt("percent") else null
                    val delta = if (a.has("delta")) a.optInt("delta") else null
                    val mute = if (a.has("mute")) a.optBoolean("mute") else null
                    val (label, ok) = withContext(Dispatchers.Main) { applyVolume(context, pct, delta, mute) }
                    chips += AgentActionChip(label, ok)
                }
                "set_brightness" -> {
                    val pct = if (a.has("percent")) a.optInt("percent") else null
                    val delta = if (a.has("delta")) a.optInt("delta") else null
                    val auto = a.optBoolean("auto", false)
                    val (label, ok) = withContext(Dispatchers.Main) { applyBrightness(pct, delta, auto) }
                    chips += AgentActionChip(label, ok)
                }
                "screen_share" -> {
                    val enabled = a.optBoolean("enabled", true)
                    withContext(Dispatchers.Main) { ViauraAgentCommandRunner.setScreenShare(context, enabled) }
                    chips += AgentActionChip(if (enabled) "Requesting screen share..." else "Screen share OFF", true)
                }
                "mute_self" -> {
                    withContext(Dispatchers.Main) { ViauraAgentController.muteSelfFromVoice() }
                    chips += AgentActionChip("Call mic muted (tap Mute to unmute)", true)
                }
                "open_otube" -> {
                    val ok = ViauraAgentAppControl.openOtube(host)
                    chips += AgentActionChip(if (ok) "Opened Otube" else "Otube unavailable", ok)
                }
                "play_top_otube" -> {
                    val (label, ok) = playTopOtube(context, host)
                    chips += AgentActionChip(label, ok)
                }
                "open_vitube" -> {
                    val ok = ViauraAgentAppControl.openVitube(host)
                    chips += AgentActionChip(if (ok) "Opened Vitube" else "Vitube unavailable", ok)
                }
                "pause_downloads", "resume_downloads" -> {
                    val resume = type == "resume_downloads"
                    DownloadStore.init(context)
                    val items = DownloadStore.items.value.filter {
                        if (resume) it.status == DownloadStatus.PAUSED else it.isActive
                    }
                    items.forEach {
                        if (resume) DownloadManager.resume(context, it.id) else DownloadManager.pause(context, it.id)
                    }
                    chips += AgentActionChip(if (items.isEmpty()) "No matching downloads" else "${if (resume) "Resumed" else "Paused"} ${items.size} download(s)", items.isNotEmpty())
                }
                "propose_delete_videos", "propose_delete_audio", "propose_move_videos", "propose_move_audio" -> {
                    val arr = a.optJSONArray("paths")
                    val destDir = a.optString("destDir").trim()
                    val isVideo = type.endsWith("_videos")
                    val isMove = type.startsWith("propose_move_")
                    val confirmItems = mutableListOf<AgentConfirmItem>()
                    if (arr != null) {
                        for (j in 0 until arr.length()) {
                            val p = arr.optString(j).trim()
                            if (p.isNotBlank() && File(p).exists()) confirmItems += AgentConfirmItem(p, File(p).name)
                        }
                    }
                    if (confirmItems.isEmpty()) {
                        chips += AgentActionChip("No matching files found", false)
                    } else if (isMove && destDir.isBlank()) {
                        chips += AgentActionChip("Missing destination folder", false)
                    } else {
                        val verb = if (isMove) "Move" else "Delete"
                        val noun = if (isVideo) "video" else "song"
                        val summary = "$verb ${confirmItems.size} $noun(s)${if (isMove) " → ${File(destDir).name}" else ""}"
                        pendingConfirm = AgentPendingConfirm(
                            id = UUID.randomUUID().toString(),
                            kind = type.removePrefix("propose_"),
                            items = confirmItems,
                            destPath = destDir,
                            summary = summary
                        )
                        notes += "⚠️ Confirm करने के लिए बोलिए **\"हाँ कर दो\"** या नीचे **Confirm** बटन दबाइए: $summary"
                        chips += AgentActionChip("Waiting for confirmation", true)
                    }
                }
                "play_last_video" -> {
                    val last = PlaybackHistoryManager.getLastWatchedRecord(context)
                    if (last == null) chips += AgentActionChip("No recent video", false)
                    else if (host == null) chips += AgentActionChip("Player unavailable", false)
                    else {
                        val lib = host.getLibraryVideos()
                        val item = lib.firstOrNull { it.path == last.path } ?: VideoItem(
                            id = if (last.videoId > 0) last.videoId else 1L,
                            uri = if (last.uriString.isNotBlank()) runCatching { Uri.parse(last.uriString) }.getOrDefault(Uri.EMPTY) else Uri.EMPTY,
                            displayName = last.title.ifBlank { last.path.substringAfterLast('/') },
                            path = last.path, sizeBytes = 0L, durationMs = last.durationMs,
                            dateModified = last.lastWatchedTimestamp / 1000L, isNew = false
                        )
                        withContext(Dispatchers.Main) {
                            host.playVideo(item, if (lib.any { it.path == item.path }) lib else listOf(item))
                        }
                        chips += AgentActionChip("Playing: ${item.displayName}", true)
                    }
                }
                "play_video" -> {
                    val q = a.optString("query").trim()
                    val lib = host?.getLibraryVideos().orEmpty()
                    val found = lib.firstOrNull { it.displayName.contains(q, true) || it.path.contains(q, true) }
                    if (found != null && host != null) {
                        withContext(Dispatchers.Main) { host.playVideo(found, lib) }
                        chips += AgentActionChip("Playing: ${found.displayName}", true)
                    } else chips += AgentActionChip("Video not found: $q", false)
                }
                "play_offline_audio", "search_offline_audio" -> {
                    val q = a.optString("query").trim()
                    val songs = AudioLibraryCache.getCachedTracks().orEmpty()
                    val found = songs.firstOrNull { it.title.contains(q, true) || it.artist.contains(q, true) }
                    if (found != null) {
                        withContext(Dispatchers.Main) {
                            AudioPlaybackManager.playTrack(context, found, songs)
                            AudioPlaybackManager.openFullScreen()
                        }
                        chips += AgentActionChip("Playing audio: ${found.title}", true)
                    } else chips += AgentActionChip("Offline audio not found: $q", false)
                }
                "search_online_music", "play_online_song" -> {
                    val q = a.optString("query").trim()
                    if (q.isNotBlank()) {
                        onBackgroundUpdate("Searching song: $q...")
                        val tracks = runCatching { OnlineMusicService.searchMusicSongs(q, 5) }.getOrDefault(emptyList())
                        if (tracks.isEmpty()) chips += AgentActionChip("No songs found for $q", false)
                        else if (type == "play_online_song") {
                            val pick = tracks.first()
                            val ok = playOnlineTrack(context, pick.toAudioTrackItem(), tracks.map { it.toAudioTrackItem() })
                            chips += AgentActionChip(if (ok) "Playing: ${pick.title}" else "Failed to play ${pick.title}", ok)
                        } else {
                            tracks.forEach { t ->
                                onlineResults += AgentOnlineResult(t.title, t.artist, t.videoUrl, isAudio = true, thumbnailUrl = t.thumbnailUrl)
                            }
                            chips += AgentActionChip("Found ${tracks.size} song(s)", true)
                        }
                    }
                }
                "search_online_videos", "search_online_channel" -> {
                    val q = a.optString("query").trim()
                    if (q.isNotBlank()) {
                        onBackgroundUpdate("Searching online: $q...")
                        if (type == "search_online_channel") {
                            val ch = runCatching { OnlineMusicService.searchArtistChannel(q) }.getOrNull()
                            if (ch != null) {
                                notes += "Channel found: **${ch.name}** (${ch.subscriberCountText.orEmpty()})"
                                chips += AgentActionChip("Channel: ${ch.name}", true)
                            } else chips += AgentActionChip("Channel not found: $q", false)
                        } else {
                            val page = runCatching { OnlineMusicService.searchVideoPage(q).second }.getOrNull()
                            val items = page?.items.orEmpty().take(5)
                            if (items.isEmpty()) chips += AgentActionChip("No online videos found", false)
                            else {
                                items.forEach { v ->
                                    onlineResults += AgentOnlineResult(v.title, v.artist, v.videoUrl, isAudio = false, thumbnailUrl = v.thumbnailUrl)
                                }
                                chips += AgentActionChip("Found ${items.size} video(s)", true)
                            }
                        }
                    }
                }
                "download_online_video", "download_online_audio" -> {
                    val q = a.optString("query").ifBlank { a.optString("title") }.trim()
                    val directUrl = a.optString("url").trim()
                    val qualityRaw = a.optString("quality").trim()
                    val isAudio = type == "download_online_audio"
                    val onScreen = ViauraAgentDownloadDirector.findVisible(directUrl.ifBlank { q })
                    if (onScreen != null) {
                        // the video is in the list on screen: download it there, visibly, step by step
                        val height = Regex("""(\d{3,4})p?""").find(qualityRaw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                        withContext(Dispatchers.Main) { com.example.agent.ViauraAgentController.setSheetVisible(false) }
                        ViauraAgentDownloadDirector.enqueue(onScreen, height, isAudio)
                        chips += AgentActionChip("Downloading: ${onScreen.title.take(40)}", true)
                        continue
                    }
                    val targetUrl: String
                    val titleHint: String
                    val channelHint: String
                    if (directUrl.startsWith("http")) {
                        targetUrl = directUrl; titleHint = q.ifBlank { "Online Media" }; channelHint = ""
                    } else if (q.isNotBlank()) {
                        onBackgroundUpdate("Searching to download: $q...")
                        val match = if (isAudio) {
                            runCatching { OnlineMusicService.searchMusicSongs(q, 1).firstOrNull() }.getOrNull()
                        } else {
                            runCatching { OnlineMusicService.searchVideoPage(q).second.items.firstOrNull() }.getOrNull()
                        }
                        if (match == null) { chips += AgentActionChip("Not found: $q", false); continue }
                        targetUrl = match.videoUrl; titleHint = match.title; channelHint = match.artist
                    } else { chips += AgentActionChip("Missing video title or link", false); continue }

                    val maxH = Regex("""(\d{3,4})p?""").find(qualityRaw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    if (qualityRaw.isBlank() && !isAudio) {
                        val opts = listOf(
                            AgentDownloadQualityOption("1080p", false, 1080),
                            AgentDownloadQualityOption("720p", false, 720),
                            AgentDownloadQualityOption("480p", false, 480),
                            AgentDownloadQualityOption("360p", false, 360),
                            AgentDownloadQualityOption("Audio only", true, 0)
                        )
                        pendingDownload = AgentPendingDownload(
                            id = UUID.randomUUID().toString(),
                            url = targetUrl, title = titleHint, channel = channelHint, options = opts
                        )
                        notes += "Found **$titleHint**${if (channelHint.isNotBlank()) " by $channelHint" else ""}. Pick a download quality below:"
                        chips += AgentActionChip("Choose download quality", true)
                    } else {
                        val (ok, msg) = enqueueOnlineDownload(context, targetUrl, isAudio, maxH, onBackgroundUpdate)
                        chips += AgentActionChip(msg, ok)
                        if (ok) onDownloadEnqueued(titleHint, targetUrl)
                    }
                }
                "set_setting", "toggle_setting" -> {
                    val key = a.optString("key").ifBlank { a.optString("setting") }
                    val value = if (a.has("value")) a.opt("value") else null
                    val (label, ok) = withContext(Dispatchers.Main) { applySetting(host?.viewModel, key, value) }
                    chips += AgentActionChip(label, ok)
                }
                "open_settings" -> {
                    val ok = ViauraAgentAppControl.openSettings(host, a.optString("tab"))
                    chips += AgentActionChip(if (ok) "Opened Settings" else "Settings unavailable", ok)
                }
                "navigate_tab" -> {
                    val tab = when (a.optString("tab").uppercase()) {
                        "HOME", "VIDEOS", "VIDEO" -> NavigationTab.HOME
                        "MUSIC", "AUDIO", "OTUBE" -> NavigationTab.MUSIC
                        "PLAYLISTS", "PLAYLIST" -> NavigationTab.PLAYLISTS
                        "NETWORK", "PROVIDERS" -> NavigationTab.NETWORK
                        "DOWNLOADS", "DOWNLOAD" -> NavigationTab.DOWNLOADS
                        else -> null
                    }
                    val hooks = if (tab != null) ViauraAgentAppControl.prepareNavigation(host) else null
                    if (tab != null && hooks != null) {
                        withContext(Dispatchers.Main) { hooks.switchTab(tab) }
                        chips += AgentActionChip("Opened ${tab.name.lowercase().replaceFirstChar { it.uppercase() }}", true)
                    } else chips += AgentActionChip("Unknown tab", false)
                }
                "open_folder", "open_playlist" -> {
                    val name = a.optString("name").trim()
                    val hooks = ViauraAgentAppControl.prepareNavigation(host)
                    val ok = name.isNotBlank() && hooks != null && withContext(Dispatchers.Main) {
                        if (type == "open_folder") hooks.openFolder(name) else hooks.openPlaylist(name)
                    }
                    chips += AgentActionChip(if (ok) "Opened $name" else "Not found: $name", ok)
                }
                "go_back" -> {
                    val ok = ViauraAgentAppControl.goBack(host)
                    chips += AgentActionChip(if (ok) "Went back" else "Already on the first screen", ok)
                }
                "tap" -> {
                    val ok = a.has("x") && a.has("y") &&
                        ViauraAgentAppControl.tap(a.optDouble("x").toFloat(), a.optDouble("y").toFloat())
                    chips += AgentActionChip(if (ok) "Tapped" else "Could not tap", ok)
                }
                "scroll" -> {
                    val ok = ViauraAgentAppControl.scroll(a.optString("direction", "down"))
                    chips += AgentActionChip(if (ok) "Scrolled" else "Could not scroll", ok)
                }
                "propose_rename", "rename_files", "propose_audio_rename" -> {
                    val isAudioRename = type == "propose_audio_rename"
                    val itemsArr = a.optJSONArray("items")
                    val list = mutableListOf<AgentRenamePreviewItem>()
                    if (itemsArr != null) {
                        for (j in 0 until itemsArr.length()) {
                            val obj = itemsArr.optJSONObject(j) ?: continue
                            val path = obj.optString("path")
                            val newName = obj.optString("newName").ifBlank { obj.optString("new_name") }
                            if (path.isNotBlank() && newName.isNotBlank() && File(path).exists()) {
                                list += AgentRenamePreviewItem(path, File(path).name, newName, isAudio = isAudioRename)
                            }
                        }
                    }
                    if (list.isNotEmpty()) {
                        pendingRename = AgentPendingRename(UUID.randomUUID().toString(), list)
                        chips += AgentActionChip("Rename preview (${list.size})", true)
                    } else chips += AgentActionChip("No matching files to rename", false)
                }
                "translate_subtitle" -> {
                    val srcPath = a.optString("path").ifBlank { a.optString("subtitlePath") }
                    val targetLang = a.optString("targetLang").ifBlank { a.optString("lang") }
                    val src = File(srcPath)
                    if (!src.isFile) chips += AgentActionChip("Subtitle not found", false)
                    else {
                        val settings = AiFeaturesSettingsStore.load(context).let {
                            if (targetLang.isNotBlank()) it.copy(translateLanguageCode = targetLang) else it
                        }
                        val out = File(src.parentFile, "${src.nameWithoutExtension}.${settings.translateLanguageCode}.${src.extension}")
                        onBackgroundUpdate("Translating ${src.name}...")
                        val res = SubtitleTranslationService.translateFile(context, src, out, settings) { p ->
                            onBackgroundUpdate("Translating ${p.completed}/${p.total}")
                        }
                        res.fold(
                            onSuccess = {
                                chips += AgentActionChip("Translated: ${it.file.name}", true)
                                notes += "Saved to `${it.file.absolutePath}`."
                            },
                            onFailure = { chips += AgentActionChip("Translate failed: ${it.message?.take(36)}", false) }
                        )
                    }
                }
            }
        }
        return ExecutionSummary(chips, pendingRename, pendingDownload, pendingConfirm, onlineResults, notes)
    }

    /** Opens Otube and plays the top track from Otube home/feed (falling back to a trending search). */
    suspend fun playTopOtube(context: Context, host: AgentHostHooks?): Pair<String, Boolean> {
        ViauraAgentAppControl.openOtube(host)
        val cached = host?.getTopOtubeTracks().orEmpty()
        val list = if (cached.isNotEmpty()) cached else {
            runCatching { OnlineMusicService.searchMusicSongs("trending top songs", 5) }.getOrDefault(emptyList())
        }
        val first = list.firstOrNull() ?: return "Otube खोला, लेकिन कोई song नहीं मिला।" to false
        val ok = playOnlineTrack(context, first.toAudioTrackItem(), list.map { it.toAudioTrackItem() })
        return (if (ok) "Otube पर चलाया: ${first.title}" else "गाना चला नहीं पाया: ${first.title}") to ok
    }

    suspend fun playOnlineTrack(context: Context, track: AudioTrackItem, queue: List<AudioTrackItem>): Boolean =
        withContext(Dispatchers.IO) {
            val cleanUrl = track.path.removePrefix("online://")
            val stream = OnlineMusicService.resolveStreamUrl(cleanUrl, track.title, track.artist)
            if (stream.isNullOrBlank()) return@withContext false
            withContext(Dispatchers.Main) {
                AudioPlaybackManager.playTrack(context, track.copy(path = stream), queue)
                AudioPlaybackManager.openFullScreen()
            }
            true
        }

    suspend fun enqueueOnlineDownload(
        context: Context,
        url: String,
        isAudio: Boolean,
        maxHeight: Int,
        onStatus: (String) -> Unit
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        onStatus("Fetching formats...")
        val info = MediaProbe.probe(context, url, emptyMap(), measureSizes = false, useCache = true).getOrNull()
            ?: return@withContext false to "Could not probe download link"
        if (isAudio || info.videos.isEmpty() || info.isAudioOnlySource) {
            val audio = info.audioQualities.maxByOrNull { it.bitrateKbps }
                ?: return@withContext false to "No audio stream available"
            val plan = MediaProbe.planForAudio(info, audio, true, true)
            val msg = DownloadManager.enqueuePlan(context, plan, DownloadSourceType.ONLINE_AUDIO, plan.qualityLabel.ifBlank { "Audio" }, audio.sizeBytes.coerceAtLeast(0L))
            return@withContext true to msg
        }
        val video = if (maxHeight > 0) {
            info.videos.filter { it.height <= maxHeight }.maxByOrNull { it.height } ?: info.videos.minByOrNull { it.height }
        } else info.videos.maxByOrNull { it.height }
        if (video == null) return@withContext false to "No video stream available"
        val attached = if (!video.muxed) info.audioTracks.take(1) else emptyList()
        val plan = MediaProbe.planForVideo(info, video, attached, emptyList(), info.chapters.isNotEmpty(), true)
        val total = if (video.sizeBytes > 0L) video.sizeBytes + attached.sumOf { it.sizeBytes.coerceAtLeast(0L) } else 0L
        val msg = DownloadManager.enqueuePlan(context, plan, DownloadSourceType.ONLINE_VIDEO, "${video.label} · MKV", total)
        true to "$msg (${video.label})"
    }

    suspend fun confirmRename(context: Context, pending: AgentPendingRename, host: AgentHostHooks?): Pair<Boolean, String> {
        val libVideos = host?.getLibraryVideos().orEmpty()
        val libAudios = AudioLibraryCache.getCachedTracks().orEmpty()
        val videoPairs = mutableListOf<Pair<VideoItem, String>>()
        var audioOk = 0
        var audioFail = 0
        pending.items.forEach { item ->
            val file = File(item.path)
            if (!file.exists()) return@forEach
            if (item.isAudio) {
                val track = libAudios.firstOrNull { it.path == item.path }
                if (track != null && AudioFileManager.renameAudio(context, track, item.newName)) audioOk++
                else audioFail++
            } else {
                val v = libVideos.firstOrNull { it.path == item.path }
                    ?: VideoItem(1L, Uri.EMPTY, file.name, file.absolutePath, file.length(), 0L, file.lastModified() / 1000L, false)
                videoPairs += v to item.newName
            }
        }
        val vr = if (videoPairs.isNotEmpty()) VideoFileManager.bulkRenameVideos(context, videoPairs) else null
        val totalOk = (vr?.renamed ?: 0) + audioOk
        val totalFail = (vr?.failed?.size ?: 0) + audioFail
        return (totalOk > 0 && totalFail == 0) to
            if (totalFail == 0) "Renamed $totalOk file(s)" else "Renamed $totalOk, failed $totalFail"
    }

    private fun toBool(raw: Any?, current: Boolean): Boolean = when (raw) {
        is Boolean -> raw
        is String -> when (raw.lowercase()) {
            "true", "on", "enable", "enabled", "1", "yes" -> true
            "false", "off", "disable", "disabled", "0", "no" -> false
            else -> !current
        }
        else -> !current
    }

    internal fun applySetting(vm: AppViewModel?, rawKey: String, value: Any?): Pair<String, Boolean> {
        if (vm == null) return "Settings unavailable" to false
        val ui = vm.uiState.value
        val ps = ui.playerSettings
        val k = rawKey.lowercase().replace("_", "").replace("-", "").replace(" ", "")
        return when (k) {
            "amoled", "amoledblack", "amoledblackmode" -> {
                val next = toBool(value, ui.amoledBlackMode); vm.setAmoledBlackMode(next); "AMOLED Black → ${onOff(next)}" to true
            }
            "lightmode", "lighttheme" -> {
                val mode = if (toBool(value, ui.themeMode != ThemeMode.LIGHT)) ThemeMode.LIGHT else ThemeMode.DARK
                vm.setThemeMode(mode); "Theme → ${mode.name}" to true
            }
            "darkmode", "theme", "thememode" -> {
                val mode = when (value) {
                    is Boolean -> if (value) ThemeMode.DARK else ThemeMode.LIGHT
                    else -> when (value?.toString()?.lowercase()?.trim()) {
                        "light", "false", "off", "day" -> ThemeMode.LIGHT
                        "system", "auto", "default" -> ThemeMode.SYSTEM
                        "dark", "true", "on", "night" -> ThemeMode.DARK
                        else -> if (ui.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
                    }
                }
                vm.setThemeMode(mode); "Theme → ${mode.name}" to true
            }
            "liquidglass", "liquidglassmode", "glass" -> {
                val next = toBool(value, ui.liquidGlassMode); vm.setLiquidGlassMode(next); "Liquid Glass → ${onOff(next)}" to true
            }
            "haptics", "haptic", "hapticfeedback" -> {
                val next = toBool(value, ui.hapticFeedback); vm.setHapticFeedback(next); "Haptics → ${onOff(next)}" to true
            }
            "backgroundplayback", "bgplay", "background" -> {
                val next = toBool(value, ui.backgroundPlayback); vm.setBackgroundPlayback(next); "Background Playback → ${onOff(next)}" to true
            }
            "showrecentstab", "recentstab" -> {
                val next = toBool(value, ui.showRecentsTab); vm.setShowRecentsTab(next); "Recents Tab → ${onOff(next)}" to true
            }
            "showmediaserverstab", "mediaserverstab" -> {
                val next = toBool(value, ui.showMediaServersTab); vm.setShowMediaServersTab(next); "Media Servers Tab → ${onOff(next)}" to true
            }
            "showmusictab", "musictab" -> {
                val next = toBool(value, ui.showMusicTab); vm.setShowMusicTab(next); "Music Tab → ${onOff(next)}" to true
            }
            "autoskipintro", "skipintro" -> {
                val next = toBool(value, ps.autoSkipIntro); vm.setPlayerSettings(ps.copy(autoSkipIntro = next)); "Auto Skip Intro → ${onOff(next)}" to true
            }
            "autoskipoutro", "skipoutro" -> {
                val next = toBool(value, ps.autoSkipOutro); vm.setPlayerSettings(ps.copy(autoSkipOutro = next)); "Auto Skip Outro → ${onOff(next)}" to true
            }
            "rememberbrightness" -> {
                val next = toBool(value, ps.rememberBrightness); vm.setPlayerSettings(ps.copy(rememberBrightness = next)); "Remember Brightness → ${onOff(next)}" to true
            }
            "autopip", "autopictureinpicture", "pip" -> {
                val next = toBool(value, ps.autoPictureInPicture); vm.setPlayerSettings(ps.copy(autoPictureInPicture = next)); "Auto PiP → ${onOff(next)}" to true
            }
            "videominiplayer", "miniplayer" -> {
                val next = toBool(value, ps.videoMiniPlayer); vm.setPlayerSettings(ps.copy(videoMiniPlayer = next)); "Video Mini Player → ${onOff(next)}" to true
            }
            "pinnedlayout", "portraitchannelplayer" -> {
                val next = toBool(value, ps.portraitChannelPlayer); vm.setPlayerSettings(ps.copy(portraitChannelPlayer = next)); "Pinned Layout → ${onOff(next)}" to true
            }
            "deband", "videodeband" -> {
                val next = toBool(value, ps.videoDeband); vm.setPlayerSettings(ps.copy(videoDeband = next)); "Deband → ${onOff(next)}" to true
            }
            "smoothmotion" -> {
                val next = toBool(value, ps.smoothMotion); vm.setPlayerSettings(ps.copy(smoothMotion = next)); "Smooth Motion → ${onOff(next)}" to true
            }
            "autoframerate" -> {
                val next = toBool(value, ps.autoFrameRate); vm.setPlayerSettings(ps.copy(autoFrameRate = next)); "Auto Frame Rate → ${onOff(next)}" to true
            }
            "audiopassthrough", "passthrough" -> {
                val next = toBool(value, ps.audioPassthrough); vm.setPlayerSettings(ps.copy(audioPassthrough = next)); "Audio Passthrough → ${onOff(next)}" to true
            }
            "brightnessgestures" -> {
                val next = toBool(value, ps.brightnessGestures); vm.setPlayerSettings(ps.copy(brightnessGestures = next)); "Brightness Gestures → ${onOff(next)}" to true
            }
            "volumegestures" -> {
                val next = toBool(value, ps.volumeGestures); vm.setPlayerSettings(ps.copy(volumeGestures = next)); "Volume Gestures → ${onOff(next)}" to true
            }
            "pinchtozoom", "pinchzoom" -> {
                val next = toBool(value, ps.pinchToZoom); vm.setPlayerSettings(ps.copy(pinchToZoom = next)); "Pinch to Zoom → ${onOff(next)}" to true
            }
            "holdmultispeed", "holdspeed" -> {
                val next = toBool(value, ps.holdMultiSpeed); vm.setPlayerSettings(ps.copy(holdMultiSpeed = next)); "Hold 2x Speed → ${onOff(next)}" to true
            }
            "locksingsletap", "lockscreensingletapplaypause" -> {
                val next = toBool(value, ps.lockScreenSingleTapPlayPause); vm.setPlayerSettings(ps.copy(lockScreenSingleTapPlayPause = next)); "Lock Single Tap → ${onOff(next)}" to true
            }
            "enabledoubletap", "doubletap" -> {
                val next = toBool(value, ps.enableDoubleTap); vm.setPlayerSettings(ps.copy(enableDoubleTap = next)); "Double Tap Seek → ${onOff(next)}" to true
            }
            "anime4k", "videoanime4k" -> {
                val mode = value?.toString()?.lowercase()?.takeIf { it in setOf("off", "mode_a", "mode_b", "mode_c", "mode_aa", "mode_bb", "mode_ca") }
                    ?: if (ps.videoAnime4k == "off") "mode_a" else "off"
                vm.setPlayerSettings(ps.copy(videoAnime4k = mode)); "Anime4K → $mode" to true
            }
            else -> ViauraAgentAppControl.applyExtraSetting(vm, k, value) ?: ("Unknown setting: $rawKey" to false)
        }
    }

    internal fun applyMediaControl(context: Context, action: String, target: String): Pair<String, Boolean> {
        val vb = ViauraAgentController.activeVideoPlayer()
        val mini = VideoMiniPlayerManager.session.value
        val hasAudio = AudioPlaybackManager.currentTrack.value != null
        val useVideo = when (target) {
            "video" -> vb != null || mini != null
            "audio" -> false
            else -> vb != null || mini != null
        }
        if (useVideo) {
            val vc = vb?.controllerRef?.get() ?: mini?.controller
            return when (action) {
                "play", "resume" -> { vc?.play(); "Video playing" to true }
                "pause" -> { vc?.pause(); "Video paused" to true }
                "toggle" -> { vc?.togglePlayPause(); "Video toggled" to true }
                "stop", "close" -> {
                    if (vb != null) vb.exitPlayer() else VideoMiniPlayerManager.close()
                    "Video stopped" to true
                }
                "next" -> {
                    val ok = if (vb != null) vb.playNext() else VideoMiniPlayerManager.skipNext()
                    (if (ok) "Next video" else "No next video") to ok
                }
                "previous", "prev" -> {
                    val ok = vb?.playPrevious() ?: false
                    (if (ok) "Previous video" else "No previous video") to ok
                }
                else -> "Unknown video action" to false
            }
        }
        if (target == "audio" || hasAudio) {
            if (!hasAudio && action != "play") return "No audio track loaded" to false
            return when (action) {
                "play", "resume" -> { AudioPlaybackManager.resume(context); "Audio playing" to true }
                "pause" -> { AudioPlaybackManager.pause(context); "Audio paused" to true }
                "toggle" -> { AudioPlaybackManager.togglePlayPause(context); "Audio toggled" to true }
                "stop", "close" -> { AudioPlaybackManager.closeAndStop(context); "Audio stopped" to true }
                "next" -> { AudioPlaybackManager.skipNext(context); "Next track" to true }
                "previous", "prev" -> { AudioPlaybackManager.skipPrevious(context); "Previous track" to true }
                else -> "Unknown audio action" to false
            }
        }
        return "No active video or audio player" to false
    }

    internal fun applySeek(deltaSeconds: Int, absoluteSeconds: Int?, target: String): Pair<String, Boolean> {
        val vb = ViauraAgentController.activeVideoPlayer()
        val mini = VideoMiniPlayerManager.session.value
        val hasAudio = AudioPlaybackManager.currentTrack.value != null
        val useVideo = when (target) {
            "video" -> vb != null || mini != null
            "audio" -> false
            else -> vb != null || mini != null
        }
        if (useVideo) {
            val vc = vb?.controllerRef?.get() ?: mini?.controller ?: return "No active video" to false
            val cur = vc.currentPositionMs.value
            val dur = vc.durationMs.value.takeIf { it > 0L } ?: Long.MAX_VALUE
            val dest = (if (absoluteSeconds != null) absoluteSeconds * 1000L else cur + deltaSeconds * 1000L).coerceIn(0L, dur)
            vc.seekTo(dest)
            val label = if (absoluteSeconds != null) "Video seek → ${absoluteSeconds}s" else "Video ${if (deltaSeconds >= 0) "+" else ""}${deltaSeconds}s"
            return label to true
        }
        if (hasAudio) {
            if (absoluteSeconds != null) {
                AudioPlaybackManager.seekTo(absoluteSeconds * 1000L)
                return "Audio seek → ${absoluteSeconds}s" to true
            }
            AudioPlaybackManager.seekRelative(deltaSeconds * 1000L)
            return "Audio ${if (deltaSeconds >= 0) "+" else ""}${deltaSeconds}s" to true
        }
        return "No active media to seek" to false
    }

    internal fun applySpeed(speed: Float?, delta: Float?, target: String): Pair<String, Boolean> {
        val vb = ViauraAgentController.activeVideoPlayer()
        val mini = VideoMiniPlayerManager.session.value
        val hasAudio = AudioPlaybackManager.currentTrack.value != null
        val useVideo = when (target) {
            "video" -> vb != null || mini != null
            "audio" -> false
            else -> vb != null || mini != null
        }
        if (useVideo) {
            val vc = vb?.controllerRef?.get() ?: mini?.controller ?: return "No active video" to false
            val cur = vc.playbackSpeed.value.toFloat()
            val next = (speed ?: (cur + (delta ?: 0f))).coerceIn(0.25f, 4.0f)
            vc.setPlaybackSpeed(next.toDouble())
            return String.format(java.util.Locale.US, "Video speed → %.2gx", next) to true
        }
        if (hasAudio) {
            val cur = AudioPlaybackManager.playbackSpeed.value
            val next = (speed ?: (cur + (delta ?: 0f))).coerceIn(0.25f, 3.0f)
            AudioPlaybackManager.setPlaybackSpeed(next)
            return String.format(java.util.Locale.US, "Audio speed → %.2gx", next) to true
        }
        return "No active media for speed" to false
    }

    internal fun applySleepTimer(action: String, minutes: Int): Pair<String, Boolean> = when (action) {
        "cancel", "off", "stop" -> { SleepTimerManager.cancel(); "Sleep timer OFF" to true }
        "status" -> {
            if (SleepTimerManager.isActive.value) "Sleep timer: ${SleepTimerManager.formatCountdown(SleepTimerManager.remainingMs.value)} left" to true
            else "Sleep timer is OFF" to true
        }
        "add" -> {
            val ms = minutes.coerceAtLeast(1) * 60_000L
            if (SleepTimerManager.isActive.value) {
                SleepTimerManager.adjust(ms)
                "Sleep timer +${minutes}m (${SleepTimerManager.formatCountdown(SleepTimerManager.remainingMs.value)})" to true
            } else {
                SleepTimerManager.start(ms)
                "Sleep timer → ${SleepTimerManager.formatDuration(ms)}" to true
            }
        }
        "subtract" -> {
            SleepTimerManager.adjust(-(minutes.coerceAtLeast(1) * 60_000L))
            if (SleepTimerManager.isActive.value) "Sleep timer -${minutes}m (${SleepTimerManager.formatCountdown(SleepTimerManager.remainingMs.value)})" to true
            else "Sleep timer cancelled" to true
        }
        else -> {
            val ms = minutes.coerceAtLeast(1) * 60_000L
            SleepTimerManager.start(ms)
            "Sleep timer → ${SleepTimerManager.formatDuration(ms)}" to true
        }
    }

    internal fun applyAudioMode(context: Context, action: String): Pair<String, Boolean> = when (action) {
        "shuffle_toggle", "shuffle" -> { AudioPlaybackManager.toggleShuffle(); "Shuffle → ${onOff(AudioPlaybackManager.isShuffle.value)}" to true }
        "repeat_cycle", "repeat" -> { AudioPlaybackManager.toggleRepeat(); "Repeat → ${AudioPlaybackManager.repeatMode.value.name}" to true }
        "open_fullscreen" -> { AudioPlaybackManager.openFullScreen(); "Audio player opened" to true }
        "mini_player" -> { AudioPlaybackManager.collapseToMiniPlayer(); "Audio minimized" to true }
        "ab_loop_toggle" -> { AudioPlaybackManager.toggleABLoop(); "A-B Loop toggled" to true }
        "ab_loop_clear" -> { AudioPlaybackManager.clearABLoop(); "A-B Loop cleared" to true }
        "search_lyrics" -> { AudioPlaybackManager.searchLyricsOnline(context); "Searching lyrics..." to true }
        else -> "Unknown audio mode" to false
    }

    internal fun applyVideoControl(action: String, valueMs: Long, enabled: Boolean?): Pair<String, Boolean> {
        val vb = ViauraAgentController.activeVideoPlayer()
        val vc = vb?.controllerRef?.get() ?: VideoMiniPlayerManager.session.value?.controller
            ?: return "No active video player" to false
        return when (action) {
            "toggle_subtitles" -> {
                if (vb != null) { vb.toggleSubtitles(); "Subtitles toggled" to true }
                else "Open fullscreen video for subtitles" to false
            }
            "subtitle_delay" -> { vc.setSubtitleDelay(valueMs); "Subtitle delay → ${valueMs}ms" to true }
            "audio_delay" -> { vc.setAudioDelay(valueMs); "Audio delay → ${valueMs}ms" to true }
            "night_mode" -> {
                val on = enabled ?: true
                vc.setNightMode(on)
                "Night Mode → ${onOff(on)}" to true
            }
            "exit" -> {
                if (vb != null) vb.exitPlayer() else VideoMiniPlayerManager.close()
                "Video closed" to true
            }
            else -> "Unknown video control" to false
        }
    }

    internal fun applyVolume(context: Context, percent: Int?, delta: Int?, mute: Boolean?): Pair<String, Boolean> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (mute == true) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
            return "Volume muted" to true
        }
        val targetPct = when {
            percent != null -> percent.coerceIn(0, 100)
            delta != null -> (((cur * 100) / max) + delta).coerceIn(0, 100)
            mute == false -> if (cur == 0) 40 else (cur * 100) / max
            else -> (cur * 100) / max
        }
        val vol = ((targetPct * max) / 100f).toInt().coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, vol, AudioManager.FLAG_SHOW_UI)
        return "Volume → $targetPct%" to true
    }

    internal fun applyBrightness(percent: Int?, delta: Int?, auto: Boolean): Pair<String, Boolean> {
        val window = AntigravityHubClient.currentActivity()?.window ?: return "Brightness unavailable" to false
        val lp = window.attributes
        if (auto) {
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = lp
            return "Brightness → Auto" to true
        }
        val curPct = if (lp.screenBrightness in 0f..1f) (lp.screenBrightness * 100).toInt() else 50
        val nextPct = when {
            percent != null -> percent.coerceIn(5, 100)
            delta != null -> (curPct + delta).coerceIn(5, 100)
            else -> curPct
        }
        lp.screenBrightness = nextPct / 100f
        window.attributes = lp
        return "Brightness → $nextPct%" to true
    }

    private fun onOff(v: Boolean) = if (v) "ON" else "OFF"
}
