package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontWeight
import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.MangaBubble
import com.example.ai.MangaFontStyle
import com.example.player.SubtitleFontManager
import com.example.ui.theme.LocalAppFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scroll-locked & zoom-locked non-destructive translation overlay: the old lettering is wiped and the
 * translation is typeset directly on the page, sized to the bubble, in the font chosen in AI settings.
 * Feature: Manga reader. Entry point: MangaPageViews.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */
private class Lettering(val bubble: CleanedBubble, val layout: StaticLayout, val x: Float, val y: Float)

@Composable
private fun rememberMangaTypeface(context: Context, style: MangaFontStyle): Typeface {
    val resolver = LocalFontFamilyResolver.current
    val appFamily = LocalAppFontFamily.current
    val app = resolver.resolve(appFamily, FontWeight.Bold).value as? Typeface ?: Typeface.DEFAULT_BOLD
    return remember(style, app) {
        when (style) {
            MangaFontStyle.APP -> app
            MangaFontStyle.COMIC -> Typeface.create("casual", Typeface.BOLD)
            MangaFontStyle.CLEAN -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            MangaFontStyle.SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            MangaFontStyle.SUBTITLE -> runCatching {
                SubtitleFontManager.getSelectedFontFile(context)?.let { Typeface.createFromFile(it) }
            }.getOrNull() ?: app
        }
    }
}

private fun buildLayout(text: String, paint: TextPaint, width: Int): StaticLayout =
    StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setIncludePad(false)
        .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
        .build()

/** Largest size at which the whole text fits without splitting a word; never truncates. */
private fun typeset(bubble: CleanedBubble, scale: Float, typeface: Typeface, textScale: Float): Lettering {
    val room = bubble.textRect
    val width = (room.width() * scale).toInt().coerceAtLeast(8)
    val height = room.height() * scale
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { this.typeface = typeface }
    // scripts written without spaces may break anywhere
    val words = bubble.text.split(Regex("\\s+")).filter { w -> w.none { it.code in 0x0E00..0x0E7F || it.code in 0x3000..0x9FFF } }
    var low = 4f
    var high = (bubble.lineHeight * scale * 1.15f * textScale).coerceAtLeast(low)
    repeat(9) {
        val mid = (low + high) / 2f
        paint.textSize = mid
        val fits = words.all { paint.measureText(it) <= width } && buildLayout(bubble.text, paint, width).height <= height
        if (fits) low = mid else high = mid
    }
    paint.textSize = low
    val layout = buildLayout(bubble.text, paint, width)
    return Lettering(bubble, layout, room.left * scale, room.top * scale + (height - layout.height) / 2f)
}

/**
 * Draws every translated bubble anchored to normalized image coordinates (0..1) inside [imageWidthPx] x [imageHeightPx].
 * Placed inside the same zoomed/scrolled container as the manga page image so the text stays locked in place.
 */
@Composable
internal fun MangaTranslationBubbleOverlay(
    context: Context,
    bubbles: List<MangaBubble>,
    slices: List<Bitmap>,
    imageLeftPx: Float = 0f,
    imageTopPx: Float = 0f,
    imageWidthPx: Float,
    imageHeightPx: Float,
    greyscale: Boolean = false
) {
    if (bubbles.isEmpty() || slices.isEmpty() || imageWidthPx <= 4f || imageHeightPx <= 4f) return
    val style = remember(bubbles) { AiFeaturesSettingsStore.loadMangaStyle(context) }
    val typeface = rememberMangaTypeface(context, style.font)
    val cleaned by produceState(emptyList<CleanedBubble>(), bubbles, slices) {
        value = withContext(Dispatchers.Default) { cleanMangaBubbles(slices, bubbles) }
    }
    val scale = imageWidthPx / slices.first().width.coerceAtLeast(1)
    val lettering = remember(cleaned, scale, typeface, style.textScale) {
        cleaned.map { typeset(it, scale, typeface, style.textScale) }
    }
    val patchPaint = remember(greyscale) {
        Paint(Paint.FILTER_BITMAP_FLAG).apply {
            if (greyscale) colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
    }

    Canvas(Modifier.fillMaxSize()) {
        drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            canvas.save()
            canvas.translate(imageLeftPx, imageTopPx)
            // wipe everything first so one bubble's patch never covers another's new text
            lettering.forEach {
                val r = it.bubble.patchRect
                canvas.drawBitmap(it.bubble.patch, null, RectF(r.left * scale, r.top * scale, r.right * scale, r.bottom * scale), patchPaint)
            }
            lettering.forEach { item ->
                val bg = item.bubble.background
                val light = 0.299 * (bg shr 16 and 255) + 0.587 * (bg shr 8 and 255) + 0.114 * (bg and 255) >= 135
                val ink = if (light) 0xFF111111.toInt() else 0xFFF8F8F8.toInt()
                val paint = item.layout.paint
                canvas.save()
                canvas.translate(item.x, item.y)
                if (item.bubble.onArt) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeJoin = Paint.Join.ROUND
                    paint.strokeWidth = paint.textSize * 0.22f
                    paint.color = if (light) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
                    item.layout.draw(canvas)
                }
                paint.style = Paint.Style.FILL
                paint.color = ink
                item.layout.draw(canvas)
                canvas.restore()
            }
            canvas.restore()
        }
    }
}
