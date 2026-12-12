package com.example.vpn

import android.content.Context
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConnectionOrigin
import com.example.data.model.TunnelEngineType
import com.example.data.model.VpnConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.amnezia.awg.backend.GoBackend
import org.amnezia.awg.backend.NoopTunnelActionHandler
import org.amnezia.awg.backend.Tunnel
import org.amnezia.awg.config.Config
import java.io.ByteArrayInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Real AmneziaWG & WireGuard VPN backend powered by org.amnezia.awg.backend.GoBackend.
 * Waits for a real Noise IKpsk2 cryptographic handshake & RX packet verification
 * before transitioning from Connecting to Connected.
 */
class AmneziaTunnelManager(
    context: Context,
    private val vpnStateRepo: VpnStateRepository
) {
    private val appContext = context.applicationContext
    private val backend: GoBackend by lazy { GoBackend(appContext, NoopTunnelActionHandler()) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunnelMutex = Mutex()

    private val probeHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()

    private var statsJob: Job? = null
    private var handshakeJob: Job? = null
    private var activeTunnel: Tunnel? = null
    private var activeConfig: Config? = null

    fun startTunnel(
        profile: VpnProfileEntity,
        confText: String,
        attemptId: Long = vpnStateRepo.activeAttemptId,
        origin: ConnectionOrigin = ConnectionOrigin.HOME
    ) {
        handshakeJob?.cancel()
        handshakeJob = scope.launch {
            try {
                lateinit var tunnel: Tunnel
                val parsedConfig = Config.parse(ByteArrayInputStream(confText.toByteArray(Charsets.UTF_8)))
                val sanitizedName = profile.name
                    .replace(Regex("[^a-zA-Z0-9_=+.-]"), "_")
                    .take(Tunnel.NAME_MAX_LENGTH)
                    .ifBlank { "azad_awg" }

                tunnel = object : Tunnel {
                    override fun getName(): String = sanitizedName
                    override fun onStateChange(newState: Tunnel.State) {
                        vpnStateRepo.appendLog("AmneziaWG state -> $newState")
                        if (newState == Tunnel.State.DOWN &&
                            vpnStateRepo.isCurrentAttempt(attemptId) &&
                            vpnStateRepo.connectionState.value is VpnConnectionState.Connected
                        ) {
                            vpnStateRepo.updateState(VpnConnectionState.Disconnected, attemptId)
                        }
                    }

                    override fun isIpv4ResolutionPreferred(): Boolean = true
                }

                tunnelMutex.withLock {
                    stopTunnelInternal()
                    if (!vpnStateRepo.isCurrentAttempt(attemptId)) return@launch

                    vpnStateRepo.updateState(
                        VpnConnectionState.Connecting(
                            profileId = profile.id,
                            profileName = profile.name,
                            engineType = TunnelEngineType.AMNEZIA_WG,
                            connectingPhase = "پیکربندی اینترفیس تونل و مبهم‌سازی AmneziaWG...",
                            origin = origin
                        ),
                        attemptId
                    )

                    activeTunnel = tunnel
                    activeConfig = parsedConfig

                    val firstAttempt = runCatching {
                        backend.setState(tunnel, Tunnel.State.UP, parsedConfig)
                    }
                    if (firstAttempt.isFailure) {
                        delay(350L)
                        if (!vpnStateRepo.isCurrentAttempt(attemptId)) {
                            stopTunnelInternal()
                            return@launch
                        }
                        backend.setState(tunnel, Tunnel.State.UP, parsedConfig)
                    }
                }

                if (!vpnStateRepo.isCurrentAttempt(attemptId)) {
                    tunnelMutex.withLock { stopTunnelInternal() }
                    return@launch
                }

                vpnStateRepo.appendLog("AmneziaWG interface UP [${origin.name}], initiating Noise IKpsk2 handshake -> ${profile.serverAddress}:${profile.serverPort}")
                vpnStateRepo.updateState(
                    VpnConnectionState.Connecting(
                        profileId = profile.id,
                        profileName = profile.name,
                        engineType = TunnelEngineType.AMNEZIA_WG,
                        connectingPhase = "ارسال بسته آزمایشی و انتظار برای هندشیک رمزنگاری شده...",
                        origin = origin
                    ),
                    attemptId
                )

                // Give Android ConnectivityManager a brief window to bind default routes to tun0, then probe
                val triggerJob = launch {
                    delay(450L)
                    repeat(4) { attempt ->
                        if (!isActive || activeTunnel !== tunnel || !vpnStateRepo.isCurrentAttempt(attemptId)) return@launch
                        sendTunProbePacket()
                        delay(if (attempt == 0) 1100L else 1800L)
                    }
                }

                val handshakeStartMs = System.currentTimeMillis()
                var handshakeVerified = false
                var lastRx = 0L
                for (step in 1..32) { // up to ~8 seconds (32 * 250ms)
                    if (!isActive || activeTunnel !== tunnel || !vpnStateRepo.isCurrentAttempt(attemptId)) {
                        triggerJob.cancel()
                        return@launch
                    }
                    delay(250L)

                    val stats = runCatching { backend.getStatistics(tunnel) }.getOrNull()
                    if (stats != null) {
                        lastRx = stats.totalRx()
                        val hasPeerHandshake = stats.peers().any { key ->
                            (stats.peer(key)?.latestHandshakeEpochMillis() ?: 0L) > 0L
                        }
                        if (hasPeerHandshake || lastRx > 0L) {
                            handshakeVerified = true
                            break
                        }
                    }

                    val elapsedMs = System.currentTimeMillis() - handshakeStartMs
                    val phase = when {
                        elapsedMs > 5000L -> "تایید پاسخ نهایی از سرور ${profile.serverAddress}:${profile.serverPort}..."
                        elapsedMs > 2000L -> "در حال تبادل کلیدهای Noise IKpsk2 با سرور..."
                        else -> "ارسال بسته آزمایشی و انتظار برای هندشیک رمزنگاری شده..."
                    }
                    vpnStateRepo.updateState(
                        VpnConnectionState.Connecting(
                            profileId = profile.id,
                            profileName = profile.name,
                            engineType = TunnelEngineType.AMNEZIA_WG,
                            connectingPhase = phase,
                            origin = origin
                        ),
                        attemptId
                    )
                }
                triggerJob.cancel()

                if (!isActive || activeTunnel !== tunnel || !vpnStateRepo.isCurrentAttempt(attemptId)) return@launch

                if (!handshakeVerified) {
                    vpnStateRepo.appendLog("AmneziaWG handshake timed out after 8s for ${profile.serverAddress}:${profile.serverPort}")
                    tunnelMutex.withLock { stopTunnelInternal() }
                    vpnStateRepo.updateState(
                        VpnConnectionState.Error(
                            "هندشیک AmneziaWG برقرار نشد (${profile.serverAddress}:${profile.serverPort})",
                            origin = origin
                        ),
                        attemptId
                    )
                    return@launch
                }

                val handshakeDuration = (System.currentTimeMillis() - handshakeStartMs).coerceAtLeast(1L)
                val connectedAt = System.currentTimeMillis()
                vpnStateRepo.appendLog("AmneziaWG handshake verified in ${handshakeDuration}ms (rx=${lastRx}B) [${origin.name}]: ${profile.name}")
                vpnStateRepo.updateState(
                    VpnConnectionState.Connected(
                        profileId = profile.id,
                        profileName = profile.name,
                        protocolLabel = profile.protocolEnum().displayName,
                        engineType = TunnelEngineType.AMNEZIA_WG,
                        startedAtMs = connectedAt,
                        origin = origin
                    ),
                    attemptId
                )
                startStatsPoller(tunnel, profile, connectedAt, attemptId, origin)
            } catch (_: CancellationException) {
                // Normal cancellation on disconnect or tunnel switch
            } catch (t: Throwable) {
                vpnStateRepo.appendLog("AmneziaWG start failed: ${t.message}")
                tunnelMutex.withLock { stopTunnelInternal() }
                vpnStateRepo.updateState(
                    VpnConnectionState.Error(t.message ?: "AmneziaWG failed to connect", origin = origin),
                    attemptId
                )
            }
        }
    }

    private fun sendTunProbePacket() {
        // Send raw UDP DNS queries to IP literals (no local DNS lookup needed) so kernel routes traffic into tun0
        listOf("1.1.1.1", "1.0.0.1").forEach { dnsIp ->
            runCatching {
                DatagramSocket().use { sock ->
                    sock.soTimeout = 900
                    val dnsQuery = byteArrayOf(
                        0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                        0x03, 'o'.code.toByte(), 'n'.code.toByte(), 'e'.code.toByte(),
                        0x03, 'o'.code.toByte(), 'n'.code.toByte(), 'e'.code.toByte(),
                        0x03, 'o'.code.toByte(), 'n'.code.toByte(), 'e'.code.toByte(),
                        0x03, 'o'.code.toByte(), 'n'.code.toByte(), 'e'.code.toByte(),
                        0x00, 0x00, 0x01, 0x00, 0x01
                    )
                    val addr = InetAddress.getByName(dnsIp)
                    sock.send(DatagramPacket(dnsQuery, dnsQuery.size, addr, 53))
                }
            }
        }
        runCatching {
            val req = Request.Builder()
                .url("https://cp.cloudflare.com/generate_204")
                .build()
            probeHttpClient.newCall(req).execute().close()
        }
    }

    suspend fun stopTunnel() = withContext(Dispatchers.IO) {
        handshakeJob?.cancel()
        handshakeJob = null
        tunnelMutex.withLock {
            stopTunnelInternal()
        }
    }

    private fun stopTunnelInternal() {
        statsJob?.cancel()
        statsJob = null
        val t = activeTunnel
        val cfg = activeConfig
        activeTunnel = null
        activeConfig = null
        if (t != null) {
            runCatching { backend.setState(t, Tunnel.State.DOWN, cfg) }
                .onFailure { vpnStateRepo.appendLog("AmneziaWG stop warning: ${it.message}") }
        }
    }

    private fun startStatsPoller(
        tunnel: Tunnel,
        profile: VpnProfileEntity,
        startedAt: Long,
        attemptId: Long,
        origin: ConnectionOrigin
    ) {
        statsJob?.cancel()
        statsJob = scope.launch {
            var prevRx = 0L
            var prevTx = 0L
            while (isActive && activeTunnel === tunnel && vpnStateRepo.isCurrentAttempt(attemptId)) {
                delay(1000L)
                runCatching {
                    val stats = backend.getStatistics(tunnel)
                    val totalRx = stats.totalRx()
                    val totalTx = stats.totalTx()
                    val downBps = (totalRx - prevRx).coerceAtLeast(0L)
                    val upBps = (totalTx - prevTx).coerceAtLeast(0L)
                    prevRx = totalRx
                    prevTx = totalTx

                    if (backend.getState(tunnel) == Tunnel.State.UP && activeTunnel === tunnel && vpnStateRepo.isCurrentAttempt(attemptId)) {
                        vpnStateRepo.updateState(
                            VpnConnectionState.Connected(
                                profileId = profile.id,
                                profileName = profile.name,
                                protocolLabel = profile.protocolEnum().displayName,
                                engineType = TunnelEngineType.AMNEZIA_WG,
                                startedAtMs = startedAt,
                                uplinkBps = upBps,
                                downlinkBps = downBps,
                                uplinkTotal = totalTx,
                                downlinkTotal = totalRx,
                                activeConnections = stats.peers().size,
                                origin = origin
                            ),
                            attemptId
                        )
                    }
                }
            }
        }
    }
}
