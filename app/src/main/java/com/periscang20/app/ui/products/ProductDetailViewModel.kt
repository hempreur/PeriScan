package com.periscang20.app.ui.products

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.Handling
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.domain.model.Product
import com.periscang20.app.ui.navigation.Routes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

data class ProductDetailState(
    val loading: Boolean = true,
    val product: Product? = null,
    val inventory: Inventory? = null,
    val name: String = "",
    val ocrText: String = "",
    val expiry: LocalDate? = null,
    val dateType: DateType = DateType.DLC,
    val comment: String = "",
    val handling: Handling = Handling.TO_CHECK,
    val shelf: String = "",
    val photoFile: File? = null,
    val saving: Boolean = false,
    val message: String? = null,
    val deleted: Boolean = false,
) {
    val readOnly: Boolean get() = inventory?.isCompleted == true
    val dirty: Boolean
        get() = product != null && (name != product.name || ocrText != product.ocrText || expiry != product.expiryDate ||
            dateType != product.dateType || comment != product.comment.orEmpty() || handling != product.handling ||
            shelf != product.shelf.orEmpty())
}

class ProductDetailViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val productId: String = checkNotNull(handle[Routes.ARG_PRODUCT])
    private val _state = MutableStateFlow(ProductDetailState())
    val state: StateFlow<ProductDetailState> = _state.asStateFlow()

    init { load() }

    private fun load() = viewModelScope.launch {
        val p = c.products.get(productId)
        if (p == null) { _state.update { it.copy(loading = false) }; return@launch }
        val inv = c.inventories.get(p.inventoryId)
        _state.update {
            it.copy(
                loading = false, product = p, inventory = inv, name = p.name, ocrText = p.ocrText,
                expiry = p.expiryDate, dateType = p.dateType, comment = p.comment.orEmpty(), handling = p.handling, shelf = p.shelf.orEmpty(),
                photoFile = p.photoPath?.let { path -> c.photoStore.file(path).takeIf { f -> f.isFile } },
            )
        }
    }

    fun setName(v: String) = _state.update { it.copy(name = v) }
    fun setOcr(v: String) = _state.update { it.copy(ocrText = v) }
    fun setExpiry(v: LocalDate) = _state.update { it.copy(expiry = v) }
    fun setDateType(v: DateType) = _state.update { it.copy(dateType = v) }
    fun setComment(v: String) = _state.update { it.copy(comment = v) }
    fun setHandling(v: Handling) = _state.update { it.copy(handling = v) }
    fun setShelf(v: String) = _state.update { it.copy(shelf = v.take(40)) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun save() {
        val s = _state.value
        val p = s.product ?: return
        val expiry = s.expiry ?: return
        if (s.name.isBlank()) { _state.update { it.copy(message = "Le nom du produit est obligatoire.") }; return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val updated = p.copy(
                    name = s.name.trim(), ocrText = s.ocrText, expiryDate = expiry, dateType = s.dateType,
                    comment = s.comment.trim().ifEmpty { null }, handling = s.handling,
                    shelf = s.shelf.trim().ifEmpty { null },
                )
                c.products.update(updated)
                _state.update { it.copy(saving = false, product = updated, message = "Modifications enregistrées. Le produit a été reclassé.") }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, message = e.message ?: "Enregistrement impossible.") }
            }
        }
    }

    fun delete() {
        val p = _state.value.product ?: return
        viewModelScope.launch {
            try {
                c.products.delete(p)
                c.products.purgePhoto(p)
                _state.update { it.copy(deleted = true) }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "Suppression impossible.") }
            }
        }
    }
}
