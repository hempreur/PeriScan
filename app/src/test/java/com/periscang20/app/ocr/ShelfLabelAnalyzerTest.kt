package com.periscang20.app.ocr

import com.periscang20.app.ui.common.Prices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lecture des étiquettes de prix en rayon : nom, prix, code-barres, code d'identification. */
class ShelfLabelAnalyzerTest {
    private val analyzer = ShelfLabelAnalyzer()

    @Test
    fun fullShelfLabel() {
        val text = "POISSONNERIE\nTRUITE MARINÉE x4\n240 g\n12,90 €/kg\n3,09 €\n3 270190 207924\nRéf. 458721"
        val l = analyzer.analyze(text, listOf(20, 40, 18, 16, 60, 14, 14))
        assertEquals("TRUITE MARINÉE x4", l.name)
        assertEquals(309L, l.priceCents)
        assertEquals("12,90 €/kg", l.unitPrice)
        assertEquals("3270190207924", l.barcode)
        assertEquals("458721", l.internalCode)
    }

    @Test
    fun barcodeFromCamera_hasPriority() {
        val l = analyzer.analyze("Yaourt nature x4\n1,85 €", scannedBarcodes = listOf("3760000000017"))
        assertEquals("3760000000017", l.barcode)
        assertEquals(185L, l.priceCents)
        assertEquals("Yaourt nature x4", l.name)
    }

    @Test
    fun priceWithEuroInTheMiddle() {
        assertEquals(299L, analyzer.analyze("Beurre doux\n2€99").priceCents)
        assertEquals(1250L, analyzer.analyze("Comté AOP\n12.50 €").priceCents)
    }

    @Test
    fun invalidPrintedNumber_isNotABarcode() {
        assertNull(analyzer.analyze("Jambon blanc\n3 270190 207925").barcode)
    }

    @Test
    fun noCode_noPrice_areNull() {
        val l = analyzer.analyze("Salade composée")
        assertNull(l.priceCents)
        assertNull(l.internalCode)
        assertNull(l.barcode)
        assertEquals("Salade composée", l.name)
    }

    @Test
    fun codeKeywords() {
        assertEquals("A12345", analyzer.analyze("Pâté de campagne\nCode article : A12345").internalCode)
        assertEquals("778899", analyzer.analyze("Pâté de campagne\nArt. 778899").internalCode)
        assertEquals("55123", analyzer.analyze("Pâté de campagne\nRéférence 55123").internalCode)
    }

    @Test
    fun promoDateLine_isNotTheName() {
        val l = analyzer.analyze("Filet de poulet\nPromo valable jusqu'au 05/12/2026\n7,49 €")
        assertEquals("Filet de poulet", l.name)
        assertEquals(749L, l.priceCents)
    }

    @Test
    fun eanChecksum() {
        assertTrue(Ean.isValid("3270190207924"))
        assertTrue(Ean.isValid("20001230"))
        assertTrue(Ean.isValid("036000291452")) // UPC-A
        assertFalse(Ean.isValid("3270190207925"))
        assertFalse(Ean.isValid("ABC"))
    }

    @Test
    fun pricesParseAndFormat() {
        assertEquals(299L, Prices.parse("2,99"))
        assertEquals(290L, Prices.parse("2,9"))
        assertEquals(300L, Prices.parse("3"))
        assertEquals(1250L, Prices.parse("12.50 €"))
        assertNull(Prices.parse("abc"))
        assertEquals("2,99 €", Prices.format(299))
        assertEquals("2,99", Prices.edit(299))
    }
}
