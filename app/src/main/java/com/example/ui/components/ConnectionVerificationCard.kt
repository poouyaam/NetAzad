package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ConnectionVerificationReport
import com.example.data.model.VerificationOverallStatus
import com.example.ui.AppCopy
import com.example.ui.theme.AzadAmber
import com.example.ui.theme.AzadCoral
import com.example.ui.theme.AzadCyan
import com.example.ui.theme.AzadEmerald
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionVerificationCard(
    copy: AppCopy,
    report: ConnectionVerificationReport,
    isVerifying: Boolean,
    onReverify: () -> Unit,
    modifier: Modifier = Modifier,
    forceDarkSurface: Boolean = false
) {
    val accentColor = when (report.status) {
        VerificationOverallStatus.CHECKING -> AzadAmber
        VerificationOverallStatus.VERIFIED_UNFILTERED -> AzadEmerald
        VerificationOverallStatus.PARTIAL_ACCESS -> AzadAmber
        VerificationOverallStatus.FAILED -> AzadCoral
    }

    val containerColor = if (forceDarkSurface) {
        Color(0xFF111C2D)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val subSurfaceColor = if (forceDarkSurface) {
        Color.White.copy(alpha = 0.06f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    }
    val primaryTextColor = if (forceDarkSurface) {
        Color.White
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryTextColor = if (forceDarkSurface) {
        Color.White.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("post_connection_verifier_card"),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.48f)),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: status icon, title, and Re-Verify button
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
                        shape = CircleShape,
                        color = accentColor.copy(alpha = 0.16f)
                    ) {
                        if (isVerifying || report.status == VerificationOverallStatus.CHECKING) {
                            CircularProgressIndicator(
                                color = accentColor,
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = when (report.status) {
                                    VerificationOverallStatus.VERIFIED_UNFILTERED -> Icons.Filled.VerifiedUser
                                    VerificationOverallStatus.PARTIAL_ACCESS -> Icons.Filled.WarningAmber
                                    VerificationOverallStatus.FAILED -> Icons.Filled.GppBad
                                    VerificationOverallStatus.CHECKING -> Icons.Filled.Timer
                                },
                                contentDescription = copy.verifierTitle,
                                tint = accentColor,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(18.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = copy.verifierTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = report.summaryMessage.ifBlank { copy.verifierChecking },
                            style = MaterialTheme.typography.bodySmall,
                            color = accentColor
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                OutlinedButton(
                    onClick = onReverify,
                    enabled = !isVerifying,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor),
                    modifier = Modifier
                        .testTag("verify_connection_button")
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = copy.verifierReverify,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = copy.verifierReverify,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
            }

            // Live metrics chips (HTTP delay, Download Mbps, Egress IP/Country)
            if (report.tunnelLatencyMs != null || report.downloadMbps != null || !report.egressIp.isNullOrBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    report.tunnelLatencyMs?.let { rtt ->
                        MetricPill(
                            icon = Icons.Filled.Timer,
                            text = "${rtt} ms",
                            tint = if (rtt < 500) AzadEmerald else AzadAmber,
                            backgroundColor = subSurfaceColor
                        )
                    }
                    report.downloadMbps?.let { mbps ->
                        MetricPill(
                            icon = Icons.Filled.Speed,
                            text = String.format("%.1f Mbps", mbps),
                            tint = AzadCyan,
                            backgroundColor = subSurfaceColor
                        )
                    }
                    report.egressIp?.takeIf { it.isNotBlank() }?.let { ip ->
                        val countrySuffix = report.egressCountry?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                        MetricPill(
                            icon = Icons.Filled.Public,
                            text = "$ip$countrySuffix",
                            tint = primaryTextColor,
                            backgroundColor = subSurfaceColor
                        )
                    }
                }
            }

            // Individual bypass & reachability checks
            if (report.checks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    report.checks.forEach { check ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = subSurfaceColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("verification_check_${check.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (check.passed) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                                        contentDescription = null,
                                        tint = if (check.passed) AzadEmerald else AzadCoral,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (copy.isRtl) check.labelFa else check.labelEn,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (check.latencyMs != null) {
                                        Text(
                                            text = "${check.latencyMs}ms",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = if (check.passed) AzadEmerald else secondaryTextColor
                                        )
                                    }
                                    if (check.detail.isNotBlank()) {
                                        Text(
                                            text = check.detail,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = secondaryTextColor,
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
        }
    }
}

@Composable
private fun MetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color,
    backgroundColor: Color
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = backgroundColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                fontWeight = FontWeight.SemiBold,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
