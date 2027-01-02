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

    /** A clear jump in voice pitch after word [i] (or a short pause) = most likely another speaker. */
    private fun isSpeakerChange(i: Int): Boolean {
        val w = pendingWords[i]
        val next = pendingWords.getOrNull(i + 1) ?: return false
        if (next.join) return false
        val effectiveGap = maxOf(next.startSec - w.endSec, acousticPauseSec(w.endSec, next.startSec))
        if (effectiveGap < 0.06) return false
        val before = medianPitch(pendingWords[maxOf(0, i - 3)].startSec, w.endSec)
        val after = medianPitch(next.startSec, pendingWords[minOf(pendingWords.lastIndex, i + 2)].endSec)
        if (before <= 0f || after <= 0f) return false
        return maxOf(before, after) / minOf(before, after) >= 1.45f
    }

    /** Where a too long line is best cut: biggest real pause, sentence/clause punctuation, or safe boundary. */
    private fun bestBreakIndex(last: Int): Int {
        var best = last
        var bestScore = -1.0
        var length = 0
        for (j in 0..last) {
            length += pendingWords[j].text.trim().length + 1
            if (length < maxCueChars / 3) continue
            val next = pendingWords.getOrNull(j + 1) ?: continue
            if (next.join && !isCjkLanguage) continue
            val gap = maxOf(next.startSec - pendingWords[j].endSec, acousticPauseSec(pendingWords[j].endSec, next.startSec))
            val punctBonus = when {
                isSentenceEndToken(pendingWords[j].text) -> 0.8
                isSoftBreakToken(pendingWords[j].text) -> 0.25
                else -> 0.0
            }
            val score = gap.coerceIn(0.0, 1.0) + punctBonus + 0.05 * j / (last + 1)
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
        fun checkGap(gapStart: Long, gapEnd: Long) {
            var start = gapStart
            while (gapEnd - start >= 300L) {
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
                if (active >= 20) {
                    val mean = sum / active
                    val variation = sqrt((squares / active - mean * mean).coerceAtLeast(0f)) / mean
                    // Trim to where the sound actually is, so silence is not re-checked.
                    val from = maxOf(start, first * frameMs)
                    val to = minOf(end, (last + 1) * frameMs)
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
        val bins = sideFrames.groupBy { it.ptsMs / 2_000L }
        for ((bin, frames) in bins) {
            val side = frames.map { it.side }.average().toFloat()
            val mid = frames.map { it.mid }.average().toFloat()
            if (side < 0.006f || side < mid * 0.10f) continue
            val start = bin * 2_000L
            val end = start + 2_000L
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
            if (text.isBlank() || isNonSpeechNoise(text) || isLikelyHallucination(text, cue.endMs - cue.startMs)) continue
            val existing = finalizedCues + recoveredCues
            val overlapping = existing.filter { it.startMs < cue.endMs && it.endMs > cue.startMs }
            if (background) {
                if (if (isCjkLanguage) text.length < 3 else cue.wordCount < 2 && text.length < 4) continue
                if (overlapping.any { isSameLine(it.text, text) }) continue
                cue.isBackgroundTop = overlapping.isNotEmpty()
                cue.fromSideSignal = true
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

                val canMergePrev = prev != null && !cur.newSpeaker &&
                    prev.isBackgroundTop == cur.isBackgroundTop &&
                    gapPrev in -50L..240L &&
                    !endsWithStrongSentencePunct(prev.text) &&
                    (prev.text.length + cur.text.length + 1) <= maxMergedChars &&
                    (cur.endMs - prev.startMs) <= maxMergedDurMs

                val canMergeNext = next != null && !next.newSpeaker &&
                    next.isBackgroundTop == cur.isBackgroundTop &&
                    gapNext in -50L..240L &&
                    !endsWithStrongSentencePunct(cur.text) &&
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

        // 4) Lines spoken at the same time: the louder one stays at the bottom, the other goes to the top.
        val minGapMs = 10L
        for (i in merged.indices) {
            for (j in i + 1 until merged.size) {
                val a = merged[i]
                val b = merged[j]
                if (b.startMs >= a.endMs) break
                if (minOf(a.endMs, b.endMs) - b.startMs < 300L || a.isBackgroundTop != b.isBackgroundTop) continue
                // Only a line found on the side / surround signal is a real second voice.
                if (!a.fromSideSignal && !b.fromSideSignal) continue
                val aLouder = computeCueRms(a.startMs, a.endMs, true) >= computeCueRms(b.startMs, b.endMs, true)
                a.isBackgroundTop = !aLouder
                b.isBackgroundTop = aLouder
            }
        }

        // 5) Refine every cue on 10 ms speech-band frames: start 10 ms before voice, end 10 ms after voice.
        alignToVoice(merged, minGapMs)

        // Enforce only a safe minimum visibility floor without stretching past real speech into silence.
        for (i in merged.indices) {
            val cue = merged[i]
            val nextStart = merged.asSequence().drop(i + 1)
                .firstOrNull { it.isBackgroundTop == cue.isBackgroundTop }?.startMs ?: Long.MAX_VALUE
            val minEnd = cue.startMs + 350L
            if (cue.endMs < minEnd) cue.endMs = minOf(minEnd, nextStart - minGapMs).coerceAtLeast(cue.startMs + 120L)
            if (cue.endMs > nextStart - minGapMs && nextStart > cue.startMs + minGapMs) {
                cue.endMs = nextStart - minGapMs
            }
            cue.endMs = minOf(cue.endMs, cue.startMs + 7000L)
        }

        return merged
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
        val audible = speechRmsFrames.filter { it > 0.001f }.sorted()
        if (audible.isEmpty()) return
        val noise = audible[audible.size / 5]
        val last = speechRmsFrames.lastIndex
        fun frame(ms: Long) = (ms / frameMs).toInt().coerceIn(0, last)
        fun threshold(cue: SrtCue): Float {
            val inside = speechRmsFrames.subList(frame(cue.startMs), frame(cue.endMs) + 1).sorted()
            val level = inside[(inside.size * 3) / 4]
            return maxOf(0.004f, noise + (level - noise) * 0.25f)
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
        val hardPauseSec = if (isCjkLanguage) 0.28 else 0.30
        val phrasePauseSec = if (isCjkLanguage) 0.16 else 0.18
        val maxDurationSec = 4.2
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
            val wordGap = if (next != null) (next.startSec - w.endSec) else Double.MAX_VALUE
            val effectiveGap = if (next != null) maxOf(wordGap, acousticPauseSec(w.endSec, next.startSec)) else Double.MAX_VALUE

            val isParaBreak = w.text == "\n\n"
            val isSoftLineBreak = w.text == "\n" && (if (isCjkLanguage) textSoFar.length >= 8 else wordCount >= 4)
            // Always break on real sentence endings (".", "?", "!", "।", "。", "？", "！"), even after a 1-word reply.
            val isSentenceEnd = isSentenceEndToken(w.text) && !isAbbreviation(w.text) && (next == null || !next.join)
            val isClausePause = next != null && isSoftBreakToken(w.text) && effectiveGap >= phrasePauseSec &&
                (if (isCjkLanguage) textSoFar.length >= 4 else wordCount >= 2)
            val isHardPause = next != null && effectiveGap >= hardPauseSec
            val isPhrasePause = next != null && effectiveGap >= phrasePauseSec && hasSubstantialPhrase
            val isLast = (i == pendingWords.lastIndex)

            // Adding the next token would overflow the cue: cut at the best breath/punctuation before it.
            val nextOverflows = next != null && textSoFar.length + next.text.trim().length > maxChars
            val speakerChange = next != null && isSpeakerChange(i)
            val naturalSplit = isParaBreak || isSoftLineBreak || isSentenceEnd || isClausePause ||
                isHardPause || isPhrasePause || speakerChange ||
                (textSoFar.length >= maxChars * 2 / 3 && isSoftBreakToken(w.text)) ||
                (finalFlush && isLast)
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
        // Single-letter initials like "A." / "J."
        return core.length == 2 && core[0].isLetter() && core[1] == '.'
    }

    private fun endsWithStrongSentencePunct(t: String): Boolean {
        val s = stripTrailingClosers(t)
        if (s.isEmpty()) return false
        return s.last() in ".?!।。？！۔…" && !isAbbreviation(s)
    }

    private fun isSentenceEndToken(t: String): Boolean {
        val s = stripTrailingClosers(t)
        if (s.isEmpty()) return false
        return s.last() in ".?!।。？！۔…"
    }

    private fun isSoftBreakToken(t: String): Boolean {
        val s = stripTrailingClosers(t)
        if (s.isEmpty()) return false
        return s.last() in ",;:、，—–…"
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
