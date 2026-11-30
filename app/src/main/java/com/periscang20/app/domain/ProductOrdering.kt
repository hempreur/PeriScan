package com.periscang20.app.domain

import com.periscang20.app.domain.model.Product
import java.time.LocalDate

/**
 * Règle de tri unique de PeriScanG20, utilisée partout (écran, statistiques, PDF, exports) :
 *  1. DLC croissante ;
 *  2. à DLC égale, ordre de scan croissant (ordre initial de saisie).
 *
 * La base de données applique le même ordre (ORDER BY expiryDate, scanOrder) ;
 * ce comparateur garantit le même résultat pour toute liste construite en mémoire.
 */
object ProductOrdering {
    val comparator: Comparator<Product> =
        compareBy<Product> { it.expiryDate }.thenBy { it.scanOrder }

    fun sort(products: List<Product>): List<Product> = products.sortedWith(comparator)

    /** Regroupe par DLC en conservant l'ordre de tri dans chaque groupe. */
    fun groupByExpiry(products: List<Product>): List<Pair<LocalDate, List<Product>>> =
        sort(products).groupBy { it.expiryDate }.toList()
}
