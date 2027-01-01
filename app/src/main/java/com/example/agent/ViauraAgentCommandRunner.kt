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
 * Carries out spoken / typed commands during the AI chat and call, and drives real
 * MediaProjection screen share (Android permission dialog, frame explanations & downloads).
 * Entry point: ViauraAgentController. Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentCommandRunner {
    private const val NOT_SEEING = "अभी screen capture नहीं हो रहा। Screen share बटन दबाकर permission दीजिए। Viaura के बाहर की screen के लिए बोलिए \"पूरी screen share करो\"।"
    private const val OFF = "Screen share off कर दिया है।"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastKey = ""
    private var lastAt = 0L
    private var lastOwn = false
    @Volatile private var frameTurn = 0

    /** Side-effect free guess on a half-heard sentence: will the app answer this itself? */
    fun willAnswer(text: String): Boolean {
        val commands = ViauraAgentVoiceCommands.parse(text)
        if (commands.any {
                it !is ViauraAgentVoiceCommands.Command.Setting && it !is ViauraAgentVoiceCommands.Command.Download
            }
        ) return true
        if (commands.isNotEmpty()) return false
        return isScreenTranslate(text) || ViauraAgentController.state.value.isScreenShareOn &&
            (ViauraAgentVoiceCommands.looksLikeScreenQuestion(text) || ViauraAgentVoiceCommands.looksLikeAction(text))
    }

    /** Returns true when the app answers by itself, so the live voice model should stay quiet for this turn. */
    fun onSpokenSentence(app: Context, text: String): Boolean {
        if (controlDownloads(app, text)) return true
        val now = System.currentTimeMillis()
        val commands = ViauraAgentVoiceCommands.parse(text)
        val key = commands.toString()
        // the voice server can repeat a sentence while it is still growing
        if (commands.isNotEmpty() && key == lastKey && now - lastAt < 4000L) return lastOwn
        if (commands.isNotEmpty()) { lastKey = key; lastAt = now }

        val shareOn = ViauraAgentController.state.value.isScreenShareOn
        var ownVoice = false
        var needsAgent = commands.isEmpty() && ViauraAgentVoiceCommands.looksLikeAction(text)
        commands.forEach { cmd ->
            when (cmd) {
                is ViauraAgentVoiceCommands.Command.ScreenShare -> { setScreenShare(app, cmd.on, wantsWholeScreen(text)); ownVoice = true }
                is ViauraAgentVoiceCommands.Command.Setting -> scope.launch { applySetting(app, cmd) }
                is ViauraAgentVoiceCommands.Command.Download -> if (!downloadOnScreen(app, cmd)) needsAgent = true
                else -> { scope.launch { runInstantPlayerCommand(app, cmd) }; ownVoice = true }
            }
        }
        val translate = commands.isEmpty() && isScreenTranslate(text)
        if (translate || shareOn && (needsAgent || (commands.isEmpty() && ViauraAgentVoiceCommands.looksLikeScreenQuestion(text)))) {
            answerAboutFrame(app, text)
            ownVoice = true
        } else if (needsAgent) {
            scope.launch { runThroughAgent(app, text) }
        }
        if (commands.isNotEmpty()) lastOwn = ownVoice
        return ownVoice
    }

    /** Typed chat: handles instant screen share & visible download without extra LLM wait. */
    fun onTypedSentence(app: Context, text: String): Boolean {
        if (controlDownloads(app, text)) return true
        val commands = ViauraAgentVoiceCommands.parse(text)
        if (commands.isEmpty()) {
            if (!isScreenTranslate(text)) return false
            answerAboutFrame(app, text)
            return true
        }
        val share = commands.filterIsInstance<ViauraAgentVoiceCommands.Command.ScreenShare>().firstOrNull()
        share?.let { setScreenShare(app, it.on, wantsWholeScreen(text)) }
        val download = commands.filterIsInstance<ViauraAgentVoiceCommands.Command.Download>().firstOrNull()
        val downloadDone = download != null && downloadOnScreen(app, download)
        return commands.all {
            it is ViauraAgentVoiceCommands.Command.ScreenShare ||
                it is ViauraAgentVoiceCommands.Command.Download && downloadDone
        }
    }

    /** "Download rok do" stops downloads only; the video that is playing is left alone. */
    private fun controlDownloads(app: Context, text: String): Boolean {
        val s = " " + text.lowercase().replace(Regex("[.,!?।]"), " ") + " "
        if ("download" !in s && "डाउनलोड" !in s) return false
        val resume = listOf("resume", "chalu", "dobara", "चालू", "दोबारा", "रिज्यूम").any { it in s }
        val pause = listOf("pause", " rok", " roko", " band ", "stop", "रोक", "बंद", "पॉज").any { it in s }
        if (!resume && !pause) return false
        com.example.util.DownloadStore.init(app)
        val items = com.example.util.DownloadStore.items.value.filter {
            if (resume) it.status == com.example.util.DownloadStatus.PAUSED else it.isActive
        }
        items.forEach {
            if (resume) com.example.util.DownloadManager.resume(app, it.id)
            else com.example.util.DownloadManager.pause(app, it.id)
        }
        say(app, if (items.isEmpty()) "ऐसा कोई download नहीं मिला।"
            else "${items.size} download ${if (resume) "फिर चालू कर दिए" else "रोक दिए"}।")
        return true
    }

    /** "Translate this page / manga": answered from the picture. Subtitle translation stays with the agent. */
    private fun isScreenTranslate(text: String): Boolean {
        val s = text.lowercase()
        val translate = listOf("translat", "ट्रांसलेट", "anuvad", "अनुवाद").any { it in s }
        val page = listOf("manga", "मंगा", "मांगा", "page", "पेज", "screen", "स्क्रीन", "isko", "इसको", "ise ", "इसे").any { it in s }
        val subtitle = listOf("subtitle", "सबटाइटल").any { it in s }
        return translate && page && !subtitle
    }

    private fun wantsWholeScreen(text: String): Boolean =
        listOf("poori", "puri ", "पूरी", "entire", "whole", "full screen").any { it in text.lowercase() }

    fun setScreenShare(app: Context, on: Boolean, wholeScreen: Boolean = false) {
        // default stays "Viaura only"; other apps are captured only when the user asks for the whole screen
        ViauraAgentScreenShare.viauraOnlyRule = !wholeScreen
        if (!on) {
            ViauraAgentScreenShare.stop(notifyController = false)
            ViauraAgentController.markScreenShare(false)
            say(app, OFF)
            return
        }
        ViauraAgentScreenShare.requestStart(app) { started, message ->
            ViauraAgentController.markScreenShare(started)
            say(app, message)
        }
    }

    fun onPlayerVisibility(app: Context, visible: Boolean) {
        val was = ViauraAgentScreenShare.playerVisible
        ViauraAgentScreenShare.playerVisible = visible
        if (was == visible || !ViauraAgentController.state.value.isScreenShareOn) return
        if (visible) {
            scope.launch {
                delay(1200L)
                ViauraAgentScreenShare.captureVideoFrame { frame ->
                    if (ViauraAgentController.state.value.isScreenShareOn && frame != null) {
                        ViauraAgentController.addAgentNote(app, "अब video player भी screen share में दिख रहा है।")
                    }
                }
            }
        }
    }

    private fun say(app: Context, text: String) {
        ViauraAgentController.addAgentNote(app, text)
        ViauraAgentController.speakAloud(text)
    }

    private fun answerAboutFrame(app: Context, question: String) {
        val turn = ++frameTurn
        scope.launch {
            val state = ViauraAgentController.state.value
            // during a call the chat sheet would hide what the user is asking about: tuck it away first
            if (state.isCallActive && state.showAgentSheet && ViauraAgentScreenShare.isActive()) {
                ViauraAgentController.minimizeCall()
                delay(600L)
            }
            ViauraAgentScreenShare.captureVideoFrame { frame ->
                if (turn != frameTurn) return@captureVideoFrame
                if (frame == null) { say(app, NOT_SEEING); return@captureVideoFrame }
                askAboutPicture(app, question, frame, turn)
            }
        }
    }

    private fun askAboutPicture(app: Context, question: String, frame: ByteArray, turn: Int) {
        scope.launch {
            runCatching {
                val recent = ViauraAgentController.state.value.activeSession?.messages.orEmpty().takeLast(6)
                    .joinToString("\n") { "${it.role.name}: ${it.text.take(200)}" }
                val hostCtx = ViauraAgentActionExecutor.buildContextSnippet(app, ViauraAgentController.host()) +
                    "\nRecent conversation:\n" + recent
                val modelId = ViauraAgentController.state.value.selectedModelId.ifBlank {
                    AntigravityHubClient.pickFastestModel(AntigravityHubClient.ui.value.models)?.id.orEmpty()
                }
                ViauraAgentClient.askAboutScreen(app, frame, question, hostCtx, modelId)
            }.onSuccess { reply ->
                // a newer question replaced this one
                if (turn != frameTurn) return@onSuccess
                if (!ViauraAgentController.state.value.isScreenShareOn && !isScreenTranslate(question)) return@onSuccess
                // long translations are for reading, everything else is spoken without covering the screen
                if (isScreenTranslate(question) && ViauraAgentController.state.value.isCallActive) {
                    ViauraAgentController.expandCallToChat()
                }
                val hasActions = (reply.actions?.length() ?: 0) > 0
                if (hasActions && ViauraAgentController.runActions(app, reply)) {
                    ViauraAgentController.speakAloud(reply.replyText)
                } else {
                    say(app, reply.replyText)
                }
            }.onFailure { if (turn == frameTurn) say(app, "Screen का जवाब नहीं मिला: ${it.message.orEmpty().take(80)}") }
        }
    }

    private suspend fun applySetting(app: Context, cmd: ViauraAgentVoiceCommands.Command.Setting) {
        val (label, ok) = withContext(Dispatchers.Main) {
            ViauraAgentActionExecutor.applySetting(ViauraAgentController.host()?.viewModel, cmd.key, cmd.value)
        }
        ViauraAgentController.addAgentNote(app, label, listOf(AgentActionChip(label, ok)))
    }

    private suspend fun runInstantPlayerCommand(app: Context, cmd: ViauraAgentVoiceCommands.Command) {
        val (label, ok) = withContext(Dispatchers.Main) {
            when (cmd) {
                is ViauraAgentVoiceCommands.Command.MediaControl -> ViauraAgentActionExecutor.applyMediaControl(app, cmd.action, cmd.target)
                is ViauraAgentVoiceCommands.Command.Seek -> ViauraAgentActionExecutor.applySeek(cmd.deltaSeconds, cmd.absoluteSeconds, cmd.target)
                is ViauraAgentVoiceCommands.Command.Speed -> ViauraAgentActionExecutor.applySpeed(cmd.speed, cmd.delta, cmd.target)
                is ViauraAgentVoiceCommands.Command.SleepTimer -> ViauraAgentActionExecutor.applySleepTimer(cmd.action, cmd.minutes)
                is ViauraAgentVoiceCommands.Command.Volume -> ViauraAgentActionExecutor.applyVolume(app, cmd.percent, cmd.delta, cmd.mute)
                is ViauraAgentVoiceCommands.Command.Brightness -> ViauraAgentActionExecutor.applyBrightness(cmd.percent, cmd.delta, false)
                else -> "Done" to true
            }
        }
        ViauraAgentController.addAgentNote(app, label, listOf(AgentActionChip(label, ok)))
        ViauraAgentController.speakAloud(label)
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
            ViauraAgentClient.deleteCascade(reply.cascadeId, app)
            ViauraAgentController.runActions(app, reply)
        }.onFailure { ViauraAgentController.addAgentNote(app, "यह काम नहीं हो पाया: ${it.message.orEmpty().take(80)}") }
    }
}
