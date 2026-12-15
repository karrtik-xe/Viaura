package com.example.ui.screens

import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.TrackTranslationStatus
import com.example.ai.TranslateLanguages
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
    secondaryId: Int = controller.secondarySubtitleTrackId.value
) {
    val vid = currentVideo ?: return
    val tracks = controller.subtitleTracks.value
    val selection = VideoSubtitleSelection(
        primary = toSavedSubtitleRef(tracks.firstOrNull { primaryId > 0 && it.id == primaryId }, tracks),
        secondary = toSavedSubtitleRef(tracks.firstOrNull { secondaryId > 0 && it.id == secondaryId }, tracks)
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

internal fun resolveSavedSubtitle(ref: SavedSubtitleRef?, tracks: List<PlayerMediaTrack>): PlayerMediaTrack? {
    if (ref == null) return null
    return if (ref.kind == CustomSubtitlePersistenceManager.KIND_UPLOADED) {
        val wanted = ref.name.trim()
        val wantedBase = wanted.substringBeforeLast('.', wanted).trim()
        tracks.firstOrNull { t ->
            t.isExternal && (
                t.originalFilename.equals(wanted, ignoreCase = true) ||
                t.title.equals(wanted, ignoreCase = true) ||
                File(t.originalFilename).name.equals(wanted, ignoreCase = true) ||
                File(t.title).name.equals(wanted, ignoreCase = true)
            )
        } ?: tracks.firstOrNull { t ->
            val n = t.originalFilename.ifBlank { t.title }.trim()
            val nBase = n.substringBeforeLast('.', n).trim()
            t.isExternal && (
                n.equals(wantedBase, ignoreCase = true) ||
                nBase.equals(wantedBase, ignoreCase = true) ||
                n.contains(wantedBase, ignoreCase = true) ||
                wanted.contains(nBase, ignoreCase = true)
            )
        } ?: tracks.firstOrNull { t ->
            // If only one external subtitle track is present and this ref is for an uploaded subtitle, resolve it!
            t.isExternal
        }
    } else {
        val embedded = tracks.filter { !it.isExternal }
        embedded.firstOrNull { it.title == ref.name && it.language.equals(ref.language, ignoreCase = true) }
            ?: embedded.firstOrNull { it.title == ref.name }
            ?: embedded.getOrNull(ref.index)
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
    if (rememberTrackChoice) SubtitleSessionMemory.setSubtitlesEnabled(hasAny)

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

    // Stored in the background (never on the UI thread), one choice after the other.
    persistSubtitleChoiceInBackground(coroutineScope, context, currentVideo, controller.subtitleTracks.value, finalPrimaryId, finalSecondaryId) {
        saveSubtitleSelection(primaryId = finalPrimaryId, secondaryId = finalSecondaryId)
    }
}

/** Re-applies the saved main / 2nd subtitle of this video (each one independently). */
internal fun VideoPlayerScreenState.applySavedSubtitleSelection(saved: VideoSubtitleSelection) {
    val tracks = controller.subtitleTracks.value
    val primary = resolveSavedSubtitle(saved.primary, tracks)
    val secondary = resolveSavedSubtitle(saved.secondary, tracks)?.takeIf { it.id != primary?.id }
    val primId = primary?.id ?: 0
    val secId = secondary?.id ?: 0
    // A remembered track that can't be found right now (not loaded yet) must NOT be turned
    // into "Subtitles Off" and saved over the user's real choice: keep the memory intact.
    val unresolved = (saved.primary != null && primary == null) || (saved.secondary != null && secondary == null)
    if (unresolved && primId <= 0 && secId <= 0) return
    selectSubtitleTracks(primId, secId, notify = false, persist = !unresolved)
}

/**
 * Restores the subtitles of a freshly loaded video. Runs as soon as mpv has really opened the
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
            withContext(Dispatchers.IO) { controller.awaitFileLoaded(120000L) }
            if (lastLoadedVideoKey != loadKey) return@launch

            if (uiState.playerSettings.autoLoadExternalSubtitles && uiState.playerSettings.detectSubtitlesByFilename) {
                val videoFile = File(targetVideo.path)
                val parent = videoFile.parentFile
                val base = videoFile.nameWithoutExtension.lowercase()
                val candidates = parent?.listFiles()?.filter { file ->
                    file.isFile && file.extension.lowercase() in setOf("srt", "ass", "ssa", "vtt", "ttml", "smi", "sub", "sup") &&
                        file.nameWithoutExtension.lowercase().startsWith(base)
                }.orEmpty()
                withContext(Dispatchers.IO) {
                    for (file in candidates) {
                        if (uploaded.none { it.filePath.equals(file.absolutePath, ignoreCase = true) }) {
                            controller.addExternalSubtitle(file.absolutePath, context, originalName = file.name, select = false)
                        }
                    }
                }
            }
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
            // Make sure the track list is up to date before resolving the saved choice.
            withContext(Dispatchers.IO) { controller.refreshTracksAndChapters() }
            if (lastLoadedVideoKey != loadKey) return@launch
            if (saved != null) {
                applySavedSubtitleSelection(saved)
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
            showNotification("Configure a usable API model or installed offline model first")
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
                        showNotification("Translated to $targetLang")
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
