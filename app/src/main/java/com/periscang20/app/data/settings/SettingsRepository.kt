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
    /** Utilisateur (ou service) actuellement sélectionné : affiché au tableau de bord et dans les PDF. */
    val serviceName: String = "",
    /** Utilisateurs enregistrés, dans l'ordre d'ajout. */
    val users: List<String> = emptyList(),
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
    /** Mode launcher : PeriScan remplace l'écran d'accueil Android. */
    val kioskMode: Boolean = false,
    /** Masquer les barres Android (notifications, navigation) en mode launcher. */
    val hideSystemBars: Boolean = true,
    /** Empreinte du code de sortie du mode launcher (null = pas de code). */
    val kioskPinHash: String? = null,
    /** Lecture des codes-barres : automatique (scanner intégré si présent), scanner, caméra. */
    val scannerMode: com.periscang20.app.scanner.ScannerMode = com.periscang20.app.scanner.ScannerMode.AUTO,
    /** Capturer les lecteurs en mode clavier (lecteur Bluetooth, scanner non réclamé). */
    val keyboardWedge: Boolean = true,
    /** Rechercher en ligne (Open Food Facts) un code-barres absent des bases du téléphone. */
    val onlineLookup: Boolean = true,
)

private const val USER_SEPARATOR = '\u001F'
private fun encodeUsers(list: List<String>): String = list.joinToString(USER_SEPARATOR.toString())
private fun decodeUsers(raw: String?): List<String> =
    raw?.split(USER_SEPARATOR)?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "periscang20_settings")

/** Paramètres conservés localement (DataStore). */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    private object Keys {
        val serviceName = stringPreferencesKey("service_name")
        val users = stringPreferencesKey("users")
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
        val kioskMode = booleanPreferencesKey("kiosk_mode")
        val hideSystemBars = booleanPreferencesKey("hide_system_bars")
        val kioskPin = stringPreferencesKey("kiosk_pin_hash")
        val scannerMode = stringPreferencesKey("scanner_mode")
        val keyboardWedge = booleanPreferencesKey("keyboard_wedge")
        val onlineLookup = booleanPreferencesKey("online_lookup")
    }

    val settings: Flow<AppSettings> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            val d = AppSettings()
            AppSettings(
                serviceName = p[Keys.serviceName] ?: d.serviceName,
                // Migration : un nom saisi avant la liste devient le premier utilisateur.
                users = decodeUsers(p[Keys.users]).ifEmpty { listOfNotNull(p[Keys.serviceName]?.takeIf { it.isNotBlank() }) },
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
                kioskMode = p[Keys.kioskMode] ?: d.kioskMode,
                hideSystemBars = p[Keys.hideSystemBars] ?: d.hideSystemBars,
                kioskPinHash = p[Keys.kioskPin],
                scannerMode = p[Keys.scannerMode]?.let { runCatching { com.periscang20.app.scanner.ScannerMode.valueOf(it) }.getOrNull() } ?: d.scannerMode,
                keyboardWedge = p[Keys.keyboardWedge] ?: d.keyboardWedge,
                onlineLookup = p[Keys.onlineLookup] ?: d.onlineLookup,
            )
        }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setServiceName(v: String) = store.edit { it[Keys.serviceName] = v.trim() }

    /** Sélectionne l'utilisateur courant (doit faire partie de la liste). */
    suspend fun selectUser(name: String) = store.edit { it[Keys.serviceName] = name.trim() }

    /**
     * Ajoute un utilisateur à la liste et le sélectionne. Retourne false si le nom est vide
     * ou déjà présent (sans tenir compte des majuscules).
     */
    suspend fun addUser(name: String): Boolean {
        val n = name.trim().replace(Regex("\\s+"), " ").take(60)
        if (n.isEmpty()) return false
        var added = false
        store.edit { p ->
            val list = currentUsers(p)
            if (list.none { it.equals(n, ignoreCase = true) }) {
                p[Keys.users] = encodeUsers(list + n)
                p[Keys.serviceName] = n
                added = true
            }
        }
        return added
    }

    /** Retire un utilisateur ; si c'était l'utilisateur courant, le premier restant est sélectionné. */
    suspend fun removeUser(name: String) = store.edit { p ->
        val list = currentUsers(p).filterNot { it == name }
        p[Keys.users] = encodeUsers(list)
        if (p[Keys.serviceName] == name) p[Keys.serviceName] = list.firstOrNull().orEmpty()
    }

    private fun currentUsers(p: Preferences): List<String> =
        decodeUsers(p[Keys.users]).ifEmpty { listOfNotNull(p[Keys.serviceName]?.takeIf { it.isNotBlank() }) }
    suspend fun setNearDays(v: Int) = store.edit { it[Keys.nearDays] = v.coerceIn(0, 60) }
    suspend fun setRapidScan(v: Boolean) = store.edit { it[Keys.rapidScan] = v }
    suspend fun setAutoDetect(v: Boolean) = store.edit { it[Keys.autoDetect] = v }
    suspend fun setSavePhotos(v: Boolean) = store.edit { it[Keys.savePhotos] = v }
    suspend fun setReuseLastDlc(v: Boolean) = store.edit { it[Keys.reuseLastDlc] = v }
    suspend fun setThemeMode(v: ThemeMode) = store.edit { it[Keys.themeMode] = v.name }
    suspend fun setLargeText(v: Boolean) = store.edit { it[Keys.largeText] = v }
    suspend fun setScannerMode(v: com.periscang20.app.scanner.ScannerMode) = store.edit { it[Keys.scannerMode] = v.name }
    suspend fun setOnlineLookup(v: Boolean) = store.edit { it[Keys.onlineLookup] = v }
    suspend fun setKeyboardWedge(v: Boolean) = store.edit { it[Keys.keyboardWedge] = v }
    suspend fun setKioskMode(v: Boolean) = store.edit { it[Keys.kioskMode] = v }
    suspend fun setHideSystemBars(v: Boolean) = store.edit { it[Keys.hideSystemBars] = v }
    suspend fun setKioskPinHash(v: String?) = store.edit { if (v == null) it.remove(Keys.kioskPin) else it[Keys.kioskPin] = v }
    suspend fun setOfferAddToCatalog(v: Boolean) = store.edit { it[Keys.offerAddToCatalog] = v }
    suspend fun setLastShelf(v: String) = store.edit { it[Keys.lastShelf] = v.trim() }
    suspend fun setActiveInventory(id: String?) = store.edit {
        if (id == null) it.remove(Keys.activeInventory) else it[Keys.activeInventory] = id
    }
}
