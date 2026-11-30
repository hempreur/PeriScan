package com.fresh7.app.data.db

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
    ],
    indices = [
        Index("inventoryId"),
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
)
