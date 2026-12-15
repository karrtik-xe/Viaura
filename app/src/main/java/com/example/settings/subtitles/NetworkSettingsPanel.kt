package com.example.ui.components

import com.example.ui.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Subtitles
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AudioLanguageMatcher
import com.example.ui.theme.AccentSkyBlue
import kotlinx.coroutines.launch
import com.example.ui.components.LocalMaterial3Expressive
import com.example.ui.components.GlassSegment
import com.example.ui.components.GroupedGlassColumn

/**
 * Direct network proxy, HTTP bypass/User-Agent, HLS adaptive settings, and media-provider language/server settings panel.
 * Feature: Settings. Entry point: NetworkSettingsPanel (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

@Composable
internal fun NetworkSettingsPanel(
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    alphaFactor: Float
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hls by remember { mutableStateOf(com.example.util.NetworkSettings.hlsHandlingEnabled(context)) }
    var subs by remember { mutableStateOf(com.example.util.NetworkSettings.downloadSubtitles(context)) }
    var autoSubs by remember { mutableStateOf(com.example.util.NetworkSettings.autoSubtitles(context)) }

    // Media settings: language, play quality and download quality of the Media providers
    var mediaLanguage by remember { mutableStateOf(com.example.util.NetworkSettings.mediaLanguage(context)) }
    var mediaAutoSubtitle by remember { mutableStateOf(com.example.util.NetworkSettings.mediaAutoSubtitle(context)) }
    var mediaPlayQuality by remember { mutableStateOf(com.example.util.NetworkSettings.mediaPlayQuality(context)) }
    var mediaDownloadQuality by remember { mutableStateOf(com.example.util.NetworkSettings.mediaDownloadQuality(context)) }
    var mediaDownloadVariant by remember { mutableStateOf(com.example.util.NetworkSettings.mediaDownloadVariant(context)) }
    var tvCompatAudio by remember { mutableStateOf(com.example.util.NetworkSettings.tvCompatibleDownloadAudio(context)) }
    val languageOptions = remember {
        listOf("" to "Off (provider default)") +
            com.example.player.AudioLanguageMatcher.POPULAR_LANGUAGES.map { it.first to it.second }
    }
    val heightOptions = remember {
        listOf(2160 to "4K (2160p)", 1440 to "2K (1440p)", 1080 to "Full HD (1080p)", 720 to "HD (720p)", 480 to "SD (480p)", 360 to "360p", 240 to "240p")
            .map { it.first.toString() to it.second }
    }

    // yt-dlp (ported from mpvRx YtdlpManagerSections): installation status, release channel, update + live log
    val ytdlPrefs = remember { com.example.ytdlp.YtdlPreferences.get(context) }
    val ytdlInfo by com.example.ytdlp.YtdlpManager.installationInfo.collectAsState()
    var ytdlChannel by remember { mutableStateOf(ytdlPrefs.updateChannel.get()) }
    var ytdlBusy by remember { mutableStateOf(false) }
    var ytdlLog by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (com.example.BuildConfig.ENABLE_YTDLP) com.example.ytdlp.YtdlpManager.refreshInstallationInfo(context)
    }

    val expressive = LocalMaterial3Expressive.current
    Column(verticalArrangement = Arrangement.spacedBy(if (expressive) 20.dp else 18.dp)) {
        if (com.example.BuildConfig.ENABLE_YTDLP) {
            GroupedGlassColumn(
                title = "yt-dlp",
                isDark = isDark,
                originalCorner = 20.dp,
                originalContentPadding = PaddingValues(16.dp),
                originalCardBg = cardBg,
                originalBorderColor = borderColor
            ) {
                segment { pos ->
                    val info = ytdlInfo
                    val status = when {
                        info == null -> "Checking…"
                        !info.isInstalled -> "Not installed"
                        else -> listOfNotNull(
                            info.version?.let { "Version $it" },
                            info.channel.name.lowercase().replaceFirstChar { c -> c.uppercase() },
                            info.shortCommitHash
                        ).joinToString(" · ")
                    }
                    val onInstallClick: () -> Unit = {
                        ytdlBusy = true
                        ytdlLog = ""
                        scope.launch {
                            val onLog: (String) -> Unit = { line ->
                                ytdlLog = (ytdlLog + line).takeLast(1500)
                            }
                            try {
                                val installed = info?.isInstalled == true
                                val ok = when {
                                    !installed -> com.example.ytdlp.YtdlpManager.runInstall(context, onLog)
                                    ytdlChannel == "nightly" -> com.example.ytdlp.YtdlpManager.runUpdateToNightly(context, onLog)
                                    else -> com.example.ytdlp.YtdlpManager.runUpdate(context, onLog)
                                }
                                if (!ok) onLog("Failed. Check your connection and try again.\n")
                                com.example.ytdlp.YtdlpManager.refreshInstallationInfo(context)
                            } finally {
                                ytdlBusy = false
                            }
                        }
                    }
                    GlassSegment(
                        position = pos,
                        isDark = isDark,
                        offFill = cardBg,
                        offBorderColor = borderColor,
                        enabled = !ytdlBusy,
                        onClick = if (expressive && !ytdlBusy) onInstallClick else null
                    ) {
                        PlayerActionRow(
                            title = "Installation",
                            subtitle = status,
                            actionLabel = if (ytdlBusy) "Working…" else if (info?.isInstalled == true) "Update" else "Install",
                            icon = Icons.Outlined.Refresh,
                            enabled = !ytdlBusy,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            borderColor = borderColor,
                            onClick = onInstallClick
                        )
                    }
                }
                segment { pos ->
                    GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                        PlayerChoiceRow(
                            title = "Release channel",
                            description = "Stable is the tested release; Nightly gets site fixes first. Applies to the next update.",
                            value = ytdlChannel,
                            options = listOf("stable" to "Stable", "nightly" to "Nightly"),
                            isDark = isDark,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            borderColor = borderColor,
                            alphaFactor = alphaFactor
                        ) {
                            ytdlChannel = it
                            ytdlPrefs.updateChannel.set(it)
                        }
                    }
                }
                segment(visible = ytdlBusy || ytdlLog.isNotBlank()) { pos ->
                    GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                        if (ytdlBusy) {
                            androidx.compose.material3.LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = AccentSkyBlue
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Text(
                            text = ytdlLog.trim(),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            color = secondaryText
                        )
                    }
                }
            }
        }

        GroupedGlassColumn(
            title = "Media settings",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Language",
                        description = "Plays the server, audio and subtitle of this language.",
                        value = mediaLanguage,
                        options = languageOptions,
                        isDark = isDark,
                        searchable = true,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) {
                        mediaLanguage = it
                        com.example.util.NetworkSettings.setMediaLanguage(context, it)
                        // a new language must apply again: the server remembered from earlier episodes is forgotten
                        com.example.util.media.ServerReputationStore.clearChoices(context)
                    }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Auto-select subtitle",
                        description = "Select the subtitle of this language too.",
                        checked = mediaAutoSubtitle,
                        enabled = mediaLanguage.isNotBlank(),
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) {
                        mediaAutoSubtitle = it
                        com.example.util.NetworkSettings.setMediaAutoSubtitle(context, it)
                    }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Video quality",
                        description = "Plays this quality; the closest one if it is missing.",
                        value = mediaPlayQuality.toString(),
                        options = listOf("0" to "Auto (best for my connection)") + heightOptions,
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) {
                        val q = it.toIntOrNull() ?: 0
                        mediaPlayQuality = q
                        com.example.util.NetworkSettings.setMediaPlayQuality(context, q)
                        com.example.util.media.ServerReputationStore.clearChoices(context)
                        // the player's own quality memory follows, so HLS streams start at this quality too
                        context.getSharedPreferences("viaura_plugin_video", android.content.Context.MODE_PRIVATE)
                            .edit().putString("hls_pref", if (q > 0) q.toString() else "auto").apply()
                    }
                }
            }
        }

        GroupedGlassColumn(
            title = "Download",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Download quality",
                        description = "Pre-selected in the download sheet.",
                        value = mediaDownloadQuality.toString(),
                        options = listOf(
                            com.example.util.NetworkSettings.QUALITY_SAME_AS_PLAY.toString() to "Same as video quality",
                            com.example.util.NetworkSettings.QUALITY_AUTO.toString() to "Best available"
                        ) + heightOptions,
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) {
                        val q = it.toIntOrNull() ?: com.example.util.NetworkSettings.QUALITY_SAME_AS_PLAY
                        mediaDownloadQuality = q
                        com.example.util.NetworkSettings.setMediaDownloadQuality(context, q)
                        com.example.util.media.ServerReputationStore.clearChoices(context)
                    }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerChoiceRow(
                        title = "Download quality variant",
                        description = "Preferred codec format (HEVC, x264, 10Bit) auto-picked first.",
                        value = mediaDownloadVariant,
                        options = listOf(
                            "" to "Any (no preference)",
                            "x264" to "x264",
                            "HEVC" to "HEVC (x265)",
                            "10Bit" to "10Bit",
                            "10Bit HEVC" to "10Bit HEVC"
                        ),
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        borderColor = borderColor,
                        alphaFactor = alphaFactor
                    ) {
                        mediaDownloadVariant = it
                        com.example.util.NetworkSettings.setMediaDownloadVariant(context, it)
                    }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "TV-compatible audio (AAC)",
                        description = "Convert Opus/Vorbis audio to AAC when finishing (slower; off keeps fast original audio).",
                        checked = tvCompatAudio,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) {
                        tvCompatAudio = it
                        com.example.util.NetworkSettings.setTvCompatibleDownloadAudio(context, it)
                    }
                }
            }
        }

        GroupedGlassColumn(
            title = "Streaming",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Enable HLS streaming proxy",
                        description = "Normalize adaptive HLS manifests and handle split audio/video streams",
                        checked = hls,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) {
                        hls = it
                        com.example.util.NetworkSettings.setHlsHandlingEnabled(context, it)
                    }
                }
            }
        }

        GroupedGlassColumn(
            title = "Subtitles & Language",
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Download Media Subtitles",
                        description = "Automatically extract and load physical subtitle tracks from supported URLs.",
                        checked = subs,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) {
                        subs = it
                        com.example.util.NetworkSettings.setDownloadSubtitles(context, it)
                    }
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    PlayerSwitchRow(
                        title = "Include Auto-Generated Subtitles",
                        description = "Fetch auto-caption tracks (e.g. YouTube Speech-to-Text) when regular subs are absent.",
                        checked = autoSubs,
                        enabled = subs,
                        primaryText = primaryText,
                        secondaryText = secondaryText
                    ) {
                        autoSubs = it
                        com.example.util.NetworkSettings.setAutoSubtitles(context, it)
                    }
                }
            }
        }
    }
}

/** One-line description shown under the page name in the dashboard list. */
