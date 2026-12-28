package com.example.core.common

import com.example.core.model.AppLanguage
import com.example.core.model.ConnectionState
import com.example.core.model.DeviceRole

/**
 * First-class bilingual string dictionary (English LTR & Persian RTL).
 * Zero untranslated developer strings on user-facing screens.
 */
data class BridgeStrings(val isFa: Boolean) {
    fun pick(en: String, fa: String): String = if (isFa) fa else en

    val appName: String get() = "BridgePhone"
    val tagline: String get() = pick(
        "Encrypted two-device Bluetooth companion",
        "همراه بلوتوثی رمزنگاری‌شده برای دو گوشی"
    )
    val roleHost: String get() = pick("HOST (Has SIM)", "میزبان (دارای سیم‌کارت)")
    val roleHostDesc: String get() = pick(
        "Runs on the phone with the active SIM card. BLE peripheral / GATT server & source of truth.",
        "روی گوشی دارای سیم‌کارت فعال نصب می‌شود. سرور GATT و منبع اصلی داده‌ها است."
    )
    val roleClient: String get() = pick("CLIENT (No SIM)", "کلاینت (بدون سیم‌کارت)")
    val roleClientDesc: String get() = pick(
        "Mirrors the Host phone over encrypted Bluetooth. Works offline without internet or cellular.",
        "از طریق بلوتوث رمزنگاری‌شده به میزبان متصل می‌شود و بدون اینترنت کار می‌کند."
    )
    val emergencyNotice: String get() = pick(
        "Emergency calls must always be placed natively on the Host phone.",
        "تماس‌های اضطراری باید همیشه مستقیماً با گوشی میزبان برقرار شوند."
    )

    // Bottom Navigation (5 sections mandated by prompt)
    val navDialer: String get() = pick("Dialer", "شماره‌گیر")
    val navCalls: String get() = pick("Calls", "تماس‌ها")
    val navMessages: String get() = pick("Messages", "پیام‌ها")
    val navContacts: String get() = pick("Contacts", "مخاطبین")
    val navBridge: String get() = pick("Bridge", "پل")

    // Actions
    val pairNow: String get() = pick("Pair Devices", "جفت‌سازی دستگاه‌ها")
    val retryConnection: String get() = pick("Retry Connection", "تلاش مجدد اتصال")
    val diagnostics: String get() = pick("Diagnostics", "عیب‌یابی")
    val aiTechnician: String get() = pick("AI Technician", "تکنسین هوشمند")
    val permissions: String get() = pick("Permissions", "مجوزها")
    val settings: String get() = pick("Settings", "تنظیمات")
    val themes: String get() = pick("Themes", "پوسته‌ها")
    val backup: String get() = pick("Backup", "پشتیبان‌گیری")
    val runHealthCheck: String get() = pick("Run Full Health Check", "بررسی کامل سلامت")
    val runLoopbackTest: String get() = pick("Run Encrypted Loopback Test", "آزمون رمزنگاری‌شده لوپ‌بک")
    val exportReport: String get() = pick("Export Sanitized Report", "خروجی گزارش پاک‌سازی‌شده")
    val cancel: String get() = pick("Cancel", "انصراف")
    val confirm: String get() = pick("Confirm", "تأیید")
    val reject: String get() = pick("Reject", "رد کردن")
    val revoke: String get() = pick("Revoke", "لغو دسترسی")
    val continueBtn: String get() = pick("Continue", "ادامه")
    val switchRole: String get() = pick("Switch Role", "تغییر نقش")

    fun roleLabel(role: DeviceRole): String = when (role) {
        DeviceRole.HOST -> pick("HOST", "میزبان")
        DeviceRole.CLIENT -> pick("CLIENT", "کلاینت")
        DeviceRole.UNSET -> pick("Unset", "تعیین‌نشده")
    }

    fun connectionStateLabel(state: ConnectionState): String = when (state) {
        ConnectionState.IDLE -> pick("Ready / Idle", "آماده")
        ConnectionState.SEARCHING -> pick("Searching", "در حال جستجو")
        ConnectionState.DETECTED -> pick("Device Detected", "دستگاه شناسایی شد")
        ConnectionState.PAIRING -> pick("Pairing", "در حال جفت‌سازی")
        ConnectionState.AUTHENTICATING -> pick("Authenticating", "در حال احراز هویت")
        ConnectionState.CONNECTING -> pick("Connecting", "در حال اتصال")
        ConnectionState.SYNCING -> pick("Syncing", "در حال همگام‌سازی")
        ConnectionState.CONNECTED -> pick("Connected", "متصل")
        ConnectionState.RECONNECTING -> pick("Reconnecting", "اتصال مجدد")
        ConnectionState.ERROR -> pick("Error", "خطا")
    }

    companion object {
        fun forLanguage(language: AppLanguage): BridgeStrings =
            BridgeStrings(language == AppLanguage.PERSIAN)
    }
}
