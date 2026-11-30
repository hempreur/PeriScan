package com.periscang20.app.domain.model

import java.time.Instant
import java.time.LocalDate

/** État d'un inventaire. */
enum class InventoryState { IN_PROGRESS, COMPLETED }

/**
 * Inventaire : un ensemble indépendant de produits associé à une période de gestion.
 * La période sert de plage de travail ; elle ne bloque jamais l'enregistrement
 * d'une DLC extérieure.
 */
data class Inventory(
    val id: String,
    val name: String,
    val createdAt: Instant,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val updatedAt: Instant,
    val state: InventoryState,
    val archived: Boolean,
    /** Dernier numéro d'ordre de scan attribué (jamais réutilisé). */
    val lastScanOrder: Long,
) {
    val isCompleted: Boolean get() = state == InventoryState.COMPLETED
    fun contains(date: LocalDate): Boolean = !date.isBefore(periodStart) && !date.isAfter(periodEnd)
}

/** Type de date lue sur l'étiquette. */
enum class DateType(val label: String) {
    DLC("DLC"),
    DDM("DDM"),
    FABRICATION("Fabrication"),
    PACKAGING("Conditionnement"),
    UNKNOWN("Non identifié");
}

/** État de traitement du produit, choisi par l'utilisateur. */
enum class Handling(val label: String) {
    TO_CHECK("À traiter"),
    CHECKED("Contrôlé"),
    REMOVED("Retiré");
}

/** État calculé à partir de la DLC et de la date réelle du téléphone. */
enum class ExpiryStatus(val label: String) {
    EXPIRED("DLC dépassée"),
    TODAY("DLC aujourd'hui"),
    SOON("DLC proche"),
    LATER("DLC éloignée");
}

data class Product(
    val id: String,
    val inventoryId: String,
    val name: String,
    val ocrText: String,
    val expiryDate: LocalDate,
    val dateType: DateType,
    val scannedAt: Instant,
    val scanOrder: Long,
    val photoPath: String?,
    val comment: String?,
    val handling: Handling,
    val createdAt: Instant,
    val updatedAt: Instant,
    /** Fiche de la base produits à laquelle ce scan est rattaché (si reconnu ou ajouté). */
    val catalogId: String? = null,
    /** Rayon / emplacement (repris de la base produits, modifiable). */
    val shelf: String? = null,
    /** Code-barres de l'étiquette de prix (EAN). */
    val barcode: String? = null,
    /** Code d'identification interne imprimé sur l'étiquette, s'il existe. */
    val internalCode: String? = null,
    /** Prix de vente relevé sur l'étiquette, en centimes. */
    val priceCents: Long? = null,
)

/**
 * Fiche de la base produits : une étiquette de référence relevée en rayon. Elle permet
 * de reconnaître le produit lors des scans de gestion des DLC.
 */
data class CatalogItem(
    val id: String,
    val name: String,
    /** Texte OCR de l'étiquette de référence (sert à la reconnaissance). */
    val ocrText: String,
    val shelf: String?,
    val defaultDateType: DateType,
    val photoPath: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    /** Nombre de scans de gestion rattachés à cette fiche. */
    val timesScanned: Int,
    /** Code-barres de l'étiquette de prix (identifiant principal pour la reconnaissance). */
    val barcode: String? = null,
    val internalCode: String? = null,
    /** Prix de vente en centimes. */
    val priceCents: Long? = null,
    /** Prix à l'unité de mesure tel qu'imprimé (ex. « 12,45 €/kg »). */
    val unitPrice: String? = null,
)

/** Données saisies/validées avant création d'un produit. */
data class NewProduct(
    val name: String,
    val ocrText: String,
    val expiryDate: LocalDate,
    val dateType: DateType,
    val scannedAt: Instant,
    val photoPath: String?,
    val comment: String?,
    val catalogId: String? = null,
    val shelf: String? = null,
    val barcode: String? = null,
    val internalCode: String? = null,
    val priceCents: Long? = null,
)
