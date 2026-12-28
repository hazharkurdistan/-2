package com.example.transport.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import com.example.core.model.DiagnosticEvent
import com.example.core.model.DeviceRole
import com.example.core.model.DiscoveredHost
import com.example.core.model.FailureTaxonomy
import com.example.core.model.TransportType
import com.example.core.protocol.BridgeFrame
import com.example.core.protocol.BridgeUuids
import com.example.core.protocol.FrameChunkAssembler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Real Android BLE Central / GATT Client for Client mode.
 * Implements sequential GATT operation queue (prevents silent dropped writes),
 * negotiated MTU tracking, duplicate scan debouncing, and stale GATT cleanup.
 */
class BleCentralClient(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onDiagnostic: (DiagnosticEvent) -> Unit
) : BridgeTransport {

    override val transportType: TransportType = TransportType.BLE_GATT

    private val _negotiatedMtu = MutableStateFlow(23)
    override val negotiatedMtu: Int get() = _negotiatedMtu.value
    val negotiatedMtuFlow: StateFlow<Int> = _negotiatedMtu.asStateFlow()

    private val _discoveredHosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredHost>> = _discoveredHosts.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isGattReady = MutableStateFlow(false)
    val isGattReady: StateFlow<Boolean> = _isGattReady.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<BridgeFrame>(extraBufferCapacity = 64)
    override val incomingFrames: Flow<BridgeFrame> = _incomingFrames.asSharedFlow()

    private val discoveredMap = LinkedHashMap<String, DiscoveredHost>()
    private val chunkAssembler = FrameChunkAssembler()
    private val opMutex = Mutex()
    private val transferIdCounter = AtomicInteger(1)

    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private var scanTimeoutJob: Job? = null

    private var pendingConnectDeferred: CompletableDeferred<Unit>? = null
    private var pendingMtuDeferred: CompletableDeferred<Int>? = null
    private var pendingServicesDeferred: CompletableDeferred<Unit>? = null
    private var pendingDescriptorDeferred: CompletableDeferred<Int>? = null
    private var pendingWriteDeferred: CompletableDeferred<Int>? = null

    @SuppressLint("MissingPermission")
    fun startScan(timeoutMs: Long = 20_000L): Result<Unit> {
        if (!BleCapabilityDetector.hasBleScanPermission(context)) {
            emitDiag(
                "scan",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.PERMISSION_DENIED,
                "SCAN_PERM_MISSING",
                "Missing BLUETOOTH_SCAN (or ACCESS_FINE_LOCATION on API <= 30)"
            )
            return Result.failure(SecurityException("Missing BLE scan permission"))
        }
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            emitDiag(
                "scan",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.BLUETOOTH_DISABLED,
                "BT_DISABLED",
                "Bluetooth adapter is disabled"
            )
            return Result.failure(IllegalStateException("Bluetooth disabled"))
        }
        stopScan()
        discoveredMap.clear()
        _discoveredHosts.value = emptyList()

        scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            emitDiag(
                "scan",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.SCAN_START_FAILED,
                "SCANNER_NULL",
                "BluetoothLeScanner unavailable"
            )
            return Result.failure(IllegalStateException("BLE scanner unavailable"))
        }

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(BridgeUuids.SERVICE_UUID))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        return runCatching {
            scanner?.startScan(listOf(filter), settings, scanCallback)
            _isScanning.value = true
            emitDiag(
                "scan",
                DiagnosticEvent.Severity.INFO,
                FailureTaxonomy.NONE,
                "SCAN_STARTED",
                "Scanning for canonical BridgePhone service UUID"
            )
            scanTimeoutJob = scope.launch {
                delay(timeoutMs)
                stopScan()
            }
        }.onFailure { err ->
            emitDiag(
                "scan",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.SCAN_START_FAILED,
                "SCAN_THROW",
                "Failed to start scan: ${err.message}"
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        if (_isScanning.value && BleCapabilityDetector.hasBleScanPermission(context)) {
            runCatching { scanner?.stopScan(scanCallback) }
        }
        _isScanning.value = false
    }

    @SuppressLint("MissingPermission")
    suspend fun connectToHost(address: String, timeoutMs: Long = 15_000L): Result<Int> = opMutex.withLock {
        runCatching {
            if (!BleCapabilityDetector.hasBleConnectPermission(context)) {
                throw SecurityException("Missing BLUETOOTH_CONNECT permission")
            }
            stopScan()
            closeGattInternal()

            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: throw IllegalStateException("Bluetooth adapter unavailable")
            val device: BluetoothDevice = adapter.getRemoteDevice(address)

            val connectDef = CompletableDeferred<Unit>().also { pendingConnectDeferred = it }
            emitDiag(
                "connect",
                DiagnosticEvent.Severity.INFO,
                FailureTaxonomy.NONE,
                "CONNECT_GATT",
                "Initiating direct LE GATT connection (autoConnect=false)"
            )
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            withTimeout(timeoutMs) { connectDef.await() }

            // Request high MTU; always use ACTUAL negotiated value!
            val mtuDef = CompletableDeferred<Int>().also { pendingMtuDeferred = it }
            val mtuReqOk = gatt?.requestMtu(517) == true
            val actualMtu = if (mtuReqOk) {
                runCatching { withTimeout(4_000L) { mtuDef.await() } }.getOrDefault(23)
            } else {
                23
            }
            _negotiatedMtu.value = actualMtu.coerceAtLeast(23)

            // Discover services sequentially after MTU settles
            val svcDef = CompletableDeferred<Unit>().also { pendingServicesDeferred = it }
            if (gatt?.discoverServices() != true) {
                throw IOException("discoverServices() returned false")
            }
            withTimeout(timeoutMs) { svcDef.await() }

            val service = gatt?.getService(BridgeUuids.SERVICE_UUID)
                ?: throw IOException("Canonical BridgePhone service UUID not found on peer")
            rxCharacteristic = service.getCharacteristic(BridgeUuids.CHAR_RX_UUID)
                ?: throw IOException("RX characteristic missing on Host")
            txCharacteristic = service.getCharacteristic(BridgeUuids.CHAR_TX_UUID)
                ?: throw IOException("TX characteristic missing on Host")

            val tx = txCharacteristic!!
            gatt?.setCharacteristicNotification(tx, true)
            val cccd = tx.getDescriptor(BridgeUuids.DESCRIPTOR_CCCD_UUID)
            if (cccd != null) {
                val descDef = CompletableDeferred<Int>().also { pendingDescriptorDeferred = it }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt?.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt?.writeDescriptor(cccd)
                }
                val descStatus = withTimeout(5_000L) { descDef.await() }
                if (descStatus != BluetoothGatt.GATT_SUCCESS) {
                    throw IOException("CCCD enable failed: ${BleCapabilityDetector.gattStatusLabel(descStatus)}")
                }
            }
            _isGattReady.value = true
            emitDiag(
                "gatt_ready",
                DiagnosticEvent.Severity.INFO,
                FailureTaxonomy.NONE,
                "GATT_READY",
                "GATT ready with negotiated MTU=${_negotiatedMtu.value}"
            )
            _negotiatedMtu.value
        }.onFailure { err ->
            _isGattReady.value = false
            closeGattInternal()
            emitDiag(
                "connect",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.GATT_CLIENT_ERROR,
                "CONNECT_FAILED",
                "GATT connect sequence failed: ${err.message}"
            )
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendFrame(frame: BridgeFrame): Result<Unit> = opMutex.withLock {
        val activeGatt = gatt ?: return Result.failure(IllegalStateException("GATT not connected"))
        val rx = rxCharacteristic ?: return Result.failure(IllegalStateException("RX characteristic missing"))
        if (!BleCapabilityDetector.hasBleConnectPermission(context)) {
            return Result.failure(SecurityException("Missing BLUETOOTH_CONNECT"))
        }
        val payloadPerChunk = (_negotiatedMtu.value - 3 - BridgeFrame.CHUNK_HEADER_BYTES).coerceAtLeast(14)
        val chunks = frame.toChunks(transferIdCounter.getAndIncrement(), payloadPerChunk)
        return runCatching {
            for (chunk in chunks) {
                val writeDef = CompletableDeferred<Int>().also { pendingWriteDeferred = it }
                val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    activeGatt.writeCharacteristic(
                        rx,
                        chunk,
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    ) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    @Suppress("DEPRECATION")
                    rx.value = chunk
                    @Suppress("DEPRECATION")
                    activeGatt.writeCharacteristic(rx)
                }
                if (!started) throw IOException("writeCharacteristic could not be queued")
                val status = withTimeout(5_000L) { writeDef.await() }
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    throw IOException("GATT write error: ${BleCapabilityDetector.gattStatusLabel(status)}")
                }
            }
        }
    }

    override suspend fun close() {
        stopScan()
        closeGattInternal()
    }

    @SuppressLint("MissingPermission")
    private fun closeGattInternal() {
        _isGattReady.value = false
        rxCharacteristic = null
        txCharacteristic = null
        pendingConnectDeferred?.cancel()
        pendingMtuDeferred?.cancel()
        pendingServicesDeferred?.cancel()
        pendingDescriptorDeferred?.cancel()
        pendingWriteDeferred?.cancel()
        runCatching {
            if (BleCapabilityDetector.hasBleConnectPermission(context)) {
                gatt?.disconnect()
                gatt?.close()
            }
        }
        gatt = null
        chunkAssembler.clear()
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val addr = device.address ?: return
            val data = result.scanRecord?.getServiceData(ParcelUuid(BridgeUuids.SERVICE_UUID))
            val versionHint = data?.getOrNull(0)?.toInt() ?: BridgeUuids.PROTOCOL_VERSION_CURRENT
            val pairingOpen = data?.getOrNull(1)?.toInt() == 1
            val safeName = if (BleCapabilityDetector.hasBleConnectPermission(context)) {
                result.scanRecord?.deviceName ?: device.name ?: "BridgePhone Host"
            } else {
                "BridgePhone Host"
            }
            val isNew = !discoveredMap.containsKey(addr)
            discoveredMap[addr] = DiscoveredHost(
                address = addr,
                name = safeName,
                rssi = result.rssi,
                serviceUuid = BridgeUuids.SERVICE_UUID_STRING,
                pairingWindowOpen = pairingOpen,
                protocolVersionHint = versionHint,
                seenAtMillis = System.currentTimeMillis()
            )
            _discoveredHosts.value = discoveredMap.values.sortedByDescending { it.rssi }
            if (isNew) {
                emitDiag(
                    "discovery",
                    DiagnosticEvent.Severity.INFO,
                    FailureTaxonomy.NONE,
                    "HOST_DETECTED",
                    "Detected BridgePhone Host (RSSI=${result.rssi} dBm, pairingOpen=$pairingOpen)"
                )
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
            emitDiag(
                "scan",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.SCAN_START_FAILED,
                "SCAN_ERR_$errorCode",
                "BLE scan failed with errorCode=$errorCode"
            )
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                emitDiag(
                    "connect",
                    DiagnosticEvent.Severity.INFO,
                    FailureTaxonomy.NONE,
                    "CONNECTED",
                    "GATT connected (${BleCapabilityDetector.gattStatusLabel(status)})",
                    gattStatus = status
                )
                pendingConnectDeferred?.complete(Unit)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                _isGattReady.value = false
                emitDiag(
                    "connect",
                    DiagnosticEvent.Severity.WARN,
                    if (status == 0) FailureTaxonomy.NONE else FailureTaxonomy.CONNECTION_STATUS_ERROR,
                    "DISCONNECTED",
                    "GATT disconnected (${BleCapabilityDetector.gattStatusLabel(status)})",
                    gattStatus = status
                )
                pendingConnectDeferred?.completeExceptionally(
                    IOException("Disconnected (${BleCapabilityDetector.gattStatusLabel(status)})")
                )
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                pendingMtuDeferred?.complete(mtu)
            } else {
                pendingMtuDeferred?.complete(23)
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                pendingServicesDeferred?.complete(Unit)
            } else {
                pendingServicesDeferred?.completeExceptionally(
                    IOException("Service discovery failed: ${BleCapabilityDetector.gattStatusLabel(status)}")
                )
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            pendingDescriptorDeferred?.complete(status)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            pendingWriteDeferred?.complete(status)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingChunk(characteristic, value)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            val value = characteristic.value ?: return
            handleIncomingChunk(characteristic, value)
        }

        private fun handleIncomingChunk(characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (characteristic.uuid != BridgeUuids.CHAR_TX_UUID) return
            runCatching {
                val complete = chunkAssembler.onChunkReceived(value)
                if (complete != null) {
                    _incomingFrames.tryEmit(BridgeFrame.decode(complete))
                }
            }.onFailure { err ->
                emitDiag(
                    "rx_decode",
                    DiagnosticEvent.Severity.WARN,
                    FailureTaxonomy.MTU_FRAMING_MISMATCH,
                    "RX_BAD_FRAME",
                    "Dropped invalid Host frame: ${err.message}"
                )
            }
        }
    }

    private fun emitDiag(
        stage: String,
        severity: DiagnosticEvent.Severity,
        taxonomy: FailureTaxonomy,
        code: String,
        message: String,
        gattStatus: Int? = null
    ) {
        onDiagnostic(
            DiagnosticEvent(
                timestampMillis = System.currentTimeMillis(),
                role = DeviceRole.CLIENT,
                stage = stage,
                severity = severity,
                taxonomy = taxonomy,
                code = code,
                message = message,
                gattStatus = gattStatus,
                transport = TransportType.BLE_GATT
            )
        )
    }
}
