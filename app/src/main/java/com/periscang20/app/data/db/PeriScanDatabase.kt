package com.periscang20.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [InventoryEntity::class, ProductEntity::class, CatalogItemEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class PeriScanDatabase : RoomDatabase() {
    abstract fun inventoryDao(): InventoryDao
    abstract fun productDao(): ProductDao
    abstract fun transactionDao(): TransactionDao
    abstract fun catalogDao(): CatalogDao

    companion object {
        const val NAME = "periscang20.db"

        fun create(context: Context): PeriScanDatabase =
            Room.databaseBuilder(context.applicationContext, PeriScanDatabase::class.java, NAME)
                // Journalisation WAL : chaque transaction validée survit à un arrêt brutal.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
