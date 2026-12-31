package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.util.media.MediaStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * Ambience background of the manga reader: a soft, dimmed copy of the page fills the empty screen around it and
 * cross-fades into the next page as you swipe or scroll. Tiny software-blurred bitmaps, so it works on every Android.
 * Feature: Manga reader. Entry point: MangaChapterReader.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

private const val AMBIENCE_WIDTH = 48

/** [position] is the fractional list item / spread on screen; item i starts at page i * [stride]. */
@Composable
internal fun MangaAmbienceLayer(
    context: Context,
    pages: List<MediaStream>,
    widthPx: Int,
    stride: Int,
    greyscale: Boolean,
    position: () -> Float
) {
    val soft = remember(pages) { mutableStateMapOf<String, ImageBitmap>() }
    val read by rememberUpdatedState(position)
    val base by remember { derivedStateOf { floor(read()).toInt().coerceAtLeast(0) } }

    LaunchedEffect(pages, base, stride, widthPx) {
        for (item in listOf(base, base + 1, base - 1, base + 2)) {
            val page = pages.getOrNull(item * stride) ?: continue
            if (soft.containsKey(page.link)) continue
            val slices = peekMangaPage(page.link, widthPx) ?: loadMangaPage(context, page, widthPx) ?: continue
            val small = withContext(Dispatchers.Default) { runCatching { softCopy(slices) }.getOrNull() } ?: continue
            soft[page.link] = small
        }
    }

    val filter = remember(greyscale) {
        if (greyscale) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null
    }
    Canvas(Modifier.fillMaxSize()) {
        // read while drawing only: swiping does not recompose anything
        val fraction = (read() - base).coerceIn(0f, 1f)
        val from = pages.getOrNull(base * stride)?.let { soft[it.link] }
        val to = pages.getOrNull((base + 1) * stride)?.let { soft[it.link] }
        if (from != null) fillWith(from, 1f, filter)
        if (to != null && fraction > 0.001f) fillWith(to, fraction, filter)
        drawRect(Color.Black.copy(alpha = 0.30f))
    }
}

private fun DrawScope.fillWith(image: ImageBitmap, alpha: Float, filter: ColorFilter?) {
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val w = (image.width * scale).roundToInt()
    val h = (image.height * scale).roundToInt()
    drawImage(
        image = image,
        dstOffset = IntOffset(((size.width - w) / 2f).roundToInt(), ((size.height - h) / 2f).roundToInt()),
        dstSize = IntSize(w, h),
        alpha = alpha,
        colorFilter = filter,
        filterQuality = FilterQuality.Low
    )
}

private fun softCopy(slices: List<Bitmap>): ImageBitmap {
    val width = slices.first().width
    val height = slices.sumOf { it.height }
    val outHeight = (AMBIENCE_WIDTH * height / width).coerceIn(8, 160)
    val out = Bitmap.createBitmap(AMBIENCE_WIDTH, outHeight, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    canvas.drawColor(android.graphics.Color.BLACK)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    var y = 0
    slices.forEach { slice ->
        val top = y * outHeight.toFloat() / height
        y += slice.height
        canvas.drawBitmap(slice, null, RectF(0f, top, AMBIENCE_WIDTH.toFloat(), y * outHeight.toFloat() / height), paint)
    }
    val pixels = IntArray(AMBIENCE_WIDTH * outHeight)
    out.getPixels(pixels, 0, AMBIENCE_WIDTH, 0, 0, AMBIENCE_WIDTH, outHeight)
    repeat(2) {
        boxBlur(pixels, AMBIENCE_WIDTH, outHeight, horizontal = true)
        boxBlur(pixels, AMBIENCE_WIDTH, outHeight, horizontal = false)
    }
    out.setPixels(pixels, 0, AMBIENCE_WIDTH, 0, 0, AMBIENCE_WIDTH, outHeight)
    return out.asImageBitmap()
}

private fun boxBlur(pixels: IntArray, w: Int, h: Int, horizontal: Boolean, radius: Int = 3) {
    val source = pixels.copyOf()
    for (y in 0 until h) for (x in 0 until w) {
        var r = 0
        var g = 0
        var b = 0
        for (d in -radius..radius) {
            val sx = if (horizontal) (x + d).coerceIn(0, w - 1) else x
            val sy = if (horizontal) y else (y + d).coerceIn(0, h - 1)
            val c = source[sy * w + sx]
            r += c shr 16 and 0xFF
            g += c shr 8 and 0xFF
            b += c and 0xFF
        }
        val n = radius * 2 + 1
        pixels[y * w + x] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
    }
}
