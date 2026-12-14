package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.UserSettings
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConnectionOrigin
import com.example.data.model.ConnectionVerificationReport
import com.example.data.model.EgressIpInfo
import com.example.data.model.QuickVpnPreset
import com.example.data.model.VpnConnectionState
import com.example.ui.AppCopy
import com.example.ui.components.ConnectionVerificationCard
import com.example.ui.copyForLanguage
import com.example.ui.theme.AzadAmber
import com.example.ui.theme.AzadCoral
import com.example.ui.theme.AzadCyan
import com.example.ui.theme.AzadEmerald
import com.example.ui.theme.AzadNetTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SadafAccentBlue
import com.example.ui.theme.SadafDisplayDark
import com.example.ui.theme.SadafOuterBezel
import com.example.ui.theme.ToksaCardSurface
import com.example.ui.theme.ToksaDeepNavy
import com.example.ui.theme.ToksaNeonLime
import com.example.ui.theme.VerdeDeepForest
import com.example.ui.theme.VerdeEmeraldGlow
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class QuickCountryOption(
    val code: String,
    val flagEmoji: String,
    val labelEn: String,
    val labelFa: String
)

private val QUICK_COUNTRIES = listOf(
    QuickCountryOption("AUTO", "\uD83C\uDF10", "Auto Fastest", "خودکار (سریع‌ترین)"),
    QuickCountryOption("US", "\uD83C\uDDFA\uD83C\uDDF8", "ServerUSA", "آمریکا (ServerUSA)"),
    QuickCountryOption("JP", "\uD83C\uDDEF\uD83C\uDDF5", "ServerJP", "ژاپن (ServerJP)"),
    QuickCountryOption("KR", "\uD83C\uDDF0\uD83C\uDDF7", "ServerKR", "کره جنوبی (ServerKR)"),
    QuickCountryOption("DE", "\uD83C\uDDE9\uD83C\uDDEA", "ServerDE", "آلمان (ServerDE)"),
    QuickCountryOption("NL", "\uD83C\uDDF3\uD83C\uDDF1", "ServerNL", "هلند (ServerNL)"),
    QuickCountryOption("CF", "\u2601\uFE0F", "WARP Cloudflare", "کلودفلر WARP")
)

@Composable
fun QuickVpnScreen(
    copy: AppCopy,
    settings: UserSettings,
    selectedProfile: VpnProfileEntity?,
    connectionState: VpnConnectionState,
    egressIpInfo: EgressIpInfo?,
    onSelectPreset: (QuickVpnPreset) -> Unit,
    onSelectCountry: (String) -> Unit,
    onToggleQuickConnect: () -> Unit,
    onDisconnectActive: () -> Unit = {},
    onRefreshIp: () -> Unit,
    verificationReport: ConnectionVerificationReport? = null,
    isVerifyingConnection: Boolean = false,
    onVerifyConnection: () -> Unit = {}
) {
    val activePreset = settings.quickVpnPreset
    val currentPresetOrigin = when (activePreset) {
        QuickVpnPreset.SADAF -> ConnectionOrigin.SADAF
        QuickVpnPreset.TOKSA_ROKSA -> ConnectionOrigin.TOKSA_ROKSA
        QuickVpnPreset.VERDE -> ConnectionOrigin.VERDE
    }
    val activeOrigin = when (connectionState) {
        is VpnConnectionState.Connected -> connectionState.origin
        is VpnConnectionState.Connecting -> connectionState.origin
        else -> null
    }
    val otherActiveOrigin = activeOrigin?.takeIf { it != currentPresetOrigin }
    val scopedState: VpnConnectionState = when (connectionState) {
        is VpnConnectionState.Connected -> if (connectionState.origin == currentPresetOrigin) connectionState else VpnConnectionState.Disconnected
        is VpnConnectionState.Connecting -> if (connectionState.origin == currentPresetOrigin) connectionState else VpnConnectionState.Disconnected
        is VpnConnectionState.Error -> if (connectionState.origin == null || connectionState.origin == currentPresetOrigin) connectionState else VpnConnectionState.Disconnected
        is VpnConnectionState.Disconnected -> VpnConnectionState.Disconnected
    }

    val isConnected = scopedState is VpnConnectionState.Connected
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isConnected) {
        while (isConnected) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    LaunchedEffect(Unit) {
        if (egressIpInfo == null) {
            onRefreshIp()
        }
    }

    val elapsedSec = if (scopedState is VpnConnectionState.Connected) {
        ((nowMs - scopedState.startedAtMs) / 1000L).coerceAtLeast(0L)
    } else 0L

    val screenBg = when (activePreset) {
        QuickVpnPreset.SADAF -> Brush.verticalGradient(
            listOf(Color(0xFF1D2633), Color(0xFF0E1520))
        )
        QuickVpnPreset.TOKSA_ROKSA -> Brush.verticalGradient(
            listOf(ToksaDeepNavy, Color(0xFF090A1C))
        )
        QuickVpnPreset.VERDE -> Brush.verticalGradient(
            listOf(VerdeDeepForest, Color(0xFF04110D))
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .testTag("quick_vpn_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Mode Switcher Header (Sadaf / Toksa-Roksa / Verde)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = copy.quickVpnHeader,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickVpnPreset.entries.forEach { preset ->
                            val selected = preset == activePreset
                            val pillColor = when {
                                !selected -> Color.White.copy(alpha = 0.07f)
                                preset == QuickVpnPreset.SADAF -> SadafAccentBlue
                                preset == QuickVpnPreset.TOKSA_ROKSA -> ToksaNeonLime
                                else -> VerdeEmeraldGlow
                            }
                            val textColor = when {
                                !selected -> Color.White.copy(alpha = 0.78f)
                                preset == QuickVpnPreset.TOKSA_ROKSA -> Color(0xFF0A1405)
                                else -> Color.White
                            }
                            val tag = when (preset) {
                                QuickVpnPreset.SADAF -> "preset_sadaf"
                                QuickVpnPreset.TOKSA_ROKSA -> "preset_toksa"
                                QuickVpnPreset.VERDE -> "preset_verde"
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = pillColor,
                                border = if (!selected) BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectPreset(preset) }
                                    .testTag(tag)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = when (preset) {
                                        QuickVpnPreset.SADAF -> "Sadaf VPN"
                                        QuickVpnPreset.TOKSA_ROKSA -> "Toksa / Roksa"
                                        QuickVpnPreset.VERDE -> "Verde VPN"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = textColor,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Active-mode isolation banner when another mode owns the VPN tunnel
            if (otherActiveOrigin != null) {
                item {
                    val activeName = if (copy.isRtl) otherActiveOrigin.titleFa else otherActiveOrigin.titleEn
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AzadAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AzadAmber.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("other_mode_active_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${copy.otherModeActivePrefix} $activeName",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AzadAmber
                                )
                                Text(
                                    text = copy.otherModeActiveHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = AzadCoral.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, AzadCoral.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onDisconnectActive)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = copy.stopActiveTunnel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AzadCoral,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Preset-Specific Interactive Experience
            item {
                when (activePreset) {
                    QuickVpnPreset.SADAF -> SadafModeContent(
                        copy = copy,
                        connectionState = scopedState,
                        elapsedSec = elapsedSec,
                        selectedProfile = selectedProfile,
                        egressIpInfo = egressIpInfo,
                        onToggleConnect = onToggleQuickConnect
                    )
                    QuickVpnPreset.TOKSA_ROKSA -> ToksaRoksaModeContent(
                        copy = copy,
                        settings = settings,
                        connectionState = scopedState,
                        elapsedSec = elapsedSec,
                        egressIpInfo = egressIpInfo,
                        onSelectCountry = onSelectCountry,
                        onToggleConnect = onToggleQuickConnect,
                        onRefreshIp = onRefreshIp
                    )
                    QuickVpnPreset.VERDE -> VerdeModeContent(
                        copy = copy,
                        connectionState = scopedState,
                        elapsedSec = elapsedSec,
                        selectedProfile = selectedProfile,
                        egressIpInfo = egressIpInfo,
                        onToggleConnect = onToggleQuickConnect
                    )
                }
            }

            // Scoped Post-Connection Bypass Verifier (only shown when this preset owns the active VPN tunnel)
            if (scopedState is VpnConnectionState.Connected && verificationReport != null) {
                item {
                    ConnectionVerificationCard(
                        copy = copy,
                        report = verificationReport,
                        isVerifying = isVerifyingConnection,
                        onReverify = onVerifyConnection,
                        forceDarkSurface = true
                    )
                }
            }

            // Connection Architecture Explanation Card
            item {
                val subtitle = if (copy.isRtl) activePreset.subtitleFa else activePreset.subtitleEn
                val hint = if (copy.isRtl) activePreset.methodHintFa else activePreset.methodHintEn
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                tint = when (activePreset) {
                                    QuickVpnPreset.SADAF -> SadafAccentBlue
                                    QuickVpnPreset.TOKSA_ROKSA -> ToksaNeonLime
                                    QuickVpnPreset.VERDE -> VerdeEmeraldGlow
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "${activePreset.brandTitle} — ${copy.aboutPresetTitle}",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                        if (selectedProfile != null) {
                            Text(
                                text = "${selectedProfile.name} (${selectedProfile.protocolEnum().displayName} • ${selectedProfile.serverAddress}:${selectedProfile.serverPort})",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = AzadCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SadafModeContent(
    copy: AppCopy,
    connectionState: VpnConnectionState,
    elapsedSec: Long,
    selectedProfile: VpnProfileEntity?,
    egressIpInfo: EgressIpInfo?,
    onToggleConnect: () -> Unit
) {
    val isConnected = connectionState is VpnConnectionState.Connected
    val isConnecting = connectionState is VpnConnectionState.Connecting

    val accentColor by animateColorAsState(
        targetValue = when (connectionState) {
            is VpnConnectionState.Connected -> AzadEmerald
            is VpnConnectionState.Connecting -> AzadAmber
            is VpnConnectionState.Error -> AzadCoral
            is VpnConnectionState.Disconnected -> SadafAccentBlue
        },
        label = "sadaf_accent"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Brand Header with Shell-Fan Emblem
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Canvas(modifier = Modifier.size(28.dp)) {
                val origin = Offset(size.width * 0.2f, size.height * 0.85f)
                val radii = listOf(0.85f, 0.82f, 0.78f, 0.74f)
                val angles = listOf(-80f, -55f, -30f, -6f)
                radii.indices.forEach { i ->
                    drawArc(
                        color = if (i % 2 == 0) SadafAccentBlue else Color(0xFF6BA4FF),
                        startAngle = angles[i] - 18f,
                        sweepAngle = 16f,
                        useCenter = true,
                        topLeft = Offset(origin.x - size.width * radii[i], origin.y - size.height * radii[i]),
                        size = androidx.compose.ui.geometry.Size(size.width * radii[i] * 1.8f, size.height * radii[i] * 1.8f)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Sadaf VPN",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }

        // Sculpted Slate Bezel + Dotted World-Map LCD Display (Inspired by Sadaf Screenshot)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = SadafOuterBezel.copy(alpha = 0.24f),
            border = BorderStroke(2.dp, SadafOuterBezel.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(SadafDisplayDark)
                ) {
                    // Dotted world-map matrix background
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stepX = size.width / 22f
                        val stepY = size.height / 11f
                        for (ix in 1..21) {
                            for (iy in 1..10) {
                                val nx = ix / 22f
                                val ny = iy / 11f
                                // Stylized continent dot cluster mask
                                val inCluster = (nx in 0.14f..0.34f && ny in 0.22f..0.78f) ||
                                    (nx in 0.44f..0.85f && ny in 0.18f..0.72f) ||
                                    (nx in 0.72f..0.88f && ny in 0.65f..0.88f)
                                drawCircle(
                                    color = if (inCluster) Color.White.copy(alpha = 0.11f) else Color.White.copy(alpha = 0.03f),
                                    radius = if (inCluster) 2.2f else 1.2f,
                                    center = Offset(ix * stepX, iy * stepY)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                            )
                            Text(
                                text = when (connectionState) {
                                    is VpnConnectionState.Connected -> "CONNECTED • ${connectionState.protocolLabel.uppercase()}"
                                    is VpnConnectionState.Connecting -> "CONNECTING..."
                                    is VpnConnectionState.Error -> "CONNECTION FAILED"
                                    is VpnConnectionState.Disconnected -> "NOT CONNECTED"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(
                                    letterSpacing = 1.5.sp,
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = if (isConnected) AzadEmerald else Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = formatChronometer(elapsedSec),
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Light,
                                letterSpacing = 2.sp
                            ),
                            color = if (isConnected) Color.White else Color.White.copy(alpha = 0.42f)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when (connectionState) {
                                    is VpnConnectionState.Connecting -> connectionState.connectingPhase
                                    is VpnConnectionState.Error -> connectionState.message
                                    is VpnConnectionState.Connected -> selectedProfile?.name ?: "Seamless VpnService"
                                    is VpnConnectionState.Disconnected -> copy.tapToConnect
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (connectionState is VpnConnectionState.Error) AzadCoral else Color.White.copy(alpha = 0.68f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (egressIpInfo != null) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = egressIpInfo.ip,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = AzadCyan
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Curved Precision Tick-Mark Dial + Central Start/Stop Orb
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(180.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val outerR = size.minDimension * 0.46f
                        val tickCount = 36
                        for (i in 0 until tickCount) {
                            val angleRad = (i * (360f / tickCount)) * (PI / 180.0)
                            val activeTick = isConnected || (isConnecting && i % 2 == 0)
                            val start = Offset(
                                (center.x + (outerR - 10f) * cos(angleRad)).toFloat(),
                                (center.y + (outerR - 10f) * sin(angleRad)).toFloat()
                            )
                            val end = Offset(
                                (center.x + outerR * cos(angleRad)).toFloat(),
                                (center.y + outerR * sin(angleRad)).toFloat()
                            )
                            drawLine(
                                color = if (activeTick) accentColor else Color.White.copy(alpha = 0.25f),
                                start = start,
                                end = end,
                                strokeWidth = if (i % 3 == 0) 4f else 2f,
                                cap = StrokeCap.Round
                            )
                        }
                        drawCircle(
                            color = accentColor.copy(alpha = 0.35f),
                            radius = outerR - 18f,
                            center = center,
                            style = Stroke(width = 3f)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (isConnected) accentColor else Color(0xFF1A2538),
                        shadowElevation = 10.dp,
                        border = BorderStroke(2.5.dp, accentColor),
                        modifier = Modifier
                            .size(116.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleConnect)
                            .testTag("quick_vpn_connect_button")
                            .minimumInteractiveComponentSize()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    color = accentColor,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(34.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.PowerSettingsNew,
                                    contentDescription = copy.tapToConnect,
                                    tint = if (isConnected) Color(0xFF041E14) else Color.White,
                                    modifier = Modifier.size(38.dp)
                                )
                                Text(
                                    text = if (isConnected) "STOP" else "START",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isConnected) Color(0xFF041E14) else Color.White.copy(alpha = 0.88f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToksaRoksaModeContent(
    copy: AppCopy,
    settings: UserSettings,
    connectionState: VpnConnectionState,
    elapsedSec: Long,
    egressIpInfo: EgressIpInfo?,
    onSelectCountry: (String) -> Unit,
    onToggleConnect: () -> Unit,
    onRefreshIp: () -> Unit
) {
    val isConnected = connectionState is VpnConnectionState.Connected
    val isConnecting = connectionState is VpnConnectionState.Connecting
    var countryMenuExpanded by remember { mutableStateOf(false) }

    val selectedCountry = QUICK_COUNTRIES.firstOrNull {
        it.code.equals(settings.quickVpnCountry, ignoreCase = true)
    } ?: QUICK_COUNTRIES.first()

    val infiniteTransition = rememberInfiniteTransition(label = "toksa_radar")
    val radarPulse by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Reverse),
        label = "radar_pulse"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top 2-Column Live Telemetry Cards: CURRENT IP | Status (Inspired by Roksa Screenshot)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ToksaCardSurface,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onRefreshIp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = copy.currentIpLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = AzadCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = copy.checkEgressIp,
                            tint = AzadCyan,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = egressIpInfo?.ip ?: "---.---.---.---",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ToksaCardSurface,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = copy.statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = AzadCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (connectionState) {
                            is VpnConnectionState.Connected -> "Connected"
                            is VpnConnectionState.Connecting -> "Connecting..."
                            is VpnConnectionState.Error -> "Failed"
                            is VpnConnectionState.Disconnected -> "Disconnected"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = when (connectionState) {
                            is VpnConnectionState.Connected -> ToksaNeonLime
                            is VpnConnectionState.Connecting -> AzadAmber
                            is VpnConnectionState.Error -> AzadCoral
                            is VpnConnectionState.Disconnected -> Color.White.copy(alpha = 0.72f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (connectionState is VpnConnectionState.Connecting && connectionState.connectingPhase.isNotBlank()) {
            Text(
                text = connectionState.connectingPhase,
                style = MaterialTheme.typography.bodySmall,
                color = AzadAmber,
                textAlign = TextAlign.Center
            )
        } else if (connectionState is VpnConnectionState.Error) {
            Text(
                text = connectionState.message,
                style = MaterialTheme.typography.bodySmall,
                color = AzadCoral,
                textAlign = TextAlign.Center
            )
        }

        // World Radar Map + Neon-Lime Circular Power/Stop Button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                // World-map coordinate ping dots
                val dots = listOf(
                    Offset(0.18f, 0.36f), Offset(0.24f, 0.56f), Offset(0.32f, 0.68f),
                    Offset(0.48f, 0.32f), Offset(0.55f, 0.48f), Offset(0.66f, 0.36f),
                    Offset(0.76f, 0.44f), Offset(0.82f, 0.68f)
                )
                dots.forEach { norm ->
                    val pt = Offset(size.width * norm.x, size.height * norm.y)
                    drawCircle(color = Color.White.copy(alpha = 0.14f), radius = 14f, center = pt)
                    drawCircle(color = AzadCyan.copy(alpha = 0.38f), radius = 5f, center = pt)
                }
                drawCircle(
                    color = (if (isConnected) ToksaNeonLime else AzadCyan).copy(alpha = 0.14f),
                    radius = 86.dp.toPx() * radarPulse,
                    center = c,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            Surface(
                shape = CircleShape,
                color = when {
                    isConnected -> ToksaNeonLime
                    isConnecting -> AzadAmber
                    else -> ToksaCardSurface
                },
                shadowElevation = 16.dp,
                border = BorderStroke(
                    3.dp,
                    when {
                        isConnected -> ToksaNeonLime.copy(alpha = 0.85f)
                        isConnecting -> AzadAmber
                        else -> ToksaNeonLime.copy(alpha = 0.55f)
                    }
                ),
                modifier = Modifier
                    .size(134.dp)
                    .scale(if (isConnected) 1.03f else 1f)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleConnect)
                    .testTag("quick_vpn_connect_button")
                    .minimumInteractiveComponentSize()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(
                            color = Color(0xFF0A1405),
                            strokeWidth = 3.5.dp,
                            modifier = Modifier.size(40.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PowerSettingsNew,
                            contentDescription = copy.tapToConnect,
                            tint = if (isConnected) Color(0xFF0B1405) else ToksaNeonLime,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (isConnected) "Stop" else "Connect",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isConnected) Color(0xFF0B1405) else Color.White
                        )
                    }
                }
            }
        }

        // Country Flag + Dropdown Selector (ServerUSA / ServerJP / ServerDE / WARP CF)
        ExposedDropdownMenuBox(
            expanded = countryMenuExpanded,
            onExpandedChange = { countryMenuExpanded = !countryMenuExpanded },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = "${selectedCountry.flagEmoji}  ${if (copy.isRtl) selectedCountry.labelFa else selectedCountry.labelEn}",
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = { Text(copy.countryRegionLabel) },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = countryMenuExpanded)
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = ToksaCardSurface,
                    unfocusedContainerColor = ToksaCardSurface,
                    focusedBorderColor = ToksaNeonLime,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                    focusedLabelColor = ToksaNeonLime,
                    unfocusedLabelColor = Color.White.copy(alpha = 0.7f)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                    .testTag("quick_country_dropdown")
            )

            ExposedDropdownMenu(
                expanded = countryMenuExpanded,
                onDismissRequest = { countryMenuExpanded = false }
            ) {
                QUICK_COUNTRIES.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text("${option.flagEmoji}  ${if (copy.isRtl) option.labelFa else option.labelEn}")
                        },
                        onClick = {
                            countryMenuExpanded = false
                            onSelectCountry(option.code)
                        }
                    )
                }
            }
        }

        // Bottom Session Sheet Card (Uptime + Unlimited Free without Ads)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = copy.sessionTimeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF475569)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.HourglassTop,
                        contentDescription = null,
                        tint = Color(0xFF0F172A),
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = formatChronometer(elapsedSec),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color(0xFF0F172A)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFE2E8F0)
                ) {
                    Text(
                        text = copy.unlimitedFreeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF0F172A),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VerdeModeContent(
    copy: AppCopy,
    connectionState: VpnConnectionState,
    elapsedSec: Long,
    selectedProfile: VpnProfileEntity?,
    egressIpInfo: EgressIpInfo?,
    onToggleConnect: () -> Unit
) {
    val isConnected = connectionState is VpnConnectionState.Connected
    val isConnecting = connectionState is VpnConnectionState.Connecting

    val infiniteTransition = rememberInfiniteTransition(label = "verde_ring")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "verde_pulse"
    )

    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0C271F)),
        border = BorderStroke(1.dp, VerdeEmeraldGlow.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = VerdeEmeraldGlow,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Verde VPN • Encrypted Guard",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VerdeFeatureBadge(
                    label = "Global Tunnel",
                    icon = Icons.Filled.Public,
                    active = isConnected,
                    modifier = Modifier.weight(1f)
                )
                VerdeFeatureBadge(
                    label = "DoH Leak Lock",
                    icon = Icons.Filled.Dns,
                    active = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(164.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(150.dp)
                        .scale(if (isConnected || isConnecting) pulse else 1f)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    VerdeEmeraldGlow.copy(alpha = 0.28f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Surface(
                    shape = CircleShape,
                    color = when {
                        isConnected -> VerdeEmeraldGlow
                        isConnecting -> AzadAmber
                        else -> Color(0xFF12392E)
                    },
                    border = BorderStroke(2.5.dp, VerdeEmeraldGlow),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .size(118.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleConnect)
                        .testTag("quick_vpn_connect_button")
                        .minimumInteractiveComponentSize()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                color = Color(0xFF041D15),
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(36.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = copy.tapToConnect,
                                tint = if (isConnected) Color(0xFF041D15) else VerdeEmeraldGlow,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = if (isConnected) formatChronometer(elapsedSec) else "PROTECT",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = if (isConnected) Color(0xFF041D15) else Color.White
                            )
                        }
                    }
                }
            }

            Text(
                text = when (connectionState) {
                    is VpnConnectionState.Connected -> "${copy.statusConnected} • ${egressIpInfo?.ip ?: selectedProfile?.serverAddress ?: ""}"
                    is VpnConnectionState.Connecting -> connectionState.connectingPhase.ifBlank { copy.statusConnecting }
                    is VpnConnectionState.Error -> connectionState.message
                    is VpnConnectionState.Disconnected -> copy.tapToConnect
                },
                style = MaterialTheme.typography.bodySmall,
                color = when (connectionState) {
                    is VpnConnectionState.Connected -> VerdeEmeraldGlow
                    is VpnConnectionState.Connecting -> AzadAmber
                    is VpnConnectionState.Error -> AzadCoral
                    is VpnConnectionState.Disconnected -> Color.White.copy(alpha = 0.78f)
                },
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun VerdeFeatureBadge(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) VerdeEmeraldGlow.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, if (active) VerdeEmeraldGlow.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.1f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (active) Icons.Filled.CheckCircle else icon,
                contentDescription = null,
                tint = if (active) VerdeEmeraldGlow else Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatChronometer(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return String.format("%02d:%02d:%02d", h, m, s)
}

@Preview(showBackground = true, name = "Quick VPN - Sadaf Mode")
@Composable
private fun QuickVpnSadafPreview() {
    AzadNetTheme(darkTheme = true) {
        QuickVpnScreen(
            copy = copyForLanguage("en"),
            settings = UserSettings(quickVpnPreset = QuickVpnPreset.SADAF, language = "en"),
            selectedProfile = null,
            connectionState = VpnConnectionState.Disconnected,
            egressIpInfo = null,
            onSelectPreset = {},
            onSelectCountry = {},
            onToggleQuickConnect = {},
            onRefreshIp = {}
        )
    }
}

@Preview(showBackground = true, name = "Quick VPN - Toksa/Roksa Mode")
@Composable
private fun QuickVpnToksaPreview() {
    AzadNetTheme(darkTheme = true) {
        QuickVpnScreen(
            copy = copyForLanguage("en"),
            settings = UserSettings(quickVpnPreset = QuickVpnPreset.TOKSA_ROKSA, quickVpnCountry = "US", language = "en"),
            selectedProfile = null,
            connectionState = VpnConnectionState.Connected(
                profileId = "vg_us",
                profileName = "ServerUSA",
                protocolLabel = "OpenVPN / SoftEther",
                engineType = com.example.data.model.TunnelEngineType.OPENVPN,
                startedAtMs = System.currentTimeMillis() - 125_000L
            ),
            egressIpInfo = EgressIpInfo(ip = "159.65.46.175", country = "United States", isp = "SoftEther", city = "New York"),
            onSelectPreset = {},
            onSelectCountry = {},
            onToggleQuickConnect = {},
            onRefreshIp = {}
        )
    }
}

@Preview(showBackground = true, name = "Quick VPN - Verde Mode")
@Composable
private fun QuickVpnVerdePreview() {
    AzadNetTheme(darkTheme = true) {
        QuickVpnScreen(
            copy = copyForLanguage("fa"),
            settings = UserSettings(quickVpnPreset = QuickVpnPreset.VERDE, language = "fa"),
            selectedProfile = null,
            connectionState = VpnConnectionState.Connecting(
                profileId = "warp1",
                profileName = "Verde Guard",
                engineType = com.example.data.model.TunnelEngineType.AMNEZIA_WG,
                connectingPhase = "در حال تبادل کلیدهای رمزنگاری..."
            ),
            egressIpInfo = null,
            onSelectPreset = {},
            onSelectCountry = {},
            onToggleQuickConnect = {},
            onRefreshIp = {}
        )
    }
}
