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
    private const val NOT_SEEING = "अभी screen capture नहीं हो रहा। Screen share बटन दबाकर permission दीजिए।"
    private const val OFF = "Screen share off कर दिया है।"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastKey = ""
    private var lastAt = 0L
    private var lastOwn = false
    @Volatile private var frameTurn = 0

    private val navigationWords = listOf(
        "kholo", "khol", "open", "jao", "chalo", "dikhao", "section", "folder", "page", "tab", "back", "wapas",
        "खोलो", "खोल", "ओपन", "जाओ", "चलो", "दिखाओ", "सेक्शन", "फोल्डर", "पेज", "टैब", "वापस"
    )
    private val tapWords = listOf(
        "tap", "click", "dabao", "daba", "scroll", "select", "wala", "button",
        "टैप", "क्लिक", "दबाओ", "दबा", "स्क्रॉल", "सेलेक्ट", "वाला", "वाले", "बटन"
    )

    /** The offline parser may act alone only when it understood every part of a plain command. */
    private fun understoodFully(text: String, commands: List<ViauraAgentVoiceCommands.Command>): Boolean {
        val s = ViauraAgentVoiceCommands.normalize(text)
        val parts = s.split(Regex(""" (?:aur|and|phir|fir|और|फिर) """)).count { it.isNotBlank() }
        return commands.isNotEmpty() && commands.size == parts && navigationWords.none { s.contains(" $it ") }
    }

    private fun needsScreen(text: String): Boolean {
        if (!ViauraAgentController.state.value.isScreenShareOn) return false
        val s = ViauraAgentVoiceCommands.normalize(text)
        return ViauraAgentVoiceCommands.looksLikeScreenQuestion(text) || tapWords.any { s.contains(" $it ") }
    }

    private var lastSentence = ""

    /** Every spoken sentence is answered by the app itself, so the voice can never wander outside Viaura. */
    fun onSpokenSentence(app: Context, text: String) {
        val now = System.currentTimeMillis()
        val said = ViauraAgentVoiceCommands.normalize(text).trim()
        // the voice server can repeat a sentence; a single letter or noise is not a request
        if (said.length < 2 || said == lastSentence && now - lastAt < 4000L) return
        lastSentence = said
        lastAt = now
        if (!onTypedSentence(app, text)) scope.launch { runThroughAgent(app, text) }
    }

    /** True when handled here; false = the caller asks the full agent. */
    fun onTypedSentence(app: Context, text: String): Boolean {
        if (controlDownloads(app, text)) return true
        val commands = ViauraAgentVoiceCommands.parse(text)
        if (understoodFully(text, commands)) {
            var handled = true
            commands.forEach { cmd ->
                when (cmd) {
                    is ViauraAgentVoiceCommands.Command.ScreenShare -> setScreenShare(app, cmd.on)
                    is ViauraAgentVoiceCommands.Command.Setting -> scope.launch { applySetting(app, cmd) }
                    is ViauraAgentVoiceCommands.Command.Download -> handled = downloadOnScreen(app, cmd)
                    else -> scope.launch { runInstantPlayerCommand(app, cmd) }
                }
            }
            if (handled) return true
        }
        if (isScreenTranslate(text) || needsScreen(text)) {
            answerAboutFrame(app, text)
            return true
        }
        return false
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

    fun setScreenShare(app: Context, on: Boolean) {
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
            if (state.showAgentSheet && ViauraAgentScreenShare.isActive()) {
                if (state.isCallActive) ViauraAgentController.minimizeCall()
                else ViauraAgentController.setSheetVisible(false)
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
        ViauraAgentController.speakAloud(label)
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
            val recent = ViauraAgentController.state.value.activeSession?.messages.orEmpty().takeLast(6)
                .joinToString("\n") { "${it.role.name}: ${it.text.take(200)}" }
            val reply = ViauraAgentClient.sendTurn(
                context = app,
                existingCascadeId = "",
                userMessage = text,
                hostContext = ViauraAgentActionExecutor.buildContextSnippet(app, ViauraAgentController.host()) +
                    "\nRecent conversation:\n" + recent +
                    "\nThis is a voice request: if a video download has no quality named, use \"720p\".",
                selectedModelId = ViauraAgentController.state.value.selectedModelId.ifBlank {
                    AntigravityHubClient.pickFastestModel(AntigravityHubClient.ui.value.models)?.id.orEmpty()
                }
            )
            ViauraAgentClient.deleteCascade(reply.cascadeId, app)
            if (ViauraAgentController.runActions(app, reply)) ViauraAgentController.speakAloud(reply.replyText)
            else say(app, reply.replyText)
        }.onFailure { say(app, "यह काम नहीं हो पाया: ${it.message.orEmpty().take(80)}") }
    }
}
