package com.example.mediaserver

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object MediaServerStore {
    private const val PREFS_NAME = "viaura_media_servers_v1"
    private const val KEY_ACCOUNTS = "accounts_json"
    private const val KEY_ACTIVE_PREFIX = "active_account_"

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun prefs(context: Context): SharedPreferences =
        cachedPrefs ?: synchronized(this) {
            cachedPrefs ?: context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also {
                cachedPrefs = it
            }
        }

    @Synchronized
    fun getAccounts(context: Context, type: MediaServerType? = null): List<MediaServerAccount> {
        val p = prefs(context)
        val stored = p.getString(KEY_ACCOUNTS, "[]") ?: "[]"
        val raw = com.example.ai.ApiKeyCrypto.decryptSecret(stored)
        if (stored != "[]" && !com.example.ai.ApiKeyCrypto.isEncrypted(stored) && raw.isNotBlank()) {
            val migrated = com.example.ai.ApiKeyCrypto.encryptSecret(raw)
            if (com.example.ai.ApiKeyCrypto.isEncrypted(migrated)) {
                p.edit().putString(KEY_ACCOUNTS, migrated).apply()
            }
        }
        val list = ArrayList<MediaServerAccount>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val acc = MediaServerAccount.fromJson(obj) ?: continue
                if (type == null || acc.type == type) list.add(acc)
            }
        }
        return list.sortedByDescending { it.lastConnectedMs }
    }

    @Synchronized
    fun saveAccount(context: Context, account: MediaServerAccount, makeActive: Boolean = true) {
        val all = getAccounts(context, null).toMutableList()
        val idx = all.indexOfFirst { it.id == account.id || (it.type == account.type && it.serverUrl.equals(account.serverUrl, true)) }
        val updated = account.copy(lastConnectedMs = System.currentTimeMillis())
        if (idx >= 0) {
            all[idx] = updated
        } else {
            all.add(0, updated)
        }
        writeAccounts(context, all)
        if (makeActive) {
            setActiveAccountId(context, updated.type, updated.id)
        }
        _version.value++
    }

    @Synchronized
    fun removeAccount(context: Context, accountId: String) {
        val all = getAccounts(context, null).toMutableList()
        val target = all.firstOrNull { it.id == accountId }
        all.removeAll { it.id == accountId }
        writeAccounts(context, all)
        if (target != null && getActiveAccountId(context, target.type) == accountId) {
            val next = all.firstOrNull { it.type == target.type }?.id
            setActiveAccountId(context, target.type, next)
        }
        _version.value++
    }

    fun getActiveAccountId(context: Context, type: MediaServerType): String? =
        prefs(context).getString(KEY_ACTIVE_PREFIX + type.id, null)?.takeIf { it.isNotBlank() }

    fun setActiveAccountId(context: Context, type: MediaServerType, accountId: String?) {
        val ed = prefs(context).edit()
        if (accountId.isNullOrBlank()) ed.remove(KEY_ACTIVE_PREFIX + type.id)
        else ed.putString(KEY_ACTIVE_PREFIX + type.id, accountId)
        ed.apply()
        _version.value++
    }

    fun getActiveAccount(context: Context, type: MediaServerType): MediaServerAccount? {
        val list = getAccounts(context, type)
        if (list.isEmpty()) return null
        val activeId = getActiveAccountId(context, type)
        return list.firstOrNull { it.id == activeId } ?: list.firstOrNull()
    }

    private fun writeAccounts(context: Context, list: List<MediaServerAccount>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_ACCOUNTS, com.example.ai.ApiKeyCrypto.encryptSecret(arr.toString())).apply()
    }

    fun getOrCreateDeviceId(context: Context): String {
        val p = prefs(context)
        val existing = p.getString("viaura_device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = "viaura-" + java.util.UUID.randomUUID().toString().take(12)
        p.edit().putString("viaura_device_id", created).apply()
        return created
    }

    fun savePendingPlexPin(context: Context, pin: PlexPinChallenge?) {
        val ed = prefs(context).edit()
        if (pin == null) {
            ed.remove("pending_plex_pin_id").remove("pending_plex_pin_code").remove("pending_plex_pin_url")
        } else {
            ed.putLong("pending_plex_pin_id", pin.pinId)
                .putString("pending_plex_pin_code", pin.code)
                .putString("pending_plex_pin_url", pin.authUrl)
        }
        ed.apply()
    }

    fun loadPendingPlexPin(context: Context): PlexPinChallenge? {
        val p = prefs(context)
        val id = p.getLong("pending_plex_pin_id", 0L)
        val code = p.getString("pending_plex_pin_code", null)
        val url = p.getString("pending_plex_pin_url", null) ?: "https://plex.tv/link"
        return if (id > 0L && !code.isNullOrBlank()) PlexPinChallenge(id, code, url) else null
    }

    fun savePendingPlexToken(context: Context, token: String?) {
        val ed = prefs(context).edit()
        if (token.isNullOrBlank()) ed.remove("pending_plex_auth_token")
        else ed.putString("pending_plex_auth_token", com.example.ai.ApiKeyCrypto.encryptSecret(token))
        ed.apply()
    }

    fun loadPendingPlexToken(context: Context): String? {
        val p = prefs(context)
        val stored = p.getString("pending_plex_auth_token", null)?.takeIf { it.isNotBlank() } ?: return null
        val plain = com.example.ai.ApiKeyCrypto.decryptSecret(stored)
        if (!com.example.ai.ApiKeyCrypto.isEncrypted(stored) && plain.isNotBlank()) {
            val enc = com.example.ai.ApiKeyCrypto.encryptSecret(plain)
            if (com.example.ai.ApiKeyCrypto.isEncrypted(enc)) p.edit().putString("pending_plex_auth_token", enc).apply()
        }
        return plain.takeIf { it.isNotBlank() }
    }
}
