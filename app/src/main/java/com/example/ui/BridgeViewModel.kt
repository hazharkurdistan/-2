package com.example.ui

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BridgePhoneApp
import com.example.core.common.Base64Compat
import com.example.core.common.LogSanitizer
import com.example.core.database.BackupHistoryEntity
import com.example.core.database.BridgeUserSettings
import com.example.core.database.DiagnosticLogEntity
import com.example.core.database.PairedDeviceEntity
import com.example.core.model.AppLanguage
import com.example.core.model.CalendarSystem
import com.example.core.model.ConnectionMetrics
import com.example.core.model.ConnectionState
import com.example.core.model.DensityMode
import com.example.core.model.DeviceCapabilitiesReport
import com.example.core.model.DeviceRole
import com.example.core.model.DiagnosticEvent
import com.example.core.model.DigitStyle
import com.example.core.model.DiscoveredHost
import com.example.core.model.FailureTaxonomy
import com.example.core.model.FontChoice
import com.example.core.model.PairedDevice
import com.example.core.model.ThemeMode
import com.example.core.model.TransportType
import com.example.core.protocol.BridgeFrame
import com.example.core.protocol.FrameFlags
import com.example.core.protocol.FramePriority
import com.example.core.protocol.MessageType
import com.example.core.protocol.ProtocolPayloads
import com.example.core.security.CryptoEngine
import com.example.core.security.EncryptedSession
import com.example.core.security.PairingWindowController
import com.example.core.security.QrPairingPayload
import com.example.feature.backup.BackupExportResult
import com.example.feature.backup.BackupManager
import com.example.feature.diagnostics.DiagnosticExporter
import com.example.feature.diagnostics.HealthCheckResult
import com.example.feature.diagnostics.LocalRuleTechnicianProvider
import com.example.feature.diagnostics.TechnicianDiagnosis
import com.example.transport.bluetooth.BleAdvertiserGattServer
import com.example.transport.bluetooth.BleCapabilityDetector
import com.example.transport.bluetooth.BleCentralClient
import com.example.transport.bluetooth.BridgeForegroundService
import com.example.transport.bluetooth.BridgeHandshakeEngine
import com.example.transport.bluetooth.LoopbackTransportPair
import com.example.transport.bluetooth.ReconnectBackoffPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class PendingFingerprintPrompt(
    val peerName: String,
    val fingerprint: String,
    val onDecision: (Boolean) -> Unit
)

data class LoopbackReport(
    val passed: Boolean,
    val handshakeMs: Long,
    val pingRttMs: Long,
    val replayRejected: Boolean,
    val corruptRejected: Boolean,
    val fingerprint: String,
    val detail: String
)

class BridgeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as BridgePhoneApp
    private val prefs = app.container.preferences
    private val deviceDao = app.container.database.pairedDeviceDao()
    private val diagDao = app.container.database.diagnosticLogDao()
    private val backupDao = app.container.database.backupHistoryDao()
    private val secretBox = app.container.secretBox

    private val technician = LocalRuleTechnicianProvider()
    private val pairingWindow = PairingWindowController()
    private val backoffPolicy = ReconnectBackoffPolicy()

    // Stable process-local identity keypair for QR payload public key advertisement
    private val localIdentityKp = CryptoEngine.generateEphemeralKeyPair()

    val settings: StateFlow<BridgeUserSettings> = prefs.settings.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        BridgeUserSettings()
    )

    val pairedDevices: StateFlow<List<PairedDevice>> = deviceDao.observeActiveDevices().map { list ->
        list.map { e ->
            PairedDevice(
                deviceId = e.deviceId,
                displayName = e.displayName,
                role = DeviceRole.fromWire(e.role),
                fingerprint = e.fingerprint,
                publicKeyBase64 = e.publicKeyBase64,
                pskBase64 = runCatching { secretBox.unseal(e.sealedPsk) }.getOrDefault(""),
                pairedAtMillis = e.pairedAtMillis,
                lastSeenMillis = e.lastSeenMillis,
                protocolVersion = e.protocolVersion,
                capabilities = e.capabilitiesCsv.split(",").filter { it.isNotBlank() }.toSet(),
                preferredTransport = TransportType.entries.firstOrNull { it.wireValue == e.preferredTransport }
                    ?: TransportType.BLE_GATT,
                revoked = e.revoked
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val diagnosticEvents: StateFlow<List<DiagnosticEvent>> = diagDao.observeRecent().map { list ->
        list.map { e ->
            DiagnosticEvent(
                id = e.id,
                timestampMillis = e.timestampMillis,
                role = DeviceRole.fromWire(e.role),
                stage = e.stage,
                severity = runCatching { DiagnosticEvent.Severity.valueOf(e.severity) }
                    .getOrDefault(DiagnosticEvent.Severity.INFO),
                taxonomy = FailureTaxonomy.entries.firstOrNull { it.code == e.taxonomyCode }
                    ?: FailureTaxonomy.UNKNOWN,
                code = e.code,
                message = e.message,
                gattStatus = e.gattStatus,
                durationMs = e.durationMs,
                transport = e.transport?.let { t -> TransportType.entries.firstOrNull { it.wireValue == t } }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val backupHistory: StateFlow<List<BackupHistoryEntity>> = backupDao.observeHistory().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    private val _capabilities = MutableStateFlow(BleCapabilityDetector.inspect(application))
    val capabilities: StateFlow<DeviceCapabilitiesReport> = _capabilities.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.IDLE)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _metrics = MutableStateFlow(ConnectionMetrics())
    val metrics: StateFlow<ConnectionMetrics> = _metrics.asStateFlow()

    private val _activePairingQr = MutableStateFlow<QrPairingPayload?>(null)
    val activePairingQr: StateFlow<QrPairingPayload?> = _activePairingQr.asStateFlow()

    private val _pairingSecondsLeft = MutableStateFlow(0)
    val pairingSecondsLeft: StateFlow<Int> = _pairingSecondsLeft.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _fingerprintPrompt = MutableStateFlow<PendingFingerprintPrompt?>(null)
    val fingerprintPrompt: StateFlow<PendingFingerprintPrompt?> = _fingerprintPrompt.asStateFlow()

    private val _healthResults = MutableStateFlow<List<HealthCheckResult>>(emptyList())
    val healthResults: StateFlow<List<HealthCheckResult>> = _healthResults.asStateFlow()

    private val _diagnoses = MutableStateFlow<List<TechnicianDiagnosis>>(emptyList())
    val diagnoses: StateFlow<List<TechnicianDiagnosis>> = _diagnoses.asStateFlow()

    private val _loopbackReport = MutableStateFlow<LoopbackReport?>(null)
    val loopbackReport: StateFlow<LoopbackReport?> = _loopbackReport.asStateFlow()

    private val _lastBackupResult = MutableStateFlow<BackupExportResult?>(null)
    val lastBackupResult: StateFlow<BackupExportResult?> = _lastBackupResult.asStateFlow()

    private val hostServer = BleAdvertiserGattServer(application, viewModelScope) { recordDiagnostic(it) }
    private val clientCentral = BleCentralClient(application, viewModelScope) { recordDiagnostic(it) }

    val discoveredHosts: StateFlow<List<DiscoveredHost>> = clientCentral.discoveredHosts
    val isScanning: StateFlow<Boolean> = clientCentral.isScanning
    val isAdvertising: StateFlow<Boolean> = hostServer.isAdvertising

    private var activeSession: EncryptedSession? = null
    private var qrTimerJob: Job? = null
    private var frameListenJob: Job? = null
    private var reconnectJob: Job? = null
    private var btReceiverRegistered = false

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                refreshCapabilities()
                when (state) {
                    BluetoothAdapter.STATE_OFF -> {
                        _connectionState.value = ConnectionState.ERROR
                        recordDiagnostic(
                            DiagnosticEvent(
                                timestampMillis = System.currentTimeMillis(),
                                role = settings.value.role,
                                stage = "bt_adapter",
                                severity = DiagnosticEvent.Severity.ERROR,
                                taxonomy = FailureTaxonomy.BLUETOOTH_DISABLED,
                                code = "BT_TURNED_OFF",
                                message = "Bluetooth adapter was disabled"
                            )
                        )
                    }
                    BluetoothAdapter.STATE_ON -> {
                        recordDiagnostic(
                            DiagnosticEvent(
                                timestampMillis = System.currentTimeMillis(),
                                role = settings.value.role,
                                stage = "bt_adapter",
                                severity = DiagnosticEvent.Severity.INFO,
                                code = "BT_TURNED_ON",
                                message = "Bluetooth adapter re-enabled; ready to recover"
                            )
                        )
                        if (settings.value.autoReconnect && pairedDevices.value.isNotEmpty()) {
                            retryConnection()
                        }
                    }
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            prefs.ensureLocalIdentity()
            refreshCapabilities()
            runHealthCheck()
        }
        runCatching {
            val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(bluetoothReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                app.registerReceiver(bluetoothReceiver, filter)
            }
            btReceiverRegistered = true
        }
        viewModelScope.launch {
            hostServer.negotiatedMtuFlow.collect { mtu ->
                if (settings.value.role == DeviceRole.HOST) {
                    _metrics.update { it.copy(negotiatedMtu = mtu) }
                }
            }
        }
        viewModelScope.launch {
            clientCentral.negotiatedMtuFlow.collect { mtu ->
                if (settings.value.role == DeviceRole.CLIENT) {
                    _metrics.update { it.copy(negotiatedMtu = mtu) }
                }
            }
        }
    }

    fun refreshCapabilities() {
        _capabilities.value = BleCapabilityDetector.inspect(app)
    }

    fun selectRole(role: DeviceRole) {
        viewModelScope.launch {
            stopActiveRadio()
            prefs.setRole(role)
            recordDiagnostic(
                DiagnosticEvent(
                    timestampMillis = System.currentTimeMillis(),
                    role = role,
                    stage = "role",
                    severity = DiagnosticEvent.Severity.INFO,
                    code = "ROLE_SELECTED",
                    message = "Operating role set to ${role.wireValue}"
                )
            )
            refreshCapabilities()
            runHealthCheck()
        }
    }

    // --- Settings mutators ---
    fun setLanguage(lang: AppLanguage) = viewModelScope.launch { prefs.setLanguage(lang) }
    fun setCalendarSystem(cal: CalendarSystem) = viewModelScope.launch { prefs.setCalendarSystem(cal) }
    fun setDigitStyle(style: DigitStyle) = viewModelScope.launch { prefs.setDigitStyle(style) }
    fun setTheme(id: String) = viewModelScope.launch { prefs.setTheme(id) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefs.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { prefs.setDynamicColor(enabled) }
    fun setCustomAccent(hex: String?) = viewModelScope.launch { prefs.setCustomAccent(hex) }
    fun setFontChoice(font: FontChoice) = viewModelScope.launch { prefs.setFontChoice(font) }
    fun setDensityMode(density: DensityMode) = viewModelScope.launch { prefs.setDensityMode(density) }
    fun setCornerRadius(radius: Float) = viewModelScope.launch { prefs.setCornerRadius(radius) }
    fun setReducedMotion(reduced: Boolean) = viewModelScope.launch { prefs.setReducedMotion(reduced) }
    fun toggleFavoriteTheme(id: String) = viewModelScope.launch { prefs.toggleFavoriteTheme(id) }
    fun setAutoReconnect(enabled: Boolean) = viewModelScope.launch { prefs.setAutoReconnect(enabled) }
    fun setDeviceName(name: String) = viewModelScope.launch { prefs.setDeviceName(name) }
    fun setAppLock(enabled: Boolean) = viewModelScope.launch { prefs.setAppLockEnabled(enabled) }
    fun setBackupFolder(uri: Uri, name: String) = viewModelScope.launch {
        prefs.setBackupFolder(uri.toString(), name)
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    // --- Host pairing session ---
    fun startHostPairingWindow() {
        viewModelScope.launch {
            refreshCapabilities()
            val id = prefs.ensureLocalIdentity()
            val name = settings.value.localDeviceName.ifBlank { "BridgePhone Host" }
            val pubB64 = Base64Compat.encode(localIdentityKp.public.encoded)
            val payload = pairingWindow.openWindow(id, name, pubB64)
            _activePairingQr.value = payload
            _connectionState.value = ConnectionState.PAIRING

            // Start 2-minute countdown
            qrTimerJob?.cancel()
            qrTimerJob = viewModelScope.launch {
                while (true) {
                    val left = ((payload.expiresAtMillis - System.currentTimeMillis()) / 1000L).toInt()
                    if (left <= 0) {
                        _pairingSecondsLeft.value = 0
                        _activePairingQr.value = null
                        pairingWindow.closeWindow()
                        if (_connectionState.value == ConnectionState.PAIRING) {
                            _connectionState.value = ConnectionState.IDLE
                        }
                        break
                    }
                    _pairingSecondsLeft.value = left
                    delay(1000L)
                }
            }

            val startRes = hostServer.start(pairingWindowOpen = true)
            if (startRes.isSuccess) {
                runCatching {
                    BridgeForegroundService.start(app, app.getString(com.example.R.string.notif_bridge_host_advertising))
                }
                listenAsHost()
            } else {
                _connectionState.value = ConnectionState.ERROR
                _statusBanner.value = startRes.exceptionOrNull()?.message ?: "Could not start BLE Host"
            }
        }
    }

    private fun listenAsHost() {
        frameListenJob?.cancel()
        frameListenJob = viewModelScope.launch {
            hostServer.incomingFrames.collect { frame ->
                when (frame.type) {
                    MessageType.PAIR_INIT -> {
                        _connectionState.value = ConnectionState.AUTHENTICATING
                        val existingCount = deviceDao.countActive()
                        val hostId = prefs.ensureLocalIdentity()
                        val hostName = settings.value.localDeviceName.ifBlank { "BridgePhone Host" }
                        val pubB64 = Base64Compat.encode(localIdentityKp.public.encoded)
                        val res = BridgeHandshakeEngine.hostAcceptPairing(
                            transport = hostServer,
                            initFrame = frame,
                            pairingWindow = pairingWindow,
                            hostDeviceId = hostId,
                            hostDisplayName = hostName,
                            hostPublicKeyBase64 = pubB64,
                            existingPairingsCount = existingCount,
                            onFingerprintConfirm = { fp, clientName ->
                                kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                                    _fingerprintPrompt.value = PendingFingerprintPrompt(clientName, fp) { ok ->
                                        _fingerprintPrompt.value = null
                                        if (cont.isActive) cont.resumeWith(Result.success(ok))
                                    }
                                }
                            }
                        )
                        res.onSuccess { outcome ->
                            activeSession?.wipeKeys()
                            activeSession = outcome.session
                            savePairedDevice(outcome.peerDevice)
                            _activePairingQr.value = null
                            qrTimerJob?.cancel()
                            _connectionState.value = ConnectionState.CONNECTED
                            _metrics.update {
                                it.copy(
                                    handshakeCompletedMs = outcome.elapsedMs,
                                    totalSuccessfulCycles = it.totalSuccessfulCycles + 1,
                                    activeTransport = hostServer.transportType
                                )
                            }
                            recordDiagnostic(
                                DiagnosticEvent(
                                    timestampMillis = System.currentTimeMillis(),
                                    role = DeviceRole.HOST,
                                    stage = "pair_complete",
                                    severity = DiagnosticEvent.Severity.INFO,
                                    code = "PAIRED_OK",
                                    message = "Paired and encrypted session established (fp=${outcome.transcriptFingerprint})",
                                    durationMs = outcome.elapsedMs
                                )
                            )
                        }.onFailure { err ->
                            _connectionState.value = ConnectionState.ERROR
                            _metrics.update {
                                it.copy(
                                    totalFailedCycles = it.totalFailedCycles + 1,
                                    lastErrorTaxonomy = FailureTaxonomy.AUTH_KEY_MISMATCH
                                )
                            }
                            recordDiagnostic(
                                DiagnosticEvent(
                                    timestampMillis = System.currentTimeMillis(),
                                    role = DeviceRole.HOST,
                                    stage = "pair_failed",
                                    severity = DiagnosticEvent.Severity.ERROR,
                                    taxonomy = FailureTaxonomy.AUTH_KEY_MISMATCH,
                                    code = "PAIR_FAIL",
                                    message = err.message ?: "Pairing failed"
                                )
                            )
                        }
                    }
                    MessageType.PING -> {
                        runCatching {
                            val req = ProtocolPayloads.parseJson(frame.payload)
                            val pong = ProtocolPayloads.pong(
                                req["request_id"].toString(),
                                (req["sent_at_ms"] as Number).toLong(),
                                req["token"].toString(),
                                System.currentTimeMillis()
                            )
                            hostServer.sendFrame(
                                BridgeFrame(
                                    type = MessageType.PONG,
                                    priority = FramePriority.URGENT,
                                    sequence = frame.sequence,
                                    payload = pong
                                )
                            )
                        }
                    }
                    MessageType.ENCRYPTED_ENVELOPE -> {
                        val session = activeSession ?: return@collect
                        runCatching {
                            val plain = session.decrypt(frame.payload)
                            val inner = BridgeFrame.decode(plain)
                            _metrics.update { it.copy(rxFrames = it.rxFrames + 1) }
                            if (inner.type == MessageType.PING) {
                                val req = ProtocolPayloads.parseJson(inner.payload)
                                val pongInner = BridgeFrame(
                                    type = MessageType.PONG,
                                    priority = FramePriority.URGENT,
                                    sequence = inner.sequence,
                                    payload = ProtocolPayloads.pong(
                                        req["request_id"].toString(),
                                        (req["sent_at_ms"] as Number).toLong(),
                                        req["token"].toString(),
                                        System.currentTimeMillis()
                                    )
                                )
                                val enc = session.encrypt(pongInner.encode())
                                hostServer.sendFrame(
                                    BridgeFrame(
                                        type = MessageType.ENCRYPTED_ENVELOPE,
                                        flags = FrameFlags.ENCRYPTED,
                                        priority = FramePriority.URGENT,
                                        sequence = inner.sequence,
                                        payload = enc
                                    )
                                )
                            }
                        }.onFailure {
                            _metrics.update { m -> m.copy(droppedOrReplayedFrames = m.droppedOrReplayedFrames + 1) }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    // --- Client discovery & pairing ---
    fun startClientScan() {
        viewModelScope.launch {
            refreshCapabilities()
            _connectionState.value = ConnectionState.SEARCHING
            _metrics.update { it.copy(scanStartedAtMs = System.currentTimeMillis()) }
            val res = clientCentral.startScan()
            if (res.isFailure) {
                _connectionState.value = ConnectionState.ERROR
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Scan failed"
            }
        }
    }

    fun stopClientScan() {
        clientCentral.stopScan()
        if (_connectionState.value == ConnectionState.SEARCHING) {
            _connectionState.value = ConnectionState.IDLE
        }
    }

    fun clientPairWithHost(hostAddress: String, rawQrOrManual: String) {
        viewModelScope.launch {
            val qr = runCatching { QrPairingPayload.parse(rawQrOrManual) }.getOrElse { err ->
                _statusBanner.value = "Invalid pairing code: ${err.message}"
                _connectionState.value = ConnectionState.ERROR
                return@launch
            }
            if (qr.isExpired()) {
                _statusBanner.value = "Pairing QR code expired (2-minute window). Generate a new QR on Host."
                _connectionState.value = ConnectionState.ERROR
                recordDiagnostic(
                    DiagnosticEvent(
                        timestampMillis = System.currentTimeMillis(),
                        role = DeviceRole.CLIENT,
                        stage = "qr_parse",
                        severity = DiagnosticEvent.Severity.ERROR,
                        taxonomy = FailureTaxonomy.PAIRING_EXPIRED,
                        code = "QR_EXPIRED",
                        message = "Pairing QR window expired"
                    )
                )
                return@launch
            }
            _connectionState.value = ConnectionState.CONNECTING
            val t0 = System.currentTimeMillis()
            val mtuRes = clientCentral.connectToHost(hostAddress)
            if (mtuRes.isFailure) {
                _connectionState.value = ConnectionState.ERROR
                _statusBanner.value = mtuRes.exceptionOrNull()?.message ?: "GATT connect failed"
                scheduleReconnectIfAllowed()
                return@launch
            }
            val gattElapsed = System.currentTimeMillis() - t0
            _metrics.update {
                it.copy(
                    gattConnectedMs = gattElapsed,
                    negotiatedMtu = mtuRes.getOrDefault(23)
                )
            }
            _connectionState.value = ConnectionState.AUTHENTICATING
            val cid = prefs.ensureLocalIdentity()
            val cname = settings.value.localDeviceName.ifBlank { "BridgePhone Client" }
            val outcomeRes = BridgeHandshakeEngine.clientPair(
                transport = clientCentral,
                qrPayload = qr,
                clientDeviceId = cid,
                clientDisplayName = cname,
                onFingerprintConfirm = { fp, hostName ->
                    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                        _fingerprintPrompt.value = PendingFingerprintPrompt(hostName, fp) { ok ->
                            _fingerprintPrompt.value = null
                            if (cont.isActive) cont.resumeWith(Result.success(ok))
                        }
                    }
                }
            )
            outcomeRes.onSuccess { outcome ->
                activeSession?.wipeKeys()
                activeSession = outcome.session
                savePairedDevice(outcome.peerDevice)
                backoffPolicy.reset()
                _connectionState.value = ConnectionState.CONNECTED
                _metrics.update {
                    it.copy(
                        handshakeCompletedMs = outcome.elapsedMs,
                        totalSuccessfulCycles = it.totalSuccessfulCycles + 1,
                        activeTransport = clientCentral.transportType
                    )
                }
                sendEncryptedPing()
            }.onFailure { err ->
                _connectionState.value = ConnectionState.ERROR
                _statusBanner.value = err.message ?: "Pairing failed"
                _metrics.update { it.copy(totalFailedCycles = it.totalFailedCycles + 1) }
            }
        }
    }

    fun sendEncryptedPing() {
        val session = activeSession ?: run {
            _statusBanner.value = "No active encrypted session yet — run Loopback Test or pair two phones."
            return
        }
        viewModelScope.launch {
            val reqId = "ping-" + UUID.randomUUID().toString().take(8)
            val sentMs = System.currentTimeMillis()
            val inner = BridgeFrame(
                type = MessageType.PING,
                flags = FrameFlags.ACK_REQUIRED,
                priority = FramePriority.URGENT,
                sequence = (sentMs and 0xFFFF).toInt(),
                payload = ProtocolPayloads.ping(reqId, sentMs, "bp-live")
            )
            val enc = session.encrypt(inner.encode())
            val outer = BridgeFrame(
                type = MessageType.ENCRYPTED_ENVELOPE,
                flags = FrameFlags.ENCRYPTED,
                priority = FramePriority.URGENT,
                sequence = inner.sequence,
                payload = enc
            )
            val transport = if (settings.value.role == DeviceRole.HOST) hostServer else clientCentral
            transport.sendFrame(outer).onSuccess {
                _metrics.update { it.copy(txFrames = it.txFrames + 1) }
            }
        }
    }

    fun retryConnection() {
        reconnectJob?.cancel()
        backoffPolicy.reset()
        when (settings.value.role) {
            DeviceRole.HOST -> startHostPairingWindow()
            DeviceRole.CLIENT -> startClientScan()
            DeviceRole.UNSET -> Unit
        }
    }

    private fun scheduleReconnectIfAllowed() {
        if (!settings.value.autoReconnect) return
        val delayMs = backoffPolicy.nextDelayMs() ?: return
        _connectionState.value = ConnectionState.RECONNECTING
        _metrics.update { it.copy(reconnectAttempts = backoffPolicy.currentAttempt) }
        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            delay(delayMs)
            startClientScan()
        }
    }

    fun stopActiveRadio() {
        reconnectJob?.cancel()
        qrTimerJob?.cancel()
        frameListenJob?.cancel()
        _activePairingQr.value = null
        _pairingSecondsLeft.value = 0
        viewModelScope.launch {
            hostServer.close()
            clientCentral.close()
            activeSession?.wipeKeys()
            activeSession = null
            runCatching { BridgeForegroundService.stop(app) }
            _connectionState.value = ConnectionState.IDLE
        }
    }

    // --- Real in-app encrypted loopback self-test ---
    fun runEncryptedLoopbackTest() {
        viewModelScope.launch {
            val pair = LoopbackTransportPair(mtu = 247)
            val hostId = "test-host"
            val clientId = "test-client"
            val hostKp = CryptoEngine.generateEphemeralKeyPair()
            val window = PairingWindowController()
            val qr = window.openWindow(
                hostId,
                "SelfTest Host",
                Base64Compat.encode(hostKp.public.encoded)
            )
            val hostJob = async(Dispatchers.Default) {
                val init = pair.hostEnd.incomingFrames.first()
                BridgeHandshakeEngine.hostAcceptPairing(
                    transport = pair.hostEnd,
                    initFrame = init,
                    pairingWindow = window,
                    hostDeviceId = hostId,
                    hostDisplayName = "SelfTest Host",
                    hostPublicKeyBase64 = Base64Compat.encode(hostKp.public.encoded),
                    existingPairingsCount = 0
                )
            }
            val clientJob = async(Dispatchers.Default) {
                BridgeHandshakeEngine.clientPair(
                    transport = pair.clientEnd,
                    qrPayload = qr,
                    clientDeviceId = clientId,
                    clientDisplayName = "SelfTest Client"
                )
            }
            val clientOutcome = clientJob.await()
            val hostOutcome = hostJob.await()

            if (clientOutcome.isSuccess && hostOutcome.isSuccess) {
                val cs = clientOutcome.getOrThrow().session
                val hs = hostOutcome.getOrThrow().session
                val pingStart = System.nanoTime()
                val pingPayload = "loopback-echo-${System.currentTimeMillis()}".toByteArray()
                val ct = cs.encrypt(pingPayload)
                val dec = hs.decrypt(ct)
                val rttMs = ((System.nanoTime() - pingStart) / 1_000_000L).coerceAtLeast(1L)

                // Verify replay attack is rejected!
                val replayRejected = runCatching { hs.decrypt(ct) }.isFailure

                // Verify corrupted packet is rejected!
                val bad = ct.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
                val corruptRejected = runCatching { hs.decrypt(bad) }.isFailure

                cs.wipeKeys()
                hs.wipeKeys()
                pair.hostEnd.close()

                val passed = dec.contentEquals(pingPayload) && replayRejected && corruptRejected
                val report = LoopbackReport(
                    passed = passed,
                    handshakeMs = clientOutcome.getOrThrow().elapsedMs,
                    pingRttMs = rttMs,
                    replayRejected = replayRejected,
                    corruptRejected = corruptRejected,
                    fingerprint = clientOutcome.getOrThrow().transcriptFingerprint,
                    detail = if (passed) {
                        "Verified P-256 ECDH, HKDF-SHA256, AES-256-GCM, replay rejection & CRC tamper rejection."
                    } else {
                        "Self-test assertion failed!"
                    }
                )
                _loopbackReport.value = report
                _metrics.update {
                    it.copy(
                        handshakeCompletedMs = report.handshakeMs,
                        firstPingPongMs = rttMs,
                        rttSamplesMs = (it.rttSamplesMs + rttMs).takeLast(30),
                        txFrames = it.txFrames + 3,
                        rxFrames = it.rxFrames + 3,
                        droppedOrReplayedFrames = it.droppedOrReplayedFrames + if (replayRejected) 1 else 0
                    )
                }
                recordDiagnostic(
                    DiagnosticEvent(
                        timestampMillis = System.currentTimeMillis(),
                        role = settings.value.role,
                        stage = "loopback_test",
                        severity = if (passed) DiagnosticEvent.Severity.INFO else DiagnosticEvent.Severity.ERROR,
                        code = if (passed) "LOOPBACK_PASS" else "LOOPBACK_FAIL",
                        message = "Loopback protocol test passed=$passed (handshake=${report.handshakeMs}ms, replayRejected=$replayRejected, corruptRejected=$corruptRejected)",
                        durationMs = report.handshakeMs,
                        transport = TransportType.LOOPBACK_TEST
                    )
                )
            } else {
                _loopbackReport.value = LoopbackReport(
                    passed = false, handshakeMs = 0, pingRttMs = 0,
                    replayRejected = false, corruptRejected = false, fingerprint = "",
                    detail = "Handshake failed: ${clientOutcome.exceptionOrNull()?.message ?: hostOutcome.exceptionOrNull()?.message}"
                )
            }
        }
    }

    // --- Diagnostics & AI Technician ---
    fun runHealthCheck() {
        viewModelScope.launch {
            refreshCapabilities()
            val cap = _capabilities.value
            val role = settings.value.role
            val events = diagnosticEvents.value
            val met = _metrics.value
            val count = pairedDevices.value.size
            _healthResults.value = technician.runFullHealthCheck(role, cap, events, met, count)
            _diagnoses.value = technician.diagnoseFailures(role, cap, events, met)
        }
    }

    fun executeSafeFix(fixId: String) {
        when (fixId) {
            "restart_ble_session" -> {
                stopActiveRadio()
                retryConnection()
            }
            "restart_pairing_window" -> startHostPairingWindow()
            "run_loopback_test" -> runEncryptedLoopbackTest()
        }
        runHealthCheck()
    }

    fun exportSanitizedDiagnosticsJson(): String =
        DiagnosticExporter.buildSanitizedReport(
            role = settings.value.role,
            capabilities = _capabilities.value,
            metrics = _metrics.value,
            events = diagnosticEvents.value
        )

    fun shareSanitizedDiagnostics(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val json = exportSanitizedDiagnosticsJson()
            val dir = File(context.cacheDir, "diagnostics").apply { mkdirs() }
            val file = File(dir, "bridgephone_diagnostics_${System.currentTimeMillis()}.json")
            file.writeText(json)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Sanitized Diagnostics"))
            }
        }
    }

    fun clearDiagnostics() = viewModelScope.launch {
        diagDao.clearAll()
        runHealthCheck()
    }

    // --- Paired devices management ---
    private suspend fun savePairedDevice(peer: PairedDevice) {
        deviceDao.upsert(
            PairedDeviceEntity(
                deviceId = peer.deviceId,
                displayName = peer.displayName,
                role = peer.role.wireValue,
                fingerprint = peer.fingerprint,
                publicKeyBase64 = peer.publicKeyBase64,
                sealedPsk = secretBox.seal(peer.pskBase64),
                pairedAtMillis = peer.pairedAtMillis,
                lastSeenMillis = peer.lastSeenMillis,
                protocolVersion = peer.protocolVersion,
                capabilitiesCsv = peer.capabilities.joinToString(","),
                preferredTransport = peer.preferredTransport.wireValue,
                revoked = false
            )
        )
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            deviceDao.markRevoked(deviceId)
            if (activeSession?.peerDeviceId == deviceId) {
                activeSession?.wipeKeys()
                activeSession = null
                _connectionState.value = ConnectionState.IDLE
            }
            recordDiagnostic(
                DiagnosticEvent(
                    timestampMillis = System.currentTimeMillis(),
                    role = settings.value.role,
                    stage = "security",
                    severity = DiagnosticEvent.Severity.WARN,
                    code = "DEVICE_REVOKED",
                    message = "Revoked paired device and cleared session keys"
                )
            )
        }
    }

    // --- Backup & Restore via SAF ---
    fun runBackupToSelectedFolder(categories: Set<String>, passphrase: String?) {
        val uriStr = settings.value.backupTreeUri ?: run {
            _statusBanner.value = "Select a destination folder first."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val diagJson = exportSanitizedDiagnosticsJson()
            val (bytes, _) = BackupManager.createBackupZipBytes(
                settings = settings.value,
                pairedDevices = pairedDevices.value,
                sanitizedDiagnosticsJson = diagJson,
                selectedCategories = categories,
                passphrase = passphrase
            )
            val result = BackupManager.writeToSafFolder(
                context = app,
                treeUri = uriStr.toUri(),
                bytes = bytes,
                encrypted = !passphrase.isNullOrBlank(),
                categories = categories
            )
            result.onSuccess { res ->
                _lastBackupResult.value = res
                backupDao.insert(
                    BackupHistoryEntity(
                        createdAtMillis = System.currentTimeMillis(),
                        folderDisplayName = settings.value.backupFolderName ?: "SAF Folder",
                        categoriesCsv = res.categories.joinToString(","),
                        fileName = res.fileName,
                        fileSizeBytes = res.sizeBytes,
                        encrypted = res.encrypted,
                        sha256Hex = res.sha256Hex,
                        verified = res.verified,
                        notes = if (res.encrypted) "AES-256-GCM + PBKDF2" else "Plain interoperable ZIP"
                    )
                )
                _statusBanner.value = "Backup verified: ${res.fileName} (${res.sizeBytes} B)"
            }.onFailure { err ->
                _statusBanner.value = "Backup failed: ${err.message}"
            }
        }
    }

    private fun recordDiagnostic(event: DiagnosticEvent) {
        viewModelScope.launch(Dispatchers.IO) {
            diagDao.insert(
                DiagnosticLogEntity(
                    timestampMillis = event.timestampMillis,
                    role = event.role.wireValue,
                    stage = event.stage,
                    severity = event.severity.name,
                    taxonomyCode = event.taxonomy.code,
                    code = event.code,
                    message = LogSanitizer.sanitize(event.message),
                    gattStatus = event.gattStatus,
                    durationMs = event.durationMs,
                    transport = event.transport?.wireValue
                )
            )
            diagDao.pruneOld()
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (btReceiverRegistered) {
            runCatching { app.unregisterReceiver(bluetoothReceiver) }
        }
        hostServer.stopInternal()
        clientCentral.stopScan()
        activeSession?.wipeKeys()
    }
}
