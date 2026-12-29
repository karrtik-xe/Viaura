package com.example.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Model discovery (`GetAvailableModels` with legacy `GetCascadeModelConfigs` fallback)
 * and fast headless subtitle translation RPC helpers for [AntigravityHubClient].
 * Feature: Settings > Advanced > AI Features > Antigravity.
 * Entry point: `ai/AntigravityHubClient.kt`.
 * Documented in: `brain/categories/settings.md`.
 */
// ---------------- Model Discovery ----------------

internal fun AntigravityHubClient.ensureModelsLoaded(context: Context) {
    val app = context.applicationContext
    val s = AiFeaturesSettingsStore.load(app)
    if (!s.isAntigravityConnected) return
    if (modelsLoadedOnce && mutableAuthState.value.models.isNotEmpty()) return
    bgScope.launch {
        loadModels(app, forceRefresh = false)
    }
}

internal suspend fun AntigravityHubClient.loadModels(
    context: Context,
    forceRefresh: Boolean
): Result<List<AiModelInfo>> = withContext(Dispatchers.IO) {
    val app = context.applicationContext
    if (!AntigravityCliManager.isInstalled(app)) {
        return@withContext Result.failure(IllegalStateException("Antigravity CLI is not installed"))
    }
    mutableAuthState.value = mutableAuthState.value.copy(isLoadingModels = true)
    try {
        ensureHubRunning(app).getOrElse { return@withContext Result.failure(it) }
        // Always call GetAvailableModels first (GetCascadeModelConfigs returns empty on agy 1.6.5)
        val availResp = rpcCall("GetAvailableModels", JSONObject().put("forceRefresh", forceRefresh))
        var models = availResp.getOrNull()?.let { parseAvailableModels(it) }.orEmpty()
        if (models.isEmpty()) {
            val legacy = rpcCall("GetCascadeModelConfigs", JSONObject())
            models = legacy.getOrNull()?.let { parseLegacyModelConfigs(it) }.orEmpty()
        }
        if (models.isNotEmpty()) {
            modelsLoadedOnce = true
            val cur = AiFeaturesSettingsStore.load(app)
            val autoPicked = pickFastestModel(models)
            val nextSelectedId = if (
                cur.antigravityAutoModel ||
                cur.selectedModelId.isBlank() ||
                models.none { it.id == cur.selectedModelId }
            ) {
                autoPicked?.id ?: models.first().id
            } else cur.selectedModelId
            val nextSelectedLabel = models.firstOrNull { it.id == nextSelectedId }?.label ?: nextSelectedId
            AiFeaturesSettingsStore.save(
                app,
                cur.copy(
                    antigravityModelsJson = serializeModelsJson(models),
                    selectedModelId = nextSelectedId,
                    antigravitySelectedModelLabel = nextSelectedLabel
                )
            )
            mutableAuthState.value = mutableAuthState.value.copy(models = models, isLoadingModels = false)
            logDiag("Loaded ${models.size} Antigravity model(s)")
            Result.success(models)
        } else {
            mutableAuthState.value = mutableAuthState.value.copy(isLoadingModels = false)
            Result.failure(IllegalStateException("No models returned by Antigravity"))
        }
    } catch (e: Exception) {
        mutableAuthState.value = mutableAuthState.value.copy(isLoadingModels = false)
        Result.failure(e)
    }
}

private fun parseAvailableModels(root: JSONObject): List<AiModelInfo> {
    val resp = root.optJSONObject("response") ?: root
    val modelsArr = resp.optJSONArray("models") ?: resp.optJSONArray("availableModels") ?: return emptyList()
    val parsed = LinkedHashMap<String, AiModelInfo>()
    for (i in 0 until modelsArr.length()) {
        val m = modelsArr.optJSONObject(i) ?: continue
        if (m.optBoolean("disabled", false) || m.optBoolean("isInternal", false)) continue
        val id = m.optString("modelId")
            .ifBlank { m.optString("model") }
            .ifBlank { m.optString("id") }
            .ifBlank { m.optJSONObject("modelOrAlias")?.optString("model").orEmpty() }
            .trim()
        if (id.isBlank()) continue
        val label = m.optString("displayName")
            .ifBlank { m.optString("label") }
            .ifBlank { m.optString("name") }
            .ifBlank { id }
            .trim()
        parsed[id] = AiModelInfo(id = id, label = label)
    }
    // Respect agentModelSorts ordering when present
    val orderIds = mutableListOf<String>()
    val sorts = resp.optJSONArray("agentModelSorts")
    if (sorts != null) {
        for (i in 0 until sorts.length()) {
            val g = sorts.optJSONObject(i)?.optJSONArray("groups") ?: continue
            for (j in 0 until g.length()) {
                val mids = g.optJSONObject(j)?.optJSONArray("modelIds") ?: continue
                for (k in 0 until mids.length()) {
                    mids.optString(k).takeIf { it.isNotBlank() }?.let { orderIds.add(it) }
                }
            }
        }
    }
    if (orderIds.isEmpty()) return parsed.values.toList()
    val ordered = mutableListOf<AiModelInfo>()
    val seen = HashSet<String>()
    for (id in orderIds) {
        val info = parsed[id] ?: continue
        if (seen.add(id)) ordered.add(info)
    }
    parsed.values.forEach { if (seen.add(it.id)) ordered.add(it) }
    return ordered
}

private fun parseLegacyModelConfigs(root: JSONObject): List<AiModelInfo> {
    val arr = root.optJSONArray("clientModelConfigs") ?: root.optJSONArray("models") ?: return emptyList()
    val out = mutableListOf<AiModelInfo>()
    for (i in 0 until arr.length()) {
        val m = arr.optJSONObject(i) ?: continue
        if (m.optBoolean("disabled", false)) continue
        val id = m.optJSONObject("modelOrAlias")?.optString("model")
            .orEmpty()
            .ifBlank { m.optString("model").ifBlank { m.optString("id") } }
            .trim()
        if (id.isBlank()) continue
        val label = m.optString("label").ifBlank { m.optString("displayName").ifBlank { id } }.trim()
        out.add(AiModelInfo(id = id, label = label))
    }
    return out
}

/** Matches against both id & label, preferring Flash+Low / Flash-Lite / Mini / Flash / Haiku over High/Opus. */
internal fun AntigravityHubClient.pickFastestModel(models: List<AiModelInfo>): AiModelInfo? {
    if (models.isEmpty()) return null
    fun hay(m: AiModelInfo) = "${m.id} ${m.label}".lowercase()
    val heavy = Regex("""\b(xhigh|extra\s*high|opus|high)\b""")
    val pool = models.filterNot { heavy.containsMatchIn(hay(it)) }.ifEmpty { models }
    val rules = listOf(
        Regex("""flash.*low|low.*flash"""),
        Regex("""flash[-_\s]?lite|\bmini\b"""),
        Regex("""flash"""),
        Regex("""haiku"""),
        Regex("""lite|small""")
    )
    for (r in rules) {
        pool.firstOrNull { r.containsMatchIn(hay(it)) }?.let { return it }
    }
    return pool.first()
}

private fun serializeModelsJson(models: List<AiModelInfo>): String {
    val arr = JSONArray()
    models.forEach { arr.put(JSONObject().put("id", it.id).put("label", it.label)) }
    return arr.toString()
}

internal fun AntigravityHubClient.parseModelsJson(raw: String): List<AiModelInfo> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").trim()
            if (id.isBlank()) null else AiModelInfo(id, o.optString("label").ifBlank { id })
        }
    }.getOrDefault(emptyList())
}

// ---------------- Headless Translation Runtime ----------------

internal suspend fun AntigravityHubClient.prepareForTranslation(
    context: Context,
    settings: AiFeaturesSettings
): Result<List<String>> = withContext(Dispatchers.IO) {
    val app = context.applicationContext
    if (!AntigravityCliManager.isInstalled(app)) {
        return@withContext Result.failure(IllegalStateException("Antigravity CLI is not installed"))
    }
    AntigravityForegroundService.acquire(app, "Translating subtitles with Antigravity…")
    try {
        ensureHubRunning(app).getOrElse {
            AntigravityForegroundService.release(app)
            return@withContext Result.failure(it)
        }
        if (!checkHasValidAuth()) {
            AntigravityForegroundService.release(app)
            return@withContext Result.failure(IllegalStateException("Not signed in to Antigravity"))
        }
        val models = mutableAuthState.value.models.ifEmpty {
            loadModels(app, forceRefresh = false).getOrDefault(emptyList())
        }
        Result.success(buildModelCandidates(settings, models))
    } catch (e: Exception) {
        AntigravityForegroundService.release(app)
        Result.failure(e)
    }
}

internal fun AntigravityHubClient.finishTranslation(context: Context) {
    AntigravityForegroundService.release(context.applicationContext)
}

private fun AntigravityHubClient.buildModelCandidates(
    settings: AiFeaturesSettings,
    models: List<AiModelInfo>
): List<String> {
    val out = LinkedHashSet<String>()
    if (!settings.antigravityAutoModel && settings.selectedModelId.isNotBlank()) {
        out.add(settings.selectedModelId)
    }
    pickFastestModel(models)?.id?.let { out.add(it) }
    models.forEach { if (out.size < AntigravityHubClient.MAX_MODEL_CANDIDATES) out.add(it.id) }
    // Never hardcode stale MODEL_PLACEHOLDER_M319: empty string means omit requestedModel
    return if (out.isEmpty()) listOf("") else out.take(AntigravityHubClient.MAX_MODEL_CANDIDATES)
}

internal suspend fun AntigravityHubClient.translateStructuredWithHub(
    context: Context,
    prompt: String,
    expectedIds: Set<Int>,
    initialCandidates: List<String>,
    parseResponse: (String, Set<Int>) -> Result<Map<Int, String>>
): Result<Map<Int, String>> = withContext(Dispatchers.IO) {
    val app = context.applicationContext
    var candidates = initialCandidates.ifEmpty { listOf("") }
    var refreshedModels = false
    var lastError: Throwable? = null

    var i = 0
    while (i < candidates.size && i < AntigravityHubClient.MAX_MODEL_CANDIDATES) {
        val modelId = candidates[i]
        val rawResult = runCascadePrompt(app, prompt, modelId)
        val rawText = rawResult.getOrElse { err ->
            lastError = err
            val msg = err.message.orEmpty().lowercase()
            if (!refreshedModels && msg.contains("unknown model")) {
                refreshedModels = true
                val fresh = loadModels(app, forceRefresh = true).getOrDefault(emptyList())
                if (fresh.isNotEmpty()) {
                    candidates = (listOfNotNull(pickFastestModel(fresh)?.id) + fresh.map { it.id })
                        .distinct().take(AntigravityHubClient.MAX_MODEL_CANDIDATES)
                    i = 0
                    continue
                }
            }
            i++
            continue
        }

        val parsed = parseResponse(rawText, expectedIds)
        if (parsed.isSuccess) return@withContext parsed

        // One JSON repair retry only on malformed JSON / missing IDs
        val repairPrompt = prompt +
            "\n\nREPAIR: Output ONLY valid raw JSON {\"translations\":[{\"id\":0,\"text\":\"...\"}]} with every input ID exactly once. No markdown fences or commentary."
        val repairRaw = runCascadePrompt(app, repairPrompt, modelId).getOrNull()
        if (repairRaw != null) {
            val repaired = parseResponse(repairRaw, expectedIds)
            if (repaired.isSuccess) return@withContext repaired
            lastError = repaired.exceptionOrNull()
        } else {
            lastError = parsed.exceptionOrNull()
        }
        i++
    }
    Result.failure(lastError ?: IllegalStateException("Antigravity translation failed"))
}

private suspend fun AntigravityHubClient.runCascadePrompt(
    app: Context,
    prompt: String,
    modelId: String
): Result<String> {
    val wsUri = AntigravityCliManager.workspaceDir(app).toURI().toString()
    val startBody = JSONObject()
        .put("workspaceUris", JSONArray().put(wsUri))
        .put("overrideWorkspaceUris", JSONArray().put(wsUri))
    val started = rpcCall("StartCascade", startBody).getOrElse { return Result.failure(it) }
    val cascadeId = started.optString("cascadeId")
        .ifBlank { started.optJSONObject("cascade")?.optString("cascadeId").orEmpty() }
    if (cascadeId.isBlank()) return Result.failure(IllegalStateException("StartCascade returned empty cascadeId"))

    try {
        val planner = JSONObject()
            .put(
                "toolConfig",
                JSONObject()
                    .put(
                        "runCommand",
                        JSONObject().put(
                            "autoCommandConfig",
                            JSONObject().put("autoExecutionPolicy", "CASCADE_COMMANDS_AUTO_EXECUTION_OFF")
                        )
                    )
                    .put("notifyUser", JSONObject())
            )
        if (modelId.isNotBlank()) {
            planner.put("requestedModel", JSONObject().put("model", modelId))
        }
        val cascadeConfig = JSONObject()
            .put("plannerConfig", planner)
            .put("executorConfig", JSONObject().put("useCoreDirect", true))
            .put("conversationHistoryConfig", JSONObject())

        val msgBody = JSONObject()
            .put("cascadeId", cascadeId)
            .put("items", JSONArray().put(JSONObject().put("text", prompt)))
            .put("cascadeConfig", cascadeConfig)

        rpcCall("SendUserCascadeMessage", msgBody).getOrElse { return Result.failure(it) }

        val startMs = System.currentTimeMillis()
        val deadline = startMs + 120_000L
        while (System.currentTimeMillis() < deadline) {
            val elapsed = System.currentTimeMillis() - startMs
            delay(if (elapsed < 3000L) 150L else 250L)

            val stepsResp = rpcCall("GetCascadeTrajectorySteps", JSONObject().put("cascadeId", cascadeId), pollHttp)
                .getOrNull() ?: continue
            val steps = stepsResp.optJSONArray("steps") ?: JSONArray()
            var lastPlannerText: String? = null
            var errorText: String? = null
            var done = false

            for (i in 0 until steps.length()) {
                val step = steps.optJSONObject(i) ?: continue
                val type = step.optString("type")
                val status = step.optString("status")

                if (type.contains("ERROR", true) || status.contains("ERROR", true) || step.has("errorMessage")) {
                    extractErrorText(app, step)?.let { errorText = it }
                }
                if (type.contains("PLANNER_RESPONSE", true) || step.has("plannerResponse")) {
                    val pr = step.optJSONObject("plannerResponse")
                    val txt = pr?.optString("response")
                        ?.ifBlank { pr.optString("modifiedResponse") }
                        ?.ifBlank { pr.optString("text") }
                    if (!txt.isNullOrBlank()) lastPlannerText = txt
                    if (status.contains("DONE", true) && !txt.isNullOrBlank()) done = true
                }
            }
            if (errorText != null && lastPlannerText.isNullOrBlank()) {
                return Result.failure(IllegalStateException(errorText))
            }
            if (done && !lastPlannerText.isNullOrBlank()) {
                return Result.success(lastPlannerText!!)
            }
            val topStatus = stepsResp.optString("status")
            if (topStatus.contains("IDLE", true) || topStatus.contains("DONE", true)) {
                if (!lastPlannerText.isNullOrBlank()) return Result.success(lastPlannerText!!)
                if (errorText != null) return Result.failure(IllegalStateException(errorText))
            }
        }
        return Result.failure(IllegalStateException("Antigravity request timed out"))
    } finally {
        // Fire-and-forget cleanup so workers never block between batches
        bgScope.launch {
            runCatching { rpcCall("DeleteCascadeTrajectory", JSONObject().put("cascadeId", cascadeId), pollHttp) }
        }
    }
}

private fun AntigravityHubClient.extractErrorText(app: Context, step: JSONObject): String? {
    val errObj = step.optJSONObject("errorMessage")?.optJSONObject("error")
        ?: step.optJSONObject("errorMessage")
        ?: step.optJSONObject("error")
    val priority = listOf("shortError", "modelErrorMessage", "details", "fullError", "message", "userErrorMessage")
    if (errObj != null) {
        for (k in priority) {
            val v = errObj.optString(k).trim()
            if (v.isNotBlank()) return sanitize(v)
        }
    }
    val direct = step.optString("errorMessage").trim().ifBlank { step.optString("message").trim() }
    if (direct.isNotBlank()) return sanitize(direct)
    return latestCliLogHint(app)
}
