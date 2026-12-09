package com.example.mediaserver

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.LinkThumbnail
import com.example.ui.components.LocalPanelTransparency
import com.example.ui.components.StyledIcon
import com.example.ui.components.ViauraGlassBottomSheet
import com.example.ui.components.ViauraServerBrandIcon
import com.example.ui.components.cardSurface
import com.example.ui.components.glassPanelColor
import com.example.ui.components.liquidGlassOr
import com.example.ui.components.rememberSkeletonShimmerBrush
import com.example.ui.screens.ChannelTabsRow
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
import com.example.ui.theme.Neutral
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
    var isLoading by remember(activeAccount?.id) { mutableStateOf(activeAccount != null) }
    var isItemsLoading by remember(activeAccount?.id) { mutableStateOf(false) }
    var selectedItem by remember { mutableStateOf<MediaServerItem?>(null) }
    var launchingPlayId by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableStateOf(0) }

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    // Open Connect / Account Switcher sheet whenever user taps the top HeaderBar server icon
    LaunchedEffect(MediaServerAuthSession.openConnectSheetFor) {
        if (MediaServerAuthSession.openConnectSheetFor == serverType) {
            showConnectSheet = true
            MediaServerAuthSession.openConnectSheetFor = null
        }
    }

    LaunchedEffect(activeAccount?.id, refreshNonce) {
        val acc = activeAccount ?: run {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        libraries = MediaServerApiClient.fetchLibraries(context, acc)
        continueWatching = MediaServerApiClient.fetchContinueWatching(context, acc)
        items = MediaServerApiClient.fetchItems(context, acc, selectedLibraryId, searchQuery)
        isLoading = false
    }

    LaunchedEffect(activeAccount?.id, selectedLibraryId, searchQuery) {
        val acc = activeAccount ?: return@LaunchedEffect
        isItemsLoading = true
        items = MediaServerApiClient.fetchItems(context, acc, selectedLibraryId, searchQuery)
        isItemsLoading = false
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

    Box(modifier = modifier.fillMaxSize()) {
        if (activeAccount == null) {
            // Empty / Not Connected state with full-color shining brand icon
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ViauraServerBrandIcon(
                    serverTypeId = serverType.id,
                    iconSize = 72.dp
                )
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "Connect to ${serverType.displayName}",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Link your ${serverType.displayName} server to browse libraries, posters, seasons, and sync watch progress.",
                    fontSize = 13.5.sp,
                    color = secondaryText,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(22.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(AccentGradient)
                        .clickable { showConnectSheet = true }
                        .padding(horizontal = 28.dp, vertical = 14.dp)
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
            Column(modifier = Modifier.fillMaxSize()) {
                // Top sliding line tab strip matching Online Videos (Home | Subs | Live | Playlists)
                val tabPairs = remember(libraries) {
                    buildList {
                        add("all" to "All")
                        libraries.forEach { lib -> add(lib.id to lib.name) }
                    }
                }
                val activeTabId = selectedLibraryId ?: "all"
                if (tabPairs.size > 1) {
                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                        ChannelTabsRow(
                            tabs = tabPairs,
                            selectedId = activeTabId,
                            onSelect = { id ->
                                val nextLib = if (id == "all") null else id
                                if (nextLib != selectedLibraryId) {
                                    items = emptyList()
                                    selectedLibraryId = nextLib
                                }
                            },
                            isDark = isDark,
                            centerSelected = true
                        )
                    }
                }

                if ((isLoading || isItemsLoading) && items.isEmpty()) {
                    MediaServerSkeleton(isDark = isDark)
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Continue Watching Horizontal Row (Provider-style wide cards)
                        if (continueWatching.isNotEmpty() && searchQuery.isBlank() && selectedLibraryId == null) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        StyledIcon(
                                            drawableRes = R.drawable.viaura_recent,
                                            contentDescription = null,
                                            tint = AccentSkyBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Continue watching",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = primaryText
                                        )
                                    }
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        contentPadding = PaddingValues(horizontal = 2.dp)
                                    ) {
                                        items(continueWatching, key = { "cw_${it.id}" }) { cw ->
                                            val cwShape = RoundedCornerShape(18.dp)
                                            Column(
                                                modifier = Modifier
                                                    .width(214.dp)
                                                    .cardSurface {
                                                        this.liquidGlassOr(
                                                            cwShape,
                                                            isDark,
                                                            LocalPanelTransparency.current,
                                                            elevation = 3.dp,
                                                            backdropBlur = false
                                                        ) {
                                                            this
                                                                .clip(cwShape)
                                                                .background(cardBg)
                                                                .border(1.dp, borderColor, cwShape)
                                                        }
                                                    }
                                                    .clip(cwShape)
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) {
                                                        if (cw.isPlayable) playMediaItem(cw) else selectedItem = cw
                                                    }
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(118.dp)
                                                ) {
                                                    LinkThumbnail(
                                                        thumbnail = cw.backdropUrl ?: cw.posterUrl,
                                                        modifier = Modifier.fillMaxSize()
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxSize()
                                                                .background(if (isDark) Neutral.D111827 else Neutral.E2E8F0),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            StyledIcon(
                                                                drawableRes = R.drawable.viaura_video,
                                                                contentDescription = null,
                                                                tint = secondaryText,
                                                                modifier = Modifier.size(26.dp)
                                                            )
                                                        }
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.Center)
                                                            .size(38.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(0x99000000)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (launchingPlayId == cw.id) {
                                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                                        } else {
                                                            StyledIcon(drawableRes = R.drawable.viaura_play_circle, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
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
                                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                                    Text(
                                                        text = cw.title,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = primaryText,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (cw.subtitle.isNotBlank()) {
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            text = cw.subtitle,
                                                            fontSize = 11.5.sp,
                                                            color = secondaryText,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                }
                            }
                        }

                        if (items.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    StyledIcon(drawableRes = R.drawable.viaura_server, contentDescription = null, tint = secondaryText, modifier = Modifier.size(36.dp))
                                    Text("No media items found", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = secondaryText)
                                }
                            }
                        } else {
                            items(items, key = { it.id }) { item ->
                                val posterShape = RoundedCornerShape(18.dp)
                                val aspect = if (item.kind == MediaServerItemKind.AUDIO) 1f else (2f / 3f)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(posterShape)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { selectedItem = item }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(aspect)
                                            .cardSurface {
                                                this.liquidGlassOr(
                                                    posterShape,
                                                    isDark,
                                                    LocalPanelTransparency.current,
                                                    elevation = 3.dp,
                                                    backdropBlur = false
                                                ) {
                                                    this
                                                        .clip(posterShape)
                                                        .background(if (isDark) Neutral.D111827 else Neutral.E2E8F0)
                                                        .border(1.dp, borderColor, posterShape)
                                                }
                                            }
                                            .clip(posterShape)
                                    ) {
                                        LinkThumbnail(
                                            thumbnail = item.posterUrl ?: item.backdropUrl,
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(if (isDark) Neutral.D111827 else Neutral.E2E8F0),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                StyledIcon(
                                                    drawableRes = if (item.kind == MediaServerItemKind.AUDIO) R.drawable.viaura_song else R.drawable.viaura_video,
                                                    contentDescription = null,
                                                    tint = primaryText.copy(alpha = 0.35f),
                                                    modifier = Modifier.size(30.dp)
                                                )
                                            }
                                        }

                                        if (item.resolutionBadge.isNotBlank()) {
                                            Text(
                                                text = item.resolutionBadge,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(7.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color.Black.copy(alpha = 0.62f))
                                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                        if (item.watched) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(7.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.55f))
                                                    .padding(4.dp)
                                            ) {
                                                StyledIcon(
                                                    drawableRes = R.drawable.viaura_check_circle,
                                                    contentDescription = "Watched",
                                                    tint = Color(0xFF22C55E),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else if (item.rating != null && item.rating > 0f) {
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(7.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color.Black.copy(alpha = 0.62f))
                                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                StyledIcon(drawableRes = R.drawable.viaura_star, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(11.dp))
                                                Text("%.1f".format(item.rating), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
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

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = item.title,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 3.dp)
                                    )
                                    Text(
                                        text = item.subtitle.ifBlank {
                                            when (item.kind) {
                                                MediaServerItemKind.SERIES -> "Series"
                                                MediaServerItemKind.AUDIO -> "Audio"
                                                else -> "Movie"
                                            }
                                        },
                                        fontSize = 11.5.sp,
                                        color = secondaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 3.dp)
                                    )
                                }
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

/** Shining Online-Videos-style Skeleton placeholder while server libraries/items load. */
@Composable
private fun MediaServerSkeleton(isDark: Boolean) {
    val surfaceColor = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val shimmer = rememberSkeletonShimmerBrush(isDark)
    val posterShape = RoundedCornerShape(18.dp)

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false,
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .width(150.dp)
                        .height(16.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmer)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    userScrollEnabled = false
                ) {
                    items(3) {
                        Column(
                            modifier = Modifier
                                .width(214.dp)
                                .clip(posterShape)
                                .background(surfaceColor)
                                .border(1.dp, borderColor, posterShape)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(118.dp)
                                    .background(shimmer)
                            )
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(modifier = Modifier.fillMaxWidth(0.8f).height(13.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                                Box(modifier = Modifier.fillMaxWidth(0.5f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                            }
                        }
                    }
                }
            }
        }
        items(6) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .clip(posterShape)
                        .background(surfaceColor)
                        .border(1.dp, borderColor, posterShape)
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(shimmer))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(modifier = Modifier.fillMaxWidth(0.82f).height(13.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                Spacer(modifier = Modifier.height(5.dp))
                Box(modifier = Modifier.fillMaxWidth(0.45f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
            }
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
    val containerBg = glassPanelColor(isDark, LocalPanelTransparency.current)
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

    ViauraGlassBottomSheet(
        isDark = isDark,
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        showDragHandle = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Backdrop Hero (no redundant close X icon)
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
                            StyledIcon(drawableRes = R.drawable.viaura_play_circle, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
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
                                        StyledIcon(drawableRes = R.drawable.viaura_play_circle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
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
