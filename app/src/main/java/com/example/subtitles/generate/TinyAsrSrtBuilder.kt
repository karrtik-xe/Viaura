package com.example.subtitles.generate

import org.json.JSONArray
import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Converts tinyasr's VAD-aligned word-level timestamps into tightly synced SRT cues:
 * - Uses {\an8} inside standard .srt lines for quiet/background/crowd speech (TOP) and normal BOTTOM for foreground speech
 * - Supports Pass 2 missing-dialogue gap detection & cue merging via 40ms speech-band (220–3400 Hz) RMS envelope
 * - Zero cascading delay, orphan-word rescue, and Japanese/CJK-aware line wrapping
 * Feature: Generate Subtitles (On-Device ASR). Entry point: TinyAsrSubtitleGenerator.
 * Documented in: brain/categories/subtitles.md.
 */
class TinyAsrSrtBuilder(
    private val isCjkLanguage: Boolean = false,
    private val logger: ((String) -> Unit)? = null
) {
    companion object {
        /** Pause >= 300 ms (from word timestamps OR 10 ms acoustic silence) starts a new cue. */
        const val PAUSE_SPLIT_MS = 300L
        /** Max duration of a single cue even during unbroken speech. */
        const val MAX_CUE_DURATION_MS = 3000L
        /** Max characters per cue even during unbroken speech (Latin / Indic / RTL scripts). */
        const val MAX_CUE_CHARS = 42
        /** Max characters per cue for CJK scripts. */
        const val MAX_CUE_CHARS_CJK = 20
        /** Start cue 10 ms before voice onset; end 10 ms after voice end. */
        const val CUE_EDGE_PAD_MS = 10L
        /** Minimum gap between two cues on the same vertical position (no overlap). */
        const val MIN_CUE_GAP_MS = 10L
        /** Pass-2 speech region detector: minimum active speech duration (~100 ms). */
        const val MIN_SPEECH_REGION_MS = 100L
        /** Pass-2 speech region detector: padding before & after each region (250–300 ms). */
        const val SPEECH_REGION_PAD_MS = 275L
    }

    data class WordTimelineEntry(
        val text: String,
        val origStartSec: Double,
        val origEndSec: Double,
        val source: String,
        val join: Boolean
    )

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
        var isBackgroundTop: Boolean = false,
        var fromSideSignal: Boolean = false,
        var newSpeaker: Boolean = false
    )

    data class SpeechGapWindow(
        val startMs: Long,
        val endMs: Long,
        val score: Float
    )

    private val pendingWords = ArrayList<TimedWord>()
    private val finalizedCues = ArrayList<SrtCue>()
    private val recoveredCues = ArrayList<SrtCue>()
    private val wordTimeline = ArrayList<WordTimelineEntry>()
    private val rawRmsFrames = ArrayList<Float>(1024)
    private val speechRmsFrames = ArrayList<Float>(1024)

    /** Read-only snapshot of every accepted word across Pass 1 and Pass 2 (for integrity checks). */
    fun getWordTimeline(): List<WordTimelineEntry> = wordTimeline.toList()

    private val sfxNoiseRegex = Regex(
        pattern = """^(\s*[\[\(（【][^\]\)）】]{1,32}[\]\)）】]\s*|[♪♫♬♩★☆※\-—–…\.।。,\s]+)$""",
        option = RegexOption.IGNORE_CASE
    )

    private val maxCueChars = if (isCjkLanguage) MAX_CUE_CHARS_CJK else MAX_CUE_CHARS
    private val punctOnlyRegex = Regex("""^[.,!?;:…。！？、，।۔」』"')\]\-—–]+$""")
    private val sideFrames = ArrayList<SideEnergy>(4096)
    private var rawValidWordCount = 0
    private var droppedNoiseTokenCount = 0

    private data class SideEnergy(val ptsMs: Long, val side: Float, val mid: Float)

    @Synchronized
    fun recordSideEnergy(ptsMs: Long, sideRms: Float, midRms: Float) {
        sideFrames.add(SideEnergy(ptsMs, sideRms, midRms))
    }

    /** Voice pitch (Hz) of every 40 ms window, 0 = no clear voice. Internally buffers 10 ms frames. */
    private val pitchFrames = ArrayList<Float>(1024)
    private val pitchBuf = FloatArray(640)
    private var pitchBufCount = 0
    private var nextCueIsNewSpeaker = false

    fun recordPitchFrame(pcm: FloatArray, count: Int) {
        var idx = 0
        while (idx < count) {
            val take = minOf(count - idx, pitchBuf.size - pitchBufCount)
            pcm.copyInto(pitchBuf, pitchBufCount, idx, idx + take)
            pitchBufCount += take
            idx += take
            if (pitchBufCount >= pitchBuf.size) {
                val pitch = estimatePitch(pitchBuf, pitchBufCount)
                synchronized(this) { pitchFrames.add(pitch) }
                pitchBufCount = 0
            }
        }
    }

    /** Autocorrelation at 8 kHz, 80..400 Hz. */
    private fun estimatePitch(pcm: FloatArray, count: Int): Float {
        val n = count / 2
        if (n < 200) return 0f
        val x = FloatArray(n) { (pcm[it * 2] + pcm[it * 2 + 1]) * 0.5f }
        var energy = 0f
        for (v in x) energy += v * v
        if (energy / n < 0.0001f) return 0f
        val scores = FloatArray(101)
        var best = 0f
        // Running energy, so each lag only needs the cross product.
        val sums = FloatArray(n + 1)
        for (i in 0 until n) sums[i + 1] = sums[i] + x[i] * x[i]
        for (lag in 20..100) {
            var cross = 0f
            for (i in 0 until n - lag) cross += x[i] * x[i + lag]
            val a = sums[n - lag]
            val b = sums[n] - sums[lag]
            scores[lag] = if (a > 0f && b > 0f) cross / sqrt(a * b) else 0f
            if (scores[lag] > best) best = scores[lag]
        }
        if (best < 0.55f) return 0f
        // The shortest strong period, so a voice is not read one octave too low.
        var lag = 20
        while (lag < 100 && scores[lag] < best * 0.9f) lag++
        while (lag < 100 && scores[lag + 1] > scores[lag]) lag++
        return 8000f / lag
    }

    @Synchronized
    private fun medianPitch(startSec: Double, endSec: Double): Float {
        if (pitchFrames.isEmpty()) return 0f
        val from = (startSec * 25.0).toInt().coerceIn(0, pitchFrames.lastIndex)
        val to = (endSec * 25.0).toInt().coerceIn(from, pitchFrames.lastIndex)
        val voiced = pitchFrames.subList(from, to + 1).filter { it > 0f }.sorted()
        return if (voiced.size >= 5) voiced[voiced.size / 2] else 0f
    }

    /**
     * Checks the 10 ms speech-band RMS frames around [endSec]..[nextStartSec] for a real quiet valley
     * (breath / pause), even when tinyasr stretched the word timestamps so they appear to touch.
     */
    @Synchronized
    private fun acousticPauseSec(endSec: Double, nextStartSec: Double): Double {
        if (speechRmsFrames.size < 40) return 0.0
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS.toDouble()
        val from = ((endSec * 1000.0 - 50.0) / frameMs).toInt().coerceIn(0, speechRmsFrames.lastIndex)
        val to = ((nextStartSec * 1000.0 + 50.0) / frameMs).toInt().coerceIn(from, speechRmsFrames.lastIndex)
        if (to - from < 8) return 0.0

        val ctxFrom = (from - 40).coerceAtLeast(0)
        val ctxTo = (to + 40).coerceAtMost(speechRmsFrames.lastIndex)
        val window = speechRmsFrames.subList(ctxFrom, ctxTo + 1).sorted()
        val noise = window[window.size / 10]
        val peak = window[(window.size * 9) / 10]
        val quietLevel = maxOf(0.0045f, noise + (peak - noise) * 0.16f)

        var longestQuiet = 0
        var run = 0
        for (f in from..to) {
            if (speechRmsFrames[f] <= quietLevel) {
                run++
                if (run > longestQuiet) longestQuiet = run
            } else {
                run = 0
            }
        }
        return (longestQuiet * frameMs) / 1000.0
    }

    /** A clear jump in voice pitch after word [i] starts a new cue even with zero pause. */
    private fun isSpeakerChange(i: Int): Boolean {
        val w = pendingWords[i]
        val next = pendingWords.getOrNull(i + 1) ?: return false
        if (next.join) return false
        val before = medianPitch(pendingWords[maxOf(0, i - 3)].startSec, w.endSec)
        val after = medianPitch(next.startSec, pendingWords[minOf(pendingWords.lastIndex, i + 2)].endSec)
        if (before <= 0f || after <= 0f) return false
        return maxOf(before, after) / minOf(before, after) >= 1.45f
    }

    /** Where a too long line is best cut: sentence/clause punct, comma, or largest small gap. */
    private fun bestBreakIndex(last: Int): Int {
        if (last <= 0) return 0
        var best = last
        var bestScore = -1.0
        var length = 0
        for (j in 0 until last) {
            length += pendingWords[j].text.trim().length + 1
            val next = pendingWords.getOrNull(j + 1) ?: continue
            if (next.join && !isCjkLanguage) continue
            val gap = maxOf(next.startSec - pendingWords[j].endSec, acousticPauseSec(pendingWords[j].endSec, next.startSec))
            val punctBonus = when {
                isSentenceEndToken(pendingWords[j].text) -> 1.0
                isSoftBreakToken(pendingWords[j].text) -> 0.45
                else -> 0.0
            }
            // Prefer balanced splits over tiny 1-word leftovers when no punctuation is present.
            val balanceBonus = if (length >= maxCueChars / 3) 0.12 else 0.0
            val score = gap.coerceIn(0.0, 1.0) + punctBonus + balanceBonus + 0.02 * j / (last + 1)
            if (score > bestScore) {
                bestScore = score
                best = j
            }
        }
        return best
    }

    private val commonAbbreviations = setOf(
        "mr.", "mrs.", "ms.", "dr.", "st.", "jr.", "sr.", "vs.", "etc.", "e.g.", "i.e.", "prof."
    )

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
            val start = obj.optDouble("start", -1.0)
            val end = obj.optDouble("end", -1.0)
            if (text.isBlank() && text != "\n" && text != "\n\n") {
                logger?.invoke("DROP_RAW reason=blank start=$start end=$end")
                continue
            }
            // Keep punctuation tokens: they carry the sentence ends used for splitting.
            if (punctOnlyRegex.matches(text.trim())) {
                val last = pendingWords.lastOrNull()
                if (last != null) {
                    pendingWords[pendingWords.lastIndex] = last.copy(text = last.text + text.trim())
                } else {
                    logger?.invoke("DROP_RAW reason=leading_punct text='$text' start=$start end=$end")
                }
                continue
            }
            if (isNonSpeechNoise(text)) {
                droppedNoiseTokenCount++
                logger?.invoke("DROP_RAW reason=sfx_noise text='$text' start=$start end=$end")
                continue
            }
            if (start < 0.0 || end < start) {
                logger?.invoke("DROP_RAW reason=bad_time text='$text' start=$start end=$end")
                continue
            }
            val join = obj.optBoolean("join", false)
            if (text != "\n" && text != "\n\n") {
                rawValidWordCount++
                wordTimeline.add(WordTimelineEntry(text, start, end, "pass1", join))
                logger?.invoke("RAW_WORD text='$text' start=${"%.3f".format(Locale.US, start)} end=${"%.3f".format(Locale.US, end)} join=$join")
            }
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
     * Stretches that have voice-band energy but no subtitle. Speech rises and falls, steady music does
     * not, so windows are ranked by level and variation, up to [budgetShare] of the whole duration.
     */
    @Synchronized
    fun findUncoveredSpeech(totalDurationMs: Long, budgetShare: Float, sensitivity: Float): List<SpeechGapWindow> {
        if (speechRmsFrames.isEmpty()) return emptyList()
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS
        val endLimitMs = if (totalDurationMs > 0L) totalDurationMs else speechRmsFrames.size * frameMs
        val nonZero = speechRmsFrames.filter { it > 0.001f }.sorted()
        if (nonZero.size < 80) return emptyList()
        val cutoff = maxOf(0.005f, nonZero[(nonZero.size * 20) / 100] * sensitivity)

        val candidates = ArrayList<SpeechGapWindow>()
        val minFrames = maxOf(1, (MIN_SPEECH_REGION_MS / frameMs).toInt())
        fun checkGap(gapStart: Long, gapEnd: Long) {
            var start = gapStart
            while (gapEnd - start >= MIN_SPEECH_REGION_MS) {
                val end = minOf(gapEnd, start + 12_000L)
                val f0 = (start / frameMs).toInt().coerceIn(0, speechRmsFrames.lastIndex)
                val f1 = (end / frameMs).toInt().coerceIn(f0, speechRmsFrames.lastIndex)
                var first = -1
                var last = -1
                var active = 0
                var sum = 0f
                var squares = 0f
                for (f in f0..f1) {
                    val v = speechRmsFrames[f]
                    if (v >= cutoff) {
                        if (first < 0) first = f
                        last = f
                        active++
                        sum += v
                        squares += v * v
                    }
                }
                if (active >= minFrames) {
                    val mean = sum / active
                    val variation = sqrt((squares / active - mean * mean).coerceAtLeast(0f)) / mean
                    // Keep 250–300 ms padding around short speech so single words like "Haan"/"Ruko" aren't clipped.
                    val from = (first * frameMs - SPEECH_REGION_PAD_MS).coerceIn(0L, endLimitMs)
                    val to = ((last + 1) * frameMs + SPEECH_REGION_PAD_MS).coerceIn(from + MIN_SPEECH_REGION_MS, endLimitMs)
                    candidates.add(SpeechGapWindow(from, to, mean * (0.5f + variation)))
                }
                start = end
            }
        }
        var cursorMs = 0L
        for (c in (finalizedCues + recoveredCues).sortedBy { it.startMs }) {
            if (c.startMs > cursorMs) checkGap(cursorMs, c.startMs)
            cursorMs = maxOf(cursorMs, c.endMs)
        }
        if (endLimitMs > cursorMs) checkGap(cursorMs, endLimitMs)

        var budget = (endLimitMs * budgetShare).toLong()
        val picked = ArrayList<SpeechGapWindow>()
        for (window in candidates.sortedByDescending { it.score }) {
            val length = window.endMs - window.startMs
            if (length > budget) continue
            budget -= length
            picked.add(window)
        }
        return picked.sortedBy { it.startMs }
    }

    /**
     * Places where someone may be speaking off-centre while the main line is being spoken:
     * the stereo side / surround signal is strong during an existing cue.
     */
    @Synchronized
    fun findBackgroundVoiceWindows(maxWindows: Int = 120): List<SpeechGapWindow> {
        val windows = ArrayList<SpeechGapWindow>()
        // Check variation across frames in each 2 s stereo/surround bin so steady music isn't treated as speech.
        val bins = sideFrames.groupBy { it.ptsMs / 2_000L }
        for ((bin, frames) in bins) {
            if (frames.size < 2) continue
            val sideVals = frames.map { it.side }
            val side = sideVals.average().toFloat()
            val mid = frames.map { it.mid }.average().toFloat()
            if (side < 0.008f || side < mid * 0.12f) continue
            val variance = sideVals.map { (it - side) * (it - side) }.average().toFloat()
            val cv = sqrt(variance.coerceAtLeast(0f)) / side
            if (cv < 0.18f) continue // steady music pad, not dynamic human speech
            val start = bin * 2_000L
            val end = start + 2_000L
            windows.add(SpeechGapWindow(start, end, side * (0.5f + cv)))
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
     * Merges missing words recognised from a re-checked window. Works word-by-word so short single
     * words ("Haan", "Ruko", "Nahi", character names) are never discarded by overlap ratios.
     * [background] = taken from side / surround signal: placed on TOP if distinct from main voice.
     */
    fun mergeRecoveredWords(
        jsonArrayStr: String?,
        windowStartSec: Double,
        background: Boolean = false,
        targetStartSec: Double? = null,
        targetEndSec: Double? = null
    ): Int {
        if (jsonArrayStr.isNullOrBlank()) return 0
        val arr = try { JSONArray(jsonArrayStr) } catch (_: Throwable) { return 0 }
        val existing = finalizedCues + recoveredCues
        val missingWords = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val text = obj.optString("text", "").replace("\r", "").trim()
            if (text.isBlank()) continue
            val s = obj.optDouble("start", -1.0) + windowStartSec
            val e = obj.optDouble("end", -1.0) + windowStartSec
            if (s < 0.0 || e < s) continue
            val mid = (s + e) * 0.5
            if (targetStartSec != null && targetEndSec != null && (mid < targetStartSec || mid > targetEndSec)) {
                logger?.invoke("PASS2_DROP reason=outside_window text='$text' t=${"%.3f".format(Locale.US, mid)}")
                continue
            }
            if (isNonSpeechNoise(text)) {
                logger?.invoke("PASS2_DROP reason=sfx_noise text='$text' t=${"%.3f".format(Locale.US, mid)}")
                continue
            }
            val startMs = (s * 1000.0).toLong()
            val endMs = (e * 1000.0).toLong()
            val norm = normalizeWord(text)
            if (!background) {
                val alreadyCovered = existing.any { cue ->
                    val midInCue = startMs >= cue.startMs - 80L && endMs <= cue.endMs + 80L
                    val sameWordNear = norm.isNotEmpty() &&
                        mid >= (cue.startMs - 250L) / 1000.0 && mid <= (cue.endMs + 250L) / 1000.0 &&
                        cue.text.split(Regex("\\s+")).any { normalizeWord(it) == norm }
                    midInCue || sameWordNear
                }
                if (alreadyCovered) {
                    logger?.invoke("PASS2_DROP reason=already_covered text='$text' t=${"%.3f".format(Locale.US, mid)}")
                    continue
                }
            }
            wordTimeline.add(
                WordTimelineEntry(text, s, e, if (background) "pass2_side" else "pass2_gap", obj.optBoolean("join", false))
            )
            logger?.invoke("PASS2_KEEP text='$text' start=${"%.3f".format(Locale.US, s)} end=${"%.3f".format(Locale.US, e)} bg=$background")
            missingWords.put(org.json.JSONObject(obj.toString()).put("start", s).put("end", e))
        }
        if (missingWords.length() == 0) return 0
        val temp = TinyAsrSrtBuilder(isCjkLanguage = isCjkLanguage)
        temp.appendWordsJson(missingWords.toString())
        temp.finalizeAll()
        var added = 0
        for (cue in temp.finalizedCues) {
            val text = cue.text.trim()
            if (text.isBlank() || isNonSpeechNoise(text) || isLikelyHallucination(text, cue.endMs - cue.startMs)) {
                logger?.invoke("PASS2_DROP reason=hallucination text='$text' ${cue.startMs}..${cue.endMs}ms")
                continue
            }
            val overlapping = existing.filter { it.startMs < cue.endMs && it.endMs > cue.startMs }
            if (background) {
                // Keep short single words >= 2 chars (e.g. "No", "Go", "Hi", "हाँ").
                if (if (isCjkLanguage) text.length < 2 else text.length < 2) continue
                if (overlapping.any { isSameLine(it.text, text) }) continue
                cue.isBackgroundTop = overlapping.isNotEmpty()
                cue.fromSideSignal = true
            }
            recoveredCues.add(cue)
            added++
        }
        return added
    }

    private fun normalizeWord(raw: String): String =
        raw.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    /** Re-checks of noise sometimes produce looping text, or far more words than fit in the time. */
    private fun isLikelyHallucination(text: String, durationMs: Long): Boolean {
        val letters = text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
        if (letters.length >= 12 && letters.toSet().size <= 3) return true
        val words = text.lowercase(Locale.ROOT).split(' ').filter { it.isNotBlank() }
        if (words.size >= 6 && words.toSet().size * 3 <= words.size) return true
        return letters.length * 1000L / durationMs.coerceAtLeast(300L) > 35L
    }

    /** Whole words, not letter pairs: two different sentences of one language share many letter pairs. */
    private fun isSameLine(a: String, b: String): Boolean {
        if (isCjkLanguage) return similarity(a, b) >= 0.5f
        fun words(s: String) = s.lowercase(Locale.ROOT).split(Regex("\\s+"))
            .map { w -> w.trim { it in ".,!?;:\"'।…-" } }.filter { it.isNotEmpty() }.toSet()
        val x = words(a)
        val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return true
        return x.intersect(y).size.toFloat() / minOf(x.size, y.size) >= 0.6f
    }

    /** Share of the shorter text's character pairs that also occur in the other text. */
    private fun similarity(a: String, b: String): Float {
        fun pairs(s: String) = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.windowed(2).toSet()
        val x = pairs(a)
        val y = pairs(b)
        if (x.isEmpty() || y.isEmpty()) return if (a.trim().equals(b.trim(), ignoreCase = true)) 1f else 0f
        return x.intersect(y).size.toFloat() / minOf(x.size, y.size)
    }

    /** Returns the final ordered, non-overlapping cues (used by both SRT rendering and unit tests). */
    fun buildFinalCues(): List<SrtCue> = buildPolishedCues()

    private fun buildPolishedCues(): List<SrtCue> {
        val snapshot = ArrayList<SrtCue>(finalizedCues.size + recoveredCues.size + 1)
        for (c in finalizedCues) snapshot.add(c.copy())
        for (c in recoveredCues) snapshot.add(c.copy())
        if (pendingWords.isNotEmpty()) {
            buildCueFromWords(pendingWords)?.let { snapshot.add(it) }
        }
        if (snapshot.isEmpty()) return emptyList()
        snapshot.sortBy { it.startMs }

        // No destructive dedupe or orphan merging here: every raw word (including repeated
        // single words like "Haan. Haan." or short replies like "Ruko"/"Nahi") keeps its own cue.
        val merged = snapshot

        // Measure raw loudness (dBFS) per cue -> adaptive episode baseline for Background/Quiet (Top {\an8}) vs Main/Loud (Bottom)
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
            // Use a conservative -11 dB margin (plus neighbor hysteresis) so quiet solo scenes stay
            // cleanly on BOTTOM instead of flickering to TOP.
            val quietCutoffDb = baselineDb - 11f
            for (i in merged.indices) {
                if (!merged[i].isBackgroundTop) {
                    val db = cueDbs[i]
                    val prevTop = i > 0 && merged[i - 1].isBackgroundTop
                    val cutoff = if (prevTop) quietCutoffDb + 1.5f else quietCutoffDb
                    merged[i].isBackgroundTop = db.isFinite() && db <= cutoff && db > -50f
                }
            }
        }

        // Lines spoken simultaneously: keep louder speech on BOTTOM and secondary distinct speech on TOP.
        for (i in merged.indices) {
            for (j in i + 1 until merged.size) {
                val a = merged[i]
                val b = merged[j]
                if (b.startMs >= a.endMs) break
                val overlapMs = minOf(a.endMs, b.endMs) - b.startMs
                if (overlapMs < 200L || a.isBackgroundTop != b.isBackgroundTop) continue
                if (!a.fromSideSignal && !b.fromSideSignal) continue
                val aLouder = computeCueRms(a.startMs, a.endMs, true) >= computeCueRms(b.startMs, b.endMs, true)
                a.isBackgroundTop = !aLouder
                b.isBackgroundTop = aLouder
            }
        }

        // Refine cue boundaries on 10 ms speech-band frames: 10 ms before onset, 10 ms after end.
        if (speechRmsFrames.size >= 100) {
            alignToVoice(merged, MIN_CUE_GAP_MS)
        } else {
            for (cue in merged) {
                cue.startMs = (cue.startMs - CUE_EDGE_PAD_MS).coerceAtLeast(0L)
                cue.endMs = (cue.endMs + CUE_EDGE_PAD_MS).coerceAtLeast(cue.startMs + 20L)
            }
        }

        return validateCues(merged)
    }

    /** Final validation stage: chronological order, valid positive durations, zero same-layer overlap. */
    private fun validateCues(cues: MutableList<SrtCue>): List<SrtCue> {
        val valid = cues.filter { it.text.isNotBlank() }
            .sortedWith(compareBy<SrtCue> { it.startMs }.thenBy { it.endMs })
        val lastEndByLayer = HashMap<Boolean, Long>()
        for (cue in valid) {
            if (cue.startMs < 0L) cue.startMs = 0L
            val prevEnd = lastEndByLayer[cue.isBackgroundTop]
            if (prevEnd != null && cue.startMs < prevEnd + MIN_CUE_GAP_MS) {
                cue.startMs = prevEnd + MIN_CUE_GAP_MS
            }
            if (cue.endMs <= cue.startMs) cue.endMs = cue.startMs + 20L
            if (cue.endMs - cue.startMs > 10_000L) cue.endMs = cue.startMs + 10_000L
            lastEndByLayer[cue.isBackgroundTop] = cue.endMs
        }
        val finalWordCount = valid.sumOf { it.text.split(Regex("\\s+")).count(String::isNotBlank) }
        logger?.invoke(
            "FINAL_CUES rawValidWords=$rawValidWordCount droppedNoise=$droppedNoiseTokenCount cues=${valid.size} finalWords=$finalWordCount"
        )
        return valid
    }

    @Synchronized
    private fun computeCueRms(startMs: Long, endMs: Long, useSpeechBand: Boolean): Float {
        val frames = if (useSpeechBand) speechRmsFrames else rawRmsFrames
        if (frames.isEmpty()) return 0f
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS
        val f0 = (startMs / frameMs).toInt().coerceIn(0, frames.lastIndex)
        val f1 = (endMs / frameMs).toInt().coerceIn(f0, frames.lastIndex)
        var sum = 0f
        var cnt = 0
        for (f in f0..f1) {
            sum += frames[f]
            cnt++
        }
        return if (cnt > 0) sum / cnt else 0f
    }

    /**
     * Refines each cue's start and end on 10 ms speech-band energy frames:
     * - Cue start = 10 ms before real voice onset (requires sustained voice so brief music hits do not trigger early).
     * - Cue end   = 10 ms after real voice end (no artificial long trailing tail).
     * - Same-position cues never overlap (minimum gap [minGapMs]).
     */
    @Synchronized
    private fun alignToVoice(cues: List<SrtCue>, minGapMs: Long) {
        if (speechRmsFrames.size < 100) return
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS
        val globalAudible = speechRmsFrames.filter { it > 0.001f }.sorted()
        if (globalAudible.isEmpty()) return
        val globalNoise = globalAudible[globalAudible.size / 5]
        val last = speechRmsFrames.lastIndex
        fun frame(ms: Long) = (ms / frameMs).toInt().coerceIn(0, last)
        // Use a local ±3 s noise floor per cue so loud action scenes don't skew quiet dialogue thresholds.
        fun threshold(cue: SrtCue): Float {
            val f0 = frame(cue.startMs)
            val f1 = frame(cue.endMs)
            val ctx = speechRmsFrames.subList((f0 - 300).coerceAtLeast(0), (f1 + 300).coerceAtMost(last) + 1)
                .filter { it > 0.0005f }.sorted()
            val localNoise = if (ctx.size >= 20) ctx[ctx.size / 5] else globalNoise
            val inside = speechRmsFrames.subList(f0, f1 + 1).sorted()
            val level = inside[(inside.size * 3) / 4]
            return maxOf(0.004f, localNoise + (level - localNoise) * 0.25f)
        }
        val thresholds = cues.map { threshold(it) }
        val rawEnds = cues.map { it.endMs }

        // All starts first, so that no line's end is pushed over the next line's first word.
        for ((i, cue) in cues.withIndex()) {
            val active = thresholds[i]
            var floor = 0L
            for (p in i - 1 downTo 0) {
                if (cues[p].isBackgroundTop == cue.isBackgroundTop) {
                    floor = minOf(rawEnds[p], cue.startMs) + minGapMs
                    break
                }
            }
            val original = frame(cue.startMs)
            fun voiced(f: Int) = speechRmsFrames[f] >= active
            if (voiced(original)) {
                var f = original
                while (f > 0 && original - f < 24 && voiced(f - 1)) f--
                val silenceBefore = f >= 4 && !voiced(f - 1) && !voiced(f - 2) && !voiced(f - 3)
                if (silenceBefore) {
                    cue.startMs = maxOf(floor, f * frameMs - 10L).coerceIn(0L, cue.startMs)
                }
            } else {
                // Require 2 consecutive voiced frames so short music transients don't snap start early.
                var f = original
                while (f < last - 1 && f - original < 80 && !(voiced(f) && voiced(f + 1))) f++
                if (f < last - 1 && voiced(f) && voiced(f + 1)) {
                    cue.startMs = maxOf(cue.startMs, minOf(f * frameMs - 10L, cue.endMs - 120L))
                }
            }
        }

        for ((i, cue) in cues.withIndex()) {
            val active = thresholds[i] * 0.75f
            val nextStart = cues.asSequence().drop(i + 1)
                .firstOrNull { it.isBackgroundTop == cue.isBackgroundTop }?.startMs ?: Long.MAX_VALUE
            val original = frame(cue.endMs)
            var f = original
            var lastVoiced = original
            var quiet = 0
            // Allow up to 80 ms micro-dips inside the final syllable; stop once silence settles.
            while (f < last && f - original < 60 && quiet < 8) {
                f++
                if (speechRmsFrames[f] >= active) {
                    lastVoiced = f
                    quiet = 0
                } else quiet++
            }
            val end = maxOf(cue.endMs, (lastVoiced + 1) * frameMs) + 10L
            cue.endMs = minOf(end, nextStart - minGapMs).coerceAtLeast(cue.startMs + 120L)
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
        val hardPauseSec = PAUSE_SPLIT_MS / 1000.0
        val maxDurationSec = MAX_CUE_DURATION_MS / 1000.0
        val maxChars = maxCueChars

        var i = 0
        while (i < pendingWords.size) {
            val chunk = pendingWords.subList(0, i + 1)
            val w = pendingWords[i]
            val next = pendingWords.getOrNull(i + 1)
            val textSoFar = joinWords(chunk)
            val wordCount = chunk.count { it.text.isNotBlank() && it.text != "\n" && it.text != "\n\n" }
            val durationSec = w.endSec - chunk.first().startSec
            val wordGap = if (next != null) (next.startSec - w.endSec) else Double.MAX_VALUE
            val effectiveGap = if (next != null) maxOf(wordGap, acousticPauseSec(w.endSec, next.startSec)) else Double.MAX_VALUE

            val isParaBreak = w.text == "\n\n"
            val isSoftLineBreak = w.text == "\n" && (if (isCjkLanguage) textSoFar.length >= 8 else wordCount >= 4)
            // Always break on real sentence endings (".", "?", "!", "।", "。", "？", "！"), even after a 1-word reply.
            val isSentenceEnd = isSentenceEndToken(w.text) && !isAbbreviation(w.text) && (next == null || !next.join)
            val isHardPause = next != null && effectiveGap >= hardPauseSec
            val isLast = (i == pendingWords.lastIndex)

            val nextOverflows = next != null && textSoFar.length + next.text.trim().length > maxChars
            val speakerChange = next != null && isSpeakerChange(i)
            val naturalSplit = isParaBreak || isSoftLineBreak || isSentenceEnd || isHardPause ||
                speakerChange || (finalFlush && isLast)
            val forcedSplit = !naturalSplit && (nextOverflows || durationSec >= maxDurationSec)

            if (naturalSplit || forcedSplit) {
                val cut = if (forcedSplit) bestBreakIndex(i) else i
                buildCueFromWords(pendingWords.subList(0, cut + 1))?.let {
                    it.newSpeaker = nextCueIsNewSpeaker
                    finalizedCues.add(it)
                }
                nextCueIsNewSpeaker = speakerChange && cut == i
                pendingWords.subList(0, cut + 1).clear()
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
        val endMs = (filtered.last().endSec * 1000.0).toLong().coerceAtLeast(startMs + 20L)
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
        val maxPerLine = if (isCjk) 16 else 42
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
        var bestScore = Int.MAX_VALUE
        val weakEndings = setOf("a", "an", "the", "to", "of", "and", "or", "in", "on", "at", "for", "my", "your")
        for (i in 1 until words.size) {
            val l1 = words.subList(0, i).joinToString(" ").length
            val l2 = words.subList(i, words.size).joinToString(" ").length
            if (l1 > maxPerLine || l2 > maxPerLine) continue
            val previous = words[i - 1]
            var score = kotlin.math.abs(l1 - l2)
            if (previous.lastOrNull()?.let { it in ".,!?;:।…" } == true) score -= 10
            if (previous.lowercase(Locale.ROOT) in weakEndings) score += 8
            if (l1 > l2) score += 2
            if (score < bestScore) {
                bestScore = score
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

    private fun stripTrailingClosers(t: String): String =
        t.trim().trimEnd('"', '\'', '”', '’', ')', ']', '}', '」', '』', '】', '〉', '》')

    private fun isAbbreviation(t: String): Boolean {
        val core = stripTrailingClosers(t).lowercase(Locale.ROOT)
        if (core in commonAbbreviations) return true
        // Single-letter initials ("A.") and decimal numbers ("3.14") are not sentence boundaries.
        if (core.length == 2 && core[0].isLetter() && core[1] == '.') return true
        return core.any { it.isDigit() } && core.contains('.') && !core.endsWith('.')
    }

    private fun isEllipsisToken(t: String): Boolean {
        val s = stripTrailingClosers(t)
        return s.endsWith("...") || s.endsWith("…")
    }

    private fun endsWithStrongSentencePunct(t: String): Boolean {
        val s = stripTrailingClosers(t)
        if (s.isEmpty() || isEllipsisToken(s)) return false
        return s.last() in ".?!।॥。？！۔؟" && !isAbbreviation(s)
    }

    private fun isSentenceEndToken(t: String): Boolean {
        val s = stripTrailingClosers(t)
        if (s.isEmpty() || isEllipsisToken(s)) return false
        return s.last() in ".?!।॥。？！۔؟"
    }

    private fun isSoftBreakToken(t: String): Boolean {
        val s = stripTrailingClosers(t)
        if (s.isEmpty()) return false
        return s.last() in ",;:،؛、，—–…"
    }

    private fun startsWithClosingPunct(t: String): Boolean {
        val first = t.firstOrNull() ?: return false
        return first in ".,!?;:)]}।॥。！？、，۔؟،؛"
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
