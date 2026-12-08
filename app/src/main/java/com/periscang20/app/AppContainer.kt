package com.periscang20.app

import android.content.Context
import com.periscang20.app.backup.BackupManager
import com.periscang20.app.backup.CsvExporter
import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.files.PhotoStore
import com.periscang20.app.data.repository.CatalogRepository
import com.periscang20.app.data.repository.InventoryRepository
import com.periscang20.app.data.repository.ProductRepository
import com.periscang20.app.data.settings.SettingsRepository
import com.periscang20.app.ocr.TextRecognizerEngine
import com.periscang20.app.pdf.PdfReportGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/** Injection de dépendances manuelle : une seule instance de chaque service pour l'application. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: PeriScanDatabase by lazy { PeriScanDatabase.create(appContext) }
    val photoStore: PhotoStore by lazy { PhotoStore(appContext.filesDir) }
    val settings: SettingsRepository by lazy { SettingsRepository(appContext) }
    val inventories: InventoryRepository by lazy { InventoryRepository(database, photoStore) }
    val products: ProductRepository by lazy { ProductRepository(database, photoStore) }
    val catalog: CatalogRepository by lazy { CatalogRepository(database, photoStore) }
    val reference: com.periscang20.app.reference.ReferenceRepository by lazy { com.periscang20.app.reference.ReferenceRepository(database) }
    val textRecognizer: TextRecognizerEngine by lazy { TextRecognizerEngine() }
    val barcodeEngine: com.periscang20.app.ocr.BarcodeEngine by lazy { com.periscang20.app.ocr.BarcodeEngine() }
    val pdfGenerator: PdfReportGenerator by lazy { PdfReportGenerator(appContext) }
    val backupManager: BackupManager by lazy { BackupManager(database, photoStore, appContext.cacheDir) }
    val csvExporter: CsvExporter by lazy { CsvExporter() }
    val scanner: com.periscang20.app.scanner.HardwareScanner by lazy { com.periscang20.app.scanner.HardwareScanner(appContext) }
    val kiosk: com.periscang20.app.kiosk.KioskManager by lazy { com.periscang20.app.kiosk.KioskManager(appContext) }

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
