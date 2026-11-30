package com.fresh7.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [InventoryEntity::class, ProductEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class Fresh7Database : RoomDatabase() {
    abstract fun inventoryDao(): InventoryDao
    abstract fun productDao(): ProductDao
    abstract fun transactionDao(): TransactionDao

    companion object {
        const val NAME = "fresh7.db"

        fun create(context: Context): Fresh7Database =
            Room.databaseBuilder(context.applicationContext, Fresh7Database::class.java, NAME)
                // Journalisation WAL : chaque transaction validée survit à un arrêt brutal.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
