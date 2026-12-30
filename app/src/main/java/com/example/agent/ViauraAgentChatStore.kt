package com.example.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local JSON persistence for Viaura AI Agent chats and voice preferences.
 * Excluded from Android Auto Backup via backup_rules.xml / data_extraction_rules.xml.
 * Entry point: ViauraAgentController. Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentChatStore {
    private const val FILE_NAME = "agent_chats.json"
    private const val PREFS = "viaura_agent_prefs"
    private const val K_ACTIVE = "active_chat_id"
    private const val K_MODEL = "selected_model_id"
    private const val K_VOICE_ID = "voice_id"
    private const val K_VOICE_STYLE = "voice_style"
    private const val MAX_SESSIONS = 60

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadActiveId(context: Context): String = prefs(context).getString(K_ACTIVE, "").orEmpty()
    fun saveActiveId(context: Context, id: String) {
        prefs(context).edit().putString(K_ACTIVE, id).apply()
    }

    fun loadModelId(context: Context): String = prefs(context).getString(K_MODEL, "").orEmpty()
    fun saveModelId(context: Context, id: String) {
        prefs(context).edit().putString(K_MODEL, id).apply()
    }

    fun loadVoiceId(context: Context): String = prefs(context).getString(K_VOICE_ID, "").orEmpty()
    fun saveVoiceId(context: Context, id: String) {
        prefs(context).edit().putString(K_VOICE_ID, id).apply()
    }

    fun loadVoiceStyle(context: Context): AgentVoiceStyle =
        AgentVoiceStyle.fromId(prefs(context).getString(K_VOICE_STYLE, AgentVoiceStyle.NATURAL.id))

    fun saveVoiceStyle(context: Context, style: AgentVoiceStyle) {
        prefs(context).edit().putString(K_VOICE_STYLE, style.id).apply()
    }

    @Synchronized
    fun loadSessions(context: Context): List<AgentChatSession> {
        val f = file(context)
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { i -> decodeSession(arr.optJSONObject(i)) }
                .sortedByDescending { it.updatedAtMs }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveSessions(context: Context, sessions: List<AgentChatSession>) {
        runCatching {
            val f = file(context)
            // Avoid keeping deleted/empty placeholder history on disk.
            val nonEmpty = sessions.filter { it.messages.isNotEmpty() || it.cascadeId.isNotBlank() }
            if (nonEmpty.isEmpty()) {
                if (f.exists()) f.delete()
                return
            }
            val trimmed = nonEmpty.sortedByDescending { it.updatedAtMs }.take(MAX_SESSIONS)
            val arr = JSONArray()
            trimmed.forEach { arr.put(encodeSession(it)) }
            f.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    /** Permanently removes all persisted chat history and active chat pointer from disk. */
    @Synchronized
    fun deleteAllData(context: Context) {
        runCatching {
            val f = file(context)
            if (f.exists()) {
                f.writeText("", Charsets.UTF_8)
                f.delete()
            }
        }
        runCatching {
            prefs(context).edit().remove(K_ACTIVE).commit()
        }
    }

    private fun encodeSession(s: AgentChatSession): JSONObject = JSONObject().apply {
        put("id", s.id)
        put("title", s.title)
        put("cascadeId", s.cascadeId)
        put("createdAtMs", s.createdAtMs)
        put("updatedAtMs", s.updatedAtMs)
        put("messages", JSONArray().apply {
            s.messages.takeLast(120).forEach { m -> put(encodeMessage(m)) }
        })
    }

    private fun encodeMessage(m: AgentMessage): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("role", m.role.name)
        put("text", m.text)
        put("timestampMs", m.timestampMs)
        if (m.actions.isNotEmpty()) {
            put("actions", JSONArray().apply {
                m.actions.forEach { a ->
                    put(JSONObject().put("label", a.label).put("ok", a.ok))
                }
            })
        }
        m.pendingRename?.let { pr ->
            put("pendingRename", JSONObject().apply {
                put("id", pr.id)
                put("status", pr.status)
                put("items", JSONArray().apply {
                    pr.items.forEach { itObj ->
                        put(JSONObject()
                            .put("path", itObj.path)
                            .put("currentName", itObj.currentName)
                            .put("newName", itObj.newName))
                    }
                })
            })
        }
    }

    private fun decodeSession(o: JSONObject?): AgentChatSession? {
        if (o == null) return null
        val id = o.optString("id").ifBlank { return null }
        val msgs = o.optJSONArray("messages")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> decodeMessage(arr.optJSONObject(i)) }
        }.orEmpty()
        return AgentChatSession(
            id = id,
            title = o.optString("title").ifBlank { "New Chat" },
            cascadeId = o.optString("cascadeId"),
            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
            updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
            messages = msgs
        )
    }

    private fun decodeMessage(o: JSONObject?): AgentMessage? {
        if (o == null) return null
        val id = o.optString("id").ifBlank { return null }
        val role = runCatching { AgentRole.valueOf(o.optString("role")) }.getOrDefault(AgentRole.ASSISTANT)
        val actions = o.optJSONArray("actions")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val a = arr.optJSONObject(i) ?: return@mapNotNull null
                AgentActionChip(a.optString("label"), a.optBoolean("ok", true))
            }
        }.orEmpty()
        val pr = o.optJSONObject("pendingRename")?.let { p ->
            val items = p.optJSONArray("items")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val itObj = arr.optJSONObject(i) ?: return@mapNotNull null
                    AgentRenamePreviewItem(
                        path = itObj.optString("path"),
                        currentName = itObj.optString("currentName"),
                        newName = itObj.optString("newName")
                    )
                }
            }.orEmpty()
            AgentPendingRename(
                id = p.optString("id"),
                items = items,
                status = p.optString("status", "pending")
            )
        }
        return AgentMessage(
            id = id,
            role = role,
            text = o.optString("text"),
            timestampMs = o.optLong("timestampMs", System.currentTimeMillis()),
            actions = actions,
            pendingRename = pr
        )
    }
}
