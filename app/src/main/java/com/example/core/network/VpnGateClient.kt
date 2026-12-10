package com.example.core.network

import android.util.Base64
import com.example.data.model.VpnGateNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

/**
 * Fetches live public SoftEther / OpenVPN relay servers from the official
 * University of Tsukuba VPN Gate Academic Experiment API (https://www.vpngate.net/api/iphone/).
 */
class VpnGateClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(DohDns())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    suspend fun fetchLiveRelays(): Result<List<VpnGateNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val urls = listOf(
                "https://www.vpngate.net/api/iphone/",
                "http://www.vpngate.net/api/iphone/"
            )
            var csvBody: String? = null
            var lastErr: Throwable? = null
            for (url in urls) {
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "AzadNet-Android/1.0")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string()
                            if (!body.isNullOrBlank() && body.contains("OpenVPN_ConfigData_Base64")) {
                                csvBody = body
                            }
                        } else {
                            lastErr = IllegalStateException("HTTP ${resp.code}")
                        }
                    }
                    if (csvBody != null) break
                } catch (t: Throwable) {
                    lastErr = t
                }
            }

            val raw = csvBody ?: throw (lastErr ?: IllegalStateException("Unable to reach VPN Gate API"))
            parseVpnGateCsv(raw)
        }
    }

    suspend fun probeRelayTcp(node: VpnGateNode): Int = withContext(Dispatchers.IO) {
        val port = node.remotePort ?: 443
        val start = System.nanoTime()
        runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(node.ip, port), 2500)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        }.getOrDefault(-1)
    }

    private fun parseVpnGateCsv(csv: String): List<VpnGateNode> {
        val nodes = mutableListOf<VpnGateNode>()
        for (line in csv.lines()) {
            val trimmed = line.trim()
            if (trimmed.isBlank() || trimmed.startsWith("*") || trimmed.startsWith("#")) continue
            val cols = trimmed.split(",")
            if (cols.size < 15) continue
            val b64Ovpn = cols[14].trim()
            if (b64Ovpn.isBlank()) continue

            val ovpnText = runCatching {
                Base64.decode(b64Ovpn, Base64.DEFAULT).toString(Charsets.UTF_8)
            }.getOrNull() ?: continue

            val remoteMatch = Regex("""(?m)^remote\s+(\S+)\s+(\d+)""").find(ovpnText)
            val protoMatch = Regex("""(?m)^proto\s+(\S+)""").find(ovpnText)

            nodes.add(
                VpnGateNode(
                    hostName = cols[0],
                    ip = cols[1],
                    score = cols[2].toLongOrNull() ?: 0L,
                    pingMs = cols[3].toIntOrNull() ?: -1,
                    speedBps = cols[4].toLongOrNull() ?: 0L,
                    countryLong = cols[5],
                    countryShort = cols[6],
                    numVpnSessions = cols[7].toIntOrNull() ?: 0,
                    uptimeMs = cols[8].toLongOrNull() ?: 0L,
                    totalUsers = cols[9].toLongOrNull() ?: 0L,
                    operatorName = cols[11],
                    message = cols[12],
                    ovpnConfigText = ovpnText,
                    remotePort = remoteMatch?.groupValues?.getOrNull(2)?.toIntOrNull(),
                    remoteProto = protoMatch?.groupValues?.getOrNull(1)
                )
            )
        }
        return nodes.sortedByDescending { it.score }
    }
}
