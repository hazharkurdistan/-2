package com.example.feature.permissions

import android.content.Context
import android.os.Build
import com.example.core.model.DeviceCapabilitiesReport
import com.example.core.model.DeviceRole
import com.example.core.model.PermissionState

data class PermissionItem(
    val id: String,
    val titleEn: String,
    val titleFa: String,
    val reasonEn: String,
    val reasonFa: String,
    val impactEn: String,
    val impactFa: String,
    val phaseLabel: String,
    val state: PermissionState,
    val actionType: ActionType
) {
    enum class ActionType {
        RUNTIME_BLE_HOST,
        RUNTIME_BLE_CLIENT,
        RUNTIME_NOTIFICATIONS,
        RUNTIME_CAMERA,
        SYSTEM_BLUETOOTH,
        SYSTEM_BATTERY,
        SYSTEM_APP_SETTINGS,
        FUTURE_PHASE_DEFERRED
    }
}

/**
 * Builds the live searchable Permission Center state.
 * Respects contextual permission requests & Google Play Creator Program rules:
 * SMS, Call Log, and Notification Listener are NOT requested in P1!
 */
object PermissionCenterBuilder {

    fun buildItems(role: DeviceRole, cap: DeviceCapabilitiesReport): List<PermissionItem> {
        val items = mutableListOf<PermissionItem>()

        // Bluetooth radio state
        items.add(
            PermissionItem(
                id = "bt_radio",
                titleEn = "Bluetooth Radio",
                titleFa = "رادیوی بلوتوث",
                reasonEn = "Required for offline Host/Client discovery and encrypted connection.",
                reasonFa = "برای کشف آفلاین میزبان/کلاینت و اتصال رمزنگاری‌شده ضروری است.",
                impactEn = "Blocks all pairing and syncing.",
                impactFa = "تمام جفت‌سازی و همگام‌سازی متوقف می‌شود.",
                phaseLabel = "P1",
                state = if (cap.isBluetoothEnabled) PermissionState.GRANTED else PermissionState.NEEDS_SYSTEM_SETTINGS,
                actionType = PermissionItem.ActionType.SYSTEM_BLUETOOTH
            )
        )

        // Nearby Devices (API-aware)
        val btScanState = if (cap.bleScanPermissionGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED
        val btAdvState = if (cap.bleAdvertisePermissionGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED
        val btConnState = if (cap.bleConnectPermissionGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED

        items.add(
            PermissionItem(
                id = "bt_scan",
                titleEn = if (cap.sdkInt >= Build.VERSION_CODES.S) "Nearby Devices (Scan)" else "Location (BLE Scan API ≤ 30)",
                titleFa = if (cap.sdkInt >= Build.VERSION_CODES.S) "دستگاه‌های نزدیک (اسکن)" else "موقعیت مکانی (اسکن BLE اندروید ۱۱ و قبل)",
                reasonEn = "Client needs scan permission to detect BridgePhone Host advertisements.",
                reasonFa = "دستگاه کلاینت برای پیدا کردن میزبان به مجوز اسکن نیاز دارد.",
                impactEn = if (role == DeviceRole.CLIENT) "Required for finding Host." else "Optional in Host mode.",
                impactFa = if (role == DeviceRole.CLIENT) "برای یافتن میزبان ضروری است." else "در حالت میزبان اختیاری است.",
                phaseLabel = "P1",
                state = btScanState,
                actionType = PermissionItem.ActionType.RUNTIME_BLE_CLIENT
            )
        )

        items.add(
            PermissionItem(
                id = "bt_connect",
                titleEn = "Nearby Devices (Connect)",
                titleFa = "دستگاه‌های نزدیک (اتصال)",
                reasonEn = "Required on Android 12+ to open GATT server/client and read device name.",
                reasonFa = "در اندروید ۱۲ به بالا برای اتصال GATT و تبادل امن داده لازم است.",
                impactEn = "Blocks encrypted connection.",
                impactFa = "مانع برقراری اتصال رمزنگاری‌شده می‌شود.",
                phaseLabel = "P1",
                state = btConnState,
                actionType = if (role == DeviceRole.HOST) PermissionItem.ActionType.RUNTIME_BLE_HOST else PermissionItem.ActionType.RUNTIME_BLE_CLIENT
            )
        )

        items.add(
            PermissionItem(
                id = "bt_advertise",
                titleEn = "Nearby Devices (Advertise)",
                titleFa = "دستگاه‌های نزدیک (پخش آگهی)",
                reasonEn = "Host broadcasts the canonical BridgePhone UUID during pairing/presence.",
                reasonFa = "میزبان برای دیده‌شدن توسط کلاینت باید شناسه یکتا را پخش کند.",
                impactEn = if (role == DeviceRole.HOST) "Required for Host visibility." else "Optional in Client mode.",
                impactFa = if (role == DeviceRole.HOST) "برای دیده‌شدن میزبان ضروری است." else "در حالت کلاینت اختیاری است.",
                phaseLabel = "P1",
                state = btAdvState,
                actionType = PermissionItem.ActionType.RUNTIME_BLE_HOST
            )
        )

        // Notifications (Android 13+)
        items.add(
            PermissionItem(
                id = "post_notif",
                titleEn = "Notifications (Android 13+)",
                titleFa = "اعلان‌ها (اندروید ۱۳ به بالا)",
                reasonEn = "Shows visible persistent foreground connection status.",
                reasonFa = "وضعیت اتصال پس‌زمینه را به‌صورت شفاف نمایش می‌دهد.",
                impactEn = "Connection status notification may stay hidden.",
                impactFa = "ممکن است اعلان وضعیت اتصال نمایش داده نشود.",
                phaseLabel = "P1",
                state = if (cap.sdkInt < Build.VERSION_CODES.TIRAMISU) PermissionState.NOT_REQUIRED
                else if (cap.notificationsPermissionGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
                actionType = PermissionItem.ActionType.RUNTIME_NOTIFICATIONS
            )
        )

        // Camera (Optional for QR)
        items.add(
            PermissionItem(
                id = "camera_qr",
                titleEn = "Camera (Optional QR Scan)",
                titleFa = "دوربین (اسکن QR اختیاری)",
                reasonEn = "Used only when scanning Host's pairing QR image directly. Photo Picker & manual code work without it.",
                reasonFa = "فقط برای اسکن مستقیم QR؛ انتخاب عکس یا کد دستی بدون دوربین هم کار می‌کند.",
                impactEn = "Optional — Photo Picker fallback available.",
                impactFa = "اختیاری — روش جایگزین فعال است.",
                phaseLabel = "P1",
                state = if (!cap.hasCameraFeature) PermissionState.NOT_REQUIRED
                else if (cap.cameraPermissionGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
                actionType = PermissionItem.ActionType.RUNTIME_CAMERA
            )
        )

        // Battery Optimization
        items.add(
            PermissionItem(
                id = "battery_opt",
                titleEn = "Unrestricted Battery",
                titleFa = "مصرف باتری بدون محدودیت",
                reasonEn = "Helps prevent Xiaomi, Samsung, and Huawei from killing BLE in background.",
                reasonFa = "از بسته‌شدن خودکار سرویس بلوتوث در پس‌زمینه جلوگیری می‌کند.",
                impactEn = "Recommended for reliable auto-reconnect.",
                impactFa = "برای اتصال مجدد پایدار توصیه می‌شود.",
                phaseLabel = "P1",
                state = if (cap.isBatteryOptimizationIgnored) PermissionState.GRANTED else PermissionState.NEEDS_SYSTEM_SETTINGS,
                actionType = PermissionItem.ActionType.SYSTEM_BATTERY
            )
        )

        // Deferred future phases (explicitly NOT requested in P1!)
        items.add(
            PermissionItem(
                id = "deferred_sms",
                titleEn = "SMS / Call Log / Notification Access",
                titleFa = "پیامک، سابقه تماس و دسترسی اعلان‌ها",
                reasonEn = "Deferred until after P1 real-device connection gate. Also restricted on Google Play Creator Program.",
                reasonFa = "تا پس از تأیید اتصال فاز ۱ روی دو گوشی واقعی درخواست نمی‌شود (محدود در برنامه خالقان گوگل‌پلی).",
                impactEn = "Not requested in P1 build (compliant-first).",
                impactFa = "در ساخت فاز ۱ درخواست نمی‌شود.",
                phaseLabel = "P2–P4",
                state = PermissionState.RESTRICTED,
                actionType = PermissionItem.ActionType.FUTURE_PHASE_DEFERRED
            )
        )

        return items
    }
}
