package com.example.core.parser

import android.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Decodes and encodes AmneziaVPN `vpn://` share links using Qt's qCompress wire format:
 * [4-byte big-endian uncompressed length] + [zlib deflated UTF-8 JSON], encoded in URL-safe Base64.
 */
object AmneziaCodec {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class AmneziaDecodedPayload(
        val description: String,
        val hostName: String?,
        val containerType: String,
        val awgConfigText: String?,
        val singBoxOutboundJson: String?,
        val ovpnConfigText: String? = null,
        val rawJson: String
    )

    fun decodeVpnUri(uri: String): AmneziaDecodedPayload {
        val trimmed = uri.trim()
        require(trimmed.startsWith("vpn://")) { "Not an Amnezia vpn:// URI" }
        val b64Payload = trimmed.removePrefix("vpn://").trim()

        val padded = when (b64Payload.length % 4) {
            2 -> "$b64Payload=="
            3 -> "$b64Payload="
            else -> b64Payload
        }
        val rawBytes = Base64.decode(
            padded,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        val jsonText = if (rawBytes.size > 4) {
            // Check if Qt qCompress header + zlib header (0x78) matches
            val zlibOffset = if (rawBytes[4] == 0x78.toByte()) 4 else 0
            val decompressed = tryInflate(rawBytes, zlibOffset)
            decompressed?.toString(Charsets.UTF_8) ?: rawBytes.toString(Charsets.UTF_8)
        } else {
            rawBytes.toString(Charsets.UTF_8)
        }

        val root = json.parseToJsonElement(jsonText).jsonObject
        val description = root["description"]?.jsonPrimitive?.content
            ?: root["name"]?.jsonPrimitive?.content
            ?: "AmneziaVPN Server"
        val hostName = root["hostName"]?.jsonPrimitive?.content

        val containers = root["containers"]?.jsonArray
        if (containers != null && containers.isNotEmpty()) {
            val defaultContainer = root["defaultContainer"]?.jsonPrimitive?.content
            val selectedObj = containers
                .mapNotNull { it as? JsonObject }
                .firstOrNull { it["container"]?.jsonPrimitive?.content == defaultContainer }
                ?: containers.first().jsonObject

            val containerName = selectedObj["container"]?.jsonPrimitive?.content ?: "amnezia-awg"

            // Try AmneziaWG or WireGuard nested config first
            val awgObj = selectedObj["awg"]?.jsonObject ?: selectedObj["wireguard"]?.jsonObject
            val lastConfigStr = awgObj?.get("last_config")?.jsonPrimitive?.content
            if (!lastConfigStr.isNullOrBlank()) {
                val confText = extractConfFromLastConfig(lastConfigStr)
                if (confText != null) {
                    return AmneziaDecodedPayload(
                        description = description,
                        hostName = hostName,
                        containerType = if (containerName.contains("awg")) "AMNEZIA_WG" else "WIREGUARD",
                        awgConfigText = confText,
                        singBoxOutboundJson = null,
                        rawJson = jsonText
                    )
                }
            }

            // Try OpenVPN / Cloak container
            val ovpnObj = selectedObj["openvpn"]?.jsonObject ?: selectedObj["cloak"]?.jsonObject
            val ovpnLastConfig = ovpnObj?.get("last_config")?.jsonPrimitive?.content
            if (!ovpnLastConfig.isNullOrBlank()) {
                val ovpnText = extractOvpnFromLastConfig(ovpnLastConfig)
                if (ovpnText != null) {
                    return AmneziaDecodedPayload(
                        description = description,
                        hostName = hostName,
                        containerType = "OPENVPN",
                        awgConfigText = null,
                        singBoxOutboundJson = null,
                        ovpnConfigText = ovpnText,
                        rawJson = jsonText
                    )
                }
            }

            // Try Xray container
            val xrayObj = selectedObj["xray"]?.jsonObject
            val xrayLastConfig = xrayObj?.get("last_config")?.jsonPrimitive?.content
            if (!xrayLastConfig.isNullOrBlank()) {
                val outbound = convertAmneziaXrayToSingBoxOutbound(xrayLastConfig, description)
                if (outbound != null) {
                    return AmneziaDecodedPayload(
                        description = description,
                        hostName = hostName,
                        containerType = "VLESS",
                        awgConfigText = null,
                        singBoxOutboundJson = outbound,
                        rawJson = jsonText
                    )
                }
            }
        }

        // Direct JSON config fallback (some Amnezia links embed config directly)
        val directLastConfig = root["config"]?.jsonPrimitive?.content
        if (!directLastConfig.isNullOrBlank() && directLastConfig.contains("[Interface]")) {
            return AmneziaDecodedPayload(
                description = description,
                hostName = hostName,
                containerType = if (directLastConfig.contains("Jc =") || directLastConfig.contains("Jc=")) "AMNEZIA_WG" else "WIREGUARD",
                awgConfigText = directLastConfig,
                singBoxOutboundJson = null,
                rawJson = jsonText
            )
        }

        throw IllegalArgumentException("Unsupported Amnezia container payload")
    }

    fun applyAmneziaObfuscation(confText: String, jc: Int = 5, jmin: Int = 50, jmax: Int = 100): String {
        if (confText.contains(Regex("""(?m)^Jc\s*="""))) return confText
        val obfsBlock = """
            Jc = $jc
            Jmin = $jmin
            Jmax = $jmax
            S1 = 0
            S2 = 0
            H1 = 1
            H2 = 2
            H3 = 3
            H4 = 4
        """.trimIndent()
        return confText.replace(Regex("""(?m)^\[Peer\]"""), "$obfsBlock\n\n[Peer]")
    }

    fun stripAmneziaObfuscation(confText: String): String {
        val awgKeys = setOf("Jc", "Jmin", "Jmax", "S1", "S2", "H1", "H2", "H3", "H4")
        return confText.lines()
            .filterNot { line ->
                val key = line.trim().substringBefore("=").trim()
                key in awgKeys
            }
            .joinToString("\n")
    }

    fun replaceEndpoint(confText: String, endpoint: String): String {
        return confText.replace(
            Regex("""(?m)^Endpoint\s*=.*$"""),
            "Endpoint = $endpoint"
        )
    }

    fun applyLanBypassAllowedIps(confText: String, bypassLan: Boolean): String {
        if (!bypassLan) return confText
        val lanBypassIpv4 = "0.0.0.0/5, 8.0.0.0/7, 11.0.0.0/8, 12.0.0.0/6, 16.0.0.0/4, " +
            "32.0.0.0/3, 64.0.0.0/2, 128.0.0.0/3, 160.0.0.0/5, 168.0.0.0/6, " +
            "172.0.0.0/12, 172.32.0.0/11, 172.64.0.0/10, 172.128.0.0/9, " +
            "173.0.0.0/8, 174.0.0.0/7, 176.0.0.0/4, 192.0.0.0/9, 192.128.0.0/11, " +
            "192.160.0.0/13, 192.169.0.0/16, 192.170.0.0/15, 192.172.0.0/14, " +
            "192.176.0.0/12, 192.192.0.0/10, 193.0.0.0/8, 194.0.0.0/7, " +
            "196.0.0.0/6, 200.0.0.0/5, 208.0.0.0/4, 224.0.0.0/3"
        val lineRegex = Regex("""(?m)^AllowedIPs\s*=\s*(.+)$""")
        return lineRegex.replace(confText) { match ->
            val rawVal = match.groupValues[1]
            if (!rawVal.contains("0.0.0.0/0")) {
                match.value
            } else {
                val hasV6 = rawVal.contains("::/0")
                if (hasV6) "AllowedIPs = $lanBypassIpv4, ::/0" else "AllowedIPs = $lanBypassIpv4"
            }
        }
    }

    private fun extractOvpnFromLastConfig(lastConfigStr: String): String? {
        if (lastConfigStr.contains("remote ") && lastConfigStr.contains("dev tun")) return lastConfigStr
        return try {
            val obj = json.parseToJsonElement(lastConfigStr).jsonObject
            obj["config"]?.jsonPrimitive?.content
        } catch (_: Exception) {
            null
        }
    }

    fun encodeToVpnUri(jsonText: String): String {
        val inputBytes = jsonText.toByteArray(Charsets.UTF_8)
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        deflater.setInput(inputBytes)
        deflater.finish()

        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(inputBytes.size).array()
        out.write(header)

        val buffer = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            out.write(buffer, 0, count)
        }
        deflater.end()

        val encoded = Base64.encodeToString(
            out.toByteArray(),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "vpn://$encoded"
    }

    private fun tryInflate(bytes: ByteArray, offset: Int): ByteArray? {
        return try {
            val inflater = Inflater()
            inflater.setInput(bytes, offset, bytes.size - offset)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(2048)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput()) break
                    if (inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, count)
                }
            }
            inflater.end()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun extractConfFromLastConfig(lastConfigStr: String): String? {
        if (lastConfigStr.contains("[Interface]")) return lastConfigStr
        return try {
            val obj = json.parseToJsonElement(lastConfigStr).jsonObject
            obj["config"]?.jsonPrimitive?.content
        } catch (_: Exception) {
            null
        }
    }

    private fun convertAmneziaXrayToSingBoxOutbound(lastConfigStr: String, tag: String): String? {
        return try {
            val root = json.parseToJsonElement(lastConfigStr).jsonObject
            val outbounds = root["outbounds"]?.jsonArray ?: return null
            val first = outbounds.firstOrNull()?.jsonObject ?: return null
            val protocol = first["protocol"]?.jsonPrimitive?.content ?: return null
            if (protocol.equals("vless", ignoreCase = true)) {
                val vnext = first["settings"]?.jsonObject?.get("vnext")?.jsonArray?.firstOrNull()?.jsonObject
                    ?: return null
                val address = vnext["address"]?.jsonPrimitive?.content ?: return null
                val port = vnext["port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 443
                val user = vnext["users"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
                val uuid = user["id"]?.jsonPrimitive?.content ?: return null
                val flow = user["flow"]?.jsonPrimitive?.content ?: ""

                val stream = first["streamSettings"]?.jsonObject
                val security = stream?.get("security")?.jsonPrimitive?.content ?: "tls"
                val reality = stream?.get("realitySettings")?.jsonObject
                val tls = stream?.get("tlsSettings")?.jsonObject
                val sni = reality?.get("serverName")?.jsonPrimitive?.content
                    ?: tls?.get("serverName")?.jsonPrimitive?.content
                    ?: address
                val fp = reality?.get("fingerprint")?.jsonPrimitive?.content ?: "chrome"
                val pbk = reality?.get("publicKey")?.jsonPrimitive?.content
                val sid = reality?.get("shortId")?.jsonPrimitive?.content

                SingBoxConfigBuilder.buildVlessOutboundJson(
                    tag = "proxy",
                    server = address,
                    port = port,
                    uuid = uuid,
                    flow = flow,
                    security = security,
                    sni = sni,
                    fingerprint = fp,
                    realityPublicKey = pbk,
                    realityShortId = sid,
                    network = stream?.get("network")?.jsonPrimitive?.content ?: "tcp",
                    wsPath = null,
                    wsHost = null,
                    grpcServiceName = null,
                    alpn = emptyList(),
                    allowInsecure = false
                )
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
