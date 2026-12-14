package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.UserSettings
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConnectionMethod
import com.example.data.model.ConnectionVerificationReport
import com.example.data.model.EgressIpInfo
import com.example.data.model.SourceEcosystem
import com.example.data.model.VpnConnectionState
import com.example.data.model.VpnProtocol
import com.example.ui.AppCopy
import com.example.ui.components.ConnectionVerificationCard
import com.example.ui.copyForLanguage
import com.example.ui.theme.AzadAmber
import com.example.ui.theme.AzadCoral
import com.example.ui.theme.AzadCyan
import com.example.ui.theme.AzadEmerald
import com.example.ui.theme.AzadNetTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    copy: AppCopy,
    settings: UserSettings,
    profiles: List<VpnProfileEntity>,
    selectedProfile: VpnProfileEntity?,
    connectionState: VpnConnectionState,
    egressIpInfo: EgressIpInfo?,
    isBusy: Boolean,
    onToggleConnect: () -> Unit,
    onConnectWithSelectedMethod: () -> Unit,
    onSelectConnectionMethod: (ConnectionMethod) -> Unit,
    onSelectTunnel: (String) -> Unit,
    onQuickConnectWarp: () -> Unit,
    onQuickConnectVpnGate: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenVpnGate: () -> Unit,
    onRegisterWarp: () -> Unit,
    onCheckEgressIp: () -> Unit,
    onToggleTlsFragment: (Boolean) -> Unit,
    onToggleMux: (Boolean) -> Unit,
    onSelectDoh: (String) -> Unit,
    onToggleLanguage: () -> Unit,
    verificationReport: ConnectionVerificationReport? = null,
    isVerifyingConnection: Boolean = false,
    onVerifyConnection: () -> Unit = {},
    onOpenRoutingRules: () -> Unit = {},
    onOpenServicesBot: () -> Unit = {}
) {
    val isConnected = connectionState is VpnConnectionState.Connected
    val isConnecting = connectionState is VpnConnectionState.Connecting

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var connectingStartMs by remember { mutableLongStateOf(0L) }
    var methodMenuExpanded by remember { mutableStateOf(false) }
    var tunnelMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(isConnected, isConnecting) {
        if (isConnecting && connectingStartMs == 0L) {
            connectingStartMs = System.currentTimeMillis()
        } else if (!isConnecting) {
            connectingStartMs = 0L
        }
        while (isConnected || isConnecting) {
            nowMs = System.currentTimeMillis()
            delay(500L)
        }
    }

    val statusColor by animateColorAsState(
        targetValue = when (connectionState) {
            is VpnConnectionState.Connected -> AzadEmerald
            is VpnConnectionState.Connecting -> AzadAmber
            is VpnConnectionState.Error -> AzadCoral
            is VpnConnectionState.Disconnected -> AzadCyan
        },
        label = "status_color"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isConnected || isConnecting) 1.12f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .testTag("home_lazy_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Brand Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = "AzadNetplus Logo",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(8.dp).size(24.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "AzadNetplus",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Sing-Box • AmneziaWG • WARP • SoftEther",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AssistChip(
                        onClick = onToggleLanguage,
                        modifier = Modifier.testTag("language_toggle_button"),
                        label = {
                            Text(
                                text = if (settings.language == "fa") "FA / EN" else "EN / FA",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = copy.languageLabel,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }

            // Atmospheric Hero Connection Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_network_shield_hero_1796889013407),
                            contentDescription = stringResource(id = R.string.cd_hero_network),
                            contentScale = ContentScale.Crop,
                            alpha = 0.25f,
                            modifier = Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(28.dp))
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                                        )
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Status pill
                            Surface(
                                shape = CircleShape,
                                color = statusColor.copy(alpha = 0.16f),
                                modifier = Modifier.border(
                                    1.dp,
                                    statusColor.copy(alpha = 0.45f),
                                    CircleShape
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(statusColor)
                                    )
                                    val connectingElapsed = if (connectingStartMs > 0L) {
                                        ((nowMs - connectingStartMs) / 1000.0).let { String.format("%.1fs", it) }
                                    } else ""
                                    Text(
                                        text = when (connectionState) {
                                            is VpnConnectionState.Connected -> {
                                                val originBadge = if (connectionState.origin != com.example.data.model.ConnectionOrigin.HOME) {
                                                    " • ${connectionState.origin.titleEn}"
                                                } else ""
                                                "${copy.statusConnected} • ${connectionState.protocolLabel}$originBadge"
                                            }
                                            is VpnConnectionState.Connecting -> "${copy.statusConnecting} ($connectingElapsed)"
                                            is VpnConnectionState.Error -> "${copy.statusError}: ${connectionState.message}"
                                            is VpnConnectionState.Disconnected -> copy.statusDisconnected
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = statusColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (connectionState is VpnConnectionState.Connecting && connectionState.connectingPhase.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = connectionState.connectingPhase,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AzadAmber,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(Modifier.height(14.dp))

                            // Glowing Shield Connect Button
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(136.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(128.dp)
                                        .scale(pulseScale)
                                        .clip(CircleShape)
                                        .background(statusColor.copy(alpha = 0.14f))
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (isConnected) statusColor else MaterialTheme.colorScheme.surfaceVariant,
                                    shadowElevation = 12.dp,
                                    modifier = Modifier
                                        .size(106.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, statusColor, CircleShape)
                                        .clickable(onClick = onToggleConnect)
                                        .testTag("connect_toggle_button")
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (isConnecting) {
                                            CircularProgressIndicator(
                                                color = statusColor,
                                                strokeWidth = 3.dp,
                                                modifier = Modifier.size(38.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.PowerSettingsNew,
                                                contentDescription = stringResource(id = R.string.cd_connect_shield),
                                                tint = if (isConnected) Color(0xFF042419) else statusColor,
                                                modifier = Modifier.size(42.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (isConnected || isConnecting) copy.tapToDisconnect else copy.tapToConnect,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(Modifier.height(12.dp))

                            // 1-Tap Connect / Disconnect using chosen method
                            Button(
                                onClick = onConnectWithSelectedMethod,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isConnected || isConnecting) AzadCoral else AzadEmerald,
                                    contentColor = Color(0xFF031D15)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("free_auto_connect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isConnected || isConnecting) copy.tapToDisconnect else copy.freeAutoConnect,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }

            // Connection Method & Tunnel List Dropdown Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Dropdown 1: Connection Method & Mode Selector
                        val methodTitle = if (copy.isRtl) settings.connectionMethod.titleFa else settings.connectionMethod.titleEn
                        val methodDesc = if (copy.isRtl) settings.connectionMethod.descFa else settings.connectionMethod.descEn
                        ExposedDropdownMenuBox(
                            expanded = methodMenuExpanded,
                            onExpandedChange = { methodMenuExpanded = !methodMenuExpanded },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = methodTitle,
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text(copy.connectionMethodLabel) },
                                supportingText = {
                                    Text(
                                        text = methodDesc,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.SwapHoriz,
                                        contentDescription = null,
                                        tint = AzadCyan
                                    )
                                },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = methodMenuExpanded)
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                                    .testTag("connection_method_dropdown")
                            )

                            ExposedDropdownMenu(
                                expanded = methodMenuExpanded,
                                onDismissRequest = { methodMenuExpanded = false }
                            ) {
                                ConnectionMethod.entries.forEach { method ->
                                    val title = if (copy.isRtl) method.titleFa else method.titleEn
                                    val desc = if (copy.isRtl) method.descFa else method.descEn
                                    val isActiveMethod = method == settings.connectionMethod
                                    DropdownMenuItem(
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = title,
                                                    fontWeight = if (isActiveMethod) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isActiveMethod) AzadEmerald else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = desc,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        },
                                        onClick = {
                                            methodMenuExpanded = false
                                            onSelectConnectionMethod(method)
                                        }
                                    )
                                }
                            }
                        }

                        // Dropdown 2: Tunnel & Server List Selector
                        val tunnelDisplay = selectedProfile?.let { p ->
                            val pingPart = p.latencyMs?.takeIf { it > 0 }?.let { " • ${it}ms" } ?: ""
                            "${p.name} (${p.protocolEnum().displayName}$pingPart)"
                        } ?: copy.autoTunnelPlaceholder

                        ExposedDropdownMenuBox(
                            expanded = tunnelMenuExpanded,
                            onExpandedChange = { tunnelMenuExpanded = !tunnelMenuExpanded },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = tunnelDisplay,
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text(copy.tunnelListLabel) },
                                supportingText = {
                                    Text(
                                        text = if (selectedProfile != null) {
                                            "${selectedProfile.countryCode} • ${selectedProfile.serverAddress}:${selectedProfile.serverPort}"
                                        } else {
                                            copy.noProfileSelected
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Dns,
                                        contentDescription = null,
                                        tint = AzadEmerald
                                    )
                                },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = tunnelMenuExpanded)
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                                    .testTag("tunnel_selector_dropdown")
                            )

                            ExposedDropdownMenu(
                                expanded = tunnelMenuExpanded,
                                onDismissRequest = { tunnelMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = copy.quickWarpItem,
                                            color = AzadEmerald,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = AzadEmerald) },
                                    onClick = {
                                        tunnelMenuExpanded = false
                                        onQuickConnectWarp()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = copy.quickVpnGateItem,
                                            color = AzadCyan,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null, tint = AzadCyan) },
                                    onClick = {
                                        tunnelMenuExpanded = false
                                        onQuickConnectVpnGate()
                                    }
                                )

                                if (profiles.isNotEmpty()) {
                                    HorizontalDivider()
                                }

                                profiles.forEach { profile ->
                                    val isSel = profile.id == selectedProfile?.id
                                    val pingText = profile.latencyMs?.takeIf { it > 0 }?.let { "${it}ms" } ?: ""
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "[${profile.countryCode}] ${profile.name}",
                                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${profile.protocolEnum().displayName} • ${profile.serverAddress}:${profile.serverPort}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (pingText.isNotBlank()) {
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = pingText,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                        color = AzadEmerald
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            tunnelMenuExpanded = false
                                            onSelectTunnel(profile.id)
                                        }
                                    )
                                }

                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(copy.manageServersItem) },
                                    leadingIcon = { Icon(Icons.Outlined.AddCircleOutline, contentDescription = null) },
                                    onClick = {
                                        tunnelMenuExpanded = false
                                        onOpenServers()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Supported Tunnels & Engines Quick Strip
            item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { onSelectConnectionMethod(ConnectionMethod.SINGBOX_TLS_FRAGMENT) },
                        label = { Text("Sing-Box + TLS Fragment") },
                        leadingIcon = { Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { onSelectConnectionMethod(ConnectionMethod.AMNEZIA_WG_OBFS) },
                        label = { Text("AmneziaWG + WARP") },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = onOpenVpnGate,
                        label = { Text(copy.vpnGateShortcut) },
                        leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = onOpenRoutingRules,
                        label = { Text(copy.routingScreenTitle) },
                        leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("home_open_routing_chip")
                    )
                    AssistChip(
                        onClick = onOpenServicesBot,
                        label = { Text(copy.servicesBotScreenTitle) },
                        leadingIcon = { Icon(Icons.Filled.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp), tint = AzadEmerald) },
                        modifier = Modifier.testTag("home_open_bot_chip")
                    )
                }
            }

            // Live Connected Telemetry Strip
            item {
                AnimatedVisibility(visible = connectionState is VpnConnectionState.Connected) {
                    val conn = connectionState as? VpnConnectionState.Connected ?: return@AnimatedVisibility
                    val elapsedSec = ((nowMs - conn.startedAtMs) / 1000L).coerceAtLeast(0L)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TelemetryStat(copy.uplink, formatRate(conn.uplinkBps), AzadCyan)
                            TelemetryStat(copy.downlink, formatRate(conn.downlinkBps), AzadEmerald)
                            TelemetryStat(copy.duration, formatDuration(elapsedSec), MaterialTheme.colorScheme.onSurface)
                            TelemetryStat(copy.connections, conn.activeConnections.toString(), AzadAmber)
                        }
                    }
                }
            }

            // Post-Connection Bypass & Unfiltered Internet Verifier Card
            item {
                AnimatedVisibility(
                    visible = connectionState is VpnConnectionState.Connected && verificationReport != null
                ) {
                    verificationReport?.let { report ->
                        ConnectionVerificationCard(
                            copy = copy,
                            report = report,
                            isVerifying = isVerifyingConnection,
                            onReverify = onVerifyConnection
                        )
                    }
                }
            }

            // Live Egress IP Check Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Public,
                                contentDescription = copy.checkEgressIp,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text(
                                    text = egressIpInfo?.ip ?: copy.checkEgressIp,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (egressIpInfo != null) {
                                        listOfNotNull(egressIpInfo.country, egressIpInfo.city, egressIpInfo.isp)
                                            .joinToString(" • ")
                                    } else {
                                        "ipwho.is live check"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onCheckEgressIp,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("check_egress_ip_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text(copy.checkEgressIp)
                            }
                        }
                    }
                }
            }

            // Quick Actions (WARP + Import)
            item {
                Text(
                    text = copy.quickActions,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onRegisterWarp,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("register_warp_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(copy.registerFreeWarp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = onOpenServers,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("quick_import_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(copy.importConfigOrSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Anti-Censorship Toggles (TLS Fragment, Mux, DoH)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Security, contentDescription = null, tint = AzadEmerald)
                                Column {
                                    Text(copy.tlsFragmentLabel, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        copy.tlsFragmentDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = settings.tlsFragmentEnabled,
                                onCheckedChange = onToggleTlsFragment,
                                modifier = Modifier.testTag("tls_fragment_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Speed, contentDescription = null, tint = AzadCyan)
                                Text(copy.muxLabel, style = MaterialTheme.typography.titleMedium)
                            }
                            Switch(
                                checked = settings.muxEnabled,
                                onCheckedChange = onToggleMux,
                                modifier = Modifier.testTag("mux_switch")
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Dns, contentDescription = null, tint = AzadAmber)
                                Text(copy.dohLabel, style = MaterialTheme.typography.titleMedium)
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val dohOptions = listOf(
                                    "Cloudflare 1.1.1.1" to "https://1.1.1.1/dns-query",
                                    "Google DNS" to "https://dns.google/dns-query",
                                    "Quad9" to "https://dns.quad9.net/dns-query"
                                )
                                dohOptions.forEach { (label, url) ->
                                    FilterChip(
                                        selected = settings.dohServerUrl == url,
                                        onClick = { onSelectDoh(url) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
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

@Composable
private fun TelemetryStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatRate(bytesPerSec: Long): String {
    return when {
        bytesPerSec >= 1_048_576 -> String.format("%.1f MB/s", bytesPerSec / 1_048_576.0)
        bytesPerSec >= 1024 -> String.format("%.1f KB/s", bytesPerSec / 1024.0)
        else -> "$bytesPerSec B/s"
    }
}

private fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return String.format("%02d:%02d:%02d", h, m, s)
}

@Preview(showBackground = true, name = "AzadNet Home (FA Dark)")
@Composable
private fun HomeScreenPreviewFa() {
    val sampleProfile = VpnProfileEntity(
        id = "p1",
        name = "Cloudflare WARP + AWG",
        protocol = VpnProtocol.AMNEZIA_WG.name,
        sourceEcosystem = SourceEcosystem.CLOUDFLARE_WARP.name,
        serverAddress = "162.159.192.1",
        serverPort = 2408,
        countryCode = "CF",
        rawUriOrConfig = "",
        latencyMs = 48
    )
    AzadNetTheme(darkTheme = true) {
        HomeScreen(
            copy = copyForLanguage("fa"),
            settings = UserSettings(language = "fa", darkTheme = true),
            profiles = listOf(sampleProfile),
            selectedProfile = sampleProfile,
            connectionState = VpnConnectionState.Disconnected,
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
            onToggleLanguage = {}
        )
    }
}

@Preview(showBackground = true, name = "AzadNet Home (EN Light)")
@Composable
private fun HomeScreenPreviewEn() {
    val sampleProfile = VpnProfileEntity(
        id = "p2",
        name = "VPN Gate JP (219.100.37.242)",
        protocol = VpnProtocol.OPENVPN.name,
        sourceEcosystem = SourceEcosystem.SOFTETHER_VPNGATE.name,
        serverAddress = "219.100.37.242",
        serverPort = 443,
        countryCode = "JP",
        rawUriOrConfig = "",
        latencyMs = 74
    )
    AzadNetTheme(darkTheme = false) {
        HomeScreen(
            copy = copyForLanguage("en"),
            settings = UserSettings(language = "en", darkTheme = false, connectionMethod = ConnectionMethod.SOFTETHER_OPENVPN),
            profiles = listOf(sampleProfile),
            selectedProfile = sampleProfile,
            connectionState = VpnConnectionState.Connected(
                profileId = "p2",
                profileName = "VPN Gate JP",
                protocolLabel = "OpenVPN / SoftEther",
                engineType = com.example.data.model.TunnelEngineType.OPENVPN,
                startedAtMs = System.currentTimeMillis() - 75_000L,
                uplinkBps = 128_000L,
                downlinkBps = 2_450_000L,
                activeConnections = 1
            ),
            egressIpInfo = EgressIpInfo(ip = "219.100.37.242", country = "Japan", city = "Tsukuba", isp = "SoftEther VPN Gate"),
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
            onToggleLanguage = {}
        )
    }
}
