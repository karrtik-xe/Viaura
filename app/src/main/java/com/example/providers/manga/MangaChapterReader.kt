package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.MangaBubble
import com.example.ai.MangaPageTranslator
import com.example.ui.screens.LocalGlassBlurTransparency
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.isAppInDarkTheme
import com.example.util.media.MediaStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Viaura manga / comic / manhwa reader (screen, gestures, paging, auto play, immersive mode).
 * Controls use the video player's glass (MangaReaderControls.kt, MangaReaderSheets.kt).
 * Feature: Manga reader. Entry point: MediaDetailPage.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private enum class MangaPanel { NONE, SETTINGS, CHAPTERS, COMMENTS, INFO }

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
    onSelectChapter: ((Int) -> Unit)? = null,
    info: MangaBookInfo = MangaBookInfo()
) {
    val isDark = isAppInDarkTheme()
    FullScreenGlassDialog(onDismissRequest = onClose, isLightStatusBars = !isDark, isLightNavBars = !isDark) {
        MangaReaderContent(title, pages, onClose, mangaName, chapterIndex, totalChapters, chapterTitles, comments, onSelectChapter, info)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MangaReaderContent(
    title: String,
    pages: List<MediaStream>,
    onClose: () -> Unit,
    mangaName: String,
    chapterIndex: Int,
    totalChapters: Int,
    chapterTitles: List<String>,
    comments: List<String>,
    onSelectChapter: ((Int) -> Unit)?,
    info: MangaBookInfo
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val window = LocalGlassDialogWindow.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val transparency = LocalPanelTransparency.current

    var settings by remember { mutableStateOf(loadMangaSettings(context)) }
    fun update(s: MangaReaderSettings) {
        settings = s
        saveMangaSettings(context, s)
    }
    val spreadActive = landscape && settings.landscapeSpread
    val paged = settings.direction != MangaDirection.VERTICAL || spreadActive
    val doublePage = paged && (settings.doublePage || spreadActive)
    // a vertical reader turned to landscape keeps the manga order (right to left), as before
    val rtl = settings.direction != MangaDirection.LTR

    var controlsVisible by remember { mutableStateOf(true) }
    var fullscreen by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(MangaPanel.NONE) }
    var playing by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var touching by remember { mutableStateOf(false) }
    var pendingChapter by remember { mutableStateOf<Int?>(null) }
    var directionBeforeBook by remember { mutableStateOf<MangaDirection?>(null) }

    fun resetZoom() { scale = 1f; offset = Offset.Zero }
    fun setControls(visible: Boolean) {
        controlsVisible = visible
        if (visible) fullscreen = false
    }

    // ---- chapters: the reading order can be the reverse of the list order ----
    val descending = remember(chapterTitles) { mangaChaptersDescending(chapterTitles) }
    val step = if (descending) -1 else 1
    val chapterNumber = if (descending) totalChapters - chapterIndex else chapterIndex + 1
    fun hasChapter(i: Int) = onSelectChapter != null && i in 0 until totalChapters
    fun openChapter(i: Int) {
        if (hasChapter(i) && pendingChapter == null) {
            playing = false
            pendingChapter = i
            onSelectChapter?.invoke(i)
        }
    }
    LaunchedEffect(title, pages) { pendingChapter = null; resetZoom() }
    LaunchedEffect(pendingChapter) {
        if (pendingChapter != null) { delay(30_000L); pendingChapter = null }
    }
    val nextChapter: (() -> Unit)? = if (hasChapter(chapterIndex + step)) ({ openChapter(chapterIndex + step) }) else null
    fun finishChapter() {
        playing = false
        nextChapter?.invoke()
    }

    // ---- page position, shared by both layouts ----
    var currentPage by remember(title, pages.size) { mutableIntStateOf(loadSavedMangaPage(context, title, pages.size)) }
    var seekRequest by remember(title, pages.size) { mutableStateOf<Int?>(null) }
    var turnRequest by remember { mutableIntStateOf(0) }
    var turnDelta by remember { mutableIntStateOf(1) }
    fun turn(delta: Int) { turnDelta = delta; turnRequest++ }

    // Ambience background follows the scroll / swipe position (in list items or spreads of [ambienceStride] pages)
    val ambiencePosition = remember(title, pages.size) { mutableFloatStateOf((currentPage - 1).toFloat()) }
    var ambienceStride by remember { mutableIntStateOf(1) }
    val chat = remember { MangaChapterChat(scope) }

    // ---- AI manga translation (persistent disk cache, low bandwidth, sequential chapter queue) ----
    val aiSettings = remember(title) { AiFeaturesSettingsStore.load(context) }
    val translatedBubbles = remember(title, pages) { mutableStateMapOf<String, List<MangaBubble>>() }
    var showTranslation by remember(title, pages) { mutableStateOf(false) }
    var isTranslating by remember(title, pages) { mutableStateOf(false) }
    var translatedDone by remember(title, pages) { mutableIntStateOf(0) }
    var translateJob by remember(title, pages) { mutableStateOf<Job?>(null) }

    DisposableEffect(title, pages) {
        onDispose { translateJob?.cancel() }
    }
    LaunchedEffect(pages, aiSettings.mangaTranslateEnabled, aiSettings.mangaTargetLanguageCode, aiSettings.mangaCustomPrompt) {
        if (!aiSettings.mangaTranslateEnabled || pages.isEmpty()) return@LaunchedEffect
        var cachedCount = 0
        withContext(Dispatchers.IO) {
            val loaded = HashMap<String, List<MangaBubble>>()
            for (p in pages) {
                MangaPageTranslator.getCached(context, p.link, aiSettings.mangaTargetLanguageCode, aiSettings.mangaCustomPrompt)?.let {
                    loaded[p.link] = it
                    cachedCount++
                }
            }
            withContext(Dispatchers.Main) {
                translatedBubbles.putAll(loaded)
                translatedDone = cachedCount
                if (cachedCount > 0) showTranslation = true
            }
        }
    }

    fun onTranslateButtonClick() {
        val currentAi = AiFeaturesSettingsStore.load(context)
        if (isTranslating) {
            translateJob?.cancel()
            translateJob = null
            isTranslating = false
            Toast.makeText(context, "Translation paused", Toast.LENGTH_SHORT).show()
            return
        }
        if (!currentAi.hasUsableModel) {
            Toast.makeText(context, "Connect an AI model in Settings > Advanced > AI Features", Toast.LENGTH_LONG).show()
            return
        }
        val startIdx = (currentPage - 1).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        val order = (startIdx until pages.size).toList() + (startIdx - 1 downTo 0).toList()
        val uncached = order.filter { idx ->
            val url = pages[idx].link
            !MangaPageTranslator.hasCached(context, url, currentAi.mangaTargetLanguageCode, currentAi.mangaCustomPrompt)
        }
        if (uncached.isEmpty()) {
            showTranslation = !showTranslation
            val msg = if (showTranslation) "Translated overlay on" else "Showing original pages"
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return
        }
        showTranslation = true
        isTranslating = true
        translatedDone = pages.size - uncached.size
        translateJob = scope.launch {
            var failed = false
            try {
                val byUrl = uncached.associate { pages[it].link to pages[it] }
                val chapterCacheTitle = if (mangaName.isNotBlank() && !title.contains(mangaName, ignoreCase = true)) {
                    "$mangaName — $title"
                } else {
                    title.ifBlank { "Chapter ${chapterIndex + 1}" }
                }
                MangaPageTranslator.translateChapter(
                    context = context,
                    pageUrls = uncached.map { pages[it].link },
                    settings = currentAi,
                    loadBytes = { url -> byUrl[url]?.let { readOrFetchMangaPageBytes(context, it) } },
                    onPage = { url, bubbles ->
                        translatedBubbles[url] = bubbles
                        translatedDone++
                    },
                    onError = { message ->
                        failed = true
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                    chapterTitle = chapterCacheTitle
                )
                if (!failed) Toast.makeText(context, "Chapter translated & cached", Toast.LENGTH_SHORT).show()
            } catch (_: CancellationException) {
                // Keep all already-cached pages.
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Translation failed", Toast.LENGTH_LONG).show()
            } finally {
                isTranslating = false
                translateJob = null
            }
        }
    }

    val widthPx = context.resources.displayMetrics.widthPixels.coerceAtLeast(720)
    val fetchWidth = if (doublePage && landscape) (widthPx / 2).coerceAtLeast(520) else widthPx

    LaunchedEffect(currentPage, pages, title) {
        saveMangaProgress(context, title, chapterIndex, currentPage, pages.size)
    }
    // next pages first, then the previous one, so scrolling back does not jump either
    LaunchedEffect(currentPage, pages, fetchWidth, settings.preloadAll) {
        val ahead = (currentPage until minOf(currentPage + 3, pages.size)).toList()
        for (i in ahead + (currentPage - 2)) pages.getOrNull(i)?.let { loadMangaPage(context, it, fetchWidth) }
    }
    LaunchedEffect(pages, settings.preloadAll) {
        if (settings.preloadAll) pages.forEach { downloadMangaPage(context, it) }
    }

    // ---- window: rotation, screen on, brightness, immersive ----
    DisposableEffect(Unit) {
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        onDispose { if (activity != null && previous != null) activity.requestedOrientation = previous }
    }
    DisposableEffect(window, settings.keepScreenOn) {
        if (settings.keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    LaunchedEffect(window, settings.brightness) {
        window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = settings.brightness } }
    }
    // the clock / signal / battery bar belongs to the DIALOG window, so it must be hidden on that window
    val showSystemBars = controlsVisible || panel != MangaPanel.NONE
    LaunchedEffect(window, showSystemBars, landscape) {
        val w = window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(w, w.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showSystemBars) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    BackHandler {
        when {
            panel != MangaPanel.NONE -> panel = MangaPanel.NONE
            fullscreen -> setControls(true)
            else -> onClose()
        }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(panel) { if (panel == MangaPanel.NONE) runCatching { focus.requestFocus() } }

    val pageBackground = when (settings.background) {
        MangaBackground.BLACK, MangaBackground.AMBIENCE -> Color.Black
        MangaBackground.GREY -> Color(0xFF24272C)
        MangaBackground.WHITE -> Color.White
    }
    val pageText = if (settings.background == MangaBackground.WHITE) Color(0xFF1E293B) else Color.White

    val backdropLayer = rememberGraphicsLayer()
    val backdrop = remember(backdropLayer) { LiquidBackdropState(backdropLayer) }

    // scroll down hides the controls, scroll up shows them; small jitters are ignored
    val threshold = with(density) { 40.dp.toPx() }
    val scrollHide = remember(threshold) {
        object : NestedScrollConnection {
            var travelled = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && scale <= 1.01f) {
                    if (travelled * available.y < 0f) travelled = 0f
                    travelled += available.y
                    if (travelled < -threshold) controlsVisible = false
                    else if (travelled > threshold) setControls(true)
                }
                return Offset.Zero
            }
        }
    }

    val hideOnDoubleTap by rememberUpdatedState(settings.hideOnDoubleTap)
    val isPaged by rememberUpdatedState(paged)
    val isRtl by rememberUpdatedState(rtl)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                if (!settings.volumeKeys || (e.key != Key.VolumeDown && e.key != Key.VolumeUp)) false
                else {
                    if (e.type == KeyEventType.KeyDown) turn(if (e.key == Key.VolumeDown) 1 else -1)
                    true
                }
            }
            .focusable()
    ) {
        // ==================== PAGES (also the picture the glass blurs) ====================
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidBackdropSource(backdrop, showSystemBars)
                .background(pageBackground)
                // two fingers = zoom; one finger pans while zoomed
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touching = true
                        var moved = Offset.Zero
                        var panning = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val fingers = event.changes.count { it.pressed }
                            if (fingers >= 2) {
                                scale = (scale * event.calculateZoom()).coerceIn(1f, 4f)
                            } else if (fingers == 1 && scale > 1.01f && !panning) {
                                moved += event.changes.first().positionChange()
                                panning = moved.getDistance() > viewConfiguration.touchSlop &&
                                    (isPaged || abs(moved.x) > abs(moved.y))
                            }
                            if (fingers >= 2 || panning) {
                                val maxX = size.width * (scale - 1f) / 2f
                                val maxY = if (isPaged) size.height * (scale - 1f) / 2f else 0f
                                val next = offset + event.calculatePan()
                                offset = Offset(next.x.coerceIn(-maxX, maxX), next.y.coerceIn(-maxY, maxY))
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        touching = false
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { at ->
                            val x = at.x / size.width
                            if (isPaged && (x < 0.24f || x > 0.76f)) turn(if ((x < 0.24f) == isRtl) 1 else -1)
                            else if (!hideOnDoubleTap) setControls(!controlsVisible)
                        },
                        onDoubleTap = {
                            if (hideOnDoubleTap) setControls(!controlsVisible)
                            else if (scale > 1.2f) resetZoom()
                            else scale = 2.2f
                        }
                    )
                }
                .nestedScroll(scrollHide)
        ) {
            if (settings.background == MangaBackground.AMBIENCE) {
                MangaAmbienceLayer(context, pages, fetchWidth, ambienceStride, settings.greyscale) { ambiencePosition.floatValue }
            }
            val zoom = Modifier.graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
            key(title, pages) {
                if (!paged) {
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentPage - 1).coerceAtLeast(0))
                    val visiblePage by remember {
                        derivedStateOf {
                            if (!listState.canScrollForward && listState.layoutInfo.totalItemsCount > 0) pages.size
                            else listState.firstVisibleItemIndex + 1
                        }
                    }
                    LaunchedEffect(listState) {
                        snapshotFlow { visiblePage }.collectLatest { currentPage = it.coerceIn(1, pages.size.coerceAtLeast(1)) }
                    }
                    LaunchedEffect(listState) {
                        ambienceStride = 1
                        snapshotFlow {
                            val first = listState.layoutInfo.visibleItemsInfo.firstOrNull()
                            if (first == null || first.size <= 0) listState.firstVisibleItemIndex.toFloat()
                            else first.index + (-first.offset).coerceAtLeast(0).toFloat() / first.size
                        }.collectLatest { ambiencePosition.floatValue = it }
                    }
                    LaunchedEffect(seekRequest) {
                        seekRequest?.let { listState.scrollToItem(it - 1); seekRequest = null }
                    }
                    val handledTurn = remember { turnRequest }
                    LaunchedEffect(turnRequest) {
                        if (turnRequest != handledTurn) {
                            val height = listState.layoutInfo.viewportSize.height
                            listState.animateScrollBy(height * 0.8f * turnDelta)
                        }
                    }
                    // auto scroll: smooth per frame, or one step every few seconds
                    LaunchedEffect(playing, settings.autoScrollStep, settings.autoScrollSpeed, settings.autoAdvanceSec, panel) {
                        if (!playing || panel != MangaPanel.NONE) return@LaunchedEffect
                        var last = withFrameNanos { it }
                        var waited = 0f
                        while (true) {
                            val now = withFrameNanos { it }
                            val seconds = ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                            last = now
                            if (touching) continue
                            if (!listState.canScrollForward) {
                                delay(1500L)
                                if (!listState.canScrollForward) { finishChapter(); break }
                            }
                            if (settings.autoScrollStep) {
                                waited += seconds
                                if (waited >= settings.autoAdvanceSec) {
                                    waited = 0f
                                    turn(1)
                                }
                            } else {
                                listState.dispatchRawDelta(settings.autoScrollSpeed * density.density * seconds)
                            }
                        }
                    }
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().then(zoom)) {
                        itemsIndexed(pages, key = { i, p -> "$i|${p.link}" }) { i, page ->
                            Box(Modifier.padding(bottom = if (i < pages.lastIndex) settings.stripMargin.dp else 0.dp)) {
                                MangaPageItem(
                                    context, page, fetchWidth, fit = false, greyscale = settings.greyscale,
                                    textColor = pageText,
                                    translatedBubbles = if (showTranslation) translatedBubbles[page.link] else null
                                )
                            }
                        }
                        item(key = "manga_end_footer") {
                            MangaChapterFooter(pages.size, pageText, nextChapter, onClose)
                        }
                    }
                } else {
                    val perSpread = if (doublePage) 2 else 1
                    key(perSpread) {
                        val spreads = remember(pages) { pages.chunked(perSpread) }
                        val pager = rememberPagerState(
                            initialPage = ((currentPage - 1) / perSpread).coerceAtLeast(0),
                            pageCount = { spreads.size.coerceAtLeast(1) }
                        )
                        LaunchedEffect(pager) {
                            ambienceStride = perSpread
                            snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }
                                .collectLatest { ambiencePosition.floatValue = it }
                        }
                        LaunchedEffect(pager) {
                            snapshotFlow { pager.settledPage }.collectLatest { settled ->
                                // keep the second page of a spread if that is where the reader was
                                if ((currentPage - 1) / perSpread != settled) currentPage = settled * perSpread + 1
                                resetZoom()
                            }
                        }
                        LaunchedEffect(pager) {
                            snapshotFlow { pager.isScrollInProgress }.collectLatest { moving ->
                                if (moving && touching) controlsVisible = false
                            }
                        }
                        suspend fun goTo(target: Int) {
                            if (settings.slideEffect) pager.animateScrollToPage(target, animationSpec = tween(280, easing = FastOutSlowInEasing))
                            else pager.scrollToPage(target)
                        }
                        LaunchedEffect(seekRequest) {
                            seekRequest?.let { pager.scrollToPage((it - 1) / perSpread); currentPage = it; seekRequest = null }
                        }
                        val handledTurn = remember { turnRequest }
                        LaunchedEffect(turnRequest) {
                            if (turnRequest != handledTurn) {
                                val target = pager.currentPage + turnDelta
                                if (target in spreads.indices) goTo(target) else if (turnDelta > 0) finishChapter()
                            }
                        }
                        LaunchedEffect(playing, settings.autoAdvanceSec, pager.currentPage, panel) {
                            if (!playing || panel != MangaPanel.NONE) return@LaunchedEffect
                            delay(settings.autoAdvanceSec.coerceIn(2, 60) * 1000L)
                            // launched outside this effect: it restarts as soon as currentPage changes mid-animation
                            if (pager.currentPage + 1 < spreads.size) scope.launch { goTo(pager.currentPage + 1) }
                            else finishChapter()
                        }
                        HorizontalPager(
                            state = pager,
                            reverseLayout = rtl,
                            beyondViewportPageCount = 1,
                            userScrollEnabled = scale <= 1.01f,
                            modifier = Modifier.fillMaxSize()
                        ) { index ->
                            val spread = spreads.getOrNull(index).orEmpty()
                            Box(
                                // offsets are read in the draw phase only: no recomposition while swiping
                                Modifier.fillMaxSize().graphicsLayer {
                                    val away = (pager.currentPage - index) + pager.currentPageOffsetFraction
                                    if (!settings.slideEffect) {
                                        translationX = away * size.width * (if (rtl) -1f else 1f)
                                        alpha = (1f - abs(away)).coerceIn(0f, 1f)
                                    }
                                }
                            ) {
                                Box(Modifier.fillMaxSize().then(zoom)) {
                                    if (perSpread == 1) {
                                        spread.firstOrNull()?.let {
                                            MangaPageItem(
                                                context, it, fetchWidth, fit = true, greyscale = settings.greyscale,
                                                textColor = pageText,
                                                translatedBubbles = if (showTranslation) translatedBubbles[it.link] else null
                                            )
                                        }
                                    } else {
                                        Row(Modifier.fillMaxSize()) {
                                            val left = if (rtl) spread.getOrNull(1) else spread.getOrNull(0)
                                            val right = if (rtl) spread.getOrNull(0) else spread.getOrNull(1)
                                            listOf(left to Alignment.CenterEnd, right to Alignment.CenterStart).forEach { (page, alignment) ->
                                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                                    if (page != null) {
                                                        MangaPageItem(
                                                            context, page, fetchWidth, fit = true, greyscale = settings.greyscale,
                                                            textColor = pageText, alignment = alignment,
                                                            translatedBubbles = if (showTranslation) translatedBubbles[page.link] else null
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
            }
        }

        MangaProgressLine(settings.progressBar) { if (pages.isEmpty()) 0f else currentPage.toFloat() / pages.size }

        // ==================== VIDEO PLAYER GLASS CONTROLS + SHEETS ====================
        CompositionLocalProvider(
            LocalPageGlassBackdrop provides backdrop,
            LocalGlassBlurTransparency provides transparency
        ) {
            // "IgnoringVisibility" insets: the bars do not jump while the status bar slides away
            val sides = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
            AnimatedVisibility(
                visible = controlsVisible,
                enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { -it } + fadeIn(tween(280)),
                exit = slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(220)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                MangaTopBar(
                    manga = mangaName.ifBlank { title.substringBefore(" · ").trim() },
                    chapter = if (mangaName.isNotBlank()) title.substringAfter(" · ", title).trim() else title,
                    landscape = landscape,
                    bookMode = doublePage,
                    playing = playing,
                    playLabel = if (!paged && !settings.autoScrollStep) "${settings.autoScrollSpeed} px/s" else "${settings.autoAdvanceSec}s",
                    onBack = onClose,
                    onMore = { panel = MangaPanel.SETTINGS },
                    onInfo = { panel = MangaPanel.INFO },
                    onChapters = { panel = MangaPanel.CHAPTERS },
                    onComments = { panel = MangaPanel.COMMENTS },
                    onBookMode = {
                        val on = !doublePage
                        val direction = if (on) {
                            directionBeforeBook = settings.direction
                            if (settings.direction == MangaDirection.VERTICAL) MangaDirection.RTL else settings.direction
                        } else directionBeforeBook ?: MangaDirection.VERTICAL
                        update(settings.copy(doublePage = on, direction = direction))
                        activity?.requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    },
                    onFullscreen = { controlsVisible = false; fullscreen = true },
                    onPlay = { playing = !playing },
                    onPlaySpeed = { d ->
                        if (!paged && !settings.autoScrollStep) update(settings.copy(autoScrollSpeed = (settings.autoScrollSpeed + d * 20).coerceIn(20, 600)))
                        else update(settings.copy(autoAdvanceSec = (settings.autoAdvanceSec - d).coerceIn(2, 60)))
                    },
                    modifier = Modifier.windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility).windowInsetsPadding(sides)
                )
            }
            AnimatedVisibility(
                visible = controlsVisible,
                enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(280)),
                exit = slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(220)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                MangaBottomControls(
                    page = currentPage,
                    pageCount = pages.size,
                    chapterNumber = chapterNumber,
                    totalChapters = totalChapters,
                    hasPrev = hasChapter(chapterIndex - step),
                    hasNext = nextChapter != null,
                    onPrev = { openChapter(chapterIndex - step) },
                    onNext = { nextChapter?.invoke() },
                    onChapters = { panel = MangaPanel.CHAPTERS },
                    onSeekPage = { target -> if (target != currentPage) seekRequest = target.coerceIn(1, pages.size) },
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility).windowInsetsPadding(sides)
                )
            }

            if (aiSettings.aiFeaturesEnabled && aiSettings.subFeaturesEnabled && aiSettings.mangaTranslateEnabled) {
                MangaFloatingTranslateButton(
                    visible = controlsVisible || isTranslating,
                    translating = isTranslating,
                    active = showTranslation && translatedBubbles.isNotEmpty(),
                    donePages = translatedDone,
                    totalPages = pages.size,
                    savedXFrac = settings.translateBtnX,
                    savedYFrac = settings.translateBtnY,
                    onPositionSaved = { x, y -> update(settings.copy(translateBtnX = x, translateBtnY = y)) },
                    onClick = ::onTranslateButtonClick
                )
            }

            if (pendingChapter != null) {
                CircularProgressIndicator(color = AccentSkyBlue, strokeWidth = 3.dp, modifier = Modifier.align(Alignment.Center))
            }

            val dismiss = { panel = MangaPanel.NONE }
            when (panel) {
                MangaPanel.SETTINGS -> MangaSettingsSheet(settings, landscape, transparency, ::update, ::resetZoom, dismiss)
                MangaPanel.CHAPTERS -> MangaChaptersSheet(
                    titles = chapterTitles.ifEmpty { (1..totalChapters).map { "Chapter $it" } },
                    current = chapterIndex,
                    landscape = landscape,
                    transparency = transparency,
                    onSelect = { dismiss(); if (it != chapterIndex) openChapter(it) },
                    onDismiss = dismiss
                )
                MangaPanel.COMMENTS -> MangaCommentsSheet(comments, landscape, transparency, dismiss)
                MangaPanel.INFO -> MangaChapterInfoSheet(
                    info = info,
                    manga = mangaName.ifBlank { title.substringBefore(" · ").trim() },
                    chapter = if (mangaName.isNotBlank()) title.substringAfter(" · ", title).trim() else title,
                    chapterIndex = chapterIndex,
                    chapterNumber = chapterNumber,
                    totalChapters = totalChapters,
                    page = currentPage,
                    pageCount = pages.size,
                    chat = chat,
                    landscape = landscape,
                    transparency = transparency,
                    onDismiss = dismiss
                )
                MangaPanel.NONE -> {}
            }
        }
    }
}
