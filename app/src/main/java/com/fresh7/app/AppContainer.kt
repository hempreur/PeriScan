package com.fresh7.app

import android.content.Context
import com.fresh7.app.backup.BackupManager
import com.fresh7.app.backup.CsvExporter
import com.fresh7.app.data.db.Fresh7Database
import com.fresh7.app.data.files.PhotoStore
import com.fresh7.app.data.repository.InventoryRepository
import com.fresh7.app.data.repository.ProductRepository
import com.fresh7.app.data.settings.SettingsRepository
import com.fresh7.app.ocr.TextRecognizerEngine
import com.fresh7.app.pdf.PdfReportGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/** Injection de dépendances manuelle : une seule instance de chaque service pour l'application. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: Fresh7Database by lazy { Fresh7Database.create(appContext) }
    val photoStore: PhotoStore by lazy { PhotoStore(appContext.filesDir) }
    val settings: SettingsRepository by lazy { SettingsRepository(appContext) }
    val inventories: InventoryRepository by lazy { InventoryRepository(database, photoStore) }
    val products: ProductRepository by lazy { ProductRepository(database, photoStore) }
    val textRecognizer: TextRecognizerEngine by lazy { TextRecognizerEngine() }
    val pdfGenerator: PdfReportGenerator by lazy { PdfReportGenerator(appContext) }
    val backupManager: BackupManager by lazy { BackupManager(database, photoStore, appContext.cacheDir) }
    val csvExporter: CsvExporter by lazy { CsvExporter() }

    private val _today = MutableStateFlow(LocalDate.now())

    /**
     * Date réelle du téléphone. Actualisée à chaque retour au premier plan pour que
     * les états (dépassée, aujourd'hui, proche…) soient toujours recalculés.
     */
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    fun refreshToday() {
        _today.value = LocalDate.now()
    }
}
