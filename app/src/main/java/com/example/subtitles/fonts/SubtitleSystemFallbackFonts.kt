package com.example.player

import android.content.Context
import android.util.Log
import java.io.File

import com.example.player.SubtitleFontManager.GlyphRanges
import com.example.player.SubtitleFontManager.SystemFallbackFont
import com.example.player.SubtitleFontManager.SystemFontEntry

/**
 * Glyph cmap coverage, Android system font scanning & Go-Noto fallback matching extensions for [SubtitleFontManager].
 * Feature: Subtitle font resolution & fallback matching (`SubtitleFontManager`).
 * Entry point: `subtitles/fonts/SubtitleFontResolver.kt`.
 * Documented in: `brain/categories/subtitles.md`.
 */
internal fun SubtitleFontManager.coverageOf(file: File): GlyphRanges? {
    val key = file.absolutePath + "|" + file.length() + "|" + file.lastModified()
    coverageCache[key]?.let { return it }
    if (key in coverageMissing) return null
    val parsed = try {
        if (file.exists() && file.length() in 100..(60L * 1024 * 1024)) parseCmapRanges(file.readBytes()) else null
    } catch (_: Throwable) { null }
    if (parsed == null) { coverageMissing.add(key); return null }
    coverageCache[key] = parsed
    return parsed
}

/** Reads the cmap table (formats 4 and 12) of a TTF/OTF (first face of a TTC). */
internal fun SubtitleFontManager.parseCmapRanges(bytes: ByteArray): GlyphRanges? {
    if (bytes.size < 16) return null
    return parseCmapRanges(java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.BIG_ENDIAN), 0)
}

/** Same as above but reads straight from a (memory-mapped) buffer; [ttcIndex] picks the face of a TTC. */
internal fun SubtitleFontManager.parseCmapRanges(buf: java.nio.ByteBuffer, ttcIndex: Int): GlyphRanges? {
    try {
        val limit = buf.limit()
        if (limit < 16) return null
        var base = 0
        if (buf.getInt(0) == 0x74746366) { // 'ttcf'
            val faces = buf.getInt(8)
            val idx = if (ttcIndex in 0 until faces) ttcIndex else 0
            base = buf.getInt(12 + idx * 4)
        }
        val numTables = buf.getShort(base + 4).toInt() and 0xFFFF
        var cmapOff = -1
        for (i in 0 until numTables) {
            val rec = base + 12 + i * 16
            if (rec + 16 > limit) break
            if (buf.getInt(rec) == 0x636D6170) { cmapOff = buf.getInt(rec + 8); break } // 'cmap'
        }
        if (cmapOff < 0 || cmapOff + 4 > limit) return null
        val subCount = buf.getShort(cmapOff + 2).toInt() and 0xFFFF
        val pairs = ArrayList<LongArray>()
        val seenOffsets = HashSet<Int>()
        for (i in 0 until subCount) {
            val rec = cmapOff + 4 + i * 8
            if (rec + 8 > limit) break
            val platform = buf.getShort(rec).toInt() and 0xFFFF
            val encoding = buf.getShort(rec + 2).toInt() and 0xFFFF
            val isUnicode = platform == 0 || (platform == 3 && (encoding == 1 || encoding == 10))
            if (!isUnicode) continue
            val sub = cmapOff + buf.getInt(rec + 4)
            if (sub < 0 || sub + 4 > limit || !seenOffsets.add(sub)) continue
            when (buf.getShort(sub).toInt() and 0xFFFF) {
                12 -> {
                    val groups = buf.getInt(sub + 12)
                    for (g in 0 until groups) {
                        val gp = sub + 16 + g * 12
                        if (gp + 12 > limit) break
                        val start = buf.getInt(gp).toLong() and 0xFFFFFFFFL
                        val end = buf.getInt(gp + 4).toLong() and 0xFFFFFFFFL
                        if (end >= start && end <= 0x10FFFF) pairs.add(longArrayOf(start, end))
                    }
                }
                4 -> {
                    val segX2 = buf.getShort(sub + 6).toInt() and 0xFFFF
                    val seg = segX2 / 2
                    val endBase = sub + 14
                    val startBase = endBase + segX2 + 2
                    val deltaBase = startBase + segX2
                    val rangeBase = deltaBase + segX2
                    for (sIdx in 0 until seg) {
                        val end = buf.getShort(endBase + sIdx * 2).toInt() and 0xFFFF
                        val start = buf.getShort(startBase + sIdx * 2).toInt() and 0xFFFF
                        val rangeOff = buf.getShort(rangeBase + sIdx * 2).toInt() and 0xFFFF
                        if (start > end || start == 0xFFFF) continue
                        if (rangeOff == 0) {
                            pairs.add(longArrayOf(start.toLong(), end.toLong()))
                        } else {
                            var runStart = -1
                            for (cp in start..end) {
                                val addr = rangeBase + sIdx * 2 + rangeOff + (cp - start) * 2
                                val glyph = if (addr + 2 <= limit) buf.getShort(addr).toInt() and 0xFFFF else 0
                                if (glyph != 0) {
                                    if (runStart < 0) runStart = cp
                                } else if (runStart >= 0) {
                                    pairs.add(longArrayOf(runStart.toLong(), (cp - 1).toLong())); runStart = -1
                                }
                            }
                            if (runStart >= 0) pairs.add(longArrayOf(runStart.toLong(), end.toLong()))
                        }
                    }
                }
            }
        }
        if (pairs.isEmpty()) return null
        pairs.sortBy { it[0] }
        val starts = ArrayList<Int>()
        val ends = ArrayList<Int>()
        var cs = pairs[0][0]
        var ce = pairs[0][1]
        for (i in 1 until pairs.size) {
            val (a, b) = pairs[i][0] to pairs[i][1]
            if (a <= ce + 1) { if (b > ce) ce = b } else {
                starts.add(cs.toInt()); ends.add(ce.toInt()); cs = a; ce = b
            }
        }
        starts.add(cs.toInt()); ends.add(ce.toInt())
        return GlyphRanges(starts.toIntArray(), ends.toIntArray())
    } catch (_: Throwable) {
        return null
    }
}

// ---------------------------------------------------------------------------------------
// Device (system) fonts as the multi-script fallback
// ---------------------------------------------------------------------------------------

/** Prefix of the symlinks (in sub_fonts) that point at the phone's own font files. */

internal fun SubtitleFontManager.removeStaleBundledFont(context: Context, fontsDir: File) {
    try {
        val shipped = try {
            context.assets.open("fonts/$BUNDLED_FALLBACK_FONT_FILE").close(); true
        } catch (_: Throwable) { false }
        if (!shipped) File(fontsDir, BUNDLED_FALLBACK_FONT_FILE).delete()
    } catch (_: Throwable) {}
}

/**
 * Indexes the phone's own script fonts (Roboto, Noto Sans Devanagari/Arabic/Thai/CJK/... exactly as
 * listed in /system/etc/fonts.xml) by linking them into sub_fonts_sys (not into sub_fonts, see below). Nothing is
 * copied, so it costs no storage, and it works offline. Returned in priority order: the default
 * sans-serif first, then fonts of the phone's current language, then the rest.
 */
internal fun SubtitleFontManager.prepareSystemFallbackFonts(context: Context, fontsDir: File): List<SystemFallbackFont> {
    val key = java.util.Locale.getDefault().toLanguageTag()
    val cached = systemFallbacks
    if (systemFallbackKey == key && (cached.isEmpty() || cached.all { it.link.exists() })) return cached
    synchronized(systemFallbackLock) {
        val again = systemFallbacks
        if (systemFallbackKey == key && (again.isEmpty() || again.all { it.link.exists() })) return again
        // Most links live OUTSIDE sub_fonts. libass reads every file of its fonts folder each time a subtitle
        // track is started (select / switch), on mpv's core thread; ~100 linked system fonts (100+ MB) made
        // every subtitle change stall picture and sound. Only the few fonts that must always be found by libass
        // (the phone's default font + the phone-language fonts) are also linked into sub_fonts. The rest is still
        // found by fontconfig by family name (their folders are in fonts.conf).
        val sysDir = File(fontsDir.parentFile ?: fontsDir, SYS_LINK_DIR_NAME).apply { mkdirs() }
        val built = try {
            buildSystemFallbacks(sysDir, fontsDir, java.util.Locale.getDefault())
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to link system fonts for subtitle fallback", t)
            emptyList()
        }
        systemFallbacks = built
        systemFallbackKey = key
        built.firstOrNull { it.isDefaultSans }?.let { systemDefaultFamily = it.name }
        scanAllSystemFaces() // starts the one-time background scan; never blocks
        return built
    }
}

/** sys_ link names that were added to the libass fonts folder because a subtitle really needed them. */

internal fun SubtitleFontManager.ensureVisibleToLibass(context: Context, font: SystemFallbackFont): Boolean {
    try {
        val name = if (font.link.name.startsWith(SYS_LINK_PREFIX)) font.link.name else SYS_LINK_PREFIX + font.link.name
        val dst = File(getSubFontsDir(context), name)
        if (dst.exists()) { onDemandLinked.add(name); return false }
        dst.delete()
        android.system.Os.symlink(font.link.canonicalPath, dst.absolutePath)
        onDemandLinked.add(name)
        return true
    } catch (_: Throwable) {}
    return false
}

/**
 * Embedded (MKV) text subtitles are rendered by libass itself, so their text never passes through
 * [applyGlyphFallback]. Called in the BACKGROUND with the track's text: every script in it gets a font
 * (phone first, Google Noto when the phone has none) handed to libass. Returns true when a font was newly
 * handed over, i.e. the active embedded track has to be re-initialised once to pick it up.
 */
internal fun SubtitleFontManager.linkFontsForEmbeddedTextImpl(context: Context, text: String): Boolean {
    if (text.isBlank()) return false
    var created = false
    try {
        val fallbacks = prepareSystemFallbackFonts(context, getSubFontsDir(context))
        scanAllSystemFaces()
        var waited = 0
        while (allFacesCache == null && waited < 8000) { Thread.sleep(100); waited += 100 }
        val cps = LinkedHashSet<Int>()
        var hint: String? = null
        var i = 0
        while (i < text.length) {
            val c = text.codePointAt(i)
            i += Character.charCount(c)
            if (c < 0x80) continue
            if (c in 0x3040..0x30FF || c in 0x31F0..0x31FF || c in 0xFF66..0xFF9F) hint = "ja"
            else if ((c in 0xAC00..0xD7AF || c in 0x1100..0x11FF || c in 0x3130..0x318F) && hint == null) hint = "ko"
            if (cps.size < 30000) cps.add(c)
        }
        if (hint == null) {
            hint = java.util.Locale.getDefault().language.lowercase(java.util.Locale.ROOT).takeIf { it.isNotBlank() }
        }
        val m1 = HashMap<Long, SystemFallbackFont?>()
        val m2 = HashMap<Long, SystemFallbackFont?>()
        val m3 = HashMap<Long, SystemFallbackFont?>()
        for (cp in cps) {
            val found = pickSystemFallback(fallbacks, cp, hint, m1)
                ?: pickSystemFallback(scanAllSystemFaces(), cp, hint, m2)
                ?: pickSystemFallback(downloadedFaces(context), cp, hint, m3)
            if (found != null) {
                if (ensureVisibleToLibass(context, found)) created = true
            } else if (allFacesCache != null) {
                requestOnlineFont(context, cp)
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Embedded subtitle font link failed", t)
    }
    return created
}

// ---------------------------------------------------------------------------------------------
// Script coverage that does NOT depend on /system/etc/fonts.xml language tags:
//  1. every face of every font file in the phone's font folders is checked by its real glyph table;
//  2. if the phone has no font at all for a script, the matching Google Noto font is downloaded once
//     (needs internet, ~100-400 KB) and kept in sub_fonts for every later subtitle.
// ---------------------------------------------------------------------------------------------


internal fun SubtitleFontManager.ttcFaceCount(file: File): Int = try {
    java.io.RandomAccessFile(file, "r").use { raf ->
        val head = ByteArray(12)
        raf.readFully(head)
        if (String(head, 0, 4, Charsets.ISO_8859_1) == "ttcf") java.nio.ByteBuffer.wrap(head).order(java.nio.ByteOrder.BIG_ENDIAN).getInt(8) else 1
    }
} catch (_: Throwable) { 1 }

internal fun SubtitleFontManager.faceFont(file: File, index: Int): SystemFallbackFont? {
    val names = readFaceNames(file, index) ?: return null
    val family = (names.first ?: names.second)?.takeIf { it.isNotBlank() } ?: return null
    if (family.any { it == '{' || it == '}' || it == '\\' || it == ',' }) return null
    return SystemFallbackFont(file, index, family, names.second, false, null)
}


internal fun SubtitleFontManager.scanAllSystemFaces(): List<SystemFallbackFont> {
    allFacesCache?.let { return it }
    if (allFacesScanStarted.compareAndSet(false, true)) {
        Thread({
            try {
                val out = ArrayList<SystemFallbackFont>()
                val skip = listOf("italic", "bold", "thin", "light", "black", "medium", "condensed", "semi", "demi", "extra")
                val exts = setOf("ttf", "otf", "ttc", "otc")
                for (d in SYSTEM_FONT_DIRS) {
                    val files = try { File(d).listFiles() } catch (_: Throwable) { null } ?: continue
                    for (f in files.sortedBy { it.name }) {
                        if (!f.isFile || f.extension.lowercase(java.util.Locale.ROOT) !in exts) continue
                        val lower = f.name.lowercase(java.util.Locale.ROOT)
                        if (skip.any { lower.contains(it) }) continue
                        val faces = if (lower.endsWith("c")) ttcFaceCount(f).coerceIn(1, 16) else 1
                        for (i in 0 until faces) faceFont(f, i)?.let { out.add(it) }
                    }
                }
                // Android's own list of installed fonts (the one text editors use): also finds OEM / user-installed
                // fonts that live outside the folders above or are missing from fonts.xml.
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    try { addAndroidSystemFonts(out) } catch (t: Throwable) { Log.w(TAG, "SystemFonts API unavailable", t) }
                }
                // Read every glyph table now (background) so later look-ups are plain memory reads.
                for (f in out) { try { f.coverage } catch (_: Throwable) {} }
                allFacesCache = out
            } catch (t: Throwable) {
                Log.w(TAG, "System font scan failed", t)
                allFacesCache = emptyList()
            }
        }, "subtitle-font-scan").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }
    return emptyList()
}

@android.annotation.TargetApi(29)
internal fun SubtitleFontManager.addAndroidSystemFonts(out: MutableList<SystemFallbackFont>) {
    val known = HashSet<String>()
    for (f in out) known.add(f.link.absolutePath + "#" + f.ttcIndex)
    val skip = listOf("italic", "bold", "thin", "light", "black", "medium", "condensed", "semi", "demi", "extra")
    for (font in android.graphics.fonts.SystemFonts.getAvailableFonts()) {
        val file = font.file ?: continue
        val lower = file.name.lowercase(java.util.Locale.ROOT)
        if (skip.any { lower.contains(it) }) continue
        if (!known.add(file.absolutePath + "#" + font.ttcIndex)) continue
        faceFont(file, font.ttcIndex)?.let { out.add(it) }
    }
}

/** Noto fonts downloaded earlier (files in sub_fonts). */
internal fun SubtitleFontManager.downloadedFaces(context: Context): List<SystemFallbackFont> {
    downloadedFacesCache?.let { return it }
    val out = ArrayList<SystemFallbackFont>()
    try {
        getSubFontsDir(context).listFiles()?.filter { it.isFile && it.name.startsWith(DL_PREFIX) }?.sortedBy { it.name }?.forEach { f ->
            faceFont(f, 0)?.let { out.add(it) }
        }
    } catch (_: Throwable) {}
    downloadedFacesCache = out
    return out
}

/** Google Noto family identifier for the Unicode script/range of [cp]; null when none is known. */
internal fun SubtitleFontManager.onlineFontFor(cp: Int): String? = when (cp) {
    in 0x0080..0x024F, in 0x0250..0x02AF, in 0x0370..0x03FF, in 0x0400..0x052F,
    in 0x1D00..0x1EFF, in 0x1F00..0x1FFF, in 0x2000..0x20CF, in 0x2100..0x218F,
    in 0xA640..0xA69F -> "NotoSans"
    in 0x0530..0x058F -> "NotoSansArmenian"
    in 0x0590..0x05FF, in 0xFB1D..0xFB4F -> "NotoSansHebrew"
    in 0x0600..0x06FF, in 0x0750..0x077F, in 0x08A0..0x08FF, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> "NotoSansArabic"
    in 0x0700..0x074F -> "NotoSansSyriac"
    in 0x0780..0x07BF -> "NotoSansThaana"
    in 0x0900..0x097F, in 0xA8E0..0xA8FF -> "NotoSansDevanagari"
    in 0x0980..0x09FF -> "NotoSansBengali"
    in 0x0A00..0x0A7F -> "NotoSansGurmukhi"
    in 0x0A80..0x0AFF -> "NotoSansGujarati"
    in 0x0B00..0x0B7F -> "NotoSansOriya"
    in 0x0B80..0x0BFF -> "NotoSansTamil"
    in 0x0C00..0x0C7F -> "NotoSansTelugu"
    in 0x0C80..0x0CFF -> "NotoSansKannada"
    in 0x0D00..0x0D7F -> "NotoSansMalayalam"
    in 0x0D80..0x0DFF -> "NotoSansSinhala"
    in 0x0E00..0x0E7F -> "NotoSansThai"
    in 0x0E80..0x0EFF -> "NotoSansLao"
    in 0x0F00..0x0FFF -> "NotoSerifTibetan"
    in 0x1000..0x109F -> "NotoSansMyanmar"
    in 0x10A0..0x10FF, in 0x2D00..0x2D2F -> "NotoSansGeorgian"
    in 0x1100..0x11FF, in 0x3130..0x318F, in 0xAC00..0xD7AF -> "NotoSansKR"
    in 0x1200..0x139F -> "NotoSansEthiopic"
    in 0x1780..0x17FF -> "NotoSansKhmer"
    in 0x1800..0x18AF -> "NotoSansMongolian"
    in 0x2190..0x21FF, in 0x2300..0x25FF -> "NotoSansSymbols"
    in 0x2200..0x22FF, in 0x27C0..0x27EF, in 0x2980..0x2AFF -> "NotoSansMath"
    in 0x2600..0x27BF, in 0x1F000..0x1FAFF -> "NotoColorEmoji"
    in 0x2800..0x28FF -> "NotoSansSymbols2"
    in 0x3040..0x30FF, in 0x31F0..0x31FF, in 0xFF66..0xFF9F -> "NotoSansJP"
    in 0x3100..0x312F, in 0x3400..0x4DBF, in 0x4E00..0x9FFF, in 0xF900..0xFAFF, in 0x20000..0x2FA1F -> "NotoSansSC"
    else -> null
}

private fun googleDisplayNameFor(compactFamily: String): String = when (compactFamily) {
    "NotoSans" -> "Noto Sans"
    "NotoSansArmenian" -> "Noto Sans Armenian"
    "NotoSansHebrew" -> "Noto Sans Hebrew"
    "NotoSansArabic" -> "Noto Sans Arabic"
    "NotoSansSyriac" -> "Noto Sans Syriac"
    "NotoSansThaana" -> "Noto Sans Thaana"
    "NotoSansDevanagari" -> "Noto Sans Devanagari"
    "NotoSansBengali" -> "Noto Sans Bengali"
    "NotoSansGurmukhi" -> "Noto Sans Gurmukhi"
    "NotoSansGujarati" -> "Noto Sans Gujarati"
    "NotoSansOriya" -> "Noto Sans Oriya"
    "NotoSansTamil" -> "Noto Sans Tamil"
    "NotoSansTelugu" -> "Noto Sans Telugu"
    "NotoSansKannada" -> "Noto Sans Kannada"
    "NotoSansMalayalam" -> "Noto Sans Malayalam"
    "NotoSansSinhala" -> "Noto Sans Sinhala"
    "NotoSansThai" -> "Noto Sans Thai"
    "NotoSansLao" -> "Noto Sans Lao"
    "NotoSerifTibetan" -> "Noto Serif Tibetan"
    "NotoSansMyanmar" -> "Noto Sans Myanmar"
    "NotoSansGeorgian" -> "Noto Sans Georgian"
    "NotoSansKR" -> "Noto Sans KR"
    "NotoSansEthiopic" -> "Noto Sans Ethiopic"
    "NotoSansKhmer" -> "Noto Sans Khmer"
    "NotoSansMongolian" -> "Noto Sans Mongolian"
    "NotoSansSymbols" -> "Noto Sans Symbols"
    "NotoSansSymbols2" -> "Noto Sans Symbols 2"
    "NotoSansMath" -> "Noto Sans Math"
    "NotoColorEmoji" -> "Noto Color Emoji"
    "NotoSansJP" -> "Noto Sans JP"
    "NotoSansSC" -> "Noto Sans SC"
    else -> compactFamily
}

/**
 * No font of the phone covers [cp]: copy from local persistent cache or fetch Google Noto
 * in the background. Offline-safe, never blocks playback, and writes Fontconfig rules on finish.
 */
internal fun SubtitleFontManager.requestOnlineFont(context: Context, cp: Int) {
    val family = onlineFontFor(cp) ?: return
    try {
        val dst = File(getSubFontsDir(context), "$DL_PREFIX$family.ttf")
        if (dst.exists()) return
        GoogleFontsManager.ensureNotoFallback(
            context = context,
            compactFamily = family,
            googleDisplayName = googleDisplayNameFor(family),
            subFontsFile = dst,
            cp = cp
        ) {
            downloadedFacesCache = null
            GoogleFontsManager.notifyFontsChanged()
        }
    } catch (_: Throwable) {}
}

/**
 * Writes Fontconfig configuration with Android system font folders, cached Noto/user folders,
 * and weak-append multi-script fallback rules so libass keeps the user's selected font primary
 * and falls back across Arabic, Devanagari, Hebrew, CJK, Cyrillic, Symbols, and Emoji without tofus.
 */
internal fun SubtitleFontManager.writeFontconfigConfig(context: Context, extraDir: String? = null) {
    try {
        val app = context.applicationContext
        val fcDir = File(app.filesDir, "fontconfig").apply { mkdirs() }
        val cacheDir = File(app.cacheDir, "fontconfig-cache").apply { mkdirs() }
        val conf = File(fcDir, "fonts.conf")

        val dirs = LinkedHashSet<String>()
        dirs.add(getSubFontsDir(app).absolutePath)
        File(app.filesDir, SYS_LINK_DIR_NAME).apply { mkdirs() }.let { dirs.add(it.absolutePath) }
        GoogleFontsManager.googleFontsDir(app).let { dirs.add(it.absolutePath) }
        if (!extraDir.isNullOrBlank() && File(extraDir).isDirectory) dirs.add(extraDir)
        for (d in SYSTEM_FONT_DIRS) {
            if (File(d).isDirectory) dirs.add(d)
        }
        if (File("/data/fonts").isDirectory) dirs.add("/data/fonts")

        val fallbacks = LinkedHashSet<String>()
        for (f in downloadedFaces(app)) fallbacks.add(f.name)
        for (f in systemFallbacks) fallbacks.add(f.name)
        for (name in listOf(
            "Noto Sans", "Noto Sans Arabic", "Noto Naskh Arabic", "Noto Sans Devanagari",
            "Noto Sans Hebrew", "Noto Sans Bengali", "Noto Sans Tamil", "Noto Sans Telugu",
            "Noto Sans Kannada", "Noto Sans Malayalam", "Noto Sans Gujarati", "Noto Sans Gurmukhi",
            "Noto Sans Oriya", "Noto Sans Thai", "Noto Sans Myanmar", "Noto Sans Khmer",
            "Noto Sans CJK JP", "Noto Sans JP", "Noto Sans CJK SC", "Noto Sans SC",
            "Noto Sans CJK KR", "Noto Sans KR", "Noto Sans CJK TC",
            "Noto Sans Symbols", "Noto Sans Symbols 2", "Noto Sans Math",
            "Noto Color Emoji", "Roboto"
        )) {
            fallbacks.add(name)
        }

        fun xmlEsc(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        val defaultFam = xmlEsc(systemDefaultFamily.ifBlank { "Roboto" })
        val cleanFallbacks = fallbacks.filter { it.isNotBlank() && !it.any { ch -> ch.isISOControl() } }.take(48)

        val xml = buildString {
            append("<?xml version=\"1.0\"?>\n<!DOCTYPE fontconfig SYSTEM \"urn:fontconfig:fonts.dtd\">\n<fontconfig>\n")
            for (d in dirs) {
                append("  <dir>").append(xmlEsc(d)).append("</dir>\n")
            }
            for ((reqAlias, targetFamily) in GoogleFontsManager.getFontAliases(app)) {
                append("  <alias>\n    <family>").append(xmlEsc(reqAlias)).append("</family>\n    <prefer>\n")
                append("      <family>").append(xmlEsc(targetFamily)).append("</family>\n")
                for (fb in cleanFallbacks.take(12)) {
                    append("      <family>").append(xmlEsc(fb)).append("</family>\n")
                }
                append("    </prefer>\n  </alias>\n")
            }
            for (generic in listOf("sans-serif", "sans", "Arial", "Helvetica", "Liberation Sans", "DejaVu Sans", "Verdana", "Tahoma", "Segoe UI")) {
                append("  <alias>\n    <family>").append(xmlEsc(generic)).append("</family>\n    <prefer>\n")
                if (!generic.equals("sans-serif", true) && !generic.equals("sans", true)) {
                    append("      <family>").append(defaultFam).append("</family>\n")
                }
                for (fb in cleanFallbacks) {
                    append("      <family>").append(xmlEsc(fb)).append("</family>\n")
                }
                append("    </prefer>\n  </alias>\n")
            }
            append("  <match target=\"pattern\">\n    <edit name=\"family\" mode=\"append\" binding=\"weak\">\n")
            for (fb in cleanFallbacks) {
                append("      <string>").append(xmlEsc(fb)).append("</string>\n")
            }
            append("    </edit>\n  </match>\n")
            append("  <cachedir>").append(xmlEsc(cacheDir.absolutePath)).append("</cachedir>\n</fontconfig>\n")
        }
        if (!conf.exists() || runCatching { conf.readText() }.getOrNull() != xml) {
            val tmp = File(fcDir, "fonts.conf.tmp")
            tmp.writeText(xml)
            tmp.renameTo(conf)
        }
        val curPath = android.system.Os.getenv("FONTCONFIG_PATH")
        if (curPath != fcDir.absolutePath) {
            android.system.Os.setenv("FONTCONFIG_PATH", fcDir.absolutePath, true)
            android.system.Os.setenv("FONTCONFIG_FILE", conf.absolutePath, true)
        }
    } catch (_: Throwable) {}
}

internal fun SubtitleFontManager.buildSystemFallbacks(fontsDir: File, libassDir: File, locale: java.util.Locale): List<SystemFallbackFont> {
    var entries = parseSystemFontsXml()
    if (entries.isEmpty()) entries = scanSystemFontDirs()

    fun langMatches(lang: String?): Boolean {
        if (lang.isNullOrBlank()) return false
        val country = locale.country.uppercase(java.util.Locale.ROOT)
        val hant = locale.script.equals("Hant", true) || country in setOf("TW", "HK", "MO")
        return lang.split(',', ' ').filter { it.isNotBlank() }.any { tag ->
            val parts = tag.trim().split('-', '_')
            if (!parts[0].equals(locale.language, ignoreCase = true)) return@any false
            val script = parts.getOrNull(1)
            script == null || when {
                script.equals("Hant", true) -> hant
                script.equals("Hans", true) -> locale.language == "zh" && !hant
                else -> true
            }
        }
    }

    val sorted = entries.sortedWith(
        compareBy<SystemFontEntry>({ if (it.isDefaultSans) 0 else 1 }, { if (langMatches(it.lang)) 0 else 1 })
    )

    val wanted = HashSet<String>()
    val libassWanted = HashSet<String>()
    val result = ArrayList<SystemFallbackFont>()
    val seen = HashSet<String>()
    for (e in sorted) {
        if (!seen.add(e.src.name + "#" + e.ttcIndex)) continue
        val linkName = SYS_LINK_PREFIX + e.src.name
        val link = File(fontsDir, linkName)
        if (!link.exists()) {
            try {
                link.delete()
                android.system.Os.symlink(e.src.absolutePath, link.absolutePath)
            } catch (_: Throwable) { continue }
        }
        wanted.add(linkName)
        if (e.isDefaultSans || langMatches(e.lang) || linkName in onDemandLinked) {
            // Always visible to libass itself (small set), independent of fontconfig.
            val direct = File(libassDir, linkName)
            if (!direct.exists()) {
                try {
                    direct.delete()
                    android.system.Os.symlink(e.src.absolutePath, direct.absolutePath)
                } catch (_: Throwable) {}
            }
            libassWanted.add(linkName)
        }
        val names = readFaceNames(link, e.ttcIndex) ?: continue
        val family = (names.first ?: names.second)?.takeIf { it.isNotBlank() } ?: continue
        if (family.any { it == '{' || it == '}' || it == '\\' || it == ',' }) continue
        result.add(SystemFallbackFont(link, e.ttcIndex, family, names.second, e.isDefaultSans, e.lang))
    }

    // Remove links from an older font set (e.g. after a system update) so libass never scans stale entries.
    fontsDir.listFiles()?.forEach { f ->
        if (f.name.startsWith(SYS_LINK_PREFIX) && f.name !in wanted) {
            try { f.delete() } catch (_: Throwable) {}
        }
    }
    // Links of earlier builds (all system fonts) and of an older font set must not stay in the libass folder.
    libassDir.listFiles()?.forEach { f ->
        if (f.name.startsWith(SYS_LINK_PREFIX) && !f.name.startsWith(DL_PREFIX) && f.name !in libassWanted) {
            try { f.delete() } catch (_: Throwable) {}
        }
    }
    return result
}

/** Fallback font families of /system/etc/fonts.xml: the regular face of each family, deduplicated. */
internal fun SubtitleFontManager.parseSystemFontsXml(): List<SystemFontEntry> {
    val xml = listOf("/system/etc/fonts.xml", "/system/etc/font_fallback.xml")
        .map { File(it) }.firstOrNull { it.isFile && it.canRead() } ?: return emptyList()
    fun resolve(name: String): File? {
        for (d in SYSTEM_FONT_DIRS) {
            val f = File(d, name)
            if (f.isFile) return f
        }
        return null
    }
    val out = ArrayList<SystemFontEntry>()
    try {
        java.io.FileInputStream(xml).use { input ->
            val parser = android.util.Xml.newPullParser()
            parser.setInput(input, null)
            class Face(val file: String, val weight: Int, val index: Int)
            var famName: String? = null
            var famLang: String? = null
            var faces = ArrayList<Face>()
            var inFont = false
            var weight = 400
            var normal = true
            var index = 0
            val text = StringBuilder()
            var ev = parser.eventType
            while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    org.xmlpull.v1.XmlPullParser.START_TAG -> when (parser.name) {
                        "family" -> {
                            famName = parser.getAttributeValue(null, "name")
                            famLang = parser.getAttributeValue(null, "lang")
                            faces = ArrayList()
                        }
                        "font" -> {
                            inFont = true
                            text.setLength(0)
                            weight = parser.getAttributeValue(null, "weight")?.toIntOrNull() ?: 400
                            normal = !"italic".equals(parser.getAttributeValue(null, "style"), true)
                            index = parser.getAttributeValue(null, "index")?.toIntOrNull() ?: 0
                        }
                    }
                    org.xmlpull.v1.XmlPullParser.TEXT -> if (inFont) text.append(parser.text)
                    org.xmlpull.v1.XmlPullParser.END_TAG -> when (parser.name) {
                        "font" -> if (inFont) {
                            inFont = false
                            val fn = text.toString().trim()
                            val ext = fn.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
                            if (normal && fn.isNotEmpty() && ext in setOf("ttf", "otf", "ttc", "otc")) {
                                faces.add(Face(fn, weight, index))
                            }
                        }
                        "family" -> {
                            val best = faces.minByOrNull { Math.abs(it.weight - 400) }
                            val file = best?.let { resolve(it.file) }
                            if (best != null && file != null) {
                                out.add(SystemFontEntry(file, best.index, famLang, "sans-serif".equals(famName, true)))
                            }
                            famName = null; famLang = null; faces = ArrayList()
                        }
                    }
                }
                ev = parser.next()
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Could not read fonts.xml", t)
    }
    return out
}

/** Last resort when fonts.xml is missing/unreadable: Roboto + every Noto *-Regular in the system font folders. */
internal fun SubtitleFontManager.scanSystemFontDirs(): List<SystemFontEntry> {
    val out = ArrayList<SystemFontEntry>()
    for (d in SYSTEM_FONT_DIRS) {
        val files = try { File(d).listFiles() } catch (_: Throwable) { null } ?: continue
        for (f in files.sortedBy { it.name }) {
            if (!f.isFile) continue
            val n = f.name
            val ext = f.extension.lowercase(java.util.Locale.ROOT)
            if (ext !in setOf("ttf", "otf", "ttc", "otc") || n.contains("italic", true)) continue
            val isRoboto = n.startsWith("Roboto-Regular", true) || n.equals("Roboto[wdth,wght].ttf", true)
            val isNoto = n.startsWith("Noto", true) && (n.contains("-Regular") || n.contains("[wght]") || ext == "ttc" || n.contains("emoji", true))
            val isEmoji = n.contains("emoji", true)
            if (isRoboto || isNoto || isEmoji) out.add(SystemFontEntry(f, 0, null, isRoboto))
        }
    }
    return out
}

/** (family name, full name) of one face; reads only the small 'name' table. */
internal fun SubtitleFontManager.readFaceNames(file: File, ttcIndex: Int): Pair<String?, String?>? {
    return try {
        java.io.RandomAccessFile(file, "r").use { raf ->
            val size = raf.length()
            if (size < 16 || size > Int.MAX_VALUE) return@use null
            val buf = raf.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, size)
                .order(java.nio.ByteOrder.BIG_ENDIAN)
            val limit = buf.limit()
            var base = 0
            if (buf.getInt(0) == 0x74746366) { // 'ttcf'
                val faces = buf.getInt(8)
                val idx = if (ttcIndex in 0 until faces) ttcIndex else 0
                base = buf.getInt(12 + idx * 4)
            }
            val numTables = buf.getShort(base + 4).toInt() and 0xFFFF
            var nameOff = -1
            for (i in 0 until numTables) {
                val rec = base + 12 + i * 16
                if (rec + 16 > limit) break
                if (buf.getInt(rec) == 0x6E616D65) { nameOff = buf.getInt(rec + 8); break } // 'name'
            }
            if (nameOff < 0 || nameOff + 6 > limit) return@use null
            val count = buf.getShort(nameOff + 2).toInt() and 0xFFFF
            val storage = nameOff + (buf.getShort(nameOff + 4).toInt() and 0xFFFF)
            var family: String? = null
            var full: String? = null
            var familyPref = false
            var fullPref = false
            for (i in 0 until count) {
                val nr = nameOff + 6 + i * 12
                if (nr + 12 > limit) break
                val platform = buf.getShort(nr).toInt() and 0xFFFF
                val nameId = buf.getShort(nr + 6).toInt() and 0xFFFF
                if (nameId != 1 && nameId != 4) continue
                val len = buf.getShort(nr + 8).toInt() and 0xFFFF
                val off = storage + (buf.getShort(nr + 10).toInt() and 0xFFFF)
                if (len <= 0 || off + len > limit) continue
                val raw = ByteArray(len)
                for (k in 0 until len) raw[k] = buf.get(off + k)
                val preferred = platform == 0 || platform == 3
                val str = String(
                    raw,
                    if (preferred) java.nio.charset.StandardCharsets.UTF_16BE else java.nio.charset.StandardCharsets.UTF_8
                ).trim()
                if (str.isBlank()) continue
                if (nameId == 1 && (family == null || (preferred && !familyPref))) { family = str; familyPref = preferred }
                if (nameId == 4 && (full == null || (preferred && !fullPref))) { full = str; fullPref = preferred }
            }
            Pair(family, full)
        }
    } catch (_: Throwable) { null }
}

internal fun SubtitleFontManager.coverageOfFace(file: File, ttcIndex: Int): GlyphRanges? {
    return try {
        java.io.RandomAccessFile(file, "r").use { raf ->
            val size = raf.length()
            if (size < 16 || size > Int.MAX_VALUE) return@use null
            val buf = raf.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, size)
                .order(java.nio.ByteOrder.BIG_ENDIAN)
            parseCmapRanges(buf, ttcIndex)
        }
    } catch (_: Throwable) { null }
}

/**
 * First system fallback font (in priority order) that really has a glyph for [cp]. [hint] ("ja" / "ko")
 * prefers the Japanese / Korean face of a CJK font so kanji / hanja look right next to kana / hangul.
 */
internal fun SubtitleFontManager.pickSystemFallback(
    fallbacks: List<SystemFallbackFont>,
    cp: Int,
    hint: String?,
    memo: HashMap<Long, SystemFallbackFont?>
): SystemFallbackFont? {
    val key = (cp.toLong() shl 16) or ((hint?.hashCode()?.toLong() ?: 0L) and 0xFFFFL)
    if (memo.containsKey(key)) return memo[key]
    var found: SystemFallbackFont? = null
    if (!hint.isNullOrBlank()) found = fallbacks.firstOrNull { it.coverage?.covers(cp) == true && it.hasLang(hint) }
    if (found == null) found = fallbacks.firstOrNull { it.coverage?.covers(cp) == true }
    memo[key] = found
    return found
}

internal fun SubtitleFontManager.bundledFallbackFile(context: Context): File = File(getSubFontsDir(context), BUNDLED_FALLBACK_FONT_FILE)

internal fun SubtitleFontManager.bundledFallbackName(file: File): String {
    return try {
        getFullFontName(file.readBytes())?.takeIf { it.isNotBlank() } ?: BUNDLED_FALLBACK_FONT_FAMILY
    } catch (_: Throwable) { BUNDLED_FALLBACK_FONT_FAMILY }
}

/**
 * "Override ASS/SSA Styles" is ON (and Advanced ASS/SSA is not in charge): the user's selected
 * font must be THE font of every style and every inline \\fn of a native ASS/SSA script.
 * libass' own force-style only replaces the style fonts, so the subtitle text is rewritten
 * here instead (see [forceSelectedFontEverywhere]).
 */
