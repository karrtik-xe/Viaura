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
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Full-featured Manga / Comic reader inside Viaura Providers:
 * - Portrait mode: smooth vertical scrolling with tall webtoon strip slicing, pinch/double-tap zoom,
 *   auto-hiding Liquid Glass top bar & bottom progress bar on scroll down (reappear on scroll up / tap).
 * - Landscape mode: open-book 2-page spread ("butterfly wings") with soft center spine/gutter shadow,
 *   3D page-turn swipe animation, RTL/LTR toggle, and tap edges for prev/next spread.
 * - Remembers chapter & page progress locally.
 * Documented in: brain/categories/online-music-and-video.md.
 */

private val mangaClient: OkHttpClient by lazy {
    OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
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

private const val SLICE_HEIGHT_PX = 2400
private const val PREFS_NAME = "viaura_manga_progress"

private sealed interface PageState {
    object Loading : PageState
    object Failed : PageState
    class Ready(val slices: List<Bitmap>) : PageState
}

private fun fetchPage(page: MediaStream, targetWidth: Int): List<Bitmap>? {
    return try {
        val b = Request.Builder().url(page.link)
        if (page.headers.keys.none { it.equals("User-Agent", true) }) b.header("User-Agent", MediaPlayback.STREAM_UA)
        for ((k, v) in page.headers) try { b.header(k, v) } catch (_: Throwable) {}
        mangaClient.newCall(b.build()).execute().use { r ->
            val bytes = if (r.isSuccessful) r.body?.bytes() else null
            if (bytes == null) null
            else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                if (bmp == null) null
                else if (bmp.height <= SLICE_HEIGHT_PX * 3 / 2) listOf(bmp)
                else {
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
        }
    } catch (_: Throwable) {
        null
    }
}

private suspend fun loadPage(page: MediaStream, targetWidth: Int): List<Bitmap>? {
    pageCache.get(page.link)?.let { return it }
    repeat(3) { attempt ->
        val slices = withContext(Dispatchers.IO) { fetchPage(page, targetWidth) }
        if (slices != null) {
            pageCache.put(page.link, slices)
            return slices
        }
        delay(700L * (attempt + 1))
    }
    return null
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
    chapterIndex: Int = 0,
    totalChapters: Int = 1,
    onSelectChapter: ((Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val isDark = isAppInDarkTheme()
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val barBg = if (isDark) Color(0xD90B1220) else Color(0xE8F1F5F9)
    val barBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    val scope = rememberCoroutineScope()

    val config = LocalConfiguration.current
    var forceBookMode by remember { mutableStateOf<Boolean?>(null) }
    val isLandscape = forceBookMode ?: (config.orientation == Configuration.ORIENTATION_LANDSCAPE)
    var rtlMode by remember { mutableStateOf(true) }
    var barsVisible by remember { mutableStateOf(true) }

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
    val fetchWidth = if (isLandscape) (widthPx / 2).coerceAtLeast(540) else widthPx

    // Pre-fetch upcoming pages so scrolling & page turns stay instant.
    LaunchedEffect(currentPageOneBased, pages, fetchWidth) {
        for (i in currentPageOneBased until minOf(currentPageOneBased + 4, pages.size)) {
            val p = pages[i]
            if (pageCache.get(p.link) == null) launch { loadPage(p, fetchWidth) }
        }
        saveMangaProgress(context, title, chapterIndex, currentPageOneBased, pages.size)
    }

    FullScreenGlassDialog(
        onDismissRequest = onClose,
        isLightStatusBars = !isDark,
        isLightNavBars = !isDark
    ) {
        BackHandler(onBack = onClose)

        Box(modifier = Modifier.fillMaxSize().background(if (isLandscape) Color(0xFF0A0E14) else Color.Black)) {
            if (!isLandscape) {
                // ==================== PORTRAIT: Smooth vertical scrolling ====================
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPageIndex)
                var scale by remember { mutableFloatStateOf(1f) }
                var offX by remember { mutableFloatStateOf(0f) }

                val visiblePage by remember { derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceIn(1, pages.size.coerceAtLeast(1)) } }
                LaunchedEffect(visiblePage) { currentPageOneBased = visiblePage }

                // Auto-hide top & bottom bars when scrolling down; reappear smoothly when scrolling up!
                LaunchedEffect(listState) {
                    var prevIdx = listState.firstVisibleItemIndex
                    var prevOff = listState.firstVisibleItemScrollOffset
                    snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                        .collect { (idx, off) ->
                            val delta = if (idx != prevIdx) (idx - prevIdx) * 1000 else (off - prevOff)
                            if (delta > 32 && idx >= 0 && off > 12) barsVisible = false
                            else if (delta < -28) barsVisible = true
                            prevIdx = idx
                            prevOff = off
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
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offX
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { barsVisible = !barsVisible },
                                onDoubleTap = {
                                    if (scale > 1.2f) { scale = 1f; offX = 0f } else scale = 2.2f
                                }
                            )
                        }
                ) {
                    itemsIndexed(pages, key = { i, p -> "$i|${p.link}" }) { _, page ->
                        MangaPageItem(page = page, widthPx = fetchWidth, fillWidth = true)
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
                // ==================== LANDSCAPE: Open-book butterfly 2-page spread ====================
                val spreads = remember(pages) { pages.chunked(2) }
                val initialSpread = (initialPageIndex / 2).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                val pagerState = rememberPagerState(initialPage = initialSpread, pageCount = { spreads.size.coerceAtLeast(1) })
                val density = LocalDensity.current.density

                LaunchedEffect(pagerState.currentPage) {
                    currentPageOneBased = ((pagerState.currentPage * 2) + 1).coerceIn(1, pages.size.coerceAtLeast(1))
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        reverseLayout = rtlMode,
                        modifier = Modifier.fillMaxSize()
                    ) { spreadIdx ->
                        val pair = spreads.getOrNull(spreadIdx).orEmpty()
                        val pageOffset = (pagerState.currentPage - spreadIdx) + pagerState.currentPageOffsetFraction
                        val leftStream = if (rtlMode) pair.getOrNull(1) else pair.getOrNull(0)
                        val rightStream = if (rtlMode) pair.getOrNull(0) else pair.getOrNull(1)

                        // Subtle butterfly-wing open-book 3D page turn animation
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    cameraDistance = 16f * density
                                    val clamped = pageOffset.coerceIn(-1f, 1f)
                                    rotationY = clamped * (if (rtlMode) 26f else -26f)
                                    val scaleFactor = 1f - abs(clamped) * 0.06f
                                    scaleX = scaleFactor
                                    scaleY = scaleFactor
                                    alpha = (1f - abs(clamped) * 0.25f).coerceIn(0.6f, 1f)
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF141820))
                        ) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                // Left wing
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    if (leftStream != null) {
                                        MangaPageItem(page = leftStream, widthPx = fetchWidth, fillWidth = false)
                                    }
                                    // Inner spine curvature shadow on right edge of left page
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .width(26.dp)
                                            .fillMaxHeight()
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.26f), Color.Black.copy(alpha = 0.56f))
                                                )
                                            )
                                    )
                                }
                                // Right wing (sits flush against left wing — seamless open-book gutter!)
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (rightStream != null) {
                                        MangaPageItem(page = rightStream, widthPx = fetchWidth, fillWidth = false)
                                    }
                                    // Inner spine curvature shadow on left edge of right page
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .width(26.dp)
                                            .fillMaxHeight()
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color.Black.copy(alpha = 0.56f), Color.Black.copy(alpha = 0.26f), Color.Transparent)
                                                )
                                            )
                                    )
                                }
                            }
                            // Center book-fold seam highlight for authentic open-book feel
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .width(1.5.dp)
                                    .fillMaxHeight()
                                    .background(Color.Black.copy(alpha = 0.72f))
                            )
                        }
                    }

                    // Tap zones: left/right turn spread smoothly, center toggles bars
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier.weight(0.24f).fillMaxHeight().clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null
                            ) {
                                val next = if (rtlMode) pagerState.currentPage + 1 else pagerState.currentPage - 1
                                if (next in spreads.indices) scope.launch { pagerState.animateScrollToPage(next) }
                            }
                        )
                        Box(
                            modifier = Modifier.weight(0.52f).fillMaxHeight().clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null
                            ) { barsVisible = !barsVisible }
                        )
                        Box(
                            modifier = Modifier.weight(0.24f).fillMaxHeight().clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null
                            ) {
                                val next = if (rtlMode) pagerState.currentPage - 1 else pagerState.currentPage + 1
                                if (next in spreads.indices) scope.launch { pagerState.animateScrollToPage(next) }
                            }
                        )
                    }
                }
            }

            // ==================== TOP BAR (Liquid Glass, slides up & hides on scroll down) ====================
            AnimatedVisibility(
                visible = barsVisible,
                enter = slideInVertically(initialOffsetY = { -it }, animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(barBg)
                        .border(0.7.dp, barBorder)
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(R.drawable.viaura_arrow_left_solid, "Back", tint = primaryText, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            title, color = primaryText, fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        val sub = buildString {
                            append("Page $currentPageOneBased / ${pages.size}")
                            if (totalChapters > 1) append(" · Ch ${chapterIndex + 1} / $totalChapters")
                        }
                        Text(sub, color = secondaryText, fontSize = 11.sp, maxLines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                    // Quick Rotate / Book Spread Toggle
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (isLandscape) AccentSkyBlue.copy(alpha = 0.18f) else if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
                            .clickable {
                                val next = !isLandscape
                                forceBookMode = next
                                activity?.requestedOrientation = if (next) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                            R.drawable.viaura_smartphone_rotate_orientation,
                            if (isLandscape) "Portrait scroll" else "Book landscape",
                            tint = if (isLandscape) AccentSkyBlue else primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // ==================== BOTTOM BAR (Liquid Glass progress + chapter read status) ====================
            AnimatedVisibility(
                visible = barsVisible,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                val pagePct = if (pages.isNotEmpty()) (currentPageOneBased.toFloat() / pages.size.toFloat()).coerceIn(0f, 1f) else 0f
                val chPct = if (totalChapters > 0) ((chapterIndex + 1).toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f) else 1f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(barBg)
                        .border(0.7.dp, barBorder)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            if (totalChapters > 1) "Chapter ${chapterIndex + 1} / $totalChapters read (${(chPct * 100).toInt()}%)"
                            else "Reading progress: ${(pagePct * 100).toInt()}%",
                            color = primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Page $currentPageOneBased/${pages.size}",
                            color = AccentSkyBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    // Smooth gradient progress bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(pagePct)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(AccentGradient)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onSelectChapter != null && totalChapters > 1) {
                            val hasPrev = chapterIndex > 0
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
                                    .clickable(enabled = hasPrev) { onSelectChapter(chapterIndex - 1) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("← Prev Ch", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (hasPrev) primaryText else secondaryText.copy(alpha = 0.45f))
                            }
                        } else Spacer(Modifier.width(1.dp))

                        if (isLandscape) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(AccentSkyBlue.copy(alpha = 0.16f))
                                    .clickable { rtlMode = !rtlMode }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(if (rtlMode) "Manga (R→L)" else "Comic (L→R)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentSkyBlue)
                            }
                        }

                        if (onSelectChapter != null && totalChapters > 1) {
                            val hasNext = chapterIndex + 1 < totalChapters
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (hasNext) AccentGradient else androidx.compose.ui.graphics.SolidColor(Color.Gray.copy(alpha = 0.25f)))
                                    .clickable(enabled = hasNext) { onSelectChapter(chapterIndex + 1) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Next Ch →", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (hasNext) Color.White else secondaryText.copy(alpha = 0.5f))
                            }
                        } else Spacer(Modifier.width(1.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaPageItem(page: MediaStream, widthPx: Int, fillWidth: Boolean) {
    var attempt by remember(page.link) { mutableIntStateOf(0) }
    val state by produceState<PageState>(PageState.Loading, page.link, attempt) {
        value = PageState.Loading
        val slices = loadPage(page, widthPx)
        value = if (slices != null) PageState.Ready(slices) else PageState.Failed
    }
    when (val st = state) {
        is PageState.Ready -> {
            if (fillWidth) {
                Column(Modifier.fillMaxWidth()) {
                    st.slices.forEach { slice ->
                        Image(
                            bitmap = slice.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.FillWidth
                        )
                    }
                }
            } else {
                // Book spread mode: fit full page cleanly inside its wing without cropping
                val bmp = st.slices.firstOrNull()
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
        PageState.Failed -> Box(
            Modifier.fillMaxWidth().height(260.dp).clickable { attempt++ },
            contentAlignment = Alignment.Center
        ) {
            Text("Could not load page. Tap to retry.", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        }
        PageState.Loading -> Box(
            Modifier.fillMaxWidth().height(if (fillWidth) 420.dp else 280.dp),
            contentAlignment = Alignment.Center
        ) {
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 28.dp)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Finished · $pageCount pages", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onSelectChapter != null && chapterIndex + 1 < totalChapters) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AccentGradient)
                        .clickable { onSelectChapter(chapterIndex + 1) }
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text("Next Chapter →", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("Back to Chapters", color = Color.White, fontSize = 13.5.sp)
            }
        }
    }
}
