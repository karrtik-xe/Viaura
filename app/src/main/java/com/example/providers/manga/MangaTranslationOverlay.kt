package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.MangaBubble
import com.example.player.SubtitleFontManager
import com.example.ui.theme.LocalAppFontFamily
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Scroll-locked & zoom-locked non-destructive speech bubble translation overlay.
 * Renders directly over the page image's exact bounds using the user's selected subtitle font.
 * Feature: Manga reader. Entry point: MangaPageViews.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

@Composable
internal fun rememberMangaSubtitleFontFamily(context: Context): FontFamily {
    val fallback = LocalAppFontFamily.current
    val fontPath = remember(context) { runCatching { SubtitleFontManager.getSelectedFontFile(context)?.absolutePath }.getOrNull() }
    return remember(fontPath, fallback) {
        if (fontPath.isNullOrBlank()) fallback
        else runCatching { FontFamily(Typeface.createFromFile(fontPath)) }.getOrDefault(fallback)
    }
}

private data class BubbleColors(val background: Color, val text: Color)

/** Samples interior border pixels from already-decoded bitmap slices to match bubble fill cleanly. */
private fun sampleBubbleColors(slices: List<Bitmap>, b: MangaBubble): BubbleColors {
    if (slices.isEmpty()) return BubbleColors(Color(0xF5FFFFFF), Color(0xFF111827))
    val totalH = slices.sumOf { it.height }.coerceAtLeast(1)
    val width = slices.first().width.coerceAtLeast(1)

    fun pixelAt(nx: Float, ny: Float): Int? {
        val x = (nx * width).toInt().coerceIn(0, width - 1)
        val gy = (ny * totalH).toInt().coerceIn(0, totalH - 1)
        var acc = 0
        for (slice in slices) {
            if (gy < acc + slice.height) {
                return runCatching { slice.getPixel(x, (gy - acc).coerceIn(0, slice.height - 1)) }.getOrNull()
            }
            acc += slice.height
        }
        return null
    }

    val insetX = (b.x2 - b.x1) * 0.08f
    val insetY = (b.y2 - b.y1) * 0.08f
    val points = listOf(
        (b.x1 + insetX) to (b.y1 + insetY),
        (b.x2 - insetX) to (b.y1 + insetY),
        (b.x1 + insetX) to (b.y2 - insetY),
        (b.x2 - insetX) to (b.y2 - insetY),
        ((b.x1 + b.x2) * 0.5f) to (b.y1 + insetY),
        ((b.x1 + b.x2) * 0.5f) to (b.y2 - insetY),
        (b.x1 + insetX) to ((b.y1 + b.y2) * 0.5f),
        (b.x2 - insetX) to ((b.y1 + b.y2) * 0.5f)
    )
    val samples = points.mapNotNull { (px, py) -> pixelAt(px, py) }
    if (samples.isEmpty()) return BubbleColors(Color(0xF5FFFFFF), Color(0xFF111827))

    var rSum = 0; var gSum = 0; var bSum = 0
    val luminances = samples.map { c ->
        val r = android.graphics.Color.red(c)
        val g = android.graphics.Color.green(c)
        val bl = android.graphics.Color.blue(c)
        0.299 * r + 0.587 * g + 0.114 * bl to c
    }.sortedBy { it.first }
    // Take brighter half for white bubbles or darker half for dark narration boxes.
    val medianLum = luminances[luminances.size / 2].first
    val chosen = if (medianLum >= 128.0) {
        luminances.drop(luminances.size / 2).map { it.second }
    } else {
        luminances.take((luminances.size + 1) / 2).map { it.second }
    }
    chosen.forEach { c ->
        rSum += android.graphics.Color.red(c)
        gSum += android.graphics.Color.green(c)
        bSum += android.graphics.Color.blue(c)
    }
    val n = chosen.size.coerceAtLeast(1)
    val r = rSum / n
    val g = gSum / n
    val bl = bSum / n
    val lum = 0.299 * r + 0.587 * g + 0.114 * bl
    val bg = Color(r / 255f, g / 255f, bl / 255f, 0.96f)
    val fg = if (lum >= 135.0) Color(0xFF111827) else Color(0xFFF8FAFC)
    return BubbleColors(bg, fg)
}

/**
 * Draws every translated bubble anchored to normalized image coordinates (0..1) inside [imageWidthPx] x [imageHeightPx].
 * Placed inside the same zoomed/scrolled container as the manga page image so bubbles stay locked in place.
 */
@Composable
internal fun MangaTranslationBubbleOverlay(
    context: Context,
    bubbles: List<MangaBubble>,
    slices: List<Bitmap>,
    imageLeftPx: Float = 0f,
    imageTopPx: Float = 0f,
    imageWidthPx: Float,
    imageHeightPx: Float
) {
    if (bubbles.isEmpty() || imageWidthPx <= 4f || imageHeightPx <= 4f) return
    val density = LocalDensity.current
    val fontFamily = rememberMangaSubtitleFontFamily(context)
    val colorsList = remember(bubbles, slices) {
        bubbles.map { sampleBubbleColors(slices, it) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        bubbles.forEachIndexed { index, b ->
            val rawW = (b.x2 - b.x1) * imageWidthPx
            val rawH = (b.y2 - b.y1) * imageHeightPx
            if (rawW < 10f || rawH < 10f) return@forEachIndexed
            val padX = (rawW * 0.06f).coerceIn(2f, 12f)
            val padY = (rawH * 0.05f).coerceIn(2f, 10f)
            val leftPx = (imageLeftPx + b.x1 * imageWidthPx - padX).coerceAtLeast(imageLeftPx)
            val topPx = (imageTopPx + b.y1 * imageHeightPx - padY).coerceAtLeast(imageTopPx)
            val boxW = (rawW + padX * 2f).coerceAtMost(imageLeftPx + imageWidthPx - leftPx).coerceAtLeast(16f)
            val boxH = (rawH + padY * 2f).coerceAtMost(imageTopPx + imageHeightPx - topPx).coerceAtLeast(16f)
            val colors = colorsList[index]

            val widthDp = with(density) { boxW.toDp() }
            val heightDp = with(density) { boxH.toDp() }
            val cornerDp = (minOf(widthDp, heightDp) * 0.28f).coerceIn(6.dp, 20.dp)

            BoxWithConstraints(
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                    .size(width = widthDp, height = heightDp)
                    .clip(RoundedCornerShape(cornerDp))
                    .background(colors.background)
                    .padding(horizontal = 3.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                val wPx = with(density) { maxWidth.toPx() }.coerceAtLeast(12f)
                val hPx = with(density) { maxHeight.toPx() }.coerceAtLeast(12f)
                val charCount = b.translated.length.coerceAtLeast(1)
                // Estimate readable font size that fits comfortably inside the bubble area.
                val areaBasedSp = sqrt((wPx * hPx) / (charCount * 0.92f)) / density.fontScale.coerceAtLeast(0.8f)
                val maxSp = with(density) { (hPx * 0.42f).toSp().value }.coerceIn(9f, 18f)
                val fittedSp = areaBasedSp.coerceIn(7.5f, maxSp)
                val estCharsPerLine = (wPx / (fittedSp * 0.56f * density.density)).coerceAtLeast(1f)
                val estLines = ceil(charCount / estCharsPerLine).toInt().coerceAtLeast(1)
                val lineHeightSp = (fittedSp * 1.18f).coerceAtLeast(9f)
                val maxLines = (hPx / (lineHeightSp * density.density)).toInt().coerceAtLeast(estLines.coerceAtMost(10))

                Text(
                    text = b.translated,
                    color = colors.text,
                    fontFamily = fontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = fittedSp.sp,
                    lineHeight = lineHeightSp.sp,
                    textAlign = TextAlign.Center,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
