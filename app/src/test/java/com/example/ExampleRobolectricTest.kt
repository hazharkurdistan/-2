package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.BridgeStrings
import com.example.core.model.AppLanguage
import com.example.core.model.TraceabilityCatalog
import com.example.ui.theme.BridgeThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun appName_andResources_matchBridgePhone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("BridgePhone", context.getString(R.string.app_name))
    }

    @Test
    fun themeLibrary_hasAtLeast15DistinctThemesIncludingAll10Mandatory() {
        val ids = BridgeThemes.allThemes.map { it.id }.toSet()
        assertTrue("Expected >= 15 themes, got ${ids.size}", ids.size >= 15)
        val required = setOf(
            "ocean", "sunset", "forest", "royal_purple", "rose",
            "mono", "neon", "desert", "amoled_black", "modern_blue"
        )
        assertTrue(ids.containsAll(required))
    }

    @Test
    fun localization_supportsBothEnglishLtrAndPersianRtl() {
        val en = BridgeStrings.forLanguage(AppLanguage.ENGLISH)
        val fa = BridgeStrings.forLanguage(AppLanguage.PERSIAN)
        assertEquals("Dialer", en.navDialer)
        assertEquals("شماره‌گیر", fa.navDialer)
        assertTrue(AppLanguage.PERSIAN.isRtl)
        assertTrue(!AppLanguage.ENGLISH.isRtl)
        assertTrue(TraceabilityCatalog.entries.size >= 15)
    }
}
