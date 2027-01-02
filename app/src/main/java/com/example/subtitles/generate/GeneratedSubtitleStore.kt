package com.example.subtitles.generate

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistent SharedPreferences store keeping generated tinyasr subtitle records per video
 * so generated subtitles stay inside "Generated Subtitles" across video exit & reopen,
 * and can be cleanly removed by swipe-to-delete or replaced by re-transcribing.
 * Feature: Generate Subtitles (On-Device ASR). Entry point: VideoPlayerTrackAndSubtitleMemory.
 * Documented in: brain/categories/subtitles.md.
 */
data class GeneratedSubtitleRecord(
    val videoKey: String,
    val filePath: String,
    val originalName: String,
    val languageLabel: String,
    val cueCount: Int,
    val createdAtMs: Long
)

object GeneratedSubtitleStore {
    private const val PREFS_NAME = "viaura_generated_subtitles_store"
    private const val KEY_RECORDS = "records_json"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun buildVideoKey(
        path: String?,
        videoId: Long,
        uriString: String?,
        title: String?
    ): String {
        val cleanPath = path?.trim().orEmpty()
        if (cleanPath.isNotBlank() && !cleanPath.startsWith("content://")) {
            return "path:${cleanPath.lowercase()}"
        }
        val cleanUri = uriString?.trim().orEmpty()
        if (cleanUri.isNotBlank()) {
            return "uri:$cleanUri"
        }
        if (videoId > 0L) {
            return "id:$videoId"
        }
        return "title:${title?.trim().orEmpty().lowercase()}"
    }

    private fun matchesVideo(
        rec: GeneratedSubtitleRecord,
        key: String,
        path: String?,
        title: String?
    ): Boolean {
        if (rec.videoKey == key) return true
        val fileName = File(rec.filePath).nameWithoutExtension.replace(Regex("^\\[Audio [^\\]]*]\\s*"), "")
        val titleBase = title?.substringAfterLast('/')?.substringBeforeLast('.')?.trim().orEmpty()
        val pathBase = path?.substringAfterLast('/')?.substringBeforeLast('.')?.trim().orEmpty()
        if (titleBase.isNotBlank() && fileName.equals(titleBase, ignoreCase = true)) return true
        if (pathBase.isNotBlank() && fileName.equals(pathBase, ignoreCase = true)) return true
        return false
    }

    @Synchronized
    fun getAll(context: Context): List<GeneratedSubtitleRecord> {
        val raw = prefs(context).getString(KEY_RECORDS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val path = obj.optString("filePath")
                    if (path.isBlank()) continue
                    add(
                        GeneratedSubtitleRecord(
                            videoKey = obj.optString("videoKey"),
                            filePath = path,
                            originalName = obj.optString("originalName"),
                            languageLabel = obj.optString("languageLabel"),
                            cueCount = obj.optInt("cueCount", 0),
                            createdAtMs = obj.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @Synchronized
    private fun saveAll(context: Context, records: List<GeneratedSubtitleRecord>) {
        val arr = JSONArray()
        for (r in records) {
            arr.put(
                JSONObject().apply {
                    put("videoKey", r.videoKey)
                    put("filePath", r.filePath)
                    put("originalName", r.originalName)
                    put("languageLabel", r.languageLabel)
                    put("cueCount", r.cueCount)
                    put("createdAtMs", r.createdAtMs)
                }
            )
        }
        prefs(context).edit().putString(KEY_RECORDS, arr.toString()).apply()
    }

    @Synchronized
    fun getForVideo(
        context: Context,
        path: String?,
        videoId: Long,
        uriString: String?,
        title: String?
    ): List<GeneratedSubtitleRecord> {
        val key = buildVideoKey(path, videoId, uriString, title)
        val all = getAll(context)
        val valid = all.filter { File(it.filePath).let { f -> f.isFile && f.length() > 16L } }
        if (valid.size != all.size) {
            saveAll(context, valid)
        }
        return valid.filter { matchesVideo(it, key, path, title) }
    }

    @Synchronized
    fun listAll(context: Context): List<GeneratedSubtitleRecord> {
        val all = getAll(context)
        val valid = all.filter { File(it.filePath).let { f -> f.isFile && f.length() > 16L } }
        if (valid.size != all.size) saveAll(context, valid)
        return valid.sortedByDescending { it.createdAtMs }
    }

    @Synchronized
    fun removeByFilePath(context: Context, filePath: String) {
        val (gone, keep) = getAll(context).partition { it.filePath.equals(filePath, ignoreCase = true) }
        gone.forEach { runCatching { File(it.filePath).delete() } }
        runCatching { File(filePath).delete() }
        saveAll(context, keep)
    }

    @Synchronized
    fun clearAll(context: Context) {
        getAll(context).forEach { runCatching { File(it.filePath).delete() } }
        saveAll(context, emptyList())
    }

    @Synchronized
    fun save(context: Context, record: GeneratedSubtitleRecord) {
        val updated = getAll(context).filterNot {
            it.videoKey == record.videoKey && it.filePath.equals(record.filePath, ignoreCase = true)
        } + record
        saveAll(context, updated)
    }

    @Synchronized
    fun removeByPathOrName(
        context: Context,
        filePath: String?,
        originalName: String?,
        deleteFile: Boolean = true
    ) {
        val all = getAll(context)
        val keep = ArrayList<GeneratedSubtitleRecord>(all.size)
        for (rec in all) {
            val pathMatch = !filePath.isNullOrBlank() && rec.filePath.equals(filePath, ignoreCase = true)
            val nameMatch = !originalName.isNullOrBlank() && (
                rec.originalName.equals(originalName, ignoreCase = true) ||
                    File(rec.filePath).name.equals(originalName, ignoreCase = true) ||
                    File(rec.filePath).nameWithoutExtension.equals(originalName.substringBeforeLast('.'), ignoreCase = true)
                )
            if (pathMatch || nameMatch) {
                if (deleteFile) {
                    try { File(rec.filePath).delete() } catch (_: Throwable) {}
                }
            } else {
                keep.add(rec)
            }
        }
        saveAll(context, keep)
    }
}
