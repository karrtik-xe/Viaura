package com.example.player

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream

object SubtitleFontManager {

    internal const val TAG = "SubtitleFontManager"
    internal const val FONTS_DIR_NAME = "sub_fonts"
    internal const val FONT_REGISTRY_PREF = "viaura_subtitle_font_registry"
    internal const val USER_UPLOADED_FONTS_KEY = "user_uploaded"
    internal const val VIDEO_EXTRACTED_FONTS_KEY = "video_extracted"

    // Multi-script fallback: the phone's OWN system fonts (Roboto + the Noto script fonts listed in
    // /system/etc/fonts.xml). Nothing is bundled in the APK and nothing is downloaded, so subtitles
    // never show "tofu" boxes offline either. Legacy names of the old bundled Go Noto font are kept
    // only to clean up leftovers from earlier builds.
    internal const val BUNDLED_FALLBACK_FONT_FILE = "GoNotoCurrent-Regular.ttf"
    internal const val LEGACY_FALLBACK_FONT_FAMILY = "Go Noto Current-Regular"

    /** Family name of the device's default sans-serif font (filled in once the system fonts are linked). */
    @Volatile internal var systemDefaultFamily: String = "Roboto"
    val BUNDLED_FALLBACK_FONT_FAMILY: String get() = systemDefaultFamily

    // Set of known font names embedded in or attached to the currently playing video (MKV attachments, etc.)
    internal val videoEmbeddedFontNames = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    // Fonts that the CURRENT video / its subtitle really ships (MKV attachments, [Fonts] section of
    // the ASS, fonts next to the video). Unlike videoEmbeddedFontNames this does NOT include every
    // file that merely sits in sub_fonts (user uploads, fonts left over from other videos).
    internal val suppliedFontNames = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    internal fun addFontNameVariants(target: MutableSet<String>, fontName: String) {
        if (fontName.isBlank()) return
        val clean = fontName.trim()
        target.add(clean.lowercase(java.util.Locale.ROOT))
        val withoutExt = clean.substringBeforeLast('.').trim()
        if (withoutExt.isNotBlank()) {
            target.add(withoutExt.lowercase(java.util.Locale.ROOT))
        }
        val normalized = normalizeFontName(clean)
        if (normalized.isNotBlank()) {
            target.add(normalized)
        }
        val normWithoutExt = normalizeFontName(withoutExt)
        if (normWithoutExt.isNotBlank()) {
            target.add(normWithoutExt)
        }
    }

    /** A font shipped by the current video/subtitle (counts as "attached"). */
    fun registerVideoEmbeddedFont(fontName: String) {
        addFontNameVariants(videoEmbeddedFontNames, fontName)
        addFontNameVariants(suppliedFontNames, fontName)
    }

    /** A font that is merely present on disk (not proof that this video ships it). */
    internal fun registerLocalFontName(fontName: String) {
        addFontNameVariants(videoEmbeddedFontNames, fontName)
    }

    /**
     * True only when the current video / subtitle itself supplies this font (attachment, [Fonts]
     * block, font file next to the video). Then the subtitle's own font must be kept as-is.
     */
    fun isSuppliedByCurrentVideo(context: Context, fontName: String): Boolean {
        val target = normalizeFontName(fontName.trim().removePrefix("@"))
        if (target.isBlank() || suppliedFontNames.isEmpty()) return false
        if (target in suppliedFontNames) return true
        val files = getSubFontsDir(context).listFiles() ?: return false
        for (f in files) {
            if (!f.isFile) continue
            val base = f.nameWithoutExtension
            val isSupplied = f.name.lowercase(java.util.Locale.ROOT) in suppliedFontNames ||
                base.lowercase(java.util.Locale.ROOT) in suppliedFontNames ||
                normalizeFontName(f.name) in suppliedFontNames ||
                normalizeFontName(base) in suppliedFontNames
            if (!isSupplied) continue
            if (namesOfFontFile(f).any { normalizeFontName(it) == target }) return true
        }
        return false
    }

    internal fun registerVideoFolderFontNames(videoPath: String) {
        try {
            val parentDir = File(videoPath).parentFile ?: return
            val dirs = mutableListOf(parentDir)
            for (sub in listOf("fonts", "Fonts", "font", "Font", "FONTS")) {
                val f = File(parentDir, sub)
                if (f.isDirectory) dirs.add(f)
            }
            for (dir in dirs) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && file.extension.lowercase(java.util.Locale.ROOT) in FONT_EXTS) {
                        registerVideoEmbeddedFont(file.name)
                    }
                }
            }
        } catch (_: Throwable) {}
    }

    internal fun registerAssScriptFontNames(assContent: String) {
        try {
            var inFonts = false
            for (line in assContent.lineSequence()) {
                val t = line.trim()
                if (t.startsWith("[Fonts]", ignoreCase = true)) { inFonts = true; continue }
                if (inFonts && t.startsWith("[")) break
                if (inFonts && t.startsWith("fontname:", ignoreCase = true)) {
                    registerVideoEmbeddedFont(t.substringAfter(":").trim())
                }
            }
        } catch (_: Throwable) {}
    }

    fun clearVideoEmbeddedFonts() {
        videoEmbeddedFontNames.clear()
        suppliedFontNames.clear()
    }

    internal fun normalizeFontName(name: String): String {
        return name.lowercase(java.util.Locale.ROOT).replace(Regex("[\\s_\\-]+"), "")
    }

    @Volatile internal var legacyCacheMigrated = false
    @Volatile internal var customTreeSynced = false

    fun getSubFontsDir(context: Context): File {
        // Store subtitle fonts in persistent filesDir instead of cacheDir so app updates or
        // Android cache cleanups never wipe user-imported fonts.
        val dir = File(context.filesDir, FONTS_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        if (!legacyCacheMigrated) {
            legacyCacheMigrated = true
            try {
                val legacyDir = File(context.cacheDir, FONTS_DIR_NAME)
                if (legacyDir.exists() && legacyDir.isDirectory) {
                    legacyDir.listFiles()?.forEach { file ->
                        if (file.isFile && file.length() > 0L) {
                            val target = File(dir, file.name)
                            if (!target.exists() || target.length() == 0L) {
                                file.copyTo(target, overwrite = true)
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to migrate legacy cache fonts", t)
            }
        }
        return dir
    }

    /** Re-imports fonts from the user's saved SAF font folder once per session if configured. */
    fun syncCustomFontTreeIfNeeded(context: Context) {
        if (customTreeSynced) return
        customTreeSynced = true
        try {
            val uriStr = com.example.ui.state.PlayerSettings.load(context).subtitleFontDirectoryUri
            if (uriStr.isNotBlank()) {
                importFontsFromTree(context, android.net.Uri.parse(uriStr))
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to auto-sync custom font directory", t)
        }
    }

    internal fun fontRegistryPrefs(context: Context): android.content.SharedPreferences =
        context.getSharedPreferences(FONT_REGISTRY_PREF, Context.MODE_PRIVATE)

    internal fun registrySet(context: Context, key: String): MutableSet<String> =
        fontRegistryPrefs(context).getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()

    internal fun updateRegistry(context: Context, key: String, values: Set<String>) {
        fontRegistryPrefs(context).edit().putStringSet(key, values).apply()
    }

    internal fun markUserUploadedFont(context: Context, fileName: String) {
        if (fileName.isBlank()) return
        val user = registrySet(context, USER_UPLOADED_FONTS_KEY)
        user.add(fileName)
        updateRegistry(context, USER_UPLOADED_FONTS_KEY, user)
        val video = registrySet(context, VIDEO_EXTRACTED_FONTS_KEY)
        if (video.remove(fileName)) updateRegistry(context, VIDEO_EXTRACTED_FONTS_KEY, video)
    }

    internal fun markVideoExtractedFont(context: Context, fileName: String) {
        if (fileName.isBlank()) return
        val user = registrySet(context, USER_UPLOADED_FONTS_KEY)
        if (fileName in user) return
        val video = registrySet(context, VIDEO_EXTRACTED_FONTS_KEY)
        video.add(fileName)
        updateRegistry(context, VIDEO_EXTRACTED_FONTS_KEY, video)
    }

    internal fun unmarkFont(context: Context, fileName: String) {
        val user = registrySet(context, USER_UPLOADED_FONTS_KEY)
        val video = registrySet(context, VIDEO_EXTRACTED_FONTS_KEY)
        val userChanged = user.remove(fileName)
        val videoChanged = video.remove(fileName)
        if (userChanged) updateRegistry(context, USER_UPLOADED_FONTS_KEY, user)
        if (videoChanged) updateRegistry(context, VIDEO_EXTRACTED_FONTS_KEY, video)
    }

    fun isUserUploadedFont(context: Context, file: File): Boolean =
        file.name in registrySet(context, USER_UPLOADED_FONTS_KEY)

    fun isVideoExtractedFont(context: Context, file: File): Boolean =
        file.name in registrySet(context, VIDEO_EXTRACTED_FONTS_KEY)

    internal var assetsFontsSynced = false
    internal var legacyGeneratedFontsCleaned = false
    internal val processedVideoFontPaths = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Synchronously prepares base fallback fonts directory.
     * Note: Does NOT auto-load asset or device fonts on app start.
     */
    fun initializeFontEnvironment(context: Context): File {
        val fontsDir = getSubFontsDir(context)
        try {
            // The subtitle fallback font is a build-time asset (GoNotoCurrent-Regular.ttf).
            // Make it available before the first subtitle is selected.
            if (!assetsFontsSynced) {
                copyAssetFonts(context, fontsDir)
                removeStaleBundledFont(context, fontsDir)
                assetsFontsSynced = true
            }
            syncCustomFontTreeIfNeeded(context)
            prepareSystemFallbackFonts(context, fontsDir)
            ensureDefaultFontAliases(fontsDir)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to initialize subtitle fallback fonts", t)
        }
        return fontsDir
    }

    /**
     * Synchronizes and populates the MPV/libass fonts directory from:
     * 1. System fonts (/system/fonts, etc.) & creates fallback aliases (default.ttf, Arial.ttf, sans-serif.ttf)
     * 2. App Assets (assets/fonts and assets/)
     * 3. Video file folder & subfolders (fonts/, Fonts/)
     * 4. Embedded ASS script [Fonts] attachments
     * 5. Custom font files picked by user
     */
    fun syncFonts(
        context: Context,
        videoPath: String? = null,
        assContent: String? = null,
        customFontFiles: List<File> = emptyList()
    ): File {
        val fontsDir = getSubFontsDir(context)

        // 1. Asset fallback font. It must always be available to libass, even before
        // a video supplies any font attachments.
        try {
            if (!assetsFontsSynced) {
                copyAssetFonts(context, fontsDir)
                removeStaleBundledFont(context, fontsDir)
                assetsFontsSynced = true
            }
            syncCustomFontTreeIfNeeded(context)
            prepareSystemFallbackFonts(context, fontsDir)
            ensureDefaultFontAliases(fontsDir)
        } catch (t: Throwable) {
            Log.e(TAG, "Error in synchronous font setup", t)
        }

        // 2. Synchronously extract & sync fonts for immediate ASS/SSA rendering
        try {
            if (!legacyGeneratedFontsCleaned) {
                cleanupLegacyGeneratedFonts(fontsDir)
                legacyGeneratedFontsCleaned = true
            }

            // Extract Embedded ASS Script Fonts if ASS script contains [Fonts] section
            if (!assContent.isNullOrBlank() && assContent.contains("[Fonts]", ignoreCase = true)) {
                extractEmbeddedAssFonts(assContent, fontsDir, context)
            }

            if (!assContent.isNullOrBlank() && assContent.contains("[Fonts]", ignoreCase = true)) {
                registerAssScriptFontNames(assContent)
            }
            if (!videoPath.isNullOrBlank()) {
                registerVideoFolderFontNames(videoPath)
                val shouldProcessPath = processedVideoFontPaths.add(videoPath)
                if (shouldProcessPath) {
                    // Copy Video / Subtitle Folder Fonts if any
                    copyVideoFolderFonts(videoPath, fontsDir)

                    // Extract Embedded MKV Video Fonts & attachments if playing MKV container
                    extractEmbeddedMkvFonts(videoPath, fontsDir, context)

                    // Embedded ASS/SSA tracks are rendered by libass itself: find the fonts they
                    // use and fetch the missing ones from Google Fonts (background, never blocks).
                    try { GoogleFontsManager.ensureForMkv(context, videoPath, fontsDir) } catch (_: Throwable) {}
                }
            }

            // Copy Custom Picked Font Files
            for (file in customFontFiles) {
                if (file.exists() && file.length() > 0) {
                    try {
                        file.copyTo(File(fontsDir, file.name), overwrite = true)
                        registerLocalFontName(file.name)
                        registerLocalFontName(file.nameWithoutExtension)
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to copy custom font: ${file.name}", e)
                    }
                }
            }

            // Google Fonts: fonts this ASS/SSA script uses that nobody provides are installed from
            // the offline cache right now and downloaded in the background when online.
            if (!assContent.isNullOrBlank() &&
                (assContent.contains("[V4+ Styles]", ignoreCase = true) ||
                    assContent.contains("[V4 Styles]", ignoreCase = true))
            ) {
                // Phone fonts first (accurate: the very same font), Google Fonts only for what is missing.
                try { linkRequestedPhoneFonts(context, assContent) } catch (_: Throwable) {}
                try { GoogleFontsManager.ensureForScript(context, assContent, fontsDir) } catch (_: Throwable) {}
            }

            // Register all font files present in fontsDir so style detection knows they are available
            fontsDir.listFiles()?.forEach { fontFile ->
                if (fontFile.isFile && !fontFile.name.startsWith(SYS_LINK_PREFIX)) {
                    registerLocalFontName(fontFile.name)
                    registerLocalFontName(fontFile.nameWithoutExtension)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error in synchronous syncFonts", t)
        }

        return fontsDir
    }

    /**
     * Ensures fallback aliases (default.ttf, sans-serif.ttf, Arial.ttf, Roboto.ttf) exist in sub_fonts.
     * This prevents libass from dropping text glyphs when an unknown font is requested.
     */
    internal fun ensureDefaultFontAliases(destDir: File) {
        // No duplicate alias files: the single GoNoto fallback is enough.
    }

    // ---------------------------------------------------------------------------------------
    // User-selected subtitle font + per-glyph fallback to the bundled Go Noto font
    // ---------------------------------------------------------------------------------------

    /** Render name (as libass should see it) of the font the user selected, or null for none. */
    @Volatile
    var selectedFontRenderName: String? = null
        private set

    @Volatile internal var selectedFontFileCache: File? = null
    @Volatile internal var selectedFontFileCacheName: String? = null

    /** Remembers the user's selected font. Cheap; the file itself is resolved lazily. */
    fun setSelectedFont(renderName: String?) {
        val clean = renderName?.trim()?.takeIf {
            it.isNotBlank() && !it.equals(BUNDLED_FALLBACK_FONT_FAMILY, ignoreCase = true)
        }
        if (clean == selectedFontRenderName) return
        selectedFontRenderName = clean
        selectedFontFileCache = null
        selectedFontFileCacheName = null
    }

    internal val fontNamesCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    internal fun namesOfFontFile(file: File): List<String> {
        val key = file.absolutePath + "|" + file.length() + "|" + file.lastModified()
        return fontNamesCache.getOrPut(key) {
            val names = mutableListOf(file.name, file.nameWithoutExtension)
            names.addAll(extractFontNamesFromTtfFile(file))
            names
        }
    }

    internal val FONT_EXTS = setOf("ttf", "otf", "ttc", "woff", "woff2")

    /** Finds a font file inside sub_fonts by file name, or by a name declared inside the font. */
    fun findFontFile(context: Context, fontName: String): File? {
        val clean = fontName.trim().removePrefix("@")
        if (clean.isBlank()) return null
        val norm = normalizeFontName(clean)
        val files = getSubFontsDir(context).listFiles()
            ?.filter {
                it.isFile && !it.name.startsWith(SYS_LINK_PREFIX) &&
                    it.extension.lowercase(java.util.Locale.ROOT) in FONT_EXTS
            }
            ?: return null
        // 1) The font's own Full Font Name (nameID 4) / file name is unique per file. Family names
        //    (nameID 1) and PostScript names are NOT: custom font packs often give every file the
        //    same family (e.g. "XE Fonts"), so they must never win over a full-name match.
        files.firstOrNull { f -> uniqueNamesOfFontFile(f).any { it.equals(clean, ignoreCase = true) } }?.let { return it }
        files.firstOrNull { f -> uniqueNamesOfFontFile(f).any { normalizeFontName(it) == norm } }?.let { return it }
        // 2) Fallback: any declared name (family / PostScript) - only reached when nothing unique matched.
        files.firstOrNull { f -> namesOfFontFile(f).any { it.equals(clean, ignoreCase = true) } }?.let { return it }
        return files.firstOrNull { f -> namesOfFontFile(f).any { normalizeFontName(it) == norm } }
    }

    internal val uniqueNamesCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /** File name + Full Font Name (nameID 4): the identifiers that are unique per font file. */
    internal fun uniqueNamesOfFontFile(file: File): List<String> {
        val key = file.absolutePath + "|" + file.length() + "|" + file.lastModified()
        return uniqueNamesCache.getOrPut(key) {
            val names = mutableListOf(file.name, file.nameWithoutExtension)
            try {
                if (file.exists() && file.isFile && file.length() in 100..(30L * 1024 * 1024)) {
                    getFullFontName(file.readBytes())?.takeIf { it.isNotBlank() }?.let { names.add(it) }
                }
            } catch (_: Throwable) {}
            names
        }
    }

    fun getSelectedFontFile(context: Context): File? {
        val name = selectedFontRenderName ?: return null
        if (selectedFontFileCacheName == name && selectedFontFileCache?.exists() == true) return selectedFontFileCache
        val file = findFontFile(context, name)
        selectedFontFileCache = file
        selectedFontFileCacheName = name
        return file
    }

    /** Sorted, merged code point ranges (start[i]..end[i]) a font has glyphs for. */
    internal class GlyphRanges(val starts: IntArray, val ends: IntArray) {
        fun covers(cp: Int): Boolean {
            var lo = 0
            var hi = starts.size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                when {
                    cp < starts[mid] -> hi = mid - 1
                    cp > ends[mid] -> lo = mid + 1
                    else -> return true
                }
            }
            return false
        }
    }

    internal val CONSERVATIVE_LATIN_COVERAGE = GlyphRanges(intArrayOf(0x20, 0x2000), intArrayOf(0x24F, 0x206F))

    internal val coverageCache = java.util.concurrent.ConcurrentHashMap<String, GlyphRanges>()
    internal val coverageMissing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()


    internal const val SYS_LINK_PREFIX = "sys_"

    /** Prefix of Noto fonts downloaded on demand (real files in sub_fonts; never listed as user fonts). */
    internal const val DL_PREFIX = "sys_dl_"

    /** Folder (next to sub_fonts, never scanned by libass) that holds the links to the phone's own fonts. */
    internal const val SYS_LINK_DIR_NAME = "sub_fonts_sys"

    internal class SystemFallbackFont(
        val link: File,
        val ttcIndex: Int,
        val name: String,
        val fullName: String?,
        val isDefaultSans: Boolean,
        val lang: String? = null
    ) {
        /** True when this font's fonts.xml language list names [code] (e.g. "ja", "ko"). */
        fun hasLang(code: String): Boolean = lang?.split(',', ' ')
            ?.any { it.isNotBlank() && it.trim().split('-', '_')[0].equals(code, ignoreCase = true) } == true

        val coverage: GlyphRanges? by lazy(LazyThreadSafetyMode.PUBLICATION) { coverageOfFace(link, ttcIndex) }
    }

    internal class SystemFontEntry(val src: File, val ttcIndex: Int, val lang: String?, val isDefaultSans: Boolean)

    @Volatile internal var systemFallbacks: List<SystemFallbackFont> = emptyList()
    @Volatile internal var systemFallbackKey: String? = null
    internal val systemFallbackLock = Any()

    internal val SYSTEM_FONT_DIRS = listOf(
        "/system/fonts",
        "/product/fonts",
        "/system_ext/fonts",
        "/vendor/fonts",
        "/system/font",
        "/data/fonts/files",
        "/apex/com.android.i18n/etc/fonts",
        "/apex/com.android.runtime/fonts"
    )

    /** The old build bundled GoNotoCurrent-Regular.ttf (15 MB); drop its cached copy when it is no longer shipped. */

        internal val onDemandLinked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    @Volatile internal var allFacesCache: List<SystemFallbackFont>? = null
    @Volatile internal var downloadedFacesCache: List<SystemFallbackFont>? = null
    internal val downloadsInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    internal val downloadFailedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()


        internal val allFacesScanStarted = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile var forceSelectedFontOnAss: Boolean = false
    @Volatile var preservePerStyleFontsOnAss: Boolean = false

    data class FontScriptCheckResult(
        val compatible: Boolean,
        val missingCount: Int,
        val sampleTotal: Int,
        val reason: String? = null
    )

    fun collectStyleSampleCodePoints(assContent: String, styleName: String): IntArray =
        collectStyleSampleCodePointsImpl(assContent, styleName)

    fun checkFontSupportsCodePoints(context: Context, fontName: String, codePoints: IntArray): FontScriptCheckResult =
        checkFontSupportsCodePointsImpl(context, fontName, codePoints)

    fun checkFontSupportsAssStyle(context: Context, assContent: String, styleName: String, fontName: String): FontScriptCheckResult =
        checkFontSupportsCodePointsImpl(context, fontName, collectStyleSampleCodePointsImpl(assContent, styleName))

    fun sanitizeAdvancedAssOverrides(context: Context, assContent: String, overrides: AssSubtitleOverrides): AssSubtitleOverrides =
        sanitizeAdvancedAssOverridesImpl(context, assContent, overrides)

    /**
     * Removes the inline font overrides that [applyGlyphFallback] injected earlier
     * (`{\\fnGo Noto Current-Regular}` ... `{\\fn}`). Without this a later font change keeps drawing
     * those characters (e.g. Hindi) with the old fallback font, even if the new font has them.
     */

    fun linkFontsForEmbeddedText(context: Context, text: String): Boolean =
        linkFontsForEmbeddedTextImpl(context, text)

    fun stripGlyphFallback(context: Context, assContent: String): String =
        stripGlyphFallbackImpl(context, assContent)

    fun forceSelectedFontEverywhere(assContent: String, fontName: String): String =
        forceSelectedFontEverywhereImpl(assContent, fontName)

    fun applyGlyphFallback(context: Context, assContent: String): String =
        applyGlyphFallbackImpl(context, assContent)

    fun sanitizeAssForFallback(context: Context, assContent: String): String =
        sanitizeAssForFallbackImpl(context, assContent)

    fun replaceMissingFontsKeepingLayout(context: Context, assContent: String): String? =
        replaceMissingFontsKeepingLayoutImpl(context, assContent)

    fun extractEmbeddedAssFonts(assContent: String, destDir: File, context: Context? = null) =
        extractEmbeddedAssFontsImpl(assContent, destDir, context)

    fun extractEmbeddedMkvFonts(videoPath: String, destDir: File, context: Context? = null) =
        extractEmbeddedMkvFontsImpl(videoPath, destDir, context)

    fun extractFontNamesFromTtfBytes(bytes: ByteArray): List<String> =
        extractFontNamesFromTtfBytesImpl(bytes)

    fun extractFontNamesFromTtfFile(file: File): List<String> =
        extractFontNamesFromTtfFileImpl(file)

    fun importFontFromUri(context: Context, uri: android.net.Uri): String? {
        return try {
            val contentResolver = context.contentResolver
            var fileName = "custom_font_${System.currentTimeMillis()}.ttf"
            try {
                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIdx != -1 && cursor.moveToFirst()) {
                        val name = cursor.getString(nameIdx)
                        if (!name.isNullOrBlank()) fileName = name
                    }
                }
            } catch (_: Throwable) {}

            val destDir = getSubFontsDir(context)
            val destFile = File(destDir, fileName)
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (destFile.exists() && destFile.length() > 0) {
                markUserUploadedFont(context, fileName)
                Log.d(TAG, "Successfully imported font: $fileName (${destFile.length()} bytes)")
                fileName
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import font from URI: $uri", e)
            null
        }
    }

    /**
     * Returns only user-uploaded fonts. The bundled fallback and generated system aliases
     * are intentionally not shown as removable custom fonts.
     */
    fun importFontsFromTree(context: Context, treeUri: android.net.Uri): Int {
        var imported = 0
        try {
            val resolver = context.contentResolver
            val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                android.provider.DocumentsContract.getTreeDocumentId(treeUri)
            )
            val projection = arrayOf(
                android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIndex = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE)
                val fontsDir = getSubFontsDir(context)
                while (cursor.moveToNext()) {
                    val id = if (idIndex >= 0) cursor.getString(idIndex) else null
                    val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
                    val mime = if (mimeIndex >= 0) cursor.getString(mimeIndex) else null
                    if (id.isNullOrBlank() || name.isNullOrBlank()) continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext !in setOf("ttf", "otf", "ttc", "woff", "woff2")) continue
                    val docUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    resolver.openInputStream(docUri)?.use { input ->
                        File(fontsDir, name).outputStream().use { output -> input.copyTo(output) }
                    }
                    if (File(fontsDir, name).length() > 0L) {
                        markUserUploadedFont(context, name)
                        imported++
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to import fonts from selected directory", t)
        }
        return imported
    }

    /**
     * Extracts NameID 4 (Full Font Name) from TTF/OTF metadata, which contains
     * the original exact font name (e.g., "Arial Bold", "Bleach 111 Font Regular").
     */
    fun getFullFontName(bytes: ByteArray): String? {
        try {
            if (bytes.size < 12) return null
            val buffer = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.BIG_ENDIAN)
            val numTables = buffer.getShort(4).toInt() and 0xFFFF
            if (numTables <= 0 || numTables > 200) return null

            var nameTableOffset = -1
            var nameTableLength = -1
            for (i in 0 until numTables) {
                val recordPos = 12 + i * 16
                if (recordPos + 16 > bytes.size) break
                val tag = buffer.getInt(recordPos)
                if (tag == 0x6E616D65) { // 'name'
                    nameTableOffset = buffer.getInt(recordPos + 8)
                    nameTableLength = buffer.getInt(recordPos + 12)
                    break
                }
            }
            if (nameTableOffset !in 0 until bytes.size || nameTableLength <= 6 ||
                nameTableOffset + nameTableLength > bytes.size
            ) return null

            val count = buffer.getShort(nameTableOffset + 2).toInt() and 0xFFFF
            val stringOffset = buffer.getShort(nameTableOffset + 4).toInt() and 0xFFFF
            val storageOffset = nameTableOffset + stringOffset

            val byNameId = mutableMapOf<Int, String>()
            for (i in 0 until count) {
                val nrPos = nameTableOffset + 6 + i * 12
                if (nrPos + 12 > bytes.size) break
                val platformId = buffer.getShort(nrPos).toInt() and 0xFFFF
                val encodingId = buffer.getShort(nrPos + 2).toInt() and 0xFFFF
                val nameId = buffer.getShort(nrPos + 6).toInt() and 0xFFFF
                val length = buffer.getShort(nrPos + 8).toInt() and 0xFFFF
                val strOffset = buffer.getShort(nrPos + 10).toInt() and 0xFFFF
                if (nameId != 4 && nameId != 1 && nameId != 6) continue
                val actualPos = storageOffset + strOffset
                if (actualPos + length > bytes.size || length <= 0) continue
                val str = if (platformId == 0 || platformId == 3 || (platformId == 2 && encodingId == 1)) {
                    String(bytes, actualPos, length, java.nio.charset.StandardCharsets.UTF_16BE)
                } else {
                    String(bytes, actualPos, length, java.nio.charset.StandardCharsets.UTF_8)
                }.replace(Regex("[\\u0000-\\u001F\\u007F]+"), " ").replace(Regex("\\s+"), " ").trim()
                if (str.isBlank()) continue
                val isPreferredPlatform = platformId == 0 || platformId == 3
                val existing = byNameId[nameId]
                if (existing == null || isPreferredPlatform) {
                    byNameId[nameId] = str
                }
            }
            return byNameId[4] ?: byNameId[1] ?: byNameId[6]
        } catch (_: Throwable) {
            return null
        }
    }

    /**
     * Returns the original font name: prefers metadata Full Font Name (NameID 4),
     * then original filename without extension.
     */
    fun getOriginalFontName(file: File): String {
        try {
            if (file.exists() && file.isFile && file.length() in 100..(30 * 1024 * 1024)) {
                val full = getFullFontName(file.readBytes())
                if (!full.isNullOrBlank()) return full
            }
        } catch (_: Throwable) {}
        return file.nameWithoutExtension
    }

    fun getInstalledFonts(context: Context, includeVideoExtracted: Boolean = true): List<File> {
        val destDir = getSubFontsDir(context)
        val fontExtensions = setOf("ttf", "otf", "ttc", "woff", "woff2")
        val bundled = BUNDLED_FALLBACK_FONT_FILE.lowercase()
        val generatedAliases = setOf(
            "default.ttf", "sans-serif.ttf", "sans.ttf", "arial.ttf",
            "arial-regular.ttf", "roboto.ttf", "roboto-regular.ttf"
        )
        return destDir.listFiles()?.filter { file ->
            val lower = file.name.lowercase()
            val baseName = file.nameWithoutExtension.lowercase(java.util.Locale.ROOT)
            val isFont = file.isFile && file.extension.lowercase() in fontExtensions &&
                !file.name.startsWith(SYS_LINK_PREFIX) && lower != bundled && lower !in generatedAliases &&
                baseName !in NON_SUBTITLE_ASSET_FONT_BASENAMES
            if (!isFont) return@filter false
            if (includeVideoExtracted) true else isUserUploadedFont(context, file)
        }?.sortedBy { it.name.lowercase() } ?: emptyList()
    }

    /**
     * Returns the exact font name that libass should receive for a selected file.
     * libass/fontconfig supports matching ASS font references against the font's
     * Full Font Name, which is important when several uploaded files intentionally
     * share the same internal family name. Passing only the family collapses those
     * files into whichever face fontconfig happens to select.
     */
    fun getRenderFontName(file: File): String = getOriginalFontName(file)

    /**
     * Deletes a custom font from the fonts directory.
     */
    fun deleteCustomFont(context: Context, fileName: String): Boolean {
        val destDir = getSubFontsDir(context)
        val file = File(destDir, fileName)
        if (!file.exists() || !isUserUploadedFont(context, file)) return false
        val deleted = file.delete()
        if (deleted) unmarkFont(context, fileName)
        return deleted
    }

    /**
     * Deletes all custom imported fonts from the fonts directory.
     */
    fun deleteAllCustomFonts(context: Context): Int {
        val fonts = getInstalledFonts(context, includeVideoExtracted = false)
        var deletedCount = 0
        for (font in fonts) {
            try {
                if (font.exists() && font.delete()) {
                    unmarkFont(context, font.name)
                    deletedCount++
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete font: ${font.name}", e)
            }
        }
        return deletedCount
    }

    // The app's OWN UI/branding font (res/font/viaura.otf, used by ViauraTypography.kt
    // for on-screen text) must never end up in the subtitle font picker. It used to be swept
    // in here along with everything else under assets/fonts/, so it silently appeared in
    // "Settings → Subtitles → Fonts" and in the in-player font list as if the user had
    // uploaded it themselves — with no way to tell it apart from a real custom subtitle font.
    internal val NON_SUBTITLE_ASSET_FONT_BASENAMES = setOf("viaura")

    internal fun copyAssetFonts(context: Context, destDir: File) {
        val assetManager = context.assets
        val fontExtensions = setOf("ttf", "otf", "ttc", "woff", "woff2")

        fun scanAssetPath(path: String) {
            try {
                val list = assetManager.list(path) ?: return
                for (item in list) {
                    val subPath = if (path.isEmpty()) item else "$path/$item"
                    val ext = item.substringAfterLast('.', "").lowercase()
                    if (ext in fontExtensions) {
                        val baseName = item.substringBeforeLast('.').lowercase(java.util.Locale.ROOT)
                        if (baseName in NON_SUBTITLE_ASSET_FONT_BASENAMES) continue
                        val destFile = File(destDir, item)
                        if (!destFile.exists() || destFile.length() == 0L) {
                            assetManager.open(subPath).use { input ->
                                FileOutputStream(destFile).use { output ->
                                    input.copyTo(output)
                                }
                            }
                        }
                    } else if (!item.contains('.')) {
                        scanAssetPath(subPath)
                    }
                }
            } catch (_: Exception) {}
        }

        scanAssetPath("fonts")
        scanAssetPath("")
    }

    internal fun copyVideoFolderFonts(videoPath: String, destDir: File) {
        try {
            val videoFile = File(videoPath)
            val parentDir = videoFile.parentFile ?: return
            if (!parentDir.exists() || !parentDir.isDirectory) return

            val fontExtensions = setOf("ttf", "otf", "ttc", "woff", "woff2")
            val candidateDirs = mutableListOf(parentDir)

            val subFolders = listOf("fonts", "Fonts", "font", "Font", "FONTS")
            for (sub in subFolders) {
                val f = File(parentDir, sub)
                if (f.exists() && f.isDirectory) {
                    candidateDirs.add(f)
                }
            }

            for (dir in candidateDirs) {
                val files = dir.listFiles() ?: continue
                for (file in files) {
                    if (file.isFile) {
                        val ext = file.extension.lowercase()
                        if (ext in fontExtensions) {
                            val dest = File(destDir, file.name)
                            if (!dest.exists() || dest.length() != file.length()) {
                                file.copyTo(dest, overwrite = true)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error copying video folder fonts", e)
        }
    }

    fun isFontAvailable(context: Context, fontName: String): Boolean {
        if (fontName.isBlank() || fontName.equals(BUNDLED_FALLBACK_FONT_FAMILY, ignoreCase = true)) {
            return true
        }

        val cleanName = fontName.trim()
        val lowerName = cleanName.lowercase(java.util.Locale.ROOT)
        val normalizedTarget = normalizeFontName(cleanName)

        // 1. PRIORITY 1: Check Video's own embedded / attached fonts
        for (embedded in videoEmbeddedFontNames) {
            if (embedded.equals(lowerName, ignoreCase = true) ||
                embedded.equals(normalizedTarget, ignoreCase = true) ||
                normalizeFontName(embedded) == normalizedTarget
            ) {
                return true
            }
        }

        // 2. PRIORITY 2: Check sub_fonts cache directory
        val fontsDir = getSubFontsDir(context)
        val files = fontsDir.listFiles() ?: emptyArray()
        for (file in files) {
            if (file.name.startsWith(SYS_LINK_PREFIX)) continue // system links: covered by step 3 below
            val nameWithoutExt = file.nameWithoutExtension
            if (nameWithoutExt.equals(cleanName, ignoreCase = true) ||
                file.name.equals(cleanName, ignoreCase = true) ||
                normalizeFontName(nameWithoutExt) == normalizedTarget
            ) {
                return true
            }
            // Also check font family names extracted from TTF/OTF name table
            val parsedNames = extractFontNamesFromTtfFile(file)
            for (parsed in parsedNames) {
                if (parsed.equals(cleanName, ignoreCase = true) || normalizeFontName(parsed) == normalizedTarget) {
                    return true
                }
            }
        }

        // 3. PRIORITY 3: Check system font directories directly
        val sysDirs = listOf(
            File("/system/fonts"),
            File("/system/font"),
            File("/product/fonts"),
            File("/apex/com.android.runtime/fonts")
        )
        for (sysDir in sysDirs) {
            if (sysDir.exists() && sysDir.isDirectory) {
                val sysFiles = sysDir.listFiles() ?: continue
                for (file in sysFiles) {
                    val nameWithoutExt = file.nameWithoutExtension
                    if (nameWithoutExt.equals(cleanName, ignoreCase = true) ||
                        file.name.equals(cleanName, ignoreCase = true) ||
                        normalizeFontName(nameWithoutExt) == normalizedTarget
                    ) {
                        return true
                    }
                }
            }
        }

        // 3b. The phone's fonts by their real family / full name (the file name often differs, e.g.
        //     "Noto Sans Tamil" lives in NotoSansTamil-VF.ttf), incl. Android's own installed-font list.
        if (findSystemFaceByName(cleanName) != null) return true

        // 4. PRIORITY 4: Not available in video embedded, sub_fonts, or system fonts -> return false
        return false
    }

    /** A font of this phone whose family / full name is [fontName] (case and spacing tolerant), or null. */
    internal fun findSystemFaceByName(fontName: String): SystemFallbackFont? {
        val clean = fontName.trim().removePrefix("@")
        if (clean.isBlank()) return null
        val norm = normalizeFontName(clean)
        fun matches(f: SystemFallbackFont): Boolean =
            f.name.equals(clean, ignoreCase = true) || f.fullName.equals(clean, ignoreCase = true) ||
                normalizeFontName(f.name) == norm || (f.fullName != null && normalizeFontName(f.fullName) == norm)
        systemFallbacks.firstOrNull { matches(it) }?.let { return it }
        return try { scanAllSystemFaces().firstOrNull { matches(it) } } catch (_: Throwable) { null }
    }

    /**
     * ASS/SSA: every font the script names that the video / subtitle folder / imported fonts do not supply is
     * looked up on the phone first (same font = same look) and handed to libass directly. Only what the
     * phone does not have is left for Google Fonts, and only what Google does not have uses the default font.
     */
    internal val linkedScriptKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

    internal fun linkRequestedPhoneFonts(context: Context, assContent: String) {
        // Same script again (subtitle switched back and forth): nothing new to do, no work on the switch path.
        if (!linkedScriptKeys.add(assContent.hashCode().toLong() shl 32 or assContent.length.toLong())) return
        val families = try {
            GoogleFontsManager.collectFontRequests(assContent).map { it.family }.distinct().take(40)
        } catch (_: Throwable) { return }
        for (family in families) {
            try {
                if (isSuppliedByCurrentVideo(context, family)) continue
                if (findFontFile(context, family) != null) continue
                val face = findSystemFaceByName(family) ?: continue
                ensureVisibleToLibass(context, face)
            } catch (_: Throwable) {}
        }
    }

    /**
     * Extracts embedded font attachments (.ttf, .otf, .ttc, etc.) from an MKV video container into destDir
     * and registers all extracted font family names into videoEmbeddedFontNames.
     */

}
