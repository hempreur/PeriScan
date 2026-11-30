package com.fresh7.app.backup

import com.fresh7.app.BuildConfig
import com.fresh7.app.data.db.Fresh7Database
import com.fresh7.app.data.db.InventoryEntity
import com.fresh7.app.data.db.ProductEntity
import com.fresh7.app.data.files.PhotoStore
import com.fresh7.app.domain.model.DateType
import com.fresh7.app.domain.model.Handling
import com.fresh7.app.domain.model.InventoryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Sauvegarde et restauration complètes.
 *
 * Archive ZIP :
 *  - backup.json   : inventaires + produits (format [BackupFile]) ;
 *  - checksum.txt  : SHA-256 de backup.json (contrôle d'intégrité) ;
 *  - photos/...    : photos des étiquettes (si demandé).
 * Un fichier .json seul (sans photos) est également accepté à l'import.
 *
 * Rien n'est écrit en base avant vérification complète ; l'écriture se fait en une
 * seule transaction Room (tout ou rien).
 */
class BackupManager(
    private val db: Fresh7Database,
    private val photoStore: PhotoStore?,
    private val tempDir: File? = null,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    // ------------------------------------------------------------------ Export

    suspend fun buildBackup(includePhotoRefs: Boolean): BackupFile = withContext(Dispatchers.IO) {
        val inventories = db.inventoryDao().getAll()
        val products = db.productDao().getAll().groupBy { it.inventoryId }
        BackupFile(
            schemaVersion = SCHEMA_VERSION,
            appVersion = BuildConfig.VERSION_NAME,
            exportedAt = Instant.now().toString(),
            inventories = inventories.map { inv ->
                BackupInventory(
                    id = inv.id,
                    name = inv.name,
                    createdAt = Instant.ofEpochMilli(inv.createdAt).toString(),
                    periodStart = LocalDate.ofEpochDay(inv.periodStart).toString(),
                    periodEnd = LocalDate.ofEpochDay(inv.periodEnd).toString(),
                    updatedAt = Instant.ofEpochMilli(inv.updatedAt).toString(),
                    state = inv.state,
                    archived = inv.archived,
                    lastScanOrder = inv.lastScanOrder,
                    products = (products[inv.id] ?: emptyList()).sortedBy { it.scanOrder }.map { p ->
                        BackupProduct(
                            id = p.id,
                            name = p.name,
                            ocrText = p.ocrText,
                            expiryDate = LocalDate.ofEpochDay(p.expiryDate).toString(),
                            dateType = p.dateType,
                            scannedAt = Instant.ofEpochMilli(p.scannedAt).toString(),
                            scanOrder = p.scanOrder,
                            photo = p.photoPath?.takeIf { includePhotoRefs && photoStore?.exists(it) == true },
                            comment = p.comment,
                            handling = p.handling,
                            createdAt = Instant.ofEpochMilli(p.createdAt).toString(),
                            updatedAt = Instant.ofEpochMilli(p.updatedAt).toString(),
                        )
                    },
                )
            },
        )
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    /** Écrit une sauvegarde complète (ZIP). Retourne le nombre de produits sauvegardés. */
    suspend fun exportZip(out: OutputStream, includePhotos: Boolean): Int = withContext(Dispatchers.IO) {
        val backup = buildBackup(includePhotos)
        val bytes = encode(backup).toByteArray(Charsets.UTF_8)
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY)); zip.write(bytes); zip.closeEntry()
            zip.putNextEntry(ZipEntry(CHECKSUM_ENTRY)); zip.write(sha256(bytes).toByteArray()); zip.closeEntry()
            if (includePhotos && photoStore != null) {
                backup.inventories.flatMap { it.products }.mapNotNull { it.photo }.distinct().forEach { path ->
                    val f = photoStore.file(path)
                    if (f.isFile) {
                        zip.putNextEntry(ZipEntry(path))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
        backup.inventories.sumOf { it.products.size }
    }

    // ------------------------------------------------------------------ Import

    /** Lit et vérifie une sauvegarde (ZIP ou JSON) sans rien modifier. */
    suspend fun read(input: InputStream): BackupPreview = withContext(Dispatchers.IO) {
        val buffered = BufferedInputStream(input)
        buffered.mark(4)
        val head = ByteArray(2)
        val n = buffered.read(head)
        buffered.reset()
        val isZip = n == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()

        if (!isZip) {
            val text = buffered.readBytes().toString(Charsets.UTF_8)
            return@withContext inspect(text, checksum = null, extractedDir = null, photoEntries = emptySet())
        }

        val dir = File(tempDir ?: File(System.getProperty("java.io.tmpdir") ?: "/tmp"), "import_${UUID.randomUUID()}")
        dir.mkdirs()
        var jsonText: String? = null
        var checksum: String? = null
        val photos = mutableSetOf<String>()
        ZipInputStream(buffered).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory) continue
                when {
                    name == JSON_ENTRY -> jsonText = zip.readBytes().toString(Charsets.UTF_8)
                    name == CHECKSUM_ENTRY -> checksum = zip.readBytes().toString(Charsets.UTF_8).trim()
                    name.startsWith("${PhotoStore.ROOT}/") && isSafeEntry(name) -> {
                        val target = File(dir, name).canonicalFile
                        if (target.path.startsWith(dir.canonicalPath + File.separator)) {
                            target.parentFile?.mkdirs()
                            target.outputStream().use { zip.copyTo(it) }
                            photos += name
                        }
                    }
                }
            }
        }
        val text = jsonText
            ?: return@withContext BackupPreview(
                file = BackupFile(SCHEMA_VERSION, exportedAt = "", inventories = emptyList()),
                errors = listOf("Le fichier ne contient pas de sauvegarde FRESH7 (backup.json absent)."),
                warnings = emptyList(), inventoryCount = 0, productCount = 0, photoCount = 0,
                conflictingInventoryIds = emptySet(), extractedDir = dir,
            )
        inspect(text, checksum, dir, photos)
    }

    private suspend fun inspect(text: String, checksum: String?, extractedDir: File?, photoEntries: Set<String>): BackupPreview {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        if (checksum != null && checksum != sha256(text.toByteArray(Charsets.UTF_8))) {
            errors += "Contrôle d'intégrité échoué : le fichier de sauvegarde est corrompu ou a été modifié."
        }
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: Exception) {
            return BackupPreview(
                BackupFile(SCHEMA_VERSION, exportedAt = "", inventories = emptyList()),
                errors + "Fichier illisible : ${e.message?.take(160)}", warnings, 0, 0, 0, emptySet(), extractedDir,
            )
        }
        errors += validate(file, photoEntries, warnings)
        val existing = db.inventoryDao().getAllIds().toSet()
        val conflicts = file.inventories.map { it.id }.filter { it in existing }.toSet()
        return BackupPreview(
            file = file,
            errors = errors,
            warnings = warnings,
            inventoryCount = file.inventories.size,
            productCount = file.inventories.sumOf { it.products.size },
            photoCount = file.inventories.flatMap { it.products }.count { it.photo != null && it.photo in photoEntries },
            conflictingInventoryIds = conflicts,
            extractedDir = extractedDir,
        )
    }

    /** Vérifications d'intégrité (pures) : retourne la liste des erreurs bloquantes. */
    fun validate(file: BackupFile, photoEntries: Set<String>, warnings: MutableList<String>): List<String> {
        val errors = mutableListOf<String>()
        if (file.app != "FRESH7") errors += "Ce fichier n'est pas une sauvegarde FRESH7."
        if (file.schemaVersion < 1 || file.schemaVersion > SCHEMA_VERSION) {
            errors += "Version de sauvegarde ${file.schemaVersion} non prise en charge (max $SCHEMA_VERSION). Mettez l'application à jour."
        }
        val invIds = mutableSetOf<String>()
        val productIds = mutableSetOf<String>()
        for (inv in file.inventories) {
            val label = "Inventaire « ${inv.name} »"
            if (inv.id.isBlank()) errors += "$label : identifiant manquant."
            if (!invIds.add(inv.id)) errors += "$label : identifiant en double (${inv.id})."
            if (inv.name.isBlank()) errors += "Inventaire ${inv.id} : nom manquant."
            val start = parseDate(inv.periodStart)
            val end = parseDate(inv.periodEnd)
            if (start == null || end == null) errors += "$label : période invalide."
            else if (end.isBefore(start)) errors += "$label : la fin de période précède le début."
            if (parseInstant(inv.createdAt) == null || parseInstant(inv.updatedAt) == null) errors += "$label : dates de création/modification invalides."
            if (runCatching { InventoryState.valueOf(inv.state) }.isFailure) errors += "$label : état « ${inv.state} » inconnu."
            val orders = mutableSetOf<Long>()
            for (p in inv.products) {
                val pl = "$label, produit « ${p.name} »"
                if (p.id.isBlank()) errors += "$pl : identifiant manquant."
                if (!productIds.add(p.id)) errors += "$pl : identifiant produit en double (${p.id})."
                if (p.scanOrder < 1) errors += "$pl : numéro d'ordre de scan invalide."
                if (!orders.add(p.scanOrder)) errors += "$pl : numéro d'ordre de scan ${p.scanOrder} en double."
                if (parseDate(p.expiryDate) == null) errors += "$pl : DLC invalide (${p.expiryDate})."
                if (parseInstant(p.scannedAt) == null) errors += "$pl : date de scan invalide."
                if (parseInstant(p.createdAt) == null) errors += "$pl : date de création invalide."
                if (runCatching { DateType.valueOf(p.dateType) }.isFailure) warnings += "$pl : type de date inconnu, remplacé par « Non identifié »."
                if (runCatching { Handling.valueOf(p.handling) }.isFailure) warnings += "$pl : état de traitement inconnu, remplacé par « À traiter »."
                if (p.photo != null && p.photo !in photoEntries) warnings += "$pl : photo absente de la sauvegarde."
            }
            val maxOrder = orders.maxOrNull() ?: 0
            if (inv.lastScanOrder < maxOrder) warnings += "$label : compteur de scan corrigé ($maxOrder)."
        }
        return errors
    }

    /** Applique une sauvegarde vérifiée. Échoue sans rien modifier si la sauvegarde est invalide. */
    suspend fun apply(preview: BackupPreview, mode: ImportMode): ImportResult = withContext(Dispatchers.IO) {
        check(preview.isValid) { "La sauvegarde contient des erreurs : import refusé." }
        val selected = when (mode) {
            ImportMode.REPLACE -> preview.file.inventories
            ImportMode.MERGE -> preview.file.inventories.filter { it.id !in preview.conflictingInventoryIds }
        }
        val dir = preview.extractedDir
        val photoAvailable = { path: String? -> path != null && dir != null && File(dir, path).isFile }

        val existingProductIds = if (mode == ImportMode.MERGE) db.productDao().getAll().map { it.id }.toSet() else emptySet()
        val inventories = selected.map { inv ->
            val maxOrder = inv.products.maxOfOrNull { it.scanOrder } ?: 0
            InventoryEntity(
                id = inv.id,
                name = inv.name,
                createdAt = Instant.parse(inv.createdAt).toEpochMilli(),
                periodStart = LocalDate.parse(inv.periodStart).toEpochDay(),
                periodEnd = LocalDate.parse(inv.periodEnd).toEpochDay(),
                updatedAt = Instant.parse(inv.updatedAt).toEpochMilli(),
                state = inv.state,
                archived = inv.archived,
                lastScanOrder = maxOf(inv.lastScanOrder, maxOrder),
            )
        }
        val products = selected.flatMap { inv ->
            inv.products.map { p ->
                ProductEntity(
                    // Fusion : un identifiant produit déjà présent reçoit un nouvel identifiant.
                    id = if (p.id in existingProductIds) UUID.randomUUID().toString() else p.id,
                    inventoryId = inv.id,
                    name = p.name,
                    ocrText = p.ocrText,
                    expiryDate = LocalDate.parse(p.expiryDate).toEpochDay(),
                    dateType = runCatching { DateType.valueOf(p.dateType) }.getOrDefault(DateType.UNKNOWN).name,
                    scannedAt = Instant.parse(p.scannedAt).toEpochMilli(),
                    scanOrder = p.scanOrder,
                    photoPath = p.photo?.takeIf { photoAvailable(it) },
                    comment = p.comment,
                    handling = runCatching { Handling.valueOf(p.handling) }.getOrDefault(Handling.TO_CHECK).name,
                    createdAt = Instant.parse(p.createdAt).toEpochMilli(),
                    updatedAt = parseInstant(p.updatedAt)?.toEpochMilli() ?: Instant.parse(p.createdAt).toEpochMilli(),
                )
            }
        }

        val previousPhotos = if (mode == ImportMode.REPLACE) db.productDao().getAll().mapNotNull { it.photoPath } else emptyList()
        when (mode) {
            ImportMode.REPLACE -> db.transactionDao().replaceAll(inventories, products)
            ImportMode.MERGE -> db.transactionDao().insertBatch(inventories, products)
        }

        // Les photos sont copiées après la validation de la transaction.
        var copied = 0
        if (mode == ImportMode.REPLACE) {
            // Les photos des données remplacées ne sont plus référencées : on les efface.
            val kept = products.mapNotNull { it.photoPath }.toSet()
            photoStore?.deleteAll(previousPhotos.filter { it !in kept })
        }
        if (dir != null && photoStore != null) {
            products.mapNotNull { it.photoPath }.forEach { path ->
                val src = File(dir, path)
                if (src.isFile) { photoStore.writeRaw(path, src.readBytes()); copied++ }
            }
        }
        dir?.deleteRecursively()
        ImportResult(inventories.size, products.size, preview.file.inventories.size - selected.size, copied)
    }

    fun discard(preview: BackupPreview) {
        preview.extractedDir?.deleteRecursively()
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val JSON_ENTRY = "backup.json"
        const val CHECKSUM_ENTRY = "checksum.txt"

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        private fun isSafeEntry(name: String) = !name.contains("..") && !name.startsWith("/") && !name.contains('\\')
        private fun parseDate(s: String) = runCatching { LocalDate.parse(s) }.getOrNull()
        private fun parseInstant(s: String) = runCatching { Instant.parse(s) }.getOrNull()
    }
}
