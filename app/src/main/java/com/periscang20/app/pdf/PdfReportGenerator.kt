package com.periscang20.app.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.periscang20.app.domain.ExpiryStatusCalculator
import com.periscang20.app.domain.InventoryStats
import com.periscang20.app.domain.ProductOrdering
import com.periscang20.app.domain.model.ExpiryStatus
import com.periscang20.app.domain.model.Inventory
import com.periscang20.app.domain.model.Product
import com.periscang20.app.ui.common.Formats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

/**
 * Génère le rapport PDF A4 à partir des données réelles de la base.
 * Les produits sont toujours triés par DLC puis par ordre de scan.
 */
class PdfReportGenerator(private val context: Context?) {

    data class Input(
        val inventory: Inventory,
        val products: List<Product>,
        val today: LocalDate,
        val nearDays: Int,
        val serviceName: String,
        val generatedAt: Instant = Instant.now(),
    )

    data class Result(val file: File, val pageCount: Int)

    suspend fun generate(input: Input, outputDir: File? = null): Result = withContext(Dispatchers.IO) {
        val dir = outputDir ?: File(requireNotNull(context).filesDir, "reports")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Impossible de créer le dossier des rapports.")
        val name = "PeriScanG20_${Formats.safeFileName(input.inventory.name)}_${Formats.fileStamp(input.generatedAt)}.pdf"
        val target = File(dir, name)
        val tmp = File(dir, "$name.tmp")
        val doc = PdfDocument()
        try {
            val pages = render(doc, input)
            tmp.outputStream().use { doc.writeTo(it) }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) throw IOException("Écriture du PDF impossible.")
            Result(target, pages)
        } catch (e: IOException) {
            tmp.delete()
            throw IOException("Création du PDF impossible : ${e.message}", e)
        } finally {
            doc.close()
        }
    }

    // ---------------------------------------------------------------- Rendu

    private val g20Logo: android.graphics.Bitmap? by lazy {
        context?.let { runCatching { android.graphics.BitmapFactory.decodeResource(it.resources, com.periscang20.app.R.drawable.logo_g20) }.getOrNull() }
    }
    private val brandTypeface: Typeface? by lazy {
        context?.let { runCatching { androidx.core.content.res.ResourcesCompat.getFont(it, com.periscang20.app.R.font.montserrat_extrabold_italic) }.getOrNull() }
    }

    private val pageW = 595
    private val pageH = 842
    private val margin = 36f
    private val bandH = 46f
    private val footerH = 28f
    private val contentTop = margin + bandH + 10f
    private val contentBottom = pageH - margin - footerH
    private val contentW = pageW - 2 * margin

    // Couleurs G20 : rouge #ED1C24 (titres en rouge foncé pour la lisibilité) et vert #00A651.
    private val green = Color.rgb(0xC8, 0x10, 0x1A)
    private val freshGreen = Color.rgb(0x00, 0xA6, 0x51)
    private val lightGreen = Color.rgb(0xFD, 0xEC, 0xEC)
    private val zebra = Color.rgb(0xF4, 0xF5, 0xF6)
    private val grey = Color.rgb(0x6B, 0x72, 0x80)
    private val border = Color.rgb(0xD6, 0xD9, 0xDC)

    private fun paint(size: Float, bold: Boolean = false, color: Int = Color.BLACK) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun statusColor(s: ExpiryStatus) = when (s) {
        ExpiryStatus.EXPIRED -> Color.rgb(0x8E, 0x0D, 0x14)
        ExpiryStatus.TODAY -> Color.rgb(0xF9, 0xA8, 0x25)
        ExpiryStatus.SOON -> Color.rgb(0xEF, 0x6C, 0x00)
        ExpiryStatus.LATER -> Color.rgb(0x00, 0x84, 0x3F)
    }

    // Colonnes du tableau principal
    private val colNo = 34f
    private val colDlc = 72f
    private val colScan = 104f
    private val colState = 92f
    private val colName get() = contentW - colNo - colDlc - colScan - colState
    private val rowPad = 6f
    private val lineH = 12.5f
    private val textSize = 9.5f

    private interface Block {
        val item: FlowItem
        fun draw(c: Canvas, y: Float)
    }

    private fun render(doc: PdfDocument, input: Input): Int {
        val sorted = ProductOrdering.sort(input.products)
        val stats = InventoryStats.compute(sorted, input.today, input.nearDays)
        val blocks = buildBlocks(input, sorted, stats)
        val headers = mapOf(
            GROUP_MAIN to mainHeaderHeight,
            GROUP_DATES to datesHeaderHeight,
        )
        val plan = PdfLayout.paginate(blocks.map { it.item }, contentBottom - contentTop, headers)
        plan.forEachIndexed { index, planned ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create())
            val c = page.canvas
            drawBand(c, input)
            var y = contentTop
            planned.repeatedHeaders.forEach { g ->
                y += when (g) {
                    GROUP_MAIN -> drawMainHeader(c, y)
                    GROUP_DATES -> drawDatesHeader(c, y)
                    else -> 0f
                }
            }
            planned.items.forEach { i ->
                blocks[i].draw(c, y)
                y += blocks[i].item.height
            }
            drawFooter(c, input, index + 1, plan.size)
            doc.finishPage(page)
        }
        return plan.size
    }

    private fun buildBlocks(input: Input, sorted: List<Product>, stats: InventoryStats): List<Block> {
        val list = mutableListOf<Block>()

        // Titre et informations
        list += simple(78f) { c, y ->
            c.drawText("RAPPORT DE CONTRÔLE DES PRODUITS PÉRISSABLES", margin, y + 18f, paint(15f, true, green))
            val p = paint(10f)
            c.drawText("Inventaire : ${input.inventory.name}", margin, y + 38f, paint(11f, true))
            c.drawText("Période contrôlée : ${Formats.period(input.inventory.periodStart, input.inventory.periodEnd)}", margin, y + 53f, p)
            c.drawText("Rapport généré le ${Formats.dateTime(input.generatedAt)}" +
                (if (input.serviceName.isNotBlank()) " · ${input.serviceName}" else ""), margin, y + 67f, p)
        }

        // Résumé
        list += simple(70f) { c, y ->
            c.drawText("RÉSUMÉ", margin, y + 12f, paint(11f, true, green))
            val tiles = listOf(
                Triple("Total produits", stats.total, green),
                Triple("Périmés", stats.expired, statusColor(ExpiryStatus.EXPIRED)),
                Triple("DLC aujourd'hui", stats.today, statusColor(ExpiryStatus.TODAY)),
                Triple("DLC proche (≤ ${input.nearDays} j)", stats.soon, statusColor(ExpiryStatus.SOON)),
                Triple("DLC différentes", stats.distinctDates, grey),
            )
            val gap = 6f
            val w = (contentW - gap * (tiles.size - 1)) / tiles.size
            tiles.forEachIndexed { i, (label, value, color) ->
                val x = margin + i * (w + gap)
                val r = RectF(x, y + 20f, x + w, y + 64f)
                c.drawRoundRect(r, 6f, 6f, Paint().apply { this.color = lightGreen })
                c.drawRect(RectF(x, y + 20f, x + 4f, y + 64f), Paint().apply { this.color = color })
                c.drawText(value.toString(), x + 10f, y + 44f, paint(17f, true, color))
                c.drawText(label, x + 10f, y + 58f, paint(8f, false, Color.DKGRAY))
            }
        }

        // Nombre de produits par DLC (tableau compact sur 3 colonnes)
        if (stats.perDate.isNotEmpty()) {
            list += simple(20f) { c, y -> c.drawText("NOMBRE DE PRODUITS PAR DATE DE DLC", margin, y + 14f, paint(11f, true, green)) }
            list += object : Block {
                override val item = FlowItem(datesHeaderHeight, GROUP_DATES, isHeader = true)
                override fun draw(c: Canvas, y: Float) { drawDatesHeader(c, y) }
            }
            stats.perDate.chunked(3).forEachIndexed { rowIndex, chunk ->
                list += object : Block {
                    override val item = FlowItem(15f, GROUP_DATES)
                    override fun draw(c: Canvas, y: Float) {
                        if (rowIndex % 2 == 1) c.drawRect(margin, y, margin + contentW, y + 15f, Paint().apply { color = zebra })
                        val cw = contentW / 3
                        chunk.forEachIndexed { i, (date, count) ->
                            val x = margin + i * cw
                            val st = ExpiryStatusCalculator.status(date, input.today, input.nearDays)
                            c.drawCircle(x + 8f, y + 7.5f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusColor(st) })
                            c.drawText(Formats.date(date), x + 16f, y + 11f, paint(9f))
                            c.drawText(Formats.productsLower(count), x + 90f, y + 11f, paint(9f, true))
                        }
                    }
                }
            }
            list += simple(12f) { _, _ -> }
        }

        // Tableau principal
        list += simple(22f) { c, y -> c.drawText("DÉTAIL DES PRODUITS (tri : DLC puis ordre de scan)", margin, y + 15f, paint(11f, true, green)) }
        if (sorted.isEmpty()) {
            list += simple(24f) { c, y -> c.drawText("Aucun produit enregistré dans cet inventaire.", margin, y + 14f, paint(10f, false, grey)) }
        } else {
            list += object : Block {
                override val item = FlowItem(mainHeaderHeight, GROUP_MAIN, isHeader = true)
                override fun draw(c: Canvas, y: Float) { drawMainHeader(c, y) }
            }
            val namePaint = paint(textSize)
            sorted.forEachIndexed { index, p ->
                val nameLines = wrap(p.name.ifBlank { "(sans nom)" }, namePaint, colName - 2 * rowPad, 3) +
                    (
                        listOfNotNull(
                            p.shelf?.let { "Rayon $it" },
                            p.priceCents?.let { com.periscang20.app.ui.common.Prices.format(it) },
                            p.barcode?.let { "EAN $it" },
                        ).takeIf { it.isNotEmpty() }?.joinToString(" · ")
                            ?.let { wrap(it, namePaint, colName - 2 * rowPad, 2) } ?: emptyList()
                    ) +
                    listOfNotNull(p.comment?.let { "↳ " + it.take(80) }).flatMap { wrap(it, namePaint, colName - 2 * rowPad, 1) }
                val h = maxOf(2, nameLines.size) * lineH + 2 * rowPad - 2f
                val status = ExpiryStatusCalculator.status(p, input.today, input.nearDays)
                list += object : Block {
                    override val item = FlowItem(h, GROUP_MAIN)
                    override fun draw(c: Canvas, y: Float) = drawRow(c, y, h, index, p, nameLines, status)
                }
            }
        }
        return list
    }

    private fun simple(height: Float, drawer: (Canvas, Float) -> Unit): Block = object : Block {
        override val item = FlowItem(height)
        override fun draw(c: Canvas, y: Float) = drawer(c, y)
    }

    private val mainHeaderHeight = 22f
    private val datesHeaderHeight = 16f

    private fun drawMainHeader(c: Canvas, y: Float): Float {
        c.drawRect(margin, y, margin + contentW, y + mainHeaderHeight, Paint().apply { color = green })
        val p = paint(9f, true, Color.WHITE)
        var x = margin
        listOf("N°" to colNo, "Nom du produit" to colName, "DLC" to colDlc, "Date du scan" to colScan, "État" to colState).forEach { (t, w) ->
            c.drawText(t, x + rowPad, y + 14.5f, p); x += w
        }
        return mainHeaderHeight
    }

    private fun drawDatesHeader(c: Canvas, y: Float): Float {
        c.drawRect(margin, y, margin + contentW, y + datesHeaderHeight, Paint().apply { color = lightGreen })
        val cw = contentW / 3
        for (i in 0 until 3) {
            c.drawText("DLC", margin + i * cw + 16f, y + 11.5f, paint(8.5f, true, green))
            c.drawText("Produits", margin + i * cw + 90f, y + 11.5f, paint(8.5f, true, green))
        }
        return datesHeaderHeight
    }

    private fun drawRow(c: Canvas, y: Float, h: Float, index: Int, p: Product, nameLines: List<String>, status: ExpiryStatus) {
        if (index % 2 == 1) c.drawRect(margin, y, margin + contentW, y + h, Paint().apply { color = zebra })
        c.drawLine(margin, y + h, margin + contentW, y + h, Paint().apply { color = border; strokeWidth = 0.6f })
        val tp = paint(textSize)
        val bold = paint(textSize, true)
        val small = paint(7.5f, false, grey)
        var x = margin
        val base = y + rowPad + 9f
        c.drawText("${index + 1}", x + rowPad, base, bold); x += colNo
        nameLines.forEachIndexed { i, line -> c.drawText(line, x + rowPad, base + i * lineH, if (i == 0) bold else tp) }
        x += colName
        c.drawText(Formats.date(p.expiryDate), x + rowPad, base, bold)
        if (p.dateType.name != "DLC") c.drawText(p.dateType.label, x + rowPad, base + lineH, small)
        x += colDlc
        c.drawText(Formats.dateTime(p.scannedAt), x + rowPad, base, tp)
        c.drawText("Ordre de scan n°${p.scanOrder}", x + rowPad, base + lineH, small)
        x += colScan
        val label = status.label
        val lp = paint(8f, true, if (status == ExpiryStatus.TODAY) Color.rgb(0x3E, 0x2C, 0x00) else Color.WHITE)
        val pillW = lp.measureText(label) + 12f
        val r = RectF(x + rowPad - 2f, base - 9f, x + rowPad - 2f + pillW, base + 3f)
        c.drawRoundRect(r, 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusColor(status) })
        c.drawText(label, r.left + 6f, base, lp)
        if (p.handling.name != "TO_CHECK") c.drawText(p.handling.label, x + rowPad, base + lineH, small)
    }

    private fun drawBand(c: Canvas, input: Input) {
        // Logo G20 (PNG transparent) + titre « PeriScan » en noir, police de la marque.
        val logo = g20Logo
        var x = margin
        if (logo != null) {
            val h = 34f
            val w = h * logo.width / logo.height
            c.drawBitmap(logo, null, RectF(margin, margin, margin + w, margin + h), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            x = margin + w + 8f
        } else {
            drawLogo(c, margin, margin, 34f)
            x = margin + 44f
        }
        c.drawText("PeriScan", x, margin + 18f, paint(18f, true, Color.BLACK).apply { brandTypeface?.let { typeface = it } })
        c.drawText("Contrôle des produits périssables", x, margin + 31f, paint(8.5f, false, grey))
        val right = paint(9f, true, Color.DKGRAY).apply { textAlign = Paint.Align.RIGHT }
        c.drawText(input.inventory.name, pageW - margin, margin + 16f, right)
        c.drawText(Formats.period(input.inventory.periodStart, input.inventory.periodEnd), pageW - margin, margin + 30f,
            paint(8.5f, false, grey).apply { textAlign = Paint.Align.RIGHT })
        c.drawRect(margin, margin + bandH - 4f, pageW - margin, margin + bandH - 2f, Paint().apply { color = freshGreen })
    }

    private fun drawFooter(c: Canvas, input: Input, page: Int, total: Int) {
        val y = pageH - margin
        c.drawLine(margin, y - 14f, pageW - margin, y - 14f, Paint().apply { color = border; strokeWidth = 0.8f })
        c.drawText(
            "PeriScanG20 · Rapport généré le ${Formats.dateTime(input.generatedAt)}" +
                (if (input.serviceName.isNotBlank()) " · ${input.serviceName}" else ""),
            margin, y, paint(8f, false, grey),
        )
        c.drawText("Page $page / $total", pageW - margin, y, paint(8f, true, grey).apply { textAlign = Paint.Align.RIGHT })
    }

    private fun drawLogo(c: Canvas, x: Float, y: Float, s: Float) {
        c.drawRoundRect(RectF(x, y, x + s, y + s), s * 0.22f, s * 0.22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = green })
        val leaf = Path().apply {
            moveTo(x + s * 0.50f, y + s * 0.20f)
            cubicTo(x + s * 0.70f, y + s * 0.26f, x + s * 0.80f, y + s * 0.44f, x + s * 0.75f, y + s * 0.60f)
            cubicTo(x + s * 0.70f, y + s * 0.76f, x + s * 0.52f, y + s * 0.82f, x + s * 0.38f, y + s * 0.77f)
            cubicTo(x + s * 0.33f, y + s * 0.60f, x + s * 0.36f, y + s * 0.36f, x + s * 0.50f, y + s * 0.20f)
            close()
        }
        c.drawPath(leaf, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        c.drawLine(x + s * 0.42f, y + s * 0.74f, x + s * 0.66f, y + s * 0.36f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = freshGreen; strokeWidth = s * 0.045f })
    }

    /** Découpe un texte en lignes tenant dans [width] ; la dernière ligne est tronquée par « … ». */
    private fun wrap(text: String, p: Paint, width: Float, maxLines: Int): List<String> {
        val words = text.replace('\n', ' ').split(' ').filter { it.isNotEmpty() }
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (p.measureText(candidate) <= width) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines += current
                current = word
                while (p.measureText(current) > width && current.length > 1) {
                    // Mot trop long : coupe dure.
                    var cut = current.length - 1
                    while (cut > 1 && p.measureText(current.substring(0, cut)) > width) cut--
                    lines += current.substring(0, cut)
                    current = current.substring(cut)
                }
            }
        }
        if (current.isNotEmpty()) lines += current
        if (lines.isEmpty()) lines += ""
        if (lines.size > maxLines) {
            val kept = lines.take(maxLines).toMutableList()
            var last = kept.last() + "…"
            while (p.measureText(last) > width && last.length > 2) last = last.dropLast(2) + "…"
            kept[kept.lastIndex] = last
            return kept
        }
        return lines
    }

    companion object {
        private const val GROUP_MAIN = "main"
        private const val GROUP_DATES = "dates"
    }
}
