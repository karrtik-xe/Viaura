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
            if (isNonSpeechNoise(text)) continue
            val start = obj.optDouble("start", -1.0)
            val end = obj.optDouble("end", -1.0)
            if (start < 0.0 || end < start) continue
            val join = obj.optBoolean("join", false)
            pendingWords.add(TimedWord(text, start, end, join))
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

    /**
     * Scans uncovered gaps >= 1.8s after Pass 1 where the 220–3400 Hz speech band shows
     * sustained vocal energy (possible missed quiet/background/crowd dialogue).
     */
    @Synchronized
    fun findMissingSpeechGaps(totalDurationMs: Long, maxWindows: Int = 22): List<SpeechGapWindow> {
        if (speechRmsFrames.isEmpty()) return emptyList()
        val endLimitMs = if (totalDurationMs > 0L) totalDurationMs else speechRmsFrames.size * 40L
        val sortedExisting = ArrayList<SrtCue>(finalizedCues).sortedBy { it.startMs }

        // Compute adaptive noise threshold from speech-band energy
        val nonZero = speechRmsFrames.filter { it > 0.001f }.sorted()
        if (nonZero.size < 20) return emptyList()
        val noiseFloor = nonZero[(nonZero.size * 20) / 100]
        val activeCutoff = maxOf(0.008f, noiseFloor * 2.4f)

        val candidates = ArrayList<SpeechGapWindow>()
        var cursorMs = 0L
        val checkGap: (Long, Long) -> Unit = { gStart, gEnd ->
            val len = gEnd - gStart
            if (len >= 1800L) {
                val f0 = (gStart / 40L).toInt().coerceIn(0, speechRmsFrames.lastIndex)
                val f1 = (gEnd / 40L).toInt().coerceIn(f0, speechRmsFrames.lastIndex)
                var activeFrames = 0
                var sumSpeech = 0f
                for (f in f0..f1) {
                    val v = speechRmsFrames[f]
                    if (v >= activeCutoff) {
                        activeFrames++
                        sumSpeech += v
                    }
                }
                // At least ~0.36s (9 frames) of real vocal-band energy in this missed gap
                if (activeFrames >= 9) {
                    val winStart = (gStart - 250L).coerceAtLeast(0L)
                    val winEnd = (gEnd + 250L).coerceAtMost(endLimitMs).coerceAtMost(winStart + 24_000L)
                    candidates.add(SpeechGapWindow(winStart, winEnd, sumSpeech / activeFrames))
                }
            }
        }

        for (c in sortedExisting) {
            if (c.startMs > cursorMs) checkGap(cursorMs, c.startMs)
            cursorMs = maxOf(cursorMs, c.endMs)
        }
        if (endLimitMs > cursorMs) checkGap(cursorMs, endLimitMs)

        // Pick top-scoring vocal gaps (sorted chronologically for clean progress)
        return candidates
            .sortedByDescending { it.score }
            .take(maxWindows)
            .sortedBy { it.startMs }
    }

    /**
     * Merges cues recovered from Pass 2 boosted speech windows into the subtitle timeline.
     * Recovered cues that were missed in Pass 1 are tagged {\an8} (Top) as background/quiet speech!
     */
    fun mergeRecoveredWords(jsonArrayStr: String?, windowStartSec: Double): Int {
        if (jsonArrayStr.isNullOrBlank()) return 0
        val temp = TinyAsrSrtBuilder(isCjkLanguage = isCjkLanguage)
        val arr = try { JSONArray(jsonArrayStr) } catch (_: Throwable) { return 0 }
        val shifted = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val copy = org.json.JSONObject(obj.toString())
            val s = copy.optDouble("start", -1.0)
            val e = copy.optDouble("end", -1.0)
            if (s < 0.0 || e < s) continue
            copy.put("start", s + windowStartSec)
            copy.put("end", e + windowStartSec)
            shifted.put(copy)
        }
        if (shifted.length() == 0) return 0
        temp.appendWordsJson(shifted.toString())
        temp.finalizeAll()
        var added = 0
        for (cue in temp.finalizedCues) {
            val text = cue.text.trim()
            if (text.isBlank() || isNonSpeechNoise(text)) continue
            val overlapsExisting = finalizedCues.any { existing ->
                val overlapStart = maxOf(existing.startMs, cue.startMs)
                val overlapEnd = minOf(existing.endMs, cue.endMs)
                (overlapEnd - overlapStart) > 250L
            }
            if (!overlapsExisting) {
                cue.isBackgroundTop = true
                recoveredCues.add(cue)
                added++
            }
        }
        return added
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
        val maxMergedChars = if (isCjkLanguage) 40 else 84
        val maxMergedDurMs = 5800L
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
            val quietCutoffDb = baselineDb - 6.5f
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
        val hardPauseSec = if (isCjkLanguage) 0.50 else 0.56
        val phrasePauseSec = if (isCjkLanguage) 0.32 else 0.36
        val maxDurationSec = 5.2
        val maxChars = if (isCjkLanguage) 36 else 76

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
            val reachedLimit = textSoFar.length >= maxChars || durationSec >= maxDurationSec
            val isLast = (i == pendingWords.lastIndex)

            val shouldSplit = when {
                isParaBreak -> true
                isSoftLineBreak -> true
                isHardPause -> true
                isPhrasePause -> true
                isSentenceEnd -> true
                reachedLimit && (next == null || isSoftBreakToken(w.text) || gapAfter >= 0.12 ||
                    textSoFar.length >= maxChars + 10 || durationSec >= maxDurationSec + 0.9) -> true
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
        val maxPerLine = if (isCjk) 19 else 40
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
