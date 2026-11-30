package com.periscang20.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.periscang20.app.backup.BackupManager
import com.periscang20.app.backup.ImportMode
import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.repository.CatalogRepository
import com.periscang20.app.data.repository.InventoryRepository
import com.periscang20.app.data.repository.ProductRepository
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.NewProduct
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate

/** Base produits : constitution, reconnaissance, ajout pendant la gestion, suppression, sauvegarde. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CatalogRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: PeriScanDatabase
    private lateinit var catalog: CatalogRepository
    private lateinit var inventories: InventoryRepository
    private lateinit var products: ProductRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeriScanDatabase::class.java).allowMainThreadQueries().build()
        catalog = CatalogRepository(db, null)
        inventories = InventoryRepository(db, null)
        products = ProductRepository(db, null)
    }

    @After
    fun tearDown() = db.close()

    private fun np(name: String, catalogId: String? = null, shelf: String? = null) = NewProduct(
        name, "OCR $name", LocalDate.of(2026, 12, 5), DateType.DLC, Instant.now(), null, null, catalogId, shelf,
    )

    @Test
    fun buildBase_thenRecognize_thenScanLinkedProduct() = runBlocking<Unit> {
        val jambon = catalog.add("Jambon blanc 4 tranches", "JAMBON BLANC\n4 tranches\nDLC 03/12/2026", "Charcuterie", DateType.DLC, null)
        catalog.add("Yaourt nature x4", "YAOURT NATURE\n4 x 125 g", "Crèmerie", DateType.DLC, null)
        assertEquals(listOf("Charcuterie", "Crèmerie"), catalog.observeShelves().first())

        val match = catalog.match("JAMBON BLANC\n4 tranches\nA consommer jusqu'au 07/12/2026")
        assertEquals(jambon.id, match.first().item.id)

        val inv = inventories.create("A", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7))
        val p = products.add(inv.id, np(jambon.name, jambon.id, jambon.shelf))
        assertEquals(jambon.id, p.catalogId)
        assertEquals("Charcuterie", p.shelf)
        assertEquals(1, catalog.get(jambon.id)!!.timesScanned)
    }

    @Test
    fun unknownProduct_isAddedToBase_inSameTransaction() = runBlocking<Unit> {
        val inv = inventories.create("A", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7))
        val newItem = catalog.newItem("Salade composée", "SALADE COMPOSEE", "Traiteur", DateType.DLC, null)
        val p = products.add(inv.id, np("Salade composée", shelf = "Traiteur"), newItem)
        assertEquals(newItem.id, p.catalogId)
        val stored = catalog.get(newItem.id)
        assertNotNull(stored)
        assertEquals(1, stored!!.timesScanned)
    }

    @Test
    fun deletingCatalogItem_keepsScannedProducts() = runBlocking<Unit> {
        val item = catalog.add("Beurre doux", "BEURRE DOUX", null, DateType.DLC, null)
        val inv = inventories.create("A", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7))
        val p = products.add(inv.id, np("Beurre doux", item.id))
        catalog.delete(item)
        val after = products.get(p.id)!!
        assertEquals("Beurre doux", after.name)
        assertNull(after.catalogId)
    }

    @Test
    fun duplicates_areDetectedBeforeAdding() = runBlocking<Unit> {
        catalog.add("Crème fraîche épaisse 20 cl", "CREME FRAICHE EPAISSE 20 cl", "Crèmerie", DateType.DLC, null)
        assertTrue(catalog.similarTo("CREME FRAICHE EPAISSE 20CL", "CREME FRAICHE EPAISSE\n20 cl").isNotEmpty())
        assertTrue(catalog.similarTo("Crème dessert vanille", "CREME DESSERT VANILLE").isEmpty())
    }

    @Test
    fun backup_includesBase_andLinks() = runBlocking<Unit> {
        val item = catalog.add("Jambon", "JAMBON", "Charcuterie", DateType.DLC, null)
        val inv = inventories.create("A", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7))
        products.add(inv.id, np("Jambon", item.id, "Charcuterie"))
        val out = ByteArrayOutputStream()
        BackupManager(db, null, context.cacheDir).exportZip(out, includePhotos = false)

        val target = Room.inMemoryDatabaseBuilder(context, PeriScanDatabase::class.java).allowMainThreadQueries().build()
        val manager = BackupManager(target, null, context.cacheDir)
        val preview = manager.read(ByteArrayInputStream(out.toByteArray()))
        assertTrue(preview.errors.toString(), preview.isValid)
        assertEquals(1, preview.catalogCount)
        val r = manager.apply(preview, ImportMode.MERGE)
        assertEquals(1, r.importedCatalogItems)
        val restored = ProductRepository(target, null).getSorted(inv.id).single()
        assertEquals(item.id, restored.catalogId)
        assertEquals("Charcuterie", restored.shelf)
        target.close()
    }

    @Test
    fun recognition_byBarcode_isExact() = runBlocking<Unit> {
        val item = catalog.add("Truite marinée x4", "TRUITE MARINEE", "Poissonnerie", DateType.DLC, null,
            barcode = "3270190207924", internalCode = "458721", priceCents = 309)
        assertEquals(item.id, catalog.recognize("3270190207924", null, "").single().item.id)
        assertEquals(1.0, catalog.recognize("3270190207924", null, "").single().score, 0.0)
        assertEquals(item.id, catalog.recognize(null, "458721", "texte illisible").single().item.id)
        assertEquals(309L, catalog.get(item.id)!!.priceCents)
    }
}
