package com.example.subtitles.generate

import org.json.JSONArray
import java.io.File
import java.util.Locale
import kotlin.math.log10

/**
 * Converts tinyasr's VAD-aligned word-level timestamps into tightly synced SRT cues:
 * - Uses {\an8} inside standard .srt lines for quiet/background/crowd speech (TOP) and normal BOTTOM for foreground speech
 * - Supports Pass 2 missing-dialogue gap detection & cue merging via 40ms speech-band (220–3400 Hz) RMS envelope
 * - Zero cascading delay, orphan-word rescue, and Japanese/CJK-aware line wrapping
 * Feature: Generate Subtitles (On-Device ASR). Entry point: TinyAsrSubtitleGenerator.
 * Documented in: brain/categories/subtitles.md.
 */
class TinyAsrSrtBuilder(private val isCjkLanguage: Boolean = false) {
    data class TimedWord(
        val text: String,
        val startSec: Double,
        val endSec: Double,
        val join: Boolean
    )

    data class SrtCue(
        var startMs: Long,
        var endMs: Long,
        var text: String,
        var wordCount: Int,
        var isBackgroundTop: Boolean = false
    )

    data class SpeechGapWindow(
        val startMs: Long,
        val endMs: Long,
        val score: Float
    )

    private val pendingWords = ArrayList<TimedWord>()
    private val finalizedCues = ArrayList<SrtCue>()
    private val recoveredCues = ArrayList<SrtCue>()
    private val rawRmsFrames = ArrayList<Float>(1024)
    private val speechRmsFrames = ArrayList<Float>(1024)

    private val sfxNoiseRegex = Regex(
        pattern = """^(\s*[\[\(（【][^\]\)）】]{1,32}[\]\)）】]\s*|[♪♫♬♩★☆※\-—–…\.।。,\s]+)$""",
        option = RegexOption.IGNORE_CASE
    )

    private val maxCueChars = if (isCjkLanguage) 28 else 64
    private val punctOnlyRegex = Regex("""^[.,!?;:…。！？、，।۔」』"')\]\-—–]+$""")
    private val sideFrames = ArrayList<SideEnergy>(4096)

    private data class SideEnergy(val ptsMs: Long, val side: Float, val mid: Float)

    @Synchronized
    fun recordSideEnergy(ptsMs: Long, sideRms: Float, midRms: Float) {
        sideFrames.add(SideEnergy(ptsMs, sideRms, midRms))
    }

    private val commonAbbreviations = setOf("mr.", "mrs.", "ms.", "dr.", "st.", "jr.", "sr.", "vs.", "etc.")

    val finalizedCueCount: Int
        get() = finalizedCues.size + recoveredCues.size

    val cueCount: Int
        get() = finalizedCues.size + recoveredCues.size + if (pendingWords.isNotEmpty()) 1 else 0

    @Synchronized
    fun recordRmsFrame(rawRms: Float, speechBandRms: Float) {
        rawRmsFrames.add(rawRms.coerceAtLeast(0f))
        speechRmsFrames.add(speechBandRms.coerceAtLeast(0f))
    }

    fun appendWordsJson(jsonArrayStr: String?): Boolean {
        if (jsonArrayStr.isNullOrBlank()) return false
        val arr = try { JSONArray(jsonArrayStr) } catch (_: Throwable) { return false }
        var added = 0
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val text = obj.optString("text", "").replace("\r", "")
            if (text.isBlank() && text != "\n" && text != "\n\n") continue
            // Keep punctuation tokens: they carry the sentence ends used for splitting.
            if (punctOnlyRegex.matches(text.trim())) {
                val last = pendingWords.lastOrNull()
                if (last != null) pendingWords[pendingWords.lastIndex] = last.copy(text = last.text + text.trim())
                continue
            }
            if (isNonSpeechNoise(text)) continue
            val start = obj.optDouble("start", -1.0)
            val end = obj.optDouble("end", -1.0)
            if (start < 0.0 || end < start) continue
            val join = obj.optBoolean("join", false)
            pendingWords.addAll(splitOversizedToken(TimedWord(text, start, end, join)))
            added++
        }
        if (added > 0) {
            flushReadyPending(finalFlush = false)
        }
        return added > 0
    }

    fun finalizeAll() {
        flushReadyPending(finalFlush = true)
    }

    /** The engine may return a whole phrase as one token: cut it so no cue can grow without limit. */
    private fun splitOversizedToken(word: TimedWord): List<TimedWord> {
        val limit = if (isCjkLanguage) 14 else 32
        val text = word.text.trim()
        if (text.length <= limit) return listOf(word)
        val pieces = splitText(text, limit)
        val total = pieces.sumOf { it.length }.coerceAtLeast(1)
        var done = 0
        return pieces.mapIndexed { index, piece ->
            val start = word.startSec + (word.endSec - word.startSec) * done / total
            done += piece.length
            val end = word.startSec + (word.endSec - word.startSec) * done / total
            TimedWord(piece, start, end, if (index == 0) word.join else isCjkLanguage)
        }
    }

    /** Splits at sentence / clause punctuation first, then spaces, then by length. */
    private fun splitText(text: String, limit: Int): List<String> {
        val out = ArrayList<String>()
        var rest = text.trim()
        while (rest.length > limit) {
            val head = rest.substring(0, limit)
            var cut = head.indexOfLast { it in ".?!。？！।۔" } + 1
            if (cut < limit / 3) cut = head.indexOfLast { it in ",;:、，…" } + 1
            if (cut < limit / 3) cut = head.lastIndexOf(' ') + 1
            if (cut < limit / 3) cut = limit
            out.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out.add(rest)
        return out
    }

    /**
     * Every uncovered gap with voice-band energy, including very short ones (single shouts / replies).
     * Long gaps are cut into several windows so nothing after the first 20 s is lost.
     */
    @Synchronized
    fun findMissingSpeechGaps(totalDurationMs: Long, maxWindows: Int = 180): List<SpeechGapWindow> {
        if (speechRmsFrames.isEmpty()) return emptyList()
        val endLimitMs = if (totalDurationMs > 0L) totalDurationMs else speechRmsFrames.size * 40L
        val nonZero = speechRmsFrames.filter { it > 0.001f }.sorted()
        if (nonZero.size < 20) return emptyList()
        val activeCutoff = maxOf(0.006f, nonZero[(nonZero.size * 20) / 100] * 1.9f)

        val candidates = ArrayList<SpeechGapWindow>()
        fun checkGap(gapStart: Long, gapEnd: Long) {
            var start = gapStart
            while (gapEnd - start >= 500L) {
                val end = minOf(gapEnd, start + 20_000L)
                val f0 = (start / 40L).toInt().coerceIn(0, speechRmsFrames.lastIndex)
                val f1 = (end / 40L).toInt().coerceIn(f0, speechRmsFrames.lastIndex)
                var active = 0
                var sum = 0f
                for (f in f0..f1) {
                    if (speechRmsFrames[f] >= activeCutoff) {
                        active++
                        sum += speechRmsFrames[f]
                    }
                }
                if (active >= 5) {
                    candidates.add(
                        SpeechGapWindow((start - 250L).coerceAtLeast(0L), (end + 250L).coerceAtMost(endLimitMs), sum / active)
                    )
                }
                start = end
            }
        }
        var cursorMs = 0L
        for (c in finalizedCues.sortedBy { it.startMs }) {
            if (c.startMs > cursorMs) checkGap(cursorMs, c.startMs)
            cursorMs = maxOf(cursorMs, c.endMs)
        }
        if (endLimitMs > cursorMs) checkGap(cursorMs, endLimitMs)
        return candidates.sortedByDescending { it.score }.take(maxWindows).sortedBy { it.startMs }
    }

    /**
     * Places where someone may be speaking off-centre while the main line is being spoken:
     * the stereo side / surround signal is strong during an existing cue.
     */
    @Synchronized
    fun findBackgroundVoiceWindows(maxWindows: Int = 60): List<SpeechGapWindow> {
        val windows = ArrayList<SpeechGapWindow>()
        val bins = sideFrames.groupBy { it.ptsMs / 2_000L }
        for ((bin, frames) in bins) {
            val side = frames.map { it.side }.average().toFloat()
            val mid = frames.map { it.mid }.average().toFloat()
            if (side < 0.012f || side < mid * 0.18f) continue
            val start = bin * 2_000L
            val end = start + 2_000L
            if (finalizedCues.none { it.startMs < end && it.endMs > start }) continue
            windows.add(SpeechGapWindow(start, end, side))
        }
        val joined = ArrayList<SpeechGapWindow>()
        for (w in windows.sortedBy { it.startMs }) {
            val last = joined.lastOrNull()
            if (last != null && w.startMs <= last.endMs && w.endMs - last.startMs <= 16_000L) {
                joined[joined.lastIndex] = SpeechGapWindow(last.startMs, w.endMs, maxOf(last.score, w.score))
            } else joined.add(w)
        }
        return joined.sortedByDescending { it.score }.take(maxWindows).sortedBy { it.startMs }
    }

    /**
     * Merges words recognised from a re-checked window. [background] = taken from the side / surround
     * signal: those go to the TOP and must differ from what the main voice says at that moment.
     */
    fun mergeRecoveredWords(jsonArrayStr: String?, windowStartSec: Double, background: Boolean = false): Int {
        if (jsonArrayStr.isNullOrBlank()) return 0
        val arr = try { JSONArray(jsonArrayStr) } catch (_: Throwable) { return 0 }
        val shifted = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val copy = org.json.JSONObject(obj.toString())
            val s = copy.optDouble("start", -1.0)
            val e = copy.optDouble("end", -1.0)
            if (s < 0.0 || e < s) continue
            copy.put("start", maxOf(0.0, s + windowStartSec))
            copy.put("end", maxOf(0.0, e + windowStartSec))
            shifted.put(copy)
        }
        if (shifted.length() == 0) return 0
        val temp = TinyAsrSrtBuilder(isCjkLanguage = isCjkLanguage)
        temp.appendWordsJson(shifted.toString())
        temp.finalizeAll()
        var added = 0
        for (cue in temp.finalizedCues) {
            val text = cue.text.trim()
            if (text.isBlank() || isNonSpeechNoise(text)) continue
            val existing = finalizedCues + recoveredCues
            val overlapping = existing.filter { it.startMs < cue.endMs && it.endMs > cue.startMs }
            if (background) {
                if (if (isCjkLanguage) text.length < 3 else cue.wordCount < 2) continue
                if (overlapping.any { similarity(it.text, text) >= 0.35f }) continue
                cue.isBackgroundTop = true
            } else {
                val covered = overlapping.sumOf { minOf(it.endMs, cue.endMs) - maxOf(it.startMs, cue.startMs) }
                if (covered * 2 > (cue.endMs - cue.startMs)) continue
                if (overlapping.any { similarity(it.text, text) >= 0.6f }) continue
            }
            recoveredCues.add(cue)
            added++
        }
        return added
    }

    /** Share of the shorter text's character pairs that also occur in the other text. */
    private fun similarity(a: String, b: String): Float {
        fun pairs(s: String) = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.windowed(2).toSet()
        val x = pairs(a)
        val y = pairs(b)
        if (x.isEmpty() || y.isEmpty()) return if (a.trim().equals(b.trim(), ignoreCase = true)) 1f else 0f
        return x.intersect(y).size.toFloat() / minOf(x.size, y.size)
    }

    private fun buildPolishedCues(): List<SrtCue> {
        val snapshot = ArrayList<SrtCue>(finalizedCues.size + recoveredCues.size + 1)
        for (c in finalizedCues) snapshot.add(c.copy())
        for (c in recoveredCues) snapshot.add(c.copy())
        if (pendingWords.isNotEmpty()) {
            buildCueFromWords(pendingWords)?.let { snapshot.add(it) }
        }
        if (snapshot.isEmpty()) return emptyList()
        snapshot.sortBy { it.startMs }

        // 1) Deduplicate exact back-to-back stutter hallucinations
        val deduped = ArrayList<SrtCue>(snapshot.size)
        for (cue in snapshot) {
            val prev = deduped.lastOrNull()
            if (prev != null &&
                prev.text.equals(cue.text, ignoreCase = true) &&
                cue.startMs - prev.endMs < 180L
            ) {
                prev.endMs = maxOf(prev.endMs, cue.endMs)
                continue
            }
            deduped.add(cue)
        }

        // 2) Orphan-word rescue: merge stray 1-word fragments back into continuous speech
        val merged = ArrayList<SrtCue>(deduped.size)
        val maxMergedChars = maxCueChars
        val maxMergedDurMs = 5000L
        var idx = 0
        while (idx < deduped.size) {
            val cur = deduped[idx]
            val isOrphan = if (isCjkLanguage) cur.text.length <= 2 else cur.wordCount <= 1 && cur.text.length <= 8
            if (isOrphan && !endsWithStrongSentencePunct(cur.text)) {
                val prev = merged.lastOrNull()
                val next = deduped.getOrNull(idx + 1)
                val gapPrev = if (prev != null) (cur.startMs - prev.endMs) else Long.MAX_VALUE
                val gapNext = if (next != null) (next.startMs - cur.endMs) else Long.MAX_VALUE

                val canMergePrev = prev != null &&
                    prev.isBackgroundTop == cur.isBackgroundTop &&
                    gapPrev in -50L..420L &&
                    !endsWithStrongSentencePunct(prev.text) &&
                    (prev.text.length + cur.text.length + 1) <= maxMergedChars &&
                    (cur.endMs - prev.startMs) <= maxMergedDurMs

                val canMergeNext = next != null &&
                    next.isBackgroundTop == cur.isBackgroundTop &&
                    gapNext in -50L..420L &&
                    (cur.text.length + next.text.length + 1) <= maxMergedChars &&
                    (next.endMs - cur.startMs) <= maxMergedDurMs

                if (canMergePrev && (!canMergeNext || gapPrev <= gapNext)) {
                    prev!!.text = joinTwoTexts(prev.text, cur.text)
                    prev.endMs = maxOf(prev.endMs, cur.endMs)
                    prev.wordCount += cur.wordCount
                    idx++
                    continue
                } else if (canMergeNext) {
                    next!!.text = joinTwoTexts(cur.text, next.text)
                    next.startMs = minOf(cur.startMs, next.startMs)
                    next.wordCount += cur.wordCount
                    idx++
                    continue
                }
            }
            merged.add(cur)
            idx++
        }

        // 3) Measure raw loudness (dBFS) per cue -> adaptive episode baseline for Background/Quiet (Top {\an8}) vs Main/Loud (Bottom)
        val cueDbs = FloatArray(merged.size) { Float.NEGATIVE_INFINITY }
        val validDbs = ArrayList<Float>(merged.size)
        for (i in merged.indices) {
            val rms = computeCueRms(merged[i].startMs, merged[i].endMs, useSpeechBand = false)
            if (rms > 0.002f) {
                val db = (20.0 * log10(rms.toDouble())).toFloat()
                cueDbs[i] = db
                validDbs.add(db)
            }
        }
        if (validDbs.size >= 4) {
            validDbs.sort()
            val baselineDb = validDbs[(validDbs.size * 60) / 100]
            val quietCutoffDb = baselineDb - 8f
            for (i in merged.indices) {
                if (!merged[i].isBackgroundTop) {
                    val db = cueDbs[i]
                    merged[i].isBackgroundTop = db.isFinite() && db <= quietCutoffDb && db > -50f
                }
            }
        }

        // 4) Tight acoustic endpoint refinement (ZERO cascading forward delay!)
        val minGapMs = 40L
        for (i in merged.indices) {
            val cue = merged[i]
            val next = merged.getOrNull(i + 1)
            cue.startMs = cue.startMs.coerceAtLeast(0L)
            refineEndWithEnergy(cue, next)
            if (next != null) {
                // Allow quiet TOP cue and main BOTTOM cue to coexist cleanly without cutting either one off!
                if (cue.isBackgroundTop == next.isBackgroundTop && cue.endMs > next.startMs - minGapMs) {
                    cue.endMs = (next.startMs - minGapMs).coerceAtLeast(cue.startMs + 100L)
                }
            } else {
                cue.endMs = cue.endMs.coerceAtLeast(cue.startMs + 180L)
            }
        }

        // Short replies stay long enough to be read, without running into the next line.
        for (i in merged.indices) {
            val cue = merged[i]
            val wanted = cue.startMs + maxOf(900L, cue.text.length * if (isCjkLanguage) 110L else 55L)
            if (cue.endMs >= wanted) continue
            val nextStart = merged.asSequence().drop(i + 1)
                .firstOrNull { it.isBackgroundTop == cue.isBackgroundTop }?.startMs ?: Long.MAX_VALUE
            cue.endMs = maxOf(cue.endMs, minOf(wanted, nextStart - minGapMs))
        }

        return merged
    }

    @Synchronized
    private fun computeCueRms(startMs: Long, endMs: Long, useSpeechBand: Boolean): Float {
        val frames = if (useSpeechBand) speechRmsFrames else rawRmsFrames
        if (frames.isEmpty()) return 0f
        val f0 = (startMs / 40L).toInt().coerceIn(0, frames.lastIndex)
        val f1 = (endMs / 40L).toInt().coerceIn(f0, frames.lastIndex)
        var sum = 0f
        var cnt = 0
        for (f in f0..f1) {
            sum += frames[f]
            cnt++
        }
        return if (cnt > 0) sum / cnt else 0f
    }

    @Synchronized
    private fun refineEndWithEnergy(cue: SrtCue, next: SrtCue?) {
        if (rawRmsFrames.isEmpty()) return
        val cueMeanRms = computeCueRms(cue.startMs, cue.endMs, useSpeechBand = false)
        if (cueMeanRms < 0.004f) return
        val activeThreshold = (cueMeanRms * 0.28f).coerceAtLeast(0.003f)

        val rawEndFrame = (cue.endMs / 40L).toInt().coerceIn(0, rawRmsFrames.lastIndex)
        val startFrame = (cue.startMs / 40L).toInt().coerceIn(0, rawEndFrame)

        var lastActive = rawEndFrame
        var trimCount = 0
        while (lastActive > startFrame + 4 && trimCount < 8 && rawRmsFrames[lastActive] < activeThreshold) {
            lastActive--
            trimCount++
        }
        if (trimCount >= 2) {
            cue.endMs = maxOf(cue.startMs + 160L, (lastActive + 1) * 40L)
            return
        }

        val maxFrame = if (next != null && next.isBackgroundTop == cue.isBackgroundTop) {
            ((next.startMs - 50L) / 40L).toInt().coerceAtMost(rawEndFrame + 4)
        } else {
            minOf(rawRmsFrames.lastIndex, rawEndFrame + 4)
        }
        var f = rawEndFrame + 1
        while (f <= maxFrame && f <= rawRmsFrames.lastIndex && rawRmsFrames[f] >= activeThreshold) {
            cue.endMs = (f + 1) * 40L
            f++
        }
    }

    fun renderSrt(): String {
        val cues = buildPolishedCues()
        if (cues.isEmpty()) return ""
        val sb = StringBuilder(cues.size * 92)
        var outNum = 1
        for (cue in cues) {
            val clean = wrapLines(cue.text, isCjk = isCjkLanguage || containsCjk(cue.text))
            if (clean.isBlank()) continue
            val positioned = if (cue.isBackgroundTop) "{\\an8}$clean" else clean
            sb.append(outNum++).append('\n')
            sb.append(formatSrtTime(cue.startMs)).append(" --> ").append(formatSrtTime(cue.endMs)).append('\n')
            sb.append(positioned).append("\n\n")
        }
        return sb.toString()
    }

    fun writeAtomic(targetFile: File): Boolean {
        val content = renderSrt()
        if (content.isBlank()) return false
        targetFile.parentFile?.mkdirs()
        val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
        return try {
            tmp.writeText(content, Charsets.UTF_8)
            if (targetFile.exists()) targetFile.delete()
            if (!tmp.renameTo(targetFile)) {
                tmp.copyTo(targetFile, overwrite = true)
                tmp.delete()
            }
            true
        } catch (_: Throwable) {
            tmp.delete()
            false
        }
    }

    private fun flushReadyPending(finalFlush: Boolean) {
        val hardPauseSec = if (isCjkLanguage) 0.42 else 0.48
        val phrasePauseSec = if (isCjkLanguage) 0.26 else 0.30
        val maxDurationSec = 4.5
        val maxChars = maxCueChars

        var i = 0
        while (i < pendingWords.size) {
            val chunk = pendingWords.subList(0, i + 1)
            val w = pendingWords[i]
            val next = pendingWords.getOrNull(i + 1)
            val textSoFar = joinWords(chunk)
            val wordCount = chunk.count { it.text.isNotBlank() && it.text != "\n" && it.text != "\n\n" }
            val hasSubstantialPhrase = if (isCjkLanguage) textSoFar.length >= 6 else wordCount >= 3
            val durationSec = w.endSec - chunk.first().startSec
            val gapAfter = if (next != null) (next.startSec - w.endSec) else Double.MAX_VALUE

            val isParaBreak = w.text == "\n\n"
            val isSoftLineBreak = w.text == "\n" && (if (isCjkLanguage) textSoFar.length >= 8 else wordCount >= 4)
            val isHardPause = next != null && gapAfter >= hardPauseSec
            val isPhrasePause = next != null && gapAfter >= phrasePauseSec && hasSubstantialPhrase
            val isSentenceEnd = isSentenceEndToken(w.text) && !isAbbreviation(w.text) &&
                (next == null || gapAfter >= 0.18 || (if (isCjkLanguage) textSoFar.length >= 4 else wordCount >= 2))
            val isLast = (i == pendingWords.lastIndex)

            // Adding the next token would overflow the cue: cut before it, whatever the pauses are.
            val nextOverflows = next != null && textSoFar.length + next.text.trim().length > maxChars
            val shouldSplit = when {
                isParaBreak -> true
                isSoftLineBreak -> true
                isHardPause -> true
                isPhrasePause -> true
                isSentenceEnd -> true
                nextOverflows -> true
                textSoFar.length >= maxChars * 2 / 3 && isSoftBreakToken(w.text) -> true
                durationSec >= maxDurationSec -> true
                finalFlush && isLast -> true
                else -> false
            }

            if (shouldSplit) {
                buildCueFromWords(chunk)?.let { finalizedCues.add(it) }
                pendingWords.subList(0, i + 1).clear()
                i = 0
            } else {
                i++
            }
        }
    }

    private fun buildCueFromWords(words: List<TimedWord>): SrtCue? {
        val filtered = words.filter { it.text.isNotBlank() && it.text != "\n" && it.text != "\n\n" }
        if (filtered.isEmpty()) return null
        val text = joinWords(filtered).trim()
        if (text.isBlank() || isNonSpeechNoise(text)) return null
        val startMs = (filtered.first().startSec * 1000.0).toLong().coerceAtLeast(0L)
        val endMs = (filtered.last().endSec * 1000.0).toLong().coerceAtLeast(startMs + 160L)
        return SrtCue(startMs, endMs, text, filtered.size)
    }

    private fun joinTwoTexts(a: String, b: String): String {
        val left = a.trim()
        val right = b.trim()
        if (left.isEmpty()) return right
        if (right.isEmpty()) return left
        val cjkJoin = containsCjk(left.last().toString()) && containsCjk(right.first().toString())
        return if (cjkJoin || startsWithClosingPunct(right)) "$left$right" else "$left $right"
    }

    private fun joinWords(words: List<TimedWord>): String {
        val sb = StringBuilder()
        var prevCjk = false
        for (w in words) {
            val t = w.text.replace("\n", " ").trim()
            if (t.isEmpty()) continue
            val curCjk = containsCjk(t)
            if (sb.isNotEmpty() && !w.join && !(prevCjk && curCjk) && !startsWithClosingPunct(t)) {
                sb.append(' ')
            }
            sb.append(t)
            prevCjk = curCjk
        }
        return sb.toString().replace(Regex("\\s{2,}"), " ").trim()
    }

    private fun wrapLines(text: String, isCjk: Boolean): String {
        val maxPerLine = if (isCjk) 16 else 38
        if (text.length <= maxPerLine) return text
        if (isCjk) {
            val mid = text.length / 2
            val searchStart = (mid - 5).coerceAtLeast(1)
            val searchEnd = (mid + 5).coerceAtMost(text.length - 1)
            var splitAt = mid
            for (idx in searchStart..searchEnd) {
                if (text[idx] in "、，。！？ ") {
                    splitAt = idx + 1
                    break
                }
            }
            if (splitAt == mid) {
                for (idx in searchStart..searchEnd) {
                    if (text[idx] in "はがをにのでもとへ" && idx + 1 < text.length) {
                        splitAt = idx + 1
                        break
                    }
                }
            }
            val l1 = text.substring(0, splitAt).trim()
            val l2 = text.substring(splitAt).trim()
            return if (l2.isEmpty()) l1 else "$l1\n$l2"
        }
        val words = text.split(' ')
        if (words.size <= 1) return text
        var bestIdx = words.size / 2
        var bestDiff = Int.MAX_VALUE
        for (i in 1 until words.size) {
            val l1 = words.subList(0, i).joinToString(" ").length
            val l2 = words.subList(i, words.size).joinToString(" ").length
            val diff = kotlin.math.abs(l1 - l2)
            if (l1 <= maxPerLine + 4 && l2 <= maxPerLine + 4 && diff < bestDiff) {
                bestDiff = diff
                bestIdx = i
            }
        }
        return words.subList(0, bestIdx).joinToString(" ") + "\n" +
            words.subList(bestIdx, words.size).joinToString(" ")
    }

    private fun isNonSpeechNoise(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed == "\n" || trimmed == "\n\n") return false
        return sfxNoiseRegex.matches(trimmed)
    }

    private fun isAbbreviation(t: String): Boolean =
        t.trim().lowercase(Locale.ROOT) in commonAbbreviations

    private fun endsWithStrongSentencePunct(t: String): Boolean {
        val s = t.trim()
        if (s.isEmpty()) return false
        return s.last() in ".?!।。？！۔" && !isAbbreviation(s)
    }

    private fun isSentenceEndToken(t: String): Boolean {
        val s = t.trim()
        if (s.isEmpty()) return false
        return s.last() in ".?!।。？！۔"
    }

    private fun isSoftBreakToken(t: String): Boolean {
        val s = t.trim()
        if (s.isEmpty()) return false
        return s.last() in ",;:、，—…"
    }

    private fun startsWithClosingPunct(t: String): Boolean {
        val first = t.firstOrNull() ?: return false
        return first in ".,!?;:)]}।。！？、，۔"
    }

    private fun containsCjk(s: String): Boolean = s.any { ch ->
        ch in '\u3040'..'\u30FF' ||
            ch in '\u4E00'..'\u9FFF' ||
            ch in '\uAC00'..'\uD7AF'
    }

    private fun formatSrtTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }
}
