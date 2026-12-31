package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Rect
import com.example.ai.MangaBubble
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Removes only the original lettering from a page (no box is painted) and finds the free room inside the bubble.
 * All coordinates are pixels of the decoded page slices.
 * Feature: Manga translation. Entry point: MangaTranslationOverlay.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */
internal class CleanedBubble(
    val text: String,
    /** Page pixels with the lettering removed, drawn at [patchRect]. */
    val patch: Bitmap,
    val patchRect: Rect,
    /** Where the translation may be written, centred on the original text. */
    val textRect: Rect,
    /** Area the original text covered. */
    val sourceRect: Rect,
    /** Height of one original text line, used to keep the new lettering in proportion. */
    val lineHeight: Int,
    val background: Int,
    /** Text sits on artwork, so it needs an outline to stay readable. */
    val onArt: Boolean
)

private const val INK_DISTANCE = 22

private fun distance(a: Int, b: Int): Int =
    (abs((a shr 16 and 255) - (b shr 16 and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255))) / 3

/** Copies a region of the page, which may span several stacked slices. */
private fun readRegion(slices: List<Bitmap>, r: Rect): IntArray {
    val out = IntArray(r.width() * r.height())
    var sliceTop = 0
    for (slice in slices) {
        val from = max(r.top, sliceTop)
        val to = min(r.bottom, sliceTop + slice.height)
        val width = min(r.width(), slice.width - r.left)
        if (to > from && width > 0) {
            slice.getPixels(out, (from - r.top) * r.width(), r.width(), r.left, from - sliceTop, width, to - from)
        }
        sliceTop += slice.height
    }
    return out
}

internal fun cleanMangaBubbles(slices: List<Bitmap>, bubbles: List<MangaBubble>): List<CleanedBubble> {
    if (slices.isEmpty()) return emptyList()
    val pageW = slices.first().width
    val pageH = slices.sumOf { it.height }
    fun px(x1: Float, y1: Float, x2: Float, y2: Float) = Rect(
        (x1 * pageW).roundToInt().coerceIn(0, pageW - 1), (y1 * pageH).roundToInt().coerceIn(0, pageH - 1),
        (x2 * pageW).roundToInt().coerceIn(1, pageW), (y2 * pageH).roundToInt().coerceIn(1, pageH)
    )
    val boxes = bubbles.map { px(it.x1, it.y1, it.x2, it.y2) }
    val cleaned = bubbles.mapIndexedNotNull { index, bubble ->
        runCatching {
            val lines = bubble.lines.map { px(it.x1, it.y1, it.x2, it.y2) }.filter { it.width() > 1 && it.height() > 1 }
            val others = boxes.filterIndexed { i, _ -> i != index }
            // without OCR boxes, find the real letters around the AI's rough box
            val found = if (lines.isEmpty()) findLettering(slices, pageW, pageH, boxes[index]) else null
            if (found == null) cleanOne(slices, pageW, pageH, bubble.translated, boxes[index], lines, others, null)
            else cleanOne(slices, pageW, pageH, bubble.translated, found.box, found.letters, others, found.lineHeight)
        }.getOrNull()
    }
    // two neighbours must never write over each other
    val clashing = cleaned.indices.filter { i ->
        cleaned.indices.any { j -> i != j && Rect.intersects(cleaned[i].textRect, cleaned[j].textRect) }
    }
    clashing.forEach { cleaned[it].textRect.set(cleaned[it].sourceRect) }
    return cleaned
}

private fun cleanOne(
    slices: List<Bitmap>,
    pageW: Int,
    pageH: Int,
    text: String,
    box: Rect,
    lines: List<Rect>,
    others: List<Rect>,
    knownLineHeight: Int?
): CleanedBubble? {
    if (box.width() < 6 || box.height() < 6) return null
    val vertical = box.height() > box.width() * 1.5f
    // without OCR lines (image fallback) assume roughly three lines of text
    val lineH = knownLineHeight ?: if (lines.isEmpty()) max(8, box.height() / 3)
    else lines.map { min(it.width(), it.height()) }.sorted()[lines.size / 2].coerceAtLeast(6)

    val marginX = max((box.width() * (if (vertical) 1.35f else 0.85f)).toInt(), lineH * 3)
    val marginY = max((box.height() * 0.90f).toInt(), lineH * 3)
    val crop = Rect(
        max(0, box.left - marginX), max(0, box.top - marginY),
        min(pageW, box.right + marginX), min(pageH, box.bottom + marginY)
    )
    val w = crop.width()
    val h = crop.height()
    val pixels = readRegion(slices, crop)

    // the area in which lettering is expected
    val pad = max(2, (lineH * 0.2f).roundToInt())
    val region = BooleanArray(w * h)
    val erase = Rect(w, h, 0, 0)
    (lines.ifEmpty { listOf(box) }).forEach { line ->
        val l = max(0, line.left - pad - crop.left)
        val t = max(0, line.top - pad - crop.top)
        val r = min(w, line.right + pad - crop.left)
        val b = min(h, line.bottom + pad - crop.top)
        for (y in t until b) for (x in l until r) region[y * w + x] = true
        erase.set(min(erase.left, l), min(erase.top, t), max(erase.right, r), max(erase.bottom, b))
    }
    if (erase.width() <= 0 || erase.height() <= 0) return null

    // background = most common colour around the lettering
    val count = IntArray(4096)
    fun bucket(c: Int) = (c shr 20 and 15 shl 8) or (c shr 12 and 15 shl 4) or (c shr 4 and 15)
    for (i in pixels.indices) if (region[i]) count[bucket(pixels[i])]++
    var best = 0
    for (i in count.indices) if (count[i] > count[best]) best = i
    var red = 0L; var green = 0L; var blue = 0L; var n = 0
    for (i in pixels.indices) if (region[i] && bucket(pixels[i]) == best) {
        val c = pixels[i]
        red += c shr 16 and 255; green += c shr 8 and 255; blue += c and 255; n++
    }
    if (n == 0) return null
    val bg = (255 shl 24) or ((red / n).toInt() shl 16) or ((green / n).toInt() shl 8) or (blue / n).toInt()

    // Connected ink shapes: letters lie inside the region, bubble outlines and artwork continue outside it.
    val ink = BooleanArray(w * h) { distance(pixels[it], bg) > INK_DISTANCE }
    val seen = BooleanArray(w * h)
    val mask = BooleanArray(w * h)
    val keep = BooleanArray(w * h)
    val borderWall = BooleanArray(w * h)
    val queue = IntArray(w * h)
    val maxLetterPixels = max(1600, (lineH * lineH * 5.5f).toInt())
    val wallSpanMin = max(48, (max(box.width(), box.height()) * 0.65f).toInt())
    for (start in pixels.indices) {
        if (seen[start] || !ink[start]) continue
        var head = 0
        var tail = 0
        var inside = 0
        var touchesEdge = false
        var minX = w; var minY = h; var maxX = 0; var maxY = 0
        queue[tail++] = start
        seen[start] = true
        while (head < tail) {
            val i = queue[head++]
            if (region[i]) inside++
            val x = i % w
            val y = i / w
            if (x == 0 || y == 0 || x == w - 1 || y == h - 1) touchesEdge = true
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx
                val ny = y + dy
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                if (!seen[j] && ink[j]) { seen[j] = true; queue[tail++] = j }
            }
        }
        val span = max(maxX - minX + 1, maxY - minY + 1)
        val isWall = touchesEdge || (span >= wallSpanMin && tail > maxLetterPixels / 2)
        if (isWall) {
            for (k in 0 until tail) {
                val p = queue[k]
                borderWall[p] = true
                keep[p] = true
            }
        } else if (inside > 0) {
            val letter = inside >= tail * 0.55f && tail <= maxLetterPixels
            for (k in 0 until tail) if (letter) mask[queue[k]] = true else keep[queue[k]] = true
        }
    }

    // Step 1: Closed speech-bubble cavity flood-fill (0 extra AI tokens).
    // Wipes EVERY leftover kanji / furigana / English header inside the bubble while keeping the curved outline razor-sharp,
    // and centres the translated text inside the true interior of the bubble.
    val localBox = Rect(
        (box.left - crop.left).coerceIn(0, w - 1),
        (box.top - crop.top).coerceIn(0, h - 1),
        (box.right - crop.left).coerceIn(1, w),
        (box.bottom - crop.top).coerceIn(1, h)
    )
    val blockedLocal = others.map { Rect(it).apply { offset(-crop.left, -crop.top) } }
    val cavity = findClosedBubbleCavity(localBox, borderWall, blockedLocal, w, h, queue)
    val rim = max(2, lineH / 8)
    if (cavity != null) {
        val cavMask = cavity.mask
        // Erode 1px away from dark borderWall pixels so anti-aliased bubble outline never gets jagged.
        for (y in cavity.bounds.top until cavity.bounds.bottom) {
            for (x in cavity.bounds.left until cavity.bounds.right) {
                val i = y * w + x
                if (!cavMask[i] || borderWall[i]) continue
                val nearWall =
                    (x > 0 && borderWall[i - 1]) || (x < w - 1 && borderWall[i + 1]) ||
                        (y > 0 && borderWall[i - w]) || (y < h - 1 && borderWall[i + w])
                if (!nearWall) pixels[i] = bg
            }
        }
        val pl = max(0, cavity.bounds.left - 1)
        val pt = max(0, cavity.bounds.top - 1)
        val pr = min(w, cavity.bounds.right + 1)
        val pb = min(h, cavity.bounds.bottom + 1)
        val pw = (pr - pl).coerceAtLeast(1)
        val ph = (pb - pt).coerceAtLeast(1)
        val patch = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        patch.setPixels(pixels, pt * w + pl, w, 0, 0, pw, ph)
        val patchRect = Rect(crop.left + pl, crop.top + pt, crop.left + pr, crop.top + pb)
        val room = Rect(cavity.safeTextRect).apply { offset(crop.left, crop.top) }
        return CleanedBubble(text, patch, patchRect, room, Rect(cavity.safeTextRect).apply { offset(crop.left, crop.top) }, lineH, bg, onArt = false)
    }

    // widen by the anti-aliased rim, then fill inwards from the surrounding pixels
    val grown = mask.copyOf()
    for (i in mask.indices) if (mask[i]) {
        val x = i % w
        val y = i / w
        for (ny in max(0, y - rim)..min(h - 1, y + rim)) for (nx in max(0, x - rim)..min(w - 1, x + rim)) {
            grown[ny * w + nx] = true
        }
    }
    // inside a plain bubble the whole lettering area is repainted, so no faint traces stay behind
    var around = 0
    var quiet = 0
    for (i in pixels.indices) if (region[i] && !grown[i] && !keep[i]) {
        around++
        if (distance(pixels[i], bg) <= INK_DISTANCE / 2) quiet++
    }
    if (quiet >= around * 0.9f) {
        for (i in pixels.indices) if ((region[i] || grown[i]) && !keep[i]) pixels[i] = bg
    } else {
        fill(pixels, grown, w, h, bg, queue)
    }

    val patchW = erase.width() + rim * 2
    val patchH = erase.height() + rim * 2
    val patchLeft = max(0, erase.left - rim)
    val patchTop = max(0, erase.top - rim)
    val pw = min(patchW, w - patchLeft)
    val ph = min(patchH, h - patchTop)
    val patch = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
    patch.setPixels(pixels, patchTop * w + patchLeft, w, 0, 0, pw, ph)
    val patchRect = Rect(crop.left + patchLeft, crop.top + patchTop, crop.left + patchLeft + pw, crop.top + patchTop + ph)

    // free room: push each side outwards while it stays plain background and clear of other bubbles
    val room = Rect(box.left - crop.left, box.top - crop.top, box.right - crop.left, box.bottom - crop.top)
    var plain = 0
    for (y in room.top until room.bottom) for (x in room.left until room.right) {
        if (distance(pixels[y * w + x], bg) <= INK_DISTANCE) plain++
    }
    val onArt = plain < room.width() * room.height() * 0.88f
    if (!onArt) {
        val blocked = others.map { Rect(it).apply { offset(-crop.left, -crop.top) } }
        fun free(x: Int, y: Int) = x in 0 until w && y in 0 until h &&
            distance(pixels[y * w + x], bg) <= INK_DISTANCE && blocked.none { it.contains(x, y) }
        fun column(x: Int) = (room.top until room.bottom).count { free(x, it) } >= room.height() * 0.97f
        fun row(y: Int) = (room.left until room.right).count { free(it, y) } >= room.width() * 0.97f
        val maxW = max(box.width() * 2f, if (vertical) box.height() * 0.9f else 0f)
        val maxH = box.height() * 1.8f
        var moved = true
        while (moved) {
            moved = false
            if (room.width() < maxW && column(room.left - 1)) { room.left--; moved = true }
            if (room.width() < maxW && column(room.right)) { room.right++; moved = true }
            if (room.height() < maxH && row(room.top - 1)) { room.top--; moved = true }
            if (room.height() < maxH && row(room.bottom)) { room.bottom++; moved = true }
        }
        // breathing space from the bubble border
        val insetX = min((room.width() - box.width()) / 2, room.width() / 20).coerceAtLeast(0)
        val insetY = min((room.height() - box.height()) / 2, room.height() / 20).coerceAtLeast(0)
        room.inset(insetX, insetY)
        // keep the new text where the old text was: grow equally on both sides of its centre
        val cx = (box.left + box.right) / 2 - crop.left
        val cy = (box.top + box.bottom) / 2 - crop.top
        val halfW = max(box.width() / 2, min(cx - room.left, room.right - cx))
        val halfH = max(box.height() / 2, min(cy - room.top, room.bottom - cy))
        room.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }
    room.offset(crop.left, crop.top)
    return CleanedBubble(text, patch, patchRect, room, Rect(box), lineH, bg, onArt)
}

private class BubbleCavity(val mask: BooleanArray, val bounds: Rect, val safeTextRect: Rect)

/**
 * Flood-fills the interior of a closed speech bubble starting inside [localBox], stopping at [borderWall].
 * Returns null if the region leaks out of the crop (borderless text / open bubble / artwork), so we fall back safely.
 */
private fun findClosedBubbleCavity(
    localBox: Rect,
    borderWall: BooleanArray,
    blocked: List<Rect>,
    w: Int,
    h: Int,
    queue: IntArray
): BubbleCavity? {
    val boxArea = (localBox.width() * localBox.height()).coerceAtLeast(1)
    val minArea = (boxArea * 0.60f).toInt()
    val maxArea = (boxArea * 6.50f).toInt().coerceAtMost((w * h * 0.85f).toInt())
    val cavMask = BooleanArray(w * h)
    var tail = 0

    // Seed from non-wall pixels inside the middle 70% of localBox.
    val sx1 = (localBox.left + localBox.width() * 0.15f).toInt().coerceIn(1, w - 2)
    val sx2 = (localBox.right - localBox.width() * 0.15f).toInt().coerceIn(sx1 + 1, w - 1)
    val sy1 = (localBox.top + localBox.height() * 0.15f).toInt().coerceIn(1, h - 2)
    val sy2 = (localBox.bottom - localBox.height() * 0.15f).toInt().coerceIn(sy1 + 1, h - 1)
    val stepX = max(1, (sx2 - sx1) / 5)
    val stepY = max(1, (sy2 - sy1) / 5)
    for (y in sy1..sy2 step stepY) {
        for (x in sx1..sx2 step stepX) {
            val i = y * w + x
            if (!borderWall[i] && !cavMask[i] && blocked.none { it.contains(x, y) }) {
                cavMask[i] = true
                queue[tail++] = i
            }
        }
    }
    if (tail == 0) return null

    var head = 0
    var minX = w; var minY = h; var maxX = 0; var maxY = 0
    var leaked = false
    while (head < tail) {
        val i = queue[head++]
        val x = i % w
        val y = i / w
        if (x == 0 || y == 0 || x == w - 1 || y == h - 1) { leaked = true; break }
        if (x < minX) minX = x; if (x > maxX) maxX = x
        if (y < minY) minY = y; if (y > maxY) maxY = y
        if (tail > maxArea) { leaked = true; break }
        val left = i - 1
        if (!cavMask[left] && !borderWall[left] && blocked.none { it.contains(x - 1, y) }) {
            cavMask[left] = true; queue[tail++] = left
        }
        val right = i + 1
        if (!cavMask[right] && !borderWall[right] && blocked.none { it.contains(x + 1, y) }) {
            cavMask[right] = true; queue[tail++] = right
        }
        val up = i - w
        if (!cavMask[up] && !borderWall[up] && blocked.none { it.contains(x, y - 1) }) {
            cavMask[up] = true; queue[tail++] = up
        }
        val down = i + w
        if (!cavMask[down] && !borderWall[down] && blocked.none { it.contains(x, y + 1) }) {
            cavMask[down] = true; queue[tail++] = down
        }
    }
    if (leaked || tail < minArea || tail > maxArea) return null

    val bounds = Rect(minX, minY, maxX + 1, maxY + 1)
    // Compute an inscribed oval-safe rectangle from the middle rows & columns (ignores pointy bubble tails!).
    val cavW = bounds.width()
    val cavH = bounds.height()
    if (cavW < 12 || cavH < 12) return null

    val rYStart = bounds.top + (cavH * 0.25f).toInt()
    val rYEnd = bounds.bottom - (cavH * 0.25f).toInt()
    var innerL = bounds.left
    var innerR = bounds.right
    for (y in rYStart..rYEnd.coerceAtLeast(rYStart)) {
        var rowL = bounds.right
        var rowR = bounds.left
        for (x in bounds.left until bounds.right) {
            if (cavMask[y * w + x]) {
                if (x < rowL) rowL = x
                if (x > rowR) rowR = x
            }
        }
        if (rowR > rowL) {
            innerL = max(innerL, rowL)
            innerR = min(innerR, rowR + 1)
        }
    }

    val rXStart = bounds.left + (cavW * 0.25f).toInt()
    val rXEnd = bounds.right - (cavW * 0.25f).toInt()
    var innerT = bounds.top
    var innerB = bounds.bottom
    for (x in rXStart..rXEnd.coerceAtLeast(rXStart)) {
        var colT = bounds.bottom
        var colB = bounds.top
        for (y in bounds.top until bounds.bottom) {
            if (cavMask[y * w + x]) {
                if (y < colT) colT = y
                if (y > colB) colB = y
            }
        }
        if (colB > colT) {
            innerT = max(innerT, colT)
            innerB = min(innerB, colB + 1)
        }
    }

    // Fall back to elliptical inset if irregular shape made the intersection too tight.
    var safe = Rect(innerL, innerT, innerR, innerB)
    if (safe.width() < cavW * 0.42f || safe.height() < cavH * 0.42f) {
        safe = Rect(bounds)
        safe.inset((cavW * 0.14f).toInt(), (cavH * 0.14f).toInt())
    } else {
        val padX = max(2, (safe.width() * 0.08f).toInt())
        val padY = max(2, (safe.height() * 0.07f).toInt())
        safe.inset(padX, padY)
    }
    if (safe.width() < 10 || safe.height() < 10) return null
    return BubbleCavity(cavMask, bounds, safe)
}

private class FoundLettering(val box: Rect, val letters: List<Rect>, val lineHeight: Int)

/** Pixel based text finder: small ink shapes in and next to [guess]. Bubble borders and big artwork are too large. */
private fun findLettering(slices: List<Bitmap>, pageW: Int, pageH: Int, guess: Rect): FoundLettering? {
    val mx = (guess.width() * 0.55f).toInt()
    val my = (guess.height() * 0.55f).toInt()
    val crop = Rect(max(0, guess.left - mx), max(0, guess.top - my), min(pageW, guess.right + mx), min(pageH, guess.bottom + my))
    val w = crop.width()
    val h = crop.height()
    if (w < 8 || h < 8) return null
    val pixels = readRegion(slices, crop)
    val count = IntArray(4096)
    fun bucket(c: Int) = (c shr 20 and 15 shl 8) or (c shr 12 and 15 shl 4) or (c shr 4 and 15)
    pixels.forEach { count[bucket(it)]++ }
    var best = 0
    for (i in count.indices) if (count[i] > count[best]) best = i
    val bg = pixels.first { bucket(it) == best }
    // letters are measured against the page width, so a bad guess height does not matter
    val maxLetter = max(24, pageW / 12)
    val seen = BooleanArray(w * h)
    val queue = IntArray(w * h)
    val shapes = ArrayList<Rect>()
    for (start in pixels.indices) {
        if (seen[start] || distance(pixels[start], bg) <= 36) continue
        var head = 0
        var tail = 0
        var l = w; var t = h; var r = 0; var b = 0
        queue[tail++] = start
        seen[start] = true
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            val y = i / w
            l = min(l, x); r = max(r, x + 1); t = min(t, y); b = max(b, y + 1)
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx
                val ny = y + dy
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                if (!seen[j] && distance(pixels[j], bg) > 36) { seen[j] = true; queue[tail++] = j }
            }
        }
        val cut = l == 0 || t == 0 || r == w || b == h
        if (!cut && tail >= 4 && b - t <= maxLetter && r - l <= maxLetter * 4) {
            shapes.add(Rect(l + crop.left, t + crop.top, r + crop.left, b + crop.top))
        }
    }
    val expandPick = Rect(guess).apply { inset(-(guess.width() * 12 / 100), -(guess.height() * 12 / 100)) }
    val picked = shapes.filter { expandPick.contains((it.left + it.right) / 2, (it.top + it.bottom) / 2) }.toMutableList()
    if (picked.isEmpty()) return null
    val heights = picked.map { it.height() }.sorted()
    val letterH = heights[heights.size * 3 / 4].coerceAtLeast(max(6, pageW / 70))
    // never wander far from the guess, or dotted shading would be taken for lettering
    val limit = Rect(guess).apply { inset(-(guess.width() * 45 / 100), -(guess.height() * 45 / 100)) }
    val rest = (shapes - picked.toSet())
        .filter { limit.contains((it.left + it.right) / 2, (it.top + it.bottom) / 2) }
        .toMutableList()
    var index = 0
    while (index < picked.size) {
        val near = Rect(picked[index]).apply { inset(-(letterH * 3 / 4), -(letterH * 3 / 4)) }
        val joined = rest.filter { it.height() <= letterH * 2 && Rect.intersects(near, it) }
        picked.addAll(joined)
        rest.removeAll(joined.toSet())
        index++
    }
    val box = Rect(picked.minOf { it.left }, picked.minOf { it.top }, picked.maxOf { it.right }, picked.maxOf { it.bottom })
    return FoundLettering(box, picked, letterH)
}

private fun fill(pixels: IntArray, mask: BooleanArray, w: Int, h: Int, fallback: Int, queue: IntArray) {
    val queued = BooleanArray(w * h)
    var tail = 0
    fun neighbours(i: Int, action: (Int) -> Unit) {
        val x = i % w
        val y = i / w
        if (x > 0) action(i - 1)
        if (x < w - 1) action(i + 1)
        if (y > 0) action(i - w)
        if (y < h - 1) action(i + w)
    }
    for (i in mask.indices) if (mask[i]) {
        var edge = false
        neighbours(i) { if (!mask[it]) edge = true }
        if (edge) { queued[i] = true; queue[tail++] = i }
    }
    var head = 0
    while (head < tail) {
        val i = queue[head++]
        var r = 0; var g = 0; var b = 0; var n = 0
        neighbours(i) {
            if (!mask[it]) {
                val c = pixels[it]
                r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255; n++
            }
        }
        pixels[i] = if (n == 0) fallback else (255 shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
        mask[i] = false
        neighbours(i) { if (mask[it] && !queued[it]) { queued[it] = true; queue[tail++] = it } }
    }
}
