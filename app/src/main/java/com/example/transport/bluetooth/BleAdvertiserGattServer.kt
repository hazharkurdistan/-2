package com.example.transport.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import com.example.core.model.DiagnosticEvent
import com.example.core.model.DeviceRole
import com.example.core.model.FailureTaxonomy
import com.example.core.model.TransportType
import com.example.core.protocol.BridgeFrame
import com.example.core.protocol.BridgeUuids
import com.example.core.protocol.FrameChunkAssembler
import com.example.core.protocol.StreamFrameDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

/**
 * Real Android BLE Peripheral + GATT Server + optional L2CAP CoC Server (API 29+) for Host mode.
 * Single canonical UUID source: [BridgeUuids].
 */
class BleAdvertiserGattServer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onDiagnostic: (DiagnosticEvent) -> Unit
) : BridgeTransport {

    override val transportType: TransportType
        get() = if (l2capSocketActive) TransportType.BLE_L2CAP else TransportType.BLE_GATT

    private val _negotiatedMtu = MutableStateFlow(23)
    override val negotiatedMtu: Int get() = _negotiatedMtu.value
    val negotiatedMtuFlow: StateFlow<Int> = _negotiatedMtu.asStateFlow()

    private val _connectedClientAddress = MutableStateFlow<String?>(null)
    val connectedClientAddress: StateFlow<String?> = _connectedClientAddress.asStateFlow()

    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<BridgeFrame>(extraBufferCapacity = 64)
    override val incomingFrames: Flow<BridgeFrame> = _incomingFrames.asSharedFlow()

    private val chunkAssembler = FrameChunkAssembler()
    private val streamDecoder = StreamFrameDecoder()
    private val txMutex = Mutex()
    private val transferIdCounter = AtomicInteger(1)

    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private var wakeCharacteristic: BluetoothGattCharacteristic? = null
    private var psmCharacteristic: BluetoothGattCharacteristic? = null
    private var activeClient: BluetoothDevice? = null

    private var l2capServerSocket: BluetoothServerSocket? = null
    private var l2capAcceptJob: Job? = null
    private var l2capSocketActive: Boolean = false
    private var l2capOutputStream: java.io.OutputStream? = null
    private var l2capPsm: Int = 0

    @Volatile
    private var advertisingPairingOpen: Boolean = false

    @SuppressLint("MissingPermission")
    fun start(pairingWindowOpen: Boolean): Result<Unit> {
        advertisingPairingOpen = pairingWindowOpen
        if (!BleCapabilityDetector.hasBleAdvertisePermission(context) ||
            !BleCapabilityDetector.hasBleConnectPermission(context)
        ) {
            emitDiag(
                "host_start",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.PERMISSION_DENIED,
                "BT_PERM_MISSING",
                "Missing BLUETOOTH_ADVERTISE or BLUETOOTH_CONNECT permission"
            )
            return Result.failure(SecurityException("Missing BLE Host permissions"))
        }

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            emitDiag(
                "host_start",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.BLUETOOTH_DISABLED,
                "BT_DISABLED",
                "Bluetooth adapter is disabled or unavailable"
            )
            return Result.failure(IllegalStateException("Bluetooth is disabled"))
        }

        // Rebuild cleanly to eliminate stale GATT server objects
        stopInternal()

        val server = runCatching {
            btManager.openGattServer(context, gattServerCallback)
        }.getOrNull() ?: run {
            emitDiag(
                "gatt_server",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.GATT_SERVER_ERROR,
                "GATT_OPEN_NULL",
                "openGattServer returned null"
            )
            return Result.failure(IllegalStateException("Could not open GATT server"))
        }
        gattServer = server

        // Optional L2CAP CoC server (API 29+)
        startL2capListenerIfSupported(adapter)

        val service = buildBridgeGattService()
        val added = server.addService(service)
        emitDiag(
            "gatt_service",
            if (added) DiagnosticEvent.Severity.INFO else DiagnosticEvent.Severity.ERROR,
            if (added) FailureTaxonomy.NONE else FailureTaxonomy.GATT_SERVER_ERROR,
            if (added) "SERVICE_ADDED" else "SERVICE_ADD_FAIL",
            "GATT primary service registration result=$added (L2CAP PSM=$l2capPsm)"
        )

        if (!adapter.isMultipleAdvertisementSupported) {
            emitDiag(
                "advertise",
                DiagnosticEvent.Severity.WARN,
                FailureTaxonomy.UNSUPPORTED_HARDWARE,
                "MULTI_ADV_UNSUPPORTED",
                "Hardware reports isMultipleAdvertisementSupported=false; trying legacy advertising"
            )
        }

        advertiser = adapter.bluetoothLeAdvertiser
        if (advertiser == null) {
            emitDiag(
                "advertise",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.ADVERTISE_START_FAILED,
                "ADV_NULL",
                "BluetoothLeAdvertiser unavailable on this device"
            )
            return Result.failure(IllegalStateException("BLE advertising not supported"))
        }

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true)
            .setTimeout(0)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .build()

        // Keep legacy 31-byte adv packet lean so it never fails with ADVERTISE_FAILED_DATA_TOO_LARGE
        val advData = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(BridgeUuids.SERVICE_UUID))
            .build()

        // Put compact protocol metadata in scan response (1 byte version + 1 byte pairing flag)
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(pairingWindowOpen)
            .addServiceData(
                ParcelUuid(BridgeUuids.SERVICE_UUID),
                byteArrayOf(
                    BridgeUuids.PROTOCOL_VERSION_CURRENT.toByte(),
                    if (pairingWindowOpen) 1 else 0
                )
            )
            .build()

        return runCatching {
            advertiser?.startAdvertising(settings, advData, scanResponse, advertiseCallback)
            emitDiag(
                "advertise",
                DiagnosticEvent.Severity.INFO,
                FailureTaxonomy.NONE,
                "ADV_REQUESTED",
                "BLE advertising requested for canonical UUID (pairingOpen=$pairingWindowOpen)"
            )
        }.onFailure { err ->
            emitDiag(
                "advertise",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.ADVERTISE_START_FAILED,
                "ADV_THROW",
                "Advertising failed: ${err.message}"
            )
        }
    }

    private fun buildBridgeGattService(): BluetoothGattService {
        val service = BluetoothGattService(
            BridgeUuids.SERVICE_UUID,
            BluetoothGattService.SERVICE_TYPE_PRIMARY
        )

        val rx = BluetoothGattCharacteristic(
            BridgeUuids.CHAR_RX_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )

        val tx = BluetoothGattCharacteristic(
            BridgeUuids.CHAR_TX_UUID,
            BluetoothGattCharacteristic.PROPERTY_INDICATE or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ
        ).apply {
            addDescriptor(
                BluetoothGattDescriptor(
                    BridgeUuids.DESCRIPTOR_CCCD_UUID,
                    BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
                )
            )
        }

        val wake = BluetoothGattCharacteristic(
            BridgeUuids.CHAR_WAKE_UUID,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ
        ).apply {
            addDescriptor(
                BluetoothGattDescriptor(
                    BridgeUuids.DESCRIPTOR_CCCD_UUID,
                    BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
                )
            )
        }

        val psm = BluetoothGattCharacteristic(
            BridgeUuids.CHAR_L2CAP_PSM_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ,
            BluetoothGattCharacteristic.PERMISSION_READ
        )

        // Dedicated transport-only audio characteristics (does NOT expose PSTN call audio)
        val audioTx = BluetoothGattCharacteristic(
            BridgeUuids.CHAR_AUDIO_TX_UUID,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ
        )
        val audioRx = BluetoothGattCharacteristic(
            BridgeUuids.CHAR_AUDIO_RX_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )

        txCharacteristic = tx
        wakeCharacteristic = wake
        psmCharacteristic = psm

        service.addCharacteristic(rx)
        service.addCharacteristic(tx)
        service.addCharacteristic(wake)
        service.addCharacteristic(psm)
        service.addCharacteristic(audioTx)
        service.addCharacteristic(audioRx)
        return service
    }

    @SuppressLint("MissingPermission")
    private fun startL2capListenerIfSupported(adapter: BluetoothAdapter) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val serverSocket = adapter.listenUsingInsecureL2capChannel()
            l2capServerSocket = serverSocket
            l2capPsm = serverSocket.psm
            l2capAcceptJob = scope.launch(Dispatchers.IO) {
                try {
                    val socket = serverSocket.accept()
                    l2capSocketActive = true
                    l2capOutputStream = socket.outputStream
                    emitDiag(
                        "l2cap_accept",
                        DiagnosticEvent.Severity.INFO,
                        FailureTaxonomy.NONE,
                        "L2CAP_CONNECTED",
                        "L2CAP CoC stream established on PSM=$l2capPsm"
                    )
                    val input = socket.inputStream
                    val buf = ByteArray(4096)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        val frames = streamDecoder.feed(buf.copyOf(read))
                        frames.forEach { _incomingFrames.tryEmit(it) }
                    }
                } catch (e: IOException) {
                    l2capSocketActive = false
                    l2capOutputStream = null
                    emitDiag(
                        "l2cap_io",
                        DiagnosticEvent.Severity.WARN,
                        FailureTaxonomy.TRANSPORT_FALLBACK_FAILED,
                        "L2CAP_CLOSED",
                        "L2CAP stream closed; GATT fallback stays active"
                    )
                }
            }
        }.onFailure {
            l2capPsm = 0
            emitDiag(
                "l2cap_listen",
                DiagnosticEvent.Severity.INFO,
                FailureTaxonomy.NONE,
                "L2CAP_UNAVAILABLE",
                "L2CAP CoC listener unavailable; using GATT fallback"
            )
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendFrame(frame: BridgeFrame): Result<Unit> = txMutex.withLock {
        if (!BleCapabilityDetector.hasBleConnectPermission(context)) {
            return Result.failure(SecurityException("Missing BLUETOOTH_CONNECT"))
        }
        val out = l2capOutputStream
        if (l2capSocketActive && out != null) {
            return runCatching {
                out.write(frame.encode())
                out.flush()
            }
        }
        val server = gattServer ?: return Result.failure(IllegalStateException("GATT server closed"))
        val device = activeClient ?: return Result.failure(IllegalStateException("No connected client"))
        val tx = txCharacteristic ?: return Result.failure(IllegalStateException("TX characteristic missing"))
        val payloadPerChunk = (_negotiatedMtu.value - 3 - BridgeFrame.CHUNK_HEADER_BYTES).coerceAtLeast(14)
        val chunks = frame.toChunks(transferIdCounter.getAndIncrement(), payloadPerChunk)
        return runCatching {
            for (chunk in chunks) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val status = server.notifyCharacteristicChanged(device, tx, false, chunk)
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        throw IOException("notifyCharacteristicChanged failed status=$status")
                    }
                } else {
                    @Suppress("DEPRECATION")
                    tx.value = chunk
                    @Suppress("DEPRECATION")
                    val ok = server.notifyCharacteristicChanged(device, tx, false)
                    if (!ok) throw IOException("notifyCharacteristicChanged returned false")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun sendWakePing() {
        val server = gattServer ?: return
        val device = activeClient ?: return
        val wake = wakeCharacteristic ?: return
        if (!BleCapabilityDetector.hasBleConnectPermission(context)) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                server.notifyCharacteristicChanged(device, wake, false, byteArrayOf(1))
            } else {
                @Suppress("DEPRECATION")
                wake.value = byteArrayOf(1)
                @Suppress("DEPRECATION")
                server.notifyCharacteristicChanged(device, wake, false)
            }
        }
    }

    override suspend fun close() {
        stopInternal()
    }

    @SuppressLint("MissingPermission")
    fun stopInternal() {
        l2capAcceptJob?.cancel()
        l2capAcceptJob = null
        l2capSocketActive = false
        l2capOutputStream = null
        runCatching { l2capServerSocket?.close() }
        l2capServerSocket = null
        l2capPsm = 0
        runCatching {
            if (BleCapabilityDetector.hasBleAdvertisePermission(context)) {
                advertiser?.stopAdvertising(advertiseCallback)
            }
        }
        _isAdvertising.value = false
        runCatching {
            if (BleCapabilityDetector.hasBleConnectPermission(context)) {
                gattServer?.close()
            }
        }
        gattServer = null
        activeClient = null
        _connectedClientAddress.value = null
        chunkAssembler.clear()
        streamDecoder.reset()
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            _isAdvertising.value = true
            emitDiag(
                "advertise",
                DiagnosticEvent.Severity.INFO,
                FailureTaxonomy.NONE,
                "ADV_ACTIVE",
                "BLE advertising active (low latency, connectable)"
            )
        }

        override fun onStartFailure(errorCode: Int) {
            _isAdvertising.value = false
            val reason = when (errorCode) {
                ADVERTISE_FAILED_DATA_TOO_LARGE -> "DATA_TOO_LARGE"
                ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "TOO_MANY_ADVERTISERS"
                ADVERTISE_FAILED_ALREADY_STARTED -> "ALREADY_STARTED"
                ADVERTISE_FAILED_INTERNAL_ERROR -> "INTERNAL_ERROR"
                ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "FEATURE_UNSUPPORTED"
                else -> "CODE_$errorCode"
            }
            emitDiag(
                "advertise",
                DiagnosticEvent.Severity.ERROR,
                FailureTaxonomy.ADVERTISE_START_FAILED,
                reason,
                "BLE advertising failed: $reason ($errorCode)"
            )
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                activeClient = device
                _connectedClientAddress.value = device.address
                emitDiag(
                    "gatt_server",
                    DiagnosticEvent.Severity.INFO,
                    FailureTaxonomy.NONE,
                    "CLIENT_CONNECTED",
                    "Client connected (${BleCapabilityDetector.gattStatusLabel(status)})",
                    gattStatus = status
                )
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                if (activeClient?.address == device.address) {
                    activeClient = null
                    _connectedClientAddress.value = null
                    chunkAssembler.clear()
                }
                emitDiag(
                    "gatt_server",
                    DiagnosticEvent.Severity.WARN,
                    if (status == 0) FailureTaxonomy.NONE else FailureTaxonomy.CONNECTION_STATUS_ERROR,
                    "CLIENT_DISCONNECTED",
                    "Client disconnected (${BleCapabilityDetector.gattStatusLabel(status)})",
                    gattStatus = status
                )
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            _negotiatedMtu.value = mtu.coerceAtLeast(23)
            emitDiag(
                "mtu",
                DiagnosticEvent.Severity.INFO,
                FailureTaxonomy.NONE,
                "MTU_CHANGED",
                "Negotiated MTU=$mtu bytes"
            )
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            val value = if (characteristic.uuid == BridgeUuids.CHAR_L2CAP_PSM_UUID) {
                if (l2capPsm > 0) {
                    ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(l2capPsm.toShort()).array()
                } else {
                    ByteArray(0)
                }
            } else {
                ByteArray(0)
            }
            val slice = if (offset < value.size) value.copyOfRange(offset, value.size) else ByteArray(0)
            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
        }

        @SuppressLint("MissingPermission")
        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            }
            emitDiag(
                "cccd",
                DiagnosticEvent.Severity.INFO,
                FailureTaxonomy.NONE,
                "CCCD_SUBSCRIBED",
                "Client subscribed to TX/Wake notifications"
            )
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
            }
            if (characteristic.uuid == BridgeUuids.CHAR_RX_UUID && value != null) {
                runCatching {
                    val complete = chunkAssembler.onChunkReceived(value)
                    if (complete != null) {
                        val frame = BridgeFrame.decode(complete)
                        _incomingFrames.tryEmit(frame)
                    }
                }.onFailure { err ->
                    emitDiag(
                        "rx_decode",
                        DiagnosticEvent.Severity.WARN,
                        FailureTaxonomy.MTU_FRAMING_MISMATCH,
                        "RX_BAD_FRAME",
                        "Dropped invalid frame/chunk: ${err.message}"
                    )
                }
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
                role = DeviceRole.HOST,
                stage = stage,
                severity = severity,
                taxonomy = taxonomy,
                code = code,
                message = message,
                gattStatus = gattStatus,
                transport = transportType
            )
        )
    }
}
