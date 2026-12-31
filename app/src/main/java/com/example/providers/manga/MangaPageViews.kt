package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.MangaBubble
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.util.media.MediaStream
import kotlin.math.roundToInt

/*
 * One manga page (strip or fitted) and the end-of-chapter footer.
 * Feature: Manga reader. Entry point: MangaChapterReader.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

private val greyFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** [fit] = whole page inside the given space (paged modes), otherwise full width strip (vertical mode). */
@Composable
internal fun MangaPageItem(
    context: Context,
    page: MediaStream,
    widthPx: Int,
    fit: Boolean,
    greyscale: Boolean,
    textColor: Color,
    alignment: Alignment = Alignment.Center,
    translatedBubbles: List<MangaBubble>? = null
) {
    var attempt by remember(page.link) { mutableIntStateOf(0) }
    // a cached page is shown from the very first frame: no spinner flash while swiping
    var slices by remember(page.link, widthPx, attempt) { mutableStateOf(peekMangaPage(page.link, widthPx)) }
    var failed by remember(page.link, widthPx, attempt) { mutableStateOf(false) }
    LaunchedEffect(page.link, widthPx, attempt) {
        if (slices == null) {
            val loaded = loadMangaPage(context, page, widthPx)
            slices = loaded
            failed = loaded == null
        }
    }
    val filter = if (greyscale) greyFilter else null
    val ready = slices
    val placeholder = if (fit) Modifier.fillMaxSize()
    else Modifier.fillMaxWidth().aspectRatio(mangaPageRatio(page.link) ?: 0.7f)
    when {
        ready != null && fit -> FittedPage(context, ready, filter, alignment, translatedBubbles, greyscale)
        ready != null -> BoxWithConstraints(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                ready.forEach { slice ->
                    Image(
                        bitmap = slice.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.FillWidth, colorFilter = filter
                    )
                }
            }
            if (!translatedBubbles.isNullOrEmpty()) {
                val imgW = ready.first().width.toFloat().coerceAtLeast(1f)
                val imgH = ready.sumOf { it.height }.toFloat().coerceAtLeast(1f)
                val viewW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val viewH = viewW * (imgH / imgW)
                Box(Modifier.matchParentSize()) {
                    MangaTranslationBubbleOverlay(
                        context = context,
                        bubbles = translatedBubbles,
                        slices = ready,
                        imageLeftPx = 0f,
                        imageTopPx = 0f,
                        imageWidthPx = viewW,
                        imageHeightPx = viewH,
                        greyscale = greyscale
                    )
                }
            }
        }
        failed -> Box(placeholder.clickable { attempt++ }, contentAlignment = Alignment.Center) {
            Text("Could not load page. Tap to retry.", color = textColor, fontSize = 13.sp)
        }
        else -> Box(placeholder, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccentSkyBlue, strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun FittedPage(
    context: Context,
    slices: List<Bitmap>,
    filter: ColorFilter?,
    alignment: Alignment,
    translatedBubbles: List<MangaBubble>?,
    greyscale: Boolean
) {
    val images = remember(slices) { slices.map { it.asImageBitmap() } }
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val boxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val w = images.first().width.toFloat().coerceAtLeast(1f)
        val h = images.sumOf { it.height }.toFloat().coerceAtLeast(1f)
        val s = minOf(boxW / w, boxH / h)
        val dst = IntSize((w * s).roundToInt(), (h * s).roundToInt())
        val at = alignment.align(dst, IntSize(boxW.roundToInt(), boxH.roundToInt()), layoutDirection)
        Canvas(Modifier.fillMaxSize()) {
            var used = 0
            images.forEach { image ->
                val top = (used * s).roundToInt()
                used += image.height
                drawImage(
                    image = image,
                    dstOffset = IntOffset(at.x, at.y + top),
                    dstSize = IntSize(dst.width, (used * s).roundToInt() - top),
                    colorFilter = filter
                )
            }
        }
        if (!translatedBubbles.isNullOrEmpty()) {
            MangaTranslationBubbleOverlay(
                context = context,
                bubbles = translatedBubbles,
                slices = slices,
                imageLeftPx = at.x.toFloat(),
                imageTopPx = at.y.toFloat(),
                imageWidthPx = dst.width.toFloat(),
                imageHeightPx = dst.height.toFloat(),
                greyscale = greyscale
            )
        }
    }
}

@Composable
internal fun MangaChapterFooter(
    pageCount: Int,
    textColor: Color,
    onNextChapter: (() -> Unit)?,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Finished · $pageCount pages", color = textColor.copy(alpha = 0.72f), fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onNextChapter != null) {
                Box(Modifier.clip(CircleShape).background(AccentGradient).clickable(onClick = onNextChapter).padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text("Next Chapter →", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            }
            Box(Modifier.clip(CircleShape).background(textColor.copy(alpha = 0.14f)).clickable(onClick = onClose).padding(horizontal = 18.dp, vertical = 10.dp)) {
                Text("Back to Chapters", color = textColor, fontSize = 13.5.sp)
            }
        }
    }
}
