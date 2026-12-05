package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentSkyBlue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A search result of the Settings dashboard opens its page, scrolls to the exact setting and blinks it once.
 * The rows mark themselves with [settingsAnchor] (matched by their title).
 */
@Stable
internal class SettingsSearchFocus {
    /** Title of the setting to show; null when nothing is requested. */
    var target by mutableStateOf<String?>(null)
    /** The page (category) the setting lives on. */
    var targetTab by mutableStateOf<SettingsCategoryTab?>(null)
    var token by mutableIntStateOf(0)
    /** The page has scrolled the setting into view: the blink may start. */
    var scrolled by mutableStateOf(false)
    var matchedTopPx by mutableFloatStateOf(Float.NaN)
    var matchedHeightPx by mutableFloatStateOf(0f)
    var viewportTopPx by mutableFloatStateOf(0f)
    var viewportHeightPx by mutableFloatStateOf(0f)

    fun request(title: String, tab: SettingsCategoryTab) {
        scrolled = false
        matchedTopPx = Float.NaN
        targetTab = if (tab == SettingsCategoryTab.LIQUID_GLASS) SettingsCategoryTab.APPEARANCE else tab
        target = title
        token++
    }

    fun clear() {
        target = null
        targetTab = null
        scrolled = false
        matchedTopPx = Float.NaN
    }
}

internal val LocalSettingsSearchFocus = compositionLocalOf<SettingsSearchFocus?> { null }

private fun normalizeSettingTitle(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

/** Marks a settings row (or section header) so a search result can scroll to it and blink it. No effect when it is not the target. */
@Composable
internal fun Modifier.settingsAnchor(title: String): Modifier {
    val focus = LocalSettingsSearchFocus.current ?: return this
    val target = focus.target ?: return this
    if (normalizeSettingTitle(title) != normalizeSettingTitle(target)) return this
    val blink = remember(focus.token) { Animatable(0f) }
    LaunchedEffect(focus.token) {
        // wait (at most 4 s) until the page has scrolled here, then ONE blink of the selection highlight
        withTimeoutOrNull(4000L) { snapshotFlow { focus.scrolled }.first { it } }
        blink.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        blink.animateTo(0f, tween(700, easing = FastOutSlowInEasing))
        focus.clear()
    }
    return this
        .onGloballyPositioned {
            focus.matchedTopPx = it.positionInRoot().y
            focus.matchedHeightPx = it.size.height.toFloat()
        }
        .drawWithContent {
            drawContent()
            val a = blink.value
            if (a > 0f) {
                val r = CornerRadius(14.dp.toPx())
                drawRoundRect(color = AccentSkyBlue.copy(alpha = 0.30f * a), cornerRadius = r)
                drawRoundRect(color = AccentSkyBlue.copy(alpha = 0.95f * a), cornerRadius = r, style = Stroke(2.dp.toPx()))
            }
        }
}
