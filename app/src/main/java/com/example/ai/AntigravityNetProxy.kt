package com.example.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Loopback CONNECT tunnel so agy resolves names through Android instead of Go's resolver. */
internal class AntigravityNetProxy(context: Context, private val onError: (String) -> Unit) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val cache = ConcurrentHashMap<String, Pair<Long, List<InetAddress>>>()
    private val pool = Executors.newCachedThreadPool()
    private val doh = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).callTimeout(3, TimeUnit.SECONDS).build()
    private var server: ServerSocket? = null

    val port: Int get() = server?.localPort ?: 0
    val isAlive: Boolean get() = server?.isClosed == false

    fun start() {
        if (isAlive) return
        val s = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        server = s
        thread(isDaemon = true, name = "agy-proxy") {
            while (!s.isClosed) {
                val client = try { s.accept() } catch (_: Exception) { break }
                pool.execute { handle(client) }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    fun prewarm(hosts: List<String>) = hosts.forEach { host -> pool.execute { resolve(host) } }

    private fun resolve(host: String): List<InetAddress> {
        cache[host]?.let { if (System.currentTimeMillis() - it.first < 10 * 60_000) return it.second }
        val network: Network? = connectivity?.activeNetwork
        var found = runCatching { network?.getAllByName(host)?.toList().orEmpty() }.getOrDefault(emptyList())
        if (found.isEmpty()) found = runCatching { InetAddress.getAllByName(host).toList() }.getOrDefault(emptyList())
        if (found.isEmpty()) found = dohLookup("https://1.1.1.1/dns-query?name=$host&type=A")
        if (found.isEmpty()) found = dohLookup("https://8.8.8.8/resolve?name=$host&type=A")
        val sorted = found.sortedBy { if (it is Inet4Address) 0 else 1 }
        if (sorted.isNotEmpty()) cache[host] = System.currentTimeMillis() to sorted
        return sorted
    }

    private fun dohLookup(url: String): List<InetAddress> = runCatching {
        val request = Request.Builder().url(url).header("Accept", "application/dns-json").build()
        doh.newCall(request).execute().use { r ->
            val answers = JSONObject(r.body?.string().orEmpty()).optJSONArray("Answer") ?: return@use emptyList()
            (0 until answers.length()).mapNotNull { i ->
                val a = answers.getJSONObject(i)
                if (a.optInt("type") == 1) InetAddress.getByName(a.getString("data")) else null
            }
        }
    }.getOrDefault(emptyList())

    private fun connect(host: String, port: Int): Socket {
        val addresses = resolve(host)
        if (addresses.isEmpty()) throw java.net.UnknownHostException("DNS lookup failed for $host")
        var last: Exception? = null
        repeat(2) {
            for (address in addresses) {
                val factories: List<() -> Socket> = listOfNotNull(
                    connectivity?.activeNetwork?.let { n -> { n.socketFactory.createSocket() } },
                    { Socket() }
                )
                for (create in factories) {
                    var socket: Socket? = null
                    try {
                        socket = create()
                        socket.connect(InetSocketAddress(address, port), 3500)
                        return socket
                    } catch (e: Exception) {
                        runCatching { socket?.close() }
                        last = e
                    }
                }
            }
        }
        throw last ?: java.io.IOException("Connect failed")
    }

    private fun readLine(input: InputStream): String {
        val line = StringBuilder()
        while (line.length < 8192) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) line.append(c.toChar())
        }
        return line.toString()
    }

    private fun handle(client: Socket) {
        var upstream: Socket? = null
        try {
            val input = client.getInputStream()
            val output = client.getOutputStream()
            val request = readLine(input).split(' ')
            while (readLine(input).isNotEmpty()) Unit
            if (request.size < 2 || request[0] != "CONNECT") {
                onError("Proxy: unsupported request ${request.firstOrNull()}")
                output.write("HTTP/1.1 501 Not Implemented\r\n\r\n".toByteArray())
                return
            }
            val host = request[1].substringBeforeLast(':').trim('[', ']')
            val port = request[1].substringAfterLast(':').toIntOrNull() ?: 443
            val remote = try {
                connect(host, port)
            } catch (e: Exception) {
                onError("Proxy: $host:$port failed: ${e.javaClass.simpleName}: ${e.message}")
                output.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray())
                return
            }
            upstream = remote
            output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
            output.flush()
            val back = thread(isDaemon = true) { pipe(remote.getInputStream(), output); runCatching { client.shutdownOutput() } }
            pipe(input, remote.getOutputStream())
            runCatching { remote.shutdownOutput() }
            back.join()
        } catch (_: Exception) {
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    private fun pipe(from: InputStream, to: OutputStream) {
        runCatching {
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                to.write(buf, 0, n)
                to.flush()
            }
        }
    }
}
