package com.example.core.network

import com.example.core.parser.SubscriptionLinkParser
import com.example.core.parser.UniversalConfigParser
import com.example.data.local.VpnProfileEntity
import com.example.data.model.DiagnosticResult
import com.example.data.model.EgressIpInfo
import com.example.data.model.SourceEcosystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class FetchedSubscriptionResult(
    val profiles: List<VpnProfileEntity>,
    val normalizedUrl: String? = null,
    val profileTitle: String? = null,
    val uploadBytes: Long? = null,
    val downloadBytes: Long? = null,
    val totalBytes: Long? = null,
    val expireEpochSec: Long? = null
)

/**
 * Fetches real remote subscriptions (Hiddify, MahsaNG, Freedom-Guard, Clash, Base64, JSON)
 * and runs real network diagnostics (DoH, TCP, TLS handshake, HTTP, and egress IP lookup).
 */
class SubscriptionFetcher(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(DohDns())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun fetchSubscription(
        url: String,
        ecosystem: SourceEcosystem,
        subscriptionId: String
    ): Result<FetchedSubscriptionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val parsedLink = SubscriptionLinkParser.parseSubscriptionLink(url)
            val resolvedUrl = parsedLink?.normalizedUrl ?: url.trim()
            val resolvedEco = parsedLink?.inferredEcosystem ?: ecosystem

            val req = Request.Builder()
                .url(resolvedUrl)
                .header("User-Agent", "HiddifyNext/2.5.7 (android) like ClashMeta v2rayNG")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}: ${resp.message}")
                }
                val body = resp.body?.string().orEmpty()
                val userInfoHeader = resp.header("Subscription-Userinfo")
                    ?: resp.header("subscription-userinfo")
                val parsedQuota = parseUserInfoHeader(userInfoHeader)
                val decodedBody = SubscriptionLinkParser.decodeSubscriptionPayload(body)
                val headerTitle = resp.header("Profile-Title")?.let { rawHeaderTitle ->
                    if (rawHeaderTitle.startsWith("base64:", ignoreCase = true)) {
                        SubscriptionLinkParser.tryDecodeBase64Utf8(rawHeaderTitle.substringAfter(":"))?.trim()
                    } else {
                        rawHeaderTitle.trim()
                    }
                }?.ifBlank { null }

                val profiles = UniversalConfigParser.parseBatch(
                    rawInput = decodedBody.normalizedBody,
                    defaultEcosystem = resolvedEco,
                    subscriptionId = subscriptionId
                )
                if (profiles.isEmpty()) {
                    throw IllegalStateException("No supported proxy/VPN configs found at URL")
                }
                FetchedSubscriptionResult(
                    profiles = profiles,
                    normalizedUrl = resolvedUrl,
                    profileTitle = headerTitle ?: decodedBody.profileTitle ?: parsedLink?.suggestedName,
                    uploadBytes = parsedQuota["upload"] ?: decodedBody.uploadBytes,
                    downloadBytes = parsedQuota["download"] ?: decodedBody.downloadBytes,
                    totalBytes = parsedQuota["total"] ?: decodedBody.totalBytes,
                    expireEpochSec = parsedQuota["expire"] ?: decodedBody.expireEpochSec
                )
            }
        }
    }

    suspend fun measureTcpLatency(host: String, port: Int, timeoutMs: Int = 2500): Int =
        withContext(Dispatchers.IO) {
            val start = System.nanoTime()
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                }
                ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
            }.getOrDefault(-1)
        }

    suspend fun runHostDiagnostics(
        targetHost: String,
        targetPort: Int,
        dohEndpoint: String
    ): DiagnosticResult = withContext(Dispatchers.IO) {
        val cleanHost = targetHost.trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
        val dohQueryUrl = when {
            dohEndpoint.contains("dns.google") -> "https://dns.google/resolve?name=$cleanHost&type=A"
            else -> "${dohEndpoint.trimEnd('/')}?name=$cleanHost&type=A"
        }

        // 1. Real DNS-over-HTTPS query
        var dohLatency: Long? = null
        val resolvedIps = mutableListOf<String>()
        var errorMsg: String? = null

        val dohStart = System.nanoTime()
        runCatching {
            val req = Request.Builder()
                .url(dohQueryUrl)
                .header("Accept", "application/dns-json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    dohLatency = ((System.nanoTime() - dohStart) / 1_000_000L).coerceAtLeast(1L)
                    val body = resp.body?.string().orEmpty()
                    val obj = json.parseToJsonElement(body).jsonObject
                    val answers = obj["Answer"]?.jsonArray
                    answers?.forEach { ans ->
                        val type = ans.jsonObject["type"]?.jsonPrimitive?.content?.toIntOrNull()
                        val data = ans.jsonObject["data"]?.jsonPrimitive?.content
                        if (type == 1 && !data.isNullOrBlank()) resolvedIps.add(data)
                    }
                }
            }
        }.onFailure { errorMsg = "DoH: ${it.message}" }

        val connectTarget = resolvedIps.firstOrNull() ?: cleanHost

        // 2. Real TCP connect timing
        var tcpLatency: Long? = null
        val tcpStart = System.nanoTime()
        runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(connectTarget, targetPort), 3500)
            }
            tcpLatency = ((System.nanoTime() - tcpStart) / 1_000_000L).coerceAtLeast(1L)
        }.onFailure { if (errorMsg == null) errorMsg = "TCP: ${it.message}" }

        // 3. Real TLS handshake timing
        var tlsLatency: Long? = null
        var tlsVersion: String? = null
        if (targetPort == 443 || targetPort == 8443 || targetPort == 2053 || targetPort == 2083) {
            val tlsStart = System.nanoTime()
            runCatching {
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (factory.createSocket(connectTarget, targetPort) as SSLSocket).use { sslSock ->
                    sslSock.soTimeout = 3500
                    sslSock.startHandshake()
                    tlsLatency = ((System.nanoTime() - tlsStart) / 1_000_000L).coerceAtLeast(1L)
                    tlsVersion = sslSock.session.protocol
                }
            }.onFailure { if (errorMsg == null) errorMsg = "TLS: ${it.message}" }
        }

        // 4. Real HTTPS status check
        var httpStatus: Int? = null
        if (targetPort == 443 || targetPort == 80) {
            val scheme = if (targetPort == 443) "https" else "http"
            runCatching {
                val req = Request.Builder().url("$scheme://$cleanHost/").head().build()
                httpClient.newCall(req).execute().use { resp ->
                    httpStatus = resp.code
                }
            }
        }

        DiagnosticResult(
            targetHost = cleanHost,
            targetPort = targetPort,
            dohServer = dohEndpoint,
            resolvedIps = resolvedIps,
            dohLatencyMs = dohLatency,
            tcpLatencyMs = tcpLatency,
            tlsLatencyMs = tlsLatency,
            tlsVersion = tlsVersion,
            httpStatusCode = httpStatus,
            errorMessage = errorMsg
        )
    }

    suspend fun fetchEgressIpInfo(socksProxyPort: Int? = null): Result<EgressIpInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = httpClient.newBuilder()
                .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
            if (socksProxyPort != null && socksProxyPort > 0) {
                builder.proxy(java.net.Proxy(java.net.Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksProxyPort)))
            }
            val client = builder.build()

            val endpoints = listOf(
                "https://ipwho.is/",
                "https://ipapi.co/json/",
                "https://api.ipify.org?format=json"
            )
            var lastError: Throwable? = null
            for (url in endpoints) {
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "AzadNet-Android/1.0")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            lastError = IllegalStateException("HTTP ${resp.code} from $url")
                            return@use
                        }
                        val body = resp.body?.string().orEmpty()
                        val obj = json.parseToJsonElement(body).jsonObject
                        val ip = obj["ip"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        if (ip != null) {
                            return@runCatching EgressIpInfo(
                                ip = ip,
                                country = obj["country"]?.jsonPrimitive?.contentOrNull
                                    ?: obj["country_name"]?.jsonPrimitive?.contentOrNull,
                                isp = obj["connection"]?.jsonObject?.get("isp")?.jsonPrimitive?.contentOrNull
                                    ?: obj["org"]?.jsonPrimitive?.contentOrNull,
                                city = obj["city"]?.jsonPrimitive?.contentOrNull
                            )
                        }
                        lastError = IllegalStateException("Missing IP field from $url")
                    }
                } catch (t: Throwable) {
                    lastError = t
                }
            }
            throw (lastError ?: IllegalStateException("Unable to verify egress IP"))
        }
    }

    private fun parseUserInfoHeader(header: String?): Map<String, Long> {
        if (header.isNullOrBlank()) return emptyMap()
        val map = mutableMapOf<String, Long>()
        for (part in header.split(";")) {
            val kv = part.trim().split("=", limit = 2)
            if (kv.size == 2) {
                kv[1].trim().toLongOrNull()?.let { map[kv[0].trim().lowercase()] = it }
            }
        }
        return map
    }
}
