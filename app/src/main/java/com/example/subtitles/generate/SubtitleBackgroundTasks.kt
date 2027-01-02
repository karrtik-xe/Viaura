package com.example.subtitles.generate

import android.content.Context
import com.example.ai.AiFeaturesSettings
import com.example.ai.SubtitleTranslationService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * App-wide owner of subtitle generation and translation, so both keep running after the player is closed.
 * Feature: Generate / Translate Subtitles. Entry point: VideoPlayerTrackAndSubtitleMemory.
 */
data class SubtitleTask(
    val id: String,
    val videoKey: String,
    val isTranslation: Boolean,
    /** Generation: output file name. Translation: source track title. */
    val sourceTitle: String,
    val percent: Int = 0,
    val etaSeconds: Int? = null,
    val languageLabel: String = "",
    val cueCount: Int = 0,
    val isFinalizing: Boolean = false,
    val outputPath: String? = null,
    val placeholderPath: String? = null,
    val resultTitle: String = "",
    val revision: Int = 0,
    val done: Boolean = false,
    val error: String? = null
)

object SubtitleBackgroundTasks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val generationLock = Mutex()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val _tasks = MutableStateFlow<Map<String, SubtitleTask>>(emptyMap())
    val tasks: StateFlow<Map<String, SubtitleTask>> = _tasks

    fun generationId(videoKey: String) = "gen|$videoKey"
    fun translationId(videoKey: String, sourceTitle: String) = "tr|$videoKey|$sourceTitle"

    fun isRunning(id: String): Boolean = _tasks.value[id]?.let { !it.done && it.error == null } == true

    fun consume(id: String) {
        _tasks.update { if (it[id]?.let { t -> t.done || t.error != null } == true) it - id else it }
    }

    fun cancel(id: String) {
        jobs.remove(id)?.cancel()
        _tasks.update { it - id }
    }

    fun cancelTranslationByResultTitle(videoKey: String, resultTitle: String) {
        val matches = _tasks.value.values.filter {
            it.isTranslation && it.videoKey == videoKey && it.resultTitle == resultTitle
        }
        matches.forEach { task ->
            jobs.remove(task.id)?.cancel()
            task.placeholderPath?.let { runCatching { File(it).delete() } }
            _tasks.update { it - task.id }
        }
    }

    fun placeholderFile(context: Context, videoKey: String, sourceTitle: String, languageCode: String): File {
        val dir = File(context.cacheDir, "translated_placeholders").apply { mkdirs() }
        return File(dir, "${videoKey.hashCode()}_${sourceTitle.hashCode()}.${languageCode.replace("-", "_")}.srt")
    }

    fun writePlaceholderSrt(file: File, title: String): File {
        file.parentFile?.mkdirs()
        file.writeText("1\n00:00:00,000 --> 00:00:00,500\nTranslating subtitles...\n\n", Charsets.UTF_8)
        return file
    }

    private fun change(id: String, block: (SubtitleTask) -> SubtitleTask) {
        _tasks.update { map -> map[id]?.let { map + (id to block(it)) } ?: map }
    }

    private fun launchTask(context: Context, task: SubtitleTask, work: suspend () -> Unit) {
        _tasks.update { it + (task.id to task) }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                change(task.id) { it.copy(error = t.localizedMessage ?: "Subtitle task failed") }
            }
        }
        jobs[task.id] = job
        job.invokeOnCompletion { jobs.remove(task.id, job) }
        // Start the service while the app is still in the foreground.
        SubtitleTaskForegroundService.start(context)
        job.start()
    }

    fun startGeneration(context: Context, videoKey: String, request: GenerateSubtitleRequest) {
        val app = context.applicationContext
        val id = generationId(videoKey)
        if (isRunning(id)) return
        val output = request.targetOutputFile
        val task = SubtitleTask(id, videoKey, false, output.name, outputPath = output.absolutePath, resultTitle = output.name)
        launchTask(app, task) {
            var completed = false
            try {
                generationLock.withLock {
                    val result = TinyAsrSubtitleGenerator.generate(app, request) { percent, eta, lang, cues, finalizing, updated ->
                        change(id) {
                            it.copy(
                                percent = percent.coerceIn(0, 99), etaSeconds = eta, languageLabel = lang,
                                cueCount = cues, isFinalizing = finalizing,
                                revision = if (updated) it.revision + 1 else it.revision
                            )
                        }
                    }
                    val res = result.getOrThrow()
                    GeneratedSubtitleStore.save(
                        app,
                        GeneratedSubtitleRecord(
                            videoKey, res.outputFile.absolutePath, res.outputFile.name,
                            res.languageLabel, res.cueCount, System.currentTimeMillis()
                        )
                    )
                    completed = true
                    change(id) {
                        it.copy(percent = 100, done = true, languageLabel = res.languageLabel, cueCount = res.cueCount, revision = it.revision + 1)
                    }
                }
            } finally {
                // Cancelled or failed: do not leave a half-written file behind. A restarted run for the
                // same video writes the same path, so leave it alone if a newer job owns it now.
                val owner = jobs[id]
                if (!completed && (owner == null || owner === currentCoroutineContext()[Job])) output.delete()
            }
        }
    }

    fun startTranslation(
        context: Context,
        videoKey: String,
        sourceTitle: String,
        settings: AiFeaturesSettings,
        languageLabel: String,
        languageCode: String,
        placeholderPath: String? = null,
        resolveSource: suspend () -> File?
    ) {
        val app = context.applicationContext
        val id = translationId(videoKey, sourceTitle)
        if (isRunning(id)) return
        val title = "$sourceTitle • $languageLabel"
        val resolvedPlaceholder = placeholderPath ?: placeholderFile(app, videoKey, sourceTitle, languageCode).absolutePath
        launchTask(app, SubtitleTask(id, videoKey, true, sourceTitle, languageLabel = languageLabel, resultTitle = title, placeholderPath = resolvedPlaceholder)) {
            val source = resolveSource() ?: error("Could not read the selected subtitle track")
            val dir = File(app.filesDir, "translated_subtitles").apply { mkdirs() }
            // One file per source track: Hindi etc. names must not collapse into the same file name.
            val output = File(dir, "${videoKey.hashCode()}_${sourceTitle.hashCode()}.${languageCode.replace("-", "_")}.${source.extension.ifBlank { "srt" }}")
            val started = System.currentTimeMillis()
            val result = SubtitleTranslationService.translateFile(
                context = app,
                sourceFile = source,
                destinationFile = output,
                settings = settings,
                onProgress = { p ->
                    val percent = if (p.total == 0) 0 else ((p.completed * 100) / p.total).coerceIn(0, 100)
                    val eta = if (percent in 1..99) {
                        (((System.currentTimeMillis() - started) * (100 - percent) / percent) / 1000L).toInt().coerceAtLeast(1)
                    } else null
                    change(id) { it.copy(percent = percent, etaSeconds = eta) }
                }
            ).getOrThrow()
            SubtitleTranslationService.validateTranslatedSubtitle(source, result.file).getOrThrow()
            TranslatedSubtitleStore.save(app, TranslatedSubtitleRecord(videoKey, result.file.absolutePath, title, languageLabel))
            change(id) { it.copy(percent = 100, done = true, outputPath = result.file.absolutePath) }
        }
    }
}
