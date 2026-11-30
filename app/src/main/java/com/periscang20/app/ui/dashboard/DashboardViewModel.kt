package com.periscang20.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.domain.InventoryStats
import com.periscang20.app.domain.model.Inventory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardState(
    val loading: Boolean = true,
    val serviceName: String = "",
    val inventory: Inventory? = null,
    val stats: InventoryStats = InventoryStats.EMPTY,
    val hasAnyInventory: Boolean = false,
    val nearDays: Int = 2,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(private val c: AppContainer) : ViewModel() {

    /** Inventaire actif : celui choisi par l'utilisateur, sinon le plus récent en cours. */
    private val activeInventory = combine(c.settings.settings, c.inventories.observeAll()) { s, all ->
        val chosen = all.firstOrNull { it.id == s.activeInventoryId && !it.archived }
        Triple(s, chosen ?: all.firstOrNull { !it.archived && !it.isCompleted } ?: all.firstOrNull { !it.archived }, all.isNotEmpty())
    }

    val state: StateFlow<DashboardState> = activeInventory.flatMapLatest { (settings, inv, any) ->
        if (inv == null) {
            flowOf(DashboardState(loading = false, serviceName = settings.serviceName, hasAnyInventory = any, nearDays = settings.nearDays))
        } else {
            combine(c.products.observeSorted(inv.id), c.today) { products, today ->
                DashboardState(
                    loading = false,
                    serviceName = settings.serviceName,
                    inventory = inv,
                    stats = InventoryStats.compute(products, today, settings.nearDays),
                    hasAnyInventory = true,
                    nearDays = settings.nearDays,
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    val activeId: StateFlow<String?> = state.map { it.inventory?.id }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Nombre de fiches dans la base produits. */
    val catalogCount: StateFlow<Int> = c.catalog.observeCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), -1)

    fun makeActive(id: String) = viewModelScope.launch { c.settings.setActiveInventory(id) }
}
