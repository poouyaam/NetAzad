package com.example.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import com.example.AzadNetApp
import com.example.MainActivity
import com.example.R
import com.example.core.network.DohDns
import com.example.data.model.ConnectionOrigin
import com.example.data.model.TunnelEngineType
import com.example.data.model.VpnConnectionState
import io.nekohasekai.libbox.CommandClient
import io.nekohasekai.libbox.CommandClientHandler
import io.nekohasekai.libbox.CommandClientOptions
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionEvents
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.ExchangeContext
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.LogIterator
import io.nekohasekai.libbox.NetworkInterface
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification
import io.nekohasekai.libbox.OutboundGroupIterator
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.ServiceStatusMessage
import io.nekohasekai.libbox.StatusMessage
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.Collections
import java.util.concurrent.TimeUnit

class AzadBoxVpnService : VpnService(), PlatformInterface, CommandServerHandler {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startJob: Job? = null
    private var stopJob: Job? = null
    private var tunPfd: ParcelFileDescriptor? = null
    private var commandServer: CommandServer? = null
    private var commandClient: CommandClient? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var underlyingNetwork: Network? = null
    private val dohDns by lazy { DohDns() }

    private var activeAttemptId: Long = 0L
    private var activeOrigin: ConnectionOrigin = ConnectionOrigin.HOME
    private var activeProfileId: String = ""
    private var activeProfileName: String = "Sing-Box"
    private var activeProtocolLabel: String = "VLESS"
    private var startedAtMs: Long = 0L
    @Volatile
    private var isRunning: Boolean = false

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
                activeProfileName = intent.getStringExtra(EXTRA_PROFILE_NAME) ?: "Sing-Box"
                activeProtocolLabel = intent.getStringExtra(EXTRA_PROTOCOL_LABEL) ?: "Proxy"
                val mixedPort = intent.getIntExtra(EXTRA_MIXED_PORT, 0)
                val configJson = intent.getStringExtra(EXTRA_CONFIG_JSON)
                if (configJson.isNullOrBlank()) {
                    isServiceRunning = false
                    vpnStateRepo.updateState(
                        VpnConnectionState.Error("Empty Sing-Box configuration", origin = activeOrigin),
                        activeAttemptId
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                promoteToForeground("Connecting to $activeProfileName...")
                startEngine(configJson, mixedPort, activeAttemptId, activeOrigin)
            }
            ACTION_STOP -> {
                stopEngine()
            }
        }
        return START_NOT_STICKY
    }

    private fun startEngine(configJson: String, mixedPort: Int, attemptId: Long, origin: ConnectionOrigin) {
        val prevStartJob = startJob
        startJob = serviceScope.launch {
            runCatching { prevStartJob?.cancel(); prevStartJob?.join() }
            try {
                vpnStateRepo.updateState(
                    VpnConnectionState.Connecting(
                        profileId = activeProfileId,
                        profileName = activeProfileName,
                        engineType = TunnelEngineType.SING_BOX,
                        connectingPhase = "بررسی و بارگذاری هسته Sing-Box...",
                        origin = origin
                    ),
                    attemptId
                )
                (application as AzadNetApp).ensureLibboxInitialized()
                stopEngineInternal(stopServiceAfter = false, attemptId = attemptId)
                Libbox.checkConfig(configJson)

                val server = Libbox.newCommandServer(this@AzadBoxVpnService, this@AzadBoxVpnService)
                commandServer = server
                server.start()
                server.startOrReloadService(configJson, OverrideOptions())

                vpnStateRepo.updateState(
                    VpnConnectionState.Connecting(
                        profileId = activeProfileId,
                        profileName = activeProfileName,
                        engineType = TunnelEngineType.SING_BOX,
                        connectingPhase = "در حال تست هندشیک TLS/Proxy و عبور ترافیک...",
                        origin = origin
                    ),
                    attemptId
                )

                val handshakeStartMs = System.currentTimeMillis()
                if (mixedPort > 0) {
                    val probeResult = verifyProxyTunnelConnectivity(mixedPort)
                    if (!isActive || !vpnStateRepo.isCurrentAttempt(attemptId)) return@launch
                    if (probeResult.isFailure) {
                        val errMsg = probeResult.exceptionOrNull()?.message ?: "Proxy handshake failed"
                        vpnStateRepo.appendLog("Sing-Box handshake verification failed: $errMsg")
                        vpnStateRepo.updateState(
                            VpnConnectionState.Error("سرور Sing-Box پاسخ نداد: $errMsg", origin = origin),
                            attemptId
                        )
                        stopEngineInternal(stopServiceAfter = true, attemptId = attemptId)
                        return@launch
                    }
                    vpnStateRepo.activeMixedPort = mixedPort
                    val elapsed = (System.currentTimeMillis() - handshakeStartMs).coerceAtLeast(1L)
                    vpnStateRepo.appendLog("Sing-Box proxy egress verified in ${elapsed}ms via 127.0.0.1:$mixedPort")
                }

                isRunning = true
                startedAtMs = System.currentTimeMillis()
                vpnStateRepo.updateState(
                    VpnConnectionState.Connected(
                        profileId = activeProfileId,
                        profileName = activeProfileName,
                        protocolLabel = activeProtocolLabel,
                        engineType = TunnelEngineType.SING_BOX,
                        startedAtMs = startedAtMs,
                        origin = origin
                    ),
                    attemptId
                )
                vpnStateRepo.appendLog("Sing-Box tunnel VERIFIED & UP: $activeProfileName")
                promoteToForeground("Connected: $activeProfileName ($activeProtocolLabel)")
                startCommandClientStats(attemptId, origin)
            } catch (_: CancellationException) {
                // Normal cancellation
            } catch (t: Throwable) {
                vpnStateRepo.appendLog("Sing-Box error: ${t.message}")
                vpnStateRepo.updateState(
                    VpnConnectionState.Error(t.message ?: "Sing-Box engine failed to start", origin = origin),
                    attemptId
                )
                stopEngineInternal(stopServiceAfter = true, attemptId = attemptId)
            }
        }
    }

    private suspend fun verifyProxyTunnelConnectivity(socksPort: Int): Result<Unit> {
        val proxyClient = OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort)))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()

        val probeUrls = listOf(
            "https://cp.cloudflare.com/generate_204",
            "https://www.gstatic.com/generate_204",
            "https://1.1.1.1/cdn-cgi/trace"
        )
        var lastError: Throwable? = null

        delay(400L)
        for (attempt in 0 until 4) {
            val url = probeUrls[attempt % probeUrls.size]
            val result = runCatching {
                val req = Request.Builder().url(url).build()
                proxyClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 204) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                }
            }
            if (result.isSuccess) return Result.success(Unit)
            lastError = result.exceptionOrNull()
            delay(450L)
        }
        return Result.failure(lastError ?: IllegalStateException("Tunnel egress probe failed"))
    }

    private fun startCommandClientStats(attemptId: Long, origin: ConnectionOrigin) {
        runCatching {
            val options = CommandClientOptions().apply {
                addCommand(Libbox.CommandStatus)
                addCommand(Libbox.CommandLog)
                statusInterval = 1_000_000_000L // 1s in ns
            }
            val client = Libbox.newCommandClient(object : CommandClientHandler {
                override fun clearLogs() {}
                override fun connected() {}
                override fun disconnected(message: String?) {}
                override fun initializeClashMode(modeList: StringIterator?, currentMode: String?) {}
                override fun setDefaultLogLevel(level: Int) {}
                override fun updateClashMode(newMode: String?) {}
                override fun writeConnectionEvents(events: ConnectionEvents?) {}
                override fun writeGroups(groups: OutboundGroupIterator?) {}
                override fun writeServiceStatus(message: ServiceStatusMessage?) {}

                override fun writeLogs(messageList: LogIterator?) {
                    while (messageList != null && messageList.hasNext()) {
                        val entry = messageList.next()
                        entry?.message?.takeIf { it.isNotBlank() }?.let { vpnStateRepo.appendLog(it) }
                    }
                }

                override fun writeStatus(message: StatusMessage?) {
                    if (message != null && isRunning && vpnStateRepo.isCurrentAttempt(attemptId)) {
                        vpnStateRepo.updateState(
                            VpnConnectionState.Connected(
                                profileId = activeProfileId,
                                profileName = activeProfileName,
                                protocolLabel = activeProtocolLabel,
                                engineType = TunnelEngineType.SING_BOX,
                                startedAtMs = startedAtMs,
                                uplinkBps = message.uplink,
                                downlinkBps = message.downlink,
                                uplinkTotal = message.uplinkTotal,
                                downlinkTotal = message.downlinkTotal,
                                activeConnections = message.connectionsIn,
                                origin = origin
                            ),
                            attemptId
                        )
                    }
                }
            }, options)
            commandClient = client
            client.connect()
        }
    }

    private fun stopEngine() {
        startJob?.cancel()
        startJob = null
        val closingAttemptId = activeAttemptId
        stopJob?.cancel()
        stopJob = serviceScope.launch {
            stopEngineInternal(stopServiceAfter = true, attemptId = closingAttemptId)
        }
    }

    private fun stopEngineInternal(stopServiceAfter: Boolean, attemptId: Long = activeAttemptId) {
        isRunning = false
        vpnStateRepo.activeMixedPort = null
        runCatching { commandClient?.disconnect() }
        commandClient = null
        runCatching { commandServer?.closeService() }
        runCatching { commandServer?.close() }
        commandServer = null
        runCatching { tunPfd?.close() }
        tunPfd = null
        unregisterDefaultMonitor()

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
        vpnStateRepo.appendLog("VPN permission revoked by system")
        stopEngine()
        super.onRevoke()
    }

    override fun onDestroy() {
        isServiceRunning = false
        startJob?.cancel()
        stopEngineInternal(stopServiceAfter = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    // ---- PlatformInterface ----

    override fun openTun(options: TunOptions): Int {
        val builder = Builder()
        builder.setSession("AzadNet ($activeProfileName)")
        builder.setMtu(options.mtu.takeIf { it > 0 } ?: 1280)

        var hasV4Addr = false
        val inet4 = options.inet4Address
        while (inet4.hasNext()) {
            val prefix = inet4.next()
            builder.addAddress(prefix.address(), prefix.prefix())
            hasV4Addr = true
        }
        if (!hasV4Addr) builder.addAddress("172.19.0.1", 30)

        val inet6 = options.inet6Address
        while (inet6.hasNext()) {
            val prefix = inet6.next()
            builder.addAddress(prefix.address(), prefix.prefix())
        }

        if (options.autoRoute) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                var hasRoute = false
                val r4 = options.inet4RouteAddress
                while (r4.hasNext()) {
                    val p = r4.next()
                    builder.addRoute(p.address(), p.prefix())
                    hasRoute = true
                }
                if (!hasRoute) builder.addRoute("0.0.0.0", 0)

                val r6 = options.inet6RouteAddress
                while (r6.hasNext()) {
                    val p = r6.next()
                    builder.addRoute(p.address(), p.prefix())
                }

                val ex4 = options.inet4RouteExcludeAddress
                while (ex4.hasNext()) {
                    val p = ex4.next()
                    runCatching {
                        builder.excludeRoute(IpPrefix(InetAddress.getByName(p.address()), p.prefix()))
                    }
                }
                val ex6 = options.inet6RouteExcludeAddress
                while (ex6.hasNext()) {
                    val p = ex6.next()
                    runCatching {
                        builder.excludeRoute(IpPrefix(InetAddress.getByName(p.address()), p.prefix()))
                    }
                }
            } else {
                // On Android < 13, Builder.excludeRoute is unavailable; use Sing-Box computed inverse route ranges
                var hasRange4 = false
                val rr4 = options.inet4RouteRange
                while (rr4.hasNext()) {
                    val p = rr4.next()
                    builder.addRoute(p.address(), p.prefix())
                    hasRange4 = true
                }
                if (!hasRange4) {
                    val r4 = options.inet4RouteAddress
                    while (r4.hasNext()) {
                        val p = r4.next()
                        builder.addRoute(p.address(), p.prefix())
                        hasRange4 = true
                    }
                }
                if (!hasRange4) builder.addRoute("0.0.0.0", 0)

                var hasRange6 = false
                val rr6 = options.inet6RouteRange
                while (rr6.hasNext()) {
                    val p = rr6.next()
                    builder.addRoute(p.address(), p.prefix())
                    hasRange6 = true
                }
                if (!hasRange6) {
                    val r6 = options.inet6RouteAddress
                    while (r6.hasNext()) {
                        val p = r6.next()
                        builder.addRoute(p.address(), p.prefix())
                    }
                }
            }
        }

        runCatching { options.dnsServerAddress?.value }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { builder.addDnsServer(it) }
            ?: builder.addDnsServer("172.19.0.2")

        runCatching { builder.addDisallowedApplication(packageName) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val pfd = builder.establish() ?: throw IllegalStateException("Failed to establish Android VPN TUN")
        tunPfd = pfd
        return pfd.fd
    }

    override fun autoDetectInterfaceControl(fd: Int) {
        protect(fd)
    }

    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener?) {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        unregisterDefaultMonitor()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                notifyInterface(cm, network, listener)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                    notifyInterface(cm, network, listener)
                }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
                notifyInterface(cm, network, listener)
            }

            override fun onLost(network: Network) {
                if (underlyingNetwork == network) {
                    underlyingNetwork = null
                }
                listener?.updateDefaultInterface("", -1, false, false)
            }
        }
        networkCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
        cm.activeNetwork?.let { active ->
            if (cm.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true) {
                notifyInterface(cm, active, listener)
            }
        }
    }

    private fun notifyInterface(
        cm: ConnectivityManager,
        network: Network,
        listener: InterfaceUpdateListener?
    ) {
        val caps = cm.getNetworkCapabilities(network) ?: return
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) return
        val lp = cm.getLinkProperties(network) ?: return
        val ifaceName = lp.interfaceName ?: return
        underlyingNetwork = network
        val ifaceIndex = runCatching {
            java.net.NetworkInterface.getByName(ifaceName)?.index ?: 0
        }.getOrDefault(0)
        val isExpensive = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        listener?.updateDefaultInterface(ifaceName, ifaceIndex, isExpensive, false)
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener?) {
        unregisterDefaultMonitor()
    }

    private fun unregisterDefaultMonitor() {
        networkCallback?.let { cb ->
            val cm = getSystemService(ConnectivityManager::class.java)
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        underlyingNetwork = null
    }

    override fun getInterfaces(): NetworkInterfaceIterator {
        val list = Collections.list(java.net.NetworkInterface.getNetworkInterfaces()).map { sysIf ->
            NetworkInterface().apply {
                index = sysIf.index
                name = sysIf.name
                mtu = runCatching { sysIf.mtu }.getOrDefault(1500)
                val addrList = sysIf.interfaceAddresses.mapNotNull { ia ->
                    ia.address.hostAddress?.substringBefore('%')?.let { "$it/${ia.networkPrefixLength}" }
                }
                addresses = ListStringIterator(addrList)
            }
        }
        return object : NetworkInterfaceIterator {
            private var pos = 0
            override fun hasNext(): Boolean = pos < list.size
            override fun next(): NetworkInterface = list[pos++]
        }
    }

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String?,
        sourcePort: Int,
        destinationAddress: String?,
        destinationPort: Int
    ): ConnectionOwner {
        val owner = ConnectionOwner()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !sourceAddress.isNullOrBlank() && !destinationAddress.isNullOrBlank()) {
            runCatching {
                val cm = getSystemService(ConnectivityManager::class.java)
                val proto = if (ipProtocol == OsConstants.IPPROTO_TCP) OsConstants.IPPROTO_TCP else OsConstants.IPPROTO_UDP
                val uid = cm.getConnectionOwnerUid(
                    proto,
                    InetSocketAddress(InetAddress.getByName(sourceAddress), sourcePort),
                    InetSocketAddress(InetAddress.getByName(destinationAddress), destinationPort)
                )
                if (uid != android.os.Process.INVALID_UID) {
                    owner.userId = uid
                    val pkgs = packageManager.getPackagesForUid(uid)
                    if (!pkgs.isNullOrEmpty()) {
                        owner.androidPackageName = pkgs[0]
                        val label = runCatching {
                            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkgs[0], 0)).toString()
                        }.getOrNull()
                        if (label != null) owner.userName = label
                    }
                }
            }
        }
        return owner
    }

    override fun clearDNSCache() {}
    override fun includeAllNetworks(): Boolean = false
    override fun localDNSTransport(): LocalDNSTransport = object : LocalDNSTransport {
        override fun raw(): Boolean = false

        override fun exchange(ctx: ExchangeContext?, message: ByteArray?) {
            // Raw DNS wire format is bypassed when raw() returns false
        }

        override fun lookup(ctx: ExchangeContext?, network: String?, domain: String?) {
            if (ctx == null || domain.isNullOrBlank()) return
            try {
                val cm = getSystemService(ConnectivityManager::class.java)
                val targetNet = underlyingNetwork ?: cm?.activeNetwork?.takeIf { net ->
                    cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true
                }
                val systemResolved = runCatching {
                    if (targetNet != null) targetNet.getAllByName(domain).toList()
                    else InetAddress.getAllByName(domain).toList()
                }.getOrDefault(emptyList())

                // Detect ISP DNS sinkhole (e.g. 10.10.34.x) and fall back to encrypted DoH via 1.1.1.1
                val hasPoisonedIp = systemResolved.any { it.hostAddress?.startsWith("10.10.34.") == true }
                val finalAddrs = if (systemResolved.isEmpty() || hasPoisonedIp) {
                    runCatching { dohDns.lookup(domain) }.getOrDefault(systemResolved)
                } else {
                    systemResolved
                }

                val filtered = when (network) {
                    "ip4" -> finalAddrs.filterIsInstance<java.net.Inet4Address>()
                    "ip6" -> finalAddrs.filterIsInstance<java.net.Inet6Address>()
                    else -> finalAddrs
                }.ifEmpty { finalAddrs }

                if (filtered.isEmpty()) {
                    ctx.errorCode(3)
                } else {
                    ctx.success(filtered.mapNotNull { it.hostAddress }.joinToString("\n"))
                }
            } catch (_: Throwable) {
                ctx.errorCode(2)
            }
        }
    }
    override fun readWIFIState(): WIFIState? = null
    override fun sendNotification(notification: Notification?) {
        notification?.body?.let { vpnStateRepo.appendLog(it) }
    }

    override fun systemCertificates(): StringIterator = ListStringIterator(emptyList())
    override fun underNetworkExtension(): Boolean = false
    override fun useProcFS(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    // ---- CommandServerHandler ----

    override fun getSystemProxyStatus(): SystemProxyStatus = SystemProxyStatus().apply {
        available = false
        enabled = false
    }

    override fun serviceReload() {}
    override fun serviceStop() {
        stopEngine()
    }

    override fun setSystemProxyEnabled(enabled: Boolean) {}
    override fun writeDebugMessage(message: String?) {
        message?.takeIf { it.isNotBlank() }?.let { vpnStateRepo.appendLog(it) }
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
            1,
            Intent(this, AzadBoxVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("AzadNet VPN")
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

    private class ListStringIterator(private val items: List<String>) : StringIterator {
        private var idx = 0
        override fun hasNext(): Boolean = idx < items.size
        override fun len(): Int = items.size
        override fun next(): String = items[idx++]
    }

    companion object {
        @Volatile
        var isServiceRunning: Boolean = false
            internal set
        const val ACTION_START = "com.example.vpn.ACTION_START_SINGBOX"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP_SINGBOX"
        const val EXTRA_ATTEMPT_ID = "attempt_id"
        const val EXTRA_ORIGIN = "origin"
        const val EXTRA_PROFILE_ID = "profile_id"
        const val EXTRA_PROFILE_NAME = "profile_name"
        const val EXTRA_PROTOCOL_LABEL = "protocol_label"
        const val EXTRA_CONFIG_JSON = "config_json"
        const val EXTRA_MIXED_PORT = "mixed_port"
        private const val CHANNEL_ID = "azadnet_vpn_channel"
        private const val NOTIF_ID = 4401
    }
}
