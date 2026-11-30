package com.periscang20.app.pdf

/**
 * Élément vertical du rapport (bloc de texte, en-tête de tableau, ligne de tableau…).
 *
 * @param group groupe de tableau auquel appartient l'élément (null = élément libre).
 * @param isHeader vrai pour l'en-tête d'un tableau : il est répété en haut de chaque
 *                 nouvelle page où le tableau continue.
 */
data class FlowItem(val height: Float, val group: String? = null, val isHeader: Boolean = false)

/** Une page planifiée : index des éléments, et en-têtes de groupe à redessiner en tête. */
data class PlannedPage(val items: List<Int>, val repeatedHeaders: List<String>)

/**
 * Pagination pure (testable sans Android) :
 *  - un élément n'est jamais coupé entre deux pages ;
 *  - l'en-tête d'un tableau est répété sur chaque page où le tableau continue ;
 *  - un en-tête n'est jamais laissé seul en bas de page (il suit sa première ligne).
 */
object PdfLayout {
    fun paginate(items: List<FlowItem>, pageHeight: Float, headerHeights: Map<String, Float>): List<PlannedPage> {
        require(pageHeight > 0f)
        val pages = mutableListOf<PlannedPage>()
        var current = mutableListOf<Int>()
        var repeated = mutableListOf<String>()
        var y = 0f

        fun newPage() {
            pages += PlannedPage(current, repeated)
            current = mutableListOf()
            repeated = mutableListOf()
            y = 0f
        }

        var i = 0
        while (i < items.size) {
            val item = items[i]
            // Un en-tête doit tenir avec la ligne qui le suit.
            val needed = if (item.isHeader && i + 1 < items.size && items[i + 1].group == item.group) {
                item.height + items[i + 1].height
            } else item.height
            val headerNeeded = if (current.isEmpty() && item.group != null && !item.isHeader) {
                headerHeights[item.group] ?: 0f
            } else 0f

            if (y + needed + headerNeeded > pageHeight && current.isNotEmpty()) {
                newPage()
                continue
            }
            if (current.isEmpty() && item.group != null && !item.isHeader && headerHeights.containsKey(item.group)) {
                repeated += item.group
                y += headerHeights.getValue(item.group)
            }
            current += i
            y += item.height
            i++
        }
        if (current.isNotEmpty() || pages.isEmpty()) pages += PlannedPage(current, repeated)
        return pages
    }
}
