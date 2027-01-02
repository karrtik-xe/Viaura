package com.example.subtitles.generate

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.sqrt
import kotlin.math.tanh
import org.json.JSONArray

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
    val beamWidth: Int = 4,
    /** Optional comma-separated character/proper names passed to tinyasr_file_set_context. */
    val contextNames: String = ""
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

    /** [audioTag] keeps one file (and one track) per audio track of the same video. */
    fun buildOutputFileForVideo(context: Context, videoDisplayName: String, audioTag: String = ""): File {
        val base = videoDisplayName
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
            .ifBlank { "generated_subtitle" }
        // Standard .srt with {\an8} tag for quiet/background/crowd speech (renders cleanly on TOP in Viaura!)
        val prefix = if (audioTag.isBlank()) "" else "[$audioTag] "
        return File(generatedSubtitlesDir(context), "$prefix$base.srt")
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

    /** One thread for all recognition: the big-core pinning done in JNI then stays in effect. */
    private val asrThread = Executors.newSingleThreadExecutor { Thread(it, "viaura-asr") }.asCoroutineDispatcher()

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
    ): Result<GenerateSubtitleResult> = withContext(asrThread) {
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
            it.startsWith("ja") || it.startsWith("zh") || it.startsWith("yue")
        }
        // Per-word diagnostics only when asked: adb shell setprop log.tag.TinyAsrPipeline DEBUG
        val verbose = android.util.Log.isLoggable("TinyAsrPipeline", android.util.Log.DEBUG)
        val srtBuilder = TinyAsrSrtBuilder(
            isCjkLanguage = isCjk,
            logger = if (verbose) { msg -> android.util.Log.d("TinyAsrPipeline", msg) } else null,
            languageCode = chosenLangCode
        )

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
        var mainAudio: SubtitleRecheckAudio? = null
        var sideAudio: SubtitleRecheckAudio? = null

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
                beam = MAIN_PASS_BEAM.coerceAtMost(request.beamWidth.coerceAtLeast(1)),
                contextTitle = contextHint.ifBlank { null },
                contextNames = request.contextNames.trim().ifBlank { null }
            )
            if (fileHandle == 0L) {
                return@withContext Result.failure(IllegalStateException("Could not start tinyasr session for $langLabel"))
            }

            onProgress(0, null, langLabel, 0, false, false)

            val scratchName = "asr_${System.nanoTime()}"
            val main = SubtitleRecheckAudio(File(context.cacheDir, "${scratchName}_main.pcm")).also { mainAudio = it }
            val side = SubtitleRecheckAudio(File(context.cacheDir, "${scratchName}_side.pcm")).also { sideAudio = it }

            // Decoding runs on its own thread, ahead of recognition, so neither waits for the other.
            val chunks = Channel<AudioChunk>(capacity = 6)
            coroutineScope {
            launch(Dispatchers.IO) {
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
                onSideEnergy = { ptsMs, sideRms, midRms -> srtBuilder.recordSideEnergy(ptsMs, sideRms, midRms) },
                onRawPcm = { pcm, count ->
                    main.append(pcm, count)
                    srtBuilder.recordPitchFrame(pcm, count)
                },
                onSidePcm = { start, pcm -> side.writeAt(start, pcm) },
                onChunk = { pcm, count, currentAudioPtsMs, extractorDurationMs ->
                    chunks.send(AudioChunk(pcm.copyOf(count), currentAudioPtsMs, extractorDurationMs))
                }
            )
            chunks.close()
            }

                for (chunk in chunks) {
                    val pcm = chunk.pcm
                    val count = pcm.size
                    val currentAudioPtsMs = chunk.ptsMs
                    val extractorDurationMs = chunk.durationMs
                    currentCoroutineContext().ensureActive()
                    val wordsJson = TinyAsrNative.nativeFilePush(fileHandle, pcm, 0, count)
                    val gotNewWords = srtBuilder.appendWordsJson(wordsJson)

                    // Pass 1 maps 0% -> 85% from real audio PTS / total length.
                    // (85% -> 99% is for the re-check passes.)
                    val effectiveTotalMs = maxOf(knownTotalDurationMs, extractorDurationMs)
                    val rawPct = if (effectiveTotalMs > 0L) {
                        ((currentAudioPtsMs * 85L) / effectiveTotalMs).toInt().coerceIn(0, 85)
                    } else {
                        0
                    }
                    if (rawPct > maxSeenPercent) maxSeenPercent = rawPct
                    val percent = maxSeenPercent

                    val now = System.currentTimeMillis()
                    val hasNewFinalCues = srtBuilder.finalizedCueCount > lastFlushedFinalCues
                    var flushed = false
                    if (gotNewWords && (!wroteAnyRealSub || (hasNewFinalCues && now - lastFlushMs >= 6000L))) {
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
            }

            currentCoroutineContext().ensureActive()
            val tailJson = TinyAsrNative.nativeFileFinish(fileHandle)
            srtBuilder.appendWordsJson(tailJson)
            srtBuilder.finalizeAll()
            TinyAsrNative.nativeFileFree(fileHandle)
            fileHandle = 0L

            // Re-checks read the saved audio; the video is not decoded again.
            val cuesAfterPass1 = srtBuilder.finalizedCueCount
            suspend fun recheck(
                label: String,
                windows: List<TinyAsrSrtBuilder.SpeechGapWindow>,
                audio: SubtitleRecheckAudio,
                background: Boolean,
                contextMs: Long,
                fromPct: Int,
                toPct: Int,
                speechFocus: Float = 0.50f
            ): Int {
                val before = srtBuilder.finalizedCueCount
                val missed = recheckWindows(
                    modelHandle, chosenLangCode, request.beamWidth, contextHint.ifBlank { null },
                    request.contextNames.trim().ifBlank { null },
                    windows, audio, background, contextMs, srtBuilder, speechFocus
                ) { done, total ->
                    val pct = fromPct + ((toPct - fromPct) * done) / total.coerceAtLeast(1)
                    onProgress(pct, null, langLabel, srtBuilder.cueCount, true, false)
                }
                val added = (srtBuilder.finalizedCueCount - before).coerceAtLeast(0)
                android.util.Log.i("TinyAsrPipeline", "$label: windows=${windows.size}, recovered=$added, still_empty=${missed.size}")
                if (missed.isNotEmpty()) {
                    val sample = missed.take(20).joinToString { "${it.startMs / 1000.0}s..${it.endMs / 1000.0}s" }
                    android.util.Log.i("TinyAsrPipeline", "$label unrecognized windows: $sample")
                }
                return added
            }
            // 1) gaps (1.5 s surrounding context so short single words/names get recognized accurately)
            // 2) off-centre background voices  3) final audit (keep balanced 0.50f speech focus so no voices are filtered out).
            val g1 = recheck("pass2_gaps", srtBuilder.findUncoveredSpeech(knownTotalDurationMs, 0.80f, 1.4f), main, false, RECHECK_CONTEXT_MS, 85, 92, speechFocus = 0.50f)
            val bg = recheck("pass2_side", srtBuilder.findBackgroundVoiceWindows(), side, true, 500L, 92, 95, speechFocus = 0.50f)
            val g2 = recheck("pass2_audit", srtBuilder.findUncoveredSpeech(knownTotalDurationMs, 0.50f, 1.25f), main, false, RECHECK_CONTEXT_MS, 95, 99, speechFocus = 0.50f)
            android.util.Log.i("TinyAsrPipeline", "Summary: pass1=$cuesAfterPass1, gaps_added=${g1 + g2}, background_added=$bg, total=${srtBuilder.finalizedCueCount}")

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
            mainAudio?.delete()
            sideAudio?.delete()
            if (fileHandle != 0L) {
                try { TinyAsrNative.nativeFileFree(fileHandle) } catch (_: Throwable) {}
            }
        }
    }

    /**
     * Recognises many short windows in batches of up to ~28 s (one session each), every window
     * level-adjusted on its own. Only words inside the window itself are kept; [contextMs] of
     * surrounding audio just helps the recogniser.
     */
    private suspend fun recheckWindows(
        modelHandle: Long,
        lang: String,
        beam: Int,
        contextTitle: String?,
        contextNames: String?,
        windows: List<TinyAsrSrtBuilder.SpeechGapWindow>,
        audio: SubtitleRecheckAudio,
        background: Boolean,
        contextMs: Long,
        builder: TinyAsrSrtBuilder,
        speechFocus: Float = 0.50f,
        onBatch: suspend (done: Int, total: Int) -> Unit
    ): List<TinyAsrSrtBuilder.SpeechGapWindow> {
        windows.take(30).forEach { w ->
            android.util.Log.d("TinyAsrPipeline", "PASS2_REGION bg=$background ${w.startMs}..${w.endMs}ms score=${"%.4f".format(Locale.US, w.score)}")
        }
        val missed = ArrayList<TinyAsrSrtBuilder.SpeechGapWindow>()
        val rate = TinyAsrAudioExtractor.TARGET_SAMPLE_RATE
        val silence = rate * 6 / 10
        val batches = ArrayList<ArrayList<TinyAsrSrtBuilder.SpeechGapWindow>>()
        var length = 0L
        for (w in windows) {
            val size = w.endMs - w.startMs + contextMs * 2 + 600L
            if (batches.isEmpty() || length + size > 28_000L) {
                batches.add(ArrayList())
                length = 0L
            }
            batches.last().add(w)
            length += size
        }
        for ((index, batch) in batches.withIndex()) {
            currentCoroutineContext().ensureActive()
            val parts = ArrayList<FloatArray>()
            val spans = ArrayList<BatchSpan>()
            var position = 0
            for (w in batch) {
                val from = (w.startMs - contextMs).coerceAtLeast(0L)
                val samples = audio.read(from, w.endMs + contextMs)
                // Normalize strictly from the TARGET speech region (not loud neighboring context) so
                // quiet short replies like "Haan"/"Ruko" aren't attenuated by loud adjacent dialogue.
                val targetFromIdx = ((w.startMs - from).coerceAtLeast(0L) * rate / 1000L).toInt().coerceIn(0, samples.size)
                val targetToIdx = ((w.endMs - from).coerceAtLeast(0L) * rate / 1000L).toInt().coerceIn(targetFromIdx, samples.size)
                if (!boost(samples, targetFromIdx, targetToIdx, minRms = if (background) 0.0028f else 0.0014f, speechFocus = speechFocus)) continue
                parts.add(FloatArray(silence))
                position += silence
                spans.add(
                    BatchSpan(
                        position.toDouble() / rate, (position + samples.size).toDouble() / rate, from / 1000.0,
                        w.startMs / 1000.0 - 0.15, w.endMs / 1000.0 + 0.15, w
                    )
                )
                parts.add(samples)
                position += samples.size
            }
            if (spans.isEmpty()) continue
            parts.add(FloatArray(silence))
            val pcm = FloatArray(position + silence)
            var offset = 0
            for (part in parts) {
                part.copyInto(pcm, offset)
                offset += part.size
            }

            // A failed re-check batch must not throw away the subtitles already made.
            val handle = try {
                TinyAsrNative.nativeFileNew(modelHandle, lang, beam.coerceIn(1, 8), contextTitle, contextNames)
            } catch (e: IllegalStateException) {
                android.util.Log.w("TinyAsrPipeline", "re-check batch skipped: ${e.message}")
                0L
            }
            if (handle == 0L) continue
            try {
                val results = listOf(
                    TinyAsrNative.nativeFilePush(handle, pcm, 0, pcm.size),
                    TinyAsrNative.nativeFileFinish(handle)
                )
                val perSpan = List(spans.size) { JSONArray() }
                for (json in results) {
                    if (json.isNullOrBlank()) continue
                    val words = JSONArray(json)
                    for (i in 0 until words.length()) {
                        val word = words.optJSONObject(i) ?: continue
                        val start = word.optDouble("start", -1.0)
                        val end = word.optDouble("end", -1.0)
                        if (start < 0.0 || end < start) continue
                        val middle = (start + end) / 2
                        val s = spans.indexOfFirst { middle >= it.batchStart && middle <= it.batchEnd }
                        if (s < 0) continue
                        val span = spans[s]
                        val shift = span.sourceStart - span.batchStart
                        if (middle + shift < span.keepFrom || middle + shift > span.keepTo) continue
                        perSpan[s].put(word.put("start", start + shift).put("end", end + shift))
                    }
                }
                for ((idx, words) in perSpan.withIndex()) {
                    val span = spans[idx]
                    val added = if (words.length() > 0) {
                        android.util.Log.d("TinyAsrPipeline", "PASS2_RAW ${span.window.startMs}..${span.window.endMs}ms words=$words")
                        builder.mergeRecoveredWords(
                            jsonArrayStr = words.toString(),
                            windowStartSec = 0.0,
                            background = background,
                            targetStartSec = span.keepFrom,
                            targetEndSec = span.keepTo
                        )
                    } else 0
                    if (added == 0 && !background) missed.add(span.window)
                }
            } finally {
                try { TinyAsrNative.nativeFileFree(handle) } catch (_: Throwable) {}
            }
            onBatch(index + 1, batches.size)
        }
        return missed
    }

    /**
     * Gentle voice-band emphasis and level normalization computed strictly from [targetFrom]..[targetTo]
     * so loud surrounding context never attenuates a quiet short word. Preserves crisp consonants.
     */
    private fun boost(
        samples: FloatArray,
        targetFrom: Int = 0,
        targetTo: Int = samples.size,
        minRms: Float = 0.0014f,
        speechFocus: Float = 0.50f
    ): Boolean {
        val rate = TinyAsrAudioExtractor.TARGET_SAMPLE_RATE
        if (samples.size < rate / 10) return false
        val focus = speechFocus.coerceIn(0.3f, 0.85f)
        val rawMix = 1f - focus
        val filter = TinyAsrAudioExtractor.SpeechBandPassFilter(rate)
        for (i in samples.indices) {
            samples[i] = filter.process(samples[i]) * focus + samples[i] * rawMix
        }
        val from = targetFrom.coerceIn(0, samples.size)
        val to = targetTo.coerceIn(from, samples.size)
        val refLen = to - from
        val refFrom = if (refLen >= rate / 20) from else 0
        val refTo = if (refLen >= rate / 20) to else samples.size
        var sum = 0.0
        for (i in refFrom until refTo) sum += (samples[i] * samples[i]).toDouble()
        val rms = sqrt(sum / (refTo - refFrom).coerceAtLeast(1)).toFloat()
        if (rms < minRms) return false
        val gain = (0.16f / rms).coerceIn(0.75f, 8.0f)
        for (i in samples.indices) {
            val v = samples[i] * gain
            samples[i] = if (v > 0.90f || v < -0.90f) tanh(v) else v
        }
        return true
    }

    private class AudioChunk(val pcm: FloatArray, val ptsMs: Long, val durationMs: Long)

    private class BatchSpan(
        val batchStart: Double,
        val batchEnd: Double,
        val sourceStart: Double,
        val keepFrom: Double,
        val keepTo: Double,
        val window: TinyAsrSrtBuilder.SpeechGapWindow
    )

    private const val MAIN_PASS_BEAM = 4
    private const val RECHECK_CONTEXT_MS = 1500L

    private suspend fun autoDetectLanguageWithTinylid(
        context: Context,
        request: GenerateSubtitleRequest,
        lidFile: File,
        vadFile: File,
        candidates: List<String>
    ): String? {
        val sampleRate = TinyAsrAudioExtractor.TARGET_SAMPLE_RATE
        val sampleTarget = sampleRate * 60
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

        if (collected.size < sampleRate) return null
        val pcmArr = collected.toFloatArray()
        val lidHandle = TinyAsrNative.nativeLidLoad(lidFile.absolutePath, vadFile.absolutePath)
        if (lidHandle == 0L) return null
        return try {
            // Per INTEGRATION.md: pass plain "ku" if Kurdish variants exist so tinylid hears the dialect.
            val normalizedCandidates = candidates
                .map { code ->
                    val base = code.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
                    if (base == "ku") "ku" else code
                }
                .distinctBy { it.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT) }
            val csv = normalizedCandidates.joinToString(",")

            // Progressive confidence check matching INTEGRATION.md rules (1s: 0.85, 2s: 0.75, 5s+: 0.60, end: 0.40).
            val checkpointsSec = intArrayOf(1, 2, 5, 10, 20)
            var bestLang: String? = null
            var bestProb = 0f
            for (sec in checkpointsSec) {
                val n = minOf(pcmArr.size, sec * sampleRate)
                if (n < sampleRate) continue
                val slice = if (n == pcmArr.size) pcmArr else pcmArr.copyOf(n)
                val raw = TinyAsrNative.nativeLidDetect(lidHandle, slice, csv) ?: continue
                val parts = raw.split('|')
                val detected = parts.getOrNull(0)?.trim().orEmpty()
                val prob = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
                if (detected.isBlank()) continue
                bestLang = detected
                bestProb = prob
                val minProb = when {
                    sec <= 1 -> 0.85f
                    sec <= 2 -> 0.75f
                    else -> 0.60f
                }
                if (prob >= minProb) return detected
                if (n == pcmArr.size) break
            }
            // Final full-window check if clip is longer than 20 s
            if (pcmArr.size > 20 * sampleRate) {
                val raw = TinyAsrNative.nativeLidDetect(lidHandle, pcmArr, csv)
                val parts = raw?.split('|')
                val detected = parts?.getOrNull(0)?.trim().orEmpty()
                val prob = parts?.getOrNull(1)?.toFloatOrNull() ?: 0f
                if (detected.isNotBlank() && prob >= bestProb) {
                    bestLang = detected
                    bestProb = prob
                }
            }
            if (!bestLang.isNullOrBlank() && bestProb >= 0.40f) bestLang else null
        } finally {
            try { TinyAsrNative.nativeLidFree(lidHandle) } catch (_: Throwable) {}
        }
    }

    private class StopSamplingSignal : RuntimeException()
}
