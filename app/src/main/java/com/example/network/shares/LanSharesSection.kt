package com.example.network.shares

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import com.example.ui.i18n.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.player.AudioPlaybackManager
import com.example.ui.components.StyledIcon
import com.example.ui.components.ViauraGlassBottomSheet
import com.example.ui.components.ViauraOutlinedTextField
import com.example.ui.components.ViauraSheetHeader
import com.example.ui.screens.AudioTrackItem
import com.example.ui.screens.VideoItem
import com.example.ui.screens.formatFileSize
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun LanSharesSection(
    isDark: Boolean,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by RemoteShareStore.version.collectAsState()
    val shares = remember(version) { RemoteShareStore.getAll(context) }

    var activeShare by remember { mutableStateOf<RemoteShareConfig?>(null) }
    var currentPath by remember { mutableStateOf("/") }
    var entries by remember { mutableStateOf<List<RemoteFileEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var showEditSheet by remember { mutableStateOf(false) }
    var editingShare by remember { mutableStateOf<RemoteShareConfig?>(null) }
    var prefillHost by remember { mutableStateOf<DiscoveredLanHost?>(null) }

    var isScanningLan by remember { mutableStateOf(false) }
    var discoveredHosts by remember { mutableStateOf<List<DiscoveredLanHost>>(emptyList()) }

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    fun refreshFolder(share: RemoteShareConfig, path: String) {
        scope.launch {
            isLoading = true
            loadError = null
            val res = RemoteShareEngine.listDirectory(share, path)
            isLoading = false
            res.onSuccess { entries = it }
                .onFailure { loadError = it.message ?: "Failed to list directory" }
        }
    }

    BackHandler(enabled = activeShare != null) {
        val s = activeShare ?: return@BackHandler
        val base = "/" + s.basePath.trim('/')
        if (currentPath == "/" || currentPath == base) {
            activeShare = null
            entries = emptyList()
        } else {
            val parent = currentPath.substringBeforeLast('/', "").ifBlank { "/" }
            currentPath = parent
            refreshFolder(s, parent)
        }
    }

    fun openEntry(share: RemoteShareConfig, entry: RemoteFileEntry) {
        if (entry.isDirectory) {
            currentPath = entry.fullPath
            refreshFolder(share, entry.fullPath)
            return
        }
        if (entry.isVideo) {
            val videoEntries = entries.filter { it.isVideo }
            val playlist = videoEntries.map { ve ->
                val url = RemoteShareLoopbackServer.registerStreamUrl(share, ve)
                VideoItem(
                    id = -kotlin.math.abs(("share:${share.id}:${ve.fullPath}").hashCode().toLong()) - 5000L,
                    uri = Uri.parse(url),
                    displayName = ve.name,
                    path = url,
                    sizeBytes = ve.sizeBytes,
                    durationMs = 0L,
                    dateModified = ve.modifiedMs / 1000L,
                    isOnline = true,
                    channelName = share.name,
                    isDirectStream = true
                )
            }
            val selected = playlist.firstOrNull { it.displayName == entry.name } ?: run {
                val url = RemoteShareLoopbackServer.registerStreamUrl(share, entry)
                VideoItem(
                    id = -kotlin.math.abs(("share:${share.id}:${entry.fullPath}").hashCode().toLong()) - 5000L,
                    uri = Uri.parse(url),
                    displayName = entry.name,
                    path = url,
                    sizeBytes = entry.sizeBytes,
                    durationMs = 0L,
                    dateModified = entry.modifiedMs / 1000L,
                    isOnline = true,
                    channelName = share.name,
                    isDirectStream = true
                )
            }
            onPlayVideo(selected, playlist.ifEmpty { listOf(selected) })
        } else if (entry.isAudio) {
            val audioEntries = entries.filter { it.isAudio }
            val tracks = audioEntries.map { ae ->
                val url = RemoteShareLoopbackServer.registerStreamUrl(share, ae)
                AudioTrackItem(
                    id = -kotlin.math.abs(("share:${share.id}:${ae.fullPath}").hashCode().toLong()) - 6000L,
                    uri = Uri.parse(url),
                    title = ae.name.substringBeforeLast('.'),
                    artist = share.name,
                    album = share.protocol.displayName,
                    durationMs = 0L,
                    path = url,
                    sizeBytes = ae.sizeBytes,
                    format = ae.name.substringAfterLast('.', "").uppercase()
                )
            }
            val target = tracks.firstOrNull { it.title == entry.name.substringBeforeLast('.') } ?: tracks.firstOrNull()
            if (target != null) {
                AudioPlaybackManager.openFullScreen()
                AudioPlaybackManager.playTrack(context, target, tracks)
            }
        } else {
            Toast.makeText(context, "Unsupported file type: ${entry.name}", Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        val currentShare = activeShare
        if (currentShare == null) {
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Action Buttons Row: Add Share + Scan LAN
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(AccentGradient)
                                .clickable {
                                    editingShare = null
                                    prefillHost = null
                                    showEditSheet = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StyledIcon(drawableRes = R.drawable.viaura_add_square, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Text("Add Share", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardBg)
                                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                .clickable(enabled = !isScanningLan) {
                                    scope.launch {
                                        isScanningLan = true
                                        discoveredHosts = RemoteShareEngine.discoverLanHosts(context)
                                        isScanningLan = false
                                        if (discoveredHosts.isEmpty()) {
                                            Toast.makeText(context, "No mDNS shares found. Add IP manually.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isScanningLan) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentSkyBlueStrong)
                                } else {
                                    StyledIcon(drawableRes = R.drawable.viaura_lan, contentDescription = null, tint = AccentSkyBlueStrong, modifier = Modifier.size(18.dp))
                                }
                                Text(if (isScanningLan) "Scanning…" else "Scan LAN", color = primaryText, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            }
                        }
                    }
                }

                if (discoveredHosts.isNotEmpty()) {
                    item {
                        Text(
                            text = "DISCOVERED ON WI-FI",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = secondaryText,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(discoveredHosts) { host ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardBg)
                                .border(1.dp, AccentSkyBlue.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .clickable {
                                    editingShare = null
                                    prefillHost = host
                                    showEditSheet = true
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StyledIcon(drawableRes = R.drawable.viaura_lan, contentDescription = null, tint = AccentSkyBlueStrong, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(host.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = primaryText)
                                Text("${host.protocol.displayName} · ${host.host}:${host.port}", fontSize = 11.5.sp, color = secondaryText)
                            }
                            Text("Configure", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlueStrong)
                        }
                    }
                }

                item {
                    Text(
                        text = "SAVED SHARES (SMB / WEBDAV / FTP / SFTP)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = secondaryText,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (shares.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(cardBg)
                                .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StyledIcon(drawableRes = R.drawable.viaura_lan, contentDescription = null, tint = AccentSkyBlueStrong, modifier = Modifier.size(34.dp))
                            Text("No Network Shares Yet", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = primaryText)
                            Text(
                                text = "Connect to Windows/Mac SMB folders, NAS WebDAV, FTP or SFTP servers and stream videos directly with instant seeking.",
                                fontSize = 12.5.sp,
                                color = secondaryText
                            )
                        }
                    }
                } else {
                    items(shares, key = { it.id }) { share ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(cardBg)
                                .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                                .clickable {
                                    activeShare = share
                                    val startPath = "/" + share.basePath.trim('/')
                                    currentPath = startPath
                                    refreshFolder(share, startPath)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AccentGradient),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = share.protocol.name,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = share.name,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val detail = buildString {
                                    append(share.host).append(":").append(share.port)
                                    if (share.shareName.isNotBlank()) append("/").append(share.shareName)
                                }
                                Text(
                                    text = detail,
                                    fontSize = 11.5.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingShare = share
                                    prefillHost = null
                                    showEditSheet = true
                                }
                            ) {
                                StyledIcon(drawableRes = R.drawable.viaura_pen_2, contentDescription = "Edit", tint = secondaryText, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { RemoteShareStore.delete(context, share.id) }) {
                                StyledIcon(drawableRes = R.drawable.viaura_trash_bin_2, contentDescription = "Delete", tint = secondaryText, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        } else {
            // Directory Browser for activeShare
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBg)
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        val base = "/" + currentShare.basePath.trim('/')
                        if (currentPath == "/" || currentPath == base) {
                            activeShare = null
                            entries = emptyList()
                        } else {
                            val parent = currentPath.substringBeforeLast('/', "").ifBlank { "/" }
                            currentPath = parent
                            refreshFolder(currentShare, parent)
                        }
                    }) {
                        StyledIcon(drawableRes = R.drawable.viaura_arrow_back, contentDescription = "Back", tint = primaryText, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(currentShare.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryText, maxLines = 1)
                        Text(currentPath, fontSize = 11.5.sp, color = secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { refreshFolder(currentShare, currentPath) }) {
                        StyledIcon(drawableRes = R.drawable.viaura_refresh, contentDescription = "Refresh", tint = primaryText, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentSkyBlueStrong)
                    }
                } else if (!loadError.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x26EF4444))
                            .border(1.dp, Color(0x66EF4444), RoundedCornerShape(16.dp))
                            .padding(16.dp)
                    ) {
                        Text(loadError.orEmpty(), color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C), fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(entries, key = { it.fullPath }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(cardBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                    .clickable { openEntry(currentShare, entry) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StyledIcon(
                                    drawableRes = when {
                                        entry.isDirectory -> R.drawable.viaura_folder
                                        entry.isVideo -> R.drawable.viaura_video
                                        entry.isAudio -> R.drawable.viaura_song
                                        entry.isSubtitle -> R.drawable.viaura_subtitles
                                        else -> R.drawable.viaura_folder_with_files
                                    },
                                    contentDescription = null,
                                    tint = if (entry.isDirectory || entry.isVideo || entry.isAudio) AccentSkyBlueStrong else secondaryText,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = if (entry.isDirectory) "Folder" else formatFileSize(entry.sizeBytes)
                                    Text(meta, fontSize = 11.5.sp, color = secondaryText)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditSheet) {
        RemoteShareConfigBottomSheet(
            initial = editingShare,
            prefill = prefillHost,
            isDark = isDark,
            onSaved = { cfg ->
                RemoteShareStore.save(context, cfg)
                showEditSheet = false
            },
            onDismiss = { showEditSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteShareConfigBottomSheet(
    initial: RemoteShareConfig?,
    prefill: DiscoveredLanHost?,
    isDark: Boolean,
    onSaved: (RemoteShareConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    var protocol by remember { mutableStateOf(initial?.protocol ?: prefill?.protocol ?: ShareProtocol.SMB) }
    var name by remember { mutableStateOf(initial?.name ?: prefill?.name ?: "") }
    var host by remember { mutableStateOf(initial?.host ?: prefill?.host ?: "") }
    var portText by remember { mutableStateOf((initial?.port ?: prefill?.port ?: protocol.defaultPort).toString()) }
    var shareName by remember { mutableStateOf(initial?.shareName ?: "") }
    var basePath by remember { mutableStateOf(initial?.basePath ?: "/") }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf(initial?.password ?: "") }
    var useTls by remember { mutableStateOf(initial?.useTls ?: (protocol == ShareProtocol.WEBDAV)) }
    var anonymous by remember { mutableStateOf(initial?.anonymous ?: false) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    ViauraGlassBottomSheet(
        isDark = isDark,
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ViauraSheetHeader(
                title = if (initial != null) "Edit Network Share" else "Add Network Share",
                subtitle = "SMB / WebDAV / FTP / SFTP",
                isDark = isDark
            )

            // Protocol Underline Tabs (SMB / LAN | WebDAV | FTP | SFTP)
            val protoBounds = remember { mutableStateMapOf<ShareProtocol, Pair<Float, Float>>() }
            val protoScroll = rememberScrollState()
            var stripWidthPx by remember { mutableStateOf(0) }
            val density = LocalDensity.current
            val selectedBounds = protoBounds[protocol]
            val targetLeft = selectedBounds?.first ?: 0f
            val targetRight = (selectedBounds?.first ?: 0f) + (selectedBounds?.second ?: 0f)
            val lastIdx = remember { intArrayOf(ShareProtocol.entries.indexOf(protocol)) }
            val curIdx = ShareProtocol.entries.indexOf(protocol)
            val movingRight = curIdx >= lastIdx[0]
            SideEffect { lastIdx[0] = curIdx }
            val fastSpec = tween<Float>(durationMillis = 200, easing = FastOutSlowInEasing)
            val slowSpec = tween<Float>(durationMillis = 340, easing = FastOutSlowInEasing)
            val leftEdge by animateFloatAsState(targetValue = targetLeft, animationSpec = if (movingRight) slowSpec else fastSpec, label = "ProtoTabLeft")
            val rightEdge by animateFloatAsState(targetValue = targetRight, animationSpec = if (movingRight) fastSpec else slowSpec, label = "ProtoTabRight")

            LaunchedEffect(protocol, selectedBounds, stripWidthPx) {
                val b = selectedBounds ?: return@LaunchedEffect
                if (stripWidthPx <= 0) return@LaunchedEffect
                val target = (b.first + b.second / 2f - stripWidthPx / 2f).roundToInt().coerceAtLeast(0)
                protoScroll.animateScrollTo(target, tween(260, easing = FastOutSlowInEasing))
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { stripWidthPx = it.width }
                        .horizontalScroll(protoScroll)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        ShareProtocol.entries.forEach { p ->
                            val sel = protocol == p
                            val labelColor by animateColorAsState(
                                targetValue = if (sel) primaryText else secondaryText,
                                animationSpec = tween(200),
                                label = "ProtoTabText"
                            )
                            Column(
                                modifier = Modifier
                                    .width(IntrinsicSize.Max)
                                    .onGloballyPositioned { coords ->
                                        protoBounds[p] = coords.positionInParent().x to coords.size.width.toFloat()
                                    }
                                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                        protocol = p
                                        portText = p.defaultPort.toString()
                                        if (p == ShareProtocol.WEBDAV) useTls = true
                                        else if (p != ShareProtocol.FTP) useTls = false
                                    }
                                    .padding(horizontal = 4.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    p.displayName,
                                    fontSize = 14.5.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    color = labelColor,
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

            ViauraOutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = "Display Name",
                placeholder = "Home NAS / PC",
                isDark = isDark,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ViauraOutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = "Host / IP",
                    placeholder = "192.168.1.50",
                    isDark = isDark,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.weight(1f)
                )
                ViauraOutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                    label = "Port",
                    isDark = isDark,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(96.dp)
                )
            }

            if (protocol == ShareProtocol.SMB) {
                ViauraOutlinedTextField(
                    value = shareName,
                    onValueChange = { shareName = it },
                    label = "SMB Share Name",
                    placeholder = "Movies or Public",
                    isDark = isDark,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            ViauraOutlinedTextField(
                value = basePath,
                onValueChange = { basePath = it },
                label = "Initial Folder Path",
                placeholder = "/",
                isDark = isDark,
                modifier = Modifier.fillMaxWidth()
            )

            if (protocol != ShareProtocol.SFTP) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Guest / Anonymous Login", fontSize = 13.5.sp, color = primaryText)
                    Switch(checked = anonymous, onCheckedChange = { anonymous = it })
                }
            }

            if (protocol == ShareProtocol.WEBDAV || protocol == ShareProtocol.FTP) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (protocol == ShareProtocol.WEBDAV) "Use HTTPS" else "Use FTPS (TLS)", fontSize = 13.5.sp, color = primaryText)
                    Switch(checked = useTls, onCheckedChange = {
                        useTls = it
                        if (protocol == ShareProtocol.WEBDAV) portText = if (it) "443" else "80"
                    })
                }
            }

            AnimatedVisibility(visible = !anonymous || protocol == ShareProtocol.SFTP) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ViauraOutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = "Username",
                        isDark = isDark,
                        leadingIcon = { StyledIcon(drawableRes = R.drawable.viaura_user, contentDescription = null, tint = secondaryText, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    ViauraOutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "Password",
                        isDark = isDark,
                        leadingIcon = { StyledIcon(drawableRes = R.drawable.viaura_lock, contentDescription = null, tint = secondaryText, modifier = Modifier.size(18.dp)) },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            testResult?.let { msg ->
                Text(msg, fontSize = 12.5.sp, color = if (msg.startsWith("Connected")) Color(0xFF22C55E) else Color(0xFFEF4444))
            }

            fun buildConfig() = RemoteShareConfig(
                id = initial?.id ?: UUID.randomUUID().toString(),
                name = name.trim().ifBlank { host.trim() },
                protocol = protocol,
                host = host.trim(),
                port = portText.toIntOrNull() ?: protocol.defaultPort,
                shareName = shareName.trim(),
                basePath = basePath.trim().ifBlank { "/" },
                username = username.trim(),
                password = password,
                useTls = useTls,
                anonymous = anonymous && protocol != ShareProtocol.SFTP
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                        .clickable(enabled = !testing && host.isNotBlank()) {
                            scope.launch {
                                testing = true
                                testResult = null
                                val cfg = buildConfig()
                                val res = RemoteShareEngine.listDirectory(cfg, cfg.basePath)
                                testing = false
                                testResult = res.fold(
                                    onSuccess = { "Connected! Found ${it.size} item(s)." },
                                    onFailure = { it.message ?: "Connection failed" }
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (testing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentSkyBlueStrong)
                    } else {
                        Text("Test", fontWeight = FontWeight.Bold, color = primaryText)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AccentGradient)
                        .clickable(enabled = host.isNotBlank()) {
                            val cfg = buildConfig()
                            if (cfg.host.isBlank()) {
                                Toast.makeText(context, "Enter Host / IP", Toast.LENGTH_SHORT).show()
                            } else {
                                onSaved(cfg)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Save Share", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
