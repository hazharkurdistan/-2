package com.example.transport.bluetooth

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.core.model.DeviceCapabilitiesReport

/**
 * API-aware runtime detector for Bluetooth LE peripheral/central, L2CAP CoC,
 * permissions, biometric hardware, camera, and battery optimization state.
 */
object BleCapabilityDetector {

    fun requiredBluetoothPermissions(forHost: Boolean): List<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (forHost) {
                listOf(
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                    Manifest.permission.BLUETOOTH_CONNECT
                )
            } else {
                listOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                )
            }
        } else {
            // Android 11 and below require ACCESS_FINE_LOCATION for BLE scanning
            if (forHost) emptyList() else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasBleScanPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            isGranted(context, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasBleConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            isGranted(context, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            true
        }
    }

    fun hasBleAdvertisePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            isGranted(context, Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            true
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
    }

    fun hasCameraPermission(context: Context): Boolean =
        isGranted(context, Manifest.permission.CAMERA)

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun inspect(context: Context): DeviceCapabilitiesReport {
        val pm = context.packageManager
        val hasBle = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        val hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        val hasBio = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                (pm.hasSystemFeature(PackageManager.FEATURE_FACE) ||
                    pm.hasSystemFeature(PackageManager.FEATURE_IRIS)))

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
        val btEnabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
        val multiAdv = runCatching { adapter?.isMultipleAdvertisementSupported == true }.getOrDefault(false)
        val extAdv = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { adapter?.isLeExtendedAdvertisingSupported == true }.getOrDefault(false)
        } else false
        val le2m = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { adapter?.isLe2MPhySupported == true }.getOrDefault(false)
        } else false
        val leCoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { adapter?.isLeCodedPhySupported == true }.getOrDefault(false)
        } else false
        val l2capCoc = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasBle
        val gattServerSupported = hasBle && btManager != null

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBatteryOpt = runCatching {
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)

        return DeviceCapabilitiesReport(
            sdkInt = Build.VERSION.SDK_INT,
            model = Build.MODEL.orEmpty().ifBlank { "Unknown" },
            manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Unknown" },
            hasBleFeature = hasBle,
            isBluetoothEnabled = btEnabled,
            supportsMultipleAdvertising = multiAdv,
            supportsExtendedAdvertising = extAdv,
            supportsLe2mPhy = le2m,
            supportsLeCodedPhy = leCoded,
            supportsL2capCoc = l2capCoc,
            supportsGattServer = gattServerSupported,
            hasCameraFeature = hasCamera,
            hasBiometricHardware = hasBio,
            isBatteryOptimizationIgnored = ignoringBatteryOpt,
            bleScanPermissionGranted = hasBleScanPermission(context),
            bleConnectPermissionGranted = hasBleConnectPermission(context),
            bleAdvertisePermissionGranted = hasBleAdvertisePermission(context),
            notificationsPermissionGranted = hasNotificationPermission(context),
            cameraPermissionGranted = hasCameraPermission(context)
        )
    }

    fun gattStatusLabel(status: Int): String = when (status) {
        0 -> "GATT_SUCCESS (0)"
        2 -> "GATT_READ_NOT_PERMITTED (2)"
        3 -> "GATT_WRITE_NOT_PERMITTED (3)"
        5 -> "GATT_INSUFFICIENT_AUTHENTICATION (5)"
        8 -> "GATT_CONN_TIMEOUT (8)"
        13 -> "GATT_INVALID_ATTRIBUTE_LENGTH (13)"
        19 -> "GATT_CONN_TERMINATE_PEER_USER (19)"
        22 -> "GATT_CONN_TERMINATE_LOCAL_HOST (22)"
        34 -> "GATT_CONN_LMP_TIMEOUT (34)"
        62 -> "GATT_CONN_FAIL_ESTABLISH (62)"
        133 -> "GATT_ERROR (133)"
        143 -> "GATT_CONNECTION_CONGESTED (143)"
        257 -> "GATT_FAILURE (257)"
        else -> "GATT_STATUS ($status)"
    }
}
