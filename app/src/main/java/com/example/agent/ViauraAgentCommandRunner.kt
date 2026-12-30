package com.example.agent

import android.content.Context
import com.example.ai.AntigravityHubClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Carries out spoken / typed commands during the AI chat and call, and drives video-player screen share
 * (announcement, frame questions, automatic off when the player is left).
 * Entry point: ViauraAgentController. Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentCommandRunner {
    private const val SEEING = "मैं आपका Viaura screen देख पा रहा हूँ, कुछ भी पूछना या download करवाना है तो बोलिए।"
    private const val NOT_SEEING = "अभी Viaura की screen capture नहीं हो रही। App के अंदर रहकर दोबारा try कीजिए।"
    private const val OFF = "Screen share off कर दिया है।"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastKey = ""
    private var lastAt = 0L

    /** Returns true when the app answers by itself, so the live voice model should stay quiet for this turn. */
    fun onSpokenSentence(app: Context, text: String): Boolean {
        val now = System.currentTimeMillis()
        val commands = ViauraAgentVoiceCommands.parse(text)
        val key = commands.toString()
        // the voice server can repeat a sentence while it is still growing
        if (commands.isNotEmpty() && key == lastKey && now - lastAt < 4000L) return false
        if (commands.isNotEmpty()) { lastKey = key; lastAt = now }

        val shareOn = ViauraAgentController.state.value.isScreenShareOn
        var ownVoice = false
        var needsAgent = commands.isEmpty() && ViauraAgentVoiceCommands.looksLikeAction(text)
        commands.forEach { cmd ->
            when (cmd) {
                is ViauraAgentVoiceCommands.Command.ScreenShare -> { setScreenShare(app, cmd.on); ownVoice = true }
                is ViauraAgentVoiceCommands.Command.Setting -> scope.launch { applySetting(app, cmd) }
                is ViauraAgentVoiceCommands.Command.Download -> if (!downloadOnScreen(app, cmd)) needsAgent = true
            }
        }
        if (shareOn && (needsAgent || (commands.isEmpty() && ViauraAgentVoiceCommands.looksLikeScreenQuestion(text)))) {
            answerAboutFrame(app, text)
            ownVoice = true
        } else if (needsAgent) {
            scope.launch { runThroughAgent(app, text) }
        }
        return ownVoice
    }

    /** Typed chat: only the things the chat model has no tool for. Returns true when fully handled here. */
    fun onTypedSentence(app: Context, text: String): Boolean {
        val commands = ViauraAgentVoiceCommands.parse(text)
        if (commands.isEmpty()) return false
        val share = commands.filterIsInstance<ViauraAgentVoiceCommands.Command.ScreenShare>().firstOrNull()
        share?.let { setScreenShare(app, it.on) }
        val download = commands.filterIsInstance<ViauraAgentVoiceCommands.Command.Download>().firstOrNull()
        val downloadDone = download != null && downloadOnScreen(app, download)
        return commands.all {
            it is ViauraAgentVoiceCommands.Command.ScreenShare ||
                it is ViauraAgentVoiceCommands.Command.Download && downloadDone
        }
    }

    fun setScreenShare(app: Context, on: Boolean) {
        ViauraAgentController.markScreenShare(on)
        if (!on) say(app, OFF) else confirmSeeing(app)
    }

    fun onPlayerVisibility(app: Context, visible: Boolean) {
        val was = ViauraAgentScreenShare.playerVisible
        ViauraAgentScreenShare.playerVisible = visible
        if (was == visible || !ViauraAgentController.state.value.isScreenShareOn) return
        if (visible) confirmSeeing(app, waitMs = 1500L)
    }

    private fun confirmSeeing(app: Context, waitMs: Long = 0L) {
        scope.launch {
            delay(waitMs)
            ViauraAgentScreenShare.captureVideoFrame { frame ->
                if (ViauraAgentController.state.value.isScreenShareOn) say(app, if (frame != null) SEEING else NOT_SEEING)
            }
        }
    }

    private fun say(app: Context, text: String) {
        ViauraAgentController.addAgentNote(app, text)
        ViauraAgentController.speakAloud(text)
    }

    private fun answerAboutFrame(app: Context, question: String) {
        ViauraAgentScreenShare.captureVideoFrame { frame ->
            if (frame == null) { say(app, NOT_SEEING); return@captureVideoFrame }
            scope.launch {
                runCatching {
                    val hostCtx = ViauraAgentActionExecutor.buildContextSnippet(app, ViauraAgentController.host())
                    val modelId = ViauraAgentController.state.value.selectedModelId.ifBlank {
                        AntigravityHubClient.pickFastestModel(AntigravityHubClient.ui.value.models)?.id.orEmpty()
                    }
                    ViauraAgentClient.askAboutScreen(app, frame, question, hostCtx, modelId)
                }.onSuccess { reply ->
                    if (!ViauraAgentController.state.value.isScreenShareOn) return@onSuccess
                    val hasActions = (reply.actions?.length() ?: 0) > 0
                    if (hasActions) {
                        ViauraAgentController.runActions(app, reply)
                        ViauraAgentController.speakAloud(reply.replyText)
                    } else {
                        say(app, reply.replyText)
                    }
                }.onFailure { say(app, "Screen का जवाब नहीं मिला: ${it.message.orEmpty().take(80)}") }
            }
        }
    }

    private suspend fun applySetting(app: Context, cmd: ViauraAgentVoiceCommands.Command.Setting) {
        val (label, ok) = withContext(Dispatchers.Main) {
            ViauraAgentActionExecutor.applySetting(ViauraAgentController.host()?.viewModel, cmd.key, cmd.value)
        }
        ViauraAgentController.addAgentNote(app, label, listOf(AgentActionChip(label, ok)))
    }

    private fun downloadOnScreen(app: Context, cmd: ViauraAgentVoiceCommands.Command.Download): Boolean {
        val video = ViauraAgentDownloadDirector.findVisible(cmd.utterance) ?: return false
        ViauraAgentController.setSheetVisible(false)
        ViauraAgentDownloadDirector.enqueue(video, cmd.maxHeight, cmd.audio)
        ViauraAgentController.addAgentNote(app, "Download कर रहा हूँ: ${video.title}")
        return true
    }

    /** Uses a fresh one-off agent conversation so the voice conversation is not disturbed. */
    private suspend fun runThroughAgent(app: Context, text: String) {
        runCatching {
            val reply = ViauraAgentClient.sendTurn(
                context = app,
                existingCascadeId = "",
                userMessage = text,
                hostContext = ViauraAgentActionExecutor.buildContextSnippet(app, ViauraAgentController.host()),
                selectedModelId = ViauraAgentController.state.value.selectedModelId.ifBlank {
                    AntigravityHubClient.pickFastestModel(AntigravityHubClient.ui.value.models)?.id.orEmpty()
                }
            )
            ViauraAgentClient.deleteCascade(reply.cascadeId)
            ViauraAgentController.runActions(app, reply)
        }.onFailure { ViauraAgentController.addAgentNote(app, "यह काम नहीं हो पाया: ${it.message.orEmpty().take(80)}") }
    }
}
