package com.example.ai

import android.content.Context
import android.os.Build
import android.system.Os
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * State of the on-demand Antigravity CLI (`agy`) binary downloaded into `filesDir/antigravity/bin/agy`.
 * Feature: Settings > Advanced > AI Features > Antigravity.
 * Entry point: `settings/ai/AntigravitySettingsCard.kt`.
 * Documented in: `brain/categories/settings.md`.
 */
sealed class AntigravityCliState {
    data object NotInstalled : AntigravityCliState()
    data object UnsupportedAbi : AntigravityCliState()
    data object Checking : AntigravityCliState()
    data class Downloading(
        val version: String,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AntigravityCliState()
    data object Verifying : AntigravityCliState()
    data object Installing : AntigravityCliState()
    data class Installed(
        val version: String,
        val sizeBytes: Long,
        val latestVersion: String? = null
    ) : AntigravityCliState()
    data class Error(val message: String) : AntigravityCliState()
}

/**
 * On-demand downloader, SHA-512 verifier, pure-Java `.tar.gz` extractor, and lifecycle manager
 * for the official Android `arm64-v8a` Antigravity CLI (`agy`) binary.
 * Never bundles `agy` inside the APK; installs strictly under `filesDir/antigravity/bin/agy`.
 */
object AntigravityCliManager {
    private const val MANIFEST_URL =
        "https://antigravity-cli-auto-updater-974169037036.us-central1.run.app/manifests/android_arm64.json"
    private const val BINARY_NAME = "agy"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow<AntigravityCliState>(AntigravityCliState.NotInstalled)
    val state: StateFlow<AntigravityCliState> = _state.asStateFlow()

    @Volatile private var activeJob: Job? = null
    @Volatile private var activeCall: okhttp3.Call? = null

    data class ManifestInfo(
        val version: String,
        val url: String,
        val sha512: String,
        val sizeBytes: Long
    )

    fun isArm64Supported(): Boolean =
        Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }

    fun baseDir(context: Context): File = File(context.filesDir, "antigravity").apply { mkdirs() }
    fun binDir(context: Context): File = File(baseDir(context), "bin").apply { mkdirs() }
    fun binaryFile(context: Context): File = File(binDir(context), BINARY_NAME)
    fun homeDir(context: Context): File = File(baseDir(context), "home").apply { mkdirs() }
    fun workspaceDir(context: Context): File = File(baseDir(context), "workspace").apply { mkdirs() }
    fun etcDir(context: Context): File = File(baseDir(context), "etc").apply { mkdirs() }
    fun tmpDir(context: Context): File = File(baseDir(context), "tmp").apply { mkdirs() }
    fun versionFile(context: Context): File = File(baseDir(context), "version.txt")

    fun isInstalled(context: Context): Boolean {
        if (!isArm64Supported()) return false
        val bin = binaryFile(context)
        return bin.isFile && bin.length() > 1_000_000L
    }

    fun installedVersion(context: Context): String {
        val vf = versionFile(context)
        return if (vf.isFile) runCatching { vf.readText().trim() }.getOrDefault("") else ""
    }

    fun refreshState(context: Context): AntigravityCliState {
        if (!isArm64Supported()) {
            val s = AntigravityCliState.UnsupportedAbi
            _state.value = s
            return s
        }
        val cur = _state.value
        if (cur is AntigravityCliState.Checking ||
            cur is AntigravityCliState.Downloading ||
            cur is AntigravityCliState.Verifying ||
            cur is AntigravityCliState.Installing
        ) {
            return cur
        }
        val next = if (isInstalled(context)) {
            val v = installedVersion(context).ifBlank {
                AiFeaturesSettingsStore.load(context).antigravityCliVersion.ifBlank { "installed" }
            }
            val latest = (cur as? AntigravityCliState.Installed)?.latestVersion
            AntigravityCliState.Installed(v, binaryFile(context).length(), latest)
        } else {
            AntigravityCliState.NotInstalled
        }
        _state.value = next
        return next
    }

    fun checkUpdate(context: Context) {
        val app = context.applicationContext
        if (!isArm64Supported()) {
            _state.value = AntigravityCliState.UnsupportedAbi
            return
        }
        if (activeJob?.isActive == true) return
        activeJob = scope.launch {
            val prevInstalled = isInstalled(app)
            val prevVer = installedVersion(app).ifBlank { "installed" }
            val prevSize = if (prevInstalled) binaryFile(app).length() else 0L
            _state.value = AntigravityCliState.Checking
            try {
                val manifest = fetchManifest()
                if (prevInstalled) {
                    _state.value = AntigravityCliState.Installed(
                        version = prevVer,
                        sizeBytes = prevSize,
                        latestVersion = manifest.version
                    )
                } else {
                    _state.value = AntigravityCliState.NotInstalled
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (prevInstalled) {
                    _state.value = AntigravityCliState.Installed(prevVer, prevSize, null)
                } else {
                    _state.value = AntigravityCliState.Error(
                        "Update check failed: ${e.message ?: "network error"}"
                    )
                }
            }
        }
    }

    fun installOrUpdate(context: Context) {
        val app = context.applicationContext
        if (!isArm64Supported()) {
            _state.value = AntigravityCliState.UnsupportedAbi
            return
        }
        if (activeJob?.isActive == true) return
        activeJob = scope.launch {
            val archiveFile = File(tmpDir(app), "agy-download.tar.gz")
            val tempBin = File(binDir(app), "$BINARY_NAME.tmp")
            try {
                AntigravityForegroundService.acquire(app, "Downloading Antigravity CLI...")
                _state.value = AntigravityCliState.Checking
                val manifest = fetchManifest()

                archiveFile.parentFile?.mkdirs()
                archiveFile.delete()
                downloadArchive(manifest, archiveFile)

                _state.value = AntigravityCliState.Verifying
                val actualSha512 = computeSha512Hex(archiveFile)
                if (manifest.sha512.isNotBlank() && !actualSha512.equals(manifest.sha512, ignoreCase = true)) {
                    throw IOException(
                        "SHA-512 checksum mismatch (expected ${manifest.sha512.take(12)}…, got ${actualSha512.take(12)}…)"
                    )
                }

                _state.value = AntigravityCliState.Installing
                AntigravityHubClient.stopHub(app)
                tempBin.delete()
                val extracted = extractBinaryFromTarGz(archiveFile, tempBin)
                if (!extracted || tempBin.length() < 1_000_000L) {
                    throw IOException("Archive did not contain a valid agy/antigravity binary")
                }

                val target = binaryFile(app)
                target.parentFile?.mkdirs()
                if (target.exists()) target.delete()
                if (!tempBin.renameTo(target)) {
                    tempBin.copyTo(target, overwrite = true)
                    tempBin.delete()
                }
                setExecutable(target)

                versionFile(app).writeText(manifest.version)
                val cur = AiFeaturesSettingsStore.load(app)
                AiFeaturesSettingsStore.save(
                    app,
                    cur.copy(antigravityCliVersion = manifest.version)
                )
                _state.value = AntigravityCliState.Installed(
                    version = manifest.version,
                    sizeBytes = target.length(),
                    latestVersion = manifest.version
                )
            } catch (ce: CancellationException) {
                archiveFile.delete()
                tempBin.delete()
                refreshState(app)
                throw ce
            } catch (e: Exception) {
                archiveFile.delete()
                tempBin.delete()
                _state.value = AntigravityCliState.Error(e.message ?: "Installation failed")
            } finally {
                archiveFile.delete()
                tempBin.delete()
                AntigravityForegroundService.release(app)
            }
        }
    }

    fun cancel(context: Context) {
        activeCall?.cancel()
        activeCall = null
        activeJob?.cancel()
        activeJob = null
        refreshState(context.applicationContext)
    }

    suspend fun uninstall(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        cancel(app)
        AntigravityHubClient.stopHub(app)
        AntigravityForegroundService.forceStop(app)
        runCatching { binaryFile(app).delete() }
        runCatching { versionFile(app).delete() }
        runCatching { homeDir(app).deleteRecursively() }
        runCatching { workspaceDir(app).deleteRecursively() }
        runCatching { tmpDir(app).deleteRecursively() }
        AiFeaturesSettingsStore.clearAntigravityAuth(app, clearVersion = true)
        _state.value = if (isArm64Supported()) AntigravityCliState.NotInstalled else AntigravityCliState.UnsupportedAbi
    }

    private fun fetchManifest(): ManifestInfo {
        val req = Request.Builder()
            .url(MANIFEST_URL)
            .addHeader("Accept", "application/json")
            .get()
            .build()
        val call = http.newCall(req)
        activeCall = call
        try {
            call.execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("Manifest HTTP ${resp.code}: ${resp.message}")
                }
                val root = JSONObject(body)
                val version = root.optString("version").ifBlank {
                    root.optString("tag").ifBlank { root.optString("release") }
                }.trim()
                val url = root.optString("url").ifBlank {
                    root.optString("downloadUrl").ifBlank {
                        root.optString("download_url").ifBlank {
                            root.optString("tarballUrl")
                        }
                    }
                }.trim()
                val sha512 = root.optString("sha512").ifBlank {
                    root.optString("sha512sum").ifBlank {
                        root.optString("checksum").ifBlank {
                            root.optJSONObject("hashes")?.optString("sha512").orEmpty()
                        }
                    }
                }.trim().removePrefix("sha512:").removePrefix("sha512-")
                val size = root.optLong("size", root.optLong("sizeBytes", 0L))
                if (url.isBlank()) throw IOException("Manifest missing download URL")
                return ManifestInfo(
                    version = version.ifBlank { "latest" },
                    url = url,
                    sha512 = sha512,
                    sizeBytes = size
                )
            }
        } finally {
            activeCall = null
        }
    }

    private fun downloadArchive(manifest: ManifestInfo, dest: File) {
        val req = Request.Builder().url(manifest.url).get().build()
        val call = http.newCall(req)
        activeCall = call
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("Download HTTP ${resp.code}: ${resp.message}")
                }
                val body = resp.body ?: throw IOException("Empty download response")
                val total = if (body.contentLength() > 0L) body.contentLength() else manifest.sizeBytes
                var downloaded = 0L
                var lastReportMs = 0L
                _state.value = AntigravityCliState.Downloading(manifest.version, 0L, total)
                body.byteStream().use { input ->
                    FileOutputStream(dest).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            if (read == 0) continue
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 100L || (total > 0 && downloaded >= total)) {
                                lastReportMs = now
                                _state.value = AntigravityCliState.Downloading(manifest.version, downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }
            }
        } finally {
            activeCall = null
        }
    }

    private fun computeSha512Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-512")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Pure-Java `.tar.gz` extractor that pulls out only the `agy` or `antigravity` executable entry. */
    private fun extractBinaryFromTarGz(archive: File, dest: File): Boolean {
        val header = ByteArray(512)
        val buf = ByteArray(64 * 1024)
        var pendingLongName: String? = null
        GZIPInputStream(BufferedInputStream(FileInputStream(archive), 64 * 1024)).use { tar ->
            while (readFully(tar, header, 512) == 512) {
                if (header.all { it == 0.toByte() }) break
                val rawName = readTarString(header, 0, 100)
                val prefix = readTarString(header, 345, 155)
                val size = parseTarOctal(header, 124, 12)
                val typeFlag = header[156].toInt().toChar()
                val fullName = pendingLongName ?: if (prefix.isNotBlank()) "$prefix/$rawName" else rawName
                pendingLongName = null

                if (typeFlag == 'L') {
                    val longBytes = ByteArray(size.toInt().coerceAtLeast(0))
                    readFully(tar, longBytes, longBytes.size)
                    skipTarPadding(tar, size)
                    pendingLongName = String(longBytes, Charsets.UTF_8).trimEnd('\u0000', '\n', '\r')
                    continue
                }

                val baseName = fullName.substringAfterLast('/')
                val isRegular = typeFlag == '0' || typeFlag == '\u0000'
                val isTarget = isRegular && (baseName == "agy" || baseName == "antigravity")

                if (isTarget && size > 0L) {
                    var remaining = size
                    FileOutputStream(dest).use { out ->
                        while (remaining > 0L) {
                            val chunk = minOf(buf.size.toLong(), remaining).toInt()
                            val n = tar.read(buf, 0, chunk)
                            if (n <= 0) throw IOException("Unexpected EOF while extracting $baseName")
                            out.write(buf, 0, n)
                            remaining -= n
                        }
                        out.flush()
                    }
                    skipTarPadding(tar, size)
                    return true
                } else {
                    skipBytesExact(tar, size)
                    skipTarPadding(tar, size)
                }
            }
        }
        return false
    }

    private fun readFully(input: InputStream, dest: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val n = input.read(dest, total, length - total)
            if (n < 0) return if (total == 0) -1 else total
            total += n
        }
        return total
    }

    private fun skipBytesExact(input: InputStream, count: Long) {
        var remaining = count
        val scratch = ByteArray(8192)
        while (remaining > 0L) {
            val n = input.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
            if (n <= 0) return
            remaining -= n
        }
    }

    private fun skipTarPadding(input: InputStream, size: Long) {
        val rem = (size % 512L)
        if (rem != 0L) skipBytesExact(input, 512L - rem)
    }

    private fun readTarString(header: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = (offset + length).coerceAtMost(header.size)
        while (end < limit && header[end] != 0.toByte()) end++
        return String(header, offset, end - offset, Charsets.UTF_8).trim()
    }

    private fun parseTarOctal(header: ByteArray, offset: Int, length: Int): Long {
        if ((header[offset].toInt() and 0x80) != 0) {
            var value = 0L
            for (i in 1 until length) {
                value = (value shl 8) or (header[offset + i].toLong() and 0xFFL)
            }
            return value
        }
        val str = readTarString(header, offset, length)
        if (str.isBlank()) return 0L
        return str.toLongOrNull(8) ?: 0L
    }

    internal fun setExecutable(file: File) {
        runCatching { Os.chmod(file.absolutePath, 493 /* 0755 */) }
            .onFailure { file.setExecutable(true, false) }
    }
}
