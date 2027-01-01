package com.example.ui.screens

import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.TrackTranslationStatus
import com.example.ai.TranslateLanguages
import com.example.subtitles.generate.GenerateSubtitleRequest
import com.example.subtitles.generate.GeneratedSubtitleRecord
import com.example.subtitles.generate.GeneratedSubtitleStore
import com.example.subtitles.generate.TinyAsrSubtitleGenerator
import com.example.subtitles.generate.TrackGenerationStatus
import com.example.player.AudioLanguageMatcher
import com.example.player.PlayerMediaTrack
import com.example.util.CustomSubtitlePersistenceManager
import com.example.util.SavedSubtitleRef
import com.example.util.SubtitleSessionMemory
import com.example.util.VideoAudioSelectionMemory
import com.example.util.VideoSubtitleSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Per-video audio & subtitle track memory, uploaded subtitle restoration/import,
 * and subtitle AI translation helpers for VideoPlayerScreenState.
 * Feature: Video Player Track & Subtitle Memory. Entry point: VideoPlayerScreen (player/screen/VideoPlayerScreenHost.kt).
 * Documented in: brain/categories/player-video.md.
 */

internal fun toSavedSubtitleRef(track: PlayerMediaTrack?, allTracks: List<PlayerMediaTrack>): SavedSubtitleRef? {
    if (track == null) return null
    return if (track.isExternal) {
        SavedSubtitleRef(
            kind = CustomSubtitlePersistenceManager.KIND_UPLOADED,
            name = track.originalFilename.ifBlank { track.title },
            language = track.language,
            index = -1
        )
    } else {
        SavedSubtitleRef(
            kind = CustomSubtitlePersistenceManager.KIND_EMBEDDED,
            name = track.title,
            language = track.language,
            index = allTracks.filter { !it.isExternal }.indexOfFirst { it.id == track.id }
        )
    }
}

/** Remembers the manual audio choice for this video and its track number for the next video. */
internal fun VideoPlayerScreenState.saveAudioSelection(trackId: Int) {
    val vid = currentVideo ?: return
    val tracks = controller.audioTracks.value
    val track = tracks.firstOrNull { it.id == trackId } ?: return
    VideoAudioSelectionMemory.save(
        context = context,
        path = vid.path,
        videoId = vid.id,
        uriString = vid.uri.toString(),
        title = vid.displayName,
        track = track,
        allTracks = tracks
    )
    // Same language for the other episodes of THIS folder only.
    VideoAudioSelectionMemory.saveForFolder(context, vid.path, track)
}

/** Remembers the main + 2nd subtitle of the CURRENT video only (0 = nothing selected). */
internal fun VideoPlayerScreenState.saveSubtitleSelection(
    primaryId: Int,
    secondaryId: Int = controller.secondarySubtitleTrackId.value,
    targetVideo: VideoItem? = currentVideo,
    tracksSnapshot: List<PlayerMediaTrack> = controller.subtitleTracks.value.ifEmpty { realSubtitleTracks }
) {
    val vid = targetVideo ?: return
    val selection = VideoSubtitleSelection(
        primary = toSavedSubtitleRef(tracksSnapshot.firstOrNull { primaryId > 0 && it.id == primaryId }, tracksSnapshot),
        secondary = toSavedSubtitleRef(tracksSnapshot.firstOrNull { secondaryId > 0 && it.id == secondaryId }, tracksSnapshot)
    )
    CustomSubtitlePersistenceManager.saveSubtitleSelection(
        context = context,
        path = vid.path,
        videoId = vid.id,
        uriString = vid.uri.toString(),
        title = vid.displayName,
        selection = selection
    )
}

internal fun resolveSavedSubtitle(
    ref: SavedSubtitleRef?,
    tracks: List<PlayerMediaTrack>,
    excludedTrackId: Int = 0
): PlayerMediaTrack? {
    if (ref == null) return null
    val candidates = if (excludedTrackId > 0) tracks.filter { it.id != excludedTrackId } else tracks
    return if (ref.kind == CustomSubtitlePersistenceManager.KIND_UPLOADED) {
        val wanted = ref.name.trim()
        val wantedBase = wanted.substringBeforeLast('.', wanted).trim()
        candidates.firstOrNull { t ->
            t.isExternal && (
                t.originalFilename.equals(wanted, ignoreCase = true) ||
                t.title.equals(wanted, ignoreCase = true) ||
                File(t.originalFilename).name.equals(wanted, ignoreCase = true) ||
                File(t.title).name.equals(wanted, ignoreCase = true)
            )
        } ?: candidates.firstOrNull { t ->
            val n = t.originalFilename.ifBlank { t.title }.trim()
            val nBase = n.substringBeforeLast('.', n).trim()
            t.isExternal && (
                n.equals(wantedBase, ignoreCase = true) ||
                nBase.equals(wantedBase, ignoreCase = true) ||
                n.contains(wantedBase, ignoreCase = true) ||
                wanted.contains(nBase, ignoreCase = true)
            )
        } ?: candidates.firstOrNull { t ->
            // Fallback only when a single uploaded subtitle remains
            t.isExternal && candidates.count { it.isExternal } == 1
        }
    } else {
        val embedded = candidates.filter { !it.isExternal }
        embedded.firstOrNull { it.title == ref.name && it.language.equals(ref.language, ignoreCase = true) }
            ?: embedded.firstOrNull { it.title == ref.name }
            ?: embedded.getOrNull(ref.index)
            ?: ref.language.takeIf { it.isNotBlank() }?.let { lang ->
                embedded.firstOrNull { it.language.equals(lang, ignoreCase = true) }
            }
    }
}

internal fun VideoPlayerScreenState.selectSubtitleTracks(
    primaryId: Int,
    secondaryId: Int,
    notify: Boolean = true,
    persist: Boolean = true,
    rememberTrackChoice: Boolean = notify
) {
    // Enforce the atomic state machine:
    // If primary is unselected (<= 0) but secondary exists (> 0),
    // secondary is automatically and immediately promoted to Primary!
    val (finalPrimaryId, finalSecondaryId) = if (primaryId <= 0 && secondaryId > 0) {
        secondaryId to 0
    } else {
        primaryId to if (secondaryId > 0 && secondaryId != primaryId) secondaryId else 0
    }

    val allTracksBeforeSwitch = controller.subtitleTracks.value.ifEmpty { realSubtitleTracks }
    val outgoingPrimaryId = selectedSubtitleTrackId
    if (outgoingPrimaryId > 0 && outgoingPrimaryId != finalPrimaryId) {
        val outgoingPrimaryTrack = allTracksBeforeSwitch.firstOrNull { it.id == outgoingPrimaryId }
        if (outgoingPrimaryTrack != null) {
            com.example.player.TrackSubtitleStyleMemory.save(
                context = context,
                videoPath = currentVideo?.path,
                videoId = currentVideo?.id ?: 0L,
                track = outgoingPrimaryTrack,
                settings = liveSubtitleSettings
            )
        }
    }

    selectedSubtitleTrackId = finalPrimaryId
    if (finalPrimaryId > 0) {
        lastTouchedSubtitleTrackId = finalPrimaryId
    } else if (finalSecondaryId > 0) {
        lastTouchedSubtitleTrackId = finalSecondaryId
    }

    val hasAny = finalPrimaryId > 0 || finalSecondaryId > 0
    isSubtitleVisible = hasAny
    if (rememberTrackChoice || hasAny) {
        SubtitleSessionMemory.setSubtitlesEnabled(hasAny)
    }

    controller.selectSubtitleTracksAtomic(finalPrimaryId, finalSecondaryId)

    val allTracksForStyles = controller.subtitleTracks.value.ifEmpty { realSubtitleTracks }
    val baseDefaults = com.example.ui.state.PlayerSettings.load(context)
    if (finalPrimaryId > 0) {
        val primaryTrackForStyle = allTracksForStyles.firstOrNull { it.id == finalPrimaryId }
        if (primaryTrackForStyle != null) {
            val loadedPrimaryStyle = if (com.example.player.isNormalSubtitleTrack(primaryTrackForStyle, controller)) {
                // Normal subtitles (SRT/VTT/etc.) always inherit the global normal subtitle settings across episodes
                baseDefaults
            } else {
                val trackStyle = com.example.player.TrackSubtitleStyleMemory.load(
                    context = context,
                    videoPath = currentVideo?.path,
                    videoId = currentVideo?.id ?: 0L,
                    track = primaryTrackForStyle,
                    baseDefaults = baseDefaults
                )
                if (com.example.player.isNativeAssSubtitleTrack(primaryTrackForStyle) && trackStyle.overrideAssSsaSubtitles) {
                    com.example.player.mergeNormalSubtitleStyleFields(trackStyle, baseDefaults)
                } else {
                    trackStyle
                }
            }
            liveSubtitleSettings = loadedPrimaryStyle
            subtitleScale = loadedPrimaryStyle.subtitleScale
            subtitlePosition = loadedPrimaryStyle.subtitlePosition
            applySubtitleAppearanceDirect(loadedPrimaryStyle)
        }
    }
    if (finalSecondaryId > 0) {
        val secondaryTrackForStyle = allTracksForStyles.firstOrNull { it.id == finalSecondaryId }
        if (secondaryTrackForStyle != null) {
            controller.applySecondarySubtitleAppearance(
                context = context,
                videoPath = currentVideo?.path,
                videoId = currentVideo?.id ?: 0L,
                secondaryTrack = secondaryTrackForStyle,
                baseDefaults = baseDefaults
            )
        }
    }

    if (finalPrimaryId > 0) {
        val selectedTrack = controller.subtitleTracks.value.firstOrNull { it.id == finalPrimaryId }
        if (selectedTrack != null) {
            // An uploaded (external) track is stored together with the others in the background step below.
            if (!selectedTrack.isExternal) {
                val embedded = controller.subtitleTracks.value.filter { !it.isExternal }
                val idx = embedded.indexOfFirst { it.id == finalPrimaryId }
                val trackNum = if (idx >= 0) idx + 1 else finalPrimaryId
                if (rememberTrackChoice) SubtitleSessionMemory.setPreferredTrack(trackNum, finalPrimaryId)
                controller.preferredSubtitleTrackNumber = trackNum
            }
        }
        if (notify) {
            val subName = selectedTrack?.title ?: "Track $finalPrimaryId"
            showNotification("Primary Subtitle: $subName")
        }
    } else {
        controller.preferredSubtitleTrackNumber = 0
        if (rememberTrackChoice) SubtitleSessionMemory.setPreferredTrack(0, 0)
        if (notify && finalSecondaryId <= 0) {
            showNotification("Subtitles Off")
        }
    }

    // Restoring a remembered choice must never rewrite that memory (persist = false).
    if (!persist) return

    // User made an explicit choice: clear any stale pending restore so it never overrides this pick.
    pendingSavedSubtitleRestore = null
    pendingSavedSubtitleRestoreKey = null

    // Capture snapshots synchronously so rapid Next/Prev/Back cannot save to the wrong video.
    val targetVideoSnapshot = currentVideo
    val tracksSnapshot = controller.subtitleTracks.value.ifEmpty { realSubtitleTracks }
    persistSubtitleChoiceInBackground(coroutineScope, context, targetVideoSnapshot, tracksSnapshot, finalPrimaryId, finalSecondaryId) {
        saveSubtitleSelection(
            primaryId = finalPrimaryId,
            secondaryId = finalSecondaryId,
            targetVideo = targetVideoSnapshot,
            tracksSnapshot = tracksSnapshot
        )
    }
}

/** Re-applies the saved main / 2nd subtitle of this video (each one independently). */
internal fun VideoPlayerScreenState.applySavedSubtitleSelection(
    saved: VideoSubtitleSelection,
    loadKey: String? = lastLoadedVideoKey
) {
    val tracks = controller.subtitleTracks.value.ifEmpty { realSubtitleTracks }
    val primary = resolveSavedSubtitle(saved.primary, tracks)
    val secondary = resolveSavedSubtitle(saved.secondary, tracks, excludedTrackId = primary?.id ?: 0)
        ?.takeIf { it.id != primary?.id }
    val primId = primary?.id ?: 0
    val secId = secondary?.id ?: 0
    val unresolvedPrimary = saved.primary != null && primary == null
    val unresolvedSecondary = saved.secondary != null && secondary == null
    val unresolved = unresolvedPrimary || unresolvedSecondary
    if (unresolved) {
        pendingSavedSubtitleRestore = saved
        pendingSavedSubtitleRestoreKey = loadKey
    } else if (pendingSavedSubtitleRestoreKey == loadKey) {
        pendingSavedSubtitleRestore = null
    }
    if (unresolved && primId <= 0 && secId <= 0) return
    if (primId > 0 || secId > 0) {
        SubtitleSessionMemory.setSubtitlesEnabled(true)
    }
    selectSubtitleTracks(primId, secId, notify = false, persist = false)
}

/**
 * Restores the subtitles of a freshly loaded video. Runs as soon as xe has really opened the
 * file (not after guessed delays): every subtitle the user uploaded for this video is added
 * back to the upload section (never dropped), then the remembered selection of THIS video is
 * re-applied. [saved] == null means the user never chose anything for this video, so the
 * normal default selection applies.
 */
internal fun VideoPlayerScreenState.restoreSubtitlesForVideo(
    targetVideo: VideoItem,
    loadKey: String,
    saved: VideoSubtitleSelection?
) {
    coroutineScope.launch {
        try {
            val uploaded = withContext(Dispatchers.IO) {
                try {
                    CustomSubtitlePersistenceManager.getAttachedSubtitles(
                        context = context,
                        path = targetVideo.path,
                        videoId = targetVideo.id,
                        uriString = targetVideo.uri.toString(),
                        title = targetVideo.displayName
                    ).also { list ->
                        // Pick up edits the user made to the ORIGINAL file since last time
                        // (runs while the video is still opening, so it costs no extra wait).
                        for (sub in list) CustomSubtitlePersistenceManager.syncAttachedFromSource(context, sub)
                    }
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            val savedGenerated = withContext(Dispatchers.IO) {
                try {
                    GeneratedSubtitleStore.getForVideo(
                        context = context,
                        path = targetVideo.path,
                        videoId = targetVideo.id,
                        uriString = targetVideo.uri.toString(),
                        title = targetVideo.displayName
                    )
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            withContext(Dispatchers.IO) { controller.awaitFileLoaded(120000L) }
            if (lastLoadedVideoKey != loadKey) return@launch

            if (uploaded.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    for (sub in uploaded) {
                        if (File(sub.filePath).exists()) {
                            controller.addExternalSubtitle(
                                filePath = sub.filePath,
                                context = context,
                                originalName = sub.originalName,
                                // With a saved selection nothing is selected while adding;
                                // the saved choice is applied below.
                                select = saved == null && sub.isSelected
                            )
                        }
                    }
                }
            }
            if (savedGenerated.isNotEmpty()) {
                val restoredStatuses = LinkedHashMap<Int, TrackGenerationStatus>()
                withContext(Dispatchers.IO) {
                    for (rec in savedGenerated) {
                        val f = File(rec.filePath)
                        if (f.isFile && f.length() > 16L) {
                            val tid = controller.addExternalSubtitle(
                                filePath = f.absolutePath,
                                context = context,
                                originalName = rec.originalName.ifBlank { f.name },
                                select = false
                            )
                            if (tid != null && tid > 0) {
                                restoredStatuses[tid] = TrackGenerationStatus.Completed(
                                    languageLabel = rec.languageLabel,
                                    trackId = tid,
                                    cueCount = rec.cueCount
                                )
                            }
                        }
                    }
                }
                if (restoredStatuses.isNotEmpty() && lastLoadedVideoKey == loadKey) {
                    generationStatusByTrackId = generationStatusByTrackId + restoredStatuses
                }
            }
            // Wait until track discovery actually completes on Main so both embedded & external tracks exist.
            controller.refreshTracksAndChaptersAndAwait()
            if (lastLoadedVideoKey != loadKey) return@launch
            if (saved != null) {
                applySavedSubtitleSelection(saved, loadKey)
            } else {
                // A manual track-number choice carries over before any container default/forced flag.
                val sessionTrack = SubtitleSessionMemory.findMatchingTrackForNextEpisode(controller.subtitleTracks.value)
                if (!SubtitleSessionMemory.isSubtitlesEnabled || SubtitleSessionMemory.preferredTrackNumber == 0) {
                    selectSubtitleTracks(0, 0, notify = false, persist = false)
                    return@launch
                }
                if (sessionTrack != null) {
                    selectSubtitleTracks(sessionTrack.id, 0, notify = false, persist = false)
                    return@launch
                }
                // If no explicit selection was saved, check if an uploaded subtitle is active or was selected
                val activeUploadedTrack = controller.subtitleTracks.value.firstOrNull {
                    it.isExternal && uploaded.any { u -> u.isSelected && (u.originalName.equals(it.originalFilename, ignoreCase = true) || u.originalName.equals(it.title, ignoreCase = true)) }
                }
                if (activeUploadedTrack != null && activeUploadedTrack.id > 0) {
                    selectSubtitleTracks(activeUploadedTrack.id, 0, notify = false, persist = false)
                } else {
                    // Check if preferred subtitle language matches
                    // provider video: the language of Settings > Network > Media settings comes first
                    val mediaSubLang = if (pluginSession != null && com.example.util.NetworkSettings.mediaAutoSubtitle(context)) {
                        com.example.util.NetworkSettings.mediaLanguage(context)
                    } else ""
                    val preferred = (
                        (if (mediaSubLang.isNotBlank()) AudioLanguageMatcher.aliasesOf(mediaSubLang).toList() else emptyList()) +
                            uiState.playerSettings.preferredSubtitleLanguages
                                .split(',', ';')
                                .map { it.trim().lowercase() }
                                .filter { it.isNotBlank() }
                        )
                    val currentPath = targetVideo.path
                    val selectedOnly = uiState.playerSettings.applySubtitleLanguageToSelectedContentOnly
                    val appliesToCurrent = !selectedOnly ||
                        uiState.playerSettings.selectedSubtitleVideos.any { it.equals(currentPath, ignoreCase = true) } ||
                        uiState.playerSettings.selectedSubtitleFolders.any { folder ->
                            currentPath.equals(folder, ignoreCase = true) || currentPath.startsWith(folder.trimEnd(File.separatorChar) + File.separator)
                        }
                    val matchingLangTrack = if (preferred.isNotEmpty() && (appliesToCurrent || mediaSubLang.isNotBlank())) {
                        controller.subtitleTracks.value
                            .filter { track ->
                                val lang = track.language.lowercase()
                                preferred.any { pref -> lang == pref || lang.startsWith("$pref-") || lang.startsWith(pref) }
                            }
                            .maxByOrNull { track ->
                                var score = 0
                                if (track.isDefault) score += 20
                                if (track.isForced) score += if (uiState.playerSettings.subtitleSignsAndSongs) 35 else 10
                                if (uiState.playerSettings.subtitleSignsAndSongs && Regex("(?i)signs|songs|forced|narrative").containsMatchIn(track.title)) score += 40
                                if (preferred.any { pref -> track.language.lowercase() == pref }) score += 30
                                score
                            }
                            ?: if (uiState.playerSettings.subtitleSignsAndSongs) {
                                controller.subtitleTracks.value.maxByOrNull {
                                    (if (it.isForced) 40 else 0) +
                                        if (Regex("(?i)signs|songs|forced|narrative").containsMatchIn(it.title)) 35 else 0 +
                                        if (it.isDefault) 10 else 0
                                }?.takeIf { it.isForced || Regex("(?i)signs|songs|forced|narrative").containsMatchIn(it.title) }
                            } else null
                    } else {
                        // No app-level language preference: respect the MKV/container flags.
                        resolveContainerSubtitleFallback(controller.subtitleTracks.value)
                    }

                    if (matchingLangTrack != null && matchingLangTrack.id > 0) {
                        selectSubtitleTracks(matchingLangTrack.id, 0, notify = false, persist = false)
                    } else {
                        // User ne koi subtitle select nahi kiya:
                        // koi subtitle automatically select mat karo!
                        selectSubtitleTracks(0, 0, notify = false, persist = false)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        } finally {
            // Only release our own hold (a newer video load manages its own).
            if (lastLoadedVideoKey == loadKey) controller.releaseSubtitleAutoSelectHold()
        }
    }
}

// A newly uploaded / pasted subtitle becomes Primary and the subtitle that was Primary until
// now (embedded or uploaded) becomes Secondary. Any older Secondary is released, so the
// result is always exactly two tidy slots and a later tap on Secondary simply unselects it.
internal fun VideoPlayerScreenState.promoteNewSubtitleToPrimary(newTrackId: Int, previousPrimaryId: Int) {
    if (newTrackId <= 0) return
    val oldPrimary = if (previousPrimaryId > 0 && previousPrimaryId != newTrackId &&
        controller.subtitleTracks.value.any { it.id == previousPrimaryId }
    ) previousPrimaryId else 0
    selectSubtitleTracks(newTrackId, oldPrimary, notify = false)
}

// Persist an uploaded subtitle once per source and return the canonical private path.
// This keeps repeated select/unselect/select operations idempotent.
internal suspend fun VideoPlayerScreenState.attachUploadedSubtitle(
    filePath: String,
    originalName: String,
    sourcePath: String = "",
    sourceUri: String = ""
): String? {
    return CustomSubtitlePersistenceManager.addAttachedSubtitle(
        context = context,
        path = currentVideo?.path,
        videoId = currentVideo?.id ?: 0L,
        uriString = currentVideo?.uri?.toString(),
        title = currentVideo?.displayName,
        filePath = filePath,
        originalName = originalName,
        isSelected = true,
        sourcePath = sourcePath,
        sourceUri = sourceUri
    )
}

// Imports a subtitle file chosen in the in-app explorer. All file copying, font syncing and
// subtitle preparation run OFF the main thread (they used to run on it, which froze the UI and
// crashed the app for big / font-heavy subtitles). Any Throwable is reported instead of crashing.
// Returns true when the subtitle was attached.
internal suspend fun VideoPlayerScreenState.importSubtitleFileSafely(selectedFile: File): Boolean {
    val previousPrimaryId = controller.subtitleTracks.value.firstOrNull { it.isSelected }?.id ?: selectedSubtitleTrackId
    val targetId = withContext(Dispatchers.IO) {
        try {
            if (!selectedFile.exists() || !selectedFile.isFile || selectedFile.length() <= 0L) {
                return@withContext null
            }
            val persistentFile = CustomSubtitlePersistenceManager.persistSubtitleFromFile(context, selectedFile)
            val attachedPath = attachUploadedSubtitle(
                filePath = persistentFile.absolutePath,
                originalName = selectedFile.name,
                sourcePath = selectedFile.absolutePath
            ) ?: persistentFile.absolutePath
            val addedSubId = controller.addExternalSubtitle(
                attachedPath, context, originalName = selectedFile.name, select = true
            )
            addedSubId?.takeIf { it > 0 } ?: controller.subtitleTracks.value.lastOrNull()?.id ?: 0
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            android.util.Log.w("VideoPlayerScreen", "Subtitle import failed", t)
            null
        }
    } ?: return false
    if (targetId > 0) {
        promoteNewSubtitleToPrimary(targetId, previousPrimaryId)
    }
    return true
}

internal fun VideoPlayerScreenState.translateSubtitleTrackAction(sourceTrackId: Int) {
    if (translationStatusByTrackId[sourceTrackId] is TrackTranslationStatus.Translating) {
        // Already running translation for this track
    } else {
        val settings = AiFeaturesSettingsStore.load(context)
        if (!settings.hasUsableModel) {
            showNotification(
                if (settings.provider == com.example.ai.AiProvider.ANTIGRAVITY) "Install and sign in to Antigravity in Settings > Advanced > AI Features"
                else "Configure a usable API model or installed offline model first"
            )
        } else {
            val targetLang = TranslateLanguages.ALL.firstOrNull { it.code == settings.translateLanguageCode }?.label ?: settings.translateLanguageCode
            coroutineScope.launch {
                val startTime = System.currentTimeMillis()
                translationStatusByTrackId = translationStatusByTrackId +
                    (sourceTrackId to TrackTranslationStatus.Translating(0, null))

                val result = controller.translateSubtitleTrack(
                    context = context,
                    trackId = sourceTrackId,
                    settings = settings,
                    targetLanguageLabel = targetLang,
                    onProgress = { p ->
                        val percent = if (p.total == 0) 0 else ((p.completed * 100) / p.total).coerceIn(0, 100)
                        val elapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
                        val etaSeconds = if (percent in 1..99) {
                            val totalEstimateMs = elapsedMs / (percent / 100.0)
                            val remainingMs = (totalEstimateMs - elapsedMs).coerceAtLeast(0.0)
                            (remainingMs / 1000.0).toInt().coerceAtLeast(1)
                        } else null
                        translationStatusByTrackId = translationStatusByTrackId +
                            (sourceTrackId to TrackTranslationStatus.Translating(percent, etaSeconds))
                    }
                )
                result.fold(
                    onSuccess = { translatedTrackId ->
                        val status = TrackTranslationStatus.Completed(targetLang, translatedTrackId)
                        translationStatusByTrackId = translationStatusByTrackId + (translatedTrackId to status)
                        if (translatedTrackId != sourceTrackId) {
                            translationStatusByTrackId = translationStatusByTrackId - sourceTrackId
                        }
                        showNotification("Translated to $targetLang · ${com.example.ai.SubtitleTranslationMemory.lastRunSummary}")
                    },
                    onFailure = { error ->
                        val msg = error.localizedMessage ?: "Translation failed"
                        translationStatusByTrackId = translationStatusByTrackId +
                            (sourceTrackId to TrackTranslationStatus.Failed(msg))
                        showNotification("Translation failed: $msg")
                    }
                )
            }
        }
    }
}

internal fun VideoPlayerScreenState.cancelGenerateSubtitleAction() {
    val job = activeGenerateJob
    if (job != null && job.isActive) {
        job.cancel()
        activeGenerateJob = null
        val generatingIds = generationStatusByTrackId
            .filterValues { it is TrackGenerationStatus.Generating }
            .keys
        for (id in generatingIds) {
            controller.removeSubtitleTrack(id)
        }
        generationStatusByTrackId = generationStatusByTrackId - generatingIds
        showNotification("Subtitle generation cancelled")
    }
}

internal fun VideoPlayerScreenState.generateSubtitleTrackAction() {
    if (activeGenerateJob?.isActive == true ||
        generationStatusByTrackId.values.any { it is TrackGenerationStatus.Generating }
    ) {
        showNotification("Subtitle generation is already running")
        return
    }
    val video = currentVideo ?: run {
        showNotification("No video loaded")
        return
    }

    val videoDisplayName = video.displayName.ifBlank {
        video.path.substringAfterLast('/').ifBlank { "Generated Subtitle" }
    }
    val outputFile = TinyAsrSubtitleGenerator.buildOutputFileForVideo(context, videoDisplayName)

    // If a generated subtitle already exists for this video, cleanly replace it for re-transcription
    val existingGenIds = generationStatusByTrackId.keys.toList()
    for (oldId in existingGenIds) {
        controller.removeSubtitleTrack(oldId)
    }
    if (existingGenIds.isNotEmpty()) {
        generationStatusByTrackId = emptyMap()
    }
    GeneratedSubtitleStore.removeByPathOrName(
        context = context,
        filePath = outputFile.absolutePath,
        originalName = outputFile.name,
        deleteFile = true
    )

    TinyAsrSubtitleGenerator.createPlaceholderSrt(outputFile, TinyAsrSubtitleGenerator.cleanVideoBaseName(videoDisplayName))

    val previousPrimaryId = controller.subtitleTracks.value.firstOrNull { it.isSelected }?.id ?: selectedSubtitleTrackId
    val addedTrackId = controller.addExternalSubtitle(
        outputFile.absolutePath,
        context,
        originalName = outputFile.name,
        select = true
    ) ?: run {
        showNotification("Could not attach generated subtitle track")
        return
    }

    promoteNewSubtitleToPrimary(addedTrackId, previousPrimaryId)
    generationStatusByTrackId = generationStatusByTrackId +
        (addedTrackId to TrackGenerationStatus.Generating(0, null, "", 0, false))

    val audioOrdinal = realAudioTracks.indexOfFirst { it.id == selectedAudioTrackId }.coerceAtLeast(0)
    val selectedAudioLang = realAudioTracks.getOrNull(audioOrdinal)?.language.orEmpty()
    val request = GenerateSubtitleRequest(
        videoPath = video.path.takeIf { it.isNotBlank() },
        videoUri = video.uri,
        videoDisplayName = videoDisplayName,
        totalVideoDurationMs = maxOf(video.durationMs, durationMs),
        requestHeaders = networkRequestHeaders,
        selectedAudioOrdinal = audioOrdinal,
        selectedAudioLanguage = selectedAudioLang,
        targetOutputFile = outputFile,
        beamWidth = 4
    )

    showNotification("Generating subtitles...")
    activeGenerateJob = coroutineScope.launch {
        var finished = false
        try {
            val result = TinyAsrSubtitleGenerator.generate(
                context = context,
                request = request,
                onProgress = { percent, etaSec, langLabel, cueCount, isFinalizing, progressiveUpdated ->
                    withContext(Dispatchers.Main) {
                        // Monotonic guard: never overwrite Completed/Failed with Generating
                        if (!finished && generationStatusByTrackId[addedTrackId] !is TrackGenerationStatus.Completed) {
                            generationStatusByTrackId = generationStatusByTrackId + (
                                addedTrackId to TrackGenerationStatus.Generating(
                                    progressPercent = percent.coerceIn(0, 99),
                                    etaSeconds = etaSec,
                                    languageLabel = langLabel,
                                    cueCount = cueCount,
                                    isFinalizing = isFinalizing
                                )
                            )
                            if (progressiveUpdated) {
                                controller.reloadExternalSubtitleSource(addedTrackId)
                            }
                        }
                    }
                }
            )
            finished = true
            result.fold(
                onSuccess = { res ->
                    controller.reloadExternalSubtitleSource(addedTrackId)
                    generationStatusByTrackId = generationStatusByTrackId +
                        (addedTrackId to TrackGenerationStatus.Completed(res.languageLabel, addedTrackId, res.cueCount))
                    withContext(Dispatchers.IO) {
                        GeneratedSubtitleStore.save(
                            context,
                            GeneratedSubtitleRecord(
                                videoKey = GeneratedSubtitleStore.buildVideoKey(
                                    path = video.path,
                                    videoId = video.id,
                                    uriString = video.uri.toString(),
                                    title = video.displayName
                                ),
                                filePath = res.outputFile.absolutePath,
                                originalName = res.outputFile.name,
                                languageLabel = res.languageLabel,
                                cueCount = res.cueCount,
                                createdAtMs = System.currentTimeMillis()
                            )
                        )
                    }
                    saveSubtitleSelection(
                        primaryId = addedTrackId,
                        secondaryId = controller.secondarySubtitleTrackId.value.takeIf { it != addedTrackId } ?: 0
                    )
                    showNotification("Generated ${res.languageLabel} subtitles (${res.cueCount} lines)")
                },
                onFailure = { error ->
                    val msg = error.localizedMessage ?: "Subtitle generation failed"
                    generationStatusByTrackId = generationStatusByTrackId - addedTrackId
                    controller.removeSubtitleTrack(addedTrackId)
                    outputFile.delete()
                    showNotification(msg)
                }
            )
        } catch (e: CancellationException) {
            finished = true
            generationStatusByTrackId = generationStatusByTrackId - addedTrackId
            controller.removeSubtitleTrack(addedTrackId)
            outputFile.delete()
            throw e
        } finally {
            activeGenerateJob = null
        }
    }
}
