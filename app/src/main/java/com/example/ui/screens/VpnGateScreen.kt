package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.data.model.VpnConnectionState
import com.example.data.model.VpnGateNode
import com.example.ui.AppCopy
import com.example.ui.copyForLanguage
import com.example.ui.theme.AzadAmber
import com.example.ui.theme.AzadCoral
import com.example.ui.theme.AzadCyan
import com.example.ui.theme.AzadEmerald
import com.example.ui.theme.AzadNetTheme
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun VpnGateScreen(
    copy: AppCopy,
    nodes: List<VpnGateNode>,
    isLoading: Boolean,
    connectionState: VpnConnectionState,
    onRefresh: () -> Unit,
    onConnectNode: (VpnGateNode) -> Unit,
    onDisconnect: () -> Unit,
    onProbeNode: (VpnGateNode) -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var inspectingNode by remember { mutableStateOf<VpnGateNode?>(null) }
    var pendingSaveOvpn by remember { mutableStateOf<String?>(null) }

    val saveOvpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-openvpn-profile")
    ) { uri ->
        val content = pendingSaveOvpn
        pendingSaveOvpn = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (nodes.isEmpty() && !isLoading) {
            onRefresh()
        }
    }

    val filtered = remember(nodes, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) nodes
        else nodes.filter {
            it.countryLong.contains(q, true) ||
                it.countryShort.contains(q, true) ||
                it.ip.contains(q, true) ||
                it.hostName.contains(q, true)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = copy.vpnGateTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = copy.vpnGateSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onRefresh,
                        enabled = !isLoading,
                        modifier = Modifier.testTag("vpngate_refresh_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(copy.refreshList)
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    label = { Text("Country (JP, US, KR...) or IP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (filtered.isEmpty() && !isLoading) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(44.dp), tint = AzadCyan)
                            Text("vpngate.net/api/iphone/", style = MaterialTheme.typography.titleMedium)
                            Button(onClick = onRefresh) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(copy.refreshList)
                            }
                        }
                    }
                }
            } else {
                items(filtered.take(80), key = { "${it.hostName}_${it.ip}" }) { node ->
                    val expectedId = "vpngate_${node.ip}_${node.remotePort ?: 443}"
                    val isNodeConnected = connectionState is VpnConnectionState.Connected &&
                        connectionState.profileId == expectedId
                    val isNodeConnecting = connectionState is VpnConnectionState.Connecting &&
                        connectionState.profileId == expectedId

                    val mbps = String.format("%.1f Mbps", node.speedBps / 1_000_000.0)
                    val probeText = when (val p = node.probedLatencyMs) {
                        null -> null
                        -1 -> "TCP Timeout"
                        else -> "TCP ${p}ms"
                    }

                    val cardBorder = when {
                        isNodeConnected -> BorderStroke(1.5.dp, AzadEmerald)
                        isNodeConnecting -> BorderStroke(1.5.dp, AzadAmber)
                        else -> null
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isNodeConnected || isNodeConnecting) onDisconnect() else onConnectNode(node)
                            }
                            .testTag("vpngate_card_${node.ip}"),
                        shape = RoundedCornerShape(18.dp),
                        border = cardBorder,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isNodeConnected) {
                                AzadEmerald.copy(alpha = 0.08f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = when {
                                            isNodeConnected -> AzadEmerald.copy(alpha = 0.22f)
                                            isNodeConnecting -> AzadAmber.copy(alpha = 0.22f)
                                            else -> AzadCyan.copy(alpha = 0.16f)
                                        }
                                    ) {
                                        Text(
                                            text = node.countryShort.ifBlank { "GL" },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = when {
                                                isNodeConnected -> AzadEmerald
                                                isNodeConnecting -> AzadAmber
                                                else -> AzadCyan
                                            },
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "${node.countryLong} • ${node.hostName}",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${node.ip}:${node.remotePort ?: 443} (${node.remoteProto ?: "tcp"}) • $mbps • ${node.numVpnSessions} sessions",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (node.pingMs >= 0) "${node.pingMs} ms" else "--",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = AzadEmerald
                                    )
                                    if (probeText != null) {
                                        Text(
                                            text = probeText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = if (node.probedLatencyMs == -1) AzadCoral else AzadAmber
                                        )
                                    }
                                }
                            }

                            if (isNodeConnecting) {
                                val phase = (connectionState as VpnConnectionState.Connecting).connectingPhase
                                if (phase.isNotBlank()) {
                                    Text(
                                        text = phase,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AzadAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        if (isNodeConnected || isNodeConnecting) onDisconnect() else onConnectNode(node)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = when {
                                            isNodeConnected -> AzadCoral
                                            isNodeConnecting -> AzadAmber
                                            else -> AzadEmerald
                                        },
                                        contentColor = Color(0xFF041F17)
                                    ),
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .testTag("vpngate_connect_${node.ip}")
                                ) {
                                    if (isNodeConnecting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = Color(0xFF041F17)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(copy.connectingRelayBadge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    } else {
                                        Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (isNodeConnected) copy.tapToDisconnect else copy.connectRelayButton,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onProbeNode(node) },
                                    modifier = Modifier.weight(0.9f)
                                ) {
                                    Icon(Icons.Filled.NetworkPing, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(copy.probeTcp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(
                                    onClick = { inspectingNode = node }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SaveAlt,
                                        contentDescription = copy.exportOvpn,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    inspectingNode?.let { node ->
        AlertDialog(
            onDismissRequest = { inspectingNode = null },
            title = { Text("${node.countryLong} (${node.ip})") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Operator: ${node.operatorName.ifBlank { "VPN Gate Volunteer" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = node.ovpnConfigText.take(1600),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val target = node
                    inspectingNode = null
                    onConnectNode(target)
                }) {
                    Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(copy.connectRelayButton)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        pendingSaveOvpn = node.ovpnConfigText
                        saveOvpnLauncher.launch("vpngate_${node.countryShort}_${node.ip}.ovpn")
                        inspectingNode = null
                    }) {
                        Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(".ovpn")
                    }
                    OutlinedButton(onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "vpngate_${node.ip}.ovpn")
                            putExtra(Intent.EXTRA_TEXT, node.ovpnConfigText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, copy.shareOvpn))
                    }) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    TextButton(onClick = { inspectingNode = null }) { Text(copy.cancel) }
                }
            }
        )
    }
}

@Preview(showBackground = true, name = "SoftEther VPN Gate Screen")
@Composable
private fun VpnGateScreenPreview() {
    AzadNetTheme(darkTheme = true) {
        VpnGateScreen(
            copy = copyForLanguage("fa"),
            nodes = listOf(
                VpnGateNode(
                    hostName = "vpn699235036",
                    ip = "219.100.37.242",
                    score = 1850000L,
                    pingMs = 42,
                    speedBps = 450_000_000L,
                    countryLong = "Japan",
                    countryShort = "JP",
                    numVpnSessions = 48,
                    uptimeMs = 86400_000L,
                    totalUsers = 12400L,
                    operatorName = "University of Tsukuba Relay",
                    message = "Academic Volunteer Relay",
                    ovpnConfigText = "client\ndev tun\nproto tcp\nremote 219.100.37.242 443",
                    remotePort = 443,
                    remoteProto = "tcp",
                    probedLatencyMs = 68
                )
            ),
            isLoading = false,
            connectionState = VpnConnectionState.Disconnected,
            onRefresh = {},
            onConnectNode = {},
            onDisconnect = {},
            onProbeNode = {}
        )
    }
}
