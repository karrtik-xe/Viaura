package com.example.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.upstream.Allocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Discovers ExoPlayer audio & subtitle tracks (embedded + external + online audio),
 * switches audio tracks seamlessly, and navigates chapters & subtitle cues.
 * Feature: Media3 ExoPlayer Engine. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

@OptIn(UnstableApi::class)
internal suspend fun ViauraPlayerController.refreshTracksAndChaptersAndAwaitImpl() {
    withContext(Dispatchers.Main.immediate) {
        if (isReleased) return@withContext
        refreshTracksAndChaptersNow()
    }
}

@OptIn(UnstableApi::class)
internal fun ViauraPlayerController.refreshTracksAndChaptersImpl() {
    if (exoPlayer == null) return
    mainHandler.post {
        refreshTracksAndChaptersNow()
    }
}

@OptIn(UnstableApi::class)
private fun ViauraPlayerController.refreshTracksAndChaptersNow() {
    val p = exoPlayer ?: return
    if (isReleased) return
    val tracks = p.currentTracks
        val audioList = mutableListOf<PlayerMediaTrack>()
        val subList = mutableListOf<PlayerMediaTrack>()
        exoTrackMapping.clear()
        audioOverrideMap.clear()
        subOverrideMap.clear()

        var nextAudioId = 1
        var nextSubId = 1

        val activeExtSelected = externalAudios.any { it.id == selectedAudioTrackIdInternal || it.id == pendingSelectExternalAudioId }
        if (onlineStreamMode && onlineAudioSources.isNotEmpty()) {
            onlineAudioSources.forEachIndexed { idx, src ->
                val trackId = nextAudioId++
                val selected = !activeExtSelected && idx == onlineAudioSelectedIndex
                if (selected) selectedAudioTrackIdInternal = trackId
                audioList.add(
                    PlayerMediaTrack(
                        id = trackId,
                        type = "audio",
                        title = src.title.ifBlank { "Audio ${idx + 1}" },
                        language = src.language,
                        codec = "AAC/Opus",
                        isSelected = selected,
                        isExternal = false,
                        originalFilename = src.title
                    )
                )
            }
        }

        val groups = tracks.groups
        for (gIdx in 0 until groups.size) {
            val group = groups[gIdx]
            val type = group.type
            if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_TEXT) continue

            for (tIdx in 0 until group.length) {
                val fmt = group.getTrackFormat(tIdx)
                val isSelectedInExo = group.isTrackSelected(tIdx)
                val lang = fmt.language.orEmpty()
                val label = fmt.label.orEmpty()
                val mime = fmt.sampleMimeType.orEmpty()
                val isAss = isAssFormat(fmt)

                if (type == C.TRACK_TYPE_AUDIO) {
                    val matchedExtId = externalAudioGroupIds[group.mediaTrackGroup]
                    val extEntry = matchedExtId?.let { extId -> externalAudios.firstOrNull { it.id == extId } }
                    if (onlineStreamMode && onlineAudioSources.isNotEmpty() && extEntry == null) continue
                    val id = extEntry?.id ?: nextAudioId++
                    val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(tIdx))
                    audioOverrideMap[id] = override
                    exoTrackMapping[id] = XeTrackBinding(id, C.TRACK_TYPE_AUDIO, gIdx, tIdx, false)
                    val wantSelectExt = extEntry != null &&
                        !decoderPolicy.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO) &&
                        (pendingSelectExternalAudioId == id || selectedAudioTrackIdInternal == id)
                    if (wantSelectExt && !isSelectedInExo) {
                        p.trackSelectionParameters = p.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .addOverride(override)
                            .build()
                    }
                    if (wantSelectExt) {
                        pendingSelectExternalAudioId = 0
                    }
                    val finalSelected = wantSelectExt || (isSelectedInExo && !activeExtSelected)
                    if (finalSelected) selectedAudioTrackIdInternal = id
                    val flags = fmt.selectionFlags
                    val role = fmt.roleFlags
                    audioList.add(
                        PlayerMediaTrack(
                            id = id,
                            type = "audio",
                            title = extEntry?.title ?: label.ifBlank { lang.ifBlank { "Audio Track $id" } },
                            language = extEntry?.language?.ifBlank { lang } ?: lang,
                            codec = formatCodecLabel(mime),
                            isSelected = finalSelected,
                            isExternal = extEntry != null,
                            originalFilename = extEntry?.title.orEmpty(),
                            isDefault = (flags and C.SELECTION_FLAG_DEFAULT) != 0,
                            isForced = (flags and C.SELECTION_FLAG_FORCED) != 0,
                            isHearingImpaired = (role and C.ROLE_FLAG_CAPTION) != 0,
                            isVisualImpaired = (role and C.ROLE_FLAG_DESCRIBES_VIDEO) != 0,
                            isAudioCommentary = (role and C.ROLE_FLAG_COMMENTARY) != 0
                        )
                    )
                } else if (type == C.TRACK_TYPE_TEXT) {
                    val id = nextSubId++
                    val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(tIdx))
                    subOverrideMap[id] = override
                    exoTrackMapping[id] = XeTrackBinding(id, C.TRACK_TYPE_TEXT, gIdx, tIdx, isAss)
                    val flags = fmt.selectionFlags
                    val role = fmt.roleFlags
                    val selected = (selectedPrimarySubId == id) || (selectedPrimarySubId == 0 && !primarySubtitleDeselected && !holdSubtitleAutoSelect && isSelectedInExo)
                    if (selected && selectedPrimarySubId == 0) selectedPrimarySubId = id
                    subList.add(
                        PlayerMediaTrack(
                            id = id,
                            type = "sub",
                            title = label.ifBlank { lang.ifBlank { "Subtitle Track $id" } },
                            language = lang,
                            codec = formatCodecLabel(mime),
                            isSelected = selected,
                            isExternal = false,
                            isSecondarySelected = (selectedSecondarySubId == id),
                            isDefault = (flags and C.SELECTION_FLAG_DEFAULT) != 0,
                            isForced = (flags and C.SELECTION_FLAG_FORCED) != 0,
                            isHearingImpaired = (role and C.ROLE_FLAG_CAPTION) != 0,
                            isVisualImpaired = (role and C.ROLE_FLAG_DESCRIBES_VIDEO) != 0
                        )
                    )
                }
            }
        }

        // Append user-attached / plugin / translated external subtitles
        for (ext in externalSubtitles) {
            subList.add(
                PlayerMediaTrack(
                    id = ext.id,
                    type = "sub",
                    title = ext.title,
                    language = ext.language,
                    codec = when {
                        ext.isPgs -> "PGS"
                        ext.isAss -> "ASS"
                        else -> File(ext.path).extension.uppercase().ifBlank { "SRT" }
                    },
                    isSelected = (selectedPrimarySubId == ext.id),
                    isExternal = !ext.isBuiltIn,
                    originalFilename = ext.title,
                    isSecondarySelected = (selectedSecondarySubId == ext.id)
                )
            )
        }

        if (_audioTracks.value != audioList) _audioTracks.value = audioList
        if (_subtitleTracks.value != subList) _subtitleTracks.value = subList

        // Sync subtitle renderer only when needed (avoid re-applying TrackSelectionParameters on every callback)
        if (selectedPrimarySubId > 0) {
            val expectedKey = "$selectedPrimarySubId:$subtitlesVisibleFlag:${exoTrackMapping[selectedPrimarySubId]?.isAss == true}"
            if (lastSyncedPrimarySubKey != expectedKey) {
                syncActivePrimarySubtitle()
            }
        }
}

internal fun ViauraPlayerController.setAudioTrackImpl(trackId: Int, userInitiated: Boolean = true) {
    if (!userInitiated && decoderPolicy.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)) {
        return
    }
    if (onlineStreamMode && onlineAudioSources.isNotEmpty() && trackId in 1..onlineAudioSources.size) {
        if (userInitiated) decoderPolicy.disabledTrackTypes.remove(C.TRACK_TYPE_AUDIO)
        val newIdx = trackId - 1
        val switchingBackFromExternal = externalAudios.any { it.id == selectedAudioTrackIdInternal }
        if (newIdx != onlineAudioSelectedIndex || switchingBackFromExternal) {
            onlineAudioSelectedIndex = newIdx
            selectedAudioTrackIdInternal = trackId
            pendingSelectExternalAudioId = 0
            val pos = _currentPositionMs.value
            val path = currentFilePath
            if (!path.isNullOrBlank()) {
                mainHandler.post {
                    if (!isReleased) {
                        exoPlayer?.let { ep ->
                            ep.trackSelectionParameters = ep.trackSelectionParameters
                                .buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .build()
                        }
                        val wasPlaying = exoPlayer?.isPlaying == true
                        loadVideoInternal(path, pos, keepFallbackStage = false, preserveExternalTracks = true)
                        if (wasPlaying) exoPlayer?.play()
                    }
                }
            }
        }
        return
    }

    val override = audioOverrideMap[trackId] ?: return
    if (!userInitiated) {
        val candidateFmt = override.mediaTrackGroup.let { g ->
            override.trackIndices.firstOrNull()?.let { g.getFormat(it) }
        }
        val key = audioFormatIdentityKey(candidateFmt)
        if (key != null && decoderPolicy.failedAudioFormatKeys.contains(key)) {
            return
        }
    } else {
        decoderPolicy.disabledTrackTypes.remove(C.TRACK_TYPE_AUDIO)
        decoderPolicy.failedAudioFormatKeys.clear()
    }
    selectedAudioTrackIdInternal = trackId
    mainHandler.post {
        val p = exoPlayer ?: return@post
        p.trackSelectionParameters = p.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .addOverride(override)
            .build()
        _audioTracks.value = _audioTracks.value.map { it.copy(isSelected = it.id == trackId) }
    }
}

internal fun ViauraPlayerController.addExternalAudioImpl(
    filePath: String,
    originalName: String?,
    language: String?,
    select: Boolean
): Int? {
    val existing = externalAudios.firstOrNull { it.path == filePath }
    val id = existing?.id ?: nextExternalTrackId.incrementAndGet()
    val title = originalName?.ifBlank { null } ?: File(filePath).name
    if (existing == null) {
        externalAudios.add(ExternalAudioEntry(id, filePath, title, language.orEmpty()))
    }
    if (select) {
        pendingSelectExternalAudioId = id
        selectedAudioTrackIdInternal = id
    }
    if (select || externalAudios.isNotEmpty()) {
        val pos = _currentPositionMs.value
        val path = currentFilePath
        if (!path.isNullOrBlank()) {
            mainHandler.post {
                if (!isReleased) {
                    val wasPlaying = exoPlayer?.isPlaying == true
                    loadVideoInternal(path, pos, keepFallbackStage = false, preserveExternalTracks = true)
                    if (wasPlaying) exoPlayer?.play()
                }
            }
        }
    }
    return id
}

internal fun ViauraPlayerController.removeAudioTrackImpl(trackId: Int) {
    val removed = externalAudios.removeAll { it.id == trackId }
    if (removed) {
        if (pendingSelectExternalAudioId == trackId) pendingSelectExternalAudioId = 0
        if (selectedAudioTrackIdInternal == trackId) selectedAudioTrackIdInternal = 0
        val pos = _currentPositionMs.value
        val path = currentFilePath
        if (!path.isNullOrBlank()) {
            mainHandler.post {
                if (!isReleased) {
                    exoPlayer?.let { ep ->
                        ep.trackSelectionParameters = ep.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .build()
                    }
                    val wasPlaying = exoPlayer?.isPlaying == true
                    loadVideoInternal(path, pos, keepFallbackStage = false, preserveExternalTracks = true)
                    if (wasPlaying) exoPlayer?.play()
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
internal class TaggedExternalAudioMediaSource(
    mediaSource: MediaSource,
    private val externalAudioId: Int,
    private val groupMap: ConcurrentHashMap<TrackGroup, Int>
) : WrappingMediaSource(mediaSource) {
    override fun createPeriod(
        id: MediaSource.MediaPeriodId,
        allocator: Allocator,
        startPositionUs: Long
    ): MediaPeriod {
        val inner = super.createPeriod(id, allocator, startPositionUs)
        return TaggedExternalAudioPeriod(inner, externalAudioId, groupMap)
    }

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        super.releasePeriod((mediaPeriod as? TaggedExternalAudioPeriod)?.inner ?: mediaPeriod)
    }
}

@OptIn(UnstableApi::class)
private class TaggedExternalAudioPeriod(
    val inner: MediaPeriod,
    private val externalAudioId: Int,
    private val groupMap: ConcurrentHashMap<TrackGroup, Int>
) : MediaPeriod by inner {
    override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
        val outer = this
        inner.prepare(
            object : MediaPeriod.Callback {
                override fun onPrepared(mediaPeriod: MediaPeriod) {
                    val groups = mediaPeriod.trackGroups
                    for (i in 0 until groups.length) {
                        groupMap[groups.get(i)] = externalAudioId
                    }
                    callback.onPrepared(outer)
                }

                override fun onContinueLoadingRequested(source: MediaPeriod) {
                    callback.onContinueLoadingRequested(outer)
                }
            },
            positionUs
        )
    }
}

internal fun ViauraPlayerController.seekToChapterImpl(chapter: PlayerVideoChapter) {
    seekToImpl(chapter.timeMs)
}

internal fun ViauraPlayerController.seekToAdjacentSubtitleImpl(forward: Boolean) {
    val step = if (forward) 5_000L else -5_000L
    val dur = _durationMs.value.coerceAtLeast(0L)
    val target = (_currentPositionMs.value + step).let { if (dur > 0L) it.coerceIn(0L, dur) else it.coerceAtLeast(0L) }
    seekToImpl(target)
}

@OptIn(UnstableApi::class)
internal fun isAssFormat(format: Format): Boolean {
    val mime = format.sampleMimeType.orEmpty().lowercase()
    if (mime == MimeTypes.TEXT_SSA.lowercase() || mime == "text/x-ssa" || mime == "text/x-ass") return true
    return format.initializationData.any { data ->
        val preview = String(data, 0, minOf(50, data.size), Charsets.UTF_8)
        preview.contains("[Script Info]") || preview.contains("ScriptType:")
    }
}

private fun formatCodecLabel(mime: String): String = when (mime.lowercase()) {
    "text/x-ssa", "text/x-ass", MimeTypes.TEXT_SSA.lowercase() -> "ASS"
    MimeTypes.APPLICATION_SUBRIP.lowercase() -> "SRT"
    MimeTypes.TEXT_VTT.lowercase() -> "VTT"
    MimeTypes.APPLICATION_TTML.lowercase() -> "TTML"
    MimeTypes.APPLICATION_PGS.lowercase() -> "PGS"
    MimeTypes.APPLICATION_DVBSUBS.lowercase() -> "DVB"
    MimeTypes.AUDIO_AAC.lowercase() -> "AAC"
    MimeTypes.AUDIO_OPUS.lowercase() -> "Opus"
    MimeTypes.AUDIO_VORBIS.lowercase() -> "Vorbis"
    MimeTypes.AUDIO_AC3.lowercase() -> "AC3"
    MimeTypes.AUDIO_E_AC3.lowercase() -> "EAC3"
    MimeTypes.AUDIO_E_AC3_JOC.lowercase() -> "EAC3 Atmos"
    MimeTypes.AUDIO_TRUEHD.lowercase() -> "TrueHD"
    MimeTypes.AUDIO_DTS.lowercase() -> "DTS"
    MimeTypes.AUDIO_DTS_HD.lowercase() -> "DTS-HD"
    MimeTypes.AUDIO_DTS_X.lowercase() -> "DTS:X"
    MimeTypes.AUDIO_FLAC.lowercase() -> "FLAC"
    MimeTypes.AUDIO_ALAC.lowercase() -> "ALAC"
    MimeTypes.AUDIO_AMR_NB.lowercase() -> "AMR"
    MimeTypes.AUDIO_AMR_WB.lowercase() -> "AMR-WB"
    MimeTypes.AUDIO_MLAW.lowercase(), MimeTypes.AUDIO_ALAW.lowercase() -> "G.711"
    MimeTypes.AUDIO_MPEG.lowercase() -> "MP3"
    MimeTypes.AUDIO_MPEG_L2.lowercase() -> "MP2"
    MimeTypes.AUDIO_MPEG_L1.lowercase() -> "MP1"
    else -> mime.substringAfter('/').uppercase()
}
