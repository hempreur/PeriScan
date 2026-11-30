package com.periscang20.app.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.files.PhotoStore
import com.periscang20.app.data.repository.InventoryRepository
import com.periscang20.app.data.repository.ProductRepository
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.NewProduct
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Test n°15 : export et import des sauvegardes (intégrité, doublons, fusion, remplacement). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupTest {
    private lateinit var context: Context
    private lateinit var source: PeriScanDatabase
    private lateinit var target: PeriScanDatabase
    private lateinit var srcFiles: File
    private lateinit var dstFiles: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        source = Room.inMemoryDatabaseBuilder(context, PeriScanDatabase::class.java).allowMainThreadQueries().build()
        target = Room.inMemoryDatabaseBuilder(context, PeriScanDatabase::class.java).allowMainThreadQueries().build()
        srcFiles = File(context.cacheDir, "src_${System.nanoTime()}").apply { mkdirs() }
        dstFiles = File(context.cacheDir, "dst_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        source.close(); target.close()
        srcFiles.deleteRecursively(); dstFiles.deleteRecursively()
    }

    private suspend fun seed(): String {
        val inv = InventoryRepository(source, null).create("SEMAINE 49", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7))
        val store = PhotoStore(srcFiles)
        val photo = "photos/${inv.id}/etiquette.jpg"
        store.writeRaw(photo, byteArrayOf(1, 2, 3, 4))
        val repo = ProductRepository(source, store)
        listOf("2026-12-05" to "Yaourt", "2026-12-03" to "Jambon", "2026-12-05" to "Fromage").forEachIndexed { i, (d, n) ->
            repo.add(
                inv.id,
                NewProduct(n, "OCR $n", LocalDate.parse(d), DateType.DLC, Instant.parse("2026-12-01T08:0$i:00Z"),
                    if (i == 0) photo else null, if (i == 1) "rayon 3" else null),
            )
        }
        return inv.id
    }

    private suspend fun exportZip(): ByteArray {
        val out = ByteArrayOutputStream()
        BackupManager(source, PhotoStore(srcFiles), context.cacheDir).exportZip(out, includePhotos = true)
        return out.toByteArray()
    }

    @Test
    fun roundTrip_preservesEverything_includingOrderAndPhotos() = runBlocking<Unit> {
        val invId = seed()
        val zip = exportZip()
        val manager = BackupManager(target, PhotoStore(dstFiles), context.cacheDir)
        val preview = manager.read(ByteArrayInputStream(zip))
        assertTrue(preview.errors.toString(), preview.isValid)
        assertEquals(1, preview.inventoryCount)
        assertEquals(3, preview.productCount)
        assertEquals(1, preview.photoCount)
        val result = manager.apply(preview, ImportMode.MERGE)
        assertEquals(3, result.importedProducts)
        assertEquals(1, result.importedPhotos)

        val restored = ProductRepository(target, null).getSorted(invId)
        assertEquals(listOf("Jambon", "Yaourt", "Fromage"), restored.map { it.name })
        assertEquals(listOf(2L, 1L, 3L), restored.map { it.scanOrder })
        assertEquals("rayon 3", restored.first().comment)
        val photoPath = restored.first { it.name == "Yaourt" }.photoPath!!
        assertTrue(File(dstFiles, photoPath).readBytes().contentEquals(byteArrayOf(1, 2, 3, 4)))
        assertEquals(3L, InventoryRepository(target, null).get(invId)!!.lastScanOrder)
    }

    @Test
    fun merge_skipsInventoriesAlreadyPresent_noDuplicateIds() = runBlocking<Unit> {
        seed()
        val zip = exportZip()
        val manager = BackupManager(target, PhotoStore(dstFiles), context.cacheDir)
        manager.apply(manager.read(ByteArrayInputStream(zip)), ImportMode.MERGE)
        val second = manager.read(ByteArrayInputStream(zip))
        assertEquals(1, second.conflictingInventoryIds.size)
        val r = manager.apply(second, ImportMode.MERGE)
        assertEquals(0, r.importedInventories)
        assertEquals(1, r.skippedInventories)
        assertEquals(3, target.productDao().getAll().size)
    }

    @Test
    fun replace_overwritesExistingData() = runBlocking<Unit> {
        seed()
        val zip = exportZip()
        val other = InventoryRepository(target, null).create("ANCIEN", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 7))
        val manager = BackupManager(target, PhotoStore(dstFiles), context.cacheDir)
        manager.apply(manager.read(ByteArrayInputStream(zip)), ImportMode.REPLACE)
        val ids = target.inventoryDao().getAllIds()
        assertFalse(ids.contains(other.id))
        assertEquals(1, ids.size)
    }

    @Test
    fun corruptedJson_isRejectedByChecksum_andNothingWritten() = runBlocking<Unit> {
        seed()
        val zip = exportZip()
        // Modifie backup.json sans mettre à jour checksum.txt
        val tampered = ByteArrayOutputStream()
        ZipOutputStream(tampered).use { out ->
            ZipInputStream(ByteArrayInputStream(zip)).use { input ->
                while (true) {
                    val e = input.nextEntry ?: break
                    var bytes = input.readBytes()
                    if (e.name == BackupManager.JSON_ENTRY) bytes = bytes.toString(Charsets.UTF_8).replace("Jambon", "Pâté").toByteArray()
                    out.putNextEntry(ZipEntry(e.name)); out.write(bytes); out.closeEntry()
                }
            }
        }
        val manager = BackupManager(target, PhotoStore(dstFiles), context.cacheDir)
        val preview = manager.read(ByteArrayInputStream(tampered.toByteArray()))
        assertFalse(preview.isValid)
        assertTrue(target.inventoryDao().getAllIds().isEmpty())
    }

    @Test
    fun validation_detectsDuplicateIdsAndInvalidDates() {
        val manager = BackupManager(target, null, context.cacheDir)
        val p = BackupProduct("p1", "A", "", "2026-12-05", "DLC", "2026-12-01T08:00:00Z", 1, null, null, "TO_CHECK", "2026-12-01T08:00:00Z", "2026-12-01T08:00:00Z")
        val file = BackupFile(
            schemaVersion = 1, exportedAt = "2026-12-01T08:00:00Z",
            inventories = listOf(
                BackupInventory("i1", "X", "2026-12-01T08:00:00Z", "2026-12-01", "2026-12-07", "2026-12-01T08:00:00Z", "IN_PROGRESS", false, 2,
                    listOf(p, p.copy(scanOrder = 1, expiryDate = "2026-02-31"))),
                BackupInventory("i1", "Y", "2026-12-01T08:00:00Z", "2026-12-07", "2026-12-01", "2026-12-01T08:00:00Z", "IN_PROGRESS", false, 0, emptyList()),
            ),
        )
        val errors = manager.validate(file, emptySet(), mutableListOf())
        assertTrue(errors.any { it.contains("identifiant en double") })
        assertTrue(errors.any { it.contains("identifiant produit en double") })
        assertTrue(errors.any { it.contains("ordre de scan 1 en double") })
        assertTrue(errors.any { it.contains("DLC invalide") })
        assertTrue(errors.any { it.contains("fin de période") })
    }

    @Test
    fun futureSchemaVersion_isRejected() {
        val manager = BackupManager(target, null, context.cacheDir)
        val errors = manager.validate(BackupFile(99, exportedAt = "", inventories = emptyList()), emptySet(), mutableListOf())
        assertTrue(errors.any { it.contains("non prise en charge") })
    }
}
