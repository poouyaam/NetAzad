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
}
