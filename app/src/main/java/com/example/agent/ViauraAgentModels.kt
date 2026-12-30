package com.example.agent

/**
 * Data models for the Viaura AI Agent (chat sessions, messages, actions, and voice settings).
 * Feature: Viaura AI Agent (Antigravity). Entry point: ViauraAgentController.
 * Documented in: brain/categories/settings.md.
 */
enum class AgentRole { USER, ASSISTANT, SYSTEM }

enum class AgentVoiceStyle(
    val id: String,
    val label: String,
    val rate: Float,
    val pitch: Float
) {
    NATURAL("natural", "Natural", 1.0f, 1.0f),
    WARM("warm", "Warm", 0.94f, 0.92f),
    CALM("calm", "Calm", 0.88f, 0.96f),
    FAST("fast", "Fast", 1.18f, 1.02f);

    companion object {
        fun fromId(id: String?): AgentVoiceStyle =
            entries.firstOrNull { it.id == id } ?: NATURAL
    }
}

data class AgentVoiceOption(
    val id: String,
    val label: String,
    val localeTag: String,
    val isOffline: Boolean
)

data class AgentRenamePreviewItem(
    val path: String,
    val currentName: String,
    val newName: String
)

data class AgentPendingRename(
    val id: String,
    val items: List<AgentRenamePreviewItem>,
    val status: String = "pending" // pending | applied | cancelled | failed
)

data class AgentActionChip(
    val label: String,
    val ok: Boolean
)

data class AgentMessage(
    val id: String,
    val role: AgentRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val actions: List<AgentActionChip> = emptyList(),
    val pendingRename: AgentPendingRename? = null
)

data class AgentChatSession(
    val id: String,
    val title: String,
    val cascadeId: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<AgentMessage> = emptyList()
)

data class ViauraAgentUiState(
    val sessions: List<AgentChatSession> = emptyList(),
    val activeSessionId: String = "",
    val isSending: Boolean = false,
    val statusText: String = "",
    val error: String = "",
    val selectedModelId: String = "",
    val voiceId: String = "",
    val voiceStyle: AgentVoiceStyle = AgentVoiceStyle.NATURAL,
    val availableVoices: List<AgentVoiceOption> = emptyList(),
    val isDictating: Boolean = false,
    val partialSpeechText: String = "",
    val isCallActive: Boolean = false,
    val callPhase: String = "idle", // idle | listening | thinking | speaking
    val isCallMuted: Boolean = false,
    val isSpeaking: Boolean = false
) {
    val activeSession: AgentChatSession?
        get() = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
}
