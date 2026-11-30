package com.periscang20.app.ui.inventory

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.ui.navigation.Routes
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
import java.time.LocalDate
import java.time.temporal.IsoFields

data class InventoryRow(val inventory: Inventory, val productCount: Int, val isActive: Boolean)

data class InventoryListState(
    val loading: Boolean = true,
    val current: List<InventoryRow> = emptyList(),
    val archived: List<InventoryRow> = emptyList(),
)

class InventoryListViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<InventoryListState> = combine(
        c.inventories.observeAll(), c.products.observeCounts(), c.settings.settings,
    ) { all, counts, settings ->
        val rows = all.map { InventoryRow(it, counts[it.id] ?: 0, it.id == settings.activeInventoryId) }
        InventoryListState(false, rows.filter { !it.inventory.archived }, rows.filter { it.inventory.archived })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryListState())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private fun run(success: String?, block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block(); if (success != null) _messages.emit(success)
        } catch (e: Exception) {
            _messages.emit(e.message ?: "Une erreur est survenue.")
        }
    }

    fun setActive(id: String) = run("Inventaire activé.") { c.settings.setActiveInventory(id) }
    fun complete(id: String) = run("Inventaire terminé : il est maintenant en lecture seule.") { c.inventories.complete(id) }
    fun reopen(id: String) = run("Inventaire rouvert.") { c.inventories.reopen(id) }
    fun archive(id: String, archived: Boolean) = run(if (archived) "Inventaire archivé." else "Inventaire désarchivé.") {
        c.inventories.setArchived(id, archived)
    }
    fun delete(id: String) = run("Inventaire supprimé.") {
        c.inventories.delete(id)
        if (c.settings.current().activeInventoryId == id) c.settings.setActiveInventory(null)
    }
}

data class InventoryEditState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val name: String = "",
    val start: LocalDate = LocalDate.now(),
    val end: LocalDate = LocalDate.now().plusDays(6),
    val saving: Boolean = false,
    val error: String? = null,
    val done: Boolean = false,
    val locked: Boolean = false,
)

class InventoryEditViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val id: String? = handle[Routes.ARG_ID]
    private val _state = MutableStateFlow(InventoryEditState(isNew = id == null))
    val state: StateFlow<InventoryEditState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            if (id == null) {
                val today = LocalDate.now()
                val week = today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
                _state.update {
                    it.copy(loading = false, name = "CONTRÔLE SEMAINE $week", start = today, end = today.plusDays(6))
                }
            } else {
                val inv = c.inventories.get(id)
                if (inv == null) _state.update { it.copy(loading = false, error = "Inventaire introuvable.") }
                else _state.update {
                    it.copy(loading = false, name = inv.name, start = inv.periodStart, end = inv.periodEnd, locked = inv.isCompleted)
                }
            }
        }
    }

    fun setName(v: String) = _state.update { it.copy(name = v.take(80), error = null) }

    /** Changer la date de début décale la fin pour conserver la durée (7 jours par défaut). */
    fun setStart(d: LocalDate) = _state.update {
        val length = java.time.temporal.ChronoUnit.DAYS.between(it.start, it.end).coerceAtLeast(0)
        it.copy(start = d, end = d.plusDays(length), error = null)
    }

    fun setStartKeepEnd(d: LocalDate) = _state.update { it.copy(start = d, end = if (it.end.isBefore(d)) d else it.end, error = null) }

    fun setEnd(d: LocalDate) = _state.update { it.copy(end = d, error = null) }

    fun setDuration(days: Long) = _state.update { it.copy(end = it.start.plusDays(days - 1), error = null) }

    fun save() {
        val s = _state.value
        if (s.name.isBlank()) { _state.update { it.copy(error = "Indiquez un nom d'inventaire.") }; return }
        if (s.end.isBefore(s.start)) { _state.update { it.copy(error = "La date de fin doit être après la date de début.") }; return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                if (id == null) {
                    val inv = c.inventories.create(s.name, s.start, s.end)
                    c.settings.setActiveInventory(inv.id)
                } else {
                    c.inventories.rename(id, s.name)
                    c.inventories.updatePeriod(id, s.start, s.end)
                }
                _state.update { it.copy(saving = false, done = true) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.message ?: "Enregistrement impossible.") }
            }
        }
    }
}
