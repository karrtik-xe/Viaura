package com.example.mediaserver

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.LinkThumbnail
import com.example.ui.components.StyledIcon
import com.example.ui.screens.VideoItem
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

@Composable
fun MediaServerBrowserTab(
    serverType: MediaServerType,
    isDark: Boolean,
    searchQuery: String = "",
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storeVersion by MediaServerStore.version.collectAsState()

    val savedAccounts = remember(serverType, storeVersion) {
        MediaServerStore.getAccounts(context, serverType)
    }
    val activeAccount = remember(serverType, storeVersion) {
        MediaServerStore.getActiveAccount(context, serverType)
    }

    var showConnectSheet by remember(serverType) { mutableStateOf(activeAccount == null) }
    var libraries by remember(activeAccount?.id) { mutableStateOf<List<MediaServerLibrary>>(emptyList()) }
    var selectedLibraryId by remember(activeAccount?.id) { mutableStateOf<String?>(null) }
    var continueWatching by remember(activeAccount?.id) { mutableStateOf<List<MediaServerItem>>(emptyList()) }
    var items by remember(activeAccount?.id) { mutableStateOf<List<MediaServerItem>>(emptyList()) }
    var isLoading by remember(activeAccount?.id) { mutableStateOf(false) }
    var selectedItem by remember { mutableStateOf<MediaServerItem?>(null) }
    var launchingPlayId by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableStateOf(0) }

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    LaunchedEffect(activeAccount?.id, refreshNonce) {
        val acc = activeAccount ?: return@LaunchedEffect
        isLoading = true
        libraries = MediaServerApiClient.fetchLibraries(context, acc)
        continueWatching = MediaServerApiClient.fetchContinueWatching(context, acc)
        items = MediaServerApiClient.fetchItems(context, acc, selectedLibraryId, searchQuery)
        isLoading = false
    }

    LaunchedEffect(activeAccount?.id, selectedLibraryId, searchQuery) {
        val acc = activeAccount ?: return@LaunchedEffect
        isLoading = true
        items = MediaServerApiClient.fetchItems(context, acc, selectedLibraryId, searchQuery)
        isLoading = false
    }

    fun playMediaItem(item: MediaServerItem, siblingItems: List<MediaServerItem> = emptyList()) {
        val acc = activeAccount ?: return
        if (launchingPlayId != null) return
        launchingPlayId = item.id
        scope.launch {
            val resolved = MediaServerApiClient.resolvePlayableUrl(context, acc, item)
            if (resolved == null) {
                launchingPlayId = null
                Toast.makeText(context, "Could not resolve stream URL", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val mainVideo = MediaServerApiClient.prepareVideoItem(context, acc, item, resolved.first, resolved.second)
            val playlist = if (siblingItems.isNotEmpty()) {
                siblingItems.mapNotNull { sib ->
                    val u = sib.streamUrl ?: return@mapNotNull if (sib.id == item.id) mainVideo else null
                    if (sib.id == item.id) mainVideo
                    else MediaServerApiClient.prepareVideoItem(context, acc, sib, u, sib.streamHeaders)
                }
            } else {
                listOf(mainVideo)
            }
            launchingPlayId = null
            onPlayVideo(mainVideo, playlist)
        }
    }

    val iconRes = when (serverType) {
        MediaServerType.JELLYFIN -> R.drawable.ic_server_jellyfin
        MediaServerType.PLEX -> R.drawable.ic_server_plex
        MediaServerType.EMBY -> R.drawable.ic_server_emby
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (activeAccount == null) {
            // Empty / Not Connected state
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(AccentGradient),
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        drawableRes = iconRes,
                        contentDescription = serverType.displayName,
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Connect to ${serverType.displayName}",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Link your ${serverType.displayName} server to browse libraries, posters, seasons, and sync watch progress automatically.",
                    fontSize = 13.5.sp,
                    color = secondaryText,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(22.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(AccentGradient)
                        .clickable { showConnectSheet = true }
                        .padding(horizontal = 26.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Connect ${serverType.displayName} Server",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp
                    )
                }
                Spacer(modifier = Modifier.height(80.dp))
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 114.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Server Status Header Card
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(cardBg)
                            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AccentGradient),
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                drawableRes = iconRes,
                                contentDescription = serverType.displayName,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF22C55E))
                                )
                                Text(
                                    text = activeAccount.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = activeAccount.serverUrl,
                                fontSize = 11.5.sp,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { refreshNonce++ }) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = primaryText)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0x1FFFFFFF) else Color(0x12000000))
                                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                .clickable { showConnectSheet = true }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Outlined.SwapHoriz, contentDescription = null, tint = AccentSkyBlueStrong, modifier = Modifier.size(16.dp))
                                Text("Servers", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = primaryText)
                            }
                        }
                    }
                }

                // Continue Watching Carousel
                if (continueWatching.isNotEmpty() && searchQuery.isBlank() && selectedLibraryId == null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "CONTINUE WATCHING",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = secondaryText,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(continueWatching, key = { "cw_${it.id}" }) { cw ->
                                    Column(
                                        modifier = Modifier
                                            .width(190.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(cardBg)
                                            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                            .clickable {
                                                if (cw.isPlayable) playMediaItem(cw) else selectedItem = cw
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(106.dp)
                                        ) {
                                            LinkThumbnail(
                                                thumbnail = cw.backdropUrl ?: cw.posterUrl,
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Outlined.Movie, contentDescription = null, tint = secondaryText)
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0x99000000)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (launchingPlayId == cw.id) {
                                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                                } else {
                                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = Color.White)
                                                }
                                            }
                                            if (cw.progressFraction > 0f) {
                                                LinearProgressIndicator(
                                                    progress = { cw.progressFraction },
                                                    color = AccentSkyBlueStrong,
                                                    trackColor = Color(0x66000000),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .fillMaxWidth()
                                                        .height(3.dp)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(
                                                text = cw.title,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = primaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (cw.subtitle.isNotBlank()) {
                                                Text(
                                                    text = cw.subtitle,
                                                    fontSize = 11.sp,
                                                    color = secondaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Library Filter Chips
                if (libraries.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val allSelected = selectedLibraryId == null
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (allSelected) AccentGradient else SolidColor(cardBg))
                                    .border(1.dp, if (allSelected) Color.Transparent else borderColor, RoundedCornerShape(50))
                                    .clickable { selectedLibraryId = null }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "All",
                                    fontSize = 12.5.sp,
                                    fontWeight = if (allSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (allSelected) Color.White else primaryText
                                )
                            }
                            libraries.forEach { lib ->
                                val isSel = selectedLibraryId == lib.id
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (isSel) AccentGradient else SolidColor(cardBg))
                                        .border(1.dp, if (isSel) Color.Transparent else borderColor, RoundedCornerShape(50))
                                        .clickable { selectedLibraryId = lib.id }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = lib.name,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSel) Color.White else primaryText
                                    )
                                }
                            }
                        }
                    }
                }

                if (isLoading && items.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AccentSkyBlueStrong)
                        }
                    }
                } else if (items.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 44.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Dns, contentDescription = null, tint = secondaryText, modifier = Modifier.size(34.dp))
                            Text("No media items found", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = secondaryText)
                        }
                    }
                } else {
                    items(items, key = { it.id }) { item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardBg)
                                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                .clickable { selectedItem = item }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.68f)
                            ) {
                                LinkThumbnail(
                                    thumbnail = item.posterUrl ?: item.backdropUrl,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Outlined.Movie, contentDescription = null, tint = secondaryText)
                                    }
                                }

                                // Top badges
                                if (item.resolutionBadge.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xAA000000))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(item.resolutionBadge, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                                if (item.watched) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = "Watched",
                                        tint = Color(0xFF22C55E),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(18.dp)
                                    )
                                } else if (item.rating != null && item.rating > 0f) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xAA000000))
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(Icons.Outlined.Star, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(11.dp))
                                        Text("%.1f".format(item.rating), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }

                                if (item.progressFraction > 0f && !item.watched) {
                                    LinearProgressIndicator(
                                        progress = { item.progressFraction },
                                        color = AccentSkyBlueStrong,
                                        trackColor = Color(0x66000000),
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(3.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)) {
                                Text(
                                    text = item.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle.ifBlank { if (item.kind == MediaServerItemKind.SERIES) "Series" else "Movie" },
                                    fontSize = 10.5.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConnectSheet) {
        MediaServerConnectBottomSheet(
            serverType = serverType,
            isDark = isDark,
            savedAccounts = savedAccounts,
            activeAccountId = activeAccount?.id,
            onConnected = {
                selectedLibraryId = null
                refreshNonce++
            },
            onSwitchAccount = { acc ->
                MediaServerStore.setActiveAccountId(context, acc.type, acc.id)
                selectedLibraryId = null
                refreshNonce++
            },
            onRemoveAccount = { acc ->
                MediaServerStore.removeAccount(context, acc.id)
            },
            onDismiss = { showConnectSheet = false }
        )
    }

    selectedItem?.let { detailItem ->
        val acc = activeAccount
        if (acc != null) {
            MediaServerDetailBottomSheet(
                account = acc,
                item = detailItem,
                isDark = isDark,
                launchingId = launchingPlayId,
                onPlay = { chosen, siblings ->
                    playMediaItem(chosen, siblings)
                    selectedItem = null
                },
                onDismiss = { selectedItem = null }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaServerDetailBottomSheet(
    account: MediaServerAccount,
    item: MediaServerItem,
    isDark: Boolean,
    launchingId: String?,
    onPlay: (MediaServerItem, List<MediaServerItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val containerBg = if (isDark) Color(0xFF0E1526) else Color(0xFFF6F9FF)
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    var seasons by remember(item.id) { mutableStateOf<List<MediaServerItem>>(emptyList()) }
    var selectedSeason by remember(item.id) { mutableStateOf<MediaServerItem?>(null) }
    var episodes by remember(item.id) { mutableStateOf<List<MediaServerItem>>(emptyList()) }
    var loadingChildren by remember(item.id) { mutableStateOf(false) }

    LaunchedEffect(item.id) {
        if (item.kind == MediaServerItemKind.SERIES) {
            loadingChildren = true
            seasons = MediaServerApiClient.fetchSeasons(context, account, item.id)
            val first = seasons.firstOrNull()
            selectedSeason = first
            if (first != null) {
                episodes = MediaServerApiClient.fetchEpisodes(context, account, item.id, first.id)
            }
            loadingChildren = false
        }
    }

    LaunchedEffect(selectedSeason?.id) {
        val s = selectedSeason ?: return@LaunchedEffect
        if (item.kind == MediaServerItemKind.SERIES) {
            loadingChildren = true
            episodes = MediaServerApiClient.fetchEpisodes(context, account, item.id, s.id)
            loadingChildren = false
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
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Backdrop Hero
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
            ) {
                LinkThumbnail(
                    thumbnail = item.backdropUrl ?: item.posterUrl,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF1E293B)))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, containerBg.copy(alpha = 0.85f), containerBg)
                            )
                        )
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(CircleShape)
                        .background(Color(0x88000000))
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = item.title,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        item.year?.let { Text("$it", fontSize = 12.5.sp, color = secondaryText) }
                        if (item.resolutionBadge.isNotBlank()) Text("· ${item.resolutionBadge}", fontSize = 12.5.sp, color = AccentSkyBlueStrong, fontWeight = FontWeight.Bold)
                        item.rating?.let { Text("· ★ %.1f".format(it), fontSize = 12.5.sp, color = Color(0xFFFBBF24), fontWeight = FontWeight.SemiBold) }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (item.isPlayable) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AccentGradient)
                            .clickable(enabled = launchingId == null) { onPlay(item, emptyList()) },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = Color.White)
                            val resumeText = if (item.resumePositionMs > 5_000L && !item.watched) {
                                val min = (item.resumePositionMs / 60_000L)
                                val sec = (item.resumePositionMs / 1000L) % 60L
                                "Resume (%d:%02d)".format(min, sec)
                            } else "Play Now"
                            Text(resumeText, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }

                if (item.overview.isNotBlank()) {
                    Text(
                        text = item.overview,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = secondaryText
                    )
                }

                if (item.kind == MediaServerItemKind.SERIES) {
                    if (seasons.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            seasons.forEach { s ->
                                val isSel = selectedSeason?.id == s.id
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (isSel) AccentGradient else SolidColor(cardBg))
                                        .border(1.dp, if (isSel) Color.Transparent else borderColor, RoundedCornerShape(50))
                                        .clickable { selectedSeason = s }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = s.title,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSel) Color.White else primaryText
                                    )
                                }
                            }
                        }
                    }

                    if (loadingChildren) {
                        Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AccentSkyBlueStrong)
                        }
                    } else {
                        episodes.forEach { ep ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(cardBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                    .clickable { onPlay(ep, episodes) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(104.dp)
                                        .height(60.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                ) {
                                    LinkThumbnail(
                                        thumbnail = ep.posterUrl ?: ep.backdropUrl,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF1E293B)))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x88000000)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                    if (ep.progressFraction > 0f) {
                                        LinearProgressIndicator(
                                            progress = { ep.progressFraction },
                                            color = AccentSkyBlueStrong,
                                            trackColor = Color(0x66000000),
                                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.5.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    val epLabel = ep.episodeNumber?.let { "E%02d · ".format(it) }.orEmpty()
                                    Text(
                                        text = "$epLabel${ep.title}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ep.overview.isNotBlank()) {
                                        Text(
                                            text = ep.overview,
                                            fontSize = 11.5.sp,
                                            color = secondaryText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
