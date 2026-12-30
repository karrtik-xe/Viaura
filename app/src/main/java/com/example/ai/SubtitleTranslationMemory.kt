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
internal object SubtitleTranslationMemory {
    private const val DIR = "translation_memory"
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

    fun open(context: Context, sourceLang: String, targetLang: String, prompt: String): Store {
        val key = MessageDigest.getInstance("SHA-256")
            .digest("$sourceLang|$targetLang|${prompt.trim()}".toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        return Store(File(dir, "$key.jsonl"))
    }

    fun clear(context: Context) {
        File(context.filesDir, DIR).deleteRecursively()
    }
}
