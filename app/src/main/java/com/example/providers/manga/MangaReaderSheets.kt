package com.example.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentSkyBlue
import kotlin.math.roundToInt

/*
 * Manga reader bottom sheets (settings, chapters, comments) on the video player's sheet.
 * Feature: Manga reader. Entry point: MangaChapterReader.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

@Composable
private fun MangaSheet(key: String, title: String, landscape: Boolean, transparency: Float, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    PlayerGlassModalSheet(
        panelKey = key,
        title = title,
        isLandscape = landscape,
        heightFraction = 0.62f,
        glassBlurTransparency = transparency,
        onDismissRequest = onDismiss,
        content = content
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = SecondaryTextColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
}

@Composable
private fun Choice(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(if (selected) ActiveItemBg else SheetButtonBgColor)
            .border(0.8.dp, if (selected) AccentSkyBlue.copy(alpha = 0.6f) else Color.Transparent, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) AccentSkyBlue else NormalItemColor, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun <T> Choices(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, label) -> Choice(label, value == selected, Modifier.weight(1f)) { onSelect(value) } }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = NormalItemColor, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        ViauraSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Stepper(value: Int, range: IntRange, step: Int, default: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Choice("−", false, Modifier.weight(1f)) { onChange((value - step).coerceIn(range)) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text("$value", color = NormalItemColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Choice("+", false, Modifier.weight(1f)) { onChange((value + step).coerceIn(range)) }
        Choice("Reset", false, Modifier.weight(1f)) { onChange(default) }
    }
}

@Composable
internal fun MangaSettingsSheet(
    settings: MangaReaderSettings,
    landscape: Boolean,
    transparency: Float,
    onChange: (MangaReaderSettings) -> Unit,
    onResetZoom: () -> Unit,
    onDismiss: () -> Unit
) {
    MangaSheet("manga_settings", "Settings", landscape, transparency, onDismiss) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            val vertical = settings.direction == MangaDirection.VERTICAL
            SectionLabel("READING DIRECTION")
            Choices(
                listOf(MangaDirection.LTR to "→ Left to right", MangaDirection.RTL to "← Right to left", MangaDirection.VERTICAL to "↓ Vertical"),
                settings.direction
            ) { onChange(settings.copy(direction = it)) }

            if (vertical) {
                SectionLabel("STRIP MARGIN")
                Stepper(settings.stripMargin, 0..48, 4, 0) { onChange(settings.copy(stripMargin = it)) }
                SectionLabel("AUTO-SCROLL MODE")
                Choices(listOf(false to "Continuous", true to "Step"), settings.autoScrollStep) { onChange(settings.copy(autoScrollStep = it)) }
                if (settings.autoScrollStep) {
                    SectionLabel("STEP EVERY (SECONDS)")
                    Stepper(settings.autoAdvanceSec, 2..60, 1, 8) { onChange(settings.copy(autoAdvanceSec = it)) }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ViauraSlider(
                            value = settings.autoScrollSpeed.toFloat(),
                            onValueChange = { onChange(settings.copy(autoScrollSpeed = it.roundToInt())) },
                            valueRange = 20f..600f,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("${settings.autoScrollSpeed} px/s", color = NormalItemColor, fontSize = 12.sp)
                    }
                }
            }
            // page options also apply to the landscape book spread
            if (!vertical || settings.landscapeSpread) {
                SectionLabel("PAGE LAYOUT")
                Choices(listOf(false to "Single", true to "Double"), settings.doublePage) { onChange(settings.copy(doublePage = it)) }
                SectionLabel("PAGE TRANSITIONS")
                SwitchRow("Use slide effect", settings.slideEffect) { onChange(settings.copy(slideEffect = it)) }
                if (!vertical) {
                    SectionLabel("AUTO-ADVANCE (SECONDS)")
                    Stepper(settings.autoAdvanceSec, 2..60, 1, 8) { onChange(settings.copy(autoAdvanceSec = it)) }
                }
            }

            SectionLabel("PROGRESS BAR")
            Choices(
                listOf(
                    MangaProgressBar.LEFT to "Left", MangaProgressBar.TOP to "Top", MangaProgressBar.BOTTOM to "Bottom",
                    MangaProgressBar.RIGHT to "Right", MangaProgressBar.NONE to "Off"
                ),
                settings.progressBar
            ) { onChange(settings.copy(progressBar = it)) }
            SectionLabel("PRELOAD IMAGES")
            Choices(listOf(false to "Preload some", true to "Preload all"), settings.preloadAll) { onChange(settings.copy(preloadAll = it)) }
            SectionLabel("HIDE CONTROLS")
            Choices(listOf(false to "Single tap", true to "Double tap"), settings.hideOnDoubleTap) { onChange(settings.copy(hideOnDoubleTap = it)) }
            SwitchRow("Greyscale pages", settings.greyscale) { onChange(settings.copy(greyscale = it)) }

            SectionLabel("MORE")
            SwitchRow("Book spread in landscape", settings.landscapeSpread) { onChange(settings.copy(landscapeSpread = it)) }
            SwitchRow("Keep screen on", settings.keepScreenOn) { onChange(settings.copy(keepScreenOn = it)) }
            SwitchRow("Volume keys turn pages", settings.volumeKeys) { onChange(settings.copy(volumeKeys = it)) }
            SectionLabel("BACKGROUND")
            Choices(
                listOf(MangaBackground.BLACK to "Black", MangaBackground.GREY to "Grey", MangaBackground.WHITE to "White", MangaBackground.AMBIENCE to "Ambience"),
                settings.background
            ) { onChange(settings.copy(background = it)) }
            SwitchRow("Custom brightness", settings.brightness >= 0f) { onChange(settings.copy(brightness = if (it) 0.5f else -1f)) }
            if (settings.brightness >= 0f) {
                ViauraSlider(value = settings.brightness, onValueChange = { onChange(settings.copy(brightness = it)) }, valueRange = 0.02f..1f)
            }
            Spacer(Modifier.height(12.dp))
            Choice("Reset Zoom", false, Modifier.fillMaxWidth()) { onResetZoom(); onDismiss() }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun MangaChaptersSheet(
    titles: List<String>,
    current: Int,
    landscape: Boolean,
    transparency: Float,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    MangaSheet("manga_chapters", "Chapters (${titles.size})", landscape, transparency, onDismiss) {
        LazyColumn(
            state = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0)),
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp)
        ) {
            itemsIndexed(titles) { idx, label ->
                val active = idx == current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) ActiveItemBg else SheetButtonBgColor)
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StyledIcon(R.drawable.viaura_manga_chapter, null, tint = if (active) AccentSkyBlue else SecondaryTextColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    androidx.compose.material3.Text(label, color = if (active) AccentSkyBlue else NormalItemColor, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (active) Text("Reading", color = AccentSkyBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun MangaCommentsSheet(comments: List<String>, landscape: Boolean, transparency: Float, onDismiss: () -> Unit) {
    MangaSheet("manga_comments", "Comments (${comments.size})", landscape, transparency, onDismiss) {
        if (comments.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                Text("This provider does not include chapter comments.", color = SecondaryTextColor, fontSize = 13.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                itemsIndexed(comments) { _, c ->
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SheetButtonBgColor).padding(12.dp)) {
                        androidx.compose.material3.Text(c, color = NormalItemColor, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
