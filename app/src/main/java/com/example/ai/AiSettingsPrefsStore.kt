package com.example.ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.content.SharedPreferences

/**
 * All persisted state for Settings > Advanced > AI Features.
 * Kept as its own SharedPreferences file (separate from the main PlayerSettings blob)
 * so this feature can't accidentally corrupt/collide with the existing settings JSON,
 * and so it is intentionally left out of Export/Import Settings XML (the API key must
 * never be written into a shareable XML file).
 */
data class AiFeaturesSettings(
    val aiFeaturesEnabled: Boolean = false,
    val providerId: String = AiProvider.DEFAULT.id,
    val customBaseUrl: String = "",
    val hasApiKey: Boolean = false,
    val selectedModelId: String = "",
    val discoveredModelIds: List<String> = emptyList(),
    val autoSelectBestModel: Boolean = true,

    val subFeaturesEnabled: Boolean = false,
    val subtitleTranslateEnabled: Boolean = false,
    val mangaTranslateEnabled: Boolean = false,
    val mangaTargetLanguageCode: String = "hi",
    val mangaCustomPrompt: String = "",
    val mangaFontId: String = MangaFontStyle.APP.id,
    val mangaMatchOriginalSize: Boolean = true,
    val mangaTextScale: Float = 1f,
    val bulkRenameEnabled: Boolean = false,
    val sourceLanguageCode: String = "auto",
    val translateLanguageCode: String = "hi",
    val customPrompt: String = "",

    // Read-only here: written by the dedicated functions below, never by save().
    val hasAntigravityCli: Boolean = false,
    val antigravitySignedIn: Boolean = false,
    val antigravityCliVersion: String = "",
    val antigravityName: String = "",
    val antigravityEmail: String = "",
    val antigravityTier: String = ""
) {
    val provider: AiProvider get() = AiProvider.fromId(providerId)

    /** Translate is only allowed once a cloud model is actually selected and API key is present. */
    val hasUsableModel: Boolean
        get() = if (provider == AiProvider.ANTIGRAVITY) isAntigravityConnected
        else selectedModelId.isNotBlank() && hasApiKey

    val isAntigravityConnected: Boolean
        get() = hasAntigravityCli &&
            (antigravitySignedIn || antigravityEmail.isNotBlank() || antigravityName.isNotBlank())
}

/** Built-in fonts for translated manga text; an uploaded font is stored as "file:<name>". */
enum class MangaFontStyle(val id: String, val label: String) {
    APP("app", "App font"),
    COMIC("comic", "Comic"),
    CLEAN("clean", "Clean"),
    SERIF("serif", "Serif");

    companion object {
        private const val FILE_PREFIX = "file:"
        fun fromId(id: String?): MangaFontStyle = entries.firstOrNull { it.id == id } ?: APP
        fun uploadedId(fileName: String): String = FILE_PREFIX + fileName
        fun uploadedName(id: String): String? = if (id.startsWith(FILE_PREFIX)) id.removePrefix(FILE_PREFIX) else null
    }
}

data class MangaLetteringStyle(val fontId: String, val textScale: Float, val matchOriginalSize: Boolean)

object AiFeaturesSettingsStore {
    /** Live copy of the "Enable AI Features" switch, so AI buttons hide or show at once. */
    var masterState by androidx.compose.runtime.mutableStateOf<Boolean?>(null)
        private set

    private const val PREF = "viaura_ai_features_settings"

    private object Keys {
        const val AI_ENABLED = "ai_features_enabled"
        const val PROVIDER_ID = "provider_id"
        const val CUSTOM_BASE_URL = "custom_base_url"
        const val API_KEY_ENC = "api_key_enc"
        const val SELECTED_MODEL = "selected_model_id"
        const val DISCOVERED_MODELS = "discovered_model_ids"
        const val AUTO_SELECT_BEST_MODEL = "auto_select_best_model"

        const val SUB_FEATURES_ENABLED = "sub_features_enabled"
        const val SUBTITLE_TRANSLATE = "subtitle_translate_enabled"
        const val MANGA_TRANSLATE = "manga_translate_enabled"
        const val MANGA_TRANSLATE_LANG = "manga_translate_language_code"
        const val MANGA_CUSTOM_PROMPT = "manga_custom_prompt"
        const val MANGA_FONT = "manga_font_id"
        const val MANGA_TEXT_SCALE = "manga_text_scale"
        const val MANGA_MATCH_SIZE = "manga_match_original_size"
        const val BULK_RENAME = "bulk_rename_enabled"
        const val SOURCE_LANG = "source_language_code"
        const val TRANSLATE_LANG = "translate_language_code"
        const val CUSTOM_PROMPT = "custom_prompt"
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun load(context: Context): AiFeaturesSettings {
        val p = prefs(context)
        val encKey = p.getString(Keys.API_KEY_ENC, null)
        return AiFeaturesSettings(
            aiFeaturesEnabled = p.getBoolean(Keys.AI_ENABLED, false),
            providerId = p.getString(Keys.PROVIDER_ID, AiProvider.DEFAULT.id) ?: AiProvider.DEFAULT.id,
            customBaseUrl = p.getString(Keys.CUSTOM_BASE_URL, "") ?: "",
            hasApiKey = !encKey.isNullOrBlank(),
            selectedModelId = p.getString(Keys.SELECTED_MODEL, "") ?: "",
            discoveredModelIds = (p.getString(Keys.DISCOVERED_MODELS, "") ?: "")
                .split("\u0001").filter { it.isNotBlank() },
            autoSelectBestModel = p.getBoolean(Keys.AUTO_SELECT_BEST_MODEL, true),
            subFeaturesEnabled = p.getBoolean(Keys.SUB_FEATURES_ENABLED, false),
            subtitleTranslateEnabled = p.getBoolean(Keys.SUBTITLE_TRANSLATE, false),
            mangaTranslateEnabled = p.getBoolean(Keys.MANGA_TRANSLATE, false),
            mangaTargetLanguageCode = p.getString(Keys.MANGA_TRANSLATE_LANG, "hi") ?: "hi",
            mangaCustomPrompt = p.getString(Keys.MANGA_CUSTOM_PROMPT, "") ?: "",
            mangaFontId = p.getString(Keys.MANGA_FONT, null) ?: MangaFontStyle.APP.id,
            mangaMatchOriginalSize = p.getBoolean(Keys.MANGA_MATCH_SIZE, true),
            mangaTextScale = p.getFloat(Keys.MANGA_TEXT_SCALE, 1f),
            bulkRenameEnabled = p.getBoolean(Keys.BULK_RENAME, false),
            sourceLanguageCode = p.getString(Keys.SOURCE_LANG, "auto") ?: "auto",
            translateLanguageCode = p.getString(Keys.TRANSLATE_LANG, "hi") ?: "hi",
            customPrompt = p.getString(Keys.CUSTOM_PROMPT, "") ?: "",
            hasAntigravityCli = AntigravityCliManager.isInstalled(context),
            antigravitySignedIn = p.getBoolean("antigravity_signed_in", false),
            antigravityCliVersion = p.getString("antigravity_cli_version", "") ?: "",
            antigravityName = p.getString("antigravity_name", "") ?: "",
            antigravityEmail = p.getString("antigravity_email", "") ?: "",
            antigravityTier = p.getString("antigravity_tier", "") ?: ""
        )
    }

    fun loadMangaStyle(context: Context): MangaLetteringStyle {
        val p = prefs(context)
        return MangaLetteringStyle(
            p.getString(Keys.MANGA_FONT, null) ?: MangaFontStyle.APP.id,
            p.getFloat(Keys.MANGA_TEXT_SCALE, 1f).coerceIn(0.6f, 1.4f),
            p.getBoolean(Keys.MANGA_MATCH_SIZE, true)
        )
    }

    fun save(context: Context, settings: AiFeaturesSettings) {
        masterState = settings.aiFeaturesEnabled
        prefs(context).edit().apply {
            putBoolean(Keys.AI_ENABLED, settings.aiFeaturesEnabled)
            putString(Keys.PROVIDER_ID, settings.providerId)
            putString(Keys.CUSTOM_BASE_URL, settings.customBaseUrl)
            putString(Keys.SELECTED_MODEL, settings.selectedModelId)
            putString(Keys.DISCOVERED_MODELS, settings.discoveredModelIds.joinToString("\u0001"))
            putBoolean(Keys.AUTO_SELECT_BEST_MODEL, settings.autoSelectBestModel)
            putBoolean(Keys.SUB_FEATURES_ENABLED, settings.subFeaturesEnabled)
            putBoolean(Keys.SUBTITLE_TRANSLATE, settings.subtitleTranslateEnabled)
            putBoolean(Keys.MANGA_TRANSLATE, settings.mangaTranslateEnabled)
            putString(Keys.MANGA_TRANSLATE_LANG, settings.mangaTargetLanguageCode)
            putString(Keys.MANGA_CUSTOM_PROMPT, settings.mangaCustomPrompt)
            putString(Keys.MANGA_FONT, settings.mangaFontId)
            putBoolean(Keys.MANGA_MATCH_SIZE, settings.mangaMatchOriginalSize)
            putFloat(Keys.MANGA_TEXT_SCALE, settings.mangaTextScale)
            putBoolean(Keys.BULK_RENAME, settings.bulkRenameEnabled)
            putString(Keys.SOURCE_LANG, settings.sourceLanguageCode)
            putString(Keys.TRANSLATE_LANG, settings.translateLanguageCode)
            putString(Keys.CUSTOM_PROMPT, settings.customPrompt)
            apply()
        }
    }

    fun saveAntigravityAuth(context: Context, signedIn: Boolean, name: String, email: String, tier: String) {
        prefs(context).edit()
            .putBoolean("antigravity_signed_in", signedIn)
            .putString("antigravity_name", name)
            .putString("antigravity_email", email)
            .putString("antigravity_tier", tier)
            .apply()
    }

    fun saveAntigravityCliVersion(context: Context, version: String) {
        prefs(context).edit().putString("antigravity_cli_version", version).apply()
    }

    fun clearAntigravity(context: Context) {
        val edit = prefs(context).edit()
        listOf("signed_in", "cli_version", "name", "email", "tier").forEach { edit.remove("antigravity_$it") }
        edit.apply()
    }

    /** API key is stored separately (encrypted) so callers can update it without re-saving everything. */
    fun saveApiKey(context: Context, plainApiKey: String) {
        val encrypted = ApiKeyCrypto.encrypt(plainApiKey)
        prefs(context).edit().putString(Keys.API_KEY_ENC, encrypted).apply()
    }

    fun readApiKey(context: Context): String =
        ApiKeyCrypto.decrypt(prefs(context).getString(Keys.API_KEY_ENC, null))

}
