package ir.morvarid.desk.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "morvarid_settings")

data class Settings(
    val consultantName: String = "",
    val officeName: String = "دفتر مروارید",
    val scrapeIntervalMin: Int = 5,
    val scoutEnabled: Boolean = true,
    val autoStart: Boolean = true,
    val notifySound: String = "notify_chime",
    val overlayEnabled: Boolean = true,
    val themeMode: String = "dark",          // dark | light | system
    val city: String = "tehran",
    val cloudSync: Boolean = false,
    val seeded: Boolean = false,
    val sampleData: Boolean = true,
    val lastScrapeAt: Long = 0L,
    val minPriceFilter: Long = 0L,
    val maxPriceFilter: Long = 0L
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val CONSULTANT = stringPreferencesKey("consultant_name")
        val OFFICE = stringPreferencesKey("office_name")
        val INTERVAL = intPreferencesKey("scrape_interval_min")
        val SCOUT = booleanPreferencesKey("scout_enabled")
        val AUTO_START = booleanPreferencesKey("auto_start")
        val SOUND = stringPreferencesKey("notify_sound")
        val OVERLAY = booleanPreferencesKey("overlay_enabled")
        val THEME = stringPreferencesKey("theme_mode")
        val CITY = stringPreferencesKey("city")
        val CLOUD = booleanPreferencesKey("cloud_sync")
        val SEEDED = booleanPreferencesKey("seeded_v1")
        val SAMPLE = booleanPreferencesKey("sample_data")
        val LAST_SCRAPE = longPreferencesKey("last_scrape_at")
        val MIN_PRICE = longPreferencesKey("filter_min_price")
        val MAX_PRICE = longPreferencesKey("filter_max_price")
    }

    val flow: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            consultantName = p[Keys.CONSULTANT] ?: "",
            officeName = p[Keys.OFFICE] ?: "دفتر مروارید",
            scrapeIntervalMin = (p[Keys.INTERVAL] ?: 5).coerceIn(5, 60),
            scoutEnabled = p[Keys.SCOUT] ?: true,
            autoStart = p[Keys.AUTO_START] ?: true,
            notifySound = p[Keys.SOUND] ?: "notify_chime",
            overlayEnabled = p[Keys.OVERLAY] ?: true,
            themeMode = p[Keys.THEME] ?: "dark",
            city = p[Keys.CITY] ?: "tehran",
            cloudSync = p[Keys.CLOUD] ?: false,
            seeded = p[Keys.SEEDED] ?: false,
            sampleData = p[Keys.SAMPLE] ?: true,
            lastScrapeAt = p[Keys.LAST_SCRAPE] ?: 0L,
            minPriceFilter = p[Keys.MIN_PRICE] ?: 0L,
            maxPriceFilter = p[Keys.MAX_PRICE] ?: 0L
        )
    }

    suspend fun setConsultantName(v: String) = context.dataStore.edit { it[Keys.CONSULTANT] = v }
    suspend fun setOfficeName(v: String) = context.dataStore.edit { it[Keys.OFFICE] = v }
    suspend fun setInterval(v: Int) = context.dataStore.edit { it[Keys.INTERVAL] = v.coerceIn(5, 60) }
    suspend fun setScoutEnabled(v: Boolean) = context.dataStore.edit { it[Keys.SCOUT] = v }
    suspend fun setAutoStart(v: Boolean) = context.dataStore.edit { it[Keys.AUTO_START] = v }
    suspend fun setNotifySound(v: String) = context.dataStore.edit { it[Keys.SOUND] = v }
    suspend fun setOverlayEnabled(v: Boolean) = context.dataStore.edit { it[Keys.OVERLAY] = v }
    suspend fun setThemeMode(v: String) = context.dataStore.edit { it[Keys.THEME] = v }
    suspend fun setCity(v: String) = context.dataStore.edit { it[Keys.CITY] = v }
    suspend fun setCloudSync(v: Boolean) = context.dataStore.edit { it[Keys.CLOUD] = v }
    suspend fun setSeeded(v: Boolean) = context.dataStore.edit { it[Keys.SEEDED] = v }
    suspend fun setSampleData(v: Boolean) = context.dataStore.edit { it[Keys.SAMPLE] = v }
    suspend fun setLastScrapeAt(v: Long) = context.dataStore.edit { it[Keys.LAST_SCRAPE] = v }
    suspend fun setPriceFilter(min: Long, max: Long) = context.dataStore.edit {
        it[Keys.MIN_PRICE] = min
        it[Keys.MAX_PRICE] = max
    }
}
