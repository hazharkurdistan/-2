package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.BridgeStrings
import com.example.core.common.JalaliCalendar
import com.example.core.common.TextNormalizer
import com.example.core.database.BridgeUserSettings
import com.example.core.model.ConnectionMetrics
import com.example.core.model.ConnectionState
import com.example.core.model.DeviceCapabilitiesReport
import com.example.core.model.PairedDevice
import com.example.core.protocol.BridgeUuids
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBridgeExtras

@Composable
fun BridgeHubScreen(
    strings: BridgeStrings,
    settings: BridgeUserSettings,
    capabilities: DeviceCapabilitiesReport,
    connectionState: ConnectionState,
    metrics: ConnectionMetrics,
    pairedDevices: List<PairedDevice>,
    onOpenPairing: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenTechnician: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenBackup: () -> Unit,
    onRetry: () -> Unit,
    onRunLoopback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extras = LocalBridgeExtras.current
    val stateColor by animateColorAsState(
        targetValue = when (connectionState) {
            ConnectionState.CONNECTED -> extras.semantic.success
            ConnectionState.ERROR -> MaterialTheme.colorScheme.error
            ConnectionState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.primary
        },
        label = "connStateColor"
    )
    val nowFormatted = JalaliCalendar.formatTimestamp(
        timestampMillis = System.currentTimeMillis(),
        language = settings.language,
        calendarSystem = settings.calendarSystem,
        digitStyle = settings.digitStyle,
        includeTime = false
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = extras.spacingUnit, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = strings.appName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${strings.roleLabel(settings.role)}  ·  $nowFormatted",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onOpenThemes,
                    modifier = Modifier.testTag("hub_themes_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = strings.themes,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("hub_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = strings.settings,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Hero Connection Status Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, stateColor.copy(alpha = 0.45f)),
            tonalElevation = 2.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                extras.semantic.heroStart,
                                extras.semantic.heroEnd.copy(alpha = 0.72f)
                            )
                        )
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(stateColor.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when {
                                        !capabilities.isBluetoothEnabled -> Icons.Rounded.BluetoothDisabled
                                        connectionState == ConnectionState.CONNECTED -> Icons.Rounded.BluetoothConnected
                                        else -> Icons.Rounded.BluetoothSearching
                                    },
                                    contentDescription = strings.connectionStateLabel(connectionState),
                                    tint = stateColor,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = strings.connectionStateLabel(connectionState),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = androidx.compose.ui.graphics.Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${metrics.activeTransport.wireValue.uppercase()} · MTU ${TextNormalizer.formatNumber(metrics.negotiatedMtu, settings.digitStyle)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f),
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                            }
                        }

                        IconButton(
                            onClick = onRetry,
                            modifier = Modifier.testTag("hub_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = strings.retryConnection,
                                tint = androidx.compose.ui.graphics.Color.White
                            )
                        }
                    }

                    // Key live telemetry pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniMetricPill(
                            label = strings.pick("Paired", "جفت‌شده"),
                            value = "${TextNormalizer.formatNumber(pairedDevices.size, settings.digitStyle)}/${TextNormalizer.formatNumber(8, settings.digitStyle)}",
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricPill(
                            label = strings.pick("Median RTT", "میانه تاخیر"),
                            value = metrics.medianRttMs?.let { "${TextNormalizer.formatNumber(it, settings.digitStyle)} ms" } ?: "—",
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricPill(
                            label = strings.pick("TX / RX", "ارسال/دریافت"),
                            value = "${TextNormalizer.formatNumber(metrics.txFrames, settings.digitStyle)}/${TextNormalizer.formatNumber(metrics.rxFrames, settings.digitStyle)}",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onOpenPairing,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hub_pair_button")
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.pairNow)
                        }
                        FilledTonalButton(
                            onClick = onRunLoopback,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hub_loopback_button")
                        ) {
                            Text(strings.pick("Self-Test", "خودآزمون"))
                        }
                    }
                }
            }
        }

        // Canonical Service UUID badge
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, extras.semantic.cardBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = strings.pick("Canonical Service UUID · ${BridgeUuids.PROTOCOL_IDENTIFIER}", "شناسه یکتای سرویس · ${BridgeUuids.PROTOCOL_IDENTIFIER}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = BridgeUuids.SERVICE_UUID_STRING,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Quick Tools Grid (2x2)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HubActionTile(
                title = strings.diagnostics,
                subtitle = strings.pick("Logs, MTU, RTT & Export", "لاگ‌ها، تاخیر و خروجی"),
                icon = Icons.Rounded.Troubleshoot,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_diagnostics"),
                onClick = onOpenDiagnostics
            )
            HubActionTile(
                title = strings.aiTechnician,
                subtitle = strings.pick("Offline health check", "بررسی سلامت آفلاین"),
                icon = Icons.Rounded.AutoAwesome,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_ai_tech"),
                onClick = onOpenTechnician
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HubActionTile(
                title = strings.permissions,
                subtitle = strings.pick("API-aware checklist", "چک‌لیست مجوزها"),
                icon = Icons.Rounded.CheckCircle,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_permissions"),
                onClick = onOpenPermissions
            )
            HubActionTile(
                title = strings.backup,
                subtitle = strings.pick("SAF encrypted archive", "پشتیبان‌گیری رمزنگاری‌شده"),
                icon = Icons.Rounded.Backup,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tile_backup"),
                onClick = onOpenBackup
            )
        }

        // Honest P1 Physical Gate Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = extras.semantic.warning.copy(alpha = 0.1f)
            ),
            border = BorderStroke(1.dp, extras.semantic.warning.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = extras.semantic.warning,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = strings.pick(
                            "P1 Gate: Awaiting 2-Physical-Phone Acceptance",
                            "دروازه فاز ۱: نیازمند آزمون روی دو گوشی واقعی"
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.pick(
                            "Real BLE advertising, GATT server/client, P-256 ECDH, AES-256-GCM, and QR pairing are implemented. P2–P10 start after two-phone verification.",
                            "سرور/کلاینت واقعی BLE، رمزنگاری P-256/AES-256-GCM و جفت‌سازی QR پیاده‌سازی شده‌اند. فازهای بعدی پس از تأیید دو گوشی آغاز می‌شوند."
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Emergency call reminder
        Text(
            text = strings.emergencyNotice,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MiniMetricPill(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.25f))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.72f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = androidx.compose.ui.graphics.Color.White,
            fontFamily = JetBrainsMonoFontFamily
        )
    }
}

@Composable
private fun HubActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extras = LocalBridgeExtras.current
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, extras.semantic.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
