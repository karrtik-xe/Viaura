package com.example.agent

import android.content.Context
import android.net.Uri
import com.example.ai.AntigravityCliManager
import com.example.ai.AntigravityForegroundService
import com.example.ai.AntigravityHubClient
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Persistent-cascade RPC client talking exclusively to AntigravityHubClient for multi-turn agent chat.
 * Uses structured JSON tool-calling (never grants raw shell command execution).
 * Entry point: ViauraAgentController. Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentClient {

    data class AgentReply(
        val cascadeId: String,
        val replyText: String,
        val actions: JSONArray?
    )

    private const val SYSTEM_PROMPT = """
You are Viaura AI, the built-in assistant inside the Viaura Android video/audio player.
Reply briefly in the user's language (easy conversational Hindustani/English if user writes Hinglish/Hindi).
Do NOT use any CLI tools or shell commands.
ALWAYS respond with ONLY a valid JSON object (no markdown fences) in this exact format:
{"reply":"short helpful answer","actions":[]}

Available safe actions inside "actions":
- {"type":"play_last_video"} — play the last watched video
- {"type":"play_video","query":"name"} — play a matching offline library video
- {"type":"play_offline_audio","query":"song"} — play a matching offline audio track
- {"type":"play_online_song","query":"song name"} — search & play a song online
- {"type":"search_online_music","query":"song"} — list online songs
- {"type":"search_online_videos","query":"title"} — list online videos
- {"type":"search_online_channel","query":"channel"} — look up a channel
- {"type":"download_online_video","query":"title","quality":"720p"} — download online video (omit "quality" to let user pick quality!)
- {"type":"download_online_audio","query":"song"} — download online audio
- {"type":"set_setting","key":"darkMode|lightMode|amoled|liquidGlass|haptics|backgroundPlayback|showRecentsTab|showMediaServersTab|showMusicTab|autoSkipIntro|autoSkipOutro|rememberBrightness|autoPip|videoMiniPlayer|pinnedLayout|deband|smoothMotion|autoFrameRate|audioPassthrough|brightnessGestures|volumeGestures|pinchToZoom|holdMultiSpeed|lockScreenSingleTapPlayPause|enableDoubleTap|anime4k","value":"light|dark|system|true|false"}
- {"type":"open_settings"} — open Settings Dashboard
- {"type":"navigate_tab","tab":"HOME|MUSIC|PLAYLISTS|NETWORK|DOWNLOADS"}
- {"type":"propose_rename","items":[{"path":"/abs/path.mkv","newName":"new.mkv"}]} — video rename preview
- {"type":"propose_audio_rename","items":[{"path":"/abs/path.mp3","newName":"new.mp3"}]} — audio rename preview
- {"type":"translate_subtitle","path":"/abs/path.srt","targetLang":"hi"} — translate subtitle file in background
For Light mode always send {"type":"set_setting","key":"darkMode","value":"light"}.
For Dark mode always send {"type":"set_setting","key":"darkMode","value":"dark"}.
Only include actions when the user actually asked for them.
"""

    private fun send(method: String, body: JSONObject): JSONObject {
        repeat(4) {
            try {
                return AntigravityHubClient.rpc(method, body)
            } catch (e: AntigravityHubClient.RpcException) {
                val field = Regex("""unknown field \\?"(\w+)""").find(e.message.orEmpty())?.groupValues?.get(1)
                // never drop the picture: an answer without it would be made up
                if (field == null || field in setOf("media", "mimeType", "inlineData") || !removeField(body, field)) throw e
            }
        }
        return AntigravityHubClient.rpc(method, body)
    }

    private fun removeField(node: JSONObject, field: String): Boolean {
        if (node.remove(field) != null) return true
        return node.keys().asSequence().toList().any { k ->
            (node.opt(k) as? JSONObject)?.let { removeField(it, field) } == true
        }
    }

    suspend fun ensureCascadeId(context: Context, existingCascadeId: String = ""): String {
        if (!AntigravityCliManager.isInstalled(context)) {
            throw IOException("Install Antigravity CLI in Settings > Advanced > AI Features first")
        }
        AntigravityHubClient.ensureHub(context)
        if (AntigravityHubClient.isSignedInNow() == false) {
            throw IOException("Sign in to Antigravity in Settings > Advanced > AI Features first")
        }
        if (existingCascadeId.isNotBlank()) return existingCascadeId
        val uri = Uri.fromFile(AntigravityHubClient.workspace(context)).toString()
        val started = send(
            "StartCascade",
            JSONObject().put("source", "CORTEX_TRAJECTORY_SOURCE_CASCADE_CLIENT")
                .put("workspaceUris", JSONArray().put(uri))
        )
        return started.optString("cascadeId").ifBlank {
            throw IOException("Antigravity could not start chat session")
        }
    }

    suspend fun sendTurn(
        context: Context,
        existingCascadeId: String,
        userMessage: String,
        hostContext: String,
        selectedModelId: String,
        imageJpeg: ByteArray? = null
    ): AgentReply {
        if (!AntigravityCliManager.isInstalled(context)) {
            throw IOException("Install Antigravity CLI in Settings > Advanced > AI Features first")
        }
        AntigravityForegroundService.acquire(context, "Viaura AI", "Thinking...")
        try {
            val cascadeId = ensureCascadeId(context, existingCascadeId)
            val models = AntigravityHubClient.ui.value.models.ifEmpty {
                runCatching { AntigravityHubClient.fetchModels(context, false) }.getOrDefault(emptyList())
            }
            val chosenModelId = selectedModelId.takeIf { id -> models.any { it.id == id } }
                ?: AntigravityHubClient.pickFastestModel(models)?.id.orEmpty()

            val uri = Uri.fromFile(AntigravityHubClient.workspace(context)).toString()

            val fullPrompt = buildString {
                if (existingCascadeId.isBlank()) append((if (imageJpeg != null) FRAME_PROMPT else SYSTEM_PROMPT).trim()).append("\n\n")
                append("[Viaura Context]\n").append(hostContext).append("\n\n")
                append("[User]\n").append(userMessage)
            }

            val planner = JSONObject()
                .put("useAiCredits", false)
                .put("supportsLatexRendering", false)
                .put(
                    "toolConfig", JSONObject()
                        .put("runCommand", JSONObject().put("autoCommandConfig",
                            JSONObject().put("autoExecutionPolicy", "CASCADE_COMMANDS_AUTO_EXECUTION_OFF")))
                        .put("notifyUser", JSONObject())
                )
            if (chosenModelId.isNotBlank()) {
                planner.put("requestedModel", JSONObject().put("model", chosenModelId))
            }

            val message = JSONObject()
            if (imageJpeg != null) {
                message.put(
                    "media", JSONArray().put(
                        JSONObject().put("mimeType", "image/jpeg")
                            .put("inlineData", android.util.Base64.encodeToString(imageJpeg, android.util.Base64.NO_WRAP))
                    )
                )
            }
            send(
                "SendUserCascadeMessage",
                message.put("cascadeId", cascadeId)
                    .put("items", JSONArray().put(JSONObject().put("text", fullPrompt)))
                    .put("overrideWorkspaceUris", JSONArray().put(uri))
                    .put(
                        "cascadeConfig", JSONObject().put("plannerConfig", planner)
                            .put("executorConfig", JSONObject().put("useCoreDirect", true))
                            .put("conversationHistoryConfig", JSONObject())
                    )
            )

            val begin = System.currentTimeMillis()
            while (System.currentTimeMillis() - begin < 150_000) {
                delay(if (System.currentTimeMillis() - begin < 3000) 150 else 250)
                val response = AntigravityHubClient.rpc("GetCascadeTrajectory", JSONObject().put("cascadeId", cascadeId))
                val steps = response.optJSONObject("trajectory")?.optJSONArray("steps") ?: continue
                var answer = ""
                for (i in 0 until steps.length()) {
                    val step = steps.getJSONObject(i)
                    step.optJSONObject("errorMessage")?.let { err ->
                        val obj = err.optJSONObject("error") ?: err
                        val text = listOf("shortError", "modelErrorMessage", "details", "message", "userErrorMessage")
                            .firstNotNullOfOrNull { obj.optString(it).takeIf { s -> s.isNotBlank() } }
                            ?: "Agent error"
                        throw IOException(AntigravityHubClient.sanitize(text))
                    }
                    step.optJSONObject("plannerResponse")?.let {
                        answer = it.optString("modifiedResponse").ifBlank { it.optString("response") }
                    }
                }
                if (response.optString("status") == "CASCADE_RUN_STATUS_IDLE" && answer.isNotBlank()) {
                    return parseReply(cascadeId, answer)
                }
            }
            throw IOException("Antigravity response timed out")
        } finally {
            AntigravityForegroundService.release(context)
        }
    }

    /** One question about the current Viaura screen (video frame or app list), with safe actions enabled. */
    suspend fun askAboutScreen(
        context: Context,
        jpeg: ByteArray,
        question: String,
        hostContext: String,
        selectedModelId: String
    ): AgentReply {
        val reply = sendTurn(context, "", question, hostContext, selectedModelId, jpeg)
        deleteCascade(reply.cascadeId)
        return reply
    }

    /** One question about one video frame, in its own short-lived conversation. */
    suspend fun askAboutFrame(context: Context, jpeg: ByteArray, question: String, selectedModelId: String): String {
        return askAboutScreen(
            context,
            jpeg,
            question,
            "The attached picture is the current frame of the video player.",
            selectedModelId
        ).replyText
    }

    private const val FRAME_PROMPT = """
You are Viaura AI, the built-in assistant inside the Viaura Android video/audio player.
The user is sharing their Viaura screen with you; the attached picture is what they currently see inside Viaura (a video frame, Online Videos list, Online Music list, or player screen).
Reply briefly in the user's language (easy conversational Hindustani/English, 1-3 short spoken sentences).
If the user asks to download or play a video/song shown on screen, read its exact title/channel from the picture AND match it against "Online videos on screen" in [Viaura Context] when available, then return the matching action.
If you cannot see the picture clearly, say so. Do not use CLI tools or shell commands.
ALWAYS respond with ONLY a valid JSON object (no markdown fences):
{"reply":"short helpful answer","actions":[]}

Available safe actions inside "actions":
- {"type":"download_online_video","query":"exact title","url":"https://... (if in context)","quality":"720p"} — download online video (omit "quality" to ask user)
- {"type":"download_online_audio","query":"exact title","url":"https://... (if in context)"} — download online audio
- {"type":"play_online_song","query":"exact song title"} — play a song online
- {"type":"search_online_videos","query":"exact title"} — search online videos
- {"type":"set_setting","key":"darkMode|amoled|liquidGlass|haptics|backgroundPlayback","value":"light|dark|true|false"}
"""

    fun deleteCascade(cascadeId: String) {
        if (cascadeId.isBlank()) return
        runCatching {
            val body = JSONObject().put("cascadeId", cascadeId)
            AntigravityHubClient.rpc("CancelCascadeInvocation", body)
            AntigravityHubClient.rpc("DeleteCascadeTrajectory", body)
        }
    }

    private fun parseReply(cascadeId: String, raw: String): AgentReply {
        val cleaned = raw.trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start in 0 until end) {
            val obj = runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull()
            if (obj != null && (obj.has("reply") || obj.has("actions"))) {
                return AgentReply(
                    cascadeId = cascadeId,
                    replyText = obj.optString("reply").ifBlank { "Done." },
                    actions = obj.optJSONArray("actions")
                )
            }
        }
        return AgentReply(cascadeId = cascadeId, replyText = cleaned, actions = null)
    }
}
