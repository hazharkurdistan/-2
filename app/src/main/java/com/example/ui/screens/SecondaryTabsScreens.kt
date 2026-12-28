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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.BridgeStrings
import com.example.core.common.JalaliCalendar
import com.example.core.common.TextNormalizer
import com.example.core.database.BridgeUserSettings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBridgeExtras

/**
 * Dialer Tab (P1 interactive utility: Persian/Arabic/Western digit normalization + T9 preview).
 * Host SIM calling intentionally stays gated behind P1 physical acceptance & P4 Telecom role.
 */
@Composable
fun DialerTabScreen(
    strings: BridgeStrings,
    settings: BridgeUserSettings,
    onOpenTraceability: () -> Unit,
    modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf("") }
    val normalized = remember(input) { TextNormalizer.groupPhoneNumber(input) }
    val t9 = remember(input) { TextNormalizer.toT9Digits(input) }
    val keypad = listOf(
        listOf("1" to "", "2" to "ABC ا ب پ", "3" to "DEF ت ج"),
        listOf("4" to "GHI ح د", "5" to "JKL ر س", "6" to "MNO ش ط"),
        listOf("7" to "PQRS ع ف", "8" to "TUV ک ل", "9" to "WXYZ م ن"),
        listOf("*" to "", "0" to "+", "#" to "")
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(strings.navDialer, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.fillMaxWidth())

        // Honest P1 banner
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        ) {
            Text(
                text = strings.pick(
                    "Live P1 Digit/T9 engine active. Remote SIM dialing activates in P4 after 2-phone BLE verification.",
                    "موتور تبدیل ارقام و T9 فارسی/انگلیسی فعال است. شماره‌گیری از طریق سیم‌کارت میزبان در فاز ۴ فعال می‌شود."
                ),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(10.dp)
            )
        }

        // Display field
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalBridgeExtras.current.semantic.cardBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (normalized.isEmpty()) strings.pick("Enter digits or Persian text", "شماره یا نام وارد کنید")
                        else TextNormalizer.formatDigits(normalized, settings.digitStyle),
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                    if (t9.isNotEmpty()) {
                        Text(
                            text = "T9: $t9",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(onClick = { if (input.isNotEmpty()) input = input.dropLast(1) }) {
                    Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete digit")
                }
            }
        }

        // Keypad Grid
        keypad.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                row.forEach { (digit, letters) ->
                    Surface(
                        modifier = Modifier
                            .size(width = 96.dp, height = 66.dp)
                            .clickable { input += digit },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = TextNormalizer.formatDigits(digit, settings.digitStyle),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            if (letters.isNotEmpty()) {
                                Text(
                                    text = letters,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = onOpenTraceability,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.pick("Remote SIM Dialing (P4 Roadmap)", "تماس با سیم‌کارت میزبان (فاز ۴)"))
        }
        Text(
            strings.emergencyNotice,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun MessagesTabScreen(
    strings: BridgeStrings,
    settings: BridgeUserSettings,
    onOpenTraceability: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sampleInput by remember { mutableStateOf("") }
    val detectedOtp = remember(sampleInput) { TextNormalizer.extractOtpCode(sampleInput) }
    val nowJalali = remember(settings.language, settings.calendarSystem, settings.digitStyle) {
        JalaliCalendar.formatTimestamp(System.currentTimeMillis(), settings.language, settings.calendarSystem, settings.digitStyle, includeTime = true)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(strings.navMessages, style = MaterialTheme.typography.headlineSmall)
        PhaseShellCard(
            icon = Icons.Rounded.Message,
            title = strings.pick("SMS/MMS Relay & Bridge Chat (P2 / P5 / P6)", "پیامک/MMS و گفتگوی خصوصی (فاز ۲ و ۵ و ۶)"),
            body = strings.pick(
                "No fake messages are displayed. SMS permissions are intentionally deferred until after P1 physical BLE pairing passes (and require opt-in due to Play Creator Program restrictions).",
                "هیچ پیام ساختگی نمایش داده نمی‌شود. مجوز پیامک تا پس از تأیید فاز ۱ درخواست نمی‌شود."
            ),
            cta = strings.pick("View Traceability Matrix", "مشاهده ماتریس نیازمندی‌ها"),
            onClick = onOpenTraceability
        )

        // Real live OTP extractor & Jalali formatter utility
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, LocalBridgeExtras.current.semantic.cardBorder)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    strings.pick("Live Persian/English OTP Extractor (Ready)", "استخراج زنده کد یک‌بارمصرف (آماده)"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = sampleInput,
                    onValueChange = { sampleInput = it },
                    label = { Text(strings.pick("Paste message (e.g. کد تایید: ۱۲۳۴۵۶)", "متن پیام را وارد کنید")) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (detectedOtp != null) {
                        "${strings.pick("Detected OTP", "کد شناسایی‌شده")}: $detectedOtp"
                    } else {
                        strings.pick("No OTP code detected yet.", "کدی شناسایی نشد.")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = JetBrainsMonoFontFamily
                )
                Text(
                    text = "${strings.pick("Calendar Clock", "تقویم")}: $nowJalali",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun DeferredModuleTabScreen(
    strings: BridgeStrings,
    icon: ImageVector,
    screenTitle: String,
    phaseTitle: String,
    description: String,
    onOpenTraceability: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(screenTitle, style = MaterialTheme.typography.headlineSmall)
        PhaseShellCard(
            icon = icon,
            title = phaseTitle,
            body = description,
            cta = strings.pick("Open Release-Readiness Matrix", "باز کردن ماتریس آمادگی انتشار"),
            onClick = onOpenTraceability
        )
    }
}

@Composable
private fun PhaseShellCard(
    icon: ImageVector,
    title: String,
    body: String,
    cta: String,
    onClick: () -> Unit
) {
    val extras = LocalBridgeExtras.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, extras.semantic.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onClick) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(cta)
            }
        }
    }
}
