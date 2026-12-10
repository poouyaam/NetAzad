package com.example.core.network

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * DNS-over-HTTPS resolver using direct Cloudflare/Google bootstrap IPs (1.1.1.1, 1.0.0.1, 8.8.8.8)
 * so pre-tunnel bootstrap requests (WARP registration, VPN Gate relay list, subscriptions)
 * bypass ISP DNS poisoning on filtered Mobile Data and Wi-Fi networks.
 */
class DohDns : Dns {

    private data class CacheEntry(val addresses: List<InetAddress>, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private val dohClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    override fun lookup(hostname: String): List<InetAddress> {
        val cleanHost = hostname.trim()
        if (cleanHost.isEmpty()) return Dns.SYSTEM.lookup(hostname)

        // IP literals don't need DoH lookup
        if (isIpLiteral(cleanHost)) {
            return Dns.SYSTEM.lookup(cleanHost)
        }

        val now = System.currentTimeMillis()
        cache[cleanHost]?.let { entry ->
            if (entry.expiresAtMs > now && entry.addresses.isNotEmpty()) {
                return entry.addresses
            }
        }

        val dohAddresses = resolveViaDoh(cleanHost)
        if (dohAddresses.isNotEmpty()) {
            cache[cleanHost] = CacheEntry(dohAddresses, now + 120_000L)
            return dohAddresses
        }

        return Dns.SYSTEM.lookup(cleanHost)
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress> {
        val endpoints = listOf(
            "https://1.1.1.1/dns-query?name=$hostname&type=A",
            "https://1.0.0.1/dns-query?name=$hostname&type=A",
            "https://8.8.8.8/resolve?name=$hostname&type=A"
        )
        for (url in endpoints) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-json")
                    .build()
                dohClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use
                    val obj = JSONObject(body)
                    val answers = obj.optJSONArray("Answer") ?: return@use
                    val list = mutableListOf<InetAddress>()
                    for (i in 0 until answers.length()) {
                        val ans = answers.optJSONObject(i) ?: continue
                        if (ans.optInt("type") == 1) {
                            val ip = ans.optString("data").trim()
                            if (ip.isNotBlank() && isIpLiteral(ip)) {
                                runCatching { InetAddress.getByName(ip) }.getOrNull()?.let { list.add(it) }
                            }
                        }
                    }
                    if (list.isNotEmpty()) return list
                }
            } catch (_: Throwable) {
                // Try next DoH bootstrap IP
            }
        }
        return emptyList()
    }

    private fun isIpLiteral(host: String): Boolean {
        val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
        return ipv4Regex.matches(host) || host.contains(":")
    }
}
