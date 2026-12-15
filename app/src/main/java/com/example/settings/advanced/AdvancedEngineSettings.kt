package com.example.ui.state

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.example.util.PlaybackHistoryManager
import com.example.util.ViauraSettingsXmlManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Settings Dashboard > Advanced: auto backup, data and cache cleaning, and debug logging.
 */
object AdvancedEngineSettings {
    private const val TAG = "AdvancedEngine"
    private const val PREFS = "viaura_advanced_engine_prefs"
    private const val K_AUTO_BACKUP = "auto_backup_enabled"
    private const val K_AUTO_BACKUP_DIR = "auto_backup_dir"
    private const val K_AUTO_BACKUP_TIME = "auto_backup_last_time"
    private const val K_RECENT = "recently_played_enabled"
    private const val K_VERBOSE = "verbose_logging"
    private const val K_LOG_MB = "debug_log_size_mb"

    private fun prefs(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------------- simple options ----------------
    fun autoBackupEnabled(c: Context) = prefs(c).getBoolean(K_AUTO_BACKUP, false)
    fun setAutoBackupEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean(K_AUTO_BACKUP, v).apply()
    fun autoBackupDir(c: Context): String = prefs(c).getString(K_AUTO_BACKUP_DIR, "").orEmpty()
    fun setAutoBackupDir(c: Context, v: String) = prefs(c).edit().putString(K_AUTO_BACKUP_DIR, v).apply()
    fun lastAutoBackupTime(c: Context) = prefs(c).getLong(K_AUTO_BACKUP_TIME, 0L)

    /** Read on every video open / progress save: SharedPreferences answers from memory. */
    fun recentlyPlayedEnabled(c: Context) = prefs(c).getBoolean(K_RECENT, true)
    fun setRecentlyPlayedEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean(K_RECENT, v).apply()

    fun verboseLogging(c: Context) = prefs(c).getBoolean(K_VERBOSE, false)
    fun setVerboseLogging(c: Context, v: Boolean) = prefs(c).edit().putBoolean(K_VERBOSE, v).apply()
    fun logSizeMb(c: Context) = prefs(c).getInt(K_LOG_MB, 3).coerceIn(1, 20)
    fun setLogSizeMb(c: Context, v: Int) = prefs(c).edit().putInt(K_LOG_MB, v.coerceIn(1, 20)).apply()

    // ---------------- data & cache ----------------
    fun clearPlaybackHistory(c: Context) {
        PlaybackHistoryManager.clearAllHistory(c)
    }

    fun clearThumbnailCache(c: Context): Long {
        var freed = 0L
        try { com.example.ui.components.ThumbnailCache.memoryCache.evictAll() } catch (_: Throwable) {}
        for (dir in listOf(File(c.filesDir, "thumbnails"), File(c.cacheDir, "video_thumbnail_cache"))) {
            freed += deleteContents(dir)
        }
        return freed
    }

    fun clearFontsCache(c: Context): Long {
        com.example.player.SubtitleFontManager.clearVideoEmbeddedFonts()
        // the font index that libass / fontconfig built; it is rebuilt by itself the next time a subtitle is shown
        return deleteContents(File(c.cacheDir, "fontconfig-cache"))
    }

    private fun deleteContents(dir: File): Long {
        var size = 0L
        try {
            dir.walkBottomUp().forEach { f ->
                if (f == dir) return@forEach
                if (f.isFile) size += f.length()
                f.delete()
            }
        } catch (_: Throwable) {}
        return size
    }

    // ---------------- logs ----------------
    /** Saves the last [logSizeMb] MB of this app's own log (app + mpv) to Downloads and returns the file name, or null. */
    fun dumpLogs(c: Context): String? {
        return try {
            val limit = logSizeMb(c) * 1024L * 1024L
            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime", "--pid=" + android.os.Process.myPid()))
            val lines = ArrayDeque<String>()
            var bytes = 0L
            proc.inputStream.bufferedReader().useLines { seq ->
                for (l in seq) {
                    lines.addLast(l)
                    bytes += l.length + 1
                    while (bytes > limit && lines.isNotEmpty()) bytes -= lines.removeFirst().length + 1
                }
            }
            try { proc.destroy() } catch (_: Throwable) {}
            val header = buildString {
                append("Viaura debug log\n")
                append("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
                append("Verbose logging: ${verboseLogging(c)}\n\n")
            }
            val name = "Viaura_log_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".txt"
            val data = (header + lines.joinToString("\n")).toByteArray(Charsets.UTF_8)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Viaura")
                }
                val uri = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
                c.contentResolver.openOutputStream(uri)?.use { it.write(data) } ?: return null
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Viaura").apply { mkdirs() }
                File(dir, name).writeBytes(data)
            }
            name
        } catch (t: Throwable) {
            Log.w(TAG, "log dump failed", t)
            null
        }
    }

    // ---------------- automatic backup ----------------
    private val backupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var backupJob: Job? = null

    /** Called whenever settings are saved: a few seconds after the last change the settings file is written to the chosen folder. */
    fun scheduleAutoBackup(context: Context, state: UiState) {
        val app = context.applicationContext
        if (!autoBackupEnabled(app)) return
        val dir = autoBackupDir(app)
        if (dir.isBlank()) return
        backupJob?.cancel()
        backupJob = backupScope.launch {
            delay(4_000L)
            runAutoBackup(app, state)
        }
    }

    fun runAutoBackup(context: Context, state: UiState): Result<File> {
        val app = context.applicationContext
        val dir = autoBackupDir(app)
        if (dir.isBlank()) return Result.failure(IllegalStateException("No backup folder is chosen"))
        val r = ViauraSettingsXmlManager.exportSettingsToFile(app, state, File(dir))
        if (r.isSuccess) prefs(app).edit().putLong(K_AUTO_BACKUP_TIME, System.currentTimeMillis()).apply()
        return r
    }
}
