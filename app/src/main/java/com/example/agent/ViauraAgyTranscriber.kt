package com.example.agent

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import com.example.ai.AntigravityHubClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Proxy
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Silent voice typing matching durrgesh-xe/Kernex's AgyAudioTranscriptionManager:
 * Captures 16kHz 16-bit mono PCM via AudioRecord (NO Google mic dialog, NO beep sound!)
 * and streams chunks directly to agy hub's Connect-RPC StreamAudioTranscription / SendAudioChunk / EndAudioSession.
 * Documented in: brain/categories/settings.md.
 */
internal class ViauraAgyTranscriber {
    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val CHUNK_BYTES = 3200 // 100ms
        private val CONNECT_JSON_STREAM = "application/connect+json".toMediaType()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streamClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val active = AtomicBoolean(false)
    private var recorder: AudioRecord? = null
    private var recJob: Job? = null
    private var streamJob: Job? = null
    @Volatile private var sessionId: String = ""
    @Volatile private var lastText: String = ""
    private val seq = AtomicLong(0L)

    @SuppressLint("MissingPermission")
    fun start(
        cascadeId: String,
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
        onFinal: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        stop(deliverFinal = false) {}
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                max(minBuf, CHUNK_BYTES * 4)
            )
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            rec?.release()
            onError("Microphone not available")
            return
        }

        recorder = rec
        active.set(true)
        sessionId = ""
        lastText = ""
        seq.set(0L)
        val pending = ConcurrentLinkedQueue<Pair<Long, ByteArray>>()

        // 1. Open Connect server-streaming StreamAudioTranscription
        streamJob = scope.launch {
            try {
                val base = AntigravityHubClient.hubBaseUrl()
                val csrf = AntigravityHubClient.currentCsrf()
                val jsonPayload = JSONObject()
                    .put("mimeType", "audio/pcm;rate=16000")
                    .put("cascadeId", cascadeId)
                    .toString().toByteArray(Charsets.UTF_8)
                val envelope = ByteArrayOutputStream(jsonPayload.size + 5).apply {
                    write(0) // uncompressed Connect frame
                    write((jsonPayload.size ushr 24) and 0xFF)
                    write((jsonPayload.size ushr 16) and 0xFF)
                    write((jsonPayload.size ushr 8) and 0xFF)
                    write(jsonPayload.size and 0xFF)
                    write(jsonPayload)
                }.toByteArray()

                val req = Request.Builder()
                    .url("$base/exa.language_server_pb.LanguageServerService/StreamAudioTranscription")
                    .header("Connect-Protocol-Version", "1")
                    .header("x-codeium-csrf-token", csrf)
                    .post(envelope.toRequestBody(CONNECT_JSON_STREAM))
                    .build()

                streamClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (active.get()) onError("Voice typing HTTP ${resp.code}")
                        return@launch
                    }
                    val input = resp.body?.byteStream() ?: return@launch
                    while (active.get() && isActive) {
                        val frame = readConnectFrame(input) ?: break
                        val flags = frame.first
                        if ((flags and 2) != 0) break // end-of-stream trailer frame
                        val obj = runCatching { JSONObject(String(frame.second, Charsets.UTF_8)) }.getOrNull() ?: continue
                        obj.optJSONObject("ready")?.optString("sessionId")?.takeIf { it.isNotBlank() }?.let { sid ->
                            sessionId = sid
                        }
                        obj.optJSONObject("transcription")?.let { tr ->
                            val t = tr.optString("text")
                            val isFinal = tr.optBoolean("isFinal", false)
                            if (t.isNotBlank()) {
                                lastText = t
                                if (isFinal) onFinal(t) else onPartial(t)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (active.get()) onError(e.message ?: "Voice stream failed")
            }
        }

        // 2. Capture 16kHz PCM silently and push chunks via SendAudioChunk
        recJob = scope.launch {
            try {
                rec.startRecording()
                val buf = ByteArray(CHUNK_BYTES)
                while (active.get() && isActive) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read <= 0) continue
                    val chunk = buf.copyOf(read)
                    var sum = 0.0
                    val samples = read / 2
                    for (i in 0 until read - 1 step 2) {
                        val s = ((chunk[i + 1].toInt() shl 8) or (chunk[i].toInt() and 0xFF)).toShort().toInt()
                        sum += (s * s).toDouble()
                    }
                    if (samples > 0) onLevel((sqrt(sum / samples).toFloat() / 6500f).coerceIn(0f, 1f))
                    val sNum = seq.getAndIncrement()
                    val sid = sessionId
                    if (sid.isNotBlank()) {
                        while (pending.isNotEmpty()) {
                            val (ps, pc) = pending.poll() ?: break
                            sendChunk(sid, ps, pc)
                        }
                        sendChunk(sid, sNum, chunk)
                    } else {
                        pending.offer(sNum to chunk)
                    }
                }
            } catch (_: Exception) {
            } finally {
                onLevel(0f)
            }
        }
    }

    private fun sendChunk(sid: String, seqNum: Long, pcm: ByteArray) {
        runCatching {
            AntigravityHubClient.rpc(
                "SendAudioChunk",
                JSONObject()
                    .put("sessionId", sid)
                    .put("data", Base64.encodeToString(pcm, Base64.NO_WRAP))
                    .put("sequenceNumber", seqNum)
            )
        }
    }

    private fun readConnectFrame(input: InputStream): Pair<Int, ByteArray>? {
        val hdr = ByteArray(5)
        var got = 0
        while (got < 5) {
            val n = input.read(hdr, got, 5 - got)
            if (n < 0) return null
            got += n
        }
        val flags = hdr[0].toInt() and 0xFF
        val len = ((hdr[1].toInt() and 0xFF) shl 24) or
            ((hdr[2].toInt() and 0xFF) shl 16) or
            ((hdr[3].toInt() and 0xFF) shl 8) or
            (hdr[4].toInt() and 0xFF)
        if (len <= 0 || len > 4 * 1024 * 1024) return flags to ByteArray(0)
        val body = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(body, off, len - off)
            if (n < 0) return null
            off += n
        }
        return flags to body
    }

    fun stop(deliverFinal: Boolean = true, onDone: (String) -> Unit) {
        val wasActive = active.getAndSet(false)
        val sid = sessionId
        val lastSeq = seq.get()
        runCatching { recorder?.stop(); recorder?.release() }
        recorder = null
        recJob?.cancel(); recJob = null
        if (wasActive && sid.isNotBlank()) {
            scope.launch {
                runCatching {
                    AntigravityHubClient.rpc(
                        "EndAudioSession",
                        JSONObject().put("sessionId", sid).put("lastSequenceNumber", lastSeq)
                    )
                }
                streamJob?.cancel(); streamJob = null
                if (deliverFinal) onDone(lastText)
            }
        } else {
            streamJob?.cancel(); streamJob = null
            if (deliverFinal) onDone(lastText)
        }
    }
}
