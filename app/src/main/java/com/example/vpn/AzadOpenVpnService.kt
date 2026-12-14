package com.example.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.AzadNetApp
import com.example.MainActivity
import com.example.R
import com.example.data.model.ConnectionOrigin
import com.example.data.model.TunnelEngineType
import com.example.data.model.VpnConnectionState
import com.tim.basevpn.state.ConnectionState
import com.tim.openvpn.OpenVPNThreadv3
import com.tim.openvpn.model.CIDRIP
import com.tim.openvpn.service.IOpenVPNService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.openvpn.ovpn3.ClientAPI_Event
import net.openvpn.ovpn3.ClientAPI_LogInfo
import net.openvpn.ovpn3.ClientAPI_ProvideCreds
import java.net.InetAddress

/**
 * Single-process OpenVPN3 VpnService for SoftEther VPN Gate relays and Amnezia OpenVPN profiles.
 * Uses OpenVPNThreadv3 (libovpn3.so) and streams real TLS/handshake/route events before marking Connected.
 */
class AzadOpenVpnService : VpnService(), IOpenVPNService {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ovpnThread: AzadOvpnThread? = null
    private var workerThread: Thread? = null
    private var statsJob: Job? = null
    private var timeoutWatchdogJob: Job? = null
    private var stopJob: Job? = null
    private var tunPfd: ParcelFileDescriptor? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var lastObservedNetworkHandle: Long? = null

    private var mtuValue: Int = 1500
    private var requestedMtu: Int = 1420
    private var bypassLan: Boolean = false
    private val customBypassCidrs = mutableListOf<String>()
    private var localIp: CIDRIP? = null
    private var localIpv6: String? = null
    private val dnsServers = mutableListOf<String>()
    private val includeRoutes = mutableListOf<CIDRIP>()
    private val excludeRoutes = mutableListOf<CIDRIP>()
    private val v6Routes = mutableListOf<String>()

    private var activeAttemptId: Long = 0L
    private var activeOrigin: ConnectionOrigin = ConnectionOrigin.HOME
    private var activeProfileId: String = ""
    private var activeProfileName: String = "SoftEther VPN Gate"
    private var activeProtocolLabel: String = "OpenVPN / SoftEther"
    private var startedAtMs: Long = 0L

    @Volatile
    private var isTunnelConnected: Boolean = false

    @Volatile
    private var isStopping: Boolean = false

    private val vpnStateRepo: VpnStateRepository
        get() = (application as AzadNetApp).vpnStateRepository

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                isServiceRunning = true
                stopJob?.cancel()
                stopJob = null
                activeAttemptId = intent.getLongExtra(EXTRA_ATTEMPT_ID, 0L)
                activeOrigin = runCatching {
                    ConnectionOrigin.valueOf(intent.getStringExtra(EXTRA_ORIGIN) ?: ConnectionOrigin.HOME.name)
                }.getOrDefault(ConnectionOrigin.HOME)
                activeProfileId = intent.getStringExtra(EXTRA_PROFILE_ID).orEmpty()
                activeProfileName = intent.getStringExtra(EXTRA_PROFILE_NAME) ?: "SoftEther VPN Gate"
                activeProtocolLabel = intent.getStringExtra(EXTRA_PROTOCOL_LABEL) ?: "OpenVPN / SoftEther"
                requestedMtu = intent.getIntExtra(EXTRA_MTU, 1420)
                bypassLan = intent.getBooleanExtra(EXTRA_BYPASS_LAN, false)
                customBypassCidrs.clear()
                intent.getStringArrayListExtra(EXTRA_CUSTOM_BYPASS_CIDRS)?.let { customBypassCidrs.addAll(it) }
                val ovpnText = intent.getStringExtra(EXTRA_OVPN_CONFIG)
                if (ovpnText.isNullOrBlank()) {
                    isServiceRunning = false
                    vpnStateRepo.updateState(
                        VpnConnectionState.Error("Empty OpenVPN configuration", origin = activeOrigin),
                        activeAttemptId
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                promoteToForeground("Connecting to $activeProfileName...")
                startOpenVpn(ovpnText, activeAttemptId, activeOrigin)
            }
            ACTION_STOP -> {
                stopOpenVpn()
            }
        }
        return START_NOT_STICKY
    }

    private fun startOpenVpn(rawOvpn: String, attemptId: Long, origin: ConnectionOrigin) {
        stopInternal(stopServiceAfter = false, attemptId = attemptId)
        isStopping = false
        isTunnelConnected = false
        resetTunParams()

        val normalized = normalizeOvpnForVpnGate(rawOvpn)
        vpnStateRepo.updateState(
            VpnConnectionState.Connecting(
                profileId = activeProfileId,
                profileName = activeProfileName,
                engineType = TunnelEngineType.OPENVPN,
                connectingPhase = "آماده‌سازی موتور OpenVPN3 برای $activeProfileName...",
                origin = origin
            ),
            attemptId
        )
        vpnStateRepo.appendLog("Starting OpenVPN3 (SoftEther/VPN Gate) [${origin.name}] for $activeProfileName")

        registerNetworkHandoverMonitor()

        timeoutWatchdogJob?.cancel()
        timeoutWatchdogJob = serviceScope.launch {
            delay(14_000L)
            if (!isTunnelConnected && !isStopping && vpnStateRepo.isCurrentAttempt(attemptId)) {
                vpnStateRepo.appendLog("OpenVPN3 handshake timed out after 14s for $activeProfileName")
                vpnStateRepo.updateState(
                    VpnConnectionState.Error("رله SoftEther پاسخ نداد (Timeout 14s)", origin = origin),
                    attemptId
                )
                stopInternal(stopServiceAfter = true, attemptId = attemptId)
            }
        }

        val threadClient = AzadOvpnThread(this, normalized, attemptId, origin)
        ovpnThread = threadClient
        val t = Thread({
            runCatching {
                threadClient.run()
            }.onFailure { err ->
                if (!isStopping && vpnStateRepo.isCurrentAttempt(attemptId)) {
                    vpnStateRepo.appendLog("OpenVPN3 thread error: ${err.message}")
                    vpnStateRepo.updateState(
                        VpnConnectionState.Error(err.message ?: "OpenVPN3 handshake failed", origin = origin),
                        attemptId
                    )
                }
            }
            // OpenVPNThreadv3.run() returns early without calling openvpnStopped() if setConfig() fails
            if (!isTunnelConnected && !isStopping && vpnStateRepo.isCurrentAttempt(attemptId)) {
                if (vpnStateRepo.connectionState.value !is VpnConnectionState.Error) {
                    vpnStateRepo.appendLog("OpenVPN3 stopped before handshake completed ($activeProfileName)")
                    vpnStateRepo.updateState(
                        VpnConnectionState.Error("پیکربندی یا اتصال رله OpenVPN/SoftEther نامعتبر است", origin = origin),
                        attemptId
                    )
                }
                stopInternal(stopServiceAfter = true, attemptId = attemptId)
            }
        }, "AzadOvpn3Thread")
        workerThread = t
        t.start()
    }

    private fun registerNetworkHandoverMonitor() {
        unregisterNetworkHandoverMonitor()
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        lastObservedNetworkHandle = cm.activeNetwork?.networkHandle
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val handle = network.networkHandle
                if (lastObservedNetworkHandle != null && lastObservedNetworkHandle != handle && !isStopping) {
                    lastObservedNetworkHandle = handle
                    vpnStateRepo.appendLog("Underlying network switched -> triggering OpenVPN3 seamless reconnect")
                    runCatching { ovpnThread?.networkChange() }
                } else {
                    lastObservedNetworkHandle = handle
                }
            }
        }
        networkCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unregisterNetworkHandoverMonitor() {
        networkCallback?.let { cb ->
            val cm = getSystemService(ConnectivityManager::class.java)
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        lastObservedNetworkHandle = null
    }

    private fun normalizeOvpnForVpnGate(raw: String): String {
        val blockedPrefixes = listOf(
            "script-security",
            "up ",
            "down ",
            "route-up",
            "plugin ",
            "persist-key",
            "persist-tun",
            "block-outside-dns"
        )
        val lines = raw.lines()
            .map { it.trim() }
            .filter { line ->
                line.isNotBlank() && blockedPrefixes.none { line.startsWith(it, ignoreCase = true) }
            }
            .toMutableList()

        if (lines.none { it.equals("client", ignoreCase = true) }) {
            lines.add(0, "client")
        }
        if (lines.none { it.startsWith("dev ", ignoreCase = true) }) {
            lines.add("dev tun")
        }
        if (lines.none { it.startsWith("data-ciphers", ignoreCase = true) }) {
            lines.add("data-ciphers AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-128-CBC:BF-CBC")
        }
        if (lines.none { it.startsWith("connect-retry", ignoreCase = true) }) {
            lines.add("connect-retry 2 5")
            lines.add("connect-retry-max 2")
        }
        if (lines.none { it.startsWith("resolv-retry", ignoreCase = true) }) {
            lines.add("resolv-retry 10")
        }
        if (lines.none { it.startsWith("auth-nocache", ignoreCase = true) }) {
            lines.add("auth-nocache")
        }
        return lines.joinToString("\n")
    }

    private fun resetTunParams() {
        mtuValue = 1500
        localIp = null
        localIpv6 = null
        dnsServers.clear()
        includeRoutes.clear()
        excludeRoutes.clear()
        v6Routes.clear()
    }

    private fun stopOpenVpn() {
        isStopping = true
        val closingAttemptId = activeAttemptId
        stopJob?.cancel()
        stopJob = serviceScope.launch {
            stopInternal(stopServiceAfter = true, attemptId = closingAttemptId)
        }
    }

    private fun stopInternal(stopServiceAfter: Boolean, attemptId: Long = activeAttemptId) {
        isTunnelConnected = false
        unregisterNetworkHandoverMonitor()
        timeoutWatchdogJob?.cancel()
        timeoutWatchdogJob = null
        statsJob?.cancel()
        statsJob = null
        runCatching { ovpnThread?.stopVPN() }
        ovpnThread = null
        workerThread = null
        runCatching { tunPfd?.close() }
        tunPfd = null

        if (stopServiceAfter) {
            isServiceRunning = false
            if (vpnStateRepo.isCurrentAttempt(attemptId) && vpnStateRepo.connectionState.value !is VpnConnectionState.Error) {
                vpnStateRepo.updateState(VpnConnectionState.Disconnected, attemptId)
            }
            if (vpnStateRepo.isCurrentAttempt(attemptId) || vpnStateRepo.connectionState.value is VpnConnectionState.Disconnected) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
            }
        }
    }

    override fun onRevoke() {
        vpnStateRepo.appendLog("VPN permission revoked by system (OpenVPN3)")
        stopOpenVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        isServiceRunning = false
        isStopping = true
        stopInternal(stopServiceAfter = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    // ---- IOpenVPNService implementation ----

    override fun setMtu(mtu: Int) {
        if (mtu > 0) mtuValue = mtu
    }

    override fun addDNS(dns: String?) {
        if (!dns.isNullOrBlank() && !dnsServers.contains(dns)) {
            dnsServers.add(dns)
        }
    }

    override fun addRoute(route: CIDRIP?, include: Boolean) {
        if (route != null) {
            if (include) includeRoutes.add(route) else excludeRoutes.add(route)
        }
    }

    override fun addRoute(dest: String?, mask: String?, gateway: String?, device: String?) {
        if (!dest.isNullOrBlank()) {
            val prefix = netmaskToPrefixLen(mask)
            includeRoutes.add(CIDRIP(dest, prefix))
        }
    }

    private fun netmaskToPrefixLen(mask: String?): Int {
        if (mask.isNullOrBlank()) return 32
        mask.toIntOrNull()?.let { return it.coerceIn(0, 32) }
        return runCatching {
            val bytes = InetAddress.getByName(mask).address
            bytes.sumOf { Integer.bitCount(it.toInt() and 0xFF) }
        }.getOrDefault(32)
    }

    override fun addRoutev6(network: String?, device: String?) {
        if (!network.isNullOrBlank()) v6Routes.add(network)
    }

    override fun setDomain(domain: String?) {}

    override fun addHttpProxy(proxy: String?, port: Int): Boolean = false

    override fun openTun(): ParcelFileDescriptor {
        val builder = Builder()
        builder.setSession("AzadNet SoftEther ($activeProfileName)")
        builder.setMtu(requestedMtu.coerceIn(1200, mtuValue.coerceIn(1200, 1600)))

        val ip = localIp
        if (ip != null) {
            builder.addAddress(ip.ip, ip.len)
        } else {
            builder.addAddress("10.8.0.2", 24)
        }

        val hasV6Config = !localIpv6.isNullOrBlank() || v6Routes.isNotEmpty()
        localIpv6?.takeIf { it.contains("/") }?.let { v6 ->
            val parts = v6.split("/")
            val addr = parts.getOrNull(0)
            val prefix = parts.getOrNull(1)?.toIntOrNull()
            if (!addr.isNullOrBlank() && prefix != null) {
                runCatching { builder.addAddress(addr, prefix) }
            }
        }

        if (includeRoutes.isEmpty()) {
            builder.addRoute("0.0.0.0", 0)
        } else {
            includeRoutes.forEach { cidr ->
                runCatching { builder.addRoute(cidr.ip, cidr.len) }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            excludeRoutes.forEach { cidr ->
                runCatching {
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(cidr.ip), cidr.len))
                }
            }
            if (bypassLan) {
                listOf("10.0.0.0" to 8, "172.16.0.0" to 12, "192.168.0.0" to 16, "100.64.0.0" to 10).forEach { (net, pfx) ->
                    runCatching { builder.excludeRoute(IpPrefix(InetAddress.getByName(net), pfx)) }
                }
            }
            customBypassCidrs.forEach { cidr ->
                val parts = cidr.split("/")
                val ipStr = parts.getOrNull(0)?.trim()
                val pfx = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 32
                if (!ipStr.isNullOrBlank()) {
                    runCatching { builder.excludeRoute(IpPrefix(InetAddress.getByName(ipStr), pfx)) }
                }
            }
        }

        if (hasV6Config) {
            v6Routes.forEach { net ->
                val parts = net.split("/")
                val addr = parts.getOrNull(0)
                val prefix = parts.getOrNull(1)?.toIntOrNull()
                if (!addr.isNullOrBlank() && prefix != null) {
                    runCatching { builder.addRoute(addr, prefix) }
                }
            }
        } else {
            // Blackhole IPv6 inside TUN so cellular carrier IPv6 cannot leak traffic past an IPv4 OpenVPN tunnel
            runCatching {
                builder.addAddress("fdfe:dcba:9876::2", 64)
                builder.addRoute("::", 0)
            }
        }

        val validPublicOrTunnelDns = dnsServers.filter { dns ->
            !dns.startsWith("127.") && !dns.startsWith("10.10.34.")
        }
        val hasPublicDns = validPublicOrTunnelDns.any { !isPrivateIpLiteral(it) }
        if (validPublicOrTunnelDns.isEmpty()) {
            builder.addDnsServer("1.1.1.1")
            builder.addDnsServer("1.0.0.1")
        } else {
            validPublicOrTunnelDns.forEach { dns ->
                runCatching { builder.addDnsServer(dns) }
            }
            if (!hasPublicDns) {
                runCatching { builder.addDnsServer("1.1.1.1") }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val pfd = builder.establish() ?: throw IllegalStateException("Failed to establish OpenVPN3 TUN")
        tunPfd = pfd
        return pfd
    }

    private fun isPrivateIpLiteral(ip: String): Boolean {
        return ip.startsWith("10.") ||
            ip.startsWith("192.168.") ||
            ip.startsWith("127.") ||
            (ip.startsWith("172.") && (ip.split(".").getOrNull(1)?.toIntOrNull() ?: 0) in 16..31)
    }

    override fun setLocalIP(cidrip: CIDRIP?) {
        localIp = cidrip
    }

    override fun setLocalIPv6(ipv6addr: String?) {
        localIpv6 = ipv6addr
    }

    override fun protectFd(fd: Int): Boolean = protect(fd)

    override fun trigger_sso(info: String?) {
        if (!info.isNullOrBlank()) vpnStateRepo.appendLog("[OVPN3 Info] $info")
    }

    override val ctResolver: ContentResolver?
        get() = contentResolver

    override val connectivityManager: ConnectivityManager?
        get() = getSystemService(ConnectivityManager::class.java)

    override fun openvpnStopped() {
        val attemptId = activeAttemptId
        if (!isStopping && !isTunnelConnected && vpnStateRepo.isCurrentAttempt(attemptId) && vpnStateRepo.connectionState.value is VpnConnectionState.Connecting) {
            vpnStateRepo.updateState(
                VpnConnectionState.Error("اتصال به سرور SoftEther VPN Gate برقرار نشد", origin = activeOrigin),
                attemptId
            )
        }
        stopInternal(stopServiceAfter = true, attemptId = attemptId)
    }

    override fun updateStateThread(state: ConnectionState) {
        val attemptId = activeAttemptId
        val origin = activeOrigin
        if (!vpnStateRepo.isCurrentAttempt(attemptId)) return
        when (state) {
            ConnectionState.CONNECTED -> {
                if (!isTunnelConnected && !isStopping) {
                    timeoutWatchdogJob?.cancel()
                    timeoutWatchdogJob = null
                    isTunnelConnected = true
                    startedAtMs = System.currentTimeMillis()
                    vpnStateRepo.appendLog("OpenVPN3 tunnel CONNECTED [${origin.name}]: $activeProfileName")
                    vpnStateRepo.updateState(
                        VpnConnectionState.Connected(
                            profileId = activeProfileId,
                            profileName = activeProfileName,
                            protocolLabel = activeProtocolLabel,
                            engineType = TunnelEngineType.OPENVPN,
                            startedAtMs = startedAtMs,
                            origin = origin
                        ),
                        attemptId
                    )
                    promoteToForeground("Connected: $activeProfileName (SoftEther)")
                    startStatsPoller(attemptId, origin)
                }
            }
            ConnectionState.DISCONNECTED -> {
                if (!isStopping && isTunnelConnected) {
                    isTunnelConnected = false
                    vpnStateRepo.updateState(VpnConnectionState.Disconnected, attemptId)
                }
            }
            else -> Unit
        }
    }

    private fun startStatsPoller(attemptId: Long, origin: ConnectionOrigin) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var prevRx = 0L
            var prevTx = 0L
            while (isActive && isTunnelConnected && vpnStateRepo.isCurrentAttempt(attemptId)) {
                delay(1000L)
                val thread = ovpnThread ?: break
                runCatching {
                    val ts = thread.transport_stats()
                    val rx = ts.bytesIn
                    val tx = ts.bytesOut
                    val downBps = (rx - prevRx).coerceAtLeast(0L)
                    val upBps = (tx - prevTx).coerceAtLeast(0L)
                    prevRx = rx
                    prevTx = tx
                    if (isTunnelConnected && vpnStateRepo.isCurrentAttempt(attemptId)) {
                        vpnStateRepo.updateState(
                            VpnConnectionState.Connected(
                                profileId = activeProfileId,
                                profileName = activeProfileName,
                                protocolLabel = activeProtocolLabel,
                                engineType = TunnelEngineType.OPENVPN,
                                startedAtMs = startedAtMs,
                                uplinkBps = upBps,
                                downlinkBps = downBps,
                                uplinkTotal = tx,
                                downlinkTotal = rx,
                                activeConnections = 1,
                                origin = origin
                            ),
                            attemptId
                        )
                    }
                }
            }
        }
    }

    private inner class AzadOvpnThread(
        service: IOpenVPNService,
        config: String,
        private val attemptId: Long,
        private val origin: ConnectionOrigin
    ) : OpenVPNThreadv3(service, config) {

        override fun log(arg0: ClientAPI_LogInfo?) {
            arg0?.text?.trim()?.takeIf { it.isNotBlank() }?.let {
                vpnStateRepo.appendLog("[OVPN3] $it")
            }
            super.log(arg0)
        }

        override fun event(arg0: ClientAPI_Event?) {
            if (arg0 != null && vpnStateRepo.isCurrentAttempt(attemptId)) {
                val name = arg0.name.orEmpty()
                val info = arg0.info.orEmpty()
                vpnStateRepo.appendLog("[OVPN3 Event] $name ${if (info.isNotBlank()) "($info)" else ""}")

                if (!isTunnelConnected && !isStopping) {
                    val phaseText = when (name) {
                        "RESOLVE" -> "در حال یافتن آدرس سرور SoftEther..."
                        "WAIT" -> "انتظار برای پاسخ سرور OpenVPN..."
                        "CONNECTING" -> "در حال هندشیک TLS با رله VPN Gate..."
                        "GET_CONFIG" -> "دریافت پیکربندی شبکه از سرور..."
                        "ASSIGN_IP" -> "اختصاص IP و ساخت تونل امن..."
                        "ADD_ROUTES" -> "تنظیم مسیرهای ترافیک گوشی..."
                        "RECONNECTING" -> "تلاش مجدد برای برقراری هندشیک..."
                        else -> null
                    }
                    if (phaseText != null) {
                        vpnStateRepo.updateState(
                            VpnConnectionState.Connecting(
                                profileId = activeProfileId,
                                profileName = activeProfileName,
                                engineType = TunnelEngineType.OPENVPN,
                                connectingPhase = phaseText,
                                origin = origin
                            ),
                            attemptId
                        )
                    }
                }

                if (name == "AUTH_FAILED") {
                    runCatching {
                        provide_creds(ClientAPI_ProvideCreds().apply {
                            username = "vpn"
                            password = "vpn"
                            cachePassword = false
                        })
                    }
                }

                if (arg0.fatal || (arg0.error && name != "AUTH_FAILED")) {
                    val msg = info.ifBlank { name.ifBlank { "OpenVPN3 connection error" } }
                    vpnStateRepo.updateState(VpnConnectionState.Error(msg, origin = origin), attemptId)
                }
            }
            super.event(arg0)
        }
    }

    private fun promoteToForeground(statusText: String) {
        val mgr = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AzadNet VPN Tunnel",
                NotificationManager.IMPORTANCE_LOW
            )
            mgr?.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, AzadOpenVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("AzadNet VPN (SoftEther)")
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_disconnect), stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    companion object {
        @Volatile
        var isServiceRunning: Boolean = false
            internal set
        const val ACTION_START = "com.example.vpn.ACTION_START_OPENVPN"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP_OPENVPN"
        const val EXTRA_ATTEMPT_ID = "attempt_id"
        const val EXTRA_ORIGIN = "origin"
        const val EXTRA_PROFILE_ID = "profile_id"
        const val EXTRA_PROFILE_NAME = "profile_name"
        const val EXTRA_PROTOCOL_LABEL = "protocol_label"
        const val EXTRA_OVPN_CONFIG = "ovpn_config"
        const val EXTRA_MTU = "mtu"
        const val EXTRA_BYPASS_LAN = "bypass_lan"
        const val EXTRA_CUSTOM_BYPASS_CIDRS = "custom_bypass_cidrs"
        private const val CHANNEL_ID = "azadnet_vpn_channel"
        private const val NOTIF_ID = 4402
    }
}
