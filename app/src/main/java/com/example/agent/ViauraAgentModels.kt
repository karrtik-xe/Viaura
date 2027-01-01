package com.example.agent

/**
 * Data models for the Viaura AI Agent (chats, messages, actions, voice state, downloads & online cards).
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
    val newName: String,
    val isAudio: Boolean = false
)

data class AgentPendingRename(
    val id: String,
    val items: List<AgentRenamePreviewItem>,
    val status: String = "pending" // pending | applied | cancelled | failed
)

data class AgentDownloadQualityOption(
    val label: String,
    val isAudio: Boolean,
    val maxHeight: Int = 0
)

data class AgentPendingDownload(
    val id: String,
    val url: String,
    val title: String,
    val channel: String,
    val isAudioOnly: Boolean = false,
    val options: List<AgentDownloadQualityOption> = emptyList(),
    val status: String = "pending" // pending | started | completed | cancelled | failed
)

data class AgentOnlineResult(
    val title: String,
    val subtitle: String,
    val url: String,
    val isAudio: Boolean,
    val thumbnailUrl: String? = null
)

data class AgentActionChip(
    val label: String,
    val ok: Boolean
)

data class AgentConfirmItem(
    val path: String,
    val label: String
)

data class AgentPendingConfirm(
    val id: String,
    val kind: String, // delete_videos | move_videos | delete_audio | move_audio
    val items: List<AgentConfirmItem>,
    val destPath: String = "",
    val summary: String,
    val status: String = "pending" // pending | confirmed | cancelled | failed
)

data class AgentMessage(
    val id: String,
    val role: AgentRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val actions: List<AgentActionChip> = emptyList(),
    val pendingRename: AgentPendingRename? = null,
    val pendingDownload: AgentPendingDownload? = null,
    val pendingConfirm: AgentPendingConfirm? = null,
    val onlineResults: List<AgentOnlineResult> = emptyList()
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
    val micLevel: Float = 0f,
    val voiceLevel: Float = 0f,
    val isCallActive: Boolean = false,
    val isCallMinimized: Boolean = false,
    val callPhase: String = "idle", // idle | connecting | listening | thinking | speaking
    val isCallMuted: Boolean = false,
    val isSpeakerOn: Boolean = true,
    val isScreenShareOn: Boolean = false,
    val isSpeaking: Boolean = false,
    val lastSpokenOrReply: String = "",
    val showAgentSheet: Boolean = false
) {
    val activeSession: AgentChatSession?
        get() = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
}
