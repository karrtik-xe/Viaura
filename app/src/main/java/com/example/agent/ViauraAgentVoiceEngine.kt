package com.example.agent

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import java.util.UUID

/**
 * Reliable Android SpeechRecognizer (with RMS live amplitude + silence auto-stop + Activity fallback signal)
 * and TextToSpeech engine for Viaura AI Agent voice typing and live call mode.
 * Entry point: ViauraAgentController. Documented in: brain/categories/settings.md.
 */
internal class ViauraAgentVoiceEngine(private val context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var cachedVoices: List<Voice> = emptyList()
    private var onVoicesReady: ((List<AgentVoiceOption>) -> Unit)? = null
    private var onSpeakDone: (() -> Unit)? = null
    private var lastRecognized = ""
    private val silenceStop = Runnable { runCatching { recognizer?.stopListening() } }

    fun initTts(onReady: (List<AgentVoiceOption>) -> Unit) {
        onVoicesReady = onReady
        if (ttsReady) {
            onReady(listVoiceOptions())
            return
        }
        if (tts != null) return
        mainHandler.post {
            runCatching {
                tts = TextToSpeech(appContext) { status ->
                    ttsReady = status == TextToSpeech.SUCCESS
                    if (ttsReady) {
                        runCatching {
                            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {}
                                override fun onDone(utteranceId: String?) {
                                    if (utteranceId?.endsWith("_last") == true) mainHandler.post { onSpeakDone?.invoke() }
                                }
                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    if (utteranceId?.endsWith("_last") == true) mainHandler.post { onSpeakDone?.invoke() }
                                }
                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    if (utteranceId?.endsWith("_last") == true) mainHandler.post { onSpeakDone?.invoke() }
                                }
                            })
                            cachedVoices = tts?.voices.orEmpty().toList()
                        }
                        mainHandler.post { onVoicesReady?.invoke(listVoiceOptions()) }
                    }
                }
            }
        }
    }

    fun listVoiceOptions(): List<AgentVoiceOption> {
        val voices = cachedVoices.ifEmpty { runCatching { tts?.voices.orEmpty().toList() }.getOrDefault(emptyList()) }
        if (voices.isEmpty()) return emptyList()
        return voices
            .filter { v ->
                val lang = v.locale?.language?.lowercase(Locale.US).orEmpty()
                lang == "hi" || lang == "en"
            }
            .sortedWith(
                compareBy<Voice>(
                    { v ->
                        val tag = v.locale?.toLanguageTag()?.lowercase(Locale.US).orEmpty()
                        when {
                            tag.startsWith("hi-in") -> 0
                            tag.startsWith("en-in") -> 1
                            tag.startsWith("en-us") -> 2
                            tag.startsWith("en-gb") -> 3
                            else -> 4
                        }
                    },
                    { if (it.isNetworkConnectionRequired) 1 else 0 },
                    { it.name }
                )
            )
            .take(30)
            .map { v ->
                val locale = v.locale?.toLanguageTag().orEmpty()
                val prettyLocale = when {
                    locale.startsWith("hi", true) -> "Hindi"
                    locale.equals("en-IN", true) -> "English (IN)"
                    locale.equals("en-US", true) -> "English (US)"
                    locale.equals("en-GB", true) -> "English (UK)"
                    else -> locale
                }
                val offlineTag = if (v.isNetworkConnectionRequired) "Offline" else "Online"
                AgentVoiceOption(
                    id = v.name,
                    label = "$prettyLocale · ${shortVoiceName(v.name)}",
                    localeTag = "$prettyLocale • ${if (v.isNetworkConnectionRequired) "Online" else offlineTag}",
                    isOffline = !v.isNetworkConnectionRequired
                )
            }
    }

    private fun shortVoiceName(raw: String): String =
        raw.substringAfterLast('-').substringAfterLast('#').replace('_', ' ')
            .ifBlank { raw.takeLast(10) }
            .replaceFirstChar { it.uppercaseChar() }

    fun speak(
        text: String,
        voiceId: String,
        style: AgentVoiceStyle,
        inCall: Boolean = false,
        onDone: () -> Unit
    ) {
        val cleaned = text
            .replace(Regex("""```[\s\S]*?```"""), "")
            .replace(Regex("""[*_`#>\[\]]"""), "")
            .trim()
            .take(4000)
        if (cleaned.isBlank()) {
            onDone()
            return
        }
        onSpeakDone = onDone
        initTts {
            val engine = tts ?: run { onDone(); return@initTts }
            mainHandler.post {
                runCatching {
                    val hasDevanagari = cleaned.any { ch -> ch in '\u0900'..'\u097F' }
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(if (inCall) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    // the engine's own default voice for the language is always installed
                    val chosen = cachedVoices.firstOrNull { it.name == voiceId }
                    if (chosen != null) engine.voice = chosen
                    else engine.language = if (hasDevanagari) Locale("hi", "IN") else Locale("en", "IN")
                    engine.setSpeechRate(style.rate)
                    engine.setPitch(style.pitch)
                    val parts = speechChunks(cleaned)
                    val id = "viaura_agent_${UUID.randomUUID()}"
                    parts.forEachIndexed { i, part ->
                        engine.speak(
                            part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null,
                            if (i == parts.lastIndex) "${id}_last" else "${id}_$i"
                        )
                    }
                }.onFailure { onDone() }
            }
        }
    }

    fun isSpeaking(): Boolean = runCatching { tts?.isSpeaking == true }.getOrDefault(false)

    /** Sentence sized pieces, so long answers are never cut off by the engine's input limit. */
    private fun speechChunks(text: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        text.split(Regex("""(?<=[.!?।\n])\s+""")).flatMap { it.chunked(350) }.forEach { sentence ->
            if (current.isNotEmpty() && current.length + sentence.length > 350) {
                parts += current.toString()
                current.setLength(0)
            }
            current.append(sentence).append(' ')
        }
        if (current.isNotBlank()) parts += current.toString()
        return parts
    }

    fun stopSpeaking() {
        onSpeakDone = null
        mainHandler.post { runCatching { tts?.stop() } }
    }

    fun buildRecognizerIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
    }

    fun startListening(
        hostContext: Context?,
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
        onResult: (String) -> Unit,
        onError: (message: String, useActivityFallback: Boolean) -> Unit
    ) {
        mainHandler.post {
            stopListening()
            lastRecognized = ""
            val ctx = hostContext ?: appContext
            if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                onError("", true)
                return@post
            }
            val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(ctx) }.getOrNull()
                ?: run { onError("", true); return@post }
            recognizer = sr
            fun textOf(b: Bundle?): String =
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    onLevel(norm)
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { onLevel(0f) }
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onPartialResults(partialResults: Bundle?) {
                    val t = textOf(partialResults)
                    if (t.isNotBlank()) {
                        lastRecognized = t
                        onPartial(t)
                        mainHandler.removeCallbacks(silenceStop)
                        mainHandler.postDelayed(silenceStop, 1400L)
                    }
                }
                override fun onResults(results: Bundle?) {
                    mainHandler.removeCallbacks(silenceStop)
                    onLevel(0f)
                    val t = textOf(results).ifBlank { lastRecognized }
                    stopListening()
                    if (t.isNotBlank()) onResult(t) else onError("", false)
                }
                override fun onError(error: Int) {
                    mainHandler.removeCallbacks(silenceStop)
                    onLevel(0f)
                    val saved = lastRecognized
                    stopListening()
                    if (saved.isNotBlank()) {
                        onResult(saved)
                        return
                    }
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> onError("", false)
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> onError("Microphone permission required", false)
                        SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_AUDIO,
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_SERVER -> onError("", true)
                        else -> onError("Voice input error ($error)", false)
                    }
                }
            })
            runCatching { sr.startListening(buildRecognizerIntent()) }
                .onFailure { onError("", true) }
        }
    }

    fun stopListening() {
        mainHandler.removeCallbacks(silenceStop)
        mainHandler.post {
            runCatching {
                recognizer?.cancel()
                recognizer?.destroy()
            }
            recognizer = null
        }
    }

    fun shutdown() {
        stopListening()
        stopSpeaking()
        mainHandler.post {
            runCatching { tts?.shutdown() }
            tts = null
            ttsReady = false
        }
    }
}
