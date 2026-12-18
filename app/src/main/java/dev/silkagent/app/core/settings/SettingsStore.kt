package dev.silkagent.app.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.silkagent.app.core.model.AgentBotPreset
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ChatLayoutStyle
import dev.silkagent.app.core.model.DefaultBotPresets
import dev.silkagent.app.core.model.MotionMode
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.silkDataStore: DataStore<Preferences> by preferencesDataStore(name = "silk_agent_settings")

class SettingsStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val PRESET_ID = stringPreferencesKey("provider_preset_id")
        val PROTOCOL = stringPreferencesKey("provider_protocol")
        val BASE_URL = stringPreferencesKey("provider_base_url")
        val API_KEY = stringPreferencesKey("provider_api_key")
        val MODEL = stringPreferencesKey("provider_model")
        val SYSTEM_PROMPT = stringPreferencesKey("provider_system_prompt")
        val TEMPERATURE = floatPreferencesKey("provider_temperature")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val MOTION_MODE = stringPreferencesKey("motion_mode")
        val CHAT_LAYOUT_STYLE = stringPreferencesKey("chat_layout_style")
        val PERMISSION_MODE = stringPreferencesKey("permission_mode")
        val FROSTED_GLASS = booleanPreferencesKey("enable_frosted_glass")
        val CONTEXT_WINDOW = intPreferencesKey("context_window_tokens")
        val ACTIVE_BOT_ID = stringPreferencesKey("active_bot_id")
        val BOTS_JSON = stringPreferencesKey("bots_json")
    }

    val settingsFlow: Flow<AppSettings> = context.silkDataStore.data.map { prefs ->
        decode(prefs)
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.silkDataStore.edit { prefs ->
            val next = transform(decode(prefs))
            prefs[Keys.PRESET_ID] = next.provider.presetId
            prefs[Keys.PROTOCOL] = next.provider.protocol.name
            prefs[Keys.BASE_URL] = next.provider.baseUrl.trim()
            prefs[Keys.API_KEY] = next.provider.apiKey.trim()
            prefs[Keys.MODEL] = next.provider.model.trim()
            prefs[Keys.SYSTEM_PROMPT] = next.provider.systemPrompt
            prefs[Keys.TEMPERATURE] = next.provider.temperature.coerceIn(0f, 2f)
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.MOTION_MODE] = next.motionMode.name
            prefs[Keys.CHAT_LAYOUT_STYLE] = next.chatLayoutStyle.name
            prefs[Keys.PERMISSION_MODE] = next.permissionMode.name
            prefs[Keys.FROSTED_GLASS] = next.enableFrostedGlass
            prefs[Keys.CONTEXT_WINDOW] = next.contextWindowTokens.coerceIn(4_096, 2_000_000)
            prefs[Keys.ACTIVE_BOT_ID] = next.activeBotId
            prefs[Keys.BOTS_JSON] = json.encodeToString(next.bots.ifEmpty { DefaultBotPresets.defaults })
        }
    }

    private fun decode(prefs: Preferences): AppSettings {
        val presetId = prefs[Keys.PRESET_ID] ?: ProviderPresets.deepSeek.id
        val preset = ProviderPresets.byId(presetId)
        val protocol = prefs[Keys.PROTOCOL]
            ?.let { runCatching { ProviderProtocol.valueOf(it) }.getOrNull() }
            ?: preset.protocol
        val themeMode = prefs[Keys.THEME_MODE]
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.DARK
        val motionMode = prefs[Keys.MOTION_MODE]
            ?.let { runCatching { MotionMode.valueOf(it) }.getOrNull() }
            ?: MotionMode.ON
        val chatLayoutStyle = prefs[Keys.CHAT_LAYOUT_STYLE]
            ?.let { runCatching { ChatLayoutStyle.valueOf(it) }.getOrNull() }
            ?: ChatLayoutStyle.DOCUMENT
        val permissionMode = prefs[Keys.PERMISSION_MODE]
            ?.let { runCatching { AgentPermissionMode.valueOf(it) }.getOrNull() }
            ?: AgentPermissionMode.CREATOR
        val bots = prefs[Keys.BOTS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<AgentBotPreset>>(raw) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: DefaultBotPresets.defaults
        val activeBotId = prefs[Keys.ACTIVE_BOT_ID]
            ?.takeIf { id -> bots.any { it.id == id } }
            ?: bots.first().id

        return AppSettings(
            provider = ProviderConfig(
                presetId = presetId,
                protocol = protocol,
                baseUrl = prefs[Keys.BASE_URL] ?: preset.defaultBaseUrl,
                apiKey = prefs[Keys.API_KEY] ?: "",
                model = prefs[Keys.MODEL] ?: preset.defaultModel,
                systemPrompt = prefs[Keys.SYSTEM_PROMPT]
                    ?: "你是 SilkAgent，一个高效、精准、善于拆解任务的原生 AI 助手。",
                temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
            ),
            themeMode = themeMode,
            motionMode = motionMode,
            chatLayoutStyle = chatLayoutStyle,
            permissionMode = permissionMode,
            enableFrostedGlass = prefs[Keys.FROSTED_GLASS] ?: true,
            contextWindowTokens = prefs[Keys.CONTEXT_WINDOW] ?: 128_000,
            activeBotId = activeBotId,
            bots = bots,
        )
    }
}
