package com.example.subtitles.generate

import kotlin.math.sqrt

/**
 * Audio evidence collected while decoding (10 ms energy, stereo side energy, voice pitch) and everything
 * read from it: pauses, cue edge refinement, cue loudness and stretches that still need recognition.
 * Feature: Generate Subtitles (On-Device ASR). Entry point: TinyAsrSrtBuilder.
 * Documented in: brain/categories/subtitles.md.
 */
internal class SubtitleSpeechEvidence {
    // var: the temporary builder used by mergeRecoveredWords reads the same audio evidence.
    private var rawRmsFrames = ArrayList<Float>(1024)

    private var speechRmsFrames = ArrayList<Float>(1024)

    private val sideFrames = ArrayList<SideEnergy>(4096)

    private data class SideEnergy(val ptsMs: Long, val side: Float, val mid: Float)

    @Synchronized
    fun recordSideEnergy(ptsMs: Long, sideRms: Float, midRms: Float) {
        sideFrames.add(SideEnergy(ptsMs, sideRms, midRms))
    }

    /** Voice pitch (Hz) of every 40 ms window, 0 = no clear voice. Internally buffers 10 ms frames. */
    private var pitchFrames = ArrayList<Float>(1024)

    private val pitchBuf = FloatArray(640)

    private var pitchBufCount = 0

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
    fun medianPitch(startSec: Double, endSec: Double): Float {
        if (pitchFrames.isEmpty()) return 0f
        val from = (startSec * 25.0).toInt().coerceIn(0, pitchFrames.lastIndex)
        val to = (endSec * 25.0).toInt().coerceIn(from, pitchFrames.lastIndex)
        val voiced = pitchFrames.subList(from, to + 1).filter { it > 0f }.sorted()
        return if (voiced.size >= 5) voiced[voiced.size / 2] else 0f
    }

    /** A stretch of quiet 10 ms frames, in seconds. */
    data class QuietRun(val startSec: Double, val endSec: Double) {
        val lengthSec get() = endSec - startSec
    }

    /**
     * Quiet runs inside [fromSec]..[toSec], judged against the local noise floor and speech peak so that
     * steady background music does not hide a pause. [voicedBefore] / [voicedAfter] tell which runs
     * have speech on each side inside the range.
     */
    class RangeAnalysis(val runs: List<QuietRun>, val voicedBefore: List<Boolean>, val voicedAfter: List<Boolean>)

    @Synchronized
    fun analyzeRange(fromSec: Double, toSec: Double): RangeAnalysis? {
        if (speechRmsFrames.size < 40) return null
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS.toDouble()
        val from = (fromSec * 1000.0 / frameMs).toInt().coerceIn(0, speechRmsFrames.lastIndex)
        val to = (toSec * 1000.0 / frameMs).toInt().coerceIn(from, speechRmsFrames.lastIndex)
        if (to - from < 8) return null

        val window = speechRmsFrames.subList((from - 40).coerceAtLeast(0), (to + 40).coerceAtMost(speechRmsFrames.lastIndex) + 1).sorted()
        val noise = window[window.size / 10]
        val peak = window[(window.size * 9) / 10]
        // Never above about a third of the speech peak, so soft syllables are not mistaken for a pause.
        val quietLevel = maxOf(0.0045f, minOf(noise + (peak - noise) * 0.16f, peak * 0.35f))

        val runs = ArrayList<QuietRun>()
        val before = ArrayList<Boolean>()
        val runEnds = ArrayList<Int>()
        var runStart = -1
        var voiced = 0
        var lastVoicedStreakEnd = -1
        for (f in from..to) {
            if (speechRmsFrames[f] <= quietLevel) {
                if (runStart < 0) runStart = f
                voiced = 0
            } else {
                if (runStart >= 0) {
                    runs.add(QuietRun(runStart * frameMs / 1000.0, f * frameMs / 1000.0))
                    runEnds.add(f)
                    before.add(lastVoicedStreakEnd in 0 until runStart)
                    runStart = -1
                }
                voiced++
                // 3 frames (30 ms) in a row: a single click is not speech.
                if (voiced >= 3) lastVoicedStreakEnd = f
            }
        }
        if (runStart >= 0) {
            runs.add(QuietRun(runStart * frameMs / 1000.0, (to + 1) * frameMs / 1000.0))
            runEnds.add(to + 1)
            before.add(lastVoicedStreakEnd in 0 until runStart)
        }
        val after = runEnds.map { end ->
            var streak = 0
            var found = false
            var f = end
            while (f <= to && !found) {
                streak = if (speechRmsFrames[f] > quietLevel) streak + 1 else 0
                found = streak >= 3
                f++
            }
            found
        }
        return RangeAnalysis(runs, before, after)
    }

    @Synchronized
    fun recordRmsFrame(rawRms: Float, speechBandRms: Float) {
        rawRmsFrames.add(rawRms.coerceAtLeast(0f))
        speechRmsFrames.add(speechBandRms.coerceAtLeast(0f))
    }

    /**
     * Stretches that have voice-band energy but no subtitle, split at silences so that a short reply is
     * re-checked on its own instead of being buried inside a long window. Speech rises and falls, steady
     * music does not, so windows are ranked by level and variation, up to [budgetShare] of the duration.
     */
    @Synchronized
    fun findUncoveredSpeech(
        cues: List<TinyAsrSrtBuilder.SrtCue>,
        totalDurationMs: Long,
        budgetShare: Float,
        sensitivity: Float,
        isCjk: Boolean = false,
        logger: ((String) -> Unit)? = null
    ): List<TinyAsrSrtBuilder.SpeechGapWindow> {
        if (speechRmsFrames.isEmpty()) return emptyList()
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS
        val endLimitMs = if (totalDurationMs > 0L) totalDurationMs else speechRmsFrames.size * frameMs
        val nonZero = speechRmsFrames.filter { it > 0.001f }.sorted()
        if (nonZero.size < 8) return emptyList()
        val globalCutoff = maxOf(0.005f, nonZero[(nonZero.size * 20) / 100] * sensitivity)

        // Per 10 s block, so a quiet or distant voice in a quiet scene is not judged by the loud scenes.
        val block = 1000
        val cutoffs = FloatArray(speechRmsFrames.size / block + 1) { b ->
            val from = b * block
            val to = minOf(speechRmsFrames.size, from + block)
            if (from >= to) return@FloatArray globalCutoff
            val sorted = speechRmsFrames.subList(from, to).sorted()
            minOf(globalCutoff, maxOf(0.004f, sorted[sorted.size / 5] * 2.2f))
        }

        val candidates = ArrayList<TinyAsrSrtBuilder.SpeechGapWindow>()
        fun addRegion(first: Int, last: Int) {
            var active = 0
            var streak = 0
            var longest = 0
            var sum = 0f
            var squares = 0f
            for (f in first..last) {
                val v = speechRmsFrames[f]
                if (v >= cutoffs[f / block]) {
                    active++
                    streak++
                    longest = maxOf(longest, streak)
                    sum += v
                    squares += v * v
                } else streak = 0
            }
            // At least 80 ms of sound with 40 ms of it unbroken: clicks and impacts are shorter.
            if (active < 8 || longest < 4) return
            val mean = sum / active
            val variation = sqrt((squares / active - mean * mean).coerceAtLeast(0f)) / mean
            val from = (first * frameMs - TinyAsrSrtBuilder.SPEECH_REGION_PAD_MS).coerceIn(0L, endLimitMs)
            val to = ((last + 1) * frameMs + TinyAsrSrtBuilder.SPEECH_REGION_PAD_MS).coerceIn(from, endLimitMs)
            if (to - from < TinyAsrSrtBuilder.MIN_SPEECH_REGION_MS) return
            // A long, completely even sound with no silence in it is a tone or music pad.
            if (variation < 0.08f && active > 300 && active * 10 > (last - first + 1) * 9) return
            candidates.add(TinyAsrSrtBuilder.SpeechGapWindow(from, to, mean * (0.5f + variation)))
        }
        fun checkGap(gapStart: Long, gapEnd: Long) {
            if (gapEnd - gapStart < TinyAsrSrtBuilder.MIN_SPEECH_REGION_MS) return
            val f0 = (gapStart / frameMs).toInt().coerceIn(0, speechRmsFrames.lastIndex)
            val f1 = (gapEnd / frameMs).toInt().coerceIn(f0, speechRmsFrames.lastIndex)
            var first = -1
            var last = -1
            for (f in f0..f1) {
                if (speechRmsFrames[f] < cutoffs[f / block]) continue
                if (first >= 0 && (f - last > 50 || f - first >= 1200)) {
                    addRegion(first, last)
                    first = -1
                }
                if (first < 0) first = f
                last = f
            }
            if (first >= 0) addRegion(first, last)
        }
        var cursorMs = 0L
        val sortedCues = cues.sortedBy { it.startMs }
        for (c in sortedCues) {
            if (c.startMs > cursorMs) checkGap(cursorMs, c.startMs)
            // Also inspect long cues whose voiced speech is suspiciously sparse in text (missed internal words).
            val cueDurMs = c.endMs - c.startMs
            if (cueDurMs >= 1600L && !c.fromSideSignal) {
                val f0 = (c.startMs / frameMs).toInt().coerceIn(0, speechRmsFrames.lastIndex)
                val f1 = (c.endMs / frameMs).toInt().coerceIn(f0, speechRmsFrames.lastIndex)
                var voicedFrames = 0
                for (f in f0..f1) if (speechRmsFrames[f] >= cutoffs[f / block]) voicedFrames++
                val voicedSec = voicedFrames * frameMs / 1000.0
                val cleanLen = c.text.filter { it.isLetterOrDigit() }.length
                val wordsCount = c.text.split(Regex("\\s+")).count { it.isNotBlank() }
                val sparse = if (isCjk) (voicedSec >= 1.5 && cleanLen / voicedSec < 1.8)
                else (voicedSec >= 1.8 && wordsCount / voicedSec < 0.75)
                if (sparse) {
                    logger?.invoke("PARTIAL_CUE_CANDIDATE ${c.startMs}..${c.endMs}ms voiced=${"%.2f".format(voicedSec)}s text='${c.text}'")
                    // Lower priority than truly empty speech gaps so uncaptioned lines always claim budget first.
                    candidates.add(TinyAsrSrtBuilder.SpeechGapWindow(c.startMs, c.endMs, 0.012f))
                }
            }
            cursorMs = maxOf(cursorMs, c.endMs)
        }
        if (endLimitMs > cursorMs) checkGap(cursorMs, endLimitMs)

        var budget = (endLimitMs * budgetShare).toLong()
        val picked = ArrayList<TinyAsrSrtBuilder.SpeechGapWindow>()
        var skippedForBudget = 0
        for (window in candidates.sortedByDescending { it.score }) {
            val length = window.endMs - window.startMs
            if (length > budget) {
                skippedForBudget++
                logger?.invoke("SKIP_BUDGET ${window.startMs}..${window.endMs}ms score=${"%.4f".format(window.score)}")
                continue
            }
            budget -= length
            picked.add(window)
        }
        if (skippedForBudget > 0) {
            logger?.invoke("BUDGET_SUMMARY kept=${picked.size} skipped=$skippedForBudget total=${candidates.size}")
        }
        return picked.sortedBy { it.startMs }
    }

    /**
     * Places where someone may be speaking off-centre while the main line is being spoken:
     * the stereo side / surround signal is strong during an existing cue.
     */
    @Synchronized
    fun findBackgroundVoiceWindows(maxWindows: Int = 120): List<TinyAsrSrtBuilder.SpeechGapWindow> {
        val windows = ArrayList<TinyAsrSrtBuilder.SpeechGapWindow>()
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
            windows.add(TinyAsrSrtBuilder.SpeechGapWindow(start, end, side * (0.5f + cv)))
        }
        val joined = ArrayList<TinyAsrSrtBuilder.SpeechGapWindow>()
        for (w in windows.sortedBy { it.startMs }) {
            val last = joined.lastOrNull()
            if (last != null && w.startMs <= last.endMs && w.endMs - last.startMs <= 16_000L) {
                joined[joined.lastIndex] = TinyAsrSrtBuilder.SpeechGapWindow(last.startMs, w.endMs, maxOf(last.score, w.score))
            } else joined.add(w)
        }
        return joined.sortedByDescending { it.score }.take(maxWindows).sortedBy { it.startMs }
    }

    @Synchronized
    fun hasSideVoice(startMs: Long, endMs: Long): Boolean {
        if (sideFrames.isEmpty()) return true
        return sideFrames.any {
            it.ptsMs >= startMs - 200L && it.ptsMs <= endMs + 200L && it.side >= 0.008f && it.side >= it.mid * 0.12f
        }
    }

    /** No rise and fall at all around the words: a held tone or drone, not a voice. */
    @Synchronized
    fun isSteadySound(startMs: Long, endMs: Long): Boolean {
        if (speechRmsFrames.size < 100) return false
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS
        val from = ((startMs - 300L) / frameMs).toInt().coerceIn(0, speechRmsFrames.lastIndex)
        val to = ((endMs + 300L) / frameMs).toInt().coerceIn(from, speechRmsFrames.lastIndex)
        val values = speechRmsFrames.subList(from, to + 1)
        val mean = values.average()
        if (mean < 0.004) return true
        val variance = values.sumOf { (it - mean) * (it - mean) } / values.size
        return sqrt(variance) / mean < 0.10
    }

    /**
     * Loudness of the voiced part of a cue (75th percentile of its frames). An average would count the
     * silence around a short reply and wrongly move it to the TOP "background" position.
     */
    @Synchronized
    fun cueLevel(startMs: Long, endMs: Long): Float {
        if (rawRmsFrames.isEmpty()) return 0f
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS
        val f0 = (startMs / frameMs).toInt().coerceIn(0, rawRmsFrames.lastIndex)
        val f1 = (endMs / frameMs).toInt().coerceIn(f0, rawRmsFrames.lastIndex)
        val sorted = rawRmsFrames.subList(f0, f1 + 1).sorted()
        return sorted[(sorted.size * 3) / 4]
    }

    /**
     * Refines each cue's start and end on 10 ms speech-band energy frames:
     * - Cue start = 10 ms before real voice onset (requires sustained voice so brief music hits do not trigger early).
     * - Cue end   = 10 ms after real voice end (no artificial long trailing tail).
     * - Same-position cues never overlap (minimum gap [minGapMs]).
     */
    @Synchronized
    fun alignToVoice(cues: List<TinyAsrSrtBuilder.SrtCue>, minGapMs: Long) {
        if (speechRmsFrames.size < 100) return
        val frameMs = TinyAsrAudioExtractor.ENERGY_FRAME_MS
        val globalAudible = speechRmsFrames.filter { it > 0.001f }.sorted()
        if (globalAudible.isEmpty()) return
        val globalNoise = globalAudible[globalAudible.size / 5]
        val last = speechRmsFrames.lastIndex
        fun frame(ms: Long) = (ms / frameMs).toInt().coerceIn(0, last)
        // Use a local ±3 s noise floor per cue so loud action scenes don't skew quiet dialogue thresholds.
        fun threshold(cue: TinyAsrSrtBuilder.SrtCue): Float {
            val f0 = frame(cue.startMs)
            val f1 = frame(cue.endMs).coerceAtLeast(f0)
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
            // Off-centre voices overlap the main line: the main mix says nothing about their edges.
            if (cue.fromSideSignal) {
                cue.startMs = (cue.startMs - TinyAsrSrtBuilder.CUE_EDGE_PAD_MS).coerceAtLeast(0L)
                cue.endMs += TinyAsrSrtBuilder.CUE_EDGE_PAD_MS
                continue
            }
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
                // Look back up to 300 ms so fast dialogue openings don't start late.
                while (f > 0 && original - f < 30 && voiced(f - 1)) f--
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
            if (cue.fromSideSignal) continue
            // Balanced adaptive trailing threshold: catches quiet final syllables/whispers
            // without latching onto continuous BGM and stretching cues 2.5–4 s over the next line.
            val f0 = frame(cue.startMs)
            val f1 = frame(cue.endMs).coerceAtLeast(f0)
            val ctx = speechRmsFrames.subList((f0 - 300).coerceAtLeast(0), (f1 + 300).coerceAtMost(last) + 1)
                .filter { it > 0.0005f }.sorted()
            val localNoise = if (ctx.size >= 20) ctx[ctx.size / 5] else globalNoise
            val inside = speechRmsFrames.subList(f0, f1 + 1).sorted()
            val level = inside[(inside.size * 3) / 4]
            val trailingActive = maxOf(0.0035f, localNoise + (level - localNoise) * 0.20f)

            val nextStart = cues.asSequence().drop(i + 1)
                .firstOrNull { it.isBackgroundTop == cue.isBackgroundTop }?.startMs ?: Long.MAX_VALUE
            val original = frame(cue.endMs)
            var f = original
            var lastVoiced = original
            var quiet = 0
            // Allow up to 130 ms micro-dips inside stop consonants, cap lookahead at 1.0 s so BGM
            // never balloons a short cue into 6–9 s and hides the following missed dialogue.
            val maxLookAheadFrames = 100
            while (f < last && f - original < maxLookAheadFrames && quiet < 14) {
                f++
                if (speechRmsFrames[f] >= trailingActive) {
                    lastVoiced = f
                    quiet = 0
                } else quiet++
            }
            val origDur = (cue.endMs - cue.startMs).coerceAtLeast(200L)
            val maxEnd = cue.endMs + maxOf(1000L, (origDur * 6L) / 10L)
            val end = minOf(maxOf(cue.endMs, (lastVoiced + 1) * frameMs) + TinyAsrSrtBuilder.CUE_EDGE_PAD_MS, maxEnd)
            cue.endMs = if (nextStart != Long.MAX_VALUE && end > nextStart - minGapMs) {
                minOf(end, nextStart - minGapMs).coerceAtLeast(cue.startMs + 120L)
            } else {
                end.coerceAtLeast(cue.startMs + 120L)
            }
        }
    }

    val speechFrameCount: Int
        @Synchronized get() = speechRmsFrames.size
}
