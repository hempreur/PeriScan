package com.periscang20.app.ui.reference

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.data.db.ReferenceSourceEntity
import com.periscang20.app.data.repository.CatalogRepository
import com.periscang20.app.reference.ColumnRole
import com.periscang20.app.reference.ReferenceRow
import com.periscang20.app.reference.ReferenceSource
import com.periscang20.app.reference.Table
import com.periscang20.app.reference.TableImport
import com.periscang20.app.ui.common.Prices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Type de fichier importé : détermine la priorité et la destination des données. */
enum class FileKind(val label: String, val source: ReferenceSource) {
    STORE("Données du magasin", ReferenceSource.STORE),
    GS1("Fichier GS1 / CodeOnline", ReferenceSource.GS1),
    OTHER("Autre référentiel", ReferenceSource.OTHER),
}

data class PendingImport(
    val fileName: String,
    val table: Table,
    val mapping: List<ColumnRole>,
    val kind: FileKind = FileKind.STORE,
)

/** Résultat de « Tester un code-barres ». */
data class CodeTest(val code: String, val lines: List<String>, val searching: Boolean = false)

data class ReferenceUiState(
    val test: CodeTest? = null,
    val busy: Boolean = false,
    val progress: String? = null,
    val message: String? = null,
    val pending: PendingImport? = null,
)

class ReferenceViewModel(private val c: AppContainer) : ViewModel() {
    val sources: StateFlow<List<ReferenceSourceEntity>> = c.reference.observeSources()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val total: StateFlow<Int> = c.reference.observeTotal().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val onlineLookup: StateFlow<Boolean> = c.settings.settings.map { it.onlineLookup }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _state = MutableStateFlow(ReferenceUiState())
    val state: StateFlow<ReferenceUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun setOnlineLookup(v: Boolean) = viewModelScope.launch { c.settings.setOnlineLookup(v) }

    init {
        // Gâchette du PDA sur cet écran : teste directement le code lu.
        viewModelScope.launch { c.scanner.scans.collect { testCode(it.code) } }
    }

    /** Montre ce que PeriScan trouve pour un code : base produits, bases de référence, en ligne. */
    fun testCode(raw: String) {
        val code = raw.trim()
        if (code.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(test = CodeTest(code, listOf("Recherche…"), searching = true)) }
            val lines = mutableListOf<String>()
            val norm = com.periscang20.app.ocr.Ean.normalize(code)
            lines += "Code lu : « $code »" + if (norm != code) " → $norm" else ""
            lines += when {
                com.periscang20.app.ocr.Ean.isValid(norm) && norm.length == 13 && norm.startsWith("2") -> "Type : code interne magasin (préfixe 2, poids/prix variable)"
                com.periscang20.app.ocr.Ean.isValid(norm) -> "Type : EAN-${norm.length} valide"
                else -> "Type : pas un EAN (code article ou code interne ?)"
            }
            val item = c.catalog.findByBarcode(code) ?: c.catalog.findByInternalCode(code)
            lines += if (item != null) "Base produits : « ${item.name} » (la base produits est prioritaire, les bases de référence ne sont pas consultées)"
            else "Base produits : absent"
            val local = runCatching { c.reference.lookup(code) }.getOrNull()
            lines += if (local != null) "Bases de référence : « ${local.displayName} » – ${local.source.label}" else "Bases de référence du téléphone : absent"
            if (local == null) {
                if (onlineLookup.value) {
                    _state.update { it.copy(test = CodeTest(code, lines + "En ligne : recherche…", searching = true)) }
                    val online = runCatching { c.reference.lookupOnline(code) }.getOrNull()
                    lines += if (online != null) "En ligne (Open Food Facts) : « ${online.displayName} »" else "En ligne (Open Food Facts) : absent ou pas de connexion"
                } else lines += "En ligne : désactivé"
            }
            _state.update { it.copy(test = CodeTest(code, lines)) }
        }
    }

    fun downloadOpenFoodFacts() {
        if (_state.value.busy) return
        job = viewModelScope.launch {
            _state.update { it.copy(busy = true, progress = "Connexion…", message = null) }
            try {
                val s = c.reference.downloadOpenFoodFacts { p -> _state.update { it.copy(progress = p) } }
                _state.update {
                    it.copy(busy = false, progress = null,
                        message = "Open Food Facts chargé : ${s.stored} produits" +
                            if (s.skippedDuplicates > 0) " (${s.skippedDuplicates} doublons déjà fournis par une source prioritaire)." else ".")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(busy = false, progress = null, message = "Téléchargement annulé.") }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, progress = null, message = "Téléchargement impossible : ${e.message ?: "pas de connexion ?"}") }
            }
        }
    }

    fun cancel() { job?.cancel() }

    fun deleteSource(source: String) = viewModelScope.launch {
        runCatching { ReferenceSource.valueOf(source) }.getOrNull()?.let { c.reference.deleteSource(it) }
        _state.update { it.copy(message = "Source supprimée.") }
    }

    /** Lit un fichier CSV et prépare l'import (colonnes reconnues automatiquement, modifiables). */
    fun openFile(resolver: ContentResolver, uri: Uri, name: String) = viewModelScope.launch {
        _state.update { it.copy(busy = true, progress = "Lecture du fichier…", message = null) }
        try {
            val table = withContext(Dispatchers.IO) {
                val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Fichier inaccessible.")
                TableImport.read(bytes)
            }
            if (table.header.isEmpty() || table.rows.isEmpty()) error("Le fichier est vide ou illisible.")
            _state.update { it.copy(busy = false, progress = null, pending = PendingImport(name, table, TableImport.autoMap(table.header))) }
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, progress = null, message = "Lecture impossible : ${e.message}") }
        }
    }

    fun setRole(column: Int, role: ColumnRole) = _state.update { s ->
        val p = s.pending ?: return@update s
        s.copy(pending = p.copy(mapping = p.mapping.mapIndexed { i, r -> if (i == column) role else if (r == role && role != ColumnRole.IGNORE) ColumnRole.IGNORE else r }))
    }

    fun setKind(kind: FileKind) = _state.update { s -> s.copy(pending = s.pending?.copy(kind = kind)) }
    fun dismissImport() = _state.update { it.copy(pending = null) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    /**
     * Importe le fichier : base de référence (sans doublon, selon la priorité de la source) et,
     * pour les données du magasin, création / mise à jour des fiches de la base produits.
     */
    fun runImport() {
        val p = _state.value.pending ?: return
        if (ColumnRole.BARCODE !in p.mapping && ColumnRole.INTERNAL_CODE !in p.mapping) {
            _state.update { it.copy(message = "Indiquez au moins la colonne « Code-barres » ou « Code article ».") }
            return
        }
        if (ColumnRole.NAME !in p.mapping) {
            _state.update { it.copy(message = "Indiquez la colonne « Nom / libellé ».") }
            return
        }
        job = viewModelScope.launch {
            _state.update { it.copy(busy = true, pending = null, progress = "Import de ${p.table.rows.size} lignes…") }
            try {
                val v = { row: List<String>, r: ColumnRole -> TableImport.value(row, p.mapping, r) }
                val refRows = p.table.rows.asSequence().mapNotNull { row ->
                    val code = v(row, ColumnRole.BARCODE) ?: return@mapNotNull null
                    val name = v(row, ColumnRole.NAME) ?: return@mapNotNull null
                    ReferenceRow(code, name, v(row, ColumnRole.BRAND), v(row, ColumnRole.QUANTITY), v(row, ColumnRole.CATEGORY) ?: v(row, ColumnRole.SHELF))
                }
                val stats = c.reference.import(p.kind.source, refRows, p.fileName, replaceSource = false) { n ->
                    _state.update { it.copy(progress = "Base de référence : $n lignes…") }
                }
                var msg = "${p.fileName} : ${stats.stored} produits de référence" +
                    (if (stats.skippedDuplicates > 0) ", ${stats.skippedDuplicates} doublons écartés" else "") +
                    (if (stats.invalid > 0) ", ${stats.invalid} lignes ignorées" else "")
                if (p.kind == FileKind.STORE) {
                    val storeRows = p.table.rows.map { row ->
                        CatalogRepository.StoreRow(
                            barcode = v(row, ColumnRole.BARCODE),
                            internalCode = v(row, ColumnRole.INTERNAL_CODE),
                            name = v(row, ColumnRole.NAME),
                            priceCents = v(row, ColumnRole.PRICE)?.let { Prices.parse(it) },
                            shelf = v(row, ColumnRole.SHELF),
                        )
                    }
                    val (created, updated) = c.catalog.importStoreRows(storeRows) { n ->
                        _state.update { it.copy(progress = "Base produits : $n / ${storeRows.size}…") }
                    }
                    msg += ". Base produits : $created fiche(s) créée(s), $updated mise(s) à jour"
                }
                _state.update { it.copy(busy = false, progress = null, message = "$msg.") }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(busy = false, progress = null, message = "Import interrompu.") }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, progress = null, message = "Import impossible : ${e.message}") }
            }
        }
    }
}
