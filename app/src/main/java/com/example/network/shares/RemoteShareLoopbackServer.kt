package com.example.network.shares

import android.net.Uri
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local 127.0.0.1 HTTP/1.1 range server that streams SMB, WebDAV, FTP, and SFTP files to the xe engine
 * and Android MediaPlayer with full byte-range (206 Partial Content) seeking support.
 */
object RemoteShareLoopbackServer {
    private data class RegisteredTarget(
        val config: RemoteShareConfig,
        val entry: RemoteFileEntry
    )

    private val seq = AtomicInteger(0)
    private val pool = Executors.newCachedThreadPool { r ->
        Thread(r, "viaura-share-http-" + seq.incrementAndGet()).apply { isDaemon = true }
    }
    private val targets = ConcurrentHashMap<String, RegisteredTarget>()
    private var server: ServerSocket? = null

    @Synchronized
    private fun ensureStarted(): Int {
        val current = server
        if (current != null && !current.isClosed) return current.localPort
        val ss = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        server = ss
        Thread({
            while (!ss.isClosed) {
                try {
                    val sock = ss.accept()
                    pool.execute { handleClient(sock) }
                } catch (_: Throwable) {
                    if (ss.isClosed) break
                }
            }
        }, "viaura-share-accept").apply { isDaemon = true }.start()
        return ss.localPort
    }

    fun registerStreamUrl(config: RemoteShareConfig, entry: RemoteFileEntry): String {
        val port = ensureStarted()
        val key = UUID.nameUUIDFromBytes("${config.id}:${entry.fullPath}".toByteArray()).toString()
        targets[key] = RegisteredTarget(config, entry)
        return "http://127.0.0.1:$port/share/$key/${Uri.encode(entry.name)}"
    }

    private fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "ts", "m2ts" -> "video/mp2t"
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 30_000
                val input = BufferedInputStream(s.getInputStream())
                val out = s.getOutputStream()
                val headers = ArrayList<String>()
                val lineBuf = StringBuilder()
                while (true) {
                    val b = input.read()
                    if (b < 0) break
                    if (b == '\n'.code) {
                        val line = lineBuf.toString().trimEnd('\r')
                        lineBuf.setLength(0)
                        if (line.isEmpty()) break
                        headers.add(line)
                    } else {
                        lineBuf.append(b.toChar())
                    }
                }
                val requestLine = headers.firstOrNull() ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val reqPath = parts[1]
                val segs = reqPath.trimStart('/').split('/')
                if (segs.size < 2 || segs[0] != "share") {
                    writeSimple(out, "404 Not Found")
                    return
                }
                val target = targets[segs[1]]
                if (target == null) {
                    writeSimple(out, "404 Not Found")
                    return
                }

                val rangeHeader = headers.firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                    ?.substringAfter(':')?.trim()

                RemoteShareEngine.openStreamHandle(target.config, target.entry.fullPath, target.entry.sizeBytes).use { handle ->
                    val total = handle.contentLength
                    val mime = mimeFor(target.entry.name)
                    if (total <= 0L) {
                        writeSimple(out, "502 Bad Gateway")
                        return
                    }

                    var start = 0L
                    var end = total - 1L
                    var isPartial = false
                    if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", true)) {
                        val spec = rangeHeader.substringAfter('=').substringBefore(',').trim()
                        val dash = spec.indexOf('-')
                        if (dash >= 0) {
                            val left = spec.substring(0, dash).trim()
                            val right = spec.substring(dash + 1).trim()
                            if (left.isEmpty() && right.isNotEmpty()) {
                                val suffix = right.toLongOrNull() ?: 0L
                                start = (total - suffix).coerceAtLeast(0L)
                            } else {
                                start = left.toLongOrNull()?.coerceIn(0L, total - 1L) ?: 0L
                                val reqEnd = right.toLongOrNull()
                                if (reqEnd != null) end = reqEnd.coerceIn(start, total - 1L)
                            }
                            isPartial = true
                        }
                    }

                    val contentLen = (end - start + 1L).coerceAtLeast(0L)
                    val status = if (isPartial) "206 Partial Content" else "200 OK"
                    val sb = StringBuilder()
                    sb.append("HTTP/1.1 ").append(status).append("\r\n")
                    sb.append("Content-Type: ").append(mime).append("\r\n")
                    sb.append("Accept-Ranges: bytes\r\n")
                    sb.append("Content-Length: ").append(contentLen).append("\r\n")
                    if (isPartial) {
                        sb.append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(total).append("\r\n")
                    }
                    sb.append("Connection: close\r\n\r\n")
                    out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))

                    if (method != "HEAD") {
                        val buf = ByteArray(65536)
                        var pos = start
                        var remaining = contentLen
                        while (remaining > 0L) {
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val read = handle.readAt(pos, buf, toRead)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            pos += read
                            remaining -= read
                        }
                    }
                    out.flush()
                }
            }
        }
    }

    private fun writeSimple(out: OutputStream, status: String) {
        val resp = "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        runCatching {
            out.write(resp.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }
    }
}
