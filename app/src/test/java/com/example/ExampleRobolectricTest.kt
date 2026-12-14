package com.example

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.core.network.NetworkSpeedAndReachabilityTester
import com.example.core.network.UpstreamProxyBotAndMonitor
import com.example.core.parser.AmneziaCodec
import com.example.core.parser.SingBoxConfigBuilder
import com.example.core.parser.SubscriptionLinkParser
import com.example.core.parser.UniversalConfigParser
import com.example.data.local.UserSettings
import com.example.data.local.VpnProfileEntity
import com.example.data.model.AdvancedRoutingConfig
import com.example.data.model.BotRepoSource
import com.example.data.model.CustomRoutingRule
import com.example.data.model.RoutingRuleAction
import com.example.data.model.RoutingRuleMatchType
import com.example.data.model.SourceEcosystem
import com.example.data.model.TunnelEngineType
import com.example.data.model.VpnGateNode
import com.example.data.model.VpnProtocol
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("AzadNetplus", appName)
  }

  @Test
  fun `parse vless reality and build singbox config with local mixed inbound`() {
    val uri = "vless://b831381d-6324-4d53-ad4f-8cda98b30811@1.2.3.4:443?security=reality&sni=www.microsoft.com&fp=chrome&pbk=abc123&sid=a1b2&flow=xtls-rprx-vision#Test-Reality"
    val profiles = UniversalConfigParser.parseBatch(uri)
    assertEquals(1, profiles.size)
    val p = profiles.first()
    assertEquals(VpnProtocol.VLESS, p.protocolEnum())
    assertEquals("1.2.3.4", p.serverAddress)
    assertEquals(443, p.serverPort)
    assertNotNull(p.singBoxOutboundJson)
    val fullConfig = SingBoxConfigBuilder.buildFullSingBoxConfig(
      p.singBoxOutboundJson!!,
      UserSettings(),
      localMixedPort = 10808
    )
    assertTrue(fullConfig.contains("\"type\": \"vless\""))
    assertTrue(fullConfig.contains("\"hijack-dns\""))
    assertTrue(fullConfig.contains("\"type\": \"mixed\""))
    assertTrue(fullConfig.contains("10808"))
  }

  @Test
  fun `parse aditya shadowsocks v2ray plugin uri`() {
    val uri = UniversalConfigParser.buildAdityaShadowsocksUri(
      domain = "example.org",
      port = 443,
      password = "secret",
      wsPath = "/v2ray",
      useTls = true,
      label = "Aditya-Test"
    )
    val profiles = UniversalConfigParser.parseBatch(uri)
    assertEquals(1, profiles.size)
    val p = profiles.first()
    assertEquals(VpnProtocol.SHADOWSOCKS, p.protocolEnum())
    assertTrue(p.singBoxOutboundJson!!.contains("v2ray-plugin"))
  }

  @Test
  fun `roundtrip amnezia vpn link encoding and decoding`() {
    val sampleJson = """
      {
        "description": "Amnezia Test",
        "defaultContainer": "amnezia-awg",
        "containers": [{
          "container": "amnezia-awg",
          "awg": {
            "last_config": "[Interface]\nPrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=\nAddress = 10.8.1.2/32\nJc = 4\nJmin = 40\nJmax = 70\n\n[Peer]\nPublicKey = BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=\nEndpoint = 5.6.7.8:51820\nAllowedIPs = 0.0.0.0/0"
          }
        }]
      }
    """.trimIndent()
    val vpnUri = AmneziaCodec.encodeToVpnUri(sampleJson)
    val profiles = UniversalConfigParser.parseBatch(vpnUri)
    assertEquals(1, profiles.size)
    val p = profiles.first()
    assertEquals(VpnProtocol.AMNEZIA_WG, p.protocolEnum())
    assertEquals("5.6.7.8", p.serverAddress)
    assertEquals(51820, p.serverPort)
  }

  @Test
  fun `parse openvpn ovpn config and convert vpngate node`() {
    val ovpn = """
      client
      dev tun
      proto tcp
      remote 219.100.37.242 443
    """.trimIndent()
    val parsed = UniversalConfigParser.parseBatch(ovpn)
    assertEquals(1, parsed.size)
    assertEquals(VpnProtocol.OPENVPN, parsed.first().protocolEnum())
    assertEquals(TunnelEngineType.OPENVPN, parsed.first().protocolEnum().engineType)
    assertEquals("219.100.37.242", parsed.first().serverAddress)
    assertEquals(443, parsed.first().serverPort)

    val node = VpnGateNode(
      hostName = "vpn-jp",
      ip = "219.100.37.242",
      score = 1000L,
      pingMs = 35,
      speedBps = 200_000_000L,
      countryLong = "Japan",
      countryShort = "JP",
      numVpnSessions = 12,
      uptimeMs = 10000L,
      totalUsers = 500L,
      operatorName = "Tsukuba",
      message = "",
      ovpnConfigText = ovpn,
      remotePort = 443,
      remoteProto = "tcp",
      probedLatencyMs = 45
    )
    val profile = UniversalConfigParser.fromVpnGateNode(node)
    assertEquals("vpngate_219.100.37.242_443", profile.id)
    assertEquals(SourceEcosystem.SOFTETHER_VPNGATE, profile.ecosystemEnum())
    assertEquals(45, profile.latencyMs)
  }

  @Test
  fun `apply amnezia obfuscation adds junk params to plain wireguard`() {
    val plainWg = """
      [Interface]
      PrivateKey = AAA=
      Address = 10.0.0.2/32

      [Peer]
      PublicKey = BBB=
      Endpoint = 1.1.1.1:2408
    """.trimIndent()
    val obfs = AmneziaCodec.applyAmneziaObfuscation(plainWg)
    assertTrue(obfs.contains("Jc = 5"))
    assertTrue(obfs.contains("Jmin = 50"))
    assertTrue(obfs.contains("H4 = 4"))

    val replaced = AmneziaCodec.replaceEndpoint(obfs, "188.114.96.1:854")
    assertTrue(replaced.contains("Endpoint = 188.114.96.1:854"))

    val stripped = AmneziaCodec.stripAmneziaObfuscation(replaced)
    assertTrue(!stripped.contains("Jc ="))
    assertTrue(!stripped.contains("H4 ="))
    assertTrue(stripped.contains("PrivateKey = AAA="))
    assertTrue(stripped.contains("Endpoint = 188.114.96.1:854"))
  }

  @Test
  fun `singbox builder emits httpupgrade transport ipv6 blackhole tun and prefer_ipv4 dns`() {
    val vlessUri = "vless://b831381d-6324-4d53-ad4f-8cda98b30811@cdn.example.com:443?type=httpupgrade&security=tls&host=edge.example.com&path=/upgrade&sni=edge.example.com#HttpUpgradeTest"
    val parsed = UniversalConfigParser.parseBatch(vlessUri)
    assertEquals(1, parsed.size)
    val outboundJson = parsed.first().singBoxOutboundJson!!
    assertTrue(outboundJson.contains("\"type\": \"httpupgrade\""))
    assertTrue(outboundJson.contains("\"host\": \"edge.example.com\""))
    assertTrue(outboundJson.contains("\"path\": \"/upgrade\""))

    val fullConfig = SingBoxConfigBuilder.buildFullSingBoxConfig(outboundJson, UserSettings())
    assertTrue(fullConfig.contains("\"strategy\": \"prefer_ipv4\""))
    assertTrue(fullConfig.contains("\"independent_cache\": true"))
    assertTrue(fullConfig.contains("fdfe:dcba:9876::1/126"))
  }

  @Test
  fun `parse multiline clash yaml proxies including reality and ws opts`() {
    val clashYaml = """
      proxies:
        - name: DE-Reality
          type: vless
          server: 198.51.100.10
          port: 443
          uuid: 11111111-2222-3333-4444-555555555555
          tls: true
          flow: xtls-rprx-vision
          servername: www.microsoft.com
          client-fingerprint: chrome
          public-key: pubkey123
          short-id: ab12
        - name: NL-Hy2
          type: hy2
          server: 203.0.113.5
          port: 8443
          password: secret-pass
          sni: edge.nl.example
      proxy-groups:
        - name: Proxy
    """.trimIndent()

    val parsed = UniversalConfigParser.parseBatch(clashYaml)
    assertEquals(2, parsed.size)
    val vless = parsed[0]
    assertEquals("DE-Reality", vless.name)
    assertEquals(VpnProtocol.VLESS, vless.protocolEnum())
    assertTrue(vless.singBoxOutboundJson!!.contains("\"public_key\": \"pubkey123\""))
    assertTrue(vless.singBoxOutboundJson.contains("\"short_id\": \"ab12\""))

    val hy2 = parsed[1]
    assertEquals("NL-Hy2", hy2.name)
    assertEquals(VpnProtocol.HYSTERIA2, hy2.protocolEnum())
    assertEquals(8443, hy2.serverPort)
  }

  @Test
  fun `parse subscription deep links for sub ssconf hiddify and sing-box`() {
    val subTarget = "https://panel.example.com/sub/token123"
    val subB64 = Base64.encodeToString(subTarget.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    val subLink = SubscriptionLinkParser.parseSubscriptionLink("sub://$subB64#MyPanel")
    assertNotNull(subLink)
    assertEquals(subTarget, subLink!!.normalizedUrl)
    assertEquals("MyPanel", subLink.suggestedName)

    val ssconf = SubscriptionLinkParser.parseSubscriptionLink("ssconf://edge.example.com/outline.json#OutlineSS")
    assertNotNull(ssconf)
    assertEquals("https://edge.example.com/outline.json", ssconf!!.normalizedUrl)
    assertEquals("OutlineSS", ssconf.suggestedName)

    val hiddify = SubscriptionLinkParser.parseSubscriptionLink("hiddify://import/https%3A%2F%2Fsub.example.com%2Fhiddify#HiddifyMain")
    assertNotNull(hiddify)
    assertEquals("https://sub.example.com/hiddify", hiddify!!.normalizedUrl)

    val singBox = SubscriptionLinkParser.parseSubscriptionLink("sing-box://import-remote-profile?url=https%3A%2F%2Fsb.example.com%2Fcfg.json&name=SB%20Node")
    assertNotNull(singBox)
    assertEquals("https://sb.example.com/cfg.json", singBox!!.normalizedUrl)
    assertEquals("SB Node", singBox.suggestedName)
  }

  @Test
  fun `decode base64 shadowsocks server list with metadata header comments`() {
    val ss1 = UniversalConfigParser.buildAdityaShadowsocksUri(
      domain = "ss1.example.com",
      port = 443,
      password = "p1",
      label = "SS-Edge-1"
    )
    val ss2 = "ss://YWVzLTI1Ni1nY206cGFzc3dvcmQ=@203.0.113.20:8388#SS-Direct-2"
    val b64Payload = SubscriptionLinkParser.encodeServerListToBase64(listOf(ss1, ss2))
    val titleB64 = Base64.encodeToString("AzadSub".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    val fullSubBody = """
      #profile-title: base64:$titleB64
      #profile-web-page-url: https://example.com
      #subscription-userinfo: upload=1024; download=2048; total=1048576; expire=1900000000
      $b64Payload
    """.trimIndent()

    val decoded = SubscriptionLinkParser.decodeSubscriptionPayload(fullSubBody)
    assertEquals("AzadSub", decoded.profileTitle)
    assertEquals(1024L, decoded.uploadBytes)
    assertEquals(2048L, decoded.downloadBytes)
    assertEquals(1048576L, decoded.totalBytes)
    assertEquals(1900000000L, decoded.expireEpochSec)
    assertTrue(decoded.wasBase64Decoded)

    val profiles = UniversalConfigParser.parseBatch(fullSubBody)
    assertEquals(2, profiles.size)
    assertEquals(VpnProtocol.SHADOWSOCKS, profiles[0].protocolEnum())
    assertEquals("ss1.example.com", profiles[0].serverAddress)
    assertEquals("203.0.113.20", profiles[1].serverAddress)
    assertEquals(8388, profiles[1].serverPort)
  }

  @Test
  fun `decode base64 sing-box json and sip008 shadowsocks json server lists`() {
    val singBoxJson = """
      {
        "outbounds": [
          {
            "type": "vless",
            "tag": "SB-DE",
            "server": "198.51.100.77",
            "server_port": 443,
            "uuid": "11111111-2222-3333-4444-555555555555",
            "tls": { "enabled": true, "server_name": "cdn.example.net" }
          },
          {
            "type": "shadowsocks",
            "tag": "SB-SS",
            "server": "198.51.100.88",
            "server_port": 8443,
            "method": "2022-blake3-aes-128-gcm",
            "password": "key"
          }
        ]
      }
    """.trimIndent()
    val b64SingBox = Base64.encodeToString(singBoxJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    val sbProfiles = UniversalConfigParser.parseBatch(b64SingBox)
    assertEquals(2, sbProfiles.size)
    assertEquals(VpnProtocol.VLESS, sbProfiles[0].protocolEnum())
    assertEquals("198.51.100.77", sbProfiles[0].serverAddress)
    assertEquals(VpnProtocol.SHADOWSOCKS, sbProfiles[1].protocolEnum())
    assertEquals("198.51.100.88", sbProfiles[1].serverAddress)

    val sip008Json = """
      {
        "version": 1,
        "servers": [
          {
            "id": "outline-1",
            "remarks": "Outline NL",
            "server": "192.0.2.50",
            "server_port": 9000,
            "password": "secret",
            "method": "chacha20-ietf-poly1305",
            "plugin": "v2ray-plugin",
            "plugin_opts": "mode=websocket;tls;host=nl.example.com"
          }
        ]
      }
    """.trimIndent()
    val b64Sip008 = Base64.encodeToString(sip008Json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    val ssProfiles = UniversalConfigParser.parseBatch(b64Sip008)
    assertEquals(1, ssProfiles.size)
    assertEquals("Outline NL", ssProfiles[0].name)
    assertEquals(VpnProtocol.SHADOWSOCKS, ssProfiles[0].protocolEnum())
    assertEquals("192.0.2.50", ssProfiles[0].serverAddress)
    assertEquals(9000, ssProfiles[0].serverPort)
    assertTrue(ssProfiles[0].singBoxOutboundJson!!.contains("v2ray-plugin"))
  }

  @Test
  fun `benchmarkServer measures loopback tcp latency and respects socks proxy config`() {
    val tester = NetworkSpeedAndReachabilityTester()
    val socksClient = tester.buildTunnelHttpClient(socksProxyPort = 10808)
    assertEquals(Proxy.Type.SOCKS, socksClient.proxy?.type())
    val socksAddr = socksClient.proxy?.address() as InetSocketAddress
    assertEquals(10808, socksAddr.port)

    val directTunClient = tester.buildTunnelHttpClient(socksProxyPort = null)
    assertNull(directTunClient.proxy)

    val serverSocket = ServerSocket(0)
    val port = serverSocket.localPort
    val acceptThread = thread(isDaemon = true) {
      repeat(3) {
        runCatching { serverSocket.accept().close() }
      }
    }

    val reachableProfile = VpnProfileEntity(
      id = "local_tcp_test",
      name = "Loopback Benchmark",
      protocol = VpnProtocol.VLESS.name,
      sourceEcosystem = SourceEcosystem.CUSTOM.name,
      serverAddress = "127.0.0.1",
      serverPort = port,
      countryCode = "UN",
      rawUriOrConfig = "vless://test"
    )
    val bench = runBlocking { tester.benchmarkServer(reachableProfile) }
    assertTrue(bench.reachable)
    assertNotNull(bench.tcpLatencyMs)
    assertTrue(bench.tcpLatencyMs!! >= 1)

    serverSocket.close()
    acceptThread.join(1000L)

    val unreachableBench = runBlocking { tester.benchmarkServer(reachableProfile) }
    assertFalse(unreachableBench.reachable)
    assertNull(unreachableBench.tcpLatencyMs)
  }

  @Test
  fun `advanced routing config generates bypass lan, ad block, country direct rules, custom rules, and split dns`() {
    val uri = "vless://b831381d-6324-4d53-ad4f-8cda98b30811@1.2.3.4:443?security=tls&sni=cdn.example.com#RoutingTest"
    val outboundJson = UniversalConfigParser.parseBatch(uri).first().singBoxOutboundJson!!
    val advConfig = AdvancedRoutingConfig(
      defaultAction = RoutingRuleAction.PROXY,
      bypassLan = true,
      blockAdsAndTrackers = true,
      countryActions = mapOf("IR" to RoutingRuleAction.DIRECT, "CN" to RoutingRuleAction.PROXY),
      customRules = listOf(
        CustomRoutingRule("r1", ".custom-direct.ir", RoutingRuleMatchType.DOMAIN_SUFFIX, RoutingRuleAction.DIRECT),
        CustomRoutingRule("r2", "bankkeyword", RoutingRuleMatchType.DOMAIN_KEYWORD, RoutingRuleAction.PROXY),
        CustomRoutingRule("r3", "203.0.113.99", RoutingRuleMatchType.IP_CIDR, RoutingRuleAction.BLOCK)
      )
    )
    val fullConfig = SingBoxConfigBuilder.buildFullSingBoxConfig(
      outboundJson = outboundJson,
      settings = UserSettings(advancedRouting = advConfig)
    )

    assertTrue(fullConfig.contains("\"ip_is_private\": true"))
    assertTrue(fullConfig.contains(".doubleclick.net"))
    assertTrue(fullConfig.contains("\"action\": \"reject\""))
    assertTrue(fullConfig.contains(".custom-direct.ir"))
    assertTrue(fullConfig.contains("\"domain_keyword\""))
    assertTrue(fullConfig.contains("bankkeyword"))
    assertTrue(fullConfig.contains("203.0.113.99/32"))
    assertTrue(fullConfig.contains(".shaparak.ir"))
    assertTrue(fullConfig.contains("\"server\": \"local-dns\""))
    assertTrue(fullConfig.contains("\"server\": \"remote-dns\""))
    assertTrue(fullConfig.contains("\"final\": \"proxy\""))
  }

  @Test
  fun `amnezia lan bypass rewrites AllowedIPs 0_0_0_0_0 while preserving ipv6`() {
    val conf = """
      [Interface]
      PrivateKey = AAA=
      [Peer]
      PublicKey = BBB=
      Endpoint = 1.1.1.1:2408
      AllowedIPs = 0.0.0.0/0, ::/0
    """.trimIndent()
    val updated = AmneziaCodec.applyLanBypassAllowedIps(conf, bypassLan = true)
    assertFalse(updated.contains("0.0.0.0/0"))
    assertTrue(updated.contains("0.0.0.0/5"))
    assertTrue(updated.contains("::/0"))

    val unchanged = AmneziaCodec.applyLanBypassAllowedIps(conf, bypassLan = false)
    assertEquals(conf, unchanged)
  }

  @Test
  fun `upstream proxy bot deduplicates candidates, balances protocols, and resolves github repo urls`() {
    val profiles = listOf(
      VpnProfileEntity(id = "1", name = "A", protocol = VpnProtocol.VLESS.name, sourceEcosystem = SourceEcosystem.HIDDIFY.name, serverAddress = "1.1.1.1", serverPort = 443, countryCode = "DE", rawUriOrConfig = "raw1"),
      VpnProfileEntity(id = "2", name = "A-dup", protocol = VpnProtocol.VLESS.name, sourceEcosystem = SourceEcosystem.MAHSANG.name, serverAddress = "1.1.1.1", serverPort = 443, countryCode = "DE", rawUriOrConfig = "raw2"),
      VpnProfileEntity(id = "3", name = "B", protocol = VpnProtocol.TROJAN.name, sourceEcosystem = SourceEcosystem.HIDDIFY.name, serverAddress = "2.2.2.2", serverPort = 443, countryCode = "NL", rawUriOrConfig = "raw3"),
      VpnProfileEntity(id = "4", name = "C", protocol = VpnProtocol.SHADOWSOCKS.name, sourceEcosystem = SourceEcosystem.ADITYA_SS.name, serverAddress = "3.3.3.3", serverPort = 8388, countryCode = "US", rawUriOrConfig = "raw4")
    )
    val deduped = UpstreamProxyBotAndMonitor.deduplicateCandidates(profiles)
    assertEquals(3, deduped.size)

    val balanced = UpstreamProxyBotAndMonitor.selectBalancedCandidatePool(deduped, limit = 2)
    assertEquals(2, balanced.size)
    assertEquals(VpnProtocol.VLESS.name, balanced[0].protocol)
    assertEquals(VpnProtocol.TROJAN.name, balanced[1].protocol)

    val rawUrls = UpstreamProxyBotAndMonitor.resolveCandidateRawUrls("https://github.com/mahdibland/V2RayAggregator")
    assertTrue(rawUrls.any { it.contains("raw.githubusercontent.com/mahdibland/V2RayAggregator/main/sub/sub_merge.txt") })
    assertTrue(rawUrls.any { it.contains("raw.githubusercontent.com/mahdibland/V2RayAggregator/master/sub/sub_merge.txt") })
  }

  @Test
  fun `bot source catalog refresh preserves enabled settings and custom sources`() {
    val oldDefault = UserSettings.DEFAULT_BOT_SOURCES.first()
    val custom = BotRepoSource(
      id = "bot_custom_test",
      name = "My feed",
      repoSlug = "example/feed",
      rawUrl = "https://example.com/feed",
      isCustom = true
    )
    val merged = UserSettings.mergeBotSources(
      listOf(
        oldDefault.copy(rawUrl = "https://example.com/retired-feed", enabled = false),
        BotRepoSource(
          id = "bot_barryfar_vless",
          name = "Retired source",
          repoSlug = "barry-far/V2ray-Configs",
          rawUrl = "https://example.com/retired-source"
        ),
        custom
      )
    )

    assertEquals(oldDefault.rawUrl, merged.first().rawUrl)
    assertFalse(merged.first().enabled)
    assertTrue(merged.any { it.id == custom.id && it.rawUrl == custom.rawUrl })
    assertFalse(merged.any { it.id == "bot_barryfar_vless" })
    assertEquals(UserSettings.DEFAULT_BOT_SOURCES.size + 1, merged.size)
  }
}
