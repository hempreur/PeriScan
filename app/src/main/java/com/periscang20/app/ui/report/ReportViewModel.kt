package com.periscang20.app.ui.report

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.pdf.PdfActions
import com.periscang20.app.pdf.PdfReportGenerator
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ReportState(
    val generating: Boolean = false,
    val inventory: Inventory? = null,
    val productCount: Int = 0,
    val file: File? = null,
    val pageCount: Int = 0,
    val previews: List<Bitmap> = emptyList(),
    val message: String? = null,
)

class ReportViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val inventoryId: String = checkNotNull(handle[Routes.ARG_INVENTORY])
    private val _state = MutableStateFlow(ReportState())
    val state: StateFlow<ReportState> = _state.asStateFlow()

    init { generate() }

    /** Génère le PDF à partir des données actuelles de la base, puis prépare l'aperçu. */
    fun generate() {
        if (_state.value.generating) return
        _state.update { it.copy(generating = true, message = null) }
        viewModelScope.launch {
            try {
                val inv = c.inventories.get(inventoryId) ?: error("Inventaire introuvable.")
                val products = c.products.getSorted(inventoryId)
                val settings = c.settings.current()
                c.refreshToday()
                val result = c.pdfGenerator.generate(
                    PdfReportGenerator.Input(inv, products, c.today.value, settings.nearDays, settings.serviceName),
                )
                val previews = withContext(Dispatchers.IO) { PdfActions.renderPages(result.file, 900, MAX_PREVIEW_PAGES) }
                _state.update {
                    it.copy(
                        generating = false, inventory = inv, productCount = products.size, file = result.file,
                        pageCount = result.pageCount, previews = previews,
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(generating = false, message = e.message ?: "Erreur lors de la création du PDF.") }
            }
        }
    }

    fun suggestedName(): String = _state.value.file?.name ?: "PeriScanG20_rapport_${Formats.fileStamp()}.pdf"

    /** Copie le PDF vers un emplacement choisi par l'utilisateur (Téléchargements, Drive…). */
    fun saveTo(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        val file = _state.value.file ?: return@launch
        try {
            withContext(Dispatchers.IO) {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: error("Emplacement inaccessible.")
            }
            _state.update { it.copy(message = "PDF enregistré.") }
        } catch (e: Exception) {
            _state.update { it.copy(message = "Enregistrement impossible : ${e.message}") }
        }
    }

    /** Export CSV des produits (tri officiel). */
    fun exportCsv(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        try {
            val inv = c.inventories.get(inventoryId) ?: error("Inventaire introuvable.")
            val products = c.products.getSorted(inventoryId)
            val settings = c.settings.current()
            withContext(Dispatchers.IO) {
                resolver.openOutputStream(uri)?.use { out ->
                    c.csvExporter.write(out, inv, products, c.today.value, settings.nearDays)
                } ?: error("Emplacement inaccessible.")
            }
            _state.update { it.copy(message = "Export CSV terminé (${products.size} produits).") }
        } catch (e: Exception) {
            _state.update { it.copy(message = "Export CSV impossible : ${e.message}") }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun csvName(): String = "PeriScanG20_${Formats.safeFileName(_state.value.inventory?.name ?: "inventaire")}_${Formats.fileStamp()}.csv"

    companion object {
        const val MAX_PREVIEW_PAGES = 12
    }

    override fun onCleared() {
        _state.value.previews.forEach { it.recycle() }
    }
}
