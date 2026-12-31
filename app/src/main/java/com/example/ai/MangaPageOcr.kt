package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * On-device (ML Kit) text detection for manga pages: exact line boxes, grouped into speech bubbles.
 * Feature: Manga translation. Entry point: MangaPageTranslator.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */
internal enum class MangaScript { LATIN, JAPANESE, CHINESE, KOREAN }

/** One detected bubble in original image pixels: its text and the box of every text line. */
internal class OcrBubble(val text: String, val lines: List<Rect>)

internal class OcrPage(val width: Int, val height: Int, val bubbles: List<OcrBubble>, val script: MangaScript)

private class OcrLine(val text: String, val box: Rect) {
    val vertical: Boolean get() = box.height() > box.width() * 1.6f && text.length > 1
    /** Glyph size: the short side of the line box. */
    val size: Int get() = max(1, if (vertical) box.width() else box.height())
}

internal object MangaPageOcr {
    private const val TILE_HEIGHT = 1600
    private const val TILE_OVERLAP = 200
    private const val MIN_OCR_WIDTH = 1100

    private val recognizers = HashMap<MangaScript, TextRecognizer>()

    @Synchronized
    private fun recognizer(script: MangaScript): TextRecognizer = recognizers.getOrPut(script) {
        TextRecognition.getClient(
            when (script) {
                MangaScript.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
                MangaScript.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
                MangaScript.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
                MangaScript.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
            }
        )
    }

    /** [hint] is the script already found on an earlier page of the chapter. Returns null if the image cannot be decoded. */
    suspend fun recognize(bytes: ByteArray, hint: MangaScript?): OcrPage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 2400) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        try {
            val script = hint ?: detectScript(bmp)
            val lines = ArrayList<OcrLine>()
            var top = 0
            while (true) {
                val bottom = min(bmp.height, top + TILE_HEIGHT)
                for (line in readTile(bmp, top, bottom - top, script)) {
                    // the overlap strip is read twice
                    if (lines.none { overlapRatio(it.box, line.box) > 0.5f }) lines.add(line)
                }
                if (bottom >= bmp.height) break
                top = bottom - TILE_OVERLAP
            }
            val bubbles = group(lines.filter { keep(it, script) }, script)
            return OcrPage(bmp.width, bmp.height, bubbles, script)
        } finally {
            bmp.recycle()
        }
    }

    private suspend fun readTile(page: Bitmap, top: Int, height: Int, script: MangaScript): List<OcrLine> {
        val tile = Bitmap.createBitmap(page, 0, top, page.width, height)
        // small scans are enlarged so thin comic lettering is still readable
        val zoom = if (tile.width < MIN_OCR_WIDTH) min(2f, MIN_OCR_WIDTH.toFloat() / tile.width) else 1f
        val input = if (zoom > 1f) {
            Bitmap.createScaledBitmap(tile, (tile.width * zoom).toInt(), (tile.height * zoom).toInt(), true)
        } else tile
        return try {
            process(recognizer(script), input).textBlocks.flatMap { it.lines }.mapNotNull { line ->
                val b = line.boundingBox ?: return@mapNotNull null
                val box = Rect(
                    (b.left / zoom).toInt().coerceIn(0, page.width),
                    (b.top / zoom).toInt().coerceIn(0, height) + top,
                    (b.right / zoom).toInt().coerceIn(0, page.width),
                    (b.bottom / zoom).toInt().coerceIn(0, height) + top
                )
                if (box.width() < 4 || box.height() < 4) null else OcrLine(line.text.trim(), box)
            }
        } finally {
            if (input !== tile) input.recycle()
            if (tile !== page) tile.recycle()
        }
    }

    /** The first use may have to wait while Google Play services downloads the model (once). */
    private suspend fun process(recognizer: TextRecognizer, bmp: Bitmap): Text {
        repeat(30) {
            try {
                return processOnce(recognizer, bmp)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("download", ignoreCase = true)) throw e
                delay(2000)
            }
        }
        return processOnce(recognizer, bmp)
    }

    private suspend fun processOnce(recognizer: TextRecognizer, bmp: Bitmap): Text =
        suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
        }

    private suspend fun detectScript(bmp: Bitmap): MangaScript {
        val h = min(bmp.height, TILE_HEIGHT)
        // a model that cannot be fetched must not stop the scripts that do work
        suspend fun read(script: MangaScript): String = try {
            readTile(bmp, 0, h, script).joinToString("") { it.text }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (script == MangaScript.LATIN) throw e
            ""
        }
        val latin = read(MangaScript.LATIN).count { it in 'a'..'z' || it in 'A'..'Z' }
        val japanese = read(MangaScript.JAPANESE)
        val kana = japanese.count { it.code in 0x3040..0x30FF }
        if ((kana >= 6 && kana > latin / 2) || (kana >= 3 && kana > latin)) return MangaScript.JAPANESE
        if (latin >= 40) return MangaScript.LATIN
        val hangul = read(MangaScript.KOREAN).count { it.code in 0xAC00..0xD7A3 }
        if (hangul >= 6) return MangaScript.KOREAN
        val han = read(MangaScript.CHINESE).count { it.code in 0x4E00..0x9FFF }
        return if (han >= 6 && han > latin / 2) MangaScript.CHINESE else MangaScript.LATIN
    }

    private fun keep(line: OcrLine, script: MangaScript): Boolean {
        val t = line.text.lowercase()
        if (listOf("http", "www.", ".com", ".net", ".org").any { it in t }) return false
        return when (script) {
            // Japanese sound effects drawn on English scans are art: leave them alone
            MangaScript.LATIN -> t.any { it.code < 0x250 && it.isLetter() } || t.all { it in ".!?…-" }
            else -> t.any { it.isLetter() }
        }
    }

    private fun group(lines: List<OcrLine>, script: MangaScript): List<OcrBubble> {
        val parent = IntArray(lines.size) { it }
        fun root(i: Int): Int {
            var x = i
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }
            return x
        }
        for (i in lines.indices) for (j in i + 1 until lines.size) {
            if (sameBubble(lines[i], lines[j])) parent[root(j)] = root(i)
        }
        val cjk = script == MangaScript.JAPANESE || script == MangaScript.CHINESE
        return lines.indices.groupBy { root(it) }.values.mapNotNull { ids ->
            val members = ids.map { lines[it] }
            val vertical = members.count { it.vertical } * 2 > members.size
            val ordered = if (vertical) members.sortedByDescending { it.box.centerX() }
            else members.sortedWith(compareBy({ it.box.top }, { it.box.left }))
            val text = StringBuilder()
            ordered.forEach { line ->
                when {
                    text.isEmpty() -> Unit
                    text.length > 1 && text.last() == '-' && text[text.length - 2].isLetter() -> text.setLength(text.length - 1)
                    !cjk -> text.append(' ')
                }
                text.append(line.text)
            }
            if (text.count { it.isLetter() } < 2) null else OcrBubble(text.toString(), ordered.map { it.box })
        }.sortedWith(compareBy({ b -> b.lines.minOf { it.top } }, { b -> b.lines.minOf { it.left } }))
    }

    private fun sameBubble(a: OcrLine, b: OcrLine): Boolean {
        val small = min(a.size, b.size)
        if (max(a.size, b.size) > small * 1.8f) return false
        return if (a.vertical && b.vertical) {
            val gap = max(a.box.left, b.box.left) - min(a.box.right, b.box.right)
            val shared = min(a.box.bottom, b.box.bottom) - max(a.box.top, b.box.top)
            gap < small * 0.9f && shared > 0
        } else {
            val gap = max(a.box.top, b.box.top) - min(a.box.bottom, b.box.bottom)
            val shared = min(a.box.right, b.box.right) - max(a.box.left, b.box.left)
            val centred = abs(a.box.centerX() - b.box.centerX()) < max(a.box.width(), b.box.width()) * 0.5f
            gap < small * 0.85f && (shared > min(a.box.width(), b.box.width()) * 0.3f || centred)
        }
    }

    private fun overlapRatio(a: Rect, b: Rect): Float {
        val w = min(a.right, b.right) - max(a.left, b.left)
        val h = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (w <= 0 || h <= 0) return 0f
        val smaller = min(a.width() * a.height(), b.width() * b.height()).coerceAtLeast(1)
        return (w * h).toFloat() / smaller
    }
}
