package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.isAppInDarkTheme
import com.example.util.media.MediaPlayback
import com.example.util.media.MediaStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Viaura Liquid Glass Manga / Comic / Manhwa Reader:
 * - Zero duplicate downloads: in-flight request deduplication + 80 MB disk cache + RAM LRU cache.
 * - True fullscreen immersive mode: hides status bar (clock/battery) & nav bar smoothly on scroll down.
 * - Video-player-matched Liquid Glass top bar (folder back, manga/chapter title, 3-dot controls menu),
 *   floating side quick-action pill, floating bottom `< Ch. X / Y >` capsule with auto-advance Play +
 *   `- 10s +` timer stepper, Episodes-style Chapters list sheet, and Comments sheet.
 * - Landscape butterfly-wing 2-page open-book spread with spine gutter shadow & 3D page-turn animation.
 * Documented in: brain/categories/online-music-and-video.md.
 */

private val mangaClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private class PageCache(maxBytes: Int) : LruCache<String, List<Bitmap>>(maxBytes) {
    override fun sizeOf(key: String, value: List<Bitmap>): Int = value.sumOf { it.byteCount }.coerceAtLeast(1)
}

private val pageCache = PageCache((Runtime.getRuntime().maxMemory() / 6L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
private val inflightPages = ConcurrentHashMap<String, Deferred<List<Bitmap>?>>()

private const val SLICE_HEIGHT_PX = 2400
private const val DISK_CACHE_MAX_BYTES = 80L * 1024L * 1024L
private const val PREFS_NAME = "viaura_manga_progress"

private sealed interface PageState {
    object Loading : PageState
    object Failed : PageState
    class Ready(val slices: List<Bitmap>) : PageState
}

private fun diskFileFor(context: Context, url: String): File {
    val dir = File(context.cacheDir, "manga_pages").apply { mkdirs() }
    val digest = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
    return File(dir, "$digest.img")
}

private fun trimDiskCache(context: Context) {
    runCatching {
        val dir = File(context.cacheDir, "manga_pages")
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= DISK_CACHE_MAX_BYTES) break
            total -= f.length()
            f.delete()
        }
    }
}

private fun decodeSlices(bytes: ByteArray, targetWidth: Int): List<Bitmap>? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    return if (bmp.height <= SLICE_HEIGHT_PX * 3 / 2) {
        listOf(bmp)
    } else {
        val out = ArrayList<Bitmap>()
        var y = 0
        while (y < bmp.height) {
            val h = minOf(SLICE_HEIGHT_PX, bmp.height - y)
            out.add(Bitmap.createBitmap(bmp, 0, y, bmp.width, h))
            y += h
        }
        bmp.recycle()
        out
    }
}

private fun fetchPageBytes(context: Context, page: MediaStream): ByteArray? {
    val cached = diskFileFor(context, page.link)
    if (cached.isFile && cached.length() > 128L) {
        cached.setLastModified(System.currentTimeMillis())
        return runCatching { cached.readBytes() }.getOrNull()
    }
    return try {
        val b = Request.Builder().url(page.link)
        if (page.headers.keys.none { it.equals("User-Agent", true) }) b.header("User-Agent", MediaPlayback.STREAM_UA)
        for ((k, v) in page.headers) try { b.header(k, v) } catch (_: Throwable) {}
        mangaClient.newCall(b.build()).execute().use { r ->
            if (r.code in 400..499) return null // don't waste data retrying dead links
            val bytes = if (r.isSuccessful) r.body?.bytes() else null
            if (bytes != null && bytes.size > 128) {
                runCatching {
                    cached.writeBytes(bytes)
                    trimDiskCache(context)
                }
            }
            bytes
        }
    } catch (_: Throwable) {
        null
    }
}

private fun fetchPage(context: Context, page: MediaStream, targetWidth: Int): List<Bitmap>? {
    val bytes = fetchPageBytes(context, page) ?: return null
    return decodeSlices(bytes, targetWidth)
}

/** Deduplicated loader: RAM cache -> Disk cache -> single in-flight network request. */
private suspend fun loadPage(context: Context, page: MediaStream, targetWidth: Int): List<Bitmap>? {
    val cacheKey = "${page.link}|$targetWidth"
    pageCache.get(cacheKey)?.let { return it }
    inflightPages[cacheKey]?.let { return it.await() }
    val deferred = CompletableDeferred<List<Bitmap>?>()
    val existing = inflightPages.putIfAbsent(cacheKey, deferred)
    if (existing != null) return existing.await()
    return try {
        val slices = withContext(Dispatchers.IO) { fetchPage(context, page, targetWidth) }
        if (slices != null) pageCache.put(cacheKey, slices)
        deferred.complete(slices)
        slices
    } catch (t: Throwable) {
        deferred.complete(null)
        null
    } finally {
        inflightPages.remove(cacheKey, deferred)
    }
}

private fun saveMangaProgress(context: Context, title: String, chapterIndex: Int, pageNumber: Int, totalPages: Int) {
    runCatching {
        val key = title.lowercase().trim()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("page_$key", pageNumber)
            .putInt("total_$key", totalPages)
            .putInt("ch_idx_$key", chapterIndex)
            .putLong("time_$key", System.currentTimeMillis())
            .apply()
    }
}

private fun loadSavedPage(context: Context, title: String, maxPages: Int): Int =
    runCatching {
        val key = title.lowercase().trim()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("page_$key", 1)
            .coerceIn(1, maxPages.coerceAtLeast(1))
    }.getOrDefault(1)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaReaderScreen(
    title: String,
    pages: List<MediaStream>,
    onClose: () -> Unit,
    mangaName: String = "",
    chapterIndex: Int = 0,
    totalChapters: Int = 1,
    chapterTitles: List<String> = emptyList(),
    comments: List<String> = emptyList(),
    onSelectChapter: ((Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val isDark = isAppInDarkTheme()
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val glassBg = if (isDark) Color(0xCC0D1420) else Color(0xDCF1F5F9)
    val glassBorder = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val scope = rememberCoroutineScope()

    val config = LocalConfiguration.current
    var forceBookMode by remember { mutableStateOf<Boolean?>(null) }
    val isLandscape = forceBookMode ?: (config.orientation == Configuration.ORIENTATION_LANDSCAPE)
    var rtlMode by remember { mutableStateOf(true) }
    var barsVisible by remember { mutableStateOf(true) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var autoPlayActive by remember { mutableStateOf(false) }
    var autoIntervalSec by remember { mutableIntStateOf(10) }
    var zoomResetToken by remember { mutableIntStateOf(0) }

    val displayManga = mangaName.ifBlank { title.substringBefore(" · ").trim() }
    val displayChapter = if (mangaName.isNotBlank()) title.substringAfter(" · ", title).trim() else title

    // Allow both portrait scrolling & landscape open-book spread freely; restore previous orientation on exit.
    DisposableEffect(Unit) {
        val prev = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        onDispose {
            if (activity != null && prev != null) activity.requestedOrientation = prev
        }
    }

    val initialPageIndex = remember(title, pages.size) {
        (loadSavedPage(context, title, pages.size) - 1).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    }
    var currentPageOneBased by remember(title, pages.size) { mutableIntStateOf(initialPageIndex + 1) }

    val widthPx = context.resources.displayMetrics.widthPixels.coerceAtLeast(720)
    val fetchWidth = if (isLandscape) (widthPx / 2).coerceAtLeast(520) else widthPx

    // Gentle sequential prefetch (only next 2 pages, deduplicated, zero parallel burst!)
    LaunchedEffect(currentPageOneBased, pages, fetchWidth) {
        saveMangaProgress(context, title, chapterIndex, currentPageOneBased, pages.size)
        for (i in currentPageOneBased until minOf(currentPageOneBased + 2, pages.size)) {
            loadPage(context, pages[i], fetchWidth)
        }
    }

    val showChrome = barsVisible && !isFullscreen

    FullScreenGlassDialog(
        onDismissRequest = onClose,
        isLightStatusBars = !isDark,
        isLightNavBars = !isDark
    ) {
        val dialogView = LocalView.current
        // True fullscreen: hide/show BOTH phone status bar (clock/battery) AND nav bar when scrolling/fullscreen!
        LaunchedEffect(showChrome, dialogView) {
            runCatching {
                val win = (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
                    ?: activity?.window ?: return@runCatching
                val ctrl = WindowCompat.getInsetsController(win, win.decorView)
                ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (showChrome) ctrl.show(WindowInsetsCompat.Type.systemBars())
                else ctrl.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        DisposableEffect(dialogView) {
            onDispose {
                runCatching {
                    activity?.window?.let { win ->
                        WindowCompat.getInsetsController(win, win.decorView).show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }
        }

        BackHandler {
            when {
                showChaptersSheet -> showChaptersSheet = false
                showCommentsSheet -> showCommentsSheet = false
                showMenu -> showMenu = false
                isFullscreen -> { isFullscreen = false; barsVisible = true }
                else -> onClose()
            }
        }

        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            if (!isLandscape) {
                // ==================== PORTRAIT: Seamless edge-to-edge vertical scroll ====================
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPageIndex)
                var scale by remember(zoomResetToken) { mutableFloatStateOf(1f) }
                var offX by remember(zoomResetToken) { mutableFloatStateOf(0f) }

                val visiblePage by remember { derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceIn(1, pages.size.coerceAtLeast(1)) } }
                LaunchedEffect(visiblePage) { currentPageOneBased = visiblePage }

                // Scroll down -> hide top, bottom, side bars AND phone status bar/clock; scroll up -> show back!
                LaunchedEffect(listState) {
                    var prevIdx = listState.firstVisibleItemIndex
                    var prevOff = listState.firstVisibleItemScrollOffset
                    snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                        .collect { (idx, off) ->
                            val delta = if (idx != prevIdx) (idx - prevIdx) * 1000 else (off - prevOff)
                            if (delta > 36 && off > 16) {
                                barsVisible = false
                                showMenu = false
                            } else if (delta < -30) {
                                barsVisible = true
                                isFullscreen = false
                            }
                            prevIdx = idx
                            prevOff = off
                        }
                }

                // Auto-advance / auto-scroll timer when Play is ON
                LaunchedEffect(autoPlayActive, autoIntervalSec, currentPageOneBased, pages.size) {
                    if (!autoPlayActive) return@LaunchedEffect
                    delay(autoIntervalSec.coerceIn(3, 60) * 1000L)
                    if (currentPageOneBased < pages.size) {
                        listState.animateScrollToItem(currentPageOneBased)
                    } else if (onSelectChapter != null && chapterIndex + 1 < totalChapters) {
                        autoPlayActive = false
                        onSelectChapter(chapterIndex + 1)
                    } else {
                        autoPlayActive = false
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val ev = awaitPointerEvent()
                                    if (ev.changes.size >= 2) {
                                        scale = (scale * ev.calculateZoom()).coerceIn(1f, 4f)
                                        val limit = size.width * (scale - 1f) / 2f
                                        offX = (offX + ev.calculatePan().x).coerceIn(-limit, limit)
                                        ev.changes.forEach { it.consume() }
                                    }
                                } while (ev.changes.any { it.pressed })
                            }
                        }
                        .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offX }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    showMenu = false
                                    if (isFullscreen) { isFullscreen = false; barsVisible = true }
                                    else barsVisible = !barsVisible
                                },
                                onDoubleTap = {
                                    if (scale > 1.2f) { scale = 1f; offX = 0f } else scale = 2.2f
                                }
                            )
                        }
                ) {
                    itemsIndexed(pages, key = { i, p -> "$i|${p.link}" }) { _, page ->
                        MangaPageItem(context = context, page = page, widthPx = fetchWidth, fillWidth = true)
                    }
                    item(key = "manga_end_footer") {
                        MangaChapterFooter(
                            chapterIndex = chapterIndex,
                            totalChapters = totalChapters,
                            pageCount = pages.size,
                            onSelectChapter = onSelectChapter,
                            onClose = onClose
                        )
                    }
                }
            } else {
                // ==================== LANDSCAPE: Butterfly-wing open-book 2-page spread ====================
                val spreads = remember(pages) { pages.chunked(2) }
                val initialSpread = (initialPageIndex / 2).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                val pagerState = rememberPagerState(initialPage = initialSpread, pageCount = { spreads.size.coerceAtLeast(1) })
                val density = LocalDensity.current.density

                LaunchedEffect(pagerState.currentPage) {
                    currentPageOneBased = ((pagerState.currentPage * 2) + 1).coerceIn(1, pages.size.coerceAtLeast(1))
                }

                // Auto-turn spreads when Play is ON
                LaunchedEffect(autoPlayActive, autoIntervalSec, pagerState.currentPage, spreads.size) {
                    if (!autoPlayActive) return@LaunchedEffect
                    delay(autoIntervalSec.coerceIn(3, 60) * 1000L)
                    if (pagerState.currentPage + 1 < spreads.size) {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    } else if (onSelectChapter != null && chapterIndex + 1 < totalChapters) {
                        autoPlayActive = false
                        onSelectChapter(chapterIndex + 1)
                    } else {
                        autoPlayActive = false
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(state = pagerState, reverseLayout = rtlMode, modifier = Modifier.fillMaxSize()) { spreadIdx ->
                        val pair = spreads.getOrNull(spreadIdx).orEmpty()
                        val pageOffset = (pagerState.currentPage - spreadIdx) + pagerState.currentPageOffsetFraction
                        val leftStream = if (rtlMode) pair.getOrNull(1) else pair.getOrNull(0)
                        val rightStream = if (rtlMode) pair.getOrNull(0) else pair.getOrNull(1)

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    cameraDistance = 16f * density
                                    val clamped = pageOffset.coerceIn(-1f, 1f)
                                    rotationY = clamped * (if (rtlMode) 26f else -26f)
                                    val sf = 1f - abs(clamped) * 0.05f
                                    scaleX = sf; scaleY = sf
                                    alpha = (1f - abs(clamped) * 0.2f).coerceIn(0.65f, 1f)
                                }
                                .background(Color(0xFF0A0D12))
                        ) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                                    if (leftStream != null) MangaPageItem(context, leftStream, fetchWidth, fillWidth = false)
                                    Box(
                                        modifier = Modifier.align(Alignment.CenterEnd).width(28.dp).fillMaxHeight()
                                            .background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(0.28f), Color.Black.copy(0.60f))))
                                    )
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                                    if (rightStream != null) MangaPageItem(context, rightStream, fetchWidth, fillWidth = false)
                                    Box(
                                        modifier = Modifier.align(Alignment.CenterStart).width(28.dp).fillMaxHeight()
                                            .background(Brush.horizontalGradient(listOf(Color.Black.copy(0.60f), Color.Black.copy(0.28f), Color.Transparent)))
                                    )
                                }
                            }
                            Box(modifier = Modifier.align(Alignment.Center).width(1.2.dp).fillMaxHeight().background(Color.Black.copy(0.75f)))
                        }
                    }
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(Modifier.weight(0.24f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) {
                            val next = if (rtlMode) pagerState.currentPage + 1 else pagerState.currentPage - 1
                            if (next in spreads.indices) scope.launch { pagerState.animateScrollToPage(next) }
                        })
                        Box(Modifier.weight(0.52f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) {
                            showMenu = false
                            if (isFullscreen) { isFullscreen = false; barsVisible = true } else barsVisible = !barsVisible
                        })
                        Box(Modifier.weight(0.24f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) {
                            val next = if (rtlMode) pagerState.currentPage - 1 else pagerState.currentPage + 1
                            if (next in spreads.indices) scope.launch { pagerState.animateScrollToPage(next) }
                        })
                    }
                }
            }

            // ==================== TOP BAR (Viaura Header style: folder back + Manga/Chapter + 3-dot) ====================
            AnimatedVisibility(
                visible = showChrome,
                enter = slideInVertically(initialOffsetY = { -it }, animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(CircleShape)
                        .background(glassBg)
                        .border(0.8.dp, glassBorder, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape)
                            .background(if (isDark) Color.White.copy(0.08f) else Color.Black.copy(0.06f))
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(R.drawable.viaura_arrow_left_solid, "Back", tint = primaryText, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(displayManga, color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(displayChapter, color = secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape)
                            .background(if (showMenu) AccentSkyBlue.copy(0.20f) else if (isDark) Color.White.copy(0.08f) else Color.Black.copy(0.06f))
                            .clickable { showMenu = !showMenu },
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(R.drawable.viaura_menu_dots, "Controls", tint = if (showMenu) AccentSkyBlue else primaryText, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // ==================== SLIDE-DOWN 3-DOT CONTROLS PANEL ====================
            AnimatedVisibility(
                visible = showChrome && showMenu,
                enter = slideInVertically(initialOffsetY = { -it / 2 }, animationSpec = tween(220)) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { -it / 2 }, animationSpec = tween(180)) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 62.dp, end = 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .width(210.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(glassBg)
                        .border(0.8.dp, glassBorder, RoundedCornerShape(22.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MangaMenuRow(R.drawable.viaura_fullscreen, if (isFullscreen) "Exit Fullscreen" else "Fullscreen", primaryText) {
                        showMenu = false; isFullscreen = true; barsVisible = false
                    }
                    MangaMenuRow(R.drawable.viaura_book_open, if (isLandscape) "Portrait Scroll" else "Book Spread", if (isLandscape) AccentSkyBlue else primaryText) {
                        showMenu = false
                        val next = !isLandscape
                        forceBookMode = next
                        activity?.requestedOrientation = if (next) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    MangaMenuRow(R.drawable.viaura_list, "Chapters (${totalChapters})", primaryText) {
                        showMenu = false; showChaptersSheet = true
                    }
                    MangaMenuRow(R.drawable.viaura_manga_comment, "Comments", primaryText) {
                        showMenu = false; showCommentsSheet = true
                    }
                    if (isLandscape) {
                        MangaMenuRow(R.drawable.viaura_manga_chapter, if (rtlMode) "Order: Manga (R→L)" else "Order: Comic (L→R)", AccentSkyBlue) {
                            rtlMode = !rtlMode
                        }
                    } else {
                        MangaMenuRow(R.drawable.viaura_refresh, "Reset Zoom", primaryText) {
                            zoomResetToken++; showMenu = false
                        }
                    }
                }
            }

            // ==================== FLOATING RIGHT QUICK-ACTION PILL (Liquid Glass) ====================
            AnimatedVisibility(
                visible = showChrome && !showMenu,
                enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(220)) + fadeIn(tween(180)),
                exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(200)) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(glassBg)
                        .border(0.8.dp, glassBorder, CircleShape)
                        .padding(vertical = 6.dp, horizontal = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MangaRailBtn(R.drawable.viaura_book_open, "Book Mode", if (isLandscape) AccentSkyBlue else primaryText) {
                        val next = !isLandscape
                        forceBookMode = next
                        activity?.requestedOrientation = if (next) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    MangaRailBtn(R.drawable.viaura_list, "Chapters", primaryText) { showChaptersSheet = true }
                    MangaRailBtn(R.drawable.viaura_manga_comment, "Comments", primaryText) { showCommentsSheet = true }
                    MangaRailBtn(
                        if (autoPlayActive) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid,
                        "Auto Play",
                        if (autoPlayActive) AccentSkyBlue else primaryText
                    ) { autoPlayActive = !autoPlayActive }
                    MangaRailBtn(R.drawable.viaura_fullscreen, "Fullscreen", primaryText) { isFullscreen = true; barsVisible = false }
                }
            }

            // ==================== FLOATING BOTTOM PILL BAR (Video-Player Episode Style: < Ch. X/Y > + Auto timer) ====================
            AnimatedVisibility(
                visible = showChrome,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Auto-scroll / Auto-next timer stepper (visible while Play is ON)
                    AnimatedVisibility(visible = autoPlayActive) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(glassBg)
                                .border(0.8.dp, AccentSkyBlue.copy(0.45f), CircleShape)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(primaryText.copy(0.10f))
                                    .clickable { autoIntervalSec = (autoIntervalSec - 2).coerceAtLeast(3) },
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Rounded.Remove, "Slower", tint = primaryText, modifier = Modifier.size(16.dp)) }
                            Text("${autoIntervalSec}s auto", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlue)
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(primaryText.copy(0.10f))
                                    .clickable { autoIntervalSec = (autoIntervalSec + 2).coerceAtMost(60) },
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Rounded.Add, "Faster", tint = primaryText, modifier = Modifier.size(16.dp)) }
                        }
                    }

                    // Main floating `< Ch. X / Y >` capsule matching Video Player & Screenshot 6!
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(glassBg)
                            .border(0.8.dp, glassBorder, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val hasPrev = onSelectChapter != null && chapterIndex > 0
                        val hasNext = onSelectChapter != null && chapterIndex + 1 < totalChapters
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape)
                                .background(if (hasPrev) primaryText.copy(0.08f) else Color.Transparent)
                                .clickable(enabled = hasPrev) { onSelectChapter?.invoke(chapterIndex - 1) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, "Prev chapter", tint = if (hasPrev) primaryText else secondaryText.copy(0.35f), modifier = Modifier.size(20.dp))
                        }

                        Column(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showChaptersSheet = true }
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Ch. ${chapterIndex + 1} / $totalChapters",
                                color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Page $currentPageOneBased / ${pages.size}",
                                color = AccentSkyBlue, fontSize = 10.sp, fontWeight = FontWeight.SemiBold
                            )
                        }

                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape)
                                .background(if (hasNext) primaryText.copy(0.08f) else Color.Transparent)
                                .clickable(enabled = hasNext) { onSelectChapter?.invoke(chapterIndex + 1) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.SkipNext, "Next chapter", tint = if (hasNext) primaryText else secondaryText.copy(0.35f), modifier = Modifier.size(20.dp))
                        }

                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape)
                                .background(if (autoPlayActive) AccentGradient else Brush.linearGradient(listOf(primaryText.copy(0.10f), primaryText.copy(0.10f))))
                                .clickable { autoPlayActive = !autoPlayActive },
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                if (autoPlayActive) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid,
                                "Auto play",
                                tint = if (autoPlayActive) Color.White else primaryText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // ==================== CHAPTERS LIST BOTTOM SHEET (Video Player Episode Sheet style) ====================
            AnimatedVisibility(visible = showChaptersSheet, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(0.45f))
                        .clickable(remember { MutableInteractionSource() }, null) { showChaptersSheet = false },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = (config.screenHeightDp * 0.62f).dp)
                            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .background(glassBg)
                            .border(0.8.dp, glassBorder, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .clickable(remember { MutableInteractionSource() }, null) {}
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Text("Chapters ($totalChapters)", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        Spacer(Modifier.height(10.dp))
                        val list = if (chapterTitles.isNotEmpty()) chapterTitles else (1..totalChapters).map { "Chapter $it" }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                            itemsIndexed(list) { idx, label ->
                                val active = idx == chapterIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (active) AccentSkyBlue.copy(0.16f) else primaryText.copy(0.06f))
                                        .border(0.8.dp, if (active) AccentSkyBlue.copy(0.55f) else Color.Transparent, RoundedCornerShape(14.dp))
                                        .clickable {
                                            showChaptersSheet = false
                                            if (!active) onSelectChapter?.invoke(idx)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StyledIcon(R.drawable.viaura_manga_chapter, null, tint = if (active) AccentSkyBlue else secondaryText, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(label, fontSize = 13.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, color = if (active) AccentSkyBlue else primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    if (active) Text("Reading", fontSize = 11.sp, color = AccentSkyBlue, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // ==================== COMMENTS BOTTOM SHEET ====================
            AnimatedVisibility(visible = showCommentsSheet, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(0.45f))
                        .clickable(remember { MutableInteractionSource() }, null) { showCommentsSheet = false },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = (config.screenHeightDp * 0.55f).dp)
                            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .background(glassBg)
                            .border(0.8.dp, glassBorder, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .clickable(remember { MutableInteractionSource() }, null) {}
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Text("Comments (${comments.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        Spacer(Modifier.height(10.dp))
                        if (comments.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                                Text("This provider does not include chapter comments.", color = secondaryText, fontSize = 13.sp)
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                                itemsIndexed(comments) { _, c ->
                                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(primaryText.copy(0.06f)).padding(12.dp)) {
                                        Text(c, color = primaryText, fontSize = 13.sp)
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

@Composable
private fun MangaMenuRow(iconRes: Int, label: String, tint: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyledIcon(iconRes, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MangaRailBtn(iconRes: Int, label: String, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        StyledIcon(iconRes, label, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun MangaPageItem(context: Context, page: MediaStream, widthPx: Int, fillWidth: Boolean) {
    var attempt by remember(page.link) { mutableIntStateOf(0) }
    val state by produceState<PageState>(PageState.Loading, page.link, attempt) {
        value = PageState.Loading
        val slices = loadPage(context, page, widthPx)
        value = if (slices != null) PageState.Ready(slices) else PageState.Failed
    }
    when (val st = state) {
        is PageState.Ready -> {
            if (fillWidth) {
                Column(Modifier.fillMaxWidth()) {
                    st.slices.forEach { slice ->
                        Image(bitmap = slice.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    }
                }
            } else {
                val bmp = st.slices.firstOrNull()
                if (bmp != null) Image(bitmap = bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
        PageState.Failed -> Box(Modifier.fillMaxWidth().height(260.dp).clickable { attempt++ }, contentAlignment = Alignment.Center) {
            Text("Could not load page. Tap to retry.", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        }
        PageState.Loading -> Box(Modifier.fillMaxWidth().height(if (fillWidth) 380.dp else 260.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccentSkyBlue, strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun MangaChapterFooter(
    chapterIndex: Int,
    totalChapters: Int,
    pageCount: Int,
    onSelectChapter: ((Int) -> Unit)?,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Finished · $pageCount pages", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onSelectChapter != null && chapterIndex + 1 < totalChapters) {
                Box(
                    modifier = Modifier.clip(CircleShape).background(AccentGradient).clickable { onSelectChapter(chapterIndex + 1) }.padding(horizontal = 20.dp, vertical = 10.dp)
                ) { Text("Next Chapter →", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp) }
            }
            Box(
                modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(onClick = onClose).padding(horizontal = 18.dp, vertical = 10.dp)
            ) { Text("Back to Chapters", color = Color.White, fontSize = 13.5.sp) }
        }
    }
}
