package com.fresh7.app.data.db

import com.fresh7.app.domain.model.DateType
import com.fresh7.app.domain.model.Handling
import com.fresh7.app.domain.model.Inventory
import com.fresh7.app.domain.model.InventoryState
import com.fresh7.app.domain.model.Product
import java.time.Instant
import java.time.LocalDate

fun InventoryEntity.toDomain() = Inventory(
    id = id,
    name = name,
    createdAt = Instant.ofEpochMilli(createdAt),
    periodStart = LocalDate.ofEpochDay(periodStart),
    periodEnd = LocalDate.ofEpochDay(periodEnd),
    updatedAt = Instant.ofEpochMilli(updatedAt),
    state = runCatching { InventoryState.valueOf(state) }.getOrDefault(InventoryState.IN_PROGRESS),
    archived = archived,
    lastScanOrder = lastScanOrder,
)

fun Inventory.toEntity() = InventoryEntity(
    id = id,
    name = name,
    createdAt = createdAt.toEpochMilli(),
    periodStart = periodStart.toEpochDay(),
    periodEnd = periodEnd.toEpochDay(),
    updatedAt = updatedAt.toEpochMilli(),
    state = state.name,
    archived = archived,
    lastScanOrder = lastScanOrder,
)

fun ProductEntity.toDomain() = Product(
    id = id,
    inventoryId = inventoryId,
    name = name,
    ocrText = ocrText,
    expiryDate = LocalDate.ofEpochDay(expiryDate),
    dateType = runCatching { DateType.valueOf(dateType) }.getOrDefault(DateType.UNKNOWN),
    scannedAt = Instant.ofEpochMilli(scannedAt),
    scanOrder = scanOrder,
    photoPath = photoPath,
    comment = comment,
    handling = runCatching { Handling.valueOf(handling) }.getOrDefault(Handling.TO_CHECK),
    createdAt = Instant.ofEpochMilli(createdAt),
    updatedAt = Instant.ofEpochMilli(updatedAt),
)

fun Product.toEntity() = ProductEntity(
    id = id,
    inventoryId = inventoryId,
    name = name,
    ocrText = ocrText,
    expiryDate = expiryDate.toEpochDay(),
    dateType = dateType.name,
    scannedAt = scannedAt.toEpochMilli(),
    scanOrder = scanOrder,
    photoPath = photoPath,
    comment = comment,
    handling = handling.name,
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
)
