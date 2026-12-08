// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ai/AiPreferencesStore.kt
// Propósito: Persistencia local segura en `SharedPreferences` de la configuración del Asistente IA
// (API Key de OpenRouter únicamente en almacenamiento privado del dispositivo, modelo seleccionado,
// lista de modelos personalizados, System Prompt editable y Skills activados).

package com.funkyanvil.mobile.ai

import android.content.Context
import org.json.JSONArray

class AiPreferencesStore(context: Context) {

    private val prefs = context.getSharedPreferences("funkyanvil_ai_prefs", Context.MODE_PRIVATE)

    fun load(): AiSettings {
        val apiKey = prefs.getString(KEY_API_KEY, "") ?: ""
        val storedModel = prefs.getString(KEY_SELECTED_MODEL, null)?.takeIf { it.isNotBlank() }
        val migratedDefault = prefs.getBoolean(KEY_MIGRATED_OPENROUTER_FREE_V1, false)
        val selectedModel = if (!migratedDefault) {
            val resolved = if (storedModel == null || storedModel == LEGACY_DEFAULT_MODEL) {
                DEFAULT_OPENROUTER_MODEL
            } else {
                storedModel
            }
            prefs.edit()
                .putString(KEY_SELECTED_MODEL, resolved)
                .putBoolean(KEY_MIGRATED_OPENROUTER_FREE_V1, true)
                .apply()
            resolved
        } else {
            storedModel ?: DEFAULT_OPENROUTER_MODEL
        }
        val systemPrompt = prefs.getString(KEY_SYSTEM_PROMPT, null)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_AI_SYSTEM_PROMPT

        val customModels = mutableListOf<String>()
        val rawCustom = prefs.getString(KEY_CUSTOM_MODELS, "[]") ?: "[]"
        try {
            val arr = JSONArray(rawCustom)
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "").trim()
                if (id.isNotBlank() && !customModels.contains(id)) {
                    customModels.add(id)
                }
            }
        } catch (_: Exception) {
        }

        val migratedModel = if (selectedModel in REMOVED_PRESET_MODELS && selectedModel !in customModels) {
            prefs.edit().putString(KEY_SELECTED_MODEL, DEFAULT_OPENROUTER_MODEL).apply()
            DEFAULT_OPENROUTER_MODEL
        } else {
            selectedModel
        }

        val disabledSkills = prefs.getStringSet(KEY_DISABLED_SKILLS, emptySet())?.toSet() ?: emptySet()
        val webSearchEnabled = prefs.getBoolean(KEY_WEB_SEARCH_ENABLED, true)
        val webSearchEndpoint = prefs.getString(KEY_WEB_SEARCH_ENDPOINT, "")?.trim().orEmpty()

        return AiSettings(
            provider = "openrouter",
            apiKey = apiKey,
            selectedModel = migratedModel,
            customModels = customModels,
            systemPrompt = systemPrompt,
            disabledSkillIds = disabledSkills,
            webSearchEnabled = webSearchEnabled,
            webSearchEndpoint = webSearchEndpoint
        )
    }

    fun save(settings: AiSettings) {
        val customArr = JSONArray()
        settings.customModels.forEach { customArr.put(it) }
        prefs.edit()
            .putString(KEY_API_KEY, settings.apiKey.trim())
            .putString(
                KEY_SELECTED_MODEL,
                settings.selectedModel.trim().ifBlank { DEFAULT_OPENROUTER_MODEL }
            )
            .putString(KEY_CUSTOM_MODELS, customArr.toString())
            .putString(
                KEY_SYSTEM_PROMPT,
                settings.systemPrompt.ifBlank { DEFAULT_AI_SYSTEM_PROMPT }
            )
            .putStringSet(KEY_DISABLED_SKILLS, settings.disabledSkillIds)
            .putBoolean(KEY_WEB_SEARCH_ENABLED, settings.webSearchEnabled)
            .putString(KEY_WEB_SEARCH_ENDPOINT, settings.webSearchEndpoint.trim())
            .apply()
    }

    companion object {
        private const val KEY_API_KEY = "openrouter_api_key"
        private const val KEY_SELECTED_MODEL = "openrouter_selected_model"
        private const val KEY_CUSTOM_MODELS = "openrouter_custom_models"
        private const val KEY_SYSTEM_PROMPT = "ai_system_prompt"
        private const val KEY_DISABLED_SKILLS = "ai_disabled_skills"
        private const val KEY_WEB_SEARCH_ENABLED = "ai_web_search_enabled"
        private const val KEY_WEB_SEARCH_ENDPOINT = "ai_web_search_endpoint"
        private const val KEY_MIGRATED_OPENROUTER_FREE_V1 = "migrated_default_openrouter_free_v1"
        private const val LEGACY_DEFAULT_MODEL = "baidu/ernie-5.5-flash-preview:free"
        private val REMOVED_PRESET_MODELS = setOf(
            "qwen/qwen3-coder:free",
            "deepseek/deepseek-chat-v3-0324:free",
            "google/gemini-2.5-flash",
            "anthropic/claude-3.7-sonnet"
        )
    }
}
