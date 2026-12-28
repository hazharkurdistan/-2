package com.example.core.model

/**
 * In-app Release-Readiness & Requirements Traceability Matrix backing the dashboard.
 * Accurately labels every capability without hiding deferred or restricted items.
 */
data class TraceabilityEntry(
    val id: String,
    val phase: String,
    val sourceRef: String,
    val titleEn: String,
    val titleFa: String,
    val module: String,
    val status: FeatureStatus,
    val noteEn: String,
    val noteFa: String
)

object TraceabilityCatalog {
    val entries: List<TraceabilityEntry> = listOf(
        TraceabilityEntry(
            "P1-01", "P1", "A§1, B§2",
            "Host & Client Dual Role Architecture", "معماری دوحالته میزبان و کلاینت",
            "core:model, ui", FeatureStatus.FULLY_IMPLEMENTED,
            "One app, safe role switch with confirmation & persistent identity.",
            "یک برنامه با امکان تغییر امن نقش و ذخیره هویت دستگاه."
        ),
        TraceabilityEntry(
            "P1-02", "P1", "A§2, B§3, P1.2",
            "Canonical BLE UUIDs, GATT Server & Central", "شناسه یکتا، سرور GATT و اسکنر BLE",
            "core:protocol, transport:bluetooth", FeatureStatus.DEVICE_LIMITED,
            "Code complete; awaiting mandatory 2-physical-phone acceptance test.",
            "کد پیاده‌سازی شده؛ نیازمند آزمون روی دو گوشی واقعی."
        ),
        TraceabilityEntry(
            "P1-03", "P1", "A§2, B§3, C§3",
            "P-256 ECDH + HKDF-SHA256 + AES-256-GCM", "رمزنگاری P-256 و AES-256-GCM ضد بازپخش",
            "core:security", FeatureStatus.FULLY_IMPLEMENTED,
            "Vetted JCA primitives, strict counters, secret rotation, Android Keystore.",
            "کتابخانه استاندارد، شمارنده سخت‌گیرانه، چرخش کلید و Keystore."
        ),
        TraceabilityEntry(
            "P1-04", "P1", "A§2, B§3, P1.2",
            "One-time QR Pairing (2-min Window) & Manual Fallback", "جفت‌سازی QR یک‌بارمصرف (۲ دقیقه) و کد دستی",
            "feature:qr, core:security", FeatureStatus.FULLY_IMPLEMENTED,
            "ZXing render/decode, Photo Picker fallback, no weak 6-digit PIN.",
            "تولید و خواندن QR با ZXing و پشتیبان انتخاب تصویر یا کد دستی."
        ),
        TraceabilityEntry(
            "P1-05", "P1", "A§2, B§3",
            "Versioned Framing, Chunking, CRC32 & Priority Queue", "قاب‌بندی نسخه‌دار، قطعه‌بندی و صف اولویت",
            "core:protocol", FeatureStatus.FULLY_IMPLEMENTED,
            "Up to 64 KB frames, gzip compression, URGENT preempts BULK.",
            "تا ۶۴ کیلوبایت، فشرده‌سازی gzip و اولویت دستورهای فوری."
        ),
        TraceabilityEntry(
            "P1-06", "P1", "A§2, P1.3",
            "9-State Machine, Backoff+Jitter & Ping/Pong Metrics", "ماشین حالت ۹‌تایی و بازاتصال هوشمند",
            "transport:bluetooth", FeatureStatus.FULLY_IMPLEMENTED,
            "Tracks median/p95 RTT, stage durations, GATT status codes.",
            "ثبت میانه/p95 تاخیر، مدت مراحل و کدهای وضعیت GATT."
        ),
        TraceabilityEntry(
            "P1-07", "P1", "B§3, B§10",
            "L2CAP CoC Server (API 29+) & GATT Fallback", "کانال L2CAP CoC و پشتیبان GATT",
            "transport:bluetooth", FeatureStatus.DEVICE_LIMITED,
            "Runtime-gated API 29+; GATT remains interoperable fallback.",
            "فعال در اندروید ۱۰ به بالا با پشتیبان خودکار GATT."
        ),
        TraceabilityEntry(
            "P1-08", "P1", "P1.1, R",
            "Connection Diagnostics & Offline AI Technician", "عیب‌یابی اتصال و تکنسین هوش مصنوعی آفلاین",
            "feature:diagnostics", FeatureStatus.FULLY_IMPLEMENTED,
            "Sanitized JSON export, full health check, safe auto-repair actions.",
            "خروجی پاک‌سازی‌شده، بررسی سلامت کامل و رفع امن خطا."
        ),
        TraceabilityEntry(
            "P1-09", "P1", "Q",
            "Smart Permission Center (API-aware)", "مرکز هوشمند مجوزها",
            "feature:permissions", FeatureStatus.FULLY_IMPLEMENTED,
            "Contextual Android 12+ Nearby Devices & Android 13+ notification flows.",
            "درخواست زمینه‌ای مجوزها متناسب با نسخه اندروید."
        ),
        TraceabilityEntry(
            "P1-10", "P1", "S",
            "SAF Backup & Restore (P1 Config/Meta/Diagnostics)", "پشتیبان‌گیری و بازیابی با SAF",
            "feature:backup", FeatureStatus.FULLY_IMPLEMENTED,
            "SHA-256 verification, optional PBKDF2+AES-256-GCM encryption, no private keys exported.",
            "تأیید SHA-256، رمزنگاری اختیاری و بدون خروجی کلید خصوصی."
        ),
        TraceabilityEntry(
            "P1-11", "P1", "T, A§8, B§14",
            "15 Premium Themes + Persian RTL / English LTR", "۱۵ پوسته حرفه‌ای + فارسی راست‌به‌چپ و انگلیسی",
            "ui:theme, core:common", FeatureStatus.FULLY_IMPLEMENTED,
            "All 10 base + 5 original themes, Jalali/Gregorian, digit normalization.",
            "۱۰ پوسته اصلی + ۵ پوسته جدید، تقویم شمسی/میلادی و ارقام فارسی."
        ),
        TraceabilityEntry(
            "P1-12", "P1", "A§13, P1.4",
            "Two-Physical-Phone BLE Acceptance Test", "آزمون واقعی اتصال روی دو گوشی فیزیکی",
            "docs/PHYSICAL_DEVICE_TEST_PROTOCOL.md", FeatureStatus.UNSUPPORTED,
            "No physical Android phones connected in build container; P1 stays OPEN until verified.",
            "در این محیط گوشی واقعی متصل نیست؛ تا تأیید فیزیکی، فاز ۱ باز می‌ماند."
        ),
        TraceabilityEntry(
            "P2-01", "P2", "A§3, B§4, B§8",
            "Contacts, Call Log & SMS/MMS Incremental Sync", "همگام‌سازی تدریجی مخاطبین، تماس‌ها و پیامک",
            "core:database (planned)", FeatureStatus.PLANNED_NEXT_PHASE,
            "Deferred until P1 physical gate passes; SMS/Call Log restricted on Creator Program.",
            "موکول به پس از تأیید فاز ۱؛ مجوزهای پیامک/تماس در Creator Program محدود است."
        ),
        TraceabilityEntry(
            "P3-01", "P3", "A§3, B§10",
            "Notification Mirroring & Host Action Registry", "بازتاب اعلان‌ها و رجیستری اکشن‌های میزبان",
            "notifications (planned)", FeatureStatus.PLANNED_NEXT_PHASE,
            "Deferred until P1 gate; NotificationListenerService is restricted on Creator Program.",
            "موکول به پس از فاز ۱؛ دسترسی NotificationListener محدود است."
        ),
        TraceabilityEntry(
            "P4-01", "P4", "A§4, B§5-6",
            "Host Telecom, Remote Call Control & Audio Modes 1–4", "تله‌کام میزبان، کنترل تماس و صوت حالت ۱ تا ۴",
            "telephony, audio-helper (planned)", FeatureStatus.EXPERIMENTAL,
            "Mode 1 fallback reliable; Mode 3/4 PSTN audio requires Android 13+ authorized helper.",
            "حالت ۱ پایدار؛ انتقال دوطرفه صوت تماس نیازمند ابزار مجاز اندروید ۱۳+ است."
        ),
        TraceabilityEntry(
            "P5-01", "P5", "A§4-6, B§5,8",
            "T9 Dialer, Caller ID, Scheduled SMS & OTP", "شماره‌گیر T9، شناسه تماس‌گیرنده و پیامک زمان‌بندی‌شده",
            "feature:dialer/messages (core utils ready)", FeatureStatus.PLANNED_NEXT_PHASE,
            "T9 Persian/English normalizer, OTP extractor, and Jalali calendar already live in P1.",
            "مبدل T9، استخراج کد یک‌بارمصرف و تقویم شمسی هم‌اکنون فعال هستند."
        ),
        TraceabilityEntry(
            "P6-01", "P6", "A§6, B§9",
            "Private E2E Encrypted Bridge Chat", "گفتگوی خصوصی رمزنگاری‌شده Bridge Chat",
            "feature:bridgechat (planned)", FeatureStatus.PLANNED_NEXT_PHASE,
            "Scheduled after P1–P5; offline queue, voice notes, files, rich text.",
            "پس از فازهای ۱ تا ۵؛ صف آفلاین، ویس، فایل و متن غنی."
        ),
        TraceabilityEntry(
            "P7-01", "P7", "A§5, B§11",
            "Blocking Engine, Spam Rules & AI Call Screening", "مسدودسازی پیشرفته، ضد اسپم و غربال تماس",
            "feature:blocking (planned)", FeatureStatus.PLANNED_NEXT_PHASE,
            "Offline-first local rules & user reports.",
            "قوانین محلی آفلاین و گزارش‌های کاربری."
        ),
        TraceabilityEntry(
            "P8-01", "P8", "A§7, B§13",
            "Multi-Provider AI Engine (On-Device & Cloud)", "موتور هوش مصنوعی چندارائه‌دهنده",
            "feature:ai (planned)", FeatureStatus.PLANNED_NEXT_PHASE,
            "Pluggable provider with consent & redaction; local Technician already live.",
            "رابط قابل‌توسعه با رضایت کاربر؛ تکنسین محلی هم‌اکنون فعال است."
        )
    )
}
