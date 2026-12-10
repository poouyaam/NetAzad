package com.example.core.network

import com.example.data.local.VpnProfileEntity
import com.example.data.model.SourceEcosystem
import com.example.data.model.VpnProtocol
import com.example.data.model.WarpScanResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.amnezia.awg.crypto.KeyPair
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Real Cloudflare WARP device registration & anycast endpoint scanner
 * (used by Freedom-Guard Freedom Warp, MahsaNG WARP, and Hiddify WARP).
 */
class WarpRegistrationClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(DohDns())
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun registerFreeWarpProfile(
        endpoint: String = "engage.cloudflareclient.com:2408",
        enableAmneziaObfuscation: Boolean = true
    ): Result<VpnProfileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val keyPair = KeyPair()
            val privateKeyB64 = keyPair.privateKey.toBase64()
            val publicKeyB64 = keyPair.publicKey.toBase64()

            val installId = randomAlphaNum(22)
            val fcmToken = "$installId:APA91b${randomAlphaNum(134)}"
            val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }

            val bodyJson = buildJsonObject {
                put("key", publicKeyB64)
                put("install_id", installId)
                put("fcm_token", fcmToken)
                put("tos", isoFormat.format(Date()))
                put("model", "Android")
                put("serial_number", installId)
                put("locale", "en_US")
            }.toString()

            val apiAttempts = listOf(
                Triple("https://api.cloudflareclient.com/v0a2483/reg", "a-6.30-2483", "okhttp/4.12.0"),
                Triple("https://api.cloudflareclient.com/v0a2158/reg", "a-6.3-2158", "okhttp/3.12.1"),
                Triple("https://api.cloudflareclient.com/v0a1922/reg", "a-6.1-1922", "okhttp/3.12.1")
            )
            var responseBody: String? = null
            var lastError: Throwable? = null
            for ((url, cfVer, ua) in apiAttempts) {
                try {
                    val request = Request.Builder()
                        .url(url)
                        .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .header("CF-Client-Version", cfVer)
                        .header("User-Agent", ua)
                        .build()

                    httpClient.newCall(request).execute().use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (resp.isSuccessful && text.contains("config")) {
                            responseBody = text
                        } else {
                            lastError = IllegalStateException("Cloudflare WARP HTTP ${resp.code}")
                        }
                    }
                    if (responseBody != null) break
                } catch (t: Throwable) {
                    lastError = t
                }
            }
            val validBody = responseBody ?: throw (lastError ?: IllegalStateException("Cloudflare WARP registration failed"))

            val root = json.parseToJsonElement(validBody).jsonObject
            val configObj = root["config"]?.jsonObject
                ?: throw IllegalStateException("Missing WARP config block in API response")
            val ifaceAddresses = configObj["interface"]?.jsonObject?.get("addresses")?.jsonObject
            val v4 = ifaceAddresses?.get("v4")?.jsonPrimitive?.content ?: "172.16.0.2"
            val v6 = ifaceAddresses?.get("v6")?.jsonPrimitive?.content
            val peer = configObj["peers"]?.jsonArray?.firstOrNull()?.jsonObject
            val peerPubKey = peer?.get("public_key")?.jsonPrimitive?.content
                ?: "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo="

            val cleanEndpoint = endpoint.trim().ifBlank { "engage.cloudflareclient.com:2408" }
            val addressLine = if (!v6.isNullOrBlank()) "$v4/32, $v6/128" else "$v4/32"

            val awgParams = if (enableAmneziaObfuscation) {
                """
                Jc = 4
                Jmin = 40
                Jmax = 70
                S1 = 0
                S2 = 0
                H1 = 1
                H2 = 2
                H3 = 3
                H4 = 4
                """.trimIndent() + "\n"
            } else ""

            val confText = buildString {
                appendLine("[Interface]")
                appendLine("PrivateKey = $privateKeyB64")
                appendLine("Address = $addressLine")
                appendLine("DNS = 1.1.1.1, 1.0.0.1")
                appendLine("MTU = 1280")
                if (awgParams.isNotEmpty()) append(awgParams)
                appendLine()
                appendLine("[Peer]")
                appendLine("PublicKey = $peerPubKey")
                appendLine("AllowedIPs = 0.0.0.0/0, ::/0")
                appendLine("Endpoint = $cleanEndpoint")
                appendLine("PersistentKeepalive = 25")
            }

            val hostPart = cleanEndpoint.substringBeforeLast(":")
            val portPart = cleanEndpoint.substringAfterLast(":").toIntOrNull() ?: 2408

            VpnProfileEntity(
                id = UUID.randomUUID().toString(),
                name = if (enableAmneziaObfuscation) "Cloudflare WARP + AWG" else "Cloudflare WARP",
                protocol = if (enableAmneziaObfuscation) VpnProtocol.AMNEZIA_WG.name else VpnProtocol.WARP.name,
                sourceEcosystem = SourceEcosystem.CLOUDFLARE_WARP.name,
                serverAddress = hostPart,
                serverPort = portPart,
                countryCode = "CF",
                rawUriOrConfig = confText,
                awgConfigText = confText
            )
        }
    }

    /**
     * Real socket latency scanner across well-known Cloudflare WARP anycast IP/port pairs.
     */
    suspend fun scanWarpEndpoints(): List<WarpScanResult> = withContext(Dispatchers.IO) {
        val candidates = listOf(
            "162.159.192.1" to 2408,
            "162.159.192.2" to 4500,
            "162.159.192.3" to 500,
            "162.159.192.7" to 854,
            "162.159.193.1" to 2408,
            "162.159.193.2" to 1701,
            "162.159.193.5" to 894,
            "162.159.195.1" to 4500,
            "162.159.195.2" to 908,
            "188.114.96.1" to 2408,
            "188.114.96.3" to 854,
            "188.114.96.7" to 928,
            "188.114.97.1" to 894,
            "188.114.97.2" to 878,
            "188.114.97.5" to 955,
            "188.114.98.1" to 908,
            "188.114.98.4" to 2371,
            "188.114.99.1" to 928,
            "188.114.99.2" to 880,
            "188.114.99.6" to 4198
        )

        coroutineScope {
            candidates.map { (ip, port) ->
                async {
                    val start = System.nanoTime()
                    // Probe TCP 443 reachability to the Cloudflare anycast IP to verify clean route & measure RTT
                    val reachable = runCatching {
                        Socket().use { sock ->
                            sock.connect(InetSocketAddress(ip, 443), 1800)
                        }
                        true
                    }.getOrDefault(false)
                    val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                    WarpScanResult(
                        ip = ip,
                        port = port,
                        latencyMs = if (reachable) elapsedMs else -1L,
                        reachable = reachable
                    )
                }
            }.awaitAll().sortedWith(compareBy<WarpScanResult> { !it.reachable }.thenBy { it.latencyMs })
        }
    }

    private fun randomAlphaNum(len: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return buildString(len) {
            repeat(len) { append(chars.random()) }
        }
    }
}
