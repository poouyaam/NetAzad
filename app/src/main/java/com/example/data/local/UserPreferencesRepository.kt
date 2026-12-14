package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AdvancedRoutingConfig
import com.example.data.model.BotRepoSource
import com.example.data.model.ConnectionMethod
import com.example.data.model.RoutingMode
import com.example.data.model.RoutingRuleAction
import com.example.data.model.SourceEcosystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "azadnet_prefs")

data class UserSettings(
    val selectedProfileId: String? = null,
    val connectionMethod: ConnectionMethod = ConnectionMethod.AUTO_FAILOVER,
    val quickVpnPreset: com.example.data.model.QuickVpnPreset = com.example.data.model.QuickVpnPreset.SADAF,
    val quickVpnCountry: String = "AUTO",
    val language: String = "fa",
    val dohServerUrl: String = "https://1.1.1.1/dns-query",
    val tlsFragmentEnabled: Boolean = true,
    val tlsFragmentSize: String = "10-50",
    val tlsFragmentSleep: String = "10-50",
    val muxEnabled: Boolean = false,
    val routingMode: RoutingMode = RoutingMode.BYPASS_LAN,
    val advancedRouting: AdvancedRoutingConfig = AdvancedRoutingConfig(),
    val mtu: Int = 1280,
    val warpEndpoint: String = "engage.cloudflareclient.com:2408",
    val darkTheme: Boolean = true,
    val autoSyncEnabled: Boolean = true,
    val autoSyncIntervalHours: Int = 6,
    val lastBotSyncAtMs: Long = 0L,
    val botSources: List<BotRepoSource> = DEFAULT_BOT_SOURCES
) {
    companion object {
        val DEFAULT_BOT_SOURCES: List<BotRepoSource> = listOf(
            BotRepoSource(
                id = "bot_mahdibland",
                name = "mahdibland / V2RayAggregator",
                repoSlug = "mahdibland/V2RayAggregator",
                rawUrl = "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/sub/sub_merge.txt",
                ecosystemName = SourceEcosystem.HIDDIFY.name
            ),
            BotRepoSource(
                id = "bot_tgparse_vless",
                name = "Surfboardv2ray / TGParse (VLESS)",
                repoSlug = "Surfboardv2ray/TGParse",
                rawUrl = "https://raw.githubusercontent.com/Surfboardv2ray/TGParse/main/splitted/vless",
                ecosystemName = SourceEcosystem.MAHSANG.name
            ),
            BotRepoSource(
                id = "bot_tgparse_vmess",
                name = "Surfboardv2ray / TGParse (VMess)",
                repoSlug = "Surfboardv2ray/TGParse",
                rawUrl = "https://raw.githubusercontent.com/Surfboardv2ray/TGParse/main/splitted/vmess",
                ecosystemName = SourceEcosystem.HIDDIFY.name
            ),
            BotRepoSource(
                id = "bot_tgparse_trojan",
                name = "Surfboardv2ray / TGParse (Trojan)",
                repoSlug = "Surfboardv2ray/TGParse",
                rawUrl = "https://raw.githubusercontent.com/Surfboardv2ray/TGParse/main/splitted/trojan",
                ecosystemName = SourceEcosystem.HIDDIFY.name
            ),
            BotRepoSource(
                id = "bot_tgparse_ss",
                name = "Surfboardv2ray / TGParse (Shadowsocks)",
                repoSlug = "Surfboardv2ray/TGParse",
                rawUrl = "https://raw.githubusercontent.com/Surfboardv2ray/TGParse/main/splitted/ss",
                ecosystemName = SourceEcosystem.ADITYA_SS.name
            ),
            BotRepoSource(
                id = "bot_tgparse_hysteria2",
                name = "Surfboardv2ray / TGParse (Hysteria2)",
                repoSlug = "Surfboardv2ray/TGParse",
                rawUrl = "https://raw.githubusercontent.com/Surfboardv2ray/TGParse/main/splitted/hysteria2",
                ecosystemName = SourceEcosystem.HIDDIFY.name
            ),
            BotRepoSource(
                id = "bot_tgparse_tuic",
                name = "Surfboardv2ray / TGParse (TUIC)",
                repoSlug = "Surfboardv2ray/TGParse",
                rawUrl = "https://raw.githubusercontent.com/Surfboardv2ray/TGParse/main/splitted/tuic",
                ecosystemName = SourceEcosystem.MAHSANG.name
            )
        )

        fun mergeBotSources(storedSources: List<BotRepoSource>): List<BotRepoSource> {
            if (storedSources.isEmpty()) return DEFAULT_BOT_SOURCES

            val storedById = storedSources.associateBy(BotRepoSource::id)
            val defaults = DEFAULT_BOT_SOURCES.map { source ->
                source.copy(enabled = storedById[source.id]?.enabled ?: source.enabled)
            }
            val defaultIds = defaults.mapTo(mutableSetOf(), BotRepoSource::id)
            val customSources = storedSources.filter { it.isCustom && it.id !in defaultIds }
            return defaults + customSources
        }
    }
}

class UserPreferencesRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private object Keys {
        val SELECTED_PROFILE_ID = stringPreferencesKey("selected_profile_id")
        val CONNECTION_METHOD = stringPreferencesKey("connection_method")
        val QUICK_VPN_PRESET = stringPreferencesKey("quick_vpn_preset")
        val QUICK_VPN_COUNTRY = stringPreferencesKey("quick_vpn_country")
        val LANGUAGE = stringPreferencesKey("app_language")
        val DOH_URL = stringPreferencesKey("doh_server_url")
        val TLS_FRAGMENT_ENABLED = booleanPreferencesKey("tls_fragment_enabled")
        val TLS_FRAGMENT_SIZE = stringPreferencesKey("tls_fragment_size")
        val TLS_FRAGMENT_SLEEP = stringPreferencesKey("tls_fragment_sleep")
        val MUX_ENABLED = booleanPreferencesKey("mux_enabled")
        val ROUTING_MODE = stringPreferencesKey("routing_mode")
        val ADVANCED_ROUTING_JSON = stringPreferencesKey("advanced_routing_json")
        val MTU = intPreferencesKey("mtu")
        val WARP_ENDPOINT = stringPreferencesKey("warp_endpoint")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val AUTO_SYNC_ENABLED = booleanPreferencesKey("auto_sync_enabled")
        val AUTO_SYNC_INTERVAL_HOURS = intPreferencesKey("auto_sync_interval_hours")
        val LAST_BOT_SYNC_AT_MS = androidx.datastore.preferences.core.longPreferencesKey("last_bot_sync_at_ms")
        val BOT_SOURCES_JSON = stringPreferencesKey("bot_sources_json")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val mode = runCatching {
            RoutingMode.valueOf(prefs[Keys.ROUTING_MODE] ?: RoutingMode.BYPASS_LAN.name)
        }.getOrDefault(RoutingMode.BYPASS_LAN)

        val defaultAdv = AdvancedRoutingConfig(
            bypassLan = mode != RoutingMode.ALL_TRAFFIC,
            countryActions = if (mode == RoutingMode.BYPASS_LAN_AND_IR) {
                mapOf("IR" to RoutingRuleAction.DIRECT)
            } else {
                emptyMap()
            }
        )
        val advRouting = prefs[Keys.ADVANCED_ROUTING_JSON]?.let { raw ->
            runCatching { json.decodeFromString(AdvancedRoutingConfig.serializer(), raw) }.getOrNull()
        } ?: defaultAdv

        val savedBotSources = prefs[Keys.BOT_SOURCES_JSON]?.let { raw ->
            runCatching {
                json.decodeFromString<List<BotRepoSource>>(raw)
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        }
        val botSources = UserSettings.mergeBotSources(savedBotSources.orEmpty())

        UserSettings(
            selectedProfileId = prefs[Keys.SELECTED_PROFILE_ID],
            connectionMethod = runCatching {
                ConnectionMethod.valueOf(prefs[Keys.CONNECTION_METHOD] ?: ConnectionMethod.AUTO_FAILOVER.name)
            }.getOrDefault(ConnectionMethod.AUTO_FAILOVER),
            quickVpnPreset = runCatching {
                com.example.data.model.QuickVpnPreset.valueOf(
                    prefs[Keys.QUICK_VPN_PRESET] ?: com.example.data.model.QuickVpnPreset.SADAF.name
                )
            }.getOrDefault(com.example.data.model.QuickVpnPreset.SADAF),
            quickVpnCountry = prefs[Keys.QUICK_VPN_COUNTRY] ?: "AUTO",
            language = prefs[Keys.LANGUAGE] ?: "fa",
            dohServerUrl = prefs[Keys.DOH_URL] ?: "https://1.1.1.1/dns-query",
            tlsFragmentEnabled = prefs[Keys.TLS_FRAGMENT_ENABLED] ?: true,
            tlsFragmentSize = prefs[Keys.TLS_FRAGMENT_SIZE] ?: "10-50",
            tlsFragmentSleep = prefs[Keys.TLS_FRAGMENT_SLEEP] ?: "10-50",
            muxEnabled = prefs[Keys.MUX_ENABLED] ?: false,
            routingMode = mode,
            advancedRouting = advRouting,
            mtu = prefs[Keys.MTU] ?: 1280,
            warpEndpoint = prefs[Keys.WARP_ENDPOINT] ?: "engage.cloudflareclient.com:2408",
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            autoSyncEnabled = prefs[Keys.AUTO_SYNC_ENABLED] ?: true,
            autoSyncIntervalHours = prefs[Keys.AUTO_SYNC_INTERVAL_HOURS] ?: 6,
            lastBotSyncAtMs = prefs[Keys.LAST_BOT_SYNC_AT_MS] ?: 0L,
            botSources = botSources
        )
    }

    suspend fun setSelectedProfileId(id: String?) {
        context.dataStore.edit { prefs ->
            if (id == null) prefs.remove(Keys.SELECTED_PROFILE_ID) else prefs[Keys.SELECTED_PROFILE_ID] = id
        }
    }

    suspend fun setConnectionMethod(method: ConnectionMethod) {
        context.dataStore.edit { it[Keys.CONNECTION_METHOD] = method.name }
    }

    suspend fun setQuickVpnPreset(preset: com.example.data.model.QuickVpnPreset) {
        context.dataStore.edit { it[Keys.QUICK_VPN_PRESET] = preset.name }
    }

    suspend fun setQuickVpnCountry(countryCode: String) {
        context.dataStore.edit { it[Keys.QUICK_VPN_COUNTRY] = countryCode }
    }

    suspend fun setLanguage(lang: String) {
        context.dataStore.edit { it[Keys.LANGUAGE] = lang }
    }

    suspend fun setDohServerUrl(url: String) {
        context.dataStore.edit { it[Keys.DOH_URL] = url }
    }

    suspend fun setTlsFragmentEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TLS_FRAGMENT_ENABLED] = enabled }
    }

    suspend fun setTlsFragmentParams(size: String, sleep: String) {
        context.dataStore.edit {
            it[Keys.TLS_FRAGMENT_SIZE] = size
            it[Keys.TLS_FRAGMENT_SLEEP] = sleep
        }
    }

    suspend fun setMuxEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MUX_ENABLED] = enabled }
    }

    suspend fun setRoutingMode(mode: RoutingMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ROUTING_MODE] = mode.name
            val existing = prefs[Keys.ADVANCED_ROUTING_JSON]?.let { raw ->
                runCatching { json.decodeFromString(AdvancedRoutingConfig.serializer(), raw) }.getOrNull()
            } ?: AdvancedRoutingConfig()
            val updatedCountryMap = existing.countryActions.toMutableMap()
            if (mode == RoutingMode.BYPASS_LAN_AND_IR) {
                updatedCountryMap["IR"] = RoutingRuleAction.DIRECT
            } else if (updatedCountryMap["IR"] == RoutingRuleAction.DIRECT) {
                updatedCountryMap.remove("IR")
            }
            val updated = existing.copy(
                bypassLan = mode != RoutingMode.ALL_TRAFFIC,
                countryActions = updatedCountryMap
            )
            prefs[Keys.ADVANCED_ROUTING_JSON] = json.encodeToString(AdvancedRoutingConfig.serializer(), updated)
        }
    }

    suspend fun setAdvancedRoutingConfig(config: AdvancedRoutingConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ADVANCED_ROUTING_JSON] = json.encodeToString(AdvancedRoutingConfig.serializer(), config)
            val syncedMode = when {
                config.bypassLan && config.countryActions["IR"] == RoutingRuleAction.DIRECT -> RoutingMode.BYPASS_LAN_AND_IR
                config.bypassLan -> RoutingMode.BYPASS_LAN
                else -> RoutingMode.ALL_TRAFFIC
            }
            prefs[Keys.ROUTING_MODE] = syncedMode.name
        }
    }

    suspend fun setMtu(mtu: Int) {
        context.dataStore.edit { it[Keys.MTU] = mtu }
    }

    suspend fun setWarpEndpoint(endpoint: String) {
        context.dataStore.edit { it[Keys.WARP_ENDPOINT] = endpoint }
    }

    suspend fun setDarkTheme(dark: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = dark }
    }

    suspend fun setAutoSyncEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SYNC_ENABLED] = enabled }
    }

    suspend fun setAutoSyncIntervalHours(hours: Int) {
        context.dataStore.edit { it[Keys.AUTO_SYNC_INTERVAL_HOURS] = hours.coerceIn(1, 72) }
    }

    suspend fun setLastBotSyncAtMs(timestampMs: Long) {
        context.dataStore.edit { it[Keys.LAST_BOT_SYNC_AT_MS] = timestampMs }
    }

    suspend fun setBotSources(sources: List<BotRepoSource>) {
        context.dataStore.edit {
            it[Keys.BOT_SOURCES_JSON] = json.encodeToString(sources)
        }
    }
}

