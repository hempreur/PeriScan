package com.periscang20.app.reference

import com.periscang20.app.ocr.LabelAnalyzer
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Rôle d'une colonne d'un fichier importé (magasin, GS1, autre référentiel). */
enum class ColumnRole(val label: String) {
    BARCODE("Code-barres (EAN)"),
    NAME("Nom / libellé"),
    BRAND("Marque"),
    QUANTITY("Quantité / contenance"),
    PRICE("Prix de vente"),
    INTERNAL_CODE("Code article"),
    SHELF("Rayon / famille"),
    CATEGORY("Catégorie"),
    IGNORE("Ignorer"),
}

data class Table(val header: List<String>, val rows: List<List<String>>, val delimiter: Char, val charset: String)

/**
 * Lecture des fichiers tableur exportés en CSV (Excel « CSV UTF-8 » ou « CSV séparateur
 * point-virgule », exports de caisse, fichiers GS1…) et reconnaissance des colonnes.
 */
object TableImport {
    fun read(bytes: ByteArray, maxRows: Int = 500_000): Table {
        val (text, charset) = decode(bytes)
        val lines = text.removePrefix("﻿").lineSequence().filter { it.isNotBlank() }.iterator()
        if (!lines.hasNext()) return Table(emptyList(), emptyList(), ';', charset)
        val first = lines.next()
        val delimiter = listOf(';', '\t', ',', '|').maxByOrNull { d -> first.count { it == d } } ?: ';'
        val header = parseLine(first, delimiter).map { it.trim() }
        val rows = mutableListOf<List<String>>()
        while (lines.hasNext() && rows.size < maxRows) rows += parseLine(lines.next(), delimiter)
        return Table(header, rows, delimiter, charset)
    }

    private fun decode(bytes: ByteArray): Pair<String, String> {
        val utf8 = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            utf8.decode(ByteBuffer.wrap(bytes)).toString() to "UTF-8"
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252")) to "Windows-1252"
        }
    }

    /** Découpe une ligne CSV (guillemets doublés gérés). */
    fun parseLine(line: String, d: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == d && !quoted -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out.map { it.trim() }
    }

    /** Devine le rôle de chaque colonne d'après son titre. */
    fun autoMap(header: List<String>): List<ColumnRole> {
        val used = mutableSetOf<ColumnRole>()
        return header.map { h ->
            val n = LabelAnalyzer.normalize(h).trim()
            val role = RULES.firstOrNull { (_, words) -> words.any { w -> n == w || n.contains(w) } }?.first ?: ColumnRole.IGNORE
            if (role != ColumnRole.IGNORE && role in used) ColumnRole.IGNORE else role.also { used += it }
        }
    }

    // Ordre important : les intitulés les plus explicites sont testés en premier.
    private val RULES: List<Pair<ColumnRole, List<String>>> = listOf(
        ColumnRole.BARCODE to listOf("ean", "gtin", "code barre", "code-barre", "codebarre", "code_barre", "barcode", "upc"),
        ColumnRole.NAME to listOf("libelle", "designation", "denomination", "intitule"),
        ColumnRole.PRICE to listOf("prix de vente", "prix vente", "pvc", "prix ttc", "prix", "price", "tarif"),
        ColumnRole.INTERNAL_CODE to listOf("code article", "code_article", "ref", "reference", "code interne", "code produit", "sku", "plu", "article", "code"),
        ColumnRole.BRAND to listOf("marque", "brand", "fabricant"),
        ColumnRole.QUANTITY to listOf("contenance", "quantite", "conditionnement", "poids", "volume", "quantity", "contenu net"),
        ColumnRole.SHELF to listOf("rayon", "famille", "secteur", "departement", "shelf"),
        ColumnRole.CATEGORY to listOf("categorie", "category", "sous-famille", "sous famille"),
        ColumnRole.NAME to listOf("nom", "description", "product_name", "produit", "name"),
    )

    fun value(row: List<String>, mapping: List<ColumnRole>, role: ColumnRole): String? {
        val i = mapping.indexOf(role)
        return if (i in row.indices) row[i].trim().takeIf { it.isNotEmpty() } else null
    }
}
