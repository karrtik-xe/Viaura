package com.example.ai

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Line-level translation memory for AI subtitle translation (feature: AI subtitle translate).
 * One append-only JSONL file per source language + target language + custom prompt.
 * Entry point: [SubtitleTranslationService.translateFile]. See brain/categories.
 */
internal data class CachedSubtitleMemoryEntry(
    val key: String,
    val sourceLang: String,
    val targetLang: String,
    val entryCount: Int,
    val sizeBytes: Long,
    val updatedAtMs: Long
)

internal object SubtitleTranslationMemory {
    private const val DIR = "translation_memory"
    private const val INDEX_FILE = "index.json"
    private const val MAX_BYTES = 4L * 1024 * 1024

    /** Short description of the last run, shown in the "Translated" notification. */
    @Volatile var lastRunSummary: String = ""

    class Store(private val file: File) {
        private val map = LinkedHashMap<String, String>()

        init {
            if (file.isFile) file.forEachLine { row ->
                runCatching {
                    val o = JSONObject(row)
                    map[o.getString("s")] = o.getString("t")
                }
            }
        }

        fun get(line: String): String? = map[line]

        @Synchronized
        fun put(pairs: List<Pair<String, String>>) {
            pairs.forEach { (s, t) -> map[s] = t }
            runCatching {
                file.appendText(pairs.joinToString("") { (s, t) -> row(s, t) })
                if (file.length() > MAX_BYTES) {
                    // keep the newest half
                    file.writeText(map.entries.toList().takeLast(map.size / 2).joinToString("") { row(it.key, it.value) })
                }
            }
        }

        private fun row(s: String, t: String) = JSONObject().put("s", s).put("t", t).toString() + "\n"
    }

    private fun indexFile(context: Context): File = File(File(context.filesDir, DIR), INDEX_FILE)

    private fun readMeta(context: Context): JSONObject = runCatching {
        val f = indexFile(context)
        if (f.isFile) JSONObject(f.readText(Charsets.UTF_8)) else JSONObject()
    }.getOrDefault(JSONObject())

    private fun writeMeta(context: Context, meta: JSONObject) {
        runCatching {
            val dir = File(context.filesDir, DIR).apply { mkdirs() }
            File(dir, INDEX_FILE).writeText(meta.toString(), Charsets.UTF_8)
        }
    }

    fun open(context: Context, sourceLang: String, targetLang: String, prompt: String): Store {
        val key = MessageDigest.getInstance("SHA-256")
            .digest("$sourceLang|$targetLang|${prompt.trim()}".toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val meta = readMeta(context)
        meta.put(key, JSONObject().put("src", sourceLang).put("dst", targetLang))
        writeMeta(context, meta)
        return Store(File(dir, "$key.jsonl"))
    }

    fun listEntries(context: Context): List<CachedSubtitleMemoryEntry> {
        val dir = File(context.filesDir, DIR)
        if (!dir.isDirectory) return emptyList()
        val meta = readMeta(context)
        return dir.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "jsonl" && it.length() > 0L }
            .map { file ->
                val key = file.nameWithoutExtension
                val m = meta.optJSONObject(key)
                val count = runCatching { file.useLines { it.count() } }.getOrDefault(0)
                CachedSubtitleMemoryEntry(
                    key = key,
                    sourceLang = m?.optString("src").orEmpty().ifBlank { "auto" },
                    targetLang = m?.optString("dst").orEmpty().ifBlank { key.take(6) },
                    entryCount = count,
                    sizeBytes = file.length(),
                    updatedAtMs = file.lastModified()
                )
            }
            .sortedByDescending { it.updatedAtMs }
    }

    fun deleteEntry(context: Context, key: String) {
        val dir = File(context.filesDir, DIR)
        runCatching { File(dir, "$key.jsonl").delete() }
        val meta = readMeta(context)
        meta.remove(key)
        writeMeta(context, meta)
    }

    fun clear(context: Context) {
        File(context.filesDir, DIR).deleteRecursively()
    }
}
