package com.example.feature.diagnostics

import com.example.core.common.LogSanitizer
import com.example.core.common.SimpleJson
import com.example.core.model.ConnectionMetrics
import com.example.core.model.DeviceCapabilitiesReport
import com.example.core.model.DeviceRole
import com.example.core.model.DiagnosticEvent
import com.example.core.model.FailureTaxonomy
import com.example.core.protocol.BridgeFrame
import com.example.core.protocol.BridgeUuids
import com.example.core.protocol.ProtocolTestVectors
import com.example.core.security.CryptoEngine
import com.example.core.security.EncryptedSession
import com.example.core.security.QrPairingPayload

data class HealthCheckResult(
    val id: String,
    val titleEn: String,
    val titleFa: String,
    val status: CheckStatus,
    val detailEn: String,
    val detailFa: String,
    val confidencePercent: Int,
    val taxonomy: FailureTaxonomy = FailureTaxonomy.NONE,
    val suggestedFixId: String? = null
) {
    enum class CheckStatus { PASS, WARN, FAIL, INFO }
}

data class TechnicianDiagnosis(
    val subsystem: String,
    val rootCauseEn: String,
    val rootCauseFa: String,
    val confidencePercent: Int,
    val confirmed: Boolean,
    val recommendedFixEn: String,
    val recommendedFixFa: String,
    val safeAutoFixId: String? = null,
    val taxonomy: FailureTaxonomy
)

/**
 * Pluggable interface for the built-in BridgePhone AI Technician.
 * Works completely offline with [LocalRuleTechnicianProvider].
 * Optional user-authorized cloud providers can plug into this abstraction in Phase 8.
 */
interface TechnicianAiProvider {
    val providerName: String
    val requiresCloud: Boolean

    fun runFullHealthCheck(
        role: DeviceRole,
        capabilities: DeviceCapabilitiesReport,
        recentEvents: List<DiagnosticEvent>,
        metrics: ConnectionMetrics,
        pairedCount: Int
    ): List<HealthCheckResult>

    fun diagnoseFailures(
        role: DeviceRole,
        capabilities: DeviceCapabilitiesReport,
        recentEvents: List<DiagnosticEvent>,
        metrics: ConnectionMetrics
    ): List<TechnicianDiagnosis>
}

class LocalRuleTechnicianProvider : TechnicianAiProvider {
    override val providerName: String = "BridgePhone Local Engine (Offline)"
    override val requiresCloud: Boolean = false

    override fun runFullHealthCheck(
        role: DeviceRole,
        capabilities: DeviceCapabilitiesReport,
        recentEvents: List<DiagnosticEvent>,
        metrics: ConnectionMetrics,
        pairedCount: Int
    ): List<HealthCheckResult> {
        val results = mutableListOf<HealthCheckResult>()

        // 1. Bluetooth Hardware
        results.add(
            HealthCheckResult(
                id = "bt_hw",
                titleEn = "Bluetooth LE Hardware",
                titleFa = "سخت‌افزار بلوتوث کم‌مصرف (BLE)",
                status = if (capabilities.hasBleFeature) HealthCheckResult.CheckStatus.PASS else HealthCheckResult.CheckStatus.FAIL,
                detailEn = if (capabilities.hasBleFeature) "BLE supported (L2CAP CoC=${capabilities.supportsL2capCoc}, 2M PHY=${capabilities.supportsLe2mPhy})"
                else "Device reports no BLE hardware feature",
                detailFa = if (capabilities.hasBleFeature) "BLE پشتیبانی می‌شود (L2CAP=${capabilities.supportsL2capCoc})"
                else "سخت‌افزار BLE در این دستگاه گزارش نشده است",
                confidencePercent = 99,
                taxonomy = if (capabilities.hasBleFeature) FailureTaxonomy.NONE else FailureTaxonomy.UNSUPPORTED_HARDWARE
            )
        )

        // 2. Bluetooth Adapter State
        results.add(
            HealthCheckResult(
                id = "bt_adapter",
                titleEn = "Bluetooth Adapter",
                titleFa = "وضعیت آداپتور بلوتوث",
                status = if (capabilities.isBluetoothEnabled) HealthCheckResult.CheckStatus.PASS else HealthCheckResult.CheckStatus.FAIL,
                detailEn = if (capabilities.isBluetoothEnabled) "Bluetooth is ON and ready" else "Bluetooth is currently turned OFF",
                detailFa = if (capabilities.isBluetoothEnabled) "بلوتوث روشن و آماده است" else "بلوتوث هم‌اکنون خاموش است",
                confidencePercent = 100,
                taxonomy = if (capabilities.isBluetoothEnabled) FailureTaxonomy.NONE else FailureTaxonomy.BLUETOOTH_DISABLED,
                suggestedFixId = if (capabilities.isBluetoothEnabled) null else "open_bt_settings"
            )
        )

        // 3. Role-specific BLE Permissions
        val permOk = when (role) {
            DeviceRole.HOST -> capabilities.bleAdvertisePermissionGranted && capabilities.bleConnectPermissionGranted
            DeviceRole.CLIENT -> capabilities.bleScanPermissionGranted && capabilities.bleConnectPermissionGranted
            DeviceRole.UNSET -> capabilities.bleScanPermissionGranted && capabilities.bleConnectPermissionGranted
        }
        results.add(
            HealthCheckResult(
                id = "bt_perms",
                titleEn = "Nearby Devices Permissions",
                titleFa = "مجوزهای دستگاه‌های نزدیک",
                status = if (permOk) HealthCheckResult.CheckStatus.PASS else HealthCheckResult.CheckStatus.FAIL,
                detailEn = if (permOk) "Required BLE permissions granted for API ${capabilities.sdkInt}"
                else "Missing BLE permission(s): scan=${capabilities.bleScanPermissionGranted}, connect=${capabilities.bleConnectPermissionGranted}, adv=${capabilities.bleAdvertisePermissionGranted}",
                detailFa = if (permOk) "تمام مجوزهای بلوتوث موردنیاز فعال هستند"
                else "مجوز بلوتوث ناقص است؛ ابتدا از مرکز مجوزها تأیید کنید",
                confidencePercent = 100,
                taxonomy = if (permOk) FailureTaxonomy.NONE else FailureTaxonomy.PERMISSION_DENIED,
                suggestedFixId = if (permOk) null else "open_permissions"
            )
        )

        // 4. Advertising / Scanning Capability
        val advStatus = when {
            role == DeviceRole.HOST && !capabilities.supportsMultipleAdvertising -> HealthCheckResult.CheckStatus.WARN
            else -> HealthCheckResult.CheckStatus.PASS
        }
        results.add(
            HealthCheckResult(
                id = "adv_cap",
                titleEn = "Peripheral Advertising / GATT Server",
                titleFa = "پخش آگهی BLE و سرور GATT",
                status = advStatus,
                detailEn = if (capabilities.supportsMultipleAdvertising) "Full BLE peripheral advertising supported"
                else "Multiple advertising flag is false; legacy advertising fallback will be attempted",
                detailFa = if (capabilities.supportsMultipleAdvertising) "پخش آگهی چندگانه BLE پشتیبانی می‌شود"
                else "حالت پخش آگهی جایگزین استفاده خواهد شد",
                confidencePercent = 90
            )
        )

        // 5. Crypto Engine Self-Test (real P-256 ECDH + HKDF + AES-256-GCM round-trip!)
        val cryptoSelfTestOk = runCatching {
            val a = CryptoEngine.generateEphemeralKeyPair()
            val b = CryptoEngine.generateEphemeralKeyPair()
            val secA = CryptoEngine.computeEcdhSharedSecret(a.private, b.public)
            val secB = CryptoEngine.computeEcdhSharedSecret(b.private, a.public)
            if (!CryptoEngine.constantTimeEquals(secA, secB)) return@runCatching false
            val nonce = CryptoEngine.randomBytes(16)
            val psk = CryptoEngine.randomBytes(32)
            val keysA = EncryptedSession.deriveHandshakeKeys(secA, psk, nonce, nonce, a.public.encoded, b.public.encoded)
            val keysB = EncryptedSession.deriveHandshakeKeys(secB, psk, nonce, nonce, a.public.encoded, b.public.encoded)
            val sClient = EncryptedSession.createForRole("t", "h", false, keysA)
            val sHost = EncryptedSession.createForRole("t", "c", true, keysB)
            val msg = "BridgePhone-HealthCheck".toByteArray()
            val dec = sHost.decrypt(sClient.encrypt(msg))
            val ok = dec.contentEquals(msg)
            sClient.wipeKeys()
            sHost.wipeKeys()
            ok
        }.getOrDefault(false)
        results.add(
            HealthCheckResult(
                id = "crypto_selftest",
                titleEn = "ECDH + HKDF + AES-256-GCM Self-Test",
                titleFa = "آزمون خودکار رمزنگاری P-256 و AES-256-GCM",
                status = if (cryptoSelfTestOk) HealthCheckResult.CheckStatus.PASS else HealthCheckResult.CheckStatus.FAIL,
                detailEn = if (cryptoSelfTestOk) "Verified ephemeral P-256 agreement and authenticated round-trip"
                else "Cryptographic self-test failed!",
                detailFa = if (cryptoSelfTestOk) "توافق کلید P-256 و رمزگشایی احراز‌شده تأیید شد"
                else "آزمون رمزنگاری ناموفق بود!",
                confidencePercent = 100
            )
        )

        // 6. Protocol Test Vector Self-Test
        val protoOk = runCatching {
            val vec = ProtocolTestVectors.buildPingVectorFrame()
            val decoded = BridgeFrame.decode(vec.encode())
            decoded == vec
        }.getOrDefault(false)
        results.add(
            HealthCheckResult(
                id = "proto_vector",
                titleEn = "Protocol Framing & CRC32 Vector",
                titleFa = "بردار آزمون پروتکل و بررسی CRC32",
                status = if (protoOk) HealthCheckResult.CheckStatus.PASS else HealthCheckResult.CheckStatus.FAIL,
                detailEn = if (protoOk) "${BridgeUuids.PROTOCOL_IDENTIFIER} canonical framing verified"
                else "Frame encode/decode mismatch",
                detailFa = if (protoOk) "قاب‌بندی استاندارد ${BridgeUuids.PROTOCOL_IDENTIFIER} تأیید شد"
                else "خطا در آزمون قالب‌بندی پروتکل",
                confidencePercent = 100
            )
        )

        // 7. Battery Optimization / Background Guidance
        results.add(
            HealthCheckResult(
                id = "battery_opt",
                titleEn = "Background & Battery Optimization",
                titleFa = "بهینه‌سازی باتری و اجرای پس‌زمینه",
                status = if (capabilities.isBatteryOptimizationIgnored) HealthCheckResult.CheckStatus.PASS else HealthCheckResult.CheckStatus.WARN,
                detailEn = if (capabilities.isBatteryOptimizationIgnored) "Unrestricted battery allowed for persistent BLE link"
                else "Battery optimization active; OEMs (Xiaomi/Samsung/Huawei) may kill background BLE",
                detailFa = if (capabilities.isBatteryOptimizationIgnored) "اجرای بدون محدودیت پس‌زمینه فعال است"
                else "ممکن است سیستم‌عامل پس‌زمینه بلوتوث را متوقف کند",
                confidencePercent = 85,
                taxonomy = if (capabilities.isBatteryOptimizationIgnored) FailureTaxonomy.NONE else FailureTaxonomy.OEM_BATTERY_RESTRICTION,
                suggestedFixId = if (capabilities.isBatteryOptimizationIgnored) null else "open_battery_settings"
            )
        )

        // 8. Paired Devices Summary
        results.add(
            HealthCheckResult(
                id = "pairings",
                titleEn = "Saved Pairings",
                titleFa = "دستگاه‌های جفت‌شده",
                status = if (pairedCount > 0) HealthCheckResult.CheckStatus.PASS else HealthCheckResult.CheckStatus.INFO,
                detailEn = "$pairedCount / 8 paired devices stored securely",
                detailFa = "$pairedCount از ۸ دستگاه به‌صورت امن ذخیره شده است",
                confidencePercent = 100
            )
        )

        // 9. Recent Error Trend
        val recentErrors = recentEvents.count { it.severity == DiagnosticEvent.Severity.ERROR }
        results.add(
            HealthCheckResult(
                id = "error_trend",
                titleEn = "Recent Connection Stability",
                titleFa = "پایداری اخیر اتصال",
                status = when {
                    recentErrors == 0 -> HealthCheckResult.CheckStatus.PASS
                    recentErrors <= 3 -> HealthCheckResult.CheckStatus.WARN
                    else -> HealthCheckResult.CheckStatus.FAIL
                },
                detailEn = "Observed $recentErrors error event(s), MTU=${metrics.negotiatedMtu}, medianRTT=${metrics.medianRttMs ?: "n/a"} ms",
                detailFa = "$recentErrors خطای ثبت‌شده، MTU=${metrics.negotiatedMtu}",
                confidencePercent = 80,
                suggestedFixId = if (recentErrors > 0) "restart_ble_session" else null
            )
        )

        return results
    }

    override fun diagnoseFailures(
        role: DeviceRole,
        capabilities: DeviceCapabilitiesReport,
        recentEvents: List<DiagnosticEvent>,
        metrics: ConnectionMetrics
    ): List<TechnicianDiagnosis> {
        val out = mutableListOf<TechnicianDiagnosis>()

        if (!capabilities.isBluetoothEnabled) {
            out.add(
                TechnicianDiagnosis(
                    subsystem = "Bluetooth Adapter",
                    rootCauseEn = "Bluetooth radio is disabled on this device.",
                    rootCauseFa = "رادیوی بلوتوث روی این دستگاه خاموش است.",
                    confidencePercent = 100,
                    confirmed = true,
                    recommendedFixEn = "Enable Bluetooth in system settings, then tap Retry Connection.",
                    recommendedFixFa = "بلوتوث را از تنظیمات روشن کنید و سپس روی تلاش مجدد بزنید.",
                    taxonomy = FailureTaxonomy.BLUETOOTH_DISABLED
                )
            )
        }

        val lastError = recentEvents.firstOrNull { it.severity == DiagnosticEvent.Severity.ERROR }
        if (lastError != null) {
            val diag = when (lastError.taxonomy) {
                FailureTaxonomy.PERMISSION_DENIED -> TechnicianDiagnosis(
                    subsystem = "Permissions",
                    rootCauseEn = "Missing runtime Bluetooth permission blocked BLE discovery/connection.",
                    rootCauseFa = "نداشتن مجوز بلوتوث مانع کشف یا اتصال BLE شده است.",
                    confidencePercent = 98,
                    confirmed = true,
                    recommendedFixEn = "Open Permission Center and grant Nearby Devices permissions.",
                    recommendedFixFa = "مرکز مجوزها را باز کنید و مجوز دستگاه‌های نزدیک را فعال کنید.",
                    taxonomy = lastError.taxonomy
                )
                FailureTaxonomy.GATT_CLIENT_ERROR, FailureTaxonomy.GATT_SERVER_ERROR, FailureTaxonomy.STALE_GATT_OBJECT -> TechnicianDiagnosis(
                    subsystem = "BLE GATT Lifecycle",
                    rootCauseEn = "GATT error or stale object detected (last status: ${lastError.gattStatus ?: "unknown"}).",
                    rootCauseFa = "خطای GATT یا نشست قدیمی شناسایی شد (کد: ${lastError.gattStatus ?: "نامشخص"}).",
                    confidencePercent = 82,
                    confirmed = false,
                    recommendedFixEn = "Safely restart the BridgePhone BLE session to flush stale GATT caches and retry.",
                    recommendedFixFa = "نشست BLE برنامه را مجدداً راه‌اندازی کنید تا حافظه قدیمی پاک شود.",
                    safeAutoFixId = "restart_ble_session",
                    taxonomy = lastError.taxonomy
                )
                FailureTaxonomy.AUTH_KEY_MISMATCH, FailureTaxonomy.PAIRING_EXPIRED -> TechnicianDiagnosis(
                    subsystem = "Security Handshake",
                    rootCauseEn = "QR secret expired (>2 min) or did not match the active Host pairing window.",
                    rootCauseFa = "کد QR منقضی شده (بیش از ۲ دقیقه) یا با نشست فعال میزبان مطابقت ندارد.",
                    confidencePercent = 92,
                    confirmed = true,
                    recommendedFixEn = "Generate a fresh QR code on Host and rescan on Client immediately.",
                    recommendedFixFa = "یک کد QR تازه در دستگاه میزبان بسازید و دوباره اسکن کنید.",
                    safeAutoFixId = "restart_pairing_window",
                    taxonomy = lastError.taxonomy
                )
                else -> TechnicianDiagnosis(
                    subsystem = lastError.stage,
                    rootCauseEn = "Recent failure recorded: ${LogSanitizer.sanitize(lastError.message)}",
                    rootCauseFa = "خطای اخیر ثبت شده: ${LogSanitizer.sanitize(lastError.message)}",
                    confidencePercent = 65,
                    confirmed = false,
                    recommendedFixEn = "Run the Loopback Protocol Self-Test, then restart BLE session.",
                    recommendedFixFa = "آزمون لوپ‌بک پروتکل را اجرا کرده و نشست بلوتوث را بازنشانی کنید.",
                    safeAutoFixId = "restart_ble_session",
                    taxonomy = lastError.taxonomy
                )
            }
            out.add(diag)
        }

        if (out.isEmpty()) {
            out.add(
                TechnicianDiagnosis(
                    subsystem = "Overall",
                    rootCauseEn = "No blocking fault detected locally. Use two physical phones to complete P1 acceptance.",
                    rootCauseFa = "خطای مسدودکننده‌ای به‌صورت محلی دیده نشد. برای تأیید نهایی فاز ۱ روی دو گوشی واقعی آزمون کنید.",
                    confidencePercent = 90,
                    confirmed = true,
                    recommendedFixEn = "Run a full health check or test loopback framing anytime.",
                    recommendedFixFa = "می‌توانید بررسی کامل سلامت یا آزمون لوپ‌بک را اجرا کنید.",
                    safeAutoFixId = "run_loopback_test",
                    taxonomy = FailureTaxonomy.NONE
                )
            )
        }
        return out
    }
}

object DiagnosticExporter {
    fun buildSanitizedReport(
        role: DeviceRole,
        capabilities: DeviceCapabilitiesReport,
        metrics: ConnectionMetrics,
        events: List<DiagnosticEvent>,
        appVersion: String = "1.0.0-p1"
    ): String {
        val map = linkedMapOf<String, Any?>(
            "report_type" to "bridgephone_sanitized_diagnostics",
            "app_version" to appVersion,
            "protocol" to BridgeUuids.PROTOCOL_IDENTIFIER,
            "service_uuid" to BridgeUuids.SERVICE_UUID_STRING,
            "role" to role.wireValue,
            "device_model" to "${capabilities.manufacturer} ${capabilities.model}",
            "android_api" to capabilities.sdkInt,
            "bt_enabled" to capabilities.isBluetoothEnabled,
            "has_ble" to capabilities.hasBleFeature,
            "multi_adv" to capabilities.supportsMultipleAdvertising,
            "l2cap_coc" to capabilities.supportsL2capCoc,
            "battery_unrestricted" to capabilities.isBatteryOptimizationIgnored,
            "permissions" to mapOf(
                "ble_scan" to capabilities.bleScanPermissionGranted,
                "ble_connect" to capabilities.bleConnectPermissionGranted,
                "ble_advertise" to capabilities.bleAdvertisePermissionGranted,
                "notifications" to capabilities.notificationsPermissionGranted,
                "camera" to capabilities.cameraPermissionGranted
            ),
            "metrics" to mapOf(
                "transport" to metrics.activeTransport.wireValue,
                "negotiated_mtu" to metrics.negotiatedMtu,
                "median_rtt_ms" to metrics.medianRttMs,
                "p95_rtt_ms" to metrics.p95RttMs,
                "reconnect_attempts" to metrics.reconnectAttempts,
                "tx_frames" to metrics.txFrames,
                "rx_frames" to metrics.rxFrames,
                "dropped_or_replayed" to metrics.droppedOrReplayedFrames
            ),
            "events" to events.take(100).map { e ->
                mapOf(
                    "ts" to e.timestampMillis,
                    "role" to e.role.wireValue,
                    "stage" to e.stage,
                    "sev" to e.severity.name,
                    "tax" to e.taxonomy.code,
                    "code" to e.code,
                    "gatt" to e.gattStatus,
                    "msg" to LogSanitizer.sanitize(e.message)
                )
            },
            "privacy_notice" to "Contains NO phone numbers, SMS, contacts, keys, tokens, or message bodies."
        )
        return SimpleJson.stringify(map)
    }
}
