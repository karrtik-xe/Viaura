package com.example.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Format-preserving subtitle translation pipeline.
 *
 * The parser never serializes a subtitle through a generic SRT converter. It records the
 * exact source document and replaces only the human-readable cue payloads, so timing,
 * styles, margins, positioning and format-specific metadata remain byte-for-byte intact.
 */
object SubtitleTranslationService {

    data class TranslationProgress(val completed: Int, val total: Int)

    data class ResultFile(
        val file: File,
        val formatName: String,
        val translatedEntries: Int
    )

    private data class Entry(
        val id: Int,
        val original: String,
        val dialogue: String,
        val replace: (String) -> String
    )

    private data class ProtectedText(val promptText: String, val restore: (String) -> String)

    suspend fun translateFile(
        context: Context,
        sourceFile: File,
        destinationFile: File,
        settings: AiFeaturesSettings,
        onProgress: (TranslationProgress) -> Unit = {}
    ): Result<ResultFile> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("Subtitle file is missing or empty"))
        }
        if (sourceFile.absolutePath == destinationFile.absolutePath) {
            return@withContext Result.failure(IllegalArgumentException("Original subtitle must not be overwritten"))
        }

        val original = sourceFile.readText(Charsets.UTF_8)
        val ext = sourceFile.extension.lowercase(Locale.US)
        val entries = parseEntries(original, ext)
        if (entries.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No translatable subtitle dialogue was found"))
        }

        val target = TranslateLanguages.ALL.firstOrNull { it.code == settings.translateLanguageCode }
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported target language"))
        val source = TranslateLanguages.ALL.firstOrNull { it.code == settings.sourceLanguageCode }
        val sourceLabel = source?.label ?: "auto-detect"

        val translated = Array<String?>(entries.size) { null }

        if (settings.provider == AiProvider.ANTIGRAVITY) {
            val candidates = AntigravityHubClient.prepareForTranslation(context, settings)
                .getOrElse { return@withContext Result.failure(it) }
            try {
                val batchSize = 50
                val chunks = entries.chunked(batchSize)
                val semaphore = Semaphore(3)
                val completedCount = AtomicInteger(0)
                val progressLock = Any()
                var maxReported = 0

                val chunkResults = coroutineScope {
                    chunks.map { chunk ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                currentCoroutineContext().ensureActive()
                                translateAntigravityBatchRecursive(
                                    context = context,
                                    batch = chunk,
                                    ext = ext,
                                    sourceLabel = sourceLabel,
                                    targetLabel = target.label,
                                    customPrompt = settings.customPrompt,
                                    modelCandidates = candidates
                                ).onSuccess { mapped ->
                                    mapped.forEach { (id, text) -> translated[id] = text }
                                    val done = completedCount.addAndGet(mapped.size)
                                    synchronized(progressLock) {
                                        if (done > maxReported) {
                                            maxReported = done
                                            onProgress(TranslationProgress(done, entries.size))
                                        }
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
                chunkResults.firstOrNull { it.isFailure }?.exceptionOrNull()?.let { err ->
                    return@withContext Result.failure(err)
                }
            } finally {
                AntigravityHubClient.finishTranslation(context)
            }
        } else {
            val batchSize = 8
            var completed = 0
            val key = AiFeaturesSettingsStore.readApiKey(context)

            entries.chunked(batchSize).forEach { batch ->
                currentCoroutineContext().ensureActive()
                val protected = batch.map { protectFormatting(it.dialogue) }
                val requestPayload = JSONArray()
                protected.forEachIndexed { index, item ->
                    requestPayload.put(
                        JSONObject()
                            .put("id", batch[index].id)
                            .put("text", item.promptText)
                    )
                }

                val result = AiProviderService.translateStructured(
                    provider = settings.provider,
                    apiKey = key,
                    modelId = settings.selectedModelId,
                    customBaseUrl = settings.customBaseUrl,
                    sourceLanguageLabel = sourceLabel,
                    targetLanguageLabel = target.label,
                    items = requestPayload,
                    customPrompt = settings.customPrompt
                )

                val map = result.getOrElse { return@withContext Result.failure(it) }
                if (map.size != batch.size || batch.any { !map.containsKey(it.id) }) {
                    return@withContext Result.failure(IllegalStateException("Translation response did not preserve subtitle entry mapping"))
                }

                batch.forEachIndexed { localIndex, entry ->
                    val raw = map[entry.id] ?: ""
                    val restored = protected[localIndex].restore(raw)
                    if (restored.isBlank() && entry.dialogue.isNotBlank()) {
                        return@withContext Result.failure(IllegalStateException("Translator returned an empty subtitle cue"))
                    }
                    if (!validateProtectedTokens(protected[localIndex].promptText, raw)) {
                        return@withContext Result.failure(IllegalStateException("Translator modified protected subtitle formatting"))
                    }
                    translated[entry.id] = restored
                }
                completed += batch.size
                onProgress(TranslationProgress(completed, entries.size))
            }
        }

        var output = original
        var cursor = 0
        // Apply replacements in source order using entry.replace(...) so timing lines,
        // ASS Dialogue headers, styles and metadata remain byte-for-byte intact.
        entries.forEach { entry ->
            val rawPayload = translated[entry.id] ?: entry.dialogue
            val safePayload = sanitizeTranslatedPayload(rawPayload, ext)
            val replacement = entry.replace(safePayload)
            val at = output.indexOf(entry.original, cursor)
            if (at < 0) {
                return@withContext Result.failure(IllegalStateException("Could not map translated subtitle entry ${entry.id} back to the source"))
            }
            output = output.substring(0, at) + replacement + output.substring(at + entry.original.length)
            cursor = at + replacement.length
        }

        destinationFile.parentFile?.mkdirs()
        destinationFile.writeText(output, Charsets.UTF_8)

        Result.success(
            ResultFile(
                file = destinationFile,
                formatName = sourceFile.extension.uppercase(Locale.US),
                translatedEntries = entries.size
            )
        )
    }

    private suspend fun translateAntigravityBatchRecursive(
        context: Context,
        batch: List<Entry>,
        ext: String,
        sourceLabel: String,
        targetLabel: String,
        customPrompt: String,
        modelCandidates: List<String>
    ): Result<Map<Int, String>> {
        currentCoroutineContext().ensureActive()
        val protected = batch.map { protectFormatting(it.dialogue) }
        val requestPayload = JSONArray()
        protected.forEachIndexed { index, item ->
            requestPayload.put(
                JSONObject()
                    .put("id", batch[index].id)
                    .put("text", item.promptText)
            )
        }
        val expectedIds = batch.map { it.id }.toSet()
        val prompt = buildCompactAntigravityPrompt(sourceLabel, targetLabel, requestPayload, customPrompt)

        val result = AntigravityHubClient.translateStructuredWithHub(
            context = context,
            prompt = prompt,
            expectedIds = expectedIds,
            initialCandidates = modelCandidates,
            parseResponse = ::parseAntigravityJsonResponse
        )

        if (result.isSuccess) {
            val map = result.getOrThrow()
            val out = LinkedHashMap<Int, String>(batch.size)
            var formatErr: String? = null
            batch.forEachIndexed { localIndex, entry ->
                val raw = map[entry.id] ?: ""
                val restored = protected[localIndex].restore(raw)
                if (restored.isBlank() && entry.dialogue.isNotBlank()) {
                    formatErr = "Translator returned an empty subtitle cue"
                } else if (!validateProtectedTokens(protected[localIndex].promptText, raw)) {
                    formatErr = "Translator modified protected subtitle formatting"
                } else {
                    out[entry.id] = sanitizeTranslatedPayload(restored, ext)
                }
            }
            if (formatErr == null && out.size == batch.size) return Result.success(out)
            if (batch.size <= 1) return Result.failure(IllegalStateException(formatErr ?: "Translation mapping failed"))
            // Format mismatch on batch: split in half
        } else {
            val err = result.exceptionOrNull() ?: IllegalStateException("Translation failed")
            if (isFatalError(err.message) || batch.size <= 1) {
                return Result.failure(err)
            }
        }

        // Transient or format error: split batch (50 -> 25 -> 12 -> 6 -> 3 -> 1)
        val mid = (batch.size / 2).coerceAtLeast(1)
        val left = translateAntigravityBatchRecursive(
            context, batch.subList(0, mid), ext, sourceLabel, targetLabel, customPrompt, modelCandidates
        ).getOrElse { return Result.failure(it) }
        val right = translateAntigravityBatchRecursive(
            context, batch.subList(mid, batch.size), ext, sourceLabel, targetLabel, customPrompt, modelCandidates
        ).getOrElse { return Result.failure(it) }
        return Result.success(LinkedHashMap<Int, String>(left.size + right.size).apply {
            putAll(left)
            putAll(right)
        })
    }

    private fun buildCompactAntigravityPrompt(
        sourceLabel: String,
        targetLabel: String,
        items: JSONArray,
        customPrompt: String
    ): String = buildString {
        append("Translate subtitle cues from ").append(sourceLabel).append(" to ").append(targetLabel).append(". ")
        append("Return ONLY raw JSON: {\"translations\":[{\"id\":0,\"text\":\"...\"}]}. ")
        append("One result per input id. Keep names, numbers, URLs, emojis, line breaks, and every ⟦FMT_N⟧ token verbatim. No explanations or fences.")
        if (customPrompt.isNotBlank()) {
            append(" Rules: ").append(customPrompt.trim())
        }
        append("\n").append(items)
    }

    private fun parseAntigravityJsonResponse(raw: String, expectedIds: Set<Int>): Result<Map<Int, String>> {
        val trimmed = raw.trim()
            .removePrefix("```json").removePrefix("```")
            .removeSuffix("```").trim()
        val jsonStart = trimmed.indexOf('{')
        val jsonEnd = trimmed.lastIndexOf('}')
        val cleaned = if (jsonStart >= 0 && jsonEnd > jsonStart) trimmed.substring(jsonStart, jsonEnd + 1) else trimmed
        return try {
            val root = JSONObject(cleaned)
            val arr = root.optJSONArray("translations")
                ?: return Result.failure(IllegalStateException("Missing translations array"))
            val result = LinkedHashMap<Int, String>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: return Result.failure(IllegalStateException("Invalid translation item"))
                val id = item.optInt("id", -1)
                val text = item.optString("text", "")
                if (id !in expectedIds || id in result || text.isEmpty()) {
                    return Result.failure(IllegalStateException("Invalid or duplicate translation id"))
                }
                result[id] = text
            }
            if (result.keys != expectedIds) {
                return Result.failure(IllegalStateException("Missing or extra subtitle translations"))
            }
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Malformed structured translation response", e))
        }
    }

    private fun sanitizeTranslatedPayload(text: String, ext: String): String {
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        return when (ext.lowercase(Locale.US)) {
            "ass", "ssa" -> normalized.replace("\n", "\\N")
            "srt", "vtt", "sbv" -> normalized.replace(Regex("""\n[ \t]*\n+"""), "\n").trim('\n')
            "lrc" -> normalized.replace("\n", " ")
            "sub" -> normalized.replace("\n", "|")
            else -> normalized
        }
    }

    private fun isFatalError(message: String?): Boolean {
        val m = message?.lowercase(Locale.US).orEmpty()
        if (m.isBlank()) return false
        val fatalTerms = listOf(
            "not signed in",
            "not installed",
            "unauthorized",
            "http 401",
            "http 402",
            "http 429",
            "quota",
            "rate limit",
            "resource_exhausted",
            "resource exhausted",
            "not eligible",
            "verification",
            "permission",
            "timed out",
            "terminated due to error",
            "unknown model",
            "api key"
        )
        return fatalTerms.any { m.contains(it) }
    }

    fun validateTranslatedSubtitle(source: File, translated: File): Result<Unit> {
        if (!translated.exists() || translated.length() == 0L) {
            return Result.failure(IllegalStateException("Translated subtitle file is empty"))
        }
        val sourceText = source.readText(Charsets.UTF_8).replace("\r\n", "\n").replace("\r", "\n")
        val translatedText = translated.readText(Charsets.UTF_8).replace("\r\n", "\n").replace("\r", "\n")
        val sourceEntries = parseEntries(sourceText, source.extension.lowercase(Locale.US))
        val translatedEntries = parseEntries(translatedText, translated.extension.lowercase(Locale.US))
        if (sourceEntries.size != translatedEntries.size) {
            return Result.failure(IllegalStateException("Subtitle entry count changed (${sourceEntries.size} -> ${translatedEntries.size})"))
        }
        sourceEntries.zip(translatedEntries).forEach { (a, b) ->
            if (a.id != b.id) return Result.failure(IllegalStateException("Subtitle entry mapping changed"))
        }
        if (timingAndStructureSignature(sourceText, source.extension) !=
            timingAndStructureSignature(translatedText, translated.extension)) {
            return Result.failure(IllegalStateException("Subtitle timing or structural metadata changed"))
        }
        return Result.success(Unit)
    }

    private fun timingAndStructureSignature(content: String, extension: String): List<String> {
        val ext = extension.lowercase(Locale.US)
        return when (ext) {
            "ass", "ssa" -> content.lineSequence()
                .filter { it.trimStart().startsWith("Dialogue:", true) || it.trimStart().startsWith("Comment:", true) }
                .map { line ->
                    val colon = line.indexOf(':')
                    if (colon < 0) line
                    else {
                        val prefix = line.substring(0, colon + 1)
                        val payload = line.substring(colon + 1)
                        val commas = payload.withIndex().filter { it.value == ',' }.map { it.index }
                        if (commas.size >= 9) prefix + payload.substring(0, commas[8] + 1) else line
                    }
                }
                .toList()
            "smi" -> Regex("""(?is)<SYNC\b[^>]*>""").findAll(content).map { it.value.lowercase() }.toList()
            "ttml", "dfxp", "xml" -> Regex("""(?is)<p\b[^>]*(?:begin|end|dur)=[^>]*>""").findAll(content).map { it.value.lowercase() }.toList()
            "lrc" -> content.lineSequence().mapNotNull {
                Regex("""^(?:\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?\])+""").find(it)?.value
            }.toList()
            "sub" -> content.lineSequence().mapNotNull {
                Regex("""^\{\d+\}\{\d+\}""").find(it)?.value
            }.toList()
            else -> Regex("""\d{1,2}:\d{2}:\d{2}[,.]\d{1,3}\s*-->\s*\d{1,2}:\d{2}:\d{2}[,.]\d{1,3}""")
                .findAll(content).map { it.value.replace(Regex("""\s+"""), " ").trim() }.toList()
        }
    }

    private fun parseEntries(content: String, extension: String): List<Entry> = when (extension) {
        "ass", "ssa" -> parseAss(content)
        "vtt" -> parseVtt(content)
        "smi" -> parseSmi(content)
        "ttml", "dfxp", "xml" -> parseTtml(content)
        "lrc" -> parseLrc(content)
        "sub" -> parseMicroDvd(content)
        "sbv" -> parseSbv(content)
        "stl", "txt" -> parseGenericText(content)
        else -> parseSrt(content)
    }

    private fun parseSrt(content: String): List<Entry> {
        val blocks = Regex("""(?s)(?:^|\r?\n\r?\n)(.+?)(?=\r?\n\r?\n|\z)""")
            .findAll(content).map { it.groupValues[1] }.toList()
        val result = mutableListOf<Entry>()
        blocks.forEach { block ->
            val lines = block.split("\n", "\r\n").toMutableList()
            val timingIndex = lines.indexOfFirst { it.contains("-->") }
            if (timingIndex >= 0 && timingIndex + 1 < lines.size) {
                val text = lines.subList(timingIndex + 1, lines.size).joinToString("\n")
                if (text.isNotBlank()) {
                    val id = result.size
                    result += Entry(id, block, text) { translated ->
                        lines.subList(timingIndex + 1, lines.size).clear()
                        lines.addAll(translated.split("\n"))
                        lines.joinToString("\n")
                    }
                }
            }
        }
        return result
    }

    private fun parseVtt(content: String): List<Entry> {
        val blocks = content.split(Regex("""\r?\n\r?\n+"""))
        val result = mutableListOf<Entry>()
        blocks.forEach { block ->
            val lines = block.split("\n").toMutableList()
            val timingIndex = lines.indexOfFirst { it.contains("-->") }
            if (timingIndex >= 0 && timingIndex + 1 < lines.size) {
                // The first line after the timing line is cue text; VTT cue settings remain
                // on the timing line and therefore cannot be translated.
                val text = lines.subList(timingIndex + 1, lines.size).joinToString("\n")
                if (text.isNotBlank()) {
                    val id = result.size
                    result += Entry(id, block, text) { translated ->
                        lines.subList(timingIndex + 1, lines.size).clear()
                        lines.addAll(translated.split("\n"))
                        lines.joinToString("\n")
                    }
                }
            }
        }
        return result
    }

    private fun parseAss(content: String): List<Entry> {
        val result = mutableListOf<Entry>()
        content.lineSequence().forEach { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("Dialogue:", true) || trimmed.startsWith("Comment:", true)) {
                val colon = line.indexOf(':')
                val prefix = line.substring(0, colon + 1)
                val payload = line.substring(colon + 1)
                val commaPositions = payload.withIndex().filter { it.value == ',' }.map { it.index }
                if (commaPositions.size >= 9) {
                    val textStart = commaPositions[8] + 1
                    val dialogue = payload.substring(textStart)
                    if (dialogue.isNotBlank()) {
                        val original = line
                        val id = result.size
                        result += Entry(id, original, dialogue) { translated ->
                            prefix + payload.substring(0, textStart) + translated
                        }
                    }
                }
            }
        }
        return result
    }

    private fun parseSmi(content: String): List<Entry> {
        val result = mutableListOf<Entry>()
        val regex = Regex("""(?is)(<SYNC\b[^>]*>.*?<P\b[^>]*>)(.*?)(?=<SYNC\b|\z)""")
        regex.findAll(content).forEach { match ->
            val body = match.groupValues[2]
            val dialogue = body.replace(Regex("""(?is)<br\s*/?>"""), "\n").trim()
            if (dialogue.isNotBlank() && !dialogue.equals("&nbsp;", true)) {
                val id = result.size
                val original = match.value
                result += Entry(id, original, dialogue) { translated ->
                    match.groupValues[1] + translated.replace("\n", "<br>")
                }
            }
        }
        return result
    }

    private fun parseTtml(content: String): List<Entry> {
        val result = mutableListOf<Entry>()
        val regex = Regex("""(?is)(<p\b[^>]*>)(.*?)(</p\s*>)""")
        regex.findAll(content).forEach { match ->
            val body = match.groupValues[2]
            val dialogue = body.replace(Regex("""(?is)<br\s*/?>"""), "\n").replace(Regex("""<[^>]+>"""), "").trim()
            if (dialogue.isNotBlank()) {
                val id = result.size
                val original = match.value
                result += Entry(id, original, dialogue) { translated ->
                    match.groupValues[1] + translated.replace("\n", "<br/>") + match.groupValues[3]
                }
            }
        }
        return result
    }

    private fun parseLrc(content: String): List<Entry> {
        val result = mutableListOf<Entry>()
        content.lineSequence().forEach { line ->
            val match = Regex("""^((?:\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?\])+)(.*)$""").matchEntire(line) ?: return@forEach
            val text = match.groupValues[2].trim()
            if (text.isBlank()) return@forEach
            val id = result.size
            result += Entry(id, line, text) { translated -> match.groupValues[1] + translated }
        }
        return result
    }

    private fun parseMicroDvd(content: String): List<Entry> {
        val result = mutableListOf<Entry>()
        content.lineSequence().forEach { line ->
            val match = Regex("""^(\{\d+\}\{\d+\})(.*)$""").matchEntire(line) ?: return@forEach
            val text = match.groupValues[2].replace("|", "\n")
            if (text.isBlank()) return@forEach
            val id = result.size
            result += Entry(id, line, text) { translated -> match.groupValues[1] + translated.replace("\n", "|") }
        }
        return result
    }

    private fun parseSbv(content: String): List<Entry> {
        val blocks = content.split(Regex("""\r?\n\r?\n+"""))
        val result = mutableListOf<Entry>()
        blocks.forEach { block ->
            val lines = block.split("\n").toMutableList()
            if (lines.firstOrNull()?.contains(",") == true && lines.size > 1) {
                val text = lines.drop(1).joinToString("\n")
                if (text.isNotBlank()) {
                    val id = result.size
                    result += Entry(id, block, text) { translated ->
                        lines.first() + "\n" + translated
                    }
                }
            }
        }
        return result
    }

    private fun parseGenericText(content: String): List<Entry> =
        content.lineSequence().filter { it.isNotBlank() }.mapIndexed { index, line ->
            Entry(index, line, line) { it }
        }.toList()

    private fun protectFormatting(text: String): ProtectedText {
        val tokens = mutableListOf<String>()
        val pattern = Regex("""(\{\\[^}]*\}|\{[a-zA-Z]:[^}]*\}|<[^>]+>)""")
        val prompt = pattern.replace(text) {
            val token = "⟦FMT_${tokens.size}⟧"
            tokens += it.value
            token
        }
        return ProtectedText(prompt) { translated ->
            tokens.foldIndexed(translated) { index, acc, original ->
                acc.replace("⟦FMT_$index⟧", original)
            }
        }
    }

    private fun validateProtectedTokens(originalPrompt: String, translated: String): Boolean {
        val expected = Regex("""⟦FMT_\d+⟧""").findAll(originalPrompt).map { it.value }.toList()
        val actual = Regex("""⟦FMT_\d+⟧""").findAll(translated).map { it.value }.toList()
        return expected == actual
    }

    suspend fun sha256(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n <= 0) break
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }
}
