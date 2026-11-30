package com.periscang20.app.ocr

import com.periscang20.app.domain.model.CatalogItem

/** Fiche de la base produits reconnue dans un texte OCR, avec un score de 0 à 1. */
data class CatalogMatch(val item: CatalogItem, val score: Double) {
    val percent: Int get() = (score * 100).toInt().coerceIn(0, 100)
}

/**
 * Rapproche le texte OCR d'une étiquette des fiches de la base produits.
 *
 * Le score combine :
 *  - la part des mots du nom de la fiche retrouvés dans le texte (70 %) ;
 *  - la ressemblance avec le texte de l'étiquette de référence (30 %).
 * Les dates, nombres, mots-outils et mentions réglementaires sont ignorés, et une
 * petite tolérance accepte les erreurs de lecture OCR (une lettre fausse sur un mot long).
 * Rien n'est inventé : une fiche n'est proposée que si le score dépasse le seuil, et
 * l'utilisateur la confirme toujours lors de la validation.
 */
object CatalogMatcher {
    /** Score à partir duquel un produit est considéré comme reconnu. */
    const val RECOGNIZED = 0.60

    /** Score minimal pour proposer une fiche parmi les suggestions. */
    const val SUGGESTED = 0.40

    /** Score à partir duquel une nouvelle fiche est probablement un doublon. */
    const val DUPLICATE = 0.85

    fun match(ocrText: String, items: List<CatalogItem>, limit: Int = 4): List<CatalogMatch> {
        val ocrTokens = tokens(ocrText)
        val normalizedOcr = LabelAnalyzer.normalize(ocrText)
        if (ocrTokens.isEmpty()) return emptyList()
        return items.asSequence()
            .map { CatalogMatch(it, score(ocrTokens, normalizedOcr, it)) }
            .filter { it.score >= SUGGESTED }
            .sortedByDescending { it.score }
            .take(limit)
            .toList()
    }

    /** Fiches dont le nom ressemble fortement à [name] (détection des doublons). */
    fun similarNames(name: String, items: List<CatalogItem>): List<CatalogMatch> {
        val a = tokens(name)
        if (a.isEmpty()) return emptyList()
        return items.map { item ->
            val b = tokens(item.name)
            val common = a.count { t -> b.any { similar(t, it) } }
            CatalogMatch(item, if (b.isEmpty()) 0.0 else common.toDouble() / maxOf(a.size, b.size))
        }.filter { it.score >= DUPLICATE }.sortedByDescending { it.score }
    }

    fun score(ocrTokens: Set<String>, normalizedOcr: String, item: CatalogItem): Double {
        val nameTokens = tokens(item.name)
        if (nameTokens.isEmpty()) return 0.0
        val nameKey = LabelAnalyzer.normalize(item.name).trim()
        if (nameKey.length >= 4 && normalizedOcr.contains(nameKey)) return 0.97

        val recall = nameTokens.count { t -> ocrTokens.any { similar(t, it) } }.toDouble() / nameTokens.size
        val refTokens = tokens(item.ocrText)
        if (refTokens.isEmpty()) return recall * 0.9
        val common = refTokens.count { t -> ocrTokens.any { similar(t, it) } }
        val union = refTokens.size + ocrTokens.size - common
        val jaccard = if (union == 0) 0.0 else common.toDouble() / union
        return 0.7 * recall + 0.3 * minOf(1.0, jaccard * 1.6)
    }

    /** Mots significatifs : sans accents, ≥ 3 lettres, hors dates, nombres et mentions courantes. */
    fun tokens(text: String): Set<String> =
        LabelAnalyzer.normalize(text)
            .split(Regex("[^a-z0-9]+"))
            .asSequence()
            .filter { it.length >= 3 }
            .filter { t -> t.count { it.isLetter() } >= 3 && t.count { it.isDigit() } <= 1 }
            .filter { it !in STOP_WORDS }
            .toSet()

    /** Égalité tolérante aux erreurs OCR (distance d'édition 1 pour ≥ 5 lettres, 2 pour ≥ 9). */
    fun similar(a: String, b: String): Boolean {
        if (a == b) return true
        val minLen = minOf(a.length, b.length)
        if (minLen < 5 || kotlin.math.abs(a.length - b.length) > 2) return false
        val max = if (minLen >= 9) 2 else 1
        return levenshtein(a, b, max) <= max
    }

    private fun levenshtein(a: String, b: String, limit: Int): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                rowMin = minOf(rowMin, cur[j])
            }
            if (rowMin > limit) return limit + 1
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    private val STOP_WORDS = setOf(
        "les", "des", "aux", "une", "pour", "avec", "sans", "par", "sur", "dans", "and", "the",
        "consommer", "jusqu", "jusque", "preference", "avant", "dlc", "ddm", "dluo", "lot", "poids", "net",
        "prix", "kilo", "eur", "euros", "date", "limite", "emballe", "conditionne", "fabrique", "conserver",
        "entre", "temperature", "maximum", "apres", "ouverture", "jours", "origine", "france", "ingredients",
        "valeurs", "nutritionnelles", "energie", "kcal", "use", "best", "before", "exp", "tel", "www", "com",
        "produit", "elabore", "transforme", "conditionnement", "fabrication", "piece", "pieces", "unite",
    )
}
