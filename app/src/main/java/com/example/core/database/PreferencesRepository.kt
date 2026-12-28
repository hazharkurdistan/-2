package com.example.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AppLanguage
import com.example.core.model.CalendarSystem
import com.example.core.model.DensityMode
import com.example.core.model.DeviceRole
import com.example.core.model.DigitStyle
import com.example.core.model.FontChoice
import com.example.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.bridgeDataStore: DataStore<Preferences> by preferencesDataStore(name = "bridgephone_prefs")

data class BridgeUserSettings(
    val role: DeviceRole = DeviceRole.UNSET,
    val localDeviceId: String = "",
    val localDeviceName: String = "",
    val language: AppLanguage = AppLanguage.ENGLISH,
    val calendarSystem: CalendarSystem = CalendarSystem.GREGORIAN,
    val digitStyle: DigitStyle = DigitStyle.WESTERN,
    val themeId: String = "ocean",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val useDynamicColor: Boolean = false,
    val customAccentHex: String? = null,
    val fontChoice: FontChoice = FontChoice.AUTO,
    val densityMode: DensityMode = DensityMode.STANDARD,
    val cornerRadiusDp: Float = 20f,
    val reducedMotion: Boolean = false,
    val autoReconnect: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val backupTreeUri: String? = null,
    val backupFolderName: String? = null,
    val appLockEnabled: Boolean = false,
    val favoriteThemeIds: Set<String> = emptySet(),
    val chatWallpaperId: String = "midnight_grid"
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val ROLE = stringPreferencesKey("role")
        val DEVICE_ID = stringPreferencesKey("local_device_id")
        val DEVICE_NAME = stringPreferencesKey("local_device_name")
        val LANGUAGE = stringPreferencesKey("language")
        val CALENDAR = stringPreferencesKey("calendar_system")
        val DIGITS = stringPreferencesKey("digit_style")
        val THEME_ID = stringPreferencesKey("theme_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val CUSTOM_ACCENT = stringPreferencesKey("custom_accent")
        val FONT_CHOICE = stringPreferencesKey("font_choice")
        val DENSITY_MODE = stringPreferencesKey("density_mode")
        val CORNER_RADIUS = floatPreferencesKey("corner_radius")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val BACKUP_TREE_URI = stringPreferencesKey("backup_tree_uri")
        val BACKUP_FOLDER_NAME = stringPreferencesKey("backup_folder_name")
        val APP_LOCK = booleanPreferencesKey("app_lock_enabled")
        val FAV_THEMES = stringPreferencesKey("fav_themes")
        val CHAT_WALLPAPER = stringPreferencesKey("chat_wallpaper")
    }

    val settings: Flow<BridgeUserSettings> = context.bridgeDataStore.data.map { p ->
        BridgeUserSettings(
            role = DeviceRole.fromWire(p[Keys.ROLE] ?: "unset"),
            localDeviceId = p[Keys.DEVICE_ID] ?: "",
            localDeviceName = p[Keys.DEVICE_NAME] ?: android.os.Build.MODEL.orEmpty().ifBlank { "BridgePhone" },
            language = AppLanguage.fromCode(p[Keys.LANGUAGE] ?: "en"),
            calendarSystem = CalendarSystem.entries.firstOrNull { it.code == p[Keys.CALENDAR] } ?: CalendarSystem.GREGORIAN,
            digitStyle = DigitStyle.entries.firstOrNull { it.code == p[Keys.DIGITS] } ?: DigitStyle.WESTERN,
            themeId = p[Keys.THEME_ID] ?: "ocean",
            themeMode = ThemeMode.entries.firstOrNull { it.code == p[Keys.THEME_MODE] } ?: ThemeMode.DARK,
            useDynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
            customAccentHex = p[Keys.CUSTOM_ACCENT]?.takeIf { it.isNotBlank() },
            fontChoice = FontChoice.entries.firstOrNull { it.code == p[Keys.FONT_CHOICE] } ?: FontChoice.AUTO,
            densityMode = DensityMode.entries.firstOrNull { it.code == p[Keys.DENSITY_MODE] } ?: DensityMode.STANDARD,
            cornerRadiusDp = p[Keys.CORNER_RADIUS] ?: 20f,
            reducedMotion = p[Keys.REDUCED_MOTION] ?: false,
            autoReconnect = p[Keys.AUTO_RECONNECT] ?: true,
            onboardingCompleted = p[Keys.ONBOARDING_DONE] ?: false,
            backupTreeUri = p[Keys.BACKUP_TREE_URI],
            backupFolderName = p[Keys.BACKUP_FOLDER_NAME],
            appLockEnabled = p[Keys.APP_LOCK] ?: false,
            favoriteThemeIds = p[Keys.FAV_THEMES]?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
            chatWallpaperId = p[Keys.CHAT_WALLPAPER] ?: "midnight_grid"
        )
    }

    suspend fun ensureLocalIdentity(): String {
        var id = ""
        context.bridgeDataStore.edit { p ->
            val existing = p[Keys.DEVICE_ID]
            if (existing.isNullOrBlank()) {
                id = "bp-" + UUID.randomUUID().toString()
                p[Keys.DEVICE_ID] = id
            } else {
                id = existing
            }
            if (p[Keys.DEVICE_NAME].isNullOrBlank()) {
                p[Keys.DEVICE_NAME] = android.os.Build.MODEL.orEmpty().ifBlank { "BridgePhone" }
            }
        }
        return id
    }

    suspend fun setRole(role: DeviceRole) {
        context.bridgeDataStore.edit { p ->
            p[Keys.ROLE] = role.wireValue
            p[Keys.ONBOARDING_DONE] = role != DeviceRole.UNSET
        }
    }

    suspend fun setDeviceName(name: String) {
        context.bridgeDataStore.edit { it[Keys.DEVICE_NAME] = name.trim().take(36) }
    }

    suspend fun setLanguage(lang: AppLanguage) {
        context.bridgeDataStore.edit { p ->
            p[Keys.LANGUAGE] = lang.code
            if (lang == AppLanguage.PERSIAN) {
                p[Keys.CALENDAR] = CalendarSystem.JALALI.code
                p[Keys.DIGITS] = DigitStyle.PERSIAN.code
            } else {
                p[Keys.CALENDAR] = CalendarSystem.GREGORIAN.code
                p[Keys.DIGITS] = DigitStyle.WESTERN.code
            }
        }
    }

    suspend fun setCalendarSystem(cal: CalendarSystem) {
        context.bridgeDataStore.edit { it[Keys.CALENDAR] = cal.code }
    }

    suspend fun setDigitStyle(style: DigitStyle) {
        context.bridgeDataStore.edit { it[Keys.DIGITS] = style.code }
    }

    suspend fun setTheme(themeId: String) {
        context.bridgeDataStore.edit { it[Keys.THEME_ID] = themeId }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.bridgeDataStore.edit { it[Keys.THEME_MODE] = mode.code }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.bridgeDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setCustomAccent(hex: String?) {
        context.bridgeDataStore.edit {
            if (hex.isNullOrBlank()) it.remove(Keys.CUSTOM_ACCENT) else it[Keys.CUSTOM_ACCENT] = hex
        }
    }

    suspend fun setFontChoice(font: FontChoice) {
        context.bridgeDataStore.edit { it[Keys.FONT_CHOICE] = font.code }
    }

    suspend fun setDensityMode(density: DensityMode) {
        context.bridgeDataStore.edit { it[Keys.DENSITY_MODE] = density.code }
    }

    suspend fun setCornerRadius(radius: Float) {
        context.bridgeDataStore.edit { it[Keys.CORNER_RADIUS] = radius.coerceIn(8f, 32f) }
    }

    suspend fun setReducedMotion(reduced: Boolean) {
        context.bridgeDataStore.edit { it[Keys.REDUCED_MOTION] = reduced }
    }

    suspend fun toggleFavoriteTheme(themeId: String) {
        context.bridgeDataStore.edit { p ->
            val current = p[Keys.FAV_THEMES]?.split(",")?.filter { it.isNotBlank() }?.toMutableSet() ?: mutableSetOf()
            if (!current.add(themeId)) current.remove(themeId)
            p[Keys.FAV_THEMES] = current.joinToString(",")
        }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.bridgeDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setBackupFolder(uri: String, displayName: String) {
        context.bridgeDataStore.edit { p ->
            p[Keys.BACKUP_TREE_URI] = uri
            p[Keys.BACKUP_FOLDER_NAME] = displayName
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.bridgeDataStore.edit { it[Keys.APP_LOCK] = enabled }
    }

    suspend fun setChatWallpaper(wallpaperId: String) {
        context.bridgeDataStore.edit { it[Keys.CHAT_WALLPAPER] = wallpaperId }
    }
}
