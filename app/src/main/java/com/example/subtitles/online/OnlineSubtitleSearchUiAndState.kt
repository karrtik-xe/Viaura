package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Online subtitle search state, season lookup & Compose UI panels extracted from [OnlineSubtitleSearch].
 * Feature: Bazarr-style online subtitle search.
 * Entry point: `subtitles/online/OnlineSubtitleSearch.kt`.
 * Documented in: `brain/categories/subtitles.md`.
 */
// ---------------------------------------------------------------------------------------------------------------
// SEASON LIST: how many seasons (and aired episodes per season) a show has, looked up on the internet by name
// ---------------------------------------------------------------------------------------------------------------

/**
 * Season number -> number of episodes already aired (0 when the source does not say). Only seasons that have started
 * are listed. Cinemeta (IMDb data) is asked first, TVMaze is the fallback; both are free and need no key.
 */
internal object OnlineSubtitleSeasons {
    suspend fun fetch(query: String): Map<Int, Int> = withContext(Dispatchers.IO) {
        val today = java.time.LocalDate.now().toString()
        val fromCinemeta = try { cinemeta(query, today) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyMap() }
        if (fromCinemeta.isNotEmpty()) fromCinemeta
        else try { tvMaze(query, today) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyMap() }
    }

    private fun cinemeta(query: String, today: String): Map<Int, Int> {
        val hit = CinemetaLookup.find(query, true) ?: return emptyMap()
        val meta = JSONObject(OnlineSubHttp.getText("https://v3-cinemeta.strem.io/meta/series/${hit.imdb}.json")).optJSONObject("meta")
            ?: return emptyMap()
        val videos = meta.optJSONArray("videos") ?: return emptyMap()
        val counts = java.util.TreeMap<Int, Int>()
        for (i in 0 until videos.length()) {
            val v = videos.optJSONObject(i) ?: continue
            val season = v.optInt("season", 0)
            if (season < 1) continue // season 0 = specials
            val released = v.optString("released").take(10)
            // an episode that has a release date in the future has not aired yet
            if (released.length == 10 && released > today) continue
            counts[season] = (counts[season] ?: 0) + 1
        }
        return counts
    }

    private fun tvMaze(query: String, today: String): Map<Int, Int> {
        val root = JSONObject(OnlineSubHttp.getText("https://api.tvmaze.com/singlesearch/shows?q=${OnlineSubHttp.enc(query)}&embed=seasons"))
        val seasons = root.optJSONObject("_embedded")?.optJSONArray("seasons") ?: return emptyMap()
        val counts = java.util.TreeMap<Int, Int>()
        for (i in 0 until seasons.length()) {
            val o = seasons.optJSONObject(i) ?: continue
            val number = o.optInt("number", 0)
            if (number < 1) continue
            val premiere = o.optString("premiereDate").takeIf { it != "null" }.orEmpty()
            if (premiere.length == 10 && premiere > today) continue
            counts[number] = o.optInt("episodeOrder", 0)
        }
        return counts
    }
}

// ---------------------------------------------------------------------------------------------------------------
// SEARCH STATE + UI PIECES (used by the subtitle search screen in SubtitleSelectionPanel)
// ---------------------------------------------------------------------------------------------------------------

internal object OnlineSubPrefs {
    private const val FILE = "viaura_online_subtitles"
    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Selected search languages (ISO 639-1 codes). English only until the user picks others. */
    fun langs(c: Context): List<String> = try {
        (prefs(c).getString("langs", "en") ?: "en").split(',').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("en") }
    } catch (_: Throwable) { listOf("en") }
    fun setLangs(c: Context, v: List<String>) { try { prefs(c).edit().putString("langs", v.joinToString(",")).apply() } catch (_: Throwable) {} }
    fun key(c: Context): String = try {
        val p = prefs(c)
        val stored = p.getString("subdl_key", "") ?: ""
        val plain = com.example.ai.ApiKeyCrypto.decryptSecret(stored)
        if (stored.isNotBlank() && !com.example.ai.ApiKeyCrypto.isEncrypted(stored) && plain.isNotBlank()) {
            val enc = com.example.ai.ApiKeyCrypto.encryptSecret(plain)
            if (com.example.ai.ApiKeyCrypto.isEncrypted(enc)) p.edit().putString("subdl_key", enc).apply()
        }
        plain
    } catch (_: Throwable) { "" }
    fun setKey(c: Context, v: String) {
        try {
            val t = v.trim()
            val stored = if (t.isBlank()) "" else com.example.ai.ApiKeyCrypto.encryptSecret(t)
            prefs(c).edit().putString("subdl_key", stored).apply()
        } catch (_: Throwable) {}
    }
    fun wyzieKey(c: Context): String = try {
        val p = prefs(c)
        val stored = p.getString("wyzie_key", "") ?: ""
        val plain = com.example.ai.ApiKeyCrypto.decryptSecret(stored)
        if (stored.isNotBlank() && !com.example.ai.ApiKeyCrypto.isEncrypted(stored) && plain.isNotBlank()) {
            val enc = com.example.ai.ApiKeyCrypto.encryptSecret(plain)
            if (com.example.ai.ApiKeyCrypto.isEncrypted(enc)) p.edit().putString("wyzie_key", enc).apply()
        }
        plain
    } catch (_: Throwable) { "" }
    fun setWyzieKey(c: Context, v: String) {
        try {
            val t = v.trim()
            val stored = if (t.isBlank()) "" else com.example.ai.ApiKeyCrypto.encryptSecret(t)
            prefs(c).edit().putString("wyzie_key", stored).apply()
        } catch (_: Throwable) {}
    }
}

/**
 * Everything the subtitle search screen shows and edits: show name, season, episode, languages and the online results.
 * Season / episode are filled from the video's file name; the on-device search reads the same fields.
 */
@Stable
class SubtitleSearchState(private val appContext: Context, val videoTitle: String) {
    private val parsed = OnlineSubtitleTitleParser.parse(videoTitle)

    var query by mutableStateOf(parsed.name.ifBlank { cleanVideoTitleForSearch(videoTitle) })
    var season by mutableStateOf(parsed.season?.toString().orEmpty())
    var episode by mutableStateOf(parsed.episode?.toString().orEmpty())
    var langCodes by mutableStateOf(OnlineSubPrefs.langs(appContext))
    var subdlKey by mutableStateOf(OnlineSubPrefs.key(appContext))
    var wyzieKey by mutableStateOf(OnlineSubPrefs.wyzieKey(appContext))

    var results by mutableStateOf<List<OnlineSubResult>>(emptyList())
    var statuses by mutableStateOf<List<OnlineSubProviderStatus>>(emptyList())
    var searched by mutableStateOf(false)
    var downloadingUrl by mutableStateOf<String?>(null)

    /** Seasons found online for [seasonsFor] (season -> aired episodes, 0 = unknown). Empty until the lookup finishes. */
    var seasonCounts by mutableStateOf<Map<Int, Int>>(emptyMap())
    var seasonsFor by mutableStateOf("")

    val languages: List<OnlineSubLanguage>
        get() = langCodes.map { OnlineSubtitleLanguages.byCode(it) }.distinctBy { it.code }
    val seasonNumber: Int? get() = season.trim().toIntOrNull()
    val episodeNumber: Int? get() = episode.trim().toIntOrNull()
    val isSeries: Boolean get() = episodeNumber != null
    val running: Boolean get() = statuses.any { it.running }

    fun toggleLanguage(code: String) {
        val cur = langCodes
        val next = if (code in cur) (if (cur.size > 1) cur - code else cur) else cur + code
        langCodes = next
        OnlineSubPrefs.setLangs(appContext, next)
    }

    /** Looks up the season list of the current show name (does nothing when it is already loaded for this name). */
    suspend fun loadSeasons() {
        val q = query.trim()
        if (q.isBlank()) { seasonCounts = emptyMap(); seasonsFor = ""; return }
        if (q == seasonsFor) return
        val found = OnlineSubtitleSeasons.fetch(q)
        seasonCounts = found
        seasonsFor = q
    }

    fun updateSubdlKey(v: String) { subdlKey = v; OnlineSubPrefs.setKey(appContext, v) }
    fun updateWyzieKey(v: String) { wyzieKey = v; OnlineSubPrefs.setWyzieKey(appContext, v) }

    fun request() = OnlineSubRequest(
        query = query.trim(),
        season = if (episodeNumber != null) (seasonNumber ?: 1) else null,
        episode = episodeNumber,
        languages = languages,
        subdlKey = subdlKey,
        wyzieKey = wyzieKey,
        videoName = videoTitle
    )

    /** Runs the online search with the current fields; results arrive in [results] / [statuses] as providers finish. */
    suspend fun searchOnline() {
        val req = request()
        if (req.query.isBlank()) {
            results = emptyList(); statuses = emptyList(); searched = false
            return
        }
        searched = true
        results = emptyList()
        OnlineSubtitleEngine.search(req) { list, st -> results = list; statuses = st }
    }
}

@Composable
private fun SearchTextField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier,
    number: Boolean = false,
    onSearch: () -> Unit = {}
) {
    val isDark = isAppInDarkTheme()
    Box(
        modifier = modifier
            .height(38.dp)
            .liquidSearchSurface(RoundedCornerShape(16.dp), isDark, SheetButtonBgColor, SheetButtonBorderColor)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(fontSize = 13.5.sp, color = SheetButtonTextColor, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(ActiveHighlightColor),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
                imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(hint, color = SecondaryTextColor, fontSize = 13.sp)
                inner()
            }
        )
    }
}

/** Puts a pick-list pop-up right under its anchor (above it when there is no room below) and keeps it inside the window. */
private class BelowAnchorPositionProvider(private val gapPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val x = anchorBounds.left.coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width))
        var y = anchorBounds.bottom + gapPx
        if (y + popupContentSize.height > windowSize.height) y = maxOf(0, anchorBounds.top - gapPx - popupContentSize.height)
        return IntOffset(x, y)
    }
}

/** Rounded glass-style card (same border / tint as the sheet's chips) used by the Season and Episode pick lists. */
@Composable
private fun GlassPickerPopup(onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val isDark = isAppInDarkTheme()
    val shape = RoundedCornerShape(18.dp)
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    Popup(
        popupPositionProvider = BelowAnchorPositionProvider(gap),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 150.dp, max = 210.dp)
                .shadow(14.dp, shape)
                .clip(shape)
                .background(if (isDark) Color(0xF21B2230) else Color(0xF5F4F7FB))
                .border(1.dp, SheetButtonBorderColor, shape)
                .padding(vertical = 6.dp),
            content = content
        )
    }
}

@Composable
private fun GlassPickerRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) ActiveHighlightColor.copy(alpha = 0.16f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            color = if (selected) ActiveHighlightColor else NormalItemColor,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/**
 * Header of the subtitle search screen, everything on ONE line:
 * [back] [language] [show name] [S3 v] [E 5] [search].
 * The season chip lists the seasons found online for the show name; the episode chip is typed by hand (a drop-down of
 * the aired episodes appears too when the lookup knows them). The search button (or the keyboard's search key) runs
 * both the on-device and the online search.
 */
@Composable
fun SubtitleSearchHeader(
    state: SubtitleSearchState,
    onBack: () -> Unit,
    onOpenLanguages: () -> Unit,
    onSearch: () -> Unit
) {
    val isDark = isAppInDarkTheme()
    val focus = LocalFocusManager.current
    val submit = { focus.clearFocus(); onSearch() }
    val langs = state.languages
    val langLabel = langs.first().code.uppercase() + if (langs.size > 1) "+${langs.size - 1}" else ""
    val chipShape = RoundedCornerShape(16.dp)

    // Season list from the internet: looked up shortly after the show name stops changing
    LaunchedEffect(state.query) {
        delay(600)
        try { state.loadSeasons() } catch (e: CancellationException) { throw e } catch (_: Throwable) {}
    }

    var seasonMenu by remember { mutableStateOf(false) }
    var episodeMenu by remember { mutableStateOf(false) }
    val seasonList = remember(state.seasonCounts, state.season) {
        val cur = state.seasonNumber
        val found = state.seasonCounts.keys.toList()
        if (found.isNotEmpty()) (if (cur != null && cur !in found) found + cur else found).sorted()
        else (1..maxOf(cur ?: 1, 5)).toList()
    }
    val episodeCount = state.seasonCounts[state.seasonNumber ?: 1] ?: 0

    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(32.dp)) {
            StyledIcon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back to Subtitle List",
                tint = NormalItemColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(2.dp))

        // 1. Language (opens the language sheet)
        Box(
            modifier = Modifier
                .height(38.dp)
                .liquidSearchSurface(chipShape, isDark, SheetButtonBgColor, SheetButtonBorderColor)
                .clip(chipShape)
                .clickable { onOpenLanguages() }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(langLabel, color = SheetButtonTextColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Spacer(Modifier.width(4.dp))

        // 2. Show / movie name
        Box(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .liquidSearchSurface(chipShape, isDark, SheetButtonBgColor, SheetButtonBorderColor)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                com.example.ui.components.CaretEndTextField(
                    value = state.query,
                    onValueChange = { state.query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontSize = 13.5.sp, color = SheetButtonTextColor, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(ActiveHighlightColor),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    decorationBox = { inner ->
                        if (state.query.isEmpty()) Text("Show or movie name", color = SecondaryTextColor, fontSize = 13.sp, maxLines = 1)
                        inner()
                    }
                )
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { state.query = "" }, modifier = Modifier.size(20.dp)) {
                        StyledIcon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search",
                            tint = SecondaryTextColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                com.example.ui.components.VoiceSearchButton(onText = { state.query = it }, onFinished = { submit() }, iconSize = 16.dp)
            }
        }
        Spacer(Modifier.width(4.dp))

        // 3. Season: "S3" (tap: glass list of the seasons found online)
        Box {
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .liquidSearchSurface(chipShape, isDark, SheetButtonBgColor, SheetButtonBorderColor)
                    .clip(chipShape)
                    .clickable { seasonMenu = true }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "S" + (state.seasonNumber?.toString() ?: "–"),
                    color = SheetButtonTextColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
            }
            if (seasonMenu) {
                val seasonListState = rememberLazyListState(
                    initialFirstVisibleItemIndex = (seasonList.indexOf(state.seasonNumber ?: -1) - 1).coerceAtLeast(0)
                )
                GlassPickerPopup(onDismiss = { seasonMenu = false }) {
                    LazyColumn(state = seasonListState, modifier = Modifier.heightIn(max = 300.dp)) {
                        items(seasonList, key = { it }) { n ->
                            GlassPickerRow("Season $n", n == state.seasonNumber) {
                                state.season = n.toString(); seasonMenu = false
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(4.dp))

        // 4. Episode: "E4" (tap: glass pop-up with a box to type the number, and the aired episodes when they are known)
        Box {
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .liquidSearchSurface(chipShape, isDark, SheetButtonBgColor, SheetButtonBorderColor)
                    .clip(chipShape)
                    .clickable { episodeMenu = true }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "E" + (state.episodeNumber?.toString() ?: "–"),
                    color = SheetButtonTextColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
            }
            if (episodeMenu) {
                val focusRequester = remember { FocusRequester() }
                val episodeListState = rememberLazyListState(
                    initialFirstVisibleItemIndex = ((state.episodeNumber ?: 1) - 2).coerceAtLeast(0)
                )
                LaunchedEffect(Unit) { try { focusRequester.requestFocus() } catch (_: Throwable) {} }
                GlassPickerPopup(onDismiss = { episodeMenu = false }) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .fillMaxWidth()
                            .height(38.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = state.episode,
                            onValueChange = { state.episode = it.filter(Char::isDigit).take(3) },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.5.sp, color = SheetButtonTextColor, fontWeight = FontWeight.SemiBold),
                            cursorBrush = SolidColor(ActiveHighlightColor),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { episodeMenu = false; submit() }),
                            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                            decorationBox = { inner ->
                                if (state.episode.isEmpty()) Text("Type episode number", color = SecondaryTextColor, fontSize = 13.sp, maxLines = 1)
                                inner()
                            }
                        )
                    }
                    if (episodeCount > 0) {
                        LazyColumn(state = episodeListState, modifier = Modifier.heightIn(max = 260.dp)) {
                            items((1..episodeCount).toList(), key = { it }) { n ->
                                GlassPickerRow("Episode $n", n == state.episodeNumber) {
                                    state.episode = n.toString(); episodeMenu = false
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(4.dp))

        // 5. Search button
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(ActiveHighlightColor)
                .clickable { submit() },
            contentAlignment = Alignment.Center
        ) {
            if (state.running) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
            else StyledIcon(imageVector = Icons.Outlined.Search, contentDescription = "Search subtitles", tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

/** Bottom sheet to choose the subtitle language(s) to search for (several can be ticked). */
@Composable
fun SubtitleLanguageSheet(
    state: SubtitleSearchState,
    isLandscape: Boolean,
    glassBlurTransparency: Float,
    onDismiss: () -> Unit
) {
    val isDark = isAppInDarkTheme()
    val rowBg = if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.04f)
    PlayerGlassModalSheet(
        panelKey = "subtitle_language",
        isLandscape = isLandscape,
        heightFraction = 0.6f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismiss,
        headerStartContent = {
            Text("Subtitle language", color = NormalItemColor, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        },
        headerEndContent = {
            Text(
                text = "Done",
                color = ActiveHighlightColor, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onDismiss() }.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    ) {
        Text(
            "Tick one or more languages to search in",
            color = SecondaryTextColor, fontSize = 11.5.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(OnlineSubtitleLanguages.all, key = { it.code }) { l ->
                val selected = l.code in state.langCodes
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(rowBg)
                        .border(1.dp, if (selected) ActiveHighlightColor else SheetButtonBorderColor, RoundedCornerShape(12.dp))
                        .clickable { state.toggleLanguage(l.code) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(l.name, color = NormalItemColor, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(l.code.uppercase(), color = SecondaryTextColor, fontSize = 11.sp)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                        if (selected) StyledIcon(imageVector = Icons.Outlined.Check, contentDescription = "Selected", tint = ActiveHighlightColor, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/**
 * Body of the "Online Subtitles" section (shown when the section is expanded): provider status line, API keys,
 * and every result found. Tapping a result downloads it and loads it into the player ([onSubtitleFile]).
 */
@Composable
fun OnlineSubtitleSectionContent(
    state: SubtitleSearchState,
    scope: CoroutineScope,
    onSubtitleFile: (File) -> Unit,
    onNotify: (String) -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val isDark = isAppInDarkTheme()
    var showKeys by remember { mutableStateOf(false) }
    val results = state.results
    val statuses = state.statuses
    val running = state.running
    val languageNames = state.languages.joinToString(", ") { it.name }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (statuses.isNotEmpty()) {
            val line = statuses.joinToString("  ·  ") { s ->
                when {
                    s.running -> "${s.name} …"
                    s.error != null -> "${s.name} ✕"
                    else -> "${s.name} ${s.count}"
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(line, color = SecondaryTextColor, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    text = if (state.subdlKey.isBlank() || state.wyzieKey.isBlank()) "Add API key" else "API keys ✓",
                    color = ActiveHighlightColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showKeys = !showKeys }.padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
        if (showKeys) {
            val darkKeys = isAppInDarkTheme()
            ViauraOutlinedTextField(
                value = state.wyzieKey,
                onValueChange = { state.updateWyzieKey(it) },
                label = "Wyzie API Key (sub.wyzie.io/redeem)",
                isDark = darkKeys,
                cornerRadius = 22.dp,
                modifier = Modifier.fillMaxWidth()
            )
            ViauraOutlinedTextField(
                value = state.subdlKey,
                onValueChange = { state.updateSubdlKey(it) },
                label = "SubDL API Key (subdl.com)",
                isDark = darkKeys,
                cornerRadius = 22.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        when {
            !state.searched -> Text(
                "Type the show name and press search",
                color = SecondaryTextColor, fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
            )
            results.isEmpty() && running -> Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp, color = ActiveHighlightColor)
            }
            results.isEmpty() -> Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                StyledIcon(imageVector = Icons.Outlined.Subtitles, contentDescription = null, tint = SecondaryTextColor, modifier = Modifier.size(34.dp))
                Spacer(Modifier.height(8.dp))
                Text("No $languageNames subtitles found online", color = SecondaryTextColor, fontSize = 13.5.sp)
                Text("Try only the show name, another language or season / episode", color = SecondaryTextColor, fontSize = 11.5.sp)
                statuses.firstOrNull { it.error != null }?.let {
                    Spacer(Modifier.height(6.dp))
                    Text("${it.name}: ${it.error}", color = SecondaryTextColor, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            else -> results.forEach { r ->
                key(r.downloadUrl) {
                    val busy = state.downloadingUrl == r.downloadUrl
                    val bg = if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.04f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg)
                            .border(1.dp, SheetButtonBorderColor, RoundedCornerShape(12.dp))
                            .clickable(enabled = state.downloadingUrl == null) {
                                state.downloadingUrl = r.downloadUrl
                                scope.launch {
                                    try {
                                        val f = OnlineSubtitleEngine.download(context, r, state.request())
                                        onSubtitleFile(f)
                                        onNotify("Loaded: ${f.name}")
                                        onDone()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        onNotify("Download failed: ${t.message ?: "network error"}")
                                    } finally {
                                        state.downloadingUrl = null
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val head = buildString {
                                append(r.title)
                                if (r.season != null && r.episode != null) append("  S%02dE%02d".format(r.season, r.episode))
                                else if (r.episode != null) append("  E%02d".format(r.episode))
                            }
                            // long names glide from left to right (and repeat) so the whole name can be read
                            Text(
                                head, color = NormalItemColor, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, softWrap = false,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            if (r.release.isNotBlank()) {
                                Text(
                                    r.release, color = SecondaryTextColor, fontSize = 11.5.sp,
                                    maxLines = 1, softWrap = false,
                                    modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE)
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(r.provider, color = ActiveHighlightColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(r.language.name, color = SecondaryTextColor, fontSize = 11.sp)
                                if (r.downloads > 0) Text("↓ ${r.downloads}", color = SecondaryTextColor, fontSize = 11.sp)
                                if (r.hearingImpaired) Text("HI", color = SecondaryTextColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        if (busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ActiveHighlightColor)
                        else StyledIcon(imageVector = Icons.Outlined.Download, contentDescription = "Download", tint = ActiveHighlightColor, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
