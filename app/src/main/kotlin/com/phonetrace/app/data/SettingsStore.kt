package com.phonetrace.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { SYSTEM("Sistem"), LIGHT("Açık"), DARK("Koyu") }

data class UserSettings(
    val onboardingDone: Boolean = false,
    val dailyMode: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val retentionDays: Int = 30,
    val biometricLock: Boolean = false,
    val nightWindowEnabled: Boolean = false,
    val nightStartMinute: Int = 23 * 60,
    val nightEndMinute: Int = 7 * 60,
    val motionEnabled: Boolean = false,
)

/** Senkronizasyonun iç durumu. */
data class SyncState(
    val cursor: Long? = null,
    val lastWall: Long? = null,
    val lastElapsed: Long? = null,
    val clockChanged: Boolean = false,
    val usageAccessKnown: Boolean? = null,
    val lastBootCount: Int? = null,
    val lastCleanup: Long = 0,
    /** Kullanıcı tüm kayıtları sildiğinde: bu andan önceki olaylar otomatik senkronla geri alınmaz. */
    val importFloor: Long? = null,
)

class SettingsStore(private val store: DataStore<Preferences>) {
    private object K {
        val onboarding = booleanPreferencesKey("onboarding_done")
        val daily = booleanPreferencesKey("daily_mode")
        val theme = stringPreferencesKey("theme")
        val retention = intPreferencesKey("retention_days")
        val bio = booleanPreferencesKey("biometric_lock")
        val nightEnabled = booleanPreferencesKey("night_window_enabled")
        val nightStart = intPreferencesKey("night_start")
        val nightEnd = intPreferencesKey("night_end")
        val motion = booleanPreferencesKey("motion_enabled")
        val cursor = longPreferencesKey("sync_cursor")
        val lastWall = longPreferencesKey("last_wall")
        val lastElapsed = longPreferencesKey("last_elapsed")
        val clockChanged = booleanPreferencesKey("clock_changed")
        val usageKnown = booleanPreferencesKey("usage_access_known")
        val bootCount = intPreferencesKey("boot_count")
        val cleanup = longPreferencesKey("last_cleanup")
        val floor = longPreferencesKey("import_floor")
    }

    val settings: Flow<UserSettings> = store.data.map { p ->
        UserSettings(
            onboardingDone = p[K.onboarding] ?: false,
            dailyMode = p[K.daily] ?: false,
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            retentionDays = p[K.retention] ?: 30,
            biometricLock = p[K.bio] ?: false,
            nightWindowEnabled = p[K.nightEnabled] ?: false,
            nightStartMinute = p[K.nightStart] ?: (23 * 60),
            nightEndMinute = p[K.nightEnd] ?: (7 * 60),
            motionEnabled = p[K.motion] ?: false,
        )
    }

    suspend fun current(): UserSettings = settings.first()

    suspend fun syncState(): SyncState = store.data.first().let { p ->
        SyncState(
            cursor = p[K.cursor], lastWall = p[K.lastWall], lastElapsed = p[K.lastElapsed],
            clockChanged = p[K.clockChanged] ?: false, usageAccessKnown = p[K.usageKnown],
            lastBootCount = p[K.bootCount], lastCleanup = p[K.cleanup] ?: 0, importFloor = p[K.floor],
        )
    }

    suspend fun saveSyncState(s: SyncState) {
        store.edit { p ->
            s.cursor?.let { p[K.cursor] = it } ?: p.remove(K.cursor)
            s.lastWall?.let { p[K.lastWall] = it }
            s.lastElapsed?.let { p[K.lastElapsed] = it }
            p[K.clockChanged] = s.clockChanged
            s.usageAccessKnown?.let { p[K.usageKnown] = it }
            s.lastBootCount?.let { p[K.bootCount] = it }
            p[K.cleanup] = s.lastCleanup
            s.importFloor?.let { p[K.floor] = it }
        }
    }

    suspend fun markClockChanged() = store.edit { it[K.clockChanged] = true }

    suspend fun setOnboardingDone() = store.edit { it[K.onboarding] = true }
    suspend fun setDailyMode(v: Boolean) = store.edit { it[K.daily] = v }
    suspend fun setTheme(v: ThemeMode) = store.edit { it[K.theme] = v.name }
    suspend fun setRetention(days: Int) = store.edit { it[K.retention] = days }
    suspend fun setBiometric(v: Boolean) = store.edit { it[K.bio] = v }
    suspend fun setMotion(v: Boolean) = store.edit { it[K.motion] = v }
    suspend fun setNightWindow(enabled: Boolean, start: Int, end: Int) = store.edit {
        it[K.nightEnabled] = enabled; it[K.nightStart] = start; it[K.nightEnd] = end
    }
}
