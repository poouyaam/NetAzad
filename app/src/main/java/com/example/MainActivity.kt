package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.AzadViewModel
import com.example.ui.copyForLanguage
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.QuickVpnScreen
import com.example.ui.screens.ServersScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.screens.VpnGateScreen
import com.example.ui.theme.AzadNetTheme
import kotlinx.serialization.Serializable

@Serializable data object RouteHome
@Serializable data object RouteQuickVpn
@Serializable data object RouteServers
@Serializable data object RouteVpnGate
@Serializable data object RouteTools

private data class NavTab(
    val route: Any,
    val routeClassName: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AzadNetRoot()
        }
    }
}

@Composable
fun AzadNetRoot(viewModel: AzadViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val selectedProfile by viewModel.selectedProfile.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val egressIpInfo by viewModel.egressIpInfo.collectAsStateWithLifecycle()
    val vpnGateNodes by viewModel.vpnGateNodes.collectAsStateWithLifecycle()
    val isLoadingVpnGate by viewModel.isLoadingVpnGate.collectAsStateWithLifecycle()
    val diagnosticResult by viewModel.diagnosticResult.collectAsStateWithLifecycle()
    val isRunningDiagnostic by viewModel.isRunningDiagnostic.collectAsStateWithLifecycle()
    val warpScanResults by viewModel.warpScanResults.collectAsStateWithLifecycle()
    val isScanningWarp by viewModel.isScanningWarp.collectAsStateWithLifecycle()
    val logs by viewModel.engineLogs.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val copy = remember(settings.language) { copyForLanguage(settings.language) }
    val layoutDirection = if (copy.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val pendingActionAfterPerm = remember {
        androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null)
    }

    // Request VPN permission before starting VpnService
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val action = pendingActionAfterPerm.value
        pendingActionAfterPerm.value = null
        if (res.resultCode == Activity.RESULT_OK) {
            action?.invoke()
        }
    }

    // Request POST_NOTIFICATIONS on Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            val action = pendingActionAfterPerm.value
            pendingActionAfterPerm.value = null
            action?.invoke()
        }
    }

    val runWithVpnPermission: (() -> Unit) -> Unit = { onReady ->
        val needsNotifPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsNotifPerm) {
            pendingActionAfterPerm.value = onReady
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                pendingActionAfterPerm.value = onReady
                vpnPermissionLauncher.launch(prepareIntent)
            } else {
                onReady()
            }
        }
    }

    val initiateConnectOrDisconnect: () -> Unit = {
        val current = connectionState
        if (current is com.example.data.model.VpnConnectionState.Connected ||
            current is com.example.data.model.VpnConnectionState.Connecting
        ) {
            viewModel.toggleConnection()
        } else {
            runWithVpnPermission { viewModel.toggleConnection() }
        }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRouteName = navBackStackEntry?.destination?.route.orEmpty()

    val tabs = remember(copy) {
        listOf(
            NavTab(RouteHome, RouteHome::class.qualifiedName.orEmpty(), copy.navConnect, Icons.Filled.Shield, Icons.Outlined.Shield, "nav_connect"),
            NavTab(RouteQuickVpn, RouteQuickVpn::class.qualifiedName.orEmpty(), copy.navQuickVpn, Icons.Filled.Bolt, Icons.Outlined.Bolt, "nav_quick_vpn"),
            NavTab(RouteServers, RouteServers::class.qualifiedName.orEmpty(), copy.navServers, Icons.Filled.Dns, Icons.Outlined.Dns, "nav_servers"),
            NavTab(RouteVpnGate, RouteVpnGate::class.qualifiedName.orEmpty(), copy.navVpnGate, Icons.Filled.Public, Icons.Outlined.Public, "nav_vpngate"),
            NavTab(RouteTools, RouteTools::class.qualifiedName.orEmpty(), copy.navTools, Icons.Filled.Build, Icons.Outlined.Build, "nav_tools")
        )
    }

    val navigateToTab: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    AzadNetTheme(darkTheme = settings.darkTheme) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar {
                                tabs.forEach { tab ->
                                    val selected = currentRouteName.contains(tab.routeClassName)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToTab(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            NavigationRail {
                                tabs.forEach { tab ->
                                    val selected = currentRouteName.contains(tab.routeClassName)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateToTab(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            NavHost(
                                navController = navController,
                                startDestination = RouteHome
                            ) {
                                composable<RouteHome> {
                                    HomeScreen(
                                        copy = copy,
                                        settings = settings,
                                        profiles = profiles,
                                        selectedProfile = selectedProfile,
                                        connectionState = connectionState,
                                        egressIpInfo = egressIpInfo,
                                        isBusy = isBusy,
                                        onToggleConnect = initiateConnectOrDisconnect,
                                        onConnectWithSelectedMethod = initiateConnectOrDisconnect,
                                        onSelectConnectionMethod = { method ->
                                            val active = connectionState is com.example.data.model.VpnConnectionState.Connected ||
                                                connectionState is com.example.data.model.VpnConnectionState.Connecting
                                            if (active) {
                                                runWithVpnPermission { viewModel.setConnectionMethod(method, reconnectIfActive = true) }
                                            } else {
                                                viewModel.setConnectionMethod(method, reconnectIfActive = false)
                                            }
                                        },
                                        onSelectTunnel = { profileId ->
                                            val active = connectionState is com.example.data.model.VpnConnectionState.Connected ||
                                                connectionState is com.example.data.model.VpnConnectionState.Connecting
                                            if (active) {
                                                runWithVpnPermission { viewModel.selectProfileFromDropdown(profileId) }
                                            } else {
                                                viewModel.selectProfileFromDropdown(profileId)
                                            }
                                        },
                                        onQuickConnectWarp = {
                                            runWithVpnPermission {
                                                viewModel.setConnectionMethod(com.example.data.model.ConnectionMethod.AMNEZIA_WG_OBFS, reconnectIfActive = false)
                                                viewModel.connectWithMethod(com.example.data.model.ConnectionMethod.AMNEZIA_WG_OBFS)
                                            }
                                        },
                                        onQuickConnectVpnGate = {
                                            runWithVpnPermission {
                                                viewModel.setConnectionMethod(com.example.data.model.ConnectionMethod.SOFTETHER_OPENVPN, reconnectIfActive = false)
                                                viewModel.connectWithMethod(com.example.data.model.ConnectionMethod.SOFTETHER_OPENVPN)
                                            }
                                        },
                                        onOpenServers = { navigateToTab(RouteServers) },
                                        onOpenVpnGate = { navigateToTab(RouteVpnGate) },
                                        onRegisterWarp = { viewModel.registerFreeWarpProfile(enableAwgObfuscation = true) },
                                        onCheckEgressIp = { viewModel.checkEgressIp() },
                                        onToggleTlsFragment = { viewModel.setTlsFragment(it) },
                                        onToggleMux = { viewModel.setMuxEnabled(it) },
                                        onSelectDoh = { viewModel.setDohServer(it) },
                                        onToggleLanguage = {
                                            viewModel.setLanguage(if (settings.language == "fa") "en" else "fa")
                                        }
                                    )
                                }
                                composable<RouteQuickVpn> {
                                    QuickVpnScreen(
                                        copy = copy,
                                        settings = settings,
                                        selectedProfile = selectedProfile,
                                        connectionState = connectionState,
                                        egressIpInfo = egressIpInfo,
                                        onSelectPreset = { preset ->
                                            val active = connectionState is com.example.data.model.VpnConnectionState.Connected ||
                                                connectionState is com.example.data.model.VpnConnectionState.Connecting
                                            if (active) {
                                                runWithVpnPermission { viewModel.setQuickVpnPreset(preset, reconnectIfActive = true) }
                                            } else {
                                                viewModel.setQuickVpnPreset(preset, reconnectIfActive = false)
                                            }
                                        },
                                        onSelectCountry = { country ->
                                            val active = connectionState is com.example.data.model.VpnConnectionState.Connected ||
                                                connectionState is com.example.data.model.VpnConnectionState.Connecting
                                            if (active) {
                                                runWithVpnPermission { viewModel.setQuickVpnCountry(country, reconnectIfActive = true) }
                                            } else {
                                                viewModel.setQuickVpnCountry(country, reconnectIfActive = false)
                                            }
                                        },
                                        onToggleQuickConnect = {
                                            val active = connectionState is com.example.data.model.VpnConnectionState.Connected ||
                                                connectionState is com.example.data.model.VpnConnectionState.Connecting
                                            if (active) {
                                                viewModel.toggleQuickVpnConnection()
                                            } else {
                                                runWithVpnPermission { viewModel.toggleQuickVpnConnection() }
                                            }
                                        },
                                        onRefreshIp = { viewModel.checkEgressIp(silent = true) }
                                    )
                                }
                                composable<RouteServers> {
                                    ServersScreen(
                                        copy = copy,
                                        isRtl = copy.isRtl,
                                        profiles = profiles,
                                        subscriptions = subscriptions,
                                        selectedProfileId = selectedProfile?.id,
                                        isBusy = isBusy,
                                        onSelectProfile = { viewModel.selectProfile(it) },
                                        onImportRaw = { text, eco -> viewModel.importRawConfig(text, eco) },
                                        onAddSubscription = { name, url, eco ->
                                            viewModel.addAndFetchSubscription(name, url, eco)
                                        },
                                        onRefreshSubscription = { viewModel.refreshSubscription(it) },
                                        onDeleteSubscription = { viewModel.deleteSubscription(it) },
                                        onTestAllLatency = { viewModel.testAllProfilesLatency() },
                                        onTestSingleLatency = { viewModel.testSingleProfileLatency(it) },
                                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                                        onDeleteProfile = { viewModel.deleteProfile(it) },
                                        onRegisterWarp = { viewModel.registerFreeWarpProfile(enableAwgObfuscation = true) }
                                    )
                                }
                                composable<RouteVpnGate> {
                                    VpnGateScreen(
                                        copy = copy,
                                        nodes = vpnGateNodes,
                                        isLoading = isLoadingVpnGate,
                                        connectionState = connectionState,
                                        onRefresh = { viewModel.loadVpnGateRelays() },
                                        onConnectNode = { node ->
                                            runWithVpnPermission { viewModel.connectVpnGateNode(node) }
                                        },
                                        onDisconnect = { viewModel.disconnect() },
                                        onProbeNode = { viewModel.probeVpnGateNode(it) }
                                    )
                                }
                                composable<RouteTools> {
                                    ToolsScreen(
                                        copy = copy,
                                        isRtl = copy.isRtl,
                                        settings = settings,
                                        diagnosticResult = diagnosticResult,
                                        isRunningDiagnostic = isRunningDiagnostic,
                                        warpScanResults = warpScanResults,
                                        isScanningWarp = isScanningWarp,
                                        logs = logs,
                                        onRunDiagnostics = { host, port -> viewModel.runDiagnostics(host, port) },
                                        onScanWarp = { viewModel.scanWarpCleanEndpoints() },
                                        onApplyWarpEndpoint = { viewModel.applyWarpEndpoint(it) },
                                        onSelectRoutingMode = { viewModel.setRoutingMode(it) },
                                        onSelectMtu = { viewModel.setMtu(it) },
                                        onToggleDarkTheme = { viewModel.setDarkTheme(it) },
                                        onToggleLanguage = {
                                            viewModel.setLanguage(if (settings.language == "fa") "en" else "fa")
                                        },
                                        onClearLogs = { viewModel.clearLogs() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
