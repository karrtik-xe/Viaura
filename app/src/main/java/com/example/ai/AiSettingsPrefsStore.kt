package com.example.ai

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
    val bulkRenameEnabled: Boolean = false,
    val sourceLanguageCode: String = "auto",
    val translateLanguageCode: String = "hi",
    val customPrompt: String = "",

    val antigravitySignedIn: Boolean = false,
    val antigravityUserName: String = "",
    val antigravityUserEmail: String = "",
    val antigravityUserTier: String = "",
    val antigravityCliVersion: String = "",
    val antigravityAutoModel: Boolean = true,
    val antigravitySelectedModelLabel: String = "",
    val antigravityModelsJson: String = ""
) {
    val provider: AiProvider get() = AiProvider.fromId(providerId)

    /** True once Antigravity CLI version is installed and account sign-in metadata is persisted. */
    val isAntigravityConnected: Boolean
        get() = antigravityCliVersion.isNotBlank() &&
            (antigravitySignedIn || antigravityUserEmail.isNotBlank() || antigravityUserName.isNotBlank())

    /**
     * Translate is allowed when:
     * - Antigravity is selected and connected (CLI installed + signed in), even if GetUserStatus was blank/slow; OR
     * - A cloud API provider has both a selected model and an API key.
     */
    val hasUsableModel: Boolean
        get() = if (provider == AiProvider.ANTIGRAVITY) {
            isAntigravityConnected
        } else {
            selectedModelId.isNotBlank() && hasApiKey
        }
}

object AiFeaturesSettingsStore {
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
        const val BULK_RENAME = "bulk_rename_enabled"
        const val SOURCE_LANG = "source_language_code"
        const val TRANSLATE_LANG = "translate_language_code"
        const val CUSTOM_PROMPT = "custom_prompt"

        const val AGY_SIGNED_IN = "antigravity_signed_in"
        const val AGY_USER_NAME = "antigravity_user_name"
        const val AGY_USER_EMAIL = "antigravity_user_email"
        const val AGY_USER_TIER = "antigravity_user_tier"
        const val AGY_CLI_VERSION = "antigravity_cli_version"
        const val AGY_AUTO_MODEL = "antigravity_auto_model"
        const val AGY_SELECTED_LABEL = "antigravity_selected_model_label"
        const val AGY_MODELS_JSON = "antigravity_models_json"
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
            bulkRenameEnabled = p.getBoolean(Keys.BULK_RENAME, false),
            sourceLanguageCode = p.getString(Keys.SOURCE_LANG, "auto") ?: "auto",
            translateLanguageCode = p.getString(Keys.TRANSLATE_LANG, "hi") ?: "hi",
            customPrompt = p.getString(Keys.CUSTOM_PROMPT, "") ?: "",
            antigravitySignedIn = p.getBoolean(Keys.AGY_SIGNED_IN, false),
            antigravityUserName = p.getString(Keys.AGY_USER_NAME, "") ?: "",
            antigravityUserEmail = p.getString(Keys.AGY_USER_EMAIL, "") ?: "",
            antigravityUserTier = p.getString(Keys.AGY_USER_TIER, "") ?: "",
            antigravityCliVersion = p.getString(Keys.AGY_CLI_VERSION, "") ?: "",
            antigravityAutoModel = p.getBoolean(Keys.AGY_AUTO_MODEL, true),
            antigravitySelectedModelLabel = p.getString(Keys.AGY_SELECTED_LABEL, "") ?: "",
            antigravityModelsJson = p.getString(Keys.AGY_MODELS_JSON, "") ?: ""
        )
    }

    fun save(context: Context, settings: AiFeaturesSettings) {
        prefs(context).edit().apply {
            putBoolean(Keys.AI_ENABLED, settings.aiFeaturesEnabled)
            putString(Keys.PROVIDER_ID, settings.providerId)
            putString(Keys.CUSTOM_BASE_URL, settings.customBaseUrl)
            putString(Keys.SELECTED_MODEL, settings.selectedModelId)
            putString(Keys.DISCOVERED_MODELS, settings.discoveredModelIds.joinToString("\u0001"))
            putBoolean(Keys.AUTO_SELECT_BEST_MODEL, settings.autoSelectBestModel)
            putBoolean(Keys.SUB_FEATURES_ENABLED, settings.subFeaturesEnabled)
            putBoolean(Keys.SUBTITLE_TRANSLATE, settings.subtitleTranslateEnabled)
            putBoolean(Keys.BULK_RENAME, settings.bulkRenameEnabled)
            putString(Keys.SOURCE_LANG, settings.sourceLanguageCode)
            putString(Keys.TRANSLATE_LANG, settings.translateLanguageCode)
            putString(Keys.CUSTOM_PROMPT, settings.customPrompt)
            putBoolean(Keys.AGY_SIGNED_IN, settings.antigravitySignedIn)
            putString(Keys.AGY_USER_NAME, settings.antigravityUserName)
            putString(Keys.AGY_USER_EMAIL, settings.antigravityUserEmail)
            putString(Keys.AGY_USER_TIER, settings.antigravityUserTier)
            putString(Keys.AGY_CLI_VERSION, settings.antigravityCliVersion)
            putBoolean(Keys.AGY_AUTO_MODEL, settings.antigravityAutoModel)
            putString(Keys.AGY_SELECTED_LABEL, settings.antigravitySelectedModelLabel)
            putString(Keys.AGY_MODELS_JSON, settings.antigravityModelsJson)
            apply()
        }
    }

    /** Clears persisted Antigravity auth metadata (and optionally CLI version on uninstall). */
    fun clearAntigravityAuth(context: Context, clearVersion: Boolean = false) {
        prefs(context).edit().apply {
            putBoolean(Keys.AGY_SIGNED_IN, false)
            putString(Keys.AGY_USER_NAME, "")
            putString(Keys.AGY_USER_EMAIL, "")
            putString(Keys.AGY_USER_TIER, "")
            putString(Keys.AGY_MODELS_JSON, "")
            putString(Keys.AGY_SELECTED_LABEL, "")
            if (clearVersion) putString(Keys.AGY_CLI_VERSION, "")
            if (prefs(context).getString(Keys.PROVIDER_ID, "") == AiProvider.ANTIGRAVITY.id) {
                putString(Keys.SELECTED_MODEL, "")
            }
            apply()
        }
    }

    /** API key is stored separately (encrypted) so callers can update it without re-saving everything. */
    fun saveApiKey(context: Context, plainApiKey: String) {
        val encrypted = ApiKeyCrypto.encrypt(plainApiKey)
        prefs(context).edit().putString(Keys.API_KEY_ENC, encrypted).apply()
    }

    fun readApiKey(context: Context): String =
        ApiKeyCrypto.decrypt(prefs(context).getString(Keys.API_KEY_ENC, null))

}
