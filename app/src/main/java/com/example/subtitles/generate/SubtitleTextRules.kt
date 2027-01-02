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

    /** Breaking here would separate words that belong together (article + noun, name, number + unit, CJK word/katakana). */
    fun splitsWordGroup(left: String, right: String): Boolean {
        if (left.isEmpty() || right.isEmpty()) return false
        if (isConnector(left) || isAbbreviation(left)) return true
        if (left.last().isDigit()) return true
        // Never split a small kana or prolonged sound mark from the syllable before it.
        if (right.first() in "ゃゅょっぁぃぅぇぉゎャュョッァィゥェォヮー") return true
        // Never slice inside a katakana proper name/loanword (e.g. "バンダイ|ナムコ", "ア|スタ").
        if (left.last() in '\u30A0'..'\u30FF' && right.first() in '\u30A0'..'\u30FF') return true
        // Avoid splitting a kanji compound/word mid-name (e.g. "魔法|騎士").
        if (left.last() in '\u4E00'..'\u9FFF' && right.first() in '\u4E00'..'\u9FFF') return true
        // Japanese: never leave "っ" hanging or start a line with "ん".
        if (baseLanguage == "ja" && (left.last() in "っッ" || right.first() in "んン")) return true
        // Keep a kanji stem with its kana ending (e.g. "知|らない").
        if (baseLanguage == "ja" && isKanji(left.last()) && isHiragana(right.first()) &&
            right.first() !in "はがをにのでもとへやか"
        ) return true
        return left.length > 1 && left.first().isUpperCase() && right.first().isUpperCase() &&
            left.last().isLetter()
    }

    /** True when breaking right after [ch] is a natural CJK clause or particle boundary. */
    fun isCjkBreakBoundary(ch: Char): Boolean = ch in "、，。！？はがをにのでもとへば"

    val commonAbbreviations = setOf(
        "mr.", "mrs.", "ms.", "dr.", "st.", "jr.", "sr.", "vs.", "etc.", "e.g.", "i.e.", "prof."
    )

    /** Cuts after every sentence end that still has text behind it. */
    fun splitSentences(text: String): List<String> {
        val out = ArrayList<String>()
        var from = 0
        for (i in 0 until text.length - 1) {
            if (text[i] !in "。！？!?." || text[i + 1] in "。！？!?.…」』）)" ) continue
            // "3.5" is a number, not two sentences.
            if (text[i] == '.' && text[i + 1].isDigit()) continue
            out.add(text.substring(from, i + 1).trim())
            from = i + 1
        }
        out.add(text.substring(from).trim())
        return out.filter { it.isNotEmpty() }
    }

    private fun isHiragana(c: Char) = c in '\u3041'..'\u309F'
    private fun isKatakana(c: Char) = c in '\u30A0'..'\u30FF'
    private fun isKanji(c: Char) = c in '\u4E00'..'\u9FFF'

    /** How natural a CJK break between [left] and [right] is; negative means it would cut a word. */
    private fun cjkBreakScore(left: Char, right: Char): Int = when {
        right in "ゃゅょっぁぃぅぇぉんャュョッァィゥェォー。、！？!?.,…」』）" || left in "っッ「『（" -> -2
        left in "。！？!?.…" -> 5
        left in "、， ," || right == ' ' -> 4
        isKatakana(left) && isKatakana(right) -> -2
        isHiragana(left) && (isKanji(right) || isKatakana(right)) -> 3
        left in "はがをにでへ" -> 2
        left in "のもとてばらねよ" -> 1
        isKanji(left) && (isKanji(right) || isHiragana(right)) -> -1
        isHiragana(left) && isHiragana(right) -> -1
        else -> 0
    }

    /** Best place in [text] to cut so that the first part is at most [limit] characters. */
    fun cjkCutIndex(text: String, limit: Int): Int {
        val pieces = (text.length + limit - 1) / limit
        val target = (text.length + pieces - 1) / pieces.coerceAtLeast(1)
        var best = limit.coerceIn(1, text.length - 1)
        var bestScore = Int.MIN_VALUE
        for (i in (limit / 3).coerceAtLeast(1)..limit.coerceAtMost(text.length - 1)) {
            val score = cjkBreakScore(text[i - 1], text[i]) * 6 - kotlin.math.abs(i - target)
            if (score > bestScore) {
                bestScore = score
                best = i
            }
        }
        return best
    }

    /** Splits at sentence / clause punctuation first, then spaces, then by length. */
    fun splitText(text: String, limit: Int): List<String> {
        val out = ArrayList<String>()
        var rest = text.trim()
        while (rest.length > limit) {
            if (containsCjk(rest)) {
                val at = cjkCutIndex(rest, limit)
                out.add(rest.substring(0, at).trim())
                rest = rest.substring(at).trim()
                continue
            }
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

    private val termPunctChars = ".?!।॥。？！۔؟។။።։"
    private val termPairKeep = setOf("?!", "!?", "？！", "！？")
    private val nonLatinLanguages = setOf(
        "ja", "zh", "ko", "hi", "mr", "bn", "ne", "ur", "ar", "fa",
        "ta", "te", "kn", "ml", "gu", "pa", "ru", "uk", "th", "el", "he"
    )
    private val commonIntlInterjections = setOf(
        "ok", "okay", "yes", "no", "hey", "hi", "hello", "bye", "sorry", "thanks", "thank you",
        "stop", "wait", "go", "nice", "good", "please", "oh", "wow", "cool", "yeah", "nope", "yep",
        "start", "finish", "help", "run", "look", "come", "boom", "game", "over"
    )
    private val pass2NoiseFillers = setOf(
        // CJK / Japanese / Chinese / Korean
        "はい", "うん", "ええ", "ああ", "おお", "ん", "えっ", "あっ", "うっ", "は",
        "啊", "嗯", "哦", "呃", "응", "어", "아", "음", "예",
        // English / Latin hesitation sounds (real replies like yes/no/wait/stop are NEVER here)
        "uh", "um", "ah", "eh", "oh", "hmm", "hm", "mm", "mhm", "huh",
        // Indic / Devanagari
        "अ", "आ", "उह", "हम्म", "हं", "अह",
        // Urdu / Arabic
        "آہ", "اُم", "ہم", "اه", "ام", "هم"
    )

    val isNonLatinLanguage: Boolean
        get() = baseLanguage in nonLatinLanguages

    /**
     * Language-universal cleanup: collapses duplicate/mixed terminal punctuation (e.g. "。." -> "。",
     * "।." -> "।", "!." -> "!", ".." -> ".") while preserving ellipses ("..." / "…") and
     * intentional "!?" / "?!" pairs, and strips stray spaces before closing punctuation.
     */
    fun cleanCueText(raw: String): String {
        if (raw.isEmpty()) return raw
        val ellipsisToken = "\uE000"
        var s = raw.replace("...", ellipsisToken).replace("…", ellipsisToken)
        // Strip spaces before sentence/clause closing punctuation (except opening quotes).
        s = s.replace(Regex("""\s+([.,!?;:।॥。？！۔؟、，])"""), "$1")
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c in termPunctChars) {
                val prev = out.lastOrNull()
                if (prev != null && prev in termPunctChars) {
                    val pair = "$prev$c"
                    if (pair in termPairKeep) {
                        out.append(c)
                    }
                    // Otherwise drop the duplicate/trailing mixed terminator (e.g. "。." keeps "。").
                    i++
                    continue
                }
            }
            out.append(c)
            i++
        }
        return out.toString().replace(ellipsisToken, "...").replace(Regex("""\s{2,}"""), " ").trim()
    }

    /** Appends a standalone punctuation token without duplicating existing terminal punctuation (e.g. "。." -> "。"). */
    fun appendPunctuation(prevText: String, punct: String): String {
        val p = punct.trim()
        if (p.isEmpty()) return prevText
        val trimmedPrev = prevText.trimEnd()
        if (trimmedPrev.isEmpty()) return p
        val prevLast = stripTrailingClosers(trimmedPrev).lastOrNull()
        val pFirst = p.first()
        if (prevLast != null && prevLast in termPunctChars && pFirst in termPunctChars && "$prevLast$pFirst" !in termPairKeep) {
            return trimmedPrev
        }
        return cleanCueText("$trimmedPrev$p")
    }

    /**
     * Common filler/grunt tokens hallucinated by ASR when re-checking boosted noise, clicks or SFX.
     * Applied only to Pass-2 noise/side/brief candidates — never deletes genuine Pass-1 replies.
     */
    fun isLikelyPass2NoiseFiller(text: String): Boolean {
        val core = text.replace(Regex("""[\s.,!?;:…。！？、，।॥۔؟「」『』()（）\[\]"']+"""), "").lowercase(Locale.ROOT)
        return core in pass2NoiseFillers
    }

    /**
     * True when a non-Latin language track produces pure ASCII/Latin words that are NOT a common
     * international interjection/acronym (typical of OP/ED song or music-credit hallucinations).
     * Mixed-script code-switching (e.g. "अरे भाई, what are you doing?") always returns false.
     */
    fun isPureLatinNonLoanword(text: String): Boolean {
        if (!isNonLatinLanguage) return false
        val stripped = text.trim()
        if (stripped.isEmpty()) return false
        var hasAsciiLetter = false
        for (ch in stripped) {
            if (ch in 'a'..'z' || ch in 'A'..'Z') {
                hasAsciiLetter = true
            } else if (ch.isLetter()) {
                return false // Contains native script -> genuine code-switching, keep!
            }
        }
        if (!hasAsciiLetter) return false
        val core = stripped.replace(Regex("""[^a-zA-Z\s']+"""), " ").replace(Regex("""\s+"""), " ").trim().lowercase(Locale.ROOT)
        if (core.isEmpty() || core in commonIntlInterjections) return false
        // Keep short all-caps acronyms (e.g. "FBI", "TV", "OK", "HP").
        val alphaOnly = stripped.filter { it.isLetter() }
        if (alphaOnly.length in 2..4 && alphaOnly.all { it.isUpperCase() }) return false
        return true
    }

    /**
     * Detects rapid stutter/variant fragments of the same word (e.g. "組み替え!" / "組かえ!" / "組か!",
     * or truncated ASR repeats right next to each other) across both spaced and CJK scripts.
     */
    fun isNearDuplicateFragment(a: String, b: String): Boolean {
        val na = normalizeWord(a)
        val nb = normalizeWord(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        if (containsCjk(na) || containsCjk(nb)) {
            val shortLen = minOf(na.length, nb.length)
            if (shortLen >= 2 && (na.contains(nb) || nb.contains(na))) return true
            // Shared opening kanji/kana stem (e.g. "組み替え" vs "組かえ" vs "組か")
            if (shortLen >= 2 && na[0] == nb[0] && na[0] in '\u4E00'..'\u9FFF') {
                val commonChars = na.toSet().intersect(nb.toSet()).size
                if (commonChars * 2 >= shortLen) return true
            }
            return shortLen >= 3 && similarity(na, nb) >= 0.45f
        }
        val shortLen = minOf(na.length, nb.length)
        if (shortLen >= 4 && (na.startsWith(nb) || nb.startsWith(na))) return true
        return shortLen >= 4 && similarity(na, nb) >= 0.65f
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
        val joined = if (cjkJoin || startsWithClosingPunct(right)) "$left$right" else "$left $right"
        return cleanCueText(joined)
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
        return cleanCueText(sb.toString().replace(Regex("\\s{2,}"), " ").trim())
    }

    fun wrapLines(text: String, isCjk: Boolean): String {
        val maxPerLine = if (isCjk) 16 else 42
        if (text.length <= maxPerLine) return text
        if (isCjk) {
            // Two lines of similar length, broken between words or after a particle.
            var splitAt = cjkCutIndex(text, (text.length * 2 / 3).coerceAtLeast(1))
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

    private val japaneseGruntChars = "うウぐグぎギがガぁァぅゥわワぬヌふフっッー～〜"

    /**
     * A Japanese cry or grunt with no words ("うっ", "ぐあぁ", "うわぁ～"). Real replies such as
     * "はい", "うん" or "ああ" contain other characters or no cry marker and are kept.
     */
    fun isJapaneseGrunt(text: String): Boolean {
        if (baseLanguage != "ja") return false
        val core = text.filterNot { it in " 、。！？!?.,…\n" }
        if (core.isEmpty()) return false
        return core.all { it in japaneseGruntChars || it in "あア" } && core.any { it in "っッぁァぐグぎギ" }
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
