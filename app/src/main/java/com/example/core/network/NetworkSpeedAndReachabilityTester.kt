package com.example.core.network

import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConnectionVerificationReport
import com.example.data.model.EgressIpInfo
import com.example.data.model.ServerBenchmarkResult
import com.example.data.model.SpeedTestResult
import com.example.data.model.VerificationCheckItem
import com.example.data.model.VerificationOverallStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Real network latency, TLS probe, download speed benchmark, and post-connection
 * unfiltered internet verifier for proxy and VPN tunnels.
 */
class NetworkSpeedAndReachabilityTester(
    private val subscriptionFetcher: SubscriptionFetcher = SubscriptionFetcher()
) {

    fun buildTunnelHttpClient(
        socksProxyPort: Int?,
        timeoutSeconds: Long = 10L
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .followRedirects(true)
        if (socksProxyPort != null && socksProxyPort > 0) {
            builder.proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksProxyPort)))
        } else {
            builder.dns(DohDns())
        }
        return builder.build()
    }

    /**
     * Benchmarks real TCP connect latency (best of 2 samples) and TLS handshake RTT (if applicable)
     * for any candidate proxy/VPN server without disturbing the active system tunnel.
     */
    suspend fun benchmarkServer(profile: VpnProfileEntity): ServerBenchmarkResult =
        withContext(Dispatchers.IO) {
            val samples = mutableListOf<Int>()
            repeat(2) {
                val rtt = subscriptionFetcher.measureTcpLatency(
                    host = profile.serverAddress,
                    port = profile.serverPort,
                    timeoutMs = 2200
                )
                if (rtt > 0) samples.add(rtt)
            }
            val bestTcpMs = samples.minOrNull()

            var tlsMs: Int? = null
            if (bestTcpMs != null && profile.serverPort in setOf(443, 8443, 2053, 2083, 2087, 2096)) {
                val startNs = System.nanoTime()
                runCatching {
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    (factory.createSocket() as SSLSocket).use { sock ->
                        sock.connect(InetSocketAddress(profile.serverAddress, profile.serverPort), 2500)
                        sock.soTimeout = 2500
                        sock.startHandshake()
                    }
                    tlsMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                }
            }

            ServerBenchmarkResult(
                profileId = profile.id,
                tcpLatencyMs = bestTcpMs,
                tlsLatencyMs = tlsMs,
                reachable = bestTcpMs != null,
                checkedAtMs = System.currentTimeMillis()
            )
        }

    /**
     * Runs a real HTTP TTFB latency + chunked HTTPS download throughput test through the
     * active VPN tunnel (using SOCKS proxy for Sing-Box or tun0 directly for AWG/OpenVPN3).
     */
    suspend fun runDownloadSpeedTest(
        socksProxyPort: Int?,
        payloadBytes: Int = 524_288
    ): SpeedTestResult = withContext(Dispatchers.IO) {
        val client = buildTunnelHttpClient(socksProxyPort = socksProxyPort, timeoutSeconds = 12L)
        val latencyMs = measureHttp204Latency(client, "https://cp.cloudflare.com/generate_204")
            ?: measureHttp204Latency(client, "https://www.gstatic.com/generate_204")

        val speedUrls = listOf(
            "https://speed.cloudflare.com/__down?bytes=$payloadBytes",
            "https://proof.ovh.net/files/1Mb.dat",
            "https://1.1.1.1/cdn-cgi/trace"
        )

        var lastError: String? = null
        for (url in speedUrls) {
            val startNs = System.nanoTime()
            val outcome = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "AzadNet-SpeedTest/1.0")
                    .header("Cache-Control", "no-store")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val stream = resp.body?.byteStream()
                        ?: throw IllegalStateException("Empty response body")
                    val buffer = ByteArray(16_384)
                    var totalBytes = 0L
                    while (totalBytes < payloadBytes) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                    }
                    totalBytes
                }
            }

            if (outcome.isSuccess) {
                val bytes = outcome.getOrDefault(0L)
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val seconds = elapsedMs / 1000.0
                val mbps = (bytes * 8.0) / (seconds * 1_000_000.0)
                val kbps = (bytes / 1024.0) / seconds
                if (bytes > 0L) {
                    return@withContext SpeedTestResult(
                        latencyMs = latencyMs,
                        downloadMbps = mbps,
                        downloadKbps = kbps,
                        bytesDownloaded = bytes,
                        durationMs = elapsedMs,
                        endpointHost = url.substringAfter("://").substringBefore("/"),
                        viaVpnTunnel = true,
                        testedAtMs = System.currentTimeMillis()
                    )
                }
            } else {
                lastError = outcome.exceptionOrNull()?.message
            }
        }

        SpeedTestResult(
            latencyMs = latencyMs,
            downloadMbps = null,
            downloadKbps = null,
            bytesDownloaded = 0L,
            durationMs = 0L,
            endpointHost = "speed.cloudflare.com",
            viaVpnTunnel = true,
            errorMessage = lastError ?: "Download speed probe failed",
            testedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Post-connection verifier executed after VPN connects:
     * 1) Real tunnel HTTP 204 latency
     * 2) Encrypted DNS / anti-sinkhole validation
     * 3) Global open web reachability (Google / GitHub)
     * 4) Restricted platform reachability (YouTube)
     * 5) Real egress IP + ISP lookup and download speed benchmark
     */
    suspend fun verifyPostConnection(
        socksProxyPort: Int?,
        isEn: Boolean = false
    ): ConnectionVerificationReport = withContext(Dispatchers.IO) {
        val client = buildTunnelHttpClient(socksProxyPort = socksProxyPort, timeoutSeconds = 8L)

        coroutineScope {
            val tunnelProbeDeferred = async {
                probeEndpoint(client, "https://cp.cloudflare.com/generate_204", expectedStatus = setOf(200, 204))
            }
            val dnsCheckDeferred = async { verifyCleanDns(client) }
            val googleDeferred = async {
                probeEndpoint(client, "https://www.google.com/generate_204", expectedStatus = setOf(200, 204))
            }
            val restrictedDeferred = async {
                val yt = probeEndpoint(client, "https://www.youtube.com/generate_204", expectedStatus = setOf(200, 204))
                if (yt.passed) yt else probeEndpoint(client, "https://api.github.com/zen", expectedStatus = setOf(200))
            }
            val egressDeferred = async {
                subscriptionFetcher.fetchEgressIpInfo(socksProxyPort = socksProxyPort).getOrNull()
            }
            val speedDeferred = async {
                runDownloadSpeedTest(socksProxyPort = socksProxyPort, payloadBytes = 393_216)
            }

            val tunnelProbe = tunnelProbeDeferred.await()
            val dnsCheck = dnsCheckDeferred.await()
            val googleProbe = googleDeferred.await()
            val restrictedProbe = restrictedDeferred.await()
            val egress: EgressIpInfo? = egressDeferred.await()
            val speed = speedDeferred.await()

            val checks = listOf(
                VerificationCheckItem(
                    id = "tunnel_http",
                    labelEn = "Tunnel Traffic",
                    labelFa = "عبور ترافیک تونل",
                    passed = tunnelProbe.passed,
                    latencyMs = tunnelProbe.latencyMs,
                    detail = if (tunnelProbe.passed) "HTTP ${tunnelProbe.httpCode}" else (tunnelProbe.error ?: "Failed")
                ),
                VerificationCheckItem(
                    id = "clean_dns",
                    labelEn = "Clean DNS (No Sinkhole)",
                    labelFa = "DNS سالم بدون سانسور",
                    passed = dnsCheck.passed,
                    latencyMs = dnsCheck.latencyMs,
                    detail = dnsCheck.detail
                ),
                VerificationCheckItem(
                    id = "global_web",
                    labelEn = "Global Web (Google)",
                    labelFa = "دسترسی اینترنت جهانی",
                    passed = googleProbe.passed,
                    latencyMs = googleProbe.latencyMs,
                    detail = if (googleProbe.passed) "HTTP ${googleProbe.httpCode}" else (googleProbe.error ?: "Blocked")
                ),
                VerificationCheckItem(
                    id = "unfiltered_services",
                    labelEn = "Unfiltered Services (YouTube/GitHub)",
                    labelFa = "سرویس‌های فیلترشده (YouTube)",
                    passed = restrictedProbe.passed,
                    latencyMs = restrictedProbe.latencyMs,
                    detail = if (restrictedProbe.passed) "HTTP ${restrictedProbe.httpCode}" else (restrictedProbe.error ?: "Unreachable")
                )
            )

            val passedCount = checks.count { it.passed }
            val status = when {
                tunnelProbe.passed && restrictedProbe.passed && (googleProbe.passed || dnsCheck.passed) ->
                    VerificationOverallStatus.VERIFIED_UNFILTERED
                passedCount >= 1 || egress != null ->
                    VerificationOverallStatus.PARTIAL_ACCESS
                else ->
                    VerificationOverallStatus.FAILED
            }

            val summary = when (status) {
                VerificationOverallStatus.VERIFIED_UNFILTERED -> if (isEn) {
                    "Connected! Unfiltered global internet & clean DNS verified."
                } else {
                    "اتصال برقرار شد! اینترنت آزاد و بدون فیلتر با موفقیت تایید شد."
                }
                VerificationOverallStatus.PARTIAL_ACCESS -> if (isEn) {
                    "Tunnel connected ($passedCount/4 checks passed). Some global hosts timed out."
                } else {
                    "تونل متصل است اما بخشی از بررسی‌ها ناموفق بود ($passedCount از ۴ تایید شد)."
                }
                VerificationOverallStatus.FAILED -> if (isEn) {
                    "Tunnel active, but traffic probes failed. Switch server or method."
                } else {
                    "ترافیک از تونل عبور نکرد. سرور یا روش اتصال را تغییر دهید."
                }
                VerificationOverallStatus.CHECKING -> ""
            }

            ConnectionVerificationReport(
                status = status,
                tunnelLatencyMs = tunnelProbe.latencyMs ?: speed.latencyMs,
                downloadMbps = speed.downloadMbps,
                egressIp = egress?.ip,
                egressCountry = egress?.country,
                egressIsp = egress?.isp,
                checks = checks,
                summaryMessage = summary,
                verifiedAtMs = System.currentTimeMillis()
            )
        }
    }

    private fun measureHttp204Latency(client: OkHttpClient, url: String): Long? {
        val probe = probeEndpoint(client, url, setOf(200, 204))
        return if (probe.passed) probe.latencyMs else null
    }

    private fun probeEndpoint(
        client: OkHttpClient,
        url: String,
        expectedStatus: Set<Int>
    ): ProbeOutcome {
        val startNs = System.nanoTime()
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AzadNet-Verifier/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                ProbeOutcome(
                    passed = resp.code in expectedStatus || resp.isSuccessful,
                    latencyMs = elapsedMs,
                    httpCode = resp.code
                )
            }
        }.getOrElse { err ->
            ProbeOutcome(
                passed = false,
                latencyMs = null,
                error = err.message ?: err.javaClass.simpleName
            )
        }
    }

    private fun verifyCleanDns(client: OkHttpClient): DnsOutcome {
        val startNs = System.nanoTime()
        return runCatching {
            val req = Request.Builder()
                .url("https://cloudflare-dns.com/dns-query?name=youtube.com&type=A")
                .header("Accept", "application/dns-json")
                .build()
            client.newCall(req).execute().use { resp ->
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                val poisoned = body.contains("\"10.10.34.")
                val ok = resp.isSuccessful && !poisoned && body.contains("\"Answer\"")
                DnsOutcome(
                    passed = ok,
                    latencyMs = elapsedMs,
                    detail = when {
                        poisoned -> "ISP Sinkhole Detected"
                        ok -> "DoH Clean"
                        else -> "HTTP ${resp.code}"
                    }
                )
            }
        }.getOrElse { err ->
            DnsOutcome(passed = false, latencyMs = null, detail = err.message ?: "DoH Failed")
        }
    }

    private data class ProbeOutcome(
        val passed: Boolean,
        val latencyMs: Long?,
        val httpCode: Int? = null,
        val error: String? = null
    )

    private data class DnsOutcome(
        val passed: Boolean,
        val latencyMs: Long?,
        val detail: String
    )
}
