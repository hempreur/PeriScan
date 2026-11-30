package com.periscang20.app.ocr

import com.periscang20.app.domain.model.CatalogItem
import com.periscang20.app.domain.model.DateType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class CatalogMatcherTest {
    private fun item(id: String, name: String, ocr: String = "", shelf: String? = null) =
        CatalogItem(id, name, ocr, shelf, DateType.DLC, null, Instant.EPOCH, Instant.EPOCH, 0)

    private val base = listOf(
        item("1", "Jambon blanc supérieur 4 tranches", "JAMBON BLANC SUPERIEUR\n4 tranches 160 g\nA consommer jusqu'au 03/12/2026", "Charcuterie"),
        item("2", "Yaourt nature x4", "YAOURT NATURE\n4 x 125 g\nDLC 05/12/2026", "Crèmerie"),
        item("3", "Crème fraîche épaisse 20 cl", "CREME FRAICHE EPAISSE\n20 cl\nA consommer jusqu'au 10/12/2026", "Crèmerie"),
        item("4", "Beurre doux 250 g", "BEURRE DOUX\n250 g", "Crèmerie"),
    )

    @Test
    fun sameProduct_withNewDate_isRecognized() {
        val m = CatalogMatcher.match("JAMBON BLANC SUPERIEUR\n4 tranches 160 g\nA consommer jusqu'au 09/12/2026\nLot 778", base)
        assertEquals("1", m.first().item.id)
        assertTrue(m.first().score >= CatalogMatcher.RECOGNIZED)
    }

    @Test
    fun ocrErrors_areTolerated() {
        // « CREME FRA1CHE EPAlSSE » : deux lettres mal lues
        val m = CatalogMatcher.match("CREME FRA1CHE EPAlSSE\n20 cl\nDLC 12/12/2026", base)
        assertEquals("3", m.first().item.id)
        assertTrue(m.first().score >= CatalogMatcher.RECOGNIZED)
    }

    @Test
    fun accentsAndCase_doNotMatter() {
        val m = CatalogMatcher.match("crème fraîche épaisse 20 cl", base)
        assertEquals("3", m.first().item.id)
    }

    @Test
    fun unknownProduct_isNotRecognized() {
        val m = CatalogMatcher.match("SAUMON FUME ATLANTIQUE\n4 tranches\nDLC 08/12/2026", base)
        assertTrue(m.none { it.score >= CatalogMatcher.RECOGNIZED })
    }

    @Test
    fun datesAndNumbersAlone_matchNothing() {
        assertTrue(CatalogMatcher.match("05/12/2026 125 g 4 x", base).isEmpty())
    }

    @Test
    fun duplicateNames_areDetected() {
        val d = CatalogMatcher.similarNames("BEURRE DOUX 250G", base)
        assertEquals("4", d.firstOrNull()?.item?.id)
        assertTrue(CatalogMatcher.similarNames("Beurre demi-sel", base).isEmpty())
    }

    @Test
    fun tokens_ignoreRegulatoryWords() {
        val t = CatalogMatcher.tokens("A consommer jusqu'au 05/12/2026 Lot 4512 Poids net 250 g JAMBON")
        assertEquals(setOf("jambon"), t)
    }
}
