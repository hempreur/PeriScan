package com.periscang20.app.data.files

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Stockage local des photos d'étiquettes : un fichier JPEG par produit dans
 * filesDir/photos/<inventaire>/. La base ne contient que le chemin relatif.
 */
class PhotoStore(private val filesDir: File) {

    private val root: File get() = File(filesDir, ROOT)

    fun file(relativePath: String): File = File(filesDir, relativePath)

    fun exists(relativePath: String?): Boolean = relativePath != null && file(relativePath).isFile

    /**
     * Enregistre la photo (JPEG compressé, largeur max 1280 px).
     * @throws IOException si l'espace de stockage est insuffisant ou l'écriture impossible.
     */
    suspend fun save(inventoryId: String, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val dir = File(root, inventoryId).apply { mkdirs() }
        if (dir.usableSpace in 1L until MIN_FREE_BYTES) throw IOException("Espace de stockage insuffisant.")
        val scaled = scaleDown(bitmap, 1280)
        val name = "${UUID.randomUUID()}.jpg"
        val target = File(dir, name)
        val tmp = File(dir, "$name.tmp")
        try {
            tmp.outputStream().use { out ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)) throw IOException("Compression JPEG impossible.")
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) throw IOException("Écriture de la photo impossible.")
        } finally {
            tmp.delete()
            if (scaled !== bitmap) scaled.recycle()
        }
        "$ROOT/$inventoryId/$name"
    }

    /** Copie un flux (restauration de sauvegarde) vers un chemin relatif sûr. */
    fun writeRaw(relativePath: String, bytes: ByteArray) {
        val target = file(relativePath).canonicalFile
        require(target.path.startsWith(root.canonicalPath + File.separator)) { "Chemin de photo invalide." }
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
    }

    /** Copie une photo existante (ex. vers la base produits). Retourne null si impossible. */
    fun copy(relativePath: String, targetFolder: String): String? = runCatching {
        val src = file(relativePath)
        if (!src.isFile) return null
        val dir = File(root, targetFolder).apply { mkdirs() }
        val target = File(dir, "${UUID.randomUUID()}.jpg")
        src.copyTo(target)
        "$ROOT/$targetFolder/${target.name}"
    }.getOrNull()

    fun delete(relativePath: String) {
        runCatching { file(relativePath).delete() }
    }

    fun deleteAll(paths: List<String>) = paths.forEach { delete(it) }

    fun deleteInventoryDir(inventoryId: String) {
        runCatching { File(root, inventoryId).deleteRecursively() }
    }

    fun deleteAllPhotos() {
        runCatching { root.deleteRecursively() }
    }

    companion object {
        const val ROOT = "photos"
        private const val MIN_FREE_BYTES = 5L * 1024 * 1024

        fun scaleDown(src: Bitmap, maxSide: Int): Bitmap {
            val largest = maxOf(src.width, src.height)
            if (largest <= maxSide) return src
            val ratio = maxSide.toFloat() / largest
            return Bitmap.createScaledBitmap(src, (src.width * ratio).toInt(), (src.height * ratio).toInt(), true)
        }
    }
}
