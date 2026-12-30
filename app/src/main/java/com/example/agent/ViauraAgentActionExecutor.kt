package com.example.agent

import android.content.Context
import android.net.Uri
import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.SubtitleTranslationService
import com.example.download.MediaProbe
import com.example.player.AudioPlaybackManager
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
import com.example.util.OnlineMusicService
import com.example.util.PlaybackHistoryManager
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
    val switchTab: (NavigationTab) -> Unit
)

internal object ViauraAgentActionExecutor {

    data class ExecutionSummary(
        val chips: List<AgentActionChip>,
        val pendingRename: AgentPendingRename? = null,
        val pendingDownload: AgentPendingDownload? = null,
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

        for (i in 0 until actions.length()) {
            val a = actions.optJSONObject(i) ?: continue
            val type = a.optString("type").lowercase()
            when (type) {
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
                    withContext(Dispatchers.Main) { host?.openSettingsSheet() }
                    chips += AgentActionChip("Opened Settings", true)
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
                    if (tab != null && host != null) {
                        withContext(Dispatchers.Main) { host.switchTab(tab) }
                        chips += AgentActionChip("Opened ${tab.name.lowercase().replaceFirstChar { it.uppercase() }}", true)
                    } else chips += AgentActionChip("Unknown tab", false)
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
        return ExecutionSummary(chips, pendingRename, pendingDownload, onlineResults, notes)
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
            else -> "Unknown setting: $rawKey" to false
        }
    }

    private fun onOff(v: Boolean) = if (v) "ON" else "OFF"
}
