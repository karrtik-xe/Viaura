package com.example.ai

import android.content.Context
import android.os.Build
import android.system.Os
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

sealed class AntigravityCliState {
    data object NotInstalled : AntigravityCliState()
    data object UnsupportedAbi : AntigravityCliState()
    data object Checking : AntigravityCliState()
    data class Downloading(val version: String, val downloadedBytes: Long, val totalBytes: Long) : AntigravityCliState()
    data object Verifying : AntigravityCliState()
    data object Installing : AntigravityCliState()
    data class Installed(val version: String, val sizeBytes: Long, val latestVersion: String?) : AntigravityCliState()
    data class Error(val message: String) : AntigravityCliState()
}

/** Downloads the standalone `agy` binary on demand (never bundled in the APK). */
object AntigravityCliManager {
    private const val MANIFEST =
        "https://antigravity-cli-auto-updater-974169037036.us-central1.run.app/manifests/android_arm64.json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val _state = MutableStateFlow<AntigravityCliState>(AntigravityCliState.NotInstalled)
    val state = _state.asStateFlow()
    private var job: Job? = null

    private data class Manifest(val version: String, val url: String, val sha512: String)

    fun root(context: Context) = File(context.filesDir, "antigravity")
    fun binary(context: Context) = File(root(context), "agy")
    private fun versionFile(context: Context) = File(root(context), "version.txt")
    fun isSupported() = Build.SUPPORTED_ABIS.contains("arm64-v8a")
    fun isInstalled(context: Context) = binary(context).isFile && versionFile(context).isFile

    fun refresh(context: Context) {
        if (job?.isActive == true) return
        _state.value = when {
            !isSupported() -> AntigravityCliState.UnsupportedAbi
            isInstalled(context) -> installed(context, (_state.value as? AntigravityCliState.Installed)?.latestVersion)
            else -> AntigravityCliState.NotInstalled
        }
    }

    private fun installed(context: Context, latest: String?) = AntigravityCliState.Installed(
        versionFile(context).readText().trim(), binary(context).length(), latest
    )

    private fun fetchManifest(): Manifest {
        client.newCall(Request.Builder().url(MANIFEST).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Manifest HTTP ${r.code}")
            val j = JSONObject(r.body?.string().orEmpty())
            return Manifest(j.getString("version"), j.getString("url"), j.getString("sha512"))
        }
    }

    fun checkUpdate(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        job = scope.launch {
            _state.value = AntigravityCliState.Checking
            _state.value = try {
                installed(app, fetchManifest().version)
            } catch (e: Exception) {
                AntigravityCliState.Error("Update check failed: ${e.message}")
            }
        }
    }

    /** Also used for Update. The old binary stays in place until the new one is verified. */
    fun install(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        if (!isSupported()) { _state.value = AntigravityCliState.UnsupportedAbi; return }
        job = scope.launch {
            val archive = File(app.cacheDir, "agy_download.tar.gz")
            val staged = File(root(app), "agy.tmp")
            try {
                _state.value = AntigravityCliState.Checking
                val m = fetchManifest()
                root(app).mkdirs()
                download(m, archive)
                _state.value = AntigravityCliState.Verifying
                if (!sha512(archive).equals(m.sha512, ignoreCase = true)) throw IOException("SHA-512 checksum mismatch")
                _state.value = AntigravityCliState.Installing
                extractBinary(archive, staged)
                ensureActive()
                AntigravityHubClient.stopHub()
                Os.chmod(staged.absolutePath, 493) // 0755
                if (!staged.renameTo(binary(app))) throw IOException("Could not move the binary into place")
                versionFile(app).writeText(m.version)
                AiFeaturesSettingsStore.saveAntigravityCliVersion(app, m.version)
                _state.value = installed(app, m.version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = AntigravityCliState.Error(e.message ?: "Install failed")
            } finally {
                archive.delete()
                staged.delete()
            }
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        val running = job ?: return
        scope.launch { running.cancelAndJoin(); refresh(app) }
    }

    fun remove(context: Context) {
        val app = context.applicationContext
        job?.cancel()
        job = scope.launch {
            AntigravityHubClient.reset(app)
            root(app).deleteRecursively() // binary, version, home, workspace
            AiFeaturesSettingsStore.clearAntigravity(app)
            _state.value = AntigravityCliState.NotInstalled
        }
    }

    private suspend fun download(m: Manifest, out: File) {
        client.newCall(Request.Builder().url(m.url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Download HTTP ${r.code}")
            val body = r.body ?: throw IOException("Empty download")
            val total = body.contentLength()
            var done = 0L
            var lastEmit = 0L
            out.outputStream().use { sink ->
                val input = body.byteStream()
                val buf = ByteArray(128 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    sink.write(buf, 0, n)
                    done += n
                    if (done - lastEmit > 256 * 1024 || done == total) {
                        lastEmit = done
                        _state.value = AntigravityCliState.Downloading(m.version, done, total)
                    }
                }
            }
        }
    }

    private fun sha512(file: File): String {
        val d = MessageDigest.getInstance("SHA-512")
        file.inputStream().use { i ->
            val b = ByteArray(1 shl 20)
            while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) }
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    /** Minimal tar reader (ustar + GNU long names): writes only the agy/antigravity file. */
    private fun extractBinary(archive: File, dest: File) {
        GZIPInputStream(archive.inputStream().buffered(), 1 shl 16).use { gz ->
            val header = ByteArray(512)
            var longName: String? = null
            while (readFully(gz, header, 512)) {
                if (header.all { it == 0.toByte() }) break
                fun field(off: Int, len: Int): String {
                    var end = off
                    while (end < off + len && header[end] != 0.toByte()) end++
                    return String(header, off, end - off, Charsets.UTF_8)
                }
                val size = field(124, 12).trim().ifBlank { "0" }.toLong(8)
                val type = header[156].toInt().toChar()
                val padding = (512 - size % 512) % 512
                if (type == 'L') {
                    val data = ByteArray(size.toInt())
                    if (!readFully(gz, data, data.size)) break
                    longName = String(data).trimEnd('\u0000')
                    skip(gz, padding)
                    continue
                }
                val prefix = field(345, 155)
                val name = longName ?: if (prefix.isBlank()) field(0, 100) else "$prefix/${field(0, 100)}"
                longName = null
                val base = name.trimEnd('/').substringAfterLast('/')
                if ((type == '0' || type == '\u0000') && (base == "agy" || base == "antigravity")) {
                    dest.outputStream().use { out ->
                        var left = size
                        val buf = ByteArray(1 shl 16)
                        while (left > 0) {
                            val n = gz.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                            if (n < 0) throw IOException("Truncated archive")
                            out.write(buf, 0, n)
                            left -= n
                        }
                    }
                    return
                }
                skip(gz, size + padding)
            }
        }
        throw IOException("agy binary not found in archive")
    }

    private fun readFully(input: InputStream, buf: ByteArray, len: Int): Boolean {
        var off = 0
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n < 0) return false
            off += n
        }
        return true
    }

    private fun skip(input: InputStream, count: Long) {
        var left = count
        val buf = ByteArray(8192)
        while (left > 0) {
            val n = input.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
            if (n < 0) return
            left -= n
        }
    }
}
