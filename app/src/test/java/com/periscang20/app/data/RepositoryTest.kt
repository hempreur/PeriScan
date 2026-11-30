package com.periscang20.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.repository.InventoryLockedException
import com.periscang20.app.data.repository.InventoryRepository
import com.periscang20.app.data.repository.ProductRepository
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.InventoryState
import com.periscang20.app.domain.model.NewProduct
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

/**
 * Tests d'intégration Room (Robolectric) — tests n°1 à 7, 10 à 13 et 16 du cahier des charges.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositoryTest {
    private lateinit var context: Context
    private lateinit var db: PeriScanDatabase
    private lateinit var inventories: InventoryRepository
    private lateinit var products: ProductRepository

    private val start = LocalDate.of(2026, 12, 1)
    private val end = LocalDate.of(2026, 12, 7)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeriScanDatabase::class.java).allowMainThreadQueries().build()
        inventories = InventoryRepository(db, null)
        products = ProductRepository(db, null)
    }

    @After
    fun tearDown() = db.close()

    private fun item(name: String, dlc: String, ocr: String = "") = NewProduct(
        name = name, ocrText = ocr, expiryDate = LocalDate.parse(dlc), dateType = DateType.DLC,
        scannedAt = Instant.now(), photoPath = null, comment = null,
    )

    @Test
    fun t01_createInventory() = runBlocking<Unit> {
        val inv = inventories.create("CONTRÔLE SEMAINE 49", start, end)
        val stored = inventories.get(inv.id)!!
        assertEquals("CONTRÔLE SEMAINE 49", stored.name)
        assertEquals(start, stored.periodStart)
        assertEquals(end, stored.periodEnd)
        assertEquals(InventoryState.IN_PROGRESS, stored.state)
        assertEquals(0L, stored.lastScanOrder)
    }

    @Test
    fun t02_updatePeriod_neverChangesDlc() = runBlocking<Unit> {
        val inv = inventories.create("A", start, end)
        val p = products.add(inv.id, item("Beurre", "2026-12-04"))
        inventories.updatePeriod(inv.id, LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 14))
        val stored = inventories.get(inv.id)!!
        assertEquals(LocalDate.of(2026, 12, 8), stored.periodStart)
        assertEquals(LocalDate.of(2026, 12, 4), products.get(p.id)!!.expiryDate)
        try {
            inventories.updatePeriod(inv.id, end, start); fail("période inversée acceptée")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun t03_t05_multipleProducts_scanOrderIsIncreasingPerInventory() = runBlocking<Unit> {
        val a = inventories.create("A", start, end)
        val b = inventories.create("B", start, end)
        val orders = (1..10).map { products.add(a.id, item("P$it", "2026-12-0${(it % 7) + 1}")).scanOrder }
        assertEquals((1L..10L).toList(), orders)
        assertEquals(1L, products.add(b.id, item("Autre", "2026-12-02")).scanOrder)
        assertEquals(10, products.getSorted(a.id).size)
        assertEquals(1, products.getSorted(b.id).size) // aucun mélange entre inventaires
    }

    @Test
    fun t04_identicalProducts_areNeverMerged() = runBlocking<Unit> {
        val inv = inventories.create("A", start, end)
        val p1 = products.add(inv.id, item("Yaourt nature", "2026-12-05", "YAOURT DLC 05/12/2026"))
        val p2 = products.add(inv.id, item("Yaourt nature", "2026-12-05", "YAOURT DLC 05/12/2026"))
        assertNotEquals(p1.id, p2.id)
        assertEquals(2, products.getSorted(inv.id).size)
        assertEquals(listOf(1L, 2L), products.getSorted(inv.id).map { it.scanOrder })
    }

    @Test
    fun t06_t07_sortedByDlcThenScanOrder_specExample() = runBlocking<Unit> {
        val inv = inventories.create("A", start, end)
        products.add(inv.id, item("Yaourt nature", "2026-12-05"))
        products.add(inv.id, item("Jambon blanc", "2026-12-03"))
        products.add(inv.id, item("Fromage", "2026-12-05"))
        products.add(inv.id, item("Crème fraîche", "2026-12-03"))
        products.add(inv.id, item("Beurre", "2026-12-04"))
        assertEquals(
            listOf("Jambon blanc", "Crème fraîche", "Beurre", "Yaourt nature", "Fromage"),
            products.observeSorted(inv.id).first().map { it.name },
        )
    }

    @Test
    fun t10_t11_manualDlc_thenModification_resorts() = runBlocking<Unit> {
        val inv = inventories.create("A", start, end)
        val a = products.add(inv.id, item("A", "2026-12-03"))
        products.add(inv.id, item("B", "2026-12-04"))
        products.add(inv.id, item("C", "2026-12-05"))
        products.update(a.copy(expiryDate = LocalDate.of(2026, 12, 6), name = "A corrigé"))
        val sorted = products.getSorted(inv.id)
        assertEquals(listOf("B", "C", "A corrigé"), sorted.map { it.name })
        assertEquals(1L, sorted.last().scanOrder) // l'ordre de scan ne change pas
    }

    @Test
    fun t12_delete_keepsOtherOrders_andNeverReusesNumbers() = runBlocking<Unit> {
        val inv = inventories.create("A", start, end)
        val list = (1..4).map { products.add(inv.id, item("P$it", "2026-12-05")) }
        products.delete(list[1])
        assertEquals(listOf(1L, 3L, 4L), products.getSorted(inv.id).map { it.scanOrder })
        assertEquals(5L, products.add(inv.id, item("P5", "2026-12-05")).scanOrder)
        // Annulation : le produit revient avec son numéro d'origine, à sa place.
        products.restore(list[1])
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), products.getSorted(inv.id).map { it.scanOrder })
    }

    @Test
    fun t13_dataPersistsAfterRestart() = runBlocking<Unit> {
        val name = "persist_test.db"
        context.deleteDatabase(name)
        val first = Room.databaseBuilder(context, PeriScanDatabase::class.java, name).allowMainThreadQueries().build()
        val inv = InventoryRepository(first, null).create("A", start, end)
        ProductRepository(first, null).add(inv.id, item("Beurre", "2026-12-04"))
        first.close()

        val second = Room.databaseBuilder(context, PeriScanDatabase::class.java, name).allowMainThreadQueries().build()
        val reloaded = ProductRepository(second, null).getSorted(inv.id)
        assertEquals(listOf("Beurre"), reloaded.map { it.name })
        assertEquals(1L, InventoryRepository(second, null).get(inv.id)!!.lastScanOrder)
        second.close()
        context.deleteDatabase(name)
    }

    @Test
    fun t16_outOfPeriodDlc_isStoredUnchanged() = runBlocking<Unit> {
        val inv = inventories.create("A", start, end)
        val before = products.add(inv.id, item("Avant", "2026-11-20"))
        val after = products.add(inv.id, item("Après", "2027-01-15"))
        assertEquals(LocalDate.of(2026, 11, 20), products.get(before.id)!!.expiryDate)
        assertEquals(LocalDate.of(2027, 1, 15), products.get(after.id)!!.expiryDate)
        assertTrue(!inventories.get(inv.id)!!.contains(after.expiryDate))
    }

    @Test
    fun completedInventory_isLocked_untilReopened() = runBlocking<Unit> {
        val inv = inventories.create("A", start, end)
        val p = products.add(inv.id, item("A", "2026-12-03"))
        inventories.complete(inv.id)
        try {
            products.add(inv.id, item("B", "2026-12-03")); fail("ajout accepté sur inventaire terminé")
        } catch (_: InventoryLockedException) {
        }
        try {
            products.delete(p); fail("suppression acceptée sur inventaire terminé")
        } catch (_: InventoryLockedException) {
        }
        inventories.reopen(inv.id)
        assertEquals(2L, products.add(inv.id, item("B", "2026-12-03")).scanOrder)
    }

    @Test
    fun deleteInventory_cascadesToProducts() = runBlocking<Unit> {
        val inv = inventories.create("A", start, end)
        val p = products.add(inv.id, item("A", "2026-12-03"))
        inventories.delete(inv.id)
        assertNull(inventories.get(inv.id))
        assertNull(products.get(p.id))
    }
}
