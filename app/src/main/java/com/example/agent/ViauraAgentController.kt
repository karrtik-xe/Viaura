package com.example.agent

import android.content.Context
import android.content.Intent
import com.example.ai.AntigravityHubClient
import com.example.player.ViauraPlayerController
import com.example.ui.screens.AudioTrackItem
import com.example.util.DownloadStatus
import com.example.util.DownloadStore
import java.lang.ref.WeakReference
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
 * Coordinates Viaura AI Agent chats, safe tool actions, silent AGY PCM voice typing
 * (no Google mic popup/beep), and real-time Fola live voice calls (/voice/ws) with
 * optional Viaura-only screen share.
 * Documented in: brain/categories/settings.md.
 */
object ViauraAgentController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ViauraAgentUiState())
    val state: StateFlow<ViauraAgentUiState> = _state.asStateFlow()

    @Volatile private var initialized = false
    @Volatile private var agyCall: ViauraAgyVoiceCall? = null
    @Volatile private var agyTranscriber: ViauraAgyTranscriber? = null
    @Volatile private var fallbackVoiceEngine: ViauraAgentVoiceEngine? = null
    @Volatile private var hostHooks: AgentHostHooks? = null
    @Volatile private var liveUserMsgId: String = ""
    @Volatile private var liveAgentMsgId: String = ""
    @Volatile private var usingFallbackCall = false
    private var activeJob: Job? = null
    private val watchedDownloads = mutableSetOf<String>()
    @Volatile private var appContext: Context? = null
    @Volatile private var quietVoiceTurn = false
    @Volatile private var speakingOwnText = false
    @Volatile private var speakToken = 0
    @Volatile private var voiceCascadeId = ""

    fun attach(context: Context, hooks: AgentHostHooks) {
        val app = context.applicationContext
        hostHooks = hooks
        appContext = app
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
                    selectedModelId = ViauraAgentChatStore.loadModelId(app)
                )
            }
            agyTranscriber = ViauraAgyTranscriber()
            fallbackVoiceEngine = ViauraAgentVoiceEngine(app)
            agyCall = ViauraAgyVoiceCall(
                context = app,
                onState = { phase, status ->
                    _state.update {
                        it.copy(
                            callPhase = phase,
                            statusText = status,
                            isCallActive = phase != "idle" || it.isCallActive && status.isNotBlank()
                        )
                    }
                    if (phase == "idle") {
                        liveUserMsgId = ""
                        liveAgentMsgId = ""
                    }
                },
                onMicLevel = { lvl -> _state.update { it.copy(micLevel = lvl) } },
                onVoiceLevel = { lvl -> _state.update { it.copy(voiceLevel = lvl, isSpeaking = lvl > 0.02f) } },
                onUserCaption = { text, interim -> upsertLiveCaption(app, isUser = true, text = text, interim = interim) },
                onAgentCaption = { chunk, newTurn -> upsertLiveAgentChunk(app, chunk, newTurn) },
                onConversationMoved = { cid -> voiceCascadeId = cid },
                onFallbackNeeded = { reason ->
                    // Never silently fall back to Android TTS / TalkBack voice during Fola calls.
                    // Stop cleanly and display the exact error in chat so only Fola voice is ever used.
                    _state.update {
                        it.copy(
                            error = reason,
                            isCallActive = false,
                            isCallMinimized = false,
                            isScreenShareOn = false,
                            callPhase = "idle",
                            isSpeaking = false,
                            micLevel = 0f,
                            voiceLevel = 0f
                        )
                    }
                }
            )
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

    private fun upsertLiveCaption(app: Context, isUser: Boolean, text: String, interim: Boolean) {
        val current = _state.value.activeSession ?: return
        _state.update { it.copy(lastSpokenOrReply = text, partialSpeechText = if (interim) text else "") }
        val existingId = if (isUser) liveUserMsgId else liveAgentMsgId
        val nextMsgs = current.messages.toMutableList()
        val idx = if (existingId.isNotBlank()) nextMsgs.indexOfFirst { it.id == existingId } else -1
        if (idx >= 0) {
            nextMsgs[idx] = nextMsgs[idx].copy(text = text)
        } else {
            val newId = UUID.randomUUID().toString()
            if (isUser) liveUserMsgId = newId else liveAgentMsgId = newId
            nextMsgs += AgentMessage(newId, if (isUser) AgentRole.USER else AgentRole.ASSISTANT, text)
        }
        if (!interim && isUser) liveUserMsgId = ""
        val title = if (current.title == "New Chat" && isUser && !interim) text.take(36).trim().ifBlank { "Voice Chat" } else current.title
        upsertSession(current.copy(title = title, messages = nextMsgs, updatedAtMs = System.currentTimeMillis()))
        if (!interim) persist(app)
        if (isUser && !speakingOwnText) {
            // Fola speaks naturally in its own real voice while Viaura executes app actions silently in parallel.
            if (!interim) ViauraAgentCommandRunner.onSpokenSentence(app, text)
        }
    }

    private fun setQuietVoice(quiet: Boolean) {
        quietVoiceTurn = quiet
        agyCall?.setVoiceSuppressed(quiet)
    }

    internal class VideoPlayerBridge(
        val sessionId: Long,
        val controllerRef: WeakReference<ViauraPlayerController>,
        val currentTitle: () -> String,
        val hasNext: () -> Boolean,
        val hasPrevious: () -> Boolean,
        val playNext: () -> Boolean,
        val playPrevious: () -> Boolean,
        val toggleSubtitles: () -> Unit,
        val exitPlayer: () -> Unit
    )

    @Volatile private var videoBridge: VideoPlayerBridge? = null

    fun registerVideoPlayer(
        sessionId: Long,
        controller: ViauraPlayerController,
        currentTitle: () -> String,
        hasNext: () -> Boolean,
        hasPrevious: () -> Boolean,
        playNext: () -> Boolean,
        playPrevious: () -> Boolean,
        toggleSubtitles: () -> Unit,
        exitPlayer: () -> Unit
    ) {
        videoBridge = VideoPlayerBridge(
            sessionId, WeakReference(controller), currentTitle,
            hasNext, hasPrevious, playNext, playPrevious, toggleSubtitles, exitPlayer
        )
    }

    fun unregisterVideoPlayer(sessionId: Long) {
        if (videoBridge?.sessionId == sessionId) videoBridge = null
    }

    internal fun activeVideoPlayer(): VideoPlayerBridge? =
        videoBridge?.takeIf { it.controllerRef.get()?.isAlive == true }

    fun host(): AgentHostHooks? = hostHooks

    /** Home refreshes its hooks whenever it is recreated (for example after leaving the player). */
    fun updateHost(hooks: AgentHostHooks) { hostHooks = hooks }

    fun markScreenShare(on: Boolean) = _state.update { it.copy(isScreenShareOn = on) }

    /**
     * Android TTS / TalkBack is permanently disabled during live Fola voice calls so ONLY
     * Fola's real voice is ever heard (never phone robot TTS for settings, screen share, or replies).
     */
    fun speakAloud(@Suppress("UNUSED_PARAMETER") text: String) {
        if (_state.value.isCallActive) return
        // No phone TTS outside calls either; chat responses remain readable in the sheet.
    }

    /** One-way voice self-mute: unmuting is intentionally manual via the Mute button only. */
    fun muteSelfFromVoice() {
        if (!_state.value.isCallActive || _state.value.isCallMuted) return
        _state.update { it.copy(isCallMuted = true, micLevel = 0f) }
        agyCall?.setMuted(true)
    }

    /** Latest pending delete/move confirmation waiting for user approval (voice or button). */
    fun latestPendingConfirm(): Pair<String, AgentPendingConfirm>? {
        val session = _state.value.activeSession ?: return null
        val msg = session.messages.lastOrNull { it.pendingConfirm?.status == "pending" } ?: return null
        return session.id to msg.pendingConfirm!!
    }

    fun confirmAction(context: Context, sessionId: String, confirmId: String, approve: Boolean) {
        val app = context.applicationContext
        val session = _state.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val pending = session.messages.firstOrNull { it.pendingConfirm?.id == confirmId }?.pendingConfirm ?: return
        if (pending.status != "pending") return
        if (!approve) {
            updateConfirmStatus(app, sessionId, confirmId, "cancelled", AgentActionChip("Cancelled", false))
            return
        }
        scope.launch {
            val (ok, label) = ViauraAgentAppControl.executePendingConfirm(app, pending, hostHooks)
            updateConfirmStatus(app, sessionId, confirmId, if (ok) "confirmed" else "failed", AgentActionChip(label, ok))
        }
    }

    private fun updateConfirmStatus(app: Context, sessionId: String, confirmId: String, status: String, chip: AgentActionChip) {
        val session = _state.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val messages = session.messages.map { m ->
            if (m.pendingConfirm?.id == confirmId) {
                m.copy(pendingConfirm = m.pendingConfirm.copy(status = status), actions = m.actions + chip)
            } else m
        }
        upsertSession(session.copy(messages = messages, updatedAtMs = System.currentTimeMillis()))
        persist(app)
    }

    fun addAgentNote(app: Context, text: String, chips: List<AgentActionChip> = emptyList()) {
        val current = _state.value.activeSession ?: return
        val msg = AgentMessage(id = UUID.randomUUID().toString(), role = AgentRole.ASSISTANT, text = text, actions = chips)
        liveAgentMsgId = ""
        _state.update { it.copy(lastSpokenOrReply = text) }
        upsertSession(current.copy(updatedAtMs = System.currentTimeMillis(), messages = current.messages + msg))
        persist(app)
    }

    /** Executes the actions of an agent reply that was requested by voice and shows the result in the chat. */
    internal suspend fun runActions(app: Context, reply: ViauraAgentClient.AgentReply): Boolean {
        val exec = ViauraAgentActionExecutor.executeAll(
            context = app,
            actions = reply.actions,
            host = hostHooks,
            onBackgroundUpdate = { msg -> _state.update { it.copy(statusText = msg) } },
            onDownloadEnqueued = { _, url -> watchedDownloads.add(url) }
        )
        _state.update { it.copy(statusText = "") }
        if (exec.chips.isEmpty() && exec.notes.isEmpty() && exec.pendingConfirm == null && exec.pendingRename == null && exec.pendingDownload == null && exec.onlineResults.isEmpty()) return false
        val current = _state.value.activeSession ?: return false
        val msg = AgentMessage(
            id = UUID.randomUUID().toString(),
            role = AgentRole.ASSISTANT,
            text = (listOf(reply.replyText) + exec.notes).joinToString("\n"),
            actions = exec.chips,
            pendingRename = exec.pendingRename,
            pendingDownload = exec.pendingDownload,
            pendingConfirm = exec.pendingConfirm,
            onlineResults = exec.onlineResults
        )
        liveAgentMsgId = ""
        upsertSession(current.copy(updatedAtMs = System.currentTimeMillis(), messages = current.messages + msg))
        persist(app)
        return true
    }

    fun onPlayerVisibilityChanged(visible: Boolean) {
        val app = appContext
        if (app == null) ViauraAgentScreenShare.playerVisible = visible
        else ViauraAgentCommandRunner.onPlayerVisibility(app, visible)
    }

    private fun upsertLiveAgentChunk(app: Context, chunk: String, newTurn: Boolean) {
        if (quietVoiceTurn) return
        val current = _state.value.activeSession ?: return
        val nextMsgs = current.messages.toMutableList()
        val idx = if (!newTurn && liveAgentMsgId.isNotBlank()) nextMsgs.indexOfFirst { it.id == liveAgentMsgId } else -1
        val merged: String
        if (idx >= 0) {
            merged = nextMsgs[idx].text + chunk
            nextMsgs[idx] = nextMsgs[idx].copy(text = merged)
        } else {
            val newId = UUID.randomUUID().toString()
            liveAgentMsgId = newId
            merged = chunk.trimStart()
            nextMsgs += AgentMessage(newId, AgentRole.ASSISTANT, merged)
        }
        _state.update { it.copy(lastSpokenOrReply = merged) }
        upsertSession(current.copy(messages = nextMsgs, updatedAtMs = System.currentTimeMillis()))
        persist(app)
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

    fun setSheetVisible(visible: Boolean) {
        if (visible && appContext?.let { com.example.ai.AiFeaturesSettingsStore.load(it).aiFeaturesEnabled } == false) return
        _state.update { it.copy(showAgentSheet = visible) }
    }
    fun recognizerIntent(): Intent? = fallbackVoiceEngine?.buildRecognizerIntent()
    private fun blankSession() = AgentChatSession(id = UUID.randomUUID().toString(), title = "New Chat")

    private fun persist(context: Context) {
        ViauraAgentChatStore.saveSessions(context.applicationContext, _state.value.sessions)
        ViauraAgentChatStore.saveActiveId(context.applicationContext, _state.value.activeSessionId)
    }

    fun newChat(context: Context) {
        val fresh = blankSession()
        liveUserMsgId = ""; liveAgentMsgId = ""
        _state.update { it.copy(sessions = listOf(fresh) + it.sessions, activeSessionId = fresh.id, error = "") }
        persist(context)
    }

    fun selectChat(context: Context, sessionId: String) {
        if (_state.value.sessions.none { it.id == sessionId }) return
        liveUserMsgId = ""; liveAgentMsgId = ""
        _state.update { it.copy(activeSessionId = sessionId, error = "") }
        persist(context)
    }

    fun deleteChat(context: Context, sessionId: String) {
        val app = context.applicationContext
        val target = _state.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val wasActive = _state.value.activeSessionId == sessionId
        if (wasActive) {
            stopGenerating()
            if (_state.value.isCallActive) endCall()
            liveUserMsgId = ""; liveAgentMsgId = ""
        }
        val remaining = _state.value.sessions.filterNot { it.id == sessionId }
        val updated = if (remaining.isEmpty()) listOf(blankSession()) else remaining
        val nextActive = if (wasActive) updated.first().id else _state.value.activeSessionId
        _state.update {
            it.copy(
                sessions = updated,
                activeSessionId = nextActive,
                lastSpokenOrReply = if (wasActive) "" else it.lastSpokenOrReply,
                partialSpeechText = if (wasActive) "" else it.partialSpeechText
            )
        }
        persist(app)
        scope.launch { ViauraAgentClient.deleteCascadePermanently(app, target.cascadeId) }
    }

    fun deleteAllChats(context: Context) {
        val app = context.applicationContext
        val allCascadeIds = _state.value.sessions.map { it.cascadeId }.filter { it.isNotBlank() }
        stopGenerating()
        if (_state.value.isCallActive) endCall()
        liveUserMsgId = ""; liveAgentMsgId = ""
        val fresh = blankSession()
        _state.update {
            it.copy(
                sessions = listOf(fresh),
                activeSessionId = fresh.id,
                error = "",
                statusText = "",
                lastSpokenOrReply = "",
                partialSpeechText = ""
            )
        }
        ViauraAgentChatStore.deleteAllData(app)
        scope.launch { ViauraAgentClient.deleteAllCascadesPermanently(app, allCascadeIds) }
    }

    fun selectModel(context: Context, modelId: String) {
        _state.update { it.copy(selectedModelId = modelId) }
        ViauraAgentChatStore.saveModelId(context.applicationContext, modelId)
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
        val withUser = current.copy(title = newTitle, updatedAtMs = System.currentTimeMillis(), messages = current.messages + userMsg)
        upsertSession(withUser)
        persist(app)

        if (ViauraAgentCommandRunner.onTypedSentence(app, text)) {
            if (fromCall && usingFallbackCall) scope.launch { delay(3500); listenForFallbackCall(app) }
            return
        }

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
                    pendingConfirm = exec.pendingConfirm,
                    onlineResults = exec.onlineResults
                )
                val latest = _state.value.sessions.firstOrNull { it.id == current.id } ?: withUser
                upsertSession(latest.copy(cascadeId = reply.cascadeId, updatedAtMs = System.currentTimeMillis(), messages = latest.messages + botMsg))
                persist(app)
                _state.update { it.copy(isSending = false, statusText = "", lastSpokenOrReply = reply.replyText) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(isSending = false, statusText = "") }
            } catch (e: Exception) {
                _state.update { it.copy(isSending = false, statusText = "", error = e.message ?: "Request failed") }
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
            val (ok, label) = ViauraAgentActionExecutor.enqueueOnlineDownload(app, pending.url, opt.isAudio, opt.maxHeight) { st ->
                _state.update { it.copy(statusText = st) }
            }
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
                kotlinx.coroutines.withContext(Dispatchers.Main) { hostHooks?.playVideo?.invoke(v, listOf(v)) }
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

    private fun updateRenameStatus(app: Context, sessionId: String, renameId: String, status: String, chip: AgentActionChip) {
        val session = _state.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val messages = session.messages.map { m ->
            if (m.pendingRename?.id == renameId) m.copy(pendingRename = m.pendingRename.copy(status = status), actions = m.actions + chip) else m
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

    // ---------------- Silent Voice Typing (AGY AudioRecord, NO Google beep/popup!) ----------------

    fun toggleDictation(onPartialText: (String) -> Unit, onFinalText: (String) -> Unit) {
        if (_state.value.isDictating) {
            agyTranscriber?.stop(deliverFinal = true) { finalText ->
                _state.update { it.copy(isDictating = false, partialSpeechText = "", micLevel = 0f) }
                if (finalText.isNotBlank()) onFinalText(finalText)
            }
            return
        }
        val cid = _state.value.activeSession?.cascadeId.orEmpty()
        _state.update { it.copy(isDictating = true, partialSpeechText = "", error = "") }
        agyTranscriber?.start(
            cascadeId = cid,
            onPartial = { p ->
                _state.update { it.copy(partialSpeechText = p) }
                onPartialText(p)
            },
            onLevel = { lvl -> _state.update { it.copy(micLevel = lvl) } },
            onFinal = { t ->
                _state.update { it.copy(isDictating = false, partialSpeechText = "", micLevel = 0f) }
                onFinalText(t)
            },
            onError = { err ->
                _state.update { it.copy(isDictating = false, partialSpeechText = "", micLevel = 0f, error = err) }
            }
        )
    }

    // ---------------- Live Fola Voice Call (/voice/ws) ----------------

    fun startCall(context: Context) {
        val app = context.applicationContext
        if (!com.example.ai.AiFeaturesSettingsStore.load(app).aiFeaturesEnabled) return
        usingFallbackCall = false
        liveUserMsgId = ""
        liveAgentMsgId = ""
        val current = _state.value.activeSession ?: blankSession()
        _state.update {
            it.copy(
                isCallActive = true, isCallMinimized = false, isCallMuted = false,
                isSpeakerOn = true, isScreenShareOn = false,
                callPhase = "connecting", lastSpokenOrReply = "Connecting to ${ViauraAgyVoiceCall.VOICE_NAME}...", error = ""
            )
        }
        val models = AntigravityHubClient.ui.value.models
        val pickedModel = _state.value.selectedModelId.takeIf { it.isNotBlank() }
            ?: AntigravityHubClient.pickFastestModel(models)?.id.orEmpty()
        agyCall?.setSpeaker(true)
        agyCall?.setMuted(false)
        // Use its own primed cascade so Fola speaks with Viaura-only rules & live context (zero Android TTS!).
        setQuietVoice(false)
        agyCall?.start("", pickedModel)
    }

    fun minimizeCall() = _state.update { it.copy(isCallMinimized = true, showAgentSheet = false) }
    fun expandCallToChat() = _state.update { it.copy(isCallMinimized = false, showAgentSheet = true) }

    fun endCall() {
        usingFallbackCall = false
        liveUserMsgId = ""; liveAgentMsgId = ""
        agyCall?.stop()
        ViauraAgentScreenShare.stop(notifyController = false)
        speakingOwnText = false
        quietVoiceTurn = false
        val voiceChat = voiceCascadeId
        voiceCascadeId = ""
        val app = appContext
        if (voiceChat.isNotBlank() && app != null) scope.launch { ViauraAgentClient.deleteCascadePermanently(app, voiceChat) }
        fallbackVoiceEngine?.stopListening()
        fallbackVoiceEngine?.stopSpeaking()
        _state.update {
            it.copy(
                isCallActive = false, isCallMinimized = false, isScreenShareOn = false,
                callPhase = "idle", isSpeaking = false, micLevel = 0f, voiceLevel = 0f, partialSpeechText = ""
            )
        }
    }

    fun toggleCallMute() {
        val next = !_state.value.isCallMuted
        _state.update { it.copy(isCallMuted = next, micLevel = 0f) }
        agyCall?.setMuted(next)
        if (usingFallbackCall) {
            if (next) fallbackVoiceEngine?.stopListening()
        }
    }

    fun toggleSpeaker() {
        val next = !_state.value.isSpeakerOn
        _state.update { it.copy(isSpeakerOn = next) }
        agyCall?.setSpeaker(next)
    }

    fun toggleScreenShare() {
        val app = appContext ?: return
        ViauraAgentCommandRunner.setScreenShare(app, !_state.value.isScreenShareOn)
    }

    private fun listenForFallbackCall(app: Context) {
        if (!_state.value.isCallActive || _state.value.isCallMuted) return
        _state.update { it.copy(callPhase = "listening") }
        fallbackVoiceEngine?.startListening(
            hostContext = app,
            onPartial = { p -> _state.update { it.copy(partialSpeechText = p, lastSpokenOrReply = p) } },
            onLevel = { lvl -> _state.update { it.copy(micLevel = lvl) } },
            onResult = { spoken ->
                _state.update { it.copy(partialSpeechText = "", micLevel = 0f) }
                sendMessage(app, spoken, fromCall = true)
            },
            onError = { err, _ ->
                if (_state.value.isCallActive && !_state.value.isCallMuted && err.isBlank()) {
                    scope.launch { delay(350); listenForFallbackCall(app) }
                } else {
                    _state.update { it.copy(error = err.ifBlank { it.error }, callPhase = "idle") }
                }
            }
        )
    }
}
