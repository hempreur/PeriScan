package com.periscang20.app.data.repository

import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.db.toDomain
import com.periscang20.app.data.db.toEntity
import com.periscang20.app.data.files.PhotoStore
import com.periscang20.app.domain.model.CatalogItem
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.ocr.CatalogMatch
import com.periscang20.app.ocr.CatalogMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * Base produits : étiquettes de référence relevées en rayon. Elle se constitue lors d'un
 * premier passage (« Constituer la base ») et se complète à tout moment, y compris
 * pendant la gestion des DLC.
 */
class CatalogRepository(
    private val db: PeriScanDatabase,
    private val photoStore: PhotoStore?,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val dao = db.catalogDao()

    fun observeAll(): Flow<List<CatalogItem>> = dao.observeAll().map { l -> l.map { it.toDomain() } }
    fun observeCount(): Flow<Int> = dao.observeCount()
    fun observeShelves(): Flow<List<String>> = dao.observeShelves()

    suspend fun getAll(): List<CatalogItem> = dao.getAll().map { it.toDomain() }
    suspend fun get(id: String): CatalogItem? = dao.get(id)?.toDomain()

    /** Construit une nouvelle fiche (non enregistrée). */
    fun newItem(name: String, ocrText: String, shelf: String?, dateType: DateType, photoPath: String?): CatalogItem {
        require(name.isNotBlank()) { "Le nom du produit est obligatoire." }
        val now = Instant.now(clock)
        return CatalogItem(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            ocrText = ocrText,
            shelf = shelf?.trim()?.takeIf { it.isNotEmpty() },
            defaultDateType = dateType,
            photoPath = photoPath,
            createdAt = now,
            updatedAt = now,
            timesScanned = 0,
        )
    }

    suspend fun add(name: String, ocrText: String, shelf: String?, dateType: DateType, photoPath: String?): CatalogItem {
        val item = newItem(name, ocrText, shelf, dateType, photoPath)
        dao.insert(item.toEntity())
        return item
    }

    suspend fun update(item: CatalogItem) {
        require(item.name.isNotBlank()) { "Le nom du produit est obligatoire." }
        val existing = dao.get(item.id) ?: throw IllegalStateException("Fiche introuvable.")
        dao.update(
            item.copy(
                name = item.name.trim(),
                shelf = item.shelf?.trim()?.takeIf { it.isNotEmpty() },
                updatedAt = Instant.now(clock),
            ).toEntity().copy(createdAt = existing.createdAt, timesScanned = existing.timesScanned),
        )
    }

    /** Supprime la fiche. Les produits déjà scannés gardent leur nom (lien remis à vide). */
    suspend fun delete(item: CatalogItem) {
        dao.delete(item.id)
        item.photoPath?.let { photoStore?.delete(it) }
    }

    /** Rapproche un texte OCR des fiches de la base. */
    suspend fun match(ocrText: String): List<CatalogMatch> = withContext(Dispatchers.Default) {
        CatalogMatcher.match(ocrText, getAll())
    }

    /** Fiches existantes dont le nom ressemble fortement (avant d'ajouter un doublon). */
    suspend fun similarTo(name: String, ocrText: String): List<CatalogMatch> = withContext(Dispatchers.Default) {
        val all = getAll()
        (CatalogMatcher.similarNames(name, all) + CatalogMatcher.match(ocrText, all).filter { it.score >= CatalogMatcher.DUPLICATE })
            .distinctBy { it.item.id }
            .sortedByDescending { it.score }
    }
}
