package com.example.ui.screens

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.BridgeStrings
import com.example.core.common.TextNormalizer
import com.example.core.database.BridgeUserSettings
import com.example.core.model.ConnectionState
import com.example.core.model.DeviceRole
import com.example.core.model.DiscoveredHost
import com.example.core.security.QrPairingPayload
import com.example.feature.qr.QrCodec
import com.example.transport.bluetooth.BleCapabilityDetector
import com.example.ui.PendingFingerprintPrompt
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBridgeExtras

@Composable
fun PairingScreen(
    strings: BridgeStrings,
    settings: BridgeUserSettings,
    connectionState: ConnectionState,
    activeQr: QrPairingPayload?,
    secondsLeft: Int,
    discoveredHosts: List<DiscoveredHost>,
    isScanning: Boolean,
    isAdvertising: Boolean,
    fingerprintPrompt: PendingFingerprintPrompt?,
    onBack: () -> Unit,
    onStartHostWindow: () -> Unit,
    onStopRadio: () -> Unit,
    onStartClientScan: () -> Unit,
    onPairWithHost: (address: String, qrRaw: String) -> Unit,
    onPermissionsGranted: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val extras = LocalBridgeExtras.current

    var manualCode by remember { mutableStateOf("") }
    var selectedHostAddr by remember { mutableStateOf<String?>(null) }

    // API-aware contextual Bluetooth permission launcher
    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        onPermissionsGranted()
        if (results.values.all { it }) {
            if (settings.role == DeviceRole.HOST) onStartHostWindow() else onStartClientScan()
        } else {
            Toast.makeText(
                context,
                strings.pick("Bluetooth permission required for pairing", "مجوز بلوتوث برای جفت‌سازی ضروری است"),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Zero-permission Android Photo Picker for decoding a Host QR screenshot
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }?.let { bmp -> QrCodec.decodeFromBitmap(bmp) }
            }.getOrNull()?.let { decoded ->
                manualCode = decoded
                Toast.makeText(
                    context,
                    strings.pick("QR code decoded!", "کد QR با موفقیت خوانده شد!"),
                    Toast.LENGTH_SHORT
                ).show()
            } ?: Toast.makeText(
                context,
                strings.pick("No readable BridgePhone QR found in image", "کد QR معتبر در تصویر یافت نشد"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // Mutual Fingerprint Confirmation Dialog
    if (fingerprintPrompt != null) {
        AlertDialog(
            onDismissRequest = { fingerprintPrompt.onDecision(false) },
            icon = { Icon(Icons.Rounded.VerifiedUser, contentDescription = null) },
            title = {
                Text(strings.pick("Verify Device Fingerprint", "تأیید اثرانگشت دستگاه"))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        strings.pick(
                            "Confirm that ${fingerprintPrompt.peerName} displays this exact code:",
                            "بررسی کنید که روی دستگاه ${fingerprintPrompt.peerName} دقیقاً همین کد نمایش داده شود:"
                        )
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = fingerprintPrompt.fingerprint,
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { fingerprintPrompt.onDecision(true) },
                    modifier = Modifier.testTag("fp_confirm_button")
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { fingerprintPrompt.onDecision(false) },
                    modifier = Modifier.testTag("fp_reject_button")
                ) {
                    Text(strings.reject)
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("pairing_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
            }
            Column {
                Text(
                    text = strings.pairNow,
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "${strings.roleLabel(settings.role)} · ${strings.connectionStateLabel(connectionState)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (settings.role == DeviceRole.HOST) {
            // HOST MODE: One-time 2-min QR + BLE advertising
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, extras.semantic.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.pick(
                            "One-Time Pairing Window (2 min)",
                            "پنجره جفت‌سازی یک‌بارمصرف (۲ دقیقه)"
                        ),
                        style = MaterialTheme.typography.titleMedium
                    )

                    if (activeQr != null) {
                        val qrBitmap = remember(activeQr.sessionId) {
                            QrCodec.encodeToBitmap(activeQr.toQrString(), 520)
                        }
                        if (qrBitmap != null) {
                            Box(
                                modifier = Modifier
                                    .size(230.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White)
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = strings.pick("Host pairing QR code", "کد QR جفت‌سازی میزبان"),
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Text(
                            text = "${strings.pick("Expires in", "انقضا در")} ${TextNormalizer.formatNumber(secondsLeft, settings.digitStyle)}s · ${if (isAdvertising) strings.pick("Advertising ON", "پخش BLE فعال") else strings.pick("Starting BLE...", "در حال شروع BLE...")}",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (secondsLeft > 20) extras.semantic.success else extras.semantic.warning
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = strings.pick("Host Fingerprint", "اثرانگشت میزبان"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = activeQr.fingerprint,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(activeQr.toManualCode()))
                                    Toast.makeText(
                                        context,
                                        strings.pick("Secure manual code copied", "کد امن دستی کپی شد"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.pick("Copy Code", "کپی کد"))
                            }
                            OutlinedButton(
                                onClick = onStopRadio,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(strings.pick("Close Window", "بستن"))
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(64.dp)
                            )
                        }
                        Text(
                            text = strings.pick(
                                "Generates a fresh 256-bit secret valid for 2 minutes and 1 device only. Rotated automatically after pairing.",
                                "یک کلید یک‌بارمصرف ۲۵۶ بیتی فقط برای ۲ دقیقه و یک دستگاه ایجاد می‌شود و پس از جفت‌سازی فوراً تغییر می‌کند."
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                val perms = BleCapabilityDetector.requiredBluetoothPermissions(forHost = true)
                                val missing = perms.filterNot {
                                    context.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                }
                                if (missing.isEmpty()) onStartHostWindow()
                                else blePermLauncher.launch(missing.toTypedArray())
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("host_open_qr_button")
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.pick("Start Pairing Window & QR", "شروع پنجره جفت‌سازی و ساخت QR"))
                        }
                    }
                }
            }
        } else {
            // CLIENT MODE: Scan + QR image/manual code + Pair
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, extras.semantic.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.pick("1. Discover BridgePhone Host", "۱. یافتن دستگاه میزبان"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val perms = BleCapabilityDetector.requiredBluetoothPermissions(forHost = false)
                                val missing = perms.filterNot {
                                    context.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                }
                                if (missing.isEmpty()) onStartClientScan()
                                else blePermLauncher.launch(missing.toTypedArray())
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("client_scan_button")
                        ) {
                            Icon(Icons.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.pick("Scan BLE Hosts", "اسکن میزبان‌ها"))
                        }
                        IconButton(onClick = onStartClientScan) {
                            Icon(Icons.Rounded.Refresh, contentDescription = strings.retryConnection)
                        }
                    }

                    if (discoveredHosts.isEmpty()) {
                        Text(
                            text = strings.pick(
                                "No Hosts detected yet. Ensure Host opened its 2-minute Pairing Window.",
                                "هنوز میزبانی پیدا نشده است. مطمئن شوید پنجره جفت‌سازی میزبان باز است."
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        discoveredHosts.forEach { host ->
                            val isSelected = selectedHostAddr == host.address
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedHostAddr = host.address },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else extras.semantic.cardBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(host.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "RSSI ${host.rssi} dBm · v${host.protocolVersionHint} · ${if (host.pairingWindowOpen) strings.pick("Pairing Open", "آماده جفت‌سازی") else strings.pick("Paired Only", "فقط متصل‌شونده")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, extras.semantic.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.pick("2. Supply One-Time Pairing Secret", "۲. وارد کردن کد جفت‌سازی یک‌بارمصرف"),
                        style = MaterialTheme.typography.titleMedium
                    )
                    FilledTonalButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.pick("Import QR Image (Photo Picker)", "انتخاب تصویر QR"))
                    }
                    OutlinedTextField(
                        value = manualCode,
                        onValueChange = { manualCode = it },
                        label = { Text(strings.pick("Or paste bridgephone://pair code", "یا کد bridgephone://pair را جای‌گذاری کنید")) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_pair_input")
                    )
                    Button(
                        onClick = {
                            val addr = selectedHostAddr ?: discoveredHosts.firstOrNull()?.address
                            if (addr == null) {
                                Toast.makeText(
                                    context,
                                    strings.pick("Scan and select a Host first", "ابتدا میزبان را اسکن و انتخاب کنید"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                onPairWithHost(addr, manualCode)
                            }
                        },
                        enabled = manualCode.isNotBlank() && (selectedHostAddr != null || discoveredHosts.isNotEmpty()),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("client_connect_pair_button")
                    ) {
                        Text(strings.pick("Authenticate & Connect", "احراز هویت و اتصال امن"))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
