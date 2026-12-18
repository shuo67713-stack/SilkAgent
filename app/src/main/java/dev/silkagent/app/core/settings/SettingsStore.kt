package dev.silkagent.app.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.silkDataStore: DataStore<Preferences> by preferencesDataStore(name = "silk_agent_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val PRESET_ID = stringPreferencesKey("provider_preset_id")
        val PROTOCOL = stringPreferencesKey("provider_protocol")
        val BASE_URL = stringPreferencesKey("provider_base_url")
        val API_KEY = stringPreferencesKey("provider_api_key")
        val MODEL = stringPreferencesKey("provider_model")
        val SYSTEM_PROMPT = stringPreferencesKey("provider_system_prompt")
        val TEMPERATURE = floatPreferencesKey("provider_temperature")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FROSTED_GLASS = booleanPreferencesKey("enable_frosted_glass")
    }

    val settingsFlow: Flow<AppSettings> = context.silkDataStore.data.map { prefs ->
        val presetId = prefs[Keys.PRESET_ID] ?: ProviderPresets.deepSeek.id
        val preset = ProviderPresets.byId(presetId)
        val protocol = prefs[Keys.PROTOCOL]
            ?.let { runCatching { ProviderProtocol.valueOf(it) }.getOrNull() }
            ?: preset.protocol
        val themeMode = prefs[Keys.THEME_MODE]
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM

        AppSettings(
            provider = ProviderConfig(
                presetId = presetId,
                protocol = protocol,
                baseUrl = prefs[Keys.BASE_URL] ?: preset.defaultBaseUrl,
                apiKey = prefs[Keys.API_KEY] ?: "",
                model = prefs[Keys.MODEL] ?: preset.defaultModel,
                systemPrompt = prefs[Keys.SYSTEM_PROMPT]
                    ?: "You are SilkAgent, a concise, accurate, and helpful AI assistant.",
                temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
            ),
            themeMode = themeMode,
            enableFrostedGlass = prefs[Keys.FROSTED_GLASS] ?: true,
        )
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.silkDataStore.edit { prefs ->
            val currentPresetId = prefs[Keys.PRESET_ID] ?: ProviderPresets.deepSeek.id
            val preset = ProviderPresets.byId(currentPresetId)
            val current = AppSettings(
                provider = ProviderConfig(
                    presetId = currentPresetId,
                    protocol = prefs[Keys.PROTOCOL]
                        ?.let { runCatching { ProviderProtocol.valueOf(it) }.getOrNull() }
                        ?: preset.protocol,
                    baseUrl = prefs[Keys.BASE_URL] ?: preset.defaultBaseUrl,
                    apiKey = prefs[Keys.API_KEY] ?: "",
                    model = prefs[Keys.MODEL] ?: preset.defaultModel,
                    systemPrompt = prefs[Keys.SYSTEM_PROMPT]
                        ?: "You are SilkAgent, a concise, accurate, and helpful AI assistant.",
                    temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
                ),
                themeMode = prefs[Keys.THEME_MODE]
                    ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                    ?: ThemeMode.SYSTEM,
                enableFrostedGlass = prefs[Keys.FROSTED_GLASS] ?: true,
            )

            val next = transform(current)
            prefs[Keys.PRESET_ID] = next.provider.presetId
            prefs[Keys.PROTOCOL] = next.provider.protocol.name
            prefs[Keys.BASE_URL] = next.provider.baseUrl.trim()
            prefs[Keys.API_KEY] = next.provider.apiKey.trim()
            prefs[Keys.MODEL] = next.provider.model.trim()
            prefs[Keys.SYSTEM_PROMPT] = next.provider.systemPrompt
            prefs[Keys.TEMPERATURE] = next.provider.temperature.coerceIn(0f, 2f)
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.FROSTED_GLASS] = next.enableFrostedGlass
        }
    }
}
