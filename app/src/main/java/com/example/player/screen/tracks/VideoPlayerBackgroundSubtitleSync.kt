package com.example.ui.screens

import android.content.Context
import com.example.ai.TrackTranslationStatus
import com.example.player.ViauraPlayerController
import com.example.player.translationSourceFile
import com.example.subtitles.generate.GeneratedSubtitleStore
import com.example.subtitles.generate.SubtitleBackgroundTasks
import com.example.subtitles.generate.SubtitleTask
import com.example.subtitles.generate.TinyAsrSubtitleGenerator
import com.example.subtitles.generate.TrackGenerationStatus
import com.example.subtitles.generate.TranslatedSubtitleStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Connects the open player to SubtitleBackgroundTasks and restores translated subtitles.
 * Feature: Video Player Track & Subtitle Memory. Entry point: restoreSubtitlesForVideo.
 */
internal fun subtitleTaskVideoKey(video: VideoItem): String =
    GeneratedSubtitleStore.buildVideoKey(video.path, video.id, video.uri.toString(), video.displayName)

/** The file to translate: the external file itself, or the embedded track extracted from the video. */
internal suspend fun ViauraPlayerController.resolveTranslationSource(context: Context, trackId: Int): File? =
    withContext(Dispatchers.IO) { translationSourceFile(context, trackId) }

internal suspend fun VideoPlayerScreenState.restoreTranslatedSubtitles(video: VideoItem, loadKey: String) {
    val records = withContext(Dispatchers.IO) { TranslatedSubtitleStore.getForVideo(context, subtitleTaskVideoKey(video)) }
    for (record in records) {
        if (lastLoadedVideoKey != loadKey) return
        val trackId = withContext(Dispatchers.IO) {
            controller.addExternalSubtitle(record.filePath, context, originalName = record.title, select = false)
        } ?: continue
        translationStatusByTrackId = translationStatusByTrackId +
            (trackId to TrackTranslationStatus.Completed(record.languageLabel, trackId))
    }
}

/** Puts every task of this video into the player's state. Safe to call again and again. */
internal fun VideoPlayerScreenState.attachBackgroundSubtitleTasks(video: VideoItem, loadKey: String?) {
    if (lastLoadedVideoKey != loadKey) return
    val key = subtitleTaskVideoKey(video)
    SubtitleBackgroundTasks.tasks.value.values.filter { it.videoKey == key }.forEach { task ->
        if (task.isTranslation) applyTranslationTask(task) else applyGenerationTask(task)
    }
}

internal fun VideoPlayerScreenState.observeSubtitleTasks() {
    val video = currentVideo ?: return
    val loadKey = lastLoadedVideoKey
    subtitleTaskObserverJob?.cancel()
    subtitleTaskObserverJob = coroutineScope.launch {
        SubtitleBackgroundTasks.tasks.collect { attachBackgroundSubtitleTasks(video, loadKey) }
    }
}

private fun VideoPlayerScreenState.applyGenerationTask(task: SubtitleTask) {
    val file = task.outputPath?.let(::File) ?: return
    val error = task.error
    if (error != null) {
        val stale = generationStatusByTrackId.filterValues { it is TrackGenerationStatus.Generating }.keys
        stale.forEach { controller.removeSubtitleTrack(it) }
        generationStatusByTrackId = generationStatusByTrackId - stale
        SubtitleBackgroundTasks.consume(task.id)
        showNotification(error)
        return
    }
    if (!file.isFile) {
        TinyAsrSubtitleGenerator.createPlaceholderSrt(file, file.nameWithoutExtension)
    }
    // Returns the existing id when the track is already loaded.
    val trackId = controller.addExternalSubtitle(file.absolutePath, context, originalName = task.sourceTitle, select = false) ?: return
    val previous = generationStatusByTrackId[trackId]
    val status = if (task.done) {
        TrackGenerationStatus.Completed(task.languageLabel, trackId, task.cueCount)
    } else {
        TrackGenerationStatus.Generating(task.percent, task.etaSeconds, task.languageLabel, task.cueCount, task.isFinalizing)
    }
    if (previous != status) generationStatusByTrackId = generationStatusByTrackId + (trackId to status)
    if (subtitleTaskRevisions.put(trackId, task.revision) != task.revision) {
        controller.reloadExternalSubtitleSource(trackId)
    }
    if (task.done) {
        SubtitleBackgroundTasks.consume(task.id)
        showNotification("Generated ${task.languageLabel} subtitles (${task.cueCount} lines)")
    }
}

private fun VideoPlayerScreenState.applyTranslationTask(task: SubtitleTask) {
    val tracks = controller.subtitleTracks.value.ifEmpty { realSubtitleTracks }
    val sourceId = tracks.firstOrNull { it.title == task.sourceTitle }?.id
    val tempId = tracks.firstOrNull {
        it.isExternal && it.title == task.resultTitle && translationStatusByTrackId[it.id] is TrackTranslationStatus.Translating
    }?.id ?: tracks.firstOrNull {
        it.isExternal && it.title == task.resultTitle && it.id != sourceId &&
            TranslatedSubtitleStore.getForVideo(context, task.videoKey).none { rec -> rec.title == it.title }
    }?.id
    val error = task.error
    val placeholderFile = task.placeholderPath?.let(::File)
    // The source may itself be an earlier translation: it must stay in "Translated Subtitles".
    val sourceRecord = TranslatedSubtitleStore.getForVideo(context, task.videoKey)
        .firstOrNull { it.title == task.sourceTitle }
    fun keptStatuses(map: Map<Int, TrackTranslationStatus>): Map<Int, TrackTranslationStatus> = when {
        sourceId == null -> map
        sourceRecord != null -> map + (sourceId to TrackTranslationStatus.Completed(sourceRecord.languageLabel, sourceId))
        else -> map
    }
    if (error != null) {
        var statuses = keptStatuses(translationStatusByTrackId)
        if (tempId != null) {
            controller.removeSubtitleTrack(tempId)
            statuses = statuses - tempId
        }
        placeholderFile?.delete()
        translationStatusByTrackId = statuses
        SubtitleBackgroundTasks.consume(task.id)
        showNotification("Translation failed: $error")
        return
    }
    val output = task.outputPath
    if (task.done && output != null) {
        if (tempId != null) controller.removeSubtitleTrack(tempId)
        placeholderFile?.delete()
        val newId = controller.addExternalSubtitle(output, context, originalName = task.resultTitle, select = false) ?: return
        var statuses = translationStatusByTrackId
        if (tempId != null) statuses = statuses - tempId
        if (sourceId != null && sourceId != newId) statuses = keptStatuses(statuses)
        translationStatusByTrackId = statuses + (newId to TrackTranslationStatus.Completed(task.languageLabel, newId))
        controller.reloadExternalSubtitleSource(newId)
        SubtitleBackgroundTasks.consume(task.id)
        showNotification("Translated to ${task.languageLabel}")
    } else {
        // Ensure the temporary row exists even if the player was closed and reopened mid-translation.
        val activeTempId = tempId ?: placeholderFile?.let { file ->
            if (!file.isFile) SubtitleBackgroundTasks.writePlaceholderSrt(file, task.resultTitle)
            controller.addExternalSubtitle(file.absolutePath, context, originalName = task.resultTitle, select = false)
        }
        if (activeTempId != null) {
            val status = TrackTranslationStatus.Translating(task.percent, task.etaSeconds)
            if (translationStatusByTrackId[activeTempId] != status) {
                translationStatusByTrackId = translationStatusByTrackId + (activeTempId to status)
            }
        }
    }
}
