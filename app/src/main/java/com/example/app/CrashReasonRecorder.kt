package com.example.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Keeps the reason of the last crash so it can be read on the phone itself (no computer / logcat needed).
 *
 * - A Kotlin / Java crash is written to `last_crash.txt` right before the process dies, then the normal crash handling goes on.
 * - A native crash (libmpv, JNI) cannot be caught from Kotlin; on Android 11+ the system's own exit record of the
 *   previous run (signal / reason) is read instead.
 *   Since Android 12 that record is a binary tombstone; [CrashTombstoneDecoder] turns it into readable text (signal, backtrace, registers ...).
 * - [breadcrumb] notes the last important actions (e.g. "play download X") and they are printed at the end of the next crash report.
 * [consume] returns the text once (and forgets it), MainActivity shows it in a dialog with a Copy button.
 */
object CrashReporter {
    private const val FILE_NAME = "last_crash.txt"
    private const val PREFS = "crash_reporter"
    private const val KEY_LAST_EXIT_TS = "last_exit_ts"
    private const val KEY_SESSION_FG = "session_fg"
    private const val KEY_CLEAN_EXIT = "clean_exit"
    private const val KEY_SESSION_TS = "session_ts"
    private const val CRUMB_FILE = "crash_breadcrumbs.txt"
    private const val MAX_CRUMBS = 20
    @Volatile private var installed = false
    @Volatile private var appContext: Context? = null
    @Volatile private var ourHandler: Thread.UncaughtExceptionHandler? = null
    private val crumbs = ArrayDeque<String>()
    private val crumbWriter = Executors.newSingleThreadExecutor { r -> Thread(r, "crash-crumbs").apply { isDaemon = true } }

    /** Writes text synchronously and flushes to storage so process termination cannot drop the crash report. */
    private fun writeSync(file: File, text: String) {
        try {
            file.parentFile?.mkdirs()
            FileOutputStream(file, false).use { fos ->
                fos.write(text.toByteArray(StandardCharsets.UTF_8))
                fos.flush()
                try { fos.fd.sync() } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    /** Best-effort external backup copy of the crash report so logs are inspectable even from Downloads. */
    private fun writeExternalCrashBackup(app: Context, text: String) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        try {
            @Suppress("DEPRECATION")
            val pubDl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (pubDl != null && (pubDl.exists() || pubDl.mkdirs()) && pubDl.canWrite()) {
                writeSync(File(pubDl, "Viaura_Last_Crash.txt"), text)
                val logDir = File(pubDl, "Viaura/CrashLogs").apply { mkdirs() }
                writeSync(File(logDir, "Viaura_Crash_$stamp.txt"), text)
                return
            }
        } catch (_: Throwable) {}
        try {
            val extDl = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            if (extDl != null) {
                writeSync(File(extDl, "Viaura_Last_Crash.txt"), text)
                val logDir = File(extDl, "CrashLogs").apply { mkdirs() }
                writeSync(File(logDir, "Viaura_Crash_$stamp.txt"), text)
            }
        } catch (_: Throwable) {}
    }

    fun markSessionForeground(context: Context, isForeground: Boolean) {
        try {
            val app = context.applicationContext
            if (appContext == null) appContext = app
            val ed = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_SESSION_FG, isForeground)
                .putLong(KEY_SESSION_TS, System.currentTimeMillis())
            if (isForeground) {
                ed.putBoolean(KEY_CLEAN_EXIT, false)
            }
            ed.commit()
        } catch (_: Throwable) {}
    }

    fun markCleanExit(context: Context) {
        try {
            val app = context.applicationContext
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_SESSION_FG, false)
                .putBoolean(KEY_CLEAN_EXIT, true)
                .commit()
        } catch (_: Throwable) {}
    }

    /** Records a caught/non-fatal error (e.g., player coroutine exception) into breadcrumbs and non-fatal log. */
    fun recordNonFatal(context: Context, tag: String, error: Throwable) {
        if (appContext == null) appContext = context.applicationContext
        breadcrumb("ERR[$tag] ${error::class.java.simpleName}: ${error.message ?: "-"}", sync = true)
    }

    fun hasPendingCrashFile(context: Context): Boolean {
        return try {
            File(context.applicationContext.filesDir, FILE_NAME).isFile
        } catch (_: Throwable) {
            false
        }
    }

    /** Remembers one short line ("what the app was doing"); it survives a native crash and is shown in the next crash report. */
    fun breadcrumb(message: String, sync: Boolean = false) {
        try {
            val line = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date()) + "  " + message.replace('\n', ' ').take(400)
            val snapshot = synchronized(crumbs) {
                crumbs.addLast(line)
                while (crumbs.size > MAX_CRUMBS) crumbs.removeFirst()
                crumbs.joinToString("\n")
            }
            val dir = appContext?.filesDir ?: return
            if (sync) {
                writeSync(File(dir, CRUMB_FILE), snapshot)
            } else {
                crumbWriter.execute {
                    try { File(dir, CRUMB_FILE).writeText(snapshot) } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun takeBreadcrumbs(app: Context): String {
        return try {
            val f = File(app.filesDir, CRUMB_FILE)
            val text = if (f.isFile) f.readText() else ""
            f.delete()
            synchronized(crumbs) { crumbs.clear() }
            if (text.isBlank()) "" else "\n--- LAST ACTIONS BEFORE THE CRASH ---\n" + CrashTombstoneDecoder.sanitize(text) + "\n"
        } catch (_: Throwable) {
            ""
        }
    }

    fun install(context: Context) {
        val app = context.applicationContext
        appContext = app
        val existing = Thread.getDefaultUncaughtExceptionHandler()
        if (installed && existing === ourHandler) return
        installed = true
        val previous = if (existing === ourHandler) null else existing
        val handler = Thread.UncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val baseText = buildString {
                    append("=== VIAURA CRASH REPORT ===\n")
                    append("Type: Uncaught Kotlin/Java Exception\n")
                    append("Time: ").append(stamp).append('\n')
                    append("App: ").append(com.example.BuildConfig.VERSION_NAME)
                        .append(" (build ").append(com.example.BuildConfig.BUILD_NUMBER).append(")\n")
                    append("Thread: ").append(thread.name).append(" (id=").append(thread.id).append(")\n")
                    append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                        .append(" / Android ").append(Build.VERSION.RELEASE)
                        .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                    append("Exception: ").append(error::class.java.name).append(": ").append(error.message ?: "-").append("\n\n")
                    append("--- STACK TRACE ---\n")
                    append(sw.toString())
                    synchronized(crumbs) {
                        if (crumbs.isNotEmpty()) {
                            append("\n--- LAST ACTIONS BEFORE THE CRASH ---\n")
                            append(crumbs.joinToString("\n"))
                            append('\n')
                        }
                    }
                }
                val crashFile = File(app.filesDir, FILE_NAME)
                val coreReport = baseText.take(60_000)
                // Flush synchronously before spawning logcat so process teardown cannot drop it.
                writeSync(crashFile, coreReport)
                writeExternalCrashBackup(app, coreReport)
                val recentLog = readRecentLogcat(100)
                if (recentLog.isNotBlank()) {
                    val fullReport = "$baseText\n--- RECENT LOGCAT ---\n$recentLog".take(60_000)
                    writeSync(crashFile, fullReport)
                    writeExternalCrashBackup(app, fullReport)
                }
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
        ourHandler = handler
        Thread.setDefaultUncaughtExceptionHandler(handler)
    }

    /** The reason of the crash of the previous run, or null when there was none (or it was already shown). */
    fun consume(context: Context): String? {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val wasForegroundSession = prefs.getBoolean(KEY_SESSION_FG, false)
        val wasCleanExit = prefs.getBoolean(KEY_CLEAN_EXIT, true)
        val prevSessionTs = prefs.getLong(KEY_SESSION_TS, 0L)
        // Reset session markers immediately so a single crash is not reported twice on the next clean launch.
        prefs.edit().putBoolean(KEY_SESSION_FG, false).putBoolean(KEY_CLEAN_EXIT, true).commit()

        try {
            val f = File(app.filesDir, FILE_NAME)
            if (f.isFile) {
                val text = CrashTombstoneDecoder.sanitize(f.readText())
                f.delete()
                try { File(app.filesDir, CRUMB_FILE).delete() } catch (_: Throwable) {}
                markExitSeen(app)
                if (text.isNotBlank()) return text
            }
        } catch (_: Throwable) {
        }
        return nativeCrashOfPreviousRun(app, wasForegroundSession, wasCleanExit, prevSessionTs)
    }

    private fun markExitSeen(app: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val newest = am.getHistoricalProcessExitReasons(app.packageName, 0, 1).firstOrNull() ?: return
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST_EXIT_TS, newest.timestamp).commit()
        } catch (_: Throwable) {
        }
    }

    private fun crashLabelFor(info: ApplicationExitInfo, wasForegroundSession: Boolean, wasCleanExit: Boolean): String? {
        val inForeground = info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE ||
            (wasForegroundSession && !wasCleanExit)
        return when (info.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash (libmpv / JNI)"
            ApplicationExitInfo.REASON_ANR -> "App not responding (ANR)"
            ApplicationExitInfo.REASON_CRASH -> "Crash"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "App startup crash"
            ApplicationExitInfo.REASON_SIGNALED -> "Process killed by OS signal"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Killed for excessive resource usage"
            ApplicationExitInfo.REASON_LOW_MEMORY -> if (inForeground) "Killed due to low memory while active" else null
            ApplicationExitInfo.REASON_EXIT_SELF -> if (info.status != 0 || inForeground) "Unexpected process exit (status=${info.status})" else null
            ApplicationExitInfo.REASON_UNKNOWN -> if (inForeground) "Unexpected termination (unknown OS reason)" else null
            ApplicationExitInfo.REASON_OTHER -> {
                val desc = info.description.orEmpty()
                val looksLikeCrash = info.status != 0 ||
                    inForeground ||
                    desc.contains("crash", ignoreCase = true) ||
                    desc.contains("fatal", ignoreCase = true) ||
                    desc.contains("sig", ignoreCase = true) ||
                    desc.contains("abort", ignoreCase = true) ||
                    desc.contains("segv", ignoreCase = true) ||
                    desc.contains("exception", ignoreCase = true)
                if (looksLikeCrash) "Unexpected process termination (status=${info.status})" else null
            }
            else -> {
                if (inForeground &&
                    info.reason != ApplicationExitInfo.REASON_USER_REQUESTED &&
                    info.reason != ApplicationExitInfo.REASON_USER_STOPPED &&
                    info.reason != ApplicationExitInfo.REASON_PERMISSION_CHANGE
                ) {
                    "Unexpected process stop (reason=${info.reason}, status=${info.status})"
                } else null
            }
        }
    }

    private fun nativeCrashOfPreviousRun(
        app: Context,
        wasForegroundSession: Boolean,
        wasCleanExit: Boolean,
        prevSessionTs: Long
    ): String? {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val lastSeen = prefs.getLong(KEY_LAST_EXIT_TS, 0L)
                val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                // Scan up to 10 recent exit records so a background/service exit after a crash never hides the crash.
                val history = am.getHistoricalProcessExitReasons(app.packageName, 0, 10)
                var matched: ApplicationExitInfo? = null
                var matchedLabel: String? = null
                for (entry in history) {
                    if (entry.timestamp <= lastSeen) continue
                    val lbl = crashLabelFor(entry, wasForegroundSession, wasCleanExit)
                    if (lbl != null) {
                        matched = entry
                        matchedLabel = lbl
                        break
                    }
                }
                if (matched != null && matchedLabel != null) {
                    prefs.edit().putLong(KEY_LAST_EXIT_TS, matched.timestamp).commit()
                    val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(matched.timestamp))
                    val traceText = try {
                        matched.traceInputStream?.use { CrashTombstoneDecoder.decode(readCapped(it, 6_000_000)) }.orEmpty().take(40_000)
                    } catch (_: Throwable) {
                        ""
                    }
                    val logTail = readRecentLogcat(140)
                    return buildString {
                        append("=== VIAURA CRASH REPORT ===\n")
                        append("Type: ").append(matchedLabel).append('\n')
                        append("Time: ").append(stamp).append('\n')
                        append("App: ").append(com.example.BuildConfig.VERSION_NAME)
                            .append(" (build ").append(com.example.BuildConfig.BUILD_NUMBER).append(")\n")
                        append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                            .append(" / Android ").append(Build.VERSION.RELEASE)
                            .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                        append("Exit Reason: ").append(matched.reason)
                            .append(" | Status: ").append(matched.status)
                            .append(" | Importance: ").append(matched.importance)
                            .append(" | PSS: ").append(matched.pss / 1024L).append(" MB\n")
                        append("Details: ").append(matched.description ?: "-").append("\n\n")
                        if (traceText.isNotBlank()) {
                            append("--- SYSTEM TRACE / TOMBSTONE ---\n")
                            append(traceText).append('\n')
                        }
                        if (logTail.isNotBlank()) {
                            append("--- RECENT LOGCAT ---\n")
                            append(logTail).append('\n')
                        }
                        append(takeBreadcrumbs(app))
                    }.let { report ->
                        val clean = CrashTombstoneDecoder.sanitize(report)
                        writeExternalCrashBackup(app, clean)
                        clean
                    }
                }
            } catch (_: Throwable) {}
        }

        // Fallback: app vanished while in the foreground without calling clean exit and OS gave no actionable ExitInfo.
        if (wasForegroundSession && !wasCleanExit) {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(
                Date(if (prevSessionTs > 0L) prevSessionTs else System.currentTimeMillis())
            )
            val logTail = readRecentLogcat(160)
            val crumbsText = takeBreadcrumbs(app)
            if (crumbsText.isNotBlank() || logTail.isNotBlank()) {
                return buildString {
                    append("=== VIAURA CRASH REPORT ===\n")
                    append("Type: Unexpected foreground termination\n")
                    append("Time: ").append(stamp).append('\n')
                    append("App: ").append(com.example.BuildConfig.VERSION_NAME)
                        .append(" (build ").append(com.example.BuildConfig.BUILD_NUMBER).append(")\n")
                    append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                        .append(" / Android ").append(Build.VERSION.RELEASE)
                        .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n\n")
                    if (logTail.isNotBlank()) {
                        append("--- RECENT LOGCAT ---\n")
                        append(logTail).append('\n')
                    }
                    append(crumbsText)
                }.let { report ->
                    val clean = CrashTombstoneDecoder.sanitize(report)
                    writeExternalCrashBackup(app, clean)
                    clean
                }
            }
        }
        return null
    }

    private fun readCapped(input: InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - total))
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private fun readRecentLogcat(lines: Int): String {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "-t", lines.toString()))
            var out = ""
            val readerThread = Thread {
                out = try {
                    proc.inputStream.bufferedReader().use { it.readText() }
                } catch (_: Throwable) {
                    ""
                }
            }.apply { isDaemon = true; start() }
            readerThread.join(350L)
            if (readerThread.isAlive) {
                try { proc.destroyForcibly() } catch (_: Throwable) {}
                return ""
            }
            try { proc.destroy() } catch (_: Throwable) {}
            out.lineSequence()
                .filter { line ->
                    line.contains(" E ") || line.contains(" F ") ||
                        line.contains("AndroidRuntime", ignoreCase = true) ||
                        line.contains("FATAL", ignoreCase = true) ||
                        line.contains("Exception", ignoreCase = true) ||
                        line.contains("com.example", ignoreCase = true) ||
                        line.contains("viaura", ignoreCase = true)
                }
                .toList()
                .takeLast(60)
                .joinToString("\n")
                .take(16_000)
        } catch (_: Throwable) {
            ""
        }
    }
}
