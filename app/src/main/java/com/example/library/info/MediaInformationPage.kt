package com.example.ui.screens

import com.example.R
import com.example.ui.components.ViauraSheetHeader
import com.example.ui.components.liquidSearchSurface
import com.example.ui.theme.Neutral

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.example.ui.components.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.BottomMoveCopyProgressBar
import com.example.ui.components.DirectoryPickerAction
import com.example.ui.components.FloatingDirectoryPickerSheet
import com.example.ui.components.isRestrictedDirectory
import com.example.ui.components.HeaderBar
import com.example.ui.components.StyledIcon
import com.example.ui.components.loadVideoThumbnail
import com.example.ui.state.SettingsPreferencesManager
import com.example.ui.state.ThemeMode
import com.example.ui.state.ThumbnailQuality
import com.example.ui.state.ThumbnailStrategy
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkBackgroundStart
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.util.MkvContainerMetadata
import com.example.util.MkvManagerEngine
import com.example.util.MkvTrackInfo
import com.example.util.MkvTrackType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun MediaInformationScreen(
    video: VideoItem,
    uiState: com.example.ui.state.UiState,
    onBack: () -> Unit,
    onSettingsClick: () -> Unit = {},
    isAudio: Boolean = false,
    embeddedInSheet: Boolean = false,
    onEditClick: (() -> Unit)? = null,
    onlineDirectStreamUrl: String? = null,
    onlinePlaybackInfo: com.example.util.OnlineVideoPlayback? = null,
    fallbackDurationMs: Long = 0L,
    fallbackVideoWidth: Int = 0,
    fallbackVideoHeight: Int = 0,
    onOnlineDownload: (() -> Unit)? = null,
    liveLyricsContent: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = uiState.themeMode == ThemeMode.DARK ||
        (uiState.themeMode == ThemeMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())
    // Same screen colour as the Home screen (ice in Light, dark panel colour in Dark, pure black in AMOLED, white only for Theme = System)
    val mainScreenColor = if (isDark && uiState.amoledBlackMode) {
        DarkBackgroundStart
    } else if (isDark) {
        Neutral.D1B2630
    } else if (uiState.themeMode == ThemeMode.SYSTEM) {
        Neutral.FFFFFF
    } else {
        Neutral.DAE3E9
    }
    val background = Brush.verticalGradient(listOf(mainScreenColor, mainScreenColor))
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val surface = if (isDark) DarkGlassSurface else LightGlassSurface
    val border = if (isDark) DarkGlassBorder else LightGlassBorder

    var data by remember(video.path) { mutableStateOf<MediaInfoData?>(null) }
    var error by remember(video.path) { mutableStateOf<String?>(null) }
    var active by rememberSaveable { mutableStateOf(MediaInfoSection.OVERVIEW) }
    // Audio files get Overview / Audio / Lyrics; videos keep their own tabs.
    val isAudioMedia = remember(video.path, video.displayName, isAudio) { isAudio || looksLikeAudioFile(video) }
    val sections = remember(isAudioMedia) {
        if (isAudioMedia) listOf(MediaInfoSection.OVERVIEW, MediaInfoSection.AUDIO, MediaInfoSection.LYRICS)
        else MediaInfoSection.entries.filter { it != MediaInfoSection.LYRICS }
    }
    var audioExtras by remember(video.path) { mutableStateOf<AudioInfoExtras?>(null) }
    var audioExtrasLoading by remember(video.path) { mutableStateOf(isAudioMedia) }
    val pagerState = rememberPagerState(
        initialPage = sections.indexOf(active).coerceAtLeast(0),
        pageCount = { sections.size }
    )
    var tabAnimating by remember { mutableStateOf(false) }
    LaunchedEffect(sections) {
        if (active !in sections) active = MediaInfoSection.OVERVIEW
    }
    // Tab tapped -> the pager slides to that page.
    LaunchedEffect(active, sections) {
        val index = sections.indexOf(active)
        if (index >= 0 && index != pagerState.currentPage) {
            tabAnimating = true
            try {
                pagerState.animateScrollToPage(index)
            } finally {
                tabAnimating = false
            }
        }
    }
    // Page swiped -> the tab row follows (not while a tab tap is still sliding, so no tab in between is selected).
    LaunchedEffect(pagerState, sections) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (!tabAnimating) {
                sections.getOrNull(page)?.let { if (it != active) active = it }
            }
        }
    }
    var showPicker by remember { mutableStateOf(false) }
    var pendingOutputName by remember { mutableStateOf("") }
    var pendingExtract: (suspend (Uri) -> Boolean)? by remember { mutableStateOf(null) }
    var processing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressName by remember { mutableStateOf("") }
    var progressMessage by remember { mutableStateOf("") }
    var chapterFormat by rememberSaveable { mutableStateOf("xml") }
    var expandedAttachments by rememberSaveable { mutableStateOf(false) }
    var showFontDirectoryPicker by remember { mutableStateOf(false) }
    var mediaThumbnail by remember(video.path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    // Picture attached inside the MKV (cover / poster): shown in preference to the generated thumbnail.
    var attachedCover by remember(video.path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var onlineDownloadReq by remember { mutableStateOf<com.example.ui.components.DownloadRequest?>(null) }

    var lastExtractDir by rememberSaveable {
        mutableStateOf<String?>(SettingsPreferencesManager.getLastExtractDirectory(context))
    }

    val preferredExtractDir = remember(lastExtractDir, video.path) {
        lastExtractDir ?: try {
            val f = java.io.File(video.path)
            val p = if (f.isDirectory) f else f.parentFile
            if (p != null && p.exists() && p.canRead() && !isRestrictedDirectory(p)) {
                p.absolutePath
            } else null
        } catch (_: Throwable) { null }
    }

    // Search state
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            // The search field is attached a moment after the flag flips (and the screen may already be leaving on a fast
            // Back): requesting focus before the Modifier.focusRequester node exists crashed the app. Wait, retry, never throw.
            var tries = 0
            while (tries < 5) {
                kotlinx.coroutines.delay(if (tries == 0) 60L else 80L)
                val ok = try { searchFocusRequester.requestFocus(); true } catch (_: IllegalStateException) { false } catch (_: Throwable) { true }
                if (ok) break
                tries++
            }
        }
    }

    LaunchedEffect(video.path, video.uri) {
        error = null
        data = null
        try {
            val result = withContext(Dispatchers.IO) {
                val ext = video.displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                if (ext == "mkv" || ext == "webm" || ext == "mka") {
                        val parsed = MkvManagerEngine.parseMkvFile(context, video.uri, scanSizes = false)
                        val enrichedTracks = parsed.second.map { track ->
                            if (track.trackType == MkvTrackType.VIDEO && track.frameRate <= 0f && video.framerate > 0.0) {
                                track.copy(frameRate = video.framerate.toFloat(), durationMs = parsed.first.durationMs)
                            } else if (track.durationMs <= 0L) {
                                track.copy(durationMs = parsed.first.durationMs)
                            } else track
                        }
                        MediaInfoData(parsed.first, enrichedTracks, parsed.third.first, parsed.third.second)
                    } else {
                        buildMediaInfoFromExtractor(context, video) ?: run {
                        val meta = com.example.util.MediaMetadataExtractor.extractMetadata(
                            filePath = video.path,
                            context = context,
                            uri = video.uri,
                            displayName = video.displayName,
                            sizeBytes = video.sizeBytes,
                            dateModified = video.dateModified
                        )
                        val track = if (isAudioMedia) {
                            MkvTrackInfo(
                                id = 1, trackNumber = 1, trackType = MkvTrackType.AUDIO,
                                durationMs = meta.durationMs
                            )
                        } else {
                            MkvTrackInfo(
                                id = 1, trackNumber = 1, trackType = MkvTrackType.VIDEO,
                                pixelWidth = meta.width, pixelHeight = meta.height,
                                frameRate = meta.framerate.toFloat(), durationMs = meta.durationMs
                            )
                        }
                        MediaInfoData(
                            MkvContainerMetadata(
                                fileName = video.displayName,
                                filePath = video.path,
                                fileSizeBytes = video.sizeBytes,
                                durationMs = meta.durationMs
                            ),
                            listOf(track), emptyList(), emptyList()
                        )
                        }
                    }
                }
                data = result
                // The page is already visible. Exact bitrate / stream sizes need a pass over every block of the file, so they
                // are filled in afterwards (same exact numbers, they just appear a moment later on big files).
                if (result.tracks.isNotEmpty() && result.metadata.fileSizeBytes > 0L && result.tracks.any { it.streamSizeBytes <= 0L }) {
                    val ext = video.displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext == "mkv" || ext == "webm" || ext == "mka") {
                        MkvManagerEngine.scanTrackSizes(context, video.uri, result.metadata, result.tracks)?.let { scanned ->
                            data = result.copy(tracks = scanned)
                        }
                    } else {
                        scanExtractorTrackSizes(context, video, result)?.let { scanned ->
                            data = result.copy(tracks = scanned)
                        }
                    }
                }
            } catch (t: Throwable) {
                error = t.localizedMessage ?: "Unable to read media information."
            }
    }

    LaunchedEffect(video.path, video.uri, isAudioMedia) {
        if (!isAudioMedia) {
            // The same thumbnail the folder list shows; a sharp frame only when that one cannot be made.
            mediaThumbnail = loadVideoThumbnail(
                context, video.id, video.uri, video.path,
                ThumbnailStrategy.SMART, ThumbnailQuality.HIGH, false
            )
            if (mediaThumbnail == null) loadSharpInfoFrame(context, video)?.let { mediaThumbnail = it }
        }
    }

    // As soon as the file info is read, an attached picture (cover.jpg ...) replaces the generated thumbnail.
    LaunchedEffect(data, isAudioMedia) {
        val attachment = if (isAudioMedia) null else data?.attachments?.let { pickAttachedCover(it) }
        attachedCover = if (attachment != null) withContext(Dispatchers.IO) { decodeAttachedCover(attachment) } else null
    }

    LaunchedEffect(video.path, video.uri, isAudioMedia) {
        if (isAudioMedia) {
            audioExtrasLoading = true
            audioExtras = try { loadAudioInfoExtras(context, video) } catch (_: Throwable) { AudioInfoExtras() }
            audioExtrasLoading = false
        }
    }

    BackHandler {
        if (isSearchActive) {
            isSearchActive = false
            searchQuery = ""
        } else {
            onBack()
        }
    }

    val infoText = remember(data, active, audioExtras) {
        buildInformationText(data, active, video, lyricsExportText(audioExtras))
    }

    fun copyText(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Media Information", text))
        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    fun shareText(text: String) {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${video.displayName} — ${active.title}")
            putExtra(Intent.EXTRA_TEXT, text)
        }, "Share"))
    }

    val body = data

    if (showPicker) {
        FloatingDirectoryPickerSheet(
            action = DirectoryPickerAction.EXTRACT,
            itemCount = 1,
            itemDescription = pendingOutputName,
            initialPath = preferredExtractDir,
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onConfirmTargetDir = { targetDir ->
                showPicker = false
                val dirPath = targetDir.absolutePath
                lastExtractDir = dirPath
                SettingsPreferencesManager.setLastExtractDirectory(context, dirPath)
                val work = pendingExtract
                pendingExtract = null
                val targetFile = getUniqueDestinationFile(targetDir, pendingOutputName)
                val targetUri = Uri.fromFile(targetFile)
                if (work != null) {
                    scope.launch {
                        processing = true
                        progress = 0.05f
                        progressName = targetFile.name
                        progressMessage = "Extracting..."
                        val ok = try {
                            work(targetUri)
                        } catch (_: Throwable) { false }
                        processing = false
                        progress = if (ok) 1f else 0f
                        if (ok) {
                            try {
                                android.media.MediaScannerConnection.scanFile(
                                    context,
                                    arrayOf(targetFile.absolutePath),
                                    null,
                                    null
                                )
                            } catch (_: Throwable) {}
                        }
                        Toast.makeText(
                            context,
                            if (ok) "Extracted successfully: ${targetFile.name}" else "Extraction failed",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onDismiss = {
                showPicker = false
                pendingExtract = null
            }
        )
    }

    if (showFontDirectoryPicker && body != null) {
        FloatingDirectoryPickerSheet(
            action = DirectoryPickerAction.EXTRACT,
            itemCount = body.attachments.count { it.isFont },
            itemDescription = "font attachments",
            initialPath = preferredExtractDir,
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            onConfirmTargetDir = { target ->
                showFontDirectoryPicker = false
                val dirPath = target.absolutePath
                lastExtractDir = dirPath
                SettingsPreferencesManager.setLastExtractDirectory(context, dirPath)
                val fonts = body.attachments.filter { it.isFont }
                scope.launch {
                    processing = true
                    progress = 0f
                    progressName = "Fonts"
                    var completed = 0
                    for (font in fonts) {
                        try {
                            val out = getUniqueDestinationFile(target, sanitizeFileComponent(font.fileName))
                            out.parentFile?.mkdirs()
                            out.outputStream().use { it.write(font.data) }
                            try {
                                android.media.MediaScannerConnection.scanFile(
                                    context,
                                    arrayOf(out.absolutePath),
                                    null,
                                    null
                                )
                            } catch (_: Throwable) {}
                        } catch (_: Throwable) {}
                        completed++
                        progress = completed.toFloat() / fonts.size.coerceAtLeast(1)
                        progressName = font.fileName
                        progressMessage = "Saving font ${completed}/${fonts.size}"
                    }
                    processing = false
                    Toast.makeText(context, "${fonts.size} font(s) extracted to ${target.name}", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showFontDirectoryPicker = false }
        )
    }

    // Exact top safe area calculation (identical to HomeScreen to prevent camera notch jump)
    val currentStatusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val currentCutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val currentTopInset = maxOf(currentStatusBarTop, currentCutoutTop)

    var stableTopInsetFloat by rememberSaveable { mutableStateOf(0f) }
    if (currentTopInset > 0.dp && currentTopInset.value != stableTopInsetFloat) {
        stableTopInsetFloat = currentTopInset.value
    }
    val safeTopPadding = when {
        currentTopInset > 0.dp -> currentTopInset
        stableTopInsetFloat > 0f -> stableTopInsetFloat.dp
        else -> 36.dp
    }

    val isOnlineAudioMedia = isOnlineAudioPath(video.path)
    val isOnlineVideoMedia = !isOnlineAudioMedia && isOnlineOrNetworkVideo(video)
    var onlineBundle by remember(video.path, onlineDirectStreamUrl, onlinePlaybackInfo, fallbackDurationMs, fallbackVideoWidth, fallbackVideoHeight) {
        mutableStateOf<OnlineInfoBundle?>(null)
    }
    var onlineThumbBitmap by remember(video.path, video.thumbnailUrl) {
        mutableStateOf<android.graphics.Bitmap?>(null)
    }
    LaunchedEffect(video.path, video.thumbnailUrl, onlineDirectStreamUrl, onlinePlaybackInfo, fallbackDurationMs, fallbackVideoWidth, fallbackVideoHeight) {
        if (isOnlineAudioMedia) {
            val loaded = try { loadOnlineAudioBundle(context, video) } catch (_: Throwable) { null }
            onlineBundle = loaded
            onlineThumbBitmap = loaded?.audioExtras?.cover ?: video.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { u ->
                try { com.example.ui.components.loadRemoteAudioThumbnail(u, targetSizePx = 1000) } catch (_: Throwable) { null }
            }
        } else if (isOnlineVideoMedia) {
            val loaded = try {
                loadOnlineVideoBundle(
                    video = video,
                    directStreamUrl = onlineDirectStreamUrl,
                    playback = onlinePlaybackInfo,
                    fallbackDurationMs = fallbackDurationMs,
                    fallbackWidth = fallbackVideoWidth,
                    fallbackHeight = fallbackVideoHeight
                )
            } catch (_: Throwable) { null }
            onlineBundle = loaded
            val thumbUrl = video.thumbnailUrl?.takeIf { it.isNotBlank() }
                ?: if (video.path.startsWith("online-video://")) {
                    val vId = Regex("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})").find(video.path)?.groupValues?.get(1)
                    vId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                } else null
            if (!thumbUrl.isNullOrBlank()) {
                onlineThumbBitmap = try {
                    com.example.ui.components.loadRemoteAudioThumbnail(thumbUrl, targetSizePx = 1000)
                } catch (_: Throwable) { null }
            }
        }
    }
    val effectiveBody = onlineBundle?.data ?: body
    val effectiveAudioExtras = onlineBundle?.audioExtras ?: audioExtras
    val effectiveDirectStreamUrl = onlineBundle?.directStreamUrl?.takeIf { it.isNotBlank() }
        ?: onlineDirectStreamUrl?.takeIf { it.isNotBlank() }
    val effectiveThumb = onlineThumbBitmap ?: attachedCover ?: mediaThumbnail

    if (onlineDownloadReq != null) {
        val req = onlineDownloadReq!!
        val srcType = when {
            req.audio -> com.example.util.DownloadSourceType.ONLINE_AUDIO
            video.path.startsWith(com.example.util.OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX) -> com.example.util.DownloadSourceType.ONLINE_VIDEO
            else -> com.example.util.DownloadSourceType.NETWORK_LINK
        }
        val hdrs = remember(video.path, req.url) {
            com.example.util.media.PluginPlaybackSessions.get(video.path)?.let { s ->
                s.servers.firstOrNull { it.link == video.path }?.let { sv ->
                    if (sv.headers.isNotEmpty()) sv.headers else s.headers
                } ?: s.headers
            } ?: emptyMap()
        }
        com.example.ui.components.DownloadOptionsSheet(
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            url = req.url,
            initialTitle = req.title,
            initialAuthor = req.author,
            initialThumbnail = req.thumbnail,
            startWithAudio = req.audio,
            audioOnly = req.audio,
            sourceType = srcType,
            headers = hdrs,
            onDismiss = { onlineDownloadReq = null }
        )
    }

    val effectiveOnlineDownload: (() -> Unit)? = onOnlineDownload ?: if (isOnlineAudioMedia || isOnlineVideoMedia) {
        {
            val targetUrl = when {
                isOnlineAudioMedia -> video.path.removePrefix(com.example.ui.components.ONLINE_TRACK_PATH_PREFIX)
                video.path.startsWith(com.example.util.OnlineVideoService.ONLINE_VIDEO_PATH_PREFIX) ->
                    com.example.util.OnlineVideoService.toWatchUrl(video.path)
                else -> onlinePlaybackInfo?.pageUrl?.takeIf { it.startsWith("http", true) }
                    ?: video.path.takeIf { it.startsWith("http", true) }
                    ?: effectiveDirectStreamUrl
                    ?: video.uri.toString()
            }
            onlineDownloadReq = com.example.ui.components.DownloadRequest(
                url = targetUrl,
                title = onlineBundle?.data?.tracks?.firstOrNull()?.name?.takeIf { it.isNotBlank() } ?: video.displayName,
                author = video.channelName,
                thumbnail = video.thumbnailUrl,
                audio = isOnlineAudioMedia
            )
        }
    } else null

    val infoShapeEpoch = remember { com.example.ui.components.ExpressiveShapeClock.next() }
    androidx.compose.runtime.CompositionLocalProvider(
        com.example.ui.components.LocalExpressiveShapeEpoch provides infoShapeEpoch
    ) {
    Box(if (embeddedInSheet) Modifier.fillMaxSize() else Modifier.fillMaxSize().background(background)) {
        if (!embeddedInSheet) {
            // Settings > Appearance > Background: same page animation as Home plays behind this page too
            com.example.background.PageBackdrop(uiState.themeMode)
        }
        Column(
            Modifier
                .fillMaxSize()
                .then(if (embeddedInSheet) Modifier else Modifier.padding(top = safeTopPadding + 8.dp))
                .padding(horizontal = 16.dp)
        ) {
            if (embeddedInSheet) {
                ViauraSheetHeader(
                    title = "Media Information",
                    subtitle = video.displayName,
                    isDark = isDark,
                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            androidx.compose.material3.IconButton(
                                onClick = {
                                    isSearchActive = !isSearchActive
                                    if (!isSearchActive) searchQuery = ""
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Search",
                                    tint = primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            androidx.compose.material3.IconButton(
                                onClick = { copyText(infoText) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy",
                                    tint = primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            androidx.compose.material3.IconButton(
                                onClick = { shareText(infoText) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = "Share",
                                    tint = primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (onEditClick != null) {
                                androidx.compose.material3.IconButton(
                                    onClick = onEditClick,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    StyledIcon(
                                        drawableRes = R.drawable.viaura_pen_2,
                                        contentDescription = "Edit Audio Tags",
                                        tint = primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                )
            } else {
                HeaderBar(
                    title = "Media Information & Extractor",
                    subtitle = video.displayName,
                    themeMode = uiState.themeMode,
                    onSettingsClick = null, // Settings button removed as requested
                    onBackClick = onBack,
                    onSearchClick = {
                        isSearchActive = !isSearchActive
                        if (!isSearchActive) searchQuery = ""
                    },
                    onSortClick = null,
                    onCopyClick = { copyText(infoText) },
                    onShareClick = { shareText(infoText) }
                )
            }

            // Sleek Search Bar for Media Information
            AnimatedVisibility(
                visible = isSearchActive,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp)
                        .liquidSearchSurface(RoundedCornerShape(18.dp), isDark, surface, border)
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        StyledIcon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = AccentSkyBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search by language (hi, ja, en), codec, quality (1080p), chapter, font...",
                                    fontSize = 13.sp,
                                    color = secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                                    color = primary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Normal
                                ),
                                cursorBrush = SolidColor(AccentSkyBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(primary.copy(alpha = 0.08f))
                                    .clickable { searchQuery = "" },
                                contentAlignment = Alignment.Center
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Clear,
                                    contentDescription = "Clear",
                                    tint = secondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Tabs sit right under the header (Overview / Videos / Audios ...) as the same sliding line tabs the Online videos
            // page uses (Home / Subs / Live ...): swipe the strip sideways, the gradient underline slides to the chosen tab.
            // Swiping the page left / right moves between them like the Settings dashboard tabs.
            ChannelTabsRow(
                tabs = sections.map { it.name to it.title },
                selectedId = active.name,
                onSelect = { id -> sections.firstOrNull { it.name == id }?.let { active = it } },
                isDark = isDark,
                centerSelected = true
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (effectiveBody == null && error == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentSkyBlue)
                    }
                } else if (error != null && onlineBundle == null) {
                    InfoCard(title = "Unable to scan media", isDark = isDark, border = border, surface = surface) {
                        Text(error!!, color = secondary, fontSize = 14.sp)
                    }
                } else if (effectiveBody != null) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondViewportPageCount = 1,
                        key = { sections.getOrNull(it)?.name ?: it }
                    ) { page ->
                        val pageSection = sections.getOrNull(page)
                        if (pageSection != null) {
                            MediaInfoContent(
                                section = pageSection,
                                data = effectiveBody,
                                video = video,
                                searchQuery = searchQuery,
                                mediaThumbnail = effectiveThumb,
                                thumbnailFromAttachment = attachedCover != null,
                                isDark = isDark,
                                primary = primary,
                                secondary = secondary,
                                surface = surface,
                                border = border,
                                chapterFormat = chapterFormat,
                                onChapterFormatChange = { chapterFormat = it },
                                expandedAttachments = expandedAttachments,
                                onExpandedAttachmentsChange = { expandedAttachments = it },
                                onExtractAllFonts = { showFontDirectoryPicker = true },
                                onExtract = { outName, work ->
                                    // opens the folder picker; the extraction runs when the folder is confirmed
                                    pendingOutputName = outName
                                    pendingExtract = work
                                    showPicker = true
                                },
                                onCopy = ::copyText,
                                onShare = ::shareText,
                                onProgress = { f, msg, name ->
                                    progress = f
                                    progressMessage = msg
                                    progressName = name
                                },
                                isAudio = isAudioMedia,
                                audioExtras = effectiveAudioExtras,
                                audioExtrasLoading = audioExtrasLoading && onlineBundle == null,
                                onlineDirectUrl = effectiveDirectStreamUrl,
                                onOnlineDownload = effectiveOnlineDownload,
                                liveLyricsContent = liveLyricsContent
                            )
                        }
                    }
                }
            }

        }

        AnimatedVisibility(
            visible = processing,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).navigationBarsPadding()
        ) {
            BottomMoveCopyProgressBar(
                isDark = isDark,
                alphaRatio = (uiState.glassBlurTransparency / 100f).coerceIn(.15f, 1f),
                isMove = false,
                customActionText = "Extracting...",
                customIcon = Icons.Outlined.Download,
                progressFraction = progress,
                currentItemName = progressName,
                completedCount = if (progress >= 1f) 1 else 0,
                totalCount = 1
            )
        }
    }
    }
}

