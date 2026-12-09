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
        val raw = prefs(context).getString(KEY_ACCOUNTS, "[]") ?: "[]"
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
        prefs(context).edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    fun getOrCreateDeviceId(context: Context): String {
        val p = prefs(context)
        val existing = p.getString("viaura_device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = "viaura-" + java.util.UUID.randomUUID().toString().take(12)
        p.edit().putString("viaura_device_id", created).apply()
        return created
    }
}
