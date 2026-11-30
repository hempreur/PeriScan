package com.periscang20.app.backup

import com.periscang20.app.domain.ExpiryStatusCalculator
import com.periscang20.app.domain.ProductOrdering
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.domain.model.Product
import com.periscang20.app.ui.common.Formats
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.time.LocalDate

/**
 * Export CSV pour Excel (France) : UTF-8 avec BOM, séparateur « ; », dates JJ/MM/AAAA.
 * Les lignes respectent le tri officiel (DLC puis ordre de scan).
 */
class CsvExporter {
    fun write(out: OutputStream, inventory: Inventory, products: List<Product>, today: LocalDate, nearDays: Int) {
        val writer = OutputStreamWriter(out, Charsets.UTF_8)
        writer.write("﻿")
        writer.write(
            listOf(
                "N°", "Ordre de scan", "Nom du produit", "Rayon", "Prix", "Code-barres", "Code ident.", "DLC", "Type de date", "État DLC",
                "Traitement", "Date du scan", "Commentaire", "Inventaire", "Période", "Texte OCR",
            ).joinToString(";") { escape(it) },
        )
        writer.write("\r\n")
        val period = "${Formats.date(inventory.periodStart)} - ${Formats.date(inventory.periodEnd)}"
        ProductOrdering.sort(products).forEachIndexed { i, p ->
            val row = listOf(
                (i + 1).toString(),
                p.scanOrder.toString(),
                p.name,
                p.shelf.orEmpty(),
                p.priceCents?.let { com.periscang20.app.ui.common.Prices.format(it) }.orEmpty(),
                p.barcode.orEmpty(),
                p.internalCode.orEmpty(),
                Formats.date(p.expiryDate),
                p.dateType.label,
                ExpiryStatusCalculator.status(p, today, nearDays).label,
                p.handling.label,
                Formats.dateTime(p.scannedAt),
                p.comment.orEmpty(),
                inventory.name,
                period,
                p.ocrText.replace("\n", " | "),
            )
            writer.write(row.joinToString(";") { escape(it) })
            writer.write("\r\n")
        }
        writer.flush()
    }

    companion object {
        fun escape(value: String): String {
            // Neutralise les formules (injection CSV) et protège séparateurs/guillemets.
            val safe = if (value.isNotEmpty() && value[0] in "=+-@") "'$value" else value
            return if (safe.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) {
                "\"" + safe.replace("\"", "\"\"") + "\""
            } else safe
        }
    }
}
