package com.example.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.InputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Keeps the reason of the last crash so it can be read on the phone itself (no computer / logcat needed).
 *
 * - A Kotlin / Java crash is written to `last_crash.txt` right before the process dies, then the normal crash handling goes on.
 * - A native crash (the xe engine, JNI) cannot be caught from Kotlin; on Android 11+ the system's own exit record of the
 *   previous run (signal / reason) is read instead.
 *   Since Android 12 that record is a binary tombstone; [CrashTombstoneDecoder] turns it into readable text (signal, backtrace, registers ...).
 * - [breadcrumb] notes the last important actions (e.g. "play download X") and they are printed at the end of the next crash report.
 * [consume] returns the text once (and forgets it), MainActivity shows it in a dialog with a Copy button.
 */
object CrashReporter {
    private const val FILE_NAME = "last_crash.txt"
    private const val PREFS = "crash_reporter"
    private const val KEY_LAST_EXIT_TS = "last_exit_ts"
    private const val CRUMB_FILE = "crash_breadcrumbs.txt"
    private const val MAX_CRUMBS = 14
    @Volatile private var installed = false
    @Volatile private var appContext: Context? = null
    private val crumbs = ArrayDeque<String>()
    private val crumbWriter = Executors.newSingleThreadExecutor { r -> Thread(r, "crash-crumbs").apply { isDaemon = true } }

    /** Remembers one short line ("what the app was doing"); it survives a native crash and is shown in the next crash report. */
    fun breadcrumb(message: String) {
        try {
            val line = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date()) + "  " + message.replace('\n', ' ').take(400)
            val snapshot = synchronized(crumbs) {
                crumbs.addLast(line)
                while (crumbs.size > MAX_CRUMBS) crumbs.removeFirst()
                crumbs.joinToString("\n")
            }
            val dir = appContext?.filesDir ?: return
            crumbWriter.execute {
                try { File(dir, CRUMB_FILE).writeText(snapshot) } catch (_: Throwable) {}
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
        if (installed) return
        installed = true
        val app = context.applicationContext
        appContext = app
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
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
                // Write the core crash stacktrace immediately before spawning logcat so process teardown cannot drop it.
                crashFile.writeText(baseText.take(60_000))
                val recentLog = readRecentLogcat(80)
                if (recentLog.isNotBlank()) {
                    crashFile.writeText("$baseText\n--- RECENT LOGCAT ---\n$recentLog".take(60_000))
                }
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The reason of the crash of the previous run, or null when there was none (or it was already shown). */
    fun consume(context: Context): String? {
        val app = context.applicationContext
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
        return nativeCrashOfPreviousRun(app)
    }

    private fun markExitSeen(app: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val newest = am.getHistoricalProcessExitReasons(app.packageName, 0, 1).firstOrNull() ?: return
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST_EXIT_TS, newest.timestamp).apply()
        } catch (_: Throwable) {
        }
    }

    private fun nativeCrashOfPreviousRun(app: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lastSeen = prefs.getLong(KEY_LAST_EXIT_TS, 0L)
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val newest = am.getHistoricalProcessExitReasons(app.packageName, 0, 1).firstOrNull() ?: return null
            if (newest.timestamp <= lastSeen) return null
            prefs.edit().putLong(KEY_LAST_EXIT_TS, newest.timestamp).apply()
            val label = when (newest.reason) {
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash (Xe / JNI)"
                ApplicationExitInfo.REASON_ANR -> "App not responding (ANR)"
                ApplicationExitInfo.REASON_CRASH -> "Crash"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "App startup crash"
                ApplicationExitInfo.REASON_SIGNALED -> {
                    // SIGKILL (9) / SIGTERM (15) or any non-foreground kill (importance > IMPORTANCE_FOREGROUND)
                    // is an OS/MIUI/LMKD background or service reclaim, not an in-app crash.
                    val isOsKillSignal = newest.status == 9 || newest.status == 15
                    val isForeground = newest.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                    if (isOsKillSignal || !isForeground) return null
                    "Process killed by OS signal"
                }
                else -> return null
            }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(newest.timestamp))
            // A native crash is a binary protobuf tombstone (Android 12+): decode it, never print the raw bytes
            val traceText = try {
                newest.traceInputStream?.use { CrashTombstoneDecoder.decode(readCapped(it, 6_000_000)) }.orEmpty().take(40_000)
            } catch (_: Throwable) {
                ""
            }
            val logTail = if (traceText.isBlank()) readRecentLogcat(120) else ""
            buildString {
                append("=== VIAURA CRASH REPORT ===\n")
                append("Type: ").append(label).append('\n')
                append("Time: ").append(stamp).append('\n')
                append("App: ").append(com.example.BuildConfig.VERSION_NAME)
                    .append(" (build ").append(com.example.BuildConfig.BUILD_NUMBER).append(")\n")
                append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                    .append(" / Android ").append(Build.VERSION.RELEASE)
                    .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                append("Exit Status: ").append(newest.status)
                    .append(" | Importance: ").append(newest.importance)
                    .append(" | PSS: ").append(newest.pss / 1024L).append(" MB\n")
                append("Details: ").append(newest.description ?: "-").append("\n\n")
                if (traceText.isNotBlank()) {
                    append("--- SYSTEM TRACE / TOMBSTONE ---\n")
                    append(traceText).append('\n')
                } else if (logTail.isNotBlank()) {
                    append("--- RECENT LOGCAT ---\n")
                    append(logTail).append('\n')
                }
                append(takeBreadcrumbs(app))
            }.let { CrashTombstoneDecoder.sanitize(it) }
        } catch (_: Throwable) {
            null
        }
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
            val myPidToken = "(${android.os.Process.myPid()})"
            out.lineSequence()
                .filter { line ->
                    !line.contains(myPidToken) && (
                        line.contains(" E ") || line.contains(" F ") ||
                            line.contains("AndroidRuntime", ignoreCase = true) ||
                            line.contains("FATAL", ignoreCase = true) ||
                            line.contains("Exception", ignoreCase = true) ||
                            line.contains("backtrace:", ignoreCase = true) ||
                            line.contains("tombstone", ignoreCase = true)
                        )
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
