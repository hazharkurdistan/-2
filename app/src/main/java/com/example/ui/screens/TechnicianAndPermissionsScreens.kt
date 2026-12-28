package com.example.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.BridgeStrings
import com.example.core.model.DeviceCapabilitiesReport
import com.example.core.model.DeviceRole
import com.example.core.model.PermissionState
import com.example.feature.diagnostics.HealthCheckResult
import com.example.feature.diagnostics.TechnicianDiagnosis
import com.example.feature.permissions.PermissionCenterBuilder
import com.example.feature.permissions.PermissionItem
import com.example.transport.bluetooth.BleCapabilityDetector
import com.example.ui.theme.LocalBridgeExtras

@Composable
fun AiTechnicianScreen(
    strings: BridgeStrings,
    healthResults: List<HealthCheckResult>,
    diagnoses: List<TechnicianDiagnosis>,
    onBack: () -> Unit,
    onRunHealthCheck: () -> Unit,
    onRunSafeFix: (String) -> Unit,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val extras = LocalBridgeExtras.current

    LaunchedEffect(Unit) { onRunHealthCheck() }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("tech_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                    }
                    Column {
                        Text(strings.aiTechnician, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            strings.pick("Offline rule-based root-cause engine", "موتور عیب‌یابی آفلاین و محلی"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            Button(
                onClick = onRunHealthCheck,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tech_run_check_button")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.runHealthCheck)
            }
        }

        // Root-Cause Diagnosis Cards
        items(diagnoses) { d ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${d.subsystem} · ${if (d.confirmed) strings.pick("Confirmed", "تأییدشده") else strings.pick("Hypothesis", "احتمالی")}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text("${d.confidencePercent}%", style = MaterialTheme.typography.labelLarge)
                    }
                    Text(strings.pick(d.rootCauseEn, d.rootCauseFa), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        strings.pick(d.recommendedFixEn, d.recommendedFixFa),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (d.safeAutoFixId != null) {
                        FilledTonalButton(onClick = { onRunSafeFix(d.safeAutoFixId) }) {
                            Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.pick("Apply Safe Fix & Retest", "اجرای رفع امن و آزمون مجدد"))
                        }
                    }
                }
            }
        }

        item {
            Text(
                strings.pick("Subsystem Health Checks", "بررسی زیرسیستم‌ها"),
                style = MaterialTheme.typography.titleMedium
            )
        }

        items(healthResults, key = { it.id }) { res ->
            val (icon, tint) = when (res.status) {
                HealthCheckResult.CheckStatus.PASS -> Icons.Rounded.CheckCircle to extras.semantic.success
                HealthCheckResult.CheckStatus.WARN -> Icons.Rounded.WarningAmber to extras.semantic.warning
                HealthCheckResult.CheckStatus.FAIL -> Icons.Rounded.ErrorOutline to MaterialTheme.colorScheme.error
                HealthCheckResult.CheckStatus.INFO -> Icons.Rounded.Info to MaterialTheme.colorScheme.primary
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extras.semantic.cardBorder)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            strings.pick(res.titleEn, res.titleFa),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(res.status.name, style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        strings.pick(res.detailEn, res.detailFa),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    when (res.suggestedFixId) {
                        "open_permissions" -> OutlinedButton(onClick = onOpenPermissions) {
                            Text(strings.permissions)
                        }
                        "open_bt_settings" -> OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
                        ) {
                            Text(strings.pick("Open Bluetooth Settings", "تنظیمات بلوتوث"))
                        }
                        "open_battery_settings" -> OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                        ) {
                            Text(strings.pick("Battery Settings", "تنظیمات باتری"))
                        }
                        "restart_ble_session" -> OutlinedButton(onClick = { onRunSafeFix("restart_ble_session") }) {
                            Text(strings.pick("Restart BLE Session", "بازنشانی نشست BLE"))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun PermissionCenterScreen(
    strings: BridgeStrings,
    role: DeviceRole,
    capabilities: DeviceCapabilitiesReport,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val extras = LocalBridgeExtras.current
    var query by remember { mutableStateOf("") }

    val multiLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { onRefresh() }

    val singleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onRefresh() }

    val allItems = remember(role, capabilities) { PermissionCenterBuilder.buildItems(role, capabilities) }
    val filtered = remember(query, allItems) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) allItems else allItems.filter {
            it.titleEn.lowercase().contains(q) || it.titleFa.contains(q) || it.reasonEn.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("perm_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                }
                Text(strings.permissions, style = MaterialTheme.typography.headlineSmall)
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text(strings.pick("Search permissions...", "جستجوی مجوزها...")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        items(filtered, key = { it.id }) { item ->
            val (badgeColor, badgeText) = when (item.state) {
                PermissionState.GRANTED -> extras.semantic.success to strings.pick("Granted", "مجاز")
                PermissionState.NOT_GRANTED -> MaterialTheme.colorScheme.error to strings.pick("Not Granted", "اعطا نشده")
                PermissionState.NEEDS_SYSTEM_SETTINGS -> extras.semantic.warning to strings.pick("Needs Settings", "نیازمند تنظیمات")
                PermissionState.RESTRICTED -> extras.semantic.warning to strings.pick("Deferred / Restricted", "موکول‌شده")
                PermissionState.NOT_REQUIRED -> MaterialTheme.colorScheme.onSurfaceVariant to strings.pick("Not Required", "غیرضروری")
                PermissionState.DENIED -> MaterialTheme.colorScheme.error to strings.pick("Denied", "رد شده")
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, extras.semantic.cardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            strings.pick(item.titleEn, item.titleFa),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(badgeText, style = MaterialTheme.typography.labelSmall, color = badgeColor, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        strings.pick(item.reasonEn, item.reasonFa),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.state != PermissionState.GRANTED && item.state != PermissionState.NOT_REQUIRED &&
                        item.actionType != PermissionItem.ActionType.FUTURE_PHASE_DEFERRED
                    ) {
                        OutlinedButton(
                            onClick = {
                                when (item.actionType) {
                                    PermissionItem.ActionType.RUNTIME_BLE_HOST -> {
                                        val p = BleCapabilityDetector.requiredBluetoothPermissions(true)
                                        if (p.isNotEmpty()) multiLauncher.launch(p.toTypedArray())
                                    }
                                    PermissionItem.ActionType.RUNTIME_BLE_CLIENT -> {
                                        val p = BleCapabilityDetector.requiredBluetoothPermissions(false)
                                        if (p.isNotEmpty()) multiLauncher.launch(p.toTypedArray())
                                    }
                                    PermissionItem.ActionType.RUNTIME_NOTIFICATIONS -> {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            singleLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    }
                                    PermissionItem.ActionType.RUNTIME_CAMERA -> {
                                        singleLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                    PermissionItem.ActionType.SYSTEM_BLUETOOTH -> {
                                        val canRequestEnable = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                                            ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.BLUETOOTH_CONNECT
                                            ) == PackageManager.PERMISSION_GRANTED
                                        if (canRequestEnable) {
                                            try {
                                                context.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                            } catch (_: SecurityException) {
                                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                            } catch (_: Exception) {
                                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                            }
                                        } else {
                                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                        }
                                    }
                                    PermissionItem.ActionType.SYSTEM_BATTERY -> {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                        }
                                    }
                                    PermissionItem.ActionType.SYSTEM_APP_SETTINGS -> {
                                        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                        }
                                        context.startActivity(i)
                                    }
                                    PermissionItem.ActionType.FUTURE_PHASE_DEFERRED -> Unit
                                }
                            }
                        ) {
                            Text(strings.pick("Grant / Open Settings", "اعطا / باز کردن تنظیمات"))
                        }
                    }
                }
            }
        }

        // OEM Background Reliability Guidance Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                border = BorderStroke(1.dp, extras.semantic.cardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = extras.semantic.warning)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.pick("OEM Autostart Guidance", "راهنمای اجرای پس‌زمینه برندها"), style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        strings.pick(
                            "• Xiaomi/Redmi/POCO: App info → Battery saver → No restrictions & enable Autostart.\n• Samsung: Device care → Battery → Never sleeping apps → add BridgePhone.\n• Huawei/Honor: App launch → Manage manually → keep Auto-launch & Run in background ON.",
                            "• شیائومی/ردمی/پوکو: اطلاعات برنامه ← صرفه‌جویی باتری ← بدون محدودیت و فعال‌کردن شروع خودکار.\n• سامسونگ: باتری ← برنامه‌های بدون خواب ← افزودن BridgePhone.\n• هواوی/آنر: اجرای دستی برنامه را فعال کنید."
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
