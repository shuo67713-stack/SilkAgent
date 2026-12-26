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
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.CustomThemePack
import dev.silkagent.app.core.model.DefaultBotPresets
import dev.silkagent.app.core.model.MarketIndexSource
import dev.silkagent.app.core.model.MemoryNote
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.MotionMode
import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.model.PrivilegeMode
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.SavedChannelProfile
import dev.silkagent.app.core.model.SshHostConfig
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
        val DISPLAY_NAME = stringPreferencesKey("provider_display_name")
        val PROTOCOL = stringPreferencesKey("provider_protocol")
        val BASE_URL = stringPreferencesKey("provider_base_url")
        val CUSTOM_PATH = stringPreferencesKey("provider_custom_path")
        val CUSTOM_HEADERS = stringPreferencesKey("provider_custom_headers")
        val API_KEY = stringPreferencesKey("provider_api_key")
        val MODEL = stringPreferencesKey("provider_model")
        val PROVIDER_MODELS_JSON = stringPreferencesKey("provider_models_json")
        val SYSTEM_PROMPT = stringPreferencesKey("provider_system_prompt")
        val TEMPERATURE = floatPreferencesKey("provider_temperature")
        val REASONING_EFFORT = stringPreferencesKey("provider_reasoning_effort")
        val ACTIVE_CHANNEL_ID = stringPreferencesKey("active_channel_id")
        val SAVED_CHANNELS_JSON = stringPreferencesKey("saved_channels_json")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACTIVE_THEME_ID = stringPreferencesKey("active_theme_id")
        val CUSTOM_THEMES_JSON = stringPreferencesKey("custom_themes_json")
        val MOTION_MODE = stringPreferencesKey("motion_mode")
        val CHAT_LAYOUT_STYLE = stringPreferencesKey("chat_layout_style")
        val PERMISSION_MODE = stringPreferencesKey("permission_mode")
        val PRIVILEGE_MODE = stringPreferencesKey("privilege_mode")
        val FROSTED_GLASS = booleanPreferencesKey("enable_frosted_glass")
        val CONTEXT_WINDOW = intPreferencesKey("context_window_tokens")
        val ACTIVE_BOT_ID = stringPreferencesKey("active_bot_id")
        val BOTS_JSON = stringPreferencesKey("bots_json")
        val ENABLED_PLUGINS_JSON = stringPreferencesKey("enabled_plugins_json")
        val CUSTOM_PLUGINS_JSON = stringPreferencesKey("custom_plugins_json")
        val FAVORITE_PLUGINS_JSON = stringPreferencesKey("favorite_plugins_json")
        val PLUGIN_NOTES_JSON = stringPreferencesKey("plugin_notes_json")
        val PLUGIN_GROUPS_JSON = stringPreferencesKey("plugin_groups_json")
        val MARKET_REGION = stringPreferencesKey("market_region")
        val AI_SEARCH_ENABLED = booleanPreferencesKey("ai_search_enabled")
        val MARKET_SOURCES_JSON = stringPreferencesKey("market_sources_json")
        val SSH_HOSTS_JSON = stringPreferencesKey("ssh_hosts_json")
        val MEMORIES_JSON = stringPreferencesKey("memories_json")
        val DISCOVERED_MODELS_JSON = stringPreferencesKey("discovered_models_json")
        val MCP_SERVERS_JSON = stringPreferencesKey("mcp_servers_json")
        val WEB_SEARCH_JSON = stringPreferencesKey("web_search_json")
        val BRIDGE_URL = stringPreferencesKey("bridge_url")
        val BRIDGE_PAIRING_CODE = stringPreferencesKey("bridge_pairing_code")
        val AUTOMATIONS_JSON = stringPreferencesKey("automations_json")
    }

    val settingsFlow: Flow<AppSettings> = context.silkDataStore.data.map { prefs ->
        decode(prefs)
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.silkDataStore.edit { prefs ->
            val next = transform(decode(prefs))
            prefs[Keys.PRESET_ID] = next.provider.presetId
            prefs[Keys.DISPLAY_NAME] = next.provider.displayName.trim()
            prefs[Keys.PROTOCOL] = next.provider.protocol.name
            prefs[Keys.BASE_URL] = next.provider.baseUrl.trim()
            prefs[Keys.CUSTOM_PATH] = next.provider.customPath.trim()
            prefs[Keys.CUSTOM_HEADERS] = next.provider.customHeaders
            prefs[Keys.API_KEY] = next.provider.apiKey.trim()
            prefs[Keys.MODEL] = next.provider.model.trim()
            prefs[Keys.PROVIDER_MODELS_JSON] = json.encodeToString(ModelCatalogHelper.cleanModelList(next.provider.models))
            prefs[Keys.SYSTEM_PROMPT] = next.provider.systemPrompt
            prefs[Keys.TEMPERATURE] = next.provider.temperature.coerceIn(0f, 2f)
            prefs[Keys.REASONING_EFFORT] = next.provider.reasoningEffort
            prefs[Keys.ACTIVE_CHANNEL_ID] = next.activeChannelId
            prefs[Keys.SAVED_CHANNELS_JSON] = json.encodeToString(next.savedChannels)
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.ACTIVE_THEME_ID] = next.activeThemeId
            prefs[Keys.CUSTOM_THEMES_JSON] = json.encodeToString(next.customThemes)
            prefs[Keys.MOTION_MODE] = next.motionMode.name
            prefs[Keys.CHAT_LAYOUT_STYLE] = next.chatLayoutStyle.name
            prefs[Keys.PERMISSION_MODE] = next.permissionMode.name
            prefs[Keys.PRIVILEGE_MODE] = next.privilegeMode.name
            prefs[Keys.FROSTED_GLASS] = next.enableFrostedGlass
            prefs[Keys.CONTEXT_WINDOW] = next.contextWindowTokens.coerceIn(4_096, 2_000_000)
            prefs[Keys.ACTIVE_BOT_ID] = next.activeBotId
            prefs[Keys.BOTS_JSON] = json.encodeToString(next.bots.ifEmpty { DefaultBotPresets.defaults })
            prefs[Keys.ENABLED_PLUGINS_JSON] = json.encodeToString(next.enabledPlugins.toList())
            prefs[Keys.CUSTOM_PLUGINS_JSON] = json.encodeToString(next.customPlugins)
            prefs[Keys.FAVORITE_PLUGINS_JSON] = json.encodeToString(next.favoritePluginIds.toList())
            prefs[Keys.PLUGIN_NOTES_JSON] = json.encodeToString(next.pluginNotes)
            prefs[Keys.PLUGIN_GROUPS_JSON] = json.encodeToString(next.pluginGroups)
            prefs[Keys.MARKET_REGION] = next.marketRegion
            prefs[Keys.AI_SEARCH_ENABLED] = next.aiSearchEnabled
            prefs[Keys.MARKET_SOURCES_JSON] = json.encodeToString(next.marketSources)
            prefs[Keys.SSH_HOSTS_JSON] = json.encodeToString(next.sshHosts)
            prefs[Keys.MEMORIES_JSON] = json.encodeToString(next.memories)
            prefs[Keys.DISCOVERED_MODELS_JSON] = json.encodeToString(next.discoveredModels)
            prefs[Keys.MCP_SERVERS_JSON] = next.mcpServersJson
            prefs[Keys.WEB_SEARCH_JSON] = next.webSearchJson
            prefs[Keys.BRIDGE_URL] = next.bridgeUrl.trim()
            prefs[Keys.BRIDGE_PAIRING_CODE] = next.bridgePairingCode
            prefs[Keys.AUTOMATIONS_JSON] = next.automationsJson
        }
    }

    private fun decode(prefs: Preferences): AppSettings {
        val presetId = prefs[Keys.PRESET_ID] ?: ProviderPresets.customRelay.id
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
            ?: AgentPermissionMode.REQUIRE_APPROVAL
        val privilegeMode = prefs[Keys.PRIVILEGE_MODE]
            ?.let { runCatching { PrivilegeMode.valueOf(it) }.getOrNull() }
            ?: PrivilegeMode.AUTO

        val bots = prefs[Keys.BOTS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<AgentBotPreset>>(raw) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: DefaultBotPresets.defaults
        val activeBotId = prefs[Keys.ACTIVE_BOT_ID]
            ?.takeIf { id -> bots.any { it.id == id } }
            ?: bots.first().id

        val savedChannels = prefs[Keys.SAVED_CHANNELS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<SavedChannelProfile>>(raw) }.getOrNull() }
            ?: emptyList()
        val enabledPlugins = prefs[Keys.ENABLED_PLUGINS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw).toSet() }.getOrNull() }
            ?: PluginIds.defaultEnabled
        val customPlugins = prefs[Keys.CUSTOM_PLUGINS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<CustomPluginSpec>>(raw) }.getOrNull() }
            ?: emptyList()
        val customThemes = prefs[Keys.CUSTOM_THEMES_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<CustomThemePack>>(raw) }.getOrNull() }
            ?: emptyList()
        val favoritePluginIds = prefs[Keys.FAVORITE_PLUGINS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw).toSet() }.getOrNull() }
            ?: emptySet()
        val pluginNotes = prefs[Keys.PLUGIN_NOTES_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrNull() }
            ?: emptyMap()
        val pluginGroups = prefs[Keys.PLUGIN_GROUPS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrNull() }
            ?: emptyMap()
        val marketSources = prefs[Keys.MARKET_SOURCES_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<MarketIndexSource>>(raw) }.getOrNull() }
            ?: emptyList()
        val sshHosts = prefs[Keys.SSH_HOSTS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<SshHostConfig>>(raw) }.getOrNull() }
            ?: emptyList()
        val memories = prefs[Keys.MEMORIES_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<MemoryNote>>(raw) }.getOrNull() }
            ?: emptyList()
        val discoveredModels = prefs[Keys.DISCOVERED_MODELS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
            ?: emptyList()
        val storedBaseUrl = prefs[Keys.BASE_URL] ?: ""
        val storedApiKey = prefs[Keys.API_KEY] ?: ""
        val storedModel = prefs[Keys.MODEL] ?: ""
        val storedProviderModels = prefs[Keys.PROVIDER_MODELS_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
            ?: if (storedBaseUrl.isNotBlank() && (storedApiKey.isNotBlank() || ModelCatalogHelper.isLocalUrl(storedBaseUrl))) {
                ModelCatalogHelper.cleanModelList(
                    buildList {
                        if (storedModel.isNotBlank()) add(storedModel)
                        addAll(discoveredModels)
                    }
                )
            } else {
                emptyList()
            }

        return AppSettings(
            provider = ProviderConfig(
                presetId = presetId,
                displayName = prefs[Keys.DISPLAY_NAME] ?: "",
                protocol = protocol,
                baseUrl = storedBaseUrl,
                customPath = prefs[Keys.CUSTOM_PATH] ?: "",
                customHeaders = prefs[Keys.CUSTOM_HEADERS] ?: "",
                apiKey = storedApiKey,
                model = storedModel,
                models = storedProviderModels,
                systemPrompt = prefs[Keys.SYSTEM_PROMPT]
                    ?: "你是 SilkCode，一个高效、精准、善于拆解任务的原生中文 AI 助手。",
                temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
                reasoningEffort = prefs[Keys.REASONING_EFFORT]
                    ?.takeIf { it in setOf("low", "medium", "high") } ?: "",
            ),
            activeChannelId = prefs[Keys.ACTIVE_CHANNEL_ID] ?: "",
            savedChannels = savedChannels,
            themeMode = themeMode,
            activeThemeId = prefs[Keys.ACTIVE_THEME_ID] ?: "auto",
            customThemes = customThemes,
            motionMode = motionMode,
            chatLayoutStyle = chatLayoutStyle,
            permissionMode = permissionMode,
            privilegeMode = privilegeMode,
            enableFrostedGlass = prefs[Keys.FROSTED_GLASS] ?: true,
            contextWindowTokens = prefs[Keys.CONTEXT_WINDOW] ?: 128_000,
            activeBotId = activeBotId,
            bots = bots,
            enabledPlugins = enabledPlugins,
            customPlugins = customPlugins,
            favoritePluginIds = favoritePluginIds,
            pluginNotes = pluginNotes,
            pluginGroups = pluginGroups,
            marketRegion = prefs[Keys.MARKET_REGION] ?: "china",
            aiSearchEnabled = prefs[Keys.AI_SEARCH_ENABLED] ?: false,
            marketSources = marketSources,
            sshHosts = sshHosts,
            memories = memories,
            discoveredModels = discoveredModels,
            mcpServersJson = prefs[Keys.MCP_SERVERS_JSON] ?: "",
            webSearchJson = prefs[Keys.WEB_SEARCH_JSON] ?: "",
            bridgeUrl = prefs[Keys.BRIDGE_URL] ?: "",
            bridgePairingCode = prefs[Keys.BRIDGE_PAIRING_CODE] ?: "",
            automationsJson = prefs[Keys.AUTOMATIONS_JSON] ?: "",
        )
    }
}
