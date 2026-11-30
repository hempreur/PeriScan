package com.periscang20.app.ocr

import com.periscang20.app.domain.model.DateType
import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate

/** Date trouvée dans le texte OCR, avec le type déduit des mots-clés voisins. */
data class DateCandidate(
    val date: LocalDate,
    val type: DateType,
    /** Texte exact tel que lu par l'OCR (ex. « O5/12/2O26 »). */
    val rawText: String,
    val lineIndex: Int,
    /** Mot-clé ayant permis d'identifier le type, s'il existe. */
    val keyword: String?,
)

/** Résultat de l'analyse d'une étiquette. Rien n'est inventé : tout provient du texte OCR. */
data class LabelAnalysis(
    val ocrText: String,
    /** Nom probable du produit (ligne de l'étiquette), ou null si rien de fiable. */
    val productName: String?,
    /** Autres lignes pouvant être le nom (choix en un geste), la meilleure en premier. */
    val nameCandidates: List<String> = emptyList(),
    /** Toutes les dates valides trouvées, dans l'ordre de lecture. */
    val candidates: List<DateCandidate>,
    /** DLC/DDM proposée, uniquement si un mot-clé l'identifie sans ambiguïté. */
    val proposed: DateCandidate?,
    /** Vrai si plusieurs dates sont possibles et que l'utilisateur doit choisir. */
    val ambiguous: Boolean,
    /** Numéros de lot détectés (informatif, jamais utilisés comme date). */
    val lotNumbers: List<String>,
    /** Fragments ressemblant à des dates mais invalides (ex. 31/02/2026). */
    val invalidDates: List<String>,
) {
    val hasText: Boolean get() = ocrText.isNotBlank()
}

/**
 * Analyse le texte OCR d'une étiquette de produit périssable.
 *
 * Principes (cahier des charges §5) :
 *  - la première date trouvée n'est JAMAIS considérée automatiquement comme une DLC ;
 *  - le type d'une date est déduit du mot-clé le plus proche qui la précède
 *    (même ligne, sinon ligne précédente) ;
 *  - une date n'est proposée que si elle est identifiée sans ambiguïté par un mot-clé
 *    DLC (ou, à défaut, DDM) ; sinon l'utilisateur doit choisir ;
 *  - les confusions OCR classiques (O/0, I/1, S/5, B/8…) sont corrigées uniquement
 *    à l'intérieur des fragments ayant la forme d'une date.
 */
class LabelAnalyzer(
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    /** Noms à ne jamais prendre pour un nom de produit (ex. rayons de la base produits). */
    private val excludedNames: () -> Collection<String> = { emptyList() },
) {

    fun analyze(rawText: String, lineHeights: List<Int>? = null): LabelAnalysis {
        val text = rawText.replace("\r", "")
        val lines = text.split('\n').map { it.trim() }
        val candidates = mutableListOf<DateCandidate>()
        val invalid = mutableListOf<String>()
        val lots = mutableListOf<String>()
        val dateLines = mutableSetOf<Int>()

        lines.forEachIndexed { index, line ->
            if (line.isBlank()) return@forEachIndexed
            val norm = normalize(line)
            LOT_REGEX.findAll(norm).forEach { m ->
                val value = m.groupValues[1].trim('.', ':', '-', '/')
                if (value.length >= 2 && value.any { it.isDigit() }) lots += value.uppercase()
            }
            for (match in findDates(line)) {
                dateLines += index
                val date = match.date
                if (date == null) {
                    invalid += match.raw
                    continue
                }
                val before = normalize(line.substring(0, match.start))
                val after = normalize(line.substring(match.end))
                // Un fragment immédiatement précédé de « lot » est un numéro de lot, pas une date.
                if (LOT_RIGHT_BEFORE.containsMatchIn(before)) {
                    lots += match.raw
                    continue
                }
                var kw = nearestKeyword(before)
                if (kw == null && index > 0) {
                    // Mot-clé sur la ligne précédente (ex. « À consommer jusqu'au : » puis la date)
                    val prev = lines[index - 1]
                    if (findDates(prev).isEmpty()) kw = nearestKeyword(normalize(prev))
                }
                if (kw == null) kw = firstKeyword(after)
                candidates += DateCandidate(
                    date = date,
                    type = kw?.second ?: DateType.UNKNOWN,
                    rawText = match.raw,
                    lineIndex = index,
                    keyword = kw?.first,
                )
            }
        }

        val names = extractNames(lines, dateLines, lineHeights?.takeIf { it.size == lines.size })
        val dlcDates = candidates.filter { it.type == DateType.DLC }.distinctBy { it.date }
        val ddmDates = candidates.filter { it.type == DateType.DDM }.distinctBy { it.date }
        val unknown = candidates.filter { it.type == DateType.UNKNOWN }.distinctBy { it.date }

        val proposed: DateCandidate?
        val ambiguous: Boolean
        when {
            dlcDates.size == 1 -> { proposed = dlcDates.first(); ambiguous = false }
            dlcDates.size > 1 -> { proposed = null; ambiguous = true }
            ddmDates.size == 1 -> { proposed = ddmDates.first(); ambiguous = false }
            ddmDates.size > 1 -> { proposed = null; ambiguous = true }
            // Dates sans mot-clé : jamais choisies automatiquement.
            unknown.isNotEmpty() -> { proposed = null; ambiguous = true }
            else -> { proposed = null; ambiguous = false }
        }

        return LabelAnalysis(
            ocrText = text.trim(),
            productName = names.firstOrNull(),
            nameCandidates = names,
            candidates = candidates,
            proposed = proposed,
            ambiguous = ambiguous,
            lotNumbers = lots.distinct(),
            invalidDates = invalid.distinct(),
        )
    }

    // ---------------------------------------------------------------- Dates

    internal data class RawDate(val start: Int, val end: Int, val raw: String, val date: LocalDate?)

    internal fun findDates(line: String): List<RawDate> {
        val found = mutableListOf<RawDate>()
        fun overlaps(r: IntRange) = found.any { it.start <= r.last && r.first < it.end }

        // AAAA-MM-JJ (année en premier)
        YMD.findAll(line).forEach { m ->
            if (overlaps(m.range)) return@forEach
            val y = digits(m.groupValues[1]); val mo = digits(m.groupValues[2]); val d = digits(m.groupValues[3])
            found += RawDate(m.range.first, m.range.last + 1, m.value.trim(), build(y, mo, d, fourDigitYear = true))
        }
        // JJ/MM/AAAA, JJ-MM-AAAA, JJ.MM.AAAA, JJ/MM/AA
        DMY.findAll(line).forEach { m ->
            if (overlaps(m.range)) return@forEach
            val d = digits(m.groupValues[1]); val mo = digits(m.groupValues[2]); val yRaw = digits(m.groupValues[3])
            found += RawDate(m.range.first, m.range.last + 1, m.value.trim(), build(yRaw, mo, d, fourDigitYear = yRaw.length == 4))
        }
        // JJ MOIS AAAA (ex. 05 DÉC 2026)
        val norm = stripAccents(line)
        DMONTHY.findAll(norm).forEach { m ->
            if (overlaps(m.range)) return@forEach
            val month = monthOf(m.groupValues[2].lowercase()) ?: return@forEach
            val d = digits(m.groupValues[1]); val yRaw = digits(m.groupValues[3])
            found += RawDate(
                m.range.first, m.range.last + 1,
                line.substring(m.range.first.coerceAtMost(line.length), (m.range.last + 1).coerceAtMost(line.length)).trim(),
                build(yRaw, month.toString(), d, fourDigitYear = yRaw.length == 4),
            )
        }
        return found.sortedBy { it.start }
    }

    private fun build(year: String, month: String, day: String, fourDigitYear: Boolean): LocalDate? {
        val m = month.toIntOrNull() ?: return null
        val d = day.toIntOrNull() ?: return null
        val yv = year.toIntOrNull() ?: return null
        val today = todayProvider()
        val date = try {
            LocalDate.of(if (fourDigitYear) yv else 2000 + yv, m, d)
        } catch (e: DateTimeException) {
            return null
        }
        return if (fourDigitYear) {
            if (date.year in 2000..2099) date else null
        } else {
            // Année sur deux chiffres : acceptée seulement si l'interprétation 20AA est plausible.
            if (date.isAfter(today.minusYears(3)) && date.isBefore(today.plusYears(6))) date else null
        }
    }

    private fun digits(s: String): String = buildString {
        for (c in s) when (c) {
            'O', 'o', 'Q', 'D' -> append('0')
            'I', 'l', '|', 'i' -> append('1')
            'S', 's' -> append('5')
            'B' -> append('8')
            'Z', 'z' -> append('2')
            in '0'..'9' -> append(c)
            else -> {}
        }
    }

    private fun monthOf(token: String): Int? = MONTHS.entries.firstOrNull { token.startsWith(it.key) }?.value

    // ------------------------------------------------------------- Mots-clés

    private fun nearestKeyword(textBefore: String): Pair<String, DateType>? {
        var best: Pair<String, DateType>? = null
        var bestEnd = -1
        for ((kw, type) in KEYWORDS) {
            val idx = textBefore.lastIndexOf(kw)
            if (idx < 0) continue
            if (kw.length <= 4 && !isWord(textBefore, idx, kw.length)) continue
            val end = idx + kw.length
            // À position égale, le mot-clé le plus long (le plus spécifique) l'emporte.
            if (end > bestEnd || (end == bestEnd && kw.length > (best?.first?.length ?: 0))) {
                best = kw to type; bestEnd = end
            }
        }
        return best
    }

    private fun firstKeyword(textAfter: String): Pair<String, DateType>? {
        var best: Pair<String, DateType>? = null
        var bestIdx = Int.MAX_VALUE
        for ((kw, type) in KEYWORDS) {
            val idx = textAfter.indexOf(kw)
            if (idx < 0 || idx > 12) continue
            if (kw.length <= 4 && !isWord(textAfter, idx, kw.length)) continue
            if (idx < bestIdx) { best = kw to type; bestIdx = idx }
        }
        return best
    }

    private fun isWord(s: String, idx: Int, len: Int): Boolean {
        val before = if (idx == 0) ' ' else s[idx - 1]
        val after = if (idx + len >= s.length) ' ' else s[idx + len]
        return !before.isLetter() && !after.isLetter()
    }

    // ------------------------------------------------------------------ Nom

    /**
     * Lignes pouvant être le nom du produit, de la plus probable à la moins probable.
     *  - les poids, prix et contenances sont retirés de la ligne (et non plus éliminatoires) ;
     *  - une ligne commençant par une mention réglementaire (lot, DLC, poids net…) est ignorée,
     *    une mention placée après le nom est coupée ;
     *  - les intitulés de rayon (poissonnerie, boucherie…) et les rayons de la base sont exclus ;
     *  - les lignes de plusieurs mots sont favorisées ; la casse n'avantage plus les titres.
     */
    private fun extractNames(lines: List<String>, dateLines: Set<Int>, heights: List<Int>?): List<String> {
        // Hauteur de référence : médiane des lignes de texte (la police du nom est souvent plus grande).
        val refHeight = heights?.filter { it > 0 }?.sorted()?.let { if (it.isEmpty()) null else it[it.size / 2] }
        val excluded = excludedNames().map { normalize(it).trim() }.filter { it.isNotEmpty() }.toSet()
        val scored = mutableListOf<Pair<String, Double>>()
        lines.forEachIndexed { i, line ->
            if (i in dateLines) return@forEachIndexed
            var cleaned = line.replace(Regex("\\s+"), " ").trim()
            // Coupe la ligne avant une éventuelle mention réglementaire placée après le nom.
            NAME_EXCLUDE.find(normalize(cleaned))?.let { m ->
                if (m.range.first < 4) return@forEachIndexed
                cleaned = cleaned.substring(0, m.range.first.coerceAtMost(cleaned.length))
            }
            cleaned = cleaned.replace(WEIGHT_PRICE, " ").replace(Regex("\\s+"), " ")
                .trim().trim('-', '*', '.', ':', '|', '_', '•', ',', '/', '(', ')').trim()
            if (cleaned.length < 3) return@forEachIndexed
            val norm = normalize(cleaned).trim()
            if (DEPARTMENT.matches(norm) || norm in excluded) return@forEachIndexed
            val letters = cleaned.count { it.isLetter() }
            val digitsCount = cleaned.count { it.isDigit() }
            if (letters < 3 || digitsCount > letters / 2) return@forEachIndexed
            val words = cleaned.split(' ').count { w -> w.count { it.isLetter() } >= 2 }
            val upperRatio = cleaned.count { it.isUpperCase() }.toDouble() / letters
            val sizeBonus = if (heights != null && refHeight != null && refHeight > 0) {
                ((heights[i].toDouble() / refHeight - 1.0) * 10.0).coerceIn(-4.0, 10.0)
            } else 0.0
            val score = letters.coerceAtMost(24) * 0.5 + (if (words >= 2) 6.0 else -4.0) + upperRatio * 2 - i * 3.0 + sizeBonus
            scored += cleaned to score
        }
        return scored.sortedByDescending { it.second }.map { it.first }
            .distinctBy { normalize(it).trim() }
            .take(5)
    }

    companion object {
        private const val C = "[0-9OoQDIl|SsBZz]"
        private val YMD = Regex("(?<![0-9])((?:19|20)[0-9]{2})\\s?[-./]\\s?($C{1,2})\\s?[-./]\\s?($C{1,2})(?![0-9])")
        private val DMY = Regex("(?<![0-9])($C{1,2})\\s?[-./]\\s?($C{1,2})\\s?[-./]\\s?($C{4}|$C{2})(?![0-9])")
        private val DMONTHY = Regex(
            "(?<![0-9])([0-9]{1,2})\\s?[-./ ]?\\s?(janv|fevr|fev|mars|mar|avr|mai|juin|juil|aout|sept|sep|oct|nov|dec|jan|feb|apr|may|jun|jul|aug)[a-z]*\\.?\\s?[-./ ]?\\s?([0-9]{4}|[0-9]{2})(?![0-9])",
            RegexOption.IGNORE_CASE,
        )
        private val MONTHS = linkedMapOf(
            "janv" to 1, "jan" to 1, "fevr" to 2, "fev" to 2, "feb" to 2, "mars" to 3, "mar" to 3,
            "avr" to 4, "apr" to 4, "mai" to 5, "may" to 5, "juin" to 6, "jun" to 6, "juil" to 7, "jul" to 7,
            "aout" to 8, "aug" to 8, "sept" to 9, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
        )

        private val LOT_REGEX = Regex("(?<![a-z])lot\\s*(?:n[°o]?)?\\s*[:.#]?\\s*([a-z0-9][a-z0-9\\-/.]{1,20})")
        private val LOT_RIGHT_BEFORE = Regex("(?<![a-z])(lot|l)\\s*(n[°o]?)?\\s*[:.#]?\\s*$")

        /** Mots-clés normalisés (minuscules, sans accents). */
        private val KEYWORDS: List<Pair<String, DateType>> = listOf(
            // DDM (à tester avec les DLC : « à consommer de préférence » contient « a consommer »)
            "a consommer de preference" to DateType.DDM,
            "de preference avant" to DateType.DDM,
            "de preference" to DateType.DDM,
            "ddm" to DateType.DDM,
            "dluo" to DateType.DDM,
            "best before" to DateType.DDM,
            "bbe" to DateType.DDM,
            "mhd" to DateType.DDM,
            // DLC
            "a consommer jusqu" to DateType.DLC,
            "consommer jusqu" to DateType.DLC,
            "a consommer avant" to DateType.DLC,
            "jusqu'au" to DateType.DLC,
            "jusqu au" to DateType.DLC,
            "date limite" to DateType.DLC,
            "dlc" to DateType.DLC,
            "use by" to DateType.DLC,
            "a cons" to DateType.DLC,
            "exp" to DateType.DLC,
            // Fabrication
            "date de fabrication" to DateType.FABRICATION,
            "fabrique le" to DateType.FABRICATION,
            "fabrication" to DateType.FABRICATION,
            "fabr" to DateType.FABRICATION,
            "fab" to DateType.FABRICATION,
            "production" to DateType.FABRICATION,
            "produit le" to DateType.FABRICATION,
            "prod" to DateType.FABRICATION,
            "abattu" to DateType.FABRICATION,
            "abattage" to DateType.FABRICATION,
            "mfg" to DateType.FABRICATION,
            // Conditionnement
            "date d'emballage" to DateType.PACKAGING,
            "date de conditionnement" to DateType.PACKAGING,
            "conditionne le" to DateType.PACKAGING,
            "conditionnement" to DateType.PACKAGING,
            "conditionne" to DateType.PACKAGING,
            "emballe le" to DateType.PACKAGING,
            "emballe" to DateType.PACKAGING,
            "cond" to DateType.PACKAGING,
            "packed" to DateType.PACKAGING,
            "pack" to DateType.PACKAGING,
            "emb le" to DateType.PACKAGING,
        )

        private val NAME_EXCLUDE = Regex(
            "\\b(consommer|preference|dlc|ddm|dluo|lot|poids|net|prix|ingredients?|conserver|temperature|" +
                "fabrique|emballe|conditionne|origine|valeurs?|energetique|kcal|kj|tel|www|http|code|ean|eur|" +
                "date|exp|best before|use by)\\b|€",
        )
        /** Poids, contenances et prix à retirer d'une ligne de nom (« 240 g », « 12,90 €/kg »…). */
        private val WEIGHT_PRICE = Regex(
            "\\b[0-9]+(?:[,.][0-9]+)?\\s?(?:kg|g|gr|grs|ml|cl|l|%)(?![a-zA-Z])|[0-9]+[,.][0-9]{2}\\s?(?:€|eur)?(?:\\s?/\\s?kg)?|€\\s?(?:/\\s?kg)?",
            RegexOption.IGNORE_CASE,
        )

        /** Intitulés de rayon / d'enseigne imprimés sur les étiquettes, jamais pris pour un nom. */
        private val DEPARTMENT = Regex(
            "(?:rayon )?(?:poissonnerie|poisson(?:s)?|maree|maree fraiche|boucherie|charcuterie|cremerie|fromagerie|" +
                "fromage a la coupe|traiteur|boulangerie|patisserie|viennoiserie|fruits? et legumes|primeur|volaille(?:s)?|" +
                "surgele(?:s)?|frais|produits? frais|libre service|libre-service|ls|epicerie|rotisserie|snacking|" +
                "g ?20|supermarche|magasin|rayon frais|coupe|stand)(?: (?:ls|libre service|libre-service|traditionnelle?|" +
                "a la coupe|coupe|frais|fraiche))?",
        )

        fun stripAccents(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

        /** Minuscules, sans accents, apostrophes typographiques unifiées, espaces simples. */
        fun normalize(s: String): String =
            stripAccents(s).lowercase()
                .replace('’', '\'').replace('`', '\'')
                .replace(Regex("\\s+"), " ")
    }
}
