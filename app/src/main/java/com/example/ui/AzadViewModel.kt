package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AzadNetApp
import com.example.core.parser.AmneziaCodec
import com.example.core.parser.SingBoxConfigBuilder
import com.example.core.parser.UniversalConfigParser
import com.example.data.local.SubscriptionEntity
import com.example.data.local.UserSettings
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConnectionMethod
import com.example.data.model.ConnectionOrigin
import com.example.data.model.DiagnosticResult
import com.example.data.model.EgressIpInfo
import com.example.data.model.QuickVpnPreset
import com.example.data.model.RoutingMode
import com.example.data.model.SourceEcosystem
import com.example.data.model.TunnelEngineType
import com.example.data.model.VpnConnectionState
import com.example.data.model.VpnGateNode
import com.example.data.model.VpnProtocol
import com.example.data.model.WarpScanResult
import io.nekohasekai.libbox.Libbox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class AzadViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AzadNetApp
    private val dao = app.database.azadDao()
    private val prefs = app.preferencesRepository
    private val vpnRepo = app.vpnStateRepository
    private val warpClient = app.warpClient
    private val vpnGateClient = app.vpnGateClient
    private val subFetcher = app.subscriptionFetcher

    val settings: StateFlow<UserSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val profiles: StateFlow<List<VpnProfileEntity>> = dao.observeAllProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subscriptions: StateFlow<List<SubscriptionEntity>> = dao.observeAllSubscriptions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectionState: StateFlow<VpnConnectionState> = vpnRepo.connectionState
    val engineLogs: StateFlow<List<String>> = vpnRepo.logs

    val selectedProfile: StateFlow<VpnProfileEntity?> = combine(profiles, settings) { list, s ->
        list.firstOrNull { it.id == s.selectedProfileId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _egressIpInfo = MutableStateFlow<EgressIpInfo?>(null)
    val egressIpInfo: StateFlow<EgressIpInfo?> = _egressIpInfo.asStateFlow()

    private val _vpnGateNodes = MutableStateFlow<List<VpnGateNode>>(emptyList())
    val vpnGateNodes: StateFlow<List<VpnGateNode>> = _vpnGateNodes.asStateFlow()

    private val _isLoadingVpnGate = MutableStateFlow(false)
    val isLoadingVpnGate: StateFlow<Boolean> = _isLoadingVpnGate.asStateFlow()

    private val _diagnosticResult = MutableStateFlow<DiagnosticResult?>(null)
    val diagnosticResult: StateFlow<DiagnosticResult?> = _diagnosticResult.asStateFlow()

    private val _isRunningDiagnostic = MutableStateFlow(false)
    val isRunningDiagnostic: StateFlow<Boolean> = _isRunningDiagnostic.asStateFlow()

    private val _warpScanResults = MutableStateFlow<List<WarpScanResult>>(emptyList())
    val warpScanResults: StateFlow<List<WarpScanResult>> = _warpScanResults.asStateFlow()

    private val _isScanningWarp = MutableStateFlow(false)
    val isScanningWarp: StateFlow<Boolean> = _isScanningWarp.asStateFlow()

    private var connectJob: Job? = null
    private var lastWasConnected = false

    init {
        viewModelScope.launch {
            connectionState.collect { state ->
                val isNowConnected = state is VpnConnectionState.Connected
                if (isNowConnected && !lastWasConnected) {
                    lastWasConnected = true
                    delay(450L)
                    checkEgressIp(silent = true)
                } else if (!isNowConnected) {
                    lastWasConnected = false
                }
            }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun selectProfile(profileId: String) {
        viewModelScope.launch {
            prefs.setSelectedProfileId(profileId)
        }
    }

    fun selectProfileFromDropdown(profileId: String) {
        viewModelScope.launch {
            prefs.setSelectedProfileId(profileId)
        }
    }

    fun setConnectionMethod(method: ConnectionMethod, reconnectIfActive: Boolean = false) {
        viewModelScope.launch {
            prefs.setConnectionMethod(method)
            when (method) {
                ConnectionMethod.SINGBOX_TLS_FRAGMENT -> prefs.setTlsFragmentEnabled(true)
                ConnectionMethod.SINGBOX_STANDARD -> prefs.setTlsFragmentEnabled(false)
                else -> Unit
            }

            // Pick a compatible profile automatically if the current profile uses a different engine
            val currentList = dao.getAllProfilesSnapshot()
            val curSelected = currentList.firstOrNull { it.id == settings.value.selectedProfileId }
            val matching = when (method) {
                ConnectionMethod.AMNEZIA_WG_OBFS -> currentList.firstOrNull { it.protocolEnum().engineType == TunnelEngineType.AMNEZIA_WG }
                ConnectionMethod.SINGBOX_TLS_FRAGMENT, ConnectionMethod.SINGBOX_STANDARD ->
                    currentList.firstOrNull { it.protocolEnum().engineType == TunnelEngineType.SING_BOX }
                ConnectionMethod.SOFTETHER_OPENVPN ->
                    currentList.firstOrNull { it.protocolEnum().engineType == TunnelEngineType.OPENVPN }
                ConnectionMethod.AUTO_FAILOVER -> curSelected ?: currentList.firstOrNull()
            }
            if (curSelected == null || (method != ConnectionMethod.AUTO_FAILOVER && curSelected.protocolEnum().engineType != matching?.protocolEnum()?.engineType)) {
                matching?.let { prefs.setSelectedProfileId(it.id) }
            }

            val active = connectionState.value
            if (reconnectIfActive && (active is VpnConnectionState.Connected || active is VpnConnectionState.Connecting)) {
                connectWithMethod(method)
            }
        }
    }

    fun toggleConnection() {
        val current = connectionState.value
        if (current is VpnConnectionState.Connected || current is VpnConnectionState.Connecting) {
            disconnect()
            return
        }
        connectWithMethod(settings.value.connectionMethod)
    }

    fun connectWithMethod(method: ConnectionMethod) {
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            try {
                when (method) {
                    ConnectionMethod.AUTO_FAILOVER -> runAutoFailoverConnect(ConnectionOrigin.HOME)
                    ConnectionMethod.AMNEZIA_WG_OBFS -> runAmneziaWarpConnect(ConnectionOrigin.HOME)
                    ConnectionMethod.SINGBOX_TLS_FRAGMENT, ConnectionMethod.SINGBOX_STANDARD ->
                        runSingBoxConnect(method, ConnectionOrigin.HOME)
                    ConnectionMethod.SOFTETHER_OPENVPN -> runSoftEtherVpnGateConnect(ConnectionOrigin.HOME)
                }
            } catch (_: CancellationException) {
                // Cancelled intentionally by user
            } catch (t: Throwable) {
                _statusBanner.value = t.message
            }
        }
    }

    fun connectProfile(profile: VpnProfileEntity) {
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            try {
                prefs.setSelectedProfileId(profile.id)
                vpnRepo.connect(profile, settings.value, origin = ConnectionOrigin.HOME)
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                _statusBanner.value = t.message
            }
        }
    }

    fun connectVpnGateNode(node: VpnGateNode) {
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            try {
                val entity = UniversalConfigParser.fromVpnGateNode(node)
                dao.upsertProfile(entity)
                prefs.setSelectedProfileId(entity.id)
                prefs.setConnectionMethod(ConnectionMethod.SOFTETHER_OPENVPN)
                vpnRepo.appendLog("Direct VPN Gate tap-to-connect -> ${node.countryLong} (${node.ip}:${node.remotePort ?: 443})")
                vpnRepo.connect(
                    profile = entity,
                    settings = settings.value,
                    methodOverride = ConnectionMethod.SOFTETHER_OPENVPN,
                    origin = ConnectionOrigin.VPNGATE
                )
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                _statusBanner.value = t.message ?: "Failed to connect to VPN Gate relay"
            }
        }
    }

    fun setQuickVpnPreset(preset: QuickVpnPreset, reconnectIfActive: Boolean = false) {
        viewModelScope.launch {
            prefs.setQuickVpnPreset(preset)
            val active = connectionState.value
            if (reconnectIfActive && (active is VpnConnectionState.Connected || active is VpnConnectionState.Connecting)) {
                connectQuickVpn(preset, settings.value.quickVpnCountry)
            }
        }
    }

    fun setQuickVpnCountry(countryCode: String, reconnectIfActive: Boolean = false) {
        viewModelScope.launch {
            prefs.setQuickVpnCountry(countryCode)
            val active = connectionState.value
            if (reconnectIfActive && (active is VpnConnectionState.Connected || active is VpnConnectionState.Connecting)) {
                connectQuickVpn(settings.value.quickVpnPreset, countryCode)
            }
        }
    }

    fun toggleQuickVpnConnection() {
        val preset = settings.value.quickVpnPreset
        val targetOrigin = when (preset) {
            QuickVpnPreset.SADAF -> ConnectionOrigin.SADAF
            QuickVpnPreset.TOKSA_ROKSA -> ConnectionOrigin.TOKSA_ROKSA
            QuickVpnPreset.VERDE -> ConnectionOrigin.VERDE
        }
        val activeOrigin = when (val current = connectionState.value) {
            is VpnConnectionState.Connected -> current.origin
            is VpnConnectionState.Connecting -> current.origin
            else -> null
        }
        if (activeOrigin == targetOrigin) {
            disconnect()
            return
        }
        connectQuickVpn(preset, settings.value.quickVpnCountry)
    }

    fun connectQuickVpn(
        preset: QuickVpnPreset = settings.value.quickVpnPreset,
        countryCode: String = settings.value.quickVpnCountry
    ) {
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            try {
                when (preset) {
                    QuickVpnPreset.SADAF -> {
                        // Sadaf VPN: seamless one-tap VpnService across Wi-Fi & mobile networks
                        vpnRepo.appendLog("Quick VPN [Sadaf Mode]: Starting seamless one-tap multi-network tunnel...")
                        prefs.setConnectionMethod(ConnectionMethod.AUTO_FAILOVER)
                        runAutoFailoverConnect(ConnectionOrigin.SADAF)
                    }
                    QuickVpnPreset.TOKSA_ROKSA -> {
                        // Toksa / Roksa VPN: dedicated country server + live IP verification
                        vpnRepo.appendLog("Quick VPN [Toksa/Roksa Mode]: Connecting dedicated country server ($countryCode)...")
                        runCountryTargetedConnect(countryCode, ConnectionOrigin.TOKSA_ROKSA)
                    }
                    QuickVpnPreset.VERDE -> {
                        // Verde VPN: global leak-safe encrypted tunnel + encrypted DoH with multi-relay failover
                        vpnRepo.appendLog("Quick VPN [Verde Mode]: Activating leak-safe encrypted tunnel (Global + DoH)...")
                        prefs.setRoutingMode(RoutingMode.ALL_TRAFFIC)
                        prefs.setTlsFragmentEnabled(true)
                        val verdeSettings = settings.value.copy(
                            routingMode = RoutingMode.ALL_TRAFFIC,
                            tlsFragmentEnabled = true
                        )
                        val candidates = mutableListOf<Pair<VpnProfileEntity, ConnectionMethod>>()
                        val all = dao.getAllProfilesSnapshot()
                        val singBoxProfiles = all.filter { it.protocolEnum().engineType == TunnelEngineType.SING_BOX }
                        if (singBoxProfiles.isNotEmpty()) {
                            vpnRepo.updateState(
                                VpnConnectionState.Connecting(
                                    profileId = "quick_verde_probe",
                                    profileName = "Verde Global Tunnel",
                                    engineType = TunnelEngineType.SING_BOX,
                                    connectingPhase = "تست پورت و انتخاب سریع‌ترین تونل رمزنگاری شده...",
                                    origin = ConnectionOrigin.VERDE
                                )
                            )
                            val reachableSb = probeSingBoxProfiles(singBoxProfiles, settings.value.selectedProfileId)
                            reachableSb.take(3).forEach {
                                candidates.add(it to ConnectionMethod.SINGBOX_TLS_FRAGMENT)
                            }
                        }
                        buildWarpCandidateVariants(maxEndpoints = 2, existingProfiles = all).forEach {
                            candidates.add(it)
                        }
                        findTopReachableVpnGateProfiles(limit = 3).forEach { vg ->
                            candidates.add(vg to ConnectionMethod.SOFTETHER_OPENVPN)
                        }

                        if (!executeCandidateChain(candidates, verdeSettings, "Verde", ConnectionOrigin.VERDE)) {
                            vpnRepo.disconnect()
                            val failMsg = if (settings.value.language == "en") {
                                "Verde tunnel handshake failed across all candidates."
                            } else {
                                "هندشیک تونل Verde در همه مسیرها ناموفق بود."
                            }
                            vpnRepo.updateState(VpnConnectionState.Error(failMsg, origin = ConnectionOrigin.VERDE))
                            _statusBanner.value = failMsg
                        }
                    }
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                _statusBanner.value = t.message
            }
        }
    }

    private suspend fun runCountryTargetedConnect(
        countryCode: String,
        origin: ConnectionOrigin = ConnectionOrigin.TOKSA_ROKSA
    ) {
        if (countryCode.equals("CF", ignoreCase = true)) {
            runAmneziaWarpConnect(origin)
            return
        }

        val savedProfiles = dao.getAllProfilesSnapshot()
        if (!countryCode.equals("AUTO", ignoreCase = true)) {
            val savedMatches = savedProfiles.filter {
                it.countryCode.equals(countryCode, ignoreCase = true) &&
                    it.protocolEnum().engineType != TunnelEngineType.OPENVPN
            }
            if (savedMatches.isNotEmpty()) {
                val probedMatches = probeSingBoxProfiles(
                    savedMatches.filter { it.protocolEnum().engineType == TunnelEngineType.SING_BOX },
                    settings.value.selectedProfileId
                ) + savedMatches.filter { it.protocolEnum().engineType == TunnelEngineType.AMNEZIA_WG }
                val candidates = probedMatches.take(2).map { it to ConnectionMethod.AUTO_FAILOVER }
                if (executeCandidateChain(candidates, settings.value, "Country($countryCode)", origin)) {
                    return
                }
            }
        }

        vpnRepo.updateState(
            VpnConnectionState.Connecting(
                profileId = "quick_country_$countryCode",
                profileName = if (countryCode == "AUTO") "Toksa Auto Server" else "Server$countryCode",
                engineType = TunnelEngineType.OPENVPN,
                connectingPhase = "یافتن رله واقعی برای کشور $countryCode و تست پورت...",
                origin = origin
            )
        )

        val relays = _vpnGateNodes.value.ifEmpty {
            vpnGateClient.fetchLiveRelays().getOrElse { emptyList() }.also {
                if (it.isNotEmpty()) _vpnGateNodes.value = it
            }
        }

        val matchingRelays = if (countryCode.equals("AUTO", ignoreCase = true)) {
            relays
        } else {
            relays.filter { it.countryShort.equals(countryCode, ignoreCase = true) }
        }

        val pool = matchingRelays.ifEmpty { relays }
            .sortedByDescending { (if (it.remoteProto.equals("tcp", ignoreCase = true)) 1_000_000_000L else 0L) + it.score }
            .take(12)

        if (pool.isNotEmpty()) {
            val probed = coroutineScope {
                pool.map { node ->
                    async {
                        val rtt = vpnGateClient.probeRelayTcp(node)
                        node.copy(probedLatencyMs = rtt)
                    }
                }.awaitAll()
            }
            val reachableRelays = probed
                .filter { (it.probedLatencyMs ?: -1) > 0 }
                .sortedWith(
                    compareBy<VpnGateNode> { it.probedLatencyMs ?: Int.MAX_VALUE }
                        .thenByDescending { it.remoteProto.equals("tcp", ignoreCase = true) }
                )
                .take(4)
                .ifEmpty { pool.take(2) }

            val relayCandidates = reachableRelays.map { node ->
                val entity = UniversalConfigParser.fromVpnGateNode(node)
                dao.upsertProfile(entity)
                entity to ConnectionMethod.SOFTETHER_OPENVPN
            }
            if (executeCandidateChain(relayCandidates, settings.value, "Toksa/$countryCode", origin)) {
                prefs.setConnectionMethod(ConnectionMethod.SOFTETHER_OPENVPN)
                return
            }
        }

        // Fallback to Auto Failover (WARP / saved servers) if country relays fail handshake or VPN Gate API is blocked
        runAutoFailoverConnect(origin)
    }

    fun disconnect() {
        connectJob?.cancel()
        connectJob = null
        viewModelScope.launch {
            vpnRepo.disconnect()
        }
    }

    fun connectFreeWarpAuto() {
        val current = connectionState.value
        if (current is VpnConnectionState.Connected || current is VpnConnectionState.Connecting) {
            disconnect()
            return
        }
        connectWithMethod(ConnectionMethod.AMNEZIA_WG_OBFS)
    }

    private suspend fun runAmneziaWarpConnect(origin: ConnectionOrigin = ConnectionOrigin.HOME) {
        val all = dao.getAllProfilesSnapshot()
        val candidates = mutableListOf<Pair<VpnProfileEntity, ConnectionMethod>>()

        // Preserve user-selected non-WARP custom AmneziaWG profile first if explicitly selected
        val selectedCustomAwg = all.firstOrNull {
            it.id == settings.value.selectedProfileId &&
                it.protocolEnum().engineType == TunnelEngineType.AMNEZIA_WG &&
                it.sourceEcosystem != SourceEcosystem.CLOUDFLARE_WARP.name
        }
        if (selectedCustomAwg != null) {
            candidates.add(selectedCustomAwg to ConnectionMethod.AMNEZIA_WG_OBFS)
        }

        vpnRepo.updateState(
            VpnConnectionState.Connecting(
                profileId = "warp_scan",
                profileName = "Cloudflare WARP + AWG",
                engineType = TunnelEngineType.AMNEZIA_WG,
                connectingPhase = "اسکن IP تمیز و انتخاب بهترین پورت Cloudflare WARP...",
                origin = origin
            )
        )

        val warpVariants = buildWarpCandidateVariants(maxEndpoints = 3, existingProfiles = all)
        candidates.addAll(warpVariants)

        if (candidates.isEmpty()) {
            val errMsg = "ثبت کلید Cloudflare WARP ناموفق بود. اتصال اینترنت را بررسی کنید."
            vpnRepo.updateState(VpnConnectionState.Error(errMsg, origin = origin))
            _statusBanner.value = errMsg
            return
        }

        if (executeCandidateChain(candidates, settings.value, "WARP/AWG", origin)) {
            return
        }

        vpnRepo.disconnect()
        val failMsg = if (settings.value.language == "en") {
            "AmneziaWG/WARP handshake failed on all scanned endpoints."
        } else {
            "هندشیک AmneziaWG/WARP روی همه اندپوینت‌های اسکن‌شده ناموفق بود."
        }
        vpnRepo.updateState(VpnConnectionState.Error(failMsg, origin = origin))
        _statusBanner.value = failMsg
    }

    private suspend fun runSingBoxConnect(
        method: ConnectionMethod,
        origin: ConnectionOrigin = ConnectionOrigin.HOME
    ) {
        val all = dao.getAllProfilesSnapshot()
        val singBoxProfiles = all.filter { it.protocolEnum().engineType == TunnelEngineType.SING_BOX }
        if (singBoxProfiles.isEmpty()) {
            _statusBanner.value = if (settings.value.language == "en") {
                "No Sing-Box/VLESS/VMess profile found. Import one in Servers or switch Connection Method."
            } else {
                "پروفایل Sing-Box (VLESS/VMess/Hy2) یافت نشد. در بخش سرورها اضافه کنید یا روش اتصال را تغییر دهید."
            }
            return
        }

        val ordered = probeSingBoxProfiles(singBoxProfiles, settings.value.selectedProfileId).take(4)
        val candidates = ordered.map { it to method }
        if (!executeCandidateChain(candidates, settings.value, "Sing-Box", origin)) {
            vpnRepo.disconnect()
            val failMsg = if (settings.value.language == "en") {
                "Sing-Box handshake failed across available servers."
            } else {
                "هندشیک Sing-Box در سرورهای موجود ناموفق بود."
            }
            vpnRepo.updateState(VpnConnectionState.Error(failMsg, origin = origin))
            _statusBanner.value = failMsg
        }
    }

    private suspend fun runSoftEtherVpnGateConnect(origin: ConnectionOrigin = ConnectionOrigin.HOME) {
        val all = dao.getAllProfilesSnapshot()
        val candidates = mutableListOf<Pair<VpnProfileEntity, ConnectionMethod>>()
        val selectedOpenVpn = all.firstOrNull {
            it.id == settings.value.selectedProfileId && it.protocolEnum().engineType == TunnelEngineType.OPENVPN
        }
        if (selectedOpenVpn != null) {
            candidates.add(selectedOpenVpn to ConnectionMethod.SOFTETHER_OPENVPN)
        }

        vpnRepo.updateState(
            VpnConnectionState.Connecting(
                profileId = "vpngate_fetch",
                profileName = "SoftEther VPN Gate",
                engineType = TunnelEngineType.OPENVPN,
                connectingPhase = "دریافت لیست زنده سرورهای SoftEther و تست پورت...",
                origin = origin
            )
        )

        val topRelays = findTopReachableVpnGateProfiles(limit = 4)
        topRelays.forEach { profile ->
            if (candidates.none { it.first.id == profile.id }) {
                candidates.add(profile to ConnectionMethod.SOFTETHER_OPENVPN)
            }
        }
        all.filter { it.protocolEnum().engineType == TunnelEngineType.OPENVPN }
            .forEach { saved ->
                if (candidates.none { it.first.id == saved.id } && candidates.size < 5) {
                    candidates.add(saved to ConnectionMethod.SOFTETHER_OPENVPN)
                }
            }

        if (candidates.isEmpty()) {
            val errMsg = "سرور فعالی از SoftEther VPN Gate دریافت نشد."
            vpnRepo.updateState(VpnConnectionState.Error(errMsg, origin = origin))
            _statusBanner.value = errMsg
            return
        }

        if (executeCandidateChain(candidates, settings.value, "SoftEther", origin)) {
            return
        }

        vpnRepo.disconnect()
        val failMsg = if (settings.value.language == "en") {
            "SoftEther OpenVPN handshake failed across top relays. Refresh VPN Gate list."
        } else {
            "هندشیک SoftEther روی برترین رله‌ها ناموفق بود. لیست VPN Gate را بروزرسانی کنید."
        }
        vpnRepo.updateState(VpnConnectionState.Error(failMsg, origin = origin))
        _statusBanner.value = failMsg
    }

    private suspend fun runAutoFailoverConnect(origin: ConnectionOrigin = ConnectionOrigin.HOME) {
        val all = dao.getAllProfilesSnapshot()
        val candidates = mutableListOf<Pair<VpnProfileEntity, ConnectionMethod>>()

        vpnRepo.updateState(
            VpnConnectionState.Connecting(
                profileId = "auto_failover",
                profileName = "Auto Multi-Tunnel",
                engineType = TunnelEngineType.AMNEZIA_WG,
                connectingPhase = "بررسی سرورهای ذخیره شده و اسکن تونل‌های رایگان...",
                origin = origin
            )
        )

        // 1. Saved Sing-Box profiles (prefer selected if TCP-reachable, then fastest reachable)
        val singBoxProfiles = all.filter { it.protocolEnum().engineType == TunnelEngineType.SING_BOX }
        if (singBoxProfiles.isNotEmpty()) {
            probeSingBoxProfiles(singBoxProfiles, settings.value.selectedProfileId)
                .take(3)
                .forEach { candidates.add(it to ConnectionMethod.AUTO_FAILOVER) }
        }

        // 2. Custom AmneziaWG profiles + Multi-endpoint Cloudflare WARP (obfuscated + standard WG fallback)
        all.firstOrNull {
            it.id == settings.value.selectedProfileId &&
                it.protocolEnum().engineType == TunnelEngineType.AMNEZIA_WG &&
                it.sourceEcosystem != SourceEcosystem.CLOUDFLARE_WARP.name
        }?.let { candidates.add(it to ConnectionMethod.AMNEZIA_WG_OBFS) }

        buildWarpCandidateVariants(maxEndpoints = 2, existingProfiles = all).forEach {
            candidates.add(it)
        }

        // 3. Top 3 TCP-reachable SoftEther VPN Gate relays
        val vgRelays = findTopReachableVpnGateProfiles(limit = 3)
        vgRelays.forEach { vgProfile ->
            candidates.add(vgProfile to ConnectionMethod.SOFTETHER_OPENVPN)
        }
        if (vgRelays.isEmpty()) {
            all.filter { it.protocolEnum().engineType == TunnelEngineType.OPENVPN }
                .take(2)
                .forEach { candidates.add(it to ConnectionMethod.SOFTETHER_OPENVPN) }
        }

        if (candidates.isEmpty()) {
            val msg = if (settings.value.language == "en") {
                "No reachable servers available. Refresh VPN Gate or import a config."
            } else {
                "هیچ سرور در دسترسی یافت نشد. لیست VPN Gate را بروزرسانی یا کانفیگ وارد کنید."
            }
            vpnRepo.updateState(VpnConnectionState.Error(msg, origin = origin))
            _statusBanner.value = msg
            return
        }

        if (executeCandidateChain(candidates, settings.value, "Auto Failover", origin)) {
            return
        }

        vpnRepo.disconnect()
        val failMsg = if (settings.value.language == "en") {
            "All tunnel candidates failed handshake. Check internet or try SoftEther VPN Gate."
        } else {
            "هندشیک همه تونل‌های منتخب ناموفق بود. از بخش VPN Gate سرور دیگری انتخاب کنید."
        }
        vpnRepo.updateState(VpnConnectionState.Error(failMsg, origin = origin))
        _statusBanner.value = failMsg
    }

    private suspend fun executeCandidateChain(
        candidates: List<Pair<VpnProfileEntity, ConnectionMethod>>,
        effectiveSettings: UserSettings,
        label: String,
        origin: ConnectionOrigin = ConnectionOrigin.HOME
    ): Boolean {
        for ((idx, pair) in candidates.withIndex()) {
            val (candidate, method) = pair
            vpnRepo.appendLog("$label [${idx + 1}/${candidates.size}]: Trying ${candidate.name} (${candidate.serverAddress}:${candidate.serverPort})")
            val attemptId = vpnRepo.connect(candidate, effectiveSettings, method, origin)
            val timeoutMs = if (candidate.protocolEnum().engineType == TunnelEngineType.AMNEZIA_WG) 11_000L else 15_000L
            val outcome = vpnRepo.awaitHandshakeOutcome(
                expectedProfileId = candidate.id,
                attemptId = attemptId,
                timeoutMs = timeoutMs
            )
            if (outcome.isSuccess) {
                dao.upsertProfile(candidate)
                prefs.setSelectedProfileId(candidate.id)
                if (candidate.sourceEcosystem == SourceEcosystem.CLOUDFLARE_WARP.name) {
                    prefs.setWarpEndpoint("${candidate.serverAddress}:${candidate.serverPort}")
                }
                return true
            }
            vpnRepo.appendLog("$label: ${candidate.name} failed (${outcome.exceptionOrNull()?.message}), switching...")
        }
        return false
    }

    private suspend fun probeSingBoxProfiles(
        profiles: List<VpnProfileEntity>,
        selectedId: String?
    ): List<VpnProfileEntity> {
        if (profiles.isEmpty()) return emptyList()
        val probed = coroutineScope {
            profiles.take(8).map { profile ->
                async {
                    val rtt = subFetcher.measureTcpLatency(profile.serverAddress, profile.serverPort, timeoutMs = 2000)
                    dao.updateLatency(profile.id, rtt, System.currentTimeMillis())
                    profile.copy(latencyMs = rtt)
                }
            }.awaitAll()
        }
        val reachable = probed.filter { (it.latencyMs ?: -1) > 0 }
        val sortedReachable = reachable.sortedWith(
            compareBy<VpnProfileEntity> { it.id != selectedId }
                .thenBy { it.latencyMs ?: Int.MAX_VALUE }
        )
        return sortedReachable.ifEmpty {
            probed.sortedBy { it.id != selectedId }
        }
    }

    private suspend fun buildWarpCandidateVariants(
        maxEndpoints: Int,
        existingProfiles: List<VpnProfileEntity>
    ): List<Pair<VpnProfileEntity, ConnectionMethod>> {
        val scanned = runCatching { warpClient.scanWarpEndpoints() }.getOrDefault(emptyList())
        if (scanned.isNotEmpty()) {
            _warpScanResults.value = scanned
        }
        val reachableEndpoints = scanned.filter { it.reachable }.map { it.endpoint }.distinct()
        val endpoints = (reachableEndpoints + listOfNotNull(
            settings.value.warpEndpoint.takeIf { it.isNotBlank() },
            "engage.cloudflareclient.com:2408"
        )).distinct().take(maxEndpoints.coerceAtLeast(1))

        val baseProfile = existingProfiles.firstOrNull {
            it.sourceEcosystem == SourceEcosystem.CLOUDFLARE_WARP.name &&
                !(it.awgConfigText ?: it.rawUriOrConfig).isNullOrBlank()
        } ?: warpClient.registerFreeWarpProfile(
            endpoint = endpoints.firstOrNull() ?: "engage.cloudflareclient.com:2408",
            enableAmneziaObfuscation = true
        ).onSuccess { created ->
            dao.upsertProfile(created)
            vpnRepo.appendLog("Registered real Cloudflare WARP key (${created.serverAddress}:${created.serverPort})")
        }.getOrNull() ?: return emptyList()

        val baseConf = baseProfile.awgConfigText ?: baseProfile.rawUriOrConfig
        val variants = mutableListOf<Pair<VpnProfileEntity, ConnectionMethod>>()
        endpoints.forEach { endpoint ->
            val host = endpoint.substringBeforeLast(":")
            val port = endpoint.substringAfterLast(":").toIntOrNull() ?: 2408
            val obfsConf = AmneziaCodec.applyAmneziaObfuscation(AmneziaCodec.replaceEndpoint(baseConf, endpoint))
            variants.add(
                baseProfile.copy(
                    id = baseProfile.id,
                    name = "WARP+AWG ($host:$port)",
                    protocol = VpnProtocol.AMNEZIA_WG.name,
                    serverAddress = host,
                    serverPort = port,
                    rawUriOrConfig = obfsConf,
                    awgConfigText = obfsConf
                ) to ConnectionMethod.AMNEZIA_WG_OBFS
            )
        }

        // Standard WireGuard fallback (stripped AWG params) on fastest endpoint for networks blocking AWG junk headers
        val fastestEp = endpoints.first()
        val fastHost = fastestEp.substringBeforeLast(":")
        val fastPort = fastestEp.substringAfterLast(":").toIntOrNull() ?: 2408
        val plainWgConf = AmneziaCodec.stripAmneziaObfuscation(AmneziaCodec.replaceEndpoint(baseConf, fastestEp))
        variants.add(
            baseProfile.copy(
                id = baseProfile.id,
                name = "Cloudflare WARP (Std WG)",
                protocol = VpnProtocol.WARP.name,
                serverAddress = fastHost,
                serverPort = fastPort,
                rawUriOrConfig = plainWgConf,
                awgConfigText = plainWgConf
            ) to ConnectionMethod.AUTO_FAILOVER
        )

        return variants
    }

    private suspend fun registerBestWarpProfileInternal(enableObfuscation: Boolean): Result<VpnProfileEntity> {
        val scanned = runCatching { warpClient.scanWarpEndpoints() }.getOrDefault(emptyList())
        if (scanned.isNotEmpty()) {
            _warpScanResults.value = scanned
        }
        val best = scanned.firstOrNull { it.reachable }
        val chosenEndpoint = if (best != null) {
            prefs.setWarpEndpoint(best.endpoint)
            best.endpoint
        } else {
            settings.value.warpEndpoint
        }
        return warpClient.registerFreeWarpProfile(
            endpoint = chosenEndpoint,
            enableAmneziaObfuscation = enableObfuscation
        ).onSuccess { profile ->
            dao.upsertProfile(profile)
            prefs.setSelectedProfileId(profile.id)
            vpnRepo.appendLog("Registered real Cloudflare WARP key (${profile.serverAddress}:${profile.serverPort})")
        }
    }

    private suspend fun findTopReachableVpnGateProfiles(limit: Int = 4): List<VpnProfileEntity> {
        val cached = _vpnGateNodes.value
        val nodes = if (cached.isNotEmpty()) cached else {
            vpnGateClient.fetchLiveRelays().getOrElse { return emptyList() }.also {
                _vpnGateNodes.value = it
            }
        }
        val topCandidates = nodes
            .sortedByDescending { (if (it.remoteProto.equals("tcp", ignoreCase = true)) 1_000_000_000L else 0L) + it.score }
            .take(12)
        if (topCandidates.isEmpty()) return emptyList()

        val probed = coroutineScope {
            topCandidates.map { node ->
                async {
                    val rtt = vpnGateClient.probeRelayTcp(node)
                    node.copy(probedLatencyMs = rtt)
                }
            }.awaitAll()
        }
        val selectedNodes = probed
            .filter { (it.probedLatencyMs ?: -1) > 0 }
            .sortedWith(
                compareBy<VpnGateNode> { it.probedLatencyMs ?: Int.MAX_VALUE }
                    .thenByDescending { it.remoteProto.equals("tcp", ignoreCase = true) }
            )
            .take(limit)
            .ifEmpty { topCandidates.take(limit.coerceAtMost(2)) }

        return selectedNodes.map { node ->
            UniversalConfigParser.fromVpnGateNode(node).also { entity ->
                dao.upsertProfile(entity)
            }
        }
    }

    fun importRawConfig(rawText: String, ecosystem: SourceEcosystem = SourceEcosystem.CUSTOM) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val parsed = withContext(Dispatchers.Default) {
                    UniversalConfigParser.parseBatch(rawText, ecosystem)
                }
                if (parsed.isEmpty()) {
                    _statusBanner.value = if (settings.value.language == "en") {
                        "No valid VPN/Proxy configurations detected."
                    } else {
                        "هیچ کانفیگ معتبری در متن وارد شده پیدا نشد."
                    }
                } else {
                    val validProfiles = withContext(Dispatchers.Default) {
                        app.ensureLibboxInitialized()
                        parsed.filter { profile ->
                            if (profile.protocolEnum().engineType == TunnelEngineType.SING_BOX && profile.singBoxOutboundJson != null) {
                                runCatching {
                                    val full = SingBoxConfigBuilder.buildFullSingBoxConfig(
                                        profile.singBoxOutboundJson,
                                        settings.value
                                    )
                                    Libbox.checkConfig(full)
                                    true
                                }.getOrDefault(true)
                            } else {
                                true
                            }
                        }
                    }
                    dao.upsertProfiles(validProfiles)
                    if (selectedProfile.value == null || validProfiles.size == 1) {
                        prefs.setSelectedProfileId(validProfiles.first().id)
                    }
                    _statusBanner.value = if (settings.value.language == "en") {
                        "Imported ${validProfiles.size} configuration(s)."
                    } else {
                        "${validProfiles.size} کانفیگ با موفقیت وارد شد."
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun addAndFetchSubscription(name: String, url: String, ecosystem: SourceEcosystem) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val subId = UUID.randomUUID().toString()
                val res = subFetcher.fetchSubscription(url, ecosystem, subId)
                res.onSuccess { fetched ->
                    dao.upsertSubscription(
                        SubscriptionEntity(
                            id = subId,
                            name = name.ifBlank { url.substringAfter("://").substringBefore("/") },
                            url = url.trim(),
                            ecosystem = ecosystem.name,
                            lastUpdatedAt = System.currentTimeMillis(),
                            profileCount = fetched.profiles.size,
                            uploadBytes = fetched.uploadBytes,
                            downloadBytes = fetched.downloadBytes,
                            totalBytes = fetched.totalBytes,
                            expireEpochSec = fetched.expireEpochSec
                        )
                    )
                    dao.upsertProfiles(fetched.profiles)
                    if (selectedProfile.value == null && fetched.profiles.isNotEmpty()) {
                        prefs.setSelectedProfileId(fetched.profiles.first().id)
                    }
                    _statusBanner.value = if (settings.value.language == "en") {
                        "Subscription synced: ${fetched.profiles.size} servers."
                    } else {
                        "سابسکریپشن دریافت شد: ${fetched.profiles.size} سرور."
                    }
                }.onFailure { err ->
                    _statusBanner.value = err.message ?: "Subscription fetch failed"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun refreshSubscription(sub: SubscriptionEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = subFetcher.fetchSubscription(sub.url, sub.ecosystemEnum(), sub.id)
                res.onSuccess { fetched ->
                    dao.deleteProfilesBySubscription(sub.id)
                    dao.upsertProfiles(fetched.profiles)
                    dao.upsertSubscription(
                        sub.copy(
                            lastUpdatedAt = System.currentTimeMillis(),
                            profileCount = fetched.profiles.size,
                            uploadBytes = fetched.uploadBytes,
                            downloadBytes = fetched.downloadBytes,
                            totalBytes = fetched.totalBytes,
                            expireEpochSec = fetched.expireEpochSec,
                            lastError = null
                        )
                    )
                    _statusBanner.value = if (settings.value.language == "en") {
                        "Updated ${sub.name}: ${fetched.profiles.size} servers."
                    } else {
                        "${sub.name} بروزرسانی شد: ${fetched.profiles.size} سرور."
                    }
                }.onFailure { err ->
                    dao.upsertSubscription(sub.copy(lastError = err.message))
                    _statusBanner.value = err.message
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteSubscription(sub: SubscriptionEntity) {
        viewModelScope.launch {
            dao.deleteProfilesBySubscription(sub.id)
            dao.deleteSubscription(sub.id)
        }
    }

    fun registerFreeWarpProfile(enableAwgObfuscation: Boolean = true) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                registerBestWarpProfileInternal(enableAwgObfuscation).onSuccess {
                    _statusBanner.value = if (settings.value.language == "en") {
                        "Cloudflare WARP key registered & selected!"
                    } else {
                        "کلید اختصاصی Cloudflare WARP با موفقیت ساخته و انتخاب شد."
                    }
                }.onFailure { err ->
                    vpnRepo.appendLog("WARP registration error: ${err.message}")
                    _statusBanner.value = err.message ?: "WARP registration failed"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun testAllProfilesLatency() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val list = dao.getAllProfilesSnapshot()
                coroutineScope {
                    list.map { p ->
                        async {
                            val rtt = subFetcher.measureTcpLatency(p.serverAddress, p.serverPort)
                            dao.updateLatency(p.id, rtt, System.currentTimeMillis())
                        }
                    }.awaitAll()
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun testSingleProfileLatency(profile: VpnProfileEntity) {
        viewModelScope.launch {
            val rtt = subFetcher.measureTcpLatency(profile.serverAddress, profile.serverPort)
            dao.updateLatency(profile.id, rtt, System.currentTimeMillis())
        }
    }

    fun toggleFavorite(profile: VpnProfileEntity) {
        viewModelScope.launch {
            dao.updateFavorite(profile.id, !profile.isFavorite)
        }
    }

    fun deleteProfile(profile: VpnProfileEntity) {
        viewModelScope.launch {
            dao.deleteProfile(profile.id)
        }
    }

    fun checkEgressIp(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _isBusy.value = true
            try {
                val socksPort = vpnRepo.activeMixedPort
                subFetcher.fetchEgressIpInfo(socksProxyPort = socksPort).onSuccess { info ->
                    _egressIpInfo.value = info
                    vpnRepo.appendLog("Egress IP check: ${info.ip} (${info.country ?: "?"})")
                }.onFailure { err ->
                    if (!silent) _statusBanner.value = err.message
                }
            } finally {
                if (!silent) _isBusy.value = false
            }
        }
    }

    fun loadVpnGateRelays() {
        viewModelScope.launch {
            _isLoadingVpnGate.value = true
            try {
                vpnGateClient.fetchLiveRelays().onSuccess { nodes ->
                    _vpnGateNodes.value = nodes
                    vpnRepo.appendLog("Loaded ${nodes.size} live SoftEther/VPN Gate relays")
                }.onFailure { err ->
                    _statusBanner.value = err.message ?: "VPN Gate fetch failed"
                }
            } finally {
                _isLoadingVpnGate.value = false
            }
        }
    }

    fun probeVpnGateNode(node: VpnGateNode) {
        viewModelScope.launch {
            val rtt = vpnGateClient.probeRelayTcp(node)
            _vpnGateNodes.value = _vpnGateNodes.value.map {
                if (it.ip == node.ip && it.hostName == node.hostName) it.copy(probedLatencyMs = rtt) else it
            }
        }
    }

    fun runDiagnostics(host: String, port: Int) {
        viewModelScope.launch {
            _isRunningDiagnostic.value = true
            try {
                val res = subFetcher.runHostDiagnostics(host, port, settings.value.dohServerUrl)
                _diagnosticResult.value = res
                vpnRepo.appendLog("Diagnostics for $host:$port -> TCP=${res.tcpLatencyMs}ms TLS=${res.tlsLatencyMs}ms")
            } finally {
                _isRunningDiagnostic.value = false
            }
        }
    }

    fun scanWarpCleanEndpoints() {
        viewModelScope.launch {
            _isScanningWarp.value = true
            try {
                val results = warpClient.scanWarpEndpoints()
                _warpScanResults.value = results
                val best = results.firstOrNull { it.reachable }
                if (best != null) {
                    vpnRepo.appendLog("Fastest WARP endpoint: ${best.endpoint} (${best.latencyMs}ms)")
                }
            } finally {
                _isScanningWarp.value = false
            }
        }
    }

    fun applyWarpEndpoint(endpoint: String) {
        viewModelScope.launch {
            prefs.setWarpEndpoint(endpoint)
            val currentProfiles = dao.getAllProfilesSnapshot()
            var updatedCount = 0
            for (p in currentProfiles) {
                if (p.sourceEcosystem == SourceEcosystem.CLOUDFLARE_WARP.name && !p.awgConfigText.isNullOrBlank()) {
                    val updatedConf = p.awgConfigText.replace(
                        Regex("""(?m)^Endpoint\s*=.*$"""),
                        "Endpoint = $endpoint"
                    )
                    val host = endpoint.substringBeforeLast(":")
                    val port = endpoint.substringAfterLast(":").toIntOrNull() ?: 2408
                    dao.upsertProfile(
                        p.copy(
                            serverAddress = host,
                            serverPort = port,
                            rawUriOrConfig = updatedConf,
                            awgConfigText = updatedConf
                        )
                    )
                    updatedCount++
                }
            }
            _statusBanner.value = if (settings.value.language == "en") {
                "WARP endpoint set to $endpoint (updated $updatedCount profile(s))."
            } else {
                "آدرس WARP به $endpoint تغییر یافت ($updatedCount پروفایل بروزرسانی شد)."
            }
        }
    }

    fun setLanguage(lang: String) { viewModelScope.launch { prefs.setLanguage(lang) } }
    fun setDohServer(url: String) { viewModelScope.launch { prefs.setDohServerUrl(url) } }
    fun setTlsFragment(enabled: Boolean) { viewModelScope.launch { prefs.setTlsFragmentEnabled(enabled) } }
    fun setMuxEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setMuxEnabled(enabled) } }
    fun setRoutingMode(mode: RoutingMode) { viewModelScope.launch { prefs.setRoutingMode(mode) } }
    fun setMtu(mtu: Int) { viewModelScope.launch { prefs.setMtu(mtu) } }
    fun setDarkTheme(dark: Boolean) { viewModelScope.launch { prefs.setDarkTheme(dark) } }
    fun clearLogs() { vpnRepo.clearLogs() }
}
