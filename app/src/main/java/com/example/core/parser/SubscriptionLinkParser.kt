package com.example.core.parser

import android.net.Uri
import android.util.Base64
import com.example.data.local.VpnProfileEntity
import com.example.data.model.SourceEcosystem
import com.example.data.model.VpnProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder
import java.util.UUID

data class ParsedSubscriptionLink(
    val normalizedUrl: String,
    val suggestedName: String? = null,
    val inferredEcosystem: SourceEcosystem? = null,
    val sourceScheme: String = "https"
)

data class DecodedSubscriptionPayload(
    val normalizedBody: String,
    val profileTitle: String? = null,
    val uploadBytes: Long? = null,
    val downloadBytes: Long? = null,
    val totalBytes: Long? = null,
    val expireEpochSec: Long? = null,
    val wasBase64Decoded: Boolean = false
)

/**
 * Utilities for normalizing subscription deep-links (`sub://`, `ssconf://`, `hiddify://`,
 * `sing-box://`, `clash://`, `https://`), decoding Base64-wrapped server lists (with or
 * without Hiddify/Marzban `#` metadata comments), and parsing Shadowsocks SIP008 JSON
 * and Sing-Box JSON bundles.
 */
object SubscriptionLinkParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val base64CharRegex = Regex("""^[A-Za-z0-9+/_-]+=*$""")

    fun isSupportedSubscriptionLink(rawInput: String): Boolean =
        parseSubscriptionLink(rawInput) != null

    fun extractSubscriptionLinks(rawText: String): List<ParsedSubscriptionLink> {
        return rawText.lines()
            .mapNotNull { parseSubscriptionLink(it) }
            .distinctBy { it.normalizedUrl }
    }

    fun parseSubscriptionLink(rawInput: String): ParsedSubscriptionLink? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank() || trimmed.contains('\n') || trimmed.contains('\r')) return null

        val lower = trimmed.lowercase()
        return when {
            lower.startsWith("http://") || lower.startsWith("https://") -> {
                val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
                val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
                val name = decodeQueryOrFragmentName(uri)
                ParsedSubscriptionLink(
                    normalizedUrl = trimmed,
                    suggestedName = name ?: host,
                    sourceScheme = uri.scheme?.lowercase() ?: "https"
                )
            }

            lower.startsWith("ssconf://") -> {
                val httpsUrl = "https://" + trimmed.substring(9).trimStart('/')
                val uri = runCatching { Uri.parse(httpsUrl) }.getOrNull() ?: return null
                val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
                ParsedSubscriptionLink(
                    normalizedUrl = httpsUrl.substringBefore("#"),
                    suggestedName = decodeQueryOrFragmentName(uri) ?: "$host (Shadowsocks)",
                    inferredEcosystem = SourceEcosystem.ADITYA_SS,
                    sourceScheme = "ssconf"
                )
            }

            lower.startsWith("sub://") -> {
                val rest = trimmed.substring(6)
                val hashIdx = rest.indexOf('#')
                val fragmentName = if (hashIdx >= 0) decodeUrlComponent(rest.substring(hashIdx + 1)).ifBlank { null } else null
                val encodedPart = if (hashIdx >= 0) rest.substring(0, hashIdx) else rest
                val decodedUrl = tryDecodeBase64Utf8(encodedPart)?.trim()
                    ?: decodeUrlComponent(encodedPart).trim()
                if (!decodedUrl.startsWith("http://", true) && !decodedUrl.startsWith("https://", true)) {
                    return null
                }
                ParsedSubscriptionLink(
                    normalizedUrl = decodedUrl,
                    suggestedName = fragmentName,
                    inferredEcosystem = SourceEcosystem.MAHSANG,
                    sourceScheme = "sub"
                )
            }

            lower.startsWith("hiddify://") ||
                lower.startsWith("sing-box://") ||
                lower.startsWith("clash://") ||
                lower.startsWith("clashmeta://") ||
                lower.startsWith("v2rayng://") -> {
                val scheme = trimmed.substringBefore("://").lowercase()
                val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
                val importSuffix = decodeUrlComponent(
                    trimmed.substringAfter("import/", "").substringBefore("#")
                ).trim()
                val urlParam = uri.getQueryParameter("url")
                    ?: importSuffix.takeIf {
                        it.startsWith("http://", true) || it.startsWith("https://", true)
                    }
                    ?: return null
                val cleanUrl = decodeUrlComponent(urlParam).trim()
                if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) {
                    return null
                }
                val name = uri.getQueryParameter("name")?.let(::decodeUrlComponent)?.ifBlank { null }
                    ?: uri.fragment?.let(::decodeUrlComponent)?.ifBlank { null }
                val eco = when (scheme) {
                    "hiddify", "sing-box" -> SourceEcosystem.HIDDIFY
                    "v2rayng" -> SourceEcosystem.MAHSANG
                    else -> SourceEcosystem.HIDDIFY
                }
                ParsedSubscriptionLink(
                    normalizedUrl = cleanUrl,
                    suggestedName = name,
                    inferredEcosystem = eco,
                    sourceScheme = scheme
                )
            }

            else -> null
        }
    }

    /**
     * Extracts `#profile-title` / `#subscription-userinfo` metadata headers and Base64-decodes
     * subscription bodies (including single-pass, double-encoded, URL-safe, unpadded,
     * `data:...;base64,`, and payloads preceded by `#` header comments containing URLs).
     */
    fun decodeSubscriptionPayload(rawPayload: String): DecodedSubscriptionPayload {
        val cleaned = rawPayload.removePrefix("\uFEFF").trim()
        if (cleaned.isBlank()) return DecodedSubscriptionPayload(normalizedBody = "")

        var profileTitle: String? = null
        val quotaMap = mutableMapOf<String, Long>()
        val contentLines = mutableListOf<String>()

        for (rawLine in cleaned.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                val headerBody = line.removePrefix("#").trim()
                val lowerHeader = headerBody.lowercase()
                when {
                    lowerHeader.startsWith("profile-title:") -> {
                        val rawTitle = headerBody.substringAfter(":").trim()
                        profileTitle = if (rawTitle.startsWith("base64:", ignoreCase = true)) {
                            tryDecodeBase64Utf8(rawTitle.substringAfter(":"))?.trim()?.ifBlank { rawTitle }
                        } else {
                            rawTitle.ifBlank { null }
                        }
                    }
                    lowerHeader.startsWith("subscription-userinfo:") -> {
                        parseUserInfoKeyValues(headerBody.substringAfter(":"), quotaMap)
                    }
                }
                // Preserve non-comment content only once comments are parsed; keep YAML comments out
                continue
            }
            contentLines.add(rawLine)
        }

        val bodyWithoutHeaderComments = contentLines.joinToString("\n").trim()
        val dataPayload = if (bodyWithoutHeaderComments.startsWith("data:", ignoreCase = true) &&
            bodyWithoutHeaderComments.contains(";base64,", ignoreCase = true)
        ) {
            bodyWithoutHeaderComments.substringAfter(";base64,").trim()
        } else {
            bodyWithoutHeaderComments
        }

        var working = dataPayload
        var wasDecoded = false

        // Decode up to 2 Base64 layers when the body itself is encoded server configs / JSON / YAML
        repeat(2) {
            if (looksLikePlainStructuredConfig(working)) return@repeat
            val decoded = tryDecodeBase64Payload(working) ?: return@repeat
            if (looksLikeConfigPayload(decoded)) {
                working = decoded.trim()
                wasDecoded = true
            } else {
                return@repeat
            }
        }

        // Handle mixed payloads where individual lines are Base64-encoded URIs or JSON objects
        if (!wasDecoded && working.lines().size > 1) {
            val expandedLines = working.lines().map { line ->
                val t = line.trim()
                if (!t.contains("://") && !t.startsWith("{") && !t.startsWith("[")) {
                    val decodedLine = tryDecodeBase64Payload(t)
                    if (decodedLine != null && looksLikeConfigPayload(decodedLine)) {
                        wasDecoded = true
                        decodedLine
                    } else {
                        line
                    }
                } else {
                    line
                }
            }
            working = expandedLines.joinToString("\n").trim()
        }

        return DecodedSubscriptionPayload(
            normalizedBody = working.ifBlank { cleaned },
            profileTitle = profileTitle,
            uploadBytes = quotaMap["upload"],
            downloadBytes = quotaMap["download"],
            totalBytes = quotaMap["total"],
            expireEpochSec = quotaMap["expire"],
            wasBase64Decoded = wasDecoded
        )
    }

    /**
     * Parses Shadowsocks SIP008 JSON subscriptions (`{"servers": [...]}` or `[...]`)
     * into AzadNet Sing-Box Shadowsocks profiles.
     */
    fun parseShadowsocksSip008Json(
        jsonStr: String,
        defaultEcosystem: SourceEcosystem = SourceEcosystem.ADITYA_SS,
        subscriptionId: String? = null
    ): List<VpnProfileEntity> {
        val trimmed = jsonStr.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return emptyList()

        return runCatching {
            val root = json.parseToJsonElement(trimmed)
            val serverElements: List<JsonElement> = when (root) {
                is JsonArray -> root
                is JsonObject -> {
                    root["servers"]?.jsonArray
                        ?: root["configs"]?.jsonArray
                        ?: listOf(root)
                }
                else -> emptyList()
            }

            serverElements.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                // Skip pure sing-box outbounds so SingBox parser handles those with full fields
                if (obj.containsKey("type") && !obj.containsKey("server_port") && !obj.containsKey("method")) {
                    return@mapNotNull null
                }
                val server = obj["server"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val port = obj["server_port"]?.jsonPrimitive?.intOrNull
                    ?: obj["server_port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    ?: obj["port"]?.jsonPrimitive?.intOrNull
                    ?: return@mapNotNull null
                val password = obj["password"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val method = obj["method"]?.jsonPrimitive?.contentOrNull
                    ?: obj["cipher"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null

                // Only match SIP008 Shadowsocks objects (not VLESS/VMess/Trojan sing-box outbounds)
                val objType = obj["type"]?.jsonPrimitive?.contentOrNull?.lowercase()
                if (objType != null && objType != "shadowsocks" && objType != "ss") {
                    return@mapNotNull null
                }

                val plugin = obj["plugin"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                val pluginOpts = obj["plugin_opts"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                val remarks = obj["remarks"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: obj["tag"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "$server:$port"

                val outbound = SingBoxConfigBuilder.buildShadowsocksOutboundJson(
                    server = server,
                    port = port,
                    method = method,
                    password = password,
                    plugin = plugin,
                    pluginOpts = pluginOpts
                )

                val eco = when {
                    defaultEcosystem != SourceEcosystem.CUSTOM -> defaultEcosystem
                    plugin?.contains("v2ray", ignoreCase = true) == true -> SourceEcosystem.ADITYA_SS
                    else -> SourceEcosystem.HIDDIFY
                }

                VpnProfileEntity(
                    id = UUID.randomUUID().toString(),
                    name = remarks,
                    protocol = VpnProtocol.SHADOWSOCKS.name,
                    sourceEcosystem = eco.name,
                    serverAddress = server,
                    serverPort = port,
                    countryCode = inferCountry(remarks),
                    rawUriOrConfig = obj.toString(),
                    singBoxOutboundJson = outbound,
                    subscriptionId = subscriptionId,
                    tlsFragmentSupported = false
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Encodes a list of server URIs (`ss://`, `vless://`, etc.) into a standard Base64
     * subscription payload compatible with Hiddify, MahsaNG, and Shadowsocks clients.
     */
    fun encodeServerListToBase64(uris: List<String>): String {
        val joined = uris.map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")
        return Base64.encodeToString(joined.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun tryDecodeBase64Utf8(input: String): String? = tryDecodeBase64Payload(input)

    fun parseUserInfoKeyValues(headerValue: String?, target: MutableMap<String, Long> = mutableMapOf()): Map<String, Long> {
        if (headerValue.isNullOrBlank()) return target
        for (part in headerValue.split(";")) {
            val kv = part.trim().split("=", limit = 2)
            if (kv.size == 2) {
                kv[1].trim().toLongOrNull()?.let { target[kv[0].trim().lowercase()] = it }
            }
        }
        return target
    }

    private fun tryDecodeBase64Payload(input: String): String? {
        val compact = input.trim()
            .replace("\n", "")
            .replace("\r", "")
            .replace(" ", "")
        if (compact.length < 8 || !base64CharRegex.matches(compact)) return null
        return runCatching {
            val normalized = compact.replace('-', '+').replace('_', '/')
            val padded = when (normalized.length % 4) {
                1 -> return null
                2 -> "$normalized=="
                3 -> "$normalized="
                else -> normalized
            }
            val bytes = Base64.decode(padded, Base64.DEFAULT)
            val text = bytes.toString(Charsets.UTF_8)
            if (text.any { it.code < 9 || (it.code in 14..31) || it == '\uFFFD' }) null else text
        }.getOrNull()
    }

    private fun looksLikePlainStructuredConfig(text: String): Boolean {
        val t = text.trim()
        return t.startsWith("{") ||
            t.startsWith("[") ||
            t.contains("proxies:") ||
            t.contains("[Interface]") ||
            t.startsWith("ss://", true) ||
            t.startsWith("vless://", true) ||
            t.startsWith("vmess://", true) ||
            t.startsWith("trojan://", true) ||
            t.startsWith("hy2://", true) ||
            t.startsWith("hysteria2://", true) ||
            t.startsWith("tuic://", true) ||
            t.startsWith("vpn://", true)
    }

    private fun looksLikeConfigPayload(text: String): Boolean {
        val t = text.trim()
        return t.contains("://") ||
            t.contains("proxies:") ||
            t.contains("[Interface]") ||
            (t.startsWith("{") && (t.contains("\"outbounds\"") || t.contains("\"servers\"") || t.contains("\"server\""))) ||
            (t.startsWith("[") && t.contains("\"server\""))
    }

    private fun decodeQueryOrFragmentName(uri: Uri): String? {
        val raw = uri.getQueryParameter("name") ?: uri.fragment ?: return null
        return decodeUrlComponent(raw).ifBlank { null }
    }

    private fun decodeUrlComponent(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun inferCountry(name: String): String {
        val upper = name.uppercase()
        val codes = listOf("DE", "NL", "US", "UK", "GB", "FR", "FI", "SE", "CH", "CA", "JP", "SG", "TR", "AE", "CF")
        for (c in codes) {
            if (Regex("""\b$c\b""").containsMatchIn(upper)) return if (c == "UK") "GB" else c
        }
        return when {
            upper.contains("GERMANY") || upper.contains("FRANKFURT") -> "DE"
            upper.contains("NETHERLANDS") || upper.contains("AMSTERDAM") -> "NL"
            upper.contains("FINLAND") || upper.contains("HELSINKI") -> "FI"
            upper.contains("WARP") -> "CF"
            else -> "GL"
        }
    }
}
