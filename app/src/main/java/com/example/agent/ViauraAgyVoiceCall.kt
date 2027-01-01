package com.example.agent

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import com.example.ai.AntigravityCliManager
import com.example.ai.AntigravityForegroundService
import com.example.ai.AntigravityHubClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.net.Proxy
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Live Antigravity "Fola" voice call client matching durrgesh-xe/Kernex's /voice/ws protocol:
 * - Streams 16kHz 16-bit mono PCM mic audio (AEC + NS on, AGC off) in 40ms frames
 * - Plays 24kHz 16-bit mono Fola PCM speech in 20ms slices with instant barge-in clear
 * - Streams real-time user/agent transcripts straight into the chat
 * Documented in: brain/categories/settings.md.
 */
internal class ViauraAgyVoiceCall(
    private val context: Context,
    private val onState: (phase: String, status: String) -> Unit,
    private val onMicLevel: (Float) -> Unit,
    private val onVoiceLevel: (Float) -> Unit,
    private val onUserCaption: (text: String, interim: Boolean) -> Unit,
    private val onAgentCaption: (chunk: String, newTurn: Boolean) -> Unit,
    private val onConversationMoved: (cascadeId: String) -> Unit,
    private val onFallbackNeeded: (reason: String) -> Unit
) {
    companion object {
        const val VOICE_NAME = "Fola"
        private const val MIC_RATE = 16_000
        private const val MIC_CHUNK_SAMPLES = 640 // 40ms
        private const val VOICE_RATE = 24_000
        private const val PLAY_SLICE_BYTES = 960 // 20ms
        private const val PROTOCOL = "jetski-voice-proto"
        private const val MAX_RECONNECTS = 4
        private const val LOUD_GAIN = 1.6f
        private const val PREBUFFER_BYTES = 12_000 // 250ms, hides network jitter
        private const val PREBUFFER_WAIT_MS = 220L
        private const val ECHO_TAIL_MS = 250L
        private const val BARGE_IN_RMS = 0.045 // mic loudness that counts as the user talking over Fola
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val healthClient = client.newBuilder()
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    @Volatile private var ws: WebSocket? = null
    @Volatile private var running = false
    @Volatile private var muted = false
    @Volatile private var speakerOn = true
    @Volatile private var lastAgentChunkAt = 0L
    @Volatile private var generation = 0
    @Volatile private var link = 0
    @Volatile private var reconnects = 0
    @Volatile private var appSpeaking = false
    @Volatile private var voiceSuppressed = false
    @Volatile private var conversation = ""
    @Volatile private var cascadeCreatedFresh = false
    @Volatile private var retriedWithFreshCascade = false
    private var planModel = ""
    @Volatile private var playingUntil = 0L
    private var prevCallVolume = -1
    private var micThread: Thread? = null
    private var playThread: Thread? = null
    private var track: AudioTrack? = null
    private val playQueue = LinkedBlockingQueue<ByteArray>()
    private var prevAudioMode = AudioManager.MODE_NORMAL
    private var audioManager: AudioManager? = null

    fun setMuted(value: Boolean) { muted = value }

    fun setAppSpeaking(value: Boolean) { appSpeaking = value }

    fun setVoiceSuppressed(value: Boolean) {
        if (value && !voiceSuppressed) clearPlayback()
        voiceSuppressed = value
    }

    /** The call always uses the loudspeaker. [on] = boosted loud sound, off = normal level. */
    fun setSpeaker(on: Boolean) {
        speakerOn = on
        applyCallVolume()
    }

    private fun applyCallVolume() {
        runCatching {
            val am = audioManager ?: return
            val stream = AudioManager.STREAM_VOICE_CALL
            if (prevCallVolume < 0) prevCallVolume = am.getStreamVolume(stream)
            am.setStreamVolume(stream, if (speakerOn) am.getStreamMaxVolume(stream) else prevCallVolume, 0)
        }
    }

    private fun routeToLoudspeaker(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { am.setCommunicationDevice(it) }
        }
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = true
    }

    /** Extra gain for the loud mode with a soft limiter, so peaks do not crackle. */
    private fun amplify(pcm: ByteArray, gain: Float): ByteArray {
        val out = ByteArray(pcm.size)
        var i = 0
        while (i + 1 < pcm.size) {
            val s = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)).toShort().toInt()
            val x = s * gain / 32768f
            val a = abs(x)
            val y = if (a <= 0.8f) x else sign(x) * (0.8f + 0.2f * tanh((a - 0.8f) / 0.2f))
            val v = (y * 32767f).toInt()
            out[i] = (v and 0xff).toByte()
            out[i + 1] = ((v shr 8) and 0xff).toByte()
            i += 2
        }
        return out
    }

    fun start(conversationId: String, planModelId: String) {
        stop()
        running = true
        reconnects = 0
        conversation = conversationId
        cascadeCreatedFresh = false
        retriedWithFreshCascade = false
        this.planModel = planModelId
        AntigravityForegroundService.acquire(appContext, "Viaura AI Call", "Connected · $VOICE_NAME")
        onState("connecting", "Connecting to $VOICE_NAME...")
        connect(firstTime = true)
    }

    /** The link dropped while the user did not end the call: open it again. */
    private fun reconnect(reason: String) {
        if (!running) return
        link++
        runCatching { ws?.close(1000, "retry") }
        ws = null
        if (reconnects >= MAX_RECONNECTS) {
            stop()
            onFallbackNeeded(reason)
            return
        }
        val wait = 700L * ++reconnects
        val expected = link
        onState("connecting", "Reconnecting...")
        scope.launch {
            delay(wait)
            if (running && link == expected) connect(firstTime = false)
        }
    }

    private fun failImmediately(reason: String) {
        if (!running) return
        stop()
        onFallbackNeeded(reason)
    }

    private fun connect(firstTime: Boolean) {
        scope.launch {
            try {
                if (!AntigravityCliManager.isInstalled(appContext)) {
                    failImmediately("Install Antigravity CLI in Settings > Advanced > AI Features first")
                    return@launch
                }
                AntigravityHubClient.ensureHub(appContext)
                if (AntigravityHubClient.isSignedInNow() == false) {
                    failImmediately("Sign in to Antigravity in Settings > Advanced > AI Features first")
                    return@launch
                }
                val base = AntigravityHubClient.hubBaseUrl().trimEnd('/')
                val csrf = AntigravityHubClient.currentCsrf()
                val health = checkHealth(base, csrf)
                if (health == 404) {
                    failImmediately("agy hub < 1.5 (voice endpoint unavailable)")
                    return@launch
                }
                if (health !in 200..299) {
                    if (!firstTime) { reconnect("Voice service unavailable (HTTP $health)"); return@launch }
                    failImmediately("Voice service unavailable (HTTP $health)")
                    return@launch
                }
                if (!running) return@launch

                // agy /voice/ws rejects an empty conversation_id with HTTP 400!
                // Always ensure a real cascade exists on the hub before connecting, then prime it
                // with Viaura-only rules + live context so Fola speaks accurately with zero Android TTS.
                if (conversation.isBlank()) {
                    val freshCid = ViauraAgentClient.ensureCascadeId(appContext, "")
                    conversation = freshCid
                    cascadeCreatedFresh = true
                    onConversationMoved(freshCid)
                }
                if (!running) return@launch

                // Ensure plan_model resolves to a real Model enum number when available.
                var modelNum = ViauraVoiceProto.modelIdToEnumNumber(planModel)
                if (modelNum <= 0) {
                    val models = AntigravityHubClient.ui.value.models.ifEmpty {
                        runCatching { AntigravityHubClient.fetchModels(appContext, false) }.getOrDefault(emptyList())
                    }
                    val picked = planModel.takeIf { id -> models.any { it.id == id } }
                        ?: AntigravityHubClient.pickFastestModel(models)?.id.orEmpty()
                    if (picked.isNotBlank()) {
                        planModel = picked
                        modelNum = ViauraVoiceProto.modelIdToEnumNumber(picked)
                    }
                }
                if (!running) return@launch

                if (cascadeCreatedFresh) {
                    onState("connecting", "Preparing $VOICE_NAME...")
                    val ctxSnippet = runCatching {
                        ViauraAgentActionExecutor.buildContextSnippet(appContext, ViauraAgentController.host())
                    }.getOrDefault("")
                    ViauraAgentClient.primeVoiceCascade(appContext, conversation, ctxSnippet, planModel)
                    if (!running) return@launch
                }

                if (firstTime) {
                    setupAudioRouting()
                    startPlayer()
                }

                val urlBuilder = "$base/voice/ws".toHttpUrlOrNull()?.newBuilder()
                    ?.addQueryParameter("conversation_id", conversation)
                    ?.addQueryParameter("sample_rate", MIC_RATE.toString())
                    ?.addQueryParameter("voice", VOICE_NAME)
                if (urlBuilder == null) {
                    failImmediately("Invalid voice URL")
                    return@launch
                }
                if (modelNum > 0) urlBuilder.addQueryParameter("plan_model", modelNum.toString())
                val url = urlBuilder.build()

                val req = Request.Builder().url(url)
                    .header("Sec-WebSocket-Protocol", PROTOCOL)
                    .header("Accept-Language", "hi-IN,hi;q=0.9,en-IN;q=0.8")
                    .header("x-codeium-csrf-token", csrf)
                    .build()

                ws = client.newWebSocket(req, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        if (!running || ws !== webSocket) return
                        startMic(++link)
                    }
                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        if (!running || ws !== webSocket) return
                        handleFrame(ViauraVoiceProto.decodeServerMessage(bytes.toByteArray()))
                    }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        runCatching { webSocket.close(1000, null) }
                    }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (!running || ws !== webSocket) return
                        val code = response?.code
                        val body = runCatching { response?.body?.string()?.trim()?.take(200) }.getOrNull().orEmpty()
                        // If a saved/stale conversation_id was rejected with 400/404, try ONCE with a brand new cascade.
                        if (code != null && (code == 400 || code == 404) && !cascadeCreatedFresh && !retriedWithFreshCascade) {
                            retriedWithFreshCascade = true
                            conversation = ""
                            link++
                            runCatching { ws?.close(1000, "new cascade") }
                            ws = null
                            connect(firstTime = false)
                            return
                        }
                        if (code != null && code in 400..599 && code != 101) {
                            failImmediately("Voice link HTTP $code${if (body.isNotBlank()) ": $body" else ""}")
                            return
                        }
                        reconnect(if (code != null) "Voice link HTTP $code" else (t.message ?: "Voice disconnected"))
                    }
                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (!running || ws !== webSocket) return
                        reconnect("Voice call closed by server")
                    }
                })
            } catch (e: Exception) {
                if (running && !firstTime) {
                    reconnect(e.message ?: "Could not connect voice")
                } else if (running) {
                    failImmediately(e.message ?: "Could not connect voice")
                }
            }
        }
    }

    private suspend fun checkHealth(base: String, csrf: String): Int {
        repeat(10) {
            val code = runCatching {
                val req = Request.Builder().url("$base/voice/health")
                    .header("x-codeium-csrf-token", csrf).get().build()
                healthClient.newCall(req).execute().use { it.code }
            }.getOrDefault(-1)
            when (code) {
                200, 404 -> return code
                503 -> delay(700)
                else -> if (code > 0) return code else delay(400)
            }
        }
        return 503
    }

    private fun handleFrame(m: ViauraVoiceProto.ServerMessage) {
        if (!voiceSuppressed) m.voiceAudio?.let { playQueue.offer(it) }
        if (m.clearAudio) clearPlayback()
        m.userSpeech?.let { us ->
            if (us.text.isNotBlank()) onUserCaption(us.text.trim(), us.interim)
        }
        m.voiceTranscript?.let { vt ->
            if (vt.text.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val newTurn = (now - lastAgentChunkAt) > 1500L
                lastAgentChunkAt = now
                onAgentCaption(vt.text, newTurn)
            }
        }
        m.status?.let { st ->
            if (st.cascadeId.isNotBlank()) {
                conversation = st.cascadeId
                onConversationMoved(st.cascadeId)
            }
            when (st.state) {
                1 -> onState("connecting", "Starting $VOICE_NAME...")
                2 -> { reconnects = 0; onState("listening", "Listening...") }
                3 -> onState("connecting", "Reconnecting...")
                4 -> reconnect("Voice session stopped")
                5 -> reconnect(st.message.ifBlank { "Voice session failed" })
            }
        }
    }

    private fun setupAudioRouting() {
        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager = am
            prevAudioMode = am.mode
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            routeToLoudspeaker(am)
            applyCallVolume()
        }
    }

    private fun startPlayer() {
        val minBuf = AudioTrack.getMinBufferSize(VOICE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(VOICE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(max(minBuf, VOICE_RATE)) // 500ms
                .build()
        }.getOrNull() ?: return
        track = t
        // Android 12+ waits for a full buffer before (re)starting: short sentence endings would stay silent
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { t.setStartThresholdInFrames(VOICE_RATE / 10) }
        runCatching { t.play() }
        playThread = Thread({
            var level = 0f
            var speaking = false
            while (running) {
                val chunk = try { playQueue.poll(60, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { break }
                if (chunk == null) {
                    level *= 0.7f
                    if (level < 0.01f) level = 0f
                    if (speaking && level == 0f) {
                        speaking = false
                        onVoiceLevel(0f)
                        if (running) onState("listening", "Listening...")
                    } else if (level > 0f) {
                        onVoiceLevel(level)
                    }
                    continue
                }
                val gen = generation
                if (!speaking) {
                    val from = System.currentTimeMillis()
                    try {
                        while (running && gen == generation && System.currentTimeMillis() - from < PREBUFFER_WAIT_MS &&
                            chunk.size + playQueue.sumOf { it.size } < PREBUFFER_BYTES
                        ) Thread.sleep(20)
                    } catch (_: InterruptedException) { break }
                }
                var off = 0
                while (off < chunk.size && running && gen == generation) {
                    val len = min(PLAY_SLICE_BYTES, chunk.size - off)
                    var sum = 0.0
                    var i = off
                    while (i + 1 < off + len) {
                        val v = ((chunk[i + 1].toInt() shl 8) or (chunk[i].toInt() and 0xff)).toShort().toInt()
                        sum += (v * v).toDouble()
                        i += 2
                    }
                    val raw = min(1f, (sqrt(sum / (len / 2).coerceAtLeast(1)) / 32768.0 * 5.0).toFloat())
                    level = max(raw, level * 0.85f)
                    if (!speaking) { speaking = true; onState("speaking", "Speaking...") }
                    onVoiceLevel(level)
                    val slice = chunk.copyOfRange(off, off + len)
                    val w = t.write(if (speakerOn) amplify(slice, LOUD_GAIN) else slice, 0, len, AudioTrack.WRITE_BLOCKING)
                    if (w <= 0) break
                    playingUntil = max(playingUntil, System.currentTimeMillis()) + w / (VOICE_RATE * 2 / 1000)
                    off += w
                }
            }
            onVoiceLevel(0f)
        }, "viaura-fola-play").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    private fun clearPlayback() {
        generation++
        playingUntil = 0L
        playQueue.clear()
        runCatching {
            track?.pause()
            track?.flush()
            track?.play()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMic(myLink: Int) {
        micThread = Thread({
            val minBuf = AudioRecord.getMinBufferSize(MIC_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION, MIC_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    max(minBuf, MIC_CHUNK_SAMPLES * 2 * 4)
                )
            }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
                rec?.release()
                onFallbackNeeded("Microphone unavailable")
                return@Thread
            }
            val aec = if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
            val ns = if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
            val agc = if (AutomaticGainControl.isAvailable()) runCatching { AutomaticGainControl.create(rec.audioSessionId)?.apply { enabled = false } }.getOrNull() else null
            try {
                rec.startRecording()
                val buf = ShortArray(MIC_CHUNK_SAMPLES)
                val out = ByteArray(MIC_CHUNK_SAMPLES * 2)
                var level = 0f
                var loudFrames = 0
                var openFrames = 0
                val preRoll = ArrayDeque<ByteArray>()
                while (running && link == myLink) {
                    var n = 0
                    while (n < MIC_CHUNK_SAMPLES && running) {
                        val r = rec.read(buf, n, MIC_CHUNK_SAMPLES - n)
                        if (r < 0) return@Thread
                        n += r
                    }
                    if (!running) break
                    var sum = 0.0
                    for (i in 0 until MIC_CHUNK_SAMPLES) {
                        val v = if (muted || appSpeaking) 0 else buf[i].toInt()
                        sum += (v * v).toDouble()
                        out[2 * i] = (v and 0xff).toByte()
                        out[2 * i + 1] = ((v shr 8) and 0xff).toByte()
                    }
                    val rms = sqrt(sum / MIC_CHUNK_SAMPLES) / 32768.0
                    val raw = min(1f, (rms * 7.0).toFloat())
                    level = max(raw, level * 0.8f)
                    onMicLevel(if (muted || appSpeaking) 0f else level)
                    // Echo gate: while Fola is audible, its own speaker sound must not interrupt it.
                    // Only clearly loud speech (3 frames = 120ms) opens the mic for barge-in.
                    var frame = out.copyOf()
                    if (System.currentTimeMillis() < playingUntil + ECHO_TAIL_MS) {
                        loudFrames = if (rms > BARGE_IN_RMS) loudFrames + 1 else 0
                        if (loudFrames >= 3) openFrames = 12
                        if (openFrames > 0) {
                            openFrames--
                            while (preRoll.isNotEmpty()) ws?.send(ViauraVoiceProto.encodeMicAudio(preRoll.removeFirst()).toByteString())
                        } else {
                            preRoll.addLast(frame)
                            if (preRoll.size > 2) preRoll.removeFirst()
                            frame = ByteArray(out.size)
                        }
                    } else {
                        loudFrames = 0
                        openFrames = 0
                        preRoll.clear()
                    }
                    ws?.send(ViauraVoiceProto.encodeMicAudio(frame).toByteString())
                }
            } finally {
                runCatching { rec.stop() }
                rec.release()
                runCatching { aec?.release() }
                runCatching { ns?.release() }
                runCatching { agc?.release() }
                onMicLevel(0f)
            }
        }, "viaura-fola-mic").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    fun stop() {
        val wasRunning = running
        running = false
        link++
        appSpeaking = false
        voiceSuppressed = false
        runCatching { ws?.close(1000, "bye") }
        ws = null
        micThread?.interrupt(); micThread = null
        playThread?.interrupt(); playThread = null
        playQueue.clear()
        runCatching { track?.stop(); track?.release() }
        track = null
        runCatching {
            audioManager?.let { am ->
                if (prevCallVolume >= 0) am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, prevCallVolume, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.clearCommunicationDevice()
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
                am.mode = prevAudioMode
            }
        }
        prevCallVolume = -1
        onMicLevel(0f)
        onVoiceLevel(0f)
        if (wasRunning) AntigravityForegroundService.release(appContext)
    }
}
