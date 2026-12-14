package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.parser.SubscriptionLinkParser
import com.example.core.parser.UniversalConfigParser
import com.example.data.local.SubscriptionEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ServerBenchmarkResult
import com.example.data.model.SourceEcosystem
import com.example.data.model.VpnProtocol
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
fun ServersScreen(
    copy: AppCopy,
    isRtl: Boolean,
    profiles: List<VpnProfileEntity>,
    subscriptions: List<SubscriptionEntity>,
    selectedProfileId: String?,
    isBusy: Boolean,
    onSelectProfile: (String) -> Unit,
    onImportRaw: (String, SourceEcosystem) -> Unit,
    onAddSubscription: (String, String, SourceEcosystem) -> Unit,
    onRefreshSubscription: (SubscriptionEntity) -> Unit,
    onDeleteSubscription: (SubscriptionEntity) -> Unit,
    onTestAllLatency: () -> Unit,
    onTestSingleLatency: (VpnProfileEntity) -> Unit,
    onToggleFavorite: (VpnProfileEntity) -> Unit,
    onDeleteProfile: (VpnProfileEntity) -> Unit,
    onRegisterWarp: () -> Unit,
    serverBenchmarks: Map<String, ServerBenchmarkResult> = emptyMap(),
    onOpenServicesBot: () -> Unit = {}
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf<SourceEcosystem?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showAdityaDialog by remember { mutableStateOf(false) }
    var inspectingProfile by remember { mutableStateOf<VpnProfileEntity?>(null) }

    val filteredProfiles = remember(profiles, selectedFilter) {
        if (selectedFilter == null) profiles
        else profiles.filter { it.sourceEcosystem == selectedFilter?.name }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()?.let { text ->
            onImportRaw(text, SourceEcosystem.CUSTOM)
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
                    Text(
                        text = copy.serversTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
            }

            // Action Buttons Bar
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showImportDialog = true },
                        modifier = Modifier.testTag("add_config_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(copy.addProfile)
                    }
                    OutlinedButton(
                        onClick = { showSubDialog = true },
                        modifier = Modifier.testTag("add_sub_button")
                    ) {
                        Icon(Icons.Filled.RssFeed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(copy.addSubscription)
                    }
                    OutlinedButton(
                        onClick = onTestAllLatency,
                        enabled = !isBusy && profiles.isNotEmpty(),
                        modifier = Modifier.testTag("ping_all_button")
                    ) {
                        Icon(Icons.Filled.NetworkPing, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(copy.testAllPing)
                    }
                    OutlinedButton(
                        onClick = { showAdityaDialog = true },
                        modifier = Modifier.testTag("aditya_builder_button")
                    ) {
                        Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(copy.adityaBuilderTitle)
                    }
                    OutlinedButton(
                        onClick = onOpenServicesBot,
                        modifier = Modifier.testTag("servers_open_bot_button")
                    ) {
                        Icon(Icons.Filled.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp), tint = AzadEmerald)
                        Spacer(Modifier.width(4.dp))
                        Text(copy.openServicesBotLabel)
                    }
                }
            }

            // Ecosystem Filter Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedFilter == null,
                            onClick = { selectedFilter = null },
                            label = { Text(copy.filterAll) }
                        )
                    }
                    items(SourceEcosystem.entries) { eco ->
                        FilterChip(
                            selected = selectedFilter == eco,
                            onClick = { selectedFilter = if (selectedFilter == eco) null else eco },
                            label = { Text(if (isRtl) eco.labelFa else eco.labelEn) }
                        )
                    }
                }
            }

            // Active Subscriptions
            if (subscriptions.isNotEmpty()) {
                items(subscriptions, key = { "sub_${it.id}" }) { sub ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sub.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val quota = buildQuotaText(sub)
                                Text(
                                    text = "${sub.profileCount} servers${if (quota != null) " • $quota" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!sub.lastError.isNullOrBlank()) {
                                    Text(
                                        text = sub.lastError,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AzadCoral,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row {
                                IconButton(onClick = { onRefreshSubscription(sub) }) {
                                    Icon(Icons.Filled.Refresh, contentDescription = copy.refreshList)
                                }
                                IconButton(onClick = { onDeleteSubscription(sub) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = copy.delete, tint = AzadCoral)
                                }
                            }
                        }
                    }
                }
            }

            // Empty State
            if (filteredProfiles.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VpnKey,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(copy.emptyServersTitle, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = copy.emptyServersHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = onRegisterWarp, enabled = !isBusy) {
                                    Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(copy.registerFreeWarp)
                                }
                                OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                                    Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(copy.importFile)
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredProfiles, key = { it.id }) { profile ->
                    val isSelected = profile.id == selectedProfileId
                    val latencyColor = when {
                        profile.latencyMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        profile.latencyMs < 0 -> AzadCoral
                        profile.latencyMs < 220 -> AzadEmerald
                        else -> AzadAmber
                    }
                    val latencyText = when {
                        profile.latencyMs == null -> "-- ms"
                        profile.latencyMs < 0 -> "Timeout"
                        else -> "${profile.latencyMs} ms"
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(18.dp)
                            )
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onSelectProfile(profile.id) }
                            .testTag("profile_card_${profile.id}"),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            else MaterialTheme.colorScheme.surfaceContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = AzadCyan.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = profile.protocolEnum().displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AzadCyan,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = if (isRtl) profile.ecosystemEnum().labelFa else profile.ecosystemEnum().labelEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${profile.serverAddress}:${profile.serverPort}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                val bench = serverBenchmarks[profile.id]
                                Text(
                                    text = latencyText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = latencyColor,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onTestSingleLatency(profile) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                                bench?.tlsLatencyMs?.let { tlsMs ->
                                    Text(
                                        text = "TLS ${tlsMs}ms",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = AzadCyan,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                }
                                Row {
                                    IconButton(onClick = { onToggleFavorite(profile) }, modifier = Modifier.size(36.dp)) {
                                        Icon(
                                            imageVector = if (profile.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                            contentDescription = "Favorite",
                                            tint = if (profile.isFavorite) AzadAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { inspectingProfile = profile }, modifier = Modifier.size(36.dp)) {
                                        Icon(
                                            imageVector = Icons.Filled.QrCode2,
                                            contentDescription = copy.showQr,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteProfile(profile) }, modifier = Modifier.size(36.dp)) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = copy.delete,
                                            tint = AzadCoral,
                                            modifier = Modifier.size(18.dp)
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

    // Dialog 1: Import Raw URI / JSON / .conf / Base64
    if (showImportDialog) {
        var rawText by remember { mutableStateOf("") }
        var selectedEco by remember { mutableStateOf(SourceEcosystem.CUSTOM) }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text(copy.addProfile) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        label = { Text("vless://, ss://, Base64, sub://, ssconf://, Sing-Box JSON, .conf") },
                        minLines = 4,
                        maxLines = 7,
                        modifier = Modifier.fillMaxWidth().testTag("import_config_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.primaryClip?.getItemAt(0)?.text?.toString()?.let { rawText = it }
                        }) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(copy.pasteFromClipboard)
                        }
                        OutlinedButton(onClick = {
                            showImportDialog = false
                            filePicker.launch(arrayOf("*/*"))
                        }) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(copy.importFile)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportRaw(rawText, selectedEco)
                        showImportDialog = false
                    },
                    enabled = rawText.isNotBlank(),
                    modifier = Modifier.testTag("import_save_button")
                ) {
                    Text(copy.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text(copy.cancel) }
            }
        )
    }

    // Dialog 2: Add Subscription URL
    if (showSubDialog) {
        var subName by remember { mutableStateOf("") }
        var subUrl by remember { mutableStateOf("") }
        var subEco by remember { mutableStateOf(SourceEcosystem.HIDDIFY) }
        AlertDialog(
            onDismissRequest = { showSubDialog = false },
            title = { Text(copy.addSubscription) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = subName,
                        onValueChange = { subName = it },
                        label = { Text("Name (e.g. Hiddify / Mahsa / Freedom)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = subUrl,
                        onValueChange = { subUrl = it },
                        label = { Text("https://, sub://, ssconf://, sing-box://, hiddify://") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("subscription_url_input")
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(SourceEcosystem.HIDDIFY, SourceEcosystem.MAHSANG, SourceEcosystem.FREEDOM_GUARD).forEach { eco ->
                            FilterChip(
                                selected = subEco == eco,
                                onClick = { subEco = eco },
                                label = { Text(eco.labelEn, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddSubscription(subName, subUrl, subEco)
                        showSubDialog = false
                    },
                    enabled = SubscriptionLinkParser.isSupportedSubscriptionLink(subUrl),
                    modifier = Modifier.testTag("subscription_save_button")
                ) {
                    Text(copy.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubDialog = false }) { Text(copy.cancel) }
            }
        )
    }

    // Dialog 3: Aditya-Shri Shadowsocks + v2ray-plugin Config Builder
    if (showAdityaDialog) {
        var domain by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("443") }
        var password by remember { mutableStateOf("") }
        var wsPath by remember { mutableStateOf("/v2ray") }
        var useTls by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAdityaDialog = false },
            title = { Text("Shadowsocks + v2ray-plugin (aditya-shri/VPN)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        label = { Text("Domain / Host") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter { c -> c.isDigit() } },
                        label = { Text("Port (443)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = wsPath,
                        onValueChange = { wsPath = it },
                        label = { Text("WebSocket Path (/v2ray)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("HTTPS / TLS Camouflage")
                        Switch(checked = useTls, onCheckedChange = { useTls = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val ssUri = UniversalConfigParser.buildAdityaShadowsocksUri(
                            domain = domain,
                            port = port.toIntOrNull() ?: 443,
                            password = password,
                            wsPath = wsPath,
                            useTls = useTls,
                            label = "Aditya-${domain.trim()}"
                        )
                        onImportRaw(ssUri, SourceEcosystem.ADITYA_SS)
                        showAdityaDialog = false
                    },
                    enabled = domain.isNotBlank() && password.isNotBlank()
                ) {
                    Text(copy.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAdityaDialog = false }) { Text(copy.cancel) }
            }
        )
    }

    // Dialog 4: Profile Inspector & QR Code
    inspectingProfile?.let { prof ->
        val qrBitmap: Bitmap? = remember(prof.rawUriOrConfig) {
            UniversalConfigParser.generateQrBitmap(prof.rawUriOrConfig)
        }
        AlertDialog(
            onDismissRequest = { inspectingProfile = null },
            title = { Text(prof.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    qrBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(id = R.string.cd_qr_code),
                            modifier = Modifier
                                .size(200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(androidx.compose.ui.graphics.Color.White)
                                .padding(8.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = prof.singBoxOutboundJson ?: prof.awgConfigText ?: prof.rawUriOrConfig,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("AzadNet Config", prof.rawUriOrConfig))
                    inspectingProfile = null
                }) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(copy.copyUri)
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectingProfile = null }) { Text(copy.cancel) }
            }
        )
    }
}

private fun buildQuotaText(sub: SubscriptionEntity): String? {
    val total = sub.totalBytes ?: return null
    val used = (sub.uploadBytes ?: 0L) + (sub.downloadBytes ?: 0L)
    if (total <= 0L) return null
    val usedGb = used / (1024.0 * 1024.0 * 1024.0)
    val totalGb = total / (1024.0 * 1024.0 * 1024.0)
    return String.format("%.1f / %.1f GB", usedGb, totalGb)
}

@Preview(showBackground = true, name = "Servers Screen")
@Composable
private fun ServersScreenPreview() {
    AzadNetTheme(darkTheme = true) {
        ServersScreen(
            copy = copyForLanguage("fa"),
            isRtl = true,
            profiles = listOf(
                VpnProfileEntity(
                    id = "preview-1",
                    name = "Cloudflare WARP + AmneziaWG",
                    protocol = VpnProtocol.AMNEZIA_WG.name,
                    sourceEcosystem = SourceEcosystem.CLOUDFLARE_WARP.name,
                    serverAddress = "162.159.192.1",
                    serverPort = 2408,
                    rawUriOrConfig = "vpn://preview",
                    countryCode = "CF",
                    latencyMs = 84
                ),
                VpnProfileEntity(
                    id = "preview-2",
                    name = "Hiddify Reality Node",
                    protocol = VpnProtocol.VLESS.name,
                    sourceEcosystem = SourceEcosystem.HIDDIFY.name,
                    serverAddress = "cdn.example.net",
                    serverPort = 443,
                    rawUriOrConfig = "vless://preview",
                    countryCode = "DE",
                    latencyMs = 132
                )
            ),
            subscriptions = emptyList(),
            selectedProfileId = "preview-1",
            isBusy = false,
            onSelectProfile = {},
            onImportRaw = { _, _ -> },
            onAddSubscription = { _, _, _ -> },
            onRefreshSubscription = {},
            onDeleteSubscription = {},
            onTestAllLatency = {},
            onTestSingleLatency = {},
            onToggleFavorite = {},
            onDeleteProfile = {},
            onRegisterWarp = {}
        )
    }
}
