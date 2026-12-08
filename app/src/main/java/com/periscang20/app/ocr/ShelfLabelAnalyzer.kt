package com.periscang20.app.ocr

/**
 * Lecture d'une étiquette de prix en rayon (étiquette de gondole) : la caméra ne retient que
 *  - le nom du produit,
 *  - le prix de vente,
 *  - le code-barres (lu par ML Kit Barcode, ou à défaut le numéro imprimé sous le code),
 *  - le code d'identification interne s'il est présent (« Réf. », « Code », « Art. »…).
 * Aucune date n'est lue : une étiquette de prix ne porte pas de DLC (une date imprimée
 * serait une date de promotion ou d'édition).
 */
data class ShelfLabel(
    val name: String?,
    val nameCandidates: List<String>,
    /** Prix de vente en centimes. */
    val priceCents: Long?,
    /** Prix à l'unité de mesure tel qu'imprimé (ex. « 12,45 €/kg »), si présent. */
    val unitPrice: String?,
    val barcode: String?,
    val internalCode: String?,
    val ocrText: String,
) {
    val hasText: Boolean get() = ocrText.isNotBlank()
}

class ShelfLabelAnalyzer(
    /** Noms à ne jamais prendre pour un nom de produit (rayons de la base). */
    private val excludedNames: () -> Collection<String> = { emptyList() },
) {
    private val names = LabelAnalyzer({ java.time.LocalDate.now() }, excludedNames)

    /**
     * @param ocrText texte OCR ordonné de l'étiquette
     * @param lineHeights hauteur de chaque ligne (le prix et le nom sont souvent les plus gros)
     * @param scannedBarcodes codes-barres décodés par ML Kit sur la même image
     */
    fun analyze(ocrText: String, lineHeights: List<Int>? = null, scannedBarcodes: List<String> = emptyList()): ShelfLabel {
        val text = ocrText.replace("\r", "").trim()
        val lines = text.split('\n').map { it.trim() }
        val heights = lineHeights?.takeIf { it.size == lines.size }

        val barcode = scannedBarcodes.map { it.trim() }.firstOrNull { Ean.isValid(it) }
            ?: scannedBarcodes.map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?: barcodeFromText(text)
        val internalCode = internalCode(lines, barcode)
        val (price, unitPrice) = prices(lines, heights)

        // Nom : on retire les lignes de prix, de code et le numéro du code-barres avant l'analyse.
        val nameSource = lines.mapIndexed { i, l ->
            val n = LabelAnalyzer.normalize(l)
            when {
                UNIT_PRICE_HINT.containsMatchIn(n) -> ""
                CODE_LINE.containsMatchIn(n) -> ""
                PRICE.containsMatchIn(l) && l.count { it.isLetter() } < 4 -> ""
                l.filter { it.isDigit() }.length >= 8 && l.count { it.isLetter() } < 3 -> ""
                else -> l
            } to (heights?.get(i) ?: 0)
        }
        val analysis = names.analyze(nameSource.joinToString("\n") { it.first }, heights?.let { nameSource.map { it.second } })
        return ShelfLabel(
            name = analysis.productName,
            nameCandidates = analysis.nameCandidates,
            priceCents = price,
            unitPrice = unitPrice,
            barcode = barcode,
            internalCode = internalCode,
            ocrText = text,
        )
    }

    /** Numéro EAN imprimé en clair sous le code-barres (13 ou 8 chiffres, clé de contrôle valide). */
    private fun barcodeFromText(text: String): String? {
        val compact = text.replace(Regex("(?<=\\d)[ .-](?=\\d)"), "")
        return Regex("(?<!\\d)(\\d{13}|\\d{8})(?!\\d)").findAll(compact).map { it.value }.firstOrNull { Ean.isValid(it) }
    }

    private fun internalCode(lines: List<String>, barcode: String?): String? {
        for (l in lines) {
            val m = CODE_VALUE.find(LabelAnalyzer.normalize(l)) ?: continue
            val v = m.groupValues[1].uppercase().trim('.', ':', '-', '/')
            if (v.length >= 3 && v.any { it.isDigit() } && v != barcode) return v
        }
        return null
    }

    /** Prix de vente (le plus grand prix sans unité) et prix à l'unité (« /kg », « le litre »…). */
    private fun prices(lines: List<String>, heights: List<Int>?): Pair<Long?, String?> {
        data class Found(val cents: Long, val height: Int, val unit: Boolean, val raw: String)
        val found = mutableListOf<Found>()
        lines.forEachIndexed { i, l ->
            val norm = LabelAnalyzer.normalize(l)
            val unit = UNIT_PRICE_HINT.containsMatchIn(norm)
            PRICE.findAll(l).forEach { m ->
                val euros = m.groupValues[1].ifEmpty { m.groupValues[4] }
                val cents = m.groupValues[2].ifEmpty { m.groupValues[5] }
                val value = euros.toLongOrNull()?.let { e -> e * 100 + (cents.padEnd(2, '0').take(2).toLongOrNull() ?: 0) }
                if (value != null && value in 1..999_999) found += Found(value, heights?.get(i) ?: 0, unit, l.trim())
            }
        }
        val sale = found.filter { !it.unit }.maxWithOrNull(compareBy<Found>({ it.height }, { it.cents }))
        val unitPrice = found.firstOrNull { it.unit }?.raw?.replace(Regex("\\s+"), " ")
        return sale?.cents to unitPrice
    }

    companion object {
        /**
         * Prix : « 2,99 € », « 2.99€ », « € 2,99 », « 2€99 », « 12,45 €/kg ».
         * Groupes 1-2 : forme décimale ; groupes 4-5 : forme « 2€99 ».
         */
        private val PRICE = Regex("(?<![\\d,.])(\\d{1,4})[,.](\\d{2})(?!\\d)\\s?(€|eur)?|(?<!\\d)(\\d{1,4})\\s?€\\s?(\\d{2})(?!\\d)", RegexOption.IGNORE_CASE)
        private val UNIT_PRICE_HINT = Regex("(/|le |la |l')\\s?(kg|kilo|litre|l\\b|100 ?g|100 ?ml|piece|unite)|prix au (kg|litre|kilo)|au kg")
        private val CODE_VALUE = Regex("(?<![a-z])(?:reference|ref|code article|code interne|code produit|code|article|art|id|plu|sku|n° article)\\s*[.:#n°o]*\\s*([a-z0-9][a-z0-9\\-/.]{2,15})")
        private val CODE_LINE = Regex("(?<![a-z])(reference|ref|code|article|art|plu|sku)\\b\\s*[.:#]?\\s*[a-z]*\\s*[.:#]?\\s*\\d")
    }
}

/** Codes EAN/UPC : validation de la clé de contrôle. */
object Ean {
    /**
     * Normalise un code produit pour la base de référence : chiffres seuls, UPC-A (12) → EAN-13,
     * GTIN-14 commençant par 0 → EAN-13. Les autres codes (internes) sont conservés tels quels.
     */
    fun normalize(code: String): String {
        val compact = code.filter { !it.isWhitespace() }
        val d = compact.filter { it.isDigit() }
        if (d.length != compact.length) return code.trim()
        return when {
            d.length == 12 -> "0$d"
            d.length == 14 && d.startsWith("0") -> d.substring(1)
            else -> d
        }
    }

    fun isValid(code: String): Boolean {
        if (!code.all { it.isDigit() } || code.length !in setOf(8, 12, 13, 14)) return false
        val digits = code.map { it - '0' }
        val body = digits.dropLast(1)
        // Pondération 3/1 en partant du chiffre le plus proche de la clé.
        val sum = body.reversed().mapIndexed { i, d -> if (i % 2 == 0) d * 3 else d }.sum()
        return (10 - sum % 10) % 10 == digits.last()
    }
}
