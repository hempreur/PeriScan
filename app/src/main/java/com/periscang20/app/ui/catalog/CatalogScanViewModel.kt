package com.periscang20.app.ui.catalog

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.domain.model.CatalogItem
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.ocr.CatalogMatch
import com.periscang20.app.ocr.ShelfLabelAnalyzer
import com.periscang20.app.ui.common.Prices
import kotlinx.coroutines.flow.map
import com.periscang20.app.ui.scan.ScanPhase
import com.periscang20.app.ui.scan.ScanViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

data class CatalogDraft(
    val name: String = "",
    val ocrText: String = "",
    val shelf: String = "",
    val dateType: DateType = DateType.DLC,
    val photoPath: String? = null,
    val nameDetected: Boolean = false,
    val barcode: String = "",
    val internalCode: String = "",
    val priceText: String = "",
    val unitPrice: String? = null,
)

data class CatalogScanState(
    val phase: ScanPhase = ScanPhase.CAMERA,
    val draft: CatalogDraft = CatalogDraft(),
    /** Fiches existantes très proches (doublon probable). */
    val duplicates: List<CatalogMatch> = emptyList(),
    /** Lignes de l'étiquette pouvant être le nom (choix en un geste). */
    val nameCandidates: List<String> = emptyList(),
    val sessionCount: Int = 0,
    val saving: Boolean = false,
    val errorText: String? = null,
    /** Proposition des bases de référence pour le code-barres [referenceCode] (affichée tant qu'il est en cours). */
    val referenceCode: String? = null,
    val referenceInfo: String? = null,
    val referenceName: String? = null,
    val liveCode: String? = null,
    /** Afficher la caméra même en mode scanner intégré. */
    val useCamera: Boolean = false,
    /** La prochaine photo complète la fiche en cours (nom, prix). */
    val mergeIntoDraft: Boolean = false,
    /** Une photo de l'étiquette a été prise pour cette fiche. */
    val photographed: Boolean = false,
)

/**
 * Constitution de la base produits : chaque étiquette scannée devient une fiche de
 * référence (nom, rayon, texte OCR, photo). Le rayon saisi est conservé pour enchaîner
 * toutes les étiquettes d'un même rayon. Les doublons probables sont signalés.
 */
class CatalogScanViewModel(private val c: AppContainer, private val handle: SavedStateHandle) : ViewModel() {
    /** Rayons de la base produits : jamais pris pour un nom de produit. */
    @Volatile private var knownShelves: List<String> = emptyList()
    private val analyzer = ShelfLabelAnalyzer { knownShelves }
    private val _state = MutableStateFlow(restore())
    val state: StateFlow<CatalogScanState> = _state.asStateFlow()

    val catalogCount: StateFlow<Int> = c.catalog.observeCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val shelves: StateFlow<List<String>> = c.catalog.observeShelves().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Rayon en cours (repris d'une étiquette à l'autre). */
    private var currentShelf: String = handle.get<String>(KEY_CURRENT_SHELF).orEmpty()

    init {
        viewModelScope.launch { c.catalog.observeShelves().collect { knownShelves = it } }
        if (!handle.contains(KEY_CURRENT_SHELF)) {
            viewModelScope.launch { currentShelf = c.settings.current().lastShelf; handle[KEY_CURRENT_SHELF] = currentShelf }
        }
    }

    fun onCaptured(bitmap: Bitmap) {
        if (_state.value.phase != ScanPhase.CAMERA) return
        _state.update { it.copy(phase = ScanPhase.PROCESSING) }
        viewModelScope.launch {
            var warning: String? = null
            var heights: List<Int>? = null
            val text = try {
                withContext(Dispatchers.Default) { c.textRecognizer.recognizeDetailed(bitmap) }.also { heights = it.lineHeights }.text
            } catch (e: Exception) {
                warning = "La reconnaissance du texte a échoué : saisissez le nom du produit."
                ""
            }
            val codes = try { c.barcodeEngine.scan(bitmap) } catch (e: Exception) { emptyList() }
            val label = withContext(Dispatchers.Default) { analyzer.analyze(text, heights, codes) }
            val photo = if (c.settings.current().savePhotos) {
                try {
                    c.photoStore.save(ScanViewModel.CATALOG_PHOTO_FOLDER, bitmap)
                } catch (e: IOException) {
                    warning = "Photo non enregistrée : ${e.message}"; null
                }
            } else null
            if (!label.hasText && label.barcode == null && warning == null) warning = "Étiquette non lue. Recommencez ou saisissez les informations."
            val name = label.name.orEmpty()
            val draft = CatalogDraft(
                name = name,
                ocrText = label.ocrText,
                shelf = currentShelf,
                dateType = DateType.DLC,
                photoPath = photo,
                nameDetected = name.isNotEmpty(),
                barcode = label.barcode.orEmpty(),
                internalCode = label.internalCode.orEmpty(),
                priceText = Prices.edit(label.priceCents),
                unitPrice = label.unitPrice,
            )
            val merge = _state.value.mergeIntoDraft
            val old = _state.value.draft
            val finalDraft = if (merge) {
                if (old.photoPath != null && draft.photoPath != null) c.photoStore.delete(old.photoPath)
                old.copy(
                    name = old.name.ifBlank { draft.name },
                    ocrText = draft.ocrText.ifBlank { old.ocrText },
                    photoPath = draft.photoPath ?: old.photoPath,
                    nameDetected = old.nameDetected || draft.nameDetected,
                    barcode = old.barcode.ifBlank { draft.barcode },
                    internalCode = old.internalCode.ifBlank { draft.internalCode },
                    priceText = old.priceText.ifBlank { draft.priceText },
                    unitPrice = old.unitPrice ?: draft.unitPrice,
                )
            } else draft
            val dups = duplicatesFor(finalDraft)
            _state.update {
                it.copy(
                    phase = ScanPhase.VALIDATION, draft = finalDraft, duplicates = dups, errorText = warning,
                    nameCandidates = label.nameCandidates, useCamera = false, mergeIntoDraft = false, photographed = true,
                )
            }
            persist()
            if (dups.none { d -> d.score >= 1.0 } && finalDraft.barcode.isNotBlank()) suggestFromReference(finalDraft.barcode)
        }
    }

    /** Scanner intégré (gâchette) utilisé plutôt que la caméra. */
    val hardwareMode: StateFlow<Boolean> = c.settings.settings.map { s ->
        when (s.scannerMode) {
            com.periscang20.app.scanner.ScannerMode.CAMERA -> false
            com.periscang20.app.scanner.ScannerMode.HARDWARE -> true
            com.periscang20.app.scanner.ScannerMode.AUTO -> c.scanner.isHoneywellAvailable
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * Code lu à la gâchette : fiche existante → proposition de mise à jour ; nouveau code →
     * fiche à compléter (photo de l'étiquette pour le nom et le prix, ou saisie).
     */
    fun onHardwareBarcode(code: String) {
        val s = _state.value
        if (s.phase == ScanPhase.PROCESSING || s.saving) return
        if (s.phase == ScanPhase.VALIDATION) {
            if (s.draft.barcode.isBlank()) {
                updateDraft { it.copy(barcode = code) }
                checkDuplicates()
                suggestFromReference(code)
            } else if (s.draft.barcode != code) {
                _messages.tryEmit("Ajoutez ou annulez la fiche en cours avant de scanner l'étiquette suivante.")
            }
            return
        }
        viewModelScope.launch {
            val draft = CatalogDraft(barcode = code, shelf = currentShelf)
            val dups = duplicatesFor(draft)
            _state.update {
                it.copy(
                    phase = ScanPhase.VALIDATION, draft = draft, duplicates = dups, nameCandidates = emptyList(), photographed = false,
                    errorText = if (dups.isEmpty()) "Nouveau code : photographiez l'étiquette pour lire le nom et le prix, ou saisissez-les." else null,
                    useCamera = false, mergeIntoDraft = false,
                )
            }
            persist()
            if (dups.isEmpty()) suggestFromReference(code)
        }
    }

    /** Nouveau code : nom proposé par les bases de référence (puis en ligne si autorisé). */
    private fun suggestFromReference(code: String) = viewModelScope.launch {
        val online = c.settings.current().onlineLookup
        if (online) _state.update { it.copy(referenceCode = code, referenceInfo = "Recherche du produit…", referenceName = null) }
        val ref = c.reference.suggest(code, online)
        val notFound = if (ref == null) c.reference.notFoundMessage(code, online) else null
        _state.update { s ->
            if (s.draft.barcode != code) return@update s
            if (ref == null) return@update s.copy(referenceCode = code, referenceInfo = notFound, referenceName = null)
            val filled = s.draft.name.isBlank()
            val brand = ref.brand?.let { " · marque $it" } ?: ""
            s.copy(
                draft = if (filled) s.draft.copy(name = ref.displayName) else s.draft,
                referenceCode = code,
                referenceInfo = if (filled) "Nom proposé par ${ref.source.label}$brand. Vérifiez-le." else "Trouvé dans ${ref.source.label}$brand.",
                referenceName = if (filled || s.draft.name.equals(ref.displayName, ignoreCase = true)) null else ref.displayName,
                errorText = if (filled) null else s.errorText,
            )
        }
        persist()
    }

    fun useReferenceName() {
        val n = _state.value.referenceName ?: return
        _state.update { it.copy(draft = it.draft.copy(name = n), referenceName = null) }
        persist()
        checkDuplicates()
    }

    fun photographLabelForDraft() {
        _state.update { it.copy(phase = ScanPhase.CAMERA, useCamera = true, mergeIntoDraft = true, errorText = null) }
        persist()
    }

    fun setUseCamera(on: Boolean) {
        _state.update { it.copy(useCamera = on, mergeIntoDraft = if (on) it.mergeIntoDraft else false) }
    }

    fun cancelPhotoForDraft() {
        _state.update { it.copy(phase = ScanPhase.VALIDATION, useCamera = false, mergeIntoDraft = false) }
        persist()
    }

    /** Doublons : même code-barres ou même code interne (certain), sinon nom très proche. */
    private suspend fun duplicatesFor(d: CatalogDraft): List<CatalogMatch> {
        val exact = listOfNotNull(c.catalog.findByBarcode(d.barcode), c.catalog.findByInternalCode(d.internalCode))
            .distinctBy { it.id }.map { CatalogMatch(it, 1.0) }
        if (exact.isNotEmpty()) return exact
        return if (d.name.isNotBlank() || d.ocrText.isNotBlank()) c.catalog.similarTo(d.name, d.ocrText) else emptyList()
    }

    /** Détection automatique : capture quand le même code-barres est vu deux fois de suite. */
    private var autoArmed = true
    private var lastAutoCode: String? = null
    private val _autoCapture = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val autoCapture: SharedFlow<Unit> = _autoCapture.asSharedFlow()
    val autoDetect: StateFlow<Boolean> = c.settings.settings.map { it.autoDetect }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setAutoDetect(on: Boolean) = viewModelScope.launch { c.settings.setAutoDetect(on) }

    fun onLiveBarcode(code: String?) {
        _state.update { it.copy(liveCode = code) }
        if (_state.value.phase != ScanPhase.CAMERA || !autoDetect.value) return
        if (code == null) { autoArmed = true; lastAutoCode = null; return }
        if (!autoArmed) return
        if (code == lastAutoCode) { autoArmed = false; lastAutoCode = null; _autoCapture.tryEmit(Unit) } else lastAutoCode = code
    }

    fun onCaptureFailed(message: String) {
        _state.update { it.copy(phase = ScanPhase.CAMERA) }
        _messages.tryEmit(message)
    }

    fun manualEntry() {
        _state.update { it.copy(phase = ScanPhase.VALIDATION, draft = CatalogDraft(shelf = currentShelf), duplicates = emptyList(), errorText = null) }
        persist()
    }

    fun setName(v: String) = updateDraft { it.copy(name = v) }
    fun setOcr(v: String) = updateDraft { it.copy(ocrText = v) }
    fun setShelf(v: String) = updateDraft { it.copy(shelf = v.take(40)) }
    fun setDateType(t: DateType) = updateDraft { it.copy(dateType = t) }
    fun setBarcode(v: String) = updateDraft { it.copy(barcode = v.filter { ch -> ch.isLetterOrDigit() }.take(32)) }
    fun setInternalCode(v: String) = updateDraft { it.copy(internalCode = v.trim().take(20)) }
    fun setPrice(v: String) = updateDraft { it.copy(priceText = v.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(9)) }

    /** Recherche les doublons après une correction du nom. */
    fun checkDuplicates() = viewModelScope.launch {
        val d = _state.value.draft
        if (d.name.isBlank()) return@launch
        val dups = duplicatesFor(d)
        _state.update { it.copy(duplicates = dups) }
    }

    fun cancel() {
        _state.value.draft.photoPath?.let { c.photoStore.delete(it) }
        _state.update {
            it.copy(phase = ScanPhase.CAMERA, draft = CatalogDraft(), duplicates = emptyList(), errorText = null, useCamera = false, mergeIntoDraft = false)
        }
        persist()
    }

    /** Ajoute la fiche à la base (même si un doublon probable existe, après confirmation de l'UI). */
    fun save() {
        val d = _state.value.draft
        if (_state.value.saving) return
        if (d.name.isBlank()) { _state.update { it.copy(errorText = "Indiquez le nom du produit.") }; return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val item = c.catalog.add(
                    d.name, d.ocrText, d.shelf, d.dateType, d.photoPath,
                    barcode = d.barcode, internalCode = d.internalCode, priceCents = Prices.parse(d.priceText), unitPrice = d.unitPrice,
                )
                rememberShelf(d.shelf)
                finish("« ${item.name} » ajouté à la base" + (item.shelf?.let { " (rayon $it)" } ?: "") + ".")
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, errorText = "Enregistrement impossible : ${e.message}") }
            }
        }
    }

    /** Met à jour une fiche existante avec cette étiquette (nouveau texte OCR et photo). */
    fun updateExisting(item: CatalogItem) {
        val d = _state.value.draft
        if (_state.value.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val oldPhoto = item.photoPath
                c.catalog.update(
                    item.copy(
                        ocrText = d.ocrText.ifBlank { item.ocrText },
                        shelf = d.shelf.ifBlank { item.shelf.orEmpty() },
                        photoPath = d.photoPath ?: item.photoPath,
                        barcode = d.barcode.ifBlank { item.barcode.orEmpty() }.ifBlank { null },
                        internalCode = d.internalCode.ifBlank { item.internalCode.orEmpty() }.ifBlank { null },
                        priceCents = Prices.parse(d.priceText) ?: item.priceCents,
                        unitPrice = d.unitPrice ?: item.unitPrice,
                    ),
                )
                if (d.photoPath != null && oldPhoto != null && oldPhoto != d.photoPath) c.photoStore.delete(oldPhoto)
                rememberShelf(d.shelf)
                finish("Fiche « ${item.name} » mise à jour.", counted = false)
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, errorText = "Mise à jour impossible : ${e.message}") }
            }
        }
    }

    /** Étiquette déjà présente : on l'ignore (photo supprimée) et on passe à la suivante. */
    fun skipDuplicate() {
        cancel()
        _messages.tryEmit("Étiquette ignorée : déjà dans la base.")
    }

    private suspend fun rememberShelf(shelf: String) {
        currentShelf = shelf.trim()
        handle[KEY_CURRENT_SHELF] = currentShelf
        c.settings.setLastShelf(currentShelf)
    }

    private fun finish(message: String, counted: Boolean = true) {
        val count = _state.value.sessionCount + if (counted) 1 else 0
        handle[KEY_COUNT] = count
        _state.update { CatalogScanState(sessionCount = count) }
        autoArmed = false
        persist()
        _messages.tryEmit(message)
    }

    private fun updateDraft(change: (CatalogDraft) -> CatalogDraft) {
        _state.update { it.copy(draft = change(it.draft), errorText = null) }
        persist()
    }

    private fun persist() {
        val s = _state.value
        handle[KEY_PHASE] = if (s.phase == ScanPhase.PROCESSING) ScanPhase.CAMERA.name else s.phase.name
        handle[KEY_NAME] = s.draft.name
        handle[KEY_OCR] = s.draft.ocrText
        handle[KEY_SHELF] = s.draft.shelf
        handle[KEY_TYPE] = s.draft.dateType.name
        handle[KEY_PHOTO] = s.draft.photoPath
        handle[KEY_BARCODE] = s.draft.barcode
        handle[KEY_CODE] = s.draft.internalCode
        handle[KEY_PRICE] = s.draft.priceText
    }

    private fun restore(): CatalogScanState {
        val phase = handle.get<String>(KEY_PHASE)?.let { runCatching { ScanPhase.valueOf(it) }.getOrNull() } ?: ScanPhase.CAMERA
        return CatalogScanState(
            phase = phase,
            draft = CatalogDraft(
                name = handle.get<String>(KEY_NAME).orEmpty(),
                ocrText = handle.get<String>(KEY_OCR).orEmpty(),
                shelf = handle.get<String>(KEY_SHELF).orEmpty(),
                dateType = handle.get<String>(KEY_TYPE)?.let { runCatching { DateType.valueOf(it) }.getOrNull() } ?: DateType.DLC,
                photoPath = handle.get<String>(KEY_PHOTO),
                barcode = handle.get<String>(KEY_BARCODE).orEmpty(),
                internalCode = handle.get<String>(KEY_CODE).orEmpty(),
                priceText = handle.get<String>(KEY_PRICE).orEmpty(),
            ),
            sessionCount = handle.get<Int>(KEY_COUNT) ?: 0,
        )
    }

    companion object {
        private const val KEY_PHASE = "cat_phase"
        private const val KEY_NAME = "cat_name"
        private const val KEY_OCR = "cat_ocr"
        private const val KEY_SHELF = "cat_shelf"
        private const val KEY_TYPE = "cat_type"
        private const val KEY_PHOTO = "cat_photo"
        private const val KEY_COUNT = "cat_count"
        private const val KEY_CURRENT_SHELF = "cat_current_shelf"
        private const val KEY_BARCODE = "cat_barcode"
        private const val KEY_CODE = "cat_code"
        private const val KEY_PRICE = "cat_price"
    }
}
