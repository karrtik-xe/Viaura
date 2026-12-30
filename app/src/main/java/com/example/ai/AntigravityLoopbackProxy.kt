package com.example.ai

import android.content.Context
import android.net.ConnectivityManager
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Embedded loopback-only HTTP/HTTPS CONNECT tunnel proxy bound strictly to `127.0.0.1:0`.
 * Solves Go subprocess DNS lookup failures (`lookup oauth2.googleapis.com: no such host`) on Android
 * by resolving hosts through cache -> activeNetwork -> InetAddress -> raw-IP DoH (1.1.1.1 / 8.8.8.8).
 * Feature: Settings > Advanced > AI Features > Antigravity.
 * Entry point: `ai/AntigravityHubClient.kt`.
 * Documented in: `brain/categories/settings.md`.
 */
internal class AntigravityLoopbackProxy(
    private val appContext: Context,
    private val onDiagnostic: (String) -> Unit
) {
    companion object {
        private const val DNS_TTL_MS = 10L * 60L * 1000L
        private const val DOH_TIMEOUT_MS = 3000L
        private const val CONNECT_TIMEOUT_MS = 3500
        private const val MAX_CONNECT_ATTEMPTS = 2
    }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var pool: ExecutorService? = null
    private val dnsCache = ConcurrentHashMap<String, Pair<List<InetAddress>, Long>>()

    private val dohHttp = OkHttpClient.Builder()
        .connectTimeout(DOH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(DOH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(DOH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    @Volatile var port: Int = 0
        private set

    val isRunning: Boolean
        get() = running.get() && serverSocket?.isClosed == false && port > 0

    fun proxyUrl(): String = "http://127.0.0.1:$port"

    @Synchronized
    fun start(): Int {
        if (isRunning) return port
        stop()
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        serverSocket = ss
        port = ss.localPort
        running.set(true)
        pool = Executors.newCachedThreadPool()
        acceptThread = Thread({
            while (running.get() && !ss.isClosed) {
                try {
                    val client = ss.accept()
                    pool?.execute { handleClient(client) }
                } catch (_: Throwable) {
                    if (!running.get() || ss.isClosed) break
                }
            }
        }, "antigravity-proxy-accept").apply {
            isDaemon = true
            start()
        }
        onDiagnostic("Proxy started on 127.0.0.1:$port")
        return port
    }

    @Synchronized
    fun stop() {
        running.set(false)
        port = 0
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
        runCatching { pool?.shutdownNow() }
        pool = null
    }

    fun clearDnsCache() {
        dnsCache.clear()
    }

    fun preWarmHosts(hosts: List<String>) {
        val threads = hosts.mapNotNull { host ->
            val clean = host.trim().lowercase()
            if (clean.isBlank()) return@mapNotNull null
            Thread({
                val resolved = resolveHost(clean)
                if (resolved.isNotEmpty()) {
                    onDiagnostic("DNS warm OK: $clean -> ${resolved.first().hostAddress}")
                } else {
                    onDiagnostic("DNS warm MISS: $clean")
                }
            }, "agy-dns-$clean").apply {
                isDaemon = true
                start()
            }
        }
        val deadline = System.currentTimeMillis() + 2500L
        threads.forEach { t ->
            val wait = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
            runCatching { t.join(wait) }
        }
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            try {
                sock.soTimeout = 30_000
                val input = BufferedInputStream(sock.getInputStream())
                val output = sock.getOutputStream()
                val headerBytes = readHeaders(input) ?: return
                val headerText = String(headerBytes, Charsets.ISO_8859_1)
                val lines = headerText.split("\r\n")
                val requestLine = lines.firstOrNull().orEmpty()
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    sendError(output, 400, "Bad Request")
                    return
                }
                val method = parts[0].uppercase()
                val target = parts[1]

                if (method == "CONNECT") {
                    handleConnect(sock, input, output, target)
                } else {
                    handleHttpForward(sock, input, output, method, target, lines.drop(1))
                }
            } catch (e: Exception) {
                onDiagnostic("Proxy client error: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun handleConnect(
        client: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        target: String
    ) {
        val (host, destPort) = parseHostPort(target, 443) ?: run {
            sendError(clientOut, 400, "Invalid CONNECT target")
            return
        }
        val upstream = try {
            connectWithFallback(host, destPort)
        } catch (e: Exception) {
            val msg = "Proxy CONNECT $host:$destPort failed: ${e.message ?: e.javaClass.simpleName}"
            onDiagnostic(msg)
            sendError(clientOut, 502, "Bad Gateway")
            return
        }
        upstream.use { up ->
            up.soTimeout = 0
            client.soTimeout = 0
            clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
            clientOut.flush()

            val t1 = Thread({
                pipe(clientIn, up.getOutputStream())
                runCatching { up.shutdownOutput() }
            }, "agy-p-c2u")
            val t2 = Thread({
                pipe(up.getInputStream(), clientOut)
                runCatching { client.shutdownOutput() }
            }, "agy-p-u2c")
            t1.isDaemon = true
            t2.isDaemon = true
            t1.start()
            t2.start()
            t1.join()
            t2.join()
        }
    }

    private fun handleHttpForward(
        client: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        method: String,
        target: String,
        headerLines: List<String>
    ) {
        val url = runCatching { URL(target) }.getOrNull() ?: run {
            sendError(clientOut, 400, "Invalid URL")
            return
        }
        val host = url.host ?: return sendError(clientOut, 400, "Missing host")
        val destPort = if (url.port > 0) url.port else if (url.protocol.equals("https", true)) 443 else 80
        val path = buildString {
            append(url.path.ifBlank { "/" })
            if (!url.query.isNullOrBlank()) append('?').append(url.query)
        }
        val upstream = try {
            connectWithFallback(host, destPort)
        } catch (e: Exception) {
            onDiagnostic("Proxy HTTP $host:$destPort failed: ${e.message ?: e.javaClass.simpleName}")
            sendError(clientOut, 502, "Bad Gateway")
            return
        }
        upstream.use { up ->
            up.soTimeout = 30_000
            client.soTimeout = 30_000
            val upOut = up.getOutputStream()
            val reqBuf = StringBuilder()
            reqBuf.append("$method $path HTTP/1.1\r\n")
            var hasConnection = false
            headerLines.forEach { ln ->
                if (ln.isBlank()) return@forEach
                val lower = ln.lowercase()
                if (lower.startsWith("proxy-connection:") || lower.startsWith("proxy-authorization:")) return@forEach
                if (lower.startsWith("connection:")) {
                    hasConnection = true
                    reqBuf.append("Connection: close\r\n")
                } else {
                    reqBuf.append(ln).append("\r\n")
                }
            }
            if (!hasConnection) reqBuf.append("Connection: close\r\n")
            reqBuf.append("\r\n")
            upOut.write(reqBuf.toString().toByteArray(Charsets.ISO_8859_1))
            upOut.flush()

            val contentLen = headerLines.firstOrNull { it.lowercase().startsWith("content-length:") }
                ?.substringAfter(':')?.trim()?.toLongOrNull() ?: 0L
            if (contentLen > 0L) {
                copyFixed(clientIn, upOut, contentLen)
                upOut.flush()
            }
            pipe(up.getInputStream(), clientOut)
        }
    }

    private fun connectWithFallback(host: String, port: Int): Socket {
        val addrs = resolveHost(host)
        if (addrs.isEmpty()) throw IOException("DNS resolution failed for $host")
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = runCatching { cm?.activeNetwork }.getOrNull()
        var lastError: Throwable? = null
        val candidates = addrs.take(4)

        for (addr in candidates) {
            val endpoint = InetSocketAddress(addr, port)
            repeat(MAX_CONNECT_ATTEMPTS) { attempt ->
                // Try activeNetwork socket factory first (keeps socket bound properly when switching apps), then plain Socket.
                val socket = if (attempt == 0 && activeNet != null) {
                    runCatching { activeNet.socketFactory.createSocket() }.getOrElse { Socket() }
                } else {
                    Socket()
                }
                try {
                    socket.tcpNoDelay = true
                    socket.connect(endpoint, CONNECT_TIMEOUT_MS)
                    return socket
                } catch (t: Throwable) {
                    lastError = t
                    runCatching { socket.close() }
                }
            }
        }
        throw IOException("Connect $host:$port failed: ${lastError?.message ?: "unreachable"}", lastError)
    }

    private fun resolveHost(rawHost: String): List<InetAddress> {
        val host = rawHost.trim().removeSurrounding("[", "]").lowercase()
        if (host.isBlank()) return emptyList()
        if (isIpLiteral(host)) {
            return runCatching { listOf(InetAddress.getByName(host)) }.getOrDefault(emptyList())
        }
        val now = System.currentTimeMillis()
        dnsCache[host]?.let { (cached, expiry) ->
            if (now < expiry && cached.isNotEmpty()) return cached
        }

        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = runCatching { cm?.activeNetwork }.getOrNull()

        // 1. activeNetwork.getAllByName()
        var resolved = activeNet?.let { net ->
            runCatching { net.getAllByName(host).toList() }.getOrDefault(emptyList())
        }.orEmpty()

        // 2. InetAddress.getAllByName()
        if (resolved.isEmpty()) {
            resolved = runCatching { InetAddress.getAllByName(host).toList() }.getOrDefault(emptyList())
        }

        // 3. Raw-IP DoH fallback (Cloudflare 1.1.1.1, then Google 8.8.8.8)
        if (resolved.isEmpty()) {
            val encoded = URLEncoder.encode(host, "UTF-8")
            resolved = queryDohJson("https://1.1.1.1/dns-query?name=$encoded&type=A")
                .ifEmpty { queryDohJson("https://8.8.8.8/resolve?name=$encoded&type=A") }
            if (resolved.isNotEmpty()) {
                onDiagnostic("Proxy DoH resolved $host -> ${resolved.first().hostAddress}")
            }
        }

        if (resolved.isNotEmpty()) {
            val sorted = resolved.sortedByDescending { it is Inet4Address }
            dnsCache[host] = sorted to (now + DNS_TTL_MS)
            return sorted
        }
        onDiagnostic("Proxy DNS failed for $host (network + system + DoH)")
        return emptyList()
    }

    private fun queryDohJson(url: String): List<InetAddress> {
        return try {
            val req = Request.Builder()
                .url(url)
                .addHeader("Accept", "application/dns-json")
                .get()
                .build()
            dohHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val arr = JSONObject(body).optJSONArray("Answer") ?: return emptyList()
                val out = ArrayList<InetAddress>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    if (item.optInt("type", 0) != 1) continue // Type A (IPv4)
                    val data = item.optString("data").trim()
                    if (isIpv4Literal(data)) {
                        runCatching { InetAddress.getByName(data) }.getOrNull()?.let { out.add(it) }
                    }
                }
                out
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun readHeaders(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var state = 0
        while (out.size() < 64 * 1024) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return out.toByteArray()
                b == '\r'.code -> 1
                else -> 0
            }
        }
        return null
    }

    private fun pipe(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: Throwable) {}
    }

    private fun copyFixed(input: InputStream, output: OutputStream, length: Long) {
        var remaining = length
        val buf = ByteArray(8192)
        while (remaining > 0L) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (n <= 0) break
            output.write(buf, 0, n)
            remaining -= n
        }
    }

    private fun sendError(out: OutputStream, code: Int, reason: String) {
        runCatching {
            val body = "$code $reason\n"
            val resp = "HTTP/1.1 $code $reason\r\nContent-Type: text/plain\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
            out.write(resp.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }
    }

    private fun parseHostPort(target: String, defaultPort: Int): Pair<String, Int>? {
        val trimmed = target.trim()
        if (trimmed.isBlank()) return null
        return if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            if (close < 0) return null
            val host = trimmed.substring(1, close)
            val port = if (close + 1 < trimmed.length && trimmed[close + 1] == ':') {
                trimmed.substring(close + 2).toIntOrNull() ?: defaultPort
            } else defaultPort
            host to port
        } else {
            val colon = trimmed.lastIndexOf(':')
            if (colon > 0 && colon < trimmed.length - 1) {
                val host = trimmed.substring(0, colon)
                val port = trimmed.substring(colon + 1).toIntOrNull() ?: return null
                host to port
            } else trimmed to defaultPort
        }
    }

    private fun isIpLiteral(host: String): Boolean =
        isIpv4Literal(host) || host.contains(':')

    private fun isIpv4Literal(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            val v = p.toIntOrNull() ?: return false
            v in 0..255
        }
    }
}
