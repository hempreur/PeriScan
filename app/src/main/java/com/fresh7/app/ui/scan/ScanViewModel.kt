package com.fresh7.app.ui.scan

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fresh7.app.AppContainer
import com.fresh7.app.data.settings.AppSettings
import com.fresh7.app.domain.model.DateType
import com.fresh7.app.domain.model.Inventory
import com.fresh7.app.domain.model.NewProduct
import com.fresh7.app.domain.model.Product
import com.fresh7.app.ocr.LabelAnalysis
import com.fresh7.app.ocr.LabelAnalyzer
import com.fresh7.app.ui.navigation.Routes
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
)

data class ScanUiState(
    val inventory: Inventory? = null,
    val phase: ScanPhase = ScanPhase.CAMERA,
    val draft: ScanDraft = ScanDraft(),
    val analysis: LabelAnalysis? = null,
    val rapidMode: Boolean = true,
    val sessionCount: Int = 0,
    val nextScanOrder: Long = 1,
    val lastProduct: Product? = null,
    val saving: Boolean = false,
    val liveLines: Int = 0,
    val liveDate: LocalDate? = null,
    val errorText: String? = null,
)

sealed interface ScanEvent {
    data class Saved(val product: Product) : ScanEvent
    data object Close : ScanEvent
    data class Message(val text: String) : ScanEvent
    data object AutoCapture : ScanEvent
}

class ScanViewModel(private val c: AppContainer, private val handle: SavedStateHandle) : ViewModel() {
    val inventoryId: String = checkNotNull(handle[Routes.ARG_INVENTORY])
    private val analyzer = LabelAnalyzer { c.today.value }

    private val _state = MutableStateFlow(restore())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    val settings: StateFlow<AppSettings> = c.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _events = MutableSharedFlow<ScanEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ScanEvent> = _events.asSharedFlow()

    private var lastAutoDate: LocalDate? = null
    private var autoArmed = true

    init {
        viewModelScope.launch {
            c.inventories.observe(inventoryId).collect { inv ->
                _state.update { it.copy(inventory = inv, nextScanOrder = (inv?.lastScanOrder ?: 0) + 1) }
            }
        }
        viewModelScope.launch {
            c.products.observeLastScanned(inventoryId).collect { p -> _state.update { it.copy(lastProduct = p) } }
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
            val text = try {
                withContext(Dispatchers.Default) { c.textRecognizer.recognize(bitmap) }
            } catch (e: Exception) {
                warning = "La reconnaissance du texte a échoué. Saisissez les informations manuellement."
                ""
            }
            val analysis = withContext(Dispatchers.Default) { analyzer.analyze(text) }
            var photo: String? = null
            if (settings.value.savePhotos) {
                photo = try {
                    c.photoStore.save(inventoryId, bitmap)
                } catch (e: IOException) {
                    warning = "Photo non enregistrée : ${e.message ?: "erreur de stockage"}. Le produit peut quand même être enregistré."
                    null
                }
            }
            if (!analysis.hasText && warning == null) {
                warning = "Aucun texte reconnu (étiquette floue ou trop éloignée ?). Recommencez le scan ou saisissez les informations."
            }
            val proposed = analysis.proposed
            val draft = ScanDraft(
                name = analysis.productName.orEmpty(),
                ocrText = analysis.ocrText,
                date = proposed?.date,
                dateType = proposed?.type ?: DateType.DLC,
                dateSource = if (proposed != null) SOURCE_OCR else null,
                photoPath = photo,
                scannedAt = scannedAt,
            )
            _state.update { it.copy(phase = ScanPhase.VALIDATION, draft = draft, analysis = analysis, errorText = warning) }
            persist()
        }
    }

    fun onCaptureFailed(message: String) {
        setPhase(ScanPhase.CAMERA)
        _events.tryEmit(ScanEvent.Message(message))
    }

    /** Saisie entièrement manuelle (caméra indisponible, étiquette illisible…). */
    fun manualEntry() {
        _state.update {
            it.copy(phase = ScanPhase.VALIDATION, draft = ScanDraft(scannedAt = Instant.now()), analysis = null, errorText = null)
        }
        persist()
    }

    /** Résultat de l'analyse en direct (détection automatique). */
    fun onLiveAnalysis(analysis: LabelAnalysis, lineCount: Int) {
        val s = _state.value
        _state.update { it.copy(liveLines = lineCount, liveDate = analysis.proposed?.date) }
        if (s.phase != ScanPhase.CAMERA || !settings.value.autoDetect) return
        val date = analysis.proposed?.date
        if (date == null) {
            // L'étiquette précédente a quitté le cadre : la détection est réarmée.
            autoArmed = true
            lastAutoDate = null
            return
        }
        if (!autoArmed) return
        if (date == lastAutoDate) {
            autoArmed = false
            lastAutoDate = null
            _events.tryEmit(ScanEvent.AutoCapture)
        } else {
            lastAutoDate = date
        }
    }

    // ------------------------------------------------------------ Validation

    fun setName(v: String) = updateDraft { it.copy(name = v) }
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

    fun reuseLastName() {
        val last = _state.value.lastProduct ?: return
        setName(last.name)
    }

    fun setRapidMode(on: Boolean) {
        _state.update { it.copy(rapidMode = on) }
        handle[KEY_RAPID] = on
    }

    fun setAutoDetect(on: Boolean) = viewModelScope.launch { c.settings.setAutoDetect(on) }

    /** Annule le scan en cours (la photo temporaire est supprimée) et revient à la caméra. */
    fun cancelDraft() {
        _state.value.draft.photoPath?.let { c.photoStore.delete(it) }
        _state.update { it.copy(phase = ScanPhase.CAMERA, draft = ScanDraft(), analysis = null, errorText = null) }
        autoArmed = false
        persist()
    }

    /** Problèmes à confirmer avant l'enregistrement (aucun ne bloque une DLC réelle). */
    fun warningsFor(draft: ScanDraft): List<String> {
        val inv = _state.value.inventory ?: return emptyList()
        val date = draft.date ?: return emptyList()
        val list = mutableListOf<String>()
        if (date.isBefore(c.today.value)) list += "Cette date est déjà passée (${com.fresh7.app.ui.common.Formats.date(date)})."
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
                    ),
                )
                val count = s.sessionCount + 1
                handle[KEY_COUNT] = count
                _state.update {
                    it.copy(
                        saving = false, sessionCount = count, phase = ScanPhase.CAMERA, draft = ScanDraft(),
                        analysis = null, errorText = null,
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
        )
        return ScanUiState(
            phase = phase,
            draft = draft,
            analysis = if (phase == ScanPhase.VALIDATION && ocr.isNotBlank()) analyzer.analyze(ocr) else null,
            rapidMode = handle.get<Boolean>(KEY_RAPID) ?: true,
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
    }
}
