package com.example.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Plain question / answer chat about one manga chapter, on whatever AI is connected in Settings > Advanced > AI Features
 * (Antigravity, or a cloud provider with an API key).
 * Feature: Manga reader. Entry point: MangaChapterInfoSheet.kt.
 */
object MangaChapterAiChat {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun isConnected(context: Context): Boolean =
        AiFeaturesSettingsStore.load(context).let { it.aiFeaturesEnabled && it.hasUsableModel }

    /** [history] is (fromUser, text), oldest first, ending with the new question. */
    suspend fun reply(context: Context, chapterInfo: String, history: List<Pair<Boolean, String>>): String {
        val s = AiFeaturesSettingsStore.load(context)
        val system = "You are a helpful manga reading companion. Answer in the language of the user's question, briefly. " +
            "You cannot see the page images; you only have the details below plus your own knowledge. " +
            "If you are not sure what happens in this chapter, say so instead of inventing it. " +
            "Do not spoil anything after this chapter.\n\n" + chapterInfo
        val recent = history.takeLast(8)
        if (s.provider == AiProvider.ANTIGRAVITY) {
            val talk = recent.joinToString("\n") { (user, text) -> (if (user) "User: " else "Assistant: ") + text }
            return AntigravityTranslator.ask(context, "$system\nDo not use any tools.\n\n$talk\nAssistant:", s.selectedModelId).trim()
        }
        return withContext(Dispatchers.IO) {
            val anthropic = s.provider == AiProvider.ANTHROPIC
            val base = (if (s.provider == AiProvider.DEFAULT) s.customBaseUrl else s.provider.defaultBaseUrl).trimEnd('/')
            if (base.isBlank()) throw IOException("Base URL is empty")
            val key = AiFeaturesSettingsStore.readApiKey(context)
            val messages = JSONArray()
            if (!anthropic) messages.put(JSONObject().put("role", "system").put("content", system))
            // the conversation has to start with a user turn
            recent.dropWhile { !it.first }.forEach { (user, text) ->
                messages.put(JSONObject().put("role", if (user) "user" else "assistant").put("content", text))
            }
            val payload = JSONObject().put("model", s.selectedModelId).put("messages", messages)
            if (anthropic) payload.put("system", system).put("max_tokens", 2048)
            val request = Request.Builder()
                .url(if (anthropic) "$base/messages" else "$base/chat/completions")
                .apply {
                    if (anthropic) addHeader("x-api-key", key).addHeader("anthropic-version", "2023-06-01")
                    else addHeader("Authorization", "Bearer $key")
                }
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} ${response.message}".trim())
                val json = JSONObject(body)
                val answer = if (anthropic) {
                    val parts = json.optJSONArray("content") ?: JSONArray()
                    (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text").orEmpty() }
                } else {
                    json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
                }
                answer.trim().ifBlank { throw IOException("Empty reply") }
            }
        }
    }
}
