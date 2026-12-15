package com.example.ui.screens

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class GoogleCastDevice(
    val id: String,
    val name: String,
    val model: String,
    val host: String,
    val port: Int
)

/**
 * Self-contained Google Cast v2 (Chromecast / Google TV) protocol client:
 * - Discovers receivers on Wi-Fi via NsdManager (_googlecast._tcp.)
 * - Connects over TLS port 8009 using CastMessage protobuf framing
 * - Launches the Default Media Receiver (CC1AD845), loads media + WebVTT subtitles, and supports play/pause/seek/volume/stop
 */
object GoogleCastClient {
    private const val RECEIVER_APP_ID = "CC1AD845"
    private const val NS_CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
    private const val NS_HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
    private const val NS_RECEIVER = "urn:x-cast:com.google.cast.receiver"
    private const val NS_MEDIA = "urn:x-cast:com.google.cast.media"

    val devices = mutableStateListOf<GoogleCastDevice>()
    var searching by mutableStateOf(false)
        private set
    var active by mutableStateOf<GoogleCastDevice?>(null)
        private set
    var remotePlaying by mutableStateOf(false)
        private set
    var remotePositionMs by mutableLongStateOf(0L)
        private set
    var remoteDurationMs by mutableLongStateOf(0L)
        private set
    var remoteVolume by mutableFloatStateOf(1f)
        private set
    var subtitlesActive by mutableStateOf(false)
        private set

    var onEnded: (() -> Unit)? = null
    var onRemotePlayState: ((Boolean) -> Unit)? = null
    @Volatile var suppressEcho = false

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "viaura-gcast-io").apply { isDaemon = true } }
    private val reqSeq = AtomicInteger(1)

    @Volatile private var generation = 0
    @Volatile private var socket: SSLSocket? = null
    @Volatile private var outStream: DataOutputStream? = null
    @Volatile private var transportId: String? = null
    @Volatile private var mediaSessionId: Long = 0L
    @Volatile private var activeSubtitleTrackId: Int? = null
    @Volatile private var lastLocalCmdAt = 0L
    @Volatile private var pendingSeekMs = 0L
    @Volatile private var subServer: ServerSocket? = null
    @Volatile private var cachedVttBytes: ByteArray? = null

    private val seekRunnable = Runnable {
        val ms = pendingSeekMs
        val tid = transportId ?: return@Runnable
        val msid = mediaSessionId
        if (msid <= 0L) return@Runnable
        io.execute {
            sendCastMessage(
                destinationId = tid,
                namespace = NS_MEDIA,
                payload = JSONObject().apply {
                    put("type", "SEEK")
                    put("mediaSessionId", msid)
                    put("currentTime", ms / 1000.0)
                    put("requestId", reqSeq.getAndIncrement())
                }.toString()
            )
        }
    }

    private var activeDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var activeNsdManager: NsdManager? = null

    fun discover(context: Context) {
        val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        stopDiscovery()
        activeNsdManager = nsd
        devices.clear()
        searching = true

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                runCatching {
                    nsd.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            val host = info.host?.hostAddress ?: return
                            val port = info.port.takeIf { it > 0 } ?: 8009
                            val fn = info.attributes["fn"]?.let { String(it, Charsets.UTF_8) }
                            val md = info.attributes["md"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
                            val id = info.attributes["id"]?.let { String(it, Charsets.UTF_8) } ?: "$host:$port"
                            val dev = GoogleCastDevice(
                                id = id,
                                name = fn?.ifBlank { null } ?: info.serviceName ?: host,
                                model = md,
                                host = host,
                                port = port
                            )
                            main.post {
                                if (devices.none { it.id == dev.id || (it.host == dev.host && it.port == dev.port) }) {
                                    devices.add(dev)
                                }
                            }
                        }
                    })
                }
            }
            override fun onServiceLost(service: NsdServiceInfo?) {}
            override fun onDiscoveryStopped(serviceType: String?) {}
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                main.post { searching = false }
            }
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
        }

        activeDiscoveryListener = listener
        runCatching {
            nsd.discoverServices("_googlecast._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            searching = false
        }
        main.postDelayed({
            stopDiscovery()
            searching = false
        }, 4500L)
    }

    private fun stopDiscovery() {
        val l = activeDiscoveryListener
        val n = activeNsdManager
        activeDiscoveryListener = null
        if (l != null && n != null) {
            runCatching { n.stopServiceDiscovery(l) }
        }
    }

    fun start(
        context: Context,
        device: GoogleCastDevice,
        mediaPath: String,
        title: String,
        positionMs: Long,
        onDone: (Boolean, String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val gen = ++generation
        io.execute {
            var ok = false
            var msg = "Could not connect to Chromecast"
            try {
                closeSocketOnly()
                val lan = DlnaCast.lanAddress(appCtx)
                val url: String? = when {
                    mediaPath.startsWith("http://127.0.0.1") || mediaPath.startsWith("http://localhost") -> {
                        msg = "Local proxy streams cannot be cast directly"
                        null
                    }
                    mediaPath.startsWith("http://") || mediaPath.startsWith("https://") -> mediaPath
                    mediaPath.startsWith("archive://") || mediaPath.startsWith("magnet:") -> {
                        msg = "This source cannot be cast directly"
                        null
                    }
                    else -> {
                        if (lan == null) {
                            msg = "Wi-Fi address not found"
                            null
                        } else {
                            com.example.util.archive.ArchiveStreamServer.castUrlFor(
                                appCtx,
                                mediaPath,
                                title.ifBlank { mediaPath.substringAfterLast('/') },
                                lan
                            )
                        }
                    }
                }
                if (url == null) {
                    main.post { onDone(false, msg) }
                    return@execute
                }

                // Check for sibling .srt or .vtt subtitle to serve as WebVTT
                val vttUrl = if (lan != null && !mediaPath.startsWith("http")) {
                    prepareSiblingVttUrl(mediaPath, lan)
                } else null

                val mime = if (url.contains("/cast/")) com.example.util.archive.ArchiveStreamServer.castMimeFor(url)
                else com.example.util.archive.ArchiveEngine.mimeTypeFor(url.substringBefore('?')).let {
                    if (it == "application/octet-stream") "video/mp4" else it
                }

                val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                })
                val sslCtx = SSLContext.getInstance("TLS")
                sslCtx.init(null, trustAll, SecureRandom())
                val sslSock = sslCtx.socketFactory.createSocket() as SSLSocket
                sslSock.connect(InetSocketAddress(device.host, device.port), 6000)
                sslSock.soTimeout = 18_000
                sslSock.startHandshake()

                socket = sslSock
                outStream = DataOutputStream(sslSock.outputStream)
                val inStream = DataInputStream(sslSock.inputStream)

                // 1. Connect to receiver
                sendCastMessage("receiver-0", NS_CONNECTION, """{"type":"CONNECT"}""")
                // 2. Launch Default Media Receiver
                val launchReqId = reqSeq.getAndIncrement()
                sendCastMessage(
                    "receiver-0",
                    NS_RECEIVER,
                    JSONObject().apply {
                        put("type", "LAUNCH")
                        put("appId", RECEIVER_APP_ID)
                        put("requestId", launchReqId)
                    }.toString()
                )

                // Wait for RECEIVER_STATUS with transportId
                var appTransportId: String? = null
                val deadline = System.currentTimeMillis() + 10_000L
                while (System.currentTimeMillis() < deadline && gen == generation) {
                    val frame = readCastMessage(inStream) ?: break
                    val (ns, payload) = frame
                    if (ns == NS_HEARTBEAT && payload.contains("\"PING\"")) {
                        sendCastMessage("receiver-0", NS_HEARTBEAT, """{"type":"PONG"}""")
                        continue
                    }
                    if (ns == NS_RECEIVER) {
                        val jo = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                        if (jo.optString("type") == "RECEIVER_STATUS") {
                            val status = jo.optJSONObject("status")
                            val apps = status?.optJSONArray("applications")
                            if (apps != null) {
                                for (i in 0 until apps.length()) {
                                    val a = apps.optJSONObject(i) ?: continue
                                    if (a.optString("appId") == RECEIVER_APP_ID) {
                                        appTransportId = a.optString("transportId").takeIf { it.isNotBlank() }
                                        break
                                    }
                                }
                            }
                            status?.optJSONObject("volume")?.let { v ->
                                val lvl = v.optDouble("level", 1.0).toFloat().coerceIn(0f, 1f)
                                main.post { remoteVolume = lvl }
                            }
                            if (appTransportId != null) break
                        }
                    }
                }

                val tid = appTransportId
                if (tid == null) {
                    msg = "Chromecast receiver did not launch"
                    closeSocketOnly()
                    com.example.util.archive.ArchiveStreamServer.stopCast()
                    main.post { onDone(false, msg) }
                    return@execute
                }

                transportId = tid
                sendCastMessage(tid, NS_CONNECTION, """{"type":"CONNECT"}""")

                // 3. Send LOAD
                val mediaObj = JSONObject().apply {
                    put("contentId", url)
                    put("streamType", "BUFFERED")
                    put("contentType", mime)
                    put("metadata", JSONObject().apply {
                        put("type", 0)
                        put("metadataType", 1)
                        put("title", title.ifBlank { "Viaura" })
                    })
                    if (vttUrl != null) {
                        put("tracks", JSONArray().put(JSONObject().apply {
                            put("trackId", 1)
                            put("type", "TEXT")
                            put("trackContentId", vttUrl)
                            put("trackContentType", "text/vtt")
                            put("name", "Subtitles")
                            put("language", "en-US")
                            put("subtype", "SUBTITLES")
                        }))
                        activeSubtitleTrackId = 1
                    } else {
                        activeSubtitleTrackId = null
                    }
                }

                val loadJson = JSONObject().apply {
                    put("type", "LOAD")
                    put("requestId", reqSeq.getAndIncrement())
                    put("media", mediaObj)
                    put("autoplay", true)
                    if (positionMs > 2000L) put("currentTime", positionMs / 1000.0)
                    if (vttUrl != null) put("activeTrackIds", JSONArray().put(1))
                }
                sendCastMessage(tid, NS_MEDIA, loadJson.toString())

                ok = true
                lastLocalCmdAt = System.currentTimeMillis()
                main.post {
                    active = device
                    remotePlaying = true
                    subtitlesActive = vttUrl != null
                    onDone(true, "")
                }

                // Reader + heartbeat loop
                startHeartbeat(gen)
                readLoop(inStream, gen)
            } catch (t: Throwable) {
                if (!ok) {
                    msg = t.message ?: "Chromecast connection failed"
                    closeSocketOnly()
                    com.example.util.archive.ArchiveStreamServer.stopCast()
                    main.post { onDone(false, msg) }
                }
            }
        }
    }

    private fun startHeartbeat(gen: Int) {
        Thread({
            while (gen == generation && socket != null) {
                try {
                    Thread.sleep(5000L)
                } catch (_: InterruptedException) {
                    break
                }
                if (gen != generation) break
                val tid = transportId
                runCatching {
                    sendCastMessage("receiver-0", NS_HEARTBEAT, """{"type":"PING"}""")
                    if (tid != null) {
                        sendCastMessage(tid, NS_MEDIA, JSONObject().apply {
                            put("type", "GET_STATUS")
                            put("requestId", reqSeq.getAndIncrement())
                        }.toString())
                    }
                }
            }
        }, "viaura-gcast-hb").apply { isDaemon = true }.start()
    }

    private fun readLoop(inStream: DataInputStream, gen: Int) {
        try {
            while (gen == generation) {
                val msg = readCastMessage(inStream) ?: break
                val (ns, payload) = msg
                when (ns) {
                    NS_HEARTBEAT -> {
                        if (payload.contains("\"PING\"")) {
                            sendCastMessage("receiver-0", NS_HEARTBEAT, """{"type":"PONG"}""")
                        }
                    }
                    NS_MEDIA -> {
                        val jo = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                        if (jo.optString("type") == "MEDIA_STATUS") {
                            val statuses = jo.optJSONArray("status")
                            val first = statuses?.optJSONObject(0) ?: continue
                            val msid = first.optLong("mediaSessionId", 0L)
                            if (msid > 0L) mediaSessionId = msid
                            val pState = first.optString("playerState")
                            val curSec = first.optDouble("currentTime", 0.0)
                            val durSec = first.optJSONObject("media")?.optDouble("duration", 0.0) ?: 0.0
                            main.post {
                                if (curSec >= 0.0) remotePositionMs = (curSec * 1000.0).toLong()
                                if (durSec > 0.0) remoteDurationMs = (durSec * 1000.0).toLong()
                                when (pState) {
                                    "PLAYING", "BUFFERING" -> {
                                        remotePlaying = true
                                        if (System.currentTimeMillis() - lastLocalCmdAt > 3500L) {
                                            onRemotePlayState?.invoke(true)
                                        }
                                    }
                                    "PAUSED" -> {
                                        remotePlaying = false
                                        if (System.currentTimeMillis() - lastLocalCmdAt > 3500L) {
                                            onRemotePlayState?.invoke(false)
                                        }
                                    }
                                    "IDLE" -> {
                                        if (first.optString("idleReason") == "FINISHED") {
                                            endSession(sendStop = false)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    NS_CONNECTION -> {
                        if (payload.contains("\"CLOSE\"")) break
                    }
                }
            }
        } catch (_: Throwable) {
        }
        if (gen == generation) {
            main.post { endSession(sendStop = false) }
        }
    }

    fun onLocalPlayPause(play: Boolean) {
        val tid = transportId ?: return
        val msid = mediaSessionId
        if (active == null || suppressEcho || msid <= 0L) return
        lastLocalCmdAt = System.currentTimeMillis()
        remotePlaying = play
        io.execute {
            sendCastMessage(tid, NS_MEDIA, JSONObject().apply {
                put("type", if (play) "PLAY" else "PAUSE")
                put("mediaSessionId", msid)
                put("requestId", reqSeq.getAndIncrement())
            }.toString())
        }
    }

    fun onLocalSeek(ms: Long) {
        if (active == null || suppressEcho) return
        lastLocalCmdAt = System.currentTimeMillis()
        pendingSeekMs = ms
        main.removeCallbacks(seekRunnable)
        main.postDelayed(seekRunnable, 350L)
    }

    fun setVolume(level: Float) {
        if (active == null) return
        val clamped = level.coerceIn(0f, 1f)
        remoteVolume = clamped
        io.execute {
            sendCastMessage("receiver-0", NS_RECEIVER, JSONObject().apply {
                put("type", "SET_VOLUME")
                put("volume", JSONObject().put("level", clamped.toDouble()))
                put("requestId", reqSeq.getAndIncrement())
            }.toString())
        }
    }

    fun toggleSubtitles(enable: Boolean) {
        val tid = transportId ?: return
        val msid = mediaSessionId
        val subId = activeSubtitleTrackId ?: return
        if (msid <= 0L) return
        subtitlesActive = enable
        io.execute {
            sendCastMessage(tid, NS_MEDIA, JSONObject().apply {
                put("type", "EDIT_TRACKS_INFO")
                put("mediaSessionId", msid)
                put("activeTrackIds", if (enable) JSONArray().put(subId) else JSONArray())
                put("requestId", reqSeq.getAndIncrement())
            }.toString())
        }
    }

    fun stop() = endSession(sendStop = true)

    private fun endSession(sendStop: Boolean) {
        val wasActive = active != null
        val tid = transportId
        val msid = mediaSessionId
        generation++
        main.removeCallbacks(seekRunnable)
        if (sendStop) {
            io.execute {
                if (tid != null && msid > 0L) {
                    runCatching {
                        sendCastMessage(tid, NS_MEDIA, JSONObject().apply {
                            put("type", "STOP")
                            put("mediaSessionId", msid)
                            put("requestId", reqSeq.getAndIncrement())
                        }.toString())
                    }
                }
                closeSocketOnly()
            }
        } else {
            io.execute { closeSocketOnly() }
        }
        com.example.util.archive.ArchiveStreamServer.stopCast()
        runCatching { subServer?.close() }
        subServer = null
        active = null
        transportId = null
        mediaSessionId = 0L
        remotePlaying = false
        subtitlesActive = false
        if (wasActive) onEnded?.invoke()
    }

    private fun closeSocketOnly() {
        runCatching { outStream?.close() }
        runCatching { socket?.close() }
        outStream = null
        socket = null
    }

    private fun prepareSiblingVttUrl(mediaPath: String, lanIp: String): String? = runCatching {
        val videoFile = File(mediaPath)
        val parent = videoFile.parentFile ?: return null
        val base = videoFile.nameWithoutExtension
        val vtt = File(parent, "$base.vtt").takeIf { it.isFile }
        val srt = File(parent, "$base.srt").takeIf { it.isFile }
        val bytes = when {
            vtt != null -> vtt.readBytes()
            srt != null -> srtToVtt(srt.readText(Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
            else -> return null
        }
        cachedVttBytes = bytes
        runCatching { subServer?.close() }
        val ss = ServerSocket(0, 8, InetAddress.getByName("0.0.0.0"))
        subServer = ss
        Thread({
            while (!ss.isClosed) {
                try {
                    val s = ss.accept()
                    Thread {
                        s.use { client ->
                            runCatching {
                                val data = cachedVttBytes ?: return@runCatching
                                val out: OutputStream = client.getOutputStream()
                                val hdr = "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: text/vtt; charset=utf-8\r\n" +
                                    "Access-Control-Allow-Origin: *\r\n" +
                                    "Content-Length: ${data.size}\r\n" +
                                    "Connection: close\r\n\r\n"
                                out.write(hdr.toByteArray(Charsets.ISO_8859_1))
                                out.write(data)
                                out.flush()
                            }
                        }
                    }.start()
                } catch (_: Throwable) {
                    if (ss.isClosed) break
                }
            }
        }, "viaura-vtt-cast").apply { isDaemon = true }.start()
        "http://$lanIp:${ss.localPort}/sub.vtt"
    }.getOrNull()

    private fun srtToVtt(srt: String): String {
        val normalized = srt.replace("\r\n", "\n").replace("\r", "\n")
        val converted = normalized.replace(Regex("(\\d{2}:\\d{2}:\\d{2}),(\\d{3})"), "$1.$2")
        return "WEBVTT\n\n$converted"
    }

    // ---- CastMessage minimal protobuf framing ----

    @Synchronized
    private fun sendCastMessage(destinationId: String, namespace: String, payload: String) {
        val os = outStream ?: return
        val proto = encodeCastMessage(
            sourceId = "sender-viaura",
            destinationId = destinationId,
            namespace = namespace,
            payloadUtf8 = payload
        )
        os.writeInt(proto.size)
        os.write(proto)
        os.flush()
    }

    private fun encodeCastMessage(
        sourceId: String,
        destinationId: String,
        namespace: String,
        payloadUtf8: String
    ): ByteArray {
        val out = ByteArrayOutputStream()
        // 1: protocol_version = 0 (varint)
        out.write(0x08)
        out.write(0x00)
        // 2: source_id
        writeLengthDelimited(out, 2, sourceId.toByteArray(Charsets.UTF_8))
        // 3: destination_id
        writeLengthDelimited(out, 3, destinationId.toByteArray(Charsets.UTF_8))
        // 4: namespace
        writeLengthDelimited(out, 4, namespace.toByteArray(Charsets.UTF_8))
        // 5: payload_type = 0 (STRING)
        out.write(0x28)
        out.write(0x00)
        // 6: payload_utf8
        writeLengthDelimited(out, 6, payloadUtf8.toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    private fun writeLengthDelimited(out: ByteArrayOutputStream, fieldNum: Int, data: ByteArray) {
        out.write((fieldNum shl 3) or 2)
        var len = data.size
        while (true) {
            if ((len and 0x7F.inv()) == 0) {
                out.write(len)
                break
            }
            out.write((len and 0x7F) or 0x80)
            len = len ushr 7
        }
        out.write(data)
    }

    private fun readCastMessage(inStream: DataInputStream): Pair<String, String>? {
        val len = inStream.readInt()
        if (len <= 0 || len > 1_048_576) return null
        val bytes = ByteArray(len)
        inStream.readFully(bytes)
        var pos = 0
        var ns = ""
        var payload = ""
        while (pos < bytes.size) {
            val tag = readVarint(bytes, pos)
            val fieldNum = tag.first ushr 3
            val wireType = tag.first and 0x07
            pos = tag.second
            when (wireType) {
                0 -> {
                    val v = readVarint(bytes, pos)
                    pos = v.second
                }
                2 -> {
                    val l = readVarint(bytes, pos)
                    val byteLen = l.first
                    pos = l.second
                    if (pos + byteLen > bytes.size) break
                    if (fieldNum == 4) ns = String(bytes, pos, byteLen, Charsets.UTF_8)
                    else if (fieldNum == 6) payload = String(bytes, pos, byteLen, Charsets.UTF_8)
                    pos += byteLen
                }
                else -> break
            }
        }
        return ns to payload
    }

    private fun readVarint(buf: ByteArray, start: Int): Pair<Int, Int> {
        var pos = start
        var shift = 0
        var result = 0
        while (pos < buf.size) {
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return result to pos
    }
}
