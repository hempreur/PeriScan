package com.periscang20.app.data.repository

import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.db.toDomain
import com.periscang20.app.data.db.toEntity
import com.periscang20.app.data.files.PhotoStore
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.domain.model.InventoryState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class InventoryRepository(
    private val db: PeriScanDatabase,
    private val photoStore: PhotoStore?,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val dao = db.inventoryDao()

    fun observeAll(): Flow<List<Inventory>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observe(id: String): Flow<Inventory?> = dao.observe(id).map { it?.toDomain() }

    suspend fun get(id: String): Inventory? = dao.get(id)?.toDomain()

    suspend fun create(name: String, start: LocalDate, end: LocalDate): Inventory {
        require(name.isNotBlank()) { "Le nom de l'inventaire est obligatoire." }
        require(!end.isBefore(start)) { "La date de fin doit être postérieure ou égale à la date de début." }
        val now = Instant.now(clock)
        val inventory = Inventory(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            createdAt = now,
            periodStart = start,
            periodEnd = end,
            updatedAt = now,
            state = InventoryState.IN_PROGRESS,
            archived = false,
            lastScanOrder = 0,
        )
        dao.insert(inventory.toEntity())
        return inventory
    }

    suspend fun rename(id: String, name: String) = modify(id) {
        require(name.isNotBlank()) { "Le nom de l'inventaire est obligatoire." }
        it.copy(name = name.trim())
    }

    /** Modifie la période. Les DLC existantes ne sont jamais modifiées. */
    suspend fun updatePeriod(id: String, start: LocalDate, end: LocalDate) = modify(id) {
        require(!end.isBefore(start)) { "La date de fin doit être postérieure ou égale à la date de début." }
        it.copy(periodStart = start, periodEnd = end)
    }

    suspend fun complete(id: String) = modify(id) { it.copy(state = InventoryState.COMPLETED) }

    suspend fun reopen(id: String) = modify(id) { it.copy(state = InventoryState.IN_PROGRESS, archived = false) }

    suspend fun setArchived(id: String, archived: Boolean) = modify(id) { it.copy(archived = archived) }

    /** Supprime l'inventaire, ses produits (cascade) et leurs photos. */
    suspend fun delete(id: String) {
        val photos = db.productDao().photoPaths(id)
        dao.delete(id)
        photoStore?.deleteAll(photos)
        photoStore?.deleteInventoryDir(id)
    }

    private suspend fun modify(id: String, change: (Inventory) -> Inventory) {
        val current = dao.get(id)?.toDomain() ?: throw IllegalStateException("Inventaire introuvable.")
        val updated = change(current).copy(updatedAt = Instant.now(clock))
        dao.update(updated.toEntity())
    }
}
