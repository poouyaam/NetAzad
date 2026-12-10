package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.data.local.UserSettings
import com.example.data.model.DiagnosticResult
import com.example.data.model.RoutingMode
import com.example.data.model.WarpScanResult
import com.example.ui.AppCopy
import com.example.ui.copyForLanguage
import com.example.ui.theme.AzadAmber
import com.example.ui.theme.AzadCoral
import com.example.ui.theme.AzadCyan
import com.example.ui.theme.AzadEmerald
import com.example.ui.theme.AzadNetTheme
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsScreen(
    copy: AppCopy,
    isRtl: Boolean,
    settings: UserSettings,
    diagnosticResult: DiagnosticResult?,
    isRunningDiagnostic: Boolean,
    warpScanResults: List<WarpScanResult>,
    isScanningWarp: Boolean,
    logs: List<String>,
    onRunDiagnostics: (String, Int) -> Unit,
    onScanWarp: () -> Unit,
    onApplyWarpEndpoint: (String) -> Unit,
    onSelectRoutingMode: (RoutingMode) -> Unit,
    onSelectMtu: (Int) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleLanguage: () -> Unit,
    onClearLogs: () -> Unit
) {
    var targetHost by remember { mutableStateOf("cloudflare.com") }
    var targetPort by remember { mutableStateOf("443") }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = copy.toolsTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            // 1. Real Host / DoH / TCP / TLS Checker (Freedom-Guard & MahsaNG style)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.NetworkCheck, contentDescription = null, tint = AzadCyan)
                            Text(copy.hostCheckerTitle, style = MaterialTheme.typography.titleMedium)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = targetHost,
                                onValueChange = { targetHost = it },
                                label = { Text("Host / SNI") },
                                singleLine = true,
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = targetPort,
                                onValueChange = { targetPort = it.filter { c -> c.isDigit() } },
                                label = { Text("Port") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Button(
                            onClick = { onRunDiagnostics(targetHost, targetPort.toIntOrNull() ?: 443) },
                            enabled = !isRunningDiagnostic && targetHost.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().testTag("diagnostic_run_button")
                        ) {
                            if (isRunningDiagnostic) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text(copy.runCheck)
                            }
                        }

                        diagnosticResult?.let { res ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "DoH IPs: ${res.resolvedIps.ifEmpty { listOf("None") }.joinToString(", ")} (${res.dohLatencyMs ?: -1} ms)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                                    )
                                    Text(
                                        text = "TCP Connect: ${res.tcpLatencyMs?.let { "$it ms" } ?: "Failed"}  |  TLS (${res.tlsVersion ?: "-"}): ${res.tlsLatencyMs?.let { "$it ms" } ?: "-"}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = if (res.tcpLatencyMs != null) AzadEmerald else AzadCoral
                                    )
                                    res.httpStatusCode?.let { code ->
                                        Text(
                                            text = "HTTP Status: $code",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = AzadCyan
                                        )
                                    }
                                    res.errorMessage?.let { err ->
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AzadAmber
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Real Cloudflare WARP Clean IP Scanner
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Radar, contentDescription = null, tint = AzadEmerald)
                                Column {
                                    Text(copy.warpScannerTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Active: ${settings.warpEndpoint}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onScanWarp,
                                enabled = !isScanningWarp,
                                modifier = Modifier.testTag("warp_scan_button")
                            ) {
                                if (isScanningWarp) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(copy.scanEndpoints)
                                }
                            }
                        }

                        if (warpScanResults.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                warpScanResults.take(6).forEach { res ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(
                                                    text = res.endpoint,
                                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                                                )
                                                Text(
                                                    text = if (res.reachable) "${res.latencyMs} ms" else "Unreachable",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (res.reachable) AzadEmerald else AzadCoral
                                                )
                                            }
                                            if (res.reachable) {
                                                TextButton(
                                                    onClick = { onApplyWarpEndpoint(res.endpoint) },
                                                    modifier = Modifier.testTag("apply_endpoint_${res.ip}")
                                                ) {
                                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(copy.applyEndpoint)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Routing & Core Settings
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Route, contentDescription = null, tint = AzadAmber)
                            Text(copy.routingAndCoreTitle, style = MaterialTheme.typography.titleMedium)
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RoutingMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.routingMode == mode,
                                    onClick = { onSelectRoutingMode(mode) },
                                    label = { Text(if (isRtl) mode.labelFa else mode.labelEn, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Text("TUN MTU", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1280, 1420, 1500, 9000).forEach { mtuVal ->
                                FilterChip(
                                    selected = settings.mtu == mtuVal,
                                    onClick = { onSelectMtu(mtuVal) },
                                    label = { Text("$mtuVal", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.DarkMode, contentDescription = null)
                                Text("Dark Theme")
                            }
                            Switch(checked = settings.darkTheme, onCheckedChange = onToggleDarkTheme)
                        }

                        OutlinedButton(onClick = onToggleLanguage, modifier = Modifier.fillMaxWidth()) {
                            Text(copy.languageLabel)
                        }
                    }
                }
            }

            // 4. Live Engine Logs
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Terminal, contentDescription = null, tint = AzadEmerald)
                                Text(copy.logsTitle, style = MaterialTheme.typography.titleMedium)
                            }
                            TextButton(onClick = onClearLogs) {
                                Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(copy.clearLogs)
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                if (logs.isEmpty()) {
                                    Text(
                                        text = "No engine events yet.",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    logs.takeLast(30).forEach { line ->
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurface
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
}

@Preview(showBackground = true, name = "Diagnostics & Tools Screen")
@Composable
private fun ToolsScreenPreview() {
    AzadNetTheme(darkTheme = true) {
        ToolsScreen(
            copy = copyForLanguage("fa"),
            isRtl = true,
            settings = UserSettings(language = "fa", darkTheme = true),
            diagnosticResult = DiagnosticResult(
                targetHost = "cloudflare.com",
                targetPort = 443,
                dohServer = "https://1.1.1.1/dns-query",
                resolvedIps = listOf("104.16.132.229"),
                dohLatencyMs = 44,
                tcpLatencyMs = 52,
                tlsLatencyMs = 95,
                tlsVersion = "TLSv1.3",
                httpStatusCode = 200
            ),
            isRunningDiagnostic = false,
            warpScanResults = listOf(
                WarpScanResult(ip = "162.159.192.1", port = 2408, latencyMs = 74, reachable = true)
            ),
            isScanningWarp = false,
            logs = listOf("[AzadNet] Ready: Sing-Box + AmneziaWG + WARP + SoftEther"),
            onRunDiagnostics = { _, _ -> },
            onScanWarp = {},
            onApplyWarpEndpoint = {},
            onSelectRoutingMode = {},
            onSelectMtu = {},
            onToggleDarkTheme = {},
            onToggleLanguage = {},
            onClearLogs = {}
        )
    }
}
