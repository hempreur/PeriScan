package com.periscang20.app.domain

import com.periscang20.app.backup.CsvExporter
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.ExpiryStatus
import com.periscang20.app.domain.model.Handling
import com.periscang20.app.domain.model.Product
import com.periscang20.app.pdf.FlowItem
import com.periscang20.app.pdf.PdfLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class DomainTest {
    private fun p(order: Long, name: String, dlc: String) = Product(
        id = "id$order", inventoryId = "inv", name = name, ocrText = "", expiryDate = LocalDate.parse(dlc),
        dateType = DateType.DLC, scannedAt = Instant.ofEpochSecond(1_000 + order), scanOrder = order, photoPath = null,
        comment = null, handling = Handling.TO_CHECK, createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
    )

    /** Exemple exact du cahier des charges §10 (tests n°6 et n°7). */
    @Test
    fun sort_byDlcThenScanOrder_specExample() {
        val scanned = listOf(
            p(1, "Yaourt nature", "2026-12-05"),
            p(2, "Jambon blanc", "2026-12-03"),
            p(3, "Fromage", "2026-12-05"),
            p(4, "Crème fraîche", "2026-12-03"),
            p(5, "Beurre", "2026-12-04"),
        )
        val sorted = ProductOrdering.sort(scanned.shuffled()).map { it.name }
        assertEquals(listOf("Jambon blanc", "Crème fraîche", "Beurre", "Yaourt nature", "Fromage"), sorted)
    }

    @Test
    fun sameDlc_keepsScanOrder_evenWhenScanTimesAreEqual() {
        val sameTime = (1L..20L).map { p(it, "P$it", "2026-12-05").copy(scannedAt = Instant.EPOCH) }
        assertEquals((1L..20L).toList(), ProductOrdering.sort(sameTime.reversed()).map { it.scanOrder })
    }

    @Test
    fun grouping_byDlc_withCounts() {
        val groups = ProductOrdering.groupByExpiry(
            listOf(p(1, "A", "2026-12-05"), p(2, "B", "2026-12-03"), p(3, "C", "2026-12-05")),
        )
        assertEquals(listOf(LocalDate.parse("2026-12-03"), LocalDate.parse("2026-12-05")), groups.map { it.first })
        assertEquals(listOf("A", "C"), groups[1].second.map { it.name })
    }

    @Test
    fun status_usesPhoneDate_notScanDate() {
        val today = LocalDate.of(2026, 12, 3)
        assertEquals(ExpiryStatus.EXPIRED, ExpiryStatusCalculator.status(LocalDate.of(2026, 12, 2), today, 2))
        assertEquals(ExpiryStatus.TODAY, ExpiryStatusCalculator.status(today, today, 2))
        assertEquals(ExpiryStatus.SOON, ExpiryStatusCalculator.status(LocalDate.of(2026, 12, 5), today, 2))
        assertEquals(ExpiryStatus.LATER, ExpiryStatusCalculator.status(LocalDate.of(2026, 12, 6), today, 2))
        assertEquals(ExpiryStatus.LATER, ExpiryStatusCalculator.status(LocalDate.of(2026, 12, 4), today, 0))
    }

    @Test
    fun stats_areComputedOnRealData() {
        val today = LocalDate.of(2026, 12, 3)
        val s = InventoryStats.compute(
            listOf(p(1, "A", "2026-12-01"), p(2, "B", "2026-12-03"), p(3, "C", "2026-12-04"), p(4, "D", "2026-12-20"), p(5, "E", "2026-12-20")),
            today, 2,
        )
        assertEquals(5, s.total); assertEquals(4, s.distinctDates)
        assertEquals(1, s.expired); assertEquals(1, s.today); assertEquals(1, s.soon); assertEquals(2, s.later)
        assertEquals(2, s.perDate.last().second)
    }

    /** Test n°14 (partie logique) : pagination sans couper de ligne, en-têtes répétés. */
    @Test
    fun pdfPagination_neverSplitsRows_andRepeatsHeaders() {
        val items = mutableListOf(FlowItem(80f), FlowItem(20f, "main", isHeader = true))
        repeat(300) { i -> items += FlowItem(if (i % 7 == 0) 40f else 27f, "main") }
        val pageH = 700f
        val pages = PdfLayout.paginate(items, pageH, mapOf("main" to 20f))
        assertTrue(pages.size > 5)
        assertEquals(items.indices.toList(), pages.flatMap { it.items })
        pages.forEachIndexed { index, page ->
            val headers = page.repeatedHeaders.sumOf { 20.0 }.toFloat()
            val used = headers + page.items.sumOf { items[it].height.toDouble() }.toFloat()
            assertTrue("page $index trop haute: $used", used <= pageH)
            if (index > 0) assertEquals(listOf("main"), page.repeatedHeaders)
        }
    }

    @Test
    fun pdfPagination_headerNeverAloneAtBottom() {
        val items = listOf(FlowItem(690f), FlowItem(20f, "main", isHeader = true), FlowItem(30f, "main"))
        val pages = PdfLayout.paginate(items, 700f, mapOf("main" to 20f))
        assertEquals(listOf(0), pages[0].items)
        assertEquals(listOf(1, 2), pages[1].items)
    }

    @Test
    fun csvEscaping_protectsSeparatorsAndFormulas() {
        assertEquals("\"a;b\"", CsvExporter.escape("a;b"))
        assertEquals("\"il dit \"\"oui\"\"\"", CsvExporter.escape("il dit \"oui\""))
        assertEquals("'=SUM(A1)", CsvExporter.escape("=SUM(A1)"))
        assertEquals("Beurre", CsvExporter.escape("Beurre"))
    }
}
