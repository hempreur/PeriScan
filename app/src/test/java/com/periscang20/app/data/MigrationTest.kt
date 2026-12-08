package com.periscang20.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.repository.CatalogRepository
import com.periscang20.app.data.repository.ProductRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Mise à jour de la base installée (v1) vers v2 puis v3 : les données existantes sont conservées et
 * le schéma obtenu est validé par Room (colonnes, clés étrangères, index).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {
    @Test
    fun migrate1To2_keepsData() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration_test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }

        // Base telle que créée par la version 1 de l'application.
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            V1_SCHEMA.forEach { db.execSQL(it) }
            db.execSQL("INSERT INTO inventories VALUES ('inv1','SEMAINE 49',1,20423,20429,2,'IN_PROGRESS',0,2)")
            db.execSQL("INSERT INTO catalog VALUES ('cat1','Jambon blanc','jambon blanc','JAMBON BLANC','Charcuterie','DLC',NULL,1,1,1)")
            db.execSQL("INSERT INTO products VALUES ('p1','inv1','Jambon blanc','OCR',20425,'DLC',5,1,NULL,NULL,'TO_CHECK',5,5,'cat1','Charcuterie')")
            db.execSQL("INSERT INTO products VALUES ('p2','inv1','Beurre','OCR',20424,'DLC',6,2,NULL,'rayon 3','CHECKED',6,6,NULL,NULL)")
            db.version = 1
        }

        val room = Room.databaseBuilder(context, PeriScanDatabase::class.java, name)
            .addMigrations(PeriScanDatabase.MIGRATION_1_2, PeriScanDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        val products = ProductRepository(room, null).getSorted("inv1")
        assertEquals(listOf("Beurre", "Jambon blanc"), products.map { it.name })
        assertEquals("rayon 3", products[0].comment)
        assertEquals("cat1", products[1].catalogId)
        assertNull(products[1].barcode)
        val item = CatalogRepository(room, null).get("cat1")!!
        assertEquals("Charcuterie", item.shelf)
        assertNull(item.priceCents)
        // Les nouveaux champs sont utilisables après la mise à jour.
        CatalogRepository(room, null).update(item.copy(barcode = "3270190207924", priceCents = 299))
        assertEquals("cat1", CatalogRepository(room, null).findByBarcode("3270190207924")?.id)
        // v3 : base de référence disponible.
        val ref = com.periscang20.app.reference.ReferenceRepository(room)
        ref.import(com.periscang20.app.reference.ReferenceSource.STORE,
            sequenceOf(com.periscang20.app.reference.ReferenceRow("3270190207924", "Jambon blanc x4", null, null, null)), "test", false)
        assertEquals("Jambon blanc x4", ref.lookup("3270190207924")?.name)
        room.close()
        context.deleteDatabase(name)
    }

    companion object {
        /** Schéma généré par Room pour la version 1 (PeriScanDatabase v1). */
        val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `inventories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `periodStart` INTEGER NOT NULL, `periodEnd` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `state` TEXT NOT NULL, `archived` INTEGER NOT NULL, `lastScanOrder` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_inventories_archived` ON `inventories` (`archived`)",
            "CREATE INDEX IF NOT EXISTS `index_inventories_updatedAt` ON `inventories` (`updatedAt`)",
            "CREATE TABLE IF NOT EXISTS `catalog` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `nameKey` TEXT NOT NULL, `ocrText` TEXT NOT NULL, `shelf` TEXT, `defaultDateType` TEXT NOT NULL, `photoPath` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `timesScanned` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_catalog_nameKey` ON `catalog` (`nameKey`)",
            "CREATE INDEX IF NOT EXISTS `index_catalog_shelf` ON `catalog` (`shelf`)",
            "CREATE TABLE IF NOT EXISTS `products` (`id` TEXT NOT NULL, `inventoryId` TEXT NOT NULL, `name` TEXT NOT NULL, `ocrText` TEXT NOT NULL, `expiryDate` INTEGER NOT NULL, `dateType` TEXT NOT NULL, `scannedAt` INTEGER NOT NULL, `scanOrder` INTEGER NOT NULL, `photoPath` TEXT, `comment` TEXT, `handling` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL DEFAULT 0, `catalogId` TEXT, `shelf` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`inventoryId`) REFERENCES `inventories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`catalogId`) REFERENCES `catalog`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
            "CREATE INDEX IF NOT EXISTS `index_products_inventoryId` ON `products` (`inventoryId`)",
            "CREATE INDEX IF NOT EXISTS `index_products_catalogId` ON `products` (`catalogId`)",
            "CREATE INDEX IF NOT EXISTS `index_products_inventoryId_expiryDate_scanOrder` ON `products` (`inventoryId`, `expiryDate`, `scanOrder`)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_products_inventoryId_scanOrder` ON `products` (`inventoryId`, `scanOrder`)",
        )
    }
}
