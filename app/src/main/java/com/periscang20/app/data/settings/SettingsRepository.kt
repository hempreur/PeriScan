package com.periscang20.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class ThemeMode(val label: String) { SYSTEM("Selon le système"), LIGHT("Clair"), DARK("Sombre") }

data class AppSettings(
    val serviceName: String = "",
    val nearDays: Int = 2,
    val rapidScan: Boolean = true,
    val autoDetect: Boolean = false,
    val savePhotos: Boolean = true,
    val reuseLastDlc: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val largeText: Boolean = false,
    val activeInventoryId: String? = null,
    /** Proposer d'ajouter à la base les produits inconnus scannés pendant la gestion. */
    val offerAddToCatalog: Boolean = true,
    /** Dernier rayon saisi (repris pour enchaîner les étiquettes d'un même rayon). */
    val lastShelf: String = "",
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "periscang20_settings")

/** Paramètres conservés localement (DataStore). */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    private object Keys {
        val serviceName = stringPreferencesKey("service_name")
        val nearDays = intPreferencesKey("near_days")
        val rapidScan = booleanPreferencesKey("rapid_scan")
        val autoDetect = booleanPreferencesKey("auto_detect")
        val savePhotos = booleanPreferencesKey("save_photos")
        val reuseLastDlc = booleanPreferencesKey("reuse_last_dlc")
        val themeMode = stringPreferencesKey("theme_mode")
        val largeText = booleanPreferencesKey("large_text")
        val activeInventory = stringPreferencesKey("active_inventory")
        val offerAddToCatalog = booleanPreferencesKey("offer_add_catalog")
        val lastShelf = stringPreferencesKey("last_shelf")
    }

    val settings: Flow<AppSettings> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            val d = AppSettings()
            AppSettings(
                serviceName = p[Keys.serviceName] ?: d.serviceName,
                nearDays = (p[Keys.nearDays] ?: d.nearDays).coerceIn(0, 60),
                rapidScan = p[Keys.rapidScan] ?: d.rapidScan,
                autoDetect = p[Keys.autoDetect] ?: d.autoDetect,
                savePhotos = p[Keys.savePhotos] ?: d.savePhotos,
                reuseLastDlc = p[Keys.reuseLastDlc] ?: d.reuseLastDlc,
                themeMode = p[Keys.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
                largeText = p[Keys.largeText] ?: d.largeText,
                activeInventoryId = p[Keys.activeInventory],
                offerAddToCatalog = p[Keys.offerAddToCatalog] ?: d.offerAddToCatalog,
                lastShelf = p[Keys.lastShelf] ?: d.lastShelf,
            )
        }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setServiceName(v: String) = store.edit { it[Keys.serviceName] = v.trim() }
    suspend fun setNearDays(v: Int) = store.edit { it[Keys.nearDays] = v.coerceIn(0, 60) }
    suspend fun setRapidScan(v: Boolean) = store.edit { it[Keys.rapidScan] = v }
    suspend fun setAutoDetect(v: Boolean) = store.edit { it[Keys.autoDetect] = v }
    suspend fun setSavePhotos(v: Boolean) = store.edit { it[Keys.savePhotos] = v }
    suspend fun setReuseLastDlc(v: Boolean) = store.edit { it[Keys.reuseLastDlc] = v }
    suspend fun setThemeMode(v: ThemeMode) = store.edit { it[Keys.themeMode] = v.name }
    suspend fun setLargeText(v: Boolean) = store.edit { it[Keys.largeText] = v }
    suspend fun setOfferAddToCatalog(v: Boolean) = store.edit { it[Keys.offerAddToCatalog] = v }
    suspend fun setLastShelf(v: String) = store.edit { it[Keys.lastShelf] = v.trim() }
    suspend fun setActiveInventory(id: String?) = store.edit {
        if (id == null) it.remove(Keys.activeInventory) else it[Keys.activeInventory] = id
    }
}
