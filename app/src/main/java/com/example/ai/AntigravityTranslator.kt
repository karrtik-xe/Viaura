package com.example.ai

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Errors where splitting a batch cannot help. */
internal fun isFatalAiError(message: String): Boolean {
    val m = message.lowercase()
    return listOf(
        "not signed in", "not installed", "unauthorized", "http 401", "http 402", "http 429", "quota",
        "rate limit", "resource_exhausted", "resource exhausted", "not eligible", "verification",
        "permission", "timed out", "terminated due to error", "unknown model", "api key"
    ).any { it in m }
}

/** Account-level errors: trying another model cannot help either. */
private fun isAccountError(message: String): Boolean {
    val m = message.lowercase()
    return listOf("not signed in", "not installed", "unauthorized", "http 401", "http 402", "not eligible",
        "verification").any { it in m }
}

private class FormatException(message: String) : IOException(message)

internal object AntigravityTranslator {
    private const val BATCH = 50
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private suspend fun prepareForTranslation(context: Context): List<AntigravityModel> {
        if (!AntigravityCliManager.isInstalled(context)) throw IOException("Antigravity CLI is not installed")
        AntigravityHubClient.ensureHub(context)
        if (AntigravityHubClient.isSignedInNow() == false) throw IOException("Antigravity is not signed in")
        return AntigravityHubClient.fetchModels(context, false)
    }

    /** One question, one answer (manga chapter chat and page text). Uses the chosen model, else the fastest one. */
    suspend fun ask(
        context: Context,
        prompt: String,
        selectedModelId: String,
        notifTitle: String = "Chapter chat"
    ): String = withContext(Dispatchers.IO) {
        AntigravityForegroundService.acquire(context, notifTitle, "Antigravity")
        try {
            val models = prepareForTranslation(context)
            val model = models.firstOrNull { it.id == selectedModelId } ?: AntigravityHubClient.pickFastestModel(models)
            runCascade(context, prompt, model)
        } finally {
            AntigravityForegroundService.release(context)
        }
    }

    /**
     * Vision prompt with one JPEG image (manga page translation).
     * Tries inline `media` attachment first; if this agy build does not recognize `media`, falls back
     * to saving the image in the hub workspace and referencing its path (deleted in finally).
     */
    suspend fun askWithImage(
        context: Context,
        prompt: String,
        jpegBytes: ByteArray,
        selectedModelId: String,
        notifTitle: String = "Translating manga"
    ): String = withContext(Dispatchers.IO) {
        AntigravityForegroundService.acquire(context, notifTitle, "Antigravity")
        val tmpFile = java.io.File(AntigravityHubClient.workspace(context), "manga_page_${System.nanoTime()}.jpg")
        try {
            val models = prepareForTranslation(context)
            val model = models.firstOrNull { it.id == selectedModelId } ?: AntigravityHubClient.pickFastestModel(models)
            val b64 = android.util.Base64.encodeToString(jpegBytes, android.util.Base64.NO_WRAP)
            try {
                runCascade(context, prompt, model, inlineJpegBase64 = b64)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message.orEmpty().lowercase()
                if (isAccountError(msg) || "quota" in msg || "rate limit" in msg || "resource_exhausted" in msg) throw e
                tmpFile.writeBytes(jpegBytes)
                val pathPrompt = "$prompt\n\nThe manga page image is saved at: ${tmpFile.absolutePath}\nOpen/inspect this image file directly and reply ONLY with the requested JSON."
                runCascade(context, pathPrompt, model, inlineJpegBase64 = null)
            }
        } finally {
            runCatching { tmpFile.delete() }
            AntigravityForegroundService.release(context)
            AntigravityHubClient.ensureModelsLoaded(context, force = true)
        }
    }

    /** [items] are (cue id, protected dialogue); returns every id translated. */
    suspend fun translate(
        context: Context,
        items: List<Pair<Int, String>>,
        source: String,
        target: String,
        customPrompt: String,
        selectedModelId: String,
        isValid: (original: String, translated: String) -> Boolean,
        onProgress: (Int) -> Unit,
        onBatch: (Map<Int, String>) -> Unit = {}
    ): Map<Int, String> {
        AntigravityForegroundService.acquire(context, "Translating subtitles", "Antigravity → $target")
        try {
            var models = prepareForTranslation(context)
            var refreshed = false
            fun candidates(): List<AntigravityModel?> {
                val chosen = models.firstOrNull { it.id == selectedModelId }
                val fastest = AntigravityHubClient.pickFastestModel(models)
                return (listOfNotNull(chosen, fastest) + models).distinctBy { it.id }.take(4)
                    .ifEmpty { listOf(null) } // nothing discovered: let agy use its default
            }

            suspend fun withModels(batch: List<Pair<Int, String>>): Map<Int, String> {
                var last: Exception? = null
                for (model in candidates()) {
                    try {
                        return try {
                            request(context, batch, source, target, customPrompt, model, isValid, false)
                        } catch (e: FormatException) {
                            request(context, batch, source, target, customPrompt, model, isValid, true)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: FormatException) {
                        throw e
                    } catch (e: Exception) {
                        last = e
                        val message = e.message.orEmpty()
                        if (isAccountError(message)) break
                        if ("unknown model" in message.lowercase() && !refreshed) {
                            refreshed = true
                            models = AntigravityHubClient.fetchModels(context, true)
                        }
                    }
                }
                throw last ?: IOException("Translation failed")
            }

            suspend fun withSplit(batch: List<Pair<Int, String>>): Map<Int, String> = try {
                withModels(batch)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (batch.size == 1 || (e !is FormatException && isFatalAiError(e.message.orEmpty()))) throw e
                val half = batch.size / 2
                withSplit(batch.take(half)) + withSplit(batch.drop(half))
            }

            val done = AtomicInteger()
            val permits = Semaphore(3)
            return coroutineScope {
                items.chunked(BATCH).map { batch ->
                    async(Dispatchers.IO) {
                        permits.withPermit {
                            val result = withSplit(batch)
                            onBatch(result)
                            onProgress(done.addAndGet(batch.size))
                            result
                        }
                    }
                }.awaitAll().fold(mutableMapOf<Int, String>()) { all, part -> all.apply { putAll(part) } }
            }
        } finally {
            AntigravityForegroundService.release(context)
            AntigravityHubClient.ensureModelsLoaded(context, force = true) // refresh the usage line
        }
    }

    private suspend fun request(
        context: Context,
        batch: List<Pair<Int, String>>,
        source: String,
        target: String,
        customPrompt: String,
        model: AntigravityModel?,
        isValid: (String, String) -> Boolean,
        repair: Boolean
    ): Map<Int, String> {
        val payload = JSONArray()
        batch.forEach { (id, text) -> payload.put(JSONObject().put("id", id).put("text", text)) }
        val prompt = buildString {
            append("Translate subtitle cues from $source to $target. Do not use any tools. ")
            append("Keep every ⟦FMT_n⟧ token exactly and in order, keep line breaks, never merge or skip cues. ")
            if (customPrompt.isNotBlank()) append("User rules for dialogue: ${customPrompt.trim()} ")
            append("Reply with ONLY JSON: {\"translations\":[{\"id\":0,\"text\":\"...\"}]}.")
            if (repair) append(" Your last reply was invalid: every input id exactly once, no markdown.")
            append("\n").append(payload)
        }
        val reply = runCascade(context, prompt, model)
        val map = try {
            val json = JSONObject(reply.substring(reply.indexOf('{'), reply.lastIndexOf('}') + 1))
            val array = json.getJSONArray("translations")
            (0 until array.length()).associate { i ->
                array.getJSONObject(i).let { it.getInt("id") to it.getString("text") }
            }
        } catch (e: Exception) {
            throw FormatException("Malformed translation JSON")
        }
        batch.forEach { (id, original) ->
            val text = map[id] ?: throw FormatException("Missing subtitle id $id")
            if (!isValid(original, text)) throw FormatException("Formatting changed for cue $id")
        }
        return batch.associate { (id, _) -> id to map.getValue(id) }
    }

    /** Sends an RPC, dropping any field this agy build reports as unknown. */
    private fun send(method: String, body: JSONObject): JSONObject {
        repeat(4) {
            try {
                return AntigravityHubClient.rpc(method, body)
            } catch (e: AntigravityHubClient.RpcException) {
                val field = Regex("""unknown field \\?"(\w+)""").find(e.message.orEmpty())?.groupValues?.get(1)
                if (field == null || !remove(body, field)) throw e
            }
        }
        return AntigravityHubClient.rpc(method, body)
    }

    private fun remove(node: JSONObject, field: String): Boolean {
        if (node.remove(field) != null) return true
        return node.keys().asSequence().toList().any { k -> (node.opt(k) as? JSONObject)?.let { remove(it, field) } == true }
    }

    private suspend fun runCascade(
        context: Context,
        prompt: String,
        model: AntigravityModel?,
        inlineJpegBase64: String? = null
    ): String {
        val uri = android.net.Uri.fromFile(AntigravityHubClient.workspace(context)).toString()
        val started = send(
            "StartCascade",
            JSONObject().put("source", "CORTEX_TRAJECTORY_SOURCE_CASCADE_CLIENT")
                .put("workspaceUris", JSONArray().put(uri))
        )
        val cascadeId = started.optString("cascadeId").ifBlank { throw IOException("StartCascade returned no id") }
        var finished = false
        try {
            val planner = JSONObject()
                .put("useAiCredits", false)
                .put("supportsLatexRendering", false)
                .put(
                    "toolConfig", JSONObject()
                        .put("runCommand", JSONObject().put("autoCommandConfig",
                            JSONObject().put("autoExecutionPolicy", "CASCADE_COMMANDS_AUTO_EXECUTION_OFF")))
                        .put("notifyUser", JSONObject())
                )
            if (model != null) planner.put("requestedModel", JSONObject().put("model", model.id))
            val messageBody = JSONObject().put("cascadeId", cascadeId)
                .put("items", JSONArray().put(JSONObject().put("text", prompt)))
                .put("overrideWorkspaceUris", JSONArray().put(uri))
                .put(
                    "cascadeConfig", JSONObject().put("plannerConfig", planner)
                        .put("executorConfig", JSONObject().put("useCoreDirect", true))
                        .put("conversationHistoryConfig", JSONObject())
                )
            if (inlineJpegBase64 != null) {
                messageBody.put(
                    "media", JSONArray().put(
                        JSONObject()
                            .put("mimeType", "image/jpeg")
                            .put("inlineData", inlineJpegBase64)
                    )
                )
                // Do not auto-strip `media`: if unsupported, askWithImage catches and uses workspace file path.
                AntigravityHubClient.rpc("SendUserCascadeMessage", messageBody)
            } else {
                send("SendUserCascadeMessage", messageBody)
            }
            val begin = System.currentTimeMillis()
            while (System.currentTimeMillis() - begin < 180_000) {
                delay(if (System.currentTimeMillis() - begin < 3000) 150 else 250)
                val response = AntigravityHubClient.rpc("GetCascadeTrajectory", JSONObject().put("cascadeId", cascadeId))
                val steps = response.optJSONObject("trajectory")?.optJSONArray("steps") ?: continue
                var answer = ""
                for (i in 0 until steps.length()) {
                    val step = steps.getJSONObject(i)
                    step.optJSONObject("errorMessage")?.let { throw IOException(extractErrorText(context, it)) }
                    step.optJSONObject("plannerResponse")?.let {
                        answer = it.optString("modifiedResponse").ifBlank { it.optString("response") }
                    }
                }
                if (response.optString("status") == "CASCADE_RUN_STATUS_IDLE" && answer.isNotBlank()) {
                    finished = true
                    return answer
                }
            }
            throw IOException("Antigravity timed out")
        } finally {
            val stillRunning = !finished
            cleanup.launch {
                val body = JSONObject().put("cascadeId", cascadeId)
                if (stillRunning) runCatching { AntigravityHubClient.rpc("CancelCascadeInvocation", body) }
                runCatching { AntigravityHubClient.rpc("DeleteCascadeTrajectory", body) }
            }
        }
    }

    private fun extractErrorText(context: Context, errorMessage: JSONObject): String {
        val error = errorMessage.optJSONObject("error") ?: errorMessage
        val text = listOf("shortError", "modelErrorMessage", "details", "fullError", "message", "userErrorMessage")
            .firstNotNullOfOrNull { error.optString(it).takeIf { s -> s.isNotBlank() } } ?: "Agent execution failed"
        return AntigravityHubClient.sanitize("$text\n${AntigravityHubClient.logTail(context)}".trim())
    }
}
