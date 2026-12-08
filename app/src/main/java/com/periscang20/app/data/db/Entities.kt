package com.periscang20.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Inventaire. Les dates de période sont stockées en jours depuis l'epoch (LocalDate, sans
 * fuseau horaire) ; les horodatages en millisecondes UTC (Instant).
 */
@Entity(
    tableName = "inventories",
    indices = [Index("archived"), Index("updatedAt")],
)
data class InventoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val periodStart: Long,
    val periodEnd: Long,
    val updatedAt: Long,
    val state: String,
    val archived: Boolean,
    /** Compteur croissant propre à l'inventaire : dernier numéro d'ordre de scan attribué. */
    val lastScanOrder: Long,
)

/**
 * Produit scanné. Chaque scan crée une ligne indépendante (aucune fusion).
 * La photo est un fichier local ; seul son chemin relatif est stocké.
 */
@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(
            entity = InventoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["inventoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CatalogItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["catalogId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index("inventoryId"),
        Index("catalogId"),
        Index(value = ["inventoryId", "expiryDate", "scanOrder"]),
        Index(value = ["inventoryId", "scanOrder"], unique = true),
    ],
)
data class ProductEntity(
    @PrimaryKey val id: String,
    val inventoryId: String,
    val name: String,
    val ocrText: String,
    /** DLC validée (jours depuis l'epoch). */
    val expiryDate: Long,
    val dateType: String,
    /** Date et heure du scan (ms UTC). */
    val scannedAt: Long,
    val scanOrder: Long,
    val photoPath: String?,
    val comment: String?,
    val handling: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long,
    val catalogId: String? = null,
    val shelf: String? = null,
    val barcode: String? = null,
    val internalCode: String? = null,
    val priceCents: Long? = null,
)

/**
 * Base produits : étiquettes de référence relevées en rayon (une fiche par produit).
 * [nameKey] est le nom normalisé (minuscules, sans accents) pour la recherche et les doublons.
 */
@Entity(
    tableName = "catalog",
    indices = [Index("nameKey"), Index("shelf"), Index("barcode"), Index("internalCode")],
)
data class CatalogItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val nameKey: String,
    val ocrText: String,
    val shelf: String?,
    val defaultDateType: String,
    val photoPath: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val timesScanned: Int,
    val barcode: String? = null,
    val internalCode: String? = null,
    val priceCents: Long? = null,
    val unitPrice: String? = null,
)

/**
 * Base de référence des produits (code-barres → nom, marque, quantité). Une seule ligne par
 * code-barres (GTIN normalisé) : en cas de doublon entre sources, la source de plus haute
 * priorité l'emporte (magasin > fichier GS1 > Open Food Facts).
 */
@Entity(tableName = "reference_products", indices = [Index("source")])
data class ReferenceProductEntity(
    @PrimaryKey val gtin: String,
    val name: String,
    val brand: String?,
    val quantity: String?,
    val category: String?,
    val source: String,
    val priority: Int,
    val updatedAt: Long,
)

/** Sources chargées dans la base de référence (version, nombre de produits, date). */
@Entity(tableName = "reference_sources")
data class ReferenceSourceEntity(
    @PrimaryKey val source: String,
    val label: String,
    val version: String,
    val count: Int,
    val importedAt: Long,
)
