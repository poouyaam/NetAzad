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

enum class VerificationOverallStatus {
    CHECKING,
    VERIFIED_UNFILTERED,
    PARTIAL_ACCESS,
    FAILED
}

data class VerificationCheckItem(
    val id: String,
    val labelEn: String,
    val labelFa: String,
    val passed: Boolean,
    val latencyMs: Long? = null,
    val detail: String = ""
)

data class ConnectionVerificationReport(
    val status: VerificationOverallStatus,
    val tunnelLatencyMs: Long? = null,
    val downloadMbps: Double? = null,
    val egressIp: String? = null,
    val egressCountry: String? = null,
    val egressIsp: String? = null,
    val checks: List<VerificationCheckItem> = emptyList(),
    val summaryMessage: String = "",
    val verifiedAtMs: Long = System.currentTimeMillis()
)

data class SpeedTestResult(
    val latencyMs: Long? = null,
    val downloadMbps: Double? = null,
    val downloadKbps: Double? = null,
    val bytesDownloaded: Long = 0L,
    val durationMs: Long = 0L,
    val endpointHost: String = "",
    val viaVpnTunnel: Boolean = true,
    val errorMessage: String? = null,
    val testedAtMs: Long = System.currentTimeMillis()
)

data class ServerBenchmarkResult(
    val profileId: String,
    val tcpLatencyMs: Int? = null,
    val tlsLatencyMs: Int? = null,
    val reachable: Boolean = false,
    val checkedAtMs: Long = System.currentTimeMillis()
)

@kotlinx.serialization.Serializable
enum class RoutingRuleAction {
    DIRECT,
    PROXY,
    BLOCK
}

@kotlinx.serialization.Serializable
enum class RoutingRuleMatchType(val labelEn: String, val labelFa: String) {
    DOMAIN_SUFFIX("Domain Suffix", "پسوند دامنه"),
    DOMAIN_KEYWORD("Domain Keyword", "کلمه کلیدی دامنه"),
    IP_CIDR("IP / CIDR Range", "رنج IP / CIDR")
}

@kotlinx.serialization.Serializable
data class CustomRoutingRule(
    val id: String,
    val pattern: String,
    val matchType: RoutingRuleMatchType,
    val action: RoutingRuleAction,
    val enabled: Boolean = true
)

enum class CountryBypassPreset(
    val code: String,
    val flagEmoji: String,
    val nameEn: String,
    val nameFa: String,
    val domainSuffixes: List<String>,
    val cidrBlocks: List<String>
) {
    IR(
        code = "IR",
        flagEmoji = "\uD83C\uDDEE\uD83C\uDDF7",
        nameEn = "Iran (.ir & local banking)",
        nameFa = "ایران (.ir و سرویس‌های داخلی)",
        domainSuffixes = listOf(
            ".ir", ".shaparak.ir", ".bmi.ir", ".bankmellat.ir",
            ".digikala.com", ".snapp.ir", ".aparat.com", ".divar.ir"
        ),
        cidrBlocks = listOf(
            "2.144.0.0/14", "5.52.0.0/14", "5.112.0.0/12", "5.160.0.0/13",
            "31.2.128.0/17", "37.98.0.0/15", "37.254.0.0/15", "46.32.0.0/16",
            "78.38.0.0/15", "85.15.0.0/16", "91.98.0.0/15", "185.4.28.0/22",
            "188.158.0.0/15", "195.146.32.0/19"
        )
    ),
    CN(
        code = "CN",
        flagEmoji = "\uD83C\uDDE8\uD83C\uDDF3",
        nameEn = "China (.cn)",
        nameFa = "چین (.cn)",
        domainSuffixes = listOf(".cn", ".qq.com", ".baidu.com", ".bilibili.com"),
        cidrBlocks = listOf(
            "1.0.1.0/24", "1.2.4.0/22", "14.0.0.0/8", "27.0.0.0/8",
            "36.0.0.0/8", "42.0.0.0/8", "58.14.0.0/15", "106.0.0.0/8",
            "110.0.0.0/7", "112.0.0.0/5", "120.0.0.0/6", "223.0.0.0/8"
        )
    ),
    RU(
        code = "RU",
        flagEmoji = "\uD83C\uDDF7\uD83C\uDDFA",
        nameEn = "Russia (.ru / .su)",
        nameFa = "روسیه (.ru / .su)",
        domainSuffixes = listOf(".ru", ".su", ".yandex.ru", ".vk.com"),
        cidrBlocks = listOf(
            "5.18.0.0/16", "31.173.0.0/16", "77.88.0.0/18",
            "87.250.224.0/19", "95.108.128.0/17", "178.154.128.0/17"
        )
    ),
    TR(
        code = "TR",
        flagEmoji = "\uD83C\uDDF9\uD83C\uDDF7",
        nameEn = "Turkey (.tr)",
        nameFa = "ترکیه (.tr)",
        domainSuffixes = listOf(".tr", ".com.tr", ".gov.tr"),
        cidrBlocks = listOf("78.160.0.0/11", "85.96.0.0/12", "88.224.0.0/11", "176.232.0.0/13")
    ),
    AE(
        code = "AE",
        flagEmoji = "\uD83C\uDDE6\uD83C\uDDEA",
        nameEn = "UAE (.ae)",
        nameFa = "امارات (.ae)",
        domainSuffixes = listOf(".ae", ".co.ae", ".gov.ae"),
        cidrBlocks = listOf("2.48.0.0/14", "5.30.0.0/15", "94.56.0.0/14", "195.229.0.0/16")
    )
}

@kotlinx.serialization.Serializable
data class AdvancedRoutingConfig(
    val defaultAction: RoutingRuleAction = RoutingRuleAction.PROXY,
    val bypassLan: Boolean = true,
    val blockAdsAndTrackers: Boolean = false,
    val countryActions: Map<String, RoutingRuleAction> = emptyMap(),
    val customRules: List<CustomRoutingRule> = emptyList()
)

enum class ServiceHealthStatus {
    HEALTHY,
    DEGRADED,
    OFFLINE,
    CHECKING,
    UNKNOWN
}

data class ManagedServiceStatus(
    val id: String,
    val nameEn: String,
    val nameFa: String,
    val endpoint: String,
    val status: ServiceHealthStatus,
    val latencyMs: Int? = null,
    val detailEn: String,
    val detailFa: String,
    val lastCheckedAtMs: Long = System.currentTimeMillis()
)

@kotlinx.serialization.Serializable
data class BotRepoSource(
    val id: String,
    val name: String,
    val repoSlug: String,
    val rawUrl: String,
    val ecosystemName: String = SourceEcosystem.HIDDIFY.name,
    val enabled: Boolean = true,
    val isCustom: Boolean = false
)

data class BotSyncReport(
    val fetchedCount: Int,
    val uniqueCandidates: Int,
    val verifiedPublishedCount: Int,
    val removedOfflineCount: Int,
    val auditedServersCount: Int,
    val healthyServersCount: Int,
    val activeSources: Int,
    val totalSources: Int,
    val durationMs: Long,
    val syncedAtMs: Long = System.currentTimeMillis(),
    val errorSummary: String? = null
)

