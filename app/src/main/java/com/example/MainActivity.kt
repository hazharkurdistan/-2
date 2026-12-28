package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Message
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.common.BridgeStrings
import com.example.core.model.DeviceRole
import com.example.ui.BridgeViewModel
import com.example.ui.screens.AiTechnicianScreen
import com.example.ui.screens.BackupCenterScreen
import com.example.ui.screens.BridgeHubScreen
import com.example.ui.screens.DeferredModuleTabScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.DialerTabScreen
import com.example.ui.screens.MessagesTabScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PairingScreen
import com.example.ui.screens.PermissionCenterScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ThemeGalleryScreen
import com.example.ui.screens.TraceabilityScreen
import com.example.ui.theme.BridgePhoneTheme

private enum class MainTab(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DIALER(Icons.Rounded.Dialpad, Icons.Outlined.Dialpad, "nav_dialer"),
    CALLS(Icons.Rounded.Call, Icons.Outlined.Call, "nav_calls"),
    MESSAGES(Icons.Rounded.Message, Icons.Outlined.Message, "nav_messages"),
    CONTACTS(Icons.Rounded.Contacts, Icons.Outlined.Contacts, "nav_contacts"),
    BRIDGE(Icons.Rounded.Hub, Icons.Outlined.Hub, "nav_bridge")
}

private enum class SubRoute {
    NONE, PAIRING, DIAGNOSTICS, TECHNICIAN, PERMISSIONS, SETTINGS, THEMES, BACKUP, TRACEABILITY
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: BridgeViewModel = viewModel()
            BridgePhoneRoot(vm)
        }
    }
}

@Composable
private fun BridgePhoneRoot(vm: BridgeViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val capabilities by vm.capabilities.collectAsStateWithLifecycle()
    val connectionState by vm.connectionState.collectAsStateWithLifecycle()
    val metrics by vm.metrics.collectAsStateWithLifecycle()
    val pairedDevices by vm.pairedDevices.collectAsStateWithLifecycle()
    val diagnosticEvents by vm.diagnosticEvents.collectAsStateWithLifecycle()
    val activeQr by vm.activePairingQr.collectAsStateWithLifecycle()
    val secondsLeft by vm.pairingSecondsLeft.collectAsStateWithLifecycle()
    val discoveredHosts by vm.discoveredHosts.collectAsStateWithLifecycle()
    val isScanning by vm.isScanning.collectAsStateWithLifecycle()
    val isAdvertising by vm.isAdvertising.collectAsStateWithLifecycle()
    val fingerprintPrompt by vm.fingerprintPrompt.collectAsStateWithLifecycle()
    val healthResults by vm.healthResults.collectAsStateWithLifecycle()
    val diagnoses by vm.diagnoses.collectAsStateWithLifecycle()
    val loopbackReport by vm.loopbackReport.collectAsStateWithLifecycle()
    val backupHistory by vm.backupHistory.collectAsStateWithLifecycle()
    val banner by vm.statusBanner.collectAsStateWithLifecycle()

    val strings = remember(settings.language) { BridgeStrings.forLanguage(settings.language) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(banner) {
        if (!banner.isNullOrBlank()) {
            snackbarHostState.showSnackbar(banner!!)
            vm.clearBanner()
        }
    }

    var currentTab by rememberSaveable { mutableStateOf(MainTab.BRIDGE) }
    var subRoute by rememberSaveable { mutableStateOf(SubRoute.NONE) }

    BridgePhoneTheme(
        themeId = settings.themeId,
        themeMode = settings.themeMode,
        useDynamicColor = settings.useDynamicColor,
        language = settings.language,
        fontChoice = settings.fontChoice,
        densityMode = settings.densityMode,
        cornerRadiusDp = settings.cornerRadiusDp,
        reducedMotion = settings.reducedMotion,
        customAccentHex = settings.customAccentHex
    ) {
        if (settings.role == DeviceRole.UNSET) {
            Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { innerPadding ->
                OnboardingScreen(
                    strings = strings,
                    currentLanguage = settings.language,
                    capabilities = capabilities,
                    onLanguageChange = vm::setLanguage,
                    onSelectRole = vm::selectRole,
                    modifier = Modifier.padding(innerPadding)
                )
            }
            return@BridgePhoneTheme
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth.value >= 600f

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail && subRoute == SubRoute.NONE) {
                        NavigationBar {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tabLabel(tab, strings)
                                        )
                                    },
                                    label = { Text(tabLabel(tab, strings)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail && subRoute == SubRoute.NONE) {
                        NavigationRail {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tabLabel(tab, strings)
                                        )
                                    },
                                    label = { Text(tabLabel(tab, strings)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when (subRoute) {
                            SubRoute.PAIRING -> PairingScreen(
                                strings = strings,
                                settings = settings,
                                connectionState = connectionState,
                                activeQr = activeQr,
                                secondsLeft = secondsLeft,
                                discoveredHosts = discoveredHosts,
                                isScanning = isScanning,
                                isAdvertising = isAdvertising,
                                fingerprintPrompt = fingerprintPrompt,
                                onBack = { subRoute = SubRoute.NONE },
                                onStartHostWindow = vm::startHostPairingWindow,
                                onStopRadio = vm::stopActiveRadio,
                                onStartClientScan = vm::startClientScan,
                                onPairWithHost = vm::clientPairWithHost,
                                onPermissionsGranted = vm::refreshCapabilities
                            )
                            SubRoute.DIAGNOSTICS -> DiagnosticsScreen(
                                strings = strings,
                                settings = settings,
                                metrics = metrics,
                                events = diagnosticEvents,
                                loopbackReport = loopbackReport,
                                onBack = { subRoute = SubRoute.NONE },
                                onRunLoopback = vm::runEncryptedLoopbackTest,
                                onExportJson = vm::exportSanitizedDiagnosticsJson,
                                onShareReport = { vm.shareSanitizedDiagnostics(context) },
                                onClearLogs = vm::clearDiagnostics
                            )
                            SubRoute.TECHNICIAN -> AiTechnicianScreen(
                                strings = strings,
                                healthResults = healthResults,
                                diagnoses = diagnoses,
                                onBack = { subRoute = SubRoute.NONE },
                                onRunHealthCheck = vm::runHealthCheck,
                                onRunSafeFix = vm::executeSafeFix,
                                onOpenPermissions = { subRoute = SubRoute.PERMISSIONS }
                            )
                            SubRoute.PERMISSIONS -> PermissionCenterScreen(
                                strings = strings,
                                role = settings.role,
                                capabilities = capabilities,
                                onBack = { subRoute = SubRoute.NONE },
                                onRefresh = vm::refreshCapabilities
                            )
                            SubRoute.SETTINGS -> SettingsScreen(
                                strings = strings,
                                settings = settings,
                                pairedDevices = pairedDevices,
                                onBack = { subRoute = SubRoute.NONE },
                                onOpenThemes = { subRoute = SubRoute.THEMES },
                                onOpenBackup = { subRoute = SubRoute.BACKUP },
                                onOpenTraceability = { subRoute = SubRoute.TRACEABILITY },
                                onOpenPermissions = { subRoute = SubRoute.PERMISSIONS },
                                onLanguageChange = vm::setLanguage,
                                onCalendarChange = vm::setCalendarSystem,
                                onDigitStyleChange = vm::setDigitStyle,
                                onAutoReconnectChange = vm::setAutoReconnect,
                                onSwitchRole = vm::selectRole,
                                onRevokeDevice = vm::revokeDevice
                            )
                            SubRoute.THEMES -> ThemeGalleryScreen(
                                strings = strings,
                                settings = settings,
                                onBack = { subRoute = SubRoute.SETTINGS },
                                onSelectTheme = vm::setTheme,
                                onToggleFav = vm::toggleFavoriteTheme,
                                onThemeMode = vm::setThemeMode,
                                onDynamicColor = vm::setDynamicColor,
                                onFontChoice = vm::setFontChoice,
                                onDensity = vm::setDensityMode,
                                onCornerRadius = vm::setCornerRadius,
                                onReducedMotion = vm::setReducedMotion
                            )
                            SubRoute.BACKUP -> BackupCenterScreen(
                                strings = strings,
                                settings = settings,
                                history = backupHistory,
                                onBack = { subRoute = SubRoute.SETTINGS },
                                onFolderPicked = vm::setBackupFolder,
                                onRunBackup = vm::runBackupToSelectedFolder
                            )
                            SubRoute.TRACEABILITY -> TraceabilityScreen(
                                strings = strings,
                                onBack = { subRoute = SubRoute.NONE }
                            )
                            SubRoute.NONE -> when (currentTab) {
                                MainTab.BRIDGE -> BridgeHubScreen(
                                    strings = strings,
                                    settings = settings,
                                    capabilities = capabilities,
                                    connectionState = connectionState,
                                    metrics = metrics,
                                    pairedDevices = pairedDevices,
                                    onOpenPairing = { subRoute = SubRoute.PAIRING },
                                    onOpenDiagnostics = { subRoute = SubRoute.DIAGNOSTICS },
                                    onOpenTechnician = { subRoute = SubRoute.TECHNICIAN },
                                    onOpenPermissions = { subRoute = SubRoute.PERMISSIONS },
                                    onOpenSettings = { subRoute = SubRoute.SETTINGS },
                                    onOpenThemes = { subRoute = SubRoute.THEMES },
                                    onOpenBackup = { subRoute = SubRoute.BACKUP },
                                    onRetry = vm::retryConnection,
                                    onRunLoopback = vm::runEncryptedLoopbackTest
                                )
                                MainTab.DIALER -> DialerTabScreen(
                                    strings = strings,
                                    settings = settings,
                                    onOpenTraceability = { subRoute = SubRoute.TRACEABILITY }
                                )
                                MainTab.MESSAGES -> MessagesTabScreen(
                                    strings = strings,
                                    settings = settings,
                                    onOpenTraceability = { subRoute = SubRoute.TRACEABILITY }
                                )
                                MainTab.CALLS -> DeferredModuleTabScreen(
                                    strings = strings,
                                    icon = Icons.Rounded.Call,
                                    screenTitle = strings.navCalls,
                                    phaseTitle = strings.pick("Call Log Sync & Remote Control (P2 / P4)", "همگام‌سازی سابقه تماس و کنترل از راه دور (فاز ۲ و ۴)"),
                                    description = strings.pick(
                                        "No fake call records are shown. Real InCallService/Telecom control and dual-SIM routing begin after P1 physical two-phone BLE acceptance.",
                                        "سابقه تماس ساختگی نمایش داده نمی‌شود. کنترل واقعی تماس پس از تأیید فاز ۱ آغاز خواهد شد."
                                    ),
                                    onOpenTraceability = { subRoute = SubRoute.TRACEABILITY }
                                )
                                MainTab.CONTACTS -> DeferredModuleTabScreen(
                                    strings = strings,
                                    icon = Icons.Rounded.Contacts,
                                    screenTitle = strings.navContacts,
                                    phaseTitle = strings.pick("Incremental Contacts Sync (P2)", "همگام‌سازی تدریجی مخاطبین (فاز ۲)"),
                                    description = strings.pick(
                                        "Contacts sync with version tokens, tombstones, and revision-checked editing starts after P1 physical BLE verification.",
                                        "همگام‌سازی مخاطبین با نسخه و ویرایش کنترل‌شده پس از تأیید فاز ۱ فعال می‌شود."
                                    ),
                                    onOpenTraceability = { subRoute = SubRoute.TRACEABILITY }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun tabLabel(tab: MainTab, strings: BridgeStrings): String = when (tab) {
    MainTab.DIALER -> strings.navDialer
    MainTab.CALLS -> strings.navCalls
    MainTab.MESSAGES -> strings.navMessages
    MainTab.CONTACTS -> strings.navContacts
    MainTab.BRIDGE -> strings.navBridge
}
