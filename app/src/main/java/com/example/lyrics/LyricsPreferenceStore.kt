package com.example.preferences

import android.content.Context
import android.content.SharedPreferences

/** Small lyrics-only preference surface matching the reference repository's contract. */
class AudioPreferences(context: Context) {
    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences("viaura_audio_preferences", Context.MODE_PRIVATE)

    val lyricsAutoFetchOnline = BooleanPreference(preferences, "lyrics_auto_fetch_online", true)
    val paxsenixApiKey = StringPreference(preferences, "paxsenix_api_key", "", encrypted = true)

    class BooleanPreference internal constructor(
        private val preferences: SharedPreferences,
        private val key: String,
        private val defaultValue: Boolean
    ) {
        fun get(): Boolean = preferences.getBoolean(key, defaultValue)
        fun set(value: Boolean) { preferences.edit().putBoolean(key, value).apply() }
    }

    class StringPreference internal constructor(
        private val preferences: SharedPreferences,
        private val key: String,
        private val defaultValue: String,
        private val encrypted: Boolean = false
    ) {
        fun get(): String {
            val stored = preferences.getString(key, defaultValue) ?: defaultValue
            if (!encrypted || stored.isBlank()) return stored
            val plain = com.example.ai.ApiKeyCrypto.decryptSecret(stored)
            if (!com.example.ai.ApiKeyCrypto.isEncrypted(stored) && plain.isNotBlank()) {
                val enc = com.example.ai.ApiKeyCrypto.encryptSecret(plain)
                if (com.example.ai.ApiKeyCrypto.isEncrypted(enc)) {
                    preferences.edit().putString(key, enc).apply()
                }
            }
            return plain
        }
        fun set(value: String) {
            val out = if (!encrypted || value.isBlank()) value else com.example.ai.ApiKeyCrypto.encryptSecret(value)
            preferences.edit().putString(key, out).apply()
        }
    }
}
