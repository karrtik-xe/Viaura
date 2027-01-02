package com.example.subtitles.generate

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Orchestrates progressive on-device subtitle generation using tinyasr (beam=4, Silero VAD,
 * adaptive AGC for quiet voices, optional tinypar & tinylid auto-detection).
 * Progress is strictly monotonic: currentAudioPtsMs / totalVideoDurationMs (never tinyasr_file_progress).
 * Outputs native ASS subtitles with Top ({\an8}) placement for quiet/background voices and Bottom ({\an2}) for normal/loud.
 * Feature: Generate Subtitles (On-Device ASR). Entry point: VideoPlayerTrackAndSubtitleMemory.
 * Documented in: brain/categories/subtitles.md.
 */
sealed class TrackGenerationStatus {
    data object Idle : TrackGenerationStatus()
    data class Generating(
        val progressPercent: Int,
        val etaSeconds: Int? = null,
        val languageLabel: String = "",
        val cueCount: Int = 0,
        val isFinalizing: Boolean = false
    ) : TrackGenerationStatus()
    data class Completed(
        val languageLabel: String,
        val trackId: Int,
        val cueCount: Int = 0
    ) : TrackGenerationStatus()
    data class Failed(val message: String) : TrackGenerationStatus()
}

data class GenerateSubtitleRequest(
    val videoPath: String?,
    val videoUri: Uri?,
    val videoDisplayName: String,
    val totalVideoDurationMs: Long = 0L,
    val requestHeaders: Map<String, String> = emptyMap(),
    val selectedAudioOrdinal: Int = 0,
    val selectedAudioLanguage: String = "",
    val targetOutputFile: File,
    val beamWidth: Int = 4
)

data class GenerateSubtitleResult(
    val outputFile: File,
    val languageCode: String,
    val languageLabel: String,
    val cueCount: Int
)

object TinyAsrSubtitleGenerator {
    private val modelMutex = Mutex()
    private var cachedAsrPath: String? = null
    private var cachedVadPath: String? = null
    private var cachedParPath: String? = null
    private var cachedModelHandle: Long = 0L

    private fun releaseCachedModelLocked() {
        if (cachedModelHandle != 0L && TinyAsrNative.isAvailable) {
            try { TinyAsrNative.nativeFree(cachedModelHandle) } catch (_: Throwable) {}
        }
        cachedModelHandle = 0L
        cachedAsrPath = null
        cachedVadPath = null
        cachedParPath = null
    }

    fun releaseCachedModel() {
        if (modelMutex.tryLock()) {
            try { releaseCachedModelLocked() } finally { modelMutex.unlock() }
        }
    }

    fun generatedSubtitlesDir(context: Context): File =
        File(context.filesDir, "generated_subtitles").apply { mkdirs() }

    fun buildOutputFileForVideo(context: Context, videoDisplayName: String): File {
        val base = videoDisplayName
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
            .ifBlank { "generated_subtitle" }
        // Standard .srt with {\an8} tag for quiet/background/crowd speech (renders cleanly on TOP in Viaura!)
        return File(generatedSubtitlesDir(context), "$base.srt")
    }

    fun cleanVideoBaseName(videoDisplayName: String): String =
        videoDisplayName
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .trim()
            .ifBlank { "Generated Subtitle" }

    fun createPlaceholderSrt(targetFile: File, videoBaseName: String): File {
        targetFile.parentFile?.mkdirs()
        if (targetFile.extension.equals("ass", ignoreCase = true)) {
            val ass = buildString {
                append("[Script Info]\nTitle: ").append(videoBaseName.replace('\n', ' ')).append('\n')
                append("ScriptType: v4.00+\nPlayResX: 1920\nPlayResY: 1080\n\n")
                append("[V4+ Styles]\n")
                append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, ")
                append("Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, ")
                append("Alignment, MarginL, MarginR, MarginV, Encoding\n")
                append("Style: Default,Sans,62,&H00FFFFFF,&H000000FF,&H00000000,&H64000000,0,0,0,0,100,100,0,0,1,3.2,1.4,2,60,60,54,1\n\n")
                append("[Events]\n")
                append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
                append("Dialogue: 0,0:00:00.00,0:00:00.50,Default,,0,0,0,,Generating subtitles...\n")
            }
            targetFile.writeText(ass, Charsets.UTF_8)
        } else {
            val placeholder = "1\n00:00:00,000 --> 00:00:00,500\nGenerating subtitles...\n\n"
            targetFile.writeText(placeholder, Charsets.UTF_8)
        }
        return targetFile
    }

    suspend fun generate(
        context: Context,
        request: GenerateSubtitleRequest,
        onProgress: suspend (
            percent: Int,
            etaSeconds: Int?,
            langLabel: String,
            cueCount: Int,
            isFinalizing: Boolean,
            progressiveUpdated: Boolean
        ) -> Unit
    ): Result<GenerateSubtitleResult> = withContext(Dispatchers.IO) {
        if (!TinyAsrNative.isAvailable) {
            val reason = TinyAsrNative.loadError?.let { " ($it)" }.orEmpty()
            return@withContext Result.failure(
                IllegalStateException("tinyasr native library is not available in this build$reason")
            )
        }

        val entries = TinyAsrModelCatalog.loadEntries(context, forceRefresh = false)
        val vadEntry = TinyAsrModelCatalog.findEntryForCode(entries, TinyAsrModelCatalog.CODE_VAD)
        val vadFile = vadEntry?.let { TinyAsrModelCatalog.unpackedFile(context, it.unpackedFileName) }
        if (vadFile == null || !vadFile.isFile || vadFile.length() < 1024L) {
            return@withContext Result.failure(
                IllegalStateException("Silero VAD model missing. Download a speech model in Settings → Subtitles → Generate Subtitles.")
            )
        }

        val parEntry = TinyAsrModelCatalog.findEntryForCode(entries, TinyAsrModelCatalog.CODE_PAR)
        val parFile = parEntry?.let { TinyAsrModelCatalog.unpackedFile(context, it.unpackedFileName) }
            ?.takeIf { it.isFile && it.length() > 1024L }

        val lidEntry = TinyAsrModelCatalog.findEntryForCode(entries, TinyAsrModelCatalog.CODE_LID)
        val lidFile = lidEntry?.let { TinyAsrModelCatalog.unpackedFile(context, it.unpackedFileName) }
            ?.takeIf { it.isFile && it.length() > 1024L }

        // Resolve language strictly from the video's selected audio track (no Settings override).
        var chosenLangCode = TinyAsrModelCatalog.resolveVideoAudioLanguageToTinyAsrCode(
            rawAudioLang = request.selectedAudioLanguage,
            entries = entries
        )

        val downloadedCodes = TinyAsrModelCatalog.getDownloadedLanguageCodes(context, entries)
        if (chosenLangCode == null) {
            if (downloadedCodes.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No speech models downloaded yet. Download a language in Settings → Subtitles → Generate Subtitles.")
                )
            }
            if (lidFile != null) {
                chosenLangCode = autoDetectLanguageWithTinylid(
                    context = context,
                    request = request,
                    lidFile = lidFile,
                    vadFile = vadFile,
                    candidates = downloadedCodes
                )
            }
            if (chosenLangCode == null) {
                val uniqueBases = downloadedCodes.map { it.substringBefore('-').lowercase(Locale.ROOT) }.distinct()
                if (uniqueBases.size == 1) {
                    chosenLangCode = downloadedCodes.first()
                } else {
                    return@withContext Result.failure(
                        IllegalStateException("Audio track language is unknown ('und'). Download Auto-detect (tinylid) in Settings → Subtitles → Generate Subtitles.")
                    )
                }
            }
        }

        val asrEntry = TinyAsrModelCatalog.findEntryForCode(entries, chosenLangCode)
            ?: return@withContext Result.failure(
                IllegalStateException("No tinyasr model available for '$chosenLangCode'")
            )
        val asrFile = TinyAsrModelCatalog.unpackedFile(context, asrEntry.unpackedFileName)
        if (!asrFile.isFile || asrFile.length() < 1024L) {
            val niceName = TinyAsrModelCatalog.formatCodeDisplayName(chosenLangCode)
            return@withContext Result.failure(
                IllegalStateException("Download \"$niceName\" model in Settings → Subtitles → Generate Subtitles first.")
            )
        }

        val langLabel = TinyAsrModelCatalog.formatCodeDisplayName(chosenLangCode)
        val isCjk = chosenLangCode.lowercase(Locale.ROOT).let {
            it.startsWith("ja") || it.startsWith("zh") || it.startsWith("yue") || it.startsWith("ko")
        }
        val srtBuilder = TinyAsrSrtBuilder(isCjkLanguage = isCjk)

        val modelHandle = modelMutex.withLock {
            if (cachedModelHandle != 0L &&
                cachedAsrPath == asrFile.absolutePath &&
                cachedVadPath == vadFile.absolutePath &&
                cachedParPath == parFile?.absolutePath
            ) {
                cachedModelHandle
            } else {
                releaseCachedModelLocked()
                val loaded = TinyAsrNative.nativeLoad(
                    asrFile.absolutePath,
                    vadFile.absolutePath,
                    parFile?.absolutePath
                )
                if (loaded == 0L) {
                    throw IllegalStateException("Failed to initialize tinyasr model for $langLabel")
                }
                cachedModelHandle = loaded
                cachedAsrPath = asrFile.absolutePath
                cachedVadPath = vadFile.absolutePath
                cachedParPath = parFile?.absolutePath
                loaded
            }
        }

        var fileHandle = 0L
        val startMs = System.currentTimeMillis()
        var lastFlushMs = 0L
        var lastFlushedFinalCues = 0
        var maxSeenPercent = 0
        var lastReportedPercent = -1
        var lastEtaUpdateMs = 0L
        var smoothedSpeed = 0.0 // audioMs processed per wallMs elapsed
        var lastEtaSec: Int? = null
        var knownTotalDurationMs = request.totalVideoDurationMs.coerceAtLeast(0L)
        var wroteAnyRealSub = false

        try {
            val baseName = cleanVideoBaseName(request.videoDisplayName)
            val contextHint = baseName
                .replace(Regex("""[._\-]+"""), " ")
                .replace(
                    Regex(
                        """\b(1080p|720p|480p|2160p|4k|x264|x265|hevc|bluray|webrip|webdl|aac|flac|dual|audio)\b""",
                        RegexOption.IGNORE_CASE
                    ),
                    ""
                )
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
                .take(120)

            fileHandle = TinyAsrNative.nativeFileNew(
                modelHandle = modelHandle,
                lang = chosenLangCode,
                beam = request.beamWidth.coerceIn(1, 8),
                contextTitle = contextHint.ifBlank { null }
            )
            if (fileHandle == 0L) {
                return@withContext Result.failure(IllegalStateException("Could not start tinyasr session for $langLabel"))
            }

            onProgress(0, null, langLabel, 0, false, false)

            TinyAsrAudioExtractor.streamPcm16kMono(
                context = context,
                path = request.videoPath,
                uri = request.videoUri,
                headers = request.requestHeaders,
                preferredAudioOrdinal = request.selectedAudioOrdinal,
                preferredLanguage = request.selectedAudioLanguage,
                onDurationKnown = { durMs ->
                    if (durMs > 0L) knownTotalDurationMs = maxOf(knownTotalDurationMs, durMs)
                },
                onRawRmsFrame = { rawRms, speechBandRms ->
                    srtBuilder.recordRmsFrame(rawRms, speechBandRms)
                },
                onSideEnergy = { ptsMs, side, mid -> srtBuilder.recordSideEnergy(ptsMs, side, mid) },
                onChunk = { pcm, count, currentAudioPtsMs, extractorDurationMs ->
                    currentCoroutineContext().ensureActive()
                    val wordsJson = TinyAsrNative.nativeFilePush(fileHandle, pcm, 0, count)
                    val gotNewWords = srtBuilder.appendWordsJson(wordsJson)

                    // Pass 1 maps strictly monotonically 0% -> 90% based on real audio PTS / total video length.
                    // (90% -> 99% is reserved for Pass 2 missing-dialogue gap recovery!)
                    val effectiveTotalMs = maxOf(knownTotalDurationMs, extractorDurationMs)
                    val rawPct = if (effectiveTotalMs > 0L) {
                        ((currentAudioPtsMs * 90L) / effectiveTotalMs).toInt().coerceIn(0, 90)
                    } else {
                        0
                    }
                    if (rawPct > maxSeenPercent) maxSeenPercent = rawPct
                    val percent = maxSeenPercent

                    val now = System.currentTimeMillis()
                    val hasNewFinalCues = srtBuilder.finalizedCueCount > lastFlushedFinalCues
                    var flushed = false
                    if (gotNewWords && (!wroteAnyRealSub || (hasNewFinalCues && now - lastFlushMs >= 2000L))) {
                        flushed = srtBuilder.writeAtomic(request.targetOutputFile)
                        if (flushed) {
                            wroteAnyRealSub = true
                            lastFlushMs = now
                            lastFlushedFinalCues = srtBuilder.finalizedCueCount
                        }
                    }

                    // Rock-solid ETA using processed audio ms / wall elapsed ms (updated every 2 seconds)
                    val elapsedMs = (now - startMs).coerceAtLeast(1L)
                    if (effectiveTotalMs > 0L && currentAudioPtsMs >= 4_000L && elapsedMs >= 2_500L && now - lastEtaUpdateMs >= 2_000L) {
                        val instantAvgSpeed = currentAudioPtsMs.toDouble() / elapsedMs.toDouble()
                        smoothedSpeed = if (smoothedSpeed <= 0.0) instantAvgSpeed else (0.30 * instantAvgSpeed + 0.70 * smoothedSpeed)
                        if (smoothedSpeed > 1e-6) {
                            val remainAudioMs = (effectiveTotalMs - currentAudioPtsMs).coerceAtLeast(0L)
                            lastEtaSec = ((remainAudioMs / smoothedSpeed) / 1000.0).toInt().coerceIn(1, 3600)
                        }
                        lastEtaUpdateMs = now
                    }

                    if (percent != lastReportedPercent || flushed) {
                        lastReportedPercent = percent
                        onProgress(percent, lastEtaSec, langLabel, srtBuilder.cueCount, false, flushed)
                    }
                }
            )

            currentCoroutineContext().ensureActive()
            val tailJson = TinyAsrNative.nativeFileFinish(fileHandle)
            srtBuilder.appendWordsJson(tailJson)
            srtBuilder.finalizeAll()
            TinyAsrNative.nativeFileFree(fileHandle)
            fileHandle = 0L

            // ---- Pass 2: uncovered gaps. Pass 3: off-centre (background) voices. 90% -> 99% ----
            val gaps = srtBuilder.findMissingSpeechGaps(knownTotalDurationMs).map { it to false }
            val background = srtBuilder.findBackgroundVoiceWindows().map { it to true }
            val recheck = gaps + background
            for ((idx, item) in recheck.withIndex()) {
                val (gap, isBackground) = item
                currentCoroutineContext().ensureActive()
                val pct = 90 + (((idx + 1) * 9) / recheck.size).coerceIn(0, 9)
                maxSeenPercent = maxOf(maxSeenPercent, pct)
                onProgress(maxSeenPercent, null, langLabel, srtBuilder.cueCount, true, false)

                val winPcm = TinyAsrAudioExtractor.extractBoostedSpeechWindow(
                    context = context,
                    path = request.videoPath,
                    uri = request.videoUri,
                    headers = request.requestHeaders,
                    preferredAudioOrdinal = request.selectedAudioOrdinal,
                    preferredLanguage = request.selectedAudioLanguage,
                    windowStartMs = gap.startMs,
                    windowEndMs = gap.endMs,
                    sideOnly = isBackground
                )
                if (winPcm.isEmpty()) continue

                val gapHandle = TinyAsrNative.nativeFileNew(
                    modelHandle = modelHandle,
                    lang = chosenLangCode,
                    beam = request.beamWidth.coerceIn(1, 8),
                    contextTitle = contextHint.ifBlank { null }
                )
                if (gapHandle == 0L) continue
                try {
                    val pushWords = TinyAsrNative.nativeFilePush(gapHandle, winPcm, 0, winPcm.size)
                    val finWords = TinyAsrNative.nativeFileFinish(gapHandle)
                    val winStartSec = gap.startMs / 1000.0 -
                        TinyAsrAudioExtractor.WINDOW_PAD_SAMPLES.toDouble() / TinyAsrAudioExtractor.TARGET_SAMPLE_RATE
                    srtBuilder.mergeRecoveredWords(pushWords, winStartSec, isBackground)
                    srtBuilder.mergeRecoveredWords(finWords, winStartSec, isBackground)
                } finally {
                    try { TinyAsrNative.nativeFileFree(gapHandle) } catch (_: Throwable) {}
                }
            }

            val finalOk = srtBuilder.writeAtomic(request.targetOutputFile)
            if (!finalOk && !wroteAnyRealSub) {
                return@withContext Result.failure(
                    IllegalStateException("No clear speech detected in this audio track.")
                )
            }

            Result.success(
                GenerateSubtitleResult(
                    outputFile = request.targetOutputFile,
                    languageCode = chosenLangCode,
                    languageLabel = langLabel,
                    cueCount = srtBuilder.cueCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            if (fileHandle != 0L) {
                try { TinyAsrNative.nativeFileFree(fileHandle) } catch (_: Throwable) {}
            }
        }
    }

    private suspend fun autoDetectLanguageWithTinylid(
        context: Context,
        request: GenerateSubtitleRequest,
        lidFile: File,
        vadFile: File,
        candidates: List<String>
    ): String? {
        val sampleTarget = TinyAsrAudioExtractor.TARGET_SAMPLE_RATE * 60
        val collected = ArrayList<Float>(sampleTarget / 4)
        try {
            TinyAsrAudioExtractor.streamPcm16kMono(
                context = context,
                path = request.videoPath,
                uri = request.videoUri,
                headers = request.requestHeaders,
                preferredAudioOrdinal = request.selectedAudioOrdinal,
                preferredLanguage = request.selectedAudioLanguage,
                onChunk = { pcm, count, _, _ ->
                    val remain = sampleTarget - collected.size
                    if (remain <= 0) throw StopSamplingSignal()
                    val toCopy = minOf(count, remain)
                    for (i in 0 until toCopy) collected.add(pcm[i])
                    if (collected.size >= sampleTarget) throw StopSamplingSignal()
                }
            )
        } catch (_: StopSamplingSignal) {
            // Expected once enough audio has been sampled
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            if (collected.isEmpty()) return null
        }

        if (collected.size < TinyAsrAudioExtractor.TARGET_SAMPLE_RATE * 2) return null
        val pcmArr = collected.toFloatArray()
        val lidHandle = TinyAsrNative.nativeLidLoad(lidFile.absolutePath, vadFile.absolutePath)
        if (lidHandle == 0L) return null
        return try {
            val csv = candidates
                .distinctBy { it.substringBefore('-').lowercase(Locale.ROOT) }
                .joinToString(",")
            val raw = TinyAsrNative.nativeLidDetect(lidHandle, pcmArr, csv) ?: return null
            val parts = raw.split('|')
            val detected = parts.getOrNull(0)?.trim().orEmpty()
            val prob = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
            if (detected.isNotBlank() && prob >= 0.35f) detected else null
        } finally {
            try { TinyAsrNative.nativeLidFree(lidHandle) } catch (_: Throwable) {}
        }
    }

    private class StopSamplingSignal : RuntimeException()
}
