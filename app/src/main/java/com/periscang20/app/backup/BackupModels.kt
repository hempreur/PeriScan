package com.periscang20.app.backup

import kotlinx.serialization.Serializable

/**
 * Format de sauvegarde PeriScanG20 (JSON). Les dates DLC/période sont au format ISO
 * AAAA-MM-JJ, les horodatages au format ISO-8601 UTC.
 *
 * Historique des versions de schéma :
 *  - 1 : version initiale.
 */
@Serializable
data class BackupFile(
    val schemaVersion: Int,
    val app: String = "PeriScanG20",
    val appVersion: String = "",
    val exportedAt: String,
    val inventories: List<BackupInventory>,
    /** Base produits (étiquettes de référence). Absente des anciennes sauvegardes. */
    val catalog: List<BackupCatalogItem> = emptyList(),
)

@Serializable
data class BackupCatalogItem(
    val id: String,
    val name: String,
    val ocrText: String = "",
    val shelf: String? = null,
    val defaultDateType: String = "DLC",
    val photo: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val timesScanned: Int = 0,
    val barcode: String? = null,
    val internalCode: String? = null,
    val priceCents: Long? = null,
    val unitPrice: String? = null,
)

@Serializable
data class BackupInventory(
    val id: String,
    val name: String,
    val createdAt: String,
    val periodStart: String,
    val periodEnd: String,
    val updatedAt: String,
    val state: String,
    val archived: Boolean = false,
    val lastScanOrder: Long,
    val products: List<BackupProduct>,
)

@Serializable
data class BackupProduct(
    val id: String,
    val name: String,
    val ocrText: String = "",
    val expiryDate: String,
    val dateType: String = "UNKNOWN",
    val scannedAt: String,
    val scanOrder: Long,
    /** Chemin de la photo dans l'archive (ex. photos/<inv>/<id>.jpg), si incluse. */
    val photo: String? = null,
    val comment: String? = null,
    val handling: String = "TO_CHECK",
    val createdAt: String,
    val updatedAt: String,
    val catalogId: String? = null,
    val shelf: String? = null,
    val barcode: String? = null,
    val internalCode: String? = null,
    val priceCents: Long? = null,
)

enum class ImportMode { MERGE, REPLACE }

/** Résultat de la lecture/vérification d'une sauvegarde, avant toute écriture en base. */
data class BackupPreview(
    val file: BackupFile,
    val errors: List<String>,
    val warnings: List<String>,
    val inventoryCount: Int,
    val productCount: Int,
    val photoCount: Int,
    val catalogCount: Int = 0,
    /** Inventaires déjà présents sur ce téléphone (même identifiant). */
    val conflictingInventoryIds: Set<String>,
    internal val extractedDir: java.io.File?,
) {
    val isValid: Boolean get() = errors.isEmpty()
}

data class ImportResult(
    val importedInventories: Int,
    val importedProducts: Int,
    val skippedInventories: Int,
    val importedPhotos: Int,
    val importedCatalogItems: Int = 0,
)
