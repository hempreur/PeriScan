package com.fresh7.app.domain.model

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
)
