package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class SemanticColors(
    val success: Color,
    val warning: Color,
    val info: Color,
    val cardBorder: Color,
    val heroStart: Color,
    val heroEnd: Color
)

@Immutable
data class BridgeThemeSpec(
    val id: String,
    val nameEn: String,
    val nameFa: String,
    val swatchPrimary: Color,
    val swatchSecondary: Color,
    val swatchBackground: Color,
    val isAmoledNative: Boolean = false,
    val darkScheme: ColorScheme,
    val lightScheme: ColorScheme,
    val darkSemantic: SemanticColors,
    val lightSemantic: SemanticColors
)

/**
 * 15 complete, distinct built-in BridgePhone themes (10 mandatory + 5 original additions).
 * Every theme defines full surface hierarchy, borders, status colors, and hero gradients.
 */
object BridgeThemes {

    private fun makeSpec(
        id: String,
        nameEn: String,
        nameFa: String,
        primaryDark: Long,
        secondaryDark: Long,
        tertiaryDark: Long,
        bgDark: Long,
        surfaceDark: Long,
        surfaceVarDark: Long,
        onBgDark: Long,
        primaryLight: Long,
        secondaryLight: Long,
        tertiaryLight: Long,
        bgLight: Long,
        surfaceLight: Long,
        surfaceVarLight: Long,
        onBgLight: Long,
        borderDark: Long,
        borderLight: Long,
        heroStart: Long,
        heroEnd: Long,
        amoled: Boolean = false
    ): BridgeThemeSpec {
        val pD = Color(primaryDark)
        val sD = Color(secondaryDark)
        val tD = Color(tertiaryDark)
        val bgD = if (amoled) Color(0xFF000000) else Color(bgDark)
        val sfD = if (amoled) Color(0xFF0A0A0D) else Color(surfaceDark)
        val svD = if (amoled) Color(0xFF141419) else Color(surfaceVarDark)
        val oBgD = Color(onBgDark)

        val pL = Color(primaryLight)
        val sL = Color(secondaryLight)
        val tL = Color(tertiaryLight)
        val bgL = Color(bgLight)
        val sfL = Color(surfaceLight)
        val svL = Color(surfaceVarLight)
        val oBgL = Color(onBgLight)

        return BridgeThemeSpec(
            id = id,
            nameEn = nameEn,
            nameFa = nameFa,
            swatchPrimary = pD,
            swatchSecondary = sD,
            swatchBackground = bgD,
            isAmoledNative = amoled,
            darkScheme = darkColorScheme(
                primary = pD,
                onPrimary = Color(0xFF06101C),
                primaryContainer = pD.copy(alpha = 0.22f),
                onPrimaryContainer = pD,
                secondary = sD,
                onSecondary = Color(0xFF07131A),
                secondaryContainer = sD.copy(alpha = 0.18f),
                onSecondaryContainer = sD,
                tertiary = tD,
                onTertiary = Color(0xFF110A1A),
                background = bgD,
                onBackground = oBgD,
                surface = sfD,
                onSurface = oBgD,
                surfaceVariant = svD,
                onSurfaceVariant = oBgD.copy(alpha = 0.72f),
                outline = Color(borderDark),
                outlineVariant = Color(borderDark).copy(alpha = 0.5f),
                error = Color(0xFFFF6B6B),
                onError = Color(0xFF280505)
            ),
            lightScheme = lightColorScheme(
                primary = pL,
                onPrimary = Color.White,
                primaryContainer = pL.copy(alpha = 0.14f),
                onPrimaryContainer = pL,
                secondary = sL,
                onSecondary = Color.White,
                secondaryContainer = sL.copy(alpha = 0.14f),
                onSecondaryContainer = sL,
                tertiary = tL,
                onTertiary = Color.White,
                background = bgL,
                onBackground = oBgL,
                surface = sfL,
                onSurface = oBgL,
                surfaceVariant = svL,
                onSurfaceVariant = oBgL.copy(alpha = 0.72f),
                outline = Color(borderLight),
                outlineVariant = Color(borderLight).copy(alpha = 0.55f),
                error = Color(0xFFC62828),
                onError = Color.White
            ),
            darkSemantic = SemanticColors(
                success = Color(0xFF34D399),
                warning = Color(0xFFFBBF24),
                info = pD,
                cardBorder = Color(borderDark),
                heroStart = Color(heroStart),
                heroEnd = Color(heroEnd)
            ),
            lightSemantic = SemanticColors(
                success = Color(0xFF059669),
                warning = Color(0xFFD97706),
                info = pL,
                cardBorder = Color(borderLight),
                heroStart = Color(heroStart),
                heroEnd = Color(heroEnd)
            )
        )
    }

    val allThemes: List<BridgeThemeSpec> = listOf(
        // 1. Ocean (default flagship!)
        makeSpec("ocean", "Ocean", "اقیانوس",
            0xFF38BDF8, 0xFF2DD4BF, 0xFF818CF8, 0xFF07131E, 0xFF0C1E2E, 0xFF132D42, 0xFFE6F3FA,
            0xFF0284C7, 0xFF0D9488, 0xFF4F46E5, 0xFFF2F8FC, 0xFFFFFFFF, 0xFFE2EFF7, 0xFF0B1F2E,
            0xFF1D3E58, 0xFFC8DFEE, 0xFF082032, 0xFF0E4D64),
        // 2. Sunset
        makeSpec("sunset", "Sunset", "غروب",
            0xFFFB923C, 0xFFF472B6, 0xFFFACC15, 0xFF1B0E14, 0xFF27151D, 0xFF361E28, 0xFFFFF1E8,
            0xFFEA580C, 0xFFDB2777, 0xFFCA8A04, 0xFFFFF7F2, 0xFFFFFFFF, 0xFFFDE8DC, 0xFF2B120C,
            0xFF4D2A37, 0xFFF0CEBF, 0xFF3B1520, 0xFF7C2D12),
        // 3. Forest
        makeSpec("forest", "Forest", "جنگل",
            0xFF4ADE80, 0xFFA3E635, 0xFF2DD4BF, 0xFF07160E, 0xFF0D2418, 0xFF153423, 0xFFE8F9EE,
            0xFF15803D, 0xFF4D7C0F, 0xFF0F766E, 0xFFF2FAF5, 0xFFFFFFFF, 0xFFE1F3E7, 0xFF0C2316,
            0xFF214B33, 0xFFC4E1CD, 0xFF092618, 0xFF164E30),
        // 4. Royal Purple
        makeSpec("royal_purple", "Royal Purple", "بنفش سلطنتی",
            0xFFC084FC, 0xFFF472B6, 0xFF60A5FA, 0xFF120B1F, 0xFF1B122E, 0xFF281B42, 0xFFF4ECFF,
            0xFF7E22CE, 0xFFDB2777, 0xFF2563EB, 0xFFF8F4FF, 0xFFFFFFFF, 0xFFEDE4FA, 0xFF1F1035,
            0xFF3B285C, 0xFFD9C7F2, 0xFF241042, 0xFF4C1D95),
        // 5. Rose
        makeSpec("rose", "Rose", "رز",
            0xFFFB7185, 0xFFFDA4AF, 0xFFA78BFA, 0xFF1A0B10, 0xFF271219, 0xFF361A23, 0xFFFFEEF1,
            0xFFE11D48, 0xFFBE185D, 0xFF7C3AED, 0xFFFFF5F7, 0xFFFFFFFF, 0xFFFBE2E7, 0xFF2B0B15,
            0xFF4D2432, 0xFFF1C6D0, 0xFF3B0E1D, 0xFF881337),
        // 6. Mono
        makeSpec("mono", "Mono", "تک‌رنگ",
            0xFFE5E7EB, 0xFF9CA3AF, 0xFFF9FAFB, 0xFF0E0F12, 0xFF16181D, 0xFF22252D, 0xFFF3F4F6,
            0xFF111827, 0xFF4B5563, 0xFF374151, 0xFFF5F6F8, 0xFFFFFFFF, 0xFFE8EAEE, 0xFF111827,
            0xFF31353F, 0xFFD4D8DF, 0xFF111318, 0xFF2A2E37),
        // 7. Neon
        makeSpec("neon", "Neon", "نئون",
            0xFF22D3EE, 0xFFA3E635, 0xFFE879F9, 0xFF060913, 0xFF0C1224, 0xFF141D38, 0xFFE7FBFF,
            0xFF0891B2, 0xFF65A30D, 0xFFC026D3, 0xFFF0FDFF, 0xFFFFFFFF, 0xFFD8F5FA, 0xFF071B24,
            0xFF20325E, 0xFFB8E2EA, 0xFF0B1437, 0xFF0E7490),
        // 8. Desert
        makeSpec("desert", "Desert", "کویر",
            0xFFF59E0B, 0xFFFB923C, 0xFF38BDF8, 0xFF19120B, 0xFF251A10, 0xFF342516, 0xFFFDF3E7,
            0xFFB45309, 0xFFC2410C, 0xFF0369A1, 0xFFFDF8F1, 0xFFFFFFFF, 0xFFF4E6D3, 0xFF291A0D,
            0xFF4A3420, 0xFFE3CCB0, 0xFF352212, 0xFF78350F),
        // 9. AMOLED Black
        makeSpec("amoled_black", "AMOLED Black", "مشکی آمولد",
            0xFF00E5FF, 0xFF69F0AE, 0xFF82B1FF, 0xFF000000, 0xFF08080B, 0xFF131319, 0xFFFFFFFF,
            0xFF00838F, 0xFF00897B, 0xFF1E88E5, 0xFFF7F9FA, 0xFFFFFFFF, 0xFFE7EDF0, 0xFF000000,
            0xFF23262E, 0xFFCFD8DC, 0xFF000000, 0xFF0B2533, amoled = true),
        // 10. Modern Blue
        makeSpec("modern_blue", "Modern Blue", "آبی مدرن",
            0xFF60A5FA, 0xFF38BDF8, 0xFF818CF8, 0xFF081020, 0xFF0F1A33, 0xFF17274A, 0xFFEBF3FF,
            0xFF2563EB, 0xFF0284C7, 0xFF4F46E5, 0xFFF4F7FD, 0xFFFFFFFF, 0xFFE2EAFB, 0xFF0F1E3B,
            0xFF253D6E, 0xFFC4D4F2, 0xFF0C1D42, 0xFF1D4ED8),
        // 11. Graphite (Original Addition)
        makeSpec("graphite", "Graphite", "گرافیت",
            0xFF94A3B8, 0xFF38BDF8, 0xFF64748B, 0xFF0F1317, 0xFF181E24, 0xFF222A33, 0xFFE8EEF4,
            0xFF334155, 0xFF0284C7, 0xFF475569, 0xFFF4F6F8, 0xFFFFFFFF, 0xFFE4E9EE, 0xFF131B24,
            0xFF313D49, 0xFFCBD5E1, 0xFF1A222B, 0xFF334155),
        // 12. Arctic (Original Addition)
        makeSpec("arctic", "Arctic", "قطبی",
            0xFF7DD3FC, 0xFFBAE6FD, 0xFF5EEAD4, 0xFF08151D, 0xFF0E212D, 0xFF163142, 0xFFF0F9FF,
            0xFF0369A1, 0xFF0E7490, 0xFF0D9488, 0xFFF0F9FF, 0xFFFFFFFF, 0xFFDCF0FA, 0xFF0A2233,
            0xFF244860, 0xFFBAE0F2, 0xFF0C2A3B, 0xFF155E75),
        // 13. Emerald (Original Addition)
        makeSpec("emerald", "Emerald", "زمرد",
            0xFF34D399, 0xFF2DD4BF, 0xFFFBBF24, 0xFF041510, 0xFF09231B, 0xFF103429, 0xFFE6FFF5,
            0xFF059669, 0xFF0D9488, 0xFFD97706, 0xFFF0FDF8, 0xFFFFFFFF, 0xFFD7F5E9, 0xFF06261C,
            0xFF1A4F3E, 0xFFBCE6D5, 0xFF062E22, 0xFF047857),
        // 14. Copper (Original Addition)
        makeSpec("copper", "Copper", "مسی",
            0xFFD97757, 0xFFF5B08C, 0xFF5EEAD4, 0xFF180E0B, 0xFF241611, 0xFF332018, 0xFFFAF0EB,
            0xFFA84A2C, 0xFFC2643F, 0xFF0F766E, 0xFFFDF6F2, 0xFFFFFFFF, 0xFFF3E2DA, 0xFF2A140D,
            0xFF4B3025, 0xFFE3C7BB, 0xFF2E1710, 0xFF7A321D),
        // 15. Lavender (Original Addition)
        makeSpec("lavender", "Lavender", "اسطوخودوس",
            0xFFA5B4FC, 0xFFC4B5FD, 0xFFF9A8D4, 0xFF0E0E1D, 0xFF16162C, 0xFF21213F, 0xFFEEF0FF,
            0xFF4F46E5, 0xFF7C3AED, 0xFFDB2777, 0xFFF6F6FF, 0xFFFFFFFF, 0xFFE6E6FB, 0xFF171738,
            0xFF32325E, 0xFFCECEF2, 0xFF1E1B4B, 0xFF4338CA)
    )

    fun byId(id: String): BridgeThemeSpec =
        allThemes.firstOrNull { it.id == id } ?: allThemes.first()
}
