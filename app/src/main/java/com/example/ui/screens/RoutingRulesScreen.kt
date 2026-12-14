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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.data.model.AdvancedRoutingConfig
import com.example.data.model.CountryBypassPreset
import com.example.data.model.CustomRoutingRule
import com.example.data.model.RoutingRuleAction
import com.example.data.model.RoutingRuleMatchType
import com.example.data.model.VpnConnectionState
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
fun RoutingRulesScreen(
    copy: AppCopy,
    isRtl: Boolean,
    config: AdvancedRoutingConfig,
    connectionState: VpnConnectionState = VpnConnectionState.Disconnected,
    onBack: () -> Unit = {},
    onSetDefaultAction: (RoutingRuleAction) -> Unit = {},
    onToggleBypassLan: (Boolean) -> Unit = {},
    onToggleBlockAds: (Boolean) -> Unit = {},
    onSetCountryAction: (String, RoutingRuleAction?) -> Unit = { _, _ -> },
    onAddCustomRule: (String, RoutingRuleMatchType, RoutingRuleAction) -> Unit = { _, _, _ -> },
    onToggleCustomRule: (String) -> Unit = {},
    onDeleteCustomRule: (String) -> Unit = {},
    onApplyAndReconnect: () -> Unit = {}
) {
    var showAddRuleDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(copy.routingScreenTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .testTag("routing_back_button")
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
                    .testTag("routing_rules_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Default Policy, Bypass LAN, and Ad Blocker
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
                                Icon(Icons.Filled.Route, contentDescription = null, tint = AzadCyan)
                                Text(copy.defaultRoutePolicy, style = MaterialTheme.typography.titleMedium)
                            }

                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = config.defaultAction == RoutingRuleAction.PROXY,
                                    onClick = { onSetDefaultAction(RoutingRuleAction.PROXY) },
                                    label = { Text(copy.routeViaProxy) },
                                    modifier = Modifier.testTag("routing_default_proxy")
                                )
                                FilterChip(
                                    selected = config.defaultAction == RoutingRuleAction.DIRECT,
                                    onClick = { onSetDefaultAction(RoutingRuleAction.DIRECT) },
                                    label = { Text(copy.routeDirect) },
                                    modifier = Modifier.testTag("routing_default_direct")
                                )
                            }

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.Lan, contentDescription = null, tint = AzadEmerald)
                                    Column {
                                        Text(copy.bypassLanTitle, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            copy.bypassLanDesc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = config.bypassLan,
                                    onCheckedChange = onToggleBypassLan,
                                    modifier = Modifier.testTag("routing_bypass_lan_switch")
                                )
                            }

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.Block, contentDescription = null, tint = AzadCoral)
                                    Column {
                                        Text(copy.blockAdsTitle, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            copy.blockAdsDesc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = config.blockAdsAndTrackers,
                                    onCheckedChange = onToggleBlockAds,
                                    modifier = Modifier.testTag("routing_block_ads_switch")
                                )
                            }
                        }
                    }
                }

                // 2. Country Traffic Bypass Rules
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
                                Icon(Icons.Filled.Public, contentDescription = null, tint = AzadAmber)
                                Text(copy.countryRoutingTitle, style = MaterialTheme.typography.titleMedium)
                            }

                            CountryBypassPreset.entries.forEachIndexed { idx, preset ->
                                val selectedAction = config.countryActions[preset.code]
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "${preset.flagEmoji}  ${if (isRtl) preset.nameFa else preset.nameEn}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = selectedAction == null,
                                            onClick = { onSetCountryAction(preset.code, null) },
                                            label = { Text(copy.routeCountryDefault, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("routing_country_${preset.code}_default")
                                        )
                                        FilterChip(
                                            selected = selectedAction == RoutingRuleAction.DIRECT,
                                            onClick = { onSetCountryAction(preset.code, RoutingRuleAction.DIRECT) },
                                            label = { Text(copy.routeDirect, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("routing_country_${preset.code}_direct")
                                        )
                                        FilterChip(
                                            selected = selectedAction == RoutingRuleAction.PROXY,
                                            onClick = { onSetCountryAction(preset.code, RoutingRuleAction.PROXY) },
                                            label = { Text(copy.routeViaProxy, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("routing_country_${preset.code}_proxy")
                                        )
                                    }
                                    if (idx < CountryBypassPreset.entries.lastIndex) {
                                        HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Custom Domain & IP CIDR Rules
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Rule, contentDescription = null, tint = AzadCyan)
                            Text(copy.customRulesTitle, style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = { showAddRuleDialog = true },
                            modifier = Modifier
                                .testTag("routing_add_rule_button")
                                .minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(copy.addCustomRule)
                        }
                    }
                }

                if (config.customRules.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            Text(
                                text = if (isRtl) {
                                    "قانون سفارشی ثبت نشده است. می‌توانید دامنه (مثلاً .ir یا gemini.google.com) یا IP/CIDR اضافه کنید."
                                } else {
                                    "No custom rules yet. Add domain suffixes (e.g. .internal.net), keywords, or IP/CIDR ranges."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(config.customRules, key = { it.id }) { rule ->
                        val actionColor = when (rule.action) {
                            RoutingRuleAction.DIRECT -> AzadEmerald
                            RoutingRuleAction.PROXY -> AzadCyan
                            RoutingRuleAction.BLOCK -> AzadCoral
                        }
                        val actionText = when (rule.action) {
                            RoutingRuleAction.DIRECT -> copy.routeDirect
                            RoutingRuleAction.PROXY -> copy.routeViaProxy
                            RoutingRuleAction.BLOCK -> copy.routeBlock
                        }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("routing_rule_card_${rule.id}"),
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
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = actionColor.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = actionText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = actionColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = if (isRtl) rule.matchType.labelFa else rule.matchType.labelEn,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = rule.pattern,
                                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = rule.enabled,
                                        onCheckedChange = { onToggleCustomRule(rule.id) }
                                    )
                                    IconButton(
                                        onClick = { onDeleteCustomRule(rule.id) },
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

                // 4. Apply & Reconnect Button
                item {
                    val isTunnelActive = connectionState is VpnConnectionState.Connected ||
                        connectionState is VpnConnectionState.Connecting
                    Button(
                        onClick = onApplyAndReconnect,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("routing_apply_button")
                            .minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (isTunnelActive) copy.applyAndReconnect else copy.save
                        )
                    }
                }
            }
        }
    }

    if (showAddRuleDialog) {
        var pattern by remember { mutableStateOf("") }
        var matchType by remember { mutableStateOf(RoutingRuleMatchType.DOMAIN_SUFFIX) }
        var action by remember { mutableStateOf(RoutingRuleAction.DIRECT) }

        AlertDialog(
            onDismissRequest = { showAddRuleDialog = false },
            title = { Text(copy.addCustomRule) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        label = { Text("e.g. .example.ir, bank, 192.168.1.0/24") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("routing_rule_pattern_input")
                    )
                    Text(
                        if (isRtl) "نوع تطبیق" else "Match Type",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoutingRuleMatchType.entries.forEach { mt ->
                            FilterChip(
                                selected = matchType == mt,
                                onClick = { matchType = mt },
                                label = { Text(if (isRtl) mt.labelFa else mt.labelEn, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Text(
                        if (isRtl) "مسیر / اقدام" else "Action",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoutingRuleAction.entries.forEach { act ->
                            val actLabel = when (act) {
                                RoutingRuleAction.DIRECT -> copy.routeDirect
                                RoutingRuleAction.PROXY -> copy.routeViaProxy
                                RoutingRuleAction.BLOCK -> copy.routeBlock
                            }
                            FilterChip(
                                selected = action == act,
                                onClick = { action = act },
                                label = { Text(actLabel, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddCustomRule(pattern, matchType, action)
                        showAddRuleDialog = false
                    },
                    enabled = pattern.isNotBlank(),
                    modifier = Modifier.testTag("routing_save_rule_button")
                ) {
                    Text(copy.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRuleDialog = false }) { Text(copy.cancel) }
            }
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun RoutingRulesScreenPreview() {
    AzadNetTheme(darkTheme = true) {
        RoutingRulesScreen(
            copy = copyForLanguage("en"),
            isRtl = false,
            config = AdvancedRoutingConfig(
                bypassLan = true,
                blockAdsAndTrackers = true,
                countryActions = mapOf("IR" to RoutingRuleAction.DIRECT),
                customRules = listOf(
                    CustomRoutingRule(
                        id = "r1",
                        pattern = ".shaparak.ir",
                        matchType = RoutingRuleMatchType.DOMAIN_SUFFIX,
                        action = RoutingRuleAction.DIRECT
                    )
                )
            )
        )
    }
}
