package com.periscang20.app.ui.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.backup.BackupPreview
import com.periscang20.app.backup.ImportMode
import com.periscang20.app.data.settings.AppSettings
import com.periscang20.app.data.settings.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BackupUiState(
    val busy: Boolean = false,
    val preview: BackupPreview? = null,
    val message: String? = null,
)

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _backup = MutableStateFlow(BackupUiState())
    val backup: StateFlow<BackupUiState> = _backup.asStateFlow()

    fun selectUser(v: String) = viewModelScope.launch { c.settings.selectUser(v) }
    fun removeUser(v: String) = viewModelScope.launch {
        c.settings.removeUser(v)
        _backup.update { it.copy(message = "Utilisateur « $v » retiré.") }
    }
    fun addUser(v: String) = viewModelScope.launch {
        val ok = c.settings.addUser(v)
        _backup.update {
            it.copy(message = if (ok) "Utilisateur « ${v.trim()} » ajouté et sélectionné." else "Ce nom est vide ou existe déjà.")
        }
    }
    fun setNearDays(v: Int) = viewModelScope.launch { c.settings.setNearDays(v) }
    fun setRapidScan(v: Boolean) = viewModelScope.launch { c.settings.setRapidScan(v) }
    fun setAutoDetect(v: Boolean) = viewModelScope.launch { c.settings.setAutoDetect(v) }
    fun setSavePhotos(v: Boolean) = viewModelScope.launch { c.settings.setSavePhotos(v) }
    fun setReuseLastDlc(v: Boolean) = viewModelScope.launch { c.settings.setReuseLastDlc(v) }
    fun setTheme(v: ThemeMode) = viewModelScope.launch { c.settings.setThemeMode(v) }
    fun setOfferAddToCatalog(v: Boolean) = viewModelScope.launch { c.settings.setOfferAddToCatalog(v) }
    fun setLargeText(v: Boolean) = viewModelScope.launch { c.settings.setLargeText(v) }

    fun export(resolver: ContentResolver, uri: Uri, includePhotos: Boolean) = viewModelScope.launch {
        _backup.update { it.copy(busy = true) }
        try {
            val count = withContext(Dispatchers.IO) {
                resolver.openOutputStream(uri)?.use { c.backupManager.exportZip(it, includePhotos) } ?: error("Emplacement inaccessible.")
            }
            _backup.update { it.copy(busy = false, message = "Sauvegarde créée : $count produit(s)${if (includePhotos) ", photos incluses" else ""}.") }
        } catch (e: Exception) {
            _backup.update { it.copy(busy = false, message = "Sauvegarde impossible : ${e.message}") }
        }
    }

    /** Lit et vérifie la sauvegarde ; rien n'est modifié avant confirmation. */
    fun inspect(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        _backup.update { it.copy(busy = true) }
        try {
            val preview = withContext(Dispatchers.IO) {
                resolver.openInputStream(uri)?.use { c.backupManager.read(it) } ?: error("Fichier inaccessible.")
            }
            _backup.update { it.copy(busy = false, preview = preview) }
        } catch (e: Exception) {
            _backup.update { it.copy(busy = false, message = "Lecture impossible : ${e.message}") }
        }
    }

    fun apply(mode: ImportMode) = viewModelScope.launch {
        val preview = _backup.value.preview ?: return@launch
        _backup.update { it.copy(busy = true, preview = null) }
        try {
            val r = c.backupManager.apply(preview, mode)
            if (mode == ImportMode.REPLACE) c.settings.setActiveInventory(null)
            _backup.update {
                it.copy(
                    busy = false,
                    message = "Import terminé : ${r.importedInventories} inventaire(s), ${r.importedProducts} produit(s), " +
                        "${r.importedCatalogItems} fiche(s) de la base, ${r.importedPhotos} photo(s)" +
                        if (r.skippedInventories > 0) ". ${r.skippedInventories} inventaire(s) déjà présent(s) ignoré(s)." else ".",
                )
            }
        } catch (e: Exception) {
            c.backupManager.discard(preview)
            _backup.update { it.copy(busy = false, message = "Import impossible, aucune donnée modifiée : ${e.message}") }
        }
    }

    fun cancelImport() {
        _backup.value.preview?.let { c.backupManager.discard(it) }
        _backup.update { it.copy(preview = null) }
    }

    fun consumeMessage() = _backup.update { it.copy(message = null) }
}
