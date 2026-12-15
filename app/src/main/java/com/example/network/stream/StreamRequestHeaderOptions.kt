package com.example.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-stream HTTP options handed to the player right before a stream is opened. The player calls [forUrl];
 * null means "no special options" (keeps the app's normal User-Agent).
 */
object StreamRequestOptions {
    data class Options(
        val userAgent: String?,
        val referrer: String?,
        val headerFields: String?,
        val extraHeaders: Map<String, String> = emptyMap()
    )

    fun forUrl(url: String): Options? {
        val m = StreamEntryStore.get(url) ?: return null
        val ua = m.userAgent?.takeIf { it.isNotBlank() }
        val ref = m.referrer?.takeIf { it.isNotBlank() }
        val cleanHeaders = m.extraHeaders.filter { it.key.isNotBlank() && it.value.isNotBlank() }
        val fields = cleanHeaders.entries
            .joinToString(",") { "${it.key}: ${it.value}" }
            .takeIf { it.isNotBlank() }
        if (ua == null && ref == null && fields == null) return null
        return Options(ua, ref, fields, cleanHeaders)
    }
}
