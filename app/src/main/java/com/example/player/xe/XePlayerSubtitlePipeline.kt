package com.example.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.util.TypedValue
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.example.ai.AiFeaturesSettings
import com.example.ai.SubtitleTranslationService
import com.example.ai.TranslateLanguages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.util.Locale

/**
 * Subtitle pipeline for ViauraPlayerController: coordinates Xe (:xe libass) for ASS/SSA
 * and converted external subtitles, Media3 SubtitleView for non-ASS embedded tracks,
 * dual primary/secondary tracks, live styling, raw/advanced ASS editors, and AI translation.
 * Feature: Media3 ExoPlayer Engine. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

internal fun ViauraPlayerController.releaseSubtitleAutoSelectHoldImpl() {
    holdSubtitleAutoSelect = false
}

internal fun ViauraPlayerController.setSubtitleTrackImpl(trackId: Int) {
    selectSubtitleTracksAtomicImpl(trackId, selectedSecondarySubId)
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.selectSubtitleTracksAtomicImpl(primaryTrackId: Int, secondaryTrackId: Int) {
    val (finalPrimary, finalSecondary) = if (primaryTrackId <= 0 && secondaryTrackId > 0) {
        secondaryTrackId to 0
    } else {
        primaryTrackId to if (secondaryTrackId > 0 && secondaryTrackId != primaryTrackId) secondaryTrackId else 0
    }
    selectedPrimarySubId = finalPrimary
    selectedSecondarySubId = finalSecondary
    primarySubtitleDeselected = (finalPrimary <= 0)
    subtitlesVisibleFlag = (finalPrimary > 0 || finalSecondary > 0)
    _secondarySubtitleTrackId.value = finalSecondary
    subtitleSelectionGeneration.incrementAndGet()

    mainHandler.post {
        if (isReleased) return@post
        _subtitleTracks.value = _subtitleTracks.value.map {
            it.copy(
                isSelected = (it.id == finalPrimary),
                isSecondarySelected = (it.id == finalSecondary)
            )
        }
        syncActivePrimarySubtitle()
        syncActiveSecondarySubtitle()
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.syncActivePrimarySubtitle() {
    val view = engineView ?: return
    val p = exoPlayer ?: return
    val id = selectedPrimarySubId
    val trackChanged = (id != lastSyncedPrimarySubId)
    lastSyncedPrimarySubId = id
    lastSyncedPrimarySubKey = "$id:$subtitlesVisibleFlag:${exoTrackMapping[id]?.isAss == true}"

    if (id <= 0 || !subtitlesVisibleFlag) {
        view.primaryAssHandler.clearOverlay()
        latestEmbeddedCues = emptyList()
        if (externalSupTrackId > 0 && externalSupTrackId != selectedSecondarySubId) {
            externalSupTrackId = 0
            externalSupCues = emptyList()
            lastSupWindowIdx = -1
        }
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        applySecondaryEmbeddedPgsIfPossible(p)
        syncSubtitleRenderersVisibility()
        return
    }

    if (trackChanged) {
        latestEmbeddedCues = emptyList()
        if (!isSecondaryImageSubtitle()) view.subtitleView.setCues(emptyList())
        view.primaryAssOverlay.prepareFadeInOnContent()
    }

    val ext = externalSubtitles.firstOrNull { it.id == id }
    if (ext != null) {
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        latestEmbeddedCues = emptyList()
        if (ext.isPgs) {
            view.primaryAssHandler.clearOverlay()
            applySecondaryEmbeddedPgsIfPossible(p)
            loadExternalSupTrack(ext)
        } else {
            if (externalSupTrackId > 0 && externalSupTrackId != selectedSecondarySubId) {
                externalSupTrackId = 0
                externalSupCues = emptyList()
                lastSupWindowIdx = -1
                view.subtitleView.setCues(emptyList())
            }
            applySecondaryEmbeddedPgsIfPossible(p)
            loadExternalTrackIntoAssHandler(ext, isSecondary = false)
        }
        syncSubtitleRenderersVisibility()
        return
    }

    if (externalSupTrackId > 0 && externalSupTrackId != selectedSecondarySubId) {
        externalSupTrackId = 0
        externalSupCues = emptyList()
        lastSupWindowIdx = -1
    }

    val binding = exoTrackMapping[id]
    val override = subOverrideMap[id]
    if (binding != null && override != null) {
        val trackObj = _subtitleTracks.value.firstOrNull { it.id == id }
        val isImage = trackObj != null && isImageSubtitleCodec(trackObj.codec)
        if (!isImage) {
            preloadLocalMkvTrackAsync(
                view.context,
                id,
                trackObj,
                binding.isAss,
                immediate = mediaReady || extractedEmbeddedSubCache.containsKey(id)
            )
        }
        val usePreloaded = preloadedAssTrackIds.contains(id)
        if (usePreloaded) {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            latestEmbeddedCues = emptyList()
            if (!isSecondaryImageSubtitle()) view.subtitleView.setCues(emptyList())
            applySecondaryEmbeddedPgsIfPossible(p)
        } else {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .addOverride(override)
                .build()
            val fmt = p.currentTracks.groups.getOrNull(binding.groupIndex)?.getTrackFormat(binding.trackIndex)
            if (binding.isAss && fmt != null) {
                latestEmbeddedCues = emptyList()
                if (!isSecondaryImageSubtitle()) view.subtitleView.setCues(emptyList())
                if (!applyRewrittenEmbeddedAssIfNeeded(fmt, id, isSecondary = false)) {
                    view.primaryAssHandler.selectTrackByFormat(fmt)
                }
            } else {
                view.primaryAssHandler.clearOverlay()
                pushSubtitleViewCues(latestEmbeddedCues)
            }
        }
    }
    pushAssStyleOverrideNow()
    syncSubtitleRenderersVisibility()
}

@OptIn(UnstableApi::class)
private fun ViauraPlayerController.syncActiveSecondarySubtitle() {
    val view = engineView ?: return
    val id = selectedSecondarySubId
    if (id <= 0 || !subtitlesVisibleFlag) {
        view.secondaryAssHandler.clearOverlay()
        if (externalSupTrackId > 0 && externalSupTrackId != selectedPrimarySubId) {
            externalSupTrackId = 0
            externalSupCues = emptyList()
            lastSupWindowIdx = -1
        }
        syncSubtitleRenderersVisibility()
        return
    }
    val ext = externalSubtitles.firstOrNull { it.id == id }
    if (ext != null) {
        if (ext.isPgs) {
            view.secondaryAssHandler.clearOverlay()
            loadExternalSupTrack(ext)
            syncSubtitleRenderersVisibility()
        } else {
            view.secondaryAssHandler.setLinePosition(88.0)
            loadExternalTrackIntoAssHandler(ext, isSecondary = true)
        }
        return
    }
    val p = exoPlayer ?: return
    val binding = exoTrackMapping[id] ?: return
    val trackObj = _subtitleTracks.value.firstOrNull { it.id == id }
    if (trackObj != null && isImageSubtitleCodec(trackObj.codec)) {
        // Keep image-based (PGS/.sup/VobSub/DVB) secondary subtitle running in its native SubtitleView position
        view.secondaryAssHandler.clearOverlay()
        val primId = selectedPrimarySubId
        val primBinding = exoTrackMapping[primId]
        val primTrack = _subtitleTracks.value.firstOrNull { it.id == primId }
        if (primId > 0 && primBinding != null && primTrack != null &&
            !isImageSubtitleCodec(primTrack.codec) && !preloadedAssTrackIds.contains(primId)
        ) {
            // Move primary MKV text/ASS track to primaryAssHandler so C.TRACK_TYPE_TEXT stays free for secondary PGS
            preloadLocalMkvTrackAsync(view.context, primId, primTrack, primBinding.isAss, immediate = true)
        }
        applySecondaryEmbeddedPgsIfPossible(p)
        syncSubtitleRenderersVisibility()
        return
    }
    view.secondaryAssHandler.setLinePosition(88.0)
    val fmt = p.currentTracks.groups.getOrNull(binding.groupIndex)?.getTrackFormat(binding.trackIndex)
    if (binding.isAss && fmt != null) {
        val script = view.primaryAssHandler.exportCapturedTrackScript(fmt)
        if (!script.isNullOrBlank()) {
            view.secondaryAssHandler.loadExternalAssScript(script)
            pushSecondaryAssStyleOverrideNow()
        }
    }
    // Also preload the full local MKV track (both ASS and SRT/VTT) so secondary works across seeks
    if (trackObj != null) {
        preloadLocalMkvTrackAsync(view.context, id, trackObj, binding.isAss, isSecondary = true)
    }
    syncSubtitleRenderersVisibility()
}

private fun ViauraPlayerController.applyRewrittenEmbeddedAssIfNeeded(
    format: Format,
    trackId: Int,
    isSecondary: Boolean
): Boolean {
    val view = engineView ?: return false
    val handler = if (isSecondary) view.secondaryAssHandler else view.primaryAssHandler
    val rawText = rawOverrides[trackId]
    if (rawEditorEnabled && !rawText.isNullOrBlank() && rawText.contains("[Script Info]", true)) {
        return handler.loadExternalAssScript(rawText)
    }
    if (advancedAssEnabled && advancedAssOverridesJson.isNotBlank()) {
        val header = view.primaryAssHandler.getTrackHeaderText(format) ?: return false
        val key = "emb_$trackId"
        val overrides = AssOverridesStore.get(advancedAssOverridesJson, key)
        if (!overrides.isEmpty) {
            val gen = subtitleSelectionGeneration.get()
            val sample = view.primaryAssHandler.exportCapturedTrackScript(format) ?: header
            val ctx = view.context.applicationContext
            playerScope.launch(Dispatchers.IO) {
                if (isReleased || gen != subtitleSelectionGeneration.get()) return@launch
                if (!isSecondary && selectedPrimarySubId != trackId) return@launch
                val noRename = overrides.styles.keys.fold(overrides) { acc, st -> acc.withoutField(st, AssFields.NAME) }
                val safeOverrides = SubtitleFontManager.sanitizeAdvancedAssOverrides(ctx, sample, noRename)
                val rewrittenHeader = AdvancedAssStyleEngine.apply(header, safeOverrides)
                try {
                    SubtitleFontManager.syncFonts(ctx, currentFilePath, rewrittenHeader)
                    val fontDir = SubtitleFontManager.getSubFontsDir(ctx).absolutePath
                    handler.setFontDirs(listOfNotNull(subtitleFontDirectory, fontDir).distinct())
                    handler.reloadFonts()
                } catch (_: Throwable) {}
                if (isReleased || gen != subtitleSelectionGeneration.get()) return@launch
                if (!isSecondary && selectedPrimarySubId != trackId) return@launch
                handler.applyLiveHeaderToEmbeddedTrack(format, rewrittenHeader)
            }
            return true
        }
    }
    return false
}

private fun ViauraPlayerController.loadExternalTrackIntoAssHandler(ext: ExternalSubtitleEntry, isSecondary: Boolean) {
    val view = engineView ?: return
    val ctx = view.context.applicationContext
    val handler = if (isSecondary) view.secondaryAssHandler else view.primaryAssHandler
    val gen = subtitleSelectionGeneration.get()
    playerScope.launch(Dispatchers.IO) {
        val localFile = ensureLocalSubtitleFile(ctx, ext) ?: return@launch
        val styleKey = AssStyleKey(ext.path, ext.title)
        val rawOverride = resolvePersistedRawSubtitleText(ctx, ext.id, styleKey)
        SubtitleFontManager.preservePerStyleFontsOnAss = advancedAssEnabled
        val scriptText = when {
            !rawOverride.isNullOrBlank() -> {
                if (rawOverride.contains("[Script Info]", true)) rawOverride
                else {
                    val tmp = File(ctx.cacheDir, "raw_edit_${ext.id}.srt").apply { writeText(rawOverride, Charsets.UTF_8) }
                    val prepared = UniversalSubtitleEngine.prepareSubtitleForPlayback(ctx, tmp, 24.0, currentFilePath)
                    File(prepared).readText(Charsets.UTF_8)
                }
            }
            ext.isAss -> {
                var text = localFile.readText(Charsets.UTF_8)
                if (advancedAssEnabled && advancedAssOverridesJson.isNotBlank()) {
                    val overrides = AssOverridesStore.get(advancedAssOverridesJson, styleKey)
                    if (!overrides.isEmpty) {
                        val safeOverrides = SubtitleFontManager.sanitizeAdvancedAssOverrides(ctx, text, overrides)
                        text = AdvancedAssStyleEngine.apply(text, safeOverrides)
                    }
                }
                val tmp = File(ctx.cacheDir, "adv_ass_${ext.id}.ass").apply { writeText(text, Charsets.UTF_8) }
                val prepared = UniversalSubtitleEngine.prepareSubtitleForPlayback(ctx, tmp, 24.0, currentFilePath)
                File(prepared).readText(Charsets.UTF_8)
            }
            else -> {
                val preparedPath = UniversalSubtitleEngine.prepareSubtitleForPlayback(ctx, localFile, 24.0, currentFilePath)
                preparedSubtitleSources[File(preparedPath).absolutePath] = localFile
                File(preparedPath).readText(Charsets.UTF_8)
            }
        }
        try {
            SubtitleFontManager.syncFonts(ctx, currentFilePath, scriptText)
            val fontDir = SubtitleFontManager.getSubFontsDir(ctx).absolutePath
            handler.setFontDirs(listOfNotNull(subtitleFontDirectory, fontDir).distinct())
            handler.reloadFonts()
        } catch (_: Throwable) {}
        val stillSelected = if (isSecondary) {
            subtitlesVisibleFlag && selectedSecondarySubId == ext.id
        } else {
            subtitlesVisibleFlag && selectedPrimarySubId == ext.id && gen == subtitleSelectionGeneration.get()
        }
        if (isReleased || !stillSelected) return@launch
        handler.loadExternalAssScript(scriptText)
        mainHandler.post {
            if (!isReleased) {
                if (!isSecondary) pushAssStyleOverrideNow() else pushSecondaryAssStyleOverrideNow()
                syncSubtitleRenderersVisibility()
            }
        }
    }
}

private fun AssStyleKey(path: String, title: String): String {
    val base = File(path).nameWithoutExtension.ifBlank { title }
    return base.replace(Regex("[^A-Za-z0-9._-]"), "_")
}

private fun ensureLocalSubtitleFile(context: Context, ext: ExternalSubtitleEntry): File? {
    val f = File(ext.path)
    if (f.isFile && f.length() > 0L) return f
    if (ext.path.startsWith("http://", true) || ext.path.startsWith("https://", true)) {
        return try {
            val cacheDir = File(context.cacheDir, "viaura_ext_subs").apply { mkdirs() }
            val extName = ext.path.substringBefore('?').substringAfterLast('.', "srt").take(5)
            val target = File(cacheDir, "sub_${ext.id}.$extName")
            if (!target.isFile || target.length() == 0L) {
                URL(ext.path).openStream().use { inp ->
                    target.outputStream().use { out -> inp.copyTo(out) }
                }
            }
            target.takeIf { it.isFile && it.length() > 0L }
        } catch (_: Throwable) {
            null
        }
    }
    return null
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.syncSubtitleRenderersVisibility() {
    val view = engineView ?: return
    val visible = subtitlesVisibleFlag && selectedPrimarySubId > 0
    val useAss = visible && isPrimaryUsingAssHandler()
    val secondaryIsImage = subtitlesVisibleFlag && isSecondaryImageSubtitle()
    val useSecondaryAss = subtitlesVisibleFlag && selectedSecondarySubId > 0 && !secondaryIsImage
    val showSubtitleView = (visible && !useAss) || secondaryIsImage

    view.primaryAssHandler.subtitlesVisible = useAss
    view.secondaryAssHandler.subtitlesVisible = useSecondaryAss
    if (useAss) {
        if (view.primaryAssOverlay.visibility != View.VISIBLE || view.primaryAssOverlay.alpha < 0.05f) {
            view.primaryAssOverlay.prepareFadeInOnContent()
        }
    } else {
        view.primaryAssOverlay.fadeOutAndClear(150L, hideAfter = true)
    }
    if (useSecondaryAss) {
        if (view.secondaryAssOverlay.visibility != View.VISIBLE || view.secondaryAssOverlay.alpha < 0.05f) {
            view.secondaryAssOverlay.prepareFadeInOnContent()
        }
    } else {
        view.secondaryAssOverlay.fadeOutAndClear(150L, hideAfter = true)
    }
    if (secondaryIsImage && useAss) {
        view.subtitleView.setBottomPaddingFraction(0.04f)
    }
    animateSubtitleViewVisibility(view.subtitleView, showSubtitleView)
    // Roles (primary bottom / secondary top) may have changed: redraw the image cues from the stored frames.
    pushSubtitleViewCues(latestEmbeddedCues)
}

internal fun ViauraPlayerController.setSubtitleVisibilityImpl(visible: Boolean) {
    subtitlesVisibleFlag = visible
    mainHandler.post {
        if (!isReleased) {
            syncSubtitleRenderersVisibility()
            if (visible) {
                if (externalSupTrackId > 0 && (externalSupTrackId == selectedPrimarySubId || externalSupTrackId == selectedSecondarySubId)) {
                    lastSupWindowIdx = -2
                    tickExternalSupOverlay(_currentPositionMs.value)
                } else {
                    pushSubtitleViewCues(latestEmbeddedCues)
                }
            }
        }
    }
}

internal fun ViauraPlayerController.setSubtitleDelayImpl(delayMs: Long) {
    currentSubtitleDelayMs = delayMs
    engineView?.let { v ->
        v.primaryAssHandler.subtitleDelayMs = delayMs
        v.secondaryAssHandler.subtitleDelayMs = delayMs
    }
    if (externalSupTrackId > 0 && (externalSupTrackId == selectedPrimarySubId || externalSupTrackId == selectedSecondarySubId)) {
        lastSupWindowIdx = -2
        mainHandler.post {
            if (!isReleased) tickExternalSupOverlay(_currentPositionMs.value)
        }
    }
}

internal fun ViauraPlayerController.setSubtitleScaleImpl(scale: Double) {
    subtitleScale = scale.coerceIn(0.25, 4.0)
    engineView?.let { v ->
        v.primaryAssHandler.setFontScale(subtitleScale.toFloat())
        v.secondaryAssHandler.setFontScale(subtitleScale.toFloat())
        applySubtitleViewStyle()
    }
}

internal fun ViauraPlayerController.setSubtitlePositionImpl(position: Double) {
    subtitlePosition = position.coerceIn(0.0, 100.0)
    val linePos = (100.0 - subtitlePosition).coerceIn(0.0, 100.0)
    engineView?.let { v ->
        v.primaryAssHandler.setLinePosition(linePos)
        applySubtitleViewStyle()
    }
}

internal fun ViauraPlayerController.applySubtitleSettingsImpl(
    autoLoadExternal: Boolean,
    overrideAssSsa: Boolean,
    scaleWithWindow: Boolean,
    fontDirectory: String?,
    fontFamily: String?
) {
    val prevOverrideAss = subtitleOverrideAssSsa
    val prevFont = subtitleFontFamily
    subtitleAutoLoadExternal = autoLoadExternal
    subtitleOverrideAssSsaUserPref = overrideAssSsa
    subtitleOverrideAssSsa = overrideAssSsa
    subtitleScaleWithWindow = scaleWithWindow
    subtitleFontDirectory = fontDirectory
    subtitleFontFamily = fontFamily
    SubtitleFontManager.setSelectedFont(fontFamily)
    SubtitleFontManager.forceSelectedFontOnAss = overrideAssSsa && !advancedAssEnabled
    engineView?.let { v ->
        val dirs = listOfNotNull(fontDirectory, SubtitleFontManager.getSubFontsDir(v.context).absolutePath).distinct()
        v.primaryAssHandler.setFontDirs(dirs)
        v.secondaryAssHandler.setFontDirs(dirs)
        if (selectedPrimarySubId > 0 && (prevOverrideAss != overrideAssSsa || prevFont != fontFamily)) {
            mainHandler.post { if (!isReleased) syncActivePrimarySubtitle() }
        }
    }
}

internal fun ViauraPlayerController.applySubtitleAppearanceImpl(
    bold: Boolean,
    italic: Boolean,
    underline: Boolean,
    alignment: String,
    fontSize: Float,
    borderStyle: String,
    borderSize: Float,
    shadowOffset: Float,
    shadowBlur: Float,
    backgroundPadding: Float,
    textColorArgb: Int,
    borderColorArgb: Int,
    backgroundColorArgb: Int,
    shadowColorArgb: Int,
    overrideAssSsa: Boolean,
    scaleWithWindow: Boolean,
    scale: Float,
    position: Float,
    blendWithVideo: Boolean,
    fontDirectory: String?,
    fontFamily: String?,
    letterSpacing: Float,
    shadowOffsetX: Float,
    shadowOffsetY: Float
) {
    val prevOverrideAss = subtitleOverrideAssSsa
    val prevFontFamily = subtitleFontFamily
    subtitleBold = bold
    subtitleItalic = italic
    subtitleUnderline = underline
    subtitleAlignment = alignment
    subtitleFontSize = fontSize
    subtitleBorderStyle = borderStyle
    subtitleBorderSize = borderSize
    subtitleShadowOffset = shadowOffset
    subtitleShadowBlur = shadowBlur
    subtitleBackgroundPadding = backgroundPadding
    subtitleTextColorArgb = textColorArgb
    subtitleBorderColorArgb = borderColorArgb
    subtitleBackgroundColorArgb = backgroundColorArgb
    subtitleShadowColorArgb = shadowColorArgb
    subtitleOverrideAssSsa = overrideAssSsa
    subtitleScaleWithWindow = scaleWithWindow
    subtitleScale = scale.toDouble().coerceIn(0.25, 4.0)
    subtitlePosition = position.toDouble().coerceIn(0.0, 100.0)
    subtitleFontDirectory = fontDirectory
    subtitleFontFamily = fontFamily
    subtitleLetterSpacing = letterSpacing
    SubtitleFontManager.setSelectedFont(fontFamily)

    engineView?.let { v ->
        pushAssStyleOverrideNow()
        mainHandler.post {
            if (!isReleased) {
                applySubtitleViewStyle()
                val ext = externalSubtitles.firstOrNull { it.id == selectedPrimarySubId }
                if (ext != null && ext.isAss && !ext.isPgs &&
                    (prevOverrideAss != overrideAssSsa || (overrideAssSsa && prevFontFamily != fontFamily))
                ) {
                    loadExternalTrackIntoAssHandler(ext, isSecondary = false)
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.applySubtitleViewStyle() {
    val sv: SubtitleView = engineView?.subtitleView ?: return
    val edgeType = when (subtitleBorderStyle.lowercase()) {
        "none" -> CaptionStyleCompat.EDGE_TYPE_NONE
        "opaque_box" -> CaptionStyleCompat.EDGE_TYPE_NONE
        "shadow" -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        else -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
    }
    val winBg = if (subtitleBorderStyle.equals("opaque_box", true)) subtitleBackgroundColorArgb else Color.TRANSPARENT
    val styleFlags = (if (subtitleBold) Typeface.BOLD else 0) or (if (subtitleItalic) Typeface.ITALIC else 0)
    val typeface = Typeface.create(Typeface.SANS_SERIF, styleFlags)
    sv.setStyle(
        CaptionStyleCompat(
            subtitleTextColorArgb,
            winBg,
            Color.TRANSPARENT,
            edgeType,
            subtitleBorderColorArgb,
            typeface
        )
    )
    val scaledSp = (subtitleFontSize * 0.42f * subtitleScale.toFloat()).coerceIn(10f, 72f)
    sv.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, scaledSp)
    val secondaryIsImage = subtitlesVisibleFlag && isSecondaryImageSubtitle()
    val primaryIsAss = selectedPrimarySubId > 0 && isPrimaryUsingAssHandler()
    val bottomFraction = if (secondaryIsImage && primaryIsAss) {
        0.04f
    } else {
        ((100.0 - subtitlePosition) / 100.0).toFloat().coerceIn(0.02f, 0.85f)
    }
    sv.setBottomPaddingFraction(bottomFraction)
    if (externalSupTrackId > 0 && (externalSupTrackId == selectedPrimarySubId || externalSupTrackId == selectedSecondarySubId)) {
        lastSupWindowIdx = -2
        tickExternalSupOverlay(_currentPositionMs.value)
    } else if (latestEmbeddedCues.isNotEmpty()) {
        pushSubtitleViewCues(latestEmbeddedCues)
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.pushSubtitleViewCues(rawCues: List<Cue>, fromExternalSup: Boolean = false) {
    val sv = engineView?.subtitleView ?: return
    if (fromExternalSup) latestExtSupCues = rawCues
    if (!subtitlesVisibleFlag) {
        sv.setCues(emptyList())
        return
    }
    val primaryId = selectedPrimarySubId
    val primaryIsAss = primaryId > 0 && isPrimaryUsingAssHandler()
    val supId = externalSupTrackId
    val out = ArrayList<Cue>()
    // External .sup / .pgs file: primary stays at the bottom, secondary goes to the top (image subtitles can be moved).
    if (supId > 0 && supId == selectedSecondarySubId) {
        out += moveCuesToTop(latestExtSupCues)
    } else if (supId > 0 && supId == primaryId) {
        out += transformBitmapCuesForSettings(latestExtSupCues)
    }
    // Embedded track coming through ExoPlayer's single text slot.
    if (secondaryEmbeddedImageOwnsTextSlot()) {
        out += moveCuesToTop(latestEmbeddedCues)
    } else if (primaryId > 0 && !primaryIsAss && supId != primaryId) {
        out += transformBitmapCuesForSettings(latestEmbeddedCues)
    }
    sv.setCues(out)
}

/** Places secondary image (PGS / VobSub / DVB) cues at the top of the video, keeping their size (scaled like the primary). */
@OptIn(UnstableApi::class)
private fun ViauraPlayerController.moveCuesToTop(cues: List<Cue>): List<Cue> {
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
private fun ViauraPlayerController.transformBitmapCuesForSettings(cues: List<Cue>): List<Cue> {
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
private fun ViauraPlayerController.loadExternalSupTrack(ext: ExternalSubtitleEntry) {
    val view = engineView ?: return
    val ctx = view.context.applicationContext
    if (externalSupTrackId == ext.id && externalSupCues.isNotEmpty()) {
        lastSupWindowIdx = -2
        tickExternalSupOverlay(_currentPositionMs.value)
        return
    }
    externalSupTrackId = ext.id
    externalSupCues = emptyList()
    latestExtSupCues = emptyList()
    lastSupWindowIdx = -1
    playerScope.launch(Dispatchers.IO) {
        val localFile = ensureLocalSubtitleFile(ctx, ext) ?: return@launch
        val parsed = runCatching { parseExternalSupFile(localFile) }.getOrElse { emptyList() }
        if (isReleased || externalSupTrackId != ext.id) return@launch
        externalSupCues = parsed
        lastSupWindowIdx = -2
        mainHandler.post {
            if (!isReleased && (selectedPrimarySubId == ext.id || selectedSecondarySubId == ext.id)) {
                tickExternalSupOverlay(_currentPositionMs.value)
            }
        }
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.tickExternalSupOverlay(positionMs: Long) {
    if (externalSupTrackId <= 0 ||
        (externalSupTrackId != selectedPrimarySubId && externalSupTrackId != selectedSecondarySubId) ||
        !subtitlesVisibleFlag
    ) return
    val list = externalSupCues
    if (list.isEmpty()) return
    val targetMs = (positionMs - currentSubtitleDelayMs).coerceAtLeast(0L)
    var lo = 0
    var hi = list.size - 1
    var foundIdx = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val w = list[mid]
        when {
            targetMs < w.startMs -> hi = mid - 1
            targetMs >= w.endMs -> lo = mid + 1
            else -> {
                foundIdx = mid
                break
            }
        }
    }
    if (foundIdx == lastSupWindowIdx) return
    lastSupWindowIdx = foundIdx
    val rawCues = if (foundIdx >= 0) list[foundIdx].cues else emptyList()
    pushSubtitleViewCues(rawCues, fromExternalSup = true)
}

internal fun ViauraPlayerController.addExternalSubtitleImpl(
    filePath: String,
    context: Context?,
    originalName: String?,
    select: Boolean
): Int? {
    val isStream = filePath.startsWith("http://", true) || filePath.startsWith("https://", true)
    val file = if (!isStream) File(filePath) else null
    if (!isStream && (file == null || !file.isFile || file.length() == 0L)) return null

    val origTitle = originalName?.ifBlank { null } ?: file?.name ?: "Online Subtitle"
    val existing = externalSubtitles.firstOrNull {
        it.path == filePath || it.title.equals(origTitle, ignoreCase = true)
    }
    if (existing != null) {
        if (select) setSubtitleTrackImpl(existing.id)
        return existing.id
    }

    val id = nextExternalTrackId.incrementAndGet()
    val isAss = filePath.substringBefore('?').lowercase().let { it.endsWith(".ass") || it.endsWith(".ssa") }
    val isPgs = isSupSubtitleFile(filePath, origTitle)
    val isBuiltIn = builtInSubtitleNames.contains(origTitle)
    val entry = ExternalSubtitleEntry(
        id = id,
        path = filePath,
        title = origTitle,
        language = "",
        isAss = isAss,
        isBuiltIn = isBuiltIn,
        isPgs = isPgs
    )
    externalSubtitles.add(entry)
    subtitleTrackSourcePaths[id] = filePath

    mainHandler.post {
        if (!isReleased) {
            refreshTracksAndChaptersImpl()
            if (select) {
                selectSubtitleTracksAtomicImpl(id, selectedSecondarySubId)
            }
        }
    }
    return id
}

internal fun ViauraPlayerController.reloadExternalSubtitleSourceImpl(
    filePath: String,
    originalName: String?,
    context: Context?,
    trackId: Int
) {
    val resolvedId = if (trackId > 0) trackId else externalSubtitles.firstOrNull {
        it.path == filePath || (!originalName.isNullOrBlank() && it.title.equals(originalName, true))
    }?.id ?: 0
    if (resolvedId > 0) reloadExternalSubtitleSourceImpl(resolvedId)
}

internal fun ViauraPlayerController.reloadExternalSubtitleSourceImpl(trackId: Int) {
    val ext = externalSubtitles.firstOrNull { it.id == trackId } ?: return
    if (ext.isPgs) {
        externalSupTrackId = 0
        externalSupCues = emptyList()
        if (selectedPrimarySubId == trackId || selectedSecondarySubId == trackId) loadExternalSupTrack(ext)
        return
    }
    if (selectedPrimarySubId == trackId) {
        loadExternalTrackIntoAssHandler(ext, isSecondary = false)
    } else if (selectedSecondarySubId == trackId) {
        loadExternalTrackIntoAssHandler(ext, isSecondary = true)
    }
}

internal fun ViauraPlayerController.removeSubtitleTrackImpl(trackId: Int) {
    externalSubtitles.removeAll { it.id == trackId }
    subtitleTrackSourcePaths.remove(trackId)
    if (selectedPrimarySubId == trackId) {
        selectSubtitleTracksAtomicImpl(0, selectedSecondarySubId)
    } else if (selectedSecondarySubId == trackId) {
        selectSubtitleTracksAtomicImpl(selectedPrimarySubId, 0)
    } else {
        mainHandler.post { if (!isReleased) refreshTracksAndChaptersImpl() }
    }
}

internal fun ViauraPlayerController.setRawSubtitleEditorEnabledImpl(enabled: Boolean) {
    if (rawEditorEnabled == enabled) return
    rawEditorEnabled = enabled
    if (!enabled) rawPreview = null
    mainHandler.post { if (!isReleased) syncActivePrimarySubtitle() }
}

internal fun ViauraPlayerController.setRawSubtitlePreviewImpl(key: String?, text: String?) {
    val next = if (key != null && text != null) key to text else null
    if (rawPreview == next) return
    rawPreview = next
    val id = selectedPrimarySubId
    if (id > 0) {
        if (text != null) {
            rawOverrides[id] = text
        } else {
            rawOverrides.remove(id)
        }
        preloadedAssTrackIds.remove(id)
        mainHandler.post { if (!isReleased) syncActivePrimarySubtitle() }
    }
}

internal suspend fun ViauraPlayerController.readRawSubtitleSourceImpl(context: Context, trackId: Int): RawSubtitleSource? =
    withContext(Dispatchers.IO) {
        val ext = externalSubtitles.firstOrNull { it.id == trackId }
        if (ext != null) {
            if (ext.isPgs) return@withContext null
            val f = ensureLocalSubtitleFile(context.applicationContext, ext) ?: return@withContext null
            val text = f.readText(Charsets.UTF_8)
            return@withContext RawSubtitleSource(
                key = AssStyleKey(ext.path, ext.title),
                title = ext.title,
                text = text,
                extension = f.extension.ifBlank { "srt" },
                isAss = ext.isAss
            )
        }
        val track = _subtitleTracks.value.firstOrNull { it.id == trackId } ?: return@withContext null
        if (isImageSubtitleCodec(track.codec)) {
            return@withContext null
        }
        val cached = extractedEmbeddedSubCache[trackId]
        if (!cached.isNullOrBlank()) {
            val isAssCached = cached.contains("[Script Info]", true)
            val extCached = when {
                isAssCached -> "ass"
                cached.trimStart().startsWith("WEBVTT", true) -> "vtt"
                else -> "srt"
            }
            return@withContext RawSubtitleSource(
                key = "emb_$trackId",
                title = track.title,
                text = cached,
                extension = extCached,
                isAss = isAssCached
            )
        }
        val videoFile = currentFilePath?.let(::File)?.takeIf { it.isFile }
        val extracted = videoFile?.let { extractEmbeddedSubtitleToTemp(context.applicationContext, it, track) }
        val text = extracted?.readText(Charsets.UTF_8)?.takeIf { it.isNotBlank() } ?: run {
            val binding = exoTrackMapping[trackId]
            val fmt = if (binding != null) {
                exoPlayer?.currentTracks?.groups?.getOrNull(binding.groupIndex)?.getTrackFormat(binding.trackIndex)
            } else null
            if (fmt != null) {
                engineView?.primaryAssHandler?.let { h ->
                    h.exportCapturedTrackScript(fmt) ?: h.getTrackHeaderText(fmt)
                }
            } else null
        } ?: return@withContext null
        if (text.isNotBlank() && extracted != null) extractedEmbeddedSubCache[trackId] = text
        val isAssText = text.contains("[Script Info]", true) || exoTrackMapping[trackId]?.isAss == true
        RawSubtitleSource(
            key = "emb_$trackId",
            title = track.title,
            text = text,
            extension = extracted?.extension?.ifBlank { null } ?: if (isAssText) "ass" else "srt",
            isAss = isAssText
        )
    }

internal fun ViauraPlayerController.setAdvancedAssStateImpl(enabled: Boolean, overridesJson: String) {
    if (advancedAssEnabled == enabled && advancedAssOverridesJson == overridesJson) return
    advancedAssEnabled = enabled
    advancedAssOverridesJson = overridesJson
    SubtitleFontManager.preservePerStyleFontsOnAss = enabled
    val id = selectedPrimarySubId
    if (id > 0 && extractedEmbeddedSubCache.containsKey(id) && preloadedAssTrackIds.contains(id)) {
        val view = engineView
        val trackObj = _subtitleTracks.value.firstOrNull { it.id == id }
        val binding = exoTrackMapping[id]
        if (view != null && binding != null) {
            preloadLocalMkvTrackAsync(view.context, id, trackObj, binding.isAss, immediate = true)
            mainHandler.post { if (!isReleased) pushAssStyleOverrideNow() }
            return
        }
    }
    mainHandler.post {
        if (!isReleased) {
            syncActivePrimarySubtitle()
            syncActiveSecondarySubtitle()
        }
    }
}

internal suspend fun ViauraPlayerController.readAdvancedAssSourceImpl(context: Context, trackId: Int): AdvancedAssSource? =
    withContext(Dispatchers.IO) {
        val raw = readRawSubtitleSourceImpl(context, trackId) ?: return@withContext null
        if (!raw.isAss) return@withContext null
        AdvancedAssSource(key = raw.key, title = raw.title, text = raw.text)
    }

internal fun ViauraPlayerController.onGoogleFontsInstalledImpl() {
    val view = engineView
    if (view != null) {
        view.primaryAssHandler.reloadFonts()
        view.secondaryAssHandler.reloadFonts()
    }
    preloadedAssTrackIds.clear()
    preparedSubtitleSources.clear()
    mainHandler.post {
        if (!isReleased) {
            if (selectedPrimarySubId > 0) syncActivePrimarySubtitle()
            if (selectedSecondarySubId > 0) syncActiveSecondarySubtitle()
        }
    }
}

internal suspend fun ViauraPlayerController.translateSubtitleTrackImpl(
    context: Context,
    trackId: Int,
    settings: AiFeaturesSettings,
    targetLanguageLabel: String,
    onProgress: (SubtitleTranslationService.TranslationProgress) -> Unit
): Result<Int> = withContext(Dispatchers.IO) {
    val track = _subtitleTracks.value.firstOrNull { it.id == trackId }
        ?: return@withContext Result.failure(IllegalArgumentException("Subtitle track not found"))

    val sourceFile = subtitleTrackSourcePaths[trackId]?.let(::File)?.takeIf { it.isFile }
    val videoFile = currentFilePath?.let(::File)
    val source = sourceFile ?: run {
        if (videoFile == null || !videoFile.isFile) {
            return@withContext Result.failure(IllegalStateException("Embedded subtitle source video is unavailable"))
        }
        extractEmbeddedSubtitleToTemp(context, videoFile, track)
            ?: return@withContext Result.failure(IllegalStateException("Could not extract the selected embedded subtitle track"))
    }

    val target = TranslateLanguages.ALL.firstOrNull { it.code == settings.translateLanguageCode }
        ?: return@withContext Result.failure(IllegalArgumentException("Unsupported target language"))

    val safeBase = source.nameWithoutExtension.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val targetDir = File(context.filesDir, "translated_subtitles").apply { mkdirs() }
    val output = File(targetDir, "${safeBase}.${target.code.replace("-", "_")}.${source.extension.ifBlank { "srt" }}")

    val result = SubtitleTranslationService.translateFile(
        context = context,
        sourceFile = source,
        destinationFile = output,
        settings = settings,
        onProgress = onProgress
    ).getOrElse { return@withContext Result.failure(it) }

    SubtitleTranslationService.validateTranslatedSubtitle(source, result.file)
        .getOrElse { return@withContext Result.failure(it) }

    val originalTitle = track.title.ifBlank { "Subtitle $trackId" }
    val translatedTitle = "$originalTitle • ${target.label}"
    val newTrackId = addExternalSubtitleImpl(
        filePath = result.file.absolutePath,
        context = context,
        originalName = translatedTitle,
        select = false
    ) ?: return@withContext Result.failure(IllegalStateException("Translated subtitle could not be loaded into the player"))

    Result.success(newTrackId)
}
