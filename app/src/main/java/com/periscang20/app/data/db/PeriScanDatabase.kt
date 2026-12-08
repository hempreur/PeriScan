package com.periscang20.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        InventoryEntity::class, ProductEntity::class, CatalogItemEntity::class,
        ReferenceProductEntity::class, ReferenceSourceEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class PeriScanDatabase : RoomDatabase() {
    abstract fun inventoryDao(): InventoryDao
    abstract fun productDao(): ProductDao
    abstract fun transactionDao(): TransactionDao
    abstract fun catalogDao(): CatalogDao
    abstract fun referenceDao(): ReferenceDao

    companion object {
        const val NAME = "periscang20.db"

        /**
         * v2 : étiquettes de prix en rayon — code-barres, code interne et prix sur les fiches
         * de la base produits et sur les produits scannés. Aucune donnée existante n'est modifiée.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `catalog` ADD COLUMN `barcode` TEXT")
                db.execSQL("ALTER TABLE `catalog` ADD COLUMN `internalCode` TEXT")
                db.execSQL("ALTER TABLE `catalog` ADD COLUMN `priceCents` INTEGER")
                db.execSQL("ALTER TABLE `catalog` ADD COLUMN `unitPrice` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalog_barcode` ON `catalog` (`barcode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalog_internalCode` ON `catalog` (`internalCode`)")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `barcode` TEXT")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `internalCode` TEXT")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `priceCents` INTEGER")
            }
        }

        /** v3 : base de référence des produits (Open Food Facts, fichiers magasin / GS1). */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reference_products` (`gtin` TEXT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT, " +
                        "`quantity` TEXT, `category` TEXT, `source` TEXT NOT NULL, `priority` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`gtin`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reference_products_source` ON `reference_products` (`source`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reference_sources` (`source` TEXT NOT NULL, `label` TEXT NOT NULL, " +
                        "`version` TEXT NOT NULL, `count` INTEGER NOT NULL, `importedAt` INTEGER NOT NULL, PRIMARY KEY(`source`))",
                )
            }
        }

        fun create(context: Context): PeriScanDatabase =
            Room.databaseBuilder(context.applicationContext, PeriScanDatabase::class.java, NAME)
                // Journalisation WAL : chaque transaction validée survit à un arrêt brutal.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
