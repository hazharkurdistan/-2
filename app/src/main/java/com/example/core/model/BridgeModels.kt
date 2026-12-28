package com.example.core.model

enum class DeviceRole(val wireValue: String) {
    UNSET("unset"),
    HOST("host"),
    CLIENT("client");

    companion object {
        fun fromWire(value: String): DeviceRole =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: UNSET
    }
}

enum class ConnectionState(val wireValue: String, val isActiveOrConnecting: Boolean) {
    IDLE("idle", false),
    SEARCHING("searching", true),
    DETECTED("detected", true),
    PAIRING("pairing", true),
    AUTHENTICATING("authenticating", true),
    CONNECTING("connecting", true),
    SYNCING("syncing", true),
    CONNECTED("connected", true),
    RECONNECTING("reconnecting", true),
    ERROR("error", false)
}

enum class TransportType(val wireValue: String, val isEnhanced: Boolean) {
    BLE_GATT("ble_gatt", false),
    BLE_L2CAP("ble_l2cap", true),
    CLASSIC_RFCOMM("classic_rfcomm", true),
    WIFI_DIRECT("wifi_direct", true),
    LOCAL_WIFI_UDP("local_wifi_udp", true),
    LOOPBACK_TEST("loopback_test", false)
}

enum class FeatureStatus(val labelEn: String, val labelFa: String) {
    FULLY_IMPLEMENTED("Fully implemented", "پیاده‌سازی کامل"),
    DEVICE_LIMITED("Device-limited", "وابسته به دستگاه"),
    EXPERIMENTAL("Experimental", "آزمایشی"),
    UNSUPPORTED("Unsupported", "پشتیبانی‌نشده"),
    PLANNED_NEXT_PHASE("Scheduled (after P1 gate)", "برنامه‌ریزی‌شده (پس از تأیید فاز ۱)")
}

enum class FailureTaxonomy(val code: String) {
    NONE("none"),
    UNSUPPORTED_HARDWARE("unsupported_hardware"),
    BLUETOOTH_DISABLED("bluetooth_disabled"),
    PERMISSION_DENIED("permission_denied"),
    SCAN_START_FAILED("scan_start_failed"),
    ADVERTISE_START_FAILED("advertise_start_failed"),
    NOT_DISCOVERABLE("not_discoverable"),
    SERVICE_UUID_MISMATCH("service_uuid_mismatch"),
    GATT_SERVER_ERROR("gatt_server_error"),
    GATT_CLIENT_ERROR("gatt_client_error"),
    STALE_GATT_OBJECT("stale_gatt_object"),
    CONNECTION_STATUS_ERROR("connection_status_error"),
    MTU_FRAMING_MISMATCH("mtu_framing_mismatch"),
    AUTH_KEY_MISMATCH("auth_key_mismatch"),
    PAIRING_EXPIRED("pairing_expired"),
    PAIRING_REJECTED("pairing_rejected"),
    REPLAY_DETECTED("replay_detected"),
    PROTOCOL_VERSION_MISMATCH("protocol_version_mismatch"),
    TIMEOUT("timeout"),
    BACKGROUND_KILLED("background_killed"),
    OEM_BATTERY_RESTRICTION("oem_battery_restriction"),
    PROCESS_DEATH("process_death"),
    TRANSPORT_FALLBACK_FAILED("transport_fallback_failed"),
    UNKNOWN("unknown")
}

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    ENGLISH("en", false),
    PERSIAN("fa", true);

    companion object {
        fun fromCode(code: String): AppLanguage =
            if (code.startsWith("fa", ignoreCase = true)) PERSIAN else ENGLISH
    }
}

enum class CalendarSystem(val code: String) {
    GREGORIAN("gregorian"),
    JALALI("jalali")
}

enum class DigitStyle(val code: String) {
    WESTERN("western"),
    PERSIAN("persian")
}

enum class ThemeMode(val code: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    AMOLED("amoled")
}

enum class FontChoice(val code: String) {
    AUTO("auto"),
    VAZIRMATN("vazirmatn"),
    PLUS_JAKARTA("plus_jakarta"),
    JETBRAINS_MONO("jetbrains_mono")
}

enum class DensityMode(val code: String) {
    COMPACT("compact"),
    STANDARD("standard"),
    COMFORTABLE("comfortable")
}

enum class PermissionState(val code: String) {
    GRANTED("granted"),
    NOT_GRANTED("not_granted"),
    DENIED("denied"),
    RESTRICTED("restricted"),
    NEEDS_SYSTEM_SETTINGS("needs_system_settings"),
    NOT_REQUIRED("not_required")
}

/**
 * Capability flags advertised during protocol version/capability negotiation.
 */
object ProtocolCapabilities {
    const val CONTROL = "control"
    const val DIAL = "dial"
    const val AUDIO_NONE = "audio_none"
    const val AUDIO_LISTEN = "audio_listen"
    const val AUDIO_TWO_WAY = "audio_two_way"
    const val TEXTS = "texts"
    const val CONTACTS = "contacts"
    const val SEND_SMS = "send_sms"
    const val INCREMENTAL_SYNC = "incremental_sync"
    const val SIM_ROUTES = "sim_routes"
    const val RESUME_CALL = "resume_call"
    const val CALL_OWNERSHIP = "call_ownership"
    const val CALL_CONTROLS = "call_controls"
    const val SMS_DELETE = "sms_delete"
    const val CALL_DECLINE_SMS = "call_decline_sms"
    const val NOTIFICATION_ACTIONS = "notification_actions"
    const val CONTACT_MUTATION = "contact_mutation"
    const val SCHEDULED_SMS = "scheduled_sms"
    const val BRIDGE_CHAT = "bridge_chat"
    const val FILE_TRANSFER = "file_transfer"
    const val STATUS_QUERY = "status_query"
    const val TRANSPORT_NEGOTIATION = "transport_negotiation"
    const val DIAGNOSTICS = "diagnostics"

    val P1_HOST_BASE: Set<String> = setOf(
        CONTROL,
        AUDIO_NONE,
        STATUS_QUERY,
        TRANSPORT_NEGOTIATION,
        DIAGNOSTICS
    )

    val P1_CLIENT_BASE: Set<String> = setOf(
        CONTROL,
        AUDIO_NONE,
        STATUS_QUERY,
        TRANSPORT_NEGOTIATION,
        DIAGNOSTICS
    )
}

data class PairedDevice(
    val deviceId: String,
    val displayName: String,
    val role: DeviceRole,
    val fingerprint: String,
    val publicKeyBase64: String,
    val pskBase64: String,
    val pairedAtMillis: Long,
    val lastSeenMillis: Long,
    val protocolVersion: Int,
    val capabilities: Set<String>,
    val preferredTransport: TransportType = TransportType.BLE_GATT,
    val revoked: Boolean = false
) {
    companion object {
        const val MAX_SAVED_PAIRINGS = 8
    }
}

data class DiscoveredHost(
    val address: String,
    val name: String,
    val rssi: Int,
    val serviceUuid: String,
    val pairingWindowOpen: Boolean,
    val protocolVersionHint: Int,
    val seenAtMillis: Long
)

data class DiagnosticEvent(
    val id: Long = 0,
    val timestampMillis: Long,
    val role: DeviceRole,
    val stage: String,
    val severity: Severity,
    val taxonomy: FailureTaxonomy = FailureTaxonomy.NONE,
    val code: String,
    val message: String,
    val gattStatus: Int? = null,
    val durationMs: Long? = null,
    val transport: TransportType? = null
) {
    enum class Severity { INFO, WARN, ERROR }
}

data class ConnectionMetrics(
    val scanStartedAtMs: Long? = null,
    val firstDiscoveryMs: Long? = null,
    val gattConnectedMs: Long? = null,
    val servicesDiscoveredMs: Long? = null,
    val mtuNegotiatedMs: Long? = null,
    val negotiatedMtu: Int = 23,
    val handshakeCompletedMs: Long? = null,
    val firstPingPongMs: Long? = null,
    val syncReadyMs: Long? = null,
    val lastGattStatus: Int? = null,
    val lastErrorTaxonomy: FailureTaxonomy = FailureTaxonomy.NONE,
    val activeTransport: TransportType = TransportType.BLE_GATT,
    val rttSamplesMs: List<Long> = emptyList(),
    val reconnectAttempts: Int = 0,
    val totalSuccessfulCycles: Int = 0,
    val totalFailedCycles: Int = 0,
    val txFrames: Long = 0,
    val rxFrames: Long = 0,
    val droppedOrReplayedFrames: Long = 0
) {
    val medianRttMs: Long?
        get() = percentile(rttSamplesMs, 50)

    val p95RttMs: Long?
        get() = percentile(rttSamplesMs, 95)

    private fun percentile(values: List<Long>, p: Int): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val idx = ((p / 100.0) * (sorted.size - 1)).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }
}

data class DeviceCapabilitiesReport(
    val sdkInt: Int,
    val model: String,
    val manufacturer: String,
    val hasBleFeature: Boolean,
    val isBluetoothEnabled: Boolean,
    val supportsMultipleAdvertising: Boolean,
    val supportsExtendedAdvertising: Boolean,
    val supportsLe2mPhy: Boolean,
    val supportsLeCodedPhy: Boolean,
    val supportsL2capCoc: Boolean,
    val supportsGattServer: Boolean,
    val hasCameraFeature: Boolean,
    val hasBiometricHardware: Boolean,
    val isBatteryOptimizationIgnored: Boolean,
    val bleScanPermissionGranted: Boolean,
    val bleConnectPermissionGranted: Boolean,
    val bleAdvertisePermissionGranted: Boolean,
    val notificationsPermissionGranted: Boolean,
    val cameraPermissionGranted: Boolean
)
