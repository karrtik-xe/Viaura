package com.example.ai

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class AntigravityModel(
    val id: String,
    val label: String,
    /** Fraction of the current quota window already used; null when agy reports none. */
    val used: Float? = null,
    val resetTime: String = ""
)

data class AntigravityUiState(
    val signingIn: Boolean = false,
    val loginUrl: String = "",
    val error: String = "",
    val diagnostics: String = "",
    val models: List<AntigravityModel> = emptyList(),
    val loadingModels: Boolean = false,
    /** Bumped whenever persisted Antigravity data changes, so the settings tab reloads it. */
    val revision: Int = 0
)

/** Runs the standalone agy hub and talks to it over loopback Connect-RPC. */
object AntigravityHubClient {
    private const val PORT = 1561
    private const val SERVICE = "http://127.0.0.1:$PORT/exa.language_server_pb.LanguageServerService"
    private val JSON = "application/json".toMediaType()
    private val AUTH_URL = Regex("""https://accounts\.google\.com/[^\s"'<>]+""")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        .connectTimeout(3, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val loginHttp = http.newBuilder().readTimeout(5, TimeUnit.MINUTES).build()
    private val mutex = Mutex()
    private val _ui = MutableStateFlow(AntigravityUiState())
    val ui = _ui.asStateFlow()

    @Volatile private var process: Process? = null
    @Volatile private var proxy: AntigravityNetProxy? = null
    @Volatile private var csrf = ""
    @Volatile private var stdoutUrl = ""
    private val stdout = ArrayDeque<String>()
    private var activity = WeakReference<Activity>(null)
    private var signInJob: Job? = null

    fun attach(value: Activity?) { activity = WeakReference(value) }
    fun hubBaseUrl(): String = "http://127.0.0.1:$PORT"
    fun currentCsrf(): String { if (csrf.isEmpty()) csrf = readCsrf(); return csrf }
    fun currentActivity(): Activity? = activity.get()
    fun homeDir(context: Context) = File(AntigravityCliManager.root(context), "home")
    fun workspace(context: Context) = File(AntigravityCliManager.root(context), "workspace").apply { mkdirs() }
    private fun urlFile(context: Context) = File(context.cacheDir, "antigravity_tmp/open_url.txt")

    private fun diagnose(message: String) =
        _ui.update { it.copy(diagnostics = sanitize(message).takeLast(600)) }

    private fun changed() = _ui.update { it.copy(revision = it.revision + 1) }

    fun sanitize(text: String): String = text
        .replace(Regex("""(?i)(access_token|refresh_token|id_token|accessToken|refreshToken|idToken)(["']?\s*[:=]\s*["']?)[^\s"'&,}]+"""), "$1$2***")
        .replace(Regex("""ya29\.[\w.\-]+|1//[\w\-]+|eyJ[\w\-]+\.[\w\-]+\.[\w\-]+"""), "***")

    fun logTail(context: Context): String {
        val newest = File(homeDir(context), ".gemini/antigravity-cli/log")
            .listFiles { f -> f.name.startsWith("cli-") && f.name.endsWith(".log") }
            ?.maxByOrNull { it.lastModified() } ?: return ""
        return runCatching {
            newest.inputStream().use { input ->
                input.skip((newest.length() - 4096).coerceAtLeast(0))
                sanitize(input.readBytes().decodeToString()).lines().filter { it.isNotBlank() }.takeLast(4).joinToString("\n")
            }
        }.getOrDefault("")
    }

    // ---------------- Process ----------------

    private fun portOpen() = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", PORT), 200) }
    }.isSuccess

    fun stopHub() {
        process?.let { p -> p.destroy(); if (!p.waitFor(1, TimeUnit.SECONDS)) p.destroyForcibly() }
        process = null
        proxy?.stop()
        proxy = null
        csrf = ""
    }

    /** Kills hubs left over from an earlier app process (their proxy no longer exists). */
    private fun killOrphans(binary: String) {
        File("/proc").listFiles()?.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            val cmd = runCatching { File(dir, "cmdline").readText() }.getOrNull() ?: return@forEach
            if (cmd.startsWith(binary)) android.os.Process.killProcess(pid)
        }
    }

    suspend fun ensureHub(context: Context) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val bin = AntigravityCliManager.binary(app)
            if (!AntigravityCliManager.isInstalled(app)) throw IOException("Antigravity CLI is not installed")
            if (process?.isAlive == true && proxy?.isAlive == true && portOpen()) return@withContext
            stopHub()
            killOrphans(bin.absolutePath)
            delay(200)
            if (portOpen()) throw IOException("Port $PORT is already in use")

            val net = AntigravityNetProxy(app, ::diagnose).also { it.start() }
            proxy = net
            val home = homeDir(app).apply { mkdirs() }
            val builder = ProcessBuilder(
                bin.absolutePath, "--hub", "--hub-port=$PORT", "--app_data_dir=antigravity-cli",
                "--add-dir=${workspace(app).absolutePath}"
            ).directory(home).redirectErrorStream(true)
            builder.environment().putAll(environment(app, home, net.port))
            synchronized(stdout) { stdout.clear() }
            val started = builder.start()
            process = started
            thread(isDaemon = true, name = "agy-stdout") {
                runCatching {
                    started.inputStream.bufferedReader().forEachLine { line ->
                        synchronized(stdout) { stdout.addLast(line); while (stdout.size > 60) stdout.removeFirst() }
                        val url = if (line.startsWith("VIAURA_OPEN_URL=")) line.substringAfter('=')
                        else AUTH_URL.find(line)?.value
                        if (url != null && url.startsWith("http")) stdoutUrl = url
                    }
                }
            }
            val deadline = System.currentTimeMillis() + 20_000
            while (!portOpen()) {
                if (!started.isAlive || System.currentTimeMillis() > deadline) {
                    val tail = synchronized(stdout) { stdout.takeLast(4).joinToString("\n") }
                    stopHub()
                    throw IOException("agy hub did not start.\n${sanitize(tail)}\n${logTail(app)}".trim())
                }
                delay(100)
            }
            csrf = readCsrf()
        }
    }

    private fun readCsrf(): String = runCatching {
        http.newCall(Request.Builder().url("http://127.0.0.1:$PORT/").build()).execute().use { r ->
            r.header("x-codeium-csrf-token") ?: Regex("""(?i)csrf[_\-]?token["']?\s*[:=]\s*["']([\w\-]{8,})""")
                .find(r.body?.string().orEmpty())?.groupValues?.get(1).orEmpty()
        }
    }.getOrDefault("")

    private fun shims(context: Context): File {
        val dir = File(AntigravityCliManager.root(context), "bin").apply { mkdirs() }
        val script = "#!/system/bin/sh\nfor a in \"\$@\"; do\n  case \"\$a\" in http://*|https://*)\n" +
            "    echo \"VIAURA_OPEN_URL=\$a\"\n    printf '%s' \"\$a\" > \"${urlFile(context).absolutePath}\" ;;\n" +
            "  esac\ndone\nexit 0\n"
        listOf("xdg-open", "termux-open-url", "termux-open", "open", "viaura-open-url", "am").forEach { name ->
            val file = File(dir, name)
            file.writeText(script)
            android.system.Os.chmod(file.absolutePath, 493)
        }
        return dir
    }

    private fun environment(context: Context, home: File, proxyPort: Int): Map<String, String> {
        val tmp = File(context.cacheDir, "antigravity_tmp").apply { mkdirs() }
        val bin = shims(context)
        val etc = File(AntigravityCliManager.root(context), "etc").apply { mkdirs() }
        File(etc, "hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        val dns = context.getSystemService(android.net.ConnectivityManager::class.java)?.let { cm ->
            cm.getLinkProperties(cm.activeNetwork)?.dnsServers
        }.orEmpty()
            .filterNot { it is java.net.Inet6Address && (it.isLinkLocalAddress || it.isLoopbackAddress) }
            .sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
            .mapNotNull { it.hostAddress }
        File(etc, "resolv.conf").writeText(
            (dns + listOf("8.8.8.8", "8.8.4.4", "1.1.1.1")).distinct().joinToString("") { "nameserver $it\n" }
        )

        fun validPem(f: File) = f.isFile && f.readText().contains("BEGIN CERTIFICATE")
        var cert = File(context.filesDir, "cacert.pem")
        if (!validPem(cert)) {
            cert = File(etc, "cacert.pem")
            runCatching { context.assets.open("cacert.pem").use { i -> cert.outputStream().use { i.copyTo(it) } } }
        }
        val systemCerts = File("/system/etc/security/cacerts")
        val proxyUrl = "http://127.0.0.1:$proxyPort"
        val env = mutableMapOf(
            "HOME" to home.absolutePath, "USERPROFILE" to home.absolutePath,
            "PREFIX" to AntigravityCliManager.root(context).absolutePath, "TMPDIR" to tmp.absolutePath,
            "PATH" to "${bin.absolutePath}:/system/bin:/system/xbin",
            "LANG" to "en_US.UTF-8", "LC_ALL" to "en_US.UTF-8", "TERM" to "dumb",
            "TZ" to TimeZone.getDefault().id, "AGY_ENABLE_HUB" to "1", "ANTIGRAVITY_VSCODE_HOST" to "1",
            "ANTIGRAVITY_AUTH_SUCCESS_APP" to "vscode", "CI" to "1",
            "BROWSER" to File(bin, "xdg-open").absolutePath, "DEBIAN_FRONTEND" to "noninteractive",
            "AGY_NO_UPDATE_PROMPT" to "1", "AGY_CLI_DISABLE_AUTO_UPDATE" to "1",
            "HTTP_PROXY" to proxyUrl, "HTTPS_PROXY" to proxyUrl, "http_proxy" to proxyUrl, "https_proxy" to proxyUrl,
            "NO_PROXY" to "127.0.0.1,localhost", "no_proxy" to "127.0.0.1,localhost", "GODEBUG" to "netdns=cgo",
            "SSL_CERT_DIR" to if (!systemCerts.list().isNullOrEmpty()) systemCerts.path
            else "/apex/com.android.conscrypt/cacerts"
        )
        if (validPem(cert)) env["SSL_CERT_FILE"] = cert.absolutePath
        return env
    }

    // ---------------- RPC ----------------

    class RpcException(val httpCode: Int, message: String) : IOException(message)

    fun rpc(method: String, body: JSONObject = JSONObject(), client: OkHttpClient = http): JSONObject {
        if (csrf.isEmpty()) csrf = readCsrf()
        val request = Request.Builder().url("$SERVICE/$method")
            .header("Connect-Protocol-Version", "1")
            .header("x-codeium-csrf-token", csrf)
            .post(body.toString().toByteArray().toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val message = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                throw RpcException(r.code, "$method HTTP ${r.code}: ${sanitize(message.ifBlank { text.take(200) })}")
            }
            return runCatching { JSONObject(text) }.getOrDefault(JSONObject())
        }
    }

    /** First value of any of [keys] anywhere in the response tree. */
    private fun find(node: Any?, vararg keys: String): Any? {
        when (node) {
            is JSONObject -> {
                keys.forEach { k -> if (node.has(k) && !node.isNull(k)) return node.get(k) }
                node.keys().forEach { k -> find(node.opt(k), *keys)?.let { return it } }
            }
            is JSONArray -> (0 until node.length()).forEach { i -> find(node.opt(i), *keys)?.let { return it } }
        }
        return null
    }

    /** true / false, or null when the response has no recognisable auth field. */
    private fun signedIn(status: JSONObject): Boolean? {
        (find(status, "hasValidAuth", "isAuthenticated", "authenticated", "isSignedIn", "signedIn", "loggedIn") as? Boolean)
            ?.let { return it }
        val state = find(status, "authStatus", "authState", "status") as? String
        if (state != null) {
            val s = state.uppercase()
            if (listOf("UNAUTH", "NOT_", "SIGNED_OUT", "LOGGED_OUT").any { it in s }) return false
            if (listOf("AUTHENTICATED", "SIGNED_IN", "LOGGED_IN").any { it in s }) return true
        }
        // proto3 JSON omits false booleans, so an empty answer means signed out
        return if (status.length() == 0) false else null
    }

    fun isSignedInNow(): Boolean? = signedIn(rpc("GetAuthStatus"))

    private fun persistAuth(context: Context, status: JSONObject) {
        val user = runCatching { rpc("GetUserStatus") }.getOrDefault(JSONObject())
        fun text(vararg keys: String) = (find(user, *keys) ?: find(status, *keys)) as? String ?: ""
        val tier = (find(user, "userTier") as? JSONObject)?.optString("name").orEmpty()
        AiFeaturesSettingsStore.saveAntigravityAuth(context, true, text("name"), text("email"), tier.ifBlank { text("planName") })
        changed()
    }

    // ---------------- Sign in ----------------

    private fun cleanUrl(raw: String) = raw.replace("\\u0026", "&").replace("\\u003d", "=")
        .trim().trimEnd('"', '\'', '.', ',', ')', ']', '}', '\\', ';')

    fun openInBrowser(context: Context, url: String) {
        scope.launch(Dispatchers.Main) {
            val target: Context = activity.get() ?: context.applicationContext
            fun intent() = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (target !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { target.startActivity(intent().setPackage("com.android.chrome")) }
                .recoverCatching { target.startActivity(intent()) }
                .onFailure { _ui.update { s -> s.copy(error = "No browser could open the sign-in page") } }
        }
    }

    private fun loginProblem(response: JSONObject): String =
        listOf("uiMessage", "ineligible", "generalError", "tosViolation", "verificationRequired")
            .mapNotNull { key -> find(response, key)?.toString()?.takeIf { it != "false" && it != "{}" }?.let { "$key: $it" } }
            .joinToString("\n")

    fun signIn(context: Context) {
        if (signInJob?.isActive == true) return
        val app = context.applicationContext
        _ui.update { it.copy(signingIn = true, loginUrl = "", error = "", diagnostics = "") }
        AntigravityForegroundService.acquire(app, "Antigravity", "Waiting for Google sign-in")
        signInJob = scope.launch {
            try {
                urlFile(app).delete()
                stdoutUrl = ""
                ensureHub(app)
                proxy?.prewarm(
                    listOf("oauth2.googleapis.com", "www.googleapis.com", "cloudcode-pa.googleapis.com",
                        "daily-cloudcode-pa.googleapis.com", "accounts.google.com")
                )
                if (isSignedInNow() != true) awaitLogin(app)
                persistAuth(app, rpc("GetAuthStatus"))
                fetchModels(app, true)
                returnToApp(app)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = sanitize(e.message ?: "Sign-in failed")) }
            } finally {
                _ui.update { it.copy(signingIn = false, loginUrl = "") }
                AntigravityForegroundService.release(app)
            }
        }
    }

    private suspend fun awaitLogin(app: Context): Unit = coroutineScope {
        var responseText = ""
        var response: JSONObject? = null
        var failure: Throwable? = null
        val call = loginHttp.newCall(
            Request.Builder().url("$SERVICE/Login")
                .header("Connect-Protocol-Version", "1").header("x-codeium-csrf-token", csrf)
                .post("{}".toByteArray().toRequestBody(JSON)).build()
        )
        val login = launch(Dispatchers.IO) {
            try {
                call.execute().use { r ->
                    responseText = r.body?.string().orEmpty()
                    response = runCatching { JSONObject(responseText) }.getOrDefault(JSONObject())
                    if (!r.isSuccessful) failure = IOException("Login HTTP ${r.code}: ${responseText.take(300)}")
                }
            } catch (e: IOException) {
                failure = e
            }
        }
        try {
            var opened = false
            var tick = 0
            var rejectedSince = 0L
            val deadline = System.currentTimeMillis() + 5 * 60_000
            while (System.currentTimeMillis() < deadline) {
                if (!opened) {
                    val file = runCatching { urlFile(app).readText() }.getOrDefault("")
                    val url = listOf(stdoutUrl, file, AUTH_URL.find(responseText)?.value.orEmpty())
                        .firstOrNull { it.startsWith("http") }?.let(::cleanUrl)
                    if (url != null) {
                        opened = true
                        _ui.update { it.copy(loginUrl = url) }
                        openInBrowser(app, url)
                    }
                }
                if (tick++ % 2 == 0 && runCatching { isSignedInNow() }.getOrNull() == true) return@coroutineScope
                val problem = response?.let(::loginProblem).orEmpty()
                if (failure != null || problem.isNotBlank()) {
                    if (rejectedSince == 0L) rejectedSince = System.currentTimeMillis()
                    else if (System.currentTimeMillis() - rejectedSince >= 1200) {
                        if (runCatching { isSignedInNow() }.getOrNull() == true) return@coroutineScope
                        val tail = synchronized(stdout) { stdout.takeLast(3).joinToString("\n") }
                        throw IOException(
                            listOf(problem.ifBlank { failure?.message.orEmpty() }, sanitize(tail), logTail(app))
                                .filter { it.isNotBlank() }.joinToString("\n")
                        )
                    }
                }
                delay(200)
            }
            throw IOException("Sign-in timed out")
        } finally {
            call.cancel()
            login.cancel()
        }
    }

    fun cancelSignIn() { signInJob?.cancel() }

    fun refreshOnResume(context: Context) {
        val app = context.applicationContext
        if (process?.isAlive != true) return
        scope.launch {
            runCatching {
                val status = rpc("GetAuthStatus")
                if (signedIn(status) == true && !AiFeaturesSettingsStore.load(app).antigravitySignedIn) persistAuth(app, status)
            }
        }
    }

    /** Replays a pasted http://localhost:... redirect against agy's callback server. */
    fun forwardCallbackUrl(context: Context, pasted: String) {
        val uri = Uri.parse(pasted.trim())
        if (uri.scheme != "http" || (uri.host != "localhost" && uri.host != "127.0.0.1") || uri.port <= 0) {
            _ui.update { it.copy(error = "Paste the full http://localhost:... link") }
            return
        }
        scope.launch {
            runCatching {
                val url = uri.buildUpon().encodedAuthority("127.0.0.1:${uri.port}").build().toString()
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    val body = r.body?.string().orEmpty()
                    if (r.code >= 400 || uri.getQueryParameter("error") != null) {
                        throw IOException("Callback HTTP ${r.code}: ${body.take(200)}")
                    }
                }
            }.onFailure { e -> _ui.update { it.copy(error = sanitize(e.message.orEmpty())) } }
        }
    }

    private suspend fun returnToApp(app: Context) = withContext(Dispatchers.Main) {
        val intent = Intent(app, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        )
        runCatching { (activity.get() ?: app).startActivity(intent) }
        delay(1500)
        if (activity.get()?.hasWindowFocus() != true) {
            val manager = app.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel("viaura_antigravity_done", "Antigravity sign-in", NotificationManager.IMPORTANCE_HIGH)
            )
            runCatching {
                manager.notify(
                    4612,
                    NotificationCompat.Builder(app, "viaura_antigravity_done")
                        .setSmallIcon(R.drawable.viaura_check_circle)
                        .setContentTitle("Signed in to Antigravity")
                        .setContentText("Tap to return to Viaura")
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setAutoCancel(true)
                        .setContentIntent(PendingIntent.getActivity(app, 0, intent, PendingIntent.FLAG_IMMUTABLE))
                        .build()
                )
            }
        }
        Toast.makeText(app, "Antigravity connected", Toast.LENGTH_SHORT).show()
    }

    fun signOut(context: Context) {
        val app = context.applicationContext
        signInJob?.cancel()
        scope.launch {
            runCatching { ensureHub(app); rpc("AuthLogout") }
                .onFailure { diagnose("Sign out: ${it.message}") }
            reset(app)
            File(homeDir(app), ".gemini/jetski-standalone-oauth-token").delete()
            AiFeaturesSettingsStore.clearAntigravity(app)
            changed()
        }
    }

    fun reset(context: Context) {
        signInJob?.cancel()
        stopHub()
        AntigravityForegroundService.forceStop(context)
        _ui.update { AntigravityUiState(revision = it.revision + 1) }
    }

    // ---------------- Models ----------------

    private fun parseAvailable(response: JSONObject): List<AntigravityModel> {
        val root = response.optJSONObject("response") ?: response
        val entries = LinkedHashMap<String, JSONObject>()
        root.optJSONObject("models")?.let { m -> m.keys().forEach { k -> m.optJSONObject(k)?.let { entries[k] = it } } }
        root.optJSONArray("models")?.let { a ->
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { entries[it.optString("modelId", it.optString("model"))] = it }
        }
        val order = mutableListOf<String>()
        fun collect(node: Any?) {
            when (node) {
                is JSONObject -> node.keys().forEach { k ->
                    val v = node.opt(k)
                    if (k == "modelIds" && v is JSONArray) for (i in 0 until v.length()) order += v.optString(i)
                    else collect(v)
                }
                is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i))
            }
        }
        collect(find(response, "agentModelSorts"))
        // agentModelSorts is Google's recommended list; the raw map also holds old and internal entries.
        val curated = order.filter { it in entries }.ifEmpty { entries.keys.toList() }
        return latestOnly(curated.distinct().mapNotNull { key ->
            val e = entries[key] ?: return@mapNotNull null
            if (e.optBoolean("disabled") || e.optBoolean("isInternal")) return@mapNotNull null
            val id = e.optString("model").ifBlank { key }
            val quota = e.optJSONObject("quotaInfo")
            // proto3 omits zero, so quota info without a fraction means nothing is left
            val used = quota?.let { (1.0 - it.optDouble("remainingFraction", 0.0)).toFloat().coerceIn(0f, 1f) }
            AntigravityModel(
                id, e.optString("displayName").ifBlank { e.optString("label", key) },
                used, quota?.optString("resetTime").orEmpty()
            )
        }.distinctBy { it.id })
    }

    /** Keeps only the newest version of each model family (all its effort variants). */
    private fun latestOnly(models: List<AntigravityModel>): List<AntigravityModel> {
        val version = Regex("""(?<![\w.])\d+(\.\d+)?(?![\w.])""")
        fun family(m: AntigravityModel) =
            version.replace(m.label.lowercase().substringBefore('('), "").replace(Regex("""\s+"""), " ").trim()
        fun number(m: AntigravityModel): Int {
            val parts = version.find(m.label)?.value?.split('.') ?: return 0
            return parts[0].toInt() * 1000 + (parts.getOrNull(1)?.toInt() ?: 0)
        }
        val newest = models.groupBy(::family).mapValues { (_, list) -> list.maxOf(::number) }
        return models.filter { number(it) == newest[family(it)] }
    }

    private fun parseCascadeConfigs(response: JSONObject): List<AntigravityModel> {
        val configs = find(response, "clientModelConfigs") as? JSONArray ?: return emptyList()
        return latestOnly((0 until configs.length()).mapNotNull { i ->
            val c = configs.optJSONObject(i) ?: return@mapNotNull null
            val id = c.optJSONObject("modelOrAlias")?.optString("model").orEmpty()
            if (id.isBlank() || c.optBoolean("disabled")) return@mapNotNull null
            val quota = c.optJSONObject("quotaInfo")
            val used = quota?.let { (1.0 - it.optDouble("remainingFraction", 0.0)).toFloat().coerceIn(0f, 1f) }
            AntigravityModel(id, c.optString("label", id), used, quota?.optString("resetTime").orEmpty())
        })
    }

    suspend fun fetchModels(context: Context, force: Boolean): List<AntigravityModel> = withContext(Dispatchers.IO) {
        ensureHub(context)
        _ui.update { it.copy(loadingModels = true) }
        try {
            var models = runCatching {
                parseAvailable(rpc("GetAvailableModels", JSONObject().put("forceRefresh", force)))
            }.onFailure { diagnose("Models: ${it.message}") }.getOrDefault(emptyList())
            if (models.isEmpty()) models = runCatching { parseCascadeConfigs(rpc("GetCascadeModelConfigs")) }
                .getOrDefault(emptyList())
            _ui.update { it.copy(models = models) }
            models
        } finally {
            _ui.update { it.copy(loadingModels = false) }
        }
    }

    fun ensureModelsLoaded(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        if (_ui.value.loadingModels || (!force && _ui.value.models.isNotEmpty())) return
        scope.launch {
            runCatching { fetchModels(app, force) }.onFailure { e -> diagnose("Models: ${e.message}") }
        }
    }

    fun pickFastestModel(models: List<AntigravityModel>): AntigravityModel? {
        fun rank(m: AntigravityModel): Int {
            val s = "${m.id} ${m.label}".lowercase()
            val heavy = listOf("xhigh", "extra high", "opus", "high").any { it in s }
            val base = when {
                "flash" in s && Regex("""\blow\b|[_\-]low""").containsMatchIn(s) -> 0
                "flash-lite" in s || "flash lite" in s || Regex("""(?<!ge)mini""").containsMatchIn(s) -> 1
                "flash" in s -> 2
                "haiku" in s -> 3
                "lite" in s || "small" in s -> 4
                else -> 5
            }
            return if (heavy) base + 10 else base
        }
        return models.minByOrNull(::rank)
    }

    fun clearError() = _ui.update { it.copy(error = "") }
}
