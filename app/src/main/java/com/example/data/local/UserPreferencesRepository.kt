package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ConnectionMethod
import com.example.data.model.RoutingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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
    val mtu: Int = 1280,
    val warpEndpoint: String = "engage.cloudflareclient.com:2408",
    val darkTheme: Boolean = true
)

class UserPreferencesRepository(private val context: Context) {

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
        val MTU = intPreferencesKey("mtu")
        val WARP_ENDPOINT = stringPreferencesKey("warp_endpoint")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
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
            routingMode = runCatching {
                RoutingMode.valueOf(prefs[Keys.ROUTING_MODE] ?: RoutingMode.BYPASS_LAN.name)
            }.getOrDefault(RoutingMode.BYPASS_LAN),
            mtu = prefs[Keys.MTU] ?: 1280,
            warpEndpoint = prefs[Keys.WARP_ENDPOINT] ?: "engage.cloudflareclient.com:2408",
            darkTheme = prefs[Keys.DARK_THEME] ?: true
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
        context.dataStore.edit { it[Keys.ROUTING_MODE] = mode.name }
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
}
