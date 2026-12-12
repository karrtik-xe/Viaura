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
                archiveReport(app, stamp, baseText)
                val recentLog = readRecentLogcat(80, 400L)
                if (recentLog.isNotBlank()) {
                    val full = "$baseText\n--- RECENT LOGCAT ---\n$recentLog".take(60_000)
                    crashFile.writeText(full)
                    archiveReport(app, stamp, full)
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

    /** Exit reasons that mean "the app died", as opposed to the user / system closing it normally. */
    private fun isAbnormalExit(info: ApplicationExitInfo): Boolean = when (info.reason) {
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        ApplicationExitInfo.REASON_SIGNALED,
        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> true
        // System.exit() / Process.killProcess() from inside the app: a clean exit has status 0
        ApplicationExitInfo.REASON_EXIT_SELF -> info.status != 0
        // Unknown OEM kill: worth a report only if the app was in the foreground
        ApplicationExitInfo.REASON_OTHER -> info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        else -> false
    }

    private fun reasonLabel(info: ApplicationExitInfo): String = when (info.reason) {
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash (libmpv / JNI), signal " + info.status
        ApplicationExitInfo.REASON_ANR -> "App not responding (ANR)"
        ApplicationExitInfo.REASON_CRASH -> "Crash"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "App startup crash"
        ApplicationExitInfo.REASON_SIGNALED -> "Process killed by OS signal " + info.status
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Killed by the system: low memory"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Killed by the system: excessive resource usage"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "Killed because a dependency process died"
        ApplicationExitInfo.REASON_EXIT_SELF -> "App closed itself with error status " + info.status
        else -> "Unexpected process exit (reason " + info.reason + ")"
    }

    private fun nativeCrashOfPreviousRun(app: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lastSeen = prefs.getLong(KEY_LAST_EXIT_TS, 0L)
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            // Look at the last several exits, not only the newest one: a later harmless exit (swipe from recents, a
            // service process stopping) used to hide the real crash, so no report was ever shown.
            val records = am.getHistoricalProcessExitReasons(app.packageName, 0, 8)
            val newestAny = records.maxByOrNull { it.timestamp }
            val crashed = records
                .filter { it.timestamp > lastSeen && isAbnormalExit(it) }
                .maxByOrNull { it.timestamp }
            // everything up to now has been looked at
            if (newestAny != null) prefs.edit().putLong(KEY_LAST_EXIT_TS, newestAny.timestamp).apply()
            if (crashed == null) return null
            val label = reasonLabel(crashed)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(crashed.timestamp))
            // A native crash is a binary protobuf tombstone (Android 12+): decode it, never print the raw bytes
            var traceNote = ""
            val traceText = try {
                val stream = crashed.traceInputStream
                if (stream == null) {
                    traceNote = "(the system kept no trace / tombstone for this exit)\n"
                    ""
                } else {
                    val bytes = stream.use { readCapped(it, 6_000_000) }
                    if (bytes.isEmpty()) traceNote = "(trace is empty)\n"
                    if (crashed.reason == ApplicationExitInfo.REASON_ANR) {
                        // ANR traces are plain text
                        String(bytes, Charsets.UTF_8).take(40_000)
                    } else {
                        CrashTombstoneDecoder.decode(bytes).take(40_000)
                    }
                }
            } catch (t: Throwable) {
                traceNote = "(trace could not be read: " + t::class.java.simpleName + ": " + (t.message ?: "-") + ")\n"
                ""
            }
            // Always add the app's own log of the previous run: even when the tombstone is empty it names the last actions
            val logTail = readRecentLogcat(400, 2500L)
            val text = buildString {
                append("=== VIAURA CRASH REPORT ===\n")
                append("Type: ").append(label).append('\n')
                append("Time: ").append(stamp).append('\n')
                append("App: ").append(com.example.BuildConfig.VERSION_NAME)
                    .append(" (build ").append(com.example.BuildConfig.BUILD_NUMBER).append(")\n")
                append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                    .append(" / Android ").append(Build.VERSION.RELEASE)
                    .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                append("Process: ").append(crashed.processName).append(" (pid ").append(crashed.pid).append(")\n")
                append("Exit Status: ").append(crashed.status)
                    .append(" | Importance: ").append(crashed.importance)
                    .append(" | PSS: ").append(crashed.pss / 1024L).append(" MB\n")
                append("Details: ").append(crashed.description ?: "-").append("\n\n")
                if (traceText.isNotBlank()) {
                    append("--- SYSTEM TRACE / TOMBSTONE ---\n")
                    append(traceText).append('\n')
                } else if (traceNote.isNotBlank()) {
                    append(traceNote)
                }
                if (logTail.isNotBlank()) {
                    append("\n--- RECENT LOGCAT ---\n")
                    append(logTail).append('\n')
                }
                append(takeBreadcrumbs(app))
            }.let { CrashTombstoneDecoder.sanitize(it) }
            archiveReport(app, stamp, text)
            text
        } catch (t: Throwable) {
            // Never lose the fact that a crash happened because the report itself failed
            "=== VIAURA CRASH REPORT ===\nType: previous run ended abnormally\n" +
                "The detailed report could not be built: " + t::class.java.simpleName + ": " + (t.message ?: "-") + "\n" +
                takeBreadcrumbs(app)
        }
    }

    /**
     * Keeps a copy of every report as a plain text file, so it can still be found if the dialog was never shown:
     * Android/data/<package>/files/crash_logs/ (visible in a file manager) and the app's private files/crash_logs/.
     */
    private fun archiveReport(app: Context, stamp: String, text: String) {
        val name = "crash_" + stamp.replace(' ', '_').replace(':', '-') + ".txt"
        fun write(dir: File?) {
            try {
                if (dir == null) return
                dir.mkdirs()
                File(dir, name).writeText(text.take(120_000))
                // keep only the 10 newest
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }
            } catch (_: Throwable) {
            }
        }
        write(File(app.filesDir, "crash_logs"))
        write(try { app.getExternalFilesDir(null)?.let { File(it, "crash_logs") } } catch (_: Throwable) { null })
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

    private fun readRecentLogcat(lines: Int, timeoutMs: Long = 350L): String {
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
            readerThread.join(timeoutMs)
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
                        line.contains("signal", ignoreCase = true) ||
                        line.contains("libc", ignoreCase = true) ||
                        line.contains("DEBUG", ignoreCase = false) ||
                        line.contains("mpv", ignoreCase = true) ||
                        line.contains("SurfaceView", ignoreCase = true) ||
                        line.contains("SurfaceControl", ignoreCase = true) ||
                        line.contains("VideoPlayer", ignoreCase = true) ||
                        line.contains("com.example", ignoreCase = true) ||
                        line.contains("viaura", ignoreCase = true)
                }
                .toList()
                .takeLast(90)
                .joinToString("\n")
                .take(24_000)
        } catch (_: Throwable) {
            ""
        }
    }
}
