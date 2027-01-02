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
class TinyAsrSrtBuilder(
    private val isCjkLanguage: Boolean = false,
    private val logger: ((String) -> Unit)? = null,
    /** tinyasr language code, used only for language-specific segmentation rules. */
    private val languageCode: String = ""
) {
    companion object {
        /** Pause >= 300 ms (from word timestamps OR 10 ms acoustic silence) starts a new cue. */
        const val PAUSE_SPLIT_MS = 300L
        /** Longer pauses are required where the text says the sentence is still going on. */
        const val PAUSE_AFTER_COMMA_MS = 500L
        const val PAUSE_AFTER_CONNECTOR_MS = 600L
        const val PAUSE_AFTER_ELLIPSIS_MS = 900L
        /** Quiet run inside a word's own time span that means the span was stretched over silence. */
        private const val STRETCH_SILENCE_MS = 200L
        /** Slightly longer quiet run required before trimming a word's trailing end (protects soft final syllables). */
        private const val END_STRETCH_SILENCE_MS = 300L
        /** Korean is spaced but double width. */
        const val MAX_CUE_CHARS_KO = 24
        private const val MIN_READABLE_FLOOR_MS = 400L
        private const val MIN_READABLE_CEIL_MS = 1000L
        private const val READABLE_MS_PER_CHAR = 30L
        /** Max duration of a single cue even during unbroken speech. */
        const val MAX_CUE_DURATION_MS = 3000L
        /** Max characters per cue even during unbroken speech (Latin / Indic / RTL scripts). */
        const val MAX_CUE_CHARS = 42
        /** Max characters per cue for CJK scripts (fits 2 lines × 15–16 chars without mid-word cuts). */
        const val MAX_CUE_CHARS_CJK = 30
        /** Start cue 10 ms before voice onset; end 10 ms after voice end. */
        const val CUE_EDGE_PAD_MS = 10L
        /** Minimum gap between two cues on the same vertical position (no overlap). */
        const val MIN_CUE_GAP_MS = 10L
        /** Pass-2 speech region detector: minimum active speech duration (~100 ms). */
        const val MIN_SPEECH_REGION_MS = 100L
        /** Pass-2 speech region detector: padding before & after each region (250–300 ms). */
        const val SPEECH_REGION_PAD_MS = 275L
        /** Longest believable time span of one CJK token: base + per character, never trimmed below the minimum. */
        private const val CJK_TOKEN_BASE_SEC = 1.2
        private const val CJK_TOKEN_SEC_PER_CHAR = 0.25
        private const val CJK_MIN_STRETCH_SEC = 3.0
        private const val CJK_END_LINGER_MS = 500L
    }

    data class WordTimelineEntry(
        val text: String,
        val origStartSec: Double,
        val origEndSec: Double,
        val source: String,
        val join: Boolean,
        val language: String = ""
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

    // var: the temporary builder used by mergeRecoveredWords reads the same audio evidence.
    private var evidence = SubtitleSpeechEvidence()

    fun recordRmsFrame(rawRms: Float, speechBandRms: Float) = evidence.recordRmsFrame(rawRms, speechBandRms)

    fun recordSideEnergy(ptsMs: Long, sideRms: Float, midRms: Float) =
        evidence.recordSideEnergy(ptsMs, sideRms, midRms)

    fun recordPitchFrame(pcm: FloatArray, count: Int) = evidence.recordPitchFrame(pcm, count)

    /** Stretches with voice-band energy (including sparse cues) still needing recognition. */
    fun findUncoveredSpeech(totalDurationMs: Long, budgetShare: Float, sensitivity: Float): List<SpeechGapWindow> =
        evidence.findUncoveredSpeech(finalizedCues + recoveredCues, totalDurationMs, budgetShare, sensitivity, isCjkLanguage, logger)

    fun findBackgroundVoiceWindows(maxWindows: Int = 120): List<SpeechGapWindow> =
        evidence.findBackgroundVoiceWindows(maxWindows)

    private val pendingWords = ArrayList<TimedWord>()
    private val finalizedCues = ArrayList<SrtCue>()
    private val recoveredCues = ArrayList<SrtCue>()
    private val wordTimeline = ArrayList<WordTimelineEntry>()

    /** Read-only snapshot of every accepted word across Pass 1 and Pass 2 (for integrity checks). */
    fun getWordTimeline(): List<WordTimelineEntry> = wordTimeline.toList()

    private val baseLanguage = languageCode.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
    private val rules = SubtitleTextRules(isCjkLanguage, baseLanguage)

    private val maxCueChars = when {
        isCjkLanguage -> MAX_CUE_CHARS_CJK
        baseLanguage == "ko" -> MAX_CUE_CHARS_KO
        else -> MAX_CUE_CHARS
    }

    private var rawValidWordCount = 0
    private var droppedNoiseTokenCount = 0
    private var nextCueIsNewSpeaker = false

    /**
     * Real silence between two words. tinyasr starts a word where the previous one ended, so the pause
     * often lies inside either word's time span: the search covers both words, and only a quiet run
     * with speech on both sides counts.
     */
    private fun acousticPause(w: TimedWord, next: TimedWord): SubtitleSpeechEvidence.QuietRun? {
        val a = evidence.analyzeRange(w.startSec + 0.06, maxOf(next.endSec - 0.04, next.startSec + 0.05)) ?: return null
        var best: SubtitleSpeechEvidence.QuietRun? = null
        for (i in a.runs.indices) {
            val r = a.runs[i]
            if (!a.voicedBefore[i] || !a.voicedAfter[i]) continue
            if (best == null || r.lengthSec > best.lengthSec) best = r
        }
        return best
    }

    /** Text shows the sentence is unfinished: a short hesitation there is not a new dialogue. */
    private fun requiredPauseSec(w: TimedWord): Double {
        val token = w.text.trim()
        val ms = when {
            rules.isEllipsisToken(token) -> PAUSE_AFTER_ELLIPSIS_MS
            rules.isSoftBreakToken(token) -> PAUSE_AFTER_COMMA_MS
            rules.isConnector(token) -> PAUSE_AFTER_CONNECTOR_MS
            else -> PAUSE_SPLIT_MS
        }
        return ms / 1000.0
    }

    /** A clear jump in voice pitch after word [i] starts a new cue even with zero pause. */
    private fun isSpeakerChange(i: Int): Boolean {
        val w = pendingWords[i]
        val next = pendingWords.getOrNull(i + 1) ?: return false
        if (next.join) return false
        val before = evidence.medianPitch(pendingWords[maxOf(0, i - 3)].startSec, w.endSec)
        val after = evidence.medianPitch(next.startSec, pendingWords[minOf(pendingWords.lastIndex, i + 2)].endSec)
        if (before <= 0f || after <= 0f) return false
        val ratio = maxOf(before, after) / minOf(before, after)
        // Rising intonation inside a sentence also moves the pitch: without any gap only a big jump counts.
        val hasGap = next.startSec - w.endSec >= 0.08 || (acousticPause(w, next)?.lengthSec ?: 0.0) >= 0.08
        return ratio >= 1.8f || (ratio >= 1.45f && (hasGap || rules.isSoftBreakToken(w.text)))
    }

    /** Where a too long line is best cut: sentence/clause punct, real gap, balanced halves. */
    private fun bestBreakIndex(last: Int): Int {
        if (last <= 0) return 0
        // Length of the whole sentence, so the pieces come out even instead of leaving one word over.
        var sentenceLength = 0
        for (word in pendingWords) {
            sentenceLength += word.text.trim().length + 1
            if (rules.isSentenceEndToken(word.text) || sentenceLength > maxCueChars * 4) break
        }
        val pieces = (sentenceLength + maxCueChars - 1) / maxCueChars
        val target = (sentenceLength / pieces.coerceAtLeast(1)).coerceIn(1, maxCueChars)
        var best = last
        var bestScore = Double.NEGATIVE_INFINITY
        var length = 0
        for (j in 0 until last) {
            val word = pendingWords[j]
            length += word.text.trim().length + 1
            val next = pendingWords.getOrNull(j + 1) ?: continue
            if (next.join && !isCjkLanguage) continue
            val gap = maxOf(next.startSec - word.endSec, acousticPause(word, next)?.lengthSec ?: 0.0)
            val leftTrim = word.text.trim()
            val rightTrim = next.text.trim()
            val punctBonus = when {
                rules.isSentenceEndToken(word.text) -> 1.0
                rules.isSoftBreakToken(word.text) -> 0.55
                isCjkLanguage && leftTrim.lastOrNull()?.let { rules.isCjkBreakBoundary(it) } == true -> 0.38
                else -> 0.0
            }
            val balance = 1.0 - (kotlin.math.abs(length - target).toDouble() / target).coerceAtMost(1.0)
            // Strongly protect character names, joined CJK words/katakana and word groups from mid-word splits.
            val joinPenalty = if (next.join && isCjkLanguage && gap < 0.08) 0.9 else 0.0
            val penalty = (if (rules.splitsWordGroup(leftTrim, rightTrim)) 0.85 else 0.0) + joinPenalty
            val score = gap.coerceIn(0.0, 1.0) + punctBonus + 0.4 * balance - penalty + 0.02 * j / (last + 1)
            if (score > bestScore) {
                bestScore = score
                best = j
            }
        }
        return best
    }

    val finalizedCueCount: Int
        get() = finalizedCues.size + recoveredCues.size

    val cueCount: Int
        get() = finalizedCues.size + recoveredCues.size + if (pendingWords.isNotEmpty()) 1 else 0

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
            // Keep punctuation tokens without duplicating terminal punctuation (e.g. "。." -> "。").
            if (rules.punctOnlyRegex.matches(text.trim())) {
                val last = pendingWords.lastOrNull()
                if (last != null) {
                    pendingWords[pendingWords.lastIndex] = last.copy(text = rules.appendPunctuation(last.text, text))
                } else {
                    logger?.invoke("DROP_RAW reason=leading_punct text='$text' start=$start end=$end")
                }
                continue
            }
            if (rules.isNonSpeechNoise(text)) {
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
                wordTimeline.add(WordTimelineEntry(text, start, end, "pass1", join, languageCode))
                logger?.invoke("RAW_WORD text='$text' start=${"%.3f".format(Locale.US, start)} end=${"%.3f".format(Locale.US, end)} join=$join")
            }
            prepareToken(TimedWord(text, start, end, join)).forEach { pendingWords.addAll(splitOversizedToken(it)) }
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
     * Japanese / Chinese tokens can be a whole phrase. A time span far too long for its text was
     * stretched back over music or silence, so its start moves up to the speech. Two sentences inside
     * one token (often two speakers) are separated so each gets its own cue.
     */
    private fun prepareToken(word: TimedWord): List<TimedWord> {
        if (!isCjkLanguage) return listOf(word)
        val letters = word.text.count { it.isLetterOrDigit() }
        if (letters == 0) return listOf(word)
        val span = word.endSec - word.startSec
        val pieces = rules.splitSentences(word.text.trim())
        if (pieces.size <= 1) {
            val allowed = maxOf(CJK_MIN_STRETCH_SEC, CJK_TOKEN_BASE_SEC + CJK_TOKEN_SEC_PER_CHAR * letters)
            return listOf(if (span > allowed) word.copy(startSec = word.endSec - allowed) else word)
        }
        val needs = pieces.map { CJK_TOKEN_BASE_SEC / 2 + CJK_TOKEN_SEC_PER_CHAR * it.count(Char::isLetterOrDigit) }
        // Time to spare means a silence between the sentences: the first keeps the start, the last the end.
        val spare = maxOf(0.0, span - needs.sum())
        val scale = minOf(1.0, span / needs.sum())
        var from = word.startSec
        return pieces.mapIndexed { index, piece ->
            val length = needs[index] * scale
            val to = from + length
            val result = TimedWord(piece, from, minOf(to, word.endSec), if (index == 0) word.join else true)
            from = to + spare / (pieces.size - 1)
            result
        }
    }

    /** The engine may return a whole phrase as one token: cut it so no cue can grow without limit. */
    private fun splitOversizedToken(word: TimedWord): List<TimedWord> {
        val limit = if (isCjkLanguage) 28 else 32
        val text = word.text.trim()
        if (text.length <= limit) return listOf(word)
        val pieces = rules.splitText(text, limit)
        val total = pieces.sumOf { it.length }.coerceAtLeast(1)
        var done = 0
        return pieces.mapIndexed { index, piece ->
            val start = word.startSec + (word.endSec - word.startSec) * done / total
            done += piece.length
            val end = word.startSec + (word.endSec - word.startSec) * done / total
            TimedWord(piece, start, end, if (index == 0) word.join else isCjkLanguage)
        }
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
            if (rules.isNonSpeechNoise(text) && !rules.punctOnlyRegex.matches(text)) {
                logger?.invoke("PASS2_DROP reason=sfx_noise text='$text' t=${"%.3f".format(Locale.US, mid)}")
                continue
            }
            if (!background && isAlreadyCovered(rules.normalizeWord(text), (s * 1000.0).toLong(), (e * 1000.0).toLong(), existing)) {
                logger?.invoke("PASS2_DROP reason=already_covered text='$text' t=${"%.3f".format(Locale.US, mid)}")
                continue
            }
            missingWords.put(org.json.JSONObject(obj.toString()).put("start", s).put("end", e))
        }
        if (missingWords.length() == 0) return 0
        val temp = TinyAsrSrtBuilder(isCjkLanguage = isCjkLanguage, languageCode = languageCode)
        temp.evidence = evidence
        temp.appendWordsJson(missingWords.toString())
        temp.finalizeAll()
        val source = if (background) "pass2_side" else "pass2_gap"
        var added = 0
        for (cue in temp.finalizedCues) {
            val text = cue.text.trim()
            if (text.isBlank() || rules.isNonSpeechNoise(text) || rules.isLikelyHallucination(text, cue.endMs - cue.startMs)) {
                logger?.invoke("PASS2_DROP reason=hallucination text='$text' ${cue.startMs}..${cue.endMs}ms")
                continue
            }
            if (rules.isLikelyPass2NoiseFiller(text) &&
                (background || evidence.isSteadySound(cue.startMs, cue.endMs) || cue.endMs - cue.startMs < 250L)
            ) {
                logger?.invoke("PASS2_DROP reason=noise_filler text='$text' ${cue.startMs}..${cue.endMs}ms")
                continue
            }
            if (rules.isPureLatinNonLoanword(text)) {
                logger?.invoke("PASS2_DROP reason=wrong_script_noise text='$text' ${cue.startMs}..${cue.endMs}ms")
                continue
            }
            if (!background && evidence.isSteadySound(cue.startMs, cue.endMs)) {
                logger?.invoke("PASS2_DROP reason=steady_sound text='$text' ${cue.startMs}..${cue.endMs}ms")
                continue
            }
            val overlapping = existing.filter { it.startMs < cue.endMs && it.endMs > cue.startMs }
            if (!background && isCjkLanguage && overlapping.any { rules.isSameLine(it.text, text) }) {
                logger?.invoke("PASS2_DROP reason=cjk_duplicate text='$text' ${cue.startMs}..${cue.endMs}ms")
                continue
            }
            if (background) {
                val letters = rules.normalizeWord(text)
                // Keep short replies ("No", "Go", "हाँ", "好"); a lone Latin letter is noise.
                if (letters.isEmpty() || (letters.length == 1 && letters[0] in 'a'..'z')) continue
                if (overlapping.any { rules.isSameLine(it.text, text) } || echoesMainLine(text, cue.startMs, cue.endMs)) {
                    logger?.invoke("PASS2_DROP reason=echo_of_main text='$text' ${cue.startMs}..${cue.endMs}ms")
                    continue
                }
                if (!evidence.hasSideVoice(cue.startMs, cue.endMs)) {
                    logger?.invoke("PASS2_DROP reason=no_side_energy text='$text' ${cue.startMs}..${cue.endMs}ms")
                    continue
                }
                cue.isBackgroundTop = overlapping.isNotEmpty()
                cue.fromSideSignal = true
            }
            for (entry in temp.wordTimeline) {
                val midMs = ((entry.origStartSec + entry.origEndSec) * 500.0).toLong()
                if (midMs in (cue.startMs - 300L)..(cue.endMs + 300L)) {
                    wordTimeline.add(entry.copy(source = source))
                    logger?.invoke("PASS2_KEEP text='${entry.text}' start=${entry.origStartSec} end=${entry.origEndSec} bg=$background")
                }
            }
            if (background || !joinWithNeighbour(cue)) recoveredCues.add(cue)
            added++
        }
        return added
    }

    /**
     * Checks textual duplicate separately from temporal overlap. A recovered word is rejected ONLY
     * when the same normalized text already appears in an overlapping or immediately touching cue
     * (never purely because its timestamp overlaps another cue's window).
     */
    private fun isAlreadyCovered(norm: String, startMs: Long, endMs: Long, cues: List<SrtCue>): Boolean {
        if (norm.isEmpty()) return false
        for (cue in cues) {
            if (cue.isBackgroundTop) continue
            val distance = maxOf(cue.startMs - endMs, startMs - cue.endMs)
            if (isCjkLanguage || rules.containsCjk(norm)) {
                val cueNorm = rules.normalizeWord(cue.text)
                if (cueNorm.isEmpty()) continue
                if (distance <= 0L) {
                    if (cueNorm == norm) return true
                    if (norm.length >= 3 && cueNorm.contains(norm)) return true
                    if (cueNorm.length >= 3 && norm.contains(cueNorm)) return true
                    if (norm.length >= 3 && cueNorm.length >= 3 && rules.similarity(cueNorm, norm) >= 0.45f) return true
                } else if (distance <= 200L && cueNorm == norm) {
                    return true
                } else if (distance <= 600L && norm.length >= 3 && cueNorm.length >= 3 &&
                    (cueNorm.contains(norm) || norm.contains(cueNorm))
                ) {
                    return true
                }
                continue
            }
            if (distance > 120L) continue
            val words = cue.text.split(Regex("\\s+"))
            // Duplicate only if the exact normalized word is already inside the overlapping/adjacent cue.
            if (distance <= 0L && words.any { rules.normalizeWord(it) == norm }) return true
            if (distance <= 120L) {
                val edge = if (startMs >= cue.endMs) words.lastOrNull() else words.firstOrNull()
                if (edge != null && rules.normalizeWord(edge) == norm) return true
            }
        }
        return false
    }

    /** A word the first pass dropped from the start or end of a line goes back into that line. */
    private fun joinWithNeighbour(found: SrtCue): Boolean {
        for (list in listOf(finalizedCues, recoveredCues)) {
            for (cue in list) {
                if (cue.isBackgroundTop || cue.fromSideSignal) continue
                val after = found.startMs - cue.endMs
                val before = cue.startMs - found.endMs
                val first: SrtCue
                val second: SrtCue
                if (after in 0L..120L) {
                    first = cue; second = found
                } else if (before in 0L..120L) {
                    first = found; second = cue
                } else continue
                if (rules.isSentenceEndToken(first.text) || rules.isEllipsisToken(first.text)) continue
                val text = rules.joinTwoTexts(first.text, second.text)
                if (text.length > maxCueChars || second.endMs - first.startMs > MAX_CUE_DURATION_MS) continue
                cue.startMs = first.startMs
                cue.endMs = second.endMs
                cue.text = text
                cue.wordCount += found.wordCount
                return true
            }
        }
        return false
    }

    /** Main dialogue leaking into the side signal comes back as the same words/characters near that time. */
    private fun echoesMainLine(text: String, startMs: Long, endMs: Long): Boolean {
        if (isCjkLanguage || rules.containsCjk(text)) {
            val target = rules.normalizeWord(text)
            if (target.isEmpty()) return false
            val padMs = if (target.length >= 3) 3500L else 1200L
            val nearbyTokens = wordTimeline.asSequence()
                .filter { it.source == "pass1" && it.origEndSec * 1000.0 > startMs - padMs && it.origStartSec * 1000.0 < endMs + padMs }
                .map { rules.normalizeWord(it.text) }
                .filter { it.isNotEmpty() }
                .toList()
            if (nearbyTokens.isEmpty()) return false
            val nearbyJoined = nearbyTokens.joinToString("")
            if (target.length < 3) return nearbyTokens.any { it == target } || nearbyJoined == target
            if (nearbyJoined.contains(target)) return true
            return target.length >= 4 && rules.similarity(target, nearbyJoined) >= 0.35f
        }
        val words = text.split(Regex("\\s+")).map { rules.normalizeWord(it) }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val nearby = wordTimeline.asSequence()
            .filter { it.origEndSec * 1000.0 > startMs - 1200L && it.origStartSec * 1000.0 < endMs + 1200L }
            .map { rules.normalizeWord(it.text) }.toSet()
        return words.count { it in nearby } * 10 >= words.size * 6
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
            val rms = evidence.cueLevel(merged[i].startMs, merged[i].endMs)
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
                    val looksLikeSoloFiller = rules.isLikelyPass2NoiseFiller(merged[i].text) && !merged[i].fromSideSignal
                    merged[i].isBackgroundTop = !looksLikeSoloFiller && db.isFinite() && db <= cutoff && db > -50f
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
                // The voice found only off-centre is the secondary one; between two such, the louder stays down.
                val aIsMain = if (a.fromSideSignal != b.fromSideSignal) !a.fromSideSignal
                    else evidence.cueLevel(a.startMs, a.endMs) >= evidence.cueLevel(b.startMs, b.endMs)
                a.isBackgroundTop = !aIsMain
                b.isBackgroundTop = aIsMain
            }
        }

        // Refine cue boundaries on 10 ms speech-band frames: 10 ms before onset, 10 ms after end.
        if (evidence.speechFrameCount >= 100) {
            evidence.alignToVoice(merged, MIN_CUE_GAP_MS)
        } else {
            for (cue in merged) {
                cue.startMs = (cue.startMs - CUE_EDGE_PAD_MS).coerceAtLeast(0L)
                cue.endMs = (cue.endMs + CUE_EDGE_PAD_MS).coerceAtLeast(cue.startMs + 20L)
            }
        }

        return validateCues(merged)
    }

    /** Drops sustained clusters of wrong-script Latin song/music hallucinations on non-Latin tracks. */
    private fun dropWrongScriptMusicClusters(cues: List<SrtCue>): List<SrtCue> {
        if (!rules.isNonLatinLanguage || cues.size < 3) return cues
        val drop = BooleanArray(cues.size)
        var i = 0
        while (i < cues.size) {
            if (!rules.isPureLatinNonLoanword(cues[i].text)) {
                i++
                continue
            }
            var j = i
            while (j < cues.size && rules.isPureLatinNonLoanword(cues[j].text)) j++
            val count = j - i
            val spanMs = cues[j - 1].endMs - cues[i].startMs
            if (count >= 3 && spanMs >= 2500L) {
                for (k in i until j) {
                    drop[k] = true
                    logger?.invoke("FINAL_DROP reason=wrong_script_cluster text='${cues[k].text}' ${cues[k].startMs}..${cues[k].endMs}ms")
                }
            }
            i = j
        }
        return cues.filterIndexed { idx, _ -> !drop[idx] }
    }

    /** Final validation stage: clean punctuation, drop stutter/music hallucinations, chronological order, zero same-layer overlap. */
    private fun validateCues(cues: MutableList<SrtCue>): List<SrtCue> {
        val cleaned = cues.mapNotNull { cue ->
            val fixed = rules.cleanCueText(cue.text)
            if (fixed.isBlank() || rules.isJapaneseGrunt(fixed)) null else { cue.text = fixed; cue }
        }.sortedWith(compareBy<SrtCue> { it.startMs }.thenBy { it.endMs })
        val sorted = dropWrongScriptMusicClusters(cleaned)
        val valid = ArrayList<SrtCue>(sorted.size)
        val previous = HashMap<Boolean, SrtCue>()
        for (cue in sorted) {
            if (cue.startMs < 0L) cue.startMs = 0L
            if (cue.endMs <= cue.startMs) cue.endMs = cue.startMs + 20L
            val prev = previous[cue.isBackgroundTop]
            if (prev != null) {
                val overlap = minOf(prev.endMs, cue.endMs) - cue.startMs
                val gap = cue.startMs - prev.endMs
                val prevDur = prev.endMs - prev.startMs
                val cueDur = cue.endMs - cue.startMs
                val sameDup = overlap > 0L && (
                    (rules.normalizeWord(prev.text) == rules.normalizeWord(cue.text) &&
                        overlap * 2L > minOf(prevDur, cueDur)) ||
                        (overlap >= 150L && rules.isSameLine(prev.text, cue.text))
                    )
                val stutterDup = (gap in -200L..100L && minOf(prevDur, cueDur) <= 220L ||
                    gap in -200L..20L && minOf(prevDur, cueDur) <= 420L) &&
                    rules.isNearDuplicateFragment(prev.text, cue.text)
                if (sameDup || stutterDup) {
                    // Keep whichever duplicate holds more complete text instead of chopping prev/cue to a sliver.
                    if (cue.text.length > prev.text.length) {
                        prev.text = cue.text
                    }
                    prev.endMs = maxOf(prev.endMs, cue.endMs)
                    logger?.invoke("FINAL_DROP reason=${if (stutterDup && !sameDup) "stutter_fragment" else "duplicate"} text='${cue.text}' ${cue.startMs}..${cue.endMs}ms")
                    continue
                }
                if (cue.startMs < prev.endMs + MIN_CUE_GAP_MS) {
                    // Genuine side-signal overlap goes to TOP if free; otherwise trim the earlier line
                    // instead of delaying the next cue's onset (same-layer overlap never pushes cues late).
                    val topPrev = previous[!cue.isBackgroundTop]
                    val topFree = topPrev == null || cue.startMs >= topPrev.endMs + MIN_CUE_GAP_MS
                    if (!cue.isBackgroundTop && (cue.fromSideSignal || prev.fromSideSignal) && overlap >= 200L && topFree) {
                        cue.isBackgroundTop = true
                    } else if (cue.startMs - MIN_CUE_GAP_MS - prev.startMs >= 100L) {
                        prev.endMs = cue.startMs - MIN_CUE_GAP_MS
                    } else {
                        cue.startMs = prev.endMs + MIN_CUE_GAP_MS
                        if (cue.endMs <= cue.startMs) cue.endMs = cue.startMs + 100L
                    }
                }
            }
            if (cue.endMs - cue.startMs > 10_000L) {
                // CJK word times stretch backwards: keep the spoken end, not the silent beginning.
                if (isCjkLanguage) cue.startMs = cue.endMs - 10_000L else cue.endMs = cue.startMs + 10_000L
            }
            if (cue.endMs - cue.startMs < 60L) cue.endMs = cue.startMs + 60L
            previous[cue.isBackgroundTop] = cue
            valid.add(cue)
        }
        // Very short lines stay a little longer, only into silence that is really free.
        val nextStart = HashMap<Boolean, Long>()
        for (i in valid.indices.reversed()) {
            val cue = valid[i]
            val wanted = (cue.text.length * READABLE_MS_PER_CHAR).coerceIn(MIN_READABLE_FLOOR_MS, MIN_READABLE_CEIL_MS)
            // Broadcast-style CJK subtitles stay a moment after the voice; only free time is used.
            val lingerEnd = if (isCjkLanguage) minOf(cue.endMs + CJK_END_LINGER_MS, cue.startMs + 10_000L) else cue.endMs
            val wantedEnd = maxOf(cue.startMs + wanted, lingerEnd)
            if (cue.endMs < wantedEnd) {
                val limit = (nextStart[cue.isBackgroundTop] ?: Long.MAX_VALUE) - MIN_CUE_GAP_MS
                cue.endMs = maxOf(cue.endMs, minOf(wantedEnd, limit))
            }
            nextStart[cue.isBackgroundTop] = cue.startMs
        }
        if (logger != null) {
            for (c in valid) logger.invoke("FINAL_CUE ${c.startMs}..${c.endMs}ms layer=${if (c.isBackgroundTop) "TOP" else "BOTTOM"} text='${c.text}'")
        }
        val finalWordCount = valid.sumOf { it.text.split(Regex("\\s+")).count(String::isNotBlank) }
        logger?.invoke(
            "FINAL_CUES rawValidWords=$rawValidWordCount droppedNoise=$droppedNoiseTokenCount cues=${valid.size} finalWords=$finalWordCount"
        )
        return valid
    }

    fun renderSrt(): String {
        val cues = buildPolishedCues()
        if (cues.isEmpty()) return ""
        val sb = StringBuilder(cues.size * 92)
        var outNum = 1
        for (cue in cues) {
            val clean = rules.wrapLines(cue.text, isCjk = isCjkLanguage || rules.containsCjk(cue.text))
            if (clean.isBlank()) continue
            val positioned = if (cue.isBackgroundTop) "{\\an8}$clean" else clean
            sb.append(outNum++).append('\n')
            sb.append(rules.formatSrtTime(cue.startMs)).append(" --> ").append(rules.formatSrtTime(cue.endMs)).append('\n')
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
            // rename() replaces the old file in one step, so the player never finds it missing.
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
        val maxDurationSec = MAX_CUE_DURATION_MS / 1000.0

        var i = 0
        while (i < pendingWords.size) {
            val chunk = pendingWords.subList(0, i + 1)
            val w = pendingWords[i]
            val next = pendingWords.getOrNull(i + 1)
            val textSoFar = rules.joinWords(chunk)
            val wordCount = chunk.count { it.text.isNotBlank() && it.text != "\n" && it.text != "\n\n" }
            val durationSec = w.endSec - chunk.first().startSec
            val quiet = if (next != null) acousticPause(w, next) else null
            val effectiveGap = if (next != null) maxOf(next.startSec - w.endSec, quiet?.lengthSec ?: 0.0) else Double.MAX_VALUE

            val isParaBreak = w.text == "\n\n"
            val isSoftLineBreak = w.text == "\n" && (if (isCjkLanguage) textSoFar.length >= 8 else wordCount >= 4)
            // Always break on real sentence endings (".", "?", "!", "।", "。", "？", "！"), even after a 1-word reply.
            // Chinese / Japanese characters arrive as "join" words, which must not hide their sentence ends.
            val isSentenceEnd = rules.isSentenceEndToken(w.text) && !rules.isAbbreviation(w.text) &&
                (next == null || !next.join || rules.containsCjk(w.text) || rules.stripTrailingClosers(w.text).lastOrNull() in rules.CJK_ENDS)
            val isHardPause = next != null && effectiveGap >= requiredPauseSec(w)
            val isLast = (i == pendingWords.lastIndex)

            val nextOverflows = next != null &&
                textSoFar.length + next.text.trim().length + (if (next.join || isCjkLanguage) 0 else 1) > maxCueChars
            val speakerChange = next != null && isSpeakerChange(i)
            val naturalSplit = isParaBreak || isSoftLineBreak || isSentenceEnd || isHardPause ||
                speakerChange || (finalFlush && isLast)
            val forcedSplit = !naturalSplit && (nextOverflows || durationSec >= maxDurationSec)

            if (naturalSplit || forcedSplit) {
                val cut = if (forcedSplit) bestBreakIndex(i) else i
                val left = pendingWords[cut]
                val right = pendingWords.getOrNull(cut + 1)
                val boundary = when {
                    right == null -> null
                    cut == i -> quiet
                    else -> acousticPause(left, right)
                }?.takeIf { it.lengthSec * 1000.0 >= STRETCH_SILENCE_MS }
                // Put the two cues on either side of the silence, not wherever the word times fell.
                var endOverride: Double? = null
                if (boundary != null && right != null) {
                    if (boundary.startSec > left.startSec) endOverride = boundary.startSec
                    if (boundary.endSec < right.endSec) {
                        pendingWords[cut + 1] = right.copy(startSec = boundary.endSec)
                    }
                }
                buildCueFromWords(pendingWords.subList(0, cut + 1), endOverride)?.let {
                    it.newSpeaker = nextCueIsNewSpeaker
                    finalizedCues.add(it)
                    logger?.invoke(
                        "CUE ${it.startMs}..${it.endMs}ms reason=" + when {
                            forcedSplit -> if (nextOverflows) "max_chars" else "max_duration"
                            isSentenceEnd -> "sentence_end"
                            isHardPause -> "pause_${(effectiveGap * 1000).toInt()}ms"
                            speakerChange -> "pitch_change"
                            isParaBreak || isSoftLineBreak -> "line_break"
                            else -> "end_of_audio"
                        } + " text='${it.text}'"
                    )
                }
                nextCueIsNewSpeaker = speakerChange && cut == i
                pendingWords.subList(0, cut + 1).clear()
                i = 0
            } else {
                i++
            }
        }
    }

    private fun buildCueFromWords(words: List<TimedWord>, endOverrideSec: Double? = null): SrtCue? {
        val filtered = words.filter { it.text.isNotBlank() && it.text != "\n" && it.text != "\n\n" }
        if (filtered.isEmpty()) return null
        val text = rules.joinWords(filtered).trim()
        if (text.isBlank() || rules.isNonSpeechNoise(text)) return null
        val first = filtered.first()
        val last = filtered.last()
        var startSec = first.startSec
        var endSec = endOverrideSec?.coerceAtMost(last.endSec) ?: last.endSec

        // A word stretched back over silence starts where its sound starts.
        evidence.analyzeRange(startSec, minOf(first.endSec, endSec))?.let { a ->
            for (r in a.runs.indices) {
                val run = a.runs[r]
                // Only silence with no speech before it: never skip over the beginning of the word.
                if (!a.voicedBefore[r] && a.voicedAfter[r] && run.lengthSec * 1000.0 >= STRETCH_SILENCE_MS) {
                    startSec = run.endSec
                }
            }
        }
        // A word stretched forward over silence ends where its sound ends (higher bar preserves soft final syllables).
        evidence.analyzeRange(maxOf(last.startSec, startSec), endSec)?.let { a ->
            for (r in a.runs.indices) {
                val run = a.runs[r]
                if (a.voicedBefore[r] && !a.voicedAfter[r] && run.lengthSec * 1000.0 >= END_STRETCH_SILENCE_MS) {
                    endSec = run.startSec
                    break
                }
            }
        }
        val startMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
        val endMs = (endSec * 1000.0).toLong().coerceAtLeast(startMs + 20L)
        return SrtCue(startMs, endMs, text, filtered.size)
    }
}
