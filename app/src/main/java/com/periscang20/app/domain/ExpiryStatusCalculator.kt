package com.periscang20.app.domain

import com.periscang20.app.domain.model.ExpiryStatus
import com.periscang20.app.domain.model.Product
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Calcule l'état d'un produit à partir de sa DLC et de la date du jour (date réelle du
 * téléphone). La date de scan n'intervient jamais.
 *
 * @param nearDays nombre de jours définissant une « DLC proche » (par défaut 2) :
 *  une DLC comprise entre demain et aujourd'hui + nearDays est « proche ».
 */
object ExpiryStatusCalculator {
    fun status(expiry: LocalDate, today: LocalDate, nearDays: Int): ExpiryStatus {
        val days = ChronoUnit.DAYS.between(today, expiry)
        return when {
            days < 0 -> ExpiryStatus.EXPIRED
            days == 0L -> ExpiryStatus.TODAY
            days <= nearDays.coerceAtLeast(0) -> ExpiryStatus.SOON
            else -> ExpiryStatus.LATER
        }
    }

    fun status(product: Product, today: LocalDate, nearDays: Int): ExpiryStatus =
        status(product.expiryDate, today, nearDays)
}

/** Statistiques d'un inventaire, calculées sur la liste triée. */
data class InventoryStats(
    val total: Int,
    val distinctDates: Int,
    val expired: Int,
    val today: Int,
    val soon: Int,
    val later: Int,
    /** Nombre de produits par DLC, dans l'ordre croissant des dates. */
    val perDate: List<Pair<LocalDate, Int>>,
) {
    companion object {
        val EMPTY = InventoryStats(0, 0, 0, 0, 0, 0, emptyList())

        fun compute(products: List<Product>, today: LocalDate, nearDays: Int): InventoryStats {
            val sorted = ProductOrdering.sort(products)
            val statuses = sorted.map { ExpiryStatusCalculator.status(it, today, nearDays) }
            return InventoryStats(
                total = sorted.size,
                distinctDates = sorted.map { it.expiryDate }.distinct().size,
                expired = statuses.count { it == ExpiryStatus.EXPIRED },
                today = statuses.count { it == ExpiryStatus.TODAY },
                soon = statuses.count { it == ExpiryStatus.SOON },
                later = statuses.count { it == ExpiryStatus.LATER },
                perDate = ProductOrdering.groupByExpiry(sorted).map { it.first to it.second.size },
            )
        }
    }
}
