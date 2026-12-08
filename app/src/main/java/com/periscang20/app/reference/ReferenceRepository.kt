package com.periscang20.app.reference

import com.periscang20.app.BuildConfig
import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.db.ReferenceProductEntity
import com.periscang20.app.data.db.ReferenceSourceEntity
import com.periscang20.app.ocr.Ean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext

/** Sources de la base de référence, par priorité décroissante (dédoublonnage par code-barres). */
enum class ReferenceSource(val label: String, val priority: Int) {
    STORE("Fichier du magasin", 100),
    GS1("Fichier GS1 / CodeOnline", 80),
    OTHER("Autre référentiel", 60),
    OPEN_FOOD_FACTS("Open Food Facts (pack France – frais)", 50),
    OPEN_FOOD_FACTS_ONLINE("Open Food Facts (recherche en ligne)", 40),
}

/** Produit de référence trouvé pour un code-barres. */
data class ReferenceProduct(
    val gtin: String,
    val name: String,
    val brand: String?,
    val quantity: String?,
    val category: String?,
    val source: ReferenceSource,
) {
    /** Nom proposé pour la fiche : « Nom (quantité) ». */
    val displayName: String
        get() = buildString {
            append(name)
            if (!quantity.isNullOrBlank() && !name.contains(quantity, ignoreCase = true)) append(" ").append(quantity)
        }.trim()
}

data class ReferenceRow(val gtin: String, val name: String, val brand: String?, val quantity: String?, val category: String?)

data class ImportStats(val read: Int, val stored: Int, val skippedDuplicates: Int, val invalid: Int)

/**
 * Base de référence des produits : complète la base produits du magasin en proposant le nom
 * d'un produit à partir de son code-barres. Les doublons (même code-barres dans plusieurs
 * sources) sont éliminés : seule la ligne de la source la plus prioritaire est conservée.
 */
class ReferenceRepository(private val db: PeriScanDatabase) {
    private val dao = db.referenceDao()
    private val json = Json { ignoreUnknownKeys = true }

    fun observeSources(): Flow<List<ReferenceSourceEntity>> = dao.observeSources()
    fun observeTotal(): Flow<Int> = dao.observeTotal()

    suspend fun lookup(code: String?): ReferenceProduct? {
        val gtin = code?.trim()?.takeIf { it.isNotEmpty() }?.let { Ean.normalize(it) } ?: return null
        val e = dao.get(gtin) ?: return null
        return ReferenceProduct(
            e.gtin, e.name, e.brand, e.quantity, e.category,
            runCatching { ReferenceSource.valueOf(e.source) }.getOrDefault(ReferenceSource.OTHER),
        )
    }

    /**
     * Importe des lignes pour une source. Les lignes d'une source moins prioritaire ne
     * remplacent jamais celles d'une source plus prioritaire.
     * @param replaceSource supprime d'abord les anciennes lignes de cette source (mise à jour).
     */
    suspend fun import(
        source: ReferenceSource,
        rows: Sequence<ReferenceRow>,
        version: String,
        replaceSource: Boolean,
        onProgress: (Int) -> Unit = {},
    ): ImportStats = withContext(Dispatchers.IO) {
        if (replaceSource) dao.deleteSource(source.name)
        var read = 0; var stored = 0; var skipped = 0; var invalid = 0
        val now = System.currentTimeMillis()
        rows.chunked(BATCH).forEach { chunk ->
            coroutineContext.ensureActive()
            val valid = chunk.mapNotNull { r ->
                read++
                val gtin = Ean.normalize(r.gtin)
                if (gtin.length < 6 || r.name.isBlank()) { invalid++; null }
                else ReferenceProductEntity(gtin, r.name.trim().take(160), r.brand?.trim()?.take(80)?.ifBlank { null },
                    r.quantity?.trim()?.take(40)?.ifBlank { null }, r.category?.trim()?.take(80)?.ifBlank { null },
                    source.name, source.priority, now)
            }.distinctBy { it.gtin }
            val existing = dao.priorities(valid.map { it.gtin }).associate { it.gtin to it.priority }
            val keep = valid.filter { (existing[it.gtin] ?: Int.MIN_VALUE) <= source.priority }
            skipped += valid.size - keep.size
            if (keep.isNotEmpty()) dao.upsertAll(keep)
            stored += keep.size
            onProgress(read)
        }
        dao.upsertSource(ReferenceSourceEntity(source.name, source.label, version, dao.countSource(source.name), now))
        ImportStats(read, stored, skipped, invalid)
    }

    suspend fun deleteSource(source: ReferenceSource) = withContext(Dispatchers.IO) {
        dao.deleteSource(source.name)
        dao.deleteSourceInfo(source.name)
    }

    // ------------------------------------------------------------- Open Food Facts

    data class PackManifest(val version: String, val count: Int, val sha256: String, val bytes: Long)

    suspend fun fetchManifest(): PackManifest = withContext(Dispatchers.IO) {
        val text = open(MANIFEST_URL).use { it.readBytes().toString(Charsets.UTF_8) }
        val o = json.parseToJsonElement(text).jsonObject
        PackManifest(
            version = o["version"]?.jsonPrimitive?.content.orEmpty(),
            count = o["count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
            sha256 = o["sha256"]?.jsonPrimitive?.content.orEmpty(),
            bytes = o["bytes"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
        )
    }

    /**
     * Télécharge et importe le pack « Open Food Facts – France – produits frais » (Wi-Fi conseillé).
     * L'intégrité est vérifiée (SHA-256) : en cas d'écart, rien n'est conservé.
     */
    suspend fun downloadOpenFoodFacts(onProgress: (String) -> Unit): ImportStats = withContext(Dispatchers.IO) {
        onProgress("Lecture du manifeste…")
        val manifest = fetchManifest()
        onProgress("Téléchargement du pack (${manifest.count} produits)…")
        val digest = MessageDigest.getInstance("SHA-256")
        val stats = open(PACK_URL).use { raw ->
            val hashed = DigestInputStream(raw, digest)
            val reader = BufferedReader(InputStreamReader(GZIPInputStream(hashed), Charsets.UTF_8), 1 shl 16)
            val rows = parseTsvPack(reader)
            import(ReferenceSource.OPEN_FOOD_FACTS, rows, manifest.version, replaceSource = true) { n ->
                onProgress("Import : $n / ${manifest.count} produits…")
            }.also { while (hashed.read(ByteArray(8192)) >= 0) { /* fin du flux pour le contrôle */ } }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (manifest.sha256.isNotBlank() && sha != manifest.sha256) {
            deleteSource(ReferenceSource.OPEN_FOOD_FACTS)
            throw IOException("Fichier téléchargé corrompu (contrôle d'intégrité). Réessayez.")
        }
        stats
    }

    /**
     * Recherche en ligne d'un code inconnu (API Open Food Facts). Le résultat est conservé
     * dans la base de référence pour les prochains scans. Retourne null hors connexion.
     */
    /** Explication affichée quand un code n'est trouvé dans aucune base de référence. */
    suspend fun notFoundMessage(code: String, online: Boolean): String {
        val gtin = Ean.normalize(code)
        val total = runCatching { dao.total() }.getOrDefault(0)
        return when {
            gtin.length == 13 && gtin.startsWith("2") ->
                "Code $code : code interne au magasin (produit à la coupe, au poids ou prix variable), absent des bases de référence. Saisissez le nom."
            !gtin.all { it.isDigit() } || gtin.length !in setOf(8, 13) ->
                "Code $code : ce n'est pas un code EAN produit, il ne peut pas être cherché dans les bases de référence."
            total == 0 && !online -> "Code $code : aucune base de référence chargée (Paramètres → Bases de référence)."
            online -> "Code $code introuvable dans les bases de référence et sur Open Food Facts en ligne."
            else -> "Code $code introuvable dans les bases de référence (recherche en ligne désactivée)."
        }
    }

    /** Base du téléphone d'abord, puis (si autorisé) recherche en ligne ; jamais d'exception. */
    suspend fun suggest(code: String?, online: Boolean): ReferenceProduct? {
        if (code.isNullOrBlank()) return null
        val local = runCatching { lookup(code) }.getOrNull()
        if (local != null || !online) return local
        return runCatching { lookupOnline(code) }.getOrNull()
    }

    suspend fun lookupOnline(code: String): ReferenceProduct? = withContext(Dispatchers.IO) {
        val gtin = Ean.normalize(code)
        if (!gtin.all { it.isDigit() } || gtin.length < 8) return@withContext null
        val text = runCatching {
            open("$API_URL$gtin.json?fields=code,product_name,product_name_fr,generic_name_fr,brands,quantity,categories", 4_000)
                .use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return@withContext null
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return@withContext null
        val p = root["product"]?.jsonObject ?: return@withContext null
        fun f(k: String) = p[k]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
        val name = f("product_name_fr") ?: f("product_name") ?: f("generic_name_fr") ?: return@withContext null
        val row = ReferenceRow(gtin, name, f("brands")?.substringBefore(','), f("quantity"), f("categories")?.substringAfterLast(',')?.trim())
        import(ReferenceSource.OPEN_FOOD_FACTS_ONLINE, sequenceOf(row), "en ligne", replaceSource = false)
        lookup(gtin)
    }

    private fun open(url: String, timeoutMs: Int = 20_000): InputStream {
        var current = URL(url)
        repeat(5) {
            val c = current.openConnection() as HttpURLConnection
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs * 3
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "PeriScanG20/${BuildConfig.VERSION_NAME} (Android; contrôle DLC magasin)")
            val code = c.responseCode
            if (code in 300..399) {
                current = URL(current, c.getHeaderField("Location") ?: throw IOException("Redirection invalide"))
                c.disconnect()
                return@repeat
            }
            if (code != 200) throw IOException("Serveur indisponible (HTTP $code)")
            return c.inputStream
        }
        throw IOException("Trop de redirections")
    }

    companion object {
        // Android 10 (SQLite 3.22) limite une requête à 999 paramètres.
        private const val BATCH = 900
        const val PACK_URL = "https://github.com/hempreur/PeriScan/releases/download/reference-off/off-fr-frais.tsv.gz"
        const val MANIFEST_URL = "https://github.com/hempreur/PeriScan/releases/download/reference-off/manifest.json"
        const val API_URL = "https://world.openfoodfacts.org/api/v2/product/"

        /** Lecture du pack TSV : gtin, name, brand, quantity, category (en-tête sur la 1re ligne). */
        fun parseTsvPack(reader: BufferedReader): Sequence<ReferenceRow> = sequence {
            val header = reader.readLine()?.split('\t') ?: return@sequence
            val idx = { n: String -> header.indexOf(n) }
            val g = idx("gtin"); val n = idx("name"); val b = idx("brand"); val q = idx("quantity"); val c = idx("category")
            while (true) {
                val line = reader.readLine() ?: break
                val f = line.split('\t')
                fun at(i: Int) = if (i in f.indices) f[i] else ""
                yield(ReferenceRow(at(g), at(n), at(b), at(q), at(c)))
            }
        }
    }
}
