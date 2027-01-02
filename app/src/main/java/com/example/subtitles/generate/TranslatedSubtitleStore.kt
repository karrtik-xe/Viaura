package com.example.subtitles.generate

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Remembers AI-translated subtitles per video so they stay in the player until the user removes them.
 * Feature: Subtitle AI translation. Entry point: SubtitleBackgroundTasks.
 */
data class TranslatedSubtitleRecord(
    val videoKey: String,
    val filePath: String,
    val title: String,
    val languageLabel: String
)

object TranslatedSubtitleStore {
    private const val PREFS_NAME = "viaura_translated_subtitles_store"
    private const val KEY_RECORDS = "records_json"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getAll(context: Context): List<TranslatedSubtitleRecord> = try {
        val arr = JSONArray(prefs(context).getString(KEY_RECORDS, null) ?: "[]")
        (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let {
                TranslatedSubtitleRecord(
                    it.optString("videoKey"), it.optString("filePath"),
                    it.optString("title"), it.optString("languageLabel")
                )
            }
        }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun saveAll(context: Context, records: List<TranslatedSubtitleRecord>) {
        val arr = JSONArray()
        records.forEach {
            arr.put(
                JSONObject().put("videoKey", it.videoKey).put("filePath", it.filePath)
                    .put("title", it.title).put("languageLabel", it.languageLabel)
            )
        }
        prefs(context).edit().putString(KEY_RECORDS, arr.toString()).apply()
    }

    @Synchronized
    fun listAll(context: Context): List<TranslatedSubtitleRecord> {
        val all = getAll(context)
        val valid = all.filter { File(it.filePath).let { f -> f.isFile && f.length() > 0L } }
        if (valid.size != all.size) saveAll(context, valid)
        return valid
    }

    @Synchronized
    fun getForVideo(context: Context, videoKey: String): List<TranslatedSubtitleRecord> =
        getAll(context).filter { it.videoKey == videoKey && File(it.filePath).length() > 0L }

    @Synchronized
    fun save(context: Context, record: TranslatedSubtitleRecord) {
        saveAll(context, getAll(context).filterNot { it.videoKey == record.videoKey && it.title == record.title } + record)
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

    /** Called only when the user removes the track. */
    @Synchronized
    fun remove(context: Context, videoKey: String, title: String) {
        val (gone, keep) = getAll(context).partition { it.videoKey == videoKey && it.title.equals(title, ignoreCase = true) }
        gone.forEach { File(it.filePath).delete() }
        saveAll(context, keep)
    }
}
