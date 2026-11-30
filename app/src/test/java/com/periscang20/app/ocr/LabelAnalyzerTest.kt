package com.periscang20.app.ocr

import com.periscang20.app.domain.model.DateType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Tests n°8 et n°9 du cahier des charges : détection des dates OCR, plusieurs dates par étiquette. */
class LabelAnalyzerTest {
    private val today = LocalDate.of(2026, 11, 30)
    private val analyzer = LabelAnalyzer({ today })

    @Test
    fun dlcWithKeyword_isProposed_andNameExtracted() {
        val a = analyzer.analyze("Jambon blanc\nA consommer jusqu'au : 03/12/2026\nLot 4512")
        assertEquals(LocalDate.of(2026, 12, 3), a.proposed?.date)
        assertEquals(DateType.DLC, a.proposed?.type)
        assertFalse(a.ambiguous)
        assertEquals("Jambon blanc", a.productName)
        assertTrue(a.lotNumbers.contains("4512"))
    }

    @Test
    fun formats_slashDashDotIso() {
        assertEquals(LocalDate.of(2026, 12, 5), analyzer.analyze("DLC 05/12/2026").proposed?.date)
        assertEquals(LocalDate.of(2026, 12, 5), analyzer.analyze("DLC 05-12-2026").proposed?.date)
        assertEquals(LocalDate.of(2026, 12, 5), analyzer.analyze("DLC 05.12.2026").proposed?.date)
        assertEquals(LocalDate.of(2026, 12, 7), analyzer.analyze("DLC 2026-12-07").proposed?.date)
        assertEquals(LocalDate.of(2026, 12, 5), analyzer.analyze("DLC 05 DÉC 2026").proposed?.date)
    }

    @Test
    fun twoDigitYear_acceptedOnlyWhenPlausible() {
        assertEquals(LocalDate.of(2026, 12, 5), analyzer.analyze("DLC 05/12/26").proposed?.date)
        val old = analyzer.analyze("DLC 05/12/89")
        assertNull(old.proposed)
        assertTrue(old.candidates.isEmpty())
    }

    @Test
    fun ocrConfusions_areCorrectedInsideDates() {
        val a = analyzer.analyze("DLC O5/l2/2O26")
        assertEquals(LocalDate.of(2026, 12, 5), a.proposed?.date)
    }

    @Test
    fun firstDateIsNeverTakenAutomatically_fabricationThenDlc() {
        val a = analyzer.analyze("Fabriqué le 25/11/2026\nDLC 05.12.2026")
        assertEquals(2, a.candidates.size)
        assertEquals(DateType.FABRICATION, a.candidates[0].type)
        assertEquals(DateType.DLC, a.candidates[1].type)
        assertEquals(LocalDate.of(2026, 12, 5), a.proposed?.date)
    }

    @Test
    fun sameLine_packagingAndDlc_useNearestKeyword() {
        val a = analyzer.analyze("Emballé le 28-11-2026 A consommer jusqu'au 04-12-2026")
        assertEquals(DateType.PACKAGING, a.candidates[0].type)
        assertEquals(DateType.DLC, a.candidates[1].type)
        assertEquals(LocalDate.of(2026, 12, 4), a.proposed?.date)
    }

    @Test
    fun keywordOnPreviousLine() {
        val a = analyzer.analyze("Crème fraîche\nA consommer jusqu'au :\n06/12/2026")
        assertEquals(LocalDate.of(2026, 12, 6), a.proposed?.date)
        assertEquals(DateType.DLC, a.proposed?.type)
    }

    @Test
    fun dateWithoutKeyword_requiresConfirmation() {
        val a = analyzer.analyze("Yaourt nature\n05/12/2026")
        assertNull(a.proposed)
        assertTrue(a.ambiguous)
        assertEquals(1, a.candidates.size)
        assertEquals(DateType.UNKNOWN, a.candidates[0].type)
        assertEquals("Yaourt nature", a.productName)
    }

    @Test
    fun twoDifferentDlc_areAmbiguous() {
        val a = analyzer.analyze("DLC 05/12/2026\nDLC 07/12/2026")
        assertNull(a.proposed)
        assertTrue(a.ambiguous)
    }

    @Test
    fun ddmDetected() {
        val a = analyzer.analyze("Biscuits\nA consommer de préférence avant le 31/03/2027")
        assertEquals(DateType.DDM, a.proposed?.type)
        assertEquals(LocalDate.of(2027, 3, 31), a.proposed?.date)
    }

    @Test
    fun invalidDate_isReported_notUsed() {
        val a = analyzer.analyze("DLC 31/02/2026")
        assertNull(a.proposed)
        assertTrue(a.candidates.isEmpty())
        assertTrue(a.invalidDates.isNotEmpty())
    }

    @Test
    fun lotNumberShapedLikeDate_isNotADate() {
        val a = analyzer.analyze("LOT 12.05.26 DLC 08/12/2026")
        assertEquals(1, a.candidates.size)
        assertEquals(LocalDate.of(2026, 12, 8), a.proposed?.date)
    }

    @Test
    fun weightLinesAreNotNames() {
        val a = analyzer.analyze("BEURRE DOUX\n250 g\nDLC 10/12/2026")
        assertEquals("BEURRE DOUX", a.productName)
    }

    @Test
    fun noText_nothingInvented() {
        val a = analyzer.analyze("")
        assertFalse(a.hasText)
        assertNull(a.productName)
        assertNull(a.proposed)
        assertTrue(a.candidates.isEmpty())
    }

    @Test
    fun departmentHeader_isNeverTheName() {
        val a = analyzer.analyze("POISSONNERIE\nTruite marinée x4 240 g\n12,90 €/kg\nA consommer jusqu'au : 05/12/2026")
        assertEquals("Truite marinée x4", a.productName)
        assertTrue(a.nameCandidates.none { it.contains("POISSONNERIE") })
    }

    @Test
    fun weightInNameLine_isRemovedNotRejected() {
        assertEquals("Beurre doux", analyzer.analyze("Beurre doux 250 g\nDLC 10/12/2026").productName)
    }

    @Test
    fun regulatoryMentionAfterName_isCut() {
        assertEquals("Filet de poulet", analyzer.analyze("Filet de poulet Poids net 450 g\nDLC 04/12/2026").productName)
    }

    @Test
    fun shelvesOfTheBase_areExcluded() {
        val withShelves = LabelAnalyzer({ today }, { listOf("Frais Libre service 3") })
        val a = withShelves.analyze("FRAIS LIBRE SERVICE 3\nTaboulé oriental\nDLC 06/12/2026")
        assertEquals("Taboulé oriental", a.productName)
    }

    @Test
    fun otherLines_areOfferedAsCandidates() {
        val a = analyzer.analyze("Truite mad x4\nFilière qualité\nDLC 05/12/2026")
        assertEquals("Truite mad x4", a.productName)
        assertTrue(a.nameCandidates.contains("Filière qualité"))
    }

    @Test
    fun largestLine_isPreferredWhenHeightsAreKnown() {
        val text = "Filière qualité\nTruite mad x4\nDLC 05/12/2026"
        val a = analyzer.analyze(text, listOf(20, 48, 22))
        assertEquals("Truite mad x4", a.productName)
    }
}
