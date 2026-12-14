package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.data.local.UserSettings
import com.example.data.model.BotSyncReport
import com.example.data.model.ManagedServiceStatus
import com.example.data.model.ServiceHealthStatus
import com.example.ui.AppCopy
import com.example.ui.copyForLanguage
import com.example.ui.theme.AzadAmber
import com.example.ui.theme.AzadCoral
import com.example.ui.theme.AzadCyan
import com.example.ui.theme.AzadEmerald
import com.example.ui.theme.AzadNetTheme
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ServicesAndBotScreen(
    copy: AppCopy,
    isRtl: Boolean,
    settings: UserSettings,
    serviceStatuses: List<ManagedServiceStatus>,
    botSyncReport: BotSyncReport? = null,
    isAuditingServices: Boolean = false,
    isBotSyncing: Boolean = false,
    onBack: () -> Unit = {},
    onAuditAllServices: () -> Unit = {},
    onRunProxyBot: () -> Unit = {},
    onToggleAutoSync: (Boolean) -> Unit = {},
    onSelectSyncInterval: (Int) -> Unit = {},
    onToggleBotSource: (String) -> Unit = {},
    onAddBotSource: (String, String) -> Unit = { _, _ -> },
    onDeleteBotSource: (String) -> Unit = {}
) {
    var showAddRepoDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(copy.servicesBotScreenTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .testTag("services_bot_back_button")
                            .minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize()
                    .testTag("services_bot_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Proxy Repository Bot & Auto-Sync Control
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
                                Icon(Icons.Filled.SmartToy, contentDescription = null, tint = AzadEmerald)
                                Text(
                                    text = if (isRtl) "ربات هوشمند جمع‌آوری و انتشار پروکسی" else "Automated Upstream Proxy Bot",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = copy.autoSyncLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = settings.autoSyncEnabled,
                                    onCheckedChange = onToggleAutoSync,
                                    modifier = Modifier.testTag("auto_sync_switch")
                                )
                            }

                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(3, 6, 12, 24).forEach { hrs ->
                                    FilterChip(
                                        selected = settings.autoSyncIntervalHours == hrs,
                                        onClick = { onSelectSyncInterval(hrs) },
                                        label = {
                                            Text(
                                                text = if (isRtl) "هر $hrs ساعت" else "Every ${hrs}h",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = onAuditAllServices,
                                enabled = !isAuditingServices && !isBotSyncing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("control_all_services_button")
                                    .minimumInteractiveComponentSize()
                            ) {
                                if (isAuditingServices && !isBotSyncing) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.MonitorHeart, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(copy.controlAllServices)
                                }
                            }

                            Button(
                                onClick = onRunProxyBot,
                                enabled = !isBotSyncing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("run_proxy_bot_button")
                                    .minimumInteractiveComponentSize()
                            ) {
                                if (isBotSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(copy.runProxyBot)
                                }
                            }

                            botSyncReport?.let { rep ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bot_sync_report_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (isRtl) {
                                                "منتشر شده: ${rep.verifiedPublishedCount} سرور سالم از ${rep.uniqueCandidates} کانفیگ یکتا"
                                            } else {
                                                "Published ${rep.verifiedPublishedCount} verified proxies from ${rep.uniqueCandidates} unique configs"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = AzadEmerald,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Fetched: ${rep.fetchedCount} • Healthy total: ${rep.healthyServersCount}/${rep.auditedServersCount} • Pruned dead: ${rep.removedOfflineCount} • ${rep.durationMs}ms",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        rep.errorSummary?.let { err ->
                                            Text(err, style = MaterialTheme.typography.labelSmall, color = AzadAmber)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Service Health Control Matrix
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
                                Icon(Icons.Filled.CloudSync, contentDescription = null, tint = AzadCyan)
                                Text(
                                    text = if (isRtl) "وضعیت سلامت سرویس‌های هسته" else "Core Services Health Monitor",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            serviceStatuses.forEachIndexed { idx, st ->
                                val statusColor = when (st.status) {
                                    ServiceHealthStatus.HEALTHY -> AzadEmerald
                                    ServiceHealthStatus.DEGRADED -> AzadAmber
                                    ServiceHealthStatus.OFFLINE -> AzadCoral
                                    ServiceHealthStatus.CHECKING -> AzadCyan
                                    ServiceHealthStatus.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                val statusLabel = when (st.status) {
                                    ServiceHealthStatus.HEALTHY -> copy.healthyLabel
                                    ServiceHealthStatus.DEGRADED -> copy.degradedLabel
                                    ServiceHealthStatus.OFFLINE -> copy.offlineLabel
                                    ServiceHealthStatus.CHECKING -> "..."
                                    ServiceHealthStatus.UNKNOWN -> "Idle"
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("service_status_${st.id}"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(statusColor)
                                        )
                                        Column {
                                            Text(
                                                text = if (isRtl) st.nameFa else st.nameEn,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isRtl) st.detailFa else st.detailEn,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = statusColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = st.latencyMs?.let { "$statusLabel • ${it}ms" } ?: statusLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = statusColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (idx < serviceStatuses.lastIndex) {
                                    HorizontalDivider()
                                }
                            }
                        }
                    }
                }

                // 3. Upstream Proxy GitHub Repositories Header
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(copy.botSourcesTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            OutlinedButton(
                                onClick = { showAddRepoDialog = true },
                                modifier = Modifier
                                    .testTag("add_bot_repo_button")
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(copy.addBotRepo)
                            }
                        }
                        Text(
                            text = if (isRtl) {
                                "سرورهای عمومی فقط از نظر دسترسی شبکه بررسی می‌شوند؛ اپراتورشان قابل‌اعتماد فرض نشود و اطلاعات حساس ارسال نکنید."
                            } else {
                                "Public relays are checked for reachability only; operators are untrusted. Avoid sending sensitive traffic."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AzadAmber
                        )
                    }
                }

                items(settings.botSources, key = { it.id }) { source ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bot_source_card_${source.id}"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = source.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = source.repoSlug,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = AzadCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = source.enabled,
                                    onCheckedChange = { onToggleBotSource(source.id) }
                                )
                                if (source.isCustom) {
                                    IconButton(
                                        onClick = { onDeleteBotSource(source.id) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = copy.delete,
                                            tint = AzadCoral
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

    if (showAddRepoDialog) {
        var repoName by remember { mutableStateOf("") }
        var repoUrl by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddRepoDialog = false },
            title = { Text(copy.addBotRepo) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = repoName,
                        onValueChange = { repoName = it },
                        label = { Text(if (isRtl) "نام مخزن (اختیاری)" else "Source Name (Optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bot_repo_name_input")
                    )
                    OutlinedTextField(
                        value = repoUrl,
                        onValueChange = { repoUrl = it },
                        label = { Text("https://github.com/owner/repo or raw URL") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bot_repo_url_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddBotSource(repoName, repoUrl)
                        showAddRepoDialog = false
                    },
                    enabled = repoUrl.isNotBlank(),
                    modifier = Modifier.testTag("bot_repo_save_button")
                ) {
                    Text(copy.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRepoDialog = false }) { Text(copy.cancel) }
            }
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ServicesAndBotScreenPreview() {
    AzadNetTheme(darkTheme = true) {
        ServicesAndBotScreen(
            copy = copyForLanguage("en"),
            isRtl = false,
            settings = UserSettings(language = "en"),
            serviceStatuses = listOf(
                ManagedServiceStatus(
                    id = "svc_doh",
                    nameEn = "Encrypted DoH & Sing-Box Core",
                    nameFa = "هسته Sing-Box",
                    endpoint = "1.1.1.1/dns-query",
                    status = ServiceHealthStatus.HEALTHY,
                    latencyMs = 42,
                    detailEn = "DoH query verified (42ms)",
                    detailFa = "سالم"
                )
            ),
            botSyncReport = BotSyncReport(
                fetchedCount = 420,
                uniqueCandidates = 180,
                verifiedPublishedCount = 20,
                removedOfflineCount = 4,
                auditedServersCount = 28,
                healthyServersCount = 24,
                activeSources = 6,
                totalSources = 6,
                durationMs = 3400L
            )
        )
    }
}
