package com.periscang20.app.data.db

import com.periscang20.app.domain.model.CatalogItem
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.Handling
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.domain.model.InventoryState
import com.periscang20.app.domain.model.Product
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
    catalogId = catalogId,
    shelf = shelf,
    barcode = barcode,
    internalCode = internalCode,
    priceCents = priceCents,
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
    catalogId = catalogId,
    shelf = shelf,
    barcode = barcode,
    internalCode = internalCode,
    priceCents = priceCents,
)

fun CatalogItemEntity.toDomain() = CatalogItem(
    id = id,
    name = name,
    ocrText = ocrText,
    shelf = shelf,
    defaultDateType = runCatching { DateType.valueOf(defaultDateType) }.getOrDefault(DateType.DLC),
    photoPath = photoPath,
    createdAt = Instant.ofEpochMilli(createdAt),
    updatedAt = Instant.ofEpochMilli(updatedAt),
    timesScanned = timesScanned,
    barcode = barcode,
    internalCode = internalCode,
    priceCents = priceCents,
    unitPrice = unitPrice,
)

fun CatalogItem.toEntity() = CatalogItemEntity(
    id = id,
    name = name,
    nameKey = com.periscang20.app.ocr.LabelAnalyzer.normalize(name).trim(),
    ocrText = ocrText,
    shelf = shelf,
    defaultDateType = defaultDateType.name,
    photoPath = photoPath,
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
    timesScanned = timesScanned,
    barcode = barcode,
    internalCode = internalCode,
    priceCents = priceCents,
    unitPrice = unitPrice,
)
