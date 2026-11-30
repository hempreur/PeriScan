package com.periscang20.app.ui.common

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats d'affichage (dates toujours au format JJ/MM/AAAA, heure locale du téléphone). */
object Formats {
    private val FR = Locale.FRANCE
    private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", FR)
    private val DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", FR)
    private val LONG = DateTimeFormatter.ofPattern("dd MMMM yyyy", FR)
    private val DAY_LONG = DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy", FR)
    private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", FR)
    private val FILE = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm", FR)

    fun date(d: LocalDate): String = d.format(DATE)
    fun dateTime(i: Instant, zone: ZoneId = ZoneId.systemDefault()): String = i.atZone(zone).format(DATE_TIME)
    fun long(d: LocalDate): String = d.format(LONG)
    fun longUpper(d: LocalDate): String = d.format(LONG).uppercase(FR)
    fun dayLong(d: LocalDate): String = d.format(DAY_LONG).replaceFirstChar { it.titlecase(FR) }
    fun month(d: LocalDate): String = d.format(MONTH).replaceFirstChar { it.titlecase(FR) }
    fun fileStamp(i: Instant = Instant.now()): String = i.atZone(ZoneId.systemDefault()).format(FILE)
    fun period(start: LocalDate, end: LocalDate): String = "du ${date(start)} au ${date(end)}"

    fun products(n: Int): String = if (n <= 1) "$n PRODUIT" else "$n PRODUITS"
    fun productsLower(n: Int): String = if (n <= 1) "$n produit" else "$n produits"

    /** Nom de fichier sûr. */
    fun safeFileName(s: String): String =
        s.trim().replace(Regex("[^A-Za-z0-9À-ÿ_-]+"), "_").trim('_').take(40).ifEmpty { "inventaire" }
}
