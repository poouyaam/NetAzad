package com.example.vpn

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.core.parser.AmneziaCodec
import com.example.core.parser.SingBoxConfigBuilder
import com.example.data.local.UserSettings
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConnectionMethod
import com.example.data.model.ConnectionOrigin
import com.example.data.model.TunnelEngineType
import com.example.data.model.VpnConnectionState
import com.example.data.model.VpnProtocol
import io.nekohasekai.libbox.Libbox
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.net.ServerSocket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class VpnStateRepository(private val appContext: Context) {

    private val _connectionState = MutableStateFlow<VpnConnectionState>(VpnConnectionState.Disconnected)
    val connectionState: StateFlow<VpnConnectionState> = _connectionState.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    @Volatile
    var activeMixedPort: Int? = null
        internal set

    private val attemptCounter = AtomicLong(0L)
    private val connectMutex = Mutex()

    @Volatile
    var activeAttemptId: Long = 0L
        private set

    @Volatile
    private var activeEngine: TunnelEngineType? = null

    private val amneziaManager by lazy { AmneziaTunnelManager(appContext, this) }
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun appendLog(message: String) {
        val ts = timeFormat.format(Date())
        val line = "[$ts] $message"
        _logs.update { current ->
            (current + line).takeLast(200)
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    internal fun updateState(state: VpnConnectionState, attemptId: Long? = null) {
        if (attemptId != null && attemptId != activeAttemptId) {
            return
        }
        _connectionState.value = state
    }

    internal fun isCurrentAttempt(attemptId: Long): Boolean = attemptId == activeAttemptId

    suspend fun connect(
        profile: VpnProfileEntity,
        settings: UserSettings,
        methodOverride: ConnectionMethod? = null,
        origin: ConnectionOrigin = ConnectionOrigin.HOME
    ): Long = connectMutex.withLock {
        val newAttemptId = attemptCounter.incrementAndGet()
        activeAttemptId = newAttemptId

        stopActiveEngines(invalidateAttempt = false)

        val method = methodOverride ?: settings.connectionMethod
        val proto = profile.protocolEnum()
        val engine = proto.engineType
        activeEngine = engine

        _connectionState.value = VpnConnectionState.Connecting(
            profileId = profile.id,
            profileName = profile.name,
            engineType = engine,
            connectingPhase = "آماده‌سازی موتور ${engine.name} برای ${profile.name}...",
            origin = origin
        )

        val bypassLan = settings.advancedRouting.bypassLan ||
            settings.routingMode != com.example.data.model.RoutingMode.ALL_TRAFFIC

        when (engine) {
            TunnelEngineType.AMNEZIA_WG -> {
                val baseConf = profile.awgConfigText ?: profile.rawUriOrConfig
                val obfsConf = when {
                    method == ConnectionMethod.AMNEZIA_WG_OBFS -> AmneziaCodec.applyAmneziaObfuscation(baseConf)
                    else -> baseConf
                }
                val finalConf = AmneziaCodec.applyLanBypassAllowedIps(obfsConf, bypassLan)
                appendLog("Starting AmneziaWG [${origin.name}] for ${profile.name} (${profile.serverAddress}:${profile.serverPort})")
                amneziaManager.startTunnel(profile, finalConf, newAttemptId, origin)
            }
            TunnelEngineType.OPENVPN -> {
                val ovpnConf = profile.rawUriOrConfig
                if (ovpnConf.isBlank()) {
                    val err = "Profile ${profile.name} missing OpenVPN configuration"
                    _connectionState.value = VpnConnectionState.Error(err)
                    throw IllegalStateException(err)
                }
                val bypassCidrs = ArrayList<String>().apply {
                    settings.advancedRouting.customRules
                        .filter { it.enabled && it.action == com.example.data.model.RoutingRuleAction.DIRECT && it.matchType == com.example.data.model.RoutingRuleMatchType.IP_CIDR }
                        .forEach { add(it.pattern.trim()) }
                    com.example.data.model.CountryBypassPreset.entries.forEach { preset ->
                        if (settings.advancedRouting.countryActions[preset.code] == com.example.data.model.RoutingRuleAction.DIRECT) {
                            addAll(preset.cidrBlocks)
                        }
                    }
                }
                appendLog("Starting OpenVPN3 (SoftEther) [${origin.name}] for ${profile.name} (${profile.serverAddress}:${profile.serverPort})")
                val intent = Intent(appContext, AzadOpenVpnService::class.java).apply {
                    action = AzadOpenVpnService.ACTION_START
                    putExtra(AzadOpenVpnService.EXTRA_ATTEMPT_ID, newAttemptId)
                    putExtra(AzadOpenVpnService.EXTRA_ORIGIN, origin.name)
                    putExtra(AzadOpenVpnService.EXTRA_PROFILE_ID, profile.id)
                    putExtra(AzadOpenVpnService.EXTRA_PROFILE_NAME, profile.name)
                    putExtra(AzadOpenVpnService.EXTRA_PROTOCOL_LABEL, proto.displayName)
                    putExtra(AzadOpenVpnService.EXTRA_OVPN_CONFIG, ovpnConf)
                    putExtra(AzadOpenVpnService.EXTRA_MTU, settings.mtu)
                    putExtra(AzadOpenVpnService.EXTRA_BYPASS_LAN, bypassLan)
                    putStringArrayListExtra(AzadOpenVpnService.EXTRA_CUSTOM_BYPASS_CIDRS, bypassCidrs)
                }
                ContextCompat.startForegroundService(appContext, intent)
            }
            TunnelEngineType.SING_BOX -> {
                val outboundJson = profile.singBoxOutboundJson
                    ?: throw IllegalStateException("Profile ${profile.name} does not contain a Sing-Box outbound")

                val effectiveSettings = when (method) {
                    ConnectionMethod.SINGBOX_TLS_FRAGMENT -> settings.copy(tlsFragmentEnabled = true)
                    ConnectionMethod.SINGBOX_STANDARD -> settings.copy(tlsFragmentEnabled = false)
                    else -> settings
                }
                val mixedPort = allocateLocalMixedPort()
                val fullConfigJson = SingBoxConfigBuilder.buildFullSingBoxConfig(
                    outboundJson = outboundJson,
                    settings = effectiveSettings,
                    forDirectSingBoxProfile = (proto == VpnProtocol.SING_BOX_JSON),
                    localMixedPort = mixedPort
                )
                appendLog("Starting Sing-Box (${method.name}) [${origin.name}] for ${profile.name} (${proto.displayName}, probePort=$mixedPort)")
                val intent = Intent(appContext, AzadBoxVpnService::class.java).apply {
                    action = AzadBoxVpnService.ACTION_START
                    putExtra(AzadBoxVpnService.EXTRA_ATTEMPT_ID, newAttemptId)
                    putExtra(AzadBoxVpnService.EXTRA_ORIGIN, origin.name)
                    putExtra(AzadBoxVpnService.EXTRA_PROFILE_ID, profile.id)
                    putExtra(AzadBoxVpnService.EXTRA_PROFILE_NAME, profile.name)
                    putExtra(AzadBoxVpnService.EXTRA_PROTOCOL_LABEL, proto.displayName)
                    putExtra(AzadBoxVpnService.EXTRA_CONFIG_JSON, fullConfigJson)
                    putExtra(AzadBoxVpnService.EXTRA_MIXED_PORT, mixedPort)
                }
                ContextCompat.startForegroundService(appContext, intent)
            }
        }
        newAttemptId
    }

    /**
     * Suspends until the specified connection attempt completes its real handshake
     * (returns Result.success) or fails / times out (returns Result.failure).
     */
    suspend fun awaitHandshakeOutcome(
        expectedProfileId: String? = null,
        attemptId: Long? = null,
        timeoutMs: Long = 16_000L
    ): Result<Unit> {
        val settled = withTimeoutOrNull(timeoutMs) {
            _connectionState.filter { state ->
                if (attemptId != null && attemptId != activeAttemptId) {
                    return@filter true
                }
                when (state) {
                    is VpnConnectionState.Connected -> expectedProfileId == null || state.profileId == expectedProfileId
                    is VpnConnectionState.Error -> true
                    is VpnConnectionState.Disconnected -> true
                    is VpnConnectionState.Connecting -> false
                }
            }.first()
        }
        if (attemptId != null && attemptId != activeAttemptId) {
            return Result.failure(IllegalStateException("Superseded by newer connection attempt"))
        }
        return when (settled) {
            is VpnConnectionState.Connected -> Result.success(Unit)
            is VpnConnectionState.Error -> Result.failure(IllegalStateException(settled.message))
            is VpnConnectionState.Disconnected -> Result.failure(IllegalStateException("Disconnected during handshake"))
            else -> Result.failure(IllegalStateException("Handshake timeout (${timeoutMs / 1000}s)"))
        }
    }

    suspend fun disconnect() = connectMutex.withLock {
        appendLog("Disconnecting active VPN tunnel...")
        stopActiveEngines(invalidateAttempt = true)
        _connectionState.value = VpnConnectionState.Disconnected
    }

    private suspend fun stopActiveEngines(invalidateAttempt: Boolean) {
        if (invalidateAttempt) {
            attemptCounter.incrementAndGet()
            activeAttemptId = attemptCounter.get()
        }
        val prevEngine = activeEngine
        activeEngine = null
        activeMixedPort = null

        runCatching { amneziaManager.stopTunnel() }
        if (prevEngine == TunnelEngineType.SING_BOX || AzadBoxVpnService.isServiceRunning || prevEngine == null) {
            runCatching {
                val stopBox = Intent(appContext, AzadBoxVpnService::class.java).apply {
                    action = AzadBoxVpnService.ACTION_STOP
                }
                appContext.startService(stopBox)
            }
        }
        if (prevEngine == TunnelEngineType.OPENVPN || AzadOpenVpnService.isServiceRunning || prevEngine == null) {
            runCatching {
                val stopOvpn = Intent(appContext, AzadOpenVpnService::class.java).apply {
                    action = AzadOpenVpnService.ACTION_STOP
                }
                appContext.startService(stopOvpn)
            }
        }

        // Wait briefly for previous VpnService to close its TUN descriptor before establishing a new tunnel
        var waitCycles = 0
        while ((AzadBoxVpnService.isServiceRunning || AzadOpenVpnService.isServiceRunning) && waitCycles < 24) {
            delay(50L)
            waitCycles++
        }
    }

    private fun allocateLocalMixedPort(): Int {
        return runCatching { Libbox.availablePort(10808) }.getOrNull()
            ?: runCatching { ServerSocket(0).use { it.localPort } }.getOrDefault(10808)
    }
}
