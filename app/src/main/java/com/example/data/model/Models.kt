package com.example.data.model

enum class VpnProtocol(val displayName: String, val engineType: TunnelEngineType) {
    VLESS("VLESS", TunnelEngineType.SING_BOX),
    VMESS("VMess", TunnelEngineType.SING_BOX),
    TROJAN("Trojan", TunnelEngineType.SING_BOX),
    SHADOWSOCKS("Shadowsocks", TunnelEngineType.SING_BOX),
    HYSTERIA2("Hysteria2", TunnelEngineType.SING_BOX),
    TUIC("TUIC", TunnelEngineType.SING_BOX),
    AMNEZIA_WG("AmneziaWG", TunnelEngineType.AMNEZIA_WG),
    WIREGUARD("WireGuard", TunnelEngineType.AMNEZIA_WG),
    WARP("WARP+", TunnelEngineType.AMNEZIA_WG),
    OPENVPN("OpenVPN / SoftEther", TunnelEngineType.OPENVPN),
    SING_BOX_JSON("Sing-Box", TunnelEngineType.SING_BOX)
}

enum class SourceEcosystem(val labelFa: String, val labelEn: String) {
    HIDDIFY("Hiddify / Sing-Box", "Hiddify / Sing-Box"),
    MAHSANG("MahsaNG / Xray", "MahsaNG / Xray"),
    FREEDOM_GUARD("Freedom Guard", "Freedom Guard"),
    ADITYA_SS("Aditya SS + v2ray", "Aditya SS + v2ray"),
    AMNEZIA("AmneziaVPN", "AmneziaVPN"),
    SOFTETHER_VPNGATE("SoftEther VPN Gate", "SoftEther VPN Gate"),
    CLOUDFLARE_WARP("Cloudflare WARP", "Cloudflare WARP"),
    CUSTOM("سفارشی", "Custom")
}

enum class TunnelEngineType {
    SING_BOX,
    AMNEZIA_WG,
    OPENVPN
}

enum class ConnectionMethod(
    val titleFa: String,
    val titleEn: String,
    val descFa: String,
    val descEn: String
) {
    AUTO_FAILOVER(
        titleFa = "اتصال هوشمند چندمسیره (Auto Failover)",
        titleEn = "Smart Multi-Tunnel (Auto Failover)",
        descFa = "تست خودکار بهترین سرور و سوییچ بین AmneziaWG، Sing-Box و SoftEther",
        descEn = "Automatically probes & switches between AmneziaWG, Sing-Box & SoftEther"
    ),
    AMNEZIA_WG_OBFS(
        titleFa = "AmneziaWG + WARP (ضد DPI)",
        titleEn = "AmneziaWG + WARP (Anti-DPI)",
        descFa = "پروتکل Amnezia با بسته‌های مبهم‌سازی Jc/Jmin/Jmax/H1-H4 روی WARP",
        descEn = "Amnezia obfuscated WireGuard (Jc/Jmin/Jmax/H1-H4) over WARP"
    ),
    SINGBOX_TLS_FRAGMENT(
        titleFa = "Sing-Box + TLS Fragment (Hiddify/MahsaNG)",
        titleEn = "Sing-Box + TLS Fragment",
        descFa = "قطعه‌بندی TLS ClientHello + DNS رمزنگاری شده DoH برای عبور از فیلتر SNI",
        descEn = "Splits TLS ClientHello + DoH for strict SNI censorship bypass"
    ),
    SINGBOX_STANDARD(
        titleFa = "Sing-Box مستقیم (Reality / Hy2 / TUIC)",
        titleEn = "Sing-Box Direct (Reality / Hy2 / TUIC)",
        descFa = "سرعت بالا برای VLESS Reality، Hysteria2، TUIC و Shadowsocks",
        descEn = "High-throughput Sing-Box core for Reality, Hysteria2 & TUIC"
    ),
    SOFTETHER_OPENVPN(
        titleFa = "SoftEther VPN Gate (OpenVPN3)",
        titleEn = "SoftEther VPN Gate (OpenVPN3)",
        descFa = "اتصال مستقیم به رله‌های رایگان دانشگاه تسوکوبا با موتور OpenVPN3",
        descEn = "Direct OpenVPN3 tunnel to University of Tsukuba SoftEther relays"
    )
}

enum class QuickVpnPreset(
    val brandTitle: String,
    val subtitleFa: String,
    val subtitleEn: String,
    val methodHintFa: String,
    val methodHintEn: String
) {
    SADAF(
        brandTitle = "Sadaf VPN",
        subtitleFa = "اتصال تک‌ضربه یکپارچه با پایداری خودکار روی وای‌فای و موبایل",
        subtitleEn = "One-Tap Start • Seamless VpnService across Wi-Fi & Cellular",
        methodHintFa = "ساختار اتصال: VpnService یکپارچه + AmneziaWG / Sing-Box بهینه",
        methodHintEn = "Engine: Seamless One-Tap VpnService (Auto Fast WireGuard/Sing-Box)"
    ),
    TOKSA_ROKSA(
        brandTitle = "Toksa / Roksa VPN",
        subtitleFa = "انتخاب سرور بر اساس کشور + پایش زنده IP و وضعیت اتصال",
        subtitleEn = "Country Relay Selector + Live Current IP & Radar Status",
        methodHintFa = "ساختار اتصال: تونل OpenVPN3 / SoftEther منطقه‌ای با آی‌پی اختصاصی کشور",
        methodHintEn = "Engine: Dedicated Country OpenVPN3 / SoftEther Relay Tunnel"
    ),
    VERDE(
        brandTitle = "Verde VPN",
        subtitleFa = "رمزنگاری نظامی + قفل DoH و مسدودسازی نشت ترافیک (Kill-Switch Safe)",
        subtitleEn = "Encrypted Fast Route + Encrypted DoH & Leak Protection",
        methodHintFa = "ساختار اتصال: Global Leak-Safe Tunnel با DoH رمزنگاری شده",
        methodHintEn = "Engine: Global Encrypted Route + DoH Leak-Safe Guard"
    )
}

enum class RoutingMode(val id: String, val labelFa: String, val labelEn: String) {
    ALL_TRAFFIC("ALL_TRAFFIC", "همه ترافیک (Global)", "All Traffic (Global)"),
    BYPASS_LAN("BYPASS_LAN", "دور زدن شبکه داخلی (LAN Bypass)", "Bypass LAN & Private IPs"),
    BYPASS_LAN_AND_IR("BYPASS_LAN_AND_IR", "دور زدن دامنه‌های داخلی (.ir)", "Bypass LAN & Local (.ir)")
}

enum class ConnectionOrigin(val titleFa: String, val titleEn: String) {
    HOME("صفحه اصلی", "Home"),
    SADAF("Sadaf VPN", "Sadaf VPN"),
    TOKSA_ROKSA("Toksa / Roksa VPN", "Toksa / Roksa VPN"),
    VERDE("Verde VPN", "Verde VPN"),
    VPNGATE("SoftEther VPN Gate", "SoftEther VPN Gate")
}

sealed interface VpnConnectionState {
    data object Disconnected : VpnConnectionState
    data class Connecting(
        val profileId: String,
        val profileName: String,
        val engineType: TunnelEngineType,
        val connectingPhase: String = "",
        val origin: ConnectionOrigin = ConnectionOrigin.HOME
    ) : VpnConnectionState

    data class Connected(
        val profileId: String,
        val profileName: String,
        val protocolLabel: String,
        val engineType: TunnelEngineType,
        val startedAtMs: Long,
        val uplinkBps: Long = 0L,
        val downlinkBps: Long = 0L,
        val uplinkTotal: Long = 0L,
        val downlinkTotal: Long = 0L,
        val activeConnections: Int = 0,
        val origin: ConnectionOrigin = ConnectionOrigin.HOME
    ) : VpnConnectionState

    data class Error(
        val message: String,
        val origin: ConnectionOrigin? = null
    ) : VpnConnectionState
}

data class VpnGateNode(
    val hostName: String,
    val ip: String,
    val score: Long,
    val pingMs: Int,
    val speedBps: Long,
    val countryLong: String,
    val countryShort: String,
    val numVpnSessions: Int,
    val uptimeMs: Long,
    val totalUsers: Long,
    val operatorName: String,
    val message: String,
    val ovpnConfigText: String,
    val remotePort: Int?,
    val remoteProto: String?,
    val probedLatencyMs: Int? = null
)

data class DiagnosticResult(
    val targetHost: String,
    val targetPort: Int,
    val dohServer: String,
    val resolvedIps: List<String>,
    val dohLatencyMs: Long?,
    val tcpLatencyMs: Long?,
    val tlsLatencyMs: Long?,
    val tlsVersion: String?,
    val httpStatusCode: Int?,
    val errorMessage: String? = null
)

data class WarpScanResult(
    val ip: String,
    val port: Int,
    val latencyMs: Long,
    val reachable: Boolean
) {
    val endpoint: String get() = "$ip:$port"
}

data class EgressIpInfo(
    val ip: String,
    val country: String?,
    val isp: String?,
    val city: String?
)
