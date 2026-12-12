package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.parser.AmneziaCodec
import com.example.core.parser.SingBoxConfigBuilder
import com.example.core.parser.UniversalConfigParser
import com.example.data.local.UserSettings
import com.example.data.model.SourceEcosystem
import com.example.data.model.TunnelEngineType
import com.example.data.model.VpnGateNode
import com.example.data.model.VpnProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("AzadNet", appName)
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
}
