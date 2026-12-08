package com.periscang20.app.ui.scan

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periscang20.app.AppContainer
import com.periscang20.app.data.settings.AppSettings
import com.periscang20.app.domain.model.CatalogItem
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.ocr.CatalogMatch
import com.periscang20.app.ocr.CatalogMatcher
import com.periscang20.app.ocr.ShelfLabel
import com.periscang20.app.ocr.ShelfLabelAnalyzer
import com.periscang20.app.ui.common.Prices
import com.periscang20.app.scanner.ScannerMode
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.domain.model.NewProduct
import com.periscang20.app.domain.model.Product
import com.periscang20.app.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

enum class ScanPhase { CAMERA, PROCESSING, VALIDATION }

/**
 * Brouillon du produit en cours de validation. Il est sauvegardé dans le SavedStateHandle :
 * une rotation, une interruption ou une mort du processus ne fait pas perdre la saisie.
 */
data class ScanDraft(
    val name: String = "",
    val ocrText: String = "",
    val date: LocalDate? = null,
    val dateType: DateType = DateType.DLC,
    /** Indique que la date vient d'une action explicite de l'utilisateur ou d'une proposition OCR sûre. */
    val dateSource: String? = null,
    val photoPath: String? = null,
    val scannedAt: Instant = Instant.now(),
    val comment: String = "",
    /** Fiche de la base produits retenue (reconnue ou choisie), sinon null. */
    val catalogId: String? = null,
    val shelf: String = "",
    /** Ajouter ce produit inconnu à la base lors de l'enregistrement. */
    val addToCatalog: Boolean = false,
    val barcode: String = "",
    val internalCode: String = "",
    /** Prix saisi/lu (« 2,99 »). */
    val priceText: String = "",
    val unitPrice: String? = null,
)

data class ScanUiState(
    val inventory: Inventory? = null,
    val phase: ScanPhase = ScanPhase.CAMERA,
    val draft: ScanDraft = ScanDraft(),
    /** Lecture de l'étiquette de prix (nom, prix, code-barres, code interne). */
    val label: ShelfLabel? = null,
    val rapidMode: Boolean = true,
    val sessionCount: Int = 0,
    val nextScanOrder: Long = 1,
    val lastProduct: Product? = null,
    val saving: Boolean = false,
    val liveLines: Int = 0,
    /** Code-barres vu en direct par la caméra (détection automatique). */
    val liveCode: String? = null,
    /** Afficher la caméra même si le scanner intégré est utilisé (photo d'étiquette). */
    val useCamera: Boolean = false,
    /** La prochaine photo complète le produit en cours (nom, prix) au lieu d'en créer un. */
    val mergeIntoDraft: Boolean = false,
    val errorText: String? = null,
    /** Origine du nom proposé (Open Food Facts, fichier du magasin…) pour un code inconnu de la base. */
    val referenceInfo: String? = null,
    /** Nom de référence proposé quand un nom (lu ou saisi) existe déjà : à appliquer d'un geste. */
    val referenceName: String? = null,
    /** Fiches de la base produits proches du texte OCR (meilleure en premier). */
    val matches: List<CatalogMatch> = emptyList(),
)

sealed interface ScanEvent {
    data class Saved(val product: Product) : ScanEvent
    data object Close : ScanEvent
    data class Message(val text: String) : ScanEvent
    data object AutoCapture : ScanEvent
}

class ScanViewModel(private val c: AppContainer, private val handle: SavedStateHandle) : ViewModel() {
    val inventoryId: String = checkNotNull(handle[Routes.ARG_INVENTORY])
    /** Rayons de la base produits : jamais pris pour un nom de produit. */
    @Volatile private var knownShelves: List<String> = emptyList()
    private val analyzer = ShelfLabelAnalyzer { knownShelves }

    private val _state = MutableStateFlow(restore())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    val settings: StateFlow<AppSettings> = c.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _events = MutableSharedFlow<ScanEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ScanEvent> = _events.asSharedFlow()
    val autoCapture: Flow<Unit> = events.filter { it is ScanEvent.AutoCapture }.map { }

    /** Scanner intégré (gâchette) utilisé plutôt que la caméra pour lire les étiquettes. */
    val hardwareMode: StateFlow<Boolean> = c.settings.settings.map { s ->
        when (s.scannerMode) {
            ScannerMode.CAMERA -> false
            ScannerMode.HARDWARE -> true
            ScannerMode.AUTO -> c.scanner.isHoneywellAvailable
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Base produits complète (pour le sélecteur « Choisir dans la base »). */
    val catalogItems: StateFlow<List<CatalogItem>> = c.catalog.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var lastAutoCode: String? = null
    private var autoArmed = true

    init {
        viewModelScope.launch { c.catalog.observeShelves().collect { knownShelves = it } }
        viewModelScope.launch {
            c.inventories.observe(inventoryId).collect { inv ->
                _state.update { it.copy(inventory = inv, nextScanOrder = (inv?.lastScanOrder ?: 0) + 1) }
            }
        }
        viewModelScope.launch {
            c.products.observeLastScanned(inventoryId).collect { p -> _state.update { it.copy(lastProduct = p) } }
        }
        if (_state.value.phase == ScanPhase.VALIDATION && _state.value.draft.ocrText.isNotBlank()) {
            viewModelScope.launch {
                val m = c.catalog.match(_state.value.draft.ocrText)
                _state.update { it.copy(matches = m) }
            }
        }
        // Code reçu à l'ouverture (scan depuis le tableau de bord).
        handle.get<String>(Routes.ARG_CODE)?.takeIf { it.isNotBlank() && handle.get<Boolean>(KEY_CODE_DONE) != true }?.let { code ->
            handle[KEY_CODE_DONE] = true
            onHardwareBarcode(code)
        }
        if (!handle.contains(KEY_RAPID)) {
            viewModelScope.launch {
                val rapid = c.settings.current().rapidScan
                _state.update { it.copy(rapidMode = rapid) }
                handle[KEY_RAPID] = rapid
            }
        }
    }

    // --------------------------------------------------------------- Capture

    /** Image capturée (déjà recadrée sur la zone de scan) : OCR puis écran de validation. */
    fun onCaptured(bitmap: Bitmap) {
        if (_state.value.phase != ScanPhase.CAMERA) return
        val scannedAt = Instant.now()
        setPhase(ScanPhase.PROCESSING)
        viewModelScope.launch {
            var warning: String? = null
            var heights: List<Int>? = null
            val text = try {
                withContext(Dispatchers.Default) { c.textRecognizer.recognizeDetailed(bitmap) }.also { heights = it.lineHeights }.text
            } catch (e: Exception) {
                warning = "La reconnaissance du texte a échoué. Saisissez les informations manuellement."
                ""
            }
            val codes = try { c.barcodeEngine.scan(bitmap) } catch (e: Exception) { emptyList() }
            val label = withContext(Dispatchers.Default) { analyzer.analyze(text, heights, codes) }
            var photo: String? = null
            if (settings.value.savePhotos) {
                photo = try {
                    c.photoStore.save(inventoryId, bitmap)
                } catch (e: IOException) {
                    warning = "Photo non enregistrée : ${e.message ?: "erreur de stockage"}. Le produit peut quand même être enregistré."
                    null
                }
            }
            if (!label.hasText && label.barcode == null && warning == null) {
                warning = "Étiquette non lue (floue ou trop éloignée ?). Recommencez le scan ou saisissez les informations."
            }
            // Reconnaissance : code-barres, puis code interne, puis ressemblance du texte.
            val matches = try { c.catalog.recognize(label.barcode, label.internalCode, text) } catch (e: Exception) { emptyList() }
            val recognized = matches.firstOrNull { it.score >= CatalogMatcher.RECOGNIZED }?.item
            val fresh = ScanDraft(
                name = recognized?.name ?: label.name.orEmpty(),
                ocrText = label.ocrText,
                // Une étiquette de prix ne porte pas de DLC : la date est toujours choisie par l'utilisateur.
                date = null,
                dateType = recognized?.defaultDateType ?: DateType.DLC,
                dateSource = null,
                photoPath = photo,
                scannedAt = scannedAt,
                catalogId = recognized?.id,
                shelf = recognized?.shelf.orEmpty(),
                addToCatalog = recognized == null && settings.value.offerAddToCatalog,
                barcode = label.barcode ?: recognized?.barcode.orEmpty(),
                internalCode = label.internalCode ?: recognized?.internalCode.orEmpty(),
                priceText = Prices.edit(label.priceCents ?: recognized?.priceCents),
                unitPrice = label.unitPrice ?: recognized?.unitPrice,
            )
            val merge = _state.value.mergeIntoDraft
            val draft = if (merge) mergeDrafts(_state.value.draft, fresh) else fresh
            if (merge && fresh.photoPath != null && _state.value.draft.photoPath != null) c.photoStore.delete(_state.value.draft.photoPath!!)
            _state.update {
                it.copy(
                    phase = ScanPhase.VALIDATION, draft = draft, label = label, errorText = warning,
                    matches = if (merge && it.draft.catalogId != null) it.matches else matches,
                    mergeIntoDraft = false, useCamera = false,
                )
            }
            persist()
            if (draft.catalogId == null && draft.barcode.isNotBlank() && (draft.name.isBlank() || !merge)) suggestFromReference(draft.barcode)
        }
    }

    /** Complète le produit en cours avec la photo de l'étiquette : ce qui est déjà saisi est conservé. */
    private fun mergeDrafts(old: ScanDraft, fresh: ScanDraft): ScanDraft {
        val fromCatalog = old.catalogId == null && fresh.catalogId != null
        return old.copy(
            name = old.name.ifBlank { fresh.name },
            ocrText = fresh.ocrText.ifBlank { old.ocrText },
            photoPath = fresh.photoPath ?: old.photoPath,
            barcode = old.barcode.ifBlank { fresh.barcode },
            internalCode = old.internalCode.ifBlank { fresh.internalCode },
            priceText = old.priceText.ifBlank { fresh.priceText },
            unitPrice = old.unitPrice ?: fresh.unitPrice,
            catalogId = old.catalogId ?: fresh.catalogId,
            shelf = old.shelf.ifBlank { fresh.shelf },
            addToCatalog = if (fromCatalog) false else old.addToCatalog,
        )
    }

    /**
     * Code lu par le scanner intégré (gâchette) ou un lecteur en mode clavier : le produit
     * est reconnu dans la base par son code-barres et la validation s'ouvre directement.
     */
    fun onHardwareBarcode(code: String) {
        val s = _state.value
        if (s.phase == ScanPhase.PROCESSING || s.saving) return
        if (s.phase == ScanPhase.VALIDATION) {
            if (s.draft.barcode.isBlank()) {
                viewModelScope.launch {
                    val item = c.catalog.findByBarcode(code) ?: c.catalog.findByInternalCode(code)
                    updateDraft { d -> d.copy(barcode = code) }
                    if (item != null && s.draft.catalogId == null) chooseCatalogItem(item)
                    else if (item == null) suggestFromReference(code)
                }
            } else if (s.draft.barcode != code) {
                _events.tryEmit(ScanEvent.Message("Validez ou annulez le produit en cours avant de scanner le suivant."))
            }
            return
        }
        viewModelScope.launch {
            val item = c.catalog.findByBarcode(code) ?: c.catalog.findByInternalCode(code)
            val draft = ScanDraft(
                name = item?.name.orEmpty(),
                scannedAt = Instant.now(),
                dateType = item?.defaultDateType ?: DateType.DLC,
                catalogId = item?.id,
                shelf = item?.shelf.orEmpty(),
                addToCatalog = item == null && settings.value.offerAddToCatalog,
                barcode = code,
                internalCode = item?.internalCode.orEmpty(),
                priceText = Prices.edit(item?.priceCents),
                unitPrice = item?.unitPrice,
            )
            _state.update {
                it.copy(
                    phase = ScanPhase.VALIDATION, draft = draft, label = null,
                    matches = listOfNotNull(item?.let { i -> CatalogMatch(i, 1.0) }),
                    errorText = if (item == null) "Code $code inconnu de la base : photographiez l'étiquette pour lire le nom et le prix, ou saisissez-les." else null,
                    useCamera = false, mergeIntoDraft = false, referenceInfo = null,
                )
            }
            persist()
            if (item == null) suggestFromReference(code)
        }
    }

    /**
     * Code inconnu de la base produits : nom proposé par les bases de référence (magasin, GS1,
     * Open Food Facts), puis en ligne si autorisé. Le nom n'est rempli que s'il est encore vide.
     */
    private fun suggestFromReference(code: String) = viewModelScope.launch {
        val online = settings.value.onlineLookup
        if (online) _state.update { if (it.draft.barcode == code) it.copy(referenceInfo = "Recherche du produit…") else it }
        val ref = c.reference.suggest(code, online)
        val notFound = if (ref == null) c.reference.notFoundMessage(code, online) else null
        _state.update { s ->
            if (s.draft.barcode != code || s.draft.catalogId != null) return@update s.copy(referenceInfo = null, referenceName = null)
            if (ref == null) return@update s.copy(referenceInfo = notFound, referenceName = null)
            val filled = s.draft.name.isBlank()
            val brand = ref.brand?.let { " · marque $it" } ?: ""
            s.copy(
                draft = if (filled) s.draft.copy(name = ref.displayName) else s.draft,
                referenceName = if (filled || s.draft.name.equals(ref.displayName, ignoreCase = true)) null else ref.displayName,
                referenceInfo = if (filled) "Nom proposé par ${ref.source.label}$brand. Vérifiez-le."
                else "Trouvé dans ${ref.source.label}$brand.",
                errorText = if (filled && s.draft.priceText.isBlank()) "Prix inconnu : photographiez l'étiquette ou saisissez-le." else s.errorText,
            )
        }
        persist()
    }

    /** Ouvre la caméra pour photographier l'étiquette du produit en cours (nom, prix). */
    fun photographLabelForDraft() {
        _state.update { it.copy(phase = ScanPhase.CAMERA, useCamera = true, mergeIntoDraft = true, errorText = null, referenceInfo = null, referenceName = null) }
        persist()
    }

    /** Bascule temporairement sur la caméra (mode scanner intégré). */
    fun setUseCamera(on: Boolean) {
        _state.update { it.copy(useCamera = on, mergeIntoDraft = if (on) it.mergeIntoDraft else false) }
        persist()
    }

    /** Retour à la validation sans photo (photo annulée). */
    fun cancelPhotoForDraft() {
        _state.update { it.copy(phase = ScanPhase.VALIDATION, useCamera = false, mergeIntoDraft = false) }
        persist()
    }

    fun onCaptureFailed(message: String) {
        setPhase(ScanPhase.CAMERA)
        _events.tryEmit(ScanEvent.Message(message))
    }

    /** Saisie entièrement manuelle (caméra indisponible, étiquette illisible…). */
    fun manualEntry() {
        _state.update {
            it.copy(
                phase = ScanPhase.VALIDATION,
                draft = ScanDraft(scannedAt = Instant.now(), addToCatalog = settings.value.offerAddToCatalog),
                label = null, errorText = null, matches = emptyList(),
            )
        }
        persist()
    }

    /**
     * Code-barres vu en direct (détection automatique) : la capture se déclenche quand le même
     * code est lu deux fois de suite, puis attend que l'étiquette quitte le cadre.
     */
    fun onLiveBarcode(code: String?) {
        _state.update { it.copy(liveCode = code) }
        if (_state.value.phase != ScanPhase.CAMERA || !settings.value.autoDetect) return
        if (code == null) {
            autoArmed = true
            lastAutoCode = null
            return
        }
        if (!autoArmed) return
        if (code == lastAutoCode) {
            autoArmed = false
            lastAutoCode = null
            _events.tryEmit(ScanEvent.AutoCapture)
        } else {
            lastAutoCode = code
        }
    }

    // ------------------------------------------------------------ Validation

    fun setName(v: String) = updateDraft { it.copy(name = v) }

    fun useReferenceName() {
        val n = _state.value.referenceName ?: return
        _state.update { it.copy(draft = it.draft.copy(name = n), referenceName = null) }
        persist()
    }
    fun setOcrText(v: String) = updateDraft { it.copy(ocrText = v) }
    fun setComment(v: String) = updateDraft { it.copy(comment = v) }
    fun setDateType(t: DateType) = updateDraft { it.copy(dateType = t) }

    fun selectDate(date: LocalDate, type: DateType? = null, source: String = SOURCE_USER) = updateDraft {
        it.copy(date = date, dateType = type?.takeIf { t -> t == DateType.DLC || t == DateType.DDM } ?: it.dateType, dateSource = source)
    }

    fun reuseLastDlc() {
        val last = _state.value.lastProduct ?: return
        selectDate(last.expiryDate, last.dateType, SOURCE_LAST)
    }

    /** Rattache le scan à une fiche de la base produits (reconnue ou choisie). */
    fun chooseCatalogItem(item: CatalogItem) = updateDraft {
        it.copy(
            name = item.name,
            catalogId = item.id,
            shelf = item.shelf.orEmpty(),
            addToCatalog = false,
            dateType = if (it.dateSource == SOURCE_OCR) it.dateType else item.defaultDateType,
            barcode = it.barcode.ifBlank { item.barcode.orEmpty() },
            internalCode = it.internalCode.ifBlank { item.internalCode.orEmpty() },
            priceText = it.priceText.ifBlank { Prices.edit(item.priceCents) },
        )
    }

    /** Détache le scan de la fiche (produit différent de celui reconnu). */
    fun detachCatalogItem() = updateDraft { it.copy(catalogId = null, addToCatalog = settings.value.offerAddToCatalog) }

    fun setAddToCatalog(v: Boolean) = updateDraft { it.copy(addToCatalog = v) }
    fun setShelf(v: String) = updateDraft { it.copy(shelf = v.take(40)) }
    fun setBarcode(v: String) = updateDraft { it.copy(barcode = v.filter { c -> c.isLetterOrDigit() }.take(32)) }
    fun setInternalCode(v: String) = updateDraft { it.copy(internalCode = v.trim().take(20)) }
    fun setPrice(v: String) = updateDraft { it.copy(priceText = v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9)) }

    fun reuseLastName() {
        val last = _state.value.lastProduct ?: return
        updateDraft { it.copy(name = last.name, catalogId = last.catalogId, shelf = last.shelf.orEmpty(), addToCatalog = false) }
    }

    fun setRapidMode(on: Boolean) {
        _state.update { it.copy(rapidMode = on) }
        handle[KEY_RAPID] = on
    }

    fun setAutoDetect(on: Boolean) = viewModelScope.launch { c.settings.setAutoDetect(on) }

    /** Annule le scan en cours (la photo temporaire est supprimée) et revient à la caméra. */
    fun cancelDraft() {
        _state.value.draft.photoPath?.let { c.photoStore.delete(it) }
        _state.update {
            it.copy(phase = ScanPhase.CAMERA, draft = ScanDraft(), label = null, errorText = null, matches = emptyList(), useCamera = false, mergeIntoDraft = false, referenceInfo = null, referenceName = null)
        }
        autoArmed = false
        persist()
    }

    /** Problèmes à confirmer avant l'enregistrement (aucun ne bloque une DLC réelle). */
    fun warningsFor(draft: ScanDraft): List<String> {
        val inv = _state.value.inventory ?: return emptyList()
        val date = draft.date ?: return emptyList()
        val list = mutableListOf<String>()
        if (date.isBefore(c.today.value)) list += "Cette date est déjà passée (${com.periscang20.app.ui.common.Formats.date(date)})."
        if (!inv.contains(date)) list += "Cette date est en dehors de la période de l'inventaire."
        return list
    }

    /** Enregistre immédiatement le produit (transaction Room). */
    fun save() {
        val s = _state.value
        val d = s.draft
        val date = d.date
        when {
            s.saving -> return
            d.name.isBlank() -> { _state.update { it.copy(errorText = "Indiquez le nom du produit.") }; return }
            date == null -> { _state.update { it.copy(errorText = "Sélectionnez et confirmez la DLC.") }; return }
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                // Produit inconnu à ajouter à la base : la fiche est créée dans la même transaction.
                val newCatalogItem = if (d.catalogId == null && d.addToCatalog) {
                    c.catalog.newItem(
                        name = d.name,
                        ocrText = d.ocrText,
                        shelf = d.shelf,
                        dateType = if (d.dateType == DateType.DDM) DateType.DDM else DateType.DLC,
                        photoPath = d.photoPath?.let { c.photoStore.copy(it, CATALOG_PHOTO_FOLDER) },
                        barcode = d.barcode,
                        internalCode = d.internalCode,
                        priceCents = Prices.parse(d.priceText),
                        unitPrice = d.unitPrice,
                    )
                } else null
                val product = c.products.add(
                    inventoryId,
                    NewProduct(
                        name = d.name,
                        ocrText = d.ocrText,
                        expiryDate = date!!,
                        dateType = d.dateType,
                        scannedAt = d.scannedAt,
                        photoPath = d.photoPath,
                        comment = d.comment,
                        catalogId = d.catalogId,
                        shelf = d.shelf,
                        barcode = d.barcode,
                        internalCode = d.internalCode,
                        priceCents = Prices.parse(d.priceText),
                    ),
                    newCatalogItem,
                )
                // Fiche existante : complétée avec le code-barres / code interne, prix mis à jour.
                d.catalogId?.let { id -> runCatching { enrichCatalogItem(id, d) } }
                if (d.shelf.isNotBlank()) c.settings.setLastShelf(d.shelf)
                val count = s.sessionCount + 1
                handle[KEY_COUNT] = count
                _state.update {
                    it.copy(
                        saving = false, sessionCount = count, phase = ScanPhase.CAMERA, draft = ScanDraft(), referenceInfo = null, referenceName = null,
                        label = null, errorText = null, matches = emptyList(), useCamera = false, mergeIntoDraft = false,
                    )
                }
                autoArmed = false
                persist()
                _events.emit(ScanEvent.Saved(product))
                if (!_state.value.rapidMode) _events.emit(ScanEvent.Close)
            } catch (e: Exception) {
                // Le brouillon est conservé : rien n'est perdu, l'utilisateur peut réessayer.
                _state.update { it.copy(saving = false, errorText = "Enregistrement impossible : ${e.message}") }
            }
        }
    }

    private suspend fun enrichCatalogItem(id: String, d: ScanDraft) {
        val item = c.catalog.get(id) ?: return
        val price = Prices.parse(d.priceText)
        val updated = item.copy(
            barcode = item.barcode ?: d.barcode.ifBlank { null },
            internalCode = item.internalCode ?: d.internalCode.ifBlank { null },
            priceCents = price ?: item.priceCents,
            unitPrice = d.unitPrice ?: item.unitPrice,
        )
        if (updated != item) c.catalog.update(updated)
    }

    // ------------------------------------------------------------ Persistance

    private fun setPhase(p: ScanPhase) {
        _state.update { it.copy(phase = p) }
        persist()
    }

    private fun updateDraft(change: (ScanDraft) -> ScanDraft) {
        _state.update { it.copy(draft = change(it.draft), errorText = null) }
        persist()
    }

    private fun persist() {
        val s = _state.value
        // Une capture interrompue en cours d'OCR redémarre sur la caméra.
        handle[KEY_PHASE] = if (s.phase == ScanPhase.PROCESSING) ScanPhase.CAMERA.name else s.phase.name
        handle[KEY_NAME] = s.draft.name
        handle[KEY_OCR] = s.draft.ocrText
        handle[KEY_DATE] = s.draft.date?.toEpochDay() ?: Long.MIN_VALUE
        handle[KEY_TYPE] = s.draft.dateType.name
        handle[KEY_SOURCE] = s.draft.dateSource
        handle[KEY_PHOTO] = s.draft.photoPath
        handle[KEY_SCANNED] = s.draft.scannedAt.toEpochMilli()
        handle[KEY_COMMENT] = s.draft.comment
        handle[KEY_CATALOG] = s.draft.catalogId
        handle[KEY_SHELF] = s.draft.shelf
        handle[KEY_ADD_CATALOG] = s.draft.addToCatalog
        handle[KEY_BARCODE] = s.draft.barcode
        handle[KEY_CODE] = s.draft.internalCode
        handle[KEY_PRICE] = s.draft.priceText
        handle[KEY_UNIT_PRICE] = s.draft.unitPrice
        handle[KEY_USE_CAMERA] = s.useCamera
        handle[KEY_MERGE] = s.mergeIntoDraft
    }

    private fun restore(): ScanUiState {
        val phase = handle.get<String>(KEY_PHASE)?.let { runCatching { ScanPhase.valueOf(it) }.getOrNull() } ?: ScanPhase.CAMERA
        val dateDay = handle.get<Long>(KEY_DATE) ?: Long.MIN_VALUE
        val ocr = handle.get<String>(KEY_OCR).orEmpty()
        val draft = ScanDraft(
            name = handle.get<String>(KEY_NAME).orEmpty(),
            ocrText = ocr,
            date = if (dateDay == Long.MIN_VALUE) null else LocalDate.ofEpochDay(dateDay),
            dateType = handle.get<String>(KEY_TYPE)?.let { runCatching { DateType.valueOf(it) }.getOrNull() } ?: DateType.DLC,
            dateSource = handle.get<String>(KEY_SOURCE),
            photoPath = handle.get<String>(KEY_PHOTO),
            scannedAt = handle.get<Long>(KEY_SCANNED)?.let { Instant.ofEpochMilli(it) } ?: Instant.now(),
            comment = handle.get<String>(KEY_COMMENT).orEmpty(),
            catalogId = handle.get<String>(KEY_CATALOG),
            shelf = handle.get<String>(KEY_SHELF).orEmpty(),
            addToCatalog = handle.get<Boolean>(KEY_ADD_CATALOG) ?: false,
            barcode = handle.get<String>(KEY_BARCODE).orEmpty(),
            internalCode = handle.get<String>(KEY_CODE).orEmpty(),
            priceText = handle.get<String>(KEY_PRICE).orEmpty(),
            unitPrice = handle.get<String>(KEY_UNIT_PRICE),
        )
        return ScanUiState(
            phase = phase,
            draft = draft,
            label = if (phase == ScanPhase.VALIDATION && ocr.isNotBlank()) analyzer.analyze(ocr) else null,
            rapidMode = handle.get<Boolean>(KEY_RAPID) ?: true,
            useCamera = handle.get<Boolean>(KEY_USE_CAMERA) ?: false,
            mergeIntoDraft = handle.get<Boolean>(KEY_MERGE) ?: false,
            sessionCount = handle.get<Int>(KEY_COUNT) ?: 0,
        )
    }

    companion object {
        const val SOURCE_OCR = "ocr"
        const val SOURCE_USER = "user"
        const val SOURCE_LAST = "last"
        private const val KEY_PHASE = "scan_phase"
        private const val KEY_NAME = "draft_name"
        private const val KEY_OCR = "draft_ocr"
        private const val KEY_DATE = "draft_date"
        private const val KEY_TYPE = "draft_type"
        private const val KEY_SOURCE = "draft_source"
        private const val KEY_PHOTO = "draft_photo"
        private const val KEY_SCANNED = "draft_scanned"
        private const val KEY_COMMENT = "draft_comment"
        private const val KEY_RAPID = "rapid_mode"
        private const val KEY_COUNT = "session_count"
        private const val KEY_CATALOG = "draft_catalog"
        private const val KEY_SHELF = "draft_shelf"
        private const val KEY_ADD_CATALOG = "draft_add_catalog"
        private const val KEY_BARCODE = "draft_barcode"
        private const val KEY_CODE = "draft_code"
        private const val KEY_PRICE = "draft_price"
        private const val KEY_UNIT_PRICE = "draft_unit_price"
        private const val KEY_USE_CAMERA = "use_camera"
        private const val KEY_MERGE = "merge_into_draft"
        private const val KEY_CODE_DONE = "initial_code_done"
        const val CATALOG_PHOTO_FOLDER = "catalog"
    }
}
