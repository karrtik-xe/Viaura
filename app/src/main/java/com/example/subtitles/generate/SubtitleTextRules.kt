package com.example.subtitles.generate

import java.util.Locale

/**
 * Language-aware text rules for subtitle cues: sentence ends, connectors, joining, line wrapping and
 * noise / repeat detection. Pure functions of the text.
 * Feature: Generate Subtitles (On-Device ASR). Entry point: TinyAsrSrtBuilder.
 * Documented in: brain/categories/subtitles.md.
 */
internal class SubtitleTextRules(private val isCjkLanguage: Boolean, private val baseLanguage: String) {
    val sfxNoiseRegex = Regex(
        pattern = """^(\s*[\[\(（【][^\]\)）】]{1,32}[\]\)）】]\s*|[♪♫♬♩★☆※\-—–…\.।。,\s]+)$""",
        option = RegexOption.IGNORE_CASE
    )

    val punctOnlyRegex = Regex("""^[.,!?;:…。！？、，।॥۔؟،؛។။።։」』"')\]\-—–]+$""")

    val CJK_ENDS = setOf('。', '？', '！')

    val connectors: Set<String> = when (baseLanguage) {
        "", "en" -> setOf("a", "an", "the", "and", "or", "but", "because", "of", "if", "my", "your", "their", "our")
        "hi" -> setOf("और", "कि", "लेकिन", "क्योंकि", "मगर", "aur", "ki", "lekin", "kyunki", "magar", "and", "the", "because")
        "mr" -> setOf("आणि", "की", "पण", "कारण")
        "bn" -> setOf("এবং", "কিন্তু", "কারণ", "যে")
        "ur" -> setOf("اور", "کہ", "لیکن", "کیونکہ", "مگر")
        "es" -> setOf("y", "que", "pero", "porque", "de", "el", "la", "un", "una")
        "fr" -> setOf("et", "que", "mais", "parce", "de", "le", "la", "les", "un", "une")
        "de" -> setOf("und", "dass", "aber", "weil", "der", "die", "ein", "eine")
        "pt" -> setOf("e", "que", "mas", "porque", "de", "um", "uma")
        "it" -> setOf("e", "che", "ma", "perché", "di", "il", "un", "una")
        "ru" -> setOf("и", "что", "но", "потому")
        else -> emptySet()
    }

    fun isConnector(token: String): Boolean =
        token.lowercase(Locale.ROOT) in connectors

    /** Breaking here would separate words that belong together (article + noun, name, number + unit). */
    fun splitsWordGroup(left: String, right: String): Boolean {
        if (left.isEmpty() || right.isEmpty()) return false
        if (isConnector(left) || isAbbreviation(left)) return true
        if (left.last().isDigit()) return true
        return left.length > 1 && left.first().isUpperCase() && right.first().isUpperCase() &&
            left.last().isLetter()
    }

    val commonAbbreviations = setOf(
        "mr.", "mrs.", "ms.", "dr.", "st.", "jr.", "sr.", "vs.", "etc.", "e.g.", "i.e.", "prof."
    )

    /** Splits at sentence / clause punctuation first, then spaces, then by length. */
    fun splitText(text: String, limit: Int): List<String> {
        val out = ArrayList<String>()
        var rest = text.trim()
        while (rest.length > limit) {
            val head = rest.substring(0, limit)
            var cut = head.indexOfLast { it in ".?!。？！।۔" } + 1
            if (cut < limit / 3) cut = head.indexOfLast { it in ",;:、，…" } + 1
            if (cut < limit / 3) cut = head.lastIndexOf(' ') + 1
            if (cut < limit / 3) {
                cut = limit
                // Never separate a vowel sign / diacritic (Thai, Indic, Arabic...) or half a surrogate pair.
                while (cut > 1 && (isCombiningMark(rest[cut]) || rest[cut].isLowSurrogate())) cut--
            }
            out.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out.add(rest)
        return out
    }

    fun normalizeWord(raw: String): String =
        raw.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    /** Re-checks of noise sometimes produce looping text, or far more words than fit in the time. */
    fun isLikelyHallucination(text: String, durationMs: Long): Boolean {
        val letters = text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
        if (letters.length >= 12 && letters.toSet().size <= 3) return true
        val words = text.lowercase(Locale.ROOT).split(' ').filter { it.isNotBlank() }
        if (words.size >= 6 && words.toSet().size * 3 <= words.size) return true
        return letters.length * 1000L / durationMs.coerceAtLeast(300L) > 35L
    }

    /** Appends a standalone punctuation token without duplicating existing terminal punctuation (e.g. "。." -> "。"). */
    fun appendPunctuation(prevText: String, punct: String): String {
        val p = punct.trim()
        if (p.isEmpty()) return prevText
        val trimmedPrev = prevText.trimEnd()
        if (trimmedPrev.isEmpty()) return p
        val prevLast = stripTrailingClosers(trimmedPrev).lastOrNull()
        val pFirst = p.first()
        val termChars = ".?!।॥。？！۔؟។။።։"
        if (prevLast != null && prevLast in termChars && pFirst in termChars) {
            return trimmedPrev
        }
        return "$trimmedPrev$p"
    }

    /** Common backchannel fillers hallucinated by Japanese/CJK ASR when re-checking boosted noise/SFX. */
    fun isLikelyPass2NoiseFiller(text: String): Boolean {
        val core = text.replace(Regex("""[\s.,!?;:…。！？、，।॥۔؟「」『』()（）\[\]]+"""), "").lowercase(Locale.ROOT)
        return core in setOf("はい", "うん", "ええ", "ああ", "おお", "ん", "えっ", "あっ", "うっ", "は")
    }

    /** Whole words for spaced scripts, 2-char bigrams for CJK (which has no spaces). */
    fun isSameLine(a: String, b: String): Boolean {
        if (isCjkLanguage || containsCjk(a) || containsCjk(b)) {
            val na = normalizeWord(a)
            val nb = normalizeWord(b)
            if (na.isEmpty() || nb.isEmpty()) return false
            if (na == nb) return true
            if (na.length < 3 || nb.length < 3) return false
            if (nb.contains(na) || na.contains(nb)) return true
            return similarity(na, nb) >= 0.42f
        }
        fun words(s: String) = s.lowercase(Locale.ROOT).split(Regex("\\s+"))
            .map { w -> w.trim { it in ".,!?;:\"'।…-" } }.filter { it.isNotEmpty() }.toSet()
        val x = words(a)
        val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return true
        return x.intersect(y).size.toFloat() / minOf(x.size, y.size) >= 0.6f
    }

    /** Share of the shorter text's character pairs that also occur in the other text. */
    fun similarity(a: String, b: String): Float {
        fun pairs(s: String) = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.windowed(2).toSet()
        val x = pairs(a)
        val y = pairs(b)
        if (x.isEmpty() || y.isEmpty()) return if (a.trim().equals(b.trim(), ignoreCase = true)) 1f else 0f
        return x.intersect(y).size.toFloat() / minOf(x.size, y.size)
    }

    fun joinTwoTexts(a: String, b: String): String {
        val left = a.trim()
        val right = b.trim()
        if (left.isEmpty()) return right
        if (right.isEmpty()) return left
        val cjkJoin = containsCjk(left.last().toString()) && containsCjk(right.first().toString())
        return if (cjkJoin || startsWithClosingPunct(right)) "$left$right" else "$left $right"
    }

    fun joinWords(words: List<TinyAsrSrtBuilder.TimedWord>): String {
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

    fun wrapLines(text: String, isCjk: Boolean): String {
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
            while (splitAt < text.length && startsWithClosingPunct(text.substring(splitAt))) splitAt++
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

    fun isNonSpeechNoise(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed == "\n" || trimmed == "\n\n") return false
        return sfxNoiseRegex.matches(trimmed)
    }

    fun stripTrailingClosers(t: String): String =
        t.trim().trimEnd('"', '\'', '”', '’', ')', ']', '}', '」', '』', '】', '〉', '》')

    fun isAbbreviation(t: String): Boolean {
        val core = stripTrailingClosers(t).lowercase(Locale.ROOT)
        if (core in commonAbbreviations) return true
        // Single-letter initials ("A.") and decimal numbers ("3.14") are not sentence boundaries.
        // Initials are capitals: a two-letter Hindi word like "आ." or "जा." ends a sentence.
        val original = stripTrailingClosers(t)
        if (original.length == 2 && original[0].isUpperCase() && original[1] == '.') return true
        return core.any { it.isDigit() } && core.contains('.') && !core.endsWith('.')
    }

    fun isEllipsisToken(t: String): Boolean {
        val s = stripTrailingClosers(t)
        return s.endsWith("...") || s.endsWith("…")
    }

    fun isSentenceEndToken(t: String): Boolean {
        val s = stripTrailingClosers(t)
        if (s.isEmpty() || isEllipsisToken(s)) return false
        return s.last() in ".?!।॥。？！۔؟។။።։"
    }

    fun isCombiningMark(c: Char): Boolean = when (Character.getType(c).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> false
    }

    fun isSoftBreakToken(t: String): Boolean {
        val s = stripTrailingClosers(t)
        if (s.isEmpty()) return false
        return s.last() in ",;:،؛、，—–…"
    }

    fun startsWithClosingPunct(t: String): Boolean {
        val first = t.firstOrNull() ?: return false
        return first in ".,!?;:)]}।॥。！？、，۔؟،؛"
    }

    /** Scripts written without spaces. Hangul is not one: Korean words are separated by spaces. */
    fun containsCjk(s: String): Boolean = s.any { ch ->
        ch in '\u3040'..'\u30FF' ||
            ch in '\u3400'..'\u4DBF' ||
            ch in '\u4E00'..'\u9FFF'
    }

    fun formatSrtTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }
}
