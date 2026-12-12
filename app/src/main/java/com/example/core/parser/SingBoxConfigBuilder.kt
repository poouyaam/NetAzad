package com.example.core.parser

import com.example.data.local.UserSettings
import com.example.data.model.RoutingMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URI

/**
 * Generates sing-box 1.12+ JSON configurations compatible with Libbox (net.clever-vpn:libbox-android:2.1.5).
 */
object SingBoxConfigBuilder {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun buildFullSingBoxConfig(
        outboundJson: String,
        settings: UserSettings,
        forDirectSingBoxProfile: Boolean = false,
        localMixedPort: Int? = null
    ): String {
        val parsedOutbound = runCatching {
            if (forDirectSingBoxProfile) {
                val root = json.parseToJsonElement(outboundJson).jsonObject
                val outbounds = root["outbounds"]?.jsonArray
                if (outbounds != null && outbounds.isNotEmpty()) {
                    outbounds.firstOrNull {
                        val t = it.jsonObject["type"]?.jsonPrimitive?.content
                        t != "direct" && t != "block" && t != "dns"
                    }?.jsonObject ?: outbounds.first().jsonObject
                } else {
                    root
                }
            } else {
                json.parseToJsonElement(outboundJson).jsonObject
            }
        }.getOrElse {
            throw IllegalArgumentException("Invalid outbound JSON: ${it.message}")
        }

        val proxyOutbound = enrichOutboundWithSettings(parsedOutbound, settings)

        val dohUri = runCatching { URI(settings.dohServerUrl) }.getOrNull()
        val dohHost = dohUri?.host ?: "1.1.1.1"
        val dohPath = dohUri?.path?.takeIf { it.isNotBlank() } ?: "/dns-query"

        val routeRules = buildJsonArray {
            add(buildJsonObject { put("action", "sniff") })
            add(buildJsonObject {
                put("protocol", "dns")
                put("action", "hijack-dns")
            })
            if (settings.routingMode == RoutingMode.BYPASS_LAN || settings.routingMode == RoutingMode.BYPASS_LAN_AND_IR) {
                add(buildJsonObject {
                    put("ip_is_private", true)
                    put("outbound", "direct")
                })
            }
            if (settings.routingMode == RoutingMode.BYPASS_LAN_AND_IR) {
                add(buildJsonObject {
                    put("domain_suffix", buildJsonArray {
                        add(JsonPrimitive(".ir"))
                    })
                    put("outbound", "direct")
                })
            }
        }

        val fullConfig = buildJsonObject {
            put("log", buildJsonObject {
                put("level", "info")
                put("timestamp", true)
            })
            put("dns", buildJsonObject {
                put("servers", buildJsonArray {
                    add(buildJsonObject {
                        put("tag", "remote-dns")
                        put("type", "https")
                        put("server", dohHost)
                        put("path", dohPath)
                        put("domain_resolver", "local-dns")
                        put("detour", "proxy")
                    })
                    add(buildJsonObject {
                        put("tag", "local-dns")
                        put("type", "local")
                    })
                })
                put("rules", buildJsonArray {
                    if (settings.routingMode == RoutingMode.BYPASS_LAN_AND_IR) {
                        add(buildJsonObject {
                            put("domain_suffix", buildJsonArray { add(JsonPrimitive(".ir")) })
                            put("server", "local-dns")
                        })
                    }
                })
                put("final", "remote-dns")
                put("strategy", "prefer_ipv4")
                put("independent_cache", true)
            })
            put("inbounds", buildJsonArray {
                add(buildJsonObject {
                    put("type", "tun")
                    put("tag", "tun-in")
                    put("address", buildJsonArray {
                        add(JsonPrimitive("172.19.0.1/30"))
                        add(JsonPrimitive("fdfe:dcba:9876::1/126"))
                    })
                    put("mtu", settings.mtu.coerceIn(1200, 9000))
                    put("auto_route", true)
                    put("strict_route", false)
                    put("stack", "gvisor")
                })
                if (localMixedPort != null && localMixedPort > 0) {
                    add(buildJsonObject {
                        put("type", "mixed")
                        put("tag", "mixed-in")
                        put("listen", "127.0.0.1")
                        put("listen_port", localMixedPort)
                    })
                }
            })
            put("outbounds", buildJsonArray {
                add(proxyOutbound)
                add(buildJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                })
            })
            put("route", buildJsonObject {
                put("auto_detect_interface", true)
                put("default_domain_resolver", "local-dns")
                put("rules", routeRules)
                put("final", "proxy")
            })
        }

        return json.encodeToString(JsonObject.serializer(), fullConfig)
    }

    private fun enrichOutboundWithSettings(outbound: JsonObject, settings: UserSettings): JsonObject {
        val map = outbound.toMutableMap()
        map["tag"] = JsonPrimitive("proxy")
        val type = map["type"]?.jsonPrimitive?.content ?: ""

        // Apply TLS Fragment dialer options for TLS-carrying protocols (MahsaNG / Hiddify)
        if (settings.tlsFragmentEnabled && type in setOf("vless", "vmess", "trojan", "shadowsocks")) {
            val hasTls = map["tls"]?.jsonObject?.get("enabled")?.jsonPrimitive?.content == "true"
            if (hasTls) {
                map["tls_fragment"] = JsonPrimitive(true)
                map["tls_fragment_fallback_delay"] = JsonPrimitive("500ms")
            }
        }

        if (settings.muxEnabled && type in setOf("vless", "vmess", "trojan", "shadowsocks")) {
            val hasVisionFlow = map["flow"]?.jsonPrimitive?.content?.contains("vision") == true
            if (!hasVisionFlow && !map.containsKey("multiplex")) {
                map["multiplex"] = buildJsonObject {
                    put("enabled", true)
                    put("protocol", "h2mux")
                    put("max_connections", 4)
                    put("min_streams", 4)
                }
            }
        }

        return JsonObject(map)
    }

    fun buildVlessOutboundJson(
        tag: String = "proxy",
        server: String,
        port: Int,
        uuid: String,
        flow: String = "",
        security: String = "none",
        sni: String? = null,
        fingerprint: String? = null,
        realityPublicKey: String? = null,
        realityShortId: String? = null,
        network: String = "tcp",
        wsPath: String? = null,
        wsHost: String? = null,
        grpcServiceName: String? = null,
        alpn: List<String> = emptyList(),
        allowInsecure: Boolean = false
    ): String {
        val obj = buildJsonObject {
            put("type", "vless")
            put("tag", tag)
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            if (flow.isNotBlank()) put("flow", flow)
            put("packet_encoding", "xudp")

            if (security.equals("tls", true) || security.equals("reality", true)) {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    if (!sni.isNullOrBlank()) put("server_name", sni)
                    if (allowInsecure) put("insecure", true)
                    if (alpn.isNotEmpty()) {
                        put("alpn", buildJsonArray { alpn.forEach { add(JsonPrimitive(it)) } })
                    }
                    if (!fingerprint.isNullOrBlank()) {
                        put("utls", buildJsonObject {
                            put("enabled", true)
                            put("fingerprint", fingerprint)
                        })
                    }
                    if (security.equals("reality", true) && !realityPublicKey.isNullOrBlank()) {
                        put("reality", buildJsonObject {
                            put("enabled", true)
                            put("public_key", realityPublicKey)
                            if (!realityShortId.isNullOrBlank()) put("short_id", realityShortId)
                        })
                    }
                })
            }

            addTransportIfNeeded(this, network, wsPath, wsHost, grpcServiceName)
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun buildVmessOutboundJson(
        tag: String = "proxy",
        server: String,
        port: Int,
        uuid: String,
        alterId: Int = 0,
        security: String = "auto",
        tlsEnabled: Boolean = false,
        sni: String? = null,
        fingerprint: String? = null,
        network: String = "tcp",
        wsPath: String? = null,
        wsHost: String? = null,
        grpcServiceName: String? = null,
        alpn: List<String> = emptyList(),
        allowInsecure: Boolean = false
    ): String {
        val obj = buildJsonObject {
            put("type", "vmess")
            put("tag", tag)
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            put("alter_id", alterId)
            put("security", security.ifBlank { "auto" })

            if (tlsEnabled) {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    if (!sni.isNullOrBlank()) put("server_name", sni)
                    if (allowInsecure) put("insecure", true)
                    if (alpn.isNotEmpty()) {
                        put("alpn", buildJsonArray { alpn.forEach { add(JsonPrimitive(it)) } })
                    }
                    if (!fingerprint.isNullOrBlank()) {
                        put("utls", buildJsonObject {
                            put("enabled", true)
                            put("fingerprint", fingerprint)
                        })
                    }
                })
            }

            addTransportIfNeeded(this, network, wsPath, wsHost, grpcServiceName)
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun buildTrojanOutboundJson(
        tag: String = "proxy",
        server: String,
        port: Int,
        password: String,
        sni: String? = null,
        fingerprint: String? = null,
        network: String = "tcp",
        wsPath: String? = null,
        wsHost: String? = null,
        grpcServiceName: String? = null,
        alpn: List<String> = emptyList(),
        allowInsecure: Boolean = false
    ): String {
        val obj = buildJsonObject {
            put("type", "trojan")
            put("tag", tag)
            put("server", server)
            put("server_port", port)
            put("password", password)
            put("tls", buildJsonObject {
                put("enabled", true)
                put("server_name", sni?.takeIf { it.isNotBlank() } ?: server)
                if (allowInsecure) put("insecure", true)
                if (alpn.isNotEmpty()) {
                    put("alpn", buildJsonArray { alpn.forEach { add(JsonPrimitive(it)) } })
                }
                if (!fingerprint.isNullOrBlank()) {
                    put("utls", buildJsonObject {
                        put("enabled", true)
                        put("fingerprint", fingerprint)
                    })
                }
            })
            addTransportIfNeeded(this, network, wsPath, wsHost, grpcServiceName)
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun buildShadowsocksOutboundJson(
        tag: String = "proxy",
        server: String,
        port: Int,
        method: String,
        password: String,
        plugin: String? = null,
        pluginOpts: String? = null
    ): String {
        val obj = buildJsonObject {
            put("type", "shadowsocks")
            put("tag", tag)
            put("server", server)
            put("server_port", port)
            put("method", method)
            put("password", password)
            if (!plugin.isNullOrBlank()) {
                put("plugin", plugin)
                if (!pluginOpts.isNullOrBlank()) put("plugin_opts", pluginOpts)
            }
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun buildHysteria2OutboundJson(
        tag: String = "proxy",
        server: String,
        port: Int,
        password: String,
        sni: String? = null,
        obfsType: String? = null,
        obfsPassword: String? = null,
        allowInsecure: Boolean = false
    ): String {
        val obj = buildJsonObject {
            put("type", "hysteria2")
            put("tag", tag)
            put("server", server)
            put("server_port", port)
            put("password", password)
            if (!obfsType.isNullOrBlank() && !obfsPassword.isNullOrBlank()) {
                put("obfs", buildJsonObject {
                    put("type", obfsType)
                    put("password", obfsPassword)
                })
            }
            put("tls", buildJsonObject {
                put("enabled", true)
                put("server_name", sni?.takeIf { it.isNotBlank() } ?: server)
                if (allowInsecure) put("insecure", true)
                put("alpn", buildJsonArray { add(JsonPrimitive("h3")) })
            })
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun buildTuicOutboundJson(
        tag: String = "proxy",
        server: String,
        port: Int,
        uuid: String,
        password: String,
        sni: String? = null,
        congestionControl: String = "bbr",
        alpn: List<String> = listOf("h3"),
        allowInsecure: Boolean = false
    ): String {
        val obj = buildJsonObject {
            put("type", "tuic")
            put("tag", tag)
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            put("password", password)
            put("congestion_control", congestionControl.ifBlank { "bbr" })
            put("tls", buildJsonObject {
                put("enabled", true)
                put("server_name", sni?.takeIf { it.isNotBlank() } ?: server)
                if (allowInsecure) put("insecure", true)
                if (alpn.isNotEmpty()) {
                    put("alpn", buildJsonArray { alpn.forEach { add(JsonPrimitive(it)) } })
                }
            })
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    private fun addTransportIfNeeded(
        builder: kotlinx.serialization.json.JsonObjectBuilder,
        network: String,
        wsPath: String?,
        wsHost: String?,
        grpcServiceName: String?
    ) {
        when (network.lowercase()) {
            "ws", "websocket" -> {
                builder.put("transport", buildJsonObject {
                    put("type", "ws")
                    put("path", wsPath?.takeIf { it.isNotBlank() } ?: "/")
                    if (!wsHost.isNullOrBlank()) {
                        put("headers", buildJsonObject { put("Host", wsHost) })
                    }
                })
            }
            "grpc" -> {
                builder.put("transport", buildJsonObject {
                    put("type", "grpc")
                    put("service_name", grpcServiceName?.takeIf { it.isNotBlank() } ?: "grpc")
                })
            }
            "http", "h2" -> {
                builder.put("transport", buildJsonObject {
                    put("type", "http")
                    if (!wsHost.isNullOrBlank()) {
                        put("host", buildJsonArray { add(JsonPrimitive(wsHost)) })
                    }
                    if (!wsPath.isNullOrBlank()) put("path", wsPath)
                })
            }
            "httpupgrade" -> {
                builder.put("transport", buildJsonObject {
                    put("type", "httpupgrade")
                    if (!wsHost.isNullOrBlank()) put("host", wsHost)
                    if (!wsPath.isNullOrBlank()) put("path", wsPath)
                })
            }
        }
    }
}
