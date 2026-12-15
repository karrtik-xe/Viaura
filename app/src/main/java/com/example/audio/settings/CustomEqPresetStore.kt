package com.example.player

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CustomEqPreset(
    val id: String,
    val name: String,
    val gains5: List<Float>,
    val gains10: List<Float>,
    val use10Band: Boolean
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("use10Band", use10Band)
        put("g5", JSONArray(gains5.map { it.toDouble() }))
        put("g10", JSONArray(gains10.map { it.toDouble() }))
    }

    companion object {
        fun fromJson(o: JSONObject): CustomEqPreset? {
            val id = o.optString("id")
            val name = o.optString("name")
            if (id.isBlank() || name.isBlank()) return null
            val g5Arr = o.optJSONArray("g5")
            val g10Arr = o.optJSONArray("g10")
            val g5 = if (g5Arr != null && g5Arr.length() == 5) {
                List(5) { g5Arr.optDouble(it, 0.0).toFloat().coerceIn(-12f, 12f) }
            } else listOf(0f, 0f, 0f, 0f, 0f)
            val g10 = if (g10Arr != null && g10Arr.length() == 10) {
                List(10) { g10Arr.optDouble(it, 0.0).toFloat().coerceIn(-12f, 12f) }
            } else CustomEqStore.upsample5To10(g5)
            return CustomEqPreset(
                id = id,
                name = name,
                gains5 = g5,
                gains10 = g10,
                use10Band = o.optBoolean("use10Band", false)
            )
        }
    }
}

data class SavedEqState(
    val enabled: Boolean = false,
    val presetId: String = EqualizerPreset.FLAT.id,
    val use10Band: Boolean = false,
    val gains5: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val gains10: List<Float> = List(10) { 0f },
    val volumeBoostDb: Float = 0f
)

object CustomEqStore {
    private const val PREFS_NAME = "viaura_custom_eq_v1"
    private const val KEY_PRESETS = "custom_presets"
    private const val KEY_STATE = "active_eq_state"

    val TEN_BAND_FREQS = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val TEN_BAND_LABELS = listOf("31Hz", "62Hz", "125Hz", "250Hz", "500Hz", "1kHz", "2kHz", "4kHz", "8kHz", "16kHz")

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

    fun upsample5To10(g5: List<Float>): List<Float> {
        val a = g5.getOrElse(0) { 0f }
        val b = g5.getOrElse(1) { 0f }
        val c = g5.getOrElse(2) { 0f }
        val d = g5.getOrElse(3) { 0f }
        val e = g5.getOrElse(4) { 0f }
        return listOf(a, a, (a + b) / 2f, b, (b + c) / 2f, c, (c + d) / 2f, d, (d + e) / 2f, e)
    }

    fun downsample10To5(g10: List<Float>): List<Float> {
        fun g(i: Int) = g10.getOrElse(i) { 0f }
        return listOf(
            (g(0) + g(1)) / 2f,
            (g(2) + g(3)) / 2f,
            (g(4) + g(5)) / 2f,
            (g(6) + g(7)) / 2f,
            (g(8) + g(9)) / 2f
        )
    }

    fun getCustomPresets(context: Context): List<CustomEqPreset> {
        val raw = prefs(context).getString(KEY_PRESETS, "[]") ?: "[]"
        val out = ArrayList<CustomEqPreset>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                CustomEqPreset.fromJson(obj)?.let { out.add(it) }
            }
        }
        return out
    }

    fun saveCustomPreset(
        context: Context,
        name: String,
        gains5: List<Float>,
        gains10: List<Float>,
        use10Band: Boolean
    ): CustomEqPreset {
        val cleanName = name.trim().ifBlank { "Custom" }
        val list = getCustomPresets(context).toMutableList()
        val existingIdx = list.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
        val preset = CustomEqPreset(
            id = if (existingIdx >= 0) list[existingIdx].id else "custom_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            gains5 = gains5.take(5).let { if (it.size == 5) it else listOf(0f, 0f, 0f, 0f, 0f) },
            gains10 = gains10.take(10).let { if (it.size == 10) it else upsample5To10(gains5) },
            use10Band = use10Band
        )
        if (existingIdx >= 0) list[existingIdx] = preset else list.add(0, preset)
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_PRESETS, arr.toString()).apply()
        _version.value++
        return preset
    }

    fun deleteCustomPreset(context: Context, id: String) {
        val list = getCustomPresets(context).filterNot { it.id == id }
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_PRESETS, arr.toString()).apply()
        _version.value++
    }

    fun loadState(context: Context): SavedEqState {
        val raw = prefs(context).getString(KEY_STATE, null) ?: return SavedEqState()
        return runCatching {
            val o = JSONObject(raw)
            val g5Arr = o.optJSONArray("g5")
            val g10Arr = o.optJSONArray("g10")
            val g5 = if (g5Arr != null && g5Arr.length() == 5) {
                List(5) { g5Arr.optDouble(it, 0.0).toFloat().coerceIn(-12f, 12f) }
            } else listOf(0f, 0f, 0f, 0f, 0f)
            val g10 = if (g10Arr != null && g10Arr.length() == 10) {
                List(10) { g10Arr.optDouble(it, 0.0).toFloat().coerceIn(-12f, 12f) }
            } else upsample5To10(g5)
            SavedEqState(
                enabled = o.optBoolean("enabled", false),
                presetId = o.optString("presetId", EqualizerPreset.FLAT.id),
                use10Band = o.optBoolean("use10Band", false),
                gains5 = g5,
                gains10 = g10,
                volumeBoostDb = o.optDouble("boostDb", 0.0).toFloat().coerceIn(0f, 10f)
            )
        }.getOrDefault(SavedEqState())
    }

    fun saveState(context: Context, state: SavedEqState) {
        val o = JSONObject().apply {
            put("enabled", state.enabled)
            put("presetId", state.presetId)
            put("use10Band", state.use10Band)
            put("g5", JSONArray(state.gains5.map { it.toDouble() }))
            put("g10", JSONArray(state.gains10.map { it.toDouble() }))
            put("boostDb", state.volumeBoostDb.toDouble())
        }
        prefs(context).edit().putString(KEY_STATE, o.toString()).apply()
    }
}
