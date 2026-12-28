package com.example.player

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.pgs.PgsParser
import com.example.ui.state.PlayerSettings
import com.example.util.MkvManagerEngine
import com.example.util.MkvTrackType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale

/**
 * Coordinates live libass selective style overrides (Typography, Colors, Border, Shadow, Override ASS/SSA),
 * independent per-track subtitle appearance memory (Primary bottom vs Secondary top), persisted Raw/Advanced
 * subtitle edits, and asynchronous local MKV subtitle track preloading for seek-accurate playback.
 * Feature: Media3 ExoPlayer Engine. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

internal fun isImageSubtitleCodec(codec: String): Boolean {
    val lower = codec.lowercase(Locale.ROOT)
    return lower in setOf(
        "pgs", "sup", "pgs_subtitle", "hdmv_pgs_subtitle", "pgssub",
        "dvb", "dvbsub", "dvb_subtitle", "vobsub", "dvd_subtitle", "dvdsub",
        "xsub", "eia_608", "cea608", "eia_708", "cea708", "arib_caption"
    )
}

internal fun isNativeAssSubtitleTrack(track: PlayerMediaTrack?): Boolean {
    if (track == null) return false
    val ext = track.originalFilename.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (ext.isNotBlank()) return ext == "ass" || ext == "ssa"
    val codec = track.codec.lowercase(Locale.ROOT)
    return codec == "ass" || codec == "ssa"
}

internal fun isNormalSubtitleTrack(track: PlayerMediaTrack?, controller: ViauraPlayerController? = null): Boolean {
    if (track == null) return false
    if (isImageSubtitleCodec(track.codec) || isSupSubtitleFile(track.originalFilename, track.title)) return false
    if (isNativeAssSubtitleTrack(track)) return false
    if (controller?.exoTrackMapping?.get(track.id)?.isAss == true) return false
    return true
}

internal fun mergeNormalSubtitleStyleFields(target: PlayerSettings, normalDefaults: PlayerSettings): PlayerSettings =
    target.copy(
        selectedSubtitleFont = normalDefaults.selectedSubtitleFont,
        subtitleBold = normalDefaults.subtitleBold,
        subtitleItalic = normalDefaults.subtitleItalic,
        subtitleUnderline = normalDefaults.subtitleUnderline,
        subtitleAlignment = normalDefaults.subtitleAlignment,
        subtitleFontSize = normalDefaults.subtitleFontSize,
        subtitleBorderStyle = normalDefaults.subtitleBorderStyle,
        subtitleBorderSize = normalDefaults.subtitleBorderSize,
        subtitleShadowOffset = normalDefaults.subtitleShadowOffset,
        subtitleShadowOffsetX = normalDefaults.subtitleShadowOffsetX,
        subtitleShadowOffsetY = normalDefaults.subtitleShadowOffsetY,
        subtitleShadowBlur = normalDefaults.subtitleShadowBlur,
        subtitleBackgroundPadding = normalDefaults.subtitleBackgroundPadding,
        subtitleBackgroundCornerRadius = normalDefaults.subtitleBackgroundCornerRadius,
        subtitleLetterSpacing = normalDefaults.subtitleLetterSpacing,
        subtitleTextColor = normalDefaults.subtitleTextColor,
        subtitleBorderColor = normalDefaults.subtitleBorderColor,
        subtitleBackgroundColor = normalDefaults.subtitleBackgroundColor,
        subtitleShadowColor = normalDefaults.subtitleShadowColor,
        subtitleScale = normalDefaults.subtitleScale,
        subtitlePosition = normalDefaults.subtitlePosition,
        subtitlePositionDirection = normalDefaults.subtitlePositionDirection,
        scaleSubtitlesByWindow = normalDefaults.scaleSubtitlesByWindow,
        subtitleBlendWithVideo = normalDefaults.subtitleBlendWithVideo
    )

/** Converts Android ARGB (0xAARRGGBB, 255=opaque) to libass 0xRRGGBBTT (0=opaque, 255=transparent). */
internal fun argbToAssColor(argb: Int): Int {
    val alpha = (argb ushr 24) and 0xFF
    val transparency = 255 - alpha
    return ((argb and 0x00FFFFFF) shl 8) or (transparency and 0xFF)
}

internal object TrackSubtitleStyleMemory {
    private const val PREF = "viaura_track_sub_styles"

    private fun videoKey(path: String?, videoId: Long): String {
        val cleanPath = path?.trim().orEmpty()
        return if (cleanPath.isNotEmpty()) cleanPath else "id:$videoId"
    }

    internal fun trackKey(track: PlayerMediaTrack?): String {
        if (track == null) return ""
        return if (track.isExternal) {
            "ext:${track.originalFilename.ifBlank { track.title }.lowercase(Locale.ROOT)}"
        } else {
            "emb:${track.id}:${track.language.lowercase(Locale.ROOT)}:${track.codec.lowercase(Locale.ROOT)}"
        }
    }

    private fun prefKey(videoPath: String?, videoId: Long, track: PlayerMediaTrack): String =
        "${videoKey(videoPath, videoId)}||${trackKey(track)}"

    fun save(context: Context, videoPath: String?, videoId: Long, track: PlayerMediaTrack?, settings: PlayerSettings) {
        if (track == null) return
        val o = JSONObject().apply {
            put("bold", settings.subtitleBold)
            put("italic", settings.subtitleItalic)
            put("underline", settings.subtitleUnderline)
            put("align", settings.subtitleAlignment)
            put("fontSize", settings.subtitleFontSize.toDouble())
            put("borderStyle", settings.subtitleBorderStyle)
            put("borderSize", settings.subtitleBorderSize.toDouble())
            put("shadowOffset", settings.subtitleShadowOffset.toDouble())
            put("shadowX", settings.subtitleShadowOffsetX.toDouble())
            put("shadowY", settings.subtitleShadowOffsetY.toDouble())
            put("shadowBlur", settings.subtitleShadowBlur.toDouble())
            put("bgPad", settings.subtitleBackgroundPadding.toDouble())
            put("spacing", settings.subtitleLetterSpacing.toDouble())
            put("textColor", settings.subtitleTextColor)
            put("borderColor", settings.subtitleBorderColor)
            put("bgColor", settings.subtitleBackgroundColor)
            put("shadowColor", settings.subtitleShadowColor)
            put("scale", settings.subtitleScale.toDouble())
            put("position", settings.subtitlePosition.toDouble())
            put("scaleWindow", settings.scaleSubtitlesByWindow)
            put("blend", settings.subtitleBlendWithVideo)
            put("overrideAss", settings.overrideAssSsaSubtitles)
            put("advancedAss", settings.advancedAssEnabled)
            put("assJson", settings.assStyleOverridesJson)
            put("rawEditor", settings.rawSubtitleEditorEnabled)
            put("font", settings.selectedSubtitleFont)
        }
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString(prefKey(videoPath, videoId, track), o.toString())
            .apply()
    }

    fun load(context: Context, videoPath: String?, videoId: Long, track: PlayerMediaTrack?, baseDefaults: PlayerSettings): PlayerSettings {
        if (track == null) return baseDefaults
        val raw = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(prefKey(videoPath, videoId, track), null)
            ?: return baseDefaults
        return try {
            val o = JSONObject(raw)
            baseDefaults.copy(
                subtitleBold = o.optBoolean("bold", baseDefaults.subtitleBold),
                subtitleItalic = o.optBoolean("italic", baseDefaults.subtitleItalic),
                subtitleUnderline = o.optBoolean("underline", baseDefaults.subtitleUnderline),
                subtitleAlignment = o.optString("align", baseDefaults.subtitleAlignment),
                subtitleFontSize = o.optDouble("fontSize", baseDefaults.subtitleFontSize.toDouble()).toFloat(),
                subtitleBorderStyle = o.optString("borderStyle", baseDefaults.subtitleBorderStyle),
                subtitleBorderSize = o.optDouble("borderSize", baseDefaults.subtitleBorderSize.toDouble()).toFloat(),
                subtitleShadowOffset = o.optDouble("shadowOffset", baseDefaults.subtitleShadowOffset.toDouble()).toFloat(),
                subtitleShadowOffsetX = o.optDouble("shadowX", baseDefaults.subtitleShadowOffsetX.toDouble()).toFloat(),
                subtitleShadowOffsetY = o.optDouble("shadowY", baseDefaults.subtitleShadowOffsetY.toDouble()).toFloat(),
                subtitleShadowBlur = o.optDouble("shadowBlur", baseDefaults.subtitleShadowBlur.toDouble()).toFloat(),
                subtitleBackgroundPadding = o.optDouble("bgPad", baseDefaults.subtitleBackgroundPadding.toDouble()).toFloat(),
                subtitleLetterSpacing = o.optDouble("spacing", baseDefaults.subtitleLetterSpacing.toDouble()).toFloat(),
                subtitleTextColor = o.optLong("textColor", baseDefaults.subtitleTextColor),
                subtitleBorderColor = o.optLong("borderColor", baseDefaults.subtitleBorderColor),
                subtitleBackgroundColor = o.optLong("bgColor", baseDefaults.subtitleBackgroundColor),
                subtitleShadowColor = o.optLong("shadowColor", baseDefaults.subtitleShadowColor),
                subtitleScale = o.optDouble("scale", baseDefaults.subtitleScale.toDouble()).toFloat(),
                subtitlePosition = o.optDouble("position", baseDefaults.subtitlePosition.toDouble()).toFloat(),
                scaleSubtitlesByWindow = o.optBoolean("scaleWindow", baseDefaults.scaleSubtitlesByWindow),
                subtitleBlendWithVideo = o.optBoolean("blend", baseDefaults.subtitleBlendWithVideo),
                overrideAssSsaSubtitles = o.optBoolean("overrideAss", baseDefaults.overrideAssSsaSubtitles),
                advancedAssEnabled = o.optBoolean("advancedAss", baseDefaults.advancedAssEnabled),
                assStyleOverridesJson = o.optString("assJson", baseDefaults.assStyleOverridesJson),
                rawSubtitleEditorEnabled = o.optBoolean("rawEditor", baseDefaults.rawSubtitleEditorEnabled),
                selectedSubtitleFont = o.optString("font", baseDefaults.selectedSubtitleFont)
            )
        } catch (_: Throwable) {
            baseDefaults
        }
    }
}

/**
 * Remembers user-calibrated subtitle and audio sync delays per video + track so reopening a
 * video, restarting the player, or switching between tracks never resets or shifts configured delays.
 */
internal object TrackDelayMemory {
    private const val PREF = "viaura_track_delays"

    private fun videoKey(path: String?, videoId: Long): String {
        val cleanPath = path?.trim().orEmpty()
        return if (cleanPath.isNotEmpty()) cleanPath else "id:$videoId"
    }

    private fun trackKey(track: PlayerMediaTrack?): String {
        if (track == null) return "__default__"
        return if (track.isExternal) {
            "ext:${track.originalFilename.ifBlank { track.title }.lowercase(Locale.ROOT)}"
        } else {
            "emb:${track.id}:${track.language.lowercase(Locale.ROOT)}:${track.codec.lowercase(Locale.ROOT)}"
        }
    }

    private fun prefKey(kind: String, videoPath: String?, videoId: Long, track: PlayerMediaTrack?): String =
        "$kind||${videoKey(videoPath, videoId)}||${trackKey(track)}"

    fun saveAudioDelay(context: Context, videoPath: String?, videoId: Long, track: PlayerMediaTrack?, delayMs: Long) {
        val prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong(prefKey("aud", videoPath, videoId, track), delayMs)
            .apply()
    }

    fun getAudioDelay(context: Context, videoPath: String?, videoId: Long, track: PlayerMediaTrack?): Long? {
        val prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val exactKey = prefKey("aud", videoPath, videoId, track)
        if (prefs.contains(exactKey)) return prefs.getLong(exactKey, 0L)
        if (track != null) {
            val fallbackKey = prefKey("aud", videoPath, videoId, null)
            if (prefs.contains(fallbackKey)) return prefs.getLong(fallbackKey, 0L)
        }
        return null
    }

    fun saveSubtitleDelay(context: Context, videoPath: String?, videoId: Long, track: PlayerMediaTrack?, delayMs: Long) {
        val prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong(prefKey("sub", videoPath, videoId, track), delayMs)
            .apply()
    }

    fun getSubtitleDelay(context: Context, videoPath: String?, videoId: Long, track: PlayerMediaTrack?): Long? {
        val prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val exactKey = prefKey("sub", videoPath, videoId, track)
        if (prefs.contains(exactKey)) return prefs.getLong(exactKey, 0L)
        if (track != null) {
            val fallbackKey = prefKey("sub", videoPath, videoId, null)
            if (prefs.contains(fallbackKey)) return prefs.getLong(fallbackKey, 0L)
        }
        return null
    }
}

private fun buildStyleOverrideValues(
    overrideEnabled: Boolean,
    fontName: String,
    fontSize: Float,
    bold: Boolean,
    italic: Boolean,
    underline: Boolean,
    alignment: String,
    borderStyle: String,
    borderSize: Float,
    shadowOffset: Float,
    backgroundPadding: Float,
    letterSpacing: Float,
    textColorArgb: Int,
    borderColorArgb: Int,
    backgroundColorArgb: Int,
    shadowColorArgb: Int,
    handler: io.github.xe.AssHandler
) {
    val alignInt = when (alignment.lowercase(Locale.ROOT)) {
        "left" -> 1
        "right" -> 3
        else -> 2
    }
    val borderStyleInt: Int
    val outlineSize: Float
    val shadowSize: Float
    val backColorAss: Int
    when (borderStyle.lowercase(Locale.ROOT)) {
        "none" -> {
            borderStyleInt = 1
            outlineSize = 0f
            shadowSize = 0f
            backColorAss = argbToAssColor(shadowColorArgb)
        }
        "opaque_box" -> {
            borderStyleInt = 3
            outlineSize = backgroundPadding.coerceAtLeast(1f)
            shadowSize = 0f
            backColorAss = argbToAssColor(backgroundColorArgb)
        }
        "shadow" -> {
            borderStyleInt = 1
            outlineSize = 0f
            shadowSize = shadowOffset.coerceAtLeast(1.5f)
            backColorAss = argbToAssColor(shadowColorArgb)
        }
        else -> {
            borderStyleInt = 1
            outlineSize = borderSize.coerceAtLeast(0f)
            shadowSize = shadowOffset.coerceAtLeast(0f)
            backColorAss = argbToAssColor(shadowColorArgb)
        }
    }
    handler.setStyleOverride(
        overrideEnabled = overrideEnabled,
        fontName = fontName,
        fontSize = fontSize,
        bold = bold,
        italic = italic,
        underline = underline,
        alignment = alignInt,
        borderStyle = borderStyleInt,
        outline = outlineSize,
        shadow = shadowSize,
        spacing = letterSpacing,
        primaryColorAss = argbToAssColor(textColorArgb),
        outlineColorAss = argbToAssColor(borderColorArgb),
        backColorAss = backColorAss
    )
}

internal fun animateSubtitleViewVisibility(sv: androidx.media3.ui.SubtitleView, show: Boolean) {
    sv.animate().cancel()
    if (show) {
        if (sv.visibility != android.view.View.VISIBLE) {
            sv.alpha = 0f
            sv.visibility = android.view.View.VISIBLE
        }
        if (sv.alpha < 0.99f) {
            sv.animate()
                .alpha(1f)
                .setDuration(170L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .withEndAction { sv.alpha = 1f }
                .start()
        }
    } else {
        if (sv.visibility != android.view.View.VISIBLE || sv.alpha <= 0.01f) {
            sv.alpha = 0f
            sv.visibility = android.view.View.GONE
            sv.setCues(emptyList())
        } else {
            sv.animate()
                .alpha(0f)
                .setDuration(150L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .withEndAction {
                    sv.visibility = android.view.View.GONE
                    sv.setCues(emptyList())
                }
                .start()
        }
    }
}

internal fun ViauraPlayerController.pushAssStyleOverrideNow() {
    val view = engineView ?: return
    val id = selectedPrimarySubId
    val ext = externalSubtitles.firstOrNull { it.id == id }
    val trackObj = _subtitleTracks.value.firstOrNull { it.id == id }
    val isNativeAss = (ext != null && ext.isAss) ||
        exoTrackMapping[id]?.isAss == true ||
        isNativeAssSubtitleTrack(trackObj)
    val isConvertedSrtTrack = !isNativeAss && (
        (ext != null && !ext.isPgs) ||
            (id > 0 && preloadedAssTrackIds.contains(id))
        )

    // For ASS/SSA: normal editor stays inactive & original styles/fonts/scale/pos stay intact
    // unless "Override ASS/SSA Styles" is ON (or Advanced ASS is off when overriding).
    val effectiveOverride = when {
        isConvertedSrtTrack -> true
        isNativeAss -> subtitleOverrideAssSsa && !advancedAssEnabled
        else -> subtitleOverrideAssSsa
    }
    SubtitleFontManager.forceSelectedFontOnAss = isNativeAss && subtitleOverrideAssSsa && !advancedAssEnabled
    SubtitleFontManager.preservePerStyleFontsOnAss = advancedAssEnabled

    val fontName = subtitleFontFamily?.takeIf { it.isNotBlank() }
        ?: SubtitleFontManager.selectedFontRenderName?.takeIf { it.isNotBlank() }
        ?: SubtitleFontManager.BUNDLED_FALLBACK_FONT_FAMILY

    if (isNativeAss && !subtitleOverrideAssSsa) {
        view.primaryAssHandler.setFontScale(1.0f)
        view.primaryAssHandler.setLinePosition(0.0)
    } else {
        view.primaryAssHandler.setFontScale(subtitleScale.toFloat())
        view.primaryAssHandler.setLinePosition((100.0 - subtitlePosition).coerceIn(0.0, 100.0))
    }

    buildStyleOverrideValues(
        overrideEnabled = effectiveOverride,
        fontName = fontName,
        fontSize = subtitleFontSize,
        bold = subtitleBold,
        italic = subtitleItalic,
        underline = subtitleUnderline,
        alignment = subtitleAlignment,
        borderStyle = subtitleBorderStyle,
        borderSize = subtitleBorderSize,
        shadowOffset = subtitleShadowOffset,
        backgroundPadding = subtitleBackgroundPadding,
        letterSpacing = subtitleLetterSpacing,
        textColorArgb = subtitleTextColorArgb,
        borderColorArgb = subtitleBorderColorArgb,
        backgroundColorArgb = subtitleBackgroundColorArgb,
        shadowColorArgb = subtitleShadowColorArgb,
        handler = view.primaryAssHandler
    )
}

internal data class SecondaryAssStyleArgs(
    val overrideEnabled: Boolean,
    val fontName: String,
    val fontScale: Float,
    val fontSize: Float,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val alignment: String,
    val borderStyle: String,
    val borderSize: Float,
    val shadowOffset: Float,
    val backgroundPadding: Float,
    val letterSpacing: Float,
    val textColorArgb: Int,
    val borderColorArgb: Int,
    val backgroundColorArgb: Int,
    val shadowColorArgb: Int
)

internal fun resolveSubtitleRenderFontFamily(
    context: Context,
    rawFontName: String?,
    includeVideoEmbedded: Boolean
): String? {
    val name = rawFontName?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val installed = SubtitleFontManager.getInstalledFonts(
        context,
        includeVideoExtracted = includeVideoEmbedded
    )
    val matchedFile = installed.firstOrNull { it.name.equals(name, ignoreCase = true) }
        ?: installed.firstOrNull { it.nameWithoutExtension.equals(name, ignoreCase = true) }
        ?: installed.firstOrNull { SubtitleFontManager.getOriginalFontName(it).equals(name, ignoreCase = true) }
    return matchedFile?.let { file -> SubtitleFontManager.getRenderFontName(file) } ?: name
}

internal fun ViauraPlayerController.pushSecondaryAssStyleOverrideNow() {
    val view = engineView ?: return
    val args = secondarySubStyleSnapshot ?: return
    view.secondaryAssHandler.setFontScale(args.fontScale)
    view.secondaryAssHandler.setLinePosition(88.0)
    buildStyleOverrideValues(
        overrideEnabled = args.overrideEnabled,
        fontName = args.fontName,
        fontSize = args.fontSize,
        bold = args.bold,
        italic = args.italic,
        underline = args.underline,
        alignment = args.alignment,
        borderStyle = args.borderStyle,
        borderSize = args.borderSize,
        shadowOffset = args.shadowOffset,
        backgroundPadding = args.backgroundPadding,
        letterSpacing = args.letterSpacing,
        textColorArgb = args.textColorArgb,
        borderColorArgb = args.borderColorArgb,
        backgroundColorArgb = args.backgroundColorArgb,
        shadowColorArgb = args.shadowColorArgb,
        handler = view.secondaryAssHandler
    )
}

internal fun ViauraPlayerController.applySecondarySubtitleAppearanceImpl(
    context: Context,
    videoPath: String?,
    videoId: Long,
    secondaryTrack: PlayerMediaTrack?,
    baseDefaults: PlayerSettings
) {
    val view = engineView ?: return
    if (secondaryTrack == null || selectedSecondarySubId <= 0) return
    val s = TrackSubtitleStyleMemory.load(context, videoPath, videoId, secondaryTrack, baseDefaults)
    val isNativeAss = isNativeAssSubtitleTrack(secondaryTrack) ||
        exoTrackMapping[secondaryTrack.id]?.isAss == true ||
        externalSubtitles.firstOrNull { it.id == secondaryTrack.id }?.isAss == true
    val effectiveOverride = if (isNativeAss) (s.overrideAssSsaSubtitles && !s.advancedAssEnabled) else true
    val resolvedFont = resolveSubtitleRenderFontFamily(
        context = context,
        rawFontName = s.selectedSubtitleFont,
        includeVideoEmbedded = s.showVideoEmbeddedSubtitleFonts
    )
    val fontName = resolvedFont?.takeIf { it.isNotBlank() }
        ?: SubtitleFontManager.BUNDLED_FALLBACK_FONT_FAMILY

    try {
        val fontDir = SubtitleFontManager.getSubFontsDir(context).absolutePath
        val dirs = listOfNotNull(subtitleFontDirectory, fontDir).distinct()
        view.secondaryAssHandler.setFontDirs(dirs)
        view.secondaryAssHandler.reloadFonts()
    } catch (_: Throwable) {}

    secondarySubStyleSnapshot = SecondaryAssStyleArgs(
        overrideEnabled = effectiveOverride,
        fontName = fontName,
        fontScale = if (isNativeAss && !s.overrideAssSsaSubtitles) 1.0f else s.subtitleScale,
        fontSize = s.subtitleFontSize,
        bold = s.subtitleBold,
        italic = s.subtitleItalic,
        underline = s.subtitleUnderline,
        alignment = s.subtitleAlignment,
        borderStyle = s.subtitleBorderStyle,
        borderSize = s.subtitleBorderSize,
        shadowOffset = s.subtitleShadowOffset,
        backgroundPadding = s.subtitleBackgroundPadding,
        letterSpacing = s.subtitleLetterSpacing,
        textColorArgb = (s.subtitleTextColor and 0xFFFFFFFFL).toInt(),
        borderColorArgb = (s.subtitleBorderColor and 0xFFFFFFFFL).toInt(),
        backgroundColorArgb = (s.subtitleBackgroundColor and 0xFFFFFFFFL).toInt(),
        shadowColorArgb = (s.subtitleShadowColor and 0xFFFFFFFFL).toInt()
    )
    pushSecondaryAssStyleOverrideNow()
}

internal fun ViauraPlayerController.resolvePersistedRawSubtitleText(
    context: Context,
    trackId: Int,
    key: String
): String? {
    rawOverrides[trackId]?.let { return it }
    if (!rawEditorEnabled) return null
    val overrides = AssOverridesStore.get(advancedAssOverridesJson, key)
    if (overrides.rawRevision > 0L) {
        return AssRawTextStore.read(context, key)
    }
    return null
}

private const val HUGE_CONTAINER_SKIP_PRELOAD_BYTES = 4L * 1024L * 1024L * 1024L

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.preloadLocalMkvTrackAsync(
    context: Context,
    trackId: Int,
    track: PlayerMediaTrack?,
    isNativeAss: Boolean,
    isSecondary: Boolean = false,
    immediate: Boolean = false
) {
    if (track == null || isImageSubtitleCodec(track.codec)) return
    val path = currentFilePath ?: return
    val videoFile = File(path).takeIf { it.isFile } ?: return
    val ext = videoFile.extension.lowercase(Locale.ROOT)
    if (ext !in setOf("mkv", "mka", "webm")) return
    // Multi-GB (remux / high-bitrate) files: reading every block of the file for the primary subtitle competes with playback for
    // the storage and can take minutes. The live pipeline (AssMatroskaExtractor / ExoPlayer cues) already renders the track
    // while playing and after seeks, so the full-file preload is skipped for the primary track.
    if (!isSecondary && videoFile.length() > HUGE_CONTAINER_SKIP_PRELOAD_BYTES) return
    val lockKey = if (isSecondary) -trackId else trackId
    if (!preloadingTrackIds.add(lockKey)) return

    val appCtx = context.applicationContext
    val isLargeContainer = videoFile.length() > 512L * 1024L * 1024L
    playerScope.launch(Dispatchers.IO) {
        try {
            if (isLargeContainer && !immediate && !extractedEmbeddedSubCache.containsKey(trackId)) {
                // Let ExoPlayer start playback + real-time AssMatroskaExtractor subtitles immediately
                // before extracting the full seek-cached track in the background.
                kotlinx.coroutines.delay(1500L)
                if (isReleased || currentFilePath != path) return@launch
            }
            val extractedContent = extractedEmbeddedSubCache[trackId] ?: run {
                val (_, tracks, _) = MkvManagerEngine.parseMkvFile(appCtx, Uri.fromFile(videoFile), scanSizes = false)
                val match = tracks.filter { it.trackType == MkvTrackType.SUBTITLE }.minByOrNull { c ->
                    val langPenalty = if (c.language.equals(track.language, true)) 0 else 1000
                    val namePenalty = if (c.name.equals(track.title, true)) 0 else 100
                    langPenalty + namePenalty
                } ?: return@launch
                val content = MkvManagerEngine.extractSubtitleTrackToString(appCtx, Uri.fromFile(videoFile), match)
                if (content.isNotBlank()) extractedEmbeddedSubCache[trackId] = content
                content
            }
            if (extractedContent.isBlank() || isReleased || currentFilePath != path) return@launch

            val rawKey = "emb_$trackId"
            val effectiveText = resolvePersistedRawSubtitleText(appCtx, trackId, rawKey) ?: extractedContent
            val textIsAss = effectiveText.contains("[Script Info]", ignoreCase = true)
            SubtitleFontManager.preservePerStyleFontsOnAss = advancedAssEnabled

            val finalAss = if (textIsAss) {
                var assText = effectiveText
                if (advancedAssEnabled && advancedAssOverridesJson.isNotBlank()) {
                    val overrides = AssOverridesStore.get(advancedAssOverridesJson, rawKey)
                    if (!overrides.isEmpty) {
                        val safeOverrides = SubtitleFontManager.sanitizeAdvancedAssOverrides(appCtx, assText, overrides)
                        assText = AdvancedAssStyleEngine.apply(assText, safeOverrides)
                    }
                }
                val tmp = File(appCtx.cacheDir, "viaura_mkv_emb_${trackId}.ass").apply {
                    writeText(assText, Charsets.UTF_8)
                }
                val prepared = UniversalSubtitleEngine.prepareSubtitleForPlayback(appCtx, tmp, 24.0, path)
                File(prepared).readText(Charsets.UTF_8)
            } else {
                val srcExt = if (effectiveText.trimStart().startsWith("WEBVTT", true)) "vtt" else "srt"
                val tmp = File(appCtx.cacheDir, "viaura_mkv_emb_${trackId}.$srcExt").apply {
                    writeText(effectiveText, Charsets.UTF_8)
                }
                val prepared = UniversalSubtitleEngine.prepareSubtitleForPlayback(appCtx, tmp, 24.0, path)
                File(prepared).readText(Charsets.UTF_8)
            }

            if (isReleased || currentFilePath != path) return@launch
            if (!isSecondary && selectedPrimarySubId != trackId) return@launch
            if (isSecondary && selectedSecondarySubId != trackId) return@launch
            val view = engineView ?: return@launch
            val targetHandler = if (isSecondary) view.secondaryAssHandler else view.primaryAssHandler
            try {
                SubtitleFontManager.syncFonts(appCtx, path, finalAss)
                val fontDir = SubtitleFontManager.getSubFontsDir(appCtx).absolutePath
                targetHandler.setFontDirs(listOfNotNull(subtitleFontDirectory, fontDir).distinct())
                targetHandler.reloadFonts()
            } catch (_: Throwable) {}

            if (isReleased || currentFilePath != path) return@launch
            if (!subtitlesVisibleFlag) return@launch
            if (!isSecondary && selectedPrimarySubId != trackId) return@launch
            if (isSecondary && selectedSecondarySubId != trackId) return@launch
            val loaded = targetHandler.loadExternalAssScript(finalAss)
            if (!loaded || isReleased) return@launch

            if (isSecondary) {
                if (selectedSecondarySubId == trackId) {
                    mainHandler.post {
                        if (!isReleased && selectedSecondarySubId == trackId) {
                            targetHandler.setLinePosition(88.0)
                            pushSecondaryAssStyleOverrideNow()
                            syncSubtitleRenderersVisibility()
                        }
                    }
                }
            } else if (selectedPrimarySubId == trackId) {
                preloadedAssTrackIds.add(trackId)
                mainHandler.post {
                    if (!isReleased && selectedPrimarySubId == trackId) {
                        exoPlayer?.let { p ->
                            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            // The primary no longer needs ExoPlayer's text slot: hand it to a secondary PGS / image track now.
                            applySecondaryEmbeddedPgsIfPossible(p)
                        }
                        latestEmbeddedCues = emptyList()
                        if (!isSecondaryImageSubtitle()) view.subtitleView.setCues(emptyList())
                        pushAssStyleOverrideNow()
                        syncSubtitleRenderersVisibility()
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            preloadingTrackIds.remove(lockKey)
        }
    }
}

internal suspend fun ViauraPlayerController.extractEmbeddedSubtitleToTemp(
    context: Context,
    video: File,
    track: PlayerMediaTrack
): File? {
    val ext = video.extension.lowercase(Locale.US)
    val tempDir = File(context.cacheDir, "viaura_embedded_subtitle").apply { mkdirs() }
    if (ext in setOf("mkv", "mka", "webm")) {
        return try {
            val (_, tracks, _) = MkvManagerEngine.parseMkvFile(context, Uri.fromFile(video))
            val match = tracks.filter { it.trackType == MkvTrackType.SUBTITLE }.minByOrNull { c ->
                val langPenalty = if (c.language.equals(track.language, true)) 0 else 1000
                val namePenalty = if (c.name.equals(track.title, true)) 0 else 100
                langPenalty + namePenalty
            } ?: return null
            val content = MkvManagerEngine.extractSubtitleTrackToString(context, Uri.fromFile(video), match)
            if (content.isBlank()) null else {
                val outExt = when {
                    content.contains("[Script Info]", true) -> "ass"
                    content.trimStart().startsWith("WEBVTT", true) -> "vtt"
                    else -> "srt"
                }
                File(tempDir, "track_${track.id}_${System.currentTimeMillis()}.$outExt").apply {
                    writeText(content, Charsets.UTF_8)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    return try {
        val extractor = MediaExtractor()
        extractor.setDataSource(video.absolutePath)
        val idx = (subtitleTrackExtractorIndices[track.id] ?: (track.id - 1)).coerceAtLeast(0)
        if (idx >= extractor.trackCount) {
            extractor.release()
            return null
        }
        extractor.selectTrack(idx)
        val format = extractor.getTrackFormat(idx)
        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        if (!mime.startsWith("text/") && !mime.startsWith("application/")) {
            extractor.release()
            return null
        }
        val sb = StringBuilder()
        var cueIndex = 1
        val buffer = java.nio.ByteBuffer.allocate(512 * 1024)
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            val startUs = extractor.sampleTime.coerceAtLeast(0L)
            val bytes = ByteArray(size)
            buffer.rewind()
            buffer.get(bytes)
            val text = String(bytes, Charsets.UTF_8).trim()
            if (text.isNotBlank()) {
                sb.append(cueIndex++).append('\n')
                    .append(formatSrtTimeMs(startUs / 1000L)).append(" --> ")
                    .append(formatSrtTimeMs((startUs + 3_000_000L) / 1000L)).append('\n')
                    .append(text).append("\n\n")
            }
            if (!extractor.advance()) break
        }
        extractor.release()
        if (cueIndex == 1) null else File(tempDir, "track_${track.id}_${System.currentTimeMillis()}.srt").apply {
            writeText(sb.toString(), Charsets.UTF_8)
        }
    } catch (_: Throwable) {
        null
    }
}

private fun formatSrtTimeMs(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val h = safe / 3_600_000L
    val m = (safe % 3_600_000L) / 60_000L
    val s = (safe % 60_000L) / 1000L
    val rem = safe % 1000L
    return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, rem)
}

internal fun isSupSubtitleFile(path: String, title: String?): Boolean {
    val cleanPath = path.substringBefore('?').lowercase(Locale.ROOT)
    val cleanTitle = title.orEmpty().lowercase(Locale.ROOT)
    return cleanPath.endsWith(".sup") || cleanPath.endsWith(".pgs") ||
        cleanTitle.endsWith(".sup") || cleanTitle.endsWith(".pgs")
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.isPrimaryUsingAssHandler(): Boolean {
    if (selectedPrimarySubId <= 0) return false
    val ext = externalSubtitles.firstOrNull { it.id == selectedPrimarySubId }
    if (ext != null) return !ext.isPgs
    return exoTrackMapping[selectedPrimarySubId]?.isAss == true ||
        preloadedAssTrackIds.contains(selectedPrimarySubId)
}

internal fun ViauraPlayerController.isSecondaryImageSubtitle(): Boolean {
    if (selectedSecondarySubId <= 0) return false
    val ext = externalSubtitles.firstOrNull { it.id == selectedSecondarySubId }
    if (ext != null) return ext.isPgs
    val trackObj = _subtitleTracks.value.firstOrNull { it.id == selectedSecondarySubId } ?: return false
    return isImageSubtitleCodec(trackObj.codec)
}

/**
 * True when the secondary subtitle is an EMBEDDED image track (PGS / VobSub / DVB) that is allowed to use ExoPlayer's single
 * text-track slot: nothing is selected as primary, the primary is an external file, or the primary embedded text/ASS track
 * has already been preloaded into libass (so it no longer needs the slot). A primary that still needs the slot (not preloaded
 * yet) or is itself an image track keeps the slot, so the primary subtitle is never taken away by the secondary one.
 */
internal fun ViauraPlayerController.secondaryEmbeddedImageOwnsTextSlot(): Boolean {
    val secId = selectedSecondarySubId
    if (!subtitlesVisibleFlag || secId <= 0) return false
    if (externalSubtitles.any { it.id == secId }) return false
    val secTrack = _subtitleTracks.value.firstOrNull { it.id == secId } ?: return false
    if (!isImageSubtitleCodec(secTrack.codec)) return false
    // Matroska image tracks are drawn by the image-subtitle store, so the secondary never needs (or takes) the text slot.
    if (imageHubNumberFor(secId) != null) return false
    val primId = selectedPrimarySubId
    if (primId <= 0) return true
    if (externalSubtitles.any { it.id == primId }) return true
    return preloadedAssTrackIds.contains(primId)
}

/**
 * Matroska track number of an embedded PGS / VobSub track whose packets the image-subtitle store has captured, or null
 * (external file, non-Matroska container, text track, or no packets captured for it).
 */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.imageHubNumberFor(trackId: Int): Int? {
    if (trackId <= 0) return null
    if (externalSubtitles.any { it.id == trackId }) return null
    val track = _subtitleTracks.value.firstOrNull { it.id == trackId } ?: return null
    if (!isImageSubtitleCodec(track.codec)) return null
    val binding = exoTrackMapping[trackId] ?: return null
    val fmt = exoPlayer?.currentTracks?.groups?.getOrNull(binding.groupIndex)?.getTrackFormat(binding.trackIndex) ?: return null
    val number = fmt.id?.substringAfterLast(':')?.trim()?.toIntOrNull() ?: return null
    val store = engineView?.primaryAssHandler?.imageSubs ?: return null
    return if (store.hasTrack(number)) number else null
}

/** True while an image track (secondary PGS / VobSub, or a primary VobSub) has to be redrawn from the store as time moves. */
internal fun ViauraPlayerController.imageHubWanted(): Boolean {
    if (!subtitlesVisibleFlag) return false
    if (selectedSecondarySubId > 0 && isSecondaryImageSubtitle()) return true
    val pid = selectedPrimarySubId
    if (pid <= 0 || externalSubtitles.any { it.id == pid }) return false
    val track = _subtitleTracks.value.firstOrNull { it.id == pid } ?: return false
    return track.codec.equals("vobsub", ignoreCase = true)
}

/** Recomputes [hubSecondaryCues] / [hubPrimaryCues] for [positionMs]; returns true when either changed. */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.refreshImageHubCues(positionMs: Long): Boolean {
    var sec: List<Cue> = emptyList()
    var pri: List<Cue> = emptyList()
    val store = engineView?.primaryAssHandler?.imageSubs
    if (store != null && subtitlesVisibleFlag) {
        val target = (positionMs - currentSubtitleDelayMs).coerceAtLeast(0L)
        imageHubNumberFor(selectedSecondarySubId)?.let { sec = store.cuesAt(it, target) }
        // A primary PGS track keeps ExoPlayer's text slot; VobSub has no ExoPlayer decoder, so the store draws it.
        val pn = imageHubNumberFor(selectedPrimarySubId)
        if (pn != null && store.isVobSub(pn)) pri = store.cuesAt(pn, target)
    }
    if (sec === hubSecondaryCues && pri === hubPrimaryCues) return false
    hubSecondaryCues = sec
    hubPrimaryCues = pri
    return true
}

internal fun ViauraPlayerController.tickImageHub(positionMs: Long) {
    if (refreshImageHubCues(positionMs)) pushSubtitleViewCues(latestEmbeddedCues)
}

/** Places secondary image (PGS / VobSub / DVB) cues at the top of the video, keeping their size (scaled like the primary). */
@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.moveCuesToTop(cues: List<Cue>): List<Cue> {
    if (cues.isEmpty()) return cues
    val scale = subtitleScale.toFloat().coerceIn(0.25f, 4.0f)
    val topLine = 0.04f
    return cues.map { cue ->
        val builder = cue.buildUpon()
            .setLine(topLine, Cue.LINE_TYPE_FRACTION)
            .setLineAnchor(Cue.ANCHOR_TYPE_START)
        if (cue.bitmap != null && cue.size != Cue.DIMEN_UNSET && cue.bitmapHeight != Cue.DIMEN_UNSET) {
            val newW = (cue.size * scale).coerceIn(0.02f, 1.0f)
            val newH = (cue.bitmapHeight * scale).coerceIn(0.02f, 0.9f)
            val baseX = if (cue.position != Cue.DIMEN_UNSET) cue.position else (1f - cue.size) * 0.5f
            val centerX = baseX + cue.size * 0.5f
            val newX = (centerX - newW * 0.5f).coerceIn(0f, (1f - newW).coerceAtLeast(0f))
            builder.setPosition(newX)
                .setPositionAnchor(Cue.ANCHOR_TYPE_START)
                .setSize(newW)
                .setBitmapHeight(newH)
        }
        builder.build()
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.transformBitmapCuesForSettings(cues: List<Cue>): List<Cue> {
    if (cues.isEmpty()) return cues
    val scale = subtitleScale.toFloat().coerceIn(0.25f, 4.0f)
    val extraBottomShift = ((100.0 - subtitlePosition) / 100.0).toFloat().coerceIn(0f, 0.80f)
    if (kotlin.math.abs(scale - 1f) < 0.01f && extraBottomShift < 0.005f) return cues

    return cues.map { cue ->
        if (cue.bitmap == null || cue.size == Cue.DIMEN_UNSET || cue.bitmapHeight == Cue.DIMEN_UNSET) {
            cue
        } else {
            val newW = (cue.size * scale).coerceIn(0.02f, 1.0f)
            val newH = (cue.bitmapHeight * scale).coerceIn(0.02f, 1.0f)
            val baseX = if (cue.position != Cue.DIMEN_UNSET) cue.position else (1f - cue.size) * 0.5f
            val centerX = baseX + cue.size * 0.5f
            val newX = (centerX - newW * 0.5f).coerceIn(0f, (1f - newW).coerceAtLeast(0f))
            val baseY = if (cue.line != Cue.DIMEN_UNSET) cue.line else (1f - cue.bitmapHeight - 0.04f)
            val newY = if (baseY < 0.35f) {
                (baseY + extraBottomShift * 0.15f).coerceIn(0.02f, (0.98f - newH).coerceAtLeast(0.02f))
            } else {
                val origBottom = (baseY + cue.bitmapHeight).coerceIn(0f, 1f)
                (origBottom - newH - extraBottomShift).coerceIn(0.02f, (0.98f - newH).coerceAtLeast(0.02f))
            }
            cue.buildUpon()
                .setPosition(newX)
                .setPositionAnchor(Cue.ANCHOR_TYPE_START)
                .setSize(newW)
                .setLine(newY, Cue.LINE_TYPE_FRACTION)
                .setLineAnchor(Cue.ANCHOR_TYPE_START)
                .setBitmapHeight(newH)
                .build()
        }
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.applySecondaryEmbeddedPgsIfPossible(p: ExoPlayer) {
    if (!secondaryEmbeddedImageOwnsTextSlot()) return
    val secOverride = subOverrideMap[selectedSecondarySubId] ?: return
    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        .addOverride(secOverride)
        .build()
}

@OptIn(UnstableApi::class)
internal fun parseExternalSupFile(file: File): List<XeSupCueWindow> {
    val windows = ArrayList<XeSupCueWindow>()
    val parser = PgsParser()
    val dsStream = ByteArrayOutputStream(8192)
    var dsStartMs = -1L
    val hdr = ByteArray(13)

    BufferedInputStream(FileInputStream(file), 32 * 1024).use { input ->
        while (readExact(input, hdr, 13)) {
            if (hdr[0].toInt() != 0x50 || hdr[1].toInt() != 0x47) break
            val pts90k = ((hdr[2].toLong() and 0xFFL) shl 24) or
                ((hdr[3].toLong() and 0xFFL) shl 16) or
                ((hdr[4].toLong() and 0xFFL) shl 8) or
                (hdr[5].toLong() and 0xFFL)
            val ptsMs = (pts90k * 1000L) / 90L
            val segType = hdr[10].toInt() and 0xFF
            val payloadLen = ((hdr[11].toInt() and 0xFF) shl 8) or (hdr[12].toInt() and 0xFF)

            if (dsStartMs < 0L) dsStartMs = ptsMs
            dsStream.write(segType)
            dsStream.write(hdr[11].toInt() and 0xFF)
            dsStream.write(hdr[12].toInt() and 0xFF)

            if (payloadLen > 0) {
                val payload = ByteArray(payloadLen)
                if (!readExact(input, payload, payloadLen)) break
                dsStream.write(payload)
            }

            if (segType == 0x80) {
                val bytes = dsStream.toByteArray()
                val currentStart = dsStartMs.coerceAtLeast(0L)
                dsStream.reset()
                dsStartMs = -1L

                if (windows.isNotEmpty() && windows.last().endMs == Long.MAX_VALUE) {
                    windows.last().endMs = currentStart.coerceAtLeast(windows.last().startMs)
                }

                parser.parse(bytes, 0, bytes.size, SubtitleParser.OutputOptions.allCues()) { cwt ->
                    if (cwt.cues.isNotEmpty()) {
                        windows.add(XeSupCueWindow(startMs = currentStart, endMs = Long.MAX_VALUE, cues = cwt.cues))
                    }
                }
            }
        }
    }
    return windows
}

private fun readExact(input: BufferedInputStream, dst: ByteArray, len: Int): Boolean {
    var off = 0
    while (off < len) {
        val n = input.read(dst, off, len - off)
        if (n <= 0) return false
        off += n
    }
    return true
}
