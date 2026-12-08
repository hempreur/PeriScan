package com.periscang20.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface InventoryDao {
    @Query("SELECT * FROM inventories ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<InventoryEntity>>

    @Query("SELECT * FROM inventories WHERE id = :id")
    fun observe(id: String): Flow<InventoryEntity?>

    @Query("SELECT * FROM inventories WHERE id = :id")
    suspend fun get(id: String): InventoryEntity?

    @Query("SELECT * FROM inventories ORDER BY createdAt ASC")
    suspend fun getAll(): List<InventoryEntity>

    @Query("SELECT id FROM inventories")
    suspend fun getAllIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: InventoryEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<InventoryEntity>)

    @Update
    suspend fun update(entity: InventoryEntity)

    @Query("UPDATE inventories SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("DELETE FROM inventories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM inventories")
    suspend fun deleteAll()
}

data class InventoryCount(val inventoryId: String, val count: Int)

@Dao
interface ProductDao {
    /** Tri officiel : DLC croissante puis ordre de scan croissant. */
    @Query("SELECT * FROM products WHERE inventoryId = :inventoryId ORDER BY expiryDate ASC, scanOrder ASC")
    fun observeSorted(inventoryId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE inventoryId = :inventoryId ORDER BY expiryDate ASC, scanOrder ASC")
    suspend fun getSorted(inventoryId: String): List<ProductEntity>

    @Query("SELECT * FROM products ORDER BY inventoryId, scanOrder")
    suspend fun getAll(): List<ProductEntity>

    @Query("SELECT * FROM products WHERE id = :id")
    fun observe(id: String): Flow<ProductEntity?>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun get(id: String): ProductEntity?

    @Query("SELECT * FROM products WHERE inventoryId = :inventoryId ORDER BY scanOrder DESC LIMIT 1")
    fun observeLastScanned(inventoryId: String): Flow<ProductEntity?>

    @Query("SELECT COUNT(*) FROM products WHERE inventoryId = :inventoryId")
    fun observeCount(inventoryId: String): Flow<Int>

    @Query("SELECT inventoryId, COUNT(*) AS count FROM products GROUP BY inventoryId")
    fun observeCounts(): Flow<List<InventoryCount>>

    @Query("SELECT photoPath FROM products WHERE inventoryId = :inventoryId AND photoPath IS NOT NULL")
    suspend fun photoPaths(inventoryId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<ProductEntity>)

    @Update
    suspend fun update(entity: ProductEntity)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface CatalogDao {
    @Query("SELECT * FROM catalog ORDER BY CASE WHEN shelf IS NULL OR shelf = '' THEN 1 ELSE 0 END, shelf COLLATE NOCASE, name COLLATE NOCASE")
    fun observeAll(): Flow<List<CatalogItemEntity>>

    @Query("SELECT * FROM catalog")
    suspend fun getAll(): List<CatalogItemEntity>

    @Query("SELECT * FROM catalog WHERE id = :id")
    suspend fun get(id: String): CatalogItemEntity?

    @Query("SELECT * FROM catalog WHERE barcode = :barcode LIMIT 1")
    suspend fun findByBarcode(barcode: String): CatalogItemEntity?

    @Query("SELECT * FROM catalog WHERE internalCode = :code LIMIT 1")
    suspend fun findByInternalCode(code: String): CatalogItemEntity?

    @Query("SELECT COUNT(*) FROM catalog")
    fun observeCount(): Flow<Int>

    @Query("SELECT DISTINCT shelf FROM catalog WHERE shelf IS NOT NULL AND shelf != '' ORDER BY shelf COLLATE NOCASE")
    fun observeShelves(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: CatalogItemEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<CatalogItemEntity>)

    @Update
    suspend fun update(entity: CatalogItemEntity)

    @Query("UPDATE catalog SET timesScanned = timesScanned + 1, updatedAt = :now WHERE id = :id")
    suspend fun incrementUsage(id: String, now: Long)

    @Query("DELETE FROM catalog WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM catalog")
    suspend fun deleteAll()

    @Query("SELECT id FROM catalog")
    suspend fun getAllIds(): List<String>
}

data class GtinPriority(val gtin: String, val priority: Int)

@Dao
interface ReferenceDao {
    @Query("SELECT * FROM reference_products WHERE gtin = :gtin")
    suspend fun get(gtin: String): ReferenceProductEntity?

    @Query("SELECT gtin, priority FROM reference_products WHERE gtin IN (:gtins)")
    suspend fun priorities(gtins: List<String>): List<GtinPriority>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<ReferenceProductEntity>)

    @Query("DELETE FROM reference_products WHERE source = :source")
    suspend fun deleteSource(source: String)

    @Query("SELECT COUNT(*) FROM reference_products WHERE source = :source")
    suspend fun countSource(source: String): Int

    @Query("SELECT COUNT(*) FROM reference_products")
    fun observeTotal(): Flow<Int>

    @Query("SELECT COUNT(*) FROM reference_products")
    suspend fun total(): Int

    @Query("SELECT * FROM reference_sources ORDER BY importedAt DESC")
    fun observeSources(): Flow<List<ReferenceSourceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSource(source: ReferenceSourceEntity)

    @Query("DELETE FROM reference_sources WHERE source = :source")
    suspend fun deleteSourceInfo(source: String)
}

/** Opérations multi-tables devant rester atomiques. */
@Dao
abstract class TransactionDao {
    @Query("SELECT * FROM inventories WHERE id = :id")
    protected abstract suspend fun inventory(id: String): InventoryEntity?

    @Update
    protected abstract suspend fun updateInventory(entity: InventoryEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertProduct(entity: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertInventories(entities: List<InventoryEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertProducts(entities: List<ProductEntity>)

    @Query("DELETE FROM inventories")
    protected abstract suspend fun deleteAllInventories()

    @Query("DELETE FROM catalog")
    protected abstract suspend fun deleteCatalog()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertCatalog(entities: List<CatalogItemEntity>)

    @Query("UPDATE catalog SET timesScanned = timesScanned + 1, updatedAt = :now WHERE id = :id")
    protected abstract suspend fun incrementCatalogUsage(id: String, now: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertCatalogItem(entity: CatalogItemEntity)

    /**
     * Attribue le prochain numéro d'ordre de scan et insère le produit dans la même
     * transaction : deux scans ne peuvent jamais recevoir le même numéro, et un numéro
     * supprimé n'est jamais réattribué.
     *
     * @param build construit l'entité à partir du numéro d'ordre attribué.
     */
    @Transaction
    open suspend fun insertWithNextOrder(
        inventoryId: String,
        now: Long,
        newCatalogItem: CatalogItemEntity? = null,
        build: (Long) -> ProductEntity,
    ): ProductEntity {
        val inv = inventory(inventoryId) ?: error("Inventaire introuvable")
        val order = inv.lastScanOrder + 1
        // Fiche ajoutée à la base produits dans la même transaction que le produit.
        if (newCatalogItem != null) insertCatalogItem(newCatalogItem)
        val product = build(order)
        insertProduct(product)
        product.catalogId?.let { incrementCatalogUsage(it, now) }
        updateInventory(inv.copy(lastScanOrder = order, updatedAt = now))
        return product
    }

    /** Remplace toutes les données (restauration complète). */
    @Transaction
    open suspend fun replaceAll(
        inventories: List<InventoryEntity>,
        products: List<ProductEntity>,
        catalog: List<CatalogItemEntity>,
    ) {
        deleteAllInventories()
        deleteCatalog()
        insertCatalog(catalog)
        insertInventories(inventories)
        insertProducts(products)
    }

    /** Ajoute des données (fusion) ; échoue entièrement en cas de conflit d'identifiant. */
    @Transaction
    open suspend fun insertBatch(
        inventories: List<InventoryEntity>,
        products: List<ProductEntity>,
        catalog: List<CatalogItemEntity> = emptyList(),
    ) {
        insertCatalog(catalog)
        insertInventories(inventories)
        insertProducts(products)
    }
}
