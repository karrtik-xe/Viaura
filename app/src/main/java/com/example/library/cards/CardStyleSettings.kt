package com.example.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentGradient

/**
 * Settings > Appearance > Display & Feel > Remove Card UI.
 * ON = folder / video rows lose their card (fill, border, shadow, watched-progress fill): only the thumbnail and the
 * text stay, drawn straight on the page, so the background animation shows through cleanly. The watched / played
 * progress then shows as a thin bar on the thumbnail (see ThumbnailPlayedProgress.kt).
 * Snapshot-state backed, so every card recomposes the moment the switch is flipped.
 */
object CardStyleSettings {
    private const val PREFS = "viaura_card_style"
    private const val KEY_REMOVE = "remove_card_ui"
    private var appContext: Context? = null
    private val removeState = mutableStateOf(false)

    val removeCards: Boolean get() = removeState.value

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        removeState.value = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_REMOVE, false)
    }

    fun setRemoveCards(value: Boolean) {
        removeState.value = value
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_REMOVE, value)?.apply()
    }
}

/**
 * Applies [block] (the card fill / border / shadow) unless Remove Card UI is ON.
 * A selected card keeps its look so the selection stays visible.
 * With the card removed the row is still clipped to [shape] (the shape the card had), so the touch ripple that the
 * click modifier after it draws has the same rounded corners instead of a sharp rectangle.
 * Inline on purpose: the block may call composable modifiers such as liquidGlassOr.
 */
inline fun Modifier.cardSurface(
    keepWhenSelected: Boolean = false,
    shape: Shape = RoundedCornerShape(16.dp),
    block: Modifier.() -> Modifier
): Modifier =
    if (CardStyleSettings.removeCards && !keepWhenSelected) this.clip(shape) else this.block()

/**
 * Draws an unclipped gradient selection frame and soft translucent wash matching [shape]
 * cleanly in both normal and Remove Card UI modes.
 */
@Composable
fun Modifier.selectionFrame(
    isSelected: Boolean,
    shape: Shape,
    isDark: Boolean,
    strokeWidth: Dp = 2.5.dp
): Modifier {
    if (!isSelected) return this
    val tintFill = if (isDark) Color(0xFF1E1B4B).copy(alpha = 0.42f) else Color(0xFFEEF2FF).copy(alpha = 0.62f)
    val washAlpha = if (CardStyleSettings.removeCards) {
        if (isDark) 0.16f else 0.12f
    } else {
        if (isDark) 0.12f else 0.08f
    }
    return this
        .clip(shape)
        .then(if (CardStyleSettings.removeCards) Modifier.background(tintFill, shape) else Modifier)
        .background(AccentGradient, shape, alpha = washAlpha)
        .border(strokeWidth, AccentGradient, shape)
}

/** Compact animated gradient checkmark badge for multi-selected list & grid cards. */
@Composable
fun SelectionCheckBadge(
    visible: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.72f),
        exit = fadeOut() + scaleOut(targetScale = 0.72f),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(AccentGradient)
                .border(1.5.dp, Color.White.copy(alpha = 0.90f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Selected",
                tint = Color.White,
                modifier = Modifier.size(size * 0.60f)
            )
        }
    }
}

/** Size factor of the folder icon / Online logos: +5 % while Remove Card UI is ON, normal (1f) when OFF. */
fun cardlessIconScale(): Float = if (CardStyleSettings.removeCards) 1.05f else 1f

/**
 * Info chips (video count, storage, quality, duration, date ...) are drawn slightly see-through so the animated
 * background shows behind them. Works for the fill and the outline colour of a chip.
 */
fun chipTone(color: Color): Color = color.copy(alpha = color.alpha * 0.55f)

/**
 * Fill of a card while Remove Card UI is OFF: about 40 % see-through, so the animated background still shows
 * clearly behind the card.
 */
fun cardTone(color: Color): Color = color.copy(alpha = color.alpha * 0.6f)
