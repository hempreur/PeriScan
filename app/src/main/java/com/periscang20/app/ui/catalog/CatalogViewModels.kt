package com.periscang20.app.ui.catalog

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.backup.CsvExporter
import com.periscang20.app.domain.model.CatalogItem
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStreamWriter

data class CatalogListState(
    val loading: Boolean = true,
    val total: Int = 0,
    val query: String = "",
    /** Fiches regroupées par rayon (« Sans rayon » en dernier). */
    val groups: List<Pair<String, List<CatalogItem>>> = emptyList(),
) {
    val shown: Int get() = groups.sumOf { it.second.size }
}

class CatalogListViewModel(private val c: AppContainer) : ViewModel() {
    private val query = MutableStateFlow("")

    val state: StateFlow<CatalogListState> = combine(c.catalog.observeAll(), query) { items, q ->
        val filtered = filterCatalog(items, q)
        CatalogListState(
            loading = false,
            total = items.size,
            query = q,
            groups = filtered.groupBy { it.shelf?.takeIf { s -> s.isNotBlank() } ?: NO_SHELF }.toList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CatalogListState())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun setQuery(q: String) { query.value = q }

    /** Export CSV de la base produits (Excel : UTF-8 avec BOM, séparateur « ; »). */
    fun exportCsv(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        try {
            val items = c.catalog.getAll().sortedWith(compareBy({ it.shelf.orEmpty().lowercase() }, { it.name.lowercase() }))
            withContext(Dispatchers.IO) {
                resolver.openOutputStream(uri)?.use { out ->
                    val w = OutputStreamWriter(out, Charsets.UTF_8)
                    w.write("﻿")
                    w.write(listOf("Rayon", "Nom du produit", "Prix", "Code-barres", "Code ident.", "Type de date", "Contrôles", "Créé le", "Texte de l'étiquette").joinToString(";") { CsvExporter.escape(it) } + "\r\n")
                    items.forEach { i ->
                        w.write(
                            listOf(
                                i.shelf.orEmpty(), i.name, i.priceCents?.let { com.periscang20.app.ui.common.Prices.format(it) }.orEmpty(),
                                i.barcode.orEmpty(), i.internalCode.orEmpty(), i.defaultDateType.label, i.timesScanned.toString(),
                                Formats.dateTime(i.createdAt), i.ocrText.replace("\n", " | "),
                            ).joinToString(";") { CsvExporter.escape(it) } + "\r\n",
                        )
                    }
                    w.flush()
                } ?: error("Emplacement inaccessible.")
            }
            _messages.emit("Base produits exportée (${items.size} fiches).")
        } catch (e: Exception) {
            _messages.emit("Export impossible : ${e.message}")
        }
    }

    companion object {
        const val NO_SHELF = "Sans rayon"
    }
}

data class CatalogItemState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val item: CatalogItem? = null,
    val name: String = "",
    val shelf: String = "",
    val dateType: DateType = DateType.DLC,
    val ocrText: String = "",
    val barcode: String = "",
    val internalCode: String = "",
    val priceText: String = "",
    val photoFile: File? = null,
    val message: String? = null,
    val done: Boolean = false,
    val saving: Boolean = false,
)

class CatalogItemViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val id: String? = handle[Routes.ARG_ID]
    private val _state = MutableStateFlow(CatalogItemState(isNew = id == null))
    val state: StateFlow<CatalogItemState> = _state.asStateFlow()
    val shelves: StateFlow<List<String>> = c.catalog.observeShelves().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            if (id == null) {
                _state.update { it.copy(loading = false, shelf = c.settings.current().lastShelf) }
            } else {
                val item = c.catalog.get(id)
                _state.update {
                    if (item == null) it.copy(loading = false, message = "Fiche introuvable.")
                    else it.copy(
                        loading = false, item = item, name = item.name, shelf = item.shelf.orEmpty(), dateType = item.defaultDateType,
                        ocrText = item.ocrText, barcode = item.barcode.orEmpty(), internalCode = item.internalCode.orEmpty(),
                        priceText = com.periscang20.app.ui.common.Prices.edit(item.priceCents), photoFile = item.photoPath?.let { p -> c.photoStore.file(p).takeIf { f -> f.isFile } },
                    )
                }
            }
        }
    }

    fun setName(v: String) = _state.update { it.copy(name = v) }
    fun setShelf(v: String) = _state.update { it.copy(shelf = v.take(40)) }
    fun setDateType(v: DateType) = _state.update { it.copy(dateType = v) }
    fun setOcr(v: String) = _state.update { it.copy(ocrText = v) }
    fun setBarcode(v: String) = _state.update { it.copy(barcode = v.filter { c -> c.isLetterOrDigit() }.take(32)) }
    fun setInternalCode(v: String) = _state.update { it.copy(internalCode = v.trim().take(20)) }
    fun setPrice(v: String) = _state.update { it.copy(priceText = v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9)) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun save() {
        val s = _state.value
        if (s.name.isBlank()) { _state.update { it.copy(message = "Le nom du produit est obligatoire.") }; return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val item = s.item
                if (item == null) {
                    if (c.catalog.similarTo(s.name, s.ocrText).isNotEmpty() && !s.message.orEmpty().startsWith(DUP_PREFIX)) {
                        _state.update { it.copy(saving = false, message = "$DUP_PREFIX un produit très proche existe déjà. Touchez à nouveau « Enregistrer » pour confirmer.") }
                        return@launch
                    }
                    c.catalog.add(
                        s.name, s.ocrText, s.shelf, s.dateType, null,
                        barcode = s.barcode, internalCode = s.internalCode,
                        priceCents = com.periscang20.app.ui.common.Prices.parse(s.priceText),
                    )
                } else {
                    c.catalog.update(
                        item.copy(
                            name = s.name, shelf = s.shelf, defaultDateType = s.dateType, ocrText = s.ocrText,
                            barcode = s.barcode.ifBlank { null }, internalCode = s.internalCode.ifBlank { null },
                            priceCents = com.periscang20.app.ui.common.Prices.parse(s.priceText),
                        ),
                    )
                }
                if (s.shelf.isNotBlank()) c.settings.setLastShelf(s.shelf)
                _state.update { it.copy(saving = false, done = true) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, message = e.message ?: "Enregistrement impossible.") }
            }
        }
    }

    fun delete() {
        val item = _state.value.item ?: return
        viewModelScope.launch {
            c.catalog.delete(item)
            _state.update { it.copy(done = true) }
        }
    }

    companion object {
        private const val DUP_PREFIX = "Attention :"
    }
}
