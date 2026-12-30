package com.example.ai

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.URI
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Auth & hub state exposed to Settings > Advanced > AI Features > Antigravity.
 */
data class AntigravityAuthState(
    val isSigningIn: Boolean = false,
    val isSignedIn: Boolean = false,
    val userName: String = "",
    val userEmail: String = "",
    val userTier: String = "",
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val signInUrl: String? = null,
    val isHubRunning: Boolean = false,
    val models: List<AiModelInfo> = emptyList(),
    val isLoadingModels: Boolean = false
)

/**
 * Supervises an isolated `agy --hub --hub-port=1561` subprocess behind [AntigravityLoopbackProxy]
 * and speaks Connect-JSON RPC (`/exa.language_server_pb.LanguageServerService/<Method>`) directly
 * via OkHttp — no Go bridge required.
 *
 * Feature: Settings > Advanced > AI Features > Antigravity.
 * Entry point: `settings/ai/AntigravitySettingsCard.kt` & `ai/AiSubtitleTranslator.kt`.
 * Documented in: `brain/categories/settings.md`.
 */
object AntigravityHubClient {
    const val HUB_PORT = 1561
    private const val HUB_HOST = "127.0.0.1"
    private const val HUB_BASE = "http://$HUB_HOST:$HUB_PORT"
    private const val RPC_PREFIX = "$HUB_BASE/exa.language_server_pb.LanguageServerService"
    private const val OPEN_URL_MARKER = "VIAURA_OPEN_URL="
    private const val MAX_LOG_LINES = 80
    internal const val MAX_MODEL_CANDIDATES = 4
    private const val RETURN_NOTIFICATION_ID = 15611

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val PREWARM_HOSTS = listOf(
        "oauth2.googleapis.com",
        "www.googleapis.com",
        "cloudcode-pa.googleapis.com",
        "daily-cloudcode-pa.googleapis.com",
        "accounts.google.com"
    )

    private val TOKEN_REDACT_REGEX = Regex(
        """(ya29\.[A-Za-z0-9._\-]+|(?i)(access_token|refresh_token|id_token|authorization|bearer)["']?\s*[:=]\s*["']?[A-Za-z0-9._\-+/=]+)""",
        RegexOption.IGNORE_CASE
    )
    private val URL_EXTRACT_REGEX = Regex("""https://accounts\.google\.com/\S+""")

    internal val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal val rpcHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    internal val pollHttp = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val loginHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val callbackHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val hubLock = Any()
    @Volatile private var hubProcess: Process? = null
    @Volatile private var proxy: AntigravityLoopbackProxy? = null
    @Volatile private var lastAppContext: Context? = null
    @Volatile private var activeActivityRef: java.lang.ref.WeakReference<android.app.Activity>? = null
    @Volatile private var signInJob: Job? = null
    @Volatile internal var modelsLoadedOnce: Boolean = false
    @Volatile private var chromeOpenedDuringSignIn: Boolean = false
    @Volatile private var lastSignInUrl: String? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun openUrlFile(app: Context): File = File(AntigravityCliManager.tmpDir(app), "open_url.txt")

    private fun findActivity(context: Context): android.app.Activity? {
        var c: Context? = context
        while (c is android.content.ContextWrapper) {
            if (c is android.app.Activity) return c
            c = c.baseContext
        }
        return null
    }

    private val recentStdoutLines = ArrayDeque<String>(MAX_LOG_LINES)
    private val _diagnosticLogs = MutableStateFlow<List<String>>(emptyList())
    val diagnosticLogs: StateFlow<List<String>> = _diagnosticLogs.asStateFlow()

    internal val mutableAuthState = MutableStateFlow(AntigravityAuthState())
    val authState: StateFlow<AntigravityAuthState> = mutableAuthState.asStateFlow()

    // ---------------- Diagnostics & Redaction ----------------

    internal fun sanitize(line: String): String {
        val trimmed = line.replace(TOKEN_REDACT_REGEX, "[REDACTED]").trim()
        return if (trimmed.length > 360) trimmed.take(360) + "…" else trimmed
    }

    internal fun logDiag(message: String) {
        val clean = sanitize(message)
        if (clean.isBlank()) return
        synchronized(recentStdoutLines) {
            if (recentStdoutLines.size >= MAX_LOG_LINES) recentStdoutLines.removeFirst()
            recentStdoutLines.addLast(clean)
            _diagnosticLogs.value = recentStdoutLines.toList()
        }
    }

    fun clearLogs() {
        synchronized(recentStdoutLines) {
            recentStdoutLines.clear()
            _diagnosticLogs.value = emptyList()
        }
    }

    // ---------------- State Hydration ----------------

    fun hydrateFromPrefs(context: Context) {
        val app = context.applicationContext
        lastAppContext = app
        val s = AiFeaturesSettingsStore.load(app)
        val cachedModels = parseModelsJson(s.antigravityModelsJson)
        val signedIn = s.antigravitySignedIn || s.antigravityUserEmail.isNotBlank() || s.antigravityUserName.isNotBlank()
        mutableAuthState.value = mutableAuthState.value.copy(
            isSignedIn = signedIn,
            userName = s.antigravityUserName,
            userEmail = s.antigravityUserEmail,
            userTier = s.antigravityUserTier,
            isHubRunning = isHubHealthy() && (proxy?.isRunning == true),
            models = if (cachedModels.isNotEmpty()) cachedModels else mutableAuthState.value.models
        )
    }

    private fun persistAuth(
        context: Context,
        signedIn: Boolean,
        name: String = "",
        email: String = "",
        tier: String = ""
    ) {
        val cur = AiFeaturesSettingsStore.load(context)
        AiFeaturesSettingsStore.save(
            context,
            cur.copy(
                antigravitySignedIn = signedIn,
                antigravityUserName = name.ifBlank { if (signedIn) cur.antigravityUserName else "" },
                antigravityUserEmail = email.ifBlank { if (signedIn) cur.antigravityUserEmail else "" },
                antigravityUserTier = tier.ifBlank { if (signedIn) cur.antigravityUserTier else "" }
            )
        )
    }

    // ---------------- Hub & Proxy Lifecycle ----------------

    private fun isHubHealthy(): Boolean {
        return try {
            val req = Request.Builder()
                .url("$RPC_PREFIX/GetAuthStatus")
                .post("{}".toRequestBody(JSON_MEDIA))
                .build()
            pollHttp.newCall(req).execute().use { resp ->
                resp.isSuccessful || resp.code in 400..499
            }
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun ensureHubRunning(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        lastAppContext = app
        if (!AntigravityCliManager.isArm64Supported()) {
            return@withContext Result.failure(IllegalStateException("Antigravity CLI requires an arm64-v8a device"))
        }
        val bin = AntigravityCliManager.binaryFile(app)
        if (!AntigravityCliManager.isInstalled(app)) {
            return@withContext Result.failure(IllegalStateException("Antigravity CLI is not installed"))
        }

        synchronized(hubLock) {
            // Never reuse a hub on port 1561 unless OUR loopback proxy is actively running!
            if (hubProcess?.isAlive == true && proxy?.isRunning == true && isHubHealthy()) {
                mutableAuthState.value = mutableAuthState.value.copy(isHubRunning = true)
                return@withContext Result.success(Unit)
            }
            stopHubLocked()

            try {
                val p = AntigravityLoopbackProxy(app) { msg -> logDiag(msg) }
                p.start()
                proxy = p

                val home = AntigravityCliManager.homeDir(app)
                val workspace = AntigravityCliManager.workspaceDir(app)
                val etc = AntigravityCliManager.etcDir(app)
                val tmp = AntigravityCliManager.tmpDir(app)
                val binDir = AntigravityCliManager.binDir(app)
                home.mkdirs(); workspace.mkdirs(); etc.mkdirs(); tmp.mkdirs(); binDir.mkdirs()

                val shimFile = installBrowserShims(app, binDir)
                writeHostsAndResolv(app, etc)
                val caFile = ensureCaBundle(app, etc)
                val caDir = resolveCaDir()

                val cmd = listOf(
                    bin.absolutePath,
                    "--hub",
                    "--hub-port=$HUB_PORT",
                    "--app_data_dir=antigravity-cli",
                    "--add-dir=${workspace.absolutePath}"
                )
                val pb = ProcessBuilder(cmd)
                pb.directory(workspace)
                pb.redirectErrorStream(true)
                val env = pb.environment()
                env["HOME"] = home.absolutePath
                env["USERPROFILE"] = home.absolutePath
                env["PREFIX"] = AntigravityCliManager.baseDir(app).absolutePath
                env["TMPDIR"] = tmp.absolutePath
                env["PATH"] = "${binDir.absolutePath}:/system/bin:/system/xbin"
                env["LANG"] = "en_US.UTF-8"
                env["LC_ALL"] = "en_US.UTF-8"
                env["TERM"] = "dumb"
                env["TZ"] = TimeZone.getDefault().id
                env["AGY_ENABLE_HUB"] = "1"
                env["ANTIGRAVITY_VSCODE_HOST"] = "1"
                env["ANTIGRAVITY_AUTH_SUCCESS_APP"] = "vscode"
                env["CI"] = "1"
                env["BROWSER"] = shimFile.absolutePath
                env["DEBIAN_FRONTEND"] = "noninteractive"
                env["AGY_NO_UPDATE_PROMPT"] = "1"
                env["AGY_CLI_DISABLE_AUTO_UPDATE"] = "1"
                env["HTTP_PROXY"] = p.proxyUrl()
                env["HTTPS_PROXY"] = p.proxyUrl()
                env["http_proxy"] = p.proxyUrl()
                env["https_proxy"] = p.proxyUrl()
                env["NO_PROXY"] = "127.0.0.1,localhost"
                env["no_proxy"] = "127.0.0.1,localhost"
                env["GODEBUG"] = "netdns=cgo"
                if (caFile != null) env["SSL_CERT_FILE"] = caFile.absolutePath
                if (caDir != null) env["SSL_CERT_DIR"] = caDir

                logDiag("Starting agy --hub on port $HUB_PORT (proxy ${p.proxyUrl()})")
                val proc = pb.start()
                hubProcess = proc
                startStdoutReader(app, proc)
            } catch (e: Exception) {
                stopHubLocked()
                return@withContext Result.failure(
                    IllegalStateException("Failed to start agy hub: ${e.message ?: e.javaClass.simpleName}", e)
                )
            }
        }

        // Wait up to 15s for the hub RPC endpoint to answer
        val deadline = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < deadline) {
            if (hubProcess?.isAlive != true) {
                val hint = latestCliLogHint(app) ?: recentStdoutLines.lastOrNull().orEmpty()
                stopHub(app)
                return@withContext Result.failure(
                    IllegalStateException("Antigravity hub exited unexpectedly${if (hint.isNotBlank()) ": $hint" else ""}")
                )
            }
            if (isHubHealthy()) {
                mutableAuthState.value = mutableAuthState.value.copy(isHubRunning = true)
                logDiag("Hub ready on $HUB_HOST:$HUB_PORT")
                return@withContext Result.success(Unit)
            }
            delay(250L)
        }
        stopHub(app)
        Result.failure(IllegalStateException("Timed out waiting for Antigravity hub on port $HUB_PORT"))
    }

    fun stopHub(context: Context? = null) {
        synchronized(hubLock) {
            stopHubLocked()
        }
        mutableAuthState.value = mutableAuthState.value.copy(isHubRunning = false)
    }

    private fun stopHubLocked() {
        runCatching { hubProcess?.destroy() }
        runCatching {
            val p = hubProcess
            if (p != null && p.isAlive) {
                p.waitFor(400L, TimeUnit.MILLISECONDS)
                if (p.isAlive) p.destroyForcibly()
            }
        }
        hubProcess = null
        runCatching { proxy?.stop() }
        proxy = null
    }

    private fun startStdoutReader(app: Context, proc: Process) {
        Thread({
            try {
                BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.contains(OPEN_URL_MARKER)) {
                            val url = line.substringAfter(OPEN_URL_MARKER).trim()
                            handleAuthUrlFromHub(app, url)
                        } else {
                            logDiag("hub: $line")
                            URL_EXTRACT_REGEX.find(line)?.value?.let { url ->
                                if (mutableAuthState.value.isSigningIn) {
                                    handleAuthUrlFromHub(app, url.trimEnd('"', '\'', ')', ','))
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {}
        }, "antigravity-hub-stdout").apply {
            isDaemon = true
            start()
        }
    }

    private fun handleAuthUrlFromHub(app: Context, rawUrl: String) {
        val url = rawUrl
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .trim()
            .trimEnd('"', '\'', ')', ',', ';')
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        if (url == lastSignInUrl && chromeOpenedDuringSignIn) return
        lastSignInUrl = url
        mutableAuthState.value = mutableAuthState.value.copy(
            signInUrl = url,
            statusMessage = "Opening Chrome for sign-in…"
        )
        logDiag("Auth URL detected — opening Chrome")
        val launchCtx = activeActivityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: app
        mainHandler.post {
            val ok = openInChrome(launchCtx, url)
            if (ok) {
                chromeOpenedDuringSignIn = true
                mutableAuthState.value = mutableAuthState.value.copy(
                    statusMessage = "Waiting for Chrome sign-in…"
                )
            } else {
                logDiag("Could not auto-launch Chrome; tap Open Browser")
                mutableAuthState.value = mutableAuthState.value.copy(
                    statusMessage = "Tap 'Open Browser' below to finish sign-in"
                )
            }
        }
    }

    /** Public helper for the foreground "Open Browser" button when auto-launch is blocked by OEM. */
    fun openSignInUrlInBrowser(context: Context): Boolean {
        val url = mutableAuthState.value.signInUrl ?: lastSignInUrl ?: return false
        val launchCtx = findActivity(context)?.takeUnless { it.isFinishing || it.isDestroyed } ?: context
        val ok = openInChrome(launchCtx, url)
        if (ok) {
            chromeOpenedDuringSignIn = true
            mutableAuthState.value = mutableAuthState.value.copy(statusMessage = "Waiting for Chrome sign-in…")
        }
        return ok
    }

    private fun openInChrome(context: Context, url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val needsNewTask = context !is android.app.Activity
        val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.android.chrome")
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chromeIntent)
            true
        }.getOrElse {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(fallback)
                true
            }.getOrElse { e ->
                logDiag("openInChrome failed: ${e.message ?: e.javaClass.simpleName}")
                false
            }
        }
    }

    private fun installBrowserShims(app: Context, binDir: File): File {
        // Write URL directly to a watched file AND echo to stdout + stderr so Go exec.Command
        // redirecting/swallowing child stdout can NEVER prevent Viaura from seeing the OAuth URL.
        val urlFile = openUrlFile(app).absolutePath
        val shimScript = buildString {
            append("#!/system/bin/sh\n")
            append("for a in \"\$@\"; do\n")
            append("  case \"\$a\" in\n")
            append("    http://*|https://*)\n")
            append("      printf '%s\\n' \"\$a\" > \"").append(urlFile).append("\"\n")
            append("      echo \"").append(OPEN_URL_MARKER).append("\$a\"\n")
            append("      echo \"").append(OPEN_URL_MARKER).append("\$a\" >&2\n")
            append("      exit 0\n")
            append("      ;;\n")
            append("  esac\n")
            append("done\n")
            append("exit 0\n")
        }
        val names = listOf("xdg-open", "termux-open-url", "termux-open", "open", "viaura-open-url", "am")
        var primary = File(binDir, "xdg-open")
        names.forEach { name ->
            val f = File(binDir, name)
            runCatching {
                f.writeText(shimScript, Charsets.UTF_8)
                AntigravityCliManager.setExecutable(f)
            }
            if (name == "xdg-open") primary = f
        }
        return primary
    }

    private fun checkWatchedAuthUrl(app: Context) {
        if (chromeOpenedDuringSignIn && !mutableAuthState.value.signInUrl.isNullOrBlank()) return
        // 1. File written by browser shim (immune to Go swallowing stdout/stderr)
        val urlFile = openUrlFile(app)
        if (urlFile.isFile && urlFile.length() > 8L) {
            val fromFile = runCatching { urlFile.readText(Charsets.UTF_8).lineSequence().firstOrNull { it.startsWith("http") }?.trim() }.getOrNull()
            if (!fromFile.isNullOrBlank()) {
                handleAuthUrlFromHub(app, fromFile)
                return
            }
        }
        // 2. Fallback scan of newest cli-*.log for an OAuth URL
        val fromLog = runCatching {
            val logDir = File(AntigravityCliManager.homeDir(app), ".gemini/antigravity-cli/log")
            val newest = logDir.listFiles { f -> f.isFile && f.name.startsWith("cli-") && f.name.endsWith(".log") }
                ?.maxByOrNull { it.lastModified() } ?: return@runCatching null
            newest.readLines(Charsets.UTF_8).takeLast(80).asReversed()
                .firstNotNullOfOrNull { line -> URL_EXTRACT_REGEX.find(line)?.value }
        }.getOrNull()
        if (!fromLog.isNullOrBlank()) {
            handleAuthUrlFromHub(app, fromLog)
        }
    }

    private fun ensureCaBundle(app: Context, etcDir: File): File? {
        val candidates = listOf(
            File(app.filesDir, "cacert.pem"),
            File(etcDir, "cacert.pem")
        )
        for (c in candidates) {
            if (isValidCaFile(c)) return c
        }
        val dest = File(etcDir, "cacert.pem")
        return try {
            app.assets.open("cacert.pem").use { input ->
                FileOutputStream(dest).use { out -> input.copyTo(out) }
            }
            if (isValidCaFile(dest)) dest else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun isValidCaFile(file: File): Boolean {
        if (!file.isFile || file.length() < 1024L) return false
        return runCatching {
            file.bufferedReader(Charsets.UTF_8).use { r ->
                val buf = CharArray(8192)
                val n = r.read(buf)
                n > 0 && String(buf, 0, n).contains("BEGIN CERTIFICATE")
            }
        }.getOrDefault(false)
    }

    private fun resolveCaDir(): String? {
        val sysDir = File("/system/etc/security/cacerts")
        if (sysDir.isDirectory && !sysDir.list().isNullOrEmpty()) return sysDir.absolutePath
        val apexDir = File("/apex/com.android.conscrypt/cacerts")
        if (apexDir.isDirectory && !apexDir.list().isNullOrEmpty()) return apexDir.absolutePath
        return null
    }

    private fun writeHostsAndResolv(app: Context, etcDir: File) {
        runCatching {
            File(etcDir, "hosts").writeText("127.0.0.1 localhost\n::1 localhost\n", Charsets.UTF_8)
        }
        val dnsList = LinkedHashSet<String>()
        runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val lp = cm?.getLinkProperties(cm.activeNetwork)
            val addrs = lp?.dnsServers.orEmpty()
            // IPv4 first, drop link-local / loopback IPv6
            addrs.filterIsInstance<Inet4Address>().forEach { addr ->
                addr.hostAddress?.takeIf { !addr.isLoopbackAddress }?.let { dnsList.add(it) }
            }
            addrs.filterNot { it is Inet4Address }.forEach { addr ->
                val ip = addr.hostAddress?.substringBefore('%')
                if (!addr.isLoopbackAddress && !addr.isLinkLocalAddress && !ip.isNullOrBlank()) {
                    dnsList.add(ip)
                }
            }
        }
        dnsList.add("8.8.8.8")
        dnsList.add("8.8.4.4")
        dnsList.add("1.1.1.1")
        runCatching {
            File(etcDir, "resolv.conf").writeText(
                dnsList.joinToString("\n") { "nameserver $it" } + "\n",
                Charsets.UTF_8
            )
        }
    }

    // ---------------- Connect-JSON RPC Helpers ----------------

    internal fun rpcCall(
        method: String,
        body: JSONObject,
        client: OkHttpClient = rpcHttp
    ): Result<JSONObject> {
        return try {
            val req = Request.Builder()
                .url("$RPC_PREFIX/$method")
                .addHeader("Content-Type", "application/json")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errDetail = parseRpcErrorMessage(text) ?: resp.message
                    return Result.failure(IllegalStateException("RPC $method HTTP ${resp.code}: $errDetail"))
                }
                val json = if (text.isBlank()) JSONObject() else runCatching { JSONObject(text) }.getOrElse { JSONObject() }
                Result.success(json)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseRpcErrorMessage(raw: String): String? {
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            obj.optString("message").ifBlank {
                obj.optString("error").ifBlank {
                    obj.optString("code").ifBlank { null }
                }
            }
        }.getOrElse { raw.take(240) }
    }

    // ---------------- Auth Flow (Chrome OAuth) ----------------

    fun startSignIn(context: Context) {
        val app = context.applicationContext
        lastAppContext = app
        findActivity(context)?.let { activeActivityRef = java.lang.ref.WeakReference(it) }
        if (mutableAuthState.value.isSigningIn) return
        chromeOpenedDuringSignIn = false
        lastSignInUrl = null
        runCatching { openUrlFile(app).delete() }

        mutableAuthState.value = mutableAuthState.value.copy(
            isSigningIn = true,
            errorMessage = null,
            signInUrl = null,
            statusMessage = "Preparing secure sign-in…"
        )

        signInJob = bgScope.launch {
            AntigravityForegroundService.acquire(app, "Antigravity sign-in active")
            try {
                val started = ensureHubRunning(app)
                if (started.isFailure) {
                    val msg = started.exceptionOrNull()?.message ?: "Failed to start Antigravity hub"
                    mutableAuthState.value = mutableAuthState.value.copy(isSigningIn = false, errorMessage = msg, statusMessage = "")
                    return@launch
                }

                // Pre-warm DNS in parallel with a tight timeout so it never stalls before Chrome opens
                mutableAuthState.value = mutableAuthState.value.copy(statusMessage = "Warming up DNS…")
                kotlinx.coroutines.withTimeoutOrNull(2500L) {
                    proxy?.preWarmHosts(PREWARM_HOSTS)
                }

                // Check if already validly signed in
                if (checkHasValidAuth()) {
                    completeSignedIn(app, bringToFront = false)
                    return@launch
                }

                mutableAuthState.value = mutableAuthState.value.copy(statusMessage = "Opening Google sign-in…")
                val loginDone = AtomicBoolean(false)
                var loginRpcResp: Result<JSONObject>? = null
                val loginThread = launch(Dispatchers.IO) {
                    val res = rpcCall("Login", JSONObject(), loginHttp)
                    res.onSuccess { obj ->
                        val maybeUrl = obj.optString("authUrl").ifBlank { obj.optString("url").ifBlank { obj.optString("loginUrl") } }
                        if (maybeUrl.startsWith("http")) handleAuthUrlFromHub(app, maybeUrl)
                        else URL_EXTRACT_REGEX.find(obj.toString())?.value?.let { handleAuthUrlFromHub(app, it) }
                    }
                    loginRpcResp = res
                    loginDone.set(true)
                }

                // Poll GetAuthStatus AND watched shim URL file / cli-*.log every 250ms–500ms
                val deadline = System.currentTimeMillis() + 5L * 60L * 1000L
                var tick = 0
                while (System.currentTimeMillis() < deadline) {
                    delay(250L)
                    tick++
                    if (!chromeOpenedDuringSignIn) {
                        checkWatchedAuthUrl(app)
                    }
                    if (tick % 2 == 0 && checkHasValidAuth()) {
                        loginThread.cancel()
                        completeSignedIn(app, bringToFront = true)
                        return@launch
                    }
                    if (loginDone.get()) break
                }

                // Even if Login RPC finished/errored after Chrome opened, re-check GetAuthStatus once after ~1.2s
                val resp = loginRpcResp
                if (resp == null || resp.isFailure || !checkHasValidAuth()) {
                    if (chromeOpenedDuringSignIn) {
                        delay(1200L)
                        if (checkHasValidAuth()) {
                            completeSignedIn(app, bringToFront = true)
                            return@launch
                        }
                    }
                    val reason = buildLoginFailureMessage(app, resp)
                    logDiag("Sign-in failed: $reason")
                    mutableAuthState.value = mutableAuthState.value.copy(
                        isSigningIn = false,
                        isSignedIn = false,
                        statusMessage = "",
                        errorMessage = reason
                    )
                    return@launch
                }

                completeSignedIn(app, bringToFront = true)
            } catch (ce: CancellationException) {
                mutableAuthState.value = mutableAuthState.value.copy(isSigningIn = false, statusMessage = "")
                throw ce
            } catch (e: Exception) {
                mutableAuthState.value = mutableAuthState.value.copy(
                    isSigningIn = false,
                    statusMessage = "",
                    errorMessage = sanitize(e.message ?: "Sign-in failed")
                )
            } finally {
                AntigravityForegroundService.release(app)
            }
        }
    }

    fun cancelSignIn(context: Context) {
        signInJob?.cancel()
        signInJob = null
        mutableAuthState.value = mutableAuthState.value.copy(
            isSigningIn = false,
            statusMessage = "",
            signInUrl = null
        )
        AntigravityForegroundService.release(context.applicationContext)
    }

    fun refreshOnResume(context: Context) {
        val app = context.applicationContext
        lastAppContext = app
        if (!mutableAuthState.value.isSigningIn && !mutableAuthState.value.isHubRunning) return
        bgScope.launch {
            if (checkHasValidAuth()) {
                completeSignedIn(app, bringToFront = false)
            }
        }
    }

    /** Manual `http://localhost:...` redirect-paste fallback checking real HTTP status/body. */
    suspend fun forwardCallbackUrl(context: Context, rawUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid callback URL"))
        val host = uri.host?.lowercase().orEmpty()
        if (host != "127.0.0.1" && host != "localhost") {
            return@withContext Result.failure(IllegalArgumentException("Paste the full http://localhost:… redirect URL"))
        }
        try {
            val req = Request.Builder().url(trimmed).get().build()
            callbackHttp.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = sanitize(body.ifBlank { resp.message })
                    logDiag("Callback forward HTTP ${resp.code}: $msg")
                    return@withContext Result.failure(IllegalStateException("Callback failed (HTTP ${resp.code}): $msg"))
                }
                delay(600L)
                if (checkHasValidAuth()) {
                    completeSignedIn(context.applicationContext, bringToFront = false)
                    Result.success("Signed in successfully!")
                } else {
                    Result.success("Callback forwarded (HTTP ${resp.code}), verifying sign-in…")
                }
            }
        } catch (e: Exception) {
            val msg = sanitize(e.message ?: "Callback request failed")
            logDiag("Callback forward error: $msg")
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun signOut(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        cancelSignIn(app)
        if (isHubHealthy()) {
            runCatching { rpcCall("AuthLogout", JSONObject(), pollHttp) }
        }
        runCatching {
            File(AntigravityCliManager.homeDir(app), ".gemini/jetski-standalone-oauth-token").delete()
        }
        stopHub(app)
        AntigravityForegroundService.forceStop(app)
        AiFeaturesSettingsStore.clearAntigravityAuth(app, clearVersion = false)
        modelsLoadedOnce = false
        mutableAuthState.value = AntigravityAuthState(isSignedIn = false, isHubRunning = false)
        logDiag("Signed out and cleared auth token")
    }

    internal fun checkHasValidAuth(): Boolean {
        val resp = rpcCall("GetAuthStatus", JSONObject(), pollHttp).getOrNull() ?: return false
        return resp.optBoolean("hasValidAuth", false) ||
            resp.optBoolean("authenticated", false) ||
            resp.optJSONObject("authStatus")?.optBoolean("hasValidAuth", false) == true
    }

    private suspend fun completeSignedIn(app: Context, bringToFront: Boolean) {
        var name = mutableAuthState.value.userName
        var email = mutableAuthState.value.userEmail
        var tier = mutableAuthState.value.userTier

        val status = rpcCall("GetUserStatus", JSONObject(), pollHttp).getOrNull()
        val userObj = status?.optJSONObject("userStatus") ?: status
        if (userObj != null) {
            name = userObj.optString("name").ifBlank { userObj.optString("displayName").ifBlank { name } }
            email = userObj.optString("email").ifBlank { userObj.optString("userEmail").ifBlank { email } }
            val planObj = userObj.optJSONObject("planStatus")?.optJSONObject("planInfo")
                ?: userObj.optJSONObject("userTier")
            tier = planObj?.optString("teamsTier")?.ifBlank { planObj.optString("planName") }
                ?: userObj.optString("tierName").ifBlank { userObj.optString("planName").ifBlank { tier } }
        }

        // Persist dedicated antigravitySignedIn flag immediately even if GetUserStatus was blank/slow!
        persistAuth(app, signedIn = true, name = name, email = email, tier = tier)
        mutableAuthState.value = mutableAuthState.value.copy(
            isSigningIn = false,
            isSignedIn = true,
            userName = name,
            userEmail = email,
            userTier = tier,
            statusMessage = "",
            errorMessage = null,
            signInUrl = null
        )
        logDiag("Signed in${if (email.isNotBlank()) " as $email" else ""}")
        if (bringToFront) bringAppToFront(app)
        bgScope.launch { loadModels(app, forceRefresh = true) }
    }

    private fun bringAppToFront(app: Context) {
        val intent = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val launched = runCatching {
            app.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Fallback notification in case OEM blocks background activity launch from Chrome
            AntigravityForegroundService.ensureChannel(app)
            val pending = PendingIntent.getActivity(
                app,
                RETURN_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(app, AntigravityForegroundService.CHANNEL_ID)
                .setContentTitle("Antigravity Connected")
                .setContentText("Tap to return to Viaura")
                .setSmallIcon(R.drawable.viaura_check_circle)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            runCatching {
                (app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                    ?.notify(RETURN_NOTIFICATION_ID, notif)
            }
        }
    }

    private fun buildLoginFailureMessage(app: Context, loginResp: Result<JSONObject>?): String {
        val parts = mutableListOf<String>()
        loginResp?.onSuccess { obj ->
            val failureKeys = listOf("uiMessage", "ineligible", "generalError", "tosViolation", "verificationRequired", "error", "message")
            for (k in failureKeys) {
                val v = obj.opt(k)
                when (v) {
                    is String -> if (v.isNotBlank()) parts.add(v)
                    is JSONObject -> {
                        val inner = v.optString("message").ifBlank { v.optString("reason").ifBlank { v.optString("uiMessage") } }
                        if (inner.isNotBlank()) parts.add(inner)
                    }
                    is Boolean -> if (v) parts.add(k)
                }
            }
        }?.onFailure { err ->
            err.message?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        }
        val stdoutHint = synchronized(recentStdoutLines) {
            recentStdoutLines.lastOrNull {
                it.contains("error", true) || it.contains("fail", true) ||
                    it.contains("no such host", true) || it.contains("deadline", true) || it.contains("502")
            }
        }
        val fileHint = latestCliLogHint(app)
        if (parts.isEmpty()) parts.add("Sign-in did not complete")
        if (!stdoutHint.isNullOrBlank()) parts.add(stdoutHint)
        if (!fileHint.isNullOrBlank() && fileHint != stdoutHint) parts.add(fileHint)
        return sanitize(parts.distinct().joinToString(" • "))
    }

    internal fun latestCliLogHint(app: Context): String? {
        return try {
            val logDir = File(AntigravityCliManager.homeDir(app), ".gemini/antigravity-cli/log")
            val newest = logDir.listFiles { f -> f.isFile && f.name.startsWith("cli-") && f.name.endsWith(".log") }
                ?.maxByOrNull { it.lastModified() } ?: return null
            val tail = newest.readLines(Charsets.UTF_8).takeLast(40).reversed()
            val match = tail.firstOrNull {
                it.contains("error", true) || it.contains("no such host", true) ||
                    it.contains("deadline", true) || it.contains("failed", true) ||
                    it.contains("unknown model", true) || it.contains("quota", true)
            }
            match?.let { sanitize(it) }
        } catch (_: Throwable) {
            null
        }
    }
}
