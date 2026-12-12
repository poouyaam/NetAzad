package com.example.core.parser

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import com.example.data.local.VpnProfileEntity
import com.example.data.model.SourceEcosystem
import com.example.data.model.VpnGateNode
import com.example.data.model.VpnProtocol
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder
import java.util.UUID

/**
 * Parses real VPN/Proxy URIs and config payloads from Hiddify, MahsaNG, Freedom-Guard,
 * Aditya-Shri (Shadowsocks + v2ray-plugin), AmneziaVPN (vpn:// & .conf), and Sing-Box JSON.
 */
object UniversalConfigParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseBatch(
        rawInput: String,
        defaultEcosystem: SourceEcosystem = SourceEcosystem.CUSTOM,
        subscriptionId: String? = null
    ): List<VpnProfileEntity> {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return emptyList()

        // 1. Check if full WireGuard / AmneziaWG .conf
        if (trimmed.contains("[Interface]") && trimmed.contains("[Peer]")) {
            return listOfNotNull(parseWireGuardConf(trimmed, defaultEcosystem, subscriptionId))
        }

        // 1b. Check if OpenVPN (.ovpn) config
        if (trimmed.contains(Regex("""(?m)^remote\s+\S+""")) &&
            (trimmed.contains("dev tun") || trimmed.contains("<ca>") || trimmed.contains("client"))
        ) {
            return listOfNotNull(parseOpenVpnConf(trimmed, defaultEcosystem, subscriptionId))
        }

        // 2. Check if Sing-Box JSON
        if (trimmed.startsWith("{")) {
            val profiles = parseSingBoxJson(trimmed, defaultEcosystem, subscriptionId)
            if (profiles.isNotEmpty()) return profiles
        }

        // 3. Decode Base64 subscription payload if not already containing URI schemes
        val expandedText = if (!trimmed.contains("://") && !trimmed.contains("proxies:")) {
            tryDecodeBase64Utf8(trimmed) ?: trimmed
        } else {
            trimmed
        }

        // 4. Check Clash YAML proxies block (Hiddify / ClashMeta)
        if (expandedText.contains("proxies:") && expandedText.contains("server:")) {
            val clashProfiles = parseClashYamlProxies(expandedText, subscriptionId)
            if (clashProfiles.isNotEmpty()) return clashProfiles
        }

        // 5. Line-by-line URI parsing (vless, vmess, trojan, ss, hy2, tuic, vpn)
        val lines = expandedText.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("//") }

        val results = mutableListOf<VpnProfileEntity>()
        for (line in lines) {
            parseSingleUri(line, defaultEcosystem, subscriptionId)?.let { results.add(it) }
        }
        return results
    }

    fun parseSingleUri(
        uriString: String,
        defaultEcosystem: SourceEcosystem = SourceEcosystem.CUSTOM,
        subscriptionId: String? = null
    ): VpnProfileEntity? {
        val line = uriString.trim()
        return runCatching {
            when {
                line.startsWith("vless://", true) -> parseVless(line, defaultEcosystem, subscriptionId)
                line.startsWith("vmess://", true) -> parseVmess(line, defaultEcosystem, subscriptionId)
                line.startsWith("trojan://", true) -> parseTrojan(line, defaultEcosystem, subscriptionId)
                line.startsWith("ss://", true) -> parseShadowsocks(line, defaultEcosystem, subscriptionId)
                line.startsWith("hy2://", true) || line.startsWith("hysteria2://", true) ->
                    parseHysteria2(line, defaultEcosystem, subscriptionId)
                line.startsWith("tuic://", true) -> parseTuic(line, defaultEcosystem, subscriptionId)
                line.startsWith("vpn://", true) -> parseAmneziaUri(line, subscriptionId)
                else -> null
            }
        }.getOrNull()
    }

    private fun parseVless(
        uriStr: String,
        defaultEcosystem: SourceEcosystem,
        subscriptionId: String?
    ): VpnProfileEntity {
        val uri = Uri.parse(uriStr)
        val uuid = uri.userInfo ?: throw IllegalArgumentException("Missing VLESS UUID")
        val host = uri.host ?: throw IllegalArgumentException("Missing VLESS host")
        val port = uri.port.takeIf { it > 0 } ?: 443
        val name = decodeFragment(uri.fragment).ifBlank { "$host:$port" }

        val security = uri.getQueryParameter("security") ?: "none"
        val flow = uri.getQueryParameter("flow") ?: ""
        val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("peer")
        val fp = uri.getQueryParameter("fp") ?: "chrome"
        val pbk = uri.getQueryParameter("pbk")
        val sid = uri.getQueryParameter("sid")
        val network = uri.getQueryParameter("type") ?: "tcp"
        val path = uri.getQueryParameter("path")
        val wsHost = uri.getQueryParameter("host")
        val serviceName = uri.getQueryParameter("serviceName")
        val alpn = uri.getQueryParameter("alpn")?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
        val insecure = uri.getQueryParameter("allowInsecure") == "1" || uri.getQueryParameter("insecure") == "1"

        val outbound = SingBoxConfigBuilder.buildVlessOutboundJson(
            server = host,
            port = port,
            uuid = uuid,
            flow = flow,
            security = security,
            sni = sni,
            fingerprint = fp,
            realityPublicKey = pbk,
            realityShortId = sid,
            network = network,
            wsPath = path,
            wsHost = wsHost,
            grpcServiceName = serviceName,
            alpn = alpn,
            allowInsecure = insecure
        )

        val eco = if (defaultEcosystem == SourceEcosystem.CUSTOM) {
            if (security.equals("reality", true)) SourceEcosystem.HIDDIFY else SourceEcosystem.MAHSANG
        } else defaultEcosystem

        return VpnProfileEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = VpnProtocol.VLESS.name,
            sourceEcosystem = eco.name,
            serverAddress = host,
            serverPort = port,
            countryCode = inferCountryCode(name),
            rawUriOrConfig = uriStr,
            singBoxOutboundJson = outbound,
            subscriptionId = subscriptionId,
            tlsFragmentSupported = security.equals("tls", true)
        )
    }

    private fun parseVmess(
        uriStr: String,
        defaultEcosystem: SourceEcosystem,
        subscriptionId: String?
    ): VpnProfileEntity {
        val b64 = uriStr.removePrefix("vmess://").removePrefix("VMESS://").trim()
        val decoded = tryDecodeBase64Utf8(b64) ?: throw IllegalArgumentException("Invalid VMess base64")
        val obj = json.parseToJsonElement(decoded).jsonObject

        val host = obj["add"]?.jsonPrimitive?.content ?: throw IllegalArgumentException("Missing VMess add")
        val port = obj["port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 443
        val uuid = obj["id"]?.jsonPrimitive?.content ?: throw IllegalArgumentException("Missing VMess id")
        val aid = obj["aid"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        val name = obj["ps"]?.jsonPrimitive?.content?.ifBlank { null } ?: "$host:$port"
        val net = obj["net"]?.jsonPrimitive?.content ?: "tcp"
        val wsHost = obj["host"]?.jsonPrimitive?.content
        val wsPath = obj["path"]?.jsonPrimitive?.content
        val tls = obj["tls"]?.jsonPrimitive?.content.equals("tls", ignoreCase = true)
        val sni = obj["sni"]?.jsonPrimitive?.content?.ifBlank { null } ?: wsHost
        val scy = obj["scy"]?.jsonPrimitive?.content ?: "auto"
        val fp = obj["fp"]?.jsonPrimitive?.content ?: "chrome"
        val alpn = obj["alpn"]?.jsonPrimitive?.content?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

        val outbound = SingBoxConfigBuilder.buildVmessOutboundJson(
            server = host,
            port = port,
            uuid = uuid,
            alterId = aid,
            security = scy,
            tlsEnabled = tls,
            sni = sni,
            fingerprint = fp,
            network = net,
            wsPath = wsPath,
            wsHost = wsHost,
            grpcServiceName = wsPath,
            alpn = alpn
        )

        val eco = if (defaultEcosystem == SourceEcosystem.CUSTOM) SourceEcosystem.MAHSANG else defaultEcosystem

        return VpnProfileEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = VpnProtocol.VMESS.name,
            sourceEcosystem = eco.name,
            serverAddress = host,
            serverPort = port,
            countryCode = inferCountryCode(name),
            rawUriOrConfig = uriStr,
            singBoxOutboundJson = outbound,
            subscriptionId = subscriptionId,
            tlsFragmentSupported = tls
        )
    }

    private fun parseTrojan(
        uriStr: String,
        defaultEcosystem: SourceEcosystem,
        subscriptionId: String?
    ): VpnProfileEntity {
        val uri = Uri.parse(uriStr)
        val password = uri.userInfo ?: throw IllegalArgumentException("Missing Trojan password")
        val host = uri.host ?: throw IllegalArgumentException("Missing Trojan host")
        val port = uri.port.takeIf { it > 0 } ?: 443
        val name = decodeFragment(uri.fragment).ifBlank { "$host:$port" }
        val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("peer") ?: host
        val fp = uri.getQueryParameter("fp") ?: "chrome"
        val network = uri.getQueryParameter("type") ?: "tcp"
        val path = uri.getQueryParameter("path")
        val wsHost = uri.getQueryParameter("host")
        val serviceName = uri.getQueryParameter("serviceName")
        val alpn = uri.getQueryParameter("alpn")?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
        val insecure = uri.getQueryParameter("allowInsecure") == "1"

        val outbound = SingBoxConfigBuilder.buildTrojanOutboundJson(
            server = host,
            port = port,
            password = password,
            sni = sni,
            fingerprint = fp,
            network = network,
            wsPath = path,
            wsHost = wsHost,
            grpcServiceName = serviceName,
            alpn = alpn,
            allowInsecure = insecure
        )

        return VpnProfileEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = VpnProtocol.TROJAN.name,
            sourceEcosystem = if (defaultEcosystem == SourceEcosystem.CUSTOM) SourceEcosystem.HIDDIFY.name else defaultEcosystem.name,
            serverAddress = host,
            serverPort = port,
            countryCode = inferCountryCode(name),
            rawUriOrConfig = uriStr,
            singBoxOutboundJson = outbound,
            subscriptionId = subscriptionId,
            tlsFragmentSupported = true
        )
    }

    private fun parseShadowsocks(
        uriStr: String,
        defaultEcosystem: SourceEcosystem,
        subscriptionId: String?
    ): VpnProfileEntity {
        val withoutScheme = uriStr.removePrefix("ss://").removePrefix("SS://")
        val fragmentIdx = withoutScheme.indexOf('#')
        val name = if (fragmentIdx >= 0) decodeFragment(withoutScheme.substring(fragmentIdx + 1)) else ""
        val coreAndQuery = if (fragmentIdx >= 0) withoutScheme.substring(0, fragmentIdx) else withoutScheme

        val queryIdx = coreAndQuery.indexOf('?')
        val authorityPart = if (queryIdx >= 0) coreAndQuery.substring(0, queryIdx) else coreAndQuery
        val queryPart = if (queryIdx >= 0) coreAndQuery.substring(queryIdx + 1) else ""

        val (method, password, host, port) = if (authorityPart.contains("@")) {
            val atIdx = authorityPart.lastIndexOf('@')
            val userInfoRaw = authorityPart.substring(0, atIdx)
            val hostPort = authorityPart.substring(atIdx + 1)
            val decodedUserInfo = if (userInfoRaw.contains(":")) {
                userInfoRaw
            } else {
                tryDecodeBase64Utf8(userInfoRaw) ?: userInfoRaw
            }
            val colonIdx = decodedUserInfo.indexOf(':')
            val m = decodedUserInfo.substring(0, colonIdx)
            val p = decodedUserInfo.substring(colonIdx + 1)
            val (h, prt) = splitHostPort(hostPort, 8388)
            Quad(m, p, h, prt)
        } else {
            val decoded = tryDecodeBase64Utf8(authorityPart)
                ?: throw IllegalArgumentException("Invalid legacy SS URI")
            val atIdx = decoded.lastIndexOf('@')
            val cred = decoded.substring(0, atIdx)
            val hostPort = decoded.substring(atIdx + 1)
            val colonIdx = cred.indexOf(':')
            val m = cred.substring(0, colonIdx)
            val p = cred.substring(colonIdx + 1)
            val (h, prt) = splitHostPort(hostPort, 8388)
            Quad(m, p, h, prt)
        }

        // Parse SIP002 plugin query (used by aditya-shri/VPN: ?plugin=v2ray-plugin;mode=websocket;tls;host=...)
        var pluginName: String? = null
        var pluginOpts: String? = null
        if (queryPart.isNotBlank()) {
            for (pair in queryPart.split("&")) {
                val kv = pair.split("=", limit = 2)
                if (kv.size == 2 && kv[0] == "plugin") {
                    val pluginDecoded = URLDecoder.decode(kv[1], "UTF-8")
                    val semi = pluginDecoded.indexOf(';')
                    if (semi >= 0) {
                        pluginName = pluginDecoded.substring(0, semi)
                        pluginOpts = pluginDecoded.substring(semi + 1)
                    } else {
                        pluginName = pluginDecoded
                    }
                }
            }
        }

        val outbound = SingBoxConfigBuilder.buildShadowsocksOutboundJson(
            server = host,
            port = port,
            method = method,
            password = password,
            plugin = pluginName,
            pluginOpts = pluginOpts
        )

        val eco = when {
            defaultEcosystem != SourceEcosystem.CUSTOM -> defaultEcosystem
            pluginName?.contains("v2ray") == true -> SourceEcosystem.ADITYA_SS
            else -> SourceEcosystem.HIDDIFY
        }

        val displayName = name.ifBlank {
            if (pluginName != null) "$host (SS+v2ray)" else "$host:$port"
        }

        return VpnProfileEntity(
            id = UUID.randomUUID().toString(),
            name = displayName,
            protocol = VpnProtocol.SHADOWSOCKS.name,
            sourceEcosystem = eco.name,
            serverAddress = host,
            serverPort = port,
            countryCode = inferCountryCode(displayName),
            rawUriOrConfig = uriStr,
            singBoxOutboundJson = outbound,
            subscriptionId = subscriptionId,
            tlsFragmentSupported = false
        )
    }

    private fun parseHysteria2(
        uriStr: String,
        defaultEcosystem: SourceEcosystem,
        subscriptionId: String?
    ): VpnProfileEntity {
        val normalized = uriStr.replaceFirst("hy2://", "https://", ignoreCase = true)
            .replaceFirst("hysteria2://", "https://", ignoreCase = true)
        val uri = Uri.parse(normalized)
        val password = uri.userInfo ?: ""
        val host = uri.host ?: throw IllegalArgumentException("Missing Hy2 host")
        val port = uri.port.takeIf { it > 0 } ?: 443
        val name = decodeFragment(uri.fragment).ifBlank { "$host:$port" }
        val sni = uri.getQueryParameter("sni") ?: host
        val obfs = uri.getQueryParameter("obfs")
        val obfsPass = uri.getQueryParameter("obfs-password")
        val insecure = uri.getQueryParameter("insecure") == "1"

        val outbound = SingBoxConfigBuilder.buildHysteria2OutboundJson(
            server = host,
            port = port,
            password = password,
            sni = sni,
            obfsType = obfs,
            obfsPassword = obfsPass,
            allowInsecure = insecure
        )

        return VpnProfileEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = VpnProtocol.HYSTERIA2.name,
            sourceEcosystem = if (defaultEcosystem == SourceEcosystem.CUSTOM) SourceEcosystem.HIDDIFY.name else defaultEcosystem.name,
            serverAddress = host,
            serverPort = port,
            countryCode = inferCountryCode(name),
            rawUriOrConfig = uriStr,
            singBoxOutboundJson = outbound,
            subscriptionId = subscriptionId
        )
    }

    private fun parseTuic(
        uriStr: String,
        defaultEcosystem: SourceEcosystem,
        subscriptionId: String?
    ): VpnProfileEntity {
        val normalized = uriStr.replaceFirst("tuic://", "https://", ignoreCase = true)
        val uri = Uri.parse(normalized)
        val userInfo = uri.userInfo ?: ""
        val parts = userInfo.split(":", limit = 2)
        val uuid = parts.getOrElse(0) { "" }
        val password = parts.getOrElse(1) { "" }
        val host = uri.host ?: throw IllegalArgumentException("Missing TUIC host")
        val port = uri.port.takeIf { it > 0 } ?: 443
        val name = decodeFragment(uri.fragment).ifBlank { "$host:$port" }
        val sni = uri.getQueryParameter("sni") ?: host
        val cc = uri.getQueryParameter("congestion_control") ?: "bbr"
        val alpn = uri.getQueryParameter("alpn")?.split(",")?.filter { it.isNotBlank() } ?: listOf("h3")
        val insecure = uri.getQueryParameter("allow_insecure") == "1"

        val outbound = SingBoxConfigBuilder.buildTuicOutboundJson(
            server = host,
            port = port,
            uuid = uuid,
            password = password,
            sni = sni,
            congestionControl = cc,
            alpn = alpn,
            allowInsecure = insecure
        )

        return VpnProfileEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = VpnProtocol.TUIC.name,
            sourceEcosystem = if (defaultEcosystem == SourceEcosystem.CUSTOM) SourceEcosystem.HIDDIFY.name else defaultEcosystem.name,
            serverAddress = host,
            serverPort = port,
            countryCode = inferCountryCode(name),
            rawUriOrConfig = uriStr,
            singBoxOutboundJson = outbound,
            subscriptionId = subscriptionId
        )
    }

    private fun parseAmneziaUri(uriStr: String, subscriptionId: String?): VpnProfileEntity {
        val decoded = AmneziaCodec.decodeVpnUri(uriStr)
        if (decoded.awgConfigText != null) {
            val (host, port) = extractEndpointFromConf(decoded.awgConfigText)
            val proto = if (decoded.containerType == "AMNEZIA_WG") VpnProtocol.AMNEZIA_WG else VpnProtocol.WIREGUARD
            return VpnProfileEntity(
                id = UUID.randomUUID().toString(),
                name = decoded.description,
                protocol = proto.name,
                sourceEcosystem = SourceEcosystem.AMNEZIA.name,
                serverAddress = host,
                serverPort = port,
                countryCode = inferCountryCode(decoded.description),
                rawUriOrConfig = uriStr,
                awgConfigText = decoded.awgConfigText,
                subscriptionId = subscriptionId
            )
        } else if (decoded.ovpnConfigText != null) {
            val remote = Regex("""(?m)^remote\s+(\S+)\s+(\d+)""").find(decoded.ovpnConfigText)
            val host = remote?.groupValues?.getOrNull(1) ?: decoded.hostName ?: "0.0.0.0"
            val port = remote?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 1194
            return VpnProfileEntity(
                id = UUID.randomUUID().toString(),
                name = decoded.description,
                protocol = VpnProtocol.OPENVPN.name,
                sourceEcosystem = SourceEcosystem.AMNEZIA.name,
                serverAddress = host,
                serverPort = port,
                countryCode = inferCountryCode(decoded.description),
                rawUriOrConfig = decoded.ovpnConfigText,
                subscriptionId = subscriptionId
            )
        } else if (decoded.singBoxOutboundJson != null) {
            val (host, port) = extractHostPortFromOutboundJson(decoded.singBoxOutboundJson)
            return VpnProfileEntity(
                id = UUID.randomUUID().toString(),
                name = decoded.description,
                protocol = VpnProtocol.VLESS.name,
                sourceEcosystem = SourceEcosystem.AMNEZIA.name,
                serverAddress = host,
                serverPort = port,
                countryCode = inferCountryCode(decoded.description),
                rawUriOrConfig = uriStr,
                singBoxOutboundJson = decoded.singBoxOutboundJson,
                subscriptionId = subscriptionId
            )
        }
        throw IllegalArgumentException("Empty Amnezia payload")
    }

    fun parseOpenVpnConf(
        ovpnText: String,
        defaultEcosystem: SourceEcosystem = SourceEcosystem.SOFTETHER_VPNGATE,
        subscriptionId: String? = null,
        customName: String? = null,
        countryCode: String? = null
    ): VpnProfileEntity? {
        val remote = Regex("""(?m)^remote\s+(\S+)(?:\s+(\d+))?""").find(ovpnText) ?: return null
        val host = remote.groupValues[1]
        val port = remote.groupValues.getOrNull(2)?.toIntOrNull() ?: 1194
        return VpnProfileEntity(
            id = UUID.randomUUID().toString(),
            name = customName ?: "OpenVPN ($host:$port)",
            protocol = VpnProtocol.OPENVPN.name,
            sourceEcosystem = defaultEcosystem.name,
            serverAddress = host,
            serverPort = port,
            countryCode = countryCode ?: inferCountryCode(customName ?: host),
            rawUriOrConfig = ovpnText,
            subscriptionId = subscriptionId
        )
    }

    fun fromVpnGateNode(node: VpnGateNode): VpnProfileEntity {
        val port = node.remotePort ?: 443
        return VpnProfileEntity(
            id = "vpngate_${node.ip}_$port",
            name = "VPN Gate ${node.countryShort.ifBlank { node.countryLong }} (${node.ip})",
            protocol = VpnProtocol.OPENVPN.name,
            sourceEcosystem = SourceEcosystem.SOFTETHER_VPNGATE.name,
            serverAddress = node.ip,
            serverPort = port,
            countryCode = node.countryShort.ifBlank { "JP" },
            rawUriOrConfig = node.ovpnConfigText,
            latencyMs = node.probedLatencyMs ?: node.pingMs.takeIf { it > 0 }
        )
    }

    fun parseWireGuardConf(
        confText: String,
        defaultEcosystem: SourceEcosystem = SourceEcosystem.AMNEZIA,
        subscriptionId: String? = null,
        customName: String? = null
    ): VpnProfileEntity? {
        if (!confText.contains("[Interface]") || !confText.contains("[Peer]")) return null
        val isAmnezia = listOf("Jc", "Jmin", "Jmax", "S1", "S2", "H1", "H2", "H3", "H4").any { key ->
            confText.lines().any { it.trim().startsWith("$key ") || it.trim().startsWith("$key=") }
        }
        val (host, port) = extractEndpointFromConf(confText)
        val proto = when {
            host.contains("cloudflareclient.com", true) -> VpnProtocol.WARP
            isAmnezia -> VpnProtocol.AMNEZIA_WG
            else -> VpnProtocol.WIREGUARD
        }
        val eco = when {
            proto == VpnProtocol.WARP -> SourceEcosystem.CLOUDFLARE_WARP
            defaultEcosystem == SourceEcosystem.CUSTOM && isAmnezia -> SourceEcosystem.AMNEZIA
            else -> defaultEcosystem
        }
        return VpnProfileEntity(
            id = UUID.randomUUID().toString(),
            name = customName ?: "${proto.displayName} ($host)",
            protocol = proto.name,
            sourceEcosystem = eco.name,
            serverAddress = host,
            serverPort = port,
            countryCode = if (proto == VpnProtocol.WARP) "CF" else "WG",
            rawUriOrConfig = confText,
            awgConfigText = confText,
            subscriptionId = subscriptionId
        )
    }

    private fun parseSingBoxJson(
        jsonStr: String,
        defaultEcosystem: SourceEcosystem,
        subscriptionId: String?
    ): List<VpnProfileEntity> {
        return runCatching {
            val root = json.parseToJsonElement(jsonStr).jsonObject
            val outbounds = root["outbounds"]?.jsonArray
            if (outbounds != null) {
                outbounds.mapNotNull { el ->
                    val obj = el.jsonObject
                    val type = obj["type"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    if (type in setOf("direct", "block", "dns", "selector", "urltest")) return@mapNotNull null
                    val server = obj["server"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val port = obj["server_port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 443
                    val tag = obj["tag"]?.jsonPrimitive?.content ?: "$type ($server)"
                    val proto = mapSingBoxTypeToProtocol(type)
                    VpnProfileEntity(
                        id = UUID.randomUUID().toString(),
                        name = tag,
                        protocol = proto.name,
                        sourceEcosystem = if (defaultEcosystem == SourceEcosystem.CUSTOM) SourceEcosystem.HIDDIFY.name else defaultEcosystem.name,
                        serverAddress = server,
                        serverPort = port,
                        countryCode = inferCountryCode(tag),
                        rawUriOrConfig = obj.toString(),
                        singBoxOutboundJson = obj.toString(),
                        subscriptionId = subscriptionId,
                        tlsFragmentSupported = obj.containsKey("tls")
                    )
                }
            } else {
                val type = root["type"]?.jsonPrimitive?.content ?: return emptyList()
                val server = root["server"]?.jsonPrimitive?.content ?: return emptyList()
                val port = root["server_port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 443
                val tag = root["tag"]?.jsonPrimitive?.content ?: "$type ($server)"
                listOf(
                    VpnProfileEntity(
                        id = UUID.randomUUID().toString(),
                        name = tag,
                        protocol = mapSingBoxTypeToProtocol(type).name,
                        sourceEcosystem = SourceEcosystem.HIDDIFY.name,
                        serverAddress = server,
                        serverPort = port,
                        countryCode = inferCountryCode(tag),
                        rawUriOrConfig = jsonStr,
                        singBoxOutboundJson = jsonStr,
                        subscriptionId = subscriptionId,
                        tlsFragmentSupported = root.containsKey("tls")
                    )
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun parseClashYamlProxies(yamlText: String, subscriptionId: String?): List<VpnProfileEntity> {
        val rawMaps = mutableListOf<Pair<String, Map<String, String>>>()

        // 1. Inline Clash dicts: - {name: "...", type: vless, ...}
        val inlineRegex = Regex("""-\s*\{([^}]+)\}""")
        for (match in inlineRegex.findAll(yamlText)) {
            val fields = match.groupValues[1].split(",").mapNotNull { part ->
                val kv = part.split(":", limit = 2)
                if (kv.size == 2) kv[0].trim().lowercase() to kv[1].trim().trim('"', '\'') else null
            }.toMap()
            if (fields.isNotEmpty()) rawMaps.add(match.value to fields)
        }

        // 2. Standard multi-line Clash YAML items under proxies:
        val lines = yamlText.lines()
        var currentFields: MutableMap<String, String>? = null
        val currentRawLines = mutableListOf<String>()
        fun flushCurrent() {
            val f = currentFields
            if (f != null && f.isNotEmpty()) {
                rawMaps.add(currentRawLines.joinToString("\n") to f)
            }
            currentFields = null
            currentRawLines.clear()
        }
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (trimmed.startsWith("- ") && !trimmed.startsWith("- {")) {
                flushCurrent()
                currentFields = mutableMapOf()
                currentRawLines.add(trimmed)
                val firstPart = trimmed.removePrefix("- ").trim()
                val kv = firstPart.split(":", limit = 2)
                if (kv.size == 2) {
                    currentFields!![kv[0].trim().lowercase()] = kv[1].trim().trim('"', '\'')
                }
            } else if (currentFields != null && line.firstOrNull()?.isWhitespace() == true && trimmed.contains(":")) {
                currentRawLines.add(trimmed)
                val kv = trimmed.split(":", limit = 2)
                if (kv.size == 2) {
                    val key = kv[0].trim().lowercase()
                    val valStr = kv[1].trim().trim('"', '\'')
                    if (valStr.isNotEmpty() && !valStr.startsWith("{")) {
                        currentFields!![key] = valStr
                    } else if (key == "ws-opts" || key == "grpc-opts") {
                        // sub-keys path/host/grpc-service-name follow on next indented lines
                    }
                }
            } else if (trimmed.startsWith("proxy-groups:") || trimmed.startsWith("rules:")) {
                flushCurrent()
                break
            } else if (currentFields != null && line.firstOrNull()?.isWhitespace() != true) {
                flushCurrent()
            }
        }
        flushCurrent()

        val results = mutableListOf<VpnProfileEntity>()
        val seenKeys = mutableSetOf<String>()
        for ((rawSnippet, fields) in rawMaps) {
            val type = fields["type"]?.lowercase() ?: continue
            val server = fields["server"] ?: continue
            val port = fields["port"]?.toIntOrNull() ?: continue
            val name = fields["name"] ?: "$type-$server"
            val dedupKey = "$type|$server|$port|$name"
            if (!seenKeys.add(dedupKey)) continue

            val sni = fields["servername"] ?: fields["sni"]
            val net = fields["network"] ?: "tcp"
            val path = fields["path"]
            val hostHeader = fields["host"]
            val grpcSvc = fields["grpc-service-name"] ?: fields["servicename"]

            val outbound = when (type) {
                "vless" -> SingBoxConfigBuilder.buildVlessOutboundJson(
                    server = server, port = port,
                    uuid = fields["uuid"] ?: continue,
                    flow = fields["flow"] ?: "",
                    security = if (!fields["public-key"].isNullOrBlank()) "reality" else if (fields["tls"] == "true") "tls" else "none",
                    sni = sni,
                    fingerprint = fields["client-fingerprint"] ?: "chrome",
                    realityPublicKey = fields["public-key"],
                    realityShortId = fields["short-id"],
                    network = net,
                    wsPath = path,
                    wsHost = hostHeader,
                    grpcServiceName = grpcSvc
                )
                "vmess" -> SingBoxConfigBuilder.buildVmessOutboundJson(
                    server = server, port = port,
                    uuid = fields["uuid"] ?: continue,
                    alterId = fields["alterid"]?.toIntOrNull() ?: 0,
                    tlsEnabled = fields["tls"] == "true",
                    sni = sni,
                    network = net,
                    wsPath = path,
                    wsHost = hostHeader,
                    grpcServiceName = grpcSvc
                )
                "trojan" -> SingBoxConfigBuilder.buildTrojanOutboundJson(
                    server = server, port = port,
                    password = fields["password"] ?: continue,
                    sni = sni ?: server,
                    network = net,
                    wsPath = path,
                    wsHost = hostHeader,
                    grpcServiceName = grpcSvc
                )
                "ss" -> SingBoxConfigBuilder.buildShadowsocksOutboundJson(
                    server = server, port = port,
                    method = fields["cipher"] ?: "aes-256-gcm",
                    password = fields["password"] ?: continue
                )
                "hysteria2", "hy2" -> SingBoxConfigBuilder.buildHysteria2OutboundJson(
                    server = server, port = port,
                    password = fields["password"] ?: continue,
                    sni = fields["sni"] ?: server
                )
                else -> null
            } ?: continue

            results.add(
                VpnProfileEntity(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    protocol = mapSingBoxTypeToProtocol(type).name,
                    sourceEcosystem = SourceEcosystem.HIDDIFY.name,
                    serverAddress = server,
                    serverPort = port,
                    countryCode = inferCountryCode(name),
                    rawUriOrConfig = rawSnippet,
                    singBoxOutboundJson = outbound,
                    subscriptionId = subscriptionId,
                    tlsFragmentSupported = fields["tls"] == "true" || type == "trojan"
                )
            )
        }
        return results
    }

    /**
     * Generates a real SIP002 Shadowsocks + v2ray-plugin URI following aditya-shri/VPN specification.
     */
    fun buildAdityaShadowsocksUri(
        domain: String,
        port: Int,
        password: String,
        method: String = "chacha20-ietf-poly1305",
        wsPath: String = "/v2ray",
        useTls: Boolean = true,
        label: String = "Aditya-SS"
    ): String {
        val cleanDomain = domain.trim()
        val userInfoB64 = Base64.encodeToString(
            "$method:$password".toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val pluginParts = buildList {
            add("v2ray-plugin")
            add("mode=websocket")
            if (useTls) add("tls")
            add("host=$cleanDomain")
            if (wsPath.isNotBlank()) add("path=${if (wsPath.startsWith("/")) wsPath else "/$wsPath"}")
        }.joinToString(";")
        val encodedPlugin = java.net.URLEncoder.encode(pluginParts, "UTF-8")
        val encodedLabel = java.net.URLEncoder.encode(label, "UTF-8")
        return "ss://$userInfoB64@$cleanDomain:$port/?plugin=$encodedPlugin#$encodedLabel"
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return runCatching {
            val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (bitMatrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        }.getOrNull()
    }

    private fun extractEndpointFromConf(confText: String): Pair<String, Int> {
        val endpointLine = confText.lines()
            .firstOrNull { it.trim().startsWith("Endpoint", ignoreCase = true) }
            ?: return "0.0.0.0" to 51820
        val value = endpointLine.substringAfter("=").trim()
        return splitHostPort(value, 51820)
    }

    private fun extractHostPortFromOutboundJson(outboundJson: String): Pair<String, Int> {
        return runCatching {
            val obj = json.parseToJsonElement(outboundJson).jsonObject
            val host = obj["server"]?.jsonPrimitive?.content ?: "0.0.0.0"
            val port = obj["server_port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 443
            host to port
        }.getOrDefault("0.0.0.0" to 443)
    }

    private fun mapSingBoxTypeToProtocol(type: String): VpnProtocol = when (type.lowercase()) {
        "vless" -> VpnProtocol.VLESS
        "vmess" -> VpnProtocol.VMESS
        "trojan" -> VpnProtocol.TROJAN
        "shadowsocks", "ss" -> VpnProtocol.SHADOWSOCKS
        "hysteria2", "hy2" -> VpnProtocol.HYSTERIA2
        "tuic" -> VpnProtocol.TUIC
        "wireguard" -> VpnProtocol.WIREGUARD
        else -> VpnProtocol.SING_BOX_JSON
    }

    private fun splitHostPort(hostPort: String, defaultPort: Int): Pair<String, Int> {
        val trimmed = hostPort.trim()
        return if (trimmed.startsWith("[")) {
            val endBracket = trimmed.indexOf(']')
            val h = if (endBracket > 0) trimmed.substring(1, endBracket) else trimmed
            val p = trimmed.substringAfter("]:", "").toIntOrNull() ?: defaultPort
            h to p
        } else {
            val colon = trimmed.lastIndexOf(':')
            if (colon > 0) {
                trimmed.substring(0, colon) to (trimmed.substring(colon + 1).toIntOrNull() ?: defaultPort)
            } else {
                trimmed to defaultPort
            }
        }
    }

    private fun tryDecodeBase64Utf8(input: String): String? {
        val clean = input.trim().replace("\n", "").replace("\r", "")
        if (clean.length < 8) return null
        return runCatching {
            val normalized = clean.replace('-', '+').replace('_', '/')
            val padded = when (normalized.length % 4) {
                2 -> "$normalized=="
                3 -> "$normalized="
                else -> normalized
            }
            val bytes = Base64.decode(padded, Base64.DEFAULT)
            val text = bytes.toString(Charsets.UTF_8)
            if (text.any { it.code < 9 || (it.code in 14..31) }) null else text
        }.getOrNull()
    }

    private fun decodeFragment(fragment: String?): String {
        if (fragment.isNullOrBlank()) return ""
        return runCatching { URLDecoder.decode(fragment, "UTF-8") }.getOrDefault(fragment)
    }

    private fun inferCountryCode(name: String): String {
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

    private data class Quad(val a: String, val b: String, val c: String, val d: Int)
}
