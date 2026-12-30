package com.example.agent

import android.content.Context
import android.content.Intent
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
 * Android SpeechRecognizer (voice typing + continuous call listening) and TextToSpeech
 * (system voice models & speech style presets) engine for the Viaura AI Agent.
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
                                    mainHandler.post { onSpeakDone?.invoke() }
                                }
                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    mainHandler.post { onSpeakDone?.invoke() }
                                }
                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    mainHandler.post { onSpeakDone?.invoke() }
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
                    locale.equals("en-IN", true) -> "English (India)"
                    locale.equals("en-US", true) -> "English (US)"
                    locale.equals("en-GB", true) -> "English (UK)"
                    else -> locale
                }
                val offlineTag = if (v.isNetworkConnectionRequired) "Online" else "Offline"
                AgentVoiceOption(
                    id = v.name,
                    label = "${prettyLocale} · ${shortVoiceName(v.name)}",
                    localeTag = "$prettyLocale • $offlineTag",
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
        onDone: () -> Unit
    ) {
        val cleaned = text
            .replace(Regex("""```[\s\S]*?```"""), "")
            .replace(Regex("""[*_`#>\[\]]"""), "")
            .trim()
            .take(900)
        if (cleaned.isBlank()) {
            onDone()
            return
        }
        onSpeakDone = onDone
        initTts {
            val engine = tts ?: run { onDone(); return@initTts }
            mainHandler.post {
                runCatching {
                    val chosen = cachedVoices.firstOrNull { it.name == voiceId }
                        ?: cachedVoices.firstOrNull {
                            val hasDevanagari = cleaned.any { ch -> ch in '\u0900'..'\u097F' }
                            val tag = it.locale?.toLanguageTag().orEmpty()
                            if (hasDevanagari) tag.startsWith("hi", true) else tag.equals("en-IN", true)
                        }
                    if (chosen != null) engine.voice = chosen
                    else engine.language = if (cleaned.any { it in '\u0900'..'\u097F' }) Locale("hi", "IN") else Locale.US
                    engine.setSpeechRate(style.rate)
                    engine.setPitch(style.pitch)
                    val id = "viaura_agent_${UUID.randomUUID()}"
                    engine.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, id)
                }.onFailure { onDone() }
            }
        }
    }

    fun stopSpeaking() {
        onSpeakDone = null
        mainHandler.post { runCatching { tts?.stop() } }
    }

    fun startListening(
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                onError("Voice recognition is not available on this device")
                return@post
            }
            stopListening()
            val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()
                ?: run { onError("Could not start microphone"); return@post }
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ""
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition"
                        else -> "Voice input error ($error)"
                    }
                    onError(msg)
                }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) onResult(text) else onError("")
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) onPartial(text)
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            }
            runCatching { sr.startListening(intent) }
                .onFailure { onError("Could not start listening") }
        }
    }

    fun stopListening() {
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
