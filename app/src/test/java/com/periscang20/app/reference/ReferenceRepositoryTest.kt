package com.periscang20.app.reference

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.repository.CatalogRepository
import com.periscang20.app.ocr.Ean
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.StringReader

/** Base de référence : dédoublonnage par code-barres selon la priorité des sources. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReferenceRepositoryTest {
    private lateinit var db: PeriScanDatabase
    private lateinit var ref: ReferenceRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PeriScanDatabase::class.java).allowMainThreadQueries().build()
        ref = ReferenceRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun row(code: String, name: String) = ReferenceRow(code, name, null, null, null)

    @Test
    fun higherPrioritySourceWins_andDuplicatesAreSkipped() = runBlocking<Unit> {
        val off = ref.import(ReferenceSource.OPEN_FOOD_FACTS,
            sequenceOf(row("3270190207924", "Jambon OFF"), row("3270190207924", "Jambon OFF doublon"), row("0761234567890", "Yaourt")), "v1", true)
        assertEquals(2, off.stored)
        // Le fichier du magasin remplace la ligne OFF pour le même code.
        ref.import(ReferenceSource.STORE, sequenceOf(row("3270190207924", "JAMBON BLANC X4 MAGASIN")), "magasin.csv", false)
        assertEquals("JAMBON BLANC X4 MAGASIN", ref.lookup("3270190207924")?.name)
        assertEquals(ReferenceSource.STORE, ref.lookup("3270190207924")?.source)
        // Une mise à jour OFF ne réécrase pas la donnée du magasin.
        val again = ref.import(ReferenceSource.OPEN_FOOD_FACTS, sequenceOf(row("3270190207924", "Jambon OFF v2")), "v2", false)
        assertEquals(1, again.skippedDuplicates)
        assertEquals("JAMBON BLANC X4 MAGASIN", ref.lookup("3270190207924")?.name)
        // Code UPC-A (12 chiffres) et EAN-13 équivalent : même produit.
        assertEquals("Yaourt", ref.lookup("761234567890")?.name)
        assertEquals(2, ref.observeTotal().first())
    }

    @Test
    fun invalidRowsAndDeleteSource() = runBlocking<Unit> {
        val s = ref.import(ReferenceSource.GS1, sequenceOf(row("", "Sans code"), row("3270190207924", " ")), "gs1", false)
        assertEquals(2, s.invalid)
        ref.import(ReferenceSource.GS1, sequenceOf(row("3270190207924", "Jambon")), "gs1", false)
        ref.deleteSource(ReferenceSource.GS1)
        assertNull(ref.lookup("3270190207924"))
        assertEquals(0, ref.observeSources().first().size)
        assertNull(ref.suggest("3270190207924", online = false))
        org.junit.Assert.assertTrue(ref.notFoundMessage("2123450012347", false).contains("code interne"))
        org.junit.Assert.assertTrue(ref.notFoundMessage("3270190207924", false).contains("aucune base"))
        org.junit.Assert.assertTrue(ref.notFoundMessage("A12", true).contains("pas un code EAN"))
    }

    @Test
    fun normalizeAndTsvPack() {
        assertEquals("0036000291452", Ean.normalize("036000291452"))
        assertEquals("3270190207924", Ean.normalize("03270190207924"))
        assertEquals("3270190207924", Ean.normalize(" 3270 1902 07924 "))
        val tsv = "gtin\tname\tbrand\tquantity\tcategory\n3270190207924\tJambon blanc\tFleury\t4 x 45 g\ten:hams\n"
        val rows = ReferenceRepository.parseTsvPack(BufferedReader(StringReader(tsv))).toList()
        assertEquals(1, rows.size)
        assertEquals("4 x 45 g", rows[0].quantity)
        assertEquals("Jambon blanc 4 x 45 g", ReferenceProduct("x", "Jambon blanc", null, "4 x 45 g", null, ReferenceSource.OTHER).displayName)
    }

    @Test
    fun storeFileCreatesAndUpdatesCatalogWithoutDuplicates() = runBlocking<Unit> {
        val catalog = CatalogRepository(db, null)
        val existing = catalog.add("Jambon blanc", "", "Charcuterie", com.periscang20.app.domain.model.DateType.DLC, null, barcode = "3270190207924")
        val bytes = ("Code EAN;Libellé;Prix de vente;Code article;Rayon\n" +
            "3270190207924;JAMBON BLANC X4;2,99;12345;Charcuterie\n" +
            "3017620422003;\"Pâte à tartiner; 400 g\";3,49;;Epicerie\n").toByteArray(Charsets.UTF_8)
        val table = TableImport.read(bytes)
        val map = TableImport.autoMap(table.header)
        assertEquals(listOf(ColumnRole.BARCODE, ColumnRole.NAME, ColumnRole.PRICE, ColumnRole.INTERNAL_CODE, ColumnRole.SHELF), map)
        val rows = table.rows.map { r ->
            CatalogRepository.StoreRow(
                TableImport.value(r, map, ColumnRole.BARCODE), TableImport.value(r, map, ColumnRole.INTERNAL_CODE),
                TableImport.value(r, map, ColumnRole.NAME), TableImport.value(r, map, ColumnRole.PRICE)?.let { com.periscang20.app.ui.common.Prices.parse(it) },
                TableImport.value(r, map, ColumnRole.SHELF),
            )
        }
        assertEquals(1 to 1, catalog.importStoreRows(rows))
        val updated = catalog.get(existing.id)!!
        assertEquals("Jambon blanc", updated.name) // nom du magasin conservé
        assertEquals(299L, updated.priceCents)
        assertEquals("12345", updated.internalCode)
        assertEquals("Pâte à tartiner; 400 g", catalog.findByBarcode("3017620422003")?.name)
        // Réimport : rien de nouveau.
        assertEquals(0 to 0, catalog.importStoreRows(rows))
    }
}
