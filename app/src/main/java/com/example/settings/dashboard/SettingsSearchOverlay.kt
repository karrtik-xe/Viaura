package com.example.ui.components

import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Rect
import com.example.R
import com.example.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.runtime.key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.state.AppLanguage
import com.example.ui.theme.AccentSkyBlue
import java.io.File
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import com.example.ui.theme.AccentGradientColors
import com.example.ui.components.expressiveIconShape
import com.example.ui.components.expressiveListSpacing

/**
 * Fullscreen quick search overlay, tokenizer, recommended shortcuts, and result row cards for the Settings dashboard.
 * Feature: Settings. Entry point: SettingsSearchOverlay (settings/dashboard/SettingsDashboardSheet.kt).
 * Documented in: brain/categories/settings.md.
 */

internal fun SettingsCategoryTab.subtitle(lang: AppLanguage): String {
    val hi = lang == AppLanguage.HINDI
    return when (this) {
        SettingsCategoryTab.APPEARANCE ->
            if (hi) "थीम, रंग, डिस्प्ले और भाषा" else "Theme, colors, display, language"
        SettingsCategoryTab.LIQUID_GLASS ->
            if (hi) "ऑप्टिक्स, रंग, हाइलाइट" else "Optics, Color, Highlights"
        SettingsCategoryTab.PLAYER ->
            if (hi) "सामान्य, सीकिंग, डिस्प्ले और कंट्रोल, स्क्रीनशॉट" else "General, Seeking, Display & Controls, Screenshots"
        SettingsCategoryTab.AUDIO ->
            if (hi) "ऑडियो भाषा, साउंड, चैनल, वॉल्यूम बूस्ट" else "Languages, sound, audio channels, volume boost"
        SettingsCategoryTab.SUBTITLES ->
            if (hi) "पसंदीदा भाषा, फ़ॉन्ट और स्टाइल" else "Preferred languages, fonts and style"
        SettingsCategoryTab.DECODER ->
            if (hi) "हार्डवेयर डिकोडिंग, रेंडर इंजन" else "Hardware decoding, render engine"
        SettingsCategoryTab.GESTURES ->
            if (hi) "स्वाइप, टैप और संवेदनशीलता" else "Swipe, tap and sensitivity"
        SettingsCategoryTab.PLAYER_LAYOUT ->
            if (hi) "प्लेयर बटन और सीकबार लेआउट" else "Player buttons and seekbar layout"
        SettingsCategoryTab.FOLDERS ->
            if (hi) "फ़ोल्डर, ब्लॉक और प्राइवेट फ़ोल्डर" else "Folders, blocked and private folders"
        SettingsCategoryTab.NETWORK ->
            if (hi) "स्ट्रीमिंग, क्वालिटी, डाउनलोड" else "Streaming, quality, downloads"
        SettingsCategoryTab.ADVANCED ->
            if (hi) "बैकअप, रीस्टोर और एडवांस्ड विकल्प" else "Backup, restore and advanced options"
        SettingsCategoryTab.ABOUT ->
            if (hi) "ऐप, डिवाइस की जानकारी और सपोर्ट" else "App, device info and support"
    }
}

/**
 * The settings icon: does one full 360° turn every time it appears (and when tapped) and carries the same sliding
 * accent-gradient + moving shine as the bottom bar's selected tab.
 */
@Composable
internal fun SettingsShineSpinIcon(
    spinKey: Int,
    modifier: Modifier = Modifier,
    iconSize: Dp = 30.dp
) {
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(spinKey) {
        rotation.snapTo(0f)
        rotation.animateTo(360f, tween(durationMillis = 1100, easing = FastOutSlowInEasing))
    }
    val transition = rememberInfiniteTransition(label = "settingsIconShine")
    // Slowly drifting gradient (same motion as the bottom navigation indicator)
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "settingsIconGradientPhase"
    )
    // A bright band sweeping over the icon
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "settingsIconSweep"
    )
    val gradientColors = AccentGradientColors.let { it + it.first() }

    Icon(
        painter = painterResource(R.drawable.viaura_settings),
        contentDescription = "Settings",
        tint = Color.Black,
        modifier = modifier
            .size(iconSize)
            .graphicsLayer { rotationZ = rotation.value }
            .drawWithContent {
                // temporary layer only while drawing (no cached offscreen layer behind the icon)
                drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint())
                drawContent()
                val w = size.width
                val h = size.height
                // gradient only where the icon is drawn
                drawRect(
                    brush = Brush.linearGradient(
                        colors = gradientColors,
                        start = Offset(-w * phase, 0f),
                        end = Offset(w * (2f - phase), h)
                    ),
                    blendMode = BlendMode.SrcIn
                )
                // moving shine on top of the icon strokes
                val bandX = -w + sweep * w * 3f
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.95f), Color.Transparent),
                        start = Offset(bandX, 0f),
                        end = Offset(bandX + w * 0.9f, h)
                    ),
                    blendMode = BlendMode.SrcAtop
                )
                drawContext.canvas.restore()
            }
    )
}

// ---------------------------------------------------------------------------------------------
// Search
// ---------------------------------------------------------------------------------------------

/** Settings whose NAME or DESCRIPTION (or section name) contains every typed word; best matches first. */
private fun searchSettings(query: String, lang: AppLanguage): List<SettingsSearchEntry> {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (tokens.isEmpty()) return emptyList()
    // the pages themselves are searchable too ("gesture" finds the Gestures page)
    val pageEntries = SettingsCategoryTab.entries.map {
        SettingsSearchEntry(it, it.getTitle(lang), it.subtitle(lang))
    }
    return (pageEntries + SettingsSearchIndex)
        .mapNotNull { entry ->
            val title = entry.title.lowercase()
            val desc = entry.description.lowercase()
            val section = entry.category.getTitle(lang).lowercase()
            val haystack = "$title $desc $section"
            if (!tokens.all { haystack.contains(it) }) return@mapNotNull null
            var score = 0
            tokens.forEach { t ->
                score += when {
                    title.startsWith(t) -> 0
                    title.contains(t) -> 1
                    section.contains(t) -> 2
                    else -> 3
                }
            }
            score to entry
        }
        .sortedBy { it.first }
        .map { it.second }
        .distinctBy { it.category to it.title.lowercase() }
        .take(80)
}

private fun highlighted(text: String, tokens: List<String>, color: Color) = buildAnnotatedString {
    if (tokens.isEmpty()) {
        append(text)
        return@buildAnnotatedString
    }
    val lower = text.lowercase()
    val marked = BooleanArray(text.length)
    tokens.forEach { t ->
        var from = 0
        while (true) {
            val at = lower.indexOf(t, from)
            if (at < 0) break
            for (i in at until (at + t.length).coerceAtMost(text.length)) marked[i] = true
            from = at + t.length
        }
    }
    var i = 0
    while (i < text.length) {
        val on = marked[i]
        var j = i
        while (j < text.length && marked[j] == on) j++
        if (on) withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(text.substring(i, j)) }
        else append(text.substring(i, j))
        i = j
    }
}

/**
 * Full screen search: type a setting NAME or a word of its DESCRIPTION; a result opens the page (and sub-tab) the setting lives on.
 * Styled to match the Home screen's expandable liquid-glass search bar, keeping the Settings sheet's glass backdrop.
 */
@Composable
internal fun SettingsSearchOverlay(
    visible: Boolean,
    lang: AppLanguage,
    isDark: Boolean,
    background: Color,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    onClose: () -> Unit,
    onOpenResult: (SettingsCategoryTab, Int?, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(150, easing = FastOutSlowInEasing))
    ) {
        var query by remember { mutableStateOf("") }
        val focusRequester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            delay(160)
            try {
                focusRequester.requestFocus()
                keyboard?.show()
            } catch (_: Throwable) {
            }
        }
        val tokens = remember(query) {
            query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        }
        val results = remember(query, lang) { searchSettings(query, lang) }
        val recommended = remember(lang) { recommendedSettings(lang) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                // Keeps the Settings Dashboard's own frosted liquid-glass background intact
                .background(background)
                .pointerInput(Unit) { detectTapGestures { } }
                .imePadding()
        ) {
            // Home-screen-style expandable sleek search bar sliding smoothly down below the header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateEnterExit(
                        enter = expandVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            expandFrom = Alignment.Top
                        ) + slideInVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) { -it } + fadeIn(tween(220, easing = FastOutSlowInEasing)),
                        exit = shrinkVertically(
                            animationSpec = tween(180, easing = FastOutLinearInEasing),
                            shrinkTowards = Alignment.Top
                        ) + slideOutVertically(
                            animationSpec = tween(180, easing = FastOutLinearInEasing)
                        ) { -it } + fadeOut(tween(150))
                    )
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp)
                    .liquidSearchSurface(RoundedCornerShape(18.dp), isDark, cardBg, borderColor)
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
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = if (lang == AppLanguage.HINDI) "नाम या विवरण से खोजें..." else "Search settings by name or description...",
                                fontSize = 13.sp,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = com.example.ui.theme.LocalAppFontFamily.current, fontSize = 13.5.sp, color = primaryText),
                            cursorBrush = SolidColor(AccentSkyBlue),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("settings_search_field")
                        )
                    }
                    if (query.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(primaryText.copy(alpha = 0.08f))
                                .testTag("settings_search_back")
                                .clickable { query = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear",
                                tint = primaryText.copy(alpha = 0.7f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(primaryText.copy(alpha = 0.08f))
                                .testTag("settings_search_back")
                                .clickable { keyboard?.hide(); onClose() },
                            contentAlignment = Alignment.Center
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close search",
                                tint = primaryText.copy(alpha = 0.7f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    VoiceSearchButton(onText = { query = it })
                }
            }

            when {
                tokens.isEmpty() -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(expressiveListSpacing(original = 6.dp))
                    ) {
                        item(key = "recommended_header") {
                            Text(
                                text = if (lang == AppLanguage.HINDI) "सुझाई गई सेटिंग्स" else "RECOMMENDED SETTINGS",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = AccentSkyBlue,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                        itemsIndexed(recommended, key = { _, e -> "rec|" + e.category.name + "|" + e.title }) { index, entry ->
                            SettingsSearchResultRow(
                                entry = entry,
                                lang = lang,
                                tokens = emptyList(),
                                index = index,
                                totalCount = recommended.size,
                                cardBg = cardBg,
                                borderColor = borderColor,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                onClick = {
                                    keyboard?.hide()
                                    onOpenResult(entry.category, entry.subTab, entry.title)
                                },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
                results.isEmpty() -> SettingsSearchMessage(
                    text = if (lang == AppLanguage.HINDI) "कोई सेटिंग नहीं मिली" else "No settings found",
                    color = secondaryText
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(expressiveListSpacing(original = 6.dp))
                ) {
                    itemsIndexed(results, key = { _, e -> e.category.name + "|" + e.title }) { index, entry ->
                        SettingsSearchResultRow(
                            entry = entry,
                            lang = lang,
                            tokens = tokens,
                            index = index,
                            totalCount = results.size,
                            cardBg = cardBg,
                            borderColor = borderColor,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            onClick = {
                                keyboard?.hide()
                                onOpenResult(entry.category, entry.subTab, entry.title)
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

private fun recommendedSettings(lang: AppLanguage): List<SettingsSearchEntry> = listOf(
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Audio Player Settings", "10s skip shortcuts, artwork swipe, lyrics & screen options", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "10s Skip Shortcuts (-10s / +10s)", "Show or hide rewind/forward skip buttons in Audio Player", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Swipe Artwork to Switch Track", "Slide left or right on album thumbnail for next/previous track", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "App Theme", "Theme palettes, custom gradients & dark/light appearance", subTab = 0),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Liquid Glass", "Glass blur, opacity, refraction & liquid controls", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Background Animation", "Animated liquid, aurora and particle page backdrops", subTab = 2),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Video mini player", "Keep video playing in a floating mini player when leaving"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Gesture Controls", "Double tap, single tap, volume & brightness swipe gestures"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Subtitles & Custom Fonts", "Preferred subtitle languages, styling and custom fonts"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Decoder & Hardware", "Smart Auto Playback & hardware acceleration modes")
)

@Composable
private fun SettingsSearchMessage(text: String, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 56.dp, start = 32.dp, end = 32.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Text(text = text, fontSize = 15.sp, color = color)
    }
}

@Composable
private fun SettingsSearchResultRow(
    entry: SettingsSearchEntry,
    lang: AppLanguage,
    tokens: List<String>,
    index: Int,
    totalCount: Int,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val position = com.example.ui.components.segmentPositionFor(index, totalCount)
    val shape = com.example.ui.components.rememberSegmentShape(position, originalCorner = 20.dp)
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index * 25L).coerceAtMost(250L))
        progress.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = progress.value
                translationY = (1f - progress.value) * 18.dp.toPx()
            }
            .clip(shape)
            .background(cardBg)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .animateContentSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(expressiveIconShape(CircleShape))
                .background(AccentSkyBlue.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            StyledIcon(
                drawableRes = entry.category.viauraIconRes,
                contentDescription = null,
                tint = primaryText,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = highlighted(entry.title, tokens, AccentSkyBlue),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = primaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (entry.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = highlighted(entry.description, tokens, AccentSkyBlue),
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    color = secondaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = entry.category.getTitle(lang),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AccentSkyBlue
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        StyledIcon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowForwardIos,
            contentDescription = null,
            tint = secondaryText,
            modifier = Modifier.size(14.dp)
        )
    }
}

/**
* Searchable list of the settings (name + description) per settings section. Generated from the settings screens;
* a search result opens the section the setting lives in.
*/
internal data class SettingsSearchEntry(
    val category: SettingsCategoryTab,
    val title: String,
    val description: String,
    val subTab: Int? = null
)

internal val SettingsSearchIndex: List<SettingsSearchEntry> = listOf(
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "App Theme", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Interface Appearance", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "UI Style (Original / Material 3)", "Switch between classic Original UI and Material 3 Expressive UI"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Display & Feel", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "AMOLED Black Mode", "Pure pitch-black (#000000) background for OLED power saving"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Use System Font", "Use device native typography across the interface"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Haptic Feedback", "Use subtle vibration feedback for key actions and interactions"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Display Zoom & Scale", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Application Scale / Zoom", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Controls Ui Glass Blur & Translucency", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "UI Glass Blur & Opacity", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Controls player buttons, menus, popups & panels", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "File Display & Badges", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Show Full Filename", "Display full video file extension and unaltered filenames in library"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Show 'NEW' Video Badge", "Highlight recently discovered videos with a vibrant NEW badge"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "'NEW' Badge Threshold", "Maximum age (in days) for a video to be marked as NEW"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Show Unplayed Badge on Folders", "Display number of unplayed videos on top of video folders"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Directory Navigation & Layout", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Auto-scroll to Last Played", "Automatically focus and center on the last played video when opening folders"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Path Compression in Tree", "Collapse single-child nested folders into compact combined nodes"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Dual-Pane View on Wide Displays", "Show folder list and media items side-by-side on tablets and foldables"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Watched Progress Threshold", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Watched Status Completion", "Percentage of video length after which it is marked as completed/watched"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Thumbnail Extraction", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Show Video Thumbnails", "Generate visual frame previews for videos in lists and grids"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Extraction Strategy", "Choose how thumbnail artwork is selected from the video"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Thumbnail Quality", "Resolution and cache density for image generation"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Thumbnail Interaction", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Tap Thumbnail to Multi-Select", "Tapping the thumbnail preview directly engages selection mode"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Bottom Bar Tab Visibility", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Videos / Home Tab", "Display primary video library and folders screen"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Audio / Music Tab", "Display dedicated music player and audio files tab"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Recently Played Tab", "Display playback history and quick resume section"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Custom Playlists Tab", "Display custom playlists and categorized series collections"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Network Tab", "Paste a link (YouTube and other supported sites, or a direct video URL) and play it in the player"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Downloads Tab", "Open your downloads directly from the bottom bar"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Transition Styles", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Player Controls Animation", "Style of on-screen controls overlay entrance and exit"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Video Player Enter Transition", "Visual motion when launching video playback from library"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Screen Transition Style", "Visual page transition when navigating between application views"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Tab Switch Animation", "Motion when switching between bottom or category tabs"),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Animation Speed Multiplier", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Global Motion Scale", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Scale duration of all UI animations across the app", ""),
    SettingsSearchEntry(SettingsCategoryTab.APPEARANCE, "Interface Language", ""),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Liquid Glass", ""),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Liquid Glass Sliders & Switches", "Sliders (video seek bar, audio seek bar, settings) and ON / OFF buttons become liquid glass. The filled part and the ON knob use your selected gradient colour"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Highlight Style", ""),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Look of the shiny glass border", ""),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Opacity", "Strength of the blurred picture behind the glass"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Blur", "How frosted the glass looks"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Tint Opacity", "Colour wash on top of the glass"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Refraction Height", "How far from the edge the glass bends the picture"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Refraction Amount", "How strongly the edge bends the picture"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Depth Effect", "Adds depth shading to the bent edge"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Chromatic Aberration", "Slight colour fringe at the glass edge"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Vibrancy", "Boosts the colours seen through the glass"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Saturation", "Colour intensity behind the glass"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Brightness", "Lighter or darker glass"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Contrast", "Difference between light and dark behind the glass"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Highlight Strength", "Brightness of the border light"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Highlight Width", "Thickness of the border"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Highlight Blur", "Softness / glow of the border"),
    SettingsSearchEntry(SettingsCategoryTab.LIQUID_GLASS, "Reset Liquid Glass options", "Restore the default glass look"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Playback Settings", ""),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Fast Seek Step", ""),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Gesture Sensitivity & Scaling", ""),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Player Action Notifications", ""),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Orientation", "Video playback orientation and screen lock behavior"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Save position on quit", "Resume video playback from last known position"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Close after the end of playback", "Automatically exit player when playback finishes"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Autoplay next video", "Play next video in folder or queue automatically"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Repeat playlist after last episode", "Restart the playlist from the first episode after the last episode finishes"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Enable next/previous navigation", "Show previous and next track controls on overlay"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Remember display brightness", "Restore individual screen brightness level for each session"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Auto Picture-in-Picture", "Switch to PiP mode automatically when minimizing player"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Video mini player", "Keep the video playing in a floating mini player (like audio) when you leave the player"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Keep screen on when paused", "Prevent display timeout while playback is paused"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Autoplay after screen unlock", "Resume playback automatically when device is unlocked"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Show Media Info in chooser", "Display audio and video technical codecs in track chooser"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Show system status bar with controls", "Display battery and time status bar when controls are visible"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Show navigation bar with controls", "Display Android navigation buttons when controls are visible"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Safe Area Window", "Pad player margins around notches and curved screen edges"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Reduce player animation", "Minimize motion effects for faster UI performance"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Show loading circle", "Display circular progress spinner during video loading"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Swap volume and brightness slider", "Swipe left for volume and right for brightness"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Show slider on opposite side", "Swipe on one side and the volume or brightness slider appears on the other side"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Single tap to play/pause when locked", "Tap anywhere on the locked screen to pause or resume playback; turn off for pure lock"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Show ripple when double tap seeking", "Display animated ripple indicator when double tapping"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Show seek time", "Display relative seek target timestamp during swipe gestures"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Show buffered range on seek bar", "Display cached playback buffer range on progress bar"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Use precise seeking", "Seek to exact requested frame rather than nearest keyframe"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Seekbar live thumbnail preview", "Show a rounded Liquid Glass live frame preview above the seekbar while sliding"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Custom skip duration", "Duration in seconds to jump when pressing skip buttons"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Use online skip markers", "Query online chapter and intro databases automatically"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Online marker provider", "Preferred service for fetching intro and outro timestamps"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Detect intro/outro from chapter titles", "Auto-identify openings and endings from embedded chapter titles"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Custom keywords for skipping openings", "Comma-separated keywords used to detect intro markers"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Custom keywords for skipping endings", "Comma-separated keywords used to detect ending markers"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Auto-skip intro", "Automatically jump past detected opening chapter segment"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Auto-skip outro", "Automatically jump to next episode when ending segment starts"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Image format", "Image file encoding format for captured frames"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Include subtitles in screenshots", "Burn visible subtitle text directly into captured images"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "Filename template", "Naming template pattern for saved screenshots"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "JPEG/WebP quality", "Compression quality level for lossy captures"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER, "PNG compression", "Compression level from 0 (fastest) to 9 (smallest file)"),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Audio & Sound", ""),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Preferred Audio Languages", ""),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Preferred languages", "Comma-separated codes (e.g. hin,eng,jpn). The first code has the highest priority and falls back sequentially."),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Apply to selected folder/videos only", ""),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Target Folders & Videos", ""),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Playback & Sound Processing", ""),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Enable audio pitch correction", "Preserves natural human vocal pitch when playing at high (0.25x - 4.0x) or slow speeds"),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Volume normalization", "Maintains consistent perceived loudness between different media and audio tracks dynamically"),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Remember selected audio track", "Saves manual audio track changes per video so your selection is restored next time"),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Background Audio", ""),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Background playback", "Continue playing audio when app is minimized or the screen is turned off"),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Audio Channels & Acoustics", ""),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Volume Amplification & Boost", "", subTab = 0),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Volume boost cap", "Maximum software amplification limit when swiping beyond standard volume", subTab = 0),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Audio Player Settings", "Dedicated settings for the full-screen music & audio player", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "10s Skip Shortcuts (-10s / +10s)", "Show or hide rewind and forward skip buttons on the audio player controls", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Skip Shortcut Duration", "Seconds to jump backward or forward when tapping audio skip buttons (5s, 10s, 15s, 30s)", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Instant Previous Track", "Jump straight to the previous song instead of restarting after 3 seconds", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Swipe Artwork to Switch Track", "Slide left or right on the album thumbnail to play next or previous track", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Double-Tap Artwork to Play / Pause", "Double tap the album thumbnail to quickly toggle playback", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Artwork Playing Pulse & Glow", "Animate album artwork scale and color-matched glow while playing", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Show Lyrics Swipe-Up Pill", "Display the 'Lyrics • Swipe Up' pill at the top of album artwork", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Auto-Open Lyrics on Play", "Automatically expand lyrics view when a track has available lyrics", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.AUDIO, "Keep Screen On (Audio Player)", "Prevent screen from sleeping while the full-screen audio player is open", subTab = 1),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Delete all custom fonts?", ""),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Subtitles & Custom Fonts", ""),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Subtitle Preferences", ""),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Preferred Subtitle Languages", "Subtitle languages ordered by priority (comma-separated)"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Apply to selected folder/videos only", "Restrict auto-selection rule to chosen directories instead of applying globally to all videos"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Target Folders & Videos", ""),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Dual subtitles", "Enable displaying primary and secondary subtitles simultaneously"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Signs & Songs subtitles", "Prioritize signs, songs, and forced narrative subtitle tracks"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Detect subtitles by filename", "Auto-detect external subtitle tracks matching video name"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Automatically load subtitles", "Auto-detect and load external subtitle tracks matching video name"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Override ASS/SSA subtitles", "Apply custom font styling and sizing to ASS/SSA subtitles"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Advanced ASS/SSA", "Edit each style of the current ASS/SSA subtitle individually (Player → Subtitle Style)"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Scale by window", "Scale subtitle font size proportionally with player window"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Show video-embedded fonts", "Show fonts extracted from the currently played video in subtitle font pickers"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Fonts directory", "Choose folder containing .ttf or .otf subtitle fonts"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Import font files", "Select one or more .ttf / .otf files directly"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Loaded fonts library", "Click to collapse font container"),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Loaded Font Repository", ""),
    SettingsSearchEntry(SettingsCategoryTab.SUBTITLES, "Reload fonts", "Rescan font directory and refresh loaded font list"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Decoder & Hardware", ""),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Hardware Acceleration", ""),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Render Engine", ""),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "libass Subtitle Renderer", "Pixel-perfect Aegisub styles, transforms & karaoke effects"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Embedded Font Extraction", "Loads custom fonts packed directly in MKV / MP4 containers"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Video Setting", "Live filters, color presets and video adjustments"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Xe Quality Profile", "One-tap Anime HD, Cinema 4K HDR, Ultra Clarity and Battery Saver presets"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Anime4K upscaling", "GPU shader that restores sharp lines and upscales anime / cartoons. Uses more battery."),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Deband", "Smooths colour banding in skies, gradients and dark scenes. Works on its own or together with Anime4K."),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "HDR / Dolby Vision tone-mapping", "BT.2390, Mobius and Hable tone-mapping for HDR video"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Deinterlace", "GPU edge-adaptive de-combing for interlaced MPEG-2 / TS / DVD video"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Smooth motion", "Uses more battery and GPU. Turns itself off for 4K and heavy videos"),
    SettingsSearchEntry(SettingsCategoryTab.DECODER, "Auto frame rate", "Matches the screen refresh rate to the video (24 / 25 / 30 / 60 fps) to reduce judder"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Gesture", ""),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Brightness gestures", "Swipe vertically on left side to adjust screen brightness"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Volume gestures", "Swipe vertically on right side to adjust media volume"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Swap volume and brightness slider", "Swipe left for volume and right for brightness"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Pinch to zoom", "Pinch with two fingers to zoom and scale video frame"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Pinch to zoom subtitles", "Pinch subtitle text with two fingers to resize"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Swipe subtitles to seek dialog", "Swipe subtitle area to open seek jump dialog"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Horizontal swipe to seek", "Swipe horizontally anywhere to seek forward or backward"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Swipe up in center for playlist", "Swipe upward from center of player to display playlist"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Horizontal swipe sensitivity", "Maximum seek jump percentage when swiping across the entire screen"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Hold for multi-x speed", "Long-press and hold screen to accelerate playback speed"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Hold speed multiplier", "Playback rate applied during long-press hold"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Dynamic Speed Overlay", "Display animated speed indicator badge during long-press"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Enable Double Tap", "Master toggle for all double tap gestures and shortcut actions"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Double tap seek duration", "Seconds to seek per double-tap gesture (1s, 5s, 10s, etc.)"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Double Tap Seek Area Width", "Horizontal width percentage of double-tap trigger zones"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Double tap (left)", "Action triggered by double tapping left side of screen"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Double tap (center)", "Action triggered by double tapping center of screen"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Double tap (right)", "Action triggered by double tapping right side of screen"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Enable Single Tap", "Master toggle for single tap zone gestures and shortcut actions"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Single tap seek duration", "Seconds to seek per single-tap gesture (1s, 5s, 10s, etc.)"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Single Tap Seek Area Width", "Horizontal width percentage of single-tap trigger zones"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Single tap (left)", "Action triggered by single tapping left side of screen"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Single tap (center)", "Action triggered by single tapping center of screen"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Single tap (right)", "Action triggered by single tapping right side of screen"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Hold and drag moves subtitles", "Long press on subtitle text and drag to reposition on screen"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Swipe on subtitle jumps between subtitles", "Touch the subtitle area and swipe left for the previous subtitle or right for the next one; swiping elsewhere still seeks the video"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Previous", "Enable gesture or media button for previous item"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Play/Pause", "Enable gesture or media button for toggle play/pause"),
    SettingsSearchEntry(SettingsCategoryTab.GESTURES, "Next", "Enable gesture or media button for next item"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Player Layout", ""),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Control Layout Customizer", ""),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Seekbar Style", ""),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Portrait playback buttons", "Position of play/pause and skip buttons in portrait orientation"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Landscape playback buttons", "Position of play/pause and skip buttons in landscape orientation"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Hide player buttons background", "Hide the background of all player control buttons"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Always use dark player button backgrounds", "Keep player control button backgrounds dark in light, dark, and automatic themes"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Hide player control time", "Inactivity timeout before video controls automatically hide"),
    SettingsSearchEntry(SettingsCategoryTab.PLAYER_LAYOUT, "Time + Network clock", "Format of top header clock and status indicators"),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Language", "Media providers first look for a server of this language. If the video already plays, its audio track and subtitle of this language are selected automatically."),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Auto-select subtitle", "Also select the subtitle track of the chosen language when the video has one."),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Video quality", "Providers play the stream of this quality directly. If it is not offered, the closest quality is used."),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Download quality", "This quality is already selected when the download sheet opens. You can still change it for a single download."),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Installation", ""),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Release channel", "Stable is the tested release; Nightly gets site fixes first. Applies to the next update."),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Enable HLS streaming proxy", "Normalize adaptive HLS manifests and handle split audio/video streams"),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Download Media Subtitles", "Automatically extract and load physical subtitle tracks from supported URLs."),
    SettingsSearchEntry(SettingsCategoryTab.NETWORK, "Include Auto-Generated Subtitles", "Fetch auto-caption tracks (e.g. YouTube Speech-to-Text) when regular subs are absent."),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Block List Selection", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Toggle All", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "No video folders detected", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "No audio folders detected", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Block List", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Select Folders to Block", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Currently Blocked", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Private Vault", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Tap to set up password", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Set Up Private Vault", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Unlock Vault with Password", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Select Folders for Vault", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Hashed with PBKDF2. Required to unlock private files.", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Security Question (for recovery)", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Create Vault", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Unlock Private Vault", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Enter password or answer security question.", ""),
    SettingsSearchEntry(SettingsCategoryTab.FOLDERS, "Unlock Vault", ""),
    SettingsSearchEntry(SettingsCategoryTab.ADVANCED, "Backup & Restore", ""),
    SettingsSearchEntry(SettingsCategoryTab.ADVANCED, "Export Settings", "Export settings to an XML file"),
    SettingsSearchEntry(SettingsCategoryTab.ADVANCED, "Import Settings", "Import settings from an XML file"),
    SettingsSearchEntry(SettingsCategoryTab.ABOUT, "Support & Contribution", "UPI ID"),
    SettingsSearchEntry(SettingsCategoryTab.ABOUT, "Device & System Specifications", ""),
    SettingsSearchEntry(SettingsCategoryTab.ABOUT, "Display Specifications", ""),
    SettingsSearchEntry(SettingsCategoryTab.ABOUT, "Audio Hardware & Codecs", ""),
    SettingsSearchEntry(SettingsCategoryTab.ABOUT, "Media Player Core Engines", ""),
)
