package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.data.local.UserSettings
import com.example.data.model.ConnectionOrigin
import com.example.data.model.ConnectionVerificationReport
import com.example.data.model.QuickVpnPreset
import com.example.data.model.SpeedTestResult
import com.example.data.model.TunnelEngineType
import com.example.data.model.VerificationCheckItem
import com.example.data.model.VerificationOverallStatus
import com.example.data.model.VpnConnectionState
import com.example.ui.copyForLanguage
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.QuickVpnScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.AzadNetTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityLaunchTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun mainActivity_launchesAndNavigatesAllTabs() {
    composeTestRule.onNodeWithTag("connect_toggle_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("free_auto_connect_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_lazy_list")
      .performScrollToNode(hasTestTag("connection_method_dropdown"))
    composeTestRule.onNodeWithTag("connection_method_dropdown").assertIsDisplayed()

    composeTestRule.onNodeWithTag("home_lazy_list")
      .performScrollToNode(hasTestTag("tunnel_selector_dropdown"))
    composeTestRule.onNodeWithTag("tunnel_selector_dropdown").assertIsDisplayed()

    composeTestRule.onNodeWithTag("home_lazy_list")
      .performScrollToNode(hasTestTag("register_warp_button"))
    composeTestRule.onNodeWithTag("register_warp_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_quick_vpn").performClick()
    composeTestRule.onNodeWithTag("preset_sadaf").assertIsDisplayed()
    composeTestRule.onNodeWithTag("preset_toksa").assertIsDisplayed().performClick()
    composeTestRule.waitUntil(timeoutMillis = 3_000L) {
      runCatching {
        composeTestRule.onNodeWithTag("quick_country_dropdown").assertExists()
        true
      }.getOrDefault(false)
    }
    composeTestRule.onNodeWithTag("quick_vpn_list")
      .performScrollToNode(hasTestTag("quick_country_dropdown"))
    composeTestRule.onNodeWithTag("quick_country_dropdown").assertIsDisplayed()

    composeTestRule.onNodeWithTag("quick_vpn_list").performScrollToIndex(0)
    composeTestRule.onNodeWithTag("preset_verde").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("quick_vpn_list")
      .performScrollToNode(hasTestTag("quick_vpn_connect_button"))
    composeTestRule.onNodeWithTag("quick_vpn_connect_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_servers").performClick()
    composeTestRule.onNodeWithTag("add_config_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_vpngate").performClick()
    composeTestRule.onNodeWithTag("vpngate_refresh_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tools").performClick()
    composeTestRule.onNodeWithTag("diagnostic_run_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_connect").performClick()
    composeTestRule.onNodeWithTag("home_lazy_list").performScrollToIndex(0)
    composeTestRule.onNodeWithTag("connect_toggle_button").assertIsDisplayed()
  }

  @Test
  fun quickVpnScreen_isolatesActiveOriginFromUnselectedPresets() {
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(
        androidx.compose.ui.platform.ComposeView(activity).apply {
          setContent {
            AzadNetTheme(darkTheme = true) {
              QuickVpnScreen(
                copy = copyForLanguage("en"),
                settings = UserSettings(quickVpnPreset = QuickVpnPreset.VERDE, language = "en"),
                selectedProfile = null,
                connectionState = VpnConnectionState.Connected(
                  profileId = "sadaf_1",
                  profileName = "Sadaf Tunnel",
                  protocolLabel = "AmneziaWG",
                  engineType = TunnelEngineType.AMNEZIA_WG,
                  startedAtMs = System.currentTimeMillis(),
                  origin = ConnectionOrigin.SADAF
                ),
                egressIpInfo = null,
                onSelectPreset = {},
                onSelectCountry = {},
                onToggleQuickConnect = {},
                onRefreshIp = {}
              )
            }
          }
        }
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("other_mode_active_banner").assertIsDisplayed()
    composeTestRule.onNodeWithText("PROTECT").assertIsDisplayed()
  }

  @Test
  fun quickVpnScreen_isolatesScopedErrorFromOtherPresets() {
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(
        androidx.compose.ui.platform.ComposeView(activity).apply {
          setContent {
            AzadNetTheme(darkTheme = true) {
              QuickVpnScreen(
                copy = copyForLanguage("en"),
                settings = UserSettings(quickVpnPreset = QuickVpnPreset.VERDE, language = "en"),
                selectedProfile = null,
                connectionState = VpnConnectionState.Error(
                  message = "Sadaf specific error",
                  origin = ConnectionOrigin.SADAF
                ),
                egressIpInfo = null,
                onSelectPreset = {},
                onSelectCountry = {},
                onToggleQuickConnect = {},
                onRefreshIp = {}
              )
            }
          }
        }
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Sadaf specific error").assertDoesNotExist()
    composeTestRule.onNodeWithText("PROTECT").assertIsDisplayed()
  }

  @Test
  fun homeScreen_displaysPostConnectionVerificationChecklistWhenConnected() {
    val report = ConnectionVerificationReport(
      status = VerificationOverallStatus.VERIFIED_UNFILTERED,
      tunnelLatencyMs = 42L,
      downloadMbps = 18.5,
      egressIp = "1.2.3.4",
      egressCountry = "Germany",
      summaryMessage = "Connected! Unfiltered global internet & clean DNS verified.",
      checks = listOf(
        VerificationCheckItem("tunnel_http", "Tunnel Traffic", "عبور ترافیک تونل", true, 35L, "HTTP 204"),
        VerificationCheckItem("clean_dns", "Clean DNS (No Sinkhole)", "DNS سالم بدون سانسور", true, 40L, "DoH Clean")
      )
    )
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(
        androidx.compose.ui.platform.ComposeView(activity).apply {
          setContent {
            AzadNetTheme(darkTheme = true) {
              HomeScreen(
                copy = copyForLanguage("en"),
                settings = UserSettings(language = "en"),
                profiles = emptyList(),
                selectedProfile = null,
                connectionState = VpnConnectionState.Connected(
                  profileId = "p1",
                  profileName = "DE Node",
                  protocolLabel = "VLESS",
                  engineType = TunnelEngineType.SING_BOX,
                  startedAtMs = System.currentTimeMillis()
                ),
                egressIpInfo = null,
                isBusy = false,
                onToggleConnect = {},
                onConnectWithSelectedMethod = {},
                onSelectConnectionMethod = {},
                onSelectTunnel = {},
                onQuickConnectWarp = {},
                onQuickConnectVpnGate = {},
                onOpenServers = {},
                onOpenVpnGate = {},
                onRegisterWarp = {},
                onCheckEgressIp = {},
                onToggleTlsFragment = {},
                onToggleMux = {},
                onSelectDoh = {},
                onToggleLanguage = {},
                verificationReport = report,
                isVerifyingConnection = false,
                onVerifyConnection = {}
              )
            }
          }
        }
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("home_lazy_list")
      .performScrollToNode(hasTestTag("post_connection_verifier_card"))
    composeTestRule.onNodeWithTag("post_connection_verifier_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("verify_connection_button").assertIsDisplayed()
    composeTestRule.onNodeWithText("42 ms").assertIsDisplayed()
    composeTestRule.onNodeWithText("18.5 Mbps").assertIsDisplayed()
    composeTestRule.onNodeWithText("1.2.3.4 (Germany)").assertIsDisplayed()
    composeTestRule.onNodeWithTag("verification_check_tunnel_http").assertIsDisplayed()
    composeTestRule.onNodeWithTag("verification_check_clean_dns").assertIsDisplayed()
  }

  @Test
  fun quickVpnScreen_hidesVerifierCardWhenDifferentPresetOwnsTunnel() {
    val report = ConnectionVerificationReport(
      status = VerificationOverallStatus.VERIFIED_UNFILTERED,
      tunnelLatencyMs = 55L,
      summaryMessage = "Verified"
    )
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(
        androidx.compose.ui.platform.ComposeView(activity).apply {
          setContent {
            AzadNetTheme(darkTheme = true) {
              QuickVpnScreen(
                copy = copyForLanguage("en"),
                settings = UserSettings(quickVpnPreset = QuickVpnPreset.VERDE, language = "en"),
                selectedProfile = null,
                connectionState = VpnConnectionState.Connected(
                  profileId = "sadaf_1",
                  profileName = "Sadaf Tunnel",
                  protocolLabel = "AmneziaWG",
                  engineType = TunnelEngineType.AMNEZIA_WG,
                  startedAtMs = System.currentTimeMillis(),
                  origin = ConnectionOrigin.SADAF
                ),
                egressIpInfo = null,
                onSelectPreset = {},
                onSelectCountry = {},
                onToggleQuickConnect = {},
                onRefreshIp = {},
                verificationReport = report
              )
            }
          }
        }
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("post_connection_verifier_card").assertDoesNotExist()
  }

  @Test
  fun toolsScreen_displaysSpeedTestCardAndMetrics() {
    composeTestRule.activityRule.scenario.onActivity { activity ->
      activity.setContentView(
        androidx.compose.ui.platform.ComposeView(activity).apply {
          setContent {
            AzadNetTheme(darkTheme = true) {
              ToolsScreen(
                copy = copyForLanguage("en"),
                isRtl = false,
                settings = UserSettings(language = "en"),
                diagnosticResult = null,
                isRunningDiagnostic = false,
                warpScanResults = emptyList(),
                isScanningWarp = false,
                logs = emptyList(),
                onRunDiagnostics = { _, _ -> },
                onScanWarp = {},
                onApplyWarpEndpoint = {},
                onSelectRoutingMode = {},
                onSelectMtu = {},
                onToggleDarkTheme = {},
                onToggleLanguage = {},
                onClearLogs = {},
                speedTestResult = SpeedTestResult(
                  latencyMs = 38L,
                  downloadMbps = 24.75,
                  downloadKbps = 3093.0,
                  bytesDownloaded = 393_216L,
                  durationMs = 125L,
                  endpointHost = "speed.cloudflare.com"
                ),
                isRunningSpeedTest = false,
                onRunSpeedTest = {}
              )
            }
          }
        }
      )
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_test_run_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("speed_test_result_card").assertIsDisplayed()
    composeTestRule.onNodeWithText("38 ms").assertIsDisplayed()
    composeTestRule.onNodeWithText("24.75 Mbps").assertIsDisplayed()
  }

  @Test
  fun mainActivity_opensAdvancedRoutingRulesScreenAndAddsCustomRule() {
    composeTestRule.onNodeWithTag("nav_tools").performClick()
    composeTestRule.onNodeWithTag("tools_lazy_list")
      .performScrollToNode(hasTestTag("open_routing_rules_button"))
    composeTestRule.onNodeWithTag("open_routing_rules_button").performClick()

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("routing_bypass_lan_switch").assertIsDisplayed()
    composeTestRule.onNodeWithTag("routing_block_ads_switch").assertIsDisplayed()

    composeTestRule.onNodeWithTag("routing_rules_list")
      .performScrollToNode(hasTestTag("routing_country_IR_direct"))
    composeTestRule.onNodeWithTag("routing_country_IR_direct").assertIsDisplayed().performClick()

    composeTestRule.onNodeWithTag("routing_rules_list")
      .performScrollToNode(hasTestTag("routing_add_rule_button"))
    composeTestRule.onNodeWithTag("routing_add_rule_button").performClick()

    composeTestRule.onNodeWithTag("routing_rule_pattern_input").performTextInput(".shaparak.ir")
    composeTestRule.onNodeWithTag("routing_save_rule_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      runCatching {
        composeTestRule.onNodeWithText(".shaparak.ir").fetchSemanticsNode()
      }.isSuccess
    }
    composeTestRule.onNodeWithTag("routing_rules_list")
      .performScrollToNode(hasText(".shaparak.ir"))
    composeTestRule.onNodeWithText(".shaparak.ir").assertIsDisplayed()
    composeTestRule.onNodeWithTag("routing_back_button").performClick()
  }

  @Test
  fun mainActivity_opensServicesAndBotScreenAndAddsCustomRepo() {
    composeTestRule.onNodeWithTag("nav_tools").performClick()
    composeTestRule.onNodeWithTag("tools_lazy_list")
      .performScrollToNode(hasTestTag("open_services_bot_button"))
    composeTestRule.onNodeWithTag("open_services_bot_button").performClick()

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("control_all_services_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("run_proxy_bot_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("services_bot_list")
      .performScrollToNode(hasTestTag("add_bot_repo_button"))
    composeTestRule.onNodeWithTag("add_bot_repo_button").performClick()

    composeTestRule.onNodeWithTag("bot_repo_name_input").performTextInput("Custom Proxy Repo")
    composeTestRule.onNodeWithTag("bot_repo_url_input").performTextInput("https://github.com/test/proxy-list")
    composeTestRule.onNodeWithTag("bot_repo_save_button").performClick()

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("services_bot_list")
      .performScrollToNode(hasText("Custom Proxy Repo"))
    composeTestRule.onNodeWithText("Custom Proxy Repo").assertIsDisplayed()
    composeTestRule.onNodeWithText("test/proxy-list").assertIsDisplayed()
    composeTestRule.onNodeWithTag("services_bot_back_button").performClick()
  }
}
