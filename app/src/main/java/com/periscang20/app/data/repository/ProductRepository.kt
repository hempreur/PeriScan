package com.periscang20.app.data.repository

import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.db.ProductEntity
import com.periscang20.app.data.db.toDomain
import com.periscang20.app.data.db.toEntity
import com.periscang20.app.data.files.PhotoStore
import com.periscang20.app.domain.model.CatalogItem
import com.periscang20.app.domain.model.Handling
import com.periscang20.app.domain.model.NewProduct
import com.periscang20.app.domain.model.Product
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.util.UUID

class InventoryLockedException : IllegalStateException(
    "Cet inventaire est terminé. Rouvrez-le pour le modifier.",
)

class ProductRepository(
    private val db: PeriScanDatabase,
    private val photoStore: PhotoStore?,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val dao = db.productDao()

    /** Produits triés (DLC croissante puis ordre de scan) — se met à jour automatiquement. */
    fun observeSorted(inventoryId: String): Flow<List<Product>> =
        dao.observeSorted(inventoryId).map { list -> list.map { it.toDomain() } }

    suspend fun getSorted(inventoryId: String): List<Product> = dao.getSorted(inventoryId).map { it.toDomain() }

    /** Nombre de produits par inventaire. */
    fun observeCounts(): Flow<Map<String, Int>> =
        dao.observeCounts().map { list -> list.associate { it.inventoryId to it.count } }

    fun observe(id: String): Flow<Product?> = dao.observe(id).map { it?.toDomain() }

    suspend fun get(id: String): Product? = dao.get(id)?.toDomain()

    /** Dernier produit scanné : sa DLC alimente « REPRENDRE LA DERNIÈRE DLC ». */
    fun observeLastScanned(inventoryId: String): Flow<Product?> =
        dao.observeLastScanned(inventoryId).map { it?.toDomain() }

    /**
     * Enregistre un nouveau produit (toujours un enregistrement distinct, jamais fusionné).
     * Le numéro d'ordre est attribué dans la même transaction que l'insertion.
     */
    suspend fun add(inventoryId: String, data: NewProduct, newCatalogItem: CatalogItem? = null): Product {
        ensureEditable(inventoryId)
        val now = Instant.now(clock).toEpochMilli()
        val catalogId = newCatalogItem?.id ?: data.catalogId
        val entity = db.transactionDao().insertWithNextOrder(inventoryId, now, newCatalogItem?.toEntity()) { order ->
            ProductEntity(
                id = UUID.randomUUID().toString(),
                inventoryId = inventoryId,
                name = data.name.trim(),
                ocrText = data.ocrText,
                expiryDate = data.expiryDate.toEpochDay(),
                dateType = data.dateType.name,
                scannedAt = data.scannedAt.toEpochMilli(),
                scanOrder = order,
                photoPath = data.photoPath,
                comment = data.comment?.trim()?.takeIf { it.isNotEmpty() },
                handling = Handling.TO_CHECK.name,
                createdAt = now,
                updatedAt = now,
                catalogId = catalogId,
                shelf = data.shelf?.trim()?.takeIf { it.isNotEmpty() },
                barcode = data.barcode?.trim()?.takeIf { it.isNotEmpty() },
                internalCode = data.internalCode?.trim()?.takeIf { it.isNotEmpty() },
                priceCents = data.priceCents,
            )
        }
        return entity.toDomain()
    }

    /** Met à jour un produit. L'ordre de scan et l'inventaire ne sont jamais modifiés. */
    suspend fun update(product: Product) {
        ensureEditable(product.inventoryId)
        val existing = dao.get(product.id) ?: throw IllegalStateException("Produit introuvable.")
        val now = Instant.now(clock)
        dao.update(
            product.copy(
                inventoryId = existing.inventoryId,
                scanOrder = existing.scanOrder,
                updatedAt = now,
            ).toEntity(),
        )
        db.inventoryDao().touch(product.inventoryId, now.toEpochMilli())
    }

    /**
     * Supprime un produit. Les numéros d'ordre des autres produits ne changent pas.
     * La photo n'est pas effacée ici, pour permettre l'annulation (voir [purgePhoto]).
     */
    suspend fun delete(product: Product) {
        ensureEditable(product.inventoryId)
        dao.delete(product.id)
        db.inventoryDao().touch(product.inventoryId, Instant.now(clock).toEpochMilli())
    }

    /** Annule une suppression récente : réinsère le produit à l'identique (même numéro d'ordre). */
    suspend fun restore(product: Product) {
        dao.insert(product.toEntity())
        db.inventoryDao().touch(product.inventoryId, Instant.now(clock).toEpochMilli())
    }

    /** Efface définitivement la photo d'un produit supprimé (après le délai d'annulation). */
    suspend fun purgePhoto(product: Product) {
        val path = product.photoPath ?: return
        if (dao.get(product.id) == null) photoStore?.delete(path)
    }

    private suspend fun ensureEditable(inventoryId: String) {
        val inv = db.inventoryDao().get(inventoryId) ?: throw IllegalStateException("Inventaire introuvable.")
        if (inv.state == "COMPLETED") throw InventoryLockedException()
    }
}
