package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import com.example.data.local.UserSettings
import com.example.data.model.ConnectionOrigin
import com.example.data.model.QuickVpnPreset
import com.example.data.model.TunnelEngineType
import com.example.data.model.VpnConnectionState
import com.example.ui.copyForLanguage
import com.example.ui.screens.QuickVpnScreen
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
}
