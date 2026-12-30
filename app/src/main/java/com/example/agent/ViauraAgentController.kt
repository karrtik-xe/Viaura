package com.example.agent

import android.content.Context
import android.content.Intent
import com.example.ai.AntigravityHubClient
import com.example.ui.screens.AudioTrackItem
import com.example.util.DownloadStatus
import com.example.util.DownloadStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Coordinates Viaura AI Agent chats, safe actions, downloads monitoring, voice typing (with fallback),
 * and live voice call mode (floating mini player + live chat transcript).
 * Documented in: brain/categories/settings.md.
 */
object ViauraAgentController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ViauraAgentUiState())
    val state: StateFlow<ViauraAgentUiState> = _state.asStateFlow()

    @Volatile private var initialized = false
    @Volatile private var voiceEngine: ViauraAgentVoiceEngine? = null
    @Volatile private var hostHooks: AgentHostHooks? = null
    private var activeJob: Job? = null
    private val watchedDownloads = mutableSetOf<String>()

    fun attach(context: Context, hooks: AgentHostHooks) {
        val app = context.applicationContext
        hostHooks = hooks
        if (!initialized) {
            initialized = true
            val loaded = ViauraAgentChatStore.loadSessions(app)
            val activeId = ViauraAgentChatStore.loadActiveId(app)
                .takeIf { id -> loaded.any { it.id == id } }
                ?: loaded.firstOrNull()?.id.orEmpty()
            val sessions = if (loaded.isEmpty()) listOf(blankSession()) else loaded
            _state.update {
                it.copy(
                    sessions = sessions,
                    activeSessionId = activeId.ifBlank { sessions.first().id },
                    selectedModelId = ViauraAgentChatStore.loadModelId(app),
                    voiceId = ViauraAgentChatStore.loadVoiceId(app),
                    voiceStyle = ViauraAgentChatStore.loadVoiceStyle(app)
                )
            }
            voiceEngine = ViauraAgentVoiceEngine(app).also { ve ->
                ve.initTts { voices ->
                    _state.update { s ->
                        val picked = s.voiceId.takeIf { id -> voices.any { it.id == id } }
                            ?: voices.firstOrNull()?.id.orEmpty()
                        s.copy(availableVoices = voices, voiceId = picked)
                    }
                }
            }
            watchDownloads(app)
        }
        AntigravityHubClient.ensureModelsLoaded(app, force = false)
    }

    private fun watchDownloads(app: Context) {
        scope.launch {
            DownloadStore.items.collect { list ->
                val doneNow = list.filter { it.source in watchedDownloads && it.status == DownloadStatus.COMPLETED }
                doneNow.forEach { item ->
                    watchedDownloads.remove(item.source)
                    appendSystemMessage(app, "Download complete: **${item.title}**!")
                }
            }
        }
    }

    private fun appendSystemMessage(app: Context, text: String) {
        val current = _state.value.activeSession ?: return
        val msg = AgentMessage(
            id = UUID.randomUUID().toString(),
            role = AgentRole.ASSISTANT,
            text = text,
            actions = listOf(AgentActionChip("Completed", true))
        )
        upsertSession(current.copy(updatedAtMs = System.currentTimeMillis(), messages = current.messages + msg))
        persist(app)
    }

    fun setSheetVisible(visible: Boolean) = _state.update { it.copy(showAgentSheet = visible) }

    fun recognizerIntent(): Intent? = voiceEngine?.buildRecognizerIntent()

    private fun blankSession() = AgentChatSession(id = UUID.randomUUID().toString(), title = "New Chat")

    private fun persist(context: Context) {
        ViauraAgentChatStore.saveSessions(context.applicationContext, _state.value.sessions)
        ViauraAgentChatStore.saveActiveId(context.applicationContext, _state.value.activeSessionId)
    }

    fun newChat(context: Context) {
        val fresh = blankSession()
        _state.update { it.copy(sessions = listOf(fresh) + it.sessions, activeSessionId = fresh.id, error = "") }
        persist(context)
    }

    fun selectChat(context: Context, sessionId: String) {
        if (_state.value.sessions.none { it.id == sessionId }) return
        _state.update { it.copy(activeSessionId = sessionId, error = "") }
        persist(context)
    }

    fun deleteChat(context: Context, sessionId: String) {
        val target = _state.value.sessions.firstOrNull { it.id == sessionId } ?: return
        scope.launch { ViauraAgentClient.deleteCascade(target.cascadeId) }
        val remaining = _state.value.sessions.filterNot { it.id == sessionId }
        val updated = if (remaining.isEmpty()) listOf(blankSession()) else remaining
        val nextActive = if (_state.value.activeSessionId == sessionId) updated.first().id else _state.value.activeSessionId
        _state.update { it.copy(sessions = updated, activeSessionId = nextActive) }
        persist(context)
    }

    fun selectModel(context: Context, modelId: String) {
        _state.update { it.copy(selectedModelId = modelId) }
        ViauraAgentChatStore.saveModelId(context.applicationContext, modelId)
    }

    fun selectVoice(context: Context, voiceId: String) {
        _state.update { it.copy(voiceId = voiceId) }
        ViauraAgentChatStore.saveVoiceId(context.applicationContext, voiceId)
    }

    fun selectVoiceStyle(context: Context, style: AgentVoiceStyle) {
        _state.update { it.copy(voiceStyle = style) }
        ViauraAgentChatStore.saveVoiceStyle(context.applicationContext, style)
    }

    fun previewVoice(context: Context) {
        val s = _state.value
        voiceEngine?.speak("नमस्ते! मैं Viaura AI हूँ। बताओ क्या help करूँ?", s.voiceId, s.voiceStyle) {}
    }

    fun clearError() = _state.update { it.copy(error = "") }

    fun sendMessage(context: Context, rawText: String, fromCall: Boolean = false) {
        val text = rawText.trim()
        if (text.isBlank() || _state.value.isSending) return
        val app = context.applicationContext
        val current = _state.value.activeSession ?: blankSession()
        val userMsg = AgentMessage(UUID.randomUUID().toString(), AgentRole.USER, text)
        val newTitle = if (current.messages.isEmpty() || current.title == "New Chat") {
            text.take(36).trim().ifBlank { "Chat" }
        } else current.title
        val withUser = current.copy(
            title = newTitle, updatedAtMs = System.currentTimeMillis(), messages = current.messages + userMsg
        )
        upsertSession(withUser)
        persist(app)

        _state.update {
            it.copy(
                isSending = true, statusText = "Thinking...", error = "",
                callPhase = if (fromCall) "thinking" else it.callPhase,
                lastSpokenOrReply = if (fromCall) text else it.lastSpokenOrReply
            )
        }

        activeJob = scope.launch {
            try {
                val reply = ViauraAgentClient.sendTurn(
                    context = app,
                    existingCascadeId = current.cascadeId,
                    userMessage = text,
                    hostContext = ViauraAgentActionExecutor.buildContextSnippet(app, hostHooks),
                    selectedModelId = _state.value.selectedModelId
                )
                val exec = ViauraAgentActionExecutor.executeAll(
                    context = app,
                    actions = reply.actions,
                    host = hostHooks,
                    onBackgroundUpdate = { msg -> _state.update { it.copy(statusText = msg) } },
                    onDownloadEnqueued = { _, url -> watchedDownloads.add(url) }
                )
                val fullText = buildString {
                    append(reply.replyText)
                    if (exec.notes.isNotEmpty()) append("\n\n").append(exec.notes.joinToString("\n"))
                }
                val botMsg = AgentMessage(
                    id = UUID.randomUUID().toString(),
                    role = AgentRole.ASSISTANT,
                    text = fullText,
                    actions = exec.chips,
                    pendingRename = exec.pendingRename,
                    pendingDownload = exec.pendingDownload,
                    onlineResults = exec.onlineResults
                )
                val latest = _state.value.sessions.firstOrNull { it.id == current.id } ?: withUser
                upsertSession(latest.copy(
                    cascadeId = reply.cascadeId,
                    updatedAtMs = System.currentTimeMillis(),
                    messages = latest.messages + botMsg
                ))
                persist(app)
                _state.update { it.copy(isSending = false, statusText = "", lastSpokenOrReply = reply.replyText) }

                if (_state.value.isCallActive) speakAndContinueCall(app, reply.replyText)
            } catch (e: CancellationException) {
                _state.update { it.copy(isSending = false, statusText = "") }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isSending = false, statusText = "", error = e.message ?: "Request failed",
                        callPhase = if (it.isCallActive) "idle" else it.callPhase
                    )
                }
            }
        }
    }

    fun stopGenerating() {
        activeJob?.cancel()
        activeJob = null
        _state.update { it.copy(isSending = false, statusText = "") }
    }

    fun pickDownloadQuality(context: Context, sessionId: String, downloadId: String, opt: AgentDownloadQualityOption) {
        val app = context.applicationContext
        val session = _state.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val pending = session.messages.firstOrNull { it.pendingDownload?.id == downloadId }?.pendingDownload ?: return
        scope.launch {
            _state.update { it.copy(statusText = "Starting ${opt.label} download...") }
            val (ok, label) = ViauraAgentActionExecutor.enqueueOnlineDownload(
                app, pending.url, opt.isAudio, opt.maxHeight
            ) { st -> _state.update { it.copy(statusText = st) } }
            if (ok) watchedDownloads.add(pending.url)
            val messages = session.messages.map { m ->
                if (m.pendingDownload?.id == downloadId) {
                    m.copy(
                        pendingDownload = m.pendingDownload.copy(status = if (ok) "started" else "failed"),
                        actions = m.actions + AgentActionChip(label, ok)
                    )
                } else m
            }
            upsertSession(session.copy(messages = messages, updatedAtMs = System.currentTimeMillis()))
            persist(app)
            _state.update { it.copy(statusText = "") }
        }
    }

    fun playOnlineCard(context: Context, result: AgentOnlineResult) {
        val app = context.applicationContext
        scope.launch {
            if (result.isAudio) {
                val track = AudioTrackItem(
                    id = -(kotlin.math.abs(result.url.hashCode().toLong())),
                    uri = android.net.Uri.parse(result.url),
                    title = result.title,
                    artist = result.subtitle.ifBlank { "YouTube Music" },
                    album = "Online Music",
                    durationMs = 0L,
                    path = result.url,
                    sizeBytes = 0L,
                    format = "M4A",
                    thumbnailUrl = result.thumbnailUrl
                )
                ViauraAgentActionExecutor.playOnlineTrack(app, track, listOf(track))
            } else {
                val v = com.example.ui.screens.VideoItem(
                    id = result.url.hashCode().toLong(),
                    uri = android.net.Uri.parse(result.url),
                    displayName = result.title,
                    path = result.url,
                    sizeBytes = 0L,
                    durationMs = 0L,
                    dateModified = System.currentTimeMillis() / 1000L,
                    isNew = false
                )
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    hostHooks?.playVideo?.invoke(v, listOf(v))
                }
            }
        }
    }

    fun confirmRename(context: Context, sessionId: String, renameId: String, approve: Boolean) {
        val app = context.applicationContext
        val session = _state.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val pending = session.messages.firstOrNull { it.pendingRename?.id == renameId }?.pendingRename ?: return
        if (!approve) {
            updateRenameStatus(app, sessionId, renameId, "cancelled", AgentActionChip("Rename cancelled", false))
            return
        }
        scope.launch {
            val (ok, label) = ViauraAgentActionExecutor.confirmRename(app, pending, hostHooks)
            updateRenameStatus(app, sessionId, renameId, if (ok) "applied" else "failed", AgentActionChip(label, ok))
        }
    }

    private fun updateRenameStatus(
        app: Context, sessionId: String, renameId: String, status: String, chip: AgentActionChip
    ) {
        val session = _state.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val messages = session.messages.map { m ->
            if (m.pendingRename?.id == renameId) {
                m.copy(pendingRename = m.pendingRename.copy(status = status), actions = m.actions + chip)
            } else m
        }
        upsertSession(session.copy(messages = messages, updatedAtMs = System.currentTimeMillis()))
        persist(app)
    }

    private fun upsertSession(updated: AgentChatSession) {
        _state.update { s ->
            val exists = s.sessions.any { it.id == updated.id }
            val next = if (exists) s.sessions.map { if (it.id == updated.id) updated else it }
            else listOf(updated) + s.sessions
            s.copy(sessions = next.sortedByDescending { it.updatedAtMs }, activeSessionId = updated.id)
        }
    }

    // ---------------- Voice Typing (with Activity Fallback) ----------------

    fun toggleDictation(
        hostContext: Context,
        onFinalText: (String) -> Unit,
        onActivityFallback: () -> Unit
    ) {
        if (_state.value.isDictating) {
            voiceEngine?.stopListening()
            _state.update { it.copy(isDictating = false, partialSpeechText = "", voiceLevel = 0f) }
            return
        }
        _state.update { it.copy(isDictating = true, partialSpeechText = "", error = "") }
        voiceEngine?.startListening(
            hostContext = hostContext,
            onPartial = { p -> _state.update { it.copy(partialSpeechText = p) } },
            onLevel = { lvl -> _state.update { it.copy(voiceLevel = lvl) } },
            onResult = { finalText ->
                _state.update { it.copy(isDictating = false, partialSpeechText = "", voiceLevel = 0f) }
                onFinalText(finalText)
            },
            onError = { err, fallback ->
                _state.update { it.copy(isDictating = false, partialSpeechText = "", voiceLevel = 0f, error = err.ifBlank { it.error }) }
                if (fallback) onActivityFallback()
            }
        )
    }

    // ---------------- Live Call Mode ----------------

    fun startCall(hostContext: Context) {
        _state.update {
            it.copy(
                isCallActive = true, isCallMinimized = false, isCallMuted = false,
                callPhase = "listening", lastSpokenOrReply = "Listening...", error = ""
            )
        }
        listenForCallTurn(hostContext)
    }

    fun minimizeCall() = _state.update { it.copy(isCallMinimized = true, showAgentSheet = false) }

    fun expandCallToChat() = _state.update { it.copy(isCallMinimized = false, showAgentSheet = true) }

    fun endCall() {
        voiceEngine?.stopListening()
        voiceEngine?.stopSpeaking()
        _state.update {
            it.copy(isCallActive = false, isCallMinimized = false, callPhase = "idle", isSpeaking = false, voiceLevel = 0f, partialSpeechText = "")
        }
    }

    fun toggleCallMute(hostContext: Context) {
        val next = !_state.value.isCallMuted
        _state.update { it.copy(isCallMuted = next, voiceLevel = 0f) }
        if (next) {
            voiceEngine?.stopListening()
            if (_state.value.callPhase == "listening") _state.update { it.copy(callPhase = "idle") }
        } else if (_state.value.isCallActive && !_state.value.isSpeaking && !_state.value.isSending) {
            listenForCallTurn(hostContext)
        }
    }

    private fun listenForCallTurn(hostContext: Context) {
        if (!_state.value.isCallActive || _state.value.isCallMuted) return
        _state.update { it.copy(callPhase = "listening", partialSpeechText = "") }
        voiceEngine?.startListening(
            hostContext = hostContext,
            onPartial = { p -> _state.update { it.copy(partialSpeechText = p, lastSpokenOrReply = p) } },
            onLevel = { lvl -> _state.update { it.copy(voiceLevel = lvl) } },
            onResult = { spoken ->
                _state.update { it.copy(partialSpeechText = "", voiceLevel = 0f) }
                sendMessage(hostContext, spoken, fromCall = true)
            },
            onError = { err, _ ->
                if (_state.value.isCallActive && !_state.value.isCallMuted && err.isBlank()) {
                    scope.launch { delay(350); listenForCallTurn(hostContext) }
                } else {
                    _state.update { it.copy(error = err.ifBlank { it.error }, callPhase = "idle", voiceLevel = 0f) }
                }
            }
        )
    }

    private fun speakAndContinueCall(app: Context, text: String) {
        val s = _state.value
        _state.update { it.copy(callPhase = "speaking", isSpeaking = true, lastSpokenOrReply = text) }
        voiceEngine?.speak(text, s.voiceId, s.voiceStyle) {
            _state.update { it.copy(isSpeaking = false, voiceLevel = 0f) }
            if (_state.value.isCallActive && !_state.value.isCallMuted) listenForCallTurn(app)
            else _state.update { it.copy(callPhase = "idle") }
        }
    }
}
