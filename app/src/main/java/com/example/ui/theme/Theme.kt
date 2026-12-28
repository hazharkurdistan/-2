package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.example.core.model.AppLanguage
import com.example.core.model.DensityMode
import com.example.core.model.FontChoice
import com.example.core.model.ThemeMode

@ImmutableHolder
data class BridgeDesignExtras(
    val semantic: SemanticColors,
    val cardRadius: Dp,
    val spacingUnit: Dp,
    val reducedMotion: Boolean,
    val themeSpec: BridgeThemeSpec
)

annotation class ImmutableHolder

val LocalBridgeExtras = staticCompositionLocalOf {
    val first = BridgeThemes.allThemes.first()
    BridgeDesignExtras(
        semantic = first.darkSemantic,
        cardRadius = 20.dp,
        spacingUnit = 16.dp,
        reducedMotion = false,
        themeSpec = first
    )
}

@Composable
fun BridgePhoneTheme(
    themeId: String = "ocean",
    themeMode: ThemeMode = ThemeMode.DARK,
    useDynamicColor: Boolean = false,
    language: AppLanguage = AppLanguage.ENGLISH,
    fontChoice: FontChoice = FontChoice.AUTO,
    densityMode: DensityMode = DensityMode.STANDARD,
    cornerRadiusDp: Float = 20f,
    reducedMotion: Boolean = false,
    customAccentHex: String? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val spec = BridgeThemes.byId(themeId)
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.SYSTEM -> systemDark
    }
    val forceAmoled = themeMode == ThemeMode.AMOLED || (isDark && spec.isAmoledNative)

    val baseScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> spec.darkScheme
        else -> spec.lightScheme
    }

    val accentOverride = customAccentHex?.let { hex ->
        runCatching { Color(hex.toColorInt()) }.getOrNull()
    }

    val finalScheme = baseScheme.let { s ->
        val withAmoled = if (forceAmoled) {
            s.copy(background = Color.Black, surface = Color(0xFF0A0A0D), surfaceVariant = Color(0xFF141419))
        } else s
        if (accentOverride != null) withAmoled.copy(primary = accentOverride) else withAmoled
    }

    val semantic = (if (isDark) spec.darkSemantic else spec.lightSemantic).let { sem ->
        if (accentOverride != null) sem.copy(info = accentOverride) else sem
    }

    val radius = cornerRadiusDp.coerceIn(8f, 32f).dp
    val shapes = Shapes(
        small = RoundedCornerShape((radius.value * 0.6f).dp),
        medium = RoundedCornerShape(radius),
        large = RoundedCornerShape((radius.value * 1.25f).dp)
    )
    val spacing = when (densityMode) {
        DensityMode.COMPACT -> 12.dp
        DensityMode.STANDARD -> 16.dp
        DensityMode.COMFORTABLE -> 20.dp
    }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalBridgeExtras provides BridgeDesignExtras(
            semantic = semantic,
            cardRadius = radius,
            spacingUnit = spacing,
            reducedMotion = reducedMotion,
            themeSpec = spec
        )
    ) {
        MaterialTheme(
            colorScheme = finalScheme,
            typography = buildBridgeTypography(language, fontChoice),
            shapes = shapes,
            content = content
        )
    }
}
