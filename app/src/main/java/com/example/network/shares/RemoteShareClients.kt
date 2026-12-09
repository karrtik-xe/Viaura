package com.example.network.shares

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Base64
import okhttp3.OkHttpClient
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPSClient
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.InputStream
import java.io.StringReader
import java.net.URLDecoder
import java.util.EnumSet
import java.util.Properties
import java.util.concurrent.TimeUnit

object RemoteShareEngine {
    private val webDavClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
    private val propfindBody = """
        <?xml version="1.0" encoding="utf-8" ?>
        <D:propfind xmlns:D="DAV:">
          <D:prop>
            <D:displayname/>
            <D:getcontentlength/>
            <D:getlastmodified/>
            <D:resourcetype/>
          </D:prop>
        </D:propfind>
    """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())

    suspend fun listDirectory(config: RemoteShareConfig, path: String): Result<List<RemoteFileEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val entries = when (config.protocol) {
                    ShareProtocol.SMB -> listSmb(config, path)
                    ShareProtocol.WEBDAV -> listWebDav(config, path)
                    ShareProtocol.FTP -> listFtp(config, path)
                    ShareProtocol.SFTP -> listSftp(config, path)
                }
                entries.sortedWith(
                    compareByDescending<RemoteFileEntry> { it.isDirectory }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                )
            }
        }

    private fun smbAuth(config: RemoteShareConfig): AuthenticationContext = when {
        config.anonymous || config.username.isBlank() -> AuthenticationContext.guest()
        else -> AuthenticationContext(config.username, config.password.toCharArray(), config.domain.ifBlank { null })
    }

    private fun listSmb(config: RemoteShareConfig, path: String): List<RemoteFileEntry> {
        val shareName = config.shareName.trim().trim('/')
        require(shareName.isNotBlank()) { "Enter the SMB Share Name (e.g. Movies or Public)" }
        val smbCfg = SmbConfig.builder()
            .withTimeout(12, TimeUnit.SECONDS)
            .withSoTimeout(15, TimeUnit.SECONDS)
            .build()
        val client = SMBClient(smbCfg)
        return client.use { c ->
            c.connect(config.host.trim(), config.port).use { conn ->
                conn.authenticate(smbAuth(config)).use { session ->
                    (session.connectShare(shareName) as DiskShare).use { share ->
                        val rel = path.trim('/')
                        share.list(rel).mapNotNull { info ->
                            val name = info.fileName
                            if (name == "." || name == "..") return@mapNotNull null
                            val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                            val full = if (rel.isBlank()) "/$name" else "/$rel/$name"
                            RemoteFileEntry(
                                name = name,
                                fullPath = full,
                                isDirectory = isDir,
                                sizeBytes = if (isDir) 0L else info.endOfFile,
                                modifiedMs = info.lastWriteTime.toEpochMillis()
                            )
                        }
                    }
                }
            }
        }
    }

    private fun buildWebDavUrl(config: RemoteShareConfig, path: String): String {
        val scheme = if (config.useTls) "https" else "http"
        val host = config.host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val portPart = if ((config.useTls && config.port == 443) || (!config.useTls && config.port == 80)) "" else ":${config.port}"
        val cleanPath = path.trim('/').let { if (it.isBlank()) "" else "/$it" }
        return "$scheme://$host$portPart$cleanPath"
    }

    private fun webDavAuthHeader(config: RemoteShareConfig): String? {
        if (config.anonymous || config.username.isBlank()) return null
        val creds = "${config.username}:${config.password}".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.encodeToString(creds, Base64.NO_WRAP)
    }

    private fun listWebDav(config: RemoteShareConfig, path: String): List<RemoteFileEntry> {
        val url = buildWebDavUrl(config, path).let { if (it.endsWith("/")) it else "$it/" }
        val rb = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindBody)
            .header("Depth", "1")
        webDavAuthHeader(config)?.let { rb.header("Authorization", it) }

        webDavClient.newCall(rb.build()).execute().use { resp ->
            val xml = resp.body?.string().orEmpty()
            check(resp.isSuccessful || resp.code == 207) { "WebDAV error HTTP ${resp.code}" }
            return parseWebDavMultiStatus(xml, path)
        }
    }

    private fun parseWebDavMultiStatus(xml: String, requestedPath: String): List<RemoteFileEntry> {
        val normReq = "/" + requestedPath.trim('/')
        val out = ArrayList<RemoteFileEntry>()
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var inResponse = false
        var href = ""
        var displayName = ""
        var contentLength = 0L
        var isCollection = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.lowercase()) {
                        "response" -> {
                            inResponse = true
                            href = ""
                            displayName = ""
                            contentLength = 0L
                            isCollection = false
                        }
                        "href" -> if (inResponse) href = parser.nextText().trim()
                        "displayname" -> if (inResponse) displayName = parser.nextText().trim()
                        "getcontentlength" -> if (inResponse) contentLength = parser.nextText().trim().toLongOrNull() ?: 0L
                        "collection" -> if (inResponse) isCollection = true
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("response", true) && inResponse) {
                        inResponse = false
                        val decodedPath = runCatching {
                            val raw = if (href.startsWith("http", true)) android.net.Uri.parse(href).path.orEmpty() else href
                            URLDecoder.decode(raw, "UTF-8")
                        }.getOrDefault(href).trimEnd('/')
                        val cleanEntryPath = if (decodedPath.startsWith("/")) decodedPath else "/$decodedPath"
                        if (!cleanEntryPath.equals(normReq.trimEnd('/'), true) && cleanEntryPath.isNotBlank()) {
                            val name = displayName.ifBlank { cleanEntryPath.substringAfterLast('/') }.trim('/')
                            if (name.isNotBlank()) {
                                out.add(
                                    RemoteFileEntry(
                                        name = name,
                                        fullPath = cleanEntryPath,
                                        isDirectory = isCollection,
                                        sizeBytes = if (isCollection) 0L else contentLength
                                    )
                                )
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun connectFtp(config: RemoteShareConfig): FTPClient {
        val ftp = if (config.useTls) FTPSClient() else FTPClient()
        ftp.connectTimeout = 10_000
        ftp.defaultTimeout = 15_000
        ftp.connect(config.host.trim(), config.port)
        val user = if (config.anonymous || config.username.isBlank()) "anonymous" else config.username
        val pass = if (config.anonymous || config.username.isBlank()) "viaura@local" else config.password
        check(ftp.login(user, pass)) { "FTP login failed (${ftp.replyString.trim()})" }
        ftp.enterLocalPassiveMode()
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        return ftp
    }

    private fun listFtp(config: RemoteShareConfig, path: String): List<RemoteFileEntry> {
        val ftp = connectFtp(config)
        return try {
            val target = "/" + path.trim('/')
            val files = ftp.listFiles(target)
            files.mapNotNull { f ->
                val name = f.name ?: return@mapNotNull null
                if (name == "." || name == "..") return@mapNotNull null
                val full = if (target == "/") "/$name" else "$target/$name"
                RemoteFileEntry(
                    name = name,
                    fullPath = full,
                    isDirectory = f.isDirectory,
                    sizeBytes = if (f.isDirectory) 0L else f.size.coerceAtLeast(0L),
                    modifiedMs = f.timestamp?.timeInMillis ?: 0L
                )
            }
        } finally {
            runCatching { ftp.logout() }
            runCatching { ftp.disconnect() }
        }
    }

    private fun connectSftp(config: RemoteShareConfig): Pair<Session, ChannelSftp> {
        val jsch = JSch()
        val session = jsch.getSession(config.username.trim(), config.host.trim(), config.port)
        session.setPassword(config.password)
        val props = Properties().apply {
            put("StrictHostKeyChecking", "no")
            put("PreferredAuthentications", "password,keyboard-interactive,publickey")
        }
        session.setConfig(props)
        session.connect(12_000)
        val ch = session.openChannel("sftp") as ChannelSftp
        ch.connect(12_000)
        return session to ch
    }

    private fun listSftp(config: RemoteShareConfig, path: String): List<RemoteFileEntry> {
        val (session, ch) = connectSftp(config)
        return try {
            val target = "/" + path.trim('/')
            @Suppress("UNCHECKED_CAST")
            val entries = ch.ls(target) as java.util.Vector<ChannelSftp.LsEntry>
            entries.mapNotNull { entry ->
                val name = entry.filename
                if (name == "." || name == "..") return@mapNotNull null
                val attrs = entry.attrs
                val full = if (target == "/") "/$name" else "$target/$name"
                RemoteFileEntry(
                    name = name,
                    fullPath = full,
                    isDirectory = attrs.isDir,
                    sizeBytes = if (attrs.isDir) 0L else attrs.size,
                    modifiedMs = attrs.mTime * 1000L
                )
            }
        } finally {
            runCatching { ch.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    interface RemoteStreamHandle : Closeable {
        val contentLength: Long
        fun readAt(offset: Long, buffer: ByteArray, length: Int): Int
    }

    fun openStreamHandle(config: RemoteShareConfig, path: String, knownSize: Long): RemoteStreamHandle {
        return when (config.protocol) {
            ShareProtocol.SMB -> openSmbHandle(config, path)
            ShareProtocol.WEBDAV -> openWebDavHandle(config, path, knownSize)
            ShareProtocol.FTP -> openFtpHandle(config, path, knownSize)
            ShareProtocol.SFTP -> openSftpHandle(config, path, knownSize)
        }
    }

    private fun openSmbHandle(config: RemoteShareConfig, path: String): RemoteStreamHandle {
        val client = SMBClient(SmbConfig.builder().withTimeout(15, TimeUnit.SECONDS).build())
        val conn = client.connect(config.host.trim(), config.port)
        val session = conn.authenticate(smbAuth(config))
        val share = session.connectShare(config.shareName.trim().trim('/')) as DiskShare
        val smbRel = path.trim('/').replace('/', '\\')
        val file = share.openFile(
            smbRel,
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null
        )
        val totalSize = file.fileInformation.standardInformation.endOfFile
        return object : RemoteStreamHandle {
            override val contentLength: Long = totalSize
            override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
                return file.read(buffer, offset, 0, length)
            }
            override fun close() {
                runCatching { file.close() }
                runCatching { share.close() }
                runCatching { session.close() }
                runCatching { conn.close() }
                runCatching { client.close() }
            }
        }
    }

    private fun openWebDavHandle(config: RemoteShareConfig, path: String, knownSize: Long): RemoteStreamHandle {
        val url = buildWebDavUrl(config, path)
        val auth = webDavAuthHeader(config)
        val size = if (knownSize > 0L) knownSize else runCatching {
            val headReq = Request.Builder().url(url).head().apply { auth?.let { header("Authorization", it) } }.build()
            webDavClient.newCall(headReq).execute().use { it.header("Content-Length")?.toLongOrNull() ?: 0L }
        }.getOrDefault(0L)

        return object : RemoteStreamHandle {
            override val contentLength: Long = size
            override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
                val end = offset + length - 1
                val req = Request.Builder()
                    .url(url)
                    .get()
                    .header("Range", "bytes=$offset-$end")
                    .apply { auth?.let { header("Authorization", it) } }
                    .build()
                webDavClient.newCall(req).execute().use { resp ->
                    val stream = resp.body?.byteStream() ?: return -1
                    var total = 0
                    while (total < length) {
                        val n = stream.read(buffer, total, length - total)
                        if (n <= 0) break
                        total += n
                    }
                    return if (total == 0) -1 else total
                }
            }
            override fun close() {}
        }
    }

    private fun openFtpHandle(config: RemoteShareConfig, path: String, knownSize: Long): RemoteStreamHandle {
        val ftp = connectFtp(config)
        val target = "/" + path.trim('/')
        val size = if (knownSize > 0L) knownSize else runCatching {
            ftp.listFiles(target).firstOrNull()?.size ?: 0L
        }.getOrDefault(0L)
        var currentPos = -1L
        var currentStream: InputStream? = null

        return object : RemoteStreamHandle {
            override val contentLength: Long = size
            @Synchronized
            override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
                if (currentStream == null || currentPos != offset) {
                    runCatching { currentStream?.close() }
                    runCatching { if (currentStream != null) ftp.completePendingCommand() }
                    ftp.setRestartOffset(offset)
                    currentStream = ftp.retrieveFileStream(target) ?: return -1
                    currentPos = offset
                }
                val n = currentStream?.read(buffer, 0, length) ?: -1
                if (n > 0) currentPos += n
                return n
            }
            override fun close() {
                runCatching { currentStream?.close() }
                runCatching { ftp.logout() }
                runCatching { ftp.disconnect() }
            }
        }
    }

    private fun openSftpHandle(config: RemoteShareConfig, path: String, knownSize: Long): RemoteStreamHandle {
        val (session, ch) = connectSftp(config)
        val target = "/" + path.trim('/')
        val size = if (knownSize > 0L) knownSize else runCatching { ch.stat(target).size }.getOrDefault(0L)
        var currentPos = -1L
        var currentStream: InputStream? = null

        return object : RemoteStreamHandle {
            override val contentLength: Long = size
            @Synchronized
            override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
                if (currentStream == null || currentPos != offset) {
                    runCatching { currentStream?.close() }
                    currentStream = ch.get(target, null, offset)
                    currentPos = offset
                }
                val n = currentStream?.read(buffer, 0, length) ?: -1
                if (n > 0) currentPos += n
                return n
            }
            override fun close() {
                runCatching { currentStream?.close() }
                runCatching { ch.disconnect() }
                runCatching { session.disconnect() }
            }
        }
    }

    suspend fun discoverLanHosts(context: Context): List<DiscoveredLanHost> = withContext(Dispatchers.IO) {
        val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            ?: return@withContext emptyList()
        val found = java.util.Collections.synchronizedList(ArrayList<DiscoveredLanHost>())
        val listeners = ArrayList<NsdManager.DiscoveryListener>()
        val serviceTypes = listOf(
            "_smb._tcp." to ShareProtocol.SMB,
            "_sftp-ssh._tcp." to ShareProtocol.SFTP,
            "_ftp._tcp." to ShareProtocol.FTP,
            "_webdav._tcp." to ShareProtocol.WEBDAV
        )
        for ((svcType, proto) in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String?) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    runCatching {
                        nsd.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val host = info.host?.hostAddress ?: return
                                val item = DiscoveredLanHost(
                                    name = info.serviceName ?: host,
                                    host = host,
                                    port = info.port.takeIf { it > 0 } ?: proto.defaultPort,
                                    protocol = proto
                                )
                                if (found.none { it.host == item.host && it.protocol == item.protocol }) {
                                    found.add(item)
                                }
                            }
                        })
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo?) {}
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            }
            runCatching {
                nsd.discoverServices(svcType, NsdManager.PROTOCOL_DNS_SD, listener)
                listeners.add(listener)
            }
        }
        delay(2500L)
        listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } }
        found.toList()
    }
}
