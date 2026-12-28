package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.BridgeStrings
import com.example.core.common.JalaliCalendar
import com.example.core.database.BridgeUserSettings
import com.example.core.model.ConnectionMetrics
import com.example.core.model.DiagnosticEvent
import com.example.ui.LoopbackReport
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBridgeExtras

@Composable
fun DiagnosticsScreen(
    strings: BridgeStrings,
    settings: BridgeUserSettings,
    metrics: ConnectionMetrics,
    events: List<DiagnosticEvent>,
    loopbackReport: LoopbackReport?,
    onBack: () -> Unit,
    onRunLoopback: () -> Unit,
    onExportJson: () -> String,
    onShareReport: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val extras = LocalBridgeExtras.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("diag_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                }
                Text(strings.diagnostics, style = MaterialTheme.typography.headlineSmall)
            }
            Row {
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(onExportJson()))
                        Toast.makeText(
                            context,
                            strings.pick("Sanitized JSON copied", "گزارش پاک‌سازی‌شده کپی شد"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = strings.exportReport)
                }
                IconButton(onClick = onShareReport) {
                    Icon(Icons.Rounded.Share, contentDescription = strings.exportReport)
                }
                IconButton(onClick = onClearLogs) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = strings.pick("Clear logs", "پاک‌کردن لاگ‌ها"))
                }
            }
        }

        // Loopback protocol self-test control
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, extras.semantic.cardBorder)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = strings.pick(
                        "Connection Telemetry · ${strings.roleLabel(settings.role)}",
                        "آمار اتصال · ${strings.roleLabel(settings.role)}"
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "MTU=${metrics.negotiatedMtu}  ·  handshake=${metrics.handshakeCompletedMs ?: "—"}ms  ·  medRTT=${metrics.medianRttMs ?: "—"}ms  ·  p95RTT=${metrics.p95RttMs ?: "—"}ms",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "TX=${metrics.txFrames}  RX=${metrics.rxFrames}  Dropped/Replayed=${metrics.droppedOrReplayedFrames}  LastTax=${metrics.lastErrorTaxonomy.code}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRunLoopback,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("diag_run_loopback_button")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.pick("Loopback Test", "آزمون لوپ‌بک"))
                    }
                    OutlinedButton(
                        onClick = onShareReport,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.pick("Share Log", "اشتراک لاگ"))
                    }
                }
                if (loopbackReport != null) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = (if (loopbackReport.passed) extras.semantic.success else MaterialTheme.colorScheme.error).copy(alpha = 0.14f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (loopbackReport.passed) {
                                    strings.pick("LOOPBACK PASS (local harness, not BLE radio)", "موفق (آزمون محلی، نه رادیوی BLE)")
                                } else {
                                    strings.pick("LOOPBACK FAIL", "ناموفق")
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (loopbackReport.passed) extras.semantic.success else MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = "handshake=${loopbackReport.handshakeMs}ms · ping=${loopbackReport.pingRttMs}ms · replayBlocked=${loopbackReport.replayRejected} · tamperBlocked=${loopbackReport.corruptRejected}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                            Text(
                                text = "FP: ${loopbackReport.fingerprint}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = strings.pick(
                "Sanitized Event Timeline (no phone numbers, SMS, or keys)",
                "خط زمانی رویدادهای پاک‌سازی‌شده (بدون شماره، پیامک یا کلید)"
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (events.isEmpty()) {
                item {
                    FilledTonalButton(onClick = onRunLoopback, modifier = Modifier.fillMaxWidth()) {
                        Text(strings.pick("No events yet — tap to run self-test", "رویدادی ثبت نشده — اجرای خودآزمون"))
                    }
                }
            }
            items(events, key = { it.id }) { ev ->
                val icon = when (ev.severity) {
                    DiagnosticEvent.Severity.INFO -> Icons.Rounded.Info
                    DiagnosticEvent.Severity.WARN -> Icons.Rounded.WarningAmber
                    DiagnosticEvent.Severity.ERROR -> Icons.Rounded.ErrorOutline
                }
                val tint = when (ev.severity) {
                    DiagnosticEvent.Severity.INFO -> MaterialTheme.colorScheme.primary
                    DiagnosticEvent.Severity.WARN -> extras.semantic.warning
                    DiagnosticEvent.Severity.ERROR -> MaterialTheme.colorScheme.error
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extras.semantic.cardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "[${ev.stage}] ${ev.code} · ${ev.role.wireValue.uppercase()}",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = tint
                            )
                            Text(
                                text = ev.message,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = JalaliCalendar.formatTimestamp(
                                    ev.timestampMillis,
                                    settings.language,
                                    settings.calendarSystem,
                                    settings.digitStyle
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}
