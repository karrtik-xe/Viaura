package com.example.agent

import android.content.Context
import android.net.Uri
import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.SubtitleTranslationService
import com.example.ui.components.NavigationTab
import com.example.ui.screens.VideoItem
import com.example.ui.state.AppViewModel
import com.example.ui.state.ThemeMode
import com.example.util.PlaybackHistoryManager
import com.example.util.VideoFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Safe bridge connecting the Viaura AI Agent to real Viaura features (no raw shell access).
 * Supports playback, settings search/toggle, navigation, preview-gated bulk rename, and subtitle translation.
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
        val notes: List<String> = emptyList()
    )

    fun buildContextSnippet(context: Context, host: AgentHostHooks?): String {
        val last = PlaybackHistoryManager.getLastWatchedRecord(context)
        val ui = host?.viewModel?.uiState?.value
        val ps = ui?.playerSettings
        val videos = host?.getLibraryVideos().orEmpty()
        return buildString {
            append("Last watched video: ")
            if (last != null) append("${last.title} (${(last.progressFraction * 100).toInt()}%, path=${last.path})")
            else append("none")
            append("\nLibrary videos count: ${videos.size}")
            if (videos.isNotEmpty()) {
                append("\nSample files (up to 15): ")
                append(videos.take(15).joinToString(" | ") { "${it.displayName} [path=${it.path}]" })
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
                append("lockSingleTap=${ps.lockScreenSingleTapPlayPause}, doubleTap=${ps.enableDoubleTap}")
            }
        }
    }

    suspend fun executeAll(
        context: Context,
        actions: JSONArray?,
        host: AgentHostHooks?,
        onBackgroundUpdate: (String) -> Unit
    ): ExecutionSummary {
        if (actions == null || actions.length() == 0) return ExecutionSummary(emptyList())
        val chips = mutableListOf<AgentActionChip>()
        val notes = mutableListOf<String>()
        var pendingRename: AgentPendingRename? = null

        for (i in 0 until actions.length()) {
            val a = actions.optJSONObject(i) ?: continue
            val type = a.optString("type").lowercase()
            when (type) {
                "play_last_video" -> {
                    val last = PlaybackHistoryManager.getLastWatchedRecord(context)
                    if (last == null) {
                        chips += AgentActionChip("No recent video", false)
                    } else if (host == null) {
                        chips += AgentActionChip("Player unavailable", false)
                    } else {
                        val lib = host.getLibraryVideos()
                        val item = lib.firstOrNull { it.path == last.path }
                            ?: VideoItem(
                                id = if (last.videoId > 0) last.videoId else 1L,
                                uri = if (last.uriString.isNotBlank()) runCatching { Uri.parse(last.uriString) }.getOrDefault(Uri.EMPTY) else Uri.EMPTY,
                                displayName = last.title.ifBlank { last.path.substringAfterLast('/') },
                                path = last.path,
                                sizeBytes = 0L,
                                durationMs = last.durationMs,
                                dateModified = last.lastWatchedTimestamp / 1000L,
                                isNew = false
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
                    val found = lib.firstOrNull { it.displayName.contains(q, ignoreCase = true) || it.path.contains(q, ignoreCase = true) }
                    if (found != null && host != null) {
                        withContext(Dispatchers.Main) { host.playVideo(found, lib) }
                        chips += AgentActionChip("Playing: ${found.displayName}", true)
                    } else {
                        chips += AgentActionChip("Video not found: $q", false)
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
                    val tabName = a.optString("tab").uppercase()
                    val tab = when (tabName) {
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
                    } else chips += AgentActionChip("Unknown tab: $tabName", false)
                }
                "propose_rename", "rename_files" -> {
                    val itemsArr = a.optJSONArray("items")
                    val list = mutableListOf<AgentRenamePreviewItem>()
                    if (itemsArr != null) {
                        for (j in 0 until itemsArr.length()) {
                            val obj = itemsArr.optJSONObject(j) ?: continue
                            val path = obj.optString("path")
                            val newName = obj.optString("newName").ifBlank { obj.optString("new_name") }
                            if (path.isNotBlank() && newName.isNotBlank() && File(path).exists()) {
                                list += AgentRenamePreviewItem(path, File(path).name, newName)
                            }
                        }
                    }
                    if (list.isNotEmpty()) {
                        pendingRename = AgentPendingRename(UUID.randomUUID().toString(), list)
                        chips += AgentActionChip("Rename preview (${list.size} files)", true)
                    } else {
                        chips += AgentActionChip("No matching local files to rename", false)
                    }
                }
                "translate_subtitle" -> {
                    val srcPath = a.optString("path").ifBlank { a.optString("subtitlePath") }
                    val targetLang = a.optString("targetLang").ifBlank { a.optString("lang") }
                    val src = File(srcPath)
                    if (!src.isFile) {
                        chips += AgentActionChip("Subtitle file not found", false)
                    } else {
                        val settings = AiFeaturesSettingsStore.load(context).let {
                            if (targetLang.isNotBlank()) it.copy(translateLanguageCode = targetLang) else it
                        }
                        val out = File(src.parentFile, "${src.nameWithoutExtension}.${settings.translateLanguageCode}.${src.extension}")
                        onBackgroundUpdate("Translating ${src.name}...")
                        val res = SubtitleTranslationService.translateFile(
                            context = context,
                            sourceFile = src,
                            destinationFile = out,
                            settings = settings,
                            onProgress = { p -> onBackgroundUpdate("Translating ${p.completed}/${p.total}") }
                        )
                        res.fold(
                            onSuccess = {
                                chips += AgentActionChip("Translated: ${it.file.name}", true)
                                notes += "Saved translated subtitle to `${it.file.absolutePath}`."
                            },
                            onFailure = {
                                chips += AgentActionChip("Translate failed: ${it.message?.take(40)}", false)
                            }
                        )
                    }
                }
            }
        }
        return ExecutionSummary(chips, pendingRename, notes)
    }

    suspend fun confirmRename(context: Context, pending: AgentPendingRename, host: AgentHostHooks?): Pair<Boolean, String> {
        val lib = host?.getLibraryVideos().orEmpty()
        val pairs = pending.items.mapNotNull { item ->
            val file = File(item.path)
            if (!file.exists()) return@mapNotNull null
            val video = lib.firstOrNull { it.path == item.path }
                ?: VideoItem(1L, Uri.EMPTY, file.name, file.absolutePath, file.length(), 0L, file.lastModified() / 1000L, false)
            video to item.newName
        }
        if (pairs.isEmpty()) return false to "Files no longer exist"
        val result = VideoFileManager.bulkRenameVideos(context, pairs)
        val ok = result.renamed > 0 && result.failed.isEmpty()
        val msg = if (result.failed.isEmpty()) "Renamed ${result.renamed} file(s)"
        else "Renamed ${result.renamed}, failed ${result.failed.size}"
        return ok to msg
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

    private fun applySetting(vm: AppViewModel?, rawKey: String, value: Any?): Pair<String, Boolean> {
        if (vm == null) return "Settings unavailable" to false
        val ui = vm.uiState.value
        val ps = ui.playerSettings
        val k = rawKey.lowercase().replace("_", "").replace("-", "").replace(" ", "")
        return when (k) {
            "amoled", "amoledblack", "amoledblackmode" -> {
                val next = toBool(value, ui.amoledBlackMode)
                vm.setAmoledBlackMode(next); "AMOLED Black → ${onOff(next)}" to true
            }
            "darkmode", "theme", "thememode" -> {
                val mode = when (value?.toString()?.lowercase()) {
                    "light" -> ThemeMode.LIGHT
                    "system", "auto" -> ThemeMode.SYSTEM
                    else -> ThemeMode.DARK
                }
                vm.setThemeMode(mode); "Theme → ${mode.name}" to true
            }
            "liquidglass", "liquidglassmode", "glass" -> {
                val next = toBool(value, ui.liquidGlassMode)
                vm.setLiquidGlassMode(next); "Liquid Glass → ${onOff(next)}" to true
            }
            "haptics", "haptic", "hapticfeedback" -> {
                val next = toBool(value, ui.hapticFeedback)
                vm.setHapticFeedback(next); "Haptics → ${onOff(next)}" to true
            }
            "backgroundplayback", "bgplay", "background" -> {
                val next = toBool(value, ui.backgroundPlayback)
                vm.setBackgroundPlayback(next); "Background Playback → ${onOff(next)}" to true
            }
            "showrecentstab", "recentstab" -> {
                val next = toBool(value, ui.showRecentsTab)
                vm.setShowRecentsTab(next); "Recents Tab → ${onOff(next)}" to true
            }
            "showmediaserverstab", "mediaserverstab" -> {
                val next = toBool(value, ui.showMediaServersTab)
                vm.setShowMediaServersTab(next); "Media Servers Tab → ${onOff(next)}" to true
            }
            "showmusictab", "musictab" -> {
                val next = toBool(value, ui.showMusicTab)
                vm.setShowMusicTab(next); "Music Tab → ${onOff(next)}" to true
            }
            "autoskipintro", "skipintro" -> {
                val next = toBool(value, ps.autoSkipIntro)
                vm.setPlayerSettings(ps.copy(autoSkipIntro = next)); "Auto Skip Intro → ${onOff(next)}" to true
            }
            "autoskipoutro", "skipoutro" -> {
                val next = toBool(value, ps.autoSkipOutro)
                vm.setPlayerSettings(ps.copy(autoSkipOutro = next)); "Auto Skip Outro → ${onOff(next)}" to true
            }
            "rememberbrightness" -> {
                val next = toBool(value, ps.rememberBrightness)
                vm.setPlayerSettings(ps.copy(rememberBrightness = next)); "Remember Brightness → ${onOff(next)}" to true
            }
            "autopip", "autopictureinpicture", "pip" -> {
                val next = toBool(value, ps.autoPictureInPicture)
                vm.setPlayerSettings(ps.copy(autoPictureInPicture = next)); "Auto PiP → ${onOff(next)}" to true
            }
            "videominiplayer", "miniplayer" -> {
                val next = toBool(value, ps.videoMiniPlayer)
                vm.setPlayerSettings(ps.copy(videoMiniPlayer = next)); "Video Mini Player → ${onOff(next)}" to true
            }
            "pinnedlayout", "portraitchannelplayer" -> {
                val next = toBool(value, ps.portraitChannelPlayer)
                vm.setPlayerSettings(ps.copy(portraitChannelPlayer = next)); "Pinned Layout → ${onOff(next)}" to true
            }
            "deband", "videodeband" -> {
                val next = toBool(value, ps.videoDeband)
                vm.setPlayerSettings(ps.copy(videoDeband = next)); "Deband → ${onOff(next)}" to true
            }
            "smoothmotion" -> {
                val next = toBool(value, ps.smoothMotion)
                vm.setPlayerSettings(ps.copy(smoothMotion = next)); "Smooth Motion → ${onOff(next)}" to true
            }
            "autoframerate" -> {
                val next = toBool(value, ps.autoFrameRate)
                vm.setPlayerSettings(ps.copy(autoFrameRate = next)); "Auto Frame Rate → ${onOff(next)}" to true
            }
            "audiopassthrough", "passthrough" -> {
                val next = toBool(value, ps.audioPassthrough)
                vm.setPlayerSettings(ps.copy(audioPassthrough = next)); "Audio Passthrough → ${onOff(next)}" to true
            }
            "brightnessgestures" -> {
                val next = toBool(value, ps.brightnessGestures)
                vm.setPlayerSettings(ps.copy(brightnessGestures = next)); "Brightness Gestures → ${onOff(next)}" to true
            }
            "volumegestures" -> {
                val next = toBool(value, ps.volumeGestures)
                vm.setPlayerSettings(ps.copy(volumeGestures = next)); "Volume Gestures → ${onOff(next)}" to true
            }
            "pinchtozoom", "pinchzoom" -> {
                val next = toBool(value, ps.pinchToZoom)
                vm.setPlayerSettings(ps.copy(pinchToZoom = next)); "Pinch to Zoom → ${onOff(next)}" to true
            }
            "holdmultispeed", "holdspeed" -> {
                val next = toBool(value, ps.holdMultiSpeed)
                vm.setPlayerSettings(ps.copy(holdMultiSpeed = next)); "Hold 2x Speed → ${onOff(next)}" to true
            }
            "locksingsletap", "lockscreensingletapplaypause" -> {
                val next = toBool(value, ps.lockScreenSingleTapPlayPause)
                vm.setPlayerSettings(ps.copy(lockScreenSingleTapPlayPause = next)); "Lock Single Tap → ${onOff(next)}" to true
            }
            "enabledoubletap", "doubletap" -> {
                val next = toBool(value, ps.enableDoubleTap)
                vm.setPlayerSettings(ps.copy(enableDoubleTap = next)); "Double Tap Seek → ${onOff(next)}" to true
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
