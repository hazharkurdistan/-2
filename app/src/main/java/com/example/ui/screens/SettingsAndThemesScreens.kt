package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.common.BridgeStrings
import com.example.core.common.JalaliCalendar
import com.example.core.database.BackupHistoryEntity
import com.example.core.database.BridgeUserSettings
import com.example.core.model.AppLanguage
import com.example.core.model.CalendarSystem
import com.example.core.model.DensityMode
import com.example.core.model.DeviceRole
import com.example.core.model.DigitStyle
import com.example.core.model.FeatureStatus
import com.example.core.model.FontChoice
import com.example.core.model.PairedDevice
import com.example.core.model.ThemeMode
import com.example.core.model.TraceabilityCatalog
import com.example.ui.theme.BridgeThemes
import com.example.ui.theme.LocalBridgeExtras

@Composable
fun SettingsScreen(
    strings: BridgeStrings,
    settings: BridgeUserSettings,
    pairedDevices: List<PairedDevice>,
    onBack: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenTraceability: () -> Unit,
    onOpenPermissions: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onCalendarChange: (CalendarSystem) -> Unit,
    onDigitStyleChange: (DigitStyle) -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onSwitchRole: (DeviceRole) -> Unit,
    onRevokeDevice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val extras = LocalBridgeExtras.current
    var query by remember { mutableStateOf("") }
    var showRoleDialog by remember { mutableStateOf(false) }

    if (showRoleDialog) {
        val nextRole = if (settings.role == DeviceRole.HOST) DeviceRole.CLIENT else DeviceRole.HOST
        AlertDialog(
            onDismissRequest = { showRoleDialog = false },
            title = { Text(strings.switchRole) },
            text = {
                Text(
                    strings.pick(
                        "Switch this phone from ${settings.role.wireValue.uppercase()} to ${nextRole.wireValue.uppercase()}? Active radio sessions will safely stop.",
                        "نقش این گوشی به ${strings.roleLabel(nextRole)} تغییر کند؟ نشست فعال به‌صورت امن متوقف می‌شود."
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    showRoleDialog = false
                    onSwitchRole(nextRole)
                }) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showRoleDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                }
                Text(strings.settings, style = MaterialTheme.typography.headlineSmall)
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text(strings.pick("Search settings...", "جستجوی تنظیمات...")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Role & Auto-Reconnect
        item {
            SettingsCard(title = strings.pick("Connection & Role", "اتصال و نقش")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(strings.pick("Current Role", "نقش فعلی"), style = MaterialTheme.typography.titleMedium)
                        Text(strings.roleLabel(settings.role), color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedButton(onClick = { showRoleDialog = true }) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.switchRole)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.pick("Automatic Reconnect", "اتصال مجدد خودکار"), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = settings.autoReconnect, onCheckedChange = onAutoReconnectChange)
                }
            }
        }

        // Language, Calendar & Digits
        item {
            SettingsCard(title = strings.pick("Language, Calendar & Numerals", "زبان، تقویم و ارقام")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.language == AppLanguage.ENGLISH,
                        onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                        label = { Text("English (LTR)") },
                        modifier = Modifier.testTag("settings_lang_en")
                    )
                    FilterChip(
                        selected = settings.language == AppLanguage.PERSIAN,
                        onClick = { onLanguageChange(AppLanguage.PERSIAN) },
                        label = { Text("فارسی (RTL)") },
                        modifier = Modifier.testTag("settings_lang_fa")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.calendarSystem == CalendarSystem.GREGORIAN,
                        onClick = { onCalendarChange(CalendarSystem.GREGORIAN) },
                        label = { Text(strings.pick("Gregorian", "میلادی")) }
                    )
                    FilterChip(
                        selected = settings.calendarSystem == CalendarSystem.JALALI,
                        onClick = { onCalendarChange(CalendarSystem.JALALI) },
                        label = { Text(strings.pick("Jalali (Shamsi)", "شمسی (جلالی)")) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.digitStyle == DigitStyle.WESTERN,
                        onClick = { onDigitStyleChange(DigitStyle.WESTERN) },
                        label = { Text("0-9") }
                    )
                    FilterChip(
                        selected = settings.digitStyle == DigitStyle.PERSIAN,
                        onClick = { onDigitStyleChange(DigitStyle.PERSIAN) },
                        label = { Text("۰-۹") }
                    )
                }
            }
        }

        // Quick Links
        item {
            SettingsCard(title = strings.pick("Personalization & Tools", "شخصی‌سازی و ابزارها")) {
                SettingsRowLink(Icons.Rounded.Palette, strings.pick("15 Premium Themes & Appearance", "۱۵ پوسته حرفه‌ای و ظاهر"), onOpenThemes)
                SettingsRowLink(Icons.Rounded.Backup, strings.pick("Backup & Restore Center (SAF)", "پشتیبان‌گیری و بازیابی (SAF)"), onOpenBackup)
                SettingsRowLink(Icons.Rounded.Security, strings.permissions, onOpenPermissions)
                SettingsRowLink(Icons.Rounded.Verified, strings.pick("Release-Readiness & Traceability", "آمادگی انتشار و ردیابی نیازمندی‌ها"), onOpenTraceability)
            }
        }

        // Paired Devices (max 8)
        item {
            SettingsCard(title = strings.pick("Paired Devices (${pairedDevices.size}/8)", "دستگاه‌های جفت‌شده (${pairedDevices.size}/۸)")) {
                if (pairedDevices.isEmpty()) {
                    Text(
                        strings.pick("No devices paired yet.", "هنوز دستگاهی جفت نشده است."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    pairedDevices.forEach { d ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(d.fingerprint, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                            }
                            IconButton(onClick = { onRevokeDevice(d.deviceId) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.revoke, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        // About & MIT Notices
        item {
            SettingsCard(title = strings.pick("About & Third-Party Notices", "درباره و مجوزها")) {
                Text(
                    "BridgePhone v1.0.0-p1 (Build 1)",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    strings.pick(
                        "Architecture inspired by MIT-licensed open-source BLE relay projects (ehsatn/EZcall & amirwmr/tether). Original BridgePhone protocol & UI. Fonts: Vazirmatn, Plus Jakarta Sans, JetBrains Mono.",
                        "معماری الهام‌گرفته از پروژه‌های متن‌باز MIT (EZcall و Tether) با پروتکل و رابط کاملاً اختصاصی BridgePhone."
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun ThemeGalleryScreen(
    strings: BridgeStrings,
    settings: BridgeUserSettings,
    onBack: () -> Unit,
    onSelectTheme: (String) -> Unit,
    onToggleFav: (String) -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onFontChoice: (FontChoice) -> Unit,
    onDensity: (DensityMode) -> Unit,
    onCornerRadius: (Float) -> Unit,
    onReducedMotion: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val extras = LocalBridgeExtras.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("themes_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                }
                Text(strings.pick("15 Premium Themes", "۱۵ پوسته حرفه‌ای"), style = MaterialTheme.typography.headlineSmall)
            }
        }

        // Theme Mode & Material You
        item {
            SettingsCard(title = strings.pick("Appearance Mode", "حالت نمایش")) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onThemeMode(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.pick("Material You (Android 12+)", "رنگ پویا (اندروید ۱۲+)"))
                    Switch(checked = settings.useDynamicColor, onCheckedChange = onDynamicColor)
                }
                Text("${strings.pick("Card Corners", "انحنای کارت")}: ${settings.cornerRadiusDp.toInt()} dp")
                Slider(
                    value = settings.cornerRadiusDp,
                    onValueChange = onCornerRadius,
                    valueRange = 8f..32f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.pick("Reduced Motion", "کاهش انیمیشن"))
                    Switch(checked = settings.reducedMotion, onCheckedChange = onReducedMotion)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FontChoice.entries.forEach { f ->
                        FilterChip(
                            selected = settings.fontChoice == f,
                            onClick = { onFontChoice(f) },
                            label = {
                                Text(
                                    when (f) {
                                        FontChoice.AUTO -> strings.pick("Auto", "خودکار")
                                        FontChoice.VAZIRMATN -> "Vazirmatn"
                                        FontChoice.PLUS_JAKARTA -> "Jakarta"
                                        FontChoice.JETBRAINS_MONO -> "Mono"
                                    }
                                )
                            }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DensityMode.entries.forEach { d ->
                        FilterChip(
                            selected = settings.densityMode == d,
                            onClick = { onDensity(d) },
                            label = { Text(d.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
        }

        // All 15 Themes with live preview swatches
        items(BridgeThemes.allThemes, key = { it.id }) { spec ->
            val selected = settings.themeId == spec.id
            val isFav = spec.id in settings.favoriteThemeIds
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectTheme(spec.id) }
                    .testTag("theme_item_${spec.id}"),
                shape = MaterialTheme.shapes.medium,
                color = spec.swatchBackground,
                border = BorderStroke(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) spec.swatchPrimary else extras.semantic.cardBorder
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(spec.swatchPrimary)
                                .border(2.dp, spec.swatchSecondary, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = spec.swatchBackground, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = strings.pick(spec.nameEn, spec.nameFa),
                                style = MaterialTheme.typography.titleMedium,
                                color = spec.darkScheme.onBackground,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (spec.isAmoledNative) "True AMOLED #000000" else "${spec.nameEn} · ${spec.nameFa}",
                                style = MaterialTheme.typography.labelSmall,
                                color = spec.darkScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { onToggleFav(spec.id) }) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite theme",
                            tint = if (isFav) spec.swatchPrimary else spec.darkScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun BackupCenterScreen(
    strings: BridgeStrings,
    settings: BridgeUserSettings,
    history: List<BackupHistoryEntity>,
    onBack: () -> Unit,
    onFolderPicked: (Uri, String) -> Unit,
    onRunBackup: (categories: Set<String>, passphrase: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var catSettings by remember { mutableStateOf(true) }
    var catPairingsMeta by remember { mutableStateOf(true) }
    var catDiag by remember { mutableStateOf(true) }
    var encrypt by remember { mutableStateOf(true) }
    var passphrase by remember { mutableStateOf("") }

    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = uri.lastPathSegment ?: "Selected Folder"
            onFolderPicked(uri, label)
            Toast.makeText(context, strings.pick("Folder saved!", "پوشه ذخیره شد!"), Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("backup_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                }
                Text(strings.pick("Backup & Restore (SAF)", "پشتیبان‌گیری و بازیابی"), style = MaterialTheme.typography.headlineSmall)
            }
        }
        item {
            SettingsCard(title = strings.pick("Destination Folder", "پوشه مقصد")) {
                Text(
                    settings.backupFolderName ?: strings.pick("No folder selected yet", "هنوز پوشه‌ای انتخاب نشده"),
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(
                    onClick = { treeLauncher.launch(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.pick("Choose Folder via SAF", "انتخاب پوشه با SAF"))
                }
            }
        }
        item {
            SettingsCard(title = strings.pick("P1 Backup Categories", "دسته‌بندی‌های پشتیبان فاز ۱")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = catSettings, onCheckedChange = { catSettings = it })
                    Text(strings.pick("App Settings, Theme & Language", "تنظیمات، پوسته و زبان"))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = catPairingsMeta, onCheckedChange = { catPairingsMeta = it })
                    Text(strings.pick("Paired Device Metadata (NO private keys)", "مشخصات دستگاه‌ها (بدون کلید خصوصی)"))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = catDiag, onCheckedChange = { catDiag = it })
                    Text(strings.pick("Sanitized Diagnostics Snapshot", "گزارش پاک‌سازی‌شده عیب‌یابی"))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.pick("Encrypt (AES-256-GCM + PBKDF2)", "رمزنگاری پشتیبان (AES-256-GCM)"))
                    Switch(checked = encrypt, onCheckedChange = { encrypt = it })
                }
                if (encrypt) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text(strings.pick("Passphrase (min 6 chars)", "رمز عبور (حداقل ۶ نویسه)")) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = {
                        val cats = buildSet {
                            if (catSettings) add("settings")
                            if (catPairingsMeta) add("pairings_meta")
                            if (catDiag) add("diagnostics")
                        }
                        if (cats.isEmpty()) return@Button
                        if (encrypt && passphrase.length < 6) {
                            Toast.makeText(context, strings.pick("Enter a 6+ char passphrase", "رمز عبور حداقل ۶ کاراکتر باشد"), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        onRunBackup(cats, if (encrypt) passphrase else null)
                    },
                    enabled = settings.backupTreeUri != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.pick("Create & Verify Backup", "ساخت و راستی‌آزمایی پشتیبان"))
                }
                Text(
                    strings.pick(
                        "Contacts, SMS, MMS, and Call Log backups activate in P2 after the P1 physical-device gate.",
                        "پشتیبان مخاطبین، پیامک و تماس‌ها در فاز ۲ فعال می‌شوند."
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(history, key = { it.id }) { h ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, LocalBridgeExtras.current.semantic.cardBorder)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(h.fileName, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace)
                    Text(
                        "${h.fileSizeBytes} B · ${if (h.encrypted) "Encrypted" else "ZIP"} · Verified=${h.verified}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        JalaliCalendar.formatTimestamp(h.createdAtMillis, settings.language, settings.calendarSystem, settings.digitStyle),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun TraceabilityScreen(
    strings: BridgeStrings,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val extras = LocalBridgeExtras.current
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                }
                Text(strings.pick("Release-Readiness Matrix", "ماتریس آمادگی انتشار"), style = MaterialTheme.typography.headlineSmall)
            }
        }
        items(TraceabilityCatalog.entries, key = { it.id }) { entry ->
            val tint = when (entry.status) {
                FeatureStatus.FULLY_IMPLEMENTED -> extras.semantic.success
                FeatureStatus.DEVICE_LIMITED, FeatureStatus.EXPERIMENTAL -> extras.semantic.warning
                FeatureStatus.UNSUPPORTED -> MaterialTheme.colorScheme.error
                FeatureStatus.PLANNED_NEXT_PHASE -> MaterialTheme.colorScheme.primary
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, extras.semantic.cardBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${entry.id} · ${entry.phase} (${entry.sourceRef})", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        Text(strings.pick(entry.status.labelEn, entry.status.labelFa), style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.Bold)
                    }
                    Text(strings.pick(entry.titleEn, entry.titleFa), style = MaterialTheme.typography.titleMedium)
                    Text(
                        strings.pick(entry.noteEn, entry.noteFa),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalBridgeExtras.current.semantic.cardBorder)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun SettingsRowLink(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
