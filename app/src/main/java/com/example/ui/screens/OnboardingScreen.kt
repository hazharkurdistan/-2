package com.example.ui.screens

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
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.BridgeStrings
import com.example.core.model.AppLanguage
import com.example.core.model.DeviceCapabilitiesReport
import com.example.core.model.DeviceRole
import com.example.ui.theme.LocalBridgeExtras

@Composable
fun OnboardingScreen(
    strings: BridgeStrings,
    currentLanguage: AppLanguage,
    capabilities: DeviceCapabilitiesReport,
    onLanguageChange: (AppLanguage) -> Unit,
    onSelectRole: (DeviceRole) -> Unit,
    modifier: Modifier = Modifier
) {
    val extras = LocalBridgeExtras.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        extras.semantic.heroStart.copy(alpha = 0.65f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top bilingual language switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = strings.appName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = strings.pick("Phase 1 · Secure Link", "فاز ۱ · اتصال امن"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = currentLanguage == AppLanguage.ENGLISH,
                    onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                    label = { Text("EN") },
                    modifier = Modifier.testTag("lang_en_chip")
                )
                FilterChip(
                    selected = currentLanguage == AppLanguage.PERSIAN,
                    onClick = { onLanguageChange(AppLanguage.PERSIAN) },
                    label = { Text("فا") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("lang_fa_chip")
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Text(
            text = strings.pick(
                "Choose this phone's role",
                "نقش این گوشی را انتخاب کنید"
            ),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = strings.tagline,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // HOST Card
        RoleOptionCard(
            title = strings.roleHost,
            description = strings.roleHostDesc,
            badge = if (capabilities.supportsMultipleAdvertising) {
                strings.pick("BLE Peripheral Ready", "پخش آگهی BLE فعال")
            } else {
                strings.pick("Legacy BLE Fallback", "حالت جایگزین BLE")
            },
            icon = Icons.Rounded.SimCard,
            highlighted = true,
            testTag = "select_host_button",
            onClick = { onSelectRole(DeviceRole.HOST) }
        )

        // CLIENT Card
        RoleOptionCard(
            title = strings.roleClient,
            description = strings.roleClientDesc,
            badge = strings.pick("Works Offline · No SIM", "آفلاین · بدون سیم‌کارت"),
            icon = Icons.Rounded.Devices,
            highlighted = false,
            testTag = "select_client_button",
            onClick = { onSelectRole(DeviceRole.CLIENT) }
        )

        // Device readiness snapshot
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, extras.semantic.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = strings.pick("Device Capability Snapshot", "وضعیت سخت‌افزار دستگاه"),
                    style = MaterialTheme.typography.titleMedium
                )
                CapabilityLine(
                    label = "${capabilities.manufacturer} ${capabilities.model} · API ${capabilities.sdkInt}",
                    ok = true
                )
                CapabilityLine(
                    label = strings.pick(
                        if (capabilities.hasBleFeature) "Bluetooth LE hardware present" else "No BLE hardware detected",
                        if (capabilities.hasBleFeature) "سخت‌افزار بلوتوث LE موجود است" else "سخت‌افزار BLE یافت نشد"
                    ),
                    ok = capabilities.hasBleFeature
                )
                CapabilityLine(
                    label = strings.pick(
                        if (capabilities.supportsL2capCoc) "L2CAP CoC supported (API 29+)" else "GATT fallback mode (API < 29)",
                        if (capabilities.supportsL2capCoc) "پشتیبانی از L2CAP CoC" else "حالت پشتیبان GATT"
                    ),
                    ok = capabilities.supportsL2capCoc
                )
            }
        }

        // Honest Emergency & P1 Notice
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = extras.semantic.warning.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, extras.semantic.warning.copy(alpha = 0.4f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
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
                        text = strings.emergencyNotice,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.pick(
                            "P1 focuses on verified encrypted Bluetooth pairing first. SMS/Call Log/Notification Listener are intentionally deferred until after P1 physical acceptance.",
                            "فاز ۱ بر جفت‌سازی رمزنگاری‌شده بلوتوث تمرکز دارد. مجوزهای پیامک، تماس و اعلان‌ها تا پس از تأیید فاز ۱ درخواست نمی‌شوند."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RoleOptionCard(
    title: String,
    description: String,
    badge: String,
    icon: ImageVector,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val extras = LocalBridgeExtras.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) MaterialTheme.colorScheme.primary else extras.semantic.cardBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = title)
            }
        }
    }
}

@Composable
private fun CapabilityLine(label: String, ok: Boolean) {
    val extras = LocalBridgeExtras.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (ok) extras.semantic.success else extras.semantic.warning,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
