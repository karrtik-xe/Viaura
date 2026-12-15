package com.example.player

import android.content.Context
import android.util.Log

import com.example.player.SubtitleFontManager.GlyphRanges
import com.example.player.SubtitleFontManager.SystemFallbackFont

/**
 * ASS/SSA script font substitution, glyph-fallback tag injection & style sanitization for [SubtitleFontManager].
 * Feature: Subtitle font resolution & fallback matching (`SubtitleFontManager`).
 * Entry point: `subtitles/fonts/SubtitleFontResolver.kt`.
 * Documented in: `brain/categories/subtitles.md`.
 */
internal fun SubtitleFontManager.stripGlyphFallbackImpl(context: Context, assContent: String): String {
    if (assContent.isBlank() || !assContent.contains("\\fn")) return assContent
    return try {
        val names = linkedSetOf(BUNDLED_FALLBACK_FONT_FAMILY, LEGACY_FALLBACK_FONT_FAMILY)
        for (f in prepareSystemFallbackFonts(context, getSubFontsDir(context))) {
            names.add(f.name)
            f.fullName?.let { names.add(it) }
        }
        var out = assContent
        for (n in names) out = out.replace("{\\fn$n}", "")
        out.replace("{\\fn}", "")
    } catch (_: Throwable) {
        assContent
    }
}

/**
 * Gives every Style line and every inline `\\fn` the same [fontName], so one font drives the
 * whole script. Layout, colours, tags and timing are untouched.
 */
internal fun SubtitleFontManager.forceSelectedFontEverywhereImpl(assContent: String, fontName: String): String {
    if (assContent.isBlank() || fontName.isBlank()) return assContent
    return try {
        val lines = assContent.split("\n").toMutableList()
        var inStyles = false
        var format = emptyList<String>()
        var inEvents = false
        val fnPattern = Regex("\\\\fn[^\\\\}]*")
        for (i in lines.indices) {
            val original = lines[i]
            val t = original.trim()
            if (t.startsWith("[") && t.endsWith("]")) {
                val low = t.lowercase(java.util.Locale.ROOT)
                inStyles = low == "[v4+ styles]" || low == "[v4 styles]"
                inEvents = low == "[events]"
                continue
            }
            if (inStyles && t.startsWith("Format:", ignoreCase = true)) {
                format = t.substringAfter(":").split(",").map { it.trim().lowercase(java.util.Locale.ROOT) }
                continue
            }
            if (inStyles && t.startsWith("Style:", ignoreCase = true)) {
                val idx = original.indexOf("Style:", ignoreCase = true)
                val head = original.substring(0, idx + 6)
                val parts = original.substring(idx + 6).split(",").toMutableList()
                val fontIndex = format.indexOf("fontname").takeIf { it >= 0 } ?: 1
                if (fontIndex in parts.indices) {
                    val lead = if (parts[fontIndex].isNotEmpty() && parts[fontIndex].first() == ' ') " " else ""
                    val vertical = parts[fontIndex].trim().startsWith("@")
                    parts[fontIndex] = lead + (if (vertical) "@" else "") + fontName
                    lines[i] = head + parts.joinToString(",")
                }
                continue
            }
            if (inEvents && original.contains("\\fn")) {
                lines[i] = fnPattern.replace(original) { "" }
            }
        }
        lines.joinToString("\n")
    } catch (_: Throwable) {
        assContent
    }
}

/**
 * PER-GLYPH FALLBACK. The user's selected font stays the font of the subtitle. Every character
 * that font has NO glyph for (music notes, symbols, other scripts...) is wrapped in a tiny
 * inline `{\fn<Go Noto>}...{\fn}` override so that it is drawn from the bundled Go Noto font
 * instead of an empty "tofu" box. Text the font can already draw is left byte-for-byte alone.
 */
internal fun SubtitleFontManager.applyGlyphFallbackImpl(context: Context, assContent: String): String {
    if (assContent.isBlank() || !assContent.contains("[Events]", ignoreCase = true)) return assContent
    try {
        val fallbacks = prepareSystemFallbackFonts(context, getSubFontsDir(context))
        if (fallbacks.isEmpty() && scanAllSystemFaces().isEmpty()) return assContent
        val pickMemo = HashMap<Long, SystemFallbackFont?>()
        val scanMemo = HashMap<Long, SystemFallbackFont?>()
        val dlMemo = HashMap<Long, SystemFallbackFont?>()
        val pickFallback: (Int, String?) -> SystemFallbackFont? = { cp, hint ->
            val found = pickSystemFallback(fallbacks, cp, hint, pickMemo)
                ?: pickSystemFallback(scanAllSystemFaces(), cp, hint, scanMemo)
                ?: pickSystemFallback(downloadedFaces(context), cp, hint, dlMemo)
            if (found == null && allFacesCache != null) {
                Log.w(TAG, "No font on this phone covers U+${Integer.toHexString(cp)}; requesting online font")
                requestOnlineFont(context, cp)
            }
            found?.also { ensureVisibleToLibass(context, it) }
        }

        val coverageByFont = HashMap<String, GlyphRanges?>()
        fun coverageFor(fontName: String): GlyphRanges? {
            val clean = fontName.trim().removePrefix("@")
            if (clean.isBlank()) return null
            return coverageByFont.getOrPut(clean.lowercase(java.util.Locale.ROOT)) {
                // A system font (e.g. the default sans-serif the subtitle falls back to) is known by name.
                fallbacks.firstOrNull {
                    it.name.equals(clean, ignoreCase = true) || it.fullName.equals(clean, ignoreCase = true)
                }?.coverage?.let { return@getOrPut it }
                val sel = selectedFontRenderName
                val isSelected = sel != null && sel.equals(clean, ignoreCase = true)
                val file = if (isSelected) {
                    getSelectedFontFile(context) ?: findFontFile(context, clean)
                } else findFontFile(context, clean)
                // A font we can locate but whose glyph table cannot be read (WOFF, odd cmap
                // formats, huge files) - or the user's selected font whose file cannot be
                // resolved by name - must NOT silently skip the fallback, otherwise every
                // character outside basic Latin turns into a tofu box. Treat it as covering
                // only basic Latin; the bundled font then draws the rest (it is only used
                // for characters it really has).
                val parsed = file?.let { coverageOf(it) }
                // A font nobody can locate (the phone's own custom font, a font libass would drop)
                // is treated the same way: libass would draw its missing glyphs as boxes too.
                parsed ?: CONSERVATIVE_LATIN_COVERAGE
            }
        }

        // "Override ASS/SSA Styles" ON: the selected font IS the font of every style, no matter
        // what the script itself names. The coverage check must use that font, otherwise the
        // script's original font (which usually has no Devanagari) makes every Hindi character
        // get wrapped in a {\fnGo Noto} tag and the selected font is bypassed for those glyphs.
        val forcedFont: String? = if (forceSelectedFontOnAss) selectedFontRenderName?.takeIf { it.isNotBlank() } else null

        val lines = assContent.split("\n")
        val out = ArrayList<String>(lines.size)
        var section = ""
        var styleFormat = emptyList<String>()
        var eventFormat = emptyList<String>()
        val styleFonts = HashMap<String, String>()
        var changed = false

        for (raw in lines) {
            val cr = raw.endsWith("\r")
            val line = if (cr) raw.dropLast(1) else raw
            val t = line.trim()
            if (t.startsWith("[") && t.endsWith("]")) { section = t.lowercase(java.util.Locale.ROOT) }
            if (section.startsWith("[v4") && t.startsWith("Format:", ignoreCase = true)) {
                styleFormat = t.substringAfter(":").split(",").map { it.trim().lowercase(java.util.Locale.ROOT) }
            } else if (section == "[events]" && t.startsWith("Format:", ignoreCase = true)) {
                eventFormat = t.substringAfter(":").split(",").map { it.trim().lowercase(java.util.Locale.ROOT) }
            } else if (section.startsWith("[v4") && t.startsWith("Style:", ignoreCase = true)) {
                val parts = t.substringAfter(":").split(",")
                val ni = styleFormat.indexOf("name").takeIf { it >= 0 } ?: 0
                val fi = styleFormat.indexOf("fontname").takeIf { it >= 0 } ?: 1
                if (ni < parts.size && fi < parts.size) styleFonts[parts[ni].trim().lowercase(java.util.Locale.ROOT)] = parts[fi].trim()
            }

            if (section == "[events]" && t.startsWith("Dialogue:", ignoreCase = true) && eventFormat.isNotEmpty()) {
                val n = eventFormat.size
                val body = line.substring(line.indexOf(':') + 1)
                val parts = body.split(",", limit = n)
                val styleIdx = eventFormat.indexOf("style").takeIf { it >= 0 } ?: 3
                if (parts.size == n && styleIdx < n) {
                    val text = parts[n - 1]
                    val styleName = parts[styleIdx].trim().lowercase(java.util.Locale.ROOT).removePrefix("*")
                    val baseFont = forcedFont ?: styleFonts[styleName] ?: styleFonts["default"] ?: ""
                    val newText = injectFallbackIntoText(text, baseFont, styleFonts, pickFallback, ::coverageFor, forcedFont)
                    if (newText != text) {
                        changed = true
                        val prefix = line.substring(0, line.indexOf(':') + 1) + parts.dropLast(1).joinToString(",") + ","
                        out.add(prefix + newText + if (cr) "\r" else "")
                        continue
                    }
                }
            }
            out.add(raw)
        }
        return if (changed) out.joinToString("\n") else assContent
    } catch (t: Throwable) {
        Log.w(TAG, "Glyph fallback failed; keeping subtitle text untouched", t)
        return assContent
    }
}

internal fun SubtitleFontManager.injectFallbackIntoText(
    text: String,
    styleFont: String,
    styleFonts: Map<String, String>,
    pickFallback: (Int, String?) -> SystemFallbackFont?,
    coverageFor: (String) -> GlyphRanges?,
    forcedFont: String? = null
): String {
    var baseFont = styleFont
    var inlineFont: String? = null
    var drawing = false
    var inFallback = false
    var fallbackName: String? = null
    val sb = StringBuilder(text.length + 16)
    val tagPattern = Regex("\\\\(fn|r|p)([^\\\\}]*)")
    // Kana / hangul in the line: kanji / hanja of the same line use the Japanese / Korean face.
    var scriptHint: String? = null
    run {
        var k = 0
        while (k < text.length) {
            val c = text.codePointAt(k)
            if (c in 0x3040..0x30FF || c in 0x31F0..0x31FF || c in 0xFF66..0xFF9F) { scriptHint = "ja"; break }
            if (c in 0xAC00..0xD7AF || c in 0x1100..0x11FF || c in 0x3130..0x318F) scriptHint = "ko"
            k += Character.charCount(c)
        }
        if (scriptHint == null) {
            scriptHint = java.util.Locale.getDefault().language.lowercase(java.util.Locale.ROOT).takeIf { it.isNotBlank() }
        }
    }

    fun currentFont() = inlineFont ?: baseFont
    fun closeFallback() {
        if (inFallback) {
            sb.append(if (inlineFont != null) "{\\fn$inlineFont}" else "{\\fn}")
            inFallback = false
            fallbackName = null
        }
    }

    var i = 0
    val len = text.length
    while (i < len) {
        val c = text[i]
        if (c == '{') {
            val close = text.indexOf('}', i)
            if (close < 0) { sb.append(text, i, len); i = len; continue }
            val block = text.substring(i + 1, close)
            closeFallback()
            for (m in tagPattern.findAll(block)) {
                val key = m.groupValues[1]
                val value = m.groupValues[2].trim()
                when (key) {
                    "fn" -> inlineFont = if (forcedFont != null) null else value.ifBlank { null }
                    "r" -> {
                        inlineFont = null
                        if (forcedFont != null) baseFont = forcedFont
                        else if (value.isNotBlank()) styleFonts[value.lowercase(java.util.Locale.ROOT)]?.let { baseFont = it }
                        else baseFont = styleFont
                    }
                    "p" -> value.toIntOrNull()?.let { drawing = it > 0 }
                }
            }
            sb.append(text, i, close + 1)
            i = close + 1
            continue
        }
        if (c == '\\' && i + 1 < len && (text[i + 1] == 'N' || text[i + 1] == 'n' || text[i + 1] == 'h')) {
            sb.append(c).append(text[i + 1]); i += 2; continue
        }
        if (drawing) { sb.append(c); i++; continue }

        val cp = text.codePointAt(i)
        val cpLen = Character.charCount(cp)
        val charType = Character.getType(cp)
        val neutral = cp <= 0x20 || cp == 0x7F || cp in 0xFE00..0xFE0F || cp == 0x200B || cp == 0x200C ||
            cp == 0x200D || cp == 0xA0 || cp in 0x200E..0x200F || cp in 0x202A..0x202E || cp in 0x2066..0x2069 ||
            charType == Character.FORMAT.toInt() ||
            charType == Character.NON_SPACING_MARK.toInt() ||
            charType == Character.COMBINING_SPACING_MARK.toInt() ||
            charType == Character.ENCLOSING_MARK.toInt()
        val target: SystemFallbackFont? = if (neutral) null else {
            val cov = coverageFor(currentFont())
            if (cov != null && !cov.covers(cp)) pickFallback(cp, scriptHint) else null
        }
        if (neutral) {
            // spaces / joiners stay in whatever font the previous character used
        } else if (target != null) {
            if (!inFallback || fallbackName != target.name) {
                sb.append("{\\fn").append(target.name).append('}')
                inFallback = true
                fallbackName = target.name
            }
        } else if (inFallback) closeFallback()
        sb.appendCodePoint(cp)
        i += cpLen
    }
    closeFallback()
    return sb.toString()
}

/**
 * Sanitizes ASS subtitle content so that any style with a missing custom font
 * falls back to the default system font ("sans-serif" / "Arial"), while PRESERVING
 * 100% of the style's colors, sizes, borders, shadows, alignments, karaoke tags, and animations!
 */
internal fun SubtitleFontManager.sanitizeAssForFallbackImpl(context: Context, assContent: String): String {
    if (assContent.isBlank()) return assContent
    if (!assContent.contains("[V4+ Styles]", ignoreCase = true) &&
        !assContent.contains("[V4 Styles]", ignoreCase = true)
    ) return assContent

    try {
        val lines = assContent.lines().toMutableList()
        var inStylesSection = false
        var styleFormatFields = emptyList<String>()
        val availableCache = mutableMapOf<String, Boolean>()

        fun available(fontName: String): Boolean {
            val clean = fontName.trim()
            if (clean.isBlank()) return false
            return availableCache.getOrPut(clean.lowercase(java.util.Locale.ROOT)) {
                isFontAvailable(context, clean)
            }
        }

        // A font the subtitle asks for but nobody ships is replaced by the font the USER
        // selected (so their choice really is what gets displayed); only when the user
        // selected nothing does the bundled multi-script font take over.
        val replacementFont = selectedFontRenderName?.takeIf { it.isNotBlank() } ?: BUNDLED_FALLBACK_FONT_FAMILY
        // Normal subtitle editor font: when the video/subtitle does NOT ship the font a style
        // asks for, the font the user picked is used (system fonts like Arial included).
        // A font that IS attached to the video/subtitle always keeps its own font.
        val userFont = selectedFontRenderName?.takeIf { it.isNotBlank() }
        val suppliedCache = mutableMapOf<String, Boolean>()
        fun supplied(fontName: String): Boolean =
            suppliedCache.getOrPut(fontName.trim().lowercase(java.util.Locale.ROOT)) {
                isSuppliedByCurrentVideo(context, fontName)
            }
        fun fallbackFont(fontName: String): String = when {
            !preservePerStyleFontsOnAss && userFont != null && !supplied(fontName) -> userFont
            available(fontName) -> fontName
            else -> replacementFont
        }

        for (index in lines.indices) {
            val original = lines[index]
            val trimmed = original.trim()
            if (trimmed.startsWith("[V4+ Styles]", ignoreCase = true) ||
                trimmed.startsWith("[V4 Styles]", ignoreCase = true)
            ) {
                inStylesSection = true
                continue
            }
            if (trimmed.startsWith("[") && inStylesSection) inStylesSection = false

            if (inStylesSection && trimmed.startsWith("Format:", ignoreCase = true)) {
                styleFormatFields = trimmed.substringAfter(":")
                    .split(",").map { it.trim().lowercase(java.util.Locale.ROOT) }
                continue
            }

            if (inStylesSection && trimmed.startsWith("Style:", ignoreCase = true)) {
                val prefixLength = original.indexOf("Style:", ignoreCase = true)
                val prefix = if (prefixLength >= 0) original.substring(0, prefixLength) else ""
                val parts = trimmed.substringAfter(":").split(",").toMutableList()
                val fontIndex = styleFormatFields.indexOf("fontname").takeIf { it >= 0 } ?: 1
                if (fontIndex in parts.indices) {
                    parts[fontIndex] = fallbackFont(parts[fontIndex])
                    lines[index] = prefix + "Style: " + parts.joinToString(",")
                }
            }
        }

        // Inline \fn overrides can name a missing font even when the base style is valid.
        val fnPattern = Regex("\\\\fn([^\\\\}]+)")
        for (index in lines.indices) {
            val line = lines[index]
            if (!line.contains("\\fn")) continue
            lines[index] = fnPattern.replace(line) { match ->
                "\\fn" + fallbackFont(match.groupValues[1])
            }
        }

        return lines.joinToString("\n")
    } catch (e: Exception) {
        Log.w(TAG, "Error sanitizing ASS styles for fallback", e)
        return assContent
    }
}

/**
 * Advanced ASS/SSA helper. Replaces ONLY the font names (Style lines + inline \\fn tags) that
 * nobody provides - not the video/subtitle, not the sub_fonts cache and not the device - with
 * the fallback font (the font the user selected in the normal subtitle editor, otherwise the
 * bundled Go Noto). Fonts that are available are never touched, and line endings, positions,
 * colours, tags and animations are preserved exactly.
 *
 * Returns null when nothing needed replacing, so callers can keep playing the original track.
 */
internal fun SubtitleFontManager.replaceMissingFontsKeepingLayoutImpl(context: Context, assContent: String): String? {
    if (assContent.isBlank()) return null
    if (!assContent.contains("[V4+ Styles]", ignoreCase = true) &&
        !assContent.contains("[V4 Styles]", ignoreCase = true)
    ) return null

    val replacement = selectedFontRenderName?.takeIf { it.isNotBlank() } ?: BUNDLED_FALLBACK_FONT_FAMILY
    val cache = mutableMapOf<String, Boolean>()
    var changed = false

    fun ok(bare: String): Boolean {
        if (bare.isBlank()) return true
        return cache.getOrPut(bare.lowercase(java.util.Locale.ROOT)) {
            // Cheapest / cached lookups first; isFontAvailable re-reads font name tables.
            findFontFile(context, bare) != null ||
                isSuppliedByCurrentVideo(context, bare) ||
                isFontAvailable(context, bare)
        }
    }

    fun fixed(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return raw
        val vertical = trimmed.startsWith("@")
        val bare = trimmed.removePrefix("@")
        if (ok(bare)) return raw
        changed = true
        return raw.replace(trimmed, (if (vertical) "@" else "") + replacement)
    }

    val lines = assContent.split("\n").toMutableList()
    var inStyles = false
    var format = emptyList<String>()
    val fnPattern = Regex("\\\\fn([^\\\\}]+)")
    for (i in lines.indices) {
        val original = lines[i]
        val t = original.trim()
        if (t.startsWith("[")) {
            inStyles = t.startsWith("[V4+ Styles]", ignoreCase = true) ||
                t.startsWith("[V4 Styles]", ignoreCase = true)
            continue
        }
        if (inStyles && t.startsWith("Format:", ignoreCase = true)) {
            format = t.substringAfter(":").split(",").map { it.trim().lowercase(java.util.Locale.ROOT) }
            continue
        }
        if (inStyles && t.startsWith("Style:", ignoreCase = true)) {
            val idx = original.indexOf("Style:", ignoreCase = true)
            val head = original.substring(0, idx + 6)
            val parts = original.substring(idx + 6).split(",").toMutableList()
            val fontIndex = format.indexOf("fontname").takeIf { it >= 0 } ?: 1
            if (fontIndex in parts.indices) {
                val before = parts[fontIndex]
                val after = fixed(before)
                if (after != before) {
                    parts[fontIndex] = after
                    lines[i] = head + parts.joinToString(",")
                }
            }
            continue
        }
        if (!inStyles && original.contains("\\fn")) {
            lines[i] = fnPattern.replace(original) { m -> "\\fn" + fixed(m.groupValues[1]) }
        }
    }
    return if (changed) lines.joinToString("\n") else null
}

/**
 * Collects up to 400 unique letter codepoints used by Dialogue lines referencing [styleName]
 * (ignoring ASS `{...}` tags, `\N`/`\n`/`\h`, and `\p1...\p0` drawing vectors). Falls back to
 * sampling all Dialogue lines if [styleName] has no explicit events yet (e.g. header-only probe).
 */
internal fun SubtitleFontManager.collectStyleSampleCodePointsImpl(assContent: String, styleName: String): IntArray {
    if (assContent.isBlank()) return IntArray(0)
    val targetNorm = styleName.trim().removePrefix("*").lowercase(java.util.Locale.ROOT)
    val lines = assContent.split("\n")
    var inEvents = false
    var eventFormat = emptyList<String>()
    val styleSet = LinkedHashSet<Int>()
    val anySet = LinkedHashSet<Int>()

    fun scanTextInto(text: String, dest: LinkedHashSet<Int>) {
        var i = 0
        var drawing = false
        val len = text.length
        while (i < len && dest.size < 400) {
            val ch = text[i]
            if (ch == '{') {
                val close = text.indexOf('}', i)
                if (close < 0) break
                val block = text.substring(i + 1, close)
                val pIdx = block.indexOf("\\p")
                if (pIdx >= 0 && pIdx + 2 < block.length && block[pIdx + 2].isDigit()) {
                    drawing = block[pIdx + 2] != '0'
                }
                i = close + 1
                continue
            }
            if (ch == '\\' && i + 1 < len && (text[i + 1] == 'N' || text[i + 1] == 'n' || text[i + 1] == 'h')) {
                i += 2
                continue
            }
            if (!drawing) {
                val cp = text.codePointAt(i)
                if (Character.isLetter(cp)) dest.add(cp)
                i += Character.charCount(cp)
            } else {
                i++
            }
        }
    }

    for (raw in lines) {
        val t = raw.trim()
        if (t.startsWith("[")) {
            inEvents = t.equals("[Events]", ignoreCase = true)
            continue
        }
        if (!inEvents) continue
        if (t.startsWith("Format:", ignoreCase = true)) {
            eventFormat = t.substringAfter(":").split(",").map { it.trim().lowercase(java.util.Locale.ROOT) }
            continue
        }
        if (t.startsWith("Dialogue:", ignoreCase = true)) {
            val cols = if (eventFormat.isNotEmpty()) eventFormat.size else 10
            val styleIdx = eventFormat.indexOf("style").takeIf { it >= 0 } ?: 3
            val parts = t.substringAfter(":").split(",", limit = cols)
            if (parts.size == cols && styleIdx < cols) {
                val evStyle = parts[styleIdx].trim().removePrefix("*").lowercase(java.util.Locale.ROOT)
                val text = parts[cols - 1]
                if (evStyle == targetNorm) {
                    scanTextInto(text, styleSet)
                    if (styleSet.size >= 400) break
                } else if (anySet.size < 400) {
                    scanTextInto(text, anySet)
                }
            }
        }
    }
    val chosen = if (styleSet.isNotEmpty()) styleSet else anySet
    return chosen.toIntArray()
}

internal fun SubtitleFontManager.checkFontSupportsCodePointsImpl(
    context: Context,
    fontName: String,
    codePoints: IntArray
): SubtitleFontManager.FontScriptCheckResult {
    if (codePoints.isEmpty()) return SubtitleFontManager.FontScriptCheckResult(true, 0, 0, null)
    val clean = fontName.trim().removePrefix("@")
    if (clean.isBlank() || clean.equals(BUNDLED_FALLBACK_FONT_FAMILY, ignoreCase = true)) {
        return SubtitleFontManager.FontScriptCheckResult(true, 0, codePoints.size, null)
    }

    val cov: GlyphRanges? = findFontFile(context, clean)?.let { coverageOf(it) }
        ?: findSystemFaceByName(clean)?.coverage
        ?: downloadedFaces(context).firstOrNull {
            it.name.equals(clean, ignoreCase = true) || (it.fullName?.equals(clean, ignoreCase = true) == true)
        }?.coverage

    if (cov == null) {
        return SubtitleFontManager.FontScriptCheckResult(true, 0, codePoints.size, null)
    }

    var missing = 0
    var nonAsciiTotal = 0
    var nonAsciiMissing = 0
    for (cp in codePoints) {
        val covered = cov.covers(cp)
        if (!covered) missing++
        if (cp > 0x024F) {
            nonAsciiTotal++
            if (!covered) nonAsciiMissing++
        }
    }
    val incompatible = when {
        nonAsciiTotal > 0 && nonAsciiMissing * 2 >= nonAsciiTotal -> true
        missing > 0 && missing * 10 >= codePoints.size -> true
        else -> false
    }
    val reason = if (incompatible) {
        "\"$clean\" does not support this subtitle's language ($missing/${codePoints.size} characters missing) — original font kept to prevent tofu boxes"
    } else null
    return SubtitleFontManager.FontScriptCheckResult(!incompatible, missing, codePoints.size, reason)
}

internal fun SubtitleFontManager.sanitizeAdvancedAssOverridesImpl(
    context: Context,
    assContent: String,
    overrides: AssSubtitleOverrides
): AssSubtitleOverrides {
    if (overrides.isEmpty || assContent.isBlank()) return overrides
    var result = overrides
    for ((styleName, fields) in overrides.styles) {
        val chosenFont = fields[AssFields.FONT_NAME] ?: continue
        val check = checkFontSupportsAssStyle(context, assContent, styleName, chosenFont)
        if (!check.compatible) {
            result = result.withoutField(styleName, AssFields.FONT_NAME)
        }
    }
    return result
}
