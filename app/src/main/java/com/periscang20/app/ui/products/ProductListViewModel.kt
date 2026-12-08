package com.periscang20.app.ui.products

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.domain.ExpiryStatusCalculator
import com.periscang20.app.domain.ProductOrdering
import com.periscang20.app.domain.model.ExpiryStatus
import com.periscang20.app.domain.model.Handling
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.domain.model.Product
import com.periscang20.app.ocr.LabelAnalyzer
import com.periscang20.app.ui.navigation.Routes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ProductFilters(
    val query: String = "",
    val date: LocalDate? = null,
    val statuses: Set<ExpiryStatus> = emptySet(),
    val handling: Handling? = null,
) {
    val active: Boolean get() = query.isNotBlank() || date != null || statuses.isNotEmpty() || handling != null
}

data class ProductItem(val product: Product, val status: ExpiryStatus)

data class ProductListState(
    val loading: Boolean = true,
    val inventory: Inventory? = null,
    val totalCount: Int = 0,
    val groups: List<Pair<LocalDate, List<ProductItem>>> = emptyList(),
    val availableDates: List<LocalDate> = emptyList(),
    val filters: ProductFilters = ProductFilters(),
    val nearDays: Int = 2,
) {
    val shownCount: Int get() = groups.sumOf { it.second.size }
}

class ProductListViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    val inventoryId: String = checkNotNull(handle[Routes.ARG_INVENTORY])
    private val filters = MutableStateFlow(ProductFilters())

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    val state: StateFlow<ProductListState> = combine(
        c.inventories.observe(inventoryId),
        c.products.observeSorted(inventoryId),
        filters,
        c.today,
        c.settings.settings,
    ) { inv, products, f, today, settings ->
        val q = LabelAnalyzer.normalize(f.query.trim())
        val items = ProductOrdering.sort(products)
            .map { ProductItem(it, ExpiryStatusCalculator.status(it, today, settings.nearDays)) }
            .filter { item ->
                (q.isEmpty() || LabelAnalyzer.normalize(item.product.name).contains(q) ||
                    item.product.barcode?.contains(q) == true || item.product.internalCode?.lowercase()?.contains(q) == true ||
                    LabelAnalyzer.normalize(item.product.comment.orEmpty()).contains(q)) &&
                    (f.date == null || item.product.expiryDate == f.date) &&
                    (f.statuses.isEmpty() || item.status in f.statuses) &&
                    (f.handling == null || item.product.handling == f.handling)
            }
        ProductListState(
            loading = false,
            inventory = inv,
            totalCount = products.size,
            groups = items.groupBy { it.product.expiryDate }.toList(),
            availableDates = products.map { it.expiryDate }.distinct().sorted(),
            filters = f,
            nearDays = settings.nearDays,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProductListState())

    fun setQuery(q: String) = filters.update { it.copy(query = q) }
    fun setDate(d: LocalDate?) = filters.update { it.copy(date = d) }
    fun toggleStatus(s: ExpiryStatus) = filters.update {
        it.copy(statuses = if (s in it.statuses) it.statuses - s else it.statuses + s)
    }
    fun setHandling(h: Handling?) = filters.update { it.copy(handling = h) }
    fun clearFilters() = filters.update { ProductFilters() }

    /** Suppression avec possibilité d'annulation (la photo n'est effacée qu'après le délai). */
    fun delete(product: Product) = viewModelScope.launch {
        try {
            c.products.delete(product)
            _messages.emit(UiMessage.Deleted(product))
        } catch (e: Exception) {
            _messages.emit(UiMessage.Error(e.message ?: "Suppression impossible."))
        }
    }

    fun undoDelete(product: Product) = viewModelScope.launch {
        try {
            c.products.restore(product)
        } catch (e: Exception) {
            _messages.emit(UiMessage.Error(e.message ?: "Annulation impossible."))
        }
    }

    fun finalizeDelete(product: Product) = viewModelScope.launch { c.products.purgePhoto(product) }
}

sealed interface UiMessage {
    data class Deleted(val product: Product) : UiMessage
    data class Error(val text: String) : UiMessage
}
